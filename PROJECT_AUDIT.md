# Venom AI — Project Deep Audit (`PROJECT_AUDIT.md`)

**Audit Date:** 2026-12-14  
**Repository:** `https://github.com/mdshahiid09-bit/venom-ai` (`branch: main`, HEAD `377cb7b`, tag `v1.0.207`)  
**Package / App Identity:** `com.venomai.free` | `Venom AI` | Developer: `Shahid`  
**App Version (Actual Source):** `versionCode = 208`, `versionName = "1.0.207"` (`app/build.gradle.kts`)  
**Source Inventory:** 207 Kotlin files in `app/src/main/java/`, 35 test files in `app/src/test/java/`, Node WhatsApp bridge (`whatsapp-bridge/src/`, 9 files), HTML Admin Panel (`admin-panel-whatsapp/index.html`), ARM64 PRoot bridge (`app/src/main/assets/venom_agy_bridge.mjs` & `scripts/venom_agy_bridge.mjs`).

---

## 1. Repository & Build Verification

- Initial active workspace (`/data/data/com.termux/files/home/projects/drop-code-studio`) belongs to `DropCodeStudio.git` and was left untouched.
- Verified clean clone of `mdshahiid09-bit/venom-ai` at `/data/data/com.termux/files/home/projects/venom-ai`.
- **Gradle Stack:** AGP `8.7.2`, Kotlin `2.0.21`, GMS `4.4.2`, `compileSdk = 35`, `minSdk = 26`, `targetSdk = 35`, Java 17.
- **GitHub Actions Workflows:**
  - `.github/workflows/build-release.yml`: Guards against nested project directory and tag mismatch, builds `testDebugUnitTest assembleDebug assembleRelease` and `lintDebug` (currently soft-ignored with `|| true`), prints APK cert SHA-256, auto-publishes release on `main` push if tag does not already exist.
  - `.github/workflows/build-linux-rootfs.yml`: Builds Debian Bookworm ARM64 PRoot rootfs + Node 22 + Python 3 + `agy` CLI.
- **Release Signing Critical Risk:** `app/build.gradle.kts:69-74` falls back to `signingConfigs.getByName("debug")` when `releaseConfig.storeFile == null` instead of failing fast or keeping release unsigned until permanent keystore secrets are provided.

---

## 2. Source-vs-Documentation Reconciliations

| Domain | Historical Docs / Spec | Actual Current Source (`377cb7b`) | Status |
| :--- | :--- | :--- | :--- |
| **Screen Count** | Prompt / `AGENTS.md` cite 22 screens | **48 `AppScreen` routes** in `VenomModels.kt` (all 48 wired in `MainActivity.kt`) + 4 `MainTab` tabs + 1 orphaned screen (`MyProjectsGridScreen.kt`) | Reconciled |
| **AI Tool Count** | `AGENTS.md` cites 41 tools (newer docs 61) | **67 function declarations** across `GeminiLiveClient.kt`, `AppToolRegistry.kt`, `OverlayAiToolHandler`, + native `googleSearch` (68th). `getLiveDeclaredToolNames()` miscounts **63** (omits 4 tools at end of builder). | Bug found |
| **Voice Catalog** | Older UI/docs cite 8 voices | **30 official Gemini Live voices** (`16` Male + `14` Female) in `VoiceCatalog.kt`. `BuyPlanScreen.kt:207` still says `8 voices`; `SectionScreens.kt:1178` renders legacy `VenomPresets.voices`. | Reconciled / Fix needed |
| **Firebase Auth** | `FIREBASE_RTDB_SCHEMA.md` & PART 13 forbid end-user Auth | Mandatory Google Sign-In gate implemented in `AuthLandingScreen.kt` + `MainActivity.kt:428` (`v1.0.203` 1-device-1-account + Master Admin detection `officialshahid156@gmail.com`). | Locked evolution noted (preserve working auth unless directed otherwise) |
| **Build Studio / Tasks** | Legacy Build Studio docs & `VenomProjectsManager.kt` ref APK builds | Active UI is `ChatScreen -> TasksTabBody` (`TasksTabContent.kt` + `TaskAgentOrchestrator.kt` + `VenomBridgeService` + `venom_agy_bridge.mjs` `:8787/:8788`). Legacy `MyProjectsGridScreen.kt` is orphaned. | Split / Fix `run_website` |
| **Memory Capacity** | Legacy docs cite 60–100 items | `MemoryStore.kt`: verified atomic persistence with manual-memory protection and active retrieval/editing. | Verified |

---

## 3. Architectural Subsystem Review

### A. Gemini AI Engine & Protocol (`GeminiLiveClient`, `GeminiChatClient`, `VenomViewModel`, `brain/`)
- Preserves model-specific setup payloads for:
  - `gemini-4-live` and `gemini-3.8-live` (no unsupported `thinkingConfig` or `speechConfig.languageCode`)
  - `gemini-3.8-live-extended-thinking` (`LOW` `thinkingLevel` + `NON_BLOCKING`)
  - `gemini-3.1-flash-live-preview` (`MINIMAL` thinking config)
  - `gemini-2.5-flash-native-audio-preview-12-2025` (`thinkingBudget = 0`)
- Fallback model chain handles `1008`/`1007` WebSocket disconnects cleanly via `LIVE_FALLBACK_CHAIN`.
- **Gaps Found:**
  - `run_website` is declared in `GeminiLiveClient` and validated in `AIToolOrchestrator`, yet `VenomViewModel.executeApprovedAppTool()` has no handler branch (`No handler registered`).
  - `getLiveDeclaredToolNames()` excludes the 4 trailing tools (`task_agent_gateway`, `hidden_terminal_gateway`, `image_generate`, `whatsapp_automation_gateway`), under-reporting `getTotalDeclaredToolCount()` as 63 instead of 67.
  - `admin_*` tools (5 declarations) are always sent in live setup JSON even to non-admin users (execution is blocked in `VenomViewModel.executeAdminTool`, which is good, though declaration filtering for non-admins or strict server-checked authorization improves clarity).
  - Direct `LocalDate.now()` quota keys in `SecurePreferences.kt` and `VenomViewModel.kt` bypass `AntiCheatDeviceLock.currentIstDateKey()` server-time anti-tamper protection.

### B. Voice, Audio & Voice Guardian (`LiveAudioEngine`, `VoiceGateStateMachine`, `VoiceGuardianEngine`, `SpeakerEmbeddingEngine`)
- Preserves 16 kHz PCM capture + 24 kHz PCM playback, hardware AEC/NS/AGC, barge-in hysteresis, and offline Vosk wake word.
- **Critical Defects Found:**
  1. `VoiceGuardianEngine.kt:116`: Enforces `MIN_SPEECH_DURATION_MS = 1200L` for all calls, causing every real-time `LiveAudioEngine` gate check (480 ms) and barge-in check (200 ms) to fail duration check before verification!
  2. `VoiceGuardianEngine.kt:135`: If neural ONNX embedding extraction fails (`neural == null`), it returns **`isOwner = true, score = 1f` (fail-open security bypass)**, granting imposter speakers owner access!
  3. `VoiceGateStateMachine.kt:180-185`: Does not check `verifyBuffer.size >= verifyWindowFrames` on unvoiced tolerance frames, allowing buffer overgrowth.
  4. `SpeakerEmbeddingEngine.kt:607-640`: Computes CMVN `mfccNormFrames` but never writes normalized coefficients into dims `25..51`, leaving dimensions `25..51, 53, 55` at `0f`.
  5. `LiveAudioEngine.kt:247-261`: Devices below API 31 (Android 8–11) do not call `startBluetoothSco()` / `isBluetoothScoOn = true`, and no `AudioDeviceCallback` listener handles Bluetooth connect/disconnect hot-swaps during a session.

### C. Device Tools & Accessibility (`DeviceToolsExecutor`, `VenomAccessibilityService`, `Phase*`)
- `DeviceToolsExecutor.kt`: Direct `appContext.startActivity(...)` calls at lines `142, 260, 354, 381, 452, 873` fail Android 14/15 Background Activity Launch (BAL) restrictions when invoked during background wake-word or floating-overlay sessions (`launchIntentSafelyOnMain` helper already exists at line 1546 but isn't used everywhere). Same issue in `Phase6CommunicationSosTools.kt:85`.
- `call_contact` / dialing normalization (`DeviceToolsExecutor.kt:636, 678`): Blindly prepends `+91` or `+` on digits without checking country-code/short-code formats (e.g., emergency/service numbers or US/UK 10-digit numbers with explicit prefix).
- WhatsApp send via Accessibility (`DeviceToolsExecutor.kt:1598-1604` + `VenomAccessibilityService.kt:222-224`): `armAutoSend()` returns `Unit` immediately when launching WhatsApp, so `DeviceToolsExecutor` reports success before Accessibility actually clicks the Send button or confirms chat load.

### D. Security, Secrets & Firebase RTDB
- **Plaintext SharedPreferences Fallbacks / Unencrypted Secrets:**
  - `SecurePreferences.kt:60` (`SECURE_PREFS_FALLBACK`)
  - `TaskAgentConfigStore.kt:30, 129` (`venom_task_agent_keys_fallback`)
  - `AppLockEngine.kt:78` (`PREFS_NAME` plaintext fallback storing PIN hashes)
  - `DirectTlsSmtpEngine.kt:75` (plaintext fallback storing email SMTP App Passwords)
  - `OwnerVoiceStore.kt:35` & `VoiceProfileStore.kt:37` (plaintext fallback storing biometric voiceprints)
  - `SecretGirlfriendEngine.kt:197` (plaintext fallback storing vault PIN/secrets)
  - `WhatsAppBridgeConfigStore.kt:9` (**always** plaintext `SharedPreferences`, never uses `EncryptedSharedPreferences`, storing `bridgeAuthToken`!)
- `SecurePreferences.allStoredSecrets()` omits `loadChatVisionConfig().apiKey` (risking unredacted key in logs).
- `VenomViewModel.kt:5289, 5301`: Syncs `geminiKeyPreview` (`take(4)••••takeLast(4)`) to RTDB `/users/{uid}` — leaks 8 characters of user's private Gemini API key to cloud database.
- `FirebaseRtdbRepository.kt`: `claimOrVerifyDeviceBinding` performs read-then-write (`updateChildren`) instead of `runTransaction`, allowing race conditions on max-device limits. Also `fetchLiveAdminStats()` reads `/users` and `/licenses_public_status` collections from the client app (will fail properly secured RTDB rules unless restricted to Admin UID).
- `admin-panel-whatsapp/index.html:271-280`: Interpolates `a.label`, `a.phoneNumber`, `a.plan`, `a.accountId` into `innerHTML` without HTML escaping (Stored/DOM XSS risk).

### E. Build Studio / Tasks Tab & Forced Updates
- `scripts/venom_agy_bridge.mjs` and `app/src/main/assets/venom_agy_bridge.mjs` have drifted out of sync (lines 426, 625–649).
- `VenomProjectsManager.kt` + `MyProjectsGridScreen.kt` contain unreferenced "Android APK" project templates and raw emojis (`📁`, `⚠`), contradicting `VenomLinuxSandbox`'s APK build block and PART 10 website-only Build Studio policy.
- `GitHubUpdateManager.kt:186-215`: Does not verify the downloaded APK's signing certificate SHA-256 against the installed package signature before handoff to installer; `downloadApk` lacks coroutine cancellation check (`currentCoroutineContext().ensureActive()` / `isActive`); update notification uses `ic_download` / `ic_check` instead of `ic_venom_notif`.
- `MainActivity.kt:362` & `ForcedUpdateScreen.kt:451-472`: Always render Skip / allow BackHandler even when RTDB `versionPolicy.forceUpdate == true` or `minVersionCode > BuildConfig.VERSION_CODE`.
