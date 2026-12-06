package com.smartfocusai.app

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.widget.Toast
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
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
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
import androidx.compose.material.icons.automirrored.filled.TrendingUp
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.BarChart
import androidx.compose.material.icons.filled.CalendarToday
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Contacts
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Flag
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.LocalFireDepartment
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.MenuBook
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Schedule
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
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import kotlinx.coroutines.delay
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

@Composable
internal fun FocusHubPage(
    slots: List<List<String>>,
    installedApps: List<InstalledApp>,
    restrictedInstalledCount: Int,
    pendingPreset: FocusPresetRequest?,
    onPresetConsumed: () -> Unit,
    onRequestEditSlot: (Int) -> Unit,
    onOpenSlotApp: (String) -> Unit
) {
    val context = LocalContext.current
    val haptic = LocalHapticFeedback.current

    var snapshot by remember { mutableStateOf(FocusSessionStore.getSnapshot(context)) }
    var shieldEnabled by remember { mutableStateOf(AccessibilityHelper.isEnabled(context)) }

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
    var showCustomDurationDialog by remember { mutableStateOf(false) }
    var showGoalDialog by remember { mutableStateOf(false) }
    var showCustomLabelDialog by remember { mutableStateOf(false) }
    var subjectPickerExpanded by remember { mutableStateOf(false) }

    val presetDurations = listOf(5, 15, 25, 30, 45, 60, 90, 120)
    val featuredDurations = listOf(
        Triple(25, "Pomodoro", FocusPalette.CyanGlow),
        Triple(45, "Deep Work", FocusPalette.Blue),
        Triple(60, "Power Hour", FocusPalette.PurpleGlow)
    )
    val secondaryDurations = listOf(5, 15, 30, 90, 120)

    val selectedSlotPackages = slots.mapNotNull { it.firstOrNull() }.distinct()
    val totalLauncherAppsCount = installedApps.size + restrictedInstalledCount
    val blockedEstimatedCount = if (selectedBlockMode == FocusBlockMode.DEEP_LOCK) {
        totalLauncherAppsCount
    } else {
        (totalLauncherAppsCount - selectedSlotPackages.size).coerceAtLeast(0)
    }

    fun navigateTo(target: FocusSubScreen) {
        if (target != subScreen) {
            previousSubScreen = subScreen
            subScreen = target
        }
    }

    fun startFocusSession(withBlocking: Boolean) {
        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
        AccessibilityHelper.invalidateAllowlistCache()
        snapshot = FocusSessionStore.startSession(
            context = context,
            durationMinutes = selectedMinutes,
            label = selectedLabel,
            blockMode = selectedBlockMode,
            strictMode = strictMode,
            blockingEnabled = withBlocking,
            blockedAppsCount = if (withBlocking) blockedEstimatedCount else 0
        )
        FocusTimerService.start(context)
        pendingStartAfterPermission = false
        permissionWarning = ""
        subScreen = FocusSubScreen.TIMER
    }

    fun requestStartFocus() {
        val a11yNow = AccessibilityHelper.isEnabled(context)
        val overlayNow = AccessibilityHelper.hasOverlayPermission(context)
        shieldEnabled = a11yNow
        if (overlayNow || a11yNow) {
            // Start locked immediately as soon as either Instant Lock Overlay OR Accessibility is active!
            startFocusSession(withBlocking = true)
        } else {
            pendingStartAfterPermission = true
            permissionWarning = ""
            navigateTo(FocusSubScreen.A11Y_INTRO)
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
    }

    // Apply cross-tab "Focus Now" presets from Routine or Daily Reminder notification
    LaunchedEffect(pendingPreset?.id) {
        if (pendingPreset != null) {
            if (!snapshot.isActive) {
                selectedMinutes = pendingPreset.durationMinutes.coerceIn(1, 180)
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
    var usageAccessEnabled by remember { mutableStateOf(DigitalWellbeingUsage.hasUsageAccess(context)) }
    var isScreenPinned by remember { mutableStateOf(MainActivity.isScreenPinned(context)) }
    val essentialApps = remember { AccessibilityHelper.resolveEssentialQuickApps(context) }

    // Re-check Overlay, Usage Access, and Accessibility permissions immediately when returning from Settings
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        val enabledNow = AccessibilityHelper.isEnabled(context)
        val overlayNow = AccessibilityHelper.hasOverlayPermission(context)
        val usageNow = DigitalWellbeingUsage.hasUsageAccess(context)
        shieldEnabled = enabledNow
        overlayEnabled = overlayNow
        usageAccessEnabled = usageNow
        isScreenPinned = MainActivity.isScreenPinned(context)
        if ((overlayNow || enabledNow) && snapshot.isActive && !snapshot.blockingEnabled) {
            FocusSessionStore.enableBlockingForActiveSession(context, blockedEstimatedCount)
        }
        syncFromStore()
        if ((overlayNow || enabledNow) && pendingStartAfterPermission && subScreen == FocusSubScreen.A11Y_INTRO) {
            // If user already allowed Overlay + Usage (or Accessibility), auto-start right away
            if (enabledNow || (overlayNow && usageNow)) {
                if (snapshot.isActive && snapshot.isPaused) {
                    FocusTimerService.resume(context)
                    pendingStartAfterPermission = false
                    subScreen = FocusSubScreen.TIMER
                    syncFromStore()
                } else {
                    startFocusSession(withBlocking = true)
                }
            }
        }
    }

    // Smooth ticker while on the Focus tab
    LaunchedEffect(Unit) {
        while (true) {
            syncFromStore()
            isScreenPinned = MainActivity.isScreenPinned(context)
            if (subScreen == FocusSubScreen.A11Y_INTRO || subScreen == FocusSubScreen.A11Y_DISABLE) {
                shieldEnabled = AccessibilityHelper.isEnabled(context)
                overlayEnabled = AccessibilityHelper.hasOverlayPermission(context)
                usageAccessEnabled = DigitalWellbeingUsage.hasUsageAccess(context)
            }
            delay(500L)
        }
    }

    // Hardware Back steps back cleanly inside Focus sub-screens instead of exiting the app
    BackHandler(enabled = subScreen != FocusSubScreen.TIMER) {
        when (subScreen) {
            FocusSubScreen.A11Y_PRIVACY -> subScreen = previousSubScreen
            FocusSubScreen.A11Y_DISABLE -> subScreen =
                if (previousSubScreen == FocusSubScreen.A11Y_INTRO) FocusSubScreen.A11Y_INTRO
                else FocusSubScreen.TIMER
            FocusSubScreen.A11Y_INTRO -> {
                pendingStartAfterPermission = false
                subScreen = FocusSubScreen.TIMER
            }
            FocusSubScreen.COMPLETED, FocusSubScreen.HISTORY -> subScreen = FocusSubScreen.TIMER
            FocusSubScreen.TIMER -> Unit
        }
    }

    when (subScreen) {
        FocusSubScreen.A11Y_INTRO -> {
            AccessibilityIntroView(
                isAlreadyEnabled = shieldEnabled,
                warningText = permissionWarning,
                startedFromStartButton = pendingStartAfterPermission,
                onBack = {
                    pendingStartAfterPermission = false
                    subScreen = FocusSubScreen.TIMER
                },
                onOpenPrivacy = { navigateTo(FocusSubScreen.A11Y_PRIVACY) },
                onOpenDisableGuide = { navigateTo(FocusSubScreen.A11Y_DISABLE) },
                onContinueToSettings = { AccessibilityHelper.openSettings(context) },
                onOpenAppInfo = { AccessibilityHelper.openAppInfoSettings(context) },
                onVerifyNow = {
                    val enabledNow = AccessibilityHelper.isEnabled(context)
                    val overlayNow = AccessibilityHelper.hasOverlayPermission(context)
                    val usageNow = DigitalWellbeingUsage.hasUsageAccess(context)
                    shieldEnabled = enabledNow
                    overlayEnabled = overlayNow
                    usageAccessEnabled = usageNow
                    if (overlayNow || enabledNow) {
                        if (snapshot.isActive && !snapshot.blockingEnabled) {
                            FocusSessionStore.enableBlockingForActiveSession(context, blockedEstimatedCount)
                        }
                        if (pendingStartAfterPermission) {
                            if (snapshot.isActive && snapshot.isPaused) {
                                FocusTimerService.resume(context)
                                pendingStartAfterPermission = false
                                subScreen = FocusSubScreen.TIMER
                                syncFromStore()
                            } else {
                                startFocusSession(withBlocking = true)
                            }
                        } else {
                            subScreen = FocusSubScreen.TIMER
                        }
                    } else {
                        permissionWarning =
                            "Allow “Display over other apps” (Step 1 — 1 tap, no restriction) OR Accessibility Shield so Home & Recents stay locked."
                    }
                },
                onStartTimerOnly = {
                    if (snapshot.isActive && snapshot.isPaused) {
                        FocusTimerService.resume(context)
                        pendingStartAfterPermission = false
                        subScreen = FocusSubScreen.TIMER
                        syncFromStore()
                    } else {
                        startFocusSession(withBlocking = false)
                    }
                }
            )
            return
        }

        FocusSubScreen.A11Y_PRIVACY -> {
            AccessibilityPrivacyView(onBack = { subScreen = previousSubScreen })
            return
        }

        FocusSubScreen.A11Y_DISABLE -> {
            AccessibilityDisableGuideView(
                isShieldEnabled = shieldEnabled,
                onBack = {
                    subScreen = if (previousSubScreen == FocusSubScreen.A11Y_INTRO) {
                        FocusSubScreen.A11Y_INTRO
                    } else {
                        FocusSubScreen.TIMER
                    }
                },
                onOpenSettings = { AccessibilityHelper.openSettings(context) },
                onPreviewShield = {
                    context.startActivity(
                        Intent(context, FocusBlockActivity::class.java).apply {
                            putExtra(FocusBlockActivity.EXTRA_PREVIEW_MODE, true)
                        }
                    )
                }
            )
            return
        }

        FocusSubScreen.COMPLETED -> {
            val summary = completionSummary ?: FocusCompletionSummary(
                minutes = selectedMinutes,
                label = selectedLabel,
                blockedAppsCount = blockedEstimatedCount,
                blockedAttempts = 0,
                strictMode = strictMode,
                todayFocusSeconds = snapshot.todayFocusSeconds,
                todayCompletedSessions = snapshot.todayCompletedSessions,
                currentStreakDays = snapshot.currentStreakDays
            )
            FocusCompletionView(
                summary = summary,
                dailyGoalMinutes = snapshot.dailyGoalMinutes,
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

    val progressTarget = if (snapshot.isActive) {
        (displayedSeconds.toFloat() / totalPlannedSeconds.toFloat()).coerceIn(0f, 1f)
    } else {
        1f
    }
    val animatedProgress by animateFloatAsState(
        targetValue = progressTarget,
        animationSpec = tween(durationMillis = 420, easing = FastOutSlowInEasing),
        label = "focus_ring_progress"
    )

    val heroBrush = when {
        isRunning && (strictMode || selectedBlockMode == FocusBlockMode.DEEP_LOCK) -> FocusPalette.HeroGradientStrict
        isRunning -> FocusPalette.HeroGradientRunning
        else -> FocusPalette.HeroGradientIdle
    }

    val ringColors = when {
        isPaused -> listOf(FocusPalette.Amber, FocusPalette.CyanGlow, FocusPalette.Amber)
        strictMode || selectedBlockMode == FocusBlockMode.DEEP_LOCK ->
            listOf(FocusPalette.PurpleGlow, FocusPalette.Violet, FocusPalette.CyanGlow, FocusPalette.PurpleGlow)
        else -> listOf(FocusPalette.CyanGlow, FocusPalette.Cyan, FocusPalette.Blue, FocusPalette.CyanGlow)
    }

    val ringGlowColor = when {
        isPaused -> FocusPalette.Amber
        strictMode || selectedBlockMode == FocusBlockMode.DEEP_LOCK -> FocusPalette.PurpleGlow
        else -> FocusPalette.CyanGlow
    }

    val weekFocusSeconds = remember(snapshot.todayFocusSeconds, snapshot.totalCompletedSessions) {
        val sevenDaysAgo = System.currentTimeMillis() - 7L * 24L * 60L * 60L * 1000L
        val logSec = FocusSessionStore.getSessionLogs(context)
            .asSequence()
            .filter { it.timestamp >= sevenDaysAgo }
            .sumOf { it.minutes.coerceAtLeast(0) * 60 }
        maxOf(logSec, snapshot.todayFocusSeconds)
    }

    val goalTargetSec = (snapshot.dailyGoalMinutes * 60).coerceAtLeast(60)
    val goalProgress = (snapshot.todayFocusSeconds.toFloat() / goalTargetSec.toFloat()).coerceIn(0f, 1f)
    val goalPercent = (goalProgress * 100f).roundToInt()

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

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(bottom = 14.dp),
        verticalArrangement = Arrangement.spacedBy(13.dp)
    ) {
        // Brand Bar + Circular Utility Controls
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(34.dp)
                    .background(
                        Brush.radialGradient(
                            listOf(FocusPalette.CyanGlow.copy(alpha = 0.25f), Color.Transparent)
                        ),
                        CircleShape
                    ),
                contentAlignment = Alignment.Center
            ) {
                Image(
                    painter = painterResource(id = R.drawable.smart_focus_logo),
                    contentDescription = "Smart Focus AI",
                    modifier = Modifier
                        .size(32.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .border(
                            width = 1.dp,
                            brush = FocusPalette.glassBorder(FocusPalette.CyanGlow, topAlpha = 0.6f, bottomAlpha = 0.14f),
                            shape = RoundedCornerShape(10.dp)
                        ),
                    contentScale = ContentScale.Crop
                )
            }
            Spacer(Modifier.width(9.dp))
            Text(
                text = buildAnnotatedString {
                    withStyle(SpanStyle(color = FocusPalette.TextPrimary, fontWeight = FontWeight.ExtraBold)) {
                        append("Smart")
                    }
                    withStyle(SpanStyle(color = FocusPalette.Cyan, fontWeight = FontWeight.Bold)) {
                        append("Focus")
                    }
                },
                fontSize = 18.sp,
                letterSpacing = (-0.3).sp
            )

            Spacer(Modifier.weight(1f))

            val lockPillLabel = when {
                overlayEnabled && (shieldEnabled || usageAccessEnabled) -> "Max Lock"
                overlayEnabled -> "Screen Lock"
                shieldEnabled -> "Shield On"
                else -> "Setup Lock"
            }
            val lockPillColor = when {
                overlayEnabled && (shieldEnabled || usageAccessEnabled) -> FocusPalette.Emerald
                overlayEnabled || shieldEnabled -> FocusPalette.CyanGlow
                else -> FocusPalette.Amber
            }
            StatusBadgePill(
                label = lockPillLabel,
                dotColor = lockPillColor,
                modifier = Modifier.clickable {
                    pendingStartAfterPermission = false
                    permissionWarning = ""
                    navigateTo(FocusSubScreen.A11Y_INTRO)
                }
            )

            Spacer(Modifier.width(7.dp))

            IconButton(
                onClick = { navigateTo(FocusSubScreen.HISTORY) },
                modifier = Modifier
                    .size(36.dp)
                    .clip(CircleShape)
                    .background(FocusPalette.Surface)
                    .border(1.dp, FocusPalette.BorderStrong.copy(alpha = 0.85f), CircleShape)
            ) {
                Icon(
                    imageVector = Icons.Default.BarChart,
                    contentDescription = "Session History",
                    tint = FocusPalette.TextPrimary,
                    modifier = Modifier.size(18.dp)
                )
            }

            Spacer(Modifier.width(4.dp))

            Box {
                IconButton(
                    onClick = { showOverflowMenu = true },
                    modifier = Modifier
                        .size(34.dp)
                        .clip(CircleShape)
                        .background(FocusPalette.Surface.copy(alpha = 0.7f))
                        .border(1.dp, FocusPalette.Border, CircleShape)
                ) {
                    Icon(
                        imageVector = Icons.Default.MoreVert,
                        contentDescription = "Shield menu",
                        tint = FocusPalette.TextSecondary,
                        modifier = Modifier.size(18.dp)
                    )
                }

                DropdownMenu(
                    expanded = showOverflowMenu,
                    onDismissRequest = { showOverflowMenu = false },
                    modifier = Modifier.background(FocusPalette.Surface)
                ) {
                    DropdownMenuItem(
                        text = { Text("App Shield Setup", color = FocusPalette.TextPrimary) },
                        onClick = {
                            showOverflowMenu = false
                            pendingStartAfterPermission = false
                            navigateTo(FocusSubScreen.A11Y_INTRO)
                        }
                    )
                    DropdownMenuItem(
                        text = { Text("Preview Block Screen", color = FocusPalette.TextPrimary) },
                        onClick = {
                            showOverflowMenu = false
                            context.startActivity(
                                Intent(context, FocusBlockActivity::class.java).apply {
                                    putExtra(FocusBlockActivity.EXTRA_PREVIEW_MODE, true)
                                }
                            )
                        }
                    )
                    DropdownMenuItem(
                        text = { Text("Privacy & Data Safety", color = FocusPalette.TextPrimary) },
                        onClick = {
                            showOverflowMenu = false
                            navigateTo(FocusSubScreen.A11Y_PRIVACY)
                        }
                    )
                    DropdownMenuItem(
                        text = { Text("Disable Guide", color = FocusPalette.TextPrimary) },
                        onClick = {
                            showOverflowMenu = false
                            navigateTo(FocusSubScreen.A11Y_DISABLE)
                        }
                    )
                }
            }
        }

        // Crisp Editorial Title & Tagline
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 2.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Text(
                text = if (isRunning) "Deep Focus" else "Study Timer",
                color = FocusPalette.TextPrimary,
                fontSize = 28.sp,
                fontWeight = FontWeight.ExtraBold,
                letterSpacing = (-0.6).sp
            )
            Text(
                text = when {
                    isRunning && snapshot.blockingEnabled ->
                        "Shielding $blockedEstimatedCount distracting apps · ${selectedBlockMode.title}"
                    isPaused -> "Session paused · Resume whenever you're ready."
                    else -> "Focus. Learn. Understand."
                },
                color = FocusPalette.TextMuted,
                fontSize = 13.sp,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }

        // Subtle nudge banner if running without Overlay or Accessibility lock enabled
        if (snapshot.isActive && !overlayEnabled && !shieldEnabled) {
            Surface(
                color = FocusPalette.Amber.copy(alpha = 0.12f),
                shape = RoundedCornerShape(16.dp),
                border = BorderStroke(1.dp, FocusPalette.Amber.copy(alpha = 0.45f)),
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable {
                        AccessibilityHelper.openOverlaySettings(context)
                    }
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(Icons.Default.Info, contentDescription = null, tint = FocusPalette.Amber, modifier = Modifier.size(16.dp))
                    Text(
                        text = "Back is locked. Tap here (1 tap) to allow Screen Lock Overlay so Home & Recents stay blocked too.",
                        color = FocusPalette.Amber,
                        fontSize = 11.sp,
                        lineHeight = 15.sp,
                        fontWeight = FontWeight.Medium
                    )
                }
            }
        }

        // Hero Luminous Study Timer Card
        val heroBorderAccent = when {
            isRunning && strictMode -> FocusPalette.PurpleGlow
            isRunning -> FocusPalette.CyanGlow
            isPaused -> FocusPalette.Amber
            else -> FocusPalette.Cyan
        }
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(30.dp))
                .background(heroBrush)
                .background(
                    Brush.radialGradient(
                        colors = listOf(
                            ringGlowColor.copy(alpha = if (isRunning) 0.18f else 0.11f),
                            FocusPalette.Blue.copy(alpha = 0.05f),
                            Color.Transparent
                        ),
                        center = Offset(500f, 340f),
                        radius = 720f
                    )
                )
                .border(
                    width = 1.dp,
                    brush = FocusPalette.glassBorder(
                        accent = heroBorderAccent,
                        topAlpha = if (isRunning) 0.58f else 0.34f,
                        bottomAlpha = 0.08f
                    ),
                    shape = RoundedCornerShape(30.dp)
                )
                .padding(horizontal = 18.dp, vertical = 20.dp)
        ) {
            Column(
                modifier = Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                // Multi-Layer Luminous Neon Circular Dial
                Box(
                    modifier = Modifier.size(246.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Canvas(modifier = Modifier.fillMaxSize()) {
                        val strokePx = 12.dp.toPx()
                        val midGlowPx = 24.dp.toPx()
                        val wideGlowPx = 38.dp.toPx()
                        val inset = wideGlowPx / 2f
                        val ringSize = Size(size.width - wideGlowPx, size.height - wideGlowPx)
                        val center = Offset(size.width / 2f, size.height / 2f)
                        val radius = ringSize.width / 2f
                        val sweepAngle = 360f * animatedProgress

                        // Subtle concentric precision tick marks inside the ring
                        val tickOuter = radius - strokePx * 1.05f
                        val tickInnerMajor = tickOuter - 6.5.dp.toPx()
                        val tickInnerMinor = tickOuter - 3.dp.toPx()
                        for (i in 0 until 48) {
                            val angleRad = (i * 7.5 - 90.0) * PI / 180.0
                            val isMajor = i % 4 == 0
                            val rIn = if (isMajor) tickInnerMajor else tickInnerMinor
                            drawLine(
                                color = ringGlowColor.copy(alpha = if (isMajor) 0.22f else 0.08f),
                                start = Offset(
                                    center.x + (rIn * cos(angleRad)).toFloat(),
                                    center.y + (rIn * sin(angleRad)).toFloat()
                                ),
                                end = Offset(
                                    center.x + (tickOuter * cos(angleRad)).toFloat(),
                                    center.y + (tickOuter * sin(angleRad)).toFloat()
                                ),
                                strokeWidth = if (isMajor) 1.5.dp.toPx() else 0.9.dp.toPx(),
                                cap = StrokeCap.Round
                            )
                        }

                        // Thin dark inner halo rim
                        drawCircle(
                            color = ringGlowColor.copy(alpha = 0.05f),
                            radius = radius - strokePx * 0.55f,
                            center = center
                        )

                        // Sleek recessed background track
                        drawArc(
                            color = Color.White.copy(alpha = 0.08f),
                            startAngle = 0f,
                            sweepAngle = 360f,
                            useCenter = false,
                            topLeft = Offset(inset, inset),
                            size = ringSize,
                            style = Stroke(width = 4.dp.toPx(), cap = StrokeCap.Round)
                        )

                        // Wide ambient neon outer bloom
                        if (sweepAngle > 0.5f) {
                            drawArc(
                                color = ringGlowColor.copy(alpha = if (isRunning) 0.14f else 0.09f),
                                startAngle = -90f,
                                sweepAngle = sweepAngle,
                                useCenter = false,
                                topLeft = Offset(inset, inset),
                                size = ringSize,
                                style = Stroke(width = wideGlowPx, cap = StrokeCap.Round)
                            )
                            drawArc(
                                color = ringGlowColor.copy(alpha = if (isRunning) 0.24f else 0.16f),
                                startAngle = -90f,
                                sweepAngle = sweepAngle,
                                useCenter = false,
                                topLeft = Offset(inset, inset),
                                size = ringSize,
                                style = Stroke(width = midGlowPx, cap = StrokeCap.Round)
                            )
                            // Primary luminous gradient arc
                            drawArc(
                                brush = Brush.sweepGradient(colors = ringColors),
                                startAngle = -90f,
                                sweepAngle = sweepAngle,
                                useCenter = false,
                                topLeft = Offset(inset, inset),
                                size = ringSize,
                                style = Stroke(width = strokePx, cap = StrokeCap.Round)
                            )
                            // Subtle bright specular node at the leading edge
                            if (animatedProgress in 0.02f..0.995f) {
                                val tipRad = (sweepAngle - 90f) * PI / 180.0
                                val tip = Offset(
                                    center.x + (radius * cos(tipRad)).toFloat(),
                                    center.y + (radius * sin(tipRad)).toFloat()
                                )
                                drawCircle(
                                    color = Color.White.copy(alpha = 0.92f),
                                    radius = strokePx * 0.34f,
                                    center = tip
                                )
                            }
                        }
                    }

                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(30.dp)
                                .clip(CircleShape)
                                .background(ringGlowColor.copy(alpha = 0.14f))
                                .border(1.dp, ringGlowColor.copy(alpha = 0.35f), CircleShape),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = if (strictMode || selectedBlockMode == FocusBlockMode.DEEP_LOCK) {
                                    Icons.Default.Lock
                                } else {
                                    Icons.Default.Shield
                                },
                                contentDescription = null,
                                tint = ringGlowColor,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                        Spacer(Modifier.height(2.dp))
                        Text(
                            text = formatCountdownClock(displayedSeconds),
                            color = FocusPalette.TextPrimary,
                            fontSize = if (displayedSeconds >= 3600) 35.sp else 48.sp,
                            fontWeight = FontWeight.ExtraBold,
                            letterSpacing = (-1.0).sp,
                            style = TextStyle(fontFeatureSettings = "tnum")
                        )
                        Text(
                            text = when {
                                isRunning && strictMode -> "Strict · Time remaining"
                                isRunning -> "Time remaining"
                                isPaused -> "Paused · Tap Resume"
                                else -> "Ends at ${formatEndClockTime(displayedSeconds)}"
                            },
                            color = FocusPalette.TextMuted,
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.Medium
                        )
                        if (isRunning) {
                            Text(
                                text = "Ends ${formatEndClockTime(displayedSeconds)}" +
                                    if (snapshot.addedSeconds > 0) " · +${snapshot.addedSeconds / 60}m" else "",
                                color = ringGlowColor.copy(alpha = 0.9f),
                                fontSize = 10.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }
                }

                // Live blocked-attempts badge while active
                if (snapshot.isActive && snapshot.blockingEnabled) {
                    StatusBadgePill(
                        label = if (snapshot.sessionBlockedAttempts > 0) {
                            "${snapshot.sessionBlockedAttempts} distraction${if (snapshot.sessionBlockedAttempts == 1) "" else "s"} shielded this session"
                        } else {
                            "Shielding $blockedEstimatedCount distracting apps"
                        },
                        dotColor = if (snapshot.sessionBlockedAttempts > 0) FocusPalette.Emerald else FocusPalette.CyanGlow
                    )
                }

                // Twin Action Pill Controls
                if (!snapshot.isActive) {
                    // Luminous Gradient Start Pill Button
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(54.dp)
                            .clip(RoundedCornerShape(18.dp))
                            .background(if (strictMode) FocusPalette.PauseButtonBrush else FocusPalette.StartButtonBrush)
                            .border(
                                1.dp,
                                Color.White.copy(alpha = 0.28f),
                                RoundedCornerShape(18.dp)
                            )
                            .clickable { requestStartFocus() },
                        contentAlignment = Alignment.Center
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.PlayArrow,
                                contentDescription = null,
                                tint = if (strictMode) Color.White else FocusPalette.OnAccent,
                                modifier = Modifier.size(22.dp)
                            )
                            Text(
                                text = if (shieldEnabled) {
                                    "Start Focus · ${selectedMinutes}m"
                                } else {
                                    "Set Up Shield & Start"
                                },
                                color = if (strictMode) Color.White else FocusPalette.OnAccent,
                                fontWeight = FontWeight.ExtraBold,
                                fontSize = 15.5.sp,
                                letterSpacing = 0.1.sp
                            )
                        }
                    }
                } else {
                    // Active / Paused Twin Gradient Pill Buttons (End Focus intentionally omitted — unlocks at 00:00)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        if (isRunning && !snapshot.strictMode) {
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .height(50.dp)
                                    .clip(RoundedCornerShape(16.dp))
                                    .background(FocusPalette.PauseButtonBrush)
                                    .border(1.dp, Color.White.copy(alpha = 0.24f), RoundedCornerShape(16.dp))
                                    .clickable {
                                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                        FocusTimerService.pause(context)
                                        syncFromStore()
                                    },
                                contentAlignment = Alignment.Center
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                                ) {
                                    Icon(Icons.Default.Pause, contentDescription = null, tint = Color.White, modifier = Modifier.size(19.dp))
                                    Text("Pause", color = Color.White, fontWeight = FontWeight.ExtraBold, fontSize = 14.sp)
                                }
                            }
                        } else if (isPaused) {
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .height(50.dp)
                                    .clip(RoundedCornerShape(16.dp))
                                    .background(FocusPalette.StartButtonBrush)
                                    .border(1.dp, Color.White.copy(alpha = 0.28f), RoundedCornerShape(16.dp))
                                    .clickable {
                                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                        if (!snapshot.blockingEnabled || AccessibilityHelper.isEnabled(context)) {
                                            FocusTimerService.resume(context)
                                            syncFromStore()
                                        } else {
                                            pendingStartAfterPermission = true
                                            navigateTo(FocusSubScreen.A11Y_INTRO)
                                        }
                                    },
                                contentAlignment = Alignment.Center
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                                ) {
                                    Icon(Icons.Default.PlayArrow, contentDescription = null, tint = FocusPalette.OnAccent, modifier = Modifier.size(20.dp))
                                    Text("Resume", color = FocusPalette.OnAccent, fontWeight = FontWeight.ExtraBold, fontSize = 14.sp)
                                }
                            }
                        }

                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .height(50.dp)
                                .clip(RoundedCornerShape(16.dp))
                                .background(FocusPalette.CardSoft)
                                .border(1.dp, FocusPalette.Cyan.copy(alpha = 0.48f), RoundedCornerShape(16.dp))
                                .clickable {
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    FocusTimerService.addTime(context, 300)
                                    syncFromStore()
                                    Toast.makeText(context, "Added 5 minutes", Toast.LENGTH_SHORT).show()
                                },
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = "+5m Extend",
                                color = FocusPalette.CyanGlow,
                                fontWeight = FontWeight.ExtraBold,
                                fontSize = 14.sp
                            )
                        }
                    }
                    Text(
                        text = if (snapshot.strictMode) {
                            "Strict Focus · Unlocks automatically at 00:00"
                        } else {
                            "Focus Active · Unlocks automatically at 00:00"
                        },
                        color = FocusPalette.TextMuted,
                        fontSize = 11.sp,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
        }

        // Compact 1-tap Screen Pinning bar during active sessions (native Android OS lock for Home & Recents)
        if (isRunning || isPaused) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Surface(
                    color = if (overlayEnabled) FocusPalette.Emerald.copy(alpha = 0.12f) else FocusPalette.Amber.copy(alpha = 0.14f),
                    shape = RoundedCornerShape(14.dp),
                    border = BorderStroke(
                        1.dp,
                        if (overlayEnabled) FocusPalette.Emerald.copy(alpha = 0.45f) else FocusPalette.Amber.copy(alpha = 0.55f)
                    ),
                    modifier = Modifier
                        .weight(1f)
                        .clickable {
                            if (!overlayEnabled) {
                                AccessibilityHelper.openOverlaySettings(context)
                            } else if (!usageAccessEnabled && !shieldEnabled) {
                                AccessibilityHelper.openUsageAccessSettingsSafe(context)
                            } else {
                                Toast.makeText(
                                    context,
                                    "Instant Focus Screen Lock is active (Back, Home & Recents locked).",
                                    Toast.LENGTH_SHORT
                                ).show()
                            }
                        }
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Lock,
                            contentDescription = null,
                            tint = if (overlayEnabled) FocusPalette.Emerald else FocusPalette.Amber,
                            modifier = Modifier.size(15.dp)
                        )
                        Text(
                            text = when {
                                overlayEnabled && (usageAccessEnabled || shieldEnabled) -> "Full Lock Active"
                                overlayEnabled -> "Enable Auto Re-Lock"
                                else -> "Tap: Lock Home/Recents"
                            },
                            color = if (overlayEnabled) FocusPalette.Emerald else FocusPalette.Amber,
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                Surface(
                    color = if (isScreenPinned) FocusPalette.PurpleGlow.copy(alpha = 0.2f) else FocusPalette.Surface,
                    shape = RoundedCornerShape(14.dp),
                    border = BorderStroke(
                        1.dp,
                        if (isScreenPinned) FocusPalette.PurpleGlow.copy(alpha = 0.7f) else FocusPalette.BorderStrong
                    ),
                    modifier = Modifier.clickable {
                        if (isScreenPinned) {
                            if (snapshot.strictMode) {
                                Toast.makeText(context, "Strict Mode — unpins automatically when timer ends.", Toast.LENGTH_SHORT).show()
                            } else {
                                MainActivity.releaseScreenPinIfActive(forAllowedLaunch = false)
                                isScreenPinned = false
                            }
                        } else {
                            if (MainActivity.requestScreenPin(context)) {
                                isScreenPinned = true
                            }
                        }
                    }
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Shield,
                            contentDescription = null,
                            tint = if (isScreenPinned) FocusPalette.PurpleGlow else FocusPalette.CyanGlow,
                            modifier = Modifier.size(15.dp)
                        )
                        Text(
                            text = if (isScreenPinned) "Pinned ✓" else "Pin Screen",
                            color = if (isScreenPinned) FocusPalette.PurpleGlow else FocusPalette.TextPrimary,
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }
        }

        // Subject / Session Label Selector Capsule (clean dropdown row)
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(
                text = "Subject",
                color = FocusPalette.TextMuted,
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.padding(start = 4.dp)
            )
            Surface(
                color = FocusPalette.Surface,
                shape = RoundedCornerShape(18.dp),
                border = BorderStroke(
                    1.dp,
                    if (subjectPickerExpanded && !snapshot.isActive) FocusPalette.Cyan.copy(alpha = 0.55f) else FocusPalette.Border
                ),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable(enabled = !snapshot.isActive) {
                                subjectPickerExpanded = !subjectPickerExpanded
                            }
                            .padding(horizontal = 12.dp, vertical = 11.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier
                                .size(34.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .background(FocusPalette.Violet.copy(alpha = 0.18f))
                                .border(1.dp, FocusPalette.Violet.copy(alpha = 0.42f), RoundedCornerShape(10.dp)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Default.MenuBook,
                                contentDescription = null,
                                tint = FocusPalette.Lavender,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                        Spacer(Modifier.width(12.dp))
                        Text(
                            text = selectedLabel,
                            color = FocusPalette.TextPrimary,
                            fontSize = 14.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                        if (!snapshot.isActive) {
                            Icon(
                                imageVector = if (subjectPickerExpanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                                contentDescription = "Choose subject",
                                tint = FocusPalette.TextMuted,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }

                    AnimatedVisibility(
                        visible = subjectPickerExpanded && !snapshot.isActive,
                        enter = expandVertically() + fadeIn(),
                        exit = shrinkVertically() + fadeOut()
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(start = 12.dp, end = 12.dp, bottom = 12.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            HorizontalDivider(color = FocusPalette.Border.copy(alpha = 0.65f))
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
                                    Surface(
                                        color = if (active) FocusPalette.Cyan.copy(alpha = 0.2f) else FocusPalette.Card,
                                        shape = RoundedCornerShape(99.dp),
                                        border = BorderStroke(
                                            1.dp,
                                            if (active) FocusPalette.CyanGlow.copy(alpha = 0.7f) else FocusPalette.Border
                                        ),
                                        modifier = Modifier.clickable {
                                            selectedLabel = label
                                            FocusSessionStore.savePreferencesSelection(
                                                context, selectedMinutes, label, selectedBlockMode, strictMode
                                            )
                                            subjectPickerExpanded = false
                                        }
                                    ) {
                                        Text(
                                            text = label,
                                            color = if (active) FocusPalette.CyanGlow else FocusPalette.TextSecondary,
                                            fontSize = 11.5.sp,
                                            fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
                                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                                        )
                                    }
                                }
                                Surface(
                                    color = FocusPalette.Violet.copy(alpha = 0.14f),
                                    shape = RoundedCornerShape(99.dp),
                                    border = BorderStroke(1.dp, FocusPalette.Violet.copy(alpha = 0.45f)),
                                    modifier = Modifier.clickable { showCustomLabelDialog = true }
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Icon(Icons.Default.Edit, contentDescription = null, tint = FocusPalette.Lavender, modifier = Modifier.size(12.dp))
                                        Spacer(Modifier.width(4.dp))
                                        Text("Custom", color = FocusPalette.Lavender, fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold)
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        // Idle Configuration: 3 Big-Numeral Duration Tiles + Secondary Presets + Quick-Mode Strip
        if (!snapshot.isActive) {
            Surface(
                color = FocusPalette.Surface,
                shape = RoundedCornerShape(24.dp),
                border = BorderStroke(1.dp, FocusPalette.Border),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    // 3-Column Big-Numeral Duration Cards (25 | 45 | 60)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        featuredDurations.forEach { (mins, caption, tileAccent) ->
                            val isSel = selectedMinutes == mins
                            Column(
                                modifier = Modifier
                                    .weight(1f)
                                    .clip(RoundedCornerShape(18.dp))
                                    .background(
                                        if (isSel) {
                                            Brush.verticalGradient(
                                                listOf(tileAccent.copy(alpha = 0.22f), FocusPalette.Card)
                                            )
                                        } else {
                                            Brush.verticalGradient(
                                                listOf(FocusPalette.Card, FocusPalette.BgElevated)
                                            )
                                        }
                                    )
                                    .border(
                                        width = if (isSel) 1.4.dp else 1.dp,
                                        color = if (isSel) tileAccent.copy(alpha = 0.78f) else FocusPalette.Border,
                                        shape = RoundedCornerShape(18.dp)
                                    )
                                    .clickable {
                                        selectedMinutes = mins
                                        FocusSessionStore.savePreferencesSelection(
                                            context, mins, selectedLabel, selectedBlockMode, strictMode
                                        )
                                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    }
                                    .padding(vertical = 12.dp, horizontal = 6.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(2.dp)
                            ) {
                                Text(
                                    text = caption,
                                    color = if (isSel) tileAccent else FocusPalette.TextMuted,
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1
                                )
                                Text(
                                    text = "$mins",
                                    color = if (isSel) Color.White else FocusPalette.TextPrimary,
                                    fontSize = 30.sp,
                                    fontWeight = FontWeight.ExtraBold,
                                    letterSpacing = (-0.8).sp,
                                    style = TextStyle(fontFeatureSettings = "tnum")
                                )
                                Text(
                                    text = "mins",
                                    color = if (isSel) tileAccent.copy(alpha = 0.9f) else FocusPalette.TextMuted,
                                    fontSize = 9.5.sp,
                                    fontWeight = FontWeight.Medium
                                )
                            }
                        }
                    }

                    // Secondary Preset Pills + Custom Duration
                    val isCustom = selectedMinutes !in presetDurations
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        secondaryDurations.forEach { mins ->
                            val isSel = selectedMinutes == mins
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(99.dp))
                                    .background(if (isSel) FocusPalette.Cyan.copy(alpha = 0.22f) else FocusPalette.Card)
                                    .border(
                                        1.dp,
                                        if (isSel) FocusPalette.CyanGlow.copy(alpha = 0.7f) else FocusPalette.Border,
                                        RoundedCornerShape(99.dp)
                                    )
                                    .clickable {
                                        selectedMinutes = mins
                                        FocusSessionStore.savePreferencesSelection(
                                            context, mins, selectedLabel, selectedBlockMode, strictMode
                                        )
                                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    }
                                    .padding(horizontal = 13.dp, vertical = 7.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = "${mins}m",
                                    color = if (isSel) FocusPalette.CyanGlow else FocusPalette.TextSecondary,
                                    fontSize = 11.5.sp,
                                    fontWeight = if (isSel) FontWeight.ExtraBold else FontWeight.Medium,
                                    style = TextStyle(fontFeatureSettings = "tnum")
                                )
                            }
                        }
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(99.dp))
                                .background(
                                    if (isCustom) FocusPalette.PurpleGlow.copy(alpha = 0.22f)
                                    else FocusPalette.Card
                                )
                                .border(
                                    1.dp,
                                    if (isCustom) FocusPalette.PurpleGlow.copy(alpha = 0.7f) else FocusPalette.Border,
                                    RoundedCornerShape(99.dp)
                                )
                                .clickable { showCustomDurationDialog = true }
                                .padding(horizontal = 12.dp, vertical = 7.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Tune,
                                    contentDescription = null,
                                    tint = if (isCustom) FocusPalette.PurpleGlow else FocusPalette.TextMuted,
                                    modifier = Modifier.size(13.dp)
                                )
                                Text(
                                    text = if (isCustom) "${selectedMinutes}m" else "Custom",
                                    color = if (isCustom) FocusPalette.PurpleGlow else FocusPalette.TextSecondary,
                                    fontSize = 11.5.sp,
                                    fontWeight = if (isCustom) FontWeight.ExtraBold else FontWeight.Medium
                                )
                            }
                        }
                    }

                    // 4-Column Quick-Action Mode Strip
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(16.dp))
                            .background(FocusPalette.BgElevated)
                            .border(1.dp, FocusPalette.Border.copy(alpha = 0.8f), RoundedCornerShape(16.dp))
                            .padding(vertical = 8.dp, horizontal = 4.dp),
                        horizontalArrangement = Arrangement.SpaceEvenly,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        val isDeep = selectedBlockMode == FocusBlockMode.DEEP_LOCK
                        FocusQuickModeItem(
                            icon = Icons.Default.Lock,
                            label = "Strict",
                            subLabel = if (strictMode) "ON" else "OFF",
                            active = strictMode,
                            tint = FocusPalette.PurpleGlow,
                            modifier = Modifier.weight(1f),
                            onClick = {
                                strictMode = !strictMode
                                FocusSessionStore.savePreferencesSelection(
                                    context, selectedMinutes, selectedLabel, selectedBlockMode, strictMode
                                )
                            }
                        )
                        FocusQuickModeItem(
                            icon = Icons.Default.Shield,
                            label = if (isDeep) "Deep Lock" else "Slots",
                            subLabel = if (isDeep) "0 apps" else "${selectedSlotPackages.size} open",
                            active = isDeep,
                            tint = if (isDeep) FocusPalette.Violet else FocusPalette.Cyan,
                            modifier = Modifier.weight(1f),
                            onClick = {
                                val next = if (isDeep) FocusBlockMode.ALLOWLIST_SLOTS else FocusBlockMode.DEEP_LOCK
                                selectedBlockMode = next
                                FocusSessionStore.savePreferencesSelection(
                                    context, selectedMinutes, selectedLabel, next, strictMode
                                )
                            }
                        )
                        FocusQuickModeItem(
                            icon = Icons.Default.Tune,
                            label = "Custom",
                            subLabel = "1–180m",
                            active = isCustom,
                            tint = FocusPalette.CyanGlow,
                            modifier = Modifier.weight(1f),
                            onClick = { showCustomDurationDialog = true }
                        )
                        FocusQuickModeItem(
                            icon = Icons.Default.Flag,
                            label = "Goal",
                            subLabel = "${snapshot.dailyGoalMinutes}m/d",
                            active = goalProgress >= 1f,
                            tint = FocusPalette.Emerald,
                            modifier = Modifier.weight(1f),
                            onClick = { showGoalDialog = true }
                        )
                    }

                    // Block Mode full segmented toggle + Strict Mode switch card for explicit clarity
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(99.dp))
                            .background(FocusPalette.BgElevated)
                            .border(1.dp, FocusPalette.Border, RoundedCornerShape(99.dp))
                            .padding(4.dp),
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        FocusBlockMode.entries.forEach { mode ->
                            val isSel = selectedBlockMode == mode
                            val isModeDeep = mode == FocusBlockMode.DEEP_LOCK
                            val activeBg = if (isModeDeep) FocusPalette.PauseButtonBrush else FocusPalette.StartButtonBrush
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .clip(RoundedCornerShape(99.dp))
                                    .then(
                                        if (isSel) Modifier.background(activeBg)
                                        else Modifier.background(Color.Transparent)
                                    )
                                    .clickable {
                                        selectedBlockMode = mode
                                        FocusSessionStore.savePreferencesSelection(
                                            context, selectedMinutes, selectedLabel, mode, strictMode
                                        )
                                    }
                                    .padding(vertical = 8.dp, horizontal = 8.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = if (isModeDeep) "Deep Lock · 0 apps" else "Study Slots · ${selectedSlotPackages.size}",
                                    color = when {
                                        isSel && isModeDeep -> Color.White
                                        isSel -> FocusPalette.OnAccent
                                        else -> FocusPalette.TextMuted
                                    },
                                    fontSize = 11.5.sp,
                                    fontWeight = if (isSel) FontWeight.ExtraBold else FontWeight.Medium,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(16.dp))
                            .background(FocusPalette.Card.copy(alpha = 0.72f))
                            .border(
                                1.dp,
                                if (strictMode) FocusPalette.PurpleGlow.copy(alpha = 0.5f) else FocusPalette.Border,
                                RoundedCornerShape(16.dp)
                            )
                            .clickable {
                                strictMode = !strictMode
                                FocusSessionStore.savePreferencesSelection(
                                    context, selectedMinutes, selectedLabel, selectedBlockMode, strictMode
                                )
                            }
                            .padding(horizontal = 12.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier
                                .size(30.dp)
                                .clip(CircleShape)
                                .background(
                                    if (strictMode) FocusPalette.PurpleGlow.copy(alpha = 0.2f)
                                    else FocusPalette.BgElevated
                                ),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Default.Lock,
                                contentDescription = null,
                                tint = if (strictMode) FocusPalette.PurpleGlow else FocusPalette.TextMuted,
                                modifier = Modifier.size(15.dp)
                            )
                        }
                        Spacer(Modifier.width(10.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Strict Mode",
                                color = FocusPalette.TextPrimary,
                                fontSize = 12.5.sp,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = "Locks Pause until timer reaches 00:00",
                                color = FocusPalette.TextMuted,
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
                                checkedTrackColor = FocusPalette.PurpleGlow,
                                uncheckedThumbColor = FocusPalette.TextMuted,
                                uncheckedTrackColor = FocusPalette.BgElevated
                            )
                        )
                    }
                }
            }
        }

        // Idle lock-readiness nudge so user can arm instant Home/Recents lock in 1 tap before starting
        if (!isRunning && !isPaused && (!overlayEnabled || (!usageAccessEnabled && !shieldEnabled))) {
            Surface(
                color = if (!overlayEnabled) FocusPalette.Amber.copy(alpha = 0.10f) else FocusPalette.Cyan.copy(alpha = 0.08f),
                shape = RoundedCornerShape(16.dp),
                border = BorderStroke(
                    1.dp,
                    if (!overlayEnabled) FocusPalette.Amber.copy(alpha = 0.42f) else FocusPalette.Cyan.copy(alpha = 0.35f)
                ),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.Lock,
                        contentDescription = null,
                        tint = if (!overlayEnabled) FocusPalette.Amber else FocusPalette.Cyan,
                        modifier = Modifier.size(17.dp)
                    )
                    Text(
                        text = if (!overlayEnabled) {
                            "Allow “Display over other apps” (1 tap) so Home & Recents never exit Focus Timer."
                        } else {
                            "Allow “Usage access” (1 tap) to auto re-lock after exiting Phone or Study Slots."
                        },
                        color = FocusPalette.TextSecondary,
                        fontSize = 11.sp,
                        lineHeight = 15.sp,
                        modifier = Modifier.weight(1f)
                    )
                    TextButton(
                        onClick = {
                            if (!overlayEnabled) {
                                AccessibilityHelper.openOverlaySettings(context)
                            } else {
                                AccessibilityHelper.openUsageAccessSettingsSafe(context)
                            }
                        },
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp)
                    ) {
                        Text(
                            "Allow",
                            color = if (!overlayEnabled) FocusPalette.Amber else FocusPalette.CyanGlow,
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }
        }

        val isDeepLock = selectedBlockMode == FocusBlockMode.DEEP_LOCK

        // During an active session, show Phone / SMS / Contacts + Allowed Slots RIGHT under the timer!
        if (isRunning || isPaused) {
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

        // Glassy Today & Week Focus Card + Striped Daily Goal Progress Bar
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(24.dp))
                .background(
                    Brush.verticalGradient(
                        listOf(FocusPalette.Card.copy(alpha = 0.85f), FocusPalette.Surface)
                    )
                )
                .border(
                    1.dp,
                    FocusPalette.glassBorder(FocusPalette.Cyan, topAlpha = 0.30f, bottomAlpha = 0.08f),
                    RoundedCornerShape(24.dp)
                )
                .clickable { showGoalDialog = true }
                .padding(16.dp)
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(28.dp)
                                .clip(RoundedCornerShape(8.dp))
                                .background(FocusPalette.BgElevated)
                                .border(1.dp, FocusPalette.Border, RoundedCornerShape(8.dp)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Default.CalendarToday,
                                contentDescription = null,
                                tint = FocusPalette.TextSecondary,
                                modifier = Modifier.size(14.dp)
                            )
                        }
                        Text(
                            text = "Today",
                            color = FocusPalette.TextPrimary,
                            fontSize = 14.5.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }

                    Surface(
                        color = FocusPalette.BgElevated,
                        shape = RoundedCornerShape(99.dp),
                        border = BorderStroke(1.dp, FocusPalette.BorderStrong.copy(alpha = 0.75f)),
                        modifier = Modifier.clickable { navigateTo(FocusSubScreen.HISTORY) }
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                            Text(
                                text = "View all",
                                color = FocusPalette.TextSecondary,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                            Icon(
                                imageVector = Icons.Default.ChevronRight,
                                contentDescription = null,
                                tint = FocusPalette.TextMuted,
                                modifier = Modifier.size(14.dp)
                            )
                        }
                    }
                }

                // 2-Column Focused / Week Summary with vertical hairline divider
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        modifier = Modifier.weight(1f),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(34.dp)
                                .clip(CircleShape)
                                .background(FocusPalette.Cyan.copy(alpha = 0.14f)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Default.Schedule,
                                contentDescription = null,
                                tint = FocusPalette.CyanGlow,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                        Column {
                            Text(
                                text = DigitalWellbeingUsage.formatDurationShort(snapshot.todayFocusSeconds * 1000L),
                                color = FocusPalette.TextPrimary,
                                fontSize = 20.sp,
                                fontWeight = FontWeight.ExtraBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                style = TextStyle(fontFeatureSettings = "tnum")
                            )
                            Text(
                                text = "focused",
                                color = FocusPalette.TextMuted,
                                fontSize = 11.sp
                            )
                        }
                    }

                    Box(
                        modifier = Modifier
                            .width(1.dp)
                            .height(36.dp)
                            .background(FocusPalette.BorderStrong.copy(alpha = 0.65f))
                    )

                    Row(
                        modifier = Modifier
                            .weight(1f)
                            .padding(start = 14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(34.dp)
                                .clip(CircleShape)
                                .background(FocusPalette.PurpleGlow.copy(alpha = 0.14f)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.TrendingUp,
                                contentDescription = null,
                                tint = FocusPalette.Lavender,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                        Column {
                            Text(
                                text = DigitalWellbeingUsage.formatDurationShort(weekFocusSeconds * 1000L),
                                color = FocusPalette.TextPrimary,
                                fontSize = 20.sp,
                                fontWeight = FontWeight.ExtraBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                style = TextStyle(fontFeatureSettings = "tnum")
                            )
                            Text(
                                text = "Week",
                                color = FocusPalette.TextMuted,
                                fontSize = 11.sp
                            )
                        }
                    }
                }

                HorizontalDivider(color = FocusPalette.Border.copy(alpha = 0.65f))

                // Daily Goal Diagonal-Striped Gradient Progress Bar + Streak Pill
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = "Daily goal · ${snapshot.dailyGoalMinutes}m ($goalPercent%)",
                            color = FocusPalette.TextSecondary,
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                        Surface(
                            color = if (snapshot.currentStreakDays > 0) {
                                FocusPalette.Amber.copy(alpha = 0.16f)
                            } else {
                                FocusPalette.BgElevated
                            },
                            shape = RoundedCornerShape(99.dp),
                            border = BorderStroke(
                                1.dp,
                                if (snapshot.currentStreakDays > 0) FocusPalette.Amber.copy(alpha = 0.45f) else FocusPalette.Border
                            )
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 9.dp, vertical = 3.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    imageVector = Icons.Default.LocalFireDepartment,
                                    contentDescription = null,
                                    tint = if (snapshot.currentStreakDays > 0) FocusPalette.Amber else FocusPalette.TextMuted,
                                    modifier = Modifier.size(13.dp)
                                )
                                Spacer(Modifier.width(3.dp))
                                Text(
                                    text = "${snapshot.currentStreakDays}d streak",
                                    color = if (snapshot.currentStreakDays > 0) FocusPalette.Amber else FocusPalette.TextMuted,
                                    fontSize = 10.5.sp,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }
                    }

                    StripedGradientProgressBar(
                        progress = goalProgress,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(14.dp)
                    )
                }
            }
        }

        // 3 Compact Stats Pills
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            FocusStatMiniCard(
                title = "Completed",
                value = "${snapshot.todayCompletedSessions} / ${snapshot.totalCompletedSessions}",
                accent = FocusPalette.CyanGlow,
                modifier = Modifier.weight(1f)
            )
            FocusStatMiniCard(
                title = "Shielded",
                value = "${snapshot.todayBlockedAttempts}",
                accent = FocusPalette.Lavender,
                modifier = Modifier.weight(1f)
            )
            FocusStatMiniCard(
                title = "Best Streak",
                value = "${snapshot.bestStreakDays}d",
                accent = FocusPalette.Lime,
                modifier = Modifier.weight(1f)
            )
        }

        // When idle, show Essential Quick Apps + 6 Study Slots card below stats
        if (!isRunning && !isPaused) {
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
}

@Composable
private fun FocusQuickModeItem(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    subLabel: String,
    active: Boolean,
    tint: Color,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(12.dp))
            .background(if (active) tint.copy(alpha = 0.12f) else Color.Transparent)
            .clickable(onClick = onClick)
            .padding(vertical = 6.dp, horizontal = 2.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(3.dp)
    ) {
        Icon(
            imageVector = icon,
            contentDescription = label,
            tint = if (active) tint else FocusPalette.TextSecondary,
            modifier = Modifier.size(17.dp)
        )
        Text(
            text = label,
            color = if (active) FocusPalette.TextPrimary else FocusPalette.TextSecondary,
            fontSize = 10.sp,
            fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Text(
            text = subLabel,
            color = if (active) tint else FocusPalette.TextMuted,
            fontSize = 9.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1
        )
    }
}

@Composable
private fun StripedGradientProgressBar(
    progress: Float,
    modifier: Modifier = Modifier
) {
    val safeProgress = progress.coerceIn(0f, 1f)
    Canvas(
        modifier = modifier.clip(RoundedCornerShape(99.dp))
    ) {
        if (size.width <= 0f || size.height <= 0f) return@Canvas
        val corner = CornerRadius(size.height / 2f, size.height / 2f)

        // Base dark recessed track
        drawRoundRect(
            color = Color(0xFF0A1221),
            size = size,
            cornerRadius = corner
        )

        // Subtle diagonal emerald-cyan stripes across remaining track
        clipRect {
            val step = 11.dp.toPx()
            val strokeW = 4.dp.toPx()
            var x = -size.height
            while (x < size.width + size.height) {
                drawLine(
                    color = FocusPalette.Emerald.copy(alpha = 0.20f),
                    start = Offset(x, size.height),
                    end = Offset(x + size.height * 0.85f, 0f),
                    strokeWidth = strokeW
                )
                x += step
            }
        }

        // Luminous gradient filled progress capsule
        val fillW = (size.width * safeProgress).coerceAtLeast(if (safeProgress > 0f) size.height else 0f)
        if (fillW > 0f) {
            drawRoundRect(
                brush = Brush.horizontalGradient(
                    colors = if (safeProgress >= 1f) {
                        listOf(FocusPalette.Emerald, FocusPalette.Lime)
                    } else {
                        listOf(FocusPalette.CyanGlow, FocusPalette.Blue, FocusPalette.PurpleGlow)
                    }
                ),
                size = Size(fillW.coerceAtMost(size.width), size.height),
                cornerRadius = corner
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
    Surface(
        color = FocusPalette.Surface,
        shape = RoundedCornerShape(24.dp),
        border = BorderStroke(
            1.dp,
            if (isSessionActive) FocusPalette.CyanGlow.copy(alpha = 0.45f) else FocusPalette.Border
        ),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // Essential communication quick-access row (always unlocked even in Deep Lock)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Essentials · Always Accessible",
                    color = FocusPalette.Emerald,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 0.4.sp
                )
                if (isSessionActive) {
                    Text(
                        text = "Focus Lock Active",
                        color = FocusPalette.Cyan,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                essentialApps.forEach { app ->
                    val (fallbackIcon, tint) = when (app.id) {
                        "dialer" -> Icons.Default.Call to FocusPalette.Emerald
                        "sms" -> Icons.Default.Sms to FocusPalette.Cyan
                        else -> Icons.Default.Contacts to FocusPalette.Blue
                    }
                    Surface(
                        color = tint.copy(alpha = 0.11f),
                        shape = RoundedCornerShape(14.dp),
                        border = BorderStroke(1.dp, tint.copy(alpha = 0.45f)),
                        modifier = Modifier
                            .weight(1f)
                            .clickable { onOpenEssential(app) }
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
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
                                        .background(tint.copy(alpha = 0.22f), RoundedCornerShape(9.dp)),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        imageVector = fallbackIcon,
                                        contentDescription = app.label,
                                        tint = tint,
                                        modifier = Modifier.size(17.dp)
                                    )
                                }
                            }
                            Text(
                                text = app.label,
                                color = FocusPalette.TextPrimary,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }

            HorizontalDivider(color = FocusPalette.Border.copy(alpha = 0.7f))

            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = "Allowed Study Slots ($selectedSlotCount/6)",
                    color = FocusPalette.TextPrimary,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = if (isDeepLock) {
                        "Deep Lock active — only Phone, SMS, Contacts & AI Tutor stay open"
                    } else {
                        "Tap any slot app to open it during your Focus session"
                    },
                    color = if (isDeepLock) FocusPalette.Violet else FocusPalette.TextMuted,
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

                        Surface(
                            color = if (isDeepLock && pkg != null) FocusPalette.Card.copy(alpha = 0.45f) else FocusPalette.Card,
                            shape = RoundedCornerShape(14.dp),
                            border = BorderStroke(
                                1.dp,
                                when {
                                    pkg != null && !isDeepLock -> FocusPalette.Cyan.copy(alpha = 0.35f)
                                    else -> FocusPalette.Border
                                }
                            ),
                            modifier = Modifier
                                .weight(1f)
                                .clickable(enabled = (pkg != null && !isDeepLock) || canEdit) {
                                    if (pkg != null && !isDeepLock) {
                                        onOpenSlotApp(pkg)
                                    } else if (canEdit) {
                                        onRequestEditSlot(slotIdx)
                                    }
                                }
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 10.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                if (pkg != null) {
                                    AppIconBadge(
                                        packageName = pkg,
                                        appName = displayName,
                                        size = 32.dp,
                                        cornerRadius = 9.dp,
                                        iconAlpha = if (isDeepLock) 0.45f else 1f
                                    )
                                    Spacer(Modifier.width(8.dp))
                                    Text(
                                        text = displayName,
                                        color = if (isDeepLock) FocusPalette.TextMuted else FocusPalette.TextPrimary,
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f)
                                    )
                                    if (canEdit) {
                                        IconButton(
                                            onClick = { onRequestEditSlot(slotIdx) },
                                            modifier = Modifier.size(28.dp)
                                        ) {
                                            Icon(
                                                imageVector = Icons.Default.Edit,
                                                contentDescription = "Edit Slot ${slotIdx + 1}",
                                                tint = FocusPalette.TextMuted,
                                                modifier = Modifier.size(15.dp)
                                            )
                                        }
                                    }
                                } else {
                                    Box(
                                        modifier = Modifier
                                            .size(32.dp)
                                            .background(FocusPalette.Cyan.copy(alpha = 0.12f), RoundedCornerShape(9.dp)),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Icon(
                                            if (canEdit) Icons.Default.Add else Icons.Default.Lock,
                                            contentDescription = null,
                                            tint = if (canEdit) FocusPalette.Cyan else FocusPalette.TextMuted,
                                            modifier = Modifier.size(17.dp)
                                        )
                                    }
                                    Spacer(Modifier.width(8.dp))
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = "Slot ${slotIdx + 1}",
                                            color = FocusPalette.TextSecondary,
                                            fontSize = 12.sp,
                                            fontWeight = FontWeight.Medium
                                        )
                                        Text(
                                            text = if (canEdit) "Add app" else "Locked",
                                            color = if (canEdit) FocusPalette.Cyan else FocusPalette.TextMuted,
                                            fontSize = 10.sp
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
}

@Composable
private fun FocusStatMiniCard(
    title: String,
    value: String,
    accent: Color,
    modifier: Modifier = Modifier
) {
    Surface(
        color = FocusPalette.Surface,
        shape = RoundedCornerShape(18.dp),
        border = BorderStroke(1.dp, FocusPalette.Border),
        modifier = modifier
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 12.dp),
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
                    color = FocusPalette.TextMuted,
                    fontSize = 9.5.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 0.6.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Text(
                text = value,
                color = FocusPalette.TextPrimary,
                fontSize = 17.sp,
                fontWeight = FontWeight.ExtraBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                style = TextStyle(fontFeatureSettings = "tnum")
            )
        }
    }
}

@Composable
private fun CustomDurationDialog(
    initialMinutes: Int,
    onDismiss: () -> Unit,
    onConfirm: (Int) -> Unit
) {
    var sliderVal by remember { mutableFloatStateOf(initialMinutes.coerceIn(1, 180).toFloat()) }
    val mins = sliderVal.roundToInt().coerceIn(1, 180)

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = FocusPalette.Surface,
        title = {
            Text("Custom Duration", color = FocusPalette.TextPrimary, fontWeight = FontWeight.Bold)
        },
        text = {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text(
                    text = if (mins >= 60) "${mins / 60}h ${mins % 60}m" else "$mins min",
                    color = FocusPalette.Cyan,
                    fontSize = 30.sp,
                    fontWeight = FontWeight.ExtraBold
                )
                Slider(
                    value = sliderVal,
                    onValueChange = { sliderVal = it },
                    valueRange = 1f..180f,
                    colors = SliderDefaults.colors(
                        thumbColor = FocusPalette.Cyan,
                        activeTrackColor = FocusPalette.Cyan
                    )
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    listOf(1, 10, 20, 50, 75).forEach { quick ->
                        TextButton(
                            onClick = { sliderVal = quick.toFloat() },
                            contentPadding = PaddingValues(horizontal = 6.dp)
                        ) {
                            Text("${quick}m", color = FocusPalette.TextSecondary, fontSize = 12.sp)
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { onConfirm(mins) },
                colors = ButtonDefaults.buttonColors(
                    containerColor = FocusPalette.Cyan,
                    contentColor = FocusPalette.OnAccent
                )
            ) {
                Text("Set ${mins}m", fontWeight = FontWeight.Bold)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel", color = FocusPalette.TextMuted)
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
        containerColor = FocusPalette.Surface,
        title = {
            Text("Daily Focus Goal", color = FocusPalette.TextPrimary, fontWeight = FontWeight.Bold)
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = "Pick a realistic daily focus target to build consistency.",
                    color = FocusPalette.TextMuted,
                    fontSize = 12.sp
                )
                FocusSessionStore.dailyGoalOptions.forEach { goal ->
                    val selected = goal == currentGoalMin
                    Surface(
                        color = if (selected) FocusPalette.Cyan.copy(alpha = 0.18f) else FocusPalette.Card,
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(
                            1.dp,
                            if (selected) FocusPalette.Cyan else FocusPalette.Border
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onSelect(goal) }
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 11.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = if (goal >= 60) "${goal / 60}h ${if (goal % 60 > 0) "${goal % 60}m" else ""}".trim() else "$goal min",
                                color = if (selected) FocusPalette.Cyan else FocusPalette.TextPrimary,
                                fontWeight = FontWeight.Bold,
                                fontSize = 14.sp
                            )
                            Text(
                                text = "$goal min / day",
                                color = FocusPalette.TextMuted,
                                fontSize = 12.sp
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text("Close", color = FocusPalette.Cyan)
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
        containerColor = FocusPalette.Surface,
        title = { Text("Session Label", color = FocusPalette.TextPrimary, fontWeight = FontWeight.Bold) },
        text = {
            OutlinedTextField(
                value = text,
                onValueChange = { text = it.take(32) },
                singleLine = true,
                label = { Text("e.g. Physics Ch. 4") },
                modifier = Modifier.fillMaxWidth()
            )
        },
        confirmButton = {
            TextButton(
                onClick = {
                    val cleaned = text.trim()
                    if (cleaned.isNotEmpty()) onConfirm(cleaned) else onDismiss()
                }
            ) {
                Text("Save", color = FocusPalette.Cyan, fontWeight = FontWeight.Bold)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel", color = FocusPalette.TextMuted)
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
        containerColor = FocusPalette.Surface,
        title = {
            Text(
                text = "Allowed App · Slot ${slotIndex + 1}",
                color = FocusPalette.TextPrimary,
                fontWeight = FontWeight.Bold
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                if (currentPkg != null) {
                    val curLabel = installedApps.firstOrNull { it.packageName == currentPkg }?.name ?: currentPkg
                    Surface(
                        color = FocusPalette.Card,
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(1.dp, FocusPalette.Border),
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
                                color = FocusPalette.TextPrimary,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.SemiBold,
                                modifier = Modifier.weight(1f),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            TextButton(onClick = onRemoveCurrent) {
                                Text("Remove", color = FocusPalette.Rose, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }

                OutlinedTextField(
                    value = searchQuery,
                    onValueChange = { searchQuery = it },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                    placeholder = { Text("Search installed apps...") },
                    leadingIcon = { Icon(Icons.Default.Search, contentDescription = null, tint = FocusPalette.TextMuted, modifier = Modifier.size(18.dp)) },
                    trailingIcon = {
                        if (searchQuery.isNotEmpty()) {
                            IconButton(onClick = { searchQuery = "" }) {
                                Icon(Icons.Default.Close, contentDescription = "Clear", tint = FocusPalette.TextMuted, modifier = Modifier.size(16.dp))
                            }
                        }
                    },
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedTextColor = FocusPalette.TextPrimary,
                        unfocusedTextColor = FocusPalette.TextPrimary,
                        focusedBorderColor = FocusPalette.Cyan,
                        unfocusedBorderColor = FocusPalette.Border
                    )
                )

                if (restrictedInstalledCount > 0) {
                    Text(
                        text = "$restrictedInstalledCount social/video app${if (restrictedInstalledCount == 1) "" else "s"} (e.g. YouTube, Instagram, Facebook, TikTok, Snapchat, X) stay shielded during focus and are omitted here.",
                        color = FocusPalette.TextMuted,
                        fontSize = 10.sp,
                        lineHeight = 14.sp
                    )
                }

                if (installedApps.isEmpty()) {
                    Text("Loading installed apps...", color = FocusPalette.TextSecondary, fontSize = 13.sp)
                } else if (filteredApps.isEmpty()) {
                    Text("No apps match “$searchQuery”.", color = FocusPalette.TextMuted, fontSize = 13.sp)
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
                                    iconAlpha = if (selectable) 1f else 0.45f
                                )
                                Spacer(Modifier.width(10.dp))
                                Text(
                                    text = app.name,
                                    color = if (selectable) FocusPalette.TextPrimary else FocusPalette.TextMuted,
                                    fontSize = 13.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f)
                                )
                                if (isCurrent) {
                                    Text("Current", color = FocusPalette.Cyan, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                                } else if (otherSlot != null) {
                                    Text("Slot $otherSlot", color = FocusPalette.TextMuted, fontSize = 10.sp)
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text("Close", color = FocusPalette.Cyan)
            }
        }
    )
}

@Composable
private fun FocusCompletionView(
    summary: FocusCompletionSummary,
    dailyGoalMinutes: Int,
    onDone: () -> Unit,
    onStartAnother: () -> Unit
) {
    val goalPct = ((summary.todayFocusSeconds.toFloat() / (dailyGoalMinutes * 60f).coerceAtLeast(60f)) * 100f)
        .roundToInt()
        .coerceIn(0, 999)

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(vertical = 12.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Surface(
            color = FocusPalette.Surface,
            shape = RoundedCornerShape(26.dp),
            border = BorderStroke(1.2.dp, FocusPalette.Emerald.copy(alpha = 0.55f)),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(22.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(72.dp)
                        .background(FocusPalette.Emerald.copy(alpha = 0.16f), CircleShape)
                        .border(1.5.dp, FocusPalette.Emerald.copy(alpha = 0.55f), CircleShape),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        Icons.Default.CheckCircle,
                        contentDescription = null,
                        tint = FocusPalette.Emerald,
                        modifier = Modifier.size(40.dp)
                    )
                }

                Text(
                    text = "Session Complete!",
                    color = FocusPalette.TextPrimary,
                    fontSize = 25.sp,
                    fontWeight = FontWeight.ExtraBold
                )

                Text(
                    text = "You stayed locked in on ${summary.label} for ${summary.minutes} min.",
                    color = FocusPalette.TextSecondary,
                    fontSize = 13.sp,
                    textAlign = TextAlign.Center
                )

                Surface(
                    color = FocusPalette.Card,
                    shape = RoundedCornerShape(18.dp),
                    border = BorderStroke(1.dp, FocusPalette.Border),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(9.dp)
                    ) {
                        CompletionStatRow("Completed Duration", "${summary.minutes} min", FocusPalette.Cyan)
                        CompletionStatRow("Session Label", summary.label, FocusPalette.TextPrimary)
                        CompletionStatRow(
                            "Distractions Shielded",
                            "${summary.blockedAttempts} attempt${if (summary.blockedAttempts == 1) "" else "s"}",
                            FocusPalette.Emerald
                        )
                        CompletionStatRow("Apps Kept Blocked", "${summary.blockedAppsCount} apps", FocusPalette.TextSecondary)
                        HorizontalDivider(color = FocusPalette.Border)
                        CompletionStatRow(
                            "Today's Total Focus",
                            "${DigitalWellbeingUsage.formatDurationShort(summary.todayFocusSeconds * 1000L)} ($goalPct% of goal)",
                            FocusPalette.Cyan
                        )
                        CompletionStatRow(
                            "Current Streak",
                            "${summary.currentStreakDays} day${if (summary.currentStreakDays == 1) "" else "s"}",
                            FocusPalette.Amber
                        )
                    }
                }

                Text(
                    text = "Tip: Take a 5-minute walk, stretch, or hydrate before your next block.",
                    color = FocusPalette.TextMuted,
                    fontSize = 11.sp,
                    textAlign = TextAlign.Center
                )

                Button(
                    onClick = onStartAnother,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(50.dp),
                    shape = RoundedCornerShape(14.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = FocusPalette.Cyan,
                        contentColor = FocusPalette.OnAccent
                    )
                ) {
                    Text("Start Another Session", fontWeight = FontWeight.Bold, fontSize = 14.sp)
                }

                OutlinedButton(
                    onClick = onDone,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(46.dp),
                    shape = RoundedCornerShape(14.dp),
                    border = BorderStroke(1.dp, FocusPalette.BorderStrong)
                ) {
                    Text("Done", color = FocusPalette.TextPrimary, fontWeight = FontWeight.SemiBold)
                }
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
        Text(text = label, color = FocusPalette.TextMuted, fontSize = 12.sp)
        Text(text = value, color = valueColor, fontSize = 12.sp, fontWeight = FontWeight.Bold)
    }
}

@Composable
private fun FocusHistoryView(
    snapshot: FocusSessionSnapshot,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    var logs by remember { mutableStateOf(FocusSessionStore.getSessionLogs(context)) }
    var showClearDialog by remember { mutableStateOf(false) }

    if (showClearDialog) {
        AlertDialog(
            onDismissRequest = { showClearDialog = false },
            containerColor = FocusPalette.Surface,
            title = { Text("Clear Session Logs?", color = FocusPalette.TextPrimary, fontWeight = FontWeight.Bold) },
            text = {
                Text(
                    text = "This clears the saved session log list on this device. Your streak and all-time totals stay intact.",
                    color = FocusPalette.TextMuted,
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
                    Text("Clear", color = FocusPalette.Rose, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { showClearDialog = false }) {
                    Text("Cancel", color = FocusPalette.TextMuted)
                }
            }
        )
    }

    Column(modifier = Modifier.fillMaxSize()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onBack) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back", tint = FocusPalette.TextPrimary)
            }
            Text(
                text = "Focus History",
                color = FocusPalette.TextPrimary,
                fontSize = 18.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.weight(1f)
            )
            if (logs.isNotEmpty()) {
                IconButton(
                    onClick = {
                        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                        clipboard.setPrimaryClip(
                            ClipData.newPlainText("Focus Logs", FocusSessionStore.formatSessionLogsForCopy(context))
                        )
                        Toast.makeText(context, "Session logs copied", Toast.LENGTH_SHORT).show()
                    }
                ) {
                    Icon(Icons.Default.ContentCopy, contentDescription = "Copy Logs", tint = FocusPalette.Cyan, modifier = Modifier.size(19.dp))
                }
                IconButton(onClick = { showClearDialog = true }) {
                    Icon(Icons.Default.Delete, contentDescription = "Clear Logs", tint = FocusPalette.Rose, modifier = Modifier.size(19.dp))
                }
            }
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            FocusStatMiniCard("Best Streak", "${snapshot.bestStreakDays}d", FocusPalette.Amber, Modifier.weight(1f))
            FocusStatMiniCard("Completed", "${snapshot.totalCompletedSessions}", FocusPalette.Emerald, Modifier.weight(1f))
            FocusStatMiniCard("Total Shielded", "${snapshot.totalBlockedAttempts}", FocusPalette.Violet, Modifier.weight(1f))
        }

        if (logs.isEmpty()) {
            Surface(
                color = FocusPalette.Surface,
                shape = RoundedCornerShape(18.dp),
                border = BorderStroke(1.dp, FocusPalette.Border),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(Icons.Default.Shield, contentDescription = null, tint = FocusPalette.TextMuted, modifier = Modifier.size(28.dp))
                    Text("No sessions logged yet", color = FocusPalette.TextPrimary, fontWeight = FontWeight.SemiBold)
                    Text("Finish a focus block to track your streak and distractions shielded.", color = FocusPalette.TextMuted, fontSize = 12.sp, textAlign = TextAlign.Center)
                }
            }
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                contentPadding = PaddingValues(bottom = 16.dp)
            ) {
                items(logs, key = { "${it.timestamp}_${it.minutes}_${it.status}" }) { rec ->
                    val completed = rec.status.equals("Completed", ignoreCase = true)
                    Surface(
                        color = FocusPalette.Card,
                        shape = RoundedCornerShape(14.dp),
                        border = BorderStroke(1.dp, FocusPalette.Border),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(10.dp)
                                    .background(
                                        if (completed) FocusPalette.Emerald else FocusPalette.Amber,
                                        CircleShape
                                    )
                            )
                            Spacer(Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = rec.label + if (rec.strictMode) " · Strict" else "",
                                    color = FocusPalette.TextPrimary,
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = buildString {
                                        append(rec.status)
                                        if (rec.blockedAttempts > 0) append(" · ${rec.blockedAttempts} shielded")
                                        append(" · ${formatRelativeTimestamp(rec.timestamp)}")
                                    },
                                    color = FocusPalette.TextMuted,
                                    fontSize = 11.sp
                                )
                            }
                            Text(
                                text = "${rec.minutes}m",
                                color = if (completed) FocusPalette.Emerald else FocusPalette.Amber,
                                fontSize = 15.sp,
                                fontWeight = FontWeight.ExtraBold
                            )
                        }
                    }
                }
            }
        }
    }
}
