package com.smartfocusai.app

import android.Manifest
import android.app.AlarmManager
import android.app.AppOpsManager
import android.app.PendingIntent
import android.app.usage.UsageEvents
import android.app.usage.UsageStatsManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Build
import android.os.Bundle
import android.os.Process
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.snapshots.SnapshotStateList
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

data class InstalledApp(
    val name: String,
    val packageName: String
)

data class RoutineTask(
    val section: String,
    val title: String,
    val done: Boolean = false
)

data class UsageSession(
    val appName: String,
    val packageName: String,
    val startTime: Long,
    val endTime: Long,
    val ongoing: Boolean
)

data class AppUsageSummary(
    val appName: String,
    val packageName: String,
    val totalDuration: Long,
    val sessions: List<UsageSession>
)

object FocusSchedulePrefs {
    const val PREFS = "smart_focus_preferences"
    const val HOUR = "schedule_hour"
    const val MINUTE = "schedule_minute"
    const val DURATION = "schedule_duration"
    const val ENABLED = "schedule_enabled"
}

private val accentOptions = listOf(
    "Blue" to Color(0xFF448AFF),
    "Purple" to Color(0xFFBB86FC),
    "Green" to Color(0xFF00D6A0),
    "Orange" to Color(0xFFFFA726),
    "Pink" to Color(0xFFFF5C9A),
    "Cyan" to Color(0xFF00BCD4)
)

private val restrictedPackages = setOf(
    "com.instagram.android",
    "com.facebook.katana",
    "com.facebook.lite",
    "com.google.android.youtube"
)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        if (
            Build.VERSION.SDK_INT >= 33 &&
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)
                != PackageManager.PERMISSION_GRANTED
        ) {
            requestPermissions(
                arrayOf(Manifest.permission.POST_NOTIFICATIONS),
                200
            )
        }

        setContent {
            SmartFocusApp()
        }
    }
}

@Composable
fun SmartFocusApp() {
    val context = LocalContext.current

    val prefs = remember {
        context.getSharedPreferences(
            FocusSchedulePrefs.PREFS,
            Context.MODE_PRIVATE
        )
    }

    var showSplash by remember { mutableStateOf(true) }
    var selectedPage by remember { mutableStateOf("Focus Timer") }
    var selectedAccent by remember {
        mutableIntStateOf(prefs.getInt("accent", 0).coerceIn(0, 5))
    }

    var showThemeDialog by remember { mutableStateOf(false) }
    var showAppPicker by remember { mutableStateOf(false) }
    var selectedSlot by remember { mutableIntStateOf(0) }

    val accent = accentOptions[selectedAccent].second

    val slots = remember {
        List(6) { index ->
            mutableStateListOf<String>().apply {
                val savedApps = prefs.getStringSet(
                    "slot_$index",
                    emptySet()
                ) ?: emptySet()

                savedApps.sorted().firstOrNull()?.let {
                    add(it)
                }
            }
        }
    }

    val installedApps = remember {
        mutableStateListOf<InstalledApp>()
    }

    val tasks = remember {
        mutableStateListOf<RoutineTask>().apply {
            try {
                val array = JSONArray(
                    prefs.getString("routine_tasks", "[]")
                )

                for (i in 0 until array.length()) {
                    val item = array.getJSONObject(i)

                    add(
                        RoutineTask(
                            item.getString("section"),
                            item.getString("title"),
                            item.optBoolean("done", false)
                        )
                    )
                }
            } catch (_: Exception) {
            }
        }
    }

    var taskText by remember { mutableStateOf("") }
    var selectedSection by remember { mutableStateOf("Morning") }

    var scheduleHour by remember {
        mutableStateOf(
            prefs.getInt(FocusSchedulePrefs.HOUR, 8).toString()
        )
    }

    var scheduleMinute by remember {
        mutableStateOf(
            prefs.getInt(FocusSchedulePrefs.MINUTE, 0)
                .toString().padStart(2, '0')
        )
    }

    var scheduleDuration by remember {
        mutableIntStateOf(
            prefs.getInt(FocusSchedulePrefs.DURATION, 25)
        )
    }

    var scheduleEnabled by remember {
        mutableStateOf(
            prefs.getBoolean(FocusSchedulePrefs.ENABLED, false)
        )
    }

    val slotSnapshot = slots.map { it.toList() }

    LaunchedEffect(slotSnapshot) {
        slots.forEachIndexed { index, apps ->
            prefs.edit()
                .putStringSet("slot_$index", apps.toSet())
                .apply()
        }
    }

    val taskSnapshot = tasks.toList()

    LaunchedEffect(taskSnapshot) {
        val array = JSONArray()

        tasks.forEach { task ->
            val item = JSONObject()
            item.put("section", task.section)
            item.put("title", task.title)
            item.put("done", task.done)
            array.put(item)
        }

        prefs.edit()
            .putString("routine_tasks", array.toString())
            .apply()
    }

    LaunchedEffect(selectedAccent) {
        prefs.edit().putInt("accent", selectedAccent).apply()
    }

    LaunchedEffect(Unit) {
        delay(2500)
        showSplash = false
    }

    LaunchedEffect(Unit) {
        val pm = context.packageManager

        try {
            val apps = pm.getInstalledApplications(
                PackageManager.GET_META_DATA
            )

            installedApps.clear()

            apps.forEach { app ->
                val packageName = app.packageName

                if (
                    packageName != context.packageName &&
                    packageName !in restrictedPackages &&
                    pm.getLaunchIntentForPackage(packageName) != null
                ) {
                    installedApps.add(
                        InstalledApp(
                            pm.getApplicationLabel(app).toString(),
                            packageName
                        )
                    )
                }
            }

            installedApps.sortBy { it.name.lowercase() }
        } catch (_: Exception) {
        }
    }

    val darkColors = darkColorScheme(
        primary = accent,
        onPrimary = Color.Black,
        secondary = accent,
        background = Color(0xFF080A0F),
        onBackground = Color.White,
        surface = Color(0xFF151922),
        onSurface = Color.White
    )

    MaterialTheme(colorScheme = darkColors) {

        if (showSplash) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black),
                contentAlignment = Alignment.Center
            ) {
                SplashWelcomeBranding()
            }
        } else {
            Surface(
                modifier = Modifier.fillMaxSize(),
                color = Color(0xFF080A0F)
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = 15.dp, vertical = 12.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column {
                            Text(
                                "SMART FOCUS AI",
                                color = accent,
                                fontSize = 20.sp,
                                fontWeight = FontWeight.Bold
                            )

                            Text(
                                "Stay focused. Stay productive.",
                                color = Color.LightGray,
                                fontSize = 11.sp
                            )
                        }

                        TextButton(
                            onClick = { showThemeDialog = true }
                        ) {
                            Text(
                                "● Theme",
                                color = accent,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }

                    Spacer(Modifier.height(12.dp))

                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth()
                    ) {
                        when (selectedPage) {
                            "Focus Timer" -> {
                                FocusTimerPage(
                                    slots = slots,
                                    installedApps = installedApps,
                                    accent = accent,
                                    onSlotClick = {
                                        selectedSlot = it
                                        showAppPicker = true
                                    },
                                    onOpenSlot = { index ->
                                        val packageName =
                                            slots[index].firstOrNull()

                                        val launchIntent =
                                            packageName?.let {
                                                context.packageManager
                                                    .getLaunchIntentForPackage(it)
                                            }

                                        if (launchIntent != null) {
                                            context.startActivity(launchIntent)
                                        }
                                    }
                                )
                            }

                            "Daily Routine" -> {
                                DailyRoutinePage(
                                    tasks = tasks,
                                    taskText = taskText,
                                    selectedSection = selectedSection,
                                    accent = accent,
                                    scheduleHour = scheduleHour,
                                    scheduleMinute = scheduleMinute,
                                    scheduleDuration = scheduleDuration,
                                    scheduleEnabled = scheduleEnabled,
                                    onTaskTextChange = {
                                        taskText = it
                                    },
                                    onSectionChange = {
                                        selectedSection = it
                                    },
                                    onAddTask = {
                                        if (taskText.isNotBlank()) {
                                            tasks.add(
                                                RoutineTask(
                                                    selectedSection,
                                                    taskText.trim()
                                                )
                                            )
                                            taskText = ""
                                        }
                                    },
                                    onTaskChange = { index, checked ->
                                        tasks[index] =
                                            tasks[index].copy(done = checked)
                                    },
                                    onDeleteTask = {
                                        tasks.removeAt(it)
                                    },
                                    onHourChange = {
                                        scheduleHour =
                                            it.filter { c -> c.isDigit() }.take(2)
                                    },
                                    onMinuteChange = {
                                        scheduleMinute =
                                            it.filter { c -> c.isDigit() }.take(2)
                                    },
                                    onDurationChange = {
                                        scheduleDuration = it
                                    },
                                    onSchedule = {
                                        val hour = scheduleHour.toIntOrNull()
                                        val minute = scheduleMinute.toIntOrNull()

                                        if (
                                            hour != null && hour in 0..23 &&
                                            minute != null && minute in 0..59
                                        ) {
                                            prefs.edit()
                                                .putInt(FocusSchedulePrefs.HOUR, hour)
                                                .putInt(FocusSchedulePrefs.MINUTE, minute)
                                                .putInt(FocusSchedulePrefs.DURATION, scheduleDuration)
                                                .putBoolean(FocusSchedulePrefs.ENABLED, true)
                                                .apply()

                                            scheduleEnabled = true

                                            scheduleDailyNotification(
                                                context,
                                                hour,
                                                minute
                                            )
                                        }
                                    },
                                    onCancelSchedule = {
                                        cancelDailyNotification(context)
                                        scheduleEnabled = false

                                        prefs.edit()
                                            .putBoolean(
                                                FocusSchedulePrefs.ENABLED,
                                                false
                                            )
                                            .apply()
                                    }
                                )
                            }

                            "AI Tutor" -> {
                                AiTutorPage(accent)
                            }

                            "App Usage" -> {
                                UsageReportPage(accent)
                            }
                        }
                    }

                    Spacer(Modifier.height(10.dp))

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(
                                Color(0xFF151922),
                                RoundedCornerShape(25.dp)
                            )
                            .padding(vertical = 9.dp),
                        horizontalArrangement = Arrangement.SpaceEvenly,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        NavigationCircle("AI", "AI Tutor", selectedPage, accent) {
                            selectedPage = "AI Tutor"
                        }

                        NavigationCircle("⌛", "Focus", selectedPage, accent) {
                            selectedPage = "Focus Timer"
                        }

                        NavigationCircle("✓", "Routine", selectedPage, accent) {
                            selectedPage = "Daily Routine"
                        }

                        NavigationCircle("▣", "Usage", selectedPage, accent) {
                            selectedPage = "App Usage"
                        }
                    }
                }
            }
        }

        if (showThemeDialog) {
            AlertDialog(
                onDismissRequest = { showThemeDialog = false },
                containerColor = Color(0xFF151922),
                title = {
                    Text("Choose Theme Colour", color = Color.White)
                },
                text = {
                    Column {
                        accentOptions.forEachIndexed { index, option ->
                            TextButton(
                                onClick = {
                                    selectedAccent = index
                                    showThemeDialog = false
                                }
                            ) {
                                Text(
                                    "●  ${option.first}",
                                    color = option.second,
                                    fontSize = 17.sp
                                )

                                if (selectedAccent == index) {
                                    Text("  ✓", color = Color.White)
                                }
                            }
                        }
                    }
                },
                confirmButton = {
                    TextButton(
                        onClick = { showThemeDialog = false }
                    ) {
                        Text("Close", color = accent)
                    }
                }
            )
        }

        if (showAppPicker) {
            AlertDialog(
                onDismissRequest = { showAppPicker = false },
                containerColor = Color(0xFF151922),
                title = {
                    Text(
                        "Slot ${selectedSlot + 1}",
                        color = Color.White
                    )
                },
                text = {
                    Column {
                        if (slots[selectedSlot].isNotEmpty()) {
                            Text(
                                "Is slot mein pehle se ek app hai. Nayi app add karne se pehle purani app remove karo.",
                                color = Color.LightGray,
                                fontSize = 13.sp
                            )

                            Spacer(Modifier.height(12.dp))

                            Button(
                                onClick = {
                                    slots[selectedSlot].clear()
                                },
                                modifier = Modifier.fillMaxWidth(),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = Color(0xFFB83232),
                                    contentColor = Color.White
                                )
                            ) {
                                Text("REMOVE CURRENT APP")
                            }
                        } else {
                            Text(
                                "Choose one app for this slot.",
                                color = Color.LightGray,
                                fontSize = 12.sp
                            )

                            Spacer(Modifier.height(8.dp))

                            if (installedApps.isEmpty()) {
                                Text(
                                    "Apps load nahi hui hain. Thodi der baad dobara kholo.",
                                    color = Color.White
                                )
                            }

                            LazyColumn(
                                modifier = Modifier.heightIn(max = 400.dp)
                            ) {
                                items(
                                    installedApps,
                                    key = { it.packageName }
                                ) { app ->
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(vertical = 3.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        RadioButton(
                                            selected = false,
                                            onClick = {
                                                if (slots[selectedSlot].isEmpty()) {
                                                    slots[selectedSlot].add(app.packageName)
                                                    showAppPicker = false
                                                }
                                            },
                                            colors = RadioButtonDefaults.colors(
                                                selectedColor = accent,
                                                unselectedColor = Color.LightGray
                                            )
                                        )

                                        Text(
                                            app.name,
                                            color = Color.White
                                        )
                                    }
                                }
                            }
                        }
                    }
                },
                confirmButton = {
                    TextButton(
                        onClick = { showAppPicker = false }
                    ) {
                        Text("Close", color = accent)
                    }
                }
            )
        }
    }
}

fun scheduleDailyNotification(
    context: Context,
    hour: Int,
    minute: Int
) {
    val alarmManager = context.getSystemService(
        Context.ALARM_SERVICE
    ) as AlarmManager

    val intent = Intent(context, TimerNotificationReceiver::class.java)

    val pendingIntent = PendingIntent.getBroadcast(
        context,
        1001,
        intent,
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
    )

    val calendar = Calendar.getInstance().apply {
        set(Calendar.HOUR_OF_DAY, hour)
        set(Calendar.MINUTE, minute)
        set(Calendar.SECOND, 0)
        set(Calendar.MILLISECOND, 0)

        if (timeInMillis <= System.currentTimeMillis()) {
            add(Calendar.DAY_OF_YEAR, 1)
        }
    }

    alarmManager.setAndAllowWhileIdle(
        AlarmManager.RTC_WAKEUP,
        calendar.timeInMillis,
        pendingIntent
    )
}

fun cancelDailyNotification(context: Context) {
    val alarmManager = context.getSystemService(
        Context.ALARM_SERVICE
    ) as AlarmManager

    val intent = Intent(context, TimerNotificationReceiver::class.java)

    val pendingIntent = PendingIntent.getBroadcast(
        context,
        1001,
        intent,
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
    )

    alarmManager.cancel(pendingIntent)
}

@Composable
fun SplashWelcomeBranding() {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Image(
            painter = painterResource(id = R.drawable.smart_focus_logo),
            contentDescription = "Smart Focus AI Logo",
            modifier = Modifier.size(250.dp),
            contentScale = ContentScale.Fit
        )

        Spacer(Modifier.height(24.dp))

        Text(
            "WELCOME",
            color = Color.White,
            fontSize = 34.sp,
            fontWeight = FontWeight.ExtraBold,
            letterSpacing = 3.sp
        )

        Spacer(Modifier.height(12.dp))

        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center
        ) {
            Text("❤️", fontSize = 14.sp)
            Spacer(Modifier.width(5.dp))

            Text(
                "made with love by Siddharth",
                color = Color.White,
                fontSize = 14.sp,
                fontWeight = FontWeight.Medium
            )

            Spacer(Modifier.width(5.dp))
            Text("❤️", fontSize = 14.sp)
        }
    }
}

@Composable
fun WelcomeBranding() {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(
            "WELCOME",
            color = Color(0xFF2196F3),
            fontSize = 32.sp,
            fontWeight = FontWeight.ExtraBold,
            letterSpacing = 2.sp
        )

        Spacer(Modifier.height(2.dp))

        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center
        ) {
            Text("❤️", fontSize = 13.sp)
            Spacer(Modifier.width(4.dp))

            Text(
                "made with love by",
                color = Color.White,
                fontSize = 12.sp
            )

            Spacer(Modifier.width(4.dp))

            Text(
                "Siddharth",
                color = Color(0xFF2196F3),
                fontSize = 12.sp,
                fontWeight = FontWeight.Bold
            )

            Spacer(Modifier.width(4.dp))
            Text("❤️", fontSize = 13.sp)
        }
    }
}

@Composable
fun NavigationCircle(
    symbol: String,
    label: String,
    selectedPage: String,
    accent: Color,
    onClick: () -> Unit
) {
    val isSelected = when (label) {
        "Focus" -> selectedPage == "Focus Timer"
        "Routine" -> selectedPage == "Daily Routine"
        else -> selectedPage == label
    }

    Column(
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Button(
            onClick = onClick,
            modifier = Modifier.size(49.dp),
            shape = CircleShape,
            contentPadding = PaddingValues(0.dp),
            colors = ButtonDefaults.buttonColors(
                containerColor = if (isSelected) accent else Color(0xFF29303D),
                contentColor = if (isSelected) Color.Black else Color.White
            )
        ) {
            Text(
                symbol,
                fontSize = 18.sp,
                fontWeight = FontWeight.Bold
            )
        }

        Spacer(Modifier.height(4.dp))

        Text(
            label,
            color = if (isSelected) accent else Color.LightGray,
            fontSize = 10.sp
        )
    }
}

@Composable
fun FocusTimerPage(
    slots: List<SnapshotStateList<String>>,
    installedApps: List<InstalledApp>,
    accent: Color,
    onSlotClick: (Int) -> Unit,
    onOpenSlot: (Int) -> Unit
) {
    val context = LocalContext.current
    val timerOptions = listOf(1, 2, 5, 15, 30, 45, 60, 120)

    val timerPrefs = remember {
        context.getSharedPreferences(
            FocusTimerService.PREFS,
            Context.MODE_PRIVATE
        )
    }

    val savedRunning = timerPrefs.getBoolean(
        FocusTimerService.RUNNING,
        false
    )

    val savedEnd = timerPrefs.getLong(
        FocusTimerService.END_TIME,
        0L
    )

    var remainingSeconds by remember {
        mutableIntStateOf(
            if (savedRunning && savedEnd > System.currentTimeMillis()) {
                ((savedEnd - System.currentTimeMillis()) / 1000L)
                    .toInt().coerceAtLeast(0)
            } else {
                60
            }
        )
    }

    var selectedMinutes by remember { mutableIntStateOf(1) }
    var isRunning by remember {
        mutableStateOf(
            savedRunning && savedEnd > System.currentTimeMillis()
        )
    }

    var completed by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        while (true) {
            val running = timerPrefs.getBoolean(
                FocusTimerService.RUNNING,
                false
            )

            val endTime = timerPrefs.getLong(
                FocusTimerService.END_TIME,
                0L
            )

            if (running && endTime > 0L) {
                remainingSeconds =
                    ((endTime - System.currentTimeMillis()) / 1000L)
                        .toInt().coerceAtLeast(0)

                isRunning = remainingSeconds > 0
                completed = false
            } else {
                isRunning = false
                if (remainingSeconds == 0) {
                    completed = true
                }
            }

            delay(500)
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState()),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        WelcomeBranding()

        Spacer(Modifier.height(12.dp))

        Text(
            "FOCUS TIMER",
            color = Color.White,
            fontSize = 23.sp,
            fontWeight = FontWeight.Bold
        )

        Spacer(Modifier.height(12.dp))

        Box(
            modifier = Modifier
                .size(180.dp)
                .background(Color(0xFF151922), CircleShape),
            contentAlignment = Alignment.Center
        ) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text(
                    String.format(
                        "%02d:%02d",
                        remainingSeconds / 60,
                        remainingSeconds % 60
                    ),
                    color = accent,
                    fontSize = 38.sp,
                    fontWeight = FontWeight.Bold
                )

                Text(
                    "FOCUS TIME",
                    color = Color.White,
                    fontSize = 11.sp
                )
            }
        }

        Spacer(Modifier.height(12.dp))

        Text(
            when {
                completed -> "Focus session complete!"
                isRunning -> "Stay focused"
                else -> "Choose your focus time"
            },
            color = Color.LightGray
        )

        Spacer(Modifier.height(8.dp))

        timerOptions.chunked(4).forEach { rowOptions ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceEvenly
            ) {
                rowOptions.forEach { minutes ->
                    val selected = selectedMinutes == minutes

                    TextButton(
                        onClick = {
                            if (!isRunning) {
                                selectedMinutes = minutes
                                remainingSeconds = minutes * 60
                                completed = false
                            }
                        },
                        enabled = !isRunning,
                        contentPadding = PaddingValues(horizontal = 5.dp)
                    ) {
                        Text(
                            if (selected) "✓ ${minutes}m"
                            else "${minutes}m",
                            color = if (selected) accent else Color.LightGray,
                            fontSize = 13.sp,
                            fontWeight = if (selected) {
                                FontWeight.Bold
                            } else {
                                FontWeight.Normal
                            }
                        )
                    }
                }
            }
        }

        Spacer(Modifier.height(5.dp))

        Button(
            onClick = {
                if (!isRunning && remainingSeconds > 0) {
                    FocusTimerService.start(
                        context,
                        remainingSeconds
                    )
                    isRunning = true
                    completed = false
                }
            },
            enabled = !isRunning && remainingSeconds > 0,
            colors = ButtonDefaults.buttonColors(
                containerColor = accent,
                contentColor = Color.Black
            )
        ) {
            Text("START FOCUS", fontWeight = FontWeight.Bold)
        }

        if (isRunning) {
            Spacer(Modifier.height(8.dp))

            OutlinedButton(
                onClick = {
                    FocusTimerService.addTime(context, 600)
                },
                colors = ButtonDefaults.outlinedButtonColors(
                    contentColor = accent
                )
            ) {
                Text(
                    "＋ 10 MINUTES",
                    fontWeight = FontWeight.Bold
                )
            }
        }

        Spacer(Modifier.height(15.dp))

        Text(
            "YOUR 6 APP SLOTS",
            color = Color.White,
            fontSize = 18.sp,
            fontWeight = FontWeight.Bold
        )

        Spacer(Modifier.height(8.dp))

        for (row in 0..2) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                for (column in 0..1) {
                    val index = row * 2 + column
                    val packageName = slots[index].firstOrNull()
                    val app = installedApps.firstOrNull {
                        it.packageName == packageName
                    }

                    OutlinedButton(
                        onClick = {
                            if (packageName == null) {
                                onSlotClick(index)
                            } else {
                                onOpenSlot(index)
                            }
                        },
                        modifier = Modifier
                            .weight(1f)
                            .height(88.dp),
                        shape = RoundedCornerShape(17.dp),
                        colors = ButtonDefaults.outlinedButtonColors(
                            contentColor = Color.White
                        )
                    ) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            if (app != null) {
                                val iconBitmap = remember(app.packageName) {
                                    try {
                                        val drawable = context.packageManager
                                            .getApplicationIcon(app.packageName)

                                        val width =
                                            drawable.intrinsicWidth.coerceAtLeast(1)

                                        val height =
                                            drawable.intrinsicHeight.coerceAtLeast(1)

                                        val bitmap = Bitmap.createBitmap(
                                            width,
                                            height,
                                            Bitmap.Config.ARGB_8888
                                        )

                                        val canvas = Canvas(bitmap)
                                        drawable.setBounds(0, 0, width, height)
                                        drawable.draw(canvas)
                                        bitmap.asImageBitmap()
                                    } catch (_: Exception) {
                                        null
                                    }
                                }

                                if (iconBitmap != null) {
                                    Image(
                                        bitmap = iconBitmap,
                                        contentDescription = app.name,
                                        modifier = Modifier.size(30.dp)
                                    )
                                }

                                Text(
                                    app.name,
                                    color = Color.White,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1
                                )
                            } else {
                                Text(
                                    "＋",
                                    color = accent,
                                    fontSize = 25.sp
                                )

                                Text(
                                    "EMPTY SLOT",
                                    color = Color.LightGray,
                                    fontSize = 10.sp
                                )
                            }
                        }
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                for (column in 0..1) {
                    val index = row * 2 + column
                    val hasApp = slots[index].isNotEmpty()

                    TextButton(
                        onClick = {
                            onSlotClick(index)
                        },
                        modifier = Modifier.weight(1f)
                    ) {
                        Text(
                            if (hasApp) "Remove / Change" else "Add App",
                            color = accent,
                            fontSize = 11.sp
                        )
                    }
                }
            }

            Spacer(Modifier.height(3.dp))
        }

        Text(
            "Ek slot = ek app",
            color = Color.LightGray,
            fontSize = 11.sp
        )
    }
}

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

/*
 * Reads Android Usage Events.
 * The query starts one day before midnight so an app that was already
 * in the foreground at midnight can still be counted from midnight.
 */
fun loadTodayUsage(context: Context): List<UsageSession> {
    if (!hasUsageAccess(context)) return emptyList()

    val calendar = Calendar.getInstance().apply {
        set(Calendar.HOUR_OF_DAY, 0)
        set(Calendar.MINUTE, 0)
        set(Calendar.SECOND, 0)
        set(Calendar.MILLISECOND, 0)
    }

    val startOfDay = calendar.timeInMillis
    val now = System.currentTimeMillis()
    val queryStart = (startOfDay - 24L * 60L * 60L * 1000L)
        .coerceAtLeast(0L)

    val manager = context.getSystemService(
        Context.USAGE_STATS_SERVICE
    ) as UsageStatsManager

    val events = try {
        manager.queryEvents(queryStart, now)
    } catch (_: Exception) {
        return emptyList()
    }

    val result = mutableListOf<UsageSession>()

    var activePackage: String? = null
    var activeStart = 0L

    // Tracks resumed activities belonging to each package.
    val activeActivities = mutableMapOf<String, MutableSet<String>>()

    fun addSession(
        packageName: String,
        start: Long,
        end: Long,
        ongoing: Boolean
    ) {
        val clippedStart = maxOf(start, startOfDay)
        val clippedEnd = minOf(end, now)

        if (clippedEnd <= clippedStart) return
        if (packageName == context.packageName) return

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

        result.add(
            UsageSession(
                appName = appName,
                packageName = packageName,
                startTime = clippedStart,
                endTime = clippedEnd,
                ongoing = ongoing
            )
        )
    }

    fun closeActiveSession(
        timestamp: Long,
        ongoing: Boolean = false
    ) {
        val packageName = activePackage ?: return

        if (activeStart > 0L) {
            addSession(
                packageName,
                activeStart,
                timestamp,
                ongoing
            )
        }

        activeActivities[packageName]?.clear()
        activePackage = null
        activeStart = 0L
    }

    val event = UsageEvents.Event()

    while (events.hasNextEvent()) {
        events.getNextEvent(event)

        val packageName = event.packageName ?: continue
        val timestamp = event.timeStamp

        if (timestamp > now) continue

        val isForeground = if (
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q
        ) {
            event.eventType == UsageEvents.Event.ACTIVITY_RESUMED ||
                event.eventType == UsageEvents.Event.MOVE_TO_FOREGROUND
        } else {
            event.eventType == UsageEvents.Event.MOVE_TO_FOREGROUND
        }

        val isBackground = if (
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q
        ) {
            event.eventType == UsageEvents.Event.ACTIVITY_PAUSED ||
                event.eventType == UsageEvents.Event.MOVE_TO_BACKGROUND
        } else {
            event.eventType == UsageEvents.Event.MOVE_TO_BACKGROUND
        }

        if (isForeground) {
            if (activePackage != null && activePackage != packageName) {
                closeActiveSession(timestamp)
            }

            if (activePackage != packageName) {
                activePackage = packageName
                activeStart = timestamp
            }

            if (
                Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q &&
                event.eventType == UsageEvents.Event.ACTIVITY_RESUMED
            ) {
                val activityName = event.className ?: packageName

                activeActivities
                    .getOrPut(packageName) { mutableSetOf() }
                    .add(activityName)
            } else {
                activeActivities
                    .getOrPut(packageName) { mutableSetOf() }
                    .add(packageName)
            }
        }

        if (isBackground) {
            if (
                Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q &&
                event.eventType == UsageEvents.Event.ACTIVITY_PAUSED
            ) {
                val activityName = event.className ?: packageName

                activeActivities[packageName]?.remove(activityName)

                if (
                    activePackage == packageName &&
                    activeActivities[packageName].isNullOrEmpty()
                ) {
                    closeActiveSession(timestamp)
                }
            } else {
                if (activePackage == packageName) {
                    closeActiveSession(timestamp)
                }

                activeActivities[packageName]?.clear()
            }
        }
    }

    if (activePackage != null && activeStart > 0L) {
        closeActiveSession(now, ongoing = true)
    }

    return result
        .distinctBy {
            "${it.packageName}_${it.startTime}_${it.endTime}"
        }
        .sortedByDescending { it.startTime }
}

fun formatUsageTime(time: Long): String {
    return SimpleDateFormat(
        "dd MMM, hh:mm:ss a",
        Locale.getDefault()
    ).format(Date(time))
}

fun formatDuration(milliseconds: Long): String {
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
fun UsageReportPage(accent: Color) {
    val context = LocalContext.current

    val sessions = remember {
        mutableStateListOf<UsageSession>()
    }

    var accessGranted by remember {
        mutableStateOf(hasUsageAccess(context))
    }

    var loading by remember {
        mutableStateOf(false)
    }

    var selectedPackage by remember {
        mutableStateOf<String?>(null)
    }

    fun refreshReport() {
        accessGranted = hasUsageAccess(context)

        if (accessGranted) {
            loading = true
            sessions.clear()
            sessions.addAll(loadTodayUsage(context))
            loading = false
        }
    }

    LaunchedEffect(Unit) {
        refreshReport()
    }

    val appSummaries = sessions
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

    val selectedApp = appSummaries.firstOrNull {
        it.packageName == selectedPackage
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(bottom = 5.dp)
    ) {
        WelcomeBranding()

        Spacer(Modifier.height(12.dp))

        if (selectedPackage == null || selectedApp == null) {

            Text(
                "APP USAGE & TRACING",
                color = accent,
                fontSize = 22.sp,
                fontWeight = FontWeight.Bold
            )

            Text(
                "Today's app activity report",
                color = Color.White,
                fontSize = 12.sp
            )

        } else {

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                TextButton(
                    onClick = {
                        selectedPackage = null
                    }
                ) {
                    Text(
                        "‹ BACK",
                        color = accent,
                        fontWeight = FontWeight.Bold
                    )
                }

                Text(
                    selectedApp.appName,
                    color = accent,
                    fontSize = 20.sp,
                    fontWeight = FontWeight.Bold
                )
            }

            Text(
                "APP USAGE DETAILS",
                color = Color.White,
                fontSize = 12.sp,
                fontWeight = FontWeight.Bold
            )
        }

        Spacer(Modifier.height(12.dp))

        if (!accessGranted) {
            Text(
                "Usage Access permission is required to read app activity.",
                color = Color.LightGray,
                fontSize = 13.sp
            )

            Spacer(Modifier.height(10.dp))

            Button(
                onClick = {
                    try {
                        context.startActivity(
                            Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS)
                        )
                    } catch (_: Exception) {
                    }
                },
                modifier = Modifier.fillMaxWidth(),
                colors = ButtonDefaults.buttonColors(
                    containerColor = accent,
                    contentColor = Color.Black
                )
            ) {
                Text("ENABLE USAGE ACCESS")
            }

            Text(
                "Settings mein Smart Focus AI ko Usage Access allow karo. Phir app par wapas aakar Refresh dabao.",
                color = Color.LightGray,
                fontSize = 12.sp
            )

        } else {

            Button(
                onClick = { refreshReport() },
                modifier = Modifier.fillMaxWidth(),
                colors = ButtonDefaults.buttonColors(
                    containerColor = accent,
                    contentColor = Color.Black
                )
            ) {
                Text(
                    if (loading) "LOADING..." else "↻ REFRESH REPORT"
                )
            }

            Spacer(Modifier.height(8.dp))

            if (selectedPackage == null || selectedApp == null) {

                Text(
                    "Apps used: ${appSummaries.size}",
                    color = accent,
                    fontWeight = FontWeight.Bold
                )

                if (appSummaries.isEmpty()) {
                    Text(
                        "No app activity found today. Open some apps and refresh the report.",
                        color = Color.White,
                        fontSize = 13.sp
                    )
                }

                LazyColumn(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(9.dp),
                    contentPadding = PaddingValues(bottom = 8.dp)
                ) {
                    items(
                        appSummaries,
                        key = { it.packageName }
                    ) { app ->

                        val iconBitmap = remember(app.packageName) {
                            try {
                                val drawable = context.packageManager
                                    .getApplicationIcon(app.packageName)

                                val width =
                                    drawable.intrinsicWidth.coerceAtLeast(1)

                                val height =
                                    drawable.intrinsicHeight.coerceAtLeast(1)

                                val bitmap = Bitmap.createBitmap(
                                    width,
                                    height,
                                    Bitmap.Config.ARGB_8888
                                )

                                val canvas = Canvas(bitmap)
                                drawable.setBounds(0, 0, width, height)
                                drawable.draw(canvas)
                                bitmap.asImageBitmap()
                            } catch (_: Exception) {
                                null
                            }
                        }

                        Surface(
                            onClick = {
                                selectedPackage = app.packageName
                            },
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(18.dp),
                            color = Color(0xFF151922),
                            border = androidx.compose.foundation.BorderStroke(
                                1.dp,
                                Color(0xFF29303D)
                            )
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(13.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {

                                if (iconBitmap != null) {
                                    Image(
                                        bitmap = iconBitmap,
                                        contentDescription = app.appName,
                                        modifier = Modifier.size(46.dp)
                                    )
                                } else {
                                    Box(
                                        modifier = Modifier
                                            .size(46.dp)
                                            .background(
                                                Color(0xFF29303D),
                                                RoundedCornerShape(12.dp)
                                            ),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Text(
                                            app.appName.take(1),
                                            color = Color.White,
                                            fontSize = 20.sp,
                                            fontWeight = FontWeight.Bold
                                        )
                                    }
                                }

                                Spacer(Modifier.width(13.dp))

                                Column(
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Text(
                                        app.appName,
                                        color = accent,
                                        fontSize = 16.sp,
                                        fontWeight = FontWeight.Bold
                                    )

                                    Spacer(Modifier.height(4.dp))

                                    Text(
                                        "Today's Usage: ${
                                            formatDuration(app.totalDuration)
                                        }",
                                        color = Color.White,
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.Bold
                                    )
                                }

                                Text(
                                    "›",
                                    color = accent,
                                    fontSize = 30.sp,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }
                    }
                }

            } else {

                val app = selectedApp

                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(
                            Color(0xFF151922),
                            RoundedCornerShape(17.dp)
                        )
                        .padding(14.dp)
                ) {
                    Text(
                        "Today's Total Usage",
                        color = accent,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold
                    )

                    Text(
                        formatDuration(app.totalDuration),
                        color = Color.White,
                        fontSize = 25.sp,
                        fontWeight = FontWeight.ExtraBold
                    )

                    Spacer(Modifier.height(10.dp))

                    Text(
                        "Total App Opens: ${app.sessions.size}",
                        color = Color.White,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Bold
                    )
                }

                Spacer(Modifier.height(12.dp))

                Text(
                    "USAGE SESSIONS",
                    color = accent,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Bold
                )

                Text(
                    "Each recorded app opening and closing time",
                    color = Color.White,
                    fontSize = 11.sp
                )

                Spacer(Modifier.height(7.dp))

                LazyColumn(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    contentPadding = PaddingValues(bottom = 8.dp)
                ) {
                    items(
                        app.sessions,
                        key = { "${it.packageName}_${it.startTime}" }
                    ) { session ->

                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(
                                    Color(0xFF151922),
                                    RoundedCornerShape(15.dp)
                                )
                                .padding(13.dp)
                        ) {

                            Text(
                                "Session ${app.sessions.indexOf(session) + 1}",
                                color = accent,
                                fontSize = 14.sp,
                                fontWeight = FontWeight.Bold
                            )

                            Spacer(Modifier.height(7.dp))

                            Text(
                                "Opened: ${formatUsageTime(session.startTime)}",
                                color = Color.White,
                                fontSize = 12.sp
                            )

                            Spacer(Modifier.height(4.dp))

                            Text(
                                if (session.ongoing) {
                                    "Closed: Currently running"
                                } else {
                                    "Closed: ${formatUsageTime(session.endTime)}"
                                },
                                color = Color.White,
                                fontSize = 12.sp
                            )

                            Spacer(Modifier.height(4.dp))

                            Text(
                                "Duration: ${
                                    formatDuration(
                                        session.endTime - session.startTime
                                    )
                                }",
                                color = Color.White,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold
                            )

                            if (session.ongoing) {
                                Spacer(Modifier.height(5.dp))

                                Text(
                                    "RUNNING NOW",
                                    color = Color(0xFF00D6A0),
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }
                    }
                }
            }
        }

        Spacer(Modifier.height(5.dp))

        Text(
            "Note: Android Usage Events are used for this report. Some device restrictions may cause missing events. Times represent recorded foreground activity, not guaranteed process shutdown times.",
            color = Color.Gray,
            fontSize = 10.sp
        )
    }
}

@Composable
fun DailyRoutinePage(
    tasks: List<RoutineTask>,
    taskText: String,
    selectedSection: String,
    accent: Color,
    scheduleHour: String,
    scheduleMinute: String,
    scheduleDuration: Int,
    scheduleEnabled: Boolean,
    onTaskTextChange: (String) -> Unit,
    onSectionChange: (String) -> Unit,
    onAddTask: () -> Unit,
    onTaskChange: (Int, Boolean) -> Unit,
    onDeleteTask: (Int) -> Unit,
    onHourChange: (String) -> Unit,
    onMinuteChange: (String) -> Unit,
    onDurationChange: (Int) -> Unit,
    onSchedule: () -> Unit,
    onCancelSchedule: () -> Unit
) {
    Column(
        modifier = Modifier.fillMaxSize()
    ) {
        WelcomeBranding()

        Spacer(Modifier.height(10.dp))

        Text(
            "DAILY ROUTINE",
            color = Color.White,
            fontSize = 23.sp,
            fontWeight = FontWeight.Bold
        )

        Text(
            "Plan your day, one task at a time.",
            color = Color.LightGray,
            fontSize = 12.sp
        )

        Spacer(Modifier.height(8.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            listOf("Morning", "Afternoon", "Evening", "Night").forEach {
                section ->
                TextButton(
                    onClick = { onSectionChange(section) },
                    contentPadding = PaddingValues(horizontal = 2.dp)
                ) {
                    Text(
                        section,
                        color = if (selectedSection == section) {
                            accent
                        } else {
                            Color.LightGray
                        },
                        fontSize = 10.sp
                    )
                }
            }
        }

        OutlinedTextField(
            value = taskText,
            onValueChange = onTaskTextChange,
            modifier = Modifier.fillMaxWidth(),
            label = { Text("Write a new task") },
            singleLine = true,
            colors = OutlinedTextFieldDefaults.colors(
                focusedTextColor = Color.White,
                unfocusedTextColor = Color.White,
                focusedBorderColor = accent,
                unfocusedBorderColor = Color.Gray,
                focusedLabelColor = accent,
                unfocusedLabelColor = Color.LightGray,
                cursorColor = accent
            )
        )

        Spacer(Modifier.height(5.dp))

        Button(
            onClick = onAddTask,
            modifier = Modifier.fillMaxWidth(),
            colors = ButtonDefaults.buttonColors(
                containerColor = accent,
                contentColor = Color.Black
            )
        ) {
            Text("＋ ADD TASK", fontWeight = FontWeight.Bold)
        }

        Spacer(Modifier.height(8.dp))

        Text(
            "DAILY FOCUS TIMER SCHEDULE",
            color = accent,
            fontSize = 14.sp,
            fontWeight = FontWeight.Bold
        )

        Spacer(Modifier.height(5.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            OutlinedTextField(
                value = scheduleHour,
                onValueChange = onHourChange,
                modifier = Modifier.weight(1f),
                label = { Text("Hour 0-23") },
                singleLine = true,
                keyboardOptions = KeyboardOptions(
                    keyboardType = KeyboardType.Number
                )
            )

            Text(":", color = Color.White)

            OutlinedTextField(
                value = scheduleMinute,
                onValueChange = onMinuteChange,
                modifier = Modifier.weight(1f),
                label = { Text("Minute") },
                singleLine = true,
                keyboardOptions = KeyboardOptions(
                    keyboardType = KeyboardType.Number
                )
            )
        }

        Spacer(Modifier.height(5.dp))

        Text(
            "Timer duration",
            color = Color.White,
            fontSize = 12.sp
        )

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceEvenly
        ) {
            listOf(5, 15, 25, 30, 45, 60).forEach { minutes ->
                TextButton(
                    onClick = { onDurationChange(minutes) },
                    contentPadding = PaddingValues(horizontal = 3.dp)
                ) {
                    Text(
                        if (scheduleDuration == minutes) {
                            "✓ $minutes"
                        } else {
                            "$minutes"
                        },
                        color = accent,
                        fontSize = 11.sp
                    )
                }
            }
        }

        Button(
            onClick = onSchedule,
            modifier = Modifier.fillMaxWidth(),
            colors = ButtonDefaults.buttonColors(
                containerColor = accent,
                contentColor = Color.Black
            )
        ) {
            Text(
                if (scheduleEnabled) {
                    "UPDATE DAILY SCHEDULE"
                } else {
                    "SET DAILY SCHEDULE"
                }
            )
        }

        if (scheduleEnabled) {
            Text(
                "Daily reminder is scheduled. Timer will not start automatically.",
                color = Color.LightGray,
                fontSize = 11.sp
            )

            TextButton(onClick = onCancelSchedule) {
                Text("Cancel schedule", color = Color(0xFFFF7777))
            }
        }

        Spacer(Modifier.height(5.dp))

        val sectionTasks = tasks.indices.filter {
            tasks[it].section == selectedSection
        }

        Text(
            "$selectedSection Tasks (${sectionTasks.size})",
            color = Color.White,
            fontWeight = FontWeight.Bold
        )

        if (sectionTasks.isEmpty()) {
            Text(
                "No tasks yet. Add your first task!",
                color = Color.LightGray,
                fontSize = 13.sp
            )
        }

        LazyColumn(
            modifier = Modifier.weight(1f)
        ) {
            items(sectionTasks) { index ->
                val task = tasks[index]

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 4.dp)
                        .background(
                            Color(0xFF151922),
                            RoundedCornerShape(13.dp)
                        )
                        .padding(7.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Checkbox(
                        checked = task.done,
                        onCheckedChange = {
                            onTaskChange(index, it)
                        },
                        colors = CheckboxDefaults.colors(
                            checkedColor = accent
                        )
                    )

                    Text(
                        task.title,
                        modifier = Modifier.weight(1f),
                        color = if (task.done) Color.Gray else Color.White
                    )

                    TextButton(
                        onClick = { onDeleteTask(index) }
                    ) {
                        Text("Delete", color = Color(0xFFFF7777))
                    }
                }
            }
        }
    }
}

@Composable
fun PlaceholderPage(
    title: String,
    message: String,
    accent: Color
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(20.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        WelcomeBranding()

        Spacer(Modifier.height(25.dp))

        Text(
            title,
            color = accent,
            fontSize = 25.sp,
            fontWeight = FontWeight.Bold
        )

        Spacer(Modifier.height(15.dp))

        Text(
            message,
            color = Color.White,
            fontSize = 15.sp
        )
    }
}
