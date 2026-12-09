package com.smartfocusai.app

import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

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
    private const val LIVE_FETCH_CONNECT_TIMEOUT_MS = 3_200
    private const val LIVE_FETCH_READ_TIMEOUT_MS = 4_200

    /** Exact untouched default strings from earlier app versions (eligible for one-time migration to "auto"). */
    internal val LEGACY_STATIC_DEFAULT_MODELS: Map<String, Set<String>> = mapOf(
        "gemini" to setOf("gemini-2.5-flash", "gemini-2.5-pro", "gemini-2.0-flash", "gemini-1.5-flash"),
        "groq" to setOf("llama-3.3-70b-versatile", "qwen/qwen3-32b"),
        "cerebras" to setOf("llama-3.3-70b", "qwen-3-32b", "llama3.1-8b"),
        "mistral" to setOf("mistral-small-latest", "open-mistral-nemo"),
        "cloudflare" to setOf("@cf/openai/gpt-oss-20b"),
        "openrouter" to setOf(
            "meta-llama/llama-3.3-70b-instruct:free",
            "google/gemini-2.0-flash-exp:free",
            "qwen/qwen3.8-27b:free",
            "recursive/flint-v1.0:free"
        ),
        "openai" to setOf("gpt-4o-mini", "gpt-4o")
    )

    /** Models verified shut down / 404 / deprecated as of Dec 2026 (auto-migrated to `"auto"` and excluded from Auto pools). */
    private val RETIRED_MODELS_BY_PROVIDER: Map<String, Set<String>> = mapOf(
        "gemini" to setOf(
            "gemini-2.5-flash", "gemini-2.5-pro",
            "gemini-2.0-flash", "gemini-2.0-flash-001", "gemini-2.0-flash-lite",
            "gemini-2.0-flash-exp", "gemini-2.0-pro-exp",
            "gemini-1.5-flash", "gemini-1.5-pro", "gemini-1.5-flash-8b", "gemini-1.0-pro",
            "gemini-3-pro-preview", "gemini-3.1-flash-lite-preview", "gemini-pro"
        ),
        "cerebras" to setOf(
            "llama-3.3-70b", "qwen-3-32b", "llama3.1-8b",
            "llama-4-scout-17b-16e-instruct", "llama-4-maverick-17b-128e-instruct",
            "gemma-4-31b", "zai-glm-4.7"
        ),
        "groq" to setOf(
            "qwen/qwen3-32b", "llama3-70b-8192", "llama3-8b-8192",
            "mixtral-8x7b-32768", "gemma2-9b-it", "deepseek-r1-distill-llama-70b",
            "llama-3.2-11b-vision-preview", "llama-3.2-90b-vision-preview"
        ),
        "mistral" to setOf(
            "open-mistral-nemo", "mistral-small-2506",
            "magistral-small-1.2", "magistral-medium-1.2",
            "open-mistral-7b", "open-mixtral-8x7b", "open-mixtral-8x22b"
        ),
        "openrouter" to setOf(
            "qwen/qwen3.8-27b:free",
            "google/gemini-2.0-flash-exp:free",
            "meta-llama/llama-3.3-70b-instruct:free",
            "recursive/flint-v1.0:free",
            "stepfun/s2.1-pro-free"
        ),
        "cloudflare" to setOf(
            "@cf/qwen/qwen3-30b-a3b-fp8",
            "@cf/qwen/qwq-32b",
            "@cf/deepseek-ai/deepseek-v4-pro-0813"
        ),
        "openai" to setOf(
            "gpt-5", "gpt-5-mini", "gpt-5-nano",
            "o3", "o3-mini", "o1", "o1-mini", "gpt-3.5-turbo"
        )
    )

    /** Paid-only Gemini models excluded from the Free Tier Auto pool so free API keys don't hit quota 429s. */
    private val GEMINI_PAID_ONLY_PREFIXES = listOf(
        "gemini-4-carbon", "gemini-4-neon", "gemini-4-argon"
    )

    fun isRetiredOrUnavailableModel(providerId: String, modelId: String?): Boolean {
        val clean = modelId.orEmpty().trim().lowercase()
        if (clean.isEmpty()) return false
        val exact = RETIRED_MODELS_BY_PROVIDER[providerId.lowercase()] ?: return false
        if (clean in exact) return true
        if (providerId.equals("gemini", ignoreCase = true)) {
            if (clean.startsWith("gemini-1.0") || clean.startsWith("gemini-1.5") || clean.startsWith("gemini-2.0")) return true
            if (clean == "gemini-2.5-flash-preview-05-20" || clean == "gemini-2.5-pro-preview-06-05") return true
        }
        return false
    }

    private val EXCLUDED_NON_CHAT_TOKENS = listOf(
        "guard", "safeguard", "safety", "shield", "moderation",
        "embed", "embedding", "rerank", "whisper", "tts",
        "orpheus", "playai", "transcribe", "speech", "audio-only",
        "flux", "dall-e", "stable-diffusion", "midjourney", "imagen",
        "content-safety", "toolcall", "decider", "computer-use",
        "veo", "lyria", "nano-banana", "-image", "realtime",
        "live-", "-live", "aqa", "bison", "gecko",
        "s2.1-pro", "s3-pro", "sora", "robotics", "deep-research",
        "voxtral", "ocr-", "codestral-embed", "mistral-embed", "moderation",
        "bge-", "melotts", "deepgram", "lucid-origin", "phoenix-1", "sdxl", "resnet", "detr"
    )

    private val VISION_NAME_TOKENS = listOf(
        "gemini-4", "gemini-3", "gemini-2", "gemini-1.5",
        "gpt-6", "gpt-5", "gpt-4o", "gpt-4.1", "gpt-4-turbo", "o4-mini", "o3",
        "claude-3", "claude-4", "claude-sonnet-4", "claude-opus-4",
        "mistral-small-latest", "mistral-small-25", "mistral-small-26",
        "mistral-medium-latest", "mistral-medium-3",
        "mistral-large-latest", "mistral-large-3", "mistral-large-4",
        "ministral", "pixtral",
        "llama-4-scout", "llama-4-maverick",
        "gemma-4", "gemma-3-27b", "gemma-3-12b", "gemma-3-4b",
        "qwen3.8", "qwen-3.8", "qwen3.6", "qwen2.5-vl", "qwen3-vl", "qwen-vl",
        "ling-3.2", "ernie-5.5",
        "-vl", "_vl", "vision", "multimodal", "omni",
        "inkling", "particle-1", "dots-3", "internvl", "molmo", "kimi-vl", "glm-4.5v", "glm-4v"
    )

    private val TEXT_ONLY_NAME_TOKENS = listOf(
        "llama-3.3", "llama-3.1", "llama3.1", "llama3.3", "llama-3-8b", "llama-3-70b",
        "gpt-oss-", "qwen3-32b", "qwen-3-32b", "qwen3-14b", "qwen3-8b",
        "open-mistral-nemo", "codestral",
        "deepseek-r1", "deepseek-chat", "deepseek-v3",
        "cohere/north", "liquid/lfm", "nemotron-3-ultra", "nemotron-3-lightning", "nemotron-3.5-lightning",
        "flint-v1", "glm-4.7-flash",
        "gemma-2-", "mixtral-8x7b", "mixtral-8x22b", "compound-beta"
    )

    internal val VISION_PROVIDER_FALLBACK_ORDER = listOf(
        "gemini", "openrouter", "mistral", "openai", "cloudflare", "groq", "cerebras"
    )

    private val providerLiveCacheLock = Any()
    private data class LiveCacheEntry(val keyHash: Int, val rawJson: String, val timestampMs: Long)
    private val providerLiveCache = mutableMapOf<String, LiveCacheEntry>()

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
        "openrouter" -> "Live :free models se Photo/OCR (Nemotron 3.5 Super VL / Gemma 4), Long Docs aur Chat ke liye best active free model auto-select & retry hoga."
        "gemini" -> "Live free-tier Gemini models (4-hydrogen, 3.8-flash, 3.6-flash, 3.5-flash-lite, 3.1-flash-lite, 2.5-flash-lite) se Chat, HD Photo & PDFs ke liye auto-select & backup."
        "cloudflare" -> "10K free Neurons/day: Photo/Docs ke liye Llama 4 Scout / Qwen 3.8 Vision aur Chat ke liye fast models auto-select honge."
        "groq" -> "Live active Groq models (Llama 3.3 70B, Qwen 3.8 27B Vision, GPT-OSS 120B/20B, Llama 3.1 8B) se best model auto-select hoga."
        "mistral" -> "Active Mistral aliases (Small 4, Large 4, Medium, Ministral 14B/8B/3B) se Chat, Vision & long Docs auto-select honge."
        "openai" -> "Active OpenAI models (GPT-6 Luna, 6.1 Terra, 6.2 Sol, 5.4 Mini, 4.1 Mini, 4o Mini) me auto-select & fallback."
        "cerebras" -> "Ultra-fast GPT-OSS 120B (Chat/Docs) aur Qwen 3.8 27B (Vision + Chat) auto-select & backup."
        else -> "Automatically selects the best available model for each message."
    }

    /** True for models that emit internal reasoning tokens before the visible answer (need larger max_tokens). */
    fun isReasoningModel(modelId: String): Boolean {
        val lower = modelId.trim().lowercase()
        return listOf(
            "gemma-4", "nemotron-3.5", "nemotron-3-ultra", "nemotron-3-nano",
            "qwen3", "qwen-3", "deepseek-r1", "inkling", "flint-v1",
            "gemini-4", "gemini-3", "gemini-2.5",
            "gpt-6", "gpt-oss-", "glm-4.7", "ernie-5.5",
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
        maxCandidates: Int = 5,
        cloudflareAccountId: String = ""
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
            allowLiveDiscovery = allowLiveDiscovery,
            cloudflareAccountId = cloudflareAccountId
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
        allowLiveDiscovery: Boolean,
        cloudflareAccountId: String = ""
    ): List<String> = when (providerId) {
        "gemini" -> {
            val live = if (allowLiveDiscovery && apiKey.isNotBlank()) {
                val raw = getOrFetchGeminiModelsJson(apiKey)
                if (!raw.isNullOrBlank()) parseAndRankGeminiModels(raw, taskKind, includePaid = false) else emptyList()
            } else emptyList()
            (live + staticFallbackModels("gemini", taskKind))
                .filterNot { isRetiredOrUnavailableModel("gemini", it) }
                .distinct()
        }
        "openrouter" -> {
            val live = if (allowLiveDiscovery) {
                val raw = getOrFetchOpenRouterModelsJson()
                if (!raw.isNullOrBlank()) parseAndRankOpenRouterFreeModels(raw, taskKind) else emptyList()
            } else emptyList()
            (live + staticFallbackModels("openrouter", taskKind))
                .filterNot { isRetiredOrUnavailableModel("openrouter", it) }
                .distinct()
        }
        "groq" -> {
            val live = if (allowLiveDiscovery && apiKey.isNotBlank()) {
                val raw = getOrFetchGroqModelsJson(apiKey)
                if (!raw.isNullOrBlank()) parseAndRankGroqModels(raw, taskKind) else null
            } else null
            when {
                live == null -> staticFallbackModels("groq", taskKind)
                taskKind == AiTaskKind.VISION -> live // exact live vision models only (zero wasted 404s!)
                live.isNotEmpty() -> (live + staticFallbackModels("groq", taskKind))
                    .filterNot { isRetiredOrUnavailableModel("groq", it) }
                    .distinct()
                else -> staticFallbackModels("groq", taskKind)
            }
        }
        "cerebras" -> {
            val live = if (allowLiveDiscovery && apiKey.isNotBlank()) {
                val raw = getOrFetchCachedProviderJson("cerebras", "https://api.cerebras.ai/v1/models", apiKey)
                if (!raw.isNullOrBlank()) parseAndRankOpenAiCompatModels("cerebras", raw, taskKind) else emptyList()
            } else emptyList()
            (live + staticFallbackModels("cerebras", taskKind))
                .filterNot { isRetiredOrUnavailableModel("cerebras", it) }
                .distinct()
        }
        "mistral" -> {
            val live = if (allowLiveDiscovery && apiKey.isNotBlank()) {
                val raw = getOrFetchCachedProviderJson("mistral", "https://api.mistral.ai/v1/models", apiKey)
                if (!raw.isNullOrBlank()) parseAndRankOpenAiCompatModels("mistral", raw, taskKind) else emptyList()
            } else emptyList()
            (staticFallbackModels("mistral", taskKind) + live)
                .filterNot { isRetiredOrUnavailableModel("mistral", it) }
                .distinct()
        }
        "openai" -> {
            val live = if (allowLiveDiscovery && apiKey.isNotBlank()) {
                val raw = getOrFetchCachedProviderJson("openai", "https://api.openai.com/v1/models", apiKey)
                if (!raw.isNullOrBlank()) parseAndRankOpenAiCompatModels("openai", raw, taskKind) else emptyList()
            } else emptyList()
            (live + staticFallbackModels("openai", taskKind))
                .filterNot { isRetiredOrUnavailableModel("openai", it) }
                .distinct()
        }
        "cloudflare" -> {
            val cleanAcc = extractCloudflareAccountId(cloudflareAccountId)
            val live = if (allowLiveDiscovery && apiKey.isNotBlank() && cleanAcc != null) {
                val enc = URLEncoder.encode(cleanAcc, "UTF-8")
                val url = "https://api.cloudflare.com/client/v4/accounts/$enc/ai/models/search?task=Text+Generation&per_page=100"
                val raw = getOrFetchCachedProviderJson("cloudflare:$cleanAcc", url, apiKey)
                if (!raw.isNullOrBlank()) parseAndRankCloudflareModels(raw, taskKind) else emptyList()
            } else emptyList()
            (live + staticFallbackModels("cloudflare", taskKind))
                .filterNot { isRetiredOrUnavailableModel("cloudflare", it) }
                .distinct()
        }
        else -> staticFallbackModels(providerId, taskKind)
    }

    internal fun staticFallbackModels(providerId: String, taskKind: AiTaskKind): List<String> = when (providerId) {
        "gemini" -> when (taskKind) {
            AiTaskKind.DEEP_REASONING -> listOf(
                "gemini-4-hydrogen",
                "gemini-3.8-flash",
                "gemini-3.6-flash",
                "gemini-3.5-flash-lite",
                "gemini-3.1-flash-lite",
                "gemini-2.5-flash-lite"
            )
            AiTaskKind.VISION, AiTaskKind.DOCUMENT -> listOf(
                "gemini-4-hydrogen",
                "gemini-3.8-flash",
                "gemini-3.6-flash",
                "gemini-3.5-flash-lite",
                "gemini-3.1-flash-lite",
                "gemini-2.5-flash-lite"
            )
            AiTaskKind.CHAT -> listOf(
                "gemini-4-hydrogen",
                "gemini-3.8-flash",
                "gemini-3.5-flash-lite",
                "gemini-3.6-flash",
                "gemini-3.1-flash-lite",
                "gemini-2.5-flash-lite"
            )
        }
        "openrouter" -> when (taskKind) {
            AiTaskKind.VISION -> listOf(
                "nvidia/nemotron-3.5-super-vl:free",
                "google/gemma-4-31b-it:free",
                "google/gemma-4-26b-a4b-it:free",
                "particle-ai/particle-1:free",
                "inclusionai/ling-3.2-flash:free",
                "dots-studio/dots-3-note-preview:free"
            )
            AiTaskKind.DOCUMENT -> listOf(
                "nvidia/nemotron-3.5-super-vl:free",
                "google/gemma-4-31b-it:free",
                "google/gemma-4-26b-a4b-it:free",
                "particle-ai/particle-1:free",
                "recursive/flint-v1.1:free",
                "dots-studio/dots-3-note-preview:free",
                "openrouter/free"
            )
            AiTaskKind.DEEP_REASONING -> listOf(
                "google/gemma-4-31b-it:free",
                "nvidia/nemotron-3.5-super-vl:free",
                "nvidia/nemotron-3-ultra-550b-a55b:free",
                "recursive/flint-v1.1:free",
                "nvidia/nemotron-3-nano-omni-30b-a3b-reasoning:free",
                "baidu/ernie-5.5-flash-preview:free",
                "google/gemma-4-26b-a4b-it:free",
                "openrouter/free"
            )
            AiTaskKind.CHAT -> listOf(
                "google/gemma-4-31b-it:free",
                "nvidia/nemotron-3.5-super-vl:free",
                "google/gemma-4-26b-a4b-it:free",
                "recursive/flint-v1.1:free",
                "nvidia/nemotron-3.5-lightning:free",
                "baidu/ernie-5.5-flash-preview:free",
                "openrouter/free"
            )
        }
        "cloudflare" -> when (taskKind) {
            AiTaskKind.VISION -> listOf(
                "@cf/meta/llama-4-scout-17b-16e-instruct",
                "@cf/qwen/qwen3.8-27b",
                "@cf/meta/llama-3.2-11b-vision-instruct"
            )
            AiTaskKind.DOCUMENT -> listOf(
                "@cf/meta/llama-4-scout-17b-16e-instruct",
                "@cf/qwen/qwen3.8-27b",
                "@cf/meta/llama-3.3-70b-instruct-fp8-fast",
                "@cf/openai/gpt-oss-120b",
                "@cf/openai/gpt-oss-20b"
            )
            AiTaskKind.DEEP_REASONING -> listOf(
                "@cf/openai/gpt-oss-120b",
                "@cf/qwen/qwen3.8-27b",
                "@cf/meta/llama-3.3-70b-instruct-fp8-fast",
                "@cf/zai-org/glm-4.7-flash",
                "@cf/openai/gpt-oss-20b"
            )
            AiTaskKind.CHAT -> listOf(
                "@cf/zai-org/glm-4.7-flash",
                "@cf/openai/gpt-oss-20b",
                "@cf/meta/llama-3.3-70b-instruct-fp8-fast",
                "@cf/meta/llama-4-scout-17b-16e-instruct",
                "@cf/qwen/qwen3.8-27b"
            )
        }
        "groq" -> when (taskKind) {
            AiTaskKind.VISION -> listOf("qwen/qwen3.8-27b")
            AiTaskKind.DEEP_REASONING -> listOf(
                "openai/gpt-oss-120b",
                "llama-3.3-70b-versatile",
                "qwen/qwen3.8-27b",
                "openai/gpt-oss-20b",
                "llama-3.1-8b-instant"
            )
            else -> listOf(
                "llama-3.3-70b-versatile",
                "qwen/qwen3.8-27b",
                "openai/gpt-oss-120b",
                "openai/gpt-oss-20b",
                "llama-3.1-8b-instant"
            )
        }
        "mistral" -> when (taskKind) {
            AiTaskKind.VISION -> listOf(
                "mistral-small-latest",
                "mistral-large-latest",
                "mistral-medium-latest",
                "ministral-14b-latest",
                "ministral-8b-latest"
            )
            AiTaskKind.DEEP_REASONING -> listOf(
                "mistral-large-latest",
                "mistral-medium-latest",
                "mistral-small-latest",
                "ministral-14b-latest"
            )
            else -> listOf(
                "mistral-small-latest",
                "mistral-large-latest",
                "mistral-medium-latest",
                "ministral-14b-latest",
                "ministral-8b-latest",
                "ministral-3b-latest"
            )
        }
        "openai" -> when (taskKind) {
            AiTaskKind.DEEP_REASONING -> listOf(
                "gpt-6.2-sol",
                "gpt-6.1-terra",
                "gpt-6-luna",
                "gpt-5.4-mini",
                "gpt-4.1-mini",
                "gpt-4o-mini"
            )
            else -> listOf(
                "gpt-6-luna",
                "gpt-6.1-terra",
                "gpt-5.4-mini",
                "gpt-4.1-mini",
                "gpt-4o-mini",
                "gpt-6.2-sol"
            )
        }
        "cerebras" -> when (taskKind) {
            AiTaskKind.VISION -> listOf("qwen-3.8-27b")
            else -> listOf("gpt-oss-120b", "qwen-3.8-27b")
        }
        "nvidia" -> when (taskKind) {
            AiTaskKind.VISION -> listOf(
                "meta/llama-3.3-70b-instruct",
                "meta/llama-3.1-8b-instruct"
            )
            else -> listOf(
                "nvidia/llama-3.1-nemotron-70b-instruct",
                "meta/llama-3.3-70b-instruct",
                "meta/llama-3.1-8b-instruct",
                "mistralai/mistral-7b-instruct-v0.3"
            )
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
            if (isRetiredOrUnavailableModel("groq", id)) continue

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

    /**
     * Parses Google Gemini `GET /v1beta/models` JSON and ranks active `generateContent` chat/vision models.
     * Excludes deprecated/retired versions, image/audio/video/embedding models, and (when `includePaid = false`)
     * paid-only Gemini 4 tiers (`carbon`/`neon`/`argon`) so Free Tier API keys never hit quota errors in Auto mode.
     */
    internal fun parseAndRankGeminiModels(
        rawJson: String,
        taskKind: AiTaskKind,
        includePaid: Boolean = false
    ): List<String> {
        val arr = runCatching { JSONObject(rawJson).optJSONArray("models") }.getOrNull() ?: return emptyList()
        data class Scored(val id: String, val score: Int)
        val scored = mutableListOf<Scored>()
        for (i in 0 until arr.length()) {
            val obj = arr.optJSONObject(i) ?: continue
            val rawName = obj.optString("name", "").trim()
            val id = rawName.removePrefix("models/").trim()
            if (id.isEmpty()) continue
            val lower = id.lowercase()
            if (!lower.startsWith("gemini-") && !lower.startsWith("gemma-")) continue
            if (EXCLUDED_NON_CHAT_TOKENS.any { lower.contains(it) }) continue
            if (isRetiredOrUnavailableModel("gemini", id)) continue
            if (lower.contains("-exp") || lower.endsWith("-latest")) continue
            if (!includePaid && GEMINI_PAID_ONLY_PREFIXES.any { lower.startsWith(it) }) continue

            val methods = obj.optJSONArray("supportedGenerationMethods")
            if (methods != null) {
                var canGenerate = false
                for (m in 0 until methods.length()) {
                    if (methods.optString(m) == "generateContent") {
                        canGenerate = true
                        break
                    }
                }
                if (!canGenerate) continue
            }

            var score = when {
                lower == "gemini-4-hydrogen" -> 200
                lower.startsWith("gemini-4-hydrogen") -> 185
                lower == "gemini-3.8-flash" -> 180
                lower == "gemini-3.6-flash" -> 170
                lower == "gemini-3.5-flash-lite" -> if (taskKind == AiTaskKind.CHAT) 172 else 160
                lower == "gemini-3.1-flash-lite" -> 152
                lower == "gemini-2.5-flash-lite" -> 140
                lower.startsWith("gemini-4-carbon") -> 132
                lower.startsWith("gemini-4-neon") -> 128
                lower.startsWith("gemini-4-") -> 150
                lower.startsWith("gemini-3.") && lower.contains("flash") -> 145
                lower.startsWith("gemma-4") -> 115
                else -> 80
            }
            if (lower.contains("preview")) score -= 6
            scored.add(Scored(id, score))
        }
        return scored.sortedByDescending { it.score }.map { it.id }.distinct().take(12)
    }

    /**
     * Parses OpenAI-compatible `GET /v1/models` JSON for **Cerebras**, **Mistral**, or **OpenAI**.
     */
    internal fun parseAndRankOpenAiCompatModels(
        providerId: String,
        rawJson: String,
        taskKind: AiTaskKind
    ): List<String> {
        val arr = runCatching { JSONObject(rawJson).optJSONArray("data") }.getOrNull() ?: return emptyList()
        data class Scored(val id: String, val score: Int)
        val scored = mutableListOf<Scored>()
        for (i in 0 until arr.length()) {
            val obj = arr.optJSONObject(i) ?: continue
            val id = obj.optString("id", "").trim()
            if (id.isEmpty()) continue
            val lower = id.lowercase()
            if (EXCLUDED_NON_CHAT_TOKENS.any { lower.contains(it) }) continue
            if (isRetiredOrUnavailableModel(providerId, id)) continue
            if (taskKind == AiTaskKind.VISION && !isKnownVisionModel(id)) continue

            // Filter provider-specific noisy dated snapshots so chips stay crisp & current
            val skipSnapshot = when (providerId) {
                "openai" -> !lower.startsWith("gpt-") && !lower.startsWith("o4") ||
                    Regex("""-\d{4}-\d{2}-\d{2}$""").containsMatchIn(lower) ||
                    lower.contains("audio") || lower.contains("search") || lower.contains("instruct") || lower.contains("codex")
                "mistral" -> Regex("""-\d{4}$""").containsMatchIn(lower) &&
                    !lower.contains("latest")
                else -> false
            }
            if (skipSnapshot) continue

            val score = when (providerId) {
                "cerebras" -> when {
                    lower == "qwen-3.8-27b" -> if (taskKind == AiTaskKind.VISION) 200 else 160
                    lower == "gpt-oss-120b" -> 185
                    else -> 100
                }
                "mistral" -> when {
                    lower == "mistral-small-latest" -> if (taskKind == AiTaskKind.DEEP_REASONING) 165 else 190
                    lower == "mistral-large-latest" -> if (taskKind == AiTaskKind.DEEP_REASONING) 195 else 182
                    lower == "mistral-medium-latest" -> 174
                    lower == "ministral-14b-latest" -> 155
                    lower == "ministral-8b-latest" -> 145
                    lower == "ministral-3b-latest" -> 130
                    lower.endsWith("-latest") -> 120
                    else -> 80
                }
                "openai" -> when {
                    lower == "gpt-6-luna" -> 195
                    lower == "gpt-6.1-terra" -> 188
                    lower == "gpt-6.2-sol" -> if (taskKind == AiTaskKind.DEEP_REASONING) 200 else 182
                    lower == "gpt-5.4-mini" -> 170
                    lower == "gpt-4.1-mini" -> 158
                    lower == "gpt-4o-mini" -> 150
                    lower.startsWith("gpt-6") -> 165
                    else -> 85
                }
                else -> 90
            }
            scored.add(Scored(id, score))
        }
        return scored.sortedByDescending { it.score }.map { it.id }.distinct().take(12)
    }

    /**
     * Parses Cloudflare Workers AI `GET /ai/models/search?task=Text+Generation` JSON into active `@cf/...` IDs.
     */
    internal fun parseAndRankCloudflareModels(rawJson: String, taskKind: AiTaskKind): List<String> {
        val arr = runCatching { JSONObject(rawJson).optJSONArray("result") }.getOrNull() ?: return emptyList()
        data class Scored(val id: String, val score: Int)
        val scored = mutableListOf<Scored>()
        for (i in 0 until arr.length()) {
            val obj = arr.optJSONObject(i) ?: continue
            val id = obj.optString("name", "").trim()
            if (!id.startsWith("@cf/")) continue
            val lower = id.lowercase()
            if (EXCLUDED_NON_CHAT_TOKENS.any { lower.contains(it) }) continue
            if (isRetiredOrUnavailableModel("cloudflare", id)) continue
            if (lower.contains("lora") || lower.contains("awq") || lower.contains("fp16-legacy")) continue
            if (taskKind == AiTaskKind.VISION && !isKnownVisionModel(id)) continue

            val props = obj.optJSONArray("properties")
            var deprecated = false
            if (props != null) {
                for (p in 0 until props.length()) {
                    val po = props.optJSONObject(p) ?: continue
                    if (po.optString("property_id") == "deprecated" && po.optString("value").equals("true", true)) {
                        deprecated = true
                        break
                    }
                }
            }
            if (deprecated) continue

            val score = when {
                lower.contains("llama-4-scout") -> if (taskKind == AiTaskKind.VISION) 200 else 172
                lower.contains("qwen3.8-27b") -> if (taskKind == AiTaskKind.VISION) 190 else 175
                lower.contains("gpt-oss-120b") -> if (taskKind == AiTaskKind.DEEP_REASONING) 195 else 168
                lower.contains("glm-4.7-flash") -> 178
                lower.contains("gpt-oss-20b") -> 170
                lower.contains("llama-3.3-70b") -> 165
                lower.contains("llama-3.2-11b-vision") -> 150
                lower.contains("gemma-4") -> 160
                else -> 80
            }
            scored.add(Scored(id, score))
        }
        return scored.sortedByDescending { it.score }.map { it.id }.distinct().take(12)
    }

    /**
     * Fetches ALL currently active free/available models for a provider to display as selectable
     * manual chips below `★ Auto` in AI Tutor Settings. Always merges safely with curated defaults.
     */
    fun fetchAllActiveModelsForUi(
        providerId: String,
        apiKey: String,
        cloudflareAccountId: String = "",
        forceRefresh: Boolean = false
    ): List<String> {
        val curated = GURU_PROVIDERS.firstOrNull { it.id == providerId }?.suggestedModels.orEmpty()
        val live: List<String> = when (providerId) {
            "openrouter" -> {
                val raw = getOrFetchOpenRouterModelsJson(forceRefresh)
                if (!raw.isNullOrBlank()) {
                    val v = parseAndRankOpenRouterFreeModels(raw, AiTaskKind.VISION)
                    val c = parseAndRankOpenRouterFreeModels(raw, AiTaskKind.CHAT)
                    val r = parseAndRankOpenRouterFreeModels(raw, AiTaskKind.DEEP_REASONING)
                    (v + c + r).distinct()
                } else emptyList()
            }
            "gemini" -> {
                if (apiKey.isBlank()) emptyList()
                else {
                    val raw = getOrFetchGeminiModelsJson(apiKey, forceRefresh)
                    if (!raw.isNullOrBlank()) parseAndRankGeminiModels(raw, AiTaskKind.CHAT, includePaid = false) else emptyList()
                }
            }
            "groq" -> {
                if (apiKey.isBlank()) emptyList()
                else {
                    val raw = getOrFetchGroqModelsJson(apiKey, forceRefresh)
                    if (!raw.isNullOrBlank()) parseAndRankGroqModels(raw, AiTaskKind.CHAT) else emptyList()
                }
            }
            "cerebras" -> {
                if (apiKey.isBlank()) emptyList()
                else {
                    val raw = getOrFetchCachedProviderJson("cerebras", "https://api.cerebras.ai/v1/models", apiKey, forceRefresh)
                    if (!raw.isNullOrBlank()) parseAndRankOpenAiCompatModels("cerebras", raw, AiTaskKind.CHAT) else emptyList()
                }
            }
            "mistral" -> {
                if (apiKey.isBlank()) emptyList()
                else {
                    val raw = getOrFetchCachedProviderJson("mistral", "https://api.mistral.ai/v1/models", apiKey, forceRefresh)
                    if (!raw.isNullOrBlank()) parseAndRankOpenAiCompatModels("mistral", raw, AiTaskKind.CHAT) else emptyList()
                }
            }
            "openai" -> {
                if (apiKey.isBlank()) emptyList()
                else {
                    val raw = getOrFetchCachedProviderJson("openai", "https://api.openai.com/v1/models", apiKey, forceRefresh)
                    if (!raw.isNullOrBlank()) parseAndRankOpenAiCompatModels("openai", raw, AiTaskKind.CHAT) else emptyList()
                }
            }
            "cloudflare" -> {
                val cleanAcc = extractCloudflareAccountId(cloudflareAccountId)
                if (apiKey.isBlank() || cleanAcc == null) emptyList()
                else {
                    val enc = URLEncoder.encode(cleanAcc, "UTF-8")
                    val url = "https://api.cloudflare.com/client/v4/accounts/$enc/ai/models/search?task=Text+Generation&per_page=100"
                    val raw = getOrFetchCachedProviderJson("cloudflare:$cleanAcc", url, apiKey, forceRefresh)
                    if (!raw.isNullOrBlank()) parseAndRankCloudflareModels(raw, AiTaskKind.CHAT) else emptyList()
                }
            }
            else -> emptyList()
        }
        return (curated + live)
            .filterNot { isRetiredOrUnavailableModel(providerId, it) }
            .distinct()
            .take(18)
    }

    private fun isZeroPrice(raw: String?): Boolean {
        val clean = raw.orEmpty().trim()
        if (clean.isEmpty()) return false
        val num = clean.toDoubleOrNull() ?: return false
        return num == 0.0
    }

    private fun getOrFetchGeminiModelsJson(apiKey: String, forceRefresh: Boolean = false): String? {
        val cleanKey = normalizeSecretKey(apiKey)
        if (cleanKey.isBlank()) return null
        val keyHash = cleanKey.hashCode()
        val now = System.currentTimeMillis()
        if (!forceRefresh) {
            synchronized(providerLiveCacheLock) {
                val e = providerLiveCache["gemini"]
                if (e != null && e.keyHash == keyHash && (now - e.timestampMs) < LIVE_CACHE_TTL_MS) return e.rawJson
            }
        }
        val fetched = httpGetJson(
            url = "https://generativelanguage.googleapis.com/v1beta/models?pageSize=100",
            bearerToken = null,
            extraHeaders = mapOf("x-goog-api-key" to cleanKey)
        )
        if (!fetched.isNullOrBlank()) {
            synchronized(providerLiveCacheLock) {
                providerLiveCache["gemini"] = LiveCacheEntry(keyHash, fetched, System.currentTimeMillis())
            }
            return fetched
        }
        return synchronized(providerLiveCacheLock) {
            providerLiveCache["gemini"]?.takeIf { it.keyHash == keyHash }?.rawJson
        }
    }

    private fun getOrFetchCachedProviderJson(
        cacheKey: String,
        url: String,
        apiKey: String,
        forceRefresh: Boolean = false
    ): String? {
        val cleanKey = normalizeSecretKey(apiKey)
        if (cleanKey.isBlank()) return null
        val keyHash = cleanKey.hashCode()
        val now = System.currentTimeMillis()
        if (!forceRefresh) {
            synchronized(providerLiveCacheLock) {
                val e = providerLiveCache[cacheKey]
                if (e != null && e.keyHash == keyHash && (now - e.timestampMs) < LIVE_CACHE_TTL_MS) return e.rawJson
            }
        }
        val fetched = httpGetJson(url = url, bearerToken = cleanKey)
        if (!fetched.isNullOrBlank()) {
            synchronized(providerLiveCacheLock) {
                providerLiveCache[cacheKey] = LiveCacheEntry(keyHash, fetched, System.currentTimeMillis())
            }
            return fetched
        }
        return synchronized(providerLiveCacheLock) {
            providerLiveCache[cacheKey]?.takeIf { it.keyHash == keyHash }?.rawJson
        }
    }

    private fun getOrFetchOpenRouterModelsJson(forceRefresh: Boolean = false): String? {
        val now = System.currentTimeMillis()
        if (!forceRefresh) {
            synchronized(openRouterCacheLock) {
                val cached = openRouterModelsRawJson
                if (!cached.isNullOrBlank() && (now - openRouterCacheTimestampMs) < LIVE_CACHE_TTL_MS) {
                    return cached
                }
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

    private fun getOrFetchGroqModelsJson(apiKey: String, forceRefresh: Boolean = false): String? {
        val cleanKey = normalizeSecretKey(apiKey)
        if (cleanKey.isBlank()) return null
        val keyHash = cleanKey.hashCode()
        val now = System.currentTimeMillis()
        if (!forceRefresh) {
            synchronized(groqCacheLock) {
                val cached = groqModelsRawJson
                if (!cached.isNullOrBlank() &&
                    groqCachedKeyHash == keyHash &&
                    (now - groqCacheTimestampMs) < LIVE_CACHE_TTL_MS
                ) {
                    return cached
                }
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

    private fun httpGetJson(
        url: String,
        bearerToken: String?,
        extraHeaders: Map<String, String> = emptyMap()
    ): String? {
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
            extraHeaders.forEach { (k, v) -> conn.setRequestProperty(k, v) }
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
