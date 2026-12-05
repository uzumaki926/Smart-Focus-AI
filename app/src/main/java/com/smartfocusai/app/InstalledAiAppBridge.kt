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

internal data class KnownAiAppSpec(
    val packageName: String,
    val fallbackName: String,
    val priority: Int,
    val isDedicatedAiApp: Boolean = true,
    val supportsSendText: Boolean = true
)

data class InstalledAiAppInfo(
    val packageName: String,
    val displayName: String,
    val isLimited: Boolean = false,
    val limitExpiresAtMs: Long = 0L,
    val isPreinstalled: Boolean = false,
    val isDedicatedAiApp: Boolean = true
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
    val triedPackages: List<String> = emptyList()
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
    @Volatile var autoSubmitted: Boolean = false,
    @Volatile var lastAutoSubmitAttemptMs: Long = 0L,
    @Volatile var rotatedFromAppName: String? = null,
    @Volatile var allAppsLimitedFallback: Boolean = false,
    @Volatile var lastStatusNote: String = ""
)

/**
 * Discovers AI apps installed on the user's Android phone (Gemini, ChatGPT, Copilot, Grok,
 * Meta AI, Leonardo, ImagineArt, Bing, Canva, Adobe Express, Poe, Perplexity, Google App, etc.),
 * handles per-app limit cooldown & automatic multi-app rotation, detects refinement requests
 * ("nahi aur badhiya banao"), reads live device RAM load for the warning flash screen, and imports
 * generated images back into AI Tutor chat via Share-to-app, MediaStore watcher, or Photo Picker.
 */
object InstalledAiAppBridge {

    private const val PREFS_NAME = "smart_focus_ai_app_bridge"
    private const val KEY_LIMITS_JSON = "ai_app_limit_expiries"
    private const val KEY_PREFERRED_PKG = "preferred_ai_app_pkg"
    private const val DEFAULT_LIMIT_COOLDOWN_MS = 6L * 60L * 60L * 1000L // 6 hours
    private const val DELEGATION_SESSION_TTL_MS = 15L * 60L * 1000L // 15 minutes

    internal val knownAiApps: List<KnownAiAppSpec> = listOf(
        KnownAiAppSpec("com.google.android.apps.bard", "Google Gemini", priority = 1),
        KnownAiAppSpec("com.openai.chatgpt", "ChatGPT", priority = 2),
        KnownAiAppSpec("com.microsoft.copilot", "Microsoft Copilot", priority = 3),
        KnownAiAppSpec("ai.x.grok", "Grok", priority = 4),
        KnownAiAppSpec("com.facebook.stella", "Meta AI", priority = 5),
        KnownAiAppSpec("ai.leonardo.leonardo", "Leonardo AI", priority = 6),
        KnownAiAppSpec("com.vyroai.aiart", "ImagineArt", priority = 7),
        KnownAiAppSpec("com.microsoft.bing", "Microsoft Bing", priority = 8),
        KnownAiAppSpec("com.canva.editor", "Canva", priority = 9),
        KnownAiAppSpec("com.adobe.spark.post", "Adobe Express", priority = 10),
        KnownAiAppSpec("com.poe.android", "Poe AI", priority = 11),
        KnownAiAppSpec("ai.perplexity.app.android", "Perplexity", priority = 12),
        KnownAiAppSpec("ai.mistral.lechat", "Le Chat (Mistral)", priority = 13),
        KnownAiAppSpec("com.deepseek.chat", "DeepSeek", priority = 14),
        KnownAiAppSpec("com.anthropic.claude", "Claude", priority = 15),
        // Preinstalled Google App (includes Gemini / AI Mode on modern Android) as last installed fallback
        KnownAiAppSpec("com.google.android.googlequicksearchbox", "Google (Gemini)", priority = 50, isDedicatedAiApp = false, supportsSendText = false)
    )

    private val extraAiPackageKeywords = listOf(
        "wombo", "starryai", "ideogram", "nightcafe", "seaart", "tensorart",
        "remini", "pixlr", "fotor", "photoroom", "dola", "cici", "luzia",
        "qwen", "kimi", "doubao", "yuanbao", "bing.image", "aiart", "ai.image"
    )

    private val rateLimitPatterns = listOf(
        Regex("""\b(reached|hit|exceeded)\s+(your\s+|the\s+)?(daily\s+|free\s+|hourly\s+|monthly\s+)?(image\s+)?(generation\s+|creation\s+)?limit\b""", RegexOption.IGNORE_CASE),
        Regex("""\b(daily|free|image|generation|usage|message|rate)\s+limit\s+(reached|exceeded|hit|used|exhausted)\b""", RegexOption.IGNORE_CASE),
        Regex("""\blimit\s+for\s+(generating|creating)\s+images\b""", RegexOption.IGNORE_CASE),
        Regex("""\b(too\s+many\s+requests|quota\s+exceeded|out\s+of\s+credits|no\s+credits\s+left|0\s+credits\s+remaining|insufficient\s+credits)\b""", RegexOption.IGNORE_CASE),
        Regex("""\b(try\s+again\s+(in\s+\d+|later|tomorrow)|resets?\s+(in\s+\d+|at\s+\d+|tomorrow)|come\s+back\s+tomorrow)\b""", RegexOption.IGNORE_CASE),
        Regex("""\bupgrade\s+to\s+(plus|pro|go|premium|supergrok|ultra)\s+to\s+(generate|create|continue|unlock)\b""", RegexOption.IGNORE_CASE),
        Regex("""\b(you'?ve\s+used\s+all|ran\s+out\s+of)\s+(your\s+)?(free\s+)?(image|daily|generations|credits)\b""", RegexOption.IGNORE_CASE),
        Regex("""\b(limit\s+(khatam|poori|puri|ho\s*gayi|aa\s*gayi|over))\b""", RegexOption.IGNORE_CASE),
        Regex("""(सीमा\s*(समाप्त|पूरी|खत्म)|लिमिट\s*(पूरी|खत्म|समाप्त|आ\s*गई)|क्रेडिट\s*(खत्म|समाप्त))""")
    )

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
        rotatedFromAppName: String? = null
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
            rotatedFromAppName = rotatedFromAppName,
            lastStatusNote = if (rotatedFromAppName != null) {
                "$rotatedFromAppName reached its limit — switched to ${targetApp.displayName}."
            } else {
                "Sent prompt to ${targetApp.displayName}."
            }
        )
        currentSession = session
        delegationRevision++
        return session
    }

    fun clearSession() {
        currentSession = null
        delegationRevision++
    }

    fun markAllAppsLimitedFallback(lastAppName: String) {
        currentSession?.let {
            it.allAppsLimitedFallback = true
            it.lastStatusNote = "$lastAppName reached its limit — switching to built-in AI generator."
            delegationRevision++
        }
    }

    private fun prefs(context: Context): SharedPreferences =
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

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

    /** Returns all AI image-capable apps currently installed on this phone, sorted by priority. */
    fun discoverInstalledAiApps(
        context: Context,
        nowMs: Long = System.currentTimeMillis()
    ): List<InstalledAiAppInfo> {
        val pm = context.applicationContext.packageManager
        val limits = readLimitExpiries(prefs(context), nowMs)
        val preferredPkg = prefs(context).getString(KEY_PREFERRED_PKG, "").orEmpty()
        val found = LinkedHashMap<String, Pair<Int, InstalledAiAppInfo>>()

        // 1. Check curated catalog first (including preinstalled Google Gemini / Google App)
        for (spec in knownAiApps) {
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
            val effectivePriority = if (spec.packageName == preferredPkg) 0 else spec.priority
            found[spec.packageName] = effectivePriority to InstalledAiAppInfo(
                packageName = spec.packageName,
                displayName = label,
                isLimited = isLimited,
                limitExpiresAtMs = if (isLimited) exp else 0L,
                isPreinstalled = isPreinstalled,
                isDedicatedAiApp = spec.isDedicatedAiApp
            )
        }

        // 2. Also discover any extra installed AI image-generator apps from launcher list
        try {
            val launcherIntent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
            val activities = pm.queryIntentActivities(launcherIntent, 0)
            for (ri in activities) {
                val pkg = ri.activityInfo?.packageName ?: continue
                if (pkg == context.packageName || found.containsKey(pkg)) continue
                val lowerPkg = pkg.lowercase(Locale.ROOT)
                if (extraAiPackageKeywords.none { lowerPkg.contains(it) }) continue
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
                    isDedicatedAiApp = true
                )
            }
        } catch (_: Exception) {
        }

        val sorted = found.values
            .sortedBy { it.first }
            .map { it.second }

        // If at least one dedicated AI app exists (e.g. Gemini, ChatGPT, Copilot), keep generic Google App at the end.
        return sorted
    }

    /** Pure, JVM-testable selector picking the next non-limited installed AI app. */
    internal fun selectNextAvailableApp(
        installedApps: List<InstalledAiAppInfo>,
        excludePackages: Set<String> = emptySet(),
        preferPreinstalled: Boolean = false
    ): InstalledAiAppInfo? {
        val eligible = installedApps.filter { !it.isLimited && it.packageName !in excludePackages }
        if (eligible.isEmpty()) return null
        if (preferPreinstalled) {
            val dedicatedPre = eligible.firstOrNull { it.isPreinstalled && it.isDedicatedAiApp }
            if (dedicatedPre != null) return dedicatedPre
        }
        return eligible.firstOrNull { it.isDedicatedAiApp } ?: eligible.first()
    }

    fun setPreferredAiApp(context: Context, packageName: String) {
        prefs(context).edit().putString(KEY_PREFERRED_PKG, packageName.trim()).apply()
    }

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
        map[packageName] = nowMs + cooldownMs
        writeLimitExpiries(sharedPreferences, map)
    }

    fun clearAppLimit(context: Context, packageName: String) {
        val p = prefs(context)
        val map = readLimitExpiries(p, System.currentTimeMillis()).toMutableMap()
        map.remove(packageName)
        writeLimitExpiries(p, map)
    }

    fun clearAllLimits(context: Context) {
        prefs(context).edit().remove(KEY_LIMITS_JSON).apply()
    }

    internal fun readLimitExpiries(
        sharedPreferences: SharedPreferences,
        nowMs: Long
    ): Map<String, Long> {
        val raw = sharedPreferences.getString(KEY_LIMITS_JSON, "").orEmpty()
        if (raw.isBlank()) return emptyMap()
        return try {
            val obj = JSONObject(raw)
            val out = LinkedHashMap<String, Long>()
            val keys = obj.keys()
            while (keys.hasNext()) {
                val k = keys.next()
                val exp = obj.optLong(k, 0L)
                if (exp > nowMs) out[k] = exp
            }
            out
        } catch (_: Exception) {
            emptyMap()
        }
    }

    private fun writeLimitExpiries(sharedPreferences: SharedPreferences, map: Map<String, Long>) {
        val obj = JSONObject()
        map.forEach { (k, v) -> obj.put(k, v) }
        sharedPreferences.edit().putString(KEY_LIMITS_JSON, obj.toString()).apply()
    }

    /**
     * Marks `limitedPackage` as rate-limited and returns the next available installed AI app
     * on the phone, or null if all installed AI apps are currently rate-limited.
     */
    fun rotateAfterLimit(
        context: Context,
        limitedPackage: String,
        alreadyTried: Set<String> = emptySet(),
        nowMs: Long = System.currentTimeMillis()
    ): InstalledAiAppInfo? {
        markAppLimitReached(context, limitedPackage, nowMs = nowMs)
        val installed = discoverInstalledAiApps(context, nowMs)
        return selectNextAvailableApp(
            installedApps = installed,
            excludePackages = alreadyTried + limitedPackage
        ) ?: selectNextAvailableApp(
            installedApps = installed,
            excludePackages = setOf(limitedPackage)
        )
    }

    /** Checks whether visible text inside an installed AI app indicates a quota / rate limit screen. */
    internal fun isRateLimitScreenText(text: String): Boolean {
        val clean = text.trim()
        if (clean.length < 6) return false
        return rateLimitPatterns.any { it.containsMatchIn(clean) }
    }

    /**
     * Returns true when the user replies after a generated image asking to improve/redo it
     * (e.g. "nahi aur badhiya banao", "achha nahi hai", "make it better", "dusre ai se banao").
     */
    internal fun isImageRefinementRequest(prompt: String): Boolean {
        val clean = prompt.trim()
        if (clean.isEmpty()) return false
        if (GuruIntentRouter.isImageGenerationNegated(clean)) return false
        if (GuruIntentRouter.isPdfExportRequest(clean) || GuruIntentRouter.isSlidesExportRequest(clean)) return false
        return wantsSwitchToDifferentAiApp(clean) || refinementPatterns.any { it.containsMatchIn(clean) }
    }

    /** Returns true when user asks to switch to another installed AI app or reports a limit. */
    internal fun wantsSwitchToDifferentAiApp(prompt: String): Boolean {
        val clean = prompt.trim()
        return clean.isNotEmpty() && switchAppPatterns.any { it.containsMatchIn(clean) }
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

    /** Formats a clear prompt instruction to paste/send into an installed AI chat app. */
    fun formatPromptForExternalAiApp(visualPrompt: String): String {
        val clean = visualPrompt.trim()
        if (clean.startsWith("generate ", ignoreCase = true) ||
            clean.startsWith("create ", ignoreCase = true) ||
            clean.startsWith("draw ", ignoreCase = true) ||
            clean.startsWith("paint ", ignoreCase = true)
        ) {
            return clean
        }
        return "Generate a high-quality image of: $clean"
    }

    /**
     * Copies prompt to clipboard, temporarily allowlists `targetApp` during active Focus Sessions,
     * and launches the installed AI app (via ACTION_SEND if supported, else launcher activity).
     */
    fun launchInstalledAiApp(
        context: Context,
        targetApp: InstalledAiAppInfo,
        visualPrompt: String
    ): Result<String> {
        val appCtx = context.applicationContext
        val outboundPrompt = formatPromptForExternalAiApp(visualPrompt)

        // 1. Copy prompt to clipboard so user (or optional accessibility helper) always has it ready.
        try {
            val cm = appCtx.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
            cm?.setPrimaryClip(ClipData.newPlainText("Smart Focus AI Prompt", outboundPrompt))
        } catch (_: Exception) {
        }

        // 2. Allow Focus Lock / Screen Pin to open THIS specific AI app without blocking or flashing.
        MainActivity.releaseScreenPinIfActive(forAllowedLaunch = true)
        FocusSessionStore.markAllowedExternalLaunch(packageName = targetApp.packageName)

        // 3. Try ACTION_SEND text/plain directly into the target AI app if it accepts text shares.
        val pm = appCtx.packageManager
        val spec = knownAiApps.firstOrNull { it.packageName == targetApp.packageName }
        if (spec == null || spec.supportsSendText) {
            val sendIntent = Intent(Intent.ACTION_SEND).apply {
                type = "text/plain"
                `package` = targetApp.packageName
                putExtra(Intent.EXTRA_TEXT, outboundPrompt)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            val resolved = runCatching { sendIntent.resolveActivity(pm) }.getOrNull()
            if (resolved != null) {
                return try {
                    appCtx.startActivity(sendIntent)
                    showReturnPillIfOverlayAllowed(appCtx)
                    Result.success("shared")
                } catch (_: Exception) {
                    launchViaLauncherIntent(appCtx, targetApp.packageName)
                }
            }
        }

        // 4. Fallback: launch the app directly (prompt is already in clipboard + auto-inserted if Accessibility is ON).
        return launchViaLauncherIntent(appCtx, targetApp.packageName)
    }

    private fun launchViaLauncherIntent(appCtx: Context, packageName: String): Result<String> {
        return try {
            val launch = appCtx.packageManager.getLaunchIntentForPackage(packageName)
                ?: return Result.failure(Exception("Could not open installed AI app ($packageName)."))
            launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            appCtx.startActivity(launch)
            showReturnPillIfOverlayAllowed(appCtx)
            Result.success("launched")
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    private fun showReturnPillIfOverlayAllowed(appCtx: Context) {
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
