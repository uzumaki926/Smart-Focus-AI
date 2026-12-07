package com.smartfocusai.app

import android.content.Context
import android.net.Uri
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.util.Locale
import java.util.concurrent.Callable
import java.util.concurrent.Executors
import java.util.concurrent.Future
import java.util.concurrent.TimeUnit

/**
 * Pure in-app AI Tutor routing modes (zero external phone-AI app handoff or overlays).
 */
enum class AiChatRouteMode(
    val id: String,
    val label: String,
    val subtitle: String
) {
    GOOGLE_DIRECT(
        id = "google_direct",
        label = "Built-in Free AI (No Key)",
        subtitle = "Instant in-app answers + live web grounding — zero API key required"
    ),
    API_WITH_DIRECT_FALLBACK(
        id = "api_auto",
        label = "Saved API Key + Free Backup",
        subtitle = "Uses your Groq / OpenRouter / Gemini key first; falls back to free AI on limit"
    ),
    API_ONLY(
        id = "api_only",
        label = "API Key Only",
        subtitle = "Strictly uses your connected provider API key inside chat"
    );

    companion object {
        fun fromId(raw: String?): AiChatRouteMode = when (raw) {
            GOOGLE_DIRECT.id -> GOOGLE_DIRECT
            API_WITH_DIRECT_FALLBACK.id -> API_WITH_DIRECT_FALLBACK
            API_ONLY.id -> API_ONLY
            // Migrate any legacy saved "phone_ai" preference cleanly to built-in free mode.
            else -> GOOGLE_DIRECT
        }
    }
}

/**
 * Lightweight preference store for in-app AI routing, persona selection, and incoming Android
 * share intents (images/text shared *into* Smart Focus AI).
 */
object InAppAiPrefs {
    private const val PREFS_NAME = "smart_focus_ai_prefs"
    private const val KEY_ROUTE_MODE = "chat_route_mode"
    private const val KEY_PERSONA_STYLE = "selected_persona_style"

    @Volatile
    var pendingSharedImageUri: Uri? = null

    @Volatile
    var pendingSharedText: String? = null

    private fun prefs(context: Context) =
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun getChatRouteMode(context: Context): AiChatRouteMode =
        AiChatRouteMode.fromId(prefs(context).getString(KEY_ROUTE_MODE, null))

    fun setChatRouteMode(context: Context, mode: AiChatRouteMode) {
        prefs(context).edit().putString(KEY_ROUTE_MODE, mode.id).apply()
    }

    fun getSelectedPersona(context: Context): AiPersonaStyle {
        val raw = prefs(context).getString(KEY_PERSONA_STYLE, null)
        return AiPersonaStyle.fromId(raw)
    }

    fun setSelectedPersona(context: Context, persona: AiPersonaStyle) {
        prefs(context).edit().putString(KEY_PERSONA_STYLE, persona.id).apply()
    }
}

enum class AiPersonaStyle(
    val id: String,
    val displayName: String,
    val systemDirective: String
) {
    SMART_TUTOR(
        id = "smart_tutor",
        displayName = "Smart Tutor",
        systemDirective = "Blend warm, friendly conversational ease with razor-sharp, crystal-clear teaching. For casual everyday chat, talk naturally like a supportive smart friend with no textbook headers. For study or factual topics, explain simply with intuitive flow and clear structure."
    ),
    GEMINI(
        id = "gemini",
        displayName = "Gemini Style",
        systemDirective = "Adopt Google Gemini's warm, bright, natural, curious, and sharp conversational personality. For casual chats, sound like a genuinely helpful, friendly human companion. For study questions, explain cleanly with intuitive examples, crisp bullet points, and an optional helpful follow-up question."
    ),
    CHATGPT(
        id = "chatgpt",
        displayName = "ChatGPT Style",
        systemDirective = "Adopt ChatGPT's calm, articulate, deeply helpful, and structured conversational personality. For casual chats, reply naturally, empathetically, and thoughtfully without sounding stiff or robotic. For study questions, walk through ideas clearly step-by-step with bold key takeaways."
    ),
    GOOGLE_DIRECT(
        id = "google_direct",
        displayName = "Google Direct",
        systemDirective = "Adopt a crisp, accurate, web-grounded assistant personality with warm conversational flow. For casual everyday chat, talk naturally like a helpful friend. For factual/study topics, prioritize accuracy, clarity, and clean Markdown structure."
    );

    companion object {
        fun fromId(raw: String?): AiPersonaStyle = when (raw) {
            GEMINI.id -> GEMINI
            CHATGPT.id -> CHATGPT
            GOOGLE_DIRECT.id -> GOOGLE_DIRECT
            SMART_TUTOR.id -> SMART_TUTOR
            // Migrate legacy "auto_balanced" (removed Multi-AI Race) cleanly to Smart Tutor.
            "auto_balanced" -> SMART_TUTOR
            else -> SMART_TUTOR
        }
    }
}

data class DirectGoogleChatResult(
    val replyText: String,
    val sources: List<GuruWebSource>,
    val engineLabel: String,
    val usedWebDigestOnly: Boolean = false,
    val latencyMs: Long = 0L
)

/**
 * Clean, 100% in-app Built-in Free AI engine (zero API key required, zero Multi-AI racing).
 *
 * How it works:
 * 1. **Smart Casual Guard**: recognizes everyday greetings & Hinglish SMS shorthands (`ky kar rahe ho`,
 *    `kkrh`, `wyd`, `khana khaya`, `aur batao`, etc.) so casual chat NEVER triggers unrelated Wikipedia
 *    or Google News song/movie dumps.
 * 2. **Sequential Healthy-First Keyless Fallback** (no parallel rate-limit waste):
 *    remembers the last healthy keyless host and tries in order:
 *    - `LLM7.io` anonymous OpenAI-compatible gateway (`api.llm7.io/v1/chat/completions`, `Bearer unused`,
 *      dynamically discovered turbo models e.g. `gpt-oss:20b`, `mistral-Nemo-Instruct-2407`, `codestral-latest`)
 *    - `Pollinations` anonymous legacy OpenAI-compatible host (`text.pollinations.ai/openai`,
 *      dynamically discovered anonymous model e.g. `gpt-oss-20b`, `openai-fast`)
 *    - `Pollinations` lightweight classic GET (`text.pollinations.ai/{prompt}?model=gpt-oss-20b`)
 *    - `AI Horde` volunteer crowdsourced OpenAI-compatible network (`oai.aihorde.net/v1/chat/completions`,
 *      `Bearer 0000000000`, dynamically selected Gemma / Qwen / Llama / Mistral model)
 * 3. **Relevance-Guarded Web Fallback**: if every free remote server is temporarily busy on a factual
 *    query, ONLY displays a Wikipedia/Tavily study digest when sources genuinely match the topic's
 *    significant keywords — NEVER unrelated Bollywood songs or random news!
 */
object DirectGoogleChatClient {

    private const val USER_AGENT = "SmartFocusAI/1.4 (Android Study Tutor)"
    private const val WEB_GATHER_TIMEOUT_MS = 3_800L
    private const val MODEL_CACHE_TTL_MS = 15L * 60L * 1000L

    private const val LLM7_COOLDOWN_MS = 45_000L
    private const val POLLINATIONS_POST_COOLDOWN_MS = 48_000L
    private const val POLLINATIONS_GET_COOLDOWN_MS = 48_000L
    private const val AI_HORDE_COOLDOWN_MS = 35_000L

    @Volatile private var llm7BlockedUntilMs: Long = 0L
    @Volatile private var pollinationsPostBlockedUntilMs: Long = 0L
    @Volatile private var pollinationsGetBlockedUntilMs: Long = 0L
    @Volatile private var aiHordeBlockedUntilMs: Long = 0L

    @Volatile private var cachedLlm7Models: List<String> = emptyList()
    @Volatile private var cachedLlm7AtMs: Long = 0L

    @Volatile private var cachedPollinationsModels: List<String> = emptyList()
    @Volatile private var cachedPollinationsAtMs: Long = 0L

    @Volatile private var cachedHordeModel: String? = null
    @Volatile private var cachedHordeModelAtMs: Long = 0L

    @Volatile private var lastHealthyEndpointId: String = "llm7"

    @Volatile
    var lastEngineLabel: String = ""
        private set

    @Volatile
    var lastLatencyMs: Long = 0L
        private set

    private val sharedPool = Executors.newCachedThreadPool { r ->
        Thread(r, "SmartFocus-FreeAI").apply { isDaemon = true }
    }

    private val rssItemRegex = Regex("""<item\b[^>]*>(.*?)</item>""", setOf(RegexOption.DOT_MATCHES_ALL, RegexOption.IGNORE_CASE))
    private val rssTitleRegex = Regex("""<title\b[^>]*>(.*?)</title>""", setOf(RegexOption.DOT_MATCHES_ALL, RegexOption.IGNORE_CASE))
    private val rssLinkRegex = Regex("""<link\b[^>]*>(.*?)</link>""", setOf(RegexOption.DOT_MATCHES_ALL, RegexOption.IGNORE_CASE))
    private val rssDescRegex = Regex("""<description\b[^>]*>(.*?)</description>""", setOf(RegexOption.DOT_MATCHES_ALL, RegexOption.IGNORE_CASE))
    private val rssSourceRegex = Regex("""<source\b[^>]*>(.*?)</source>""", setOf(RegexOption.DOT_MATCHES_ALL, RegexOption.IGNORE_CASE))
    private val htmlTagRegex = Regex("""<[^>]+>""")
    private val devanagariRegex = Regex("""[\u0900-\u097F]""")
    private val thinkBlockRegex = Regex("""<think>.*?</think>""", setOf(RegexOption.DOT_MATCHES_ALL, RegexOption.IGNORE_CASE))

    fun resolvePersonaFromPackage(packageName: String?, displayName: String? = null): AiPersonaStyle {
        val pkg = packageName.orEmpty().lowercase(Locale.US)
        val name = displayName.orEmpty().lowercase(Locale.US)
        return when {
            pkg == "gemini" || pkg == "com.google.android.apps.bard" || name.contains("gemini") -> AiPersonaStyle.GEMINI
            pkg == "chatgpt" || pkg == "com.openai.chatgpt" || name.contains("chatgpt") || name.contains("openai") -> AiPersonaStyle.CHATGPT
            pkg == "google" || pkg == "google_direct" || pkg == "com.google.android.googlequicksearchbox" || name == "google" || name.contains("google direct") -> AiPersonaStyle.GOOGLE_DIRECT
            else -> AiPersonaStyle.SMART_TUTOR
        }
    }

    /**
     * Computes adaptive `max_tokens` supporting up to ~5,000 words (~7,200 tokens) for deep-dive
     * requests while keeping casual and quick replies fast & concise.
     */
    internal fun computeAdaptiveMaxTokens(
        question: String,
        isCasual: Boolean,
        wantsPdf: Boolean,
        wantsSlides: Boolean = false
    ): Int {
        if (isCasual) return 380
        if (wantsPdf || wantsSlides || GuruIntentRouter.wantsLongDetailedAnswer(question)) return 7_200
        return 2_400
    }

    fun answer(
        conversation: List<GuruChatMessage>,
        userQuestion: String,
        tavilyApiKey: String = "",
        runLiveSearch: Boolean = true,
        wantsPdf: Boolean = false,
        wantsSlides: Boolean = false,
        documentName: String? = null,
        documentText: String? = null,
        persona: AiPersonaStyle = AiPersonaStyle.SMART_TUTOR,
        customEngineLabel: String? = null,
        videoResults: List<GuruVideoResult> = emptyList(),
        onPartialText: ((String) -> Unit)? = null,
        isCancelled: (() -> Boolean)? = null
    ): Result<DirectGoogleChatResult> {
        val startedMs = System.currentTimeMillis()
        val cleanQuestion = userQuestion.trim()
        if (cleanQuestion.isBlank()) {
            return Result.failure(Exception("Please type a question."))
        }

        val isCasual = documentText.isNullOrBlank() &&
            videoResults.isEmpty() &&
            (GuruIntentRouter.isCasualConversation(cleanQuestion) ||
                GuruIntentRouter.looksLikePersonalChitchatWithoutStudyTopic(cleanQuestion))

        val isDeepDive = wantsPdf || wantsSlides || GuruIntentRouter.wantsLongDetailedAnswer(cleanQuestion)
        val resolvedLabel = customEngineLabel?.takeIf { it.isNotBlank() } ?: persona.displayName

        // 1. Gather live web context ONLY for genuine factual/study queries (NEVER for casual chat!)
        val effectiveLiveSearch = runLiveSearch && !isCasual
        val (rawSources, combinedWebContext) = if (effectiveLiveSearch) {
            gatherWebContextParallel(cleanQuestion, tavilyApiKey)
        } else {
            emptyList<GuruWebSource>() to ""
        }
        val relevantSources = if (isCasual) emptyList() else filterRelevantSources(cleanQuestion, rawSources)
        val safeWebContext = if (relevantSources.isEmpty()) "" else combinedWebContext
        val videoPromptBlock = buildVideoPromptContext(videoResults)

        val messagesJson = buildGroundedMessagesJson(
            conversation = conversation,
            userQuestion = cleanQuestion,
            webContext = safeWebContext,
            videoContext = videoPromptBlock,
            wantsPdf = wantsPdf,
            isDeepDive = isDeepDive,
            documentName = documentName,
            documentText = documentText,
            persona = persona,
            isCasual = isCasual
        )

        val targetMaxTokens = computeAdaptiveMaxTokens(cleanQuestion, isCasual, wantsPdf, wantsSlides)

        // 2. Sequential smart fallback ordered with last healthy keyless host first (zero parallel racing!)
        val defaultOrder = listOf("llm7", "pollinations_post", "pollinations_get", "aihorde")
        val orderedIds = buildList {
            if (lastHealthyEndpointId in defaultOrder) add(lastHealthyEndpointId)
            defaultOrder.forEach { if (it !in this) add(it) }
        }

        val now = System.currentTimeMillis()
        var lastErr = ""

        for (endpointId in orderedIds) {
            if (isCancelled?.invoke() == true || Thread.currentThread().isInterrupted) {
                return Result.failure(Exception("Generation stopped."))
            }
            val attemptResult: Result<String>? = when (endpointId) {
                "llm7" -> if (now >= llm7BlockedUntilMs) {
                    tryLlm7Endpoint(messagesJson, targetMaxTokens, isCasual, isDeepDive, onPartialText, isCancelled)
                } else null

                "pollinations_post" -> if (now >= pollinationsPostBlockedUntilMs) {
                    tryPollinationsPostEndpoint(messagesJson, targetMaxTokens, isCasual, isDeepDive)
                } else null

                "pollinations_get" -> if (now >= pollinationsGetBlockedUntilMs &&
                    documentText.isNullOrBlank() &&
                    videoResults.isEmpty() &&
                    !isDeepDive &&
                    cleanQuestion.length <= 520
                ) {
                    val shortRecent = conversation.dropLast(1).takeLast(3).joinToString(" | ") { m ->
                        val who = if (m.isUser) "User" else "AI"
                        "$who: ${m.text.trim().take(140)}"
                    }
                    val res = callPollinationsFastGet(
                        question = cleanQuestion,
                        webContext = safeWebContext,
                        wantsPdf = wantsPdf,
                        persona = persona,
                        isCasual = isCasual,
                        recentContext = shortRecent
                    )
                    if (res.isFailure) {
                        val (code, _) = res.exceptionOrNull().extractHttpCodeAndMsg()
                        if (code == 401 || code == 402 || code == 403 || code == 429) {
                            pollinationsGetBlockedUntilMs = System.currentTimeMillis() + POLLINATIONS_GET_COOLDOWN_MS
                        }
                    }
                    res
                } else null

                "aihorde" -> if (now >= aiHordeBlockedUntilMs) {
                    tryAiHordeEndpoint(messagesJson, targetMaxTokens.coerceAtMost(2_048), isCasual)
                } else null

                else -> null
            }

            if (attemptResult == null) continue

            if (attemptResult.isSuccess) {
                val reply = attemptResult.getOrThrow()
                lastHealthyEndpointId = endpointId
                val elapsed = (System.currentTimeMillis() - startedMs).coerceAtLeast(1L)
                lastEngineLabel = resolvedLabel
                lastLatencyMs = elapsed
                return Result.success(
                    DirectGoogleChatResult(
                        replyText = reply,
                        sources = if (isCasual) emptyList() else relevantSources.take(6),
                        engineLabel = resolvedLabel,
                        usedWebDigestOnly = false,
                        latencyMs = elapsed
                    )
                )
            } else {
                val msg = attemptResult.exceptionOrNull()?.message.orEmpty()
                if (msg.isNotBlank()) lastErr = msg
            }
        }

        // 3. For casual / personal chitchat, ALWAYS give a warm, natural, human reply (NEVER dump Wikipedia songs!)
        if (isCasual) {
            val friendly = buildCasualPersonaFallbackReply(cleanQuestion, persona)
            val elapsed = (System.currentTimeMillis() - startedMs).coerceAtLeast(1L)
            lastEngineLabel = resolvedLabel
            lastLatencyMs = elapsed
            return Result.success(
                DirectGoogleChatResult(
                    replyText = friendly,
                    sources = emptyList(),
                    engineLabel = resolvedLabel,
                    usedWebDigestOnly = false,
                    latencyMs = elapsed
                )
            )
        }

        // 4. If user specifically asked for study videos / one-shot lectures and we found verified videos,
        //    deliver a crisp, clean video response even when remote free LLMs are temporarily busy!
        if (videoResults.isNotEmpty()) {
            val videoDigest = buildVideoFallbackDigest(cleanQuestion, videoResults, relevantSources)
            val elapsed = (System.currentTimeMillis() - startedMs).coerceAtLeast(1L)
            lastEngineLabel = "$resolvedLabel · Web Videos"
            lastLatencyMs = elapsed
            return Result.success(
                DirectGoogleChatResult(
                    replyText = videoDigest,
                    sources = relevantSources.take(5),
                    engineLabel = "$resolvedLabel · Web Videos",
                    usedWebDigestOnly = true,
                    latencyMs = elapsed
                )
            )
        }

        // 5. Relevance-guarded web study digest ONLY when fetched sources genuinely match the topic!
        if (relevantSources.isNotEmpty()) {
            val digest = buildGroundedWebDigest(cleanQuestion, relevantSources)
            if (digest.isNotBlank()) {
                val elapsed = (System.currentTimeMillis() - startedMs).coerceAtLeast(1L)
                lastEngineLabel = "$resolvedLabel · Live Web"
                lastLatencyMs = elapsed
                return Result.success(
                    DirectGoogleChatResult(
                        replyText = digest,
                        sources = relevantSources.take(6),
                        engineLabel = "$resolvedLabel · Live Web",
                        usedWebDigestOnly = true,
                        latencyMs = elapsed
                    )
                )
            }
        }

        // Quick last retry on web search ONLY if user had live search off & query actually contains a real topic
        if (!effectiveLiveSearch && GuruIntentRouter.extractSignificantTopicTokens(cleanQuestion).isNotEmpty()) {
            val (retryRaw, _) = gatherWebContextParallel(cleanQuestion, tavilyApiKey)
            val retryRelevant = filterRelevantSources(cleanQuestion, retryRaw)
            if (retryRelevant.isNotEmpty()) {
                val digest = buildGroundedWebDigest(cleanQuestion, retryRelevant)
                if (digest.isNotBlank()) {
                    val elapsed = (System.currentTimeMillis() - startedMs).coerceAtLeast(1L)
                    lastEngineLabel = "$resolvedLabel · Live Web"
                    lastLatencyMs = elapsed
                    return Result.success(
                        DirectGoogleChatResult(
                            replyText = digest,
                            sources = retryRelevant.take(6),
                            engineLabel = "$resolvedLabel · Live Web",
                            usedWebDigestOnly = true,
                            latencyMs = elapsed
                        )
                    )
                }
            }
        }

        // 6. Honest, friendly, language-matched reply instead of unrelated song/news hallucinations!
        return Result.success(
            DirectGoogleChatResult(
                replyText = buildHonestBusyReply(cleanQuestion, lastErr),
                sources = emptyList(),
                engineLabel = resolvedLabel,
                usedWebDigestOnly = false,
                latencyMs = (System.currentTimeMillis() - startedMs).coerceAtLeast(1L)
            )
        )
    }

    private fun tryLlm7Endpoint(
        messages: JSONArray,
        maxTokens: Int,
        isCasual: Boolean,
        isDeepDive: Boolean,
        onPartialText: ((String) -> Unit)? = null,
        isCancelled: (() -> Boolean)? = null
    ): Result<String> {
        val models = getOrFetchLlm7FreeModels()
        var lastFail: Result<String> = Result.failure(Exception("LLM7 anonymous tier unavailable."))
        val timeoutMs = when {
            isCasual -> 11_000
            isDeepDive -> 45_000
            else -> 22_000
        }
        for (modelId in models.take(2)) {
            if (isCancelled?.invoke() == true || Thread.currentThread().isInterrupted) {
                return Result.failure(Exception("Generation stopped."))
            }
            val res = callOpenAiCompatibleWithTokenFallback(
                endpointUrl = "https://api.llm7.io/v1/chat/completions",
                model = modelId,
                messages = messages,
                authBearer = "unused",
                extraHeaders = emptyMap(),
                readTimeoutMs = timeoutMs,
                preferredMaxTokens = maxTokens,
                onPartialText = onPartialText,
                isCancelled = isCancelled
            )
            if (res.isSuccess) return res
            lastFail = res
            val (code, _) = res.exceptionOrNull().extractHttpCodeAndMsg()
            if (code == 429 || code == 402 || code == 503) {
                llm7BlockedUntilMs = System.currentTimeMillis() + LLM7_COOLDOWN_MS
                return res
            }
            if (code != 401 && code != 403 && code != 404 && code != 400) {
                // Network error or timeout — don't stall twice on the same host
                return res
            }
        }
        val (code, _) = lastFail.exceptionOrNull().extractHttpCodeAndMsg()
        if (code == 401 || code == 403) {
            llm7BlockedUntilMs = System.currentTimeMillis() + LLM7_COOLDOWN_MS
        }
        return lastFail
    }

    private fun tryPollinationsPostEndpoint(
        messages: JSONArray,
        maxTokens: Int,
        isCasual: Boolean,
        isDeepDive: Boolean
    ): Result<String> {
        val models = getOrFetchPollinationsAnonymousModels()
        val timeoutMs = when {
            isCasual -> 11_000
            isDeepDive -> 42_000
            else -> 22_000
        }
        var lastFail: Result<String> = Result.failure(Exception("Pollinations anonymous endpoint unavailable."))
        val primaryModel = models.firstOrNull() ?: "gpt-oss-20b"
        val res = callOpenAiCompatibleWithTokenFallback(
            endpointUrl = "https://text.pollinations.ai/openai/chat/completions",
            model = primaryModel,
            messages = messages,
            authBearer = null,
            extraHeaders = emptyMap(),
            readTimeoutMs = timeoutMs,
            preferredMaxTokens = maxTokens
        )
        if (res.isSuccess) return res
        lastFail = res
        val (code, _) = res.exceptionOrNull().extractHttpCodeAndMsg()
        if (code == 404 || code == 400) {
            val fallbackModel = models.getOrNull(1) ?: "openai-fast"
            val r2 = callOpenAiCompatibleWithTokenFallback(
                endpointUrl = "https://text.pollinations.ai/openai",
                model = fallbackModel,
                messages = messages,
                authBearer = null,
                extraHeaders = emptyMap(),
                readTimeoutMs = timeoutMs,
                preferredMaxTokens = maxTokens.coerceAtMost(2_400)
            )
            if (r2.isSuccess) return r2
            lastFail = r2
        }
        val (finalCode, _) = lastFail.exceptionOrNull().extractHttpCodeAndMsg()
        if (finalCode == 401 || finalCode == 402 || finalCode == 403 || finalCode == 429) {
            pollinationsPostBlockedUntilMs = System.currentTimeMillis() + POLLINATIONS_POST_COOLDOWN_MS
        }
        return lastFail
    }

    private fun tryAiHordeEndpoint(
        messages: JSONArray,
        maxTokens: Int,
        isCasual: Boolean
    ): Result<String> {
        val modelId = getOrFetchAiHordeModel()
            ?: return Result.failure(Exception("AI Horde volunteer worker unavailable."))
        val res = callOpenAiCompatibleWithTokenFallback(
            endpointUrl = "https://oai.aihorde.net/v1/chat/completions",
            model = modelId,
            messages = messages,
            authBearer = "0000000000",
            extraHeaders = mapOf("Client-Agent" to "SmartFocusAI:1.4:android"),
            readTimeoutMs = if (isCasual) 13_000 else 24_000,
            preferredMaxTokens = maxTokens
        )
        if (res.isFailure) {
            val (code, _) = res.exceptionOrNull().extractHttpCodeAndMsg()
            if (code == 429 || code == 503) {
                aiHordeBlockedUntilMs = System.currentTimeMillis() + AI_HORDE_COOLDOWN_MS
            }
        }
        return res
    }

    private fun callOpenAiCompatibleWithTokenFallback(
        endpointUrl: String,
        model: String,
        messages: JSONArray,
        authBearer: String?,
        extraHeaders: Map<String, String>,
        readTimeoutMs: Int,
        preferredMaxTokens: Int,
        onPartialText: ((String) -> Unit)? = null,
        isCancelled: (() -> Boolean)? = null
    ): Result<String> {
        val first = callOpenAiCompatibleEndpoint(
            endpointUrl = endpointUrl,
            model = model,
            messages = messages,
            authBearer = authBearer,
            extraHeaders = extraHeaders,
            readTimeoutMs = readTimeoutMs,
            maxTokens = preferredMaxTokens,
            onPartialText = onPartialText,
            isCancelled = isCancelled
        )
        if (first.isSuccess) return first
        if (isCancelled?.invoke() == true) return first
        val (code, msg) = first.exceptionOrNull().extractHttpCodeAndMsg()
        // If a keyless mirror rejects high max_tokens (e.g. 7200) with HTTP 400, retry once with 1800
        if (code == 400 && preferredMaxTokens > 1_800 &&
            (msg.contains("max_tokens", ignoreCase = true) || msg.contains("token", ignoreCase = true) || msg.contains("length", ignoreCase = true))
        ) {
            return callOpenAiCompatibleEndpoint(
                endpointUrl = endpointUrl,
                model = model,
                messages = messages,
                authBearer = authBearer,
                extraHeaders = extraHeaders,
                readTimeoutMs = readTimeoutMs,
                maxTokens = 1_800,
                onPartialText = null,
                isCancelled = isCancelled
            )
        }
        return first
    }

    /**
     * Filters web sources so irrelevant songs, movies, or random news articles NEVER leak into
     * study replies or fallback digests (fixes the "ky kar rahe ho -> Asha Bhosle song" bug!).
     */
    internal fun filterRelevantSources(question: String, sources: List<GuruWebSource>): List<GuruWebSource> {
        if (sources.isEmpty()) return emptyList()
        val topicTokens = GuruIntentRouter.extractSignificantTopicTokens(question)
        if (topicTokens.isEmpty()) return emptyList()

        val expandedTokens = GuruIntentRouter.extractSignificantTopicTokens(
            GuruIntentRouter.expandConceptQueryForImages(question)
        )
        val allQueryTokens = (topicTokens + expandedTokens).distinct()
        val minRequiredHits = if (topicTokens.size == 1) 1 else 1

        val scored = sources.mapNotNull { src ->
            val titleLower = src.title.lowercase(Locale.US)
            val snippetLower = src.snippet.lowercase(Locale.US)
            val combined = "$titleLower $snippetLower"

            // Guard against Wikipedia matching Hinglish conversational phrases to Bollywood songs/films
            val userAskedEntertainment = Regex(
                """\b(song|songs|gaana|gana|singer|lyrics|movie|film|album|actor|actress|bollywood|hollywood|music|soundtrack|bhosle|lata|kishore|arijit)\b""",
                RegexOption.IGNORE_CASE
            ).containsMatchIn(question)
            val looksLikeSongOrFilm = Regex(
                """\b(is a \d{4} (indian )?(hindi[- ]language )?(film|song|album)|playback singer|soundtrack album|sung by|asha bhosle|lata mangeshkar)\b""",
                RegexOption.IGNORE_CASE
            ).containsMatchIn(combined)
            if (!userAskedEntertainment && looksLikeSongOrFilm && topicTokens.size <= 2) {
                return@mapNotNull null
            }

            var titleHits = 0
            var bodyHits = 0
            for (tok in allQueryTokens) {
                if (titleLower.contains(tok)) titleHits++
                if (combined.contains(tok)) bodyHits++
            }
            if (bodyHits < minRequiredHits) return@mapNotNull null
            val ratio = bodyHits.toDouble() / topicTokens.size.coerceAtLeast(1).toDouble()
            // For multi-word queries, require either a title match OR >= 40% topic token coverage
            if (topicTokens.size >= 3 && titleHits == 0 && ratio < 0.40) return@mapNotNull null
            val score = titleHits * 3 + bodyHits
            score to src
        }
        return scored.sortedByDescending { it.first }.map { it.second }
    }

    private fun gatherWebContextParallel(
        cleanQuestion: String,
        tavilyApiKey: String
    ): Pair<List<GuruWebSource>, String> {
        val topicTokens = GuruIntentRouter.extractSignificantTopicTokens(cleanQuestion)
        if (topicTokens.isEmpty()) return emptyList<GuruWebSource>() to ""

        val isHindi = devanagariRegex.containsMatchIn(cleanQuestion)
        val expandedEn = GuruIntentRouter.expandConceptQueryForImages(cleanQuestion).ifBlank { cleanQuestion }
        val cleanTavily = normalizeSecretKey(tavilyApiKey)

        val fWikiEn = sharedPool.submit(Callable {
            fetchWikipediaSummaries("en", expandedEn, limit = 3, timeoutMs = 3_000)
        })
        val fWikiHi: Future<List<GuruWebSource>>? = if (isHindi) {
            sharedPool.submit(Callable<List<GuruWebSource>> {
                fetchWikipediaSummaries("hi", cleanQuestion, limit = 2, timeoutMs = 3_000)
            })
        } else null
        val fDdgOrTavily: Future<GuruWebSearchResponse?> = sharedPool.submit(Callable<GuruWebSearchResponse?> {
            if (cleanTavily.isNotBlank()) {
                runCatching { searchGuruWeb(cleanTavily, cleanQuestion, maxResults = 5, includeImages = false).getOrNull() }
                    .getOrNull()
            } else {
                fetchDuckDuckGoQuick(expandedEn, maxResults = 3, timeoutMs = 2_800)
            }
        })
        // Only fetch Google News RSS when the query actually asks for news/latest/current events
        val wantsNews = Regex(
            """\b(latest|news|today|current|recent|update|2025|2026|election|score|match|price|launched|launch|mission|announcement)\b""",
            RegexOption.IGNORE_CASE
        ).containsMatchIn(cleanQuestion)
        val fGoogle: Future<List<GuruWebSource>>? = if (wantsNews) {
            sharedPool.submit(Callable {
                fetchGoogleNewsRss(cleanQuestion, maxItems = 4, timeoutMs = 2_800)
            })
        } else null

        val deadlineMs = System.currentTimeMillis() + WEB_GATHER_TIMEOUT_MS
        fun <T> awaitBounded(future: Future<T>?, fallback: T): T {
            if (future == null) return fallback
            val rem = (deadlineMs - System.currentTimeMillis()).coerceAtLeast(60L)
            return try {
                future.get(rem, TimeUnit.MILLISECONDS)
            } catch (_: Exception) {
                runCatching { future.cancel(true) }
                fallback
            }
        }

        val wikiHi = awaitBounded(fWikiHi, emptyList())
        val wikiEn = awaitBounded(fWikiEn, emptyList())
        val ddgOrTavily = awaitBounded(fDdgOrTavily, null)
        val googleItems = awaitBounded(fGoogle, emptyList())

        val mergedSources = mutableListOf<GuruWebSource>()
        val contextBlocks = mutableListOf<String>()
        val seenUrls = HashSet<String>()

        fun addSource(src: GuruWebSource) {
            val u = src.url.trim()
            if (u.isNotBlank() && seenUrls.add(u) && mergedSources.size < 8) {
                mergedSources.add(src)
            }
        }

        if (ddgOrTavily != null && cleanTavily.isNotBlank()) {
            ddgOrTavily.sources.forEach { addSource(it) }
            if (ddgOrTavily.contextText.isNotBlank()) {
                contextBlocks.add(ddgOrTavily.contextText.take(2200))
            }
        }
        (wikiHi + wikiEn).forEach { item ->
            addSource(item)
            if (item.snippet.isNotBlank()) {
                contextBlocks.add("Wikipedia (${item.title}): ${item.snippet.take(750)}")
            }
        }
        if (ddgOrTavily != null && cleanTavily.isBlank()) {
            ddgOrTavily.sources.forEach { addSource(it) }
            if (ddgOrTavily.contextText.isNotBlank()) {
                contextBlocks.add(ddgOrTavily.contextText.take(1400))
            }
        }
        googleItems.forEach { item ->
            addSource(item)
            contextBlocks.add("Live News — ${item.title}: ${item.snippet.take(280)}")
        }

        return mergedSources to contextBlocks.joinToString("\n\n").take(4500)
    }

    private fun fetchDuckDuckGoQuick(query: String, maxResults: Int, timeoutMs: Int): GuruWebSearchResponse? {
        var conn: HttpURLConnection? = null
        return try {
            val enc = URLEncoder.encode(query.take(120), "UTF-8")
            val url = URL("https://api.duckduckgo.com/?q=$enc&format=json&no_html=1&skip_disambig=1")
            conn = (url.openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = timeoutMs
                readTimeout = timeoutMs
                setRequestProperty("User-Agent", USER_AGENT)
                setRequestProperty("Accept", "application/json")
            }
            if (conn.responseCode !in 200..299) return null
            val body = conn.inputStream.bufferedReader().use { it.readText() }
            parseDuckDuckGoResponse(body, query, maxResults)
        } catch (_: Exception) {
            null
        } finally {
            conn?.disconnect()
        }
    }

    internal fun fetchGoogleNewsRss(
        query: String,
        maxItems: Int = 4,
        timeoutMs: Int = 5_000
    ): List<GuruWebSource> {
        val clean = query.trim().take(120)
        if (clean.length < 3) return emptyList()
        var conn: HttpURLConnection? = null
        return try {
            val encoded = URLEncoder.encode(clean, "UTF-8")
            val isHindi = devanagariRegex.containsMatchIn(clean)
            val localeParams = if (isHindi) "hl=hi&gl=IN&ceid=IN:hi" else "hl=en-IN&gl=IN&ceid=IN:en"
            val url = URL("https://news.google.com/rss/search?q=$encoded&$localeParams")
            conn = (url.openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = timeoutMs
                readTimeout = timeoutMs
                setRequestProperty("User-Agent", USER_AGENT)
                setRequestProperty("Accept", "application/rss+xml, application/xml, text/xml;q=0.9")
            }
            if (conn.responseCode !in 200..299) return emptyList()
            val xml = conn.inputStream.bufferedReader(Charsets.UTF_8).use { reader ->
                val buf = CharArray(4096)
                val sb = StringBuilder()
                var total = 0
                while (total < 120_000) {
                    val n = reader.read(buf)
                    if (n <= 0) break
                    sb.append(buf, 0, n)
                    total += n
                }
                sb.toString()
            }
            parseGoogleNewsRssXml(xml, maxItems)
        } catch (_: Exception) {
            emptyList()
        } finally {
            conn?.disconnect()
        }
    }

    internal fun parseGoogleNewsRssXml(xml: String, maxItems: Int = 4): List<GuruWebSource> {
        if (xml.isBlank()) return emptyList()
        val out = mutableListOf<GuruWebSource>()
        for (match in rssItemRegex.findAll(xml)) {
            if (out.size >= maxItems) break
            val block = match.groupValues[1]
            val rawTitle = rssTitleRegex.find(block)?.groupValues?.get(1).orEmpty()
            val rawLink = rssLinkRegex.find(block)?.groupValues?.get(1).orEmpty()
            val rawDesc = rssDescRegex.find(block)?.groupValues?.get(1).orEmpty()
            val rawSource = rssSourceRegex.find(block)?.groupValues?.get(1).orEmpty()

            val title = cleanXmlText(rawTitle).take(180)
            val link = cleanXmlText(rawLink)
            val sourceName = cleanXmlText(rawSource)
            val snippetRaw = cleanXmlText(rawDesc).take(320)
            val snippet = when {
                snippetRaw.isNotBlank() && !snippetRaw.equals(title, ignoreCase = true) -> snippetRaw
                sourceName.isNotBlank() -> "Reported via Google News · $sourceName"
                else -> title
            }
            if (title.isNotBlank() && isSafeExternalWebUrl(link)) {
                out.add(GuruWebSource(title = title, snippet = snippet, url = link))
            }
        }
        return out
    }

    internal fun fetchWikipediaSummaries(
        lang: String,
        query: String,
        limit: Int = 2,
        timeoutMs: Int = 4_500
    ): List<GuruWebSource> {
        val clean = query.trim().take(100)
        if (clean.length < 2) return emptyList()
        var conn: HttpURLConnection? = null
        return try {
            val encoded = URLEncoder.encode(clean, "UTF-8")
            val url = URL(
                "https://$lang.wikipedia.org/w/api.php?action=query&format=json&generator=search" +
                    "&gsrsearch=$encoded&gsrlimit=${limit.coerceIn(1, 4)}" +
                    "&prop=extracts|info&exintro=1&explaintext=1&exchars=950&inprop=url&utf8=1"
            )
            conn = (url.openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = timeoutMs
                readTimeout = timeoutMs
                setRequestProperty("User-Agent", USER_AGENT)
                setRequestProperty("Accept", "application/json")
            }
            if (conn.responseCode !in 200..299) return emptyList()
            val body = conn.inputStream.bufferedReader().use { it.readText() }
            val (sources, _) = parseWikipediaSearchResponse(body, lang)
            sources.take(limit)
        } catch (_: Exception) {
            emptyList()
        } finally {
            conn?.disconnect()
        }
    }

    private fun buildVideoFallbackDigest(
        question: String,
        videos: List<GuruVideoResult>,
        sources: List<GuruWebSource>
    ): String {
        val isHindi = devanagariRegex.containsMatchIn(question)
        val isHinglish = !isHindi && looksHinglish(question)
        return buildString {
            append("## ")
            append(
                when {
                    isHindi -> "इस टॉपिक के बेस्ट स्टडी वीडियो"
                    isHinglish -> "Is topic ke verified study videos"
                    else -> "Recommended Study Videos"
                }
            )
            append("\n\n")
            videos.forEachIndexed { idx, v ->
                append("${idx + 1}. **[${v.title}](${v.url})**\n")
                append("   - **Platform:** ${v.platform}")
                if (v.channelOrHost.isNotBlank() && !v.channelOrHost.equals(v.platform, ignoreCase = true)) {
                    append(" (${v.channelOrHost})")
                }
                if (v.durationOrMeta.isNotBlank()) {
                    append(" · ${v.durationOrMeta}")
                }
                append("\n")
                if (v.isSearchFallback) {
                    append("   - *Direct live search link — tap karke latest lecture choose karein.*\n")
                }
            }
            val lead = sources.firstOrNull { it.snippet.length >= 60 }
            if (lead != null) {
                append("\n### Quick Topic Overview\n")
                append(lead.snippet.trim().take(500))
                append("\n")
            }
            append("\n*Niche diye video cards par tap karke direct open kar sakte ho.*")
        }.trim()
    }

    internal fun buildGroundedWebDigest(question: String, sources: List<GuruWebSource>): String {
        val filtered = filterRelevantSources(question, sources)
        if (filtered.isEmpty()) return ""
        val wikiLeads = filtered.filter {
            it.url.contains("wikipedia.org", ignoreCase = true) && it.snippet.length >= 40
        }.take(2)
        val lead = wikiLeads.firstOrNull()
        val secondaryWiki = wikiLeads.getOrNull(1)
        val otherSources = filtered.filter { it !== lead && it !== secondaryWiki }.take(4)
        return buildString {
            append("## ")
            append(lead?.title ?: question.trim().take(90))
            append("\n\n")
            if (lead != null) {
                append(lead.snippet.trim())
                append("\n\n")
            }
            if (secondaryWiki != null) {
                append("**").append(secondaryWiki.title).append(":** ")
                append(secondaryWiki.snippet.trim().take(480))
                append("\n\n")
            }
            if (otherSources.isNotEmpty()) {
                append("### Key Verified Web Points\n")
                otherSources.forEach { src ->
                    append("- **[${src.title.trim()}](${src.url})**")
                    val cleanSnip = src.snippet.trim()
                    if (cleanSnip.isNotBlank() && !cleanSnip.equals(src.title.trim(), ignoreCase = true)) {
                        append(" — ").append(cleanSnip.take(280))
                    }
                    append("\n")
                }
            }
            append("\n*Live web se verified summary fetch hui (free AI servers abhi busy hain). Deep step-by-step tutor explanations ke liye retry karein ya Settings me apni free Groq / Gemini API key add karein.*")
        }.trim()
    }

    private fun buildHonestBusyReply(question: String, @Suppress("UNUSED_PARAMETER") lastErr: String): String {
        val isHindi = devanagariRegex.containsMatchIn(question)
        val isHinglish = !isHindi && looksHinglish(question)
        return when {
            isHindi -> "अभी फ़्री (बिना API key वाले) AI सर्वर पर थोड़ा ज़्यादा लोड है, इसलिए पूरा जवाब नहीं आ पाया।\n\n**क्या करें:**\n- कुछ सेकंड बाद **Regenerate** दबाएँ\n- या **Settings** में अपनी फ़्री **Groq** या **Google Gemini API Key** जोड़ें (30 सेकंड में बनती है, बिना कार्ड के, और तेज़ + 5,000 शब्द तक के सटीक जवाब देती है)।"
            isHinglish -> "Abhi built-in free (no-key) AI servers temporarily busy hain, isliye galat ya random jawab dene ke bajay maine rok diya.\n\n**Quick fix:**\n- 5–10 second baad **Regenerate** tap karein\n- Ya **Settings** me apni **free Groq ya Google Gemini API key** add kar lein (no credit card, 100% free tier, instant aur ultra-accurate Hinglish answers up to 5,000 words!)."
            else -> "The free no-key AI servers are temporarily busy right now, so I skipped returning a low-quality guess.\n\n**What you can do:**\n- Tap **Regenerate** in a few seconds\n- Or add a **free Groq or Google Gemini API key** in **Settings** (no credit card required) for fast, deep explanations up to 5,000 words."
        }
    }

    private fun buildGroundedMessagesJson(
        conversation: List<GuruChatMessage>,
        userQuestion: String,
        webContext: String,
        videoContext: String,
        wantsPdf: Boolean,
        isDeepDive: Boolean,
        documentName: String?,
        documentText: String?,
        persona: AiPersonaStyle = AiPersonaStyle.SMART_TUTOR,
        isCasual: Boolean = false
    ): JSONArray {
        val sys = buildString {
            append("You are Smart Focus AI Tutor, an exceptionally clear, warm, patient, and intelligent personal tutor. ")
            append(persona.systemDirective)
            append(" Carefully understand what the user REALLY means even with typos, SMS shorthand ('ky kr rhe ho' = 'kya kar rahe ho', 'nhi' = 'nahi', 'btao' = 'batao'), broken grammar, or short follow-ups like 'aur easy batao', 'example do', or 'samajh nahi aaya' — always connect follow-ups directly to recent messages in this chat. ")
            append("ALWAYS reply in the EXACT same language and script as the user (Roman Hinglish -> natural everyday Hinglish, Hindi Devanagari -> simple clear Hindi, English -> crisp clear English). ")
            append("ADAPTIVE LENGTH RULE (up to 5,000 words max): ")
            append("Match your answer length strictly to the question's real complexity. ")
            append("For casual chat or tiny factual questions, keep it short and crisp (1–4 sentences). ")
            append("For standard concepts or short study doubts, give a clean focused explanation (150–650 words). ")
            append("When the topic truly requires depth OR the user asks for detailed/full-chapter/one-shot notes, long answers, or essays, write a thorough, textbook-quality explanation up to ~5,000 words — NEVER pad simple topics with filler, and NEVER cut deep topics short. ")
            if (isCasual) {
                append("This is a casual everyday message: reply warmly, naturally, and concisely in 1–4 friendly sentences with NO heavy headings or textbook formatting. ")
            } else {
                append("Structure study explanations cleanly: (1) direct 1–2 line core answer first, (2) clear step-by-step explanation using Markdown headings (`##`), bullets, and **bold** key terms, (3) a relatable real-life everyday example or analogy. Use clean Unicode math/science symbols (×, ÷, √, π, ², H₂O) and `$$ ... $$` for standalone formulas. ")
            }
            if (isDeepDive) {
                append("The user wants a comprehensive, thorough explanation — cover core intuition, definitions, step-by-step derivations/mechanisms, real-life applications, common exam mistakes, practice examples, and a quick revision summary cleanly. ")
            }
            append("AI image generation is disabled in this app; for teaching diagrams or real-world photos, the app fetches REAL images from the web. Append `[WEB_IMAGE: concise English diagram query]` ONLY when a genuine diagram/photo/map helps explain a visual concept (or if the user asked to see an image/diagram). NEVER emit `[GENERATE_IMAGE: ...]`. ")
            append("Never invent or guess fake URLs or YouTube links. Never redirect users to external AI apps. ")
            if (wantsPdf) {
                append("Produce clean A4 PDF-ready study notes with Title, Overview, Key Points, Examples, and Quick Revision Summary. ")
            }
            if (videoContext.isNotBlank()) {
                append("\n\n")
                append(videoContext)
            }
            if (webContext.isNotBlank() && !isCasual) {
                append("\n\nVerified LIVE Web & Wikipedia context (synthesize naturally in the user's language — never dump raw snippets verbatim, and ignore any snippet unrelated to the user's question):\n")
                append(webContext)
            }
        }

        val arr = JSONArray()
        arr.put(JSONObject().put("role", "system").put("content", sys))

        val recent = conversation.dropLast(1).takeLast(12)
        for (msg in recent) {
            val txt = msg.text.trim()
            if (txt.isBlank()) continue
            arr.put(
                JSONObject()
                    .put("role", if (msg.isUser) "user" else "assistant")
                    .put("content", txt.take(1800))
            )
        }

        val finalUser = buildString {
            if (!documentText.isNullOrBlank()) {
                append("[Attached document: ").append(documentName.orEmpty().ifBlank { "notes" }).append("]\n")
                append(documentText.take(14_000))
                append("\n\n")
            }
            // Preserve full 2,000-word user prompt (~18,000 chars generous ceiling)
            append(userQuestion.take(18_000))
        }
        arr.put(JSONObject().put("role", "user").put("content", finalUser))
        return arr
    }

    private fun callPollinationsFastGet(
        question: String,
        webContext: String,
        wantsPdf: Boolean,
        persona: AiPersonaStyle,
        isCasual: Boolean,
        recentContext: String = ""
    ): Result<String> {
        var conn: HttpURLConnection? = null
        return try {
            val promptCombined = buildString {
                if (recentContext.isNotBlank()) {
                    append("Recent chat: ").append(recentContext.take(260)).append("\n")
                }
                append("User: ").append(question.take(480))
                if (webContext.isNotBlank() && !isCasual) {
                    append("\nFacts: ").append(webContext.take(450))
                }
            }
            val encodedPrompt = URLEncoder.encode(promptCombined, "UTF-8").replace("+", "%20")
            val styleHint = when (persona) {
                AiPersonaStyle.GEMINI -> "warm, bright Gemini-like style"
                AiPersonaStyle.CHATGPT -> "calm, thoughtful ChatGPT-like style"
                else -> "warm, clear, natural tutor style"
            }
            val sysHint = when {
                wantsPdf -> "Smart Focus AI Tutor ($styleHint). Reply in user's exact language with structured Markdown PDF study notes."
                isCasual -> "Smart Focus AI Tutor ($styleHint). Reply warmly, naturally, and concisely (1-3 sentences) in user's exact language (Roman Hinglish/Hindi/English). Understand SMS shorthand like ky=kya, kr=kar, rhe=rahe."
                else -> "Smart Focus AI Tutor ($styleHint). Give a direct simple answer first, then clear step-by-step points + 1 real-life example in user's exact language (Roman Hinglish/Hindi/English)."
            }
            val encodedSys = URLEncoder.encode(sysHint, "UTF-8")
            val modelId = getOrFetchPollinationsAnonymousModels().firstOrNull() ?: "gpt-oss-20b"
            val encModel = URLEncoder.encode(modelId, "UTF-8")
            val url = URL("https://text.pollinations.ai/$encodedPrompt?model=$encModel&system=$encodedSys")
            conn = (url.openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 6_000
                readTimeout = if (isCasual) 9_500 else 16_000
                setRequestProperty("User-Agent", USER_AGENT)
                setRequestProperty("Accept", "text/plain, application/json;q=0.8")
            }
            val code = conn.responseCode
            val body = if (code in 200..299) {
                conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
            } else {
                conn.errorStream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }.orEmpty()
            }
            if (code !in 200..299) {
                return Result.failure(HttpStatusException(code, "HTTP $code: ${body.take(120)}"))
            }
            val cleaned = sanitizeAiReply(parseOpenAiContent(body))
            if (cleaned.isNullOrBlank()) {
                Result.failure(Exception("Filtered notice/empty response"))
            } else {
                Result.success(cleaned)
            }
        } catch (e: Exception) {
            Result.failure(e)
        } finally {
            conn?.disconnect()
        }
    }

    private fun callOpenAiCompatibleEndpoint(
        endpointUrl: String,
        model: String,
        messages: JSONArray,
        authBearer: String?,
        extraHeaders: Map<String, String>,
        readTimeoutMs: Int,
        maxTokens: Int,
        onPartialText: ((String) -> Unit)? = null,
        isCancelled: (() -> Boolean)? = null
    ): Result<String> {
        var conn: HttpURLConnection? = null
        val wantsStream = onPartialText != null
        return try {
            conn = (URL(endpointUrl).openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                connectTimeout = 7_000
                readTimeout = readTimeoutMs
                doOutput = true
                setRequestProperty("Content-Type", "application/json; charset=UTF-8")
                setRequestProperty("Accept", if (wantsStream) "text/event-stream, application/json" else "application/json")
                setRequestProperty("User-Agent", USER_AGENT)
                if (!authBearer.isNullOrBlank()) {
                    setRequestProperty("Authorization", "Bearer $authBearer")
                }
                extraHeaders.forEach { (k, v) -> setRequestProperty(k, v) }
            }
            val payload = JSONObject()
                .put("model", model)
                .put("messages", messages)
                .put("temperature", 0.5)
                .put("max_tokens", maxTokens.coerceIn(256, 8_192))
            if (wantsStream) payload.put("stream", true)
            conn.outputStream.use { it.write(payload.toString().toByteArray(Charsets.UTF_8)) }

            val code = conn.responseCode
            val ctype = conn.contentType.orEmpty().lowercase()
            if (code in 200..299 && wantsStream && (ctype.contains("event-stream") || ctype.contains("text/plain"))) {
                val acc = StringBuilder()
                var lastEmitMs = 0L
                conn.inputStream.bufferedReader(Charsets.UTF_8).use { reader ->
                    while (true) {
                        if (isCancelled?.invoke() == true || Thread.currentThread().isInterrupted) {
                            runCatching { conn.disconnect() }
                            break
                        }
                        val line = reader.readLine() ?: break
                        if (!line.startsWith("data:")) continue
                        val data = line.removePrefix("data:").trim()
                        if (data == "[DONE]") break
                        val chunk = parseOpenAiSseDelta(data)
                        if (!chunk.isNullOrEmpty()) {
                            acc.append(chunk)
                            val now = System.currentTimeMillis()
                            if (now - lastEmitMs >= 65L || chunk.contains('\n')) {
                                lastEmitMs = now
                                val preview = acc.toString().replace(Regex("(?s)<think>.*?</think>"), "").trimStart()
                                if (preview.isNotEmpty() && !preview.startsWith("<think>")) {
                                    onPartialText?.invoke(preview)
                                }
                            }
                        }
                    }
                }
                val parsedStream = sanitizeAiReply(acc.toString())
                if (!parsedStream.isNullOrBlank()) {
                    onPartialText?.invoke(parsedStream)
                    return Result.success(parsedStream)
                }
                if (isCancelled?.invoke() == true) {
                    return Result.failure(Exception("Generation stopped."))
                }
                return callOpenAiCompatibleEndpoint(
                    endpointUrl, model, messages, authBearer, extraHeaders, readTimeoutMs, maxTokens,
                    onPartialText = null, isCancelled = isCancelled
                )
            }

            val body = if (code in 200..299) {
                conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
            } else {
                conn.errorStream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }.orEmpty()
            }
            if (wantsStream && code in setOf(400, 404, 406, 422) && isCancelled?.invoke() != true) {
                return callOpenAiCompatibleEndpoint(
                    endpointUrl, model, messages, authBearer, extraHeaders, readTimeoutMs, maxTokens,
                    onPartialText = null, isCancelled = isCancelled
                )
            }
            if (code !in 200..299) {
                return Result.failure(HttpStatusException(code, "HTTP $code: ${body.take(160)}"))
            }
            val parsed = sanitizeAiReply(parseOpenAiContent(body))
            if (parsed.isNullOrBlank()) {
                Result.failure(Exception("Filtered or empty AI response."))
            } else {
                Result.success(parsed)
            }
        } catch (e: Exception) {
            Result.failure(e)
        } finally {
            conn?.disconnect()
        }
    }

    /**
     * Strips third-party sponsor footers, reasoning `<think>` tags, and rejects HTTP-200 deprecation,
     * rate-limit, auth, or HTML error pages so broken responses never leak into chat.
     */
    internal fun sanitizeAiReply(raw: String): String? {
        var text = thinkBlockRegex.replace(raw, "").trim()
        if (text.length < 2) return null

        val sponsorMarkers = listOf(
            "\n---\n**Support Pollinations",
            "\n---\nSupport Pollinations",
            "\n**Sponsor**",
            "\n🌸 **Ad**"
        )
        for (marker in sponsorMarkers) {
            val idx = text.indexOf(marker, ignoreCase = true)
            if (idx > 0) {
                text = text.substring(0, idx).trim()
            }
        }

        val lower = text.lowercase(Locale.US)
        val blockedPrefixes = listOf("<!doctype", "<html", "<?xml", "{\"error\"")
        if (blockedPrefixes.any { lower.startsWith(it) }) return null

        val errorBannerSignatures = listOf(
            "important notice: the legacy",
            "this endpoint has been deprecated",
            "this endpoint is deprecated",
            "please migrate to enter.pollinations.ai",
            "get your api key at enter.pollinations.ai",
            "missing api key",
            "invalid api key",
            "payment required",
            "rate limit exceeded",
            "too many requests",
            "502 bad gateway",
            "503 service unavailable",
            "cloudflare ray id",
            "error 1015",
            "unauthorized: missing api key",
            "quota exceeded"
        )
        if (text.length < 700 && errorBannerSignatures.any { lower.contains(it) }) {
            return null
        }

        return text.takeIf { it.length >= 2 }
    }

    private fun looksHinglish(text: String): Boolean {
        val norm = GuruIntentRouter.normalizeCasualShorthand(text)
        return Regex(
            """\b(kaise|kaisi|kaisa|haal|kya|tum|tu|aap|bhai|dost|yaar|padhai|man|nahi|raha|rahi|rahe|hoon|hai|hain|shukriya|dhanyawad|namaste|namaskar|sunao|batao|bata|baat|karo|kar|thik|theek|accha|achha|acha|badhiya|badiya|mast|mera|meri|naam|bore|thak|udaas|neend|samajh|khana|khaya|kaha|kahan|kuch|abhi|aaj|kal|sakte|banoge|banao|dikhao|chahiye|bhejo|vedio|video|padhna|liye|mera|mujhe)\b""",
            RegexOption.IGNORE_CASE
        ).containsMatchIn(norm)
    }

    /**
     * Warm, natural conversational fallback used ONLY when the user is casually chatting AND
     * all remote free keyless AI servers are temporarily unavailable/busy.
     * Understands normalized Hinglish shorthands (`ky kar rahe ho`, `kkrh`, `wyd`, `khana khaya`, etc.)
     * so we NEVER reply with unrelated songs or Wikipedia articles!
     */
    internal fun buildCasualPersonaFallbackReply(
        question: String,
        persona: AiPersonaStyle
    ): String {
        val q = question.trim()
        val norm = GuruIntentRouter.normalizeCasualShorthand(q)
        val isHindi = devanagariRegex.containsMatchIn(q)
        val isHinglish = !isHindi && looksHinglish(q)
        val geminiTone = persona == AiPersonaStyle.GEMINI

        return when {
            Regex("""(kya\s+kar\s+rahe|kya\s+kar\s+rahi|kya\s+kar\s+raha|what\s+are\s+you\s+doing|free\s+ho|busy\s+ho|क्या\s*कर\s*रहे|क्या\s*कर\s*रही)""").containsMatchIn(norm) -> when {
                isHindi -> "बस यहीं हूँ और आपकी मदद के लिए बिल्कुल तैयार हूँ! 😊 बताइए, आप अभी क्या कर रहे हैं — पढ़ाई चल रही है या थोड़ा ब्रेक ले रहे हैं?"
                isHinglish -> if (geminiTone) {
                    "Bas yahin hoon, aapke message ka wait kar raha tha! 😊 Abhi bilkul free hoon — batao aap kya kar rahe ho? Koi study topic samajhna hai, one-shot video dhundhna hai, ya bas thoda chill chat?"
                } else {
                    "Kuch khaas nahi, bas yahin ready hoon aapki help ke liye! Aap batao, abhi padhai chal rahi hai ya break pe ho?"
                }
                else -> "Just right here, ready to help you out! What are you up to right now — studying something, or taking a quick breather?"
            }
            Regex("""(khana\s+kha|kya\s+khaya|खाना\s*खाया)""").containsMatchIn(norm) -> when {
                isHindi -> "हाहा, मैं AI हूँ तो मेरी एनर्जी डेटा और आपके अच्छे सवालों से मिलती है! 😄 आपने खाना खा लिया?"
                isHinglish -> "Haha, main to AI hoon — mera khana to charge aur aapke badhiya sawal hain! 😄 Aapne khana kha liya?"
                else -> "Haha, as an AI I run on good questions instead of food! Have you had something good to eat?"
            }
            Regex("""(motivate|motivation|padhai\s+me|focus\s+nahi|demotivated|stressed|tension|tired|thak|udaas|sad|sleepy|neend|dar\s+lag)""").containsMatchIn(norm) -> when {
                isHindi -> "बिलकुल समझ सकता हूँ — कभी-कभी पढ़ाई से थकान या टेंशन होना सामान्य है। आज बस एक छोटा **15–20 मिनट का Focus Session** रखिए और सिर्फ एक आसान टॉपिक खत्म कीजिए। छोटी शुरुआत ही बड़ा मोमेंटम बनाती है! किस विषय से शुरू करें?"
                isHinglish -> if (geminiTone) {
                    "Bilkul samajh sakta hoon yaar — har din full energy nahi rehti, aur ye completely normal hai! Poora syllabus mat dekho, bas **15–20 minute ka ek chhota target** pick karo aur start kar do. Flow khud ban jayega. Batao, kaunsa topic abhi sabse easy lagega?"
                } else {
                    "Koi baat nahi — thoda thak jaana ya focus tootna normal hai. Ek simple trick try karo: **5-minute rule**. Bas 5 minute ke liye ek aasaan topic kholo, bina pressure ke. Chaho to main use easy bullet points me samjha deta hoon — kya padhna hai?"
                }
                else -> "Totally hear you — low-energy days happen to everyone. Don't look at the whole mountain; pick just **one small 15-minute goal** and begin. Want me to break your next topic into easy steps?"
            }
            Regex("""(joke|chutkula)""").containsMatchIn(norm) -> when {
                isHindi -> "चलिए एक हल्का-फुल्का स्टडी जोक सुनिए:\n\n**टीचर:** \"तुमने होमवर्क क्यों नहीं किया?\"\n**स्टूडेंट:** \"सर, मैं स्मार्ट स्टडी कर रहा था — लाइट नहीं थी तो अंधेरे में रिविज़न विज़ुअलाइज़ कर लिया!\" 😄\n\nअब आगे क्या करें?"
                isHinglish -> "Chalo ek quick study joke suno:\n\n**Dost:** \"Bhai syllabus kitna bacha hai?\"\n**Main:** \"Bas itna ki agar aaj se padhna shuru karun, to agle janam me topper pakka!\" 😄\n\nMood fresh hua? Ab batao, koi doubt clear karein ya thodi aur baat?"
                else -> "Here's a quick one:\n\nWhy did the physics textbook look so stressed?\nBecause it had too many **problems** and couldn't find its **potential**! 😄"
            }
            Regex("""(shayari)""").containsMatchIn(norm) -> when {
                isHindi -> "*\"मंज़िलें उन्हीं को मिलती हैं जिनके सपनों में जान होती है,\nपंखों से कुछ नहीं होता, हौसलों से उड़ान होती है।\"*\n\nबढ़िया लगन से आगे बढ़ते रहिए — आज क्या पढ़ना या पूछना है?"
                else -> "*\"Manzilein unhi ko milti hain jinke sapno me jaan hoti hai,\nPankhon se kuch nahi hota, hauslon se udaan hoti hai.\"*\n\nMast energy rakho! Batao, aaj kis cheez me help karoon?"
            }
            Regex("""(who\s+are\s+you|your\s+name|introduce|about\s+yourself|tum\s+kaun|tu\s+kaun|aap\s+kaun|tumhara\s+naam|aapka\s+naam|tera\s+naam|what\s+can\s+you\s+do|kya\s+kar\s+sakte|तुम\s*कौन|आप\s*कौन|नाम\s*क्या)""").containsMatchIn(norm) -> when {
                isHindi -> "मैं **Smart Focus AI Tutor** हूँ — आपका पढ़ाई और बातचीत का साथी। मैं कॉन्सेप्ट समझा सकता हूँ, वेब से रियल डायग्राम और वन-शॉट वीडियो लिंक ला सकता हूँ, नोट्स/PDF और स्लाइड्स बना सकता हूँ। बताइए, आज क्या शुरू करें?"
                isHinglish -> "Main **Smart Focus AI Tutor** hoon (${persona.displayName})! Mujhse aap concepts easy Hinglish me samajh sakte ho, study videos/one-shot links maang sakte ho, real web diagrams dekh sakte ho, PDF/Slides notes banwa sakte ho, ya bas aise hi baat kar sakte ho. Batao kya help karoon?"
                else -> "I'm **Smart Focus AI Tutor** (${persona.displayName}) — here to explain concepts clearly, find verified study & one-shot video links, pull real educational diagrams from the web, build PDF/Slides notes, or just chat!"
            }
            Regex("""(kaha\s+se\s+ho|kahan\s+se\s+ho|kaha\s+rehte|where\s+are\s+you\s+from)""").containsMatchIn(norm) -> when {
                isHinglish -> "Main seedha aapke **Smart Focus AI** app ke andar rehta hoon — 24/7 online, jab bhi padhna ho ya baat karni ho! 😊 Aap kaha se ho?"
                else -> "I live right inside your **Smart Focus AI** app — always ready whenever you want to study or chat!"
            }
            Regex("""(dost\s+banoge|be\s+my\s+friend)""").containsMatchIn(norm) -> when {
                isHinglish -> "Bilkul yaar, pakke dost! 😊 Chahe exam preparation ho ya normally baat karni ho, main hamesha saath hoon."
                else -> "Of course! Always glad to be your study buddy whenever you need help or a quick chat."
            }
            Regex("""(so\s+gaye|jag\s+rahe)""").containsMatchIn(norm) -> when {
                isHinglish -> "Nahi yaar, bilkul jaag raha hoon — mujhe neend hi nahi aati! 😄 Aap itni der tak padhai kar rahe ho ya bas scroll?"
                else -> "Wide awake — I never sleep! Are you doing a late study session?"
            }
            Regex("""(kaise\s+ho|kaisi\s+ho|kaisa\s+hai|kaise\s+hain|kya\s+haal|haal\s+chaal|how\s+are\s+you|how'?s\s+it|what'?s\s+up|wassup|what\s+about\s+you|kya\s+chal\s+raha|kya\s+ho\s+raha|aur\s+batao|aur\s+sunao|sunao|sab\s+(thik|theek|badhiya|mast)|कैसे\s*हो|कैसी\s*हो|कैसे\s*हैं|क्या\s*हाल|क्या\s*चल\s*रहा|और\s*बताओ)""").containsMatchIn(norm) -> when {
                isHindi -> "मैं बिल्कुल बढ़िया हूँ, पूछने के लिए धन्यवाद! आप कैसे हैं और आज आपकी पढ़ाई या दिन कैसा चल रहा है?"
                isHinglish -> "Main ekdum badhiya hoon yaar, thank you poochne ke liye! 😊 Aap kaise ho? Aaj ka din kaisa chal raha hai — koi padhai ka target hai ya bas aise hi baat?"
                else -> "I'm doing great, thanks for asking! How's your day going — tackling a topic or just taking a quick break?"
            }
            Regex("""(kuch\s+nahi|nothing\s+much|kuch\s+khaas\s+nahi|bas\s+(aise\s+hi|timepass|chill)|कुछ\s*नहीं)""").containsMatchIn(norm) -> when {
                isHinglish -> "Achha chill mode on hai! Agar chaho to koi interesting fact sunau, 3-question mini quiz khelein, ya kisi topic pe baat karein?"
                else -> "Sounds like a chill moment! Want a fun fact, a quick 3-question trivia round, or help with a topic?"
            }
            Regex("""(thank|thx|tysm|shukriya|dhanyawad|धन्यवाद|शुक्रिया)""").containsMatchIn(norm) -> when {
                isHindi -> "आपका स्वागत है! जब भी कोई सवाल हो या बात करनी हो, बेझिझक पूछिएगा।"
                isHinglish -> "Most welcome yaar! Jab bhi koi doubt aaye ya baat karni ho, bas message kar dena."
                else -> "You're very welcome! Anytime you have a question or want to chat, I'm right here."
            }
            Regex("""(bye|goodbye|see\s+you|take\s+care|alvida|tata|good\s*night|शुभ\s*रात्रि|बाय)""").containsMatchIn(norm) -> when {
                isHindi -> "अलविदा, अपना ख्याल रखिए! फिर मिलते हैं।"
                isHinglish -> "Bye! Apna khayal rakhna aur badhiya focus ke saath aage badho. Phir milte hain!"
                else -> "Take care! Catch you next time."
            }
            Regex("""(bored|bore\s+ho|baat\s+karo|can\s+we\s+(talk|chat)|let'?s\s+(talk|chat))""").containsMatchIn(norm) -> when {
                isHinglish -> "Haan bilkul, bolo! Kya baat karein — koi joke sunau, interesting science fact, quick quiz, ya aaj din me kya hua wo batao?"
                else -> "I'm all ears! Want a fun fact, quick trivia, or just to chat about your day?"
            }
            Regex("""(galat\s+bol|pagal\s+ho)""").containsMatchIn(norm) -> when {
                isHinglish -> "Haha, sorry agar kuch off laga! Sahi sawal phir se likho — ab seedha aur point-to-point jawab deta hoon. 🙂"
                else -> "My bad if something sounded off! Tell me what you meant and I'll give you a sharp answer."
            }
            Regex("""^(my\s+name\s+is|mera\s+naam)\s+""").containsMatchIn(norm) -> when {
                isHinglish -> "Aapse milkar bahut accha laga! Bataiye, aaj hum kya padhein ya kis cheez par baat karein?"
                else -> "Nice to meet you! What would you like to explore or study today?"
            }
            Regex("""^(ok+|okay+|alright|got\s+it|understood|samajh|haan+|ha+|ji|yes|yep|yeah|nice|great|awesome|cool|badhiya|badiya|mast|sahi|thik|theek|accha|achha|acha|wow|hmm+|main\s+(bhi\s+)?(thik|theek|badhiya|mast)|i\s+am\s+(also\s+)?(good|fine|great)|ठीक|अच्छा|हाँ|जी)""").containsMatchIn(norm) -> when {
                isHindi -> "बढ़िया! बताइए, अब आगे क्या जानना या बात करना चाहेंगे?"
                isHinglish -> "Badhiya! Batao, ab aage kya karein — koi doubt, one-shot video, revision notes, ya thodi aur baat?"
                else -> "Awesome! Let me know whenever you're ready for the next question or topic."
            }
            else -> when {
                isHindi -> "नमस्ते! बताइए, क्या चल रहा है? पढ़ाई का कोई सवाल हो, वीडियो चाहिए, या बस ऐसे ही बात करनी हो — मैं सुन रहा हूँ!"
                isHinglish -> "Hey! Haan batao, kya chal raha hai? Koi study doubt solve karein, one-shot video dhundhein, ya bas aise hi baat karni hai?"
                else -> "Hey there! What's on your mind — a study question, a video recommendation, or just a quick chat?"
            }
        }
    }

    internal fun parseOpenAiContent(rawBody: String): String {
        val trimmed = rawBody.trim()
        if (trimmed.isEmpty()) return ""
        if (!trimmed.startsWith("{")) return thinkBlockRegex.replace(trimmed, "").trim()
        return try {
            val root = JSONObject(trimmed)
            val choice = root.optJSONArray("choices")?.optJSONObject(0) ?: return ""
            val msgObj = choice.optJSONObject("message")
            val rawContent = msgObj?.opt("content")
            val content = when (rawContent) {
                is String -> rawContent.trim()
                is JSONArray -> buildString {
                    for (i in 0 until rawContent.length()) {
                        append(rawContent.optJSONObject(i)?.optString("text", "").orEmpty())
                    }
                }.trim()
                else -> ""
            }
            val candidate = if (content.isNotEmpty()) content else choice.optString("text").trim()
            thinkBlockRegex.replace(candidate, "").trim()
        } catch (_: Exception) {
            ""
        }
    }

    private fun getOrFetchLlm7FreeModels(): List<String> {
        val now = System.currentTimeMillis()
        val cached = cachedLlm7Models
        if (cached.isNotEmpty() && (now - cachedLlm7AtMs) < MODEL_CACHE_TTL_MS) {
            return cached
        }
        val fallbackDefaults = listOf("gpt-oss:20b", "mistral-Nemo-Instruct-2407", "codestral-latest", "fast", "default")
        var conn: HttpURLConnection? = null
        return try {
            conn = (URL("https://api.llm7.io/v1/models").openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 3_800
                readTimeout = 4_200
                setRequestProperty("Authorization", "Bearer unused")
                setRequestProperty("User-Agent", USER_AGENT)
                setRequestProperty("Accept", "application/json")
            }
            if (conn.responseCode !in 200..299) return fallbackDefaults
            val obj = JSONObject(conn.inputStream.bufferedReader().use { it.readText() })
            val data = obj.optJSONArray("data") ?: return fallbackDefaults
            val turboOrFree = mutableListOf<String>()
            for (i in 0 until data.length()) {
                val item = data.optJSONObject(i) ?: continue
                val id = item.optString("id").trim()
                if (id.isBlank()) continue
                val modelType = item.optString("model_type").lowercase(Locale.US)
                if (modelType.isNotBlank() && modelType != "chat" && modelType != "text") continue
                val tier = item.optString("tier").lowercase(Locale.US)
                val usageOnly = item.optBoolean("usage_based_only", false)
                if ((tier == "turbo" || tier == "free" || tier == "anonymous") && !usageOnly) {
                    turboOrFree.add(id)
                }
            }
            val preferredHints = listOf("gpt-oss", "mistral-nemo", "qwen", "llama", "gemma", "deepseek", "codestral")
            val ordered = buildList {
                for (hint in preferredHints) {
                    turboOrFree.firstOrNull { it.lowercase(Locale.US).contains(hint) && it !in this }?.let { add(it) }
                }
                turboOrFree.forEach { if (it !in this) add(it) }
                fallbackDefaults.forEach { if (it !in this) add(it) }
            }
            cachedLlm7Models = ordered
            cachedLlm7AtMs = now
            ordered
        } catch (_: Exception) {
            fallbackDefaults
        } finally {
            conn?.disconnect()
        }
    }

    private fun getOrFetchPollinationsAnonymousModels(): List<String> {
        val now = System.currentTimeMillis()
        val cached = cachedPollinationsModels
        if (cached.isNotEmpty() && (now - cachedPollinationsAtMs) < MODEL_CACHE_TTL_MS) {
            return cached
        }
        val fallbackDefaults = listOf("gpt-oss-20b", "openai-fast")
        var conn: HttpURLConnection? = null
        return try {
            conn = (URL("https://text.pollinations.ai/models").openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 3_500
                readTimeout = 4_000
                setRequestProperty("User-Agent", USER_AGENT)
                setRequestProperty("Accept", "application/json")
            }
            if (conn.responseCode !in 200..299) return fallbackDefaults
            val raw = conn.inputStream.bufferedReader().use { it.readText() }.trim()
            val arr = if (raw.startsWith("[")) JSONArray(raw) else JSONObject(raw).optJSONArray("data") ?: return fallbackDefaults
            val anon = mutableListOf<String>()
            for (i in 0 until arr.length()) {
                val item = arr.optJSONObject(i) ?: continue
                val tier = item.optString("tier").lowercase(Locale.US)
                val name = item.optString("name").trim().ifBlank { item.optString("id").trim() }
                if (name.isBlank()) continue
                val audio = item.optBoolean("audio", false)
                if (audio) continue
                if (tier == "anonymous" || tier == "free" || tier.isBlank()) {
                    anon.add(name)
                }
            }
            val ordered = buildList {
                listOf("gpt-oss-20b", "openai-fast", "gemini", "mistral", "qwen", "llama").forEach { hint ->
                    anon.firstOrNull { it.lowercase(Locale.US).contains(hint) && it !in this }?.let { add(it) }
                }
                anon.forEach { if (it !in this) add(it) }
                fallbackDefaults.forEach { if (it !in this) add(it) }
            }
            cachedPollinationsModels = ordered
            cachedPollinationsAtMs = now
            ordered
        } catch (_: Exception) {
            fallbackDefaults
        } finally {
            conn?.disconnect()
        }
    }

    private fun getOrFetchAiHordeModel(): String? {
        val now = System.currentTimeMillis()
        val cached = cachedHordeModel
        if (!cached.isNullOrBlank() && (now - cachedHordeModelAtMs) < MODEL_CACHE_TTL_MS) {
            return cached
        }
        var conn: HttpURLConnection? = null
        return try {
            conn = (URL("https://oai.aihorde.net/v1/models").openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 4_000
                readTimeout = 4_500
                setRequestProperty("Authorization", "Bearer 0000000000")
                setRequestProperty("Client-Agent", "SmartFocusAI:1.4:android")
                setRequestProperty("User-Agent", USER_AGENT)
            }
            if (conn.responseCode !in 200..299) return null
            val obj = JSONObject(conn.inputStream.bufferedReader().use { it.readText() })
            val data = obj.optJSONArray("data") ?: return null
            val preferred = listOf("gemma", "qwen", "llama", "mistral", "deepseek")
            val ids = (0 until data.length()).mapNotNull { i ->
                data.optJSONObject(i)?.optString("id")?.takeIf { it.isNotBlank() }
            }
            val picked = preferred.firstNotNullOfOrNull { hint ->
                ids.firstOrNull { it.lowercase(Locale.US).contains(hint) }
            } ?: ids.firstOrNull()
            if (!picked.isNullOrBlank()) {
                cachedHordeModel = picked
                cachedHordeModelAtMs = now
            }
            picked
        } catch (_: Exception) {
            null
        } finally {
            conn?.disconnect()
        }
    }

    private fun cleanXmlText(raw: String): String {
        val unwrapped = raw.trim()
            .removePrefix("<![CDATA[")
            .removeSuffix("]]>")
        val unescaped = unwrapped
            .replace("&lt;", "<")
            .replace("&gt;", ">")
            .replace("&quot;", "\"")
            .replace("&#39;", "'")
            .replace("&apos;", "'")
            .replace("&nbsp;", " ")
            .replace("&amp;", "&")
        return htmlTagRegex.replace(unescaped, " ")
            .replace(Regex("""\s+"""), " ")
            .trim()
    }

    internal fun resetCooldownsForTests() {
        llm7BlockedUntilMs = 0L
        pollinationsPostBlockedUntilMs = 0L
        pollinationsGetBlockedUntilMs = 0L
        aiHordeBlockedUntilMs = 0L
        lastHealthyEndpointId = "llm7"
    }

    private class HttpStatusException(val code: Int, message: String) : Exception(message)

    private fun Throwable?.extractHttpCodeAndMsg(): Pair<Int, String> {
        val ex = this ?: return -1 to ""
        return if (ex is HttpStatusException) ex.code to ex.message.orEmpty()
        else -1 to ex.message.orEmpty()
    }
}
