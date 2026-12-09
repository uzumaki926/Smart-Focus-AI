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

        // Cerebras Dec 2026 free tier includes multimodal qwen-3.8-27b for VISION
        val cerebrasVision = AiAutoModelRouter.resolveCandidates(
            providerId = "cerebras",
            configuredModel = AUTO_MODEL_ID,
            apiKey = "tok",
            taskKind = AiTaskKind.VISION,
            allowLiveDiscovery = false
        )
        assertEquals(listOf("qwen-3.8-27b"), cerebrasVision.candidates)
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

    @Test
    fun geminiLiveDiscoveryExcludesPaidRetiredAndNonChatModels() {
        val sample = """
            {
              "models": [
                { "name": "models/gemini-4-hydrogen", "supportedGenerationMethods": ["generateContent"] },
                { "name": "models/gemini-3.8-flash", "supportedGenerationMethods": ["generateContent"] },
                { "name": "models/gemini-3.5-flash-lite", "supportedGenerationMethods": ["generateContent"] },
                { "name": "models/gemini-2.5-flash-lite", "supportedGenerationMethods": ["generateContent"] },
                { "name": "models/gemini-2.5-flash", "supportedGenerationMethods": ["generateContent"] },
                { "name": "models/gemini-2.5-pro", "supportedGenerationMethods": ["generateContent"] },
                { "name": "models/gemini-2.0-flash", "supportedGenerationMethods": ["generateContent"] },
                { "name": "models/gemini-4-carbon", "supportedGenerationMethods": ["generateContent"] },
                { "name": "models/gemini-4-neon", "supportedGenerationMethods": ["generateContent"] },
                { "name": "models/gemini-nano-banana-2.1", "supportedGenerationMethods": ["generateContent"] },
                { "name": "models/gemini-3.1-flash-image", "supportedGenerationMethods": ["generateContent"] },
                { "name": "models/veo-3.0-generate", "supportedGenerationMethods": ["predictLongRunning"] },
                { "name": "models/text-embedding-004", "supportedGenerationMethods": ["embedContent"] }
              ]
            }
        """.trimIndent()

        val freeChat = AiAutoModelRouter.parseAndRankGeminiModels(sample, AiTaskKind.CHAT, includePaid = false)
        assertEquals("gemini-4-hydrogen", freeChat.first())
        assertTrue("gemini-3.8-flash" in freeChat)
        assertTrue("gemini-3.5-flash-lite" in freeChat)
        assertTrue("gemini-2.5-flash-lite" in freeChat)
        assertFalse("Deprecated 2.5-flash must be excluded", "gemini-2.5-flash" in freeChat)
        assertFalse("Deprecated 2.5-pro must be excluded", "gemini-2.5-pro" in freeChat)
        assertFalse("Shut down 2.0-flash must be excluded", "gemini-2.0-flash" in freeChat)
        assertFalse("Paid-only 4-carbon excluded from free Auto pool", "gemini-4-carbon" in freeChat)
        assertFalse("Paid-only 4-neon excluded from free Auto pool", "gemini-4-neon" in freeChat)
        assertFalse("Image model excluded from chat pool", "gemini-nano-banana-2.1" in freeChat)
        assertFalse("Image model excluded from chat pool", "gemini-3.1-flash-image" in freeChat)
        assertFalse("Embedding model excluded", "text-embedding-004" in freeChat)
    }

    @Test
    fun cerebrasMistralOpenAiAndCloudflareLiveParsersWork() {
        val cerebrasJson = """
            { "data": [
              { "id": "llama-3.3-70b" },
              { "id": "qwen-3-32b" },
              { "id": "gpt-oss-120b" },
              { "id": "qwen-3.8-27b" }
            ] }
        """.trimIndent()
        val cbChat = AiAutoModelRouter.parseAndRankOpenAiCompatModels("cerebras", cerebrasJson, AiTaskKind.CHAT)
        assertEquals(listOf("gpt-oss-120b", "qwen-3.8-27b"), cbChat)
        val cbVision = AiAutoModelRouter.parseAndRankOpenAiCompatModels("cerebras", cerebrasJson, AiTaskKind.VISION)
        assertEquals(listOf("qwen-3.8-27b"), cbVision)

        val mistralJson = """
            { "data": [
              { "id": "open-mistral-nemo" },
              { "id": "mistral-small-2506" },
              { "id": "mistral-embed" },
              { "id": "mistral-small-latest" },
              { "id": "mistral-large-latest" },
              { "id": "ministral-8b-latest" }
            ] }
        """.trimIndent()
        val mChat = AiAutoModelRouter.parseAndRankOpenAiCompatModels("mistral", mistralJson, AiTaskKind.CHAT)
        assertEquals("mistral-small-latest", mChat.first())
        assertTrue("mistral-large-latest" in mChat)
        assertTrue("ministral-8b-latest" in mChat)
        assertFalse("open-mistral-nemo" in mChat)
        assertFalse("mistral-embed" in mChat)

        val cfJson = """
            { "result": [
              { "name": "@cf/meta/llama-4-scout-17b-16e-instruct", "properties": [] },
              { "name": "@cf/qwen/qwen3.8-27b", "properties": [] },
              { "name": "@cf/qwen/qwq-32b", "properties": [] },
              { "name": "@cf/meta/old-deprecated", "properties": [{"property_id":"deprecated","value":"true"}] },
              { "name": "@cf/black-forest-labs/flux-1-schnell", "properties": [] }
            ] }
        """.trimIndent()
        val cfVision = AiAutoModelRouter.parseAndRankCloudflareModels(cfJson, AiTaskKind.VISION)
        assertEquals("@cf/meta/llama-4-scout-17b-16e-instruct", cfVision.first())
        assertTrue("@cf/qwen/qwen3.8-27b" in cfVision)
        assertFalse("@cf/qwen/qwq-32b" in cfVision)
        assertFalse("@cf/meta/old-deprecated" in cfVision)
        assertFalse("@cf/black-forest-labs/flux-1-schnell" in cfVision)
    }

    @Test
    fun noRetiredDec2026ModelsRemainInPresetsOrStaticFallbacks() {
        assertTrue(AiAutoModelRouter.isRetiredOrUnavailableModel("gemini", "gemini-2.5-flash"))
        assertTrue(AiAutoModelRouter.isRetiredOrUnavailableModel("gemini", "gemini-2.5-pro"))
        assertFalse(AiAutoModelRouter.isRetiredOrUnavailableModel("gemini", "gemini-4-hydrogen"))
        assertFalse(AiAutoModelRouter.isRetiredOrUnavailableModel("gemini", "gemini-2.5-flash-lite"))
        assertTrue(AiAutoModelRouter.isRetiredOrUnavailableModel("cerebras", "llama-3.3-70b"))
        assertTrue(AiAutoModelRouter.isRetiredOrUnavailableModel("cerebras", "llama3.1-8b"))
        assertTrue(AiAutoModelRouter.isRetiredOrUnavailableModel("groq", "qwen/qwen3-32b"))
        assertTrue(AiAutoModelRouter.isRetiredOrUnavailableModel("mistral", "open-mistral-nemo"))
        assertTrue(AiAutoModelRouter.isRetiredOrUnavailableModel("openai", "gpt-5"))

        for (provider in GURU_PROVIDERS) {
            assertFalse(
                "Default model for ${provider.id} must not be retired: ${provider.defaultModel}",
                AiAutoModelRouter.isRetiredOrUnavailableModel(provider.id, provider.defaultModel)
            )
            for (m in provider.suggestedModels) {
                assertFalse(
                    "Preset model for ${provider.id} must not be retired: $m",
                    AiAutoModelRouter.isRetiredOrUnavailableModel(provider.id, m)
                )
            }
            for (kind in AiTaskKind.entries) {
                for (m in AiAutoModelRouter.staticFallbackModels(provider.id, kind)) {
                    assertFalse(
                        "Static fallback for ${provider.id}/$kind must not be retired: $m",
                        AiAutoModelRouter.isRetiredOrUnavailableModel(provider.id, m)
                    )
                }
            }
        }
    }

    @Test
    fun textFreeDiffusionPromptAndVisionAnchorJsonGuaranteeZeroTypos() {
        val parts = listOf(
            StudyDiagramPart("Guard Cell"),
            StudyDiagramPart("Stomatal Pore"),
            StudyDiagramPart("Chloroplast"),
            StudyDiagramPart("Nucleus")
        )
        val bp = StudyDiagramBlueprint(
            allowed = true,
            kind = StudyVisualKind.LABELED_DIAGRAM,
            subject = "Biology",
            title = "Structure of Stomata",
            needsLabels = true,
            parts = parts,
            visualPrompt = "open stomata cross section"
        )
        val textFree = GuruStudyImagePolicy.composeImageApiPrompt(bp, compactLabels = true, textFreeIllustration = true)
        assertTrue(textFree.contains("NO text"))
        assertTrue(textFree.contains("NO labels"))
        assertTrue(textFree.contains("NO arrows"))

        val rawVision = """
            <thought>Inspecting image carefully...</thought>
            ```json
            {
              "anchors": [
                {"name": "guard cell", "x": 0.35, "y": 0.45},
                {"name": "Stomatal Pore", "x": 50, "y": 50},
                {"name": "Chloroplast", "x": 380, "y": 620},
                {"name": "Chloroplast", "x": 0.41, "y": 0.61},
                {"name": "InventedHallucinatedPart", "x": 0.5, "y": 0.5},
                {"name": "Nucleus", "x": 0.99, "y": 0.99}
              ]
            }
            ```
        """.trimIndent()
        val parsed = GuruStudyImagePolicy.parseVisionAnchorsJson(rawVision, parts)
        assertEquals(3, parsed.size)
        // Canonical exact casing preserved from allowedParts (zero typos!)
        assertEquals("Guard Cell", parsed[0].name)
        assertEquals(0.35f, parsed[0].xNorm, 0.001f)
        assertEquals("Stomatal Pore", parsed[1].name)
        assertEquals(0.50f, parsed[1].xNorm, 0.001f)
        assertEquals("Chloroplast", parsed[2].name)
        assertEquals(0.38f, parsed[2].xNorm, 0.001f)
        assertEquals(0.62f, parsed[2].yNorm, 0.001f)
    }

    @Test
    fun ncertVectorCatalogMatchesAll16TopicsAndDynamicBohrElements() {
        assertEquals(NcertDiagramKey.STOMATA, GuruNcertVectorCatalog.matchTopicKey("Draw labeled diagram of stomata"))
        assertEquals(NcertDiagramKey.PLANT_CELL, GuruNcertVectorCatalog.matchTopicKey("plant cell diagram class 9"))
        assertEquals(NcertDiagramKey.ANIMAL_CELL, GuruNcertVectorCatalog.matchTopicKey("labeled animal cell"))
        assertEquals(NcertDiagramKey.HUMAN_HEART, GuruNcertVectorCatalog.matchTopicKey("human heart internal structure"))
        assertEquals(NcertDiagramKey.NEURON, GuruNcertVectorCatalog.matchTopicKey("structure of neuron nerve cell"))
        assertEquals(NcertDiagramKey.NEPHRON, GuruNcertVectorCatalog.matchTopicKey("nephron diagram class 10"))
        assertEquals(NcertDiagramKey.ATOM_STRUCTURE, GuruNcertVectorCatalog.matchTopicKey("Bohr atomic structure of sodium"))
        assertEquals(NcertDiagramKey.PHOTOSYNTHESIS, GuruNcertVectorCatalog.matchTopicKey("diagram of photosynthesis in leaf"))
        assertEquals(NcertDiagramKey.WATER_CYCLE, GuruNcertVectorCatalog.matchTopicKey("water cycle hydrological diagram"))
        assertEquals(NcertDiagramKey.FLOWER_PARTS, GuruNcertVectorCatalog.matchTopicKey("longitudinal section of a flower"))
        assertEquals(NcertDiagramKey.ELECTRIC_CIRCUIT, GuruNcertVectorCatalog.matchTopicKey("simple electric circuit diagram"))
        assertEquals(NcertDiagramKey.RESPIRATORY_SYSTEM, GuruNcertVectorCatalog.matchTopicKey("human respiratory system lungs"))
        assertEquals(NcertDiagramKey.DIGESTIVE_SYSTEM, GuruNcertVectorCatalog.matchTopicKey("human digestive system"))
        assertEquals(NcertDiagramKey.DNA_DOUBLE_HELIX, GuruNcertVectorCatalog.matchTopicKey("DNA double helix structure"))
        assertEquals(NcertDiagramKey.EARTH_LAYERS, GuruNcertVectorCatalog.matchTopicKey("internal layers of the earth"))
        assertEquals(NcertDiagramKey.SOLAR_SYSTEM, GuruNcertVectorCatalog.matchTopicKey("diagram of solar system planets"))
        assertEquals(null, GuruNcertVectorCatalog.matchTopicKey("mitochondria cristae ultrastructure"))

        val sodium = GuruNcertVectorCatalog.parseBohrElement("Bohr model of Sodium")
        assertEquals("Na", sodium.symbol)
        assertEquals(11, sodium.atomicNumber)
        assertEquals(listOf(2, 8, 1), sodium.shells)

        val carbon = GuruNcertVectorCatalog.parseBohrElement("atomic structure of carbon")
        assertEquals("C", carbon.symbol)
        assertEquals(listOf(2, 4), carbon.shells)

        val calcium = GuruNcertVectorCatalog.parseBohrElement("Bohr diagram of calcium")
        assertEquals("Ca", calcium.symbol)
        assertEquals(listOf(2, 8, 8, 2), calcium.shells)
    }
}
