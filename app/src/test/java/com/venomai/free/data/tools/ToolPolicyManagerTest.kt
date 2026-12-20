package com.venomai.free.data.tools

import com.venomai.free.data.model.PlanTier
import com.venomai.free.data.remote.OptionBRuntimePolicyCache
import com.venomai.free.data.remote.RemoteSafeCoreMode
import com.venomai.free.data.remote.RemoteToolControl
import com.venomai.free.data.remote.RtdbPublicSnapshot
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ToolPolicyManagerTest {

    @After
    fun resetCache() {
        OptionBRuntimePolicyCache.update(RtdbPublicSnapshot(), PlanTier.FREE, isOwnerBypass = false)
    }

    @Test
    fun explicitDisabledToolBlocksEvenOwnerAcrossPaths() {
        val snap = RtdbPublicSnapshot(
            toolControls = mapOf(
                "set_torch" to RemoteToolControl(enabled = false, notice = "Torch disabled by admin"),
                "toggle_girlfriend_mode" to RemoteToolControl(enabled = false, notice = "GF disabled")
            )
        )

        val direct = ToolPolicyManager.checkToolAccess("set_torch", PlanTier.MAX, snap, isOwnerBypass = true)
        assertFalse(direct.allowed)
        assertEquals("Torch disabled by admin", direct.reason)

        assertNotNull(ToolPolicyManager.gateToolOrNull("set_torch", PlanTier.MAX, snap, isOwnerBypass = true))

        val gfLegacy = ToolPolicyManager.checkToolAccess(
            ToolPolicyManager.LEGACY_GF_TOOL,
            PlanTier.MAX,
            snap,
            isOwnerBypass = true
        )
        assertFalse(gfLegacy.allowed)
        assertEquals("GF disabled", gfLegacy.reason)

        OptionBRuntimePolicyCache.update(snap, PlanTier.MAX, isOwnerBypass = true)
        val cached = ToolPolicyManager.checkToolAccessFromCache("set_torch")
        assertFalse(cached.allowed)
        assertEquals("Torch disabled by admin", cached.reason)
    }

    @Test
    fun dndDisabledViaAliasOrCaseInsensitiveKeyOrWildcardBlocksExecution() {
        val aliasSnap = RtdbPublicSnapshot(
            toolControls = mapOf(
                "do_not_disturb" to RemoteToolControl(enabled = false, notice = "DND off by admin")
            )
        )
        val aliasDecision = ToolPolicyManager.checkToolAccess("set_dnd", PlanTier.MAX, aliasSnap, isOwnerBypass = true)
        assertFalse(aliasDecision.allowed)
        assertEquals("DND off by admin", aliasDecision.reason)

        val caseSnap = RtdbPublicSnapshot(
            toolControls = mapOf(
                " SET_DND " to RemoteToolControl(enabled = false, notice = "DND case blocked")
            )
        )
        val caseDecision = ToolPolicyManager.checkToolAccess("set_dnd", PlanTier.FREE, caseSnap, isOwnerBypass = false)
        assertFalse(caseDecision.allowed)
        assertEquals("DND case blocked", caseDecision.reason)

        val wildcardSnap = RtdbPublicSnapshot(
            toolControls = mapOf(
                "*" to RemoteToolControl(enabled = false, notice = "All tools disabled")
            )
        )
        val wildcardDecision = ToolPolicyManager.checkToolAccess("set_dnd", PlanTier.MAX, wildcardSnap, isOwnerBypass = true)
        assertFalse(wildcardDecision.allowed)
        assertEquals("All tools disabled", wildcardDecision.reason)
    }

    @Test
    fun safeCoreModeBlocksNonCoreToolsForNonOwner() {
        val snap = RtdbPublicSnapshot(
            safeCoreMode = RemoteSafeCoreMode(
                enabled = true,
                reason = "Emergency Safe Core",
                allowedCoreTools = listOf("get_time")
            )
        )

        val blocked = ToolPolicyManager.checkToolAccess("set_torch", PlanTier.MAX, snap, isOwnerBypass = false)
        assertFalse(blocked.allowed)
        assertEquals("Emergency Safe Core", blocked.reason)

        val allowedCore = ToolPolicyManager.checkToolAccess("get_time", PlanTier.FREE, snap, isOwnerBypass = false)
        assertTrue(allowedCore.allowed)

        val ownerAllowed = ToolPolicyManager.checkToolAccess("set_torch", PlanTier.MAX, snap, isOwnerBypass = true)
        assertTrue(ownerAllowed.allowed)
    }

    @Test
    fun missingToolControlDefaultsCleanlyToAllowed() {
        val snap = RtdbPublicSnapshot(toolControls = emptyMap())
        val decision = ToolPolicyManager.checkToolAccess("some_unlisted_tool", PlanTier.FREE, snap, isOwnerBypass = false)
        assertTrue(decision.allowed)
        assertNull(ToolPolicyManager.gateToolOrNull("some_unlisted_tool", PlanTier.FREE, snap, isOwnerBypass = false))
    }

    @Test
    fun minTierEnforcedForNonOwner() {
        val snap = RtdbPublicSnapshot(
            toolControls = mapOf(
                "morning_daily_briefing" to RemoteToolControl(enabled = true, minTier = "PRO")
            )
        )
        val freeDecision = ToolPolicyManager.checkToolAccess("morning_daily_briefing", PlanTier.FREE, snap, isOwnerBypass = false)
        assertFalse(freeDecision.allowed)
        assertTrue(freeDecision.requiresUpgrade)

        val proDecision = ToolPolicyManager.checkToolAccess("morning_daily_briefing", PlanTier.PRO, snap, isOwnerBypass = false)
        assertTrue(proDecision.allowed)
    }
}
