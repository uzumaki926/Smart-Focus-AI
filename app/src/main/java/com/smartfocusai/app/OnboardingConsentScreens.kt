package com.smartfocusai.app

import android.content.SharedPreferences
import android.os.Build
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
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
import androidx.compose.runtime.mutableIntStateOf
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
     * Shows the first-launch Display Over Other Apps permission screen right after the Privacy
     * Policy gate whenever Overlay permission is missing and onboarding has not been dismissed.
     * Accessibility permission is intentionally NOT requested at startup — it is asked only when
     * the user taps Start on a Focus Timer (and auto-disables when swiped away from Recents).
     */
    fun shouldShowPermissionsOnboarding(
        prefs: SharedPreferences,
        hasOverlayPermission: Boolean,
        @Suppress("UNUSED_PARAMETER") hasAccessibilityPermission: Boolean = false
    ): Boolean {
        if (hasOverlayPermission) return false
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
                        titleEn = "3. Bring-Your-Own-Key AI Tutor & Search",
                        bodyEn = "Network requests happen only when you send a prompt or search in AI Tutor. Queries go directly over HTTPS to the AI provider whose API key YOU connect (or public web search sources). Users under 18 should use online APIs/Google Sign-In with parent/guardian consent. Never share passwords, OTPs, or sensitive personal data.",
                        bodyHi = "इंटरनेट का उपयोग तभी होता है जब आप AI Tutor में सवाल पूछते या सर्च करते हैं। सवाल सीधे उसी AI प्रदाता को HTTPS से जाते हैं जिसकी API Key आप जोड़ते हैं। 18 वर्ष से कम उम्र के उपयोगकर्ता अभिभावक की सहमति से ही ऑनलाइन सेवाएं उपयोग करें। पासवर्ड, OTP या निजी जानकारी न भेजें।"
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
                                    checkmarkColor = Color.White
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
                            contentColor = Color.White,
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
internal fun FullPrivacyPolicyDialog(
    initialTab: Int = 0,
    onDismiss: () -> Unit
) {
    var selectedTab by remember(initialTab) { mutableIntStateOf(initialTab.coerceIn(0, 3)) }
    val tabs = listOf("Privacy", "Terms", "Guide", "Permissions")

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = FocusPalette.Card,
        titleContentColor = FocusPalette.TextPrimary,
        textContentColor = FocusPalette.TextSecondary,
        title = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Column {
                    Text("Smart Focus AI · Info Center", fontWeight = FontWeight.ExtraBold, fontSize = 16.sp)
                    Text(
                        "Effective: December 5, 2026 · Local-First & API-Key-Only",
                        color = FocusPalette.Cyan,
                        fontSize = 10.5.sp
                    )
                }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    tabs.forEachIndexed { idx, label ->
                        val active = selectedTab == idx
                        Surface(
                            color = if (active) FocusPalette.Cyan.copy(alpha = 0.20f) else FocusPalette.CardSoft,
                            shape = RoundedCornerShape(99.dp),
                            border = BorderStroke(1.dp, if (active) FocusPalette.Cyan else FocusPalette.Border),
                            modifier = Modifier.clickable { selectedTab = idx }
                        ) {
                            Text(
                                text = label,
                                color = if (active) FocusPalette.Cyan else FocusPalette.TextSecondary,
                                fontSize = 11.sp,
                                fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                            )
                        }
                    }
                }
            }
        },
        text = {
            Column(
                modifier = Modifier
                    .heightIn(max = 400.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                when (selectedTab) {
                    0 -> {
                        PolicySection(
                            "1. Local-First Data Storage · डेटा आपके फ़ोन में",
                            "Focus sessions, streaks, routines, screen-time snapshots (up to 90 days / max 270 entries if Usage Access is enabled), AI Tutor chats, redacted local AI content flags, exported PDFs/slides, and ≤720p study diagrams stay privately inside your device's sandboxed storage. Cloud backups are disabled (`allowBackup=false`)."
                        )
                        PolicySection(
                            "2. Encryption & Rare OEM Keystore Fallback",
                            "All user-provided API keys and optional Google OAuth tokens are encrypted on-device with Android Keystore AES-256-GCM (`v1:`). If a rare device/OEM Keystore failure prevents encryption, the app temporarily stores a `p0:` fallback strictly inside private app storage (`MODE_PRIVATE`, blocked from cloud backup) and opportunistically re-encrypts it to AES-256-GCM once Keystore recovers."
                        )
                        PolicySection(
                            "3. Zero Ads, Zero Tracking Servers",
                            "Smart Focus AI operates no central user database, never sells personal data, includes zero advertising SDKs, and runs no first-party behavioral analytics or tracking."
                        )
                        PolicySection(
                            "4. Strictly API-Key-Only AI (BYOK)",
                            "AI requests run ONLY when you send a prompt, sync live `/models`, or generate a diagram. Your input goes directly over HTTPS to the provider YOU connect (Google Gemini, OpenRouter, Groq, Cerebras, Cloudflare Workers AI, Mistral AI, OpenAI, or your custom HTTPS endpoint) — never through hidden third-party relay servers. Free-tier providers may process data across international servers under their own terms."
                        )
                        PolicySection(
                            "5. Offline Photo OCR (ML Kit) & Study Diagrams",
                            "Bundled Google ML Kit OCR (`16.0.1`, Latin & Hindi Devanagari) extracts text strictly on-device — photos and OCR text never leave your phone. Its Firebase/CCT diagnostic telemetry backend (`CctBackendFactory`) is explicitly disabled in `AndroidManifest.xml` so zero background diagnostic pings are transmitted. 16 NCERT vector diagrams, exact math graphs & physics ray diagrams render locally. For custom AI diagrams (via Cloudflare, Hugging Face, Gemini, OpenRouter, or Pollinations), a text-free 2D image is requested and (if a Vision key is connected) a ≤512px copy is analyzed solely for accurate textbook labels."
                        )
                        PolicySection(
                            "6. Optional Web, Media Search & External Links",
                            "When you trigger web/image/video search, only your search query is sent to Tavily (if you save a Tavily key), DuckDuckGo Instant Answers / HTML, Wikipedia (EN/HI), Wikimedia Commons, Openverse, or Google News RSS. Tapping study links may open YouTube or Khan Academy externally."
                        )
                        PolicySection(
                            "7. Optional Google Sign-In & Limited Use",
                            "Signing in with Google is optional (PKCE OAuth) and requests ONLY: `openid`, `email`, `profile`, `drive.file`, and `presentations` (NO Gmail, Contacts, Photos, or Google Sheets scopes). Your email, display name, Drive quota bytes, folder ID & tokens stay encrypted locally inside `SecurePrefs`. Smart Focus AI's use and transfer of information received from Google APIs strictly adheres to the Google API Services User Data Policy & Google Workspace API User Data Policy, including the Limited Use requirements. Google data is NEVER sold or used to train generalized AI/ML models."
                        )
                        PolicySection(
                            "8. Installed Apps Inventory (Local Only)",
                            "To build Focus allowlists and screen-time summaries, the app queries launchable app package names/icons (`ACTION_MAIN` / `CATEGORY_LAUNCHER` via `<queries>`). This list stays strictly in local memory/storage and is NEVER transmitted off your device."
                        )
                        PolicySection(
                            "9. Data Retention & Manual Backups",
                            "• Usage reports: auto-pruned after 90 days (max 270 entries).\n• Temp camera captures: auto-cleaned after ~2 hours.\n• Chats, diagrams, routines & keys: kept until you delete them or uninstall.\n• Manual JSON backup (`Export JSON`): excludes all API keys & OAuth tokens, but saved chat/routine text is NOT encrypted — keep exported files safe."
                        )
                        PolicySection(
                            "10. Children & Privacy Rights (India DPDP 2023/2025, GDPR, CCPA)",
                            "Under India's DPDP Act 2023 & Rules 2025, a child is anyone under 18 (under 13 for US COPPA). Users under 18 should use optional third-party AI API keys or Google Sign-In only with parent/guardian consent. We run zero behavioral tracking, profiling, or targeted ads. You have the right to access, correct, export, erase data, nominate a representative (DPDP), or complain to the Data Protection Board of India (or your EU/UK/CA regulator)."
                        )
                        PolicySection(
                            "11. Data Deletion & Reporting AI Content · डेटा डिलीट करें",
                            "Delete individual chats, disconnect Google, clear API keys, or tap 'Delete All Local Data' in AI Tutor → Settings to erase every local preference, file, alarm & Keystore key in one step. Tap ⋮ → 'Report / Flag AI reply' on any AI message to flag/remove inaccurate or unsafe output locally without leaving the app."
                        )
                        PolicySection(
                            "12. Publisher / Contact Notice",
                            "Open-source project (no central developer server). Official developer entity name, privacy email, and Grievance Officer contact details will be published prior to any Google Play Store listing."
                        )
                    }
                    1 -> {
                        PolicySection(
                            "1. Study-Focused Usage Guidelines",
                            "Smart Focus AI is built for students and focused learners. Diagram generation strictly enforces a Study-Only filter (≤720p flat 2D textbook style) — non-academic prompts such as wallpapers, anime, cars, logos, or celebrities are blocked to protect your free API quota."
                        )
                        PolicySection(
                            "2. Verify AI Answers · जवाब दोबारा जाँचें",
                            "AI models can occasionally make factual, mathematical, or labeling mistakes. Always cross-check formulas, definitions, diagrams, and exam answers against NCERT or official textbooks. Nothing produced by AI Tutor constitutes medical, legal, financial, or emergency advice."
                        )
                        PolicySection(
                            "3. In-App AI Content Reporting",
                            "Every AI Tutor reply includes an in-app ⋮ → 'Report / Flag AI reply' button so you can flag inaccurate, offensive, or inappropriate text/diagrams and immediately remove them from your chat."
                        )
                        PolicySection(
                            "4. Never Share Sensitive Data (सुरक्षा चेतावनी)",
                            "Do NOT send passwords, OTPs, bank/UPI details, Aadhaar/PAN, or private personal photos in AI chats. Free-tier third-party API providers may log or review prompts under their own privacy policies."
                        )
                        PolicySection(
                            "5. Third-Party API Terms & Free Quotas",
                            "Your API keys, rate limits, and billing (if any) are governed by the respective provider (Google, OpenRouter, Groq, Cerebras, Cloudflare, Mistral, OpenAI, Hugging Face, Pollinations, Tavily). Open-source app provided as-is under the MIT License."
                        )
                    }
                    2 -> {
                        PolicySection(
                            "1. Quick API Key Setup (Free Tier)",
                            "Open AI Tutor → ⚙️ Settings and connect ANY free key:\n• Gemini (aistudio.google.com/apikey): 4-hydrogen, 3.8-flash, 3.6-flash, 3.5-flash-lite\n• OpenRouter (openrouter.ai): Nemotron 3.5 Super VL, Gemma 4, Flint v1.1 (:free)\n• Groq (console.groq.com): Llama 3.3 70B, Qwen 3.8 27B Vision, GPT-OSS 120B\n• Cloudflare (dash.cloudflare.com): 10K free Neurons/day + 2D Study Diagrams\n• Cerebras (cloud.cerebras.ai): GPT-OSS 120B & Qwen 3.8 27B Vision\n• Mistral (console.mistral.ai): Small 4, Large 4, Medium & Ministral aliases"
                        )
                        PolicySection(
                            "2. Auto-Select vs Manual Models",
                            "★ Auto (Best Free) stays ON by default to automatically choose the best active model for Chat, HD Photo, Long PDFs, or Deep Reasoning — and skips retired models automatically. Scroll the chips right underneath to pick any model manually, or tap ↻ Sync live to pull the freshest active models."
                        )
                        PolicySection(
                            "3. Zero-Typo Diagrams & Math Graphs",
                            "• 16 instant NCERT vector diagrams (Stomata, Plant/Animal Cell, Heart, Neuron, Nephron, dynamic Bohr Atom Z=1..20, Photosynthesis, Water Cycle, Flower, Circuit, Respiratory, Digestive, DNA, Earth Layers, Solar System) render in 720×520 with 0% spelling mistakes using ANY connected API key.\n• Type equations like 'graph y = x^2 - 4' for exact axes, grid & numbers only.\n• Type optics prompts like 'concave mirror beyond C' for exact ray diagrams."
                        )
                        PolicySection(
                            "4. HD Photo Reading, PDFs & Exports",
                            "Attach textbook photos (auto EXIF-rotated, with offline English/Hindi OCR fallback) or PDF/DOCX/TXT/CSV files. Ask 'create PDF' or 'make slides' to export study notes directly on your device."
                        )
                    }
                    else -> {
                        PolicySection(
                            "• Accessibility Service (On-Demand + Auto-Off)",
                            "NOT requested at app launch — asked ONLY when you tap Start on a Focus Timer. Configured with `typeWindowStateChanged | typeWindowsChanged` and `canRetrieveWindowContent = false`: checks ONLY the active foreground package name (zero keylogging, zero password or text reading). Automatically turns itself OFF (`disableSelf()`) when you swipe Smart Focus AI from Recents. Android 13+ sideload tip: App Info → ⋮ → Allow restricted settings."
                        )
                        PolicySection(
                            "• Display Over Other Apps (SYSTEM_ALERT_WINDOW)",
                            "Shows your calm Focus Lock Shield screen (or floating return capsule for allowed study apps) while a focus timer is actively running. Paused timers immediately hide all overlays. Never captures screenshots."
                        )
                        PolicySection(
                            "• Usage Access (PACKAGE_USAGE_STATS · Optional)",
                            "Reads Android's local `UsageStatsManager` for TWO on-device features: (1) accurate Daily/Weekly/Monthly screen-time charts (auto-pruned at 90 days), and (2) an active Focus Timer fallback watchdog if the Accessibility Service is temporarily paused/unavailable. Never uploaded."
                        )
                        PolicySection(
                            "• Notifications & Exact Alarms",
                            "`POST_NOTIFICATIONS` & `SCHEDULE_EXACT_ALARM` display the active focus countdown notification, session completion alert, and optional daily/per-task Routine reminders."
                        )
                        PolicySection(
                            "• Background Lifecycle Helpers",
                            "`FOREGROUND_SERVICE_SPECIAL_USE` keeps your countdown active; `RECEIVE_BOOT_COMPLETED` restores saved routine alarms & reconciles expired timers after reboot; `REORDER_TASKS` brings the focus timer back smoothly; `ACTION_SEND` lets you share images/text directly into AI Tutor."
                        )
                        PolicySection(
                            "• Camera & Microphone (NOT Declared in Manifest)",
                            "Smart Focus AI does NOT request `CAMERA` or `RECORD_AUDIO` permissions directly. Photos, gallery images, and voice dictation use Android's standard system intents/pickers only when you explicitly tap those buttons."
                        )
                        PolicySection(
                            "• Safe Apps Always Allowed",
                            "Home screen, keyboard, Phone, SMS, Contacts, Emergency (112), and Android Settings are NEVER blocked."
                        )
                    }
                }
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

    fun refreshPermissions() {
        hasOverlay = AccessibilityHelper.hasOverlayPermission(context)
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

    val allGranted = hasOverlay
    val headerAccent = if (allGranted) FocusPalette.Emerald else FocusPalette.Cyan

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
                            label = if (allGranted) "OVERLAY PERMISSION READY" else "OPTIONAL · SCREEN LOCK OVERLAY",
                            dotColor = headerAccent,
                            borderColor = headerAccent.copy(alpha = 0.48f),
                            textColor = headerAccent
                        )

                        Text(
                            text = if (allGranted) "You're All Set!" else "Display Over Other Apps",
                            color = FocusPalette.TextPrimary,
                            fontSize = 23.sp,
                            fontWeight = FontWeight.ExtraBold,
                            letterSpacing = (-0.4).sp,
                            textAlign = TextAlign.Center
                        )
                        Text(
                            text = if (allGranted) {
                                "परमिशन चालू हो गई है · आप ऐप शुरू कर सकते हैं"
                            } else {
                                "फ़ोकस लॉक के लिए Display Over Other Apps चालू करें"
                            },
                            color = headerAccent,
                            fontSize = 12.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            textAlign = TextAlign.Center
                        )
                        Text(
                            text = "Allow Display Over Other Apps once. Accessibility permission is NOT asked here — it is only requested when you tap Start on a Focus Timer, and turns OFF automatically when you swipe the app from Recents.",
                            color = FocusPalette.TextSecondary,
                            fontSize = 12.sp,
                            lineHeight = 17.sp,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.padding(horizontal = 4.dp)
                        )
                    }

                    // Permission 1: Display Over Other Apps (Accessibility is asked only on Timer Start!)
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
                            text = "Accessibility Shield is requested only when starting a Focus Timer and auto-disables when you close the app from Recents.\nएक्सेसिबिलिटी परमिशन केवल टाइमर शुरू करते समय माँगी जाएगी।",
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
                    val primaryBg = if (allGranted) FocusPalette.Emerald else FocusPalette.Coral
                    val primaryFg = Color.White

                    Button(
                        onClick = {
                            if (allGranted) {
                                onContinue()
                            } else {
                                AccessibilityHelper.openOverlaySettings(context)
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
                            text = if (allGranted) {
                                "Continue to App · ऐप खोलें"
                            } else {
                                "Allow Display Over Other Apps"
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
                                    val msg = if (AccessibilityHelper.hasOverlayPermission(context)) {
                                        "Display Over Other Apps enabled ✓"
                                    } else {
                                        "Overlay permission not enabled yet."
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

            // Card 1: API Key Only AI Tutor (Chat, Study Diagrams, Photo & PDF Reading)
            ConsentInfoCard(
                icon = Icons.Default.Key,
                accent = FocusPalette.Cyan,
                titleEn = "API Key Mode + Smart Auto · सुरक्षित API Key मोड",
                bodyEn = "AI Tutor runs strictly with your AES-256-GCM encrypted personal API key (free-tier keys from Gemini, OpenRouter, Groq, Cloudflare, Cerebras, Mistral, or OpenAI). Auto-Select picks the best active free model for chat, zero-typo ≤720p study diagrams, HD photo reading (with offline English/Hindi OCR), and PDF/DOCX docs.",
                bodyHi = "AI Tutor केवल आपकी एन्क्रिप्टेड API Key से चलता है — Smart Auto हर सवाल के लिए बेस्ट फ्री मॉडल चुनता है (चैट, ≤720p स्टडी डायग्राम, HD फ़ोटो + ऑफ़लाइन OCR, और PDF/DOCX रीडिंग)।"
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
                descEn = "Ultra-fast free tier with Llama 3.3 70B, Qwen 3.8 27B Vision & GPT-OSS 120B. Great for instant doubts.",
                descHi = "सबसे तेज़ जवाब और बढ़िया फ्री लिमिट (Llama 3.3, Qwen 3.8 Vision, GPT-OSS) — तुरंत सवालों के लिए बेहतरीन।",
                onGetKey = { onOpenKeyWebsite("https://console.groq.com/keys") }
            )

            // 2. OpenRouter
            SuggestedApiProviderCard(
                rank = "2",
                name = "OpenRouter",
                badge = "FREE MODELS",
                accent = FocusPalette.Violet,
                icon = Icons.Default.Hub,
                descEn = "One key unlocks Nemotron 3.5 Super VL, Gemma 4, Flint v1.1 & more active :free chat/vision models.",
                descHi = "सिर्फ एक API Key से कई एक्टिव :free चैट व विज़न AI मॉडल्स (Gemma 4, Nemotron VL आदि) चलाएँ।",
                onGetKey = { onOpenKeyWebsite("https://openrouter.ai/settings/keys") }
            )

            // 3. Google Gemini
            SuggestedApiProviderCard(
                rank = "3",
                name = "Google Gemini",
                badge = "STUDY · 1M CTX",
                accent = FocusPalette.Blue,
                icon = Icons.Default.AutoAwesome,
                descEn = "Free Gemini 4 Hydrogen, 3.8 Flash & 3.5 Flash Lite — ideal for HD photos, handwriting, diagrams & PDFs.",
                descHi = "फ्री Gemini 4 Hydrogen व 3.8 Flash — पढ़ाई, फ़ोटो/हैंडराइटिंग, डायग्राम और PDF के लिए सबसे बढ़िया।",
                onGetKey = { onOpenKeyWebsite("https://aistudio.google.com/apikey") }
            )

            // 4. Cloudflare Workers AI
            SuggestedApiProviderCard(
                rank = "4",
                name = "Cloudflare Workers AI",
                badge = "DIAGRAMS · FREE",
                accent = FocusPalette.Cyan,
                icon = Icons.Default.AutoAwesome,
                descEn = "10,000 free Neurons/day for Llama 4 Scout Vision, Qwen 3.8 & custom 2D study diagrams (≤720p).",
                descHi = "रोज़ 10,000 फ्री Neurons — चैट, विज़न और 2D स्टडी डायग्राम (≤720p) के लिए बढ़िया विकल्प।",
                onGetKey = { onOpenKeyWebsite("https://dash.cloudflare.com/") }
            )

            // Info Card: API Key Required
            ConsentInfoCard(
                icon = Icons.Default.Key,
                accent = FocusPalette.Amber,
                titleEn = "API Key Only · कोई बिल्ट-इन AI नहीं",
                bodyEn = "Built-in third-party free AI engines have been removed for privacy & reliability. Add at least one API key in Settings to use AI Chat, Image Generation, Photo Reading, and Document Reading.",
                bodyHi = "प्राइवेसी और सही जवाब के लिए बिल्ट-इन पब्लिक AI हटा दिए गए हैं। AI चैट, इमेज जनरेशन, फ़ोटो रीडिंग और PDF रीडिंग के लिए Settings में कम से कम एक API Key लगाएँ।"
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
                    contentColor = Color.White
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
                    text = "I'll Add a Key Later · बाद में लगाऊँगा",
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
