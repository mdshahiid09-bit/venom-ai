# Venom AI — Multi-Agent Task Tab, Hidden Terminal & Multimodal Studio (`v1.0.143`)

## Architecture Overview
- **Zero Breakage**: All new capabilities live in isolated packages (`com.venomai.free.terminal.*`, `com.venomai.free.taskagent.*`) and new UI screens (`TaskAgentSettingsScreen.kt`, `TaskMediaModals.kt`), leaving existing 57 tools, Wake Word overlay, 4-Side Edge Vision, Screen Vision, and Live Transcript UI untouched.
- **Live Transcript Header Fix**: Removes the fallback to `GeminiChatClient.DEFAULT_CHAT_MODEL` ("Gemini 2.5 Flash") in `ChatScreen.kt`, displaying the user's actual active/selected model (`uiState.activeLiveModelId ?: uiState.settings.modelId`).
- **Chat `Transcript | Tasks` Tab Switcher**:
  - `Transcript` tab: 100% unchanged Live Transcript experience.
  - `Tasks` tab: Same Transcript-style bubble/chip UI + dedicated Task Settings icon button + `+` button mode menu (Camera, Photo, File/PDF, Generate Image, Generate Video, Quick Macros) + inline media/file preview/download/modify cards + 2-second subtle terminal status chip.
- **Master Multi-Agent Flow**:
  - Gemini Live receives a voice/chat command -> calls `task_agent_gateway(action="run_task")` -> `TaskAgentOrchestrator` executes multi-step work using configured Task AI Provider + `VenomFileManagerEngine` / `VenomTerminalEngine` -> Gemini Live inspects progress and delivers a crisp voice summary on completion.
- **Hidden Terminal & File Manager Engine**:
  - 100% hidden (no Menu Hub or main Settings entry); default root `/storage/emulated/0`.
  - On-demand file/folder CRUD, duplicate APK/large file scanner, real `/system/bin/sh` shell, PDF text/OCR extraction, APK metadata, ZIP archive ops, ML Kit image OCR, and `.venom_trash` safe undo recovery.
  - Delete/Overwrite/`rm` strictly requires confirmation with exact file name + size.
- **BYOK Plan Gating**:
  - User-supplied API key works on all plans (Free/PRO/MAX); built-in key gives Free users basic Ask Anything & file read/list while PRO/MAX unlocks full Terminal, File Modify, and Image/Video Generation.
