package com.smartfocusai.app

import android.app.DatePickerDialog
import android.app.usage.UsageEvents
import android.app.usage.UsageStatsManager
import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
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
    val sessions: List<UsageSession>
)

private enum class UsagePeriod {
    DAILY, WEEKLY, MONTHLY
}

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

        UsagePeriod.WEEKLY -> {
            calendar.set(
                Calendar.DAY_OF_WEEK,
                calendar.firstDayOfWeek
            )
        }

        UsagePeriod.MONTHLY -> {
            calendar.set(Calendar.DAY_OF_MONTH, 1)
        }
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

        val foreground =
            event.eventType == UsageEvents.Event.MOVE_TO_FOREGROUND ||
            (
                android.os.Build.VERSION.SDK_INT >= 29 &&
                event.eventType == UsageEvents.Event.ACTIVITY_RESUMED
            )

        val background =
            event.eventType == UsageEvents.Event.MOVE_TO_BACKGROUND ||
            (
                android.os.Build.VERSION.SDK_INT >= 29 &&
                event.eventType == UsageEvents.Event.ACTIVITY_PAUSED
            )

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
    sessions: List<UsageSession>
) {
    val prefs = context.getSharedPreferences(
        "smart_focus_saved_usage_reports",
        Context.MODE_PRIVATE
    )

    val reports = try {
        JSONArray(prefs.getString("reports", "[]"))
    } catch (_: Exception) {
        JSONArray()
    }

    val report = JSONObject()
    report.put("id", System.currentTimeMillis().toString())
    report.put("title", title)
    report.put("savedAt", System.currentTimeMillis())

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

    for (i in 0 until reports.length()) {
        val old = reports.optJSONObject(i) ?: continue
        if (old.optString("title") != title) {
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
        "smart_focus_saved_usage_reports",
        Context.MODE_PRIVATE
    )

    val array = try {
        JSONArray(prefs.getString("reports", "[]"))
    } catch (_: Exception) {
        JSONArray()
    }

    val result = mutableListOf<SavedUsageReport>()

    for (i in 0 until array.length()) {
        val report = array.optJSONObject(i) ?: continue
        val sessionArray = report.optJSONArray("sessions") ?: JSONArray()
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
                savedAt = report.optLong("savedAt"),
                sessions = sessions
            )
        )
    }

    return result
}

private fun usageTime(time: Long): String {
    return SimpleDateFormat(
        "dd MMM, hh:mm:ss a",
        Locale.getDefault()
    ).format(Date(time))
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

        sessions = loadUsageForRange(
            context,
            range.first,
            range.second
        )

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
            .padding(bottom = 5.dp)
    ) {
        WelcomeBranding()

        Spacer(Modifier.height(10.dp))

        Text(
            "APP USAGE & TRACING",
            color = accent,
            fontSize = 21.sp,
            fontWeight = FontWeight.Bold
        )

        Spacer(Modifier.height(8.dp))

        if (!accessGranted) {
            Text(
                "Usage Access permission is required.",
                color = Color.White
            )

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
                        label = { Text(label, fontSize = 10.sp) },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = accent,
                            selectedLabelColor = Color.Black
                        )
                    )
                }
            }

            Spacer(Modifier.height(5.dp))

            OutlinedButton(
                onClick = {
                    val calendar = Calendar.getInstance().apply {
                        timeInMillis = selectedDate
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
                    }.show()
                },
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    "📅  $title",
                    color = accent,
                    fontWeight = FontWeight.Bold
                )
            }

            Spacer(Modifier.height(6.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(7.dp)
            ) {
                Button(
                    onClick = { refresh() },
                    modifier = Modifier.weight(1f),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = accent,
                        contentColor = Color.Black
                    )
                ) {
                    Text(if (loading) "LOADING..." else "↻ REFRESH")
                }

                OutlinedButton(
                    onClick = {
                        saveUsageReport(
                            context,
                            title,
                            sessions
                        )
                        savedReports = readSavedUsageReports(context)
                    },
                    modifier = Modifier.weight(1f),
                    enabled = sessions.isNotEmpty()
                ) {
                    Text("SAVE REPORT", color = accent)
                }
            }

            Spacer(Modifier.height(7.dp))

            Text(
                "Saved Reports (${savedReports.size})",
                color = accent,
                fontWeight = FontWeight.Bold,
                fontSize = 13.sp
            )

            if (savedReports.isNotEmpty()) {
                LazyColumn(
                    modifier = Modifier.heightIn(max = 90.dp),
                    verticalArrangement = Arrangement.spacedBy(3.dp)
                ) {
                    items(savedReports, key = { it.id }) { report ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(
                                    Color(0xFF151922),
                                    RoundedCornerShape(10.dp)
                                )
                                .clickable {
                                    selectedSavedReport = report
                                    selectedPackage = null
                                }
                                .padding(9.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                report.title,
                                color = Color.White,
                                modifier = Modifier.weight(1f),
                                fontSize = 12.sp
                            )

                            Text(
                                "OPEN ›",
                                color = accent,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold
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
                    }
                ) {
                    Text("← BACK TO LIVE REPORT", color = accent)
                }
            }

            if (selectedPackage == null || selectedApp == null) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(
                            Color(0xFF151922),
                            RoundedCornerShape(14.dp)
                        )
                        .padding(12.dp)
                ) {
                    Text(
                        if (selectedSavedReport != null) {
                            "SAVED REPORT"
                        } else {
                            "$title REPORT"
                        },
                        color = accent,
                        fontWeight = FontWeight.Bold
                    )

                    Text(
                        "Total Usage: ${usageDuration(totalDuration)}",
                        color = Color.White,
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Bold
                    )

                    Text(
                        "Apps used: ${summaries.size}   |   Opens: ${displayedSessions.size}",
                        color = Color.LightGray,
                        fontSize = 12.sp
                    )
                }

                Spacer(Modifier.height(8.dp))

                if (summaries.isEmpty()) {
                    Text(
                        "Is period mein koi recorded app activity nahi mili.",
                        color = Color.White,
                        fontSize = 13.sp
                    )
                }

                LazyColumn(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(7.dp),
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
                                    RoundedCornerShape(13.dp)
                                )
                                .clickable {
                                    selectedPackage = app.packageName
                                }
                                .padding(12.dp)
                        ) {
                            Text(
                                app.appName,
                                color = accent,
                                fontWeight = FontWeight.Bold,
                                fontSize = 15.sp
                            )

                            Text(
                                "Usage: ${usageDuration(app.totalDuration)}",
                                color = Color.White,
                                fontSize = 13.sp
                            )

                            Text(
                                "Opens: ${app.sessions.size}",
                                color = Color.LightGray,
                                fontSize = 12.sp
                            )

                            Text(
                                "VIEW DETAILS ›",
                                color = accent,
                                fontSize = 10.sp
                            )
                        }
                    }
                }
            } else {
                TextButton(
                    onClick = { selectedPackage = null }
                ) {
                    Text("‹ BACK TO REPORT", color = accent)
                }

                Text(
                    selectedApp.appName,
                    color = accent,
                    fontSize = 19.sp,
                    fontWeight = FontWeight.Bold
                )

                Text(
                    "Total Usage: ${usageDuration(selectedApp.totalDuration)}",
                    color = Color.White,
                    fontWeight = FontWeight.Bold
                )

                Text(
                    "Total Opens: ${selectedApp.sessions.size}",
                    color = Color.White
                )

                Spacer(Modifier.height(8.dp))

                LazyColumn(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(7.dp)
                ) {
                    items(
                        selectedApp.sessions,
                        key = { "${it.packageName}_${it.startTime}" }
                    ) { session ->
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(
                                    Color(0xFF151922),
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
                                    "Foreground: Currently active"
                                } else {
                                    "Foreground ended: ${usageTime(session.endTime)}"
                                },
                                color = Color.White,
                                fontSize = 12.sp
                            )

                            Text(
                                "Duration: ${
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

        Spacer(Modifier.height(5.dp))

        Text(
            "Note: Times are based on Android recorded foreground activity. Some devices may omit events. Foreground end time is not guaranteed process shutdown time.",
            color = Color.Gray,
            fontSize = 9.sp
        )
    }
}
