package com.smartfocusai.app

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.Contacts
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.Sms
import androidx.compose.material.icons.filled.Timer
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay

class FocusBlockActivity : ComponentActivity() {

    companion object {
        const val EXTRA_BLOCKED_PACKAGE = "extra_blocked_package"
        const val EXTRA_ATTEMPT_COUNT = "extra_attempt_count"
        const val EXTRA_PREVIEW_MODE = "extra_preview_mode"

        @Volatile
        var isForeground: Boolean = false
            private set
    }

    override fun onResume() {
        super.onResume()
        isForeground = true
        FocusOverlayLockManager.hideAll(applicationContext)
    }

    override fun onPause() {
        isForeground = false
        super.onPause()
    }

    override fun onUserLeaveHint() {
        super.onUserLeaveHint()
        if (!previewModeState &&
            FocusSessionStore.isFocusScreenLocked(applicationContext) &&
            !FocusSessionStore.hasActiveAllowedExternalSession() &&
            !FocusSessionStore.isPermissionSetupInProgress()
        ) {
            val snap = FocusSessionStore.getSnapshot(applicationContext)
            if (AccessibilityHelper.hasOverlayPermission(applicationContext)) {
                FocusOverlayLockManager.showFullScreenLock(applicationContext, snap, blockedPackageState)
            } else {
                FocusTimerService.bringFocusTimerToFront(applicationContext, "Focus")
            }
        }
    }

    private fun applySystemBarsForTheme(isDark: Boolean) {
        val style = if (isDark) {
            SystemBarStyle.dark(android.graphics.Color.TRANSPARENT)
        } else {
            SystemBarStyle.light(
                android.graphics.Color.TRANSPARENT,
                android.graphics.Color.TRANSPARENT
            )
        }
        enableEdgeToEdge(statusBarStyle = style, navigationBarStyle = style)
    }

    private var blockedPackageState by mutableStateOf("")
    private var attemptCountState by mutableIntStateOf(1)
    private var previewModeState by mutableStateOf(false)

    override fun onCreate(savedInstanceState: Bundle?) {
        val savedMode = AppThemeMode.load(this)
        FocusPalette.themeMode = savedMode
        val sysNight = (resources.configuration.uiMode and android.content.res.Configuration.UI_MODE_NIGHT_MASK) ==
            android.content.res.Configuration.UI_MODE_NIGHT_YES
        val initialDark = when (savedMode) {
            AppThemeMode.DARK -> true
            AppThemeMode.LIGHT -> false
            AppThemeMode.SYSTEM -> sysNight
        }
        FocusPalette.isDarkMode = initialDark
        applySystemBarsForTheme(initialDark)
        super.onCreate(savedInstanceState)
        readIntentExtras(intent)

        setContent {
            val sysDarkNow = androidx.compose.foundation.isSystemInDarkTheme()
            val resolvedDark = when (FocusPalette.themeMode) {
                AppThemeMode.DARK -> true
                AppThemeMode.LIGHT -> false
                AppThemeMode.SYSTEM -> sysDarkNow
            }
            androidx.compose.runtime.SideEffect {
                if (FocusPalette.isDarkMode != resolvedDark) {
                    FocusPalette.isDarkMode = resolvedDark
                }
            }
            LaunchedEffect(resolvedDark) {
                applySystemBarsForTheme(resolvedDark)
            }
            MaterialTheme(colorScheme = FocusPalette.ColorScheme) {
                // The block screen must die with the session: nothing else finishes this
                // activity when the timer completes, which used to leave a frozen lock screen
                // (and a hard block on every other app) after the countdown reached 00:00.
                LaunchedEffect(Unit) {
                    while (true) {
                        val snap = FocusSessionStore.getSnapshot(this@FocusBlockActivity)
                        if (!snap.isActive || snap.remainingMs <= 0L) {
                            finish()
                            return@LaunchedEffect
                        }
                        kotlinx.coroutines.delay(400L)
                    }
                }
                FocusBlockScreen(
                    blockedPackage = blockedPackageState,
                    attemptHint = attemptCountState,
                    isPreview = previewModeState,
                    onOpenAppTab = { tab ->
                        if (previewModeState) {
                            finish()
                        } else {
                            val returnIntent = Intent(this, MainActivity::class.java).apply {
                                addFlags(
                                    Intent.FLAG_ACTIVITY_NEW_TASK or
                                        Intent.FLAG_ACTIVITY_CLEAR_TOP or
                                        Intent.FLAG_ACTIVITY_SINGLE_TOP
                                )
                                putExtra("open_tab", tab)
                            }
                            startActivity(returnIntent)
                            finish()
                        }
                    },
                    onOpenAllowedApp = { pkg ->
                        if (AccessibilityHelper.launchAllowedPackage(this, pkg)) {
                            finish()
                        }
                    },
                    onOpenEssentialApp = { essential ->
                        if (AccessibilityHelper.launchEssentialApp(this, essential.id, essential.packageName)) {
                            finish()
                        }
                    },
                    onDismissPreview = { finish() }
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        readIntentExtras(intent)
    }

    private fun readIntentExtras(intent: Intent?) {
        // S14 (defence-in-depth; this Activity is exported=false so only our own process can
        // start it, but validate anyway): only accept a syntactically valid Android package name,
        // and only keep it if that package is actually installed, before it is ever used with
        // PackageManager lookups. Anything else silently falls back to a generic label.
        val rawPkg = intent?.getStringExtra(EXTRA_BLOCKED_PACKAGE).orEmpty()
        blockedPackageState = sanitizeBlockedPackageExtra(applicationContext, rawPkg)
        attemptCountState = intent?.getIntExtra(EXTRA_ATTEMPT_COUNT, 1)?.coerceAtLeast(1) ?: 1
        previewModeState = intent?.getBooleanExtra(EXTRA_PREVIEW_MODE, false) == true
    }
}

/**
 * Validates an untrusted `EXTRA_BLOCKED_PACKAGE` string before it is ever passed to
 * [android.content.pm.PackageManager.getApplicationInfo]: must look like a real Android package
 * name, and must actually be installed, otherwise return "" so callers fall back to a generic
 * "Focus session" label instead of surfacing/using an attacker-controlled string.
 */
private val PACKAGE_NAME_PATTERN = Regex("^[a-zA-Z][a-zA-Z0-9_]*(\\.[a-zA-Z][a-zA-Z0-9_]*)+$")

/** Shape-only check: does [candidate] look like a real Android package name? */
private fun isValidPackageName(candidate: String): Boolean =
    candidate.isNotEmpty() && candidate.length <= 255 && PACKAGE_NAME_PATTERN.matches(candidate)

internal fun sanitizeBlockedPackageExtra(context: Context, rawPackage: String): String {
    val candidate = rawPackage.trim()
    if (!isValidPackageName(candidate)) {
        return ""
    }
    return try {
        context.packageManager.getApplicationInfo(candidate, 0)
        candidate
    } catch (_: PackageManager.NameNotFoundException) {
        ""
    } catch (_: Exception) {
        ""
    }
}

private val mindfulQuotes = listOf(
    "Future you will thank you for protecting this minute.",
    "One uninterrupted block beats three distracted hours.",
    "Urges fade in seconds—stay with what matters right now.",
    "Discipline is choosing what you want most over what you want now.",
    "Every distraction you resist builds momentum."
)

@Composable
private fun FocusBlockScreen(
    blockedPackage: String,
    attemptHint: Int,
    isPreview: Boolean,
    onOpenAppTab: (String) -> Unit,
    onOpenAllowedApp: (String) -> Unit,
    onOpenEssentialApp: (EssentialQuickApp) -> Unit,
    onDismissPreview: () -> Unit
) {
    val context = LocalContext.current
    var snapshot by remember { mutableStateOf(FocusSessionStore.getSnapshot(context)) }
    val essentialApps = remember { AccessibilityHelper.resolveEssentialQuickApps(context) }
    val allowedSlots = remember(blockedPackage) {
        AccessibilityHelper.getSlotPackages(context).map { pkg ->
            val label = try {
                val info = context.packageManager.getApplicationInfo(pkg, 0)
                context.packageManager.getApplicationLabel(info).toString()
            } catch (_: Exception) {
                pkg
            }
            pkg to label
        }
    }

    val appLabel = remember(blockedPackage, isPreview) {
        when {
            isPreview -> "Focus session"
            blockedPackage.isBlank() -> "Focus session"
            else -> try {
                val info = context.packageManager.getApplicationInfo(blockedPackage, 0)
                context.packageManager.getApplicationLabel(info).toString()
            } catch (_: PackageManager.NameNotFoundException) {
                blockedPackage
            }
        }
    }

    val quote = remember(blockedPackage, attemptHint) {
        mindfulQuotes[(attemptHint - 1).coerceAtLeast(0) % mindfulQuotes.size]
    }

    LaunchedEffect(isPreview) {
        if (isPreview) return@LaunchedEffect
        while (true) {
            val expired = FocusSessionStore.reconcileIfExpired(context)
            if (expired != null) {
                FocusTimerService.showCompletionNotification(context, expired)
                onOpenAppTab("Focus")
                break
            }
            val current = FocusSessionStore.getSnapshot(context)
            snapshot = current
            if (!current.isActive || current.isPaused || current.remainingMs <= 0L) {
                onOpenAppTab("Focus")
                break
            }
            delay(500L)
        }
    }

    BackHandler(enabled = true) {
        if (isPreview) onDismissPreview() else onOpenAppTab("Focus")
    }

    val displayedRemainingSec = if (isPreview) 18 * 60 + 42 else snapshot.remainingSeconds
    val displayedPlannedSec = if (isPreview) 25 * 60 else snapshot.plannedSeconds.coerceAtLeast(1)
    val displayedLabel = if (isPreview) "Deep Study" else snapshot.label
    val displayedMode = FocusBlockMode.ALLOWLIST_SLOTS
    val displayedStrict = !isPreview && snapshot.strictMode

    val rawProgress = (displayedRemainingSec.toFloat() / displayedPlannedSec.toFloat()).coerceIn(0f, 1f)
    val progress by animateFloatAsState(
        targetValue = rawProgress,
        animationSpec = tween(420, easing = FastOutSlowInEasing),
        label = "block_shield_progress"
    )

    val ringColors = if (displayedStrict || displayedMode == FocusBlockMode.DEEP_LOCK) {
        listOf(FocusPalette.PurpleGlow, FocusPalette.Violet, FocusPalette.CyanGlow, FocusPalette.PurpleGlow)
    } else {
        listOf(FocusPalette.CyanGlow, FocusPalette.Cyan, FocusPalette.Blue, FocusPalette.CyanGlow)
    }
    val glowTint = if (displayedStrict || displayedMode == FocusBlockMode.DEEP_LOCK) {
        FocusPalette.PurpleGlow
    } else {
        FocusPalette.CyanGlow
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(FocusPalette.Bg)
            .safeDrawingPadding()
            .padding(horizontal = 20.dp, vertical = 16.dp),
        contentAlignment = Alignment.Center
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState()),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            StatusBadgePill(
                label = if (isPreview) "FOCUS LOCK PREVIEW" else "FOCUS LOCK ACTIVE",
                dotColor = if (displayedMode == FocusBlockMode.DEEP_LOCK) FocusPalette.Violet else FocusPalette.Emerald
            )

            // Dimmed blocked app icon with glowing shield lock badge
            Box(
                modifier = Modifier.size(88.dp),
                contentAlignment = Alignment.Center
            ) {
                Box(
                    modifier = Modifier
                        .size(76.dp)
                        .clip(RoundedCornerShape(22.dp))
                        .background(FocusPalette.Card)
                        .border(1.5.dp, FocusPalette.BorderStrong, RoundedCornerShape(22.dp)),
                    contentAlignment = Alignment.Center
                ) {
                    if (!isPreview && blockedPackage.isNotBlank()) {
                        AppIconBadge(
                            packageName = blockedPackage,
                            appName = appLabel,
                            size = 52.dp,
                            cornerRadius = 14.dp,
                            iconAlpha = 0.4f
                        )
                    } else {
                        Icon(
                            imageVector = Icons.Default.Shield,
                            contentDescription = null,
                            tint = FocusPalette.Cyan,
                            modifier = Modifier.size(36.dp)
                        )
                    }
                }

                Box(
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .size(30.dp)
                        .background(FocusPalette.Coral, CircleShape)
                        .border(2.dp, FocusPalette.Bg, CircleShape),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Default.Lock,
                        contentDescription = "Focus lock",
                        tint = FocusPalette.Ink,
                        modifier = Modifier.size(16.dp)
                    )
                }
            }

            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text(
                    text = "Focus session active",
                    color = FocusPalette.TextPrimary,
                    fontSize = 24.sp,
                    fontWeight = FontWeight.ExtraBold,
                    letterSpacing = (-0.4).sp,
                    textAlign = TextAlign.Center
                )
                Text(
                    text = "Stay focused on $displayedLabel",
                    color = FocusPalette.Coral,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold,
                    textAlign = TextAlign.Center
                )
                Text(
                    text = "Focus timer is on — you cannot use this app until it reaches 00:00.",
                    color = FocusPalette.TextMuted,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Medium,
                    textAlign = TextAlign.Center
                )
            }

            Surface(
                color = FocusPalette.CardSoft,
                shape = RoundedCornerShape(28.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(20.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    Box(
                        modifier = Modifier.size(196.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Canvas(modifier = Modifier.fillMaxSize()) {
                            val outerStroke = 11.dp.toPx()
                            val innerStroke = 9.dp.toPx()
                            val gap = 4.dp.toPx()
                            val outerInset = outerStroke / 2f + 2.dp.toPx()
                            val outerSize = Size(size.width - outerInset * 2f, size.height - outerInset * 2f)
                            val innerInset = outerInset + outerStroke / 2f + gap + innerStroke / 2f
                            val innerSize = Size(size.width - innerInset * 2f, size.height - innerInset * 2f)

                            val sweepBrush = Brush.sweepGradient(
                                0.00f to FocusPalette.CoralSoft.copy(alpha = 0.65f),
                                0.25f to FocusPalette.CoralSoft,
                                0.50f to FocusPalette.CoralMid,
                                0.75f to if (glowTint == FocusPalette.PurpleGlow) FocusPalette.Violet else FocusPalette.Coral,
                                1.00f to FocusPalette.CoralSoft.copy(alpha = 0.65f)
                            )

                            drawArc(
                                color = FocusPalette.CoralWash,
                                startAngle = 0f,
                                sweepAngle = 360f,
                                useCenter = false,
                                topLeft = Offset(outerInset, outerInset),
                                size = outerSize,
                                style = Stroke(width = outerStroke, cap = StrokeCap.Round)
                            )
                            drawArc(
                                color = FocusPalette.CoralWash.copy(alpha = 0.85f),
                                startAngle = 0f,
                                sweepAngle = 360f,
                                useCenter = false,
                                topLeft = Offset(innerInset, innerInset),
                                size = innerSize,
                                style = Stroke(width = innerStroke, cap = StrokeCap.Round)
                            )

                            val sweepDeg = (360f * progress).coerceIn(14f, 360f)
                            drawArc(
                                brush = sweepBrush,
                                startAngle = -90f,
                                sweepAngle = -sweepDeg,
                                useCenter = false,
                                topLeft = Offset(outerInset, outerInset),
                                size = outerSize,
                                style = Stroke(width = outerStroke, cap = StrokeCap.Round)
                            )
                            drawArc(
                                brush = Brush.sweepGradient(ringColors),
                                startAngle = -90f,
                                sweepAngle = -(sweepDeg * 0.96f),
                                useCenter = false,
                                topLeft = Offset(innerInset, innerInset),
                                size = innerSize,
                                style = Stroke(width = innerStroke, cap = StrokeCap.Round)
                            )
                        }

                        // Solid matte jet-black countdown core matching Focus Timer
                        Box(
                            modifier = Modifier
                                .size(126.dp)
                                .clip(CircleShape)
                                .background(FocusPalette.Ink),
                            contentAlignment = Alignment.Center
                        ) {
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(2.dp)
                            ) {
                                Text(
                                    text = "Focus Time",
                                    color = Color(0xFFD6CEC6),
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.Medium
                                )
                                Text(
                                    text = formatCountdownClock(displayedRemainingSec),
                                    color = Color.White,
                                    fontSize = if (displayedRemainingSec >= 3600) 22.sp else 28.sp,
                                    fontWeight = FontWeight.ExtraBold,
                                    style = TextStyle(fontFeatureSettings = "tnum")
                                )
                                Text(
                                    text = "Ends ${formatEndClockTime(displayedRemainingSec)}",
                                    color = FocusPalette.CoralMid,
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.SemiBold
                                )
                            }
                        }
                    }

                    HorizontalDivider(color = FocusPalette.Border)

                    Text(
                        text = if (displayedStrict) "Strict mode: pause is unavailable" else "Optional focus overlay",
                        color = FocusPalette.TextSecondary,
                        fontSize = 12.sp,
                        textAlign = TextAlign.Center
                    )

                    Text(
                        text = "“$quote”",
                        color = FocusPalette.TextSecondary,
                        fontSize = 12.sp,
                        textAlign = TextAlign.Center,
                        lineHeight = 18.sp
                    )
                }
            }

            if (!isPreview) {
                // Essential communication apps (always allowed: Phone, SMS, Contacts)
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = "ESSENTIAL SHORTCUTS",
                        color = FocusPalette.TextMuted,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 0.8.sp,
                        modifier = Modifier.padding(horizontal = 4.dp)
                    )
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
                                color = FocusPalette.Card,
                                shape = RoundedCornerShape(14.dp),
                                border = BorderStroke(1.dp, tint.copy(alpha = 0.45f)),
                                modifier = Modifier
                                    .weight(1f)
                                    .clickable { onOpenEssentialApp(app) }
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 9.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.Center
                                ) {
                                    if (!app.packageName.isNullOrBlank()) {
                                        AppIconBadge(app.packageName, app.label, size = 20.dp, cornerRadius = 6.dp)
                                    } else {
                                        Icon(fallbackIcon, contentDescription = app.label, tint = tint, modifier = Modifier.size(18.dp))
                                    }
                                    Spacer(Modifier.width(6.dp))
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
                }
            }

            if (displayedMode == FocusBlockMode.ALLOWLIST_SLOTS && allowedSlots.isNotEmpty() && !isPreview) {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = "STUDY SHORTCUTS",
                        color = FocusPalette.TextMuted,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 0.8.sp,
                        modifier = Modifier.padding(horizontal = 4.dp)
                    )
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        allowedSlots.forEach { (pkg, label) ->
                            Surface(
                                color = FocusPalette.Card,
                                shape = RoundedCornerShape(14.dp),
                                border = BorderStroke(1.dp, FocusPalette.Border),
                                modifier = Modifier.clickable { onOpenAllowedApp(pkg) }
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    AppIconBadge(pkg, label, size = 22.dp, cornerRadius = 6.dp)
                                    Spacer(Modifier.width(7.dp))
                                    Text(
                                        text = label,
                                        color = FocusPalette.TextPrimary,
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.Medium,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }
                    }
                }
            }

            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Button(
                    onClick = { if (isPreview) onDismissPreview() else onOpenAppTab("Focus") },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(52.dp),
                    shape = RoundedCornerShape(16.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = FocusPalette.Coral,
                        contentColor = Color.White
                    )
                ) {
                    Icon(Icons.Default.Timer, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = if (isPreview) "Close Shield Preview" else "Return to Focus Timer",
                        fontWeight = FontWeight.Bold,
                        fontSize = 14.sp
                    )
                }

                if (!isPreview) {
                    OutlinedButton(
                        onClick = { onOpenAppTab("AI Tutor") },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp),
                        shape = RoundedCornerShape(16.dp),
                        border = BorderStroke(1.dp, FocusPalette.Violet.copy(alpha = 0.6f))
                    ) {
                        Icon(
                            Icons.Default.AutoAwesome,
                            contentDescription = null,
                            tint = FocusPalette.Violet,
                            modifier = Modifier.size(17.dp)
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = "Open AI Study Tutor",
                            color = FocusPalette.TextPrimary,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 13.sp
                        )
                    }
                }
            }
        }
    }
}
