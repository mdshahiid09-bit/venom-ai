# Venom AI — Antigravity CLI Coding Engine & Built-In Linux Architecture

Venom AI's Tasks tab is powered exclusively by **Antigravity CLI (`agy`)** — eliminating rate-limited third-party API-key providers in favor of real Termux/Linux-grade agentic coding, live execution visibility, official Google-plan models and quota, long-term coding memory, and a standalone optional ARM64 Linux engine.

---

## 1. Architecture Overview

1. **Android UI & Orchestrator (`TasksTabContent.kt`, `TaskAgentSettingsScreen.kt`, `TaskAgentOrchestrator.kt`)**
   - Connects to the local Antigravity Bridge (`http://127.0.0.1:8787`, cleartext localhost allowed via `network_security_config.xml`).
   - Streams real-time NDJSON progress events (`POST /v1/chat/stream`) directly into the expandable **Live Antigravity Activity Timeline** so users watch files being created, edited, read, and commands executed in real time.
   - Auto-detects created/modified workspace files after each turn and attaches previewable/exportable **Artifact Cards** (Live HTML WebView Preview, PDF Renderer, Code Preview, Export to Downloads, Share).
   - Automatically records touched files and coding context into **Long-Term Coding Memory** (`CodingMemoryStore.kt`: Global + Per-Project memory).

2. **Antigravity Bridge (`scripts/venom_agy_bridge.mjs` & `assets/venom_agy_bridge.mjs`)**
   - Zero-dependency pure Node.js HTTP server wrapping verified `agy 1.5.29+` CLI flags (`-p`, `--model`, `--effort`, `--mode`, `--sandbox`, `--add-dir`, `--continue`, `--output-format stream-json`).
   - **Endpoints**:
     - `GET /v1/status` — CLI version, authentication state, parsed `modelEntries`, parsed `quotaMetrics`, raw `quotaText`, uptime, PID.
     - `GET /v1/models` — Live Google-plan models from `agy models`.
     - `GET /v1/quota` — Live account quota & usage telemetry from `agy usage`.
     - `POST /v1/auth/login` — Spawns interactive `agy login` with stdin open and returns the official OAuth URL.
     - `POST /v1/auth/submit-code` — Pipes the user's pasted OAuth Auth Code / Token directly into `agy login` stdin and syncs live models + quota immediately.
     - `POST /v1/auth/logout` — Runs `agy logout`.
     - `POST /v1/chat/stream` — Real-time NDJSON stream emitting `step`, `delta`, `final` (with `touchedFiles`), and `error` events.
     - `POST /v1/chat/completions` — Non-streaming fallback endpoint.

3. **Dedicated Production Control Center (`TaskAgentSettingsScreen.kt`)**
   - **Antigravity Engine & Auth**: Live connection status, `agy` CLI version, Official Google Sign-In, OAuth Auth Code/Token paste & submit, Sign Out, Bridge URL, and `VenomBridgeService` controls.
   - **Models Studio**: Searchable live models catalog from `agy models` with tier badges, active checkmark, **Reasoning Effort** selector (`none | low | medium | high | xhigh | max`), **Execution Mode** (`accept-edits | auto | plan`), Sandbox toggle, and Session Continuity (`--continue`).
   - **Quota & Account Usage**: Live parsed quota progress meters, usage metrics cards, and raw `agy usage` CLI telemetry viewer.
   - **Built-In Linux Engine (~350–400 MB)**: 1-tap ARM64 RootFS downloader, SHA-256 verifier, pure-JVM `tar.gz` extractor (`VenomLinuxEnvManager.kt`), `libproot.so` detector, and 1-tap Uninstaller.
   - **Coding Workspace & Memory**: Switch between Isolated Sandbox (`venom_sandbox`) and Custom Folder, plus full Global & Per-Project Long-Term Coding Memory manager.

---

## 2. Phase 2 & 3 — Zero-Termux Built-In Linux Engine & 24/7 Service

- **`VenomLinuxEnvManager.kt`**: Downloads `venom-linux-arm64.tar.gz` (~350–400 MB) from GitHub Releases (`linux-rootfs-v1`) or a custom URL, verifies optional SHA-256, and safely extracts it into `filesDir/venom_linux_rootfs`.
- **`VenomBridgeService.kt` + `VenomBridgeBootReceiver.kt`**:
  - Android `ForegroundService` (`foregroundServiceType="dataSync"`, `START_STICKY` when 24/7 Keep-Alive is enabled).
  - Extracts bundled `assets/venom_agy_bridge.mjs` to `filesDir/venom_bridge/`.
  - Auto-launches `node venom_agy_bridge.mjs` inside `venom_linux_rootfs` via `libproot.so` with an automatic restart watchdog, or monitors an external Termux bridge on `127.0.0.1:8787`.
  - Optional **24/7 Keep-Alive & Boot Auto-Start** toggle in Settings.
- **GitHub Actions RootFS Builder (`.github/workflows/build-linux-rootfs.yml`)**:
  - Builds a minimal Debian Bookworm ARM64 RootFS with Node.js 22 LTS, Python 3, Git, and coreutils via QEMU/Docker Buildx, computes SHA-256, and publishes `venom-linux-arm64.tar.gz` directly to GitHub Release `linux-rootfs-v1`.

---

## 3. Quick Start (Termux Power Users)

Start the bridge once in Termux (or keep it running 24/7):

```bash
node "/storage/emulated/0/Venom Ai/venom-ai/scripts/venom_agy_bridge.mjs"
```

Background 24/7 auto-restart loop in Termux:

```bash
termux-wake-lock
nohup sh -c 'while true; do node "/storage/emulated/0/Venom Ai/venom-ai/scripts/venom_agy_bridge.mjs"; sleep 2; done' > ~/venom_bridge.log 2>&1 &
```

1. Open Venom AI → **Tasks** tab → tap **Official Sign-In**.
2. Complete sign-in in the browser, copy the Auth Code / Token, paste it in **Paste Antigravity Auth Code / Token**, and tap **Submit**.
3. Open **Tasks Settings → Models Studio** to pick your Google-plan model & reasoning effort, and **Quota & Account Usage** to inspect live quota.
