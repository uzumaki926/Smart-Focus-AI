package com.smartfocusai.app

import android.content.Context
import android.net.Uri
import com.google.android.gms.tasks.Tasks
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.Text
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.devanagari.DevanagariTextRecognizerOptions
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import java.io.File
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
 * Acts as a reliable fallback when:
 *  - User sends a photo on Built-in Free AI (no API key connected), OR
 *  - Selected API provider is text-only (e.g. Cerebras) or all vision models are temporarily busy/429.
 */
internal object GuruImageOcr {

    private data class CachedOcr(val text: String, val hasHindi: Boolean, val lastModified: Long)

    private const val MAX_CACHE_ENTRIES = 24
    private const val OCR_TIMEOUT_SECONDS = 14L

    private val cacheLock = Any()
    private val cache = object : LinkedHashMap<String, CachedOcr>(32, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, CachedOcr>?): Boolean {
            return size > MAX_CACHE_ENTRIES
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
                    synchronized(cacheLock) { cache[path] = fresh }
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

    private fun runOcrOnSingleFile(appContext: Context, file: File, mtime: Long): CachedOcr? {
        val inputImage = runCatching {
            InputImage.fromFilePath(appContext, Uri.fromFile(file))
        }.getOrNull() ?: return null

        val latinText = runSingleRecognizer(
            inputImage = inputImage,
            useDevanagari = false
        )
        val devanagariText = runSingleRecognizer(
            inputImage = inputImage,
            useDevanagari = true
        )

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
