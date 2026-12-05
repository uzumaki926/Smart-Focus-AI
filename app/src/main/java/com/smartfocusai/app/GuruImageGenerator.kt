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

enum class ImageGenEngine(val id: String, val label: String, val subtitle: String) {
    AUTO("auto", "Auto (Best Available)", "Uses Gemini/OpenAI key if saved, else Free Pollinations"),
    FREE_POLLINATIONS("pollinations", "Free (Pollinations AI)", "No API key needed · fast HD generation"),
    GEMINI("gemini", "Google Gemini Image", "Uses your saved Google Gemini API key"),
    OPENAI("openai", "OpenAI Image (DALL·E 3)", "Uses your saved OpenAI API key");

    companion object {
        fun fromId(raw: String?): ImageGenEngine =
            entries.firstOrNull { it.id == raw } ?: AUTO
    }
}

data class GeneratedImageResult(
    val localPath: String,
    val engineLabel: String,
    val revisedPrompt: String = ""
)

private const val MAX_REMOTE_IMAGE_BYTES = 10 * 1024 * 1024

/**
 * Real AI Image Generator supporting Google Gemini native image output, OpenAI Images API,
 * and free keyless Pollinations AI — PLUS MediaStore download to Phone Gallery for both
 * generated images and real web search photos.
 */
object GuruImageGenerator {

    fun generate(
        context: Context,
        prompt: String,
        preferredEngine: ImageGenEngine,
        geminiApiKey: String = "",
        openAiApiKey: String = "",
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

        return when (preferredEngine) {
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
                generateViaPollinations(context, finalPrompt, width, height)
            }
            ImageGenEngine.AUTO -> {
                val errors = mutableListOf<String>()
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
                val freeRes = generateViaPollinations(context, finalPrompt, width, height)
                if (freeRes.isSuccess) return freeRes
                errors.add("Free engine: ${freeRes.exceptionOrNull()?.message}")
                Result.failure(Exception(errors.lastOrNull() ?: "Image generation failed."))
            }
        }
    }

    private fun generateViaGemini(
        context: Context,
        apiKey: String,
        prompt: String
    ): Result<GeneratedImageResult> {
        val models = listOf("gemini-2.0-flash-preview-image-generation", "gemini-2.0-flash-exp-image-generation")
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
        var conn: HttpURLConnection? = null
        return try {
            conn = URL("https://api.openai.com/v1/images/generations").openConnection() as HttpURLConnection
            conn.requestMethod = "POST"
            conn.connectTimeout = 20_000
            conn.readTimeout = 70_000
            conn.doOutput = true
            conn.setRequestProperty("Content-Type", "application/json; charset=UTF-8")
            conn.setRequestProperty("Authorization", "Bearer $apiKey")

            val payload = JSONObject()
                .put("model", "dall-e-3")
                .put("prompt", prompt)
                .put("n", 1)
                .put("size", "1024x1024")
                .put("response_format", "b64_json")

            conn.outputStream.use { it.write(payload.toString().toByteArray(Charsets.UTF_8)) }
            val code = conn.responseCode
            val body = if (code in 200..299) {
                conn.inputStream.bufferedReader().use { it.readText() }
            } else {
                conn.errorStream?.bufferedReader()?.use { it.readText() } ?: "HTTP $code"
            }
            if (code !in 200..299) {
                throw Exception(redactSecret("OpenAI HTTP $code: ${body.take(180)}", apiKey))
            }
            val dataObj = JSONObject(body).optJSONArray("data")?.optJSONObject(0)
                ?: throw Exception("Empty OpenAI image response.")
            val b64 = dataObj.optString("b64_json")
            val revised = dataObj.optString("revised_prompt")
            val bytes = if (b64.isNotBlank()) {
                Base64.decode(b64, Base64.DEFAULT)
            } else {
                val imgUrl = dataObj.optString("url")
                fetchImageBytes(imgUrl) ?: throw Exception("Could not download OpenAI image.")
            }
            val bmp = decodeBoundedBitmap(bytes, 1280)
                ?: throw Exception("Could not decode OpenAI image.")
            try {
                val path = AiTutorStorage.saveCompressedBitmap(context, bmp)
                Result.success(GeneratedImageResult(path, "OpenAI DALL·E 3", revised))
            } finally {
                bmp.recycle()
            }
        } catch (e: Exception) {
            Result.failure(Exception(redactSecret(e.message ?: "OpenAI image failed.", apiKey)))
        } finally {
            conn?.disconnect()
        }
    }

    private fun generateViaPollinations(
        context: Context,
        prompt: String,
        width: Int,
        height: Int
    ): Result<GeneratedImageResult> {
        return try {
            val encoded = URLEncoder.encode(prompt, "UTF-8").replace("+", "%20")
            val w = width.coerceIn(512, 1280)
            val h = height.coerceIn(512, 1280)
            val seed = (System.currentTimeMillis() % 999999L).toInt()
            val url = "https://image.pollinations.ai/prompt/$encoded?width=$w&height=$h&seed=$seed&nologo=true"
            val bytes = fetchImageBytes(url, readTimeoutMs = 55_000)
                ?: throw Exception("Free image service is temporarily busy. Try again or connect Gemini/OpenAI key.")
            val bmp = decodeBoundedBitmap(bytes, 1280)
                ?: throw Exception("Invalid image response from free image service.")
            try {
                val path = AiTutorStorage.saveCompressedBitmap(context, bmp)
                Result.success(GeneratedImageResult(path, "Pollinations AI (Free)"))
            } finally {
                bmp.recycle()
            }
        } catch (e: Exception) {
            Result.failure(Exception(e.message ?: "Image generation failed."))
        }
    }

    fun fetchImageBytes(rawUrl: String, readTimeoutMs: Int = 18_000): ByteArray? {
        if (!isSafeExternalWebUrl(rawUrl)) return null
        var conn: HttpURLConnection? = null
        return try {
            conn = URL(rawUrl).openConnection() as HttpURLConnection
            conn.instanceFollowRedirects = true
            conn.connectTimeout = 12_000
            conn.readTimeout = readTimeoutMs
            conn.setRequestProperty("User-Agent", "SmartFocusAI/1.3 (Android Study Tutor)")
            conn.setRequestProperty("Accept", "image/webp,image/png,image/jpeg,image/*;q=0.8")
            if (conn.responseCode !in 200..299) return null
            conn.inputStream.use { input ->
                val out = ByteArrayOutputStream()
                val buf = ByteArray(8192)
                var total = 0
                while (true) {
                    val n = input.read(buf)
                    if (n == -1) break
                    total += n
                    if (total > MAX_REMOTE_IMAGE_BYTES) return null
                    out.write(buf, 0, n)
                }
                out.toByteArray()
            }
        } catch (_: Exception) {
            null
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

internal fun sanitizeExportFileName(raw: String, fallback: String): String {
    val cleaned = raw
        .replace(Regex("""[^\p{L}\p{N}\s_-]"""), "")
        .trim()
        .replace(Regex("""\s+"""), "_")
        .take(40)
    return cleaned.ifBlank { fallback }
}
