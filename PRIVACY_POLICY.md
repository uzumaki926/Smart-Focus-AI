# Privacy Policy — Smart Focus AI

**Effective Date:** December 5, 2026  
**Last Updated:** December 5, 2026  
**Application:** Smart Focus AI (`com.smartfocusai.app`)  
**Developer:** Smart Focus AI (Open-Source, MIT License)

---

## Plain-Language Summary (संक्षिप्त सारांश)

Smart Focus AI is a **local-first, student-focused productivity and study app**. We do **not** run tracking servers, sell your data, show ads, or collect analytics.

- **Your data stays on your phone:** Focus timers, streaks, study routines, usage summaries, AI Tutor chats, exported PDFs/slides, and generated study diagrams are stored locally in Android's private app storage.
- **API keys are encrypted on-device:** Any AI, image, or search API key you paste is encrypted using **Android Keystore (AES-256-GCM)** and never sent anywhere except the exact provider you connect.
- **Strictly Bring-Your-Own-Key (BYOK) AI:** AI Tutor has **no** hidden keyless relay servers. Chat, diagram generation, cloud image reading, and document Q&A run only with **your own** connected API key.
- **Offline Photo OCR:** On-device text extraction (English/Latin & Hindi/Devanagari) via Google ML Kit runs **100% offline** inside your phone.
- **Privacy-respecting App Shield:** Accessibility permission is **never** requested on app launch — only when you tap **Start** on a Focus Timer. It checks only the active foreground app package name (`canRetrieveWindowContent = false`), never reads typed text or passwords, and **automatically disables itself** when you swipe Smart Focus AI away from Android Recents.

> **हिंदी सारांश:** Smart Focus AI एक **लोकल-फ़र्स्ट (local-first)** ऐप है। इसमें कोई विज्ञापन (ads), ट्रैकिंग सर्वर या डेटा बिक्री नहीं है। आपकी फ़ोकस हिस्ट्री, चैट, नोट्स और डायग्राम केवल आपके फ़ोन में रहते हैं। आपकी API Keys फ़ोन के अंदर **AES-256-GCM** एन्क्रिप्शन से सुरक्षित रहती हैं और केवल उसी AI प्रदाता को भेजी जाती हैं जिसे आप जोड़ते हैं। Accessibility अनुमति केवल फ़ोकस टाइमर **Start** करने पर माँगी जाती है और ऐप को Recents से स्वाइप कर बंद करने पर **अपने आप बंद (auto-disable)** हो जाती है।

---

## 1. Data Stored Locally on Your Device

The following information is saved **exclusively on your device** inside Android's sandboxed app storage (`allowBackup="false"` and sensitive extraction rules disable Android cloud backup for private keys and chat data):

| Data Category | Purpose | Storage Location |
| --- | --- | --- |
| **API Keys & Tokens** (AI chat, dedicated image API, optional Tavily key, optional Google OAuth token) | Authenticate requests directly to the provider you chose | Encrypted via Android Keystore (`AES-256-GCM`) in `SecurePrefs` |
| **Focus Sessions, Streaks & Routines** | Power the focus timer, reminders, study streaks, and analytics cards | Local app storage (`SharedPreferences` / internal files) |
| **Local Screen-Time Snapshots** | Show up to 90 days of on-device usage charts (only if you grant Usage Access) | Local app storage only |
| **AI Tutor Chats & Bookmarks** | Save conversation threads, titles, and attached study references | Local app storage |
| **Attached Photos, Documents & OCR Text** | Display thumbnails and send selected study images/PDFs when you tap Send | App private files directory (`filesDir`) |
| **Generated Study Diagrams & Exports** | Save ≤720p textbook diagrams, math graphs, and exported PDF/PPTX files | App private files / user-chosen Downloads folder |

---

## 2. Information We Do NOT Collect

Smart Focus AI does **not**:
- Collect your name, phone number, Aadhaar/PAN, contacts, call logs, SMS, location, or advertising ID.
- Embed third-party advertising networks, behavioral trackers, or telemetry/crash-upload SDKs.
- Operate a central Smart Focus AI backend database holding your messages, photos, or keys.
- Read passwords, OTPs, banking screens, keystrokes, or chat content via Accessibility.

---

## 3. Permissions Explained (Why & When Used)

Every special Android permission is **optional** and under your control:

### A. Display Over Other Apps (`SYSTEM_ALERT_WINDOW`)
- **When requested:** Optional setup during onboarding or before starting Focus Lock.
- **Why used:** Displays the clean Focus Lock Shield overlay if you accidentally open a blocked distracting app while a Focus Timer is running.
- **What it never does:** Does not capture screenshots or monitor input outside its own overlay view.

### B. Accessibility Service (`AppBlockerService` — `BIND_ACCESSIBILITY_SERVICE`)
- **When requested:** **On-demand only** when you tap **Start** on a Focus Timer (not at app launch).
- **Strict technical scope:** Declared with `android:canRetrieveWindowContent="false"`. It listens solely to `TYPE_WINDOW_STATE_CHANGED` events to compare the foreground app's package name against your chosen block list while a session is **actively running**.
- **Paused / Ended sessions:** Immediately stops blocking when you pause or finish a timer. Always-safe packages (Home launcher, keyboard, Phone dialer, SMS, Emergency `112`, Android Settings) are never blocked.
- **Automatic Turn-Off on Recents Swipe:** When you swipe Smart Focus AI out of Android's Recents switcher, the service invokes Android's `disableSelf()` API to turn itself off automatically. Reopening the app and tapping **Start** asks for permission again.
- **What it never reads:** Zero keylogging, zero window text inspection, zero password reading, zero screenshot/audio capture, zero network transmission.

### C. Usage Access (`PACKAGE_USAGE_STATS` — Optional)
- **Why used:** Queries Android's local `UsageStatsManager` solely to draw your on-device daily/weekly screen-time charts. Data never leaves your phone.

### D. Notifications & Exact Alarms (`POST_NOTIFICATIONS`, `SCHEDULE_EXACT_ALARM` — Optional)
- **Why used:** Keeps the ongoing Focus Timer countdown visible and alerts you when a study session or break ends.

### E. Camera / Photos / Microphone (On-Demand Only)
- **Camera & Photo Picker:** Used only when you attach a textbook/worksheet photo inside AI Tutor. Full-resolution camera captures are EXIF-corrected and downscaled safely on-device before being sent to your chosen Vision AI provider.
- **Microphone / Speech Input:** Used only when you explicitly tap the Voice input button.

---

## 4. AI Tutor, Image Generation & Third-Party Services (Direct HTTPS)

Smart Focus AI is **strictly API-key-only** for AI inference. No network request is sent until you explicitly send a prompt, test a key, sync live models, generate a diagram, run a web search, or export to Google Drive. All requests travel over **HTTPS (TLS)** directly from your device to the provider you configured:

### Supported AI Chat / Vision / Document Providers (BYOK)
- **Google Gemini** (`generativelanguage.googleapis.com`) — [Google AI Terms & Privacy](https://ai.google.dev/gemini-api/terms)
- **OpenRouter** (`openrouter.ai`) — [OpenRouter Privacy Policy](https://openrouter.ai/privacy)
- **Groq** (`api.groq.com`) — [Groq Privacy Policy](https://groq.com/privacy-policy/)
- **Cerebras** (`api.cerebras.ai`) — [Cerebras Privacy Policy](https://cerebras.ai/privacy-policy/)
- **Cloudflare Workers AI** (`api.cloudflare.com`) — [Cloudflare Privacy Policy](https://www.cloudflare.com/privacypolicy/)
- **Mistral AI** (`api.mistral.ai`) — [Mistral Privacy Policy](https://mistral.ai/terms/#privacy-policy)
- **OpenAI** (`api.openai.com`) — [OpenAI Privacy Policy](https://openai.com/policies/privacy-policy)
- **Custom OpenAI-Compatible HTTPS Endpoint** (optional, user-specified)

> **Live Model Sync:** To keep Auto-Select and manual model chips accurate as free-tier models change, AI Tutor may perform a lightweight `GET /models` call to OpenRouter's public catalog or (when you connect a key) your active provider's `/models` endpoint. No chat text, photos, or personal data are sent in model list requests.

### Study-Only Diagram & Graph Generation (≤720p)
- Core **NCERT vector diagrams** (16 Biology/Chemistry/Physics/Geography diagrams), **exact mathematical equation graphs**, and **physics optics ray diagrams** are rendered **locally on Android Canvas** with zero image data uploaded.
- Timelines, flowcharts, and other **2D study diagrams** require a connected personal API key (`Cloudflare Workers AI`, `Hugging Face`, `Pollinations API key`, `Gemini`, `OpenAI`, or `OpenRouter`).
- To prevent AI spelling mistakes in labeled diagrams, AI image providers generate **text-free** 2D illustrations, and if you have a connected Vision-capable API key, a compact (`≤512px`) copy of that generated diagram (never a personal photo) may be sent to locate part anchor coordinates so exact textbook labels are rendered on-device.

### Offline On-Device OCR
- Bundled **Google ML Kit Text Recognition v2** (Latin & Devanagari) extracts text from your photos **locally on your phone without internet**.

### Optional Web Search & Media Links
- **Tavily Search** (only if you enter a Tavily API key) — [Tavily Privacy](https://tavily.com/privacy)
- **DuckDuckGo Instant Answers / Public Study Sources** (Wikipedia, Wikimedia, Google News RSS) — used only when you explicitly invoke Web Search without a Tavily key.

### Optional Google Drive / Docs / Sheets / Slides Connectors
- Used **only** if you explicitly sign in with Google OAuth to export your study notes or presentations into your own Google account. Tokens are stored encrypted on-device and can be disconnected anytime in **Connectors**.

---

## 5. Free-Tier API Provider Note & Sensitive Data Safety

> **Important:** Some third-party AI providers' **free tiers** may log or use submitted prompts to improve their models under their own terms. Please review your chosen provider's privacy terms before sending personal content.

**Never share in AI chats:**
- Passwords, PINs, OTPs, or recovery codes
- Bank account, debit/credit card, or UPI credentials
- Aadhaar, PAN, passport, or government ID photos
- Private medical, financial, or confidential personal records

AI answers and diagram labels are generated for **educational revision** and can occasionally contain mistakes. Always verify important formulas, facts, and exam answers against official textbooks.

---

## 6. Children & Student Privacy

Smart Focus AI is designed for students (CBSE/NCERT, school, college, and self-learners). Because the app creates no user accounts on our servers and collects no personal data, we do not knowingly collect personal information from children under 13 (or the applicable age of digital consent in your country). Younger students should obtain parent or guardian guidance when creating third-party AI API keys.

---

## 7. Your Controls & Data Deletion

You have full control over all data stored in the app:
- **Delete individual chats or all chat history** inside AI Tutor.
- **Clear or remove any API key** inside AI Tutor → Settings (and revoke the key directly from the provider's console anytime).
- **Disconnect Google Connectors** inside AI Tutor → Connectors.
- **Revoke Accessibility, Overlay, or Usage Access** anytime in Android Settings (or simply swipe the app from Recents to auto-disable Accessibility).
- **Complete deletion:** Uninstalling Smart Focus AI or tapping *Android Settings → Apps → Smart Focus AI → Storage → Clear data* permanently erases all local records and encrypted keys.

---

## 8. Changes to This Policy

If we add features or change how data is handled, we will update the **Effective Date** above and refresh the in-app **Privacy Policy & Info Center** (accessible from the Consent Screen, Focus Hub menu, and AI Tutor Settings).

---

## 9. Contact & Open-Source Transparency

Because Smart Focus AI is open source, you can inspect the complete source code and report privacy questions or issues on GitHub:  
`https://github.com/uzumaki926/Smart-Focus-AI/issues`
