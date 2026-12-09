package com.smartfocusai.app

import android.os.Build
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.OpenInNew
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.VerifiedUser
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

@Composable
private fun SubScreenTopBar(
    title: String,
    onBack: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        IconButton(onClick = onBack) {
            Icon(
                imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                contentDescription = "Back",
                tint = FocusPalette.TextPrimary
            )
        }
        Spacer(Modifier.width(4.dp))
        Text(
            text = title,
            color = FocusPalette.TextPrimary,
            fontSize = 18.sp,
            fontWeight = FontWeight.Bold
        )
    }
}

@Composable
internal fun AccessibilityIntroView(
    isAlreadyEnabled: Boolean,
    warningText: String,
    startedFromStartButton: Boolean,
    onBack: () -> Unit,
    onOpenPrivacy: () -> Unit,
    onOpenDisableGuide: () -> Unit,
    onContinueToSettings: () -> Unit,
    onOpenAppInfo: () -> Unit,
    onVerifyNow: () -> Unit,
    onStartTimerOnly: () -> Unit
) {
    var showRestrictedHelp by remember {
        mutableStateOf(Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU)
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(bottom = 16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        SubScreenTopBar(title = "Focus Screen Lock Setup", onBack = onBack)

        val setupCtx = androidx.compose.ui.platform.LocalContext.current
        val hasOverlayNow = AccessibilityHelper.hasOverlayPermission(setupCtx)
        val hasUsageNow = DigitalWellbeingUsage.hasUsageAccess(setupCtx)
        val canFinishSetup = if (startedFromStartButton) isAlreadyEnabled else (hasOverlayNow || isAlreadyEnabled)

        // When launched directly from the Focus Timer Start button, show a clear top prompt for
        // Accessibility permission right away (auto-disables when app is cleared from Recents).
        if (startedFromStartButton && !isAlreadyEnabled) {
            Surface(
                color = FocusPalette.Coral.copy(alpha = 0.12f),
                shape = RoundedCornerShape(18.dp),
                border = BorderStroke(1.5.dp, FocusPalette.Coral.copy(alpha = 0.55f)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(15.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Shield,
                            contentDescription = null,
                            tint = FocusPalette.Coral,
                            modifier = Modifier.size(22.dp)
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Enable Accessibility to Start Timer",
                                color = FocusPalette.TextPrimary,
                                fontSize = 14.sp,
                                fontWeight = FontWeight.ExtraBold
                            )
                            Text(
                                text = "Timer shuru karne ke liye Accessibility Shield ON karein. App ko Recents se hatane par ye permission apne-aap OFF ho jaati hai.",
                                color = FocusPalette.TextSecondary,
                                fontSize = 11.5.sp,
                                lineHeight = 16.sp
                            )
                        }
                    }
                    Button(
                        onClick = onContinueToSettings,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp),
                        shape = RoundedCornerShape(12.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = FocusPalette.Coral,
                            contentColor = Color.White
                        )
                    ) {
                        Icon(Icons.Default.OpenInNew, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(7.dp))
                        Text("Open Accessibility Settings", fontWeight = FontWeight.Bold, fontSize = 13.5.sp)
                    }
                }
            }
        }

        // Step 1 (BEST & 1-TAP — NEVER blocked by Android 13-15 sideload Restricted Settings!)
        Surface(
            color = if (hasOverlayNow) FocusPalette.Emerald.copy(alpha = 0.11f) else FocusPalette.Cyan.copy(alpha = 0.12f),
            shape = RoundedCornerShape(18.dp),
            border = BorderStroke(
                1.5.dp,
                if (hasOverlayNow) FocusPalette.Emerald.copy(alpha = 0.55f) else FocusPalette.Cyan.copy(alpha = 0.65f)
            ),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(15.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Icon(
                        imageVector = if (hasOverlayNow) Icons.Default.CheckCircle else Icons.Default.Lock,
                        contentDescription = null,
                        tint = if (hasOverlayNow) FocusPalette.Emerald else FocusPalette.Cyan,
                        modifier = Modifier.size(22.dp)
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Step 1 · Instant Screen Lock Overlay (1 Tap)",
                            color = FocusPalette.TextPrimary,
                            fontSize = 13.5.sp,
                            fontWeight = FontWeight.ExtraBold
                        )
                        Text(
                            text = if (hasOverlayNow) {
                                "Allowed ✓ — Home, Back & Recents stay covered by live Focus Timer."
                            } else {
                                "Keeps the Focus Timer glued over Home & Recents on every phone (works even on sideloaded APKs without restricted-settings issues)."
                            },
                            color = FocusPalette.TextSecondary,
                            fontSize = 11.5.sp,
                            lineHeight = 16.sp
                        )
                    }
                }
                if (!hasOverlayNow) {
                    Button(
                        onClick = { AccessibilityHelper.openOverlaySettings(setupCtx) },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(44.dp),
                        shape = RoundedCornerShape(12.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = FocusPalette.Coral,
                            contentColor = Color.White
                        )
                    ) {
                        Icon(Icons.Default.OpenInNew, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(7.dp))
                        Text("Allow “Display Over Other Apps”", fontWeight = FontWeight.Bold, fontSize = 13.sp)
                    }
                }
            }
        }

        // Step 2 (1-TAP — auto re-locks screen the moment user exits a Study Slot / Phone / SMS / Contacts app!)
        Surface(
            color = if (hasUsageNow) FocusPalette.Emerald.copy(alpha = 0.09f) else FocusPalette.Surface,
            shape = RoundedCornerShape(18.dp),
            border = BorderStroke(
                1.dp,
                if (hasUsageNow) FocusPalette.Emerald.copy(alpha = 0.45f) else FocusPalette.BorderStrong
            ),
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(
                modifier = Modifier.padding(14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Icon(
                    imageVector = if (hasUsageNow) Icons.Default.CheckCircle else Icons.Default.Shield,
                    contentDescription = null,
                    tint = if (hasUsageNow) FocusPalette.Emerald else FocusPalette.Violet,
                    modifier = Modifier.size(20.dp)
                )
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = "Step 2 · Auto Re-Lock After Slot Apps (1 Tap)",
                        color = FocusPalette.TextPrimary,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.ExtraBold
                    )
                    Text(
                        text = if (hasUsageNow) {
                            "Allowed ✓ — Leaving Phone, SMS, Contacts or a Study Slot re-locks automatically."
                        } else {
                            "Recommended: lets Focus Timer auto re-lock as soon as you exit Phone or a Study Slot."
                        },
                        color = FocusPalette.TextSecondary,
                        fontSize = 11.5.sp,
                        lineHeight = 16.sp
                    )
                }
                if (!hasUsageNow) {
                    OutlinedButton(
                        onClick = { AccessibilityHelper.openUsageAccessSettingsSafe(setupCtx) },
                        shape = RoundedCornerShape(10.dp),
                        contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 11.dp, vertical = 7.dp),
                        border = BorderStroke(1.dp, FocusPalette.Violet.copy(alpha = 0.65f))
                    ) {
                        Text("Allow", color = FocusPalette.Violet, fontSize = 11.5.sp, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }

        if (canFinishSetup) {
            Button(
                onClick = onVerifyNow,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(50.dp),
                shape = RoundedCornerShape(14.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = FocusPalette.Emerald,
                    contentColor = Color.White
                )
            ) {
                Icon(Icons.Default.Lock, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(7.dp))
                Text(
                    text = if (startedFromStartButton) "Start Locked Focus Now" else "Done — Focus Lock Ready",
                    fontWeight = FontWeight.Bold,
                    fontSize = 14.sp
                )
            }
        }

        val setupContext = LocalContext.current
        val serviceHealth = remember(isAlreadyEnabled, AppBlockerService.isLiveConnected) {
            AccessibilityHelper.getServiceHealth(setupContext)
        }
        val batteryUnrestricted = remember(isAlreadyEnabled) {
            AccessibilityHelper.isIgnoringBatteryOptimizations(setupContext)
        }

        if (serviceHealth == AccessibilityHealth.KILLED_BY_SYSTEM) {
            Surface(
                color = FocusPalette.Amber.copy(alpha = 0.14f),
                shape = RoundedCornerShape(16.dp),
                border = BorderStroke(1.dp, FocusPalette.Amber.copy(alpha = 0.5f)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(13.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(Icons.Default.Warning, contentDescription = "Warning", tint = FocusPalette.Amber, modifier = Modifier.size(18.dp))
                        Text(
                            text = "App Shield was paused by battery saver",
                            color = FocusPalette.TextPrimary,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.ExtraBold
                        )
                    }
                    Text(
                        text = "Android still shows Accessibility ON, but your phone's battery manager stopped the background shield. Toggle Smart Focus AI OFF → ON in Accessibility Settings and set Battery to Unrestricted below.",
                        color = FocusPalette.TextSecondary,
                        fontSize = 11.8.sp,
                        lineHeight = 16.5.sp
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(
                            onClick = onContinueToSettings,
                            shape = RoundedCornerShape(10.dp),
                            border = BorderStroke(1.dp, FocusPalette.Amber)
                        ) {
                            Text("Re-Toggle Shield", color = FocusPalette.Amber, fontSize = 11.5.sp, fontWeight = FontWeight.Bold)
                        }
                        OutlinedButton(
                            onClick = { AccessibilityHelper.openBatteryOptimizationSettings(setupContext) },
                            shape = RoundedCornerShape(10.dp),
                            border = BorderStroke(1.dp, FocusPalette.Coral)
                        ) {
                            Text("Fix Battery", color = FocusPalette.Coral, fontSize = 11.5.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
        }

        Text(
            text = "ACCESSIBILITY SHIELD · AUTO-DISABLES ON RECENTS CLEAR",
            color = FocusPalette.TextMuted,
            fontSize = 10.5.sp,
            fontWeight = FontWeight.Bold,
            letterSpacing = 0.9.sp,
            modifier = Modifier
                .padding(start = 4.dp, top = 4.dp)
                .semantics { heading() }
        )

        // Prominent disclosure hero card
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .background(
                    Brush.verticalGradient(
                        listOf(FocusPalette.CardSoft, FocusPalette.Surface)
                    ),
                    RoundedCornerShape(24.dp)
                )
                .border(1.dp, FocusPalette.Coral.copy(alpha = 0.4f), RoundedCornerShape(24.dp))
                .padding(18.dp)
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(46.dp)
                            .background(FocusPalette.Cyan.copy(alpha = 0.16f), RoundedCornerShape(14.dp))
                            .border(1.dp, FocusPalette.Cyan.copy(alpha = 0.45f), RoundedCornerShape(14.dp)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = if (isAlreadyEnabled) Icons.Default.VerifiedUser else Icons.Default.Shield,
                            contentDescription = null,
                            tint = if (isAlreadyEnabled) FocusPalette.Emerald else FocusPalette.Cyan,
                            modifier = Modifier.size(24.dp)
                        )
                    }

                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = if (isAlreadyEnabled) "App Shield is Ready" else "Enable App Shield",
                            color = FocusPalette.TextPrimary,
                            fontSize = 18.sp,
                            fontWeight = FontWeight.ExtraBold
                        )
                        Text(
                            text = if (isAlreadyEnabled) {
                                "Accessibility permission is enabled on this device."
                            } else {
                                "Uses Android Accessibility solely to block distracting apps during focus."
                            },
                            color = FocusPalette.TextMuted,
                            fontSize = 12.sp
                        )
                    }
                }

                // Clear disclosure bullets (Google Play prominent disclosure)
                Surface(
                    color = FocusPalette.Card,
                    shape = RoundedCornerShape(14.dp),
                    border = BorderStroke(1.dp, FocusPalette.Border),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = "PROMINENT DISCLOSURE",
                            color = FocusPalette.Cyan,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold,
                            letterSpacing = 0.8.sp
                        )
                        DisclosureBullet(
                            iconColor = FocusPalette.Cyan,
                            text = "Reads ONLY the active foreground app package name while a Focus session is running."
                        )
                        DisclosureBullet(
                            iconColor = FocusPalette.Emerald,
                            text = "100% on-device. Never reads typed text, passwords, messages, or screen content."
                        )
                        DisclosureBullet(
                            iconColor = FocusPalette.Emerald,
                            text = "Phone (Dialer), SMS, Contacts, Keyboards, Emergency (112), and your allowed Study Slots stay accessible right on the Focus Timer screen — while Home, Recents, and distracting apps keep returning you to the timer until the session ends."
                        )
                        DisclosureBullet(
                            iconColor = FocusPalette.Violet,
                            text = "Optional: you can disable it anytime or run the timer without app blocking."
                        )
                    }
                }
            }
        }

        if (!isAlreadyEnabled) {
            // 3-step visual setup guide
            Surface(
                color = FocusPalette.Surface,
                shape = RoundedCornerShape(18.dp),
                border = BorderStroke(1.dp, FocusPalette.Border),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Text(
                        text = "How to turn it on (3 quick steps)",
                        color = FocusPalette.TextPrimary,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Bold
                    )

                    SetupStepRow(
                        number = "1",
                        title = "Open Accessibility Settings",
                        subtitle = "Tap the button below to jump straight to Android Accessibility."
                    )
                    SetupStepRow(
                        number = "2",
                        title = "Find Smart Focus AI App Shield",
                        subtitle = "Look under Installed apps / Downloaded apps if it isn't highlighted."
                    )
                    SetupStepRow(
                        number = "3",
                        title = "Toggle ON & return here",
                        subtitle = if (startedFromStartButton) {
                            "Your focus session starts automatically as soon as you come back."
                        } else {
                            "Your shield badge turns green automatically when you come back."
                        }
                    )
                }
            }

            // Android 13–15 Sideloaded APK "Restricted setting" helper
            Surface(
                color = FocusPalette.Amber.copy(alpha = 0.08f),
                shape = RoundedCornerShape(16.dp),
                border = BorderStroke(1.dp, FocusPalette.Amber.copy(alpha = 0.35f)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(14.dp)) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { showRestrictedHelp = !showRestrictedHelp },
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Info,
                            contentDescription = null,
                            tint = FocusPalette.Amber,
                            modifier = Modifier.size(18.dp)
                        )
                        Text(
                            text = "Toggle grayed out? (“Restricted setting”)",
                            color = FocusPalette.TextPrimary,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.weight(1f)
                        )
                        Text(
                            text = if (showRestrictedHelp) "Hide" else "Show",
                            color = FocusPalette.Amber,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }

                    AnimatedVisibility(visible = showRestrictedHelp) {
                        Column(
                            modifier = Modifier.padding(top = 10.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                text = "On Android 13–15, apps installed from an APK file need one extra tap first:\n" +
                                    "1. Tap Open App Info below.\n" +
                                    "2. Tap the ⋮ menu in the top-right corner.\n" +
                                    "3. Choose “Allow restricted settings” and unlock.\n" +
                                    "4. Return and enable Accessibility.",
                                color = FocusPalette.TextSecondary,
                                fontSize = 12.sp,
                                lineHeight = 18.sp
                            )
                            OutlinedButton(
                                onClick = onOpenAppInfo,
                                shape = RoundedCornerShape(10.dp),
                                border = BorderStroke(1.dp, FocusPalette.Amber.copy(alpha = 0.55f))
                            ) {
                                Icon(
                                    Icons.Default.Settings,
                                    contentDescription = null,
                                    tint = FocusPalette.Amber,
                                    modifier = Modifier.size(15.dp)
                                )
                                Spacer(Modifier.width(6.dp))
                                Text(
                                    text = "Open App Info",
                                    color = FocusPalette.Amber,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.SemiBold
                                )
                            }
                        }
                    }
                }
            }
        }

        if (warningText.isNotBlank()) {
            Surface(
                color = FocusPalette.Rose.copy(alpha = 0.14f),
                shape = RoundedCornerShape(12.dp),
                border = BorderStroke(1.dp, FocusPalette.Rose.copy(alpha = 0.45f)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.padding(12.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.Top
                ) {
                    Icon(
                        Icons.Default.Warning,
                        contentDescription = null,
                        tint = FocusPalette.Rose,
                        modifier = Modifier.size(18.dp)
                    )
                    Text(
                        text = warningText,
                        color = FocusPalette.Rose,
                        fontSize = 12.sp,
                        lineHeight = 17.sp
                    )
                }
            }
        }

        if (isAlreadyEnabled) {
            Button(
                onClick = onVerifyNow,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(50.dp),
                shape = RoundedCornerShape(14.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = FocusPalette.Emerald,
                    contentColor = Color.White
                )
            ) {
                Text(
                    text = if (startedFromStartButton) "Start Shielded Focus" else "Done",
                    fontWeight = FontWeight.Bold,
                    fontSize = 14.sp
                )
            }
        } else {
            Button(
                onClick = onContinueToSettings,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(52.dp),
                shape = RoundedCornerShape(14.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = FocusPalette.Coral,
                    contentColor = Color.White
                )
            ) {
                Icon(Icons.Default.OpenInNew, contentDescription = null, modifier = Modifier.size(17.dp))
                Spacer(Modifier.width(8.dp))
                Text(
                    text = "Open Accessibility Settings",
                    fontWeight = FontWeight.Bold,
                    fontSize = 14.sp
                )
            }

            OutlinedButton(
                onClick = onVerifyNow,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(46.dp),
                shape = RoundedCornerShape(14.dp),
                border = BorderStroke(1.dp, FocusPalette.BorderStrong)
            ) {
                Text(
                    text = if (startedFromStartButton) {
                        "I've Enabled It — Start Focus"
                    } else {
                        "Verify Shield Status"
                    },
                    color = FocusPalette.TextPrimary,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 13.sp
                )
            }

            if (startedFromStartButton) {
                TextButton(
                    onClick = onStartTimerOnly,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = "Continue without app blocking (Timer Only)",
                        color = FocusPalette.TextMuted,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium
                    )
                }
            }
        }

        // STEP 4 · OEM Battery & Auto-Start Reliability Card (prevents background shield kills)
        Text(
            text = "STEP 4 · KEEP SHIELD ALIVE (BATTERY & AUTO-START)",
            color = FocusPalette.TextMuted,
            fontSize = 10.5.sp,
            fontWeight = FontWeight.Bold,
            letterSpacing = 0.9.sp,
            modifier = Modifier
                .padding(start = 4.dp, top = 6.dp)
                .semantics { heading() }
        )
        Surface(
            color = FocusPalette.Surface,
            shape = RoundedCornerShape(18.dp),
            border = BorderStroke(
                1.dp,
                if (batteryUnrestricted) FocusPalette.Emerald.copy(alpha = 0.45f) else FocusPalette.Border
            ),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(9.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = "Background Reliability",
                        color = FocusPalette.TextPrimary,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.ExtraBold
                    )
                    Surface(
                        color = if (batteryUnrestricted) FocusPalette.Emerald.copy(alpha = 0.16f) else FocusPalette.Amber.copy(alpha = 0.16f),
                        shape = RoundedCornerShape(999.dp)
                    ) {
                        Text(
                            text = if (batteryUnrestricted) "UNRESTRICTED" else "RECOMMENDED",
                            color = if (batteryUnrestricted) FocusPalette.Emerald else FocusPalette.Amber,
                            fontSize = 9.5.sp,
                            fontWeight = FontWeight.ExtraBold,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.5.dp)
                        )
                    }
                }
                Text(
                    text = AccessibilityHelper.getOemManufacturerTip(),
                    color = FocusPalette.TextSecondary,
                    fontSize = 12.sp,
                    lineHeight = 17.sp
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedButton(
                        onClick = { AccessibilityHelper.openBatteryOptimizationSettings(setupContext) },
                        shape = RoundedCornerShape(11.dp),
                        border = BorderStroke(1.dp, FocusPalette.Coral.copy(alpha = 0.6f)),
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(Icons.Default.Settings, contentDescription = null, tint = FocusPalette.Coral, modifier = Modifier.size(14.dp))
                        Spacer(Modifier.width(5.dp))
                        Text("Battery Setup", color = FocusPalette.Coral, fontSize = 11.5.sp, fontWeight = FontWeight.Bold)
                    }
                    OutlinedButton(
                        onClick = { AccessibilityHelper.openOemAutoStartSettings(setupContext) },
                        shape = RoundedCornerShape(11.dp),
                        border = BorderStroke(1.dp, FocusPalette.BorderStrong),
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(Icons.Default.OpenInNew, contentDescription = null, tint = FocusPalette.TextPrimary, modifier = Modifier.size(14.dp))
                        Spacer(Modifier.width(5.dp))
                        Text("Auto-Start", color = FocusPalette.TextPrimary, fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold)
                    }
                }
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            OutlinedButton(
                onClick = onOpenPrivacy,
                modifier = Modifier.weight(1f),
                shape = RoundedCornerShape(12.dp),
                border = BorderStroke(1.dp, FocusPalette.Border)
            ) {
                Text("Privacy Details", color = FocusPalette.Cyan, fontSize = 12.sp)
            }
            OutlinedButton(
                onClick = onOpenDisableGuide,
                modifier = Modifier.weight(1f),
                shape = RoundedCornerShape(12.dp),
                border = BorderStroke(1.dp, FocusPalette.Border)
            ) {
                Text("Disable / Test", color = FocusPalette.TextSecondary, fontSize = 12.sp)
            }
        }
    }
}

@Composable
private fun DisclosureBullet(iconColor: Color, text: String) {
    Row(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.Top
    ) {
        Icon(
            imageVector = Icons.Default.CheckCircle,
            contentDescription = null,
            tint = iconColor,
            modifier = Modifier
                .padding(top = 2.dp)
                .size(15.dp)
        )
        Text(
            text = text,
            color = FocusPalette.TextSecondary,
            fontSize = 12.sp,
            lineHeight = 17.sp
        )
    }
}

@Composable
private fun SetupStepRow(
    number: String,
    title: String,
    subtitle: String
) {
    Row(
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.Top
    ) {
        Box(
            modifier = Modifier
                .size(26.dp)
                .background(FocusPalette.Cyan.copy(alpha = 0.16f), CircleShape)
                .border(1.dp, FocusPalette.Cyan.copy(alpha = 0.5f), CircleShape),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = number,
                color = FocusPalette.Cyan,
                fontSize = 12.sp,
                fontWeight = FontWeight.Bold
            )
        }
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                text = title,
                color = FocusPalette.TextPrimary,
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold
            )
            Text(
                text = subtitle,
                color = FocusPalette.TextMuted,
                fontSize = 12.sp,
                lineHeight = 17.sp
            )
        }
    }
}

@Composable
internal fun AccessibilityPrivacyView(
    onBack: () -> Unit
) {
    var infoCenterTab by remember { mutableStateOf<Int?>(null) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(bottom = 16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        SubScreenTopBar(title = "Privacy & Data Safety", onBack = onBack)

        PrivacySectionCard(
            title = "What Accessibility NEVER collects",
            accent = FocusPalette.Emerald,
            bullets = listOf(
                "No passwords, keystrokes, or typed text (zero keylogging).",
                "No personal messages, notifications, contacts, banking, or browsing screens are ever read.",
                "Window text and screen controls are NEVER read (`canRetrieveWindowContent = false`). Only the active foreground app's package name is checked strictly during an active Focus timer.",
                "Requested ON-DEMAND only when you tap Start (never at app launch), and automatically disables itself (`disableSelf()`) when you swipe Smart Focus AI from Recents.",
                "No screenshots, audio/video capture, or telemetry uploaded to any Smart Focus AI server."
            )
        )

        PrivacySectionCard(
            title = "What stays strictly on your device",
            accent = FocusPalette.Cyan,
            bullets = listOf(
                "Window events (`typeWindowStateChanged | typeWindowsChanged`) check foreground package names in memory only during active focus sessions.",
                "Optional Usage Access powers local screen-time charts (auto-pruned at 90 days) and acts as a local Focus fallback watchdog when needed.",
                "Focus timer history, streaks, routine tasks, generated study diagrams, and installed launchable app lists stay locally on your phone.",
                "Bundled ML Kit OCR (English & Hindi Devanagari) runs on-device with its `CctBackendFactory` telemetry transport explicitly disabled in `AndroidManifest.xml`.",
                "Android Cloud Backup is disabled (`allowBackup = false`) and API keys are encrypted via Android Keystore (AES-256-GCM)."
            )
        )

        PrivacySectionCard(
            title = "API-Key-Only AI Tutor & Web Search",
            accent = FocusPalette.Violet,
            bullets = listOf(
                "AI Tutor is strictly bring-your-own-key (BYOK) — zero hidden keyless relay servers, completely separate from App Shield.",
                "Only prompts, images, or documents you explicitly send go over HTTPS directly to the provider you connect (Google Gemini, OpenRouter, Groq, Cerebras, Cloudflare Workers AI, Mistral AI, OpenAI, or your custom HTTPS endpoint).",
                "Image generation is restricted to ≤720p study-only diagrams & math graphs (16 NCERT diagrams & exact math graphs render locally; custom AI diagrams optionally use Cloudflare, Hugging Face, Gemini, OpenRouter, or Pollinations).",
                "Optional Web/Media Search sends only your query to Tavily (if connected), DuckDuckGo, Wikipedia (EN/HI), Wikimedia Commons, Openverse, or Google News RSS. Every AI reply has a ⋮ → Report / Flag option."
            )
        )

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            OutlinedButton(
                onClick = { infoCenterTab = 0 },
                modifier = Modifier.weight(1f),
                shape = RoundedCornerShape(12.dp),
                border = BorderStroke(1.dp, FocusPalette.Cyan.copy(alpha = 0.55f))
            ) {
                Text("Full Policy", color = FocusPalette.Cyan, fontSize = 12.sp, fontWeight = FontWeight.Bold)
            }
            OutlinedButton(
                onClick = { infoCenterTab = 2 },
                modifier = Modifier.weight(1f),
                shape = RoundedCornerShape(12.dp),
                border = BorderStroke(1.dp, FocusPalette.Emerald.copy(alpha = 0.55f))
            ) {
                Text("User Guide", color = FocusPalette.Emerald, fontSize = 12.sp, fontWeight = FontWeight.Bold)
            }
            OutlinedButton(
                onClick = { infoCenterTab = 1 },
                modifier = Modifier.weight(1f),
                shape = RoundedCornerShape(12.dp),
                border = BorderStroke(1.dp, FocusPalette.Violet.copy(alpha = 0.55f))
            ) {
                Text("Terms", color = FocusPalette.Violet, fontSize = 12.sp, fontWeight = FontWeight.Bold)
            }
        }

        Button(
            onClick = onBack,
            modifier = Modifier
                .fillMaxWidth()
                .height(48.dp),
            shape = RoundedCornerShape(14.dp),
            colors = ButtonDefaults.buttonColors(
                containerColor = FocusPalette.Coral,
                contentColor = Color.White
            )
        ) {
            Text("Got It", fontWeight = FontWeight.Bold)
        }
    }

    infoCenterTab?.let { startTab ->
        FullPrivacyPolicyDialog(initialTab = startTab, onDismiss = { infoCenterTab = null })
    }
}

@Composable
private fun PrivacySectionCard(
    title: String,
    accent: Color,
    bullets: List<String>
) {
    Surface(
        color = FocusPalette.Surface,
        shape = RoundedCornerShape(18.dp),
        border = BorderStroke(1.dp, FocusPalette.Border),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(Icons.Default.Lock, contentDescription = null, tint = accent, modifier = Modifier.size(17.dp))
                Text(
                    text = title,
                    color = FocusPalette.TextPrimary,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold
                )
            }
            HorizontalDivider(color = FocusPalette.Border)
            bullets.forEach { bullet ->
                DisclosureBullet(iconColor = accent, text = bullet)
            }
        }
    }
}

@Composable
internal fun AccessibilityDisableGuideView(
    isShieldEnabled: Boolean,
    onBack: () -> Unit,
    onOpenSettings: () -> Unit,
    onPreviewShield: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(bottom = 16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        SubScreenTopBar(title = "Shield Controls & Guide", onBack = onBack)

        Surface(
            color = FocusPalette.Surface,
            shape = RoundedCornerShape(18.dp),
            border = BorderStroke(1.dp, FocusPalette.Border),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Current Shield Status",
                        color = FocusPalette.TextPrimary,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Bold
                    )
                    StatusBadgePill(
                        label = if (isShieldEnabled) "Enabled" else "Off",
                        dotColor = if (isShieldEnabled) FocusPalette.Emerald else FocusPalette.Amber
                    )
                }

                Text(
                    text = "When a Focus session ends or is paused, app blocking stops automatically right away — and resuming continues straight back into your timer. For extra privacy, swiping Smart Focus AI away from Android Recents also turns off the Accessibility permission automatically (`disableSelf()`). Always-safe packages—your Home screen, active keyboard, Phone dialer, SMS, Emergency (112), and Android Settings—are never blocked.",
                    color = FocusPalette.TextSecondary,
                    fontSize = 12.sp,
                    lineHeight = 18.sp
                )

                OutlinedButton(
                    onClick = onPreviewShield,
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(1.dp, FocusPalette.Cyan.copy(alpha = 0.55f))
                ) {
                    Icon(
                        Icons.Default.Shield,
                        contentDescription = null,
                        tint = FocusPalette.Cyan,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(Modifier.width(8.dp))
                    Text("Preview Block Shield Screen", color = FocusPalette.Cyan, fontWeight = FontWeight.SemiBold)
                }
            }
        }

        Surface(
            color = FocusPalette.Surface,
            shape = RoundedCornerShape(18.dp),
            border = BorderStroke(1.dp, FocusPalette.Border),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = "Turn Off Accessibility Manually",
                    color = FocusPalette.TextPrimary,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Bold
                )
                SetupStepRow("1", "Open Android Settings → Accessibility", "Use the shortcut button below.")
                SetupStepRow("2", "Select Smart Focus AI App Shield", "Found under Installed / Downloaded apps.")
                SetupStepRow("3", "Switch Use service OFF", "You can turn it back on anytime.")

                Spacer(Modifier.height(4.dp))

                Button(
                    onClick = onOpenSettings,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp),
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = FocusPalette.Coral,
                        contentColor = Color.White
                    )
                ) {
                    Text("Open Android Accessibility Settings", fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}
