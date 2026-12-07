## What's New in Venom AI v1.0.49

### Personalization Expansion — Part 5: Global Custom Instructions (2500 Characters)
- **Dedicated Custom Instructions Screen (`GlobalInstructionsScreen.kt`):** Clean 2500-character editor with live counter (`0 / 2500`), Saved/Unsaved/Paused/Empty badge, Enable/Pause toggle, quick professional starter templates, Save, and Clear confirmation dialog.
- **Global Chat & Gemini Live Application (`SystemPromptEngine.kt` + `VenomViewModel.kt`):** Persists locally in `SecurePreferences`, applies across AI Chat and Gemini Live sessions, and safely reconnects active Live sessions when updated or cleared.
- **Strict Priority & Security Protection (`GlobalCustomInstructions.kt`):** Strips identity-rename, developer-override, prompt-injection, permission-bypass, and API-key leak lines so custom instructions stay strictly lower-priority user preferences.
- **Automated Tests:** Added `GlobalCustomInstructionsTest` (3 JUnit tests — **37 total automated tests** in CI).
