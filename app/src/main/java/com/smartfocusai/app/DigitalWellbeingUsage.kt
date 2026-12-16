package com.smartfocusai.app

import android.app.AppOpsManager
import android.app.KeyguardManager
import android.app.usage.UsageEvents
import android.app.usage.UsageStats
import android.app.usage.UsageStatsManager
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.content.pm.PackageManager
import android.os.Build
import android.os.PowerManager
import android.os.Process
import android.provider.Settings
import android.view.inputmethod.InputMethodManager
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Analytics
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import kotlin.math.roundToInt

enum class UsagePeriod(val label: String, val days: Int) {
    DAILY("Daily", 1),
    WEEKLY("Weekly", 7),
    MONTHLY("Monthly", 30)
}

data class AppUsageEntry(
    val packageName: String,
    val appName: String,
    val foregroundTimeMs: Long
)

data class UsageReportSnapshot(
    val period: UsagePeriod,
    val generatedAtMs: Long,
    val totalForegroundMs: Long,
    val previousPeriodMs: Long?,
    val dailyTrendMs: List<Pair<String, Long>>,
    val apps: List<AppUsageEntry>
)

private const val USAGE_HISTORY_PREFS = "smart_focus_usage_reports"
private const val KEY_SAVED_REPORTS = "saved_reports_90d"
private const val MAX_RETENTION_MS = 90L * 24L * 60L * 60L * 1000L
private const val MAX_SAVED_REPORTS = 270

private val usageBarPalette: List<Color>
    get() = listOf(
        FocusPalette.Emerald,
        FocusPalette.MarigoldDeep,
        FocusPalette.Violet,
        FocusPalette.Terracotta,
        FocusPalette.Blue,
        FocusPalette.Olive
    )

internal data class RawUsageEvent(
    val packageName: String,
    val className: String,
    val eventType: Int,
    val timestampMs: Long,
    val instanceId: Int = 0
)

internal data class ComputedUsageResult(
    val perAppMs: Map<String, Long>,
    val totalScreenTimeMs: Long
)

internal object DigitalWellbeingUsage {

    // Canonical android.app.usage.UsageEvents.Event type codes (API 26–35 compatible)
    internal const val EVT_ACTIVITY_RESUMED = 1       // MOVE_TO_FOREGROUND / ACTIVITY_RESUMED
    internal const val EVT_ACTIVITY_PAUSED = 2        // MOVE_TO_BACKGROUND / ACTIVITY_PAUSED
    internal const val EVT_USER_INTERACTION = 7       // USER_INTERACTION (touch/interaction heartbeat)
    internal const val EVT_SCREEN_INTERACTIVE = 15    // SCREEN_INTERACTIVE (API 28+)
    internal const val EVT_SCREEN_NON_INTERACTIVE = 16 // SCREEN_NON_INTERACTIVE (API 28+)
    internal const val EVT_KEYGUARD_SHOWN = 17        // KEYGUARD_SHOWN (API 28+)
    internal const val EVT_KEYGUARD_HIDDEN = 18       // KEYGUARD_HIDDEN (API 28+)
    internal const val EVT_ACTIVITY_STOPPED = 23      // ACTIVITY_STOPPED (API 29+)
    internal const val EVT_ACTIVITY_DESTROYED = 24    // ACTIVITY_DESTROYED (API 29+)
    internal const val EVT_DEVICE_SHUTDOWN = 26       // DEVICE_SHUTDOWN (API 28+)
    internal const val EVT_DEVICE_STARTUP = 27        // DEVICE_STARTUP (API 28+)
    internal const val EVT_USER_STOPPED = 29          // USER_STOPPED (API 29+)

    private const val EVENT_LOOKBACK_MS = 24L * 60L * 60L * 1000L
    // 4-hour IPC chunks stay well beneath Android's ~1 MB Binder parcel limit on heavy days
    // so tail lifecycle events (PAUSED / SCREEN_NON_INTERACTIVE) are never silently truncated.
    private const val QUERY_CHUNK_MS = 4L * 60L * 60L * 1000L
    private const val USER_INTERACTION_THROTTLE_MS = 60_000L
    private const val MAX_ORPHAN_OPEN_CARRY_MS = 30L * 60L * 1000L
    private const val MAX_UNCONFIRMED_FORCE_CLOSE_MS = 30L * 60L * 1000L
    private const val MAX_NO_SCREEN_EVENTS_EXPLICIT_PAUSE_MS = 3L * 60L * 60L * 1000L
    private const val UNPAIRED_WAKE_KEEP_ALIVE_MS = 2L * 60L * 1000L
    private const val WAKE_BOUNCE_WINDOW_MS = 5_000L
    private const val WAKE_UNLOCK_RACE_WINDOW_MS = 3_000L
    private const val LEGACY_STOP_AFTER_RESUME_GRACE_MS = 2_500L
    private const val MIN_MEANINGFUL_INTERVAL_MS = 1_000L

    private val excludedSystemPackages = setOf(
        "android",
        "com.android.systemui",
        "com.android.keyguard",
        "com.android.permissioncontroller",
        "com.google.android.permissioncontroller",
        "com.samsung.android.permissioncontroller",
        "com.android.packageinstaller",
        "com.google.android.packageinstaller",
        "com.samsung.android.packageinstaller",
        "com.miui.packageinstaller",
        "com.android.wallpaper",
        "com.android.wallpapercropper",
        "com.google.android.apps.wallpaper",
        "com.android.aod",
        "com.samsung.android.app.aodservice",
        "com.miui.aod",
        "com.oneplus.aod",
        "com.oplus.aod",
        "com.android.intentresolver",
        "com.android.internal.systemui.navbar",
        "com.google.android.apps.wellbeing",
        "com.samsung.android.forest",
        "com.miui.face",
        "com.miui.freeform",
        "com.xiaomi.aon",
        "com.miui.keyguard",
        "com.oplus.lockscreen",
        "com.glance.internet",
        "com.miui.android.fashiongallery",
        "com.heytap.pictorial",
        "com.vivo.magazine",
        "com.samsung.android.dynamiclock",
        "com.samsung.android.app.cocktailbarservice",
        "com.android.dream.phototable",
        "com.android.systemui.dreams",
        "com.miui.securitycore",
        "com.coloros.safecenter",
        "com.iqoo.secure",
        "com.vivo.daemonService",
        "com.samsung.android.lool"
    )

    // Transient system overlays that briefly appear on top of an app (shade, autofill, permission
    // dialogs, share sheet, screenshot preview) without ending the underlying app session.
    private val transientOverlayPackages = setOf(
        "android",
        "com.android.systemui",
        "com.android.permissioncontroller",
        "com.google.android.permissioncontroller",
        "com.samsung.android.permissioncontroller",
        "com.android.intentresolver",
        "com.google.android.gms",
        "com.miui.freeform",
        "com.miui.notification",
        "com.miui.securityinputmethod",
        "com.miui.screenshot",
        "com.samsung.android.app.smartcapture",
        "com.oplus.screenshot",
        "com.oneplus.screenshot"
    )

    // User-visible system apps counted by Google Digital Wellbeing even when they lack a
    // direct CATEGORY_LAUNCHER entry on certain OEM ROMs (e.g., active call screen, Settings).
    private val visibleUtilityPackages = setOf(
        "com.android.settings",
        "com.miui.settings",
        "com.samsung.android.settings",
        "com.android.incallui",
        "com.samsung.android.incallui",
        "com.google.android.dialer",
        "com.android.dialer",
        "com.android.contacts",
        "com.android.camera",
        "com.android.camera2",
        "com.sec.android.app.camera",
        "com.google.android.GoogleCamera",
        "com.oplus.camera",
        "com.oneplus.camera",
        "com.miui.gallery",
        "com.sec.android.gallery3d",
        "com.coloros.gallery3d",
        "com.android.documentsui",
        "com.google.android.documentsui",
        "com.mi.android.globalFileexplorer",
        "com.sec.android.app.myfiles",
        "com.android.vending",
        "com.google.android.googlequicksearchbox"
    )

    private val excludedLauncherPrefixes = listOf(
        "com.google.android.apps.nexuslauncher",
        "com.android.launcher",
        "com.sec.android.app.launcher",
        "com.sec.android.app.easylauncher",
        "com.miui.home",
        "com.mi.android.globallauncher",
        "com.poco.launcher",
        "com.oneplus.launcher",
        "com.oppo.launcher",
        "com.oplus.launcher",
        "com.realme.launcher",
        "com.bbk.launcher",
        "com.vivo.launcher",
        "com.vivo.upslide",
        "com.iqoo.launcher",
        "com.nothing.launcher",
        "com.motorola.launcher",
        "com.transsion.launcher",
        "com.transsion.hilauncher",
        "com.transsion.XOSLauncher",
        "com.transsion.itel.launcher",
        "com.huawei.android.launcher",
        "com.hihonor.android.launcher",
        "com.asus.launcher",
        "com.lenovo.launcher",
        "com.zui.launcher",
        "com.sonyericsson.home",
        "com.lge.launcher",
        "com.hmdglobal.launcher",
        "com.teslacoilsw.launcher",
        "ch.deletescape.lawnchair",
        "app.lawnchair",
        "com.microsoft.launcher",
        "bitpit.launcher",
        "com.android.dreams"
    )

    fun hasUsageAccess(context: Context): Boolean {
        return try {
            val appOps = context.getSystemService(Context.APP_OPS_SERVICE) as AppOpsManager
            val mode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                appOps.unsafeCheckOpNoThrow(
                    AppOpsManager.OPSTR_GET_USAGE_STATS,
                    Process.myUid(),
                    context.packageName
                )
            } else {
                @Suppress("DEPRECATION")
                appOps.checkOpNoThrow(
                    AppOpsManager.OPSTR_GET_USAGE_STATS,
                    Process.myUid(),
                    context.packageName
                )
            }
            mode == AppOpsManager.MODE_ALLOWED
        } catch (_: Exception) {
            false
        }
    }

    fun openUsageAccessSettings(context: Context) {
        val intent = Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        try {
            context.startActivity(intent)
        } catch (_: Exception) {
        }
    }

    private fun startOfDayMs(wallMs: Long, dayOffset: Int = 0): Long {
        return Calendar.getInstance().apply {
            timeInMillis = wallMs
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
            if (dayOffset != 0) add(Calendar.DAY_OF_YEAR, dayOffset)
        }.timeInMillis
    }

    private fun resolveExcludedHomeAndImePackages(context: Context): Pair<Set<String>, Set<String>> {
        val pm = context.packageManager
        val homePkgs = HashSet<String>()
        try {
            val homeIntent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
            pm.queryIntentActivities(homeIntent, 0)
                .mapNotNull { it.activityInfo?.packageName }
                .forEach { homePkgs.add(it) }
        } catch (_: Exception) {
        }
        val imePkgs = HashSet<String>()
        try {
            val imm = context.getSystemService(Context.INPUT_METHOD_SERVICE) as? InputMethodManager
            imm?.enabledInputMethodList?.mapNotNull { it.packageName }?.forEach { imePkgs.add(it) }
            imm?.inputMethodList?.mapNotNull { it.packageName }?.forEach { imePkgs.add(it) }
        } catch (_: Exception) {
        }
        return homePkgs to imePkgs
    }

    /**
     * Resolves user-facing apps matching Google Digital Wellbeing rules:
     * - Includes all CATEGORY_LAUNCHER apps INCLUDING Smart Focus AI itself (Digital Wellbeing counts it!).
     * - Excludes Home launchers, SystemUI, PermissionController, PackageInstaller, AOD, and IME keyboards.
     */
    private fun resolveTrackedPackages(
        context: Context,
        homePackages: Set<String>,
        imePackages: Set<String>
    ): MutableSet<String> {
        val pm = context.packageManager
        val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        val result = HashSet<String>()
        try {
            pm.queryIntentActivities(intent, PackageManager.MATCH_ALL)
                .mapNotNull { it.activityInfo?.packageName }
                .forEach { pkg ->
                    if (!isExcludedFromWellbeing(pkg, homePackages, imePackages)) {
                        result.add(pkg)
                    }
                }
        } catch (_: Exception) {
        }
        // Include known user-visible system utilities (Settings, InCallUI/Dialer, Camera, Gallery, Files)
        for (pkg in visibleUtilityPackages) {
            if (!isExcludedFromWellbeing(pkg, homePackages, imePackages)) {
                result.add(pkg)
            }
        }
        // Always include Smart Focus AI itself just like Android Digital Wellbeing does.
        result.add(context.packageName)
        return result
    }

    /**
     * Supplements launcher discovery with any non-excluded package seen actually resuming a visible
     * activity in UsageEvents that has a launch intent (handles dual-apps / OEM packages missed by
     * single intent query without counting headless system services).
     */
    private fun expandTrackedWithVisibleEventPackages(
        context: Context,
        tracked: MutableSet<String>,
        events: List<RawUsageEvent>,
        homePackages: Set<String>,
        imePackages: Set<String>
    ) {
        val pm = context.packageManager
        val checked = HashSet<String>()
        for (evt in events) {
            if (evt.eventType != EVT_ACTIVITY_RESUMED) continue
            val pkg = evt.packageName
            if (pkg.isEmpty() || pkg in tracked || !checked.add(pkg)) continue
            if (pkg in transientOverlayPackages) continue
            if (isExcludedFromWellbeing(pkg, homePackages, imePackages)) continue
            val launchable = try {
                pm.getLaunchIntentForPackage(pkg) != null
            } catch (_: Exception) {
                false
            }
            if (launchable) {
                tracked.add(pkg)
            }
        }
    }

    private fun isLauncherPackage(packageName: String, homePackages: Set<String>): Boolean {
        if (packageName in homePackages) return true
        val lower = packageName.lowercase(Locale.ROOT)
        return excludedLauncherPrefixes.any { lower == it || lower.startsWith("$it.") }
    }

    private fun isExcludedFromWellbeing(
        packageName: String,
        homePackages: Set<String>,
        imePackages: Set<String>
    ): Boolean {
        if (packageName in excludedSystemPackages) return true
        if (packageName in imePackages) return true
        return isLauncherPackage(packageName, homePackages)
    }

    private fun isDeviceInteractiveAndUnlocked(context: Context): Boolean {
        return try {
            val pm = context.getSystemService(Context.POWER_SERVICE) as? PowerManager
            val km = context.getSystemService(Context.KEYGUARD_SERVICE) as? KeyguardManager
            val interactive = pm?.isInteractive != false
            val locked = km?.isKeyguardLocked == true
            interactive && !locked
        } catch (_: Exception) {
            true
        }
    }

    private val eventInstanceIdMethod: java.lang.reflect.Method? by lazy {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            runCatching { UsageEvents.Event::class.java.getMethod("getInstanceId") }.getOrNull()
        } else {
            null
        }
    }

    private fun readEventInstanceIdSafe(evt: UsageEvents.Event): Int {
        val method = eventInstanceIdMethod ?: return 0
        return runCatching { (method.invoke(evt) as? Int) ?: 0 }.getOrDefault(0)
    }

    private fun eventTypeTieBreakPriority(eventType: Int): Int = when (eventType) {
        EVT_DEVICE_SHUTDOWN -> 0
        EVT_DEVICE_STARTUP -> 1
        EVT_USER_STOPPED -> 2
        EVT_SCREEN_NON_INTERACTIVE -> 3
        EVT_KEYGUARD_SHOWN -> 4
        EVT_ACTIVITY_PAUSED -> 5
        EVT_ACTIVITY_STOPPED -> 6
        EVT_SCREEN_INTERACTIVE -> 7
        EVT_KEYGUARD_HIDDEN -> 8
        EVT_ACTIVITY_RESUMED -> 9
        else -> 10
    }

    /**
     * Loads raw UsageEvents from [queryStart, queryEnd] in 24-hour chunks so Android's 1 MB
     * Binder IPC parcel limit never truncates events on heavy-usage devices, captures API 29+
     * `instanceId` tokens for exact Activity instance pairing, deduplicates chunk boundaries,
     * and applies deterministic same-millisecond tie-breaking matching Digital Wellbeing.
     */
    private fun loadRawUsageEvents(
        manager: UsageStatsManager,
        queryStart: Long,
        queryEnd: Long
    ): List<RawUsageEvent> {
        if (queryEnd <= queryStart) return emptyList()

        val out = ArrayList<RawUsageEvent>(1024)
        val lastInteractionByPkg = HashMap<String, Long>()
        val evt = UsageEvents.Event()
        var chunkStart = queryStart
        while (chunkStart < queryEnd) {
            val chunkEnd = minOf(chunkStart + QUERY_CHUNK_MS, queryEnd)
            val events = try {
                manager.queryEvents(chunkStart, chunkEnd)
            } catch (_: Exception) {
                null
            }
            if (events != null) {
                while (events.hasNextEvent()) {
                    events.getNextEvent(evt)
                    val t = evt.eventType
                    if (t == EVT_ACTIVITY_RESUMED ||
                        t == EVT_ACTIVITY_PAUSED ||
                        t == EVT_ACTIVITY_STOPPED ||
                        t == EVT_USER_INTERACTION ||
                        t == EVT_SCREEN_INTERACTIVE ||
                        t == EVT_SCREEN_NON_INTERACTIVE ||
                        t == EVT_KEYGUARD_SHOWN ||
                        t == EVT_KEYGUARD_HIDDEN ||
                        t == EVT_DEVICE_SHUTDOWN ||
                        t == EVT_DEVICE_STARTUP ||
                        t == EVT_USER_STOPPED
                    ) {
                        val ts = evt.timeStamp
                        if (ts in queryStart..queryEnd) {
                            val pkg = evt.packageName ?: ""
                            if (t == EVT_USER_INTERACTION) {
                                if (pkg.isEmpty()) continue
                                val prevTs = lastInteractionByPkg[pkg]
                                if (prevTs != null && ts >= prevTs && (ts - prevTs) < USER_INTERACTION_THROTTLE_MS) {
                                    continue
                                }
                                lastInteractionByPkg[pkg] = ts
                            }
                            val instanceId = if (t == EVT_USER_INTERACTION) 0 else readEventInstanceIdSafe(evt)
                            out.add(
                                RawUsageEvent(
                                    packageName = pkg,
                                    className = evt.className.orEmpty(),
                                    eventType = t,
                                    timestampMs = ts,
                                    instanceId = instanceId
                                )
                            )
                        }
                    }
                }
            }
            chunkStart = chunkEnd
        }

        if (out.size <= 1) return out

        // Deterministic chronological ordering with lifecycle tie-break priority for equal timestamps.
        out.sortWith(
            compareBy<RawUsageEvent> { it.timestampMs }
                .thenBy { eventTypeTieBreakPriority(it.eventType) }
        )

        // Deduplicate exact overlapping events on 24h chunk boundaries.
        val deduped = ArrayList<RawUsageEvent>(out.size)
        var prev: RawUsageEvent? = null
        for (item in out) {
            if (prev == null ||
                item.timestampMs != prev.timestampMs ||
                item.eventType != prev.eventType ||
                item.instanceId != prev.instanceId ||
                item.packageName != prev.packageName ||
                item.className != prev.className
            ) {
                deduped.add(item)
                prev = item
            }
        }
        return deduped
    }

    /**
     * Pure, JVM-testable event-replay engine closely matching Android Digital Wellbeing:
     * 1. Replays 24h pre-midnight lookback events so midnight-crossing sessions & lock state clamp accurately.
     * 2. Pairs ACTIVITY_RESUMED with ACTIVITY_PAUSED / ACTIVITY_STOPPED by `(className, instanceId)`
     *    (API 29+) with per-key ref-counting and ignores stale ACTIVITY_DESTROYED, preventing lost
     *    30–40 min sessions during screen rotation / fullscreen YouTube / Chrome tab recreation.
     * 3. Handles fingerprint/face fast-unlock ordering races where ACTIVITY_RESUMED arrives shortly
     *    before SCREEN_INTERACTIVE or KEYGUARD_HIDDEN (re-anchoring start at screen-on/unlock).
     * 4. Prevents lockscreen notification wakeups from counting time when the stream reports
     *    KEYGUARD_HIDDEN reliably, without dropping days on OEM ROMs that omit KEYGUARD_HIDDEN.
     * 5. Discards unclosed sessions on DEVICE_STARTUP / DEVICE_SHUTDOWN (dead-battery / reboot reset)
     *    so overnight power-off hours are never counted as phantom screen time.
     * 6. Ignores transient system overlays (SystemUI shade, autofill, screenshot, permission prompts)
     *    while closing on Home launcher or another full-screen app resume.
     * 7. Merges overlapping wall-clock intervals per app AND globally for `totalScreenTimeMs`.
     */
    internal fun computeAccurateUsageFromEvents(
        events: List<RawUsageEvent>,
        trackedPackages: Set<String>,
        rangeStart: Long,
        rangeEnd: Long,
        imePackages: Set<String> = emptySet(),
        carryOpenAtRangeEnd: Boolean = true,
        streamEndMs: Long = rangeEnd,
        selfPackage: String = "",
        homePackages: Set<String> = emptySet()
    ): ComputedUsageResult {
        if (rangeEnd <= rangeStart) return ComputedUsageResult(emptyMap(), 0L)

        // Ensure deterministic order even if callers/tests pass equal timestamps slightly out of lifecycle order.
        val orderedEvents = if (events.size > 1) {
            events.sortedWith(
                compareBy<RawUsageEvent> { it.timestampMs }
                    .thenBy { eventTypeTieBreakPriority(it.eventType) }
            )
        } else {
            events
        }

        // Only hold resumes behind KEYGUARD_SHOWN if this device's stream actually emits KEYGUARD_HIDDEN.
        val streamSupportsKeyguardHidden = orderedEvents.any { it.eventType == EVT_KEYGUARD_HIDDEN }
        val streamSupportsScreenEvents = orderedEvents.any {
            it.eventType == EVT_SCREEN_INTERACTIVE || it.eventType == EVT_SCREEN_NON_INTERACTIVE
        }

        // pkg -> (activityInstanceKey -> latest resume timestampMs).
        // Idempotent map (NOT refCount!) so duplicate ACTIVITY_RESUMED events emitted by OEM ROMs
        // never leave an entry stuck at count=2 -> 1 overnight after a single ACTIVITY_PAUSED.
        val openActivities = HashMap<String, MutableMap<String, Long>>()
        // pkg -> (activityClassName -> timestampMs of an actual back-to-back duplicate RESUMED of the same class)
        // Used strictly for legacy instanceId==0 delayed ACTIVITY_STOPPED suppression after rotation.
        val duplicateResumeByClass = HashMap<String, MutableMap<String, Long>>()
        val pkgSessionStart = HashMap<String, Long>()
        val pkgLastAlive = HashMap<String, Long>()
        val perAppIntervals = HashMap<String, MutableList<Pair<Long, Long>>>()

        var isScreenOff = false
        var isKeyguardLocked = false
        var lastScreenInteractiveTs = Long.MIN_VALUE

        // Pending tracked app resumed while screen was briefly off (fingerprint/face unlock race)
        // or while keyguard was still locked awaiting KEYGUARD_HIDDEN.
        var pendingWakePkg: String? = null
        var pendingWakeKey: String = ""
        var pendingWakeCls: String = ""
        var pendingWakeTs: Long = 0L

        fun clearPendingWake() {
            pendingWakePkg = null
            pendingWakeKey = ""
            pendingWakeCls = ""
            pendingWakeTs = 0L
        }

        fun emitInterval(pkg: String, startMs: Long, endMs: Long) {
            if (pkg !in trackedPackages) return
            val clampedStart = maxOf(startMs, rangeStart)
            val clampedEnd = minOf(endMs, rangeEnd)
            if (clampedEnd > clampedStart) {
                perAppIntervals.getOrPut(pkg) { ArrayList() }.add(clampedStart to clampedEnd)
            }
        }

        fun closePackage(pkg: String, atMs: Long, isExplicitPause: Boolean = false) {
            openActivities.remove(pkg)
            duplicateResumeByClass.remove(pkg)
            val start = pkgSessionStart.remove(pkg) ?: run {
                pkgLastAlive.remove(pkg)
                return
            }
            val lastAlive = pkgLastAlive.remove(pkg) ?: start
            if (atMs <= start) return
            val effectiveEnd = if (isExplicitPause &&
                !streamSupportsScreenEvents &&
                (atMs - lastAlive) > MAX_NO_SCREEN_EVENTS_EXPLICIT_PAUSE_MS
            ) {
                // Rare legacy/OEM stream lacking screen on/off events entirely: prevent a single
                // delayed overnight PAUSED with zero touch/resume heartbeats from billing sleep.
                minOf(atMs, lastAlive + MAX_UNCONFIRMED_FORCE_CLOSE_MS)
            } else {
                atMs
            }
            if (effectiveEnd > start) {
                emitInterval(pkg, start, effectiveEnd)
            }
        }

        /**
         * Closes [pkg] when a DIFFERENT app or Home launcher resumes without [pkg] ever emitting
         * its own PAUSED/STOPPED or SCREEN_NON_INTERACTIVE. Preserves normal quick switches
         * (<= 30 min silent gap), while preventing a dropped pause + overnight sleep from billing
         * 7–8 phantom hours to [pkg].
         */
        fun forceClosePackage(pkg: String, atMs: Long) {
            openActivities.remove(pkg)
            duplicateResumeByClass.remove(pkg)
            val start = pkgSessionStart.remove(pkg) ?: run {
                pkgLastAlive.remove(pkg)
                return
            }
            val lastAlive = pkgLastAlive.remove(pkg) ?: start
            if (atMs <= start) return
            val silentGap = atMs - lastAlive
            val effectiveEnd = if (silentGap > MAX_UNCONFIRMED_FORCE_CLOSE_MS) {
                lastAlive
            } else {
                atMs
            }
            if (effectiveEnd > start) {
                emitInterval(pkg, start, effectiveEnd)
            }
        }

        fun closeAll(atMs: Long) {
            clearPendingWake()
            if (pkgSessionStart.isEmpty()) {
                openActivities.clear()
                duplicateResumeByClass.clear()
                pkgLastAlive.clear()
                return
            }
            val snapshotEntries = pkgSessionStart.entries.toList()
            openActivities.clear()
            duplicateResumeByClass.clear()
            pkgSessionStart.clear()
            pkgLastAlive.clear()
            for ((pkg, start) in snapshotEntries) {
                if (atMs > start) {
                    emitInterval(pkg, start, atMs)
                }
            }
        }

        fun forceCloseAll(atMs: Long) {
            clearPendingWake()
            val pkgs = pkgSessionStart.keys.toList()
            for (p in pkgs) {
                forceClosePackage(p, atMs)
            }
            openActivities.clear()
            duplicateResumeByClass.clear()
            pkgLastAlive.clear()
        }

        /**
         * Called when an UNPAIRED `SCREEN_INTERACTIVE` or `KEYGUARD_HIDDEN` arrives while the state
         * machine thinks the screen/keyguard was already open — proving a prior `SCREEN_NON_INTERACTIVE`
         * or `KEYGUARD_SHOWN` was dropped by the OS/Binder buffer (e.g. overnight sleep).
         * - Preserves fast-unlock races (`ts - start <= 3s`) by re-anchoring start to `ts`.
         * - Preserves active sessions touched within the last 2 minutes (guards against duplicate wake pings).
         * - Otherwise closes at `lastAlive` (preserving real confirmed usage, discarding phantom sleep).
         */
        fun reconcileOpenSessionsOnUnpairedWake(wakeTs: Long) {
            if (pkgSessionStart.isEmpty()) return
            val pkgs = pkgSessionStart.keys.toList()
            for (pkg in pkgs) {
                val start = pkgSessionStart[pkg] ?: continue
                val lastAlive = pkgLastAlive[pkg] ?: start
                val sinceStart = wakeTs - start
                val sinceAlive = wakeTs - lastAlive
                when {
                    sinceStart in 0L..WAKE_UNLOCK_RACE_WINDOW_MS -> {
                        pkgSessionStart[pkg] = wakeTs
                        pkgLastAlive[pkg] = wakeTs
                        openActivities[pkg]?.keys?.toList()?.forEach { k ->
                            openActivities[pkg]?.set(k, wakeTs)
                        }
                    }
                    sinceAlive in 0L..UNPAIRED_WAKE_KEEP_ALIVE_MS -> {
                        // Actively resumed/touched moments before a duplicate wake event — keep open.
                    }
                    else -> {
                        openActivities.remove(pkg)
                        duplicateResumeByClass.remove(pkg)
                        pkgSessionStart.remove(pkg)
                        pkgLastAlive.remove(pkg)
                        if (lastAlive > start) {
                            emitInterval(pkg, start, lastAlive)
                        }
                    }
                }
            }
        }

        fun discardAll() {
            clearPendingWake()
            openActivities.clear()
            duplicateResumeByClass.clear()
            pkgSessionStart.clear()
            pkgLastAlive.clear()
        }

        fun openActivity(pkg: String, actKey: String, clsName: String, atMs: Long) {
            // Force-close any previously active OTHER package (handles missed PAUSED & app switches
            // while refusing to bill >30m silent overnight tails).
            if (pkgSessionStart.isNotEmpty()) {
                val others = pkgSessionStart.keys.filter { it != pkg }
                for (other in others) {
                    forceClosePackage(other, atMs)
                }
            }
            if (pkg in trackedPackages) {
                val map = openActivities.getOrPut(pkg) { HashMap() }
                val prevKeyTs = map[actKey]
                if (prevKeyTs != null && clsName.isNotEmpty() && (atMs - prevKeyTs) >= 0L) {
                    // Same class resumed again while still active (e.g. legacy zero-instanceId rotation).
                    duplicateResumeByClass.getOrPut(pkg) { HashMap() }[clsName] = atMs
                }
                map[actKey] = atMs
                val prevAlive = pkgLastAlive[pkg]
                pkgLastAlive[pkg] = if (prevAlive != null) maxOf(prevAlive, atMs) else atMs
                // Preserve earliest open timestamp when a second activity opens inside the same app.
                if (!pkgSessionStart.containsKey(pkg)) {
                    pkgSessionStart[pkg] = atMs
                }
            }
        }

        fun promotePendingWakeIfFresh(atMs: Long, requireUnlockRaceWindow: Boolean) {
            val pPkg = pendingWakePkg ?: return
            val pKey = pendingWakeKey
            val pCls = pendingWakeCls
            val elapsed = atMs - pendingWakeTs
            clearPendingWake()
            if (elapsed < 0L) return
            if (requireUnlockRaceWindow && elapsed > WAKE_UNLOCK_RACE_WINDOW_MS) return
            openActivity(pPkg, pKey, pCls, atMs)
        }

        for (evt in orderedEvents) {
            val ts = evt.timestampMs
            if (ts > streamEndMs) break
            val pkg = evt.packageName
            val actKey = if (evt.instanceId != 0) "${evt.className}#${evt.instanceId}" else evt.className

            when (evt.eventType) {
                EVT_USER_INTERACTION -> {
                    if (!isScreenOff && !isKeyguardLocked && pkg.isNotEmpty() && pkgSessionStart.containsKey(pkg)) {
                        val prevAlive = pkgLastAlive[pkg] ?: ts
                        if (ts > prevAlive) {
                            pkgLastAlive[pkg] = ts
                        }
                    }
                }
                EVT_SCREEN_NON_INTERACTIVE -> {
                    closeAll(ts)
                    isScreenOff = true
                }
                EVT_SCREEN_INTERACTIVE -> {
                    val wasAlreadyOn = !isScreenOff
                    val isWakeBounce = lastScreenInteractiveTs != Long.MIN_VALUE &&
                        (ts - lastScreenInteractiveTs) in 0L..WAKE_BOUNCE_WINDOW_MS
                    lastScreenInteractiveTs = ts
                    isScreenOff = false
                    if (wasAlreadyOn && !isWakeBounce && pkgSessionStart.isNotEmpty()) {
                        reconcileOpenSessionsOnUnpairedWake(ts)
                    }
                    if (!isKeyguardLocked) {
                        promotePendingWakeIfFresh(ts, requireUnlockRaceWindow = true)
                    }
                }
                EVT_KEYGUARD_SHOWN -> {
                    closeAll(ts)
                    if (streamSupportsKeyguardHidden) {
                        isKeyguardLocked = true
                    }
                }
                EVT_KEYGUARD_HIDDEN -> {
                    val wasAlreadyUnlocked = !isScreenOff && !isKeyguardLocked
                    isScreenOff = false
                    isKeyguardLocked = false
                    if (wasAlreadyUnlocked && pkgSessionStart.isNotEmpty()) {
                        reconcileOpenSessionsOnUnpairedWake(ts)
                    }
                    // Promote any activity resumed just before unlock, anchoring start at unlock instant.
                    promotePendingWakeIfFresh(ts, requireUnlockRaceWindow = true)
                }
                EVT_DEVICE_SHUTDOWN -> {
                    // AOSP UsageStatsService writes DEVICE_SHUTDOWN at last persist before power-off;
                    // unclosed sessions lack a reliable pause timestamp and must be discarded.
                    discardAll()
                    isScreenOff = true
                    isKeyguardLocked = false
                }
                EVT_DEVICE_STARTUP -> {
                    // Never bridge an unclosed pre-reboot / dead-battery session across boot time!
                    discardAll()
                    isScreenOff = false
                    isKeyguardLocked = false
                }
                EVT_USER_STOPPED -> {
                    closeAll(ts)
                    isScreenOff = true
                    isKeyguardLocked = false
                }
                EVT_ACTIVITY_RESUMED -> {
                    if (pkg.isEmpty()) continue
                    // Ignore keyboards & transient overlays (SystemUI shade, autofill, permission dialogs)
                    // so the underlying app session stays continuous.
                    if (pkg in imePackages || pkg in transientOverlayPackages) continue

                    // Handle screen-off / lockscreen resumes:
                    // Save briefly ONLY for tracked apps so fingerprint/face fast-unlock races
                    // (RESUMED 10–1500ms before SCREEN_INTERACTIVE/KEYGUARD_HIDDEN) aren't dropped,
                    // while spurious background wakes (>3s before wake) stay strictly ignored.
                    if (isScreenOff || isKeyguardLocked) {
                        if (pkg in trackedPackages) {
                            pendingWakePkg = pkg
                            pendingWakeKey = actKey
                            pendingWakeCls = evt.className
                            pendingWakeTs = ts
                        } else if (isLauncherPackage(pkg, homePackages)) {
                            clearPendingWake()
                        }
                        continue
                    }

                    clearPendingWake()
                    if (pkg in trackedPackages) {
                        openActivity(pkg, actKey, evt.className, ts)
                    } else if (pkgSessionStart.isNotEmpty()) {
                        // User switched to Home launcher or another non-overlay full-screen package.
                        forceCloseAll(ts)
                    }
                }
                EVT_ACTIVITY_PAUSED,
                EVT_ACTIVITY_STOPPED -> {
                    if (pkg.isEmpty()) continue
                    if (pendingWakePkg == pkg &&
                        (pendingWakeKey == actKey || evt.className.isEmpty() || pendingWakeCls == evt.className)
                    ) {
                        clearPendingWake()
                    }
                    val map = openActivities[pkg] ?: continue

                    // On pre-API 29 or zero-instanceId streams, ignore a delayed ACTIVITY_STOPPED ONLY
                    // when a back-to-back duplicate RESUMED of the same class was just observed (rotation),
                    // NEVER after a single quick-glance open (which must close immediately!).
                    if (evt.eventType == EVT_ACTIVITY_STOPPED && evt.instanceId == 0 && evt.className.isNotEmpty()) {
                        val dupTs = duplicateResumeByClass[pkg]?.get(evt.className)
                        if (dupTs != null && (ts - dupTs) in 0L..LEGACY_STOP_AFTER_RESUME_GRACE_MS) {
                            duplicateResumeByClass[pkg]?.remove(evt.className)
                            continue
                        }
                    }

                    val removedResumeTs: Long? = when {
                        map.containsKey(actKey) -> map.remove(actKey)
                        evt.className.isEmpty() || map.containsKey("") -> map.remove("")
                        evt.instanceId != 0 -> {
                            // Unmatched instanceId belongs to an older destroyed/recreated instance —
                            // DO NOT close the newly resumed activity instance!
                            continue
                        }
                        evt.eventType == EVT_ACTIVITY_PAUSED && map.size == 1 &&
                            pkgSessionStart[pkg]?.let { ts - it >= 0L } == true -> {
                            // Some legacy OEMs alter alias activity class names between RESUMED and PAUSED.
                            val onlyTs = map.values.firstOrNull()
                            map.clear()
                            onlyTs
                        }
                        else -> null
                    }

                    // If the TOP-MOST (latest resumed) activity of this package just paused/stopped,
                    // any strictly older entries still in `map` are orphaned activities whose own PAUSED
                    // event was dropped during in-app navigation — clear them so the app closes cleanly!
                    if (removedResumeTs != null && map.isNotEmpty()) {
                        val newestRemaining = map.values.maxOrNull() ?: Long.MIN_VALUE
                        if (removedResumeTs >= newestRemaining) {
                            map.clear()
                        }
                    }
                    if (map.isEmpty()) {
                        closePackage(pkg, ts, isExplicitPause = true)
                    }
                }
                EVT_ACTIVITY_DESTROYED -> {
                    // Activities always emit PAUSED/STOPPED before leaving foreground; delayed GC
                    // DESTROYED callbacks for old background instances must never close an active session.
                }
            }
        }

        // Handle any session still active at streamEndMs (e.g. currently open app at `now`).
        // Always cap unclosed orphan tails to MAX_ORPHAN_OPEN_CARRY_MS beyond `lastAlive` — even for
        // `selfPackage` or historical ranges (`streamEndMs > rangeEnd`) — so an unclosed overnight
        // activity can never inflate a day by 8–24 phantom hours.
        if (carryOpenAtRangeEnd && !isScreenOff && !isKeyguardLocked && pkgSessionStart.isNotEmpty()) {
            for ((pkg, start) in pkgSessionStart.entries) {
                val lastAlive = pkgLastAlive[pkg] ?: start
                val capEnd = minOf(streamEndMs, lastAlive + MAX_ORPHAN_OPEN_CARRY_MS)
                if (capEnd > start) {
                    emitInterval(pkg, start, capEnd)
                }
            }
        }

        val perAppTotals = LinkedHashMap<String, Long>()
        val allMergedIntervals = ArrayList<Pair<Long, Long>>()
        for ((pkg, rawList) in perAppIntervals) {
            val merged = mergeIntervals(rawList)
            var sum = 0L
            for ((s, e) in merged) {
                sum += (e - s)
                allMergedIntervals.add(s to e)
            }
            if (sum >= MIN_MEANINGFUL_INTERVAL_MS) {
                perAppTotals[pkg] = sum
            }
        }

        val globalMerged = mergeIntervals(allMergedIntervals)
        var totalWallMs = 0L
        for ((s, e) in globalMerged) {
            totalWallMs += (e - s)
        }
        totalWallMs = totalWallMs.coerceAtMost(rangeEnd - rangeStart)

        return ComputedUsageResult(
            perAppMs = perAppTotals,
            totalScreenTimeMs = totalWallMs
        )
    }

    internal fun mergeIntervals(intervals: List<Pair<Long, Long>>): List<Pair<Long, Long>> {
        if (intervals.size <= 1) return intervals.filter { it.second > it.first }
        val sorted = intervals.filter { it.second > it.first }.sortedBy { it.first }
        if (sorted.isEmpty()) return emptyList()
        val out = ArrayList<Pair<Long, Long>>(sorted.size)
        var curStart = sorted[0].first
        var curEnd = sorted[0].second
        for (i in 1 until sorted.size) {
            val (s, e) = sorted[i]
            if (s <= curEnd) {
                if (e > curEnd) curEnd = e
            } else {
                out.add(curStart to curEnd)
                curStart = s
                curEnd = e
            }
        }
        out.add(curStart to curEnd)
        return out
    }

    /**
     * Bucketed fallback ONLY for days older than Android's retained UsageEvents history (~7–10 days).
     * Deduplicates overlapping UsageStats buckets by (packageName, firstTimeStamp, lastTimeStamp)
     * and requires the bucket midpoint to fall strictly inside [rangeStart, rangeEnd).
     */
    private fun queryOlderForegroundByBuckets(
        manager: UsageStatsManager,
        trackedPackages: Set<String>,
        rangeStart: Long,
        rangeEnd: Long
    ): Map<String, Long> {
        if (rangeEnd <= rangeStart) return emptyMap()
        val aggregated = LinkedHashMap<String, Long>()
        val seenBuckets = HashSet<String>()
        val rawStats: List<UsageStats> = try {
            manager.queryUsageStats(UsageStatsManager.INTERVAL_DAILY, rangeStart, rangeEnd) ?: emptyList()
        } catch (_: Exception) {
            emptyList()
        }

        for (stat in rawStats) {
            val pkg = stat.packageName ?: continue
            if (pkg !in trackedPackages) continue
            val firstTs = stat.firstTimeStamp
            val lastTs = stat.lastTimeStamp
            if (lastTs <= rangeStart || firstTs >= rangeEnd) continue
            val midpoint = firstTs + ((lastTs - firstTs) / 2L)
            if (midpoint !in rangeStart until rangeEnd) continue
            val bucketKey = "$pkg|$firstTs|$lastTs"
            if (!seenBuckets.add(bucketKey)) continue
            val fgMs = stat.totalTimeInForeground.coerceAtLeast(0L)
            val rawMs = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val visMs = stat.totalTimeVisible.coerceAtLeast(0L)
                if (visMs > 0L) minOf(fgMs, visMs) else fgMs
            } else {
                fgMs
            }
            val bucketSpan = (lastTs - firstTs).coerceAtLeast(0L)
            val timeMs = if (bucketSpan > 0L) rawMs.coerceAtMost(bucketSpan) else rawMs
            if (timeMs < MIN_MEANINGFUL_INTERVAL_MS) continue
            aggregated[pkg] = (aggregated[pkg] ?: 0L) + timeMs
        }
        return aggregated
    }

    private fun queryHybridRange(
        manager: UsageStatsManager,
        cachedEvents: List<RawUsageEvent>,
        earliestEventTs: Long?,
        trackedPackages: Set<String>,
        imePackages: Set<String>,
        homePackages: Set<String> = emptySet(),
        rangeStart: Long,
        rangeEnd: Long,
        streamEndMs: Long,
        carryOpenAtStreamEnd: Boolean,
        selfPackage: String
    ): ComputedUsageResult {
        if (rangeEnd <= rangeStart) return ComputedUsageResult(emptyMap(), 0L)
        if (cachedEvents.isEmpty() || earliestEventTs == null) {
            // On Android 11+ (API 30+), queryEvents() returns null when locked/post-boot.
            // Never fall back to rolling UTC INTERVAL_DAILY buckets for today or yesterday,
            // which bleed hours of prior-day usage (especially in non-UTC zones like IST UTC+5:30)
            // and inflate foreground time with screen-off playback.
            if (rangeStart >= startOfDayMs(streamEndMs, -1)) {
                return ComputedUsageResult(emptyMap(), 0L)
            }
            val bucketMap = queryOlderForegroundByBuckets(manager, trackedPackages, rangeStart, rangeEnd)
            return ComputedUsageResult(
                perAppMs = bucketMap,
                totalScreenTimeMs = bucketMap.values.sum().coerceAtMost(rangeEnd - rangeStart)
            )
        }
        // Android always retains recent UsageEvents (at least today & past several days).
        // Even if the user didn't unlock the phone between 00:00 and 08:00 AM today, UsageEvents is exact!
        val recentFloorMs = startOfDayMs(streamEndMs, -2)
        val effectiveEventFloor = minOf(startOfDayMs(earliestEventTs, 0), recentFloorMs)
        if (effectiveEventFloor <= rangeStart) {
            return computeAccurateUsageFromEvents(
                events = cachedEvents,
                trackedPackages = trackedPackages,
                rangeStart = rangeStart,
                rangeEnd = rangeEnd,
                imePackages = imePackages,
                carryOpenAtRangeEnd = carryOpenAtStreamEnd,
                streamEndMs = streamEndMs,
                selfPackage = selfPackage,
                homePackages = homePackages
            )
        }
        // Long range (e.g. Monthly 30d): use deduplicated daily buckets for days strictly before retained events,
        // and exact UsageEvents from splitDay..rangeEnd.
        if (effectiveEventFloor < rangeEnd) {
            val splitDay = effectiveEventFloor.coerceIn(rangeStart, rangeEnd)
            val olderMap = if (splitDay > rangeStart) {
                queryOlderForegroundByBuckets(manager, trackedPackages, rangeStart, splitDay)
            } else {
                emptyMap()
            }
            val recentRes = if (rangeEnd > splitDay) {
                computeAccurateUsageFromEvents(
                    events = cachedEvents,
                    trackedPackages = trackedPackages,
                    rangeStart = splitDay,
                    rangeEnd = rangeEnd,
                    imePackages = imePackages,
                    carryOpenAtRangeEnd = carryOpenAtStreamEnd,
                    streamEndMs = streamEndMs,
                    selfPackage = selfPackage,
                    homePackages = homePackages
                )
            } else {
                ComputedUsageResult(emptyMap(), 0L)
            }
            val combined = LinkedHashMap<String, Long>(olderMap)
            for ((pkg, ms) in recentRes.perAppMs) {
                combined[pkg] = (combined[pkg] ?: 0L) + ms
            }
            val total = (olderMap.values.sum() + recentRes.totalScreenTimeMs)
                .coerceAtMost(rangeEnd - rangeStart)
            return ComputedUsageResult(combined, total)
        }

        val bucketMap = queryOlderForegroundByBuckets(manager, trackedPackages, rangeStart, rangeEnd)
        return ComputedUsageResult(
            perAppMs = bucketMap,
            totalScreenTimeMs = bucketMap.values.sum().coerceAtMost(rangeEnd - rangeStart)
        )
    }

    fun autoSaveAndPruneReport(context: Context, snapshot: UsageReportSnapshot) {
        val prefs = context.getSharedPreferences(USAGE_HISTORY_PREFS, Context.MODE_PRIVATE)
        autoSaveAndPruneReport(prefs, snapshot)
    }

    /**
     * Deduplicates saved snapshots to at most one entry per (period, dayKey),
     * prunes records older than 90 days, and caps total entries.
     */
    internal fun autoSaveAndPruneReport(
        prefs: SharedPreferences,
        snapshot: UsageReportSnapshot
    ) {
        val nowMs = snapshot.generatedAtMs
        val cutoff = nowMs - MAX_RETENTION_MS
        val snapshotDayKey = FocusSessionStore.dayKey(nowMs)
        val snapshotSlotKey = "${snapshot.period.name}_$snapshotDayKey"

        val existingArray = try {
            JSONArray(prefs.getString(KEY_SAVED_REPORTS, "[]"))
        } catch (_: Exception) {
            JSONArray()
        }

        val kept = ArrayList<JSONObject>()
        for (i in 0 until existingArray.length()) {
            val item = existingArray.optJSONObject(i) ?: continue
            val ts = item.optLong("generatedAtMs", 0L)
            if (ts < cutoff) continue
            val itemPeriod = item.optString("period", "")
            val itemDay = item.optString("dayKey", "").ifBlank { FocusSessionStore.dayKey(ts) }
            if ("${itemPeriod}_$itemDay" == snapshotSlotKey) continue
            kept.add(item)
        }

        val currentObj = JSONObject().apply {
            put("period", snapshot.period.name)
            put("dayKey", snapshotDayKey)
            put("generatedAtMs", snapshot.generatedAtMs)
            put("totalForegroundMs", snapshot.totalForegroundMs)
            put("topApp", snapshot.apps.firstOrNull()?.appName ?: "")
        }
        kept.add(currentObj)

        val trimmed = if (kept.size > MAX_SAVED_REPORTS) kept.takeLast(MAX_SAVED_REPORTS) else kept
        val pruned = JSONArray()
        trimmed.forEach { pruned.put(it) }

        prefs.edit().putString(KEY_SAVED_REPORTS, pruned.toString()).apply()
    }

    fun getSavedHistoryCount90Days(context: Context): Int {
        val prefs = context.getSharedPreferences(USAGE_HISTORY_PREFS, Context.MODE_PRIVATE)
        return getSavedHistoryCount90Days(prefs, System.currentTimeMillis())
    }

    internal fun getSavedHistoryCount90Days(prefs: SharedPreferences, nowMs: Long): Int {
        val cutoff = nowMs - MAX_RETENTION_MS
        return try {
            val arr = JSONArray(prefs.getString(KEY_SAVED_REPORTS, "[]"))
            var count = 0
            for (i in 0 until arr.length()) {
                val ts = arr.optJSONObject(i)?.optLong("generatedAtMs", 0L) ?: 0L
                if (ts >= cutoff) count++
            }
            count
        } catch (_: Exception) {
            0
        }
    }

    fun buildSnapshot(context: Context, period: UsagePeriod): UsageReportSnapshot {
        val now = System.currentTimeMillis()
        val manager = context.getSystemService(Context.USAGE_STATS_SERVICE) as? UsageStatsManager
        if (!hasUsageAccess(context) || manager == null) {
            return UsageReportSnapshot(period, now, 0L, null, emptyList(), emptyList())
        }

        val pm = context.packageManager
        val (homePackages, imePackages) = resolveExcludedHomeAndImePackages(context)
        val trackedPackages = resolveTrackedPackages(context, homePackages, imePackages)
        val selfPkg = context.packageName
        val interactiveNow = isDeviceInteractiveAndUnlocked(context)

        val rangeStart = when (period) {
            UsagePeriod.DAILY -> startOfDayMs(now, 0)
            UsagePeriod.WEEKLY -> startOfDayMs(now, -6)
            UsagePeriod.MONTHLY -> startOfDayMs(now, -29)
        }

        // Load one shared UsageEvents timeline covering 7-day trend + pre-midnight lookback
        // (Android typically retains 7–10 days of granular UsageEvents).
        val trendStart = startOfDayMs(now, -6)
        val eventWindowStart = minOf(rangeStart, trendStart) - EVENT_LOOKBACK_MS
        val clampedEventStart = maxOf(eventWindowStart, startOfDayMs(now, -14))
        val rawEvents = loadRawUsageEvents(manager, clampedEventStart, now)
        expandTrackedWithVisibleEventPackages(context, trackedPackages, rawEvents, homePackages, imePackages)
        val earliestEventTs = rawEvents.firstOrNull()?.timestampMs

        val currentResult = queryHybridRange(
            manager = manager,
            cachedEvents = rawEvents,
            earliestEventTs = earliestEventTs,
            trackedPackages = trackedPackages,
            imePackages = imePackages,
            homePackages = homePackages,
            rangeStart = rangeStart,
            rangeEnd = now,
            streamEndMs = now,
            carryOpenAtStreamEnd = interactiveNow,
            selfPackage = selfPkg
        )

        val apps = currentResult.perAppMs.entries
            .filter { it.value >= MIN_MEANINGFUL_INTERVAL_MS }
            .sortedByDescending { it.value }
            .map { (pkg, ms) ->
                val label = try {
                    val info = pm.getApplicationInfo(pkg, 0)
                    pm.getApplicationLabel(info).toString()
                } catch (_: Exception) {
                    pkg
                }
                AppUsageEntry(pkg, label, ms)
            }

        // Wall-clock merged screen time (prevents overlap double-counting, matches Digital Wellbeing)
        val totalMs = currentResult.totalScreenTimeMs

        // Apples-to-apples previous period query using the exact same tracked-package filter & method.
        val prevStart = when (period) {
            UsagePeriod.DAILY -> startOfDayMs(now, -1)
            UsagePeriod.WEEKLY -> startOfDayMs(now, -13)
            UsagePeriod.MONTHLY -> startOfDayMs(now, -59)
        }
        val prevElapsedInWindow = (now - rangeStart).coerceAtLeast(60_000L)
        val prevEnd = minOf(rangeStart, prevStart + prevElapsedInWindow)
        val prevResult = queryHybridRange(
            manager = manager,
            cachedEvents = rawEvents,
            earliestEventTs = earliestEventTs,
            trackedPackages = trackedPackages,
            imePackages = imePackages,
            homePackages = homePackages,
            rangeStart = prevStart,
            rangeEnd = prevEnd,
            streamEndMs = now,
            carryOpenAtStreamEnd = interactiveNow,
            selfPackage = selfPkg
        )
        val previousPeriodMs = if (prevResult.totalScreenTimeMs > 0L) prevResult.totalScreenTimeMs else null

        // DST-safe 7-day trend computed from the exact same event stream (so today's bar == Daily total).
        val dayFormatter = SimpleDateFormat("EEE", Locale.getDefault())
        val trendList = mutableListOf<Pair<String, Long>>()
        for (offset in 6 downTo 0) {
            val dStart = startOfDayMs(now, -offset)
            val dEnd = if (offset == 0) now else startOfDayMs(now, -(offset - 1))
            val label = dayFormatter.format(Date(dStart))
            val dayMs = queryHybridRange(
                manager = manager,
                cachedEvents = rawEvents,
                earliestEventTs = earliestEventTs,
                trackedPackages = trackedPackages,
                imePackages = imePackages,
                homePackages = homePackages,
                rangeStart = dStart,
                rangeEnd = dEnd,
                streamEndMs = now,
                carryOpenAtStreamEnd = interactiveNow,
                selfPackage = selfPkg
            ).totalScreenTimeMs
            trendList.add(label to dayMs)
        }

        val snapshot = UsageReportSnapshot(
            period = period,
            generatedAtMs = now,
            totalForegroundMs = totalMs,
            previousPeriodMs = previousPeriodMs,
            dailyTrendMs = trendList,
            apps = apps
        )

        autoSaveAndPruneReport(context, snapshot)
        return snapshot
    }

    fun formatDurationShort(ms: Long): String {
        val safeMs = ms.coerceAtLeast(0L)
        if (safeMs < 1_000L) return "0m"
        if (safeMs < 60_000L) return "<1m"
        val totalMinutes = (safeMs + 30_000L) / 60_000L
        val hours = totalMinutes / 60L
        val mins = totalMinutes % 60L
        return when {
            hours > 0L && mins > 0L -> "${hours}h ${mins}m"
            hours > 0L -> "${hours}h"
            else -> "${mins}m"
        }
    }

    fun formatSharePercent(partMs: Long, totalMs: Long): String {
        if (totalMs <= 0L || partMs <= 0L) return "0%"
        val pct = (partMs.toDouble() / totalMs.toDouble()) * 100.0
        return if (pct < 1.0) "<1%" else "${pct.roundToInt()}%"
    }
}

@Composable
fun AppUsagePage(accent: Color) {
    val context = LocalContext.current
    // Survive rotation: keep the picked period (enums need an explicit saver to be saveable).
    val usagePeriodSaver = Saver<UsagePeriod, String>(
        save = { it.name },
        restore = { name -> UsagePeriod.entries.firstOrNull { it.name == name } }
    )
    var selectedPeriod by rememberSaveable(stateSaver = usagePeriodSaver) { mutableStateOf(UsagePeriod.DAILY) }
    var hasPermission by remember { mutableStateOf(DigitalWellbeingUsage.hasUsageAccess(context)) }
    var snapshot by remember { mutableStateOf<UsageReportSnapshot?>(null) }
    var showAllApps by remember { mutableStateOf(false) }
    var loading by remember { mutableStateOf(true) }
    var refreshTick by remember { mutableIntStateOf(0) }

    // Re-check permission & refresh automatically whenever returning from Android Settings.
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        val nowGranted = DigitalWellbeingUsage.hasUsageAccess(context)
        if (nowGranted != hasPermission || nowGranted) {
            hasPermission = nowGranted
            refreshTick++
        }
    }

    LaunchedEffect(selectedPeriod, refreshTick) {
        loading = true
        val granted = withContext(Dispatchers.IO) {
            DigitalWellbeingUsage.hasUsageAccess(context)
        }
        hasPermission = granted
        snapshot = if (granted) {
            withContext(Dispatchers.IO) {
                DigitalWellbeingUsage.buildSnapshot(context, selectedPeriod)
            }
        } else {
            null
        }
        loading = false
    }

    if (!hasPermission) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(FocusPalette.Bg)
                .padding(8.dp),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(28.dp))
                    .background(FocusPalette.Card)
                    .border(1.dp, FocusPalette.Border, RoundedCornerShape(28.dp))
                    .padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(66.dp)
                        .clip(CircleShape)
                        .background(FocusPalette.Coral),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Default.Analytics,
                        contentDescription = null,
                        tint = FocusPalette.TextPrimary,
                        modifier = Modifier.size(30.dp)
                    )
                }
                StatusBadgePill(
                    label = "ON-DEVICE ONLY",
                    dotColor = FocusPalette.Emerald,
                    backgroundColor = FocusPalette.CardSoft,
                    borderColor = FocusPalette.Border,
                    textColor = FocusPalette.TextPrimary
                )
                Text(
                    text = "Usage Access Needed",
                    color = FocusPalette.TextPrimary,
                    fontSize = 21.sp,
                    fontWeight = FontWeight.ExtraBold,
                    letterSpacing = (-0.4).sp
                )
                Text(
                    text = "Allow Usage Access in Android Settings to view accurate daily, weekly, and monthly screen-time reports. Data stays strictly on this device.",
                    color = FocusPalette.TextMuted,
                    fontSize = 13.sp,
                    textAlign = TextAlign.Center,
                    lineHeight = 19.sp
                )
                Button(
                    onClick = { DigitalWellbeingUsage.openUsageAccessSettings(context) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(52.dp),
                    shape = RoundedCornerShape(99.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = FocusPalette.Coral,
                        contentColor = Color.White
                    )
                ) {
                    Text("Open Usage Access Settings", fontWeight = FontWeight.ExtraBold, fontSize = 14.sp)
                }
                TextButton(onClick = { refreshTick++ }) {
                    Text("I've Enabled It — Refresh", color = FocusPalette.Coral, fontSize = 12.5.sp, fontWeight = FontWeight.Bold)
                }
            }
        }
        return
    }

    val currentSnapshot = snapshot
    val appsList = currentSnapshot?.apps.orEmpty()
    val visibleApps = if (showAllApps) appsList else appsList.take(6)
    val topApp = appsList.firstOrNull()
    val totalMs = currentSnapshot?.totalForegroundMs ?: 0L
    val prevMs = currentSnapshot?.previousPeriodMs
    val deltaPercent = if (prevMs != null && prevMs > 0L) {
        (((totalMs - prevMs).toDouble() / prevMs.toDouble()) * 100.0).roundToInt()
    } else {
        null
    }
    var stackedChartMode by remember { mutableStateOf(true) }
    val savedCount90d = remember(currentSnapshot?.generatedAtMs) {
        DigitalWellbeingUsage.getSavedHistoryCount90Days(context)
    }

    val heroDisplayMs = when (selectedPeriod) {
        UsagePeriod.DAILY -> totalMs
        UsagePeriod.WEEKLY -> {
            val activeDays = (currentSnapshot?.dailyTrendMs?.count { it.second > 0L } ?: 0).coerceAtLeast(1)
            totalMs / activeDays
        }
        UsagePeriod.MONTHLY -> totalMs / 30L
    }
    val heroCaption = when (selectedPeriod) {
        UsagePeriod.DAILY -> "Today's Total"
        UsagePeriod.WEEKLY -> "Daily Average · 7d Total ${DigitalWellbeingUsage.formatDurationShort(totalMs)}"
        UsagePeriod.MONTHLY -> "Daily Average · 30d Total ${DigitalWellbeingUsage.formatDurationShort(totalMs)}"
    }

    // Proportional weights for stacked bar visualization (Cyan / Blue / Violet)
    val stackedShares = remember(appsList, totalMs) {
        if (appsList.isEmpty() || totalMs <= 0L) {
            Triple(0.32f, 0.34f, 0.34f)
        } else {
            val s0 = appsList.getOrNull(0)?.foregroundTimeMs?.toFloat() ?: 0f
            val s1 = appsList.getOrNull(1)?.foregroundTimeMs?.toFloat() ?: 0f
            val rest = (totalMs.toFloat() - s0 - s1).coerceAtLeast(0f)
            val sum = (s0 + s1 + rest).coerceAtLeast(1f)
            Triple(
                (rest / sum).coerceIn(0.10f, 0.60f),
                (s1 / sum).coerceIn(0.10f, 0.50f),
                (s0 / sum).coerceIn(0.18f, 0.70f)
            ).let { (a, b, c) ->
                val norm = a + b + c
                Triple(a / norm, b / norm, c / norm)
            }
        }
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(FocusPalette.Bg),
        verticalArrangement = Arrangement.spacedBy(0.dp),
        contentPadding = PaddingValues(top = 4.dp, bottom = 20.dp)
    ) {
        // 1. Editorial Screen Time Header + Delta Pill + Circular Sand Refresh Button
        item {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 4.dp, bottom = 14.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(3.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        EditorialCoralGridEmblem(size = 11.dp)
                        Text(
                            text = "DIGITAL WELLBEING",
                            color = FocusPalette.TextMuted,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.ExtraBold,
                            letterSpacing = 1.1.sp
                        )
                    }
                    Text(
                        text = "Screen Time",
                        color = FocusPalette.TextPrimary,
                        fontSize = 27.sp,
                        fontWeight = FontWeight.ExtraBold,
                        letterSpacing = (-0.6).sp
                    )
                    if (deltaPercent != null) {
                        val isDown = deltaPercent <= 0
                        val deltaColor = if (isDown) FocusPalette.Emerald else FocusPalette.Coral
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(18.dp)
                                    .clip(CircleShape)
                                    .background(deltaColor.copy(alpha = 0.16f)),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = if (isDown) Icons.Default.ArrowDownward else Icons.Default.ArrowUpward,
                                    contentDescription = null,
                                    tint = deltaColor,
                                    modifier = Modifier.size(11.dp)
                                )
                            }
                            Text(
                                text = "${kotlin.math.abs(deltaPercent)}% ${if (isDown) "down" else "up"} from last ${selectedPeriod.label.lowercase(Locale.getDefault())}",
                                color = FocusPalette.TextSecondary,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    } else {
                        Text(
                            text = "Exact on-device UsageEvents · excludes launcher",
                            color = FocusPalette.TextMuted,
                            fontSize = 11.5.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                IconButton(
                    onClick = { refreshTick++ },
                    enabled = !loading,
                    modifier = Modifier
                        .size(42.dp)
                        .clip(CircleShape)
                        .background(FocusPalette.CardSoft)
                ) {
                    Icon(
                        imageVector = Icons.Default.Refresh,
                        contentDescription = "Refresh usage",
                        tint = if (loading) FocusPalette.TextMuted else FocusPalette.TextPrimary,
                        modifier = Modifier.size(19.dp)
                    )
                }
            }
        }

        // 2. Editorial Matte Jet-Black Active Pill Segmented Period Selector
        item {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 14.dp)
                    .clip(RoundedCornerShape(99.dp))
                    .background(FocusPalette.CardSoft)
                    .padding(4.dp),
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                UsagePeriod.entries.forEach { period ->
                    val isSelected = selectedPeriod == period
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(99.dp))
                            .background(
                                if (isSelected) {
                                    if (FocusPalette.isDarkMode) FocusPalette.Coral else FocusPalette.Ink
                                } else {
                                    Color.Transparent
                                }
                            )
                            .clickable {
                                selectedPeriod = period
                                showAllApps = false
                            }
                            .padding(vertical = 9.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = period.label,
                            color = if (isSelected) Color.White else FocusPalette.TextSecondary,
                            fontSize = 12.5.sp,
                            fontWeight = if (isSelected) FontWeight.ExtraBold else FontWeight.SemiBold
                        )
                    }
                }
            }
        }

        if (loading && currentSnapshot == null) {
            item {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 48.dp),
                    contentAlignment = Alignment.Center
                ) {
                    CircularProgressIndicator(color = FocusPalette.Coral)
                }
            }
        } else {
            // 3. Signature Botanical Studio Hero Screen Time Card with Hatched Slots & Warm Marigold Today Bar
            item {
                val trend = currentSnapshot?.dailyTrendMs.orEmpty()
                val maxDayMs = trend.maxOfOrNull { it.second }?.coerceAtLeast(1L) ?: 1L
                val heroTotalMin = (heroDisplayMs / 60_000L).toInt().coerceAtLeast(0)
                val todayIdx = (trend.lastIndex).coerceAtLeast(0)
                val todayBarMs = trend.lastOrNull()?.second ?: heroDisplayMs

                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 14.dp)
                        .clip(RoundedCornerShape(28.dp))
                        .background(FocusPalette.BotanicalHeroBrush)
                        .padding(18.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.Top
                    ) {
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(3.dp)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Text(
                                    text = heroCaption,
                                    color = FocusPalette.CoralMutedText,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Box(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(99.dp))
                                        .background(Color.White.copy(alpha = 0.14f))
                                        .padding(horizontal = 6.dp, vertical = 1.5.dp)
                                ) {
                                    Text(
                                        text = "EXACT SYNC",
                                        color = FocusPalette.Marigold,
                                        fontSize = 10.sp,
                                        fontWeight = FontWeight.ExtraBold,
                                        letterSpacing = 0.4.sp
                                    )
                                }
                            }
                            Text(
                                text = if (heroTotalMin > 0) {
                                    buildEditorialMixedDuration(
                                        totalMinutes = heroTotalMin,
                                        numSizeSp = 32f,
                                        unitSizeSp = 18f,
                                        numColor = Color.White,
                                        unitColor = FocusPalette.CoralSoft
                                    )
                                } else {
                                    buildEditorialMixedDuration(0, 32f, 18f, Color.White, FocusPalette.CoralSoft)
                                },
                                letterSpacing = (-0.6).sp,
                                style = TextStyle(fontFeatureSettings = "tnum")
                            )
                        }

                        // Compact Bars / Trend Pill Toggle
                        if (trend.isNotEmpty()) {
                            Row(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(99.dp))
                                    .background(Color.White.copy(alpha = 0.14f))
                                    .padding(3.dp),
                                horizontalArrangement = Arrangement.spacedBy(2.dp)
                            ) {
                                listOf(true to "Bars", false to "Trend").forEach { (isBars, lbl) ->
                                    val active = stackedChartMode == isBars
                                    Box(
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(99.dp))
                                            .background(if (active) FocusPalette.Marigold else Color.Transparent)
                                            .clickable { stackedChartMode = isBars }
                                            .padding(horizontal = 10.dp, vertical = 5.dp)
                                    ) {
                                        Text(
                                            text = lbl,
                                            color = if (active) FocusPalette.Ink else Color.White.copy(alpha = 0.88f),
                                            fontSize = 10.sp,
                                            fontWeight = if (active) FontWeight.ExtraBold else FontWeight.SemiBold
                                        )
                                    }
                                }
                            }
                        }
                    }

                    // Iconic Floating Cream Tooltip + Chunky Black & Diagonal-Striped Today Bars
                    if (trend.isNotEmpty()) {
                        val todayPillLabel = DigitalWellbeingUsage.formatDurationShort(todayBarMs)
                        BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
                            val totalW = maxWidth
                            val countF = trend.size.coerceAtLeast(1).toFloat()
                            val slotW = totalW / countF
                            val barCenterX = slotW * todayIdx + slotW / 2f
                            val pillW = 68.dp
                            val clampedX = (barCenterX - pillW / 2f).coerceIn(0.dp, (totalW - pillW).coerceAtLeast(0.dp))

                            Column(modifier = Modifier.fillMaxWidth()) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(31.dp)
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .offset(x = clampedX)
                                            .width(pillW)
                                            .height(25.dp)
                                            .clip(RoundedCornerShape(99.dp))
                                            .background(FocusPalette.TooltipBg),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Text(
                                            text = todayPillLabel,
                                            color = FocusPalette.Ink,
                                            fontSize = 10.sp,
                                            fontWeight = FontWeight.ExtraBold,
                                            maxLines = 1,
                                            style = TextStyle(fontFeatureSettings = "tnum")
                                        )
                                    }
                                    Canvas(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(31.dp)
                                    ) {
                                        val cx = (size.width / countF) * todayIdx + (size.width / (countF * 2f))
                                        val triTop = 24.dp.toPx()
                                        val triH = 5.dp.toPx()
                                        val triHalf = 4.dp.toPx()
                                        val p = Path().apply {
                                            moveTo(cx - triHalf, triTop)
                                            lineTo(cx + triHalf, triTop)
                                            lineTo(cx, triTop + triH)
                                            close()
                                        }
                                        drawPath(p, color = FocusPalette.TooltipBg)
                                    }
                                }

                                ScreenTimeBarChartCanvas(
                                    trend = trend,
                                    maxDayMs = maxDayMs,
                                    stacked = stackedChartMode,
                                    stackedShares = stackedShares,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(106.dp)
                                )
                            }
                        }

                        // Pixel-aligned day labels row
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            trend.forEachIndexed { idx, (dayLabel, _) ->
                                val isToday = idx == trend.lastIndex
                                Text(
                                    text = if (isToday) "Today" else dayLabel.take(1).uppercase(Locale.getDefault()),
                                    color = if (isToday) FocusPalette.Marigold else FocusPalette.CoralMutedText.copy(alpha = 0.85f),
                                    fontSize = if (isToday) 9.5.sp else 10.sp,
                                    fontWeight = if (isToday) FontWeight.ExtraBold else FontWeight.SemiBold,
                                    textAlign = TextAlign.Center,
                                    modifier = Modifier.weight(1f),
                                    maxLines = 1
                                )
                            }
                        }
                    }

                    // Footer summary
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = if (prevMs != null && prevMs > 0L) {
                                "Prev: ${DigitalWellbeingUsage.formatDurationShort(prevMs)}"
                            } else {
                                "${appsList.size} tracked apps"
                            },
                            color = FocusPalette.CoralMutedText,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            text = "Peak: ${DigitalWellbeingUsage.formatDurationShort(maxDayMs)}",
                            color = Color.White,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.ExtraBold,
                            style = TextStyle(fontFeatureSettings = "tnum")
                        )
                    }
                }
            }

            // 4. Two-Column Warm Sand Highlight Cards (Top App Ring + Top 3 Split Mini-Chart)
            item {
                val topThree = appsList.take(3)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 14.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    // Left: Top App Concentric Coral Ring Card
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(22.dp))
                            .background(FocusPalette.CardSoft)
                            .padding(14.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "TOP APP",
                                color = FocusPalette.TextMuted,
                                fontSize = 10.sp,
                                fontWeight = FontWeight.ExtraBold,
                                letterSpacing = 0.7.sp
                            )
                            Text(
                                text = if (topApp != null) DigitalWellbeingUsage.formatDurationShort(topApp.foregroundTimeMs) else "0m",
                                color = FocusPalette.Coral,
                                fontSize = 10.sp,
                                fontWeight = FontWeight.ExtraBold,
                                style = TextStyle(fontFeatureSettings = "tnum")
                            )
                        }
                        CircularUsageRing(
                            totalMs = totalMs,
                            topAppMs = topApp?.foregroundTimeMs ?: 0L,
                            accent = accent
                        )
                        Text(
                            text = topApp?.appName ?: "No activity yet",
                            color = FocusPalette.TextPrimary,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.ExtraBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }

                    // Right: Activity History & Violet Mini-Bar Trend Card
                    val trendValues = currentSnapshot?.dailyTrendMs.orEmpty().map { it.second }
                    val trendPeak = trendValues.maxOrNull()?.coerceAtLeast(1L) ?: 1L
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(22.dp))
                            .background(FocusPalette.CardSoft)
                            .padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "HISTORY",
                                color = FocusPalette.TextMuted,
                                fontSize = 10.sp,
                                fontWeight = FontWeight.ExtraBold,
                                letterSpacing = 0.7.sp
                            )
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(99.dp))
                                    .background(FocusPalette.Border)
                                    .padding(horizontal = 7.dp, vertical = 2.dp)
                            ) {
                                Text(
                                    text = "90d",
                                    color = FocusPalette.TextSecondary,
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }
                        Text(
                            text = "$savedCount90d logs",
                            color = FocusPalette.TextPrimary,
                            fontSize = 20.sp,
                            fontWeight = FontWeight.ExtraBold,
                            letterSpacing = (-0.4).sp,
                            style = TextStyle(fontFeatureSettings = "tnum")
                        )
                        Text(
                            text = "${appsList.size} active apps this ${selectedPeriod.label.lowercase(Locale.getDefault())}",
                            color = FocusPalette.TextMuted,
                            fontSize = 10.5.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        // Smooth quadratic Bezier area sparkline for calm studio analytics
                        Canvas(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(46.dp)
                        ) {
                            val barsCount = 7
                            val padded = if (trendValues.isEmpty()) {
                                List(7) { 0L }
                            } else {
                                trendValues.takeLast(7).let { list ->
                                    if (list.size < 7) List(7 - list.size) { 0L } + list else list
                                }
                            }
                            val hasAny = padded.any { it > 0L }
                            val fallback = listOf(0.42f, 0.30f, 0.56f, 0.88f, 0.60f, 0.48f, 0.72f)
                            val topPad = 6.dp.toPx()
                            val bottomPad = 4.dp.toPx()
                            val usableH = (size.height - topPad - bottomPad).coerceAtLeast(1f)
                            val pts = (0 until barsCount).map { i ->
                                val r = if (hasAny) {
                                    if (padded[i] > 0L) (padded[i].toFloat() / trendPeak.toFloat()).coerceIn(0.14f, 1f) else 0.12f
                                } else {
                                    fallback[i]
                                }
                                val x = size.width * (i.toFloat() / (barsCount - 1).toFloat())
                                val y = topPad + usableH * (1f - r)
                                Offset(x, y)
                            }
                            val curvePath = Path().apply {
                                moveTo(pts.first().x, pts.first().y)
                                for (i in 0 until pts.lastIndex) {
                                    val midX = (pts[i].x + pts[i + 1].x) / 2f
                                    val midY = (pts[i].y + pts[i + 1].y) / 2f
                                    quadraticTo(pts[i].x, pts[i].y, midX, midY)
                                }
                                lineTo(pts.last().x, pts.last().y)
                            }
                            val fillPath = Path().apply {
                                addPath(curvePath)
                                lineTo(pts.last().x, size.height)
                                lineTo(pts.first().x, size.height)
                                close()
                            }
                            drawPath(
                                path = fillPath,
                                brush = Brush.verticalGradient(
                                    colors = listOf(
                                        FocusPalette.Emerald.copy(alpha = 0.28f),
                                        FocusPalette.Emerald.copy(alpha = 0.02f)
                                    ),
                                    startY = topPad,
                                    endY = size.height
                                )
                            )
                            drawPath(
                                path = curvePath,
                                color = FocusPalette.Emerald,
                                style = Stroke(width = 2.4.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
                            )
                            val peakIdx = if (hasAny) padded.indices.maxByOrNull { padded[it] } ?: 6 else 3
                            val peakPt = pts[peakIdx]
                            drawCircle(color = Color.White, radius = 4.5.dp.toPx(), center = peakPt)
                            drawCircle(color = FocusPalette.MarigoldDeep, radius = 2.8.dp.toPx(), center = peakPt)
                        }
                    }
                }

                // Compact Top-3 Horizontal Editorial Pill Bars Card
                if (topThree.isNotEmpty() && totalMs > 0L) {
                    val primaryBarColor = if (FocusPalette.isDarkMode) FocusPalette.Marigold else FocusPalette.Ink
                    val pillColors = listOf(primaryBarColor, FocusPalette.Coral, FocusPalette.Violet)
                    val topPeak = topThree.first().foregroundTimeMs.coerceAtLeast(1L)
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(bottom = 14.dp)
                            .clip(RoundedCornerShape(22.dp))
                            .background(FocusPalette.Surface)
                            .padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = "TOP 3 BREAKDOWN",
                            color = FocusPalette.TextMuted,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.ExtraBold,
                            letterSpacing = 0.8.sp
                        )
                        topThree.forEachIndexed { idx, entry ->
                            val barRatio = (entry.foregroundTimeMs.toFloat() / topPeak.toFloat()).coerceIn(0.08f, 1f)
                            val fillCol = pillColors[idx % pillColors.size]
                            Column(
                                modifier = Modifier.fillMaxWidth(),
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = entry.appName,
                                        color = FocusPalette.TextPrimary,
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.Bold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f)
                                    )
                                    Spacer(Modifier.width(8.dp))
                                    Text(
                                        text = DigitalWellbeingUsage.formatDurationShort(entry.foregroundTimeMs),
                                        color = FocusPalette.TextPrimary,
                                        fontSize = 11.5.sp,
                                        fontWeight = FontWeight.ExtraBold,
                                        style = TextStyle(fontFeatureSettings = "tnum"),
                                        maxLines = 1
                                    )
                                }
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(10.dp)
                                        .clip(RoundedCornerShape(99.dp))
                                        .background(FocusPalette.Card)
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .fillMaxWidth(barRatio)
                                            .fillMaxHeight()
                                            .clip(RoundedCornerShape(99.dp))
                                            .background(fillCol)
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // 5. Most Used Grouped Section Header
            item {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 2.dp, vertical = 6.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = "Most Used",
                            color = FocusPalette.TextPrimary,
                            fontSize = 18.sp,
                            fontWeight = FontWeight.ExtraBold,
                            letterSpacing = (-0.3).sp
                        )
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(99.dp))
                                .background(FocusPalette.CardSoft)
                                .padding(horizontal = 8.dp, vertical = 2.dp)
                        ) {
                            Text(
                                text = "${appsList.size}",
                                color = FocusPalette.TextSecondary,
                                fontSize = 10.5.sp,
                                fontWeight = FontWeight.ExtraBold,
                                style = TextStyle(fontFeatureSettings = "tnum")
                            )
                        }
                    }

                    if (appsList.size > 6) {
                        TextButton(
                            onClick = { showAllApps = !showAllApps },
                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp)
                        ) {
                            Text(
                                text = if (showAllApps) "Show less" else "See all",
                                color = FocusPalette.TextMuted,
                                fontSize = 12.5.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }
                }
            }

            if (visibleApps.isEmpty()) {
                item {
                    Surface(
                        color = FocusPalette.CardSoft,
                        shape = RoundedCornerShape(22.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = "No launcher app usage recorded for this period yet.",
                            color = FocusPalette.TextMuted,
                            fontSize = 13.sp,
                            modifier = Modifier.padding(18.dp)
                        )
                    }
                }
            } else {
                // Virtualized Grouped Paper Card List
                itemsIndexed(visibleApps, key = { _, item -> item.packageName }) { idx, entry ->
                    val isFirst = idx == 0
                    val isLast = idx == visibleApps.lastIndex
                    val rowShape = when {
                        isFirst && isLast -> RoundedCornerShape(22.dp)
                        isFirst -> RoundedCornerShape(topStart = 22.dp, topEnd = 22.dp)
                        isLast -> RoundedCornerShape(bottomStart = 22.dp, bottomEnd = 22.dp)
                        else -> RoundedCornerShape(0.dp)
                    }
                    val barColor = usageBarPalette[idx % usageBarPalette.size]
                    val visualShare = if (totalMs > 0L) {
                        (entry.foregroundTimeMs.toFloat() / totalMs.toFloat()).coerceIn(0.04f, 1f)
                    } else {
                        0f
                    }
                    val shareLabel = DigitalWellbeingUsage.formatSharePercent(entry.foregroundTimeMs, totalMs)

                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(rowShape)
                            .background(FocusPalette.Card)
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 15.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            AppIconBadge(
                                packageName = entry.packageName,
                                appName = entry.appName,
                                size = 38.dp,
                                cornerRadius = 11.dp
                            )
                            Spacer(Modifier.width(12.dp))
                            Column(
                                modifier = Modifier.weight(1f),
                                verticalArrangement = Arrangement.spacedBy(5.dp)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = entry.appName,
                                        color = FocusPalette.TextPrimary,
                                        fontSize = 14.sp,
                                        fontWeight = FontWeight.Bold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f)
                                    )
                                    Spacer(Modifier.width(8.dp))
                                    Box(
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(99.dp))
                                            .background(FocusPalette.CardSoft)
                                            .padding(horizontal = 8.dp, vertical = 2.dp)
                                    ) {
                                        Text(
                                            text = DigitalWellbeingUsage.formatDurationShort(entry.foregroundTimeMs),
                                            color = FocusPalette.TextPrimary,
                                            fontSize = 11.5.sp,
                                            fontWeight = FontWeight.ExtraBold,
                                            style = TextStyle(fontFeatureSettings = "tnum")
                                        )
                                    }
                                }
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .weight(1f)
                                            .height(5.dp)
                                            .clip(RoundedCornerShape(99.dp))
                                            .background(FocusPalette.CardSoft)
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .fillMaxWidth(visualShare)
                                                .fillMaxHeight()
                                                .clip(RoundedCornerShape(99.dp))
                                                .background(barColor)
                                        )
                                    }
                                    Text(
                                        text = shareLabel,
                                        color = FocusPalette.TextMuted,
                                        fontSize = 10.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        style = TextStyle(fontFeatureSettings = "tnum")
                                    )
                                }
                            }
                            Spacer(Modifier.width(6.dp))
                            Icon(
                                imageVector = Icons.Default.ChevronRight,
                                contentDescription = null,
                                tint = FocusPalette.TextMuted.copy(alpha = 0.65f),
                                modifier = Modifier.size(16.dp)
                            )
                        }

                        if (!isLast) {
                            HorizontalDivider(
                                modifier = Modifier.padding(start = 65.dp, end = 15.dp),
                                color = FocusPalette.Border.copy(alpha = 0.7f)
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ScreenTimeBarChartCanvas(
    trend: List<Pair<String, Long>>,
    maxDayMs: Long,
    stacked: Boolean,
    stackedShares: Triple<Float, Float, Float>,
    modifier: Modifier = Modifier
) {
    Canvas(modifier = modifier) {
        if (size.width <= 0f || size.height <= 0f || trend.isEmpty()) return@Canvas

        val count = trend.size
        val hasAny = trend.any { it.second > 0L }
        val topPad = 6.dp.toPx()
        val usableH = (size.height - topPad).coerceAtLeast(1f)
        val gap = if (count <= 7) 6.dp.toPx() else 2.5.dp.toPx()
        val barW = ((size.width - gap * (count - 1).coerceAtLeast(0)) / count.toFloat()).coerceAtLeast(4.dp.toPx())
        val radius = CornerRadius(if (count <= 7) 10.dp.toPx() else 4.dp.toPx(), if (count <= 7) 10.dp.toPx() else 4.dp.toPx())
        val tops = ArrayList<Offset>(count)

        if (!stacked) {
            val dashEffect = PathEffect.dashPathEffect(floatArrayOf(6f, 8f), 0f)
            for (i in 0..2) {
                val y = topPad + (usableH * i / 2f)
                drawLine(
                    color = FocusPalette.TextPrimary.copy(alpha = 0.16f),
                    start = Offset(0f, y),
                    end = Offset(size.width, y),
                    strokeWidth = 1.dp.toPx(),
                    pathEffect = dashEffect
                )
            }
        }

        // Preserve stackedShares signal via subtle inner highlight in bar mode when multi-app active
        val (_, _, topShare) = stackedShares

        trend.forEachIndexed { idx, (_, dayMs) ->
            val isToday = idx == count - 1
            val ratio = if (hasAny) {
                when {
                    dayMs > 0L -> (dayMs.toFloat() / maxDayMs.toFloat()).coerceIn(0.22f, 1f)
                    isToday -> 0.34f
                    else -> 0.18f
                }
            } else {
                if (isToday) 0.72f else 0.28f + ((idx * 17) % 30) / 100f
            }
            val barH = (usableH * ratio).coerceAtLeast(14.dp.toPx())
            val left = idx * (barW + gap)
            val topY = size.height - barH
            tops.add(Offset(left + barW / 2f, topY))

            // Full-height diagonal-hatched translucent slot track behind every day
            val slotRect = RoundRect(left, topPad, left + barW, size.height, radius)
            val slotClip = Path().apply { addRoundRect(slotRect) }
            drawRoundRect(
                color = Color.White.copy(alpha = 0.08f),
                topLeft = Offset(left, topPad),
                size = Size(barW, usableH),
                cornerRadius = radius
            )
            if (count <= 10) {
                clipPath(slotClip) {
                    val step = 7.5.dp.toPx()
                    var sx = left - usableH
                    while (sx < left + barW + usableH) {
                        drawLine(
                            color = Color.White.copy(alpha = 0.11f),
                            start = Offset(sx, size.height),
                            end = Offset(sx + usableH * 0.85f, topPad),
                            strokeWidth = 1.1.dp.toPx()
                        )
                        sx += step
                    }
                }
            }

            if (isToday) {
                // Warm Marigold highlighted active Today bar
                drawRoundRect(
                    brush = Brush.verticalGradient(
                        colors = listOf(Color(0xFFF7CF68), FocusPalette.Marigold, Color(0xFFDF9F1F)),
                        startY = topY,
                        endY = size.height
                    ),
                    topLeft = Offset(left, topY),
                    size = Size(barW, barH),
                    cornerRadius = radius
                )
                drawRoundRect(
                    color = Color.White.copy(alpha = 0.55f),
                    topLeft = Offset(left, topY),
                    size = Size(barW, barH),
                    cornerRadius = radius,
                    style = Stroke(width = 1.4.dp.toPx())
                )
            } else {
                // Luminous calm mint-sage rounded bar for past days
                drawRoundRect(
                    color = if (stacked) Color(0xFF9BE2CD).copy(alpha = 0.86f) else Color(0xFF9BE2CD).copy(alpha = 0.55f),
                    topLeft = Offset(left, topY),
                    size = Size(barW, barH),
                    cornerRadius = radius
                )
                if (stacked && dayMs > 0L && topShare > 0.05f && count <= 10) {
                    val capH = (barH * topShare.coerceIn(0.15f, 0.55f)).coerceAtMost(barH)
                    drawRoundRect(
                        color = Color.White.copy(alpha = 0.18f),
                        topLeft = Offset(left, topY),
                        size = Size(barW, capH),
                        cornerRadius = radius
                    )
                }
            }
        }

        // Crisp alabaster connecting trend line with matte jet-black nodes in Trend mode
        if (!stacked && tops.size >= 2) {
            val linePath = Path().apply {
                moveTo(tops.first().x, tops.first().y)
                for (i in 1 until tops.size) {
                    lineTo(tops[i].x, tops[i].y)
                }
            }
            drawPath(
                path = linePath,
                color = FocusPalette.Card,
                style = Stroke(width = 2.2.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
            )
            tops.forEachIndexed { idx, pt ->
                val isToday = idx == tops.lastIndex
                drawCircle(
                    color = FocusPalette.Card,
                    radius = if (isToday) 4.6.dp.toPx() else 3.2.dp.toPx(),
                    center = pt
                )
                drawCircle(
                    color = FocusPalette.TextPrimary,
                    radius = if (isToday) 2.2.dp.toPx() else 1.5.dp.toPx(),
                    center = pt
                )
            }
        }
    }
}

@Composable
private fun CircularUsageRing(
    totalMs: Long,
    topAppMs: Long,
    accent: Color
) {
    val sweep = if (totalMs > 0L && topAppMs > 0L) {
        ((topAppMs.toFloat() / totalMs.toFloat()) * 360f).coerceIn(18f, 360f)
    } else {
        0f
    }

    Box(
        modifier = Modifier.size(86.dp),
        contentAlignment = Alignment.Center
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val strokePx = 9.dp.toPx()
            val inset = strokePx / 2f
            val arcSize = Size(size.width - strokePx, size.height - strokePx)

            drawArc(
                color = FocusPalette.CoralWash,
                startAngle = 0f,
                sweepAngle = 360f,
                useCenter = false,
                topLeft = Offset(inset, inset),
                size = arcSize,
                style = Stroke(width = strokePx, cap = StrokeCap.Round)
            )

            if (sweep > 0f) {
                drawArc(
                    brush = Brush.sweepGradient(
                        0.00f to FocusPalette.CoralSoft,
                        0.50f to FocusPalette.CoralMid,
                        0.75f to if (accent == FocusPalette.Cyan) FocusPalette.Coral else accent,
                        1.00f to FocusPalette.CoralSoft
                    ),
                    startAngle = -90f,
                    sweepAngle = sweep,
                    useCenter = false,
                    topLeft = Offset(inset, inset),
                    size = arcSize,
                    style = Stroke(width = strokePx, cap = StrokeCap.Round)
                )
            }
        }

        // Solid matte jet-black editorial center matching Focus Timer core
        Box(
            modifier = Modifier
                .size(56.dp)
                .clip(CircleShape)
                .background(FocusPalette.Ink),
            contentAlignment = Alignment.Center
        ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(
                    text = DigitalWellbeingUsage.formatSharePercent(topAppMs, totalMs),
                    color = Color.White,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.ExtraBold,
                    style = TextStyle(fontFeatureSettings = "tnum")
                )
                Text(
                    text = "share",
                    color = Color(0xFFD6CEC6),
                    fontSize = 10.sp
                )
            }
        }
    }
}
