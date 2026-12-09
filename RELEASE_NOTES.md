## v1.0.112 (Build 113) — Complete Audit Fixes: Voice Echo Guard, Quota Fallback, Dark Mode Contrast & Ultra Battery Saver
- **Gemini Live Voice, Anti-Echo & Fast Turn Fixes (`LiveAudioEngine.kt`, `SpeechConfidenceFilter.kt`, `VoiceGateStateMachine.kt`, `VenomViewModel.kt`):**
  - Buffered echo-tail break frames (`echoTailPreBuffer`) in `LiveAudioEngine.kt` so back-and-forth replies immediately after AI finishes speaking never clip opening syllables.
  - Upgraded Self-Echo Transcript Guard to punctuation-normalized `SpeechConfidenceFilter.isLikelySelfEcho(...)` anchored to actual `AudioTrack` speaker playback time (`lastAudioPlaybackTimestampMs()` + `isActivelyPlayingAudio()`), eliminating duplicate AI repeats on loudspeaker.
  - Removed unused `listeningUnvoicedGap` field in `VoiceGateStateMachine.kt`.
- **Gemini API Quota, Redaction & Fallback Hardening (`GeminiLiveClient.kt`, `GeminiChatClient.kt`, `VenomViewModel.kt`, `ChatScreen.kt`):**
  - Added `GeminiLiveClient.sanitizeErrorText()` to redact raw API keys and `?key=...` query strings in all WebSocket/REST failure messages, and preserved real `1008` server error reasons instead of masking them.
  - Hardened Live fallback (`resolveNextLiveFallbackModel` + per-session `triedLiveFallbackModels`) so starting on any model cleanly falls back across `gemini-2.5-flash-native-audio-preview-12-2025` ↔ `gemini-3.1-flash-live-preview` (with `googleSearch` disabled) without retry loops, and reset `activeLiveModelId` cleanly on stop/terminal error.
  - Expanded Chat REST fallback (`GeminiChatClient.shouldRetryWithFallbackModel`) to handle `RESOURCE_EXHAUSTED`, `503`/`overloaded`, `404`/`not supported` while immediately stopping on `401`/`403` auth errors.
  - Fixed `ChatScreen.kt` header fallback indicator color check when Live is in `ERROR` state and updated `onSetupComplete` logs/notification to show the actual active/fallback model.
- **Dark Mode Contrast, Ultra Battery Saver & Phase 1 Tool Polish (`Theme.kt`, `ClayComponents.kt`, `VenomOrb.kt`, `HomeScreen.kt`, `Phase1UtilityToolsExecutor.kt`, `PermissionsSectionScreen.kt`):**
  - Made `VenomColors`, `ClayColors`, `ClayDrawable`, and `ClayPastelBackground` reactive to `VenomAiTheme(darkMode)` (`LocalVenomDarkMode`) so Dark Mode renders crisp high-contrast dark clay surfaces and readable text across all 22 screens while preserving exact Light Mode Claymorphism.
  - Wired `UltraBatterySaverConfig.capOrbFps` and `pauseParticles` directly into `VenomOrb` (`lowPowerMode` quantized animation + `pauseParticles` blur-shadow skip).
  - Upgraded `Phase1UtilityToolsExecutor.executeLockOrientation` to `DisplayManager` (eliminating deprecated `defaultDisplay` warning) with BAL-safe settings launch, updated `VenomViewModel` battery receiver to `ContextCompat.registerReceiver(..., RECEIVER_NOT_EXPORTED)`, and synced `PermissionsSectionScreen.kt` descriptions for all 10 Phase 1 tools.
- **Unit Tests Added:** Expanded `SpeechConfidenceFilterTest.kt` (+1 Self-Echo test) and added `QuotaFallbackAndRedactionTest.kt` (4 tests).

## v1.0.111 (Build 112) — Real-Time Active Model & Fallback Indicator + Multi-Stage Live Fallback
- **Active Model & Fallback Visibility (`HomeScreen.kt`, `ChatScreen.kt`, `VenomModels.kt`, `GeminiChatClient.kt`, `VenomViewModel.kt`):**
  - Added real-time `activeLiveModelId`, `isUsingFallbackLiveModel`, `activeChatModelId`, and `isUsingFallbackChatModel` indicators on `HomeScreen` and `ChatScreen` header so you can see the exact active Live or Chat model and whether a `(Fallback)` model is running.
  - Expanded Live fallback chain (`gemini-2.5-flash-native-audio-preview-12-2025` → `gemini-3.1-flash-live-preview` without `googleSearch`) alongside Text Chat fallback (`gemini-2.5-flash` → `gemini-2.5-flash-lite` → `gemini-2.0-flash`).

## v1.0.110 (Build 111) — Anti-Double-Voice Echo Guard + Fast Mic Pickup & Anti-Cutoff
- **Anti-Double-Voice Repeat (`LiveAudioEngine.kt`, `VenomViewModel.kt`):**
  - Restored safe post-playback echo tail (`720ms` under Echo Guard / `420ms` normal) requiring `2` voiced speech frames (`0.54f` confidence) to break, preventing AI's own `AudioTrack` speaker tail from leaking back to Gemini Live and causing duplicate spoken replies.
  - Added a `2.2s` Self-Echo Transcript Guard in `VenomViewModel.onInputTranscription` to silently drop any incoming transcript overlapping `>= 60%` with AI's just-spoken words.

## v1.0.109 (Build 110) — Fast Mic Pickup, Smooth Live Turns & Anti-Cutoff Tuning
- **Faster Mic Pickup (`AdvancedVoiceActivityDetector.kt`, `LiveAudioEngine.kt`):**
  - Tuned `listeningConfidenceThreshold` (`0.48f → 0.36f`), `listeningMinConsecutiveFrames` (`3 → 2` / 80ms), `minListeningRms` (`0.024f → 0.015f`), `listeningHangoverFrames` (`10 → 15` / 600ms), and relaxed idle `isSpeechEnergy` (no unvoiced-consonant drop) so soft/initial words trigger immediately.
- **Smoother Back-and-Forth & Zero AI Self-Cutoff (`LiveAudioEngine.kt`, `GeminiLiveClient.kt`):**
  - Shortened post-playback echo tail (`1050ms → 460ms` / `780ms → 320ms`) and allowed 1-frame clear speech tail break so replies right after AI finishes are not swallowed.
  - Hardened `shouldConfirmBargeInFrame` (`minConf = 0.64f`, `1.15x` RMS floor under Echo Guard) and raised `silenceDurationMs` floor to `320ms` so AI's voice does not get cut off mid-sentence.

## v1.0.108 (Build 109) — Fix Gemini API Quota Errors Across Free-Tier Keys
- **Root Cause Fix (`GeminiChatClient.kt`, `GeminiLiveClient.kt`, `VenomViewModel.kt`):**
  - Removed forced `googleSearch` grounding from default Text Chat (`GeminiChatClient.kt` now uses `buildFunctionDeclarationsOnlyJsonArray()`) and added automatic fallback across `gemini-2.5-flash` → `gemini-2.5-flash-lite` → `gemini-2.0-flash` + real JSON `error.message` parsing.
  - Added automatic 1-time Live fallback in `VenomViewModel.kt` (`googleSearch` disabled + `gemini-2.5-flash-native-audio-preview-12-2025`) when a Free-tier API key hits `quota`/`429`/`1008` on `gemini-3.8-live` or `googleSearch`, and stopped repeated auto-retry loops on hard quota errors.

## v1.0.107 (Build 108) — Phase 1: 10 System & Utility Tools + Ultra Battery Saver + Transcript Search
- **10 New Phase 1 Gemini Live Utility Tools (`Phase1UtilityToolsExecutor.kt`, `GeminiLiveClient.kt`, `VenomAccessibilityService.kt`):**
  - `screenshot_capture_tool` (Accessibility `GLOBAL_ACTION_TAKE_SCREENSHOT` + Settings fallback)
  - `battery_saver_mode_tool` (`PowerManager.isPowerSaveMode` + `ACTION_BATTERY_SAVER_SETTINGS`)
  - `dark_mode_tool` (immediate app Dark/Light toggle via `VenomAiTheme` + `SecurePreferences`, plus `ACTION_DISPLAY_SETTINGS` option)
  - `mute_on_off_tool` (DND-checked `RINGER_MODE_SILENT`/`NORMAL` + saved/restored media volume)
  - `lock_screen_tool` (`GLOBAL_ACTION_LOCK_SCREEN` + honest OS unlock explanation & `ACTION_SECURITY_SETTINGS`)
  - `reading_mode_tool` (in-app Eye-Comfort warm amber filter overlay + `ACTION_NIGHT_DISPLAY_SETTINGS` option)
  - `vibrate_mode_tool` (DND-checked `RINGER_MODE_VIBRATE`/`NORMAL`)
  - `ultra_battery_saver_mode_tool` (ON/OFF + `5%–50%` threshold)
  - `lock_orientation_mode_tool` (`WRITE_SETTINGS` `ACCELEROMETER_ROTATION` + `USER_ROTATION`)
  - `web_search_tool` + Gemini Live native `googleSearch` grounding (FREE for all plans) with `"Searched: <query>"` pill + clickable source chips in `ChatScreen.kt`.
- **Ultra Battery Saver Screen & Live Battery Monitor (`UltraBatterySaverScreen.kt`, `VenomViewModel.kt`, `MenuHubScreen.kt`):**
  - Added dedicated `UltraBatterySaverScreen` (`10%`, `15%`, `20%`, `30%` presets + custom `5%–50%` input + FPS/particles/voice/charger toggles) and `ACTION_BATTERY_CHANGED` monitor that auto-enables Ultra Saver and alerts the user to plug in the charger.

## v1.0.106 (Build 107) — Announcement Upgrade Part 3/3 (Analytics & Security Rules)
- **Deduplicated Announcement Analytics (`AnnouncementAnalyticsTracker.kt`, `VenomViewModel.kt`, `HomeScreen.kt`, `MainActivity.kt`, `app/build.gradle.kts`):**
  - Added silent Firebase Anonymous Auth (`com.google.firebase:firebase-auth`, Spark Free tier) so each device writes at most once per `(announcementId, event)` under `/announcement_analytics/<annId>/<uid>` for `deliveredAtMs`, `viewedAtMs`, and `dismissedAtMs`.
  - Updated `AnnouncementEvaluatorTest.kt` (8 JUnit tests) verifying analytics deduplication and blank-ID safety.

## v1.0.105 (Build 106) — Warm App Re-Open Support for Announcement Toggle
- **App Re-Open Trigger (`MainActivity.kt`, `VenomViewModel.kt`):**
  - Added foreground re-open detection (`onStop` / `onStart` ignoring configuration changes) calling `VenomViewModel.onAppReopenedFromBackground()` so `every_open` announcements reappear whenever the user closes/minimizes and re-opens the app (not only on cold start).
- **Admin Toggle Compatibility (`FirebaseRtdbModels.kt`, `AnnouncementEvaluator.kt`, `AnnouncementEvaluatorTest.kt`):**
  - Added optional `reshowOnEveryOpen: Boolean = false` field alongside `dismissPolicy = "every_open"`, ensuring Admin Panel toggle control overrides persisted `once` state cleanly.

## v1.0.104 (Build 105) — Announcement Upgrade Part 1/3 (User App Full-Screen Popup)
- **Full-Screen Announcement Popup (`AnnouncementPopupModal.kt`, `HomeScreen.kt`):**
  - Replaced the small top Home banner with a full-screen animated popup overlay featuring a rounded card, `X` close button, Android `BackHandler` dismissal, Dark/Light theme support, scrollable long message text, type-styled accent & badge (`general`, `important`, `warning`, `update`), aspect-ratio-preserving optional `https://` image loading (graceful text-only fallback on blank/invalid/failed URL), and `https://`-only action button (`actionLabel` / `actionUrl`).
- **Backwards-Compatible RTDB Fields, Server Time & Dismiss Policies (`FirebaseRtdbModels.kt`, `FirebaseRtdbRepository.kt`, `AnnouncementEvaluator.kt`, `SecurePreferences.kt`, `VenomModels.kt`, `VenomViewModel.kt`):**
  - Added optional fields (`imageUrl`, `type`, `priority`, `actionLabel`, `audience`, `startAt`, `endAt`, `dismissPolicy`, `reshowVersion`) while preserving full backwards compatibility with legacy RTDB announcement records.
  - Added `.info/serverTimeOffset` listener (`serverTimeOffsetMs`) for accurate `startAt`/`endAt` scheduling and `daily` resets independent of the device clock.
  - Implemented `once` (default, persisted), `every_open` (session-scoped), `daily` (server-date persisted), and `reshowVersion` overrides, plus `priority`-ordered single-popup queue and Free/Paid `audience` filtering.
  - Added `AnnouncementEvaluatorTest.kt` (6 JUnit tests).

## v1.0.103 (Build 104) — Real-Time App & Developer Identity Override Sync
- **Real-Time Identity Override (`VenomModels.kt`, `HomeScreen.kt`, `SectionScreens.kt`, `MainActivity.kt`, `SystemPromptEngine.kt`, `GeminiLiveClient.kt`, `VenomViewModel.kt`):**
  - Connected `/public/app_config/displayAppName` and `/public/app_config/displayDeveloperName` from Admin Panel directly to `HomeScreen`, `Settings`, `About`, AI Chat, and Gemini Live `systemInstruction`.
  - Included `snapshot.appConfig` in `policySig` so Admin changes to App Name or Developer Name update UI screens and active Gemini Live sessions in real time.

## v1.0.102 (Build 103) — Real-Time Admin Lock / Greeting Message Sync
- **Real-Time Admin Lock Message (`CustomerLicenseModels.kt`, `AIToolOrchestrator.kt`, `VenomViewModel.kt`, `PlansTab.tsx`):**
  - Enforced speaking the exact Admin-configured `/public/free_plan_policy/lockMessage` when any locked tool is requested on the Free plan (never hardcoded), and included `supportLinks` in `policySig` so real-time Admin Panel edits sync immediately to active Gemini Live sessions.

## v1.0.101 (Build 102) — Real-Time Invalid/Deleted License Key Deactivation
- **Real-Time Key Deletion & Deactivation (`CustomerLicenseModels.kt`, `VenomViewModel.kt`):**
  - When an active customer license or Admin Super Key is deleted from Admin Panel (`/licenses_public_status/<keyId>` becomes `null`), `LicenseEvaluator.evaluate()` and `attachActiveLicenseListener()` now immediately clear the stored key, revert the app to `FREE` (`LicenseStatus.INVALID`), strip paid entitlements, detach the listener, and show real-time error feedback (`errorBanner` + `snackbarMessage`).

## v1.0.100 (Build 101) — Strict 1-Device / N-Device License Binding Enforcement
- **Server-Enforced Device Binding (`FirebaseRtdbPaths.kt`, `FirebaseRtdbRepository.kt`, `VenomViewModel.kt`, `database.rules.json`):**
  - Enforced `maxDevices` (`1` device default, or exact `N` devices chosen in Admin Panel) via `/license_device_bindings/<keyId>/devices/<deviceId>` + `activeCount` atomic slot claiming and server-side RTDB validation rules.
  - Prevents activating the same customer license key on more than `maxDevices` phones, while allowing the same device to re-verify seamlessly and freeing slots when Admin approves a Device Transfer or deletes the key.

## v1.0.99 (Build 100) — Website Preview, Localhost HTTP Server & Voice Run Upgrade
- **In-App WebView & Top Toolbar Controls (`BuildStudioWebsiteBuilderScreen.kt`):**
  - Fixed WebView CSS/JS rendering, responsive viewport, `WebChromeClient` JS execution, `MIXED_CONTENT_COMPATIBILITY_MODE`, and recomposition reload bugs; loads directly from `http://127.0.0.1:PORT` when localhost server is active.
  - Added prominent top-toolbar **Run**, **Preview**, **Refresh**, **Stop**, and **Open in Chrome** controls plus **Auto Run Website** ON/OFF toggle (also in Studio Settings).
- **Gemini Live `run_website` Tool & Auto-Run Behavior (`GeminiLiveClient.kt`, `AIToolOrchestrator.kt`, `VenomViewModel.kt`, `SecurePreferences.kt`):**
  - Added `run_website` (`start`, `stop`, `refresh`, `open_chrome`, `status`) voice tool, persisted `autoRunWebsite` setting, and automatic localhost launch or `"Your website is ready. Would you like me to run it?"` confirmation flow.

## v1.0.98 (Build 99) — Favorite Contacts Module (Manual UI + Gemini Live Voice + Custom AI Rules)
- **Dedicated Favorite Contacts & Settings Screens (`FavoriteContactsScreen.kt`, `MenuHubScreen.kt`, `MainActivity.kt`):**
  - Added dedicated **Favorite Contacts** screen with search, relationship/VIP filters, **Phone Contacts Picker** (`PickContact`), manual add/edit/delete, contact details view, and official Android Call / WhatsApp Chat / SMS intents.
  - Added dedicated **Favorite Contacts Settings** screen with functional ON/OFF toggles (`Module`, `AI Context Sync`, `Voice Commands`, `Confirm Call`, `Confirm WhatsApp`, `Action Notifications`), Default Country Code, Preferred Channel, and minimum necessary permission status/controls (`READ_CONTACTS`, `CALL_PHONE`).
- **Encrypted Local Storage & AI Integration (`FavoriteContactsRepository.kt`, `DeviceToolsExecutor.kt`, `GeminiLiveClient.kt`, `VenomViewModel.kt`):**
  - Stored contacts, nicknames, relationships, custom labels, and per-contact AI instructions/rules in `EncryptedSharedPreferences` with duplicate/invalid-number/missing-WhatsApp handling.
  - Added `manage_favorite_contacts` Gemini Live tool (`add`, `update`, `delete`, `list`, `search`) and upgraded `call_contact` / `send_whatsapp_message` / `search_contact` to resolve Favorite Contacts by name/nickname/relationship first, enforce rules, and ask clarification on multiple matches.

## v1.0.97 (Build 98) — Gemini Live Background Noise Suppression, Multi-Frame VAD & Speech Confidence Filter
- **Multi-Frame Idle Speech Onset & Noise-Safe Gain (`VoiceGateStateMachine.kt`, `AdvancedVoiceActivityDetector.kt`, `LiveAudioEngine.kt`):**
  - Added 3-frame (`120ms`) sustained speech onset confirmation (`listeningOnsetFrames = 3`) in idle listening mode so brief TV/traffic/distant-conversation noise bursts never open the mic gate or dump pre-buffer noise.
  - Raised `listeningConfidenceThreshold` to `0.48f`, tightened `isSpeechEnergy` with `speechConfidence >= 0.36f` & `voicingScore >= 0.28f`, moved soft mic gain boost (`1.24f`) strictly after `VoiceGateStateMachine` acceptance, and required 2 consecutive frames to break echo tail.
- **Speech Confidence & Anti-Hallucination Filter (`SpeechConfidenceFilter.kt`, `VenomViewModel.kt`, `GeminiLiveClient.kt`, `VenomModels.kt`):**
  - Filtered false noise hallucinations (`"Hello"`, `"Aló"`, `"¿Cómo?"`, `"[Music]"`, isolated greetings/fillers without local VAD speech confirmation) so they never pollute transcripts, trigger AI responses, or execute tools.
  - Synchronized `lastLocalSpeechConfirmedAtMs` & `recentPeakSpeechConfidence` with mic mute state, blocked tool calls without confirmed user speech, defaulted `highSpeechSensitivity` to `false` (`START_SENSITIVITY_LOW`), and added Live prompt rule #16.

## v1.0.96 (Build 97) — `isBargeInEnabled` State Variable & Visual Indicator Toggle
- **Barge-In Visual Indicator State (`VenomModels.kt`, `VenomViewModel.kt`, `HomeScreen.kt`, `InterruptBargeInScreen.kt`):**
  - Added `isBargeInEnabled: Boolean` to `VenomUiState` synced with `VenomSettings.bargeInEnabled`, plus `toggleBargeIn()` / `toggleBargeInEnabled(Boolean)` in `VenomViewModel` controlling the visibility of the `• Barge-In` live indicator on `HomeScreen`.

## v1.0.95 (Build 96) — YouTube Voice Integration Timeout & Playback Control Fix
- **Root-Cause Timeout Fix (`AIToolOrchestrator.kt`, `DeviceToolsExecutor.kt`):**
  - Fixed `play_youtube` timing out at `12_000ms` while `executePlayYouTube` waited up to `15_500ms`: added dedicated `YOUTUBE_TIMEOUT_MS = 28_000L` and separate stage timeouts (Search Launch `4s`, Accessibility Video Selection `14.5s`, Playback Audio Verification `3.5s`).
- **Playback Verification & Anti-False-Success (`VenomAccessibilityService.kt`, `DeviceToolsExecutor.kt`, `GeminiLiveClient.kt`):**
  - Verified `performAction(ACTION_CLICK)` return status before completing selection, added 3.5s `AudioManager.isMusicActive` polling (`playing:` vs `buffering:` vs honest error), and deduplicated repeated `play_youtube` triggers within `3.5s`.
- **Follow-Up Voice Playback Controls (`pause`, `resume`, `next`, `previous`, `stop`):**
  - Added `action` support to `play_youtube` dispatching real `AudioManager` media key events + `VenomAccessibilityService.performYouTubePlayerAction(...)` while preserving the exact `29` declared Gemini Live tools.

## v1.0.94 (Build 95) — Animated Navigation Drawer, 13 Dedicated Studio Screens & Timeout Fixes
- **Hamburger Menu & Animated Navigation Drawer (`BuildStudioScreen.kt`, `BuildStudioDrawerViews.kt`):**
  - Added a Material 3 `ModalNavigationDrawer` + `AnimatedContent` with dedicated functional screens: **AI Chat**, **AI Config**, **Projects**, **Website Builder**, **Android Builder**, **Coding Workspace** (active project IDE + incremental auto-checkpoint save), **File Manager**, **Terminal** (real `ProcessBuilder` command & Python execution), **Live Execution**, **Live Summary** (with Localhost `127.0.0.1:PORT` controls), **History**, **Downloads**, and **Settings** (Web AI, Android AI, Dark/Light/System Theme, Feature ON/OFF toggles).
- **Provider Timeout Fixes (`BuildStudioProviderClient.kt`):**
  - Increased coding provider HTTP timeouts (`connect=25s`, `read=150s`, `write=45s`, `call=180s`) with `retryOnConnectionFailure(true)` to prevent timeouts during large website/code generation.

## v1.0.93 (Build 94) — Full Chat-to-Workspace & Auto-Project Connection
- **Build Studio Chat & Main Chat Coding Bridge (`BuildStudioChatEngine.kt`, `VenomViewModel.kt`):**
  - Connected both Build Studio Chat and Main Chat (`sendStandaloneChatText`) directly to `BuildStudioProjectRepository`: AI always receives the full list of existing Build Studio projects (`allProjects`), can auto-create new projects (`projectAction: create_project`), write & incrementally edit files inside existing projects by name, and bind the created/updated project as the active workspace immediately.

## v1.0.92 (Build 93) — Dedicated Interrupt & Barge-In Control Section + Self-Interrupt Fix
- **Dedicated Interrupt & Barge-In Section (`InterruptBargeInScreen.kt`, `MenuHubScreen.kt`):**
  - Added a dedicated Command Module for **Voice Barge-In ON/OFF**, **Anti-Self-Interrupt Echo Guard ON/OFF**, **Speak-to-Interrupt Sensitivity** (`Strict (Anti-Echo)` / `Balanced` / `Instant`), **Re-Interrupt Cooldown** (`500ms` / `850ms` / `1200ms`), **Live Interrupt Telemetry** (Hardware AEC status, Confirmed Barge-Ins, Blocked False Echo Self-Interrupts, Last Interrupt Reason), and **Interrupt AI Now** / **Reset Counters** buttons.
- **Self-Interrupt Bug Fix (`LiveAudioEngine.kt`, `VenomViewModel.kt`, `SecurePreferences.kt`):**
  - Fixed speaker echo & tail bleed from falsely triggering `onInterrupted` / `onUserBargeIn` by expanding loudspeaker active/echo-tail windows when Anti-Self-Interrupt Echo Guard is active, enforcing strict voiced confidence & RMS-to-noise-floor gating (`shouldConfirmBargeInFrame` / `shouldBreakEchoTail`), and suppressing server VAD echoes when Barge-In is turned OFF.

## v1.0.91 (Build 92) — Voice-Controlled Autonomous Build Studio, Localhost Server & Native Notifications
- **Real Localhost HTTP Server (`LocalWebsiteServer.kt`):**
  - Serves generated single-file `index.html` and workspace assets from `127.0.0.1:<free_port>` inside the app-managed local workspace, with Start / Restart / Stop controls and direct Android Chrome launch (`http://127.0.0.1:PORT`).
- **Voice Completion Announcement & Ask-Before-Running (`BuildStudioProjectIntelligence.kt`, `VenomViewModel.kt`):**
  - Deduplicated completion & error announcements via Gemini Live (`"Your website has been successfully created."` + `"Your website is ready. Would you like me to run it on localhost?"`), recognizing `"Yes, run it."`, `"Haan, run kar do."`, and `"Open website in Chrome."` to launch Chrome on `127.0.0.1:PORT`.
- **Native Android Notifications (`NotificationManagerCompat` + `PendingIntent`):**
  - Tapping a Build Studio completion or error notification opens the exact project or execution screen (`MainActivity.onNewIntent` / `onCreate`) with zero Firebase Push/FCM dependency.
- **Real-Time Execution Dashboard (`BuildStudioScreen.kt`):**
  - Added animated `LinearProgressIndicator` timeline, real **Stop** cancellation button, and auto-updating **Live Summary** & Localhost server controls dialog.

## v1.0.90 (Build 91) — Venom Build Studio Persistent Workspace & Incremental File Editing
- **Persistent Workspace & Incremental AI Operations (`WorkspacePatchAndCommandEngine.kt`, `BuildStudioProjectRepository.kt`, `BuildStudioChatEngine.kt`):**
  - Added Claude-style persistent project workspace binding across multi-turn chat requests (`WS: Project (vN)` selector), incremental `create`/`edit`/`patch`/`rename`/`delete` operations that leave untouched files intact, automatic pre-edit checkpoint backups, integrity validation (`.json`/`.html`/ZIP), and automatic rollback on failure.
- **ZIP Upload / Extraction & Updated ZIP Export:**
  - Added safe ZIP import (`importZipArchiveAsProject`, blocking zip-slip `..` paths) directly from Build Studio Chat and verified updated ZIP export (`exportProjectAsVerifiedZip`) after incremental edits.
- **Sandboxed Command & Python Execution (`ProcessBuilder`):**
  - Integrated real workspace-scoped `sh` / `python3` command execution inside Chat & the `Run Cmd/Py` modal, capturing real `stdout`, `stderr`, `exitCode`, and duration (never simulated).

## v1.0.89 (Build 90) — Venom Build Studio Advanced Workspace Upgrade
- **Upgraded AI Chat & Task Execution Engine (`BuildStudioChatEngine.kt`, `BuildStudioTaskEngine.kt`, `StudioConversationRepository`):**
  - Added multi-turn conversation history + active project file context injection, non-generic senior engineering system prompt, real execution stage telemetry (`Understand Request` -> `Plan Execution` -> `Verify Output`), Stop Generation, Regenerate, Continue, Edit & Resubmit, persisted Sessions (Search / New / Rename / Delete), and persisted Task Queue (`Pending`/`Planning`/`Running`/`Paused`/`Completed`/`Failed`/`Cancelled`) with duplicate-retry protection.
- **File Generation & Preview Studios (`BuildStudioFileStudios.kt`):**
  - **Markdown Studio:** Genuine `.md` editing & rendering with Source / Split / Preview / Full-Screen modes, headings, tables, checklists, blockquotes, links, syntax-highlighted code blocks with Copy Code, formatting toolbar, Find & Replace, Undo/Redo, Auto-Save, Download, SAF, and Share.
  - **PDF Studio:** Multi-page `%PDF-1.4` builder & validator (`PurePdfDocumentBuilder.buildMultiPagePdf`), Android `PdfRenderer` page preview with Prev/Next navigation, Zoom controls, page count, and Download/SAF/Share.
  - **TXT & Code Studio + ZIP Studio:** Search & Find/Replace editor for `.txt`/`.html`/`.css`/`.js`/`.json`/`.xml`/`.kt`, plus `ZipArchiveInspector` showing ZIP entry paths, file sizes, count, and integrity validation.
- **Redesigned Build Studio UI, Project Explorer & Settings (`BuildStudioScreen.kt`, `BuildStudioProjectsScreen.kt`):**
  - Fixed responsive bottom composer layout (using `FlowRow` + `imePadding` so no toolbar button is clipped), added Generated Files management (`Open Studio`, `Download`, `Save Folder`, `Share`, `Rename`, `Delete`), `+ New Project` + interactive **Project File Explorer** (search, create, edit with auto-backup, rename, delete files), and organized **Build Studio Settings** modal.

## v1.0.88 (Build 89) — Venom AI Build Studio (Chat UI + Parts 7–9/10: Voice & Intelligence, Deployment Assistant, Backup & Restore)
- **Dedicated Build Studio Chat UI & Multi-Section Navigation (`BuildStudioScreen.kt`, `BuildStudioChatEngine.kt`):**
  - Replaced the plain card hub with a dedicated Material 3 Studio Chat workspace featuring quick top navigation tabs (**Chat**, **AI Config**, **Projects**, **Website**, **Android ZIP**, **Deploy**, **Backup & Restore**), Web/Android pipeline switch, active coding provider status, task execution status badges, and real multi-format file generation (`.pdf` via pure `%PDF-1.4` builder, `.zip`, `.md`, `.txt`, `.html`, `.json`, `.kt`) with Download, SAF, and Share actions.
- **Part 7 — Gemini Live Voice & Project Intelligence (`BuildStudioProjectIntelligence.kt`, `BuildStudioProjectsScreen.kt`, `VenomViewModel.kt`):**
  - Voice commands in Gemini Live detect project status inspection, website create/edit, and Android ZIP generation, inspect real local project files, execute builds strictly via Part 2 coding providers (never using Gemini Live voice keys), enforce Paid access rules, and provide Project Intelligence edit/clear UI.
- **Part 8 — Website Deployment Assistant (`WebsiteDeploymentAssistant.kt`, `BuildStudioDeployScreen.kt`):**
  - Project-aware Mobile & Desktop guides for **Firebase Hosting**, **GitHub Pages**, **Netlify**, and **Cloudflare Pages**, including a compulsory step-by-step **Mobile + Termux Firebase Hosting** guide, official free/paid quota disclosures, My Projects hosting metadata saving, and real OkHttp HTTP 200 live URL verification.
- **Part 9 — Encrypted Backup & Restore Center (Paid Only) (`BuildStudioBackupManager.kt`, `BuildStudioBackupScreen.kt`, `PlanEntitlementEngine.kt`, `SystemPromptEngine.kt`):**
  - Added AES-256-GCM + PBKDF2 password-encrypted complete & selective backups/exports (Settings/Customization, Memories, Transcripts, keyless AI Provider configs, Website & Android projects + versions — never exporting API keys unencrypted), Restore Preview, SHA-256 & schema validation, backup history, scheduled preference (`Manual`/`Daily`/`Weekly`), pre-restore automatic rollback, and full `[6D]` Plan Entitlements Matrix awareness in AI assistant prompts.

## v1.0.87 (Build 88) — Venom AI Build Studio (Parts 3–6/10: Storage, Website Builder, AI Patch Editor & Android ZIP Builder)
- **Part 3 — Local Storage, My Projects & Permissions (`BuildStudioProjectRepository.kt`, `BuildStudioStoragePermissions.kt`, `BuildStudioProjectsScreen.kt`, `PermissionsSectionScreen.kt`, `AndroidManifest.xml`):**
  - Added atomic project/version index storage, search/sort/filter/favorites/folders/tags, storage usage stats, rename/duplicate/delete with overwrite & delete confirmations, SAF + Downloads + Share exports, `MANAGE_EXTERNAL_STORAGE` (All Files Access) + Android <= 10 storage permissions with graceful SAF/internal fallback.
- **Part 4 — Website Generation & Preview (Paid Only) (`WebsiteGeneratorEngine.kt`, `BuildStudioWebsiteBuilderScreen.kt`):**
  - Single-file `index.html` generation via Part 2 AI pipeline, background build + notification + Cancel/Retry + real stage monitoring, secure `WebView` Mobile/Desktop/Full-screen preview, **Open in Chrome**, and HTML export/share.
- **Part 5 — AI Website Editing & Version History (`WebsitePatchEngine.kt`, `BuildStudioWebsiteBuilderScreen.kt`):**
  - Targeted `<<<SEARCH ... === ... >>>` patch editing (never blindly regenerating the whole site), Visual Element Selection, Before/After Line Diff Viewer, Undo/Redo, Version History & Restore, plus automatic pre-edit backup and rollback on failure.
- **Part 6 — Android App ZIP Builder (Paid Only) (`AndroidZipGenerator.kt`, `BuildStudioAndroidBuilderScreen.kt`):**
  - Generates Kotlin + Jetpack Compose + Material 3 + Gradle Kotlin DSL ZIPs bundling verified official Gradle 8.9 `gradle-wrapper.jar` (`assets/buildstudio/gradle-wrapper.jar`), `AGENTS.md`, `BUILD_INSTRUCTIONS.md`, tests, ZIP integrity + SHA-256 verification, Download/SAF/Share ZIP, and honest **Unverified** status badge.

## v1.0.86 (Build 87) — Venom AI Build Studio (Part 2/10: AI Providers & Fallback)
- **Independent Website & Android Provider Pipelines (`BuildStudioProviderModels.kt`, `BuildStudioAiProvidersScreen.kt`):**
  - Configured **Gemini**, **OpenRouter**, **Groq**, **NVIDIA NIM**, and **Custom Provider** (custom endpoint, auth mode, headers, manual model ID, optional model alias) completely separately for Website Builder vs Android App Builder.
- **Real Network Fetch, Test & Inference (`BuildStudioProviderClient.kt`, `BuildStudioFallbackExecutor.kt`, `SecurePreferences.kt`):**
  - Implemented real HTTP `/models` fetch + selection + Apply, real connection health tests, real coding inference tests, same-provider retries on temporary HTTP/network failures, priority-ordered fallback ON/OFF, optional user switch confirmation dialog, and per-project provider override support.
- **Strict Gemini Live Key Isolation & Security (`SecurePreferences.kt`, `AIResponseValidator.kt`):**
  - Coding keys are encrypted in isolated `EncryptedSharedPreferences` slots and NEVER fall back to or reuse Gemini Live voice `KEY_API_KEY`; all log sanitization scrubs Build Studio keys.

## v1.0.85 (Build 86) — Venom AI Build Studio (Part 1/10: Shell, Themes & Paid Access)
- **Build Studio Menu Section & Responsive Shell (`BuildStudioScreen.kt`, `MenuHubScreen.kt`, `VenomViewModel.kt`, `MainActivity.kt`):**
  - Added dedicated **Build Studio** section to Command Modules with smooth animations, responsive compact/tablet layouts, real workspace readiness telemetry, and persisted theme preferences (without exposing unbuilt Part 2–10 controls).
- **Material 3 Dark, Light & System Themes (`Theme.kt`, `VenomModels.kt`, `SecurePreferences.kt`):**
  - Added `BuildStudioThemeMode` (`SYSTEM`, `LIGHT`, `DARK`) and `VenomBuildStudioTheme` with animated palette transitions and adaptive status/navigation bar appearance.
- **Authoritative Paid Access Gates (`PlanEntitlementEngine.kt`, `BuildStudioModels.kt`):**
  - Locked **Website Builder** and **Android ZIP Builder** for Free, expired/revoked/suspended, and Restricted Trial plans while unlocking all eligible paid plans (`PRO`, `MAX`, `AdminUnlimited`).
- **Docs & Tests (`AGENTS.md`, `PlanEntitlementEngineTest.kt`, `BuildStudioAccessTest.kt`):**
  - Reconciled outdated `AGENTS.md` counts with current source code and added unit tests covering free/paid Build Studio access and theme mode resolution.

## v1.0.84 (Build 85) — Persona Studio (Tool 6), Girlfriend Mode (Tool 7) & Explicit-Only Self-Intro Fixes
- **No Unsolicited Self-Introduction (`SystemPromptEngine.kt`, `GirlfriendModeConfig.kt`):**
  - Removed always-introduce phrasing on casual greetings; Venom AI and Girlfriend Mode now respond naturally to `"hello"`, `"hi"`, `"hey"`, or session reconnects and ONLY introduce themselves when explicitly asked who they are or what their name is.
- **Tool 6 `manage_persona_studio` Fixes (`AppToolRegistry.kt`, `VenomViewModel.kt`, `SystemPromptEngine.kt`, `GeminiChatClient.kt`):**
  - Moved active Persona Studio instructions into a dedicated `[2A. ACTIVE PERSONA STUDIO]` prompt section and added live `systemInstructionProvider` refresh in `GeminiChatClient.sendMessage()` so AI Chat tool turns immediately answer using the newly switched persona.
  - Handled `action="set"` with `persona="previous"` / `"pichla"` / `"last"` via `restore_previous`, applied `persona` when combined with `action="open"`, prevented stale style overwrites on restore, supported trailing `"persona"`/`"mode"` words in `resolvePersona()`, and clearly noted active Girlfriend Mode overrides when GF Mode is ON.
- **Tool 7 `toggle_girlfriend_mode` Fixes (`AppToolRegistry.kt`, `AIReasoningEngine.kt`, `VenomViewModel.kt`, `GeminiChatClient.kt`):**
  - Added flexible boolean/action resolution (`resolveGirlfriendToggleEnabled()`) supporting JSON booleans as well as `"true"`/`"false"`, `"on"`/`"off"`, `"enable"`/`"disable"`, and optional `action` parameters; broadened `AIReasoningEngine` intent detection for short commands like `"GF band karo"` / `"GF on"`.
  - Refreshed AI Chat `systemInstructionProvider` mid-turn after Girlfriend Mode toggles ON/OFF and set explicit `LiveConnectionState.RECONNECTING` state during Live session reconnects.

## v1.0.83 (Build 84) — Professional AI Agent Tool-Calling System (8 Approved App Tools | AI Chat + Gemini Live)
- **Centralized Tool Registry (`AppToolRegistry.kt`):**
  - Implemented **exactly 8 approved tools** shared identically between AI Chat and Gemini Live:
    1. `change_orb` — Switch, list, or restore previous Orb style (`OrbStyle` presets + persistence)
    2. `change_language` — Switch, inspect, or list assistant speech/response locales (`hi-IN`, `en-IN`, `en-US`, `en-GB`, `en-AU`) while preserving English app UI distinction
    3. `manage_custom_instructions` — Add (non-destructive), view, edit, delete (requires `confirm=true` + ambiguity check), enable, and disable Global Custom Instructions
    4. `switch_live_model` — Switch, list, inspect, or restore previous Gemini Live model (`gemini-3.8-live` default preserved) with automatic handshake-failure rollback without altering Chat AI model
    5. `manage_app_update` — Check GitHub Releases, download APK in background with notification progress (without hijacking active chat/voice screen), report download progress/status, and open Android installer after permission/package checks
    6. `manage_persona_studio` — Open Persona Studio screen and switch/restore/list supported personas
    7. `toggle_girlfriend_mode` — Turn Girlfriend Mode ON or OFF cleanly with entitlement & quota checks
    8. `manage_gf_name` — Read, update (validated), or reset the Girlfriend Mode companion name
- **Unified Dual-Protocol Function Calling (`GeminiChatClient.kt`, `GeminiLiveClient.kt`, `AIToolOrchestrator.kt`, `VenomViewModel.kt`):**
  - Enabled standalone **AI Chat** Function Calling via Gemini REST (`gemini-2.5-flash:generateContent`) when Gemini Live Voice is idle, executing multi-round `functionCall` → `functionResponse` loops through the shared `AIToolOrchestrator` + `AppToolRegistry` execution layer.
  - Upgraded **Gemini Live** WebSocket tool execution to share the exact same declarations & execution handlers, deferring Live session reconnects until `onTurnComplete` so spoken confirmations complete naturally.
  - Added previous Orb, previous Model, and previous Persona persistence in `SecurePreferences.kt`, plus `isBackgroundMode` support in `UpdateUiState.UpdateRequired` & `MainActivity.kt`.
  - Added 9 JUnit tests in `AppToolRegistryTest.kt` covering tool count, schemas, argument validation, custom instruction mutations/confirmations, resolvers, intent matching, and lifecycle states.

## v1.0.82 (Build 83) — Manual Smart Memories Add, AI Protection & Live Context Sync
- **Manual Memory Add UI (`SectionScreens.kt`, `MainActivity.kt`):**
  - Added a clearly visible **`+ Add Memory`** primary action card & empty-state button inside **Smart Memories** while preserving the 3D Claymorphism UI, colors, search bar, category chips (`Personal`, `Preferences`, `Work`, `Important`, `General`), and bottom navigation.
  - Added a **Add Memory** dialog with multiline **Memory Content**, category selector chips, empty-content validation, duplicate hint, 200-fact limit warning, and Save/Cancel controls.
  - Added a **Delete Memory?** confirmation dialog and live duplicate/empty validation in the Edit Memory dialog, plus a subtle `MANUAL` badge on user-created facts.
- **Permanent Storage & AI Protection (`VenomModels.kt`, `MemoryStore.kt`, `DeviceToolsExecutor.kt`):**
  - Added `isManual` flag on `MemoryEntry` (backwards-compatible with existing `memory.json`).
  - Removed silent oldest-memory eviction in `MemoryStore.add()`; hitting the `200 / 200` limit returns `limitReached = true` and prompts the user cleanly without deleting existing facts.
  - Protected manually saved memories from automatic AI overwrite (`remember`) and automatic AI deletion (`forget`) while preserving voice-command memory save/edit/delete for voice-saved facts.
- **Text Chat & Gemini Live Recall (`VenomViewModel.kt`, `SystemPromptEngine.kt`, `AIContextProvider.kt`):**
  - Refreshes active Gemini Live sessions immediately whenever a memory is added, edited, or deleted so both Text Chat and Gemini Live Voice reflect changes in real time.
  - Added `MemoryStoreManualFeatureTest.kt` (4 JUnit tests) covering persistence across restart, search/category filters, edit/delete removal from AI context, duplicate/AI protection, and the 200-memory limit.

## v1.0.81 (Build 82) — Anti-Noise Sustained-Speech Gate for Free Talk-Only Timer
- **Fix Background Noise False Counting (`LiveAudioEngine.kt`, `VenomViewModel.kt`, `HomeScreen.kt`):**
  - Added a `750ms` mic-startup calibration warmup + strict `isSustainedTalkSpeechFrame()` detector requiring **5 consecutive voiced frames (`200ms+`)** with vocal-cord periodicity (`voicingScore >= 0.36f`), `speechConfidence >= 0.56f`, voice-band ratio `>= 0.44f`, and energy `>= max(0.052f, noiseFloor * 2.2f)` before marking user speech active.
  - Raised idle noise-gate speech energy bar (`max(0.032f, noiseFloor * 1.70f)`) and tightened Free talk hangover to `950ms`, eliminating continuous timer drain from room fans, AC hum, distant sounds, and mic noise while idle/silent.
  - Updated `HomeScreen` status pill (`TALKING (COUNTING)` vs `SILENT (QUOTA PAUSED)`), and added `test11_backgroundFanNoiseAndImpulsesNeverCountTowardsTalkTimeMeter`.

## v1.0.80 (Build 81) — Admin Global Free Quota Reset (60m) & Undo / Rewind Sync
- **Global Free Quota Reset (`RESET`) & Undo/Rewind (`REWIND`) (`FirebaseRtdbModels.kt`, `SecurePreferences.kt`, `FirebaseRtdbRepository.kt`, `VenomViewModel.kt`):**
  - When Admin clicks **Reset All Free Users -> 60m** in the Admin Panel, every Free user's device backs up its current day's voice/GF usage, resets daily consumption to `00:00`, syncs `epoch` cleanly to `/free_voice_usage/<deviceHash>` (so old RTDB counts never overwrite the reset), and grants a fresh **60 mins/day**.
  - When Admin clicks **Undo / Rewind Last Reset**, every device restores its pre-reset daily usage + any post-reset seconds along with the previous daily limit, immediately re-applying quota enforcement for users whose limit was already reached.

## v1.0.79 (Build 80) — Release Build & Unit Test Verification
- Aligned `CustomerLicenseTest` prompt assertion with `formattedPlanTitle()` (`Pro (Active)`) so all 105 unit tests + Debug & Signed Release APK builds pass cleanly on CI alongside v1.0.76–v1.0.78 features (Real-Time Free Premium Toggle, Talk-Only Free Timer, Custom Free Daily Limits, and Admin-Controlled Free Limited-Time Girlfriend Mode).

## v1.0.78 (Build 79) — Free Plan Girlfriend Mode Limited-Time Toggle & Unit Test Sync
- **Admin-Controlled Free Girlfriend Mode (`allowGirlfriendModeOnFree` + `freeGirlfriendDailyMinutes`):** Added a dedicated real-time switch + custom daily talk-time limit (`5m`, `10m`, `15m`, `30m`, `1h`, or custom `1–1440` mins) under Free Plan Policy for **FREE tier ONLY** (PRO, MAX, and Admin Unlimited remain completely unaffected).
- **Separate Daily Free GF Talk-Time Metering (`SecurePreferences.kt`, `FirebaseRtdbRepository.kt`, `VenomViewModel.kt`, `GirlfriendModeScreen.kt`, `HomeScreen.kt`, `MenuHubScreen.kt`):** Counts active GF speech seconds only and pauses when mic is idle/silent; auto-reverts cleanly back to standard Venom AI when today's limited GF quota finishes or when Admin turns the toggle OFF in real time.
- **Unit Test Alignment (`CustomerLicenseModels.kt`, `PlanEntitlementEngineTest.kt`, `GirlfriendModeConfigTest.kt`):** Restored `"Current Plan: ..."` / `"FREE plan is active without login/signup or paid key"` prompt markers and added full coverage for Free GF Mode ON/OFF & PRO isolation.

## v1.0.77 (Build 78) — Real-Time Custom Free Talk Limit & Active-Speech-Only Metering
- **Active-Conversation-Only Free Timer (`LiveAudioEngine.kt`, `VenomViewModel.kt`, `HomeScreen.kt`):** Free tier daily quota now ticks **only** while an active conversation is occurring (unmuted user speech detected or AI thinking/speaking, with a natural 1.8s conversational grace window). Leaving the mic open in silence or muted pauses the Free quota automatically, with a live `TALKING` vs `MIC IDLE (TIMER PAUSED)` indicator pill on `HomeScreen`.
- **Real-Time Custom Free Time Limit (`PlanEntitlementEngine.kt`, `PlansLicenseScreen.kt`, `CustomerLicenseModels.kt`):** Admin changes to `/public/free_plan_policy.dailyVoiceMinutes` (e.g., 10 mins, 1h, 2h, or any custom limit `1–1440` mins/day) push immediately via live RTDB listener and update Home, Plans & License, active session caps, and the AI assistant's live context without restart.
- **Compile Fix (`SystemPromptEngine.kt`):** Fixed `GlobalCustomInstructionsConfig.MAX_CHARS` reference for v1.0.76's Free Premium toggle & live plans catalog sync.

## v1.0.76 (Build 77) — Real-Time Free Plan Premium Toggle & Live Plans Catalog Intelligence
- **Real-Time Free Premium Unlock & Instant Revert (`PlanEntitlementEngine.kt`, `VenomViewModel.kt`, `PlansLicenseScreen.kt`):** Fixed `allowPremiumFeaturesOnFree = true` on `FREE` tier so it genuinely unlocks Girlfriend Mode, `gemini-4-live`, Extended Thinking, all 8 HD Voices, all 8 ORBs, and 2500-char Global Custom Instructions; toggling it OFF in Admin Panel immediately reverts disallowed settings, pauses active Girlfriend Mode/Custom Instructions, and re-syncs any active live session.
- **Full Admin Plans Catalog & Policy Prompt Sync (`CustomerLicenseModels.kt`, `SystemPromptEngine.kt`, `GeminiLiveClient.kt`, `AIBrain.kt`):** AI assistant now receives live `/public/free_plan_policy` states (`allowToolsOnFree`, `allowPremiumFeaturesOnFree`, daily minutes) plus the full Admin Panel `/public/plans` catalog (prices, discounts, billing cycles, benefits, and Instagram/WhatsApp/Telegram/Email support links) in real time.

## v1.0.75 (Build 76) — Strict Customer Expiry Guard & Admin-Only Lifetime Enforcement
- **Strict Customer Plan Guard (`CustomerLicenseModels.kt`, `PlansLicenseScreen.kt`, `CustomerLicenseTest.kt`):** Restricted Lifetime validity & labels strictly to `VNM-ADMIN-*` Super Keys; customer `MAX` keys always enforce & display standard 1-Year policy (never Lifetime even if `expiresAtMs = 0`).
- **Admin Panel Guards (`LicenseEditorModal.tsx`, `LicensesTab.tsx`, `rtdbService.ts`):** Disabled `No Expiry (0)` across customer `PRO`/`MAX` issuance and Quick Renew (`>= 1` day required), auto-defaulted `MAX` -> `365d` and `PRO` -> `30d`, and enforced finite customer expiry in `upsertCustomerLicense` and `renewCustomerLicense`.

## v1.0.74 (Build 75) — Verified Owner/Admin Assistant Mode, Real System Diagnostics & Upgrade Advisor
- **Owner/Admin Recognition & Executive Respect Protocol (`AdminSystemAdvisor.kt`, `SystemPromptEngine.kt`):** When an Admin Unlimited (`VNM-ADMIN-*`) key is active, Venom AI identifies Shahid (`Original Creator & Developer`), confirms Admin Unlimited (Lifetime) status, and responds with high executive respect across Hindi, Hinglish, and English without affecting regular Free/PRO/MAX users.
- **Real-Time Grounded Diagnostics (`AdminSystemAdvisor.kt`, `VenomViewModel.kt`, `GeminiLiveClient.kt`):** Injects live verified RTDB connection state, active Maintenance Lock status, missing support channels, plan pricing gaps, disabled feature flags, legacy Owner Voice profile warnings, audio hardware flags, and redacted error logs — strictly forbidding fabricated errors.
- **Product Upgrade & Growth Advisor:** Suggests unbuilt high-value Venom AI upgrades (Camera/Screen Vision, Alarms & Reminders, Bilingual Live Translator, Cloud Memory Sync, Localized Accessibility UIs, Renewal Reminders) along with clear user and owner benefits.

## v1.0.73 (Build 74) — Admin Unlimited (Lifetime) Plan & Real-Time Full Maintenance Lock Screen
- **Admin Unlimited (Lifetime) License Tier (`CustomerLicenseModels.kt`, `PlanEntitlementEngine.kt`, `PlansLicenseScreen.kt`, `MenuHubScreen.kt`):** Upgraded `VNM-ADMIN-*` (`owner_master` / `admin_lifetime`) keys from `"MAX (1 Year)"` to **Admin Unlimited (Lifetime)** with `"Lifetime (Never Expires)"`, `"Max Devices: Unlimited"`, unlimited voice/tools/capacity, and forever future features.
- **Full-Screen Real-Time Maintenance Lock UI (`MaintenanceScreen.kt`, `MainActivity.kt`, `VenomViewModel.kt`, `FirebaseRtdbRepository.kt`):** Maintenance Lock screen now engages immediately in real time across all devices (including Admin devices on each new maintenance window) with 1-tap **"Enter App Anyway (Admin Lifetime)"** test bypass, support links, live status check, and clean null-node reset handling.

## v1.0.72 (Build 73) — Full Real-Time Admin Panel <-> Android RTDB Sync
- **Real-Time Maintenance Mode (`MaintenanceScreen.kt`, `MainActivity.kt`, `VenomViewModel.kt`):** Enforces `/public/maintenance` in real time, stops active live voice sessions immediately when maintenance activates, displays owner support links, and supports `VNM-ADMIN-*` (`owner_master`) bypass keys.
- **Real-Time License Sync & Owner Master Key Support (`FirebaseRtdbRepository.kt`, `CustomerLicenseModels.kt`):** Attaches a live `ValueEventListener` on `/licenses_public_status/<keyId>` on startup and activation so Suspend, Revoke, Renew, Plan Change, Device Transfer, and `VNM-ADMIN-*` Master Keys sync instantaneously without restart. Added `boundDeviceId` single-device guard.
- **Real-Time Feature Flags, Version Policy & Announcements (`PlanEntitlementEngine.kt`, `MenuHubScreen.kt`, `HomeScreen.kt`):** Enforces `girlfriendModeEnabled`, `voiceStudioEnabled`, `plansScreenEnabled`, and `announcementsEnabled` live; triggers forced OTA check from `/public/version_policy`; and renders dismissible active `/public/announcements` cards on Home.
- **Admin Panel (`venom-ai-admin`) Sync & Hosting:** Synced `priceUsd`, `discountPercent`, `usdToInrRate`, `instagramUrl`, `public/free_plan_policy`, `isDirty` draft guards, strict evaluation expiry validation, RTDB JSON backup export, `VNM-ADMIN-*` public status mirroring, and deployed live to `https://venom-ai-pro.web.app`.

## v1.0.71 (Build 72) — Owner Voice ID Production Fix (Score Integrity, Per-Sentence Templates & Reply-Path Logging)
- **Score Integrity & Per-Sentence Matching (`SpeakerEmbeddingEngine.kt`):** Removed heuristic pitch bonuses/penalties so a single pure-cosine function (top-2 mean across per-sentence enrollment templates) drives both accept/reject decisions and displayed live scores.
- **Aligned `480 ms` Gate & Bounded `250 ms` Cooldown (`VoiceGateStateMachine.kt`, `LiveAudioEngine.kt`):** Buffered `400 ms` pre-speech + `480 ms` (`12`-frame) onset with `3`-frame unvoiced consonant tolerance and `250 ms` bounded reject cooldown so valid owner speech is never dropped or clipped.
- **Enrollment Version Guard, Auto-Adapt Drift Floor & Clear UI Labels (`OwnerVoiceModels.kt`, `OwnerVoiceIdScreen.kt`, `OwnerVoiceStore.kt`):** Added `embeddingVersion = 2` (`"Re-enroll required"` badge for legacy profiles), labelled card percentage as `"Enrollment Quality: XX%"`, added `"Reset Adapt"` with `0.85` anchor drift floor, and unified `Test Voice Now` with the live gate path.
- **Reply-Path Request-ID Logging (`VenomViewModel.kt`):** Added `[VOICE_TURN:<requestId>]` logcat & in-app trace from accepted utterance to Gemini socket, transcription, and turn completion, surfacing visible socket drop alerts.

## v1.0.70 (Build 71) — Real-Speech Calibrated Owner Verification & Noise Spam Fix
- **Fixed `45 NON-OWNER BLOCKED` in 17s Spam (`LiveAudioEngine.kt`):** Owner verification now triggers ONLY on confirmed voiced speech (`isSpeechCandidate && isVoicedSpeech`), eliminating false triggers on faint room noise, and sets `900ms` reject cooldown.
- **Real-Speech Phoneme + Pitch F0 Calibration (`SpeakerEmbeddingEngine.kt`):** Removed harsh `voicedRatio < 0.22f` rejection on short `320ms` live windows and added Pitch F0 agreement calibration (`+0.20` within `±22%` of Owner's pitch, `-0.75x` penalty for `>28%` pitch shift) so the Owner's real spoken words match reliably while different voices/TV stay blocked.

## v1.0.69 (Build 70) — Unified Acoustic Pipeline & Short-Window Owner Matching Fix
- **Matched Enrollment & Live AudioSource (`OwnerVoiceEnrollmentRecorder.kt`):** Enrollment now records via `VOICE_COMMUNICATION` + `NoiseSuppressor` (matching `LiveAudioEngine.kt`) so hardware mic EQ and frequency curves match 1:1.
- **Time-Scale-Invariant Speaker Vector (`SpeakerEmbeddingEngine.kt`):** Removed short-window `std` variance mismatch and focused on `MFCC[1..16]` vocal-tract formants + balanced pitch F0 (`>30%` shift guard), so `280ms` live onset windows match `2.5s` enrolled centroids reliably.
- **Sliding Vowel Re-Evaluation (`LiveAudioEngine.kt`):** Upgraded onset window to `280ms` (`7` frames) with automatic `120ms` slide retry on breathy opening consonants so the Owner's voice is never falsely dropped.

## v1.0.68 (Build 69) — Strict Real-World Speaker Separation & Echo-Tail Gate Fix
- **Closed `isInEchoTail` Gate Bypass (`LiveAudioEngine.kt`):** Previously speech within `780ms` after AI stopped speaking bypassed the Owner gate. Now EVERY speech frame must pass Owner verification when Owner Lock is ON.
- **Eliminated All-Positive Delta Bias (`SpeakerEmbeddingEngine.kt`):** Replaced all-positive `abs(Delta-MFCC)` (which inflated stranger cosine similarity) with mean-centered `MFCC[1..25]` formants + mean-centered spectral variance + explicit Pitch F0 guard (`>20%` pitch shift penalty).
- **Note for Enrolled Owners:** Tap **Re-enroll** once on your Owner profile if needed so your saved voiceprint uses the new zero-bias centered embedding.

## v1.0.67 (Build 68) — Connected-Speech Enrollment & Waveform Fix
- **Fixed False `"Sentence sounded incomplete"` Error:** Replaced rigid syllable-valley counting (which merged connected speech into 1–2 peaks) with active voiced duration verification (`durationSec * voicedRatio >= 0.35s`).
- **Hinglish SpeechRecognizer Tolerance & Waveform Gain:** Adjusted word-match tolerance to `35%` for Hinglish phonetic variance and boosted live waveform visual responsiveness (`7.5x`).

## v1.0.66 (Build 67) — Real-World Mic SNR & Active-Speech Calibration Fix
- **Fixed False `3 dB SNR` Rejection:** Unified `1/32768f` PCM RMS scale across `OwnerVoiceEnrollmentRecorder`, `SpeakerEmbeddingEngine`, and `LiveAudioEngine` (previously `1/8000f` vs `1/32768f` caused a 4x mismatch).
- **Active-Speech-Frame SNR & Auto-Gain:** Enrollment now measures SNR from the top 40% energetic speech frames (ignoring tap-to-stop silence) and applies safe peak normalization so normal speaking distance works reliably.
- **Live Call Speaker Gate Fix:** Fixed `LiveAudioEngine` passing `VAD` noise floor to `SpeakerEmbeddingEngine` on the unified scale so verified Owners pass cleanly in live calls.

## v1.0.65 (Build 66) — Owner Voice ID Unlocked for Free Plan
- **Free Plan Owner Voice ID:** Unlocked **Owner Voice ID & Anti-Interruption System** across ALL plans (**FREE**, **PRO**, and **MAX**), so Free users can also enroll their voiceprint and block non-owners, TV/media voices, and background noise.

## v1.0.64 (Build 65) — Owner Voice ID & Anti-Interruption System
- **Owner Voice ID & Biometric Speaker Lock (`OwnerVoiceIdScreen.kt`)**: Added dedicated dark glassmorphic screen accessible from Settings, Menu Hub, and Home Lock badge (PRO & MAX exclusive).
- **Zero-Delay Stage 4 Speaker Gate (`LiveAudioEngine.kt` & `SpeakerEmbeddingEngine.kt`)**: Pure Kotlin real-time 26-band MFCC + Delta-MFCCs + CMVN + Pitch F0 + Cosine Similarity (`<15ms` latency, 0 MB APK bloat) silently drops non-owners, TV/media voices, coughs, sneezes, and far-field chatter before audio reaches Gemini Live.
- **Zero-Cutoff Guarantee**: Added 400ms rolling pre-buffer ring buffer (zero first-word clipping) and 800ms utterance-level grace lock (zero mid-sentence cutoff once Owner is verified).
- **10-Sentence Multilingual Enrollment Wizard**: Supports Hinglish, Hindi, English, and Urdu with 1.5s room noise baseline calibration, live waveform visualizer, DSP SNR/clarity/clipping checks, and Android `SpeechRecognizer` word verification.
- **Multi-Owner, Live Test & Safety Controls**: Supports multiple owners, Balanced (`0.72`) / High (`0.80`) / Ultra Strict (`0.86`) strictness levels, Bluetooth mic compensation, 15-min temporary pause, `>=90%` safe auto-adapt, and live Test Voice match meter.

## v1.0.63 — Permanent Anti-Clear-Data Free 1-Hour Voice Quota
- Fixed Free 1-hour daily voice limit resetting on app update, in-app reset, or Android **Clear All Data** by syncing monotonic per-device daily usage to Firebase RTDB (`/free_voice_usage/<sha256_android_id>`) with `firebase/database.rules.json` server-side anti-reset validation.
- Preserved today's local quota across in-app Settings Reset and added 1-unit test in `FirebaseRtdbIntegrationTest.kt` (**84 total automated CI tests**).

## v1.0.62 — Buy Plan USD/INR Live Converter, Admin Discount% & Real-Time Contact Cards
- Added real-time RTDB `/public` sync so Admin Panel changes to `$` USD prices, discount percentages (e.g. `40% OFF`), and WhatsApp/Instagram/Telegram/Email contacts appear live without app restart.
- Added 100% working **Live USD ($) to INR Converter** + `$ USD` / `INR` display toggle, warm greeting-style copyable request message, clean non-clipping PRO/MAX cards, and full-width contact cards in `BuyPlanScreen`.

## v1.0.61 — Voice Stop/Noise Interruption Fix & Dedicated Buy Plan Screen
- **Voice Interruption & Stop Fix:** Fixed background noise falsely interrupting Gemini Live (gated stationary room noise with 160ms speech-onset pre-buffer + fixed `bargeInVoicedFrames` reset) and made saying `"Stop"` / `"Ruko"` / `"Chup"` immediately halt AI playback.
- **Dedicated Buy / Upgrade Plan Screen:** Added `BuyPlanScreen` with PRO (1 Month) vs MAX (1 Year) selector, step-by-step purchase & licensing guide, admin-published WhatsApp / Telegram / Instagram / Email contacts, and 1-tap order message copy.

## v1.0.60 — PRO (1-Month Unlimited) & MAX (1-Year + Future Features) Plan Rules
- Updated **PRO Plan** (1 Month / 30 days): Unlimited daily voice chat + ALL 21 tools + ALL current features (`Girlfriend Mode`, `Custom Instructions`, all 5 models, all 8 voices, all 8 ORBs) unlocked.
- Updated **MAX Plan** (1 Year / 365 days): Includes ALL PRO benefits PLUS all upcoming new Venom AI features (`futureFeaturesIncluded = true`).
- Preserved Free Plan (1 hour/day voice chat only, admin-customizable via `/public/free_plan_policy`, tools locked until key activation) and strict BYOK across all plans.

## v1.0.59 — Free Plan 1-Hour/Day Voice Chat + All Tools Locked Until License Activation
- Updated **FREE** plan logic: **1 hour/day (60 minutes)** voice chat limit with real-time countdown & midnight reset, and **all 21 device/memory tools + advanced features locked** until a license key is activated.
- Added admin-customizable `/public/free_plan_policy` in Firebase RTDB (`dailyVoiceMinutes`, `allowToolsOnFree`, `allowPremiumFeaturesOnFree`, `lockMessage`) so Free plan rules can be adjusted remotely from the Admin Panel.
- Preserved strict BYOK across all plans (every user uses their own Gemini API key) and kept all 21 locked tools (`DeviceToolsExecutor.kt`) 100% untouched.

## v1.0.58 — Real Plan-Wise Entitlements (`FREE` / `PRO` / `MAX`) & BYOK Enforcement
- Integrated `PlanEntitlementEngine` across live sessions, text chat, model selection, Voice Studio, ORB styles, Custom Instructions, Girlfriend Mode, and multi-task tool chaining (`AIToolOrchestrator`).
- Enforced strict BYOK policy across all tiers (every user uses their own Gemini API key; paid plans unlock app models, daily turn quotas, memory/context caps, and advanced features).
- Added daily usage quota tracking with midnight reset in `SecurePreferences` + live usage display in `Plans & License` screen, plus 8 new JUnit tests (`PlanEntitlementEngineTest.kt`, total **82 automated CI tests across 11 files**).

## v1.0.57 — Main Roadmap Part 4: Plans (`FREE`/`PRO`/`MAX`) & Customer License System
- Added dedicated **Plans & License** screen in Command Modules & Settings with real-time RTDB Plan Catalog (`FREE`/`PRO`/`MAX`), license key activation & re-verification, evaluation temporary labels (`Restricted Trial` / `Full Evaluation`), expiry/suspended/revoked status handling, owner support links, verification history, and licensing guide.
- Free plan remains 100% usable with zero login/signup or paid key; zero fake prices, zero fake payment gateways, and honest Spark security disclosure.
- Added AI prompt plan awareness (`SystemPromptEngine`) without leaking raw license keys and added 8 new JUnit tests (`CustomerLicenseTest.kt`, total **74 automated CI tests across 10 files**).

## v1.0.56 — Main Roadmap Part 3: Firebase Realtime Database (Spark Free ₹0)
- Integrated Firebase Realtime Database (`venom-ai-pro`, `asia-southeast1`) + privacy-conscious Firebase Analytics ONLY (zero Firebase Storage, zero end-user Firebase Auth, zero Cloud Functions/Blaze).
- Added `FirebaseRtdbPaths`, `FirebaseRtdbModels`, `FirebaseRtdbRepository` (60s Spark refresh cooldown, local offline cache fallback, read-only `/public` sync, per-key license status lookup for Part 4, clean listener detachment on `onCleared`), and `VenomAnalytics`.
- Added production-ready `firebase/database.rules.json` (root deny, public read-only `/public`, non-listable per-key license status, admin-UID-only writes) and `FIREBASE_RTDB_SCHEMA.md`.
- Added 10 new JUnit tests in `FirebaseRtdbIntegrationTest.kt` (total **66 automated CI tests across 9 files**). All 21 locked tools (`DeviceToolsExecutor.kt`) remain 100% untouched.

## v1.0.55 — Main Roadmap Part 1 (Master Foundation) & Part 2 (AI Brain & Context Engine)
- **Part 1 — Master Foundation & Architecture:** Completed full project audit and added `ARCHITECTURE.md` and `ROADMAP.md` (Original Main 8-Part Roadmap with honest status tracking), plus reconciled `AGENTS.md` with permanent Firebase Spark Free (₹0) RTDB-only restrictions, future FREE/PRO/MAX licensing contracts, and deferred Admin Panel rules.
- **Part 2 — AI Brain & Context Engine Upgrades:** Enhanced `AIContextProvider` with bounded conversation context (`20` turns / `4000` chars), `memoryPaused` privacy enforcement, and identity-override filtering; added `12s` per-tool timeout and strict coroutine `CancellationException` propagation in `AIToolOrchestrator`; added thread-safe `DuplicateRequestGuard` and full prompt forwarding in `AIBrain`.
- **Automated Tests:** Added 12 new JUnit tests in `AIBrainEngineTest.kt` (bringing total CI test suite to **56 automated tests across 8 files**). All 21 locked device & memory tools (`DeviceToolsExecutor.kt`) remain 100% untouched.

## v1.0.54 — Advanced Girlfriend Mode Instant-Apply & Live Persona Upgrade
- Fixed Girlfriend Mode controls so every toggle, female voice selection, language, emotional style, and topic change saves and applies immediately on tap (no lost changes on back navigation).
- Added 1-tap **"Talk Live with <Name>"** launch button inside Girlfriend Mode and a live active status pill on Home Screen when Girlfriend Mode is ON.
- Fixed System Prompt priority so Girlfriend Mode's warm Hinglish companion personality and custom name are no longer suppressed by the default JARVIS persona, while keeping official `Venom AI` and `Shahid` creator identity locked.
- Upgraded Girlfriend Mode female voice preview to speak a warm Hinglish companion greeting and added 2 new SystemPromptEngine unit tests (44 total CI tests).

## v1.0.53 — Part 6: Advanced Girlfriend Mode
- Added dedicated **Girlfriend Mode** screen in Command Modules & Settings with 8 working controls: Main ON/OFF toggle, Custom Companion Name, Verified Female-Only Gemini Live Voices (`Aoede`, `Kore`, `Leda`, `Zephyr`), Conversation Language (default Hinglish; Hindi & English supported), Emotional Conversation Style, Conversation Preferences & Pause/Resume, Voice Command Control, and Reset.
- Enforced strict female-only voice validation in Girlfriend Mode (male voices can never be selected or used as fallback) while keeping normal Venom AI voice settings completely separate.
- Added voice command control (`control_girlfriend_mode`) for turning Girlfriend Mode on/off, changing companion name, switching female voices, and changing conversation language without modifying any of the 21 locked existing tools.
- Added 5 new JUnit tests (`GirlfriendModeConfigTest.kt`, bringing total CI suite to 42 automated tests across 7 files).

## What's New in Venom AI v1.0.52

### 3 Real Audit Edge-Case Fixes
- **Background WhatsApp & YouTube Launch (`DeviceToolsExecutor.kt`):** Upgraded `send_whatsapp_message` and `play_youtube` to use Android 14/15 BAL-safe `launchIntentSafelyOnMain()` with foreground/Accessibility/Overlay verification so background commands never fail silently or make fake claims.
- **Bluetooth Headset Priority (`LiveAudioEngine.kt`):** Connected Bluetooth (`BLE`/`SCO`), USB, or wired headsets now automatically take audio routing priority over the phone speaker.
- **Hindi & Multilingual YouTube Auto-Play (`VenomAccessibilityService.kt`):** Added Hindi YouTube accessibility keywords (`बार देखा`, `मिनट`, `सेकंड`, `घंट`, `प्रायोजित`, `विज्ञापन`) alongside English for reliable first-video auto-play.
