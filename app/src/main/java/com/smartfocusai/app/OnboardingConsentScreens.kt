package com.smartfocusai.app

import android.content.SharedPreferences
import android.os.Build
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.AccessibilityNew
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Hub
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.Layers
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.OpenInNew
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.VerifiedUser
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import kotlinx.coroutines.delay

/**
 * First-launch onboarding & consent flags persisted strictly in local SharedPreferences.
 */
object AppConsentPrefs {
    internal const val KEY_PRIVACY_POLICY_ACCEPTED = "privacy_policy_accepted_v1"
    internal const val KEY_PRIVACY_POLICY_ACCEPTED_AT = "privacy_policy_accepted_at_ms"
    internal const val KEY_PERMISSIONS_ONBOARDING_SEEN = "permissions_onboarding_seen_v1"
    internal const val KEY_AI_TUTOR_NOTICE_SEEN = "ai_tutor_first_notice_seen_v1"
    internal const val KEY_AI_TUTOR_API_GUIDE_SEEN = "ai_tutor_api_guide_seen_v1"

    fun isPrivacyPolicyAccepted(prefs: SharedPreferences): Boolean =
        prefs.getBoolean(KEY_PRIVACY_POLICY_ACCEPTED, false)

    fun markPrivacyPolicyAccepted(prefs: SharedPreferences, acceptedAtMs: Long = System.currentTimeMillis()) {
        prefs.edit()
            .putBoolean(KEY_PRIVACY_POLICY_ACCEPTED, true)
            .putLong(KEY_PRIVACY_POLICY_ACCEPTED_AT, acceptedAtMs)
            .apply()
    }

    fun hasSeenPermissionsOnboarding(prefs: SharedPreferences): Boolean =
        prefs.getBoolean(KEY_PERMISSIONS_ONBOARDING_SEEN, false)

    fun markPermissionsOnboardingSeen(prefs: SharedPreferences) {
        prefs.edit()
            .putBoolean(KEY_PERMISSIONS_ONBOARDING_SEEN, true)
            .apply()
    }

    /**
     * Shows the first-launch Accessibility & Display Over Other Apps permission screen right after
     * the Privacy Policy gate whenever at least one of the two permissions is still missing and
     * the user has not completed/dismissed the onboarding step yet.
     */
    fun shouldShowPermissionsOnboarding(
        prefs: SharedPreferences,
        hasOverlayPermission: Boolean,
        hasAccessibilityPermission: Boolean
    ): Boolean {
        if (hasOverlayPermission && hasAccessibilityPermission) return false
        return !hasSeenPermissionsOnboarding(prefs)
    }

    fun hasSeenAiTutorNotice(prefs: SharedPreferences): Boolean =
        prefs.getBoolean(KEY_AI_TUTOR_NOTICE_SEEN, false)

    fun markAiTutorNoticeSeen(prefs: SharedPreferences) {
        prefs.edit()
            .putBoolean(KEY_AI_TUTOR_NOTICE_SEEN, true)
            .apply()
    }

    fun hasSeenAiTutorApiGuide(prefs: SharedPreferences): Boolean =
        prefs.getBoolean(KEY_AI_TUTOR_API_GUIDE_SEEN, false)

    fun markAiTutorApiGuideSeen(prefs: SharedPreferences) {
        prefs.edit()
            .putBoolean(KEY_AI_TUTOR_API_GUIDE_SEEN, true)
            .apply()
    }
}

/**
 * Mandatory first-launch Privacy Policy consent gate.
 * Shown once on a fresh install right after the splash animation — the user must tick the
 * acceptance checkbox before the Continue button unlocks and the app starts.
 */
@Composable
fun PrivacyPolicyConsentGateScreen(
    onAccepted: () -> Unit,
    onExitApp: () -> Unit = {}
) {
    var acceptedChecked by remember { mutableStateOf(false) }
    var showFullPolicyDialog by remember { mutableStateOf(false) }

    BackHandler { onExitApp() }

    if (showFullPolicyDialog) {
        FullPrivacyPolicyDialog(onDismiss = { showFullPolicyDialog = false })
    }

    Surface(
        modifier = Modifier.fillMaxSize(),
        color = FocusPalette.Bg
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.radialGradient(
                        colors = listOf(
                            FocusPalette.Cyan.copy(alpha = 0.14f),
                            FocusPalette.Violet.copy(alpha = 0.06f),
                            FocusPalette.Bg
                        ),
                        center = Offset(520f, 180f),
                        radius = 1050f
                    )
                )
                .statusBarsPadding()
                .navigationBarsPadding()
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 20.dp, vertical = 16.dp),
                verticalArrangement = Arrangement.SpaceBetween
            ) {
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(13.dp)
                ) {
                    OnboardingStepIndicator(
                        currentStep = 1,
                        totalSteps = 2,
                        accent = FocusPalette.Cyan
                    )

                    Spacer(Modifier.height(2.dp))

                    // Top emblem & editorial heading
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(76.dp)
                                .background(
                                    Brush.radialGradient(
                                        listOf(
                                            FocusPalette.Cyan.copy(alpha = 0.28f),
                                            Color.Transparent
                                        )
                                    ),
                                    CircleShape
                                ),
                            contentAlignment = Alignment.Center
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(60.dp)
                                    .background(
                                        Brush.linearGradient(listOf(FocusPalette.Cyan, FocusPalette.Violet)),
                                        RoundedCornerShape(19.dp)
                                    )
                                    .border(
                                        1.dp,
                                        Color.White.copy(alpha = 0.32f),
                                        RoundedCornerShape(19.dp)
                                    ),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Security,
                                    contentDescription = null,
                                    tint = Color.White,
                                    modifier = Modifier.size(30.dp)
                                )
                            }
                        }

                        StatusBadgePill(
                            label = "LOCAL-FIRST · PRIVATE",
                            dotColor = FocusPalette.Emerald,
                            textColor = FocusPalette.Emerald
                        )

                        Text(
                            text = "Welcome to Smart Focus AI",
                            color = FocusPalette.TextPrimary,
                            fontSize = 23.sp,
                            fontWeight = FontWeight.ExtraBold,
                            letterSpacing = (-0.4).sp,
                            textAlign = TextAlign.Center
                        )
                        Text(
                            text = "Privacy Policy & Consent · प्राइवेसी पॉलिसी",
                            color = FocusPalette.Cyan,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold,
                            textAlign = TextAlign.Center
                        )
                        Text(
                            text = "Before starting the app, please review and accept our Privacy Policy.\nऐप शुरू करने से पहले कृपया हमारी प्राइवेसी पॉलिसी पढ़ें और स्वीकार करें।",
                            color = FocusPalette.TextSecondary,
                            fontSize = 12.5.sp,
                            lineHeight = 18.sp,
                            textAlign = TextAlign.Center
                        )
                    }

                    // Key privacy highlights
                    ConsentInfoCard(
                        icon = Icons.Default.Lock,
                        accent = FocusPalette.Emerald,
                        titleEn = "1. Local-First & Encrypted Storage",
                        bodyEn = "Your focus sessions, daily routines, screen-time snapshots, and chat history stay locally on your device. Any API key you add is encrypted with Android Keystore (AES-256-GCM). We do not sell data or run ads.",
                        bodyHi = "आपका फोकस डेटा, रूटीन और चैट हिस्ट्री आपके फ़ोन में ही सुरक्षित रहती है। कोई भी API Key एन्क्रिप्टेड रहती है। हम आपका डेटा बेचते नहीं हैं और कोई विज्ञापन (ads) नहीं है।"
                    )

                    ConsentInfoCard(
                        icon = Icons.Default.Security,
                        accent = FocusPalette.Cyan,
                        titleEn = "2. Optional Focus Permissions",
                        bodyEn = "Accessibility Service and Usage Access are optional. Accessibility detects distracting apps only during an active Focus Session so your study lock works reliably. You can disable it anytime in Android Settings.",
                        bodyHi = "Accessibility और Usage Access वैकल्पिक हैं। इनका उपयोग केवल सक्रिय Focus Session के दौरान डिस्ट्रैक्टिंग ऐप्स को ब्लॉक करने और स्क्रीन-टाइम दिखाने के लिए होता है।"
                    )

                    ConsentInfoCard(
                        icon = Icons.Default.AutoAwesome,
                        accent = FocusPalette.Violet,
                        titleEn = "3. AI Tutor & Online Queries",
                        bodyEn = "Network requests happen only when you send a message or search in AI Tutor. Your query is sent over HTTPS to the chosen AI provider or free web/AI endpoint. Never share passwords, OTPs, or sensitive personal data.",
                        bodyHi = "इंटरनेट का उपयोग तभी होता है जब आप AI Tutor में कोई सवाल पूछते या सर्च करते हैं। कृपया कभी भी पासवर्ड, OTP या कोई संवेदनशील निजी जानकारी न भेजें।"
                    )

                    OutlinedButton(
                        onClick = { showFullPolicyDialog = true },
                        shape = RoundedCornerShape(14.dp),
                        border = BorderStroke(1.dp, FocusPalette.Cyan.copy(alpha = 0.5f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(
                            imageVector = Icons.Default.Description,
                            contentDescription = null,
                            tint = FocusPalette.Cyan,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = "Read Full Privacy Policy · पूरी पॉलिसी पढ़ें",
                            color = FocusPalette.Cyan,
                            fontSize = 12.5.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                    }

                    Spacer(Modifier.height(4.dp))
                }

                // Bottom pinned checkbox + Continue button
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(17.dp))
                            .background(
                                if (acceptedChecked) FocusPalette.Emerald.copy(alpha = 0.13f)
                                else FocusPalette.Surface
                            )
                            .border(
                                width = 1.dp,
                                brush = FocusPalette.glassBorder(
                                    accent = if (acceptedChecked) FocusPalette.Emerald else Color.White,
                                    topAlpha = if (acceptedChecked) 0.72f else 0.18f,
                                    bottomAlpha = if (acceptedChecked) 0.25f else 0.05f
                                ),
                                shape = RoundedCornerShape(17.dp)
                            )
                            .clickable { acceptedChecked = !acceptedChecked }
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Checkbox(
                                checked = acceptedChecked,
                                onCheckedChange = { acceptedChecked = it },
                                colors = CheckboxDefaults.colors(
                                    checkedColor = FocusPalette.Coral,
                                    uncheckedColor = FocusPalette.TextMuted,
                                    checkmarkColor = FocusPalette.Ink
                                )
                            )
                            Spacer(Modifier.width(6.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "I have read and accept the Privacy Policy",
                                    color = FocusPalette.TextPrimary,
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.Bold
                                )
                                Text(
                                    text = "मैंने प्राइवेसी पॉलिसी पढ़ ली है और मैं इसे स्वीकार करता/करती हूँ।",
                                    color = FocusPalette.TextSecondary,
                                    fontSize = 11.5.sp,
                                    lineHeight = 16.sp
                                )
                            }
                        }
                    }

                    Button(
                        onClick = onAccepted,
                        enabled = acceptedChecked,
                        shape = RoundedCornerShape(99.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = FocusPalette.Coral,
                            contentColor = FocusPalette.Ink,
                            disabledContainerColor = FocusPalette.CardSoft,
                            disabledContentColor = FocusPalette.TextMuted
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(52.dp)
                    ) {
                        if (acceptedChecked) {
                            Icon(
                                imageVector = Icons.Default.Check,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(Modifier.width(8.dp))
                        }
                        Text(
                            text = if (acceptedChecked) {
                                "Accept & Continue · आगे बढ़ें"
                            } else {
                                "Tick box to continue · आगे बढ़ने के लिए टिक करें"
                            },
                            fontSize = 13.5.sp,
                            fontWeight = FontWeight.ExtraBold
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun FullPrivacyPolicyDialog(onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = FocusPalette.Card,
        titleContentColor = FocusPalette.TextPrimary,
        textContentColor = FocusPalette.TextSecondary,
        title = {
            Column {
                Text("Privacy Policy — Smart Focus AI", fontWeight = FontWeight.ExtraBold, fontSize = 16.sp)
                Text("Effective: December 5, 2026 · Local-First App", color = FocusPalette.Cyan, fontSize = 11.sp)
            }
        },
        text = {
            Column(
                modifier = Modifier
                    .heightIn(max = 380.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                PolicySection(
                    "1. Data Stored Locally",
                    "Focus sessions, routines, reminders, screen-time snapshots (up to 90 days if Usage Access is enabled), AI Tutor chats, and attachments stay privately inside your device's sandboxed storage. Third-party API keys you enter are encrypted on-device with Android Keystore AES-256-GCM. Cloud backups are disabled for sensitive data."
                )
                PolicySection(
                    "2. No Selling Data / No Ads",
                    "Smart Focus AI does not operate a tracking server, sell personal data, collect personal analytics, or embed third-party advertising SDKs."
                )
                PolicySection(
                    "3. Accessibility & Usage Permissions",
                    "Both permissions are optional. Accessibility Service detects the foreground app package during active Focus Sessions to show your Focus Lock shield and protect allowed Study Slots. Usage Access reads Android's local UsageStatsManager strictly to display on-device charts."
                )
                PolicySection(
                    "4. AI Tutor & Third-Party Requests",
                    "Network traffic is triggered only when you send a prompt or web/video search query in AI Tutor. Queries go over HTTPS to either your configured AI provider (BYOK: Gemini, OpenAI, Groq, OpenRouter, Together, custom HTTPS), optional Tavily web search, or free keyless web/AI endpoints (LLM7, Pollinations, AI Horde, Google News RSS, Wikipedia, DuckDuckGo, Wikimedia, Openverse). Review the privacy policy of the AI service you choose."
                )
                PolicySection(
                    "5. Sensitive Data Safety (सुरक्षा चेतावनी)",
                    "Never share passwords, OTPs, bank/UPI details, Aadhaar/PAN, or private personal data in AI chats. AI answers can be wrong — always verify critical facts."
                )
                PolicySection(
                    "6. Data Deletion",
                    "You can delete chats, clear saved API keys, or clear session history anytime inside the app. Uninstalling or clearing app storage permanently removes all local data."
                )
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text("Close · बंद करें", color = FocusPalette.Cyan, fontWeight = FontWeight.Bold)
            }
        }
    )
}

@Composable
private fun PolicySection(heading: String, body: String) {
    Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
        Text(heading, color = FocusPalette.TextPrimary, fontSize = 12.5.sp, fontWeight = FontWeight.Bold)
        Text(body, color = FocusPalette.TextSecondary, fontSize = 11.5.sp, lineHeight = 16.5.sp)
    }
}

/**
 * Step 2 of 2 (App Launch Onboarding) — Shown immediately after the user accepts the Privacy
 * Policy screen. Requests:
 * 1. **Display over other apps** (`SYSTEM_ALERT_WINDOW`) for the live Focus Timer lock overlay.
 * 2. **Accessibility Service** (`AppBlockerService`) for blocking distracting apps during focus.
 *
 * Refreshes live permission states whenever the user returns from Android Settings (`ON_RESUME`)
 * and via a lightweight background poll while visible. Includes an Android 13+ sideload
 * Restricted Settings hint and a subtle skip option so no user is ever locked out.
 */
@Composable
fun AppPermissionsOnboardingScreen(
    onContinue: () -> Unit,
    onSkipForNow: () -> Unit,
    onExitApp: () -> Unit = {}
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current

    var hasOverlay by remember { mutableStateOf(AccessibilityHelper.hasOverlayPermission(context)) }
    var hasAccessibility by remember { mutableStateOf(AccessibilityHelper.isEnabled(context)) }

    fun refreshPermissions() {
        hasOverlay = AccessibilityHelper.hasOverlayPermission(context)
        hasAccessibility = AccessibilityHelper.isEnabled(context)
    }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                refreshPermissions()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    LaunchedEffect(Unit) {
        while (true) {
            delay(800L)
            refreshPermissions()
        }
    }

    BackHandler { onExitApp() }

    val grantedCount = (if (hasOverlay) 1 else 0) + (if (hasAccessibility) 1 else 0)
    val allGranted = hasOverlay && hasAccessibility
    val showRestrictedHint = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU
    val headerAccent = when {
        allGranted -> FocusPalette.Emerald
        grantedCount == 1 -> FocusPalette.Amber
        else -> FocusPalette.Cyan
    }

    Surface(
        modifier = Modifier.fillMaxSize(),
        color = FocusPalette.Bg
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.radialGradient(
                        colors = listOf(
                            headerAccent.copy(alpha = 0.16f),
                            FocusPalette.Violet.copy(alpha = 0.07f),
                            FocusPalette.Bg
                        ),
                        center = Offset(520f, 180f),
                        radius = 1050f
                    )
                )
                .statusBarsPadding()
                .navigationBarsPadding()
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 20.dp, vertical = 16.dp),
                verticalArrangement = Arrangement.SpaceBetween
            ) {
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(13.dp)
                ) {
                    OnboardingStepIndicator(
                        currentStep = 2,
                        totalSteps = 2,
                        accent = headerAccent
                    )

                    Spacer(Modifier.height(2.dp))

                    // Top emblem & editorial heading
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(76.dp)
                                .background(
                                    Brush.radialGradient(
                                        listOf(
                                            headerAccent.copy(alpha = 0.30f),
                                            Color.Transparent
                                        )
                                    ),
                                    CircleShape
                                ),
                            contentAlignment = Alignment.Center
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(60.dp)
                                    .background(
                                        Brush.linearGradient(
                                            if (allGranted) {
                                                listOf(FocusPalette.Emerald, FocusPalette.Cyan)
                                            } else {
                                                listOf(FocusPalette.Cyan, FocusPalette.Violet)
                                            }
                                        ),
                                        RoundedCornerShape(19.dp)
                                    )
                                    .border(
                                        1.dp,
                                        Color.White.copy(alpha = 0.32f),
                                        RoundedCornerShape(19.dp)
                                    ),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = if (allGranted) Icons.Default.VerifiedUser else Icons.Default.Shield,
                                    contentDescription = null,
                                    tint = Color.White,
                                    modifier = Modifier.size(30.dp)
                                )
                            }
                        }

                        StatusBadgePill(
                            label = when {
                                allGranted -> "2 / 2 PERMISSIONS READY"
                                grantedCount == 1 -> "1 / 2 GRANTED · 1 REMAINING"
                                else -> "0 / 2 · REQUIRED FOR APP LOCK"
                            },
                            dotColor = headerAccent,
                            borderColor = headerAccent.copy(alpha = 0.48f),
                            textColor = headerAccent
                        )

                        Text(
                            text = if (allGranted) "You're All Set!" else "Required Permissions",
                            color = FocusPalette.TextPrimary,
                            fontSize = 23.sp,
                            fontWeight = FontWeight.ExtraBold,
                            letterSpacing = (-0.4).sp,
                            textAlign = TextAlign.Center
                        )
                        Text(
                            text = if (allGranted) {
                                "दोनों परमिशन चालू हो गई हैं · आप ऐप शुरू कर सकते हैं"
                            } else {
                                "ऐप शुरू करने से पहले ये 2 परमिशन चालू करें"
                            },
                            color = headerAccent,
                            fontSize = 12.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            textAlign = TextAlign.Center
                        )
                        Text(
                            text = "To lock distracting apps reliably during Focus sessions, please allow Display Over Other Apps and Accessibility Service below.",
                            color = FocusPalette.TextSecondary,
                            fontSize = 12.sp,
                            lineHeight = 17.sp,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.padding(horizontal = 4.dp)
                        )
                    }

                    // Permission 1: Display Over Other Apps
                    PermissionOnboardingCard(
                        stepNumber = "1",
                        icon = Icons.Default.Layers,
                        accent = FocusPalette.Cyan,
                        titleEn = "Display Over Other Apps",
                        titleHi = "अन्य ऐप्स के ऊपर दिखाएँ (Overlay)",
                        bodyEn = "Keeps the live Focus Timer lock screen above Home, Back & Recents while a focus session is running so distracting apps cannot bypass your timer.",
                        bodyHi = "फ़ोकस सेशन के दौरान टाइमर स्क्रीन को Home, Back और दूसरे ऐप्स के ऊपर लॉक रखने के लिए ज़रूरी है।",
                        buttonLabel = "Allow Display Over Other Apps",
                        isGranted = hasOverlay,
                        onGrantClick = { AccessibilityHelper.openOverlaySettings(context) }
                    )

                    // Permission 2: Accessibility Service
                    PermissionOnboardingCard(
                        stepNumber = "2",
                        icon = Icons.Default.AccessibilityNew,
                        accent = FocusPalette.Violet,
                        titleEn = "Accessibility Service",
                        titleHi = "एक्सेसिबिलिटी सर्विस (App Shield)",
                        bodyEn = "Automatically blocks distracting apps during active Focus sessions and detects when you leave an allowed study slot. It NEVER reads passwords, PINs, OTPs, or private messages — 100% on-device.",
                        bodyHi = "फ़ोकस सेशन में डिस्ट्रैक्टिंग ऐप्स को अपने-आप ब्लॉक करने के लिए ज़रूरी है। यह पासवर्ड, OTP या प्राइवेट मैसेज कभी नहीं पढ़ता — सारा डेटा फ़ोन पर ही रहता है।",
                        buttonLabel = "Enable Accessibility Service",
                        isGranted = hasAccessibility,
                        onGrantClick = { AccessibilityHelper.openSettings(context) },
                        extraFooter = if (!hasAccessibility && showRestrictedHint) {
                            {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(12.dp))
                                        .background(FocusPalette.Amber.copy(alpha = 0.10f))
                                        .border(
                                            1.dp,
                                            FocusPalette.Amber.copy(alpha = 0.36f),
                                            RoundedCornerShape(12.dp)
                                        )
                                        .padding(horizontal = 10.dp, vertical = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Info,
                                        contentDescription = null,
                                        tint = FocusPalette.Amber,
                                        modifier = Modifier.size(16.dp)
                                    )
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = "Android 13+ tip: Toggle greyed out?",
                                            color = FocusPalette.Amber,
                                            fontSize = 11.sp,
                                            fontWeight = FontWeight.Bold
                                        )
                                        Text(
                                            text = "Tap App Info → ⋮ (3 dots) → Allow restricted settings, then enable Accessibility.",
                                            color = FocusPalette.TextSecondary,
                                            fontSize = 10.5.sp,
                                            lineHeight = 14.5.sp
                                        )
                                    }
                                    Text(
                                        text = "App Info",
                                        color = FocusPalette.Amber,
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.ExtraBold,
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(8.dp))
                                            .background(FocusPalette.Amber.copy(alpha = 0.16f))
                                            .clickable { AccessibilityHelper.openAppInfoSettings(context) }
                                            .padding(horizontal = 8.dp, vertical = 5.dp)
                                    )
                                }
                            }
                        } else {
                            null
                        }
                    )

                    // On-device privacy reassurance bar
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .background(FocusPalette.Surface.copy(alpha = 0.85f))
                            .border(1.dp, FocusPalette.Border, RoundedCornerShape(14.dp))
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(9.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Lock,
                            contentDescription = null,
                            tint = FocusPalette.Emerald,
                            modifier = Modifier.size(16.dp)
                        )
                        Text(
                            text = "Strict local-only permissions · You can revoke either permission anytime in Android Settings.\nआप जब चाहें फोन की Settings से इन्हें बंद कर सकते हैं।",
                            color = FocusPalette.TextMuted,
                            fontSize = 11.sp,
                            lineHeight = 15.5.sp
                        )
                    }

                    Spacer(Modifier.height(4.dp))
                }

                // Bottom pinned CTA area
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    val primaryBg = when {
                        allGranted -> FocusPalette.Emerald
                        !hasOverlay -> FocusPalette.Coral
                        else -> FocusPalette.Ink
                    }
                    val primaryFg = if (allGranted || (!allGranted && hasOverlay && !hasAccessibility)) {
                        Color.White
                    } else {
                        FocusPalette.Ink
                    }

                    Button(
                        onClick = {
                            when {
                                allGranted -> onContinue()
                                !hasOverlay -> AccessibilityHelper.openOverlaySettings(context)
                                else -> AccessibilityHelper.openSettings(context)
                            }
                        },
                        shape = RoundedCornerShape(16.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = primaryBg,
                            contentColor = primaryFg
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(52.dp)
                    ) {
                        Icon(
                            imageVector = if (allGranted) Icons.AutoMirrored.Filled.ArrowForward else Icons.Default.OpenInNew,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = when {
                                allGranted -> "Continue to App · ऐप खोलें"
                                !hasOverlay -> "Allow Display Over Other Apps (1/2)"
                                else -> "Enable Accessibility Service (2/2)"
                            },
                            fontSize = 13.5.sp,
                            fontWeight = FontWeight.ExtraBold
                        )
                    }

                    if (!allGranted) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            TextButton(
                                onClick = {
                                    refreshPermissions()
                                    val nowOverlay = AccessibilityHelper.hasOverlayPermission(context)
                                    val nowAcc = AccessibilityHelper.isEnabled(context)
                                    val msg = when {
                                        nowOverlay && nowAcc -> "Both permissions are now enabled!"
                                        nowOverlay -> "Overlay allowed ✓ · Please enable Accessibility."
                                        nowAcc -> "Accessibility allowed ✓ · Please allow Overlay."
                                        else -> "Permissions not enabled yet."
                                    }
                                    Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
                                },
                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Refresh,
                                    contentDescription = null,
                                    tint = FocusPalette.Cyan,
                                    modifier = Modifier.size(15.dp)
                                )
                                Spacer(Modifier.width(5.dp))
                                Text(
                                    text = "Refresh Status",
                                    color = FocusPalette.Cyan,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.SemiBold
                                )
                            }

                            TextButton(
                                onClick = onSkipForNow,
                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp)
                            ) {
                                Text(
                                    text = "Skip for now · बाद में",
                                    color = FocusPalette.TextMuted,
                                    fontSize = 12.sp,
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
private fun PermissionOnboardingCard(
    stepNumber: String,
    icon: ImageVector,
    accent: Color,
    titleEn: String,
    titleHi: String,
    bodyEn: String,
    bodyHi: String,
    buttonLabel: String,
    isGranted: Boolean,
    onGrantClick: () -> Unit,
    extraFooter: (@Composable () -> Unit)? = null
) {
    val cardAccent = if (isGranted) FocusPalette.Emerald else accent
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(20.dp))
            .background(
                Brush.linearGradient(
                    listOf(
                        cardAccent.copy(alpha = if (isGranted) 0.16f else 0.13f),
                        FocusPalette.Surface
                    )
                )
            )
            .border(
                width = if (isGranted) 1.5.dp else 1.dp,
                brush = FocusPalette.glassBorder(
                    accent = cardAccent,
                    topAlpha = if (isGranted) 0.65f else 0.50f,
                    bottomAlpha = 0.12f
                ),
                shape = RoundedCornerShape(20.dp)
            )
            .padding(15.dp)
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(9.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .background(cardAccent.copy(alpha = 0.22f), RoundedCornerShape(12.dp))
                        .border(1.dp, cardAccent.copy(alpha = 0.48f), RoundedCornerShape(12.dp)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = if (isGranted) Icons.Default.CheckCircle else icon,
                        contentDescription = null,
                        tint = cardAccent,
                        modifier = Modifier.size(21.dp)
                    )
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "$stepNumber. $titleEn",
                        color = FocusPalette.TextPrimary,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.ExtraBold
                    )
                    Text(
                        text = titleHi,
                        color = cardAccent,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                }
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(99.dp))
                        .background(cardAccent.copy(alpha = 0.16f))
                        .border(1.dp, cardAccent.copy(alpha = 0.45f), RoundedCornerShape(99.dp))
                        .padding(horizontal = 9.dp, vertical = 4.dp)
                ) {
                    Text(
                        text = if (isGranted) "ALLOWED ✓" else "REQUIRED",
                        color = cardAccent,
                        fontSize = 9.5.sp,
                        fontWeight = FontWeight.ExtraBold,
                        letterSpacing = 0.5.sp
                    )
                }
            }

            Text(
                text = bodyEn,
                color = FocusPalette.TextPrimary.copy(alpha = 0.92f),
                fontSize = 11.8.sp,
                lineHeight = 16.5.sp
            )
            HorizontalDivider(color = FocusPalette.Border.copy(alpha = 0.48f))
            Text(
                text = bodyHi,
                color = FocusPalette.TextSecondary,
                fontSize = 11.8.sp,
                lineHeight = 17.sp
            )

            if (!isGranted) {
                OutlinedButton(
                    onClick = onGrantClick,
                    shape = RoundedCornerShape(99.dp),
                    border = BorderStroke(1.dp, accent.copy(alpha = 0.65f)),
                    colors = ButtonDefaults.outlinedButtonColors(
                        containerColor = accent.copy(alpha = 0.12f),
                        contentColor = FocusPalette.TextPrimary
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(42.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.OpenInNew,
                        contentDescription = null,
                        tint = accent,
                        modifier = Modifier.size(15.dp)
                    )
                    Spacer(Modifier.width(7.dp))
                    Text(
                        text = buttonLabel,
                        fontSize = 12.5.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }

            extraFooter?.invoke()
        }
    }
}

/**
 * Step 1 of 2 — First-time bilingual (Hindi + English) safety & privacy notice shown once when a
 * user opens the AI Tutor tab for the very first time after installing the APK.
 * Closing this screen smoothly opens Step 2 ([AiTutorApiRecommendationScreen]).
 */
@Composable
fun AiTutorFirstLaunchNoticeScreen(
    accent: Color,
    onContinue: () -> Unit,
    onConnectApiKey: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(vertical = 4.dp),
        verticalArrangement = Arrangement.SpaceBetween
    ) {
        Column(
            modifier = Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            OnboardingStepIndicator(currentStep = 1, totalSteps = 2, accent = accent)

            // Hero notice header with specular glass border
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(24.dp))
                    .background(
                        Brush.linearGradient(
                            listOf(
                                accent.copy(alpha = 0.28f),
                                FocusPalette.Cyan.copy(alpha = 0.10f),
                                FocusPalette.Surface
                            )
                        )
                    )
                    .border(
                        width = 1.dp,
                        brush = FocusPalette.glassBorder(accent = accent, topAlpha = 0.62f, bottomAlpha = 0.12f),
                        shape = RoundedCornerShape(24.dp)
                    )
                    .padding(18.dp)
            ) {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(56.dp)
                            .background(
                                Brush.linearGradient(listOf(accent, FocusPalette.CyanDeep)),
                                CircleShape
                            )
                            .border(1.dp, Color.White.copy(alpha = 0.30f), CircleShape),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Default.Security,
                            contentDescription = null,
                            tint = Color.White,
                            modifier = Modifier.size(27.dp)
                        )
                    }
                    Text(
                        text = "AI Tutor Privacy & Notice",
                        color = FocusPalette.TextPrimary,
                        fontSize = 20.sp,
                        fontWeight = FontWeight.ExtraBold,
                        letterSpacing = (-0.3).sp,
                        textAlign = TextAlign.Center
                    )
                    Text(
                        text = "AI Tutor शुरू करने से पहले ज़रूरी जानकारी",
                        color = FocusPalette.Cyan,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                        textAlign = TextAlign.Center
                    )
                }
            }

            // Card 1: API Key for reading Images & PDFs
            ConsentInfoCard(
                icon = Icons.Default.Key,
                accent = FocusPalette.Cyan,
                titleEn = "Image & PDF Reading · इमेज और PDF के लिए API Key",
                bodyEn = "Connect a free or personal API key in Settings to accurately read and analyze photos/images and PDF documents. Regular text chat and Google web search work free right away.",
                bodyHi = "इमेज (फ़ोटो) या PDF को बेहतर तरीके से पढ़ने और समझने के लिए कृपया API Key कनेक्ट करें। सामान्य टेक्स्ट बातचीत और वेब सर्च बिना API key के भी काम करता है।"
            )

            // Card 2: Chatbot accuracy & re-verification
            ConsentInfoCard(
                icon = Icons.Default.Info,
                accent = FocusPalette.Amber,
                titleEn = "Verify AI Answers · जवाब को दोबारा जाँचें (Re-verify)",
                bodyEn = "This is an AI chatbot, so its answers can sometimes be wrong or incomplete. Please always re-verify important facts, formulas, exam answers, or decisions.",
                bodyHi = "यह एक AI चैटबॉट है, इसलिए इसका जवाब कभी-कभी गलत हो सकता है। कृपया ज़रूरी जानकारी, फ़ॉर्मूले या परीक्षा के उत्तर को दोबारा ज़रूर जाँचें (re-verify करें)।"
            )

            // Card 3: Do NOT share passwords or sensitive data
            ConsentInfoCard(
                icon = Icons.Default.Warning,
                accent = FocusPalette.Rose,
                titleEn = "Never Share Sensitive Data · निजी जानकारी न भेजें",
                bodyEn = "Do NOT share your passwords, OTPs, bank/UPI details, Aadhaar/PAN, private photos, or any sensitive personal data with AI — sharing them can be risky.",
                bodyHi = "अपने पासवर्ड, OTP, बैंक/UPI डिटेल, आधार/पैन या कोई भी संवेदनशील (sensitive) निजी डेटा AI को बिल्कुल शेयर न करें — यह जोखिम भरा (risky) हो सकता है।"
            )
        }

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Button(
                onClick = onContinue,
                shape = RoundedCornerShape(16.dp),
                colors = ButtonDefaults.buttonColors(containerColor = accent),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(51.dp)
            ) {
                Text(
                    text = "I Understand, Next · समझ गया, आगे बढ़ें",
                    fontSize = 13.5.sp,
                    fontWeight = FontWeight.ExtraBold
                )
                Spacer(Modifier.width(7.dp))
                Icon(Icons.AutoMirrored.Filled.ArrowForward, contentDescription = null, modifier = Modifier.size(18.dp))
            }

            OutlinedButton(
                onClick = onConnectApiKey,
                shape = RoundedCornerShape(14.dp),
                border = BorderStroke(1.dp, FocusPalette.Cyan.copy(alpha = 0.55f)),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(44.dp)
            ) {
                Icon(Icons.Default.Key, contentDescription = null, tint = FocusPalette.Cyan, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(7.dp))
                Text(
                    text = "See Suggested API Keys · API Key सुझाव देखें",
                    color = FocusPalette.Cyan,
                    fontSize = 12.5.sp,
                    fontWeight = FontWeight.Bold
                )
            }
        }
    }
}

/**
 * Step 2 of 2 — Bilingual (Hindi + English) API Key recommendation screen displayed immediately
 * after closing [AiTutorFirstLaunchNoticeScreen]. Recommends Groq, OpenRouter, and Google Gemini
 * API keys for accurate & fast answers, and clearly warns that running without an API key may
 * occasionally produce no reply or strange / inaccurate responses.
 */
@Composable
fun AiTutorApiRecommendationScreen(
    accent: Color,
    onOpenKeyWebsite: (String) -> Unit,
    onAddKeyInSettings: () -> Unit,
    onContinueWithoutKey: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(vertical = 4.dp),
        verticalArrangement = Arrangement.SpaceBetween
    ) {
        Column(
            modifier = Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            OnboardingStepIndicator(currentStep = 2, totalSteps = 2, accent = FocusPalette.Cyan)

            // Hero header card
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(24.dp))
                    .background(
                        Brush.linearGradient(
                            listOf(
                                FocusPalette.Cyan.copy(alpha = 0.24f),
                                accent.copy(alpha = 0.16f),
                                FocusPalette.Surface
                            )
                        )
                    )
                    .border(
                        width = 1.dp,
                        brush = FocusPalette.glassBorder(accent = FocusPalette.Cyan, topAlpha = 0.62f, bottomAlpha = 0.12f),
                        shape = RoundedCornerShape(24.dp)
                    )
                    .padding(18.dp)
            ) {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(56.dp)
                            .background(
                                Brush.linearGradient(listOf(FocusPalette.Cyan, FocusPalette.Emerald)),
                                CircleShape
                            )
                            .border(1.dp, Color.White.copy(alpha = 0.30f), CircleShape),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Default.Key,
                            contentDescription = null,
                            tint = Color.White,
                            modifier = Modifier.size(27.dp)
                        )
                    }
                    Text(
                        text = "Use an API Key for Best Answers",
                        color = FocusPalette.TextPrimary,
                        fontSize = 19.sp,
                        fontWeight = FontWeight.ExtraBold,
                        letterSpacing = (-0.3).sp,
                        textAlign = TextAlign.Center
                    )
                    Text(
                        text = "सही और अच्छे जवाब के लिए API Key का इस्तेमाल करें",
                        color = FocusPalette.Cyan,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                        textAlign = TextAlign.Center
                    )
                    Text(
                        text = "Connect any one free personal API key below for fast, accurate, high-quality answers, image reading, and PDF analysis.\nसही, तेज़ और बढ़िया जवाब (तथा फ़ोटो व PDF पढ़ने) के लिए नीचे दी गई किसी भी एक फ्री API Key का इस्तेमाल करें।",
                        color = FocusPalette.TextSecondary,
                        fontSize = 11.5.sp,
                        lineHeight = 16.5.sp,
                        textAlign = TextAlign.Center
                    )
                }
            }

            // Section title: Suggested API Keys
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 2.dp, vertical = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = "SUGGESTED API KEYS · सुझाई गई API KEYS",
                    color = FocusPalette.Cyan,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.ExtraBold,
                    letterSpacing = 0.9.sp
                )
                StatusBadgePill(
                    label = "Free Tier",
                    dotColor = FocusPalette.Emerald,
                    textColor = FocusPalette.Emerald
                )
            }

            // 1. Groq
            SuggestedApiProviderCard(
                rank = "1",
                name = "Groq",
                badge = "FASTEST FREE",
                accent = FocusPalette.Emerald,
                icon = Icons.Default.Bolt,
                descEn = "Super-fast replies with generous free tier (Llama, Qwen & more). Great for instant doubts.",
                descHi = "सबसे तेज़ जवाब और बढ़िया फ्री लिमिट — तुरंत सवालों और चैट के लिए बेहतरीन।",
                onGetKey = { onOpenKeyWebsite("https://console.groq.com/keys") }
            )

            // 2. OpenRouter
            SuggestedApiProviderCard(
                rank = "2",
                name = "OpenRouter",
                badge = "100+ MODELS",
                accent = FocusPalette.Violet,
                icon = Icons.Default.Hub,
                descEn = "One key gives access to dozens of free & flagship AI models (DeepSeek, Llama, Gemma, etc.).",
                descHi = "सिर्फ एक API Key से कई फ्री और टॉप AI मॉडल्स चलाने का आसान विकल्प।",
                onGetKey = { onOpenKeyWebsite("https://openrouter.ai/settings/keys") }
            )

            // 3. Google Gemini
            SuggestedApiProviderCard(
                rank = "3",
                name = "Google Gemini",
                badge = "STUDY · VISION",
                accent = FocusPalette.Blue,
                icon = Icons.Default.AutoAwesome,
                descEn = "Best for study explanations, reading photos/handwritten questions, diagrams, and PDFs.",
                descHi = "पढ़ाई, फ़ोटो/इमेज से सवाल हल करने और PDF समझने के लिए सबसे बढ़िया।",
                onGetKey = { onOpenKeyWebsite("https://aistudio.google.com/apikey") }
            )

            // Honest Warning Card: Without an API Key
            ConsentInfoCard(
                icon = Icons.Default.Warning,
                accent = FocusPalette.Amber,
                titleEn = "Without an API Key · बिना API Key के सावधानी",
                bodyEn = "Without an API key, the app uses free public servers that can be busy or rate-limited — you may sometimes get NO reply, slow replies, or strange / inaccurate answers.",
                bodyHi = "बिना API Key के फ्री पब्लिक सर्वर व्यस्त हो सकते हैं — इसलिए हो सकता है आपको कभी जवाब न मिले, देर से मिले, या कभी-कभी अजीब / गलत जवाब मिल जाए।"
            )

            Spacer(Modifier.height(2.dp))
        }

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Button(
                onClick = onAddKeyInSettings,
                shape = RoundedCornerShape(16.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = FocusPalette.Coral,
                    contentColor = FocusPalette.Ink
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(51.dp)
            ) {
                Icon(Icons.Default.Key, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text(
                    text = "Add API Key in Settings · API Key लगाएँ",
                    fontSize = 13.5.sp,
                    fontWeight = FontWeight.ExtraBold
                )
            }

            OutlinedButton(
                onClick = onContinueWithoutKey,
                shape = RoundedCornerShape(14.dp),
                border = BorderStroke(1.dp, FocusPalette.BorderStrong),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(44.dp)
            ) {
                Text(
                    text = "Continue Without Key · बिना Key के आगे बढ़ें",
                    color = FocusPalette.TextSecondary,
                    fontSize = 12.5.sp,
                    fontWeight = FontWeight.SemiBold
                )
            }
        }
    }
}

@Composable
private fun SuggestedApiProviderCard(
    rank: String,
    name: String,
    badge: String,
    accent: Color,
    icon: ImageVector,
    descEn: String,
    descHi: String,
    onGetKey: () -> Unit
) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .background(
                Brush.linearGradient(
                    listOf(accent.copy(alpha = 0.14f), FocusPalette.Surface)
                )
            )
            .border(
                width = 1.dp,
                brush = FocusPalette.glassBorder(accent = accent, topAlpha = 0.50f, bottomAlpha = 0.10f),
                shape = RoundedCornerShape(18.dp)
            )
            .padding(14.dp)
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(38.dp)
                        .background(accent.copy(alpha = 0.22f), RoundedCornerShape(12.dp))
                        .border(1.dp, accent.copy(alpha = 0.55f), RoundedCornerShape(12.dp)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(icon, contentDescription = null, tint = accent, modifier = Modifier.size(20.dp))
                }
                Column(modifier = Modifier.weight(1f)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = "$rank. $name",
                            color = FocusPalette.TextPrimary,
                            fontSize = 14.5.sp,
                            fontWeight = FontWeight.ExtraBold
                        )
                        Surface(
                            color = accent.copy(alpha = 0.18f),
                            shape = RoundedCornerShape(99.dp),
                            border = BorderStroke(1.dp, accent.copy(alpha = 0.45f))
                        ) {
                            Text(
                                text = badge,
                                color = accent,
                                fontSize = 9.sp,
                                fontWeight = FontWeight.ExtraBold,
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                            )
                        }
                    }
                }
                OutlinedButton(
                    onClick = onGetKey,
                    shape = RoundedCornerShape(10.dp),
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 5.dp),
                    border = BorderStroke(1.dp, accent.copy(alpha = 0.65f)),
                    modifier = Modifier.height(32.dp)
                ) {
                    Text("Get Key", color = accent, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                    Spacer(Modifier.width(4.dp))
                    Icon(Icons.Default.OpenInNew, contentDescription = null, tint = accent, modifier = Modifier.size(12.dp))
                }
            }
            Text(
                text = descEn,
                color = FocusPalette.TextPrimary.copy(alpha = 0.92f),
                fontSize = 11.8.sp,
                lineHeight = 16.5.sp
            )
            HorizontalDivider(color = FocusPalette.Border.copy(alpha = 0.45f))
            Text(
                text = descHi,
                color = FocusPalette.TextSecondary,
                fontSize = 11.8.sp,
                lineHeight = 16.8.sp
            )
        }
    }
}

@Composable
private fun OnboardingStepIndicator(
    currentStep: Int,
    totalSteps: Int,
    accent: Color
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        for (step in 1..totalSteps) {
            val active = step <= currentStep
            Box(
                modifier = Modifier
                    .weight(1f)
                    .height(4.dp)
                    .clip(RoundedCornerShape(99.dp))
                    .background(
                        if (active) accent else FocusPalette.Border
                    )
            )
        }
        Text(
            text = "Step $currentStep/$totalSteps",
            color = FocusPalette.TextMuted,
            fontSize = 10.5.sp,
            fontWeight = FontWeight.SemiBold
        )
    }
}

@Composable
private fun ConsentInfoCard(
    icon: ImageVector,
    accent: Color,
    titleEn: String,
    bodyEn: String,
    bodyHi: String
) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .background(
                Brush.linearGradient(
                    listOf(accent.copy(alpha = 0.12f), FocusPalette.Surface)
                )
            )
            .border(
                width = 1.dp,
                brush = FocusPalette.glassBorder(accent = accent, topAlpha = 0.48f, bottomAlpha = 0.10f),
                shape = RoundedCornerShape(18.dp)
            )
            .padding(14.dp)
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(7.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(9.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(34.dp)
                        .background(accent.copy(alpha = 0.20f), RoundedCornerShape(10.dp))
                        .border(1.dp, accent.copy(alpha = 0.42f), RoundedCornerShape(10.dp)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = icon,
                        contentDescription = null,
                        tint = accent,
                        modifier = Modifier.size(18.dp)
                    )
                }
                Text(
                    text = titleEn,
                    color = FocusPalette.TextPrimary,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.weight(1f)
                )
            }
            Text(
                text = bodyEn,
                color = FocusPalette.TextPrimary.copy(alpha = 0.92f),
                fontSize = 12.sp,
                lineHeight = 17.sp
            )
            HorizontalDivider(color = FocusPalette.Border.copy(alpha = 0.48f))
            Text(
                text = bodyHi,
                color = FocusPalette.TextSecondary,
                fontSize = 12.sp,
                lineHeight = 17.5.sp
            )
        }
    }
}
