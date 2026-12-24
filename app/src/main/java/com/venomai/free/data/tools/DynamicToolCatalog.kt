package com.venomai.free.data.tools

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

enum class ToolDomain(val label: String) {
    CORE_DEVICE("Core Device"),
    AUDIO_DISPLAY("Audio & Display"),
    MEMORY("Memory & Recall"),
    COMMUNICATION("Communication"),
    MEDIA_YOUTUBE("Media & YouTube"),
    SCREEN_VISION("Screen Vision"),
    SYSTEM_THERMAL("System & Thermal"),
    PRODUCTIVITY("Productivity"),
    OVERLAY_EDGE("Overlay & Edge Glow"),
    APP_CONTROL("App Control"),
    MOOD_PERSONA("Mood & Persona"),
    PHONE_GUARDIAN("Phone Guardian"),
    KEYBOARD("Venom Keyboard"),
    TASK_QUEUE("Task Queue"),
    GATEWAY("Smart Gateways"),
    ADMIN("Master Admin"),
    INTERNAL_META("Dynamic Router")
}

enum class ToolHandlerBinding {
    DEVICE_TOOLS_EXECUTOR,
    PHASE1_UTILITY,
    VENOM_TOOL_REGISTRY,
    OVERLAY_AI_HANDLER,
    APP_TOOL_REGISTRY,
    VIEW_MODEL_ROUTED,
    ADMIN_HANDLER,
    DYNAMIC_GATEWAY
}

data class DynamicToolEntry(
    val name: String,
    val domain: ToolDomain,
    val description: String,
    val aliases: List<String> = emptyList(),
    val requiredArgs: List<String> = emptyList(),
    val paramsSchemaJson: String = """{"type":"OBJECT","properties":{}}""",
    val handlerBinding: ToolHandlerBinding,
    val requiresPermission: String = "None",
    val rtdbPolicyKey: String = name,
    val isCompactLive: Boolean = false,
    val isInternalOrMeta: Boolean = false
)

/**
 * Single Source of Truth for ALL real Venom AI tools (architected to scale cleanly to 200+ tools).
 * Pure-JVM — zero Android framework imports so parity & contract tests run fast on CI.
 */
object DynamicToolCatalog {

    const val DYNAMIC_GATEWAY_TOOL_NAME = "dynamic_tool_gateway"

    private val schemaJson = Json { ignoreUnknownKeys = true }

    val entries: List<DynamicToolEntry> = listOf(
        // --- Core Device ---
        entry("set_torch", ToolDomain.CORE_DEVICE, "Turn rear camera flashlight/torch ON or OFF with hardware confirmation.", listOf("flashlight", "torch", "flash"), listOf("on"), """{"type":"OBJECT","properties":{"on":{"type":"BOOLEAN"}},"required":["on"]}""", ToolHandlerBinding.DEVICE_TOOLS_EXECUTOR, "Camera (torch)", compact = true),
        entry("set_alarm", ToolDomain.CORE_DEVICE, "Create, list, enable, disable, rename, or delete a real alarm in Venom Clock Studio.", listOf("alarm", "wake"), emptyList(), """{"type":"OBJECT","properties":{"action":{"type":"STRING"},"hour":{"type":"INTEGER"},"minute":{"type":"INTEGER"},"label":{"type":"STRING"},"repeat_days":{"type":"STRING"},"confirmed":{"type":"BOOLEAN"}}}""", ToolHandlerBinding.VENOM_TOOL_REGISTRY, "Clock Studio", compact = true),
        entry("set_timer", ToolDomain.CORE_DEVICE, "Start, pause, resume, cancel, or check a real countdown timer in Venom Clock Studio.", listOf("timer", "countdown"), emptyList(), """{"type":"OBJECT","properties":{"action":{"type":"STRING"},"hours":{"type":"INTEGER"},"minutes":{"type":"INTEGER"},"seconds":{"type":"INTEGER"},"label":{"type":"STRING"}}}""", ToolHandlerBinding.VENOM_TOOL_REGISTRY, "Clock Studio", compact = true),
        entry("add_note", ToolDomain.CORE_DEVICE, "Save a real note inside Venom Notes.", listOf("note", "save_note"), listOf("content"), """{"type":"OBJECT","properties":{"title":{"type":"STRING"},"content":{"type":"STRING"},"tags":{"type":"STRING"}},"required":["content"]}""", ToolHandlerBinding.VENOM_TOOL_REGISTRY, "Venom Notes", compact = true),
        entry("search_notes", ToolDomain.CORE_DEVICE, "Search saved notes in Venom Notes.", listOf("find_note", "notes"), emptyList(), """{"type":"OBJECT","properties":{"query":{"type":"STRING"}}}""", ToolHandlerBinding.VENOM_TOOL_REGISTRY, "Venom Notes", compact = true),
        entry("list_notes", ToolDomain.CORE_DEVICE, "List all recent saved notes from Venom Notes.", listOf("all_notes", "show_notes"), emptyList(), """{"type":"OBJECT","properties":{}}""", ToolHandlerBinding.VENOM_TOOL_REGISTRY, "Venom Notes", compact = true),
        entry("get_time", ToolDomain.CORE_DEVICE, "Get exact current device time, weekday, date, and timezone.", listOf("clock", "time", "date"), emptyList(), handler = ToolHandlerBinding.DEVICE_TOOLS_EXECUTOR, compact = true),
        entry("get_battery", ToolDomain.CORE_DEVICE, "Get battery percentage, charging state, and plug source.", listOf("battery", "charging"), emptyList(), handler = ToolHandlerBinding.DEVICE_TOOLS_EXECUTOR, compact = true),
        entry("open_app", ToolDomain.CORE_DEVICE, "Open installed Android app, Play Store install, or confirmed uninstall.", listOf("launch_app", "start_app"), listOf("name"), """{"type":"OBJECT","properties":{"name":{"type":"STRING"},"action":{"type":"STRING"},"confirm":{"type":"BOOLEAN"}},"required":["name"]}""", ToolHandlerBinding.DEVICE_TOOLS_EXECUTOR, "Overlay/Accessibility (background)", compact = true),
        entry("set_wifi", ToolDomain.CORE_DEVICE, "Toggle Wi-Fi or open Android Wi-Fi settings panel.", listOf("wifi_toggle"), listOf("on"), """{"type":"OBJECT","properties":{"on":{"type":"BOOLEAN"}},"required":["on"]}""", ToolHandlerBinding.DEVICE_TOOLS_EXECUTOR, "System Settings panel", compact = true),
        entry("get_wifi_status", ToolDomain.CORE_DEVICE, "Check live Wi-Fi connection status and SSID.", listOf("wifi_status"), emptyList(), handler = ToolHandlerBinding.DEVICE_TOOLS_EXECUTOR, perm = "ACCESS_FINE_LOCATION (SSID)"),
        entry("set_bluetooth", ToolDomain.CORE_DEVICE, "Toggle Bluetooth or open Bluetooth settings panel.", listOf("bluetooth_toggle"), listOf("on"), """{"type":"OBJECT","properties":{"on":{"type":"BOOLEAN"}},"required":["on"]}""", ToolHandlerBinding.DEVICE_TOOLS_EXECUTOR, "BLUETOOTH_CONNECT", compact = true),
        entry("get_bluetooth_status", ToolDomain.CORE_DEVICE, "Check Bluetooth ON/OFF state and connected devices.", listOf("bt_status", "bluetooth_status"), emptyList(), handler = ToolHandlerBinding.DEVICE_TOOLS_EXECUTOR, perm = "BLUETOOTH_CONNECT"),
        entry("set_dnd", ToolDomain.CORE_DEVICE, "Set Do Not Disturb mode (off, priority, total_silence, alarms_only).", listOf("dnd", "do_not_disturb"), listOf("mode"), """{"type":"OBJECT","properties":{"mode":{"type":"STRING"}},"required":["mode"]}""", ToolHandlerBinding.DEVICE_TOOLS_EXECUTOR, "NOTIFICATION_POLICY_ACCESS", compact = true),
        entry("get_dnd_status", ToolDomain.CORE_DEVICE, "Read current Do Not Disturb interruption filter status.", listOf("dnd_status"), emptyList(), handler = ToolHandlerBinding.DEVICE_TOOLS_EXECUTOR, perm = "None"),
        entry("open_system_settings_panel", ToolDomain.CORE_DEVICE, "Open Android settings panel (wifi, bluetooth, battery, display, sound, hotspot, accessibility, etc.).", listOf("settings_panel", "open_settings"), listOf("panel"), """{"type":"OBJECT","properties":{"panel":{"type":"STRING"}},"required":["panel"]}""", ToolHandlerBinding.DEVICE_TOOLS_EXECUTOR, "None", compact = true),
        entry("set_screen_timeout", ToolDomain.CORE_DEVICE, "Read or change screen sleep timeout in seconds/minutes.", listOf("screen_timeout", "sleep_timeout"), emptyList(), """{"type":"OBJECT","properties":{"seconds":{"type":"INTEGER"},"minutes":{"type":"INTEGER"},"action":{"type":"STRING"}}}""", ToolHandlerBinding.DEVICE_TOOLS_EXECUTOR, "WRITE_SETTINGS"),
        entry("screenshot_capture_tool", ToolDomain.CORE_DEVICE, "Capture a screenshot via Accessibility Service (Android 9+).", listOf("take_screenshot", "screenshot"), emptyList(), handler = ToolHandlerBinding.PHASE1_UTILITY, perm = "ACCESSIBILITY_SERVICE"),
        entry("battery_saver_mode_tool", ToolDomain.CORE_DEVICE, "Check system Battery Saver state and open Battery Saver Settings.", listOf("battery_saver", "power_saver"), emptyList(), """{"type":"OBJECT","properties":{"enabled":{"type":"BOOLEAN"}}}""", ToolHandlerBinding.PHASE1_UTILITY, perm = "None"),
        entry("lock_screen_tool", ToolDomain.CORE_DEVICE, "Lock the device screen via Accessibility Service (Android 9+).", listOf("lock_phone", "screen_lock"), emptyList(), """{"type":"OBJECT","properties":{"action":{"type":"STRING"}}}""", ToolHandlerBinding.PHASE1_UTILITY, perm = "ACCESSIBILITY_SERVICE"),
        entry("lock_orientation_mode_tool", ToolDomain.CORE_DEVICE, "Lock screen rotation or enable auto-rotate.", listOf("orientation_lock", "auto_rotate", "rotation_lock"), emptyList(), """{"type":"OBJECT","properties":{"locked":{"type":"BOOLEAN"}}}""", ToolHandlerBinding.PHASE1_UTILITY, perm = "WRITE_SETTINGS"),
        entry("ultra_battery_saver_mode_tool", ToolDomain.CORE_DEVICE, "Toggle Venom AI Ultra Battery Saver mode and threshold.", listOf("ultra_battery_saver", "ultra_saver"), emptyList(), """{"type":"OBJECT","properties":{"enabled":{"type":"BOOLEAN"},"thresholdPercent":{"type":"INTEGER"}}}""", ToolHandlerBinding.PHASE1_UTILITY, perm = "None"),

        // --- Audio & Display ---
        entry("set_volume", ToolDomain.AUDIO_DISPLAY, "Set media, ring/ringer, alarm, notification, call, or all volume percentage (0-100).", listOf("volume", "change_volume", "ring volume", "ringer volume", "alarm volume", "notification volume", "call volume"), listOf("percent"), """{"type":"OBJECT","properties":{"percent":{"type":"NUMBER"},"stream":{"type":"STRING"}},"required":["percent"]}""", ToolHandlerBinding.DEVICE_TOOLS_EXECUTOR, "DND (if silencing)", compact = true),
        entry("set_stream_volume", ToolDomain.AUDIO_DISPLAY, "Set volume percentage for a specific audio stream (media, ring, alarm, notification, call).", listOf("stream_volume", "ringtone_volume", "ringer_volume", "alarm_volume", "notif_volume"), listOf("stream", "percent"), """{"type":"OBJECT","properties":{"stream":{"type":"STRING"},"percent":{"type":"INTEGER"}},"required":["stream","percent"]}""", ToolHandlerBinding.DEVICE_TOOLS_EXECUTOR, "DND (if silencing)"),
        entry("set_brightness", ToolDomain.AUDIO_DISPLAY, "Adjust screen brightness percentage (0-100).", listOf("brightness"), listOf("percent"), """{"type":"OBJECT","properties":{"percent":{"type":"NUMBER"}},"required":["percent"]}""", ToolHandlerBinding.DEVICE_TOOLS_EXECUTOR, "WRITE_SETTINGS", compact = true),
        entry("get_brightness", ToolDomain.AUDIO_DISPLAY, "Get current screen brightness percentage and auto-brightness mode.", listOf("brightness_status"), emptyList(), handler = ToolHandlerBinding.DEVICE_TOOLS_EXECUTOR, perm = "None"),
        entry("audio_routing_and_bt_info", ToolDomain.AUDIO_DISPLAY, "Report active audio output route (speaker, wired, BT) and connected BT audio devices.", listOf("audio_route", "bt_audio_info", "speaker_bluetooth"), emptyList(), """{"type":"OBJECT","properties":{"action":{"type":"STRING"}}}""", ToolHandlerBinding.DEVICE_TOOLS_EXECUTOR, "BLUETOOTH_CONNECT"),
        entry("dark_mode_tool", ToolDomain.AUDIO_DISPLAY, "Toggle Venom AI Dark Mode / Light Mode immediately.", listOf("dark_mode", "light_mode", "night_mode"), emptyList(), """{"type":"OBJECT","properties":{"enabled":{"type":"BOOLEAN"},"mode":{"type":"STRING"},"openSystemSettings":{"type":"BOOLEAN"}}}""", ToolHandlerBinding.PHASE1_UTILITY, perm = "None"),
        entry("reading_mode_tool", ToolDomain.AUDIO_DISPLAY, "Toggle Reading Mode (warm eye-comfort amber overlay).", listOf("reading_mode", "eye_comfort"), emptyList(), """{"type":"OBJECT","properties":{"enabled":{"type":"BOOLEAN"},"openSystemSettings":{"type":"BOOLEAN"}}}""", ToolHandlerBinding.PHASE1_UTILITY, perm = "None"),
        entry("mute_on_off_tool", ToolDomain.AUDIO_DISPLAY, "Mute or unmute device ringer and media volume.", listOf("mute_phone", "unmute_phone", "silent_mode"), emptyList(), """{"type":"OBJECT","properties":{"mute":{"type":"BOOLEAN"},"enabled":{"type":"BOOLEAN"}}}""", ToolHandlerBinding.PHASE1_UTILITY, perm = "NOTIFICATION_POLICY_ACCESS"),
        entry("vibrate_mode_tool", ToolDomain.AUDIO_DISPLAY, "Switch phone ringer between Vibrate Mode and Normal Mode.", listOf("vibrate", "vibrate_mode"), emptyList(), """{"type":"OBJECT","properties":{"enabled":{"type":"BOOLEAN"}}}""", ToolHandlerBinding.PHASE1_UTILITY, perm = "NOTIFICATION_POLICY_ACCESS"),
        entry("set_ui_design_tool", ToolDomain.AUDIO_DISPLAY, "Switch full-app UI/UX design theme (default clay or curated themes).", listOf("ui_theme", "change_ui_design"), listOf("theme_id"), """{"type":"OBJECT","properties":{"theme_id":{"type":"STRING"}},"required":["theme_id"]}""", ToolHandlerBinding.VIEW_MODEL_ROUTED, perm = "None"),

        // --- Memory & Recall ---
        entry("remember", ToolDomain.MEMORY, "Save a lasting personal fact to Smart Memories.", listOf("save_memory", "note_fact"), listOf("fact"), """{"type":"OBJECT","properties":{"fact":{"type":"STRING"},"category":{"type":"STRING"}},"required":["fact"]}""", ToolHandlerBinding.DEVICE_TOOLS_EXECUTOR, "None", compact = true),
        entry("forget", ToolDomain.MEMORY, "Delete matching non-manual entries from Smart Memories.", listOf("delete_memory", "remove_memory"), listOf("about"), """{"type":"OBJECT","properties":{"about":{"type":"STRING"}},"required":["about"]}""", ToolHandlerBinding.DEVICE_TOOLS_EXECUTOR, "None"),
        entry("list_memories", ToolDomain.MEMORY, "List all saved Smart Memories.", listOf("show_memories", "get_memories"), emptyList(), handler = ToolHandlerBinding.DEVICE_TOOLS_EXECUTOR, compact = true),
        entry("search_past_sessions", ToolDomain.MEMORY, "Search encrypted past chat/voice sessions for prior facts.", listOf("recall_sessions", "past_chats"), listOf("query"), """{"type":"OBJECT","properties":{"query":{"type":"STRING"},"limit":{"type":"INTEGER"}},"required":["query"]}""", ToolHandlerBinding.DEVICE_TOOLS_EXECUTOR, perm = "None"),

        // --- Communication ---
        entry("send_whatsapp_message", ToolDomain.COMMUNICATION, "Send WhatsApp message via Linked Device bridge or Android WhatsApp app.", listOf("whatsapp_send", "send_wa"), listOf("recipient"), """{"type":"OBJECT","properties":{"recipient":{"type":"STRING"},"message":{"type":"STRING"},"confirm":{"type":"BOOLEAN"}},"required":["recipient"]}""", ToolHandlerBinding.DEVICE_TOOLS_EXECUTOR, "READ_CONTACTS / Accessibility", compact = true),
        entry("search_contact", ToolDomain.COMMUNICATION, "Search phone contacts by name or number.", listOf("find_contact", "lookup_contact"), listOf("name"), """{"type":"OBJECT","properties":{"name":{"type":"STRING"}},"required":["name"]}""", ToolHandlerBinding.DEVICE_TOOLS_EXECUTOR, "READ_CONTACTS", compact = true),
        entry("call_contact", ToolDomain.COMMUNICATION, "Place a phone call to a confirmed contact or number.", listOf("phone_call", "dial_contact"), listOf("target"), """{"type":"OBJECT","properties":{"target":{"type":"STRING"},"confirm":{"type":"BOOLEAN"}},"required":["target"]}""", ToolHandlerBinding.DEVICE_TOOLS_EXECUTOR, "CALL_PHONE / READ_CONTACTS", compact = true),
        entry("get_recent_notifications", ToolDomain.COMMUNICATION, "Read recent device notifications via Notification Listener.", listOf("notifications", "read_notifications"), emptyList(), """{"type":"OBJECT","properties":{"include_messaging_content":{"type":"BOOLEAN"}}}""", ToolHandlerBinding.DEVICE_TOOLS_EXECUTOR, "NOTIFICATION_LISTENER"),
        entry("manage_favorite_contacts", ToolDomain.COMMUNICATION, "List, search, add, update, or delete favorite contacts and nicknames.", listOf("favorite_contacts", "fav_contacts"), listOf("action"), """{"type":"OBJECT","properties":{"action":{"type":"STRING"},"name":{"type":"STRING"},"phone":{"type":"STRING"},"nickname":{"type":"STRING"}},"required":["action"]}""", ToolHandlerBinding.DEVICE_TOOLS_EXECUTOR, "None"),
        entry("whatsapp_automation_gateway", ToolDomain.COMMUNICATION, "WhatsApp linked device contacts, chat memory, recent chats, and delete-for-everyone.", listOf("wa_gateway", "whatsapp_memory"), listOf("action"), """{"type":"OBJECT","properties":{"action":{"type":"STRING"},"query":{"type":"STRING"}},"required":["action"]}""", ToolHandlerBinding.VENOM_TOOL_REGISTRY, "Linked Device / Accessibility", compact = true),
        entry("telegram_automation_gateway", ToolDomain.COMMUNICATION, "Telegram messaging, bot/channel send, and hybrid DM quick-reply.", listOf("telegram", "send_telegram"), listOf("action"), """{"type":"OBJECT","properties":{"action":{"type":"STRING"},"target":{"type":"STRING"},"message":{"type":"STRING"}},"required":["action"]}""", ToolHandlerBinding.VIEW_MODEL_ROUTED, "Internet / Notification Access"),

        // --- Media & YouTube ---
        entry("play_youtube", ToolDomain.MEDIA_YOUTUBE, "Play a song/video directly on YouTube or control playback/subscriptions.", listOf("youtube_play", "play_song"), emptyList(), """{"type":"OBJECT","properties":{"action":{"type":"STRING"},"query":{"type":"STRING"},"confirm":{"type":"BOOLEAN"}}}""", ToolHandlerBinding.DEVICE_TOOLS_EXECUTOR, "Accessibility (fallback tap)", compact = true),
        entry("youtube_automation_gateway", ToolDomain.MEDIA_YOUTUBE, "YouTube playback, playlist, channel info, subscribe, and bell controls.", listOf("yt_gateway", "youtube_automation"), listOf("action"), """{"type":"OBJECT","properties":{"action":{"type":"STRING"},"query":{"type":"STRING"}},"required":["action"]}""", ToolHandlerBinding.VIEW_MODEL_ROUTED, "Accessibility", compact = true),

        // --- Screen Vision ---
        entry("read_screen_tool", ToolDomain.SCREEN_VISION, "Capture and inspect the current phone screen via Accessibility.", listOf("read_screen", "look_at_screen"), emptyList(), handler = ToolHandlerBinding.VENOM_TOOL_REGISTRY, perm = "ACCESSIBILITY_SERVICE", compact = true),
        entry("screen_action_tool", ToolDomain.SCREEN_VISION, "Tap, scroll, type, or navigate UI elements on the current screen.", listOf("screen_tap", "screen_scroll"), listOf("action"), """{"type":"OBJECT","properties":{"action":{"type":"STRING"},"target_label":{"type":"STRING"},"direction":{"type":"STRING"},"count":{"type":"INTEGER"},"text":{"type":"STRING"}},"required":["action"]}""", ToolHandlerBinding.VENOM_TOOL_REGISTRY, "ACCESSIBILITY_SERVICE", compact = true),
        entry("proactive_screen_companion", ToolDomain.SCREEN_VISION, "Start/stop continuous Screen Vision + 4-side neon glow, sleep, or status.", listOf("screen_vision", "screen_companion"), listOf("action"), """{"type":"OBJECT","properties":{"action":{"type":"STRING"}},"required":["action"]}""", ToolHandlerBinding.VIEW_MODEL_ROUTED, "ACCESSIBILITY_SERVICE / OVERLAY", compact = true),

        // --- System, Thermal & Diagnostics ---
        entry("get_device_info", ToolDomain.SYSTEM_THERMAL, "Report model, Android version, RAM, battery temp/health, screen size, and uptime.", listOf("device_info", "phone_specs"), emptyList(), handler = ToolHandlerBinding.DEVICE_TOOLS_EXECUTOR, compact = true),
        entry("get_storage_info", ToolDomain.SYSTEM_THERMAL, "Report internal storage free/used/total GB and optional category breakdown.", listOf("storage_info", "storage_analyze"), emptyList(), """{"type":"OBJECT","properties":{"action":{"type":"STRING"}}}""", ToolHandlerBinding.DEVICE_TOOLS_EXECUTOR, "All Files Access (optional)", compact = true),
        entry("get_network_info", ToolDomain.SYSTEM_THERMAL, "Report live Wi-Fi/5G/4G link speed, frequency, RSSI, VPN, and metered state.", listOf("network_info", "internet_speed"), emptyList(), handler = ToolHandlerBinding.DEVICE_TOOLS_EXECUTOR, compact = true),
        entry("smart_thermal_cooling_guard", ToolDomain.SYSTEM_THERMAL, "Analyze device temperature/thermal status or trigger Venom cooling actions.", listOf("thermal_guard", "cool_phone", "phone_temp"), emptyList(), """{"type":"OBJECT","properties":{"action":{"type":"STRING"}}}""", ToolHandlerBinding.DEVICE_TOOLS_EXECUTOR, "None", compact = true),
        entry("auto_update_app", ToolDomain.SYSTEM_THERMAL, "Check/toggle hands-free Venom AI auto-update and auto-install settings.", listOf("auto_update"), listOf("action"), """{"type":"OBJECT","properties":{"action":{"type":"STRING"}},"required":["action"]}""", ToolHandlerBinding.VIEW_MODEL_ROUTED, "REQUEST_INSTALL_PACKAGES"),
        entry("web_search_tool", ToolDomain.SYSTEM_THERMAL, "Log a live web search query and surface Google Search grounding sources.", listOf("google_search", "search_web"), listOf("query"), """{"type":"OBJECT","properties":{"query":{"type":"STRING"}},"required":["query"]}""", ToolHandlerBinding.PHASE1_UTILITY, "Internet", compact = true),
        entry("run_website", ToolDomain.SYSTEM_THERMAL, "Start, stop, refresh, inspect, or open local Build Studio website preview in Chrome.", listOf("website_preview", "localhost_preview"), listOf("action"), """{"type":"OBJECT","properties":{"action":{"type":"STRING"}},"required":["action"]}""", ToolHandlerBinding.VIEW_MODEL_ROUTED, "None"),

        // --- Productivity ---
        entry("get_calendar_agenda", ToolDomain.PRODUCTIVITY, "Read real calendar events for today, tomorrow, or week.", listOf("calendar_agenda", "today_events"), emptyList(), """{"type":"OBJECT","properties":{"range":{"type":"STRING"}}}""", ToolHandlerBinding.DEVICE_TOOLS_EXECUTOR, "READ_CALENDAR", compact = true),
        entry("morning_daily_briefing", ToolDomain.PRODUCTIVITY, "Generate live morning briefing (time, battery/temp, network, agenda, reminders).", listOf("daily_briefing", "morning_brief"), emptyList(), handler = ToolHandlerBinding.DEVICE_TOOLS_EXECUTOR, perm = "READ_CALENDAR (optional)", compact = true),
        entry("focus_pomodoro_coach", ToolDomain.PRODUCTIVITY, "Start, pause, resume, stop, or check a Pomodoro focus countdown coach.", listOf("pomodoro", "focus_timer", "pause timer", "resume timer", "stop timer", "timer pause karo", "timer resume karo", "pomodoro band karo"), listOf("action"), """{"type":"OBJECT","properties":{"action":{"type":"STRING"},"focus_minutes":{"type":"INTEGER"},"break_minutes":{"type":"INTEGER"},"task":{"type":"STRING"}},"required":["action"]}""", ToolHandlerBinding.DEVICE_TOOLS_EXECUTOR, "None"),
        entry("save_chat_or_meeting_summary_doc", ToolDomain.PRODUCTIVITY, "Save a real .md or .txt summary document into Documents/VenomAI_Summaries.", listOf("save_summary", "meeting_doc"), listOf("title", "content"), """{"type":"OBJECT","properties":{"title":{"type":"STRING"},"content":{"type":"STRING"},"format":{"type":"STRING"}},"required":["title","content"]}""", ToolHandlerBinding.DEVICE_TOOLS_EXECUTOR, "Storage/MediaStore"),
        entry("smart_voice_scheduled_reminder", ToolDomain.PRODUCTIVITY, "Schedule, list, or cancel timed Gemini Live voice reminders.", listOf("voice_reminder", "schedule_reminder"), listOf("action"), """{"type":"OBJECT","properties":{"action":{"type":"STRING"},"message":{"type":"STRING"},"delay_minutes":{"type":"INTEGER"},"delay_seconds":{"type":"INTEGER"}},"required":["action"]}""", ToolHandlerBinding.DEVICE_TOOLS_EXECUTOR, "POST_NOTIFICATIONS", compact = true),

        // --- Overlay & 4-Side Edge Glow ---
        entry("list_overlay_styles", ToolDomain.OVERLAY_EDGE, "List all available floating voice overlay styles.", listOf("overlay_styles"), emptyList(), handler = ToolHandlerBinding.OVERLAY_AI_HANDLER, perm = "SYSTEM_ALERT_WINDOW"),
        entry("set_overlay_style", ToolDomain.OVERLAY_EDGE, "Switch active floating voice overlay style (omit style to cycle next).", listOf("change_overlay_style"), emptyList(), """{"type":"OBJECT","properties":{"style_id":{"type":"STRING"},"style":{"type":"STRING"}}}""", ToolHandlerBinding.OVERLAY_AI_HANDLER, perm = "SYSTEM_ALERT_WINDOW"),
        entry("update_overlay_setting", ToolDomain.OVERLAY_EDGE, "Update voice overlay size, glow, opacity, or position setting.", listOf("overlay_setting"), listOf("key", "value"), """{"type":"OBJECT","properties":{"key":{"type":"STRING"},"value":{"type":"STRING"}},"required":["key","value"]}""", ToolHandlerBinding.OVERLAY_AI_HANDLER, perm = "SYSTEM_ALERT_WINDOW"),
        entry("reset_overlay_style", ToolDomain.OVERLAY_EDGE, "Reset floating voice overlay style and settings to defaults.", listOf("overlay_reset"), emptyList(), handler = ToolHandlerBinding.OVERLAY_AI_HANDLER, perm = "SYSTEM_ALERT_WINDOW"),
        entry("preview_overlay_style", ToolDomain.OVERLAY_EDGE, "Temporarily preview a floating voice overlay style.", listOf("overlay_preview"), listOf("style"), """{"type":"OBJECT","properties":{"style":{"type":"STRING"}},"required":["style"]}""", ToolHandlerBinding.OVERLAY_AI_HANDLER, perm = "SYSTEM_ALERT_WINDOW"),
        entry("list_edge_styles", ToolDomain.OVERLAY_EDGE, "List all 4-side Screen Vision neon edge glow styles.", listOf("edge_styles", "glow_styles"), emptyList(), handler = ToolHandlerBinding.OVERLAY_AI_HANDLER, perm = "SYSTEM_ALERT_WINDOW"),
        entry("set_edge_style", ToolDomain.OVERLAY_EDGE, "Switch active 4-side Screen Vision neon edge glow style (omit style to cycle next).", listOf("change_edge_style", "change_glow_style"), emptyList(), """{"type":"OBJECT","properties":{"style_id":{"type":"STRING"},"style":{"type":"STRING"}}}""", ToolHandlerBinding.OVERLAY_AI_HANDLER, perm = "SYSTEM_ALERT_WINDOW"),
        entry("update_edge_setting", ToolDomain.OVERLAY_EDGE, "Update 4-side edge glow thickness, speed, or opacity setting.", listOf("edge_setting", "glow_setting"), listOf("key", "value"), """{"type":"OBJECT","properties":{"key":{"type":"STRING"},"value":{"type":"STRING"}},"required":["key","value"]}""", ToolHandlerBinding.OVERLAY_AI_HANDLER, perm = "SYSTEM_ALERT_WINDOW"),
        entry("preview_edge_style", ToolDomain.OVERLAY_EDGE, "Temporarily preview a 4-side neon edge glow style.", listOf("edge_preview", "glow_preview"), listOf("style"), """{"type":"OBJECT","properties":{"style":{"type":"STRING"}},"required":["style"]}""", ToolHandlerBinding.OVERLAY_AI_HANDLER, perm = "SYSTEM_ALERT_WINDOW"),

        // --- App Control (AppToolRegistry) ---
        entry("change_orb", ToolDomain.APP_CONTROL, "Switch or restore the animated Venom Orb visual style.", listOf("orb_style", "switch_orb"), emptyList(), """{"type":"OBJECT","properties":{"action":{"type":"STRING"},"style":{"type":"STRING"}}}""", ToolHandlerBinding.APP_TOOL_REGISTRY, "None"),
        entry("change_language", ToolDomain.APP_CONTROL, "Switch assistant conversation language (Hindi, Hinglish, English, etc.).", listOf("set_language", "switch_language"), listOf("language"), """{"type":"OBJECT","properties":{"language":{"type":"STRING"}},"required":["language"]}""", ToolHandlerBinding.APP_TOOL_REGISTRY, "None"),
        entry("manage_custom_instructions", ToolDomain.APP_CONTROL, "Add, list, remove, enable, or disable global custom instructions.", listOf("custom_instructions"), listOf("action"), """{"type":"OBJECT","properties":{"action":{"type":"STRING"},"text":{"type":"STRING"}},"required":["action"]}""", ToolHandlerBinding.APP_TOOL_REGISTRY, "None"),
        entry("switch_live_model", ToolDomain.APP_CONTROL, "List, switch, or restore the active Gemini Live model.", listOf("change_model", "live_model"), listOf("action"), """{"type":"OBJECT","properties":{"action":{"type":"STRING"},"model_id":{"type":"STRING"}},"required":["action"]}""", ToolHandlerBinding.APP_TOOL_REGISTRY, "None"),
        entry("manage_app_update", ToolDomain.APP_CONTROL, "Check, download, check progress, or install Venom AI app updates.", listOf("check_update", "app_update"), listOf("action"), """{"type":"OBJECT","properties":{"action":{"type":"STRING"}},"required":["action"]}""", ToolHandlerBinding.APP_TOOL_REGISTRY, "REQUEST_INSTALL_PACKAGES"),
        entry("manage_persona_studio", ToolDomain.APP_CONTROL, "Open Persona Studio or switch/restore assistant persona preset.", listOf("persona_studio", "set_persona"), listOf("action"), """{"type":"OBJECT","properties":{"action":{"type":"STRING"},"persona":{"type":"STRING"}},"required":["action"]}""", ToolHandlerBinding.APP_TOOL_REGISTRY, "None"),
        entry("toggle_girlfriend_mode", ToolDomain.APP_CONTROL, "Turn Girlfriend Companion Mode ON or OFF.", listOf("girlfriend_mode", "gf_mode"), listOf("enabled"), """{"type":"OBJECT","properties":{"enabled":{"type":"BOOLEAN"}},"required":["enabled"]}""", ToolHandlerBinding.APP_TOOL_REGISTRY, "None"),
        entry("manage_gf_name", ToolDomain.APP_CONTROL, "Get, set, or reset the Girlfriend Mode companion name.", listOf("gf_name", "girlfriend_name"), listOf("action"), """{"type":"OBJECT","properties":{"action":{"type":"STRING"},"name":{"type":"STRING"}},"required":["action"]}""", ToolHandlerBinding.APP_TOOL_REGISTRY, "None"),

        // --- Mood & Persona ---
        entry("set_mood", ToolDomain.MOOD_PERSONA, "Switch or reset Venom AI's active conversational mood.", listOf("change_mood"), emptyList(), """{"type":"OBJECT","properties":{"mood":{"type":"STRING"},"action":{"type":"STRING"}}}""", ToolHandlerBinding.VIEW_MODEL_ROUTED, "None", compact = true),
        entry("get_mood", ToolDomain.MOOD_PERSONA, "Check Venom AI's currently active mood.", listOf("current_mood"), emptyList(), handler = ToolHandlerBinding.VIEW_MODEL_ROUTED, compact = true),

        // --- Phone Guardian & Exact Location ---
        entry("get_exact_location", ToolDomain.PHONE_GUARDIAN, "Get real GPS location with village/city/state and Maps link.", listOf("current_location", "my_location"), emptyList(), handler = ToolHandlerBinding.DEVICE_TOOLS_EXECUTOR, perm = "ACCESS_FINE_LOCATION", compact = true),
        entry("deep_phone_scan", ToolDomain.PHONE_GUARDIAN, "Run real deep storage/junk/duplicate/APK phone health scan.", listOf("phone_scan", "junk_scan"), emptyList(), """{"type":"OBJECT","properties":{"action":{"type":"STRING"}}}""", ToolHandlerBinding.DEVICE_TOOLS_EXECUTOR, perm = "All Files Access (optional)", compact = true),
        entry("find_manage_file", ToolDomain.PHONE_GUARDIAN, "Search, open, or delete exact files in phone storage safely.", listOf("find_file", "manage_file"), listOf("action"), """{"type":"OBJECT","properties":{"action":{"type":"STRING"},"query":{"type":"STRING"},"path":{"type":"STRING"},"confirm":{"type":"BOOLEAN"}},"required":["action"]}""", ToolHandlerBinding.DEVICE_TOOLS_EXECUTOR, perm = "All Files Access (optional)", compact = true),
        entry("game_mode_vision", ToolDomain.PHONE_GUARDIAN, "Start, stop, or check Smart Game Coach live screen vision.", listOf("game_coach", "game_vision"), listOf("action"), """{"type":"OBJECT","properties":{"action":{"type":"STRING"}},"required":["action"]}""", ToolHandlerBinding.DEVICE_TOOLS_EXECUTOR, perm = "MediaProjection", compact = true),

        // --- Task Queue ---
        entry("task_queue_gateway", ToolDomain.TASK_QUEUE, "Queue, list, cancel, or inspect safe background read-only task chains.", listOf("task_queue", "queue_tasks"), listOf("action"), """{"type":"OBJECT","properties":{"action":{"type":"STRING"},"steps_json":{"type":"STRING"}},"required":["action"]}""", ToolHandlerBinding.DEVICE_TOOLS_EXECUTOR, "None", compact = true),

        // --- Venom Keyboard ---
        entry("venom_keyboard_status", ToolDomain.KEYBOARD, "Check whether Venom Keyboard IME is enabled and active.", listOf("keyboard_status"), emptyList(), handler = ToolHandlerBinding.VIEW_MODEL_ROUTED, compact = true),
        entry("venom_keyboard_read_current_input", ToolDomain.KEYBOARD, "Read current text inside the active focused input box.", listOf("keyboard_read_input"), emptyList(), handler = ToolHandlerBinding.VIEW_MODEL_ROUTED, compact = true),
        entry("venom_keyboard_live_type", ToolDomain.KEYBOARD, "Type text live into the active focused input field via Venom Keyboard.", listOf("keyboard_type", "live_type"), listOf("text"), """{"type":"OBJECT","properties":{"text":{"type":"STRING"}},"required":["text"]}""", ToolHandlerBinding.VIEW_MODEL_ROUTED, "Venom Keyboard IME", compact = true),
        entry("venom_keyboard_translate_type", ToolDomain.KEYBOARD, "Translate and type text into the active input box.", listOf("keyboard_translate"), listOf("text", "target_language"), """{"type":"OBJECT","properties":{"text":{"type":"STRING"},"target_language":{"type":"STRING"}},"required":["text","target_language"]}""", ToolHandlerBinding.VIEW_MODEL_ROUTED, "Venom Keyboard IME", compact = true),
        entry("venom_keyboard_ai_edit", ToolDomain.KEYBOARD, "Rewrite/polish/fix grammar in the active input box via Venom Keyboard.", listOf("keyboard_ai_edit"), listOf("instruction"), """{"type":"OBJECT","properties":{"instruction":{"type":"STRING"}},"required":["instruction"]}""", ToolHandlerBinding.VIEW_MODEL_ROUTED, "Venom Keyboard IME", compact = true),
        entry("venom_keyboard_undo", ToolDomain.KEYBOARD, "Undo the last Venom Keyboard AI edit or live-type insertion.", listOf("keyboard_undo"), emptyList(), handler = ToolHandlerBinding.VIEW_MODEL_ROUTED, perm = "Venom Keyboard IME", compact = true),

        // --- Smart Gateways ---
        entry("hardware_control_gateway", ToolDomain.GATEWAY, "Extended hardware toggles (airplane panel, hotspot panel, NFC, auto-sync, vibration).", listOf("hardware_gateway"), listOf("action"), """{"type":"OBJECT","properties":{"action":{"type":"STRING"},"value":{"type":"STRING"}},"required":["action"]}""", ToolHandlerBinding.VENOM_TOOL_REGISTRY, "Gateway-dependent"),
        entry("communication_sos_gateway", ToolDomain.GATEWAY, "SOS alert, emergency SMS/location share, quick contact actions.", listOf("sos_gateway", "emergency_sos"), listOf("action"), """{"type":"OBJECT","properties":{"action":{"type":"STRING"},"recipient":{"type":"STRING"},"message":{"type":"STRING"}},"required":["action"]}""", ToolHandlerBinding.VENOM_TOOL_REGISTRY, "SEND_SMS / ACCESS_FINE_LOCATION"),
        entry("productivity_media_gateway", ToolDomain.GATEWAY, "Notes, expenses, habits, timers, alarms, media playback, QR/OCR.", listOf("productivity_gateway", "media_gateway"), listOf("action"), """{"type":"OBJECT","properties":{"action":{"type":"STRING"},"query":{"type":"STRING"},"value":{"type":"STRING"}},"required":["action"]}""", ToolHandlerBinding.VENOM_TOOL_REGISTRY, "Camera / Calendar (per action)"),
        entry("weather_travel_gateway", ToolDomain.GATEWAY, "Weather forecast, nearby places, parking spot, travel/navigation helpers.", listOf("weather_gateway", "travel_gateway"), listOf("action"), """{"type":"OBJECT","properties":{"action":{"type":"STRING"},"city":{"type":"STRING"},"query":{"type":"STRING"}},"required":["action"]}""", ToolHandlerBinding.VENOM_TOOL_REGISTRY, "ACCESS_FINE_LOCATION / Internet"),
        entry("task_agent_gateway", ToolDomain.GATEWAY, "Timed multi-step command chains (run_command_chain), voice_wakeup, coding agent tasks.", listOf("command_chain", "run_command_chain", "coding_agent"), listOf("action"), """{"type":"OBJECT","properties":{"action":{"type":"STRING"},"prompt":{"type":"STRING"},"delay_seconds":{"type":"INTEGER"},"steps_json":{"type":"STRING"}},"required":["action"]}""", ToolHandlerBinding.VENOM_TOOL_REGISTRY, "Gateway-dependent", compact = true),
        entry("hidden_terminal_gateway", ToolDomain.GATEWAY, "On-demand file manager and lightweight shell inside /storage/emulated/0.", listOf("file_terminal", "shell_gateway"), listOf("action"), """{"type":"OBJECT","properties":{"action":{"type":"STRING"},"path":{"type":"STRING"},"command":{"type":"STRING"},"confirmed":{"type":"BOOLEAN"}},"required":["action"]}""", ToolHandlerBinding.VENOM_TOOL_REGISTRY, "All Files Access"),
        entry("image_generate", ToolDomain.GATEWAY, "Generate images via selected provider (ChatGPT, Gemini, Custom App, or API).", listOf("generate_image", "make_image"), listOf("action"), """{"type":"OBJECT","properties":{"action":{"type":"STRING"},"prompt":{"type":"STRING"}},"required":["action"]}""", ToolHandlerBinding.VENOM_TOOL_REGISTRY, "Provider-dependent"),

        // --- Master Admin ---
        entry("admin_system_audit", ToolDomain.ADMIN, "Run full Master Admin system health audit and upgrade report.", listOf("system_audit"), emptyList(), handler = ToolHandlerBinding.ADMIN_HANDLER, perm = "VERIFIED_MASTER_ADMIN"),
        entry("admin_inspect_logs", ToolDomain.ADMIN, "Inspect redacted runtime error/WS/API logs (Master Admin only).", listOf("inspect_logs"), emptyList(), """{"type":"OBJECT","properties":{"filter":{"type":"STRING"},"limit":{"type":"INTEGER"}}}""", ToolHandlerBinding.ADMIN_HANDLER, perm = "VERIFIED_MASTER_ADMIN"),
        entry("admin_feature_lab", ToolDomain.ADMIN, "Manage Admin Feature Lab, verbose logging, roadmap ideas, and plan preview.", listOf("feature_lab"), listOf("action"), """{"type":"OBJECT","properties":{"action":{"type":"STRING"},"value":{"type":"STRING"}},"required":["action"]}""", ToolHandlerBinding.ADMIN_HANDLER, perm = "VERIFIED_MASTER_ADMIN"),
        entry("admin_user_plan_inspector", ToolDomain.ADMIN, "Inspect live RTDB user/plan/license analytics (Master Admin only).", listOf("plan_inspector", "rtdb_stats"), emptyList(), handler = ToolHandlerBinding.ADMIN_HANDLER, perm = "VERIFIED_MASTER_ADMIN"),
        entry("admin_export_diagnostics", ToolDomain.ADMIN, "Export redacted diagnostic JSON snapshot (Master Admin only).", listOf("export_diagnostics"), emptyList(), handler = ToolHandlerBinding.ADMIN_HANDLER, perm = "VERIFIED_MASTER_ADMIN"),

        // --- Compact Dynamic Meta-Router ---
        DynamicToolEntry(
            name = DYNAMIC_GATEWAY_TOOL_NAME,
            domain = ToolDomain.INTERNAL_META,
            description = "Search and execute any Venom AI tool not listed directly in the compact Live tool set (supports action='search' or action='run').",
            aliases = listOf("tool_router", "find_tool"),
            requiredArgs = listOf("action"),
            paramsSchemaJson = """{"type":"OBJECT","properties":{"action":{"type":"STRING"},"query":{"type":"STRING"},"tool_name":{"type":"STRING"},"args_json":{"type":"STRING"}},"required":["action"]}""",
            handlerBinding = ToolHandlerBinding.DYNAMIC_GATEWAY,
            requiresPermission = "Target-tool-dependent",
            rtdbPolicyKey = DYNAMIC_GATEWAY_TOOL_NAME,
            isCompactLive = true,
            isInternalOrMeta = true
        )
    )

    private val byCanonical: Map<String, DynamicToolEntry> = entries.associateBy { it.name.lowercase() }
    private val byAlias: Map<String, DynamicToolEntry> = run {
        val map = LinkedHashMap<String, DynamicToolEntry>()
        for (toolEntry in entries) {
            for (alias in toolEntry.aliases) {
                map[alias.trim().lowercase()] = toolEntry
            }
        }
        map
    }

    fun realTools(): List<DynamicToolEntry> = entries.filter { !it.isInternalOrMeta }

    fun compactLiveToolNames(): Set<String> = entries.filter { it.isCompactLive }.map { it.name }.toSet()

    fun resolveCanonical(nameOrAlias: String?): DynamicToolEntry? {
        val norm = nameOrAlias?.trim()?.lowercase().orEmpty()
        if (norm.isEmpty()) return null
        return byCanonical[norm] ?: byAlias[norm]
    }

    fun isValidSchemaJson(raw: String): Boolean {
        if (raw.isBlank()) return false
        return runCatching {
            schemaJson.parseToJsonElement(raw)
            true
        }.getOrDefault(false)
    }

    /**
     * Scores and returns matching real tools for `dynamic_tool_gateway(action='search')`.
     */
    fun search(query: String?, limit: Int = 8): List<DynamicToolEntry> {
        val clean = query?.trim()?.lowercase().orEmpty()
        val pool = realTools()
        if (clean.isEmpty()) return pool.take(limit.coerceIn(1, 20))

        val tokens = clean.split(Regex("""[\s,_\-/]+""")).filter { it.length >= 2 }
        return pool.mapNotNull { e ->
            val nameLow = e.name.lowercase()
            val descLow = e.description.lowercase()
            val domainLow = e.domain.label.lowercase()
            val aliasesLow = e.aliases.map { it.lowercase() }
            var score = 0
            when {
                nameLow == clean -> score += 100
                aliasesLow.any { it == clean } -> score += 90
                nameLow.contains(clean) -> score += 60
                aliasesLow.any { it.contains(clean) } -> score += 50
                domainLow.contains(clean) -> score += 35
                descLow.contains(clean) -> score += 25
            }
            for (tok in tokens) {
                if (nameLow.contains(tok)) score += 18
                if (aliasesLow.any { it.contains(tok) }) score += 15
                if (domainLow.contains(tok)) score += 10
                if (descLow.contains(tok)) score += 8
            }
            if (score > 0) e to score else null
        }
            .sortedByDescending { it.second }
            .take(limit.coerceIn(1, 20))
            .map { it.first }
    }

    fun formatSearchResponseJson(query: String?, matches: List<DynamicToolEntry>): String =
        buildJsonObject {
            put("status", if (matches.isNotEmpty()) "verified" else "not_supported")
            put("query", query.orEmpty())
            put("total_catalog_tools", realTools().size)
            put("matches", buildJsonArray {
                matches.forEach { m ->
                    add(buildJsonObject {
                        put("name", m.name)
                        put("domain", m.domain.label)
                        put("description", m.description)
                        put("required_args", buildJsonArray { m.requiredArgs.forEach { add(kotlinx.serialization.json.JsonPrimitive(it)) } })
                        put("requires_permission", m.requiresPermission)
                        put("params_schema", m.paramsSchemaJson)
                    })
                }
            })
        }.toString()

    private fun entry(
        name: String,
        domain: ToolDomain,
        description: String,
        aliases: List<String> = emptyList(),
        requiredArgs: List<String> = emptyList(),
        schema: String = """{"type":"OBJECT","properties":{}}""",
        handler: ToolHandlerBinding,
        perm: String = "None",
        compact: Boolean = false
    ) = DynamicToolEntry(
        name = name,
        domain = domain,
        description = description,
        aliases = aliases,
        requiredArgs = requiredArgs,
        paramsSchemaJson = schema,
        handlerBinding = handler,
        requiresPermission = perm,
        rtdbPolicyKey = name,
        isCompactLive = compact,
        isInternalOrMeta = false
    )
}
