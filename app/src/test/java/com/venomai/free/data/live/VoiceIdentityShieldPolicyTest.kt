package com.venomai.free.data.live

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class VoiceIdentityShieldPolicyTest {

    @Test
    fun enablesCompressionForAllFiveProductionLiveModels() {
        val models = listOf(
            LiveModelCapabilities.DEFAULT_PRODUCTION_MODEL_ID,
            LiveModelCapabilities.MODEL_GEMINI_4_LIVE,
            LiveModelCapabilities.MODEL_GEMINI_LIVE_DUPLEX_1,
            LiveModelCapabilities.MODEL_GEMINI_3_8_LIVE,
            LiveModelCapabilities.MODEL_GEMINI_3_8_EXTENDED
        )
        for (model in models) {
            val cfg = VoiceIdentityShieldPolicy.resolveContextCompression(
                modelId = model,
                compatSetupMode = false,
                isTightTpm = false
            )
            assertNotNull("Expected compression enabled for $model", cfg)
            assertEquals(20_000L, cfg!!.triggerTokens)
            assertEquals(10_000L, cfg.targetTokens)
            assertTrue(cfg.targetTokens < cfg.triggerTokens)
        }
    }

    @Test
    fun usesTighterCompressionBudgetInTightTpmMode() {
        val cfg = VoiceIdentityShieldPolicy.resolveContextCompression(
            modelId = LiveModelCapabilities.DEFAULT_PRODUCTION_MODEL_ID,
            compatSetupMode = false,
            isTightTpm = true
        )
        assertNotNull(cfg)
        assertEquals(16_000L, cfg!!.triggerTokens)
        assertEquals(8_000L, cfg.targetTokens)
    }

    @Test
    fun disablesCompressionInCompatModeAndLegacyPreviewModels() {
        assertNull(
            VoiceIdentityShieldPolicy.resolveContextCompression(
                modelId = LiveModelCapabilities.DEFAULT_PRODUCTION_MODEL_ID,
                compatSetupMode = true,
                isTightTpm = false
            )
        )
        assertNull(
            VoiceIdentityShieldPolicy.resolveContextCompression(
                modelId = "gemini-3.1-flash-live-preview",
                compatSetupMode = false,
                isTightTpm = false
            )
        )
        assertNull(
            VoiceIdentityShieldPolicy.resolveContextCompression(
                modelId = "gemini-2.5-flash-native-audio-preview-12-2025",
                compatSetupMode = false,
                isTightTpm = false
            )
        )
    }

    @Test
    fun buildsImmutableVoiceLockDirectiveWithVoiceName() {
        val directive = VoiceIdentityShieldPolicy.buildImmutableVoiceLockDirective(
            voiceName = "Aoede",
            isGirlfriendMode = true
        )
        assertTrue(directive.contains("Aoede"))
        assertTrue(directive.contains("NEVER imitate, mimic, echo"))
        assertTrue(directive.contains("NEVER replay or echo back"))
    }

    @Test
    fun detectsEnglishHinglishAndDevanagariVoiceResetCommands() {
        assertTrue(VoiceIdentityShieldPolicy.isVoiceResetCommand("reset voice"))
        assertTrue(VoiceIdentityShieldPolicy.isVoiceResetCommand("please fix your voice"))
        assertTrue(VoiceIdentityShieldPolicy.isVoiceResetCommand("tum meri aawaz mein bol rahi ho"))
        assertTrue(VoiceIdentityShieldPolicy.isVoiceResetCommand("apni awaz theek karo"))
        assertTrue(VoiceIdentityShieldPolicy.isVoiceResetCommand("tumhari aawaz badal gayi hai"))
        assertTrue(VoiceIdentityShieldPolicy.isVoiceResetCommand("मेरी आवाज में बोल रही हो"))
        assertTrue(VoiceIdentityShieldPolicy.isVoiceResetCommand("अपनी आवाज ठीक करो"))
    }

    @Test
    fun ignoresNormalConversationForVoiceResetCommand() {
        assertFalse(VoiceIdentityShieldPolicy.isVoiceResetCommand("aaj ka mausam kaisa hai"))
        assertFalse(VoiceIdentityShieldPolicy.isVoiceResetCommand("hello how are you"))
        assertFalse(VoiceIdentityShieldPolicy.isVoiceResetCommand("turn on flashlight"))
        assertFalse(VoiceIdentityShieldPolicy.isVoiceResetCommand("hi"))
    }

    @Test
    fun enforcesTenSecondCooldownBetweenVoiceResets() {
        assertTrue(VoiceIdentityShieldPolicy.canTriggerVoiceReset(0L, 1_000L))
        assertFalse(VoiceIdentityShieldPolicy.canTriggerVoiceReset(10_000L, 15_000L))
        assertTrue(VoiceIdentityShieldPolicy.canTriggerVoiceReset(10_000L, 20_000L))
    }

    @Test
    fun calibratesLegacyTemperature() {
        assertEquals(0.78, VoiceIdentityShieldPolicy.resolveLegacyTemperature(true), 0.0001)
        assertEquals(0.52, VoiceIdentityShieldPolicy.resolveLegacyTemperature(false), 0.0001)
    }
}
