package com.smartfocusai.app

import android.app.ActivityManager
import android.content.ClipData
import android.content.ClipboardManager
import android.content.ContentUris
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import androidx.core.content.ContextCompat
import org.json.JSONObject
import java.util.Locale
import java.util.UUID

enum class DelegationTaskType(val label: String) {
    CHAT("Chat"),
    PDF("PDF"),
    IMAGE("Image")
}

enum class AiChatRouteMode(
    val id: String,
    val shortLabel: String,
    val label: String,
    val subtitle: String
) {
    GOOGLE_DIRECT(
        id = "google_direct",
        shortLabel = "Google · Direct",
        label = "Direct Google (No App Open)",
        subtitle = "Answers right inside chat using live Google/Web + free AI — Google app never opens & zero API key limit"
    ),
    PHONE_AI(
        id = "phone_ai",
        shortLabel = "Phone AI",
        label = "Connected AI Apps (Silent)",
        subtitle = "Runs installed ChatGPT / Gemini / Google behind AI Tutor's screen (auto in-app fallback if unavailable)"
    ),
    API_WITH_PHONE_FALLBACK(
        id = "api_auto",
        shortLabel = "Auto · API+Free",
        label = "API Key + Direct Backup",
        subtitle = "Uses your saved API key first; if missing or failing, automatically switches to free/connected AI"
    ),
    API_ONLY(
        id = "api_only",
        shortLabel = "API Key",
        label = "API Key Only",
        subtitle = "Always uses your configured API key provider from Settings"
    );

    companion object {
        fun fromId(raw: String?): AiChatRouteMode =
            entries.firstOrNull { it.id == raw } ?: GOOGLE_DIRECT
    }
}

internal data class KnownAiAppSpec(
    val packageName: String,
    val fallbackName: String,
    val imagePriority: Int,
    val chatPriority: Int = imagePriority,
    val supportsChat: Boolean = true,
    val supportsImage: Boolean = true,
    val isDedicatedAiApp: Boolean = true,
    val supportsSendText: Boolean = true
)

data class InstalledAiAppInfo(
    val packageName: String,
    val displayName: String,
    val isLimited: Boolean = false,
    val limitExpiresAtMs: Long = 0L,
    val isPreinstalled: Boolean = false,
    val isDedicatedAiApp: Boolean = true,
    val supportsChat: Boolean = true,
    val supportsImage: Boolean = true
)

enum class DeviceLoadLevel(val label: String) {
    LOW("Low Load"),
    MODERATE("Moderate Load"),
    HIGH("Heavy Load")
}

data class DeviceLoadInfo(
    val freeBytes: Long,
    val totalBytes: Long,
    val usedPercent: Int,
    val isLowMemoryFlag: Boolean,
    val level: DeviceLoadLevel
) {
    val freeGbText: String get() = formatGb(freeBytes)
    val totalGbText: String get() = formatGb(totalBytes)

    companion object {
        private fun formatGb(bytes: Long): String {
            if (bytes <= 0L) return "—"
            val gb = bytes.toDouble() / (1024.0 * 1024.0 * 1024.0)
            return String.format(Locale.US, "%.1f GB", gb)
        }
    }
}

data class PendingFlashDelegation(
    val chatId: String,
    val userPrompt: String,
    val displayPrompt: String,
    val fullImagePrompt: String,
    val targetApp: InstalledAiAppInfo,
    val allInstalledApps: List<InstalledAiAppInfo>,
    val attemptNumber: Int,
    val isRefinement: Boolean,
    val loadInfo: DeviceLoadInfo,
    val reasonBanner: String = "",
    val triedPackages: List<String> = emptyList(),
    val taskType: DelegationTaskType = DelegationTaskType.IMAGE,
    val pdfTitleHint: String = "",
    val autoFromApiFailure: Boolean = false
)

data class ActiveAiDelegationSession(
    val id: String,
    val chatId: String,
    val displayPrompt: String,
    val fullImagePrompt: String,
    val targetPackage: String,
    val targetAppName: String,
    val startedAtMs: Long,
    val attemptNumber: Int = 1,
    val triedPackages: List<String> = emptyList(),
    val taskType: DelegationTaskType = DelegationTaskType.IMAGE,
    val pdfTitleHint: String = "",
    val useSeamlessCover: Boolean = false,
    @Volatile var coverRevealedByUser: Boolean = false,
    @Volatile var autoSubmitted: Boolean = false,
    @Volatile var autoSubmittedAtMs: Long = 0L,
    @Volatile var lastAutoSubmitAttemptMs: Long = 0L,
    @Volatile var baselineTextSnapshot: Set<String> = emptySet(),
    @Volatile var outboundPromptSent: String = "",
    @Volatile var lastCandidateReply: String = "",
    @Volatile var candidateStableTicks: Int = 0,
    @Volatile var downloadClicked: Boolean = false,
    @Volatile var imagePreviewClicked: Boolean = false,
    @Volatile var rotatedFromAppName: String? = null,
    @Volatile var allAppsLimitedFallback: Boolean = false,
    @Volatile var silentFallbackToInApp: Boolean = false,
    @Volatile var silentFallbackReason: String = "",
    @Volatile var lastStatusNote: String = ""
)

data class DeliveredDelegationResult(
    val sessionId: String,
    val chatId: String,
    val taskType: DelegationTaskType,
    val appName: String,
    val targetPackage: String,
    val displayPrompt: String,
    val pdfTitleHint: String = "",
    val replyText: String? = null,
    val imageUri: Uri? = null,
    val rotatedFromAppName: String? = null
)

/**
 * Discovers AI apps installed on the user's Android phone (ChatGPT, Gemini, Copilot, Grok,
 * Perplexity, Claude, DeepSeek, Meta AI, Leonardo, ImagineArt, Bing, Canva, Adobe Express, Poe,
 * Le Chat, Google App, etc.), handles ChatGPT-first ranking for Chat/PDF vs Image ranking,
 * manages per-app 6h limit cooldown & automatic multi-app rotation, supports seamless overlay
 * cover handoff (so the user stays inside Smart Focus AI's loading view while Accessibility sends
 * the prompt and captures the reply/image/PDF), detects refinement requests ("nahi aur badhiya
 * banao"), and reads live device RAM load for the load warning notice.
 */
object InstalledAiAppBridge {

    private const val PREFS_NAME = "smart_focus_ai_app_bridge"
    private const val KEY_LIMITS_JSON = "ai_app_limit_expiries"
    private const val KEY_PREFERRED_IMG_PKG = "preferred_ai_app_pkg"
    private const val KEY_PREFERRED_CHAT_PKG = "preferred_chat_ai_app_pkg"
    private const val KEY_CHAT_ROUTE_MODE = "ai_chat_route_mode"
    private const val KEY_SEAMLESS_COVER = "ai_seamless_cover_enabled"
    private const val KEY_MULTI_AI_RACE = "ai_multi_race_enabled"
    private const val DEFAULT_LIMIT_COOLDOWN_MS = 6L * 60L * 60L * 1000L // 6 hours
    private const val DELEGATION_SESSION_TTL_MS = 15L * 60L * 1000L // 15 minutes

    const val CHATGPT_PACKAGE = "com.openai.chatgpt"
    const val GEMINI_PACKAGE = "com.google.android.apps.bard"
    const val GOOGLE_APP_PACKAGE = "com.google.android.googlequicksearchbox"

    internal val knownAiApps: List<KnownAiAppSpec> = listOf(
        // ChatGPT preferred #1 for Chat & PDF (so API key gets zero load), #2 for Images
        KnownAiAppSpec(CHATGPT_PACKAGE, "ChatGPT", imagePriority = 2, chatPriority = 1),
        KnownAiAppSpec(GEMINI_PACKAGE, "Google Gemini", imagePriority = 1, chatPriority = 2),
        KnownAiAppSpec("ai.perplexity.app.android", "Perplexity", imagePriority = 12, chatPriority = 3),
        KnownAiAppSpec("com.anthropic.claude", "Claude", imagePriority = 15, chatPriority = 4, supportsImage = false),
        KnownAiAppSpec("com.deepseek.chat", "DeepSeek", imagePriority = 14, chatPriority = 5, supportsImage = false),
        KnownAiAppSpec("com.microsoft.copilot", "Microsoft Copilot", imagePriority = 3, chatPriority = 6),
        KnownAiAppSpec("ai.x.grok", "Grok", imagePriority = 4, chatPriority = 7),
        KnownAiAppSpec("ai.mistral.lechat", "Le Chat (Mistral)", imagePriority = 13, chatPriority = 8),
        KnownAiAppSpec("com.poe.android", "Poe AI", imagePriority = 11, chatPriority = 9),
        KnownAiAppSpec("com.facebook.stella", "Meta AI", imagePriority = 5, chatPriority = 10),
        KnownAiAppSpec("com.microsoft.bing", "Microsoft Bing", imagePriority = 8, chatPriority = 11),
        // Image-focused studios (never picked for text chat / PDF!)
        KnownAiAppSpec("ai.leonardo.leonardo", "Leonardo AI", imagePriority = 6, chatPriority = 90, supportsChat = false),
        KnownAiAppSpec("com.vyroai.aiart", "ImagineArt", imagePriority = 7, chatPriority = 91, supportsChat = false),
        KnownAiAppSpec("com.canva.editor", "Canva", imagePriority = 9, chatPriority = 92, supportsChat = false),
        KnownAiAppSpec("com.adobe.spark.post", "Adobe Express", imagePriority = 10, chatPriority = 93, supportsChat = false),
        // Preinstalled Google App (includes Gemini / AI Mode on modern Android) as last installed fallback
        KnownAiAppSpec(
            "com.google.android.googlequicksearchbox",
            "Google (Gemini)",
            imagePriority = 50,
            chatPriority = 50,
            isDedicatedAiApp = false,
            supportsSendText = false
        )
    )

    private val extraAiChatKeywords = listOf(
        "dola", "cici", "luzia", "qwen", "kimi", "doubao", "yuanbao", "chatbot"
    )

    private val extraAiImageKeywords = listOf(
        "wombo", "starryai", "ideogram", "nightcafe", "seaart", "tensorart",
        "remini", "pixlr", "fotor", "photoroom", "dola", "cici", "luzia",
        "qwen", "kimi", "doubao", "yuanbao", "bing.image", "aiart", "ai.image"
    )

    private val rateLimitPatterns = listOf(
        Regex("""\b(reached|hit|exceeded)\s+(your\s+|the\s+)?(daily\s+|free\s+|hourly\s+|monthly\s+)?(image\s+|message\s+|plan\s+)?(generation\s+|creation\s+|usage\s+)?limit\b""", RegexOption.IGNORE_CASE),
        Regex("""\b(daily|free|image|generation|usage|message|rate)\s+limit\s+(reached|exceeded|hit|used|exhausted)\b""", RegexOption.IGNORE_CASE),
        Regex("""\blimit\s+for\s+(generating|creating)\s+images\b""", RegexOption.IGNORE_CASE),
        Regex("""\b(too\s+many\s+requests|quota\s+exceeded|out\s+of\s+credits|no\s+credits\s+left|0\s+credits\s+remaining|insufficient\s+credits)\b""", RegexOption.IGNORE_CASE),
        Regex("""\b(try\s+again\s+(in\s+\d+|later|tomorrow)|resets?\s+(in\s+\d+|at\s+\d+|tomorrow)|come\s+back\s+tomorrow)\b""", RegexOption.IGNORE_CASE),
        Regex("""\bupgrade\s+to\s+(plus|pro|go|premium|supergrok|ultra)\s+to\s+(generate|create|continue|unlock)\b""", RegexOption.IGNORE_CASE),
        Regex("""\b(you'?ve\s+used\s+all|ran\s+out\s+of)\s+(your\s+)?(free\s+)?(image|daily|generations|credits|messages)\b""", RegexOption.IGNORE_CASE),
        Regex("""\b(limit\s+(khatam|poori|puri|ho\s*gayi|aa\s*gayi|over))\b""", RegexOption.IGNORE_CASE),
        Regex("""(सीमा\s*(समाप्त|पूरी|खत्म)|लिमिट\s*(पूरी|खत्म|समाप्त|आ\s*गई)|क्रेडिट\s*(खत्म|समाप्त))""")
    )

    private val loginOrCaptchaPatterns = listOf(
        Regex("""\b(verify\s+you\s+are\s+human|are\s+you\s+a\s+robot|complete\s+the\s+captcha|security\s+check)\b""", RegexOption.IGNORE_CASE),
        Regex("""\b(log\s*in\s+or\s+sign\s*up|sign\s*in\s+to\s+continue|create\s+(your\s+|an?\s+)?free\s+account|welcome\s+to\s+chatgpt)\b""", RegexOption.IGNORE_CASE),
        Regex("""\b(continue\s+with\s+google|continue\s+with\s+apple|continue\s+with\s+email|sign\s*in\s+with\s+google)\b""", RegexOption.IGNORE_CASE)
    )

    private val generatingSignalPatterns = listOf(
        Regex("""\b(stop\s+(generating|streaming|responding|response|creating)|creating\s+image|generating\s+image|getting\s+started|searching\s+the\s+web|analyzing|reasoning)\b""", RegexOption.IGNORE_CASE),
        Regex("""^(stop|thinking\.{0,3}|generating\.{0,3}|creating\.{0,3}|loading\.{0,3})$""", RegexOption.IGNORE_CASE)
    )

    private val chromeExactSkip = setOf(
        "chatgpt", "gemini", "google gemini", "copilot", "microsoft copilot", "grok",
        "perplexity", "claude", "deepseek", "meta ai", "poe", "le chat", "google",
        "ask anything", "ask gemini", "message chatgpt", "message copilot", "ask perplexity",
        "message claude", "message deepseek", "ask grok", "ask meta ai", "type a message",
        "copy", "share", "edit", "regenerate", "try again", "good response", "bad response",
        "like", "dislike", "read aloud", "listen", "more", "more options", "sources", "search",
        "reason", "deep research", "canvas", "create image", "study", "think", "attach",
        "voice", "dictate", "send", "stop", "new chat", "temporary chat", "history", "menu",
        "memory updated", "get plus", "upgrade", "free", "auto", "fast", "pro", "flash",
        "thinking", "close", "cancel", "done", "ok", "got it", "retry", "download", "save",
        "share link", "report", "speak", "today", "yesterday", "just now", "you", "you said",
        "chatgpt said", "gemini said", "claude said", "copilot said", "ai", "beta", "model"
    )

    private val chromeSubstringsSkip = listOf(
        "can make mistakes",
        "check important info",
        "double-check its responses",
        "double check responses",
        "privacy & terms",
        "verify important info",
        "ai-generated, for reference only",
        "powered by google",
        "upgrade to plus",
        "upgrade to pro",
        "upgrade to supergrok",
        "free research preview",
        "temporary chat won't appear",
        "by messaging chatgpt",
        "thought for "
    )

    private val timestampOnlyRegex = Regex("""^\d{1,2}:\d{2}(\s?[ap]m)?$""", RegexOption.IGNORE_CASE)

    private val refinementPatterns = listOf(
        // English feedback / retry / quality boost after seeing a generated image
        Regex("""\b(not\s+(good|great|nice|accurate|clear|realistic|right)|looks?\s+(bad|weird|blurry|off|wrong|ugly)|didn'?t\s+like|don'?t\s+like|dislike)\b""", RegexOption.IGNORE_CASE),
        Regex("""\b(make\s+it|make\s+this|draw\s+it|create\s+it|generate\s+it)\s+(much\s+|even\s+|way\s+)?(better|nicer|sharper|clearer|cleaner|prettier|cooler|brighter|darker|more\s+[\p{L}]+|less\s+[\p{L}]+|realistic|detailed|hd|4k|cinematic|colorful|colourful|artistic|anime|cartoon)\b""", RegexOption.IGNORE_CASE),
        Regex("""\b(improve|enhance|upgrade|refine|polish|fix|redo|recreate|regenerate|remake)\s*(it|this|that|the\s+image|the\s+photo|again|please)?\b""", RegexOption.IGNORE_CASE),
        Regex("""\b(try\s+again|generate\s+again|create\s+again|one\s+more|another\s+(one|version|try|attempt)|better\s+(version|quality|image|photo|one))\b""", RegexOption.IGNORE_CASE),
        Regex("""\b(higher\s+(quality|resolution|detail)|more\s+(detailed|realistic|vibrant|beautiful|accurate|natural))\b""", RegexOption.IGNORE_CASE),
        // Hinglish ("nahi aur badhiya banao", "accha nhi hai aur achhe se banao", "dobara banao")
        Regex("""\b(achh?a|acch?a|acha|badhiya|badiya|sahi|theek|thik|pasand)\s+(nahi|nhi|na|nai)\b""", RegexOption.IGNORE_CASE),
        Regex("""\b(bekar|bekaar|kharab|kharaab|ganda|blur|ajeeb)\s*(hai|h|bana|bna|lag|laga)?\b""", RegexOption.IGNORE_CASE),
        Regex("""\b(aur|or|thoda|zyada|jyada|bahut|bohot|bilkul)\s+(badhiya|badiya|achh?a|acch?a|achh?e\s*se|acch?e\s*se|better|best|sundar|khubsurat|realistic|real|hd|4k|clear|saaf|sharp|detailed|mast|cool|pyara|dark|bright|colorful|rangeen)\s*(bana\w*|bna\w*|kar\w*|kr\w*)?\b""", RegexOption.IGNORE_CASE),
        Regex("""\b(dobara|dubara|phir\s*se|fir\s*se|wapas|ek\s+aur|naya|nayi|dusra|doosra)\s+(bana\w*|bna\w*|try|generate|create|kar\w*)\b""", RegexOption.IGNORE_CASE),
        Regex("""\b(isko|isse|ise|ye|yeh)\s+(thoda\s+|aur\s+)?(change|edit|improve|update|modify|badal|sudhar|theek|thik|better|realistic|hd|4k|dark|bright|night|day)\w*\b""", RegexOption.IGNORE_CASE),
        // Hindi (Devanagari)
        Regex("""(अच्छा|अच्छी|बढ़िया|सही|ठीक|पसंद)\s*(नहीं|नही)"""),
        Regex("""(बेकार|खराब|गंदा|धुंधला|अजीब)"""),
        Regex("""(और\s*(बढ़िया|अच्छा|अच्छे\s*से|सुंदर|साफ|रियलिस्टिक|बेहतर|एचडी)|फिर\s*से\s*बना|दोबारा\s*बना|दुबारा\s*बना|एक\s*और\s*बना|दूसरा\s*बना|नया\s*बना|बेहतर\s*बना|सुधार)""")
    )

    private val switchAppPatterns = listOf(
        Regex("""\b(another|different|next|other|second|switch|change)\s+(ai|app|ai\s+app|generator|engine|model|tool)\b""", RegexOption.IGNORE_CASE),
        Regex("""\b(dusre|doosre|dusra|doosra|agle|agla|next|koi\s+aur|kisi\s+aur)\s+(ai|app|ai\s+app|wala|se)\b""", RegexOption.IGNORE_CASE),
        Regex("""\b(limit\s+(reached|over|full|khatam|aa\s*gayi|ho\s*gayi|exceeded)|quota\s+(full|over|exceeded))\b""", RegexOption.IGNORE_CASE),
        Regex("""(दूसरे\s*(एआई|ai|ऐप|एप)|अगले\s*(एआई|ai|ऐप)|किसी\s*और\s*(ऐप|एआई)|लिमिट\s*(आ\s*गई|पूरी|खत्म))""", RegexOption.IGNORE_CASE)
    )

    @Volatile
    private var currentSession: ActiveAiDelegationSession? = null

    @Volatile
    var pendingSharedImageUri: Uri? = null

    @Volatile
    var pendingSharedText: String? = null

    @Volatile
    var pendingDeliveredResult: DeliveredDelegationResult? = null

    @Volatile
    var delegationRevision: Int = 0
        private set

    fun getActiveSession(nowMs: Long = System.currentTimeMillis()): ActiveAiDelegationSession? {
        val s = currentSession ?: return null
        if ((nowMs - s.startedAtMs) > DELEGATION_SESSION_TTL_MS) {
            currentSession = null
            return null
        }
        return s
    }

    fun getActiveAllowedPackage(nowMs: Long = System.currentTimeMillis()): String? =
        getActiveSession(nowMs)?.targetPackage

    fun isDelegationLiveFor(packageName: String, nowMs: Long = System.currentTimeMillis()): Boolean {
        if (packageName.isBlank()) return false
        return getActiveSession(nowMs)?.targetPackage == packageName
    }

    fun startSession(
        chatId: String,
        displayPrompt: String,
        fullImagePrompt: String,
        targetApp: InstalledAiAppInfo,
        attemptNumber: Int = 1,
        triedPackages: List<String> = emptyList(),
        rotatedFromAppName: String? = null,
        taskType: DelegationTaskType = DelegationTaskType.IMAGE,
        pdfTitleHint: String = "",
        useSeamlessCover: Boolean = false
    ): ActiveAiDelegationSession {
        val updatedTried = (triedPackages + targetApp.packageName).distinct()
        val session = ActiveAiDelegationSession(
            id = UUID.randomUUID().toString(),
            chatId = chatId,
            displayPrompt = displayPrompt,
            fullImagePrompt = fullImagePrompt,
            targetPackage = targetApp.packageName,
            targetAppName = targetApp.displayName,
            startedAtMs = System.currentTimeMillis(),
            attemptNumber = attemptNumber,
            triedPackages = updatedTried,
            taskType = taskType,
            pdfTitleHint = pdfTitleHint,
            useSeamlessCover = useSeamlessCover,
            rotatedFromAppName = rotatedFromAppName,
            lastStatusNote = if (rotatedFromAppName != null) {
                "$rotatedFromAppName reached its limit — switched to ${targetApp.displayName}."
            } else {
                when (taskType) {
                    DelegationTaskType.CHAT -> "Connecting to ${targetApp.displayName}..."
                    DelegationTaskType.PDF -> "Generating PDF content via ${targetApp.displayName}..."
                    DelegationTaskType.IMAGE -> "Sending image prompt to ${targetApp.displayName}..."
                }
            }
        )
        currentSession = session
        delegationRevision++
        return session
    }

    fun deliverResult(result: DeliveredDelegationResult) {
        pendingDeliveredResult = result
        currentSession = null
        delegationRevision++
        runCatching { MainActivity.notifyDelegationResultReady() }
    }

    fun clearSession() {
        currentSession = null
        delegationRevision++
    }

    fun markAllAppsLimitedFallback(lastAppName: String) {
        currentSession?.let {
            it.allAppsLimitedFallback = true
            it.silentFallbackToInApp = true
            it.silentFallbackReason = "$lastAppName reached its limit — finishing inside AI Tutor."
            it.lastStatusNote = it.silentFallbackReason
            delegationRevision++
            runCatching { MainActivity.notifyDelegationResultReady() }
        }
    }

    /**
     * Signals AI Tutor to immediately return to foreground and finish the request right inside
     * its own chat (in-app Google Direct / Free AI image engine) instead of exposing the external
     * Gemini / ChatGPT / Google screen on timeout or login gate.
     */
    fun markSilentFallbackToInApp(reason: String) {
        currentSession?.let {
            it.silentFallbackToInApp = true
            it.silentFallbackReason = reason
            it.lastStatusNote = reason
            delegationRevision++
            runCatching { MainActivity.notifyDelegationResultReady() }
        }
    }

    private fun prefs(context: Context): SharedPreferences =
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun getChatRouteMode(context: Context): AiChatRouteMode =
        AiChatRouteMode.fromId(prefs(context).getString(KEY_CHAT_ROUTE_MODE, null))

    fun setChatRouteMode(context: Context, mode: AiChatRouteMode) {
        prefs(context).edit().putString(KEY_CHAT_ROUTE_MODE, mode.id).apply()
    }

    fun isSeamlessCoverEnabled(context: Context): Boolean =
        prefs(context).getBoolean(KEY_SEAMLESS_COVER, true)

    fun setSeamlessCoverEnabled(context: Context, enabled: Boolean) {
        prefs(context).edit().putBoolean(KEY_SEAMLESS_COVER, enabled).apply()
    }

    /**
     * When true (default), races all available free Google/cloud AI engines simultaneously
     * (and races cloud alongside any selected connected Phone AI app) so the FIRST fastest
     * answer wins immediately!
     */
    fun isMultiAiRaceEnabled(context: Context): Boolean =
        prefs(context).getBoolean(KEY_MULTI_AI_RACE, true)

    fun setMultiAiRaceEnabled(context: Context, enabled: Boolean) {
        prefs(context).edit().putBoolean(KEY_MULTI_AI_RACE, enabled).apply()
    }

    /**
     * True when both Accessibility Service AND Display over other apps are granted and Seamless
     * Cover Mode is enabled — allows keeping Smart Focus AI's loading screen on top while the
     * installed AI app generates the reply/PDF/image underneath and returns automatically.
     */
    fun canRunSeamlessCover(context: Context): Boolean =
        isSeamlessCoverEnabled(context) &&
            AccessibilityHelper.isEnabled(context) &&
            AccessibilityHelper.hasOverlayPermission(context)

    fun readDeviceLoadInfo(context: Context): DeviceLoadInfo {
        return try {
            val am = context.applicationContext.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
            val mi = ActivityManager.MemoryInfo()
            am?.getMemoryInfo(mi)
            classifyDeviceLoad(mi.availMem, mi.totalMem, mi.lowMemory)
        } catch (_: Exception) {
            DeviceLoadInfo(0L, 0L, 0, false, DeviceLoadLevel.MODERATE)
        }
    }

    internal fun classifyDeviceLoad(
        freeBytes: Long,
        totalBytes: Long,
        lowMemoryFlag: Boolean
    ): DeviceLoadInfo {
        if (totalBytes <= 0L) {
            return DeviceLoadInfo(freeBytes.coerceAtLeast(0L), 0L, 0, lowMemoryFlag, DeviceLoadLevel.MODERATE)
        }
        val clampedFree = freeBytes.coerceIn(0L, totalBytes)
        val usedPct = (((totalBytes - clampedFree).toDouble() / totalBytes.toDouble()) * 100.0)
            .toInt()
            .coerceIn(0, 100)
        val freeGb = clampedFree.toDouble() / (1024.0 * 1024.0 * 1024.0)
        val level = when {
            lowMemoryFlag || freeGb < 1.5 || usedPct >= 82 -> DeviceLoadLevel.HIGH
            freeGb < 2.8 || usedPct >= 66 -> DeviceLoadLevel.MODERATE
            else -> DeviceLoadLevel.LOW
        }
        return DeviceLoadInfo(clampedFree, totalBytes, usedPct, lowMemoryFlag, level)
    }

    /**
     * Returns all AI apps currently installed on this phone that support `taskType`,
     * sorted by priority (ChatGPT #1 for CHAT/PDF; Gemini/ChatGPT/Copilot for IMAGE).
     */
    fun discoverInstalledAiApps(
        context: Context,
        nowMs: Long = System.currentTimeMillis(),
        taskType: DelegationTaskType = DelegationTaskType.IMAGE
    ): List<InstalledAiAppInfo> {
        val pm = context.applicationContext.packageManager
        val sp = prefs(context)
        val limits = readLimitExpiries(sp, nowMs)
        val isChatLike = taskType == DelegationTaskType.CHAT || taskType == DelegationTaskType.PDF
        val preferredPkg = if (isChatLike) {
            sp.getString(KEY_PREFERRED_CHAT_PKG, "")?.trim().orEmpty()
        } else {
            sp.getString(KEY_PREFERRED_IMG_PKG, "")?.trim().orEmpty()
        }
        val found = LinkedHashMap<String, Pair<Int, InstalledAiAppInfo>>()

        // 1. Check curated catalog first
        for (spec in knownAiApps) {
            if (isChatLike && !spec.supportsChat) continue
            if (!isChatLike && !spec.supportsImage) continue
            val appInfo = try {
                pm.getApplicationInfo(spec.packageName, 0)
            } catch (_: Exception) {
                null
            } ?: continue
            if (!appInfo.enabled) continue
            val launchIntent = runCatching { pm.getLaunchIntentForPackage(spec.packageName) }.getOrNull()
            if (launchIntent == null) continue
            val label = runCatching { pm.getApplicationLabel(appInfo).toString().trim() }
                .getOrNull()
                ?.takeIf { it.isNotBlank() }
                ?: spec.fallbackName
            val isPreinstalled = (appInfo.flags and ApplicationInfo.FLAG_SYSTEM) != 0
            val exp = limits[spec.packageName] ?: 0L
            val isLimited = exp > nowMs
            val basePriority = if (isChatLike) spec.chatPriority else spec.imagePriority
            val effectivePriority = if (spec.packageName == preferredPkg) 0 else basePriority
            found[spec.packageName] = effectivePriority to InstalledAiAppInfo(
                packageName = spec.packageName,
                displayName = label,
                isLimited = isLimited,
                limitExpiresAtMs = if (isLimited) exp else 0L,
                isPreinstalled = isPreinstalled,
                isDedicatedAiApp = spec.isDedicatedAiApp,
                supportsChat = spec.supportsChat,
                supportsImage = spec.supportsImage
            )
        }

        // 2. Also discover any extra installed AI apps from launcher list
        val dynamicKeywords = if (isChatLike) extraAiChatKeywords else extraAiImageKeywords
        try {
            val launcherIntent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
            val activities = pm.queryIntentActivities(launcherIntent, 0)
            for (ri in activities) {
                val pkg = ri.activityInfo?.packageName ?: continue
                if (pkg == context.packageName || found.containsKey(pkg)) continue
                val lowerPkg = pkg.lowercase(Locale.ROOT)
                if (dynamicKeywords.none { lowerPkg.contains(it) }) continue
                val appInfo = ri.activityInfo?.applicationInfo ?: continue
                if (!appInfo.enabled) continue
                val label = runCatching { ri.loadLabel(pm).toString().trim() }
                    .getOrNull()
                    ?.takeIf { it.isNotBlank() }
                    ?: pkg
                val isPreinstalled = (appInfo.flags and ApplicationInfo.FLAG_SYSTEM) != 0
                val exp = limits[pkg] ?: 0L
                val isLimited = exp > nowMs
                val effectivePriority = if (pkg == preferredPkg) 0 else 30
                found[pkg] = effectivePriority to InstalledAiAppInfo(
                    packageName = pkg,
                    displayName = label,
                    isLimited = isLimited,
                    limitExpiresAtMs = if (isLimited) exp else 0L,
                    isPreinstalled = isPreinstalled,
                    isDedicatedAiApp = true,
                    supportsChat = extraAiChatKeywords.any { lowerPkg.contains(it) },
                    supportsImage = extraAiImageKeywords.any { lowerPkg.contains(it) }
                )
            }
        } catch (_: Exception) {
        }

        return found.values
            .sortedWith(
                compareBy<Pair<Int, InstalledAiAppInfo>> { it.second.isLimited }
                    .thenBy { it.first }
                    .thenBy { it.second.displayName.lowercase(Locale.ROOT) }
            )
            .map { it.second }
    }

    /** Pure ranking helper so JVM tests can verify ChatGPT-first chat priority without PackageManager. */
    internal fun rankInstalledSpecsForTask(
        installedPackages: Set<String>,
        taskType: DelegationTaskType,
        preferredPackage: String = "",
        limitedPackages: Set<String> = emptySet()
    ): List<String> {
        val isChatLike = taskType == DelegationTaskType.CHAT || taskType == DelegationTaskType.PDF
        return knownAiApps
            .filter { spec ->
                spec.packageName in installedPackages &&
                    if (isChatLike) spec.supportsChat else spec.supportsImage
            }
            .sortedWith(
                compareBy<KnownAiAppSpec> { it.packageName in limitedPackages }
                    .thenBy {
                        if (it.packageName == preferredPackage) 0
                        else if (isChatLike) it.chatPriority
                        else it.imagePriority
                    }
            )
            .map { it.packageName }
    }

    internal fun selectNextAvailableApp(
        installedApps: List<InstalledAiAppInfo>,
        excludePackages: Set<String> = emptySet(),
        preferPreinstalled: Boolean = false,
        taskType: DelegationTaskType = DelegationTaskType.IMAGE,
        preferPackage: String? = null
    ): InstalledAiAppInfo? {
        val isChatLike = taskType == DelegationTaskType.CHAT || taskType == DelegationTaskType.PDF
        val eligible = installedApps.filter {
            !it.isLimited &&
                it.packageName !in excludePackages &&
                if (isChatLike) it.supportsChat else it.supportsImage
        }
        if (eligible.isEmpty()) return null
        if (!preferPackage.isNullOrBlank()) {
            eligible.firstOrNull { it.packageName == preferPackage }?.let { return it }
        }
        if (preferPreinstalled) {
            val dedicatedPre = eligible.firstOrNull { it.isPreinstalled && it.isDedicatedAiApp }
            if (dedicatedPre != null) return dedicatedPre
        }
        return eligible.first()
    }

    fun setPreferredAiApp(context: Context, packageName: String) {
        prefs(context).edit().putString(KEY_PREFERRED_IMG_PKG, packageName.trim()).apply()
    }

    fun setPreferredChatAiApp(context: Context, packageName: String) {
        prefs(context).edit().putString(KEY_PREFERRED_CHAT_PKG, packageName.trim()).apply()
    }

    fun getPreferredChatAiApp(context: Context): String =
        prefs(context).getString(KEY_PREFERRED_CHAT_PKG, "")?.trim().orEmpty()

    fun getPreferredImageAiApp(context: Context): String =
        prefs(context).getString(KEY_PREFERRED_IMG_PKG, "")?.trim().orEmpty()

    fun markAppLimitReached(
        context: Context,
        packageName: String,
        cooldownMs: Long = DEFAULT_LIMIT_COOLDOWN_MS,
        nowMs: Long = System.currentTimeMillis()
    ) {
        markAppLimitReached(prefs(context), packageName, cooldownMs, nowMs)
    }

    internal fun markAppLimitReached(
        sharedPreferences: SharedPreferences,
        packageName: String,
        cooldownMs: Long = DEFAULT_LIMIT_COOLDOWN_MS,
        nowMs: Long = System.currentTimeMillis()
    ) {
        if (packageName.isBlank()) return
        val map = readLimitExpiries(sharedPreferences, nowMs).toMutableMap()
        map[packageName] = nowMs + cooldownMs.coerceAtLeast(60_000L)
        writeLimitExpiries(sharedPreferences, map)
    }

    fun clearAppLimit(context: Context, packageName: String) {
        val sp = prefs(context)
        val map = readLimitExpiries(sp, System.currentTimeMillis()).toMutableMap()
        map.remove(packageName)
        writeLimitExpiries(sp, map)
    }

    fun clearAllLimits(context: Context) {
        prefs(context).edit().remove(KEY_LIMITS_JSON).apply()
    }

    internal fun readLimitExpiries(
        sharedPreferences: SharedPreferences,
        nowMs: Long = System.currentTimeMillis()
    ): Map<String, Long> {
        val raw = sharedPreferences.getString(KEY_LIMITS_JSON, null).orEmpty()
        if (raw.isBlank()) return emptyMap()
        return try {
            val obj = JSONObject(raw)
            val result = LinkedHashMap<String, Long>()
            val keys = obj.keys()
            while (keys.hasNext()) {
                val pkg = keys.next()
                val exp = obj.optLong(pkg, 0L)
                if (exp > nowMs) {
                    result[pkg] = exp
                }
            }
            result
        } catch (_: Exception) {
            emptyMap()
        }
    }

    private fun writeLimitExpiries(sharedPreferences: SharedPreferences, map: Map<String, Long>) {
        val obj = JSONObject()
        for ((pkg, exp) in map) {
            obj.put(pkg, exp)
        }
        sharedPreferences.edit().putString(KEY_LIMITS_JSON, obj.toString()).apply()
    }

    /** Marks `limitedPackage` as rate-limited and returns the next non-limited installed AI app. */
    fun rotateAfterLimit(
        context: Context,
        limitedPackage: String,
        alreadyTried: Set<String> = emptySet(),
        nowMs: Long = System.currentTimeMillis(),
        taskType: DelegationTaskType = DelegationTaskType.IMAGE
    ): InstalledAiAppInfo? {
        markAppLimitReached(context, limitedPackage, nowMs = nowMs)
        val installed = discoverInstalledAiApps(context, nowMs, taskType = taskType)
        return selectNextAvailableApp(
            installedApps = installed,
            excludePackages = alreadyTried + limitedPackage,
            taskType = taskType
        )
    }

    /** Returns true if screen text inside an installed AI app indicates a quota / daily limit. */
    internal fun isRateLimitScreenText(text: String): Boolean {
        val cleaned = text.trim()
        if (cleaned.length < 8) return false
        return rateLimitPatterns.any { it.containsMatchIn(cleaned) }
    }

    /** Returns true if screen text indicates a login gate or CAPTCHA requiring user interaction. */
    internal fun isLoginOrCaptchaScreenText(text: String): Boolean {
        val cleaned = text.trim()
        if (cleaned.length < 6) return false
        return loginOrCaptchaPatterns.any { it.containsMatchIn(cleaned) }
    }

    /** Returns true if any visible label/button indicates the AI app is still streaming a reply. */
    internal fun isStillGeneratingSignal(textsAndDescs: List<String>): Boolean {
        for (raw in textsAndDescs) {
            val cleaned = raw.trim()
            if (cleaned.isEmpty() || cleaned.length > 64) continue
            if (generatingSignalPatterns.any { it.containsMatchIn(cleaned) }) {
                return true
            }
        }
        return false
    }

    /**
     * Extracts the newly-generated assistant reply text from visible non-password Accessibility
     * nodes inside an installed AI app (ChatGPT, Gemini, Copilot, Perplexity, Claude, etc.).
     * Filters out pre-existing baseline texts (old messages & static chrome), the user's own
     * echoed prompt, UI buttons/disclaimers, and nested parent/child duplicate strings.
     */
    internal fun extractAssistantReplyFromNodes(
        visibleTexts: List<String>,
        baselineTexts: Set<String>,
        sentPrompt: String,
        displayPrompt: String,
        targetAppName: String = ""
    ): String {
        val normPrompt = normalizeForCompare(sentPrompt)
        val normDisplay = normalizeForCompare(displayPrompt)
        val normApp = normalizeForCompare(targetAppName)

        val candidates = ArrayList<String>(16)
        val seenNorm = HashSet<String>()

        for (raw in visibleTexts) {
            val cleaned = raw.trim()
            if (cleaned.length < 2) continue
            if (cleaned in baselineTexts) continue

            val norm = normalizeForCompare(cleaned)
            if (norm.isEmpty()) continue
            if (norm in chromeExactSkip) continue
            if (normApp.isNotEmpty() && norm == normApp) continue
            if (timestampOnlyRegex.matches(cleaned)) continue
            if (chromeSubstringsSkip.any { norm.contains(it) }) continue

            // Filter out the user's own echoed prompt (exact match or trimmed echo)
            if (normPrompt.length >= 6 && (norm == normPrompt ||
                    (norm.length <= normPrompt.length + 12 && normPrompt.contains(norm)) ||
                    (normPrompt.length >= 24 && norm.startsWith(normPrompt.take(28)) && norm.length < normPrompt.length + 20))
            ) {
                continue
            }
            if (normDisplay.length >= 6 && norm == normDisplay) continue

            // Skip single noisy punctuation / short symbol-only tokens
            if (cleaned.length <= 2 && cleaned.none { it.isLetterOrDigit() }) continue
            // Skip short all-caps UI badges (e.g. "PRO", "NEW", "BETA")
            if (cleaned.length <= 6 && cleaned.all { it.isUpperCase() || !it.isLetter() } && cleaned.any { it.isLetter() }) {
                continue
            }

            if (seenNorm.add(norm)) {
                candidates.add(cleaned)
            }
        }

        if (candidates.isEmpty()) return ""

        // Remove child snippets that are already strictly contained inside a larger parent node
        val deduped = ArrayList<String>(candidates.size)
        for (i in candidates.indices) {
            val piece = candidates[i]
            val pieceNorm = normalizeForCompare(piece)
            var isSubChunk = false
            for (j in candidates.indices) {
                if (i == j) continue
                val other = candidates[j]
                if (other.length > piece.length + 2) {
                    val otherNorm = normalizeForCompare(other)
                    if (otherNorm.contains(pieceNorm)) {
                        isSubChunk = true
                        break
                    }
                }
            }
            if (!isSubChunk) {
                deduped.add(piece)
            }
        }

        return deduped.joinToString("\n\n").trim()
    }

    private fun normalizeForCompare(s: String): String =
        s.trim()
            .lowercase(Locale.ROOT)
            .replace(Regex("""\s+"""), " ")

    /**
     * Returns true when the user sends a follow-up asking to improve, redo, or switch AI app
     * for a recently generated image (e.g. "nahi aur badhiya banao", "make it better", "dusre ai se").
     */
    internal fun isImageRefinementRequest(prompt: String): Boolean {
        val cleaned = prompt.trim()
        if (cleaned.isBlank() || cleaned.length > 220) return false
        if (GuruIntentRouter.isPdfExportRequest(cleaned) || GuruIntentRouter.isSlidesExportRequest(cleaned)) {
            return false
        }
        return refinementPatterns.any { it.containsMatchIn(cleaned) } ||
            switchAppPatterns.any { it.containsMatchIn(cleaned) }
    }

    /** Returns true when the user explicitly wants a different / next AI app or hit a limit. */
    internal fun wantsSwitchToDifferentAiApp(prompt: String): Boolean {
        val cleaned = prompt.trim()
        if (cleaned.isBlank()) return false
        return switchAppPatterns.any { it.containsMatchIn(cleaned) }
    }

    /** Builds a richer, sharper prompt when the user asks to improve a previously generated image. */
    internal fun buildRefinedImagePrompt(
        originalPrompt: String,
        userFeedback: String,
        attemptNumber: Int
    ): String {
        val base = originalPrompt.trim()
        val fb = userFeedback.trim()
        if (base.isBlank()) return fb
        val boost = when {
            attemptNumber >= 3 -> "masterpiece quality, ultra-sharp 4K detail, balanced studio lighting, rich realistic textures, clean composition, no distortion"
            else -> "significantly improved quality, sharper focus, richer natural lighting, vivid accurate details, clean composition"
        }
        return if (fb.isBlank() || wantsSwitchToDifferentAiApp(fb)) {
            "$base — $boost"
        } else {
            "$base. User improvement request: $fb. ($boost)"
        }.take(650)
    }

    /** Formats a clear prompt instruction to paste/send into an installed AI app. */
    fun formatPromptForExternalAiApp(visualPrompt: String): String =
        formatPromptForTask(visualPrompt, DelegationTaskType.IMAGE)

    /** Formats the outbound prompt appropriately for Chat, PDF study notes, or Image generation. */
    internal fun formatPromptForTask(
        prompt: String,
        taskType: DelegationTaskType,
        pdfTitleHint: String = ""
    ): String {
        val clean = prompt.trim()
        return when (taskType) {
            DelegationTaskType.IMAGE -> {
                if (clean.startsWith("generate ", ignoreCase = true) ||
                    clean.startsWith("create ", ignoreCase = true) ||
                    clean.startsWith("draw ", ignoreCase = true) ||
                    clean.startsWith("paint ", ignoreCase = true)
                ) {
                    clean
                } else {
                    "Generate a high-quality image of: $clean"
                }
            }

            DelegationTaskType.PDF -> {
                val topic = pdfTitleHint.trim().ifBlank { clean.take(100) }
                buildString {
                    append("Write complete, well-structured, exam-ready study notes formatted in clean Markdown ")
                    append("(use clear # Title, ## Headings, bullet points, key formulas/definitions, examples, and a quick Summary) ")
                    append("ready to export as a PDF.\n\n")
                    append("Request: ")
                    append(clean)
                    if (topic.isNotBlank() && !clean.contains(topic, ignoreCase = true)) {
                        append("\nTopic: ")
                        append(topic)
                    }
                }
            }

            DelegationTaskType.CHAT -> clean
        }
    }

    /** Adds brief previous-turn context when chatting via an installed AI app so follow-ups work. */
    internal fun buildConversationAwarePrompt(
        previousMessages: List<GuruChatMessage>,
        currentQuestion: String,
        docName: String? = null,
        docText: String? = null
    ): String {
        val cleanQ = currentQuestion.trim()
        val hasDoc = !docText.isNullOrBlank()
        val recent = previousMessages.takeLast(2).filter { it.text.isNotBlank() }
        if (!hasDoc && recent.isEmpty()) return cleanQ

        return buildString {
            if (hasDoc) {
                append("Attached document (")
                append(docName?.ifBlank { "Document" } ?: "Document")
                append("):\n")
                append(docText!!.take(2200))
                append("\n\n")
            } else if (recent.isNotEmpty() && cleanQ.length <= 160) {
                val lastTurn = recent.last()
                val role = if (lastTurn.isUser) "Previous question" else "Previous answer"
                append("Context (")
                append(role)
                append("): ")
                append(lastTurn.text.take(360).replace("\n", " "))
                append("\n\nFollow-up: ")
            }
            append(cleanQ)
        }.take(3200)
    }

    /**
     * Copies prompt to clipboard, temporarily allowlists `targetApp` during active Focus Sessions,
     * optionally raises the Seamless No-Open Processing Cover (`AiDelegationOverlayManager`) when
     * Accessibility + Overlay are granted, launches `targetApp`, and kicks off scoped polling.
     */
    fun launchInstalledAiApp(
        context: Context,
        targetApp: InstalledAiAppInfo,
        visualPrompt: String,
        taskType: DelegationTaskType = DelegationTaskType.IMAGE,
        pdfTitleHint: String = "",
        showSeamlessCover: Boolean = false
    ): Result<String> {
        val appCtx = context.applicationContext
        val outboundPrompt = formatPromptForTask(visualPrompt, taskType, pdfTitleHint)
        currentSession?.outboundPromptSent = outboundPrompt

        // 1. Copy prompt to clipboard so user (or accessibility paste fallback) always has it ready.
        try {
            val cm = appCtx.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
            cm?.setPrimaryClip(ClipData.newPlainText("Smart Focus AI Prompt", outboundPrompt))
        } catch (_: Exception) {
        }

        // 2. Allow Focus Lock / Screen Pin to open THIS specific AI app without blocking or flashing.
        MainActivity.releaseScreenPinIfActive(forAllowedLaunch = true)
        FocusSessionStore.markAllowedExternalLaunch(packageName = targetApp.packageName)
        FocusTimerService.notifyAllowedAppLaunching(targetApp.packageName)

        // 3. Raise Seamless No-Open Cover BEFORE startActivity so the user doesn't see the AI app flash open!
        val activeSession = currentSession
        val coverUp = showSeamlessCover &&
            activeSession != null &&
            !activeSession.coverRevealedByUser &&
            canRunSeamlessCover(appCtx)
        if (coverUp && activeSession != null) {
            AiDelegationOverlayManager.show(
                context = appCtx,
                session = activeSession,
                loadInfo = readDeviceLoadInfo(appCtx)
            )
        }

        // 4. Prefer direct launcher activity when using Seamless Cover (opens straight into chat box
        //    instead of Android share chooser sheet), else try ACTION_SEND text/plain first.
        val pm = appCtx.packageManager
        val spec = knownAiApps.firstOrNull { it.packageName == targetApp.packageName }
        val result = if (!coverUp && (spec == null || spec.supportsSendText)) {
            val sendIntent = Intent(Intent.ACTION_SEND).apply {
                type = "text/plain"
                `package` = targetApp.packageName
                putExtra(Intent.EXTRA_TEXT, outboundPrompt)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            val resolved = runCatching { sendIntent.resolveActivity(pm) }.getOrNull()
            if (resolved != null) {
                try {
                    appCtx.startActivity(sendIntent)
                    showReturnPillIfNeeded(appCtx, coverUp)
                    Result.success("shared")
                } catch (_: Exception) {
                    launchViaLauncherIntent(appCtx, targetApp.packageName, coverUp)
                }
            } else {
                launchViaLauncherIntent(appCtx, targetApp.packageName, coverUp)
            }
        } else {
            launchViaLauncherIntent(appCtx, targetApp.packageName, coverUp)
        }

        if (result.isSuccess) {
            AppBlockerService.requestDelegationPoll()
        } else if (coverUp) {
            AiDelegationOverlayManager.hide(appCtx)
        }
        return result
    }

    private fun launchViaLauncherIntent(
        appCtx: Context,
        packageName: String,
        coverUp: Boolean
    ): Result<String> {
        return try {
            val launch = appCtx.packageManager.getLaunchIntentForPackage(packageName)
                ?: return Result.failure(Exception("Connected AI app unavailable ($packageName)."))
            val ok = AccessibilityHelper.startExternalActivityReliably(appCtx, launch)
            if (!ok) {
                return Result.failure(Exception("Could not start connected AI app ($packageName)."))
            }
            showReturnPillIfNeeded(appCtx, coverUp)
            Result.success("launched")
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    private fun showReturnPillIfNeeded(appCtx: Context, coverUp: Boolean) {
        if (coverUp) return
        if (AccessibilityHelper.hasOverlayPermission(appCtx)) {
            val snap = FocusSessionStore.getSnapshot(appCtx)
            if (snap.isActive && snap.remainingMs > 0L) {
                FocusOverlayLockManager.showAllowedAppReturnPill(appCtx, snap)
            }
        }
    }

    fun hasMediaImagesPermission(context: Context): Boolean {
        val perm = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            android.Manifest.permission.READ_MEDIA_IMAGES
        } else {
            android.Manifest.permission.READ_EXTERNAL_STORAGE
        }
        return ContextCompat.checkSelfPermission(context, perm) == PackageManager.PERMISSION_GRANTED
    }

    /**
     * Checks Android MediaStore for the newest downloaded/saved image created strictly after
     * `sinceWallMs` (ignoring Smart Focus AI's own saved exports so we never loop on our own files).
     */
    fun findNewestExternalImageSince(context: Context, sinceWallMs: Long): Uri? {
        if (!hasMediaImagesPermission(context)) return null
        val minDateSec = ((sinceWallMs / 1000L) - 2L).coerceAtLeast(0L)
        val projection = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            arrayOf(
                MediaStore.Images.Media._ID,
                MediaStore.Images.Media.DATE_ADDED,
                MediaStore.Images.Media.RELATIVE_PATH,
                MediaStore.Images.Media.DISPLAY_NAME
            )
        } else {
            arrayOf(
                MediaStore.Images.Media._ID,
                MediaStore.Images.Media.DATE_ADDED,
                MediaStore.Images.Media.DISPLAY_NAME
            )
        }
        return try {
            context.contentResolver.query(
                MediaStore.Images.Media.EXTERNAL_CONTENT_URI,
                projection,
                "${MediaStore.Images.Media.DATE_ADDED} >= ?",
                arrayOf(minDateSec.toString()),
                "${MediaStore.Images.Media.DATE_ADDED} DESC"
            )?.use { cursor ->
                val idCol = cursor.getColumnIndexOrThrow(MediaStore.Images.Media._ID)
                val relCol = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    cursor.getColumnIndex(MediaStore.Images.Media.RELATIVE_PATH)
                } else -1
                val nameCol = cursor.getColumnIndex(MediaStore.Images.Media.DISPLAY_NAME)
                while (cursor.moveToNext()) {
                    val relPath = if (relCol >= 0) cursor.getString(relCol).orEmpty() else ""
                    val name = if (nameCol >= 0) cursor.getString(nameCol).orEmpty() else ""
                    if (relPath.contains("SmartFocusAI", ignoreCase = true)) continue
                    if (name.startsWith("SmartFocus_", ignoreCase = true)) continue
                    val id = cursor.getLong(idCol)
                    return@use ContentUris.withAppendedId(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, id)
                }
                null
            }
        } catch (_: Exception) {
            null
        }
    }

    fun formatCooldownRemaining(expiresAtMs: Long, nowMs: Long = System.currentTimeMillis()): String {
        val rem = (expiresAtMs - nowMs).coerceAtLeast(0L)
        if (rem <= 0L) return "Ready"
        val mins = (rem / 60_000L).coerceAtLeast(1L)
        val h = mins / 60L
        val m = mins % 60L
        return if (h > 0L && m > 0L) "${h}h ${m}m left"
        else if (h > 0L) "${h}h left"
        else "${m}m left"
    }
}
