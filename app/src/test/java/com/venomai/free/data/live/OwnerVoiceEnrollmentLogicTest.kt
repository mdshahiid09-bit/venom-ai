package com.venomai.free.data.live

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class OwnerVoiceEnrollmentLogicTest {

    @Test
    fun stateMachineEnforcesExplicitReviewBeforeVerification() {
        val sm = EnrollmentStateMachine()
        assertEquals(EnrollmentStepState.IDLE, sm.state)

        // Cannot jump straight to VERIFYING from IDLE or RECORDING
        assertFalse(sm.beginVerification())

        assertTrue(sm.startNoiseCheck())
        assertEquals(EnrollmentStepState.NOISE_CHECK, sm.state)
        assertTrue(sm.finishNoiseCheck())
        assertEquals(EnrollmentStepState.IDLE, sm.state)

        assertTrue(sm.startRecording())
        assertEquals(EnrollmentStepState.RECORDING, sm.state)
        assertFalse(sm.beginVerification()) // Must pass through REVIEW_SAMPLE

        assertTrue(sm.stopRecordingForReview())
        assertEquals(EnrollmentStepState.REVIEW_SAMPLE, sm.state)
        assertTrue(sm.canPlaySample())
        assertTrue(sm.canConfirmSample())

        // Re-record flow discards back to IDLE cleanly
        assertTrue(sm.discardAndReRecord())
        assertEquals(EnrollmentStepState.IDLE, sm.state)

        // Full confirmed flow
        assertTrue(sm.startRecording())
        assertTrue(sm.stopRecordingForReview())
        assertTrue(sm.beginVerification())
        assertEquals(EnrollmentStepState.VERIFYING, sm.state)
        assertTrue(sm.markConfirmed())
        assertEquals(EnrollmentStepState.CONFIRMED, sm.state)

        // Rejected flow allows retry
        assertTrue(sm.startRecording())
        assertTrue(sm.stopRecordingForReview())
        assertTrue(sm.beginVerification())
        assertTrue(sm.markRejected())
        assertEquals(EnrollmentStepState.REJECTED, sm.state)
        assertTrue(sm.canStartRecording())
    }

    @Test
    fun roomNoiseAssessmentClassifiesQuietModerateAndTooLoud() {
        val quiet = OwnerVoiceEnrollmentLogic.assessRoomNoise(0.004f)
        assertEquals(RoomNoiseLevel.QUIET, quiet.level)
        assertEquals("Quiet — Ready", quiet.level.label)

        val moderate = OwnerVoiceEnrollmentLogic.assessRoomNoise(0.025f)
        assertEquals(RoomNoiseLevel.MODERATE, moderate.level)

        val loud = OwnerVoiceEnrollmentLogic.assessRoomNoise(0.08f)
        assertEquals(RoomNoiseLevel.TOO_LOUD, loud.level)
        assertTrue(loud.level.label.contains("Too Loud"))
    }

    @Test
    fun wavBuilderCreatesValidRiffWaveHeaderAndExactLength() {
        val pcm = ByteArray(3200) { (it % 120).toByte() }
        val wav = OwnerVoiceEnrollmentLogic.buildWavBytesFromPcm16(pcm, 16000)
        assertEquals(44 + pcm.size, wav.size)
        assertEquals("RIFF", String(wav, 0, 4))
        assertEquals("WAVE", String(wav, 8, 4))
        assertEquals("fmt ", String(wav, 12, 4))
        assertEquals("data", String(wav, 36, 4))
    }

    @Test
    fun geminiVerificationJsonParserHandlesValidFencedAndMalformedPayloads() {
        val valid = """
            ```json
            {
              "spokenTranscript": "Hey Venom sirf meri awaaz sunna",
              "matchesPrompt": true,
              "backgroundNoiseLevel": "low",
              "singleSpeakerOnly": true,
              "qualityReason": "Clear single speaker audio"
            }
            ```
        """.trimIndent()
        val parsed = OwnerVoiceEnrollmentLogic.parseGeminiVoiceCheckJson(valid, "gemini-2.5-flash")
        assertNotNull(parsed)
        assertTrue(parsed!!.available)
        assertTrue(parsed.matchesPrompt)
        assertTrue(parsed.singleSpeakerOnly)
        assertEquals("LOW", parsed.backgroundNoiseLevel)
        assertEquals("Hey Venom sirf meri awaaz sunna", parsed.spokenTranscript)

        assertNull(OwnerVoiceEnrollmentLogic.parseGeminiVoiceCheckJson("not json at all"))
        assertNull(OwnerVoiceEnrollmentLogic.parseGeminiVoiceCheckJson("""{"spokenTranscript":"oops"}"""))
    }

    @Test
    fun combinedDecisionReportsHonestFallbackAndRejectsMultiSpeakerOrNoise() {
        val (dspFailOk, dspFailMsg) = OwnerVoiceEnrollmentLogic.evaluateCombinedSampleDecision(
            dspPassed = false,
            dspRejectionReason = "Clipped audio",
            gemini = null
        )
        assertFalse(dspFailOk)
        assertEquals("Clipped audio", dspFailMsg)

        val (offlineOk, offlineMsg) = OwnerVoiceEnrollmentLogic.evaluateCombinedSampleDecision(
            dspPassed = true,
            dspRejectionReason = null,
            gemini = GeminiVoiceCheckResult.unavailable()
        )
        assertTrue(offlineOk)
        assertEquals("Offline DSP check passed — Gemini word check unavailable", offlineMsg)

        val (multiOk, multiMsg) = OwnerVoiceEnrollmentLogic.evaluateCombinedSampleDecision(
            dspPassed = true,
            dspRejectionReason = null,
            gemini = GeminiVoiceCheckResult(true, "hello", true, "LOW", false, "two voices")
        )
        assertFalse(multiOk)
        assertTrue(multiMsg.contains("Multiple overlapping voices"))

        val (loudOk, _) = OwnerVoiceEnrollmentLogic.evaluateCombinedSampleDecision(
            dspPassed = true,
            dspRejectionReason = null,
            gemini = GeminiVoiceCheckResult(true, "hello", true, "HIGH", true, "loud fan")
        )
        assertFalse(loudOk)

        val (mismatchOk, mismatchMsg) = OwnerVoiceEnrollmentLogic.evaluateCombinedSampleDecision(
            dspPassed = true,
            dspRejectionReason = null,
            gemini = GeminiVoiceCheckResult(true, "random words", false, "LOW", true, "Wrong sentence spoken")
        )
        assertFalse(mismatchOk)
        assertEquals("Wrong sentence spoken", mismatchMsg)

        val (fullPassOk, fullPassMsg) = OwnerVoiceEnrollmentLogic.evaluateCombinedSampleDecision(
            dspPassed = true,
            dspRejectionReason = null,
            gemini = GeminiVoiceCheckResult(true, "Hey Venom", true, "LOW", true, "Clean", usedModel = "gemini-2.5-flash")
        )
        assertTrue(fullPassOk)
        assertTrue(fullPassMsg.contains("DSP + gemini-2.5-flash"))
    }
}
