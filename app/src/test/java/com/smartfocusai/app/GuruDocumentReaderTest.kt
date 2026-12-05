package com.smartfocusai.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.kxml2.io.KXmlParser
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class GuruDocumentReaderTest {

    private fun buildDocxBytes(documentXml: String): ByteArray {
        val out = ByteArrayOutputStream()
        ZipOutputStream(out).use { zip ->
            zip.putNextEntry(ZipEntry("word/document.xml"))
            zip.write(documentXml.toByteArray(Charsets.UTF_8))
            zip.closeEntry()
        }
        return out.toByteArray()
    }

    @Test
    fun extractsDocxPreservingParagraphBreaks() {
        val xml = """
            <w:document>
              <w:body>
                <w:p><w:r><w:t>Chapter 1</w:t></w:r></w:p>
                <w:p><w:r><w:t>Photosynthesis converts light.</w:t></w:r></w:p>
              </w:body>
            </w:document>
        """.trimIndent()

        val (raw, truncated) = extractDocxTextFromStream(
            inputStream = ByteArrayInputStream(buildDocxBytes(xml)),
            parserFactory = { KXmlParser() }
        )
        assertFalse(truncated)
        val cleaned = finalizeExtractedText(raw, truncated)
        assertEquals("Chapter 1\nPhotosynthesis converts light.", cleaned)
    }

    @Test
    fun truncatesDocxWhenCharacterBudgetExceeded() {
        val bigText = "A".repeat(500)
        val xml = "<w:document><w:body><w:p><w:r><w:t>$bigText</w:t></w:r></w:p></w:body></w:document>"

        val (raw, truncated) = extractDocxTextFromStream(
            inputStream = ByteArrayInputStream(buildDocxBytes(xml)),
            maxChars = 120,
            parserFactory = { KXmlParser() }
        )
        assertTrue(truncated)
        assertEquals(120, raw.length)
        val finalized = finalizeExtractedText(raw, truncated, maxChars = 120)
        assertTrue(finalized.contains("omitted due to length limit"))
    }

    @Test(expected = Exception::class)
    fun rejectsZipBombExceedingMaxXmlBytes() {
        val hugeXml = "<w:document><w:body>" + "<w:p><w:r><w:t>1234567890</w:t></w:r></w:p>".repeat(500) + "</w:body></w:document>"
        extractDocxTextFromStream(
            inputStream = ByteArrayInputStream(buildDocxBytes(hugeXml)),
            maxChars = 100_000,
            maxXmlBytes = 1024L,
            parserFactory = { KXmlParser() }
        )
    }

    @Test(expected = Exception::class)
    fun throwsOnBlankExtractedText() {
        finalizeExtractedText("   \u0000 \n\n  ")
    }

    @Test
    fun ignoresDocxFieldCodesOutsideTextTags() {
        val xml = """
            <w:document>
              <w:body>
                <w:p>
                  <w:r><w:instrText>HYPERLINK "https://example.com"</w:instrText></w:r>
                  <w:r><w:t>Visible heading</w:t></w:r>
                </w:p>
              </w:body>
            </w:document>
        """.trimIndent()
        val (raw, truncated) = extractDocxTextFromStream(
            inputStream = ByteArrayInputStream(buildDocxBytes(xml)),
            parserFactory = { KXmlParser() }
        )
        assertFalse(truncated)
        assertEquals("Visible heading", finalizeExtractedText(raw, truncated))
    }

    @Test
    fun extractsBoundedPlainTextWithExactTruncation() {
        val tmp = java.io.File.createTempFile("guru-txt-test", ".txt")
        try {
            tmp.writeText("HelloWorld".repeat(20), Charsets.UTF_8)
            val (text, truncated) = extractBoundedPlainText(tmp, maxChars = 42)
            assertTrue(truncated)
            assertEquals(42, text.length)
        } finally {
            tmp.delete()
        }
    }
}
