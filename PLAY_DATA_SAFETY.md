# Google Play Console — Data Safety & Policy Declaration Guide

**App:** Smart Focus AI (`com.smartfocusai.app`)  
**Target SDK:** API 35 (Android 15) · **Min SDK:** API 26 (Android 8.0)  
**Prepared:** December 8, 2026

> **Pre-Release Reminder:** Before submitting to Google Play Console, fill in your official **Developer Legal Name**, **Privacy Contact Email**, and **India DPDP Grievance Officer details** in `PRIVACY_POLICY.md`, `docs/privacy-policy.html`, and `OnboardingConsentScreens.kt` (`FullPrivacyPolicyDialog`), and enable **GitHub Pages** for `/docs` so the HTTPS privacy policy URL is live and publicly reachable.

---

## 1. Hosted Privacy Policy URL

- **File in repo:** `docs/privacy-policy.html` (standalone static HTML, zero cookies/trackers, English + हिन्दी toggle).
- **Recommended GitHub Pages URL (after enabling Pages → Branch `main` → `/docs`):**  
  `https://<your-github-username>.github.io/Smart-Focus-AI/privacy-policy.html`
- **Google Play Check:** Confirm the URL returns `HTTP 200`, is not geofenced, is not a PDF/editable Google Doc, and displays clearly on mobile browsers.

---

## 2. Play Console → Data Safety Questionnaire Mapping

### Overview Questions
| Question | Recommended Answer | Technical Basis |
|---|---|---|
| Does your app collect or share any of the required user data types? | **No*** *(verify merged APK manifest below before release!)* | Zero central developer server; zero ad/analytics SDKs; BYOK requests go strictly to user-configured third-party endpoints (`User-initiated direct API`); ML Kit `CctBackendFactory` diagnostic transport is removed via `tools:node="remove"` in `AndroidManifest.xml`. |
| *Alternative conservative answer if Google reviewer considers direct third-party BYOK prompts/Google Drive tokens as transient transmission* | See Section 2.1 below | Keep ready in case Play review asks about user-submitted BYOK AI queries or optional Google OAuth. |
| Is all user data encrypted in transit? | **Yes** | All outbound API calls use HTTPS / TLS. |
| Do you provide a way for users to request that their data be deleted? | **Yes (In-App 1-Tap Reset — No App Account)** | App does not create developer accounts. Users can delete all local data anytime via **AI Tutor → ⚙️ Settings → Delete All Local Data** (or Clear Storage / Uninstall). |

### 2.1 Pre-Release ML Kit Merged Manifest Verification
`app/src/main/AndroidManifest.xml` explicitly disables ML Kit's `com.google.android.datatransport` telemetry backend:
```xml
<service
    android:name="com.google.android.datatransport.runtime.backends.TransportBackendDiscovery"
    android:exported="false">
    <meta-data
        android:name="backend:com.google.android.datatransport.cct.CctBackendFactory"
        android:value="cct"
        tools:node="remove" />
</service>
```
**Before uploading an AAB/APK to Play Console**, inspect the merged manifest (`app/build/intermediates/merged_manifest/release/processReleaseMainManifest/AndroidManifest.xml`) and confirm `CctBackendFactory` is **absent**.
- If absent → **No ML Kit diagnostic telemetry is transmitted.**
- If ever re-introduced by a future ML Kit version → disclose **App info and performance → Diagnostics** + **Device or other IDs** (Collected: Yes, Shared: No, Ephemeral: No, Encrypted in transit: Yes, Purpose: Analytics/Diagnostics) per [Google ML Kit Data Disclosure](https://developers.google.com/ml-kit/android-data-disclosure).

### 2.2 Local-Only Data Types (NOT Collected/Shared Off-Device)
Per Google Play's Data Safety definition, data processed **strictly locally on-device** and never sent off-device is **not** counted as "collected":
- **Installed apps inventory** (`ACTION_MAIN` / `CATEGORY_LAUNCHER` `<queries>`) — local-only for study-app shortcuts.
- **Focus timers, streaks, routines, saved quiz mistakes, PDFs, diagrams, redacted AI flag log** — local-only inside sandboxed storage (`allowBackup="false"`).
- **Encrypted API keys & OAuth tokens** — stored locally in `SecurePrefs` (Android Keystore AES-256-GCM; temporary `p0:` fallback only on rare OEM Keystore failure).

### 2.3 Optional User-Initiated Transmissions (Explain in Reviewer Notes)
- **BYOK AI Prompts / Photos / OCR or Document Text:** Transmitted over HTTPS **only** when the user manually enters their own API key and taps Send (direct to Google Gemini, OpenRouter, Groq, Cerebras, Cloudflare, Mistral, OpenAI, Hugging Face, Pollinations, or custom HTTPS URL).
- **Optional Web/Media Search Queries:** Sent directly to Tavily (if user provides key), DuckDuckGo, Wikipedia (EN/HI), Wikimedia Commons, Openverse, or Google News RSS only when triggered.
- **Optional Google Sign-In (`openid email profile drive.file presentations`):** Used strictly to save/restore the user's own study files & backups into their own Google Drive (`Smart Focus AI` folder) and generate study Slides.

---

## 3. Accessibility and Usage Access

This version does not register an Accessibility Service or request `PACKAGE_USAGE_STATS`. Verify the merged release manifest before submission. The optional Focus Lock overlay and Android screen pinning do not detect or block individual apps.

---

## 4. AI-Generated Content Policy Declaration

- **App uses generative AI?** **Yes** (text chat + ≤720p study-only 2D diagram generation via user-supplied BYOK third-party APIs).
- **Mandatory In-App Reporting / Flagging Feature:** **Implemented.**  
  - Location: On **every** AI Tutor assistant reply and generated diagram → tap **`⋮` (More options) → `Report / Flag AI reply`**.
  - Works completely in-app without forcing the user to exit: lets the user pick a reason (`Inaccurate / wrong formula`, `Inappropriate diagram or image`, `Offensive / unsafe`, `Privacy concern`, `Other`), add an optional note, save a redacted local flag log (`AiContentFlagLog`), optionally remove the flagged reply immediately from the chat, and optionally copy a redacted summary.
- **Content Moderation / Guardrails:**
  - Study-only diagram prompt filter blocking non-academic categories (wallpapers, anime, logos, celebrities, NSFW, etc.).
  - Explicit textbook verification disclaimer in Terms & Privacy Policy.

---

## 5. Google OAuth Verification & Limited Use Checklist

If publishing a shared production Google OAuth Client ID (instead of user-supplied Client IDs):
- **Scopes configured in Google Cloud Console:**
  - `openid`
  - `email`
  - `profile`
  - `https://www.googleapis.com/auth/drive.file` *(non-sensitive per-file scope)*
  - `https://www.googleapis.com/auth/presentations` *(sensitive scope — requires verification if using a shared production client ID)*
- **Verify NOT requested:** No `spreadsheets`, `gmail`, `contacts`, `photos`, or full `drive` scope.
- **Privacy Policy check:** Includes the affirmative **Limited Use** statement linking to both Google API Services User Data Policy and Google Workspace API User Data Policy, plus explicit no-generalized-AI-training guarantee.

---

## 6. Special & Notable Android Permissions Reference

| Permission | Play Console Declaration Needed? | Notes |
|---|---|---|
| `SYSTEM_ALERT_WINDOW` | Optional review note | Focus Lock Shield & movable return pill during active unpaused sessions only. |
| `SCHEDULE_EXACT_ALARM` | Android 14+ declaration | Study timer completion & user-scheduled per-task routine reminders. Falls back to `setAndAllowWhileIdle` if revoked. |
| `FOREGROUND_SERVICE_SPECIAL_USE` | **Yes (Play Console FGS form)** | Describe the user-visible active focus timer countdown; include subtype description matching `AndroidManifest.xml`. |
| `QUERY_ALL_PACKAGES` | **NOT USED** | Uses narrow `<queries>` intents instead — clean Play compliance. |
| `CAMERA` / `RECORD_AUDIO` | **NOT USED** | Uses system intents (`TakePicture` / Photo Picker / `RecognizerIntent`) — zero runtime camera/mic permission requested. |

---

## 7. Pre-Submission Final Checklist

- [ ] Add official **Developer Legal Name** to `PRIVACY_POLICY.md`, `docs/privacy-policy.html`, and `OnboardingConsentScreens.kt`.
- [ ] Add direct **Privacy Contact Email** & **India DPDP Grievance Officer details** (with SLA ≤ 90 days).
- [ ] Enable **GitHub Pages** serving `/docs` and verify `privacy-policy.html` loads over HTTPS with `200 OK`.
- [ ] Confirm `CctBackendFactory` is absent from the release merged `AndroidManifest.xml`.
- [ ] Set target audience & age rating accurately (highlight India DPDP under-18 parental consent guidance for optional online BYOK AI / Google Sign-In).
- [ ] Test **AI Tutor → `⋮` → Report / Flag AI reply** and **AI Tutor → ⚙️ Settings → Delete All Local Data** on a real Android 14/15 device.
