# Venom AI — Full Real-Time System Audit Report (`v1.0.353`)

Date: 2026-12-21  
Baseline: `main` @ `3dc8f32` (`v1.0.352`, `versionCode = 353`)  
Fix Branch: `fix/full-audit-critical-bugs-and-sync` (`v1.0.353`, `versionCode = 354`)  
Scope: Android repo (`com.venomai.free`), Web Admin Panel (`venom-ai-admin` read-only contract check), Live Firebase RTDB (`venom-ai-pro` read-only schema check). Locked `whatsapp/`, `whatsapp-bridge/`, and `admin-panel-whatsapp/` directories were NOT modified.

## 1. Full Audit Findings Table

| Severity | Feature / Tool / Backend | Exact Root Cause (`file:line`) | Status |
| :--- | :--- | :--- | :--- |
| **CRITICAL** | Screen Vision 4-side neon glow | `EdgeVisionOverlayController.kt:127-144` incremented `showToken` on every loop re-show (breaking `refreshGeometry()`), never checked `isAttachedToWindow` (stale view deadlock), and `AnimatedVisibility(initial = false)` (`:498-500,559-563`) could stall at `alpha=0`. | **FIXED** (`EdgeGlowStateGuard`, attached check, immediate frame-1 visibility) |
| **HIGH** | Screen Vision lifecycle & silent errors | `EdgeVisionOverlayController.kt:146,193,241-245` called `ON_RESUME` before `wm.addView()` and swallowed `Throwable` silently without logging or clearing stale refs. | **FIXED** (`attachCreate()` before `addView`, `startAndResume()` after, `Log.e` + `lastError`) |
| **HIGH** | Screen Vision manual ON vs thermal pause | `VenomViewModelVoiceAndChat.kt:3129-3160` never cleared `ThermalCoolingEngine.screenVisionThermalPaused` on manual ON, immediately killing glow/capture; loop called `syncScreenVisionGlowOverlay()` unconditionally every tick. | **FIXED** (clears thermal pause on manual ON + edge-triggered sync) |
| **HIGH** | Screen Vision manual OFF lock reset | `VenomViewModelStudiosAndTools.kt:2581` cleared `userManualOffLock = false` on Live stop, overriding explicit user OFF lock on next Live connect. | **FIXED** |
| **CRITICAL** | `run_website` tool unimplemented | Declared & routed to `executeApprovedAppTool` (`VenomViewModelVoiceAndChat.kt:1137-1168`) with no handler branch, returning `"Unknown app tool: run_website"`. | **FIXED** (real `VenomBridgeService` status/open/stop handler) |
| **CRITICAL** | `play_youtube` action validation bug | `AIToolOrchestrator.kt:243-250` rejected `play_random_hindi`, `subscribe_channel`, `subscribe`, `unsubscribe_channel`, `unsubscribe` even though declared & implemented. | **FIXED** |
| **HIGH** | `set_torch` `enabled` vs `on` mismatch | `GeminiLiveClient.kt:1679` example passed `"enabled": false` while `DeviceToolsExecutor.kt:1269` read `args["on"]` defaulting to `true` (turning torch ON). | **FIXED** (both example & alias fixed) |
| **HIGH** | Command-chain step dispatcher | `VenomViewModelVoiceAndChat.kt:3228-3239` only routed to `phaseToolRegistry`/`toolsExecutor`, failing on `AppToolRegistry` and ViewModel-routed tools. | **FIXED** (unified `executeApprovedAppTool` fallback) |
| **HIGH** | `Phase6` notification privacy leak | `Phase6CommunicationSosTools.kt:160-170` returned raw `n.title`/`n.text` without checking `n.isSensitiveRedacted`. | **FIXED** (OTP/sensitive redaction enforced) |
| **MEDIUM** | `getLiveDeclaredToolNames()` count drift | `GeminiLiveClient.kt:1547-1553` omitted `buildTaskAgentAndTerminalToolDeclarations()` (reporting 78 instead of 92). | **FIXED** (now reports all 92) |
| **HIGH** | `LiveAudioEngine` stuck 30% duck & race | `LiveAudioEngine.kt:1017-1038,881-883,1061-1080` didn't restore volume to `1.0f` on flush/clear and released `audioTrack` outside `audioTrackLock`. | **FIXED** |
| **HIGH** | Barge-in `INTERRUPTED` hang | `VenomViewModel.kt:875-878` returned early on server interrupt `<280ms` without restoring `LISTENING` state. | **FIXED** |
| **HIGH** | ViewModel singleton callback leaks | `onCleared()` (`VenomViewModel.kt:3160-3183`) didn't clear `AppInstallMonitorEngine`, `ProductivityToolsEngine`, or `VenomKeyboardBridge.onTranslateRequested`. | **FIXED** |
| **HIGH** | `VenomNotesScreen` Vault PIN bypass | `VenomNotesScreen.kt:653` opened `MANAGE_PIN` directly without verifying the current PIN before Change/Remove PIN. | **FIXED** (gated behind `UNLOCK_NOTE`) |
| **HIGH** | `AppLockEngine.setRealPin()` decoy collision | `AppLockEngine.kt:107-117` allowed setting Real PIN equal to Decoy PIN. | **FIXED** |
| **HIGH** | `SecretGirlfriend` expired-plan prompt leak | `VenomViewModelStudiosAndTools.kt:2841-2856` checked raw `planTier` instead of active `currentEntitlements()` and kept emitting prompt even when `!isProOrMax`. | **FIXED** |
| **HIGH** | `applyVenomModeConfig` voice sanitization | `VenomViewModelStudiosAndTools.kt:2189` wrote raw `config.selectedVoiceId` without `PlanEntitlementEngine.sanitizeVoiceForPlan()`. | **FIXED** |
| **HIGH** | `previewVoiceImpl` missing `featureFlags` | `VenomViewModelVoiceAndChat.kt:1727` omitted `featureFlags` and showed `"MAX plan"` instead of `"PRO or MAX plan"`. | **FIXED** |
| **CRITICAL** | RTDB `users/{uid}` schema mismatch | Admin writes nested `directPush.{id,title,message}`, `warningNotice`, `banSupportUrl`; Android only read flat `directPush*`, `warningMessage`, `supportUrl` (`FirebaseRtdbModels.kt:852-866`). | **FIXED** (dual flat+nested parsing on Android) |
| **HIGH** | RTDB `userGovListener` killed/leaked | `FirebaseRtdbRepository.kt:712` detached `userGovListener` whenever `attachLicenseListener()` ran, and `detachListeners()` (`:785`) never detached `userGovListener`. | **FIXED** |
| **MEDIUM** | Thermal init thresholds & Hinglish copy | `VenomViewModel.kt:1348` read default `40/43°C` instead of settings `38/41°C`; Hinglish strings in `VenomViewModel.kt:1467`, `VenomNotesScreen.kt:274`, `SecretGirlfriendEngine.kt:76`. | **FIXED** |
| **CRITICAL** | Live `public/whatsapp_automation.bridgeAuthToken` | Confirmed live in `venom-ai-pro`: secret auth token sits under public-read `/public` (`.read: true`). | **NEEDS MANUAL ACTION** (coordinated backend + rules move; locked `whatsapp/` untouched) |
| **CRITICAL** | `database.rules.json` `users/{uid}` & `support_tickets` | `users/{uid}` allows self-write of `planTier`/`banned`/`expiresAtMs`; no rule exists for `support_tickets` (writes fail with `PERMISSION_DENIED`). | **NEEDS MANUAL ACTION** (deploy hardened rules in `venom-ai-admin`) |
| **CRITICAL** | Admin Panel cleanup/backup whitelist | `REQUIRED_PUBLIC_ROOT_KEYS` / `ALLOWED_PUBLIC_SECTIONS` in `venom-ai-admin` omit 11 canonical Android nodes (`tool_controls`, `section_controls`, `safe_core_mode`, `voice_greetings`, `api_governance`, `runtime_policy`, `daily_streak`, `review_prompt`, `sponsor_card`, `festival_theme`, `onboarding_faq`). | **NEEDS MANUAL ACTION** (separate `venom-ai-admin` repo) |
| **HIGH** | Admin `ALL_85_TOOLS` ID mismatch | 68 of 85 Admin tool IDs don't match Android's 92 declared tools. | **NEEDS MANUAL ACTION** (sync `venomCatalog.ts`) |
| **CRITICAL** | Retired preview Live model IDs | `gemini-3.1-flash-live-preview` (retired) & `gemini-2.5-flash-native-audio-preview-12-2025` remain referenced in presets/fallbacks (`VenomModeModels.kt:42,50,58`, `VenomViewModel.kt:2355-2358`). | **NEEDS MANUAL ACTION** (verify active Live model IDs against your Google AI Studio key tier before replacing fallback chain) |
| **HIGH** | Leftover Android `TextToSpeech` outside `modes/` | Active in `CallerIdShieldEngine.kt:353-415` & `TimedActionSchedulerEngine.kt:352-376`; unused instance in `EventTriggersEngine.kt:220-290`. | **NEEDS MANUAL ACTION** (refactor to Gemini Live audio if desired) |
| **HIGH** | `AppLockEngine` `SCREEN_OFF` auto-lock | `AutoLockTimeout.SCREEN_OFF` always returns `false`; no `ACTION_SCREEN_OFF` receiver wired for AppLock. | **NEEDS MANUAL ACTION** |
| **MEDIUM** | ML Kit / Location leaks & BAL in Phase 6/7/8 | `Phase7ProductivityMediaTools.kt:285-334` lacks client close/bitmap recycle; `Phase6/7/8` call `startActivity` directly without BAL opt-in; `READ_PHONE_STATE` missing in `PermissionsSectionScreen.kt`. | **NEEDS MANUAL ACTION** |
| **MEDIUM** | Remaining minor Hinglish strings & UI gaps | `WakeWordForegroundService.kt` (17 strings), `AppLockScreen.kt` (10 strings), `VoiceMacrosScreen.kt:181`, `VenomMoodScreen.kt:352,519`; `VenomKeyboardView.kt:182-184` has 3 unused params. | **NEEDS MANUAL ACTION** |
| **PASS** | ViewModel 3-File Split Integrity | All properties, `StateFlow`s, and `by lazy` delegates strictly above `init { }` (`L1327`). Zero duplicate functions/properties. Every file strictly `<= 4,000` lines. | **VERIFIED WORKING** |
| **PASS** | Core tool registries & navigation/update | `AppToolRegistry` (8), `VenomToolRegistry` (10), `OverlayAiToolHandler` (9), `ForcedUpdateScreen`, `GitHubUpdateManager`, `NavigationBackStack`, `SectionScrollRegistry`. | **VERIFIED WORKING** |

## 2. Firebase RTDB (`venom-ai-pro`) & Admin Panel Backend Health Verdict

Read-only live CLI check (no secrets/PII printed):
- **Live & Working:** `/public/app_config` (`displayDeveloperName` populated & synced in real time), `/public/free_plan_policy` (all 12 contract fields aligned), `/public/version_policy`, `/public/feature_flags`, `/public/announcements`, `/public/companions`, `/public/maintenance`, `/public/plans`, `/public/support`, `/public/tool_controls`, `/public/tools_matrix`, `/users` (4 entries), `/licenses_public_status` (6 entries), `/admin_allowlist` (2 entries).
- **Currently Missing (`null`) Live (safe defaults active on Android):** `/public/runtime_policy`, `/public/api_governance`, `/public/voice_greetings`, `/public/onboarding_faq`, `/public/daily_streak`, `/public/review_prompt`, `/public/sponsor_card`, `/public/festival_theme`, `/support_tickets`, `/admin_records/support_tickets`.
- **Fixed on Android:** Dual flat+nested parsing for `users/{uid}` (`directPush*`, `warningNotice`/`warningMessage`, `banSupportUrl`/`supportUrl`) and keeping `userGovListener` active for licensed users (plus proper cleanup in `detachListeners()`).
- **Open Backend Action Needed (CRITICAL):** Tighten `database.rules.json` on `users/{uid}`, add `support_tickets` rule, move `bridgeAuthToken` out of `/public`, and add the 11 canonical nodes to Admin Panel's cleanup/backup whitelist before running Safe Permanent Cleanup.

## 3. Unit Tests Added/Updated
- Added `app/src/test/java/com/venomai/free/overlay/EdgeVisionOverlayGuardTest.kt` (edge-triggered show/hide, `isAttachedToWindow` reuse guard, `showToken` stability).
- Added `app/src/test/java/com/venomai/free/data/remote/FirebaseRtdbGovernanceTest.kt` (dual nested/flat `users/{uid}` parsing).
- Updated `app/src/test/java/com/venomai/free/AllToolsBaselineRegistryTest.kt` comments (`92` / `34`).
