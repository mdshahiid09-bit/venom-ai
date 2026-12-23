package com.venomai.free.brain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class HumanVocalActingEngineTest {

    @Test
    fun personaProfiles_mapGirlfriendProAndNormalCorrectly() {
        assertEquals(
            HumanVocalActingEngine.PersonaVocalProfile.GIRLFRIEND_COMPANION,
            HumanVocalActingEngine.resolvePersonaProfile("Friendly", isGirlfriendMode = true)
        )
        assertEquals(
            HumanVocalActingEngine.PersonaVocalProfile.PRO_CODING_TECHNICAL,
            HumanVocalActingEngine.resolvePersonaProfile("Pro Coding Mentor", isGirlfriendMode = false)
        )
        assertEquals(
            HumanVocalActingEngine.PersonaVocalProfile.NORMAL_ASSISTANT,
            HumanVocalActingEngine.resolvePersonaProfile("Warm Assistant", isGirlfriendMode = false)
        )
    }

    @Test
    fun timeOfDayTone_resolvesAllFourWindowsAccurately() {
        assertEquals(HumanVocalActingEngine.TimeOfDayTone.LATE_NIGHT, HumanVocalActingEngine.resolveTimeOfDayTone(23))
        assertEquals(HumanVocalActingEngine.TimeOfDayTone.LATE_NIGHT, HumanVocalActingEngine.resolveTimeOfDayTone(2))
        assertEquals(HumanVocalActingEngine.TimeOfDayTone.EARLY_MORNING, HumanVocalActingEngine.resolveTimeOfDayTone(7))
        assertEquals(HumanVocalActingEngine.TimeOfDayTone.DAYTIME, HumanVocalActingEngine.resolveTimeOfDayTone(14))
        assertEquals(HumanVocalActingEngine.TimeOfDayTone.EVENING, HumanVocalActingEngine.resolveTimeOfDayTone(20))
    }

    @Test
    fun liveToneShift_detectsHinglishAndEnglishCommandsWithZeroFalseTriggers() {
        assertEquals(
            HumanVocalActingEngine.LiveToneShift.SWEET_SOFT,
            HumanVocalActingEngine.detectLiveToneShiftCommand("Thoda pyaar se bolo na")
        )
        assertEquals(
            HumanVocalActingEngine.LiveToneShift.FUNNY_PLAYFUL,
            HumanVocalActingEngine.detectLiveToneShiftCommand("Aaj thoda funny tone mein baat karo")
        )
        assertEquals(
            HumanVocalActingEngine.LiveToneShift.SERIOUS_FOCUSED,
            HumanVocalActingEngine.detectLiveToneShiftCommand("Ab serious ho jao")
        )
        assertEquals(
            HumanVocalActingEngine.LiveToneShift.ENERGETIC_UPBEAT,
            HumanVocalActingEngine.detectLiveToneShiftCommand("Thoda energetic bolo")
        )
        assertEquals(
            HumanVocalActingEngine.LiveToneShift.CALM_COMFORTING,
            HumanVocalActingEngine.detectLiveToneShiftCommand("Main bahut thak gaya hu calm bolo")
        )
        // Negative checks — normal tool & factual commands must NOT trigger tone shifts
        assertNull(HumanVocalActingEngine.detectLiveToneShiftCommand("Torch on karo"))
        assertNull(HumanVocalActingEngine.detectLiveToneShiftCommand("Meri exact location batao"))
        assertNull(HumanVocalActingEngine.detectLiveToneShiftCommand("Time kya hua hai"))
    }

    @Test
    fun promptSection_includesAntiNaatakRuleAndPersonaFlavor() {
        val gfPrompt = HumanVocalActingEngine.buildSystemPromptSection("Default", isGirlfriendMode = true, hourOfDay = 23)
        assertTrue(gfPrompt.contains("STRICT ANTI-NAATAK REALISM RULE"))
        assertTrue(gfPrompt.contains("Girlfriend / Companion"))
        assertTrue(gfPrompt.contains("Late Night Calm"))

        val proPrompt = HumanVocalActingEngine.buildSystemPromptSection("Pro Developer", isGirlfriendMode = false, hourOfDay = 13)
        assertTrue(proPrompt.contains("Pro / Coding / Technical"))
        assertTrue(proPrompt.contains("Lively Daytime"))
    }
}
