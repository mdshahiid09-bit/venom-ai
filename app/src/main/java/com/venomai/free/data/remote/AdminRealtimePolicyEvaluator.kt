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

    fun evaluateToolAccess(
        toolName: String,
        effectiveTier: PlanTier,
        snapshot: RtdbPublicSnapshot,
        isOwnerBypass: Boolean
    ): PolicyAccessDecision {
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

        val ctrl = snapshot.toolControls[toolName] ?: return PolicyAccessDecision(allowed = true)
        if (!ctrl.enabled) {
            val msg = ctrl.notice.ifBlank {
                "$toolName is currently disabled by owner configuration."
            }
            return PolicyAccessDecision(allowed = false, reason = msg)
        }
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
        if (isOwnerBypass) return PolicyAccessDecision(allowed = true)
        val ctrl = snapshot.sectionControls[sectionName] ?: return PolicyAccessDecision(allowed = true)
        if (!ctrl.enabled) {
            val msg = ctrl.notice.ifBlank {
                "$sectionName is currently hidden by owner configuration."
            }
            return PolicyAccessDecision(allowed = false, reason = msg)
        }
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
