package com.venomai.free.data.tools

import com.venomai.free.data.model.PlanTier
import com.venomai.free.data.remote.AdminRealtimePolicyEvaluator
import com.venomai.free.data.remote.OptionBControlGfPolicy
import com.venomai.free.data.remote.OptionBRuntimePolicyCache
import com.venomai.free.data.remote.PolicyAccessDecision
import com.venomai.free.data.remote.RtdbPublicSnapshot

/**
 * Single canonical policy gate for EVERY tool execution path in Venom AI:
 * - Live/Chat batch orchestrator (toolPolicyGate)
 * - Legacy control_girlfriend_mode / toggle_girlfriend_mode calls
 * - Offline wake commands (WAKE_OFFLINE)
 * - Morning daily briefing & timed/task-agent steps
 * - Background Wake-Word service (WakeWordForegroundService.onToolCalls)
 */
object ToolPolicyManager {

    const val LEGACY_GF_TOOL = "control_girlfriend_mode"

    fun checkToolAccess(
        toolName: String,
        effectiveTier: PlanTier,
        snapshot: RtdbPublicSnapshot,
        isOwnerBypass: Boolean
    ): PolicyAccessDecision {
        return if (toolName == LEGACY_GF_TOOL) {
            OptionBControlGfPolicy.evaluate(
                effectiveTier = effectiveTier,
                snapshot = snapshot,
                isOwnerBypass = isOwnerBypass
            )
        } else {
            AdminRealtimePolicyEvaluator.evaluateToolAccess(
                toolName = toolName,
                effectiveTier = effectiveTier,
                snapshot = snapshot,
                isOwnerBypass = isOwnerBypass
            )
        }
    }

    fun checkToolAccessFromCache(
        toolName: String,
        overrideTier: PlanTier? = null,
        overrideOwnerBypass: Boolean? = null
    ): PolicyAccessDecision {
        val snapshot = OptionBRuntimePolicyCache.latestSnapshot
        val tier = overrideTier ?: OptionBRuntimePolicyCache.latestEffectiveTier
        val ownerBypass = overrideOwnerBypass ?: OptionBRuntimePolicyCache.latestIsOwnerBypass
        return checkToolAccess(
            toolName = toolName,
            effectiveTier = tier,
            snapshot = snapshot,
            isOwnerBypass = ownerBypass
        )
    }

    fun gateToolOrNull(
        toolName: String,
        effectiveTier: PlanTier,
        snapshot: RtdbPublicSnapshot,
        isOwnerBypass: Boolean
    ): String? {
        val decision = checkToolAccess(
            toolName = toolName,
            effectiveTier = effectiveTier,
            snapshot = snapshot,
            isOwnerBypass = isOwnerBypass
        )
        return if (decision.allowed) null else decision.reason
    }
}
