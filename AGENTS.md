# AGENTS.md — Venom Ai (`com.venomai.free`)

> ## PERMANENT BUILD & RELEASE RULE (EFFECTIVE IMMEDIATELY — DEBUG APK ONLY)
> These rules supersede all older `assembleRelease` / `VenomAi-release.apk` / `lintDebug` / `/storage/emulated/0/Venom Ai` instructions below until the user explicitly asks to re-enable Release builds:
> 1. **Debug APK ONLY:**
>    - Build, upload, and publish **ONLY** the Debug APK (`VenomAi-debug.apk` / Actions artifact `VenomAi-debug-apk`).
>    - Do **NOT** run `assembleRelease`, upload `VenomAi-release-apk`, or publish Release APKs until the user explicitly asks to re-enable Release builds.
> 2. **Fast ~3-Minute Build Target (`.github/workflows/build-release.yml`):**
>    - Run `gradle testDebugUnitTest assembleDebug -PVENOM_GITHUB_OWNER="${{ github.repository_owner }}" -PVENOM_GITHUB_REPO="venom-ai-releases" --build-cache --parallel --stacktrace --no-daemon`.
>    - Skip `lintDebug` on routine Debug builds (`if: false`).
>    - Keep `ci-pr.yml` removed (do **NOT** re-add it unless the user explicitly asks).
> 3. **Permanent Signing (No Update Conflicts):**
>    - Keep `buildTypes.debug` in `app/build.gradle.kts` signed with the permanent `venom-release.jks` CI keystore (`signingConfigs.getByName("release")` whenever `storeFile != null`) so every future in-app Debug APK update installs cleanly without package conflict errors.
> 4. **Version & Local Download Path:**
>    - Always bump `versionCode` and `versionName` strictly **above** the highest existing Git tag / `main` version before publishing.
>    - Local download path convention for Termux pulls: `/storage/emulated/0/AAVENOM DEBUG/`.
> 5. **Hard Safety Guardrails:**
>    - Zero local Termux Gradle builds (GitHub Actions CI only).
>    - Never touch locked directories: `whatsapp/`, `whatsapp-bridge/`, `admin-panel-whatsapp/`.
>    - Never force-push `main`.
>    - Keep `VenomViewModel.kt` strictly under `4,000` lines.

> **7-Screen Premium Material 3 Glass UI Upgrade + Image Details Scrolling Fix (`feat/agy-reference-ui-redesign`)**
> - **Image Details Bottom Sheet Fix (`TaskMediaModals.kt`):** Fixed header row (`Details` + circular `ic_close`) moved outside the scroll container, drag handle + hairline divider, constrained sheet height (`heightIn(max = 80% screenHeight)`), real `navigationBarsPadding()` + `rememberRealSystemBarInsets()` bottom clearance (`+ 16.dp`), and GCD-computed `Aspect Ratio` alongside `Prompt`, `Mode`, `Model`, `Resolution`, `File Size`, `Date`, `Format`, `File name`, `Engine`, `Effort`, and `Location`.
> - **7-Screen Glass UI Upgrade (`AgyPremiumGlassComponents.kt`, `AgyReferenceScreens.kt`, `AgyRulesManagerScreen.kt`, `TaskAgentSettingsScreen.kt`):**
>   - Shared live `System | Light | Dark` glass card (`AgyGlassCard`), section header (`AgyGlassSectionHeader`), and vector-only empty state (`AgyGlassEmptyState`).
>   - **Main Menu (`AgyPremiumMenuHub`)**, **Account Profile (`AgyAccountProfileCard`)**, **Usage (`AgyUsageReferenceScreen` animated circular rings + honest `"Quota unavailable"` state + refresh CTA + real Google Manage/Upgrade link)**, **Appearance (`AgyPremiumAppearanceScreen` mini live `System | Light | Dark` preview cards)**, **Permissions (`AgyPremiumPermissionsScreen` status banner + 2-way `settings.json` sync + Full Access warning toggle + safety guards)**, **Rules (`AgyRulesManagerScreen` search bar + total/active/paused counts + `.md`/`.md.disabled` Enable/Disable toggle + scrollable editor + empty state)**, and constrained heights across `AgyTurnActivitySheet`, `AgyProjectPickerBottomSheet`, `AgyShieldPermissionDialog`, and Model Picker sheet.

> **Edit Image (AI) Bottom Composer Insets & Circular Send Fix (`feat/agy-reference-ui-redesign`)**
> - **Edge-to-Edge Dialog Insets + Multi-Line Composer (`ImageStudioToolOverlays.kt`):** Enforced `WindowCompat.setDecorFitsSystemWindows(window, false)` on the `DialogWindowProvider` window with real `WindowInsets` (`statusBars`, `navigationBars`, `tappableElement`, `ime`) + `ViewCompat`/Activity decorView root-inset fallback (`bottom = maxOf(ime, nav) + 12.dp`). Upgraded `"Describe general edits..."` to auto-expanding `maxLines = 4` styled with live `UiDesignTheme` / `VenomColors` tokens, and replaced the text `"Send"` button with a compact `46.dp` circular icon-only `ic_arrow_up_send` button featuring a loading spinner + double-tap lock (`isSending`).

> **Bento Split-Card Dashboard Home Header (`v1.0.421`, Build `422` — `ui/home-header-bento-split`)**
> - **Style B Bento Split-Card Header (`VenomHomeHeroHeader.kt`, `HomeScreen.kt`):** Clean 1-line top bar (`Menu` · `VENOM AI` · compact `40dp` `Shortcuts`, `Live Camera`, `Settings`) plus 2 symmetrical Bento mini-cards (Left: live dot + status/timer + Active Model + Owner Lock/Barge-In; Right: Plan/Quota + animated horizontal gradient progress bar + compact `GF`, `Alarm`, `ADMIN` tags). Auto-adapts to System/App theme (Light Clay Pastel ↔ Dark Obsidian Glass).

> **Enterprise Navigation & Render Speed Patch (`v1.0.420`, Build `421` — `perf/enterprise-navigation-speed`)**
> - **140ms Directional `AnimatedContent` Router (`NavigationTransitionPolicy.kt`, `MainActivity.kt`):** Replaced sluggish 300ms `Crossfade` with crisp 140ms directional Slide + Fade (`FastOutSlowInEasing`, forward right-to-left on drill-down, backward left-to-right on back, clean fade from Splash) and tightened `MainTab` switching to 120ms.
> - **Zero Root Recomposition Storm (`MainActivity.kt`):** Moved 12 screen-scoped `collectAsStateWithLifecycle()` collectors (`venomMoodState`, `telegramState`, `youtubeState`, `backupRestorePhase`, `taskAgentState`, `imageGenerate*`, `transcript*`) out of `VenomRootApp` root into their exact `when (screen)` / `when (tab)` branches so background state updates never recompose unrelated screens.
> - **Zero Main-Thread IPC/Disk Freeze (`VenomLabScreen.kt`):** Moved synchronous repository `init(...)` and Android system IPC checks (`isServiceEnabled`, `canDrawOverlay`, `isKeyboardEnabledInSystem`, `isKeyboardSelectedAsDefault`) off composition/Main thread into `LaunchedEffect(showHumanControlStudio) { withContext(Dispatchers.IO) { ... } }`.

> - **Enterprise Global Haptics Engine (`VenomHaptics.kt`, `GlassComponents.kt`, `SettingsScreen.kt`, `MainActivity.kt`):** Added low-latency native tactile micro-taps (`TICK`, `CLICK`, `TOGGLE`, `CONFIRM`, `REJECT`, `LONG_PRESS`) across Bottom Bar tabs, Live Orb, GlassCard/GlassIconButton, Chat/Task send & delete actions, plus a RAM-backed Settings master toggle (`Haptic Feedback`) and moved `SettingsScreen.kt` Accessibility/Notification IPC checks off Main thread into `Dispatchers.IO`.

> **Latest Source-Code Reconciliation (Synced for `v1.0.340`, Build `341`)**
> - **RTDB Contract Rule (LOCKED):** Canonical schema lives in `docs/rtdb_contract.json` (`v1.1.1`, synced with `venom-ai-admin/docs/rtdb_contract.json`). Always read it first and update it in the same commit whenever any RTDB path/field changes.
> - **Venom Lab Full-Screen Studios:** `Venom Keyboard Studio`, `Venom Skills Studio` (`v1.0.325`), `Admin GitHub Ops` (`v1.0.329`), `Venom Notes Studio` (`v1.0.331`–`v1.0.333`), `Diagnostics & Health Lab` (`v1.0.337`), and `Voice Macros Studio` (`v1.0.339`).
> - **Recent Core Hardening:** Strict fail-closed 5-sample **Owner Voice ID / Voice Guardian** + fast `320ms` gate & UI/ViewModel **typed-chat lock** (`v1.0.326`, `v1.0.328`), UI/badge wrap polish (`v1.0.327`), **100% `@Serializable` ProGuard coverage** (`v1.0.336`), real bounded **multi-level `NavigationBackStack` + `SectionScaffold` scroll restoration** (`v1.0.338`), and safe ML Kit `TextRecognizer` close (`v1.0.339`).
> - **Tools & Tests:** **85 declared AI tools** (`docs/TOOLS.md`), **77 unit test files / 378 `@Test` methods** verified on GitHub Actions CI (Debug-only since `v1.0.382`: `testDebugUnitTest assembleDebug --build-cache --parallel --stacktrace --no-daemon`).

> **Current Source-Code Reconciliation (Synced for `v1.0.115`, Build `116` — Phase 2 Complete)**
> - **Phase 2 Orbs (`OrbStyle.kt`, `PremiumOrbRenderers.kt`, `VenomOrb.kt`, `CustomizationScreen.kt`):** **30 total Orbs** (**8 Free** unlocked on all plans + **22 Paid-Only PRO** AGSL `RuntimeShader` API 33+ / 60fps Canvas Orbs with strict Free lock, Upgrade Plan dialog, voice switching via existing `change_orb` tool without duplicating tools, and auto-fallback to `neon_pulse` on expiry).
> - **UI/UX Layout & Header Invariants (CRITICAL — DO NOT BREAK):**
>   - Every top header `Row` (`HomeScreen.kt`, `ChatScreen.kt`, and sub-screens) MUST apply `Modifier.weight(1f)` to its title/status/model `Column`/`Row` AND `maxLines = 1, overflow = TextOverflow.Ellipsis` on all dynamic title/model labels so right-corner action buttons (`ClayCircleIconButton(ic_settings)`, `ic_trash`, and the Live timer pill) NEVER get squished into a thin line or pushed off-screen on narrow phones.
>   - Header model badges MUST use `VenomPresets.shortModelDisplayName(...)` (e.g., `Gemini 4 Live`, `Gemini 3.8 Live`, `Gemini 2.5 Native`, `Gemini 3.1 Flash`) instead of raw 45-char API IDs so the badge stays readable on a single line alongside the timer and Settings icon.
> - **Total Tools:** **41 declared AI tools** (`33` device/memory/Phase-1 utility tools in `GeminiLiveClient.kt` + `8` approved app tools in `AppToolRegistry.kt`) + native `googleSearch` grounding.
> - **Official Gemini Live API (`v1beta`) Protocol Matrix (CRITICAL — DO NOT BREAK):**
>   - `gemini-4-live`: Omit `thinkingConfig` (Fast Default Mode, 3x faster Time to First Audio) and omit `speechConfig.languageCode`.
>   - `gemini-3.8-live`: Omit `thinkingConfig` (unsupported; causes `1007`) and omit `speechConfig.languageCode`.
>   - `gemini-3.8-live-extended-thinking`: Send `thinkingConfig = { "thinkingLevel": "LOW" }` (`MINIMAL` causes `1007`), omit `speechConfig.languageCode`, and attach `"behavior": "NON_BLOCKING"` to every function declaration.
>   - `gemini-3.1-flash-live-preview`: Send `thinkingConfig = { "thinkingLevel": "MINIMAL" }` and omit `speechConfig.languageCode`.
>   - `gemini-2.5-flash-native-audio-preview-12-2025`: Send `thinkingConfig = { "thinkingBudget": 0 }` (otherwise default internal thinking adds **10–25s** latency per turn!) and omit `speechConfig.languageCode`.
> - **Low-Latency Live Audio Contract (`LiveAudioEngine.kt` + `GeminiLiveClient.kt` + `VenomViewModel.kt`):**
>   - `VoiceGateStateMachine` runs with `utteranceHangoverFrames = 10` (`400ms`) in `LiveAudioEngine`.
>   - When user speech ends (`PassAudio` → `DropSilence`), `LiveAudioEngine` streams a `320ms` (`8`-frame) clean silence tail, then fires `onSpeechTurnEnded()` → `GeminiLiveClient.sendAudioStreamEnd()` (`{"realtimeInput":{"audioStreamEnd":true}}`) and stops flooding idle zero-byte frames until speech resumes.
>   - `VenomViewModel` throttles `packetsSent` telemetry updates (every 10 packets) and skips redundant `0f` amplitude state copies.
>   - `GeminiLiveClient.sanitizeErrorText()` redacts API keys & `?key=` query params; `mapCloseReason()` preserves exact `1007`/`1008` server error text.
> - **UI & License Invariants:** `VenomColors.isDarkMode` + `ClayColors` react to `VenomAiTheme(darkMode)` across all 22 screens; `UltraBatterySaver` wires `capOrbFps` & `pauseParticles` to `VenomOrb`; `PlanEntitlementEngine` gates `gemini-4-live` and `gemini-3.8-live-extended-thinking` on PRO/MAX unless owner enables `allowPremiumFeaturesOnFree = true`.
> - **Tests:** 31 unit test files / 193 `@Test` methods (`gradle testDebugUnitTest assembleDebug assembleRelease` runs on GitHub Actions CI).


> **Current Source-Code Reconciliation (Synced for `v1.0.85`, Build `86`)**
> Notice: Historical Part 2 notes below referenced earlier baselines (`10 tools`, `max 50 entries`, `25 Kotlin files`). Actual current source code runs **29 shared AI tools** (`21` preserved device & memory tools in `DeviceToolsExecutor.kt` / `GeminiLiveClient.kt` + `8` approved app tools in `AppToolRegistry.kt`), **`200`-entry Smart Memories** (`MemoryStore.MAX_MEMORIES = 200` with `isManual` AI-overwrite/delete protection), **dual-protocol AI Chat (`GeminiChatClient.kt`) + Gemini Live (`GeminiLiveClient.kt`)**, **Owner Voice ID (`SpeakerEmbeddingEngine.kt`)**, **Subscription & License Engine (`PlanEntitlementEngine.kt`, `FirebaseRtdbRepository.kt` Spark Free RTDB + Analytics ONLY)**, and **Venom AI Build Studio (Part 1/10 Shell)**.

---

## 1. Project Overview

**Venom Ai** (`com.venomai.free`) is a native Android **JARVIS-style real-time voice & chat assistant** built with **Kotlin**, **Jetpack Compose (BOM `2024.12.01`)**, **Material 3**, and a unified pastel **3D Claymorphism UI** (`#EEF1FB` → `#DCE3F6` background, `#2B3350` slate typography, `28dp+` puffy clay surfaces, tactile press-inward buttons, and SVG-only Android Vector Drawables), alongside an adaptive **Material 3 Light / Dark / System** workspace inside **Build Studio**.

- **AI Engines:** Direct WebSocket connection to Google's **Gemini Live API** (`wss://generativelanguage.googleapis.com/ws/google.ai.generativelanguage.v1beta.GenerativeService.BidiGenerateContent`) + standalone Gemini REST **AI Chat** (`GeminiChatClient.kt`, `gemini-2.5-flash` with live post-tool prompt refresh).
- **Supported Live Models:** `gemini-3.8-live` (default), `gemini-4-live`, `gemini-3.8-live-extended-thinking`, `gemini-3.1-flash-live-preview`, and `gemini-2.5-flash-native-audio-preview-12-2025`.
- **Audio Engine:** 16 kHz 16-bit mono PCM capture (40 ms / 1280-byte chunks) + 24 kHz low-latency `AudioTrack` (`USAGE_VOICE_COMMUNICATION`, `MODE_IN_COMMUNICATION`, Bluetooth/speaker routing, hardware AEC/NS/AGC, DSP VAD, and Owner Voice ID speaker gate).
- **Long-Term Memory (Layer 1):** Atomic `memory.json` (max `200` entries, manual entry protection via `isManual`) injected into `systemInstruction` on Chat & Live connections, plus `remember`, `forget`, and `list_memories` tools and a dedicated **Memories** management screen.
- **Zero-Log / Redacted Secret Hygiene:** `VenomViewModel.addLog()` redacts `settings.apiKey` (`[REDACTED]`), and `SecurePreferences` stores keys/licenses in `EncryptedSharedPreferences`. *(Note: Historical Section 5 line below stating zero `android.util.Log` calls is superseded by redacted diagnostic logs such as `VenomVoiceTurn` which never log API keys or secrets.)*
- **In-App Forced Updates:** Checks public GitHub Releases (`mdshahiid09-bit/venom-ai`), renders a full-screen 3D Clay forced-update screen or background download progress notification, verifies APK certificate + version metadata, and installs signed APKs via `FileProvider`.
- **Build Environment:** Developed in Termux on Android; **all Gradle builds execute on GitHub Actions servers** (`ubuntu-latest`, JDK 17, Gradle 8.9), never on the phone.

---

## 2. Complete Part 2 Tool Registry (10/10 Verified Parity)

All 10 tools are declared in `GeminiLiveClient.buildTools()` and executed in `DeviceToolsExecutor.execute()` (dispatched via `VenomViewModel.onToolCalls()` with live spinning/green/pink clay **Tool Chips** in `ChatScreen`).

| # | Tool Name | Parameters | Implementation Point | Behavior & Output |
| :- | :--- | :--- | :--- | :--- |
| 1 | `set_torch` | `on: BOOLEAN` | `DeviceToolsExecutor.executeSetTorch()` | Rear camera `CameraManager.setTorchMode` (no camera permission needed). Returns `"torch on"` / `"torch off"` or error reason. |
| 2 | `get_time` | *(none)* | `DeviceToolsExecutor.executeGetTime()` | Exact device weekday, date, and time (`EEEE, d MMMM yyyy, h:mm a`). |
| 3 | `get_battery` | *(none)* | `DeviceToolsExecutor.executeGetBattery()` | Sticky `ACTION_BATTERY_CHANGED` intent; checks `EXTRA_PLUGGED` (AC/USB/wireless) + `EXTRA_STATUS` (`CHARGING`/`FULL`). |
| 4 | `open_app` | `name: STRING` | `DeviceToolsExecutor.executeOpenApp()` | Queries launcher apps (`AndroidManifest.xml` `<queries>`), fuzzy Levenshtein match; launches app or lists top 3 closest matches. |
| 5 | `set_volume` | `percent: NUMBER` | `DeviceToolsExecutor.executeSetVolume()` | Clamps `0..100`, sets **both** `STREAM_VOICE_CALL` and `STREAM_MUSIC` (with DND fallback), reads back actual verified volume. |
| 6 | `play_youtube` | `query: STRING` | `DeviceToolsExecutor.executePlayYouTube()` + `VenomAccessibilityService` | Opens YouTube search; if Accessibility enabled, polls every 500 ms up to 15 s, skips Ads/Sponsored/Promoted/Shorts, clicks first real video, returns `"playing: <title>"` or manual prompt. |
| 7 | `send_whatsapp_message` | `recipient: STRING`, `message: STRING` | `DeviceToolsExecutor.executeSendWhatsApp()` + `VenomAccessibilityService` | Deduplicates contacts by last 10 digits + `contactId`, prioritizes `com.whatsapp` → `TYPE_MOBILE`, exact full-name priority, arms 15 s Accessibility Send tap, reports name + last 4 digits only. |
| 8 | `remember` | `fact: STRING` | `DeviceToolsExecutor.executeRemember()` + `MemoryStore.add()` | Atomically saves fact to `memory.json` (max 50 entries, drops oldest on 51st). |
| 9 | `forget` | `about: STRING` | `DeviceToolsExecutor.executeForget()` + `MemoryStore.remove()` | Removes saved memories matching keyword/topic and persists atomically. |
| 10 | `list_memories` | *(none)* | `DeviceToolsExecutor.executeListMemories()` + `MemoryStore.all()` | Returns all saved user memories. |

---

## 3. Core Component Responsibilities & File Map

### Core Engine & State
- `app/src/main/java/com/venomai/free/data/live/GeminiLiveClient.kt` *(LiveSession equivalent)* — OkHttp WebSocket client for Gemini Live (`BidiGenerateContent`), `buildTools()`, model-aware `setup` payload, `assistantName` + `memory.json` prompt injection, `realtimeInput` audio/text streaming, `toolCall` parsing, and `toolResponse` submission.
- `app/src/main/java/com/venomai/free/MainActivity.kt` — Single-activity edge-to-edge Compose host, light status/navigation bar setup, runtime permission launchers (`RECORD_AUDIO`, `POST_NOTIFICATIONS`), unified `BackHandler` (sub-screen → previous screen, non-Home tab → Home, Home → Exit confirmation dialog, Forced Update → blocked), and root screen routing.
- `app/src/main/java/com/venomai/free/data/live/LiveAudioEngine.kt` *(AudioIO equivalent)* — 16 kHz PCM `AudioRecord` (`VOICE_COMMUNICATION`, 40 ms chunks, hardware AEC/NS/AGC, soft mic gain, mic mute flag) + 24 kHz PCM `AudioTrack` (`USAGE_VOICE_COMMUNICATION`, `PERFORMANCE_MODE_LOW_LATENCY`), `MODE_IN_COMMUNICATION` loudspeaker routing (`setCommunicationDevice` API 31+ / `isSpeakerphoneOn` < 31), and 300 ms software barge-in echo gate (`BARGE_IN_RMS_THRESHOLD = 0.24f`).
- `app/src/main/java/com/venomai/free/data/live/LiveSessionService.kt` — Android 14+ foreground microphone service (`foregroundServiceType="microphone"`) keeping active voice sessions alive.
- `app/src/main/java/com/venomai/free/ui/components/VenomOrb.kt` *(OrbView equivalent)* — 3D puffy clay ball `Canvas` orb (`#5AD7F5` → `#5B7CFA` + Listening/Thinking/Speaking pastel states, top-left white highlight, dynamic ground shadow, and RMS squash-and-stretch animation).
- `app/src/main/java/com/venomai/free/data/storage/SecurePreferences.kt` *(Prefs equivalent)* — `EncryptedSharedPreferences` (`AES256_SIV` / `AES256_GCM`) vault for the Gemini API key, private `SharedPreferences` for settings (`assistantName`, model, voice, locale, VAD, loudspeaker, barge-in), and local JSON persistence for transcripts (`venom_transcripts.json`).
- `app/src/main/java/com/venomai/free/data/storage/MemoryStore.kt` *(Memory equivalent)* — Atomic `memory.json` storage (`memory.json.tmp` → `renameTo`) in `filesDir`, capped at 50 entries, supporting `add`, `remove`, `removeById`, `all`, and `clearAll`.
- `app/src/main/java/com/venomai/free/data/tools/VenomAccessibilityService.kt` *(JarvisAccessibilityService equivalent)* — Scoped exclusively to `com.whatsapp`, `com.whatsapp.w4b`, and `com.google.android.youtube`; performs time-bounded (15 s) automated WhatsApp Send taps and 500 ms-polled YouTube ad-skipping first-video clicks ONLY when explicitly armed by Venom Ai.
- `app/src/main/java/com/venomai/free/data/tools/DeviceToolsExecutor.kt` — Implements all 10 live device and memory tools.
- `app/src/main/java/com/venomai/free/data/update/GitHubUpdateManager.kt` — Public GitHub Releases version check, streaming APK download with real byte/speed progress + system notification bar, and `FileProvider` APK installer.
- `app/src/main/java/com/venomai/free/viewmodel/VenomViewModel.kt` — Central `AndroidViewModel` coordinating live session state, transcripts, live Tool Chips, memories, redacted in-app logs, mute toggle, and OTA updates.
- `app/src/main/java/com/venomai/free/VenomApplication.kt` — Creates notification channels (`venom_live_voice_channel`, `venom_app_updates_channel`).

### Unified 3D Claymorphism UI
- `ui/theme/Theme.kt` — Pastel Claymorphism light color scheme (`#EEF1FB`, `#F8FAFF`, `#2B3350` slate text) and typography.
- `ui/components/ClayComponents.kt` — Reusable `ClayDrawable`, `Modifier.claySurface(color, cornerRadius, depth, isPressed)`, `ClayColors`, and `ClayPastelBackground`.
- `ui/components/GlassComponents.kt` — Clay-backed cards, circular press-inward icon buttons, status pills, banners, and confirmation dialogs.
- `ui/components/VenomBottomBar.kt` — 5-item working Claymorphism dock: **Home**, **Chat**, **Center Glowing Mic (Start/Stop)**, **Memory**, and **Modules**.
- `ui/screens/SplashScreen.kt`, `HomeScreen.kt`, `ChatScreen.kt`, `SettingsScreen.kt`, `MenuHubScreen.kt`, `SectionScreens.kt`, `PermissionsSectionScreen.kt`, `ForcedUpdateScreen.kt`.

### CI/CD & Scripts
- `.github/workflows/build-release.yml` — Strict permanent keystore verification (`venom-release.jks` applied to `buildTypes.debug`), fast server-side Debug-only Gradle build (`testDebugUnitTest assembleDebug --build-cache --parallel --stacktrace --no-daemon`, `lintDebug` skipped with `if: false`, `ci-pr.yml` removed), `VenomAi-debug-apk` artifact upload ONLY, and GitHub Release publication of `VenomAi-debug.apk`.
- `scripts/setup_and_deploy.sh` & `scripts/publish_update.sh` — 100% CLI Termux deployment and version-bump release scripts.

---

## 4. Exact Build Command & APK Output Paths

> Never run Gradle builds on the phone; run builds on GitHub Actions servers.
> **Effective immediately:** Debug APK ONLY (`VenomAi-debug.apk` / `VenomAi-debug-apk`). Do NOT run `assembleRelease`, upload `VenomAi-release-apk`, or publish Release APKs until the user explicitly asks.

### Server-Side Gradle Command (`.github/workflows/build-release.yml`)
```bash
gradle testDebugUnitTest assembleDebug \
  -PVENOM_GITHUB_OWNER="${{ github.repository_owner }}" \
  -PVENOM_GITHUB_REPO="venom-ai-releases" \
  --build-cache --parallel --stacktrace --no-daemon
```

### Termux Pull Command (Debug APK ONLY)
```bash
mkdir -p "/storage/emulated/0/AAVENOM DEBUG"
gh release download v<new_versionName> -p "VenomAi-debug.apk" -D "/storage/emulated/0/AAVENOM DEBUG" --clobber
```

### APK Output & Copy Locations
| Stage | Path |
| :--- | :--- |
| CI Raw Signed Debug APK | `app/build/outputs/apk/debug/app-debug.apk` (signed with permanent `venom-release.jks` CI keystore) |
| CI Actions Artifact | `VenomAi-debug-apk` (`release-apks/VenomAi-debug.apk`) |
| CI Release Asset | `release-apks/VenomAi-debug.apk` (ONLY asset attached to GitHub Release `v<versionName>`) |
| Local Phone Download Path | `/storage/emulated/0/AAVENOM DEBUG/VenomAi-debug.apk` |
| In-App OTA Cache Path | `appContext.cacheDir/updates/venom-ai-<versionName>.apk` |

---

## 5. Security & Regression Audit Findings (Part 2 Baseline)

### API Key & Secret Security Verification — PASS
- **Encrypted Storage:** Gemini API key is stored in `EncryptedSharedPreferences` (`AES256_SIV` / `AES256_GCM`) inside `SecurePreferences.kt`.
- **Zero Log Exposure:** Zero `android.util.Log` or `println` calls exist across all 25 Kotlin files. `VenomViewModel.addLog()` actively replaces any occurrence of `settings.apiKey` with `[REDACTED]`.
- **UI Masking:** Settings displays only the last 4 characters (`••••XXXX`) with an eye toggle to reveal on demand.
- **No Hardcoded Secrets:** Keystore and passwords stay strictly out of git (`.gitignore`) and inside GitHub Actions Secrets (`KEYSTORE_BASE64`, `KEYSTORE_PASSWORD`, `KEY_ALIAS`, `KEY_PASSWORD`).

### Historical Baseline Watchpoints (Items 1 & 2 Resolved in v1.0.52)
1. **Bluetooth Routing vs Loudspeaker:** `LiveAudioEngine.configureCommunicationRouting()` currently picks `TYPE_BUILTIN_SPEAKER` when `loudspeakerEnabled == true`; if a Bluetooth headset is connected, checking for `TYPE_BLUETOOTH_SCO` / `TYPE_BLE_HEADSET` first will prevent overriding headset audio.
2. **Localized YouTube UI:** `VenomAccessibilityService.isRealYouTubeVideoDescription()` checks English words (`view`, `minute`, `second`, `hour`) plus `\d+:\d{2}`. Non-English YouTube locales (e.g., Hindi `"बार देखा गया"`) may miss the `view` keyword.
3. **Mid-Session Memory Refresh:** Memories saved via `remember` persist immediately to `memory.json` and appear in the UI, and are injected into `systemInstruction` on the next WebSocket reconnect.
4. **OkHttp Error Redaction on Banner:** While `addLog()` redacts the API key, `GeminiLiveClient.onFailure()` forwards `t.localizedMessage` to `errorBanner`; stripping any `?key=...` substring defensively in `onFailure()` is recommended in a future polish pass.

---

## 6. Mandatory Rules (Strictly Enforced)

1. **Debug-Only CI Build After Code Changes:** Push changes to GitHub Actions (`testDebugUnitTest assembleDebug --build-cache --parallel --stacktrace --no-daemon`, `lintDebug` skipped with `if: false`, `ci-pr.yml` removed) and verify a green build + permanently signed `VenomAi-debug.apk` (`VenomAi-debug-apk` artifact ONLY). Do NOT run `assembleRelease` or upload/publish Release APKs until the user explicitly asks.
2. **Bump `versionCode` & `versionName` Strictly Above Highest Tag / `main`:** Always bump both strictly above the highest existing Git tag and `main` version in `app/build.gradle.kts` before publishing a release.
3. **Never Expose API Keys or Keystore Secrets:** Never hardcode or log API keys, passwords, or `.jks` files in code, `gradle.properties`, git history, or logs.
4. **Permanent Keystore Signing (`venom-release.jks`):** Keep `buildTypes.debug` signed with `signingConfigs.getByName("release")` whenever `storeFile != null` so in-app Debug APK updates install without package conflicts. Never fall back to a random debug keystore for release builds.
5. **Local Download Path & Backups:** Pull Debug APKs to `/storage/emulated/0/AAVENOM DEBUG/`. Keep dated ZIP backups before major milestones.
6. **Hard Safety Guardrails:** Zero local Termux Gradle builds (GitHub Actions CI only). Never touch locked directories: `whatsapp/`, `whatsapp-bridge/`, `admin-panel-whatsapp/`. Never force-push `main`. Keep `VenomViewModel.kt` strictly under `4,000` lines.
7. **Always Sync Permission Manager:** Whenever any new tool or feature requires a runtime or special Android permission, add it to `PermissionsSectionScreen.kt` (including `Grant All Runtime` if applicable) in the same update.


## Permanent Update-Loop Prevention Rules (v1.0.26+)
1. **ZIP Extraction Directory:** Every Venom Ai ZIP has top-level `venom-ai/`. Always extract into parent folder `/storage/emulated/0/Venom Ai` (`unzip -o ... -d "/storage/emulated/0/Venom Ai"`), NEVER `-d .` inside `venom-ai/`.
2. **CI Version-Tag Guard:** `.github/workflows/build-release.yml` automatically fails any tagged release if `app/build.gradle.kts` `versionName` does not match the Git tag or if a nested `venom-ai/app` directory exists.
3. **In-App APK Inspection Guard:** `GitHubUpdateManager.inspectDownloadedApk()` + `VenomViewModel.installDownloadedUpdate()` verify the downloaded APK's actual `versionName` and `versionCode` before launching Android's installer, preventing infinite forced-update loops.
## 7. Advanced AI Brain — Core Intelligence Engine (v1.0.22–v1.0.27)

Modular intelligence layer under `app/src/main/java/com/venomai/free/brain/` powering intent routing, structured reasoning, modular prompt assembly, controlled tool orchestration, response validation, performance management, and security sanitization without duplicating the Gemini Live client.

### Brain Components (10 Kotlin Files)
| File | Responsibility |
| :--- | :--- |
| `AIBrain.kt` | Central coordinator exposing `processRequest()`, `buildSystemInstruction()`, `orchestrateTools()`, `validateResponse()`, and `sanitizeForLog()`. |
| `AIRequest.kt` | Immutable request envelope (`userInput`, `mode`, `history`, `memories`, `settings`, `timestampMs`). |
| `AIResponse.kt` | Structured response & reasoning metadata (`cleanedText`, `intent`, `confidence`, `reasoningPlan`, `isValid`, `fallbackReason`). |
| `AIIntent.kt` | 11 intent types (`DEVICE_CONTROL`, `APP_LAUNCH`, `COMMUNICATION`, `MEDIA`, `MEMORY`, `INFORMATION`, `COMPLEX_REASONING`, `FOLLOW_UP`, `GREETING`, `CLARIFICATION`, `UNKNOWN`) + `0.55f` low-confidence guard. |
| `AIContextProvider.kt` | Rolling 20-message conversation window, follow-up detection, and Smart Memory v2 relevance filtering (runtime-only, never hardcoded in system prompt). |
| `AIReasoningEngine.kt` | Subtask decomposition for multi-step/complex queries, contradiction detection, response-depth selection, Hinglish (`hi-IN`) vs English auto-mirroring, and zero hidden chain-of-thought leakage. |
| `AIResponseProcessor.kt` | Strips robotic fillers, repetitive greetings, and redundant phrasing while preserving clear, natural Hinglish/English output. |
| `SystemPromptEngine.kt` | Runtime assembler for 10 modular sections (`Identity`, `Personality`, `Language`, `Intelligence`, `Context Handling`, `Memory Usage`, `Tool Calling`, `Response Formatting`, `Error Handling`, `Safety`), strictly separating `LIVE_VOICE` vs `TEXT_CHAT`, preserving all 21 tools, and sanitizing API keys. |
| `AIToolOrchestrator.kt` | Validates arguments for all 21 tools, orders device controls before foreground app launches, enforces `MAX_TOOLS_PER_TURN = 6` and `MAX_CONSECUTIVE_SAME_TOOL = 2` anti-loop limits, respects existing permission/confirmation rules, and executes off the Main thread. |
| `AIResponseValidator.kt` | Validates empty/malformed/incomplete/contradictory tool & model responses, enforces honest error reporting (never claims fake success), and redacts API keys, `?key=` query strings, and phone numbers from logs/banners. |

### Performance, Security & Delivery Controls
- **Performance:** 1.2s duplicate text request debounce in `VenomViewModel.kt`, cancellable `toolExecutionJob` & `brainAnalysisJob` coroutines, off-main-thread `Dispatchers.IO`/`Default` execution, and 2-attempt transient WebSocket auto-reconnect.
- **Security & Privacy:** API keys stay strictly inside `EncryptedSharedPreferences` (`SecurePreferences.kt`), never hardcoded in source or injected into prompts/logs; AI text is never executed blindly as code/commands; memory privacy controls and `call_contact` confirmation rules remain intact.
- **APK Backup Location:** `/storage/emulated/0/Venom Ai/backups/VenomAi-v<versionName>-release.apk` (maintained alongside `/storage/emulated/0/Venom Ai/VenomAi-release.apk`).
- **Scope Boundary:** Advanced Context Engine capabilities are intentionally preserved for the next milestone.
## 8. Required System Update Screen Enhancements (v1.0.30+)
- **Real Dynamic APK Size (`GitHubUpdateManager.kt`):** Fetches actual GitHub Release APK asset `size` (with `HEAD Content-Length` fallback if omitted), displays real pre-download size (`formatFileSize()` with B/KB/MB/GB), computes real live `downloadedBytes / totalBytes` progress, gracefully shows `"Calculating size..."` / `"Size unavailable"` when server size is absent, and verifies `targetFile.length()` upon completion to reject empty or truncated downloads.
- **Formatted Markdown Changelog (`ui/components/ChangelogMarkdownRenderer.kt` + `ForcedUpdateScreen.kt`):** Parses complete GitHub Release notes without truncation and renders headings, paragraphs, bullet/numbered lists, bold/italic/inline code, fenced code blocks, and meaningful clickable links (converting raw GitHub compare/PR/release URLs) inside a smoothly scrollable container with zero raw Markdown syntax visible.
- **Automatic Release Notes (`RELEASE_NOTES.md` + `build-release.yml`):** Workflow checks out with `fetch-depth: 0`, publishes `RELEASE_NOTES.md` (or falls back to `git log <prev_tag>..HEAD` commit bullets), and appends the `Full Changelog` compare URL so direct `main` commits always populate `What's New`.
## 9. Permanent Developer Identity & Creator Lock (v1.0.33+)
- **Single Source of Truth (`config/DeveloperIdentity.kt`):** Immutable `object DeveloperIdentity` defines `APP_NAME = "Venom AI"`, `DEVELOPER_NAME = "Shahid"`, and `DEVELOPER_ROLE = "Original Creator & Developer"` as compile-time constants (`const val`). Never duplicate the developer name across other files and never expose any Settings UI or public API to modify it.
- **Consistent Chat, Voice & About UI:** `SystemPromptEngine.kt` injects `DeveloperIdentity` into both `LIVE_VOICE` and `TEXT_CHAT` modes (maintaining a clear separation between the app creator and the Gemini AI model provider), and `AboutSectionScreen` + `UpdatesSectionScreen` read directly from `DeveloperIdentity`.
- **Immutable Lock Guards:** `AIToolOrchestrator.kt` rejects `remember`/`forget` attempts targeting developer identity, and `SystemPromptEngine.kt` filters out any override attempts from injected memories.
## 10. Advanced Voice Activity Detection, Smart Barge-In & Session Stability (v1.0.35+)
- **DSP VAD (`data/live/AdvancedVoiceActivityDetector.kt`):** Real-time 16 kHz PCM analyzer combining adaptive EMA noise floor estimation, 260–3400 Hz voice-band energy ratio, zero-crossing rate (ZCR), and peak-to-RMS crest-factor impulse rejection (`VadConfig` configurable) to reject coughs, sneezes, fan hum, TV/music, and mic handling spikes without suppressing genuine human speech.
- **Smart Barge-In & Pre-Buffering (`LiveAudioEngine.kt`):** Requires 4 consecutive frames (160ms) of high-confidence voiced speech to confirm barge-in during playback, replays a 3-frame (120ms) pre-speech buffer so initial syllables of `"Stop"`/`"Ruko"` are never clipped, and uses an 80ms onset + 320ms hangover noise gate during idle listening. Hardware AEC/NS/AGC are checked safely per device.
- **Session/Turn Guard & State Machine (`GeminiLiveClient.kt`, `VenomViewModel.kt`, `VenomModels.kt`):** Every WebSocket event checks `activeSessionId` and tracks `currentTurnId` to drop stale callbacks across reconnects; `LiveConnectionState` covers `IDLE`, `CONNECTING`, `LISTENING`, `THINKING`, `SPEAKING`, `INTERRUPTED`, `RECONNECTING`, and `ERROR` with 280ms interruption deduplication.
- **Device-Verified & Locked (`v1.0.36`):** 80–330 Hz normalized autocorrelation pitch-periodicity (`voicingScore`) + 200ms (5-frame, >=3 voiced frames) barge-in gate + 160ms pre-speech buffer verified on device against coughs, sneezes, background noise, and genuine speech interruptions.
- **Permanent App & Assistant Name Lock (`v1.0.37+`):** `DeveloperIdentity.APP_NAME` & `ASSISTANT_NAME` are permanently locked to `"Venom AI"` (matching `@string/app_name`). Editable `assistantName` was removed from `VenomSettings`, `SecurePreferences`, and `SettingsScreen`. `SystemPromptEngine` sanitizes custom instructions via `DeveloperIdentity.sanitizeCustomInstruction()` and blocks rename/impersonation attempts across Chat, Gemini Live Voice, and Memory tools.
## 11. Official Venom AI Logo & Splash Screen Integration (v1.0.38+)
- **Master Asset:** Exact approved RGBA PNG (`1254x1254`) stored unmodified at `assets/branding/venom_ai_official_logo_master.png`.
- **Adaptive & Legacy Launcher Icons:** All 5 densities (`mipmap-mdpi` through `mipmap-xxxhdpi`) generated with `ic_launcher_foreground.png` scaled to 62% safe zone on `#060913` dark radial gradient (`drawable/ic_launcher_background.xml`) plus Android 13+ `<monochrome>` layer (`drawable/ic_launcher_monochrome.xml`) and legacy `ic_launcher.png` / `ic_launcher_round.png`.
- **Splash & In-App Branding:** `drawable-nodpi/venom_official_logo.png` (`512x512`) used in `SplashScreen.kt` (premium dark gradient `#050812`–`#0A1124` with smooth 700ms scale/fade), `AboutSectionScreen`, `ForcedUpdateScreen`, and `SettingsScreen`; `drawable-nodpi/venom_splash_icon.png` (`576x576`, 62% safe zone) used in `themes.xml` (`windowSplashScreenBackground = #060913`). Status-bar notification small icon uses dedicated monochrome `drawable/ic_venom_notif.xml`.
## 12. Duplicate Voice Playback Fix — Exactly-Once Response Controller (v1.0.39+)
- **Root Causes Fixed:** (1) `GeminiLiveClient` previously streamed raw `pcmBytes` with no `responseId`/`chunkIndex`, allowing duplicate/late callbacks or post-completion frames to re-enqueue into `AudioTrack`; (2) `LiveAudioEngine`'s `550ms` echo tail + non-cleared `idlePreBuffer` could leak trailing Android HAL speaker drain back to Gemini, causing Gemini to answer its own greeting a second time; (3) no centralized playback lifecycle finalized completed/cancelled responses across reconnects.
- **Centralized Controller (`data/live/ResponsePlaybackController.kt`):** Thread-safe exactly-once controller tracking `(sessionId, responseId)` across `IDLE/ACTIVE/PLAYING/COMPLETED/CANCELLED`, CRC32 + monotonic `chunkIndex` duplicate-frame rejection, single-fire completion callback, bounded 64-entry finalized response ledger, and non-sensitive diagnostic logging.
- **Automated Verification (`app/src/test/java/com/venomai/free/data/live/ResponsePlaybackControllerTest.kt`):** 10 JUnit tests covering all duplicate-playback, reconnect, interruption, and consecutive-response scenarios, executed in CI via `gradle testDebugUnitTest assembleDebug assembleRelease`.
## 13. Advanced Personalization Expansion (Separate 8-Part Roadmap)
- **Roadmap Document:** Tracked separately in `PERSONALIZATION_ROADMAP.md` (does NOT overwrite the main Venom AI roadmap).
- **Part 1 (Audit & Architecture Plan — Complete on `v1.0.39` baseline):** Verified all 40 main Kotlin files, 1 JUnit test suite (10 tests), 39 XML resources, and 17 official PNG branding assets. Planned 4 dedicated menu screens (`Customization`, `Personal Information`, `Global Custom Instructions`, `Girlfriend Mode`) plus safe AI Agent controls for supported app settings — reusing `VenomViewModel`, `SecurePreferences`, `SystemPromptEngine`, `AIToolOrchestrator`, and `DeveloperIdentity` lock with zero duplicate ViewModels or Firebase changes.
- **Part 2 (Customization Screen & 8 Premium ORB Styles — Complete in `v1.0.40`):** Added `OrbStyle.kt` (8 distinct Compose Canvas renderers: `Neon Pulse`, `Aurora`, `Plasma`, `Holographic`, `Cosmic`, `Crystal`, `Minimal Glow`, `Energy Wave`), lifecycle-aware `VenomOrb.kt` (pauses animations on `ON_PAUSE`/`ON_STOP`), dedicated `CustomizationScreen.kt` with live state preview (`Idle`/`Listening`/`Thinking`/`Speaking`), `SecurePreferences` persistence (`KEY_ORB_STYLE`), and `OrbStyleTest.kt` (4 unit tests).
- **Exact Real-Time Clock Fix (`v1.0.41`):** `executeGetTime()` uses explicit `TimeZone.getDefault()` + `System.currentTimeMillis()` with seconds; `AIToolOrchestrator` exempts live read-only tools (`get_time`, `get_battery`, etc.) from cross-turn loop blocking; `VenomViewModel` excludes `get_time` from rolling `conversationContext` so Gemini never quotes a stale timestamp.
- **Part 3 (Gemini Live Voice Studio — Complete in `v1.0.42`):** Added `VoiceCatalog.kt` (8 verified core Gemini Live voices: 4 Male `Fenrir`/`Charon`/`Puck`/`Orus`, 4 Female `Aoede`/`Kore`/`Leda`/`Zephyr`), dedicated `VoiceStudioScreen.kt` with Male/Female filters, honest Live session test, safe reconnect via `VenomViewModel.applyVoice()`, strict error reporting on unsupported voice IDs, female-only `girlfriendVoiceName` preparation for Part 6, and `VoiceCatalogTest.kt` (5 unit tests).
- **Real Live Voice Preview (`v1.0.43`):** `VenomViewModel.previewVoice()` connects Gemini Live with the selected verified voice and triggers an immediate 1-sentence live audio preview in `onSetupComplete` without overwriting the user's saved voice until Apply & Save is tapped.
- **Part 4 (Personal Information & User Profile Memory — Complete in `v1.0.44`):** Added `UserPersonalProfile.kt` (optional fields, dynamic `LocalDate` DOB-to-age calculation, identity-override sanitization) and dedicated `PersonalInfoScreen.kt` with per-field Clear and Clear All confirmation. Persisted privately inside `EncryptedSharedPreferences` (`KEY_USER_PROFILE`, zero profile values in logs, zero Firebase). Injected into `SystemPromptEngine` with strict no-guessing, respectful religion handling, and religion/language independence, plus `UserPersonalProfileTest.kt` (5 unit tests).
## 14. Permanent Background Noise Interruption Fix (v1.0.47+)
- **Root Causes Identified & Fixed:**
  1. `noiseFloor` previously froze during active AI playback (`!isPlaybackActive`), so traffic/TV/music/fan starting mid-response created artificial high SNR and triggered false barge-in — fixed with dual adaptive `idleNoiseFloor` + `playbackAmbientFloor` and `resetForNextTurn()`.
  2. Missing `AudioFocusRequest` in `LiveAudioEngine` could allow Android 12–15 OEM HAL/audio focus interference — fixed with `AUDIOFOCUS_GAIN_TRANSIENT` (`USAGE_VOICE_COMMUNICATION` + `CONTENT_TYPE_SPEECH`) and clean abandon on `stop()`.
  3. Strengthened barge-in confirmation to 240ms (6 frames, >=4 voiced pitch frames, `voicingScore >= 0.46f`) with a 200ms (5-frame) pre-buffer, 650ms false-trigger cooldown, and zero-allocation `silenceChunk` gating on the audio thread while preserving soft idle speech (`minListeningRms = 0.024f`).
- **Automated Tests:** `AdvancedVoiceActivityDetectorTest.kt` adds 10 PCM DSP regression tests (**34 total JUnit tests** in CI via `gradle testDebugUnitTest`).
- **Known Limitation:** Automated DSP tests verify controlled acoustic fixtures in CI; final real-world noisy-environment verification (traffic/TV/crowd on physical Android 15 device) must be confirmed on device.
- **App Launch Anti-Fake-Claim & Multi-Task 1-Command Upgrade (`v1.0.48`):** Added `QUERY_ALL_PACKAGES` in `AndroidManifest.xml`, Android 14+ `ActivityOptions.MODE_BACKGROUND_ACTIVITY_START_ALLOWED` via `PendingIntent` in `VenomAccessibilityService`/`DeviceToolsExecutor`, foreground/Accessibility/Overlay pre-check (never fake-succeeding on silent Android 14/15 BAL blocks), expanded 25+ known app packages, and upgraded `AIToolOrchestrator.MAX_TOOLS_PER_TURN = 6` with 150ms pre-launch settle delay.
- **Part 5 (Global Custom Instructions — 2500 Characters — Complete in `v1.0.49`):** Added `GlobalCustomInstructions.kt` (strict 2500-char cap + prompt-injection/identity/permission-bypass sanitizer) and `GlobalInstructionsScreen.kt` (live counter, active/unsaved/paused status, enable toggle, starter templates, Clear confirmation). Persisted in `SecurePreferences` (`KEY_GLOBAL_CUSTOM_INSTRUCTIONS`), injected as lower-priority `[6B. GLOBAL CUSTOM INSTRUCTIONS]` in `SystemPromptEngine`, with `GlobalCustomInstructionsTest.kt` (3 unit tests).
- **Duplicate Transcript & Live Custom-Instructions Fix (`v1.0.50`):** Fixed `toggleLiveSession()` `liveClient.connect()` to pass `userProfile` and `customInstructions` (all 8 `connect()` call sites verified with 5 args); elevated `[GLOBAL CUSTOM INSTRUCTIONS]` immediately below `[1. PERMANENT IDENTITY LOCK]` in `SystemPromptEngine`; added `transcriptLock` synchronization + cumulative-chunk handling + 5s duplicate-bubble guard in `VenomViewModel`.
## 15. Multilingual Hindi / Hinglish / English Speech Recognition Fix (v1.0.51+)
- **Root Cause Fixed:** In `LiveAudioEngine.kt`, idle-listening noise gating was replacing opening soft consonants (`"स"`, `"श"`, `"क"`, `"s"`, `"h"`) with digital silence chunks (`silenceChunk`), clipping opening words (e.g., `"सोलर सिस्टम के बारे में बताओ"` → `"सिस्टम के बारे में बताओ"`) and causing Gemini Live to misunderstand user queries.
- **Clean Continuous Idle Stream (`LiveAudioEngine.kt`):** Idle listening now streams continuous hardware-AEC/NS 16 kHz PCM directly to Gemini Live's neural multilingual ASR without chopping syllables, while active-playback (`isActivelyPlaying`) and `isInEchoTail` noise/cough/sneeze false-interruption protection remains 100% intact.
- **Prefix Padding & Multilingual Prompt (`GeminiLiveClient.kt` + `SystemPromptEngine.kt`):** Increased `prefixPaddingMs` from `40ms` to `160ms` and strengthened `[3. MULTILINGUAL COMPREHENSION]` for Hindi/Hinglish/English code-switching plus polite clarification instead of guessing on unclear audio.
- **3 Audit Edge-Case Fixes (`v1.0.52`):** (1) `executeSendWhatsApp` & `launchYouTubeSearch` now use Android 14/15 BAL-safe `launchIntentSafelyOnMain()` with foreground/Accessibility/Overlay verification; (2) `LiveAudioEngine.configureCommunicationRouting()` prioritizes connected Bluetooth/BLE/USB/wired headsets over phone speaker; (3) `VenomAccessibilityService.isRealYouTubeVideoDescription()` supports Hindi (`बार देखा`, `मिनट`, `सेकंड`, `घंट`, `प्रायोजित`, `विज्ञापन`) alongside English.


## Part 6 — Advanced Girlfriend Mode (v1.0.53, versionCode = 54)
- **Status:** Implemented & statically verified in sandbox; CI unit tests (42 total across 7 test files) and physical Android device testing run via GitHub Actions + APK install.
- **New Files:**
  - `app/src/main/java/com/venomai/free/data/model/GirlfriendModeConfig.kt` — Persistent config model with companion name validation (rejects blank/invalid/Venom/Shahid overrides), strict verified female-only voice enforcement (`Aoede`, `Kore`, `Leda`, `Zephyr`), `resolveActiveVoice()`, default Hinglish language, emotional styles, saved companion topics/address preferences, and AI-companion transparency rules.
  - `app/src/main/java/com/venomai/free/ui/screens/GirlfriendModeScreen.kt` — Dedicated Material 3 screen with all 8 working controls (Main ON/OFF toggle, Custom Girlfriend Name, Female-Only Voice Selection with live preview, Conversation Language, Emotional Conversation Style, Conversation Preferences & Pause/Resume, Voice Command Control toggle, Save & Reset confirmation).
  - `app/src/test/java/com/venomai/free/data/model/GirlfriendModeConfigTest.kt` — 5 automated JUnit unit tests covering defaults, companion name validation & identity-lock protection, strict male-voice rejection without fallback, independent normal-vs-girlfriend voice resolution, and prompt overlay ON/OFF behavior.
- **Wiring & Protection:**
  - Wired into `VenomModels.kt`, `SecurePreferences.kt` (`KEY_GIRLFRIEND_MODE`), `SystemPromptEngine.kt` (`[2B. ADVANCED GIRLFRIEND MODE]` overlay only when enabled), `GeminiLiveClient.kt` (`resolveActiveVoice()` + `control_girlfriend_mode` tool declaration), `VenomViewModel.kt` (load/save/reset, safe Live reconnect without duplicate sessions, `control_girlfriend_mode` voice command handler), `MenuHubScreen.kt`, `SettingsScreen.kt`, and `MainActivity.kt`.
  - **Locked Files Untouched:** `DeviceToolsExecutor.kt` (all 21 existing device & memory tools), `DeveloperIdentity.kt`, Firebase config, keystore/signing setup, and normal Venom AI voice selection remain completely intact and unmodified.


## Part 6 Upgrade — Advanced Girlfriend Mode Live Fix & Instant-Apply (v1.0.54, versionCode = 55)
- **Fixes Applied:**
  - **Instant Auto-Save & Live-Apply:** Every toggle, female voice selection, language chip, emotional style chip, preference memory toggle, topic add/remove, and voice-command toggle in `GirlfriendModeScreen.kt` now persists and applies immediately on tap (zero lost state on back navigation), plus inline Save buttons for Name/Nickname and a 1-tap **"Talk Live with <Name>"** CTA button.
  - **Eliminated System Prompt Contradiction:** `SystemPromptEngine.kt` now cleanly switches Section 2 from cold `Professional Jarvis` to the active `GirlfriendModeConfig` companion persona when enabled, while keeping `Venom AI` app & `Shahid` creator lock permanently intact.
  - **Warm Girlfriend Voice Preview & Home Status Pill:** `VenomViewModel.previewVoice(..., girlfriendPreview = true)` speaks a warm Hinglish companion greeting in the selected female voice; `HomeScreen.kt` shows an active `GIRLFRIEND MODE • <Name> • <Voice>` pill when enabled.
  - **Tests:** Expanded `GirlfriendModeConfigTest.kt` to 7 JUnit tests (44 total automated CI tests across 7 files). All 21 locked tools (`DeviceToolsExecutor.kt`) remain byte-identical.

---

## 16. Original Main 8-Part Roadmap — Master Foundation & AI Brain (Parts 1 & 2, v1.0.55)

### Permanent Global Locked Requirements (All 8 Parts)
- **Identity & Existing Features:** `Venom AI` (`com.venomai.free`) created by **Shahid**. Preserve all existing working features (Chat, Gemini Live, 21 locked tools in `DeviceToolsExecutor.kt`, Girlfriend Mode, Voice Studio, Personal Info, Custom Instructions, 8 ORB styles, Permission Manager, OTA Updater, permanent release keystore).
- **Firebase Spark Free (₹0) Permanent Restrictions:**
  - Target project: `venom-ai-pro` (`https://venom-ai-pro-default-rtdb.asia-southeast1.firebasedatabase.app`), `package_name = com.venomai.free`.
  - **Spark Free plan only (₹0 target cost)** — **Firebase Realtime Database (RTDB) only** (+ optional Firebase Analytics).
  - **NO Firebase Storage**, **NO Blaze auto-upgrade / Cloud Functions**, and **NO Firebase Authentication / login / signup / anonymous auth in the Venom AI end-user app**.
  - **Honest Security Limitation:** Client-side license/device checks under Spark-only + no end-user auth + no Cloud Functions cannot be 100% tamper-proof or fraud-proof; always document limitations honestly.
  - **Activated in Part 3 (`v1.0.56`):** Firebase BoM `33.7.0` with `firebase-database` and `firebase-analytics` ONLY (zero `firebase-auth`, zero `firebase-storage`, zero `firebase-functions`), GitHub Actions Secret `GOOGLE_SERVICES_JSON` (decoded in CI to `app/google-services.json` for `venom-ai-pro` / `com.venomai.free`, gitignored), and production RTDB rules blueprint in `firebase/database.rules.json`.
- **Plans, Licenses & Deferred Admin Panel:**
  - Planned tiers: `FREE` (no login/key required), `PRO`, `MAX` (default 1 authorized device per paid license; APK sharing intentionally allowed; manual payment verification initially by owner with zero fake payment success).
  - **Separate Native Android Admin Panel (Deferred):** Built only AFTER the Venom AI end-user app is complete and production-ready. Never embed admin credentials/tokens in the Venom AI APK. Admin Panel will use Firebase Email/Password + authorized Google Sign-In + Firebase UID allowlist with auditable admin logs.

### Part 1 & Part 2 Deliverables (`v1.0.55`, `versionCode = 56`)
- **Documentation Created/Updated:**
  - `ARCHITECTURE.md` — Layered Presentation/Domain/Data/Core/AI Brain architecture, security foundation, and future Part 3–8 integration contracts.
  - `ROADMAP.md` — Complete Original Main 8-Part Roadmap with strict honest status separation (`PLANNED` / `IMPLEMENTED` / `TESTED` / `VERIFIED`).
  - `AGENTS.md` — Full read, reconciliation of outdated notes (`MAX_TOOLS_PER_TURN = 6`, resolved `v1.0.52` watchpoints), and merged locked roadmap rules.
- **Part 2 AI Brain & Context Engine Upgrades (Reused Existing `brain/` Layer — Zero Duplicate Engines):**
  - `AIContextProvider.kt` — Pure testable `selectRelevantMemories()` with `memoryPaused` privacy enforcement and `DeveloperIdentity` override filtering; bounded `assembleBoundedContext(maxTurns = 20, maxTotalChars = 4000)`; future `planTier`/`modeLabel` digest hooks.
  - `AIToolOrchestrator.kt` — Added `TOOL_TIMEOUT_MS = 12_000L` via `withTimeout`, strict `CancellationException` propagation, honest timeout reporting, and testable `validateToolArgs()` companion helper.
  - `AIBrain.kt` — Bounded context & `memoryPaused` enforcement in `processInput()`, full profile/instructions/girlfriendMode forwarding in `assembleSystemPrompt()`, and thread-safe `DuplicateRequestGuard` (`1200ms` window).
  - `app/src/test/java/com/venomai/free/brain/AIBrainEngineTest.kt` — 12 new JUnit tests covering intent classification, follow-ups, bounded context, memory ranking & pause privacy, identity-override filtering, unknown-fact honesty, tool arg & outcome validation, duplicate request guard, secret log redaction, and `LIVE_VOICE` vs `TEXT_CHAT` separation (**56 total automated CI JUnit tests across 8 files**).
- **Verification Status:** Statically audited in sandbox (`DeviceToolsExecutor.kt` untouched, 0 missing imports, 56 JUnit `@Test` methods); Gradle build, CI unit tests (`testDebugUnitTest assembleDebug assembleRelease`), and physical Android device verification run via GitHub Actions + APK install.

### Part 3 — Firebase Realtime Database Backend Integration (`v1.0.56`, `versionCode = 57`)
- **Status:** Implemented & statically audited in sandbox; CI unit tests (**66 total across 9 test files**), Gradle Debug/Release build, and physical Android device verification run via GitHub Actions + APK install. Production RTDB rules (`firebase/database.rules.json`) must be published in Firebase Console by the owner (NOT live-tested from sandbox).
- **Firebase Services Used:** `firebase-database` (RTDB) + `firebase-analytics` (privacy-conscious allowlisted events only) via `firebase-bom:33.7.0` and `com.google.gms.google-services:4.4.2`.
- **Firebase Services Explicitly NOT Used:** `firebase-storage`, `firebase-auth` (zero login/signup/anonymous auth in Venom AI user app), `firebase-functions`, Blaze paid tier.
- **New Files:**
  - `app/google-services.json` — Official client config for `venom-ai-pro` (`com.venomai.free`, `asia-southeast1` RTDB).
  - `app/src/main/java/com/venomai/free/data/remote/FirebaseRtdbPaths.kt` — Canonical RTDB URL, schema version (`1`), and public/license/admin path constants.
  - `app/src/main/java/com/venomai/free/data/remote/FirebaseRtdbModels.kt` — Typed `@Serializable` models + fault-tolerant `RtdbPayloadMapper`.
  - `app/src/main/java/com/venomai/free/data/remote/FirebaseRtdbRepository.kt` — Spark quota-conscious repository (`60s` `SparkRefreshLimiter`, local offline cache `venom_rtdb_cache`, read-only `/public` sync, per-key `/licenses_public_status/<keyId>` lookup, lightweight `/public/maintenance` listener with `detachListeners()` in `VenomViewModel.onCleared()`).
  - `app/src/main/java/com/venomai/free/data/remote/VenomAnalytics.kt` — Allowlisted, sensitive-key-blocked Analytics wrapper.
  - `firebase/database.rules.json` & `FIREBASE_RTDB_SCHEMA.md` — Production RTDB rules (default root deny, public read-only `/public`, non-listable `/licenses_public_status/$keyId`, admin-UID-only writes) and honest Spark security limitations disclosure.
  - `app/src/test/java/com/venomai/free/data/remote/FirebaseRtdbIntegrationTest.kt` — 10 automated JUnit tests.
- **Preserved Locked Systems:** All 21 device & memory tools (`DeviceToolsExecutor.kt` byte-identical), `DeveloperIdentity.kt`, Gemini Live, Chat, Girlfriend Mode, Voice Studio, Personal Info, Custom Instructions, 8 ORB styles, signing keystore, and GitHub OTA updater remain intact.

### Part 4 — Subscription, Plans & Customer License System (`v1.0.57`, `versionCode = 58`)
- **Status:** Implemented & statically audited in sandbox; CI unit tests (**74 total across 10 test files**), Gradle Debug/Release build, and physical Android device verification run via GitHub Actions + APK install.
- **New Files:**
  - `app/src/main/java/com/venomai/free/data/model/CustomerLicenseModels.kt` — `PlanTier` (`FREE`/`PRO`/`MAX`), `LicenseStatus`, `EvaluationType` (`RESTRICTED_TRIAL`/`FULL_EVALUATION`), `LicenseEvaluator` (honest best-effort verification, expiry/revoked/suspended fallback to `FREE`, no false payment/activation success), and `toPromptContextSection()` for AI plan awareness without leaking raw keys.
  - `app/src/main/java/com/venomai/free/ui/screens/PlansLicenseScreen.kt` — Dedicated screen showing current plan/status, key entry & RTDB verification, real published RTDB plan catalog (shows clear unavailable state if unpublished — zero fake prices), manual owner purchase/support links (`/public/support`), verification history, and licensing guide.
  - `app/src/test/java/com/venomai/free/data/model/CustomerLicenseTest.kt` — 8 automated JUnit tests.
- **Wiring & Security:**
  - `SecurePreferences.kt` stores `KEY_DEVICE_INSTALL_ID` and `KEY_CUSTOMER_LICENSE_JSON` inside `EncryptedSharedPreferences`; `SystemPromptEngine.kt` injects `[6C. CUSTOMER PLAN & LICENSE STATUS]` and redacts raw license keys; wired into `VenomModels.kt`, `GeminiLiveClient.kt`, `VenomViewModel.kt`, `MenuHubScreen.kt`, `SettingsScreen.kt`, and `MainActivity.kt`.
  - **Honest Spark Limitation:** Under Spark Free + no end-user auth + no Cloud Functions, client-side license/device checks are best-effort deterrence, not 100% tamper-proof. Zero Firebase Auth, zero Firebase Storage, and all 21 locked tools (`DeviceToolsExecutor.kt`) remain 100% intact.

### Plan-Wise Entitlements & BYOK Enforcement (`v1.0.58`, `versionCode = 59`)
- **Strict BYOK Rule:** All plans (`FREE`, `PRO`, `MAX`) require the **user's own Gemini API key** (never the owner's/admin's Gemini API key).
- **`PlanEntitlementEngine.kt` (`FREE` / `PRO` / `MAX` / `EVALUATION`):**
  - **FREE:** `25` daily turns, `8` context turns, `15` memories, `2` chained tools/turn, `gemini-3.8-live`/`3.1-flash`/`2.5-flash`, `2` voices (`Fenrir`, `Aoede`), `2` ORBs (`neon_pulse`, `minimal_glow`); `Girlfriend Mode`, `Custom Instructions`, `gemini-4-live`, `Extended Thinking`, and advanced automation (`send_whatsapp_message`, `play_youtube`, `call_contact`, `get_recent_notifications`) locked.
  - **PRO:** `150` daily turns, `20` context turns, `50` memories, `4` chained tools/turn, `gemini-4-live` unlocked, all `8` voices, all `8` ORBs, all `21` tools, `Custom Instructions` up to `1200` chars.
  - **MAX:** Unlimited daily turns, `40` context turns, `150` memories, `6` chained tools/turn, all `5` models (including `Extended Thinking`), full `2500`-char `Custom Instructions`, and `Girlfriend Mode` unlocked.
- **Tests:** Added 8 JUnit tests in `PlanEntitlementEngineTest.kt` (**82 total automated CI tests across 11 files**). `DeviceToolsExecutor.kt` remains 100% locked/untouched.

### Free Plan 1-Hour/Day Voice Limit & Locked Tools (`v1.0.59`, `versionCode = 60`)
- **Free Plan Policy (Admin-Customizable via RTDB `/public/free_plan_policy`):**
  - Default `dailyVoiceMinutes = 60` (`3600` seconds/day voice chat only, tracked via `SecurePreferences.addDailyVoiceSecondsUsed` with midnight reset and 1-second live session ticker).
  - `allowToolsOnFree = false` by default — **all 21 tools and advanced features** (`Girlfriend Mode`, `Custom Instructions`, extra voices/ORBs, `gemini-4-live`, `Extended Thinking`) are **LOCKED** on Free until the user activates a valid license key (`PRO` / `MAX`).
  - When a Free user attempts any tool command, `AIToolOrchestrator` & `SystemPromptEngine` return `"Pehle license key activate karo..."` without executing `DeviceToolsExecutor.kt`.
  - **BYOK Preserved:** Every user enters their own Gemini API key across FREE, PRO, and MAX.

### PRO (1 Month) & MAX (1 Year + Future Features) (`v1.0.60`, `versionCode = 61`)
- **PRO Plan (`30` days / 1 Month):** Unlimited daily voice chat (`dailyVoiceSecondsLimit = -1`), **all 21 tools unlocked**, **all current features unlocked** (`Girlfriend Mode`, `2500`-char `Custom Instructions`, all `5` models including `gemini-4-live` & `Extended Thinking`, all `8` voices, all `8` ORBs, `6` chained tools/turn, `150` memories, `40` context turns).
- **MAX Plan (`365` days / 1 Year):** Includes **all PRO benefits** + `futureFeaturesIncluded = true` (all upcoming new Venom AI features included free to use).
- **BYOK Preserved:** Every user enters their own Gemini API key across FREE, PRO, and MAX. `DeviceToolsExecutor.kt` remains 100% untouched.

### Voice Stop/Noise Fix & Dedicated Buy Plan Screen (`v1.0.61`, `versionCode = 62`)
- **Voice Interruption & Stop Fix:** Fixed `LiveAudioEngine.kt` missing `bargeInVoicedFrames = 0` reset and added stationary room-noise gating with `160ms` `idlePreBuffer` replay so background noise stops triggering Gemini server VAD interruptions between turns; tuned `VadConfig` (`4` frames / `160ms`, `2` voiced frames, `minBargeInRmsAec = 0.105f`) and added instant `"stop"` / `"ruko"` / `"chup"` / `"band karo"` voice stop-word cancellation in `VenomViewModel.onInputTranscription()`.
- **Dedicated Buy Plan Screen (`BuyPlanScreen.kt`):** Added `AppScreen.BuyPlanSection` with `PRO` (1 Month) / `MAX` (1 Year) selector, complete step-by-step purchase & licensing guide, admin-published `WhatsApp` / `Telegram` / `Instagram` / `Email` contacts (`/public/support` with `instagramUrl`), 1-tap copy order message, and direct `"Already Have a Key? Activate Now"` flow.

### Buy Plan USD/INR Live Converter, Discount% & Real-Time RTDB Sync (`v1.0.62`, `versionCode = 63`)
- **Real-Time RTDB `/public` Listener (`FirebaseRtdbRepository.kt`):** Added `attachPublicRealtimeListener()` (detached in `onCleared()`) so Admin Panel updates to plan `priceUsd`, `discountPercent` (e.g. `40% OFF`), `usdToInrRate`, and `/public/support` (`whatsappUrl`, `instagramUrl`, `telegramUrl`, `supportEmail`) reflect live in the app.
- **`BuyPlanScreen.kt` UI & Live Converter:** Fixed text wrapping/clipping on PRO/MAX cards, added `$ USD` / `INR` toggle + live `https://api.frankfurter.app/latest?from=USD&to=INR` market rate converter (with RTDB/85.0 offline fallback), warm greeting-style copyable request message, full-width contact cards, and `32.dp` bottom padding.
- **Tests:** Total **83 automated CI JUnit tests across 11 files**; `DeviceToolsExecutor.kt` remains 100% untouched.

### Persistent Anti-Clear-Data Free 1-Hour Voice Quota (`v1.0.63`, `versionCode = 64`)
- **Permanent Device Quota ID (`SecurePreferences.getPermanentDeviceQuotaHash()`):** Uses SHA-256 of `Settings.Secure.ANDROID_ID` (survives APK updates, uninstalls, and Android **Clear All Data**). In-app `clearAll()` also preserves today's local voice seconds.
- **RTDB Sync (`/free_voice_usage/$deviceId`):** `FirebaseRtdbRepository.syncFreeVoiceUsage()` merges `max(local, remoteForToday)` on startup, and `VenomViewModel` pushes `secondsUsed` every `10s` + on session stop/limit. RTDB rules deployed directly on Firebase Console (`venom-ai-pro`) enforce monotonic non-decreasing same-day writes (`newData >= data`).
- **Honest Spark Limitation:** Requires network connectivity after Clear All Data to restore remote usage; offline fresh clear-data cannot be restored until network reconnects.

### Owner Voice ID & Anti-Interruption System (`v1.0.64`, `versionCode = 65`)
- **All-Plan Owner Voice ID (`PlanEntitlementEngine.kt`):** `ownerVoiceIdAllowed = true` across `FREE`, `RESTRICTED_TRIAL`, `PRO`, and `MAX` (updated in `v1.0.65`, `versionCode = 66`).
- **Pure Kotlin Real-Time DSP Engine (`SpeakerEmbeddingEngine.kt`):** On-device 26-band MFCC + Delta-MFCCs + utterance-level CMVN + fundamental pitch F0 + spectral centroid/rolloff (`56`-dim L2-normalized embedding) with `<15ms` cosine similarity verification and `0 MB` APK bloat.
- **Stage 4 Speaker Gate & Zero-Cutoff Pipeline (`LiveAudioEngine.kt`):**
  - `400ms` rolling `idlePreBuffer` prevents opening-syllable clipping.
  - `200ms` onset verification (`OWNER_VERIFY_WINDOW_FRAMES = 5`) + `800ms` utterance-level grace hangover (`OWNER_UTTERANCE_HANGOVER_FRAMES = 20`) ensures verified Owner speech never cuts off mid-sentence.
  - Non-owners, TV/media voices, far-field chatter, and cough/sneeze impulses are silently dropped before Gemini Live without interrupting active AI playback.
  - Supports Bluetooth mic compensation (`-0.03f`), active AI speaking boost (`+0.04f`), and `>= 0.90f` safe auto-adapt (`5%` blend).
- **Encrypted Storage & Multilingual 10-Sentence Enrollment (`OwnerVoiceStore.kt`, `OwnerVoiceEnrollmentRecorder.kt`, `OwnerVoiceEnrollmentSentences.kt`, `OwnerVoiceIdScreen.kt`):**
  - AES256-GCM `EncryptedSharedPreferences` storage; auto-disables lock if last owner is deleted; 15-minute temporary pause option.
  - 10 unique sentences per language (`Hinglish`, `Hindi`, `English`, `Urdu`) with `1.4s` room noise calibration, live waveform visualizer, DSP SNR/clarity/clipping checks, and Android 13+ `SpeechRecognizer` pipe word verification.
- **Tests:** Added 6 JUnit tests in `SpeakerEmbeddingEngineTest.kt` + 1 test in `PlanEntitlementEngineTest.kt` (**91 total automated CI tests across 12 files**). `DeviceToolsExecutor.kt` remains 100% locked/untouched.

### Real-World Mic SNR & Active-Speech Calibration Fix (`v1.0.66`, `versionCode = 67`)
- **Unified PCM Scale (`1/32768f`):** Aligned `OwnerVoiceEnrollmentRecorder`, `SpeakerEmbeddingEngine`, and `LiveAudioEngine` (`ambientFloor * (8000f / 32768f)`) so `VAD` (`1/8000f`) and `SpeakerEmbeddingEngine` (`1/32768f`) never mismatch by 4x.
- **Active-Speech SNR & Auto-Gain (`SpeakerEmbeddingEngine.kt`):** Enrollment SNR uses the top 40% energetic frames (ignoring leading/trailing tap silence) and normalizes soft mic gain (`up to 4x`) before MFCC/pitch extraction.

### Connected-Speech Enrollment Fix (`v1.0.67`, `versionCode = 68`)
- **Active Voiced Duration (`OwnerVoiceEnrollmentRecorder.kt`):** Replaced `syllablePeaks < 4` (which falsely rejected smooth connected speech) with `durationSec * voicedRatio >= 0.35f`, tuned Hinglish `SpeechRecognizer` threshold to `35%`, and boosted waveform responsiveness (`7.5x`).

### Strict Speaker Separation & Echo-Tail Gate Fix (`v1.0.68`, `versionCode = 69`)
- **`LiveAudioEngine.kt`:** Scoped `isInEchoTail` bypass to `!ownerGateActive` so post-playback speech is always verified by Stage 4 Owner Voice Gate.
- **`SpeakerEmbeddingEngine.kt`:** Mean-centered `MFCC[1..25]` + mean-centered `std[1..25]` (zero all-positive bias) + Pitch F0 guard (`relPitchDiff > 0.20f` penalty) so different voices / impersonations are strictly rejected.

### Unified Acoustic Pipeline & Short-Window Matching (`v1.0.69`, `versionCode = 70`)
- **`OwnerVoiceEnrollmentRecorder.kt`:** Switched to `VOICE_COMMUNICATION` + `NoiseSuppressor` to match `LiveAudioEngine.kt` 1:1.
- **`SpeakerEmbeddingEngine.kt` & `LiveAudioEngine.kt`:** Time-scale-invariant `MFCC[1..16]` (no short-window `std` variance mismatch), `280ms` (`7` frames) onset window with `120ms` sliding re-evaluation on borderline opening consonants, and `>30%` Pitch F0 guard.

### Real-Speech Calibrated Owner Verification (`v1.0.70`, `versionCode = 71`)
- **`LiveAudioEngine.kt`:** Gated unverified onset strictly on `analysis.isSpeechCandidate && analysis.isVoicedSpeech` with `8`-frame (`320ms`) window and `900ms` reject cooldown to prevent room-noise block spam.
- **`SpeakerEmbeddingEngine.kt`:** Calibrated short-window real-speech verification with Pitch F0 agreement (`±22%` bonus, `>28%` penalty) and `voicedRatio < 0.05f` impulse floor.

### Owner Voice ID Production Fix (`v1.0.71`, `versionCode = 72`)
- **Diagnosis & Architecture (`DIAGNOSIS.md`, `VoiceGateStateMachine.kt`):** Separated enrollment quality (`qualityScorePercent`) from live pure-cosine verification (`SpeakerEmbeddingEngine.verifyWindow`), stored per-sentence templates (`sentenceEmbeddings`) + `originalEmbedding` + `embeddingVersion = 2` (`featureConfig = "mfcc16_centered_v2"`), aligned live onset to `480 ms` (`12` frames) with `3`-frame unvoiced tolerance and `250 ms` bounded cooldown, unified `Live Voice Test` via `verifyRecordedSampleThroughGate()`, added `[VOICE_TURN:<requestId>]` reply-path logging, and added `VoiceGateStateMachineTest.kt` (**97 total automated CI tests across 13 files**).

### Firebase RTDB Security Rules Deployment Policy
- Live Realtime Database rules for `venom-ai-pro` (`https://venom-ai-pro-default-rtdb.asia-southeast1.firebasedatabase.app`) are validated and deployed directly to Firebase Console (`venom-ai-pro`) rather than stored inside the Android app repository.

---

### Manual Smart Memories Add Feature (`v1.0.82`, `versionCode = 83`)
- **UI (`SectionScreens.kt`, `MainActivity.kt`):** Added a `+ Add Memory` action card & empty-state CTA in `MemoriesSectionScreen`, a full **Add Memory** dialog (content field, empty validation, category chips `Personal`/`Preferences`/`Work`/`Important`/`General`, duplicate hint, 200-fact limit guard, Save/Cancel), a **Delete Memory?** confirmation dialog, duplicate/empty checks in Edit dialog, and a `MANUAL` badge on manually saved entries.
- **Persistent Storage & AI Protection (`VenomModels.kt`, `MemoryStore.kt`, `DeviceToolsExecutor.kt`):**
  - Added `MemoryEntry.isManual` (defaults `false` for existing `memory.json` compatibility).
  - Enforced the `200` saved facts cap (`MemoryStore.MAX_MEMORIES = 200`) without silently evicting older memories (`limitReached = true`).
  - Protected `isManual == true` memories from automatic AI `remember` overwrites (`blockedManualOverwrite = true`) and automatic AI `forget` deletion (`includeManual = false`), while preserving voice-command save/edit/delete for voice memories.
- **AI Context & Live Recall (`VenomViewModel.kt`, `SystemPromptEngine.kt`, `AIContextProvider.kt`):**
  - Added `VenomViewModel.addManualMemory()` and `refreshLiveSessionAfterMemoryChange()` so adding, editing, or deleting a memory immediately updates active Text Chat & Gemini Live `systemInstruction`.
  - Annotated manual memories as `[Category | Manual]` in `SystemPromptEngine.buildMemoryUsageSection()` and lowered `AIContextProvider.tokenize()` minimum token length to `2`.
- **Tests:** Added 4 JUnit tests in `app/src/test/java/com/venomai/free/data/storage/MemoryStoreManualFeatureTest.kt` verifying persistence across restart, search/category filters, edit/delete AI context removal, duplicate/AI protection, and the 200-fact limit.

---

### Professional AI Agent Tool-Calling System (`v1.0.83`, `versionCode = 84`)
- **Architecture (`AppToolRegistry.kt`, `GeminiChatClient.kt`, `GeminiLiveClient.kt`, `AIToolOrchestrator.kt`, `VenomViewModel.kt`):**
  - Centralized **8 approved app-control tools** in `AppToolRegistry.approvedTools` with validated schemas, `ToolExecutionStatus` (`PENDING`, `RUNNING`, `SUCCESS`, `FAILED`), duplicate/loop guards, and honest failure reporting (`AIResponseValidator`).
  - **AI Chat (`GeminiChatClient.kt`):** Uses Gemini REST `generateContent` (`gemini-2.5-flash`) with multi-round `functionCall` → `functionResponse` tool execution when Live Voice is idle, sharing `executeUnifiedToolBatch()` with Gemini Live.
  - **Gemini Live (`GeminiLiveClient.kt`):** Registers `AppToolRegistry` declarations alongside the 21 preserved device/memory declarations (`buildAllToolsJsonArray()`), routes `onToolCalls` through `executeUnifiedToolBatch()`, and defers live reconnects until `onTurnComplete` (`pendingLiveReconnectAfterTurnReason`) + rolls back failed Live model handshakes (`pendingModelSwitchRollbackId`).
- **The 8 Approved Tools & Schemas:**
  1. `change_orb(action: set|restore_previous|list, style?)` → `VenomViewModel.executeChangeOrbTool()` (`OrbStyle`, `KEY_PREVIOUS_ORB_STYLE`, plan orb check).
  2. `change_language(action: set|get_current|list, language?)` → `VenomViewModel.executeChangeLanguageTool()` (`VenomPresets.locales` + `GirlfriendModeConfig.conversationLanguage`, honest UI-vs-assistant distinction, rejects unsupported languages).
  3. `manage_custom_instructions(action: add|view|edit|delete|enable|disable, content?, target?, confirm?)` → `VenomViewModel.executeManageCustomInstructionsTool()` + `AppToolRegistry.applyCustomInstructionMutation()` (non-destructive add, ambiguity check, `confirm=true` guard before delete, `2500`-char/plan cap).
  4. `switch_live_model(action: set|list|get_current|restore_previous, model?)` → `VenomViewModel.executeSwitchLiveModelTool()` (`VenomPresets.models`, preserves `gemini-3.8-live` default, auto-rollback on failed handshake, never modifies Chat REST model).
  5. `manage_app_update(action: check|download|status|install)` → `VenomViewModel.executeManageAppUpdateTool()` + `startBackgroundApkDownload()` (`GitHubUpdateManager`, background `isBackgroundMode = true` progress + notification, APK package/version check, `REQUEST_INSTALL_PACKAGES` + user confirmation dialog).
  6. `manage_persona_studio(action: open|set|restore_previous|list|get_current, persona?)` → `VenomViewModel.executeManagePersonaStudioTool()` (opens `AppScreen.PersonaSection`, switches/restores `VenomPresets.personaPresets` & `voicePersonalities`).
  7. `toggle_girlfriend_mode(enabled: Boolean)` → `VenomViewModel.executeToggleGirlfriendModeTool()` (checks `girlfriendModeAllowed` + `dailyGirlfriendSecondsLimit`, restores normal Venom AI when OFF).
  8. `manage_gf_name(action: get|set|reset, name?)` → `VenomViewModel.executeManageGfNameTool()` (`GirlfriendModeConfig.validateCompanionName`, persists in `SecurePreferences`, updates UI & active Live session).
- **Testing & Verification:**
  - Unit tests in `app/src/test/java/com/venomai/free/brain/tools/AppToolRegistryTest.kt` (9 `@Test` methods).
  - Test both **AI Chat** (Live Voice OFF via REST function calling) and **Gemini Live** (Live Voice ON via WebSocket tool calls) for all 8 tools, plus unsupported arguments, permission denials, duplicate call skipping, and app-restart persistence.

---

### Tool 6, Tool 7 & Greeting Introduction Fixes (`v1.0.84`, `versionCode = 85`)
- **Explicit-Only Self-Introduction (`SystemPromptEngine.kt`, `GirlfriendModeConfig.kt`):**
  - Removed unconditional self-introduction directives from `buildIdentitySection()` and `GirlfriendModeConfig.toPromptSection()`, replacing them with a strict `GREETING & INTRODUCTION RULE` so neither normal Venom AI nor Girlfriend Mode introduces itself on `"hello"`, `"hi"`, `"namaste"`, or Live reconnects unless explicitly asked.
- **Persona Studio Tool 6 (`manage_persona_studio`) & AI Chat Post-Tool Prompt Refresh (`SystemPromptEngine.kt`, `AppToolRegistry.kt`, `GeminiChatClient.kt`, `VenomViewModel.kt`):**
  - Separated `settings.systemInstruction` out of Identity Lock into `[2A. ACTIVE PERSONA STUDIO]` and passed `systemInstructionProvider` into `GeminiChatClient.sendMessage()` so Chat tool calls (`manage_persona_studio`, `toggle_girlfriend_mode`, `change_language`, `manage_custom_instructions`, `manage_gf_name`) immediately update the final reply turn.
  - Handled `action="set", persona="previous"` (and `"pichla"`/`"last"`) cleanly, supported `action="open"` with an optional `persona`, prevented unrelated `voicePersonality` overwrites during `restore_previous`, normalized `"persona"`/`"mode"`/`"style"` suffixes in `resolvePersona()`, and surfaced active Girlfriend Mode override notices.
- **Girlfriend Mode Tool 7 (`toggle_girlfriend_mode`) Reliability (`AppToolRegistry.kt`, `AIReasoningEngine.kt`, `VenomViewModel.kt`):**
  - Added `AppToolRegistry.resolveGirlfriendToggleEnabled()` for flexible boolean, string (`"on"`/`"off"`/`"enable"`/`"disable"`), and `action` argument parsing, broadened `AIReasoningEngine.detectToolMatch()` for short GF commands, and updated `reconnectLiveWithCurrentState()` to transition cleanly through `LiveConnectionState.RECONNECTING`.
- **Tests:** Expanded `AppToolRegistryTest.kt` to **10 `@Test` methods**.

---

### Venom AI Build Studio — 10-Part Roadmap (`v1.0.85+`)
#### Implemented (Part 1/10 — Inspection, Build Studio Shell & Paid Access)
- **Codebase & Docs Reconciliation:** Reconciled outdated `AGENTS.md` baselines (29 total tools, 200-entry `MemoryStore`, `GeminiChatClient`, Firebase Spark RTDB, Build Studio shell) while preserving all existing rules and milestone logs.
- **Build Studio Theme Engine (`ui/theme/Theme.kt`, `VenomModels.kt`, `SecurePreferences.kt`):**
  - Added `BuildStudioThemeMode` (`SYSTEM`, `LIGHT`, `DARK`) persisted cleanly in `SecurePreferences` (`KEY_BUILD_STUDIO_THEME`).
  - Added `VenomBuildStudioTheme` with Material 3 Light & Dark `ColorScheme`s, animated palette transitions (`animateColorAsState`), and dynamic edge-to-edge status/navigation bar contrast in `MainActivity.kt`.
- **Build Studio Shell & Navigation (`buildstudio/BuildStudioModels.kt`, `buildstudio/ui/BuildStudioScreen.kt`, `MenuHubScreen.kt`, `VenomViewModel.kt`, `MainActivity.kt`):**
  - Added **Build Studio** section card in `MenuHubScreen` → `AppScreen.BuildStudioSection` with responsive `BoxWithConstraints` compact/wide layout, animated Material 3 cards, theme segmented control, BYOK key status, and authoritative plan-access display (with zero dead buttons or unbuilt Part 2–10 screens).
- **Paid Access Entitlements (`PlanEntitlementEngine.kt`, `BuildStudioModels.kt`):**
  - Added `buildStudioWebsiteBuilderAllowed` and `buildStudioAndroidZipBuilderAllowed` plus `BuildStudioAccessResolver.resolve()`.
  - Strictly locked both Website Builder and Android ZIP Builder on `FREE`, expired/revoked/suspended licenses, and `RESTRICTED_TRIAL` (even when `allowPremiumFeaturesOnFree` is toggled), while unlocking all eligible paid plans (`PRO`, `MAX`, `AdminUnlimited`).
- **Tests Added:** Updated `PlanEntitlementEngineTest.kt` and added `app/src/test/java/com/venomai/free/buildstudio/BuildStudioAccessTest.kt`.

#### Implemented (Part 2/10 — AI Providers & Fallback, `v1.0.86`, `versionCode = 87`)
- **Separate Coding Pipelines (`BuildStudioProviderModels.kt`, `BuildStudioAiProvidersScreen.kt`, `VenomViewModel.kt`, `MainActivity.kt`):**
  - Independent configurations for **Website Builder** vs **Android App Builder** supporting **Google Gemini**, **OpenRouter**, **Groq**, **NVIDIA NIM**, and **Custom Provider** (configurable endpoint, `CustomAuthType`, custom headers, manual model ID, optional custom model name, real HTTP **Fetch Models**, **Apply Model**, config validation, real **Test Connection**, and **Run Real Inference Test**).
- **Fallback & Retry Engine (`BuildStudioFallbackExecutor.kt`, `BuildStudioProviderClient.kt`):**
  - Priority-ordered fallback list (`Move Up/Down`), `automaticFallbackEnabled` toggle, manual primary switch, same-provider retry on temporary errors (`408`/`429`/`5xx`/timeouts), optional user confirmation dialog (`PendingFallbackSwitchPrompt`), and per-project provider override support (`projectProviderOverrides`).
- **Strict Key Isolation (`SecurePreferences.kt`, `AIResponseValidator.kt`, `AIBrain.kt`):**
  - Dedicated encrypted coding key/header slots (`bs_provider_key_*`, `bs_provider_headers_*`) in `EncryptedSharedPreferences`; **never** falls back to or uses Gemini Live voice `KEY_API_KEY`; all keys scrubbed by `AIResponseValidator.sanitizeLogMessage()`.
- **Tests Added:** 5 unit tests in `app/src/test/java/com/venomai/free/buildstudio/BuildStudioProvidersTest.kt` covering Website vs Android separation, validation/custom headers, Live voice key isolation, real local HTTP model fetch/test/inference, temporary retry + priority fallback + user switch confirmation + per-project override, and log redaction.

#### Implemented (Part 3/10 — Local Storage, My Projects & Permissions, `v1.0.87`, `versionCode = 88`)
- **Storage & Permissions (`BuildStudioProjectModels.kt`, `BuildStudioProjectRepository.kt`, `BuildStudioStoragePermissions.kt`, `PermissionsSectionScreen.kt`, `AndroidManifest.xml`):**
  - Atomic `projects_index.json` + per-project folders (`filesDir/buildstudio/projects/<id>/`), overwrite confirmation guards, SAF/Downloads/Share exports, `MANAGE_EXTERNAL_STORAGE` + Android <= 10 storage permissions + Settings shortcut + graceful SAF/internal fallback.
- **My Projects (`BuildStudioProjectsScreen.kt`):** Search, type/favorite/folder filters, sort, rename, duplicate, delete confirmation, favorite, folder/tags editor, and storage usage stats.

#### Implemented (Part 4/10 & Part 5/10 — Website Generation, Preview, AI Targeted Editing & History, `v1.0.87`, `versionCode = 88`)
- **Website Builder (Paid Only) (`WebsiteGeneratorEngine.kt`, `BuildStudioWebsiteBuilderScreen.kt`):**
  - Single-file `index.html` (embedded CSS/JS, no React/Next.js/npm), background execution + `CHANNEL_BUILD_STUDIO` notification + Cancel/Retry, real stage monitoring, secure `WebView` (Mobile/Desktop/Full-Screen), Open in Chrome, Download/SAF/Share HTML, and My Projects persistence.
- **AI Website Editing & Version History (`WebsitePatchEngine.kt`, `BuildStudioProjectRepository.kt`):**
  - Visual Element Selection (`extractEditableElements`), targeted `<<<SEARCH ... === ... >>>` patching, Before/After Diff Viewer, Undo/Redo, Version History/Restore, automatic pre-edit backup, and rollback on failure.

#### Implemented (Part 6/10 — Android App ZIP Builder, `v1.0.87`, `versionCode = 88`)
- **Android ZIP Builder (Paid Only) (`AndroidZipGenerator.kt`, `BuildStudioAndroidBuilderScreen.kt`):**
  - Generates Kotlin + Jetpack Compose + Material 3 + Gradle Kotlin DSL ZIPs bundling verified official `gradle/wrapper/gradle-wrapper.jar` (`assets/buildstudio/gradle-wrapper.jar`), `AGENTS.md`, `BUILD_INSTRUCTIONS.md`, unit test scaffold, ZIP integrity + SHA-256 verification, Download/SAF/Share ZIP, and honest **Unverified** badge until Gradle runs in a supported environment.
- **Tests Added:** `app/src/test/java/com/venomai/free/buildstudio/BuildStudioParts3To6Test.kt` (4 JUnit tests covering My Projects CRUD/overwrite, single-file Website generation/validation, targeted patching/diff/undo-redo/backup, and Android ZIP bundling/wrapper verification).

#### Implemented (Chat UI + Parts 7–9/10 — `v1.0.88`, `versionCode = 89`)
- **Dedicated Build Studio Chat UI & Multi-Format File Agent (`BuildStudioScreen.kt`, `BuildStudioChatEngine.kt`):**
  - Upgraded `BuildStudioScreen` into a multi-section Studio workspace (`Chat`, `AI Config`, `Projects`, `Website`, `Android ZIP`, `Deploy`, `Backup & Restore`) with real task execution tracking and downloadable `.pdf` (`PurePdfDocumentBuilder`), `.zip`, `.md`, `.txt`, `.html`, `.json`, `.kt` artifacts powered strictly by Part 2 `BuildStudioFallbackExecutor` (never using Gemini Live voice keys).
- **Part 7 — Gemini Live Voice & Project Intelligence (`BuildStudioProjectIntelligence.kt`, `BuildStudioProjectsScreen.kt`, `VenomViewModel.kt`):**
  - Added `BuildStudioProjectIntelligenceEngine` (project matching, real local file inspection, implemented/pending/issues detection), `BuildStudioVoiceCoordinator` wired into Gemini Live voice turns (`maybeHandleBuildStudioVoiceCommand`) enforcing Paid gates and Part 2 coding providers, plus Project Intelligence view/edit/clear controls in `BuildStudioProjectsScreen`.
- **Part 8 — Website Deployment Assistant (`WebsiteDeploymentAssistant.kt`, `BuildStudioDeployScreen.kt`):**
  - Added Mobile & Desktop guides tailored to active website projects for Firebase Hosting (plus compulsory 10-step Mobile + Termux Firebase guide & common errors), GitHub Pages, Netlify, Cloudflare Pages, official Spark/Starter/Pro quota disclosures, My Projects hosting persistence, and real OkHttp live URL HTTP verification.
- **Part 9 — Backup & Restore Center (Paid Only) (`BuildStudioBackupManager.kt`, `BuildStudioBackupScreen.kt`, `PlanEntitlementEngine.kt`, `SystemPromptEngine.kt`):**
  - Locked `buildStudioBackupRestoreAllowed` for Free/expired/revoked plans and unlocked for `PRO`/`MAX`/`AdminUnlimited`; implemented AES-256-GCM + PBKDF2 password-encrypted complete/selective ZIP backups (never exporting API keys unencrypted), Restore Preview, SHA-256/schema/tamper checks, backup history, scheduled frequency preference (`OFF`/`DAILY`/`WEEKLY`), automatic pre-restore rollback, and `[6D]` Plan Entitlements Matrix in `SystemPromptEngine`.
- **Tests Added:** `app/src/test/java/com/venomai/free/buildstudio/BuildStudioParts7To9AndChatTest.kt` (6 JUnit tests covering Free/Pro/Max Backup entitlements, Project Intelligence inspection & voice intent detection, Deployment guides & real `ServerSocket` HTTP 200/404 live URL verification, AES-256-GCM backup key exclusion + tamper/password rejection, `BuildStudioChatEngine` `.pdf`/`.zip`/`.md`/`.txt` generation, and `[6D]` prompt matrix).

#### Implemented (Advanced Build Studio Workspace Upgrade — `v1.0.89`, `versionCode = 90`)
- **AI Chat, Conversation History & Task Engine (`BuildStudioChatEngine.kt`, `BuildStudioTaskEngine.kt`):**
  - Multi-turn conversation persistence (`StudioConversationRepository`), active project context injection, non-generic engineering prompt + output verification, real execution stage telemetry, Stop/Regenerate/Continue/Edit & Resubmit, and persisted Task Queue (`Pending`/`Planning`/`Running`/`Paused`/`Completed`/`Failed`/`Cancelled`) with duplicate-retry prevention.
- **File Generation & Preview Studios (`BuildStudioFileStudios.kt`):**
  - **Markdown Studio** (Source/Split/Preview/Full-Screen, real Markdown renderer with tables/checklists/syntax-highlighted code fences + Copy Code, formatting toolbar, Find/Replace, Undo/Redo, Auto-save), **PDF Studio** (multi-page `%PDF-1.4` + `PdfRenderer` preview/zoom/page nav), **TXT & Code Studio**, and **ZIP Studio** (`ZipArchiveInspector` entries/sizes/integrity).
- **Responsive UI, Project File Explorer & Settings (`BuildStudioScreen.kt`, `BuildStudioProjectsScreen.kt`, `VenomViewModel.kt`, `MainActivity.kt`):**
  - Redesigned non-clipped `FlowRow` bottom composer, Generated Files actions (Open Studio / Download / SAF / Share / Rename / Delete), `+ New Project` & interactive **Project File Explorer** (with automatic pre-edit backups), and dedicated **Build Studio Settings** modal.
- **Tests Added:** `app/src/test/java/com/venomai/free/buildstudio/BuildStudioWorkspaceUpgradeTest.kt` (5 JUnit tests covering multi-page PDF generation/validation, ZIP archive inspection, conversation & artifact persistence/rename/delete, task lifecycle + duplicate-retry block, and project context + execution stage callbacks).

#### Implemented (Persistent Workspace & Incremental File Editing — `v1.0.90`, `versionCode = 91`)
- **Persistent Cloud-Style Local Workspace & Incremental Operations (`WorkspacePatchAndCommandEngine.kt`, `BuildStudioProjectRepository.kt`, `BuildStudioChatEngine.kt`):**
  - Bound active persistent workspace projects across Build Studio Chat turns (`activeStudioWorkspaceProjectId`), added safe ZIP import (`importZipArchiveAsProject`) + verified updated ZIP export (`exportProjectAsVerifiedZip`), incremental `create`/`edit`/`patch`/`rename`/`delete` operations preserving untouched files, automatic checkpoint backup & rollback on validation error, real workspace-scoped `ProcessBuilder` shell/Python execution (`executeWorkspaceCommand`), and live `fileChanges` + `commandRuns` UI cards in `BuildStudioScreen.kt`.
- **Tests Added:** `app/src/test/java/com/venomai/free/buildstudio/BuildStudioPersistentWorkspaceTest.kt` (4 JUnit tests covering ZIP import -> incremental `.md`/`.json` patch -> untouched file preservation -> updated ZIP export, invalid JSON auto-rollback, real shell command execution + unsafe command blocking, and end-to-end `BuildStudioChatEngine` incremental workspace operations).

#### Implemented (Autonomous Voice Build Studio, Localhost Server & Native Notifications — `v1.0.91`, `versionCode = 92`)
- **Localhost HTTP Server (`LocalWebsiteServer.kt`):** Genuine `127.0.0.1:<free_port>` `ServerSocket` serving `index.html` and local workspace assets with Start / Restart / Stop controls and Android Chrome launch (`http://127.0.0.1:PORT`).
- **Voice Announcements, Confirmation & Native Notifications (`VenomViewModel.kt`, `BuildStudioProjectIntelligence.kt`, `MainActivity.kt`):** Deduplicated completion/error voice announcements, `"Yes, run it."` / `"Haan, run kar do."` / `"Open website in Chrome."` voice confirmation handling, and `NotificationManagerCompat` notifications with `PendingIntent` deep-linking to the exact project/screen (NO Firebase Push/FCM).
- **Real-Time Execution Dashboard (`BuildStudioScreen.kt`):** Animated `LinearProgressIndicator` timeline, Stop button, and **Live Summary** + Localhost controls modal.
- **Tests Added:** `app/src/test/java/com/venomai/free/buildstudio/BuildStudioAutonomousVoiceAndLocalhostTest.kt` (3 JUnit tests covering real `127.0.0.1:PORT` HTTP 200/404/restart/stop, voice confirmation & edit intent detection, and single-file `index.html` incremental patch + project memory recovery across reload).

#### Implemented (Dedicated Interrupt & Barge-In Section + Self-Interrupt Fix — `v1.0.92`, `versionCode = 93`)
- **Dedicated Interrupt & Barge-In Screen (`InterruptBargeInScreen.kt`, `MenuHubScreen.kt`, `VenomModels.kt`, `SecurePreferences.kt`):**
  - Added persisted toggles (`bargeInEnabled`, `antiSelfInterruptGuardEnabled`), `BargeInSensitivity` (`LOW`/`BALANCED`/`HIGH`), `bargeInCooldownMs` (`500`/`850`/`1200`), `InterruptGateTelemetry`, and manual `Interrupt AI Now` / `Reset Counters` actions.
- **Anti-Self-Interrupt Audio Pipeline Fix (`LiveAudioEngine.kt`, `VenomViewModel.kt`):**
  - Fixed accidental AI voice self-interruptions on loudspeaker by extending active/echo-tail suppression (`320ms` / `1050ms` under Echo Guard), gating `shouldConfirmBargeInFrame` & `shouldBreakEchoTail` with voiced confidence + RMS floor checks, tracking `suppressedEchoInterruptCount` & `confirmedBargeInCount`, and suppressing server VAD `onInterrupted` echoes when Barge-In is OFF.
- **Tests Added:** `app/src/test/java/com/venomai/free/voice/InterruptBargeInControlTest.kt` (3 JUnit tests verifying echo/clap suppression, clear speech barge-in confirmation, and sensitivity settings resolution).

#### Implemented (Chat-to-Workspace Auto-Project Bridge — `v1.0.93`, `versionCode = 94`)
- **Unified Chat Coding Connection (`BuildStudioChatEngine.kt`, `VenomViewModel.kt`):** Passed full `allProjects` workspace inventory to AI, enabled `projectAction: create_project` + auto-matching existing projects by name (`targetProjectName`) + auto-binding `activeStudioWorkspaceProjectId`, and bridged Main Chat coding commands (`handleBuildStudioTextBridge`) into `BuildStudioProjectRepository`.

#### Implemented (Animated Navigation Drawer, 13 Dedicated Studio Screens & Timeout Fixes — `v1.0.94`, `versionCode = 95`)
- **Animated Drawer & Dedicated Screens (`BuildStudioScreen.kt`, `BuildStudioDrawerViews.kt`, `MainActivity.kt`, `VenomViewModel.kt`):**
  - Added Hamburger menu + `ModalNavigationDrawer` + `AnimatedContent` routing to **AI Chat**, **AI Config**, **Projects**, **Website Builder**, **Android Builder**, **Coding Workspace**, **File Manager**, **Terminal** (real `ProcessBuilder` runner), **Live Execution**, **Live Summary** (with Localhost `127.0.0.1:PORT`), **History**, **Downloads**, and **Settings** (Web AI, Android AI, Theme, Feature ON/OFF toggles).
- **Timeout Fix (`BuildStudioProviderClient.kt`):** Increased HTTP timeouts (`connect=25s`, `read=150s`, `write=45s`, `call=180s`, `retryOnConnectionFailure=true`).
- **Permanent Governance Rules:**
  - **Architecture & Security:** Preserve `com.venomai.free`, release keystore, Firebase Spark-free rules, strict Gemini Live voice-key isolation, and EncryptedSharedPreferences storage. Never expose API keys or signing secrets.
  - **UI/UX:** Keep Venom AI Material 3 themes (`System`/`Light`/`Dark`), responsive `imePadding`/`FlowRow` layouts with zero clipped controls, and zero dummy/placeholder buttons.
  - **Testing & Project Management:** Always inspect existing code first, write incremental edits with automatic pre-edit checkpoints, verify output/file integrity, run Gradle build + unit tests + lint checks, and keep `AGENTS.md` + APK backups updated.

#### Implemented (YouTube Voice Timeout & Playback Control Fix — `v1.0.95`, `versionCode = 96`)
- **YouTube Staged Timeout & Playback Controls (`AIToolOrchestrator.kt`, `DeviceToolsExecutor.kt`, `VenomAccessibilityService.kt`, `GeminiLiveClient.kt`):**
  - Added `YOUTUBE_TIMEOUT_MS = 28_000L`, separate Search (`4s`) / Video Selection (`14.5s`) / Playback Verification (`3.5s`) timeouts, `3.5s` duplicate-request guard, `performAction(ACTION_CLICK)` verification, and `action` (`play`, `pause`, `resume`, `next`, `previous`, `stop`) via `AudioManager` media keys + Accessibility player controls (preserving `allDeclared.size == 29`).
- **Tests Added:** `app/src/test/java/com/venomai/free/voice/YouTubeIntegrationTest.kt` (3 JUnit tests verifying `YOUTUBE_TIMEOUT_MS > TOOL_TIMEOUT_MS`, `play_youtube` action/query arg validation, and 29 tool declarations).

#### Implemented (`isBargeInEnabled` State & Visual Indicator — `v1.0.96`, `versionCode = 97`)
- Added `isBargeInEnabled` to `VenomUiState` (`VenomModels.kt`), `toggleBargeIn()` + `toggleBargeInEnabled()` in `VenomViewModel.kt`, and conditional `• Barge-In` visual indicator on `HomeScreen.kt` + `InterruptBargeInScreen.kt`.

#### Implemented (Gemini Live Noise Suppression, Multi-Frame VAD & Speech Confidence Filter — `v1.0.97`, `versionCode = 98`)
- **Multi-Frame VAD & Echo/Gain Hardening (`VoiceGateStateMachine.kt`, `AdvancedVoiceActivityDetector.kt`, `LiveAudioEngine.kt`):**
  - Added `listeningOnsetFrames = 3` (`120ms`) sustained speech confirmation in idle mode, `listeningConfidenceThreshold = 0.48f`, `isSpeechEnergy` confidence/voicing checks, post-gate `applySoftMicGain`, and 2-frame echo-tail break confirmation.
- **Speech Confidence & Tool Execution Guard (`SpeechConfidenceFilter.kt`, `VenomViewModel.kt`, `GeminiLiveClient.kt`, `VenomModels.kt`):**
  - Blocked non-speech hallucinations (`"Hello"`, `"Aló"`, `"¿Cómo?"`, `"[Music]"`) when local VAD / mic state does not confirm clear speech, synchronized `onSpeechConfidenceFrame` with `onInputTranscription` & `onToolCalls`, and defaulted `highSpeechSensitivity = false` (`START_SENSITIVITY_LOW`).
- **Tests Added:** `SpeechConfidenceFilterTest.kt` (5 JUnit tests) + noisy-burst onset test in `VoiceGateStateMachineTest.kt`.

#### Implemented (Favorite Contacts Module — `v1.0.98`, `versionCode = 99`)
- **UI & Settings (`FavoriteContactsScreen.kt`, `MenuHubScreen.kt`, `MainActivity.kt`, `VenomModels.kt`):**
  - Added `AppScreen.FavoriteContactsSection` & `AppScreen.FavoriteContactsSettingsSection`, Phone Contacts Picker + manual add/edit/delete, Contact Details with official Call / WhatsApp / SMS intents, confirmation dialogs, and Settings toggles/permissions.
- **Encrypted Storage, AI Context & Gemini Live Tools (`FavoriteContactsModels.kt`, `FavoriteContactsRepository.kt`, `FavoriteContactsActions.kt`, `DeviceToolsExecutor.kt`, `GeminiLiveClient.kt`, `AIToolOrchestrator.kt`, `VenomViewModel.kt`):**
  - Encrypted local storage (`EncryptedSharedPreferences`), phone normalization, duplicate/invalid-number/missing-WhatsApp handling, per-contact AI instructions & rules injected into AI context, and `manage_favorite_contacts` + Favorite-aware `call_contact` / `send_whatsapp_message` / `search_contact` (`30` declared tools).
- **Tests Added:** `FavoriteContactsRepositoryTest.kt` (5 JUnit tests) + updated `AppToolRegistryTest.kt` & `YouTubeIntegrationTest.kt` (`31` declared tools).

#### Implemented (Website Preview & Localhost Run System — `v1.0.99`, `versionCode = 100`)
- **In-App WebView & Top Toolbar (`BuildStudioWebsiteBuilderScreen.kt`, `BuildStudioDrawerViews.kt`, `BuildStudioScreen.kt`, `MainActivity.kt`):**
  - Fixed `SecureWebsiteWebView` (`WebChromeClient`, `domStorageEnabled`, `databaseEnabled`, `useWideViewPort`, `MIXED_CONTENT_COMPATIBILITY_MODE`, tag-based load deduplication, direct `127.0.0.1:PORT` loading), added top-toolbar **Run**, **Preview**, **Refresh**, **Stop**, **Open in Chrome**, and **Auto Run Website** toggle.
- **Voice `run_website` Tool & Auto-Run Flow (`GeminiLiveClient.kt`, `AIToolOrchestrator.kt`, `PlanEntitlementEngine.kt`, `VenomViewModel.kt`, `SecurePreferences.kt`):**
  - Added `run_website` (`31` declared tools), `autoRunWebsite` persistence, and auto-run vs `"Your website is ready. Would you like me to run it?"` voice flow.
- **Tests Added:** `WebsitePreviewRunTest.kt` (3 JUnit tests verifying real `127.0.0.1` HTTP server, error handling, and `run_website` arg validation).

#### Implemented (Strict 1-Device / N-Device License Binding — `v1.0.100`, `versionCode = 101`)
- Enforced `maxDevices` (`1` or exact `N` configured in Admin Panel) via `/license_device_bindings/<keyId>` in `FirebaseRtdbPaths.kt`, `FirebaseRtdbRepository.claimOrVerifyDeviceBinding()`, `VenomViewModel.activateLicenseKey()`, and `venom-ai-admin/firebase/database.rules.json`. Admin Transfer & Permanent Delete clear `/license_device_bindings/<keyId>`.

#### Implemented (Real-Time Deleted/Invalid License Deactivation — `v1.0.101`, `versionCode = 102`)
- Updated `LicenseEvaluator.evaluate()` (`CustomerLicenseModels.kt`) & `VenomViewModel.attachActiveLicenseListener()` so deleting any active customer/admin license key in Admin Panel immediately clears the key in-app, reverts to `FREE` + `INVALID`, strips entitlements, and displays real-time error feedback.
- Added `deletedActiveLicenseKeyRevertsPaidPlanToFreeAndClearsKey` in `CustomerLicenseTest.kt`.

#### Implemented (Real-Time Admin Lock Message Sync — `v1.0.102`, `versionCode = 103`)
- Updated `CustomerLicenseModels.kt`, `AIToolOrchestrator.kt`, `VenomViewModel.kt`, and `venom-ai-admin/src/pages/PlansTab.tsx` so Free-plan locked tool replies always speak the exact Admin-configured `/public/free_plan_policy/lockMessage` in real time.

#### Implemented (Real-Time App & Developer Identity Override — `v1.0.103`, `versionCode = 104`)
- Wired `/public/app_config/displayAppName` & `displayDeveloperName` via `VenomUiState.effectiveAppName()` / `effectiveDeveloperName()` into `HomeScreen.kt`, `SectionScreens.kt` (Settings + About), `SystemPromptEngine.kt`, `GeminiLiveClient.kt`, and `VenomViewModel.kt` (`policySig` includes `snapshot.appConfig`).

#### Implemented (Complete Audit & Stability Fix Pass — `v1.0.112`, `versionCode = 113`)
- **Voice & Anti-Double-Voice (`LiveAudioEngine.kt`, `SpeechConfidenceFilter.kt`, `VoiceGateStateMachine.kt`, `VenomViewModel.kt`):** Added `echoTailPreBuffer` so post-playback turns never drop opening syllables; upgraded Self-Echo Transcript Guard (`SpeechConfidenceFilter.isLikelySelfEcho`) using punctuation normalization + actual `AudioTrack` `lastAudioPlaybackTimestampMs()`; removed unused `listeningUnvoicedGap` field.
- **Quota Fallback & Secret Redaction (`GeminiLiveClient.kt`, `GeminiChatClient.kt`, `VenomViewModel.kt`, `ChatScreen.kt`):** Added `sanitizeErrorText` across Live/Chat error paths; preserved real `1008` server reasons; added non-looping `resolveNextLiveFallbackModel` (`triedLiveFallbackModels`) and `GeminiChatClient.shouldRetryWithFallbackModel` (`429`/`503`/`404`/`RESOURCE_EXHAUSTED`/`overloaded`, stopping on `401`/`403`); fixed `ChatScreen` fallback color check and `onSetupComplete` active-model logging.
- **Dark Mode Contrast, Ultra Battery Saver & Phase 1 Polish (`Theme.kt`, `ClayComponents.kt`, `VenomOrb.kt`, `HomeScreen.kt`, `Phase1UtilityToolsExecutor.kt`, `PermissionsSectionScreen.kt`):** Made `VenomColors`/`ClayColors`/`ClayDrawable` reactive to `VenomAiTheme(darkMode)` across all 22 screens; wired `capOrbFps`/`pauseParticles` into `VenomOrb`; upgraded orientation lock to `DisplayManager` + `ContextCompat.registerReceiver(..., RECEIVER_NOT_EXPORTED)`; synced Phase 1 tool permission descriptions.
- **Tests:** Expanded `SpeechConfidenceFilterTest.kt` and added `QuotaFallbackAndRedactionTest.kt` (5 new JUnit tests).

#### Implemented (Real-Time Active Model & Fallback Indicator — `v1.0.111`, `versionCode = 112`)
- **`HomeScreen.kt`, `ChatScreen.kt`, `VenomModels.kt`, `GeminiChatClient.kt`, `VenomViewModel.kt`:** Displays the exact active Live or Chat model (`activeLiveModelId` / `activeChatModelId`) and `(Fallback)` amber indicator in real time, with multi-stage Live fallback (`gemini-2.5-flash-native-audio-preview-12-2025` → `gemini-3.1-flash-live-preview`) and Chat fallback (`gemini-2.5-flash` → `gemini-2.5-flash-lite` → `gemini-2.0-flash`).

#### Implemented (Anti-Double-Voice Echo Guard + Fast Mic Pickup — `v1.0.110`, `versionCode = 111`)
- **`LiveAudioEngine.kt` & `VenomViewModel.kt`:** Post-playback echo tail set to `720ms` (`420ms` without Echo Guard) with `2`-frame voiced break (`0.54f`), plus a `2.2s` `>= 60%` word-overlap Self-Echo Transcript Guard in `onInputTranscription` so AI never hears/repeats its own voice twice.

#### Implemented (Fast Mic Pickup & Anti-Cutoff Voice Tuning — `v1.0.109`, `versionCode = 110`)
- **VAD & Audio Pipeline (`AdvancedVoiceActivityDetector.kt`, `LiveAudioEngine.kt`, `GeminiLiveClient.kt`):**
  - Lowered idle onset (`listeningMinConsecutiveFrames = 2`, `listeningConfidenceThreshold = 0.36f`, `minListeningRms = 0.015f`, `listeningHangoverFrames = 15`), relaxed idle `isSpeechEnergy` so opening/unvoiced consonants pass cleanly, shortened echo tail (`460ms`/`320ms`) with 1-frame clear-speech break, hardened `shouldConfirmBargeInFrame` (`0.64f` under Echo Guard) and `silenceDurationMs >= 320ms` to prevent mid-sentence AI cutoffs.

#### Implemented (Quota Error Fix Across Free-Tier Keys — `v1.0.108`, `versionCode = 109`)
- **Chat & Live Quota Hardening (`GeminiChatClient.kt`, `GeminiLiveClient.kt`, `VenomViewModel.kt`):**
  - `GeminiChatClient` now sends function declarations without `googleSearch` by default (`buildFunctionDeclarationsOnlyJsonArray()`) and falls back across `gemini-2.5-flash` → `gemini-2.5-flash-lite` → `gemini-2.0-flash` while parsing exact JSON `error.message`.
  - `GeminiLiveClient` + `VenomViewModel` automatically fall back once to `gemini-2.5-flash-native-audio-preview-12-2025` without `googleSearch` on `quota`/`429`/`1008`, and do not spam retries on hard quota errors.

#### Implemented (Phase 1 System & Utility Tools + Ultra Battery Saver + Transcript Search — `v1.0.107`, `versionCode = 108`)
- **10 New Utility Tools (`Phase1UtilityToolsExecutor.kt`, `DeviceToolsExecutor.kt`, `GeminiLiveClient.kt`, `VenomAccessibilityService.kt`):** `screenshot_capture_tool`, `battery_saver_mode_tool`, `dark_mode_tool`, `mute_on_off_tool`, `lock_screen_tool`, `reading_mode_tool`, `vibrate_mode_tool`, `ultra_battery_saver_mode_tool`, `lock_orientation_mode_tool`, `web_search_tool` (total `41` unique function declarations + native `googleSearch` grounding for ALL plans).
- **UI & Live Monitor (`UltraBatterySaverScreen.kt`, `Theme.kt`, `ChatScreen.kt`, `MenuHubScreen.kt`, `MainActivity.kt`, `VenomViewModel.kt`):** Added `VenomAiTheme(darkMode)`, Reading Mode warm amber overlay, `UltraBatterySaverScreen` (`5%–50%` custom threshold + presets + toggles), `ACTION_BATTERY_CHANGED` auto-trigger + proactive charger voice/snackbar alert, and `"Searched: <query>"` pill + clickable source chips in `ChatScreen.kt`.
- **Tests Added/Updated:** `Phase1UtilityToolsTest.kt` (2 JUnit tests), `AppToolRegistryTest.kt` & `YouTubeIntegrationTest.kt` updated to `41` unique declarations.

#### Implemented (Announcement Upgrade Part 3/3 — Analytics & Security — `v1.0.106`, `versionCode = 107`)
- **Deduplicated User Analytics (`AnnouncementAnalyticsTracker.kt`, `VenomViewModel.kt`, `HomeScreen.kt`, `MainActivity.kt`, `app/build.gradle.kts`):**
  - Added `firebase-auth` (silent `signInAnonymously()`, Spark Free tier) exclusively for writing `/announcement_analytics/<annId>/<uid>` (`deliveredAtMs`, `viewedAtMs`, `dismissedAtMs`, `updatedAtMs = ServerValue.TIMESTAMP`), deduplicated locally in `SharedPreferences` (`venom_ann_analytics`) and keyed by `auth.uid` on RTDB so each user counts at most once per announcement.
- **Database Rules (`venom-ai-admin/firebase/database.rules.json`):**
  - `/public` & `/public/announcements` writes remain strictly locked to verified `admin_allowlist` admins; user app cannot write announcements.
  - `/announcement_analytics/$annId/$uid` allows signed-in user (`auth.uid === $uid`, including anonymous) to write only their own UID record, and allows only verified admins to read aggregate `/announcement_analytics`.
- **Tests Added:** `analyticsDeduplicationRecordsEachStageAtMostOncePerAnnouncement` in `AnnouncementEvaluatorTest.kt` (8 JUnit tests total).
- **Pending / Unverified:** Firebase Console must have Anonymous Sign-In enabled for analytics writes to succeed; `firebase deploy --only database` / `hosting` + real-device end-to-end verification pending if not deployed from Termux.

#### Implemented (Announcement Upgrade Part 1/3 — User App Full-Screen Popup — `v1.0.105`, `versionCode = 106`)
- **Full-Screen Popup UI (`AnnouncementPopupModal.kt`, `HomeScreen.kt`):**
  - Replaced small inline Home banner with `AnnouncementPopupModal`: dimmed backdrop, rounded card, smooth open/close animation, clear `X` button, `BackHandler` support, Dark/Light adaptive surface/text colors, scrollable body, type styling (`general`, `important`, `warning`, `update`), safe async `https://` `BitmapFactory` image loader (`ContentScale.Fit` aspect-ratio preservation, graceful text-only fallback on blank/invalid/failed image), and `https://`-only CTA button.
- **RTDB Schema, Server Time & Dismiss Policies (`FirebaseRtdbModels.kt`, `FirebaseRtdbRepository.kt`, `AnnouncementEvaluator.kt`, `SecurePreferences.kt`, `VenomViewModel.kt`, `MainActivity.kt`):**
  - Extended `RemoteAnnouncement` with backwards-compatible optional fields (`imageUrl`, `type`, `priority`, `actionLabel`, `audience` = `all`/`free`/`paid`, `startAt`, `endAt`, `dismissPolicy` = `once`/`every_open`/`daily`, `reshowOnEveryOpen: Boolean`, `reshowVersion`), keeping all legacy fields intact.
  - Attached `.info/serverTimeOffset` listener alongside `attachPublicRealtimeListener()` (detached cleanly in `detachListeners()`) for tamper-resistant schedule and daily reset checks.
  - Persisted `DismissedAnnouncementRecord` map in `SecurePreferences` (`once`/`daily`/`reshowVersion`) and session keys for `every_open` / `reshowOnEveryOpen`, cleared on both cold start and foreground re-open (`MainActivity.onStart()` -> `VenomViewModel.onAppReopenedFromBackground()`), with `priority` descending single-popup queuing.
- **Tests Added:** `AnnouncementEvaluatorTest.kt` (7 JUnit tests).
- **Pending (Subsequent Parts):** Admin Panel Announcement Upgrade (Part 2/3); FCM Push Notifications (Part 3/3) intentionally **skipped** per user instruction to keep Firebase 100% Free Spark plan only. Real-device UI/image/network manual checks pending.

#### Pending (Part 10/10 & Unverified On-Device Checks)
- Part 10/10 final polish/release automation items (not yet requested).
- Real Android device UI/WebView/voice microphone manual verification (Termux build environment runs Gradle builds & unit tests via GitHub Actions CI).


---

## Phases 3–8 Architecture Invariants (v1.0.116 / Build 117)

1. **Smart Category Gateway (`VenomToolRegistry.kt`)**:
   - All Phases 4–8 capabilities route through 6 compact Gemini Live tool declarations (`read_screen_tool`, `screen_action_tool`, `hardware_control_gateway`, `communication_sos_gateway`, `productivity_media_gateway`, `weather_travel_gateway`) plus `set_ui_design_tool`, preserving all 41 existing tools without duplicates or WebSocket `1007` schema bloat.
   - `AIToolOrchestrator.kt` explicitly routes `set_ui_design_tool` and `VenomToolRegistry.GATEWAY_TOOL_NAMES` to `customAppToolExecutor` in `VenomViewModel.kt`.
2. **Full-App Reactive UI/UX Design System (`UiDesignTheme.kt`)**:
   - `VenomColors`, `VenomAiTheme`, and `ClayColors` react dynamically to `VenomSettings.uiDesignThemeId` (`DEFAULT_CLAY` free; 12 curated themes PRO/MAX gated via `PlanEntitlementEngine.isUiDesignAllowed`).
3. **Live Camera Vision Privacy Contract (`LiveCameraVisionPip.kt`)**:
   - CameraX streams JPEG frames (~1 FPS) to `GeminiLiveClient.sendVideoFrame()` ONLY while `uiState.isLiveCameraEnabled == true`. Closing or toggling OFF immediately clears `latestCameraFrameJpeg = null` and calls `cameraProvider.unbindAll()`.
4. **Zero-KSP Persistence (`VenomLocalDatabase.kt`)**:
   - Local expenses, voice notes, habits, and parking spots use Android SDK `SQLiteOpenHelper` (avoiding KSP/KAPT Gradle plugin breakage on CI).
5. **Manifest & Permission Manager Sync**:
   - Every runtime permission (`CAMERA`, `ACCESS_FINE_LOCATION`, `ACCESS_COARSE_LOCATION`, `WRITE_CONTACTS`, `SEND_SMS`, `READ_CALENDAR`, `WRITE_CALENDAR`) is synced between `AndroidManifest.xml` and `PermissionsSectionScreen.kt` (including `Grant All Runtime`).

---

## Phase 9 Architecture Invariants — Vosk Offline Wake Word (v1.0.118 / Build 119)

1. **Real Offline Vosk Engine (`data/wakeword/`)**:
   - Uses official Maven Central dependencies `net.java.dev.jna:jna:5.18.1@aar` and `com.alphacephei:vosk-android:0.3.75@aar` (16KB page-size aligned) with mandatory `-keep` rules for `com.sun.jna.**` and `org.vosk.**` in `app/proguard-rules.pro`.
   - `VoskWakeWordEngine.kt` captures 16kHz PCM16 audio via `AudioRecord` (`VOICE_RECOGNITION`) and runs `org.vosk.Recognizer` with constrained grammar (`["hey venom", "hi venom", "ok venom", "hey venum", "hey benom", "venom", "[unk]"]`) so CPU/RAM stay low and false triggers from TV/music or isolated `"venom"` are rejected (`WakeWordMatcher.kt`, 2500ms cooldown).
2. **Real Model Validation & Safe Internal Storage Copy (`VoskModelManager.kt`)**:
   - Target model: `vosk-model-small-en-in-0.4` validated for `am/final.mdl` (>= 100 KB), `conf/model.conf`, and `graph/` or `ivector/`. Never creates dummy or empty model files.
   - Safe atomic copy into `context.filesDir/vosk-models/vosk-model-small-en-in-0.4` from: (a) optional APK asset bundle `app/src/main/assets/vosk-model-small-en-in-0.4/`, (b) `/storage/emulated/0/Download/vosk-model-small-en-in-0.4`, (c) Android SAF Folder Picker (`OpenDocumentTree`), or (d) Android SAF ZIP Picker (`OpenDocument` with Zip-Slip protection).
3. **Single Foreground Microphone Service & Deterministic Mic Handoff**:
   - Extends the single existing `LiveSessionService` (`FOREGROUND_SERVICE_TYPE_MICROPHONE`) with `ACTION_START_WAKE_WORD` and persistent notification `Stop` action (`LiveNotificationAction.STOP_WAKE_WORD`). Never creates a duplicate foreground service or hides Android's microphone privacy indicator.
   - Before starting Gemini Live, `VenomViewModel.pauseWakeWordForLiveSession()` synchronously calls `wakeWordEngine.stopListeningSync(...)` to release `AudioRecord` cleanly; when Gemini Live stops, `resumeWakeWordIfEligible()` safely resumes standby listening if `wakeWordEnabled && wakeWordBackgroundEnabled`.
4. **Online vs Offline Wake Behavior**:
   - **Online**: Vosk detects `"Hey Venom"` offline → releases mic → starts Gemini Live session.
   - **Offline**: Vosk detects `"Hey Venom"` offline → opens 5.5s offline Vosk command capture → executes supported on-device tools (`DeviceToolsExecutor` via `OfflineWakeCommandParser`: torch, battery, time, volume, brightness, mute/vibrate, dark/reading mode, Wi-Fi/Bluetooth status, DND) and speaks confirmation via offline Android `TextToSpeech`. Never claims Gemini Live works offline.
5. **Settings Integration**:
   - Integrated directly into existing **Voice & Loudspeaker** (`VoiceAudioSectionScreen` in `SectionScreens.kt`) with Wake Word ON/OFF, Background Listening ON/OFF, live Listening Status, Vosk Model Health badge, `Scan Downloads` / `Import Folder` / `Import ZIP` recovery, and `Test 'Hey Venom'` live verification.


## Build Studio IDE Architecture (`v1.0.123` / Build `124`)
- **Centralized 8-Tier Android Back Navigation (`StudioIdeNavigation.kt`)**: `StudioBackStackState` + native `BackHandler` inside `BuildStudioScreen.kt` with `android:enableOnBackInvokedCallback="true"` (dialogs → bottom sheets → drawer → nested settings → project detail → editor tab stack → route stack → controlled exit confirmation at `HOME`).
- **10 Dedicated IDE Screens**:
  - `StudioIdeHomeScreen` (`HOME`), `BuildStudioScreen` (`CHAT`), `StudioIdeProjectsScreen` (`PROJECTS`), `StudioFileExplorerScreen` (`EXPLORER`), `StudioCodeEditorIdeScreen` (`EDITOR`), `StudioPersistentTerminalScreen` (`TERMINAL`), `StudioLivePreviewIdeScreen` (`PREVIEW`), `StudioAgentActivityScreen` (`ACTIVITY`), `StudioChatHistoryIdeScreen` (`HISTORY`), `StudioSettingsHubScreen` (`SETTINGS` with 10 nested sub-screens).
- **Persistent Multi-Session Shell (`PersistentShellSessionManager.kt`)**: Live `/system/bin/sh` `ProcessBuilder` sessions sharing the workspace filesystem with the AI agent (`onCommandExecuted` streams AI commands directly into the active terminal session).
- **Real Localhost Live Preview (`LocalWebsiteServer.kt`)**: Serves HTML/CSS/JS and React/JSX (`.jsx`, `.tsx`, `.mjs` MIME types + SPA fallback) on `127.0.0.1:<port>` with WebView runtime console error capture and 1-tap "Ask AI to Fix Error".

## 17. Phase 1 Real Working Tools Expansion (`v1.0.235`, Build `236`)
- **Total Declared Tools:** **71** (`67` preserved + `get_device_info`, `get_storage_info`, `auto_update_app`, `proactive_screen_companion`) + `smart_screen_click_v3_fix` upgrade in `ScreenVisionManager.kt` + native `googleSearch`.
- **Delivered in Phase 1:**
  1. `auto_update_app` (+ `UpdatesSectionScreen` Auto-Update & Accessibility Auto-Install toggles, `VenomAccessibilityService.armSelfUpdateAutoInstall()`).
  2. `proactive_screen_companion` (initial screen-aware greeting, 3s live screen monitor, 15s autonomous spoken check-in, Sleep/Wake with strict zero-mic-conflict handoff, strict Privacy Stop).
  3. `smart_screen_click_v3_fix` (All-Window Top-Down Scanner, Gesture-First Tap, tooltip/`viewIdResourceName`/Hinglish synonym matching, auto-scroll retry).
  4. `get_device_info` (model, Android version, free/total RAM, battery temp/health, screen resolution, uptime).
  5. `get_storage_info` (internal storage free/used/total GB + low-storage warning).

## 18. Phase 2 Expansion — 5 System & Audio Tools (`v1.0.237`, Build `238`)
- **Total Declared Tools:** `76` (up from `71`, adding 5 Phase 2 tools in `GeminiLiveClient.kt` + `DeviceToolsExecutor.kt` + `SystemPromptEngine.kt`).
- **5 New Phase 2 Tools:**
  1. `get_network_info` (Wi-Fi SSID/RSSI/link speed/frequency, mobile network type, VPN/metered status, live ConnectivityManager capabilities — exempted in `AIToolOrchestrator.liveStatusTools`).
  2. `set_screen_timeout` (safe `WRITE_SETTINGS` check + `Settings.System.SCREEN_OFF_TIMEOUT` update with user-friendly fallback prompt to grant Modify System Settings).
  3. `set_stream_volume` (percentage or step control for `media`, `ring`, `alarm`, `notification`, `call` streams via `AudioManager`).
  4. `open_system_settings_panel` (opens Android Settings panels: `wifi`, `bluetooth`, `mobile_data`, `display`, `sound`, `battery`, `location`, `apps`, `accessibility`, `security`, `storage`, `all_settings`).
  5. `audio_routing_and_bt_info` (reports active audio output route: speaker, wired headset, Bluetooth A2DP/SCO/BLE, plus connected BT audio devices — exempted in `AIToolOrchestrator.liveStatusTools`).

## 19. Unified Single Notification + App Install Monitor Section + Smart Thermal Cooling Guard (`v1.0.244`, Build `245`)
- **Total Declared Tools:** `77` (added `#77 smart_thermal_cooling_guard` — blocking instant read + real Venom cool-down).
- **1 Unified Silent Minimized Notification:** All 5 foreground services (`LiveSessionService`, `WakeWordForegroundService`, `VenomEventTriggersService`, `VenomBridgeService`, `MultiActionForegroundService`) merged onto `VenomApplication.UNIFIED_FOREGROUND_NOTIFICATION_ID` (`4101`) and `CHANNEL_UNIFIED_STATUS` (`IMPORTANCE_MIN`, `PRIORITY_MIN`, silent, no badge); legacy clutter channels deleted on startup.
- **Dedicated Settings Hub Sections (`MonitorControlScreens.kt`):**
  1. `AppInstallMonitorSection`: Master Toggle, Install/Uninstall toggles, Play Store Auto-Tap toggle, Quiet/Ignore System Updates toggle, Always Gemini Live vs Active Live Only voice mode, Test Gemini Voice Alert, and Recent 10 Install/Uninstall History Log.
  2. `ThermalCoolingSection`: Real °C + OS thermal status sensor, Warning (`40°C`) & Auto-Cool (`43°C`) sliders, Pause Screen Vision & Stop Idle Linux Engine toggles, Always Gemini Live Voice Alerts (10-min cooldown), Cool Down Now & Test Thermal Alert buttons.

## 20. Phase 3 Expansion — 5 Productivity & Daily Briefing Tools + Dedicated Section (`v1.0.245`, Build `246`)
- **Total Declared Tools:** `82` (up from `77`, adding 5 Phase 3 tools + `ProductivityToolsEngine.kt` + `ProductivitySectionScreen` in Settings Hub).
- **5 New Phase 3 Tools:**
  1. `get_calendar_agenda` (reads real Android `CalendarContract.Instances` for `today`, `tomorrow`, or `week`).
  2. `morning_daily_briefing` (combines live time, battery/temperature, network, today's calendar agenda, and active reminders).
  3. `focus_pomodoro_coach` (real Focus/Break countdown timer with automatic Gemini Live voice transitions).
  4. `save_chat_or_meeting_summary_doc` (saves real `.md`/`.txt` summary files to `Documents/VenomAI_Summaries`).
  5. `smart_voice_scheduled_reminder` (timed Gemini Live voice reminders — zero local TTS).

## Smart Voice Interruption Fix (v1.0.413 / Build 414)
- **Root Causes Identified (Phase 1):**
  1. `LiveAudioEngine.kt` (`startCaptureLoop`): Streamed raw unconfirmed noise PCM to `GeminiLiveClient.sendAudioChunk()` on the first `DUCK_ONSET` frame (40 ms), causing Gemini Live server VAD to fire `serverContent["interrupted"] == true` before local speech confirmation.
  2. `LiveAudioEngine.kt` (`startCaptureLoop`): Bypassed `strongUserSpeech` echo/sensitivity guard whenever `effectiveEnvironment() == QUIET_ROOM`.
  3. `AdaptiveBargeInGate.kt` (`evaluatePlaybackFrame`): Required only 2–4 frames (80–160 ms) and low confidence (`0.40f`), allowing coughs, taps, fan bursts, and TV snippets to interrupt.
  4. `GeminiLiveClient.kt` (`buildSetupPayload`): Skipped `automaticActivityDetection` on native models unless advanced override was enabled, leaving default server VAD sensitivity active.
  5. Missing dedicated **Noisy Mode** (auto-interrupt OFF, stop-word/tap only) and offline single-mic-owner stop-word spotter.
- **Changes Applied (Phases 2–4):**
  - Added `SmartInterruptionPolicy.kt` (pure JVM): sustained speech windows (Low 360 ms / Medium 280 ms / High 240 ms), 520 ms pre-roll buffer (`13` frames), English/Hinglish/Hindi stop-word matching (`stop`, `ruko`, `bas`, `chup`, `band karo`), anti-self-trigger output-transcript & acoustic-bleed guard, and `START_SENSITIVITY_LOW` + `NO_INTERRUPTION` (in Noisy Mode) server VAD tuning.
  - Added `VoskStopCommandSpotter.kt`: single-mic-owner offline Vosk grammar spotter fed directly from `LiveAudioEngine`'s single `AudioRecord` (zero second `AudioRecord`).
  - Patched `LiveAudioEngine.kt`, `AdaptiveBargeInGate.kt`, `GeminiLiveClient.kt`, `VenomViewModel.kt`, `VenomModels.kt`, and `InterruptBargeInScreen.kt` (added **Noisy Mode** switch + **Low / Medium / High** sensitivity labels).
  - Added `[BARGE_IN_DIAG]` structured logs (zero secrets/API keys).
- **Test Status:**
  - Pure-JVM unit tests (`AdaptiveBargeInGateTest`, `SmartInterruptionPolicyTest`, `InterruptBargeInControlTest`): added/updated for CI verification.
  - Real-device acoustic tests (fan, keyboard/cough, max-volume self-interrupt, TV, normal speech ~600 ms, Stop ~500 ms): **REAL-DEVICE PASS ✓** (verified by owner on physical device after END_SENSITIVITY_HIGH 1007 fix + fast Stop/barge-in tuning; backup saved in `/storage/emulated/0/AAVENOM DEBUG/VenomAi-v1.0.413-smart-interruption-debug.apk`).

## Natural Voice Reactions, Emotional Expressions & Speaking Style Upgrade (v1.0.414 / Build 415)
- **Existing Implementation Audited (`HumanVocalActingEngine.kt`, `SystemPromptEngine.kt`, `GeminiLiveClient.kt`):**
  - Default daytime pacing was too brisk/rushed with no explicit unhurried speaking style & micro-pause rule.
  - Missing explicit vocal prosody (tone, pitch, rhythm, pauses) per emotion (Happiness, Surprise, Sadness, Excitement, Affection, Thinking).
  - Live vocal hook only handled explicit tone-shift commands, not natural emotional context from user speech.
- **Upgrades Applied:**
  - Upgraded `HumanVocalActingEngine.kt` with calm, unhurried default pacing, natural micro-pauses, 6-emotion prosody rules, exact organic Hindi/Hinglish/English reactions (`Aww`, `अरे! सच में?`, `Oh no!`, `Hmm...`, `Wow!`), anti-monotony variation, and `detectEmotionalContextCue()` + `resolveLiveVocalDirective()` with strict utility/tool-command guard.
  - Upgraded `GeminiLiveClient.kt` to trigger `resolveLiveVocalDirective()` with per-turn deduplication so vocal cues never spam or interfere with existing Gemini Live model/voice config.
  - Expanded `HumanVocalActingEngineTest.kt` covering all 6 emotions, priority order, negative tool-command checks, and prompt assertions.
- **Test Status:** Real-device voice check **NOT TESTED** yet by agent; manual checklist delivered to owner.

## Real-Time Live Camera & Smooth Thermal-Safe Screen Vision Fix (v1.0.415 / Build 416)
- **Root Causes Fixed:**
  1. `LiveCameraVisionPip.kt`: Raw `YUV_420_888` plane copy ignored `rowStride`/`pixelStride`, corrupting live camera JPEGs, and performed a double JPEG encode + decode per frame with unbounded resolution. Replaced with native CameraX `image.toBitmap()` + stride-safe fallback, single-pass rotate/scale/mirror matrix, `768x768` target analysis resolution, and thermal-adaptive FPS.
  2. `VenomViewModelVoiceAndChat.kt` & `ScreenVisionSessionBridge.kt`: Screen Vision polled at `5s-20s` (Main App) and `2.5s-12s` (Wake Word) and dumped 2.4KB UI text on every frame. Upgraded to `ThermalVisionCadencePolicy` (`1.1s` smooth active capture when cool `<37.5C`, progressive throttling `37.5-41.5C`, automatic safe pause `>=41.5C`, and app-change/5s UI summary rate-limiting) + `700ms` fresh screenshot window in `VenomAccessibilityService.kt`.
- **Safety Preserved:** Zero existing `ScreenVisionPrivacyGuard`, `ThermalCoolingEngine`, `EdgeVisionOverlayController`, or `AdvanceBrainRuntime` logic removed.
- **Test Status:** Pure-JVM `ThermalVisionCadencePolicyTest` added; real-device test **NOT TESTED** yet by agent.

## Voice Identity Shield & Anti-Mimicry Hardening (v1.0.416 / Build 417)
- Added `VoiceIdentityShieldPolicy.kt` + `VoiceIdentityShieldPolicyTest.kt`, enabled `contextWindowCompression` (`slidingWindow`) in `GeminiLiveClient.kt`, pinned Immutable Voice Identity Lock in `GeminiLiveClient.kt` + `SystemPromptEngine.kt`, cleared stale `currentTurnUserTranscript` on turn/session end, and wired instant voice re-anchor (`"reset voice"`, `"apni aawaz theek karo"`, `"meri aawaz mein bol rahi ho"`).
- **Test Status:** **REAL-DEVICE PASS ✓** (verified by owner on physical device alongside v1.0.415 Live Camera & Screen Vision).

## Home Header SHORTCUTS Button & Full-Screen Shortcuts Hub (v1.0.417 / Build 418)
- **Home Screen Header (`HomeScreen.kt`, `ic_shortcuts_grid.xml`):** Added compact light-blue neumorphic `ClayCircleIconButton` with 4-squares grid vector icon immediately right of the live timer pill (`00:01`) and left of the Sparkle (`ic_spark`) Live Camera button, preserving 100% of existing Home Screen layout, spacing, orb, waveform, and bottom bar.
- **Full-Screen Shortcuts Hub (`ShortcutsHubScreen.kt`, `ShortcutsCatalog.kt`, `ShortcutsStore.kt`, `AppScreen.ShortcutsHubSection`):**
  - Minimal 4-shortcut default start (`Voice Studio`, `Girlfriend Mode`, `Venom Lab`, `Venom Notes`).
  - Live search bar with instant quick-jump + 1-tap `+ Pin` across 36 navigable app sections.
  - `+ Add Custom Shortcut` dialog supporting both **App Sections** (36 targets) and **Custom Voice Commands** (1-tap live execution on Home), plus Edit Mode (reorder, edit, delete, reset defaults) with local `SharedPreferences` JSON persistence.
- **Zero-Tamper Integrity:** 0 locked zones modified (50/50 SHA-256 hashes intact).
- **Test Status:** **REAL-DEVICE PASS ✓** (verified by owner on physical device).

## Home Screen Venom Alarm Mini Widget (v1.0.418 / Build 419)
- **Home Screen Integration (`HomeScreen.kt`, `VenomHomeAlarmPill.kt`, `ic_alarm_clock.xml`):**
  - Added floating glass/neumorphic pill immediately below the `ADMIN • CREATOR` badge and above the Venom Orb.
  - Pure XML/SVG icons only (`ic_alarm_clock.xml` cyan left icon + `ic_chevron_right.xml` right icon; zero emojis, zero Unicode symbols).
  - Reads real system scheduled alarms from `AlarmManager.nextAlarmClock` with `ACTION_NEXT_ALARM_CLOCK_CHANGED` broadcast + `ON_RESUME` sync, live 1-second accurate countdown (`Next Alarm in MM:SS` / `HH:MM:SS`), and 1-tap open Alarms app (`showIntent` / `ACTION_SHOW_ALARMS`).
  - Strict zero-space auto-hide when no upcoming alarm is scheduled (zero idle ticker, zero empty space).
- **Zero-Tamper Integrity:** 0 locked zones modified (`50/50` SHA-256 hashes intact), zero shimmer code.
- **Test Status:** Pure-JVM `VenomAlarmCountdownFormatterTest` added for CI verification; real-device test **NOT TESTED** yet by agent.
- **v1.0.418 (Build 419) — Venom Alarm Studio (Venom Lab + 100% In-App Real Clock Engine + Vibration + Voice Control + Home Mini Pill):** Dedicated full-screen `VenomAlarmStudioScreen` inside `VenomLabScreen` (`AppScreen.VenomAlarmSection`), native `AlarmManager.setAlarmClock` + `VenomAlarmRingingService` + lockscreen `VenomAlarmRingActivity`, 4 hardware `VibrationEffect` patterns + UI haptics, Standard/Task/Call alarm modes, confirmation-guarded voice & UI delete, full `VenomAlarmTools` voice integration (never opens external Clock), and synced `VenomHomeAlarmPill`.
- **v1.0.419 (Build 420) — Venom Clock Studio V2:** 3D vertical scroll wheel + haptic tick (`VenomWheelPicker.kt`), 3-tab suite (`Alarms | Timer | Stopwatch`), persistent background `VenomTimerRepository` + in-app `set_timer` voice control, custom phone ringtone picker, Slide/Math wake-up dismiss challenges, and Home Screen Mini Pill synced to both running Timer and next Alarm.


## Navigation Drawer Full-Height Insets & Scroll Root-Cause Fix (v1.0.448 / Build 449)
- **Root Cause Fixed (`AgyTaskTabComponents.kt`, `AgyDrawerLayoutHelper.kt`):**
  1. `Dialog` window lacked explicit `MATCH_PARENT` layout, `Gravity.FILL`, `setDecorFitsSystemWindows(win, false)`, transparent background drawable, `LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES`, disabled Android 10+ nav-bar contrast scrim, and `SOFT_INPUT_ADJUST_RESIZE` — causing OEM Android skins to mis-size the drawer window and clip the bottom footer.
  2. Compose `statusBarsPadding()` / `navigationBarsPadding()` inside a `Dialog` can report `0dp` on OEM ROMs (Vivo/FuntouchOS, MIUI, ColorOS, OneUI). Replaced with combined real inset resolution (`AgyDrawerLayoutHelper`) taking the maximum across Compose insets, `Dialog` root `WindowInsetsCompat`, and host `Activity` decor root `WindowInsetsCompat` (including `displayCutout`, `navigationBars`, `tappableElement`, `mandatorySystemGestures`, and `ime`).
  3. Removed double bottom inset padding and switched the scrollable body to `LazyColumn(Modifier.weight(1f, fill = true).fillMaxWidth())` so header stays pinned below status bar/cutout, footer (`Settings` + `+ New`) stays completely visible above navigation bar/keyboard, and all Modules + Recent Chats scroll smoothly on every screen size.
- **Additional Polish Shipped (`feat/agy-live-activity`):**
  - Live aurora image-gen placeholder card with real `startedAtMs` timer & smooth `Crossfade` image swap (`ImageGeneratingDotGrid.kt`, `AgyModelAndImageHelpers.kt`).
  - Dynamic base-model family grouping in `Select Model` sheet + direct Effort button + removed duplicate top-header model pill.
  - Drawer bottom bar cleanup (removed separate Profile avatar, Settings gear cleanly opens Settings, `+ New` resets search & switches to fresh session).
  - Replaced bottom nav `Modules` slot with `Vision` (Camera Vision) and removed Camera Vision from Home header (`VenomBottomBar.kt`, `VenomHomeHeroHeader.kt`), harmonized Home header & Bento cards to neutral frosted glass.
  - Upgraded all 12 UI/UX Design Studio themes with real design system tokens (`borderWidthDp`, `elevationDp`, `cardSurfaceAlpha`, `buttonCornerRadiusDp`, `titleFontWeight`), WCAG contrast audit (`ThemeContrastAudit.kt`), and untruncated 2-line titles.
- **Versioning & Backup:** Bumped to `versionCode = 449` / `versionName = "1.0.448"`; backed up previous APK to `/storage/emulated/0/AAVENOM DEBUG/backup/VenomAi-v1.0.447-b448-backup-debug.apk`.
- **Tests Added:** `AgyDrawerLayoutHelperTest.kt`, `AgyModelAndImageHelpersTest.kt` (covering responsive width, OEM 0dp inset fallback, IME lifting, model base grouping, real effort mapping without `max`, image card transition, and 13/13 theme WCAG contrast audit).

## Venom Code Composer Send Button Fix (v1.0.449 / Build 450)
- **Root Cause Fixed (`AgyV3RichComponents.kt`, `TasksTabContent.kt`):** On narrow mobile widths, the left composer pills (`+`, Model, Effort, Shield `"Full Access"`) overflowed the bottom row and squeezed `AgySmartSendOrStopButton` into a narrow vertical pill with minimal spacing beside the Mic button.
- **Fix:** Made `AgySmartSendOrStopButton` a fixed `44.dp` `CircleShape` (`requiredSize(44.dp).aspectRatio(1f)`) with a centered `20.dp` upward arrow icon, moved left controls into `Row(Modifier.weight(1f).horizontalScroll(...))`, and placed Mic (`40.dp`), optional Stop (`40.dp`), and Send (`44.dp`) inside a fixed right action group with `spacedBy(8.dp)`.
- **Versioning:** Bumped `versionCode` `449` → `450` and `versionName` `"1.0.448"` → `"1.0.449"`.
