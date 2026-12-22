# Venom AI — Antigravity CLI Agent Execution Guide (`agent.md`)

> **PERMANENT BUILD & RELEASE RULE (EFFECTIVE IMMEDIATELY — DEBUG APK ONLY):**
> Supersedes older `assembleRelease` / `lintDebug` / `VenomAi-release.apk` references below until the user explicitly asks to re-enable Release builds. See the top of `AGENTS.md` for full details:
> 1. **Debug APK ONLY:** Build, upload, and publish ONLY `VenomAi-debug.apk` / artifact `VenomAi-debug-apk`. Never run `assembleRelease`, upload `VenomAi-release-apk`, or publish Release APKs.
> 2. **Fast ~3-Minute Build Target:** In `.github/workflows/build-release.yml`, run `gradle testDebugUnitTest assembleDebug --build-cache --parallel --stacktrace --no-daemon`, skip `lintDebug` (`if: false`), and keep `ci-pr.yml` removed.
> 3. **Permanent Signing:** Keep `buildTypes.debug` signed with `signingConfigs.getByName("release")` (`venom-release.jks`) whenever `storeFile != null`.
> 4. **Version & Download Path:** Bump `versionCode` and `versionName` strictly above the highest existing Git tag / `main` version before publishing; Termux download path is `/storage/emulated/0/AAVENOM DEBUG/`.
> 5. **Hard Safety Guardrails:** Zero local Termux Gradle builds; never touch `whatsapp/`, `whatsapp-bridge/`, `admin-panel-whatsapp/`; never force-push `main`; keep `VenomViewModel.kt` strictly under `4,000` lines.

## 1. Repository & Baseline Context
- **App Name:** `Venom AI` (`com.venomai.free`)
- **Creator / Developer Lock:** `Shahid` (`app/src/main/java/com/venomai/free/config/DeveloperIdentity.kt`)
- **Repository:** `https://github.com/mdshahiid09-bit/venom-ai`
- **Starting Baseline:** `v1.0.71` (`versionCode = 72`)
- **Stack:** Kotlin, Jetpack Compose (BOM `2024.12.01`), Material 3, OkHttp, `kotlinx.serialization`, Firebase BoM `33.7.0` (`firebase-database`, `firebase-analytics`).
- **Required Reading Before Any Edit:** Read `AGENTS.md`, `ARCHITECTURE.md`, `DIAGNOSIS.md`, and `RELEASE_NOTES.md`.

---

## 2. Non-Negotiable Global Rules
1. **Identity Lock:** NEVER modify `DeveloperIdentity.kt` (`"Venom AI"` / `"Shahid"`).
2. **Firebase Spark Free (₹0) Only:** RTDB + privacy-safe Analytics ONLY. NEVER add Firebase Auth (including Anonymous Auth), Firebase Storage, or Cloud Functions.
3. **BYOK Policy:** ALL plans (`FREE`, `PRO`, `MAX`) MUST use the user's own Gemini API key. Never embed or fall back to an admin/developer API key.
4. **Build & Signing Policy (Updated — Debug-Only Mode):**
   - NEVER run Gradle builds locally on Termux/phone; verify via **GitHub Actions CI** (`gradle testDebugUnitTest assembleDebug --build-cache --parallel --stacktrace --no-daemon`). Skip `lintDebug` (`if: false`) and keep `ci-pr.yml` removed.
   - Do NOT build (`assembleRelease`), upload (`VenomAi-release-apk`), or publish Release APKs until explicitly re-enabled by the user.
   - Keep `buildTypes.debug` signed with the permanent `venom-release.jks` CI keystore (`signingConfigs.getByName("release")` whenever `storeFile != null`) so in-app Debug updates never hit package conflicts.
   - NEVER fall back to a debug keystore for `release` builds; fail cleanly if `KEYSTORE_FILE` is missing.
   - Local Termux download path convention: `/storage/emulated/0/AAVENOM DEBUG/`.
   - NEVER commit `google-services.json`, `.jks` keystores, or API keys.
5. **No Fake / Dummy Data:** Never fabricate metrics, scores, or tool success claims. Report real tool/socket outcomes honestly.
6. **APK Size & Model Guard:** Do NOT silently bundle `.tflite` models or heavy native `.so` libraries; report APK size impact, license, and SHA-256 verification first and wait for user approval.
7. **Per-Part Delivery Discipline:**
   - Execute **ONE Part at a time** cleanly; do not mix unrelated Parts.
   - Make small, focused commits per task.
   - At the end of each Part: update `RELEASE_NOTES.md`, update `AGENTS.md` (read existing tail first, append/update without deleting rules), bump `versionCode` (+1) and `versionName` (+1 patch), push `main` + tag `v<versionName>`, and confirm GitHub Actions CI + signed APK release is green.

8. **Zero-Regression & Feature Preservation Lock:**
   - NEVER delete, overwrite, or break existing working modules: **Girlfriend Mode**, **Voice Studio**, **Personal Info**, **Global Custom Instructions**, **8 ORB Styles**, **Plans & License**, **Buy Plan** (`BuyPlanScreen.kt` + live Frankfurter USD/INR converter), **Anti-Clear-Data Free Voice Quota** (`getPermanentDeviceQuotaHash()`), **Owner Voice ID**, and **Forced OTA Updater**.
   - NEVER modify `DeviceToolsExecutor.kt` during Parts 1, 2, 3, or 6 (only modify it in Part 4 for the explicitly listed tool fixes).
9. **UI, Theme & Drawable Integrity (Prevents Common Compose Compile Failures):**
   - NEVER confuse `ClayColors` (`TextDark`, `TextMuted`, `AccentBlue`, `SurfaceWhite`, `SurfaceSoft`) with `VenomColors` (`TextPrimary`, `TextSecondary`, `VioletAccent`, `EmeraldAccent`, `CrimsonAccent`, `AmberAccent`).
   - NEVER pass `accentColor` to `GlassCard(...)` — always use `borderAccent`.
   - NEVER use emojis in Android UI strings; use `R.drawable.*` vector icons only.
   - Preserve `PlanTier.label` (there is NO `PlanTier.displayName`) and `CustomerLicenseState.expiresAtMs` (there is NO `expiresAtEpochMs`).
10. **Kotlin, KDoc & Concurrency Safety:**
    - NEVER write `/*` (such as `/public/*`) inside `/** ... */` KDoc comments — Kotlin treats `/*` as a nested block comment and fails compilation with `Unclosed comment`.
    - NEVER perform disk I/O, network calls, or heavy DSP on `Dispatchers.Main` or inside `LiveAudioEngine`'s `AudioRecord`/`AudioTrack` loops.
    - NEVER create per-call `OkHttpClient()` instances inside Composables or loops.
11. **Git & CI Safety Gate:**
    - NEVER run `git reset --hard`, `git push --force` on `main`, touch locked directories (`whatsapp/`, `whatsapp-bridge/`, `admin-panel-whatsapp/`), or delete `.github/workflows/build-release.yml` or `firebase/database.rules.json`. Keep `ci-pr.yml` removed and `VenomViewModel.kt` strictly under `4,000` lines.
    - NEVER proceed to Part N+1 until Part N's GitHub Actions CI run (`testDebugUnitTest assembleDebug --build-cache --parallel --stacktrace --no-daemon`) is **100% GREEN (`✓`)** with the permanently signed `VenomAi-debug.apk` (`VenomAi-debug-apk` artifact) attached.
    - Before every commit, verify `AGENTS.md` was read in full and updated cleanly (never truncated or stripped of prior rules).

---

## 3. Phased Execution Roadmap (Parts 1 – 6)

### PART 1 — Critical Bug Fixes, Navigation, Reset, Build Config & Security Hardening
- **Scope:** Navigation, full reset, signing config, encrypted storage recovery, log redaction, shared `OkHttpClient`, OTA signing-cert verification.
- **Tasks:**
  1. **Back Navigation (`VenomViewModel.kt`):** Include `AppScreen.BuyPlanSection` and `AppScreen.OwnerVoiceIdSection` in `navigateBack()` so Back returns to `state.previousScreen` (`PlansLicenseSection -> BuyPlanSection -> Back`).
  2. **Complete Data Reset (`VenomViewModel.kt`):** In `confirmResetSettings()`, clear `OwnerVoiceStore` (`clearAll()`), `conversationContext`, `rtdbRepository` local cache, and reset `enrolledOwners`, `ownerVoiceConfig`, `voiceGateTelemetry`, and `dailyTurnsUsed` in `_uiState`.
  3. **Build & Signing Safety (`gradle.properties`, `app/build.gradle.kts`, `.github/workflows/`):** Set `VENOM_GITHUB_OWNER=mdshahiid09-bit`. Remove debug-keystore fallback for `release`; fail release assembly if `KEYSTORE_FILE` is missing.
  4. **Secret Storage, Redaction & Resource Leaks (`SecurePreferences.kt`, `OwnerVoiceStore.kt`, `VenomViewModel.kt`, `BuyPlanScreen.kt`):**
     - Replace silent plaintext `SharedPreferences` fallback on `EncryptedSharedPreferences` failure with corrupted-keystore reset/retry + explicit security alert state (never silently store API keys in plaintext).
     - Sanitize `reason` via `aiBrain.sanitizeLog()` in `VenomViewModel.onDisconnected()`.
     - Replace per-call `OkHttpClient()` in `BuyPlanScreen.kt` with a shared singleton `OkHttpClient`.
  5. **OTA Updater Safety (`GitHubUpdateManager.kt`, `VenomViewModel.kt`):**
     - Verify downloaded APK signing certificate SHA-256 matches installed app certificate before `launchApkInstaller()`.
     - Check `coroutineContext.isActive` inside `downloadApk()` read loop.
     - Use `R.drawable.ic_venom_notif` for update notification small icons.
  6. **Verify:** Add/update unit tests, bump version (`v1.0.72`, `versionCode = 73`), push & confirm green CI.

---

### PART 2 — Plan Entitlement Enforcement, License Integrity & Live RTDB UI Wiring
- **Scope:** Close FREE/PRO/MAX bypasses, server-time quota/expiry, wire unused `/public` RTDB nodes.
- **Tasks:**
  1. **Close Entitlement Bypasses (`VenomViewModel.kt`, `PlanEntitlementEngine.kt`, `GirlfriendModeScreen.kt`, `SectionScreens.kt`):**
     - Enforce `entitlements.girlfriendModeAllowed` in `saveGirlfriendMode()`, `startLiveWithGirlfriendMode()`, `handleGirlfriendModeVoiceCommand()`, `GirlfriendModeScreen.kt` (upgrade card when locked), and `startLiveSession()`. Fix `"require the MAX plan"` message in `previewVoice()` to `"PRO or MAX"`.
     - Enforce `entitlements.isVoiceAllowed(voiceId)` in `updateSettings()` and badge/disable locked voices in `VoiceAudioSectionScreen`.
     - Guard `previewVoice()` with `isDailyVoiceTimeExceeded()`, `sanitizeModelForPlan()`, and `startFreeVoiceUsageTickerIfNeeded()` (or auto-disconnect after preview).
  2. **Plan Caps & Startup License Validation (`VenomViewModel.kt`, `MemoryStore.kt`, `AIContextProvider.kt`, `CustomerLicenseModels.kt`):**
     - Load `dailyTurnsUsed` in `VenomViewModel.init`.
     - Enforce `entitlements.maxMemories` and `entitlements.maxContextTurns`.
     - Validate `licenseState.expiresAtMs` on startup/session start and run Spark-safe background re-verification of saved `licenseKeyId` against `/licenses_public_status/<keyId>`.
  3. **Tamper-Resistant Server Time (`FirebaseRtdbRepository.kt`, `SecurePreferences.kt`, `CustomerLicenseModels.kt`):**
     - Use RTDB `.info/serverTimeOffset` (or HTTP `Date` header) to compute `serverNowMs` for daily quota rollover and license expiry.
  4. **Wire Unused RTDB Nodes (`MainActivity.kt`, `HomeScreen.kt`, `MenuHubScreen.kt`, `VenomViewModel.kt`):**
     - Render `/public/maintenance` banner/blocking notice when `enabled == true`.
     - Display `/public/announcements` cards with safe links on `MenuHubScreen` or `HomeScreen`.
     - Enforce `/public/feature_flags` (`girlfriendModeEnabled`, `voiceStudioEnabled`, `plansScreenEnabled`, `announcementsEnabled`) and `/public/version_policy` (`minVersionCode` / `forceUpdate`).
  5. **Verify:** Add tests in `PlanEntitlementEngineTest.kt` and `CustomerLicenseTest.kt`, bump version, confirm green CI.

---

### PART 3 — Audio Pipeline, Owner Voice ID DSP & Live Session Reliability Fix
- **Scope:** `data/live/`, `OwnerVoiceIdScreen.kt`, `VenomViewModel.kt` (reference `DIAGNOSIS.md`).
- **Tasks:**
  1. **Fix `SpeakerEmbeddingEngine.kt` Vector Integrity:**
     - `mfccNormFrames` was computed and discarded, leaving indices `25..51`, `53`, `55` at `0f`. Either compute and populate normalized Delta-MFCCs (`25..50`) + rolloff/voicing OR compact `EMBEDDING_DIM` to active features (`CURRENT_EMBEDDING_VERSION = 3`, `"mfcc_delta_v3"`). Ensure `needsReEnroll()` flags v2 profiles.
     - Run `verifyRecordedSampleThroughGate()` on `Dispatchers.Default` in `OwnerVoiceIdScreen.kt`, persist calibrated `roomNoiseFloor` in `OwnerVoiceStore`, and pass real Bluetooth mic state.
  2. **Gate Edge Cases (`VoiceGateStateMachine.kt`, `LiveAudioEngine.kt`):**
     - After adding an unvoiced tolerance frame in `processIdleFrame()`, check `if (verifyBuffer.size >= verifyWindowFrames)` so the window never overflows 12 frames.
     - Ensure `isInBargeInHold` never bypasses `ownerGateActive` for unverified utterances; remove unused legacy constants.
  3. **Bluetooth SCO & Hot-Swap (`LiveAudioEngine.kt`):**
     - On Android 8–11 (`< API 31`), call `startBluetoothSco()` / `isBluetoothScoOn = true` for BT headsets and stop SCO in `restoreAudioRouting()`.
     - Register `AudioDeviceCallback` while running to hot-swap routing mid-call.
  4. **Fix `OwnerVoiceEnrollmentRecorder.kt` Leaks:**
     - Add `cont.invokeOnCancellation` / timeout cleanup in `transcribePcmIfSupported()` to always destroy `SpeechRecognizer` and close `readFd` & `writeFd`; write pipe asynchronously without >64 KB deadlock.
  5. **Tool-Turn & Reconnect Races (`VenomViewModel.kt`, `GeminiLiveClient.kt`):**
     - Finalize cancelled `RUNNING` tool chips as `ERROR` (`"cancelled"`).
     - Check `sendToolResponses()` return value and surface/retry on socket failure.
     - Replace `delay(1800L)` Girlfriend Mode reconnect with `pendingReconnectReason` inside `onTurnComplete`.
  6. **Verify:** Update `SpeakerEmbeddingEngineTest.kt` and `VoiceGateStateMachineTest.kt`, bump version, confirm green CI.

---

### PART 4 — Device Tools Honesty, Background Execution & Missing Core Assistant Tools
- **Scope:** `DeviceToolsExecutor.kt`, `VenomAccessibilityService.kt`, `GeminiLiveClient.kt`, `PlanEntitlementEngine.kt`, `AndroidManifest.xml`, `PermissionsSectionScreen.kt`.
- **Tasks:**
  1. **WhatsApp Honesty (`DeviceToolsExecutor.kt`, `VenomAccessibilityService.kt`):**
     - Upgrade `armAutoSend()` to return `CompletableDeferred<Boolean>` (15s timeout). Return `"WhatsApp message sent..."` only on confirmed click, else `"Opened WhatsApp chat for <name>, please tap Send manually"`.
     - Add multilingual Send button detection (`send` view ID + `Send` / `भेजें`) and bounded node traversal depth.
  2. **Android 14/15 BAL & Calling/Wi-Fi Fixes (`DeviceToolsExecutor.kt`, `AndroidManifest.xml`, `PermissionsSectionScreen.kt`):**
     - Route Wi-Fi, Bluetooth, Brightness, DND, and Notification settings launches through `launchIntentSafelyOnMain()`.
     - Fix `executeCallContact()` to preserve E.164 (`+...`) and local/short numbers without blindly forcing `+91`.
     - Fix `executeGetWifiStatus()` SSID retrieval cleanly and sync optional `ACCESS_FINE_LOCATION` in `PermissionsSectionScreen.kt`.
  3. **Add Core Missing Tools (gated in `PlanEntitlementEngine.ALL_LOCKED_TOOLS`):**
     - `set_alarm` & `set_timer` (`AlarmClock.ACTION_SET_ALARM` / `ACTION_SET_TIMER`)
     - `media_control` (`play`, `pause`, `next`, `previous`, `stop` via `AudioManager.dispatchMediaKeyEvent`)
     - `get_weather` (lightweight real-time weather endpoint without breaking Gemini Live function declarations)
     - `create_calendar_event` & `get_upcoming_events` (sync `READ_CALENDAR` / `WRITE_CALENDAR` in `AndroidManifest.xml` and `PermissionsSectionScreen.kt`)
  4. **Verify:** Add unit tests in `AIBrainEngineTest.kt` and `PlanEntitlementEngineTest.kt`, bump version, confirm green CI.

---

### PART 5 — Standalone Text Chat, Active AIBrain, Multimodal Live Vision & Part 7 AI Agent
- **Scope:** `brain/`, `data/chat/GeminiTextClient.kt`, `ChatScreen.kt`, `HomeScreen.kt`, `GeminiLiveClient.kt`, `AIToolOrchestrator.kt`, `VenomViewModel.kt`.
- **Tasks:**
  1. **Activate `AIBrain`:** Remove unused background `gemini-2.5-flash` HTTP call in `AIReasoningEngine.classifyIntent()`; use fast deterministic intent + `AIContextProvider.selectRelevantMemories()` + `AIResponseValidator`.
  2. **Standalone Text Chat (`GeminiTextClient.kt`, `ChatScreen.kt`, `VenomViewModel.kt`):** Implement BYOK `generateContent` REST client using `PromptMode.TEXT_CHAT`, `AIBrain.processInput()`, and `AIToolOrchestrator` so text chat works offline from mic; render Markdown cleanly and add retry on failed messages.
  3. **Live Camera Vision (`GeminiLiveClient.kt`, `HomeScreen.kt`, `PermissionsSectionScreen.kt`):** Opt-in Camera button during live voice (CameraX `ImageAnalysis` -> throttled 1 FPS 512px JPEG -> `realtimeInput.mediaChunks`); sync `CAMERA` permission.
  4. **Part 7 In-App AI Agent (`AIToolOrchestrator.kt`, `VenomViewModel.kt`, `GeminiLiveClient.kt`):** Add `control_app_settings` and `inspect_permissions` tools (confirm before opening system permission screens).
  5. **Verify:** Add unit tests, update `PERSONALIZATION_ROADMAP.md` & `ROADMAP.md`, bump version, confirm green CI.

---

### PART 6 — ViewModel Modularization, CI Hardening & Docs Sync
- **Scope:** Refactoring, UI consolidation, CI `lintDebug` + `MockWebServer` tests, documentation sync.
- **Tasks:**
  1. **Decompose `VenomViewModel.kt`:** Extract `LiveSessionCoordinator`, `LicenseAndQuotaCoordinator`, `PersonalizationCoordinator`, and `OtaUpdateCoordinator`; keep `VenomViewModel` as a clean `StateFlow<VenomUiState>` facade.
  2. **Consolidate Overlapping Settings:** Merge or clearly differentiate `VoiceAudioSectionScreen` vs `VoiceStudioScreen` and `PersonaSectionScreen` vs `GlobalInstructionsScreen`; standardize `"Venom AI"` via `DeveloperIdentity.APP_NAME`.
  3. **CI & Test Upgrades (`.github/workflows/build-release.yml`, `app/src/test/`):** Add `lintDebug` to CI; add `MockWebServer` / unit tests for `GeminiLiveClient`, `GitHubUpdateManager`, and `VenomViewModel`.
  4. **Optional Feature Evaluation:** Evaluate (and keep behind opt-in approval) offline wake word and quantized TFLite neural speaker model (`ECAPA-TDNN` / `Wespeaker`) with transparent APK size & battery trade-offs.
  5. **Docs Sync:** Update `README.md`, `AGENTS.md` (tool count, memory cap, test count), `ROADMAP.md`, and `PERSONALIZATION_ROADMAP.md`, bump version, confirm green CI release.

---

## 4. Completed Update Log & On-Device QA Checklist (`v1.0.82`, `versionCode = 83`)

### Manual Smart Memories Add Feature (`v1.0.82` — CI Run `48171928950`)
- **Files Changed:** `SectionScreens.kt`, `MainActivity.kt`, `VenomModels.kt`, `MemoryStore.kt`, `DeviceToolsExecutor.kt`, `VenomViewModel.kt`, `SystemPromptEngine.kt`, `AIContextProvider.kt`, `app/build.gradle.kts`, `AGENTS.md`, `RELEASE_NOTES.md`, and `MemoryStoreManualFeatureTest.kt`.
- **Implemented:**
  - `+ Add Memory` action card & empty-state CTA in `MemoriesSectionScreen` + **Add Memory** dialog (multiline content, empty validation, category chips `Personal`/`Preferences`/`Work`/`Important`/`General`, duplicate hint, 200-fact limit guard, Save/Cancel).
  - **Delete Memory?** confirmation dialog, edit empty/duplicate validation, and `MANUAL` badge on user-created memories.
  - Persistent atomic storage (`memory.json`, `MAX_MEMORIES = 200` without silent oldest eviction) + `isManual` protection against automatic AI `remember` overwrites and automatic AI `forget` deletions.
  - Real-time live session refresh (`refreshLiveSessionAfterMemoryChange()`) on add/edit/delete for Text Chat & Gemini Live Voice recall.
  - Verified on GitHub Actions CI (`testDebugUnitTest assembleDebug assembleRelease`, signed APK `VenomAi-release.apk` + backup `backups/VenomAi-v1.0.82-release.apk`).

### On-Device Manual Test Checklist (Run on `VenomAi-release.apk`)
1. **Manual Add & Empty Validation:** Open **Memories** tab → tap **`+ Add Memory`** → verify Save is disabled when empty → enter a fact (e.g. `"My office Wi-Fi is Orbit5G"`), pick `Important`, tap **Save** → verify card appears with `MANUAL` badge and count updates (`1 / 200`, `Important (1)`).
2. **Duplicate Handling:** Tap **`+ Add Memory`** again with the same text (different case/spacing) → verify duplicate hint shows and saving updates the existing entry instead of creating a second card.
3. **Search & Category Filters:** Search by keyword and tap each category chip (`All`, `Personal`, `Preferences`, `Work`, `Important`, `General`) → verify counts and results match.
4. **Edit & Delete Confirmation:** Tap **Edit** on a memory, update text/category, tap **Save** → verify updated card. Tap **Delete** → verify **Delete Memory?** confirmation dialog opens → tap **Cancel** (stays saved), then **Delete** again and confirm removal.
5. **App Restart Persistence:** Add 1–2 manual memories, completely close/swipe away **Venom AI** (and optionally reboot phone), reopen **Memories** → verify memories remain intact with exact counts.
6. **AI Recall (Text Chat & Gemini Live):** Start Live Voice & ask about the saved memory (e.g. `"Mera office Wi-Fi kya hai?"`), and ask the same in **Chat** tab → verify accurate recall. Delete that memory and ask again → verify Venom AI no longer uses the deleted fact.
7. **Voice Command Protection & Compatibility:** Ask Venom AI by voice (`"Remember I like masala chai"` — PRO/MAX/Admin) → verify voice memory still works; ask `"Forget my office Wi-Fi"` on a `MANUAL` memory → verify AI does not delete your manually saved entry.
8. **200-Memory Limit Guard:** Confirm `0–200` counter accuracy; when at `200 / 200`, verify adding a new distinct memory shows the limit message without deleting existing memories.

---

### Professional AI Agent Tool-Calling System (`v1.0.83`, `versionCode = 84`)
- **Centralized Registry (`AppToolRegistry.kt`) & Dual-Protocol Execution (`GeminiChatClient.kt`, `GeminiLiveClient.kt`, `AIToolOrchestrator.kt`, `VenomViewModel.kt`):**
  - 8 approved app tools: `change_orb`, `change_language`, `manage_custom_instructions`, `switch_live_model`, `manage_app_update`, `manage_persona_studio`, `toggle_girlfriend_mode`, `manage_gf_name`.
  - Same shared declarations & `executeUnifiedToolBatch()` handler used by both standalone AI Chat (`gemini-2.5-flash` REST function calling) and Gemini Live (`BidiGenerateContent` WebSocket).
- **On-Device Dual-Mode Test Scenarios (Run in BOTH AI Chat [Live OFF] & Gemini Live [Voice ON]):**
  1. `"Venom, mera Orb blue kar do"` / `"Change my Orb to aurora"` / `"Previous Orb design restore karo"` / `"Orb red kar do"` (unsupported check) + restart persistence.
  2. `"Venom, meri language English kar do"` / `"Switch to Hinglish"` / `"Switch to French"` (unsupported check) + verify actual voice/response change.
  3. `"Custom Instructions mein add karo ki mujhe short answers pasand hain"` → `"Meri existing instructions dikhao"` → `"Last instruction remove karo"` (verify confirmation requested) → confirm delete → `"Instructions disable/enable karo"`.
  4. `"Available Live models dikhao"` → `"Gemini Live model Gemini 4 Live pe switch karo"` → `"Previous model restore karo"` (verify Chat AI stays independent).
  5. `"Venom, app update check karo"` → `"Latest update background mein download karo"` → `"Download progress batao"` → install prompt & permission handling.
  6. `"Persona Studio open karo"` → `"Ultra-Concise persona lagao"` → `"Meri previous persona select karo"`.
  7. `"Girlfriend Mode ON karo"` → `"Normal assistant mode activate karo"`.
  8. `"Meri girlfriend ka naam Kiara rakho"` → `"Current GF name kya hai?"` → `"GF ka naam Sara karo"` → `"GF name reset karo"`.

### Tool 6, Tool 7 & Greeting Introduction Fixes (`v1.0.84`, `versionCode = 85`)
- Fixed `manage_persona_studio` (Tool 6), `toggle_girlfriend_mode` (Tool 7), dynamic `GeminiChatClient` `systemInstructionProvider`, `RECONNECTING` state transition, and explicit-only self-introduction (`GREETING & INTRODUCTION RULE` in `SystemPromptEngine.kt` & `GirlfriendModeConfig.kt`).
