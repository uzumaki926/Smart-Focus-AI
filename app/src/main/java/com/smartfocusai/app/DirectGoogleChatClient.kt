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
import java.util.concurrent.ExecutorCompletionService
import java.util.concurrent.Executors
import java.util.concurrent.Future
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean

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
        subtitle = "Instant in-app answers + live Google grounding — zero API key required"
    ),
    API_WITH_DIRECT_FALLBACK(
        id = "api_auto",
        label = "Saved API Key + Free Backup",
        subtitle = "Uses your Groq / OpenRouter / Gemini key first; falls back to free in-app AI on limit"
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
            // Migrate any legacy saved "phone_ai" preference cleanly to in-app direct mode.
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
    private const val KEY_MULTI_AI_RACE = "multi_ai_race_enabled"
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

    fun isMultiAiRaceEnabled(context: Context): Boolean =
        prefs(context).getBoolean(KEY_MULTI_AI_RACE, true)

    fun setMultiAiRaceEnabled(context: Context, enabled: Boolean) {
        prefs(context).edit().putBoolean(KEY_MULTI_AI_RACE, enabled).apply()
    }

    fun getSelectedPersona(context: Context): AiPersonaStyle {
        val raw = prefs(context).getString(KEY_PERSONA_STYLE, null)
        return AiPersonaStyle.entries.firstOrNull { it.id == raw } ?: AiPersonaStyle.AUTO_BALANCED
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
    GEMINI(
        id = "gemini",
        displayName = "Gemini",
        systemDirective = "Adopt Google Gemini's warm, bright, natural, curious, and sharp conversational personality. For casual chats, sound like a genuinely helpful, friendly human companion. For study questions, explain cleanly with intuitive examples, crisp bullet points, and an optional helpful follow-up question."
    ),
    CHATGPT(
        id = "chatgpt",
        displayName = "ChatGPT",
        systemDirective = "Adopt ChatGPT's calm, articulate, deeply helpful, and structured conversational personality. For casual chats, reply naturally, empathetically, and thoughtfully without sounding stiff or robotic. For study questions, walk through ideas clearly step-by-step with bold key takeaways."
    ),
    GOOGLE_DIRECT(
        id = "google_direct",
        displayName = "Google Direct",
        systemDirective = "Adopt a crisp, accurate, Google-grounded assistant personality paired with Gemini/ChatGPT's warm conversational flow. For casual everyday chat, talk naturally like a supportive smart friend. For factual/study topics, prioritize accuracy, clarity, and clean Markdown structure."
    ),
    AUTO_BALANCED(
        id = "auto_balanced",
        displayName = "Multi-AI Race",
        systemDirective = "Blend Gemini's warm approachable tone with ChatGPT's clear structured reasoning. For casual conversation, chat naturally and warmly without textbook headers. For study or factual doubts, give sharp, well-organized, accurate answers."
    )
}

data class DirectGoogleChatResult(
    val replyText: String,
    val sources: List<GuruWebSource>,
    val engineLabel: String,
    val usedWebDigestOnly: Boolean = false,
    val latencyMs: Long = 0L,
    val racedEnginesCount: Int = 1
)

/**
 * Fast, 100% in-app Direct Google & Parallel Multi-AI Race chat engine.
 *
 * Zero external app opens, zero overlay interruptions, zero API-key limit burn:
 * 1. **Parallel Live Web Grounding** (capped at ~3.2s wall time): simultaneously fetches
 *    Google News RSS (EN-IN / HI), single-call Wikipedia extracts (EN + HI), and
 *    DuckDuckGo Instant Answers (or optional Tavily if the user saved a key).
 * 2. **First-Fastest Multi-AI Race**: fires all ready keyless AI endpoints simultaneously via
 *    [ExecutorCompletionService] (`text.pollinations.ai/openai`, `text.pollinations.ai/{prompt}`
 *    fast GET, `gen.pollinations.ai/v1/chat/completions`, and cached AI Horde OpenAI-compat).
 *    The VERY FIRST valid response wins immediately and cancels slower losing calls.
 * 3. **Bounded Latency Guarantee**: if every keyless LLM is cooling down or slow beyond the
 *    race budget (~11.5s when web facts exist), immediately returns a crisp, readable Markdown
 *    answer directly from live Google & Wikipedia results instead of making the user wait 60s+.
 */
object DirectGoogleChatClient {

    private const val USER_AGENT = "SmartFocusAI/1.3 (Android Study Tutor)"
    private const val WEB_GATHER_TIMEOUT_MS = 3_200L
    private const val AI_RACE_BUDGET_WITH_WEB_MS = 11_500L
    private const val AI_RACE_BUDGET_NO_WEB_MS = 17_000L

    private const val POLLINATIONS_CLASSIC_COOLDOWN_MS = 46_000L
    private const val POLLINATIONS_GET_COOLDOWN_MS = 46_000L
    private const val POLLINATIONS_UNIFIED_COOLDOWN_MS = 45_000L
    private const val AI_HORDE_COOLDOWN_MS = 30_000L
    private const val HORDE_MODEL_CACHE_TTL_MS = 15L * 60L * 1000L

    @Volatile
    private var pollinationsClassicBlockedUntilMs: Long = 0L

    @Volatile
    private var pollinationsGetBlockedUntilMs: Long = 0L

    @Volatile
    private var pollinationsUnifiedBlockedUntilMs: Long = 0L

    @Volatile
    private var aiHordeBlockedUntilMs: Long = 0L

    @Volatile
    private var cachedHordeModel: String? = null

    @Volatile
    private var cachedHordeModelAtMs: Long = 0L

    @Volatile
    var lastWinnerLabel: String = ""
        private set

    @Volatile
    var lastLatencyMs: Long = 0L
        private set

    private val sharedPool = Executors.newCachedThreadPool { r ->
        Thread(r, "SmartFocus-DirectAI").apply { isDaemon = true }
    }

    private val rssItemRegex = Regex("""<item\b[^>]*>(.*?)</item>""", setOf(RegexOption.DOT_MATCHES_ALL, RegexOption.IGNORE_CASE))
    private val rssTitleRegex = Regex("""<title\b[^>]*>(.*?)</title>""", setOf(RegexOption.DOT_MATCHES_ALL, RegexOption.IGNORE_CASE))
    private val rssLinkRegex = Regex("""<link\b[^>]*>(.*?)</link>""", setOf(RegexOption.DOT_MATCHES_ALL, RegexOption.IGNORE_CASE))
    private val rssDescRegex = Regex("""<description\b[^>]*>(.*?)</description>""", setOf(RegexOption.DOT_MATCHES_ALL, RegexOption.IGNORE_CASE))
    private val rssSourceRegex = Regex("""<source\b[^>]*>(.*?)</source>""", setOf(RegexOption.DOT_MATCHES_ALL, RegexOption.IGNORE_CASE))
    private val htmlTagRegex = Regex("""<[^>]+>""")
    private val devanagariRegex = Regex("""[\u0900-\u097F]""")

    fun resolvePersonaFromPackage(packageName: String?, displayName: String? = null): AiPersonaStyle {
        val pkg = packageName.orEmpty().lowercase(Locale.US)
        val name = displayName.orEmpty().lowercase(Locale.US)
        return when {
            pkg == "gemini" || pkg == "com.google.android.apps.bard" || name.contains("gemini") -> AiPersonaStyle.GEMINI
            pkg == "chatgpt" || pkg == "com.openai.chatgpt" || name.contains("chatgpt") || name.contains("openai") -> AiPersonaStyle.CHATGPT
            pkg == "google" || pkg == "google_direct" || pkg == "com.google.android.googlequicksearchbox" || name == "google" || name.contains("google direct") -> AiPersonaStyle.GOOGLE_DIRECT
            else -> AiPersonaStyle.AUTO_BALANCED
        }
    }

    fun answer(
        conversation: List<GuruChatMessage>,
        userQuestion: String,
        tavilyApiKey: String = "",
        runLiveSearch: Boolean = true,
        wantsPdf: Boolean = false,
        documentName: String? = null,
        documentText: String? = null,
        raceParallel: Boolean = true,
        persona: AiPersonaStyle = AiPersonaStyle.GOOGLE_DIRECT,
        customEngineLabel: String? = null
    ): Result<DirectGoogleChatResult> {
        val startedMs = System.currentTimeMillis()
        val cleanQuestion = userQuestion.trim()
        if (cleanQuestion.isBlank()) {
            return Result.failure(Exception("Please type a question."))
        }

        val isCasual = documentText.isNullOrBlank() && GuruIntentRouter.isCasualConversation(cleanQuestion)
        val resolvedLabel = customEngineLabel?.takeIf { it.isNotBlank() } ?: when (persona) {
            AiPersonaStyle.GEMINI -> "Gemini Style · In-App"
            AiPersonaStyle.CHATGPT -> "ChatGPT Style · In-App"
            AiPersonaStyle.GOOGLE_DIRECT -> "Google Direct"
            AiPersonaStyle.AUTO_BALANCED -> if (raceParallel) "Multi-AI Race" else "Google Direct"
        }

        // 1. PARALLEL live Google + Wikipedia + DDG/Tavily grounding (skipped for casual chat so we never pull random news!)
        val effectiveLiveSearch = runLiveSearch && !isCasual
        val (mergedSources, combinedWebContext) = if (effectiveLiveSearch) {
            gatherWebContextParallel(cleanQuestion, tavilyApiKey)
        } else {
            emptyList<GuruWebSource>() to ""
        }

        val messagesJson = buildGroundedMessagesJson(
            conversation = conversation,
            userQuestion = cleanQuestion,
            webContext = combinedWebContext,
            wantsPdf = wantsPdf,
            documentName = documentName,
            documentText = documentText,
            persona = persona,
            isCasual = isCasual
        )

        // 2. Build candidate keyless AI tasks (single strict model label when single AI selected!)
        val now = System.currentTimeMillis()
        val hasSources = mergedSources.isNotEmpty()
        val candidates = mutableListOf<Pair<String, (AtomicBoolean) -> Result<String>>>()

        if (now >= pollinationsClassicBlockedUntilMs) {
            candidates.add(
                resolvedLabel to { cancelled ->
                    val res = callOpenAiCompatibleEndpoint(
                        endpointUrl = "https://text.pollinations.ai/openai",
                        model = "openai",
                        messages = messagesJson,
                        authBearer = null,
                        extraHeaders = emptyMap(),
                        readTimeoutMs = if (isCasual) 8_000 else 14_000,
                        cancelled = cancelled
                    )
                    if (res.isFailure) {
                        val (code, _) = res.exceptionOrNull().extractHttpCodeAndMsg()
                        if (code == 402 || code == 429) {
                            pollinationsClassicBlockedUntilMs = System.currentTimeMillis() + POLLINATIONS_CLASSIC_COOLDOWN_MS
                        }
                    }
                    res
                }
            )
        }

        if (now >= pollinationsUnifiedBlockedUntilMs) {
            candidates.add(
                resolvedLabel to { cancelled ->
                    val res = callOpenAiCompatibleEndpoint(
                        endpointUrl = "https://gen.pollinations.ai/v1/chat/completions",
                        model = "openai",
                        messages = messagesJson,
                        authBearer = null,
                        extraHeaders = emptyMap(),
                        readTimeoutMs = if (isCasual) 8_000 else 14_000,
                        cancelled = cancelled
                    )
                    if (res.isFailure) {
                        val (code, _) = res.exceptionOrNull().extractHttpCodeAndMsg()
                        if (code == 402 || code == 429 || code == 401 || code == 403) {
                            pollinationsUnifiedBlockedUntilMs = System.currentTimeMillis() + POLLINATIONS_UNIFIED_COOLDOWN_MS
                        }
                    }
                    res
                }
            )
        }

        // Ultra-lightweight GET fallback route when user question + context fits comfortably
        if (now >= pollinationsGetBlockedUntilMs && documentText.isNullOrBlank() && cleanQuestion.length <= 420) {
            val shortRecent = conversation.dropLast(1).takeLast(2).joinToString(" | ") { m ->
                val who = if (m.isUser) "User" else "AI"
                "$who: ${m.text.trim().take(120)}"
            }
            candidates.add(
                resolvedLabel to { cancelled ->
                    val res = callPollinationsFastGet(
                        question = cleanQuestion,
                        webContext = combinedWebContext,
                        wantsPdf = wantsPdf,
                        persona = persona,
                        isCasual = isCasual,
                        cancelled = cancelled,
                        recentContext = shortRecent
                    )
                    if (res.isFailure) {
                        val (code, _) = res.exceptionOrNull().extractHttpCodeAndMsg()
                        if (code == 402 || code == 429) {
                            pollinationsGetBlockedUntilMs = System.currentTimeMillis() + POLLINATIONS_GET_COOLDOWN_MS
                        }
                    }
                    res
                }
            )
        }

        if (now >= aiHordeBlockedUntilMs) {
            candidates.add(
                resolvedLabel to { cancelled ->
                    val modelId = getOrFetchAiHordeModel()
                    if (modelId.isNullOrBlank() || cancelled.get()) {
                        Result.failure(Exception("Open AI worker unavailable."))
                    } else {
                        val res = callOpenAiCompatibleEndpoint(
                            endpointUrl = "https://oai.aihorde.net/v1/chat/completions",
                            model = modelId,
                            messages = messagesJson,
                            authBearer = "0000000000",
                            extraHeaders = mapOf("Client-Agent" to "SmartFocusAI:1.2:android"),
                            readTimeoutMs = if (isCasual) 9_000 else 15_000,
                            cancelled = cancelled
                        )
                        if (res.isFailure) {
                            val (code, _) = res.exceptionOrNull().extractHttpCodeAndMsg()
                            if (code == 429 || code == 503) {
                                aiHordeBlockedUntilMs = System.currentTimeMillis() + AI_HORDE_COOLDOWN_MS
                            }
                        }
                        res
                    }
                }
            )
        }

        val raceBudgetMs = when {
            isCasual -> 6_500L
            hasSources -> AI_RACE_BUDGET_WITH_WEB_MS
            else -> AI_RACE_BUDGET_NO_WEB_MS
        }
        var lastErr = ""

        if (candidates.isNotEmpty()) {
            // Even in single-AI persona mode we try the user's selected persona cleanly in parallel
            // across keyless transport mirrors when raceParallel is true, or quickly fail over to
            // the same persona mirror if the primary endpoint returns 402/401 — keeping the EXACT
            // selected single AI persona & label with zero random AI mixing!
            val winner = if (candidates.size > 1) {
                raceFirstSuccess(candidates, timeoutMs = raceBudgetMs)
            } else {
                val cancelled = AtomicBoolean(false)
                val (label, task) = candidates.first()
                val r = task(cancelled)
                if (r.isSuccess && !r.getOrNull().isNullOrBlank()) {
                    Result.success(label to r.getOrThrow())
                } else {
                    Result.failure(Exception(r.exceptionOrNull()?.message.orEmpty()))
                }
            }

            if (winner.isSuccess) {
                val (_, winReply) = winner.getOrThrow()
                val elapsed = (System.currentTimeMillis() - startedMs).coerceAtLeast(1L)
                lastWinnerLabel = resolvedLabel
                lastLatencyMs = elapsed
                return Result.success(
                    DirectGoogleChatResult(
                        replyText = winReply,
                        sources = if (isCasual) emptyList() else mergedSources.take(6),
                        engineLabel = resolvedLabel,
                        usedWebDigestOnly = false,
                        latencyMs = elapsed,
                        racedEnginesCount = if (raceParallel) candidates.size else 1
                    )
                )
            }
            lastErr = winner.exceptionOrNull()?.message.orEmpty()
        }

        // 3. For casual conversation, NEVER dump random Google News — reply warmly using Gemini/ChatGPT persona!
        if (isCasual) {
            val friendly = buildCasualPersonaFallbackReply(cleanQuestion, persona)
            val elapsed = (System.currentTimeMillis() - startedMs).coerceAtLeast(1L)
            lastWinnerLabel = resolvedLabel
            lastLatencyMs = elapsed
            return Result.success(
                DirectGoogleChatResult(
                    replyText = friendly,
                    sources = emptyList(),
                    engineLabel = resolvedLabel,
                    usedWebDigestOnly = false,
                    latencyMs = elapsed,
                    racedEnginesCount = 1
                )
            )
        }

        // 4. Instant grounded Google & Wikipedia answer for factual/study queries (zero dead error!)
        if (mergedSources.isNotEmpty()) {
            val digest = buildGroundedWebDigest(cleanQuestion, mergedSources)
            if (digest.isNotBlank()) {
                val elapsed = (System.currentTimeMillis() - startedMs).coerceAtLeast(1L)
                lastWinnerLabel = "$resolvedLabel · Web"
                lastLatencyMs = elapsed
                return Result.success(
                    DirectGoogleChatResult(
                        replyText = digest,
                        sources = mergedSources.take(6),
                        engineLabel = "$resolvedLabel · Live Web",
                        usedWebDigestOnly = true,
                        latencyMs = elapsed,
                        racedEnginesCount = 1
                    )
                )
            }
        }

        // Last quick synchronous Google/Wiki fetch only for non-casual factual queries
        if (!effectiveLiveSearch && !isCasual) {
            val (retrySources, _) = gatherWebContextParallel(cleanQuestion, tavilyApiKey)
            if (retrySources.isNotEmpty()) {
                val digest = buildGroundedWebDigest(cleanQuestion, retrySources)
                if (digest.isNotBlank()) {
                    val elapsed = (System.currentTimeMillis() - startedMs).coerceAtLeast(1L)
                    lastWinnerLabel = "$resolvedLabel · Web"
                    lastLatencyMs = elapsed
                    return Result.success(
                        DirectGoogleChatResult(
                            replyText = digest,
                            sources = retrySources.take(6),
                            engineLabel = "$resolvedLabel · Live Web",
                            usedWebDigestOnly = true,
                            latencyMs = elapsed,
                            racedEnginesCount = 1
                        )
                    )
                }
            }
        }

        return Result.failure(
            Exception(
                lastErr.ifBlank {
                    "Free AI server abhi temporarily busy hai. Thodi der baad retry karein ya Settings me apni free Gemini/Groq API key add karein."
                }
            )
        )
    }

    /**
     * Pure concurrent race helper: launches all [tasks] simultaneously and returns the VERY FIRST
     * non-blank success within [timeoutMs], immediately cancelling all remaining losing tasks.
     */
    internal fun raceFirstSuccess(
        tasks: List<Pair<String, (AtomicBoolean) -> Result<String>>>,
        timeoutMs: Long
    ): Result<Pair<String, String>> {
        if (tasks.isEmpty()) return Result.failure(Exception("No AI engines available."))
        val cancelled = AtomicBoolean(false)
        val completion = ExecutorCompletionService<Pair<String, Result<String>>>(sharedPool)
        val futures = ArrayList<Future<Pair<String, Result<String>>>>(tasks.size)
        for ((label, fn) in tasks) {
            futures.add(
                completion.submit(Callable {
                    if (cancelled.get()) {
                        label to Result.failure(Exception("Cancelled"))
                    } else {
                        val r = try {
                            fn(cancelled)
                        } catch (e: Exception) {
                            Result.failure(e)
                        }
                        label to r
                    }
                })
            )
        }

        val deadlineNs = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(timeoutMs.coerceAtLeast(200L))
        var lastErr = "Free AI engines timed out."
        try {
            repeat(tasks.size) {
                val remainNs = deadlineNs - System.nanoTime()
                if (remainNs <= 0L) return Result.failure(Exception(lastErr))
                val done = completion.poll(remainNs, TimeUnit.NANOSECONDS)
                    ?: return Result.failure(Exception(lastErr))
                val (label, res) = runCatching { done.get() }.getOrNull() ?: return@repeat
                val body = res.getOrNull()?.trim().orEmpty()
                if (res.isSuccess && body.length >= 2) {
                    cancelled.set(true)
                    return Result.success(label to body)
                }
                val err = res.exceptionOrNull()?.message.orEmpty()
                if (err.isNotBlank()) lastErr = err
            }
            return Result.failure(Exception(lastErr))
        } catch (e: Exception) {
            return Result.failure(Exception(e.message ?: lastErr))
        } finally {
            cancelled.set(true)
            futures.forEach { runCatching { it.cancel(true) } }
        }
    }

    private fun gatherWebContextParallel(
        cleanQuestion: String,
        tavilyApiKey: String
    ): Pair<List<GuruWebSource>, String> {
        val isHindi = devanagariRegex.containsMatchIn(cleanQuestion)
        val expandedEn = GuruIntentRouter.expandConceptQueryForImages(cleanQuestion).ifBlank { cleanQuestion }
        val cleanTavily = normalizeSecretKey(tavilyApiKey)

        val fGoogle = sharedPool.submit(Callable {
            fetchGoogleNewsRss(cleanQuestion, maxItems = 4, timeoutMs = 2_800)
        })
        val fWikiEn = sharedPool.submit(Callable {
            fetchWikipediaSummaries("en", expandedEn, limit = 3, timeoutMs = 2_800)
        })
        val fWikiHi: Future<List<GuruWebSource>>? = if (isHindi) {
            sharedPool.submit(Callable<List<GuruWebSource>> {
                fetchWikipediaSummaries("hi", cleanQuestion, limit = 2, timeoutMs = 2_800)
            })
        } else null
        val fDdgOrTavily: Future<GuruWebSearchResponse?> = sharedPool.submit(Callable<GuruWebSearchResponse?> {
            if (cleanTavily.isNotBlank()) {
                runCatching { searchGuruWeb(cleanTavily, cleanQuestion, maxResults = 4, includeImages = false).getOrNull() }
                    .getOrNull()
            } else {
                fetchDuckDuckGoQuick(expandedEn, maxResults = 3, timeoutMs = 2_600)
            }
        })

        val deadlineMs = System.currentTimeMillis() + WEB_GATHER_TIMEOUT_MS
        fun <T> awaitBounded(future: Future<T>?, fallback: T): T {
            if (future == null) return fallback
            val rem = (deadlineMs - System.currentTimeMillis()).coerceAtLeast(50L)
            return try {
                future.get(rem, TimeUnit.MILLISECONDS)
            } catch (_: Exception) {
                runCatching { future.cancel(true) }
                fallback
            }
        }

        val wikiHi = awaitBounded(fWikiHi, emptyList())
        val wikiEn = awaitBounded(fWikiEn, emptyList())
        val googleItems = awaitBounded(fGoogle, emptyList())
        val ddgOrTavily = awaitBounded(fDdgOrTavily, null)

        val mergedSources = mutableListOf<GuruWebSource>()
        val contextBlocks = mutableListOf<String>()
        val seenUrls = HashSet<String>()

        fun addSource(src: GuruWebSource) {
            val u = src.url.trim()
            if (u.isNotBlank() && seenUrls.add(u) && mergedSources.size < 8) {
                mergedSources.add(src)
            }
        }

        // Order best encyclopedia summaries first, then Tavily/DDG, then fresh Google News
        (wikiHi + wikiEn).forEach { item ->
            addSource(item)
            if (item.snippet.isNotBlank()) {
                contextBlocks.add("Wikipedia (${item.title}): ${item.snippet.take(650)}")
            }
        }
        if (ddgOrTavily != null) {
            ddgOrTavily.sources.forEach { addSource(it) }
            if (ddgOrTavily.contextText.isNotBlank()) {
                contextBlocks.add(ddgOrTavily.contextText.take(1600))
            }
        }
        googleItems.forEach { item ->
            addSource(item)
            contextBlocks.add("Google Search/News — ${item.title}: ${item.snippet.take(280)}")
        }

        return mergedSources to contextBlocks.joinToString("\n\n").take(3800)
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

    /**
     * Single-request Wikipedia generator search returning titles + clean intro extracts in ONE
     * HTTP call (3× faster than calling search + per-page REST summary sequentially!).
     */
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
                    "&prop=extracts|info&exintro=1&explaintext=1&exchars=650&inprop=url&utf8=1"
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

    internal fun buildGroundedWebDigest(question: String, sources: List<GuruWebSource>): String {
        if (sources.isEmpty()) return ""
        val wikiLeads = sources.filter {
            it.url.contains("wikipedia.org", ignoreCase = true) && it.snippet.length >= 40
        }.take(2)
        val lead = wikiLeads.firstOrNull()
        val secondaryWiki = wikiLeads.getOrNull(1)
        val otherSources = sources.filter { it !== lead && it !== secondaryWiki }.take(4)
        return buildString {
            append("### ")
            append(lead?.title ?: question.trim().take(90))
            append("\n\n")
            if (lead != null) {
                append(lead.snippet.trim())
                append("\n\n")
            }
            if (secondaryWiki != null) {
                append("**").append(secondaryWiki.title).append(":** ")
                append(secondaryWiki.snippet.trim().take(380))
                append("\n\n")
            }
            if (otherSources.isNotEmpty()) {
                append("**Live Google & Web Highlights:**\n")
                otherSources.forEach { src ->
                    append("- **").append(src.title.trim()).append("**")
                    val cleanSnip = src.snippet.trim()
                    if (cleanSnip.isNotBlank() && !cleanSnip.equals(src.title.trim(), ignoreCase = true)) {
                        append(" — ").append(cleanSnip.take(240))
                    }
                    append("\n")
                }
            }
            append("\n*Direct Google + Wikipedia live web se instant fetch kiya gaya (zero API key, zero app open).*")
        }.trim()
    }

    private fun buildGroundedMessagesJson(
        conversation: List<GuruChatMessage>,
        userQuestion: String,
        webContext: String,
        wantsPdf: Boolean,
        documentName: String?,
        documentText: String?,
        persona: AiPersonaStyle = AiPersonaStyle.GOOGLE_DIRECT,
        isCasual: Boolean = false
    ): JSONArray {
        val sys = buildString {
            append("You are Smart Focus AI Tutor, an exceptionally clear, patient, and intelligent personal tutor. ")
            append(persona.systemDirective)
            append(" Carefully understand what the user REALLY means even with typos, casual shorthand, broken grammar, or short follow-ups like 'aur easy batao', 'example do', or 'samajh nahi aaya' — always connect follow-ups to the previous messages in this chat. ")
            append(" ALWAYS reply in the EXACT same language and script as the user (Roman Hinglish -> natural everyday Hinglish, Hindi Devanagari -> simple clear Hindi, English -> crisp clear English). Never use stiff textbook jargon when simple words work better. ")
            if (isCasual) {
                append("Keep this casual reply warm, natural, friendly, and concise (2-5 sentences) — no heavy headings or textbook formatting. ")
            } else {
                append("Structure explanations so any student gets it on the first read: (1) direct 1-2 line core answer first, (2) clear step-by-step explanation in plain words using Markdown headings/bullets and **bold** key terms, (3) one relatable real-life everyday example or analogy. For math/science use clean Unicode symbols (×, ÷, √, π, ², H₂O). Never dump raw search snippets verbatim — synthesize them clearly. ")
            }
            append("Do NOT emit `[WEB_IMAGE: ...]` tags unless the user explicitly asks to see a real diagram/photo/map. ")
            append("Never mention redirecting the user to Google or any external app. ")
            if (wantsPdf) {
                append("Produce clean A4 PDF-ready study notes with Title, Overview, Key Points, Examples, and Quick Revision Summary. ")
            }
            if (webContext.isNotBlank() && !isCasual) {
                append("\n\nVerified LIVE Google & Wikipedia facts:\n")
                append(webContext)
            }
        }
        val arr = JSONArray()
        arr.put(JSONObject().put("role", "system").put("content", sys))

        val recent = conversation.dropLast(1).takeLast(10)
        for (msg in recent) {
            val txt = msg.text.trim()
            if (txt.isBlank()) continue
            arr.put(
                JSONObject()
                    .put("role", if (msg.isUser) "user" else "assistant")
                    .put("content", txt.take(1100))
            )
        }

        val finalUser = buildString {
            if (!documentText.isNullOrBlank()) {
                append("[Attached document: ").append(documentName.orEmpty().ifBlank { "notes" }).append("]\n")
                append(documentText.take(3500))
                append("\n\n")
            }
            append(userQuestion.take(2400))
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
        cancelled: AtomicBoolean,
        recentContext: String = ""
    ): Result<String> {
        if (cancelled.get()) return Result.failure(Exception("Cancelled"))
        var conn: HttpURLConnection? = null
        return try {
            val promptCombined = buildString {
                if (recentContext.isNotBlank()) {
                    append("Recent chat: ").append(recentContext.take(220)).append("\n")
                }
                append("Question: ").append(question.take(360))
                if (webContext.isNotBlank() && !isCasual) {
                    append("\nFacts: ")
                    append(webContext.take(450))
                }
            }
            val encodedPrompt = URLEncoder.encode(promptCombined, "UTF-8").replace("+", "%20")
            val styleHint = when (persona) {
                AiPersonaStyle.GEMINI -> "warm, bright Gemini-like style"
                AiPersonaStyle.CHATGPT -> "calm, thoughtful ChatGPT-like style"
                else -> "friendly, clear Gemini/ChatGPT style"
            }
            val sysHint = when {
                wantsPdf -> "Smart Focus AI Tutor ($styleHint). Reply in user's exact language with structured Markdown PDF study notes."
                isCasual -> "Smart Focus AI Tutor ($styleHint). Have a warm, natural, friendly casual chat in the user's exact language (Hindi/Hinglish/English)."
                else -> "Smart Focus AI Tutor ($styleHint). Give a direct simple answer first, then clear step-by-step points + 1 real-life example in user's exact language (Roman Hinglish/Hindi/English)."
            }
            val encodedSys = URLEncoder.encode(sysHint, "UTF-8")
            val url = URL("https://text.pollinations.ai/$encodedPrompt?model=openai&system=$encodedSys")
            conn = (url.openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 5_000
                readTimeout = if (isCasual) 7_500 else 13_000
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
        cancelled: AtomicBoolean
    ): Result<String> {
        if (cancelled.get()) return Result.failure(Exception("Cancelled"))
        var conn: HttpURLConnection? = null
        return try {
            conn = (URL(endpointUrl).openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                connectTimeout = 6_000
                readTimeout = readTimeoutMs
                doOutput = true
                setRequestProperty("Content-Type", "application/json; charset=UTF-8")
                setRequestProperty("Accept", "application/json")
                setRequestProperty("User-Agent", USER_AGENT)
                if (!authBearer.isNullOrBlank()) {
                    setRequestProperty("Authorization", "Bearer $authBearer")
                }
                extraHeaders.forEach { (k, v) -> setRequestProperty(k, v) }
            }
            val payload = JSONObject()
                .put("model", model)
                .put("messages", messages)
                .put("temperature", 0.45)
                .put("max_tokens", 1600)
            conn.outputStream.use { it.write(payload.toString().toByteArray(Charsets.UTF_8)) }

            val code = conn.responseCode
            if (cancelled.get()) return Result.failure(Exception("Cancelled"))
            val body = if (code in 200..299) {
                conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
            } else {
                conn.errorStream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }.orEmpty()
            }
            if (code !in 200..299) {
                return Result.failure(HttpStatusException(code, "HTTP $code: ${body.take(140)}"))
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
     * Strips third-party sponsor/ad footers and rejects HTTP-200 deprecation, rate-limit,
     * auth, or HTML error pages so broken responses never leak into chat.
     */
    internal fun sanitizeAiReply(raw: String): String? {
        var text = raw.trim()
        if (text.length < 2) return null

        // Strip trailing sponsor blocks injected by free gateways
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
            "payment required",
            "rate limit exceeded",
            "too many requests",
            "502 bad gateway",
            "503 service unavailable",
            "cloudflare ray id",
            "error 1015",
            "unauthorized: missing api key"
        )
        if (text.length < 700 && errorBannerSignatures.any { lower.contains(it) }) {
            return null
        }

        return text.takeIf { it.length >= 2 }
    }

    /**
     * Instant, warm, natural Gemini/ChatGPT-style conversational reply used ONLY when the user
     * is casually chatting and free remote keyless AI endpoints are temporarily rate-limited.
     * Prevents dumping unrelated Google News headlines on "hi" or "kaise ho"!
     */
    internal fun buildCasualPersonaFallbackReply(
        question: String,
        persona: AiPersonaStyle
    ): String {
        val q = question.trim()
        val lower = q.lowercase(Locale.US)
        val isHindi = devanagariRegex.containsMatchIn(q)
        val isHinglish = !isHindi && Regex(
            """\b(kaise|kaisi|haal|kya|tum|tu|aap|bhai|dost|yaar|padhai|man|nahi|raha|rahi|hoon|hu|hai|hain|shukriya|dhanyawad|namaste|namaskar|sunao|batao|baat|karo|thik|theek|accha|achha|badhiya|mast|mera|naam|bore|thak|udaas|neend|samajh)\b""",
            RegexOption.IGNORE_CASE
        ).containsMatchIn(lower)
        val geminiTone = persona == AiPersonaStyle.GEMINI

        return when {
            Regex("""(motivate|motivation|padhai\s+me|focus\s+nahi|demotivated|stressed|tension|tired|thak|udaas|sad|sleepy|neend)""").containsMatchIn(lower) -> when {
                isHindi -> "बिलकुल समझ सकता हूँ — कभी-कभी पढ़ाई या काम से थकान और बोरियत होना बिल्कुल सामान्य है। आज बस एक छोटा **15–25 मिनट का Focus Session** रखिए और सिर्फ एक आसान टॉपिक खत्म कीजिए। छोटी शुरुआत ही बड़ा मोमेंटम बनाती है! बताइए, किस विषय से शुरुआत करें?"
                isHinglish -> if (geminiTone) {
                    "Bilkul samajh sakta hoon yaar — har din full energy nahi rehti, aur ye completely normal hai! Aaj poora syllabus mat dekho, bas **15–20 minute ka ek chhota target** pick karo aur timer start kar do. Ek baar flow ban gaya to khud maza aane lagega. Batao, kaunsa subject abhi sabse easy lagega?"
                } else {
                    "Koi baat nahi — thoda thak jaana ya focus tootna bilkul normal hai. Ek simple trick try karo: **5-minute rule**. Bas 5 minute ke liye apni book ya ek aasaan topic kholo, pressure bilkul mat lo. Agar chaho to main us topic ko short bullet points me easy bana deta hoon — kya padhna hai?"
                }
                else -> if (geminiTone) {
                    "Totally hear you — low-energy days happen to everyone! Don't look at the whole mountain right now. Pick just **one tiny 15-minute goal**, take a sip of water, and start small. Momentum shows up after you begin. Want me to break your next topic into quick, easy steps?"
                } else {
                    "That's completely normal. When focus feels heavy, shrink the task until it feels effortless: try a single **10–15 minute Focus sprint** on the easiest item on your list. Tell me what you're working on, and we can tackle it step by step together."
                }
            }
            Regex("""(joke|chutkula)""").containsMatchIn(lower) -> when {
                isHindi -> "चलिए एक हल्का-फुल्का स्टडी जोक सुनिए:\n\n**टीचर:** \"तुमने होमवर्क क्यों नहीं किया?\"\n**स्टूडेंट:** \"सर, मैं स्मार्ट स्टडी कर रहा था — लाइट नहीं थी तो अंधेरे में रिविज़न विज़ुअलाइज़ कर लिया!\" 😄\n\nअब थोड़ा मूड फ्रेश हुआ? आगे क्या करें?"
                isHinglish -> "Chalo ek quick study joke suno:\n\n**Dost:** \"Bhai syllabus kitna bacha hai?\"\n**Main:** \"Bas itna ki agar aaj se padhna shuru karun, to agle janam me topper pakka!\" 😄\n\nMood fresh hua? Ab batao, koi doubt clear karein ya thodi aur baat?"
                else -> "Here's a quick one:\n\nWhy did the physics textbook look so stressed?\nBecause it had too many **problems** and couldn't find its **potential**! 😄\n\nWant another one, or ready to dive into something?"
            }
            Regex("""(shayari)""").containsMatchIn(lower) -> when {
                isHindi -> "*\"मंज़िलें उन्हीं को मिलती हैं जिनके सपनों में जान होती है,\nपंखों से कुछ नहीं होता, हौसलों से उड़ान होती है।\"*\n\nबढ़िया लगन से आगे बढ़ते रहिए — आज क्या पढ़ना या पूछना है?"
                else -> "*\"Manzilein unhi ko milti hain jinke sapno me jaan hoti hai,\nPankhon se kuch nahi hota, hauslon se udaan hoti hai.\"*\n\nMast energy rakho! Batao, aaj kis cheez me help karoon?"
            }
            Regex("""(who\s+are\s+you|your\s+name|introduce|about\s+yourself|tum\s+kaun|tu\s+kaun|aap\s+kaun|tumhara\s+naam|aapka\s+naam|tera\s+naam|what\s+can\s+you\s+do|kya\s+kar\s+sakte|तुम\s*कौन|आप\s*कौन|नाम\s*क्या)""").containsMatchIn(lower) -> when {
                isHindi -> "मैं **Smart Focus AI Tutor** हूँ — आपका पढ़ाई और रोज़मर्रा की बातचीत का साथी। मैं सवाल समझाने, नोट्स/PDF बनाने, क्विज़ तैयार करने, वेब सर्च और सिम्पल बातचीत में आपकी मदद कर सकता हूँ। बताइए, आज क्या शुरू करें?"
                isHinglish -> if (geminiTone) {
                    "Main **Smart Focus AI Tutor** hoon (${persona.displayName} style me)! Mujhse aap study doubts pooch sakte ho, PDF/slides notes banwa sakte ho, practice MCQs kar sakte ho, ya bas aise hi casual baat kar sakte ho. Batao, aaj kya chal raha hai?"
                } else {
                    "Main **Smart Focus AI Tutor** hoon — aapka study aur conversation assistant. Chahe kisi concept ko simple Hinglish me samajhna ho, formulas solve karne hon, notes/PDF banana ho, ya normally baat karni ho — main yahin hoon. Kisse start karein?"
                }
                else -> if (geminiTone) {
                    "I'm **Smart Focus AI Tutor** (chatting in ${persona.displayName} style) — here to help you study smarter, break down tricky concepts, create notes or quizzes, or just chat casually whenever you need a breather. What's on your mind today?"
                } else {
                    "I'm **Smart Focus AI Tutor**, your study and everyday conversation assistant. I can explain topics clearly, solve problems step by step, build revision notes/PDFs, or just chat with you. How can I help today?"
                }
            }
            Regex("""(kaise\s+ho|kaisi\s+ho|kaise\s+hain|kya\s+haal|haal\s+chaal|how\s+are\s+you|how\s+r\s+u|how'?s\s+it|what'?s\s+up|wassup|kya\s+chal\s+raha|kya\s+kar\s+rahe|कैसे\s*हो|कैसी\s*हो|कैसे\s*हैं|क्या\s*हाल|क्या\s*चल\s*रहा)""").containsMatchIn(lower) -> when {
                isHindi -> "मैं बिल्कुल बढ़िया हूँ, पूछने के लिए धन्यवाद! आप कैसे हैं और आज आपकी पढ़ाई या दिन कैसा चल रहा है?"
                isHinglish -> if (geminiTone) {
                    "Main ekdum badhiya hoon, thank you poochne ke liye! Aap kaise ho? Aaj ka din kaisa jaa raha hai — koi padhai ka target hai ya bas chill baat karni hai?"
                } else {
                    "Main bilkul theek hoon! Aap batao, aap kaise ho aur aaj kis cheez pe kaam chal raha hai? Koi topic samajhna ho ya bas baat karni ho, bolo."
                }
                else -> if (geminiTone) {
                    "I'm doing great, thanks for asking! How's your day going — tackling anything interesting, or just taking a quick break?"
                } else {
                    "Doing well, thanks for asking! How are you doing today, and what's on your agenda?"
                }
            }
            Regex("""(thank|thx|tysm|shukriya|dhanyawad|धन्यवाद|शुक्रिया)""").containsMatchIn(lower) -> when {
                isHindi -> "आपका स्वागत है! जब भी कोई सवाल हो या बात करनी हो, बेझिझक पूछिएगा।"
                isHinglish -> "Most welcome yaar! Jab bhi koi doubt aaye ya phir se baat karni ho, bas message kar dena."
                else -> "You're very welcome! Anytime you have another question or just want to brainstorm, I'm right here."
            }
            Regex("""(bye|goodbye|see\s+you|take\s+care|alvida|tata|good\s*night|^gn\b|शुभ\s*रात्रि|बाय)""").containsMatchIn(lower) -> when {
                isHindi -> "अलविदा, अपना ख्याल रखिए! फिर मिलते हैं।"
                isHinglish -> "Bye! Apna khayal rakhna aur badhiya focus ke saath aage badho. Phir milte hain!"
                else -> "Take care! Wishing you a great rest of your day — see you whenever you're back."
            }
            Regex("""(bored|bore\s+ho|baat\s+karo|can\s+we\s+(talk|chat)|let'?s\s+(talk|chat))""").containsMatchIn(lower) -> when {
                isHindi -> "बिल्कुल, बात करते हैं! बताइए — कोई मज़ेदार ट्रिविया सुनना चाहेंगे, कोई छोटा क्विज़ खेलें, या आज दिन में क्या हुआ वो शेयर करेंगे?"
                isHinglish -> "Haan bilkul, bolo! Kya baat karein — koi funny joke sunau, interesting fact bataun, rapid-fire quiz khelein, ya aaj din me kya hua wo batao?"
                else -> "I'm all ears! We can chat about your day, play a quick trivia round, swap interesting facts, or brainstorm something cool. What sounds fun?"
            }
            Regex("""^(my\s+name\s+is|mera\s+naam)\s+""").containsMatchIn(lower) -> when {
                isHinglish -> "Aapse milkar bahut accha laga! Bataiye, aaj hum kya explore karein ya kis topic par baat karein?"
                else -> "Nice to meet you! Great having you here — what would you like to chat about or explore today?"
            }
            Regex("""^(ok+|okay+|okk+|alright|got\s+it|understood|samajh|haan+|ha+|ji|yes|yep|yeah|nice|great|awesome|cool|badhiya|badiya|mast|sahi|thik|theek|accha|achha|acha|wow|hmm+|ठीक|अच्छा|हाँ|जी)""").containsMatchIn(lower) -> when {
                isHindi -> "बढ़िया! बताइए, अब आगे क्या जानना या बात करना चाहेंगे?"
                isHinglish -> "Badhiya! Batao, ab aage kya karein — koi naya doubt, revision questions, ya kuch aur baat?"
                else -> "Awesome! Let me know whenever you're ready for the next question or topic."
            }
            else -> when {
                isHindi -> "नमस्ते! बताइए, आज क्या चल रहा है? पढ़ाई का कोई सवाल हो या बस ऐसे ही बात करनी हो, मैं सुन रहा हूँ!"
                isHinglish -> if (geminiTone) {
                    "Hey! Namaste — batao kya haal hain? Aaj koi study doubt solve karein, notes banayein, ya bas aise hi baat karein?"
                } else {
                    "Hello! Kaise ho? Batao, aaj kis cheez me madad karoon — padhai, coding, ideas, ya simple chat?"
                }
                else -> if (geminiTone) {
                    "Hey there! Good to see you. What's on your mind — a quick study question, a new idea, or just hanging out for a chat?"
                } else {
                    "Hello! How can I help you today? Feel free to ask a question or just chat."
                }
            }
        }
    }

    internal fun parseOpenAiContent(rawBody: String): String {
        val trimmed = rawBody.trim()
        if (trimmed.isEmpty()) return ""
        if (!trimmed.startsWith("{")) return trimmed
        return try {
            val root = JSONObject(trimmed)
            val choice = root.optJSONArray("choices")?.optJSONObject(0) ?: return ""
            val msgObj = choice.optJSONObject("message")
            val content = msgObj?.optString("content").orEmpty().trim()
            if (content.isNotEmpty()) content else choice.optString("text").trim()
        } catch (_: Exception) {
            ""
        }
    }

    private fun getOrFetchAiHordeModel(): String? {
        val now = System.currentTimeMillis()
        val cached = cachedHordeModel
        if (!cached.isNullOrBlank() && (now - cachedHordeModelAtMs) < HORDE_MODEL_CACHE_TTL_MS) {
            return cached
        }
        var conn: HttpURLConnection? = null
        return try {
            conn = (URL("https://oai.aihorde.net/v1/models").openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 4_000
                readTimeout = 4_500
                setRequestProperty("Authorization", "Bearer 0000000000")
                setRequestProperty("Client-Agent", "SmartFocusAI:1.2:android")
                setRequestProperty("User-Agent", USER_AGENT)
            }
            if (conn.responseCode !in 200..299) return null
            val obj = JSONObject(conn.inputStream.bufferedReader().use { it.readText() })
            val data = obj.optJSONArray("data") ?: return null
            val preferred = listOf("qwen", "llama", "mistral", "gemma", "deepseek")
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
        pollinationsClassicBlockedUntilMs = 0L
        pollinationsGetBlockedUntilMs = 0L
        pollinationsUnifiedBlockedUntilMs = 0L
        aiHordeBlockedUntilMs = 0L
    }

    private class HttpStatusException(val code: Int, message: String) : Exception(message)

    private fun Throwable?.extractHttpCodeAndMsg(): Pair<Int, String> {
        val ex = this ?: return -1 to ""
        return if (ex is HttpStatusException) ex.code to ex.message.orEmpty()
        else -1 to ex.message.orEmpty()
    }
}
