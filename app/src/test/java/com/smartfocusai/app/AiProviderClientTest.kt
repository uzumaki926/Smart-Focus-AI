package com.smartfocusai.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AiProviderClientTest {

    @Test
    fun validatesCustomApiEndpointRequiresHttps() {
        assertTrue(validateCustomApiEndpoint("https://api.example.com/v1/chat/completions").isSuccess)
        assertTrue(validateCustomApiEndpoint("http://api.example.com/v1/chat/completions").isFailure)
        assertTrue(validateCustomApiEndpoint("file:///etc/passwd").isFailure)
        assertTrue(validateCustomApiEndpoint("").isFailure)
        assertTrue(validateCustomApiEndpoint("https://").isFailure)
    }

    @Test
    fun blocksUnsafeExternalWebSchemes() {
        assertTrue(isSafeExternalWebUrl("https://en.wikipedia.org/wiki/Focus"))
        assertTrue(isSafeExternalWebUrl("http://example.com"))
        assertFalse(isSafeExternalWebUrl("javascript:alert(1)"))
        assertFalse(isSafeExternalWebUrl("tel:1234567890"))
        assertFalse(isSafeExternalWebUrl("file:///data/local/tmp"))
        assertFalse(isSafeExternalWebUrl("intent://scan/#Intent;end"))
    }

    @Test
    fun redactsRawAndUrlEncodedSecrets() {
        val secret = "sk-test+abc/123="
        val rawMsg = "Failed calling endpoint with $secret and sk-test%2Babc%2F123%3D"
        val redacted = redactSecret(rawMsg, secret)
        assertFalse(redacted.contains(secret))
        assertFalse(redacted.contains("%2B"))
        assertEquals("Failed calling endpoint with [HIDDEN] and [HIDDEN]", redacted)
    }

    @Test
    fun parsesGeminiValidAndSafetyBlockedResponses() {
        val okJson = """{"candidates":[{"content":{"parts":[{"text":"Hello "},{"text":"student!"}]}}]}"""
        assertEquals("Hello student!", parseGeminiAnswer(okJson))

        val blockedJson = """{"candidates":[{"finishReason":"SAFETY"}]}"""
        val err = runCatching { parseGeminiAnswer(blockedJson) }.exceptionOrNull()
        assertTrue(err?.message?.contains("SAFETY") == true)

        val promptBlocked = """{"promptFeedback":{"blockReason":"PROHIBITED_CONTENT"}}"""
        val err2 = runCatching { parseGeminiAnswer(promptBlocked) }.exceptionOrNull()
        assertTrue(err2?.message?.contains("PROHIBITED_CONTENT") == true)
    }

    @Test
    fun parsesOpenAiStringAndArrayContent() {
        val strJson = """{"choices":[{"message":{"content":"Answer text"}}]}"""
        assertEquals("Answer text", parseOpenAiCompatibleAnswer(strJson))

        val arrJson = """{"choices":[{"message":{"content":[{"type":"text","text":"Part 1 "},{"type":"text","text":"Part 2"}]}}]}"""
        assertEquals("Part 1 Part 2", parseOpenAiCompatibleAnswer(arrJson))
    }

    @Test
    fun budgetsDocumentContextPrioritizingNewestTurn() {
        val olderDoc = GuruChatMessage(text = "Q1", isUser = true, documentName = "old.pdf", documentText = "X".repeat(50_000))
        val newerDoc = GuruChatMessage(text = "Q2", isUser = true, documentName = "new.pdf", documentText = "Y".repeat(50_000))
        val plan = buildDocumentInclusionPlan(listOf(olderDoc, newerDoc))
        assertEquals(50_000, plan[1])
        assertEquals(15_000, plan[0])
    }

    @Test
    fun tavilyResultsDeduplicateUrlsWithMatchingIndices() {
        val body = """
            {
              "results": [
                {"title": "Alpha", "url": "https://a.example", "content": "First summary"},
                {"title": "Alpha Duplicate", "url": "https://a.example", "content": "Duplicate"},
                {"title": "Beta", "url": "https://b.example", "content": "Second summary"}
              ]
            }
        """.trimIndent()
        val parsed = parseTavilyResults(body)
        assertEquals(2, parsed.sources.size)
        assertEquals("First summary", parsed.sources[0].snippet)
        assertEquals("Second summary", parsed.sources[1].snippet)
        assertTrue(parsed.contextText.contains("[1] Alpha"))
        assertTrue(parsed.contextText.contains("[2] Beta"))
        assertFalse(parsed.contextText.contains("Alpha Duplicate"))
    }

    @Test
    fun normalizesSecretKeysAndBuildsOmittedOrTruncatedDocPrompts() {
        assertEquals("sk-abc123", normalizeSecretKey("  \"sk-abc\r\n123\"  "))

        val msg = GuruChatMessage(
            text = "",
            isUser = true,
            documentName = "notes.pdf",
            documentText = "0123456789ABCDEF"
        )
        val omitted = buildPromptTextForAi(msg, includeDocumentBody = false)
        assertTrue(omitted.contains("notes.pdf"))
        assertTrue(omitted.contains("omitted"))
        assertFalse(omitted.contains("0123456789"))

        val truncated = buildPromptTextForAi(msg, includeDocumentBody = true, docCharBudget = 8)
        assertTrue(truncated.contains("01234567"))
        assertTrue(truncated.contains("truncated for context window"))
    }
}
