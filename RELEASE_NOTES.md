# Venom AI v1.0.193 (Build 194) — Permanent "Not found" Fix + Full Termux-Grade Autonomous `agy` Coding

- **Permanent `"Not found"` (HTTP 404) Fix (`TaskProviderClient.kt`)**: Added automatic graceful fallback from `POST /v1/chat/stream` to `POST /v1/chat/completions` when an older bridge process is running, plus auto-sync of bridge status after every successful reply.
- **Full Termux-Grade Autonomous `agy` Coding (`venom_agy_bridge.mjs` + `TaskAgentOrchestrator.kt`)**:
  - Passes `--dangerously-skip-permissions` in `accept-edits`/`auto` modes so `agy` creates/edits files and runs shell/code commands autonomously without stalling on interactive permission prompts.
  - Added dedicated `buildAntigravitySystemPrompt()` so `agy` uses its real native coding tools directly in the workspace (with Long-Term Coding Memory injected) instead of old JSON tool wrappers.
  - Tracks and returns `touchedFiles` in both streaming and fallback endpoints so created files open as previewable/downloadable Artifact Cards.
- **UI Polish**: Fixed `Setup Linux Engine` / `Start Engine` button contrast on dark surfaces in `TasksTabContent.kt`.
