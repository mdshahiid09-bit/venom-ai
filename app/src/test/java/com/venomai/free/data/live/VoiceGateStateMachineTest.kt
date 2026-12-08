package com.venomai.free.data.live

import com.venomai.free.data.model.VoiceVerificationDecision
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class VoiceGateStateMachineTest {

    private fun chunk(tag: Byte, size: Int = 1280): ByteArray = ByteArray(size) { tag }

    @Test
    fun preBufferAndVerifyWindowEmitAllFramesWithZeroWordLoss() {
        val gate = VoiceGateStateMachine(
            preBufferFrames = 4,
            verifyWindowFrames = 6,
            maxUnvoicedToleranceFrames = 3,
            utteranceHangoverFrames = 5,
            rejectCooldownMs = 250L
        )

        // 4 pre-speech frames (idle silence)
        for (i in 1..4) {
            val res = gate.processIdleFrame(
                frame = chunk(i.toByte()),
                isSpeechCandidate = false,
                isVoicedOrSpeechEnergy = false,
                ownerGateActive = true,
                nowMs = i * 40L
            ) { VoiceVerificationDecision(allowed = true, similarity = 0.90f, reason = "ok", usedThreshold = 0.80f) }
            assertTrue(res is VoiceGateStateMachine.FrameOutcome.DropSilence)
        }

        // 5 onset speech frames -> still buffering
        for (i in 5..9) {
            val res = gate.processIdleFrame(
                frame = chunk(i.toByte()),
                isSpeechCandidate = true,
                isVoicedOrSpeechEnergy = true,
                ownerGateActive = true,
                nowMs = i * 40L
            ) { VoiceVerificationDecision(allowed = true, similarity = 0.90f, reason = "ok", usedThreshold = 0.80f) }
            assertTrue(res is VoiceGateStateMachine.FrameOutcome.DropSilence)
        }

        // 6th onset frame triggers verifyWindowFn and flushes ALL 4 pre-buffer + 6 verify = 10 frames!
        val acceptRes = gate.processIdleFrame(
            frame = chunk(10),
            isSpeechCandidate = true,
            isVoicedOrSpeechEnergy = true,
            ownerGateActive = true,
            nowMs = 400L
        ) { VoiceVerificationDecision(allowed = true, similarity = 0.91f, matchedOwnerId = "o1", matchedOwnerName = "Shahid", reason = "Verified", usedThreshold = 0.80f) }

        assertTrue(acceptRes is VoiceGateStateMachine.FrameOutcome.PassAudio)
        val pass = acceptRes as VoiceGateStateMachine.FrameOutcome.PassAudio
        assertTrue(pass.acceptedNow)
        assertNotNull(pass.requestId)
        assertEquals(10, pass.chunks.size)
        assertEquals(1.toByte(), pass.chunks.first()[0])
        assertEquals(10.toByte(), pass.chunks.last()[0])
        assertTrue(gate.utteranceOwnerVerified)
    }

    @Test
    fun unvoicedGapDuringOnsetDoesNotClearVerifyBuffer() {
        val gate = VoiceGateStateMachine(preBufferFrames = 2, verifyWindowFrames = 5, maxUnvoicedToleranceFrames = 3)
        // 2 voiced onset frames
        repeat(2) {
            gate.processIdleFrame(chunk(1), true, true, true, 100L) {
                VoiceVerificationDecision(true, 0.9f, reason = "ok", usedThreshold = 0.8f)
            }
        }
        // 2 unvoiced consonant frames
        repeat(2) {
            gate.processIdleFrame(chunk(2), false, false, true, 180L) {
                VoiceVerificationDecision(true, 0.9f, reason = "ok", usedThreshold = 0.8f)
            }
        }
        // 1 more voiced frame completes the 5-frame verify window!
        val res = gate.processIdleFrame(chunk(3), true, true, true, 220L) {
            VoiceVerificationDecision(true, 0.9f, matchedOwnerId = "o1", reason = "ok", usedThreshold = 0.8f)
        }
        assertTrue(res is VoiceGateStateMachine.FrameOutcome.PassAudio)
    }

    @Test
    fun boundedCooldownRejectsBrieflyThenAcceptsNextValidOwnerSpeech() {
        val gate = VoiceGateStateMachine(
            preBufferFrames = 2,
            verifyWindowFrames = 3,
            rejectCooldownMs = 250L
        )

        var allow = false
        // Reject at t = 1000ms
        repeat(3) { idx ->
            val res = gate.processIdleFrame(chunk(1), true, true, true, 900L + idx * 50L) {
                VoiceVerificationDecision(allow, 0.45f, reason = "Blocked", usedThreshold = 0.80f)
            }
            if (idx == 2) {
                assertTrue(res is VoiceGateStateMachine.FrameOutcome.DropSilence)
                assertNotNull((res as VoiceGateStateMachine.FrameOutcome.DropSilence).decision)
            }
        }
        assertFalse(gate.utteranceOwnerVerified)

        // Speech within 250ms cooldown (t = 1100ms) stays blocked
        allow = true
        val duringCooldown = gate.processIdleFrame(chunk(2), true, true, true, 1100L) {
            VoiceVerificationDecision(allow, 0.92f, matchedOwnerId = "o1", reason = "ok", usedThreshold = 0.80f)
        }
        assertTrue(duringCooldown is VoiceGateStateMachine.FrameOutcome.DropSilence)

        // Speech after 250ms cooldown (t = 1300ms..1380ms) succeeds!
        var passed = false
        for (k in 0..2) {
            val res = gate.processIdleFrame(chunk(3), true, true, true, 1300L + k * 40L) {
                VoiceVerificationDecision(allow, 0.92f, matchedOwnerId = "o1", reason = "ok", usedThreshold = 0.80f)
            }
            if (res is VoiceGateStateMachine.FrameOutcome.PassAudio && res.acceptedNow) {
                passed = true
            }
        }
        assertTrue("Expected valid speech after bounded 250ms cooldown to be accepted", passed)
    }
}
