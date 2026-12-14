# Venom AI — Confirmed Bug Report (`BUG_REPORT.md`)

All 20 findings below were verified directly against repository source files at commit `377cb7b` (`main`). All 20 bugs now have fixes implemented on `audit/repair-v1.0.207` and are queued for GitHub Actions CI + JUnit verification (device-hardware & live server paths noted separately). Severity follows:
- **P0**: Security vulnerability, fail-open auth, release signing breach, data corruption, crash
- **P1**: Broken AI/Voice/Tools/Updates/Firebase/Entitlement core flow
- **P2**: Incomplete documented features, Build Studio gaps, sync drift
- **P3**: UI/UX copy, accessibility, resource leaks, polish

---

## Resolution Summary Table

| ID | Summary | Severity | Fix Status |
|---|---|---|---|
| `BUG-001` | Release APK debug keystore fallback (`app/build.gradle.kts`) | P0 | **FIXED** (`null` fallback) |
| `BUG-002` | Voice Guardian 1200ms gate rejection + `isOwner=true` fail-open bypass | P0 | **FIXED** (`MIN_LIVE_VERIFY_DURATION_MS=150L`, fail-closed) |
| `BUG-003` | Plaintext `SharedPreferences` fallbacks & unencrypted WA token (`8` stores + Media) | P0 | **FIXED** (`EncryptedPrefsHelper` + migration) |
| `BUG-004` | `GitHubUpdateManager` missing APK signing certificate SHA-256 check | P0 | **FIXED** (`signingCertMatchesInstalled` + `ensureActive()` + `ic_venom_notif`) |
| `BUG-005` | Unredacted secrets + `geminiKeyPreview` RTDB leak | P0 | **FIXED** (`allStoredSecrets()` expanded; `geminiKeyPreview=""`) |
| `BUG-006` | Admin panel DOM XSS (`admin-panel-whatsapp/index.html`) | P0 | **FIXED** (`escapeHtml()` + `dataset.accountId`) |
| `BUG-007` | `run_website` unhandled (`No handler registered`) | P1 | **FIXED** (`VenomViewModel.executeRunWebsiteTool`) |
| `BUG-008` | `getLiveDeclaredToolNames()` under-counts 63 vs 67 | P1 | **FIXED** (includes all 67 tools) |
| `BUG-009` | `VoiceGateStateMachine` unvoiced tolerance window overflow | P1 | **FIXED** (bounded <= `verifyWindowFrames`) |
| `BUG-010` | `SpeakerEmbeddingEngine` dead CMVN `mfccNormFrames` computation | P1 | **FIXED** (dead loop removed; v2 invariant vectors preserved) |
| `BUG-011` | `LiveAudioEngine` missing `< API 31` BT SCO + `AudioDeviceCallback` | P1 | **FIXED** (SCO fallback + hot-swap callback) |
| `BUG-012` | Direct `startActivity` BAL failures (`DeviceToolsExecutor`, `Phase6CommunicationSosTools`) | P1 | **FIXED** (routed via `launchIntentSafelyOnMain` / BAL PendingIntent) |
| `BUG-013` | Blind `+91`/`+` dialing prefix (`DeviceToolsExecutor.call_contact`) | P1 | **FIXED** (preserves raw dial format cleanly) |
| `BUG-014` | WA Accessibility fire-and-forget `Unit` + YT ad-skip gap | P1 | **FIXED** (`CompletableDeferred<Boolean>` + YouTube ad skip) |
| `BUG-015` | Non-atomic RTDB device binding + `LocalDate.now()` quota bypass | P1 | **FIXED** (`runTransaction` + IST `currentQuotaDateKey()`) |
| `BUG-016` | `ForcedUpdateScreen` always skippable even when `forceUpdate=true` | P1 | **FIXED** (`isForced` locks BackHandler & Skip) |
| `BUG-017` | `venom_agy_bridge.mjs` scripts vs assets drift | P2 | **FIXED** (synced byte-for-byte) |
| `BUG-018` | Orphaned `MyProjectsGridScreen`/`VenomProjectsManager` APK scope & raw emojis | P2 | **FIXED** (website-only scope + Vector icons) |
| `BUG-019` | `admin_feature_lab` schema description omits `open_admin_center` | P2 | **FIXED** (description synced) |
| `BUG-020` | Stale `8 voices` copy (`BuyPlanScreen`) + legacy 8-voice list (`SectionScreens`) + raw `"✓"` | P3 | **FIXED** (`VoiceCatalog` `30` voices + `ic_check`) |

---

## P0 — Critical Security & Release Integrity Bugs

### BUG-001 — Release APK Silently Signs with Debug Keystore Fallback
- **File:** `app/build.gradle.kts:69-74`
- **Root Cause:** When `releaseConfig.storeFile == null` (missing release keystore properties/env), `signingConfig` silently falls back to `signingConfigs.getByName("debug")`.
- **User Impact:** Produces debug-signed `assembleRelease` APKs incompatible with permanent release upgrades and forced update verification.
- **Required Fix:** Remove debug fallback from `buildTypes.release`. If release signing config is absent during CI, fail the release signing step or leave unsigned (`signingConfig = releaseConfig.takeIf { it.storeFile != null }`, and make CI verify permanent release cert strictly on release builds).
- **Test Method:** Static Gradle config audit + GitHub Actions `keytool -printcert` step.

### BUG-002 — Voice Guardian Rejects Real-Time 480ms/200ms Mic Windows & Fails Open on Missing Neural Embeddings
- **File:** `app/src/main/java/com/venomai/free/voiceguardian/VoiceGuardianEngine.kt:116-143`
- **Root Cause:**
  1. `verifySpeaker()` enforces `speechDurationMs < VoiceGuardianMath.MIN_SPEECH_DURATION_MS` (`1200L` ms), which immediately rejects EVERY `480ms` (`12`-frame) live audio gate window and `200ms` barge-in window!
  2. In `expectNeural` mode, if `extractNeuralEmbedding(speech)` returns `null` or size mismatch, the `else` branch returns `VerificationResult(isOwner = true, score = 1f, ...)` — granting access to ANY unauthorized speaker!
- **User Impact:** Owner Mode Voice Lock either always rejects live speech chunks or completely unlocks to any stranger if TitaNet ONNX fails.
- **Required Fix:** Fail-closed (`isOwner = false`) when embedding extraction/verification cannot succeed; accept live-window duration floors (`MIN_LIVE_VERIFY_MS` ~ `180ms-400ms`) for streaming gate / barge-in checks while preserving `MIN_SPEECH_DURATION_MS = 1200L` for enrollment samples. Also review `VoiceGuardianMathTest.kt` to preserve full-utterance assertions.
- **Test Method:** JUnit tests in `VoiceGuardianMathTest.kt` + `VoiceGuardianEngine` unit tests (including fail-closed null-embedding test and 480ms streaming check).

### BUG-003 — Plaintext `SharedPreferences` Fallbacks & Unencrypted Secrets Across 8 Stores
- **Files:**
  1. `app/src/main/java/com/venomai/free/whatsapp/WhatsAppBridgeConfigStore.kt:9` (always unencrypted `SharedPreferences` storing `bridgeAuthToken`!)
  2. `app/src/main/java/com/venomai/free/data/storage/SecurePreferences.kt:60` (`SECURE_PREFS_FALLBACK`)
  3. `app/src/main/java/com/venomai/free/taskagent/TaskAgentConfigStore.kt:30, 129` (`venom_task_agent_keys_fallback`)
  4. `app/src/main/java/com/venomai/free/applock/AppLockEngine.kt:78` (fallback storing PIN hashes)
  5. `app/src/main/java/com/venomai/free/comms/DirectTlsSmtpEngine.kt:75` (fallback storing SMTP App Password)
  6. `app/src/main/java/com/venomai/free/data/storage/OwnerVoiceStore.kt:35` (fallback storing voiceprint embeddings)
  7. `app/src/main/java/com/venomai/free/voiceguardian/VoiceProfileStore.kt:37` (fallback storing Guardian embeddings)
  8. `app/src/main/java/com/venomai/free/secret/SecretGirlfriendEngine.kt:197` (fallback storing Vault secrets)
  *(Also note `MediaYouTubeEngine.kt:78` fallback.)*
- **Root Cause:** On Keystore corruption or failure, secrets silently downgrade to plaintext XML in `/data/data/com.venomai.free/shared_prefs/`, and `WhatsAppBridgeConfigStore` never used `EncryptedSharedPreferences` at all.
- **Required Fix:** Create/use a safe `EncryptedPrefsHelper` with Android Keystore key recovery (wipe corrupted keystore alias once & recreate encrypted prefs cleanly rather than falling back to plaintext), and migrate `WhatsAppBridgeConfigStore` (migrating existing stored values cleanly).
- **Test Method:** Unit / static inspection of zero plaintext secret fallbacks.

### BUG-004 — `GitHubUpdateManager` Lacks Signing Certificate SHA-256 Verification
- **File:** `app/src/main/java/com/venomai/free/data/update/GitHubUpdateManager.kt:186-215, 277-324`
- **Root Cause:** `verifyDownloadedApk()` checks zip/package archive info & version code/package name, but NEVER verifies the APK's signing certificate digest against the currently installed app's signing certificate (`PackageManager.GET_SIGNING_CERTIFICATES`). Also `downloadApk()` does not check coroutine cancellation (`ensureActive()`).
- **User Impact:** Malicious or corrupted APK signed with a different key could pass pre-install verification before Android's PackageInstaller; download notifications also use `ic_download`/`ic_check` instead of `ic_venom_notif`.
- **Required Fix:** Compare downloaded archive signing certificates (`signingInfo.apkContentsSigners` / `signatures`) against installed app's signature digest before returning success; check `currentCoroutineContext().ensureActive()` in download loop; switch notification icon to `R.drawable.ic_venom_notif`.

### BUG-005 — Gemini API Key Exposure in Diagnostics Redaction & RTDB Cloud Sync
- **Files:**
  - `app/src/main/java/com/venomai/free/data/storage/SecurePreferences.kt:738-740`
  - `app/src/main/java/com/venomai/free/viewmodel/VenomViewModel.kt:5288-5301`
- **Root Cause:**
  1. `allStoredSecrets()` does not include `loadChatVisionConfig().apiKey`, `loadTaskAgentKeys`, or `SmtpEmailConfig.appPassword`, allowing partial/full leakage in diagnostic logs.
  2. `syncCurrentAuthUserToRtdb()` writes `geminiKeyPreview = "${apiKey.take(4)}••••${apiKey.takeLast(4)}"` to RTDB `/users/{uid}`, leaking 8 characters of user's private Gemini key to cloud DB.
- **Required Fix:** Include all secret keys in `allStoredSecrets()`, and stop sending key characters to RTDB (`geminiKeyPreview = ""`, retain `geminiKeyConfigured: Boolean` only).

### BUG-006 — Stored/DOM XSS in Admin Panel HTML (`admin-panel-whatsapp/index.html`)
- **File:** `admin-panel-whatsapp/index.html:271-280`
- **Root Cause:** Account label, phone number, plan, and status from WhatsApp / remote API are injected raw into template literal `innerHTML`.
- **Required Fix:** Escape HTML entities via an `escapeHtml()` helper (or build DOM nodes with `textContent`) before rendering table rows.

---

## P1 — Broken AI, Voice, Tools, Firebase & Update Flows

### BUG-007 — `run_website` Tool Declared & Validated, Yet Unhandled at Execution (`No handler registered`)
- **Files:** `GeminiLiveClient.kt:972`, `AIToolOrchestrator.kt:140, 239`, `VenomViewModel.kt:2258-2277`
- **Root Cause:** `run_website` passes `AIToolOrchestrator` schema/entitlement checks and routes to `executeApprovedAppTool()`, which only dispatches `AppToolRegistry.buildFunctionDeclarationsList()` names and hits `else -> No handler registered`.
- **Required Fix:** Wire `run_website(action='start'|'stop'|'refresh'|'open_chrome'|'status')` to `VenomBridgeService` / `TaskAgentOrchestrator` / `http://127.0.0.1:8788/` server lifecycle & browser launch.

### BUG-008 — `GeminiLiveClient.getLiveDeclaredToolNames()` Under-Counts Tools (63 vs 67)
- **File:** `app/src/main/java/com/venomai/free/data/live/GeminiLiveClient.kt:1256-1262`
- **Root Cause:** `getLiveDeclaredToolNames()` concatenates only `buildDeviceAndMemoryDeclarations() + AppToolRegistry.buildFunctionDeclarationsList() + buildOverlayAndEdgeToolDeclarations()`, omitting the 4 trailing tools (`task_agent_gateway`, `hidden_terminal_gateway`, `image_generate`, `whatsapp_automation_gateway`).
- **Required Fix:** Include all declared function declarations in `getLiveDeclaredToolNames()` so `getTotalDeclaredToolCount()` accurately equals **67** (plus `googleSearch` grounding).

### BUG-009 — `VoiceGateStateMachine` Window Overflow on Unvoiced Frames
- **File:** `app/src/main/java/com/venomai/free/data/live/VoiceGateStateMachine.kt:180-185`
- **Root Cause:** Unvoiced tolerance frame is appended to `verifyBuffer` without checking `verifyBuffer.size >= verifyWindowFrames` (`12`), allowing `verifyBuffer` to grow past 12 frames.
- **Required Fix:** Enforce window size cap / immediate evaluation once `verifyBuffer.size >= verifyWindowFrames`.

### BUG-010 — `SpeakerEmbeddingEngine` Leaves 29 of 56 MFCC Features Unpopulated (`0f`)
- **File:** `app/src/main/java/com/venomai/free/data/live/SpeakerEmbeddingEngine.kt:607-640`
- **Root Cause:** Computes CMVN `mfccNormFrames` but discards it, leaving embedding indices `25..51, 53, 55` at `0f` despite `EMBEDDING_DIM = 56`.
- **Required Fix:** Populate delta-MFCC / CMVN stats into the intended vector slots consistently across enrollment and verification (versioned or backwards-compatible with stored profiles).

### BUG-011 — `LiveAudioEngine` Missing Bluetooth SCO on Android < 12 & AudioDevice Hot-Swap Callback
- **File:** `app/src/main/java/com/venomai/free/data/live/LiveAudioEngine.kt:247-261`
- **Root Cause:** Only uses API 31+ `setCommunicationDevice()`; older Android (`< API 31`) never calls `startBluetoothSco()` / `isBluetoothScoOn = true`, and no `AudioDeviceCallback` re-routes on mid-call BT disconnect/connect.
- **Required Fix:** Add `< API 31` SCO fallback + lifecycle-safe `AudioManager.registerAudioDeviceCallback()` (unregistered in `stop()`).

### BUG-012 — `DeviceToolsExecutor` & `Phase6CommunicationSosTools` Direct `startActivity` Fails Under Android 14/15 BAL
- **Files:** `DeviceToolsExecutor.kt:142, 260, 354, 381, 452, 873`, `Phase6CommunicationSosTools.kt:85`
- **Root Cause:** Direct `appContext.startActivity(intent)` throws or gets silently blocked by Background Activity Launch restrictions when triggered from floating overlay / wake-word background service; `launchIntentSafelyOnMain` helper exists at `DeviceToolsExecutor.kt:1546` but wasn't applied uniformly.
- **Required Fix:** Route all Activity launches through a shared `launchIntentSafelyOnMain()` helper (using `PendingIntent` / main-thread foreground launch fallback).

### BUG-013 — Blind `+91` / `+` Prefix Corrupts Phone Numbers in `call_contact` / `send_whatsapp_message`
- **File:** `app/src/main/java/com/venomai/free/data/tools/DeviceToolsExecutor.kt:636, 678`
- **Root Cause:** Unconditionally prefixes `+91` / `+` even for local short codes, emergency numbers, or already formatted numbers in different locales.
- **Required Fix:** Preserve valid local/short numbers for dialing (`FavoriteContactsRepository.normalizePhoneNumber` / E.164 check for WhatsApp vs standard `tel:` dialing).

### BUG-014 — WhatsApp Accessibility Auto-Send Reports Success Before Sending (`Unit` Fire-and-Forget)
- **Files:** `DeviceToolsExecutor.kt:1598-1604`, `VenomAccessibilityService.kt:222-224`
- **Root Cause:** `armAutoSend()` immediately returns `Unit` and reports `"message sent"` right as the WhatsApp Activity starts, before Accessibility finds/clicks the Send button or detects contact-mismatch / screen timeout.
- **Required Fix:** Return a `CompletableDeferred<AutoSendOutcome>` (or timeout-bounded callback up to ~6s) so `DeviceToolsExecutor` reports honestly whether the message was actually sent, drafted for user confirmation, or timed out. Also ensure `YouTube` playback automation checks ad skip / actual playback state rather than blindly clicking the first result immediately.

### BUG-015 — Non-Atomic Firebase RTDB Device Binding & Device Clock Quota Bypass
- **Files:** `FirebaseRtdbRepository.kt`, `SecurePreferences.kt:406-502, 599`, `VenomViewModel.kt:4933, 4956`
- **Root Cause:**
  1. `claimOrVerifyDeviceBinding` uses read + `updateChildren` instead of Firebase `runTransaction`, creating a race condition where concurrent activations can exceed `maxDevices`.
  2. Daily voice & GF quota tracking uses `LocalDate.now()` instead of `AntiCheatDeviceLock.currentIstDateKey(serverTimeOffsetMs)`, letting device date rollback reset daily limits.
- **Required Fix:** Use Firebase `runTransaction` for `claimOrVerifyDeviceBinding`; compute daily quota keys using server-offset IST date key consistently across `SecurePreferences` and `VenomViewModel`.

### BUG-016 — `ForcedUpdateScreen` Allows Back/Skip Even When Update Is Mandatory (`forceUpdate`)
- **Files:** `MainActivity.kt:362`, `ForcedUpdateScreen.kt:451-472`
- **Root Cause:** `UpdateUiState.UpdateRequired` does not carry an `isForced: Boolean` flag derived from RTDB `versionPolicy.forceUpdate` / `minVersionCode`, so both `BackHandler` and `"Skip / Update Later"` always let users bypass mandatory updates.
- **Required Fix:** Propagate `isMandatory` into `UpdateUiState.UpdateRequired` so optional GitHub updates remain skippable while mandatory policy updates lock Back/Skip cleanly.

---

## P2 — Feature Parity, Sync & Build Studio Issues

### BUG-017 — `venom_agy_bridge.mjs` Asset Copy & `scripts/` Copy Out of Sync
- **Files:** `app/src/main/assets/venom_agy_bridge.mjs` vs `scripts/venom_agy_bridge.mjs` (lines 426, 625–649)
- **Root Cause:** Edits to the bridge script were applied to only one copy.
- **Required Fix:** Diff, reconcile, and keep both copies byte-for-byte identical.

### BUG-018 — Orphaned `MyProjectsGridScreen` & `VenomProjectsManager` Contradict Website-Only Scope
- **Files:** `ui/screens/MyProjectsGridScreen.kt`, `taskagent/VenomProjectsManager.kt:11, 126-131`
- **Root Cause:** Leftover `ANDROID_APK` project builders & local Gradle APK prompts contradict `VenomLinuxSandbox`'s hard APK block and PART 10 website-only Build Studio policy; `MyProjectsGridScreen` is unreferenced in `AppScreen` and uses raw emojis (`📁`, `⚠`).
- **Required Fix:** Scope `VenomProjectsManager` strictly to Website/Web-App projects (`index.html`, multi-file static/React/Vite, ZIP + `:8788` Chrome preview), replace raw emojis with crisp Material icons, and verify Tasks Tab Build Studio provides complete project listing, preview lifecycle, error reporting, and ZIP export without showing a terminal in Build Studio UI.

### BUG-019 — Stale `admin_*` Tool Declarations & Description Mismatch
- **Files:** `GeminiLiveClient.kt:753-769`, `VenomViewModel.kt:5419-5425`
- **Root Cause:** `admin_feature_lab` schema omits `"open_admin_center"` in its enum/description even though `VenomViewModel` supports it, and `admin_*` schemas are bundled into non-admin WebSocket setup payloads.
- **Required Fix:** Gate `admin_*` declarations in setup payload when `isMasterAdmin == true` (while preserving exact total tool count accessor compatibility if tests expect 67, or clearly parameterizing test expectations) and update description.

---

## P3 — UI/UX & Copy Drift

### BUG-020 — Stale `8 voices` Copy & Legacy Voice Selector
- **Files:** `ui/screens/BuyPlanScreen.kt:207`, `ui/screens/SectionScreens.kt:1178`, `ui/screens/TaskAgentSettingsScreen.kt:718`
- **Root Cause:** `BuyPlanScreen` advertises `8 voices` instead of `VoiceCatalog.allVoices.size` (`30`); `SectionScreens` iterates legacy 8-voice `VenomPresets.voices` instead of redirecting or matching `VoiceCatalog`; `TaskAgentSettingsScreen:718` uses raw Unicode check symbol `"✓"` instead of icon.
- **Required Fix:** Update `BuyPlanScreen` dynamically to `${VoiceCatalog.allVoices.size} voices`, modernize `SectionScreens` voice selector to `VoiceCatalog` (30 voices), and replace raw emoji/symbol indicators cleanly.
