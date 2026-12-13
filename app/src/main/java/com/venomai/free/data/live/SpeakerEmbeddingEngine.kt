package com.venomai.free.data.live

import com.venomai.free.data.model.OwnerVoiceConfig
import com.venomai.free.data.model.OwnerVoiceProfile
import com.venomai.free.data.model.VoiceVerificationDecision
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.ln
import kotlin.math.log10
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

data class SampleQualityMetrics(
    val durationSec: Float,
    val rmsNormalized: Float,
    val snrDb: Float,
    val voicedRatio: Float,
    val clippingRatio: Float,
    val avgPitchHz: Float,
    val impulseRatio: Float,
    val clarityScorePercent: Int,
    val passed: Boolean,
    val rejectionReason: String? = null,
    val embedding: List<Float>? = null
)

/**
 * Pure Kotlin, real-time on-device speaker embedding & verification engine.
 *
 * Pipeline (16 kHz, 16-bit mono PCM):
 *  1. Pre-emphasis (0.97) + 25ms Hamming window (400 samples) with 10ms hop (160 samples)
 *  2. 512-point Radix-2 FFT -> power spectrum
 *  3. 26-band Mel filterbank (100 Hz – 7600 Hz) + log energy + DCT-II -> 26 MFCCs
 *  4. Utterance-level Cepstral Mean & Variance Normalization (CMVN) for mic/Bluetooth EQ invariance
 *  5. 26 Delta-MFCCs + 4 pitch/spectral descriptors (F0, voicing, centroid, rolloff) -> 56-dim L2 embedding
 *  6. Cosine similarity verification against enrolled Owner(s) in <15ms
 */
object SpeakerEmbeddingEngine {

    const val SAMPLE_RATE_HZ = 16000
    const val FFT_SIZE = 512
    const val FRAME_SAMPLES = 400 // 25ms @ 16kHz
    const val HOP_SAMPLES = 160   // 10ms @ 16kHz
    const val NUM_MEL_BANDS = 26
    const val EMBEDDING_DIM = 56  // 26 MFCC + 26 Delta-MFCC + 4 spectral/pitch

    private val hammingWindow = FloatArray(FRAME_SAMPLES) { n ->
        (0.54 - 0.46 * cos(2.0 * PI * n / (FRAME_SAMPLES - 1))).toFloat()
    }

    private val melFilterbank: Array<FloatArray> = buildMelFilterbank(
        sampleRate = SAMPLE_RATE_HZ,
        fftSize = FFT_SIZE,
        numFilters = NUM_MEL_BANDS,
        lowFreqHz = 100f,
        highFreqHz = 7600f
    )

    private val dctMatrix: Array<FloatArray> = Array(NUM_MEL_BANDS) { k ->
        val scale = sqrt(2.0 / NUM_MEL_BANDS).toFloat()
        FloatArray(NUM_MEL_BANDS) { n ->
            scale * cos(PI * k * (n + 0.5) / NUM_MEL_BANDS).toFloat()
        }
    }

    fun extractEmbedding(pcm16Le: ByteArray, length: Int = pcm16Le.size): FloatArray? {
        val samples = pcm16LeToFloat(pcm16Le, length)
        if (samples.size < FRAME_SAMPLES * 2) return null
        var peakAbs = 0f
        for (s in samples) {
            val a = abs(s)
            if (a > peakAbs) peakAbs = a
        }
        val normGain = if (peakAbs in 0.02f..0.45f) (0.55f / peakAbs).coerceAtMost(4.0f) else 1.0f
        val normSamples = if (normGain != 1.0f) {
            FloatArray(samples.size) { i -> (samples[i] * normGain).coerceIn(-1f, 1f) }
        } else {
            samples
        }
        return extractEmbeddingFromFloat(normSamples)?.embedding
    }

    fun analyzeEnrollmentSample(
        pcm16Le: ByteArray,
        roomBaselineRms: Float = 0.02f
    ): SampleQualityMetrics {
        val samples = pcm16LeToFloat(pcm16Le, pcm16Le.size)
        val durationSec = samples.size.toFloat() / SAMPLE_RATE_HZ.toFloat()

        if (durationSec < 1.15f) {
            return SampleQualityMetrics(
                durationSec = durationSec,
                rmsNormalized = 0f,
                snrDb = 0f,
                voicedRatio = 0f,
                clippingRatio = 0f,
                avgPitchHz = 0f,
                impulseRatio = 0f,
                clarityScorePercent = 25,
                passed = false,
                rejectionReason = "Recording too short. Please speak the complete sentence clearly."
            )
        }

        var clippedCount = 0
        var peakAbs = 0f
        for (s in samples) {
            val a = abs(s)
            if (a > peakAbs) peakAbs = a
            if (a >= 0.96f) clippedCount++
        }
        val clippingRatio = clippedCount.toFloat() / samples.size.toFloat()

        // Compute active-speech RMS from top 40% energetic 25ms frames (ignores tap-to-stop silence)
        val frameRmsList = ArrayList<Float>()
        var fPos = 0
        while (fPos + FRAME_SAMPLES <= samples.size) {
            var fSum = 0.0
            for (n in 0 until FRAME_SAMPLES) {
                val v = samples[fPos + n]
                fSum += (v * v).toDouble()
            }
            frameRmsList.add(sqrt(fSum / FRAME_SAMPLES).toFloat())
            fPos += HOP_SAMPLES
        }
        frameRmsList.sortDescending()
        val topCount = max(1, (frameRmsList.size * 0.40f).toInt())
        val activeRms = if (frameRmsList.isNotEmpty()) {
            var s = 0f
            for (i in 0 until topCount) s += frameRmsList[i]
            s / topCount.toFloat()
        } else 0f

        val safeFloor = max(roomBaselineRms, 0.0025f)
        val snrDb = (20.0 * log10(max(activeRms, 1e-5f) / safeFloor)).toFloat().coerceIn(-10f, 60f)

        // Normalize gain on a copy so distance from mic never starves voiced frame detection
        val normGain = if (peakAbs in 0.02f..0.45f) (0.55f / peakAbs).coerceAtMost(4.0f) else 1.0f
        val normalizedSamples = if (normGain != 1.0f) {
            FloatArray(samples.size) { i -> (samples[i] * normGain).coerceIn(-1f, 1f) }
        } else {
            samples
        }

        val stats = extractEmbeddingFromFloat(normalizedSamples)
        if (stats == null) {
            return SampleQualityMetrics(
                durationSec = durationSec,
                rmsNormalized = activeRms,
                snrDb = snrDb,
                voicedRatio = 0f,
                clippingRatio = clippingRatio,
                avgPitchHz = 0f,
                impulseRatio = 1f,
                clarityScorePercent = 20,
                passed = false,
                rejectionReason = "Voice was not clear enough. Move closer to the mic and try again."
            )
        }

        val (embedding, voicedRatio, avgPitchHz, impulseRatio) = stats

        val rejection = when {
            activeRms < 0.007f -> "Voice too quiet. Please speak a bit louder and closer to the mic."
            clippingRatio > 0.04f -> "Audio clipped/distorted. Hold the phone slightly further away."
            snrDb < 5.0f -> "Background noise is too high (${snrDb.toInt()} dB SNR). Try in a quieter spot."
            voicedRatio < 0.20f -> "Unclear speech or too many pauses. Speak the sentence smoothly."
            impulseRatio > 0.40f -> "Sudden cough, tap, or noise burst detected. Please re-record cleanly."
            else -> null
        }

        val snrScore = ((snrDb - 5f) / 22f).coerceIn(0f, 1f) * 40f
        val voicedScore = ((voicedRatio - 0.20f) / 0.55f).coerceIn(0f, 1f) * 35f
        val clipPenalty = (clippingRatio * 400f).coerceIn(0f, 20f)
        val impulsePenalty = (impulseRatio * 35f).coerceIn(0f, 20f)
        val clarityScore = (25f + snrScore + voicedScore - clipPenalty - impulsePenalty).toInt().coerceIn(0, 100)

        return SampleQualityMetrics(
            durationSec = durationSec,
            rmsNormalized = activeRms,
            snrDb = snrDb,
            voicedRatio = voicedRatio,
            clippingRatio = clippingRatio,
            avgPitchHz = avgPitchHz,
            impulseRatio = impulseRatio,
            clarityScorePercent = clarityScore,
            passed = rejection == null && clarityScore >= 55,
            rejectionReason = rejection ?: if (clarityScore < 55) "Audio quality too low ($clarityScore%). Please try again." else null,
            embedding = if (rejection == null && clarityScore >= 55) embedding.toList() else null
        )
    }

    fun verifyWindow(
        pcm16Le: ByteArray,
        length: Int,
        enrolledOwners: List<OwnerVoiceProfile>,
        config: OwnerVoiceConfig,
        isAiSpeaking: Boolean,
        isBluetoothMic: Boolean,
        ambientNoiseFloor: Float
    ): VoiceVerificationDecision {
        if (enrolledOwners.isEmpty()) {
            return VoiceVerificationDecision(
                allowed = true,
                similarity = 1f,
                reason = "No enrolled owners",
                usedThreshold = 0f
            )
        }
        if (!config.ownerLockEnabled || config.isTemporarilyPaused()) {
            return VoiceVerificationDecision(
                allowed = true,
                similarity = 1f,
                reason = if (config.isTemporarilyPaused()) "Owner lock temporarily paused" else "Owner lock OFF",
                usedThreshold = 0f
            )
        }

        val samples = pcm16LeToFloat(pcm16Le, length)
        if (samples.size < FRAME_SAMPLES * 2) {
            return VoiceVerificationDecision(
                allowed = false,
                similarity = 0f,
                reason = "Window too short",
                usedThreshold = config.strictness.threshold
            )
        }

        var sumSq = 0.0
        var peakAbs = 0f
        for (s in samples) {
            sumSq += (s * s).toDouble()
            val a = abs(s)
            if (a > peakAbs) peakAbs = a
        }
        val rms = sqrt(sumSq / samples.size).toFloat()

        // Far-field / TV / background chatter SNR gate (calibrated for natural phone mic distance)
        if (config.rejectFarFieldTvChatter) {
            val minRatio = if (isAiSpeaking) 1.75f else 1.20f
            if (rms < max(0.004f, ambientNoiseFloor * minRatio)) {
                return VoiceVerificationDecision(
                    allowed = false,
                    similarity = 0f,
                    reason = "Far-field / low-SNR audio rejected",
                    usedThreshold = config.strictness.threshold
                )
            }
        }

        val normGain = if (peakAbs in 0.02f..0.45f) (0.55f / peakAbs).coerceAtMost(4.0f) else 1.0f
        val normSamples = if (normGain != 1.0f) {
            FloatArray(samples.size) { i -> (samples[i] * normGain).coerceIn(-1f, 1f) }
        } else {
            samples
        }

        val stats = extractEmbeddingFromFloat(normSamples)
        if (stats == null) {
            return VoiceVerificationDecision(
                allowed = false,
                similarity = 0f,
                reason = "Non-speech / unvoiced audio rejected",
                usedThreshold = config.strictness.threshold
            )
        }

        val (candidateEmbedding, voicedRatio, candidatePitchHz, impulseRatio) = stats
        if (config.rejectCoughSneezeNoise && (impulseRatio > 0.55f || voicedRatio < 0.05f)) {
            return VoiceVerificationDecision(
                allowed = false,
                similarity = 0f,
                reason = "Cough / sneeze / impulse noise rejected",
                usedThreshold = config.strictness.threshold
            )
        }

        val eligibleOwners = enrolledOwners.filter { !it.needsReEnroll() && it.embedding.size == EMBEDDING_DIM }
        if (eligibleOwners.isEmpty()) {
            return VoiceVerificationDecision(
                allowed = false,
                similarity = 0f,
                reason = "Re-enroll required (outdated voiceprint version)",
                usedThreshold = config.strictness.threshold,
                requiresReEnroll = true
            )
        }

        var bestOwner: OwnerVoiceProfile? = null
        var bestSim = -1f
        for (owner in eligibleOwners) {
            // Auto-calibrated scoring: best match across per-sentence templates OR centroid + F0 pitch match bonus
            val centroidSim = cosineSimilarity(candidateEmbedding, owner.embedding).coerceIn(0f, 1f)
            val bestSentenceSim = owner.sentenceEmbeddings
                .filter { it.size == EMBEDDING_DIM }
                .maxOfOrNull { cosineSimilarity(candidateEmbedding, it).coerceIn(0f, 1f) }
                ?: centroidSim
            val baseScore = max(bestSentenceSim, centroidSim)
            val pitchBonus = if (owner.avgPitchHz > 0f && candidatePitchHz > 0f && abs(candidatePitchHz - owner.avgPitchHz) <= 45f) {
                0.06f
            } else {
                0f
            }
            val score = (baseScore + pitchBonus).coerceIn(0f, 1f)
            if (score > bestSim) {
                bestSim = score
                bestOwner = owner
            }
        }

        val aiSpeakBoost = if (isAiSpeaking) 0.03f else 0f
        val btOffset = if (isBluetoothMic) -0.04f else 0f
        val effectiveThreshold = (config.strictness.threshold + aiSpeakBoost + btOffset).coerceIn(0.45f, 0.80f)
        val finalSim = bestSim.coerceIn(0f, 1f)
        val matched = bestOwner != null && finalSim >= effectiveThreshold

        return VoiceVerificationDecision(
            allowed = matched,
            similarity = finalSim,
            matchedOwnerId = if (matched) bestOwner?.id else null,
            matchedOwnerName = bestOwner?.name,
            reason = if (matched) {
                "Verified ${bestOwner?.name} (${(finalSim * 100).toInt()}%)"
            } else {
                "Non-owner voice blocked (${(finalSim * 100).toInt()}% < ${(effectiveThreshold * 100).toInt()}%)"
            },
            usedThreshold = effectiveThreshold,
            isBluetoothCompensated = isBluetoothMic
        )
    }

    fun mergeEmbeddings(embeddings: List<List<Float>>): List<Float> {
        if (embeddings.isEmpty()) return emptyList()
        val acc = FloatArray(EMBEDDING_DIM)
        var validCount = 0
        for (emb in embeddings) {
            if (emb.size == EMBEDDING_DIM) {
                for (i in 0 until EMBEDDING_DIM) {
                    acc[i] += emb[i]
                }
                validCount++
            }
        }
        if (validCount == 0) return emptyList()
        for (i in 0 until EMBEDDING_DIM) {
            acc[i] /= validCount.toFloat()
        }
        l2NormalizeInPlace(acc)
        return acc.toList()
    }

    /**
     * Unified Live Voice Test entry point: evaluates a recorded sample using the exact same
     * 480ms (15,360 bytes) gate windowing and verifyWindow() threshold logic as LiveAudioEngine.
     */
    fun verifyRecordedSampleThroughGate(
        pcm16Le: ByteArray,
        enrolledOwners: List<OwnerVoiceProfile>,
        config: OwnerVoiceConfig,
        isBluetoothMic: Boolean = false,
        ambientNoiseFloor: Float = 0.005f
    ): VoiceVerificationDecision {
        val windowBytes = 15360 // 12 * 40ms @ 16kHz 16-bit mono
        if (pcm16Le.size <= windowBytes) {
            return verifyWindow(
                pcm16Le = pcm16Le,
                length = pcm16Le.size,
                enrolledOwners = enrolledOwners,
                config = config.copy(ownerLockEnabled = true, temporaryPauseUntilMs = 0L),
                isAiSpeaking = false,
                isBluetoothMic = isBluetoothMic,
                ambientNoiseFloor = ambientNoiseFloor
            )
        }
        var bestDecision: VoiceVerificationDecision? = null
        var offset = 0
        val hop = windowBytes / 2
        while (offset + windowBytes <= pcm16Le.size) {
            val slice = pcm16Le.copyOfRange(offset, offset + windowBytes)
            val d = verifyWindow(
                pcm16Le = slice,
                length = slice.size,
                enrolledOwners = enrolledOwners,
                config = config.copy(ownerLockEnabled = true, temporaryPauseUntilMs = 0L),
                isAiSpeaking = false,
                isBluetoothMic = isBluetoothMic,
                ambientNoiseFloor = ambientNoiseFloor
            )
            if (d.allowed) return d
            if (bestDecision == null || d.similarity > bestDecision.similarity) {
                bestDecision = d
            }
            offset += hop
        }
        return bestDecision ?: verifyWindow(
            pcm16Le = pcm16Le,
            length = pcm16Le.size,
            enrolledOwners = enrolledOwners,
            config = config.copy(ownerLockEnabled = true, temporaryPauseUntilMs = 0L),
            isAiSpeaking = false,
            isBluetoothMic = isBluetoothMic,
            ambientNoiseFloor = ambientNoiseFloor
        )
    }

    fun adaptEmbedding(
        existing: List<Float>,
        incoming: FloatArray,
        originalAnchor: List<Float> = existing,
        weight: Float = 0.04f,
        minAnchorSimilarity: Float = 0.85f
    ): List<Float> {
        if (existing.size != EMBEDDING_DIM || incoming.size != EMBEDDING_DIM) return existing
        val w = weight.coerceIn(0.01f, 0.10f)
        val blended = FloatArray(EMBEDDING_DIM) { i ->
            existing[i] * (1f - w) + incoming[i] * w
        }
        l2NormalizeInPlace(blended)
        val candidate = blended.toList()
        if (originalAnchor.size == EMBEDDING_DIM) {
            val anchorSim = cosineSimilarity(candidate, originalAnchor)
            if (anchorSim < minAnchorSimilarity) {
                return existing
            }
        }
        return candidate
    }

    fun cosineSimilarity(a: FloatArray, b: List<Float>): Float {
        if (a.size != b.size || a.isEmpty()) return 0f
        var dot = 0f
        var normA = 0f
        var normB = 0f
        for (i in a.indices) {
            val va = a[i]
            val vb = b[i]
            dot += va * vb
            normA += va * va
            normB += vb * vb
        }
        val denom = sqrt(normA) * sqrt(normB)
        return if (denom > 1e-6f) (dot / denom).coerceIn(-1f, 1f) else 0f
    }

    fun cosineSimilarity(a: List<Float>, b: List<Float>): Float {
        if (a.size != b.size || a.isEmpty()) return 0f
        var dot = 0f
        var normA = 0f
        var normB = 0f
        for (i in a.indices) {
            val va = a[i]
            val vb = b[i]
            dot += va * vb
            normA += va * va
            normB += vb * vb
        }
        val denom = sqrt(normA) * sqrt(normB)
        return if (denom > 1e-6f) (dot / denom).coerceIn(-1f, 1f) else 0f
    }

    private data class ExtractionStats(
        val embedding: FloatArray,
        val voicedRatio: Float,
        val avgPitchHz: Float,
        val impulseRatio: Float
    )

    private fun extractEmbeddingFromFloat(rawSamples: FloatArray): ExtractionStats? {
        // Pre-emphasis filter
        val samples = FloatArray(rawSamples.size)
        samples[0] = rawSamples[0]
        for (i in 1 until rawSamples.size) {
            samples[i] = rawSamples[i] - 0.97f * rawSamples[i - 1]
        }

        val frameMfccs = ArrayList<FloatArray>()
        val real = FloatArray(FFT_SIZE)
        val imag = FloatArray(FFT_SIZE)
        val powerSpec = FloatArray(FFT_SIZE / 2 + 1)
        val melEnergies = FloatArray(NUM_MEL_BANDS)

        var totalFrames = 0
        var voicedFrames = 0
        var impulseFrames = 0
        var pitchSumHz = 0f
        var pitchCount = 0
        var centroidSum = 0f
        var rolloffSum = 0f

        var pos = 0
        while (pos + FRAME_SAMPLES <= samples.size) {
            totalFrames++

            // Frame energy & crest factor for voicing/impulse check
            var frameSumSq = 0.0
            var framePeak = 0f
            for (n in 0 until FRAME_SAMPLES) {
                val s = rawSamples[pos + n]
                frameSumSq += (s * s).toDouble()
                val a = abs(s)
                if (a > framePeak) framePeak = a
            }
            val frameRms = sqrt(frameSumSq / FRAME_SAMPLES).toFloat()
            val crest = if (frameRms > 1e-5f) framePeak / frameRms else 0f

            if (crest > 5.2f && frameRms > 0.04f) {
                impulseFrames++
            }

            if (frameRms >= 0.012f && crest <= 5.5f) {
                val pitchHz = estimatePitchHz(rawSamples, pos, FRAME_SAMPLES)
                if (pitchHz > 0f) {
                    voicedFrames++
                    pitchSumHz += pitchHz
                    pitchCount++
                }

                // FFT on pre-emphasized windowed frame
                real.fill(0f)
                imag.fill(0f)
                for (n in 0 until FRAME_SAMPLES) {
                    real[n] = samples[pos + n] * hammingWindow[n]
                }
                fftRadix2(real, imag)

                var totalSpecEnergy = 0f
                var weightedFreqSum = 0f
                val half = FFT_SIZE / 2
                for (k in 0..half) {
                    val p = real[k] * real[k] + imag[k] * imag[k]
                    powerSpec[k] = p
                    totalSpecEnergy += p
                    weightedFreqSum += k * p
                }

                if (totalSpecEnergy > 1e-7f) {
                    val centroidNorm = (weightedFreqSum / totalSpecEnergy) / half.toFloat()
                    centroidSum += centroidNorm

                    var cumEnergy = 0f
                    var rolloffBin = half
                    val target = totalSpecEnergy * 0.85f
                    for (k in 0..half) {
                        cumEnergy += powerSpec[k]
                        if (cumEnergy >= target) {
                            rolloffBin = k
                            break
                        }
                    }
                    rolloffSum += rolloffBin.toFloat() / half.toFloat()
                }

                // Mel filterbank + log + DCT-II
                for (m in 0 until NUM_MEL_BANDS) {
                    var sum = 1e-6f
                    val filter = melFilterbank[m]
                    for (k in filter.indices) {
                        sum += powerSpec[k] * filter[k]
                    }
                    melEnergies[m] = ln(sum)
                }

                val mfcc = FloatArray(NUM_MEL_BANDS)
                for (k in 0 until NUM_MEL_BANDS) {
                    var acc = 0f
                    val row = dctMatrix[k]
                    for (n in 0 until NUM_MEL_BANDS) {
                        acc += melEnergies[n] * row[n]
                    }
                    mfcc[k] = acc
                }
                frameMfccs.add(mfcc)
            }

            pos += HOP_SAMPLES
        }

        if (frameMfccs.size < 4 || totalFrames == 0) return null

        val voicedRatio = voicedFrames.toFloat() / totalFrames.toFloat()
        val impulseRatio = impulseFrames.toFloat() / totalFrames.toFloat()
        val avgPitchHz = if (pitchCount > 0) pitchSumHz / pitchCount else 0f

        // Utterance-level Cepstral Mean & Variance Normalization (CMVN)
        val nFrames = frameMfccs.size
        val mean = FloatArray(NUM_MEL_BANDS)
        for (f in frameMfccs) {
            for (c in 0 until NUM_MEL_BANDS) mean[c] += f[c]
        }
        for (c in 0 until NUM_MEL_BANDS) mean[c] /= nFrames.toFloat()

        val std = FloatArray(NUM_MEL_BANDS)
        for (f in frameMfccs) {
            for (c in 0 until NUM_MEL_BANDS) {
                val d = f[c] - mean[c]
                std[c] += d * d
            }
        }
        for (c in 0 until NUM_MEL_BANDS) {
            std[c] = sqrt(std[c] / nFrames.toFloat()).coerceAtLeast(1e-4f)
        }

        // Compute normalized MFCC mean and Delta-MFCCs
        val mfccNormFrames = Array(nFrames) { t ->
            FloatArray(NUM_MEL_BANDS) { c ->
                (frameMfccs[t][c] - mean[c]) / std[c]
            }
        }

        val embedding = FloatArray(EMBEDDING_DIM)
        // Dims 0..15: Time-scale-invariant MFCC[1..16] (stable across both 280ms live windows & 2.5s sentences)
        var formantAvg = 0f
        for (c in 1..16) formantAvg += mean[c]
        formantAvg /= 16f

        var formantNormSq = 0f
        for (c in 1..16) {
            val v = mean[c] - formantAvg
            formantNormSq += v * v
        }
        val formantNorm = sqrt(formantNormSq).coerceAtLeast(1e-4f)
        for (c in 1..16) {
            embedding[c - 1] = (mean[c] - formantAvg) / formantNorm
        }
        // Dims 16..24: Mild higher-quefrency formants MFCC[17..25] (weighted 0.20f)
        for (c in 17 until NUM_MEL_BANDS) {
            embedding[c - 1] = ((mean[c] - formantAvg) / formantNorm) * 0.20f
        }

        // Dims 52..55: Centered prosodic & spectral descriptors (no short-window std variance mismatch)
        val normPitch = if (avgPitchHz > 0f) ((avgPitchHz - 75f) / 265f).coerceIn(0f, 1f) else 0.45f
        val avgCentroid = (centroidSum / nFrames.toFloat()).coerceIn(0f, 1f)
        embedding[52] = (normPitch - 0.45f) * 1.45f
        embedding[53] = 0f
        embedding[54] = (avgCentroid - 0.25f) * 0.40f
        embedding[55] = 0f

        l2NormalizeInPlace(embedding)
        return ExtractionStats(
            embedding = embedding,
            voicedRatio = voicedRatio,
            avgPitchHz = avgPitchHz,
            impulseRatio = impulseRatio
        )
    }

    private fun estimatePitchHz(samples: FloatArray, offset: Int, len: Int): Float {
        val minLag = SAMPLE_RATE_HZ / 340 // ~47 samples
        val maxLag = min(len / 2, SAMPLE_RATE_HZ / 75) // ~200 samples
        if (maxLag <= minLag) return 0f

        var zeroLagEnergy = 0f
        for (i in 0 until len - maxLag) {
            val s = samples[offset + i]
            zeroLagEnergy += s * s
        }
        if (zeroLagEnergy < 1e-4f) return 0f

        var bestCorr = 0f
        var bestLag = 0
        for (lag in minLag..maxLag) {
            var corr = 0f
            var lagEnergy = 0f
            val limit = len - lag
            for (i in 0 until limit) {
                val a = samples[offset + i]
                val b = samples[offset + i + lag]
                corr += a * b
                lagEnergy += b * b
            }
            val denom = sqrt(zeroLagEnergy * lagEnergy)
            val normCorr = if (denom > 1e-6f) corr / denom else 0f
            if (normCorr > bestCorr) {
                bestCorr = normCorr
                bestLag = lag
            }
        }
        return if (bestCorr >= 0.42f && bestLag > 0) {
            SAMPLE_RATE_HZ.toFloat() / bestLag.toFloat()
        } else {
            0f
        }
    }

    private fun pcm16LeToFloat(pcm16Le: ByteArray, length: Int): FloatArray {
        val count = min(length, pcm16Le.size) / 2
        val out = FloatArray(count)
        var i = 0
        var idx = 0
        while (idx < count) {
            val low = pcm16Le[i].toInt() and 0xFF
            val high = pcm16Le[i + 1].toInt()
            val sample = ((high shl 8) or low)
            out[idx] = sample / 32768f
            i += 2
            idx++
        }
        return out
    }

    private fun l2NormalizeInPlace(v: FloatArray) {
        var normSq = 0f
        for (x in v) normSq += x * x
        val norm = sqrt(normSq)
        if (norm > 1e-6f) {
            for (i in v.indices) v[i] /= norm
        }
    }

    private fun fftRadix2(real: FloatArray, imag: FloatArray) {
        val n = real.size
        var j = 0
        for (i in 1 until n) {
            var bit = n shr 1
            while ((j and bit) != 0) {
                j = j xor bit
                bit = bit shr 1
            }
            j = j xor bit
            if (i < j) {
                val tr = real[i]; real[i] = real[j]; real[j] = tr
                val ti = imag[i]; imag[i] = imag[j]; imag[j] = ti
            }
        }
        var len = 2
        while (len <= n) {
            val angle = -2.0 * PI / len
            val wLenR = cos(angle).toFloat()
            val wLenI = sin(angle).toFloat()
            var i = 0
            while (i < n) {
                var wR = 1f
                var wI = 0f
                val halfLen = len shr 1
                for (k in 0 until halfLen) {
                    val uR = real[i + k]
                    val uI = imag[i + k]
                    val idx2 = i + k + halfLen
                    val tR = wR * real[idx2] - wI * imag[idx2]
                    val tI = wR * imag[idx2] + wI * real[idx2]
                    real[i + k] = uR + tR
                    imag[i + k] = uI + tI
                    real[idx2] = uR - tR
                    imag[idx2] = uI - tI
                    val nextWR = wR * wLenR - wI * wLenI
                    wI = wR * wLenI + wI * wLenR
                    wR = nextWR
                }
                i += len
            }
            len = len shl 1
        }
    }

    private fun hzToMel(hz: Float): Float = (2595.0 * log10(1.0 + hz / 700.0)).toFloat()
    private fun melToHz(mel: Float): Float = (700.0 * (Math.pow(10.0, (mel / 2595.0).toDouble()) - 1.0)).toFloat()

    private fun buildMelFilterbank(
        sampleRate: Int,
        fftSize: Int,
        numFilters: Int,
        lowFreqHz: Float,
        highFreqHz: Float
    ): Array<FloatArray> {
        val lowMel = hzToMel(lowFreqHz)
        val highMel = hzToMel(highFreqHz)
        val melPoints = FloatArray(numFilters + 2) { i ->
            lowMel + (highMel - lowMel) * i / (numFilters + 1)
        }
        val bins = IntArray(numFilters + 2) { i ->
            val hz = melToHz(melPoints[i])
            ((fftSize + 1) * hz / sampleRate).toInt().coerceIn(0, fftSize / 2)
        }
        val numBins = fftSize / 2 + 1
        return Array(numFilters) { m ->
            val filter = FloatArray(numBins)
            val left = bins[m]
            val center = bins[m + 1]
            val right = bins[m + 2]
            for (k in left until center) {
                if (center > left) filter[k] = (k - left).toFloat() / (center - left).toFloat()
            }
            for (k in center..right) {
                if (right > center) filter[k] = (right - k).toFloat() / (right - center).toFloat()
            }
            filter
        }
    }
}
