# Venom AI — Complete Feature Inventory & Status Matrix (`FEATURE_STATUS.md`)

**Legend:**
- `WORKING`: Verified in current source and logic/unit-tested where present
- `PARTIAL`: Core flow exists but has edge-case bugs, stale metadata, or incomplete wiring
- `BROKEN`: Confirmed defect prevents correct execution or violates critical invariant
- `MISSING`: Documented/expected capability absent or stubbed
- `UNVERIFIED`: Requires live Android device hardware, Firebase project secrets, or Render/WhatsApp server to runtime-verify

---

## 1. Screens Inventory (48 `AppScreen` Routes + 4 `MainTab`s + 1 Orphaned Screen)

> **Post-Repair Sync (`v1.0.207` Audit Pass):** Fixed `EncryptedPrefsHelper` across all secret stores, `GitHubUpdateManager` certificate pinning, fail-closed `VoiceGuardianEngine` + `MIN_LIVE_VERIFY_DURATION_MS`, `VoiceGateStateMachine` window bound, `LiveAudioEngine` `< API 31` BT SCO + `AudioDeviceCallback`, `GeminiLiveClient` 67-tool count, `run_website` preview handler, BAL-safe tool launches, honest Accessibility WA confirmation, IST server-time quota keys, atomic RTDB `runTransaction` device binding, mandatory `ForcedUpdateScreen` enforcement, `venom_agy_bridge.mjs` sync, and `BuyPlanScreen` / `SectionScreens` / `MyProjectsGridScreen` / `admin-panel-whatsapp` cleanups. *(On-device mic/hardware/Accessibility UI interactions and external Firebase/Render servers remain `UNVERIFIED` without physical device hardware.)*

| # | Route / Component | Feature Area | Status | Notes |
|---|---|---|---|---|
| 1 | `Splash` (`SplashScreen.kt`) | Startup splash & initialization | WORKING | Auto-transitions to `Main` after init |
| 2 | `AuthLandingScreen` (`auth/`) | Google 1-Tap Sign-In Gate | WORKING | Hardcoded fallback Web Client ID noted |
| 3 | `Main` -> `Home` (`HomeScreen.kt`) | Voice HUD, 30 Orbs, timer, camera, barge-in pill | WORKING | Header weighting prevents action squish |
| 4 | `Main` -> `Chat` (`ChatScreen.kt` Transcript) | Multi-modal REST Chat, PDF/Image attach, tool chips | WORKING | Verified attachments + fallback models |
| 5 | `Main` -> `Tasks` (`TasksTabContent.kt`) | Task Agent + Web Build Studio + Preview `:8788` | PARTIAL | Localhost preview works; `run_website` live tool broken (`No handler registered`); `agy_bridge` copy out of sync |
| 6 | `Main` -> `Memories` | Persistent memory cards, manual lock, edit/delete | WORKING | Backed by atomic `MemoryStore` |
| 7 | `Main` -> `Modules` / `MenuHub` (`MenuHubScreen.kt`) | Quick launcher to studios & settings | WORKING | Subtitle counts updated dynamically in most cards |
| 8 | `SettingsHub` (`SettingsScreen.kt`) | Main configuration hub | WORKING | Monitors Accessibility/Notification resume state |
| 9 | `ApiKeySection` | Gemini API Key Vault + live key verification | PARTIAL | Plaintext SharedPreferences fallback on AEAD fail |
| 10 | `ChatVisionSection` | Multi-provider Chat/Vision config | PARTIAL | Key missing from `allStoredSecrets()` log redaction |
| 11 | `ModelsSection` | Live model picker (5 models + custom ID) | PARTIAL | `extended-thinking` preset/language-tool sync edge cases |
| 12 | `VoiceAudioSection` | Voice audio routing, loudspeaker, AEC | PARTIAL | `< API 31` BT SCO + missing `AudioDeviceCallback` |
| 13 | `WakeWordDebugSection` (`WakeWordDebugScreen.kt`) | Offline Vosk wake-word diagnostics | UNVERIFIED | Hardware mic + 36MB model download needed |
| 14 | `PersonaSection` | AI Persona presets & system prompt | WORKING | Validated in `SectionScreens.kt` |
| 15 | `TelemetrySection` | Real-time WS/VAD/VoiceGate telemetry | WORKING | Read-only live diagnostics |
| 16 | `UpdatesSection` + `ForcedUpdateScreen` | GitHub Releases updater & progress HUD | PARTIAL | Missing APK cert SHA-256 verification; always skippable even when `forceUpdate=true` |
| 17 | `AboutSection` | App/developer identity & version info | WORKING | Locked via `DeveloperIdentity` |
| 18 | `CustomizationSection` (`CustomizationScreen.kt`) | 30 ORBs gallery (8 Free + 22 PRO AGSL/Canvas) | WORKING | Android 13+ AGSL + API < 33 Canvas fallback |
| 19 | `UiDesignStudioSection` (`UiDesignCustomizationScreen.kt`) | 13 UI Themes (Clay + 12 Pro) | WORKING | Reactive `ClayColors` / `VenomColors` |
| 20 | `VoiceStudioSection` (`VoiceStudioScreen.kt`) | 30 Voices catalog (16M + 14F) + live preview | PARTIAL | `SectionScreens.kt:1178` still exposes legacy `VenomPresets.voices` |
| 21 | `PersonalInfoSection` (`PersonalInfoScreen.kt`) | Personal profile + dynamic DOB age | WORKING | Sanitized prompt injection protection |
| 22 | `CustomInstructionsSection` (`GlobalInstructionsScreen.kt`) | 2500-char custom instructions + safety filter | WORKING | Strips identity/safety overrides |
| 23 | `GirlfriendModeSection` (`GirlfriendModeScreen.kt`) | 5 personas, female-only voices, Hinglish/Hindi/EN | WORKING | Enforces female voices & quota caps |
| 24 | `PlansLicenseSection` (`PlansLicenseScreen.kt`) | Plan inspection, license activation, device slots | PARTIAL | Device binding uses non-atomic RTDB read-then-write |
| 25 | `AdminCommandCenterSection` (`AdminCommandCenterScreen.kt`) | Master Admin RTDB stats, plan preview, lab | PARTIAL | `fetchLiveAdminStats()` relies on reading `/users` |
| 26 | `BuyPlanSection` (`BuyPlanScreen.kt`) | Upgrade tiers & feature matrix | PARTIAL | Copy bug at line 207 claims `8 voices` instead of `30` |
| 27 | `PermissionsSection` (`PermissionsSectionScreen.kt`) | Runtime & special OS permission dashboard | PARTIAL | Review parity with manifest permissions |
| 28 | `MemoriesSection` | Full Memory Vault management | WORKING | Manual lock preserved |
| 29 | `LogsSection` | Live diagnostic logs + export | PARTIAL | Redaction misses `chatVisionConfig.apiKey` |
| 30 | `VoicePersonalitySection` | Delivery style & prosody options | WORKING | Synced to `SystemPromptEngine` |
| 31 | `OwnerVoiceIdSection` (`OwnerVoiceIdScreen.kt`) | Owner/Family enrollment (10-sentence wizard) | BROKEN | Neural fallback returns `isOwner=true`; 480ms gate blocked by `1200ms` floor |
| 32 | `InterruptBargeInSection` (`InterruptBargeInScreen.kt`) | Barge-in & acoustic echo sensitivity | PARTIAL | Live barge-in verification affected by 1200ms Voice Guardian bug |
| 33 | `FavoriteContactsSection` & `FavoriteContactsSettingsSection` | Priority calling & quick contacts | WORKING | Uses `EncryptedSharedPreferences` without fallback |
| 34 | `UltraBatterySaverSection` (`UltraBatterySaverScreen.kt`) | FPS throttle & particle reduction on low battery | WORKING | Dynamic BroadcastReceiver cleaned in `onCleared()` |
| 35 | `VoiceOverlaySection` | Floating voice overlay popup settings | UNVERIFIED | Requires `SYSTEM_ALERT_WINDOW` on device |
| 36 | `ScreenEdgeSection` & `ScreenVisionGlowStudioSection` | Ambient edge glow effects | PARTIAL | Referenced via callbacks; edge styles tool wired |
| 37 | `IdentityLanguageStudioSection` | Language / regional locale controls | WORKING | Respects model `languageCode` compatibility |
| 38 | `BackupRestoreSection` (`BackupRestoreScreen.kt`) | `.json` export/merge restore + SHA-256 checksum | WORKING | Properly excludes API keys, license, voiceprints |
| 39 | `ModeVoicesSection` | Execution modes (Standard / Agentic) + speed | WORKING | Updates agentic progress bar |
| 40 | `VenomRulesSection` | User IF-THEN automation rules | WORKING | Persisted locally |
| 41 | `MusicYouTubeSection` | Music & YouTube playback preferences | WORKING | Token/prefs stored via `EncryptedSharedPreferences` (remove fallback) |
| 42 | `CommsSocialStudioSection` (`CommsSocialStudioScreen.kt`) | Direct TLS SMTP email + story scheduler | PARTIAL | SMTP store has plaintext SharedPreferences fallback on AEAD error |
| 43 | `SecretSettingsSection` | Private encrypted vault & decoy PIN settings | PARTIAL | `SecretGirlfriendEngine` has plaintext SharedPreferences fallback |
| 44 | `AppLockPrivacySection` (`AppLockScreen.kt`) | Real/Decoy PIN + Biometric + `FLAG_SECURE` | PARTIAL | `AppLockStore` has plaintext SharedPreferences fallback |
| 45 | `EventTriggersSection` (`EventTriggersScreen.kt`) | Battery/charging/BT event automation triggers | WORKING | Unregisters callbacks cleanly |
| 46 | `ChatHistorySection` (`ChatHistoryScreen.kt`) | Multi-session transcript archive & recall | WORKING | Preserves transcripts across sessions |
| 47 | `TaskAgentSettingsHub` (`TaskAgentSettingsScreen.kt`) | Multi-provider task coding agent configuration | PARTIAL | Uses `venom_task_agent_keys_fallback` plaintext store |
| 48 | `ImageGenerateSection` (`ImageGenerateSettingsScreen.kt`) | AI Image/Flow video studio settings | WORKING | Linked to `+` picker in Tasks tab |
| 49 | `TranscriptChatModelSection` | Standalone chat model selector | WORKING | Fallback chain verified |
| 50 | `WhatsAppAutomationSection` (`whatsapp/ui/`) | Cloud WhatsApp Linked-Device bridge UI | PARTIAL | `WhatsAppBridgeConfigStore` stores `bridgeAuthToken` in plaintext `SharedPreferences` |
| — | `MyProjectsGridScreen` (Orphaned) | Legacy APK/Web project grid | BROKEN | Unreachable in `AppScreen`; contains banned APK build prompts & raw emojis |

---

## 2. Declared AI Tools Matrix (67 Function Declarations + `googleSearch`)

| Category | Tools | Count | Declaration -> Execution Wiring | Status |
|---|---|---|---|---|
| **Device Controls & Phone** | `set_torch`, `get_time`, `get_battery`, `open_app`, `set_volume`, `set_wifi`, `get_wifi_status`, `set_bluetooth`, `get_bluetooth_status`, `set_brightness`, `get_brightness`, `set_dnd`, `get_dnd_status`, `search_contact`, `call_contact`, `get_recent_notifications`, `manage_favorite_contacts` | 17 | `GeminiLiveClient` -> `DeviceToolsExecutor` | **PARTIAL** (6 BAL `startActivity` bugs; `+91` blind dialing prefix) |
| **Media & Messaging** | `play_youtube`, `send_whatsapp_message` | 2 | `GeminiLiveClient` -> `DeviceToolsExecutor` -> `WhatsAppVoiceGateway` / `VenomAccessibilityService` | **BROKEN** (Accessibility WA auto-send returns success on launch before actual send; YT ad/first-result automation fragile) |
| **Memory & Cross-Session** | `remember`, `forget`, `list_memories`, `search_past_sessions` | 4 | `GeminiLiveClient` -> `DeviceToolsExecutor` -> `MemoryStore` / `ChatSessionHistoryStore` | **WORKING** |
| **Admin Diagnostic Tools** | `admin_system_audit`, `admin_inspect_logs`, `admin_feature_lab`, `admin_user_plan_inspector`, `admin_export_diagnostics` | 5 | `GeminiLiveClient` -> `DeviceToolsExecutor` -> `VenomViewModel.executeAdminTool` | **PARTIAL** (Declared to non-admin clients too, though runtime-blocked; `admin_feature_lab` desc omits `open_admin_center`) |
| **Build Studio Web Preview** | `run_website` | 1 | `GeminiLiveClient` -> `AIToolOrchestrator` -> **MISSING in `VenomViewModel.executeApprovedAppTool()`** | **BROKEN** (`No handler registered`) |
| **Phase 1 Utility Tools** | `screenshot_capture_tool`, `battery_saver_mode_tool`, `dark_mode_tool`, `mute_on_off_tool`, `lock_screen_tool`, `reading_mode_tool`, `vibrate_mode_tool`, `ultra_battery_saver_mode_tool`, `lock_orientation_mode_tool`, `web_search_tool`, `read_screen_tool`, `screen_action_tool` | 12 | `GeminiLiveClient` -> `DeviceToolsExecutor` -> `Phase1UtilityToolsExecutor` | **WORKING / PARTIAL** (`screen_action_tool`/`read_screen_tool` require Accessibility service enabled on device) |
| **UI Theme Tool** | `set_ui_design_tool` | 1 | `GeminiLiveClient` -> `VenomViewModel.executeSetUiDesignTool` | **WORKING** |
| **Phase Gateways (Ph 4/6/7/8)** | `hardware_control_gateway`, `communication_sos_gateway`, `productivity_media_gateway`, `weather_travel_gateway` | 4 | `GeminiLiveClient` -> `VenomToolRegistry` -> `Phase4/6/7/8` | **PARTIAL** (`Phase6CommunicationSosTools:85` direct `startActivity`) |
| **Approved App Control Tools** | `change_orb_tool`, `change_language_tool`, `manage_custom_instructions_tool`, `switch_live_model_tool`, `manage_app_update_tool`, `manage_persona_studio_tool`, `toggle_girlfriend_mode_tool`, `manage_gf_name_tool` | 8 | `AppToolRegistry` -> `AIToolOrchestrator` -> `VenomViewModel.executeApprovedAppTool` | **WORKING** (Verify `modelId` parity for `extended-thinking`) |
| **Overlay & Edge Styles Tools** | `list_overlay_styles`, `set_overlay_style`, `update_overlay_setting`, `reset_overlay_style`, `preview_overlay_style`, `list_edge_styles`, `set_edge_style`, `update_edge_setting`, `preview_edge_style` | 9 | `GeminiLiveClient` -> `OverlayAiToolHandler` | **WORKING** |
| **Task / Terminal / Image / WA Gateways** | `task_agent_gateway`, `hidden_terminal_gateway`, `image_generate`, `whatsapp_automation_gateway` | 4 | `GeminiLiveClient` -> `AIToolOrchestrator` -> `VenomToolRegistry` *(excluded from `getLiveDeclaredToolNames()`!)* | **PARTIAL** (Declared in live payload but omitted by `getLiveDeclaredToolNames()`) |
| **Native Grounding** | `googleSearch` (built-in) | (1) | Gemini API server-side | **WORKING** (Auto-disabled on `native-audio-preview` compat fallback if `1008` occurs) |

**Total Verified Function Declarations:** `17 + 2 + 4 + 5 + 1 + 12 + 1 + 4 + 8 + 9 + 4 = 67` (+ `googleSearch`).
