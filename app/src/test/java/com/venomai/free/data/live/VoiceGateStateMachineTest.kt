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

    @Test
    fun tooShortRejectionGrowsBufferWithoutCooldownAndPassesWhenEnoughSpeechArrives() {
        val gate = VoiceGateStateMachine(
            preBufferFrames = 4,
            verifyWindowFrames = 4,
            maxVerifyWindowFrames = 10,
            rejectCooldownMs = 250L
        )
        var calls = 0
        var passed = false
        for (i in 1..7) {
            val res = gate.processIdleFrame(
                frame = chunk(i.toByte()),
                isSpeechCandidate = true,
                isVoicedOrSpeechEnergy = true,
                ownerGateActive = true,
                nowMs = i * 40L
            ) { combined ->
                calls++
                if (combined.size < 1280 * 7) {
                    VoiceVerificationDecision(
                        allowed = false,
                        similarity = 0f,
                        reason = "Speech too short (160ms < 280ms)",
                        usedThreshold = 0.55f
                    )
                } else {
                    VoiceVerificationDecision(
                        allowed = true,
                        similarity = 0.78f,
                        matchedOwnerId = "owner",
                        reason = "Owner verified",
                        usedThreshold = 0.55f
                    )
                }
            }
            if (res is VoiceGateStateMachine.FrameOutcome.PassAudio && res.acceptedNow) {
                passed = true
            }
        }
        assertTrue("Buffer must grow on 'Speech too short' instead of looping forever", passed)
        assertEquals(4, calls)
    }

    @Test
    fun idleListeningMode_dropsBriefNoiseBursts_acceptsSustained3FrameSpeechOnset() {
        val gate = VoiceGateStateMachine(
            preBufferFrames = 6,
            utteranceHangoverFrames = 5,
            listeningOnsetFrames = 3
        )
        // Fill pre-buffer with ambient room frames
        repeat(6) { idx ->
            val r = gate.processIdleFrame(chunk(idx.toByte()), false, false, ownerGateActive = false, nowMs = idx * 40L) {
                VoiceVerificationDecision(true, 1f, reason = "n/a", usedThreshold = 0f)
            }
            assertTrue(r is VoiceGateStateMachine.FrameOutcome.DropSilence)
        }

        // Brief 2-frame (80ms) distant TV/noise blip must NOT open the listening gate
        repeat(2) { idx ->
            val r = gate.processIdleFrame(chunk(20), isSpeechCandidate = true, isVoicedOrSpeechEnergy = true, ownerGateActive = false, nowMs = 300L + idx * 40L) {
                VoiceVerificationDecision(true, 1f, reason = "n/a", usedThreshold = 0f)
            }
            assertTrue("2-frame noise burst should not open listening gate", r is VoiceGateStateMachine.FrameOutcome.DropSilence)
        }
        // Noise stops -> buffer resets cleanly
        val resetRes = gate.processIdleFrame(chunk(21), isSpeechCandidate = false, isVoicedOrSpeechEnergy = false, ownerGateActive = false, nowMs = 380L) {
            VoiceVerificationDecision(true, 1f, reason = "n/a", usedThreshold = 0f)
        }
        assertTrue(resetRes is VoiceGateStateMachine.FrameOutcome.DropSilence)

        // Genuine 3-frame (120ms) user speech onset opens gate on 3rd frame with bounded pre-roll
        val f1 = gate.processIdleFrame(chunk(30), true, true, ownerGateActive = false, nowMs = 500L) {
            VoiceVerificationDecision(true, 1f, reason = "n/a", usedThreshold = 0f)
        }
        val f2 = gate.processIdleFrame(chunk(31), true, true, ownerGateActive = false, nowMs = 540L) {
            VoiceVerificationDecision(true, 1f, reason = "n/a", usedThreshold = 0f)
        }
        val f3 = gate.processIdleFrame(chunk(32), true, true, ownerGateActive = false, nowMs = 580L) {
            VoiceVerificationDecision(true, 1f, reason = "n/a", usedThreshold = 0f)
        }
        assertTrue(f1 is VoiceGateStateMachine.FrameOutcome.DropSilence)
        assertTrue(f2 is VoiceGateStateMachine.FrameOutcome.DropSilence)
        assertTrue(f3 is VoiceGateStateMachine.FrameOutcome.PassAudio)
        val passed = f3 as VoiceGateStateMachine.FrameOutcome.PassAudio
        assertTrue(passed.acceptedNow)
        assertTrue("Expected bounded pre-roll + 3 onset frames (<= 7)", passed.chunks.size in 4..7)
    }

    @Test
    fun defaultWindow_verifiesOwnerIn14Frames560msAndBlocksImpostor() {
        val gate = VoiceGateStateMachine()
        var accepted = false
        for (i in 1..14) {
            val res = gate.processIdleFrame(chunk(i.toByte()), true, true, ownerGateActive = true, nowMs = i * 40L) {
                VoiceVerificationDecision(allowed = true, similarity = 0.72f, matchedOwnerId = "owner", reason = "ok", usedThreshold = 0.55f)
            }
            if (res is VoiceGateStateMachine.FrameOutcome.PassAudio && res.acceptedNow) {
                accepted = true
            }
        }
        assertTrue("Default 14-frame (560ms) window must accept owner", accepted)

        val strictGate = VoiceGateStateMachine()
        var blocked = false
        for (i in 1..14) {
            val res = strictGate.processIdleFrame(chunk(i.toByte()), true, true, ownerGateActive = true, nowMs = i * 40L) {
                VoiceVerificationDecision(allowed = false, similarity = 0.30f, reason = "Non-owner blocked", usedThreshold = 0.55f)
            }
            if (res is VoiceGateStateMachine.FrameOutcome.DropSilence && res.decision?.allowed == false) {
                blocked = true
            }
        }
        assertTrue("Default 14-frame window must still strictly reject non-owner", blocked)
    }

    @Test
    fun isTypedChatLocked_blocksWhenEitherOwnerLockActiveAndAllowsWhenOffOrPaused() {
        val now = 10_000L
        // Voice Guardian active -> LOCKED
        assertTrue(VoiceGateStateMachine.isTypedChatLocked(true, true, false, 0, 0L, now))
        // Legacy Owner Lock active -> LOCKED
        assertTrue(VoiceGateStateMachine.isTypedChatLocked(false, false, true, 1, 0L, now))
        // Both OFF or no enrolled voice -> ALLOWED
        assertFalse(VoiceGateStateMachine.isTypedChatLocked(false, true, false, 1, 0L, now))
        assertFalse(VoiceGateStateMachine.isTypedChatLocked(true, false, true, 0, 0L, now))
        // Temporarily paused -> ALLOWED
        assertFalse(VoiceGateStateMachine.isTypedChatLocked(true, true, true, 1, now + 60_000L, now))
    }
}
