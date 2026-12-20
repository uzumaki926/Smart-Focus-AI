package com.smartfocusai.app

import android.Manifest
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.provider.Settings
import android.widget.Toast
import androidx.core.content.ContextCompat
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Code
import androidx.compose.material.icons.filled.Contacts
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.LocalFireDepartment
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.MenuBook
import androidx.compose.material.icons.filled.NotificationsOff
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Science
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.Sms
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.LocalLifecycleOwner
import kotlinx.coroutines.delay
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

internal val defaultRestrictedPackages = setOf(
    "com.instagram.android",
    "com.facebook.katana",
    "com.facebook.lite",
    "com.google.android.youtube",
    "com.zhiliaoapp.musically",
    "com.ss.android.ugc.trill",
    "com.snapchat.android",
    "com.twitter.android"
)

data class FocusPresetRequest(
    val id: Long,
    val durationMinutes: Int,
    val label: String
)

private enum class FocusSubScreen {
    TIMER,
    A11Y_INTRO,
    A11Y_PRIVACY,
    A11Y_DISABLE,
    COMPLETED,
    HISTORY
}

/**
 * Dedicated "Botanical Studio" palette for the Focus Timer tab — harmonized with FocusPalette:
 * Mist Linen canvas, Pure Studio White cards, Deep Botanical Teal hero, Warm Marigold highlight,
 * and Forest-Obsidian core ink.
 */
private object FocusPaper {
    val Bg: Color get() = FocusPalette.Bg
    val Surface: Color get() = FocusPalette.Surface
    val Sand: Color get() = FocusPalette.CardSoft
    val SandDeep: Color get() = FocusPalette.Border
    val WhiteCard: Color get() = FocusPalette.Card
    val TooltipBg: Color get() = FocusPalette.TooltipBg

    val Coral: Color get() = FocusPalette.Coral
    val CoralMid: Color get() = FocusPalette.CoralMid
    val CoralSoft: Color get() = FocusPalette.CoralSoft
    val CoralWash: Color get() = FocusPalette.CoralWash
    val CoralMutedText: Color get() = FocusPalette.CoralMutedText
    val Marigold: Color get() = FocusPalette.Marigold

    val Ink: Color get() = FocusPalette.Ink
    val InkPill: Color get() = FocusPalette.InkPill
    val TextPrimary: Color get() = FocusPalette.TextPrimary
    val TextSecondary: Color get() = FocusPalette.TextSecondary
    val TextMuted: Color get() = FocusPalette.TextMuted

    val Violet: Color get() = FocusPalette.Violet
    val VioletLight: Color get() = FocusPalette.VioletLight
    val Emerald: Color get() = FocusPalette.Emerald
    val Amber: Color get() = FocusPalette.Amber
    val Rose: Color get() = FocusPalette.Rose
}

private fun formatEditorialDuration(totalMinutes: Int): String {
    val safe = totalMinutes.coerceAtLeast(0)
    val hrs = safe / 60
    val mins = safe % 60
    return when {
        hrs == 0 -> "${mins}min"
        mins == 0 -> "${hrs}hr"
        else -> "${hrs}hr ${mins}min"
    }
}

private fun formatMixedDurationText(
    totalMinutes: Int,
    numSizeSp: Float,
    unitSizeSp: Float,
    numColor: Color,
    unitColor: Color = numColor
): AnnotatedString {
    val safe = totalMinutes.coerceAtLeast(0)
    val hrs = safe / 60
    val mins = safe % 60
    return buildAnnotatedString {
        if (hrs > 0) {
            withStyle(SpanStyle(color = numColor, fontSize = numSizeSp.sp, fontWeight = FontWeight.ExtraBold)) {
                append("$hrs")
            }
            withStyle(SpanStyle(color = unitColor, fontSize = unitSizeSp.sp, fontWeight = FontWeight.Bold)) {
                append("hr")
            }
            if (mins > 0) append(" ")
        }
        if (mins > 0 || hrs == 0) {
            withStyle(SpanStyle(color = numColor, fontSize = numSizeSp.sp, fontWeight = FontWeight.ExtraBold)) {
                append("$mins")
            }
            withStyle(SpanStyle(color = unitColor, fontSize = unitSizeSp.sp, fontWeight = FontWeight.Bold)) {
                append("min")
            }
        }
    }
}

private data class WeeklyFocusBuckets(
    val minutesByDay: List<Int>,
    val todayIndex: Int
)

private fun buildCurrentWeekFocusBuckets(
    logs: List<FocusSessionRecord>,
    todayFocusSeconds: Int
): WeeklyFocusBuckets {
    val now = Calendar.getInstance()
    val dow = now.get(Calendar.DAY_OF_WEEK)
    val todayIdx = if (dow == Calendar.SUNDAY) 6 else (dow - Calendar.MONDAY).coerceIn(0, 6)

    val weekStart = Calendar.getInstance().apply {
        add(Calendar.DAY_OF_YEAR, -todayIdx)
        set(Calendar.HOUR_OF_DAY, 0)
        set(Calendar.MINUTE, 0)
        set(Calendar.SECOND, 0)
        set(Calendar.MILLISECOND, 0)
    }.timeInMillis

    val sums = IntArray(7)
    for (rec in logs) {
        val slot = localDayIndexOf(weekStart, rec.timestamp)
        if (slot in 0..6) {
            sums[slot] += rec.minutes.coerceAtLeast(0)
        }
    }
    val liveTodayMin = (todayFocusSeconds / 60).coerceAtLeast(0)
    if (liveTodayMin > sums[todayIdx]) {
        sums[todayIdx] = liveTodayMin
    }
    return WeeklyFocusBuckets(sums.toList(), todayIdx)
}

/**
 * Index (0..6) of the local calendar day [timestampMs] falls on, counting real local midnights
 * from [weekStartMs]. DST-safe: fixed 24h blocks drift by an hour twice a year and could file a
 * record into the wrong day's bucket. Returns -1 when the timestamp lies outside the week.
 */
private fun localDayIndexOf(weekStartMs: Long, timestampMs: Long): Int {
    val start = Calendar.getInstance().apply {
        timeInMillis = weekStartMs
        set(Calendar.HOUR_OF_DAY, 0)
        set(Calendar.MINUTE, 0)
        set(Calendar.SECOND, 0)
        set(Calendar.MILLISECOND, 0)
    }
    val target = Calendar.getInstance().apply {
        timeInMillis = timestampMs
        set(Calendar.HOUR_OF_DAY, 0)
        set(Calendar.MINUTE, 0)
        set(Calendar.SECOND, 0)
        set(Calendar.MILLISECOND, 0)
    }
    if (target.timeInMillis < start.timeInMillis) return -1
    var idx = 0
    while (idx < 7 && start.timeInMillis < target.timeInMillis) {
        start.add(Calendar.DAY_OF_YEAR, 1)
        idx++
    }
    return if (start.timeInMillis == target.timeInMillis) idx else -1
}

private fun buildSubjectMiniBars(
    logs: List<FocusSessionRecord>,
    subjectLabel: String,
    todayIdx: Int
): Pair<Int, List<Int>> {
    val matching = logs.filter { it.label.equals(subjectLabel, ignoreCase = true) }
    val totalMin = matching.sumOf { it.minutes.coerceAtLeast(0) }
    val weekStart = Calendar.getInstance().apply {
        add(Calendar.DAY_OF_YEAR, -todayIdx)
        set(Calendar.HOUR_OF_DAY, 0)
        set(Calendar.MINUTE, 0)
        set(Calendar.SECOND, 0)
        set(Calendar.MILLISECOND, 0)
    }.timeInMillis
    val sums = IntArray(7)
    for (rec in matching) {
        val slot = localDayIndexOf(weekStart, rec.timestamp)
        if (slot in 0..6) {
            sums[slot] += rec.minutes.coerceAtLeast(0)
        }
    }
    return totalMin to sums.toList()
}

private fun subjectIconFor(label: String): ImageVector {
    val low = label.lowercase()
    return when {
        low.contains("code") || low.contains("dsa") || low.contains("prog") || low.contains("dev") -> Icons.Default.Code
        low.contains("sci") || low.contains("chem") || low.contains("phys") || low.contains("bio") || low.contains("lab") -> Icons.Default.Science
        else -> Icons.Default.MenuBook
    }
}

@Composable
internal fun FocusHubPage(
    slots: List<List<String>>,
    installedApps: List<InstalledApp>,
    restrictedInstalledCount: Int,
    pendingPreset: FocusPresetRequest?,
    onPresetConsumed: () -> Unit,
    onRequestEditSlot: (Int) -> Unit,
    onOpenSlotApp: (String) -> Unit,
    usingNewUi: Boolean = true,
    onToggleUiStyle: () -> Unit = {}
) {
    val context = LocalContext.current
    val haptic = LocalHapticFeedback.current

    var snapshot by remember { mutableStateOf(FocusSessionStore.getSnapshot(context)) }

    var subScreen by remember { mutableStateOf(FocusSubScreen.TIMER) }
    var previousSubScreen by remember { mutableStateOf(FocusSubScreen.TIMER) }
    var pendingStartAfterPermission by remember { mutableStateOf(false) }
    var permissionWarning by remember { mutableStateOf("") }

    var selectedMinutes by remember { mutableIntStateOf(snapshot.selectedDurationMinutes) }
    var selectedLabel by remember { mutableStateOf(snapshot.label) }
    var selectedBlockMode by remember { mutableStateOf(snapshot.blockMode) }
    var strictMode by remember { mutableStateOf(snapshot.strictMode) }

    var completionSummary by remember { mutableStateOf<FocusCompletionSummary?>(null) }
    var showOverflowMenu by remember { mutableStateOf(false) }
    // Saveable so a rotation doesn't close these pickers mid-choice (single boolean flags only).
    var showCustomDurationDialog by rememberSaveable { mutableStateOf(false) }
    var showGoalDialog by rememberSaveable { mutableStateOf(false) }
    var showCustomLabelDialog by rememberSaveable { mutableStateOf(false) }
    var showEndFocusConfirm by remember { mutableStateOf(false) }
    var subjectPickerExpanded by remember { mutableStateOf(false) }

    // 1.10: surface denied POST_NOTIFICATIONS state instead of only requesting it once, silently,
    // and then never mentioning it again. Re-checked on every syncFromStore() tick (existing 500ms
    // ticker below) so it reflects a grant made from system Settings without needing a restart.
    var notificationsDenied by remember {
        mutableStateOf(
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) !=
                PackageManager.PERMISSION_GRANTED
        )
    }
    var notificationsCardDismissed by rememberSaveable { mutableStateOf(false) }

    val presetDurations = listOf(5, 15, 25, 30, 45, 60, 90, 120)

    val selectedSlotPackages = slots.mapNotNull { it.firstOrNull() }.distinct()

    fun navigateTo(target: FocusSubScreen) {
        if (target != subScreen) {
            previousSubScreen = subScreen
            subScreen = target
        }
    }

    fun startFocusSession() {
        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
        AccessibilityHelper.invalidateAllowlistCache()
        snapshot = FocusSessionStore.startSession(
            context = context,
            durationMinutes = selectedMinutes,
            label = selectedLabel,
            blockMode = selectedBlockMode,
            strictMode = strictMode,
            blockingEnabled = false,
            blockedAppsCount = 0,
            screenLockEnabled = true
        )
        FocusTimerService.start(context)
        pendingStartAfterPermission = false
        permissionWarning = ""
        subScreen = FocusSubScreen.TIMER
    }

    var showA11yPrompt by remember { mutableStateOf(false) }

    fun requestStartFocus() {
        // Ask for the Accessibility Shield ONLY when a timer is started and it isn't enabled yet.
        // Already granted → start silently and never nag the user again.
        if (AccessibilityHelper.isEnabled(context)) {
            startFocusSession()
        } else {
            showA11yPrompt = true
        }
    }

    fun syncFromStore() {
        val expired = FocusSessionStore.reconcileIfExpired(context)
        if (expired != null) {
            FocusTimerService.showCompletionNotification(context, expired)
        }
        val latest = FocusSessionStore.getSnapshot(context)
        snapshot = latest
        if (latest.isActive) {
            selectedMinutes = latest.selectedDurationMinutes
            selectedLabel = latest.label
            selectedBlockMode = latest.blockMode
            strictMode = latest.strictMode
        }
        if (latest.completedBannerPending && latest.lastCompletion != null && subScreen != FocusSubScreen.COMPLETED) {
            completionSummary = latest.lastCompletion
            FocusSessionStore.clearCompletedBanner(context)
            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
            subScreen = FocusSubScreen.COMPLETED
        }
        val nowDenied = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) !=
            PackageManager.PERMISSION_GRANTED
        if (nowDenied != notificationsDenied) {
            notificationsDenied = nowDenied
            if (!nowDenied) notificationsCardDismissed = false
        }
    }

    // Apply cross-tab "Focus Now" presets from Routine or Daily Reminder notification
    LaunchedEffect(pendingPreset?.id) {
        if (pendingPreset != null) {
            if (!snapshot.isActive) {
                selectedMinutes = pendingPreset.durationMinutes.coerceIn(1, 360)
                if (pendingPreset.label.isNotBlank()) {
                    selectedLabel = pendingPreset.label.trim().take(32)
                }
                FocusSessionStore.savePreferencesSelection(
                    context = context,
                    durationMinutes = selectedMinutes,
                    label = selectedLabel,
                    blockMode = selectedBlockMode,
                    strictMode = strictMode
                )
            }
            subScreen = FocusSubScreen.TIMER
            onPresetConsumed()
        }
    }

    var overlayEnabled by remember { mutableStateOf(AccessibilityHelper.hasOverlayPermission(context)) }
    var isScreenPinned by remember { mutableStateOf(MainActivity.isScreenPinned(context)) }
    var showFullPrivacyPolicyDialog by rememberSaveable { mutableStateOf(false) }
    val essentialApps = remember { AccessibilityHelper.resolveEssentialQuickApps(context) }

    // Re-check optional Screen Lock Overlay permission when returning from Settings
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        overlayEnabled = AccessibilityHelper.hasOverlayPermission(context)
        isScreenPinned = MainActivity.isScreenPinned(context)
        // One-shot: returned from Accessibility Settings with the shield enabled → start the pending timer.
        if (pendingStartAfterPermission) {
            pendingStartAfterPermission = false
            if (AccessibilityHelper.isEnabled(context)) {
                startFocusSession()
            } else {
                // Returned without enabling → ask again instead of silently never starting.
                showA11yPrompt = true
            }
        }
        syncFromStore()
    }

    // Accessibility Shield prompt — shown only when a timer start needs the service.
    if (showA11yPrompt) {
        AlertDialog(
            onDismissRequest = { showA11yPrompt = false },
            containerColor = FocusPalette.Surface,
            title = { Text("Accessibility Shield Required", fontWeight = FontWeight.Bold) },
            text = {
                Text(
                    "The Accessibility Service is required to bring blocked apps back to the timer during a Focus session. " +
                        "Enable Smart Focus AI in Settings — the timer starts automatically when you return."
                )
            },
            confirmButton = {
                Button(onClick = {
                    showA11yPrompt = false
                    pendingStartAfterPermission = true
                    AccessibilityHelper.openSettings(context)
                }) { Text("Settings Kholein") }
            },
            dismissButton = {
                TextButton(onClick = {
                    showA11yPrompt = false
                    startFocusSession()
                }) { Text("Bina Shield Start") }
            }
        )
    }

    // Smooth ticker while on the Focus tab. Skipped entirely while the app is backgrounded so
    // an idle dashboard doesn't keep reading SharedPreferences every 500ms — ON_RESUME above
    // re-syncs the moment the app comes back.
    val tickerLifecycleOwner = LocalLifecycleOwner.current
    LaunchedEffect(Unit) {
        while (true) {
            delay(500L)
            if (tickerLifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)) {
                syncFromStore()
                isScreenPinned = MainActivity.isScreenPinned(context)
            }
        }
    }

    if (showFullPrivacyPolicyDialog) {
        FullPrivacyPolicyDialog(onDismiss = { showFullPrivacyPolicyDialog = false })
    }

    BackHandler(enabled = subScreen != FocusSubScreen.TIMER) {
        when (subScreen) {
            FocusSubScreen.COMPLETED, FocusSubScreen.HISTORY -> subScreen = FocusSubScreen.TIMER
            else -> subScreen = FocusSubScreen.TIMER
        }
    }

    when (subScreen) {
        FocusSubScreen.A11Y_INTRO, FocusSubScreen.A11Y_PRIVACY, FocusSubScreen.A11Y_DISABLE -> {
            subScreen = FocusSubScreen.TIMER
        }

        FocusSubScreen.COMPLETED -> {
            val summary = completionSummary ?: FocusCompletionSummary(
                minutes = selectedMinutes,
                label = selectedLabel,
                blockedAppsCount = 0,
                blockedAttempts = 0,
                strictMode = strictMode,
                todayFocusSeconds = snapshot.todayFocusSeconds,
                todayCompletedSessions = snapshot.todayCompletedSessions,
                currentStreakDays = snapshot.currentStreakDays
            )
            FocusCompletionView(
                summary = summary,
                dailyGoalMinutes = snapshot.dailyGoalMinutes,
                neo = usingNewUi,
                onDone = {
                    completionSummary = null
                    subScreen = FocusSubScreen.TIMER
                },
                onStartAnother = {
                    completionSummary = null
                    subScreen = FocusSubScreen.TIMER
                    requestStartFocus()
                }
            )
            return
        }

        FocusSubScreen.HISTORY -> {
            FocusHistoryView(
                snapshot = snapshot,
                neo = usingNewUi,
                onBack = { subScreen = FocusSubScreen.TIMER }
            )
            return
        }

        FocusSubScreen.TIMER -> Unit
    }

    val isRunning = snapshot.isActive && !snapshot.isPaused
    val isPaused = snapshot.isActive && snapshot.isPaused
    val displayedSeconds = if (snapshot.isActive) snapshot.remainingSeconds else selectedMinutes * 60
    val totalPlannedSeconds = if (snapshot.isActive) snapshot.plannedSeconds.coerceAtLeast(1) else (selectedMinutes * 60).coerceAtLeast(1)

    val remainingFraction = if (snapshot.isActive) {
        (displayedSeconds.toFloat() / totalPlannedSeconds.toFloat()).coerceIn(0f, 1f)
    } else {
        1f
    }
    val animatedRemaining by animateFloatAsState(
        targetValue = remainingFraction,
        animationSpec = tween(durationMillis = 420, easing = FastOutSlowInEasing),
        label = "editorial_ring_remaining"
    )
    val elapsedFraction = (1f - animatedRemaining).coerceIn(0f, 1f)

    val dayEpoch = rememberLocalDayEpoch()
    val sessionLogs = remember(
        snapshot.todayFocusSeconds,
        snapshot.totalCompletedSessions,
        FocusSessionStore.localLogsRevision(context)
    ) {
        FocusSessionStore.getSessionLogs(context)
    }
    val weeklyBuckets = remember(sessionLogs, snapshot.todayFocusSeconds, dayEpoch) {
        buildCurrentWeekFocusBuckets(sessionLogs, snapshot.todayFocusSeconds)
    }

    val todayMinutes = (snapshot.todayFocusSeconds / 60).coerceAtLeast(0)
    val goalTargetMin = snapshot.dailyGoalMinutes.coerceAtLeast(10)
    val goalPercent = ((snapshot.todayFocusSeconds.toFloat() / (goalTargetMin * 60f)) * 100f)
        .roundToInt()
        .coerceIn(0, 999)

    val isDeepLock = false // Legacy block modes are not used by the current screen-lock flow.

    val lockPillLabel = if (overlayEnabled) "Screen Lock" else "Overlay Off"
    val lockPillColor = if (overlayEnabled) FocusPaper.Emerald else FocusPaper.Amber

    // Dialogs
    if (showCustomDurationDialog) {
        CustomDurationDialog(
            initialMinutes = selectedMinutes,
            onDismiss = { showCustomDurationDialog = false },
            onConfirm = { mins ->
                selectedMinutes = mins
                FocusSessionStore.savePreferencesSelection(
                    context, mins, selectedLabel, selectedBlockMode, strictMode
                )
                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                showCustomDurationDialog = false
            }
        )
    }

    if (showGoalDialog) {
        DailyGoalPickerDialog(
            currentGoalMin = snapshot.dailyGoalMinutes,
            onDismiss = { showGoalDialog = false },
            onSelect = { mins ->
                FocusSessionStore.setDailyGoalMinutes(context, mins)
                syncFromStore()
                showGoalDialog = false
            }
        )
    }

    if (showCustomLabelDialog) {
        CustomLabelDialog(
            initialLabel = selectedLabel,
            onDismiss = { showCustomLabelDialog = false },
            onConfirm = { lbl ->
                selectedLabel = lbl
                FocusSessionStore.savePreferencesSelection(
                    context, selectedMinutes, lbl, selectedBlockMode, strictMode
                )
                showCustomLabelDialog = false
            }
        )
    }

    // Confirm before ending a session early (only reachable non-strict — the overflow menu
    // hides this item while Strict Focus is active, so the lock still runs to 00:00).
    if (showEndFocusConfirm) {
        AlertDialog(
            onDismissRequest = { showEndFocusConfirm = false },
            containerColor = FocusPalette.Surface,
            title = { Text("End Focus Session?", fontWeight = FontWeight.Bold) },
            text = {
                Text("Abhi tak ka focus time aaj ke hisaab se credit ho jayega aur session band ho jayega.")
            },
            confirmButton = {
                Button(
                    onClick = {
                        showEndFocusConfirm = false
                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                        val credited = FocusTimerService.endSession(context)
                        syncFromStore()
                        if (credited > 0) {
                            Toast.makeText(
                                context,
                                "Session ended · ${credited} min credited",
                                Toast.LENGTH_SHORT
                            ).show()
                        } else {
                            Toast.makeText(context, "Session ended", Toast.LENGTH_SHORT).show()
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = FocusPaper.Coral)
                ) { Text("End Karein") }
            },
            dismissButton = {
                TextButton(onClick = { showEndFocusConfirm = false }) { Text("Wapas") }
            }
        )
    }

    // =========================================================================
    // NEO ACTIVE FOCUS VIEW — Step 2b. Same session snapshot, same controls
    // (strict pause gate, pin lock, pause/resume, +5m, End Focus overflow) on
    // Neo surfaces. Classic view below stays untouched.
    // =========================================================================
    if (snapshot.isActive && usingNewUi) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(bottom = 14.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            // Top bar: Circular History | Subject Pill | Overflow (+ End Focus)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Box(
                    modifier = Modifier
                        .size(42.dp)
                        .clip(CircleShape)
                        .background(FocusPaper.Sand)
                        .clickable { navigateTo(FocusSubScreen.HISTORY) },
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Default.History,
                        contentDescription = "Session History",
                        tint = FocusPaper.TextPrimary,
                        modifier = Modifier.size(19.dp)
                    )
                }

                Row(
                    modifier = Modifier
                        .weight(1f, fill = false)
                        .padding(horizontal = 10.dp)
                        .clip(RoundedCornerShape(99.dp))
                        .background(FocusPaper.Sand)
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    CoralGridEmblem(size = 15.dp)
                    Text(
                        text = selectedLabel,
                        color = FocusPaper.TextPrimary,
                        fontSize = 13.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                FocusOverflowMenuButton(
                    expanded = showOverflowMenu,
                    onExpandedChange = { showOverflowMenu = it },
                    onOpenOverlaySettings = { AccessibilityHelper.openOverlaySettings(context) },
                    onOpenDailyGoal = { showGoalDialog = true },
                    onOpenPrivacy = { showFullPrivacyPolicyDialog = true },
                    usingNewUi = usingNewUi,
                    onToggleUiStyle = onToggleUiStyle,
                    endFocusVisible = snapshot.isActive && !snapshot.strictMode,
                    onEndFocus = { showEndFocusConfirm = true }
                )
            }

            // Nudge banner if running without optional Screen Lock Overlay
            if (!overlayEnabled) {
                Surface(
                    color = FocusPalette.MarigoldWash,
                    shape = RoundedCornerShape(16.dp),
                    border = BorderStroke(1.dp, FocusPaper.Amber.copy(alpha = 0.4f)),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { AccessibilityHelper.openOverlaySettings(context) }
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(Icons.Default.Info, contentDescription = null, tint = FocusPaper.Amber, modifier = Modifier.size(16.dp))
                        Text(
                            text = "Tap here to allow the optional Focus Lock overlay when you leave the timer.",
                            color = FocusPalette.Amber,
                            fontSize = 11.sp,
                            lineHeight = 15.sp,
                            fontWeight = FontWeight.Medium
                        )
                    }
                }
            }

            Spacer(Modifier.height(2.dp))

            // Hero Dual Concentric Coral Ring + Solid Black Core Timer
            val badgeText = when {
                isPaused -> "Paused · Tap Resume"
                snapshot.strictMode -> "Strict · Ends ${formatEndClockTime(displayedSeconds)}"
                else -> "Session ${snapshot.todayCompletedSessions + 1} · Ends ${formatEndClockTime(displayedSeconds)}"
            }
            EditorialFocusTimerDial(
                displayedSeconds = displayedSeconds,
                remainingFraction = animatedRemaining,
                subPillText = badgeText,
                ringSizeDp = 266.dp,
                isPaused = isPaused,
                isStrict = snapshot.strictMode,
                extraNote = if (snapshot.addedSeconds > 0) "+${snapshot.addedSeconds / 60}m added" else null
            )

            // Motivational card — Neo surface
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(22.dp))
                    .background(FocusPalette.Card)
                    .border(1.dp, FocusPalette.Border, RoundedCornerShape(22.dp))
                    .padding(horizontal = 20.dp, vertical = 18.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                Text(
                    text = when {
                        isPaused -> "Catch your breath!"
                        snapshot.strictMode -> "Deep lock engaged!"
                        else -> "You’re doing great!"
                    },
                    color = FocusPaper.TextPrimary,
                    fontSize = 19.sp,
                    fontWeight = FontWeight.ExtraBold,
                    textAlign = TextAlign.Center
                )
                Text(
                    text = when {
                        isPaused -> "Tap Resume below whenever you’re ready to jump back in."
                        isScreenPinned -> "Screen pinned · use Android’s unpin gesture if needed."
                        overlayEnabled -> "Screen Lock active · Stay focused until the timer finishes."
                        else -> "Stay in the zone. Amazing things happen when you focus."
                    },
                    color = FocusPaper.TextMuted,
                    fontSize = 12.5.sp,
                    lineHeight = 18.sp,
                    textAlign = TextAlign.Center
                )
            }

            // Neo controls deck — glass surface, identical control logic
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(28.dp))
                    .background(FocusPalette.Card)
                    .border(1.dp, FocusPalette.Border, RoundedCornerShape(28.dp))
            ) {
                // Progress strip across top of deck
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 20.dp, end = 20.dp, top = 16.dp)
                        .height(7.dp)
                        .clip(RoundedCornerShape(99.dp))
                        .background(FocusPaper.Sand)
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxHeight()
                            .fillMaxWidth(elapsedFraction.coerceIn(0.03f, 1f))
                            .clip(RoundedCornerShape(99.dp))
                            .background(FocusPalette.MarigoldPillBrush)
                    )
                }

                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp, vertical = 18.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceEvenly,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        // Left Circle: Screen Pinning toggle
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(60.dp)
                                    .clip(CircleShape)
                                    .background(FocusPaper.Ink)
                                    .border(
                                        width = if (isScreenPinned) 2.5.dp else 0.dp,
                                        color = if (isScreenPinned) FocusPaper.WhiteCard else Color.Transparent,
                                        shape = CircleShape
                                    )
                                    .clickable {
                                        if (isScreenPinned) {
                                            if (snapshot.strictMode) {
                                                Toast.makeText(
                                                    context,
                                                    "Strict Mode — unpins automatically when timer ends.",
                                                    Toast.LENGTH_SHORT
                                                ).show()
                                            } else {
                                                MainActivity.releaseScreenPinIfActive(forAllowedLaunch = false)
                                                isScreenPinned = false
                                            }
                                        } else if (MainActivity.requestScreenPin(context)) {
                                            isScreenPinned = true
                                        }
                                    },
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Shield,
                                    contentDescription = "Pin Screen",
                                    tint = if (isScreenPinned) FocusPaper.Marigold else Color.White,
                                    modifier = Modifier.size(24.dp)
                                )
                            }
                            Text(
                                text = if (isScreenPinned) "Pinned ✓" else "Pin Lock",
                                color = FocusPaper.TextPrimary,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                        }

                        // Center HUGE Circle: Pause / Resume / Strict Locked
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(76.dp)
                                    .clip(CircleShape)
                                    .background(FocusPaper.Ink)
                                    .clickable {
                                        when {
                                            isRunning && snapshot.strictMode -> {
                                                Toast.makeText(
                                                    context,
                                                    "Strict Mode — Pause is locked until 00:00.",
                                                    Toast.LENGTH_SHORT
                                                ).show()
                                            }
                                            isRunning -> {
                                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                                FocusTimerService.pause(context)
                                                syncFromStore()
                                            }
                                            isPaused -> {
                                                // Resume directly without ever sending the user back to the
                                                // Accessibility / Display Over Other Apps setup screen!
                                                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                                FocusTimerService.resume(context)
                                                syncFromStore()
                                            }
                                        }
                                    },
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = when {
                                        isRunning && snapshot.strictMode -> Icons.Default.Lock
                                        isRunning -> Icons.Default.Pause
                                        else -> Icons.Default.PlayArrow
                                    },
                                    contentDescription = when {
                                        isRunning && snapshot.strictMode -> "Strict Locked"
                                        isRunning -> "Pause"
                                        else -> "Resume"
                                    },
                                    tint = FocusPaper.Marigold,
                                    modifier = Modifier.size(32.dp)
                                )
                            }
                            Text(
                                text = when {
                                    isRunning && snapshot.strictMode -> "Strict"
                                    isRunning -> "Pause"
                                    else -> "Resume"
                                },
                                color = FocusPaper.TextPrimary,
                                fontSize = 12.5.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }

                        // Right Circle: +5m Extend (End Focus intentionally omitted — unlocks at 00:00)
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(60.dp)
                                    .clip(CircleShape)
                                    .background(FocusPaper.Ink)
                                    .clickable {
                                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                        val added = FocusTimerService.addTime(context, 300)
                                        syncFromStore()
                                        if (added) {
                                            Toast.makeText(context, "Added 5 minutes", Toast.LENGTH_SHORT).show()
                                        } else {
                                            Toast.makeText(context, "Session already ended", Toast.LENGTH_SHORT).show()
                                        }
                                    },
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Add,
                                    contentDescription = "Add 5 minutes",
                                    tint = Color.White,
                                    modifier = Modifier.size(26.dp)
                                )
                            }
                            Text(
                                text = "+5 min",
                                color = FocusPaper.TextPrimary,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }

                    Text(
                        text = if (snapshot.strictMode) {
                            "Strict Focus · Unlocks automatically at 00:00"
                        } else {
                            "Focus Active · Unlocks automatically at 00:00"
                        },
                        color = FocusPaper.CoralMutedText,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Medium,
                        textAlign = TextAlign.Center
                    )
                }
            }

            // Lock Readiness Status Strip
            Surface(
                color = if (overlayEnabled) FocusPaper.Surface else FocusPalette.MarigoldWash,
                shape = RoundedCornerShape(16.dp),
                border = BorderStroke(
                    1.dp,
                    if (overlayEnabled) FocusPaper.SandDeep else FocusPaper.Amber.copy(alpha = 0.45f)
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable {
                        if (!overlayEnabled) {
                            AccessibilityHelper.openOverlaySettings(context)
                        } else {
                            Toast.makeText(
                                context,
                                "Screen Lock Overlay is active. Tap Pin Lock for optional Android screen pinning.",
                                Toast.LENGTH_SHORT
                            ).show()
                        }
                    }
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(8.dp)
                            .clip(CircleShape)
                            .background(if (overlayEnabled) FocusPaper.Emerald else FocusPaper.Amber)
                    )
                    Text(
                        text = if (overlayEnabled) {
                            "Focus overlay available · screen pinning is separate"
                        } else {
                            "Tap to enable Screen Lock Overlay (optional)"
                        },
                        color = if (overlayEnabled) FocusPaper.TextSecondary else FocusPalette.Amber,
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            // Always-accessible Essentials + 6 Study Slots
            FocusAppsAndEssentialsCard(
                essentialApps = essentialApps,
                slots = slots,
                installedApps = installedApps,
                selectedSlotCount = selectedSlotPackages.size,
                isDeepLock = isDeepLock,
                isSessionActive = true,
                onOpenEssential = { app ->
                    if (!AccessibilityHelper.launchEssentialApp(context, app.id, app.packageName)) {
                        Toast.makeText(context, "Could not open ${app.label}", Toast.LENGTH_SHORT).show()
                    }
                },
                onOpenSlotApp = onOpenSlotApp,
                onRequestEditSlot = onRequestEditSlot
            )
        }
        return
    }

    // -------------------------------------------------------------------------
    // ACTIVE / PAUSED FOCUS VIEW (Editorial Phone-3 Full-Focus Screen)
    // -------------------------------------------------------------------------
    if (snapshot.isActive) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(FocusPaper.Bg)
                .verticalScroll(rememberScrollState())
                .padding(bottom = 14.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            // Top bar: Circular History/Stats | Subject Pill | Circular ... Menu
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Box(
                    modifier = Modifier
                        .size(42.dp)
                        .clip(CircleShape)
                        .background(FocusPaper.Sand)
                        .clickable { navigateTo(FocusSubScreen.HISTORY) },
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Default.History,
                        contentDescription = "Session History",
                        tint = FocusPaper.TextPrimary,
                        modifier = Modifier.size(19.dp)
                    )
                }

                // Centered Subject Pill with tiny coral 2x2 grid emblem
                Row(
                    modifier = Modifier
                        .weight(1f, fill = false)
                        .padding(horizontal = 10.dp)
                        .clip(RoundedCornerShape(99.dp))
                        .background(FocusPaper.Sand)
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    CoralGridEmblem(size = 15.dp)
                    Text(
                        text = selectedLabel,
                        color = FocusPaper.TextPrimary,
                        fontSize = 13.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                FocusOverflowMenuButton(
                    expanded = showOverflowMenu,
                    onExpandedChange = { showOverflowMenu = it },
                    onOpenOverlaySettings = { AccessibilityHelper.openOverlaySettings(context) },
                    onOpenDailyGoal = { showGoalDialog = true },
                    onOpenPrivacy = { showFullPrivacyPolicyDialog = true },
                    usingNewUi = usingNewUi,
                    onToggleUiStyle = onToggleUiStyle,
                    endFocusVisible = snapshot.isActive && !snapshot.strictMode,
                    onEndFocus = { showEndFocusConfirm = true }
                )
            }

            // Nudge banner if running without optional Screen Lock Overlay
            if (!overlayEnabled) {
                Surface(
                    color = FocusPalette.MarigoldWash,
                    shape = RoundedCornerShape(16.dp),
                    border = BorderStroke(1.dp, FocusPaper.Amber.copy(alpha = 0.4f)),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { AccessibilityHelper.openOverlaySettings(context) }
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(Icons.Default.Info, contentDescription = null, tint = FocusPaper.Amber, modifier = Modifier.size(16.dp))
                        Text(
                            text = "Tap here to allow the optional Focus Lock overlay when you leave the timer.",
                            color = FocusPalette.Amber,
                            fontSize = 11.sp,
                            lineHeight = 15.sp,
                            fontWeight = FontWeight.Medium
                        )
                    }
                }
            }

            Spacer(Modifier.height(2.dp))

            // Hero Dual Concentric Coral Ring + Solid Black Core Timer
            val badgeText = when {
                isPaused -> "Paused · Tap Resume"
                snapshot.strictMode -> "Strict · Ends ${formatEndClockTime(displayedSeconds)}"
                else -> "Session ${snapshot.todayCompletedSessions + 1} · Ends ${formatEndClockTime(displayedSeconds)}"
            }
            EditorialFocusTimerDial(
                displayedSeconds = displayedSeconds,
                remainingFraction = animatedRemaining,
                subPillText = badgeText,
                ringSizeDp = 266.dp,
                isPaused = isPaused,
                isStrict = snapshot.strictMode,
                extraNote = if (snapshot.addedSeconds > 0) "+${snapshot.addedSeconds / 60}m added" else null
            )

            // Motivational Warm Beige Card
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(22.dp))
                    .background(FocusPaper.Surface)
                    .padding(horizontal = 20.dp, vertical = 18.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                Text(
                    text = when {
                        isPaused -> "Catch your breath!"
                        snapshot.strictMode -> "Deep lock engaged!"
                        else -> "You’re doing great!"
                    },
                    color = FocusPaper.TextPrimary,
                    fontSize = 19.sp,
                    fontWeight = FontWeight.ExtraBold,
                    textAlign = TextAlign.Center
                )
                    Text(
                        text = when {
                            isPaused -> "Tap Resume below whenever you’re ready to jump back in."
                            isScreenPinned -> "Screen pinned · use Android’s unpin gesture if needed."
                            overlayEnabled -> "Screen Lock active · Stay focused until the timer finishes."
                            else -> "Stay in the zone. Amazing things happen when you focus."
                        },
                    color = FocusPaper.TextMuted,
                    fontSize = 12.5.sp,
                    lineHeight = 18.sp,
                    textAlign = TextAlign.Center
                )
            }

            // Signature Scalloped Wave Progress Bar + Terracotta Bottom Action Panel
            // Active Botanical Canopy Controls Deck (strict zero-stop lock until 00:00)
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(28.dp))
                    .background(FocusPalette.BotanicalHeroBrush)
            ) {
                // Sleek architectural pill progress strip across top of deck
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 20.dp, end = 20.dp, top = 16.dp)
                        .height(7.dp)
                        .clip(RoundedCornerShape(99.dp))
                        .background(Color.White.copy(alpha = 0.16f))
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxHeight()
                            .fillMaxWidth(elapsedFraction.coerceIn(0.03f, 1f))
                            .clip(RoundedCornerShape(99.dp))
                            .background(FocusPalette.MarigoldPillBrush)
                    )
                }

                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp, vertical = 18.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceEvenly,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        // Left Circle: Screen Pinning toggle
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(60.dp)
                                    .clip(CircleShape)
                                    .background(FocusPaper.Ink)
                                    .border(
                                        width = if (isScreenPinned) 2.5.dp else 0.dp,
                                        color = if (isScreenPinned) FocusPaper.WhiteCard else Color.Transparent,
                                        shape = CircleShape
                                    )
                                    .clickable {
                                        if (isScreenPinned) {
                                            if (snapshot.strictMode) {
                                                Toast.makeText(
                                                    context,
                                                    "Strict Mode — unpins automatically when timer ends.",
                                                    Toast.LENGTH_SHORT
                                                ).show()
                                            } else {
                                                MainActivity.releaseScreenPinIfActive(forAllowedLaunch = false)
                                                isScreenPinned = false
                                            }
                                        } else if (MainActivity.requestScreenPin(context)) {
                                            isScreenPinned = true
                                        }
                                    },
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Shield,
                                    contentDescription = "Pin Screen",
                                    tint = if (isScreenPinned) FocusPaper.Marigold else Color.White,
                                    modifier = Modifier.size(24.dp)
                                )
                            }
                            Text(
                                text = if (isScreenPinned) "Pinned ✓" else "Pin Lock",
                                color = Color.White,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                        }

                        // Center HUGE Circle: Pause / Resume / Strict Locked
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(76.dp)
                                    .clip(CircleShape)
                                    .background(FocusPaper.Ink)
                                    .clickable {
                                        when {
                                            isRunning && snapshot.strictMode -> {
                                                Toast.makeText(
                                                    context,
                                                    "Strict Mode — Pause is locked until 00:00.",
                                                    Toast.LENGTH_SHORT
                                                ).show()
                                            }
                                            isRunning -> {
                                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                                FocusTimerService.pause(context)
                                                syncFromStore()
                                            }
                                            isPaused -> {
                                                // Resume directly without ever sending the user back to the
                                                // Accessibility / Display Over Other Apps setup screen!
                                                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                                FocusTimerService.resume(context)
                                                syncFromStore()
                                            }
                                        }
                                    },
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = when {
                                        isRunning && snapshot.strictMode -> Icons.Default.Lock
                                        isRunning -> Icons.Default.Pause
                                        else -> Icons.Default.PlayArrow
                                    },
                                    contentDescription = when {
                                        isRunning && snapshot.strictMode -> "Strict Locked"
                                        isRunning -> "Pause"
                                        else -> "Resume"
                                    },
                                    tint = FocusPaper.Marigold,
                                    modifier = Modifier.size(32.dp)
                                )
                            }
                            Text(
                                text = when {
                                    isRunning && snapshot.strictMode -> "Strict"
                                    isRunning -> "Pause"
                                    else -> "Resume"
                                },
                                color = Color.White,
                                fontSize = 12.5.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }

                        // Right Circle: +5m Extend (End Focus intentionally omitted — unlocks at 00:00)
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(60.dp)
                                    .clip(CircleShape)
                                    .background(FocusPaper.Ink)
                                    .clickable {
                                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                        val added = FocusTimerService.addTime(context, 300)
                                        syncFromStore()
                                        if (added) {
                                            Toast.makeText(context, "Added 5 minutes", Toast.LENGTH_SHORT).show()
                                        } else {
                                            Toast.makeText(context, "Session already ended", Toast.LENGTH_SHORT).show()
                                        }
                                    },
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Add,
                                    contentDescription = "Add 5 minutes",
                                    tint = Color.White,
                                    modifier = Modifier.size(26.dp)
                                )
                            }
                            Text(
                                text = "+5 min",
                                color = Color.White,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }

                    Text(
                        text = if (snapshot.strictMode) {
                            "Strict Focus · Unlocks automatically at 00:00"
                        } else {
                            "Focus Active · Unlocks automatically at 00:00"
                        },
                        color = FocusPaper.CoralMutedText,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Medium,
                        textAlign = TextAlign.Center
                    )
                }
            }

            // Lock Readiness Status Strip
            Surface(
                color = if (overlayEnabled) FocusPaper.Surface else FocusPalette.MarigoldWash,
                shape = RoundedCornerShape(16.dp),
                border = BorderStroke(
                    1.dp,
                    if (overlayEnabled) FocusPaper.SandDeep else FocusPaper.Amber.copy(alpha = 0.45f)
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable {
                        if (!overlayEnabled) {
                            AccessibilityHelper.openOverlaySettings(context)
                        } else {
                            Toast.makeText(
                                context,
                                "Screen Lock Overlay is active. Tap Pin Lock for optional Android screen pinning.",
                                Toast.LENGTH_SHORT
                            ).show()
                        }
                    }
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(8.dp)
                            .clip(CircleShape)
                            .background(if (overlayEnabled) FocusPaper.Emerald else FocusPaper.Amber)
                    )
                    Text(
                        text = if (overlayEnabled) {
                            "Focus overlay available · screen pinning is separate"
                        } else {
                            "Tap to enable Screen Lock Overlay (optional)"
                        },
                        color = if (overlayEnabled) FocusPaper.TextSecondary else FocusPalette.Amber,
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            // Always-accessible Essentials + 6 Study Slots
            FocusAppsAndEssentialsCard(
                essentialApps = essentialApps,
                slots = slots,
                installedApps = installedApps,
                selectedSlotCount = selectedSlotPackages.size,
                isDeepLock = isDeepLock,
                isSessionActive = true,
                onOpenEssential = { app ->
                    if (!AccessibilityHelper.launchEssentialApp(context, app.id, app.packageName)) {
                        Toast.makeText(context, "Could not open ${app.label}", Toast.LENGTH_SHORT).show()
                    }
                },
                onOpenSlotApp = onOpenSlotApp,
                onRequestEditSlot = onRequestEditSlot
            )
        }
        return
    }

    // =========================================================================
    // NEO IDLE DASHBOARD — New UI Step 2. Same stores, handlers and controls as
    // the classic view below (parity), re-arranged into a hero card + card
    // stack. The classic block stays untouched; the toggle switches between them.
    // =========================================================================
    if (usingNewUi) {
        val neoTodayLabel = remember(dayEpoch) {
            SimpleDateFormat("EEE, d MMM", Locale.getDefault()).format(Date())
        }
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(bottom = 14.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // 1. Neo header: logo + greeting with today's date + status/actions
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Image(
                    painter = painterResource(id = R.drawable.smart_focus_logo),
                    contentDescription = "Smart Focus AI",
                    modifier = Modifier
                        .size(44.dp)
                        .clip(CircleShape)
                        .border(1.5.dp, FocusPaper.SandDeep, CircleShape),
                    contentScale = ContentScale.Crop
                )
                Spacer(Modifier.width(11.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Smart Focus",
                        color = FocusPaper.TextPrimary,
                        fontSize = 19.sp,
                        fontWeight = FontWeight.ExtraBold,
                        letterSpacing = (-0.4).sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = neoTodayLabel,
                        color = FocusPaper.TextMuted,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium
                    )
                }

                // Compact Warm Lock Pill (same behavior as classic)
                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(99.dp))
                        .background(FocusPaper.Sand)
                        .clickable {
                            if (overlayEnabled) {
                                Toast.makeText(
                                    context,
                                    "Screen Lock Overlay is ON. Tap Pin Lock during focus to pin navigation buttons.",
                                    Toast.LENGTH_SHORT
                                ).show()
                            } else {
                                AccessibilityHelper.openOverlaySettings(context)
                            }
                        }
                        .padding(horizontal = 10.dp, vertical = 7.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(7.dp)
                            .clip(CircleShape)
                            .background(lockPillColor)
                    )
                    Text(
                        text = lockPillLabel,
                        color = FocusPaper.TextPrimary,
                        fontSize = 10.5.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1
                    )
                }

                Spacer(Modifier.width(5.dp))

                BotanicalThemeTogglePill(compact = true) { nextMode ->
                    Toast.makeText(context, "Theme: ${nextMode.label}", Toast.LENGTH_SHORT).show()
                }

                Spacer(Modifier.width(5.dp))

                // Circular History button with signature tiny coral indicator dot
                Box(
                    modifier = Modifier
                        .size(42.dp)
                        .clip(CircleShape)
                        .background(FocusPaper.Sand)
                        .clickable { navigateTo(FocusSubScreen.HISTORY) },
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Default.History,
                        contentDescription = "Focus History",
                        tint = FocusPaper.TextPrimary,
                        modifier = Modifier.size(19.dp)
                    )
                    if (snapshot.todayCompletedSessions > 0 || snapshot.currentStreakDays > 0) {
                        Box(
                            modifier = Modifier
                                .align(Alignment.TopEnd)
                                .padding(8.dp)
                                .size(7.dp)
                                .clip(CircleShape)
                                .background(FocusPaper.Coral)
                        )
                    }
                }

                Spacer(Modifier.width(6.dp))

                FocusOverflowMenuButton(
                    expanded = showOverflowMenu,
                    onExpandedChange = { showOverflowMenu = it },
                    onOpenOverlaySettings = { AccessibilityHelper.openOverlaySettings(context) },
                    onOpenDailyGoal = { showGoalDialog = true },
                    onOpenPrivacy = { showFullPrivacyPolicyDialog = true },
                    usingNewUi = usingNewUi,
                    onToggleUiStyle = onToggleUiStyle
                )
            }

            // Notifications warning (identical to classic)
            if (notificationsDenied && !notificationsCardDismissed) {
                Surface(
                    color = FocusPalette.MarigoldWash,
                    shape = RoundedCornerShape(16.dp),
                    border = BorderStroke(1.dp, FocusPaper.Amber.copy(alpha = 0.4f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.Top,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            Icons.Default.NotificationsOff,
                            contentDescription = null,
                            tint = FocusPaper.Amber,
                            modifier = Modifier.size(18.dp)
                        )
                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(
                                text = "Notifications are off",
                                color = FocusPaper.TextPrimary,
                                fontSize = 12.5.sp,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = "The timer notification and your daily reminder won't appear until you allow notifications.",
                                color = FocusPalette.Amber,
                                fontSize = 11.sp,
                                lineHeight = 15.sp
                            )
                            Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                                Text(
                                    text = "Open Settings",
                                    color = FocusPaper.TextPrimary,
                                    fontSize = 11.5.sp,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier.clickable {
                                        val intent = Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).apply {
                                            putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
                                        }
                                        runCatching { context.startActivity(intent) }
                                    }
                                )
                                Text(
                                    text = "Dismiss",
                                    color = FocusPaper.TextMuted,
                                    fontSize = 11.5.sp,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier.clickable { notificationsCardDismissed = true }
                                )
                            }
                        }
                    }
                }
            }

            // 2. HERO CARD — subject + dial + duration presets + start CTA in one surface
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(26.dp))
                    .background(FocusPalette.Card)
                    .border(1.dp, FocusPalette.Border, RoundedCornerShape(26.dp))
                    .padding(horizontal = 16.dp, vertical = 18.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                // Subject pill + expand toggle (same logic)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        modifier = Modifier
                            .clip(RoundedCornerShape(99.dp))
                            .background(FocusPaper.Sand)
                            .clickable { subjectPickerExpanded = !subjectPickerExpanded }
                            .padding(horizontal = 15.dp, vertical = 9.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        CoralGridEmblem(size = 15.dp)
                        Text(
                            text = selectedLabel,
                            color = FocusPaper.TextPrimary,
                            fontSize = 13.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Icon(
                            imageVector = if (subjectPickerExpanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                            contentDescription = "Select subject",
                            tint = FocusPaper.TextSecondary,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                    Text(
                        text = if (strictMode) "Strict" else "Standard",
                        color = if (strictMode) FocusPaper.Coral else FocusPaper.TextMuted,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold
                    )
                }

                // Expandable subject chips (same logic, marigold active state)
                AnimatedVisibility(
                    visible = subjectPickerExpanded,
                    enter = expandVertically() + fadeIn(),
                    exit = shrinkVertically() + fadeOut()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(7.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        val chips = remember(selectedLabel) {
                            if (selectedLabel in FocusSessionStore.presetLabels) {
                                FocusSessionStore.presetLabels
                            } else {
                                listOf(selectedLabel) + FocusSessionStore.presetLabels
                            }
                        }
                        chips.forEach { label ->
                            val active = selectedLabel == label
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(99.dp))
                                    .background(if (active) FocusPaper.Marigold else FocusPaper.Sand)
                                    .clickable {
                                        selectedLabel = label
                                        FocusSessionStore.savePreferencesSelection(
                                            context, selectedMinutes, label, selectedBlockMode, strictMode
                                        )
                                        subjectPickerExpanded = false
                                    }
                                    .padding(horizontal = 13.dp, vertical = 7.dp)
                            ) {
                                Text(
                                    text = label,
                                    color = if (active) FocusPaper.Ink else FocusPaper.TextPrimary,
                                    fontSize = 12.sp,
                                    fontWeight = if (active) FontWeight.Bold else FontWeight.Medium
                                )
                            }
                        }
                        Row(
                            modifier = Modifier
                                .clip(RoundedCornerShape(99.dp))
                                .background(FocusPaper.Coral.copy(alpha = 0.14f))
                                .border(1.dp, FocusPaper.Coral.copy(alpha = 0.5f), RoundedCornerShape(99.dp))
                                .clickable { showCustomLabelDialog = true }
                                .padding(horizontal = 11.dp, vertical = 7.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Icon(Icons.Default.Edit, contentDescription = null, tint = FocusPaper.Coral, modifier = Modifier.size(12.dp))
                            Text("Custom", color = FocusPaper.Coral, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                }

                // Signature dual-ring timer dial (same component as classic)
                EditorialFocusTimerDial(
                    displayedSeconds = displayedSeconds,
                    remainingFraction = 1f,
                    subPillText = "${if (strictMode) "Strict · " else ""}Ends ${formatEndClockTime(displayedSeconds)}",
                    ringSizeDp = 232.dp,
                    isPaused = false,
                    isStrict = strictMode,
                    extraNote = null
                )

                // Duration preset pills (same logic, marigold active state)
                val isCustom = selectedMinutes !in presetDurations
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    presetDurations.forEach { mins ->
                        val isSel = selectedMinutes == mins
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(99.dp))
                                .background(if (isSel) FocusPaper.Marigold else FocusPaper.Sand)
                                .clickable {
                                    selectedMinutes = mins
                                    FocusSessionStore.savePreferencesSelection(
                                        context, mins, selectedLabel, selectedBlockMode, strictMode
                                    )
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                }
                                .padding(horizontal = 14.dp, vertical = 8.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = "${mins}m",
                                color = if (isSel) FocusPaper.Ink else FocusPaper.TextPrimary,
                                fontSize = 12.sp,
                                fontWeight = if (isSel) FontWeight.ExtraBold else FontWeight.SemiBold,
                                style = TextStyle(fontFeatureSettings = "tnum")
                            )
                        }
                    }
                    Row(
                        modifier = Modifier
                            .clip(RoundedCornerShape(99.dp))
                            .background(if (isCustom) FocusPaper.Marigold else FocusPaper.WhiteCard)
                            .border(1.dp, if (isCustom) FocusPaper.Marigold else FocusPaper.SandDeep, RoundedCornerShape(99.dp))
                            .clickable { showCustomDurationDialog = true }
                            .padding(horizontal = 13.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Tune,
                            contentDescription = null,
                            tint = if (isCustom) FocusPaper.Ink else FocusPaper.TextSecondary,
                            modifier = Modifier.size(13.dp)
                        )
                        Text(
                            text = if (isCustom) "${selectedMinutes}m" else "Custom",
                            color = if (isCustom) FocusPaper.Ink else FocusPaper.TextPrimary,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }

                // Neo Start CTA — solid marigold pill inside the hero card
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(56.dp)
                        .clip(RoundedCornerShape(99.dp))
                        .background(FocusPaper.Marigold)
                        .clickable { requestStartFocus() },
                    contentAlignment = Alignment.Center
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(28.dp)
                                .clip(CircleShape)
                                .background(FocusPaper.Ink),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Default.PlayArrow,
                                contentDescription = null,
                                tint = FocusPaper.Marigold,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                        Text(
                            text = "Start Focus Session",
                            color = FocusPaper.Ink,
                            fontSize = 15.5.sp,
                            fontWeight = FontWeight.ExtraBold,
                            letterSpacing = (-0.1).sp
                        )
                    }
                }
            }

            // Idle lock-readiness nudge banner (identical to classic)
            if (!overlayEnabled) {
                Surface(
                    color = FocusPaper.WhiteCard,
                    shape = RoundedCornerShape(18.dp),
                    border = BorderStroke(1.dp, FocusPaper.Coral.copy(alpha = 0.45f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 13.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(9.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(30.dp)
                                .clip(CircleShape)
                                .background(FocusPaper.Coral.copy(alpha = 0.14f)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Default.Lock,
                                contentDescription = null,
                                tint = FocusPaper.Coral,
                                modifier = Modifier.size(15.dp)
                            )
                        }
                        Text(
                            text = "Allow “Display over other apps” to show the optional Focus overlay when you leave the timer.",
                            color = FocusPaper.TextSecondary,
                            fontSize = 11.sp,
                            lineHeight = 15.sp,
                            modifier = Modifier.weight(1f)
                        )
                        TextButton(
                            onClick = { AccessibilityHelper.openOverlaySettings(context) },
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 2.dp)
                        ) {
                            Text(
                                text = "Allow",
                                color = FocusPaper.Coral,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.ExtraBold
                            )
                        }
                    }
                }
            }

            // 3. Today's goal + 7-day chart (same component as classic)
            TodayGoalCoralCard(
                goalMinutes = goalTargetMin,
                todayMinutes = todayMinutes,
                goalPercent = goalPercent,
                weeklyBuckets = weeklyBuckets,
                onEditGoal = { showGoalDialog = true },
                onOpenHistory = { navigateTo(FocusSubScreen.HISTORY) }
            )

            // 4. Stats row — moved up right under the goal card in Neo
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                FocusStatMiniCard(
                    title = "Streak",
                    value = "${snapshot.currentStreakDays}d",
                    accent = FocusPaper.Coral,
                    modifier = Modifier.weight(1f)
                )
                FocusStatMiniCard(
                    title = "Sessions",
                    value = "${snapshot.todayCompletedSessions} / ${snapshot.totalCompletedSessions}",
                    accent = FocusPaper.TextPrimary,
                    modifier = Modifier.weight(1f)
                )
                FocusStatMiniCard(
                    title = "Today",
                    value = formatEditorialDuration(snapshot.todayFocusSeconds / 60),
                    accent = FocusPaper.Violet,
                    modifier = Modifier.weight(1f)
                )
            }

            // 5. "Your Subject" mini-chart cards (identical to classic)
            val featuredSubjects = remember(selectedLabel, sessionLogs) {
                val ranked = sessionLogs
                    .groupBy { it.label }
                    .entries
                    .sortedByDescending { it.value.sumOf { r -> r.minutes } }
                    .map { it.key }
                val candidates = (listOf(selectedLabel) + ranked + FocusSessionStore.presetLabels).distinct()
                candidates.take(2)
            }
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 2.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Your Subject",
                        color = FocusPaper.TextPrimary,
                        fontSize = 18.sp,
                        fontWeight = FontWeight.ExtraBold,
                        letterSpacing = (-0.3).sp
                    )
                    Text(
                        text = if (subjectPickerExpanded) "Hide" else "See all",
                        color = FocusPaper.TextMuted,
                        fontSize = 12.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .clickable { subjectPickerExpanded = !subjectPickerExpanded }
                            .padding(horizontal = 6.dp, vertical = 3.dp)
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    featuredSubjects.forEach { subj ->
                        val (subjTotal, subjBars) = remember(sessionLogs, subj, weeklyBuckets.todayIndex) {
                            buildSubjectMiniBars(sessionLogs, subj, weeklyBuckets.todayIndex)
                        }
                        val isSelected = selectedLabel.equals(subj, ignoreCase = true)
                        SubjectMiniChartCard(
                            subject = subj,
                            totalMinutes = subjTotal,
                            bars = subjBars,
                            activeIndex = weeklyBuckets.todayIndex,
                            selected = isSelected,
                            modifier = Modifier.weight(1f),
                            onClick = {
                                selectedLabel = subj
                                FocusSessionStore.savePreferencesSelection(
                                    context, selectedMinutes, subj, selectedBlockMode, strictMode
                                )
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            }
                        )
                    }
                }
            }

            // 6. Strict Mode card — Neo surface (card + hairline), same switch logic
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(24.dp))
                    .background(FocusPalette.Card)
                    .border(1.dp, FocusPalette.Border, RoundedCornerShape(24.dp))
                    .padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    "Focus Lock & Strict Mode",
                    color = FocusPaper.TextPrimary,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    "App-specific blocking is not used. The optional overlay helps you stay on the timer.",
                    color = FocusPaper.TextMuted,
                    fontSize = 11.sp
                )

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(18.dp))
                        .background(FocusPaper.WhiteCard)
                        .clickable {
                            strictMode = !strictMode
                            FocusSessionStore.savePreferencesSelection(
                                context, selectedMinutes, selectedLabel, selectedBlockMode, strictMode
                            )
                        }
                        .padding(horizontal = 13.dp, vertical = 7.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier
                            .size(34.dp)
                            .clip(CircleShape)
                            .background(if (strictMode) FocusPaper.Coral.copy(alpha = 0.16f) else FocusPaper.Sand),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Default.Lock,
                            contentDescription = null,
                            tint = if (strictMode) FocusPaper.Coral else FocusPaper.TextPrimary,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                    Spacer(Modifier.width(10.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Strict Mode",
                            color = FocusPaper.TextPrimary,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = "Locks Pause until timer reaches 00:00",
                            color = FocusPaper.TextMuted,
                            fontSize = 10.5.sp
                        )
                    }
                    Switch(
                        checked = strictMode,
                        onCheckedChange = {
                            strictMode = it
                            FocusSessionStore.savePreferencesSelection(
                                context, selectedMinutes, selectedLabel, selectedBlockMode, it
                            )
                        },
                        colors = SwitchDefaults.colors(
                            checkedThumbColor = Color.White,
                            checkedTrackColor = FocusPaper.Coral,
                            uncheckedThumbColor = FocusPaper.TextPrimary,
                            uncheckedTrackColor = FocusPaper.Sand
                        )
                    )
                }
            }

            // 7. Essentials + allowed study slots (same component as classic)
            FocusAppsAndEssentialsCard(
                essentialApps = essentialApps,
                slots = slots,
                installedApps = installedApps,
                selectedSlotCount = selectedSlotPackages.size,
                isDeepLock = isDeepLock,
                isSessionActive = false,
                onOpenEssential = { app ->
                    if (!AccessibilityHelper.launchEssentialApp(context, app.id, app.packageName)) {
                        Toast.makeText(context, "Could not open ${app.label}", Toast.LENGTH_SHORT).show()
                    }
                },
                onOpenSlotApp = onOpenSlotApp,
                onRequestEditSlot = onRequestEditSlot
            )
        }
        return
    }

    // -------------------------------------------------------------------------
    // IDLE FOCUS DASHBOARD VIEW (Editorial Phone-2 + Phone-3 Unified Screen)
    // -------------------------------------------------------------------------
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(FocusPaper.Bg)
            .verticalScroll(rememberScrollState())
            .padding(bottom = 14.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        // 1. Editorial Greeting Header (Avatar + "Smart Focus / Ready to focus?" + Lock pill + History circle + ... circle)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Image(
                painter = painterResource(id = R.drawable.smart_focus_logo),
                contentDescription = "Smart Focus AI",
                modifier = Modifier
                    .size(44.dp)
                    .clip(CircleShape)
                    .border(1.5.dp, FocusPaper.SandDeep, CircleShape),
                contentScale = ContentScale.Crop
            )
            Spacer(Modifier.width(11.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "Smart Focus",
                    color = FocusPaper.TextPrimary,
                    fontSize = 19.sp,
                    fontWeight = FontWeight.ExtraBold,
                    letterSpacing = (-0.4).sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = "Ready to focus?",
                    color = FocusPaper.TextMuted,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Medium
                )
            }

            // Compact Warm Lock Pill
            Row(
                modifier = Modifier
                    .clip(RoundedCornerShape(99.dp))
                    .background(FocusPaper.Sand)
                    .clickable {
                        if (overlayEnabled) {
                            Toast.makeText(
                                context,
                                "Screen Lock Overlay is ON. Tap Pin Lock during focus to pin navigation buttons.",
                                Toast.LENGTH_SHORT
                            ).show()
                        } else {
                            AccessibilityHelper.openOverlaySettings(context)
                        }
                    }
                    .padding(horizontal = 10.dp, vertical = 7.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(7.dp)
                        .clip(CircleShape)
                        .background(lockPillColor)
                )
                Text(
                    text = lockPillLabel,
                    color = FocusPaper.TextPrimary,
                    fontSize = 10.5.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1
                )
            }

            Spacer(Modifier.width(5.dp))

            BotanicalThemeTogglePill(compact = true) { nextMode ->
                Toast.makeText(context, "Theme: ${nextMode.label}", Toast.LENGTH_SHORT).show()
            }

            Spacer(Modifier.width(5.dp))

            // Circular History button with signature tiny coral indicator dot
            Box(
                modifier = Modifier
                    .size(42.dp)
                    .clip(CircleShape)
                    .background(FocusPaper.Sand)
                    .clickable { navigateTo(FocusSubScreen.HISTORY) },
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Default.History,
                    contentDescription = "Focus History",
                    tint = FocusPaper.TextPrimary,
                    modifier = Modifier.size(19.dp)
                )
                if (snapshot.todayCompletedSessions > 0 || snapshot.currentStreakDays > 0) {
                    Box(
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .padding(8.dp)
                            .size(7.dp)
                            .clip(CircleShape)
                            .background(FocusPaper.Coral)
                    )
                }
            }

            Spacer(Modifier.width(6.dp))

            FocusOverflowMenuButton(
                expanded = showOverflowMenu,
                onExpandedChange = { showOverflowMenu = it },
                onOpenOverlaySettings = { AccessibilityHelper.openOverlaySettings(context) },
                onOpenDailyGoal = { showGoalDialog = true },
                onOpenPrivacy = { showFullPrivacyPolicyDialog = true },
                usingNewUi = usingNewUi,
                onToggleUiStyle = onToggleUiStyle
            )
        }

        if (notificationsDenied && !notificationsCardDismissed) {
            Surface(
                color = FocusPalette.MarigoldWash,
                shape = RoundedCornerShape(16.dp),
                border = BorderStroke(1.dp, FocusPaper.Amber.copy(alpha = 0.4f)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.Top,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        Icons.Default.NotificationsOff,
                        contentDescription = null,
                        tint = FocusPaper.Amber,
                        modifier = Modifier.size(18.dp)
                    )
                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(
                            text = "Notifications are off",
                            color = FocusPaper.TextPrimary,
                            fontSize = 12.5.sp,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = "The timer notification and your daily reminder won't appear until you allow notifications.",
                            color = FocusPalette.Amber,
                            fontSize = 11.sp,
                            lineHeight = 15.sp
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                            Text(
                                text = "Open Settings",
                                color = FocusPaper.TextPrimary,
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.clickable {
                                    val intent = Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).apply {
                                        putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
                                    }
                                    runCatching { context.startActivity(intent) }
                                }
                            )
                            Text(
                                text = "Dismiss",
                                color = FocusPaper.TextMuted,
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.clickable { notificationsCardDismissed = true }
                            )
                        }
                    }
                }
            }
        }

        // 2. Signature Centered Subject Pill + Expandable Subject Chips
        Column(
            modifier = Modifier.fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier
                    .clip(RoundedCornerShape(99.dp))
                    .background(FocusPaper.Sand)
                    .clickable { subjectPickerExpanded = !subjectPickerExpanded }
                    .padding(horizontal = 15.dp, vertical = 9.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                CoralGridEmblem(size = 15.dp)
                Text(
                    text = selectedLabel,
                    color = FocusPaper.TextPrimary,
                    fontSize = 13.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Icon(
                    imageVector = if (subjectPickerExpanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                    contentDescription = "Select subject",
                    tint = FocusPaper.TextSecondary,
                    modifier = Modifier.size(18.dp)
                )
            }

            AnimatedVisibility(
                visible = subjectPickerExpanded,
                enter = expandVertically() + fadeIn(),
                exit = shrinkVertically() + fadeOut()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(7.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    val chips = remember(selectedLabel) {
                        if (selectedLabel in FocusSessionStore.presetLabels) {
                            FocusSessionStore.presetLabels
                        } else {
                            listOf(selectedLabel) + FocusSessionStore.presetLabels
                        }
                    }
                    chips.forEach { label ->
                        val active = selectedLabel == label
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(99.dp))
                                .background(if (active) (if (FocusPalette.isDarkMode) FocusPaper.Coral else FocusPaper.Ink) else FocusPaper.Sand)
                                .clickable {
                                    selectedLabel = label
                                    FocusSessionStore.savePreferencesSelection(
                                        context, selectedMinutes, label, selectedBlockMode, strictMode
                                    )
                                    subjectPickerExpanded = false
                                }
                                .padding(horizontal = 13.dp, vertical = 7.dp)
                        ) {
                            Text(
                                text = label,
                                color = if (active) Color.White else FocusPaper.TextPrimary,
                                fontSize = 12.sp,
                                fontWeight = if (active) FontWeight.Bold else FontWeight.Medium
                            )
                        }
                    }
                    Row(
                        modifier = Modifier
                            .clip(RoundedCornerShape(99.dp))
                            .background(FocusPaper.Coral.copy(alpha = 0.14f))
                            .border(1.dp, FocusPaper.Coral.copy(alpha = 0.5f), RoundedCornerShape(99.dp))
                            .clickable { showCustomLabelDialog = true }
                            .padding(horizontal = 11.dp, vertical = 7.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Icon(Icons.Default.Edit, contentDescription = null, tint = FocusPaper.Coral, modifier = Modifier.size(12.dp))
                        Text("Custom", color = FocusPaper.Coral, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                    }
                }
            }

            // Iconic Dual Concentric Coral Ring + Solid Black Core Timer
            EditorialFocusTimerDial(
                displayedSeconds = displayedSeconds,
                remainingFraction = 1f,
                subPillText = "${if (strictMode) "Strict · " else ""}Ends ${formatEndClockTime(displayedSeconds)}",
                ringSizeDp = 232.dp,
                isPaused = false,
                isStrict = strictMode,
                extraNote = null
            )

            // Sleek Horizontal Duration Preset Pills (All 8 presets + Custom 1–360m)
            val isCustom = selectedMinutes !in presetDurations
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                presetDurations.forEach { mins ->
                    val isSel = selectedMinutes == mins
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(99.dp))
                            .background(if (isSel) (if (FocusPalette.isDarkMode) FocusPaper.Coral else FocusPaper.Ink) else FocusPaper.Sand)
                            .clickable {
                                selectedMinutes = mins
                                FocusSessionStore.savePreferencesSelection(
                                    context, mins, selectedLabel, selectedBlockMode, strictMode
                                )
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            }
                            .padding(horizontal = 14.dp, vertical = 8.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = "${mins}m",
                            color = if (isSel) Color.White else FocusPaper.TextPrimary,
                            fontSize = 12.sp,
                            fontWeight = if (isSel) FontWeight.ExtraBold else FontWeight.SemiBold,
                            style = TextStyle(fontFeatureSettings = "tnum")
                        )
                    }
                }
                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(99.dp))
                        .background(if (isCustom) FocusPaper.Coral else FocusPaper.WhiteCard)
                        .border(1.dp, if (isCustom) FocusPaper.Coral else FocusPaper.SandDeep, RoundedCornerShape(99.dp))
                        .clickable { showCustomDurationDialog = true }
                        .padding(horizontal = 13.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.Tune,
                        contentDescription = null,
                        tint = if (isCustom) FocusPaper.Ink else FocusPaper.TextSecondary,
                        modifier = Modifier.size(13.dp)
                    )
                    Text(
                        text = if (isCustom) "${selectedMinutes}m" else "Custom",
                        color = if (isCustom) FocusPaper.Ink else FocusPaper.TextPrimary,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }

        // 3. Original Botanical Studio Full-Width Pill CTA Button ("Start Focus Session")
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(58.dp)
                .clip(RoundedCornerShape(99.dp))
                .background(FocusPalette.BotanicalHeroBrush)
                .clickable { requestStartFocus() },
            contentAlignment = Alignment.Center
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(28.dp)
                        .clip(CircleShape)
                        .background(FocusPaper.Marigold),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Default.PlayArrow,
                        contentDescription = null,
                        tint = FocusPaper.Ink,
                        modifier = Modifier.size(18.dp)
                    )
                }
                Text(
                    text = "Start Focus Session",
                    color = Color.White,
                    fontSize = 15.5.sp,
                    fontWeight = FontWeight.ExtraBold,
                    letterSpacing = (-0.1).sp
                )
            }
        }

        // Idle lock-readiness nudge banner (subtle warm tint, 1-tap Allow)
        if (!overlayEnabled) {
            Surface(
                color = FocusPaper.WhiteCard,
                shape = RoundedCornerShape(18.dp),
                border = BorderStroke(1.dp, FocusPaper.Coral.copy(alpha = 0.45f)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 13.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(9.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(30.dp)
                            .clip(CircleShape)
                            .background(FocusPaper.Coral.copy(alpha = 0.14f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Default.Lock,
                            contentDescription = null,
                            tint = FocusPaper.Coral,
                            modifier = Modifier.size(15.dp)
                        )
                    }
                    Text(
                        text = "Allow “Display over other apps” to show the optional Focus overlay when you leave the timer.",
                        color = FocusPaper.TextSecondary,
                        fontSize = 11.sp,
                        lineHeight = 15.sp,
                        modifier = Modifier.weight(1f)
                    )
                    TextButton(
                        onClick = { AccessibilityHelper.openOverlaySettings(context) },
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 2.dp)
                    ) {
                        Text(
                            text = "Allow",
                            color = FocusPaper.Coral,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.ExtraBold
                        )
                    }
                }
            }
        }

        // 4. Signature Coral "Today's Goal" 7-Day Bar Chart Card (Exact Phone-2 Hero!)
        TodayGoalCoralCard(
            goalMinutes = goalTargetMin,
            todayMinutes = todayMinutes,
            goalPercent = goalPercent,
            weeklyBuckets = weeklyBuckets,
            onEditGoal = { showGoalDialog = true },
            onOpenHistory = { navigateTo(FocusSubScreen.HISTORY) }
        )

        // 5. Signature "Your Subject" 2-Column Warm Beige Cards with Violet Mini-Bar Charts
        val featuredSubjects = remember(selectedLabel, sessionLogs) {
            val ranked = sessionLogs
                .groupBy { it.label }
                .entries
                .sortedByDescending { it.value.sumOf { r -> r.minutes } }
                .map { it.key }
            val candidates = (listOf(selectedLabel) + ranked + FocusSessionStore.presetLabels).distinct()
            candidates.take(2)
        }
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 2.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Your Subject",
                    color = FocusPaper.TextPrimary,
                    fontSize = 18.sp,
                    fontWeight = FontWeight.ExtraBold,
                    letterSpacing = (-0.3).sp
                )
                Text(
                    text = if (subjectPickerExpanded) "Hide" else "See all",
                    color = FocusPaper.TextMuted,
                    fontSize = 12.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .clickable { subjectPickerExpanded = !subjectPickerExpanded }
                        .padding(horizontal = 6.dp, vertical = 3.dp)
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                featuredSubjects.forEach { subj ->
                    val (subjTotal, subjBars) = remember(sessionLogs, subj, weeklyBuckets.todayIndex) {
                        buildSubjectMiniBars(sessionLogs, subj, weeklyBuckets.todayIndex)
                    }
                    val isSelected = selectedLabel.equals(subj, ignoreCase = true)
                    SubjectMiniChartCard(
                        subject = subj,
                        totalMinutes = subjTotal,
                        bars = subjBars,
                        activeIndex = weeklyBuckets.todayIndex,
                        selected = isSelected,
                        modifier = Modifier.weight(1f),
                        onClick = {
                            selectedLabel = subj
                            FocusSessionStore.savePreferencesSelection(
                                context, selectedMinutes, subj, selectedBlockMode, strictMode
                            )
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        }
                    )
                }
            }
        }

        // 6. Block Mode & Strict Mode Tactile Beige Card
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(24.dp))
                .background(FocusPaper.Sand)
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text(
                "Focus Lock & Strict Mode",
                color = FocusPaper.TextPrimary,
                fontSize = 13.sp,
                fontWeight = FontWeight.Bold
            )
            Text(
                "App-specific blocking is not used. The optional overlay helps you stay on the timer.",
                color = FocusPaper.TextMuted,
                fontSize = 11.sp
            )

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(18.dp))
                    .background(FocusPaper.WhiteCard)
                    .clickable {
                        strictMode = !strictMode
                        FocusSessionStore.savePreferencesSelection(
                            context, selectedMinutes, selectedLabel, selectedBlockMode, strictMode
                        )
                    }
                    .padding(horizontal = 13.dp, vertical = 7.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(34.dp)
                        .clip(CircleShape)
                        .background(if (strictMode) FocusPaper.Coral.copy(alpha = 0.16f) else FocusPaper.Sand),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Default.Lock,
                        contentDescription = null,
                        tint = if (strictMode) FocusPaper.Coral else FocusPaper.TextPrimary,
                        modifier = Modifier.size(16.dp)
                    )
                }
                Spacer(Modifier.width(10.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Strict Mode",
                        color = FocusPaper.TextPrimary,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = "Locks Pause until timer reaches 00:00",
                        color = FocusPaper.TextMuted,
                        fontSize = 10.5.sp
                    )
                }
                Switch(
                    checked = strictMode,
                    onCheckedChange = {
                        strictMode = it
                        FocusSessionStore.savePreferencesSelection(
                            context, selectedMinutes, selectedLabel, selectedBlockMode, it
                        )
                    },
                    colors = SwitchDefaults.colors(
                        checkedThumbColor = Color.White,
                        checkedTrackColor = FocusPaper.Coral,
                        uncheckedThumbColor = FocusPaper.TextPrimary,
                        uncheckedTrackColor = FocusPaper.Sand
                    )
                )
            }
        }

        // 7. Three Compact Editorial Stat Tiles
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            FocusStatMiniCard(
                title = "Streak",
                value = "${snapshot.currentStreakDays}d",
                accent = FocusPaper.Coral,
                modifier = Modifier.weight(1f)
            )
            FocusStatMiniCard(
                title = "Sessions",
                value = "${snapshot.todayCompletedSessions} / ${snapshot.totalCompletedSessions}",
                accent = FocusPaper.TextPrimary,
                modifier = Modifier.weight(1f)
            )
            FocusStatMiniCard(
                title = "Today",
                value = formatEditorialDuration(snapshot.todayFocusSeconds / 60),
                accent = FocusPaper.Violet,
                modifier = Modifier.weight(1f)
            )
        }

        // 8. Essentials (Phone / SMS / Contacts) + 6 Allowed Study Slots
        FocusAppsAndEssentialsCard(
            essentialApps = essentialApps,
            slots = slots,
            installedApps = installedApps,
            selectedSlotCount = selectedSlotPackages.size,
            isDeepLock = isDeepLock,
            isSessionActive = false,
            onOpenEssential = { app ->
                if (!AccessibilityHelper.launchEssentialApp(context, app.id, app.packageName)) {
                    Toast.makeText(context, "Could not open ${app.label}", Toast.LENGTH_SHORT).show()
                }
            },
            onOpenSlotApp = onOpenSlotApp,
            onRequestEditSlot = onRequestEditSlot
        )
    }
}

// =============================================================================
// EDITORIAL VISUAL COMPONENTS (Mockup-faithful Canvas & Cards)
// =============================================================================

@Composable
private fun FocusOverflowMenuButton(
    expanded: Boolean,
    onExpandedChange: (Boolean) -> Unit,
    onOpenOverlaySettings: () -> Unit,
    onOpenDailyGoal: () -> Unit,
    onOpenPrivacy: () -> Unit,
    usingNewUi: Boolean = true,
    onToggleUiStyle: () -> Unit = {},
    endFocusVisible: Boolean = false,
    onEndFocus: () -> Unit = {}
) {
    Box {
        Box(
            modifier = Modifier
                .size(42.dp)
                .clip(CircleShape)
                .background(FocusPaper.Sand)
                .clickable { onExpandedChange(true) },
            contentAlignment = Alignment.Center
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                repeat(3) {
                    Box(
                        modifier = Modifier
                            .size(3.5.dp)
                            .clip(CircleShape)
                            .background(FocusPaper.Ink)
                    )
                }
            }
        }

        DropdownMenu(
            expanded = expanded,
            onDismissRequest = { onExpandedChange(false) },
            modifier = Modifier.background(FocusPaper.WhiteCard)
        ) {
            DropdownMenuItem(
                text = { Text("Screen Lock Overlay", color = FocusPaper.TextPrimary, fontWeight = FontWeight.Medium) },
                onClick = {
                    onExpandedChange(false)
                    onOpenOverlaySettings()
                }
            )
            DropdownMenuItem(
                text = { Text("Daily Focus Goal", color = FocusPaper.TextPrimary, fontWeight = FontWeight.Medium) },
                onClick = {
                    onExpandedChange(false)
                    onOpenDailyGoal()
                }
            )
            DropdownMenuItem(
                text = { Text("Privacy Policy & Guide", color = FocusPaper.TextPrimary, fontWeight = FontWeight.Medium) },
                onClick = {
                    onExpandedChange(false)
                    onOpenPrivacy()
                }
            )
            DropdownMenuItem(
                text = {
                    Text(
                        text = if (usingNewUi) "Switch to Classic UI" else "Switch to New UI",
                        color = FocusPaper.TextPrimary,
                        fontWeight = FontWeight.Medium
                    )
                },
                onClick = {
                    onExpandedChange(false)
                    onToggleUiStyle()
                }
            )
            // Hidden while Strict Focus is active (endFocusVisible=false) — strict sessions
            // still run untouched to 00:00, exactly as before.
            if (endFocusVisible) {
                DropdownMenuItem(
                    text = { Text("End Focus Session", color = FocusPaper.Coral, fontWeight = FontWeight.Medium) },
                    onClick = {
                        onExpandedChange(false)
                        onEndFocus()
                    }
                )
            }
        }
    }
}

@Composable
private fun CoralGridEmblem(size: Dp, tint: Color = FocusPaper.Coral) {
    Canvas(modifier = Modifier.size(size)) {
        val gap = this.size.width * 0.16f
        val cell = (this.size.width - gap) / 2f
        val corner = CornerRadius(cell * 0.32f, cell * 0.32f)
        for (r in 0..1) {
            for (c in 0..1) {
                drawRoundRect(
                    color = tint,
                    topLeft = Offset(c * (cell + gap), r * (cell + gap)),
                    size = Size(cell, cell),
                    cornerRadius = corner
                )
            }
        }
    }
}

@Composable
private fun DiagonalArrowUpRight(size: Dp, color: Color) {
    Canvas(modifier = Modifier.size(size)) {
        val w = this.size.width
        val h = this.size.height
        val pad = w * 0.22f
        val stroke = Stroke(width = 1.6.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
        val bl = Offset(pad, h - pad)
        val tr = Offset(w - pad, pad)
        drawLine(color = color, start = bl, end = tr, strokeWidth = stroke.width, cap = StrokeCap.Round)
        val head = Path().apply {
            moveTo(w * 0.42f, pad)
            lineTo(tr.x, tr.y)
            lineTo(tr.x, h * 0.58f)
        }
        drawPath(path = head, color = color, style = stroke)
    }
}

/**
 * Dual concentric terracotta-coral fade rings with two floating white coral-rimmed
 * medallion nodes and a solid matte jet-black circular countdown core.
 */
@Composable
private fun EditorialFocusTimerDial(
    displayedSeconds: Int,
    remainingFraction: Float,
    subPillText: String,
    ringSizeDp: Dp,
    isPaused: Boolean,
    isStrict: Boolean,
    extraNote: String?
) {
    val safeFrac = remainingFraction.coerceIn(0f, 1f)
    val coreRatio = 0.62f
    val coreSize = ringSizeDp * coreRatio

    Box(
        modifier = Modifier.size(ringSizeDp),
        contentAlignment = Alignment.Center
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val center = Offset(size.width / 2f, size.height / 2f)
            val outerStroke = (size.width * 0.068f).coerceIn(11.dp.toPx(), 18.dp.toPx())
            val ringGap = 5.dp.toPx()
            val innerStroke = (outerStroke * 0.80f)
            val outerMargin = outerStroke * 0.85f

            val outerRadius = (size.width / 2f) - outerMargin
            val innerRadius = outerRadius - outerStroke / 2f - ringGap - innerStroke / 2f

            val outerTopLeft = Offset(center.x - outerRadius, center.y - outerRadius)
            val outerArcSize = Size(outerRadius * 2f, outerRadius * 2f)
            val innerTopLeft = Offset(center.x - innerRadius, center.y - innerRadius)
            val innerArcSize = Size(innerRadius * 2f, innerRadius * 2f)

            val primaryRingBrush = if (isPaused) {
                if (FocusPalette.isDarkMode) {
                    Brush.sweepGradient(
                        0.00f to Color(0xFF1F3832),
                        0.25f to Color(0xFF284840),
                        0.52f to FocusPaper.CoralMid,
                        0.74f to FocusPaper.Amber,
                        0.90f to Color(0xFF24413A),
                        1.00f to Color(0xFF1F3832),
                        center = center
                    )
                } else {
                    Brush.sweepGradient(
                        0.00f to Color(0xFFF3E2D5),
                        0.25f to Color(0xFFF6D9C2),
                        0.52f to FocusPaper.CoralMid,
                        0.74f to FocusPaper.Amber,
                        0.90f to Color(0xFFF6E7DC),
                        1.00f to Color(0xFFF3E2D5),
                        center = center
                    )
                }
            } else {
                // Sweep stops oriented so 9..12 o'clock (0.50..0.75) is vivid coral fading
                // counter-clockwise into soft warm peach on the bottom & right edge.
                Brush.sweepGradient(
                    0.00f to FocusPaper.CoralSoft.copy(alpha = 0.65f),
                    0.25f to FocusPaper.CoralSoft,
                    0.50f to FocusPaper.CoralMid,
                    0.68f to FocusPaper.Coral,
                    0.76f to FocusPaper.Coral,
                    0.84f to FocusPaper.CoralWash,
                    1.00f to FocusPaper.CoralSoft.copy(alpha = 0.65f),
                    center = center
                )
            }

            // Original 60-tick architectural precision dial rim around outer ring
            val tickOuterR = outerRadius + outerStroke * 0.56f
            for (t in 0 until 60) {
                val deg = -90.0 + t * 6.0
                val rad = deg * PI / 180.0
                val isMajor = t % 5 == 0
                val tickLen = if (isMajor) 5.dp.toPx() else 2.5.dp.toPx()
                val startPt = Offset(
                    center.x + ((tickOuterR - tickLen) * cos(rad)).toFloat(),
                    center.y + ((tickOuterR - tickLen) * sin(rad)).toFloat()
                )
                val endPt = Offset(
                    center.x + (tickOuterR * cos(rad)).toFloat(),
                    center.y + (tickOuterR * sin(rad)).toFloat()
                )
                drawLine(
                    color = if (isMajor) FocusPaper.Coral.copy(alpha = 0.42f) else FocusPaper.SandDeep.copy(alpha = 0.72f),
                    start = startPt,
                    end = endPt,
                    strokeWidth = if (isMajor) 1.5.dp.toPx() else 0.9.dp.toPx(),
                    cap = StrokeCap.Round
                )
            }

            // Soft full circular wash tracks
            drawCircle(
                color = FocusPaper.CoralWash,
                radius = outerRadius,
                center = center,
                style = Stroke(width = outerStroke)
            )
            drawCircle(
                color = FocusPaper.CoralWash.copy(alpha = 0.85f),
                radius = innerRadius,
                center = center,
                style = Stroke(width = innerStroke)
            )

            // Outer concentric sweeping gradient ring
            val outerSweep = if (safeFrac >= 0.999f) 344f else (safeFrac * 360f).coerceIn(18f, 352f)
            drawArc(
                brush = primaryRingBrush,
                startAngle = -86f,
                sweepAngle = -outerSweep,
                useCenter = false,
                topLeft = outerTopLeft,
                size = outerArcSize,
                style = Stroke(width = outerStroke, cap = StrokeCap.Round)
            )

            // Inner concentric sweeping gradient ring (slightly recessed progress contrast)
            val innerSweep = if (safeFrac >= 0.999f) 324f else (safeFrac * 360f).coerceIn(14f, 340f)
            drawArc(
                brush = primaryRingBrush,
                startAngle = -86f,
                sweepAngle = -innerSweep,
                useCenter = false,
                topLeft = innerTopLeft,
                size = innerArcSize,
                style = Stroke(width = innerStroke, cap = StrokeCap.Round)
            )

            // Original Botanical Studio luminous gem thumb bead (white halo + teal ring + marigold core)
            fun drawMedallion(angleDeg: Float, radius: Float, badgeRadius: Float, isMarigoldCore: Boolean) {
                val rad = angleDeg * PI / 180.0
                val pt = Offset(
                    center.x + (radius * cos(rad)).toFloat(),
                    center.y + (radius * sin(rad)).toFloat()
                )
                drawCircle(
                    color = (if (isMarigoldCore) FocusPaper.Marigold else FocusPaper.Coral).copy(alpha = 0.22f),
                    radius = badgeRadius * 1.28f,
                    center = pt
                )
                drawCircle(color = Color.White, radius = badgeRadius, center = pt)
                drawCircle(
                    color = if (isPaused) FocusPaper.Amber else FocusPaper.Coral,
                    radius = badgeRadius,
                    center = pt,
                    style = Stroke(width = 1.6.dp.toPx())
                )
                drawCircle(
                    color = when {
                        isPaused -> FocusPaper.Amber
                        isMarigoldCore -> FocusPaper.Marigold
                        else -> FocusPaper.Coral
                    },
                    radius = badgeRadius * 0.44f,
                    center = pt
                )
            }

            // Outer anchor bead at 12:00; inner warm marigold bead glides with active countdown
            val innerTipAngle = if (safeFrac >= 0.995f) -84f else (-86f - innerSweep)
            drawMedallion(angleDeg = -84f, radius = outerRadius, badgeRadius = outerStroke * 0.54f, isMarigoldCore = false)
            drawMedallion(angleDeg = innerTipAngle, radius = innerRadius, badgeRadius = innerStroke * 0.64f, isMarigoldCore = true)
        }

        // Solid Matte Jet-Black Core Circle
        Box(
            modifier = Modifier
                .size(coreSize)
                .clip(CircleShape)
                .background(FocusPaper.Ink),
            contentAlignment = Alignment.Center
        ) {
            Column(
                modifier = Modifier.padding(horizontal = 10.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(3.dp)
            ) {
                Text(
                    text = if (isStrict) "Strict Time" else "Focus Time",
                    color = Color(0xFFD8D1CA),
                    fontSize = if (ringSizeDp >= 250.dp) 12.sp else 10.5.sp,
                    fontWeight = FontWeight.Medium
                )
                Text(
                    text = formatCountdownClock(displayedSeconds),
                    color = Color.White,
                    fontSize = when {
                        displayedSeconds >= 3600 && ringSizeDp >= 250.dp -> 31.sp
                        displayedSeconds >= 3600 -> 26.sp
                        ringSizeDp >= 250.dp -> 40.sp
                        else -> 34.sp
                    },
                    fontWeight = FontWeight.ExtraBold,
                    letterSpacing = (-0.8).sp,
                    maxLines = 1,
                    style = TextStyle(fontFeatureSettings = "tnum")
                )
                Spacer(Modifier.height(2.dp))
                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(99.dp))
                        .background(FocusPaper.InkPill)
                        .padding(horizontal = 9.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(5.5.dp)
                            .clip(CircleShape)
                            .background(if (isPaused) FocusPaper.Amber else FocusPaper.Coral)
                    )
                    Text(
                        text = subPillText,
                        color = Color(0xFFEAE4DD),
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Medium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                if (!extraNote.isNullOrBlank()) {
                    Text(
                        text = extraNote,
                        color = FocusPaper.CoralMid,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }
        }
    }
}

/**
 * Signature Terracotta-Coral "Today's Goal" card with chunky jet-black weekly bars,
 * diagonal-striped black-and-white active Today bar, and floating cream tooltip pill.
 */
@Composable
private fun TodayGoalCoralCard(
    goalMinutes: Int,
    todayMinutes: Int,
    goalPercent: Int,
    weeklyBuckets: WeeklyFocusBuckets,
    onEditGoal: () -> Unit,
    onOpenHistory: () -> Unit
) {
    val minsList = weeklyBuckets.minutesByDay
    val todayIdx = weeklyBuckets.todayIndex.coerceIn(0, 6)
    val maxVal = maxOf(goalMinutes, minsList.maxOrNull() ?: 0, 1)
    val hasAnyHistory = minsList.any { it > 0 }
    // Subtle organic baseline silhouette when no sessions are logged yet (keeps real "0min" label)
    val emptySilhouette = listOf(0.42f, 0.28f, 0.46f, 0.56f, 0.72f, 0.44f, 0.30f)

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(28.dp))
            .background(FocusPalette.BotanicalHeroBrush)
            .clickable(onClick = onEditGoal)
            .padding(horizontal = 18.dp, vertical = 18.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        // Header row
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.Top
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = "Today’s Goal",
                    color = FocusPaper.CoralMutedText,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold
                )
                Text(
                    text = formatMixedDurationText(
                        totalMinutes = goalMinutes,
                        numSizeSp = 27f,
                        unitSizeSp = 17f,
                        numColor = Color.White,
                        unitColor = FocusPaper.CoralSoft
                    ),
                    letterSpacing = (-0.5).sp,
                    style = TextStyle(fontFeatureSettings = "tnum")
                )
            }

            Box(
                modifier = Modifier
                    .size(42.dp)
                    .clip(CircleShape)
                    .background(Color.White.copy(alpha = 0.14f))
                    .border(1.dp, Color.White.copy(alpha = 0.25f), CircleShape)
                    .clickable(onClick = onOpenHistory),
                contentAlignment = Alignment.Center
            ) {
                DiagonalArrowUpRight(size = 18.dp, color = Color.White)
            }
        }

        // Floating tooltip pill positioned over Today's diagonal-striped bar
        val todayLabel = formatEditorialDuration(todayMinutes)
        BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
            val totalW = maxWidth
            val slotW = totalW / 7f
            val barCenterX = slotW * todayIdx + slotW / 2f
            val pillW = 72.dp
            val clampedX = (barCenterX - pillW / 2f).coerceIn(0.dp, (totalW - pillW).coerceAtLeast(0.dp))

            Column(modifier = Modifier.fillMaxWidth()) {
                // Tooltip bubble
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(32.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .offset(x = clampedX)
                            .width(pillW)
                            .height(26.dp)
                            .clip(RoundedCornerShape(99.dp))
                            .background(FocusPaper.TooltipBg),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = todayLabel,
                            color = FocusPaper.Ink,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.ExtraBold,
                            maxLines = 1,
                            style = TextStyle(fontFeatureSettings = "tnum")
                        )
                    }
                    // Tiny downward pointer aligned straight to barCenterX
                    Canvas(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(32.dp)
                    ) {
                        val cx = (size.width / 7f) * todayIdx + (size.width / 14f)
                        val triTop = 25.dp.toPx()
                        val triH = 5.dp.toPx()
                        val triHalf = 4.5.dp.toPx()
                        val p = Path().apply {
                            moveTo(cx - triHalf, triTop)
                            lineTo(cx + triHalf, triTop)
                            lineTo(cx, triTop + triH)
                            close()
                        }
                        drawPath(p, color = FocusPaper.TooltipBg)
                    }
                }

                // 7 Chunky Rounded Bars (Solid Black + Diagonal-Striped White/Black Today Bar)
                Canvas(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(100.dp)
                ) {
                    if (size.width <= 0f || size.height <= 0f) return@Canvas
                    val gap = 6.dp.toPx()
                    val barW = ((size.width - gap * 6f) / 7f).coerceAtLeast(10.dp.toPx())
                    val radius = CornerRadius(10.dp.toPx(), 10.dp.toPx())

                    for (i in 0 until 7) {
                        val isToday = i == todayIdx
                        val mins = minsList.getOrElse(i) { 0 }
                        val ratio = if (hasAnyHistory) {
                            when {
                                mins > 0 -> (mins.toFloat() / maxVal.toFloat()).coerceIn(0.24f, 1f)
                                isToday -> 0.36f
                                else -> 0.22f
                            }
                        } else {
                            if (isToday) 0.88f else emptySilhouette[i]
                        }
                        val barH = (size.height * ratio).coerceAtLeast(18.dp.toPx())
                        val left = i * (barW + gap)
                        val top = size.height - barH

                        // Original full-height diagonal-hatched translucent slot track behind every day
                        val slotRect = RoundRect(left, 0f, left + barW, size.height, radius)
                        val slotClip = Path().apply { addRoundRect(slotRect) }
                        drawRoundRect(
                            color = Color.White.copy(alpha = 0.08f),
                            topLeft = Offset(left, 0f),
                            size = Size(barW, size.height),
                            cornerRadius = radius
                        )
                        clipPath(slotClip) {
                            val step = 8.dp.toPx()
                            var sx = left - size.height
                            while (sx < left + barW + size.height) {
                                drawLine(
                                    color = Color.White.copy(alpha = 0.10f),
                                    start = Offset(sx, size.height),
                                    end = Offset(sx + size.height * 0.85f, 0f),
                                    strokeWidth = 1.2.dp.toPx()
                                )
                                sx += step
                            }
                        }

                        if (isToday) {
                            // Glowing Warm Marigold active Today bar
                            drawRoundRect(
                                brush = Brush.verticalGradient(
                                    colors = listOf(Color(0xFFF7CE66), FocusPaper.Marigold, Color(0xFFDFA020)),
                                    startY = top,
                                    endY = size.height
                                ),
                                topLeft = Offset(left, top),
                                size = Size(barW, barH),
                                cornerRadius = radius
                            )
                            drawRoundRect(
                                color = Color.White.copy(alpha = 0.55f),
                                topLeft = Offset(left, top),
                                size = Size(barW, barH),
                                cornerRadius = radius,
                                style = Stroke(width = 1.4.dp.toPx())
                            )
                        } else {
                            // Calm luminous mint-sage translucent bar for other days
                            drawRoundRect(
                                color = if (i > todayIdx && !hasAnyHistory) {
                                    Color(0xFF7FD1BA).copy(alpha = 0.42f)
                                } else {
                                    Color(0xFF9DE3CE).copy(alpha = 0.84f)
                                },
                                topLeft = Offset(left, top),
                                size = Size(barW, barH),
                                cornerRadius = radius
                            )
                        }
                    }
                }
            }
        }

        // Day labels micro row (M T W T F S S)
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            listOf("M", "T", "W", "T", "F", "S", "S").forEachIndexed { idx, d ->
                Text(
                    text = d,
                    color = if (idx == todayIdx) FocusPaper.Marigold else FocusPaper.CoralMutedText.copy(alpha = 0.82f),
                    fontSize = 10.sp,
                    fontWeight = if (idx == todayIdx) FontWeight.ExtraBold else FontWeight.Medium,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.weight(1f)
                )
            }
        }

        // Footer row: "75% Completed" | "1hr 52min / 2hr 30min"
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 2.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "$goalPercent% Completed",
                color = FocusPaper.CoralMutedText,
                fontSize = 11.5.sp,
                fontWeight = FontWeight.SemiBold,
                style = TextStyle(fontFeatureSettings = "tnum")
            )
            Text(
                text = buildAnnotatedString {
                    withStyle(SpanStyle(color = Color.White, fontWeight = FontWeight.ExtraBold)) {
                        append(formatEditorialDuration(todayMinutes))
                    }
                    withStyle(SpanStyle(color = FocusPaper.CoralMutedText, fontWeight = FontWeight.Medium)) {
                        append(" / ${formatEditorialDuration(goalMinutes)}")
                    }
                },
                fontSize = 11.5.sp,
                style = TextStyle(fontFeatureSettings = "tnum")
            )
        }
    }
}

/**
 * Warm beige "Your Subject" card with soft circular icon badge, total pill,
 * and 7 chunky mini violet bars (peak/today diagonally striped in lavender & white).
 */
@Composable
private fun SubjectMiniChartCard(
    subject: String,
    totalMinutes: Int,
    bars: List<Int>,
    activeIndex: Int,
    selected: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    val peak = bars.maxOrNull()?.coerceAtLeast(1) ?: 1
    val hasData = bars.any { it > 0 }
    val baseline = listOf(0.55f, 0.35f, 0.50f, 0.92f, 0.64f, 0.48f, 0.32f)
    val safeActive = if (hasData) {
        val maxIdx = bars.indices.maxByOrNull { bars[it] } ?: activeIndex
        maxIdx.coerceIn(0, 6)
    } else {
        3
    }

    Column(
        modifier = modifier
            .clip(RoundedCornerShape(22.dp))
            .background(FocusPaper.Sand)
            .border(
                width = if (selected) 1.6.dp else 0.dp,
                color = if (selected) FocusPaper.Coral else Color.Transparent,
                shape = RoundedCornerShape(22.dp)
            )
            .clickable(onClick = onClick)
            .padding(13.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(30.dp)
                    .clip(CircleShape)
                    .background(FocusPaper.SandDeep),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = subjectIconFor(subject),
                    contentDescription = null,
                    tint = FocusPaper.Coral,
                    modifier = Modifier.size(15.dp)
                )
            }
            Text(
                text = subject,
                color = FocusPaper.TextPrimary,
                fontSize = 13.5.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
        }

        // Centered micro total badge
        Box(
            modifier = Modifier.fillMaxWidth(),
            contentAlignment = Alignment.Center
        ) {
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(99.dp))
                    .background(FocusPaper.SandDeep.copy(alpha = 0.72f))
                    .padding(horizontal = 8.dp, vertical = 2.dp)
            ) {
                Text(
                    text = if (totalMinutes > 0) formatEditorialDuration(totalMinutes) else if (selected) "Selected" else "Ready",
                    color = FocusPaper.TextSecondary,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Bold,
                    style = TextStyle(fontFeatureSettings = "tnum")
                )
            }
        }

        // 7 Mini Violet Rounded Bars
        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(34.dp)
        ) {
            if (size.width <= 0f || size.height <= 0f) return@Canvas
            val gap = 3.5.dp.toPx()
            val bw = ((size.width - gap * 6f) / 7f).coerceAtLeast(4.dp.toPx())
            val cr = CornerRadius(4.dp.toPx(), 4.dp.toPx())
            for (i in 0 until 7) {
                val ratio = if (hasData) {
                    val v = bars.getOrElse(i) { 0 }
                    if (v > 0) (v.toFloat() / peak.toFloat()).coerceIn(0.28f, 1f) else 0.22f
                } else {
                    baseline[i]
                }
                val bh = (size.height * ratio).coerceAtLeast(6.dp.toPx())
                val left = i * (bw + gap)
                val top = size.height - bh

                if (i == safeActive) {
                    val rr = RoundRect(left, top, left + bw, size.height, cr)
                    val cp = Path().apply { addRoundRect(rr) }
                    drawRoundRect(
                        color = FocusPaper.VioletLight.copy(alpha = 0.45f),
                        topLeft = Offset(left, top),
                        size = Size(bw, bh),
                        cornerRadius = cr
                    )
                    clipPath(cp) {
                        val step = 4.5.dp.toPx()
                        var sx = left - bh
                        while (sx < left + bw + bh) {
                            drawLine(
                                color = FocusPaper.Violet,
                                start = Offset(sx, size.height),
                                end = Offset(sx + bh * 0.85f, top),
                                strokeWidth = 1.6.dp.toPx()
                            )
                            sx += step
                        }
                    }
                } else {
                    drawRoundRect(
                        color = FocusPaper.Violet,
                        topLeft = Offset(left, top),
                        size = Size(bw, bh),
                        cornerRadius = cr
                    )
                }
            }
        }
    }
}

/**
 * Tactile scalloped bumpy wave strip crowning the active terracotta action dock:
 * elapsed left portion is matte jet-black, remaining right portion is warm sand.
 */
@Composable
private fun ScallopedProgressEdge(
    progress: Float,
    modifier: Modifier = Modifier
) {
    val safe = progress.coerceIn(0f, 1f)
    Canvas(modifier = modifier) {
        if (size.width <= 0f || size.height <= 0f) return@Canvas
        // Cream backdrop strip peeking behind the top scallops
        drawRect(color = FocusPaper.Bg, size = Size(size.width, size.height * 0.55f))

        val count = (size.width / 13.dp.toPx()).roundToInt().coerceIn(14, 36)
        val step = size.width / count.toFloat()
        val bumpR = step * 0.52f
        val splitX = size.width * safe.coerceAtLeast(0.06f)

        for (i in 0 until count) {
            val cx = step * i + step / 2f
            val isFilled = cx <= splitX
            val col = if (isFilled) (if (FocusPalette.isDarkMode) FocusPaper.Coral else FocusPaper.Ink) else FocusPaper.SandDeep
            drawCircle(
                color = col,
                radius = bumpR,
                center = Offset(cx, size.height * 0.58f)
            )
            drawRect(
                color = col,
                topLeft = Offset(step * i, size.height * 0.58f),
                size = Size(step + 0.5f, size.height * 0.42f)
            )
        }
    }
}

@Composable
private fun FocusAppsAndEssentialsCard(
    essentialApps: List<EssentialQuickApp>,
    slots: List<List<String>>,
    installedApps: List<InstalledApp>,
    selectedSlotCount: Int,
    isDeepLock: Boolean,
    isSessionActive: Boolean,
    onOpenEssential: (EssentialQuickApp) -> Unit,
    onOpenSlotApp: (String) -> Unit,
    onRequestEditSlot: (Int) -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(24.dp))
            .background(FocusPaper.Sand)
            .border(
                width = if (isSessionActive) 1.2.dp else 0.dp,
                color = if (isSessionActive) FocusPaper.Coral.copy(alpha = 0.5f) else Color.Transparent,
                shape = RoundedCornerShape(24.dp)
            )
            .padding(15.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "ESSENTIAL SHORTCUTS",
                color = FocusPaper.TextSecondary,
                fontSize = 10.sp,
                fontWeight = FontWeight.ExtraBold,
                letterSpacing = 0.8.sp
            )
            if (isSessionActive) {
                Text(
                    text = "Focus Lock Active",
                    color = FocusPaper.Coral,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Bold
                )
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            essentialApps.forEach { app ->
                val (fallbackIcon, tint) = when (app.id) {
                    "dialer" -> Icons.Default.Call to FocusPaper.Emerald
                    "sms" -> Icons.Default.Sms to FocusPaper.Coral
                    else -> Icons.Default.Contacts to FocusPaper.Violet
                }
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(16.dp))
                        .background(FocusPaper.WhiteCard)
                        .clickable { onOpenEssential(app) }
                        .padding(vertical = 10.dp, horizontal = 6.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    if (!app.packageName.isNullOrBlank()) {
                        AppIconBadge(
                            packageName = app.packageName,
                            appName = app.label,
                            size = 30.dp,
                            cornerRadius = 9.dp
                        )
                    } else {
                        Box(
                            modifier = Modifier
                                .size(30.dp)
                                .background(tint.copy(alpha = 0.14f), CircleShape),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = fallbackIcon,
                                contentDescription = app.label,
                                tint = tint,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                    }
                    Text(
                        text = app.label,
                        color = FocusPaper.TextPrimary,
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }

        HorizontalDivider(color = FocusPaper.SandDeep)

        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                text = "Study Shortcuts ($selectedSlotCount/6)",
                color = FocusPaper.TextPrimary,
                fontSize = 14.5.sp,
                fontWeight = FontWeight.ExtraBold
            )
            Text(
                text = if (isDeepLock) {
                    "Deep Lock active — only Phone, SMS, Contacts & AI Tutor stay open"
                } else {
                    "Tap any slot app to open it during your Focus session"
                },
                color = if (isDeepLock) FocusPaper.Coral else FocusPaper.TextMuted,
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
                    val displayName = app?.name ?: pkg ?: "Slot ${slotIdx + 1}"
                    val canEdit = !isSessionActive

                    Row(
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(16.dp))
                            .background(
                                if (isDeepLock && pkg != null) FocusPaper.WhiteCard.copy(alpha = 0.5f)
                                else FocusPaper.WhiteCard
                            )
                            .clickable(enabled = (pkg != null && !isDeepLock) || canEdit) {
                                if (pkg != null && !isDeepLock) {
                                    onOpenSlotApp(pkg)
                                } else if (canEdit) {
                                    onRequestEditSlot(slotIdx)
                                }
                            }
                            .padding(horizontal = 10.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        if (pkg != null) {
                            AppIconBadge(
                                packageName = pkg,
                                appName = displayName,
                                size = 30.dp,
                                cornerRadius = 9.dp,
                                iconAlpha = if (isDeepLock) 0.42f else 1f
                            )
                            Spacer(Modifier.width(8.dp))
                            Text(
                                text = displayName,
                                color = if (isDeepLock) FocusPaper.TextMuted else FocusPaper.TextPrimary,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                            if (canEdit) {
                                IconButton(
                                    onClick = { onRequestEditSlot(slotIdx) },
                                    modifier = Modifier.size(26.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Edit,
                                        contentDescription = "Edit Slot ${slotIdx + 1}",
                                        tint = FocusPaper.TextMuted,
                                        modifier = Modifier.size(14.dp)
                                    )
                                }
                            }
                        } else {
                            Box(
                                modifier = Modifier
                                    .size(30.dp)
                                    .background(FocusPaper.Sand, CircleShape),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = if (canEdit) Icons.Default.Add else Icons.Default.Lock,
                                    contentDescription = null,
                                    tint = if (canEdit) FocusPaper.Coral else FocusPaper.TextMuted,
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                            Spacer(Modifier.width(8.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Slot ${slotIdx + 1}",
                                    color = FocusPaper.TextPrimary,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.SemiBold
                                )
                                Text(
                                    text = if (canEdit) "Add app" else "Locked",
                                    color = if (canEdit) FocusPaper.Coral else FocusPaper.TextMuted,
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.Medium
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
private fun FocusStatMiniCard(
    title: String,
    value: String,
    accent: Color,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(18.dp))
            .background(FocusPaper.Sand)
            .padding(horizontal = 12.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(6.dp)
                    .clip(CircleShape)
                    .background(accent)
            )
            Text(
                text = title.uppercase(),
                color = FocusPaper.TextMuted,
                fontSize = 10.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = 0.5.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        Text(
            text = value,
            color = FocusPaper.TextPrimary,
            fontSize = 17.sp,
            fontWeight = FontWeight.ExtraBold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            style = TextStyle(fontFeatureSettings = "tnum")
        )
    }
}

// =============================================================================
// DIALOGS & SUB-SCREENS (Matching Warm Editorial Paper Theme)
// =============================================================================

@Composable
private fun CustomDurationDialog(
    initialMinutes: Int,
    onDismiss: () -> Unit,
    onConfirm: (Int) -> Unit
) {
    var sliderVal by remember { mutableFloatStateOf(initialMinutes.coerceIn(1, 360).toFloat()) }
    val mins = sliderVal.roundToInt().coerceIn(1, 360)

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = FocusPaper.WhiteCard,
        title = {
            Text("Custom Duration", color = FocusPaper.TextPrimary, fontWeight = FontWeight.ExtraBold)
        },
        text = {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text(
                    text = formatEditorialDuration(mins),
                    color = FocusPaper.Coral,
                    fontSize = 30.sp,
                    fontWeight = FontWeight.ExtraBold,
                    style = TextStyle(fontFeatureSettings = "tnum")
                )
                Slider(
                    value = sliderVal,
                    onValueChange = { sliderVal = it },
                    valueRange = 1f..360f,
                    colors = SliderDefaults.colors(
                        thumbColor = FocusPaper.TextPrimary,
                        activeTrackColor = FocusPaper.Coral,
                        inactiveTrackColor = FocusPaper.Sand
                    )
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    listOf(10, 25, 60, 120, 240).forEach { quick ->
                        TextButton(
                            onClick = { sliderVal = quick.toFloat() },
                            contentPadding = PaddingValues(horizontal = 6.dp)
                        ) {
                            Text("${quick}m", color = FocusPaper.TextSecondary, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { onConfirm(mins) },
                shape = RoundedCornerShape(99.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = FocusPaper.Coral,
                    contentColor = Color.White
                )
            ) {
                Text("Set ${mins}m", fontWeight = FontWeight.ExtraBold)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel", color = FocusPaper.TextMuted)
            }
        }
    )
}

@Composable
private fun DailyGoalPickerDialog(
    currentGoalMin: Int,
    onDismiss: () -> Unit,
    onSelect: (Int) -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = FocusPaper.WhiteCard,
        title = {
            Text("Daily Focus Goal", color = FocusPaper.TextPrimary, fontWeight = FontWeight.ExtraBold)
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = "Pick a realistic daily focus target to build consistency.",
                    color = FocusPaper.TextMuted,
                    fontSize = 12.sp
                )
                FocusSessionStore.dailyGoalOptions.forEach { goal ->
                    val selected = goal == currentGoalMin
                    Surface(
                        color = if (selected) FocusPaper.Coral else FocusPaper.Sand,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onSelect(goal) }
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = formatEditorialDuration(goal),
                                color = if (selected) Color.White else FocusPaper.TextPrimary,
                                fontWeight = FontWeight.ExtraBold,
                                fontSize = 14.sp
                            )
                            Text(
                                text = "$goal min / day",
                                color = if (selected) FocusPaper.CoralMutedText else FocusPaper.TextMuted,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Medium
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text("Close", color = FocusPaper.TextPrimary, fontWeight = FontWeight.Bold)
            }
        }
    )
}

@Composable
private fun CustomLabelDialog(
    initialLabel: String,
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit
) {
    var text by remember { mutableStateOf(initialLabel) }
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = FocusPaper.WhiteCard,
        title = { Text("Subject Label", color = FocusPaper.TextPrimary, fontWeight = FontWeight.ExtraBold) },
        text = {
            OutlinedTextField(
                value = text,
                onValueChange = { text = it.take(32) },
                singleLine = true,
                shape = RoundedCornerShape(14.dp),
                label = { Text("e.g. Math - Algebra") },
                colors = OutlinedTextFieldDefaults.colors(
                    focusedTextColor = FocusPaper.TextPrimary,
                    unfocusedTextColor = FocusPaper.TextPrimary,
                    focusedBorderColor = FocusPaper.Coral,
                    unfocusedBorderColor = FocusPaper.SandDeep,
                    focusedLabelColor = FocusPaper.Coral,
                    unfocusedLabelColor = FocusPaper.TextMuted,
                    cursorColor = FocusPaper.Coral
                ),
                modifier = Modifier.fillMaxWidth()
            )
        },
        confirmButton = {
            Button(
                onClick = {
                    val cleaned = text.trim()
                    if (cleaned.isNotEmpty()) onConfirm(cleaned) else onDismiss()
                },
                shape = RoundedCornerShape(99.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = FocusPaper.Coral,
                    contentColor = Color.White
                )
            ) {
                Text("Save", fontWeight = FontWeight.ExtraBold)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel", color = FocusPaper.TextMuted)
            }
        }
    )
}

@Composable
internal fun FocusAppPickerDialog(
    slotIndex: Int,
    slots: List<List<String>>,
    installedApps: List<InstalledApp>,
    restrictedInstalledCount: Int,
    onSelectApp: (String) -> Unit,
    onRemoveCurrent: () -> Unit,
    onDismiss: () -> Unit
) {
    var searchQuery by remember { mutableStateOf("") }
    val currentPkg = slots[slotIndex].firstOrNull()

    val assignedElsewhere = remember(slots.map { it.firstOrNull() }, slotIndex) {
        buildMap {
            slots.forEachIndexed { idx, list ->
                if (idx != slotIndex) {
                    list.firstOrNull()?.let { put(it, idx + 1) }
                }
            }
        }
    }

    val filteredApps = remember(installedApps, searchQuery) {
        val q = searchQuery.trim().lowercase()
        if (q.isEmpty()) installedApps
        else installedApps.filter {
            it.name.lowercase().contains(q) || it.packageName.lowercase().contains(q)
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = FocusPaper.WhiteCard,
        title = {
            Text(
                text = "Study Shortcut · Slot ${slotIndex + 1}",
                color = FocusPaper.TextPrimary,
                fontWeight = FontWeight.ExtraBold
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                if (currentPkg != null) {
                    val curLabel = installedApps.firstOrNull { it.packageName == currentPkg }?.name ?: currentPkg
                    Surface(
                        color = FocusPaper.Sand,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            AppIconBadge(currentPkg, curLabel, size = 32.dp)
                            Spacer(Modifier.width(10.dp))
                            Text(
                                text = curLabel,
                                color = FocusPaper.TextPrimary,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.SemiBold,
                                modifier = Modifier.weight(1f),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            TextButton(onClick = onRemoveCurrent) {
                                Text("Remove", color = FocusPaper.Rose, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }

                OutlinedTextField(
                    value = searchQuery,
                    onValueChange = { searchQuery = it },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                    placeholder = { Text("Search installed apps...", color = FocusPaper.TextMuted) },
                    leadingIcon = { Icon(Icons.Default.Search, contentDescription = null, tint = FocusPaper.TextMuted, modifier = Modifier.size(18.dp)) },
                    trailingIcon = {
                        if (searchQuery.isNotEmpty()) {
                            IconButton(onClick = { searchQuery = "" }) {
                                Icon(Icons.Default.Close, contentDescription = "Clear", tint = FocusPaper.TextMuted, modifier = Modifier.size(16.dp))
                            }
                        }
                    },
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedTextColor = FocusPaper.TextPrimary,
                        unfocusedTextColor = FocusPaper.TextPrimary,
                        focusedBorderColor = FocusPaper.Coral,
                        unfocusedBorderColor = FocusPaper.SandDeep,
                        cursorColor = FocusPaper.Coral
                    )
                )

                if (installedApps.isEmpty()) {
                    Text("Loading installed apps...", color = FocusPaper.TextSecondary, fontSize = 13.sp)
                } else if (filteredApps.isEmpty()) {
                    Text("No apps match “$searchQuery”.", color = FocusPaper.TextMuted, fontSize = 13.sp)
                } else {
                    LazyColumn(
                        modifier = Modifier.heightIn(max = 320.dp),
                        verticalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        items(filteredApps, key = { it.packageName }) { app ->
                            val otherSlot = assignedElsewhere[app.packageName]
                            val isCurrent = app.packageName == currentPkg
                            val selectable = otherSlot == null && !isCurrent

                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(10.dp))
                                    .clickable(enabled = selectable) { onSelectApp(app.packageName) }
                                    .padding(horizontal = 6.dp, vertical = 7.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                AppIconBadge(
                                    packageName = app.packageName,
                                    appName = app.name,
                                    size = 32.dp,
                                    iconAlpha = if (selectable) 1f else 0.42f
                                )
                                Spacer(Modifier.width(10.dp))
                                Text(
                                    text = app.name,
                                    color = if (selectable) FocusPaper.TextPrimary else FocusPaper.TextMuted,
                                    fontSize = 13.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f)
                                )
                                if (isCurrent) {
                                    Text("Current", color = FocusPaper.Coral, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                                } else if (otherSlot != null) {
                                    Text("Slot $otherSlot", color = FocusPaper.TextMuted, fontSize = 10.sp)
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text("Close", color = FocusPaper.TextPrimary, fontWeight = FontWeight.Bold)
            }
        }
    )
}

@Composable
private fun FocusCompletionView(
    summary: FocusCompletionSummary,
    dailyGoalMinutes: Int,
    onDone: () -> Unit,
    onStartAnother: () -> Unit,
    neo: Boolean = false
) {
    val goalPct = ((summary.todayFocusSeconds.toFloat() / (dailyGoalMinutes * 60f).coerceAtLeast(60f)) * 100f)
        .roundToInt()
        .coerceIn(0, 999)

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(if (neo) Color.Transparent else FocusPaper.Bg)
            .verticalScroll(rememberScrollState())
            .padding(vertical = 14.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(28.dp))
                .background(if (neo) FocusPalette.Card else FocusPaper.WhiteCard)
                .border(1.dp, if (neo) FocusPalette.Border else FocusPaper.SandDeep, RoundedCornerShape(28.dp))
                .padding(22.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(72.dp)
                    .clip(CircleShape)
                    .background(FocusPalette.BotanicalHeroBrush),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Default.CheckCircle,
                    contentDescription = null,
                    tint = FocusPaper.Marigold,
                    modifier = Modifier.size(38.dp)
                )
            }

            Text(
                text = "Session Complete!",
                color = FocusPaper.TextPrimary,
                fontSize = 25.sp,
                fontWeight = FontWeight.ExtraBold,
                letterSpacing = (-0.5).sp
            )

            Text(
                text = "You stayed locked in on ${summary.label} for ${summary.minutes} min.",
                color = FocusPaper.TextSecondary,
                fontSize = 13.sp,
                textAlign = TextAlign.Center
            )

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(20.dp))
                    .background(FocusPaper.Sand)
                    .padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(9.dp)
            ) {
                CompletionStatRow("Completed Duration", "${summary.minutes} min", FocusPaper.Coral)
                CompletionStatRow("Subject", summary.label, FocusPaper.TextPrimary)
                if (summary.blockedAttempts > 0) {
                    CompletionStatRow(
                        "Distracting Apps Blocked",
                        "${summary.blockedAttempts}",
                        FocusPaper.TextPrimary
                    )
                }
                HorizontalDivider(color = FocusPaper.SandDeep)
                CompletionStatRow(
                    "Today’s Total Focus",
                    "${formatEditorialDuration(summary.todayFocusSeconds / 60)} ($goalPct% of goal)",
                    FocusPaper.TextPrimary
                )
                CompletionStatRow(
                    "Current Streak",
                    "${summary.currentStreakDays} day${if (summary.currentStreakDays == 1) "" else "s"}",
                    FocusPaper.Coral
                )
            }

            Text(
                text = "Tip: Take a 5-minute walk, stretch, or hydrate before your next block.",
                color = FocusPaper.TextMuted,
                fontSize = 11.sp,
                textAlign = TextAlign.Center
            )

            // Session over → remind the user to switch the Accessibility Service back off.
            val completionCtx = LocalContext.current
            if (AccessibilityHelper.isEnabled(completionCtx)) {
                Surface(
                    color = FocusPaper.Sand,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { AccessibilityHelper.openSettings(completionCtx) }
                ) {
                    Text(
                        text = "Turn off the Accessibility Service — Settings → Accessibility → Smart Focus AI (tap to open)",
                        color = FocusPaper.TextPrimary,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)
                    )
                }
            }

            Button(
                onClick = onStartAnother,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(52.dp),
                shape = RoundedCornerShape(99.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = FocusPaper.Coral,
                    contentColor = Color.White
                )
            ) {
                Text("Start Another Session", fontWeight = FontWeight.ExtraBold, fontSize = 14.5.sp)
            }

            OutlinedButton(
                onClick = onDone,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp),
                shape = RoundedCornerShape(99.dp),
                border = BorderStroke(1.2.dp, FocusPaper.SandDeep)
            ) {
                Text("Done", color = FocusPaper.TextPrimary, fontWeight = FontWeight.Bold)
            }
        }
    }
}

@Composable
private fun CompletionStatRow(label: String, value: String, valueColor: Color) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(text = label, color = FocusPaper.TextMuted, fontSize = 12.sp)
        Text(text = value, color = valueColor, fontSize = 12.sp, fontWeight = FontWeight.Bold)
    }
}

@Composable
private fun FocusHistoryView(
    snapshot: FocusSessionSnapshot,
    onBack: () -> Unit,
    neo: Boolean = false
) {
    val context = LocalContext.current
    var logs by remember { mutableStateOf(FocusSessionStore.getSessionLogs(context)) }
    var showClearDialog by remember { mutableStateOf(false) }

    if (showClearDialog) {
        AlertDialog(
            onDismissRequest = { showClearDialog = false },
            containerColor = FocusPaper.WhiteCard,
            title = { Text("Clear Session Logs?", color = FocusPaper.TextPrimary, fontWeight = FontWeight.ExtraBold) },
            text = {
                Text(
                    text = "This clears the saved session log list on this device. Your streak and all-time totals stay intact.",
                    color = FocusPaper.TextMuted,
                    fontSize = 13.sp
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        FocusSessionStore.clearSessionLogs(context)
                        logs = emptyList()
                        showClearDialog = false
                    }
                ) {
                    Text("Clear", color = FocusPaper.Rose, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { showClearDialog = false }) {
                    Text("Cancel", color = FocusPaper.TextMuted)
                }
            }
        )
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(if (neo) Color.Transparent else FocusPaper.Bg)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 6.dp, bottom = 14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(42.dp)
                    .clip(CircleShape)
                    .background(FocusPaper.Sand)
                    .clickable(onClick = onBack),
                contentAlignment = Alignment.Center
            ) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back", tint = FocusPaper.TextPrimary, modifier = Modifier.size(19.dp))
            }
            Spacer(Modifier.width(12.dp))
            Text(
                text = "Focus History",
                color = FocusPaper.TextPrimary,
                fontSize = 20.sp,
                fontWeight = FontWeight.ExtraBold,
                letterSpacing = (-0.3).sp,
                modifier = Modifier.weight(1f)
            )
            if (logs.isNotEmpty()) {
                Box(
                    modifier = Modifier
                        .size(38.dp)
                        .clip(CircleShape)
                        .background(FocusPaper.Sand)
                        .clickable {
                            val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                            clipboard.setPrimaryClip(
                                ClipData.newPlainText("Focus Logs", FocusSessionStore.formatSessionLogsForCopy(context))
                            )
                            Toast.makeText(context, "Session logs copied", Toast.LENGTH_SHORT).show()
                        },
                    contentAlignment = Alignment.Center
                ) {
                    Icon(Icons.Default.ContentCopy, contentDescription = "Copy Logs", tint = FocusPaper.TextPrimary, modifier = Modifier.size(17.dp))
                }
                Spacer(Modifier.width(6.dp))
                Box(
                    modifier = Modifier
                        .size(38.dp)
                        .clip(CircleShape)
                        .background(FocusPaper.Sand)
                        .clickable { showClearDialog = true },
                    contentAlignment = Alignment.Center
                ) {
                    Icon(Icons.Default.Delete, contentDescription = "Clear Logs", tint = FocusPaper.Rose, modifier = Modifier.size(17.dp))
                }
            }
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = 14.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            FocusStatMiniCard("Best Streak", "${snapshot.bestStreakDays}d", FocusPaper.Coral, Modifier.weight(1f))
            FocusStatMiniCard("Completed", "${snapshot.totalCompletedSessions}", FocusPaper.TextPrimary, Modifier.weight(1f))
            FocusStatMiniCard("Today", formatEditorialDuration(snapshot.todayFocusSeconds / 60), FocusPaper.Violet, Modifier.weight(1f))
        }

        WeeklyStudyReportCard(
            logs = logs,
            currentStreakDays = snapshot.currentStreakDays
        )
        Spacer(Modifier.height(14.dp))

        if (logs.isEmpty()) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(24.dp))
                    .background(FocusPaper.Sand)
                    .padding(28.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(48.dp)
                        .clip(CircleShape)
                        .background(FocusPaper.WhiteCard),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(Icons.Default.LocalFireDepartment, contentDescription = null, tint = FocusPaper.Coral, modifier = Modifier.size(24.dp))
                }
                Text("No sessions logged yet", color = FocusPaper.TextPrimary, fontWeight = FontWeight.Bold, fontSize = 15.sp)
                Text(
                    text = "Finish a focus session to track your streak and weekly chart.",
                    color = FocusPaper.TextMuted,
                    fontSize = 12.sp,
                    textAlign = TextAlign.Center
                )
            }
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                contentPadding = PaddingValues(bottom = 16.dp)
            ) {
                items(logs, key = { "${it.timestamp}_${it.minutes}_${it.status}" }) { rec ->
                    val completed = rec.status.equals("Completed", ignoreCase = true)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(18.dp))
                            .background(FocusPaper.WhiteCard)
                            .border(1.dp, FocusPaper.SandDeep.copy(alpha = 0.7f), RoundedCornerShape(18.dp))
                            .padding(horizontal = 14.dp, vertical = 13.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier
                                .size(34.dp)
                                .clip(CircleShape)
                                .background(if (completed) FocusPaper.Coral.copy(alpha = 0.16f) else FocusPaper.Sand),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = subjectIconFor(rec.label),
                                contentDescription = null,
                                tint = if (completed) FocusPaper.Coral else FocusPaper.Amber,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                        Spacer(Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = rec.label + if (rec.strictMode) " · Strict" else "",
                                color = FocusPaper.TextPrimary,
                                fontSize = 13.5.sp,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = buildString {
                                    append(rec.status)
                                    append(" · ${formatRelativeTimestamp(rec.timestamp)}")
                                    if (rec.blockedAttempts > 0) {
                                        append(" · ${rec.blockedAttempts} blocked")
                                    }
                                },
                                color = FocusPaper.TextMuted,
                                fontSize = 11.sp
                            )
                        }
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(99.dp))
                                .background(if (completed) (if (FocusPalette.isDarkMode) FocusPaper.Coral else FocusPaper.Ink) else FocusPaper.Sand)
                                .padding(horizontal = 10.dp, vertical = 5.dp)
                        ) {
                            Text(
                                // Ended-early sessions show actual/planned ("12/25m"); completed
                                // sessions show just the duration ("25m") since actual == planned.
                                text = if (rec.minutes != rec.plannedMinutes) {
                                    "${rec.minutes}/${rec.plannedMinutes}m"
                                } else {
                                    "${rec.minutes}m"
                                },
                                color = if (completed) Color.White else FocusPaper.Amber,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.ExtraBold,
                                style = TextStyle(fontFeatureSettings = "tnum")
                            )
                        }
                    }
                }
            }
        }
    }
}
