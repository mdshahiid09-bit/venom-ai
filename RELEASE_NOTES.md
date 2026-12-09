# Venom Ai — Release v1.0.118 (Build 119)

## What's New — Vosk Offline Wake Word (`Hey Venom`)
- **Real Offline Wake Word Detection (`VoskWakeWordEngine` + `WakeWordMatcher`)**:
  - Integrated official Vosk Android SDK (`com.alphacephei:vosk-android:0.3.75@aar` + `net.java.dev.jna:jna:5.18.1@aar`, 16KB page-size compatible) with R8/ProGuard keep rules for release builds.
  - Uses constrained Vosk phrase grammar (`["hey venom", "hi venom", "ok venom", "hey venum", "hey benom", "venom", "[unk]"]`) with 2500ms cooldown and false-trigger filtering (rejects `[unk]` and isolated `"venom"` from TV/music).
- **Safe Vosk Model Manager (`VoskModelManager`)**:
  - Validates real `vosk-model-small-en-in-0.4` files (`am/final.mdl` >= 100 KB, `conf/model.conf`, `graph/` or `ivector/`) and copies atomically into app internal storage (`filesDir/vosk-models/vosk-model-small-en-in-0.4`).
  - Supports bundled APK assets (`app/src/main/assets/vosk-model-small-en-in-0.4/`), automatic scan of `/storage/emulated/0/Download/vosk-model-small-en-in-0.4`, Android SAF **Import Folder**, and SAF **Import ZIP** recovery (zero fake/dummy files).
- **Online & Offline Dual-Mode Wake Handoff**:
  - **Online Mode**: Vosk detects `"Hey Venom"` offline → synchronously releases `AudioRecord` → launches Gemini Live session.
  - **Offline Mode**: Vosk detects `"Hey Venom"` offline → captures a 5.5s offline voice command → executes supported local device tools (flashlight/torch, battery, time, volume, brightness, mute, vibrate, dark/reading mode, Wi-Fi/Bluetooth status, DND) and responds via offline Android `TextToSpeech` (never fakes Gemini Live offline).
- **Single Foreground Microphone Service & Clean Mic Ownership**:
  - Extended existing `LiveSessionService` (`FOREGROUND_SERVICE_TYPE_MICROPHONE`) with Wake Word Standby mode and a persistent notification Stop button — zero duplicate services, full Android privacy indicator compliance, deterministic mic release before Gemini Live, and automatic safe resume when Gemini Live ends.
- **Voice & Loudspeaker Settings Integration**:
  - Added Offline Wake Word (`Hey Venom` • Vosk) controls directly inside **Settings → Voice & Loudspeaker**: Wake Word ON/OFF, Background Listening ON/OFF, live Listening Status, Vosk Model Status, `Scan Downloads` / `Import Folder` / `Import ZIP` recovery, and real `Test 'Hey Venom'` verification.
- **Automated Unit Tests (`VoskWakeWordTest`)**:
  - Added JVM unit tests for wake phrase matching, Indian-English pronunciation variants, TV/music false-trigger rejection, cooldown enforcement, Vosk JSON parsing, real model folder validation, and offline command parsing.

---

## Previous Release Highlights (v1.0.117 / Build 118)
- 60fps Live Orb Animations (`VenomOrb` + `PremiumOrbRenderers`) & 1-Tap Sticky Bottom Apply Bar in Customization.
- Auto-Synced Live Tool Inventory (48+ Active Tools across `SystemPromptEngine`, `CustomerLicenseModels`, `AdminSystemAdvisor`, and Plan screens).
- Chat `+` Multimodal Attachment Picker (Images, PDFs, & Code/Text files).
- Full-Screen Real Camera UI (`FullScreenLiveCameraOverlay`) with Flash/Torch, 1x/2x Zoom, Lens Flip, Capture & Ask, and Live AI Vision.
- Universal UI Design Theme Contrast Fix (`VenomColors.onAccent` + theme-aware `GlassFillStrong`).
