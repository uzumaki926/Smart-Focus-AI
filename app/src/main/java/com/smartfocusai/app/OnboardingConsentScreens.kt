package com.smartfocusai.app

import android.content.SharedPreferences
import androidx.activity.compose.BackHandler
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
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Security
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * First-launch onboarding & consent flags persisted strictly in local SharedPreferences.
 */
object AppConsentPrefs {
    internal const val KEY_PRIVACY_POLICY_ACCEPTED = "privacy_policy_accepted_v1"
    internal const val KEY_PRIVACY_POLICY_ACCEPTED_AT = "privacy_policy_accepted_at_ms"
    internal const val KEY_AI_TUTOR_NOTICE_SEEN = "ai_tutor_first_notice_seen_v1"

    fun isPrivacyPolicyAccepted(prefs: SharedPreferences): Boolean =
        prefs.getBoolean(KEY_PRIVACY_POLICY_ACCEPTED, false)

    fun markPrivacyPolicyAccepted(prefs: SharedPreferences, acceptedAtMs: Long = System.currentTimeMillis()) {
        prefs.edit()
            .putBoolean(KEY_PRIVACY_POLICY_ACCEPTED, true)
            .putLong(KEY_PRIVACY_POLICY_ACCEPTED_AT, acceptedAtMs)
            .apply()
    }

    fun hasSeenAiTutorNotice(prefs: SharedPreferences): Boolean =
        prefs.getBoolean(KEY_AI_TUTOR_NOTICE_SEEN, false)

    fun markAiTutorNoticeSeen(prefs: SharedPreferences) {
        prefs.edit()
            .putBoolean(KEY_AI_TUTOR_NOTICE_SEEN, true)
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
                    Brush.verticalGradient(
                        listOf(
                            Color(0xFF071A21),
                            FocusPalette.Bg,
                            Color(0xFF0B1024)
                        )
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
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    Spacer(Modifier.height(6.dp))

                    // Top emblem & heading
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(64.dp)
                                .background(
                                    Brush.linearGradient(listOf(FocusPalette.Cyan, FocusPalette.Violet)),
                                    RoundedCornerShape(20.dp)
                                )
                                .border(1.dp, Color.White.copy(alpha = 0.25f), RoundedCornerShape(20.dp)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Default.Security,
                                contentDescription = null,
                                tint = Color.White,
                                modifier = Modifier.size(32.dp)
                            )
                        }

                        Text(
                            text = "Welcome to Smart Focus AI",
                            color = Color.White,
                            fontSize = 22.sp,
                            fontWeight = FontWeight.ExtraBold,
                            textAlign = TextAlign.Center
                        )
                        Text(
                            text = "Privacy Policy & Terms · प्राइवेसी पॉलिसी",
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
                        border = BorderStroke(1.dp, FocusPalette.Cyan.copy(alpha = 0.55f)),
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
                    Surface(
                        color = if (acceptedChecked) FocusPalette.Emerald.copy(alpha = 0.12f) else FocusPalette.Surface,
                        shape = RoundedCornerShape(16.dp),
                        border = BorderStroke(
                            1.dp,
                            if (acceptedChecked) FocusPalette.Emerald.copy(alpha = 0.7f) else FocusPalette.BorderStrong
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(16.dp))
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
                                    checkedColor = FocusPalette.Emerald,
                                    uncheckedColor = FocusPalette.TextMuted,
                                    checkmarkColor = Color.Black
                                )
                            )
                            Spacer(Modifier.width(6.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "I have read and accept the Privacy Policy",
                                    color = Color.White,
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
                        shape = RoundedCornerShape(16.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = FocusPalette.Emerald,
                            contentColor = Color.Black,
                            disabledContainerColor = FocusPalette.Card,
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
        containerColor = FocusPalette.Surface,
        titleContentColor = Color.White,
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
                    "Network traffic is triggered only when you send a prompt, image generation request, or search query in AI Tutor. Queries go over HTTPS to either your configured AI provider (BYOK: Gemini, OpenAI, Groq, OpenRouter, Together, custom HTTPS) or free keyless web/AI endpoints (Google News RSS, Wikipedia, DuckDuckGo, Wikimedia, Pollinations, AI Horde). Review the privacy policy of the AI service you choose."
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
        Text(heading, color = Color.White, fontSize = 12.5.sp, fontWeight = FontWeight.Bold)
        Text(body, color = FocusPalette.TextSecondary, fontSize = 11.5.sp, lineHeight = 16.5.sp)
    }
}

/**
 * First-time bilingual (Hindi + English) flash notice shown once when a user opens the AI Tutor
 * tab for the very first time after installing the APK.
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
            // Hero notice header
            Surface(
                color = FocusPalette.Surface,
                shape = RoundedCornerShape(22.dp),
                border = BorderStroke(1.dp, accent.copy(alpha = 0.48f)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(
                            Brush.linearGradient(
                                listOf(
                                    accent.copy(alpha = 0.24f),
                                    FocusPalette.Cyan.copy(alpha = 0.08f),
                                    FocusPalette.Surface
                                )
                            )
                        )
                        .padding(18.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(54.dp)
                            .background(accent.copy(alpha = 0.25f), CircleShape)
                            .border(1.dp, accent.copy(alpha = 0.7f), CircleShape),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Default.AutoAwesome,
                            contentDescription = null,
                            tint = Color.White,
                            modifier = Modifier.size(27.dp)
                        )
                    }
                    Text(
                        text = "Important AI Tutor Notice",
                        color = Color.White,
                        fontSize = 19.sp,
                        fontWeight = FontWeight.ExtraBold,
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
                shape = RoundedCornerShape(15.dp),
                colors = ButtonDefaults.buttonColors(containerColor = accent),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(50.dp)
            ) {
                Icon(Icons.Default.Check, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text(
                    text = "I Understand, Continue · समझ गया, आगे बढ़ें",
                    fontSize = 13.5.sp,
                    fontWeight = FontWeight.ExtraBold
                )
            }

            OutlinedButton(
                onClick = onConnectApiKey,
                shape = RoundedCornerShape(14.dp),
                border = BorderStroke(1.dp, FocusPalette.Cyan.copy(alpha = 0.6f)),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(44.dp)
            ) {
                Icon(Icons.Default.Key, contentDescription = null, tint = FocusPalette.Cyan, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(7.dp))
                Text(
                    text = "Connect API Key Now · अभी API Key जोड़ें",
                    color = FocusPalette.Cyan,
                    fontSize = 12.5.sp,
                    fontWeight = FontWeight.Bold
                )
            }
        }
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
    Surface(
        color = FocusPalette.Surface,
        shape = RoundedCornerShape(17.dp),
        border = BorderStroke(1.dp, accent.copy(alpha = 0.42f)),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(
                    Brush.linearGradient(
                        listOf(accent.copy(alpha = 0.11f), FocusPalette.Surface)
                    )
                )
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(7.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(9.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(32.dp)
                        .background(accent.copy(alpha = 0.2f), RoundedCornerShape(10.dp)),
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
                    color = Color.White,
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
            HorizontalDivider(color = FocusPalette.Border.copy(alpha = 0.5f))
            Text(
                text = bodyHi,
                color = FocusPalette.TextSecondary,
                fontSize = 12.sp,
                lineHeight = 17.5.sp
            )
        }
    }
}
