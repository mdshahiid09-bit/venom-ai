# Venom Ai Release Notes — v1.0.116 (Build 117)

## Complete Phases 1–8 Safe Upgrade

### Phase 3: Full-App UI/UX Design Studio (12 Paid Themes + Voice Switching)
- Added `UiDesignTheme.kt` & `UiDesignCustomizationScreen.kt` with **12 Paid-Only Full-App Design Systems** (*3D Claymorphism Pro, Liquid Glassmorphism, Cyberpunk HUD 2099, Minimalist Obsidian, Royal Gold Luxury, Neo-Brutalist Pop, Synthwave Retro, Bio-Organic Zen, Holo-Matrix Sci-Fi, Arctic Frost, Crimson Stealth, Solarized Paper*) plus **Default Clay** reset.
- Made `VenomColors`, `VenomAiTheme`, and `ClayColors` reactive to the active design system app-wide.
- Added `set_ui_design_tool` for hands-free voice theme switching with automatic PRO/MAX entitlement gating.

### Phase 4: Hardware Control Gateway & API 31+ Wi-Fi Diagnostics
- Upgraded `executeGetWifiStatus()` in `DeviceToolsExecutor.kt` to Android 12+ `NetworkCapabilities.transportInfo as? WifiInfo` with RSSI dBm, Link Speed (Mbps), 2.4/5/6 GHz Band, and IPv4 address.
- Added `Phase4HardwareTools.kt` (`hardware_control_gateway`): Flashlight with **SOS Morse blink**, Per-Stream Volume Control (Media/Ring/Alarm/Call/Notification), Do Not Disturb modes, and Hinglish/English Smart App Launcher.

### Phase 5: Hybrid Screen Vision & Live Camera Vision PiP
- Added `ScreenVisionManager.kt` + `VenomAccessibilityService` hooks (`read_screen_tool` & `screen_action_tool`) for reading live UI trees and executing `tap`, `long_press`, `type`, `scroll`, `back`, `home`, and `recents` with `dispatchGesture` coordinate fallback.
- Added `LiveCameraVisionPip.kt` (CameraX `Preview` + `ImageAnalysis` ~1 FPS JPEG streaming to `GeminiLiveClient.sendVideoFrame()`) with Front/Back lens flip, Free `5/day` vision quota (Unlimited on PRO/MAX), and strict privacy guarantee (`unbindAll()` immediately on OFF).

### Phase 6: Communication, Notifications & Emergency SOS
- Added `Phase6CommunicationSosTools.kt` (`communication_sos_gateway`): Contacts Create & Search, Notification Reader & Dismiss (`VenomNotificationListenerService.dismissNotification`), SMS Assist, and **Emergency SOS** (live GPS Maps link + SMS + Emergency Call with explicit voice confirmation).

### Phase 7: Productivity, Local SQLite Organizers, ML Kit QR/OCR & Media
- Added `VenomLocalDatabase.kt` (native Android `SQLiteOpenHelper` with `expenses`, `voice_notes`, `habits`, `parking_spots` tables) and `VenomReminderWorker.kt` (WorkManager scheduled local notifications).
- Added `Phase7ProductivityMediaTools.kt` (`productivity_media_gateway`): Alarms/Timers, Calendar Events, Expense Tracker, Voice Notes, Habit Streaks, on-device **ML Kit Barcode/QR & Text OCR** scanner, Media Key Controls, `.m4a` Voice Memo Recorder, and procedural `AudioTrack` Ambient/Focus Noise.

### Phase 8: Weather/AQI, Nearby Places, Parking Saver & Translator
- Added `Phase8WeatherTravelTools.kt` (`weather_travel_gateway`): Live Weather & AQI via free **Open-Meteo HTTPS API**, Nearby Places via Maps deep links, GPS Parking Spot Saver & Walking Navigation, and 20+ Language Voice Translator helper.

### Permissions, Stability & Testing
- Synced `CAMERA`, `ACCESS_FINE_LOCATION`, `ACCESS_COARSE_LOCATION`, `WRITE_CONTACTS`, `SEND_SMS`, `READ_CALENDAR`, `WRITE_CALENDAR`, `SET_ALARM`, and Maps/SMS `<queries>` across `AndroidManifest.xml` and `PermissionsSectionScreen.kt`.
- Preserved all 41 existing tools + native `googleSearch` grounding with zero duplicates.
- Added `Phases3To8UpgradeTest.kt` and updated `AGENTS.md`.
