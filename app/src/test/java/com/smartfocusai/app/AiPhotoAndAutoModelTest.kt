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
        assertEquals("google/gemma-4-31b-it:free", visionModels.first())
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
    }
}
