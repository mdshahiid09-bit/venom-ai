# Venom AI Changelog

## [1.0.252] - 2026-12-16 (`feature/honest-command-execution`)
### Fixed
- **Honest Command Execution (`GeminiLiveClient.kt`)**: Pinned `[STRICT HONEST COMMAND EXECUTION — ZERO FAKE SUCCESS]` at the top of `pinnedPriorityBlock` so Gemini 4 Live / 3.8 Live (65K-TPM compact mode) never truncates tool-honesty rules or fakes "kar diya" without running tools.
- **Compact Live Tool Mismatch (`GeminiLiveClient.kt`)**: Fixed 8 mismatched tool names in `buildCompactLiveToolsJsonArray` so all 25 core command tools (`call_contact`, `list_memories`, `web_search_tool`, `set_wifi`, `set_bluetooth`, `set_dnd`, `search_contact`, etc.) are actually declared and callable on Gemini 4 Live.
- **False `NOISE_GUARD` Command Blocking (`VenomViewModel.kt`)**: Prevented `NOISE_GUARD` from blocking real user voice commands when the live mic is active and unmuted while keeping muted-mic and sleep-standby protection 100% intact.
### Added
- `app/src/test/java/com/venomai/free/HonestCommandExecutionTest.kt` verifying all 25 compact tools match real declarations and honesty directive is pinned.
