# AGENTS.md — Venom Ai (`com.venomai.free`)

## 1. Project Overview

**Venom Ai** (`com.venomai.free`) is a native Android **JARVIS-style real-time voice assistant** built with **Kotlin**, **Jetpack Compose**, **Material 3**, and a dark **Glassmorphism UI/UX** using SVG-only Android Vector Drawables (`res/drawable/ic_*.xml`).

- **AI Engine:** Connects directly from the device to Google's **Gemini Live API** over WebSockets (`wss://generativelanguage.googleapis.com/ws/google.ai.generativelanguage.v1beta.GenerativeService.BidiGenerateContent`).
- **Supported Live Models:** `gemini-3.8-live` (default), `gemini-4-live`, `gemini-3.8-live-extended-thinking`, `gemini-3.1-flash-live-preview`, and `gemini-2.5-flash-native-audio-preview-12-2025`.
- **Audio & Transcripts:** Real-time bidirectional voice streaming (16 kHz PCM mic capture in 40 ms chunks with hardware AEC/NS/AGC + 24 kHz PCM low-latency loudspeaker playback with instant barge-in) and live user/AI transcripts.
- **In-App Forced Updates:** Checks public GitHub Releases on launch and in Settings; when a newer version tag is published, displays a non-dismissible full-screen forced update screen with animated download progress, Android notification progress bar, and `FileProvider` APK installation.
- **Build Environment:** Developed from Termux on Android; **all Gradle builds run on GitHub Actions servers** (`ubuntu-latest`, JDK 17, Gradle 8.9), never locally on the phone.

---

## 2. Architecture & File Map

### Entry Point & State Management
- `app/src/main/java/com/venomai/free/MainActivity.kt` — Single-activity edge-to-edge Compose host, Android 12+ SplashScreen hook, runtime permission launchers (`RECORD_AUDIO`, `POST_NOTIFICATIONS`), Google AI Studio browser launcher, full-screen forced-update override, back-stack handling, and confirmation dialogs.
- `app/src/main/java/com/venomai/free/VenomApplication.kt` — Application class that initializes Android notification channels (`venom_live_voice_channel` and `venom_app_updates_channel`).
- `app/src/main/java/com/venomai/free/viewmodel/VenomViewModel.kt` — Central `AndroidViewModel` orchestrating live WebSocket lifecycle, audio engine start/stop, real-time transcript buffering/persistence, settings updates, screen navigation, and forced update download/install state.
- `app/src/main/java/com/venomai/free/data/model/VenomModels.kt` — Immutable UI state (`VenomUiState`), connection states, transcript models (`@Serializable`), `VenomSettings`, model/voice/locale/VAD/persona presets (`VenomPresets`), live telemetry, update states, and `AppScreen` routes.

### Live Voice Session & Audio I/O
- `app/src/main/java/com/venomai/free/data/live/GeminiLiveClient.kt` — OkHttp WebSocket client for Gemini Live (`BidiGenerateContent`). Builds model-aware `setup` payloads (voice, BCP-47 locale, system instruction, input/output audio transcription, ultra-fast `automaticActivityDetection` VAD, barge-in `activityHandling`, and `thinkingConfig` for supported models), streams `realtimeInput` audio/text, and parses `serverContent` audio, transcripts, interruptions, and turn completion.
- `app/src/main/java/com/venomai/free/data/live/LiveAudioEngine.kt` — Low-latency audio I/O engine: 16 kHz 16-bit mono PCM `AudioRecord` (40 ms / 1280-byte chunks) with `AcousticEchoCanceler`, `NoiseSuppressor`, `AutomaticGainControl`, soft mic gain boost, and `THREAD_PRIORITY_URGENT_AUDIO`; 24 kHz 16-bit mono PCM `AudioTrack` (`PERFORMANCE_MODE_LOW_LATENCY`, `USAGE_MEDIA` for full-volume loudspeaker output or `USAGE_VOICE_COMMUNICATION` for earpiece mode) with instant barge-in queue flush and real-time RMS amplitude metering.
- `app/src/main/java/com/venomai/free/data/live/LiveSessionService.kt` — Android 14+ compliant foreground microphone service (`foregroundServiceType="microphone"`) that keeps voice capture alive with a persistent notification during active sessions.

### Storage & In-App OTA Updates
- `app/src/main/java/com/venomai/free/data/storage/SecurePreferences.kt` — Hardware-backed `EncryptedSharedPreferences` vault for the user's Gemini API key, private `SharedPreferences` for app/audio/model settings, and local JSON persistence (`venom_transcripts.json`) for live transcripts.
- `app/src/main/java/com/venomai/free/data/update/GitHubUpdateManager.kt` — Queries `https://api.github.com/repos/{owner}/{repo}/releases/latest`, compares semantic versions against `BuildConfig.VERSION_NAME`, streams the signed `.apk` asset with byte-level progress and live Android notification progress bar, and launches the Android package installer via `FileProvider`.

### UI Theme, Reactive Orb & Screens
- `app/src/main/java/com/venomai/free/ui/theme/Theme.kt` — Dark obsidian Glassmorphism color tokens (`VenomColors`), typography, and `VenomAiTheme`.
- `app/src/main/java/com/venomai/free/ui/components/VenomOrb.kt` — Multi-layer Jetpack Compose `Canvas` reactive JARVIS/Venom energy orb driven by live microphone input RMS and Gemini output RMS amplitudes with orbital rings and state-based color shifts.
- `app/src/main/java/com/venomai/free/ui/components/GlassComponents.kt` — Reusable frosted glass primitives (`AmbientGlassBackground`, `GlassCard`, `GlassIconButton`, `ConnectionStatusPill`, `ErrorGlassBanner`, `EmptyStateGlassCard`, `GlassConfirmationDialog`).
- `app/src/main/java/com/venomai/free/ui/components/VenomBottomBar.kt` — Floating glass bottom navigation dock with `Home`, elevated pulsing center `Mic` start/stop orb button, and `Chat`.
- `app/src/main/java/com/venomai/free/ui/screens/SplashScreen.kt` — Animated Venom Ai launch screen.
- `app/src/main/java/com/venomai/free/ui/screens/HomeScreen.kt` — Main voice screen with top-left Menu button, center connection status pill, top-right Settings button, central `VenomOrb`, and live subtitle preview.
- `app/src/main/java/com/venomai/free/ui/screens/ChatScreen.kt` — Real-time bidirectional transcript feed, live text prompt input, copy-to-clipboard, clear-chat confirmation, and empty/error states.
- `app/src/main/java/com/venomai/free/ui/screens/SettingsScreen.kt` — Categorized Settings Hub routing to dedicated full-screen sections.
- `app/src/main/java/com/venomai/free/ui/screens/MenuHubScreen.kt` — Modular Command Hub designed for feature upgrades, routing to dedicated app sections.
- `app/src/main/java/com/venomai/free/ui/screens/SectionScreens.kt` — Six dedicated full-functional section screens: `ApiKeySectionScreen` (includes **Get Free Gemini API Key** Google AI Studio shortcut), `ModelsSectionScreen` (all 5 Live models + VAD speed engine), `VoiceAudioSectionScreen` (Loudspeaker toggle, mic boost, barge-in, voices, accents), `PersonaSectionScreen`, `TelemetrySectionScreen`, and `UpdatesSectionScreen`.
- `app/src/main/java/com/venomai/free/ui/screens/ForcedUpdateScreen.kt` — Full-screen non-dismissible forced update UI with animated orbital progress ring, linear progress bar, MB/speed metrics, GitHub release notes, and one-tap APK install.

### Build, CI/CD & CLI Scripts
- `app/build.gradle.kts` — Android module config (`applicationId = "com.venomai.free"`, `minSdk = 26`, `targetSdk = 35`, `compileSdk = 35`), `versionCode`/`versionName`, `BuildConfig` fields, signing config, and dependencies.
- `app/proguard-rules.pro` — R8/ProGuard keep and `-dontwarn` rules for Kotlinx Serialization, OkHttp, and Tink/`EncryptedSharedPreferences`.
- `.github/workflows/build-release.yml` — GitHub Actions CI/CD workflow that decodes and verifies the permanent release keystore, runs Gradle on GitHub servers, verifies the APK certificate, uploads Debug + Signed Release APK artifacts, and publishes GitHub Releases on `v*.*.*` tags.
- `scripts/setup_and_deploy.sh` — First-time Termux/CLI automation (GitHub CLI auth check, keystore generation, public repo creation, secrets upload, initial push & tag).
- `scripts/publish_update.sh` — One-command update publisher that bumps `versionCode` and `versionName` in `app/build.gradle.kts`, commits, pushes `main`, and pushes tag `v<versionName>` to trigger GitHub Actions.

---

## 3. Exact Build & Release Commands

> Do **not** run Gradle builds on the phone. All builds execute on GitHub Actions servers.

### Server-Side Gradle Command (Executed Inside `.github/workflows/build-release.yml`)
```bash
gradle assembleDebug assembleRelease \
  -PVENOM_GITHUB_OWNER="${{ github.repository_owner }}" \
  -PVENOM_GITHUB_REPO="${{ github.event.repository.name }}" \
  --stacktrace --no-daemon
```

### Trigger a New Build & Release from Termux
```bash
cd "/storage/emulated/0/Venom Ai/venom-ai"
bash scripts/publish_update.sh <new_versionName> <new_versionCode> "<short changelog>"
sleep 5 && gh run watch
```
Example:
```bash
bash scripts/publish_update.sh 1.0.3 4 "Improved voice response latency"
```

---

## 4. APK Output & Copy Locations

| Stage | Path / Destination |
| :--- | :--- |
| **Gradle Raw Debug APK (CI Runner)** | `app/build/outputs/apk/debug/app-debug.apk` |
| **Gradle Raw Signed Release APK (CI Runner)** | `app/build/outputs/apk/release/app-release.apk` |
| **Prepared CI Release Artifacts** | `release-apks/VenomAi-debug.apk` and `release-apks/VenomAi-release.apk` (uploaded to GitHub Actions Artifacts and published to GitHub Releases `v<versionName>`) |
| **Local Phone Copy Folder (Termux Download)** | `/storage/emulated/0/Venom Ai/VenomAi-release.apk` via `gh release download v<versionName> -p "VenomAi-release.apk" -D "/storage/emulated/0/Venom Ai" --clobber` |
| **In-App Forced Update Cache (On Device)** | `appContext.cacheDir/updates/venom-ai-<versionName>.apk` (served via `FileProvider` authority `com.venomai.free.fileprovider`) |

---

## 5. Mandatory Rules (Strictly Enforced)

1. **Build After Every Change:** Every code or configuration edit MUST be pushed and built on GitHub Actions (`assembleDebug assembleRelease`). Confirm the workflow run completes green before finishing the task.
2. **Increment `versionName` by One Point (and `versionCode` by +1) on Every Change:** Before every release build, bump `versionName` by one patch increment (for example `1.0.2` → `1.0.3`) and increment `versionCode` by `1` in `app/build.gradle.kts`, then push the matching `v<versionName>` tag so the in-app forced update system detects the update.
3. **Never Hardcode or Log API Keys or Secrets:** Never put a Gemini API key, keystore file (`*.jks`), keystore password, or base64 secret in source code, `gradle.properties`, git commits, or Logcat/console logs. API keys belong strictly in on-device `EncryptedSharedPreferences`; signing secrets belong strictly in GitHub Actions Secrets (`KEYSTORE_BASE64`, `KEYSTORE_PASSWORD`, `KEY_ALIAS`, `KEY_PASSWORD`).
4. **Preserve Permanent Release Keystore Signing:** Never allow release builds to fall back to a temporary/random debug keystore. All releases must be signed with the same permanent `venom-release.jks` so users can install in-app updates without Android package signature conflicts.
5. **No Fake Data, No Broken Icons, SVG-Only English UI:** Keep all UI copy in English, use only Android Vector Drawables (`res/drawable/ic_*.xml`) without emojis or PNG UI icons, and ship only real, production-functional code with zero placeholders or dummy data.
