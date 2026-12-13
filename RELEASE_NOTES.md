## v1.0.201 (Build 202)
- **Fixed Localhost `ERR_CONNECTION_REFUSED` & Trailing `%60` Backtick Bug**:
  - `venom_agy_bridge.mjs` now probes any localhost URL mentioned by `agy` to verify it is actually reachable; if `agy`'s temporary server exited (e.g. port 8080), Venom automatically finds `index.html` (from `file:///...`, workspace, or `/root`) and hosts it persistently on its own always-alive **`http://127.0.0.1:8788/index.html`** server!
  - Stripped markdown backticks (`` ` ``) and trailing punctuation from localhost URL extraction in both bridge and Android UI so Chrome never gets `%60`.

## v1.0.200 (Build 201)
- **Automatic Localhost Website Preview Server (`http://127.0.0.1:8788`)**: Whenever Antigravity CLI creates or edits a website/HTML game/web app (including automatic `npm install && npm run build` for Vite/Node projects), Venom AI automatically launches a live localhost server and attaches a **Live On Localhost** card in Tasks chat.
- **1-Tap Copy Link, Open Live & Stop Server**: Every hosted website card includes **Copy Link** (copies exact URL to clipboard), **Open Live** (launches in phone browser), and **Stop** server controls.

## v1.0.199 (Build 200)
- **Permanently Removed Hardcoded Non-Antigravity Models (`llama-3.3-70b-versatile`, etc.)**: Scrubbed legacy `heavyModel`/`fastModel`/`fallbackModel` auto-switching in `TaskAgentOrchestrator.kt`, `TaskAgentConfigStore.kt`, `TaskAgentModels.kt`, and `venom_agy_bridge.mjs` so long coding prompts ALWAYS use your selected live Antigravity CLI (`agy`) model.

## v1.0.198 (Build 199)
- **Fixed Blank `"Task completed."` Reply Bug**: Upgraded `parseAgyStreamObject()` in `venom_agy_bridge.mjs` with a multi-schema recursive extractor (handles Gemini `candidates/parts`, Antigravity native `response/message/data/payload`, Anthropic `content` blocks, and OpenAI `choices`) PLUS an automatic `--output-format text` safety fallback if `stream-json` ever exits 0 with empty parsed text.
- **Instant `<50ms` Sync Cache**: Added stale-while-revalidate caching to `GET /v1/status` so tapping Sync responds immediately while refreshing CLI telemetry in the background.

## v1.0.197 (Build 198)
- **Fixed `--model` vs `--effort` Conflict**: Models with embedded effort tiers (e.g., `gemini-4-hydrogen-xhigh`, `gemini-4-hydrogen-medium`) now automatically omit `--effort` in both `venom_agy_bridge.mjs` and `TaskProviderClient.kt` so `agy 1.5.30` chat & coding work immediately without `invalid model selection` errors.
- **Updated Production Docs**: Refreshed `docs/ANTIGRAVITY_CODING_ENGINE.md` with the complete verified Zero-Termux Built-In Linux Engine & Antigravity CLI architecture and HTTP API reference.

## v1.0.196 (Build 197)
- **RootFS Extraction Critical Fix (`VenomLinuxEnvManager.kt`)**: Fixed Android `/data/user/0` vs `/data/data` `canonicalPath` mismatch that caused tar.gz extraction to skip files; added full PAX (`'x'`) extended header parser (`path=` / `linkpath=`), live extraction file counter, and post-extract `usr/bin/node` verification.
- **Zero-Timeout Bridge Watchdog (`VenomBridgeService.kt` + `venom_agy_bridge.mjs`)**: Added instant `<2ms` `GET /v1/ping` health probe so watchdog never spawns 7 `agy` subprocesses on poll, deduplicated Live Engine Logs, and wired `XDG_CONFIG_HOME` / `XDG_DATA_HOME` / `NODE_EXTRA_CA_CERTS`.
- **100% Real Antigravity CLI Suite**: Added real `agy mcp add/remove`, `agy plugin install/remove`, and a Built-In Linux & `agy` CLI Command Console right inside **4. Agents, MCP, Plugins & Console** (plus fixed duplicate menu numbering).

# Venom AI v1.0.195 (Build 196) — Full Antigravity CLI Account/Agents/MCP/Plugins Studio + Full ~350 MB Linux Engine Fix

- **Fixed Built-In Engine Boot Loop (`attempt #16...`)**: Added pre-flight health checks (`RootFS`, `PRoot`, `Node 22`, `agy CLI`, `Auth`), removed `-b /sys` & `LD_PRELOAD`, added clean `env -i` + exponential backoff, and surfaced **Live Engine Diagnostics Logs** directly on Page 1 (`Antigravity Engine & Auth`).
- **Always-Visible Account & Auth Controls**: `Official Sign-In`, `Paste Auth Code / Token + Submit`, `Sign Out`, `Update CLI`, and live account email/status are now ALWAYS visible and accessible on Page 1.
- **Full Antigravity CLI Agent Features (`4. Agents, MCP & Plugins`)**: Added dedicated page wired to live `agy agents` (with `--agent` selector), `agy mcp list`, `agy plugin list`, and `agy conversations list` + `Clean Old Conversations`.
- **Full ~350–400 MB ARM64 Linux Coding Environment (`build-linux-rootfs.yml`)**: Upgraded RootFS image to include full developer toolchain (`build-essential` GCC/G++/Make, Node 22 + TypeScript + tsx + pnpm, Python 3 + pip + venv, Git, ripgrep, jq, sqlite3, openssh, and pre-installed `agy` CLI).
