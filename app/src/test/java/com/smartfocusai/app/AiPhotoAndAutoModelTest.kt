package com.smartfocusai.app

import androidx.exifinterface.media.ExifInterface
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class AiPhotoAndAutoModelTest {

    @Test
    fun openRouterLiveDiscoveryRanksOnlyFreeModelsPerTaskKind() {
        val sampleJson = """
            {
              "data": [
                {
                  "id": "openai/gpt-4o",
                  "context_length": 128000,
                  "pricing": { "prompt": "0.0000025", "completion": "0.00001" },
                  "architecture": { "input_modalities": ["text", "image"], "output_modalities": ["text"] }
                },
                {
                  "id": "nvidia/nemotron-3.5-content-safety:free",
                  "context_length": 128000,
                  "pricing": { "prompt": "0", "completion": "0" },
                  "architecture": { "input_modalities": ["text", "image"], "output_modalities": ["text"] }
                },
                {
                  "id": "meta-llama/llama-3.3-70b-instruct:free",
                  "context_length": 131072,
                  "pricing": { "prompt": "0", "completion": "0" },
                  "architecture": { "input_modalities": ["text"], "output_modalities": ["text"] }
                },
                {
                  "id": "google/gemma-4-31b-it:free",
                  "context_length": 262144,
                  "pricing": { "prompt": "0", "completion": "0" },
                  "architecture": { "input_modalities": ["text", "image", "video"], "output_modalities": ["text"] }
                },
                {
                  "id": "qwen/qwen3.8-27b:free",
                  "context_length": 262144,
                  "pricing": { "prompt": "0", "completion": "0" },
                  "architecture": { "input_modalities": ["text", "image"], "output_modalities": ["text"] }
                },
                {
                  "id": "nvidia/nemotron-3.5-super-vl:free",
                  "context_length": 1000000,
                  "pricing": { "prompt": "0.000000", "completion": "0.000000" },
                  "architecture": { "input_modalities": ["text", "image"], "output_modalities": ["text"] }
                },
                {
                  "id": "openrouter/auto",
                  "context_length": 200000,
                  "pricing": { "prompt": "-1", "completion": "-1" },
                  "architecture": { "input_modalities": ["text", "image"], "output_modalities": ["text"] }
                }
              ]
            }
        """.trimIndent()

        val visionModels = AiAutoModelRouter.parseAndRankOpenRouterFreeModels(sampleJson, AiTaskKind.VISION)
        assertTrue(visionModels.isNotEmpty())
        assertFalse("Paid model must never be selected", "openai/gpt-4o" in visionModels)
        assertFalse("Safety/guard model must be excluded", "nvidia/nemotron-3.5-content-safety:free" in visionModels)
        assertFalse("Text-only model must be excluded for VISION", "meta-llama/llama-3.3-70b-instruct:free" in visionModels)
        assertFalse("Router sentinel with -1 price must be excluded", "openrouter/auto" in visionModels)
        assertEquals(
            "Dedicated high-res OCR VL model should rank first for VISION over Gemma 4 default token budget",
            "nvidia/nemotron-3.5-super-vl:free",
            visionModels.first()
        )
        assertTrue("google/gemma-4-31b-it:free" in visionModels)
        assertTrue("qwen/qwen3.8-27b:free" in visionModels)

        val docModels = AiAutoModelRouter.parseAndRankOpenRouterFreeModels(sampleJson, AiTaskKind.DOCUMENT)
        assertTrue(docModels.isNotEmpty())
        assertEquals(
            "1M-context free model should rank first for DOCUMENT tasks",
            "nvidia/nemotron-3.5-super-vl:free",
            docModels.first()
        )
        assertFalse("openai/gpt-4o" in docModels)

        val chatModels = AiAutoModelRouter.parseAndRankOpenRouterFreeModels(sampleJson, AiTaskKind.CHAT)
        assertTrue(chatModels.isNotEmpty())
        assertEquals("google/gemma-4-31b-it:free", chatModels.first())
        assertFalse("openai/gpt-4o" in chatModels)
        assertFalse("nvidia/nemotron-3.5-content-safety:free" in chatModels)
    }

    @Test
    fun groqLiveDiscoveryFiltersInactiveAndNonChatModels() {
        val withVision = """
            {
              "data": [
                { "id": "whisper-large-v3", "active": true, "context_window": 448 },
                { "id": "meta-llama/llama-guard-4-12b", "active": true, "context_window": 131072 },
                { "id": "meta-llama/llama-4-scout-17b-16e-instruct", "active": false, "context_window": 131072 },
                { "id": "llama-3.3-70b-versatile", "active": true, "context_window": 131072 },
                { "id": "qwen/qwen3.8-27b", "active": true, "context_window": 131072 }
              ]
            }
        """.trimIndent()

        val vision = AiAutoModelRouter.parseAndRankGroqModels(withVision, AiTaskKind.VISION)
        assertEquals(listOf("qwen/qwen3.8-27b"), vision)

        val chat = AiAutoModelRouter.parseAndRankGroqModels(withVision, AiTaskKind.CHAT)
        assertEquals("llama-3.3-70b-versatile", chat.first())
        assertFalse("whisper-large-v3" in chat)
        assertFalse("meta-llama/llama-guard-4-12b" in chat)

        val textOnly = """
            { "data": [ { "id": "llama-3.3-70b-versatile", "active": true, "context_window": 131072 } ] }
        """.trimIndent()
        assertTrue(AiAutoModelRouter.parseAndRankGroqModels(textOnly, AiTaskKind.VISION).isEmpty())
    }

    @Test
    fun autoModeDefaultsLegacyMigrationAndVisionSafetyNetWork() {
        assertTrue(AiAutoModelRouter.isAutoModelSelection("openrouter", AUTO_MODEL_ID))
        assertTrue(AiAutoModelRouter.isAutoModelSelection("openrouter", ""))
        assertTrue(AiAutoModelRouter.isAutoModelSelection("gemini", "AUTO"))
        assertFalse(AiAutoModelRouter.isAutoModelSelection("custom", "auto"))
        assertFalse(AiAutoModelRouter.isAutoModelSelection("openrouter", "openai/gpt-4o"))

        assertEquals("Auto (Best Free)", AiAutoModelRouter.formatModelDisplayLabel("openrouter", AUTO_MODEL_ID))
        assertEquals("Auto (Smart)", AiAutoModelRouter.formatModelDisplayLabel("gemini", AUTO_MODEL_ID))
        assertEquals("openai/gpt-4o", AiAutoModelRouter.formatModelDisplayLabel("openrouter", "openai/gpt-4o"))

        // Old untouched app defaults migrate once to auto, user custom choices stay untouched
        assertTrue(AiAutoModelRouter.isLegacyUntouchedDefault("openrouter", "meta-llama/llama-3.3-70b-instruct:free"))
        assertTrue(AiAutoModelRouter.isLegacyUntouchedDefault("cloudflare", "@cf/openai/gpt-oss-20b"))
        assertFalse(AiAutoModelRouter.isLegacyUntouchedDefault("openrouter", "anthropic/claude-sonnet-4"))
        assertFalse(AiAutoModelRouter.isLegacyUntouchedDefault("custom", "my-model"))

        // Manual text-only model on VISION must be swapped automatically to vision candidates
        val swapped = AiAutoModelRouter.resolveCandidates(
            providerId = "openrouter",
            configuredModel = "meta-llama/llama-3.3-70b-instruct:free",
            apiKey = "sk-test",
            taskKind = AiTaskKind.VISION,
            allowLiveDiscovery = false
        )
        assertTrue(swapped.replacedTextOnlyManualModel)
        assertTrue(swapped.candidates.isNotEmpty())
        assertFalse("meta-llama/llama-3.3-70b-instruct:free" in swapped.candidates)
        assertTrue(swapped.candidates.all { it.endsWith(":free") })

        // Cloudflare auto shifts from fast chat to Llama 4 Scout for VISION
        val cfVision = AiAutoModelRouter.resolveCandidates(
            providerId = "cloudflare",
            configuredModel = AUTO_MODEL_ID,
            apiKey = "tok",
            taskKind = AiTaskKind.VISION,
            allowLiveDiscovery = false
        )
        assertEquals("@cf/meta/llama-4-scout-17b-16e-instruct", cfVision.candidates.first())

        // Cerebras returns empty list on VISION so caller cleanly falls back to backup provider or OCR
        val cerebrasVision = AiAutoModelRouter.resolveCandidates(
            providerId = "cerebras",
            configuredModel = AUTO_MODEL_ID,
            apiKey = "tok",
            taskKind = AiTaskKind.VISION,
            allowLiveDiscovery = false
        )
        assertTrue(cerebrasVision.candidates.isEmpty())
    }

    @Test
    fun buildOpenAiRequestPreventsPoisonedHistoryAndCapsInlinedTurns() {
        val files = (1..4).map { idx ->
            File.createTempFile("guru_test_img_$idx", ".jpg").apply {
                writeBytes(byteArrayOf(0xFF.toByte(), 0xD8.toByte(), idx.toByte(), 0xFF.toByte(), 0xD9.toByte()))
            }
        }
        try {
            val history = files.mapIndexed { idx, file ->
                GuruChatMessage(
                    text = "Question turn ${idx + 1}",
                    isUser = true,
                    imagePath = file.absolutePath,
                    imageMimeType = "image/jpeg"
                )
            }

            // 1. Text-only guard: includeImages = false -> ZERO image_url blocks anywhere in payload
            val textOnlyReq = buildOpenAiRequest(
                model = "llama-3.3-70b-versatile",
                systemPrompt = "Helpful tutor",
                recentMessages = history,
                docBudgets = emptyMap(),
                includeImages = false
            )
            val textMsgs = textOnlyReq.getJSONArray("messages")
            for (i in 1 until textMsgs.length()) {
                val content = textMsgs.getJSONObject(i).get("content")
                assertTrue("Text-only model must receive plain string content", content is String)
            }

            // 2. Vision call with highDetailImages = true -> only most recent 2 image turns inlined with detail=high
            val visionReq = buildOpenAiRequest(
                model = "google/gemma-4-31b-it:free",
                systemPrompt = "Helpful tutor",
                recentMessages = history,
                docBudgets = emptyMap(),
                includeImages = true,
                highDetailImages = true
            )
            val vMsgs = visionReq.getJSONArray("messages")
            assertTrue("Older image turn 1 should degrade to string", vMsgs.getJSONObject(1).get("content") is String)
            assertTrue("Older image turn 2 should degrade to string", vMsgs.getJSONObject(2).get("content") is String)

            val recentParts3 = vMsgs.getJSONObject(3).getJSONArray("content")
            val recentParts4 = vMsgs.getJSONObject(4).getJSONArray("content")
            assertEquals("image_url", recentParts3.getJSONObject(1).getString("type"))
            assertEquals("high", recentParts3.getJSONObject(1).getJSONObject("image_url").getString("detail"))
            assertEquals("image_url", recentParts4.getJSONObject(1).getString("type"))
            assertEquals("high", recentParts4.getJSONObject(1).getJSONObject("image_url").getString("detail"))
        } finally {
            files.forEach { it.delete() }
        }
    }

    @Test
    fun errorClassificationExifTransformAndOcrHelpersWork() {
        assertTrue(AiAutoModelRouter.isAuthOrKeyError("HTTP 401: Invalid API key"))
        assertFalse(AiAutoModelRouter.isRetryableModelError("HTTP 401: Invalid API key"))
        assertFalse(AiAutoModelRouter.isRetryableModelError("Generation stopped."))
        assertTrue(AiAutoModelRouter.isRetryableModelError("HTTP 429: Rate limit exceeded"))
        assertTrue(AiAutoModelRouter.isVisionUnsupportedError("HTTP 400: No endpoints found that support image input"))
        assertTrue(AiAutoModelRouter.isRetryableModelError("HTTP 404: The model does not exist"))

        // EXIF transforms
        assertEquals(0f to false, AiTutorStorage.exifOrientationToTransform(ExifInterface.ORIENTATION_NORMAL))
        assertEquals(90f to false, AiTutorStorage.exifOrientationToTransform(ExifInterface.ORIENTATION_ROTATE_90))
        assertEquals(180f to false, AiTutorStorage.exifOrientationToTransform(ExifInterface.ORIENTATION_ROTATE_180))
        assertEquals(270f to false, AiTutorStorage.exifOrientationToTransform(ExifInterface.ORIENTATION_ROTATE_270))
        assertEquals(0f to true, AiTutorStorage.exifOrientationToTransform(ExifInterface.ORIENTATION_FLIP_HORIZONTAL))

        // OCR Latin vs Devanagari script preference
        assertFalse(GuruImageOcr.shouldPreferDevanagariOcr("Q3 (i) Solve 2x + 5 = 11", "Q3 (i) Solve 2x + 5 = 11"))
        assertTrue(GuruImageOcr.shouldPreferDevanagariOcr("3 (i) 2x + 5 = 11", "प्रश्न 3 का (i) हल कीजिए: 2x + 5 = 11"))

        val formatted = GuruImageOcr.formatOcrContextForPrompt(
            OcrExtractionResult(
                combinedText = "1. (iii) Find x if 3x = 12\n3. (i) Factorize x^2 - 9",
                imagesWithText = 1,
                totalImages = 1,
                detectedHindi = false
            )
        )
        assertTrue(formatted.contains("3 ka 1"))
        assertTrue(formatted.contains("Factorize x^2 - 9"))

        val hybrid = GuruImageOcr.formatHybridVisionOcrHint(
            OcrExtractionResult(
                combinedText = "3. (i) Solve 2x + 3 = 9",
                imagesWithText = 1,
                totalImages = 1,
                detectedHindi = false
            )
        )
        assertTrue(hybrid.contains("SECONDARY", ignoreCase = true) || hybrid.contains("ON-DEVICE OCR REFERENCE"))
        assertTrue(hybrid.contains("Solve 2x + 3 = 9"))
    }

    @Test
    fun tallScreenshotDimensionProtectionPreservesReadableWidth() {
        // Small image: never upscaled
        assertEquals(900 to 600, AiTutorStorage.computeTargetImageDimensions(900, 600))

        // Standard 4:3 12MP camera photo -> crisp 3072x2304
        assertEquals(3072 to 2304, AiTutorStorage.computeTargetImageDimensions(4000, 3000))

        // Tall scrolling screenshot (1080x5000, ratio 4.63:1) -> keeps readable ~995px width instead of crushed ~442px!
        val (tallW, tallH) = AiTutorStorage.computeTargetImageDimensions(1080, 5000)
        assertEquals(4608, tallH)
        assertTrue("Expected tall screenshot width >= 950px, got $tallW", tallW >= 950)

        // Moderate 9:20 phone portrait photo (1800x4000, ratio 2.22:1)
        val (portW, portH) = AiTutorStorage.computeTargetImageDimensions(1800, 4000)
        assertTrue("Expected portrait photo width >= 1400px, got $portW", portW >= 1400)
        assertTrue(portH <= 4608)
    }

    @Test
    fun lowResolutionRefusalDetectionDistinguishesRefusalsFromSolvedReplies() {
        assertTrue(
            AiAutoModelRouter.isLowResolutionRefusalReply(
                "Sorry, is photo ka resolution bahut kam hai, main 3 ka 1 saaf nahi padh paa raha hoon. Please clearer photo bhejein."
            )
        )
        assertTrue(
            AiAutoModelRouter.isLowResolutionRefusalReply(
                "The image resolution is too low and blurry to read the math questions. Please upload a higher resolution image."
            )
        )
        assertTrue(
            AiAutoModelRouter.isLowResolutionRefusalReply(
                "तस्वीर बहुत धुंधली है और रेजोल्यूशन कम है, प्रश्न स्पष्ट नहीं दिख रहे हैं।"
            )
        )
        // Actual worked solution that casually mentions one faint character must NOT be discarded!
        assertFalse(
            AiAutoModelRouter.isLowResolutionRefusalReply(
                "Although the photo is slightly low resolution near the corner, here is Q3(i):\n" +
                    "Step 1: 2x + 5 = 11\n" +
                    "Step 2: 2x = 11 - 5 = 6\n" +
                    "Step 3: x = 3\n" +
                    "**Final Answer:** x = 3"
            )
        )
    }

    @Test
    fun reasoningThinkTagsGeminiThoughtPartsAndMediaResolutionWork() {
        // 1. Closed & streaming open <think> tags stripped cleanly
        assertEquals(
            "x = 3",
            stripReasoningThinkTags("<think>Let me solve 2x=6 -> x=3</think>\n\nx = 3").trim()
        )
        assertEquals(
            "",
            stripReasoningThinkTags("<think>still thinking about step 1...", hideUnclosedThink = true).trim()
        )

        // 2. Gemini internal thought parts skipped in both SSE and full response
        val geminiSseWithThought = """{"candidates":[{"content":{"parts":[{"thought":true,"text":"secret reasoning"},{"text":"Visible answer"}]}}]}"""
        assertEquals("Visible answer", parseGeminiSseChunk(geminiSseWithThought))
        assertEquals("Visible answer", parseGeminiAnswer(geminiSseWithThought))

        // 3. OpenAI-compatible reasoning-only exhaustion produces retryable error message
        val reasoningOnlyJson = """{"choices":[{"finish_reason":"length","message":{"content":"","reasoning":"long internal chain..."}}]}"""
        val err = runCatching { parseOpenAiCompatibleAnswer(reasoningOnlyJson) }.exceptionOrNull()
        assertTrue(err != null && AiAutoModelRouter.isRetryableModelError(err.message))

        // 4. Gemini buildGeminiRequest sets MEDIA_RESOLUTION_HIGH only when an image is attached
        val textReq = buildGeminiRequest("Tutor", listOf(GuruChatMessage("Hi", true)), emptyMap())
        assertFalse(textReq.getJSONObject("generationConfig").has("mediaResolution"))

        val tmp = File.createTempFile("gemini_hi_res_", ".jpg").apply {
            writeBytes(byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0x01, 0xFF.toByte(), 0xD9.toByte()))
        }
        try {
            val imgReq = buildGeminiRequest(
                "Tutor",
                listOf(GuruChatMessage("Solve 3 ka 1", true, imagePath = tmp.absolutePath)),
                emptyMap()
            )
            assertEquals(
                "MEDIA_RESOLUTION_HIGH",
                imgReq.getJSONObject("generationConfig").getString("mediaResolution")
            )
        } finally {
            tmp.delete()
        }
    }

    @Test
    fun retiredModelsRemovedAndSmarterAutoWebSearchWorks() {
        val allPresetModels = GURU_PROVIDERS.flatMap { it.suggestedModels }
        assertFalse("Shut-down gemini-2.0-flash must not be in presets", "gemini-2.0-flash" in allPresetModels)
        assertFalse("Withdrawn qwen/qwen3.8-27b:free must not be in presets", "qwen/qwen3.8-27b:free" in allPresetModels)

        // Math & worksheet prompts skip unnecessary slow web search
        assertFalse(GuruIntentRouter.shouldAutoWebSearch("solve 2x + 5 = 11", false, false))
        assertFalse(GuruIntentRouter.shouldAutoWebSearch("3 ka 1 aur 1 ka 3 solve karo", false, false))
        assertFalse(GuruIntentRouter.shouldAutoWebSearch("factorize x^2 - 9", false, false))
        assertTrue(GuruIntentRouter.shouldAutoWebSearch("latest ISRO mission 2026", false, false))
        assertTrue(GuruIntentRouter.shouldAutoWebSearch("purn antarik parvartan ko samjhaao", false, false))

        // Photo follow-up detector
        assertTrue(GuruIntentRouter.looksLikePhotoFollowUp("ab 1 ka 3 wala bhi solve karo"))
        assertTrue(GuruIntentRouter.looksLikePhotoFollowUp("next question batao"))
        assertFalse(GuruIntentRouter.looksLikePhotoFollowUp("latest cricket score today"))
    }
}
