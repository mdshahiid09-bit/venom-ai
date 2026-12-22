package com.venomai.free.voiceguardian

import ai.onnxruntime.OnnxTensor
import android.util.Log
import com.venomai.free.data.live.SpeakerEmbeddingEngine
import java.nio.FloatBuffer
import java.nio.LongBuffer
import kotlin.math.max

/**
 * On-device Voice Guardian speaker verification engine.
 *
 * Pipeline:
 * 1. Normalize 16kHz mono PCM to FloatArray (-1.0f..1.0f), resampling if device rate != 16kHz.
 * 2. Isolate speech using Silero VAD ONNX (`silero_vad.onnx`) or energy-VAD fallback.
 * 3. Enforce >= 1.2s valid speech guard.
 * 4. Extract L2-normalized embedding via NVIDIA NeMo TitaNet-Small (`nemo_en_titanet_small.onnx`)
 *    or safe fallback to Venom AI's pure-Kotlin SpeakerEmbeddingEngine (56-dim MFCC) if models
 *    are not downloaded yet.
 * 5. Compute Cosine Similarity against enrolled owner embedding from VoiceProfileStore.
 */
class VoiceGuardianEngine(
    private val assetManager: ModelAssetManager,
    private val profileStore: VoiceProfileStore
) {

    @Volatile var lastRuntimeError: String? = null
        private set

    fun isGateActive(): Boolean = profileStore.isGuardianEnabled() && profileStore.hasEnrolledVoice()

    fun currentThreshold(): Float = profileStore.getStrictnessLevel().threshold

    fun evaluateEnrollmentPcm16Bytes(
        pcmBytes: ByteArray,
        sampleRateHz: Int = VoiceGuardianMath.TARGET_SAMPLE_RATE_HZ,
        expectedNeuralMode: Boolean? = null
    ): Pair<EnrollmentQualityCheck, Pair<FloatArray?, Boolean>> {
        val rawFloat = VoiceGuardianMath.pcm16BytesToNormalizedFloat(pcmBytes)
        val audio16k = VoiceGuardianMath.resampleTo16kHz(rawFloat, sampleRateHz)
        val speech = isolateSpeech(audio16k)
        val quality = VoiceGuardianMath.checkEnrollmentSampleQuality(speech)
        if (!quality.passed) {
            return quality to (null to false)
        }
        val tryNeural = expectedNeuralMode ?: true
        if (tryNeural) {
            val neural = extractNeuralEmbedding(speech)
            if (neural != null && neural.isNotEmpty()) {
                return quality to (VoiceGuardianMath.l2Normalize(neural) to true)
            }
            if (expectedNeuralMode == true) {
                return EnrollmentQualityCheck(
                    passed = false,
                    speechDurationMs = quality.speechDurationMs,
                    rmsEnergy = quality.rmsEnergy,
                    reason = "TitaNet ONNX failed on this sample (${lastRuntimeError ?: "runtime error"}). Please retry so all 5 samples match."
                ) to (null to false)
            }
        }
        if (expectedNeuralMode == false || expectedNeuralMode == null) {
            // Use the exact same speech-isolated PCM16 representation as runtime verification (1-to-1 MFCC parity)
            val speechBytes = floatToPcm16LeBytes(speech)
            val mfcc = SpeakerEmbeddingEngine.extractEmbedding(speechBytes, speechBytes.size)
            if (mfcc != null) {
                return quality to (VoiceGuardianMath.l2Normalize(mfcc) to false)
            }
        }
        return EnrollmentQualityCheck(
            passed = false,
            speechDurationMs = quality.speechDurationMs,
            rmsEnergy = quality.rmsEnergy,
            reason = "Could not extract voiceprint features. Please try speaking again."
        ) to (null to false)
    }

    fun extractEmbeddingFromPcm16(
        pcm: ShortArray,
        sampleRateHz: Int = VoiceGuardianMath.TARGET_SAMPLE_RATE_HZ
    ): Pair<FloatArray?, Boolean> {
        val rawFloat = VoiceGuardianMath.pcm16ToNormalizedFloat(pcm)
        val audio16k = VoiceGuardianMath.resampleTo16kHz(rawFloat, sampleRateHz)
        val speech = isolateSpeech(audio16k)
        val neural = extractNeuralEmbedding(speech)
        if (neural != null && neural.isNotEmpty()) {
            return VoiceGuardianMath.l2Normalize(neural) to true
        }
        // Safe fallback to existing MFCC SpeakerEmbeddingEngine when ONNX models aren't downloaded yet
        val fallbackBytes = floatToPcm16LeBytes(speech)
        val mfcc = SpeakerEmbeddingEngine.extractEmbedding(fallbackBytes, fallbackBytes.size)
        return (mfcc?.let { VoiceGuardianMath.l2Normalize(it) }) to false
    }

    fun verifyPcm16(
        pcm: ShortArray,
        sampleRateHz: Int = VoiceGuardianMath.TARGET_SAMPLE_RATE_HZ,
        minSpeechDurationMs: Long = VoiceGuardianMath.MIN_SPEECH_DURATION_MS
    ): VerificationResult {
        val ownerEmbedding = profileStore.getOwnerEmbedding()
            ?: return VerificationResult(
                isOwner = true,
                score = 1f,
                speechDurationMs = 0L,
                usedNeuralOnnx = false,
                reason = "No owner voice enrolled (pass-through)"
            )
        val rawFloat = VoiceGuardianMath.pcm16ToNormalizedFloat(pcm)
        return verifyNormalizedFloat(rawFloat, sampleRateHz, ownerEmbedding, minSpeechDurationMs)
    }

    fun verifyPcm16Bytes(
        pcmBytes: ByteArray,
        sampleRateHz: Int = VoiceGuardianMath.TARGET_SAMPLE_RATE_HZ,
        minSpeechDurationMs: Long = VoiceGuardianMath.MIN_SPEECH_DURATION_MS
    ): VerificationResult {
        val ownerEmbedding = profileStore.getOwnerEmbedding()
            ?: return VerificationResult(
                isOwner = true,
                score = 1f,
                speechDurationMs = 0L,
                usedNeuralOnnx = false,
                reason = "No owner voice enrolled (pass-through)"
            )
        val rawFloat = VoiceGuardianMath.pcm16BytesToNormalizedFloat(pcmBytes)
        return verifyNormalizedFloat(rawFloat, sampleRateHz, ownerEmbedding, minSpeechDurationMs)
    }

    private fun verifyNormalizedFloat(
        rawFloat: FloatArray,
        sampleRateHz: Int,
        ownerEmbedding: FloatArray,
        minSpeechDurationMs: Long
    ): VerificationResult {
        val audio16k = VoiceGuardianMath.resampleTo16kHz(rawFloat, sampleRateHz)
        var speech = isolateSpeech(audio16k, speechThreshold = SILERO_RUNTIME_SPEECH_THRESHOLD)
        var speechDurationMs = (speech.size * 1000L) / VoiceGuardianMath.TARGET_SAMPLE_RATE_HZ
        // If aggressive VAD stripped soft syllables on a short live window despite clear audio energy, fall back to gentler energy isolation.
        if (speechDurationMs < minSpeechDurationMs && VoiceGuardianMath.computeRms(audio16k) >= 0.006f) {
            val gentler = VoiceGuardianMath.isolateSpeechByEnergy(
                samples = audio16k,
                sampleRateHz = VoiceGuardianMath.TARGET_SAMPLE_RATE_HZ,
                minRms = 0.006f
            )
            val gentlerMs = (gentler.size * 1000L) / VoiceGuardianMath.TARGET_SAMPLE_RATE_HZ
            if (gentlerMs > speechDurationMs) {
                speech = gentler
                speechDurationMs = gentlerMs
            }
        }
        val strictness = profileStore.getStrictnessLevel()

        if (speechDurationMs < minSpeechDurationMs) {
            val shortRes = VoiceGuardianMath.evaluateScore(
                similarity = 0f,
                strictness = strictness,
                speechDurationMs = speechDurationMs,
                usedNeuralOnnx = profileStore.isNeuralEmbedding(),
                minSpeechDurationMs = minSpeechDurationMs
            )
            Log.d(TAG, "Runtime window too short: ${shortRes.reason}")
            return shortRes
        }

        val expectNeural = profileStore.isNeuralEmbedding()
        val candidate: FloatArray?
        val usedNeural: Boolean

        if (expectNeural) {
            val neural = extractNeuralEmbedding(speech)
            if (neural != null && neural.size == ownerEmbedding.size) {
                candidate = VoiceGuardianMath.l2Normalize(neural)
                usedNeural = true
            } else {
                // STRICT FAIL-CLOSED: When Owner Mode is ON, never allow unverified audio through on ONNX failure
                val err = lastRuntimeError ?: assetManager.getLastLoadError() ?: "ONNX session unavailable"
                return VerificationResult(
                    isOwner = false,
                    score = 0f,
                    speechDurationMs = speechDurationMs,
                    usedNeuralOnnx = false,
                    reason = "Blocked (Owner Mode fail-safe: $err)"
                )
            }
        } else {
            val pcmBytes = floatToPcm16LeBytes(speech)
            candidate = SpeakerEmbeddingEngine.extractEmbedding(pcmBytes, pcmBytes.size)
                ?.let { VoiceGuardianMath.l2Normalize(it) }
            usedNeural = false
        }

        if (candidate == null || candidate.size != ownerEmbedding.size) {
            return VerificationResult(
                isOwner = false,
                score = 0f,
                speechDurationMs = speechDurationMs,
                usedNeuralOnnx = usedNeural,
                reason = "Blocked (could not extract valid speaker embedding)"
            )
        }

        val enrolledSamples = profileStore.getOwnerSampleEmbeddings()
        val similarity = VoiceGuardianMath.computeBestMatchSimilarity(
            candidate = candidate,
            ownerCentroid = ownerEmbedding,
            ownerSamples = enrolledSamples
        )
        val result = VoiceGuardianMath.evaluateScore(
            similarity = similarity,
            strictness = strictness,
            speechDurationMs = speechDurationMs,
            usedNeuralOnnx = usedNeural,
            minSpeechDurationMs = minSpeechDurationMs
        )
        if (!result.isOwner) {
            Log.w(TAG, "Blocked speaker: ${result.reason} (neural=$usedNeural, dur=${speechDurationMs}ms)")
        }
        return result
    }

    fun isolateSpeech(
        audio16k: FloatArray,
        speechThreshold: Float = SILERO_SPEECH_THRESHOLD
    ): FloatArray {
        val env = assetManager.getOrCreateEnvironment()
        val vad = assetManager.getOrCreateVadSession()
        if (env == null || vad == null || audio16k.size < SILERO_WINDOW_SAMPLES) {
            return VoiceGuardianMath.isolateSpeechByEnergy(audio16k)
        }
        return try {
            val inputNames = vad.inputNames
            val active = ArrayList<FloatArray>()
            var state = FloatArray(2 * 1 * 128) // Silero v5 state [2, 1, 128]
            val srTensor = OnnxTensor.createTensor(env, LongBuffer.wrap(longArrayOf(16000L)), longArrayOf())
            try {
                var offset = 0
                while (offset + SILERO_WINDOW_SAMPLES <= audio16k.size) {
                    val chunk = audio16k.copyOfRange(offset, offset + SILERO_WINDOW_SAMPLES)
                    val inputTensor = OnnxTensor.createTensor(
                        env,
                        FloatBuffer.wrap(chunk),
                        longArrayOf(1L, SILERO_WINDOW_SAMPLES.toLong())
                    )
                    val stateTensor = OnnxTensor.createTensor(
                        env,
                        FloatBuffer.wrap(state),
                        longArrayOf(2L, 1L, 128L)
                    )
                    try {
                        val feeds = LinkedHashMap<String, OnnxTensor>()
                        val audioKey = inputNames.firstOrNull { it.contains("input", ignoreCase = true) } ?: "input"
                        feeds[audioKey] = inputTensor
                        inputNames.firstOrNull { it.equals("sr", ignoreCase = true) }?.let { feeds[it] = srTensor }
                        inputNames.firstOrNull { it.contains("state", ignoreCase = true) }?.let { feeds[it] = stateTensor }

                        vad.run(feeds).use { result ->
                            val prob = extractFirstFloat(result[0].value)
                            if (result.size() > 1) {
                                flattenFloatTensor(result[1].value)?.let { nextState ->
                                    if (nextState.size == state.size) state = nextState
                                }
                            }
                            if (prob >= speechThreshold) {
                                active.add(chunk)
                            }
                        }
                    } finally {
                        inputTensor.close()
                        stateTensor.close()
                    }
                    offset += SILERO_WINDOW_SAMPLES
                }
            } finally {
                srTensor.close()
            }
            if (active.isEmpty()) {
                FloatArray(0)
            } else {
                val out = FloatArray(active.size * SILERO_WINDOW_SAMPLES)
                var pos = 0
                for (c in active) {
                    c.copyInto(out, pos)
                    pos += SILERO_WINDOW_SAMPLES
                }
                out
            }
        } catch (t: Throwable) {
            lastRuntimeError = "Silero VAD fallback: ${t.javaClass.simpleName}"
            VoiceGuardianMath.isolateSpeechByEnergy(audio16k)
        }
    }

    private fun extractNeuralEmbedding(speech16k: FloatArray): FloatArray? {
        val env = assetManager.getOrCreateEnvironment() ?: return null
        val session = assetManager.getOrCreateSpeakerSession() ?: return null
        if (speech16k.size < 2240) return null // ~140ms min for short streaming windows

        return try {
            // Cap to 12 seconds max to stay fast & well within TitaNet frame bounds
            val capped = if (speech16k.size > 16000 * 12) speech16k.copyOfRange(0, 16000 * 12) else speech16k
            val mels = VoiceGuardianMath.extractLogMelFeatures80(capped)
            val numFrames = mels.firstOrNull()?.size ?: return null
            if (numFrames <= 0) return null

            // NeMo TitaNet-Small ONNX expects [1, 80, T] + optional length [1]
            val flat = FloatArray(mels.size * numFrames)
            var idx = 0
            for (m in mels.indices) {
                for (t in 0 until numFrames) {
                    flat[idx++] = mels[m][t]
                }
            }
            val inputNames = session.inputNames.toList()
            val featTensor = OnnxTensor.createTensor(
                env,
                FloatBuffer.wrap(flat),
                longArrayOf(1L, mels.size.toLong(), numFrames.toLong())
            )
            val lenTensor = OnnxTensor.createTensor(
                env,
                LongBuffer.wrap(longArrayOf(numFrames.toLong())),
                longArrayOf(1L)
            )
            try {
                val feeds = LinkedHashMap<String, OnnxTensor>()
                val featKey = inputNames.firstOrNull { !it.contains("len", ignoreCase = true) } ?: inputNames.first()
                feeds[featKey] = featTensor
                inputNames.firstOrNull { it.contains("len", ignoreCase = true) }?.let { feeds[it] = lenTensor }
                session.run(feeds).use { res ->
                    // TitaNet outputs [logits, embs] or [embs] — prefer the embedding tensor (size 192)
                    var best: FloatArray? = null
                    for (i in 0 until res.size()) {
                        val vec = flattenFloatTensor(res[i].value)
                        if (vec != null && vec.size in 64..512) {
                            best = vec
                        }
                    }
                    best ?: flattenFloatTensor(res[max(0, res.size() - 1)].value)
                }?.also { lastRuntimeError = null }
            } finally {
                featTensor.close()
                lenTensor.close()
            }
        } catch (t: Throwable) {
            lastRuntimeError = "TitaNet error: ${t.javaClass.simpleName}: ${t.localizedMessage ?: "inference failed"}"
            null
        }
    }

    private fun extractFirstFloat(value: Any?): Float = when (value) {
        is Float -> value
        is FloatArray -> value.firstOrNull() ?: 0f
        is Array<*> -> extractFirstFloat(value.firstOrNull())
        else -> 0f
    }

    private fun flattenFloatTensor(value: Any?): FloatArray? {
        val out = ArrayList<Float>()
        fun walk(v: Any?) {
            when (v) {
                is Float -> out.add(v)
                is FloatArray -> for (f in v) out.add(f)
                is Array<*> -> for (el in v) walk(el)
            }
        }
        walk(value)
        return if (out.isEmpty()) null else out.toFloatArray()
    }

    private fun floatToPcm16LeBytes(samples: FloatArray): ByteArray {
        val out = ByteArray(samples.size * 2)
        for (i in samples.indices) {
            val s = (samples[i] * 32767f).toInt().coerceIn(-32768, 32767)
            out[i * 2] = (s and 0xFF).toByte()
            out[i * 2 + 1] = ((s shr 8) and 0xFF).toByte()
        }
        return out
    }

    fun release() {
        assetManager.release()
    }

    companion object {
        private const val TAG = "VoiceGuardian"
        private const val SILERO_WINDOW_SAMPLES = 512 // 32ms @ 16kHz
        private const val SILERO_SPEECH_THRESHOLD = 0.50f
        private const val SILERO_RUNTIME_SPEECH_THRESHOLD = 0.35f
    }
}
