package com.venomai.free.games

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

class VenomGamesVoiceDirectorTest {
    @Test
    fun offlineNeverTriggersNakhra() {
        assertFalse(VenomGamesVoiceDirector.shouldTriggerPlayfulNakhra(isOnline = false, random = Random(0)))
    }

    @Test
    fun teasingPromptContainsPersonaAndShortRule() {
        val p = VenomGamesVoiceDirector.buildPrompt(
            event = VenomGamesVoiceDirector.EventType.VENOM_WIN,
            teasingMode = true,
            actorName = "Shahid",
            userScore = 1,
            venomScore = 3,
            streak = 2
        )
        assertTrue(p.contains("[VENOM_GAMES_LIVE]"))
        assertTrue(p.contains("teasing"))
        assertTrue(p.contains("Shahid"))
    }

    @Test
    fun friendlyPromptUsesSoftTone() {
        val p = VenomGamesVoiceDirector.buildPrompt(
            event = VenomGamesVoiceDirector.EventType.DRAW,
            teasingMode = false
        )
        assertTrue(p.contains("soft friendly"))
        assertTrue(p.contains("draw"))
    }
}
