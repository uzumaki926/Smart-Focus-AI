# Smart Focus AI

**Smart Focus AI** is an Android (Kotlin + Jetpack Compose) app that helps you stay focused:

- **Focus Timer + App Blocker** — start a focus session and non-allowed apps are blocked with a full-screen overlay (powered by an Accessibility Service). 6 "allowed app" slots, pause/resume/end, session stats and a completion screen.
- **Daily Routine** — morning/afternoon/evening/night task lists plus an optional **daily reminder notification** (survives reboots).
- **Usage** — daily / weekly / monthly per-app screen-time reports (requires the *Usage Access* permission).
- **AI Tutor** — chat with Google Gemini, OpenAI, Groq, OpenRouter or any OpenAI-compatible custom endpoint; attach photos and PDF/DOCX/TXT documents; optional Tavily-powered web search (falls back to DuckDuckGo).

Min Android 8.0 (API 26) · target API 35 · Compose UI · No analytics, no developer server.

---

## Building the APK

Requirements: **JDK 17** and the Android SDK (platform 35). The Gradle **8.9**
wrapper (`./gradlew`) is included, so no separate Gradle install is needed:

```bash
./gradlew assembleDebug assembleRelease
# outputs:
#   app/build/outputs/apk/debug/app-debug.apk
#   app/build/outputs/apk/release/app-release.apk   (signed, see below)
```

Prebuilt APKs are also published to the [`apk-builds`](https://github.com/uzumaki926/Smart-Focus-AI/tree/apk-builds)
branch and to the workflow run artifacts on every CI build.

### Continuous integration

`.github/workflows/android.yml` builds both APKs on every push to `main` and on manual `workflow_dispatch`, and uploads them as workflow artifacts (open the run → *Artifacts*).

Release signing is configured from these repository **secrets**:

| Secret | Meaning |
|---|---|
| `ANDROID_KEYSTORE_BASE64` | Base64 of your `.jks` upload keystore |
| `ANDROID_KEYSTORE_PASSWORD` | Keystore password (also used as key password) |
| `ANDROID_KEY_ALIAS` | Key alias inside the keystore |

Generate the base64 with: `base64 -w0 my-upload.jks`

---

## Privacy

The full privacy policy lives in [PRIVACY_POLICY.md](PRIVACY_POLICY.md). Short version:

- **No developer server, no analytics, no telemetry.** All focus/routine/usage data stays on the device.
- AI Tutor API keys and chat history are stored locally and are **excluded from Android backups**.
- Messages/photos/documents you send in AI Tutor go **directly from your device to the AI provider you configured** (Gemini / OpenAI / Groq / OpenRouter / custom).
- The Accessibility service only identifies the foreground app **while a focus session is active** so blocking can work — no keylogging, no message reading, nothing is uploaded.

---

## Permissions

| Permission | Why |
|---|---|
| Accessibility Service | Detect foreground app during a focus session to block non-allowed apps |
| Usage Access | Per-app screen-time for the Usage report (optional) |
| Notifications | Focus timer, session complete, daily reminder |
| Foreground Service (special use) | Keeps the focus timer running with a persistent notification |
| Internet | AI Tutor and Web Search only |
| Receive Boot Completed | Re-arms the daily reminder after reboot |

---

## Project layout

```
app/src/main/java/com/smartfocusai/app/
├── MainActivity.kt              # app shell, Focus/Routine/Usage pages, alarm scheduling
├── FocusHubPage / ...           # (inside MainActivity.kt) focus session UI
├── FocusTimerService.kt         # foreground countdown timer + session history
├── AppBlockerService.kt         # accessibility service that enforces blocking
├── FocusBlockActivity.kt        # full-screen "app blocked" overlay
├── AccessibilityHelper.kt       # focus-session state machine + stats
├── TimerNotificationReceiver.kt # daily reminder notification
├── BootReceiver.kt              # re-arms the daily reminder after reboot/update
├── DigitalWellbeingUsage.kt     # usage-stats reports
├── AiTutorPage.kt               # AI tutor UI + provider API client
├── GuruWebSearchClient.kt       # Tavily / DuckDuckGo search client
└── GuruDocumentReader.kt        # PDF / DOCX / TXT text extraction
```

## Development notes

- Two session-state stores exist on purpose: `focus_timer_state` (countdown service) and `smart_focus_mode_state` (blocking/stats). The Focus screen polls both every 500 ms and self-heals if the timer service dies mid-session.
- Unit tests are not yet set up (`app/src/test`); the purest test targets are `AccessibilityHelper`, `scheduleDailyNotification` and the JSON log parsing.
- Report bugs via GitHub issues.
