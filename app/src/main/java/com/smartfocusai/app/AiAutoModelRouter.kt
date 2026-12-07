package com.smartfocusai.app

import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

internal const val AUTO_MODEL_ID = "auto"

internal enum class AiTaskKind {
    CHAT,
    VISION,
    DOCUMENT,
    DEEP_REASONING
}

internal data class AutoModelResolution(
    val candidates: List<String>,
    val taskKind: AiTaskKind,
    val isAuto: Boolean,
    val replacedTextOnlyManualModel: Boolean = false
)

/**
 * Smart automatic model selector with live free-model discovery for OpenRouter (`:free` models)
 * and Groq (`/openai/v1/models`), plus curated task-aware fallback chains for every built-in provider.
 *
 * Automatically shifts models per message based on task:
 *  - **VISION** (attached photo or recent photo in chat) → best multimodal image model (free on OpenRouter)
 *  - **DOCUMENT** (attached PDF/DOCX/TXT) → best large-context document reading model
 *  - **DEEP_REASONING** (long study guides, PDFs, slides, complex explanations) → strongest free reasoning model
 *  - **CHAT** (regular Q&A / casual chat) → fast, high-quality model
 */
internal object AiAutoModelRouter {

    private const val LIVE_CACHE_TTL_MS = 30L * 60L * 1000L // 30 minutes
    private const val LIVE_FETCH_CONNECT_TIMEOUT_MS = 5_500
    private const val LIVE_FETCH_READ_TIMEOUT_MS = 7_500

    /** Exact untouched default strings from earlier app versions (eligible for one-time migration to "auto"). */
    internal val LEGACY_STATIC_DEFAULT_MODELS: Map<String, Set<String>> = mapOf(
        "gemini" to setOf("gemini-2.5-flash", "gemini-2.0-flash"),
        "groq" to setOf("llama-3.3-70b-versatile"),
        "cerebras" to setOf("llama-3.3-70b"),
        "mistral" to setOf("mistral-small-latest"),
        "cloudflare" to setOf("@cf/openai/gpt-oss-20b"),
        "openrouter" to setOf(
            "meta-llama/llama-3.3-70b-instruct:free",
            "google/gemini-2.0-flash-exp:free",
            "qwen/qwen3.8-27b:free"
        ),
        "openai" to setOf("gpt-4o-mini")
    )

    private val EXCLUDED_NON_CHAT_TOKENS = listOf(
        "guard", "safeguard", "safety", "shield", "moderation",
        "embed", "embedding", "rerank", "whisper", "tts",
        "orpheus", "playai", "transcribe", "speech", "audio-only",
        "flux", "dall-e", "stable-diffusion", "midjourney", "imagen",
        "content-safety"
    )

    private val VISION_NAME_TOKENS = listOf(
        "gemini-2", "gemini-1.5", "gemini-3",
        "gpt-4o", "gpt-4.1", "gpt-4-turbo", "gpt-5", "o4-mini", "o3",
        "claude-3", "claude-4", "claude-sonnet-4", "claude-opus-4",
        "mistral-small-latest", "mistral-small-25", "mistral-small-26",
        "mistral-medium-latest", "mistral-medium-3", "mistral-large-3",
        "ministral", "pixtral",
        "llama-4-scout", "llama-4-maverick",
        "gemma-4", "gemma-3-27b", "gemma-3-12b", "gemma-3-4b",
        "qwen3.8", "qwen3.6", "qwen2.5-vl", "qwen3-vl", "qwen-vl",
        "-vl", "_vl", "vision", "multimodal", "omni",
        "inkling", "particle-1", "dots-3", "internvl", "molmo", "kimi-vl", "glm-4.5v", "glm-4v"
    )

    private val TEXT_ONLY_NAME_TOKENS = listOf(
        "llama-3.3", "llama-3.1", "llama3.1", "llama3.3", "llama-3-8b", "llama-3-70b",
        "gpt-oss-", "qwen3-32b", "qwen-3-32b", "qwen3-14b", "qwen3-8b",
        "open-mistral-nemo", "codestral",
        "deepseek-r1", "deepseek-chat", "deepseek-v3",
        "cohere/north", "liquid/lfm", "nemotron-3-ultra", "nemotron-3-lightning",
        "gemma-2-", "mixtral-8x7b", "mixtral-8x22b", "compound-beta"
    )

    internal val VISION_PROVIDER_FALLBACK_ORDER = listOf(
        "gemini", "openrouter", "mistral", "openai", "cloudflare", "groq"
    )

    private val openRouterCacheLock = Any()
    private var openRouterModelsRawJson: String? = null
    private var openRouterCacheTimestampMs: Long = 0L

    private val groqCacheLock = Any()
    private var groqCachedKeyHash: Int = 0
    private var groqModelsRawJson: String? = null
    private var groqCacheTimestampMs: Long = 0L

    fun supportsAutoMode(providerId: String): Boolean = providerId != "custom"

    fun isAutoModelSelection(providerId: String, configuredModel: String?): Boolean {
        if (!supportsAutoMode(providerId)) return false
        val trimmed = configuredModel.orEmpty().trim()
        return trimmed.isEmpty() || trimmed.equals(AUTO_MODEL_ID, ignoreCase = true)
    }

    fun isLegacyUntouchedDefault(providerId: String, savedModel: String?): Boolean {
        if (!supportsAutoMode(providerId)) return false
        val trimmed = savedModel.orEmpty().trim()
        if (trimmed.isEmpty()) return true
        val legacySet = LEGACY_STATIC_DEFAULT_MODELS[providerId] ?: return false
        return legacySet.any { it.equals(trimmed, ignoreCase = true) }
    }

    fun formatModelDisplayLabel(providerId: String, configuredModel: String?): String {
        if (isAutoModelSelection(providerId, configuredModel)) {
            return when (providerId) {
                "openrouter" -> "Auto (Best Free)"
                else -> "Auto (Smart)"
            }
        }
        return configuredModel.orEmpty().trim().ifBlank { "Custom" }
    }

    fun shortModelName(modelId: String): String {
        val clean = modelId.trim()
        if (clean.equals(AUTO_MODEL_ID, ignoreCase = true)) return "Auto"
        return clean.substringAfterLast('/').removeSuffix(":free")
    }

    fun autoModeDescription(providerId: String): String = when (providerId) {
        "openrouter" -> "Live :free models se Photo/OCR (Nemotron 3.5 Super VL / Gemma 4), Long Docs aur Chat ke liye best free model apne aap pick & retry hoga."
        "gemini" -> "Chat, HD Photo/Vision (high media resolution) aur large PDFs ke liye gemini-2.5-flash + automatic backup (2.5-pro / 2.5-flash-lite)."
        "cloudflare" -> "Chat ke liye fast model, aur Photo/Docs ke liye Llama 4 Scout Vision apne aap select hoga."
        "groq" -> "Live active Groq models check karke Chat, Docs & Vision ke liye best available model pick hoga."
        "mistral" -> "Chat, Photo/Vision aur long Docs ke liye mistral-small-latest + medium backup."
        "openai" -> "Chat, Photo/Vision aur Docs ke liye gpt-4o-mini + automatic fallback (4.1-mini / 4o)."
        "cerebras" -> "Ultra-fast Llama 3.3 for Chat/Docs. Photo aane par connected Vision provider ya offline OCR fallback chalega."
        else -> "Automatically selects the best available model for each message."
    }

    /** True for models that emit internal reasoning tokens before the visible answer (need larger max_tokens). */
    fun isReasoningModel(modelId: String): Boolean {
        val lower = modelId.trim().lowercase()
        return listOf(
            "gemma-4", "nemotron-3.5", "nemotron-3-ultra", "nemotron-3-nano",
            "qwen3", "qwen-3", "deepseek-r1", "inkling", "gemini-2.5", "gemini-3",
            "o3", "o4-mini", "reasoning", "magistral"
        ).any { lower.contains(it) }
    }

    private val lowResRefusalPatterns = listOf(
        "resolution is too low", "resolution is low", "resolution is very low",
        "low resolution", "low-resolution", "insufficient resolution",
        "too blurry", "very blurry", "extremely blurry", "image is blurry", "photo is blurry",
        "too small to read", "too pixelated", "heavily pixelated",
        "cannot read the text", "can't read the text", "unable to read the text",
        "cannot clearly read", "unable to clearly read", "impossible to read",
        "cannot make out the", "can't make out the", "not legible", "illegible",
        "higher resolution", "higher-resolution", "clearer photo", "clearer image", "sharper image",
        "resolution kam", "resolution bahut kam", "resolution bohot kam", "resolution kaafi kam",
        "kam resolution", "bahut dhundhl", "bohot dhundhl", "dhundhli hai", "dhundla hai",
        "blur hai", "blurry hai", "saaf nahi dikh", "saaf nahin dikh", "clear nahi dikh",
        "clear nahin dikh", "padh nahi pa", "padh nahin pa", "read nahi ho pa",
        "स्पष्ट नहीं", "धुंधली", "धुंधला", "रेजोल्यूशन कम", "रिज़ॉल्यूशन कम", "पढ़ा नहीं जा"
    )

    /**
     * Detects when a vision model refuses to solve a photo by claiming low resolution / blur
     * WITHOUT actually providing a worked solution — so Auto Router can seamlessly retry the next
     * vision model (e.g. switching from Gemma 4's small token budget to Nemotron 3.5 Super VL).
     */
    fun isLowResolutionRefusalReply(replyText: String?): Boolean {
        val clean = replyText.orEmpty().trim()
        if (clean.isEmpty() || clean.length > 950) return false
        val lower = clean.lowercase()
        val mentionsLowRes = lowResRefusalPatterns.any { lower.contains(it) }
        if (!mentionsLowRes) return false

        // If the reply actually delivered a full worked solution despite mentioning one tiny blurry part, keep it!
        val hasFinalAnswer = lower.contains("final answer") || lower.contains("**answer") ||
            lower.contains("अंतिम उत्तर") || lower.contains("hence proved")
        val stepMatches = Regex("""(?i)\bstep\s*[2-9]\b""").containsMatchIn(clean)
        val eqLines = clean.lines().count { line ->
            val t = line.trim()
            t.contains('=') && t.any { it.isDigit() } && !t.startsWith("http")
        }
        return !(hasFinalAnswer || (stepMatches && eqLines >= 2) || eqLines >= 4)
    }

    fun isProviderVisionCapable(providerId: String): Boolean = providerId != "cerebras"

    fun isKnownVisionModel(modelId: String): Boolean {
        val lower = modelId.trim().lowercase()
        if (lower.isEmpty()) return false
        if (lower == "openrouter/free") return false // router can pick text-only unless verified
        if (EXCLUDED_NON_CHAT_TOKENS.any { lower.contains(it) }) return false
        return VISION_NAME_TOKENS.any { lower.contains(it) }
    }

    fun isKnownTextOnlyModel(providerId: String, modelId: String): Boolean {
        val lower = modelId.trim().lowercase()
        if (lower.isEmpty()) return false
        if (isKnownVisionModel(lower)) return false
        if (providerId == "cerebras") return true
        return TEXT_ONLY_NAME_TOKENS.any { lower.contains(it) }
    }

    fun detectTaskKind(
        messages: List<GuruChatMessage>,
        userQuestion: String,
        hasVisionInput: Boolean
    ): AiTaskKind {
        if (hasVisionInput) return AiTaskKind.VISION
        val recent = messages.takeLast(8)
        val hasDocument = recent.any { it.isUser && !it.documentText.isNullOrBlank() }
        if (hasDocument) return AiTaskKind.DOCUMENT
        val isDeep = GuruIntentRouter.wantsLongDetailedAnswer(userQuestion) ||
            GuruIntentRouter.isPdfExportRequest(userQuestion) ||
            GuruIntentRouter.isSlidesExportRequest(userQuestion)
        if (isDeep) return AiTaskKind.DEEP_REASONING
        return AiTaskKind.CHAT
    }

    fun isVisionUnsupportedError(errorMessage: String?): Boolean {
        val lower = errorMessage.orEmpty().lowercase()
        if (lower.isEmpty()) return false
        return listOf(
            "image_url",
            "image input",
            "support image",
            "supports image",
            "images are not supported",
            "multimodal",
            "not a vision model",
            "vision is not supported",
            "cannot read image",
            "no endpoints found that support image",
            "content must be a string",
            "expected a string",
            "invalid content type",
            "unsupported content type",
            "does not support image",
            "media input"
        ).any { lower.contains(it) }
    }

    fun isAuthOrKeyError(errorMessage: String?): Boolean {
        val lower = errorMessage.orEmpty().lowercase()
        return lower.contains("http 401") ||
            lower.contains("http 403") ||
            lower.contains("invalid api key") ||
            lower.contains("api key not valid") ||
            lower.contains("incorrect api key") ||
            lower.contains("unauthorized") ||
            lower.contains("user not found")
    }

    fun isRetryableModelError(errorMessage: String?): Boolean {
        val lower = errorMessage.orEmpty().lowercase()
        if (lower.isEmpty()) return false
        if (lower.contains("generation stopped")) return false
        if (isAuthOrKeyError(lower)) return false
        if (isVisionUnsupportedError(lower)) return true
        return listOf(
            "http 400", "http 402", "http 404", "http 408", "http 422", "http 429",
            "http 500", "http 502", "http 503", "http 504",
            "rate limit", "rate-limit", "quota", "too many requests",
            "does not exist", "not found", "deprecated", "decommissioned", "retired",
            "no endpoints found", "provider returned error", "overloaded",
            "temporarily unavailable", "capacity", "model is currently",
            "internal reasoning", "returned an empty response", "returned blank text"
        ).any { lower.contains(it) }
    }

    /**
     * Resolves an ordered candidate list of model IDs for a request.
     * May perform a short cached HTTP GET on OpenRouter/Groq when `allowLiveDiscovery = true` (off main thread).
     */
    fun resolveCandidates(
        providerId: String,
        configuredModel: String?,
        apiKey: String,
        taskKind: AiTaskKind,
        allowLiveDiscovery: Boolean = true,
        maxCandidates: Int = 5
    ): AutoModelResolution {
        val trimmed = configuredModel.orEmpty().trim()
        val auto = isAutoModelSelection(providerId, trimmed)

        if (providerId == "custom") {
            return AutoModelResolution(
                candidates = listOfNotNull(trimmed.takeIf { it.isNotEmpty() }),
                taskKind = taskKind,
                isAuto = false
            )
        }

        val autoPool = buildAutoCandidatePool(
            providerId = providerId,
            apiKey = apiKey,
            taskKind = taskKind,
            allowLiveDiscovery = allowLiveDiscovery
        )

        if (auto) {
            return AutoModelResolution(
                candidates = autoPool.distinct().take(maxCandidates),
                taskKind = taskKind,
                isAuto = true
            )
        }

        // Manual model chosen by user:
        if (taskKind == AiTaskKind.VISION && isKnownTextOnlyModel(providerId, trimmed)) {
            // Do not blindly send image_url to a guaranteed text-only model!
            return AutoModelResolution(
                candidates = autoPool.distinct().take(maxCandidates),
                taskKind = taskKind,
                isAuto = false,
                replacedTextOnlyManualModel = true
            )
        }

        // Try user's manual model first; append auto pool as safety-net fallback on vision/404/429 errors
        val combined = buildList {
            add(trimmed)
            if (taskKind == AiTaskKind.VISION) {
                autoPool.forEach { if (!it.equals(trimmed, ignoreCase = true)) add(it) }
            }
        }
        return AutoModelResolution(
            candidates = combined.take(maxCandidates),
            taskKind = taskKind,
            isAuto = false
        )
    }

    private fun buildAutoCandidatePool(
        providerId: String,
        apiKey: String,
        taskKind: AiTaskKind,
        allowLiveDiscovery: Boolean
    ): List<String> = when (providerId) {
        "openrouter" -> {
            val live = if (allowLiveDiscovery) {
                val raw = getOrFetchOpenRouterModelsJson()
                if (!raw.isNullOrBlank()) parseAndRankOpenRouterFreeModels(raw, taskKind) else emptyList()
            } else emptyList()
            (live + staticFallbackModels("openrouter", taskKind)).distinct()
        }
        "groq" -> {
            val live = if (allowLiveDiscovery && apiKey.isNotBlank()) {
                val raw = getOrFetchGroqModelsJson(apiKey)
                if (!raw.isNullOrBlank()) parseAndRankGroqModels(raw, taskKind) else null
            } else null
            when {
                live == null -> staticFallbackModels("groq", taskKind)
                taskKind == AiTaskKind.VISION -> live // exact live vision models only (zero wasted 404s!)
                live.isNotEmpty() -> (live + staticFallbackModels("groq", taskKind)).distinct()
                else -> staticFallbackModels("groq", taskKind)
            }
        }
        else -> staticFallbackModels(providerId, taskKind)
    }

    internal fun staticFallbackModels(providerId: String, taskKind: AiTaskKind): List<String> = when (providerId) {
        "gemini" -> when (taskKind) {
            AiTaskKind.DEEP_REASONING -> listOf("gemini-2.5-flash", "gemini-2.5-pro", "gemini-2.5-flash-lite")
            else -> listOf("gemini-2.5-flash", "gemini-2.5-flash-lite", "gemini-2.5-pro")
        }
        "openrouter" -> when (taskKind) {
            AiTaskKind.VISION -> listOf(
                "nvidia/nemotron-3.5-super-vl:free",
                "google/gemma-4-31b-it:free",
                "google/gemma-4-26b-a4b-it:free",
                "dots-studio/dots-3-note-preview:free",
                "particle-ai/particle-1:free",
                "thinkingmachines/inkling:free"
            )
            AiTaskKind.DOCUMENT -> listOf(
                "nvidia/nemotron-3.5-super-vl:free",
                "google/gemma-4-31b-it:free",
                "google/gemma-4-26b-a4b-it:free",
                "dots-studio/dots-3-note-preview:free",
                "openrouter/free"
            )
            AiTaskKind.DEEP_REASONING -> listOf(
                "google/gemma-4-31b-it:free",
                "nvidia/nemotron-3.5-super-vl:free",
                "nvidia/nemotron-3-ultra-550b-a55b:free",
                "google/gemma-4-26b-a4b-it:free",
                "openrouter/free"
            )
            AiTaskKind.CHAT -> listOf(
                "google/gemma-4-31b-it:free",
                "nvidia/nemotron-3.5-super-vl:free",
                "google/gemma-4-26b-a4b-it:free",
                "openrouter/free"
            )
        }
        "cloudflare" -> when (taskKind) {
            AiTaskKind.VISION -> listOf(
                "@cf/meta/llama-4-scout-17b-16e-instruct",
                "@cf/meta/llama-3.2-11b-vision-instruct"
            )
            AiTaskKind.DOCUMENT -> listOf(
                "@cf/meta/llama-4-scout-17b-16e-instruct",
                "@cf/meta/llama-3.3-70b-instruct-fp8-fast",
                "@cf/openai/gpt-oss-20b"
            )
            AiTaskKind.DEEP_REASONING -> listOf(
                "@cf/openai/gpt-oss-120b",
                "@cf/meta/llama-3.3-70b-instruct-fp8-fast",
                "@cf/openai/gpt-oss-20b"
            )
            AiTaskKind.CHAT -> listOf(
                "@cf/openai/gpt-oss-20b",
                "@cf/meta/llama-3.3-70b-instruct-fp8-fast",
                "@cf/meta/llama-4-scout-17b-16e-instruct"
            )
        }
        "groq" -> when (taskKind) {
            AiTaskKind.VISION -> listOf("qwen/qwen3.8-27b")
            AiTaskKind.DEEP_REASONING -> listOf(
                "openai/gpt-oss-120b",
                "llama-3.3-70b-versatile",
                "qwen/qwen3-32b",
                "llama-3.1-8b-instant"
            )
            else -> listOf(
                "llama-3.3-70b-versatile",
                "qwen/qwen3-32b",
                "openai/gpt-oss-20b",
                "llama-3.1-8b-instant"
            )
        }
        "mistral" -> when (taskKind) {
            AiTaskKind.VISION -> listOf("mistral-small-latest", "mistral-medium-latest")
            AiTaskKind.DEEP_REASONING -> listOf("mistral-medium-latest", "mistral-small-latest")
            else -> listOf("mistral-small-latest", "mistral-medium-latest", "open-mistral-nemo")
        }
        "openai" -> when (taskKind) {
            AiTaskKind.DEEP_REASONING -> listOf("gpt-4.1-mini", "gpt-4o-mini", "gpt-4o")
            else -> listOf("gpt-4o-mini", "gpt-4.1-mini", "gpt-4o")
        }
        "cerebras" -> when (taskKind) {
            AiTaskKind.VISION -> emptyList()
            else -> listOf("llama-3.3-70b", "qwen-3-32b", "llama3.1-8b")
        }
        else -> emptyList()
    }

    /**
     * Parses OpenRouter's public `/api/v1/models` JSON and ranks ONLY strictly FREE models
     * matching [taskKind] (for VISION, strictly models whose `input_modalities` includes `"image"`).
     */
    internal fun parseAndRankOpenRouterFreeModels(rawJson: String, taskKind: AiTaskKind): List<String> {
        val data = runCatching { JSONObject(rawJson).optJSONArray("data") }.getOrNull() ?: return emptyList()
        data class ScoredModel(val id: String, val score: Int)

        val scored = mutableListOf<ScoredModel>()
        for (i in 0 until data.length()) {
            val item = data.optJSONObject(i) ?: continue
            val id = item.optString("id", "").trim()
            if (id.isEmpty()) continue
            val lower = id.lowercase()

            if (lower == "openrouter/free" || lower == "openrouter/auto") continue
            if (EXCLUDED_NON_CHAT_TOKENS.any { lower.contains(it) }) continue

            val pricing = item.optJSONObject("pricing")
            val promptZero = isZeroPrice(pricing?.optString("prompt", ""))
            val completionZero = isZeroPrice(pricing?.optString("completion", ""))
            val isFree = lower.endsWith(":free") || (pricing != null && promptZero && completionZero)
            if (!isFree) continue

            val arch = item.optJSONObject("architecture")
            val inputModalities = mutableSetOf<String>()
            val inArr = arch?.optJSONArray("input_modalities")
            if (inArr != null) {
                for (m in 0 until inArr.length()) {
                    val mod = inArr.optString(m, "").trim().lowercase()
                    if (mod.isNotEmpty()) inputModalities.add(mod)
                }
            }
            val outputModalities = mutableSetOf<String>()
            val outArr = arch?.optJSONArray("output_modalities")
            if (outArr != null) {
                for (m in 0 until outArr.length()) {
                    val mod = outArr.optString(m, "").trim().lowercase()
                    if (mod.isNotEmpty()) outputModalities.add(mod)
                }
            }
            if (outputModalities.isNotEmpty() && "text" !in outputModalities) continue

            val modalityStr = arch?.optString("modality", "").orEmpty().lowercase()
            val supportsImage = "image" in inputModalities ||
                modalityStr.substringBefore("->").contains("image") ||
                (inputModalities.isEmpty() && isKnownVisionModel(id))

            if (taskKind == AiTaskKind.VISION && !supportsImage) continue

            val contextLen = item.optInt("context_length", 0)
            var score = 0

            // Base quality bias for proven high-accuracy study/math/multimodal families
            score += when {
                lower.contains("gemini-3") -> 148
                lower.contains("gemini-2.5-pro") -> 145
                lower.contains("gemini-2.5-flash") -> 140
                lower.contains("gemma-4-31b") -> 132
                lower.contains("qwen3.8") || lower.contains("qwen-3.8") -> 130
                lower.contains("qwen3.6") || lower.contains("qwen-3.6") -> 122
                lower.contains("qwen2.5-vl-72b") || lower.contains("qwen3-vl") -> 126
                lower.contains("nemotron-3.5-super-vl") -> 128
                lower.contains("gemma-4-26b") -> 120
                lower.contains("thinkingmachines/inkling:") -> 122
                lower.contains("gemma-3-27b") -> 114
                lower.contains("llama-4-maverick") -> 118
                lower.contains("llama-4-scout") -> 112
                lower.contains("deepseek-r1") || lower.contains("deepseek-v3") -> 118
                lower.contains("nemotron-3-ultra") -> 116
                lower.contains("mistral-small") -> 112
                lower.contains("llama-3.3-70b") -> 110
                lower.contains("nemotron-3-nano-omni") -> 104
                lower.contains("dots-3") || lower.contains("particle-1") -> 106
                lower.contains("gemma-3-12b") -> 96
                lower.contains("1b") || lower.contains("1.7b") || lower.contains("3b") -> 40
                else -> 78
            }

            if (lower.endsWith(":free")) score += 6

            when (taskKind) {
                AiTaskKind.VISION -> {
                    if (supportsImage) score += 40
                    // Prioritize dedicated high-resolution document/OCR multimodal VL models over
                    // Gemma 4's default low (280 soft-token) visual budget on free endpoints
                    if (lower.contains("nemotron-3.5-super-vl") || lower.contains("qwen3-vl") || lower.contains("qwen2.5-vl")) {
                        score += 28
                    } else if (lower.contains("qwen3.8") || lower.contains("gemini") || lower.contains("dots-3")) {
                        score += 18
                    } else if (lower.contains("gemma-4")) {
                        score += 12
                    }
                    if (contextLen >= 128_000) score += 10
                }
                AiTaskKind.DOCUMENT -> {
                    score += when {
                        contextLen >= 900_000 -> 55
                        contextLen >= 250_000 -> 40
                        contextLen >= 120_000 -> 28
                        contextLen >= 60_000 -> 14
                        contextLen in 1..16_000 -> -25
                        else -> 0
                    }
                }
                AiTaskKind.DEEP_REASONING -> {
                    if (lower.contains("31b") || lower.contains("70b") || lower.contains("ultra") ||
                        lower.contains("super") || lower.contains("r1") || lower.contains("pro") ||
                        lower.contains("reasoning") || lower.contains("inkling:")
                    ) {
                        score += 20
                    }
                    if (contextLen >= 128_000) score += 10
                }
                AiTaskKind.CHAT -> {
                    if (supportsImage) score += 6 // prefer versatile models for seamless mixed chats
                    if (contextLen >= 64_000) score += 8
                }
            }

            scored.add(ScoredModel(id, score))
        }

        return scored
            .sortedByDescending { it.score }
            .map { it.id }
            .distinct()
            .take(6)
    }

    /** Parses Groq's `/openai/v1/models` JSON response into ranked active chat/doc/vision candidates. */
    internal fun parseAndRankGroqModels(rawJson: String, taskKind: AiTaskKind): List<String> {
        val data = runCatching { JSONObject(rawJson).optJSONArray("data") }.getOrNull() ?: return emptyList()
        data class ScoredModel(val id: String, val score: Int)

        val scored = mutableListOf<ScoredModel>()
        for (i in 0 until data.length()) {
            val item = data.optJSONObject(i) ?: continue
            val id = item.optString("id", "").trim()
            if (id.isEmpty()) continue
            if (item.has("active") && !item.optBoolean("active", true)) continue
            val lower = id.lowercase()
            if (EXCLUDED_NON_CHAT_TOKENS.any { lower.contains(it) }) continue

            val vision = isKnownVisionModel(id)
            if (taskKind == AiTaskKind.VISION && !vision) continue

            val ctx = item.optInt("context_window", 0)
            var score = when {
                lower.contains("qwen3.8") -> if (taskKind == AiTaskKind.VISION) 150 else 125
                lower.contains("qwen3.6") -> if (taskKind == AiTaskKind.VISION) 142 else 120
                lower.contains("llama-4-maverick") -> 135
                lower.contains("llama-4-scout") -> 130
                lower.contains("gpt-oss-120b") -> if (taskKind == AiTaskKind.DEEP_REASONING) 140 else 128
                lower.contains("llama-3.3-70b-versatile") -> 132
                lower.contains("qwen3-32b") || lower.contains("qwen-3-32b") -> 122
                lower.contains("gpt-oss-20b") -> 115
                lower.contains("llama-3.1-8b-instant") -> 102
                vision -> 118
                else -> 75
            }
            if (taskKind == AiTaskKind.DOCUMENT && ctx >= 100_000) score += 22
            scored.add(ScoredModel(id, score))
        }

        return scored
            .sortedByDescending { it.score }
            .map { it.id }
            .distinct()
            .take(5)
    }

    private fun isZeroPrice(raw: String?): Boolean {
        val clean = raw.orEmpty().trim()
        if (clean.isEmpty()) return false
        val num = clean.toDoubleOrNull() ?: return false
        return num == 0.0
    }

    private fun getOrFetchOpenRouterModelsJson(): String? {
        val now = System.currentTimeMillis()
        synchronized(openRouterCacheLock) {
            val cached = openRouterModelsRawJson
            if (!cached.isNullOrBlank() && (now - openRouterCacheTimestampMs) < LIVE_CACHE_TTL_MS) {
                return cached
            }
        }
        val fetched = httpGetJson(
            url = "https://openrouter.ai/api/v1/models",
            bearerToken = null
        )
        if (!fetched.isNullOrBlank()) {
            synchronized(openRouterCacheLock) {
                openRouterModelsRawJson = fetched
                openRouterCacheTimestampMs = System.currentTimeMillis()
            }
            return fetched
        }
        return synchronized(openRouterCacheLock) { openRouterModelsRawJson }
    }

    private fun getOrFetchGroqModelsJson(apiKey: String): String? {
        val cleanKey = normalizeSecretKey(apiKey)
        if (cleanKey.isBlank()) return null
        val keyHash = cleanKey.hashCode()
        val now = System.currentTimeMillis()
        synchronized(groqCacheLock) {
            val cached = groqModelsRawJson
            if (!cached.isNullOrBlank() &&
                groqCachedKeyHash == keyHash &&
                (now - groqCacheTimestampMs) < LIVE_CACHE_TTL_MS
            ) {
                return cached
            }
        }
        val fetched = httpGetJson(
            url = "https://api.groq.com/openai/v1/models",
            bearerToken = cleanKey
        )
        if (!fetched.isNullOrBlank()) {
            synchronized(groqCacheLock) {
                groqCachedKeyHash = keyHash
                groqModelsRawJson = fetched
                groqCacheTimestampMs = System.currentTimeMillis()
            }
            return fetched
        }
        return synchronized(groqCacheLock) {
            if (groqCachedKeyHash == keyHash) groqModelsRawJson else null
        }
    }

    private fun httpGetJson(url: String, bearerToken: String?): String? {
        var conn: HttpURLConnection? = null
        return try {
            conn = (URL(url).openConnection() as? HttpURLConnection) ?: return null
            conn.requestMethod = "GET"
            conn.connectTimeout = LIVE_FETCH_CONNECT_TIMEOUT_MS
            conn.readTimeout = LIVE_FETCH_READ_TIMEOUT_MS
            conn.setRequestProperty("Accept", "application/json")
            if (!bearerToken.isNullOrBlank()) {
                conn.setRequestProperty("Authorization", "Bearer $bearerToken")
            }
            if (conn.responseCode in 200..299) {
                conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
            } else {
                null
            }
        } catch (_: Exception) {
            null
        } finally {
            conn?.disconnect()
        }
    }
}
