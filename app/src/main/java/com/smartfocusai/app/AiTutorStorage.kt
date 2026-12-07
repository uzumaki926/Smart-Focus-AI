package com.smartfocusai.app

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.net.Uri
import androidx.exifinterface.media.ExifInterface
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.UUID

private const val MAX_RAW_IMAGE_BYTES = 20L * 1024L * 1024L
private const val MAX_SAVED_IMAGE_DIM = 2048
private const val JPEG_QUALITY_DEFAULT = 88
private const val MAX_SAVED_JPEG_BYTES = 1_500_000 // keeps crisp textbook photos compatible with 4 MB API base64 caps
private const val LEGACY_TUTOR_PREFS = "smart_focus_ai_tutor"
private const val LEGACY_CHATS_KEY = "saved_chats"

/**
 * Atomic file-based storage for AI Tutor chats and bounded, compressed image attachments.
 * Keeps large chat histories and 100k-char document transcripts out of SharedPreferences XML.
 */
internal object AiTutorStorage {

    private val ioLock = Any()

    private fun chatsFile(context: Context): File {
        val dir = File(context.applicationContext.filesDir, "guru_chats")
        if (!dir.exists()) dir.mkdirs()
        return File(dir, "chats.json")
    }

    private fun imagesDir(context: Context): File {
        val dir = File(context.applicationContext.filesDir, "guru_images")
        if (!dir.exists()) dir.mkdirs()
        return dir
    }

    fun loadChats(context: Context): List<GuruChat> = synchronized(ioLock) {
        val file = chatsFile(context)
        if (file.exists()) {
            val raw = runCatching { file.readText(Charsets.UTF_8) }.getOrNull()
            return parseChatsJson(raw)
        }

        // One-time migration from legacy SharedPreferences storage
        val legacyPrefs = context.applicationContext.getSharedPreferences(LEGACY_TUTOR_PREFS, Context.MODE_PRIVATE)
        val legacyJson = legacyPrefs.getString(LEGACY_CHATS_KEY, null)
        if (!legacyJson.isNullOrBlank()) {
            val migrated = parseChatsJson(legacyJson)
            saveChats(context, migrated)
            legacyPrefs.edit().remove(LEGACY_CHATS_KEY).apply()
            return migrated
        }
        emptyList()
    }

    fun saveChats(context: Context, chats: List<GuruChat>) = synchronized(ioLock) {
        val file = chatsFile(context)
        val tmp = File(file.parentFile, "chats.json.tmp")
        try {
            tmp.writeText(serializeChatsJson(chats), Charsets.UTF_8)
            if (!tmp.renameTo(file)) {
                file.writeText(tmp.readText(Charsets.UTF_8), Charsets.UTF_8)
                tmp.delete()
            }
        } catch (_: Exception) {
            runCatching { tmp.delete() }
        }
    }

    fun deleteImageFileIfUnreferenced(
        context: Context,
        path: String?,
        chats: List<GuruChat>
    ) {
        if (path.isNullOrBlank()) return
        val stillUsed = chats.any { chat -> chat.messages.any { path in it.allImagePaths } }
        if (!stillUsed) {
            val file = File(path)
            val baseDir = imagesDir(context)
            runCatching {
                if (file.canonicalPath.startsWith(baseDir.canonicalPath)) {
                    file.delete()
                }
            }
        }
    }

    fun deleteImagesForChat(context: Context, removedChat: GuruChat, remainingChats: List<GuruChat>) {
        deleteAttachmentsForChat(context, removedChat, remainingChats)
    }

    /** Deletes unreferenced image, PDF, and PPTX/slide files owned by Smart Focus AI when a chat is deleted. */
    fun deleteAttachmentsForChat(context: Context, removedChat: GuruChat, remainingChats: List<GuruChat>) {
        removedChat.messages.flatMap { it.allImagePaths }.distinct().forEach { path ->
            deleteImageFileIfUnreferenced(context, path, remainingChats)
        }
        val appFilesRoot = runCatching { context.filesDir.canonicalPath }.getOrNull()
        val appCacheRoot = runCatching { context.cacheDir.canonicalPath }.getOrNull()
        val extFilesRoot = runCatching { context.getExternalFilesDir(null)?.canonicalPath }.getOrNull()
        val allowedRoots = listOfNotNull(appFilesRoot, appCacheRoot, extFilesRoot)

        val candidateDocs = removedChat.messages.flatMap { msg ->
            listOfNotNull(msg.pdfFilePath, msg.slidesFilePath)
        }.map { it.trim() }.filter { it.isNotEmpty() }.distinct()

        candidateDocs.forEach { docPath ->
            val stillUsed = remainingChats.any { chat ->
                chat.messages.any { m -> m.pdfFilePath == docPath || m.slidesFilePath == docPath }
            }
            if (!stillUsed) {
                runCatching {
                    val file = File(docPath)
                    if (file.exists() && file.isFile) {
                        val canon = file.canonicalPath
                        if (allowedRoots.any { root -> canon.startsWith(root) }) {
                            file.delete()
                        }
                    }
                }
            }
        }
    }

    /**
     * Creates a temporary JPEG file in cache for full-resolution [TakePicture] camera captures
     * and cleans up abandoned capture files older than 2 hours.
     */
    fun createTempCameraCaptureFile(context: Context): File {
        val dir = File(context.applicationContext.cacheDir, "camera_captures")
        if (!dir.exists()) dir.mkdirs()
        val cutoff = System.currentTimeMillis() - 2L * 60L * 60L * 1000L
        dir.listFiles()?.forEach { old ->
            if (old.isFile && old.lastModified() in 1 until cutoff) {
                runCatching { old.delete() }
            }
        }
        return File(dir, "cap_${System.currentTimeMillis()}_${UUID.randomUUID().toString().take(6)}.jpg")
    }

    /** Maps an EXIF orientation constant to (clockwiseRotationDegrees, mirrorHorizontal). */
    internal fun exifOrientationToTransform(orientation: Int): Pair<Float, Boolean> = when (orientation) {
        ExifInterface.ORIENTATION_ROTATE_90 -> 90f to false
        ExifInterface.ORIENTATION_ROTATE_180 -> 180f to false
        ExifInterface.ORIENTATION_ROTATE_270 -> 270f to false
        ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> 0f to true
        ExifInterface.ORIENTATION_FLIP_VERTICAL -> 180f to true
        ExifInterface.ORIENTATION_TRANSPOSE -> 90f to true
        ExifInterface.ORIENTATION_TRANSVERSE -> 270f to true
        else -> 0f to false
    }

    private fun applyExifOrientation(bitmap: Bitmap, orientation: Int): Bitmap {
        val (degrees, flipH) = exifOrientationToTransform(orientation)
        if (degrees == 0f && !flipH) return bitmap
        val matrix = Matrix().apply {
            if (flipH) postScale(-1f, 1f)
            if (degrees != 0f) postRotate(degrees)
        }
        return runCatching {
            Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, matrix, true)
        }.getOrDefault(bitmap)
    }

    /**
     * Reads, EXIF-auto-rotates upright, downscales (max 2048px for sharp textbook/math reading),
     * and JPEG-compresses (adaptively bounded ≤ 1.5 MB) a user-selected or camera image URI off the main thread.
     */
    fun saveCompressedImageFromUri(context: Context, uri: Uri): Pair<String, String> {
        val rawBytes = context.contentResolver.openInputStream(uri)?.use { input ->
            val out = ByteArrayOutputStream()
            val buf = ByteArray(8192)
            var total = 0L
            while (true) {
                val n = input.read(buf)
                if (n == -1) break
                total += n
                if (total > MAX_RAW_IMAGE_BYTES) {
                    throw Exception("Image exceeds the 20 MB limit.")
                }
                out.write(buf, 0, n)
            }
            out.toByteArray()
        } ?: throw Exception("Could not open the selected image.")

        val exifOrientation = runCatching {
            ByteArrayInputStream(rawBytes).use { stream ->
                ExifInterface(stream).getAttributeInt(
                    ExifInterface.TAG_ORIENTATION,
                    ExifInterface.ORIENTATION_NORMAL
                )
            }
        }.getOrDefault(ExifInterface.ORIENTATION_NORMAL)

        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(rawBytes, 0, rawBytes.size, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) {
            throw Exception("Unsupported or corrupted image file.")
        }

        val sampleOpts = BitmapFactory.Options().apply {
            inSampleSize = calculateInSampleSize(bounds.outWidth, bounds.outHeight, MAX_SAVED_IMAGE_DIM)
        }
        val decoded = BitmapFactory.decodeByteArray(rawBytes, 0, rawBytes.size, sampleOpts)
            ?: throw Exception("Could not decode the selected image.")

        val upright = applyExifOrientation(decoded, exifOrientation)
        return try {
            val path = saveCompressedBitmap(context, upright)
            path to "image/jpeg"
        } finally {
            if (upright !== decoded) upright.recycle()
            decoded.recycle()
        }
    }

    fun saveCompressedBitmap(context: Context, bitmap: Bitmap): String {
        val maxSide = maxOf(bitmap.width, bitmap.height)
        val scaled = if (maxSide > MAX_SAVED_IMAGE_DIM) {
            val ratio = MAX_SAVED_IMAGE_DIM.toFloat() / maxSide.toFloat()
            Bitmap.createScaledBitmap(
                bitmap,
                (bitmap.width * ratio).toInt().coerceAtLeast(1),
                (bitmap.height * ratio).toInt().coerceAtLeast(1),
                true
            )
        } else {
            bitmap
        }

        val file = File(imagesDir(context), "img_${System.currentTimeMillis()}_${UUID.randomUUID().toString().take(6)}.jpg")
        try {
            var encodedBytes = ByteArray(0)
            for (q in intArrayOf(JPEG_QUALITY_DEFAULT, 80, 72, 62)) {
                val baos = ByteArrayOutputStream()
                scaled.compress(Bitmap.CompressFormat.JPEG, q, baos)
                encodedBytes = baos.toByteArray()
                if (encodedBytes.size <= MAX_SAVED_JPEG_BYTES) break
            }
            file.writeBytes(encodedBytes)
            return file.absolutePath
        } catch (e: Exception) {
            runCatching { file.delete() }
            throw e
        } finally {
            if (scaled !== bitmap) scaled.recycle()
        }
    }

    fun decodeThumbnail(path: String, maxDimPx: Int = 640): Bitmap? {
        return try {
            val file = File(path)
            if (!file.exists()) return null
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(path, bounds)
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
            val opts = BitmapFactory.Options().apply {
                inSampleSize = calculateInSampleSize(bounds.outWidth, bounds.outHeight, maxDimPx)
            }
            BitmapFactory.decodeFile(path, opts)
        } catch (_: Exception) {
            null
        }
    }

    internal fun calculateInSampleSize(width: Int, height: Int, maxDim: Int): Int {
        var inSampleSize = 1
        val maxSide = maxOf(width, height)
        while ((maxSide / inSampleSize) > maxDim * 2) {
            inSampleSize *= 2
        }
        return inSampleSize.coerceAtLeast(1)
    }

    internal fun parseChatsJson(json: String?): List<GuruChat> {
        return try {
            val array = JSONArray(json ?: "[]")
            val result = mutableListOf<GuruChat>()
            for (i in 0 until array.length()) {
                val obj = array.optJSONObject(i) ?: continue
                val msgArray = obj.optJSONArray("messages") ?: JSONArray()
                val messages = mutableListOf<GuruChatMessage>()
                for (j in 0 until msgArray.length()) {
                    val msg = msgArray.optJSONObject(j) ?: continue
                    val webImages = mutableListOf<GuruWebImage>()
                    val imgArr = msg.optJSONArray("webImages")
                    if (imgArr != null) {
                        for (k in 0 until imgArr.length()) {
                            val io = imgArr.optJSONObject(k) ?: continue
                            val u = io.optString("imageUrl").trim()
                            if (u.isNotBlank()) {
                                webImages.add(
                                    GuruWebImage(
                                        imageUrl = u,
                                        title = io.optString("title"),
                                        sourceUrl = io.optString("sourceUrl"),
                                        sourceName = io.optString("sourceName")
                                    )
                                )
                            }
                        }
                    }
                    val webSources = mutableListOf<GuruWebSource>()
                    val srcArr = msg.optJSONArray("webSources")
                    if (srcArr != null) {
                        for (k in 0 until srcArr.length()) {
                            val so = srcArr.optJSONObject(k) ?: continue
                            val u = so.optString("url").trim()
                            if (u.isNotBlank()) {
                                webSources.add(
                                    GuruWebSource(
                                        title = so.optString("title").ifBlank { u },
                                        snippet = so.optString("snippet"),
                                        url = u
                                    )
                                )
                            }
                        }
                    }
                    val webVideos = mutableListOf<GuruVideoResult>()
                    val vidArr = msg.optJSONArray("webVideos")
                    if (vidArr != null) {
                        for (k in 0 until vidArr.length()) {
                            val vo = vidArr.optJSONObject(k) ?: continue
                            val u = vo.optString("url").trim()
                            if (u.isNotBlank()) {
                                webVideos.add(
                                    GuruVideoResult(
                                        title = vo.optString("title").ifBlank { u },
                                        url = u,
                                        platform = vo.optString("platform").ifBlank { detectVideoPlatform(u) },
                                        channelOrHost = vo.optString("channelOrHost"),
                                        durationOrMeta = vo.optString("durationOrMeta"),
                                        snippet = vo.optString("snippet"),
                                        isSearchFallback = vo.optBoolean("isSearchFallback", false)
                                    )
                                )
                            }
                        }
                    }
                    val legacyImgPath = msg.optString("imagePath").takeIf { it.isNotBlank() && it != "null" }
                    val parsedImagePaths = mutableListOf<String>()
                    val imgPathsArr = msg.optJSONArray("imagePaths")
                    if (imgPathsArr != null) {
                        for (k in 0 until imgPathsArr.length()) {
                            val p = imgPathsArr.optString(k).trim()
                            if (p.isNotBlank() && p != "null" && p !in parsedImagePaths) {
                                parsedImagePaths.add(p)
                            }
                        }
                    }
                    if (!legacyImgPath.isNullOrBlank() && legacyImgPath !in parsedImagePaths) {
                        parsedImagePaths.add(0, legacyImgPath)
                    }
                    messages.add(
                        GuruChatMessage(
                            text = msg.optString("text"),
                            isUser = msg.optBoolean("isUser"),
                            imagePath = legacyImgPath ?: parsedImagePaths.firstOrNull(),
                            imageMimeType = msg.optString("imageMimeType").takeIf { it.isNotBlank() && it != "null" },
                            imagePaths = if (parsedImagePaths.size > 1) parsedImagePaths else emptyList(),
                            documentName = msg.optString("documentName").takeIf { it.isNotBlank() && it != "null" },
                            documentText = msg.optString("documentText").takeIf { it.isNotBlank() && it != "null" },
                            webImages = webImages,
                            webSources = webSources,
                            webVideos = webVideos,
                            pdfFilePath = msg.optString("pdfFilePath").takeIf { it.isNotBlank() && it != "null" },
                            pdfTitle = msg.optString("pdfTitle").takeIf { it.isNotBlank() && it != "null" },
                            slidesFilePath = msg.optString("slidesFilePath").takeIf { it.isNotBlank() && it != "null" },
                            isGeneratedImage = msg.optBoolean("isGeneratedImage", false),
                            imageEngineLabel = msg.optString("imageEngineLabel").takeIf { it.isNotBlank() && it != "null" },
                            imagePromptUsed = msg.optString("imagePromptUsed").takeIf { it.isNotBlank() && it != "null" }
                        )
                    )
                }
                result.add(
                    GuruChat(
                        id = obj.optString("id").ifBlank { UUID.randomUUID().toString() },
                        title = obj.optString("title", "Untitled"),
                        updatedAt = obj.optLong("updatedAt"),
                        messages = messages,
                        isPinned = obj.optBoolean("isPinned", false),
                        subjectTag = obj.optString("subjectTag", "").trim()
                    )
                )
            }
            result.sortedByDescending { it.updatedAt }
        } catch (_: Exception) {
            emptyList()
        }
    }

    internal fun serializeChatsJson(chats: List<GuruChat>): String {
        val array = JSONArray()
        chats.forEach { chat ->
            val msgArray = JSONArray()
            chat.messages.forEach { msg ->
                val allImgs = msg.allImagePaths
                val obj = JSONObject()
                    .put("text", msg.text)
                    .put("isUser", msg.isUser)
                    .put("imagePath", allImgs.firstOrNull() ?: "")
                    .put("imageMimeType", msg.imageMimeType ?: "")
                    .put("documentName", msg.documentName ?: "")
                    .put("documentText", msg.documentText ?: "")
                if (allImgs.size > 1) {
                    val pathsArr = JSONArray()
                    allImgs.forEach { pathsArr.put(it) }
                    obj.put("imagePaths", pathsArr)
                }
                if (msg.webImages.isNotEmpty()) {
                    val imgArr = JSONArray()
                    msg.webImages.forEach { wi ->
                        imgArr.put(
                            JSONObject()
                                .put("imageUrl", wi.imageUrl)
                                .put("title", wi.title)
                                .put("sourceUrl", wi.sourceUrl)
                                .put("sourceName", wi.sourceName)
                        )
                    }
                    obj.put("webImages", imgArr)
                }
                if (msg.webSources.isNotEmpty()) {
                    val srcArr = JSONArray()
                    msg.webSources.forEach { ws ->
                        srcArr.put(
                            JSONObject()
                                .put("title", ws.title)
                                .put("snippet", ws.snippet)
                                .put("url", ws.url)
                        )
                    }
                    obj.put("webSources", srcArr)
                }
                if (msg.webVideos.isNotEmpty()) {
                    val vidArr = JSONArray()
                    msg.webVideos.forEach { wv ->
                        vidArr.put(
                            JSONObject()
                                .put("title", wv.title)
                                .put("url", wv.url)
                                .put("platform", wv.platform)
                                .put("channelOrHost", wv.channelOrHost)
                                .put("durationOrMeta", wv.durationOrMeta)
                                .put("snippet", wv.snippet)
                                .put("isSearchFallback", wv.isSearchFallback)
                        )
                    }
                    obj.put("webVideos", vidArr)
                }
                if (!msg.pdfFilePath.isNullOrBlank()) obj.put("pdfFilePath", msg.pdfFilePath)
                if (!msg.pdfTitle.isNullOrBlank()) obj.put("pdfTitle", msg.pdfTitle)
                if (!msg.slidesFilePath.isNullOrBlank()) obj.put("slidesFilePath", msg.slidesFilePath)
                if (msg.isGeneratedImage) obj.put("isGeneratedImage", true)
                if (!msg.imageEngineLabel.isNullOrBlank()) obj.put("imageEngineLabel", msg.imageEngineLabel)
                if (!msg.imagePromptUsed.isNullOrBlank()) obj.put("imagePromptUsed", msg.imagePromptUsed)
                msgArray.put(obj)
            }
            array.put(
                JSONObject()
                    .put("id", chat.id)
                    .put("title", chat.title)
                    .put("updatedAt", chat.updatedAt)
                    .put("isPinned", chat.isPinned)
                    .put("subjectTag", chat.subjectTag)
                    .put("messages", msgArray)
            )
        }
        return array.toString()
    }
}
