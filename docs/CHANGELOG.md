## [1.0.253] - 2026-12-16 (`fix/strict-screen-vision-on-off`)
### Fixed
- **100% Strict Screen Vision OFF Lock (`ScreenVisionPrivacyGuard.kt`, `VenomToolRegistry.kt`, `VenomViewModel.kt`)**: Blocked `read_screen_tool` (screenshot + OCR + UI tree) completely whenever Screen Vision is OFF or paused on a sensitive app, and immediately notifies Gemini Live so it never describes or guesses screen content when OFF.
- **Full High-Clarity Screen Vision When ON (`VenomViewModel.kt`, `VenomToolRegistry.kt`)**: Upgraded live capture from `512px/48` to crisp `896px/72` paired with full 55-element UI text map on every screen change, instant capture on tapping `SCREEN ON`, and prevented `read_screen_tool` from killing persistent 4-side neon glow with a 4.2s auto-hide timer.

# Venom AI Changelog

## [1.0.252] - 2026-12-16 (`feature/honest-command-execution`)
### Fixed
- **Honest Command Execution (`GeminiLiveClient.kt`)**: Pinned `[STRICT HONEST COMMAND EXECUTION — ZERO FAKE SUCCESS]` at the top of `pinnedPriorityBlock` so Gemini 4 Live / 3.8 Live (65K-TPM compact mode) never truncates tool-honesty rules or fakes "kar diya" without running tools.
- **Compact Live Tool Mismatch (`GeminiLiveClient.kt`)**: Fixed 8 mismatched tool names in `buildCompactLiveToolsJsonArray` so all 25 core command tools (`call_contact`, `list_memories`, `web_search_tool`, `set_wifi`, `set_bluetooth`, `set_dnd`, `search_contact`, etc.) are actually declared and callable on Gemini 4 Live.
- **False `NOISE_GUARD` Command Blocking (`VenomViewModel.kt`)**: Prevented `NOISE_GUARD` from blocking real user voice commands when the live mic is active and unmuted while keeping muted-mic and sleep-standby protection 100% intact.
### Added
- `app/src/test/java/com/venomai/free/HonestCommandExecutionTest.kt` verifying all 25 compact tools match real declarations and honesty directive is pinned.
