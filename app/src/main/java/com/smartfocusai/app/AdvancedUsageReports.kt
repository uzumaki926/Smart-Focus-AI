package com.smartfocusai.app

import android.app.DatePickerDialog
import android.app.usage.UsageEvents
import android.app.usage.UsageStatsManager
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.drawable.Drawable
import android.os.Build
import android.provider.Settings
import android.content.Intent
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

private enum class UsagePeriod {
    DAILY, WEEKLY, MONTHLY
}

private data class SavedUsageReport(
    val id: String,
    val title: String,
    val savedAt: Long,
    val sessions: List<UsageSession>
)

private val usageCardColors = listOf(
    Color(0xFFFF2525),
    Color(0xFFB000FF),
    Color(0xFF00E85A),
    Color(0xFF00D8D8),
    Color(0xFFFFB21C),
    Color(0xFF8B00FF),
    Color(0xFF00BFFF),
    Color(0xFF20E85A)
)

private val usageBlue = Color(0xFF087CFF)
private val usageCyan = Color(0xFF00CFFF)
private val usageBackground = Color(0xFF030817)
private val usageCardBackground = Color(0xFF07172F)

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
    return when (period) {
        UsagePeriod.DAILY ->
            SimpleDateFormat("dd MMM yyyy", Locale.getDefault())
                .format(Date(selectedDate))

        UsagePeriod.WEEKLY -> {
            val range = usageRange(selectedDate, period)
            val formatter = SimpleDateFormat("dd MMM", Locale.getDefault())
            "Week ${formatter.format(Date(range.first))} - ${formatter.format(Date(range.second))}"
        }

        UsagePeriod.MONTHLY ->
            SimpleDateFormat("MMMM yyyy", Locale.getDefault())
                .format(Date(selectedDate))
    }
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
                Build.VERSION.SDK_INT >= 29 &&
                event.eventType == UsageEvents.Event.ACTIVITY_RESUMED
            )

        val background =
            event.eventType == UsageEvents.Event.MOVE_TO_BACKGROUND ||
            (
                Build.VERSION.SDK_INT >= 29 &&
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

    val oldReports = try {
        JSONArray(prefs.getString("reports", "[]"))
    } catch (_: Exception) {
        JSONArray()
    }

    val now = System.currentTimeMillis()
    val updated = JSONArray()

    for (i in 0 until oldReports.length()) {
        val old = oldReports.optJSONObject(i) ?: continue
        val savedAt = old.optLong("savedAt")

        val isRecent = now - savedAt <= 90L * 24L * 60L * 60L * 1000L
        val isSameReport = old.optString("title") == title

        if (isRecent && !isSameReport) {
            updated.put(old)
        }
    }

    val report = JSONObject()
    report.put("id", now.toString())
    report.put("title", title)
    report.put("savedAt", now)

    val sessionArray = JSONArray()

    sessions.forEach {
        val item = JSONObject()
        item.put("appName", it.appName)
        item.put("packageName", it.packageName)
        item.put("startTime", it.startTime)
        item.put("endTime", it.endTime)
        item.put("ongoing", it.ongoing)
        sessionArray.put(item)
    }

    report.put("sessions", sessionArray)
    updated.put(report)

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

    return result.sortedByDescending { it.savedAt }
}

private fun getUsageAppIcon(
    context: Context,
    packageName: String
): Bitmap? {
    return try {
        val drawable: Drawable =
            context.packageManager.getApplicationIcon(packageName)

        val width = drawable.intrinsicWidth.coerceIn(1, 192)
        val height = drawable.intrinsicHeight.coerceIn(1, 192)

        val bitmap = Bitmap.createBitmap(
            width,
            height,
            Bitmap.Config.ARGB_8888
        )

        val canvas = Canvas(bitmap)
        drawable.setBounds(0, 0, width, height)
        drawable.draw(canvas)

        bitmap
    } catch (_: Exception) {
        null
    }
}

@Composable
private fun UsageAppCard(
    context: Context,
    appName: String,
    packageName: String,
    duration: Long,
    opens: Int,
    percentage: Float,
    color: Color,
    onClick: () -> Unit
) {
    val icon = remember(packageName) {
        getUsageAppIcon(context, packageName)
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .border(
                1.dp,
                Brush.linearGradient(
                    listOf(
                        Color(0xFF00CFFF),
                        Color(0xFF075CFF),
                        Color(0xFF00AFFF)
                    )
                ),
                RoundedCornerShape(19.dp)
            )
            .background(
                usageCardBackground,
                RoundedCornerShape(19.dp)
            )
            .clickable { onClick() }
            .padding(10.dp)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(55.dp)
                    .background(
                        Color(0xFF152A4B),
                        RoundedCornerShape(14.dp)
                    ),
                contentAlignment = Alignment.Center
            ) {
                if (icon != null) {
                    Image(
                        bitmap = icon.asImageBitmap(),
                        contentDescription = appName,
                        modifier = Modifier.size(48.dp)
                    )
                } else {
                    Text(
                        appName.take(1).uppercase(),
                        color = Color.White,
                        fontSize = 25.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }

            Spacer(Modifier.width(9.dp))

            Column(
                modifier = Modifier.weight(1f)
            ) {
                Text(
                    appName,
                    color = Color.White,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )

                Text(
                    usageDuration(duration),
                    color = Color.White,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1
                )

                Text(
                    "Opened: $opens times",
                    color = Color.LightGray,
                    fontSize = 10.sp,
                    maxLines = 1
                )
            }
        }

        Spacer(Modifier.height(9.dp))

        Row(
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .weight(1f)
                    .height(9.dp)
                    .background(
                        Color(0xFF142D59),
                        RoundedCornerShape(20.dp)
                    )
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth(percentage.coerceIn(0.025f, 1f))
                        .fillMaxHeight()
                        .background(
                            color,
                            RoundedCornerShape(20.dp)
                        )
                )
            }

            Spacer(Modifier.width(7.dp))

            Text(
                "${String.format(Locale.getDefault(), "%.1f", percentage * 100f)}%",
                color = Color.White,
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold
            )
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

    var savedReports by remember {
        mutableStateOf(readSavedUsageReports(context))
    }

    var selectedSavedReport by remember {
        mutableStateOf<SavedUsageReport?>(null)
    }

    var selectedPackage by remember {
        mutableStateOf<String?>(null)
    }

    var showAllApps by remember {
        mutableStateOf(false)
    }

    var showSavedReports by remember {
        mutableStateOf(false)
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

        saveUsageReport(
            context,
            title,
            sessions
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

    val visibleApps = if (showAllApps) {
        summaries
    } else {
        summaries.take(8)
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(usageBackground)
            .padding(horizontal = 12.dp)
            .padding(bottom = 5.dp)
    ) {
        // HEADER

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 12.dp, bottom = 5.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center
        ) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text(
                    "SMART FOCUS AI",
                    color = Color(0xFF168BFF),
                    fontSize = 24.sp,
                    fontWeight = FontWeight.ExtraBold
                )

                Text(
                    "Stay focused. Stay productive.",
                    color = Color.White,
                    fontSize = 13.sp
                )
            }
        }

        Text(
            "❤️ made with love by Siddharth ❤️",
            color = Color.White,
            fontSize = 12.sp,
            modifier = Modifier
                .align(Alignment.CenterHorizontally)
                .padding(bottom = 12.dp)
        )

        if (!accessGranted) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(
                        usageCardBackground,
                        RoundedCornerShape(18.dp)
                    )
                    .border(
                        1.dp,
                        usageBlue,
                        RoundedCornerShape(18.dp)
                    )
                    .padding(18.dp)
            ) {
                Text(
                    "APP USAGE PERMISSION",
                    color = usageCyan,
                    fontWeight = FontWeight.Bold
                )

                Spacer(Modifier.height(8.dp))

                Text(
                    "App usage report dekhne ke liye Usage Access permission enable karein.",
                    color = Color.White,
                    fontSize = 13.sp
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
                        containerColor = usageCyan,
                        contentColor = Color.Black
                    )
                ) {
                    Text("ENABLE USAGE ACCESS")
                }
            }
        } else {

            // DATE AND PERIOD SELECTOR

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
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
                                showAllApps = false
                            },
                            calendar.get(Calendar.YEAR),
                            calendar.get(Calendar.MONTH),
                            calendar.get(Calendar.DAY_OF_MONTH)
                        ).apply {
                            datePicker.maxDate = System.currentTimeMillis()
                        }.show()
                    },
                    modifier = Modifier
                        .weight(1f)
                        .height(58.dp),
                    shape = RoundedCornerShape(18.dp)
                ) {
                    Column {
                        Text(
                            "📅 Select Date",
                            color = Color.White,
                            fontSize = 11.sp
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
                }

                Column(
                    modifier = Modifier
                        .weight(1f)
                        .height(58.dp)
                        .border(
                            1.dp,
                            usageBlue,
                            RoundedCornerShape(18.dp)
                        )
                        .background(
                            usageCardBackground,
                            RoundedCornerShape(18.dp)
                        )
                        .padding(4.dp),
                    verticalArrangement = Arrangement.Center
                ) {
                    Row(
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
                                    .height(42.dp)
                                    .background(
                                        if (period == item) usageCyan
                                        else Color.Transparent,
                                        RoundedCornerShape(13.dp)
                                    )
                                    .clickable {
                                        period = item
                                        selectedSavedReport = null
                                        selectedPackage = null
                                        showAllApps = false
                                    },
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    label,
                                    color = if (period == item) Color.Black
                                    else Color.White,
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }
                    }
                }
            }

            Spacer(Modifier.height(10.dp))

            // TOTAL USAGE

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .border(
                        1.dp,
                        usageCyan,
                        RoundedCornerShape(18.dp)
                    )
                    .background(
                        usageCardBackground,
                        RoundedCornerShape(18.dp)
                    )
                    .padding(horizontal = 13.dp, vertical = 13.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    "◷",
                    color = usageCyan,
                    fontSize = 24.sp,
                    fontWeight = FontWeight.Bold
                )

                Spacer(Modifier.width(8.dp))

                Column(
                    modifier = Modifier.weight(1f)
                ) {
                    Text(
                        "Total Usage",
                        color = Color.White,
                        fontSize = 11.sp
                    )

                    Text(
                        usageDuration(totalDuration),
                        color = Color.White,
                        fontWeight = FontWeight.Bold,
                        fontSize = 14.sp
                    )
                }

                Box(
                    modifier = Modifier
                        .width(1.dp)
                        .height(32.dp)
                        .background(Color.Gray)
                )

                Spacer(Modifier.width(12.dp))

                Text(
                    "▦",
                    color = usageCyan,
                    fontSize = 23.sp
                )

                Spacer(Modifier.width(7.dp))

                Column(
                    modifier = Modifier.weight(1f)
                ) {
                    Text(
                        "Apps",
                        color = Color.White,
                        fontSize = 11.sp
                    )

                    Text(
                        "${summaries.size}",
                        color = Color.White,
                        fontWeight = FontWeight.Bold,
                        fontSize = 14.sp
                    )
                }
            }

            Spacer(Modifier.height(10.dp))

            // REFRESH AND SAVED REPORT BUTTONS

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedButton(
                    onClick = { refresh() },
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(14.dp)
                ) {
                    Text(
                        if (loading) "LOADING..." else "↻ REFRESH",
                        color = usageCyan,
                        fontSize = 11.sp
                    )
                }

                OutlinedButton(
                    onClick = {
                        showSavedReports = !showSavedReports
                        savedReports = readSavedUsageReports(context)
                    },
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(14.dp)
                ) {
                    Text(
                        "▣ SAVED REPORTS",
                        color = usageCyan,
                        fontSize = 11.sp
                    )
                }
            }

            if (showSavedReports) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 6.dp)
                        .background(
                            usageCardBackground,
                            RoundedCornerShape(12.dp)
                        )
                        .padding(8.dp)
                ) {
                    Text(
                        "SAVED REPORTS",
                        color = usageCyan,
                        fontWeight = FontWeight.Bold,
                        fontSize = 12.sp
                    )

                    if (savedReports.isEmpty()) {
                        Text(
                            "Abhi koi saved report nahi hai.",
                            color = Color.White,
                            fontSize = 11.sp
                        )
                    }

                    savedReports.forEach { report ->
                        TextButton(
                            onClick = {
                                selectedSavedReport = report
                                selectedPackage = null
                                showAllApps = true
                                showSavedReports = false
                            }
                        ) {
                            Text(
                                "📅 ${report.title}  ›",
                                color = Color.White,
                                fontSize = 12.sp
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
                        showAllApps = false
                    }
                ) {
                    Text(
                        "← BACK TO LIVE REPORT",
                        color = usageCyan
                    )
                }
            }

            if (selectedPackage == null || selectedApp == null) {

                // APP GRID

                Text(
                    if (selectedSavedReport != null) {
                        selectedSavedReport!!.title.uppercase()
                    } else {
                        "TOP USED APPS"
                    },
                    color = usageCyan,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(vertical = 6.dp)
                )

                if (summaries.isEmpty()) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            "Is period mein koi recorded app activity nahi mili.\nApps use karke Refresh karein.",
                            color = Color.White,
                            fontSize = 13.sp
                        )
                    }
                } else {
                    LazyVerticalGrid(
                        columns = GridCells.Fixed(2),
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f),
                        horizontalArrangement = Arrangement.spacedBy(9.dp),
                        verticalArrangement = Arrangement.spacedBy(9.dp),
                        contentPadding = PaddingValues(bottom = 7.dp)
                    ) {
                        items(
                            visibleApps,
                            key = { it.packageName }
                        ) { app ->

                            val percentage =
                                if (totalDuration > 0L) {
                                    app.totalDuration.toFloat() /
                                        totalDuration.toFloat()
                                } else {
                                    0f
                                }

                            val color = usageCardColors[
                                summaries.indexOf(app) % usageCardColors.size
                            ]

                            UsageAppCard(
                                context = context,
                                appName = app.appName,
                                packageName = app.packageName,
                                duration = app.totalDuration,
                                opens = app.sessions.size,
                                percentage = percentage,
                                color = color,
                                onClick = {
                                    selectedPackage = app.packageName
                                }
                            )
                        }
                    }
                }

                if (!showAllApps && summaries.size > 8) {
                    OutlinedButton(
                        onClick = {
                            showAllApps = true
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 5.dp),
                        shape = RoundedCornerShape(18.dp)
                    ) {
                        Text(
                            "▦  View All Apps  ▼",
                            color = usageCyan,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }

                if (showAllApps) {
                    OutlinedButton(
                        onClick = {
                            showAllApps = false
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 5.dp),
                        shape = RoundedCornerShape(18.dp)
                    ) {
                        Text(
                            "←  Back to Usage Overview",
                            color = usageCyan,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }

            } else {

                // APP SESSION DETAILS

                TextButton(
                    onClick = {
                        selectedPackage = null
                    }
                ) {
                    Text(
                        "← BACK TO APPS",
                        color = usageCyan
                    )
                }

                Text(
                    selectedApp.appName,
                    color = usageCyan,
                    fontSize = 20.sp,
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

                LazyVerticalGrid(
                    columns = GridCells.Fixed(1),
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(7.dp)
                ) {
                    items(
                        selectedApp.sessions,
                        key = {
                            "${it.packageName}_${it.startTime}"
                        }
                    ) { session ->
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(
                                    usageCardBackground,
                                    RoundedCornerShape(13.dp)
                                )
                                .border(
                                    1.dp,
                                    usageBlue,
                                    RoundedCornerShape(13.dp)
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
                                color = usageCyan,
                                fontWeight = FontWeight.Bold,
                                fontSize = 12.sp
                            )
                        }
                    }
                }
            }

            // AUTO SAVE BANNER

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 5.dp)
                    .border(
                        1.dp,
                        Color(0xFF00DDAA),
                        RoundedCornerShape(16.dp)
                    )
                    .background(
                        Color(0xFF062A2B),
                        RoundedCornerShape(16.dp)
                    )
                    .clickable {
                        showSavedReports = !showSavedReports
                        savedReports = readSavedUsageReports(context)
                    }
                    .padding(10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    "✅",
                    fontSize = 22.sp
                )

                Spacer(Modifier.width(9.dp))

                Column(
                    modifier = Modifier.weight(1f)
                ) {
                    Text(
                        "Auto Save: Enabled",
                        color = Color(0xFF00E879),
                        fontWeight = FontWeight.Bold,
                        fontSize = 13.sp
                    )

                    Text(
                        "Reports are saved automatically (up to 3 months)",
                        color = Color.White,
                        fontSize = 10.sp
                    )
                }

                Text(
                    "▣",
                    color = usageCyan,
                    fontSize = 25.sp
                )
            }

            // NOTE

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 7.dp, bottom = 5.dp)
                    .border(
                        1.dp,
                        usageBlue,
                        RoundedCornerShape(16.dp)
                    )
                    .background(
                        usageCardBackground,
                        RoundedCornerShape(16.dp)
                    )
                    .padding(10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    "ⓘ",
                    color = usageCyan,
                    fontSize = 22.sp,
                    fontWeight = FontWeight.Bold
                )

                Spacer(Modifier.width(9.dp))

                Text(
                    "Note: Android Usage Events are used for this report.\nData availability depends on Android device records.",
                    color = Color.White,
                    fontSize = 10.sp
                )
            }
        }
    }
}
