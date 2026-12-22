package com.venomai.free.voiceguardian

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

enum class GuardianStrictness(
    val id: String,
    val label: String,
    val threshold: Float,
    val description: String
) {
    LOW("low", "Low (0.45)", 0.45f, "Relaxed matching for noisy or distant mic pickup"),
    MEDIUM("medium", "Medium (0.55)", 0.55f, "Balanced accuracy for everyday Owner Mode"),
    HIGH("high", "High (0.65)", 0.65f, "Strict rejection of family, friends, and TV audio");

    companion object {
        fun fromId(id: String?): GuardianStrictness =
            entries.firstOrNull { it.id.equals(id, ignoreCase = true) } ?: MEDIUM
    }
}

data class VerificationResult(
    val isOwner: Boolean,
    val score: Float,
    val speechDurationMs: Long,
    val usedNeuralOnnx: Boolean,
    val reason: String
)

data class EnrollmentQualityCheck(
    val passed: Boolean,
    val speechDurationMs: Long,
    val rmsEnergy: Float,
    val reason: String
)

/**
 * Pure-Kotlin signal processing and vector math for Venom AI Voice Guardian.
 * Zero Android dependencies — 100% unit-testable.
 */
object VoiceGuardianMath {

    const val TARGET_SAMPLE_RATE_HZ = 16000
    const val MIN_SPEECH_DURATION_MS = 1200L
    const val MIN_RUNTIME_IDLE_SPEECH_MS = 280L
    const val MIN_RUNTIME_BARGE_IN_SPEECH_MS = 140L
    const val ENROLLMENT_SAMPLE_COUNT = 5
    const val MIN_RMS_ENERGY = 0.012f
    private const val N_FFT = 512
    private const val WIN_LENGTH = 400 // 25ms @ 16kHz
    private const val HOP_LENGTH = 160 // 10ms @ 16kHz
    private const val N_MELS = 80

    fun pcm16ToNormalizedFloat(pcm: ShortArray, count: Int = pcm.size): FloatArray {
        val len = count.coerceIn(0, pcm.size)
        return FloatArray(len) { i -> (pcm[i].toFloat() / 32768f).coerceIn(-1f, 1f) }
    }

    fun pcm16BytesToNormalizedFloat(pcmBytes: ByteArray): FloatArray {
        val samples = pcmBytes.size / 2
        val out = FloatArray(samples)
        for (i in 0 until samples) {
            val lo = pcmBytes[i * 2].toInt() and 0xFF
            val hi = pcmBytes[i * 2 + 1].toInt()
            val sample = ((hi shl 8) or lo).toShort()
            out[i] = (sample.toFloat() / 32768f).coerceIn(-1f, 1f)
        }
        return out
    }

    fun resampleTo16kHz(samples: FloatArray, srcSampleRateHz: Int): FloatArray {
        if (srcSampleRateHz <= 0 || srcSampleRateHz == TARGET_SAMPLE_RATE_HZ || samples.isEmpty()) {
            return samples
        }
        val ratio = srcSampleRateHz.toDouble() / TARGET_SAMPLE_RATE_HZ.toDouble()
        val outLen = max(1, (samples.size / ratio).toInt())
        val out = FloatArray(outLen)
        for (i in 0 until outLen) {
            val srcPos = i * ratio
            val idx0 = srcPos.toInt().coerceIn(0, samples.lastIndex)
            val idx1 = min(idx0 + 1, samples.lastIndex)
            val frac = (srcPos - idx0).toFloat()
            out[i] = samples[idx0] * (1f - frac) + samples[idx1] * frac
        }
        return out
    }

    fun computeRms(samples: FloatArray): Float {
        if (samples.isEmpty()) return 0f
        var sumSq = 0.0
        for (s in samples) sumSq += (s * s).toDouble()
        return sqrt(sumSq / samples.size).toFloat()
    }

    fun l2Normalize(vec: FloatArray): FloatArray {
        if (vec.isEmpty()) return FloatArray(0)
        var normSq = 0.0
        for (v in vec) normSq += (v * v).toDouble()
        val norm = sqrt(normSq).toFloat()
        if (norm <= 1e-8f) return FloatArray(vec.size)
        return FloatArray(vec.size) { i -> vec[i] / norm }
    }

    fun cosineSimilarity(a: FloatArray, b: FloatArray): Float {
        if (a.isEmpty() || b.isEmpty() || a.size != b.size) return 0f
        var dot = 0.0
        var normA = 0.0
        var normB = 0.0
        for (i in a.indices) {
            val av = a[i].toDouble()
            val bv = b[i].toDouble()
            dot += av * bv
            normA += av * av
            normB += bv * bv
        }
        val denom = sqrt(normA) * sqrt(normB)
        if (denom <= 1e-8) return 0f
        return (dot / denom).toFloat().coerceIn(-1f, 1f)
    }

    fun computeCentroidEmbedding(embeddings: List<FloatArray>): FloatArray? {
        val valid = embeddings.filter { it.isNotEmpty() }
        if (valid.isEmpty()) return null
        val dim = valid.first().size
        val sameDim = valid.filter { it.size == dim }
        if (sameDim.isEmpty()) return null

        val sum = FloatArray(dim)
        for (emb in sameDim) {
            val unit = l2Normalize(emb)
            for (i in 0 until dim) sum[i] += unit[i]
        }
        val count = sameDim.size.toFloat()
        for (i in 0 until dim) sum[i] /= count
        return l2Normalize(sum)
    }

    fun computeBestMatchSimilarity(
        candidate: FloatArray,
        ownerCentroid: FloatArray,
        ownerSamples: List<FloatArray>
    ): Float {
        if (candidate.isEmpty() || ownerCentroid.isEmpty() || candidate.size != ownerCentroid.size) return 0f
        val centroidSim = cosineSimilarity(candidate, ownerCentroid)
        val bestSampleSim = ownerSamples
            .filter { it.size == candidate.size }
            .maxOfOrNull { cosineSimilarity(candidate, it) }
            ?: centroidSim
        // Require strong alignment: weighted blend prevents single noisy sample from opening gate
        return (centroidSim * 0.60f + bestSampleSim * 0.40f).coerceIn(-1f, 1f)
    }

    fun validateEnrollmentConsistency(samples: List<FloatArray>, expectedDim: Int? = null): Boolean {
        if (samples.isEmpty()) return false
        val dim = expectedDim ?: samples.first().size
        if (dim <= 0) return false
        return samples.all { it.size == dim }
    }

    fun evaluateScore(
        similarity: Float,
        strictness: GuardianStrictness,
        speechDurationMs: Long,
        usedNeuralOnnx: Boolean,
        minSpeechDurationMs: Long = MIN_SPEECH_DURATION_MS
    ): VerificationResult {
        if (speechDurationMs < minSpeechDurationMs) {
            return VerificationResult(
                isOwner = false,
                score = similarity,
                speechDurationMs = speechDurationMs,
                usedNeuralOnnx = usedNeuralOnnx,
                reason = "Speech too short (${speechDurationMs}ms < ${minSpeechDurationMs}ms)"
            )
        }
        val allowed = similarity >= strictness.threshold
        return VerificationResult(
            isOwner = allowed,
            score = similarity,
            speechDurationMs = speechDurationMs,
            usedNeuralOnnx = usedNeuralOnnx,
            reason = if (allowed) {
                "Owner verified (${(similarity * 100).toInt()}% >= ${(strictness.threshold * 100).toInt()}%)"
            } else {
                "Non-owner blocked (${(similarity * 100).toInt()}% < ${(strictness.threshold * 100).toInt()}%)"
            }
        )
    }

    fun checkEnrollmentSampleQuality(
        speechSamples: FloatArray,
        sampleRateHz: Int = TARGET_SAMPLE_RATE_HZ
    ): EnrollmentQualityCheck {
        val durationMs = (speechSamples.size * 1000L) / max(1, sampleRateHz)
        val rms = computeRms(speechSamples)
        return when {
            durationMs < MIN_SPEECH_DURATION_MS -> EnrollmentQualityCheck(
                passed = false,
                speechDurationMs = durationMs,
                rmsEnergy = rms,
                reason = "Sample too short (${durationMs}ms). Please speak clearly for 2-4 seconds."
            )
            rms < MIN_RMS_ENERGY -> EnrollmentQualityCheck(
                passed = false,
                speechDurationMs = durationMs,
                rmsEnergy = rms,
                reason = "Audio too quiet or silent. Speak closer to the microphone."
            )
            else -> EnrollmentQualityCheck(
                passed = true,
                speechDurationMs = durationMs,
                rmsEnergy = rms,
                reason = "Good quality (${durationMs / 1000f}s)"
            )
        }
    }

    /**
     * Energy-based speech segment isolation fallback when Silero VAD ONNX is not loaded.
     */
    fun isolateSpeechByEnergy(
        samples: FloatArray,
        sampleRateHz: Int = TARGET_SAMPLE_RATE_HZ,
        minRms: Float = 0.010f
    ): FloatArray {
        if (samples.isEmpty()) return FloatArray(0)
        val frameSize = (sampleRateHz * 32) / 1000 // 512 samples @ 16kHz
        if (samples.size < frameSize) return samples
        val activeFrames = ArrayList<FloatArray>()
        var offset = 0
        while (offset + frameSize <= samples.size) {
            var sumSq = 0.0
            for (i in 0 until frameSize) {
                val v = samples[offset + i]
                sumSq += (v * v).toDouble()
            }
            val rms = sqrt(sumSq / frameSize).toFloat()
            if (rms >= minRms) {
                activeFrames.add(samples.copyOfRange(offset, offset + frameSize))
            }
            offset += frameSize
        }
        if (activeFrames.isEmpty()) return FloatArray(0)
        val out = FloatArray(activeFrames.size * frameSize)
        var pos = 0
        for (f in activeFrames) {
            f.copyInto(out, pos)
            pos += frameSize
        }
        return out
    }

    /**
     * Extracts 80-band log-Mel features [80][T] normalized per-band for NeMo TitaNet-Small ONNX.
     */
    fun extractLogMelFeatures80(samples: FloatArray): Array<FloatArray> {
        if (samples.size < WIN_LENGTH) return Array(N_MELS) { FloatArray(0) }
        val numFrames = ((samples.size - WIN_LENGTH) / HOP_LENGTH) + 1
        val out = Array(N_MELS) { FloatArray(numFrames) }

        val hann = FloatArray(WIN_LENGTH) { n ->
            (0.5 - 0.5 * cos(2.0 * PI * n / (WIN_LENGTH - 1))).toFloat()
        }
        val melFilters = buildMelFilterbank(N_MELS, N_FFT, TARGET_SAMPLE_RATE_HZ)
        val re = DoubleArray(N_FFT)
        val im = DoubleArray(N_FFT)

        for (t in 0 until numFrames) {
            val start = t * HOP_LENGTH
            re.fill(0.0)
            im.fill(0.0)
            for (i in 0 until WIN_LENGTH) {
                val cur = samples[start + i]
                val prev = if (start + i > 0) samples[start + i - 1] else 0f
                re[i] = ((cur - 0.97f * prev) * hann[i]).toDouble()
            }
            fftRadix2(re, im)
            val powerBins = DoubleArray(N_FFT / 2 + 1) { k -> re[k] * re[k] + im[k] * im[k] }
            for (m in 0 until N_MELS) {
                var energy = 1e-10
                val filter = melFilters[m]
                for (k in filter.indices) energy += powerBins[k] * filter[k]
                out[m][t] = ln(energy).toFloat()
            }
        }
        // Per-feature CMVN normalization
        for (m in 0 until N_MELS) {
            var mean = 0.0
            for (t in 0 until numFrames) mean += out[m][t]
            mean /= numFrames
            var variance = 0.0
            for (t in 0 until numFrames) {
                val d = out[m][t] - mean
                variance += d * d
            }
            val std = sqrt(variance / max(1, numFrames)) + 1e-5
            for (t in 0 until numFrames) {
                out[m][t] = ((out[m][t] - mean) / std).toFloat()
            }
        }
        return out
    }

    private fun hzToMel(hz: Double): Double = 2595.0 * kotlin.math.log10(1.0 + hz / 700.0)
    private fun melToHz(mel: Double): Double = 700.0 * (Math.pow(10.0, mel / 2595.0) - 1.0)

    private fun buildMelFilterbank(numMels: Int, nFft: Int, sampleRate: Int): Array<DoubleArray> {
        val nBins = nFft / 2 + 1
        val lowMel = hzToMel(0.0)
        val highMel = hzToMel(sampleRate / 2.0)
        val melPoints = DoubleArray(numMels + 2) { i ->
            lowMel + i * (highMel - lowMel) / (numMels + 1)
        }
        val binPoints = IntArray(numMels + 2) { i ->
            ((nFft + 1) * melToHz(melPoints[i]) / sampleRate).toInt().coerceIn(0, nBins - 1)
        }
        return Array(numMels) { m ->
            val filter = DoubleArray(nBins)
            val left = binPoints[m]
            val center = binPoints[m + 1]
            val right = binPoints[m + 2]
            for (k in left until center) {
                if (center > left) filter[k] = (k - left).toDouble() / (center - left)
            }
            for (k in center..right) {
                if (right > center) filter[k] = (right - k).toDouble() / (right - center)
            }
            filter
        }
    }

    private fun fftRadix2(re: DoubleArray, im: DoubleArray) {
        val n = re.size
        var j = 0
        for (i in 1 until n) {
            var bit = n shr 1
            while (j and bit != 0) {
                j = j xor bit
                bit = bit shr 1
            }
            j = j xor bit
            if (i < j) {
                val tr = re[i]; re[i] = re[j]; re[j] = tr
                val ti = im[i]; im[i] = im[j]; im[j] = ti
            }
        }
        var len = 2
        while (len <= n) {
            val ang = -2.0 * PI / len
            val wlenRe = cos(ang)
            val wlenIm = sin(ang)
            var i = 0
            while (i < n) {
                var wRe = 1.0
                var wIm = 0.0
                for (k in 0 until len / 2) {
                    val uRe = re[i + k]
                    val uIm = im[i + k]
                    val vRe = re[i + k + len / 2] * wRe - im[i + k + len / 2] * wIm
                    val vIm = re[i + k + len / 2] * wIm + im[i + k + len / 2] * wRe
                    re[i + k] = uRe + vRe
                    im[i + k] = uIm + vIm
                    re[i + k + len / 2] = uRe - vRe
                    im[i + k + len / 2] = uIm - vIm
                    val nextWRe = wRe * wlenRe - wIm * wlenIm
                    wIm = wRe * wlenIm + wIm * wlenRe
                    wRe = nextWRe
                }
                i += len
            }
            len = len shl 1
        }
    }
}
