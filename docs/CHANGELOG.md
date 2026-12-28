## [1.0.458] - 2026-12-28 (`feature/elevenlabs-voice-studio`)
### Added
- **ElevenLabs Studio (Optional Gemini Live Output Voice — BYOK, `elevenlabs/` package)**:
  - Added single-voice `ElevenLabsAudioRouter` feeding ElevenLabs `pcm_24000` audio into `LiveAudioEngine`'s single existing 24 kHz `AudioTrack` sink (preserving hardware AEC, Dual-Gate Barge-In, orb state, and flush behavior).
  - Enforced epoch + source gating under the same `audioTrackLock` used by `flushPlayback()`, odd-length PCM byte carry, ~150 ms jitter buffer, bounded pre-audio Gemini fallback buffer, and drain-aware speaking check strictly when route is `ELEVEN` (toggle OFF path unchanged).
  - Added `ElevenLabsTextChunker` (exact verbatim fragment append, sentence/Hindi danda/newline splits, decimal protection, Unicode grapheme/Devanagari matra safety, ~120-char soft comma/whitespace split, markdown/emoji/stage-tag stripping, single trailing space, single `""` end-of-stream).
  - Added single-turn `ElevenLabsTurnWebSocket` (`auto_mode=true&inactivity_timeout=180&output_format=pcm_24000`, `xi-api-key` header only, 15s `" "` keepalive, `cancel()` abort on flush, max 1 retry strictly before any audio arrives).
  - Added `ElevenLabsConfigRepository` + `AndroidEncryptedElevenLabsVault` (per-account SHA-256-hashed `EncryptedSharedPreferences` behind an interface, zero plaintext fallback, excluded via `data_extraction_rules.xml`, flushed & deleted on logout/account switch via `FirebaseAuth.AuthStateListener`).
  - Added `ElevenLabsStudioScreen` under **Menu > Live Voice & Audio** (glass/clay, SVG-only icons, English UI, profile CRUD, My Voices, manual lookup + test-synthesis validation, whitelisted `eleven_flash_v2_5` / `eleven_multilingual_v2`, Stability/Similarity/Speed/Style/Speaker Boost controls, quota badge, unauthenticated `preview_url` preview, fallback toggle, scope & 31 Dec 2026 deprecation notes).
  - Added minimal `VenomViewModel.kt` listener wrapper (`by` delegation, 3,998 / 4,000 lines, `[unlock:device_tools_core]`) with zero RTDB changes, zero `TOOLS.md` edits, and pure-JVM unit tests covering all §9 invariants and the toggle-OFF playback policy.

## [1.0.381] - 2026-12-22 (`fix/restore-command-execution`)
### Fixed
- **Restore Proven Command Execution & Compact Tool Contract (`app/build.gradle.kts`, `VenomModels.kt`, `GeminiLiveClient.kt`)**: Restored `DEFAULT_LIVE_MODEL` / `VenomSettings.modelId` / `GeminiLiveClient.DEFAULT_STABLE_LIVE_MODEL` to `"gemini-3.8-live"` (`v1.0.371` baseline) and added `"gemini-live-1"` to `isTightTpmLiveModel(...)` so BOTH models transmit the lean 43-tool compact set (including `open_app`, `play_youtube`, `set_torch`, `get_battery`, `task_queue_gateway`, `task_agent_gateway`) without 97-tool TPM overload or forced `NON_BLOCKING` stalls. Extracted pure-JVM `parseFunctionCallsFromJson` and `buildToolResponsesPayloadJson` helpers with clear failure logging.
- **Stop Premature Command Cutoffs (`LiveAudioEngine.kt`, `AdaptiveBargeInGate.kt`)**: Disabled premature client-side Hybrid VAD `onSpeechTurnEnded()` (`sendAudioStreamEnd()`) during normal continuous streaming so multi-step commands with brief pauses are never truncated mid-sentence; stopped `DUCK_ONSET` from wiping user PCM to silence when Owner-Only Lock is OFF; stopped `AdaptiveBargeInGate` from secretly forcing `ownerGateRequired = true` in noisy rooms when the user turned Owner Lock OFF.
- **Wake Word Tool Round-Trip Diagnostics (`WakeWordForegroundService.kt`)**: Logged `sendToolResponses` failures clearly to Logcat and `WakeWordDebugTracker`.
- **Unit Tests (`GeminiLiveToolContractTest.kt`, `GeminiLiveCompactTpmTest.kt`, `AdaptiveBargeInGateTest.kt`)**: Added pure-JVM regression tests covering tool call parsing, matching `toolResponse` payloads, compact blocking contract, default `ToolPolicyManager` allow-list, and `strictOwnerLockEnabled = false` crowd behavior.

## [1.0.380] - 2026-12-22 (`fix/remove-hardcoded-vision-model`)
### Changed
- **Zero Hardcoded Fallback Model (`WakeWordForegroundService.kt`, `VenomToolRegistry.kt`, `ScreenVisionSessionBridge.kt`, `GeminiChatClient.kt`)**: Removed every hardcoded `gemini-2.5-flash` string added in `v1.0.379`. Voice-overlay vision fallback now uses the user's saved `ChatVisionConfig` first (when configured with an API key), or dynamically fetches the newest available `generateContent` Gemini model via `GeminiChatClient.fetchAvailableVisionModelId(...)` — returning `null` honestly if unavailable.

## [1.0.379] - 2026-12-22 (`fix/overlay-screen-vision-error`)
### Fixed
- **Voice Overlay Screen Capture Diagnostics & Retry (`VenomAccessibilityService.kt`, `ScreenVisionSessionBridge.kt`)**: Stopped silently swallowing `AccessibilityService.takeScreenshot` failures/timeouts/exceptions — added `lastScreenshotError`, Android error-code descriptions (`FLAG_SECURE`, rate-limit, permission denied, invalid display/window), Logcat warnings, single `450ms` retry on `ERROR_TAKE_SCREENSHOT_INTERVAL_TIME_SHORT`, and adaptive JPEG compression (`<= 220 KB`).
- **Live Frame Transport & Vision-Model Fallback (`GeminiLiveClient.kt`, `VenomToolRegistry.kt`, `WakeWordForegroundService.kt`)**: Added `Log.w` + `512 KB` guard in `sendVideoFrame`, removed mid-`toolCall` `clientContent` interleaving before `realtimeInput.video`, scaled `read_screen_tool` screenshots to `768px/q=72`, logged tool exceptions with stack traces to Logcat, and added a real `ChatVisionClient` (`gemini-2.5-flash`) fallback when the active voice model does not accept image frames (explicitly telling the user about the temporary model switch).
- **Polite Permission & Off-State Messaging (`ScreenVisionPrivacyGuard.kt`, `WakeWordForegroundService.kt`, `VenomToolRegistry.kt`)**: Updated greeting vision hint to reflect real Accessibility & Screen Vision state, and returned clear non-error permission/off/privacy guidance so Venom asks politely instead of claiming a generic `"system error"`.

## [1.0.378] - 2026-12-22 (`fix/wakeword-screenvision-parity`)
### Added & Fixed
- **Shared Screen Vision Bridge & Wake Word Full Parity (`ScreenVisionSessionBridge.kt`, `WakeWordForegroundService.kt`)**: Routed `proactive_screen_companion` (`start_watch`, `stop_watching`, `sleep`, `status`) directly inside `WakeWordForegroundService.onToolCalls` with zero MainActivity dependency, real frame streaming (`sendVideoFrame(jpeg, bypassCameraGate = false)`), once-only Accessibility/Overlay permission prompts (no generic error loops), full `includeGoogleSearch` parity on normal Wake Word sessions, exact tool/args/result logging in `WakeWordDebugTracker`, and `ACTION_SCREEN_OFF` / banking-UPI / service-destroy auto-pause + overlay cleanup.
- **Pre-Ready Handshake Audio Buffer (`PreReadyAudioBuffer`)**: Buffers up to `~2.5s` (`80,000` bytes) of FIFO PCM frames during WebSocket handshake and flushes cleanly in `onSetupComplete` so commands spoken right after `"Hey Venom"` are never dropped.
- **4-Side Neon Border + `"Watching Screen"` Pill (`EdgeVisionOverlayController.kt`)**: Added a sleek, touch-pass-through (`FLAG_NOT_TOUCHABLE | FLAG_NOT_FOCUSABLE`) `"Watching Screen"` status pill safely below the status bar/cutout synced to the exact same persistent show/hide lifecycle as the 4-side neon border.
- **Unit Tests (`ScreenVisionSessionBridgeTest.kt`)**: Pure-JVM tests covering Screen Vision intent parsing, privacy/lock/banking gating, border+pill sync guard, FIFO buffer cap/flush, Google Search parity, and once-only permission prompt guard.

## [1.0.377] - 2026-12-22 (`fix/owner-voice-runtime-detection`)
### Fixed
- **Owner Voice Silent-Drop Loop (`LiveAudioEngine.kt`, `VoiceGateStateMachine.kt`)**: Expanded the live verification window from `8` (`320ms`) to `14` (`560ms`) frames with `14` pre-buffer frames (eliminating infinite `"Speech too short (< 280ms)"` drops) and updated `VoiceGateStateMachine` to retain & grow the onset buffer up to `maxVerifyWindowFrames = 24` (`960ms`) on insufficient-speech rejections instead of sliding/cooling down forever.
- **Enrollment vs Runtime MFCC Parity & Soft-Speech Rescue (`VoiceGuardianEngine.kt`, `VoiceGuardianMath.kt`)**: Aligned enrollment MFCC extraction to use the exact same speech-isolated PCM16 signal as runtime, lowered runtime `isSpeechEnergy` onset gating (`0.009f`, `1.30x` floor, `0.26` voice-band) for phones with hardware AEC/NS, added gentle `0.35f` Silero runtime threshold + `0.006f` energy fallback for soft syllables, and logged blocked decisions clearly.
- **Post-Enrollment Gate Sync & Clear Feedback (`VenomViewModelVoiceAndChat.kt`, `VenomViewModelStudiosAndTools.kt`)**: Synced `audioEngine` & reset VAD immediately after saving Voice Guardian enrollment, surfaced inconsistency errors instead of failing silently, and added clear snackbar prompt to return Home and tap Mic.

## [1.0.376] - 2026-12-22 (`fix/real-owner-voice-id-enrollment`)
### Added & Fixed
- **Pure-JVM Enrollment State Machine & Gemini Audio Verifier (`OwnerVoiceEnrollmentLogic.kt` + `OwnerVoiceEnrollmentLogicTest.kt`)**: Enforced `IDLE -> NOISE_CHECK -> RECORDING -> REVIEW_SAMPLE -> VERIFYING -> CONFIRMED / REJECTED` (zero silent auto-accept), real room dBFS assessment (`Quiet — Ready` / `Moderate Noise` / `Too Loud`), standard RIFF/WAVE builder, and strict JSON parser with honest offline fallback (`"Offline DSP check passed — Gemini word check unavailable"`).
- **Real Playback Review & Gemini Verification (`OwnerVoiceEnrollmentRecorder.kt`)**: Added live `AudioTrack` playback of exact captured PCM buffers, dynamic `generateContent` Flash/Pro audio quality & spoken-word check (`singleSpeakerOnly`, `backgroundNoiseLevel`, `matchesPrompt`), and immediate zeroing/clearing of raw PCM buffers after Confirm/Re-record (only voiceprint embeddings persist).
- **Guided Owner Voice UI (`VoiceGuardianCard.kt`, `OwnerVoiceIdScreen.kt`)**: Added 15–25 cm placement coaching, live room noise meter, per-step **Play Recording / Re-record / Confirm & Add** review controls, and upgraded **Test My Voice** (3-second real capture + cosine score vs threshold + Gemini detected transcript + honest `Owner Matched` / `Not Matched` verdict).

## [1.0.375] - 2026-12-22 (`fix/dual-gate-smart-bargein`)
### Added & Fixed
- **Dual-Gate Smart Barge-In (`AdaptiveBargeInGate.kt` + `AdaptiveBargeInGateTest.kt`)**: Added pure-JVM rolling ambient noise floor (p60 RMS percentile + hysteresis) switching automatically between `Quiet Room` (fast onset 30% ducking before hard-stop) and `Noisy / Crowd Shield Active` (tightened SNR margin + sustained voiced frames + mandatory Owner Voiceprint verification when enrolled).
- **Hardware FX Logging & Stale-Chunk Drop (`LiveAudioEngine.kt`, `ResponsePlaybackController.kt`)**: Added clear AEC/NS/AGC availability diagnostics and hardened local-interrupt cancellation so late chunks from an interrupted response are always dropped cleanly (even before chunk #1).
- **Live Barge-In Dashboard (`InterruptBargeInScreen.kt`)**: Added live environment badge, ambient dBFS / SNR readout, Owner Voiceprint gate indicator, and `Dual-Gate Smart` / `Quiet Room Override` / `Crowd Shield Override` selector chips.

## [1.0.374] - 2026-12-22 (`fix/gemini-live-5model-native-upgrade`)
### Added & Fixed
- **Pure-JVM 5-Model Live Capability Contract (`LiveModelCapabilities.kt` + `LiveModelCapabilitiesTest.kt`)**: Locked native API rules for `gemini-live-1` (new default production model, 70+ languages, `role: "user"` only), `gemini-4-live` (fast default omits thinkingLevel; deeper `LOW`/`MEDIUM`/`HIGH` forces `NON_BLOCKING` tools + `interactionStatus`, supports `proactiveVideo` & `contextUpdate`, rejects `thinkingBudget`/`XHIGH`), `gemini-live-duplex-1` (English + preset voices + 1 FPS vision note), `gemini-3.8-live` (omits `thinkingConfig`), and `gemini-3.8-live-extended-thinking` (`LOW`/`MEDIUM`/`HIGH` only, forces `NON_BLOCKING` on ALL tools, tracks `interactionStatus`). All 5 models omit `enable_affective_dialog` and keep native telephony VAD untouched unless an explicit advanced override is enabled.
- **Hybrid VAD End-of-Speech Flush (`LiveAudioEngine.kt`)**: Added client-side adaptive end-of-speech tracking on the continuous `!ownerGateActive` path so `audioStreamEnd` flushes promptly after speech finishes without clipping first syllables.
- **Model Selector UI (`SectionScreens.kt`)**: Added clear capability labeling (`gemini-live-duplex-1` English/1 FPS vision vs `gemini-live-1` 70+ languages) and model-specific Thinking Level chips.

## [1.0.373] - 2026-12-22 (`fix/english-ui-cleanup`)
### Changed
- **Visible English UI Cleanup (Zero Logic/Layout Changes)**: Converted remaining visible Hinglish UI labels, subtitles, dialogs, empty states, snackbars, and error messages to crisp English across 20 files (`CommsSocialStudioScreen.kt`, `TasksTabContent.kt`, `CinematicOnboardingScreen.kt`, `CinematicOnboardingHost.kt`, `TaskAgentSettingsScreen.kt`, `VenomRulesScreen.kt`, `EventTriggersScreen.kt`, `MyProjectsGridScreen.kt`, `VenomNotesIntroOverlay.kt`, `ChatHistoryScreen.kt`, `SectionScreens.kt`, `MonitorControlScreens.kt`, `AdminGitHubOpsScreen.kt`, `VenomKeyboardStudioScreen.kt`, `MusicYouTubeScreen.kt`, `OverlayStyleModels.kt`, `AdminCommandCenterScreen.kt`, `FavoriteContactsScreen.kt`, `TelegramAutomationScreen.kt`, `JarvisHudStudioScreen.kt`).
- **Preserved**: Internal voice/command keyword lists, Gemini persona/system prompts, `VoiceGuardianCard.kt` Hindi calibration phrases, and `VenomNotesIntroOverlay` raw voiceover audio files remain unchanged.

## [1.0.372] - 2026-12-22 (`fix/audit-null-safety-and-catch-logging`)
### Fixed
- **Crash-Hardening & Null Safety (`!!` Removal)**: Replaced unsafe non-null assertions (`!!`) with safe `?.let`, Elvis fallbacks, and malformed-item skipping across 19 files (`TasksTabContent.kt`, `GitHubOpsApiClient.kt`, `TaskAgentOrchestrator.kt`, `WakeWordMatcher.kt`, `VenomViewModel.kt`, `VenomViewModelStudiosAndTools.kt`, `ResponsePlaybackController.kt`, `VenomKeyboardService.kt`, `ExactLocationResolver.kt`, `VenomNotesScreen.kt`, `ChatScreen.kt`, `FavoriteContactsScreen.kt`, `PersonalInfoScreen.kt`, `SectionScreens.kt`, `GirlfriendModeConfig.kt`, `VenomMoodEngine.kt`, `WebsiteBuilderGuard.kt`, `SecurePreferences.kt`, `EdgeVisionOverlayController.kt`).
- **Silent Catch Diagnostics (`Log.w`)**: Added lightweight `Log.w` diagnostics for non-cleanup catch blocks in `LiveSessionService.kt`, `FirebaseRtdbRepository.kt`, `MemoryStore.kt`, `SecurePreferences.kt`, and `GeminiLiveClient.kt`.
- **Unit Tests**: Added pure-JVM tests for `WakeWordMatcher` partial/malformed word timestamps, `ExactLocationResolver.mergeReverseGeo` null cases, and `GirlfriendModeConfig.validated()` safe failure handling.

## [1.0.267] - 2026-12-16 (`feature/poster-announcement-queue`)
### Added & Upgraded
- **Full-Bleed Neon Poster Announcement Queue (`AnnouncementPopupModal.kt`, `AnnouncementEvaluator.kt`, `HomeScreen.kt`, `VenomViewModel.kt`, `MainActivity.kt`)**:
  - Upgraded Announcement modal to **100% clean full-bleed neon poster mode** (zero text overlay on poster images; obsidian text card fallback only when `imageUrl` is blank).
  - Enabled **Poster-Only RTDB announcements** (`title`/`message` can be blank when a valid HTTPS `imageUrl` is provided) with safe HTTPS redirect support (up to 3 hops, 8 MB limit).
  - Added **multi-card sequential queue** (`1 / 4` -> `2 / 4` -> `3 / 4` -> `4 / 4`) with smooth `AnimatedContent` slide/fade transitions on `X` close, floating **`Skip All`** button, per-card frequency (`every_open` / `daily` / `once`), and optional Action Button / tap link (HTTPS URLs + `venom://buy_plan`, `venom://mood`, `venom://settings` in-app routes).
  - Added `AnnouncementEvaluatorTest` coverage for poster-only eligibility and priority queue ordering.
  - Bundled standalone **Web Admin Poster Announcements Manager** (`admin-panel-announcements/index.html`) synced directly to Firebase RTDB `public/announcements` with Add More, Image URL + Live Poster Preview, Show/Hide Toggle, Frequency selector, Priority, Optional Action Link, and Delete.

## [1.0.266] - 2026-12-16 (`feature/fix-auto-speech-echo-heat`)
### Fixed
- **Stopped Unprompted Continuous AI Speech (`VenomViewModel.kt`)**:
  - Disabled default 15-second proactive auto-speech loop (`companionAutoSpeechEnabled = false`) and removed unsolicited on-connect greeting so Venom speaks ONLY when the user speaks, asks, or triggers an explicit reminder/wake-up.
  - Gated unsolicited home notification speech behind `companionAutoSpeechEnabled` while keeping silent background thermal monitoring active.
- **Eliminated 1x Voice Repeat (`LiveAudioEngine.kt`, `VenomViewModel.kt`)**:
  - Extended post-playback loudspeaker echo-tail guard (`ACTIVE_PLAYBACK_WINDOW_MS = 320ms/400ms`, `ECHO_GATE_TAIL_MS = 900ms/1150ms`), required 3 consecutive voiced frames to break echo tail or trigger BALANCED barge-in, and tightened non-AEC loudspeaker echo ratio (`0.65f`).
  - Removed local Android TTS fallback (`spokenAnnouncer.speak`) from `onTurnComplete` to prevent duplicate playback and keep audio 100% Gemini Live.
- **Reduced Phone Heating & Added Smart Mild-Heat Voice Alert (`VenomOrb.kt`, `VenomViewModel.kt`, `ThermalCoolingEngine.kt`, `VenomModels.kt`, `SecurePreferences.kt`)**:
  - Capped `VenomOrb` animation to thermal-friendly `~30fps` in IDLE/LISTENING and `~45fps` in SPEAKING/THINKING (instead of uncapped 120fps AGSL shader).
  - Throttled `onInputAmplitude` / `onOutputAmplitude` Compose state updates to `~15fps` (`65ms` + `0.02f` delta) and lightened live Screen Vision capture (`720px`, quality `62`, backoff `5s -> 8s -> 14s -> 20s`).
  - Lowered default mild-heat alert threshold to `38°C` (auto-cool `41°C`) so Venom politely informs the user with exact `°C`, charging/load context, and practical cooling tips (with 10-minute anti-spam cooldown).

## [1.0.265] - 2026-12-16 (`feature/live-rtdb-benefit-minicards`)
### Changed
- **100% Live RTDB Plan Benefits Mini-Cards (`BuyPlanScreen.kt`, `PlansLicenseScreen.kt`)**:
  - Upgraded each FREE / PRO / MAX plan card with a dedicated glowing **Price Mini-Card** and full-width **Obsidian Benefit Mini-Cards** synced live from Firebase RTDB (`/public/plans/{tier}/benefits`).
  - Added smart **Expand / Show Fewer** toggle so detailed 1,500–2,000+ character plan benefits render cleanly with zero squishing or truncation.
  - Replaced hardcoded PRO/MAX mini-card bullets in `PlansLicenseScreen.kt` with live RTDB benefits (full wrap, zero `...` truncation).
  - Removed decorative emojis from Plans, BuyPlan, and all section Hero Banners (keeping emojis strictly in Venom Mood).

## [1.0.264] - 2026-12-16 (`feature/flagship-neon-hero-banners`)
### Added & Fixed
- **Reusable Obsidian-Neon Hero Banner System (`VenomSectionHeroBanner.kt` + 7 custom WebP banners, ~0.85 MB total)**:
  - Added custom 16:9 dark-obsidian neon hero banners across **Girlfriend Mode**, **Venom Mood Studio**, **Owner Face Lock**, **Owner Voice ID**, **Menu Hub Command Core**, **Voice Studio**, **Telegram Automation**, and **Backup & Restore**.
- **Backup & Restore Button Fix (`BackupRestoreScreen.kt`)**:
  - Fixed `"Save backu..."` and `"Share back..."` text clipping with crisp `"Save Backup"` / `"Share Backup"` labels and balanced `PaddingValues`.
- **Plans & License Mini-Card Polish (`PlansLicenseScreen.kt`)**:
  - Upgraded PRO/MAX preview inside the Upgrade Showcase Card into sleek glowing mini-cards with dedicated price pills and feature highlights (bundled with `v1.0.263` Obsidian redesign & horizontal swipeable 4-step cards).

## [1.0.263] - 2026-12-16 (`feature/plans-license-obsidian-step-cards`)
### Changed & Added
- **Plans & License Obsidian-Neon Redesign (`PlansLicenseScreen.kt`)**:
  - Upgraded entire screen to matching `#050814` Obsidian-Neon dashboard style with live RTDB sync pill, Creator Master Admin Crown Card, Account & Security Vault strip with 1-Tap Copy Key, and Current Plan Hero Card with glowing status pill + live Daily Talk-Time visual progress bar.
  - Replaced duplicate 3-card Plan Catalog with a single glowing **Upgrade / View Plans** showcase card displaying live RTDB PRO/MAX prices and direct `@venom_zbot` CTA.
  - Upgraded License Key Vault with 1-Tap Paste, Clear (`✕`), and zero-clipping buttons; organized Guide, Support Links, and Verification History into clean collapsible accordions.
- **Horizontal Swipeable 4-Step Telegram Guide Carousel (`BuyPlanScreen.kt`, reused in `PlansLicenseScreen.kt`)**:
  - Replaced plain stacked text steps with 4 glowing horizontal swipeable neon mini-cards (`STEP 01` -> `STEP 04`) with tap-to-open `@venom_zbot` and tap-to-activate shortcuts.

## [1.0.262] - 2026-12-16 (`feature/plans-telegram-sales-upgrade`)
### Changed & Added
- **Plans & License Neon Redesign + Telegram Sales Bot Integration (`BuyPlanScreen.kt`, `PlansLicenseScreen.kt`, `FirebaseRtdbModels.kt`)**:
  - Added custom compressed neon hero banner (`res/drawable-nodpi/bg_upgrade_hero_banner.webp`) with seamless obsidian vignette, `Premium Upgrade` badge, and dynamic Monthly (PRO) / Yearly (MAX) switcher with real RTDB-calculated savings.
  - Upgraded FREE / PRO / MAX cards with glowing `V`-Orb emblems, live Firebase RTDB INR pricing, and direct `@venom_zbot` deep-link CTAs (`?start=buy_pro` / `?start=buy_max`).
  - Added `salesBotUrl` RTDB sync (`public/support/salesBotUrl`) with `https://t.me/venom_zbot` fallback, on-screen 4-step Telegram purchase & UTR guide, and 1-Tap Paste in License Key activation.
  - Added `SalesBotLinksTest.kt` unit tests covering RTDB sync, `@handle` normalization, and deep-link generation.

## [1.0.261] - 2026-12-16 (`feature/telegram-automation`)
### Added
- **Telegram Automation — Hybrid (PRO/MAX/Admin) (`telegram/` package)**:
  - Official Telegram Bot API client (`getMe`, `getUpdates`, `sendMessage`, `sendDocument`, `sendPhoto`) with AES-256-GCM encrypted Bot Token vault (`EncryptedSharedPreferences`).
  - Hybrid Telegram App Notification capture & Android `RemoteInput` direct quick-reply bridge (`VenomNotificationListenerService.kt` + `TelegramHybridNotificationBridge`).
  - Dedicated Menu Hub **Telegram Automation** screen (`AppScreen.TelegramAutomationSection`) with Paid lock gate, 4 persisted toggles (Master ON/OFF, Bot API, Hybrid Quick-Reply, Confirm Before Send), built-in 5-step **BotFather Setup Guide** + 1-tap `Open @BotFather`, auto-discover chats, manual Chat ID add, and test message sender.
  - Registered `telegram_automation_gateway` voice/chat tool (total tools: `84 -> 85`), added `TelegramAutomationTest.kt`, and updated tool-count tests (`84 -> 85`).

## [1.0.260] - 2026-12-16 (`feature/venom-mood-phase-b`)
### Added
- **Venom Mood — Phase B UI (`mood/ui/`, `HomeScreen.kt`, `MenuHubScreen.kt`, `MainActivity.kt`)**:
  - Added Home Screen glowing `HomeMoodShortcutChip` below `VenomOrb` + subtle Orb mood halo sync + 1-tap `VenomMoodPickerBottomSheet` (Recent last 3, Search, Category grid, Paid lock badges, Reset to Normal).
  - Added dedicated Menu Hub **Venom Mood** section (`AppScreen.VenomMoodSection` -> `VenomMoodScreen`) with glowing Orb preview, 5 persisted toggles, 25 built-in mood browser, and Full Custom Mood Studio (create/edit/delete up to 20 custom moods for PRO/MAX/Admin).

## [1.0.259] - 2026-12-16 (`feature/venom-mood-phase-a`)
### Added
- **Venom Mood — Phase A Core Engine & Voice Tools (`mood/` package)**:
  - `VenomMoodModels.kt`, `VenomMoodCatalog.kt` (25 built-in moods across Default/Positive/Low/Tense/Activity with Hindi/Hinglish/English aliases), `VenomMoodEngine.kt`, `VenomMoodStore.kt`.
  - Free (6: Normal, Happy, Sad, Angry, Tired, Focus) vs Paid (19 + up to 20 Custom Moods) enforcement via `PlanEntitlementEngine`, plan-expiry reset to Normal preserving custom moods, Midnight 12:00 AM reset, and hardcoded non-overridable self-harm safety override.
  - Registered `set_mood` and `get_mood` voice/chat tools (total tools: `82 -> 84`) with zero-drop mid-call tone switching and next-session voice switching.
  - Added `VenomMoodEngineTest.kt` and updated tool-count baseline assertions (`82 -> 84`).

## [1.0.258] - 2026-12-16 (`fix/remove-splash-progress-animation`)
### Changed
- **Clean Splash Screen (`SplashScreen.kt`)**:
  - Permanently removed the bottom progress bar, shimmer animation, stage label (`Syncing cloud & updates...`), and `% • version` text from both Girlfriend Mode and Normal Mode splash screens while preserving the exact `SplashScreen(...)` signature for caller compatibility.

## [1.0.257] - 2026-12-16 (`fix/sleep-hey-venom-wakeup`)
### Fixed
- **Sleep Mode → "Hey Venom" Wake-Up (`SleepWakeWordMatcher.kt`, `VenomViewModel.kt`)**:
  - Added 4-second rolling wake-phrase buffer so split streaming chunks (`"Hey"` + `"Venom"`) and Hindi Devanagari/phonetic ASR (`"हे वेनम"`, `"वेनम"`, `"जाग जाओ"`, `"उठ जाओ"`, `"hey venam"`) reliably wake Venom from sleep.
  - Exempted `proactive_screen_companion(action='wake_up'/'wake')` from `NOISE_GUARD` while sleeping.
  - Fixed Vosk Wake Word handoff on sleep by resetting `companionSleeping` before `stopLiveSession()` and retrying `resumeWakeWordIfEligible()` after 350ms mic-release cooldown.
### Added
- `app/src/test/java/com/venomai/free/SleepWakeWordMatcherTest.kt`.

## [1.0.256] - 2026-12-16 (`feature/instant-tool-voice-reply`)
### Fixed
- **Zero-Wait Post-Tool Voice Replies (`VenomViewModel.kt`, `GeminiLiveClient.kt`)**:
  - Moved `storage.saveTranscripts()` out of the synchronous Main-thread critical path in `appendToolChip()` and `updateToolChip()` into background `Dispatchers.IO`, eliminating 300–900ms blocking disk encryption delay before `liveClient.sendToolResponses()`.
  - Executed `onToolCalls` batch on `Dispatchers.IO` so tool results hit the WebSocket in < 5ms after hardware action completes.
  - Added crisp 2–5 word instant post-tool confirmation directive in `HONEST_COMMAND_EXECUTION_DIRECTIVE`.

## [Step 0 Baseline] - 2026-12-16 (`feature/step0-tools-baseline`)
### Added
- `AGENTS.md`: Locked Venom AI Safe Update Rules in repository root.
- `docs/TOOLS.md`: Complete master catalog of all 82 declared tools (files, permissions, Free/Paid lock, test guide).
- `app/src/test/java/com/venomai/free/AllToolsBaselineRegistryTest.kt`: Baseline automated tests verifying all 82 tool registrations, 0 duplicates, 25 compact tool parity, and Free vs PRO paid-lock enforcement.
### Verified
- `.github/workflows/build-release.yml` already runs `gradle testDebugUnitTest assembleDebug assembleRelease` (test fail = build fail). Zero runtime tool behavior changed.

## [1.0.255] - 2026-12-16
### Fixed
- **Permanent 4-Layer Screen Vision OFF Kill-Switch (`ScreenVisionPrivacyGuard.kt`, `VenomAccessibilityService.kt`, `GeminiLiveClient.kt`, `VenomViewModel.kt`)**:
  - Added hard `userManualOffLock`: when the user taps `SCREEN OFF`, `proactive_screen_companion(start_watch)` and WebSocket reconnects can NO LONGER re-enable Screen Vision behind the user's back, and `liveScreenVisionJob` is immediately cancelled.
  - Added lowest-layer hardware/transport kill-switches inside `VenomAccessibilityService.captureScreenJpegFast()`, `captureScreenSummary()`, and `GeminiLiveClient.sendLiveScreenFrame()` so zero pixels or UI text can ever be captured or sent while OFF.
  - Pinned `SCREEN VISION OFF RULE` in Priority #1 `HONEST_COMMAND_EXECUTION_DIRECTIVE`.

## [1.0.254] - 2026-12-16
### Changed
- **Clean Girlfriend Mode Splash (`SplashScreen.kt`)**: Permanently removed the bottom neon progress bar animation, percentage text, stage label, and bottom fade overlay from the Girlfriend Mode splash screen so it displays the clean full-screen companion splash image. Normal Mode splash and all callers remain untouched.

## [1.0.253] - 2026-12-16 (`fix/strict-screen-vision-on-off`)
### Fixed
- **100% Strict Screen Vision OFF Lock (`ScreenVisionPrivacyGuard.kt`, `VenomToolRegistry.kt`, `VenomViewModel.kt`)**: Blocked `read_screen_tool` (screenshot + OCR + UI tree) completely whenever Screen Vision is OFF or paused on a sensitive app, and immediately notifies Gemini Live so it never describes or guesses screen content when OFF.
- **Full High-Clarity Screen Vision When ON (`VenomViewModel.kt`, `VenomToolRegistry.kt`)**: Upgraded live capture from `512px/48` to crisp `896px/72` paired with full 55-element UI text map on every screen change, instant capture on tapping `SCREEN ON`, and prevented `read_screen_tool` from killing persistent 4-side neon glow with a 4.2s auto-hide timer.

# Venom AI Changelog

## [1.0.252] - 2026-12-16 (`feature/honest-command-execution`)
### Fixed
- **Honest Command Execution (`GeminiLiveClient.kt`)**: Pinned `[STRICT HONEST COMMAND EXECUTION — ZERO FAKE SUCCESS]` at the top of `pinnedPriorityBlock` so Gemini 4 Live / 3.8 Live (65K-TPM compact mode) never truncates tool-honesty rules or fakes "kar diya" without running tools.
- **Compact Live Tool Mismatch (`GeminiLiveClient.kt`)**: Fixed 8 mismatched tool names in `buildCompactLiveToolsJsonArray` so all 25 core command tools (`call_contact`, `list_memories`, `web_search_tool`, `set_wifi`, `set_bluetooth`, `set_dnd`, `search_contact`, etc.) are actually declared and callable on Gemini 4 Live.
- **False `NOISE_GUARD` Command Blocking (`VenomViewModel.kt`)**: Prevented `NOISE_GUARD` from blocking real user voice commands when the live mic is active and unmuted while keeping muted-mic and sleep-standby protection 100% intact.
### Added
- `app/src/test/java/com/venomai/free/HonestCommandExecutionTest.kt` verifying all 25 compact tools match real declarations and honesty directive is pinned.
