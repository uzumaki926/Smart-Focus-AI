package com.smartfocusai.app

import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.util.Locale

data class DirectGoogleChatResult(
    val replyText: String,
    val sources: List<GuruWebSource>,
    val engineLabel: String,
    val usedWebDigestOnly: Boolean = false
)

/**
 * 100% in-app Direct Google & Keyless AI chat client.
 *
 * Never opens the Google App, browser, Gemini, or ChatGPT on screen and never burns
 * the user's saved API-key quota:
 * 1. Fetches live Google News RSS + Wikipedia (EN/HI) + DuckDuckGo / Tavily web context
 *    directly over HTTPS inside Smart Focus AI.
 * 2. Synthesizes a structured, bilingual (matches Hindi / Hinglish / English) study answer
 *    grounded in those live results via free keyless OpenAI-compatible AI endpoints
 *    (Pollinations Classic -> Pollinations Unified -> AI Horde anonymous fallback).
 * 3. If every keyless AI endpoint is momentarily rate-limited (HTTP 402/429) or unreachable,
 *    builds a clean, readable Markdown answer directly from the retrieved Google & Wikipedia
 *    facts so chat always responds inside AI Tutor with zero redirect and zero dead error.
 */
object DirectGoogleChatClient {

    private const val USER_AGENT = "SmartFocusAI/1.3 (Android Study Tutor)"
    private const val POLLINATIONS_CLASSIC_COOLDOWN_MS = 46_000L
    private const val POLLINATIONS_UNIFIED_COOLDOWN_MS = 45_000L
    private const val AI_HORDE_COOLDOWN_MS = 30_000L

    @Volatile
    private var pollinationsClassicBlockedUntilMs: Long = 0L

    @Volatile
    private var pollinationsUnifiedBlockedUntilMs: Long = 0L

    @Volatile
    private var aiHordeBlockedUntilMs: Long = 0L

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
        documentText: String? = null
    ): Result<DirectGoogleChatResult> {
        val cleanQuestion = userQuestion.trim()
        if (cleanQuestion.isBlank()) {
            return Result.failure(Exception("Please type a question."))
        }

        // 1. Live Google + Wikipedia + DDG/Tavily grounding (100% in-app HTTPS, never opens Google app)
        val mergedSources = mutableListOf<GuruWebSource>()
        val contextBlocks = mutableListOf<String>()
        val seenUrls = HashSet<String>()

        fun addSource(src: GuruWebSource) {
            val u = src.url.trim()
            if (u.isNotBlank() && seenUrls.add(u) && mergedSources.size < 8) {
                mergedSources.add(src)
            }
        }

        if (runLiveSearch) {
            // a) Existing Tavily / DuckDuckGo Instant Answers
            runCatching {
                val res = searchGuruWeb(tavilyApiKey, cleanQuestion, maxResults = 4, includeImages = false)
                if (res.isSuccess) {
                    val body = res.getOrThrow()
                    body.sources.forEach { addSource(it) }
                    if (body.contextText.isNotBlank()) {
                        contextBlocks.add(body.contextText.take(2200))
                    }
                }
            }

            // b) Wikipedia concise summary (Hindi if Devanagari present, plus English)
            val wikiItems = mutableListOf<GuruWebSource>()
            if (devanagariRegex.containsMatchIn(cleanQuestion)) {
                wikiItems.addAll(fetchWikipediaSummaries("hi", cleanQuestion, limit = 2))
            }
            val expandedEn = GuruIntentRouter.expandConceptQueryForImages(cleanQuestion).ifBlank { cleanQuestion }
            wikiItems.addAll(fetchWikipediaSummaries("en", expandedEn, limit = 2))
            wikiItems.forEach { item ->
                addSource(item)
                if (item.snippet.isNotBlank()) {
                    contextBlocks.add("Wikipedia (${item.title}): ${item.snippet.take(650)}")
                }
            }

            // c) Direct Google News RSS (fresh live Google-indexed results without opening Google App)
            val googleItems = fetchGoogleNewsRss(cleanQuestion, maxItems = 4)
            googleItems.forEach { item ->
                addSource(item)
                contextBlocks.add("Google Search/News — ${item.title}: ${item.snippet.take(280)}")
            }
        }

        val combinedWebContext = contextBlocks.joinToString("\n\n").take(4200)
        val messagesJson = buildGroundedMessagesJson(
            conversation = conversation,
            userQuestion = cleanQuestion,
            webContext = combinedWebContext,
            wantsPdf = wantsPdf,
            documentName = documentName,
            documentText = documentText
        )

        // 2. Synthesize rich AI Tutor reply via keyless OpenAI-compatible endpoints (zero API key quota!)
        val now = System.currentTimeMillis()
        var lastErr = ""

        if (now >= pollinationsClassicBlockedUntilMs) {
            val res = callOpenAiCompatibleEndpoint(
                endpointUrl = "https://text.pollinations.ai/openai",
                model = "openai",
                messages = messagesJson,
                authBearer = null,
                extraHeaders = emptyMap(),
                readTimeoutMs = 34_000
            )
            if (res.isSuccess) {
                return Result.success(
                    DirectGoogleChatResult(
                        replyText = res.getOrThrow(),
                        sources = mergedSources.take(6),
                        engineLabel = if (mergedSources.isNotEmpty()) "Google Direct · Live AI" else "Direct AI (No Key)"
                    )
                )
            }
            val (code, msg) = res.exceptionOrNull().extractHttpCodeAndMsg()
            lastErr = msg
            if (code == 402 || code == 429) {
                pollinationsClassicBlockedUntilMs = now + POLLINATIONS_CLASSIC_COOLDOWN_MS
            }
        }

        if (now >= pollinationsUnifiedBlockedUntilMs) {
            val res = callOpenAiCompatibleEndpoint(
                endpointUrl = "https://gen.pollinations.ai/v1/chat/completions",
                model = "openai",
                messages = messagesJson,
                authBearer = null,
                extraHeaders = emptyMap(),
                readTimeoutMs = 34_000
            )
            if (res.isSuccess) {
                return Result.success(
                    DirectGoogleChatResult(
                        replyText = res.getOrThrow(),
                        sources = mergedSources.take(6),
                        engineLabel = if (mergedSources.isNotEmpty()) "Google Direct · Live AI" else "Direct AI (No Key)"
                    )
                )
            }
            val (code, msg) = res.exceptionOrNull().extractHttpCodeAndMsg()
            lastErr = msg
            if (code == 402 || code == 429 || code == 401 || code == 403) {
                pollinationsUnifiedBlockedUntilMs = now + POLLINATIONS_UNIFIED_COOLDOWN_MS
            }
        }

        if (now >= aiHordeBlockedUntilMs) {
            val hordeModel = fetchFirstAiHordeTextModel()
            if (!hordeModel.isNullOrBlank()) {
                val res = callOpenAiCompatibleEndpoint(
                    endpointUrl = "https://oai.aihorde.net/v1/chat/completions",
                    model = hordeModel,
                    messages = messagesJson,
                    authBearer = "0000000000",
                    extraHeaders = mapOf("Client-Agent" to "SmartFocusAI:1.2:android"),
                    readTimeoutMs = 45_000
                )
                if (res.isSuccess) {
                    return Result.success(
                        DirectGoogleChatResult(
                            replyText = res.getOrThrow(),
                            sources = mergedSources.take(6),
                            engineLabel = if (mergedSources.isNotEmpty()) "Google Direct · Open AI" else "Direct Open AI (No Key)"
                        )
                    )
                }
                val (code, msg) = res.exceptionOrNull().extractHttpCodeAndMsg()
                lastErr = msg
                if (code == 429 || code == 503) {
                    aiHordeBlockedUntilMs = now + AI_HORDE_COOLDOWN_MS
                }
            }
        }

        // 3. Always-working live Google & Wikipedia digest fallback (even if keyless LLMs are 402/busy!)
        if (mergedSources.isNotEmpty()) {
            val digest = buildGroundedWebDigest(cleanQuestion, mergedSources)
            if (digest.isNotBlank()) {
                return Result.success(
                    DirectGoogleChatResult(
                        replyText = digest,
                        sources = mergedSources.take(6),
                        engineLabel = "Google Direct · Live Web",
                        usedWebDigestOnly = true
                    )
                )
            }
        }

        return Result.failure(
            Exception(
                lastErr.ifBlank {
                    "Live Google/Web servers busy lag rahe hain. Internet check karein aur thodi der me retry karein."
                }
            )
        )
    }

    internal fun fetchGoogleNewsRss(query: String, maxItems: Int = 4): List<GuruWebSource> {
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
                connectTimeout = 7_500
                readTimeout = 9_000
                setRequestProperty("User-Agent", USER_AGENT)
                setRequestProperty("Accept", "application/rss+xml, application/xml, text/xml;q=0.9")
            }
            if (conn.responseCode !in 200..299) return emptyList()
            val xml = conn.inputStream.bufferedReader(Charsets.UTF_8).use { reader ->
                val buf = CharArray(4096)
                val sb = StringBuilder()
                var total = 0
                while (total < 140_000) {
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

    internal fun fetchWikipediaSummaries(lang: String, query: String, limit: Int = 2): List<GuruWebSource> {
        val clean = query.trim().take(100)
        if (clean.length < 2) return emptyList()
        var conn: HttpURLConnection? = null
        return try {
            val encoded = URLEncoder.encode(clean, "UTF-8")
            val searchUrl = URL(
                "https://$lang.wikipedia.org/w/api.php?action=query&list=search&srsearch=$encoded&srlimit=$limit&format=json&utf8=1"
            )
            conn = (searchUrl.openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 6_500
                readTimeout = 8_000
                setRequestProperty("User-Agent", USER_AGENT)
            }
            if (conn.responseCode !in 200..299) return emptyList()
            val json = JSONObject(conn.inputStream.bufferedReader().use { it.readText() })
            val arr = json.optJSONObject("query")?.optJSONArray("search") ?: return emptyList()
            val titles = (0 until minOf(arr.length(), limit)).mapNotNull { i ->
                arr.optJSONObject(i)?.optString("title")?.takeIf { it.isNotBlank() }
            }
            conn.disconnect()
            conn = null

            val results = mutableListOf<GuruWebSource>()
            for (title in titles) {
                var sumConn: HttpURLConnection? = null
                try {
                    val slug = URLEncoder.encode(title.replace(' ', '_'), "UTF-8").replace("+", "%20")
                    val sumUrl = URL("https://$lang.wikipedia.org/api/rest_v1/page/summary/$slug")
                    sumConn = (sumUrl.openConnection() as HttpURLConnection).apply {
                        requestMethod = "GET"
                        connectTimeout = 6_000
                        readTimeout = 7_500
                        setRequestProperty("User-Agent", USER_AGENT)
                        setRequestProperty("Accept", "application/json")
                    }
                    if (sumConn.responseCode !in 200..299) continue
                    val obj = JSONObject(sumConn.inputStream.bufferedReader().use { it.readText() })
                    val extract = obj.optString("extract").trim()
                    val pageUrl = obj.optJSONObject("content_urls")
                        ?.optJSONObject("desktop")
                        ?.optString("page")
                        .orEmpty()
                        .ifBlank { "https://$lang.wikipedia.org/wiki/$slug" }
                    if (extract.length >= 30 && isSafeExternalWebUrl(pageUrl)) {
                        results.add(
                            GuruWebSource(
                                title = obj.optString("title", title).ifBlank { title },
                                snippet = extract.take(700),
                                url = pageUrl
                            )
                        )
                    }
                } catch (_: Exception) {
                } finally {
                    sumConn?.disconnect()
                }
            }
            results
        } catch (_: Exception) {
            emptyList()
        } finally {
            conn?.disconnect()
        }
    }

    internal fun buildGroundedWebDigest(question: String, sources: List<GuruWebSource>): String {
        if (sources.isEmpty()) return ""
        val wikiLead = sources.firstOrNull { it.url.contains("wikipedia.org", ignoreCase = true) && it.snippet.length >= 40 }
        val otherSources = sources.filter { it !== wikiLead }.take(4)
        return buildString {
            append("### ")
            append(wikiLead?.title ?: question.trim().take(90))
            append("\n\n")
            if (wikiLead != null) {
                append(wikiLead.snippet.trim())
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
            append("\n*Direct Google/Web se bina koi app khole fetch kiya gaya — deeper explanation ke liye retry karein ya API/Connected AI mode chunein.*")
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
            append("You are Smart Focus AI Tutor — an accurate, friendly, concise Indian student study assistant. ")
            append("ALWAYS reply in the same language as the user (Hindi Devanagari, Hinglish, or English). ")
            append("Use clean Markdown headings, bullet points, bold key terms, and readable Unicode math notation when explaining formulas. ")
            append("Never say you are redirecting the user to Google or any external app. ")
            if (wantsPdf) {
                append("The user wants crisp, well-structured A4 PDF-ready study notes with Title, Overview, Key Points, Examples, and Quick Revision Summary. ")
            }
            if (webContext.isNotBlank()) {
                append("\n\nUse these verified LIVE Google & Web facts for accuracy (do not fabricate extra citations):\n")
                append(webContext)
            }
        }
        val arr = JSONArray()
        arr.put(JSONObject().put("role", "system").put("content", sys))

        val recent = conversation.dropLast(1).takeLast(6)
        for (msg in recent) {
            val txt = msg.text.trim()
            if (txt.isBlank()) continue
            arr.put(
                JSONObject()
                    .put("role", if (msg.isUser) "user" else "assistant")
                    .put("content", txt.take(900))
            )
        }

        val finalUser = buildString {
            if (!documentText.isNullOrBlank()) {
                append("[Attached document: ").append(documentName.orEmpty().ifBlank { "notes" }).append("]\n")
                append(documentText.take(3500))
                append("\n\n")
            }
            append(userQuestion.take(2500))
        }
        arr.put(JSONObject().put("role", "user").put("content", finalUser))
        return arr
    }

    private fun callOpenAiCompatibleEndpoint(
        endpointUrl: String,
        model: String,
        messages: JSONArray,
        authBearer: String?,
        extraHeaders: Map<String, String>,
        readTimeoutMs: Int
    ): Result<String> {
        var conn: HttpURLConnection? = null
        return try {
            conn = (URL(endpointUrl).openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                connectTimeout = 14_000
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
                .put("temperature", 0.5)
                .put("max_tokens", 1200)
            conn.outputStream.use { it.write(payload.toString().toByteArray(Charsets.UTF_8)) }

            val code = conn.responseCode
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

    private fun fetchFirstAiHordeTextModel(): String? {
        var conn: HttpURLConnection? = null
        return try {
            conn = (URL("https://oai.aihorde.net/v1/models").openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 6_000
                readTimeout = 7_500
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
            preferred.firstNotNullOfOrNull { hint ->
                ids.firstOrNull { it.lowercase(Locale.US).contains(hint) }
            } ?: ids.firstOrNull()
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
