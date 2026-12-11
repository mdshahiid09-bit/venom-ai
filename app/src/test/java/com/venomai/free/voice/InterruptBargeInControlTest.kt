package com.venomai.free.voice

import com.venomai.free.data.live.LiveAudioEngine
import com.venomai.free.data.live.VadFrameAnalysis
import com.venomai.free.data.model.BargeInSensitivity
import com.venomai.free.data.model.VenomSettings
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class InterruptBargeInControlTest {

    @Test
    fun antiSelfInterruptGuard_suppressesWeakSpeakerEchoAndTransientClaps() {
        val speakerEchoTail = VadFrameAnalysis(
            rms = 0.040f,
            noiseFloor = 0.020f,
            snrRatio = 2.0f,
            voiceBandRatio = 0.45f,
            zeroCrossingRate = 0.12f,
            crestFactor = 3.0f,
            voicingScore = 0.35f,
            speechConfidence = 0.50f,
            isTransientImpulse = false,
            isVoicedSpeech = true,
            isSpeechCandidate = true
        )
        assertFalse(
            LiveAudioEngine.shouldBreakEchoTail(
                analysis = speakerEchoTail,
                sensitivity = BargeInSensitivity.BALANCED,
                antiSelfInterruptGuard = true
            )
        )
        assertFalse(
            LiveAudioEngine.shouldConfirmBargeInFrame(
                analysis = speakerEchoTail,
                sensitivity = BargeInSensitivity.BALANCED,
                antiSelfInterruptGuard = true
            )
        )

        val transientClap = speakerEchoTail.copy(
            rms = 0.14f,
            speechConfidence = 0.80f,
            isTransientImpulse = true
        )
        assertFalse(
            LiveAudioEngine.shouldConfirmBargeInFrame(
                analysis = transientClap,
                sensitivity = BargeInSensitivity.HIGH,
                antiSelfInterruptGuard = true
            )
        )
    }

    @Test
    fun strongUserVoice_confirmsBargeInAcrossSensitivities() {
        val clearUserSpeech = VadFrameAnalysis(
            rms = 0.11f,
            noiseFloor = 0.018f,
            snrRatio = 6.1f,
            voiceBandRatio = 0.62f,
            zeroCrossingRate = 0.10f,
            crestFactor = 2.6f,
            voicingScore = 0.60f,
            speechConfidence = 0.78f,
            isTransientImpulse = false,
            isVoicedSpeech = true,
            isSpeechCandidate = true
        )
        assertTrue(
            LiveAudioEngine.shouldConfirmBargeInFrame(
                analysis = clearUserSpeech,
                sensitivity = BargeInSensitivity.LOW,
                antiSelfInterruptGuard = true
            )
        )
        assertTrue(
            LiveAudioEngine.shouldBreakEchoTail(
                analysis = clearUserSpeech,
                sensitivity = BargeInSensitivity.LOW,
                antiSelfInterruptGuard = true
            )
        )
    }

    @Test
    fun bargeInSensitivity_defaultsAndFromIdResolveCleanly() {
        val defaults = VenomSettings()
        assertTrue(defaults.bargeInEnabled)
        assertTrue(defaults.antiSelfInterruptGuardEnabled)
        assertEquals(BargeInSensitivity.BALANCED, defaults.bargeInSensitivity)
        assertEquals(BargeInSensitivity.LOW, BargeInSensitivity.fromId("low"))
        assertEquals(BargeInSensitivity.HIGH, BargeInSensitivity.fromId("HIGH"))
        assertEquals(BargeInSensitivity.BALANCED, BargeInSensitivity.fromId("unknown"))
    }

    @Test
    fun adaptiveEchoRatioGuard_preventsLoudspeakerSelfInterruptWithoutHardwareAec() {
        val loudspeakerEcho = VadFrameAnalysis(
            rms = 0.12f,
            noiseFloor = 0.02f,
            snrRatio = 6.0f,
            voiceBandRatio = 0.60f,
            zeroCrossingRate = 0.10f,
            crestFactor = 2.6f,
            voicingScore = 0.55f,
            speechConfidence = 0.72f,
            isTransientImpulse = false,
            isVoicedSpeech = true,
            isSpeechCandidate = true
        )
        // Without hardware AEC and loud speaker output (0.40 RMS), 0.12 mic RMS is speaker echo -> suppressed
        assertFalse(
            LiveAudioEngine.shouldConfirmBargeInFrame(
                analysis = loudspeakerEcho,
                sensitivity = BargeInSensitivity.BALANCED,
                antiSelfInterruptGuard = true,
                speakerOutputRms = 0.40f,
                aecActive = false
            )
        )
        // Loud direct user voice (0.28 RMS > 0.40 * 0.55 = 0.22) still interrupts cleanly
        assertTrue(
            LiveAudioEngine.shouldConfirmBargeInFrame(
                analysis = loudspeakerEcho.copy(rms = 0.28f),
                sensitivity = BargeInSensitivity.BALANCED,
                antiSelfInterruptGuard = true,
                speakerOutputRms = 0.40f,
                aecActive = false
            )
        )
    }
}
