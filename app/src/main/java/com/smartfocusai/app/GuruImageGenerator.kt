package com.smartfocusai.app

import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.util.Base64
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.util.concurrent.Callable
import java.util.concurrent.ExecutorCompletionService
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean

enum class ImageGenEngine(val id: String, val label: String, val subtitle: String) {
    AUTO("auto", "Smart Auto (In-App)", "Uses saved dedicated Image API key first (auto best model), else free built-in cloud + Gemini/OpenAI backup"),
    DEDICATED_KEY("dedicated_key", "Dedicated Image API Key (Auto Best)", "Uses your saved Cloudflare / Pollinations / Hugging Face key with automatic best model"),
    FREE_POLLINATIONS("pollinations", "Built-in Free Only (No Key)", "100% keyless in-app generation (Pollinations + AI Horde backup)"),
    GEMINI("gemini", "Google Gemini API Image", "Uses your saved Google Gemini API key"),
    OPENAI("openai", "OpenAI GPT Image API", "Uses your saved OpenAI API key");

    companion object {
        fun fromId(raw: String?): ImageGenEngine =
            entries.firstOrNull { it.id == raw } ?: AUTO
    }
}

enum class DedicatedImageProvider(
    val id: String,
    val displayName: String,
    val signupUrl: String,
    val autoModels: List<String>,
    val autoModelSummary: String
) {
    CLOUDFLARE(
        id = "cloudflare",
        displayName = "Cloudflare Workers AI",
        signupUrl = "https://dash.cloudflare.com/?to=/:account/ai/workers-ai",
        autoModels = listOf(
            "@cf/black-forest-labs/flux-1-schnell",
            "@cf/leonardo/lucid-origin",
            "@cf/stabilityai/stable-diffusion-xl-base-1.0"
        ),
        autoModelSummary = "FLUX.1-schnell (auto fallback: Lucid Origin, SDXL)"
    ),
    POLLINATIONS(
        id = "pollinations",
        displayName = "Pollinations.ai",
        signupUrl = "https://enter.pollinations.ai",
        autoModels = listOf("flux", "zimage", "klein"),
        autoModelSummary = "FLUX (auto fallback: Z-Image, Klein)"
    ),
    HUGGINGFACE(
        id = "huggingface",
        displayName = "Hugging Face",
        signupUrl = "https://huggingface.co/settings/tokens",
        autoModels = listOf(
            "black-forest-labs/FLUX.1-schnell",
            "stabilityai/stable-diffusion-xl-base-1.0",
            "black-forest-labs/FLUX.1-dev"
        ),
        autoModelSummary = "FLUX.1-schnell (auto fallback: SDXL, FLUX.1-dev)"
    )
}

data class ParsedImageApiConfig(
    val provider: DedicatedImageProvider,
    val token: String,
    val accountId: String = ""
) {
    val needsAccountId: Boolean
        get() = provider == DedicatedImageProvider.CLOUDFLARE && accountId.isBlank()

    val isComplete: Boolean
        get() = token.isNotBlank() && !needsAccountId
}

data class GeneratedImageResult(
    val localPath: String,
    val engineLabel: String,
    val revisedPrompt: String = ""
)

private const val MAX_REMOTE_IMAGE_BYTES = 10 * 1024 * 1024

/**
 * Real AI Image Generator supporting dedicated free-tier image API keys (Cloudflare Workers AI
 * FLUX.1-schnell, Pollinations.ai, Hugging Face — with automatic provider detection & best-model
 * fallback), Google Gemini native image output, OpenAI Images API, and free keyless engines —
 * PLUS MediaStore download to Phone Gallery for generated images and real web photos.
 */
object GuruImageGenerator {

    const val RECOMMENDED_FREE_IMAGE_URL = "https://dash.cloudflare.com/?to=/:account/ai/workers-ai"
    const val POLLINATIONS_KEY_URL = "https://enter.pollinations.ai"
    const val HUGGINGFACE_KEY_URL = "https://huggingface.co/settings/tokens"

    /**
     * Auto-detects the free image generation provider from the pasted API key format so the user
     * only needs one box and never has to manually choose or type a model name:
     * - `hf_...` -> Hugging Face Inference (FLUX.1-schnell -> SDXL -> FLUX.1-dev)
     * - `sk_...` / `pk_...` -> Pollinations.ai Unified API (flux -> zimage -> klein)
     * - `accountId:apiToken` -> Cloudflare Workers AI (splits automatically)
     * - Any other token -> Cloudflare Workers AI using [rawAccountId]
     */
    fun parseDedicatedImageApiConfig(
        rawKey: String,
        rawAccountId: String = ""
    ): ParsedImageApiConfig? {
        val cleanedKey = normalizeSecretKey(rawKey)
        val cleanedAcc = normalizeSecretKey(rawAccountId)
        if (cleanedKey.isBlank()) return null

        val lower = cleanedKey.lowercase()
        if (lower.startsWith("hf_")) {
            return ParsedImageApiConfig(
                provider = DedicatedImageProvider.HUGGINGFACE,
                token = cleanedKey
            )
        }
        if (lower.startsWith("sk_") || lower.startsWith("pk_")) {
            return ParsedImageApiConfig(
                provider = DedicatedImageProvider.POLLINATIONS,
                token = cleanedKey
            )
        }
        val colonIdx = cleanedKey.indexOf(':')
        if (colonIdx > 0 && colonIdx < cleanedKey.lastIndex) {
            val accPart = cleanedKey.substring(0, colonIdx).trim()
            val tokPart = cleanedKey.substring(colonIdx + 1).trim()
            if (accPart.isNotBlank() && tokPart.isNotBlank()) {
                return ParsedImageApiConfig(
                    provider = DedicatedImageProvider.CLOUDFLARE,
                    token = tokPart,
                    accountId = accPart
                )
            }
        }
        return ParsedImageApiConfig(
            provider = DedicatedImageProvider.CLOUDFLARE,
            token = cleanedKey,
            accountId = cleanedAcc
        )
    }

    fun generate(
        context: Context,
        prompt: String,
        preferredEngine: ImageGenEngine,
        geminiApiKey: String = "",
        openAiApiKey: String = "",
        dedicatedImageApiKey: String = "",
        dedicatedImageAccountId: String = "",
        styleHint: String = "",
        width: Int = 1024,
        height: Int = 1024
    ): Result<GeneratedImageResult> {
        val basePrompt = prompt.trim()
        if (basePrompt.isBlank()) {
            return Result.failure(Exception("Please enter an image prompt."))
        }
        val finalPrompt = if (styleHint.isBlank() || styleHint.equals("Default", ignoreCase = true)) {
            basePrompt
        } else {
            "$basePrompt, $styleHint style, high clarity, clean composition"
        }.take(1000)

        val gKey = normalizeSecretKey(geminiApiKey)
        val oKey = normalizeSecretKey(openAiApiKey)
        val dedicatedCfg = parseDedicatedImageApiConfig(dedicatedImageApiKey, dedicatedImageAccountId)

        return when (preferredEngine) {
            ImageGenEngine.DEDICATED_KEY -> {
                when {
                    dedicatedCfg == null -> Result.failure(
                        Exception("Save a free Image Generation API key (Cloudflare Workers AI, Pollinations, or Hugging Face) in Settings first.")
                    )
                    dedicatedCfg.needsAccountId -> Result.failure(
                        Exception("Please also save your Cloudflare Account ID in the Image Generation API box (or enter accountId:apiToken).")
                    )
                    else -> generateViaDedicatedKey(context, dedicatedCfg, finalPrompt, width, height)
                }
            }
            ImageGenEngine.GEMINI -> {
                if (gKey.isBlank()) {
                    Result.failure(Exception("Save a Google Gemini API key in Settings first, or switch Image Engine to Free."))
                } else {
                    generateViaGemini(context, gKey, finalPrompt)
                }
            }
            ImageGenEngine.OPENAI -> {
                if (oKey.isBlank()) {
                    Result.failure(Exception("Save an OpenAI API key in Settings first, or switch Image Engine to Free."))
                } else {
                    generateViaOpenAi(context, oKey, finalPrompt)
                }
            }
            ImageGenEngine.FREE_POLLINATIONS -> {
                generateFreeKeyless(context, finalPrompt, width, height)
            }
            ImageGenEngine.AUTO -> {
                val errors = mutableListOf<String>()
                // If user saved a dedicated free Image Generation API key, prioritize it FIRST
                // with automatic best-model selection for fast, watermark-free HD images!
                if (dedicatedCfg != null && dedicatedCfg.isComplete) {
                    val dedRes = generateViaDedicatedKey(context, dedicatedCfg, finalPrompt, width, height)
                    if (dedRes.isSuccess) return dedRes
                    errors.add("${dedicatedCfg.provider.displayName}: ${dedRes.exceptionOrNull()?.message}")
                }
                val freeRes = generateFreeKeyless(context, finalPrompt, width, height)
                if (freeRes.isSuccess) return freeRes
                errors.add(freeRes.exceptionOrNull()?.message ?: "Free engine busy")
                if (gKey.isNotBlank()) {
                    val res = generateViaGemini(context, gKey, finalPrompt)
                    if (res.isSuccess) return res
                    errors.add("Gemini: ${res.exceptionOrNull()?.message}")
                }
                if (oKey.isNotBlank()) {
                    val res = generateViaOpenAi(context, oKey, finalPrompt)
                    if (res.isSuccess) return res
                    errors.add("OpenAI: ${res.exceptionOrNull()?.message}")
                }
                Result.failure(Exception(errors.firstOrNull() ?: "Image generation failed."))
            }
        }
    }

    private fun generateViaDedicatedKey(
        context: Context,
        config: ParsedImageApiConfig,
        prompt: String,
        width: Int,
        height: Int
    ): Result<GeneratedImageResult> = when (config.provider) {
        DedicatedImageProvider.CLOUDFLARE -> generateViaCloudflare(context, config.accountId, config.token, prompt)
        DedicatedImageProvider.POLLINATIONS -> generateViaPollinationsKey(context, config.token, prompt, width, height)
        DedicatedImageProvider.HUGGINGFACE -> generateViaHuggingFace(context, config.token, prompt)
    }

    /**
     * Cloudflare Workers AI free tier (10,000 Neurons/day ≈ ~170 HD FLUX.1-schnell images/day).
     * Automatically picks the best available model and handles both JSON `{result:{image:base64}}`
     * and raw image byte responses.
     */
    private fun generateViaCloudflare(
        context: Context,
        accountId: String,
        apiToken: String,
        prompt: String
    ): Result<GeneratedImageResult> {
        val cleanAcc = accountId.trim()
        val encodedAcc = URLEncoder.encode(cleanAcc, "UTF-8")
        val models = listOf(
            "@cf/black-forest-labs/flux-1-schnell" to "FLUX.1-schnell",
            "@cf/leonardo/lucid-origin" to "Lucid Origin",
            "@cf/stabilityai/stable-diffusion-xl-base-1.0" to "SDXL"
        )
        var lastError = "Cloudflare Workers AI image model unavailable."
        for ((modelId, friendlyName) in models) {
            var conn: HttpURLConnection? = null
            try {
                val url = "https://api.cloudflare.com/client/v4/accounts/$encodedAcc/ai/run/$modelId"
                conn = (URL(url).openConnection() as HttpURLConnection).apply {
                    requestMethod = "POST"
                    connectTimeout = 20_000
                    readTimeout = 70_000
                    doOutput = true
                    setRequestProperty("Content-Type", "application/json; charset=UTF-8")
                    setRequestProperty("Authorization", "Bearer $apiToken")
                    setRequestProperty("User-Agent", "SmartFocusAI/1.3 (Android Study Tutor)")
                }
                val payload = JSONObject().put("prompt", prompt.take(2000))
                when {
                    modelId.contains("flux-1-schnell") -> payload.put("steps", 4)
                    modelId.contains("lucid-origin") -> payload.put("steps", 20)
                    else -> payload.put("num_steps", 20)
                }
                conn.outputStream.use { it.write(payload.toString().toByteArray(Charsets.UTF_8)) }
                val code = conn.responseCode
                val contentType = conn.contentType.orEmpty().lowercase()
                if (code !in 200..299) {
                    val errText = runCatching {
                        conn.errorStream?.bufferedReader()?.use { it.readText() }.orEmpty()
                    }.getOrDefault("")
                    val safeErr = redactSecret(redactSecret("HTTP $code: ${errText.take(180)}", apiToken), cleanAcc)
                    lastError = safeErr
                    if (code == 401 || code == 403) break
                    continue
                }

                val rawBytes = conn.inputStream.use { input ->
                    val out = ByteArrayOutputStream()
                    val buf = ByteArray(8192)
                    var total = 0
                    while (true) {
                        val n = input.read(buf)
                        if (n == -1) break
                        total += n
                        if (total > MAX_REMOTE_IMAGE_BYTES) {
                            throw Exception("Image exceeded size limit.")
                        }
                        out.write(buf, 0, n)
                    }
                    out.toByteArray()
                }

                val imgBytes: ByteArray? = if (contentType.contains("json") || rawBytes.firstOrNull() == '{'.code.toByte()) {
                    val bodyStr = String(rawBytes, Charsets.UTF_8)
                    val root = JSONObject(bodyStr)
                    val b64 = root.optJSONObject("result")?.optString("image").orEmpty()
                        .ifBlank { root.optString("image").orEmpty() }
                    if (b64.isBlank()) {
                        lastError = redactSecret("Empty Cloudflare response for $friendlyName.", apiToken)
                        null
                    } else {
                        Base64.decode(b64, Base64.DEFAULT)
                    }
                } else {
                    rawBytes
                }

                if (imgBytes == null || imgBytes.isEmpty()) continue
                val bmp = decodeBoundedBitmap(imgBytes, 1280)
                if (bmp == null || bmp.width < 32 || bmp.height < 32) {
                    bmp?.recycle()
                    lastError = "Could not decode Cloudflare image."
                    continue
                }
                return try {
                    val path = AiTutorStorage.saveCompressedBitmap(context, bmp)
                    Result.success(GeneratedImageResult(path, "Cloudflare AI · $friendlyName"))
                } finally {
                    bmp.recycle()
                }
            } catch (e: Exception) {
                lastError = redactSecret(redactSecret(e.message ?: "Cloudflare image error.", apiToken), cleanAcc)
            } finally {
                conn?.disconnect()
            }
        }
        return Result.failure(Exception(lastError))
    }

    /**
     * Authenticated Pollinations.ai Unified API (`gen.pollinations.ai`, `sk_...` key).
     * Automatically selects the best working model: `flux` -> `zimage` -> `klein`.
     */
    private fun generateViaPollinationsKey(
        context: Context,
        apiKey: String,
        prompt: String,
        width: Int,
        height: Int
    ): Result<GeneratedImageResult> {
        val encoded = encodeUrlPathBounded(prompt, maxEncodedChars = 900)
        if (encoded.isBlank()) return Result.failure(Exception("Image prompt is empty."))
        val w = width.coerceIn(512, 1024)
        val h = height.coerceIn(512, 1024)
        val baseSeed = (System.currentTimeMillis() % 999999L).toInt()
        val models = listOf("flux" to "FLUX", "zimage" to "Z-Image", "klein" to "FLUX Klein")
        var lastError = "Pollinations API image model unavailable."
        for ((idx, pair) in models.withIndex()) {
            val (modelId, label) = pair
            val url = "https://gen.pollinations.ai/image/$encoded?model=$modelId&width=$w&height=$h&seed=${baseSeed + idx}&nologo=true"
            val (bytes, statusCode) = fetchImageBytesWithStatus(
                rawUrl = url,
                readTimeoutMs = 45_000,
                authBearer = apiKey
            )
            if (bytes != null) {
                val bmp = decodeBoundedBitmap(bytes, 1280)
                if (bmp != null && bmp.width >= 32 && bmp.height >= 32) {
                    return try {
                        val path = AiTutorStorage.saveCompressedBitmap(context, bmp)
                        Result.success(GeneratedImageResult(path, "Pollinations · $label"))
                    } finally {
                        bmp.recycle()
                    }
                }
                bmp?.recycle()
                lastError = "Invalid image data from Pollinations ($label)."
            } else {
                lastError = when (statusCode) {
                    401, 403 -> "Invalid Pollinations API key (HTTP $statusCode)."
                    402 -> "Pollinations free Pollen balance exhausted (HTTP 402)."
                    429 -> "Pollinations rate limit reached (HTTP 429)."
                    else -> "Pollinations $label returned HTTP $statusCode."
                }
                if (statusCode == 401 || statusCode == 402 || statusCode == 403) break
            }
        }
        return Result.failure(Exception(redactSecret(lastError, apiKey)))
    }

    /**
     * Hugging Face Inference Providers (`router.huggingface.co`, `hf_...` token).
     * Automatically selects the best working model: `FLUX.1-schnell` -> `SDXL` -> `FLUX.1-dev`.
     */
    private fun generateViaHuggingFace(
        context: Context,
        apiKey: String,
        prompt: String
    ): Result<GeneratedImageResult> {
        val models = listOf(
            "black-forest-labs/FLUX.1-schnell" to "FLUX.1-schnell",
            "stabilityai/stable-diffusion-xl-base-1.0" to "SDXL",
            "black-forest-labs/FLUX.1-dev" to "FLUX.1-dev"
        )
        var lastError = "Hugging Face image model unavailable."
        for ((modelId, label) in models) {
            var conn: HttpURLConnection? = null
            try {
                val url = "https://router.huggingface.co/hf-inference/models/$modelId"
                conn = (URL(url).openConnection() as HttpURLConnection).apply {
                    requestMethod = "POST"
                    connectTimeout = 20_000
                    readTimeout = 70_000
                    doOutput = true
                    setRequestProperty("Content-Type", "application/json; charset=UTF-8")
                    setRequestProperty("Accept", "image/jpeg, image/png, image/webp")
                    setRequestProperty("Authorization", "Bearer $apiKey")
                    setRequestProperty("User-Agent", "SmartFocusAI/1.3 (Android Study Tutor)")
                }
                val payload = JSONObject().put("inputs", prompt.take(1000))
                conn.outputStream.use { it.write(payload.toString().toByteArray(Charsets.UTF_8)) }
                val code = conn.responseCode
                val cType = conn.contentType.orEmpty().lowercase()
                if (code !in 200..299) {
                    val errText = runCatching {
                        conn.errorStream?.bufferedReader()?.use { it.readText() }.orEmpty()
                    }.getOrDefault("")
                    lastError = redactSecret("HTTP $code: ${errText.take(180)}", apiKey)
                    if (code == 401 || code == 403 || code == 402) break
                    continue
                }
                if (cType.contains("json") || !isAcceptableImageContentType(conn.contentType)) {
                    lastError = "Hugging Face $label is loading or returned non-image data."
                    continue
                }
                val bytes = conn.inputStream.use { input ->
                    val out = ByteArrayOutputStream()
                    val buf = ByteArray(8192)
                    var total = 0
                    while (true) {
                        val n = input.read(buf)
                        if (n == -1) break
                        total += n
                        if (total > MAX_REMOTE_IMAGE_BYTES) throw Exception("Image exceeded size limit.")
                        out.write(buf, 0, n)
                    }
                    out.toByteArray()
                }
                val bmp = decodeBoundedBitmap(bytes, 1280)
                if (bmp == null || bmp.width < 32 || bmp.height < 32) {
                    bmp?.recycle()
                    lastError = "Could not decode Hugging Face image."
                    continue
                }
                return try {
                    val path = AiTutorStorage.saveCompressedBitmap(context, bmp)
                    Result.success(GeneratedImageResult(path, "Hugging Face · $label"))
                } finally {
                    bmp.recycle()
                }
            } catch (e: Exception) {
                lastError = redactSecret(e.message ?: "Hugging Face image error.", apiKey)
            } finally {
                conn?.disconnect()
            }
        }
        return Result.failure(Exception(lastError))
    }

    private fun generateFreeKeyless(
        context: Context,
        prompt: String,
        width: Int,
        height: Int
    ): Result<GeneratedImageResult> {
        val polyRes = generateViaPollinations(context, prompt, width, height)
        if (polyRes.isSuccess) return polyRes
        val hordeRes = generateViaAiHorde(context, prompt)
        if (hordeRes.isSuccess) return hordeRes
        return Result.failure(
            Exception(
                polyRes.exceptionOrNull()?.message
                    ?: hordeRes.exceptionOrNull()?.message
                    ?: "Free image engines are temporarily busy. Wait a few seconds and retry."
            )
        )
    }

    private fun generateViaGemini(
        context: Context,
        apiKey: String,
        prompt: String
    ): Result<GeneratedImageResult> {
        val models = listOf(
            "gemini-3.1-flash-image",
            "gemini-3-pro-image",
            "gemini-2.5-flash-image"
        )
        var lastError = "Gemini image model unavailable."
        for (model in models) {
            var conn: HttpURLConnection? = null
            try {
                val encodedModel = URLEncoder.encode(model, "UTF-8")
                val url = "https://generativelanguage.googleapis.com/v1beta/models/$encodedModel:generateContent"
                conn = URL(url).openConnection() as HttpURLConnection
                conn.requestMethod = "POST"
                conn.connectTimeout = 20_000
                conn.readTimeout = 60_000
                conn.doOutput = true
                conn.setRequestProperty("Content-Type", "application/json; charset=UTF-8")
                conn.setRequestProperty("x-goog-api-key", apiKey)

                val payload = JSONObject()
                    .put(
                        "contents",
                        JSONArray().put(
                            JSONObject().put(
                                "parts",
                                JSONArray().put(JSONObject().put("text", prompt))
                            )
                        )
                    )
                    .put(
                        "generationConfig",
                        JSONObject().put(
                            "responseModalities",
                            JSONArray().put("TEXT").put("IMAGE")
                        )
                    )

                conn.outputStream.use { it.write(payload.toString().toByteArray(Charsets.UTF_8)) }
                val code = conn.responseCode
                val body = if (code in 200..299) {
                    conn.inputStream.bufferedReader().use { it.readText() }
                } else {
                    conn.errorStream?.bufferedReader()?.use { it.readText() } ?: "HTTP $code"
                }

                if (code !in 200..299) {
                    lastError = redactSecret("HTTP $code: ${body.take(180)}", apiKey)
                    continue
                }

                val root = JSONObject(body)
                val parts = root.optJSONArray("candidates")
                    ?.optJSONObject(0)
                    ?.optJSONObject("content")
                    ?.optJSONArray("parts")
                if (parts != null) {
                    var caption = ""
                    for (i in 0 until parts.length()) {
                        val p = parts.optJSONObject(i) ?: continue
                        val txt = p.optString("text").trim()
                        if (txt.isNotBlank()) caption = txt
                        val inline = p.optJSONObject("inlineData") ?: p.optJSONObject("inline_data")
                        val b64 = inline?.optString("data").orEmpty()
                        if (b64.isNotBlank()) {
                            val bytes = Base64.decode(b64, Base64.DEFAULT)
                            val bmp = decodeBoundedBitmap(bytes, 1280)
                                ?: throw Exception("Could not decode Gemini image output.")
                            return try {
                                val path = AiTutorStorage.saveCompressedBitmap(context, bmp)
                                Result.success(GeneratedImageResult(path, "Google Gemini Image", caption))
                            } finally {
                                bmp.recycle()
                            }
                        }
                    }
                }
                lastError = "Gemini returned no image bytes."
            } catch (e: Exception) {
                lastError = redactSecret(e.message ?: "Gemini request failed.", apiKey)
            } finally {
                conn?.disconnect()
            }
        }
        return Result.failure(Exception(lastError))
    }

    private fun generateViaOpenAi(
        context: Context,
        apiKey: String,
        prompt: String
    ): Result<GeneratedImageResult> {
        val models = listOf(
            "gpt-image-2.5-flare",
            "gpt-image-2.5-sunburst",
            "gpt-image-2",
            "gpt-image-1.5"
        )
        var lastError = "OpenAI image model unavailable."
        for (model in models) {
            var conn: HttpURLConnection? = null
            try {
                conn = URL("https://api.openai.com/v1/images/generations").openConnection() as HttpURLConnection
                conn.requestMethod = "POST"
                conn.connectTimeout = 20_000
                conn.readTimeout = 75_000
                conn.doOutput = true
                conn.setRequestProperty("Content-Type", "application/json; charset=UTF-8")
                conn.setRequestProperty("Authorization", "Bearer $apiKey")

                val payload = JSONObject()
                    .put("model", model)
                    .put("prompt", prompt)
                    .put("n", 1)
                    .put("size", "1024x1024")

                conn.outputStream.use { it.write(payload.toString().toByteArray(Charsets.UTF_8)) }
                val code = conn.responseCode
                val body = if (code in 200..299) {
                    conn.inputStream.bufferedReader().use { it.readText() }
                } else {
                    conn.errorStream?.bufferedReader()?.use { it.readText() } ?: "HTTP $code"
                }
                if (code !in 200..299) {
                    lastError = redactSecret("OpenAI HTTP $code: ${body.take(180)}", apiKey)
                    if (code == 401 || code == 403) break
                    continue
                }
                val dataObj = JSONObject(body).optJSONArray("data")?.optJSONObject(0)
                if (dataObj == null) {
                    lastError = "Empty OpenAI image response."
                    continue
                }
                val b64 = dataObj.optString("b64_json")
                val revised = dataObj.optString("revised_prompt")
                val bytes = if (b64.isNotBlank()) {
                    Base64.decode(b64, Base64.DEFAULT)
                } else {
                    val imgUrl = dataObj.optString("url")
                    fetchImageBytes(imgUrl)
                }
                if (bytes == null) {
                    lastError = "Could not download OpenAI image."
                    continue
                }
                val bmp = decodeBoundedBitmap(bytes, 1280)
                if (bmp == null) {
                    lastError = "Could not decode OpenAI image."
                    continue
                }
                return try {
                    val path = AiTutorStorage.saveCompressedBitmap(context, bmp)
                    Result.success(GeneratedImageResult(path, "OpenAI GPT Image", revised))
                } finally {
                    bmp.recycle()
                }
            } catch (e: Exception) {
                lastError = redactSecret(e.message ?: "OpenAI image failed.", apiKey)
            } finally {
                conn?.disconnect()
            }
        }
        return Result.failure(Exception(lastError))
    }

    private val imageRacePool = Executors.newCachedThreadPool { r ->
        Thread(r, "SmartFocus-ImgRace").apply { isDaemon = true }
    }

    /**
     * Races Pollinations Classic (`image.pollinations.ai`) and Unified (`gen.pollinations.ai`)
     * simultaneously in parallel so the FIRST valid generated image returns immediately!
     */
    private fun generateViaPollinations(
        context: Context,
        prompt: String,
        width: Int,
        height: Int
    ): Result<GeneratedImageResult> {
        val encoded = encodeUrlPathBounded(prompt, maxEncodedChars = 900)
        if (encoded.isBlank()) {
            return Result.failure(Exception("Image prompt is empty."))
        }
        val w = width.coerceIn(512, 768)
        val h = height.coerceIn(512, 768)
        val baseSeed = (System.currentTimeMillis() % 999999L).toInt()
        val candidateUrls = listOf(
            "https://image.pollinations.ai/prompt/$encoded?width=$w&height=$h&seed=$baseSeed&nologo=true",
            "https://gen.pollinations.ai/image/$encoded?model=flux&width=$w&height=$h&seed=${baseSeed + 1}&nologo=true"
        )

        val won = AtomicBoolean(false)
        val ecs = ExecutorCompletionService<Result<GeneratedImageResult>>(imageRacePool)
        val futures = candidateUrls.map { url ->
            ecs.submit(Callable {
                if (won.get()) return@Callable Result.failure<GeneratedImageResult>(Exception("Cancelled"))
                try {
                    val (bytes, statusCode) = fetchImageBytesWithStatus(url, readTimeoutMs = 28_000)
                    if (won.get()) return@Callable Result.failure<GeneratedImageResult>(Exception("Cancelled"))
                    if (bytes != null) {
                        val bmp = decodeBoundedBitmap(bytes, 1280)
                        if (bmp != null && bmp.width >= 32 && bmp.height >= 32) {
                            return@Callable try {
                                val path = AiTutorStorage.saveCompressedBitmap(context, bmp)
                                Result.success(GeneratedImageResult(path, "In-App Free AI (Fast Race)"))
                            } finally {
                                bmp.recycle()
                            }
                        }
                        bmp?.recycle()
                        Result.failure(Exception("Invalid image response from free image service."))
                    } else if (statusCode == 402 || statusCode == 429) {
                        Result.failure(Exception("Free image engine is cooling down (HTTP $statusCode)."))
                    } else if (statusCode > 0) {
                        Result.failure(Exception("Free image service returned HTTP $statusCode."))
                    } else {
                        Result.failure(Exception("Free image service busy."))
                    }
                } catch (e: Exception) {
                    Result.failure(e)
                }
            })
        }

        var lastError = "Free image service is temporarily busy. Switching to backup..."
        val deadlineNs = System.nanoTime() + TimeUnit.SECONDS.toNanos(30L)
        try {
            repeat(futures.size) {
                val remNs = deadlineNs - System.nanoTime()
                if (remNs <= 0L) return Result.failure(Exception(lastError))
                val done = ecs.poll(remNs, TimeUnit.NANOSECONDS) ?: return Result.failure(Exception(lastError))
                val res = runCatching { done.get() }.getOrNull() ?: return@repeat
                if (res.isSuccess) {
                    won.set(true)
                    return res
                }
                res.exceptionOrNull()?.message?.takeIf { it.isNotBlank() }?.let { lastError = it }
            }
            return Result.failure(Exception(lastError))
        } finally {
            won.set(true)
            futures.forEach { runCatching { it.cancel(true) } }
        }
    }

    /**
     * Volunteer open-source AI Horde fallback (anonymous key `0000000000`, zero account/API-key required,
     * 100% in-app HTTPS without opening any external app).
     */
    private fun generateViaAiHorde(
        context: Context,
        prompt: String
    ): Result<GeneratedImageResult> {
        var submitConn: HttpURLConnection? = null
        return try {
            submitConn = (URL("https://aihorde.net/api/v2/generate/async").openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                connectTimeout = 12_000
                readTimeout = 20_000
                doOutput = true
                setRequestProperty("Content-Type", "application/json; charset=UTF-8")
                setRequestProperty("apikey", "0000000000")
                setRequestProperty("Client-Agent", "SmartFocusAI:1.2:android")
                setRequestProperty("User-Agent", "SmartFocusAI/1.3 (Android Study Tutor)")
            }
            val params = JSONObject()
                .put("width", 512)
                .put("height", 512)
                .put("steps", 20)
                .put("n", 1)
                .put("cfg_scale", 7.0)
                .put("sampler_name", "k_euler_a")
            val bodyJson = JSONObject()
                .put("prompt", prompt.take(900))
                .put("params", params)
                .put("nsfw", false)
                .put("censor_nsfw", true)
                .put("r2", true)
            submitConn.outputStream.use { it.write(bodyJson.toString().toByteArray(Charsets.UTF_8)) }
            val submitCode = submitConn.responseCode
            val submitBody = if (submitCode in 200..299) {
                submitConn.inputStream.bufferedReader().use { it.readText() }
            } else {
                submitConn.errorStream?.bufferedReader()?.use { it.readText() }.orEmpty()
            }
            submitConn.disconnect()
            submitConn = null

            if (submitCode !in 200..299) {
                return Result.failure(Exception("Backup image cluster busy (HTTP $submitCode)."))
            }
            val jobId = JSONObject(submitBody).optString("id").trim()
            if (jobId.isBlank()) {
                return Result.failure(Exception("Backup image cluster returned no job id."))
            }

            // Poll up to ~48 seconds cleanly
            var ready = false
            for (tick in 0 until 16) {
                Thread.sleep(3_000L)
                var chkConn: HttpURLConnection? = null
                try {
                    chkConn = (URL("https://aihorde.net/api/v2/generate/check/$jobId").openConnection() as HttpURLConnection).apply {
                        requestMethod = "GET"
                        connectTimeout = 8_000
                        readTimeout = 10_000
                        setRequestProperty("Client-Agent", "SmartFocusAI:1.2:android")
                    }
                    if (chkConn.responseCode !in 200..299) continue
                    val chk = JSONObject(chkConn.inputStream.bufferedReader().use { it.readText() })
                    if (chk.optBoolean("faulted", false) || !chk.optBoolean("is_possible", true)) {
                        return Result.failure(Exception("Backup image cluster unavailable right now."))
                    }
                    if (chk.optBoolean("done", false)) {
                        ready = true
                        break
                    }
                    val waitSec = chk.optInt("wait_time", 0)
                    if (tick == 2 && waitSec > 180) {
                        return Result.failure(Exception("Backup image queue is busy (${waitSec}s wait). Please retry shortly."))
                    }
                } finally {
                    chkConn?.disconnect()
                }
            }
            if (!ready) {
                return Result.failure(Exception("Backup image engine timed out. Please retry."))
            }

            var stConn: HttpURLConnection? = null
            val stBody = try {
                stConn = (URL("https://aihorde.net/api/v2/generate/status/$jobId").openConnection() as HttpURLConnection).apply {
                    requestMethod = "GET"
                    connectTimeout = 10_000
                    readTimeout = 15_000
                    setRequestProperty("Client-Agent", "SmartFocusAI:1.2:android")
                }
                if (stConn.responseCode !in 200..299) {
                    return Result.failure(Exception("Could not fetch generated image."))
                }
                stConn.inputStream.bufferedReader().use { it.readText() }
            } finally {
                stConn?.disconnect()
            }

            val genObj = JSONObject(stBody).optJSONArray("generations")?.optJSONObject(0)
                ?: return Result.failure(Exception("Empty generation payload."))
            val imgVal = genObj.optString("img").trim()
            val rawBytes = when {
                imgVal.startsWith("https://") || imgVal.startsWith("http://") -> fetchImageBytes(imgVal, 25_000)
                imgVal.isNotBlank() -> runCatching { Base64.decode(imgVal, Base64.DEFAULT) }.getOrNull()
                else -> null
            } ?: return Result.failure(Exception("Could not download generated image."))

            val bmp = decodeBoundedBitmap(rawBytes, 1280)
                ?: return Result.failure(Exception("Could not decode generated image."))
            try {
                val path = AiTutorStorage.saveCompressedBitmap(context, bmp)
                Result.success(GeneratedImageResult(path, "In-App Free AI (Open Cluster)"))
            } finally {
                bmp.recycle()
            }
        } catch (e: Exception) {
            Result.failure(Exception(e.message ?: "Backup image generation failed."))
        } finally {
            submitConn?.disconnect()
        }
    }

    fun fetchImageBytes(rawUrl: String, readTimeoutMs: Int = 18_000): ByteArray? =
        fetchImageBytesWithStatus(rawUrl, readTimeoutMs).first

    private fun fetchImageBytesWithStatus(
        rawUrl: String,
        readTimeoutMs: Int = 18_000,
        authBearer: String? = null
    ): Pair<ByteArray?, Int> {
        if (!isSafeExternalWebUrl(rawUrl)) return null to -1
        var conn: HttpURLConnection? = null
        return try {
            conn = URL(rawUrl).openConnection() as HttpURLConnection
            conn.instanceFollowRedirects = true
            conn.connectTimeout = 14_000
            conn.readTimeout = readTimeoutMs
            conn.setRequestProperty("User-Agent", "SmartFocusAI/1.3 (Android Study Tutor)")
            conn.setRequestProperty("Accept", "image/webp,image/png,image/jpeg,image/*;q=0.8")
            if (!authBearer.isNullOrBlank()) {
                conn.setRequestProperty("Authorization", "Bearer $authBearer")
            }
            val code = conn.responseCode
            if (code !in 200..299) return null to code
            if (!isAcceptableImageContentType(conn.contentType)) return null to code
            val bytes = conn.inputStream.use { input ->
                val out = ByteArrayOutputStream()
                val buf = ByteArray(8192)
                var total = 0
                while (true) {
                    val n = input.read(buf)
                    if (n == -1) break
                    total += n
                    if (total > MAX_REMOTE_IMAGE_BYTES) return null to code
                    out.write(buf, 0, n)
                }
                out.toByteArray()
            }
            bytes to code
        } catch (_: Exception) {
            null to -1
        } finally {
            conn?.disconnect()
        }
    }

    fun decodeBoundedBitmap(bytes: ByteArray, maxDimPx: Int = 960): Bitmap? {
        return try {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
            val opts = BitmapFactory.Options().apply {
                inSampleSize = AiTutorStorage.calculateInSampleSize(bounds.outWidth, bounds.outHeight, maxDimPx)
            }
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts)
        } catch (_: Exception) {
            null
        }
    }

    /**
     * Saves a local image file to Phone Gallery (`Pictures/SmartFocusAI`) via MediaStore (zero
     * legacy storage permission needed on Android 10–15).
     */
    fun saveLocalImageToGallery(context: Context, localPath: String, titleHint: String = "SmartFocus"): Result<Uri> {
        return try {
            val file = File(localPath)
            if (!file.exists()) return Result.failure(Exception("Image file not found."))
            saveImageBytesToGallery(context, file.readBytes(), titleHint, "image/jpeg", "jpg")
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    /**
     * Downloads a remote web photo URL and saves it directly to Phone Gallery (`Pictures/SmartFocusAI`).
     */
    fun saveRemoteImageToGallery(context: Context, imageUrl: String, titleHint: String = "StudyImage"): Result<Uri> {
        return try {
            val bytes = fetchImageBytes(imageUrl)
                ?: return Result.failure(Exception("Could not download image from web."))
            val bmp = decodeBoundedBitmap(bytes, 1600)
                ?: return Result.failure(Exception("Unsupported image format."))
            val jpegBytes = try {
                ByteArrayOutputStream().use { out ->
                    bmp.compress(Bitmap.CompressFormat.JPEG, 92, out)
                    out.toByteArray()
                }
            } finally {
                bmp.recycle()
            }
            saveImageBytesToGallery(context, jpegBytes, titleHint, "image/jpeg", "jpg")
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    private fun saveImageBytesToGallery(
        context: Context,
        bytes: ByteArray,
        titleHint: String,
        mimeType: String,
        ext: String
    ): Result<Uri> {
        val safeName = sanitizeExportFileName(titleHint, "SmartFocus_Image")
        val fileName = "${safeName}_${System.currentTimeMillis() % 100000}.$ext"
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val resolver = context.contentResolver
            val cv = ContentValues().apply {
                put(MediaStore.Images.Media.DISPLAY_NAME, fileName)
                put(MediaStore.Images.Media.MIME_TYPE, mimeType)
                put(MediaStore.Images.Media.RELATIVE_PATH, "${Environment.DIRECTORY_PICTURES}/SmartFocusAI")
                put(MediaStore.Images.Media.IS_PENDING, 1)
            }
            val uri = resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, cv)
                ?: return Result.failure(Exception("Could not create Gallery entry."))
            try {
                resolver.openOutputStream(uri)?.use { it.write(bytes) }
                    ?: throw Exception("Could not write image data.")
                cv.clear()
                cv.put(MediaStore.Images.Media.IS_PENDING, 0)
                resolver.update(uri, cv, null, null)
                Result.success(uri)
            } catch (e: Exception) {
                runCatching { resolver.delete(uri, null, null) }
                Result.failure(e)
            }
        } else {
            val dir = File(context.getExternalFilesDir(Environment.DIRECTORY_PICTURES), "SmartFocusAI")
            if (!dir.exists()) dir.mkdirs()
            val outFile = File(dir, fileName)
            outFile.writeBytes(bytes)
            Result.success(Uri.fromFile(outFile))
        }
    }
}

internal fun isAcceptableImageContentType(contentType: String?): Boolean {
    val clean = contentType?.substringBefore(';')?.trim()?.lowercase().orEmpty()
    if (clean.isEmpty()) return true
    if (clean.startsWith("image/")) return true
    if (clean == "application/octet-stream" || clean == "binary/octet-stream") return true
    return false
}

/**
 * URL-encodes a prompt segment safely along Unicode code-point boundaries so non-Latin prompts
 * (Hindi, Bengali, Arabic, CJK, emoji) never produce HTTP 414 URI Too Long or broken `%XX` bytes.
 */
internal fun encodeUrlPathBounded(rawPrompt: String, maxEncodedChars: Int = 900): String {
    val clean = rawPrompt.trim().replace(Regex("""\s+"""), " ")
    if (clean.isEmpty() || maxEncodedChars <= 0) return ""
    val out = StringBuilder()
    var i = 0
    while (i < clean.length) {
        val cp = Character.codePointAt(clean, i)
        val piece = String(Character.toChars(cp))
        val enc = URLEncoder.encode(piece, "UTF-8").replace("+", "%20")
        if (out.length + enc.length > maxEncodedChars) break
        out.append(enc)
        i += Character.charCount(cp)
    }
    return out.toString()
}

internal fun sanitizeExportFileName(raw: String, fallback: String): String {
    val cleaned = raw
        .replace(Regex("""[^\p{L}\p{N}\s_-]"""), "")
        .trim()
        .replace(Regex("""\s+"""), "_")
        .take(40)
    return cleaned.ifBlank { fallback }
}

private val imageRefinementPatterns = listOf(
    Regex("""\b(not\s+(good|great|nice|accurate|clear|realistic|right)|looks?\s+(bad|weird|blurry|off|wrong|ugly)|didn'?t\s+like|don'?t\s+like|dislike)\b""", RegexOption.IGNORE_CASE),
    Regex("""\b(make\s+it|make\s+this|draw\s+it|create\s+it|generate\s+it)\s+(much\s+|even\s+|way\s+)?(better|nicer|sharper|clearer|cleaner|prettier|cooler|brighter|darker|more\s+[\p{L}]+|less\s+[\p{L}]+|realistic|detailed|hd|4k|cinematic|colorful|colourful|artistic|anime|cartoon)\b""", RegexOption.IGNORE_CASE),
    Regex("""\b(improve|enhance|upgrade|refine|polish|fix|redo|recreate|regenerate|remake)\s*(it|this|that|the\s+image|the\s+photo|again|please)?\b""", RegexOption.IGNORE_CASE),
    Regex("""\b(try\s+again|generate\s+again|create\s+again|one\s+more|another\s+(one|version|try|attempt)|better\s+(version|quality|image|photo|one))\b""", RegexOption.IGNORE_CASE),
    Regex("""\b(higher\s+(quality|resolution|detail)|more\s+(detailed|realistic|vibrant|beautiful|accurate|natural))\b""", RegexOption.IGNORE_CASE),
    Regex("""\b(achh?a|acch?a|acha|badhiya|badiya|sahi|theek|thik|pasand)\s+(nahi|nhi|na|nai)\b""", RegexOption.IGNORE_CASE),
    Regex("""\b(bekar|bekaar|kharab|kharaab|ganda|blur|ajeeb)\s*(hai|h|bana|bna|lag|laga)?\b""", RegexOption.IGNORE_CASE),
    Regex("""\b(aur|or|thoda|zyada|jyada|bahut|bohot|bilkul)\s+(badhiya|badiya|achh?a|acch?a|achh?e\s*se|acch?e\s*se|better|best|sundar|khubsurat|realistic|real|hd|4k|clear|saaf|sharp|detailed|mast|cool|pyara|dark|bright|colorful|rangeen)\s*(bana\w*|bna\w*|kar\w*|kr\w*)?\b""", RegexOption.IGNORE_CASE),
    Regex("""\b(dobara|dubara|phir\s*se|fir\s*se|wapas|ek\s+aur|naya|nayi|dusra|doosra)\s+(bana\w*|bna\w*|try|generate|create|kar\w*)\b""", RegexOption.IGNORE_CASE),
    Regex("""\b(isko|isse|ise|ye|yeh)\s+(thoda\s+|aur\s+)?(change|edit|improve|update|modify|badal|sudhar|theek|thik|better|realistic|hd|4k|dark|bright|night|day)\w*\b""", RegexOption.IGNORE_CASE),
    Regex("""(अच्छा|अच्छी|बढ़िया|सही|ठीक|पसंद)\s*(नहीं|नही)"""),
    Regex("""(बेकार|खराब|गंदा|धुंधला|अजीब)"""),
    Regex("""(और\s*(बढ़िया|अच्छा|अच्छे\s*से|सुंदर|साफ|रियलिस्टिक|बेहतर|एचडी)|फिर\s*से\s*बना|दोबारा\s*बना|दुबारा\s*बना|एक\s*और\s*बना|दूसरा\s*बना|नया\s*बना|बेहतर\s*बना|सुधार)""")
)

internal fun isImageRefinementRequest(prompt: String): Boolean {
    val cleaned = prompt.trim()
    if (cleaned.isBlank() || cleaned.length > 220) return false
    if (GuruIntentRouter.isPdfExportRequest(cleaned) || GuruIntentRouter.isSlidesExportRequest(cleaned)) {
        return false
    }
    return imageRefinementPatterns.any { it.containsMatchIn(cleaned) }
}

internal fun buildRefinedImagePrompt(
    originalPrompt: String,
    userFeedback: String,
    attemptNumber: Int
): String {
    val base = originalPrompt.trim()
    val fb = userFeedback.trim()
    if (base.isBlank()) return fb
    val boost = when {
        attemptNumber >= 3 -> "masterpiece quality, ultra-sharp 4K detail, balanced studio lighting, rich realistic textures, clean composition, no distortion"
        else -> "significantly improved quality, sharper focus, richer natural lighting, vivid accurate details, clean composition"
    }
    return if (fb.isBlank()) {
        "$base — $boost"
    } else {
        "$base. User improvement request: $fb. ($boost)"
    }.take(650)
}
