package com.venomai.free.voiceguardian

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.sin
import kotlin.math.sqrt

class VoiceGuardianMathTest {

    @Test
    fun l2Normalize_producesUnitLengthVector() {
        val v = floatArrayOf(3f, 4f, 0f)
        val norm = VoiceGuardianMath.l2Normalize(v)
        val len = sqrt(norm.fold(0.0) { acc, x -> acc + x * x }).toFloat()
        assertEquals(1.0f, len, 1e-4f)
        assertEquals(0.6f, norm[0], 1e-4f)
        assertEquals(0.8f, norm[1], 1e-4f)
    }

    @Test
    fun cosineSimilarity_identicalAndOrthogonalVectors() {
        val a = VoiceGuardianMath.l2Normalize(floatArrayOf(1f, 2f, 3f, 4f))
        val b = VoiceGuardianMath.l2Normalize(floatArrayOf(1f, 2f, 3f, 4f))
        val ortho = VoiceGuardianMath.l2Normalize(floatArrayOf(-2f, 1f, 0f, 0f))

        assertEquals(1.0f, VoiceGuardianMath.cosineSimilarity(a, b), 1e-4f)
        assertEquals(0.0f, VoiceGuardianMath.cosineSimilarity(floatArrayOf(1f, 2f, 0f, 0f), ortho), 1e-4f)
    }

    @Test
    fun computeCentroidEmbedding_averagesAndNormalizes() {
        val e1 = floatArrayOf(1f, 0f, 0f)
        val e2 = floatArrayOf(0f, 1f, 0f)
        val centroid = VoiceGuardianMath.computeCentroidEmbedding(listOf(e1, e2))
        assertNotNull(centroid)
        val c = centroid!!
        assertEquals(0.7071f, c[0], 1e-3f)
        assertEquals(0.7071f, c[1], 1e-3f)
        assertEquals(0.0f, c[2], 1e-4f)
    }

    @Test
    fun evaluateScore_rejectsShortSpeechBelow1200ms() {
        val result = VoiceGuardianMath.evaluateScore(
            similarity = 0.92f,
            strictness = GuardianStrictness.LOW,
            speechDurationMs = 900L,
            usedNeuralOnnx = true
        )
        assertFalse(result.isOwner)
        assertTrue(result.reason.contains("short", ignoreCase = true))
    }

    @Test
    fun evaluateScore_enforcesStrictnessThresholds() {
        val lowPass = VoiceGuardianMath.evaluateScore(0.46f, GuardianStrictness.LOW, 1500L, true)
        val medFail = VoiceGuardianMath.evaluateScore(0.46f, GuardianStrictness.MEDIUM, 1500L, true)
        val medPass = VoiceGuardianMath.evaluateScore(0.56f, GuardianStrictness.MEDIUM, 1500L, true)
        val highFail = VoiceGuardianMath.evaluateScore(0.60f, GuardianStrictness.HIGH, 1500L, true)
        val highPass = VoiceGuardianMath.evaluateScore(0.68f, GuardianStrictness.HIGH, 1500L, true)

        assertTrue(lowPass.isOwner)
        assertFalse(medFail.isOwner)
        assertTrue(medPass.isOwner)
        assertFalse(highFail.isOwner)
        assertTrue(highPass.isOwner)
    }

    @Test
    fun resampleTo16kHz_downsamples48kHzCleanly() {
        val samples48k = FloatArray(48000) { i ->
            sin(2.0 * PI * 440.0 * i / 48000.0).toFloat()
        }
        val resampled = VoiceGuardianMath.resampleTo16kHz(samples48k, 48000)
        assertEquals(16000, resampled.size)
    }

    @Test
    fun checkEnrollmentSampleQuality_passesClearSpeechAndRejectsSilence() {
        val silence = FloatArray(24000) { 0f }
        val silenceCheck = VoiceGuardianMath.checkEnrollmentSampleQuality(silence)
        assertFalse(silenceCheck.passed)

        val clearSpeech = FloatArray(24000) { i ->
            (0.25 * sin(2.0 * PI * 220.0 * i / 16000.0)).toFloat()
        }
        val speechCheck = VoiceGuardianMath.checkEnrollmentSampleQuality(clearSpeech)
        assertTrue(speechCheck.passed)
        assertTrue(speechCheck.speechDurationMs >= VoiceGuardianMath.MIN_SPEECH_DURATION_MS)
    }

    @Test
    fun evaluateScore_runtimeStreamingWindowAllowsOwnerAndBlocksNonOwner() {
        // 480ms live idle window must pass matching owner with MIN_RUNTIME_IDLE_SPEECH_MS (280ms)
        val idlePass = VoiceGuardianMath.evaluateScore(
            similarity = 0.62f,
            strictness = GuardianStrictness.MEDIUM,
            speechDurationMs = 420L,
            usedNeuralOnnx = true,
            minSpeechDurationMs = VoiceGuardianMath.MIN_RUNTIME_IDLE_SPEECH_MS
        )
        assertTrue(idlePass.isOwner)
        assertTrue(idlePass.reason.contains("Owner verified"))

        // Non-owner must be strictly blocked with honest similarity score
        val idleReject = VoiceGuardianMath.evaluateScore(
            similarity = 0.41f,
            strictness = GuardianStrictness.MEDIUM,
            speechDurationMs = 420L,
            usedNeuralOnnx = true,
            minSpeechDurationMs = VoiceGuardianMath.MIN_RUNTIME_IDLE_SPEECH_MS
        )
        assertFalse(idleReject.isOwner)
        assertTrue(idleReject.reason.contains("Non-owner blocked"))

        // 200ms barge-in window must work with MIN_RUNTIME_BARGE_IN_SPEECH_MS (140ms)
        val bargePass = VoiceGuardianMath.evaluateScore(
            similarity = 0.68f,
            strictness = GuardianStrictness.HIGH,
            speechDurationMs = 180L,
            usedNeuralOnnx = true,
            minSpeechDurationMs = VoiceGuardianMath.MIN_RUNTIME_BARGE_IN_SPEECH_MS
        )
        assertTrue(bargePass.isOwner)
    }

    @Test
    fun validateEnrollmentConsistency_rejectsMixedNeuralAndMfccDimensions() {
        val neuralVec = FloatArray(192) { 0.1f }
        val mfccVec = FloatArray(56) { 0.1f }
        assertTrue(VoiceGuardianMath.validateEnrollmentConsistency(List(5) { neuralVec }))
        assertFalse(VoiceGuardianMath.validateEnrollmentConsistency(listOf(neuralVec, mfccVec)))
        assertFalse(VoiceGuardianMath.validateEnrollmentConsistency(emptyList()))
    }

    @Test
    fun computeBestMatchSimilarity_blendsCentroidAndBestEnrolledSample() {
        val s1 = floatArrayOf(1f, 0f, 0f)
        val s2 = floatArrayOf(0.8f, 0.6f, 0f)
        val centroid = VoiceGuardianMath.computeCentroidEmbedding(listOf(s1, s2))!!
        val ownerCandidate = floatArrayOf(1f, 0f, 0f)
        val impostorCandidate = floatArrayOf(0f, 0f, 1f)

        val ownerScore = VoiceGuardianMath.computeBestMatchSimilarity(ownerCandidate, centroid, listOf(s1, s2))
        val impostorScore = VoiceGuardianMath.computeBestMatchSimilarity(impostorCandidate, centroid, listOf(s1, s2))
        assertTrue(ownerScore > 0.9f)
        assertEquals(0.0f, impostorScore, 1e-4f)
    }

    @Test
    fun isolateSpeechByEnergy_gentleThresholdKeepsSoftSpeechAndDropsSilence() {
        val softSpeech = FloatArray(16000) { i ->
            (0.011 * sin(2.0 * PI * 200.0 * i / 16000.0)).toFloat() // ~0.0078 RMS
        }
        val silence = FloatArray(16000) { 0.0005f }

        val strictKept = VoiceGuardianMath.isolateSpeechByEnergy(softSpeech, minRms = 0.010f)
        val gentleKept = VoiceGuardianMath.isolateSpeechByEnergy(softSpeech, minRms = 0.006f)
        val silenceKept = VoiceGuardianMath.isolateSpeechByEnergy(silence, minRms = 0.006f)

        assertEquals(0, strictKept.size)
        assertTrue(gentleKept.size >= 15000)
        assertEquals(0, silenceKept.size)
    }
}
