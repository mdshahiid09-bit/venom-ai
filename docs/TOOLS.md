# Venom AI — Master Tools Catalog (`docs/TOOLS.md`)

> **Single Source of Truth** synced 1:1 with `DynamicToolCatalog.kt` and enforced automatically by `ToolRegistryParityTest.kt` on CI.
> Read this file before adding any new tool to prevent name/alias collisions and preserve Free/Paid entitlement parity.

- **Total Catalog Tools:** `103` (`102` real Venom AI tools + `1` compact `dynamic_tool_gateway` meta-router)
- **Compact Live Set (65K-TPM safe):** `44` (`43` core essential tools + `dynamic_tool_gateway`)
- **Dynamically Unlocked via `dynamic_tool_gateway`:** `59` previously hidden tools (`action="search"` / `action="run"`, policy-gated via `ToolPolicyManager`)
- **CI Test Gate:** `.github/workflows/build-release.yml` runs `gradle testDebugUnitTest assembleDebug --build-cache --parallel --stacktrace --no-daemon` (Debug-only, permanent `venom-release.jks` signing).
- **Automated Parity Suites:** `app/src/test/java/com/venomai/free/data/tools/ToolRegistryParityTest.kt` & `app/src/test/java/com/venomai/free/AllToolsBaselineRegistryTest.kt`

## All 103 Registered Tools

| # | Tool Name | Domain | Handler | Permissions | Live Exposure | Summary |
|---|---|---|---|---|---|---|
| 1 | `set_torch` | Core Device | `DEVICE_TOOLS_EXECUTOR` | Camera (torch) | Compact Live | Turn rear camera flashlight/torch ON or OFF with hardware confirmation. |
| 2 | `get_time` | Core Device | `DEVICE_TOOLS_EXECUTOR` | None | Compact Live | Get exact current device time, weekday, date, and timezone. |
| 3 | `get_battery` | Core Device | `DEVICE_TOOLS_EXECUTOR` | None | Compact Live | Get battery percentage, charging state, and plug source. |
| 4 | `open_app` | Core Device | `DEVICE_TOOLS_EXECUTOR` | Overlay/Accessibility (background) | Compact Live | Open installed Android app, Play Store install, or confirmed uninstall. |
| 5 | `set_wifi` | Core Device | `DEVICE_TOOLS_EXECUTOR` | System Settings panel | Compact Live | Toggle Wi-Fi or open Android Wi-Fi settings panel. |
| 6 | `get_wifi_status` | Core Device | `DEVICE_TOOLS_EXECUTOR` | ACCESS_FINE_LOCATION (SSID) | Dynamic Gateway | Check live Wi-Fi connection status and SSID. |
| 7 | `set_bluetooth` | Core Device | `DEVICE_TOOLS_EXECUTOR` | BLUETOOTH_CONNECT | Compact Live | Toggle Bluetooth or open Bluetooth settings panel. |
| 8 | `get_bluetooth_status` | Core Device | `DEVICE_TOOLS_EXECUTOR` | BLUETOOTH_CONNECT | Dynamic Gateway | Check Bluetooth ON/OFF state and connected devices. |
| 9 | `set_dnd` | Core Device | `DEVICE_TOOLS_EXECUTOR` | NOTIFICATION_POLICY_ACCESS | Compact Live | Set Do Not Disturb mode (off, priority, total_silence, alarms_only). |
| 10 | `get_dnd_status` | Core Device | `DEVICE_TOOLS_EXECUTOR` | None | Dynamic Gateway | Read current Do Not Disturb interruption filter status. |
| 11 | `open_system_settings_panel` | Core Device | `DEVICE_TOOLS_EXECUTOR` | None | Compact Live | Open Android settings panel (wifi, bluetooth, battery, display, sound, hotspot, accessibility, etc.). |
| 12 | `set_screen_timeout` | Core Device | `DEVICE_TOOLS_EXECUTOR` | WRITE_SETTINGS | Dynamic Gateway | Read or change screen sleep timeout in seconds/minutes. |
| 13 | `screenshot_capture_tool` | Core Device | `PHASE1_UTILITY` | ACCESSIBILITY_SERVICE | Dynamic Gateway | Capture a screenshot via Accessibility Service (Android 9+). |
| 14 | `battery_saver_mode_tool` | Core Device | `PHASE1_UTILITY` | None | Dynamic Gateway | Check system Battery Saver state and open Battery Saver Settings. |
| 15 | `lock_screen_tool` | Core Device | `PHASE1_UTILITY` | ACCESSIBILITY_SERVICE | Dynamic Gateway | Lock the device screen via Accessibility Service (Android 9+). |
| 16 | `lock_orientation_mode_tool` | Core Device | `PHASE1_UTILITY` | WRITE_SETTINGS | Dynamic Gateway | Lock screen rotation or enable auto-rotate. |
| 17 | `ultra_battery_saver_mode_tool` | Core Device | `PHASE1_UTILITY` | None | Dynamic Gateway | Toggle Venom AI Ultra Battery Saver mode and threshold. |
| 18 | `set_volume` | Audio & Display | `DEVICE_TOOLS_EXECUTOR` | DND (if silencing) | Compact Live | Set media/call/ring/alarm/notification volume percentage (0-100). |
| 19 | `set_stream_volume` | Audio & Display | `DEVICE_TOOLS_EXECUTOR` | DND (if silencing) | Dynamic Gateway | Set volume percentage for a specific audio stream (media, ring, alarm, notification, call). |
| 20 | `set_brightness` | Audio & Display | `DEVICE_TOOLS_EXECUTOR` | WRITE_SETTINGS | Compact Live | Adjust screen brightness percentage (0-100). |
| 21 | `get_brightness` | Audio & Display | `DEVICE_TOOLS_EXECUTOR` | None | Dynamic Gateway | Get current screen brightness percentage and auto-brightness mode. |
| 22 | `audio_routing_and_bt_info` | Audio & Display | `DEVICE_TOOLS_EXECUTOR` | BLUETOOTH_CONNECT | Dynamic Gateway | Report active audio output route (speaker, wired, BT) and connected BT audio devices. |
| 23 | `dark_mode_tool` | Audio & Display | `PHASE1_UTILITY` | None | Dynamic Gateway | Toggle Venom AI Dark Mode / Light Mode immediately. |
| 24 | `reading_mode_tool` | Audio & Display | `PHASE1_UTILITY` | None | Dynamic Gateway | Toggle Reading Mode (warm eye-comfort amber overlay). |
| 25 | `mute_on_off_tool` | Audio & Display | `PHASE1_UTILITY` | NOTIFICATION_POLICY_ACCESS | Dynamic Gateway | Mute or unmute device ringer and media volume. |
| 26 | `vibrate_mode_tool` | Audio & Display | `PHASE1_UTILITY` | NOTIFICATION_POLICY_ACCESS | Dynamic Gateway | Switch phone ringer between Vibrate Mode and Normal Mode. |
| 27 | `set_ui_design_tool` | Audio & Display | `VIEW_MODEL_ROUTED` | None | Dynamic Gateway | Switch full-app UI/UX design theme (default clay or curated themes). |
| 28 | `remember` | Memory & Recall | `DEVICE_TOOLS_EXECUTOR` | None | Compact Live | Save a lasting personal fact to Smart Memories. |
| 29 | `forget` | Memory & Recall | `DEVICE_TOOLS_EXECUTOR` | None | Dynamic Gateway | Delete matching non-manual entries from Smart Memories. |
| 30 | `list_memories` | Memory & Recall | `DEVICE_TOOLS_EXECUTOR` | None | Compact Live | List all saved Smart Memories. |
| 31 | `search_past_sessions` | Memory & Recall | `DEVICE_TOOLS_EXECUTOR` | None | Dynamic Gateway | Search encrypted past chat/voice sessions for prior facts. |
| 32 | `send_whatsapp_message` | Communication | `DEVICE_TOOLS_EXECUTOR` | READ_CONTACTS / Accessibility | Compact Live | Send WhatsApp message via Linked Device bridge or Android WhatsApp app. |
| 33 | `search_contact` | Communication | `DEVICE_TOOLS_EXECUTOR` | READ_CONTACTS | Compact Live | Search phone contacts by name or number. |
| 34 | `call_contact` | Communication | `DEVICE_TOOLS_EXECUTOR` | CALL_PHONE / READ_CONTACTS | Compact Live | Place a phone call to a confirmed contact or number. |
| 35 | `get_recent_notifications` | Communication | `DEVICE_TOOLS_EXECUTOR` | NOTIFICATION_LISTENER | Dynamic Gateway | Read recent device notifications via Notification Listener. |
| 36 | `manage_favorite_contacts` | Communication | `DEVICE_TOOLS_EXECUTOR` | None | Dynamic Gateway | List, search, add, update, or delete favorite contacts and nicknames. |
| 37 | `whatsapp_automation_gateway` | Communication | `VENOM_TOOL_REGISTRY` | Linked Device / Accessibility | Compact Live | WhatsApp linked device contacts, chat memory, recent chats, and delete-for-everyone. |
| 38 | `telegram_automation_gateway` | Communication | `VIEW_MODEL_ROUTED` | Internet / Notification Access | Dynamic Gateway | Telegram messaging, bot/channel send, and hybrid DM quick-reply. |
| 39 | `play_youtube` | Media & YouTube | `DEVICE_TOOLS_EXECUTOR` | Accessibility (fallback tap) | Compact Live | Play a song/video directly on YouTube or control playback/subscriptions. |
| 40 | `youtube_automation_gateway` | Media & YouTube | `VIEW_MODEL_ROUTED` | Accessibility | Compact Live | YouTube playback, playlist, channel info, subscribe, and bell controls. |
| 41 | `read_screen_tool` | Screen Vision | `VENOM_TOOL_REGISTRY` | ACCESSIBILITY_SERVICE | Compact Live | Capture and inspect the current phone screen via Accessibility. |
| 42 | `screen_action_tool` | Screen Vision | `VENOM_TOOL_REGISTRY` | ACCESSIBILITY_SERVICE | Compact Live | Tap, scroll, type, or navigate UI elements on the current screen. |
| 43 | `proactive_screen_companion` | Screen Vision | `VIEW_MODEL_ROUTED` | ACCESSIBILITY_SERVICE / OVERLAY | Compact Live | Start/stop continuous Screen Vision + 4-side neon glow, sleep, or status. |
| 44 | `get_device_info` | System & Thermal | `DEVICE_TOOLS_EXECUTOR` | None | Compact Live | Report model, Android version, RAM, battery temp/health, screen size, and uptime. |
| 45 | `get_storage_info` | System & Thermal | `DEVICE_TOOLS_EXECUTOR` | All Files Access (optional) | Compact Live | Report internal storage free/used/total GB and optional category breakdown. |
| 46 | `get_network_info` | System & Thermal | `DEVICE_TOOLS_EXECUTOR` | None | Compact Live | Report live Wi-Fi/5G/4G link speed, frequency, RSSI, VPN, and metered state. |
| 47 | `smart_thermal_cooling_guard` | System & Thermal | `DEVICE_TOOLS_EXECUTOR` | None | Compact Live | Analyze device temperature/thermal status or trigger Venom cooling actions. |
| 48 | `auto_update_app` | System & Thermal | `VIEW_MODEL_ROUTED` | REQUEST_INSTALL_PACKAGES | Dynamic Gateway | Check/toggle hands-free Venom AI auto-update and auto-install settings. |
| 49 | `web_search_tool` | System & Thermal | `PHASE1_UTILITY` | Internet | Compact Live | Log a live web search query and surface Google Search grounding sources. |
| 50 | `run_website` | System & Thermal | `VIEW_MODEL_ROUTED` | None | Dynamic Gateway | Start, stop, refresh, inspect, or open local Build Studio website preview in Chrome. |
| 51 | `get_calendar_agenda` | Productivity | `DEVICE_TOOLS_EXECUTOR` | READ_CALENDAR | Compact Live | Read real calendar events for today, tomorrow, or week. |
| 52 | `morning_daily_briefing` | Productivity | `DEVICE_TOOLS_EXECUTOR` | READ_CALENDAR (optional) | Compact Live | Generate live morning briefing (time, battery/temp, network, agenda, reminders). |
| 53 | `focus_pomodoro_coach` | Productivity | `DEVICE_TOOLS_EXECUTOR` | None | Dynamic Gateway | Start, pause, resume, stop, or check a Pomodoro focus countdown coach. |
| 54 | `save_chat_or_meeting_summary_doc` | Productivity | `DEVICE_TOOLS_EXECUTOR` | Storage/MediaStore | Dynamic Gateway | Save a real .md or .txt summary document into Documents/VenomAI_Summaries. |
| 55 | `smart_voice_scheduled_reminder` | Productivity | `DEVICE_TOOLS_EXECUTOR` | POST_NOTIFICATIONS | Compact Live | Schedule, list, or cancel timed Gemini Live voice reminders. |
| 56 | `list_overlay_styles` | Overlay & Edge Glow | `OVERLAY_AI_HANDLER` | SYSTEM_ALERT_WINDOW | Dynamic Gateway | List all available floating voice overlay styles. |
| 57 | `set_overlay_style` | Overlay & Edge Glow | `OVERLAY_AI_HANDLER` | SYSTEM_ALERT_WINDOW | Dynamic Gateway | Switch active floating voice overlay style. |
| 58 | `update_overlay_setting` | Overlay & Edge Glow | `OVERLAY_AI_HANDLER` | SYSTEM_ALERT_WINDOW | Dynamic Gateway | Update voice overlay size, glow, opacity, or position setting. |
| 59 | `reset_overlay_style` | Overlay & Edge Glow | `OVERLAY_AI_HANDLER` | SYSTEM_ALERT_WINDOW | Dynamic Gateway | Reset floating voice overlay style and settings to defaults. |
| 60 | `preview_overlay_style` | Overlay & Edge Glow | `OVERLAY_AI_HANDLER` | SYSTEM_ALERT_WINDOW | Dynamic Gateway | Temporarily preview a floating voice overlay style. |
| 61 | `list_edge_styles` | Overlay & Edge Glow | `OVERLAY_AI_HANDLER` | SYSTEM_ALERT_WINDOW | Dynamic Gateway | List all 4-side Screen Vision neon edge glow styles. |
| 62 | `set_edge_style` | Overlay & Edge Glow | `OVERLAY_AI_HANDLER` | SYSTEM_ALERT_WINDOW | Dynamic Gateway | Switch active 4-side Screen Vision neon edge glow style. |
| 63 | `update_edge_setting` | Overlay & Edge Glow | `OVERLAY_AI_HANDLER` | SYSTEM_ALERT_WINDOW | Dynamic Gateway | Update 4-side edge glow thickness, speed, or opacity setting. |
| 64 | `preview_edge_style` | Overlay & Edge Glow | `OVERLAY_AI_HANDLER` | SYSTEM_ALERT_WINDOW | Dynamic Gateway | Temporarily preview a 4-side neon edge glow style. |
| 65 | `change_orb` | App Control | `APP_TOOL_REGISTRY` | None | Dynamic Gateway | Switch or restore the animated Venom Orb visual style. |
| 66 | `change_language` | App Control | `APP_TOOL_REGISTRY` | None | Dynamic Gateway | Switch assistant conversation language (Hindi, Hinglish, English, etc.). |
| 67 | `manage_custom_instructions` | App Control | `APP_TOOL_REGISTRY` | None | Dynamic Gateway | Add, list, remove, enable, or disable global custom instructions. |
| 68 | `switch_live_model` | App Control | `APP_TOOL_REGISTRY` | None | Dynamic Gateway | List, switch, or restore the active Gemini Live model. |
| 69 | `manage_app_update` | App Control | `APP_TOOL_REGISTRY` | REQUEST_INSTALL_PACKAGES | Dynamic Gateway | Check, download, check progress, or install Venom AI app updates. |
| 70 | `manage_persona_studio` | App Control | `APP_TOOL_REGISTRY` | None | Dynamic Gateway | Open Persona Studio or switch/restore assistant persona preset. |
| 71 | `toggle_girlfriend_mode` | App Control | `APP_TOOL_REGISTRY` | None | Dynamic Gateway | Turn Girlfriend Companion Mode ON or OFF. |
| 72 | `manage_gf_name` | App Control | `APP_TOOL_REGISTRY` | None | Dynamic Gateway | Get, set, or reset the Girlfriend Mode companion name. |
| 73 | `set_mood` | Mood & Persona | `VIEW_MODEL_ROUTED` | None | Compact Live | Switch or reset Venom AI's active conversational mood. |
| 74 | `get_mood` | Mood & Persona | `VIEW_MODEL_ROUTED` | None | Compact Live | Check Venom AI's currently active mood. |
| 75 | `get_exact_location` | Phone Guardian | `DEVICE_TOOLS_EXECUTOR` | ACCESS_FINE_LOCATION | Compact Live | Get real GPS location with village/city/state and Maps link. |
| 76 | `deep_phone_scan` | Phone Guardian | `DEVICE_TOOLS_EXECUTOR` | All Files Access (optional) | Compact Live | Run real deep storage/junk/duplicate/APK phone health scan. |
| 77 | `find_manage_file` | Phone Guardian | `DEVICE_TOOLS_EXECUTOR` | All Files Access (optional) | Compact Live | Search, open, or delete exact files in phone storage safely. |
| 78 | `game_mode_vision` | Phone Guardian | `DEVICE_TOOLS_EXECUTOR` | MediaProjection | Compact Live | Start, stop, or check Smart Game Coach live screen vision. |
| 79 | `task_queue_gateway` | Task Queue | `DEVICE_TOOLS_EXECUTOR` | None | Compact Live | Queue, list, cancel, or inspect safe background read-only task chains. |
| 80 | `venom_keyboard_status` | Venom Keyboard | `VIEW_MODEL_ROUTED` | None | Compact Live | Check whether Venom Keyboard IME is enabled and active. |
| 81 | `venom_keyboard_read_current_input` | Venom Keyboard | `VIEW_MODEL_ROUTED` | None | Compact Live | Read current text inside the active focused input box. |
| 82 | `venom_keyboard_live_type` | Venom Keyboard | `VIEW_MODEL_ROUTED` | Venom Keyboard IME | Compact Live | Type text live into the active focused input field via Venom Keyboard. |
| 83 | `venom_keyboard_translate_type` | Venom Keyboard | `VIEW_MODEL_ROUTED` | Venom Keyboard IME | Compact Live | Translate and type text into the active input box. |
| 84 | `venom_keyboard_ai_edit` | Venom Keyboard | `VIEW_MODEL_ROUTED` | Venom Keyboard IME | Compact Live | Rewrite/polish/fix grammar in the active input box via Venom Keyboard. |
| 85 | `venom_keyboard_undo` | Venom Keyboard | `VIEW_MODEL_ROUTED` | Venom Keyboard IME | Compact Live | Undo the last Venom Keyboard AI edit or live-type insertion. |
| 86 | `hardware_control_gateway` | Smart Gateways | `VENOM_TOOL_REGISTRY` | Gateway-dependent | Dynamic Gateway | Extended hardware toggles (airplane panel, hotspot panel, NFC, auto-sync, vibration). |
| 87 | `communication_sos_gateway` | Smart Gateways | `VENOM_TOOL_REGISTRY` | SEND_SMS / ACCESS_FINE_LOCATION | Dynamic Gateway | SOS alert, emergency SMS/location share, quick contact actions. |
| 88 | `productivity_media_gateway` | Smart Gateways | `VENOM_TOOL_REGISTRY` | Camera / Calendar (per action) | Dynamic Gateway | Notes, expenses, habits, timers, alarms, media playback, QR/OCR. |
| 89 | `weather_travel_gateway` | Smart Gateways | `VENOM_TOOL_REGISTRY` | ACCESS_FINE_LOCATION / Internet | Dynamic Gateway | Weather forecast, nearby places, parking spot, travel/navigation helpers. |
| 90 | `task_agent_gateway` | Smart Gateways | `VENOM_TOOL_REGISTRY` | Gateway-dependent | Compact Live | Timed multi-step command chains (run_command_chain), voice_wakeup, coding agent tasks. |
| 91 | `hidden_terminal_gateway` | Smart Gateways | `VENOM_TOOL_REGISTRY` | All Files Access | Dynamic Gateway | On-demand file manager and lightweight shell inside /storage/emulated/0. |
| 92 | `image_generate` | Smart Gateways | `VENOM_TOOL_REGISTRY` | Provider-dependent | Dynamic Gateway | Generate images via selected provider (ChatGPT, Gemini, Custom App, or API). |
| 93 | `admin_system_audit` | Master Admin | `ADMIN_HANDLER` | VERIFIED_MASTER_ADMIN | Dynamic Gateway | Run full Master Admin system health audit and upgrade report. |
| 94 | `admin_inspect_logs` | Master Admin | `ADMIN_HANDLER` | VERIFIED_MASTER_ADMIN | Dynamic Gateway | Inspect redacted runtime error/WS/API logs (Master Admin only). |
| 95 | `admin_feature_lab` | Master Admin | `ADMIN_HANDLER` | VERIFIED_MASTER_ADMIN | Dynamic Gateway | Manage Admin Feature Lab, verbose logging, roadmap ideas, and plan preview. |
| 96 | `admin_user_plan_inspector` | Master Admin | `ADMIN_HANDLER` | VERIFIED_MASTER_ADMIN | Dynamic Gateway | Inspect live RTDB user/plan/license analytics (Master Admin only). |
| 97 | `admin_export_diagnostics` | Master Admin | `ADMIN_HANDLER` | VERIFIED_MASTER_ADMIN | Dynamic Gateway | Export redacted diagnostic JSON snapshot (Master Admin only). |
| 98 | `dynamic_tool_gateway` | Dynamic Router | `DYNAMIC_GATEWAY` | Target-tool-dependent | Compact Live | Search and execute any Venom AI tool not listed directly in the compact Live tool set (supports action='search' or action='run'). |
| 99 | `set_alarm` | Core Device | `VENOM_TOOL_REGISTRY` | Clock Studio | Dynamic Gateway | Set a real alarm in Venom Clock Studio (`hour`, `minute`, `label`). |
| 100 | `set_timer` | Core Device | `VENOM_TOOL_REGISTRY` | Clock Studio | Dynamic Gateway | Start a real countdown timer in Venom Clock Studio (`seconds`, `minutes`, `label`). |
| 101 | `add_note` | Core Device | `VENOM_TOOL_REGISTRY` | Venom Notes | Dynamic Gateway | Save a real note inside Venom Notes (`title`, `content`, `tags`). |
| 102 | `search_notes` | Core Device | `VENOM_TOOL_REGISTRY` | Venom Notes | Dynamic Gateway | Search saved notes in Venom Notes (`query`). |
| 103 | `list_notes` | Core Device | `VENOM_TOOL_REGISTRY` | Venom Notes | Dynamic Gateway | List all recent saved notes from Venom Notes. |

> **Internal Router (Not Exposed to Gemini Live):** `queue_step_router` (`data/queue/QueueStepRouter.kt`) maps queued step types strictly to real read-only tools (`get_battery`, `get_device_info`, `get_storage_info`, `get_network_info`, `smart_thermal_cooling_guard`). Risky types (`DELETE`, `SEND`, `INSTALL`, `MOVE`) are blocked with `BLOCKED_PENDING_CONFIRM`.
