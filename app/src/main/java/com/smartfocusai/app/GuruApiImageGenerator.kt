package com.smartfocusai.app

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.util.Base64

internal enum class DedicatedImageProvider(
    val id: String,
    val displayName: String,
    val signupUrl: String,
    val autoModelSummary: String
) {
    CLOUDFLARE(
        id = "cloudflare",
        displayName = "Cloudflare Workers AI",
        signupUrl = "https://dash.cloudflare.com/?to=/:account/ai/workers-ai",
        autoModelSummary = "FLUX.1-schnell (auto backup: Lucid Origin, SDXL)"
    ),
    POLLINATIONS(
        id = "pollinations",
        displayName = "Pollinations.ai",
        signupUrl = "https://enter.pollinations.ai",
        autoModelSummary = "FLUX (auto backup: Z-Image, FLUX Klein)"
    ),
    HUGGINGFACE(
        id = "huggingface",
        displayName = "Hugging Face",
        signupUrl = "https://huggingface.co/settings/tokens",
        autoModelSummary = "FLUX.1-schnell (auto backup: SDXL, FLUX.1-dev)"
    )
}

internal data class ParsedImageApiConfig(
    val provider: DedicatedImageProvider,
    val token: String,
    val accountId: String = ""
) {
    val needsAccountId: Boolean
        get() = provider == DedicatedImageProvider.CLOUDFLARE && accountId.isBlank()

    val isComplete: Boolean
        get() = token.isNotBlank() && !needsAccountId
}

internal data class GeneratedImageResult(
    val localPath: String,
    val engineLabel: String,
    val revisedPrompt: String = ""
)

private const val MAX_API_GEN_IMAGE_BYTES = 12 * 1024 * 1024

/**
 * Strictly **API-Key-Only** AI Image Generator (zero keyless/public third-party relays).
 *
 * Automatically tries the user's connected API keys in priority order:
 * 1. Dedicated Image API key (Cloudflare Workers AI, Hugging Face `hf_...`, or Pollinations `sk_...`)
 * 2. Saved Cloudflare Workers AI chat key + Account ID (`FLUX.1-schnell` / `Lucid Origin` / `SDXL`)
 * 3. Saved Google Gemini API key (`gemini-nano-banana-2.1`, `gemini-3.1-flash-lite-image`, `gemini-3.1-flash-image`, `gemini-3-pro-image`)
 * 4. Saved OpenAI API key (`gpt-image-2.5-flare`, `gpt-image-2.5-sunburst`, `gpt-image-2`, `gpt-image-1.5`)
 * 5. Saved OpenRouter API key (Unified Image API `POST /api/v1/images` with live `:free` discovery first)
 */
internal object GuruApiImageGenerator {

    const val CLOUDFLARE_KEY_URL = "https://dash.cloudflare.com/?to=/:account/ai/workers-ai"
    const val HUGGINGFACE_KEY_URL = "https://huggingface.co/settings/tokens"
    const val POLLINATIONS_KEY_URL = "https://enter.pollinations.ai"

    /**
     * Auto-detects the image generation provider from the pasted dedicated API key so the user
     * only needs a single key box (optional Account ID only for Cloudflare).
     * Also supports pasting `accountId:apiToken` directly for Cloudflare.
     */
    fun parseDedicatedImageApiConfig(
        rawKey: String,
        rawCloudflareAccountId: String = ""
    ): ParsedImageApiConfig? {
        val clean = rawKey.trim()
        if (clean.isEmpty()) return null

        val lower = clean.lowercase()
        if (lower.startsWith("hf_")) {
            return ParsedImageApiConfig(DedicatedImageProvider.HUGGINGFACE, clean)
        }
        if (lower.startsWith("sk_") || lower.startsWith("pk_")) {
            return ParsedImageApiConfig(DedicatedImageProvider.POLLINATIONS, clean)
        }

        val colonIdx = clean.indexOf(':')
        if (colonIdx in 16..48 && colonIdx < clean.length - 8) {
            val possibleAcc = clean.substring(0, colonIdx).trim()
            val possibleTok = clean.substring(colonIdx + 1).trim()
            if (possibleAcc.all { it.isLetterOrDigit() || it == '-' || it == '_' } && possibleTok.isNotBlank()) {
                return ParsedImageApiConfig(
                    provider = DedicatedImageProvider.CLOUDFLARE,
                    token = possibleTok,
                    accountId = possibleAcc
                )
            }
        }

        return ParsedImageApiConfig(
            provider = DedicatedImageProvider.CLOUDFLARE,
            token = clean,
            accountId = rawCloudflareAccountId.trim()
        )
    }

    fun hasAnyImageCapableApiKey(
        dedicatedImageKey: String,
        dedicatedCfAccountId: String,
        savedKeys: Map<String, String>,
        savedChatCfAccountId: String
    ): Boolean {
        val dedicated = parseDedicatedImageApiConfig(dedicatedImageKey, dedicatedCfAccountId)
        if (dedicated?.isComplete == true) return true
        if (!savedKeys["cloudflare"].isNullOrBlank() && savedChatCfAccountId.isNotBlank()) return true
        if (!savedKeys["gemini"].isNullOrBlank()) return true
        if (!savedKeys["openai"].isNullOrBlank()) return true
        if (!savedKeys["openrouter"].isNullOrBlank()) return true
        return false
    }

    fun generate(
        context: Context,
        prompt: String,
        preferredProviderId: String = "",
        dedicatedImageKey: String = "",
        dedicatedCfAccountId: String = "",
        savedKeys: Map<String, String> = emptyMap(),
        savedChatCfAccountId: String = "",
        isCancelled: () -> Boolean = { false }
    ): Result<GeneratedImageResult> {
        val cleanPrompt = prompt.trim().take(2_000)
        if (cleanPrompt.isBlank()) {
            return Result.failure(Exception("Image prompt is empty."))
        }

        val errors = mutableListOf<String>()

        // 1. Dedicated Image Generation API Key (always highest priority if configured)
        val dedicated = parseDedicatedImageApiConfig(dedicatedImageKey, dedicatedCfAccountId)
        if (dedicated != null && dedicated.isComplete) {
            if (isCancelled()) return Result.failure(Exception("Generation stopped."))
            val res = when (dedicated.provider) {
                DedicatedImageProvider.CLOUDFLARE ->
                    generateViaCloudflare(context, dedicated.accountId, dedicated.token, cleanPrompt, isCancelled)
                DedicatedImageProvider.HUGGINGFACE ->
                    generateViaHuggingFace(context, dedicated.token, cleanPrompt, isCancelled)
                DedicatedImageProvider.POLLINATIONS ->
                    generateViaPollinationsKey(context, dedicated.token, cleanPrompt, isCancelled)
            }
            if (res.isSuccess) return res
            errors.add("${dedicated.provider.displayName}: ${res.exceptionOrNull()?.message.orEmpty()}")
        } else if (dedicated != null && dedicated.needsAccountId) {
            errors.add("Cloudflare Image key needs your Account ID in Settings.")
        }

        // 2. User's connected chat API providers that support image generation (preferred first)
        val baseOrder = listOf("cloudflare", "gemini", "openai", "openrouter")
        val ordered = buildList {
            if (preferredProviderId in baseOrder) add(preferredProviderId)
            baseOrder.forEach { if (it !in this) add(it) }
        }

        for (pid in ordered) {
            if (isCancelled()) return Result.failure(Exception("Generation stopped."))
            val key = savedKeys[pid]?.trim().orEmpty()
            if (key.isEmpty()) continue
            val res = when (pid) {
                "cloudflare" -> {
                    val acc = savedChatCfAccountId.trim()
                    if (acc.isEmpty()) continue
                    // Avoid repeating exact same token/account as dedicated key
                    if (dedicated?.provider == DedicatedImageProvider.CLOUDFLARE &&
                        dedicated.token == key && dedicated.accountId == acc
                    ) continue
                    generateViaCloudflare(context, acc, key, cleanPrompt, isCancelled)
                }
                "gemini" -> generateViaGemini(context, key, cleanPrompt, isCancelled)
                "openai" -> generateViaOpenAi(context, key, cleanPrompt, isCancelled)
                "openrouter" -> generateViaOpenRouter(context, key, cleanPrompt, isCancelled)
                else -> continue
            }
            if (res.isSuccess) return res
            val label = when (pid) {
                "cloudflare" -> "Cloudflare"
                "gemini" -> "Gemini"
                "openai" -> "OpenAI"
                "openrouter" -> "OpenRouter"
                else -> pid
            }
            errors.add("$label: ${res.exceptionOrNull()?.message.orEmpty()}")
        }

        if (errors.isEmpty()) {
            return Result.failure(
                Exception(
                    "Image generation ke liye koi image-capable API key connected nahi hai. " +
                        "Settings me Dedicated Image API Key (Cloudflare free FLUX / Hugging Face / Pollinations) " +
                        "ya Gemini / OpenAI / OpenRouter API key add karein."
                )
            )
        }
        return Result.failure(Exception(errors.first().take(320)))
    }

    private fun generateViaCloudflare(
        context: Context,
        accountId: String,
        apiToken: String,
        prompt: String,
        isCancelled: () -> Boolean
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
            if (isCancelled()) return Result.failure(Exception("Generation stopped."))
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
                    setRequestProperty("User-Agent", "SmartFocusAI/1.5 (Android Study Tutor)")
                }
                val payload = JSONObject().put("prompt", prompt.take(2_000))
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
                    lastError = redactSecret(redactSecret("HTTP $code: ${errText.take(180)}", apiToken), cleanAcc)
                    if (code == 401 || code == 403) break
                    continue
                }
                val rawBytes = readBoundedStream(conn)
                val imgBytes = if (contentType.contains("json") || rawBytes.firstOrNull() == '{'.code.toByte()) {
                    val root = JSONObject(String(rawBytes, Charsets.UTF_8))
                    val b64 = root.optJSONObject("result")?.optString("image").orEmpty()
                        .ifBlank { root.optString("image").orEmpty() }
                    if (b64.isBlank()) {
                        lastError = "Empty Cloudflare response for $friendlyName."
                        null
                    } else {
                        Base64.getMimeDecoder().decode(b64)
                    }
                } else {
                    rawBytes
                }
                if (imgBytes == null || imgBytes.isEmpty()) continue
                val saved = decodeAndSaveBitmap(context, imgBytes)
                if (saved != null) {
                    return Result.success(GeneratedImageResult(saved, "Cloudflare AI · $friendlyName"))
                }
                lastError = "Could not decode Cloudflare image."
            } catch (e: Exception) {
                lastError = redactSecret(redactSecret(e.message ?: "Cloudflare image error.", apiToken), cleanAcc)
            } finally {
                conn?.disconnect()
            }
        }
        return Result.failure(Exception(lastError))
    }

    private fun generateViaGemini(
        context: Context,
        apiKey: String,
        prompt: String,
        isCancelled: () -> Boolean
    ): Result<GeneratedImageResult> {
        val models = listOf(
            "gemini-nano-banana-2.1" to "Nano Banana 2.1",
            "gemini-3.1-flash-lite-image" to "Gemini 3.1 Flash Lite Image",
            "gemini-3.1-flash-image" to "Gemini 3.1 Flash Image",
            "gemini-3-pro-image" to "Gemini 3 Pro Image"
        )
        var lastError = "Gemini image model unavailable."
        for ((model, label) in models) {
            if (isCancelled()) return Result.failure(Exception("Generation stopped."))
            var conn: HttpURLConnection? = null
            try {
                val encodedModel = URLEncoder.encode(model, "UTF-8")
                val url = "https://generativelanguage.googleapis.com/v1beta/models/$encodedModel:generateContent"
                conn = (URL(url).openConnection() as HttpURLConnection).apply {
                    requestMethod = "POST"
                    connectTimeout = 20_000
                    readTimeout = 70_000
                    doOutput = true
                    setRequestProperty("Content-Type", "application/json; charset=UTF-8")
                    setRequestProperty("x-goog-api-key", apiKey)
                }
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
                    if (code == 401 || code == 403) break
                    continue
                }
                val parsed = extractGeminiImageBase64(body)
                if (parsed != null) {
                    val bytes = Base64.getMimeDecoder().decode(parsed.first)
                    val saved = decodeAndSaveBitmap(context, bytes)
                    if (saved != null) {
                        return Result.success(GeneratedImageResult(saved, "Google Gemini · $label", parsed.second))
                    }
                }
                lastError = "Gemini returned no image data."
            } catch (e: Exception) {
                lastError = redactSecret(e.message ?: "Gemini image request failed.", apiKey)
            } finally {
                conn?.disconnect()
            }
        }
        return Result.failure(Exception(lastError))
    }

    private fun generateViaOpenAi(
        context: Context,
        apiKey: String,
        prompt: String,
        isCancelled: () -> Boolean
    ): Result<GeneratedImageResult> {
        val models = listOf(
            "gpt-image-2.5-flare",
            "gpt-image-2.5-sunburst",
            "gpt-image-2",
            "gpt-image-1.5",
            "gpt-image-1"
        )
        var lastError = "OpenAI image model unavailable."
        for (model in models) {
            if (isCancelled()) return Result.failure(Exception("Generation stopped."))
            var conn: HttpURLConnection? = null
            try {
                conn = (URL("https://api.openai.com/v1/images/generations").openConnection() as HttpURLConnection).apply {
                    requestMethod = "POST"
                    connectTimeout = 20_000
                    readTimeout = 75_000
                    doOutput = true
                    setRequestProperty("Content-Type", "application/json; charset=UTF-8")
                    setRequestProperty("Authorization", "Bearer $apiKey")
                }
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
                    lastError = redactSecret("HTTP $code: ${body.take(180)}", apiKey)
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
                    Base64.getMimeDecoder().decode(b64)
                } else {
                    GuruWebMediaHelper.fetchImageBytes(dataObj.optString("url"), readTimeoutMs = 30_000)
                }
                if (bytes != null) {
                    val saved = decodeAndSaveBitmap(context, bytes)
                    if (saved != null) {
                        return Result.success(GeneratedImageResult(saved, "OpenAI · $model", revised))
                    }
                }
                lastError = "Could not decode OpenAI image."
            } catch (e: Exception) {
                lastError = redactSecret(e.message ?: "OpenAI image failed.", apiKey)
            } finally {
                conn?.disconnect()
            }
        }
        return Result.failure(Exception(lastError))
    }

    /**
     * Generates via OpenRouter's Unified Image API (`POST /api/v1/images`), discovering any
     * currently available image models dynamically (preferring free models when present).
     */
    private fun generateViaOpenRouter(
        context: Context,
        apiKey: String,
        prompt: String,
        isCancelled: () -> Boolean
    ): Result<GeneratedImageResult> {
        val candidates = discoverOpenRouterImageModels(apiKey).ifEmpty {
            listOf(
                "black-forest-labs/flux.2-klein-4b",
                "google/gemini-3.1-flash-lite-image",
                "google/gemini-3.1-flash-image"
            )
        }
        var lastError = "No image generation model succeeded on OpenRouter (free accounts may need credits or a free Cloudflare/Hugging Face key)."
        for (modelId in candidates.take(4)) {
            if (isCancelled()) return Result.failure(Exception("Generation stopped."))
            var conn: HttpURLConnection? = null
            try {
                conn = (URL("https://openrouter.ai/api/v1/images").openConnection() as HttpURLConnection).apply {
                    requestMethod = "POST"
                    connectTimeout = 20_000
                    readTimeout = 75_000
                    doOutput = true
                    setRequestProperty("Content-Type", "application/json; charset=UTF-8")
                    setRequestProperty("Authorization", "Bearer $apiKey")
                    setRequestProperty("HTTP-Referer", "https://github.com/uzumaki926/Smart-Focus-AI")
                    setRequestProperty("X-Title", "Smart Focus AI")
                }
                val payload = JSONObject()
                    .put("model", modelId)
                    .put("prompt", prompt)
                conn.outputStream.use { it.write(payload.toString().toByteArray(Charsets.UTF_8)) }
                val code = conn.responseCode
                val body = if (code in 200..299) {
                    conn.inputStream.bufferedReader().use { it.readText() }
                } else {
                    conn.errorStream?.bufferedReader()?.use { it.readText() } ?: "HTTP $code"
                }
                if (code !in 200..299) {
                    lastError = redactSecret("HTTP $code: ${body.take(180)}", apiKey)
                    if (code == 401 || code == 403) break
                    continue
                }
                val dataObj = JSONObject(body).optJSONArray("data")?.optJSONObject(0) ?: continue
                val b64 = dataObj.optString("b64_json")
                val bytes = if (b64.isNotBlank()) {
                    Base64.getMimeDecoder().decode(b64)
                } else {
                    GuruWebMediaHelper.fetchImageBytes(dataObj.optString("url"), readTimeoutMs = 30_000)
                }
                if (bytes != null) {
                    val saved = decodeAndSaveBitmap(context, bytes)
                    if (saved != null) {
                        val short = AiAutoModelRouter.shortModelName(modelId)
                        return Result.success(GeneratedImageResult(saved, "OpenRouter · $short"))
                    }
                }
            } catch (e: Exception) {
                lastError = redactSecret(e.message ?: "OpenRouter image error.", apiKey)
            } finally {
                conn?.disconnect()
            }
        }
        return Result.failure(Exception(lastError))
    }

    internal fun parseOpenRouterImageModels(jsonBody: String): List<String> = runCatching {
        val data = JSONObject(jsonBody).optJSONArray("data") ?: return emptyList()
        val scored = mutableListOf<Pair<String, Int>>()
        for (i in 0 until data.length()) {
            val item = data.optJSONObject(i) ?: continue
            val id = item.optString("id").trim()
            if (id.isEmpty()) continue
            val lower = id.lowercase()
            val pricing = item.optJSONObject("pricing")
            val isFree = lower.endsWith(":free") ||
                (pricing?.optString("image", "").orEmpty().toDoubleOrNull()?.let { it == 0.0 } == true)
            var score = if (isFree) 200 else 50
            if (lower.contains("flux")) score += 25
            if (lower.contains("gemini") || lower.contains("nano-banana")) score += 22
            if (lower.contains("seedream")) score += 18
            if (lower.contains("schnell") || lower.contains("lite") || lower.contains("klein")) score += 10
            scored.add(id to score)
        }
        scored.sortedByDescending { it.second }.map { it.first }
    }.getOrDefault(emptyList())

    private fun discoverOpenRouterImageModels(apiKey: String): List<String> {
        var conn: HttpURLConnection? = null
        return try {
            conn = (URL("https://openrouter.ai/api/v1/images/models").openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 8_000
                readTimeout = 10_000
                setRequestProperty("Authorization", "Bearer $apiKey")
            }
            if (conn.responseCode !in 200..299) return emptyList()
            val body = conn.inputStream.bufferedReader().use { it.readText() }
            parseOpenRouterImageModels(body)
        } catch (_: Exception) {
            emptyList()
        } finally {
            conn?.disconnect()
        }
    }

    private fun generateViaHuggingFace(
        context: Context,
        apiKey: String,
        prompt: String,
        isCancelled: () -> Boolean
    ): Result<GeneratedImageResult> {
        val models = listOf(
            "black-forest-labs/FLUX.1-schnell" to "FLUX.1-schnell",
            "stabilityai/stable-diffusion-xl-base-1.0" to "SDXL",
            "black-forest-labs/FLUX.1-dev" to "FLUX.1-dev"
        )
        var lastError = "Hugging Face image model unavailable."
        for ((modelId, label) in models) {
            if (isCancelled()) return Result.failure(Exception("Generation stopped."))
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
                    setRequestProperty("User-Agent", "SmartFocusAI/1.5 (Android Study Tutor)")
                }
                val payload = JSONObject().put("inputs", prompt.take(1_000))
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
                    lastError = "Hugging Face $label is warming up or returned non-image data."
                    continue
                }
                val bytes = readBoundedStream(conn)
                val saved = decodeAndSaveBitmap(context, bytes)
                if (saved != null) {
                    return Result.success(GeneratedImageResult(saved, "Hugging Face · $label"))
                }
                lastError = "Could not decode Hugging Face image."
            } catch (e: Exception) {
                lastError = redactSecret(e.message ?: "Hugging Face image error.", apiKey)
            } finally {
                conn?.disconnect()
            }
        }
        return Result.failure(Exception(lastError))
    }

    private fun generateViaPollinationsKey(
        context: Context,
        apiKey: String,
        prompt: String,
        isCancelled: () -> Boolean
    ): Result<GeneratedImageResult> {
        val encoded = URLEncoder.encode(prompt.take(700), "UTF-8").replace("+", "%20")
        val baseSeed = (System.currentTimeMillis() % 999_999L).toInt()
        val models = listOf("flux" to "FLUX", "zimage" to "Z-Image", "klein" to "FLUX Klein")
        var lastError = "Pollinations API image model unavailable."
        for ((idx, pair) in models.withIndex()) {
            if (isCancelled()) return Result.failure(Exception("Generation stopped."))
            val (modelId, label) = pair
            var conn: HttpURLConnection? = null
            try {
                val url = "https://gen.pollinations.ai/image/$encoded?model=$modelId&width=1024&height=1024&seed=${baseSeed + idx}&nologo=true"
                conn = (URL(url).openConnection() as HttpURLConnection).apply {
                    requestMethod = "GET"
                    instanceFollowRedirects = true
                    connectTimeout = 15_000
                    readTimeout = 50_000
                    setRequestProperty("Authorization", "Bearer $apiKey")
                    setRequestProperty("Accept", "image/jpeg, image/png, image/webp, image/*")
                    setRequestProperty("User-Agent", "SmartFocusAI/1.5 (Android Study Tutor)")
                }
                val code = conn.responseCode
                if (code !in 200..299) {
                    lastError = when (code) {
                        401, 403 -> "Invalid Pollinations API key (HTTP $code)."
                        402 -> "Pollinations free Pollen balance exhausted (HTTP 402)."
                        429 -> "Pollinations rate limit reached (HTTP 429)."
                        else -> "Pollinations $label returned HTTP $code."
                    }
                    if (code == 401 || code == 402 || code == 403) break
                    continue
                }
                if (!isAcceptableImageContentType(conn.contentType)) {
                    lastError = "Pollinations $label returned non-image data."
                    continue
                }
                val bytes = readBoundedStream(conn)
                val saved = decodeAndSaveBitmap(context, bytes)
                if (saved != null) {
                    return Result.success(GeneratedImageResult(saved, "Pollinations API · $label"))
                }
                lastError = "Invalid image data from Pollinations ($label)."
            } catch (e: Exception) {
                lastError = redactSecret(e.message ?: "Pollinations API error.", apiKey)
            } finally {
                conn?.disconnect()
            }
        }
        return Result.failure(Exception(redactSecret(lastError, apiKey)))
    }

    /** Extracts `(base64Image, optionalCaption)` from a Gemini `:generateContent` response JSON. */
    internal fun extractGeminiImageBase64(responseBody: String): Pair<String, String>? = runCatching {
        val parts = JSONObject(responseBody)
            .optJSONArray("candidates")
            ?.optJSONObject(0)
            ?.optJSONObject("content")
            ?.optJSONArray("parts") ?: return null
        var caption = ""
        var b64Found = ""
        for (i in 0 until parts.length()) {
            val p = parts.optJSONObject(i) ?: continue
            if (p.optBoolean("thought", false)) continue
            val txt = p.optString("text").trim()
            if (txt.isNotBlank()) caption = txt
            val inline = p.optJSONObject("inlineData") ?: p.optJSONObject("inline_data")
            val b64 = inline?.optString("data").orEmpty()
            if (b64.isNotBlank() && b64Found.isBlank()) {
                b64Found = b64
            }
        }
        if (b64Found.isNotBlank()) b64Found to caption else null
    }.getOrNull()

    private fun readBoundedStream(conn: HttpURLConnection): ByteArray =
        conn.inputStream.use { input ->
            val out = ByteArrayOutputStream()
            val buf = ByteArray(8192)
            var total = 0
            while (true) {
                val n = input.read(buf)
                if (n == -1) break
                total += n
                if (total > MAX_API_GEN_IMAGE_BYTES) throw Exception("Generated image exceeded 12 MB limit.")
                out.write(buf, 0, n)
            }
            out.toByteArray()
        }

    private fun decodeAndSaveBitmap(context: Context, bytes: ByteArray): String? {
        val bmp = GuruWebMediaHelper.decodeBoundedBitmap(bytes, 1440) ?: return null
        if (bmp.width < 32 || bmp.height < 32) {
            bmp.recycle()
            return null
        }
        return try {
            AiTutorStorage.saveCompressedBitmap(context, bmp)
        } finally {
            bmp.recycle()
        }
    }
}
