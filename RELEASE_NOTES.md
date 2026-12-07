## What's New in Venom AI v1.0.52

### 3 Real Audit Edge-Case Fixes
- **Background WhatsApp & YouTube Launch (`DeviceToolsExecutor.kt`):** Upgraded `send_whatsapp_message` and `play_youtube` to use Android 14/15 BAL-safe `launchIntentSafelyOnMain()` with foreground/Accessibility/Overlay verification so background commands never fail silently or make fake claims.
- **Bluetooth Headset Priority (`LiveAudioEngine.kt`):** Connected Bluetooth (`BLE`/`SCO`), USB, or wired headsets now automatically take audio routing priority over the phone speaker.
- **Hindi & Multilingual YouTube Auto-Play (`VenomAccessibilityService.kt`):** Added Hindi YouTube accessibility keywords (`बार देखा`, `मिनट`, `सेकंड`, `घंट`, `प्रायोजित`, `विज्ञापन`) alongside English for reliable first-video auto-play.
