# Venom AI v1.0.189 (Build 190) — Production Antigravity CLI Coding Studio

- **Real-Time Live AI Work Streaming (`/v1/chat/stream`)**: Watch every file created, code edited, shell command run, and reasoning step live inside the expandable Antigravity Activity Timeline + live streaming preview card, with automatic workspace file diffing into previewable/downloadable Artifact Cards.
- **Dedicated Production Control Center Pages**:
  1. **Antigravity Engine & Auth**: Official Google Sign-In, OAuth Auth Code/Token paste & submit, Sign Out, Bridge URL, and 24/7 Service controls.
  2. **Models Studio**: Searchable live Google-plan models from `agy models` with tier badges, active checkmark, Reasoning Effort (`none|low|medium|high|xhigh|max`), Execution Mode (`accept-edits|auto|plan`), Sandbox, and Session Continuity (`--continue`).
  3. **Quota & Account Usage**: Live parsed `agy usage` progress bars, telemetry tiles, and raw CLI output viewer.
  4. **Built-In Linux Engine (~350-400 MB)**: `VenomLinuxEnvManager` + `VenomBridgeService` 24/7 Foreground Service + `VenomBridgeBootReceiver` + GitHub Actions ARM64 RootFS builder (`.github/workflows/build-linux-rootfs.yml`).
  5. **Workspace & Long-Term Coding Memory**: Switchable Sandbox vs Custom Folder + Global/Project memory manager.
- **Permanent Removal of Rate-Limited Task Providers**: Removed OpenRouter, Groq, Gemini API, OpenAI, DeepSeek, and Custom OpenAI from Tasks Settings and auto-migrated legacy configs cleanly to Antigravity CLI (`agy`).
- **Complete Production Documentation**: Added `docs/ANTIGRAVITY_CODING_ENGINE.md`.
