# Privacy Policy — Smart Focus AI

**Effective Date:** December 5, 2026  
**Package Name:** `com.smartfocusai.app`

Smart Focus AI is designed as a **local-first** Android application. We do not operate a backend server, collect personal analytics, sell data, or include third-party advertising SDKs.

---

## 1. Data Stored Locally on Your Device

All productivity data stays privately on your device inside the app's sandboxed storage:

- **Focus Sessions & Preferences**: Active countdown state, focus duration, session label, daily goals, streaks, blocked-attempt counts, allowed study-app slot package names, and session history.
- **Daily Routines & Reminders**: Your routine tasks, completion checkboxes, and reminder schedule.
- **Screen Time Snapshots**: Up to 90 days of aggregated on-device screen-time snapshots (if you grant Usage Access).
- **AI Tutor Chats & Attachments**: Chat messages, extracted document text (PDF/DOCX/TXT), and compressed image attachments stored in private app files (`filesDir/guru_chats`, `filesDir/guru_documents`, `filesDir/guru_images`).
- **API Keys**: Any third-party AI provider key or Tavily web search key you manually enter is encrypted on-device using **Android Keystore AES-256-GCM**.

`android:allowBackup` is disabled and sensitive files/preferences are excluded from Android cloud backup and device-to-device transfer rules.

---

## 2. Accessibility Service Disclosure (`AccessibilityService` API)

Smart Focus AI offers an **optional** App Blocker powered by Android's `AccessibilityService` API (`AppBlockerService`).

- **Purpose**: Solely to detect which app package is opened in the foreground (`typeWindowStateChanged`) while you have an **active, unpaused Focus Session**, and display the Focus Lock shield if that app is not in your allowed Study Slots or essential system allowlist (home launcher, keyboard, dialer/SMS/emergency, Settings, System UI).
- **What is NOT accessed or collected**: `canRetrieveWindowContent` is explicitly set to `false`. Smart Focus AI **never** reads screen text, notifications, messages, passwords, credit cards, browser contents, or keystrokes, and **never** performs taps or clicks on your behalf.
- **No transmission**: Foreground package names are evaluated transiently in memory on your device and are never logged remotely or transmitted over the network.
- **User control**: You can decline Accessibility access and use **Timer Only** mode, or disable the service at any time in **Android Settings → Accessibility → Smart Focus AI**.

---

## 3. Usage Access Permission (`PACKAGE_USAGE_STATS`)

If you opt in on the **Usage** tab, Smart Focus AI reads Android's local `UsageStatsManager` history strictly to display your Daily, Weekly, and Monthly screen-time charts on-device. Usage statistics never leave your device.

---

## 4. Third-Party Services (Optional AI Tutor & Web Search)

Smart Focus AI initiates network requests **only** when you explicitly submit a message or search query inside the **AI Tutor** tab:

- **AI Providers (Bring Your Own Key)**: Prompts, selected conversation context, extracted text from attached documents, and attached images are sent directly from your device over **HTTPS** to the provider you configure (Google Gemini, OpenAI, Groq, OpenRouter, Together AI, or your custom HTTPS endpoint). Your API key is sent only to that provider's endpoint (for Gemini, via the `x-goog-api-key` HTTP header rather than query parameters).
- **Web Search**: When Web Search is enabled or invoked, your search query is sent either to **Tavily** (if you saved a Tavily API key) or to **DuckDuckGo's Instant Answer API** (free fallback without a key).

Please review the privacy policy of whichever third-party AI or search provider you choose to use.

---

## 5. Data Deletion

Because all data is stored locally on your device, you have full control at any time:
- Delete individual AI Tutor chats, clear saved API keys, or clear session history inside the app.
- Uninstalling Smart Focus AI or clearing the app's storage in **Android Settings → Apps → Smart Focus AI → Storage** permanently deletes all local data and encrypted keys.

---

## 6. Children's Privacy

Smart Focus AI does not knowingly collect personal information from anyone, including children under 13, as the app collects no first-party user data.

---

## 7. Contact

For privacy questions or security reports, please open an issue on the project repository:  
`https://github.com/uzumaki926/Smart-Focus-AI/issues`
