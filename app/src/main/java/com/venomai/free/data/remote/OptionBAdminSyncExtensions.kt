package com.venomai.free.data.remote

import com.venomai.free.data.model.PlanTier
import kotlinx.serialization.Serializable

@Serializable
data class RemoteCompanionsConfig(
    val girlfriendGlobalEnabled: Boolean = true,
    val girlfriendAllowedVoices: List<String> = emptyList(),
    val girlfriendSystemPrompt: String = "",
    val venomMoodEnabled: Boolean = true,
    val venomGlobalRulesText: String = "",
    val telegramBotEnabled: Boolean = true,
    val updatedAtMs: Long = 0L
)

@Serializable
data class RemoteStudiosConfig(
    val unlockedFreeOrbs: List<String> = emptyList(),
    val paidOrbLockEnforced: Boolean = true,
    val uiDesignStudioEnabled: Boolean = true,
    val fourSideNeonGlowMinTier: String = "FREE",
    val identityLanguageLock: Boolean = false,
    val customInstructionsMinTier: String = "FREE",
    val imageGenFreeDaily: Int = 5,
    val imageGenProDaily: Int = 50,
    val imageGenMaxDaily: Int = 200,
    val updatedAtMs: Long = 0L
)

@Serializable
data class RemoteAutomationMediaConfig(
    val eventTriggersEnabled: Boolean = true,
    val maxTriggersPerUser: Int = 10,
    val taskAgentEnabled: Boolean = true,
    val maxTaskSteps: Int = 12,
    val productivityMonitorEnabled: Boolean = true,
    val appInstallMonitorEnabled: Boolean = true,
    val commsSocialStudioEnabled: Boolean = true,
    val musicYoutubeControlsEnabled: Boolean = true,
    val favoriteContactsEnabled: Boolean = true,
    val maxFavoriteContactsFree: Int = 5,
    val maxFavoriteContactsPaid: Int = 50,
    val updatedAtMs: Long = 0L
)

@Serializable
data class RemoteMonetizationConfig(
    val flashSaleEnabled: Boolean = false,
    val flashSaleDiscountPercent: Int = 0,
    val flashSaleEndsAtMs: Long = 0L,
    val flashSaleLabel: String = "",
    val referralEnabled: Boolean = false,
    val referralBonusDays: Int = 0,
    val referralDiscountPercent: Int = 0,
    val updatedAtMs: Long = 0L
)

/**
 * Pure audience + dismissal evaluator for public/urgent_ticker.
 */
object OptionBUrgentTickerEvaluator {
    fun shouldShow(
        ticker: RemoteUrgentTicker,
        effectivePlan: PlanTier,
        dismissedUpdatedAtMs: Long
    ): Boolean {
        if (!ticker.enabled) return false
        if (ticker.text.isBlank()) return false
        if (ticker.updatedAtMs > 0L && dismissedUpdatedAtMs == ticker.updatedAtMs) return false
        val audience = ticker.audience.trim().lowercase().ifBlank { "all" }
        return when (audience) {
            "all" -> true
            "free" -> effectivePlan == PlanTier.FREE
            "paid" -> effectivePlan != PlanTier.FREE
            else -> true
        }
    }
}

/**
 * Enforces AdminRealtimePolicyEvaluator on legacy `control_girlfriend_mode` calls
 * checking both `toggle_girlfriend_mode` and `control_girlfriend_mode` keys.
 */
object OptionBControlGfPolicy {
    fun evaluate(
        effectiveTier: PlanTier,
        snapshot: RtdbPublicSnapshot,
        isOwnerBypass: Boolean
    ): PolicyAccessDecision {
        val toggleDecision = AdminRealtimePolicyEvaluator.evaluateToolAccess(
            toolName = "toggle_girlfriend_mode",
            effectiveTier = effectiveTier,
            snapshot = snapshot,
            isOwnerBypass = isOwnerBypass
        )
        if (!toggleDecision.allowed) return toggleDecision

        if (snapshot.toolControls.containsKey("control_girlfriend_mode")) {
            val legacyDecision = AdminRealtimePolicyEvaluator.evaluateToolAccess(
                toolName = "control_girlfriend_mode",
                effectiveTier = effectiveTier,
                snapshot = snapshot,
                isOwnerBypass = isOwnerBypass
            )
            if (!legacyDecision.allowed) return legacyDecision
        }

        if (!snapshot.featureFlags.girlfriendModeEnabled || !snapshot.companions.girlfriendGlobalEnabled) {
            return PolicyAccessDecision(
                allowed = false,
                reason = "BLOCKED BY ADMIN: Girlfriend Mode abhi admin ne disable kar diya hai."
            )
        }
        return PolicyAccessDecision(allowed = true)
    }
}

/**
 * Safely appends Admin Panel global rules and Girlfriend Mode prompt extras.
 */
object OptionBPromptExtras {
    fun appendRules(
        basePrompt: String,
        companions: RemoteCompanionsConfig,
        isGirlfriendMode: Boolean
    ): String {
        val sb = StringBuilder(basePrompt.trimEnd())
        if (companions.venomGlobalRulesText.isNotBlank()) {
            sb.append("\n\n[ADMIN GLOBAL RULES]\n")
            sb.append(companions.venomGlobalRulesText.trim())
        }
        if (isGirlfriendMode && companions.girlfriendSystemPrompt.isNotBlank()) {
            sb.append("\n\n[ADMIN GIRLFRIEND PERSONA APPEND]\n")
            sb.append(companions.girlfriendSystemPrompt.trim())
        }
        return sb.toString()
    }
}

/**
 * Thread-safe snapshot holder so background services (WakeWordForegroundService)
 * and direct tool executors (offline wake, morning briefing, task scheduler)
 * enforce Admin Panel tool_controls & safe_core_mode identically to live chat.
 */
object OptionBRuntimePolicyCache {
    @Volatile
    var latestSnapshot: RtdbPublicSnapshot = RtdbPublicSnapshot()

    @Volatile
    var latestEffectiveTier: PlanTier = PlanTier.FREE

    @Volatile
    var latestIsOwnerBypass: Boolean = false

    fun update(snapshot: RtdbPublicSnapshot, effectiveTier: PlanTier, isOwnerBypass: Boolean) {
        latestSnapshot = snapshot
        latestEffectiveTier = effectiveTier
        latestIsOwnerBypass = isOwnerBypass
    }

    fun evaluateTool(
        toolName: String,
        overrideTier: PlanTier? = null,
        overrideOwnerBypass: Boolean? = null
    ): PolicyAccessDecision {
        val snap = latestSnapshot
        val tier = overrideTier ?: latestEffectiveTier
        val ownerBypass = overrideOwnerBypass ?: latestIsOwnerBypass
        return if (toolName == "control_girlfriend_mode") {
            OptionBControlGfPolicy.evaluate(tier, snap, ownerBypass)
        } else {
            AdminRealtimePolicyEvaluator.evaluateToolAccess(toolName, tier, snap, ownerBypass)
        }
    }
}
