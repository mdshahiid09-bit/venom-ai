# Venom Ai (`com.venomai.free`)

Native Android Jarvis-style real-time voice assistant built with **Kotlin**, **Jetpack Compose**, **Material 3**, **Glassmorphism UI/UX**, and the official **Gemini 3.8 Live API (`gemini-3.8-live`)** over WebSockets.

## Highlights
- **Real-Time Bidirectional Voice & Transcripts**: Connects directly to `wss://generativelanguage.googleapis.com/ws/google.ai.generativelanguage.v1beta.GenerativeService.BidiGenerateContent` with `models/gemini-3.8-live`, 16kHz PCM microphone capture with hardware AEC/NS, 24kHz PCM native audio playback with instant barge-in interruption, and live input/output transcripts.
- **Glassmorphism UI & SVG-Only Vector Icons**: Animated Splash Screen, reactive multi-layer Venom ORB, floating glass bottom navigation bar (Home, Mic Start/Stop, Chat), dedicated Settings screen with **Get Free Gemini API Key** shortcut to Google AI Studio, and modular Menu Hub ready for future feature upgrades.
- **Owner Mode Voice Guardian (100% Free & Offline ONNX)**: Built-in on-device speaker verification (`silero_vad.onnx` + `nemo_en_titanet_small.onnx` via ONNX Runtime Android, with automatic offline MFCC fallback) inside Owner Mode (`docs/VOICE_GUARDIAN.md`). Strict fail-closed 5-sample enrollment, fast `320ms` gate, and automatic typed-chat lock when active.
- **Venom Lab Full-Screen Studios (`v1.0.340`)**: `Venom Keyboard Studio`, `Venom Skills Studio`, `Venom Notes Studio`, `Admin GitHub Ops`, `Diagnostics & Health Lab` (real device/RTDB/ONNX/R8 self-test + redacted report copy), and `Voice Macros Studio` (policy-gated multi-step routines).
- **Canonical Shared RTDB Contract**: `docs/rtdb_contract.json` (`v1.1.1`) prevents drift between Android and Web Admin Panel.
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
