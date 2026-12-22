package com.venomai.free.data.model

import com.venomai.free.brain.SystemPromptEngine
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

        // Invalid companion name returns a non-null failure message safely without !!
        val badName = GirlfriendModeConfig(enabled = true, companionName = "", femaleVoiceId = "Aoede").validated()
        assertTrue(badName.isFailure)
        assertTrue(!badName.exceptionOrNull()?.message.isNullOrBlank())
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
        assertTrue(prompt.contains("Language Priority: English"))
        assertTrue(prompt.contains("NAKHRELI & PLAYFUL"))
        assertTrue(prompt.contains("ANTI-ROBOTIC VOICE & DELIVERY RULES"))
        assertTrue(prompt.contains("Hero"))
        assertTrue(prompt.contains("Late night coding"))

        val paused = active.copy(rememberPreferences = false).toPromptSection()
        assertFalse(paused.contains("Late night coding"))
        assertTrue(paused.contains("PAUSED"))
    }

    @Test
    fun systemPromptEngineSwitchesToCompanionToneWhenGirlfriendModeOn() {
        val engine = SystemPromptEngine()
        val gf = GirlfriendModeConfig(
            enabled = true,
            companionName = "Aanya",
            femaleVoiceId = "Aoede",
            conversationLanguage = "Hinglish",
            emotionalStyle = "Warm & Caring"
        )
        val prompt = engine.assemble(
            settings = VenomSettings(),
            memories = emptyList(),
            recentContext = emptyList(),
            girlfriendMode = gf,
            licenseState = CustomerLicenseState(planTier = PlanTier.PRO, status = LicenseStatus.ACTIVE)
        )
        assertTrue(prompt.contains("Aanya"))
        assertTrue(prompt.contains("GIRLFRIEND MODE ACTIVE"))
        assertTrue(prompt.contains("Shahid"))
        assertTrue(prompt.contains("Venom AI"))
        assertFalse(prompt.contains("[2. PERSONALITY & EMOTIONAL INTELLIGENCE — Professional Jarvis]"))

        // Free tier without allowGirlfriendModeOnFree blocks Girlfriend Mode persona injection
        val freeBlockedPrompt = engine.assemble(
            settings = VenomSettings(),
            memories = emptyList(),
            recentContext = emptyList(),
            girlfriendMode = gf
        )
        assertFalse(freeBlockedPrompt.contains("GIRLFRIEND MODE ACTIVE"))
        assertTrue(freeBlockedPrompt.contains("[2. PERSONALITY & EMOTIONAL INTELLIGENCE — Professional Jarvis]"))
    }

    @Test
    fun systemPromptEnginePreservesDefaultJarvisToneWhenGirlfriendModeOff() {
        val engine = SystemPromptEngine()
        val prompt = engine.assemble(
            settings = VenomSettings(),
            memories = emptyList(),
            recentContext = emptyList(),
            girlfriendMode = GirlfriendModeConfig(enabled = false)
        )
        assertTrue(prompt.contains("[2. PERSONALITY & EMOTIONAL INTELLIGENCE — Professional Jarvis]"))
        assertFalse(prompt.contains("GIRLFRIEND MODE ACTIVE"))
    }
}
