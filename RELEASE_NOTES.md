# Venom AI v1.0.195 (Build 196) — Full Antigravity CLI Account/Agents/MCP/Plugins Studio + Full ~350 MB Linux Engine Fix

- **Fixed Built-In Engine Boot Loop (`attempt #16...`)**: Added pre-flight health checks (`RootFS`, `PRoot`, `Node 22`, `agy CLI`, `Auth`), removed `-b /sys` & `LD_PRELOAD`, added clean `env -i` + exponential backoff, and surfaced **Live Engine Diagnostics Logs** directly on Page 1 (`Antigravity Engine & Auth`).
- **Always-Visible Account & Auth Controls**: `Official Sign-In`, `Paste Auth Code / Token + Submit`, `Sign Out`, `Update CLI`, and live account email/status are now ALWAYS visible and accessible on Page 1.
- **Full Antigravity CLI Agent Features (`4. Agents, MCP & Plugins`)**: Added dedicated page wired to live `agy agents` (with `--agent` selector), `agy mcp list`, `agy plugin list`, and `agy conversations list` + `Clean Old Conversations`.
- **Full ~350–400 MB ARM64 Linux Coding Environment (`build-linux-rootfs.yml`)**: Upgraded RootFS image to include full developer toolchain (`build-essential` GCC/G++/Make, Node 22 + TypeScript + tsx + pnpm, Python 3 + pip + venv, Git, ripgrep, jq, sqlite3, openssh, and pre-installed `agy` CLI).
