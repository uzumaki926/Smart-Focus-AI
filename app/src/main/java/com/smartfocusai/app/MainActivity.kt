package com.smartfocusai.app

import android.Manifest
import android.app.AlarmManager
import android.app.PendingIntent
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Build
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.util.Calendar

data class InstalledApp(
    val name: String,
    val packageName: String
)

data class RoutineTask(
    val section: String,
    val title: String,
    val done: Boolean = false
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

private fun pageIndex(page: String): Int = when (page) {
    "AI Tutor" -> 0
    "Focus Timer" -> 1
    "Daily Routine" -> 2
    "Slots" -> 3
    else -> 1
}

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

    val isDark = androidx.compose.foundation.isSystemInDarkTheme()

    val background = if (isDark) Color(0xFF080A0F) else Color(0xFFF5F6F8)
    val surface = if (isDark) Color(0xFF151922) else Color.White
    val textColor = if (isDark) Color.White else Color(0xFF171A20)
    val mutedColor = if (isDark) Color.LightGray else Color(0xFF707782)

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
                val saved = prefs.getStringSet(
                    "slot_$index",
                    emptySet()
                ) ?: emptySet()

                saved.sorted().firstOrNull()?.let { add(it) }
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

    LaunchedEffect(slots.map { it.toList() }) {
        slots.forEachIndexed { index, apps ->
            prefs.edit()
                .putStringSet("slot_$index", apps.toSet())
                .apply()
        }
    }

    LaunchedEffect(tasks.toList()) {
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

    // Installed apps are loaded on the IO dispatcher so the UI thread
    // remains free while the app starts.
    LaunchedEffect(Unit) {
        val apps = withContext(Dispatchers.IO) {
            try {
                val pm = context.packageManager
                val installed = pm.getInstalledApplications(
                    PackageManager.GET_META_DATA
                )

                installed.mapNotNull { app ->
                    val packageName = app.packageName

                    if (
                        packageName != context.packageName &&
                        packageName !in restrictedPackages &&
                        pm.getLaunchIntentForPackage(packageName) != null
                    ) {
                        InstalledApp(
                            name = pm.getApplicationLabel(app).toString(),
                            packageName = packageName
                        )
                    } else {
                        null
                    }
                }.sortedBy { it.name.lowercase() }
            } catch (_: Exception) {
                emptyList()
            }
        }

        installedApps.clear()
        installedApps.addAll(apps)
    }

    BackHandler(enabled = selectedPage != "Focus Timer") {
        selectedPage = "Focus Timer"
    }

    val colors = if (isDark) {
        darkColorScheme(
            primary = accent,
            onPrimary = Color.Black,
            secondary = accent,
            background = background,
            onBackground = textColor,
            surface = surface,
            onSurface = textColor
        )
    } else {
        lightColorScheme(
            primary = accent,
            onPrimary = Color.White,
            secondary = accent,
            background = background,
            onBackground = textColor,
            surface = surface,
            onSurface = textColor
        )
    }

    MaterialTheme(colorScheme = colors) {
        if (showSplash) {
            Box(
                Modifier
                    .fillMaxSize()
                    .background(Color.Black),
                contentAlignment = Alignment.Center
            ) {
                SplashWelcomeBranding()
            }
        } else {
            Surface(
                modifier = Modifier.fillMaxSize(),
                color = background
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = 15.dp, vertical = 10.dp)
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
                                fontSize = 19.sp,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                "Stay focused. Stay productive.",
                                color = mutedColor,
                                fontSize = 11.sp
                            )
                        }

                        TextButton(
                            onClick = { showThemeDialog = true }
                        ) {
                            Text("● Theme", color = accent)
                        }
                    }

                    Spacer(Modifier.height(8.dp))

                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth()
                    ) {
                        AnimatedContent(
                            targetState = selectedPage,
                            transitionSpec = {
                                val movingForward =
                                    pageIndex(targetState) > pageIndex(initialState)

                                val slideSpec = tween<IntOffset>(
                                    durationMillis = 280,
                                    easing = FastOutSlowInEasing
                                )

                                val fadeInSpec = tween<Float>(
                                    durationMillis = 200,
                                    easing = FastOutSlowInEasing
                                )

                                val fadeOutSpec = tween<Float>(
                                    durationMillis = 160,
                                    easing = FastOutSlowInEasing
                                )

                                if (movingForward) {
                                    (slideInHorizontally(slideSpec) { fullWidth ->
                                        fullWidth
                                    } + fadeIn(fadeInSpec)) togetherWith
                                        (slideOutHorizontally(slideSpec) { fullWidth ->
                                            -fullWidth / 3
                                        } + fadeOut(fadeOutSpec))
                                } else {
                                    (slideInHorizontally(slideSpec) { fullWidth ->
                                        -fullWidth
                                    } + fadeIn(fadeInSpec)) togetherWith
                                        (slideOutHorizontally(slideSpec) { fullWidth ->
                                            fullWidth / 3
                                        } + fadeOut(fadeOutSpec))
                                }
                            },
                            label = "page_slide"
                        ) { page ->
                            when (page) {
                                "Focus Timer" -> FocusTimerPage(
                                    accent = accent,
                                    background = background,
                                    surface = surface,
                                    textColor = textColor,
                                    mutedColor = mutedColor
                                )

                                "Daily Routine" -> DailyRoutinePage(
                                    tasks = tasks,
                                    taskText = taskText,
                                    selectedSection = selectedSection,
                                    accent = accent,
                                    scheduleHour = scheduleHour,
                                    scheduleMinute = scheduleMinute,
                                    scheduleDuration = scheduleDuration,
                                    scheduleEnabled = scheduleEnabled,
                                    background = background,
                                    surface = surface,
                                    textColor = textColor,
                                    mutedColor = mutedColor,
                                    onTaskTextChange = { taskText = it },
                                    onSectionChange = { selectedSection = it },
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
                                    onDeleteTask = { tasks.removeAt(it) },
                                    onHourChange = {
                                        scheduleHour =
                                            it.filter(Char::isDigit).take(2)
                                    },
                                    onMinuteChange = {
                                        scheduleMinute =
                                            it.filter(Char::isDigit).take(2)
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

                                "AI Tutor" -> AiTutorPage(accent)

                                else -> SlotsPage(
                                    slots = slots,
                                    installedApps = installedApps,
                                    accent = accent,
                                    textColor = textColor,
                                    mutedColor = mutedColor,
                                    surface = surface,
                                    onSlotClick = {
                                        selectedSlot = it
                                        showAppPicker = true
                                    },
                                    onOpenSlot = {
                                        val pkg = slots[it].firstOrNull()
                                        val intent = pkg?.let {
                                            context.packageManager
                                                .getLaunchIntentForPackage(it)
                                        }
                                        if (intent != null) {
                                            context.startActivity(intent)
                                        }
                                    }
                                )
                            }
                        }
                    }

                    Spacer(Modifier.height(7.dp))

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(surface, RoundedCornerShape(22.dp))
                            .border(
                                1.dp,
                                if (isDark) Color(0xFF252B36) else Color(0xFFE5E7EB),
                                RoundedCornerShape(22.dp)
                            )
                            .padding(vertical = 5.dp),
                        horizontalArrangement = Arrangement.SpaceEvenly,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        NavigationCircle(
                            "AI", "AI Tutor", selectedPage, accent,
                            textColor, surface
                        ) { selectedPage = "AI Tutor" }

                        NavigationCircle(
                            "⌛", "Focus", selectedPage, accent,
                            textColor, surface
                        ) { selectedPage = "Focus Timer" }

                        NavigationCircle(
                            "✓", "Routine", selectedPage, accent,
                            textColor, surface
                        ) { selectedPage = "Daily Routine" }

                        NavigationCircle(
                            "✎", "Slots", selectedPage, accent,
                            textColor, surface
                        ) { selectedPage = "Slots" }
                    }
                }
            }
        }

        if (showThemeDialog) {
            AlertDialog(
                onDismissRequest = { showThemeDialog = false },
                containerColor = surface,
                title = {
                    Text("Choose Theme Colour", color = textColor)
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
                                    "●  ${option.first}" +
                                        if (selectedAccent == index) "  ✓" else "",
                                    color = option.second
                                )
                            }
                        }
                    }
                },
                confirmButton = {
                    TextButton(onClick = { showThemeDialog = false }) {
                        Text("Close", color = accent)
                    }
                }
            )
        }

        if (showAppPicker) {
            AlertDialog(
                onDismissRequest = { showAppPicker = false },
                containerColor = surface,
                title = {
                    Text("Slot ${selectedSlot + 1}", color = textColor)
                },
                text = {
                    Column {
                        if (slots[selectedSlot].isNotEmpty()) {
                            Text(
                                "Pehle current app remove karo, phir nayi app add kar sakte ho.",
                                color = mutedColor,
                                fontSize = 13.sp
                            )

                            Spacer(Modifier.height(10.dp))

                            Button(
                                onClick = { slots[selectedSlot].clear() },
                                modifier = Modifier.fillMaxWidth(),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = Color(0xFFB83232)
                                )
                            ) {
                                Text("REMOVE CURRENT APP")
                            }
                        } else {
                            Text(
                                "Choose one app for this slot.",
                                color = mutedColor,
                                fontSize = 12.sp
                            )

                            Spacer(Modifier.height(8.dp))

                            if (installedApps.isEmpty()) {
                                Text(
                                    "Apps load nahi hui hain. Thodi der baad dobara kholo.",
                                    color = textColor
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
                                            .clickable {
                                                if (slots[selectedSlot].isEmpty()) {
                                                    slots[selectedSlot].add(app.packageName)
                                                    showAppPicker = false
                                                }
                                            }
                                            .padding(vertical = 5.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        RadioButton(
                                            selected = false,
                                            onClick = {
                                                if (slots[selectedSlot].isEmpty()) {
                                                    slots[selectedSlot].add(app.packageName)
                                                    showAppPicker = false
                                                }
                                            }
                                        )
                                        Text(app.name, color = textColor)
                                    }
                                }
                            }
                        }
                    }
                },
                confirmButton = {
                    TextButton(onClick = { showAppPicker = false }) {
                        Text("Close", color = accent)
                    }
                }
            )
        }
    }
}

@Composable
fun NavigationCircle(
    symbol: String,
    label: String,
    selectedPage: String,
    accent: Color,
    textColor: Color,
    surface: Color,
    onClick: () -> Unit
) {
    val selected = when (label) {
        "Focus" -> selectedPage == "Focus Timer"
        "Routine" -> selectedPage == "Daily Routine"
        "Slots" -> selectedPage == "Slots"
        else -> selectedPage == label
    }

    Column(
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Button(
            onClick = onClick,
            modifier = Modifier.size(39.dp),
            shape = CircleShape,
            contentPadding = PaddingValues(0.dp),
            colors = ButtonDefaults.buttonColors(
                containerColor = if (selected) accent else
                    if (surface == Color.White) Color(0xFFE9EDF2)
                    else Color(0xFF29303D),
                contentColor = if (selected) Color.Black else textColor
            )
        ) {
            Text(
                symbol,
                fontSize = 18.sp,
                fontWeight = FontWeight.Bold
            )
        }

        Spacer(Modifier.height(2.dp))

        Text(
            label,
            color = if (selected) accent else textColor,
            fontSize = 9.sp
        )
    }
}

@Composable
fun FocusTimerPage(
    accent: Color,
    background: Color,
    surface: Color,
    textColor: Color,
    mutedColor: Color
) {
    val context = LocalContext.current
    val timerPrefs = remember {
        context.getSharedPreferences(
            FocusTimerService.PREFS,
            Context.MODE_PRIVATE
        )
    }

    val timerOptions = listOf(1, 2, 5, 15, 30, 45, 60, 120)

    var remainingSeconds by remember {
        mutableIntStateOf(60)
    }

    var selectedMinutes by remember { mutableIntStateOf(1) }
    var isRunning by remember { mutableStateOf(false) }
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

            if (running && endTime > System.currentTimeMillis()) {
                remainingSeconds =
                    ((endTime - System.currentTimeMillis()) / 1000L)
                        .toInt().coerceAtLeast(0)
                isRunning = remainingSeconds > 0
                completed = false
            } else {
                isRunning = false
                if (endTime > 0L && !running) {
                    remainingSeconds = 0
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
        WelcomeBranding(accent)

        Spacer(Modifier.height(9.dp))

        Text(
            "FOCUS TIMER",
            color = textColor,
            fontSize = 21.sp,
            fontWeight = FontWeight.Bold
        )

        Spacer(Modifier.height(15.dp))

        Box(
            modifier = Modifier
                .size(174.dp)
                .background(surface, CircleShape)
                .border(1.dp, accent.copy(alpha = 0.22f), CircleShape),
            contentAlignment = Alignment.Center
        ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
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
                    color = mutedColor,
                    fontSize = 10.sp,
                    letterSpacing = 1.sp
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
            color = mutedColor,
            fontSize = 12.sp
        )

        Spacer(Modifier.height(12.dp))

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(surface, RoundedCornerShape(17.dp))
                .border(
                    1.dp,
                    accent.copy(alpha = 0.18f),
                    RoundedCornerShape(17.dp)
                )
                .padding(8.dp)
        ) {
            timerOptions.chunked(4).forEach { row ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    row.forEach { minutes ->
                        val selected = selectedMinutes == minutes

                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .padding(vertical = 3.dp)
                                .background(
                                    if (selected) accent.copy(alpha = 0.18f)
                                    else Color.Transparent,
                                    RoundedCornerShape(10.dp)
                                )
                                .clickable(
                                    enabled = !isRunning
                                ) {
                                    selectedMinutes = minutes
                                    remainingSeconds = minutes * 60
                                    completed = false
                                }
                                .padding(vertical = 9.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                "${minutes}m",
                                color = if (selected) accent else mutedColor,
                                fontSize = 12.sp,
                                fontWeight = if (selected) FontWeight.Bold
                                else FontWeight.Normal
                            )
                        }
                    }
                }
            }
        }

        Spacer(Modifier.height(13.dp))

        Button(
            onClick = {
                if (!isRunning && remainingSeconds > 0) {
                    FocusTimerService.start(context, remainingSeconds)
                    isRunning = true
                    completed = false
                }
            },
            enabled = !isRunning && remainingSeconds > 0,
            modifier = Modifier
                .fillMaxWidth()
                .height(47.dp),
            shape = RoundedCornerShape(14.dp),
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
                modifier = Modifier.fillMaxWidth(),
                colors = ButtonDefaults.outlinedButtonColors(
                    contentColor = accent
                )
            ) {
                Text("+ 10 MINUTES")
            }

            Spacer(Modifier.height(6.dp))
            OutlinedButton(
                onClick = {
                    FocusTimerService.exitSession(context)
                    isRunning = false
                    remainingSeconds = selectedMinutes * 60
                },
                modifier = Modifier.fillMaxWidth(),
                colors = ButtonDefaults.outlinedButtonColors(
                    contentColor = Color(0xFFFF7777)
                )
            ) {
                Text("EXIT SESSION")
            }
        }
    }
}

@Composable
fun SlotsPage(
    slots: List<List<String>>,
    installedApps: List<InstalledApp>,
    accent: Color,
    textColor: Color,
    mutedColor: Color,
    surface: Color,
    onSlotClick: (Int) -> Unit,
    onOpenSlot: (Int) -> Unit
) {
    val context = LocalContext.current
    val timerPrefs = remember {
        context.getSharedPreferences(
            FocusTimerService.PREFS,
            Context.MODE_PRIVATE
        )
    }

    var completedSessions by remember {
        mutableIntStateOf(
            timerPrefs.getInt(FocusTimerService.COMPLETED_SESSIONS, 0)
        )
    }

    var sessionHistoryJson by remember {
        mutableStateOf(
            timerPrefs.getString(FocusTimerService.SESSION_HISTORY, "[]") ?: "[]"
        )
    }

    LaunchedEffect(Unit) {
        while (true) {
            completedSessions = timerPrefs.getInt(
                FocusTimerService.COMPLETED_SESSIONS,
                0
            )
            sessionHistoryJson = timerPrefs.getString(
                FocusTimerService.SESSION_HISTORY,
                "[]"
            ) ?: "[]"
            delay(1000)
        }
    }

    val historyEntries = remember(sessionHistoryJson) {
        val list = mutableListOf<Pair<Int, String>>()
        try {
            val arr = JSONArray(sessionHistoryJson)
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                val mins = obj.optInt("minutes", 1)
                val status = if (obj.optString("status", "Completed")
                        .equals("Exited", ignoreCase = true)
                ) "Exited" else "Completed"
                list.add(mins to status)
            }
        } catch (_: Exception) {
        }
        list
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
    ) {
        WelcomeBranding(accent)

        Spacer(Modifier.height(12.dp))

        Text(
            "YOUR APP SLOTS",
            color = textColor,
            fontSize = 21.sp,
            fontWeight = FontWeight.Bold
        )

        Text(
            "Keep your favourite apps ready",
            color = mutedColor,
            fontSize = 12.sp
        )

        Spacer(Modifier.height(12.dp))

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(surface, RoundedCornerShape(16.dp))
                .border(
                    1.dp,
                    accent.copy(alpha = 0.2f),
                    RoundedCornerShape(16.dp)
                )
                .padding(15.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column {
                Text(
                    "TOTAL FOCUS SESSIONS",
                    color = mutedColor,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    completedSessions.toString(),
                    color = accent,
                    fontSize = 29.sp,
                    fontWeight = FontWeight.Bold
                )
            }
        }

        Spacer(Modifier.height(14.dp))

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

                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .padding(bottom = 10.dp)
                            .background(surface, RoundedCornerShape(16.dp))
                            .border(
                                1.dp,
                                if (packageName != null) accent.copy(alpha = 0.25f)
                                else mutedColor.copy(alpha = 0.18f),
                                RoundedCornerShape(16.dp)
                            )
                            .clickable {
                                if (packageName == null) onSlotClick(index)
                                else onOpenSlot(index)
                            }
                            .padding(12.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        if (app != null) {
                            AppSlotIcon(app.packageName, app.name)
                            Spacer(Modifier.height(6.dp))
                            Text(
                                app.name,
                                color = textColor,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1
                            )
                        } else {
                            Text(
                                "+",
                                color = accent,
                                fontSize = 29.sp
                            )
                            Text(
                                "EMPTY SLOT",
                                color = mutedColor,
                                fontSize = 10.sp
                            )
                        }

                        Spacer(Modifier.height(5.dp))

                        TextButton(
                            onClick = { onSlotClick(index) },
                            contentPadding = PaddingValues(0.dp)
                        ) {
                            Text(
                                if (app == null) "Add App" else "Remove / Change",
                                color = accent,
                                fontSize = 10.sp
                            )
                        }
                    }
                }
            }
        }

        Text(
            "One slot = one app",
            modifier = Modifier.fillMaxWidth(),
            color = mutedColor,
            fontSize = 11.sp,
            textAlign = TextAlign.Center
        )

        Spacer(Modifier.height(12.dp))

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(surface, RoundedCornerShape(16.dp))
                .border(
                    1.dp,
                    accent.copy(alpha = 0.2f),
                    RoundedCornerShape(16.dp)
                )
                .padding(14.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    "SESSION LOGS",
                    color = mutedColor,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold
                )

                TextButton(
                    onClick = {
                        val textToCopy = FocusTimerService.formatSessionLogsForCopy(context)
                        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE)
                            as ClipboardManager
                        clipboard.setPrimaryClip(
                            ClipData.newPlainText("Focus Session Logs", textToCopy)
                        )
                        Toast.makeText(
                            context,
                            "Session logs copied",
                            Toast.LENGTH_SHORT
                        ).show()
                    },
                    contentPadding = PaddingValues(horizontal = 6.dp, vertical = 0.dp)
                ) {
                    Text("Copy", color = accent, fontSize = 11.sp)
                }
            }

            if (historyEntries.isEmpty()) {
                Text(
                    "No session records yet.",
                    color = mutedColor,
                    fontSize = 12.sp
                )
            } else {
                historyEntries.reversed().forEach { (mins, status) ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 4.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            "$mins min",
                            color = textColor,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Medium
                        )
                        Text(
                            status,
                            color = if (status == "Completed") accent else Color(0xFFFF7777),
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun AppSlotIcon(packageName: String, appName: String) {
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

    if (bitmap != null) {
        Image(
            bitmap = bitmap,
            contentDescription = appName,
            modifier = Modifier.size(35.dp)
        )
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

        Text(
            "❤️  made with love by Siddharth  ❤️",
            color = Color.White,
            fontSize = 14.sp,
            fontWeight = FontWeight.Medium
        )
    }
}

@Composable
fun WelcomeBranding(accent: Color) {
    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(
            "WELCOME",
            color = accent,
            fontSize = 15.sp,
            fontWeight = FontWeight.ExtraBold,
            letterSpacing = 1.sp
        )
        Text(
            "❤️ made with love by Siddharth ❤️",
            color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.65f),
            fontSize = 9.sp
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
    background: Color,
    surface: Color,
    textColor: Color,
    mutedColor: Color,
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
    Column(modifier = Modifier.fillMaxSize()) {
        WelcomeBranding(accent)

        Spacer(Modifier.height(8.dp))

        Text(
            "DAILY ROUTINE",
            color = textColor,
            fontSize = 21.sp,
            fontWeight = FontWeight.Bold
        )

        Text(
            "Plan your day, one task at a time.",
            color = mutedColor,
            fontSize = 11.sp
        )

        Spacer(Modifier.height(6.dp))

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
                        color = if (selectedSection == section) accent else mutedColor,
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
            singleLine = true
        )

        Spacer(Modifier.height(4.dp))

        Button(
            onClick = onAddTask,
            modifier = Modifier.fillMaxWidth(),
            colors = ButtonDefaults.buttonColors(
                containerColor = accent,
                contentColor = Color.Black
            )
        ) {
            Text("+ ADD TASK", fontWeight = FontWeight.Bold)
        }

        Spacer(Modifier.height(7.dp))

        Text(
            "DAILY FOCUS TIMER SCHEDULE",
            color = accent,
            fontSize = 13.sp,
            fontWeight = FontWeight.Bold
        )

        Spacer(Modifier.height(4.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(7.dp)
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

            Text(":", color = textColor)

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

        Text(
            "Timer duration",
            color = textColor,
            fontSize = 11.sp
        )

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceEvenly
        ) {
            listOf(5, 15, 25, 30, 45, 60).forEach { minutes ->
                TextButton(
                    onClick = { onDurationChange(minutes) },
                    contentPadding = PaddingValues(horizontal = 2.dp)
                ) {
                    Text(
                        if (scheduleDuration == minutes) "✓ $minutes" else "$minutes",
                        color = accent,
                        fontSize = 10.sp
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
                if (scheduleEnabled) "UPDATE DAILY SCHEDULE"
                else "SET DAILY SCHEDULE"
            )
        }

        if (scheduleEnabled) {
            Text(
                "Daily reminder is scheduled. Timer will not start automatically.",
                color = mutedColor,
                fontSize = 10.sp
            )

            TextButton(onClick = onCancelSchedule) {
                Text("Cancel schedule", color = Color(0xFFFF7777))
            }
        }

        val sectionTasks = tasks.indices.filter {
            tasks[it].section == selectedSection
        }

        Text(
            "$selectedSection Tasks (${sectionTasks.size})",
            color = textColor,
            fontWeight = FontWeight.Bold
        )

        if (sectionTasks.isEmpty()) {
            Text(
                "No tasks yet. Add your first task!",
                color = mutedColor,
                fontSize = 12.sp
            )
        }

        LazyColumn(modifier = Modifier.weight(1f)) {
            items(sectionTasks) { index ->
                val task = tasks[index]

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 3.dp)
                        .background(surface, RoundedCornerShape(12.dp))
                        .padding(6.dp),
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
                        color = if (task.done) mutedColor else textColor
                    )

                    TextButton(onClick = { onDeleteTask(index) }) {
                        Text("Delete", color = Color(0xFFFF7777))
                    }
                }
            }
        }
    }
}
