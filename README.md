# Smart Focus AI

[![License: MIT](https://img.shields.io/badge/License-MIT-blue.svg)](LICENSE)
![Platform: Android](https://img.shields.io/badge/Platform-Android%208.0%2B%20(API%2026--35)-3DDC84)
![Language: Kotlin](https://img.shields.io/badge/Kotlin-2.0.21-7F52FF)
![UI: Jetpack Compose](https://img.shields.io/badge/UI-Jetpack%20Compose-4285F4)

**Smart Focus AI** is a privacy-first, open-source Android study app combining a **distraction-blocking Focus Timer (App Shield)** with a **bring-your-own-key (BYOK) AI Study Tutor**, **zero-typo ≤720p textbook diagram & math graph engine**, and **offline English + Hindi OCR**.

---

## Key Features

### Focus & Distraction Shield
- **Focus Timer & Study Routines:** Customizable Pomodoro/deep-work countdowns, streaks, reminders, and local screen-time analytics (optional `UsageStatsManager`, up to 90 days on-device).
- **On-Demand App Shield (`AppBlockerService`):**
  - Never prompts for Accessibility on app launch — requested **only** when starting a Focus Timer.
  - Strictly declared with `canRetrieveWindowContent="false"` (reads only the foreground package name during active timers — zero keylogging, zero text reading).
  - **Pause & Resume** cleanly toggles blocking without bouncing back to permission screens.
  - **Recents Swipe Auto-Disable:** Calls `disableSelf()` automatically when swiped away from Android Recents.
  - Always-safe system packages (Home launcher, keyboard, Phone, SMS, Emergency `112`, Android Settings) are never blocked.
- **Calm Focus Lock Overlay:** Clean Material 3 block screen via `SYSTEM_ALERT_WINDOW`.

### Strictly API-Key-Only AI Tutor (Dec 2026 Active Models)
- **AES-256-GCM Encrypted Keys:** Stored locally with Android Keystore (`allowBackup="false"`). No tracking servers, no ads, no hidden keyless relay proxies.
- **7 Built-In Providers + Custom HTTPS:**
  - **Google Gemini:** `gemini-4-hydrogen`, `gemini-3.8-flash`, `gemini-3.6-flash`, `gemini-3.5-flash-lite`, `gemini-3.1-flash-lite`, `gemini-2.5-flash-lite`
  - **OpenRouter (`:free`):** `nvidia/nemotron-3.5-super-vl:free`, `google/gemma-4-31b-it:free`, `google/gemma-4-26b-a4b-it:free`, `recursive/flint-v1.1:free`, `particle-ai/particle-1:free`, `nvidia/nemotron-3-ultra-550b-a55b:free`, `nvidia/nemotron-3.5-lightning:free`, `nvidia/nemotron-3-nano-omni-30b-a3b-reasoning:free`, `baidu/ernie-5.5-flash-preview:free`, `inclusionai/ling-3.2-flash:free`, `dots-studio/dots-3-note-preview:free`, `openrouter/free`
  - **Groq:** `llama-3.3-70b-versatile`, `qwen/qwen3.8-27b` (vision), `openai/gpt-oss-120b`, `openai/gpt-oss-20b`, `llama-3.1-8b-instant`
  - **Cerebras:** `gpt-oss-120b`, `qwen-3.8-27b` (vision)
  - **Cloudflare Workers AI:** `@cf/meta/llama-4-scout-17b-16e-instruct`, `@cf/qwen/qwen3.8-27b`, `@cf/openai/gpt-oss-20b`, `@cf/openai/gpt-oss-120b`, `@cf/zai-org/glm-4.7-flash`, `@cf/meta/llama-3.3-70b-instruct-fp8-fast`, `@cf/meta/llama-3.2-11b-vision-instruct`
  - **Mistral AI:** `mistral-small-latest`, `mistral-large-latest`, `mistral-medium-latest`, `ministral-14b-latest`, `ministral-8b-latest`, `ministral-3b-latest`
  - **OpenAI:** `gpt-6-luna`, `gpt-6.1-terra`, `gpt-6.2-sol`, `gpt-5.4-mini`, `gpt-4.1-mini`, `gpt-4o-mini`
- **Smart Auto-Select + Live Model Discovery:** Auto-selects the best active model per message (`CHAT`, `VISION`, `DOCUMENT`, `DEEP_REASONING`), auto-retries on quota/errors, auto-migrates retired model IDs to `auto`, and lets you manually tap any active model chip (with `↻ Sync live` `/models` discovery).

### Zero-Typo Study-Only Diagrams & Graphs (≤ 720p)
- Rejects non-educational prompts before spending API credits.
- **16 Native NCERT Vector Diagrams (`720×520` Android Canvas PNG):** Real system fonts + straight dot-anchored leader lines (`Stomata`, `Plant Cell`, `Animal Cell`, `Human Heart`, `Neuron`, `Nephron`, dynamic `Bohr Atom Z=1..20`, `Photosynthesis`, `Water Cycle`, `Flower Parts`, `Electric Circuit`, `Respiratory System`, `Digestive System`, `DNA Double Helix`, `Earth Layers`, `Solar System`) — **0% spelling mistakes**.
- **Exact Math Equation Graphs (`720×540`):** Grid, axes, tick numbers & equation only.
- **Physics Optics Ray Diagrams (`720×480`):** Formula-accurate mirrors, lenses, glass slab & prism.
- **Timelines & Flowcharts (`≤720p`):** LLM JSON blueprint → crisp vector Canvas plates.
- **Text-Free AI Diagrams + Vision-LLM Label Anchoring:** Diffusion models (`Cloudflare FLUX.1-schnell`, `Hugging Face`, `Pollinations`, `OpenRouter`, `Gemini`, `OpenAI`) render clean **unlabeled** 2D line-art; any connected Vision key locates `(x, y)` coordinates so Android Canvas draws exact-spelling system-font callouts.

### Photo Reading, Offline OCR, Docs & Exports
- Full-resolution camera capture with EXIF rotation fix + multi-image support.
- **Offline ML Kit Text Recognition v2** (Latin + Devanagari, bundled for `arm64-v8a` & `armeabi-v7a`, signed release APK `~28.3 MB`).
- Local PDF, DOCX, TXT, Markdown & CSV reader + **PDF / PPTX export** + optional Google Drive/Docs/Sheets/Slides OAuth connectors & optional Tavily web search.

---

## Documentation

- 📖 **[User Guide](USER_GUIDE.md)** — Setup, free API keys, diagram examples & troubleshooting
- 🔒 **[Privacy Policy](PRIVACY_POLICY.md)** — Local-first storage, permissions & third-party disclosures
- ⚖️ **[License (MIT)](LICENSE)** — Open-source license

---

## Tech Stack & Build

- **Min / Target SDK:** `26` (Android 8.0) / `35` (Android 15)
- **Tooling:** AGP `8.7.3`, Kotlin `2.0.21`, Jetpack Compose BOM `2024.12.01`, Gradle `8.9`, R8 + resource shrinking
- **ABIs:** `arm64-v8a`, `armeabi-v7a`

```bash
# Run JVM unit tests & Android Lint
./gradlew testDebugUnitTest lintDebug

# Build debug & release APKs
./gradlew assembleDebug assembleRelease
```

CI workflow (`.github/workflows/android.yml`) runs unit tests, lint checks, and builds debug + signed release APKs via manual `workflow_dispatch`.
