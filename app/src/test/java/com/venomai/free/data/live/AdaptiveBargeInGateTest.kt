package com.venomai.free.data.live

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AdaptiveBargeInGateTest {

    @Test
    fun quietRoomOwnerSpeechDucksThenInterruptsAfterSustainedWindow() {
        val gate = AdaptiveBargeInGate()
        repeat(10) { gate.recordAmbientFrame(0.008f) }
        assertEquals(AmbientEnvironment.QUIET_ROOM, gate.effectiveEnvironment())

        // Medium/Balanced requires 7 sustained frames (280 ms) to ignore coughs/taps/fan bursts
        repeat(6) { idx ->
            val ev = gate.evaluatePlaybackFrame(
                rms = 0.08f,
                isSpeechCandidate = true,
                isVoicedSpeech = true,
                isTransientImpulse = false,
                speechConfidence = 0.78f,
                sensitivityLevel = 1,
                aecActive = true,
                ownerEnrolled = true,
                strictOwnerLockEnabled = false
            )
            assertEquals("Frame ${idx + 1} should stay in DUCK_ONSET", BargeInGateAction.DUCK_ONSET, ev.action)
            assertEquals(0.30f, ev.targetPlaybackVolume, 0.001f)
            assertFalse(ev.ownerGateRequired)
        }

        val confirmed = gate.evaluatePlaybackFrame(
            rms = 0.085f,
            isSpeechCandidate = true,
            isVoicedSpeech = true,
            isTransientImpulse = false,
            speechConfidence = 0.80f,
            sensitivityLevel = 1,
            aecActive = true,
            ownerEnrolled = true,
            strictOwnerLockEnabled = false
        )
        assertEquals(BargeInGateAction.TRIGGER_INTERRUPT, confirmed.action)
        assertEquals(0.0f, confirmed.targetPlaybackVolume, 0.001f)
    }

    @Test
    fun loudCrowdAndTvNoiseIsBlockedAndActivatesCrowdShield() {
        val gate = AdaptiveBargeInGate()
        repeat(12) { gate.recordAmbientFrame(0.045f) }
        assertEquals(AmbientEnvironment.NOISY_CROWD, gate.effectiveEnvironment())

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
    fun noisyModeBlocksAllAutomaticVoiceInterruptions() {
        val gate = AdaptiveBargeInGate()
        gate.setMode(BargeInGateMode.NOISY_MODE)
        repeat(10) { gate.recordAmbientFrame(0.008f) }

        repeat(15) {
            val res = gate.evaluatePlaybackFrame(
                rms = 0.35f,
                isSpeechCandidate = true,
                isVoicedSpeech = true,
                isTransientImpulse = false,
                speechConfidence = 0.95f,
                sensitivityLevel = 2,
                aecActive = true,
                ownerEnrolled = true,
                strictOwnerLockEnabled = false
            )
            assertEquals(BargeInGateAction.BLOCK_NOISE, res.action)
            assertEquals(1.0f, res.targetPlaybackVolume, 0.001f)
        }
    }

    @Test
    fun ownerSpeechInsideLoudCrowdPassesWhenStrictOwnerLockMatches() {
        val gate = AdaptiveBargeInGate()
        repeat(12) { gate.recordAmbientFrame(0.04f) }
        assertEquals(AmbientEnvironment.NOISY_CROWD, gate.effectiveEnvironment())

        repeat(7) {
            val ev = gate.evaluatePlaybackFrame(
                rms = 0.32f,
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
            rms = 0.32f,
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
            rms = 0.32f,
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

        repeat(7) {
            gate.evaluatePlaybackFrame(
                rms = 0.32f,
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
            rms = 0.32f,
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

        repeat(7) {
            gate.evaluatePlaybackFrame(
                rms = 0.32f,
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
            rms = 0.32f,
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
