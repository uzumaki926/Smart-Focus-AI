package com.smartfocusai.app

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

    fun answer(
        conversation: List<GuruChatMessage>,
        userQuestion: String,
        tavilyApiKey: String = "",
        runLiveSearch: Boolean = true,
        wantsPdf: Boolean = false,
        documentName: String? = null,
        documentText: String? = null,
        raceParallel: Boolean = true
    ): Result<DirectGoogleChatResult> {
        val startedMs = System.currentTimeMillis()
        val cleanQuestion = userQuestion.trim()
        if (cleanQuestion.isBlank()) {
            return Result.failure(Exception("Please type a question."))
        }

        // 1. PARALLEL live Google + Wikipedia + DDG/Tavily grounding (hard cap ~3.2s!)
        val (mergedSources, combinedWebContext) = if (runLiveSearch) {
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
            documentText = documentText
        )

        // 2. Build candidate keyless AI tasks & RACE them simultaneously (first valid reply wins!)
        val now = System.currentTimeMillis()
        val hasSources = mergedSources.isNotEmpty()
        val candidates = mutableListOf<Pair<String, (AtomicBoolean) -> Result<String>>>()

        if (now >= pollinationsClassicBlockedUntilMs) {
            candidates.add(
                (if (hasSources) "Google Direct · Live AI" else "Direct AI") to { cancelled ->
                    val res = callOpenAiCompatibleEndpoint(
                        endpointUrl = "https://text.pollinations.ai/openai",
                        model = "openai",
                        messages = messagesJson,
                        authBearer = null,
                        extraHeaders = emptyMap(),
                        readTimeoutMs = 15_000,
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
                (if (hasSources) "Google Direct · Fast AI" else "Fast Cloud AI") to { cancelled ->
                    val res = callOpenAiCompatibleEndpoint(
                        endpointUrl = "https://gen.pollinations.ai/v1/chat/completions",
                        model = "openai",
                        messages = messagesJson,
                        authBearer = null,
                        extraHeaders = emptyMap(),
                        readTimeoutMs = 15_000,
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
        if (raceParallel && now >= pollinationsGetBlockedUntilMs && documentText.isNullOrBlank() && cleanQuestion.length <= 420) {
            candidates.add(
                (if (hasSources) "Google Direct · Express" else "Express AI") to { cancelled ->
                    val res = callPollinationsFastGet(cleanQuestion, combinedWebContext, wantsPdf, cancelled)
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
                (if (hasSources) "Google Direct · Open AI" else "Open Cluster AI") to { cancelled ->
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
                            readTimeoutMs = 16_000,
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

        val raceBudgetMs = if (hasSources) AI_RACE_BUDGET_WITH_WEB_MS else AI_RACE_BUDGET_NO_WEB_MS
        var lastErr = ""

        if (candidates.isNotEmpty()) {
            val winner = if (raceParallel && candidates.size > 1) {
                raceFirstSuccess(candidates, timeoutMs = raceBudgetMs)
            } else {
                val cancelled = AtomicBoolean(false)
                var hit: Pair<String, String>? = null
                for ((label, task) in candidates) {
                    val r = task(cancelled)
                    if (r.isSuccess && r.getOrNull()?.isNotBlank() == true) {
                        hit = label to r.getOrThrow()
                        break
                    } else {
                        lastErr = r.exceptionOrNull()?.message.orEmpty()
                    }
                }
                hit?.let { Result.success(it) } ?: Result.failure(Exception(lastErr))
            }

            if (winner.isSuccess) {
                val (winLabel, winReply) = winner.getOrThrow()
                val elapsed = (System.currentTimeMillis() - startedMs).coerceAtLeast(1L)
                lastWinnerLabel = winLabel
                lastLatencyMs = elapsed
                return Result.success(
                    DirectGoogleChatResult(
                        replyText = winReply,
                        sources = mergedSources.take(6),
                        engineLabel = winLabel,
                        usedWebDigestOnly = false,
                        latencyMs = elapsed,
                        racedEnginesCount = candidates.size
                    )
                )
            }
            lastErr = winner.exceptionOrNull()?.message.orEmpty()
        }

        // 3. Instant grounded Google & Wikipedia answer (zero 60s wait, zero dead error, zero app popup!)
        if (mergedSources.isNotEmpty()) {
            val digest = buildGroundedWebDigest(cleanQuestion, mergedSources)
            if (digest.isNotBlank()) {
                val elapsed = (System.currentTimeMillis() - startedMs).coerceAtLeast(1L)
                lastWinnerLabel = "Google Live Web"
                lastLatencyMs = elapsed
                return Result.success(
                    DirectGoogleChatResult(
                        replyText = digest,
                        sources = mergedSources.take(6),
                        engineLabel = "Google Direct · Live Web",
                        usedWebDigestOnly = true,
                        latencyMs = elapsed,
                        racedEnginesCount = candidates.size.coerceAtLeast(1)
                    )
                )
            }
        }

        // Last quick synchronous Google/Wiki fetch if runLiveSearch was false (e.g. short phrase)
        if (!runLiveSearch) {
            val (retrySources, _) = gatherWebContextParallel(cleanQuestion, tavilyApiKey)
            if (retrySources.isNotEmpty()) {
                val digest = buildGroundedWebDigest(cleanQuestion, retrySources)
                if (digest.isNotBlank()) {
                    val elapsed = (System.currentTimeMillis() - startedMs).coerceAtLeast(1L)
                    lastWinnerLabel = "Google Live Web"
                    lastLatencyMs = elapsed
                    return Result.success(
                        DirectGoogleChatResult(
                            replyText = digest,
                            sources = retrySources.take(6),
                            engineLabel = "Google Direct · Live Web",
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
                    "Live Google/Web servers busy lag rahe hain. Internet check karke retry karein."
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
        documentText: String?
    ): JSONArray {
        val sys = buildString {
            append("You are Smart Focus AI Tutor — an accurate, fast, friendly study assistant. ")
            append("ALWAYS reply in the same language as the user (Hindi Devanagari, Hinglish, or English). ")
            append("Use crisp Markdown headings, bullet points, bold key terms, and readable Unicode math notation for formulas. ")
            append("Never mention redirecting the user to Google or any external app. ")
            if (wantsPdf) {
                append("Produce clean A4 PDF-ready study notes with Title, Overview, Key Points, Examples, and Quick Revision Summary. ")
            }
            if (webContext.isNotBlank()) {
                append("\n\nVerified LIVE Google & Wikipedia facts:\n")
                append(webContext)
            }
        }
        val arr = JSONArray()
        arr.put(JSONObject().put("role", "system").put("content", sys))

        val recent = conversation.dropLast(1).takeLast(5)
        for (msg in recent) {
            val txt = msg.text.trim()
            if (txt.isBlank()) continue
            arr.put(
                JSONObject()
                    .put("role", if (msg.isUser) "user" else "assistant")
                    .put("content", txt.take(700))
            )
        }

        val finalUser = buildString {
            if (!documentText.isNullOrBlank()) {
                append("[Attached document: ").append(documentName.orEmpty().ifBlank { "notes" }).append("]\n")
                append(documentText.take(3000))
                append("\n\n")
            }
            append(userQuestion.take(2200))
        }
        arr.put(JSONObject().put("role", "user").put("content", finalUser))
        return arr
    }

    private fun callPollinationsFastGet(
        question: String,
        webContext: String,
        wantsPdf: Boolean,
        cancelled: AtomicBoolean
    ): Result<String> {
        if (cancelled.get()) return Result.failure(Exception("Cancelled"))
        var conn: HttpURLConnection? = null
        return try {
            val promptCombined = buildString {
                append(question.take(360))
                if (webContext.isNotBlank()) {
                    append("\nFacts: ")
                    append(webContext.take(450))
                }
            }
            val encodedPrompt = URLEncoder.encode(promptCombined, "UTF-8").replace("+", "%20")
            val sysHint = if (wantsPdf) {
                "Smart Focus AI Tutor. Reply in user's language with structured Markdown PDF study notes."
            } else {
                "Smart Focus AI Tutor. Reply fast, clearly, accurately in user's language (Hindi/Hinglish/English) using clean Markdown."
            }
            val encodedSys = URLEncoder.encode(sysHint, "UTF-8")
            val url = URL("https://text.pollinations.ai/$encodedPrompt?model=openai&system=$encodedSys")
            conn = (url.openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 5_500
                readTimeout = 13_000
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
            val cleaned = parseOpenAiContent(body).trim()
            if (cleaned.length < 2 || cleaned.startsWith("<!DOCTYPE", ignoreCase = true) || cleaned.startsWith("<html", ignoreCase = true)) {
                Result.failure(Exception("Empty/HTML response"))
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
                .put("max_tokens", 1000)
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
            val parsed = parseOpenAiContent(body)
            if (parsed.isBlank()) {
                Result.failure(Exception("Empty AI response."))
            } else {
                Result.success(parsed)
            }
        } catch (e: Exception) {
            Result.failure(e)
        } finally {
            conn?.disconnect()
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
