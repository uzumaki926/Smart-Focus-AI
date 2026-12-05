# Smart Focus AI

A sleek, local-first Android productivity and study companion built with **Kotlin** and **Jetpack Compose** (Material 3). Smart Focus AI combines a tamper-resistant focus timer, an optional Accessibility-based app-blocking shield, daily routines with reminders, on-device Digital Wellbeing screen-time analytics, and a bring-your-own-key **AI Tutor**.

---

## Key Features

### 1. Focus Hub & App Blocker
- **Precision Focus Timer**: Glowing circular dial, session labels (*Deep Study*, *Exam Prep*, *Coding*, *Reading*, *Writing*, *Revision*), quick presets (`15m`, `25m`, `45m`, `60m`, `90m`), custom slider (`1–180m`), and `+5m` live extension.
- **Anti-Bypass Monotonic Engine**: Tracks remaining time with `SystemClock.elapsedRealtime()` (with graceful reboot fallback) and a Doze-safe backup alarm so changing the system clock cannot bypass an active lock.
- **Two Lock Modes**:
  - **Study Slots**: Blocks all distracting apps while allowing up to **6 chosen study apps** plus essential system apps.
  - **Deep Lock**: Blocks every non-essential third-party app for pure distraction-free sessions.
- **Strict Mode**: Disables Pause and adds a **3-second hold-to-end** friction dialog to stop impulsive quitting.
- **Safe Dynamic Allowlist**: Automatically permits Smart Focus AI, System UI, Settings, your device's active home launchers, input methods (keyboards), and dialer/SMS/emergency apps so you are never locked out of urgent calls or home navigation.
- **Live Foreground Notification**: Shows real-time countdown, status, Pause/Resume, `+5m`, and End controls (Pause/End automatically locked out in Strict Mode).
- **Streaks, Daily Goal & Session History**: Tracks daily minutes vs. your configurable goal, consecutive-day streaks, blocked distractions, completion celebration view, and full local session history.
- **Motivating Shield Overlay (`FocusBlockActivity`)**: Edge-to-edge full-screen shield showing the blocked app, live countdown ring, shielded attempts count, rotating focus quote, and quick-launch pills for your allowed study apps. Includes a safe **Preview Shield** mode.

### 2. Guided Accessibility Setup (Google Play Friendly)
- **3-Step Prominent Disclosure Wizard**: Clearly explains *what* is monitored (only foreground app package names), *what is never read* (no screen text, passwords, messages, or keystrokes), and includes an explicit **"Use Timer Only"** fallback.
- **Android 13–15 "Restricted Setting" Guide**: Collapsible step-by-step instructions with a one-tap **App Info** launcher for sideloaded APKs.
- **Multi-OEM Detection & Live Status Pill**: Verifies both `ACCESSIBILITY_ENABLED` and `AccessibilityManager`, refreshes automatically on `ON_RESUME`, and deep-links directly into Smart Focus AI's Accessibility toggle when supported by the OS.

### 3. Daily Routine & Reminders
- Organize tasks across **Morning**, **Deep Work**, **Afternoon**, and **Evening** sections with quick-start templates, estimated durations, edit/delete actions, and a **"Focus Now"** shortcut that launches the timer directly with the task's label and duration.
- Automatic daily checkbox rollover at midnight plus a manual reset option.
- Dedicated **Daily Focus Reminder** notification channel that persists across device reboots.

### 4. Screen Time & Usage Insights
- On-device Digital Wellbeing analytics across **Daily**, **Weekly**, and **Monthly** views (`queryEvents()` for accurate Daily/Weekly foreground durations, `INTERVAL_WEEKLY` for Monthly).
- Consistent home-launcher filtering across totals, previous-period deltas, and DST-safe 7-day trend bars.
- Deduplicated 90-day local snapshot history, `<1%` share precision, `ON_RESUME` auto-refresh, and manual refresh.

### 5. AI Tutor (Bring Your Own Key)
- Supports **Google Gemini**, **OpenAI**, **Groq**, **OpenRouter**, **Together AI**, and custom **HTTPS** OpenAI-compatible endpoints.
- **Hardware-Backed API Key Encryption**: Stores provider and Tavily API keys using Android Keystore **AES-256-GCM** encryption (`SecurePrefs`) with `android:allowBackup="false"` and backup exclusion rules.
- **Document Study Reader**: Extracts text from **PDF** (page-bounded via PDFBox), **DOCX** (zip-bomb-safe bounded XML parser preserving paragraphs and tables), and **TXT** files up to 15 MB.
- **Image Attachments**: Downscales images off the main thread (max 1280px JPEG, 20 MB input limit) with automatic unreferenced-image garbage collection.
- **Optional Web Search**: Supports **Tavily** search keys (masked in settings, honest error reporting) plus a free **DuckDuckGo Instant Answers** fallback, with tappable verified `http`/`https` source cards.
- **Survives Rotation & Tab Switches**: Powered by `AiTutorViewModel` (`viewModelScope`) and atomic file-based JSON persistence (`filesDir/guru_chats/chats.json`).

---

## Privacy & Permissions

Smart Focus AI is **100% local-first** with no analytics SDKs, no ads, and no first-party backend server. See [PRIVACY_POLICY.md](PRIVACY_POLICY.md) for the complete policy and Google Play Accessibility disclosure.

| Permission | Purpose | Optional? |
|---|---|---|
| `AccessibilityService` (`typeWindowStateChanged` only) | Detects foreground app package name during an active focus session to show the lock shield. `canRetrieveWindowContent="false"`. | Yes (Timer Only mode available) |
| `PACKAGE_USAGE_STATS` | Reads on-device app foreground usage for the Screen Time tab. | Yes |
| `POST_NOTIFICATIONS` | Ongoing timer countdown, session completion alert, and optional daily routine reminder. | Yes |
| `FOREGROUND_SERVICE` / `FOREGROUND_SERVICE_SPECIAL_USE` | Keeps the active focus countdown notification reliable in the background. | Active only while timer runs |
| `RECEIVE_BOOT_COMPLETED` | Re-schedules your daily reminder and reconciles expired focus sessions after reboot. | Automatic |
| `INTERNET` | Used only when you invoke the AI Tutor or Web Search with your chosen provider. | Only when using AI Tutor |

---

## Building from Source

### Prerequisites
- **JDK 17** (Temurin recommended)
- **Android SDK 35** (`platforms;android-35`, `build-tools;35.0.0`)
- **Gradle 8.9** (or Android Studio Ladybug+)

### Commands
```bash
# Run JVM unit tests
gradle testDebugUnitTest

# Run Android Lint checks
gradle lintDebug

# Build debug APK
gradle assembleDebug

# Build R8-minified release APK (unsigned unless signing env vars are set)
gradle assembleRelease
```

### Signed Release Environment Variables
To produce a signed `app-release.apk`, export:
- `ANDROID_KEYSTORE_PATH` — path to your `.jks` / `.keystore` file
- `ANDROID_KEYSTORE_PASSWORD` — keystore password
- `ANDROID_KEY_ALIAS` — upload key alias
- `ANDROID_KEY_PASSWORD` — *(optional)* key password; defaults to `ANDROID_KEYSTORE_PASSWORD`
- `ANDROID_VERSION_CODE` / `ANDROID_VERSION_NAME` — *(optional)* CI version overrides

In GitHub Actions (`.github/workflows/android.yml`), store `ANDROID_KEYSTORE_BASE64`, `ANDROID_KEYSTORE_PASSWORD`, and `ANDROID_KEY_ALIAS` as repository secrets.

---

## Architecture Overview

```text
app/src/main/java/com/smartfocusai/app/
├── MainActivity.kt               # Edge-to-edge host, splash gate, floating bottom nav, routine reminders
├── FocusTheme.kt                 # Obsidian/cyan/emerald Material 3 design tokens & formatters
├── FocusSessionStore.kt          # Single source of truth for timer, monotonic clock, streaks, logs & migration
├── FocusTimerService.kt          # Crash-proof foreground service with interactive notification controls
├── FocusTimerCompleteReceiver.kt # Doze backup completion alarm receiver
├── TimerNotificationReceiver.kt  # Daily focus reminder receiver
├── BootReceiver.kt               # Boot/update reminder reschedule & session reconciliation
├── AccessibilityHelper.kt        # Dynamic cached safe allowlist, multi-OEM detection & Settings deep-links
├── AppBlockerService.kt          # Lightweight TYPE_WINDOW_STATE_CHANGED-only app blocker
├── FocusBlockActivity.kt         # Full-screen motivating shield overlay with preview mode
├── AccessibilitySetupScreens.kt  # 3-step prominent disclosure wizard & Restricted Setting guide
├── FocusHubScreen.kt             # Focus dial, modes, Strict Mode hold-to-end, 6 slots, stats & history
├── RoutineScreen.kt              # Daily routine sections, templates, Focus Now & reminder card
├── DigitalWellbeingUsage.kt      # On-device UsageStats queries, 7-day trend & 90-day snapshots
├── AppIconLoader.kt              # Shared LruCache async app icon decoder
├── SecurePrefs.kt                # Android Keystore AES-256-GCM encrypted preference wrapper
├── AiProviderClient.kt           # Multi-provider AI client, key redaction, HTTPS checks & response parsers
├── GuruDocumentReader.kt         # Zip-bomb-safe DOCX, page-bounded PDFBox & bounded TXT reader
├── GuruWebSearchClient.kt        # Tavily & DuckDuckGo Instant web search client
├── AiTutorStorage.kt             # Atomic JSON chat storage, image downscaling & unreferenced image GC
└── AiTutorPage.kt                # AiTutorViewModel & Jetpack Compose UI (chat, docs, search, settings)
```

---

## License

Licensed under the [MIT License](LICENSE).
