package com.venomai.free.data.remote

import com.venomai.free.data.model.PlanTier

data class PolicyAccessDecision(
    val allowed: Boolean,
    val reason: String = "",
    val requiresUpgrade: Boolean = false
)

object AdminRealtimePolicyEvaluator {
    private fun tierRank(raw: String): Int = when (raw.trim().uppercase()) {
        "MAX" -> 2
        "PRO" -> 1
        else -> 0
    }

    private fun planTierRank(tier: PlanTier): Int = when (tier) {
        PlanTier.MAX -> 2
        PlanTier.PRO -> 1
        PlanTier.FREE -> 0
    }

    private fun resolveToolControl(
        toolName: String,
        toolControls: Map<String, RemoteToolControl>
    ): RemoteToolControl? {
        if (toolControls.isEmpty()) return null
        toolControls[toolName]?.let { return it }

        val normalized = toolName.trim().lowercase()
        toolControls.entries.firstOrNull {
            it.key.trim().lowercase() == normalized
        }?.value?.let { return it }

        val aliases = when (normalized) {
            "set_dnd" -> listOf("do_not_disturb", "set_dnd_mode", "dnd", "dnd_mode", "toggle_dnd")
            "get_dnd_status" -> listOf("do_not_disturb", "dnd", "dnd_status")
            "set_wifi" -> listOf("wifi", "toggle_wifi")
            "set_bluetooth" -> listOf("bluetooth", "toggle_bluetooth")
            "set_torch" -> listOf("torch", "flashlight", "toggle_torch")
            "set_brightness" -> listOf("brightness")
            "set_volume" -> listOf("volume")
            else -> emptyList()
        }
        for (alias in aliases) {
            toolControls.entries.firstOrNull {
                it.key.trim().lowercase() == alias
            }?.value?.let { return it }
        }

        // Global wildcard kill-switch ("*" or "all")
        toolControls["*"]?.let { if (!it.enabled) return it }
        toolControls["all"]?.let { if (!it.enabled) return it }
        return null
    }

    fun evaluateToolAccess(
        toolName: String,
        effectiveTier: PlanTier,
        snapshot: RtdbPublicSnapshot,
        isOwnerBypass: Boolean
    ): PolicyAccessDecision {
        val ctrl = resolveToolControl(toolName, snapshot.toolControls)
        // Explicit Admin Panel OFF toggle ALWAYS enforces in real time for EVERYONE (including Owner/Admin testing).
        if (ctrl != null && !ctrl.enabled) {
            val msg = ctrl.notice.ifBlank {
                "BLOCKED BY ADMIN: '$toolName' tool abhi admin ne disable kar diya hai. " +
                    "User ko pyaar se aur saaf-saaf batao ki ye tool admin ne abhi OFF rakha hai, isliye aap ise abhi run nahi kar sakti."
            }
            return PolicyAccessDecision(allowed = false, reason = msg)
        }

        if (isOwnerBypass) return PolicyAccessDecision(allowed = true)

        val safeCore = snapshot.safeCoreMode
        if (safeCore.enabled) {
            val allowedList = safeCore.allowedCoreTools
            if (allowedList.isEmpty() || toolName !in allowedList) {
                val msg = safeCore.reason.ifBlank {
                    "Safe Core Mode is active: $toolName is temporarily paused by owner."
                }
                return PolicyAccessDecision(allowed = false, reason = msg)
            }
        }

        if (ctrl == null) return PolicyAccessDecision(allowed = true)
        val requiredRank = tierRank(ctrl.minTier)
        if (planTierRank(effectiveTier) < requiredRank) {
            val msg = ctrl.notice.ifBlank {
                "$toolName requires ${ctrl.minTier.uppercase()} plan. Activate your license key in Plans & License."
            }
            return PolicyAccessDecision(allowed = false, reason = msg, requiresUpgrade = true)
        }
        return PolicyAccessDecision(allowed = true)
    }

    fun evaluateSectionAccess(
        sectionName: String,
        effectiveTier: PlanTier,
        snapshot: RtdbPublicSnapshot,
        isOwnerBypass: Boolean
    ): PolicyAccessDecision {
        val ctrl = snapshot.sectionControls[sectionName] ?: return PolicyAccessDecision(allowed = true)
        if (!ctrl.enabled) {
            val msg = ctrl.notice.ifBlank {
                "$sectionName abhi admin ne disable/hide kar diya hai."
            }
            return PolicyAccessDecision(allowed = false, reason = msg)
        }
        if (isOwnerBypass) return PolicyAccessDecision(allowed = true)
        val requiredRank = tierRank(ctrl.minTier)
        if (planTierRank(effectiveTier) < requiredRank) {
            val msg = ctrl.notice.ifBlank {
                "$sectionName requires ${ctrl.minTier.uppercase()} plan."
            }
            return PolicyAccessDecision(allowed = false, reason = msg, requiresUpgrade = true)
        }
        return PolicyAccessDecision(allowed = true)
    }
}
