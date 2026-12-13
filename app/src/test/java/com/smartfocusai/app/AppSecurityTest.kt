package com.smartfocusai.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * S27: consolidated security regression suite. One file, one place a reviewer/CI gate can point
 * at to confirm every headline security control still behaves as documented in SECURITY.md:
 * CustomEndpointPolicy (S3), the redaction table (S5), image downscale bounds (S6), the DOCX
 * zip-bomb abort (S7), and the external-URL scheme allowlist (S9).
 */
class AppSecurityTest {

    // --- S3: CustomEndpointPolicy table ---------------------------------------------------------

    @Test
    fun customEndpointPolicyValidateFormatTable() {
        val cases = listOf(
            "https://api.example.com/v1/chat/completions" to true,
            "http://api.example.com/v1/chat/completions" to false, // non-https
            "file:///etc/passwd" to false,                          // non-https scheme
            "ftp://api.example.com/v1" to false,                    // non-https scheme
            "https://user:pass@api.example.com/v1" to false,        // userinfo
            "https://api.example.com/v1#frag" to false,             // fragment
            "https://printer.local/v1" to false,                    // .local hostname
            "https://box.internal/v1" to false,                     // .internal hostname
            "https://127.0.0.1/v1" to false,                        // loopback literal
            "https://192.168.1.5/v1" to false,                      // private literal
            "" to false                                              // empty
        )
        for ((url, expectedOk) in cases) {
            val result = CustomEndpointPolicy.validateFormat(url)
            assertEquals("validateFormat($url)", expectedOk, result.isSuccess)
        }
    }

    @Test
    fun customEndpointPolicyValidateResolvedHostRejectsLoopbackAndCgnatByAddress() {
        fun v4(vararg b: Int) = java.net.InetAddress.getByAddress(b.map { it.toByte() }.toByteArray())
        assertTrue(isUnsafeResolvedAddress(v4(127, 0, 0, 1)))
        assertTrue(isUnsafeResolvedAddress(v4(169, 254, 169, 254))) // cloud metadata range
        assertTrue(isUnsafeResolvedAddress(v4(100, 64, 0, 1)))      // CGNAT 100.64.0.0/10
        assertTrue(isUnsafeResolvedAddress(v4(0, 0, 0, 0)))
        assertFalse(isUnsafeResolvedAddress(v4(93, 184, 216, 34)))  // public address
        // Real DNS-resolution path: "localhost" always resolves loopback regardless of platform.
        assertTrue(CustomEndpointPolicy.validateResolvedHost("localhost").isFailure)
    }

    @Test
    fun customEndpointPolicyValidateUrlRejectsEndToEndForLoopbackHostname() {
        // Combined format+resolution check must refuse a loopback hostname even though its
        // *format* (https, no userinfo/fragment, not a literal private IP string) is otherwise fine.
        val result = CustomEndpointPolicy.validateUrl("https://localhost/v1/chat/completions")
        assertTrue(result.isFailure)
    }

    // --- S5: redaction table -----------------------------------------------------------------

    @Test
    fun redactionPatternSweepTable() {
        val cases = listOf(
            "key=AIzaSyA1b2C3d4E5f6G7h8I9j0K1l2M3n4O5p6Q7",
            "Authorization sk-ABCDEFGHIJKLMNOPQRSTUVWX0123456789abcd",
            "token gsk_ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmn01",
            "search key tvly-ABCDEFGHIJ1234567890",
            "header Bearer abcdef0123456789.xyz"
        )
        for (raw in cases) {
            val redacted = redactKnownSecretPatterns(raw)
            assertTrue("expected $raw to be redacted, got $redacted", redacted.contains("[REDACTED]"))
        }
    }

    @Test
    fun redactForDisplayRedactsCallerSuppliedSecretVerbatimAndUrlEncoded() {
        val secret = "sk-test+abc/123="
        val rawMsg = "Failed calling endpoint with $secret and sk-test%2Babc%2F123%3D"
        val redacted = redactForDisplay(rawMsg, secret)
        assertFalse(redacted.contains(secret))
        assertFalse(redacted.contains("%2B"))
    }

    // --- S6: image downscale bounds -----------------------------------------------------------

    @Test
    fun imageDownscaleNeverUpscalesAndCapsLongSideAtMaxDimension() {
        // Small image: never upscaled.
        val (w1, h1) = AiTutorStorage.computeTargetImageDimensions(400, 300)
        assertEquals(400, w1)
        assertEquals(300, h1)

        // Huge normal-aspect image: capped at the 3072px longest-side bound.
        val (w2, h2) = AiTutorStorage.computeTargetImageDimensions(9000, 6000)
        assertTrue("longest side must be capped, got $w2", maxOf(w2, h2) <= 3072)

        // Huge tall screenshot (>2.2:1 aspect): still bounded, never unbounded.
        val (w3, h3) = AiTutorStorage.computeTargetImageDimensions(1080, 20000)
        assertTrue("tall screenshot longest side must stay bounded, got $h3", h3 <= 4608)
    }

    @Test
    fun sampleSizeDecodeShrinksLargeImagesByPowerOfTwo() {
        val sample = AiTutorStorage.calculateInSampleSize(8000, 6000, 1024)
        assertTrue("sample size should shrink a huge image, got $sample", sample >= 2)
        assertEquals(1, AiTutorStorage.calculateInSampleSize(500, 400, 1024))
    }

    // --- S7: DOCX zip-bomb abort -----------------------------------------------------------

    @Test(expected = Exception::class)
    fun docxZipBombAbortsOnUncompressedByteCap() {
        val out = java.io.ByteArrayOutputStream()
        java.util.zip.ZipOutputStream(out).use { zip ->
            zip.putNextEntry(java.util.zip.ZipEntry("word/document.xml"))
            val hugeXml = "<w:document><w:body>" +
                "<w:p><w:r><w:t>1234567890</w:t></w:r></w:p>".repeat(2_000) +
                "</w:body></w:document>"
            zip.write(hugeXml.toByteArray(Charsets.UTF_8))
            zip.closeEntry()
        }
        extractDocxTextFromStream(
            inputStream = java.io.ByteArrayInputStream(out.toByteArray()),
            maxChars = 1_000_000,
            maxXmlBytes = 2048L, // tiny cap -- must abort well before the full (larger) XML is read
            parserFactory = { org.kxml2.io.KXmlParser() }
        )
    }

    // --- S9: external-URL scheme allowlist table ------------------------------------------------

    @Test
    fun externalUrlSchemeAllowlistTable() {
        val cases = listOf(
            "https://en.wikipedia.org/wiki/Focus" to true,
            "http://example.com" to true,
            "javascript:alert(1)" to false,
            "intent://scan/#Intent;end" to false,
            "file:///data/local/tmp" to false,
            "content://media/external/images/1" to false,
            "market://details?id=com.evil.app" to false,
            "tel:1234567890" to false,
            "http://169.254.169.254/latest/meta-data" to false, // cloud metadata, string-literal host
            "https://127.0.0.1/secret" to false,
            "" to false
        )
        for ((url, expectedSafe) in cases) {
            assertEquals("isSafeExternalWebUrl($url)", expectedSafe, isSafeExternalWebUrl(url))
        }
    }
}
