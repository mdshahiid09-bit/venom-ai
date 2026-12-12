## v1.0.182 (Build 183) — Hidden Linux Sandbox Terminal, Real PDF/RTF/ZIP Builder & In-Place File Editor
- **Isolated Persistent Linux Sandbox (`VenomLinuxSandbox.kt`)**: Runs inside app-private `files/venom_sandbox` with zero external storage permissions required, persistent across restarts (200 MB soft cap + Settings Clear Workspace), isolated `HOME`/`TMPDIR`/`PWD` Linux shell (`/system/bin/sh`), and strict path jailing.
- **Hard APK / Android App Build Blocker**: Strictly blocks `.apk`/`.aab`/`.dex` file creation and `gradle`/`aapt`/`apksigner`/`javac`/`kotlinc`/`d8` commands across both file ops and shell execution.
- **Real Offline Document & Archive Builder (`VenomDocumentBuilder.kt`)**: Native multi-page formatted A4 PDF generator (`create_pdf` with headings, paragraphs, bullet lists, bordered Markdown tables, page numbers), Word-compatible `.rtf` (`create_rtf`), printable `html_to_pdf`, and multi-file ZIP builder (`zip_path` / `unzip_file`) across up to 12 silent agent steps (PRO/MAX/ADMIN gated).
- **True In-Place File Editing (`edit_file`)**: Tracks active sandbox files so follow-up edit/add/update requests modify the exact existing file in place (`replace`, `append`, `prepend`, `insert_after`, `replace_lines`, `full_update`) instead of creating duplicate files.
- **Upgraded Tasks Tab File Preview & Export (`TaskMediaModals.kt`, `TaskMediaExporter.kt`)**: Real in-app PDF page renderer (`PdfRenderer`), Live HTML WebView preview toggle vs source code editor, ZIP contents viewer, Android 10+ MediaStore 1-tap export to `Downloads/VenomAI`, 1-tap Share, `Modify with AI`, and `Delete from Sandbox` — seamlessly reachable from both Chat -> Tasks tab and Live Voice.

## v1.0.180 (Build 181) — Top-Priority Master Admin AI Brain, Live RTDB Analytics & Gold Badges
- **Priority #1 Master Admin Creator Lock (`[0A. VERIFIED MASTER ADMIN & CREATOR LOCK]`)**: Placed at the very top of `SystemPromptEngine` (above Identity, Personality & Girlfriend Mode) so Venom AI always recognizes Shahid (`Officialshahid156@gmail.com`) as Boss / Creator with a loyal JARVIS-style greeting, GF Mode Creator coexistence, proactive 1-line error alerts, and zero upgrade nags.
- **Strictly Read-Only Live RTDB User & License Stats**: Upgraded `admin_user_plan_inspector` (`FirebaseRtdbRepository.fetchLiveAdminStats`) to aggregate live total registered users, `FREE / PRO / MAX / ADMIN` breakdown, and active license counts without writing to RTDB or exposing any PII/secrets.
- **All 5 Voice/Chat Admin Commands Wired (`Rule #29`)**: Added explicit routing in `SystemPromptEngine` plus `admin_feature_lab(action='open_admin_center')` so saying *"Admin Command Center open karo"*, *"Kitne users hain?"*, *"App health audit karo"*, *"Recent errors dikhao"*, or *"Free preview mode me switch karo"* executes immediately.
- **Subtle Gold `★ ADMIN • CREATOR` Header Badges**: Added 1-tap Gold badges on both Home screen and Chat screen headers (only visible to verified Master Admin) opening the Admin Command Center.

## v1.0.179 (Build 180) — Fix Master Admin RTDB Revalidation Bug
- **Fixed False "License key invalid or deleted by Admin" Revert on Master Admin**: Prevented `VenomViewModel` startup/live RTDB license listener and `refreshCurrentLicense()` from querying Firebase RTDB `/licenses/` for the zero-key Master Admin sentinel (`VNM-ADMIN-MASTER-VERIFIED`) or Plan Preview simulation keys (`SIM-*`).
- **Auto-Cleared Stale Error Banner**: Master Admin auto-unlock now clears any stale license error banner immediately on sign-in.

## v1.0.178 (Build 179) — Master Admin System & Admin Command Center
- **Zero-Key Master Admin Auto-Unlock**: Verified Google Sign-In with `Officialshahid156@gmail.com` automatically activates Lifetime Admin Unlimited with zero license key required, syncing `planTier = "ADMIN"` to Firebase RTDB.
- **Strict Anti-Spoofing & Instant Clean Downgrade**: Master Admin status is strictly verified against the live FirebaseAuth signed-in email & non-blank UID; signing out or switching to any regular Gmail immediately revokes Admin privileges and resets preview state.
- **Beyond-Max Admin Entitlements & Smart Token-Budget Mode**: `10,000`-char Custom Instructions, `500`-memory Smart Vault (`MemoryStore.MAX_MEMORIES_ADMIN`), unlimited voice/sessions/tools/orbs/models/Build Studio, while capping prompt memory injection at top 25 memories to keep Gemini API quota & latency lean.
- **Co-Founder / Lead Architect Admin Persona + 5 Exclusive Admin AI Tools**: `admin_system_audit`, `admin_inspect_logs`, `admin_feature_lab`, `admin_user_plan_inspector`, and `admin_export_diagnostics` (strictly gated to verified Master Admin, on-demand deep audit only).
- **Exclusive Admin Command Center (`AdminCommandCenterScreen`)**: Gold/Cyan `"CREATOR • ADMIN"` crown cards in Menu Hub, Personal Info, and Plans & License; Live Health Score (0–100), 1-Tap Plan Preview Switcher (`ADMIN`/`FREE`/`PRO`/`MAX`), Experimental Lab (Live/Chat Model Overrides, Live Prompt Token-Budget Monitor, Verbose Logging, 1-Tap RTDB Force Sync), Error Log Viewer, and Local Improvement Roadmap Checklist.

## v1.0.177 (Build 178)
- **Advanced System Prompt Engine v2 (`SystemPromptEngine.kt`)**:
  - Added `[0. EXECUTION PRIORITY HIERARCHY]` so safety, identity lock, entitlements, custom instructions, Girlfriend Mode/Persona, memories, and style never conflict.
  - Upgraded `[2. PERSONALITY & EMOTIONAL INTELLIGENCE]` with zero robotic clichés, natural human cadence, automatic emotional calibration, and steady vocal identity across Hinglish/English switches.
  - Upgraded `[4. ADVANCED INTELLIGENCE, REASONING & PROACTIVE EXECUTION]` with action-first tool execution, silent deep reasoning, and zero-hallucination grounding.
  - Added Tool Rule #28 for `search_past_sessions`, upgraded `[8. ADAPTIVE RESPONSE FORMAT]` for natural spoken voice vs scannable text chat, upgraded `[9. HONEST ERROR HANDLING & RECOVERY]`, and hardened `[10. SAFETY, PRIVACY & ANTI-PROMPT-INJECTION SHIELD]` against malicious text inside web pages, notifications, screen OCR, WhatsApp messages, and files.

## v1.0.176 (Build 177)
- **Full Session Continuity & Unlimited Cross-Session Recall**:
  - Fixed app-restart amnesia: `VenomViewModel` now seeds `conversationContext` immediately from persisted transcripts on launch and session switch (`MAX_CONTEXT_MESSAGES` raised `20 -> 80`, per-turn length `280 -> 600`, `GeminiChatClient` history window `12 -> 48`, `AIContextProvider` `20 -> 60` turns / `18,000` chars).
  - Added automatic local session summaries & `buildCrossSessionDigest(...)` in `ChatSessionHistoryStore.kt` so both **Text Chat** and **Live Voice** automatically remember up to 18 previous sessions in context.
  - Added new **`search_past_sessions(query, limit)`** AI tool in `GeminiLiveClient.kt` + `DeviceToolsExecutor.kt` so Venom AI can search and read exact messages from ANY past local session (up to 100 sessions) on demand.
- **Smart Auto-Memory & Deep User Understanding (`SessionMemoryExtractor.kt`)**:
  - Added silent background `SessionMemoryExtractor` (runs on `Dispatchers.IO` every 3 turns, on session switch/new chat, and on Live Voice end) to generate session summaries and automatically learn lasting user insights (nature/personality, likes/dislikes, habits, goals, relationships, communication style) into local `MemoryStore` without overwriting manual memories.
  - Updated `SystemPromptEngine.kt` & `remember` tool so Venom AI proactively remembers meaningful user details when Smart Auto-Memory is ON.
- **100% Local On-Device Privacy Controls (`MemoriesSectionScreen`)**:
  - Added dedicated **Smart Auto-Memory** and **Cross-Session Recall** ON/OFF toggles in `Memories` (persisted in `SecurePreferences`).

## v1.0.175 (Build 176)
- **Ultra-Clean Google Auth Landing Page**: Removed the cluttered middle feature card for a minimalist dark welcome screen and added the official 4-color Google "G" vector logo (`ic_google_logo.xml`) on the `Continue with Google` button.
- **Upgraded Personal Information Screen**:
  - **Google Account Profile Card**: Displays real Google profile photo (async load with initials fallback), Display Name, Email, Verified badge, Active Plan pill, Short UID, and 1-tap `Sign Out / Switch Google Account` with confirmation.
  - **Quick Account Stats**: 4-tile overview showing Active Plan, License Key status, Saved Memories count, and Local Chat Sessions count.
  - **Auto-Fill Local Profile**: Automatically populates empty local `Name` & `Nickname` from the signed-in Google Display Name on first sign-in (100% local on-device, never synced to cloud).
  - **Preferred Language, AI Tone & Emergency/Quick Contact**: Added optional chip selectors (`Hinglish`, `Hindi`, `English`, `Urdu`, `Punjabi`; `Friendly`, `Casual`, `Professional`, `Concise`, `Motivational`) and Emergency/Quick Contact field fed into AI prompt context.

## v1.0.174 (Build 175) — Mandatory 1-Tap Google Sign-In Landing Page & UID-Bound Plan/License System
- **1-Tap Google Sign-In Landing Page (`AuthLandingScreen` + `VenomGoogleAuthManager`)**: Powered by Android Credential Manager + Firebase Auth (`Continue with Google`). Mandatory first-time authentication right after Splash with instant Google account picker.
- **UID-Bound RTDB User Directory (`/users/{uid}`)**: Automatically syncs each signed-in user's `uid`, `email`, `displayName`, `planTier`, `licenseKeyId`, `licenseStatus`, `expiresAtMs`, `geminiKeyConfigured` + masked preview, and `boundDeviceId` to Firebase RTDB so Admin & user always know exactly which user owns which plan & key.
- **Permanent Fix for Plan / License / API Key Mismatches**:
  - Strict `ownerUid` + `ownerEmail` + `boundDeviceId` enforcement in `LicenseEvaluator` and `/license_device_bindings/{keyId}` (blocks cross-account key reuse).
  - Automatic cross-account reset on Sign Out / Switch Account + auto-restore of a user's own bound license from `/users/{uid}` on re-login.
  - Cross-key protection: blocks pasting a `VNM-...` License Key into the Gemini API Key box and blocks pasting an `AIza...` Gemini API Key into the License Key box.
- **Upgraded Plans & License Screen**: Displays signed-in Google account card, Sign Out button, and side-by-side Gemini API Key vs Venom License Key clarity strip.

## v1.0.173 (Build 174) — Bulletproof All-Event Triggers & Duplicate Cleanup
- **Fixed Charger Disconnected / Rapid Event Race Condition**: Added monotonic `speechGenerationId` in `VenomEventTriggersService` so an old Gemini Live WebSocket's `onDisconnected` callback can NEVER kill a newly triggered event (e.g., unplugging charger right after plugging in).
- **Sticky Battery Seeding + Opposite-Transition Firing**: `VenomSystemEventReceiver` now seeds initial plugged state & battery % immediately from sticky `ACTION_BATTERY_CHANGED`, tracks both `EXTRA_PLUGGED` and `EXTRA_STATUS`, and only dedupes identical events (1.5s) so plug -> unplug always fires both cleanly.
- **All 8 Triggers Working Reliably**: Fixed Wi-Fi first-connect detection when Wi-Fi starts OFF, added `BluetoothA2dp` / `BluetoothHeadset` broadcasts + `VenomAudioDeviceTriggerMonitor` (`AudioDeviceCallback`) for wired/USB-C headphones and Bluetooth earbuds/speakers.
- **Automatic Duplicate Trigger Cleanup**: `EventTriggersStore.loadRules()` now auto-removes legacy/duplicate rules that overlap with the 8 built-in system event toggles, and `addEventTriggerRule()` blocks duplicate rule creation.

## v1.0.172 (Build 173) — WhatsApp Linked-Device Primary + App-Open Fallback + Full Chat Memory
- **Silent Linked-Device Primary Messaging**: `send_whatsapp_message` now automatically sends messages silently in background via the user's in-app Linked Device WhatsApp Bridge (zero WhatsApp app opening, zero Accessibility needed) whenever a linked WhatsApp account is ONLINE.
- **Automatic App-Open Fallback**: If no WhatsApp Linked Device is paired/ONLINE (or bridge send is unavailable), `send_whatsapp_message` seamlessly falls back to opening the Android WhatsApp app + Accessibility auto-send.
- **Full WhatsApp Contacts & Persistent Chat Memory**: Upgraded `whatsapp_automation_gateway` with `list_contacts`, `search_contacts`, and `chat_memory` actions (plus name-based recipient lookup across Linked Device memories) so Venom AI can see all WhatsApp contacts and always recall past WhatsApp chats/facts.

## v1.0.171 (Build 172) — 24/7 Foreground Service Event Triggers Fix
- **Dedicated 24/7 Foreground Service (`VenomEventTriggersService`)**: Moved Event Triggers completely out of `VenomViewModel` into its own independent `START_STICKY` Foreground Service (`stopWithTask="false"`, `foregroundServiceType="dataSync"`, dedicated notification channel `CHANNEL_EVENT_TRIGGERS`) so triggers keep working even when Venom AI is closed, swiped from Recents, or screen is locked.
- **ColorOS / RealmeUI / MIUI Charger Fix (`BatteryManager.EXTRA_PLUGGED`)**: Upgraded `VenomSystemEventReceiver` to track real-time `EXTRA_PLUGGED` state transitions inside `ACTION_BATTERY_CHANGED` alongside `ACTION_POWER_CONNECTED` / `ACTION_POWER_DISCONNECTED` (deduped) + `BluetoothAdapter.ACTION_CONNECTION_STATE_CHANGED`, so charger plug/unplug & Bluetooth fire reliably on every Android phone.
- **Standalone Gemini Live Native Voice + Short WakeLock**: `VenomEventTriggersService` speaks directly via Gemini Live native voice (`24kHz` PCM16 `AudioTrack`) using saved `SecurePreferences` (or routes through an active Live session when open), backed by a short 20s `PARTIAL_WAKE_LOCK` for screen-off reliability.
- **Auto-Restart on Reboot & Swipe-Away**: Added `VenomEventTriggersBootReceiver` (`BOOT_COMPLETED`, `LOCKED_BOOT_COMPLETED`, `MY_PACKAGE_REPLACED`, `ACTION_RESTART`).
- **Live Status & 1-Tap Battery Unrestricted UI**: Added live Foreground Service status badge and 1-tap `Allow Battery Unrestricted` button directly inside `EventTriggersScreen`.

# Venom Ai v1.0.170 (Build 171) — Multi-Session Live Transcript & Dedicated Local Chat History

### What's New
- **Top Bar `+` (New Chat Session) & History Controls on Live Transcript:**
  - Tap `+` in the top bar of Live Transcript to auto-save the current chat to your phone's local storage and start a completely fresh chat session (while keeping the bottom `+` attachment button untouched).
  - Tap the **History** clock icon in the top bar (or open **Chat History (Local)** from Menu Hub) to manage all saved sessions.
- **Dedicated Local Phone Chat History Screen (`ChatHistoryScreen`):**
  - 100% local on-device storage (`filesDir/venom_chat_sessions_v1.json`) — zero cloud dependency.
  - Auto-Title from first message, live **Search** across titles & messages, **Rename**, **Delete**, **ACTIVE** badge, and **1-Tap Resume** (loads all messages + restores AI conversation context seamlessly).
- **Includes All v1.0.169 Fixes:**
  - 100% Gemini Live native voice alerts (zero local phone TTS) & Background Guardian foreground service across minimized apps.

# Venom Ai v1.0.169 (Build 170) — Gemini Live Native Voice Alerts & Background Guardian Persistence

### What's Fixed
- **100% Gemini Live Native Voice (Zero Local Phone TTS):**
  - Event Triggers (Charger Connected/Disconnected, Battery Low/Full, Bluetooth, Headphones, Wi-Fi) and Incoming Messages Alerts now speak directly in **Venom's real Gemini Live AI voice** (via active Live session if connected, or output-only `GeminiLiveClient` + `AudioTrack` stream when idle/minimized).
  - Updated **Comms & Social Studio -> Messages Alerts -> Test Gemini Live Voice Alert** button to speak via real Gemini Live voice.
- **Minimized / Background Persistence Fix Across Other Apps:**
  - Added `FOREGROUND_SERVICE_DATA_SYNC` + `android:stopWithTask="false"` on `LiveSessionService` with a dedicated **Background Guardian** foreground mode (`LiveSessionService.startBackgroundGuard`).
  - Minimizing Venom AI to WhatsApp, YouTube, Instagram, or Home no longer freezes Event Triggers, Wi-Fi NetworkCallback, Notification Alerts, or active Live Voice sessions.
- **CI Build Stability:**
  - `gradle.properties` updated with 4 GB JVM + 4 GB Kotlin daemon heap (`org.gradle.workers.max=2`) and `VENOM_GITHUB_OWNER=mdshahiid09-bit`.
- **Documentation:**
  - Added full architecture & testing documentation in `docs/GEMINI_LIVE_VOICE_AND_BACKGROUND_FIX.md`.

# Venom Ai v1.0.168 (Build 169) — Real-Device Runtime Execution & Per-Event Toggles Fix

### What's Fixed & Upgraded
- **Event Triggers — Dedicated Per-Event ON/OFF Toggles + Real Execution**:
  - Built-in ON/OFF toggle switches + 1-tap Test buttons for all 8 phone events right at the top: **Charger Connected (Charge Laga)**, **Charger Disconnected (Charge Nikla)**, **Battery <= 20%**, **Battery 100% Full**, **Bluetooth Connected**, **Headphones Plugged In**, **Wi-Fi Connected**, and **Wi-Fi Disconnected**.
  - Fixed Android 13–15 broadcast delivery (`RECEIVER_EXPORTED`), replaced deprecated `CONNECTIVITY_ACTION` with real `ConnectivityManager.NetworkCallback` for Wi-Fi, and added edge-triggered battery threshold detection.
  - Replaced snackbar-only stubs with real **VenomSpokenAnnouncer (Android TTS)** spoken alerts, real **Battery Saver Settings** launch, and real **AI Prompt execution** (`sendStandaloneChatText`).
- **Messages Alerts — Real Spoken Output**:
  - Incoming notifications now actually speak aloud via `VenomSpokenAnnouncer` (respecting 3.5s silence gap, OTP redaction, and *"mat batao"* disable) + added **Test Spoken Message Alert** button.
- **Music & YouTube + Social Story Studio — Android 11–15 Package Visibility & FileProvider Fix**:
  - Added `social_posters/` to `file_paths.xml` so 9:16 Story sharing to Instagram & Facebook works without `FileProvider` failure.
  - Added YT Music, Spotify, Instagram, Facebook, `TTS_SERVICE`, and `MEDIA_PLAY_FROM_SEARCH` to `<queries>` in `AndroidManifest.xml`.
- **Mode & Voices + Venom Rules + Secret Settings**:
  - `applyVenomModeConfig()` & `restartVenomSessionForRules()` now auto-reconnect active Live sessions immediately.
  - `VoicePreviewPlayer` upgraded with `USAGE_MEDIA` AudioAttributes & multi-locale fallback (`en-IN` -> `hi-IN` -> `en-US`).
  - `Agentic Step Pill` now reflects real tool completion (`running` -> `done` / `error`) instead of a fixed timer.
  - Voice rules (`"Ab se hamesha..."`), Favourite Song command, and Secret Settings dynamic mood tracking now work in **both Live Voice and Text Chat**.

## v1.0.167 (Build 168) — 7-Module Modular Expansion (Mode & Voices, Venom Rules, Music/YouTube, Direct TLS Email/Alerts/Social, Secret Settings, AppLock & Privacy, Event Triggers)
- **Mode & Voices (`com.venomai.free.modes`)**: Normal Mode presets (`Venom Swift`, `Venom Soul`, `Venom`) + Advanced Agentic Mode (multi-step planning, live step pill, smart confirmation guard) + tap-to-preview Voices list.
- **Venom Rules (`com.venomai.free.rules`)**: Dedicated Menu Hub screen (legacy Global Instructions untouched), voice auto-save (`ab se hamesha...`), manual CRUD + Quick Presets, next-session apply + 1-tap Restart Session, safety/permissions always on top.
- **Music & YouTube (`com.venomai.free.media`)**: Default player (`YT Music` / `Spotify` / `YouTube`) + Favourite Song real playback + YouTube `@yourchannel` & Data API v3 live stats/latest video verification.
- **Comms & Social Studio (`com.venomai.free.comms`)**:
  - **Direct TLS SMTP Email**: Pure-Kotlin raw SSL/STARTTLS SMTP client (Gmail/Outlook/Yahoo/Zoho/iCloud auto-host + optional custom host/port, strict TLS, AES-256 local App Password, Check Connection, Send Test to Self, Delete, Signature, `mailto:` fallback).
  - **Messages Alerts**: Silence-only (`>=3.5s` gap), `mat batao` persistent OFF, app picker, skips silent/ongoing/calls/group summaries/Venom's own, OTP alert without reading digits, max 3/min per app.
  - **Social Media Studio**: Optional `@your_name` watermark, Instagram/Facebook default, 9:16 Canvas Daily Story with `PrivacyTopicFilter`, Auto Post toggle, WorkManager Scheduled Posts with honest `Ready (Not Posted)` status.
- **Secret Settings (`com.venomai.free.secret`)**: Dedicated 3-Tier Human Emotions Girlfriend Mode (`Friendly` / `Romantic` / `Intense 18+` with Pro/Max + Age + 2 confirmations, Custom Name, 4 Personality Vibes, Dynamic Mood Engine, UI-only next-session apply, minor auto-downgrade to Friendly; legacy `GirlfriendModeScreen` untouched).
- **AppLock & Privacy (`com.venomai.free.applock`)**: Salted SHA-256 PIN + Fake Decoy PIN (clean empty decoy dashboard) + native BiometricPrompt (Fingerprint/Face) + Voice Guardian Voice Unlock + `FLAG_SECURE` shield + Auto-Lock Timer + 5-try 30s lockout + Per-Section Lock.
- **Event Triggers (`com.venomai.free.triggers`)**: Real Battery/Charging, Bluetooth, Headphones & Wi-Fi `BroadcastReceiver`, 1-tap Templates, Custom Rule Builder, Quiet Hours, Cooldown Guard & live timestamped history log.
- **Docs & Tests**: Added `docs/MEGA_UPGRADE_V167.md` and `VenomMegaUpgradeEnginesTest.kt`.

## v1.0.166 (Build 167) — Owner Mode Voice Guardian (100% Free Offline Neural Speaker Lock)
- **Voice Guardian Module (`com.venomai.free.voiceguardian` + `docs/VOICE_GUARDIAN.md`)**:
  - Added 100% free, 100% offline on-device speaker verification directly inside the existing **Owner Voice ID** section (`OwnerVoiceIdScreen.kt`) with zero paid SDKs and zero cloud voice APIs.
  - Powered by **ONNX Runtime Android (`com.microsoft.onnxruntime:onnxruntime-android:1.22.0`, MIT)** running official `k2-fsa/sherpa-onnx` models: **Silero VAD (`silero_vad.onnx`)** + **NVIDIA NeMo TitaNet-Small (`nemo_en_titanet_small.onnx`)**.
  - **Lightweight APK + 1-Tap In-App Model Download**: Models download once into `context.filesDir/voice_guardian/` with a live progress bar (and auto-copy from `app/src/main/assets/` if pre-bundled via `termux_setup_and_publish.sh --bundle-models`). Automatically falls back to Venom AI's built-in offline MFCC engine if models aren't downloaded yet.
  - **3-Sentence Owner Enrollment & Encrypted Storage**: Quality-checked (`>= 1.2s` valid speech + RMS energy guard) centroid L2-normalized embedding stored locally in `EncryptedSharedPreferences` (AES-256) with **Low (0.45)** / **Medium (0.55)** / **High (0.65)** strictness selector and Delete Voiceprint control.
  - **Completely Silent Drop**: Unrecognized voices, TV, and background chatter are silently dropped in `LiveAudioEngine` before reaching Gemini Live — zero API calls, zero TTS replies, and zero UI banners.
- **Unit Tests & Release Helper**: Added `VoiceGuardianMathTest.kt`, `app/src/main/assets/MODELS_README.txt`, and `termux_setup_and_publish.sh`.

## v1.0.165 (Build 166) — Dedicated Backup & Restore Studio (.json Export/Share & Full-Screen Animated Merge-Only Restore — 100% FREE)
- **Dedicated Backup & Restore Screen (`BackupRestoreScreen.kt` + `docs/BACKUP_AND_RESTORE.md`)**:
  - Accessible from both **Menu Hub** and **Settings** (100% FREE across all plans).
  - **Backs up 100% real device data**: **Memories**, **Conversations** (Text Chat + Live Voice transcripts), and **Favourite Contacts**.
  - **Privacy Guaranteed**: **API keys**, **License**, and **Owner Voice Print** are strictly excluded so `.json` files are safe to store on Google Drive or share over WhatsApp.
- **Export & Share (`.json` + SHA-256 Checksum)**:
  - **Save backup file** (Android Storage Access Framework `application/json`) and **Share backup file** (`FileProvider` Share Sheet for WhatsApp / Drive / another device).
- **Advanced `.json`-Only Merge-Only Restore**:
  - Strictly validates `.json` extension, JSON syntax, Venom AI schema v1, and **SHA-256 payload checksum** with real error cards for invalid, empty, foreign, or tampered files.
  - Real preview card showing **New vs Already Present** counts with **3 selective checkboxes** (*Memories*, *Conversations*, *Favourite Contacts*).
  - **Merge-Only & Idempotent**: Never deletes existing device data; importing the same `.json` file twice adds `0` duplicates.
  - **Full-Screen Animated Real-Progress Overlay**: Glowing orbital progress ring + 5 live pipeline stages driven by real restore progress, ending on a real completion summary.
- **Unit Tests**: Added `VenomBackupRestoreEngineTest.kt`.

## v1.0.164 (Build 165) — Microphone Coexistence Guard (External App Mic Auto-Yield & Resume)
- **Fixed `"Gemini can't start when another app is using the microphone"` Conflict (`docs/MICROPHONE_COEXISTENCE_GUARD.md`)**:
  - Added pure-Kotlin `MicrophoneCoexistencePolicy` + `AudioManager.AudioRecordingCallback` inside `WakeWordForegroundService`: whenever another foreground app (Google Gemini, WhatsApp Voice Notes/Calls, Phone Calls, Voice Recorder, Camera) takes or silences the microphone (`isClientSilenced`, concurrent recording, or `MODE_IN_CALL`/`MODE_IN_COMMUNICATION`), Venom AI immediately stops and releases its background Vosk `AudioRecord` and automatically resumes `"Hey Venom"` listening 2.0 seconds after the external app releases the mic.
  - Added `OnAudioFocusChangeListener` to `LiveAudioEngine` so active Venom Live sessions gracefully release the microphone on permanent `AUDIOFOCUS_LOSS` or incoming phone calls instead of deadlocking the mic.
  - Preserved 1-tap `Pause Mic` / `Resume Mic` notification control for instant manual release before launching apps that pre-check `activeRecordingConfigurations`.
- **Unit Tests**: Added `MicrophoneCoexistencePolicyTest.kt` verifying yield triggers, 2.0s stable resume cooldown, and Live audio-focus loss handling.

## v1.0.163 (Build 164) — Custom Live Model ID Entry + Gemini 3.8 Live & Gemini 4 Live Reliability Fix
- **Manual Custom Live Model ID (`ModelsSectionScreen` + `docs/CUSTOM_LIVE_MODELS.md`)**:
  - Added a dedicated **Custom Live Model ID** configuration card inside **Live Models & Speed** so you can manually enter any Gemini Live API model ID (automatically strips accidental `models/` prefix and whitespace, validates format, persists in settings, and shows a live `CUSTOM ACTIVE` badge with one-tap `Apply Custom Model` and `Reset` controls).
  - Updated `PlanEntitlementEngine` so valid user-entered custom Live model IDs are never silently overwritten by plan sanitization while keeping paid built-in presets gated as configured.
  - Switching presets or applying a custom Live model ID now reconnects any active Live Voice session immediately so the new model takes effect right away.
- **Fixed `gemini-3.8-live` & `gemini-4-live` WebSocket Setup Bugs (All 5 Presets Kept Intact)**:
  - Aligned `GeminiLiveClient` WebSocket setup with Google's official `v1beta BidiGenerateContent` schema for next-gen native-VAD Live models (`gemini-3.8-live`, `gemini-4-live`), omitting incompatible legacy `temperature` and `automaticActivityDetection` overrides that caused `1007`/`1008` rejections or stalled turns.
  - Added Stage-1 same-model compatibility retry (`compatSetupMode`) in `VenomViewModel` before falling back, so `gemini-3.8-live`, `gemini-4-live`, and custom Live models retry cleanly with a minimal native setup payload if the endpoint rejects optional setup fields.
- **Unit Tests**: Added `customLiveModelNormalization_andNextGenNativeVadDetectionWorkCleanly` in `QuotaFallbackAndRedactionTest.kt`.

## v1.0.162 (Build 163) — Production Live Audio Playback & Voice Interrupt (Barge-In) Fix
- **Fixed "Transcript Shows But Voice Doesn't Speak" Bug (`docs/LIVE_AUDIO_AND_INTERRUPT_PIPELINE.md`)**:
  - `ResponsePlaybackController` now automatically clears any residual barge-in drop hold the instant a brand-new `responseId` begins playback so fast Gemini Live responses are never silently dropped while transcripts appear on screen.
  - `LiveAudioEngine` now uses a thread-safe, self-healing `AudioTrack` (`audioTrackLock`, 200ms smooth jitter buffer, 40ms sub-chunk writes) that automatically verifies `PLAYSTATE_PLAYING` before every write and rebuilds `AudioTrack` on `ERROR_DEAD_OBJECT` or OEM HAL resets so audio output never goes silent mid-session.
  - `GeminiLiveClient.notifyLocalInterrupt()` cleanly rotates `activeResponseId` on local barge-in, voice stop-word, and manual tap interrupt so the next AI turn is never rejected as finalized.
- **Production Voice Interrupt (Barge-In) Hardening**:
  - Reduced `BARGE_IN_DROP_HOLD_MS` from `1600ms` to `650ms` and added end-of-speech turn-closing (`sendAudioStreamEnd()`) during barge-in hold so Venom A.I. responds immediately after you interrupt instead of stalling on trailing silence.
  - Added adaptive speaker echo-ratio protection when hardware AEC is unavailable on loudspeaker, preventing false self-interrupts while keeping real user barge-in crisp and responsive.
- **Unit Tests**: Added `test11_newResponseAfterLocalBargeInAutoClearsGateAndPlaysImmediately` and `adaptiveEchoRatioGuard_preventsLoudspeakerSelfInterruptWithoutHardwareAec`.

## v1.0.161 (Build 162) — Voice Overlay Bottom Sheet Fix + Unit Test Build Fix
- **Voice Overlay Bottom Sheet Action Bar Fix (`docs/VOICE_OVERLAY_BOTTOM_SHEET.md`)**:
  - Permanently fixed squashed/broken bottom sheet action icons across all 11 overlay styles by locking `OverlayBottomActionBar` to `requiredHeight(56.dp)`, side buttons (`Chat`, `Close`, `Settings`, `Mic`) to circular `requiredSize(44.dp)` with crisp `20.dp` vector icons, and the center Stop button to `requiredSize(52.dp)`.
  - Upgraded `OverlaySheetHeight` budgets (`SMALL: 310–400dp`, `MEDIUM: 350–470dp`, `LARGE: 420–560dp`) and capped the scrollable `Speaking` reply box at `112.dp` so long replies never crush the bottom action bar.
  - Deduplicated redundant `"Venom AI"` subtitle in `OverlayHeaderRow` to show clean live state (`Listening`, `Thinking`, `Speaking`, `Ready`).
- **Build Fix (`IdentityLanguageStudioTest.kt`)**: Fixed `SystemPromptEngine().assemble(...)` instantiation so `:app:compileDebugUnitTestKotlin` passes cleanly alongside all v1.0.160 Identity & Language Studio features.

## v1.0.160 (Build 161) — Dedicated Identity & Language Studio (108+ Languages, User & Venom Gender — 100% FREE)
- **Dedicated Identity & Language Studio** (accessible from both **Menu Hub** and **Settings**, 100% FREE across FREE/PRO/MAX plans):
  - **User's Gender Profile**: Choose `Male`, `Female`, `Boy`, `Girl`, or `Other` for accurate pronouns, tone, and Hindi/Hinglish/multilingual verb agreement (`docs/USER_GENDER_PROFILE.md`).
  - **Venom's Gender Profile**: Choose `Male` or `Female` to control Venom A.I.'s own grammatical self-reference (`"main kar raha hoon"` vs `"main kar rahi hoon"`) plus an **"Auto-Switch Matching Male/Female Voice"** toggle (switches cleanly between Male `Fenrir` and Female `Aoede`, both 100% FREE; turn OFF to keep manual Voice Studio voice) (`docs/VENOM_GENDER_AND_LANGUAGES.md`).
  - **108+ Languages Engine (Default: Hinglish)**: Searchable 108-language catalog with native scripts, BCP-47 locales, region filter chips (`All`, `Indian`, `Global`, `Asian`, `European`, `Middle East`, `African`), **Default: Hinglish**, and an **"Understand & Auto-Reply in 100+ Languages"** toggle.
  - **Choose & Apply + Instant Live Refresh**: Explicit **Choose & Apply Changes** button saves settings atomically and immediately refreshes any active Gemini Live Voice session.
  - **Upgraded Voice/Chat `change_language` Tool**: Now resolves all 108+ languages by name, native script, or BCP-47 code while preserving exact declared tool count (`61`).
- **Unit Tests**: Added `IdentityLanguageStudioTest.kt` verifying 108-language catalog, Hinglish default, all 5 user gender options, FREE Male/Female voice entitlements, and `SystemPromptEngine` injection.

## v1.0.159 (Build 160) — Live Admin-Configured Free Tier AI Memory Sync
- **Dynamic Free Tier Memory (`SystemPromptEngine.kt`)**: Removed hardcoded `1h/day` Free plan text and injected live Admin Panel `/public/free_plan_policy` values (`dailyVoiceMinutes`, `allowToolsOnFree`, `allowPremiumFeaturesOnFree`, `allowGirlfriendModeOnFree`, `freeGirlfriendDailyMinutes`) directly into both Gemini Live Voice and Text Chat prompts so Venom AI always remembers and quotes the exact live limit (e.g. `3h/day` / `180 minutes/day`).
- **Documentation (`docs/ADMIN_FREE_TIER_AI_SYNC.md`)**: Documented the full Admin Panel → Firebase RTDB → `PlanEntitlementEngine` → `SystemPromptEngine` live sync flow.
- **Unit Test (`EntitlementSecurityTest.kt`)**: Added Test 8 verifying dynamic 3-hour (`180 min/day`) Admin policy injection.

## v1.0.157 (Build 158) — Dedicated Screen Vision Glow Studio (20 FREE Styles) & Venom A.I. Pronunciation Fix
- **Dedicated Screen Vision Glow Studio (`ScreenVisionGlowStudioScreen.kt` + `docs/SCREEN_VISION_GLOW_STUDIO.md`)**: Brand-new dedicated section accessible from Menu Hub and Settings, 100% FREE across all plans (FREE / PRO / MAX).
- **20 FREE 4-Side Screen Glow Animations**: Expanded to 20 styles across 10 motion modes (`Running Dual Comet`, `Aurora Flow`, `Lightning Spark`, `Corner Radar`, `Liquid Rainbow`, `Cyber Pulse`, `Breathing`, `Prism Sweep`, `Pulse Chase`, `Orbit Wave`).
- **Deep Customization & Triggers**: Added **Corner Radius** (Auto or 0–64dp), **Direction** (`Clockwise`, `Reverse`, `Dual Opposite`), **3-Color Custom Gradient Picker**, **Thickness / Speed / Glow Intensity** sliders, **Live Full-Screen Preview**, and an optional **Hey Venom / Voice Listening** glow trigger.
- **100% FREE AI Voice/Chat Edge Tools**: Unlocked `list_edge_styles`, `set_edge_style`, `update_edge_setting`, and `preview_edge_style` on all plans.
- **Bug Fix — "Venom A.I." Pronunciation**: Fixed live voice & update announcement pronunciation in `SystemPromptEngine.kt` and `VenomViewModel.kt` so the assistant always pronounces **"Venom A.I." ("वेनम ए-आई")** clearly with separate letters A and I.
- **Zero Regressions**: WhatsApp Automation, Paid Plan Security Hardening (`v1.0.156`), wake word, Vosk, and Build Studio untouched.

## v1.0.156 (Build 157) — Critical Paid Plan & Entitlement Security Hardening
- **Security Audit Report (`docs/SECURITY_AUDIT_PAID_PLAN.md`)**: Documented all entitlement bypass vectors, remediation steps, and 7 manual verification scenarios.
- **Single Source of Truth (`security/EntitlementManager.kt`)**: Centralized `AccessSource` (`Free`, `PaidSubscription`, `UserOwnApiKey`), `EntitlementTier`, `PaidFeature`, and read-only `StateFlow<Entitlement>` with zero AI-callable mutation methods.
- **Live API Key Verification (`security/ApiKeyVerificationService.kt`)**: Enforced per-provider format validation + real lightweight HTTP validation + SHA-256 fingerprint persistence in encrypted storage + immediate HTTP `401/403` revocation and downgrade.
- **AI & Tool Layer Lockdown**: Expanded `PlanEntitlementEngine.ALL_LOCKED_TOOLS` from 23 to all 50 paid tools, enforced code-level `entitlementManager.canUseTool(...)` before tool execution in `VenomViewModel`, injected read-only `[APP-VERIFIED ENTITLEMENT STATE]` guard into `SystemPromptEngine`, gated overlay/edge setting updates, and updated `ApiKeySectionScreen` with live verification badge + `Test & Verify Connection` button.
- **Automated Security Tests (`EntitlementSecurityTest.kt`)**: Added 7 unit tests covering repeated chat lies, fake keys, live-verified BYOK keys, 401 revocation, prompt injection, paid subscribers, and app restarts.
- **Zero Regressions**: WhatsApp Automation (Parts 1–4), wake word, Vosk, Build Studio UI, and all existing features untouched.

# Release Notes — Venom Ai v1.0.155

## What's New & Fixed (WhatsApp Baileys v7.2.0 `bad-request` Fix + Part 4 Complete)
- **Permanent `bad-request` Delivery Fix (`whatsapp-bridge`)**: Upgraded from legacy `@whiskeysockets/baileys@6.7.16` to official **`baileys@^7.2.0`** (modern LID/USync/proto support), added `makeCacheableSignalKeyStore` in `whatsappManager.js`, updated `mongoAuthState.js` for Baileys v7 `SignalKeyStore`, and added detailed `SEND_FAILED` logging.
- **Account Card Buttons & Real Linked-Device Logout**: Fixed hidden/off-screen `Logout` button with a clean 2-row visible action layout + Logout confirmation dialog (`sock.logout()` unlinks from WhatsApp Linked Devices too).
- **Part 4A — Live Voice & Transcript `whatsapp_automation_gateway` Tool**: Added `WhatsAppVoiceGateway.kt` (tool #61 in `GeminiLiveClient`, gateway tool #10 in `VenomToolRegistry`, updated all 4 tool-count unit tests) supporting `send_message`, `list_accounts`, `recent_chats`, and `toggle_automation` while strictly enforcing global + per-account `liveVoiceAndTranscriptSend` toggles.
- **Part 4B — Standalone Owner Admin Panel (`admin-panel-whatsapp/`)**: Added ready-to-use `admin-panel-whatsapp/index.html` for live health checks, Global Kill-Switch, 8 real-time feature toggles, per-plan & anti-ban limits, and live connected accounts monitor with 1-tap Force Disconnect.

---

# Release Notes — Venom Ai v1.0.154

## What's Fixed (WhatsApp Automation — Real Delivery, Country Code & Instant Feedback)
- **Baileys JID & Self-Message Fix (`whatsapp-bridge`)**: `sendTextMessage` now resolves canonical self-JID via `jidNormalizedUser(sock.user.id)` for self-tests and verifies external numbers via `sock.onWhatsApp(...)`, returning real errors if a number is not on WhatsApp.
- **Instant Snackbar Feedback**: Every Test Send, rule/persona save, and error now pops up immediately as a Snackbar even when scrolled down.
- **Dedicated Country Code (`+91`) Input**: Split Country Code (`+91` default, editable) and Phone Number fields in the 8-digit pairing card, plus strict 11–15 digit country-code validation on both app and bridge so Indian numbers never accidentally pair under `+92` or wrong country codes.
- **1-Tap Remove for Logged-Out / Failed Cards**: Added `DELETE /api/accounts/:accountId` on the bridge and a `Remove` button on `LOGGED_OUT` / `PAIRING` / `ERROR` cards.

---

# Release Notes — Venom Ai v1.0.153

## What's New (WhatsApp Automation Part 3 + Zero-Setup Firebase RTDB Auto-Config)
- **Zero-Setup User Experience (No Render URL or Auth Token Fields)**: Removed all technical Render Bridge URL and Bridge Auth Token input fields from the end-user Android app. Bridge connection, Kill-Switch, and real-time feature toggles are now managed centrally by the Owner Admin Panel and synced live via Firebase RTDB (`/public/whatsapp_automation`).
- **Complete 9-Screen WhatsApp Automation Suite**:
  1. **Accounts & 8-Digit Pairing Hub**: Multi-account linking via 8-digit pairing code (no QR needed), pause/resume, logout, and real test send.
  2. **AI Instructions & Persona Studio**: Zero hardcoded AI models — live provider model fetching (`Fetch Live Models`), custom system instructions, tone, language, reply delay, and **Live Voice & Transcript Send** toggle.
  3. **Smart Rules Engine**: Keyword/contains/exact/regex auto-reply rules with instant enable/disable and delete.
  4. **Long-Term Contact Memory Manager**: Inspect, edit, and clear per-contact remembered facts & summaries.
  5. **Scheduler & Safe Bulk Broadcast**: Anti-ban paced scheduled messages and safe delayed broadcasts.
  6. **Smart Human Handover**: Keyword triggers, AI confidence handover, and automatic cooldown pause when a human replies.
  7. **Contact Whitelist / Blacklist & Group Filter**: Fine-grained control over DMs, unknown contacts, and group replies.
  8. **Lead / Order CRM Tracker**: Auto-captured leads, contact notes, and status tracking.
  9. **Live Logs & Anti-Ban Health**: Real-time event log stream and live anti-ban health score (0–100).
- **Strict Real States & Admin Gates**: When Owner Admin hasn't configured the bridge yet or enables the global Kill-Switch / feature disable, users see clean, honest status banners instead of fake or dummy data.
- **Updated Documentation**: Added Part 3 guide and Firebase RTDB `/public/whatsapp_automation` JSON schema to `docs/WHATSAPP_AUTOMATION.md`.

---

# Release Notes — Venom Ai v1.0.152

## What's Fixed (WhatsApp Automation — Strict Real Verification, Empty & Error States)
- **Zero Fake/Dummy Bridge Acceptance**: `Verify & Connect` now strictly validates URL format, rejects placeholder/demo URLs or short tokens, verifies `service == "venom-whatsapp-bridge"` + `dbConnected == true` on `/health`, AND verifies the exact `BRIDGE_AUTH_TOKEN` via authenticated `/api/accounts` before saving or unlocking the screen.
- **Real Error States**: Wrong URLs, non-Venom servers, disconnected MongoDB Atlas, or wrong Auth Tokens (`HTTP 401`) now keep the Bridge Setup card open, clear stale data, and display the exact real error banner.
- **Real Empty & Locked States**: Removed default `100/100 HEALTHY` dummy metrics when unverified or when no account is linked; pairing and live logs stay cleanly locked behind real bridge verification.
- **Unit Tests**: Added `WhatsAppBridgeValidationTest` verifying strict input & health-gate checks.
