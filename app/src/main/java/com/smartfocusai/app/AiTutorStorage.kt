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
private const val MAX_SAVED_IMAGE_DIM = 3072
private const val MAX_TALL_IMAGE_LONG_SIDE = 4608
private const val TALL_ASPECT_THRESHOLD = 2.2f
private const val TALL_SHORT_SIDE_TARGET = 1440
private const val JPEG_QUALITY_DEFAULT = 92
private const val MAX_SAVED_JPEG_BYTES = 2_800_000 // sharp dense textbook pages (Groq auto-re-encodes on-the-fly)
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

    /**
     * S15 janitor: on app start, deletes any file sitting in our own image/diagram directories
     * that is not referenced by ANY message in [chats] — e.g. a photo whose save succeeded but
     * whose chat message never got persisted (crash, force-stop mid-send), or a leftover from an
     * older version of the app. Skips any file younger than [minAgeMs] so an attachment that is
     * mid-upload (saved to disk a moment before its message object is persisted) is never raced.
     */
    fun pruneOrphanedFiles(context: Context, chats: List<GuruChat>, minAgeMs: Long = 15 * 60 * 1000L) {
        val referenced = HashSet<String>()
        chats.forEach { chat ->
            chat.messages.forEach { msg ->
                msg.allImagePaths.forEach { referenced.add(File(it).absolutePath) }
                msg.pdfFilePath?.let { referenced.add(File(it).absolutePath) }
                msg.slidesFilePath?.let { referenced.add(File(it).absolutePath) }
            }
        }
        val now = System.currentTimeMillis()
        val dirs = listOf(
            imagesDir(context),
            File(context.applicationContext.filesDir, "guru_ai_images"),
            File(context.applicationContext.filesDir, "guru_documents")
        )
        dirs.forEach { dir ->
            runCatching {
                dir.listFiles()?.forEach { file ->
                    if (file.isFile &&
                        now - file.lastModified() > minAgeMs &&
                        file.absolutePath !in referenced
                    ) {
                        runCatching { file.delete() }
                    }
                }
            }
        }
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

    private fun isPathInsideDir(file: File, dir: File): Boolean {
        val dirCanon = dir.canonicalPath
        val prefix = if (dirCanon.endsWith(File.separator)) dirCanon else dirCanon + File.separator
        return file.canonicalPath.startsWith(prefix)
    }

    fun deleteImageFileIfUnreferenced(
        context: Context,
        path: String?,
        chats: List<GuruChat>
    ) {
        if (path.isNullOrBlank()) return
        val stillUsed = chats.any { chat ->
            chat.messages.any { m -> path in m.allImagePaths }
        }
        if (!stillUsed) {
            val file = File(path)
            val userImagesDir = imagesDir(context)
            val generatedDiagramsDir = File(context.applicationContext.filesDir, "guru_ai_images")
            runCatching {
                if (isPathInsideDir(file, userImagesDir) || isPathInsideDir(file, generatedDiagramsDir)) {
                    file.delete()
                    GuruImageOcr.invalidateCache(path)
                    invalidateUploadCache(path)
                }
            }
        }
    }

    fun deleteImagesForChat(context: Context, removedChat: GuruChat, remainingChats: List<GuruChat>) {
        deleteAttachmentsForChat(context, removedChat, remainingChats)
    }

    /** Deletes unreferenced image, generated diagram, PDF, and PPTX/slide files owned by Smart Focus AI when a chat is deleted. */
    fun deleteAttachmentsForChat(context: Context, removedChat: GuruChat, remainingChats: List<GuruChat>) {
        deleteAttachmentsForMessages(context, removedChat.messages, remainingChats)
    }

    /** Deletes unreferenced attachments from truncated/edited or deleted messages safely within app-owned directories. */
    fun deleteAttachmentsForMessages(
        context: Context,
        removedMessages: List<GuruChatMessage>,
        remainingChats: List<GuruChat>
    ) {
        if (removedMessages.isEmpty()) return
        removedMessages
            .flatMap { it.allImagePaths }
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .distinct()
            .forEach { path ->
                deleteImageFileIfUnreferenced(context, path, remainingChats)
            }
        val allowedRoots = listOfNotNull(
            context.applicationContext.filesDir,
            context.applicationContext.cacheDir,
            context.applicationContext.getExternalFilesDir(null)
        )

        val candidateDocs = removedMessages.flatMap { msg ->
            listOfNotNull(msg.pdfFilePath, msg.slidesFilePath)
        }.map { it.trim() }.filter { it.isNotEmpty() }.distinct()

        candidateDocs.forEach { docPath ->
            val stillUsed = remainingChats.any { chat ->
                chat.messages.any { m -> m.pdfFilePath == docPath || m.slidesFilePath == docPath }
            }
            if (!stillUsed) {
                runCatching {
                    val file = File(docPath)
                    if (file.exists() && file.isFile && allowedRoots.any { root -> isPathInsideDir(file, root) }) {
                        file.delete()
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
     * Computes crisp target output dimensions while protecting tall portrait photos & scrolling
     * screenshots from getting crushed horizontally.
     * - Normal aspect (`<= 2.2:1`): caps longest side at `3072px` (never upscales).
     * - Tall/wide aspect (`> 2.2:1`, e.g. `1080×5000` screenshot): preserves short side up to
     *   `1440px`, capping longest side at `4608px` to stay OOM-safe.
     */
    internal fun computeTargetImageDimensions(srcWidth: Int, srcHeight: Int): Pair<Int, Int> {
        val w = srcWidth.coerceAtLeast(1)
        val h = srcHeight.coerceAtLeast(1)
        val longSide = maxOf(w, h)
        val shortSide = minOf(w, h)
        val aspect = longSide.toFloat() / shortSide.toFloat()

        val maxAllowedLong = if (aspect > TALL_ASPECT_THRESHOLD && shortSide > 0) {
            val targetShort = minOf(shortSide, TALL_SHORT_SIDE_TARGET)
            val neededLong = (targetShort.toFloat() * aspect).toInt()
            neededLong.coerceIn(MAX_SAVED_IMAGE_DIM, MAX_TALL_IMAGE_LONG_SIDE)
        } else {
            MAX_SAVED_IMAGE_DIM
        }

        if (longSide <= maxAllowedLong) return w to h
        val ratio = maxAllowedLong.toFloat() / longSide.toFloat()
        return (w * ratio).toInt().coerceAtLeast(1) to (h * ratio).toInt().coerceAtLeast(1)
    }

    /**
     * Reads, EXIF-auto-rotates upright, downscales with tall-page protection (up to 3072px normal /
     * 4608px tall screenshots), JPEG-compresses off the main thread, and schedules OCR
     * asynchronously on the saved image (adaptively bounded ≤ 2.8 MB, 92% default).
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

        // Keep decoded RAM bounded (~16-24 MP max) while staying super sharp for native OCR & crop
        val decodeTargetMax = 3840
        val sampleOpts = BitmapFactory.Options().apply {
            inSampleSize = calculateInSampleSize(bounds.outWidth, bounds.outHeight, decodeTargetMax)
        }
        val decoded = BitmapFactory.decodeByteArray(rawBytes, 0, rawBytes.size, sampleOpts)
            ?: throw Exception("Could not decode the selected image.")

        val upright = applyExifOrientation(decoded, exifOrientation)
        return try {
            val path = saveCompressedBitmap(context, upright)
            // Pre-warm offline ML Kit OCR without making the attachment wait for recognition.
            GuruImageOcr.preWarmCacheAsync(context, path)
            path to "image/jpeg"
        } finally {
            if (upright !== decoded) upright.recycle()
            decoded.recycle()
        }
    }

    fun saveCompressedBitmap(context: Context, bitmap: Bitmap): String {
        val (dstW, dstH) = computeTargetImageDimensions(bitmap.width, bitmap.height)
        val scaled = if (dstW < bitmap.width || dstH < bitmap.height) {
            Bitmap.createScaledBitmap(bitmap, dstW, dstH, true)
        } else {
            bitmap
        }

        val file = File(imagesDir(context), "img_${System.currentTimeMillis()}_${UUID.randomUUID().toString().take(6)}.jpg")
        try {
            var encodedBytes = ByteArray(0)
            for (q in intArrayOf(JPEG_QUALITY_DEFAULT, 86, 80, 74)) {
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

    /**
     * Crops and/or rotates a saved local image into a brand-new sharp JPEG (giving Vision AI up to
     * 4× pixel density on a specific question like Q3(i) or Q1(iii)) and refreshes its OCR cache.
     */
    /**
     * Decodes an image file safely with `inJustDecodeBounds` + power-of-two `inSampleSize` so
     * ultra-high-resolution camera photos (e.g. 48 MP) never trigger OOM on low-RAM phones.
     */
    private fun decodeSampledBitmapFile(path: String, maxDimension: Int): Bitmap? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(path, bounds)
        val srcW = bounds.outWidth
        val srcH = bounds.outHeight
        if (srcW <= 0 || srcH <= 0) return null
        var sample = 1
        val limit = maxDimension.coerceAtLeast(256)
        while ((srcW / sample) > limit * 2 || (srcH / sample) > limit * 2) {
            sample *= 2
        }
        val opts = BitmapFactory.Options().apply {
            inSampleSize = sample
            inPreferredConfig = Bitmap.Config.ARGB_8888
        }
        return BitmapFactory.decodeFile(path, opts)
    }

    fun saveCroppedOrRotatedImage(
        context: Context,
        sourcePath: String,
        leftFrac: Float,
        topFrac: Float,
        rightFrac: Float,
        bottomFrac: Float,
        rotateDegrees: Int = 0
    ): String {
        val srcFile = File(sourcePath)
        if (!srcFile.exists() || !srcFile.isFile) {
            throw Exception("Original photo could not be found.")
        }
        val decoded = decodeSampledBitmapFile(sourcePath, maxDimension = 3072)
            ?: throw Exception("Could not open photo for cropping.")
        val normDeg = ((rotateDegrees % 360) + 360) % 360
        val rotated = if (normDeg != 0) {
            val matrix = Matrix().apply { postRotate(normDeg.toFloat()) }
            Bitmap.createBitmap(decoded, 0, 0, decoded.width, decoded.height, matrix, true)
        } else {
            decoded
        }
        var cropped: Bitmap? = null
        return try {
            val l = leftFrac.coerceIn(0f, 0.92f)
            val t = topFrac.coerceIn(0f, 0.92f)
            val r = rightFrac.coerceIn(l + 0.08f, 1f)
            val b = bottomFrac.coerceIn(t + 0.08f, 1f)
            val x = (rotated.width * l).toInt().coerceIn(0, rotated.width - 1)
            val y = (rotated.height * t).toInt().coerceIn(0, rotated.height - 1)
            val w = (rotated.width * (r - l)).toInt().coerceIn(1, rotated.width - x)
            val h = (rotated.height * (b - t)).toInt().coerceIn(1, rotated.height - y)
            cropped = Bitmap.createBitmap(rotated, x, y, w, h)
            val outPath = saveCompressedBitmap(context, cropped)
            GuruImageOcr.preWarmCacheAsync(context, outPath)
            outPath
        } finally {
            if (cropped != null && cropped !== rotated) cropped.recycle()
            if (rotated !== decoded) rotated.recycle()
            decoded.recycle()
        }
    }

    private data class CachedUploadBytes(val mtime: Long, val bytes: ByteArray)
    private val uploadCacheLock = Any()
    private var uploadCacheVersion = 0L
    private val uploadBytesCache = object : LinkedHashMap<String, CachedUploadBytes>(12, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, CachedUploadBytes>?): Boolean =
            size > 8
    }

    fun clearUploadCache() {
        synchronized(uploadCacheLock) {
            uploadCacheVersion++
            uploadBytesCache.clear()
        }
    }

    private fun invalidateUploadCache(path: String) {
        synchronized(uploadCacheLock) {
            uploadCacheVersion++
            uploadBytesCache.keys.removeAll { it.startsWith("$path|") }
        }
    }

    private fun cacheUploadIfCurrent(key: String, file: File, mtime: Long, version: Long, bytes: ByteArray) {
        synchronized(uploadCacheLock) {
            if (version == uploadCacheVersion && file.isFile && file.lastModified() == mtime) {
                uploadBytesCache[key] = CachedUploadBytes(mtime, bytes)
            }
        }
    }

    /** Decodes a saved photo downscaled to [maxDimPx] for background ML Kit OCR. */
    internal fun decodeBoundedForOcr(imagePath: String, maxDimPx: Int = 1920): Bitmap? {
        val sampled = runCatching { decodeSampledBitmapFile(imagePath, maxDimPx) }.getOrNull() ?: return null
        val longSide = maxOf(sampled.width, sampled.height)
        if (longSide <= maxDimPx) return sampled
        val ratio = maxDimPx.toFloat() / longSide.toFloat()
        val scaled = Bitmap.createScaledBitmap(
            sampled,
            (sampled.width * ratio).toInt().coerceAtLeast(1),
            (sampled.height * ratio).toInt().coerceAtLeast(1),
            true
        )
        if (scaled !== sampled) sampled.recycle()
        return scaled
    }

    /**
     * Fast Vision upload encoder with in-memory LRU cache: keeps the crisp original saved on disk
     * for zoom/crop, while downscaling oversized 12–48 MP camera shots to a sharp [maxDimPx] JPEG
     * within [maxBytes]. Fallback retries can reuse cached bytes instead of re-decoding bitmaps.
     */
    fun readImageBytesWithinBudget(
        imagePath: String,
        maxBytes: Long,
        maxDimPx: Int = 2560
    ): ByteArray? {
        val file = File(imagePath)
        if (!file.exists() || !file.isFile) return null
        val len = file.length()
        if (len <= 0L) return null
        val mtime = file.lastModified()
        val cacheKey = "$imagePath|$maxBytes|$maxDimPx"
        val version = synchronized(uploadCacheLock) {
            uploadBytesCache[cacheKey]?.takeIf { it.mtime == mtime }?.let { return it.bytes }
            uploadCacheVersion
        }

        // Fast pass-through when file is already compact AND within requested pixel dimension
        if (len <= maxBytes) {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            val gotBounds = runCatching {
                BitmapFactory.decodeFile(imagePath, bounds)
                bounds.outWidth > 0 && bounds.outHeight > 0
            }.getOrDefault(false)
            if (!gotBounds || maxOf(bounds.outWidth, bounds.outHeight) <= maxDimPx) {
                val raw = file.readBytes()
                cacheUploadIfCurrent(cacheKey, file, mtime, version, raw)
                return raw
            }
        }

        val bmp = runCatching { decodeSampledBitmapFile(imagePath, maxDimension = maxDimPx) }.getOrNull()
            ?: return if (len <= maxBytes) file.readBytes() else null
        var current = bmp
        return try {
            val scaleSteps = intArrayOf(maxDimPx, minOf(maxDimPx, 1440), minOf(maxDimPx, 1152), 960).distinct()
            for (scaleMax in scaleSteps) {
                val longSide = maxOf(current.width, current.height)
                if (longSide > scaleMax) {
                    val ratio = scaleMax.toFloat() / longSide.toFloat()
                    val next = Bitmap.createScaledBitmap(
                        current,
                        (current.width * ratio).toInt().coerceAtLeast(1),
                        (current.height * ratio).toInt().coerceAtLeast(1),
                        true
                    )
                    if (current !== bmp) current.recycle()
                    current = next
                }
                for (q in intArrayOf(82, 74, 64)) {
                    val baos = ByteArrayOutputStream()
                    current.compress(Bitmap.CompressFormat.JPEG, q, baos)
                    val bytes = baos.toByteArray()
                    if (bytes.size <= maxBytes) {
                        cacheUploadIfCurrent(cacheKey, file, mtime, version, bytes)
                        return bytes
                    }
                }
            }
            null
        } finally {
            if (current !== bmp) current.recycle()
            bmp.recycle()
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
