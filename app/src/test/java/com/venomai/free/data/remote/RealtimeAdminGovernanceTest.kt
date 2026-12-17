package com.venomai.free.data.remote

import com.venomai.free.data.model.PlanTier
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RealtimeAdminGovernanceTest {

    @Test
    fun parsesNewPublicGovernanceBranchesCleanly() {
        val raw = mapOf(
            "tool_controls" to mapOf(
                "generate_image" to mapOf("enabled" to true, "minTier" to "MAX", "notice" to "MAX only"),
                "play_youtube" to false
            ),
            "section_controls" to mapOf(
                "GirlfriendModeSection" to mapOf("enabled" to false, "notice" to "Temporarily hidden")
            ),
            "safe_core_mode" to mapOf(
                "enabled" to true,
                "reason" to "Emergency core lock",
                "allowedCoreTools" to listOf("get_time", "set_alarm"),
                "updatedAtMs" to 12345L
            ),
            "urgent_ticker" to mapOf(
                "enabled" to true,
                "text" to "Server maintenance at 11 PM IST",
                "severity" to "warning",
                "actionUrl" to "https://venom-ai-pro.web.app"
            )
        )

        val snap = RtdbPayloadMapper.parsePublicRootMap(raw, 99999L)
        assertEquals(2, snap.toolControls.size)
        assertEquals("MAX", snap.toolControls["generate_image"]?.minTier)
        assertFalse(snap.toolControls["play_youtube"]?.enabled ?: true)
        assertFalse(snap.sectionControls["GirlfriendModeSection"]?.enabled ?: true)
        assertTrue(snap.safeCoreMode.enabled)
        assertEquals(listOf("get_time", "set_alarm"), snap.safeCoreMode.allowedCoreTools)
        assertTrue(snap.urgentTicker.enabled)
        assertEquals("warning", snap.urgentTicker.severity)
    }

    @Test
    fun evaluatesSafeCoreModeToolLocksAndSectionLocks() {
        val snap = RtdbPublicSnapshot(
            toolControls = mapOf(
                "generate_image" to RemoteToolControl(enabled = true, minTier = "MAX"),
                "play_youtube" to RemoteToolControl(enabled = false, notice = "Paused")
            ),
            sectionControls = mapOf(
                "VoiceStudioSection" to RemoteSectionControl(enabled = true, minTier = "PRO")
            ),
            safeCoreMode = RemoteSafeCoreMode(
                enabled = true,
                reason = "Core only",
                allowedCoreTools = listOf("get_time")
            )
        )

        // Safe core mode blocks non-core tools for regular users, allows core tools & owner
        assertFalse(AdminRealtimePolicyEvaluator.evaluateToolAccess("generate_image", PlanTier.MAX, snap, false).allowed)
        assertTrue(AdminRealtimePolicyEvaluator.evaluateToolAccess("get_time", PlanTier.FREE, snap, false).allowed)
        assertTrue(AdminRealtimePolicyEvaluator.evaluateToolAccess("generate_image", PlanTier.FREE, snap, true).allowed)

        // Without safe core mode, per-tool & per-section locks enforce cleanly
        val normalSnap = snap.copy(safeCoreMode = RemoteSafeCoreMode(enabled = false))
        assertFalse(AdminRealtimePolicyEvaluator.evaluateToolAccess("play_youtube", PlanTier.MAX, normalSnap, false).allowed)
        // Explicit Admin OFF toggle MUST also block when Owner/Admin tests on own device
        assertFalse(AdminRealtimePolicyEvaluator.evaluateToolAccess("play_youtube", PlanTier.MAX, normalSnap, true).allowed)
        val tierLock = AdminRealtimePolicyEvaluator.evaluateToolAccess("generate_image", PlanTier.PRO, normalSnap, false)
        assertFalse(tierLock.allowed)
        assertTrue(tierLock.requiresUpgrade)
        assertTrue(AdminRealtimePolicyEvaluator.evaluateToolAccess("generate_image", PlanTier.MAX, normalSnap, false).allowed)

        assertFalse(AdminRealtimePolicyEvaluator.evaluateSectionAccess("VoiceStudioSection", PlanTier.FREE, normalSnap, false).allowed)
        assertTrue(AdminRealtimePolicyEvaluator.evaluateSectionAccess("VoiceStudioSection", PlanTier.PRO, normalSnap, false).allowed)
    }

    @Test
    fun parsesUserBanAndDirectPushGovernance() {
        val gov = RtdbPayloadMapper.parseUserGovernanceMap(
            "uid_42",
            mapOf(
                "banned" to true,
                "banReason" to "Terms violation",
                "directPushTitle" to "Bonus Unlocked",
                "directPushMessage" to "You got +3 days PRO!",
                "directPushId" to "push_1"
            )
        )
        assertTrue(gov.banned)
        assertEquals("Terms violation", gov.banReason)
        assertTrue(gov.activeNoticeSignature().startsWith("PUSH:push_1:"))
    }
}
