package com.smartfocusai.app

import android.app.AppOpsManager
import android.app.KeyguardManager
import android.app.usage.UsageEvents
import android.app.usage.UsageStats
import android.app.usage.UsageStatsManager
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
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

private val usageBarPalette = listOf(
    FocusPalette.Coral,
    FocusPalette.Ink,
    FocusPalette.Violet,
    FocusPalette.Emerald,
    FocusPalette.Amber,
    FocusPalette.Cyan
)

internal data class RawUsageEvent(
    val packageName: String,
    val className: String,
    val eventType: Int,
    val timestampMs: Long
)

internal data class ComputedUsageResult(
    val perAppMs: Map<String, Long>,
    val totalScreenTimeMs: Long
)

internal object DigitalWellbeingUsage {

    // Canonical android.app.usage.UsageEvents.Event type codes (API 26–35 compatible)
    internal const val EVT_ACTIVITY_RESUMED = 1       // MOVE_TO_FOREGROUND / ACTIVITY_RESUMED
    internal const val EVT_ACTIVITY_PAUSED = 2        // MOVE_TO_BACKGROUND / ACTIVITY_PAUSED
    internal const val EVT_SCREEN_INTERACTIVE = 15    // SCREEN_INTERACTIVE (API 28+)
    internal const val EVT_SCREEN_NON_INTERACTIVE = 16 // SCREEN_NON_INTERACTIVE (API 28+)
    internal const val EVT_KEYGUARD_SHOWN = 17        // KEYGUARD_SHOWN (API 28+)
    internal const val EVT_KEYGUARD_HIDDEN = 18       // KEYGUARD_HIDDEN (API 28+)
    internal const val EVT_ACTIVITY_STOPPED = 23      // ACTIVITY_STOPPED (API 29+)
    internal const val EVT_ACTIVITY_DESTROYED = 24    // ACTIVITY_DESTROYED (API 29+)
    internal const val EVT_DEVICE_SHUTDOWN = 26       // DEVICE_SHUTDOWN (API 28+)
    internal const val EVT_DEVICE_STARTUP = 27        // DEVICE_STARTUP (API 28+)
    internal const val EVT_USER_STOPPED = 29          // USER_STOPPED (API 29+)

    private const val EVENT_LOOKBACK_MS = 12L * 60L * 60L * 1000L
    private const val MAX_ORPHAN_OPEN_CARRY_MS = 2L * 60L * 60L * 1000L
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
        "com.android.internal.systemui.navbar"
    )

    private val transientOverlayPackages = setOf(
        "com.android.permissioncontroller",
        "com.google.android.permissioncontroller",
        "com.samsung.android.permissioncontroller",
        "com.android.intentresolver"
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
    ): Set<String> {
        val pm = context.packageManager
        val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        val result = HashSet<String>()
        try {
            pm.queryIntentActivities(intent, 0)
                .mapNotNull { it.activityInfo?.packageName }
                .forEach { pkg ->
                    if (!isExcludedFromWellbeing(pkg, homePackages, imePackages)) {
                        result.add(pkg)
                    }
                }
        } catch (_: Exception) {
        }
        // Always include Smart Focus AI itself just like Android Digital Wellbeing does.
        result.add(context.packageName)
        return result
    }

    private fun isExcludedFromWellbeing(
        packageName: String,
        homePackages: Set<String>,
        imePackages: Set<String>
    ): Boolean {
        if (packageName in excludedSystemPackages) return true
        if (packageName in homePackages) return true
        if (packageName in imePackages) return true
        val lower = packageName.lowercase(Locale.ROOT)
        return excludedLauncherPrefixes.any { lower == it || lower.startsWith("$it.") }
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

    /**
     * Loads raw UsageEvents from [queryStart, queryEnd] once so daily, weekly, and 7-day trend
     * views all derive from the exact same timeline (zero rounding/bucket mismatch).
     */
    private fun loadRawUsageEvents(
        manager: UsageStatsManager,
        queryStart: Long,
        queryEnd: Long
    ): List<RawUsageEvent> {
        if (queryEnd <= queryStart) return emptyList()
        val events = try {
            manager.queryEvents(queryStart, queryEnd)
        } catch (_: Exception) {
            return emptyList()
        } ?: return emptyList()

        val out = ArrayList<RawUsageEvent>(512)
        val evt = UsageEvents.Event()
        while (events.hasNextEvent()) {
            events.getNextEvent(evt)
            val t = evt.eventType
            if (t == EVT_ACTIVITY_RESUMED ||
                t == EVT_ACTIVITY_PAUSED ||
                t == EVT_ACTIVITY_STOPPED ||
                t == EVT_ACTIVITY_DESTROYED ||
                t == EVT_SCREEN_INTERACTIVE ||
                t == EVT_SCREEN_NON_INTERACTIVE ||
                t == EVT_KEYGUARD_SHOWN ||
                t == EVT_KEYGUARD_HIDDEN ||
                t == EVT_DEVICE_SHUTDOWN ||
                t == EVT_DEVICE_STARTUP ||
                t == EVT_USER_STOPPED
            ) {
                val pkg = evt.packageName ?: ""
                if (evt.timeStamp in queryStart..queryEnd) {
                    out.add(
                        RawUsageEvent(
                            packageName = pkg,
                            className = evt.className.orEmpty(),
                            eventType = t,
                            timestampMs = evt.timeStamp
                        )
                    )
                }
            }
        }
        // Guarantee monotonic chronological ordering on OEMs whose event ring can emit equal/slightly skewed timestamps.
        if (out.size > 1) {
            var sorted = true
            for (i in 1 until out.size) {
                if (out[i].timestampMs < out[i - 1].timestampMs) {
                    sorted = false
                    break
                }
            }
            if (!sorted) {
                out.sortBy { it.timestampMs }
            }
        }
        return out
    }

    /**
     * Pure, JVM-testable event-replay engine modeled after Android Digital Wellbeing:
     * 1. Replays pre-midnight lookback events so midnight-crossing sessions are clamped accurately.
     * 2. Tracks active `(packageName -> setOf(className))` with ONE start timestamp per package so
     *    Activity1 -> Activity2 overlaps within an app neither drop time nor double-count.
     * 3. Closes other open packages immediately when a different app OR Home launcher resumes
     *    (eliminating orphaned multi-hour phantom sessions when an OEM misses ACTIVITY_PAUSED).
     * 4. Closes all sessions on SCREEN_NON_INTERACTIVE, KEYGUARD_SHOWN, DEVICE_SHUTDOWN, DEVICE_STARTUP, USER_STOPPED.
     * 5. Merges overlapping wall-clock intervals per app AND globally for `totalScreenTimeMs`.
     */
    internal fun computeAccurateUsageFromEvents(
        events: List<RawUsageEvent>,
        trackedPackages: Set<String>,
        rangeStart: Long,
        rangeEnd: Long,
        imePackages: Set<String> = emptySet(),
        carryOpenAtRangeEnd: Boolean = true,
        streamEndMs: Long = rangeEnd,
        selfPackage: String = ""
    ): ComputedUsageResult {
        if (rangeEnd <= rangeStart) return ComputedUsageResult(emptyMap(), 0L)

        val openActivities = HashMap<String, MutableSet<String>>()
        val pkgSessionStart = HashMap<String, Long>()
        val perAppIntervals = HashMap<String, MutableList<Pair<Long, Long>>>()
        var isScreenOff = false

        fun emitInterval(pkg: String, startMs: Long, endMs: Long) {
            if (pkg !in trackedPackages) return
            val clampedStart = maxOf(startMs, rangeStart)
            val clampedEnd = minOf(endMs, rangeEnd)
            if (clampedEnd > clampedStart) {
                perAppIntervals.getOrPut(pkg) { ArrayList() }.add(clampedStart to clampedEnd)
            }
        }

        fun closePackage(pkg: String, atMs: Long) {
            openActivities.remove(pkg)
            val start = pkgSessionStart.remove(pkg) ?: return
            if (atMs > start) {
                emitInterval(pkg, start, atMs)
            }
        }

        fun closeAll(atMs: Long) {
            if (pkgSessionStart.isEmpty()) {
                openActivities.clear()
                return
            }
            val snapshotEntries = pkgSessionStart.entries.toList()
            openActivities.clear()
            pkgSessionStart.clear()
            for ((pkg, start) in snapshotEntries) {
                if (atMs > start) {
                    emitInterval(pkg, start, atMs)
                }
            }
        }

        for (evt in events) {
            val ts = evt.timestampMs
            if (ts > streamEndMs) break
            val pkg = evt.packageName

            when (evt.eventType) {
                EVT_SCREEN_NON_INTERACTIVE -> {
                    closeAll(ts)
                    isScreenOff = true
                }
                EVT_SCREEN_INTERACTIVE -> {
                    isScreenOff = false
                }
                EVT_KEYGUARD_SHOWN,
                EVT_DEVICE_SHUTDOWN,
                EVT_DEVICE_STARTUP,
                EVT_USER_STOPPED -> {
                    closeAll(ts)
                    if (evt.eventType == EVT_DEVICE_SHUTDOWN) {
                        isScreenOff = true
                    } else if (evt.eventType == EVT_DEVICE_STARTUP) {
                        isScreenOff = false
                    }
                }
                EVT_KEYGUARD_HIDDEN -> {
                    isScreenOff = false
                }
                EVT_ACTIVITY_RESUMED -> {
                    if (pkg.isEmpty()) continue
                    // Ignore keyboards & transient system permission popups so the underlying app stays continuous.
                    if (pkg in imePackages || pkg in transientOverlayPackages) continue
                    // Skip spurious background wake-up resumes while the display is explicitly off.
                    if (isScreenOff) continue

                    // Close any previously active OTHER package (handles missed PAUSED & switches to Home/SystemUI).
                    if (pkgSessionStart.isNotEmpty()) {
                        val others = pkgSessionStart.keys.filter { it != pkg }
                        for (other in others) {
                            closePackage(other, ts)
                        }
                    }

                    if (pkg in trackedPackages) {
                        val clsKey = evt.className
                        val set = openActivities.getOrPut(pkg) { HashSet() }
                        set.add(clsKey)
                        // Preserve the earliest open timestamp when a second activity opens inside the same app!
                        if (!pkgSessionStart.containsKey(pkg)) {
                            pkgSessionStart[pkg] = ts
                        }
                    }
                }
                EVT_ACTIVITY_PAUSED,
                EVT_ACTIVITY_STOPPED,
                EVT_ACTIVITY_DESTROYED -> {
                    if (pkg.isEmpty()) continue
                    val set = openActivities[pkg] ?: continue
                    val clsKey = evt.className
                    if (!set.remove(clsKey)) {
                        if (clsKey.isEmpty() || set.contains("")) {
                            set.remove("")
                        } else if (evt.eventType == EVT_ACTIVITY_PAUSED && set.size == 1 &&
                            pkgSessionStart[pkg]?.let { ts - it >= 0L } == true
                        ) {
                            // Some OEMs omit/alter alias activity class names between RESUMED and PAUSED.
                            set.clear()
                        }
                    }
                    if (set.isEmpty()) {
                        closePackage(pkg, ts)
                    }
                }
            }
        }

        // Handle any session still active at streamEndMs (e.g. currently open app at `now` or crossing midnight).
        if (carryOpenAtRangeEnd && !isScreenOff && pkgSessionStart.isNotEmpty()) {
            for ((pkg, start) in pkgSessionStart.entries) {
                val capEnd = if (pkg == selfPackage || streamEndMs > rangeEnd) {
                    streamEndMs
                } else {
                    minOf(streamEndMs, start + MAX_ORPHAN_OPEN_CARRY_MS)
                }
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
            val timeMs = stat.totalTimeInForeground.coerceAtLeast(0L)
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
        rangeStart: Long,
        rangeEnd: Long,
        streamEndMs: Long,
        carryOpenAtStreamEnd: Boolean,
        selfPackage: String
    ): ComputedUsageResult {
        if (rangeEnd <= rangeStart) return ComputedUsageResult(emptyMap(), 0L)
        if (cachedEvents.isEmpty() || earliestEventTs == null) {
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
                selfPackage = selfPackage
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
                    selfPackage = selfPackage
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
        val earliestEventTs = rawEvents.firstOrNull()?.timestampMs

        val currentResult = queryHybridRange(
            manager = manager,
            cachedEvents = rawEvents,
            earliestEventTs = earliestEventTs,
            trackedPackages = trackedPackages,
            imePackages = imePackages,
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
    var selectedPeriod by remember { mutableStateOf(UsagePeriod.DAILY) }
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
                        tint = FocusPalette.Ink,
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
                        contentColor = FocusPalette.Ink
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
                        tint = if (loading) FocusPalette.TextMuted else FocusPalette.Ink,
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
                            .background(if (isSelected) FocusPalette.Ink else Color.Transparent)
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
            // 3. Signature Terracotta-Coral Hero Screen Time Card with Black + Striped Today Bar Chart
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
                        .background(FocusPalette.Coral)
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
                            verticalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                            Text(
                                text = heroCaption,
                                color = FocusPalette.Ink,
                                fontSize = 12.5.sp,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = if (heroTotalMin > 0) {
                                    buildEditorialMixedDuration(
                                        totalMinutes = heroTotalMin,
                                        numSizeSp = 31f,
                                        unitSizeSp = 18f,
                                        numColor = FocusPalette.Ink
                                    )
                                } else {
                                    buildEditorialMixedDuration(0, 31f, 18f, FocusPalette.Ink)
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
                                    .background(FocusPalette.Ink.copy(alpha = 0.14f))
                                    .padding(3.dp),
                                horizontalArrangement = Arrangement.spacedBy(2.dp)
                            ) {
                                listOf(true to "Bars", false to "Trend").forEach { (isBars, lbl) ->
                                    val active = stackedChartMode == isBars
                                    Box(
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(99.dp))
                                            .background(if (active) FocusPalette.Ink else Color.Transparent)
                                            .clickable { stackedChartMode = isBars }
                                            .padding(horizontal = 10.dp, vertical = 5.dp)
                                    ) {
                                        Text(
                                            text = lbl,
                                            color = if (active) Color.White else FocusPalette.Ink,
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
                                            fontSize = 9.5.sp,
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
                                    color = if (isToday) FocusPalette.Ink else FocusPalette.CoralMutedText.copy(alpha = 0.85f),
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
                            color = FocusPalette.Ink,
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
                                fontSize = 9.5.sp,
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
                                fontSize = 9.5.sp,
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
                                    fontSize = 9.sp,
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
                        // Mini violet 7-bar sparkline matching Focus Timer's Your Subject cards
                        Canvas(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(42.dp)
                        ) {
                            val barsCount = 7
                            val gap = 3.5.dp.toPx()
                            val bw = ((size.width - gap * (barsCount - 1)) / barsCount).coerceAtLeast(4.dp.toPx())
                            val cr = CornerRadius(4.dp.toPx(), 4.dp.toPx())
                            val padded = if (trendValues.isEmpty()) {
                                List(7) { 0L }
                            } else {
                                trendValues.takeLast(7).let { list ->
                                    if (list.size < 7) List(7 - list.size) { 0L } + list else list
                                }
                            }
                            val hasAny = padded.any { it > 0L }
                            val fallback = listOf(0.45f, 0.30f, 0.58f, 0.90f, 0.62f, 0.42f, 0.35f)
                            val peakIdx = if (hasAny) padded.indices.maxByOrNull { padded[it] } ?: 6 else 3
                            for (i in 0 until barsCount) {
                                val r = if (hasAny) {
                                    if (padded[i] > 0L) (padded[i].toFloat() / trendPeak.toFloat()).coerceIn(0.24f, 1f) else 0.18f
                                } else {
                                    fallback[i]
                                }
                                val bh = (size.height * r).coerceAtLeast(6.dp.toPx())
                                val left = i * (bw + gap)
                                val top = size.height - bh
                                if (i == peakIdx) {
                                    val rr = RoundRect(left, top, left + bw, size.height, cr)
                                    val cp = Path().apply { addRoundRect(rr) }
                                    drawRoundRect(
                                        color = FocusPalette.VioletLight.copy(alpha = 0.45f),
                                        topLeft = Offset(left, top),
                                        size = Size(bw, bh),
                                        cornerRadius = cr
                                    )
                                    clipPath(cp) {
                                        val step = 4.5.dp.toPx()
                                        var sx = left - bh
                                        while (sx < left + bw + bh) {
                                            drawLine(
                                                color = FocusPalette.Violet,
                                                start = Offset(sx, size.height),
                                                end = Offset(sx + bh * 0.85f, top),
                                                strokeWidth = 1.5.dp.toPx()
                                            )
                                            sx += step
                                        }
                                    }
                                } else {
                                    drawRoundRect(
                                        color = FocusPalette.Violet,
                                        topLeft = Offset(left, top),
                                        size = Size(bw, bh),
                                        cornerRadius = cr
                                    )
                                }
                            }
                        }
                    }
                }

                // Compact Top-3 Horizontal Editorial Pill Bars Card
                if (topThree.isNotEmpty() && totalMs > 0L) {
                    val pillColors = listOf(FocusPalette.Ink, FocusPalette.Coral, FocusPalette.Violet)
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
                            fontSize = 9.5.sp,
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
                    color = FocusPalette.Ink.copy(alpha = 0.16f),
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

            if (isToday) {
                val rect = RoundRect(left, topY, left + barW, size.height, radius)
                val clipP = Path().apply { addRoundRect(rect) }
                drawRoundRect(
                    color = FocusPalette.Card,
                    topLeft = Offset(left, topY),
                    size = Size(barW, barH),
                    cornerRadius = radius
                )
                clipPath(clipP) {
                    val step = 6.5.dp.toPx()
                    var sx = left - barH
                    while (sx < left + barW + barH) {
                        drawLine(
                            color = FocusPalette.Ink,
                            start = Offset(sx, size.height),
                            end = Offset(sx + barH * 0.9f, topY),
                            strokeWidth = 2.4.dp.toPx()
                        )
                        sx += step
                    }
                }
                drawRoundRect(
                    color = FocusPalette.TooltipBg,
                    topLeft = Offset(left, topY),
                    size = Size(barW, barH),
                    cornerRadius = radius,
                    style = Stroke(width = 1.6.dp.toPx())
                )
            } else {
                drawRoundRect(
                    color = if (stacked) FocusPalette.Ink else FocusPalette.Ink.copy(alpha = 0.78f),
                    topLeft = Offset(left, topY),
                    size = Size(barW, barH),
                    cornerRadius = radius
                )
                if (stacked && dayMs > 0L && topShare > 0.05f && count <= 10) {
                    val capH = (barH * topShare.coerceIn(0.15f, 0.55f)).coerceAtMost(barH)
                    drawRoundRect(
                        color = Color.White.copy(alpha = 0.09f),
                        topLeft = Offset(left, topY),
                        size = Size(barW, capH),
                        cornerRadius = radius
                    )
                }
                drawRoundRect(
                    color = Color.White.copy(alpha = 0.26f),
                    topLeft = Offset(left, topY),
                    size = Size(barW, barH),
                    cornerRadius = radius,
                    style = Stroke(width = 0.9.dp.toPx())
                )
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
                    color = FocusPalette.Ink,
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
                    fontSize = 8.sp
                )
            }
        }
    }
}
