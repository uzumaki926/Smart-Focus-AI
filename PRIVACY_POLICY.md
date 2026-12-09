# Privacy Policy — Smart Focus AI

**Application:** Smart Focus AI (`com.smartfocusai.app`)  
**Version Reference:** v1.2 (`targetSdk 35` / Android 15, `minSdk 26` / Android 8.0)  
**Effective Date:** December 8, 2026<br>
**Last Updated:** December 8, 2026<br>
**Hosted Web Version (GitHub Pages):** `docs/privacy-policy.html`  
**Language:** English & हिन्दी (Hindi summary below — scroll down for section-by-section Hindi policy)

> **Publisher / Contact Notice:** Smart Focus AI is currently developed as an open-source, local-first Android project with **no central developer server**. Official developer legal name, direct privacy contact email, and India DPDP Grievance Officer details are intentionally omitted during pre-release development and will be published here prior to any Google Play Store release. For technical or privacy bug reports during development, please use the repository's public issue tracker without sharing personal data, API keys, or secrets.

---

## 1. Plain-Language Summary (At a Glance)

- **Local-First Architecture:** Focus sessions, streaks, daily routines, saved quiz mistakes, AI Tutor chats, study diagrams, PDFs, slides, and settings are stored strictly inside your device's sandboxed app storage.
- **No Central Server, No Ads, No Data Selling:** We do **not** run a central user database, do **not** embed any advertising SDKs, do **not** sell or broker user data, and do **not** run first-party behavioral analytics or ad tracking.
- **Encrypted Credentials:** User-supplied AI API keys and optional Google OAuth tokens are encrypted at rest using **Android Keystore AES-256-GCM**. Android Cloud Backup is disabled (`android:allowBackup="false"`).
- **Bring-Your-Own-Key (BYOK) AI Tutor:** AI chats run **only** when you explicitly send a message, sync live `/models`, or request a diagram — over HTTPS directly to the third-party provider whose API key **you** supply. Zero hidden keyless relay servers.
- **Offline ML Kit OCR (Telemetry Disabled):** Bundled Google ML Kit Text Recognition (`16.0.1`, Latin & Hindi Devanagari) runs strictly on-device, and its Firebase/CCT diagnostic telemetry transport (`CctBackendFactory`) is explicitly disabled in `AndroidManifest.xml`.
- **No Accessibility or Usage Access:** This version neither registers an Accessibility Service nor requests Usage Access. Focus lock uses optional overlay and Android screen pinning; it does not monitor or block individual apps.
- **Full User Control:** Report/flag any AI reply directly inside the app (`⋮ → Report / Flag AI reply`), delete individual chats, disconnect Google anytime, or wipe **all** local data & keys in one tap (**AI Tutor → ⚙️ Settings → Delete All Local Data**).

---

## 2. Information Stored Locally on Your Device

All records below remain exclusively on your Android device (inside private `MODE_PRIVATE` SharedPreferences or internal `filesDir`/`cacheDir`) unless **you** manually export, share, or upload them:

| Data Category | Examples / Storage Location | Sent to Developer Server? |
|---|---|---|
| **Focus Sessions & Streaks** | Active countdown state, strict-mode toggle, blocked attempt counts, daily focus seconds, streak days (`smart_focus_mode_state`) | **Never** (no server) |
| **Daily Routine & Reminders** | Task titles, times, durations, completion checks, reminder toggles, study app allowlist slots (`smart_focus_preferences`) | **Never** |
| **Installed Launchable Apps Inventory** | Package names, labels & icons queried via `ACTION_MAIN` / `CATEGORY_LAUNCHER` (`<queries>`) to display local study-app shortcuts | **Never** |
| **AI Tutor Chats & Study Materials** | Message text, subject tags, pinned status, attached photos, documents (PDF/DOCX/TXT/CSV), rendered diagrams, exported PDFs/PPTX (`guru_chats`, `guru_images`, `guru_ai_images`, `guru_documents`, `guru_exports`) | **Never** (only sent directly to the third-party provider you choose when you tap Send) |
| **Mistake Notebook** | Missed questions, options, selected answers, topics and local review dates (`smart_focus_mistake_notebook`) | **Never** (unless you choose to send a question to AI) |
| **Redacted AI Content Flag Log** | Local reason, optional user note, content kind (`text`/`diagram`), model label, timestamp, and non-reversible text hash (`smart_focus_ai_flags`) — no prompts/keys stored | **Never** |
| **User API Keys & OAuth Credentials** | Encrypted BYOK API keys, optional Google OAuth 2.0 PKCE tokens, Google email, display name, Drive quota bytes (`driveUsedBytes`/`driveLimitBytes`), and app Drive folder ID (`smart_focus_ai_tutor_secure`) | **Never** |
| **Theme & Consent State** | Light/dark theme choice (`smart_focus_theme_prefs`), onboarding consent timestamps | **Never** |

> **Important Note on Manual Local JSON Backups:** When you use **Export JSON** (SAF file picker) or **Offline Backup (JSON)**, **all API keys and Google OAuth tokens are strictly excluded** from the exported file. However, the exported `.json` file containing your chat messages and routine tasks is **unencrypted plain text**. Store exported backup files safely and avoid uploading them to untrusted public folders.

---

## 3. Data Encryption, Security & Keystore Fallback

- **In Transit:** All outbound API calls (AI providers, model discovery, diagram generators, web/media search, Google OAuth & Drive/Slides APIs) use **HTTPS / TLS**. Plaintext `http://` endpoints are rejected except standard XML namespace URIs inside `.pptx` files.
- **At Rest (`SecurePrefs`):** Sensitive values (API keys and Google OAuth tokens) are encrypted using an Android Keystore hardware/OS-backed **AES-256-GCM** key (`v1:` prefix, 12-byte random IV, 128-bit GCM authentication tag).
- **Rare OEM Keystore Fallback (`p0:`):** On a small number of buggy Android OEM builds where Android Keystore temporarily fails or resets, `SecurePrefs` saves a temporary device-local fallback entry prefixed with `p0:` strictly inside private sandboxed storage (`MODE_PRIVATE`, excluded from Android Cloud Backup via `allowBackup="false"`), displays fallback status checks, and opportunistically re-encrypts the value to AES-256-GCM (`v1:`) once Keystore responds normally.
- **No Cloud Auto-Backup:** `android:allowBackup="false"` prevents Android's automatic Google Drive app-data backup from copying local chats, quiz mistakes, or encrypted keys off your phone.

---

## 4. Android Permissions, Intents & Prominent Disclosures

### 4.1 Accessibility & Usage Access — Not Requested

This version does not register an Accessibility Service, request `PACKAGE_USAGE_STATS`, track screen time, or block individual apps. Old local records from earlier versions can be removed with **Delete All Local Data**.

### 4.2 Optional Focus Lock

With your permission, the overlay can show the Focus Lock when you leave an active, unpaused session; it is hidden when paused or finished. Android screen pinning is a separate, user-controlled system feature. Neither mechanism reads other apps' content or identifies individual foreground apps. System behavior and emergency access depend on the device; follow Android's unpinning instructions.

### 4.3 Full Manifest Permissions & Intents Matrix

| Permission / Intent | Required? | Purpose |
|---|---|---|
| `INTERNET` | Standard | Used **only** when you send an AI Tutor prompt, sync live `/models`, generate a custom AI diagram, run web/image search, or sign in/export to Google Drive/Slides. |
| `SYSTEM_ALERT_WINDOW` (Display Over Other Apps) | Optional (Focus Lock) | Displays a Focus Lock overlay when you leave an active, unpaused session, or a return pill during a user-opened study shortcut. Hidden when paused. Never captures screenshots. |
| `POST_NOTIFICATIONS` | Optional (Android 13+) | Active focus timer countdown notification, completion alert, and optional daily/per-task Routine reminders. |
| `SCHEDULE_EXACT_ALARM` | Optional | Fires exact session completion alerts & scheduled per-task Routine reminders despite Doze mode (falls back gracefully to inexact alarms if denied). |
| `FOREGROUND_SERVICE` & `FOREGROUND_SERVICE_SPECIAL_USE` | Standard | Keeps the user-visible Focus Timer countdown active while you study. |
| `RECEIVE_BOOT_COMPLETED` | Standard | Re-schedules enabled daily/routine reminders and reconciles any Focus Timer whose deadline passed while the device was turned off (never starts a background FGS on boot). |
| `REORDER_TASKS` | Standard | Smoothly returns the Smart Focus AI task to the front during active Focus enforcement. |
| `ACTION_SEND` (`image/*`, `text/plain`) | Optional (User-Initiated) | Allows you to share a photo or text snippet from another app directly into AI Tutor. |
| `<queries>` (Installed Apps) | Standard | Discovers launchable apps (`ACTION_MAIN`/`CATEGORY_LAUNCHER`), system safe apps (dialer/SMS/contacts/IME), PDF viewers, speech recognition, and optional Google Keep/Drive/Docs/Slides apps strictly on-device. |
| **`CAMERA` & `RECORD_AUDIO`** | **NOT DECLARED** | Smart Focus AI does **not** request `CAMERA` or `RECORD_AUDIO` manifest permissions. Taking textbook photos, picking gallery images, and voice dictation use Android's standard system intents/pickers (`TakePicture` / Photo Picker / `RecognizerIntent`) only when you explicitly tap those icons. |

---

## 5. On-Device AI & Google ML Kit OCR Disclosure

- Smart Focus AI bundles **Google ML Kit Text Recognition (`com.google.mlkit:text-recognition:16.0.1` & `com.google.mlkit:text-recognition-devanagari:16.0.1`)** to extract English and Hindi text from attached textbook photos **100% offline**. Photos and extracted OCR text are never sent to Google by ML Kit.
- **Diagnostic Telemetry Disabled:** By default, ML Kit Android SDKs can queue technical usage metrics (device model, OS version, latency, API config, error codes, installation ID) via `com.google.android.datatransport` (`CctBackendFactory`). Smart Focus AI **explicitly disables** `backend:com.google.android.datatransport.cct.CctBackendFactory` in `AndroidManifest.xml` (`tools:node="remove"`), so queued diagnostic events are dropped safely in-memory without leaving your device. (Reference: [ML Kit Android Data Disclosure](https://developers.google.com/ml-kit/android-data-disclosure).)
- **Local Vector Diagrams & Math Graphs:** 16 core NCERT biology/physics/chemistry diagrams, exact math equation plots, and optics ray diagrams are rendered locally on Android Canvas with zero network calls.

---

## 6. Third-Party Services, AI Providers & Links

Network traffic is triggered **only** by your explicit actions inside AI Tutor or Google Connectors. We do **not** control third-party privacy practices; free-tier providers may log prompts or process them internationally under their own terms. **Never send passwords, OTPs, bank/UPI details, Aadhaar/PAN, or private personal photos in AI chats.**

| Service / Host | When Triggered | Data Sent | Privacy Policy |
|---|---|---|---|
| **Google Gemini** (`generativelanguage.googleapis.com`) | BYOK chat, vision, `/models`, or diagram | Prompt, attached image/doc text, your API key | [Google Privacy](https://policies.google.com/privacy) · [Gemini API Terms](https://ai.google.dev/gemini-api/terms) |
| **OpenRouter** (`openrouter.ai`) | BYOK chat, vision, `/models`, or diagram | Prompt, attached image/doc text, your API key | [OpenRouter Privacy](https://openrouter.ai/privacy) |
| **Groq** (`api.groq.com`) | BYOK chat, vision, or `/models` | Prompt, attached image/doc text, your API key | [Groq Privacy](https://groq.com/privacy-policy/) |
| **Cerebras** (`api.cerebras.ai`) | BYOK chat, vision, or `/models` | Prompt, attached image/doc text, your API key | [Cerebras Privacy](https://cerebras.ai/privacy-policy) |
| **Cloudflare Workers AI** (`api.cloudflare.com`) | BYOK chat, `/models`, or 2D study diagram | Prompt, account ID & your API token | [Cloudflare Privacy](https://www.cloudflare.com/privacypolicy/) |
| **Mistral AI** (`api.mistral.ai`) | BYOK chat, vision, or `/models` | Prompt, attached image/doc text, your API key | [Mistral Privacy](https://mistral.ai/terms/#privacy-policy) |
| **OpenAI** (`api.openai.com`) | BYOK chat, vision, or `/models` | Prompt, attached image/doc text, your API key | [OpenAI Privacy](https://openai.com/policies/privacy-policy) |
| **Custom HTTPS Endpoint** | Only if you configure one | Prompt, optional key to your chosen URL | Governed by your endpoint operator |
| **Hugging Face Inference** (`router.huggingface.co`) | Optional custom 2D study diagram (if token saved) | Study diagram prompt & your token | [Hugging Face Privacy](https://huggingface.co/privacy) |
| **Pollinations** (`gen.pollinations.ai` / `enter.pollinations.ai`) | Optional custom 2D study diagram (when invoked with key/fallback) | Sanitized text-free study diagram prompt (and key if entered) | [Pollinations](https://pollinations.ai/) |
| **Tavily Search** (`api.tavily.com`) | Optional web search (only if Tavily key saved) | Search query & your Tavily API key | [Tavily Privacy](https://tavily.com/privacy) |
| **DuckDuckGo** (`api.duckduckgo.com`, `html.duckduckgo.com`) | Optional free web search | Search query only | [DuckDuckGo Privacy](https://duckduckgo.com/privacy) |
| **Wikipedia & Wikimedia Commons** (`en.wikipedia.org`, `hi.wikipedia.org`, `commons.wikimedia.org`) | Optional encyclopedic/diagram search | Search query only | [Wikimedia Privacy](https://foundation.wikimedia.org/wiki/Policy:Privacy_policy) |
| **Openverse** (`api.openverse.org`) | Optional Creative Commons study image search | Search query only | [Openverse / WordPress Privacy](https://wordpress.org/about/privacy/) |
| **Google News RSS** (`news.google.com`) | Optional current-affairs headline lookup | Search query only | [Google Privacy](https://policies.google.com/privacy) |
| **YouTube & Khan Academy** (`www.youtube.com`, `www.khanacademy.org`) | External study video/lesson links tapped by you | Opened in browser/app only when you tap a link | [Google/YouTube Privacy](https://policies.google.com/privacy) · [Khan Academy Privacy](https://www.khanacademy.org/about/privacy-policy) |

*Note on custom AI study diagrams:* When a custom text-free 2D image is generated and you have a Vision API key connected, a compact resized copy (≤ 512 px) may be sent to **your** connected Vision provider solely to verify anchor coordinates for accurate, typo-free textbook labels.

---

## 7. Optional Google Sign-In, Drive & Slides — Limited Use Disclosure

Connecting a Google account inside **AI Tutor → Connectors** is **100% optional** and uses **OAuth 2.0 with PKCE** directly between your device and Google (`accounts.google.com`, `oauth2.googleapis.com`, `www.googleapis.com`).

- **Exact OAuth Scopes Requested:**
  - `openid`, `email`, `profile` — verify and display your connected email address and display name locally.
  - `https://www.googleapis.com/auth/drive.file` — create the `Smart Focus AI` folder and upload/restore **only** files created or explicitly chosen by this app (notes, PDFs, slides, images, `SmartFocusAI_Backup_*.json`), plus read your Drive storage quota (`driveUsedBytes` / `driveLimitBytes`). Cannot read unrelated personal Drive files.
  - `https://www.googleapis.com/auth/presentations` — create study Google Slides decks when you tap **Create Google Slides**.
  - *(We do **NOT** request Google Sheets, Gmail, Google Contacts, Google Photos, Calendar, or broad `drive` read-all scopes.)*
- **Google Keep Note Sharing:** Sending a note to Google Keep uses Android's standard `ACTION_SEND` share intent — no OAuth access to your existing Keep notes.
- **Storage & Deletion:** Your Google email, display name, Drive quota metadata, folder ID, and OAuth access/refresh tokens are stored **only locally inside `SecurePrefs`** (encrypted via AES-256-GCM). Tap **Disconnect** anytime to clear tokens locally, or revoke access at [myaccount.google.com/permissions](https://myaccount.google.com/permissions).
- **Affirmative Google Limited Use Statement:**  
  > **Smart Focus AI's use and transfer to any other app of information received from Google APIs will adhere to the [Google API Services User Data Policy](https://developers.google.com/terms/api-services-user-data-policy) and the [Google Workspace API User Data Policy](https://developers.google.com/workspace/workspace-api-user-data-developer-policy), including the Limited Use requirements.**  
  > Information obtained via Google Workspace APIs is **never** sold, never used for advertising, never transferred to data brokers, and **never** used to develop, improve, or train generalized AI and/or machine learning models.

---

## 8. AI-Generated Content Safety & In-App Reporting

- **Study-Only Diagram Filter:** Built-in prompt filtering restricts AI diagram generation to flat 2D educational diagrams (≤ 720p) and blocks non-academic categories (wallpapers, anime, celebrities, logos, etc.).
- **In-App Report / Flag Tool:** Every AI Tutor reply and generated diagram includes **`⋮ → Report / Flag AI reply`** directly inside the app (no need to exit). You can pick a reason (inaccurate formula, inappropriate diagram, offensive/unsafe content, privacy concern, or other), save a redacted local flag record, optionally remove the reply from your chat immediately, and optionally copy a redacted, API-key-free summary.
- **Accuracy Disclaimer:** AI answers are generated by third-party models and may contain factual, mathematical, or visual errors. Always verify exam content with NCERT or official textbooks. AI Tutor does **not** provide medical, legal, financial, or emergency advice.

---

## 9. Data Retention Schedule

| Data Type | Retention Period | How Deleted |
|---|---|---|
| **Saved quiz mistakes** | Until deleted or reset | Delete in the notebook, **Delete All Local Data**, or uninstall |
| **Temporary camera capture files** | Auto-cleaned after **~2 hours** (once unreferenced) | Automatic cleanup, **Delete All Local Data**, or uninstall |
| **AI Tutor chats, attachments, PDFs, diagrams** | Until deleted by you | Delete message/chat, **Delete All Local Data**, or uninstall |
| **Redacted AI content flag log** | Rolling cap of **100** records until cleared | **Clear Flags** button in Settings, **Delete All Local Data**, or uninstall |
| **API keys & Google OAuth tokens** | Until removed/disconnected by you | Clear key / Disconnect Google, **Delete All Local Data**, or uninstall |
| **Focus stats, streaks & routine tasks** | Until reset by you | **Delete All Local Data**, clear app storage, or uninstall |
| **User-exported files (`Downloads/` or Google Drive)** | Controlled solely by you | Delete directly in Android Files or Google Drive |

---

## 10. Deleting All Your Data (1-Tap Reset)

Because Smart Focus AI has **no central developer account or cloud server**, all your data is controlled right on your phone:
1. **In-App 1-Tap Full Erase:** Open **AI Tutor → ⚙️ Settings → Delete All Local Data**, type `DELETE`, and confirm. This stops any running timer/overlay, cancels all scheduled alarms & notifications, deletes the Android Keystore AES key, clears the app's local `SharedPreferences` files, and removes every private chat/photo/diagram/document/export/cache folder.
2. **Android OS Erase:** Go to **Android Settings → Apps → Smart Focus AI → Storage → Clear storage**, or **Uninstall** the app.
3. **Google Access:** Revoke OAuth access anytime at [myaccount.google.com/permissions](https://myaccount.google.com/permissions) and remove any uploaded `Smart Focus AI` folder from your Google Drive.
4. **Third-Party AI Providers:** Manage or delete any prompts processed by an AI provider directly in that provider's dashboard under its privacy policy.

---

## 11. Children's Privacy & Regional Legal Rights

### 11.1 Children & Minors (India DPDP Act 2023 & COPPA)
- Under **India's Digital Personal Data Protection (DPDP) Act, 2023 (Section 2(f)) and DPDP Rules, 2025**, a child is any individual **under 18 years of age** (under 13 under US COPPA; 13–16 in EEA/UK depending on member state).
- Core offline features (Focus Timer, Routine Planner, offline NCERT vector diagrams) store data strictly locally on the user's device without collecting personal data onto any server.
- We perform **zero** tracking, behavioral monitoring, profiling, or targeted advertising directed at children or adults (aligned with DPDP Section 9(3)).
- **Parental / Guardian Consent:** Users under 18 (India) or under applicable minimum age elsewhere must only add third-party AI API keys, run online AI queries, or connect a Google account with the supervision and consent of a parent or lawful guardian.

### 11.2 India — DPDP Act, 2023 & DPDP Rules, 2025
In accordance with DPDP Act 2023 and Rules 2025 (notified November 13, 2025):
- **Itemized Notice & Consent (Rule 3):** This policy and our in-app first-launch consent screen provide itemized, plain-language notice in English and Hindi before processing.
- **Security Safeguards (Rule 6):** AES-256-GCM Keystore encryption, HTTPS/TLS transport, `allowBackup="false"`, and local sandboxing.
- **Data Principal Rights:** Right to access, correct, update, complete, and erase data (all immediately available on-device); right to withdraw consent anytime (revoke permissions, disconnect Google, delete API keys, or tap **Delete All Local Data**); right to nominate another individual to exercise rights in the event of death or incapacity; and right to seek grievance redressal (target SLA ≤ 90 days once Grievance Officer details are published for store release) and lodge a complaint with the **Data Protection Board of India**.

### 11.3 EEA / UK (GDPR / UK GDPR)
Because we operate no central server, local app data remains on your device under your sole control. When you opt into third-party AI APIs or Google Sign-In, processing occurs on the basis of your explicit consent and/or user-initiated request (`Art. 6(1)(a)/(b)`). Cross-border data transfers to providers such as Google, OpenRouter, Groq, Cerebras, Cloudflare, Mistral, OpenAI, or Tavily occur directly from your device under each provider's transfer safeguards (such as Standard Contractual Clauses). You retain rights of access, rectification, erasure, restriction, portability (**Export JSON**), withdrawal of consent, and complaint to your local supervisory authority.

### 11.4 California, USA (CCPA / CPRA)
We do **not** "sell" or "share" personal information for cross-context behavioral advertising, do **not** collect sensitive personal information onto developer servers, and do **not** discriminate against users who exercise privacy rights.

### 11.5 Data Breach Notification Principle
Because Smart Focus AI does **not** hold user databases on remote servers, there is no central repository of user chats, passwords, or keys to breach. In the unlikely event of a verified security vulnerability in the app affecting local data security, a public security advisory and patched release will be issued promptly (consistent with a **72-hour** awareness benchmark under India DPDP Rule 7 & GDPR Article 33).

---

## 12. Changes to This Policy

We may update this Privacy Policy when app features, permissions, SDKs, or applicable laws change. The **Effective Date** and **Last Updated** timestamp at the top will be updated, and material changes will be reflected in the in-app **Info Center (`Privacy Policy`)** and hosted `docs/privacy-policy.html`.

---

## 13. प्राइवेसी पॉलिसी — हिन्दी सारांश (Hindi Summary)

**ऐप:** Smart Focus AI (`com.smartfocusai.app`) · **प्रभावी तिथि:** 8 दिसंबर 2026

> **प्रकाशक / संपर्क सूचना:** यह वर्तमान में एक ओपन-सोर्स, लोकल-फर्स्ट एंड्रॉइड प्रोजेक्ट है जिसका कोई केंद्रीय सर्वर नहीं है। डेवलपर का आधिकारिक नाम, गोपनीयता ईमेल और शिकायत अधिकारी (Grievance Officer) का विवरण Google Play Store रिलीज़ से पहले यहाँ जोड़ा जाएगा।

1. **आपका डेटा आपके फ़ोन में (Local-First):** फोकस सेशन, स्ट्रीक, डेली रूटीन, सेव किए गए क्विज़ प्रश्न, AI Tutor चैट, स्टडी डायग्राम, PDF और स्लाइड्स केवल आपके फ़ोन की निजी स्टोरेज में सेव रहते हैं। एंड्रॉइड क्लाउड बैकअप बंद है (`allowBackup="false"`)।
2. **कोई विज्ञापन या ट्रैकिंग नहीं:** कोई विज्ञापन SDK नहीं, कोई डेटा बिक्री नहीं, और कोई केंद्रीय यूज़र डेटाबेस नहीं।
3. **एन्क्रिप्शन और Keystore सुरक्षा:** आपकी API Keys और वैकल्पिक Google OAuth टोकन **Android Keystore AES-256-GCM (`v1:`)** से एन्क्रिप्ट रहते हैं। किसी दुर्लभ OEM Keystore त्रुटि पर अस्थायी `p0:` फ़ॉलबैक केवल निजी स्टोरेज में रहता है और Keystore ठीक होते ही दोबारा एन्क्रिप्ट हो जाता है।
4. **केवल आपकी API Key (BYOK AI Tutor):** इंटरनेट का उपयोग केवल तभी होता है जब आप AI Tutor में संदेश भेजते हैं, `/models` सिंक करते हैं, डायग्राम बनाते हैं या वेब सर्च करते हैं। डेटा सीधे HTTPS से आपके चुने हुए प्रदाता (Gemini, OpenRouter, Groq, Cerebras, Cloudflare, Mistral, OpenAI, या आपका कस्टम HTTPS URL) को जाता है। कभी भी पासवर्ड, OTP, बैंक/UPI, या आधार/पैन न भेजें।
5. **ऑफ़लाइन ML Kit OCR (टेलीमेट्री बंद):** अंग्रेज़ी व हिन्दी (देवनागरी) फोटो OCR पूरी तरह फ़ोन के अंदर चलता है। ML Kit का `CctBackendFactory` डायग्नोस्टिक टेलीमेट्री बैकएंड `AndroidManifest.xml` में स्पष्ट रूप से बंद किया गया है।
6. **वैकल्पिक परमिशन:**
   - **Accessibility Service और Usage Access:** यह संस्करण इन्हें नहीं माँगता, स्क्रीन-टाइम ट्रैक नहीं करता और अलग-अलग ऐप्स ब्लॉक नहीं करता।
   - **Overlay और Screen Pinning:** Overlay वैकल्पिक है; Android screen pinning आप स्वयं नियंत्रित करते हैं।
   - **Camera व Microphone:** मेनिफ़ेस्ट में `CAMERA` या `RECORD_AUDIO` परमिशन **नहीं** ली गई है; केवल आपके टैप करने पर एंड्रॉइड का सिस्टम पिकर/इंटेंट खुलता है।
   - **इंस्टॉल ऐप्स की सूची:** केवल लोकल स्टडी शॉर्टकट के लिए; कभी सर्वर पर नहीं भेजी जाती।
7. **वैकल्पिक Google Sign-In (Limited Use):** केवल `openid`, `email`, `profile`, `drive.file`, और `presentations` स्कोप (Google Sheets या Gmail **नहीं**)। Google API से प्राप्त डेटा का उपयोग Google Limited Use नीति का पालन करता है और कभी AI ट्रेनिंग या विज्ञापन के लिए उपयोग नहीं होता।
8. **AI कंटेंट रिपोर्ट / फ़्लैग:** हर AI उत्तर के `⋮` मेनू में **Report / Flag AI reply** विकल्प है — आप बिना ऐप छोड़े गलत या अनुपयुक्त उत्तर/डायग्राम को लोकली फ़्लैग और चैट से हटा सकते हैं।
9. **बच्चों की गोपनीयता व अधिकार (भारत DPDP Act 2023 / Rules 2025):** भारत में 18 वर्ष से कम उम्र के उपयोगकर्ता बच्चे माने जाते हैं। वे अभिभावक की सहमति से ही ऑनलाइन AI API या Google Sign-In का उपयोग करें। बच्चों की कोई बिहेवियरल ट्रैकिंग या विज्ञापन नहीं होते। आपको डेटा देखने, सुधारने, एक्सपोर्ट करने, डिलीट करने, प्रतिनिधि नामित करने (nomination), और Data Protection Board of India में शिकायत करने का अधिकार है।
10. **1-टैप पूरा डेटा डिलीट करें:** **AI Tutor → ⚙️ Settings → Delete All Local Data** पर टैप करें और `DELETE` लिखें — सभी चैट, फ़ाइलें, एन्क्रिप्टेड API Keys, Keystore key, रूटीन अलार्म और सेव किए गए क्विज़ प्रश्न तुरंत मिट जाएगी। (मैनुअल JSON बैकअप में API Keys नहीं होतीं, पर चैट टेक्स्ट अनएन्क्रिप्टेड होता है — उसे सुरक्षित रखें।)
