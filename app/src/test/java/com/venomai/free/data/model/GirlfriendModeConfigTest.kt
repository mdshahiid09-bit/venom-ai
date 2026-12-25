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
        val resolved = cfg.resolveActiveVoice("Aoede").getOrThrow()
        assertEquals("Aoede", resolved.id)
        assertEquals("Aoede", VoiceCatalog.resolveSafeFemaleVoiceId("Fenrir"))
        assertTrue(VoiceCatalog.maleVoices().isEmpty())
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

        // Turning OFF keeps verified female voice cleanly (male voices permanently removed)
        val activeWhenOff = cfg.copy(enabled = false).resolveActiveVoice("Aoede").getOrThrow()
        assertEquals("Aoede", activeWhenOff.id)
    }

    @Test
    fun femaleOnlyRestrictionRejectsAllMaleAndUnsupportedVoicesWithoutFallback() {
        listOf("Fenrir", "Charon", "Puck", "Orus").forEach { removedMale ->
            val bad = GirlfriendModeConfig(enabled = true, femaleVoiceId = removedMale)
            assertTrue(bad.validated().isFailure)
            assertTrue(bad.resolveActiveVoice("Aoede").isFailure)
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

    @Test
    fun girlfriendVoiceEngine_containsAllFiveReactionGroupsAntiRepeatAndLateNightWindow() {
        val gf = GirlfriendModeConfig(
            enabled = true,
            companionName = "Aanya",
            femaleVoiceId = "Aoede",
            conversationLanguage = "Hinglish",
            naturalReactionsEnabled = true,
            dynamicPitchAndPausesEnabled = true
        )
        val full = GirlfriendVoiceEngine.buildFullVoiceEnginePrompt(gf)
        assertTrue(full.contains("Sweet & Warm"))
        assertTrue(full.contains("Excited & Happy"))
        assertTrue(full.contains("Surprised & Playful"))
        assertTrue(full.contains("Caring & Empathy"))
        assertTrue(full.contains("Thinking & Listening"))
        assertTrue(full.contains("ANTI-REPEAT RULE"))
        assertTrue(full.contains("Speak ONCE per command"))
        assertTrue(full.contains("ZERO 2x REPEAT"))
        assertTrue(full.contains("Honest Empathetic Errors"))
        assertTrue(full.contains("10:30 PM+"))

        val pinned = GirlfriendVoiceEngine.buildCompactPinnedDirective(gf)
        assertTrue(
            "Compact pinned directive must be <= 950 chars (was ${pinned.length})",
            pinned.length <= 950
        )
        assertTrue(
            "Compact pinned directive must fit cleanly inside gfBudget=1400 (was ${pinned.length})",
            pinned.length <= 1350
        )
        val tightBudgetSlice = pinned.take(1400)
        listOf("aww", "oh yeah", "oho", "oh no", "hmmm").forEach { reaction ->
            assertTrue("Missing '$reaction' inside tight-TPM gfBudget slice", tightBudgetSlice.contains(reaction))
        }
        assertTrue(tightBudgetSlice.contains("Speak ONCE per command"))
        assertTrue(tightBudgetSlice.contains("never repeat song/action"))

        // Verify zero hardcoded post-tool parroting phrases in GeminiLiveClient directives
        val liveDirective = com.venomai.free.data.live.GeminiLiveClient.HONEST_COMMAND_EXECUTION_DIRECTIVE
        assertTrue(liveDirective.contains("SINGLE POST-TOOL VOICE REPLY (ZERO 2x REPEAT)"))
        assertFalse(liveDirective.contains("Torch ON ho gaya."))
        assertFalse(liveDirective.contains("Brightness 50% kar di."))

        // Verify ALL 5 tone families stay strictly <= 950 chars
        GirlfriendVoiceEngine.TONE_FAMILIES.forEach { family ->
            val maxPresetLen = family.tones.maxOf { tone ->
                GirlfriendVoiceEngine.buildCompactPinnedDirective(
                    gf.copy(activeToneFamily = family.id, activeTonePreset = tone)
                ).length
            }
            assertTrue(
                "Tone family '${family.id}' exceeded 950 chars (max=$maxPresetLen)",
                maxPresetLen <= 950
            )
        }

        assertFalse(GirlfriendVoiceEngine.isLateNightSoftWindow(22, 15))
        assertTrue(GirlfriendVoiceEngine.isLateNightSoftWindow(22, 30))
        assertTrue(GirlfriendVoiceEngine.isLateNightSoftWindow(23, 5))
        assertTrue(GirlfriendVoiceEngine.isLateNightSoftWindow(3, 0))
        assertFalse(GirlfriendVoiceEngine.isLateNightSoftWindow(9, 0))
    }
}
