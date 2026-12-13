# Venom AI — Built-In Linux Coding Engine & Antigravity CLI (`agy`) Architecture

> **Status:** Production Verified (`v1.0.197`, Build 198)  
> **Runtime:** 100% Zero-Termux Standalone ARM64 Debian Bookworm Linux + Static `libproot.so` + Node.js 22 LTS + Python 3 + GCC/G++/Make + Antigravity CLI (`agy 1.5.30+`)

---

## 1. High-Level Architecture

```
Venom AI Android App (Kotlin + Jetpack Compose)
 ├── Tasks Tab / TaskAgentOrchestrator.kt
 │     ├── Real-Time NDJSON Stream (POST /v1/chat/stream) + automatic /v1/chat/completions fallback
 │     ├── CodingMemoryStore (long-term project memory injected via buildAntigravitySystemPrompt)
 │     └── Workspace Diff Auto-Attach (touchedFiles)
 ├── Antigravity Control Center (TaskAgentSettingsScreen.kt)
 │     ├── 1. Antigravity Engine & Auth (Official OAuth, Auth Code Paste, Sign Out, Update CLI, 5 Health Badges, Live Logs)
 │     ├── 2. Models Studio (Live Google-plan models, Reasoning Effort auto-guard, Agent Mode)
 │     ├── 3. Quota & Account Usage (Live `agy usage` telemetry & meters)
 │     ├── 4. Agents, MCP, Plugins & Console (`agy agents`, `agy mcp add/remove`, `agy plugin install/remove`, Linux/agy CLI Console, Conversations)
 │     └── 5. Built-In Linux Engine (1-tap ~400-450 MB ARM64 RootFS download, PAX+POSIX symlink extractor, PRoot status)
 ├── VenomLinuxEnvManager.kt
 │     └── Downloads `venom-linux-arm64.tar.gz`, extracts with canonicalFile path guard + PAX (`x`) + POSIX symlinks/hardlinks, verifies `usr/bin/node`
 └── VenomBridgeService.kt (24/7 Foreground Watchdog + Boot Auto-Start)
       └── Launches `libproot.so` -> `/usr/bin/node /venom_bridge/venom_agy_bridge.mjs` on `127.0.0.1:8787`
             └── Wraps `/root/.local/bin/agy` inside isolated Debian Bookworm ARM64 RootFS
```

---

## 2. Built-In ARM64 Linux RootFS (`build-linux-rootfs.yml`)

The standalone Linux environment is built automatically on GitHub Actions (`docker buildx build --platform linux/arm64`) and published to GitHub Release tag `linux-rootfs-v1` as `venom-linux-arm64.tar.gz`:

- **Base OS:** `debian:bookworm-slim` (ARM64 / `aarch64`)
- **Compilers & Toolchains:** `build-essential` (GCC, G++, Make), `pkg-config`, `libssl3`, `libstdc++6`
- **JavaScript / TypeScript:** Node.js 22 LTS, `npm`, `typescript`, `tsx`, `pnpm`
- **Python:** Python 3, `pip`, `venv`
- **Dev & CLI Utilities:** `git`, `ripgrep`, `jq`, `sqlite3`, `openssh-client`, `curl`, `wget`, `zip`, `unzip`, `nano`, `vim-tiny`
- **Antigravity CLI:** Pre-installed official `agy` binary (`/root/.local/bin/agy` symlinked to `/usr/local/bin/agy`)

### Android NDK Static PRoot (`build-release.yml`)
During APK builds, `.github/workflows/build-release.yml` automatically bundles static ARM64 `libproot.so` and `libproot_loader.so` into `app/src/main/jniLibs/arm64-v8a/`, ensuring execute permissions on Android 10–15 (`targetSdk 35`) via `applicationInfo.nativeLibraryDir`.

---

## 3. Bridge HTTP API (`127.0.0.1:8787`)

Implemented with zero external npm dependencies in `scripts/venom_agy_bridge.mjs` (bundled into `app/src/main/assets/venom_agy_bridge.mjs`):

| Endpoint | Method | Purpose |
|---|---|---|
| `/v1/ping` | `GET` | Ultra-fast `<2ms` watchdog liveness probe (zero subprocesses) |
| `/v1/status` | `GET` | Full telemetry: `agyInstalled`, `authenticated`, `accountEmail`, `cliVersion`, `models`, `quotaMetrics`, `agents`, `mcpServers`, `plugins`, `conversations` |
| `/v1/models` | `GET` | Live Google-plan models parsed from `agy models` |
| `/v1/quota` | `GET` | Live usage & quota meters parsed from `agy usage` |
| `/v1/auth/login` | `POST` | Spawns headless `agy login` (`SSH_CONNECTION=1`) and returns OAuth URL |
| `/v1/auth/submit-code` | `POST` | Pipes pasted OAuth Auth Code / Token into `agy login` stdin |
| `/v1/auth/logout` | `POST` | Runs `agy logout` |
| `/v1/cli/update` | `POST` | Runs `agy update` |
| `/v1/cli/exec` | `POST` | Executes real `agy` or Debian Linux bash commands inside the engine |
| `/v1/mcp/add`, `/v1/mcp/remove` | `POST` | Adds/removes MCP servers via `agy mcp add/remove` |
| `/v1/plugin/install`, `/v1/plugin/remove` | `POST` | Installs/removes plugins via `agy plugin install/remove` |
| `/v1/conversations/clean` | `POST` | Cleans old CLI sessions via `agy conversations clean` |
| `/v1/chat/stream` | `POST` | Real-time NDJSON streaming (`agy -p ... --output-format stream-json`) + live tool steps + workspace diff |
| `/v1/chat/completions` | `POST` | Non-streaming fallback endpoint |

---

## 4. Key Production Safeguards

1. **Android Canonical Path Extraction (`VenomLinuxEnvManager.kt`):** Anchors extraction to `destDir.canonicalFile` so Android's `/data/user/0` vs `/data/data` symlink never causes path-traversal guards to skip tarball entries, and parses both GNU LongName (`L`/`K`) and PAX (`x`) extended headers.
2. **Model/Effort Conflict Guard (`venom_agy_bridge.mjs` & `TaskProviderClient.kt`):** Models whose IDs already encode an effort tier (e.g., `gemini-4-hydrogen-xhigh`, `gemini-4-hydrogen-medium`) automatically omit `--effort` so `agy` never rejects the request with `conflicts with --effort=...`.
3. **Headless OAuth & TLS inside PRoot (`VenomBridgeService.kt`):** Launches with `PROOT_NO_SECCOMP=1`, `PROOT_LOADER`, `--link2symlink`, `SSH_CONNECTION=1`, `XDG_CONFIG_HOME=/root/.config`, `SSL_CERT_FILE=/etc/ssl/certs/ca-certificates.crt`, and auto-provisioned `/etc/resolv.conf`.
