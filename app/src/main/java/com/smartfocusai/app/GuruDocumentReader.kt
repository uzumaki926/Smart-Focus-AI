package com.smartfocusai.app

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.provider.OpenableColumns
import android.util.Xml
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.text.PDFTextStripper
import org.xmlpull.v1.XmlPullParser
import java.io.File
import java.io.FilterInputStream
import java.io.IOException
import java.io.InputStream
import java.util.zip.ZipInputStream

internal const val GURU_MAX_DOCUMENT_SIZE = 15L * 1024L * 1024L
// S7: this is the uncompressed-byte cap for word/document.xml -- ZipInputStream decompresses on
// read, so LimitedInputStream below enforces the uncompressed total regardless of how small the
// compressed .docx entry on disk claims to be (defeats a zip-bomb that is tiny on disk but expands
// to gigabytes once decompressed).
internal const val GURU_MAX_DOCX_XML_BYTES = 25L * 1024L * 1024L
internal const val GURU_MAX_EXTRACTED_CHARS = 100_000
private const val TRUNCATION_NOTICE = "\n\n[Remaining document text was omitted due to length limit.]"

/**
 * Wraps an InputStream to cap total uncompressed bytes read (defends against zip-bomb DOCX files
 * whose compressed size on disk is tiny but whose decompressed output is unbounded).
 */
internal class LimitedInputStream(
    input: InputStream,
    private val maxBytes: Long
) : FilterInputStream(input) {
    private var bytesRead: Long = 0L

    override fun read(): Int {
        if (bytesRead >= maxBytes) {
            throw IOException("Document exceeds safe decompressed size limit.")
        }
        val b = super.read()
        if (b != -1) bytesRead++
        return b
    }

    override fun read(b: ByteArray, off: Int, len: Int): Int {
        if (len == 0) return 0
        if (bytesRead >= maxBytes) {
            throw IOException("Document exceeds safe decompressed size limit.")
        }
        val allowed = minOf(len.toLong(), maxBytes - bytesRead).toInt()
        val count = super.read(b, off, allowed)
        if (count > 0) bytesRead += count
        return count
    }
}

/**
 * Copies the user-selected URI into private temporary storage, cleaning up any partial file
 * if the stream fails, is empty, or exceeds 15 MB.
 */
fun saveGuruDocument(
    context: Context,
    uri: Uri
): File {
    val directory = File(context.filesDir, "guru_documents")
    if (!directory.exists() && !directory.mkdirs()) {
        throw Exception("Could not create document storage folder.")
    }

    val name = getGuruDocumentName(context, uri)
    val safeName = name.replace(Regex("[^a-zA-Z0-9._-]"), "_").take(80)
    val file = File(directory, "document_${System.currentTimeMillis()}_$safeName")

    try {
        context.contentResolver.openInputStream(uri).use { input ->
            if (input == null) {
                throw Exception("Could not open the selected document.")
            }

            file.outputStream().use { output ->
                val buffer = ByteArray(8192)
                var total = 0L

                while (true) {
                    val count = input.read(buffer)
                    if (count == -1) break
                    total += count
                    if (total > GURU_MAX_DOCUMENT_SIZE) {
                        throw Exception("Document is larger than the 15 MB limit.")
                    }
                    output.write(buffer, 0, count)
                }
            }
        }

        if (!file.exists() || file.length() == 0L) {
            throw Exception("The selected document is empty.")
        }

        return file
    } catch (e: Exception) {
        runCatching { file.delete() }
        throw e
    }
}

fun getGuruDocumentName(
    context: Context,
    uri: Uri
): String {
    var name: String? = null
    try {
        context.contentResolver.query(
            uri,
            arrayOf(OpenableColumns.DISPLAY_NAME),
            null,
            null,
            null
        )?.use { cursor ->
            if (cursor.moveToFirst()) {
                val index = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                if (index >= 0) {
                    name = cursor.getString(index)
                }
            }
        }
    } catch (_: Exception) {
    }
    return name?.takeIf { it.isNotBlank() } ?: "Document"
}

/**
 * Extracts bounded UTF-8 text from PDF, DOCX, or TXT files.
 */
fun extractGuruDocumentText(
    context: Context,
    file: File,
    mimeType: String
): String {
    if (!file.exists()) {
        throw Exception("Document file could not be found.")
    }
    if (file.length() > GURU_MAX_DOCUMENT_SIZE) {
        throw Exception("Document is larger than the 15 MB limit.")
    }

    val (rawText, wasTruncated) = when {
        mimeType.contains("pdf", ignoreCase = true) ||
            file.extension.equals("pdf", true) -> {
            extractGuruPdfText(context, file)
        }

        mimeType.contains("wordprocessingml", ignoreCase = true) ||
            file.extension.equals("docx", true) -> {
            file.inputStream().use { extractDocxTextFromStream(it) }
        }

        mimeType.startsWith("text/", ignoreCase = true) ||
            file.extension.equals("txt", true) -> {
            extractBoundedPlainText(file)
        }

        else -> {
            throw Exception("Unsupported file format. Please select a PDF, DOCX, or TXT file.")
        }
    }

    return finalizeExtractedText(rawText, wasTruncated)
}

internal fun finalizeExtractedText(
    rawText: String,
    alreadyTruncated: Boolean = false,
    maxChars: Int = GURU_MAX_EXTRACTED_CHARS
): String {
    val cleaned = rawText
        .replace("\u0000", "")
        .replace(Regex("[ \\t]+\\n"), "\n")
        .replace(Regex("\\n{3,}"), "\n\n")
        .trim()

    if (cleaned.isBlank()) {
        throw Exception("No readable text was found in this document. It may be a scanned image PDF.")
    }

    return if (cleaned.length > maxChars) {
        cleaned.take(maxChars).trimEnd() + TRUNCATION_NOTICE
    } else if (alreadyTruncated) {
        cleaned + TRUNCATION_NOTICE
    } else {
        cleaned
    }
}

internal fun extractBoundedPlainText(
    file: File,
    maxChars: Int = GURU_MAX_EXTRACTED_CHARS
): Pair<String, Boolean> {
    val sb = StringBuilder()
    var truncated = false
    file.bufferedReader(Charsets.UTF_8).use { reader ->
        val buf = CharArray(4096)
        while (true) {
            val read = reader.read(buf)
            if (read == -1) break
            val remaining = maxChars - sb.length
            if (remaining <= 0) {
                truncated = true
                break
            }
            if (read > remaining) {
                sb.append(buf, 0, remaining)
                truncated = true
                break
            } else {
                sb.append(buf, 0, read)
            }
        }
    }
    return sb.toString() to truncated
}

private const val GURU_MAX_PDF_PAGES = 200
private const val GURU_PDF_PARSE_TIMEOUT_MS = 20_000L

private fun extractGuruPdfText(
    context: Context,
    file: File
): Pair<String, Boolean> {
    // S17: run the actual parse on a dedicated worker with a hard wall-clock timeout so a
    // maliciously crafted PDF (deeply nested objects, pathological content streams) cannot hang
    // the caller forever -- extractGuruDocumentText() is already invoked off the main thread, but
    // without a timeout a hostile file could still starve that background thread indefinitely.
    val executor = java.util.concurrent.Executors.newSingleThreadExecutor()
    val future = executor.submit<Pair<String, Boolean>> { extractGuruPdfTextBlocking(context, file) }
    return try {
        future.get(GURU_PDF_PARSE_TIMEOUT_MS, java.util.concurrent.TimeUnit.MILLISECONDS)
    } catch (e: java.util.concurrent.TimeoutException) {
        future.cancel(true)
        throw Exception("This PDF took too long to read and was stopped to protect the app.")
    } catch (e: java.util.concurrent.ExecutionException) {
        throw Exception(e.cause?.message ?: "Failed to read PDF document.")
    } finally {
        executor.shutdownNow()
    }
}

private fun extractGuruPdfTextBlocking(
    context: Context,
    file: File
): Pair<String, Boolean> {
    return try {
        PDFBoxResourceLoader.init(context.applicationContext)
        // S17: cap how much of the file PDFBox is allowed to buffer in RAM; anything beyond the
        // threshold spills to a private temp file instead of growing heap allocations without
        // bound, so a malicious/huge PDF cannot OOM the app.
        val memUsage = com.tom_roush.pdfbox.io.MemoryUsageSetting
            .setupMixed(32L * 1024L * 1024L)
            .setTempDir(context.cacheDir)
        PDDocument.load(file, memUsage).use { document ->
            if (document.isEncrypted) {
                throw Exception("Password-protected PDFs are not supported.")
            }
            val totalPages = document.numberOfPages
            if (totalPages == 0) return "" to false
            if (totalPages > GURU_MAX_PDF_PAGES) {
                throw Exception("This PDF has $totalPages pages, which is over the $GURU_MAX_PDF_PAGES-page limit.")
            }

            val stripper = PDFTextStripper()
            val output = StringBuilder()
            var truncated = false

            // Extract page-by-page and stop early once character budget is reached.
            for (page in 1..totalPages) {
                stripper.startPage = page
                stripper.endPage = page
                val pageText = stripper.getText(document)
                val remaining = (GURU_MAX_EXTRACTED_CHARS + 1) - output.length
                if (remaining <= 0) {
                    truncated = true
                    break
                }
                if (pageText.length >= remaining) {
                    output.append(pageText, 0, remaining)
                    truncated = true
                    break
                }
                output.append(pageText)
            }
            output.toString() to truncated
        }
    } catch (e: Exception) {
        throw Exception(e.message ?: "Failed to read PDF document.")
    }
}

/**
 * Extracts text from word/document.xml inside a DOCX zip stream with strict decompressed
 * byte and character caps, while preserving paragraph and line breaks.
 */
internal fun extractDocxTextFromStream(
    inputStream: InputStream,
    maxChars: Int = GURU_MAX_EXTRACTED_CHARS,
    maxXmlBytes: Long = GURU_MAX_DOCX_XML_BYTES,
    parserFactory: () -> XmlPullParser = { Xml.newPullParser() }
): Pair<String, Boolean> {
    return try {
        ZipInputStream(inputStream).use { zip ->
            var entry = zip.nextEntry
            while (entry != null) {
                if (entry.name == "word/document.xml") {
                    val limited = LimitedInputStream(zip, maxXmlBytes)
                    val parser = parserFactory()
                    parser.setInput(limited, "UTF-8")

                    val output = StringBuilder()
                    var truncated = false
                    var insideTextTag = false
                    var event = parser.eventType

                    while (event != XmlPullParser.END_DOCUMENT) {
                        when (event) {
                            // S7/S8: explicitly refuse to expand any DTD/entity constructs rather
                            // than relying solely on the parser's default (non-expanding) behavior.
                            // Android's XmlPullParser never resolves external entities, but this
                            // makes the refusal explicit and auditable instead of implicit.
                            XmlPullParser.DOCDECL, XmlPullParser.ENTITY_REF -> {
                                throw Exception("This DOCX contains an unsupported XML construct and cannot be read.")
                            }
                            XmlPullParser.START_TAG -> {
                                val tag = parser.name
                                if (tag == "w:t" || tag == "t") {
                                    insideTextTag = true
                                } else if (tag == "w:br" || tag == "br") {
                                    if (output.length < maxChars) output.append('\n')
                                } else if (tag == "w:tab" || tag == "tab") {
                                    if (output.length < maxChars) output.append('\t')
                                }
                            }
                            XmlPullParser.TEXT -> {
                                val value = if (insideTextTag) parser.text else null
                                if (!value.isNullOrEmpty()) {
                                    val remaining = maxChars - output.length
                                    if (remaining <= 0) {
                                        truncated = true
                                        break
                                    }
                                    if (value.length > remaining) {
                                        output.append(value, 0, remaining)
                                        truncated = true
                                        break
                                    } else {
                                        output.append(value)
                                    }
                                }
                            }
                            XmlPullParser.END_TAG -> {
                                val tag = parser.name
                                if (tag == "w:t" || tag == "t") {
                                    insideTextTag = false
                                } else if ((tag == "w:p" || tag == "p" || tag == "w:tr" || tag == "tr") &&
                                    output.isNotEmpty() && output.last() != '\n'
                                ) {
                                    if (output.length < maxChars) output.append('\n')
                                } else if ((tag == "w:tc" || tag == "tc") &&
                                    output.isNotEmpty() && output.last() != ' ' && output.last() != '\n'
                                ) {
                                    if (output.length < maxChars) output.append("  ")
                                }
                            }
                        }
                        event = parser.next()
                    }
                    return output.toString() to truncated
                }
                zip.closeEntry()
                entry = zip.nextEntry
            }
            throw Exception("Could not find readable text inside this DOCX file.")
        }
    } catch (e: Exception) {
        throw Exception(e.message ?: "Failed to read DOCX document.")
    }
}

/**
 * Heuristic check for scanned / handwritten image-only PDFs where text extraction yields
 * fewer than ~25 readable alphanumeric characters per page — catches multi-page scanned PDFs
 * even when every page contains a tiny watermark or "Page X of N" footer!
 */
internal fun isLikelyScannedPdfText(extractedText: String, pageCount: Int): Boolean {
    val strippedFooters = extractedText
        .replace(Regex("""(?im)\bpage\s+\d+(\s*(of|/)\s*\d+)?\b"""), " ")
        .replace(Regex("""(?im)\bscanned\s+(with|by)\s+[a-z0-9 ._+-]{2,32}\b"""), " ")
    val cleanAlnum = strippedFooters.count { it.isLetterOrDigit() }
    if (cleanAlnum == 0) return true
    val safePages = pageCount.coerceAtLeast(1)
    val avgPerPage = cleanAlnum.toDouble() / safePages.toDouble()
    return avgPerPage < 25.0 && (safePages > 1 || cleanAlnum < 120)
}

/** Returns actual page count of a local PDF file via built-in Android PdfRenderer (or 1 on failure). */
internal fun getPdfPageCount(pdfFile: File): Int {
    if (!pdfFile.exists() || !pdfFile.isFile) return 1
    var pfd: ParcelFileDescriptor? = null
    var renderer: PdfRenderer? = null
    return try {
        pfd = ParcelFileDescriptor.open(pdfFile, ParcelFileDescriptor.MODE_READ_ONLY)
        renderer = PdfRenderer(pfd)
        renderer.pageCount.coerceAtLeast(1)
    } catch (_: Exception) {
        1
    } finally {
        runCatching { renderer?.close() }
        runCatching { pfd?.close() }
    }
}

/**
 * Uses Android's built-in `PdfRenderer` (zero extra dependencies) to rasterize up to [maxPages]
 * of a scanned or handwritten PDF into compressed JPEG images inside app-private storage,
 * allowing Vision AI models to read notes, diagrams, and equations directly!
 */
internal fun renderPdfPagesToVisionImages(
    context: Context,
    pdfFile: File,
    maxPages: Int = 4,
    maxDimensionPx: Int = 2200
): List<Pair<String, String>> {
    if (!pdfFile.exists() || !pdfFile.isFile) return emptyList()
    val results = mutableListOf<Pair<String, String>>()
    var pfd: ParcelFileDescriptor? = null
    var renderer: PdfRenderer? = null
    try {
        pfd = ParcelFileDescriptor.open(pdfFile, ParcelFileDescriptor.MODE_READ_ONLY)
        renderer = PdfRenderer(pfd)
        val total = renderer.pageCount.coerceAtMost(maxPages.coerceIn(1, 6))
        val outDir = File(context.filesDir, "guru_images").apply { mkdirs() }
        val stamp = System.currentTimeMillis()
        for (i in 0 until total) {
            val page = renderer.openPage(i)
            var bmp: Bitmap? = null
            try {
                val srcW = page.width.coerceAtLeast(1)
                val srcH = page.height.coerceAtLeast(1)
                val scale = (maxDimensionPx.toFloat() / maxOf(srcW, srcH).toFloat()).coerceIn(0.5f, 3.5f)
                val dstW = (srcW * scale).toInt().coerceIn(480, maxDimensionPx)
                val dstH = (srcH * scale).toInt().coerceIn(480, maxDimensionPx)
                bmp = Bitmap.createBitmap(dstW, dstH, Bitmap.Config.ARGB_8888)
                Canvas(bmp).drawColor(Color.WHITE)
                page.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_PRINT)
                val outFile = File(outDir, "pdf_scan_${stamp}_p${i + 1}.jpg")
                outFile.outputStream().use { fos ->
                    bmp.compress(Bitmap.CompressFormat.JPEG, 90, fos)
                }
                GuruImageOcr.preWarmCacheAsync(context, outFile.absolutePath)
                results.add(outFile.absolutePath to "image/jpeg")
            } finally {
                bmp?.recycle()
                page.close()
            }
        }
    } catch (_: Exception) {
    } finally {
        runCatching { renderer?.close() }
        runCatching { pfd?.close() }
    }
    return results
}

