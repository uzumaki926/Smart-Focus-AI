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

    @Test
    fun blocksLoopbackAndPrivateIpExternalWebUrls() {
        assertFalse(isSafeExternalWebUrl("http://localhost:8080/img.png"))
        assertFalse(isSafeExternalWebUrl("https://127.0.0.1/secret"))
        assertFalse(isSafeExternalWebUrl("https://10.0.0.5/internal.jpg"))
        assertFalse(isSafeExternalWebUrl("https://192.168.1.1/router.png"))
        assertFalse(isSafeExternalWebUrl("https://172.16.10.2/a.png"))
        assertFalse(isSafeExternalWebUrl("http://169.254.169.254/latest/meta-data"))
        assertFalse(isSafeExternalWebUrl("https://[::1]/a.png"))
        assertTrue(isSafeExternalWebUrl("https://upload.wikimedia.org/wikipedia/commons/test.png"))
    }

    @Test
    fun extractsCloudflareAccountIdFromBareIdOrFullUrl() {
        val id = "0123456789abcdef0123456789abcdef"
        assertEquals(id, extractCloudflareAccountId(id))
        assertEquals(
            id,
            extractCloudflareAccountId("https://api.cloudflare.com/client/v4/accounts/$id/ai/v1/chat/completions")
        )
        assertEquals(
            id,
            extractCloudflareAccountId("https://api.cloudflare.com/client/v4/accounts/$id/ai/run/@cf/black-forest-labs/flux-1-schnell")
        )
        assertEquals(null, extractCloudflareAccountId("YOUR_ACCOUNT_ID"))
        assertEquals(null, extractCloudflareAccountId("https://evil.example.com/client/v4/accounts/$id/ai/v1"))
        assertEquals(null, extractCloudflareAccountId("short"))
    }

    @Test
    fun openAiRequestUsesMaxCompletionTokensAndOmitsFixedReasoningTemperature() {
        val msgs = listOf(GuruChatMessage("Solve 2x + 3 = 7", true))

        val gpt6Req = buildOpenAiRequest(
            model = "gpt-6-luna",
            systemPrompt = "Tutor",
            recentMessages = msgs,
            docBudgets = emptyMap(),
            maxTokens = 4_096,
            useMaxCompletionTokens = true
        )
        assertEquals(4_096, gpt6Req.getInt("max_completion_tokens"))
        assertFalse(gpt6Req.has("max_tokens"))
        assertFalse(gpt6Req.has("temperature"))

        val gpt41Req = buildOpenAiRequest(
            model = "gpt-4.1-mini",
            systemPrompt = "Tutor",
            recentMessages = msgs,
            docBudgets = emptyMap(),
            maxTokens = 2_048,
            useMaxCompletionTokens = true
        )
        assertEquals(2_048, gpt41Req.getInt("max_completion_tokens"))
        assertFalse(gpt41Req.has("max_tokens"))
        assertTrue(gpt41Req.has("temperature"))

        val groqReq = buildOpenAiRequest(
            model = "llama-3.3-70b-versatile",
            systemPrompt = "Tutor",
            recentMessages = msgs,
            docBudgets = emptyMap(),
            maxTokens = 2_048,
            useMaxCompletionTokens = false
        )
        assertEquals(2_048, groqReq.getInt("max_tokens"))
        assertFalse(groqReq.has("max_completion_tokens"))
        assertTrue(groqReq.has("temperature"))
    }

    @Test
    fun geminiRequestCapsInlinedImageTurnsAndRespectsIncludeImagesFalse() {
        val imgFiles = (1..4).map { idx ->
            java.io.File.createTempFile("gem_cap_$idx", ".jpg").apply {
                writeBytes(byteArrayOf(0xFF.toByte(), 0xD8.toByte(), idx.toByte(), 0xFF.toByte(), 0xD9.toByte()))
            }
        }
        try {
            val msgs = imgFiles.mapIndexed { idx, file ->
                GuruChatMessage(
                    text = if (idx == 0) "" else "Question ${idx + 1}",
                    isUser = true,
                    imagePath = file.absolutePath,
                    imageMimeType = "image/jpeg"
                )
            }

            fun countInlineData(req: org.json.JSONObject): Int {
                val contents = req.getJSONArray("contents")
                var count = 0
                for (i in 0 until contents.length()) {
                    val parts = contents.getJSONObject(i).getJSONArray("parts")
                    for (j in 0 until parts.length()) {
                        if (parts.getJSONObject(j).has("inlineData")) count++
                    }
                }
                return count
            }

            val visionReq = buildGeminiRequest("Tutor", msgs, emptyMap(), includeImages = true)
            assertEquals(2, countInlineData(visionReq))
            assertEquals("MEDIA_RESOLUTION_HIGH", visionReq.getJSONObject("generationConfig").optString("mediaResolution"))

            // First older turn with blank text keeps a safe placeholder rather than disappearing
            val firstTurnText = visionReq.getJSONArray("contents").getJSONObject(0)
                .getJSONArray("parts").getJSONObject(0).optString("text")
            assertTrue(firstTurnText.contains("Attached photo"))

            val textOnlyReq = buildGeminiRequest("Tutor", msgs, emptyMap(), includeImages = false)
            assertEquals(0, countInlineData(textOnlyReq))
            assertFalse(textOnlyReq.getJSONObject("generationConfig").has("mediaResolution"))
        } finally {
            imgFiles.forEach { it.delete() }
        }
    }

    @Test
    fun textFreeDiagramPromptPlacesNoTextRuleAtFrontBeforeTruncationLimit() {
        val decision = GuruStudyImagePolicy.evaluateStudyPrompt("labeled diagram of stomata")
        val bp = GuruStudyImagePolicy.buildFallbackBlueprint(decision, "labeled diagram of stomata")
        val prompt = GuruStudyImagePolicy.composeImageApiPrompt(bp, compactLabels = true, textFreeIllustration = true)
        val first300 = prompt.take(300).lowercase()
        assertTrue(first300.contains("unlabeled"))
        assertTrue(first300.contains("no text"))
        assertTrue(first300.contains("no labels"))
    }

    @Test
    fun routineTaskAlarmRequestCodesAreDisjointPerTask() {
        val codesA = setOf(
            RoutineTaskAlarmReceiver.requestCodeForTask("task_alpha"),
            RoutineTaskAlarmReceiver.contentRequestCodeForTask("task_alpha"),
            RoutineTaskAlarmReceiver.startFocusRequestCodeForTask("task_alpha"),
            RoutineTaskAlarmReceiver.notificationIdForTask("task_alpha")
        )
        assertEquals(4, codesA.size)
        // Adjacent slot stride is 4, so distinct slots never overlap across alarm/content/start/notif IDs
        val alarmA = RoutineTaskAlarmReceiver.requestCodeForTask("task_alpha")
        val alarmB = RoutineTaskAlarmReceiver.requestCodeForTask("task_beta")
        if (alarmA != alarmB) {
            assertTrue(kotlin.math.abs(alarmA - alarmB) >= 4)
        }
    }
}
