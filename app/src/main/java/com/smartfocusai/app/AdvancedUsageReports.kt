package com.smartfocusai.app

import android.app.DatePickerDialog
import android.app.usage.UsageEvents
import android.app.usage.UsageStatsManager
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Build
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

private data class SavedUsageReport(
    val id: String,
    val title: String,
    val savedAt: Long,
    val rangeStart: Long,
    val sessions: List<UsageSession>
)

private enum class UsagePeriod {
    DAILY, WEEKLY, MONTHLY
}

private const val USAGE_PREFS = "smart_focus_saved_usage_reports"
private const val THREE_MONTHS = 90L * 24L * 60L * 60L * 1000L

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
        UsagePeriod.WEEKLY -> calendar.set(
            Calendar.DAY_OF_WEEK,
            calendar.firstDayOfWeek
        )
        UsagePeriod.MONTHLY -> calendar.set(Calendar.DAY_OF_MONTH, 1)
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
    return when (period) {
        UsagePeriod.DAILY ->
            SimpleDateFormat("dd MMM yyyy", Locale.getDefault())
                .format(Date(selectedDate))

        UsagePeriod.WEEKLY -> {
            val range = usageRange(selectedDate, period)
            val formatter = SimpleDateFormat(
                "dd MMM",
                Locale.getDefault()
            )
            "Week ${formatter.format(Date(range.first))} - ${
                formatter.format(Date(range.second))
            }"
        }

        UsagePeriod.MONTHLY ->
            SimpleDateFormat("MMMM yyyy", Locale.getDefault())
                .format(Date(selectedDate))
    }
}

private fun loadUsageForRange(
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
    var activePackage: String? = null
    var activeStart = 0L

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
                context.packageManager.getApplicationInfo(
                    packageName,
                    0
                )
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

    fun closeActive(timestamp: Long) {
        val packageName = activePackage ?: return

        addSession(
            packageName,
            activeStart,
            timestamp,
            false
        )

        activePackage = null
        activeStart = 0L
    }

    val event = UsageEvents.Event()

    while (events.hasNextEvent()) {
        events.getNextEvent(event)

        val packageName = event.packageName ?: continue
        val timestamp = event.timeStamp

        if (timestamp > end) continue

        val foreground: Boolean
        val background: Boolean

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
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
            if (activePackage != null && activePackage != packageName) {
                closeActive(timestamp)
            }

            if (activePackage != packageName) {
                activePackage = packageName
                activeStart = timestamp
            }
        }

        if (background && activePackage == packageName) {
            closeActive(timestamp)
        }
    }

    if (activePackage != null && activeStart > 0L) {
        addSession(
            activePackage!!,
            activeStart,
            end,
            end >= now
        )
    }

    return sessions
        .distinctBy {
            "${it.packageName}_${it.startTime}_${it.endTime}"
        }
        .sortedByDescending { it.startTime }
}

private fun saveUsageReport(
    context: Context,
    title: String,
    rangeStart: Long,
    sessions: List<UsageSession>
) {
    val prefs = context.getSharedPreferences(
        USAGE_PREFS,
        Context.MODE_PRIVATE
    )

    val reports = try {
        JSONArray(prefs.getString("reports", "[]"))
    } catch (_: Exception) {
        JSONArray()
    }

    val report = JSONObject()
    report.put("id", "${title}_${rangeStart}")
    report.put("title", title)
    report.put("savedAt", System.currentTimeMillis())
    report.put("rangeStart", rangeStart)

    val array = JSONArray()

    sessions.forEach {
        val item = JSONObject()
        item.put("appName", it.appName)
        item.put("packageName", it.packageName)
        item.put("startTime", it.startTime)
        item.put("endTime", it.endTime)
        item.put("ongoing", it.ongoing)
        array.put(item)
    }

    report.put("sessions", array)

    val updated = JSONArray()
    updated.put(report)

    val cutoff = System.currentTimeMillis() - THREE_MONTHS

    for (i in 0 until reports.length()) {
        val old = reports.optJSONObject(i) ?: continue
        val oldSavedAt = old.optLong("savedAt", 0L)

        if (
            old.optString("id") != report.optString("id") &&
            oldSavedAt >= cutoff
        ) {
            updated.put(old)
        }
    }

    prefs.edit()
        .putString("reports", updated.toString())
        .apply()
}

private fun readSavedUsageReports(
    context: Context
): List<SavedUsageReport> {
    val prefs = context.getSharedPreferences(
        USAGE_PREFS,
        Context.MODE_PRIVATE
    )

    val array = try {
        JSONArray(prefs.getString("reports", "[]"))
    } catch (_: Exception) {
        JSONArray()
    }

    val result = mutableListOf<SavedUsageReport>()
    val cleaned = JSONArray()
    val cutoff = System.currentTimeMillis() - THREE_MONTHS

    for (i in 0 until array.length()) {
        val report = array.optJSONObject(i) ?: continue
        val savedAt = report.optLong("savedAt", 0L)

        if (savedAt < cutoff) continue

        cleaned.put(report)

        val sessionArray = report.optJSONArray("sessions")
            ?: JSONArray()

        val sessions = mutableListOf<UsageSession>()

        for (j in 0 until sessionArray.length()) {
            val item = sessionArray.optJSONObject(j) ?: continue

            sessions.add(
                UsageSession(
                    appName = item.optString("appName"),
                    packageName = item.optString("packageName"),
                    startTime = item.optLong("startTime"),
                    endTime = item.optLong("endTime"),
                    ongoing = item.optBoolean("ongoing")
                )
            )
        }

        result.add(
            SavedUsageReport(
                id = report.optString("id"),
                title = report.optString("title"),
                savedAt = savedAt,
                rangeStart = report.optLong("rangeStart"),
                sessions = sessions
            )
        )
    }

    prefs.edit()
        .putString("reports", cleaned.toString())
        .apply()

    return result.sortedByDescending { it.savedAt }
}

private fun usageDuration(milliseconds: Long): String {
    val seconds = (milliseconds / 1000L).coerceAtLeast(0L)
    val hours = seconds / 3600
    val minutes = (seconds % 3600) / 60
    val remaining = seconds % 60

    return when {
        hours > 0 -> "${hours}h ${minutes}m ${remaining}s"
        minutes > 0 -> "${minutes}m ${remaining}s"
        else -> "${remaining}s"
    }
}

private fun usageTime(time: Long): String {
    return SimpleDateFormat(
        "dd MMM, hh:mm:ss a",
        Locale.getDefault()
    ).format(Date(time))
}

@Composable
private fun CompactUsageBranding(accent: Color) {
    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(
            "WELCOME",
            color = accent,
            fontSize = 19.sp,
            fontWeight = FontWeight.ExtraBold,
            letterSpacing = 1.5.sp
        )

        Row(
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text("❤️", fontSize = 10.sp)
            Spacer(Modifier.width(3.dp))
            Text(
                "made with love by",
                color = Color.White,
                fontSize = 10.sp
            )
            Spacer(Modifier.width(3.dp))
            Text(
                "Siddharth",
                color = accent,
                fontSize = 10.sp,
                fontWeight = FontWeight.Bold
            )
            Spacer(Modifier.width(3.dp))
            Text("❤️", fontSize = 10.sp)
        }
    }
}

@Composable
private fun UsageAppIcon(
    packageName: String,
    appName: String
) {
    val context = LocalContext.current

    val bitmap = remember(packageName) {
        try {
            val drawable = context.packageManager
                .getApplicationIcon(packageName)

            val width = drawable.intrinsicWidth.coerceAtLeast(1)
            val height = drawable.intrinsicHeight.coerceAtLeast(1)

            val image = Bitmap.createBitmap(
                width,
                height,
                Bitmap.Config.ARGB_8888
            )

            val canvas = Canvas(image)
            drawable.setBounds(0, 0, width, height)
            drawable.draw(canvas)
            image.asImageBitmap()
        } catch (_: Exception) {
            null
        }
    }

    Box(
        modifier = Modifier
            .size(54.dp)
            .background(
                Color(0xFF252C39),
                RoundedCornerShape(15.dp)
            ),
        contentAlignment = Alignment.Center
    ) {
        if (bitmap != null) {
            Image(
                bitmap = bitmap,
                contentDescription = "$appName icon",
                modifier = Modifier.size(38.dp)
            )
        } else {
            Text(
                appName.take(1).uppercase(),
                color = Color.White,
                fontSize = 23.sp,
                fontWeight = FontWeight.Bold
            )
        }
    }
}

@Composable
private fun UsageInfoBox(
    label: String,
    value: String,
    accent: Color,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .background(
                Color(0xFF222936),
                RoundedCornerShape(10.dp)
            )
            .padding(horizontal = 10.dp, vertical = 8.dp)
    ) {
        Text(
            label,
            color = Color.LightGray,
            fontSize = 10.sp
        )

        Spacer(Modifier.height(3.dp))

        Text(
            value,
            color = accent,
            fontSize = 12.sp,
            fontWeight = FontWeight.Bold
        )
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

    var savedReports by remember {
        mutableStateOf(readSavedUsageReports(context))
    }

    var selectedSavedReport by remember {
        mutableStateOf<SavedUsageReport?>(null)
    }

    var selectedPackage by remember {
        mutableStateOf<String?>(null)
    }

    var accessGranted by remember {
        mutableStateOf(hasUsageAccess(context))
    }

    var loading by remember {
        mutableStateOf(false)
    }

    val title = usageReportTitle(selectedDate, period)

    fun refresh() {
        accessGranted = hasUsageAccess(context)

        if (!accessGranted) return

        loading = true
        selectedPackage = null
        selectedSavedReport = null

        val range = usageRange(selectedDate, period)

        val loaded = loadUsageForRange(
            context,
            range.first,
            range.second
        )

        sessions = loaded

        // Report automatically saved on every refresh.
        saveUsageReport(
            context,
            title,
            range.first,
            loaded
        )

        savedReports = readSavedUsageReports(context)
        loading = false
    }

    LaunchedEffect(selectedDate, period) {
        refresh()
    }

    val displayedSessions =
        selectedSavedReport?.sessions ?: sessions

    val summaries = displayedSessions
        .groupBy { it.packageName }
        .map { (packageName, appSessions) ->
            AppUsageSummary(
                appName = appSessions.first().appName,
                packageName = packageName,
                totalDuration = appSessions.sumOf {
                    (it.endTime - it.startTime).coerceAtLeast(0L)
                },
                sessions = appSessions.sortedByDescending {
                    it.startTime
                }
            )
        }
        .sortedByDescending { it.totalDuration }

    val totalDuration = displayedSessions.sumOf {
        (it.endTime - it.startTime).coerceAtLeast(0L)
    }

    val selectedApp = summaries.firstOrNull {
        it.packageName == selectedPackage
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(bottom = 3.dp)
    ) {
        CompactUsageBranding(accent)

        Spacer(Modifier.height(5.dp))

        Text(
            "APP USAGE & TRACING",
            color = accent,
            fontSize = 18.sp,
            fontWeight = FontWeight.Bold
        )

        Spacer(Modifier.height(5.dp))

        if (!accessGranted) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(
                        Color(0xFF151922),
                        RoundedCornerShape(15.dp)
                    )
                    .padding(15.dp)
            ) {
                Text(
                    "Usage Access permission required",
                    color = Color.White,
                    fontWeight = FontWeight.Bold
                )

                Spacer(Modifier.height(8.dp))

                Button(
                    onClick = {
                        try {
                            context.startActivity(
                                android.content.Intent(
                                    android.provider.Settings.ACTION_USAGE_ACCESS_SETTINGS
                                )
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

                Text(
                    "Permission dene ke baad Usage page par wapas aakar Refresh karein.",
                    color = Color.LightGray,
                    fontSize = 11.sp
                )
            }
        } else {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                UsagePeriod.values().forEach { item ->
                    val label = when (item) {
                        UsagePeriod.DAILY -> "DAILY"
                        UsagePeriod.WEEKLY -> "WEEKLY"
                        UsagePeriod.MONTHLY -> "MONTHLY"
                    }

                    FilterChip(
                        selected = period == item,
                        onClick = {
                            period = item
                            selectedSavedReport = null
                            selectedPackage = null
                        },
                        label = {
                            Text(
                                label,
                                fontSize = 10.sp
                            )
                        },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = accent,
                            selectedLabelColor = Color.Black
                        )
                    )
                }
            }

            Spacer(Modifier.height(4.dp))

            OutlinedButton(
                onClick = {
                    val calendar = Calendar.getInstance().apply {
                        timeInMillis = selectedDate
                    }

                    val minimumDate = Calendar.getInstance().apply {
                        add(Calendar.MONTH, -3)
                    }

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

                            selectedDate = chosen.timeInMillis
                            selectedSavedReport = null
                            selectedPackage = null
                        },
                        calendar.get(Calendar.YEAR),
                        calendar.get(Calendar.MONTH),
                        calendar.get(Calendar.DAY_OF_MONTH)
                    ).apply {
                        datePicker.maxDate = System.currentTimeMillis()
                        datePicker.minDate = minimumDate.timeInMillis
                    }.show()
                },
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(18.dp)
            ) {
                Text(
                    "📅  $title",
                    color = accent,
                    fontWeight = FontWeight.Bold,
                    fontSize = 13.sp
                )
            }

            Spacer(Modifier.height(5.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(7.dp)
            ) {
                Button(
                    onClick = { refresh() },
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(14.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = accent,
                        contentColor = Color.Black
                    )
                ) {
                    Text(
                        if (loading) "LOADING..." else "↻ REFRESH",
                        fontSize = 12.sp
                    )
                }

                OutlinedButton(
                    onClick = {
                        selectedSavedReport = null
                        selectedPackage = null
                        refresh()
                    },
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(14.dp)
                ) {
                    Text(
                        "LIVE REPORT",
                        color = accent,
                        fontSize = 12.sp
                    )
                }
            }

            Spacer(Modifier.height(5.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    "SAVED REPORTS",
                    color = accent,
                    fontWeight = FontWeight.Bold,
                    fontSize = 12.sp
                )

                Text(
                    "${savedReports.size} saved · 3 months",
                    color = Color.LightGray,
                    fontSize = 10.sp
                )
            }

            if (savedReports.isNotEmpty()) {
                LazyRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    contentPadding = PaddingValues(vertical = 4.dp)
                ) {
                    items(
                        savedReports,
                        key = { it.id }
                    ) { report ->
                        Surface(
                            modifier = Modifier.clickable {
                                selectedSavedReport = report
                                selectedPackage = null
                            },
                            shape = RoundedCornerShape(12.dp),
                            color = if (
                                selectedSavedReport?.id == report.id
                            ) {
                                accent.copy(alpha = 0.22f)
                            } else {
                                Color(0xFF151922)
                            }
                        ) {
                            Text(
                                report.title,
                                modifier = Modifier.padding(
                                    horizontal = 11.dp,
                                    vertical = 8.dp
                                ),
                                color = Color.White,
                                fontSize = 10.sp
                            )
                        }
                    }
                }
            }

            if (selectedSavedReport != null) {
                TextButton(
                    onClick = {
                        selectedSavedReport = null
                        selectedPackage = null
                    },
                    contentPadding = PaddingValues(0.dp)
                ) {
                    Text(
                        "← BACK TO LIVE REPORT",
                        color = accent,
                        fontSize = 11.sp
                    )
                }
            }

            if (selectedPackage == null || selectedApp == null) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(
                            Color(0xFF151922),
                            RoundedCornerShape(15.dp)
                        )
                        .padding(11.dp)
                ) {
                    Text(
                        if (selectedSavedReport != null) {
                            "SAVED REPORT"
                        } else {
                            "$title REPORT"
                        },
                        color = accent,
                        fontWeight = FontWeight.Bold,
                        fontSize = 12.sp
                    )

                    Spacer(Modifier.height(3.dp))

                    Text(
                        "Total Usage: ${usageDuration(totalDuration)}",
                        color = Color.White,
                        fontSize = 17.sp,
                        fontWeight = FontWeight.Bold
                    )

                    Text(
                        "Apps used: ${summaries.size}   |   Opens: ${displayedSessions.size}",
                        color = Color.LightGray,
                        fontSize = 11.sp
                    )
                }

                Spacer(Modifier.height(6.dp))

                if (summaries.isEmpty()) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            if (loading) {
                                "Loading usage data..."
                            } else {
                                "Is period mein koi recorded app activity nahi mili."
                            },
                            color = Color.LightGray,
                            fontSize = 12.sp
                        )
                    }
                } else {
                    LazyColumn(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        contentPadding = PaddingValues(bottom = 8.dp)
                    ) {
                        items(
                            summaries,
                            key = { it.packageName }
                        ) { app ->
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .background(
                                        Color(0xFF151922),
                                        RoundedCornerShape(17.dp)
                                    )
                                    .clickable {
                                        selectedPackage = app.packageName
                                    }
                                    .padding(11.dp)
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    UsageAppIcon(
                                        packageName = app.packageName,
                                        appName = app.appName
                                    )

                                    Spacer(Modifier.width(11.dp))

                                    Column(
                                        modifier = Modifier.weight(1f)
                                    ) {
                                        Text(
                                            app.appName,
                                            color = accent,
                                            fontSize = 15.sp,
                                            fontWeight = FontWeight.Bold,
                                            maxLines = 1
                                        )

                                        Text(
                                            app.packageName,
                                            color = Color.Gray,
                                            fontSize = 9.sp,
                                            maxLines = 1
                                        )
                                    }

                                    Text(
                                        "›",
                                        color = accent,
                                        fontSize = 26.sp
                                    )
                                }

                                Spacer(Modifier.height(9.dp))

                                Row(
                                    horizontalArrangement = Arrangement.spacedBy(7.dp)
                                ) {
                                    UsageInfoBox(
                                        label = "TOTAL USAGE",
                                        value = usageDuration(app.totalDuration),
                                        accent = accent,
                                        modifier = Modifier.weight(1f)
                                    )

                                    UsageInfoBox(
                                        label = "APP OPENS",
                                        value = app.sessions.size.toString(),
                                        accent = accent,
                                        modifier = Modifier.weight(1f)
                                    )
                                }

                                Spacer(Modifier.height(7.dp))

                                Text(
                                    "VIEW TRACKING DETAILS  ›",
                                    color = accent,
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }
                    }
                }
            } else {
                TextButton(
                    onClick = { selectedPackage = null },
                    contentPadding = PaddingValues(0.dp)
                ) {
                    Text(
                        "‹ BACK TO REPORT",
                        color = accent,
                        fontSize = 11.sp
                    )
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    UsageAppIcon(
                        packageName = selectedApp.packageName,
                        appName = selectedApp.appName
                    )

                    Spacer(Modifier.width(10.dp))

                    Column {
                        Text(
                            selectedApp.appName,
                            color = accent,
                            fontSize = 18.sp,
                            fontWeight = FontWeight.Bold
                        )

                        Text(
                            "APP TRACKING DETAILS",
                            color = Color.LightGray,
                            fontSize = 10.sp
                        )
                    }
                }

                Spacer(Modifier.height(7.dp))

                Row(
                    horizontalArrangement = Arrangement.spacedBy(7.dp)
                ) {
                    UsageInfoBox(
                        "TOTAL USAGE",
                        usageDuration(selectedApp.totalDuration),
                        accent,
                        Modifier.weight(1f)
                    )

                    UsageInfoBox(
                        "TOTAL OPENS",
                        selectedApp.sessions.size.toString(),
                        accent,
                        Modifier.weight(1f)
                    )
                }

                Spacer(Modifier.height(8.dp))

                Text(
                    "SESSION HISTORY",
                    color = accent,
                    fontWeight = FontWeight.Bold,
                    fontSize = 12.sp
                )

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
                                .background(
                                    Color(0xFF151922),
                                    RoundedCornerShape(13.dp)
                                )
                                .padding(11.dp)
                        ) {
                            Text(
                                "OPENED",
                                color = accent,
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold
                            )

                            Text(
                                usageTime(session.startTime),
                                color = Color.White,
                                fontSize = 12.sp
                            )

                            Spacer(Modifier.height(5.dp))

                            Text(
                                if (session.ongoing) {
                                    "STATUS: Currently active"
                                } else {
                                    "FOREGROUND ENDED: ${usageTime(session.endTime)}"
                                },
                                color = Color.LightGray,
                                fontSize = 11.sp
                            )

                            Spacer(Modifier.height(5.dp))

                            Text(
                                "DURATION: ${
                                    usageDuration(
                                        session.endTime - session.startTime
                                    )
                                }",
                                color = accent,
                                fontWeight = FontWeight.Bold,
                                fontSize = 12.sp
                            )
                        }
                    }
                }
            }
        }

        Spacer(Modifier.height(3.dp))

        Text(
            "Note: Times depend on Android recorded foreground activity. Some devices may omit events.",
            color = Color.Gray,
            fontSize = 8.sp,
            maxLines = 2
        )
    }
}
