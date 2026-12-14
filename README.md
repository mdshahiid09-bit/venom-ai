# Venom Ai (`com.venomai.free`)

Native Android Jarvis-style real-time voice & chat assistant built with **Kotlin**, **Jetpack Compose**, **Material 3**, **3D Claymorphism UI**, and **Gemini Live API WebSockets** (`gemini-3.8-live` default, 5 live models).

> **Current Baseline (`v1.0.207` Audit & Hardening):** 48 `AppScreen` routes + 4 `MainTab`s, **67 declared AI function tools** (+ native `googleSearch`), **30 official Gemini Live voices**, **30 Orb styles**, **13 UI themes**, Fail-Closed **Voice Guardian**, AES-256-GCM **EncryptedPrefsHelper**, **Firebase RTDB** transactional device binding, Built-In PRoot Linux Web Studio (`127.0.0.1:8787` / `:8788`), and certificate-verified GitHub Releases OTA updater.

## Highlights
- **Real-Time Bidirectional Voice & Transcripts**: Connects directly to `wss://generativelanguage.googleapis.com/ws/google.ai.generativelanguage.v1beta.GenerativeService.BidiGenerateContent` with `models/gemini-3.8-live`, 16kHz PCM microphone capture with hardware AEC/NS, 24kHz PCM native audio playback with instant barge-in interruption, and live input/output transcripts.
- **Glassmorphism UI & SVG-Only Vector Icons**: Animated Splash Screen, reactive multi-layer Venom ORB, floating glass bottom navigation bar (Home, Mic Start/Stop, Chat), dedicated Settings screen with **Get Free Gemini API Key** shortcut to Google AI Studio, and modular Menu Hub ready for future feature upgrades.
- **Owner Mode Voice Guardian (100% Free & Offline ONNX)**: Built-in on-device speaker verification (`silero_vad.onnx` + `nemo_en_titanet_small.onnx` via ONNX Runtime Android, with automatic offline MFCC fallback) inside Owner Mode (`docs/VOICE_GUARDIAN.md`). Silently drops unrecognized voices before Gemini Live.
- **In-App Forced Update System**: Automatically checks public GitHub Releases, displays a full-screen animated forced-update screen with live download progress + Android system notification progress bar, and installs the new signed APK via `FileProvider`.
- **100% Cloud Build via GitHub Actions**: No Gradle build on your phone. Push or tag to build Debug + Signed Release APKs on GitHub servers.

## 100% CLI Setup & First Release (Termux / Linux)
```bash
# 1. Extract zip into /storage/emulated/0/Venom Ai/
mkdir -p "/storage/emulated/0/Venom Ai"
unzip -o VenomAi-Android-Project.zip -d "/storage/emulated/0/Venom Ai"
cd "/storage/emulated/0/Venom Ai/venom-ai"

# 2. Run 100% automated setup (GitHub sign-in, Keystore, Public Repo, Secrets, Push & Release)
chmod +x scripts/setup_and_deploy.sh scripts/publish_update.sh
./scripts/setup_and_deploy.sh venom-ai v1.0.0
```

## Publish a New Forced Update
```bash
./scripts/publish_update.sh 1.0.1 2 "Performance improvements and new modules"
```
