package com.venomai.free.data.live

import com.venomai.free.data.model.EnrollmentLanguage
import com.venomai.free.data.model.OwnerVoiceConfig
import com.venomai.free.data.model.OwnerVoiceEnrollmentSentences
import com.venomai.free.data.model.OwnerVoiceProfile
import com.venomai.free.data.model.VoiceStrictnessLevel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.sin
import kotlin.math.sqrt

class SpeakerEmbeddingEngineTest {

    private fun synthesizeHarmonicVoicePcm(
        f0Hz: Float,
        durationSec: Float = 1.6f,
        amplitude: Float = 0.35f,
        formantTilt: Float = 1.0f
    ): ByteArray {
        val sampleRate = 16000
        val count = (sampleRate * durationSec).toInt()
        val out = ByteArray(count * 2)
        for (i in 0 until count) {
            val t = i.toFloat() / sampleRate.toFloat()
            val env = (0.75f + 0.25f * sin(2.0 * PI * 3.5 * t).toFloat())
            val sig = (
                sin(2.0 * PI * f0Hz * t) * 0.55 +
                    sin(2.0 * PI * f0Hz * 2.0 * t) * (0.28 * formantTilt) +
                    sin(2.0 * PI * f0Hz * 3.0 * t) * (0.14 * formantTilt) +
                    sin(2.0 * PI * f0Hz * 4.0 * t) * 0.08
                ).toFloat() * amplitude * env
            val s16 = (sig * 32767f).toInt().coerceIn(-32768, 32767)
            out[i * 2] = (s16 and 0xFF).toByte()
            out[i * 2 + 1] = ((s16 shr 8) and 0xFF).toByte()
        }
        return out
    }

    private fun synthesizeImpulseNoisePcm(durationSec: Float = 0.6f): ByteArray {
        val sampleRate = 16000
        val count = (sampleRate * durationSec).toInt()
        val out = ByteArray(count * 2)
        for (i in 0 until count) {
            // Sharp sporadic spikes (simulates cough/clap/mic tap)
            val s = if (i % 400 in 0..8) 28000 else if (i % 2 == 0) 120 else -120
            out[i * 2] = (s and 0xFF).toByte()
            out[i * 2 + 1] = ((s shr 8) and 0xFF).toByte()
        }
        return out
    }

    @Test
    fun sameSpeakerMatchesAndDifferentSpeakerIsRejected() {
        val ownerSample1 = synthesizeHarmonicVoicePcm(f0Hz = 122f, durationSec = 1.8f, amplitude = 0.36f, formantTilt = 1.0f)
        val ownerSample2 = synthesizeHarmonicVoicePcm(f0Hz = 125f, durationSec = 0.6f, amplitude = 0.34f, formantTilt = 1.0f)
        val strangerSample = synthesizeHarmonicVoicePcm(f0Hz = 238f, durationSec = 0.6f, amplitude = 0.36f, formantTilt = 0.35f)

        val ownerEmb = SpeakerEmbeddingEngine.extractEmbedding(ownerSample1)
        assertNotNull(ownerEmb)
        assertEquals(SpeakerEmbeddingEngine.EMBEDDING_DIM, ownerEmb!!.size)

        val profile = OwnerVoiceProfile(
            id = "owner_1",
            name = "Shahid",
            isPrimary = true,
            languageCode = "hinglish",
            enrolledAtMs = 1700000000000L,
            qualityScorePercent = 94,
            embedding = ownerEmb.toList()
        )
        val config = OwnerVoiceConfig(
            ownerLockEnabled = true,
            strictness = VoiceStrictnessLevel.HIGH
        )

        val ownerDecision = SpeakerEmbeddingEngine.verifyWindow(
            pcm16Le = ownerSample2,
            length = ownerSample2.size,
            enrolledOwners = listOf(profile),
            config = config,
            isAiSpeaking = false,
            isBluetoothMic = false,
            ambientNoiseFloor = 0.005f
        )
        assertTrue("Expected owner to match, got: ${ownerDecision.reason}", ownerDecision.allowed)
        assertTrue(ownerDecision.similarity >= 0.80f)

        val strangerDecision = SpeakerEmbeddingEngine.verifyWindow(
            pcm16Le = strangerSample,
            length = strangerSample.size,
            enrolledOwners = listOf(profile),
            config = config,
            isAiSpeaking = false,
            isBluetoothMic = false,
            ambientNoiseFloor = 0.005f
        )
        assertFalse("Expected stranger to be blocked, got sim=${strangerDecision.similarity}", strangerDecision.allowed)
    }

    @Test
    fun impulseNoiseAndFarFieldLowSnrAreRejected() {
        val ownerEmb = SpeakerEmbeddingEngine.extractEmbedding(
            synthesizeHarmonicVoicePcm(f0Hz = 130f, durationSec = 1.5f)
        )!!
        val profile = OwnerVoiceProfile(
            id = "owner_1",
            name = "Shahid",
            isPrimary = true,
            languageCode = "hinglish",
            enrolledAtMs = 1700000000000L,
            qualityScorePercent = 92,
            embedding = ownerEmb.toList()
        )
        val config = OwnerVoiceConfig(
            ownerLockEnabled = true,
            strictness = VoiceStrictnessLevel.HIGH,
            rejectCoughSneezeNoise = true,
            rejectFarFieldTvChatter = true
        )

        val coughPcm = synthesizeImpulseNoisePcm()
        val coughDecision = SpeakerEmbeddingEngine.verifyWindow(
            pcm16Le = coughPcm,
            length = coughPcm.size,
            enrolledOwners = listOf(profile),
            config = config,
            isAiSpeaking = false,
            isBluetoothMic = false,
            ambientNoiseFloor = 0.005f
        )
        assertFalse(coughDecision.allowed)

        val farFieldPcm = synthesizeHarmonicVoicePcm(f0Hz = 130f, durationSec = 0.6f, amplitude = 0.005f)
        val farFieldDecision = SpeakerEmbeddingEngine.verifyWindow(
            pcm16Le = farFieldPcm,
            length = farFieldPcm.size,
            enrolledOwners = listOf(profile),
            config = config,
            isAiSpeaking = false,
            isBluetoothMic = false,
            ambientNoiseFloor = 0.01f
        )
        assertFalse(farFieldDecision.allowed)
    }

    @Test
    fun temporaryPauseAllowsAudioWithoutBlocking() {
        val ownerEmb = SpeakerEmbeddingEngine.extractEmbedding(
            synthesizeHarmonicVoicePcm(f0Hz = 130f, durationSec = 1.5f)
        )!!
        val profile = OwnerVoiceProfile(
            id = "owner_1",
            name = "Shahid",
            isPrimary = true,
            languageCode = "hinglish",
            enrolledAtMs = 1700000000000L,
            qualityScorePercent = 92,
            embedding = ownerEmb.toList()
        )
        val pausedConfig = OwnerVoiceConfig(
            ownerLockEnabled = true,
            temporaryPauseUntilMs = System.currentTimeMillis() + 60_000L
        )
        val stranger = synthesizeHarmonicVoicePcm(f0Hz = 240f, durationSec = 0.6f)
        val decision = SpeakerEmbeddingEngine.verifyWindow(
            pcm16Le = stranger,
            length = stranger.size,
            enrolledOwners = listOf(profile),
            config = pausedConfig,
            isAiSpeaking = false,
            isBluetoothMic = false,
            ambientNoiseFloor = 0.005f
        )
        assertTrue(decision.allowed)
    }

    @Test
    fun enrollmentQualityRejectsShortSampleAndPassesCleanSpeech() {
        val tooShort = synthesizeHarmonicVoicePcm(f0Hz = 135f, durationSec = 0.5f)
        val shortRes = SpeakerEmbeddingEngine.analyzeEnrollmentSample(tooShort, roomBaselineRms = 0.005f)
        assertFalse(shortRes.passed)

        val clean = synthesizeHarmonicVoicePcm(f0Hz = 135f, durationSec = 1.7f, amplitude = 0.35f)
        val cleanRes = SpeakerEmbeddingEngine.analyzeEnrollmentSample(clean, roomBaselineRms = 0.005f)
        assertTrue("Expected clean sample to pass: ${cleanRes.rejectionReason}", cleanRes.passed)
        assertNotNull(cleanRes.embedding)
        assertTrue(cleanRes.clarityScorePercent >= 60)
    }

    @Test
    fun adaptEmbeddingMaintainsUnitNorm() {
        val emb1 = SpeakerEmbeddingEngine.extractEmbedding(synthesizeHarmonicVoicePcm(125f, 1.5f))!!
        val emb2 = SpeakerEmbeddingEngine.extractEmbedding(synthesizeHarmonicVoicePcm(127f, 1.5f))!!
        val adapted = SpeakerEmbeddingEngine.adaptEmbedding(emb1.toList(), emb2, weight = 0.05f)
        val norm = sqrt(adapted.sumOf { (it * it).toDouble() }).toFloat()
        assertEquals(1.0f, norm, 0.01f)
    }

    @Test
    fun allLanguagesHave10UniqueEnrollmentSentencesAndWordMatcherWorks() {
        EnrollmentLanguage.entries.forEach { lang ->
            val items = OwnerVoiceEnrollmentSentences.sentencesFor(lang)
            assertEquals(10, items.size)
            assertEquals(10, items.map { it.sentence.trim() }.toSet().size)
        }

        val expected = "Hey Venom, aaj ka weather aur mera schedule check karke batao."
        val good = OwnerVoiceEnrollmentSentences.computeWordMatchPercent(
            expected,
            "hey venom aaj ka weather aur mera schedule check karke batao"
        )
        val bad = OwnerVoiceEnrollmentSentences.computeWordMatchPercent(
            expected,
            "hello world this is completely different"
        )
        assertTrue("Expected >= 90%, got $good", good >= 90)
        assertTrue("Expected < 30%, got $bad", bad < 30)
    }

    @Test
    fun thresholdDecisionsMatchStrictnessLevelsAndLiveVoiceTestUsesSamePath() {
        val ownerPcm = synthesizeHarmonicVoicePcm(f0Hz = 128f, durationSec = 1.8f, amplitude = 0.35f)
        val ownerEmb = SpeakerEmbeddingEngine.extractEmbedding(ownerPcm)!!.toList()
        val profile = OwnerVoiceProfile(
            id = "owner_1",
            name = "Shahid",
            isPrimary = true,
            languageCode = "hinglish",
            enrolledAtMs = 1700000000000L,
            qualityScorePercent = 90,
            embedding = ownerEmb,
            originalEmbedding = ownerEmb,
            sentenceEmbeddings = listOf(ownerEmb, ownerEmb),
            embeddingVersion = OwnerVoiceProfile.CURRENT_EMBEDDING_VERSION,
            featureConfig = OwnerVoiceProfile.CURRENT_FEATURE_CONFIG
        )

        val testSample = synthesizeHarmonicVoicePcm(f0Hz = 130f, durationSec = 1.2f, amplitude = 0.33f)
        VoiceStrictnessLevel.entries.forEach { level ->
            val cfg = OwnerVoiceConfig(ownerLockEnabled = true, strictness = level)
            val gateDecision = SpeakerEmbeddingEngine.verifyWindow(
                pcm16Le = testSample,
                length = testSample.size,
                enrolledOwners = listOf(profile),
                config = cfg,
                isAiSpeaking = false,
                isBluetoothMic = false,
                ambientNoiseFloor = 0.005f
            )
            val liveTestDecision = SpeakerEmbeddingEngine.verifyRecordedSampleThroughGate(
                pcm16Le = testSample,
                enrolledOwners = listOf(profile),
                config = cfg,
                isBluetoothMic = false,
                ambientNoiseFloor = 0.005f
            )
            assertEquals(level.threshold, gateDecision.usedThreshold, 0.001f)
            assertEquals(gateDecision.usedThreshold, liveTestDecision.usedThreshold, 0.001f)
            assertEquals(gateDecision.allowed, liveTestDecision.allowed)
            assertTrue(liveTestDecision.allowed)
        }
    }

    @Test
    fun outdatedEnrollmentVersionIsDetectedAndRequiresReEnroll() {
        val emb = SpeakerEmbeddingEngine.extractEmbedding(synthesizeHarmonicVoicePcm(130f, 1.5f))!!.toList()
        val staleProfile = OwnerVoiceProfile(
            id = "old_1",
            name = "Shahid",
            isPrimary = true,
            languageCode = "hinglish",
            enrolledAtMs = 1700000000000L,
            qualityScorePercent = 84,
            embedding = emb,
            embeddingVersion = 1,
            featureConfig = "legacy_v1"
        )
        assertTrue(staleProfile.needsReEnroll())

        val sample = synthesizeHarmonicVoicePcm(130f, 0.8f)
        val decision = SpeakerEmbeddingEngine.verifyWindow(
            pcm16Le = sample,
            length = sample.size,
            enrolledOwners = listOf(staleProfile),
            config = OwnerVoiceConfig(ownerLockEnabled = true, strictness = VoiceStrictnessLevel.BALANCED),
            isAiSpeaking = false,
            isBluetoothMic = false,
            ambientNoiseFloor = 0.005f
        )
        assertFalse(decision.allowed)
        assertTrue(decision.requiresReEnroll)
    }

    @Test
    fun autoAdaptDriftFloorRejectsDivergentEmbedding() {
        val original = SpeakerEmbeddingEngine.extractEmbedding(synthesizeHarmonicVoicePcm(125f, 1.5f))!!.toList()
        val divergent = SpeakerEmbeddingEngine.extractEmbedding(synthesizeHarmonicVoicePcm(250f, 1.5f, formantTilt = 0.3f))!!
        // With minAnchorSimilarity = 0.99f, any divergent update must be rejected and return original unchanged
        val kept = SpeakerEmbeddingEngine.adaptEmbedding(
            existing = original,
            incoming = divergent,
            originalAnchor = original,
            weight = 0.10f,
            minAnchorSimilarity = 0.99f
        )
        assertEquals(original, kept)
    }
}
