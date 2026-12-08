package com.smartfocusai.app

import android.Manifest
import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Analytics
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.Timer
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.util.Calendar
import java.util.Locale

data class InstalledApp(
    val name: String,
    val packageName: String
)

data class RoutineTask(
    val section: String,
    val title: String,
    val done: Boolean = false,
    val timeLabel: String = "",
    val durationMinutes: Int = 25
)

object FocusSchedulePrefs {
    const val PREFS = "smart_focus_preferences"
    const val HOUR = "schedule_hour"
    const val MINUTE = "schedule_minute"
    const val DURATION = "schedule_duration"
    const val ENABLED = "schedule_enabled"
}

private val PremiumDarkBg = Color(0xFF07090F)
private val PremiumSurface = Color(0xFF111624)
private val PremiumCard = Color(0xFF171E30)
private val PremiumBorder = Color(0xFF25304A)
private val ElectricCyan = Color(0xFF38BDF8)
private val ElectricViolet = Color(0xFF8B5CF6)
private val ForestEmerald = Color(0xFF10B981)
private val TextPrimary = Color(0xFFF3F5F8)
private val TextMuted = Color(0xFF9AA5B8)

private val restrictedPackages = setOf(
    "com.instagram.android",
    "com.facebook.katana",
    "com.facebook.lite",
    "com.google.android.youtube"
)

private const val PRIVACY_POLICY_URL =
    "https://github.com/uzumaki926/Smart-Focus-AI/blob/main/PRIVACY_POLICY.md"

private fun pageIndex(page: String): Int = when (page) {
    "Focus" -> 0
    "Routine" -> 1
    "Usage" -> 2
    "AI Tutor" -> 3
    else -> 0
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

        // Alarms are cleared on reboot / force-stop. Re-arm the daily focus
        // reminder on every launch so the schedule survives even if the boot
        // receiver has not run yet.
        val schedulePrefs = getSharedPreferences(
            FocusSchedulePrefs.PREFS,
            Context.MODE_PRIVATE
        )
        if (schedulePrefs.getBoolean(FocusSchedulePrefs.ENABLED, false)) {
            scheduleDailyNotification(
                this,
                schedulePrefs.getInt(FocusSchedulePrefs.HOUR, 8),
                schedulePrefs.getInt(FocusSchedulePrefs.MINUTE, 0)
            )
        }

        val initialTab = intent?.getStringExtra("open_tab") ?: "Focus"

        setContent {
            SmartFocusApp(initialTab = initialTab)
        }
    }
}

@Composable
fun SmartFocusApp(initialTab: String = "Focus") {
    val context = LocalContext.current
    val prefs = remember {
        context.getSharedPreferences(
            FocusSchedulePrefs.PREFS,
            Context.MODE_PRIVATE
        )
    }

    val accent = ElectricCyan

    var showSplash by remember { mutableStateOf(true) }
    var selectedPage by remember {
        mutableStateOf(
            when (initialTab) {
                "Focus Timer", "Focus" -> "Focus"
                "Daily Routine", "Routine" -> "Routine"
                "Usage" -> "Usage"
                "AI Tutor" -> "AI Tutor"
                else -> "Focus"
            }
        )
    }

    var showAppPicker by remember { mutableStateOf(false) }
    var selectedSlot by remember { mutableIntStateOf(0) }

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
                            section = item.getString("section"),
                            title = item.getString("title"),
                            done = item.optBoolean("done", false),
                            timeLabel = item.optString("timeLabel", ""),
                            durationMinutes = item.optInt("durationMinutes", 25).coerceAtLeast(5)
                        )
                    )
                }
            } catch (_: Exception) {
            }
        }
    }

    var taskText by remember { mutableStateOf("") }
    var taskTimeLabel by remember { mutableStateOf("") }
    var taskDurationMin by remember { mutableIntStateOf(25) }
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
            item.put("timeLabel", task.timeLabel)
            item.put("durationMinutes", task.durationMinutes)
            array.put(item)
        }
        prefs.edit()
            .putString("routine_tasks", array.toString())
            .apply()
    }

    LaunchedEffect(Unit) {
        delay(1800)
        showSplash = false
    }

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

    BackHandler(enabled = selectedPage != "Focus") {
        selectedPage = "Focus"
    }

    val colors = darkColorScheme(
        primary = accent,
        onPrimary = Color(0xFF050C14),
        secondary = ElectricViolet,
        onSecondary = Color.White,
        background = PremiumDarkBg,
        onBackground = TextPrimary,
        surface = PremiumSurface,
        onSurface = TextPrimary
    )

    MaterialTheme(colorScheme = colors) {
        if (showSplash) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(
                                Color(0xFF071312),
                                PremiumDarkBg,
                                Color(0xFF0C1022)
                            )
                        )
                    ),
                contentAlignment = Alignment.Center
            ) {
                SplashWelcomeBranding()
            }
        } else {
            Surface(
                modifier = Modifier.fillMaxSize(),
                color = PremiumDarkBg
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = 14.dp, vertical = 10.dp)
                ) {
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
                                    durationMillis = 260,
                                    easing = FastOutSlowInEasing
                                )

                                val fadeInSpec = tween<Float>(
                                    durationMillis = 190,
                                    easing = FastOutSlowInEasing
                                )

                                val fadeOutSpec = tween<Float>(
                                    durationMillis = 150,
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
                            label = "main_nav_transition"
                        ) { page ->
                            when (page) {
                                "Focus" -> FocusHubPage(
                                    slots = slots,
                                    installedApps = installedApps,
                                    accent = accent,
                                    surface = PremiumSurface,
                                    cardColor = PremiumCard,
                                    borderColor = PremiumBorder,
                                    textColor = TextPrimary,
                                    mutedColor = TextMuted,
                                    onRequestEditSlot = { slotIdx ->
                                        selectedSlot = slotIdx
                                        showAppPicker = true
                                    },
                                    onOpenSlotApp = { pkg ->
                                        val intent = context.packageManager.getLaunchIntentForPackage(pkg)
                                        if (intent != null) {
                                            context.startActivity(intent)
                                        }
                                    }
                                )

                                "Routine" -> DailyRoutinePage(
                                    tasks = tasks,
                                    taskText = taskText,
                                    taskTimeLabel = taskTimeLabel,
                                    taskDurationMin = taskDurationMin,
                                    selectedSection = selectedSection,
                                    accent = accent,
                                    scheduleHour = scheduleHour,
                                    scheduleMinute = scheduleMinute,
                                    scheduleDuration = scheduleDuration,
                                    scheduleEnabled = scheduleEnabled,
                                    surface = PremiumSurface,
                                    cardColor = PremiumCard,
                                    borderColor = PremiumBorder,
                                    textColor = TextPrimary,
                                    mutedColor = TextMuted,
                                    onTaskTextChange = { taskText = it },
                                    onTaskTimeLabelChange = { taskTimeLabel = it },
                                    onTaskDurationChange = { taskDurationMin = it },
                                    onSectionChange = { selectedSection = it },
                                    onAddTask = {
                                        if (taskText.isNotBlank()) {
                                            tasks.add(
                                                RoutineTask(
                                                    section = selectedSection,
                                                    title = taskText.trim(),
                                                    done = false,
                                                    timeLabel = taskTimeLabel.trim(),
                                                    durationMinutes = taskDurationMin
                                                )
                                            )
                                            taskText = ""
                                            taskTimeLabel = ""
                                        }
                                    },
                                    onAddTemplateTask = { sec, title, timeStr, dur ->
                                        tasks.add(
                                            RoutineTask(
                                                section = sec,
                                                title = title,
                                                done = false,
                                                timeLabel = timeStr,
                                                durationMinutes = dur
                                            )
                                        )
                                    },
                                    onTaskChange = { index, checked ->
                                        tasks[index] = tasks[index].copy(done = checked)
                                    },
                                    onEditTaskTitle = { index, newTitle, newTime, newDur ->
                                        tasks[index] = tasks[index].copy(
                                            title = newTitle.trim().ifBlank { tasks[index].title },
                                            timeLabel = newTime.trim(),
                                            durationMinutes = newDur.coerceAtLeast(5)
                                        )
                                    },
                                    onDeleteTask = { tasks.removeAt(it) },
                                    onHourChange = {
                                        scheduleHour = it.filter(Char::isDigit).take(2)
                                    },
                                    onMinuteChange = {
                                        scheduleMinute = it.filter(Char::isDigit).take(2)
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
                                            scheduleDailyNotification(context, hour, minute)
                                        }
                                    },
                                    onCancelSchedule = {
                                        cancelDailyNotification(context)
                                        scheduleEnabled = false
                                        prefs.edit()
                                            .putBoolean(FocusSchedulePrefs.ENABLED, false)
                                            .apply()
                                    }
                                )

                                "Usage" -> AppUsagePage(accent = accent)

                                else -> AiTutorPage(accent = ElectricViolet)
                            }
                        }
                    }

                    Spacer(Modifier.height(8.dp))

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(PremiumSurface, RoundedCornerShape(22.dp))
                            .border(1.dp, PremiumBorder, RoundedCornerShape(22.dp))
                            .padding(vertical = 6.dp, horizontal = 8.dp),
                        horizontalArrangement = Arrangement.SpaceEvenly,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        BottomNavDestination(
                            icon = Icons.Default.Timer,
                            label = "Focus",
                            selected = selectedPage == "Focus",
                            accent = accent,
                            onClick = { selectedPage = "Focus" }
                        )
                        BottomNavDestination(
                            icon = Icons.Default.Schedule,
                            label = "Routine",
                            selected = selectedPage == "Routine",
                            accent = accent,
                            onClick = { selectedPage = "Routine" }
                        )
                        BottomNavDestination(
                            icon = Icons.Default.Analytics,
                            label = "Usage",
                            selected = selectedPage == "Usage",
                            accent = accent,
                            onClick = { selectedPage = "Usage" }
                        )
                        BottomNavDestination(
                            icon = Icons.Default.AutoAwesome,
                            label = "AI Tutor",
                            selected = selectedPage == "AI Tutor",
                            accent = ElectricViolet,
                            onClick = { selectedPage = "AI Tutor" }
                        )
                    }
                }
            }
        }

        if (showAppPicker) {
            AlertDialog(
                onDismissRequest = { showAppPicker = false },
                containerColor = PremiumSurface,
                title = {
                    Text("Slot ${selectedSlot + 1}", color = TextPrimary)
                },
                text = {
                    Column {
                        if (slots[selectedSlot].isNotEmpty()) {
                            Text(
                                "Remove current app first, then select one app for this slot.",
                                color = TextMuted,
                                fontSize = 13.sp
                            )

                            Spacer(Modifier.height(10.dp))

                            Button(
                                onClick = {
                                    slots[selectedSlot].clear()
                                    showAppPicker = false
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
                                color = TextMuted,
                                fontSize = 12.sp
                            )

                            Spacer(Modifier.height(8.dp))

                            if (installedApps.isEmpty()) {
                                Text(
                                    "Loading installed apps...",
                                    color = TextPrimary
                                )
                            }

                            LazyColumn(
                                modifier = Modifier.heightIn(max = 380.dp)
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
                                                    slots[selectedSlot].clear()
                                                    slots[selectedSlot].add(app.packageName)
                                                    showAppPicker = false
                                                }
                                            }
                                            .padding(vertical = 6.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        AppSlotIcon(app.packageName, app.name)
                                        Spacer(Modifier.width(10.dp))
                                        Text(
                                            text = app.name,
                                            color = TextPrimary,
                                            fontSize = 13.sp,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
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
private fun BottomNavDestination(
    icon: ImageVector,
    label: String,
    selected: Boolean,
    accent: Color,
    onClick: () -> Unit
) {
    Column(
        modifier = Modifier
            .clip(RoundedCornerShape(16.dp))
            .background(
                if (selected) accent.copy(alpha = 0.16f)
                else Color.Transparent
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(2.dp)
    ) {
        Icon(
            imageVector = icon,
            contentDescription = label,
            tint = if (selected) accent else TextMuted,
            modifier = Modifier.size(20.dp)
        )
        Text(
            text = label,
            color = if (selected) accent else TextMuted,
            fontSize = 10.sp,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
        )
    }
}

@Composable
private fun FocusHubPage(
    slots: List<List<String>>,
    installedApps: List<InstalledApp>,
    accent: Color,
    surface: Color,
    cardColor: Color,
    borderColor: Color,
    textColor: Color,
    mutedColor: Color,
    onRequestEditSlot: (Int) -> Unit,
    onOpenSlotApp: (String) -> Unit
) {
    val context = LocalContext.current
    val timerPrefs = remember {
        context.getSharedPreferences(FocusTimerService.PREFS, Context.MODE_PRIVATE)
    }
    val modePrefs = remember {
        context.getSharedPreferences(AccessibilityHelper.FOCUS_MODE_PREFS, Context.MODE_PRIVATE)
    }

    val timerOptions = listOf(1, 2, 5, 15, 30, 45, 60, 120)

    var subScreen by remember { mutableStateOf("timer") } // "timer", "a11y_intro", "a11y_privacy", "a11y_disable", "completed"
    var pendingStartAfterPermission by remember { mutableStateOf(false) }
    var permissionWarning by remember { mutableStateOf("") }

    var selectedMinutes by remember { mutableIntStateOf(25) }
    var remainingSeconds by remember { mutableIntStateOf(25 * 60) }
    var isRunning by remember { mutableStateOf(false) }
    var isPaused by remember { mutableStateOf(false) }
    var wasActiveBefore by remember { mutableStateOf(false) }

    var todayFocusSeconds by remember {
        mutableIntStateOf(AccessibilityHelper.getTodayFocusSeconds(context))
    }
    var todayCompletedSessions by remember {
        mutableIntStateOf(AccessibilityHelper.getTodayCompletedSessions(context))
    }
    var totalCompletedSessions by remember {
        mutableIntStateOf(timerPrefs.getInt(FocusTimerService.COMPLETED_SESSIONS, 0))
    }
    var completionMinutes by remember { mutableIntStateOf(25) }
    var completionBlockedCount by remember { mutableIntStateOf(0) }
    var lastServiceHealAtMs by remember { mutableLongStateOf(0L) }

    val selectedSlotPackages = slots.mapNotNull { it.firstOrNull() }.distinct()
    val blockedEstimatedCount = (installedApps.size - selectedSlotPackages.size).coerceAtLeast(0)

    fun beginVerifiedFocusSession() {
        val totalSec = if (isPaused && remainingSeconds > 0) {
            remainingSeconds
        } else {
            selectedMinutes * 60
        }
        AccessibilityHelper.startFocusSessionState(
            context = context,
            durationMinutes = selectedMinutes,
            remainingSeconds = totalSec,
            blockedAppsCount = blockedEstimatedCount
        )
        FocusTimerService.start(context, totalSec)
        isRunning = true
        isPaused = false
        wasActiveBefore = true
        remainingSeconds = totalSec
        permissionWarning = ""
        subScreen = "timer"
    }

    fun requestStartFocus() {
        if (AccessibilityHelper.isEnabled(context)) {
            beginVerifiedFocusSession()
        } else {
            pendingStartAfterPermission = true
            permissionWarning = ""
            subScreen = "a11y_intro"
        }
    }

    fun showCompletionBannerIfPending() {
        val bannerPending = modePrefs.getBoolean(
            AccessibilityHelper.KEY_COMPLETED_BANNER_PENDING,
            false
        )
        if (!bannerPending) return

        completionMinutes = modePrefs.getInt(
            AccessibilityHelper.KEY_COMPLETED_LAST_MINUTES,
            selectedMinutes
        )
        completionBlockedCount = modePrefs.getInt(
            AccessibilityHelper.KEY_COMPLETED_LAST_BLOCKED_COUNT,
            blockedEstimatedCount
        )
        AccessibilityHelper.clearCompletedBanner(context)
        subScreen = "completed"
    }

    LaunchedEffect(Unit) {
        while (true) {
            todayFocusSeconds = AccessibilityHelper.getTodayFocusSeconds(context)
            todayCompletedSessions = AccessibilityHelper.getTodayCompletedSessions(context)
            totalCompletedSessions = timerPrefs.getInt(FocusTimerService.COMPLETED_SESSIONS, 0)

            val serviceRunning = timerPrefs.getBoolean(FocusTimerService.RUNNING, false)
            val serviceEnd = timerPrefs.getLong(FocusTimerService.END_TIME, 0L)
            val modeActive = modePrefs.getBoolean(AccessibilityHelper.KEY_SESSION_ACTIVE, false)
            val modePaused = modePrefs.getBoolean(AccessibilityHelper.KEY_SESSION_PAUSED, false)

            if (serviceRunning && serviceEnd > System.currentTimeMillis()) {
                val rem = ((serviceEnd - System.currentTimeMillis()) / 1000L).toInt().coerceAtLeast(0)
                remainingSeconds = rem
                isRunning = rem > 0
                isPaused = false
                wasActiveBefore = true
            } else if (modeActive && modePaused) {
                isRunning = false
                isPaused = true
                remainingSeconds = modePrefs.getInt(AccessibilityHelper.KEY_PAUSED_REMAINING_SEC, selectedMinutes * 60)
            } else {
                isRunning = false
                val modeRemainingSec = AccessibilityHelper.getRemainingFocusSeconds(context)

                when {
                    // The session clock ran out but the service never recorded
                    // completion (e.g. its process was killed). Complete it now
                    // so stats, logs and the completion screen still work.
                    modeActive && !modePaused && modeRemainingSec <= 0 -> {
                        val finishedMin = modePrefs.getInt(
                            AccessibilityHelper.KEY_SELECTED_DURATION_MIN,
                            selectedMinutes
                        )
                        AccessibilityHelper.completeFocusSessionState(
                            context,
                            finishedMin
                        )
                        todayFocusSeconds =
                            AccessibilityHelper.getTodayFocusSeconds(context)
                        todayCompletedSessions =
                            AccessibilityHelper.getTodayCompletedSessions(context)
                        showCompletionBannerIfPending()
                        remainingSeconds = selectedMinutes * 60
                        wasActiveBefore = false
                    }

                    // Focus mode is still active but the timer service is not
                    // running: restart it (throttled) so the countdown stays in
                    // sync with the blocking state.
                    modeActive && !modePaused && modeRemainingSec > 0 -> {
                        val nowMs = System.currentTimeMillis()
                        if (nowMs - lastServiceHealAtMs >= 4000L) {
                            lastServiceHealAtMs = nowMs
                            FocusTimerService.start(context, modeRemainingSec)
                        }
                        isRunning = true
                        remainingSeconds = modeRemainingSec
                        wasActiveBefore = true
                    }

                    else -> {
                        // A completed session may have set the banner while the
                        // user was on another tab - show it whenever pending.
                        showCompletionBannerIfPending()
                        if (wasActiveBefore && !isPaused) {
                            remainingSeconds = selectedMinutes * 60
                            wasActiveBefore = false
                        }
                    }
                }
            }

            if (pendingStartAfterPermission && subScreen == "a11y_intro") {
                if (AccessibilityHelper.isEnabled(context)) {
                    pendingStartAfterPermission = false
                    beginVerifiedFocusSession()
                }
            }

            delay(500L)
        }
    }

    when (subScreen) {
        "a11y_intro" -> {
            AccessibilityIntroView(
                accent = accent,
                surface = surface,
                cardColor = cardColor,
                borderColor = borderColor,
                textColor = textColor,
                mutedColor = mutedColor,
                warningText = permissionWarning,
                onBack = {
                    pendingStartAfterPermission = false
                    subScreen = "timer"
                },
                onOpenPrivacy = { subScreen = "a11y_privacy" },
                onOpenDisableGuide = { subScreen = "a11y_disable" },
                onContinueToSettings = {
                    AccessibilityHelper.openSettings(context)
                },
                onVerifyNow = {
                    if (AccessibilityHelper.isEnabled(context)) {
                        pendingStartAfterPermission = false
                        beginVerifiedFocusSession()
                    } else {
                        permissionWarning = "Accessibility is still not enabled. Please turn on Smart Focus AI manually in Android Accessibility Settings before starting."
                    }
                }
            )
            return
        }

        "a11y_privacy" -> {
            AccessibilityPrivacyView(
                accent = accent,
                surface = surface,
                cardColor = cardColor,
                borderColor = borderColor,
                textColor = textColor,
                mutedColor = mutedColor,
                onBack = { subScreen = "a11y_intro" }
            )
            return
        }

        "a11y_disable" -> {
            AccessibilityDisableGuideView(
                accent = accent,
                surface = surface,
                cardColor = cardColor,
                borderColor = borderColor,
                textColor = textColor,
                mutedColor = mutedColor,
                onBack = { subScreen = "timer" },
                onOpenSettings = { AccessibilityHelper.openSettings(context) }
            )
            return
        }

        "completed" -> {
            FocusCompletionView(
                completedMinutes = completionMinutes,
                blockedAppsCount = completionBlockedCount,
                todayFocusSeconds = todayFocusSeconds,
                todayCompletedSessions = todayCompletedSessions,
                accent = accent,
                surface = surface,
                cardColor = cardColor,
                borderColor = borderColor,
                textColor = textColor,
                mutedColor = mutedColor,
                onDone = {
                    remainingSeconds = selectedMinutes * 60
                    subScreen = "timer"
                },
                onStartAnother = {
                    remainingSeconds = selectedMinutes * 60
                    subScreen = "timer"
                    requestStartFocus()
                }
            )
            return
        }
    }

    val totalSelectedSeconds = (selectedMinutes * 60).coerceAtLeast(1)
    val progressTarget = if (isRunning || isPaused) {
        (remainingSeconds.toFloat() / totalSelectedSeconds.toFloat()).coerceIn(0f, 1f)
    } else {
        1f
    }
    val animatedProgress by animateFloatAsState(
        targetValue = progressTarget,
        animationSpec = tween(durationMillis = 450, easing = FastOutSlowInEasing),
        label = "focus_ring_progress"
    )

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(24.dp))
                .background(
                    Brush.verticalGradient(
                        colors = listOf(
                            Color(0xFF0D231E),
                            Color(0xFF0B1422),
                            surface
                        )
                    )
                )
                .border(1.dp, borderColor, RoundedCornerShape(24.dp))
                .padding(16.dp)
        ) {
            Column(
                modifier = Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Focus",
                        color = textColor,
                        fontSize = 19.sp,
                        fontWeight = FontWeight.Bold
                    )

                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Surface(
                            color = cardColor,
                            shape = RoundedCornerShape(12.dp),
                            border = BorderStroke(1.dp, borderColor),
                            modifier = Modifier.clickable { subScreen = "a11y_privacy" }
                        ) {
                            Text(
                                text = "Privacy",
                                color = accent,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.SemiBold,
                                modifier = Modifier.padding(horizontal = 9.dp, vertical = 5.dp)
                            )
                        }
                        Surface(
                            color = cardColor,
                            shape = RoundedCornerShape(12.dp),
                            border = BorderStroke(1.dp, borderColor),
                            modifier = Modifier.clickable { subScreen = "a11y_disable" }
                        ) {
                            Text(
                                text = "Disable Guide",
                                color = mutedColor,
                                fontSize = 11.sp,
                                modifier = Modifier.padding(horizontal = 9.dp, vertical = 5.dp)
                            )
                        }
                    }
                }

                Box(
                    modifier = Modifier.size(196.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Canvas(modifier = Modifier.fillMaxSize()) {
                        val strokePx = 11.dp.toPx()
                        val inset = strokePx / 2f
                        val ringSize = Size(size.width - strokePx, size.height - strokePx)

                        drawArc(
                            color = Color.White.copy(alpha = 0.08f),
                            startAngle = 0f,
                            sweepAngle = 360f,
                            useCenter = false,
                            topLeft = Offset(inset, inset),
                            size = ringSize,
                            style = Stroke(width = strokePx, cap = StrokeCap.Round)
                        )

                        drawArc(
                            brush = Brush.sweepGradient(
                                colors = listOf(accent, ForestEmerald, ElectricViolet, accent)
                            ),
                            startAngle = -90f,
                            sweepAngle = 360f * animatedProgress,
                            useCenter = false,
                            topLeft = Offset(inset, inset),
                            size = ringSize,
                            style = Stroke(width = strokePx, cap = StrokeCap.Round)
                        )
                    }

                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(
                            text = String.format(
                                Locale.getDefault(),
                                "%02d:%02d",
                                remainingSeconds / 60,
                                remainingSeconds % 60
                            ),
                            color = textColor,
                            fontSize = 38.sp,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = "Duration: ${selectedMinutes}m",
                            color = accent,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            text = when {
                                isRunning -> "Focusing"
                                isPaused -> "Paused"
                                else -> "Ready"
                            },
                            color = mutedColor,
                            fontSize = 11.sp
                        )
                    }
                }

                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(cardColor.copy(alpha = 0.85f), RoundedCornerShape(16.dp))
                        .border(1.dp, borderColor, RoundedCornerShape(16.dp))
                        .padding(6.dp)
                ) {
                    timerOptions.chunked(4).forEach { row ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            row.forEach { mins ->
                                val isSel = selectedMinutes == mins
                                Box(
                                    modifier = Modifier
                                        .weight(1f)
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(
                                            if (isSel) accent.copy(alpha = 0.2f)
                                            else Color.Transparent
                                        )
                                        .clickable(enabled = !isRunning && !isPaused) {
                                            selectedMinutes = mins
                                            remainingSeconds = mins * 60
                                        }
                                        .padding(vertical = 8.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        text = "${mins}m",
                                        color = if (isSel) accent else mutedColor,
                                        fontSize = 12.sp,
                                        fontWeight = if (isSel) FontWeight.Bold else FontWeight.Medium
                                    )
                                }
                            }
                        }
                    }
                }

                if (!isRunning && !isPaused) {
                    Button(
                        onClick = { requestStartFocus() },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp),
                        shape = RoundedCornerShape(14.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = accent,
                            contentColor = Color(0xFF061018)
                        )
                    ) {
                        Icon(Icons.Default.PlayArrow, contentDescription = null)
                        Spacer(Modifier.width(6.dp))
                        Text("Start Focus", fontWeight = FontWeight.Bold, fontSize = 14.sp)
                    }
                } else {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        if (isRunning) {
                            OutlinedButton(
                                onClick = {
                                    AccessibilityHelper.pauseFocusSessionState(context)
                                    FocusTimerService.pauseSession(context)
                                    isRunning = false
                                    isPaused = true
                                },
                                modifier = Modifier
                                    .weight(1f)
                                    .height(46.dp),
                                shape = RoundedCornerShape(14.dp),
                                border = BorderStroke(1.dp, accent.copy(alpha = 0.6f))
                            ) {
                                Icon(Icons.Default.Pause, contentDescription = null, tint = accent)
                                Spacer(Modifier.width(4.dp))
                                Text("Pause", color = textColor, fontWeight = FontWeight.SemiBold)
                            }
                        } else {
                            Button(
                                onClick = {
                                    if (AccessibilityHelper.isEnabled(context)) {
                                        val resumedSec = AccessibilityHelper.resumeFocusSessionState(context)
                                        FocusTimerService.start(context, resumedSec)
                                        remainingSeconds = resumedSec
                                        isPaused = false
                                        isRunning = true
                                    } else {
                                        pendingStartAfterPermission = true
                                        subScreen = "a11y_intro"
                                    }
                                },
                                modifier = Modifier
                                    .weight(1f)
                                    .height(46.dp),
                                shape = RoundedCornerShape(14.dp),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = accent,
                                    contentColor = Color(0xFF061018)
                                )
                            ) {
                                Icon(Icons.Default.PlayArrow, contentDescription = null)
                                Spacer(Modifier.width(4.dp))
                                Text("Resume", fontWeight = FontWeight.Bold)
                            }
                        }

                        OutlinedButton(
                            onClick = {
                                val elapsedMin = ((selectedMinutes * 60 - remainingSeconds) / 60)
                                    .coerceAtLeast(0)
                                if (isRunning) {
                                    // Only stop the service if it is actually
                                    // running; when paused it is already stopped.
                                    FocusTimerService.exitSession(context)
                                }
                                AccessibilityHelper.cancelFocusSessionState(context, elapsedMin)
                                isRunning = false
                                isPaused = false
                                wasActiveBefore = false
                                remainingSeconds = selectedMinutes * 60
                            },
                            modifier = Modifier
                                .weight(1f)
                                .height(46.dp),
                            shape = RoundedCornerShape(14.dp),
                            border = BorderStroke(1.dp, Color(0xFFFF7777).copy(alpha = 0.65f))
                        ) {
                            Icon(Icons.Default.Stop, contentDescription = null, tint = Color(0xFFFF7777))
                            Spacer(Modifier.width(4.dp))
                            Text("End Session", color = Color(0xFFFF7777), fontWeight = FontWeight.SemiBold)
                        }
                    }
                }
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            FocusStatMiniCard(
                title = "Today Focus",
                value = DigitalWellbeingUsage.formatDurationShort(todayFocusSeconds * 1000L),
                accent = ForestEmerald,
                surface = surface,
                borderColor = borderColor,
                textColor = textColor,
                mutedColor = mutedColor,
                modifier = Modifier.weight(1f)
            )
            FocusStatMiniCard(
                title = "Sessions",
                value = "$todayCompletedSessions / $totalCompletedSessions",
                accent = accent,
                surface = surface,
                borderColor = borderColor,
                textColor = textColor,
                mutedColor = mutedColor,
                modifier = Modifier.weight(1f)
            )
            FocusStatMiniCard(
                title = "Allowed Slots",
                value = "${selectedSlotPackages.size} / 6",
                accent = ElectricViolet,
                surface = surface,
                borderColor = borderColor,
                textColor = textColor,
                mutedColor = mutedColor,
                modifier = Modifier.weight(1f)
            )
        }

        Surface(
            color = surface,
            shape = RoundedCornerShape(18.dp),
            border = BorderStroke(1.dp, borderColor),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Allowed Focus Apps (6 Slots)",
                        color = textColor,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = "AI Tutor & Focus allowed",
                        color = mutedColor,
                        fontSize = 11.sp
                    )
                }

                for (row in 0..2) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        for (col in 0..1) {
                            val slotIdx = row * 2 + col
                            val pkg = slots[slotIdx].firstOrNull()
                            val app = installedApps.firstOrNull { it.packageName == pkg }

                            Surface(
                                color = cardColor,
                                shape = RoundedCornerShape(14.dp),
                                border = BorderStroke(
                                    1.dp,
                                    if (pkg != null) accent.copy(alpha = 0.35f) else borderColor
                                ),
                                modifier = Modifier
                                    .weight(1f)
                                    .clickable {
                                        if (pkg != null) {
                                            onOpenSlotApp(pkg)
                                        } else {
                                            onRequestEditSlot(slotIdx)
                                        }
                                    }
                            ) {
                                Column(
                                    modifier = Modifier.padding(10.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    if (pkg != null) {
                                        AppSlotIcon(pkg, app?.name ?: pkg)
                                        Text(
                                            text = app?.name ?: pkg,
                                            color = textColor,
                                            fontSize = 11.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    } else {
                                        Icon(
                                            Icons.Default.Add,
                                            contentDescription = null,
                                            tint = accent,
                                            modifier = Modifier.size(22.dp)
                                        )
                                        Text(
                                            text = "Slot ${slotIdx + 1}",
                                            color = mutedColor,
                                            fontSize = 11.sp
                                        )
                                    }

                                    Text(
                                        text = if (pkg == null) "Select App" else "Change / Remove",
                                        color = accent,
                                        fontSize = 10.sp,
                                        fontWeight = FontWeight.Medium,
                                        modifier = Modifier.clickable { onRequestEditSlot(slotIdx) }
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun FocusStatMiniCard(
    title: String,
    value: String,
    accent: Color,
    surface: Color,
    borderColor: Color,
    textColor: Color,
    mutedColor: Color,
    modifier: Modifier = Modifier
) {
    Surface(
        color = surface,
        shape = RoundedCornerShape(14.dp),
        border = BorderStroke(1.dp, borderColor),
        modifier = modifier
    ) {
        Column(
            modifier = Modifier.padding(10.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Text(text = title, color = mutedColor, fontSize = 10.sp)
            Text(
                text = value,
                color = accent,
                fontSize = 15.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun AccessibilityIntroView(
    accent: Color,
    surface: Color,
    cardColor: Color,
    borderColor: Color,
    textColor: Color,
    mutedColor: Color,
    warningText: String,
    onBack: () -> Unit,
    onOpenPrivacy: () -> Unit,
    onOpenDisableGuide: () -> Unit,
    onContinueToSettings: () -> Unit,
    onVerifyNow: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Surface(
            color = surface,
            shape = RoundedCornerShape(20.dp),
            border = BorderStroke(1.dp, borderColor),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Default.Lock, contentDescription = null, tint = accent)
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = "Why Smart Focus needs Accessibility",
                        color = textColor,
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Bold
                    )
                }

                Text(
                    text = "• Accessibility identifies which app is currently in the foreground during an active Focus session so unselected apps can be blocked.\n" +
                        "• This permission is needed for the app-blocking experience and is optional for other app features.\n" +
                        "• You must enable it manually in Android Settings. Smart Focus AI never activates it secretly and will not start blocking until enabled.",
                    color = mutedColor,
                    fontSize = 13.sp,
                    lineHeight = 20.sp
                )

                if (warningText.isNotBlank()) {
                    Surface(
                        color = Color(0xFFFF7777).copy(alpha = 0.14f),
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(1.dp, Color(0xFFFF7777).copy(alpha = 0.5f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = warningText,
                            color = Color(0xFFFF9999),
                            fontSize = 12.sp,
                            modifier = Modifier.padding(12.dp)
                        )
                    }
                }

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = onOpenPrivacy, modifier = Modifier.weight(1f)) {
                        Text("Privacy Details", color = accent, fontSize = 12.sp)
                    }
                    OutlinedButton(onClick = onOpenDisableGuide, modifier = Modifier.weight(1f)) {
                        Text("How to Disable", color = textColor, fontSize = 12.sp)
                    }
                }

                Button(
                    onClick = onContinueToSettings,
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = accent,
                        contentColor = Color(0xFF061018)
                    )
                ) {
                    Text("Continue to Accessibility Settings", fontWeight = FontWeight.Bold)
                }

                OutlinedButton(
                    onClick = onVerifyNow,
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Text("I Have Enabled It — Start Focus", color = textColor)
                }

                TextButton(onClick = onBack, modifier = Modifier.fillMaxWidth()) {
                    Text("Cancel", color = mutedColor)
                }
            }
        }
    }
}

@Composable
private fun AccessibilityPrivacyView(
    accent: Color,
    surface: Color,
    cardColor: Color,
    borderColor: Color,
    textColor: Color,
    mutedColor: Color,
    onBack: () -> Unit
) {
    val context = LocalContext.current

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Surface(
            color = surface,
            shape = RoundedCornerShape(20.dp),
            border = BorderStroke(1.dp, borderColor),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Default.Shield, contentDescription = null, tint = ForestEmerald)
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = "Accessibility Privacy & Data",
                        color = textColor,
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Bold
                    )
                }

                Text(
                    text = "What is NOT collected by Accessibility:\n" +
                        "• Never collects passwords or typed text (no keylogging).\n" +
                        "• Never reads messages or notifications for unrelated purposes.\n" +
                        "• Never captures screenshots or screen contents.\n" +
                        "• Never sends Accessibility events, installed app lists, usage stats, or blocking logs to any app owner, admin, or remote telemetry server.\n\n" +
                        "What stays on device:\n" +
                        "• Foreground app package checks happen only during an active Focus session, and session state/stats stay in local device storage.\n\n" +
                        "AI Tutor disclosure:\n" +
                        "• AI Tutor is separate. Messages or documents you send in AI Tutor are transmitted to your chosen AI provider (Gemini, OpenAI, Groq, OpenRouter, or Custom endpoint) to generate responses, not to any app owner server.",
                    color = mutedColor,
                    fontSize = 13.sp,
                    lineHeight = 20.sp
                )

                OutlinedButton(
                    onClick = {
                        try {
                            context.startActivity(
                                Intent(
                                    Intent.ACTION_VIEW,
                                    android.net.Uri.parse(PRIVACY_POLICY_URL)
                                )
                            )
                        } catch (_: Exception) {
                        }
                    },
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Text(
                        "Open Full Privacy Policy",
                        color = accent,
                        fontSize = 12.sp
                    )
                }

                Button(
                    onClick = onBack,
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = accent,
                        contentColor = Color(0xFF061018)
                    )
                ) {
                    Text("Back", fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}

@Composable
private fun AccessibilityDisableGuideView(
    accent: Color,
    surface: Color,
    cardColor: Color,
    borderColor: Color,
    textColor: Color,
    mutedColor: Color,
    onBack: () -> Unit,
    onOpenSettings: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Surface(
            color = surface,
            shape = RoundedCornerShape(20.dp),
            border = BorderStroke(1.dp, borderColor),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = "Disable Accessibility Manually",
                    color = textColor,
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = "When a Focus session ends, blocking stops immediately while your Android Accessibility setting remains under your manual control.\n\n" +
                        "To turn it off anytime:\n" +
                        "1. Open Android Settings > Accessibility.\n" +
                        "2. Select Smart Focus AI.\n" +
                        "3. Switch Use Smart Focus AI off.",
                    color = mutedColor,
                    fontSize = 13.sp,
                    lineHeight = 20.sp
                )

                Button(
                    onClick = onOpenSettings,
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = accent,
                        contentColor = Color(0xFF061018)
                    )
                ) {
                    Text("Open Android Accessibility Settings", fontWeight = FontWeight.Bold)
                }

                TextButton(onClick = onBack, modifier = Modifier.fillMaxWidth()) {
                    Text("Back to Focus", color = mutedColor)
                }
            }
        }
    }
}

@Composable
private fun FocusCompletionView(
    completedMinutes: Int,
    blockedAppsCount: Int,
    todayFocusSeconds: Int,
    todayCompletedSessions: Int,
    accent: Color,
    surface: Color,
    cardColor: Color,
    borderColor: Color,
    textColor: Color,
    mutedColor: Color,
    onDone: () -> Unit,
    onStartAnother: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState()),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Surface(
            color = surface,
            shape = RoundedCornerShape(24.dp),
            border = BorderStroke(1.dp, ForestEmerald.copy(alpha = 0.55f)),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(20.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Icon(
                    Icons.Default.CheckCircle,
                    contentDescription = null,
                    tint = ForestEmerald,
                    modifier = Modifier.size(52.dp)
                )

                Text(
                    text = "Excellent Work!",
                    color = textColor,
                    fontSize = 24.sp,
                    fontWeight = FontWeight.Bold
                )

                Text(
                    text = "You completed your focus session. Great job staying committed to your goal.",
                    color = mutedColor,
                    fontSize = 13.sp,
                    textAlign = TextAlign.Center
                )

                Surface(
                    color = cardColor,
                    shape = RoundedCornerShape(16.dp),
                    border = BorderStroke(1.dp, borderColor),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        CompletionStatRow("Completed Duration", "$completedMinutes min", accent)
                        CompletionStatRow("Status", "Completed", ForestEmerald)
                        CompletionStatRow("Apps Kept Blocked", "$blockedAppsCount unselected apps", textColor)
                        CompletionStatRow(
                            "Today's Total Focus",
                            DigitalWellbeingUsage.formatDurationShort(todayFocusSeconds * 1000L),
                            accent
                        )
                        CompletionStatRow("Completed Sessions Today", "$todayCompletedSessions", textColor)
                    }
                }

                Button(
                    onClick = onStartAnother,
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = accent,
                        contentColor = Color(0xFF061018)
                    )
                ) {
                    Text("Start Another Session", fontWeight = FontWeight.Bold)
                }

                OutlinedButton(
                    onClick = onDone,
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Text("Done", color = textColor)
                }
            }
        }
    }
}

@Composable
private fun CompletionStatRow(label: String, value: String, valueColor: Color) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(text = label, color = TextMuted, fontSize = 12.sp)
        Text(text = value, color = valueColor, fontSize = 12.sp, fontWeight = FontWeight.Bold)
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
            modifier = Modifier.size(34.dp)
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
            modifier = Modifier.size(160.dp),
            contentScale = ContentScale.Fit
        )

        Spacer(Modifier.height(16.dp))

        Text(
            text = "SMART FOCUS AI",
            color = Color.White,
            fontSize = 24.sp,
            fontWeight = FontWeight.ExtraBold,
            letterSpacing = 2.sp
        )
    }
}

@Composable
fun DailyRoutinePage(
    tasks: List<RoutineTask>,
    taskText: String,
    taskTimeLabel: String,
    taskDurationMin: Int,
    selectedSection: String,
    accent: Color,
    scheduleHour: String,
    scheduleMinute: String,
    scheduleDuration: Int,
    scheduleEnabled: Boolean,
    surface: Color,
    cardColor: Color,
    borderColor: Color,
    textColor: Color,
    mutedColor: Color,
    onTaskTextChange: (String) -> Unit,
    onTaskTimeLabelChange: (String) -> Unit,
    onTaskDurationChange: (Int) -> Unit,
    onSectionChange: (String) -> Unit,
    onAddTask: () -> Unit,
    onAddTemplateTask: (String, String, String, Int) -> Unit,
    onTaskChange: (Int, Boolean) -> Unit,
    onEditTaskTitle: (Int, String, String, Int) -> Unit,
    onDeleteTask: (Int) -> Unit,
    onHourChange: (String) -> Unit,
    onMinuteChange: (String) -> Unit,
    onDurationChange: (Int) -> Unit,
    onSchedule: () -> Unit,
    onCancelSchedule: () -> Unit
) {
    var editingIndex by remember { mutableStateOf<Int?>(null) }
    var editTitle by remember { mutableStateOf("") }
    var editTime by remember { mutableStateOf("") }
    var editDur by remember { mutableIntStateOf(25) }

    val completedCount = tasks.count { it.done }
    val progressRatio = if (tasks.isNotEmpty()) {
        completedCount.toFloat() / tasks.size.toFloat()
    } else {
        0f
    }
    val upcomingTask = tasks.firstOrNull { !it.done }

    val sectionTasks = tasks.indices.filter { tasks[it].section == selectedSection }

    if (editingIndex != null && editingIndex in tasks.indices) {
        AlertDialog(
            onDismissRequest = { editingIndex = null },
            containerColor = surface,
            title = { Text("Edit Routine Task", color = textColor) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = editTitle,
                        onValueChange = { editTitle = it },
                        label = { Text("Task title") },
                        singleLine = true
                    )
                    OutlinedTextField(
                        value = editTime,
                        onValueChange = { editTime = it },
                        label = { Text("Time (optional, e.g. 08:30 AM)") },
                        singleLine = true
                    )
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        val idx = editingIndex
                        if (idx != null && idx in tasks.indices) {
                            onEditTaskTitle(idx, editTitle, editTime, editDur)
                        }
                        editingIndex = null
                    }
                ) {
                    Text("Save", color = accent)
                }
            },
            dismissButton = {
                TextButton(onClick = { editingIndex = null }) {
                    Text("Cancel", color = mutedColor)
                }
            }
        )
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        verticalArrangement = Arrangement.spacedBy(10.dp),
        contentPadding = PaddingValues(bottom = 18.dp)
    ) {
        item {
            Surface(
                color = surface,
                shape = RoundedCornerShape(18.dp),
                border = BorderStroke(1.dp, borderColor),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Routine Progress",
                            color = textColor,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = "$completedCount / ${tasks.size} done",
                            color = accent,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }

                    LinearProgressIndicator(
                        progress = { progressRatio },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(7.dp)
                            .clip(RoundedCornerShape(99.dp)),
                        color = accent,
                        trackColor = cardColor
                    )

                    if (upcomingTask != null) {
                        Text(
                            text = "Upcoming: ${upcomingTask.title}" +
                                if (upcomingTask.timeLabel.isNotBlank()) " • ${upcomingTask.timeLabel}" else " • ${upcomingTask.durationMinutes}m",
                            color = mutedColor,
                            fontSize = 12.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }

        item {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(surface, RoundedCornerShape(14.dp))
                    .border(1.dp, borderColor, RoundedCornerShape(14.dp))
                    .padding(4.dp),
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                listOf("Morning", "Afternoon", "Evening", "Night").forEach { section ->
                    val active = selectedSection == section
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(10.dp))
                            .background(if (active) accent.copy(alpha = 0.2f) else Color.Transparent)
                            .clickable { onSectionChange(section) }
                            .padding(vertical = 8.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = section,
                            color = if (active) accent else mutedColor,
                            fontSize = 11.sp,
                            fontWeight = if (active) FontWeight.Bold else FontWeight.Medium
                        )
                    }
                }
            }
        }

        item {
            Surface(
                color = surface,
                shape = RoundedCornerShape(16.dp),
                border = BorderStroke(1.dp, borderColor),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedTextField(
                        value = taskText,
                        onValueChange = onTaskTextChange,
                        modifier = Modifier.fillMaxWidth(),
                        label = { Text("New task") },
                        singleLine = true
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        OutlinedTextField(
                            value = taskTimeLabel,
                            onValueChange = onTaskTimeLabelChange,
                            modifier = Modifier.weight(1f),
                            label = { Text("Time (e.g. 07:00)") },
                            singleLine = true
                        )

                        listOf(15, 25, 45).forEach { dur ->
                            FilterChip(
                                selected = taskDurationMin == dur,
                                onClick = { onTaskDurationChange(dur) },
                                label = { Text("${dur}m", fontSize = 11.sp) }
                            )
                        }
                    }

                    Button(
                        onClick = onAddTask,
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(12.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = accent,
                            contentColor = Color(0xFF061018)
                        )
                    ) {
                        Text("Add Task", fontWeight = FontWeight.Bold)
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        OutlinedButton(
                            onClick = { onAddTemplateTask("Morning", "Deep Study Block", "07:30", 45) },
                            modifier = Modifier.weight(1f),
                            contentPadding = PaddingValues(horizontal = 6.dp, vertical = 4.dp)
                        ) {
                            Text("+ Study Template", color = accent, fontSize = 10.sp)
                        }
                        OutlinedButton(
                            onClick = { onAddTemplateTask("Evening", "Review & Notes", "18:30", 25) },
                            modifier = Modifier.weight(1f),
                            contentPadding = PaddingValues(horizontal = 6.dp, vertical = 4.dp)
                        ) {
                            Text("+ Review Template", color = accent, fontSize = 10.sp)
                        }
                    }
                }
            }
        }

        if (sectionTasks.isEmpty()) {
            item {
                Surface(
                    color = surface,
                    shape = RoundedCornerShape(14.dp),
                    border = BorderStroke(1.dp, borderColor),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = "No tasks in $selectedSection.",
                        color = mutedColor,
                        fontSize = 12.sp,
                        modifier = Modifier.padding(14.dp)
                    )
                }
            }
        } else {
            items(sectionTasks, key = { it }) { index ->
                val task = tasks[index]
                Surface(
                    color = cardColor,
                    shape = RoundedCornerShape(14.dp),
                    border = BorderStroke(1.dp, borderColor),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Checkbox(
                            checked = task.done,
                            onCheckedChange = { onTaskChange(index, it) },
                            colors = CheckboxDefaults.colors(checkedColor = accent)
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = task.title,
                                color = if (task.done) mutedColor else textColor,
                                fontSize = 14.sp,
                                fontWeight = FontWeight.Medium
                            )
                            Text(
                                text = buildString {
                                    if (task.timeLabel.isNotBlank()) append(task.timeLabel)
                                    if (task.timeLabel.isNotBlank()) append(" • ")
                                    append("${task.durationMinutes} min")
                                },
                                color = mutedColor,
                                fontSize = 11.sp
                            )
                        }
                        IconButton(
                            onClick = {
                                editingIndex = index
                                editTitle = task.title
                                editTime = task.timeLabel
                                editDur = task.durationMinutes
                            }
                        ) {
                            Icon(Icons.Default.Edit, contentDescription = "Edit", tint = mutedColor, modifier = Modifier.size(18.dp))
                        }
                        IconButton(onClick = { onDeleteTask(index) }) {
                            Icon(Icons.Default.Delete, contentDescription = "Delete", tint = Color(0xFFFF7777), modifier = Modifier.size(18.dp))
                        }
                    }
                }
            }
        }

        item {
            Surface(
                color = surface,
                shape = RoundedCornerShape(16.dp),
                border = BorderStroke(1.dp, borderColor),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = "Daily Reminder Schedule",
                        color = accent,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedTextField(
                            value = scheduleHour,
                            onValueChange = onHourChange,
                            modifier = Modifier.weight(1f),
                            label = { Text("Hour (0-23)") },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number)
                        )
                        Text(":", color = textColor)
                        OutlinedTextField(
                            value = scheduleMinute,
                            onValueChange = onMinuteChange,
                            modifier = Modifier.weight(1f),
                            label = { Text("Minute (0-59)") },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number)
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        listOf(5, 15, 25, 30, 45, 60).forEach { minutes ->
                            TextButton(
                                onClick = { onDurationChange(minutes) },
                                contentPadding = PaddingValues(horizontal = 4.dp)
                            ) {
                                Text(
                                    text = if (scheduleDuration == minutes) "${minutes}m ✓" else "${minutes}m",
                                    color = if (scheduleDuration == minutes) accent else mutedColor,
                                    fontSize = 11.sp
                                )
                            }
                        }
                    }

                    Button(
                        onClick = onSchedule,
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(12.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = accent,
                            contentColor = Color(0xFF061018)
                        )
                    ) {
                        Text(
                            if (scheduleEnabled) "Update Daily Schedule" else "Set Daily Schedule",
                            fontWeight = FontWeight.Bold
                        )
                    }

                    if (scheduleEnabled) {
                        Text(
                            text = "Daily reminder scheduled. Timer will not start automatically.",
                            color = mutedColor,
                            fontSize = 11.sp
                        )
                        TextButton(onClick = onCancelSchedule) {
                            Text("Cancel Schedule", color = Color(0xFFFF7777), fontSize = 12.sp)
                        }
                    }
                }
            }
        }
    }
}
