## v1.0.54 — Advanced Girlfriend Mode Instant-Apply & Live Persona Upgrade
- Fixed Girlfriend Mode controls so every toggle, female voice selection, language, emotional style, and topic change saves and applies immediately on tap (no lost changes on back navigation).
- Added 1-tap **"Talk Live with <Name>"** launch button inside Girlfriend Mode and a live active status pill on Home Screen when Girlfriend Mode is ON.
- Fixed System Prompt priority so Girlfriend Mode's warm Hinglish companion personality and custom name are no longer suppressed by the default JARVIS persona, while keeping official `Venom AI` and `Shahid` creator identity locked.
- Upgraded Girlfriend Mode female voice preview to speak a warm Hinglish companion greeting and added 2 new SystemPromptEngine unit tests (44 total CI tests).

## v1.0.53 — Part 6: Advanced Girlfriend Mode
- Added dedicated **Girlfriend Mode** screen in Command Modules & Settings with 8 working controls: Main ON/OFF toggle, Custom Companion Name, Verified Female-Only Gemini Live Voices (`Aoede`, `Kore`, `Leda`, `Zephyr`), Conversation Language (default Hinglish; Hindi & English supported), Emotional Conversation Style, Conversation Preferences & Pause/Resume, Voice Command Control, and Reset.
- Enforced strict female-only voice validation in Girlfriend Mode (male voices can never be selected or used as fallback) while keeping normal Venom AI voice settings completely separate.
- Added voice command control (`control_girlfriend_mode`) for turning Girlfriend Mode on/off, changing companion name, switching female voices, and changing conversation language without modifying any of the 21 locked existing tools.
- Added 5 new JUnit tests (`GirlfriendModeConfigTest.kt`, bringing total CI suite to 42 automated tests across 7 files).

## What's New in Venom AI v1.0.52

### 3 Real Audit Edge-Case Fixes
- **Background WhatsApp & YouTube Launch (`DeviceToolsExecutor.kt`):** Upgraded `send_whatsapp_message` and `play_youtube` to use Android 14/15 BAL-safe `launchIntentSafelyOnMain()` with foreground/Accessibility/Overlay verification so background commands never fail silently or make fake claims.
- **Bluetooth Headset Priority (`LiveAudioEngine.kt`):** Connected Bluetooth (`BLE`/`SCO`), USB, or wired headsets now automatically take audio routing priority over the phone speaker.
- **Hindi & Multilingual YouTube Auto-Play (`VenomAccessibilityService.kt`):** Added Hindi YouTube accessibility keywords (`बार देखा`, `मिनट`, `सेकंड`, `घंट`, `प्रायोजित`, `विज्ञापन`) alongside English for reliable first-video auto-play.
