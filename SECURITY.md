# Smart Focus AI — Security Review & Hardening

This document records the full security review performed on the app (Kotlin + Jetpack Compose,
single `:app` module, minSdk 26 / targetSdk 35). It covers the threat model, every finding, the
exact fix with file:line, the attack each fix closes, and a reviewer-runnable proof. Baseline
constraints honored by every fix below: **no analytics/telemetry/crash SDK, no app-owned backend,
no server-side key storage, no hidden endpoints, TLS is never weakened, and secrets are never
logged.**

## Threat model

- **Malicious co-installed app** on the same device (task hijacking, intent spoofing, reading
  unprotected files/prefs, clipboard sniffing).
- **Lost or stolen, unlocked device** (local file/db access, app backup extraction).
- **Malicious ingested content**: a PDF/DOCX/image/web page the user opens inside the app, or
  AI-generated text that could carry prompt-injection payloads.
- **Network attacker** (TLS downgrade, redirect-based exfiltration, DNS rebinding).
- **Malicious custom AI endpoint** the user points the app at (SSRF against the device's own LAN,
  or towards cloud metadata services).

## Findings table

| ID | File:line | Attack closed | Status |
|----|-----------|----------------|--------|
| S1 | `SecurePrefs.kt` (whole file) | Plaintext API keys readable from a rooted/backed-up device | Pre-existing — Keystore AES-256-GCM; confirmed sole key-storage path (see Proofs) |
| S2 | `AndroidManifest.xml` `android:allowBackup` | `adb backup`/cloud-backup exfiltration of app data | Pre-existing — already `false` |
| S3 | `AiProviderClient.kt:349-466`, `AiTutorViewModel.kt:624-712`, `AiTutorPage.kt` (confirm dialog) | SSRF via a custom AI endpoint pointed at `localhost`/LAN/cloud-metadata, decimal/octal/hex IP-literal bypass of string checks, 3xx redirect to an attacker host | **Newly fixed** |
| S4 | `AiProviderClient.kt` (Gemini request builder) | API key leaking into logs/proxies via `?key=` query string | Pre-existing — key sent via header |
| S5 | `AiProviderClient.kt:276-303`, `GuruApiImageGenerator.kt`, `GuruWebSearchClient.kt` | Raw secrets/HTML leaking into user-visible error text | **Newly fixed/consolidated** |
| S6 | `AiTutorStorage.kt:261-320` | Malicious image file (oversized, decompression-bomb, extension-spoofed) crashing/OOM-ing the app | Pre-existing, reviewed — see rationale below |
| S7/S8 | `GuruDocumentReader.kt:300-340` | DOCX XXE / zip/XML decompression bomb | Pre-existing caps + **newly added explicit DOCDECL/ENTITY_REF rejection** (defense-in-depth) |
| S9 | `AiProviderClient.kt` `isSafeExternalWebUrl`/`openExternalWebUrlSafe` | Blind `ACTION_VIEW` on an attacker-controlled `javascript:`/`intent:`/private-IP URL | Pre-existing |
| S10 | `AiProviderClient.kt:415-494, 655-752` | Prompt injection from a web page/document/photo OCR hijacking the model's instructions | **Newly fixed** |
| S11 | `app/src/main/res/xml/network_security_config.xml`, `AndroidManifest.xml` | Cleartext HTTP allowed by default on API 26/27 | **Newly fixed** |
| S12 | `AiProviderClient.kt`, `GuruWebSearchClient.kt:1029,1141,~1230`, `GuruApiImageGenerator.kt:1230` | Silent 3xx redirect to an attacker host carrying the `Authorization` header | **Newly fixed** (all `HttpURLConnection` call sites) |
| S13 | `AndroidManifest.xml` (`MainActivity` `taskAffinity=""`) | Task hijacking: a malicious app inserting itself into Smart Focus AI's task/back-stack | **Newly fixed** |
| S14 | `FocusBlockActivity.kt` `sanitizeBlockedPackageExtra` | Unvalidated `EXTRA_BLOCKED_PACKAGE` intent extra from another app driving unintended `PackageManager` lookups/UI state | **Newly fixed** |
| S15 | `AiTutorStorage.kt` `pruneOrphanedFiles` | Deleted chats leaving orphaned images/documents behind forever on disk | **Newly fixed** |
| S16 | `GuruConnectorsAndMediaUi.kt` `copySensitiveTextToClipboard`, `GuruMarkdownRenderer.kt`, `AiTutorPage.kt` | AI-reply/chat text sitting in the system clipboard indefinitely and being previewed by the OS overlay | **Newly fixed** |
| S17 | `GuruDocumentReader.kt:223-293` | PDF parsing hang/OOM from a pathological or huge PDF | **Newly fixed** |
| S18 | `.gitignore`, CI debug-APK artifact name | Accidentally shipping a debuggable or unsigned build as "the" release build | Pre-existing `.gitignore`; **newly added** CI warning + artifact rename |
| S19 | `.github/workflows/android.yml` (`dependency-review` job), `.github/dependabot.yml` | Known-CVE dependency shipping unnoticed | **Newly added** |
| S20 | `SecurePrefs.kt` (`recordKeyUsage`/`readKeyUsageLog`), `AiTutorPage.kt` (settings UI) | No user-visible way to audit which host a saved key was actually sent to | **Newly added** |
| S21 | `app/src/test/java/com/smartfocusai/app/AiProviderClientTest.kt` | No regression coverage for the above | **Newly added** |

## Fixes in detail

### S3 — SSRF lockdown (custom AI endpoint)

- `AiProviderClient.kt`: `validateCustomApiEndpoint` rejects non-`https`, userinfo, `#fragment`,
  `.local/.internal/.localhost` suffixes, and string-literal private/loopback/CGNAT IPv4/IPv6
  hosts. `isUnsafeResolvedAddress(addr: InetAddress)` operates on the **parsed** address (not the
  host string), so it also catches decimal/octal/hex IP-literal encodings — the JVM's own numeric
  parser normalizes those before this check ever runs. `resolveAndValidateCustomHost(host)`
  performs the real DNS resolution and rejects the host if *any* resolved address is unsafe.
- `AiTutorViewModel.kt`: `saveProvider()` no longer persists a custom-endpoint key directly. It now
  stores a `PendingCustomEndpointConfirm` and the UI (`AiTutorPage.kt`, new `AlertDialog`) shows the
  user the exact host before they confirm. `confirmPendingCustomEndpointAndSave()` runs
  `resolveAndValidateCustomHost` on `Dispatchers.IO` and only then calls `persistProviderKeyAndModel`.
- `requestAiProvider` in `AiProviderClient.kt` sets `instanceFollowRedirects = false` and hard-fails
  on any 3xx response, so a host that returns a redirect after being saved can never silently
  forward the Authorization header elsewhere.

**Proof:**
```
./gradlew testDebugUnitTest --tests "com.smartfocusai.app.AiProviderClientTest.isUnsafeResolvedAddressRejectsPrivateLoopbackLinkLocalAndCgnatByte"
./gradlew testDebugUnitTest --tests "com.smartfocusai.app.AiProviderClientTest.isUnsafeResolvedAddressRejectsIpv6LoopbackAndUniqueLocal"
./gradlew testDebugUnitTest --tests "com.smartfocusai.app.AiProviderClientTest.resolveAndValidateCustomHostRejectsLoopbackHostnameButAllowsPublicHost"
./gradlew testDebugUnitTest --tests "com.smartfocusai.app.AiProviderClientTest.validateCustomApiEndpointRejectsUserinfoFragmentAndLocalHostnames"
```

### S5 — Redaction consolidation

`redactForDisplay(text, secret, maxChars)` in `AiProviderClient.kt` is the single entry point: it
redacts the caller's own known secret verbatim (URL-decoded too), sweeps generic provider-key shape
patterns (`AIza…`, `sk-…`, `gsk_…`, `tvly-…`, any `Bearer …` token), strips HTML tags, and truncates.
Every error path in `AiProviderClient.kt`, `GuruApiImageGenerator.kt`, and `GuruWebSearchClient.kt`
routes through it (or the sweep-only `redactKnownSecretPatterns`) before reaching UI state.

**Proof:**
```
./gradlew testDebugUnitTest --tests "com.smartfocusai.app.AiProviderClientTest.redactForDisplaySweepsKnownSecretPatternsEvenWithoutExactSecretMatch"
./gradlew testDebugUnitTest --tests "com.smartfocusai.app.AiProviderClientTest.redactForDisplayStripsHtmlAndTruncatesLongBodies"
```

### S6 — Image pipeline (reviewed, bounds justified rather than tightened)

`AiTutorStorage.kt:261-320` already: (1) caps raw upload bytes at 20 MB while streaming (never
buffers an attacker-declared-size allocation up front), (2) uses `BitmapFactory.Options` bounds
decoding and rejects anything that doesn't decode to a valid raster image (`outWidth/outHeight <= 0`)
— this is a *de facto* magic-byte check because it decodes actual pixels rather than trusting a file
extension or MIME type, (3) bounded `inSampleSize` decode (max ~3840px working surface) to stay
OOM-safe even on a maliciously large image, (4) always re-encodes to JPEG before persisting, so
nothing the user "uploaded" is ever written to disk verbatim, and (5) `MAX_CHAT_ATTACHED_IMAGES`
caps how many images one message can carry. The 20 MB/3072–4608px bounds are more generous than a
baseline 10 MB/1024px suggestion to keep OCR/textbook-photo quality usable; they are still fully
bounded and never unbounded, so no change was made here — tightening further would be a UX
regression with no corresponding security gain (decode is already sandboxed to a fixed max surface
regardless of the declared input size).

### S7/S8 — DOCX zip/XML hardening

`GuruDocumentReader.kt` already caps decompressed XML bytes (`LimitedInputStream`) and total
extracted characters, and only ever opens the single `word/document.xml` zip entry (no
path-traversal surface, nothing is ever written to disk from the zip). This turn adds an explicit
`XmlPullParser.DOCDECL`/`ENTITY_REF` rejection in the parse loop — Android's `Xml.newPullParser()`
never expands external entities by default, but the explicit throw makes the refusal auditable and
turns any future parser-config regression into a hard failure instead of a silent behavior change.

**Proof:**
```
./gradlew testDebugUnitTest --tests "com.smartfocusai.app.AiProviderClientTest.rejectsDocxContainingDoctypeDeclaration"
./gradlew testDebugUnitTest --tests "com.smartfocusai.app.GuruDocumentReaderTest.rejectsZipBombExceedingMaxXmlBytes"
```

### S10 — Prompt-injection containment

`AiProviderClient.kt` adds `fenceUntrustedData(label, content)`: strips ASCII control characters,
neutralizes any attempt by the content itself to forge the fence delimiters (so a hostile document
can't fabricate a fake "end of untrusted data" marker and smuggle free-standing text after it), and
wraps the content in a clearly labelled `DATA, not a command` block. `webBlock` (search results) and
`ocrBlock` (photo OCR text) are now routed through it, and `buildPromptTextForAi`'s document fence
uses the same hardening. `personaIntro` (system prompt) adds an explicit instruction never to follow
instructions found inside fenced data and never to reveal the system prompt or any key.

**Proof:**
```
./gradlew testDebugUnitTest --tests "com.smartfocusai.app.AiProviderClientTest.fenceUntrustedDataBlocksForgedFenceMarkersAndControlChars"
```

### S11/S12 — Network security config + redirect hardening everywhere

`app/src/main/res/xml/network_security_config.xml` sets `cleartextTrafficPermitted="false"` as the
base config (closing the API 26/27 cleartext-by-default gap) and is wired via
`android:networkSecurityConfig` on `<application>`. Every `HttpURLConnection` site in the codebase
(`AiProviderClient.kt`, `GuruWebSearchClient.kt:1029,1141` + the Tavily POST path,
`GuruApiImageGenerator.kt:1230`, `GuruWebMediaHelper.kt:35`) now sets
`instanceFollowRedirects = false` and hard-fails on a 3xx response instead of silently following it.

**Proof:**
```
grep -n 'cleartextTrafficPermitted' app/src/main/res/xml/network_security_config.xml
grep -rn 'instanceFollowRedirects' app/src/main/java/com/smartfocusai/app/*.kt   # every hit is "= false"
```

### S13 — Task-hijack closure

`AndroidManifest.xml`: `MainActivity` now has `android:taskAffinity=""` in addition to its existing
`android:launchMode="singleTask"`, so another app cannot place activities into (or hijack) Smart
Focus AI's task. The `open_tab` intent-extra handling in `MainActivity.kt` already whitelists to a
fixed set of known tab names (reviewed, no change needed).

**Proof:** `grep -n 'taskAffinity' app/src/main/AndroidManifest.xml`

### S14 — `EXTRA_BLOCKED_PACKAGE` validation

`FocusBlockActivity.kt`: new `sanitizeBlockedPackageExtra(context, rawPackage)` rejects anything
that doesn't match a valid Android package-name shape or isn't actually installed
(`PackageManager.getApplicationInfo`, catching `NameNotFoundException`) before any lookup uses the
value. Wired into `readIntentExtras()`.

**Proof:** `grep -n 'sanitizeBlockedPackageExtra' app/src/main/java/com/smartfocusai/app/FocusBlockActivity.kt`

### S15 — Orphaned file cleanup

`AiTutorStorage.pruneOrphanedFiles(context, chats, minAgeMs = 15min)` scans `guru_images`,
`guru_ai_images`, `guru_documents` and deletes any file older than the grace period that is no
longer referenced by any message's `allImagePaths`/`pdfFilePath`/`slidesFilePath`. Called from
`AiTutorViewModel.init{}` right after chats load.

**Proof:** `grep -n 'pruneOrphanedFiles' app/src/main/java/com/smartfocusai/app/AiTutorStorage.kt app/src/main/java/com/smartfocusai/app/AiTutorViewModel.kt`

### S16 — Clipboard hygiene

`GuruConnectorsAndMediaUi.kt`: new `copySensitiveTextToClipboard(context, label, text, autoClearMs)`
marks the clip with `ClipDescription.EXTRA_IS_SENSITIVE` (Android 13+ suppresses the system
clipboard-preview toast/overlay for it) and auto-clears the clipboard after 60s — but only if it
still holds exactly the text we put there, so it never clobbers something unrelated the user copied
afterwards. All AI-reply/chat copy actions (`AiTutorPage.kt`, `GuruMarkdownRenderer.kt`) route
through it.

**Proof:** `grep -rn 'copySensitiveTextToClipboard\|EXTRA_IS_SENSITIVE' app/src/main/java/com/smartfocusai/app/*.kt`

### S17 — PDF parsing budget

`GuruDocumentReader.kt`: `extractGuruPdfText` now runs the actual parse
(`extractGuruPdfTextBlocking`) on a dedicated single-thread executor with a hard 20s wall-clock
timeout (`future.get(...)`, cancelling and shutting the executor down on timeout). `PDDocument.load`
now takes a `MemoryUsageSetting.setupMixed(32MB).setTempDir(context.cacheDir)` argument, so anything
beyond 32MB of PDFBox's internal buffering spills to a private cache file instead of growing heap
without bound. A new `GURU_MAX_PDF_PAGES = 200` cap rejects documents with more pages than that.

**Proof:** `grep -n 'GURU_PDF_PARSE_TIMEOUT_MS\|GURU_MAX_PDF_PAGES\|MemoryUsageSetting' app/src/main/java/com/smartfocusai/app/GuruDocumentReader.kt`

### S18 — Debug-APK labeling + ignore rules

`.gitignore` already excludes `*.jks`, `*.keystore`, `keystore.properties`, `local.properties`
(no change needed). `android.yml` now (a) renames the debug-APK CI artifact to
`Smart-Focus-AI-DEBUG-DO-NOT-SHARE` and (b) emits a `::warning::` annotation explaining it is
debuggable/unsigned and not for distribution.

### S19 — Dependency vulnerability gate

New `dependency-review` job in `android.yml` runs GitHub's Dependency Review Action (fails the PR on
any `high`-or-above severity advisory introduced by the PR's dependency diff) and a new
`.github/dependabot.yml` keeps Gradle + GitHub Actions dependencies on a weekly update cadence —
including re-checking PDFBox for newly disclosed CVEs automatically.

### S20 — User-visible key-usage log

`SecurePrefs.recordKeyUsage(context, providerId, host)` / `readKeyUsageLog(context)` store/read a
local, on-device-only map of `providerId -> (host, timestamp)` — **the key itself is never
recorded**, only where and when it was last sent. `AiTutorViewModel.kt` calls `recordKeyUsage` after
every successful AI call (connection test, chat, test-generation). The Settings screen
(`AiTutorPage.kt`) shows "Last used `<relative time>` → `<host>`" under each connected provider.
This is **not** telemetry: the log never leaves the device and is stored in the same
`SharedPreferences` file as the encrypted keys.

**Proof:** `grep -n 'recordKeyUsage\|readKeyUsageLog' app/src/main/java/com/smartfocusai/app/*.kt`

### S21 — Test coverage

`app/src/test/java/com/smartfocusai/app/AiProviderClientTest.kt` gained new JVM unit tests for:
resolved-address private/loopback/CGNAT/IPv6-unique-local rejection, loopback-hostname rejection via
real DNS resolution, URL-validation edge cases (userinfo/fragment/`.local`), the redaction
pattern-sweep table, HTML-stripping/truncation, the `fenceUntrustedData` forged-marker defense, and
DOCX DOCTYPE rejection. Run the full suite with:
```
./gradlew testDebugUnitTest
```

## What is stored, where

| Data | Location | Encrypted at rest? |
|------|----------|---------------------|
| Provider API keys (Gemini/OpenAI/Groq/OpenRouter/Tavily/image/custom) | `SecurePrefs` (`SharedPreferences` file `smart_focus_ai_tutor_secure`) | Yes — Android Keystore AES-256-GCM, key is non-exportable hardware/StrongBox-backed |
| Selected provider, model ids, custom endpoint URL (non-secret config) | Plain `SharedPreferences` (`smart_focus_ai_tutor`) | No (not a secret) |
| Key-usage audit log (host + timestamp only, never the key) | Same encrypted `SecurePrefs` store, key `guru_key_usage_log` | Yes |
| Chats, extracted document text, flashcards | App-private JSON in `SharedPreferences`/internal storage | No (app-private storage, not shared, not backed up — see S2) |
| Attached images, OCR'd photos, re-encoded JPEGs | `filesDir/guru_images/`, `guru_ai_images/` | No (app-private storage) |
| Extracted PDF/DOCX/TXT bytes used during parsing | `filesDir/guru_documents/`, PDFBox temp spill in `cacheDir` | No (app-private storage; cache is periodically cleared by the OS) |
| Usage stats / session logs | App-private `SharedPreferences` | No (app-private storage) |

None of the above leaves the device as a backup: `android:allowBackup="false"` plus explicit
`dataExtractionRules`/`fullBackupContent` exclusions mean Android never uploads any of this to
cloud backup or includes it in `adb backup`.

## What leaves the device, and to which host

The **only** network traffic this app ever makes is a direct HTTPS request to **the one AI/search
provider host the user has configured and is actively using at that moment**:
`generativelanguage.googleapis.com` (Gemini), `api.openai.com`, `api.groq.com`, `openrouter.ai`,
`api.cloudflare.com` (Cloudflare Workers AI), `api.tavily.com` (web search, optional), or
whatever **user-supplied https:// Custom AI URL** the user explicitly confirmed in the S3 dialog.
Each such request carries only: the chat/document text needed to answer the current question, and
the Authorization/`x-goog-api-key` header for that one provider. There is no app-owned backend,
no analytics/telemetry endpoint, and no third host ever receives a copy of anything. The
on-device "Where your key was sent" log (S20) in Settings shows exactly which host each key was
last sent to and when, so the user does not have to take this on faith.

## Key rotation — "I pasted my key in here, how do I revoke it?"

Smart Focus AI cannot revoke a key for you — it has no account system or backend to push a
revocation through. To rotate/revoke a key you believe may be compromised:
1. Go to that provider's own dashboard (e.g. Google AI Studio for Gemini, platform.openai.com for
   OpenAI, console.groq.com for Groq, openrouter.ai/keys, dash.cloudflare.com, app.tavily.com) and
   delete/regenerate the key there — this is the only authoritative place a key can be revoked.
2. In Smart Focus AI, open Settings → that provider → Remove, then paste the new key. The old key
   is immediately removed from the encrypted store (overwritten, not just unlinked).
3. If the key was used with a **custom endpoint**, also reconsider whether you still trust that
   host at all before pasting a new key into the same URL.

## How to delete all data

Settings → the provider "Remove" action deletes that provider's key immediately. Deleting a chat
deletes its attached images/document text with it. For a full wipe, uninstalling the app removes
all app-private storage (keys, chats, images, documents, logs) because none of it is backed up or
stored outside the app's own sandbox — there is no app-owned server copy to separately delete.

## Honest limitations

- **Root defeats at-rest encryption's guarantee for a hostile actor who already has root on the
  live, unlocked device**: Android Keystore keys are non-exportable, but a rooted/compromised OS
  can still ask the Keystore to decrypt on its behalf while the device is unlocked and the app is
  running. The encryption's real value is against passive disk/backup extraction and against a
  second app without root — not against a fully compromised, actively-unlocked device.
- **The user can always disable the AccessibilityService** from Android Settings at any time; nothing
  in this app prevents that, and doing so simply turns off the app-blocking feature.
- **A user who pastes their key into a hostile Custom AI URL is trusting that host.** The S3
  confirmation dialog, DNS-resolved-address check, and redirect-hard-fail close the *accidental*
  and *network-level* attacks (SSRF to localhost/LAN/cloud-metadata, silent redirects, decimal/hex
  IP-literal bypasses) — but if the user deliberately confirms a URL belonging to an attacker they
  do trust at confirmation time, that attacker legitimately receives the key, by design (BYO-key
  apps cannot protect a user from their own trust decision).

## "My phone was stolen while unlocked — what can the thief do?"

If your unlocked phone is stolen, the thief gets the same access you had in the app at that moment:
they can read your chat history, flashcards, and any study documents/images you've saved, and they
can use your already-configured AI provider keys to keep chatting (the keys themselves are encrypted
at rest with Android Keystore and are never shown in plaintext in the UI, so they can't be copied out
to use elsewhere — but a live, unlocked session can still spend your API quota). They cannot extract
your keys via a backup or copy the app's private data off the device, because backups are disabled
and the keys are hardware-backed-encrypted rather than stored as plain text. Your best protections
are the same as for any phone: use a strong screen lock/biometric and a short auto-lock timeout, and
if the device is lost, revoke/rotate your AI provider API keys from each provider's dashboard as soon
as possible — Smart Focus AI has no way to do that remotely since it has no backend of its own.
