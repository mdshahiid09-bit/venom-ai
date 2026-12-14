# ARCHITECTURE.md — Venom AI (`com.venomai.free`)

> **Current Sync (`v1.0.207` Audit & Repair):** Architecture expanded to **48 `AppScreen` routes** + 4 `MainTab`s, **67 declared function tools** (+ native `googleSearch`), **30 voices**, **30 Orbs**, **13 themes**, **Task Agent & Built-In Linux PRoot Engine (`VenomBridgeService`, `venom_agy_bridge.mjs` `:8787/:8788`, `run_website`)**, **WhatsApp Cloud Bridge + Local Vault**, **App Lock + Comms/Social Studio**, and hardened **EncryptedPrefsHelper** / **VoiceGuardianEngine** / **GitHubUpdateManager** certificate pinning. *(Historical Part 1–2 baseline notes below retained for reference.)*

> **Status:** Audited & established in Part 1–2 (`v1.0.55`, `versionCode = 56`).  
> **Project Identity:** Venom AI (`com.venomai.free`), created and developed by **Shahid**.  
> **Stack:** Native Android, Kotlin, Jetpack Compose (BOM `2024.12.01`), Material 3, OkHttp WebSocket, `kotlinx.serialization`, `EncryptedSharedPreferences`, GitHub Actions CI + GitHub Releases OTA Updater.

---

## 1. Layered Architecture & Clear Boundaries

Venom AI uses a single-module, cleanly packaged Android architecture designed to stay lightweight, maintainable, and easy to extend across the 8-part roadmap without duplicate managers or unnecessary boilerplate.

| Layer | Package(s) | Responsibilities |
| :--- | :--- | :--- |
| **Presentation** | `ui/screens/`, `ui/components/`, `ui/theme/`, `viewmodel/VenomViewModel.kt`, `MainActivity.kt` | Jetpack Compose Material 3 screens (`HomeScreen`, `ChatScreen`, `MenuHubScreen`, `SettingsScreen`, `CustomizationScreen`, `VoiceStudioScreen`, `PersonalInfoScreen`, `GlobalInstructionsScreen`, `GirlfriendModeScreen`, `PermissionsSectionScreen`, `ForcedUpdateScreen`, `SectionScreens`), 3D Claymorphism + live Canvas `VenomOrb`, single-activity navigation, `StateFlow<VenomUiState>`, runtime permission launchers, and snackbar/dialog flows. |
| **Domain / AI Brain** | `brain/`, `config/DeveloperIdentity.kt`, `data/model/` | Immutable identity lock (`DeveloperIdentity`), core models (`VenomModels`, `OrbStyle`, `VoiceCatalog`, `UserPersonalProfile`, `GlobalCustomInstructions`, `GirlfriendModeConfig`), intent classification (`AIIntent`, `AIReasoningEngine`), bounded context & privacy-aware memory selection (`AIContextProvider`), modular 10-section prompt assembly (`SystemPromptEngine`), response cleaning/validation (`AIResponseProcessor`, `AIResponseValidator`), timeout/cancellation-safe tool orchestration (`AIToolOrchestrator`), and duplicate-request guarding (`AIBrain`, `DuplicateRequestGuard`). |
| **Data & Device Services** | `data/live/`, `data/storage/`, `data/tools/`, `data/update/` | Direct Gemini Live WebSocket client (`GeminiLiveClient`), 16 kHz capture / 24 kHz playback engine (`LiveAudioEngine`), DSP voice activity detector (`AdvancedVoiceActivityDetector`), exactly-once playback controller (`ResponsePlaybackController`), Android 14+ foreground microphone service (`LiveSessionService`), encrypted/local storage (`SecurePreferences`, `MemoryStore`), 21 locked device & memory tools (`DeviceToolsExecutor`, `VenomAccessibilityService`, `VenomNotificationListenerService`), and GitHub Releases forced OTA updater (`GitHubUpdateManager`). |
| **Core & Build/CI** | `VenomApplication.kt`, `app/build.gradle.kts`, `.github/workflows/build-release.yml` | Notification channels, permanent release keystore signing, version-tag mismatch guard, automated CI JUnit test runner (`testDebugUnitTest`), signed Debug/Release APK generation, and GitHub Release publishing. |

---

## 2. AI Brain & Context Data Flow

1. **Input Capture:** User speaks via `LiveAudioEngine` (continuous hardware AEC/NS 16 kHz PCM during idle listening; dual adaptive noise-floor DSP + pitch-periodicity barge-in gate during playback) or types in `ChatScreen`.
2. **Duplicate & Context Guard:** `AIBrain` (`DuplicateRequestGuard` + `AIContextProvider.assembleBoundedContext(maxTurns = 20, maxTotalChars = 4000)`) filters rapid duplicate requests and caps history size.
3. **Intent & Memory Ranking:** `AIReasoningEngine.classifyIntent()` classifies the turn across 11 intent types; `AIContextProvider.selectRelevantMemories()` ranks relevant memories by token overlap + `Important`/`Personal` priority while strictly respecting `memoryPaused` and filtering identity-override attempts.
4. **Prompt Assembly:** `SystemPromptEngine.assemble()` builds runtime instructions with strict separation between `PromptMode.LIVE_VOICE` and `PromptMode.TEXT_CHAT`, preserving `[1. PERMANENT IDENTITY LOCK]`, `[GLOBAL CUSTOM INSTRUCTIONS]`, optional `[2B. ADVANCED GIRLFRIEND MODE]` (female-only voices), and `[6. USER PROFILE & MEMORY USAGE]` (honest unknown-fact handling).
5. **Tool Orchestration:** `GeminiLiveClient` dispatches `toolCall` batches to `VenomViewModel.onToolCalls()`. Standard locked tools run through `AIToolOrchestrator.executeBatch()` (device controls ordered before app launches, `MAX_TOOLS_PER_TURN = 6`, `MAX_CONSECUTIVE_SAME_TOOL = 2`, pre-execution `validateToolArgs()`, `TOOL_TIMEOUT_MS = 12_000L`, strict `CancellationException` propagation, and `AIResponseValidator.validateToolOutcome()`). `control_girlfriend_mode` is handled cleanly in `VenomViewModel` without modifying `DeviceToolsExecutor.kt`.
6. **Playback & Transcripts:** `ResponsePlaybackController` guarantees exactly-once audio playback per `(sessionId, responseId)` and `VenomViewModel` commits synchronized, deduplicated transcripts.

---

## 3. Security Foundation

- **API Key Vault:** Stored strictly in `EncryptedSharedPreferences` (`AES256_SIV` / `AES256_GCM`) inside `SecurePreferences.kt`; never hardcoded in source, prompts, or logs.
- **Zero Secret Logging:** `AIResponseValidator.sanitizeLogMessage()` redacts API keys, `?key=...` query strings, `AIza...` tokens, and masks phone numbers down to last 4 digits.
- **Identity Lock:** `DeveloperIdentity.kt` is a single compile-time source of truth (`Venom AI`, `Shahid`); override attempts via chat, voice, custom instructions, or memory tools are stripped/rejected.
- **Android Permission Boundaries:** All runtime and special permissions (Microphone, Notifications, Contacts, Phone, DND, Write Settings, Accessibility, Notification Listener, Unknown Sources) require explicit user approval and are tracked in `PermissionsSectionScreen.kt`.
- **Honest Security Posture:** Client-side obfuscation/checks alone cannot make an Android APK 100% tamper-proof. Future Spark Free RTDB licensing limitations are documented honestly below.

---

## 4. Future Integration Points (Planned — NOT Activated in Part 1–2)

### A. Firebase Spark Free RTDB Integration (Planned: Part 3)
- **Target Project:** `venom-ai-pro` (`https://venom-ai-pro-default-rtdb.asia-southeast1.firebasedatabase.app`), `package_name = com.venomai.free`.
- **Permanent Restrictions:** Firebase Spark Free plan only (₹0 target cost), **Firebase Realtime Database (RTDB) only** (+ optional Firebase Analytics). **Zero Firebase Storage**, **zero Cloud Functions / Blaze**, and **zero Firebase Authentication / login / signup / anonymous auth in the Venom AI end-user app**.
- **Planned Read-Only Public Nodes (Part 3):**
  - `/public/remote_config` — non-sensitive app feature flags, notice banners, optional owner-managed in-app display metadata.
  - `/public/plans` — public `FREE`, `PRO`, `MAX` plan catalog & feature entitlements.
  - `/licenses_public_status/<key_hash_or_id>` — carefully scoped license verification contract (exact RTDB rules designed and audited in Part 3–4; privileged writes strictly admin-only).
- **Honest Spark Limitation:** Because Spark-only + no end-user auth + no Cloud Functions cannot run trusted server-side enforcement, client-side license/device checks will be documented as best-effort deterrence, never claimed 100% tamper-proof or fraud-proof.

### B. Plans & Licensing System (Planned: Part 4–5)
- **Plans:** `FREE` (no login, no paid key required), `PRO`, `MAX`.
- **Device Policy:** APK sharing remains intentionally allowed; paid license defaults to 1 authorized device (same-device reactivation allowed; transfer requires owner/admin approval).
- **Capabilities:** Activation, verification, expiry, suspend/revoke, renewal, upgrade/downgrade, temporary evaluation keys, feature entitlements, usage/rate limits, and history. Manual payment verification initially by owner (zero fake payment success).

### C. Separate Native Android Admin Panel (Deferred Until User App Is Production-Ready)
- Separate Android application (NEVER bundled inside `com.venomai.free` APK; zero admin tokens/credentials in Venom AI APK).
- Two sign-in methods only: Firebase Email/Password + authorized Google Sign-In verified against Firebase UID + email allowlist.
- Separate Admin Super License namespace and auditable admin action logs.
