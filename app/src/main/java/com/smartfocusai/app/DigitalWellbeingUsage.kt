package com.smartfocusai.app

import android.app.AppOpsManager
import android.app.usage.UsageStats
import android.app.usage.UsageStatsManager
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.drawable.Drawable
import android.os.Process
import android.provider.Settings
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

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

private val usageBarPalette = listOf(
    Color(0xFF38BDF8),
    Color(0xFF8B5CF6),
    Color(0xFF10B981),
    Color(0xFFF59E0B),
    Color(0xFFEC4899),
    Color(0xFF6366F1)
)

internal object DigitalWellbeingUsage {

    fun hasUsageAccess(context: Context): Boolean {
        return try {
            val appOps = context.getSystemService(
                Context.APP_OPS_SERVICE
            ) as AppOpsManager

            val mode = appOps.checkOpNoThrow(
                AppOpsManager.OPSTR_GET_USAGE_STATS,
                Process.myUid(),
                context.packageName
            )
            mode == AppOpsManager.MODE_ALLOWED
        } catch (_: Exception) {
            false
        }
    }

    fun openUsageAccessSettings(context: Context) {
        val intent = Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(intent)
    }

    fun getTotalForegroundTime(
        context: Context,
        rangeStart: Long,
        rangeEnd: Long
    ): Long {
        if (!hasUsageAccess(context)) return 0L

        val now = System.currentTimeMillis()
        val end = minOf(rangeEnd, now)
        if (end <= rangeStart) return 0L

        val manager = context.getSystemService(
            Context.USAGE_STATS_SERVICE
        ) as? UsageStatsManager ?: return 0L

        return try {
            val stats = manager.queryUsageStats(
                UsageStatsManager.INTERVAL_DAILY,
                rangeStart,
                end + 1L
            ) ?: emptyList()

            stats
                .asSequence()
                .filter { it.packageName != context.packageName }
                .sumOf { it.totalTimeInForeground.coerceAtLeast(0L) }
                .coerceAtLeast(0L)
        } catch (_: Exception) {
            0L
        }
    }

    fun queryAppUsageList(
        context: Context,
        rangeStart: Long,
        rangeEnd: Long
    ): List<AppUsageEntry> {
        if (!hasUsageAccess(context)) return emptyList()

        val now = System.currentTimeMillis()
        val end = minOf(rangeEnd, now)
        if (end <= rangeStart) return emptyList()

        val manager = context.getSystemService(
            Context.USAGE_STATS_SERVICE
        ) as? UsageStatsManager ?: return emptyList()

        val pm = context.packageManager
        val aggregated = LinkedHashMap<String, Long>()

        return try {
            val rawStats: List<UsageStats> = manager.queryUsageStats(
                UsageStatsManager.INTERVAL_DAILY,
                rangeStart,
                end + 1L
            ) ?: emptyList()

            for (stat in rawStats) {
                val pkg = stat.packageName ?: continue
                if (pkg == context.packageName) continue
                val timeMs = stat.totalTimeInForeground.coerceAtLeast(0L)
                if (timeMs <= 0L) continue
                if (pm.getLaunchIntentForPackage(pkg) == null) continue
                aggregated[pkg] = (aggregated[pkg] ?: 0L) + timeMs
            }

            aggregated.entries
                .sortedByDescending { it.value }
                .map { (pkg, ms) ->
                    val label = try {
                        val appInfo = pm.getApplicationInfo(pkg, 0)
                        pm.getApplicationLabel(appInfo).toString()
                    } catch (_: Exception) {
                        pkg
                    }
                    AppUsageEntry(
                        packageName = pkg,
                        appName = label,
                        foregroundTimeMs = ms
                    )
                }
        } catch (_: Exception) {
            emptyList()
        }
    }

    fun autoSaveAndPruneReport(context: Context, snapshot: UsageReportSnapshot) {
        val prefs = context.getSharedPreferences(USAGE_HISTORY_PREFS, Context.MODE_PRIVATE)
        val cutoff = System.currentTimeMillis() - MAX_RETENTION_MS

        val existingArray = try {
            JSONArray(prefs.getString(KEY_SAVED_REPORTS, "[]"))
        } catch (_: Exception) {
            JSONArray()
        }

        val pruned = JSONArray()
        for (i in 0 until existingArray.length()) {
            val item = existingArray.optJSONObject(i) ?: continue
            val ts = item.optLong("generatedAtMs", 0L)
            if (ts >= cutoff) {
                pruned.put(item)
            }
        }

        val currentObj = JSONObject().apply {
            put("period", snapshot.period.name)
            put("generatedAtMs", snapshot.generatedAtMs)
            put("totalForegroundMs", snapshot.totalForegroundMs)
            put("topApp", snapshot.apps.firstOrNull()?.appName ?: "")
        }
        pruned.put(currentObj)

        prefs.edit().putString(KEY_SAVED_REPORTS, pruned.toString()).apply()
    }

    fun getSavedHistoryCount90Days(context: Context): Int {
        val prefs = context.getSharedPreferences(USAGE_HISTORY_PREFS, Context.MODE_PRIVATE)
        val cutoff = System.currentTimeMillis() - MAX_RETENTION_MS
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
        val cal = Calendar.getInstance().apply {
            timeInMillis = now
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }

        val startOfToday = cal.timeInMillis
        val rangeStart = when (period) {
            UsagePeriod.DAILY -> startOfToday
            UsagePeriod.WEEKLY -> startOfToday - 6L * 24L * 60L * 60L * 1000L
            UsagePeriod.MONTHLY -> startOfToday - 29L * 24L * 60L * 60L * 1000L
        }

        val apps = queryAppUsageList(context, rangeStart, now)
        val totalMs = apps.sumOf { it.foregroundTimeMs }

        val windowSpan = (now - rangeStart).coerceAtLeast(60_000L)
        val prevStart = rangeStart - windowSpan
        val prevEnd = rangeStart
        val prevRaw = getTotalForegroundTime(context, prevStart, prevEnd)
        val previousPeriodMs = if (prevRaw > 0L) prevRaw else null

        val trendDaysCount = 7
        val dayFormatter = SimpleDateFormat("EEE", Locale.getDefault())
        val trendList = mutableListOf<Pair<String, Long>>()

        for (offset in (trendDaysCount - 1) downTo 0) {
            val dStart = startOfToday - offset * 24L * 60L * 60L * 1000L
            val dEnd = minOf(now, dStart + 24L * 60L * 60L * 1000L - 1L)
            val label = dayFormatter.format(Date(dStart))
            val ms = getTotalForegroundTime(context, dStart, dEnd)
            trendList.add(label to ms)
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
        val totalMinutes = (ms / 60_000L).coerceAtLeast(0L)
        val hours = totalMinutes / 60L
        val mins = totalMinutes % 60L
        return when {
            hours > 0L && mins > 0L -> "${hours}h ${mins}m"
            hours > 0L -> "${hours}h"
            else -> "${mins}m"
        }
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

    LaunchedEffect(selectedPeriod) {
        loading = true
        val granted = withContext(Dispatchers.IO) {
            DigitalWellbeingUsage.hasUsageAccess(context)
        }
        hasPermission = granted
        if (granted) {
            val built = withContext(Dispatchers.IO) {
                DigitalWellbeingUsage.buildSnapshot(context, selectedPeriod)
            }
            snapshot = built
        } else {
            snapshot = null
        }
        loading = false
    }

    val surface = Color(0xFF121726)
    val cardBg = Color(0xFF171E30)
    val borderCol = Color(0xFF25304A)
    val textCol = Color(0xFFF3F5F8)
    val mutedCol = Color(0xFF9AA5B8)

    if (!hasPermission) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(16.dp),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Surface(
                color = surface,
                shape = RoundedCornerShape(20.dp),
                border = BorderStroke(1.dp, borderCol),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(20.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Text(
                        text = "Usage Access Needed",
                        color = textCol,
                        fontSize = 19.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = "Allow Usage Access in Android Settings to view real daily, weekly, and monthly app screen time reports.",
                        color = mutedCol,
                        fontSize = 13.sp
                    )
                    Button(
                        onClick = { DigitalWellbeingUsage.openUsageAccessSettings(context) },
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(12.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = accent,
                            contentColor = Color.Black
                        )
                    ) {
                        Text("Open Usage Settings", fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
        return
    }

    val currentSnapshot = snapshot
    val appsList = currentSnapshot?.apps.orEmpty()
    val visibleApps = if (showAllApps) appsList else appsList.take(5)
    val topApp = appsList.firstOrNull()
    val totalMs = currentSnapshot?.totalForegroundMs ?: 0L
    val savedCount90d = remember(currentSnapshot?.generatedAtMs) {
        DigitalWellbeingUsage.getSavedHistoryCount90Days(context)
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 14.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        contentPadding = PaddingValues(top = 10.dp, bottom = 22.dp)
    ) {
        item {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(surface, RoundedCornerShape(14.dp))
                    .border(1.dp, borderCol, RoundedCornerShape(14.dp))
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
                            color = if (isSelected) accent else mutedCol,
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
                        .padding(vertical = 40.dp),
                    contentAlignment = Alignment.Center
                ) {
                    CircularProgressIndicator(color = accent)
                }
            }
        } else {
            item {
                Surface(
                    color = surface,
                    shape = RoundedCornerShape(20.dp),
                    border = BorderStroke(1.dp, borderCol),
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
                            accent = accent,
                            mutedColor = mutedCol,
                            textColor = textCol
                        )

                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Text(
                                text = "${selectedPeriod.label} Screen Time",
                                color = mutedCol,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                            Text(
                                text = DigitalWellbeingUsage.formatDurationShort(totalMs),
                                color = textCol,
                                fontSize = 24.sp,
                                fontWeight = FontWeight.Bold
                            )

                            if (topApp != null) {
                                Text(
                                    text = "Most used: ${topApp.appName} (${DigitalWellbeingUsage.formatDurationShort(topApp.foregroundTimeMs)})",
                                    color = accent,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Medium,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }

                            val prevMs = currentSnapshot?.previousPeriodMs
                            if (prevMs != null && prevMs > 0L) {
                                val deltaPercent = (((totalMs - prevMs).toDouble() / prevMs.toDouble()) * 100.0).toInt()
                                val sign = if (deltaPercent >= 0) "+" else ""
                                Text(
                                    text = "Previous period: $sign$deltaPercent% (${DigitalWellbeingUsage.formatDurationShort(prevMs)})",
                                    color = mutedCol,
                                    fontSize = 11.sp
                                )
                            }

                            Text(
                                text = "Saved reports (90d): $savedCount90d",
                                color = mutedCol,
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
                        color = surface,
                        shape = RoundedCornerShape(18.dp),
                        border = BorderStroke(1.dp, borderCol),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Text(
                                text = "Weekly Usage Trend",
                                color = textCol,
                                fontSize = 14.sp,
                                fontWeight = FontWeight.Bold
                            )

                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(86.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.Bottom
                            ) {
                                trend.forEach { (dayLabel, dayMs) ->
                                    val ratio = (dayMs.toFloat() / maxDayMs.toFloat()).coerceIn(0.06f, 1f)
                                    Column(
                                        modifier = Modifier.weight(1f),
                                        horizontalAlignment = Alignment.CenterHorizontally,
                                        verticalArrangement = Arrangement.spacedBy(4.dp)
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .width(14.dp)
                                                .height((56.dp * ratio))
                                                .clip(RoundedCornerShape(6.dp))
                                                .background(
                                                    if (dayMs > 0L) accent
                                                    else borderCol
                                                )
                                        )
                                        Text(
                                            text = dayLabel,
                                            color = mutedCol,
                                            fontSize = 10.sp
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
                        text = "App Usage (${appsList.size})",
                        color = textCol,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Bold
                    )

                    if (appsList.size > 5) {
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
                        color = surface,
                        shape = RoundedCornerShape(16.dp),
                        border = BorderStroke(1.dp, borderCol),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = "No usage recorded for this period yet.",
                            color = mutedCol,
                            fontSize = 13.sp,
                            modifier = Modifier.padding(16.dp)
                        )
                    }
                }
            } else {
                itemsIndexed(visibleApps, key = { _, item -> item.packageName }) { idx, entry ->
                    val barColor = usageBarPalette[idx % usageBarPalette.size]
                    val share = if (totalMs > 0L) {
                        (entry.foregroundTimeMs.toFloat() / totalMs.toFloat()).coerceIn(0.02f, 1f)
                    } else {
                        0f
                    }

                    Surface(
                        color = cardBg,
                        shape = RoundedCornerShape(16.dp),
                        border = BorderStroke(1.dp, borderCol),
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
                                LauncherAppIcon(
                                    packageName = entry.packageName,
                                    appName = entry.appName
                                )
                                Spacer(Modifier.width(10.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = entry.appName,
                                        color = textCol,
                                        fontSize = 14.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = "${(share * 100f).toInt()}% of total",
                                        color = mutedCol,
                                        fontSize = 11.sp
                                    )
                                }
                                Text(
                                    text = DigitalWellbeingUsage.formatDurationShort(entry.foregroundTimeMs),
                                    color = barColor,
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.Bold
                                )
                            }

                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(6.dp)
                                    .clip(RoundedCornerShape(99.dp))
                                    .background(Color(0xFF0E1320))
                            ) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth(share)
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
    accent: Color,
    mutedColor: Color,
    textColor: Color
) {
    val sweep = if (totalMs > 0L) {
        ((topAppMs.toFloat() / totalMs.toFloat()) * 360f).coerceIn(28f, 360f)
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
                color = mutedColor.copy(alpha = 0.2f),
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
                text = if (totalMs > 0L) "${((topAppMs.toFloat() / totalMs.toFloat()) * 100f).toInt()}%" else "0%",
                color = textColor,
                fontSize = 15.sp,
                fontWeight = FontWeight.Bold
            )
            Text(
                text = "Top App",
                color = mutedColor,
                fontSize = 9.sp
            )
        }
    }
}

@Composable
private fun LauncherAppIcon(packageName: String, appName: String) {
    val context = LocalContext.current
    val bitmap = remember(packageName) {
        try {
            val drawable: Drawable = context.packageManager.getApplicationIcon(packageName)
            val w = drawable.intrinsicWidth.coerceAtLeast(1)
            val h = drawable.intrinsicHeight.coerceAtLeast(1)
            val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(bmp)
            drawable.setBounds(0, 0, w, h)
            drawable.draw(canvas)
            bmp.asImageBitmap()
        } catch (_: Exception) {
            null
        }
    }

    if (bitmap != null) {
        Image(
            bitmap = bitmap,
            contentDescription = appName,
            modifier = Modifier
                .size(34.dp)
                .clip(RoundedCornerShape(9.dp))
        )
    } else {
        Box(
            modifier = Modifier
                .size(34.dp)
                .background(Color(0xFF242E42), CircleShape),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = appName.take(1).uppercase(Locale.getDefault()),
                color = Color.White,
                fontSize = 13.sp,
                fontWeight = FontWeight.Bold
            )
        }
    }
}
