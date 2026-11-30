package com.smartfocusai.app

import android.app.DatePickerDialog
import android.app.usage.UsageEvents
import android.app.usage.UsageStatsManager
import android.content.Context
import android.content.Intent
import android.graphics.drawable.Drawable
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

private data class UsageAppItem(
    val packageName: String,
    val appName: String,
    val icon: Drawable,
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

private fun getInstalledLauncherApps(
    context: Context,
    sessions: List<UsageSession>
): List<UsageAppItem> {
    val packageManager = context.packageManager
    val usageByPackage = sessions.groupBy { it.packageName }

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

                val appSessions = usageByPackage[packageName].orEmpty()
                    .sortedByDescending { it.startTime }

                UsageAppItem(
                    packageName = packageName,
                    appName = appName,
                    icon = icon,
                    totalDuration = appSessions.sumOf {
                        (it.endTime - it.startTime).coerceAtLeast(0L)
                    },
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
    val accent = usageAppColors[index % usageAppColors.size]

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
                Color(0xFF176BC7),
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
                    "Opened: ${app.sessions.size} times",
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
                        .background(accent)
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
private fun UsageInfoCard(
    title: String,
    subtitle: String,
    color: Color,
    symbol: String
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(Color(0xFF0D1930))
            .border(1.dp, color, RoundedCornerShape(16.dp))
            .padding(horizontal = 12.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            symbol,
            color = color,
            fontSize = 22.sp,
            fontWeight = FontWeight.Bold
        )

        Spacer(Modifier.width(10.dp))

        Column {
            Text(
                title,
                color = color,
                fontSize = 13.sp,
                fontWeight = FontWeight.Bold
            )
            Text(
                subtitle,
                color = Color.White,
                fontSize = 10.sp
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

    var apps by remember {
        mutableStateOf<List<UsageAppItem>>(emptyList())
    }

    var selectedPackage by remember {
        mutableStateOf<String?>(null)
    }

    var showAllApps by remember {
        mutableStateOf(false)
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

        val newSessions = loadUsageForRange(
            context,
            range.first,
            range.second
        )

        sessions = newSessions
        apps = getInstalledLauncherApps(context, newSessions)

        autoSaveUsageReport(
            context,
            title,
            newSessions
        )

        loading = false
    }

    // Usage screen opens or date/period changes: update automatically.
    LaunchedEffect(selectedDate, period) {
        refreshUsage()
    }

    val totalDuration = sessions.sumOf {
        (it.endTime - it.startTime).coerceAtLeast(0L)
    }

    val usedAppsCount = apps.count {
        it.totalDuration > 0L
    }

    val topApps = apps
        .filter { it.totalDuration > 0L }
        .take(8)

    val selectedApp = apps.firstOrNull {
        it.packageName == selectedPackage
    }

    val displayedApps = if (showAllApps) apps else topApps
    val appRows = displayedApps.chunked(2)

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xFF050914))
            .padding(horizontal = 12.dp)
    ) {

        if (!accessGranted) {
            Spacer(Modifier.height(16.dp))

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

        } else if (selectedApp != null) {

            Spacer(Modifier.height(8.dp))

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
                "Opened: ${selectedApp.sessions.size} times",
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

        } else if (showAllApps) {

            Spacer(Modifier.height(5.dp))

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(43.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(Color(0xFF0D1930))
                    .border(
                        1.dp,
                        Color(0xFF168BFF),
                        RoundedCornerShape(14.dp)
                    )
                    .clickable {
                        showAllApps = false
                    }
                    .padding(horizontal = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Center
            ) {
                Text(
                    "←  Back to Usage Overview",
                    color = Color(0xFF00BFFF),
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold
                )
            }

            Spacer(Modifier.height(9.dp))

            Text(
                "ALL INSTALLED APPS  •  ${apps.size}",
                color = accent,
                fontWeight = FontWeight.Bold,
                fontSize = 14.sp
            )

            Spacer(Modifier.height(7.dp))

            if (apps.isEmpty()) {
                Text(
                    "No launchable apps found.",
                    color = Color.White
                )
            }

            LazyColumn(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(7.dp),
                contentPadding = PaddingValues(bottom = 8.dp)
            ) {
                items(
                    appRows,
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

        } else {

            Spacer(Modifier.height(5.dp))

            // Date and report period
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(62.dp),
                horizontalArrangement = Arrangement.spacedBy(7.dp)
            ) {
                Column(
                    modifier = Modifier
                        .weight(1.05f)
                        .fillMaxHeight()
                        .clip(RoundedCornerShape(17.dp))
                        .background(Color(0xFF101A32))
                        .border(
                            1.dp,
                            Color(0xFF167BEB),
                            RoundedCornerShape(17.dp)
                        )
                        .clickable {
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
                                        set(Calendar.MILLISECOND, 0)
                                    }

                                    selectedDate = chosen.timeInMillis
                                },
                                calendar.get(Calendar.YEAR),
                                calendar.get(Calendar.MONTH),
                                calendar.get(Calendar.DAY_OF_MONTH)
                            ).apply {
                                datePicker.maxDate = System.currentTimeMillis()
                            }.show()
                        }
                        .padding(horizontal = 9.dp),
                    verticalArrangement = Arrangement.Center
                ) {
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

                Row(
                    modifier = Modifier
                        .weight(1.15f)
                        .fillMaxHeight()
                        .clip(RoundedCornerShape(17.dp))
                        .background(Color(0xFF101A32))
                        .border(
                            1.dp,
                            Color(0xFF167BEB),
                            RoundedCornerShape(17.dp)
                        )
                        .padding(4.dp),
                    horizontalArrangement = Arrangement.spacedBy(3.dp),
                    verticalAlignment = Alignment.CenterVertically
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
                                    if (period == item) {
                                        Color(0xFF00BDEB)
                                    } else {
                                        Color.Transparent
                                    }
                                )
                                .clickable {
                                    period = item
                                },
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                label,
                                color = if (period == item) {
                                    Color.Black
                                } else {
                                    Color.White
                                },
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }
            }

            Spacer(Modifier.height(8.dp))

            // Total usage summary
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(57.dp)
                    .clip(RoundedCornerShape(17.dp))
                    .background(Color(0xFF0D1930))
                    .border(
                        1.dp,
                        Color(0xFF00AFFF),
                        RoundedCornerShape(17.dp)
                    )
                    .padding(horizontal = 10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    "◷",
                    color = Color(0xFF00BFFF),
                    fontSize = 25.sp,
                    fontWeight = FontWeight.Bold
                )

                Spacer(Modifier.width(8.dp))

                Column(
                    modifier = Modifier.weight(1f)
                ) {
                    Text(
                        "Total Usage",
                        color = Color.LightGray,
                        fontSize = 10.sp
                    )

                    Text(
                        usageDuration(totalDuration),
                        color = Color.White,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Bold
                    )
                }

                Box(
                    modifier = Modifier
                        .width(1.dp)
                        .height(33.dp)
                        .background(Color.LightGray)
                )

                Spacer(Modifier.width(10.dp))

                Text(
                    "▦",
                    color = Color(0xFF00BFFF),
                    fontSize = 24.sp
                )

                Spacer(Modifier.width(6.dp))

                Column(
                    modifier = Modifier.width(65.dp)
                ) {
                    Text(
                        "Apps",
                        color = Color.LightGray,
                        fontSize = 10.sp
                    )

                    Text(
                        "$usedAppsCount",
                        color = Color.White,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }

            Spacer(Modifier.height(9.dp))

            if (loading) {
                Text(
                    "Updating usage...",
                    color = accent,
                    fontSize = 11.sp
                )
            }

            // Only 8 most-used apps on overview
            LazyColumn(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(7.dp),
                contentPadding = PaddingValues(bottom = 5.dp)
            ) {
                items(
                    topApps.chunked(2),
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

                item {
                    Spacer(Modifier.height(1.dp))

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(43.dp)
                            .clip(RoundedCornerShape(14.dp))
                            .background(Color(0xFF0D1930))
                            .border(
                                1.dp,
                                Color(0xFF168BFF),
                                RoundedCornerShape(14.dp)
                            )
                            .clickable {
                                showAllApps = true
                            },
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            "▦   View All Apps  ▼",
                            color = Color.White,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }

                    Spacer(Modifier.height(7.dp))

                    UsageInfoCard(
                        title = "Auto Save: Enabled",
                        subtitle = "Reports are saved on this phone automatically",
                        color = Color(0xFF00E676),
                        symbol = "✓"
                    )

                    Spacer(Modifier.height(7.dp))

                    UsageInfoCard(
                        title = "Usage Report Note",
                        subtitle = "Android recorded foreground activity is used. Data availability depends on your device.",
                        color = Color(0xFF00BFFF),
                        symbol = "ⓘ"
                    )

                    Spacer(Modifier.height(5.dp))
                }
            }
        }
    }
}
