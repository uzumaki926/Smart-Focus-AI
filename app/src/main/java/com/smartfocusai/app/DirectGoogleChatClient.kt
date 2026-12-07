package com.smartfocusai.app

import android.content.Context
import android.net.Uri
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.util.Locale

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
        /** Built-in keyless AI routes were removed — every legacy preference resolves to API_ONLY. */
        fun fromId(@Suppress("UNUSED_PARAMETER") raw: String?): AiChatRouteMode = API_ONLY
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

    fun getChatRouteMode(@Suppress("UNUSED_PARAMETER") context: Context): AiChatRouteMode =
        AiChatRouteMode.API_ONLY

    fun setChatRouteMode(context: Context, @Suppress("UNUSED_PARAMETER") mode: AiChatRouteMode) {
        prefs(context).edit().putString(KEY_ROUTE_MODE, AiChatRouteMode.API_ONLY.id).apply()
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
 * Pure utility helpers shared by AI Tutor & Web Search (relevance filtering, Google News RSS
 * headline fetch/parsing, grounded web digest formatting, and reply sanitization).
 *
 * Legacy keyless/anonymous AI chat backends have been removed — AI Tutor strictly uses the
 * user's own API keys via [requestAiProvider].
 */
object DirectGoogleChatClient {

    private const val USER_AGENT = "SmartFocusAI/1.2 (Android Study Tutor)"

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

}
