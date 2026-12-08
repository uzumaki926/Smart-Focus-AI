package com.smartfocusai.app

import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import com.google.android.gms.tasks.Tasks
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.Text
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.devanagari.DevanagariTextRecognizerOptions
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import java.io.File
import java.util.concurrent.Callable
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

internal data class OcrExtractionResult(
    val combinedText: String,
    val imagesWithText: Int,
    val totalImages: Int,
    val detectedHindi: Boolean
) {
    val hasReadableText: Boolean get() = combinedText.trim().length >= 3
}

/**
 * Fully offline on-device OCR (Google ML Kit v2 — Latin + Devanagari).
 * Acts as a hybrid HD reading aid for multimodal Vision models and as a reliable fallback when
 * the selected API provider is text-only or all vision models are temporarily busy/429.
 */
internal object GuruImageOcr {

    private data class CachedOcr(val text: String, val hasHindi: Boolean, val lastModified: Long)

    private const val MAX_CACHE_ENTRIES = 24
    private const val OCR_TIMEOUT_SECONDS = 6L
    private const val OCR_PREWARM_MAX_DIM_PX = 1920

    private val ocrExecutor = Executors.newFixedThreadPool(2) { r ->
        Thread(r, "guru-mlkit-ocr").apply { isDaemon = true }
    }
    private val prewarmExecutor = Executors.newSingleThreadExecutor { r ->
        Thread(r, "guru-ocr-prewarm").apply { isDaemon = true }
    }

    private val cacheLock = Any()
    private var cacheVersion = 0L
    private val cache = object : LinkedHashMap<String, CachedOcr>(32, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, CachedOcr>?): Boolean {
            return size > MAX_CACHE_ENTRIES
        }
    }

    private fun rememberIfCurrent(path: String, file: File, entry: CachedOcr, version: Long) {
        synchronized(cacheLock) {
            if (version == cacheVersion && file.isFile && file.lastModified() == entry.lastModified) cache[path] = entry
        }
    }

    fun clearCache() {
        synchronized(cacheLock) {
            cacheVersion++
            cache.clear()
        }
    }

    /**
     * Non-blocking cache lookup for images that already finished background OCR.
     * Used on the fast Vision path so sending a photo never stalls waiting for ML Kit.
     */
    fun getCachedTextOnly(
        imagePaths: List<String>,
        maxCharsPerImage: Int = 3_500
    ): OcrExtractionResult? {
        val validPaths = imagePaths.distinct().filter { it.isNotBlank() }
        if (validPaths.isEmpty()) return null
        val sections = mutableListOf<String>()
        var withText = 0
        var anyHindi = false
        var allCached = true
        for ((index, path) in validPaths.withIndex()) {
            val file = File(path)
            if (!file.exists() || !file.isFile || file.length() <= 0L) continue
            val mtime = file.lastModified()
            val cached = synchronized(cacheLock) {
                cache[path]?.takeIf { it.lastModified == mtime }
            }
            if (cached == null) {
                allCached = false
                continue
            }
            val clean = cached.text.trim().take(maxCharsPerImage)
            if (clean.isNotEmpty()) {
                withText++
                if (cached.hasHindi) anyHindi = true
                if (validPaths.size > 1) sections.add("--- Photo ${index + 1} ---\n$clean")
                else sections.add(clean)
            }
        }
        if (sections.isEmpty() && !allCached) return null
        return OcrExtractionResult(
            combinedText = sections.joinToString("\n\n").trim(),
            imagesWithText = withText,
            totalImages = validPaths.size,
            detectedHindi = anyHindi
        )
    }

    /**
     * Asynchronously pre-warms the ML Kit OCR cache in the background right after a photo is attached
     * or cropped, so attachment does not wait for OCR.
     */
    fun preWarmCacheAsync(context: Context, savedFilePath: String) {
        if (savedFilePath.isBlank()) return
        val appCtx = context.applicationContext
        val version = synchronized(cacheLock) { cacheVersion }
        runCatching {
            prewarmExecutor.execute {
                runCatching {
                    val file = File(savedFilePath)
                    if (!file.exists() || !file.isFile || file.length() <= 0L) return@execute
                    val mtime = file.lastModified()
                    val alreadyCached = synchronized(cacheLock) {
                        cache[savedFilePath]?.lastModified == mtime
                    }
                    if (alreadyCached) return@execute
                    val bmp = AiTutorStorage.decodeBoundedForOcr(savedFilePath, OCR_PREWARM_MAX_DIM_PX)
                    if (bmp != null) {
                        try {
                            val entry = runOcrOnInputImage(InputImage.fromBitmap(bmp, 0), mtime)
                            rememberIfCurrent(savedFilePath, file, entry, version)
                        } finally {
                            bmp.recycle()
                        }
                    } else {
                        runOcrOnSingleFile(appCtx, file, mtime)?.let { fresh ->
                            rememberIfCurrent(savedFilePath, file, fresh, version)
                        }
                    }
                }
            }
        }
    }

    /** Extracts clean reading-order text from one or more saved local image files. Must run off main thread. */
    fun extractTextFromImages(
        context: Context,
        imagePaths: List<String>,
        maxCharsPerImage: Int = 6_000,
        isCancelled: (() -> Boolean)? = null
    ): OcrExtractionResult {
        val validPaths = imagePaths.distinct().filter { it.isNotBlank() }
        if (validPaths.isEmpty()) {
            return OcrExtractionResult("", 0, 0, false)
        }

        val sections = mutableListOf<String>()
        var withText = 0
        var anyHindi = false
        val version = synchronized(cacheLock) { cacheVersion }

        for ((index, path) in validPaths.withIndex()) {
            if (isCancelled?.invoke() == true || Thread.currentThread().isInterrupted) break
            val file = File(path)
            if (!file.exists() || !file.isFile || file.length() <= 0L) continue

            val mtime = file.lastModified()
            val cached = synchronized(cacheLock) {
                cache[path]?.takeIf { it.lastModified == mtime }
            }
            val entry = cached ?: runOcrOnSingleFile(context.applicationContext, file, mtime).also { fresh ->
                if (fresh != null) {
                    rememberIfCurrent(path, file, fresh, version)
                }
            }

            val clean = entry?.text?.trim().orEmpty().take(maxCharsPerImage)
            if (clean.isNotEmpty()) {
                withText++
                if (entry?.hasHindi == true) anyHindi = true
                if (validPaths.size > 1) {
                    sections.add("--- Photo ${index + 1} ---\n$clean")
                } else {
                    sections.add(clean)
                }
            }
        }

        return OcrExtractionResult(
            combinedText = sections.joinToString("\n\n").trim(),
            imagesWithText = withText,
            totalImages = validPaths.size,
            detectedHindi = anyHindi
        )
    }

    /** Clears any cached OCR text for a deleted or replaced image path. */
    fun invalidateCache(path: String) {
        if (path.isBlank()) return
        synchronized(cacheLock) {
            cacheVersion++
            cache.remove(path)
        }
    }

    /**
     * Runs offline ML Kit OCR directly on the **full native-resolution upright bitmap** BEFORE
     * JPEG downscaling/compression and caches it under [savedFilePath] so both Vision Hybrid mode
     * and offline Free AI mode get razor-sharp reading of tiny printed digits (e.g. `3(i)`, `1(iii)`).
     * Never throws; silently skips on error.
     */
    fun preWarmCacheFromBitmap(savedFilePath: String, uprightBitmap: Bitmap) {
        if (savedFilePath.isBlank() || uprightBitmap.isRecycled) return
        if (uprightBitmap.width < 16 || uprightBitmap.height < 16) return
        runCatching {
            val file = File(savedFilePath)
            if (!file.exists()) return
            val mtime = file.lastModified()
            val version = synchronized(cacheLock) { cacheVersion }
            val inputImage = InputImage.fromBitmap(uprightBitmap, 0)
            val entry = runOcrOnInputImage(inputImage, mtime)
            rememberIfCurrent(savedFilePath, file, entry, version)
        }
    }

    private fun runOcrOnSingleFile(appContext: Context, file: File, mtime: Long): CachedOcr? {
        val inputImage = runCatching {
            InputImage.fromFilePath(appContext, Uri.fromFile(file))
        }.getOrNull() ?: return null
        return runOcrOnInputImage(inputImage, mtime)
    }

    private fun runOcrOnInputImage(inputImage: InputImage, mtime: Long): CachedOcr {
        // Run Latin and Devanagari recognizers concurrently on the shared daemon pool.
        val latinFuture = ocrExecutor.submit(Callable { runSingleRecognizer(inputImage, useDevanagari = false) })
        val devFuture = ocrExecutor.submit(Callable { runSingleRecognizer(inputImage, useDevanagari = true) })
        val latinText = runCatching {
            latinFuture.get(OCR_TIMEOUT_SECONDS + 1L, TimeUnit.SECONDS)
        }.onFailure { latinFuture.cancel(true) }.getOrDefault("")
        val devanagariText = runCatching {
            devFuture.get(OCR_TIMEOUT_SECONDS + 1L, TimeUnit.SECONDS)
        }.onFailure { devFuture.cancel(true) }.getOrDefault("")

        val hindiCharCount = countDevanagariChars(devanagariText)
        val preferDevanagari = shouldPreferDevanagariOcr(latinText, devanagariText)
        val chosen = if (preferDevanagari) devanagariText else latinText.ifBlank { devanagariText }
        return CachedOcr(
            text = chosen.trim(),
            hasHindi = hindiCharCount >= 3,
            lastModified = mtime
        )
    }

    private fun runSingleRecognizer(inputImage: InputImage, useDevanagari: Boolean): String {
        val recognizer = runCatching {
            if (useDevanagari) {
                TextRecognition.getClient(DevanagariTextRecognizerOptions.Builder().build())
            } else {
                TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
            }
        }.getOrNull() ?: return ""

        return try {
            val result: Text = Tasks.await(
                recognizer.process(inputImage),
                OCR_TIMEOUT_SECONDS,
                TimeUnit.SECONDS
            )
            formatMlKitTextInReadingOrder(result)
        } catch (_: Exception) {
            ""
        } finally {
            runCatching { recognizer.close() }
        }
    }

    private fun formatMlKitTextInReadingOrder(result: Text): String {
        val sortedBlocks = result.textBlocks.sortedWith(
            compareBy<Text.TextBlock>(
                { (it.boundingBox?.top ?: Int.MAX_VALUE) / 28 },
                { it.boundingBox?.left ?: Int.MAX_VALUE }
            )
        )
        if (sortedBlocks.isEmpty()) return result.text.trim()
        return sortedBlocks.joinToString("\n\n") { block ->
            block.lines
                .sortedWith(
                    compareBy<Text.Line>(
                        { (it.boundingBox?.top ?: Int.MAX_VALUE) / 14 },
                        { it.boundingBox?.left ?: Int.MAX_VALUE }
                    )
                )
                .joinToString("\n") { it.text.trim() }
                .trim()
        }.trim()
    }

    internal fun countDevanagariChars(text: String): Int =
        text.count { it in '\u0900'..'\u097F' }

    /** Chooses Devanagari recognizer output when real Hindi/Sanskrit text is detected, else sharper Latin output. */
    internal fun shouldPreferDevanagariOcr(latinText: String, devanagariText: String): Boolean {
        val devTrim = devanagariText.trim()
        if (devTrim.isEmpty()) return false
        val hindiChars = countDevanagariChars(devTrim)
        if (hindiChars >= 3) return true
        return latinText.trim().length < 4 && devTrim.length >= 4
    }

    /**
     * Formats full-resolution on-device OCR text as a **secondary reading aid** sent ALONGSIDE
     * the actual image to multimodal Vision models — prevents models with smaller internal visual
     * token budgets (e.g. Gemma 4 at 280 tokens) from saying "resolution is too low" on dense pages!
     */
    internal fun formatHybridVisionOcrHint(result: OcrExtractionResult): String {
        val body = result.combinedText.trim()
        if (body.isEmpty()) return ""
        return buildString {
            append("[ON-DEVICE OCR REFERENCE — SENT ALONGSIDE THE ACTUAL PHOTO]\n")
            append("How to use both together:\n")
            append("- You can SEE the actual photo AND you may also use this on-device OCR scan as a secondary reference.\n")
            append("- ALWAYS rely on the actual photo for visual layout, fraction bars, exponents/powers, square roots, minus/plus/divide signs, geometry figures, graphs, matrices, and handwriting.\n")
            append("- Use the OCR text below to double-check tiny printed characters, small question numbers (`1(iii)`, `3(i)`), words, and Hindi/English text if the photo looks internally downscaled.\n")
            append("- Do NOT refuse with 'resolution is too low' if the requested question is readable from the photo + OCR text combined! Solve it cleanly step-by-step.\n\n")
            append(body.take(3_600))
        }
    }

    /** Formats extracted OCR text into a strict worksheet-aware prompt block for text-only AI engines. */
    internal fun formatOcrContextForPrompt(result: OcrExtractionResult): String {
        val body = result.combinedText.trim()
        if (body.isEmpty()) return ""
        return buildString {
            append("[ATTACHED PHOTO TEXT — EXTRACTED VIA OFFLINE ON-DEVICE OCR]\n")
            append("Instructions: Read the OCR text carefully. Indian student shorthand like ")
            append("'3 ka 1' means Question 3 part (i)/(a)/1, and '1 ka 3' means Question 1 part (iii)/(c)/3. ")
            append("Before solving each requested sub-question, write the exact question verbatim as read from the OCR text. ")
            append("If a math fraction/power/diagram looks slightly garbled by OCR (no visual layout), clearly state the assumption or note the unclear part instead of fabricating numbers.\n\n")
            append(body)
        }
    }
}
