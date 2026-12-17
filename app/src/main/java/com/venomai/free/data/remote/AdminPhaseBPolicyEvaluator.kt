package com.venomai.free.data.remote

import com.venomai.free.data.model.PlanTier

data class GreetingTemplateVariables(
    val userName: String = "",
    val planName: String = "FREE",
    val daysLeft: Int = 0,
    val newVersion: String = "",
    val priceInr: String = ""
)

data class ModelGovernanceDecision(
    val effectiveModelId: String,
    val wasOverridden: Boolean = false,
    val reason: String = ""
)

/**
 * Pure, unit-tested Phase B evaluator for Admin-driven Voice Greetings,
 * Global Live System Prompt Append, API Model Governance, Daily Image Quotas,
 * and Dynamic Runtime Policies.
 */
object AdminPhaseBPolicyEvaluator {

    const val DEFAULT_GOOGLE_AI_STUDIO_URL: String = "https://aistudio.google.com/apikey"

    fun renderGreetingTemplate(
        template: String,
        vars: GreetingTemplateVariables
    ): String {
        val clean = template.trim()
        if (clean.isEmpty()) return ""
        val safeUser = vars.userName.trim().ifBlank { "Dost" }
        val safePlan = vars.planName.trim().ifBlank { "FREE" }
        val safeDays = vars.daysLeft.coerceAtLeast(0).toString()
        val safeVersion = vars.newVersion.trim()
        val safePrice = vars.priceInr.trim()

        return clean
            .replace("{user_name}", safeUser, ignoreCase = true)
            .replace("{plan_name}", safePlan, ignoreCase = true)
            .replace("{days_left}", safeDays, ignoreCase = true)
            .replace("{new_version}", safeVersion, ignoreCase = true)
            .replace("{price_inr}", safePrice, ignoreCase = true)
    }

    /**
     * Builds the dynamic Admin System Prompt & Live Voice Greeting directive block
     * appended to both Gemini Live and Text Chat system instructions.
     */
    fun buildLiveVoiceDirectivesBlock(
        greetings: RemoteVoiceGreetingsConfig,
        vars: GreetingTemplateVariables,
        hasUpdateAvailable: Boolean = false,
        isFreeUnlicensed: Boolean = false,
        isPlanExpired: Boolean = false
    ): String {
        if (!greetings.enabled) return ""
        val lines = mutableListOf<String>()

        val globalAppend = renderGreetingTemplate(greetings.globalSystemPromptAppend, vars)
        if (globalAppend.isNotBlank()) {
            lines.add("Live Admin Global Directive: $globalAppend")
        }

        val festival = renderGreetingTemplate(greetings.festivalPrompt, vars)
        if (festival.isNotBlank()) {
            lines.add("Active Festival Greeting Note: $festival")
        }

        if (hasUpdateAvailable) {
            val upd = renderGreetingTemplate(greetings.updateAvailablePrompt, vars)
            if (upd.isNotBlank()) {
                lines.add("Update Available Voice Prompt: $upd")
            }
        }

        if (isPlanExpired) {
            val exp = renderGreetingTemplate(greetings.planExpiredPrompt, vars)
            if (exp.isNotBlank()) {
                lines.add("Plan Expired Voice Prompt: $exp")
            }
        } else if (isFreeUnlicensed) {
            val noLic = renderGreetingTemplate(greetings.noLicensePrompt, vars)
            if (noLic.isNotBlank()) {
                lines.add("Free / No License Voice Prompt: $noLic")
            }
        }

        if (lines.isEmpty()) return ""
        return buildString {
            append("[ADMIN_REALTIME_VOICE_AND_PROMPT_POLICY]\n")
            lines.forEach { append("- ").append(it).append("\n") }
        }.trim()
    }

    /**
     * Resolves the effective Gemini Live model ID against Admin `blockedModels`
     * and `allowedLiveModels` rules without breaking offline defaults.
     */
    fun resolveGovernedLiveModel(
        requestedModelId: String,
        fallbackDefaultModelId: String,
        governance: RemoteApiGovernanceConfig
    ): ModelGovernanceDecision {
        val req = requestedModelId.trim().ifBlank { fallbackDefaultModelId.trim() }
        val blockedSet = governance.blockedModels
            .map { it.trim().lowercase() }
            .filter { it.isNotEmpty() }
            .toSet()
        val allowedClean = governance.allowedLiveModels
            .map { it.trim() }
            .filter { it.isNotEmpty() }

        val isBlocked = req.lowercase() in blockedSet
        val violatesWhitelist = allowedClean.isNotEmpty() &&
            allowedClean.none { it.equals(req, ignoreCase = true) }

        if (!isBlocked && !violatesWhitelist) {
            return ModelGovernanceDecision(effectiveModelId = req, wasOverridden = false)
        }

        val firstSafeAllowed = allowedClean.firstOrNull { it.lowercase() !in blockedSet }
        val replacement = when {
            !firstSafeAllowed.isNullOrBlank() -> firstSafeAllowed
            fallbackDefaultModelId.trim().lowercase() !in blockedSet && fallbackDefaultModelId.isNotBlank() ->
                fallbackDefaultModelId.trim()
            else -> req
        }

        val reason = if (isBlocked) {
            "Model $req is blocked by Admin API Governance; switched to $replacement."
        } else {
            "Model $req is not in Admin allowedLiveModels; switched to $replacement."
        }

        return ModelGovernanceDecision(
            effectiveModelId = replacement,
            wasOverridden = !replacement.equals(req, ignoreCase = true),
            reason = reason
        )
    }

    fun resolveDailyImageQuota(
        tier: PlanTier,
        governance: RemoteApiGovernanceConfig
    ): Int = when (tier) {
        PlanTier.MAX -> governance.maxDailyImageQuota.coerceAtLeast(0)
        PlanTier.PRO -> governance.proDailyImageQuota.coerceAtLeast(0)
        PlanTier.FREE -> governance.freeDailyImageQuota.coerceAtLeast(0)
    }

    fun resolveGoogleAiStudioUrl(governance: RemoteApiGovernanceConfig): String {
        val candidate = governance.googleAiStudioUrl.trim()
        return if (isSafeHttpUrl(candidate)) candidate else DEFAULT_GOOGLE_AI_STUDIO_URL
    }

    fun resolveYoutubeTutorialUrl(governance: RemoteApiGovernanceConfig): String {
        val candidate = governance.youtubeTutorialUrl.trim()
        return if (isSafeHttpUrl(candidate)) candidate else ""
    }

    fun resolveEffectiveScreenVisionAllowed(
        userEnabled: Boolean,
        policy: RemoteRuntimePolicyConfig
    ): Boolean = userEnabled && policy.screenVisionEnabledGlobally

    fun resolveEffectiveWakeWordAllowed(
        userEnabled: Boolean,
        policy: RemoteRuntimePolicyConfig
    ): Boolean = userEnabled && policy.wakeWordEnabledGlobally

    private fun isSafeHttpUrl(url: String): Boolean {
        val lower = url.lowercase()
        return lower.startsWith("https://") || lower.startsWith("http://")
    }
}
