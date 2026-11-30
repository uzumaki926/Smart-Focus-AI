package com.smartfocusai.app

import android.app.DatePickerDialog
import android.app.usage.UsageEvents
import android.app.usage.UsageStatsManager
import android.content.Context
import android.content.Intent
import android.graphics.drawable.Drawable
import android.os.Build
import android.provider.Settings
import android.widget.ImageView
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

private enum class UsagePeriod {
    DAILY, WEEKLY, MONTHLY
}

private enum class UsageGroup {
    MOST_USED, LESS_USED
}

private data class UsageAppItem(
    val packageName: String,
    val appName: String,
    val icon: Drawable,
    val totalDuration: Long,
    val openCount: Int,
    val sessions: List<UsageSession>
)

private fun usageDayStart(time: Long): Long {
    return Calendar.getInstance().apply {
        timeInMillis = time
        set(Calendar.HOUR_OF_DAY, 0)
        set(Calendar.MINUTE, 0)
        set(Calendar.SECOND, 0)
        set(Calendar.MILLISECOND, 0)
    }.timeInMillis
}

private fun usageRange(
    selectedDate: Long,
    period: UsagePeriod
): Pair<Long, Long> {
    val calendar = Calendar.getInstance().apply {
        timeInMillis = usageDayStart(selectedDate)
    }

    when (period) {
        UsagePeriod.DAILY -> Unit
        UsagePeriod.WEEKLY ->
            calendar.set(Calendar.DAY_OF_WEEK, calendar.firstDayOfWeek)
        UsagePeriod.MONTHLY ->
            calendar.set(Calendar.DAY_OF_MONTH, 1)
    }

    val start = calendar.timeInMillis

    when (period) {
        UsagePeriod.DAILY -> calendar.add(Calendar.DAY_OF_YEAR, 1)
        UsagePeriod.WEEKLY -> calendar.add(Calendar.DAY_OF_YEAR, 7)
        UsagePeriod.MONTHLY -> calendar.add(Calendar.MONTH, 1)
    }

    return start to (calendar.timeInMillis - 1L)
}

private fun usageReportTitle(
    selectedDate: Long,
    period: UsagePeriod
): String {
    val date = Date(selectedDate)

    return when (period) {
        UsagePeriod.DAILY ->
            SimpleDateFormat("dd MMM yyyy", Locale.getDefault()).format(date)

        UsagePeriod.WEEKLY -> {
            val range = usageRange(selectedDate, period)
            val formatter = SimpleDateFormat("dd MMM", Locale.getDefault())
            "Week ${formatter.format(Date(range.first))} - ${formatter.format(Date(range.second))}"
        }

        UsagePeriod.MONTHLY ->
            SimpleDateFormat("MMMM yyyy", Locale.getDefault()).format(date)
    }
}

private fun usageDuration(milliseconds: Long): String {
    val totalMinutes = milliseconds.coerceAtLeast(0L) / 60000L
    val hours = totalMinutes / 60L
    val minutes = totalMinutes % 60L

    return if (hours > 0L) {
        "${hours}h ${minutes}m"
    } else {
        "${minutes}m"
    }
}

private fun usageTime(time: Long): String {
    return SimpleDateFormat(
        "dd MMM, hh:mm a",
        Locale.getDefault()
    ).format(Date(time))
}

/*
 * App-wise foreground sessions.
 */
private fun loadUsageSessions(
    context: Context,
    rangeStart: Long,
    rangeEnd: Long
): List<UsageSession> {
    if (!hasUsageAccess(context)) return emptyList()

    val now = System.currentTimeMillis()
    val end = minOf(rangeEnd, now)

    if (end <= rangeStart) return emptyList()

    val queryStart = (rangeStart - 24L * 60L * 60L * 1000L)
        .coerceAtLeast(0L)

    val manager = context.getSystemService(
        Context.USAGE_STATS_SERVICE
    ) as UsageStatsManager

    val events = try {
        manager.queryEvents(queryStart, end)
    } catch (_: Exception) {
        return emptyList()
    }

    val sessions = mutableListOf<UsageSession>()
    val activeCounts = mutableMapOf<String, Int>()
    val activeStarts = mutableMapOf<String, Long>()

    fun addSession(
        packageName: String,
        start: Long,
        finish: Long,
        ongoing: Boolean
    ) {
        if (packageName == context.packageName) return

        val clippedStart = maxOf(start, rangeStart)
        val clippedEnd = minOf(finish, end)

        if (clippedEnd <= clippedStart) return

        val appName = try {
            context.packageManager.getApplicationLabel(
                context.packageManager.getApplicationInfo(packageName, 0)
            ).toString()
        } catch (_: Exception) {
            packageName
        }

        sessions.add(
            UsageSession(
                appName = appName,
                packageName = packageName,
                startTime = clippedStart,
                endTime = clippedEnd,
                ongoing = ongoing
            )
        )
    }

    val event = UsageEvents.Event()

    while (events.hasNextEvent()) {
        events.getNextEvent(event)

        val packageName = event.packageName ?: continue
        if (packageName == context.packageName) continue

        val timestamp = event.timeStamp
        if (timestamp > end) continue

        val foreground: Boolean
        val background: Boolean

        if (Build.VERSION.SDK_INT >= 29) {
            foreground =
                event.eventType == UsageEvents.Event.ACTIVITY_RESUMED

            background =
                event.eventType == UsageEvents.Event.ACTIVITY_PAUSED
        } else {
            foreground =
                event.eventType == UsageEvents.Event.MOVE_TO_FOREGROUND

            background =
                event.eventType == UsageEvents.Event.MOVE_TO_BACKGROUND
        }

        if (foreground) {
            val oldCount = activeCounts[packageName] ?: 0

            if (oldCount == 0) {
                activeStarts[packageName] = timestamp
            }

            activeCounts[packageName] = oldCount + 1
        }

        if (background) {
            val oldCount = activeCounts[packageName] ?: 0

            if (oldCount <= 1) {
                val start = activeStarts.remove(packageName)

                if (start != null) {
                    addSession(packageName, start, timestamp, false)
                }

                activeCounts.remove(packageName)
            } else {
                activeCounts[packageName] = oldCount - 1
            }
        }
    }

    activeStarts.forEach { (packageName, start) ->
        addSession(packageName, start, end, end >= now)
    }

    return sessions
        .distinctBy {
            "${it.packageName}_${it.startTime}_${it.endTime}"
        }
        .sortedByDescending { it.startTime }
}

/*
 * Fallback calculation for Android versions where screen interactive
 * events are unavailable.
 */
private fun calculateCombinedUsage(
    sessions: List<UsageSession>
): Long {
    if (sessions.isEmpty()) return 0L

    val intervals = sessions
        .mapNotNull {
            val start = it.startTime
            val end = it.endTime
            if (end > start) start to end else null
        }
        .sortedBy { it.first }

    if (intervals.isEmpty()) return 0L

    var mergedStart = intervals.first().first
    var mergedEnd = intervals.first().second
    var total = 0L

    for (index in 1 until intervals.size) {
        val current = intervals[index]

        if (current.first <= mergedEnd) {
            mergedEnd = maxOf(mergedEnd, current.second)
        } else {
            total += mergedEnd - mergedStart
            mergedStart = current.first
            mergedEnd = current.second
        }
    }

    total += mergedEnd - mergedStart
    return total.coerceAtLeast(0L)
}

/*
 * Device screen-on / interactive duration.
 *
 * Android 9+ provides SCREEN_INTERACTIVE and SCREEN_NON_INTERACTIVE.
 * These events are used instead of adding individual app sessions.
 */
private fun loadDeviceScreenTime(
    context: Context,
    rangeStart: Long,
    rangeEnd: Long,
    fallbackSessions: List<UsageSession>
): Long {
    if (!hasUsageAccess(context)) return 0L

    // Screen interactive events are available from Android 9.
    if (Build.VERSION.SDK_INT < 28) {
        return calculateCombinedUsage(fallbackSessions)
    }

    val now = System.currentTimeMillis()
    val end = minOf(rangeEnd, now)

    if (end <= rangeStart) return 0L

    // Read earlier events to determine whether the screen was already on
    // when the selected reporting period began.
    val queryStart = (rangeStart - 24L * 60L * 60L * 1000L)
        .coerceAtLeast(0L)

    val manager = context.getSystemService(
        Context.USAGE_STATS_SERVICE
    ) as UsageStatsManager

    val events = try {
        manager.queryEvents(queryStart, end)
    } catch (_: Exception) {
        return calculateCombinedUsage(fallbackSessions)
    }

    var screenInteractive = false
    var interactiveStart = 0L
    var total = 0L

    val event = UsageEvents.Event()

    while (events.hasNextEvent()) {
        events.getNextEvent(event)

        val timestamp = event.timeStamp

        if (event.eventType == UsageEvents.Event.SCREEN_INTERACTIVE) {
            if (!screenInteractive) {
                screenInteractive = true
                interactiveStart = timestamp
            }
        } else if (
            event.eventType == UsageEvents.Event.SCREEN_NON_INTERACTIVE
        ) {
            if (screenInteractive) {
                val clippedStart = maxOf(interactiveStart, rangeStart)
                val clippedEnd = minOf(timestamp, end)

                if (clippedEnd > clippedStart) {
                    total += clippedEnd - clippedStart
                }

                screenInteractive = false
                interactiveStart = 0L
            }
        }
    }

    // If the screen is still interactive, count until the report end.
    if (screenInteractive) {
        val clippedStart = maxOf(interactiveStart, rangeStart)

        if (end > clippedStart) {
            total += end - clippedStart
        }
    }

    return total.coerceAtLeast(0L)
}

// Per-app foreground totals from Android UsageStats.
private fun loadUsageTotals(
    context: Context,
    rangeStart: Long,
    rangeEnd: Long
): Map<String, Long> {
    if (!hasUsageAccess(context)) return emptyMap()

    val now = System.currentTimeMillis()
    val end = minOf(rangeEnd, now)

    if (end <= rangeStart) return emptyMap()

    val manager = context.getSystemService(
        Context.USAGE_STATS_SERVICE
    ) as UsageStatsManager

    val stats = try {
        manager.queryUsageStats(
            UsageStatsManager.INTERVAL_DAILY,
            rangeStart,
            end + 1L
        )
    } catch (_: Exception) {
        return emptyMap()
    }

    val result = mutableMapOf<String, Long>()

    stats.forEach { stat ->
        val packageName = stat.packageName ?: return@forEach
        if (packageName == context.packageName) return@forEach

        val old = result[packageName] ?: 0L

        result[packageName] =
            old + stat.totalTimeInForeground.coerceAtLeast(0L)
    }

    return result
}

private fun getInstalledLauncherApps(
    context: Context,
    sessions: List<UsageSession>,
    usageTotals: Map<String, Long>
): List<UsageAppItem> {
    val packageManager = context.packageManager
    val sessionsByPackage = sessions.groupBy { it.packageName }

    val launcherIntent = Intent(Intent.ACTION_MAIN).apply {
        addCategory(Intent.CATEGORY_LAUNCHER)
    }

    val installedApps = try {
        packageManager.queryIntentActivities(launcherIntent, 0)
    } catch (_: Exception) {
        emptyList()
    }

    return installedApps
        .distinctBy { it.activityInfo.packageName }
        .filter { it.activityInfo.packageName != context.packageName }
        .mapNotNull { resolveInfo ->
            try {
                val packageName = resolveInfo.activityInfo.packageName
                val appName = resolveInfo.loadLabel(packageManager).toString()
                val icon = resolveInfo.loadIcon(packageManager)

                val appSessions = sessionsByPackage[packageName]
                    .orEmpty()
                    .sortedByDescending { it.startTime }

                val total = usageTotals[packageName] ?: 0L

                UsageAppItem(
                    packageName = packageName,
                    appName = appName,
                    icon = icon,
                    totalDuration = total,
                    openCount = appSessions.size,
                    sessions = appSessions
                )
            } catch (_: Exception) {
                null
            }
        }
        .sortedWith(
            compareByDescending<UsageAppItem> { it.totalDuration }
                .thenBy { it.appName.lowercase(Locale.getDefault()) }
        )
}

private fun autoSaveUsageReport(
    context: Context,
    title: String,
    sessions: List<UsageSession>
) {
    val prefs = context.getSharedPreferences(
        "smart_focus_saved_usage_reports",
        Context.MODE_PRIVATE
    )

    val oldReports = try {
        JSONArray(prefs.getString("reports", "[]"))
    } catch (_: Exception) {
        JSONArray()
    }

    val now = System.currentTimeMillis()
    val ninetyDays = 90L * 24L * 60L * 60L * 1000L
    val updated = JSONArray()

    for (i in 0 until oldReports.length()) {
        val old = oldReports.optJSONObject(i) ?: continue
        val savedAt = old.optLong("savedAt")

        if (now - savedAt > ninetyDays) continue
        if (old.optString("title") == title) continue

        updated.put(old)
    }

    val report = JSONObject()
    report.put("id", now.toString())
    report.put("title", title)
    report.put("savedAt", now)

    val sessionArray = JSONArray()

    sessions.forEach { session ->
        val item = JSONObject()
        item.put("appName", session.appName)
        item.put("packageName", session.packageName)
        item.put("startTime", session.startTime)
        item.put("endTime", session.endTime)
        item.put("ongoing", session.ongoing)
        sessionArray.put(item)
    }

    report.put("sessions", sessionArray)
    updated.put(report)

    prefs.edit()
        .putString("reports", updated.toString())
        .apply()
}

private val usageAppColors = listOf(
    Color(0xFFFF303A),
    Color(0xFFB000FF),
    Color(0xFF20E85A),
    Color(0xFF00D6D6),
    Color(0xFFFFB323),
    Color(0xFF00B7FF),
    Color(0xFF7C4DFF),
    Color(0xFF00E676)
)

@Composable
private fun UsageAppIcon(
    icon: Drawable,
    modifier: Modifier = Modifier
) {
    AndroidView(
        factory = { context ->
            ImageView(context).apply {
                scaleType = ImageView.ScaleType.FIT_CENTER
                setImageDrawable(icon)
            }
        },
        update = { it.setImageDrawable(icon) },
        modifier = modifier
    )
}

@Composable
private fun UsageAppCard(
    app: UsageAppItem,
    totalDuration: Long,
    index: Int,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val barColor = usageAppColors[index % usageAppColors.size]

    val percentage = if (totalDuration > 0L) {
        (app.totalDuration.toFloat() / totalDuration.toFloat())
            .coerceIn(0f, 1f)
    } else {
        0f
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .height(105.dp)
            .clip(RoundedCornerShape(18.dp))
            .background(Color(0xFF101A32))
            .border(
                1.dp,
                barColor,
                RoundedCornerShape(18.dp)
            )
            .clickable { onClick() }
            .padding(horizontal = 9.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.SpaceBetween
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(49.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(Color(0xFF202C48)),
                contentAlignment = Alignment.Center
            ) {
                UsageAppIcon(
                    icon = app.icon,
                    modifier = Modifier.size(39.dp)
                )
            }

            Spacer(Modifier.width(8.dp))

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    app.appName,
                    color = Color.White,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )

                Text(
                    usageDuration(app.totalDuration),
                    color = Color.White,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1
                )

                Text(
                    "Opened: ${app.openCount} times",
                    color = Color.LightGray,
                    fontSize = 10.sp,
                    maxLines = 1
                )
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .weight(1f)
                    .height(8.dp)
                    .clip(RoundedCornerShape(20.dp))
                    .background(Color(0xFF1B2D54))
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth(percentage)
                        .fillMaxHeight()
                        .clip(RoundedCornerShape(20.dp))
                        .background(barColor)
                )
            }

            Spacer(Modifier.width(7.dp))

            Text(
                String.format(
                    Locale.getDefault(),
                    "%.1f%%",
                    percentage * 100f
                ),
                color = Color.White,
                fontSize = 10.sp,
                fontWeight = FontWeight.Bold
            )
        }
    }
}

@Composable
private fun UsagePeriodSelector(
    period: UsagePeriod,
    onPeriodChange: (UsagePeriod) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(52.dp)
            .clip(RoundedCornerShape(17.dp))
            .background(Color(0xFF101A32))
            .border(
                1.dp,
                Color(0xFF167BEB),
                RoundedCornerShape(17.dp)
            )
            .padding(4.dp),
        horizontalArrangement = Arrangement.spacedBy(3.dp)
    ) {
        UsagePeriod.values().forEach { item ->
            val label = when (item) {
                UsagePeriod.DAILY -> "Daily"
                UsagePeriod.WEEKLY -> "Weekly"
                UsagePeriod.MONTHLY -> "Monthly"
            }

            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .clip(RoundedCornerShape(12.dp))
                    .background(
                        if (period == item) Color(0xFF00BDEB)
                        else Color.Transparent
                    )
                    .clickable { onPeriodChange(item) },
                contentAlignment = Alignment.Center
            ) {
                Text(
                    label,
                    color = if (period == item) Color.Black else Color.White,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold
                )
            }
        }
    }
}

@Composable
private fun UsageDateSelector(
    context: Context,
    selectedDate: Long,
    onDateChange: (Long) -> Unit
) {
    val calendar = Calendar.getInstance().apply {
        timeInMillis = selectedDate
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(52.dp)
            .clip(RoundedCornerShape(17.dp))
            .background(Color(0xFF101A32))
            .border(
                1.dp,
                Color(0xFF167BEB),
                RoundedCornerShape(17.dp)
            )
            .clickable {
                DatePickerDialog(
                    context,
                    { _, year, month, day ->
                        val chosen = Calendar.getInstance().apply {
                            set(Calendar.YEAR, year)
                            set(Calendar.MONTH, month)
                            set(Calendar.DAY_OF_MONTH, day)
                            set(Calendar.HOUR_OF_DAY, 12)
                            set(Calendar.MINUTE, 0)
                            set(Calendar.SECOND, 0)
                            set(Calendar.MILLISECOND, 0)
                        }
                        onDateChange(chosen.timeInMillis)
                    },
                    calendar.get(Calendar.YEAR),
                    calendar.get(Calendar.MONTH),
                    calendar.get(Calendar.DAY_OF_MONTH)
                ).apply {
                    datePicker.maxDate = System.currentTimeMillis()
                }.show()
            }
            .padding(horizontal = 11.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            "▦",
            color = Color(0xFF00BFFF),
            fontSize = 25.sp
        )

        Spacer(Modifier.width(9.dp))

        Column(modifier = Modifier.weight(1f)) {
            Text(
                "Select Date",
                color = Color.White,
                fontSize = 10.sp
            )
            Text(
                SimpleDateFormat(
                    "dd MMM yyyy",
                    Locale.getDefault()
                ).format(Date(selectedDate)),
                color = Color.White,
                fontSize = 13.sp,
                fontWeight = FontWeight.Bold
            )
        }

        Text(
            "⌄",
            color = Color(0xFF00BFFF),
            fontSize = 22.sp
        )
    }
}

@Composable
private fun UsageSummaryCard(
    totalDuration: Long,
    mostUsedCount: Int,
    lessUsedCount: Int,
    selectedGroup: UsageGroup,
    accent: Color,
    onGroupChange: (UsageGroup) -> Unit
) {
    val lessColor = Color(0xFFFFB323)

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(17.dp))
            .background(Color(0xFF0D1930))
            .border(
                1.dp,
                Color(0xFF00AFFF),
                RoundedCornerShape(17.dp)
            )
            .padding(horizontal = 10.dp, vertical = 9.dp)
    ) {
        Text(
            "TOTAL USAGE",
            color = Color.LightGray,
            fontSize = 10.sp
        )

        Text(
            usageDuration(totalDuration),
            color = Color.White,
            fontSize = 17.sp,
            fontWeight = FontWeight.Bold
        )

        Spacer(Modifier.height(8.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                modifier = Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(10.dp))
                    .background(
                        if (selectedGroup == UsageGroup.MOST_USED)
                            Color(0xFF172B4B)
                        else Color.Transparent
                    )
                    .clickable {
                        onGroupChange(UsageGroup.MOST_USED)
                    }
                    .padding(horizontal = 5.dp, vertical = 5.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    "↑",
                    color = accent,
                    fontSize = 25.sp,
                    fontWeight = FontWeight.Bold
                )

                Spacer(Modifier.width(4.dp))

                Column {
                    Text(
                        "$mostUsedCount",
                        color = accent,
                        fontSize = 17.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        "Most used",
                        color = Color.White,
                        fontSize = 9.sp
                    )
                }
            }

            Box(
                modifier = Modifier
                    .width(1.dp)
                    .height(35.dp)
                    .background(Color.LightGray)
            )

            Row(
                modifier = Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(10.dp))
                    .background(
                        if (selectedGroup == UsageGroup.LESS_USED)
                            Color(0xFF302817)
                        else Color.Transparent
                    )
                    .clickable {
                        onGroupChange(UsageGroup.LESS_USED)
                    }
                    .padding(horizontal = 5.dp, vertical = 5.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    "↓",
                    color = lessColor,
                    fontSize = 25.sp,
                    fontWeight = FontWeight.Bold
                )

                Spacer(Modifier.width(4.dp))

                Column {
                    Text(
                        "$lessUsedCount",
                        color = lessColor,
                        fontSize = 17.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        "Less / Unused",
                        color = Color.White,
                        fontSize = 9.sp
                    )
                }
            }
        }
    }
}

@Composable
fun AdvancedUsageReportPage(accent: Color) {
    val context = LocalContext.current

    var selectedDate by remember {
        mutableLongStateOf(System.currentTimeMillis())
    }

    var period by remember {
        mutableStateOf(UsagePeriod.DAILY)
    }

    var sessions by remember {
        mutableStateOf<List<UsageSession>>(emptyList())
    }

    var apps by remember {
        mutableStateOf<List<UsageAppItem>>(emptyList())
    }

    var deviceScreenTime by remember {
        mutableLongStateOf(0L)
    }

    var selectedPackage by remember {
        mutableStateOf<String?>(null)
    }

    var selectedGroup by remember {
        mutableStateOf(UsageGroup.MOST_USED)
    }

    var accessGranted by remember {
        mutableStateOf(hasUsageAccess(context))
    }

    var loading by remember {
        mutableStateOf(false)
    }

    val title = usageReportTitle(selectedDate, period)

    fun refreshUsage() {
        accessGranted = hasUsageAccess(context)
        if (!accessGranted) return

        loading = true
        selectedPackage = null

        val range = usageRange(selectedDate, period)

        val newSessions = loadUsageSessions(
            context,
            range.first,
            range.second
        )

        val totals = loadUsageTotals(
            context,
            range.first,
            range.second
        )

        sessions = newSessions

        apps = getInstalledLauncherApps(
            context,
            newSessions,
            totals
        )

        deviceScreenTime = loadDeviceScreenTime(
            context,
            range.first,
            range.second,
            newSessions
        )

        autoSaveUsageReport(
            context,
            title,
            newSessions
        )

        loading = false
    }

    LaunchedEffect(selectedDate, period) {
        refreshUsage()
    }

    val totalDuration = deviceScreenTime

    val mostUsedApps = apps.filter {
        it.totalDuration >= 60_000L
    }

    val lessUsedApps = apps.filter {
        it.totalDuration < 60_000L
    }

    val selectedApp = apps.firstOrNull {
        it.packageName == selectedPackage
    }

    val visibleApps = when (selectedGroup) {
        UsageGroup.MOST_USED -> mostUsedApps
        UsageGroup.LESS_USED -> lessUsedApps
    }

    // App percentages are based on the sum of app foreground times.
    // Device screen time is displayed separately in TOTAL USAGE.
    val totalAppUsage = apps.sumOf {
        it.totalDuration.coerceAtLeast(0L)
    }

    if (!accessGranted) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(Color(0xFF050914))
                .padding(16.dp)
        ) {
            Text(
                "APP USAGE",
                color = accent,
                fontSize = 20.sp,
                fontWeight = FontWeight.Bold
            )

            Spacer(Modifier.height(12.dp))

            Text(
                "Usage Access permission is required to show app activity.",
                color = Color.White,
                fontSize = 14.sp
            )

            Spacer(Modifier.height(12.dp))

            Button(
                onClick = {
                    try {
                        context.startActivity(
                            Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS)
                        )
                    } catch (_: Exception) {
                    }
                },
                colors = ButtonDefaults.buttonColors(
                    containerColor = accent,
                    contentColor = Color.Black
                )
            ) {
                Text("ENABLE USAGE ACCESS")
            }
        }

    } else if (selectedApp != null) {

        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(Color(0xFF050914))
                .padding(horizontal = 12.dp)
        ) {
            TextButton(
                onClick = { selectedPackage = null }
            ) {
                Text("← Back to Apps", color = accent)
            }

            Text(
                selectedApp.appName,
                color = accent,
                fontSize = 20.sp,
                fontWeight = FontWeight.Bold
            )

            Text(
                "Total Usage: ${usageDuration(selectedApp.totalDuration)}",
                color = Color.White,
                fontSize = 15.sp
            )

            Text(
                "Opened: ${selectedApp.openCount} times",
                color = Color.LightGray,
                fontSize = 12.sp
            )

            Spacer(Modifier.height(8.dp))

            LazyColumn(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(7.dp)
            ) {
                items(
                    selectedApp.sessions,
                    key = {
                        "${it.packageName}_${it.startTime}_${it.endTime}"
                    }
                ) { session ->
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(Color(0xFF101A32))
                            .border(
                                1.dp,
                                Color(0xFF176BC7),
                                RoundedCornerShape(12.dp)
                            )
                            .padding(12.dp)
                    ) {
                        Text(
                            "Opened: ${usageTime(session.startTime)}",
                            color = Color.White,
                            fontSize = 12.sp
                        )

                        Text(
                            if (session.ongoing) {
                                "Currently active"
                            } else {
                                "Foreground ended: ${usageTime(session.endTime)}"
                            },
                            color = Color.White,
                            fontSize = 12.sp
                        )

                        Text(
                            "Duration: ${
                                usageDuration(session.endTime - session.startTime)
                            }",
                            color = accent,
                            fontWeight = FontWeight.Bold,
                            fontSize = 12.sp
                        )
                    }
                }
            }
        }

    } else {

        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .background(Color(0xFF050914)),
            contentPadding = PaddingValues(
                start = 12.dp,
                end = 12.dp,
                top = 5.dp,
                bottom = 8.dp
            ),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            item {
                UsageDateSelector(
                    context = context,
                    selectedDate = selectedDate,
                    onDateChange = {
                        selectedDate = it
                    }
                )
            }

            item {
                UsagePeriodSelector(
                    period = period,
                    onPeriodChange = {
                        period = it
                    }
                )
            }

            item {
                UsageSummaryCard(
                    totalDuration = totalDuration,
                    mostUsedCount = mostUsedApps.size,
                    lessUsedCount = lessUsedApps.size,
                    selectedGroup = selectedGroup,
                    accent = accent,
                    onGroupChange = {
                        selectedGroup = it
                    }
                )
            }

            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        if (selectedGroup == UsageGroup.MOST_USED)
                            "MOST USED APPS"
                        else
                            "LESS USED / UNUSED APPS",
                        color = if (selectedGroup == UsageGroup.MOST_USED)
                            accent
                        else
                            Color(0xFFFFB323),
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold
                    )

                    Spacer(Modifier.weight(1f))

                    Text(
                        "${visibleApps.size} apps",
                        color = Color.LightGray,
                        fontSize = 11.sp
                    )
                }
            }

            if (loading) {
                item {
                    Text(
                        "Updating usage...",
                        color = accent,
                        fontSize = 11.sp
                    )
                }
            }

            if (visibleApps.isEmpty()) {
                item {
                    Text(
                        if (selectedGroup == UsageGroup.MOST_USED)
                            "No apps have usage of one minute or more."
                        else
                            "No less-used or unused apps found.",
                        color = Color.LightGray,
                        fontSize = 12.sp
                    )
                }
            }

            items(
                visibleApps.chunked(2),
                key = { row ->
                    row.firstOrNull()?.packageName ?: "empty"
                }
            ) { row ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    row.forEach { app ->
                        UsageAppCard(
                            app = app,
                            totalDuration = totalAppUsage,
                            index = apps.indexOf(app),
                            onClick = {
                                selectedPackage = app.packageName
                            },
                            modifier = Modifier.weight(1f)
                        )
                    }

                    if (row.size == 1) {
                        Spacer(Modifier.weight(1f))
                    }
                }
            }
        }
    }
}
