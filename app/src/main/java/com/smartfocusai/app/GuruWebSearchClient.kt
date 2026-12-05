package com.smartfocusai.app

import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.util.concurrent.Callable
import java.util.concurrent.Executors
import java.util.concurrent.Future
import java.util.concurrent.TimeUnit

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
    private val generateImageTagRegex = Regex("""\[GENERATE_IMAGE\s*:\s*([^\]\n]{2,600})\]""", RegexOption.IGNORE_CASE)

    private val imageGenNegationPatterns = listOf(
        Regex("""\b(don'?t|dont|do\s+not|not|never|stop)\s+(generate|create|make|draw|paint|sketch)\b""", RegexOption.IGNORE_CASE),
        Regex("""\b(no\s+ai\s+(image|photo|pic|picture|art)|no\s+generated\s+(image|photo|picture))\b""", RegexOption.IGNORE_CASE),
        Regex("""\b(generate\s+(na|mat|nahi|nhi)|mat\s+bana|na\s+banao|nahi\s+banana|nhi\s+banana|ai\s+(image|photo|se)\s+mat)\b""", RegexOption.IGNORE_CASE),
        Regex("""(मत\s*बना|न\s*बना|नहीं\s*बना|जनरेट\s*मत|जनरेट\s*न|जेनरेट\s*मत|जेनरेट\s*न)""")
    )

    private val imageGenHowToExclusionPatterns = listOf(
        Regex("""^\s*(how|what|why|when|where|which|does|do|did|is|are|was|were)\b""", RegexOption.IGNORE_CASE),
        Regex("""\b(how\s+to|steps\s+to|tutorial\s+(to|on|for)|explain\s+how\s+to)\b""", RegexOption.IGNORE_CASE),
        Regex("""\b(kaise\s+(bana|bna|bant|banate|banaye|banayein|kare|karen|generate|create|draw|paint)|kese\s+bana)\b""", RegexOption.IGNORE_CASE),
        Regex("""(कैसे\s*बना|कैसे\s*बनत|कैसे\s*जनरेट|कैसे\s*ड्रॉ|कैसे\s*करें|कैसे\s*करे)"""),
        Regex("""\b(concave|convex|plane|spherical)\s+(mirror|lens)\b""", RegexOption.IGNORE_CASE),
        Regex("""\b(virtual|real|inverted|erect|magnified|diminished|mirror)\s+image\b|\bimage\s+formation\b""", RegexOption.IGNORE_CASE),
        Regex("""\b(python|java|kotlin|javascript|html|css|svg|c\+\+|matplotlib|turtle|canvas|code|program|script)\b.{0,30}\b(draw|generate|create|paint|plot)\b""", RegexOption.IGNORE_CASE),
        Regex("""\bdraw\s+(a\s+)?(conclusion|conclusions|attention|parallel|parallels|comparison|distinction|inference|line\s+between|the\s+line)\b""", RegexOption.IGNORE_CASE)
    )

    private val explicitImageGenPatterns = listOf(
        Regex("""^/(imagine|image|img|draw|paint|art)\s+""", RegexOption.IGNORE_CASE),
        // English explicit creation (allows adjectives/subject between verb & noun, e.g. "generate a cute cat photo")
        Regex(
            """\b(generate|create|make|draw|paint|sketch|render|design|illustrate|produce|craft|imagine)\s+(?:me\s+)?(?:an?\s+|the\s+|some\s+|my\s+|new\s+|more\s+)?(?:[\p{L}\p{N}'"-]+\s+){0,5}(image|images|photo|photos|photograph|picture|pictures|pic|pics|illustration|artwork|art|wallpaper|poster|thumbnail|banner|logo|icon|sketch|painting|portrait|avatar|cartoon|anime|drawing|comic|sticker|meme|render|visual|graphic|cover)\b""",
            RegexOption.IGNORE_CASE
        ),
        // Direct English artistic verbs without requiring the word "image" (e.g. "draw a cat", "paint a sunset")
        Regex(
            """(?:^|[.!?]\s*)(?:(?:hey|hi|ok|okay|please|plz|pls|bhai|bro|guru|ai|just|now|can\s+you|could\s+you|will\s+you|would\s+you)[,\s]+){0,4}(draw|paint|sketch|doodle)\s+(?:me\s+)?(?:an?\s+|the\s+|some\s+)?[\p{L}]""",
            RegexOption.IGNORE_CASE
        ),
        // English creative requests ("i want a logo/wallpaper/ai image of...") — keeps "give me a photo of Taj Mahal" as real web photo
        Regex(
            """\b(i\s+want|i\s+need|give\s+me|get\s+me|send\s+me)\s+(?:an?\s+)?(?:[\p{L}\p{N}'"-]+\s+){0,3}(ai\s+(?:image|photo|picture|pic|art)|generated\s+(?:image|photo|picture)|wallpaper|logo|poster|thumbnail|banner|avatar|cartoon|anime|painting|artwork|illustration|sketch|drawing|sticker|comic)\b""",
            RegexOption.IGNORE_CASE
        ),
        Regex("""\b(ai\s+(?:image|photo|picture|pic|art)|text\s*to\s*image|(?:image|img|photo|pic|picture)\s+(?:generate|genrate|creation|generator|bana\w*|bna\w*))\b""", RegexOption.IGNORE_CASE),
        // Hinglish (noun -> verb, tolerates casual spellings like bna/bnao/bnado/phto/foto/walpaper/kardo)
        Regex(
            """\b(image|images|img|imge|photo|photos|phto|foto|fto|pic|pics|picture|pictures|tasveer|tasvir|taswir|chitra|chitr|wallpaper|walpaper|poster|logo|thumbnail|banner|drawing|sketch|painting|art|artwork|cartoon|anime|avatar|portrait|sticker|meme)\s+(?:(?:ko|bhi|plz|pls|please|jaldi|hd|4k|me|mein|realistic|ai|se|accha|achha|acha|sundar|cute|new|ek)\s+){0,3}(bana|banao|banaa|banado|banade|banaye|banaiye|banayein|banakar|banake|bana\s*do|bana\s*de|bana\s*den|bana\s*dijiye|bana\s*kar|bana\s*ke|bna|bnao|bnaao|bnado|bnade|bnaye|bnaiye|bna\s*do|bna\s*de|bna\s*d|bna\s*kar|bna\s*ke|bna\s*kr|banwa|banwao|banwado|banwa\s*do|create|generate|genrate|draw|paint|sketch|design|render|taiyar\s*kar\w*|tayar\s*kar\w*|ready\s*kar\w*)\b""",
            RegexOption.IGNORE_CASE
        ),
        // Hinglish verb-first ("banao ek sher ki photo", "create karo ek sunset image")
        Regex(
            """\b(banao|banado|banaiye|bana\s*do|bana\s*dijiye|bna\s*do|bnao|bnado|create\s*kar\w*|generate\s*kar\w*|genrate\s*kar\w*|draw\s*kar\w*|paint\s*kar\w*|design\s*kar\w*)\s+(?:[\p{L}\p{N}'"-]+\s+){0,6}(image|img|photo|phto|foto|pic|picture|tasveer|tasvir|chitra|wallpaper|poster|logo|thumbnail|drawing|sketch|painting|cartoon|anime|avatar|portrait|sticker)\b""",
            RegexOption.IGNORE_CASE
        ),
        // Direct Hinglish draw/paint/sketch karo
        Regex("""\b(draw|paint|sketch)\s*(karo|kar\s*do|kardo|krdo|kro|kar\s*de|karde|kijiye|kariye|karna|kr\s*do)\b""", RegexOption.IGNORE_CASE),
        // Hinglish inherently creative noun + chahiye / dedo
        Regex("""\b(logo|wallpaper|walpaper|poster|thumbnail|banner|avatar|cartoon|anime|painting|sketch|drawing|sticker|ai\s+image|ai\s+photo)\s*(chahiye|chahie|chaahiye|dedo|de\s*do|do|dijiye)\b""", RegexOption.IGNORE_CASE),
        // Hindi (Devanagari) noun -> verb
        Regex("""(तस्वीर|तसवीर|चित्र|इमेज|फ़ोटो|फोटो|पिक्चर|पिक|वॉलपेपर|वालपेपर|पोस्टर|लोगो|थंबनेल|ड्राइंग|ड्रॉइंग|स्केच|पेंटिंग|आर्ट|कार्टून|एनीमे|अवतार|पोर्ट्रेट|बैनर|स्टिकर|मीम)\s*(?:को\s*|भी\s*|जल्दी\s*)?(बनाइए|बनाइये|बनाओ|बनाएं|बनाएँ|बना\s*दीजिए|बना\s*दीजिये|बना\s*दो|बना\s*दे|बना\s*दें|बनाकर|बनाके|बना\s*कर|बना\s*के|बनाना|बना|बनवाओ|बनवा|जनरेट|जेनरेट|क्रिएट|ड्रॉ|डिज़ाइन|डिजाइन|पेंट|तैयार\s*कर)"""),
        // Hindi (Devanagari) verb -> noun ("बना दो एक शेर की फोटो")
        Regex("""(बनाइए|बनाइये|बनाओ|बना\s*दीजिए|बना\s*दो|बनाकर\s*दो|बनाके\s*दो|जनरेट\s*कर|जेनरेट\s*कर|क्रिएट\s*कर|ड्रॉ\s*कर|पेंट\s*कर).{0,40}(तस्वीर|तसवीर|चित्र|इमेज|फ़ोटो|फोटो|पिक्चर|वॉलपेपर|पोस्टर|लोगो|थंबनेल|ड्राइंग|स्केच|पेंटिंग|कार्टून|अवतार|पोर्ट्रेट)"""),
        // Hindi direct draw/paint/sketch verbs & creative nouns + चाहिए
        Regex("""(ड्रॉ\s*करो|ड्रॉ\s*कर\s*दो|ड्रॉ\s*कीजिए|पेंट\s*करो|पेंट\s*कीजिए|स्केच\s*करो|स्केच\s*कीजिए)"""),
        Regex("""(लोगो|वॉलपेपर|पोस्टर|थंबनेल|पेंटिंग|स्केच|कार्टून|ड्राइंग|ड्रॉइंग|अवतार|एआई\s*फोटो|एआई\s*इमेज)\s*(चाहिए|चाहिये|दे\s*दो|दीजिए|दो)"""),
        // Marathi
        Regex("""(चित्र|फोटो|फ़ोटो|प्रतिमा|लोगो|वॉलपेपर|पोस्टर|पेंटिंग).{0,16}(बनवा|बनव|तयार\s*कर|काढा|काढ|जनरेट)"""),
        // Bengali
        Regex("""(ছবি|ফটো|ইমেজ|লোগো|ওয়ালপেপার|পোস্টার|চিত্র|আঁকা).{0,16}(বানাও|বানান|বানিয়ে|তৈরি\s*কর|আঁকো|আঁকুন|জেনারেট)"""),
        // Gujarati
        Regex("""(ફોટો|ચિત્ર|ઇમેજ|લોગો|વોલપેપર|પોસ્ટર).{0,16}(બનાવો|બનાવ|બનાવી\s*આપો|દોરો|જનરેટ)"""),
        // Punjabi
        Regex("""(ਫੋਟੋ|ਤਸਵੀਰ|ਚਿੱਤਰ|ਇਮੇਜ|ਲੋਗੋ|ਵਾਲਪੇਪਰ|ਪੋਸਟਰ).{0,16}(ਬਣਾਓ|ਬਣਾ\s*ਦਿਓ|ਬਣਾ|ਤਿਆਰ\s*ਕਰ)"""),
        // Tamil
        Regex("""(படம்|புகைப்படம்|ஓவியம்|லோகோ|வால்பேப்பர்|போஸ்டர்).{0,16}(உருவாக்க|வரை|தயாரி|செய்ய|பண்ணு)"""),
        // Telugu
        Regex("""(చిత్రం|ఫోటో|బొమ్మ|లోగో|వాల్‌పేపర్|పోస్టర్).{0,16}(తయారు|సృష్టించు|గీయ|రూపొందించు)"""),
        // Kannada
        Regex("""(ಚಿತ್ರ|ಫೋಟೋ|ಲೋಗೋ|ವಾಲ್‌ಪೇಪರ್).{0,16}(ರಚಿಸಿ|ಮಾಡಿ|ಬಿಡಿಸಿ|ತಯಾರಿಸಿ)"""),
        // Malayalam
        Regex("""(ചിത്രം|ഫോട്ടോ|ലോഗോ|പോസ്റ്റർ).{0,16}(ഉണ്ടാക്ക|സൃഷ്ടിക്ക|വരയ്ക്ക|നിർമ്മിക്ക)"""),
        // Urdu
        Regex("""(تصویر|فوٹو|امیج|لوگو|وال\s*پیپر|پوسٹر|پینٹنگ|ڈرائنگ).{0,18}(بنائیں|بناؤ|بنا\s*دو|بنا\s*دیں|بنا|تیار\s*کر|جنریٹ)"""),
        // Arabic
        Regex("""(أنشئ|انشئ|اصنع|ارسم|ولّد|ولد|صمم|اعمل|توليد)\s+.{0,25}(صورة|رسمة|لوحة|شعار|خلفية|بوستر|ملصق|رسم)"""),
        // Spanish
        Regex("""\b(genera|generar|crea|crear|dibuja|dibujar|pinta|pintar|haz|hazme|diseña|diseñar)\s+(?:me\s+)?(?:una?\s+|el\s+|la\s+)?(?:[\p{L}\p{N}-]+\s+){0,2}(imagen|foto|fotografía|fotografia|dibujo|ilustración|ilustracion|pintura|logo|logotipo|póster|poster|fondo|retrato|arte)\b""", RegexOption.IGNORE_CASE),
        // French
        Regex("""\b(génère|genere|générer|crée|cree|créer|dessine|dessiner|peins|peindre|fais|fais-moi)\s+(?:moi\s+)?(?:une?\s+|le\s+|la\s+)?(?:[\p{L}\p{N}-]+\s+){0,2}(image|photo|dessin|illustration|peinture|logo|poster|affiche|portrait|fond\s*d'écran)\b""", RegexOption.IGNORE_CASE),
        // German
        Regex("""\b(erstelle|generiere|zeichne|male|mach|mache|entwirf)\s+(?:mir\s+)?(?:eine?n?\s+)?(?:[\p{L}\p{N}-]+\s+){0,2}(bild|foto|zeichnung|gemälde|illustration|logo|poster|hintergrundbild|porträt)\b""", RegexOption.IGNORE_CASE),
        // Portuguese
        Regex("""\b(gere|gerar|crie|criar|desenhe|desenhar|pinte|pintar|faça|faca)\s+(?:uma?\s+)?(?:[\p{L}\p{N}-]+\s+){0,2}(imagem|foto|desenho|ilustração|ilustracion|pintura|logo|pôster|poster|papel\s*de\s*parede|retrato)\b""", RegexOption.IGNORE_CASE),
        // Russian
        Regex("""(создай|сгенерируй|нарисуй|сделай)\s+.{0,25}(изображение|картинку|картину|фото|рисунок|логотип|постер|обои|портрет|арт)""", RegexOption.IGNORE_CASE),
        // Japanese
        Regex("""(画像|絵|イラスト|写真|ロゴ|壁紙|ポスター).{0,12}(生成|作成|描い|作って|つくって|かいて)"""),
        // Chinese (Simplified & Traditional)
        Regex("""(生成|画|畫|制作|製作|创建|創建|绘制|繪製).{0,14}(图片|圖片|图像|圖像|照片|插画|插畫|壁纸|壁紙|海报|海報|标志|標誌|头像|頭像|图|圖)"""),
        // Korean
        Regex("""(이미지|그림|사진|일러스트|로고|배경화면|포스터).{0,12}(생성|만들어|그려|제작)"""),
        // Indonesian / Malay
        Regex("""\b(buat|buatkan|bikin|bikinkan|gambar|gambarkan|hasilkan|cipta)\s+(?:[\p{L}\p{N}-]+\s+){0,3}(gambar|foto|lukisan|ilustrasi|logo|poster|wallpaper)\b""", RegexOption.IGNORE_CASE),
        // Turkish (uses Unicode letter lookarounds so accented initials/endings like çiz/üret/kağıdı match cleanly)
        Regex("""(?<!\p{L})(resim|görsel|gorsel|fotoğraf|fotograf|çizim|cizim|logo|poster|duvar\s*kağıdı)(?!\p{L}).{0,18}(?<!\p{L})(oluştur|olustur|üret|uret|çiz|ciz|yap|tasarla)(?!\p{L})""", RegexOption.IGNORE_CASE)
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

    /** Returns true when user explicitly asked NOT to generate an AI image. */
    fun isImageGenerationNegated(prompt: String): Boolean {
        val clean = prompt.trim()
        if (clean.isEmpty()) return false
        return imageGenNegationPatterns.any { it.containsMatchIn(clean) }
    }

    /**
     * Returns true when the user explicitly asks to generate/create/draw an image in English,
     * Hindi, Hinglish, or other major world languages — without needing any toggle turned ON.
     * Note: Additional uncommon languages, regional dialects, typos, and conversational follow-ups
     * (e.g. "isko aur dark bana do") are also handled automatically by the AI's `[GENERATE_IMAGE: ...]` tag.
     */
    fun isExplicitImageGenerationRequest(prompt: String): Boolean {
        val clean = prompt.trim()
        if (clean.isEmpty()) return false
        // If user says "generate mat karo" / "image generate na karo" / "तस्वीर मत बनाओ", NEVER generate!
        if (isImageGenerationNegated(clean)) return false
        // Don't hijack "how to draw/create a logo" tutorials or programming draw-code requests
        if (imageGenHowToExclusionPatterns.any { it.containsMatchIn(clean) }) return false
        // Don't hijack "is photo ka pdf bana do" / "convert image to pdf" / "picture ka ppt banao"
        if ((isPdfExportRequest(clean) || isSlidesExportRequest(clean)) &&
            !Regex("""^/(imagine|image|img|draw|paint|art)\s+""", RegexOption.IGNORE_CASE).containsMatchIn(clean)
        ) {
            return false
        }
        return explicitImageGenPatterns.any { it.containsMatchIn(clean) }
    }

    /** Strips command wrappers like "/imagine", "generate an image of", or trailing "ki photo banao". */
    fun extractImageGenerationPrompt(rawPrompt: String): String {
        var s = rawPrompt.trim()
        s = s.replace(Regex("""^/(imagine|image|img|draw|paint|art)\s+""", RegexOption.IGNORE_CASE), "")
        s = s.replace(
            Regex("""^(?:please\s+|plz\s+|pls\s+|can\s+you\s+|could\s+you\s+|will\s+you\s+)?(?:generate|create|make|render|produce|imagine)\s+(?:me\s+)?(?:an?\s+)?(?:ai\s+)?(?:new\s+)?(?:image|photo|photograph|picture|pic)\s+(?:of\s+|showing\s+|about\s+|with\s+)?""", RegexOption.IGNORE_CASE),
            ""
        )
        s = s.replace(
            Regex("""^(?:please\s+|plz\s+|pls\s+|can\s+you\s+|could\s+you\s+)?(?:draw|paint|sketch)\s+(?:me\s+)?(?:an?\s+)?(?:image|photo|picture|pic)\s+(?:of\s+|showing\s+)?""", RegexOption.IGNORE_CASE),
            ""
        )
        val strippedTrailing = s
            .replace(
                Regex("""\s+(?:ka|ki|ke)?\s*(?:image|img|imge|photo|phto|foto|fto|pic|picture|tasveer|tasvir|taswir|chitra|chitr)\s+(?:bana|banao|banaa|banado|banade|banaye|banaiye|banayein|banakar|banake|bana\s*do|bana\s*de|bana\s*dijiye|bana\s*kar\s*do|bana\s*ke\s*do|bna|bnao|bnaao|bnado|bnade|bna\s*do|bna\s*de|bna\s*d|create\s*kar\w*|generate\s*kar\w*|genrate\s*kar\w*|draw\s*kar\w*)\s*[.!?।]*$""", RegexOption.IGNORE_CASE),
                ""
            )
            .replace(
                Regex("""\s*(?:का|की|के)?\s*(?:तस्वीर|तसवीर|चित्र|इमेज|फ़ोटो|फोटो|पिक्चर|पिक)\s*(?:बनाइए|बनाइये|बनाओ|बनाएं|बनाएँ|बना\s*दीजिए|बना\s*दीजिये|बना\s*दो|बना\s*दे|बना\s*दें|बनाकर\s*दो|बनाके\s*दो|जनरेट\s*कर\S*|जेनरेट\s*कर\S*|क्रिएट\s*कर\S*)\s*[.!?।]*$"""),
                ""
            )
            .trim()
        if (strippedTrailing.length >= 2) s = strippedTrailing
        return s.trim().ifBlank { rawPrompt.trim() }
    }

    /**
     * Returns true when an image prompt is non-English (contains non-ASCII script like Hindi,
     * Urdu, Bengali, Tamil, Arabic, Japanese, Chinese, Korean, Russian, etc.) or Hinglish words,
     * so we can translate/enrich it into crisp English for much higher image accuracy.
     */
    fun shouldTranslateImagePrompt(prompt: String): Boolean {
        val clean = prompt.trim()
        if (clean.isEmpty()) return false
        if (clean.any { it.code > 127 }) return true
        return Regex(
            """\b(ek|ka|ki|ke|ko|me|mein|aur|wala|wali|wale|sundar|khubsurat|khoobsurat|pyara|pyari|accha|achha|acha|bada|chhota|chota|chitra|tasveer|tasvir|banao|bana|bna|bnado|bnao|karo|kardo|krdo|mujhe|mera|meri|mere|saath|sath|raat|subah|shaam|sham|din|pahad|pahar|nadi|jheel|samundar|aasman|aasmaan|suraj|chand|taare|baadal|barish|baarish|barf|jungle|ped|phool|billi|kutta|sher|hathi|ghoda|pakshi|ladka|ladki|bachha|baccha|gaon|gaav|shehar|ghar|mandir|duniya|sapna|neela|laal|hara|peela|kala|safed|rang|rangin|rangeen|chamakta)\b""",
            RegexOption.IGNORE_CASE
        ).containsMatchIn(clean)
    }

    /**
     * Extracts a `[GENERATE_IMAGE: ...]` tag emitted by the AI Tutor (for any-language image
     * generation requests & conversational image edits) and returns (cleanVisibleText, promptOrNull).
     */
    fun extractGenerateImageTag(aiResponse: String): Pair<String, String?> {
        var firstPrompt: String? = null
        generateImageTagRegex.findAll(aiResponse).forEach { match ->
            val p = match.groupValues[1]
                .trim()
                .removeSurrounding("\"")
                .removeSurrounding("'")
                .trim()
            if (firstPrompt == null && p.length >= 2) {
                firstPrompt = p
            }
        }
        val cleaned = generateImageTagRegex.replace(aiResponse, "")
            .replace(Regex("""\n{3,}"""), "\n\n")
            .trim()
        return cleaned to firstPrompt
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

    private val casualConversationPatterns = listOf(
        // Greetings & wellbeing (English, Hinglish, Hindi)
        Regex("""^(hi+|hii+|hello+|hey+|heyy+|hlo+|yo+|sup|namaste|namaskar|pranam|salaam|salam|ram\s*ram|radhe\s*radhe|good\s*(morning|afternoon|evening|night|day)|gm|gn|morning|bye+|byee+|goodbye|see\s*you|take\s*care|alvida|tata)(\s+(bhai|bro|dost|yaar|friend|sir|ji|guru|tutor|ai|buddy|mate|gemini|chatgpt))?[!.,?\s।]*$""", RegexOption.IGNORE_CASE),
        Regex("""^(?:(?:hi+|hii+|hello+|hey+|heyy+|hlo+|yo+|namaste|namaskar|pranam|bro|bhai|yaar|dost|ji|sir|good\s*(?:morning|evening|afternoon))[,!\s]+)*(how\s+are\s+you|how\s+r\s+u|how'?s\s+it\s+going|what'?s\s+up|wassup|wbu|how\s+do\s+you\s+do|are\s+you\s+(ok|okay|fine|good|there|real|alive)|kaise\s+ho|kaisi\s+ho|kaise\s+hain|aap\s+kaise|tum\s+kaise|tu\s+kaisa|kya\s+haal(\s+hai|\s+chal)?|haal\s+chaal|kya\s+chal\s+raha(\s+hai)?|aur\s+batao|sab\s+(thik|theek|badhiya|badiya)(\s+hai)?|kya\s+kar\s+rahe(\s+ho)?|kya\s+kar\s+rahi(\s+ho)?|tum\s+kya\s+kar\s+rahe)[\s\w!.,?।]*$""", RegexOption.IGNORE_CASE),
        Regex("""^(?:(?:नमस्ते|नमस्कार|प्रणाम|हैलो|हेलो|हाय|अरे|भाई|दोस्त|जी)[,!\s]+)*(नमस्ते|नमस्कार|प्रणाम|हैलो|हेलो|हाय|कैसे\s*हो|कैसी\s*हो|आप\s*कैसे\s*हैं|तुम\s*कैसे\s*हो|क्या\s*हाल\s*है|क्या\s*चल\s*रहा\s*है|तुम\s*कौन\s*हो|आप\s*कौन\s*हैं|तुम्हारा\s*नाम\s*क्या\s*है|धन्यवाद|शुक्रिया|ठीक\s*है|अच्छा|हाँ|जी|बाय|शुभ\s*रात्रि|सुप्रभात)[!.,?\s।]*$"""),
        // Assistant identity & chitchat
        Regex("""^(?:(?:hi+|hello+|hey+|hlo+|bhai|yaar|accha|achha|batao)[,!\s]+)*(who\s+are\s+you|what\s+is\s+your\s+name|what'?s\s+your\s+name|introduce\s+yourself|tell\s+me\s+about\s+yourself|who\s+made\s+you|who\s+created\s+you|tum\s+kaun\s+ho|tu\s+kaun\s+hai|aap\s+kaun\s+ho|aap\s+kaun\s+hain|tumhara\s+naam(\s+kya\s+hai)?|aapka\s+naam(\s+kya\s+hai)?|tera\s+naam(\s+kya\s+hai)?|apne\s+baare\s+me\s+batao|kya\s+kar\s+sakte\s+ho|what\s+can\s+you\s+do|can\s+we\s+(talk|chat)|let'?s\s+(talk|chat)|mujhse\s+baat\s+karo|baat\s+karo|thodi\s+baat\s+kare)[!.,?\s।]*$""", RegexOption.IGNORE_CASE),
        // Gratitude, short reactions & affirmations
        Regex("""^(thanks?(\s+you|\s+a\s+lot|\s+so\s+much|\s+bhai|\s+bro|\s+yaar)?|thank\s+you(\s+so\s+much|\s+very\s+much)?|thx|ty|tysm|shukriya|dhanyawad|dhanyavaad|welcome|no\s+problem|np|ok+|okay+|okk+|alright|got\s+it|understood|samajh\s+(gaya|gayi|aa\s+gaya|aa\s+gayi)|haan+|ha+|ji|yes|yep|yeah|nahi|no|nope|nice|great|awesome|cool|super|good|very\s+good|good\s+job|well\s+done|badhiya|badiya|mast|sahi(\s+hai)?|thik\s*hai|theek\s*hai|accha|achha|acha|wow|hmm+|hehe|haha|lol|sorry|my\s+bad|maaf\s+karo)[!.,?\s।]*$""", RegexOption.IGNORE_CASE),
        // Feelings, motivation, casual boredom, jokes & shayari
        Regex("""\b(i\s+am|i'?m|main|mai|mujhe|mujhko)\s+(feeling\s+)?(so\s+|very\s+|bahut\s+|bohot\s+)?(bored|bore\s+ho|sad|udaas|udas|tired|thak\s+gaya|thak\s+gayi|stressed|tension|demotivated|lonely|akela|happy|khush|nervous|sleepy|neend\s+aa)\b""", RegexOption.IGNORE_CASE),
        Regex("""\b(motivate\s+me|need\s+motivation|give\s+me\s+motivation|padhai\s+me(in)?\s+man\s+nahi|focus\s+nahi\s+ho\s+raha|tell\s+me\s+a\s+joke|ek\s+joke\s+sunao|joke\s+sunao|chutkula|shayari\s+sunao|ek\s+shayari)\b""", RegexOption.IGNORE_CASE),
        Regex("""^(my\s+name\s+is|i\s+am|mera\s+naam|mai\s+hu)\s+[\p{L}]{2,24}(\s+hai|\s+hoon|\s+hu)?[!.,\s।]*$""", RegexOption.IGNORE_CASE)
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
        "ohm ka niyam", "circuit diagram", "electric circuit",
        "koshika", "कोशिका", "animal cell", "plant cell", "cell structure", "eukaryotic cell", "prokaryotic cell",
        "dna double helix", "structure of dna", "dna structure",
        "mitochondria", "mitochondrion", "chloroplast", "nephron", "neuron", "synapse", "reflex arc",
        "human eye", "मानव नेत्र", "human ear", "parts of a flower", "parts of flower", "flower structure",
        "prism dispersion", "dispersion of light", "varn vikshepan", "concave mirror", "convex lens", "ray diagram",
        "layers of earth", "layers of the earth", "volcano structure", "tectonic plates",
        "food chain", "food web", "mitosis", "meiosis", "world map", "india map", "map of "
    )

    private val visualContextTriggerRegex = Regex(
        """\b(diagram|anatomy|structure\s+of|cross\s*section|ray\s+diagram|circuit|flowchart|labelled|labeled|sketch\s+of|map\s+of|monument|landmark|taj\s+mahal|red\s+fort|qutub\s+minar|eiffel\s+tower|pyramids?)\b""",
        RegexOption.IGNORE_CASE
    )

    private val nonVisualTopicRegex = Regex(
        """\b(code|coding|program|python|java|kotlin|javascript|html|css|sql|bug|error|regex|algorithm|email|letter|application|essay|speech|poem|story|joke|shayari|quote|caption|bio|resume|translate|translation|grammar|tense|synonym|antonym|meaning\s+of|full\s+form|solve|calculate|differentiate|integrate|factorise|factorize|equation|timetable|routine|schedule|advice|tips|motivate|motivation|salary|price|news|score|date|time|weather)\b""",
        RegexOption.IGNORE_CASE
    )

    /** Returns true for everyday casual chat, greetings, feelings, jokes, or small talk. */
    fun isCasualConversation(prompt: String): Boolean {
        val clean = prompt.trim()
        if (clean.isEmpty()) return true
        if (trivialGreetingRegex.matches(clean)) return true
        // Explicit factual / search signals always win as non-casual
        if (Regex("""\b(latest|news|update|search|google|wikipedia|formula|diagram|explain|define|pdf|slides|mission|isro|president|prime\s+minister|capital\s+of|theorem|equation)\b""", RegexOption.IGNORE_CASE).containsMatchIn(clean)) {
            return false
        }
        return casualConversationPatterns.any { it.containsMatchIn(clean) }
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

    /**
     * Strict gate deciding whether real web photos/diagrams should be fetched & attached.
     * Prevents spamming random web images on casual chat, general Q&A, math, coding, or news.
     */
    fun shouldAttachRealWebImages(
        prompt: String,
        aiImageTagQueries: List<String> = emptyList()
    ): Boolean {
        val clean = prompt.trim()
        if (clean.isEmpty()) return false
        if (isWebImageNegated(clean)) return false
        if (isExplicitImageGenerationRequest(clean)) return false
        if (isExplicitShowRealImageRequest(clean)) return true
        if (isCasualConversation(clean)) return false
        if (pureArithmeticRegex.matches(clean)) return false
        if (isKnownVisualDiagramConcept(clean)) return true
        if (aiImageTagQueries.isNotEmpty() &&
            !nonVisualTopicRegex.containsMatchIn(clean) &&
            visualContextTriggerRegex.containsMatchIn(clean)
        ) {
            return true
        }
        return false
    }

    /** Determines whether auto web search should enrich the prompt (skips casual chat, greetings & math). */
    fun shouldAutoWebSearch(prompt: String, hasAttachedDocument: Boolean, hasAttachedImage: Boolean): Boolean {
        val clean = prompt.trim()
        if (clean.length < 4) return false
        if (hasAttachedDocument || hasAttachedImage) {
            val lower = clean.lowercase()
            return lower.contains("search") || lower.contains("web") || lower.contains("google") || lower.contains("latest")
        }
        if (isExplicitImageGenerationRequest(clean)) return false
        if (trivialGreetingRegex.matches(clean)) return false
        if (isCasualConversation(clean)) return false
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

        // Run Google News RSS + Wikipedia (EN/HI) + DuckDuckGo + Wikimedia diagrams IN PARALLEL!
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
                providerLabel = "Google + Wikipedia + DuckDuckGo (Free · No API Key)",
                images = images
            )
        )
    } catch (e: Exception) {
        Result.failure(Exception(e.message ?: "Free web search failed."))
    }
}
