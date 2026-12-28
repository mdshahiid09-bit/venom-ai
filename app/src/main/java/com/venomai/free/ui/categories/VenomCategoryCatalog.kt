package com.venomai.free.ui.categories

/**
 * Pure-JVM 9-Category Hub registry for Venom AI Command Modules & Settings.
 *
 * Pure UI grouping catalog ONLY: zero tool handlers, routes, SharedPrefs keys,
 * or Firebase RTDB contracts are changed. Every existing section maps to
 * EXACTLY ONE category with zero duplicates.
 */
enum class VenomCategory(
    val id: String,
    val title: String,
    val subtitle: String,
    val displayOrder: Int
) {
    AI_BRAIN_PERSONA(
        id = "ai_brain_persona",
        title = "AI Brain & Persona",
        subtitle = "Personas, moods, rules, instructions, memory & language",
        displayOrder = 1
    ),
    LIVE_VOICE_AUDIO(
        id = "live_voice_audio",
        title = "Live Voice & Audio",
        subtitle = "Gemini Live voices, speed models, barge-in & telemetry",
        displayOrder = 2
    ),
    SCREEN_VISION_DISPLAY(
        id = "screen_vision_display",
        title = "Screen Vision & Display",
        subtitle = "Screen vision glow, orb styles, UI themes & haptics",
        displayOrder = 3
    ),
    AUTOMATION_TRIGGERS(
        id = "automation_triggers",
        title = "Automation & Triggers",
        subtitle = "Event triggers, daily brief, accessibility & media hooks",
        displayOrder = 4
    ),
    COMMS_SOCIAL_BOTS(
        id = "comms_social_bots",
        title = "Comms & Social Bots",
        subtitle = "WhatsApp, Telegram, YouTube bots & favorite contacts",
        displayOrder = 5
    ),
    SECURITY_PRIVACY(
        id = "security_privacy",
        title = "Security & Privacy",
        subtitle = "AppLock, Voice ID, Face Lock, scam shield & permissions",
        displayOrder = 6
    ),
    POWER_LABS_STUDIOS(
        id = "power_labs_studios",
        title = "Power Labs & Studios",
        subtitle = "Venom Lab tools, keyboard & image generation studio",
        displayOrder = 7
    ),
    HISTORY_DATA_BACKUP(
        id = "history_data_backup",
        title = "History, Data & Backup",
        subtitle = "Chat history, live transcript archive & JSON backup",
        displayOrder = 8
    ),
    SYSTEM_KEYS_PLANS(
        id = "system_keys_plans",
        title = "System, Keys & Plans",
        subtitle = "Plans, API keys, battery, thermal guard & updates",
        displayOrder = 9
    )
}

data class VenomCategoryItemSpec(
    val id: String,
    val title: String,
    val category: VenomCategory
)

object VenomCategoryCatalog {

    val items: List<VenomCategoryItemSpec> = listOf(
        // 1. AI Brain & Persona
        VenomCategoryItemSpec("persona_studio", "Persona Studio", VenomCategory.AI_BRAIN_PERSONA),
        VenomCategoryItemSpec("mode_and_voices", "Mode & Voices", VenomCategory.AI_BRAIN_PERSONA),
        VenomCategoryItemSpec("venom_mood", "Venom Mood", VenomCategory.AI_BRAIN_PERSONA),
        VenomCategoryItemSpec("venom_rules", "Venom Rules", VenomCategory.AI_BRAIN_PERSONA),
        VenomCategoryItemSpec("custom_instructions", "Custom Instructions", VenomCategory.AI_BRAIN_PERSONA),
        VenomCategoryItemSpec("girlfriend_mode", "Girlfriend Mode", VenomCategory.AI_BRAIN_PERSONA),
        VenomCategoryItemSpec("secret_settings", "Secret Settings", VenomCategory.AI_BRAIN_PERSONA),
        VenomCategoryItemSpec("identity_language", "Identity & Language", VenomCategory.AI_BRAIN_PERSONA),
        VenomCategoryItemSpec("advance_venom_brain", "Advance Venom Brain", VenomCategory.AI_BRAIN_PERSONA),
        VenomCategoryItemSpec("memories", "Memories", VenomCategory.AI_BRAIN_PERSONA),
        VenomCategoryItemSpec("personal_information", "Personal Information", VenomCategory.AI_BRAIN_PERSONA),

        // 2. Live Voice & Audio
        VenomCategoryItemSpec("voice_studio", "Voice Studio", VenomCategory.LIVE_VOICE_AUDIO),
        VenomCategoryItemSpec("elevenlabs_studio", "ElevenLabs Studio", VenomCategory.LIVE_VOICE_AUDIO),
        VenomCategoryItemSpec("live_models_speed", "Live Models & Speed Engine", VenomCategory.LIVE_VOICE_AUDIO),
        VenomCategoryItemSpec("interrupt_barge_in", "Interrupt & Barge-In", VenomCategory.LIVE_VOICE_AUDIO),
        VenomCategoryItemSpec("voice_accent_loudspeaker", "Voice, Accent & Loudspeaker", VenomCategory.LIVE_VOICE_AUDIO),
        VenomCategoryItemSpec("voice_overlay", "Voice Overlay", VenomCategory.LIVE_VOICE_AUDIO),
        VenomCategoryItemSpec("live_audio_telemetry", "Live Audio Telemetry", VenomCategory.LIVE_VOICE_AUDIO),
        VenomCategoryItemSpec("transcript_chat_models", "Transcript Chat Models", VenomCategory.LIVE_VOICE_AUDIO),
        VenomCategoryItemSpec("chat_image_vision_ai", "Chat Image Vision AI", VenomCategory.LIVE_VOICE_AUDIO),

        // 3. Screen Vision & Display
        VenomCategoryItemSpec("screen_vision_control", "Screen Vision Control", VenomCategory.SCREEN_VISION_DISPLAY),
        VenomCategoryItemSpec("screen_vision_glow_studio", "Screen Vision Glow Studio", VenomCategory.SCREEN_VISION_DISPLAY),
        VenomCategoryItemSpec("customization_orbs", "Customization", VenomCategory.SCREEN_VISION_DISPLAY),
        VenomCategoryItemSpec("ui_ux_design_studio", "UI/UX Design Studio", VenomCategory.SCREEN_VISION_DISPLAY),
        VenomCategoryItemSpec("cinematic_experience", "Cinematic Experience", VenomCategory.SCREEN_VISION_DISPLAY),
        VenomCategoryItemSpec("haptic_feedback", "Haptic Feedback", VenomCategory.SCREEN_VISION_DISPLAY),

        // 4. Automation & Triggers
        VenomCategoryItemSpec("event_triggers", "Event Triggers", VenomCategory.AUTOMATION_TRIGGERS),
        VenomCategoryItemSpec("productivity_daily_brief", "Productivity & Daily Brief", VenomCategory.AUTOMATION_TRIGGERS),
        VenomCategoryItemSpec("accessibility_automation", "Accessibility Automation", VenomCategory.AUTOMATION_TRIGGERS),
        VenomCategoryItemSpec("notification_access", "Notification Access", VenomCategory.AUTOMATION_TRIGGERS),
        VenomCategoryItemSpec("app_install_uninstall", "App Install & Uninstall", VenomCategory.AUTOMATION_TRIGGERS),
        VenomCategoryItemSpec("music_youtube", "Music & YouTube", VenomCategory.AUTOMATION_TRIGGERS),

        // 5. Comms & Social Bots
        VenomCategoryItemSpec("whatsapp_automation", "WhatsApp Automation", VenomCategory.COMMS_SOCIAL_BOTS),
        VenomCategoryItemSpec("telegram_automation", "Telegram Automation", VenomCategory.COMMS_SOCIAL_BOTS),
        VenomCategoryItemSpec("youtube_automation", "YouTube Automation", VenomCategory.COMMS_SOCIAL_BOTS),
        VenomCategoryItemSpec("comms_social_studio", "Comms & Social Studio", VenomCategory.COMMS_SOCIAL_BOTS),
        VenomCategoryItemSpec("favorite_contacts", "Favorite Contacts", VenomCategory.COMMS_SOCIAL_BOTS),

        // 6. Security & Privacy
        VenomCategoryItemSpec("applock_privacy", "AppLock & Privacy", VenomCategory.SECURITY_PRIVACY),
        VenomCategoryItemSpec("owner_voice_id", "Owner Voice ID", VenomCategory.SECURITY_PRIVACY),
        VenomCategoryItemSpec("owner_face_lock", "Owner Face Lock", VenomCategory.SECURITY_PRIVACY),
        VenomCategoryItemSpec("caller_id_scam_shield", "Caller ID & Scam Shield", VenomCategory.SECURITY_PRIVACY),
        VenomCategoryItemSpec("permission_manager", "Permission Manager", VenomCategory.SECURITY_PRIVACY),

        // 7. Power Labs & Studios
        VenomCategoryItemSpec("venom_lab", "Venom Lab", VenomCategory.POWER_LABS_STUDIOS),
        VenomCategoryItemSpec("image_generate_studio", "Image Generate Studio", VenomCategory.POWER_LABS_STUDIOS),

        // 8. History, Data & Backup
        VenomCategoryItemSpec("chat_history_local", "Chat History (Local)", VenomCategory.HISTORY_DATA_BACKUP),
        VenomCategoryItemSpec("live_transcript_archive", "Live Transcript Archive", VenomCategory.HISTORY_DATA_BACKUP),
        VenomCategoryItemSpec("backup_restore", "Backup & Restore", VenomCategory.HISTORY_DATA_BACKUP),

        // 9. System, Keys & Plans
        VenomCategoryItemSpec("plans_license", "Plans & License", VenomCategory.SYSTEM_KEYS_PLANS),
        VenomCategoryItemSpec("gemini_api_key_vault", "Gemini API Key Vault", VenomCategory.SYSTEM_KEYS_PLANS),
        VenomCategoryItemSpec("ultra_battery_saver", "Ultra Battery Saver", VenomCategory.SYSTEM_KEYS_PLANS),
        VenomCategoryItemSpec("thermal_cooling_guard", "Thermal & Cooling Guard", VenomCategory.SYSTEM_KEYS_PLANS),
        VenomCategoryItemSpec("logs_diagnostics", "Logs & Diagnostics", VenomCategory.SYSTEM_KEYS_PLANS),
        VenomCategoryItemSpec("software_update", "Software Update", VenomCategory.SYSTEM_KEYS_PLANS),
        VenomCategoryItemSpec("about_venom_ai", "About Venom AI", VenomCategory.SYSTEM_KEYS_PLANS)
    )

    private val byId: Map<String, VenomCategory> = items.associate { it.id to it.category }

    fun orderedCategories(): List<VenomCategory> =
        VenomCategory.entries.sortedBy { it.displayOrder }

    fun itemsIn(category: VenomCategory): List<VenomCategoryItemSpec> =
        items.filter { it.category == category }

    fun countFor(category: VenomCategory): Int = itemsIn(category).size

    fun categoryForId(itemId: String): VenomCategory? = byId[itemId.trim().lowercase()]

    /**
     * Permanent auto-placement classifier for future Venom AI sections.
     */
    fun classifyFutureSection(sectionTitleOrKey: String): VenomCategory {
        val text = sectionTitleOrKey.lowercase()
        return when {
            containsAny(text, "lock", "security", "privacy", "biometric", "face", "guard", "scam", "permission", "anti-theft") ->
                VenomCategory.SECURITY_PRIVACY
            containsAny(text, "whatsapp", "telegram", "social", "contact", "email", "sms", "call") ->
                VenomCategory.COMMS_SOCIAL_BOTS
            containsAny(text, "voice", "audio", "mic", "barge", "accent", "speaker", "telemetry", "transcript model") ->
                VenomCategory.LIVE_VOICE_AUDIO
            containsAny(text, "vision", "glow", "orb", "theme", "ui/ux", "display", "haptic", "cinematic") ->
                VenomCategory.SCREEN_VISION_DISPLAY
            containsAny(text, "trigger", "routine", "macro", "automation", "accessibility", "schedule", "brief", "music") ->
                VenomCategory.AUTOMATION_TRIGGERS
            containsAny(text, "backup", "restore", "archive", "history", "export", "import") ->
                VenomCategory.HISTORY_DATA_BACKUP
            containsAny(text, "lab", "studio", "keyboard", "image gen", "coding", "experimental") ->
                VenomCategory.POWER_LABS_STUDIOS
            containsAny(text, "plan", "license", "api key", "battery", "thermal", "update", "diagnostic", "about", "billing") ->
                VenomCategory.SYSTEM_KEYS_PLANS
            else -> VenomCategory.AI_BRAIN_PERSONA
        }
    }

    private fun containsAny(haystack: String, vararg keywords: String): Boolean =
        keywords.any { haystack.contains(it) }
}
