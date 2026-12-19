package com.venomai.free.data.remote

import com.venomai.free.data.model.PlanTier
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class OptionBAdminSyncTest {

    @Test
    fun controlGirlfriendModeBlockedWhenToggleDisabled() {
        val snap = RtdbPublicSnapshot(
            toolControls = mapOf(
                "toggle_girlfriend_mode" to RemoteToolControl(
                    enabled = false,
                    minTier = "FREE",
                    notice = "GF tool paused by admin"
                )
            )
        )
        val decision = OptionBControlGfPolicy.evaluate(
            effectiveTier = PlanTier.MAX,
            snapshot = snap,
            isOwnerBypass = true
        )
        assertFalse(decision.allowed)
        assertEquals("GF tool paused by admin", decision.reason)
    }

    @Test
    fun controlGirlfriendModeBlockedWhenLegacyKeyDisabled() {
        val snap = RtdbPublicSnapshot(
            toolControls = mapOf(
                "control_girlfriend_mode" to RemoteToolControl(
                    enabled = false,
                    minTier = "PRO",
                    notice = "Legacy GF tool disabled"
                )
            )
        )
        val decision = OptionBControlGfPolicy.evaluate(
            effectiveTier = PlanTier.PRO,
            snapshot = snap,
            isOwnerBypass = false
        )
        assertFalse(decision.allowed)
        assertEquals("Legacy GF tool disabled", decision.reason)
    }

    @Test
    fun urgentTickerRespectsAudienceAndBlankSuppression() {
        val freeTicker = RemoteUrgentTicker(
            enabled = true,
            text = "Upgrade offer!",
            audience = "free",
            updatedAtMs = 100L
        )
        assertTrue(OptionBUrgentTickerEvaluator.shouldShow(freeTicker, PlanTier.FREE, 0L))
        assertFalse(OptionBUrgentTickerEvaluator.shouldShow(freeTicker, PlanTier.PRO, 0L))
        assertFalse(OptionBUrgentTickerEvaluator.shouldShow(freeTicker, PlanTier.FREE, 100L))

        val paidTicker = freeTicker.copy(audience = "paid")
        assertFalse(OptionBUrgentTickerEvaluator.shouldShow(paidTicker, PlanTier.FREE, 0L))
        assertTrue(OptionBUrgentTickerEvaluator.shouldShow(paidTicker, PlanTier.MAX, 0L))

        val blankTicker = freeTicker.copy(text = "   ", audience = "all")
        assertFalse(OptionBUrgentTickerEvaluator.shouldShow(blankTicker, PlanTier.FREE, 0L))
    }

    @Test
    fun mapperParsesSafeDefaultsAndOptionBNodes() {
        val emptySnap = RtdbPayloadMapper.parsePublicRootMap(emptyMap<String, Any>())
        assertTrue(emptySnap.companions.venomMoodEnabled)
        assertTrue(emptySnap.studios.paidOrbLockEnforced)
        assertTrue(emptySnap.automationMedia.taskAgentEnabled)
        assertFalse(emptySnap.monetization.flashSaleEnabled)
        assertEquals("all", emptySnap.urgentTicker.audience)

        val populated = mapOf(
            "urgent_ticker" to mapOf(
                "enabled" to true,
                "text" to "Flash alert",
                "audience" to "paid",
                "severity" to "warning"
            ),
            "companions" to mapOf(
                "girlfriendGlobalEnabled" to false,
                "girlfriendAllowedVoices" to listOf("Aoede", "Sulafat"),
                "girlfriendSystemPrompt" to "Stay sweet",
                "venomMoodEnabled" to false,
                "venomGlobalRulesText" to "Always be brief",
                "telegramBotEnabled" to false
            ),
            "monetization" to mapOf(
                "flashSaleEnabled" to true,
                "flashSaleDiscountPercent" to 40,
                "flashSaleLabel" to "FEST40"
            )
        )
        val snap = RtdbPayloadMapper.parsePublicRootMap(populated)
        assertEquals("paid", snap.urgentTicker.audience)
        assertFalse(snap.companions.girlfriendGlobalEnabled)
        assertEquals(listOf("Aoede", "Sulafat"), snap.companions.girlfriendAllowedVoices)
        assertEquals("Always be brief", snap.companions.venomGlobalRulesText)
        assertFalse(snap.companions.telegramBotEnabled)
        assertTrue(snap.monetization.flashSaleEnabled)
        assertEquals(40, snap.monetization.flashSaleDiscountPercent)
    }

    @Test
    fun runtimePolicyCacheBlocksDisabledToolForWakeWordAndScheduler() {
        val snap = RtdbPublicSnapshot(
            toolControls = mapOf(
                "set_torch" to RemoteToolControl(
                    enabled = false,
                    minTier = "FREE",
                    notice = "Torch disabled by admin"
                ),
                "morning_daily_briefing" to RemoteToolControl(
                    enabled = false,
                    minTier = "FREE",
                    notice = "Briefing paused by admin"
                )
            )
        )
        OptionBRuntimePolicyCache.update(snap, PlanTier.MAX, isOwnerBypass = true)
        val torch = OptionBRuntimePolicyCache.evaluateTool("set_torch")
        assertFalse(torch.allowed)
        assertEquals("Torch disabled by admin", torch.reason)

        val briefing = OptionBRuntimePolicyCache.evaluateTool("morning_daily_briefing")
        assertFalse(briefing.allowed)
        assertEquals("Briefing paused by admin", briefing.reason)

        // Reset clean
        OptionBRuntimePolicyCache.update(RtdbPublicSnapshot(), PlanTier.FREE, isOwnerBypass = false)
    }
}
