package com.smartfocusai.app

import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

data class GuruWebSource(
    val title: String,
    val snippet: String,
    val url: String
)

data class GuruWebImage(
    val imageUrl: String,
    val title: String = "",
    val sourceUrl: String = "",
    val sourceName: String = ""
)

data class GuruWebSearchResponse(
    val contextText: String,
    val sources: List<GuruWebSource>,
    val providerLabel: String,
    val images: List<GuruWebImage> = emptyList()
)

private const val TAVILY_SEARCH_ENDPOINT = "https://api.tavily.com/search"
private const val TAVILY_MAX_RESULTS = 6
private const val TAVILY_MAX_SNIPPET_CHARS = 700
private const val WEB_USER_AGENT = "SmartFocusAI/1.3 (Android Study Tutor)"

/**
 * Pure, JVM-testable intent detection & hidden image-tag parser for AI Tutor.
 * Guarantees we ONLY generate AI images when the user explicitly requests image generation,
 * and fetch REAL educational web/Wikimedia diagrams for concept explanations (e.g.
 * "purn antarik parvartan ko samjhaao").
 */
internal object GuruIntentRouter {

    private val webImageTagRegex = Regex("""\[WEB_IMAGE\s*:\s*([^\]\n]{2,120})\]""", RegexOption.IGNORE_CASE)

    private val explicitImageGenPatterns = listOf(
        Regex("""^/imagine\s+""", RegexOption.IGNORE_CASE),
        Regex("""\b(generate|create|make|draw|paint|render|design)\s+(an?\s+|me\s+an?\s+|me\s+)?(ai\s+)?(new\s+)?(image|photo|picture|pic|illustration|artwork|wallpaper|poster|logo|sketch|painting|portrait|avatar|cartoon|drawing)\b""", RegexOption.IGNORE_CASE),
        Regex("""\b(ai\s+image|text\s+to\s+image|image\s+generate|photo\s+generate|picture\s+generate)\b""", RegexOption.IGNORE_CASE),
        // Hindi / Hinglish explicit image creation phrasing (NOT "dikhao" / "samjhao"!)
        Regex("""\b(image|photo|pic|picture|tasveer|chitra|wallpaper|poster|logo|drawing|sketch)\s+(bana|banao|bana\s*do|bana\s*de|banaye|banaiye|banwa|banwao|create\s*karo|generate\s*karo|draw\s*karo)\b""", RegexOption.IGNORE_CASE),
        Regex("""\b(ek\s+)?(image|photo|tasveer|chitra)\s+(bna|bnao|bnado|bana\s*kar\s*do)\b""", RegexOption.IGNORE_CASE),
        Regex("""(तस्वीर|चित्र|इमेज|फोटो)\s*(बना|बनाओ|बना\s*दो|बनाइए|जनरेट)""")
    )

    private val showRealImagePatterns = listOf(
        Regex("""\b(photo|image|pic|picture|diagram|figure|map|graph|chart|tasveer|chitra)\s*(dikhao|dikha\s*do|dikhaiye|batao|bhejo|do|show|find|search|de\s*do)\b""", RegexOption.IGNORE_CASE),
        Regex("""\b(show|find|fetch|search|give)\s+(me\s+)?(an?\s+|real\s+|google\s+|web\s+)?(photo|image|picture|diagram|map|chart|figure)\b""", RegexOption.IGNORE_CASE),
        Regex("""(दिखाओ|दिखा\s*दो|चित्र\s*सहित|फोटो\s*के\s*साथ)""")
    )

    private val pdfRequestPatterns = listOf(
        Regex("""\b(make|create|generate|export|save|give|convert\s+to|download)\s+(a\s+|an\s+|me\s+a\s+|its\s+|this\s+as\s+)?pdf\b""", RegexOption.IGNORE_CASE),
        Regex("""\b(convert|turn|export|save)\s+.{0,40}\b(to|into|as)\s+(a\s+)?pdf\b""", RegexOption.IGNORE_CASE),
        Regex("""\bpdf\s+(bana|banao|bana\s*do|bana\s*de|banaiye|generate|create|download|do|bhejo|de\s*do|file)\b""", RegexOption.IGNORE_CASE),
        Regex("""(पीडीएफ|pdf)\s*(बनाओ|बनाइए|बना\s*दो|बना|डाउनलोड)""", RegexOption.IGNORE_CASE)
    )

    private val slidesRequestPatterns = listOf(
        Regex("""\b(make|create|generate|export|build)\s+(a\s+|an\s+|me\s+a\s+)?(google\s+slides?|ppt|pptx|presentation|slide\s*deck)\b""", RegexOption.IGNORE_CASE),
        Regex("""\b(google\s+slides?|slides|ppt|pptx|presentation)\s+(bana|banao|bana\s*do|bana\s*de|generate|create|me\s+add|mein\s+add|do)\b""", RegexOption.IGNORE_CASE),
        Regex("""(स्लाइड|स्लाइड्स|प्रेजेंटेशन)\s*(बना|बनाओ|बना\s*दो)""")
    )

    private val trivialGreetingRegex = Regex(
        """^(hi|hii+|hello|hey|namaste|hlo|thanks|thank\s*you|thx|ok|okay|bye|good\s*(morning|afternoon|evening|night)|haan|ha|ji|thik\s*hai|nice|great|awesome|cool)[!.\s]*$""",
        RegexOption.IGNORE_CASE
    )

    private val pureArithmeticRegex = Regex("""^[\d\s+\-*/^()=.%x×÷?]+$""")

    /** Returns true ONLY when the user explicitly asks to generate/create/draw an image. */
    fun isExplicitImageGenerationRequest(prompt: String): Boolean {
        val clean = prompt.trim()
        if (clean.isEmpty()) return false
        // If user says "dikhao" / "samjhao" / "generate mat karo" / "image generate na karo", NEVER generate!
        val lower = clean.lowercase()
        if (lower.contains("generate na") || lower.contains("mat banao") || lower.contains("don't generate") ||
            lower.contains("do not generate") || lower.contains("not generate")
        ) {
            return false
        }
        return explicitImageGenPatterns.any { it.containsMatchIn(clean) }
    }

    /** Strips command prefixes like "/imagine" or "generate an image of" for cleaner image prompt. */
    fun extractImageGenerationPrompt(rawPrompt: String): String {
        var s = rawPrompt.trim()
        s = s.replace(Regex("""^/imagine\s+""", RegexOption.IGNORE_CASE), "")
        s = s.replace(
            Regex("""^(please\s+)?(generate|create|make|draw|paint|render|design)\s+(me\s+)?(an?\s+)?(ai\s+)?(image|photo|picture|illustration|drawing|sketch|artwork)\s+(of\s+|showing\s+|about\s+)?""", RegexOption.IGNORE_CASE),
            ""
        )
        return s.trim().ifBlank { rawPrompt.trim() }
    }

    fun isExplicitShowRealImageRequest(prompt: String): Boolean {
        val clean = prompt.trim()
        return clean.isNotEmpty() && showRealImagePatterns.any { it.containsMatchIn(clean) }
    }

    fun isPdfExportRequest(prompt: String): Boolean =
        pdfRequestPatterns.any { it.containsMatchIn(prompt.trim()) }

    fun isWholeChatPdfRequest(prompt: String): Boolean {
        val clean = prompt.trim().lowercase()
        if (!isPdfExportRequest(clean) && !clean.contains("pdf")) return false
        return Regex("""\b(whole|entire|full|all|complete|this|is|iss|puri|poori|saari|sari)\s+(chat|conversation|transcript|baat|baatcheet|notes)\b""").containsMatchIn(clean) ||
            Regex("""\b(chat|conversation)\s+(ka|ki|ko)\s+pdf\b""").containsMatchIn(clean) ||
            Regex("""(पूरी|इस)\s*(चैट|बातचीत)\s*(का|की)\s*(पीडीएफ|pdf)""").containsMatchIn(clean)
    }

    /**
     * Returns true when user wants to turn the *previous* AI reply into a PDF
     * (e.g. "iska pdf bana do", "pdf bana do", "convert this to pdf") rather than asking
     * for a brand-new topic ("photosynthesis ka pdf bana do").
     */
    fun isPreviousAnswerPdfRequest(prompt: String): Boolean {
        val clean = prompt.trim()
        if (!isPdfExportRequest(clean) && !clean.equals("pdf", ignoreCase = true)) return false
        if (isWholeChatPdfRequest(clean)) return false
        val remainder = clean.lowercase()
            .replace(
                Regex("""\b(please|pls|plz|bhai|sir|guru|ji|now|ab|abhi|iska|isaka|isska|eska|iski|is|iss|ye|yeh|upar|uper|wale|wala|pichle|last|previous|above|this|that|its|it|the|a|an|me|my|as|to|of|into|answer|reply|response|explanation|notes|note|message|content|text|make|create|generate|export|save|give|convert|download|send|turn|pdf|file|bana|banao|bnado|bna|bnao|banaiye|banaye|do|de|bhejo|karo|kar|karna|chahiye|ka|ki|ke|ko|in|for)\b"""),
                " "
            )
            .replace(Regex("""(इसका|इसकी|पिछले|डाउनलोड|बनाइए|बनाओ|पीडीएफ|जवाब|उत्तर|ऊपर|भेजो|बना|करो|इस|का|की|को|दो|दे)"""), " ")
            .replace(Regex("""[^\p{L}\p{N}]"""), "")
            .trim()
        return remainder.isEmpty()
    }

    fun isSlidesExportRequest(prompt: String): Boolean =
        slidesRequestPatterns.any { it.containsMatchIn(prompt.trim()) }

    /** Determines whether auto web search should enrich the prompt (skips trivial greetings/math). */
    fun shouldAutoWebSearch(prompt: String, hasAttachedDocument: Boolean, hasAttachedImage: Boolean): Boolean {
        val clean = prompt.trim()
        if (clean.length < 4) return false
        if (hasAttachedDocument || hasAttachedImage) {
            val lower = clean.lowercase()
            return lower.contains("search") || lower.contains("web") || lower.contains("google") || lower.contains("latest")
        }
        if (isExplicitImageGenerationRequest(clean)) return false
        if (trivialGreetingRegex.matches(clean)) return false
        if (pureArithmeticRegex.matches(clean)) return false
        return true
    }

    /**
     * Extracts `[WEB_IMAGE: ...]` tags suggested by the AI and returns (cleanVisibleText, listOfQueries).
     */
    fun extractWebImageTags(aiResponse: String): Pair<String, List<String>> {
        val queries = mutableListOf<String>()
        val seen = HashSet<String>()
        webImageTagRegex.findAll(aiResponse).forEach { match ->
            val q = match.groupValues[1]
                .replace("\"", "")
                .replace("'", "")
                .trim()
            if (q.length >= 2 && seen.add(q.lowercase())) {
                queries.add(q)
            }
        }
        val cleaned = webImageTagRegex.replace(aiResponse, "")
            .replace(Regex("""\n{3,}"""), "\n\n")
            .trim()
        return cleaned to queries.take(2)
    }

    /**
     * Common Hindi / Hinglish study topics mapped to crisp canonical English terms so free
     * Wikimedia / Wikipedia search works accurately even before AI tag extraction.
     */
    fun expandConceptQueryForImages(rawQuery: String): String {
        val lower = rawQuery.lowercase()
        val mappings = listOf(
            "purn antarik parvartan" to "Total internal reflection",
            "poorn antarik paravartan" to "Total internal reflection",
            "पूर्ण आंतरिक परावर्तन" to "Total internal reflection",
            "prakash sanshleshan" to "Photosynthesis",
            "प्रकाश संश्लेषण" to "Photosynthesis",
            "prakash ka apvartan" to "Refraction of light",
            "prakash ka paravartan" to "Reflection of light",
            "manav hriday" to "Human heart anatomy",
            "मानव हृदय" to "Human heart anatomy",
            "manav mastishk" to "Human brain anatomy",
            "pachan tantra" to "Human digestive system",
            "shwasan tantra" to "Human respiratory system",
            "saur mandal" to "Solar system",
            "सौर मंडल" to "Solar system",
            "jal chakra" to "Water cycle",
            "parmanu sanrachna" to "Atomic structure",
            "vidyut chumbakiya preran" to "Electromagnetic induction",
            "ohm ka niyam" to "Ohm's law circuit",
            "koshika" to "Animal cell diagram",
            "dna" to "DNA double helix structure",
            "mitochondria" to "Mitochondrion structure",
            "prism" to "Prism light dispersion",
            "varn vikshepan" to "Dispersion of light prism"
        )
        for ((k, v) in mappings) {
            if (lower.contains(k)) return v
        }
        return rawQuery.replace(
            Regex("""\b(ko|ke|ki|ka|kya|hai|hain|samjhao|samjhaao|samjhaiye|batao|explain|what|is|are|define|photo|image|diagram|dikhao|please|in|hindi|english|hinglish|pdf|banao|slides|with)\b""", RegexOption.IGNORE_CASE),
            " "
        ).replace(Regex("""\s+"""), " ").trim().take(100)
    }
}

fun searchGuruWeb(
    apiKey: String,
    query: String,
    maxResults: Int = TAVILY_MAX_RESULTS,
    includeImages: Boolean = true
): Result<GuruWebSearchResponse> {
    val cleanKey = normalizeSecretKey(apiKey)
    val cleanQuery = query.trim()

    if (cleanQuery.isBlank()) {
        return Result.failure(Exception("Please enter a search query."))
    }

    if (cleanKey.isBlank()) {
        return searchFreeWebComposite(cleanQuery, maxResults, includeImages)
    }

    var connection: HttpURLConnection? = null
    return try {
        connection = URL(TAVILY_SEARCH_ENDPOINT).openConnection() as HttpURLConnection
        connection.requestMethod = "POST"
        connection.connectTimeout = 12_000
        connection.readTimeout = 25_000
        connection.doOutput = true
        connection.setRequestProperty("Content-Type", "application/json; charset=UTF-8")
        connection.setRequestProperty("Authorization", "Bearer $cleanKey")
        connection.setRequestProperty("User-Agent", WEB_USER_AGENT)

        val payload = JSONObject()
            .put("query", cleanQuery.take(400))
            .put("search_depth", "basic")
            .put("max_results", maxResults.coerceIn(1, 8))
            .put("include_answer", false)
            .put("include_raw_content", false)
            .put("include_images", includeImages)
            .put("include_image_descriptions", includeImages)

        connection.outputStream.use { output ->
            output.write(payload.toString().toByteArray(Charsets.UTF_8))
        }

        val responseCode = connection.responseCode
        val responseBody = if (responseCode in 200..299) {
            connection.inputStream.bufferedReader().use { it.readText() }
        } else {
            connection.errorStream?.bufferedReader()?.use { it.readText() }
                ?: "HTTP Error $responseCode"
        }

        if (responseCode !in 200..299) {
            val rawError = parseTavilyError(responseBody, responseCode)
            throw Exception("Tavily Search Error ($responseCode): ${redactSecret(rawError, cleanKey)}")
        }

        Result.success(parseTavilyResults(responseBody))
    } catch (e: Exception) {
        val msg = redactSecret(e.message ?: "Web search failed.", cleanKey)
        Result.failure(Exception(msg))
    } finally {
        connection?.disconnect()
    }
}

/**
 * Searches REAL educational photos & diagrams from Tavily (when key saved) + Wikipedia / Wikimedia Commons
 * (free, high-accuracy physics/bio/chem/geo/history diagrams, auto-rasterized PNG thumbnails).
 * Never generates synthetic AI images.
 */
fun searchWebStudyImages(
    tavilyApiKey: String,
    query: String,
    maxImages: Int = 4
): List<GuruWebImage> {
    val cleanQuery = query.trim().take(120)
    if (cleanQuery.isBlank()) return emptyList()

    val collected = mutableListOf<GuruWebImage>()
    val seenUrls = HashSet<String>()
    fun addUnique(items: List<GuruWebImage>) {
        for (img in items) {
            if (collected.size >= maxImages) return
            val url = img.imageUrl.trim()
            if (isSupportedRasterImageUrl(url) && seenUrls.add(url)) {
                collected.add(img)
            }
        }
    }

    val cleanKey = normalizeSecretKey(tavilyApiKey)
    if (cleanKey.isNotBlank()) {
        runCatching {
            val res = searchGuruWeb(cleanKey, cleanQuery, maxResults = 3, includeImages = true)
            if (res.isSuccess) {
                addUnique(res.getOrThrow().images)
            }
        }
    }

    val expanded = GuruIntentRouter.expandConceptQueryForImages(cleanQuery).ifBlank { cleanQuery }
    if (collected.size < maxImages) {
        addUnique(searchWikipediaImages("en", expanded, maxImages - collected.size))
    }
    if (collected.size < maxImages && expanded.lowercase() != cleanQuery.lowercase()) {
        addUnique(searchWikipediaImages("hi", cleanQuery, maxImages - collected.size))
    }
    if (collected.size < maxImages) {
        addUnique(searchWikimediaCommonsImages(expanded, maxImages - collected.size))
    }

    return collected.take(maxImages)
}

internal fun isSupportedRasterImageUrl(rawUrl: String): Boolean {
    if (!isSafeExternalWebUrl(rawUrl)) return false
    val path = rawUrl.substringBefore('?').substringBefore('#').lowercase()
    // Skip raw un-rasterized vectors, videos, pdfs, or audio files
    if (path.endsWith(".svg") || path.endsWith(".pdf") || path.endsWith(".ogv") ||
        path.endsWith(".ogg") || path.endsWith(".webm") || path.endsWith(".mp4") ||
        path.endsWith(".tif") || path.endsWith(".tiff") || path.endsWith(".ico")
    ) {
        return false
    }
    // Skip Wikimedia tiny UI badge icons
    if (path.contains("commons-logo") || path.contains("wiki-logo") ||
        path.contains("disambig") || path.contains("question_book") ||
        path.contains("ambox") || path.contains("edit-clear") ||
        path.contains("symbol_question") || path.contains("padlock")
    ) {
        return false
    }
    return true
}

internal fun parseTavilyError(responseBody: String, responseCode: Int): String {
    return try {
        val errObj = JSONObject(responseBody)
        errObj.optJSONObject("detail")?.optString("error")?.takeIf { it.isNotBlank() }
            ?: errObj.optString("detail").takeIf { it.isNotBlank() }
            ?: errObj.optString("error").takeIf { it.isNotBlank() }
            ?: errObj.optString("message").ifBlank { "HTTP Error $responseCode" }
    } catch (_: Exception) {
        "HTTP Error $responseCode"
    }
}

internal fun parseTavilyResults(responseBody: String): GuruWebSearchResponse {
    val root = JSONObject(responseBody)
    val resultsArray = root.optJSONArray("results") ?: JSONArray()

    val sources = mutableListOf<GuruWebSource>()
    val seenUrls = HashSet<String>()
    val contextBuilder = StringBuilder()

    for (i in 0 until resultsArray.length()) {
        val item = resultsArray.optJSONObject(i) ?: continue
        val url = item.optString("url").trim()
        if (url.isBlank() || !isSafeExternalWebUrl(url) || !seenUrls.add(url)) continue

        val title = item.optString("title").trim().ifBlank { url }
        val snippet = item.optString("content")
            .replace(Regex("\\s+"), " ")
            .trim()
            .take(TAVILY_MAX_SNIPPET_CHARS)

        sources.add(
            GuruWebSource(
                title = title,
                snippet = snippet.ifBlank { title },
                url = url
            )
        )

        contextBuilder.append("[${sources.size}] $title\n")
        contextBuilder.append("URL: $url\n")
        if (snippet.isNotBlank()) {
            contextBuilder.append("Summary: $snippet\n")
        }
        contextBuilder.append("\n")
    }

    val images = mutableListOf<GuruWebImage>()
    val seenImgs = HashSet<String>()
    val imgArray = root.optJSONArray("images")
    if (imgArray != null) {
        for (i in 0 until imgArray.length()) {
            if (images.size >= 5) break
            val entry = imgArray.opt(i) ?: continue
            val (imgUrl, desc) = when (entry) {
                is String -> entry.trim() to ""
                is JSONObject -> entry.optString("url").trim() to entry.optString("description").trim()
                else -> "" to ""
            }
            if (isSupportedRasterImageUrl(imgUrl) && seenImgs.add(imgUrl)) {
                images.add(
                    GuruWebImage(
                        imageUrl = imgUrl,
                        title = desc.take(110),
                        sourceUrl = imgUrl,
                        sourceName = "Web Image"
                    )
                )
            }
        }
    }

    return GuruWebSearchResponse(
        contextText = contextBuilder.toString().trim(),
        sources = sources,
        providerLabel = "Tavily Web Search",
        images = images
    )
}

internal fun parseDuckDuckGoResponse(
    body: String,
    query: String,
    maxResults: Int
): GuruWebSearchResponse {
    val encoded = URLEncoder.encode(query, "UTF-8")
    val json = JSONObject(body)
    val sources = mutableListOf<GuruWebSource>()
    val images = mutableListOf<GuruWebImage>()
    val seenUrls = HashSet<String>()
    val sb = StringBuilder()
    val limit = maxResults.coerceIn(1, 8)

    val abstractText = json.optString("AbstractText").trim()
    val abstractUrl = json.optString("AbstractURL").trim()
    val heading = json.optString("Heading").trim().ifBlank { query }
    val rawImage = json.optString("Image").trim()
    if (rawImage.isNotBlank()) {
        val fullImgUrl = if (rawImage.startsWith("/")) "https://duckduckgo.com$rawImage" else rawImage
        if (isSupportedRasterImageUrl(fullImgUrl)) {
            images.add(
                GuruWebImage(
                    imageUrl = fullImgUrl,
                    title = heading,
                    sourceUrl = abstractUrl.takeIf { isSafeExternalWebUrl(it) } ?: "https://duckduckgo.com/?q=$encoded",
                    sourceName = "DuckDuckGo"
                )
            )
        }
    }

    if (abstractText.isNotBlank()) {
        val fallbackUrl = "https://duckduckgo.com/?q=$encoded"
        val resolvedUrl = abstractUrl.takeIf { isSafeExternalWebUrl(it) } ?: fallbackUrl
        val snippet = abstractText.take(TAVILY_MAX_SNIPPET_CHARS)
        seenUrls.add(resolvedUrl)
        sources.add(GuruWebSource(title = heading, snippet = snippet, url = resolvedUrl))
        sb.append("[1] $heading\nURL: $resolvedUrl\nSummary: $snippet\n\n")
    }

    fun addTopics(arr: JSONArray?) {
        if (arr == null) return
        for (i in 0 until arr.length()) {
            if (sources.size >= limit) break
            val item = arr.optJSONObject(i) ?: continue
            if (item.has("Topics")) {
                addTopics(item.optJSONArray("Topics"))
            } else {
                val text = item.optString("Text").trim()
                val firstUrl = item.optString("FirstURL").trim()
                if (text.isBlank()) continue
                val fallbackUrl = "https://duckduckgo.com/?q=$encoded"
                val resolvedUrl = firstUrl.takeIf { isSafeExternalWebUrl(it) } ?: fallbackUrl
                if (!seenUrls.add(resolvedUrl)) continue

                val title = text.substringBefore(" - ").trim().ifBlank { text }
                val snippet = text.take(TAVILY_MAX_SNIPPET_CHARS)
                sources.add(GuruWebSource(title = title, snippet = snippet, url = resolvedUrl))
                sb.append("[${sources.size}] $title\nURL: $resolvedUrl\nSummary: $snippet\n\n")
            }
        }
    }

    addTopics(json.optJSONArray("RelatedTopics"))

    return GuruWebSearchResponse(
        contextText = sb.toString().trim(),
        sources = sources,
        providerLabel = "DuckDuckGo Instant Answers",
        images = images
    )
}

internal fun parseWikipediaSearchResponse(body: String, lang: String): Pair<List<GuruWebSource>, List<GuruWebImage>> {
    val root = JSONObject(body)
    val pagesObj = root.optJSONObject("query")?.optJSONObject("pages") ?: return emptyList<GuruWebSource>() to emptyList()
    val entries = mutableListOf<Triple<Int, GuruWebSource?, GuruWebImage?>>()
    val keys = pagesObj.keys()
    while (keys.hasNext()) {
        val key = keys.next()
        val page = pagesObj.optJSONObject(key) ?: continue
        val title = page.optString("title").trim()
        val idx = page.optInt("index", 99)
        val fullUrl = page.optString("fullurl").trim()
            .ifBlank { "https://$lang.wikipedia.org/wiki/${URLEncoder.encode(title.replace(' ', '_'), "UTF-8")}" }
        val extract = page.optString("extract").replace(Regex("\\s+"), " ").trim().take(TAVILY_MAX_SNIPPET_CHARS)
        val src = if (title.isNotBlank() && extract.isNotBlank() && isSafeExternalWebUrl(fullUrl)) {
            GuruWebSource(title = title, snippet = extract, url = fullUrl)
        } else null

        val thumbUrl = page.optJSONObject("thumbnail")?.optString("source")?.trim().orEmpty()
        val img = if (thumbUrl.isNotBlank() && isSupportedRasterImageUrl(thumbUrl)) {
            GuruWebImage(
                imageUrl = thumbUrl,
                title = title,
                sourceUrl = fullUrl,
                sourceName = if (lang == "hi") "Wikipedia (HI)" else "Wikipedia"
            )
        } else null
        entries.add(Triple(idx, src, img))
    }
    entries.sortBy { it.first }
    return entries.mapNotNull { it.second } to entries.mapNotNull { it.third }
}

internal fun parseWikimediaCommonsImages(body: String): List<GuruWebImage> {
    val root = JSONObject(body)
    val pagesObj = root.optJSONObject("query")?.optJSONObject("pages") ?: return emptyList()
    val out = mutableListOf<Pair<Int, GuruWebImage>>()
    val keys = pagesObj.keys()
    while (keys.hasNext()) {
        val key = keys.next()
        val page = pagesObj.optJSONObject(key) ?: continue
        val idx = page.optInt("index", 99)
        val rawTitle = page.optString("title").removePrefix("File:").substringBeforeLast('.').replace('_', ' ').trim()
        val infoArr = page.optJSONArray("imageinfo") ?: continue
        val info = infoArr.optJSONObject(0) ?: continue
        val thumb = info.optString("thumburl").trim().ifBlank { info.optString("url").trim() }
        val descUrl = info.optString("descriptionurl").trim().ifBlank { thumb }
        val mime = info.optString("mime").lowercase()
        val thumbW = info.optInt("thumbwidth", info.optInt("width", 0))
        if (mime.contains("video") || mime.contains("audio") || mime.contains("pdf")) continue
        if (thumbW in 1..140) continue
        if (isSupportedRasterImageUrl(thumb)) {
            out.add(
                idx to GuruWebImage(
                    imageUrl = thumb,
                    title = rawTitle.take(100),
                    sourceUrl = descUrl,
                    sourceName = "Wikimedia Commons"
                )
            )
        }
    }
    return out.sortedBy { it.first }.map { it.second }
}

private fun httpGetString(urlStr: String, timeoutMs: Int = 8_500): String? {
    var conn: HttpURLConnection? = null
    return try {
        conn = URL(urlStr).openConnection() as HttpURLConnection
        conn.requestMethod = "GET"
        conn.connectTimeout = timeoutMs
        conn.readTimeout = timeoutMs
        conn.setRequestProperty("User-Agent", WEB_USER_AGENT)
        conn.setRequestProperty("Accept", "application/json")
        if (conn.responseCode in 200..299) {
            conn.inputStream.bufferedReader().use { it.readText() }
        } else null
    } catch (_: Exception) {
        null
    } finally {
        conn?.disconnect()
    }
}

private fun searchWikipediaImages(lang: String, query: String, limit: Int): List<GuruWebImage> {
    if (limit <= 0 || query.isBlank()) return emptyList()
    val encoded = URLEncoder.encode(query, "UTF-8")
    val url = "https://$lang.wikipedia.org/w/api.php?action=query&format=json&generator=search" +
        "&gsrsearch=$encoded&gsrlimit=${limit.coerceIn(1, 5)}&prop=pageimages|info&inprop=url&pithumbsize=900"
    val body = httpGetString(url) ?: return emptyList()
    return runCatching { parseWikipediaSearchResponse(body, lang).second }.getOrDefault(emptyList())
}

private fun searchWikimediaCommonsImages(query: String, limit: Int): List<GuruWebImage> {
    if (limit <= 0 || query.isBlank()) return emptyList()
    val encoded = URLEncoder.encode(query, "UTF-8")
    val url = "https://commons.wikimedia.org/w/api.php?action=query&format=json&generator=search" +
        "&gsrnamespace=6&gsrsearch=$encoded&gsrlimit=${(limit + 3).coerceIn(3, 8)}" +
        "&prop=imageinfo&iiprop=url|size|mime&iiurlwidth=900"
    val body = httpGetString(url) ?: return emptyList()
    return runCatching { parseWikimediaCommonsImages(body).take(limit) }.getOrDefault(emptyList())
}

private fun searchFreeWebComposite(
    query: String,
    maxResults: Int,
    includeImages: Boolean
): Result<GuruWebSearchResponse> {
    return try {
        val expanded = GuruIntentRouter.expandConceptQueryForImages(query).ifBlank { query }
        val sources = mutableListOf<GuruWebSource>()
        val images = mutableListOf<GuruWebImage>()
        val seenUrls = HashSet<String>()
        val seenImgs = HashSet<String>()

        // 1. DuckDuckGo Instant Answers
        val ddgEncoded = URLEncoder.encode(expanded, "UTF-8")
        val ddgBody = httpGetString(
            "https://api.duckduckgo.com/?q=$ddgEncoded&format=json&no_html=1&skip_disambig=1"
        )
        if (!ddgBody.isNullOrBlank()) {
            val ddg = runCatching { parseDuckDuckGoResponse(ddgBody, expanded, maxResults) }.getOrNull()
            if (ddg != null) {
                ddg.sources.forEach { if (seenUrls.add(it.url)) sources.add(it) }
                if (includeImages) ddg.images.forEach { if (seenImgs.add(it.imageUrl)) images.add(it) }
            }
        }

        // 2. Wikipedia (EN) extracts + high-res diagram thumbnails (free, zero API key!)
        val wikiEncoded = URLEncoder.encode(expanded, "UTF-8")
        val wikiUrl = "https://en.wikipedia.org/w/api.php?action=query&format=json&generator=search" +
            "&gsrsearch=$wikiEncoded&gsrlimit=4&prop=extracts|pageimages|info&exintro=1&explaintext=1" +
            "&exchars=520&inprop=url&pithumbsize=900"
        val wikiBody = httpGetString(wikiUrl)
        if (!wikiBody.isNullOrBlank()) {
            val (wSrc, wImg) = runCatching { parseWikipediaSearchResponse(wikiBody, "en") }
                .getOrDefault(emptyList<GuruWebSource>() to emptyList())
            wSrc.forEach { if (sources.size < maxResults && seenUrls.add(it.url)) sources.add(it) }
            if (includeImages) wImg.forEach { if (images.size < 4 && seenImgs.add(it.imageUrl)) images.add(it) }
        }

        // 3. Fallback to Wikimedia Commons diagrams when images still sparse
        if (includeImages && images.size < 2) {
            searchWikimediaCommonsImages(expanded, 3).forEach {
                if (images.size < 4 && seenImgs.add(it.imageUrl)) images.add(it)
            }
        }

        val sb = StringBuilder()
        sources.forEachIndexed { idx, s ->
            sb.append("[${idx + 1}] ${s.title}\nURL: ${s.url}\nSummary: ${s.snippet}\n\n")
        }

        Result.success(
            GuruWebSearchResponse(
                contextText = sb.toString().trim(),
                sources = sources,
                providerLabel = "Wikipedia + DuckDuckGo (Free)",
                images = images
            )
        )
    } catch (e: Exception) {
        Result.failure(Exception(e.message ?: "Free web search failed."))
    }
}
