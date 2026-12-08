package com.smartfocusai.app

import android.content.Context
import android.net.Uri
import android.util.Xml
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.text.PDFTextStripper
import org.xmlpull.v1.XmlPullParser
import java.io.File
import java.util.zip.ZipInputStream

private const val GURU_MAX_DOCUMENT_SIZE = 15L * 1024L * 1024L
private const val GURU_MAX_EXTRACTED_CHARS = 100000

/**
 * चुनी गई फाइल को ऐप के निजी स्टोरेज में कॉपी करता है।
 */
fun saveGuruDocument(
    context: Context,
    uri: Uri
): File {
    val directory = File(context.filesDir, "guru_documents")

    if (!directory.exists() && !directory.mkdirs()) {
        throw Exception("Document folder नहीं बन पाया।")
    }

    val name = getGuruDocumentName(context, uri)
    val safeName = name.replace(Regex("[^a-zA-Z0-9._-]"), "_")
    val file = File(
        directory,
        "document_${System.currentTimeMillis()}_$safeName"
    )

    try {
        context.contentResolver.openInputStream(uri).use { input ->
            if (input == null) {
                throw Exception("Document खोला नहीं जा सका।")
            }

            file.outputStream().use { output ->
                val buffer = ByteArray(8192)
                var total = 0L

                while (true) {
                    val count = input.read(buffer)
                    if (count == -1) break

                    total += count

                    if (total > GURU_MAX_DOCUMENT_SIZE) {
                        throw Exception("Document 15 MB से बड़ा है।")
                    }

                    output.write(buffer, 0, count)
                }
            }
        }
    } catch (e: Throwable) {
        // Never leave a partial copy behind when copying fails midway
        // (e.g. the size-limit error), otherwise guru_documents/ fills up.
        try {
            file.delete()
        } catch (_: Exception) {
        }
        throw e
    }

    if (!file.exists() || file.length() == 0L) {
        try {
            file.delete()
        } catch (_: Exception) {
        }
        throw Exception("Document खाली है।")
    }

    return file
}

/**
 * फाइल का नाम पता करता है।
 */
fun getGuruDocumentName(
    context: Context,
    uri: Uri
): String {
    var name: String? = null

    try {
        context.contentResolver.query(
            uri,
            arrayOf(android.provider.OpenableColumns.DISPLAY_NAME),
            null,
            null,
            null
        )?.use { cursor ->
            if (cursor.moveToFirst()) {
                val index = cursor.getColumnIndex(
                    android.provider.OpenableColumns.DISPLAY_NAME
                )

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
 * PDF, TXT और DOCX से टेक्स्ट निकालता है।
 */
fun extractGuruDocumentText(
    context: Context,
    file: File,
    mimeType: String
): String {
    if (!file.exists()) {
        throw Exception("Document file नहीं मिली।")
    }

    if (file.length() > GURU_MAX_DOCUMENT_SIZE) {
        throw Exception("Document 15 MB से बड़ा है।")
    }

    val text = when {
        mimeType.contains("pdf", ignoreCase = true) ||
            file.extension.equals("pdf", true) -> {
            extractGuruPdfText(context, file)
        }

        mimeType.contains("wordprocessingml", ignoreCase = true) ||
            file.extension.equals("docx", true) -> {
            extractGuruDocxText(file)
        }

        mimeType.startsWith("text/", ignoreCase = true) ||
            file.extension.equals("txt", true) -> {
            file.readText(Charsets.UTF_8)
        }

        else -> {
            throw Exception(
                "यह फाइल सपोर्ट नहीं होती। PDF, DOCX या TXT चुनें।"
            )
        }
    }

    val cleaned = text
        .replace("\u0000", "")
        .trim()

    if (cleaned.isBlank()) {
        throw Exception(
            "इस Document से पढ़ने योग्य Text नहीं मिला। " +
                "हो सकता है PDF scanned हो।"
        )
    }

    return if (cleaned.length > GURU_MAX_EXTRACTED_CHARS) {
        cleaned.take(GURU_MAX_EXTRACTED_CHARS) +
            "\n\n[बाकी Document का Text लंबाई सीमा के कारण शामिल नहीं किया गया।]"
    } else {
        cleaned
    }
}

/**
 * PDF से Text निकालता है।
 */
private fun extractGuruPdfText(
    context: Context,
    file: File
): String {
    return try {
        PDFBoxResourceLoader.init(context.applicationContext)

        PDDocument.load(file).use { document ->
            if (document.isEncrypted) {
                throw Exception("Password-protected PDF अभी सपोर्ट नहीं है।")
            }

            PDFTextStripper().getText(document)
        }
    } catch (e: Exception) {
        throw Exception(
            e.message ?: "PDF पढ़ने में समस्या आई।"
        )
    }
}

/**
 * DOCX के अंदर मौजूद word/document.xml से Text निकालता है।
 */
private fun extractGuruDocxText(file: File): String {
    return try {
        ZipInputStream(file.inputStream()).use { zip ->
            var entry = zip.nextEntry

            while (entry != null) {
                if (entry.name == "word/document.xml") {
                    val parser = Xml.newPullParser()
                    parser.setInput(zip, "UTF-8")

                    val output = StringBuilder()
                    var event = parser.eventType

                    while (event != XmlPullParser.END_DOCUMENT) {
                        if (event == XmlPullParser.TEXT) {
                            val value = parser.text

                            if (!value.isNullOrBlank()) {
                                output.append(value)
                                output.append(' ')
                            }
                        }

                        event = parser.next()
                    }

                    return output.toString()
                }

                zip.closeEntry()
                entry = zip.nextEntry
            }

            throw Exception("DOCX का Text नहीं मिला।")
        }
    } catch (e: Exception) {
        throw Exception(
            e.message ?: "DOCX पढ़ने में समस्या आई।"
        )
    }
}
