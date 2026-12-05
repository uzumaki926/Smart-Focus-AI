package com.smartfocusai.app

import android.app.AppOpsManager
import android.app.usage.UsageEvents
import android.app.usage.UsageStats
import android.app.usage.UsageStatsManager
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.os.Build
import android.os.Process
import android.provider.Settings
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Analytics
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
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
    FocusPalette.Cyan,
    FocusPalette.Violet,
    FocusPalette.Emerald,
    FocusPalette.Amber,
    FocusPalette.Pink,
    FocusPalette.Indigo
)

internal object DigitalWellbeingUsage {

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

    private fun resolveLauncherPackages(context: Context): Set<String> {
        val pm = context.packageManager
        val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        return try {
            pm.queryIntentActivities(intent, 0)
                .mapNotNull { it.activityInfo?.packageName }
                .filter { it != context.packageName }
                .toSet()
        } catch (_: Exception) {
            emptySet()
        }
    }

    /**
     * Computes accurate foreground milliseconds per launcher app inside [rangeStart, rangeEnd]
     * using UsageEvents (avoiding UsageStatsManager overlapping daily buckets).
     */
    private fun queryForegroundByEvents(
        manager: UsageStatsManager,
        launcherPackages: Set<String>,
        rangeStart: Long,
        rangeEnd: Long
    ): Map<String, Long> {
        if (rangeEnd <= rangeStart) return emptyMap()
        val totals = LinkedHashMap<String, Long>()
        val activeSince = HashMap<String, Long>()

        val events = try {
            manager.queryEvents(rangeStart, rangeEnd)
        } catch (_: Exception) {
            return emptyMap()
        } ?: return emptyMap()

        val resumedType = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            UsageEvents.Event.ACTIVITY_RESUMED
        } else {
            @Suppress("DEPRECATION")
            UsageEvents.Event.MOVE_TO_FOREGROUND
        }
        val pausedType = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            UsageEvents.Event.ACTIVITY_PAUSED
        } else {
            @Suppress("DEPRECATION")
            UsageEvents.Event.MOVE_TO_BACKGROUND
        }
        val stoppedType = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            UsageEvents.Event.ACTIVITY_STOPPED
        } else {
            -1
        }
        val screenOffType = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            UsageEvents.Event.SCREEN_NON_INTERACTIVE
        } else {
            -1
        }

        val evt = UsageEvents.Event()
        while (events.hasNextEvent()) {
            events.getNextEvent(evt)
            val pkg = evt.packageName ?: continue
            val ts = evt.timeStamp.coerceIn(rangeStart, rangeEnd)

            when (evt.eventType) {
                resumedType -> {
                    if (pkg in launcherPackages) {
                        val key = "$pkg/${evt.className.orEmpty()}"
                        activeSince[key] = ts
                    }
                }
                pausedType, stoppedType -> {
                    val key = "$pkg/${evt.className.orEmpty()}"
                    val start = activeSince.remove(key)
                    if (start != null && ts > start && pkg in launcherPackages) {
                        totals[pkg] = (totals[pkg] ?: 0L) + (ts - start)
                    }
                }
                screenOffType -> {
                    // Close any open sessions when the screen turns off.
                    activeSince.entries.forEach { (key, start) ->
                        val p = key.substringBefore('/')
                        if (ts > start && p in launcherPackages) {
                            totals[p] = (totals[p] ?: 0L) + (ts - start)
                        }
                    }
                    activeSince.clear()
                }
            }
        }

        // Attribute still-open session up to rangeEnd (capped to avoid stale orphaned events).
        val maxOpenCarryMs = 4L * 60L * 60L * 1000L
        activeSince.entries.forEach { (key, start) ->
            val p = key.substringBefore('/')
            val delta = (rangeEnd - start).coerceIn(0L, maxOpenCarryMs)
            if (delta > 0L && p in launcherPackages) {
                totals[p] = (totals[p] ?: 0L) + delta
            }
        }

        return totals
    }

    /**
     * Fallback / long-range (30d) bucketed query using consistent launcher-package filtering.
     */
    private fun queryForegroundByBuckets(
        manager: UsageStatsManager,
        launcherPackages: Set<String>,
        intervalType: Int,
        rangeStart: Long,
        rangeEnd: Long
    ): Map<String, Long> {
        if (rangeEnd <= rangeStart) return emptyMap()
        val aggregated = LinkedHashMap<String, Long>()
        val rawStats: List<UsageStats> = try {
            manager.queryUsageStats(intervalType, rangeStart, rangeEnd) ?: emptyList()
        } catch (_: Exception) {
            emptyList()
        }

        for (stat in rawStats) {
            val pkg = stat.packageName ?: continue
            if (pkg !in launcherPackages) continue
            // Ignore buckets that ended strictly before our rangeStart.
            if (stat.lastTimeStamp > 0L && stat.lastTimeStamp < rangeStart) continue
            val timeMs = stat.totalTimeInForeground.coerceAtLeast(0L)
            if (timeMs <= 0L) continue
            aggregated[pkg] = (aggregated[pkg] ?: 0L) + timeMs
        }
        return aggregated
    }

    private fun queryRangeUsageMap(
        manager: UsageStatsManager,
        launcherPackages: Set<String>,
        rangeStart: Long,
        rangeEnd: Long,
        preferEvents: Boolean
    ): Map<String, Long> {
        if (preferEvents) {
            val byEvents = queryForegroundByEvents(manager, launcherPackages, rangeStart, rangeEnd)
            if (byEvents.isNotEmpty()) return byEvents
        }
        val spanDays = ((rangeEnd - rangeStart) / (24L * 60L * 60L * 1000L)).coerceAtLeast(1L)
        val interval = when {
            spanDays >= 21L -> UsageStatsManager.INTERVAL_WEEKLY
            else -> UsageStatsManager.INTERVAL_DAILY
        }
        return queryForegroundByBuckets(manager, launcherPackages, interval, rangeStart, rangeEnd)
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
        val launcherPackages = resolveLauncherPackages(context)

        val rangeStart = when (period) {
            UsagePeriod.DAILY -> startOfDayMs(now, 0)
            UsagePeriod.WEEKLY -> startOfDayMs(now, -6)
            UsagePeriod.MONTHLY -> startOfDayMs(now, -29)
        }

        val preferEvents = period != UsagePeriod.MONTHLY
        val currentMap = queryRangeUsageMap(manager, launcherPackages, rangeStart, now, preferEvents)

        val apps = currentMap.entries
            .filter { it.value > 0L }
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

        val totalMs = apps.sumOf { it.foregroundTimeMs }

        // Apples-to-apples previous period query using the exact same launcher filter & method.
        val prevStart = when (period) {
            UsagePeriod.DAILY -> startOfDayMs(now, -1)
            UsagePeriod.WEEKLY -> startOfDayMs(now, -13)
            UsagePeriod.MONTHLY -> startOfDayMs(now, -59)
        }
        val prevElapsedInWindow = (now - rangeStart).coerceAtLeast(60_000L)
        val prevEnd = minOf(rangeStart, prevStart + prevElapsedInWindow)
        val prevMap = queryRangeUsageMap(
            manager = manager,
            launcherPackages = launcherPackages,
            rangeStart = prevStart,
            rangeEnd = prevEnd,
            preferEvents = period == UsagePeriod.DAILY
        )
        val prevTotal = prevMap.values.sum()
        val previousPeriodMs = if (prevTotal > 0L) prevTotal else null

        // DST-safe 7-day trend using the same launcher-package filter.
        val dayFormatter = SimpleDateFormat("EEE", Locale.getDefault())
        val trendList = mutableListOf<Pair<String, Long>>()
        for (offset in 6 downTo 0) {
            val dStart = startOfDayMs(now, -offset)
            val dEnd = if (offset == 0) now else startOfDayMs(now, -(offset - 1)) - 1L
            val label = dayFormatter.format(Date(dStart))
            val dayMs = queryRangeUsageMap(manager, launcherPackages, dStart, dEnd, preferEvents = true)
                .values.sum()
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
        val totalMinutes = safeMs / 60_000L
        val hours = totalMinutes / 60L
        val mins = totalMinutes % 60L
        return when {
            hours > 0L && mins > 0L -> "${hours}h ${mins}m"
            hours > 0L -> "${hours}h"
            totalMinutes == 0L && safeMs >= 1000L -> "<1m"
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
                .padding(8.dp),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Surface(
                color = FocusPalette.Surface,
                shape = RoundedCornerShape(22.dp),
                border = BorderStroke(1.dp, FocusPalette.Border),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(22.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(56.dp)
                            .background(accent.copy(alpha = 0.14f), RoundedCornerShape(16.dp))
                            .border(1.dp, accent.copy(alpha = 0.4f), RoundedCornerShape(16.dp)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Default.Analytics,
                            contentDescription = null,
                            tint = accent,
                            modifier = Modifier.size(28.dp)
                        )
                    }
                    Text(
                        text = "Usage Access Needed",
                        color = FocusPalette.TextPrimary,
                        fontSize = 19.sp,
                        fontWeight = FontWeight.ExtraBold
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
                            .height(48.dp),
                        shape = RoundedCornerShape(14.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = accent,
                            contentColor = FocusPalette.OnAccent
                        )
                    ) {
                        Text("Open Usage Access Settings", fontWeight = FontWeight.Bold)
                    }
                    TextButton(onClick = { refreshTick++ }) {
                        Text("I've Enabled It — Refresh", color = accent, fontSize = 12.sp)
                    }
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
    val savedCount90d = remember(currentSnapshot?.generatedAtMs) {
        DigitalWellbeingUsage.getSavedHistoryCount90Days(context)
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        contentPadding = PaddingValues(top = 2.dp, bottom = 20.dp)
    ) {
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Screen Time",
                    color = FocusPalette.TextPrimary,
                    fontSize = 19.sp,
                    fontWeight = FontWeight.ExtraBold
                )
                IconButton(
                    onClick = { refreshTick++ },
                    enabled = !loading,
                    modifier = Modifier.size(34.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.Refresh,
                        contentDescription = "Refresh usage",
                        tint = if (loading) FocusPalette.TextMuted else accent,
                        modifier = Modifier.size(19.dp)
                    )
                }
            }
        }

        item {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(FocusPalette.Surface, RoundedCornerShape(14.dp))
                    .border(1.dp, FocusPalette.Border, RoundedCornerShape(14.dp))
                    .padding(4.dp),
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                UsagePeriod.entries.forEach { period ->
                    val isSelected = selectedPeriod == period
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(10.dp))
                            .background(
                                if (isSelected) accent.copy(alpha = 0.22f)
                                else Color.Transparent
                            )
                            .clickable {
                                selectedPeriod = period
                                showAllApps = false
                            }
                            .padding(vertical = 8.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = period.label,
                            color = if (isSelected) accent else FocusPalette.TextMuted,
                            fontSize = 12.sp,
                            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium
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
                    CircularProgressIndicator(color = accent)
                }
            }
        } else {
            item {
                Surface(
                    color = FocusPalette.Surface,
                    shape = RoundedCornerShape(22.dp),
                    border = BorderStroke(1.dp, FocusPalette.Border),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(16.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(16.dp)
                    ) {
                        CircularUsageRing(
                            totalMs = totalMs,
                            topAppMs = topApp?.foregroundTimeMs ?: 0L,
                            accent = accent
                        )

                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(5.dp)
                        ) {
                            Text(
                                text = "${selectedPeriod.label.uppercase()} SCREEN TIME",
                                color = FocusPalette.TextMuted,
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold,
                                letterSpacing = 0.7.sp
                            )
                            Text(
                                text = DigitalWellbeingUsage.formatDurationShort(totalMs),
                                color = FocusPalette.TextPrimary,
                                fontSize = 26.sp,
                                fontWeight = FontWeight.ExtraBold,
                                style = TextStyle(fontFeatureSettings = "tnum")
                            )

                            if (topApp != null) {
                                Text(
                                    text = "Top: ${topApp.appName} (${DigitalWellbeingUsage.formatDurationShort(topApp.foregroundTimeMs)})",
                                    color = accent,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }

                            val prevMs = currentSnapshot?.previousPeriodMs
                            if (prevMs != null && prevMs > 0L) {
                                val deltaPercent = (((totalMs - prevMs).toDouble() / prevMs.toDouble()) * 100.0).roundToInt()
                                val sign = if (deltaPercent > 0) "+" else ""
                                val deltaColor = if (deltaPercent <= 0) FocusPalette.Emerald else FocusPalette.Amber
                                Text(
                                    text = "vs prev period: $sign$deltaPercent% (${DigitalWellbeingUsage.formatDurationShort(prevMs)})",
                                    color = deltaColor,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Medium
                                )
                            }

                            Text(
                                text = "Local snapshots (90d): $savedCount90d",
                                color = FocusPalette.TextMuted,
                                fontSize = 10.sp
                            )
                        }
                    }
                }
            }

            if (currentSnapshot != null && currentSnapshot.dailyTrendMs.isNotEmpty()) {
                item {
                    val trend = currentSnapshot.dailyTrendMs
                    val maxDayMs = trend.maxOf { it.second }.coerceAtLeast(1L)

                    Surface(
                        color = FocusPalette.Surface,
                        shape = RoundedCornerShape(18.dp),
                        border = BorderStroke(1.dp, FocusPalette.Border),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "7-Day App Usage Trend",
                                    color = FocusPalette.TextPrimary,
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.Bold
                                )
                                Text(
                                    text = "Peak ${DigitalWellbeingUsage.formatDurationShort(maxDayMs)}",
                                    color = FocusPalette.TextMuted,
                                    fontSize = 11.sp
                                )
                            }

                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(104.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.Bottom
                            ) {
                                trend.forEachIndexed { idx, (dayLabel, dayMs) ->
                                    val isToday = idx == trend.lastIndex
                                    val ratio = if (dayMs > 0L) {
                                        (dayMs.toFloat() / maxDayMs.toFloat()).coerceIn(0.08f, 1f)
                                    } else {
                                        0.06f
                                    }
                                    Column(
                                        modifier = Modifier.weight(1f),
                                        horizontalAlignment = Alignment.CenterHorizontally,
                                        verticalArrangement = Arrangement.spacedBy(4.dp)
                                    ) {
                                        if (dayMs > 0L) {
                                            Text(
                                                text = DigitalWellbeingUsage.formatDurationShort(dayMs),
                                                color = if (isToday) accent else FocusPalette.TextMuted,
                                                fontSize = 8.sp,
                                                maxLines = 1
                                            )
                                        }
                                        Box(
                                            modifier = Modifier
                                                .width(16.dp)
                                                .height(60.dp * ratio)
                                                .clip(RoundedCornerShape(6.dp))
                                                .background(
                                                    when {
                                                        dayMs <= 0L -> FocusPalette.Border
                                                        isToday -> accent
                                                        else -> accent.copy(alpha = 0.55f)
                                                    }
                                                )
                                        )
                                        Text(
                                            text = if (isToday) "Today" else dayLabel,
                                            color = if (isToday) accent else FocusPalette.TextMuted,
                                            fontSize = 9.sp,
                                            fontWeight = if (isToday) FontWeight.Bold else FontWeight.Normal
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "App Breakdown (${appsList.size})",
                        color = FocusPalette.TextPrimary,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Bold
                    )

                    if (appsList.size > 6) {
                        TextButton(
                            onClick = { showAllApps = !showAllApps },
                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp)
                        ) {
                            Text(
                                text = if (showAllApps) "Show Less" else "View All (${appsList.size})",
                                color = accent,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }
                }
            }

            if (visibleApps.isEmpty()) {
                item {
                    Surface(
                        color = FocusPalette.Surface,
                        shape = RoundedCornerShape(16.dp),
                        border = BorderStroke(1.dp, FocusPalette.Border),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = "No launcher app usage recorded for this period yet.",
                            color = FocusPalette.TextMuted,
                            fontSize = 13.sp,
                            modifier = Modifier.padding(16.dp)
                        )
                    }
                }
            } else {
                itemsIndexed(visibleApps, key = { _, item -> item.packageName }) { idx, entry ->
                    val barColor = usageBarPalette[idx % usageBarPalette.size]
                    val visualShare = if (totalMs > 0L) {
                        (entry.foregroundTimeMs.toFloat() / totalMs.toFloat()).coerceIn(0.02f, 1f)
                    } else {
                        0f
                    }
                    val shareLabel = DigitalWellbeingUsage.formatSharePercent(entry.foregroundTimeMs, totalMs)

                    Surface(
                        color = FocusPalette.Card,
                        shape = RoundedCornerShape(16.dp),
                        border = BorderStroke(1.dp, FocusPalette.Border),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                AppIconBadge(
                                    packageName = entry.packageName,
                                    appName = entry.appName,
                                    size = 34.dp,
                                    cornerRadius = 9.dp
                                )
                                Spacer(Modifier.width(10.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = entry.appName,
                                        color = FocusPalette.TextPrimary,
                                        fontSize = 14.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = "$shareLabel of total",
                                        color = FocusPalette.TextMuted,
                                        fontSize = 11.sp
                                    )
                                }
                                Text(
                                    text = DigitalWellbeingUsage.formatDurationShort(entry.foregroundTimeMs),
                                    color = barColor,
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.Bold,
                                    style = TextStyle(fontFeatureSettings = "tnum")
                                )
                            }

                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(6.dp)
                                    .clip(RoundedCornerShape(99.dp))
                                    .background(FocusPalette.Bg)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth(visualShare)
                                        .fillMaxHeight()
                                        .clip(RoundedCornerShape(99.dp))
                                        .background(barColor)
                                )
                            }
                        }
                    }
                }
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
        ((topAppMs.toFloat() / totalMs.toFloat()) * 360f).coerceIn(10f, 360f)
    } else {
        0f
    }

    Box(
        modifier = Modifier.size(96.dp),
        contentAlignment = Alignment.Center
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val strokePx = 9.dp.toPx()
            val inset = strokePx / 2f
            val arcSize = Size(size.width - strokePx, size.height - strokePx)

            drawArc(
                color = FocusPalette.TextMuted.copy(alpha = 0.18f),
                startAngle = 0f,
                sweepAngle = 360f,
                useCenter = false,
                topLeft = Offset(inset, inset),
                size = arcSize,
                style = Stroke(width = strokePx, cap = StrokeCap.Round)
            )

            if (sweep > 0f) {
                drawArc(
                    color = accent,
                    startAngle = -90f,
                    sweepAngle = sweep,
                    useCenter = false,
                    topLeft = Offset(inset, inset),
                    size = arcSize,
                    style = Stroke(width = strokePx, cap = StrokeCap.Round)
                )
            }
        }

        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                text = DigitalWellbeingUsage.formatSharePercent(topAppMs, totalMs),
                color = FocusPalette.TextPrimary,
                fontSize = 15.sp,
                fontWeight = FontWeight.Bold
            )
            Text(
                text = "Top App",
                color = FocusPalette.TextMuted,
                fontSize = 9.sp
            )
        }
    }
}
