package com.venomai.free.data.live

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AdaptiveBargeInGateTest {

    @Test
    fun quietRoomOwnerSpeechDucksThenInterruptsSmoothly() {
        val gate = AdaptiveBargeInGate()
        repeat(10) { gate.recordAmbientFrame(0.008f) }
        assertEquals(AmbientEnvironment.QUIET_ROOM, gate.effectiveEnvironment())

        val first = gate.evaluatePlaybackFrame(
            rms = 0.06f,
            isSpeechCandidate = true,
            isVoicedSpeech = true,
            isTransientImpulse = false,
            speechConfidence = 0.72f,
            sensitivityLevel = 1,
            aecActive = true,
            ownerEnrolled = true,
            strictOwnerLockEnabled = false
        )
        assertEquals(BargeInGateAction.DUCK_ONSET, first.action)
        assertEquals(0.30f, first.targetPlaybackVolume, 0.001f)
        assertFalse(first.ownerGateRequired)

        val second = gate.evaluatePlaybackFrame(
            rms = 0.065f,
            isSpeechCandidate = true,
            isVoicedSpeech = true,
            isTransientImpulse = false,
            speechConfidence = 0.76f,
            sensitivityLevel = 1,
            aecActive = true,
            ownerEnrolled = true,
            strictOwnerLockEnabled = false
        )
        assertEquals(BargeInGateAction.DUCK_ONSET, second.action)

        val third = gate.evaluatePlaybackFrame(
            rms = 0.07f,
            isSpeechCandidate = true,
            isVoicedSpeech = true,
            isTransientImpulse = false,
            speechConfidence = 0.78f,
            sensitivityLevel = 1,
            aecActive = true,
            ownerEnrolled = true,
            strictOwnerLockEnabled = false
        )
        assertEquals(BargeInGateAction.TRIGGER_INTERRUPT, third.action)
        assertEquals(0.0f, third.targetPlaybackVolume, 0.001f)
    }

    @Test
    fun loudCrowdAndTvNoiseIsBlockedAndActivatesCrowdShield() {
        val gate = AdaptiveBargeInGate()
        repeat(12) { gate.recordAmbientFrame(0.045f) }
        assertEquals(AmbientEnvironment.NOISY_CROWD, gate.effectiveEnvironment())

        // Background chatter/TV at modest SNR above 0.045 floor (~6 dB) must be blocked
        val res = gate.evaluatePlaybackFrame(
            rms = 0.09f,
            isSpeechCandidate = true,
            isVoicedSpeech = true,
            isTransientImpulse = false,
            speechConfidence = 0.68f,
            sensitivityLevel = 1,
            aecActive = true,
            ownerEnrolled = true,
            strictOwnerLockEnabled = false
        )
        assertEquals(BargeInGateAction.BLOCK_NOISE, res.action)
        assertEquals(AmbientEnvironment.NOISY_CROWD, res.environment)
        assertEquals(1.0f, res.targetPlaybackVolume, 0.001f)
    }

    @Test
    fun ownerSpeechInsideLoudCrowdPassesWhenStrictOwnerLockMatches() {
        val gate = AdaptiveBargeInGate()
        repeat(12) { gate.recordAmbientFrame(0.04f) }
        assertEquals(AmbientEnvironment.NOISY_CROWD, gate.effectiveEnvironment())

        // Strong close-mic owner speech (~14 dB SNR above 0.04 floor) with strict owner lock ON
        repeat(4) {
            val ev = gate.evaluatePlaybackFrame(
                rms = 0.22f,
                isSpeechCandidate = true,
                isVoicedSpeech = true,
                isTransientImpulse = false,
                speechConfidence = 0.85f,
                sensitivityLevel = 1,
                aecActive = true,
                ownerEnrolled = true,
                strictOwnerLockEnabled = true,
                ownerMatched = null
            )
            assertEquals(BargeInGateAction.DUCK_ONSET, ev.action)
        }

        val verifyPrompt = gate.evaluatePlaybackFrame(
            rms = 0.22f,
            isSpeechCandidate = true,
            isVoicedSpeech = true,
            isTransientImpulse = false,
            speechConfidence = 0.85f,
            sensitivityLevel = 1,
            aecActive = true,
            ownerEnrolled = true,
            strictOwnerLockEnabled = true,
            ownerMatched = null
        )
        assertEquals(BargeInGateAction.VERIFY_OWNER_REQUIRED, verifyPrompt.action)
        assertTrue(verifyPrompt.ownerGateRequired)

        val ownerConfirmed = gate.evaluatePlaybackFrame(
            rms = 0.22f,
            isSpeechCandidate = true,
            isVoicedSpeech = true,
            isTransientImpulse = false,
            speechConfidence = 0.85f,
            sensitivityLevel = 1,
            aecActive = true,
            ownerEnrolled = true,
            strictOwnerLockEnabled = true,
            ownerMatched = true
        )
        assertEquals(BargeInGateAction.TRIGGER_INTERRUPT, ownerConfirmed.action)
    }

    @Test
    fun nonOwnerSpeechInCrowdModeIsBlockedWhenStrictOwnerLockIsOn() {
        val gate = AdaptiveBargeInGate()
        gate.setMode(BargeInGateMode.CROWD_SHIELD_OVERRIDE)
        repeat(10) { gate.recordAmbientFrame(0.04f) }
        assertEquals(AmbientEnvironment.NOISY_CROWD, gate.effectiveEnvironment())

        repeat(4) {
            gate.evaluatePlaybackFrame(
                rms = 0.25f,
                isSpeechCandidate = true,
                isVoicedSpeech = true,
                isTransientImpulse = false,
                speechConfidence = 0.85f,
                sensitivityLevel = 1,
                aecActive = true,
                ownerEnrolled = true,
                strictOwnerLockEnabled = true,
                ownerMatched = null
            )
        }

        val blocked = gate.evaluatePlaybackFrame(
            rms = 0.25f,
            isSpeechCandidate = true,
            isVoicedSpeech = true,
            isTransientImpulse = false,
            speechConfidence = 0.85f,
            sensitivityLevel = 1,
            aecActive = true,
            ownerEnrolled = true,
            strictOwnerLockEnabled = true,
            ownerMatched = false
        )
        assertEquals(BargeInGateAction.BLOCK_NON_OWNER, blocked.action)
        assertEquals(1.0f, blocked.targetPlaybackVolume, 0.001f)
    }

    @Test
    fun crowdModeDoesNotSilentlyForceOwnerLockWhenToggleIsOff() {
        val gate = AdaptiveBargeInGate()
        repeat(12) { gate.recordAmbientFrame(0.04f) }
        assertEquals(AmbientEnvironment.NOISY_CROWD, gate.effectiveEnvironment())

        repeat(4) {
            gate.evaluatePlaybackFrame(
                rms = 0.22f,
                isSpeechCandidate = true,
                isVoicedSpeech = true,
                isTransientImpulse = false,
                speechConfidence = 0.85f,
                sensitivityLevel = 1,
                aecActive = true,
                ownerEnrolled = true,
                strictOwnerLockEnabled = false,
                ownerMatched = null
            )
        }
        val triggered = gate.evaluatePlaybackFrame(
            rms = 0.22f,
            isSpeechCandidate = true,
            isVoicedSpeech = true,
            isTransientImpulse = false,
            speechConfidence = 0.85f,
            sensitivityLevel = 1,
            aecActive = true,
            ownerEnrolled = true,
            strictOwnerLockEnabled = false,
            ownerMatched = null
        )
        assertFalse(triggered.ownerGateRequired)
        assertEquals(BargeInGateAction.TRIGGER_INTERRUPT, triggered.action)
    }
}
