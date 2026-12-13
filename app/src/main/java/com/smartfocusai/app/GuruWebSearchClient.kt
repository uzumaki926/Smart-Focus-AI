package com.smartfocusai.app

import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URI
import java.net.URL
import java.net.URLEncoder
import java.util.Locale
import java.util.concurrent.Callable
import java.util.concurrent.Executors
import java.util.concurrent.Future
import java.util.concurrent.TimeUnit
import kotlin.math.ceil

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

data class GuruVideoResult(
    val title: String,
    val url: String,
    val platform: String,
    val channelOrHost: String = "",
    val durationOrMeta: String = "",
    val snippet: String = "",
    val isSearchFallback: Boolean = false
)

data class GuruWebSearchResponse(
    val contextText: String,
    val sources: List<GuruWebSource>,
    val providerLabel: String,
    val images: List<GuruWebImage> = emptyList(),
    val videos: List<GuruVideoResult> = emptyList()
)

private const val TAVILY_SEARCH_ENDPOINT = "https://api.tavily.com/search"
private const val TAVILY_MAX_RESULTS = 6
private const val TAVILY_MAX_SNIPPET_CHARS = 750
private const val WEB_USER_AGENT = "SmartFocusAI/1.2 (Android Study Tutor)"
private const val BROWSER_USER_AGENT =
    "Mozilla/5.0 (Linux; Android 14; Pixel 8) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.0.0 Mobile Safari/537.36"

/**
 * Word counting & clamping utilities for the AI Tutor *input* (up to 2,000 words).
 * AI answers have NO word limit — the model decides the right length per prompt.
 */
internal object GuruWordLimit {
    const val MAX_USER_PROMPT_WORDS = 2_000

    private val wordTokenRegex = Regex("""\S+""")

    fun countWords(text: String): Int {
        if (text.isBlank()) return 0
        var count = 0
        var inWord = false
        for (ch in text) {
            if (ch.isWhitespace()) {
                inWord = false
            } else if (!inWord) {
                inWord = true
                count++
            }
        }
        return count
    }

    /**
     * Returns a pair of `(clampedText, wasTrimmed)` keeping exact original whitespace & line
     * breaks up through the [maxWords]-th word.
     */
    fun clampToMaxWords(text: String, maxWords: Int = MAX_USER_PROMPT_WORDS): Pair<String, Boolean> {
        if (maxWords <= 0) return "" to text.isNotBlank()
        if (text.isEmpty()) return text to false
        var count = 0
        var inWord = false
        var cutIndex = -1
        for (i in text.indices) {
            val ch = text[i]
            if (ch.isWhitespace()) {
                if (inWord && count >= maxWords) {
                    cutIndex = i
                    break
                }
                inWord = false
            } else if (!inWord) {
                inWord = true
                count++
                if (count > maxWords) {
                    cutIndex = i
                    break
                }
            }
        }
        if (cutIndex >= 0) {
            // Check if there was actually another non-whitespace word beyond cutIndex
            val extraWord = wordTokenRegex.containsMatchIn(text.substring(cutIndex))
            if (extraWord) {
                return text.substring(0, cutIndex).trimEnd() to true
            }
        }
        return text to false
    }

    fun estimateReadingMinutes(wordCount: Int): Int {
        if (wordCount <= 0) return 0
        return ceil(wordCount / 220.0).toInt().coerceAtLeast(1)
    }
}

/**
 * Pure, JVM-testable intent detection & hidden-tag parser for Smart Focus AI Tutor.
 *
 * - AI image generation is disabled; when a student asks for an image/photo/diagram to understand
 *   a concept, we fetch REAL educational images from the web (Tavily / Wikipedia / Wikimedia / Openverse).
 * - Detects study video / one-shot lecture requests (English, Hinglish, Hindi) and extracts clean topic.
 * - Normalizes common Hinglish / SMS shorthands (`ky` -> `kya`, `kr` -> `kar`, `rhe` -> `rahe`, `kkrh`, `wyd`)
 *   so casual conversation is NEVER sent to Wikipedia / Google News.
 */
internal object GuruIntentRouter {

    private val webImageTagRegex = Regex("""\[WEB_IMAGE\s*:\s*([^\]\n]{2,120})\]""", RegexOption.IGNORE_CASE)
    private val legacyGenerateImageTagRegex = Regex("""\[GENERATE_IMAGE\s*:\s*([^\]\n]{2,600})\]""", RegexOption.IGNORE_CASE)

    private val showRealImagePatterns = listOf(
        Regex(
            """\b(photo|photos|image|images|img|pic|pics|picture|pictures|diagram|diagrams|figure|map|graph|chart|flowchart|tasveer|tasvir|chitra|sketch|illustration)\s*(?:bhi\s+|ko\s+|ke\s+saath\s+)?(dikhao|dikha\s*do|dikhaiye|batao|bhejo|do|de\s*do|dedo|chahiye|lao|la\s*do|show|find|search|fetch|send|banao|bana\s*do|bna\s*do)\b""",
            RegexOption.IGNORE_CASE
        ),
        Regex(
            """\b(show|find|fetch|search|give|send|get|bring)\s+(?:me\s+)?(?:an?\s+|some\s+|real\s+|google\s+|web\s+|clean\s+|labelled\s+|labeled\s+|educational\s+)?(photo|photos|image|images|picture|pictures|pic|diagram|diagrams|map|chart|figure|flowchart|graph)\b""",
            RegexOption.IGNORE_CASE
        ),
        Regex("""\bwith\s+(?:a\s+|real\s+|web\s+)?(diagram|diagrams|photo|image|picture|figure|map)\b""", RegexOption.IGNORE_CASE),
        Regex("""(फोटो|फ़ोटो|इमेज|तस्वीर|चित्र|डायग्राम|नक्शा|मानचित्र).{0,16}(दिखाओ|दिखा\s*दो|दिखाइए|दो|दे\s*दो|चाहिए|भेजो|लाओ|सहित|के\s*साथ)""")
    )

    private val studyVideoPatterns = listOf(
        Regex("""\b(one\s*[- ]?\s*shot|oneshot|1\s*[- ]?\s*shot)\b""", RegexOption.IGNORE_CASE),
        Regex("""\b(video|videos|vedio|vedios|vdo|vdos|vid|youtube|yt)\b""", RegexOption.IGNORE_CASE),
        Regex("""\b(lecture|lectures|lec|playlist|playlists|video\s+tutorial|video\s+class|video\s+link|watch\s+link|recorded\s+class)\b""", RegexOption.IGNORE_CASE),
        Regex("""\b(tutorial|full\s+course|marathon\s+class|revision\s+class|crash\s+course)\s*(link|video|vedio|do|batao|suggest|chahiye|bhejo|dikhao|de\s*do)?\b""", RegexOption.IGNORE_CASE),
        Regex("""(वीडियो|विडियो|वन\s*शॉट|लेक्चर|प्लेलिस्ट|यूट्यूब|क्लास\s*लिंक)""")
    )

    private val videoNegationPatterns = listOf(
        Regex("""\b(no|without|don'?t|do\s+not|not)\s+(video|videos|vedio|youtube|links?)\b""", RegexOption.IGNORE_CASE),
        Regex("""\b(video|vedio)\s*(mat|na|nahi|nhi)\b""", RegexOption.IGNORE_CASE)
    )

    private val deepDiveAnswerPatterns = listOf(
        Regex("""\b(in\s+detail|detailed|full\s+detail|deep\s*dive|comprehensive|complete\s+(guide|notes|chapter|explanation|summary|revision|overview)|exhaustive|thorough|elaborate|full\s+chapter|whole\s+chapter|long\s+answer|essay|10\s*marks?|15\s*marks?|20\s*marks?|research\s+paper|one\s*[- ]?\s*shot\s+notes|masterclass)\b""", RegexOption.IGNORE_CASE),
        Regex("""\b(detail\s*me|details?\s*me|detail\s*mein|vistar\s*se|poora|pura|poori|puri|sab\s*kuch|lamba|bada|achhe?\s*se\s+poora|a\s+to\s+z|step\s+by\s+step\s+complete|full\s+notes|revision\s+notes)\b""", RegexOption.IGNORE_CASE),
        Regex("""\b(1500|2000|2500|3000|3500|4000|4500|5000)\s*(words?|shabd)\b""", RegexOption.IGNORE_CASE),
        Regex("""(विस्तार\s*से|पूरा\s*अध्याय|पूरा\s*चैप्टर|विस्तृत|लॉन्ग\s*आंसर|निबंध|फुल\s*नोट्स|अच्छे\s*से\s*पूरा)""")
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
        """^(hi+|hii+|hello+|hey+|heyy+|hlo+|hlw|hy|yo+|sup|namaste|namaskar|pranam|salaam|salam|thanks|thank\s*you|thx|ok+|okay+|bye+|good\s*(morning|afternoon|evening|night)|gm|gn|haan+|ha+|ji|thik\s*hai|nice|great|awesome|cool)[!.,?\s।]*$""",
        RegexOption.IGNORE_CASE
    )

    private val pureArithmeticRegex = Regex("""^[\d\s+\-*/^()=.%x×÷?]+$""")

    /**
     * Expands common Roman Hinglish / English SMS shorthands into canonical words BEFORE casual
     * conversation detection so inputs like `"ky kar rahe ho"`, `"ky kr rhe h"`, `"kkrh"`, `"wyd"`,
     * `"kese ho"`, `"tm kon ho"` match reliably instead of querying Wikipedia!
     */
    internal fun normalizeCasualShorthand(raw: String): String {
        val lower = raw.trim().lowercase(Locale.US)
            .replace(Regex("""[?!.,।]+"""), " ")
            .replace(Regex("""\s+"""), " ")
            .trim()
        if (lower.isEmpty()) return ""
        val tokenMap = mapOf(
            "ky" to "kya",
            "kyaa" to "kya",
            "kr" to "kar",
            "kro" to "karo",
            "krte" to "karte",
            "krta" to "karta",
            "krti" to "karti",
            "rha" to "raha",
            "rhe" to "rahe",
            "rhi" to "rahi",
            "tm" to "tum",
            "tumh" to "tumhe",
            "ap" to "aap",
            "kon" to "kaun",
            "kese" to "kaise",
            "kesi" to "kaisi",
            "kesa" to "kaisa",
            "kaisa" to "kaisa",
            "bta" to "bata",
            "btao" to "batao",
            "btaiye" to "bataiye",
            "nhi" to "nahi",
            "nai" to "nahi",
            "ni" to "nahi",
            "hn" to "haan",
            "hm" to "hum",
            "mai" to "main",
            "h" to "hai",
            "hu" to "hoon",
            "thk" to "thik",
            "tik" to "thik",
            "sb" to "sab",
            "kch" to "kuch",
            "khna" to "khana",
            "bhi" to "bhi",
            "u" to "you",
            "ur" to "your",
            "r" to "are",
            "hw" to "how",
            "wat" to "what",
            "wht" to "what",
            "abt" to "about",
            "doin" to "doing",
            "nthg" to "nothing",
            "nm" to "nothing much",
            "kkrh" to "kya kar rahe ho",
            "kkr" to "kya kar rahe",
            "wyd" to "what are you doing",
            "hru" to "how are you",
            "wbu" to "what about you",
            "hyd" to "how are you doing",
            "wru" to "where are you",
            "sry" to "sorry",
            "plz" to "please",
            "pls" to "please",
            "hlw" to "hello",
            "hy" to "hi",
            "tq" to "thanks",
            "ty" to "thanks",
            "gn" to "good night",
            "gm" to "good morning"
        )
        return lower.split(' ')
            .filter { it.isNotBlank() }
            .joinToString(" ") { tok -> tokenMap[tok] ?: tok }
    }

    private val imageGenExclusionRegex = Regex(
        """\b(how\s+to|kaise\s+banay|kaise\s+banate|python|code|matplotlib|html|css|javascript|pdf|slides|pptx|mcq|quiz|summarize|explain|define|samjhao|samjhaao|kya\s+hota|what\s+is)\b""",
        RegexOption.IGNORE_CASE
    )

    private val pureOpticsTheoryRegex = Regex(
        """\b(image\s+formation|focal\s+length\s+numerical|mirror\s+formula|lens\s+formula|power\s+of\s+lens|magnification\s+formula)\b""",
        RegexOption.IGNORE_CASE
    )

    /**
     * Returns true when the user explicitly asks to **generate / draw / plot an image, textbook
     * diagram, physics ray diagram, math graph, timeline, or flowchart** (English, Hinglish, Hindi),
     * while skipping "how to" / coding / PDF / explain / pure theory questions.
     */
    fun isExplicitImageGenerationRequest(prompt: String): Boolean {
        val clean = prompt.trim()
        if (clean.length < 4) return false
        if (Regex("""^/(imagine|draw|paint|img|image|diagram|graph)\s+\S""", RegexOption.IGNORE_CASE).containsMatchIn(clean)) {
            return true
        }
        // Pencil / hand-drawn sketch requests are always generation requests — they bypass the
        // generic "how to" exclusions because the user explicitly wants the drawing made.
        if (isPencilSketchRequest(clean)) return true
        if (imageGenExclusionRegex.containsMatchIn(clean)) return false
        val asksCreateVerb = Regex(
            """\b(generate|create|draw|paint|make|render|design|plot|sketch|banao|bana\s*do|bna\s*do|banaye|bnaye|bana\s*kar\s*do|create\s+karo|draw\s+karo|plot\s+karo|generate\s+karo|generate\s+kar\s*do)\b|बनाओ|बना\s*दो|बनाइए|बनाएं|जनरेट\s*करो""",
            RegexOption.IGNORE_CASE
        ).containsMatchIn(clean)
        if (!asksCreateVerb) return false
        if (pureOpticsTheoryRegex.containsMatchIn(clean) && !Regex("""\b(ray\s+diagram|diagram|draw|banao|bana\s*do)\b""", RegexOption.IGNORE_CASE).containsMatchIn(clean)) {
            return false
        }
        val nounGroup = """(ray\s+diagram|circuit\s+diagram|block\s+diagram|venn\s+diagram|free\s+body\s+diagram|mind\s+map|bar\s+graph|line\s+graph|pie\s+chart|flow\s*chart|time\s*line|image|photo|picture|pic|illustration|art|artwork|wallpaper|logo|poster|sketch|anime|cartoon|portrait|diagram|graph|graaf|chart|histogram|map|tasveer|tasvir|chitra|aarekh)"""
        return Regex(
            """\b(generate|create|draw|paint|make|render|design|plot|sketch)\s+(?:me\s+)?(?:an?\s+)?(?:hd\s+|4k\s+|realistic\s+|detailed\s+|clean\s+|simple\s+|clear\s+|labeled\s+|labelled\s+|2d\s+|ncert\s+|textbook\s+|study\s+|ai\s+)?$nounGroup\b""",
            RegexOption.IGNORE_CASE
        ).containsMatchIn(clean) ||
            Regex(
                """\b(?:ai\s+|labeled\s+|labelled\s+|2d\s+)?$nounGroup\s+(?:of\s+.{1,40}\s+)?(generate|banao|bana\s*do|bna\s*do|banaye|bnaye|bana\s*kar\s*do|create\s+karo|draw\s+karo|plot\s+karo)\b""",
                RegexOption.IGNORE_CASE
            ).containsMatchIn(clean) ||
            Regex(
                """\b(banao|bana\s*do|bna\s*do|generate\s+karo|draw|plot)\b.{0,40}\b$nounGroup\b""",
                RegexOption.IGNORE_CASE
            ).containsMatchIn(clean) ||
            Regex(
                """\bplot\s+(?:the\s+)?(?:equation\s+|function\s+|curve\s+)?(?:y|f\s*\(\s*x\s*\)|x)\s*=""",
                RegexOption.IGNORE_CASE
            ).containsMatchIn(clean) ||
            Regex("""(?:इमेज|फोटो|फ़ोटो|तस्वीर|चित्र|आरेख|डायग्राम|रे\s*डायग्राम|किरण\s*आरेख|ग्राफ|फ्लोचार्ट|टाइमलाइन|मानचित्र|पोस्टर|लोगो|वॉलपेपर)\s*(?:बनाओ|बना\s*दो|बनाइए|जनरेट\s*करो|बनाएं)""").containsMatchIn(clean)
    }

    /**
     * True when the user is asking for a PENCIL / hand-drawn SKETCH of something
     * (e.g. "human body ka pencil sketch banao", "draw a hand-drawn diagram").
     * Such requests must be DRAWN by the app (image generation / vector renderer with a
     * graphite look) — never answered by fetching a colorful stock/NCERT photo.
     */
    fun isPencilSketchRequest(prompt: String): Boolean {
        val clean = prompt.trim()
        if (clean.length < 4) return false
        // Sketch-notes / mind-map revision cards are a different feature.
        if (isSketchNotesRequest(clean)) return false
        val wantsCreate = Regex(
            """\b(banao|bana\s*do|bna\s*do|banaye|bnaye|bana\s*karo|create\s*karo|draw|make|create|render|kaise\s+banaye?|kaise\s+banau|how\s+to\s+draw)\b|बनाओ|बना\s*दो|बनाइए""",
            RegexOption.IGNORE_CASE
        ).containsMatchIn(clean)
        if (!wantsCreate) return false
        val sketchOrPencil = Regex(
            """\b(pencil|graphite|hand[-\s]?drawn|charcoal|sketch|sketching|outline)\b|पेंसिल|स्केच|हाथ\s+से""",
            RegexOption.IGNORE_CASE
        ).containsMatchIn(clean)
        return sketchOrPencil
    }

    /** Cleans trigger prefixes like `/imagine ` or `/diagram ` so the generator gets a crisp prompt. */
    fun extractImageGenerationPrompt(prompt: String): String {
        val clean = prompt.trim()
        return clean
            .replace(Regex("""^/(imagine|draw|paint|img|image|diagram|graph)\s+""", RegexOption.IGNORE_CASE), "")
            .trim()
            .ifBlank { clean }
    }

    /** Alias kept for compatibility with existing callers/tests. */
    fun isLegacyAiArtPrompt(prompt: String): Boolean = isExplicitImageGenerationRequest(prompt)

    /** Strips any stray legacy `[GENERATE_IMAGE: ...]` tags defensively from LLM replies. */
    fun stripLegacyGenerateImageTags(aiResponse: String): String =
        legacyGenerateImageTagRegex.replace(aiResponse, "")
            .replace(Regex("""\n{3,}"""), "\n\n")
            .trim()

    fun isExplicitShowRealImageRequest(prompt: String): Boolean {
        val clean = prompt.trim()
        return clean.isNotEmpty() && showRealImagePatterns.any { it.containsMatchIn(clean) }
    }

    /** Returns true when user asks for a study video, one-shot lecture, playlist, or tutorial link. */
    fun isStudyVideoRequest(prompt: String): Boolean {
        val clean = prompt.trim()
        if (clean.length < 3) return false
        if (videoNegationPatterns.any { it.containsMatchIn(clean) }) return false
        return studyVideoPatterns.any { it.containsMatchIn(clean) }
    }

    /** Extracts a focused search query for video discovery (preserving "one shot" when asked). */
    fun extractVideoTopicQuery(prompt: String): String {
        val clean = prompt.trim()
        val wantsOneShot = Regex("""\b(one\s*[- ]?\s*shot|oneshot|1\s*[- ]?\s*shot)\b|वन\s*शॉट""", RegexOption.IGNORE_CASE)
            .containsMatchIn(clean)
        var core = clean
            .replace(
                Regex(
                    """\b(please|plz|pls|bhai|bro|sir|guru|ai|mujhe|mujhko|mere\s+ko|can\s+you|could\s+you|give\s+me|send\s+me|find\s+me|share|provide|suggest|recommend|show\s+me|search|link|links|url|dikhao|dikha\s*do|bhejo|bhej\s*do|batao|bata\s*do|dedo|de\s*do|do|dijiye|chahiye|chahie|wala|wali|ke\s+liye|ka|ki|ke|ko|par|pe|related|se|is\s+topic|kaha|kahan|maujood|available|hai|hain|ho|milega|milegi|best|good|achha|accha|badhiya|top|video|videos|vedio|vedios|vdo|vdos|vid|youtube|yt)\b""",
                    RegexOption.IGNORE_CASE
                ),
                " "
            )
            .replace(
                Regex("""(कृपया|मुझे|दो|दे\s*दो|दीजिए|भेजो|बताओ|दिखाओ|चाहिए|लिंक|वीडियो|विडियो|यूट्यूब|का|की|के|को|से|कहाँ|मौजूद|है|हैं|बेस्ट|अच्छा|संबंधित)"""),
                " "
            )
            .replace(Regex("""[?!.,।]+"""), " ")
            .replace(Regex("""\s+"""), " ")
            .trim()
        if (core.length < 2) {
            core = clean.replace(Regex("""[?!.,।]+"""), " ").trim()
        }
        val base = core.take(100)
        return when {
            wantsOneShot && !base.lowercase(Locale.US).contains("one shot") && !base.lowercase(Locale.US).contains("oneshot") ->
                "$base one shot lecture"
            wantsOneShot -> "$base lecture"
            else -> "$base lecture"
        }.trim().take(120)
    }

    /** Returns true when the user asks for an exhaustive, in-depth explanation. */
    fun wantsLongDetailedAnswer(prompt: String): Boolean {
        val clean = prompt.trim()
        if (clean.isEmpty()) return false
        if (GuruWordLimit.countWords(clean) >= 120) return true
        return deepDiveAnswerPatterns.any { it.containsMatchIn(clean) }
    }

    private val syllabusOrExamPatternPatterns = listOf(
        Regex("""(?i)\bsyllabus\b"""),
        Regex("""(?i)\b(marking|mark)\s*scheme\b"""),
        Regex("""(?i)\bexam\s*(pattern|structure)\b|\bpaper\s*(pattern|structure|design)\b|\bblueprint\b"""),
        Regex("""(?i)\bquestion\s*paper\s*(format|design)\b"""),
        Regex("""पाठ्यक्रम|सिलेबस|मार्किंग\s*स्कीम|परीक्षा\s*पैटर्न|पेपर\s*पैटर्न""")
    )

    /** Detects when the student is asking about their board's syllabus, marking scheme or exam/paper pattern. */
    fun isSyllabusOrExamPatternRequest(prompt: String): Boolean {
        val clean = prompt.trim()
        if (clean.length < 4) return false
        return syllabusOrExamPatternPatterns.any { it.containsMatchIn(clean) }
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

    private val casualConversationPatterns = listOf(
        // Greetings & goodbyes (English, Hinglish, Hindi)
        Regex("""^(hi+|hii+|hello+|hey+|heyy+|hlo+|yo+|sup|namaste|namaskar|pranam|salaam|salam|ram\s*ram|radhe\s*radhe|good\s*(morning|afternoon|evening|night|day)|morning|bye+|byee+|goodbye|see\s*you|take\s*care|alvida|tata)(\s+(bhai|bro|dost|yaar|friend|sir|ji|guru|tutor|ai|buddy|mate|gemini|chatgpt))?$""", RegexOption.IGNORE_CASE),
        // Everyday wellbeing & "what are you doing?" (covers "ky kar rahe ho", "kkrh", "wyd", "aur batao", etc. after shorthand normalization)
        Regex("""^(?:(?:hi+|hello+|hey+|hlo+|yo+|namaste|namaskar|pranam|are|arey|bro|bhai|yaar|dost|ji|sir|accha|achha|acha|aur|to|toh|ab|abhi|tum|aap|tu|good\s*(?:morning|evening|afternoon))\s+)*(how\s+are\s+you(\s+doing)?|how'?s\s+it\s+going|what\s+are\s+you\s+doing(\s+right\s+now|\s+now)?|what'?s\s+up|wassup|what\s+about\s+you|how\s+do\s+you\s+do|are\s+you\s+(ok|okay|fine|good|there|real|alive|free|busy|awake|smart)|kaise\s+ho|kaisi\s+ho|kaisa\s+hai|kaise\s+hain|kya\s+haal(\s+hai|\s+chaal|\s+chal)?|haal\s+chaal|kya\s+chal\s+raha(\s+hai)?|batao(\s+kya\s+chal\s+raha(\s+hai)?)?|aur\s+batao|aur\s+sunao|sunao|sab\s+(thik|theek|badhiya|badiya|mast)(\s+hai)?|kya\s+kar\s+rahe(\s+ho|\s+hain)?|kya\s+kar\s+rahi(\s+ho)?|kya\s+kar\s+raha(\s+hai)?|kya\s+ho\s+raha(\s+hai)?|free\s+ho(\s+kya)?|busy\s+ho(\s+kya)?|jag\s+rahe\s+ho|so\s+gaye(\s+kya)?|khana\s+kha(ya|\s+liya)(\s+kya)?|kya\s+khaya|kuch\s+nahi|nothing\s+much|bas\s+(thik|theek|aise\s+hi|timepass|chill))(\s+(bhai|bro|yaar|dost|ji|sir|abhi|aaj|hai|ho|kya|tum|aap))?$""", RegexOption.IGNORE_CASE),
        // Hindi Devanagari casual phrases
        Regex("""^(?:(?:नमस्ते|नमस्कार|प्रणाम|हैलो|हेलो|हाय|अरे|भाई|दोस्त|जी|और|तुम|आप)[,!\s]+)*(नमस्ते|नमस्कार|प्रणाम|हैलो|हेलो|हाय|कैसे\s*हो|कैसी\s*हो|आप\s*कैसे\s*हैं|तुम\s*कैसे\s*हो|क्या\s*हाल\s*है|क्या\s*चल\s*रहा\s*है|क्या\s*कर\s*रहे\s*हो|क्या\s*कर\s*रही\s*हो|खाना\s*खाया|कुछ\s*नहीं|और\s*बताओ|और\s*सुनाओ|तुम\s*कौन\s*हो|आप\s*कौन\s*हैं|तुम्हारा\s*नाम\s*क्या\s*है|धन्यवाद|शुक्रिया|ठीक\s*है|अच्छा|हाँ|जी|बाय|शुभ\s*रात्रि|सुप्रभात)[!.,?\s।]*$"""),
        // Assistant identity, origin & personal chitchat
        Regex("""^(?:(?:hi+|hello+|hey+|hlo+|bhai|yaar|accha|achha|acha|batao)\s+)*(who\s+are\s+you|what\s+is\s+your\s+name|what'?s\s+your\s+name|introduce\s+yourself|tell\s+me\s+about\s+yourself|who\s+made\s+you|who\s+created\s+you|where\s+are\s+you\s+from|how\s+old\s+are\s+you|are\s+you\s+(human|robot|ai|boy|girl)|will\s+you\s+be\s+my\s+friend|tum\s+kaun\s+ho|tu\s+kaun\s+hai|aap\s+kaun\s+ho|aap\s+kaun\s+hain|tumhara\s+naam(\s+kya\s+hai)?|aapka\s+naam(\s+kya\s+hai)?|tera\s+naam(\s+kya\s+hai)?|kaha\s+se\s+ho|kahan\s+se\s+ho|tum\s+kaha\s+rehte\s+ho|tum\s+ladka\s+ho\s+ya\s+ladki|mere\s+dost\s+banoge|mera\s+dost\s+banoge|apne\s+baare\s+me(\s+batao)?|kya\s+kar\s+sakte\s+ho|tum\s+kya\s+kya\s+kar\s+sakte\s+ho|what\s+can\s+you\s+do|can\s+we\s+(talk|chat)|let'?s\s+(talk|chat)|mujhse\s+baat\s+karo|baat\s+karo|thodi\s+baat\s+kare|i\s+love\s+you|love\s+you|miss\s+you|i\s+miss\s+you|you\s+are\s+(awesome|good|great|smart|best|nice|funny))$""", RegexOption.IGNORE_CASE),
        // Gratitude, short reactions & affirmations
        Regex("""^(thanks?(\s+you|\s+a\s+lot|\s+so\s+much|\s+bhai|\s+bro|\s+yaar)?|thank\s+you(\s+so\s+much|\s+very\s+much)?|thx|tysm|shukriya|dhanyawad|dhanyavaad|welcome|most\s+welcome|no\s+problem|np|ok+|okay+|okk+|alright|got\s+it|understood|samajh\s+(gaya|gayi|aa\s+gaya|aa\s+gayi)|haan+|ha+|ji|yes|yep|yeah|nahi|no|nope|nice|great|awesome|cool|super|good|very\s+good|good\s+job|well\s+done|badhiya|badiya|mast|sahi(\s+hai)?|thik(\s+hai)?|theek(\s+hai)?|main\s+(bhi\s+)?(thik|theek|badhiya|mast|good|fine)(\s+hoon|\s+hai)?|i\s+am\s+(also\s+)?(good|fine|great|okay|ok)|accha|achha|acha|wow|hmm+|hmmm+|hehe+|haha+|lol|lmao|sorry|my\s+bad|maaf\s+karo|koi\s+baat\s+nahi|kuch\s+khaas\s+nahi|pagal\s+ho(\s+kya)?|galat\s+bol\s+rahe\s+ho)$""", RegexOption.IGNORE_CASE),
        // Feelings, motivation, casual boredom, jokes & shayari
        Regex("""\b(i\s+am|i'?m|main|mai|mujhe|mujhko)\s+(feeling\s+)?(so\s+|very\s+|bahut\s+|bohot\s+|thoda\s+)?(bored|bore\s+ho|sad|udaas|udas|tired|thak\s+gaya|thak\s+gayi|stressed|tension|demotivated|lonely|akela|happy|khush|nervous|sleepy|neend\s+aa|dar\s+lag)\b""", RegexOption.IGNORE_CASE),
        Regex("""\b(motivate\s+me|need\s+motivation|give\s+me\s+motivation|padhai\s+me(in)?\s+man\s+nahi|focus\s+nahi\s+ho\s+raha|tell\s+me\s+a\s+joke|ek\s+joke\s+sunao|joke\s+sunao|chutkula|shayari\s+sunao|ek\s+shayari)\b""", RegexOption.IGNORE_CASE),
        Regex("""^(my\s+name\s+is|i\s+am|mera\s+naam|mai\s+hoon|main\s+hoon)\s+[\p{L}]{2,24}(\s+hai|\s+hoon)?$""", RegexOption.IGNORE_CASE)
    )

    private val webImageNegationPatterns = listOf(
        Regex("""\b(no|without|don'?t\s+(?:show|add|send|attach|include)|do\s+not\s+(?:show|add|send|attach|include))\s+(?:any\s+|me\s+)?(web\s+|real\s+)?(images?|photos?|pics?|pictures?|diagrams?)\b""", RegexOption.IGNORE_CASE),
        Regex("""\b(bina|no)\s+(photo|image|pic|picture|diagram|tasveer|chitra)\b""", RegexOption.IGNORE_CASE),
        Regex("""\b(photo|image|pic|picture|diagram|tasveer|chitra)\s*(mat|na|nahi|nahin)\s*(dikhao|bhejo|lao|lagao|do|chahiye)\b""", RegexOption.IGNORE_CASE),
        Regex("""(फोटो|इमेज|तस्वीर|चित्र|डायग्राम)\s*(मत|न|नहीं)\s*(दिखाओ|भेजो|लाओ|लगाओ|दो|चाहिए)""")
    )

    private val knownVisualConceptKeywords = listOf(
        "purn antarik parvartan", "poorn antarik paravartan", "पूर्ण आंतरिक परावर्तन",
        "total internal reflection",
        "prakash sanshleshan", "प्रकाश संश्लेषण", "photosynthesis",
        "prakash ka apvartan", "refraction of light",
        "prakash ka paravartan", "reflection of light",
        "manav hriday", "मानव हृदय", "human heart", "heart anatomy", "heart structure",
        "manav mastishk", "मानव मस्तिष्क", "human brain", "brain anatomy", "brain structure",
        "pachan tantra", "पाचन तंत्र", "digestive system",
        "shwasan tantra", "श्वसन तंत्र", "respiratory system",
        "nervous system", "tantrika tantra", "तंत्रिका तंत्र",
        "circulatory system", "excretory system", "skeletal system", "muscular system",
        "saur mandal", "सौर मंडल", "solar system",
        "jal chakra", "जल चक्र", "water cycle", "carbon cycle", "nitrogen cycle", "rock cycle",
        "parmanu sanrachna", "atomic structure", "bohr model", "periodic table",
        "vidyut chumbakiya preran", "electromagnetic induction",
        "ohm ka niyam", "circuit diagram", "electric circuit", "wheatstone bridge",
        "koshika", "कोशिका", "animal cell", "plant cell", "cell structure", "eukaryotic cell", "prokaryotic cell",
        "dna double helix", "structure of dna", "dna structure", "benzene structure",
        "mitochondria", "mitochondrion", "chloroplast", "nephron", "neuron", "synapse", "reflex arc",
        "human eye", "मानव नेत्र", "human ear", "parts of a flower", "parts of flower", "flower structure",
        "prism dispersion", "dispersion of light", "varn vikshepan", "concave mirror", "convex lens", "ray diagram",
        "layers of earth", "layers of the earth", "volcano structure", "tectonic plates", "greenhouse effect",
        "food chain", "food web", "mitosis", "meiosis", "world map", "india map", "map of ",
        "dc motor", "ac generator", "transformer diagram", "p-n junction", "logic gates"
    )

    private val visualContextTriggerRegex = Regex(
        """\b(diagram|anatomy|structure\s+of|cross\s*section|ray\s+diagram|circuit|flowchart|labelled|labeled|sketch\s+of|map\s+of|monument|landmark|taj\s+mahal|red\s+fort|qutub\s+minar|eiffel\s+tower|pyramids?)\b""",
        RegexOption.IGNORE_CASE
    )

    private val nonVisualTopicRegex = Regex(
        """\b(code|coding|program|python|java|kotlin|javascript|html|css|sql|bug|error|regex|algorithm|email|letter|application|essay|speech|poem|story|joke|shayari|quote|caption|bio|resume|translate|translation|grammar|tense|synonym|antonym|meaning\s+of|full\s+form|solve|calculate|differentiate|integrate|factorise|factorize|equation|timetable|routine|schedule|advice|tips|motivate|motivation|salary|price|news|score|date|time|weather)\b""",
        RegexOption.IGNORE_CASE
    )

    /** Returns true for everyday casual chat, greetings, shorthand Hinglish, feelings, jokes, or small talk. */
    fun isCasualConversation(prompt: String): Boolean {
        val clean = prompt.trim()
        if (clean.isEmpty()) return true
        if (trivialGreetingRegex.matches(clean)) return true
        // Explicit factual / video / search signals always win as non-casual
        if (Regex(
                """\b(latest|news|update|search|google|wikipedia|formula|diagram|explain|define|pdf|slides|video|vedio|youtube|lecture|one\s*shot|oneshot|mission|isro|president|prime\s+minister|capital\s+of|theorem|equation|photosynthesis|gravity|newton|physics|chemistry|biology|math|history|geography|coding|python|java|kotlin|exam\s+syllabus)\b""",
                RegexOption.IGNORE_CASE
            ).containsMatchIn(clean)
        ) {
            return false
        }
        val normalized = normalizeCasualShorthand(clean)
        if (casualConversationPatterns.any { it.containsMatchIn(clean) || it.containsMatchIn(normalized) }) {
            return true
        }
        if (Regex(
                """^(?:main|hum|i\s+am|i'm)\s+(?:bhi\s+)?(?:thik|theek|badhiya|badiya|mast|sahi|fine|good|great|ok|okay)\b""",
                RegexOption.IGNORE_CASE
            ).containsMatchIn(normalized)
        ) {
            return true
        }
        return false
    }

    /**
     * Secondary heuristic to catch short personal chitchat that doesn't match a fixed regex
     * (e.g., "tumne aaj subah kya piya", "bro kal kya scene hai") so Wikipedia/Google News is
     * NEVER dumped on it as an irrelevant song/movie article!
     */
    internal fun looksLikePersonalChitchatWithoutStudyTopic(prompt: String): Boolean {
        val norm = normalizeCasualShorthand(prompt)
        val tokens = norm.split(' ').filter { it.isNotBlank() }
        if (tokens.isEmpty() || tokens.size > 9) return false
        val hasPersonalPronoun = tokens.any {
            it in setOf("tum", "tu", "aap", "tumhara", "aapka", "tera", "tumne", "aapne", "main", "mai", "mera", "meri", "hum", "bhai", "bro", "yaar", "dost", "you", "your", "i", "me")
        }
        val contentWords = extractSignificantTopicTokens(prompt)
        // If message is purely conversational pronouns/filler verbs (0–1 non-stopword tokens), don't hit Wikipedia!
        return hasPersonalPronoun && contentWords.isEmpty()
    }

    private val searchStopwords = setOf(
        "kya", "ky", "kar", "kr", "karo", "karte", "karta", "karti", "kiya", "raha", "rahe", "rahi", "rha", "rhe", "rhi",
        "ho", "hai", "hain", "h", "hu", "hoon", "tha", "the", "thi", "hoga", "hogi", "honge", "gaya", "gayi", "gaye",
        "tum", "tm", "tu", "aap", "ap", "tumhara", "aapka", "tera", "tumne", "aapne", "tumko", "tumhe", "tujhe",
        "main", "mai", "mera", "meri", "mere", "mujhe", "mujhko", "hum", "hamara", "unka", "uska", "ye", "yeh", "wo", "woh", "is", "iss", "us",
        "ka", "ki", "ke", "ko", "se", "me", "mein", "par", "pe", "tak", "bhi", "hi", "to", "toh", "aur", "ya", "aur", "nahi", "nhi", "nai", "na", "mat", "haan", "ha", "ji",
        "kaise", "kaisi", "kaisa", "kese", "kaun", "kon", "kab", "kaha", "kahan", "kyu", "kyun", "kitna", "kitne",
        "bata", "batao", "bataiye", "btao", "samjhao", "samjhaao", "samjhaiye", "sunao", "bolo", "bol", "dekho", "dikhao", "do", "de", "dedo", "dijiye", "chahiye", "milega",
        "aaj", "kal", "ab", "abhi", "phir", "fir", "bas", "sab", "kuch", "bahut", "bohot", "thoda", "zyada", "jyada",
        "achha", "accha", "acha", "badhiya", "badiya", "mast", "thik", "theek", "sahi", "bhai", "bro", "yaar", "dost", "sir", "please", "pls", "plz",
        "are", "arey", "arre", "abe", "oye", "ok", "okay", "haal", "chaal", "chal", "baat", "scene", "khana", "khaya", "piya", "so", "jag", "free", "busy",
        "what", "who", "when", "where", "why", "how", "is", "are", "am", "was", "were", "be", "been", "being", "do", "does", "did", "doing", "done",
        "have", "has", "had", "will", "would", "can", "could", "should", "may", "might", "must",
        "the", "a", "an", "and", "or", "but", "if", "in", "on", "at", "to", "for", "of", "with", "by", "from", "about", "into", "as", "it", "its",
        "this", "that", "these", "those", "i", "me", "my", "you", "your", "we", "our", "they", "them", "he", "she", "him", "her",
        "just", "very", "so", "too", "also", "now", "today", "here", "there", "tell", "explain", "define", "give", "show", "make", "write", "help", "know", "want", "need", "like", "good", "best", "fine", "hey", "hi", "hello", "nothing", "much", "something", "anything"
    )

    /** Returns meaningful subject/topic words (excluding Hindi/Hinglish/English conversational stopwords). */
    internal fun extractSignificantTopicTokens(query: String): List<String> {
        val norm = normalizeCasualShorthand(query)
        return Regex("""[\p{L}\p{N}]{2,}""")
            .findAll(norm)
            .map { it.value.lowercase(Locale.US) }
            .filter { it !in searchStopwords && (it.length >= 3 || it.any { c -> c.isDigit() } || it in setOf("ai", "ml", "os", "db", "ph", "ac", "dc", "uv", "ir", "si", "uk", "us", "up", "gk")) }
            .distinct()
            .toList()
    }

    /** Returns true when user explicitly requested NO real web images/photos. */
    fun isWebImageNegated(prompt: String): Boolean {
        val clean = prompt.trim()
        return clean.isNotEmpty() && webImageNegationPatterns.any { it.containsMatchIn(clean) }
    }

    /** Returns true ONLY for concrete textbook visual concepts where a diagram genuinely helps. */
    fun isKnownVisualDiagramConcept(prompt: String): Boolean {
        val lower = prompt.trim().lowercase()
        if (lower.length < 3) return false
        if (nonVisualTopicRegex.containsMatchIn(lower) && !visualContextTriggerRegex.containsMatchIn(lower)) {
            return false
        }
        return knownVisualConceptKeywords.any { lower.contains(it) }
    }

    /** Graphs and visual notes must be constructed from the student's material, not stock photos. */
    fun isGraphDrawRequest(prompt: String): Boolean {
        val clean = prompt.trim()
        if (Regex("""(?i)\b(?:do not|don't|without|mat)\s+(?:draw|plot|show|make)\s+(?:a\s+)?graph\b""").containsMatchIn(clean)) return false
        if (!Regex("""(?i)\b(graph|graaf|plot|plotting|coordinate\s+plane|curve|parabola)\b|ग्राफ|आलेख|रेखाचित्र""").containsMatchIn(clean)) return false
        val drawing = Regex("""(?i)\b(draw|plot|plotting|sketch|make|create|show|generate|banao|bana|bnao|dikhao|iska|previous|this)\b|बनाओ|बनाइए|बना\s*दो|दिखाओ""")
        val math = Regex("""(?i)(?:\b[xy]\s*(?:[=<>^]|²|³))|\b(?:sin|cos|tan|sqrt)\s*\(""")
        return drawing.containsMatchIn(clean) || math.containsMatchIn(clean) || clean.equals("graph", ignoreCase = true)
    }

    fun isSketchNotesRequest(prompt: String): Boolean =
        Regex("""(?i)\b(sketch\s*notes?|sketchnotes?|mind\s*map|mindmap)\b|(?:sketch|sketching|चित्र|स्केच).{0,35}(?:notes?|नोट्स)|(?:notes?|नोट्स).{0,35}(?:sketch|चित्र|स्केच)|माइंड\s*मैप""").containsMatchIn(prompt)

    private val genericImageTerms = setOf(
        "image", "images", "photo", "photos", "picture", "pictures", "pic", "diagram", "diagrams", "figure",
        "illustration", "sketch", "drawing", "draw", "graph", "plot", "chart", "notes", "mind", "map",
        "labelled", "labeled", "educational", "study", "school", "class", "concept", "real", "structure",
        "banao", "bana", "dikhaiye", "dikha", "bhejo", "chitra", "tasveer", "show", "find", "explain",
        "human", "anatomy", "system", "parts", "structure", "science", "biology", "physics", "chemistry",
        "lesson", "topic", "chapter", "example", "examples", "learn", "learning", "educational"
    )

    private fun imageTopicTokens(text: String): Set<String> = extractSignificantTopicTokens(text)
        .filter { it !in genericImageTerms }
        .map { if (it.startsWith("mitochondri")) "mitochondri" else it }
        .toSet()

    internal fun isRelevantStudyImageQuery(prompt: String, query: String): Boolean {
        val wanted = imageTopicTokens(expandConceptQueryForImages(prompt).ifBlank { prompt })
        val offered = imageTopicTokens(query)
        if (wanted.isEmpty() || offered.isEmpty()) return false
        return wanted.any { it in offered }
    }

    internal fun isRelevantStudyImage(query: String, image: GuruWebImage): Boolean {
        val wanted = imageTopicTokens(expandConceptQueryForImages(query).ifBlank { query })
        if (wanted.isEmpty()) return false
        val url = runCatching { java.net.URLDecoder.decode(image.imageUrl + " " + image.sourceUrl, "UTF-8") }
            .getOrDefault(image.imageUrl + " " + image.sourceUrl)
        val offered = imageTopicTokens(image.title + " " + url.replace(Regex("""[_%+./-]"""), " "))
        // A generic title/URL is not enough evidence to attach a possibly unrelated image.
        return wanted.any { it in offered }
    }

    /**
     * Strict gate deciding whether real educational web photos/diagrams should be fetched & attached.
     * Prevents spamming random web images on casual chat, general Q&A, math, coding, or news.
     */
    fun shouldAttachRealWebImages(
        prompt: String,
        aiImageTagQueries: List<String> = emptyList()
    ): Boolean {
        val clean = prompt.trim()
        if (clean.isEmpty()) return false
        if (isWebImageNegated(clean)) return false
        if (isGraphDrawRequest(clean) || isSketchNotesRequest(clean)) return false
        // Pencil/hand-drawn sketch = a DRAWING request — never satisfy it with a fetched photo.
        if (isPencilSketchRequest(clean)) return false
        if (isExplicitShowRealImageRequest(clean)) return true
        if (isCasualConversation(clean)) return false
        if (pureArithmeticRegex.matches(clean)) return false
        if (isKnownVisualDiagramConcept(clean)) return true
        if (!nonVisualTopicRegex.containsMatchIn(clean) &&
            aiImageTagQueries.any { isRelevantStudyImageQuery(clean, it) }) {
            return true
        }
        return false
    }

    private val mathOrWorksheetSolveRegex = Regex(
        """(?i)^\s*(?:please\s+|plz\s+|ab\s+)?(?:solve|simplify|factori[sz]e|evaluate|calculate|differentiate|integrate|expand|compute|find\s+(?:the\s+value\s+of\s+)?[a-z]\b|q\.?\s*\d+|\d+\s*(?:ka|ki|ke|का|की|के)\s*\d+|is(?:a)?me\b|question\s*\d+|part\s*\(?[a-z0-9ivx]+\)?)"""
    )

    private val photoFollowUpHintRegex = Regex(
        """(?i)\b(photo|pic|picture|image|screenshot|page|sheet|paper|isame|isme|is\s+me|uska|iska|next\s+question|agla|baki|baaki|solve|part|subpart|hal\s+karo|question\s*\d+|q\.?\s*\d+|\d+\s*(?:ka|ki|ke))\b|(?:फोटो|तस्वीर|प्रश्न|हल|इसमें|अगला)"""
    )

    private val explicitWebCueRegex = Regex(
        """(?i)\b(search|web|google|latest|today|current|news|recent|live|price|weather|score|update|2025|2026)\b"""
    )

    /** True when a follow-up text prompt likely refers to a recently attached photo in the same chat. */
    fun looksLikePhotoFollowUp(prompt: String): Boolean {
        val clean = prompt.trim()
        if (clean.isEmpty()) return false
        if (explicitWebCueRegex.containsMatchIn(clean)) return false
        return photoFollowUpHintRegex.containsMatchIn(clean) ||
            clean.length <= 45 && Regex("""\d""").containsMatchIn(clean)
    }

    /** Determines whether auto web search should enrich the prompt (skips casual chat, greetings & math). */
    fun shouldAutoWebSearch(prompt: String, hasAttachedDocument: Boolean, hasAttachedImage: Boolean): Boolean {
        val clean = prompt.trim()
        if (clean.length < 4) return false
        if (isGraphDrawRequest(clean) || isSketchNotesRequest(clean)) return false
        // Sketch requests are drawn locally — no web grounding needed for them.
        if (isPencilSketchRequest(clean)) return false
        if (hasAttachedDocument || hasAttachedImage) {
            return explicitWebCueRegex.containsMatchIn(clean)
        }
        if (trivialGreetingRegex.matches(clean)) return false
        if (isLegacyAiArtPrompt(clean)) return false
        if (isCasualConversation(clean)) return false
        if (looksLikePersonalChitchatWithoutStudyTopic(clean)) return false
        if (pureArithmeticRegex.matches(clean)) return false
        if (mathOrWorksheetSolveRegex.containsMatchIn(clean) && !explicitWebCueRegex.containsMatchIn(clean)) {
            return false
        }
        return true
    }

    /**
     * Extracts `[WEB_IMAGE: ...]` tags suggested by the AI and returns `(cleanVisibleText, listOfQueries)`.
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
     * Maps common Hindi / Hinglish study topics to canonical English terms so free
     * Wikimedia / Wikipedia / Openverse search yields accurate diagrams & photos.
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
            "मानव मस्तिष्क" to "Human brain anatomy",
            "manav netra" to "Human eye anatomy",
            "मानव नेत्र" to "Human eye anatomy",
            "pachan tantra" to "Human digestive system",
            "पाचन तंत्र" to "Human digestive system",
            "shwasan tantra" to "Human respiratory system",
            "श्वसन तंत्र" to "Human respiratory system",
            "tantrika tantra" to "Human nervous system",
            "saur mandal" to "Solar system",
            "सौर मंडल" to "Solar system",
            "jal chakra" to "Water cycle",
            "जल चक्र" to "Water cycle",
            "parmanu sanrachna" to "Atomic structure",
            "vidyut chumbakiya preran" to "Electromagnetic induction",
            "ohm ka niyam" to "Ohm's law circuit",
            "koshika" to "Animal cell diagram",
            "कोशिका" to "Animal cell diagram",
            "dna" to "DNA double helix structure",
            "mitochondria" to "Mitochondrion structure",
            "prism" to "Prism light dispersion",
            "varn vikshepan" to "Dispersion of light prism"
        )
        for ((k, v) in mappings) {
            if (lower.contains(k)) return v
        }
        return rawQuery.replace(
            Regex(
                """\b(ko|ke|ki|ka|kya|hai|hain|samjhao|samjhaao|samjhaiye|batao|explain|what|is|are|define|photo|photos|image|images|picture|pic|diagram|dikhao|dikha\s*do|banao|bana\s*do|bna\s*do|show|find|fetch|give|me|please|plz|pls|in|hindi|english|hinglish|pdf|slides|with|real|web|chahiye|bhejo|lao|generate|create|ai)\b""",
                RegexOption.IGNORE_CASE
            ),
            " "
        ).replace(Regex("""[?!.,।]+"""), " ")
            .replace(Regex("""\s+"""), " ")
            .trim()
            .take(100)
    }
}

/** Identifies the hosting platform name so users always know where a video is located. */
internal fun detectVideoPlatform(rawUrl: String): String {
    val host = runCatching { URI(rawUrl.trim()).host.orEmpty().lowercase(Locale.US) }.getOrDefault("")
        .removePrefix("www.")
        .removePrefix("m.")
    return when {
        host == "youtube.com" || host == "youtu.be" || host.endsWith(".youtube.com") -> "YouTube"
        host.contains("khanacademy") -> "Khan Academy"
        host.contains("pw.live") || host.contains("physicswallah") -> "Physics Wallah (PW)"
        host.contains("unacademy") -> "Unacademy"
        host.contains("vedantu") -> "Vedantu"
        host.contains("nptel.ac.in") || host.contains("swayam.gov.in") -> "NPTEL / SWAYAM"
        host.contains("ocw.mit.edu") -> "MIT OpenCourseWare"
        host.contains("coursera.org") -> "Coursera"
        host.contains("edx.org") -> "edX"
        host.contains("udemy.com") -> "Udemy"
        host.contains("byjus.com") -> "BYJU'S"
        host.contains("toppr.com") -> "Toppr"
        host.contains("doubtnut.com") -> "Doubtnut"
        host.contains("ted.com") -> "TED / TED-Ed"
        host.contains("vimeo.com") -> "Vimeo"
        host.contains("dailymotion.com") -> "Dailymotion"
        host.contains("geeksforgeeks.org") -> "GeeksforGeeks"
        host.contains("freecodecamp.org") -> "freeCodeCamp"
        host.contains("apnikaksha") -> "Apni Kaksha"
        host.isNotBlank() -> host.replaceFirstChar { it.titlecase(Locale.US) }
        else -> "Web"
    }
}

private fun isKnownVideoOrLectureUrl(rawUrl: String): Boolean {
    val lower = rawUrl.trim().lowercase(Locale.US)
    return lower.contains("youtube.com/watch") ||
        lower.contains("youtube.com/playlist") ||
        lower.contains("youtube.com/shorts/") ||
        lower.contains("youtu.be/") ||
        lower.contains("khanacademy.org/") ||
        lower.contains("nptel.ac.in/") ||
        lower.contains("swayam.gov.in/") ||
        lower.contains("ocw.mit.edu/") ||
        lower.contains("pw.live/") ||
        lower.contains("physicswallah") ||
        lower.contains("unacademy.com/") ||
        lower.contains("vedantu.com/") ||
        lower.contains("coursera.org/") ||
        lower.contains("edx.org/") ||
        lower.contains("ted.com/talks") ||
        lower.contains("vimeo.com/") ||
        lower.contains("dailymotion.com/video") ||
        lower.contains("doubtnut.com/") ||
        lower.contains("freecodecamp.org/")
}

/**
 * Formats verified fetched videos into a strict grounding block for the AI system prompt so
 * the AI cites ONLY real URLs and explicitly tells the student where each video is hosted.
 */
internal fun buildVideoPromptContext(videos: List<GuruVideoResult>): String {
    if (videos.isEmpty()) return ""
    val sb = StringBuilder()
    sb.append("VERIFIED STUDY VIDEO LINKS (real web results — present clearly with clickable `[Title](URL)` Markdown links and explicitly state the platform/channel where each video is hosted; NEVER invent or modify any URL):\n")
    videos.take(6).forEachIndexed { idx, v ->
        sb.append("[V${idx + 1}] Title: ${v.title}\n")
        sb.append("Platform: ${v.platform}")
        if (v.channelOrHost.isNotBlank() && !v.channelOrHost.equals(v.platform, ignoreCase = true)) {
            sb.append(" · Channel/Source: ${v.channelOrHost}")
        }
        if (v.durationOrMeta.isNotBlank()) {
            sb.append(" · ${v.durationOrMeta}")
        }
        if (v.isSearchFallback) {
            sb.append(" (Direct live search link)")
        }
        sb.append("\nURL: ${v.url}\n")
        if (v.snippet.isNotBlank()) {
            sb.append("Note: ${v.snippet.take(180)}\n")
        }
        sb.append("\n")
    }
    return sb.toString().trim()
}

/**
 * Searches real study videos & one-shot lectures across YouTube, Khan Academy, NPTEL, PW,
 * Unacademy, MIT OCW, Coursera, etc.
 *
 * Strategy:
 * 1. If user saved a Tavily API key, queries Tavily for high-signal video & lecture URLs.
 * 2. Simultaneously runs keyless YouTube search (`ytInitialData` parser) for real direct
 *    `youtube.com/watch?v=...` & playlist links with exact channel name & duration.
 * 3. If YouTube direct scrape returns empty, tries keyless DuckDuckGo HTML video lookup.
 * 4. If all network endpoints return 0 direct videos, returns transparent verified direct
 *    search links on YouTube & Khan Academy (marked `isSearchFallback = true`, NEVER fake IDs).
 */
fun searchStudyVideos(
    tavilyApiKey: String,
    rawPrompt: String,
    maxVideos: Int = 5
): List<GuruVideoResult> {
    val topicQuery = GuruIntentRouter.extractVideoTopicQuery(rawPrompt).ifBlank { rawPrompt.trim().take(100) }
    if (topicQuery.isBlank()) return emptyList()
    val cleanKey = normalizeSecretKey(tavilyApiKey)
    val cap = maxVideos.coerceIn(1, 8)

    val fYoutube = freeWebPool.submit(Callable {
        fetchYouTubeSearchVideos(topicQuery, maxResults = cap, timeoutMs = 4_800)
    })
    val fTavily: Future<List<GuruVideoResult>>? = if (cleanKey.isNotBlank()) {
        freeWebPool.submit(Callable<List<GuruVideoResult>> {
            val q = "$topicQuery youtube OR khanacademy OR nptel OR physicswallah video"
            val res = runCatching {
                searchTavilyVideosOnly(cleanKey, q, maxResults = 6)
            }.getOrNull()
            res.orEmpty()
        })
    } else null

    val deadlineMs = System.currentTimeMillis() + 5_400L
    fun awaitVideos(f: Future<List<GuruVideoResult>>?): List<GuruVideoResult> {
        if (f == null) return emptyList()
        val rem = (deadlineMs - System.currentTimeMillis()).coerceAtLeast(80L)
        return try {
            f.get(rem, TimeUnit.MILLISECONDS)
        } catch (_: Exception) {
            runCatching { f.cancel(true) }
            emptyList()
        }
    }

    val tavilyList = awaitVideos(fTavily)
    val ytList = awaitVideos(fYoutube)

    val merged = mutableListOf<GuruVideoResult>()
    val seenUrls = HashSet<String>()
    fun addUnique(list: List<GuruVideoResult>) {
        for (item in list) {
            if (merged.size >= cap) return
            val canonical = canonicalizeVideoUrl(item.url)
            if (isSafeExternalWebUrl(item.url) && seenUrls.add(canonical)) {
                merged.add(item)
            }
        }
    }

    // Prefer direct YouTube videos (which include channel + exact duration) and mix in Tavily results (Khan/NPTEL/PW/YouTube)
    val directYt = ytList.take(3)
    addUnique(directYt)
    addUnique(tavilyList.filter { isKnownVideoOrLectureUrl(it.url) })
    addUnique(ytList.drop(3))
    addUnique(tavilyList)

    // Keyless backup via DuckDuckGo HTML if both returned nothing
    if (merged.isEmpty()) {
        val ddgVideos = fetchDuckDuckGoVideoLinks(topicQuery, maxResults = cap, timeoutMs = 4_200)
        addUnique(ddgVideos)
    }

    // Guaranteed honest fallback: direct live search pages (never hallucinated video IDs!)
    if (merged.isEmpty()) {
        val enc = URLEncoder.encode(topicQuery, "UTF-8")
        merged.add(
            GuruVideoResult(
                title = "Search “$topicQuery” on YouTube",
                url = "https://www.youtube.com/results?search_query=$enc",
                platform = "YouTube",
                channelOrHost = "YouTube Live Search",
                snippet = "Direct YouTube search results for full lectures & one-shot videos.",
                isSearchFallback = true
            )
        )
        merged.add(
            GuruVideoResult(
                title = "Search “$topicQuery” on Khan Academy",
                url = "https://www.khanacademy.org/search?page_search_query=$enc",
                platform = "Khan Academy",
                channelOrHost = "Concept Videos",
                snippet = "Structured concept videos & practice exercises on Khan Academy.",
                isSearchFallback = true
            )
        )
    }

    return merged.take(cap)
}

private fun canonicalizeVideoUrl(rawUrl: String): String {
    val clean = rawUrl.trim().substringBefore('#')
    val ytId = extractYouTubeVideoId(clean)
    return if (ytId != null) "yt:$ytId" else clean.lowercase(Locale.US)
}

internal fun extractYouTubeVideoId(rawUrl: String): String? {
    val m1 = Regex("""[?&]v=([A-Za-z0-9_-]{11})""").find(rawUrl)
    if (m1 != null) return m1.groupValues[1]
    val m2 = Regex("""youtu\.be/([A-Za-z0-9_-]{11})""").find(rawUrl)
    if (m2 != null) return m2.groupValues[1]
    val m3 = Regex("""youtube\.com/shorts/([A-Za-z0-9_-]{11})""").find(rawUrl)
    if (m3 != null) return m3.groupValues[1]
    return null
}

private fun searchTavilyVideosOnly(apiKey: String, query: String, maxResults: Int): List<GuruVideoResult> {
    val res = searchGuruWeb(apiKey, query, maxResults = maxResults, includeImages = false).getOrNull()
        ?: return emptyList()
    return res.sources.mapNotNull { src ->
        if (!isSafeExternalWebUrl(src.url)) return@mapNotNull null
        val platform = detectVideoPlatform(src.url)
        val isVideoSite = isKnownVideoOrLectureUrl(src.url)
        val titleHint = src.title.lowercase(Locale.US)
        if (!isVideoSite && !titleHint.contains("video") && !titleHint.contains("lecture") && !titleHint.contains("one shot") && !titleHint.contains("course")) {
            return@mapNotNull null
        }
        val cleanTitle = src.title
            .replace(Regex("""\s*[-–|]\s*YouTube\s*$""", RegexOption.IGNORE_CASE), "")
            .trim()
            .ifBlank { src.title }
        val host = runCatching { URI(src.url).host.orEmpty().removePrefix("www.") }.getOrDefault(platform)
        GuruVideoResult(
            title = cleanTitle.take(140),
            url = src.url,
            platform = platform,
            channelOrHost = if (platform == "YouTube") "YouTube Video" else host,
            snippet = src.snippet.take(160)
        )
    }
}

private fun fetchYouTubeSearchVideos(query: String, maxResults: Int, timeoutMs: Int): List<GuruVideoResult> {
    var conn: HttpURLConnection? = null
    return try {
        val enc = URLEncoder.encode(query.take(120), "UTF-8")
        val url = URL("https://www.youtube.com/results?search_query=$enc&hl=en&gl=IN")
        conn = (url.openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            instanceFollowRedirects = false
            connectTimeout = timeoutMs
            readTimeout = timeoutMs
            setRequestProperty("User-Agent", BROWSER_USER_AGENT)
            setRequestProperty("Accept-Language", "en-IN,en;q=0.9,hi;q=0.8")
            setRequestProperty("Accept", "text/html,application/xhtml+xml")
        }
        if (conn.responseCode !in 200..299) return emptyList()
        val html = conn.inputStream.bufferedReader(Charsets.UTF_8).use { reader ->
            val buf = CharArray(8192)
            val sb = StringBuilder()
            var total = 0
            while (total < 650_000) {
                val n = reader.read(buf)
                if (n <= 0) break
                sb.append(buf, 0, n)
                total += n
            }
            sb.toString()
        }
        parseYouTubeSearchHtml(html, maxResults)
    } catch (_: Exception) {
        emptyList()
    } finally {
        conn?.disconnect()
    }
}

/**
 * Pure JVM-testable parser that extracts real `videoRenderer` / `videoWithContextRenderer`
 * entries from YouTube's embedded `ytInitialData` JSON inside search HTML.
 */
internal fun parseYouTubeSearchHtml(html: String, maxResults: Int = 5): List<GuruVideoResult> {
    if (html.isBlank() || maxResults <= 0) return emptyList()
    val out = mutableListOf<GuruVideoResult>()
    val seenIds = HashSet<String>()

    // Support both desktop `"videoRenderer":{` and mobile `"videoWithContextRenderer":{` blocks
    val blockRegex = Regex(
        """"video(?:WithContext)?Renderer"\s*:\s*\{.{0,2200}?"videoId"\s*:\s*"([A-Za-z0-9_-]{11})"""",
        setOf(RegexOption.DOT_MATCHES_ALL)
    )
    val idRegex = Regex(""""videoId"\s*:\s*"([A-Za-z0-9_-]{11})"""")
    val titleRunsRegex = Regex(""""(?:title|headline)"\s*:\s*\{\s*"runs"\s*:\s*\[\s*\{\s*"text"\s*:\s*"((?:\\.|[^"\\]){3,220})"""")
    val titleSimpleRegex = Regex(""""(?:title|headline)"\s*:\s*\{[^{}]{0,120}"simpleText"\s*:\s*"((?:\\.|[^"\\]){3,220})"""")
    val ownerRunsRegex = Regex(""""(?:ownerText|longBylineText|shortBylineText)"\s*:\s*\{\s*"runs"\s*:\s*\[\s*\{\s*"text"\s*:\s*"((?:\\.|[^"\\]){1,100})"""")
    val lengthRegex = Regex(""""lengthText"\s*:\s*\{[^{}]{0,160}"(?:simpleText|text)"\s*:\s*"([0-9:]{3,12})"""")
    val viewsRegex = Regex(""""shortViewCountText"\s*:\s*\{[^{}]{0,160}"(?:simpleText|text)"\s*:\s*"((?:\\.|[^"\\]){2,40})"""")

    // Locate each `"videoId":"XXXXXXXXXXX"` and inspect a bounded window around it
    val searchStart = html.indexOf("ytInitialData").coerceAtLeast(0)
    val slice = if (searchStart > 0) html.substring(searchStart) else html
    val matches = if (blockRegex.containsMatchIn(slice)) {
        idRegex.findAll(slice)
    } else {
        idRegex.findAll(slice)
    }

    for (m in matches) {
        if (out.size >= maxResults) break
        val videoId = m.groupValues[1]
        if (!seenIds.add(videoId)) continue
        val windowStart = m.range.first
        val windowEnd = (windowStart + 2600).coerceAtMost(slice.length)
        val window = slice.substring(windowStart, windowEnd)

        val rawTitle = titleRunsRegex.find(window)?.groupValues?.get(1)
            ?: titleSimpleRegex.find(window)?.groupValues?.get(1)
            ?: continue
        val title = unescapeJsonString(rawTitle).trim()
        if (title.length < 3) continue

        val channel = ownerRunsRegex.find(window)?.groupValues?.get(1)
            ?.let { unescapeJsonString(it).trim() }
            .orEmpty()
        val duration = lengthRegex.find(window)?.groupValues?.get(1)?.trim().orEmpty()
        val views = viewsRegex.find(window)?.groupValues?.get(1)
            ?.let { unescapeJsonString(it).trim() }
            .orEmpty()

        val meta = listOf(duration, views).filter { it.isNotBlank() }.joinToString(" · ")
        out.add(
            GuruVideoResult(
                title = title.take(140),
                url = "https://www.youtube.com/watch?v=$videoId",
                platform = "YouTube",
                channelOrHost = channel.ifBlank { "YouTube" },
                durationOrMeta = meta
            )
        )
    }
    return out
}

private fun unescapeJsonString(raw: String): String {
    return try {
        JSONObject("""{"v":"$raw"}""").optString("v", raw)
    } catch (_: Exception) {
        raw.replace("\\\"", "\"")
            .replace("\\/", "/")
            .replace("\\\\", "\\")
            .replace("\\u0026", "&")
    }
}

private fun fetchDuckDuckGoVideoLinks(query: String, maxResults: Int, timeoutMs: Int): List<GuruVideoResult> {
    var conn: HttpURLConnection? = null
    return try {
        val enc = URLEncoder.encode("$query site:youtube.com/watch OR site:khanacademy.org", "UTF-8")
        val url = URL("https://html.duckduckgo.com/html/?q=$enc")
        conn = (url.openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            instanceFollowRedirects = false
            connectTimeout = timeoutMs
            readTimeout = timeoutMs
            setRequestProperty("User-Agent", BROWSER_USER_AGENT)
            setRequestProperty("Accept", "text/html")
        }
        if (conn.responseCode !in 200..299) return emptyList()
        val html = conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText().take(200_000) }
        parseDuckDuckGoVideoHtml(html, maxResults)
    } catch (_: Exception) {
        emptyList()
    } finally {
        conn?.disconnect()
    }
}

internal fun parseDuckDuckGoVideoHtml(html: String, maxResults: Int = 5): List<GuruVideoResult> {
    if (html.isBlank()) return emptyList()
    val out = mutableListOf<GuruVideoResult>()
    val seen = HashSet<String>()
    val linkRegex = Regex(
        """<a[^>]+class="[^"]*result__a[^"]*"[^>]+href="([^"]+)"[^>]*>(.*?)</a>""",
        setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL)
    )
    for (m in linkRegex.findAll(html)) {
        if (out.size >= maxResults) break
        val rawHref = m.groupValues[1]
        val uddg = Regex("""[?&]uddg=([^&]+)""").find(rawHref)?.groupValues?.get(1)
        val resolvedUrl = if (uddg != null) {
            runCatching { java.net.URLDecoder.decode(uddg, "UTF-8") }.getOrDefault(rawHref)
        } else {
            rawHref
        }.trim()
        if (!isSafeExternalWebUrl(resolvedUrl) || !isKnownVideoOrLectureUrl(resolvedUrl)) continue
        if (!seen.add(canonicalizeVideoUrl(resolvedUrl))) continue
        val title = m.groupValues[2]
            .replace(Regex("""<[^>]+>"""), " ")
            .replace("&amp;", "&")
            .replace("&#39;", "'")
            .replace("&quot;", "\"")
            .replace(Regex("""\s*[-–|]\s*YouTube\s*$""", RegexOption.IGNORE_CASE), "")
            .replace(Regex("""\s+"""), " ")
            .trim()
        if (title.length < 3) continue
        val platform = detectVideoPlatform(resolvedUrl)
        out.add(
            GuruVideoResult(
                title = title.take(140),
                url = resolvedUrl,
                platform = platform,
                channelOrHost = platform
            )
        )
    }
    return out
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
        // S11/S12: never silently follow a redirect while an Authorization header is attached.
        connection.instanceFollowRedirects = false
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
        if (responseCode in 300..399) {
            throw Exception("Tavily endpoint redirected — refusing to resend your key.")
        }
        val responseBody = if (responseCode in 200..299) {
            connection.inputStream.bufferedReader().use { it.readText() }
        } else {
            connection.errorStream?.bufferedReader()?.use { it.readText() }
                ?: "HTTP Error $responseCode"
        }

        if (responseCode !in 200..299) {
            val rawError = parseTavilyError(responseBody, responseCode)
            throw Exception("Tavily Search Error ($responseCode): ${redactForDisplay(rawError, cleanKey)}")
        }

        Result.success(parseTavilyResults(responseBody))
    } catch (e: Exception) {
        val msg = redactForDisplay(e.message ?: "Web search failed.", cleanKey)
        Result.failure(Exception(msg))
    } finally {
        connection?.disconnect()
    }
}

/**
 * Searches REAL educational photos & diagrams from Tavily (when key saved) + Wikipedia (EN/HI) +
 * Wikimedia Commons + Openverse CC images (free, no key) for real web study photos & diagrams.
 */
fun searchWebStudyImages(
    tavilyApiKey: String,
    query: String,
    maxImages: Int = 4
): List<GuruWebImage> {
    val cleanQuery = query.trim().take(120)
    if (cleanQuery.isBlank() || GuruIntentRouter.isGraphDrawRequest(cleanQuery) ||
        GuruIntentRouter.isSketchNotesRequest(cleanQuery)) return emptyList()

    val collected = mutableListOf<GuruWebImage>()
    val seenUrls = HashSet<String>()
    fun addUnique(items: List<GuruWebImage>) {
        for (img in items) {
            if (collected.size >= maxImages) return
            val url = img.imageUrl.trim()
            if (isSupportedRasterImageUrl(url) && GuruIntentRouter.isRelevantStudyImage(cleanQuery, img) && seenUrls.add(url)) {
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
    if (collected.size < 2) {
        addUnique(searchOpenverseImages(expanded, maxImages - collected.size))
    }

    return collected.take(maxImages)
}

internal fun isSupportedRasterImageUrl(rawUrl: String): Boolean {
    if (!isSafeExternalWebUrl(rawUrl)) return false
    val path = rawUrl.substringBefore('?').substringBefore('#').lowercase()
    if (path.endsWith(".svg") || path.endsWith(".pdf") || path.endsWith(".ogv") ||
        path.endsWith(".ogg") || path.endsWith(".webm") || path.endsWith(".mp4") ||
        path.endsWith(".tif") || path.endsWith(".tiff") || path.endsWith(".ico")
    ) {
        return false
    }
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

private fun searchOpenverseImages(query: String, limit: Int): List<GuruWebImage> {
    if (limit <= 0 || query.isBlank()) return emptyList()
    val enc = URLEncoder.encode(query.take(90), "UTF-8")
    val url = "https://api.openverse.org/v1/images/?q=$enc&page_size=${limit.coerceIn(1, 5)}&mature=false"
    val body = httpGetString(url, timeoutMs = 4_500) ?: return emptyList()
    return runCatching {
        val arr = JSONObject(body).optJSONArray("results") ?: return emptyList()
        val out = mutableListOf<GuruWebImage>()
        for (i in 0 until arr.length()) {
            if (out.size >= limit) break
            val item = arr.optJSONObject(i) ?: continue
            val thumb = item.optString("thumbnail").trim().ifBlank { item.optString("url").trim() }
            val sourcePage = item.optString("foreign_landing_url").trim().ifBlank { thumb }
            val title = item.optString("title").trim().ifBlank { query }
            val provider = item.optString("source").trim().ifBlank { "Openverse" }
                .replaceFirstChar { it.titlecase(Locale.US) }
            if (isSupportedRasterImageUrl(thumb)) {
                out.add(
                    GuruWebImage(
                        imageUrl = thumb,
                        title = title.take(100),
                        sourceUrl = sourcePage,
                        sourceName = provider
                    )
                )
            }
        }
        out
    }.getOrDefault(emptyList())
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

private val freeWebPool = Executors.newCachedThreadPool { r ->
    Thread(r, "SmartFocus-FreeWeb").apply { isDaemon = true }
}

private fun searchFreeWebComposite(
    query: String,
    maxResults: Int,
    includeImages: Boolean
): Result<GuruWebSearchResponse> {
    return try {
        val expanded = GuruIntentRouter.expandConceptQueryForImages(query).ifBlank { query }
        val hasDevanagari = Regex("""[\u0900-\u097F]""").containsMatchIn(query)

        val fGoogle = freeWebPool.submit(Callable {
            DirectGoogleChatClient.fetchGoogleNewsRss(query, maxItems = maxResults.coerceAtMost(5), timeoutMs = 4_200)
        })
        val fWikiEn = freeWebPool.submit(Callable {
            val wikiEncoded = URLEncoder.encode(expanded, "UTF-8")
            val wikiUrl = "https://en.wikipedia.org/w/api.php?action=query&format=json&generator=search" +
                "&gsrsearch=$wikiEncoded&gsrlimit=4&prop=extracts|pageimages|info&exintro=1&explaintext=1" +
                "&exchars=520&inprop=url&pithumbsize=900"
            val body = httpGetString(wikiUrl, timeoutMs = 4_200)
            if (body.isNullOrBlank()) emptyList<GuruWebSource>() to emptyList<GuruWebImage>()
            else runCatching { parseWikipediaSearchResponse(body, "en") }.getOrDefault(emptyList<GuruWebSource>() to emptyList())
        })
        val fWikiHi: Future<Pair<List<GuruWebSource>, List<GuruWebImage>>>? = if (hasDevanagari) {
            freeWebPool.submit(Callable<Pair<List<GuruWebSource>, List<GuruWebImage>>> {
                val enc = URLEncoder.encode(query, "UTF-8")
                val url = "https://hi.wikipedia.org/w/api.php?action=query&format=json&generator=search" +
                    "&gsrsearch=$enc&gsrlimit=2&prop=extracts|pageimages|info&exintro=1&explaintext=1" +
                    "&exchars=520&inprop=url&pithumbsize=900"
                val body = httpGetString(url, timeoutMs = 4_000)
                if (body.isNullOrBlank()) emptyList<GuruWebSource>() to emptyList<GuruWebImage>()
                else runCatching { parseWikipediaSearchResponse(body, "hi") }.getOrDefault(emptyList<GuruWebSource>() to emptyList())
            })
        } else null
        val fDdg: Future<GuruWebSearchResponse?> = freeWebPool.submit(Callable<GuruWebSearchResponse?> {
            val ddgEncoded = URLEncoder.encode(expanded, "UTF-8")
            val ddgBody = httpGetString(
                "https://api.duckduckgo.com/?q=$ddgEncoded&format=json&no_html=1&skip_disambig=1",
                timeoutMs = 3_800
            )
            if (ddgBody.isNullOrBlank()) null
            else runCatching { parseDuckDuckGoResponse(ddgBody, expanded, maxResults) }.getOrNull()
        })
        val fCommons: Future<List<GuruWebImage>>? = if (includeImages) {
            freeWebPool.submit(Callable<List<GuruWebImage>> { searchWikimediaCommonsImages(expanded, 3) })
        } else null

        val deadlineMs = System.currentTimeMillis() + 4_600L
        fun <T> awaitSafe(f: Future<T>?, fallback: T): T {
            if (f == null) return fallback
            val rem = (deadlineMs - System.currentTimeMillis()).coerceAtLeast(80L)
            return try {
                f.get(rem, TimeUnit.MILLISECONDS)
            } catch (_: Exception) {
                runCatching { f.cancel(true) }
                fallback
            }
        }

        val (wHiSrc, wHiImg) = awaitSafe(fWikiHi, emptyList<GuruWebSource>() to emptyList())
        val (wEnSrc, wEnImg) = awaitSafe(fWikiEn, emptyList<GuruWebSource>() to emptyList())
        val googleSrc = awaitSafe(fGoogle, emptyList())
        val ddg = awaitSafe(fDdg, null)
        val commonsImg = awaitSafe(fCommons, emptyList())

        val sources = mutableListOf<GuruWebSource>()
        val images = mutableListOf<GuruWebImage>()
        val seenUrls = HashSet<String>()
        val seenImgs = HashSet<String>()
        val cap = maxResults.coerceIn(1, 10)

        fun addSrc(list: List<GuruWebSource>) {
            for (s in list) {
                if (sources.size >= cap) return
                if (seenUrls.add(s.url)) sources.add(s)
            }
        }

        addSrc(wHiSrc)
        addSrc(wEnSrc)
        if (ddg != null) addSrc(ddg.sources)
        addSrc(googleSrc)

        if (includeImages) {
            (wHiImg + wEnImg + (ddg?.images.orEmpty()) + commonsImg).forEach {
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
                providerLabel = "Google + Wikipedia + DuckDuckGo (No API Key)",
                images = images
            )
        )
    } catch (e: Exception) {
        Result.failure(Exception(e.message ?: "Web search failed."))
    }
}
