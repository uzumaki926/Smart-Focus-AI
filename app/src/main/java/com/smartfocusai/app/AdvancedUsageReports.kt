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
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

private enum class UsageGroup {
    MOST_USED, LESS_USED
}

private data class UsageAppItem(
    val packageName: String,
    val appName: String,
    val icon: Drawable,
    val totalDuration: Long
)

private data class UsageReportData(
    val apps: List<UsageAppItem>,
    val totalDuration: Long,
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

private fun usageDayRange(selectedDate: Long): Pair<Long, Long> {
    val calendar = Calendar.getInstance().apply {
        timeInMillis = usageDayStart(selectedDate)
        add(Calendar.DAY_OF_YEAR, 1)
    }

    return usageDayStart(selectedDate) to calendar.timeInMillis
}

private fun usageDateKey(time: Long): String {
    return SimpleDateFormat("yyyy-MM-dd", Locale.US)
        .format(Date(usageDayStart(time)))
}

private fun minimumUsageDate(): Long {
    return Calendar.getInstance().apply {
        add(Calendar.MONTH, -3)
        set(Calendar.HOUR_OF_DAY, 0)
        set(Calendar.MINUTE, 0)
        set(Calendar.SECOND, 0)
        set(Calendar.MILLISECOND, 0)
    }.timeInMillis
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

/*
 * Read usage events for one exact calendar day.
 * The query starts 24 hours earlier so an app already
 * running before midnight can be counted correctly.
 */
private fun loadUsageSessions(
    context: Context,
    rangeStart: Long,
    rangeEndExclusive: Long
): List<UsageSession> {

    if (!hasUsageAccess(context)) return emptyList()

    val now = System.currentTimeMillis()
    val end = minOf(rangeEndExclusive, now)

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
        if (
            packageName == context.packageName ||
            packageName == "com.android.settings"
        ) return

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

        if (
            packageName == context.packageName ||
            packageName == "com.android.settings"
        ) continue

        val timestamp = event.timeStamp
        if (timestamp >= end) continue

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
        .sortedBy { it.startTime }
}

/*
 * Merge overlapping intervals for each app.
 */
private fun loadUsageTotalsFromSessions(
    sessions: List<UsageSession>
): Map<String, Long> {

    if (sessions.isEmpty()) return emptyMap()

    val perAppIntervals =
        mutableMapOf<String, MutableList<Pair<Long, Long>>>()

    sessions.forEach { session ->
        if (session.endTime > session.startTime) {
            perAppIntervals
                .getOrPut(session.packageName) { mutableListOf() }
                .add(session.startTime to session.endTime)
        }
    }

    val result = mutableMapOf<String, Long>()

    perAppIntervals.forEach { (packageName, intervals) ->
        val sorted = intervals.sortedBy { it.first }
        if (sorted.isEmpty()) return@forEach

        var currentStart = sorted.first().first
        var currentEnd = sorted.first().second
        var duration = 0L

        for (i in 1 until sorted.size) {
            val next = sorted[i]

            if (next.first <= currentEnd) {
                currentEnd = maxOf(currentEnd, next.second)
            } else {
                duration += currentEnd - currentStart
                currentStart = next.first
                currentEnd = next.second
            }
        }

        duration += currentEnd - currentStart

        if (duration > 0L) {
            result[packageName] = duration.coerceAtLeast(0L)
        }
    }

    return result
}

/*
 * Total screen time is the union of all app intervals.
 * Overlapping apps are counted only once in total.
 */
private fun calculateUniqueTotal(
    sessions: List<UsageSession>
): Long {

    if (sessions.isEmpty()) return 0L

    val sorted = sessions
        .filter { it.endTime > it.startTime }
        .sortedBy { it.startTime }

    if (sorted.isEmpty()) return 0L

    var currentStart = sorted.first().startTime
    var currentEnd = sorted.first().endTime
    var total = 0L

    for (i in 1 until sorted.size) {
        val session = sorted[i]

        if (session.startTime <= currentEnd) {
            currentEnd = maxOf(currentEnd, session.endTime)
        } else {
            total += currentEnd - currentStart
            currentStart = session.startTime
            currentEnd = session.endTime
        }
    }

    total += currentEnd - currentStart

    return total.coerceAtLeast(0L)
}

private fun getInstalledLauncherApps(
    context: Context,
    usageTotals: Map<String, Long>
): List<UsageAppItem> {

    val packageManager = context.packageManager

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
        .filter {
            it.activityInfo.packageName != context.packageName &&
                it.activityInfo.packageName != "com.android.settings"
        }
        .mapNotNull { resolveInfo ->
            try {
                val packageName = resolveInfo.activityInfo.packageName

                UsageAppItem(
                    packageName = packageName,
                    appName = resolveInfo.loadLabel(packageManager).toString(),
                    icon = resolveInfo.loadIcon(packageManager),
                    totalDuration = usageTotals[packageName] ?: 0L
                )
            } catch (_: Exception) {
                null
            }
        }
        .sortedWith(
            compareByDescending<UsageAppItem> { it.totalDuration }
                .thenBy {
                    it.appName.lowercase(Locale.getDefault())
                }
        )
}

/*
 * Save each date separately.
 * Reports older than three calendar months are removed.
 */
private fun autoSaveUsageReport(
    context: Context,
    selectedDate: Long,
    sessions: List<UsageSession>
) {

    if (sessions.isEmpty()) return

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
    val cutoff = minimumUsageDate()
    val dateStart = usageDayStart(selectedDate)
    val dateKey = usageDateKey(selectedDate)

    val updated = JSONArray()

    for (i in 0 until oldReports.length()) {
        val old = oldReports.optJSONObject(i) ?: continue

        val oldDate = old.optLong(
            "reportDate",
            old.optLong("savedAt", 0L)
        )

        if (oldDate < cutoff) continue
        if (old.optString("dateKey") == dateKey) continue

        updated.put(old)
    }

    val report = JSONObject()
    report.put("id", dateKey)
    report.put("title", dateKey)
    report.put("dateKey", dateKey)
    report.put("reportDate", dateStart)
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

/*
 * Read a previously saved report for the selected date.
 * Null means that no saved report exists for that date.
 */
private fun readSavedUsageReport(
    context: Context,
    selectedDate: Long
): List<UsageSession>? {

    val prefs = context.getSharedPreferences(
        "smart_focus_saved_usage_reports",
        Context.MODE_PRIVATE
    )

    val reports = try {
        JSONArray(prefs.getString("reports", "[]"))
    } catch (_: Exception) {
        JSONArray()
    }

    val wantedKey = usageDateKey(selectedDate)
    val cutoff = minimumUsageDate()

    val sessions = mutableListOf<UsageSession>()
    var found = false

    for (i in 0 until reports.length()) {
        val report = reports.optJSONObject(i) ?: continue

        val reportDate = report.optLong(
            "reportDate",
            report.optLong("savedAt", 0L)
        )

        if (reportDate < cutoff) continue
        if (report.optString("dateKey") != wantedKey) continue

        found = true

        val array = report.optJSONArray("sessions") ?: continue

        for (j in 0 until array.length()) {
            val item = array.optJSONObject(j) ?: continue

            val packageName = item.optString("packageName")
            if (
                packageName.isBlank() ||
                packageName == context.packageName ||
                packageName == "com.android.settings"
            ) continue

            sessions.add(
                UsageSession(
                    appName = item.optString("appName", packageName),
                    packageName = packageName,
                    startTime = item.optLong("startTime"),
                    endTime = item.optLong("endTime"),
                    ongoing = item.optBoolean("ongoing", false)
                )
            )
        }
    }

    return if (found) sessions else null
}

private fun cleanOldUsageReports(context: Context) {
    val prefs = context.getSharedPreferences(
        "smart_focus_saved_usage_reports",
        Context.MODE_PRIVATE
    )

    val oldReports = try {
        JSONArray(prefs.getString("reports", "[]"))
    } catch (_: Exception) {
        JSONArray()
    }

    val cutoff = minimumUsageDate()
    val updated = JSONArray()

    for (i in 0 until oldReports.length()) {
        val report = oldReports.optJSONObject(i) ?: continue

        val reportDate = report.optLong(
            "reportDate",
            report.optLong("savedAt", 0L)
        )

        if (reportDate >= cutoff) {
            updated.put(report)
        }
    }

    prefs.edit()
        .putString("reports", updated.toString())
        .apply()
}

private fun loadUsageReportData(
    context: Context,
    rangeStart: Long,
    rangeEndExclusive: Long,
    selectedDate: Long
): UsageReportData {

    val liveSessions = loadUsageSessions(
        context,
        rangeStart,
        rangeEndExclusive
    )

    val savedSessions = readSavedUsageReport(
        context,
        selectedDate
    )

    /*
     * Prefer fresh Android data when available.
     * If Android no longer has old events, use the saved report.
     */
    val sessions = if (liveSessions.isNotEmpty()) {
        liveSessions
    } else {
        savedSessions ?: emptyList()
    }

    if (liveSessions.isNotEmpty()) {
        autoSaveUsageReport(
            context,
            selectedDate,
            liveSessions
        )
    }

    val totals = loadUsageTotalsFromSessions(sessions)

    val apps = getInstalledLauncherApps(
        context,
        totals
    )

    return UsageReportData(
        apps = apps,
        totalDuration = calculateUniqueTotal(sessions),
        sessions = sessions
    )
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
            .height(91.dp)
            .clip(RoundedCornerShape(18.dp))
            .background(Color(0xFF101A32))
            .border(1.dp, barColor, RoundedCornerShape(18.dp))
            .padding(horizontal = 9.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.SpaceBetween
    ) {

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {

            Box(
                modifier = Modifier
                    .size(43.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(Color(0xFF202C48)),
                contentAlignment = Alignment.Center
            ) {
                UsageAppIcon(
                    icon = app.icon,
                    modifier = Modifier.size(35.dp)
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
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold,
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
                    .height(7.dp)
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
private fun UsageDateSelector(
    context: Context,
    selectedDate: Long,
    onDateChange: (Long) -> Unit
) {

    val calendar = Calendar.getInstance().apply {
        timeInMillis = selectedDate
    }

    val minimumDate = remember {
        minimumUsageDate()
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(52.dp)
            .clip(RoundedCornerShape(17.dp))
            .background(Color(0xFF101A32))
            .border(1.dp, Color(0xFF167BEB), RoundedCornerShape(17.dp))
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
                    datePicker.minDate = minimumDate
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
                "SELECT DATE",
                color = Color.LightGray,
                fontSize = 10.sp
            )

            Text(
                SimpleDateFormat(
                    "dd MMMM yyyy",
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
            .border(1.dp, Color(0xFF00AFFF), RoundedCornerShape(17.dp))
            .padding(horizontal = 10.dp, vertical = 9.dp)
    ) {

        Text(
            "TOTAL APP USAGE",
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

    var apps by remember {
        mutableStateOf<List<UsageAppItem>>(emptyList())
    }

    var totalDuration by remember {
        mutableLongStateOf(0L)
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

    var loadError by remember {
        mutableStateOf(false)
    }

    LaunchedEffect(selectedDate) {

        loading = true
        loadError = false

        val permission = withContext(Dispatchers.IO) {
            hasUsageAccess(context)
        }

        accessGranted = permission

        if (permission) {
            try {

                withContext(Dispatchers.IO) {
                    cleanOldUsageReports(context)
                }

                val range = usageDayRange(selectedDate)

                val report = withContext(Dispatchers.IO) {
                    loadUsageReportData(
                        context = context,
                        rangeStart = range.first,
                        rangeEndExclusive = range.second,
                        selectedDate = selectedDate
                    )
                }

                apps = report.apps
                totalDuration = report.totalDuration

            } catch (_: Exception) {
                loadError = true
            }

        } else {
            apps = emptyList()
            totalDuration = 0L
        }

        loading = false
    }

    val mostUsedApps = apps.filter {
        it.totalDuration >= 60_000L
    }

    val lessUsedApps = apps.filter {
        it.totalDuration < 60_000L
    }

    val visibleApps = when (selectedGroup) {
        UsageGroup.MOST_USED -> mostUsedApps
        UsageGroup.LESS_USED -> lessUsedApps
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
                Text(
                    text = "The usage shown here may be up to 5 minutes higher or lower than Digital Wellbeing.",
                    color = accent,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Medium,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 2.dp)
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

            if (loadError) {
                item {
                    Text(
                        "Usage data could not be loaded. Please try again.",
                        color = Color(0xFFFFB323),
                        fontSize = 12.sp
                    )
                }
            }

            if (!loading && visibleApps.isEmpty()) {
                item {
                    Text(
                        if (selectedGroup == UsageGroup.MOST_USED)
                            "No apps have usage of one minute or more on this date."
                        else
                            "No less-used or unused apps found on this date.",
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
                            totalDuration = totalDuration,
                            index = apps.indexOf(app),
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
