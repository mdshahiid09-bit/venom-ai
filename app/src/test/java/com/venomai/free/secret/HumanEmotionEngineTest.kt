package com.venomai.free.secret

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class HumanEmotionEngineTest {

    @Test
    fun detectMinorContext_flagsMinorKeywordsSafely() {
        assertTrue(HumanEmotionEngine.detectMinorContext("main 15 saal ka hoon"))
        assertTrue(HumanEmotionEngine.detectMinorContext("I am a minor student"))
        assertFalse(HumanEmotionEngine.detectMinorContext("aaj ka weather kaisa hai"))
    }

    @Test
    fun buildSessionPrompt_strictlyEnforcesMinorDowngradeAndPaidGate() {
        val intenseCfg = SecretGirlfriendConfig(
            enabled = true,
            customName = "Aanya",
            level = SecretGfLevel.INTENSE_18_PLUS,
            declaredAge = 24,
            confirm1AdultConsent = true,
            confirm2PolicyAck = true
        )
        assertEquals(
            "",
            HumanEmotionEngine.buildSessionPrompt(
                config = intenseCfg.copy(enabled = false),
                isProOrMaxPlan = true,
                sessionForcedFriendlyDueToMinor = false,
                mood = HumanMoodState.HAPPY
            )
        )
        val minorPrompt = HumanEmotionEngine.buildSessionPrompt(
            config = intenseCfg,
            isProOrMaxPlan = true,
            sessionForcedFriendlyDueToMinor = true,
            mood = HumanMoodState.CARING
        )
        assertTrue(minorPrompt.contains("FRIENDLY", ignoreCase = true))

        val freePrompt = HumanEmotionEngine.buildSessionPrompt(
            config = intenseCfg,
            isProOrMaxPlan = false,
            sessionForcedFriendlyDueToMinor = false,
            mood = HumanMoodState.PLAYFUL_NAKHRA
        )
        assertTrue(freePrompt.contains("ROMANTIC", ignoreCase = true))
    }
}
