package com.venomai.free.data.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class GirlfriendModeConfigTest {

    @Test
    fun defaultOffStateLeavesNormalVenomPromptAndVoiceUntouched() {
        val cfg = GirlfriendModeConfig.defaultConfig()
        assertFalse(cfg.enabled)
        assertEquals("", cfg.toPromptSection())
        val resolved = cfg.resolveActiveVoice("Fenrir").getOrThrow()
        assertEquals("Fenrir", resolved.id)
    }

    @Test
    fun onStateUsesVerifiedFemaleVoiceAndNeverCorruptsNormalVoice() {
        val cfg = GirlfriendModeConfig(
            enabled = true,
            companionName = "Aanya",
            femaleVoiceId = "Kore",
            conversationLanguage = "Hinglish"
        )
        val activeWhenOn = cfg.resolveActiveVoice("Fenrir").getOrThrow()
        assertEquals("Kore", activeWhenOn.id)
        assertEquals(VoiceGender.FEMALE, activeWhenOn.gender)

        // Turning OFF restores normal male voice cleanly
        val activeWhenOff = cfg.copy(enabled = false).resolveActiveVoice("Fenrir").getOrThrow()
        assertEquals("Fenrir", activeWhenOff.id)
    }

    @Test
    fun femaleOnlyRestrictionRejectsAllMaleAndUnsupportedVoicesWithoutFallback() {
        VoiceCatalog.maleVoices().forEach { male ->
            val bad = GirlfriendModeConfig(enabled = true, femaleVoiceId = male.id)
            assertTrue(bad.validated().isFailure)
            assertTrue(bad.resolveActiveVoice("Fenrir").isFailure)
        }
        val unknown = GirlfriendModeConfig(enabled = true, femaleVoiceId = "FakeVoice123")
        assertTrue(unknown.validated().isFailure)
        assertTrue(unknown.resolveActiveVoice("Fenrir").isFailure)
    }

    @Test
    fun customNameValidationRejectsEmptyInvalidAndOfficialIdentityConflicts() {
        assertTrue(GirlfriendModeConfig.validateCompanionName("Meera").isSuccess)
        assertTrue(GirlfriendModeConfig.validateCompanionName("").isFailure)
        assertTrue(GirlfriendModeConfig.validateCompanionName("A").isFailure)
        assertTrue(GirlfriendModeConfig.validateCompanionName("A".repeat(35)).isFailure)
        assertTrue(GirlfriendModeConfig.validateCompanionName("Venom AI").isFailure)
        assertTrue(GirlfriendModeConfig.validateCompanionName("Shahid").isFailure)
    }

    @Test
    fun promptReflectsSelectedLanguageEmotionalStyleTransparencyAndMemoryPause() {
        val active = GirlfriendModeConfig(
            enabled = true,
            companionName = "Riya",
            femaleVoiceId = "Aoede",
            conversationLanguage = "English",
            emotionalStyle = "Playful & Fun",
            addressUserAs = "Hero",
            favoriteTopics = listOf("Music", "Late night coding"),
            rememberPreferences = true
        )
        val prompt = active.toPromptSection()
        assertTrue(prompt.contains("Riya"))
        assertTrue(prompt.contains("Primary language is English"))
        assertTrue(prompt.contains("Playful & Fun"))
        assertTrue(prompt.contains("NEVER falsely claim to be a real human"))
        assertTrue(prompt.contains("Hero"))
        assertTrue(prompt.contains("Late night coding"))

        val paused = active.copy(rememberPreferences = false).toPromptSection()
        assertFalse(paused.contains("Late night coding"))
        assertTrue(paused.contains("PAUSED"))
    }
}
