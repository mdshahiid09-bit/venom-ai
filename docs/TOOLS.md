# Venom AI — Master Tools Catalog (`docs/TOOLS.md`)

> **Single Source of Truth** for all **85 declared tools** in Venom AI (`com.venomai.free`).
> Read this file before adding any new tool (`AGENTS.md` Section 1) to prevent name/trigger collisions and maintain Free/Paid entitlement parity.

- **Total Declared Tools:** `82` (`74` in `GeminiLiveClient.kt` + `8` in `AppToolRegistry.kt`)
- **Compact Live Set (Gemini 4 Live / 3.8 Live 65K-TPM):** `25` core tools (`GeminiLiveClient.buildCompactLiveToolsJsonArray`)
- **CI Test Gate:** `.github/workflows/build-release.yml` runs `gradle testDebugUnitTest assembleDebug assembleRelease` (test fail = build fail).
- **Automated Baseline Suite:** `app/src/test/java/com/venomai/free/AllToolsBaselineRegistryTest.kt`

## All 82 Registered Tools

| # | Tool Name | Category | Primary Files | Permissions | Plan Lock | How to Test |
|---|---|---|---|---|---|---|
| 1 | `set_torch` | Core Device & Memory | `DeviceToolsExecutor.kt, VenomViewModel.kt` | Camera (torch) / Contacts / Call / Notifications / DND | Free (All Plans) | Unit: HonestCommandExecutionTest + live voice test |
| 2 | `get_time` | Core Device & Memory | `DeviceToolsExecutor.kt, VenomViewModel.kt` | Camera (torch) / Contacts / Call / Notifications / DND | Free (All Plans) | Unit: HonestCommandExecutionTest + live voice test |
| 3 | `get_battery` | Core Device & Memory | `DeviceToolsExecutor.kt, VenomViewModel.kt` | Camera (torch) / Contacts / Call / Notifications / DND | Free (All Plans) | Unit: HonestCommandExecutionTest + live voice test |
| 4 | `open_app` | Core Device & Memory | `DeviceToolsExecutor.kt, VenomViewModel.kt` | Camera (torch) / Contacts / Call / Notifications / DND | Free (All Plans) | Unit: HonestCommandExecutionTest + live voice test |
| 5 | `set_volume` | Core Device & Memory | `DeviceToolsExecutor.kt, VenomViewModel.kt` | Camera (torch) / Contacts / Call / Notifications / DND | Free (All Plans) | Unit: HonestCommandExecutionTest + live voice test |
| 6 | `play_youtube` | Core Device & Memory | `DeviceToolsExecutor.kt, VenomViewModel.kt` | Camera (torch) / Contacts / Call / Notifications / DND | Free (All Plans) | Unit: HonestCommandExecutionTest + live voice test |
| 7 | `send_whatsapp_message` | Core Device & Memory | `DeviceToolsExecutor.kt, VenomViewModel.kt` | Camera (torch) / Contacts / Call / Notifications / DND | Free (All Plans) | Unit: HonestCommandExecutionTest + live voice test |
| 8 | `remember` | Core Device & Memory | `DeviceToolsExecutor.kt, VenomViewModel.kt` | Camera (torch) / Contacts / Call / Notifications / DND | Free (All Plans) | Unit: HonestCommandExecutionTest + live voice test |
| 9 | `forget` | Core Device & Memory | `DeviceToolsExecutor.kt, VenomViewModel.kt` | Camera (torch) / Contacts / Call / Notifications / DND | Free (All Plans) | Unit: HonestCommandExecutionTest + live voice test |
| 10 | `admin_system_audit` | Master Admin | `VenomViewModel.kt, DeviceToolsExecutor.kt` | Verified Master Admin | Master Admin Only | Admin Command Center / voice (Admin only) |
| 11 | `admin_inspect_logs` | Master Admin | `VenomViewModel.kt, DeviceToolsExecutor.kt` | Verified Master Admin | Master Admin Only | Admin Command Center / voice (Admin only) |
| 12 | `admin_feature_lab` | Master Admin | `VenomViewModel.kt, DeviceToolsExecutor.kt` | Verified Master Admin | Master Admin Only | Admin Command Center / voice (Admin only) |
| 13 | `admin_user_plan_inspector` | Master Admin | `VenomViewModel.kt, DeviceToolsExecutor.kt` | Verified Master Admin | Master Admin Only | Admin Command Center / voice (Admin only) |
| 14 | `admin_export_diagnostics` | Master Admin | `VenomViewModel.kt, DeviceToolsExecutor.kt` | Verified Master Admin | Master Admin Only | Admin Command Center / voice (Admin only) |
| 15 | `search_past_sessions` | Core Device & Memory | `DeviceToolsExecutor.kt, VenomViewModel.kt` | Camera (torch) / Contacts / Call / Notifications / DND | Free (All Plans) | Unit: HonestCommandExecutionTest + live voice test |
| 16 | `list_memories` | Core Device & Memory | `DeviceToolsExecutor.kt, VenomViewModel.kt` | Camera (torch) / Contacts / Call / Notifications / DND | Free (All Plans) | Unit: HonestCommandExecutionTest + live voice test |
| 17 | `set_wifi` | Core Device & Memory | `DeviceToolsExecutor.kt, VenomViewModel.kt` | Camera (torch) / Contacts / Call / Notifications / DND | Free (All Plans) | Unit: HonestCommandExecutionTest + live voice test |
| 18 | `get_wifi_status` | Core Device & Memory | `DeviceToolsExecutor.kt, VenomViewModel.kt` | Camera (torch) / Contacts / Call / Notifications / DND | Free (All Plans) | Unit: HonestCommandExecutionTest + live voice test |
| 19 | `set_bluetooth` | Core Device & Memory | `DeviceToolsExecutor.kt, VenomViewModel.kt` | Camera (torch) / Contacts / Call / Notifications / DND | Free (All Plans) | Unit: HonestCommandExecutionTest + live voice test |
| 20 | `get_bluetooth_status` | Core Device & Memory | `DeviceToolsExecutor.kt, VenomViewModel.kt` | Camera (torch) / Contacts / Call / Notifications / DND | Free (All Plans) | Unit: HonestCommandExecutionTest + live voice test |
| 21 | `set_brightness` | Core Device & Memory | `DeviceToolsExecutor.kt, VenomViewModel.kt` | Camera (torch) / Contacts / Call / Notifications / DND | Free (All Plans) | Unit: HonestCommandExecutionTest + live voice test |
| 22 | `get_brightness` | Core Device & Memory | `DeviceToolsExecutor.kt, VenomViewModel.kt` | Camera (torch) / Contacts / Call / Notifications / DND | Free (All Plans) | Unit: HonestCommandExecutionTest + live voice test |
| 23 | `set_dnd` | Core Device & Memory | `DeviceToolsExecutor.kt, VenomViewModel.kt` | Camera (torch) / Contacts / Call / Notifications / DND | Free (All Plans) | Unit: HonestCommandExecutionTest + live voice test |
| 24 | `get_dnd_status` | Core Device & Memory | `DeviceToolsExecutor.kt, VenomViewModel.kt` | Camera (torch) / Contacts / Call / Notifications / DND | Free (All Plans) | Unit: HonestCommandExecutionTest + live voice test |
| 25 | `search_contact` | Core Device & Memory | `DeviceToolsExecutor.kt, VenomViewModel.kt` | Camera (torch) / Contacts / Call / Notifications / DND | Free (All Plans) | Unit: HonestCommandExecutionTest + live voice test |
| 26 | `call_contact` | Core Device & Memory | `DeviceToolsExecutor.kt, VenomViewModel.kt` | Camera (torch) / Contacts / Call / Notifications / DND | Free (All Plans) | Unit: HonestCommandExecutionTest + live voice test |
| 27 | `get_recent_notifications` | Core Device & Memory | `DeviceToolsExecutor.kt, VenomViewModel.kt` | Camera (torch) / Contacts / Call / Notifications / DND | Free (All Plans) | Unit: HonestCommandExecutionTest + live voice test |
| 28 | `manage_favorite_contacts` | Core Device & Memory | `DeviceToolsExecutor.kt, VenomViewModel.kt` | Camera (torch) / Contacts / Call / Notifications / DND | Free (All Plans) | Unit: HonestCommandExecutionTest + live voice test |
| 29 | `run_website` | Core Device & Memory | `DeviceToolsExecutor.kt, VenomViewModel.kt` | Camera (torch) / Contacts / Call / Notifications / DND | Free (All Plans) | Unit: HonestCommandExecutionTest + live voice test |
| 30 | `screenshot_capture_tool` | Phase 1 Utility Tools | `Phase1UtilityTools.kt, DeviceToolsExecutor.kt` | Accessibility / WRITE_SETTINGS / DND (per tool) | Free (All Plans) | Voice toggle + unit tests |
| 31 | `battery_saver_mode_tool` | Phase 1 Utility Tools | `Phase1UtilityTools.kt, DeviceToolsExecutor.kt` | Accessibility / WRITE_SETTINGS / DND (per tool) | Free (All Plans) | Voice toggle + unit tests |
| 32 | `dark_mode_tool` | Phase 1 Utility Tools | `Phase1UtilityTools.kt, DeviceToolsExecutor.kt` | Accessibility / WRITE_SETTINGS / DND (per tool) | Free (All Plans) | Voice toggle + unit tests |
| 33 | `mute_on_off_tool` | Phase 1 Utility Tools | `Phase1UtilityTools.kt, DeviceToolsExecutor.kt` | Accessibility / WRITE_SETTINGS / DND (per tool) | Free (All Plans) | Voice toggle + unit tests |
| 34 | `lock_screen_tool` | Phase 1 Utility Tools | `Phase1UtilityTools.kt, DeviceToolsExecutor.kt` | Accessibility / WRITE_SETTINGS / DND (per tool) | Free (All Plans) | Voice toggle + unit tests |
| 35 | `reading_mode_tool` | Phase 1 Utility Tools | `Phase1UtilityTools.kt, DeviceToolsExecutor.kt` | Accessibility / WRITE_SETTINGS / DND (per tool) | Free (All Plans) | Voice toggle + unit tests |
| 36 | `vibrate_mode_tool` | Phase 1 Utility Tools | `Phase1UtilityTools.kt, DeviceToolsExecutor.kt` | Accessibility / WRITE_SETTINGS / DND (per tool) | Free (All Plans) | Voice toggle + unit tests |
| 37 | `ultra_battery_saver_mode_tool` | Phase 1 Utility Tools | `Phase1UtilityTools.kt, DeviceToolsExecutor.kt` | Accessibility / WRITE_SETTINGS / DND (per tool) | Free (All Plans) | Voice toggle + unit tests |
| 38 | `lock_orientation_mode_tool` | Phase 1 Utility Tools | `Phase1UtilityTools.kt, DeviceToolsExecutor.kt` | Accessibility / WRITE_SETTINGS / DND (per tool) | Free (All Plans) | Voice toggle + unit tests |
| 39 | `web_search_tool` | Phase 1 Utility Tools | `Phase1UtilityTools.kt, DeviceToolsExecutor.kt` | Accessibility / WRITE_SETTINGS / DND (per tool) | Free (All Plans) | Voice toggle + unit tests |
| 40 | `set_ui_design_tool` | Phase 1 Utility Tools | `Phase1UtilityTools.kt, DeviceToolsExecutor.kt` | Accessibility / WRITE_SETTINGS / DND (per tool) | Free (All Plans) | Voice toggle + unit tests |
| 41 | `read_screen_tool` | Screen Vision & Automation | `VenomToolRegistry.kt, VenomAccessibilityService.kt, VenomViewModel.kt` | Accessibility Service + Overlay (when ON) | Free (All Plans) | Unit: ScreenVisionAndPronounFixTest + live SCREEN ON/OFF |
| 42 | `screen_action_tool` | Screen Vision & Automation | `VenomToolRegistry.kt, VenomAccessibilityService.kt, VenomViewModel.kt` | Accessibility Service + Overlay (when ON) | Free (All Plans) | Unit: ScreenVisionAndPronounFixTest + live SCREEN ON/OFF |
| 43 | `hardware_control_gateway` | Smart Gateways & Coding | `VenomToolRegistry.kt, WhatsAppVoiceGateway.kt, ImageGenerateController.kt` | Gateway-dependent (Accessibility / Location / Storage) | Free (All Plans) | Voice gateway trigger + unit tests |
| 44 | `communication_sos_gateway` | Smart Gateways & Coding | `VenomToolRegistry.kt, WhatsAppVoiceGateway.kt, ImageGenerateController.kt` | Gateway-dependent (Accessibility / Location / Storage) | Free (All Plans) | Voice gateway trigger + unit tests |
| 45 | `productivity_media_gateway` | Smart Gateways & Coding | `VenomToolRegistry.kt, WhatsAppVoiceGateway.kt, ImageGenerateController.kt` | Gateway-dependent (Accessibility / Location / Storage) | Free (All Plans) | Voice gateway trigger + unit tests |
| 46 | `weather_travel_gateway` | Smart Gateways & Coding | `VenomToolRegistry.kt, WhatsAppVoiceGateway.kt, ImageGenerateController.kt` | Gateway-dependent (Accessibility / Location / Storage) | Free (All Plans) | Voice gateway trigger + unit tests |
| 47 | `get_device_info` | Phase 1-2 System & Thermal | `DeviceToolsExecutor.kt, ThermalCoolingEngine.kt` | WRITE_SETTINGS / BLUETOOTH / ACCESS_NETWORK_STATE | Free (All Plans) | Voice check + Settings Hub Thermal/Monitor screens |
| 48 | `get_storage_info` | Phase 1-2 System & Thermal | `DeviceToolsExecutor.kt, ThermalCoolingEngine.kt` | WRITE_SETTINGS / BLUETOOTH / ACCESS_NETWORK_STATE | Free (All Plans) | Voice check + Settings Hub Thermal/Monitor screens |
| 49 | `auto_update_app` | Phase 1-2 System & Thermal | `DeviceToolsExecutor.kt, ThermalCoolingEngine.kt` | WRITE_SETTINGS / BLUETOOTH / ACCESS_NETWORK_STATE | Free (All Plans) | Voice check + Settings Hub Thermal/Monitor screens |
| 50 | `proactive_screen_companion` | Screen Vision & Automation | `VenomToolRegistry.kt, VenomAccessibilityService.kt, VenomViewModel.kt` | Accessibility Service + Overlay (when ON) | Free (All Plans) | Unit: ScreenVisionAndPronounFixTest + live SCREEN ON/OFF |
| 51 | `get_network_info` | Phase 1-2 System & Thermal | `DeviceToolsExecutor.kt, ThermalCoolingEngine.kt` | WRITE_SETTINGS / BLUETOOTH / ACCESS_NETWORK_STATE | Free (All Plans) | Voice check + Settings Hub Thermal/Monitor screens |
| 52 | `set_screen_timeout` | Phase 1-2 System & Thermal | `DeviceToolsExecutor.kt, ThermalCoolingEngine.kt` | WRITE_SETTINGS / BLUETOOTH / ACCESS_NETWORK_STATE | Free (All Plans) | Voice check + Settings Hub Thermal/Monitor screens |
| 53 | `set_stream_volume` | Phase 1-2 System & Thermal | `DeviceToolsExecutor.kt, ThermalCoolingEngine.kt` | WRITE_SETTINGS / BLUETOOTH / ACCESS_NETWORK_STATE | Free (All Plans) | Voice check + Settings Hub Thermal/Monitor screens |
| 54 | `open_system_settings_panel` | Phase 1-2 System & Thermal | `DeviceToolsExecutor.kt, ThermalCoolingEngine.kt` | WRITE_SETTINGS / BLUETOOTH / ACCESS_NETWORK_STATE | Free (All Plans) | Voice check + Settings Hub Thermal/Monitor screens |
| 55 | `audio_routing_and_bt_info` | Phase 1-2 System & Thermal | `DeviceToolsExecutor.kt, ThermalCoolingEngine.kt` | WRITE_SETTINGS / BLUETOOTH / ACCESS_NETWORK_STATE | Free (All Plans) | Voice check + Settings Hub Thermal/Monitor screens |
| 56 | `smart_thermal_cooling_guard` | Phase 1-2 System & Thermal | `DeviceToolsExecutor.kt, ThermalCoolingEngine.kt` | WRITE_SETTINGS / BLUETOOTH / ACCESS_NETWORK_STATE | Free (All Plans) | Voice check + Settings Hub Thermal/Monitor screens |
| 57 | `get_calendar_agenda` | Phase 3 Productivity | `ProductivityToolsEngine.kt, DeviceToolsExecutor.kt, MonitorControlScreens.kt` | READ/WRITE_CALENDAR (calendar), Storage (docs) | Free (All Plans) | Unit: Phase3ExpansionToolsTest + Productivity Hub |
| 58 | `morning_daily_briefing` | Phase 3 Productivity | `ProductivityToolsEngine.kt, DeviceToolsExecutor.kt, MonitorControlScreens.kt` | READ/WRITE_CALENDAR (calendar), Storage (docs) | Free (All Plans) | Unit: Phase3ExpansionToolsTest + Productivity Hub |
| 59 | `focus_pomodoro_coach` | Phase 3 Productivity | `ProductivityToolsEngine.kt, DeviceToolsExecutor.kt, MonitorControlScreens.kt` | READ/WRITE_CALENDAR (calendar), Storage (docs) | Free (All Plans) | Unit: Phase3ExpansionToolsTest + Productivity Hub |
| 60 | `save_chat_or_meeting_summary_doc` | Phase 3 Productivity | `ProductivityToolsEngine.kt, DeviceToolsExecutor.kt, MonitorControlScreens.kt` | READ/WRITE_CALENDAR (calendar), Storage (docs) | Free (All Plans) | Unit: Phase3ExpansionToolsTest + Productivity Hub |
| 61 | `smart_voice_scheduled_reminder` | Phase 3 Productivity | `ProductivityToolsEngine.kt, DeviceToolsExecutor.kt, MonitorControlScreens.kt` | READ/WRITE_CALENDAR (calendar), Storage (docs) | Free (All Plans) | Unit: Phase3ExpansionToolsTest + Productivity Hub |
| 62 | `list_overlay_styles` | Core Device & Memory | `DeviceToolsExecutor.kt, VenomViewModel.kt` | Camera (torch) / Contacts / Call / Notifications / DND | Free (All Plans) | Unit: HonestCommandExecutionTest + live voice test |
| 63 | `set_overlay_style` | Voice Overlay Bottom Sheet | `OverlayAiToolHandler.kt, OverlaySettingsRepository.kt` | SYSTEM_ALERT_WINDOW (Overlay) | Free (All Plans) | Voice: 'Voice overlay style badlo' |
| 64 | `update_overlay_setting` | Voice Overlay Bottom Sheet | `OverlayAiToolHandler.kt, OverlaySettingsRepository.kt` | SYSTEM_ALERT_WINDOW (Overlay) | Free (All Plans) | Voice: 'Voice overlay style badlo' |
| 65 | `reset_overlay_style` | Voice Overlay Bottom Sheet | `OverlayAiToolHandler.kt, OverlaySettingsRepository.kt` | SYSTEM_ALERT_WINDOW (Overlay) | Free (All Plans) | Voice: 'Voice overlay style badlo' |
| 66 | `preview_overlay_style` | Voice Overlay Bottom Sheet | `OverlayAiToolHandler.kt, OverlaySettingsRepository.kt` | SYSTEM_ALERT_WINDOW (Overlay) | Free (All Plans) | Voice: 'Voice overlay style badlo' |
| 67 | `list_edge_styles` | Core Device & Memory | `DeviceToolsExecutor.kt, VenomViewModel.kt` | Camera (torch) / Contacts / Call / Notifications / DND | Free (All Plans) | Unit: HonestCommandExecutionTest + live voice test |
| 68 | `set_edge_style` | Screen Vision Edge Glow | `OverlayAiToolHandler.kt, EdgeVisionOverlayController.kt` | SYSTEM_ALERT_WINDOW (Overlay) | Free (All Plans) | Voice: 'Screen vision glow style badlo' + Studio |
| 69 | `update_edge_setting` | Screen Vision Edge Glow | `OverlayAiToolHandler.kt, EdgeVisionOverlayController.kt` | SYSTEM_ALERT_WINDOW (Overlay) | Free (All Plans) | Voice: 'Screen vision glow style badlo' + Studio |
| 70 | `preview_edge_style` | Screen Vision Edge Glow | `OverlayAiToolHandler.kt, EdgeVisionOverlayController.kt` | SYSTEM_ALERT_WINDOW (Overlay) | Free (All Plans) | Voice: 'Screen vision glow style badlo' + Studio |
| 71 | `task_agent_gateway` | Smart Gateways & Coding | `VenomToolRegistry.kt, WhatsAppVoiceGateway.kt, ImageGenerateController.kt` | Gateway-dependent (Accessibility / Location / Storage) | Free (All Plans) | Voice gateway trigger + unit tests |
| 72 | `hidden_terminal_gateway` | Smart Gateways & Coding | `VenomToolRegistry.kt, WhatsAppVoiceGateway.kt, ImageGenerateController.kt` | Gateway-dependent (Accessibility / Location / Storage) | Free (All Plans) | Voice gateway trigger + unit tests |
| 73 | `image_generate` | Smart Gateways & Coding | `VenomToolRegistry.kt, WhatsAppVoiceGateway.kt, ImageGenerateController.kt` | Gateway-dependent (Accessibility / Location / Storage) | Free (All Plans) | Voice gateway trigger + unit tests |
| 74 | `whatsapp_automation_gateway` | Smart Gateways & Coding | `VenomToolRegistry.kt, WhatsAppVoiceGateway.kt, ImageGenerateController.kt` | Gateway-dependent (Accessibility / Location / Storage) | Free (All Plans) | Voice gateway trigger + unit tests |
| 75 | `change_orb` | App Control (`AppToolRegistry`) | `AppToolRegistry.kt, VenomViewModel.kt` | None (in-app) | Free (All Plans) | Unit: AppToolRegistryTest + AllToolsBaselineRegistryTest |
| 76 | `change_language` | App Control (`AppToolRegistry`) | `AppToolRegistry.kt, VenomViewModel.kt` | None (in-app) | Free (All Plans) | Unit: AppToolRegistryTest + AllToolsBaselineRegistryTest |
| 77 | `manage_custom_instructions` | App Control (`AppToolRegistry`) | `AppToolRegistry.kt, VenomViewModel.kt` | None (in-app) | Free (All Plans) | Unit: AppToolRegistryTest + AllToolsBaselineRegistryTest |
| 78 | `switch_live_model` | App Control (`AppToolRegistry`) | `AppToolRegistry.kt, VenomViewModel.kt` | None (in-app) | Free (All Plans) | Unit: AppToolRegistryTest + AllToolsBaselineRegistryTest |
| 79 | `manage_app_update` | App Control (`AppToolRegistry`) | `AppToolRegistry.kt, VenomViewModel.kt` | None (in-app) | Free (All Plans) | Unit: AppToolRegistryTest + AllToolsBaselineRegistryTest |
| 80 | `manage_persona_studio` | App Control (`AppToolRegistry`) | `AppToolRegistry.kt, VenomViewModel.kt` | None (in-app) | Free (All Plans) | Unit: AppToolRegistryTest + AllToolsBaselineRegistryTest |
| 81 | `toggle_girlfriend_mode` | App Control (`AppToolRegistry`) | `AppToolRegistry.kt, VenomViewModel.kt` | None (in-app) | Free (All Plans) | Unit: AppToolRegistryTest + AllToolsBaselineRegistryTest |
| 82 | `manage_gf_name` | App Control (`AppToolRegistry`) | `AppToolRegistry.kt, VenomViewModel.kt` | None (in-app) | Free (All Plans) | Unit: AppToolRegistryTest + AllToolsBaselineRegistryTest |
| 83 | `set_mood` | `GeminiLiveClient.kt`, `VenomViewModel.kt`, `mood/VenomMoodEngine.kt` | None | Free (6 moods) / Paid (19 + Custom) | Say 'Venom mood Happy kar do' or 'reset mood' |
| 84 | `get_mood` | `GeminiLiveClient.kt`, `VenomViewModel.kt`, `mood/VenomMoodEngine.kt` | None | Free | Say 'Venom abhi kaunsa mood hai?' |
| 85 | `telegram_automation_gateway` | `GeminiLiveClient.kt`, `VenomViewModel.kt`, `telegram/*` | Internet, Notification Access (for Hybrid DM Quick-Reply) | Paid (PRO/MAX/Admin) | Say 'Venom, Telegram par Dev Group mein bhej do build pass ho gaya' |
