package com.venomai.free.brain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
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
        assertNull(HumanVocalActingEngine.detectLiveToneShiftCommand("Torch on karo"))
        assertNull(HumanVocalActingEngine.detectLiveToneShiftCommand("Meri exact location batao"))
        assertNull(HumanVocalActingEngine.detectLiveToneShiftCommand("Time kya hua hai"))
    }

    @Test
    fun emotionalContextCue_detectsAllSixEmotionsAndIgnoresToolCommands() {
        assertEquals(
            HumanVocalActingEngine.EmotionalContextCue.HAPPINESS,
            HumanVocalActingEngine.detectEmotionalContextCue("Aaj main bahut khush hu")
        )
        assertEquals(
            HumanVocalActingEngine.EmotionalContextCue.SURPRISE,
            HumanVocalActingEngine.detectEmotionalContextCue("Pata hai aaj kya hua office mein")
        )
        assertEquals(
            HumanVocalActingEngine.EmotionalContextCue.SURPRISE,
            HumanVocalActingEngine.detectEmotionalContextCue("पता है आज क्या हुआ, मुझे एक बहुत बड़ा surprise मिला!")
        )
        assertEquals(
            HumanVocalActingEngine.EmotionalContextCue.SADNESS,
            HumanVocalActingEngine.detectEmotionalContextCue("Aaj mera din kharab gaya bahut udaas hu")
        )
        assertEquals(
            HumanVocalActingEngine.EmotionalContextCue.EXCITEMENT,
            HumanVocalActingEngine.detectEmotionalContextCue("Mera exam pass ho gaya good news hai")
        )
        assertEquals(
            HumanVocalActingEngine.EmotionalContextCue.AFFECTION,
            HumanVocalActingEngine.detectEmotionalContextCue("Tum bahut achhi ho thank you so much")
        )
        assertEquals(
            HumanVocalActingEngine.EmotionalContextCue.THINKING,
            HumanVocalActingEngine.detectEmotionalContextCue("Ek baat soch ke batao kya karna chahiye")
        )
        assertEquals(
            HumanVocalActingEngine.EmotionalContextCue.THINKING,
            HumanVocalActingEngine.detectEmotionalContextCue("एक बात सोच के बताओ, मुझे कौन सा option चुनना चाहिए?")
        )

        // Utility/tool commands must NEVER trigger emotional vocal cues
        assertNull(HumanVocalActingEngine.detectEmotionalContextCue("Torch on karo"))
        assertNull(HumanVocalActingEngine.detectEmotionalContextCue("Volume full karo"))
        assertNull(HumanVocalActingEngine.detectEmotionalContextCue("Meri exact location batao"))
        assertNull(HumanVocalActingEngine.detectEmotionalContextCue("Time kya hua hai"))
    }

    @Test
    fun resolveLiveVocalDirective_prioritizesExplicitToneShiftOverImplicitEmotion() {
        val explicit = HumanVocalActingEngine.resolveLiveVocalDirective("Main bahut khush hu par serious tone mein bolo")
        assertNotNull(explicit)
        assertEquals("serious_focused", explicit!!.first)

        val implicit = HumanVocalActingEngine.resolveLiveVocalDirective("Aaj mera exam pass ho gaya")
        assertNotNull(implicit)
        assertEquals("excitement", implicit!!.first)
    }

    @Test
    fun promptSection_includesUnhurriedPaceAllSixEmotionsAndAntiNaatakRule() {
        val gfPrompt = HumanVocalActingEngine.buildSystemPromptSection("Default", isGirlfriendMode = true, hourOfDay = 23)
        assertTrue(gfPrompt.contains("NATURAL SPEAKING STYLE"))
        assertTrue(gfPrompt.contains("Speak slowly, comfortably, and unhurriedly"))
        assertTrue(gfPrompt.contains("अरे! सच में?"))
        assertTrue(gfPrompt.contains("Oh no!"))
        assertTrue(gfPrompt.contains("Wow!"))
        assertTrue(gfPrompt.contains("Hmm..."))
        assertTrue(gfPrompt.contains("STRICT ANTI-NAATAK REALISM RULE"))
        assertTrue(gfPrompt.contains("Girlfriend / Companion"))
        assertTrue(gfPrompt.contains("Late Night Calm"))

        val proPrompt = HumanVocalActingEngine.buildSystemPromptSection("Pro Developer", isGirlfriendMode = false, hourOfDay = 13)
        assertTrue(proPrompt.contains("Pro / Coding / Technical"))
        assertTrue(proPrompt.contains("Relaxed Daytime"))
    }
}
