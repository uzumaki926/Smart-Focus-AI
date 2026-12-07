package com.smartfocusai.app

import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.MediaScannerConnection
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import java.io.ByteArrayOutputStream
import java.io.File
import java.net.HttpURLConnection
import java.net.URL

private const val MAX_REMOTE_IMAGE_BYTES = 12 * 1024 * 1024
private const val MAX_IMAGE_REDIRECT_HOPS = 4

/**
 * Lightweight web-media helper for downloading, decoding, and saving educational
 * diagrams & photos fetched from the web (Tavily / Wikipedia / Wikimedia Commons / Openverse)
 * as well as local chat attachments and ≤720p study diagrams.
 */
object GuruWebMediaHelper {

    fun fetchImageBytes(rawUrl: String, readTimeoutMs: Int = 18_000): ByteArray? {
        var currentUrl = rawUrl.trim()
        for (hop in 0..MAX_IMAGE_REDIRECT_HOPS) {
            if (!isSafeExternalWebUrl(currentUrl)) return null
            var conn: HttpURLConnection? = null
            try {
                conn = URL(currentUrl).openConnection() as HttpURLConnection
                // Validate every redirect destination manually to prevent SSRF via open redirects.
                conn.instanceFollowRedirects = false
                conn.connectTimeout = 12_000
                conn.readTimeout = readTimeoutMs
                conn.setRequestProperty("User-Agent", "SmartFocusAI/1.2 (Android Study Tutor)")
                conn.setRequestProperty("Accept", "image/webp,image/png,image/jpeg,image/*;q=0.8")
                val code = conn.responseCode
                if (code in listOf(301, 302, 303, 307, 308)) {
                    val loc = conn.getHeaderField("Location")?.trim().orEmpty()
                    if (loc.isEmpty() || hop == MAX_IMAGE_REDIRECT_HOPS) return null
                    currentUrl = runCatching { URL(URL(currentUrl), loc).toString() }.getOrNull() ?: return null
                    continue
                }
                if (code !in 200..299) return null
                if (!isAcceptableImageContentType(conn.contentType)) return null
                return conn.inputStream.use { input ->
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
                return null
            } finally {
                conn?.disconnect()
            }
        }
        return null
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
     * Saves a local image file to Phone Gallery (`Pictures/SmartFocusAI`) via MediaStore
     * (no legacy storage permission required on Android 10–15).
     */
    fun saveLocalImageToGallery(context: Context, localPath: String, titleHint: String = "SmartFocus"): Result<Uri> {
        return try {
            val file = File(localPath)
            if (!file.exists()) return Result.failure(Exception("Image file not found."))
            val isPng = localPath.endsWith(".png", ignoreCase = true)
            saveImageBytesToGallery(
                context,
                file.readBytes(),
                titleHint,
                if (isPng) "image/png" else "image/jpeg",
                if (isPng) "png" else "jpg"
            )
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    /**
     * Downloads a remote educational web photo/diagram URL and saves it to Phone Gallery
     * (`Pictures/SmartFocusAI`).
     */
    fun saveRemoteImageToGallery(context: Context, imageUrl: String, titleHint: String = "StudyDiagram"): Result<Uri> {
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
            runCatching {
                MediaScannerConnection.scanFile(
                    context.applicationContext,
                    arrayOf(outFile.absolutePath),
                    arrayOf(mimeType),
                    null
                )
            }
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

internal fun sanitizeExportFileName(raw: String, fallback: String): String {
    val cleaned = raw
        .replace(Regex("""[^\p{L}\p{N}\s_-]"""), "")
        .trim()
        .replace(Regex("""\s+"""), "_")
        .take(40)
    return cleaned.ifBlank { fallback }
}
