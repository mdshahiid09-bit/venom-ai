package com.venomai.free.data.model

import com.venomai.free.data.remote.RemoteFeatureFlags
import com.venomai.free.data.remote.RemoteFreePlanPolicy

/**
 * Single Source of Truth for FREE / PRO / MAX plan entitlements and limits.
 *
 * BYOK Policy: ALL plans (FREE, PRO, MAX) require the user's OWN Gemini API key.
 * - FREE: Admin-customizable (default 1 hour/day voice chat, 5/day live vision sessions, 8 Free Orbs, Default Clay UI).
 * - PRO (1 Month / 30 Days): Unlimited voice + Unlimited vision + ALL tools + 30 Orbs + 12 Full-App UI Themes.
 * - MAX (1 Year / 365 Days): All PRO benefits + ALL upcoming new Venom AI features included.
 */
data class PlanEntitlements(
    val effectivePlan: PlanTier,
    val isEvaluation: Boolean,
    val requiresUserOwnApiKey: Boolean = true,
    val dailyVoiceSecondsLimit: Int, // -1 = Unlimited
    val defaultValidityDays: Int,    // 0 = Free, 30 = Pro (1 Month), 365 = Max (1 Year)
    val allToolsAllowed: Boolean,
    val maxContextTurns: Int,
    val maxMemories: Int,
    val maxToolsPerTurn: Int,
    val maxCustomInstructionChars: Int,
    val allowedModelIds: Set<String>,
    val allowedVoiceIds: Set<String>,
    val allowedOrbIds: Set<String>,
    val allowedUiDesignIds: Set<String> = setOf(UiDesignTheme.DEFAULT.id),
    val dailyVisionSessionsLimit: Int = -1, // -1 = Unlimited; 5 = Free daily vision quota
    val customInstructionsAllowed: Boolean,
    val girlfriendModeAllowed: Boolean,
    val dailyGirlfriendSecondsLimit: Int = -1, // -1 = Unlimited within plan; >= 0 = Free limited daily quota
    val ownerVoiceIdAllowed: Boolean = false,
    val futureFeaturesIncluded: Boolean,
    val buildStudioWebsiteBuilderAllowed: Boolean = false,
    val buildStudioAndroidZipBuilderAllowed: Boolean = false,
    val buildStudioBackupRestoreAllowed: Boolean = false,
    val isAdminUnlimited: Boolean = false,
    val freeLockMessage: String = DEFAULT_LOCK_MESSAGE
) {
    val blockedTools: Set<String>
        get() = if (allToolsAllowed) emptySet() else ALL_LOCKED_TOOLS

    val buildStudioBuildersUnlocked: Boolean
        get() = buildStudioWebsiteBuilderAllowed && buildStudioAndroidZipBuilderAllowed

    fun isModelAllowed(modelId: String): Boolean {
        val clean = VenomPresets.normalizeCustomModelId(modelId)
        if (clean.isBlank()) return false
        if (clean in allowedModelIds) return true
        // Allow user-entered custom Live model IDs not in the paid-only built-in preset list
        return clean !in PlanEntitlementEngine.BUILT_IN_PRESET_MODELS && VenomPresets.isValidCustomModelId(clean)
    }

    fun isVoiceAllowed(voiceId: String): Boolean =
        allowedVoiceIds.any { it.equals(voiceId.trim(), ignoreCase = true) }

    fun isOrbAllowed(orbId: String): Boolean =
        allowedOrbIds.any { it.equals(orbId.trim(), ignoreCase = true) }

    fun isUiDesignAllowed(themeId: String): Boolean =
        allowedUiDesignIds.any { it.equals(themeId.trim(), ignoreCase = true) }

    fun isDailyVisionExceeded(visionSessionsToday: Int): Boolean {
        return dailyVisionSessionsLimit >= 0 && visionSessionsToday >= dailyVisionSessionsLimit
    }

    fun isDailyVoiceTimeExceeded(secondsUsedToday: Int): Boolean {
        return dailyVoiceSecondsLimit >= 0 && secondsUsedToday >= dailyVoiceSecondsLimit
    }

    fun remainingDailyVoiceSeconds(secondsUsedToday: Int): Int? {
        return if (dailyVoiceSecondsLimit < 0) null else (dailyVoiceSecondsLimit - secondsUsedToday).coerceAtLeast(0)
    }

    fun isDailyGirlfriendTimeExceeded(gfSecondsUsedToday: Int): Boolean {
        return dailyGirlfriendSecondsLimit >= 0 && gfSecondsUsedToday >= dailyGirlfriendSecondsLimit
    }

    fun remainingDailyGirlfriendSeconds(gfSecondsUsedToday: Int): Int? {
        return if (dailyGirlfriendSecondsLimit < 0) null else (dailyGirlfriendSecondsLimit - gfSecondsUsedToday).coerceAtLeast(0)
    }

    companion object {
        const val DEFAULT_FREE_VOICE_SECONDS = 3600 // 1 hour per day
        const val DEFAULT_FREE_VISION_SESSIONS = 5  // 5 live camera vision sessions/day on Free
        const val PRO_VALIDITY_DAYS = 30            // 1 Month
        const val MAX_VALIDITY_DAYS = 365           // 1 Year
        const val DEFAULT_LOCK_MESSAGE =
            "Pehle license key activate karo — tools aur advanced features unlock karne ke liye Plans & License mein apni key daalein."

        val ALL_LOCKED_TOOLS = setOf(
            // Core device & memory tools (23)
            "set_torch",
            "get_time",
            "get_battery",
            "open_app",
            "set_volume",
            "play_youtube",
            "send_whatsapp_message",
            "remember",
            "forget",
            "list_memories",
            "set_wifi",
            "get_wifi_status",
            "set_bluetooth",
            "get_bluetooth_status",
            "set_brightness",
            "get_brightness",
            "set_dnd",
            "get_dnd_status",
            "search_contact",
            "call_contact",
            "get_recent_notifications",
            "manage_favorite_contacts",
            "run_website",
            "youtube_automation_gateway",
            // Phase 1 utility & system tools (11)
            "screenshot_capture_tool",
            "battery_saver_mode_tool",
            "dark_mode_tool",
            "mute_on_off_tool",
            "lock_screen_tool",
            "reading_mode_tool",
            "vibrate_mode_tool",
            "ultra_battery_saver_mode_tool",
            "lock_orientation_mode_tool",
            "web_search_tool",
            "set_ui_design_tool",
            // Smart Gateway & automation tools (10)
            "read_screen_tool",
            "screen_action_tool",
            "hardware_control_gateway",
            "communication_sos_gateway",
            "productivity_media_gateway",
            "weather_travel_gateway",
            "task_agent_gateway",
            "hidden_terminal_gateway",
            "image_generate",
            "whatsapp_automation_gateway",
            // Premium overlay mutation tools (3) — Screen Vision Edge Glow tools are 100% FREE on all plans
            "set_overlay_style",
            "update_overlay_setting",
            "preview_overlay_style",
            // Tool #93: Exact Current Location Finder (PRO/MAX/Admin only)
            "get_exact_location"
        )
    }
}

object PlanEntitlementEngine {

    private val FREE_MODELS = setOf(
        "gemini-3.8-live",
        "gemini-live-1",
        "gemini-live-duplex-1"
    )
    private val ALL_MODELS = FREE_MODELS + setOf(
        "gemini-4-live",
        "gemini-3.8-live-extended-thinking"
    )
    val BUILT_IN_PRESET_MODELS: Set<String> = ALL_MODELS

    private val FREE_VOICES = setOf(VoiceCatalog.DEFAULT_VOICE_ID, VoiceCatalog.DEFAULT_GIRLFRIEND_VOICE_ID)
    private val ALL_VOICES = VoiceCatalog.allVoices.map { it.id }.toSet()

    private val FREE_ORBS = OrbStyle.freeOrbs.map { it.id }.toSet()
    private val ALL_ORBS = OrbStyle.entries.map { it.id }.toSet()

    private val FREE_UI_DESIGNS = setOf(UiDesignTheme.DEFAULT.id)
    private val ALL_UI_DESIGNS = UiDesignTheme.entries.map { it.id }.toSet()

    fun resolve(
        licenseState: CustomerLicenseState,
        freePolicy: RemoteFreePlanPolicy = RemoteFreePlanPolicy(),
        featureFlags: RemoteFeatureFlags = RemoteFeatureFlags(),
        isVerifiedAdmin: Boolean = false
    ): PlanEntitlements {
        val effectiveTier = if (licenseState.hasActivePaidOrEvalAccess()) {
            licenseState.planTier
        } else {
            PlanTier.FREE
        }
        if (isVerifiedAdmin || licenseState.isAdminLicense()) {
            return PlanEntitlements(
                effectivePlan = PlanTier.MAX,
                isEvaluation = false,
                requiresUserOwnApiKey = true,
                dailyVoiceSecondsLimit = -1,
                defaultValidityDays = if (licenseState.expiresAtMs <= 0L) -1 else PlanEntitlements.MAX_VALIDITY_DAYS,
                allToolsAllowed = true,
                maxContextTurns = 100,
                maxMemories = 500,
                maxToolsPerTurn = 20,
                maxCustomInstructionChars = 10_000,
                allowedModelIds = ALL_MODELS,
                allowedVoiceIds = ALL_VOICES,
                allowedOrbIds = ALL_ORBS,
                allowedUiDesignIds = ALL_UI_DESIGNS,
                dailyVisionSessionsLimit = -1,
                customInstructionsAllowed = true,
                girlfriendModeAllowed = true,
                dailyGirlfriendSecondsLimit = -1,
                ownerVoiceIdAllowed = true,
                futureFeaturesIncluded = true,
                buildStudioWebsiteBuilderAllowed = true,
                buildStudioAndroidZipBuilderAllowed = true,
                buildStudioBackupRestoreAllowed = true,
                isAdminUnlimited = true
            )
        }
        val isEval = licenseState.isEvaluation && licenseState.status == LicenseStatus.EVALUATION

        if (isEval && licenseState.evaluationType == EvaluationType.RESTRICTED_TRIAL) {
            return PlanEntitlements(
                effectivePlan = effectiveTier,
                isEvaluation = true,
                requiresUserOwnApiKey = true,
                dailyVoiceSecondsLimit = 3600,
                defaultValidityDays = 7,
                allToolsAllowed = true,
                maxContextTurns = 12,
                maxMemories = 25,
                maxToolsPerTurn = 3,
                maxCustomInstructionChars = 600,
                allowedModelIds = ALL_MODELS,
                allowedVoiceIds = ALL_VOICES,
                allowedOrbIds = ALL_ORBS,
                allowedUiDesignIds = ALL_UI_DESIGNS,
                dailyVisionSessionsLimit = -1,
                customInstructionsAllowed = true,
                girlfriendModeAllowed = (effectiveTier == PlanTier.MAX) && featureFlags.girlfriendModeEnabled,
                ownerVoiceIdAllowed = true,
                futureFeaturesIncluded = false,
                buildStudioWebsiteBuilderAllowed = false,
                buildStudioAndroidZipBuilderAllowed = false,
                buildStudioBackupRestoreAllowed = false
            )
        }

        return when (effectiveTier) {
            PlanTier.FREE -> {
                val safeMinutes = freePolicy.dailyVoiceMinutes.coerceIn(1, 1440)
                val safeGfMinutes = freePolicy.freeGirlfriendDailyMinutes.coerceIn(1, 1440)
                val toolsUnlocked = freePolicy.allowToolsOnFree
                val featuresUnlocked = freePolicy.allowPremiumFeaturesOnFree
                val gfUnlockedOnFree = featureFlags.girlfriendModeEnabled && freePolicy.allowGirlfriendModeOnFree
                PlanEntitlements(
                    effectivePlan = PlanTier.FREE,
                    isEvaluation = false,
                    requiresUserOwnApiKey = true,
                    dailyVoiceSecondsLimit = safeMinutes * 60,
                    defaultValidityDays = 0,
                    allToolsAllowed = toolsUnlocked,
                    maxContextTurns = if (featuresUnlocked) 25 else 8,
                    maxMemories = if (toolsUnlocked) 50 else 0,
                    maxToolsPerTurn = if (toolsUnlocked) 4 else 0,
                    maxCustomInstructionChars = if (featuresUnlocked) 2500 else 0,
                    allowedModelIds = if (featuresUnlocked) ALL_MODELS else FREE_MODELS,
                    allowedVoiceIds = if (featuresUnlocked) ALL_VOICES else FREE_VOICES,
                    allowedOrbIds = if (featuresUnlocked) ALL_ORBS else FREE_ORBS,
                    allowedUiDesignIds = if (featuresUnlocked) ALL_UI_DESIGNS else FREE_UI_DESIGNS,
                    dailyVisionSessionsLimit = if (featuresUnlocked) -1 else PlanEntitlements.DEFAULT_FREE_VISION_SESSIONS,
                    customInstructionsAllowed = featuresUnlocked,
                    girlfriendModeAllowed = gfUnlockedOnFree,
                    dailyGirlfriendSecondsLimit = if (gfUnlockedOnFree) safeGfMinutes * 60 else 0,
                    ownerVoiceIdAllowed = true,
                    futureFeaturesIncluded = false,
                    buildStudioWebsiteBuilderAllowed = false,
                    buildStudioAndroidZipBuilderAllowed = false,
                    buildStudioBackupRestoreAllowed = false,
                    freeLockMessage = freePolicy.lockMessage.ifBlank { PlanEntitlements.DEFAULT_LOCK_MESSAGE }
                )
            }
            PlanTier.PRO -> PlanEntitlements(
                effectivePlan = PlanTier.PRO,
                isEvaluation = isEval,
                requiresUserOwnApiKey = true,
                dailyVoiceSecondsLimit = -1, // Unlimited voice for 1 Month (₹99)
                defaultValidityDays = PlanEntitlements.PRO_VALIDITY_DAYS,
                allToolsAllowed = true,
                maxContextTurns = 40,
                maxMemories = 150,
                maxToolsPerTurn = 20,
                maxCustomInstructionChars = 2500,
                allowedModelIds = ALL_MODELS,
                allowedVoiceIds = ALL_VOICES,
                allowedOrbIds = ALL_ORBS,
                allowedUiDesignIds = ALL_UI_DESIGNS,
                dailyVisionSessionsLimit = -1,
                customInstructionsAllowed = true,
                girlfriendModeAllowed = featureFlags.girlfriendModeEnabled,
                ownerVoiceIdAllowed = true,
                futureFeaturesIncluded = true,
                buildStudioWebsiteBuilderAllowed = true,
                buildStudioAndroidZipBuilderAllowed = true,
                buildStudioBackupRestoreAllowed = true
            )
            PlanTier.MAX -> PlanEntitlements(
                effectivePlan = PlanTier.MAX,
                isEvaluation = isEval,
                requiresUserOwnApiKey = true,
                dailyVoiceSecondsLimit = -1, // Unlimited voice for 1 Year (₹499) + all future features
                defaultValidityDays = PlanEntitlements.MAX_VALIDITY_DAYS,
                allToolsAllowed = true,
                maxContextTurns = 40,
                maxMemories = 150,
                maxToolsPerTurn = 20,
                maxCustomInstructionChars = 2500,
                allowedModelIds = ALL_MODELS,
                allowedVoiceIds = ALL_VOICES,
                allowedOrbIds = ALL_ORBS,
                allowedUiDesignIds = ALL_UI_DESIGNS,
                dailyVisionSessionsLimit = -1,
                customInstructionsAllowed = true,
                girlfriendModeAllowed = featureFlags.girlfriendModeEnabled,
                ownerVoiceIdAllowed = true,
                futureFeaturesIncluded = true,
                buildStudioWebsiteBuilderAllowed = true,
                buildStudioAndroidZipBuilderAllowed = true,
                buildStudioBackupRestoreAllowed = true
            )
        }
    }

    fun sanitizeModelForPlan(requestedModelId: String, entitlements: PlanEntitlements): String {
        return if (entitlements.isModelAllowed(requestedModelId)) {
            requestedModelId
        } else {
            "gemini-3.8-live"
        }
    }

    fun sanitizeVoiceForPlan(requestedVoiceId: String, entitlements: PlanEntitlements): String {
        return if (entitlements.isVoiceAllowed(requestedVoiceId)) {
            requestedVoiceId
        } else {
            VoiceCatalog.DEFAULT_VOICE_ID
        }
    }

    fun sanitizeOrbForPlan(requestedOrbId: String, entitlements: PlanEntitlements): String {
        return if (entitlements.isOrbAllowed(requestedOrbId)) {
            requestedOrbId
        } else {
            OrbStyle.DEFAULT.id
        }
    }

    fun sanitizeUiDesignForPlan(requestedThemeId: String, entitlements: PlanEntitlements): String {
        return if (entitlements.isUiDesignAllowed(requestedThemeId)) {
            requestedThemeId
        } else {
            UiDesignTheme.DEFAULT.id
        }
    }

    fun formatMinutesShort(minutes: Int): String {
        val safe = minutes.coerceAtLeast(1)
        val hrs = safe / 60
        val rem = safe % 60
        return when {
            hrs > 0 && rem > 0 -> "${hrs}h ${rem}m"
            hrs > 0 -> "${hrs}h"
            else -> "${rem}m"
        }
    }

    fun formatSecondsShort(seconds: Int): String {
        val safe = seconds.coerceAtLeast(0)
        val hrs = safe / 3600
        val mins = (safe % 3600) / 60
        val secs = safe % 60
        return if (hrs > 0) {
            String.format(java.util.Locale.US, "%dh %02dm %02ds", hrs, mins, secs)
        } else {
            String.format(java.util.Locale.US, "%02d:%02d", mins, secs)
        }
    }
}
