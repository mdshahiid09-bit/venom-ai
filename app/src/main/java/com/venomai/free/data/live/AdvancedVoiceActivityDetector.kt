package com.venomai.free.data.live

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/**
 * Configurable parameters for adaptive Voice Activity Detection & Smart Barge-In.
 * All frame durations assume 40ms PCM chunks at 16 kHz (640 samples / 1280 bytes).
 */
data class VadConfig(
    val sampleRateHz: Int = 16000,
    val bargeInConfidenceThreshold: Float = 0.62f,
    val listeningConfidenceThreshold: Float = 0.44f,
    val bargeInMinConsecutiveFrames: Int = 4, // 4 * 40ms = 160ms sustained speech to confirm barge-in
    val listeningMinConsecutiveFrames: Int = 2, // 2 * 40ms = 80ms onset for idle listening
    val listeningHangoverFrames: Int = 8, // 8 * 40ms = 320ms speech offset hangover
    val bargeInSnrMultiplierAec: Float = 2.6f,
    val bargeInSnrMultiplierNoAec: Float = 3.6f,
    val minBargeInRmsAec: Float = 0.11f,
    val minBargeInRmsNoAec: Float = 0.22f,
    val maxImpulseCrestFactor: Float = 5.6f, // Coughs, claps, sneezes & mic taps spike above this
    val noiseFloorAlpha: Float = 0.035f
)

data class VadFrameAnalysis(
    val rms: Float,
    val noiseFloor: Float,
    val snrRatio: Float,
    val voiceBandRatio: Float,
    val zeroCrossingRate: Float,
    val crestFactor: Float,
    val speechConfidence: Float,
    val isTransientImpulse: Boolean,
    val isSpeechCandidate: Boolean
)

/**
 * Real-time DSP Voice Activity Detector designed for 16 kHz 16-bit mono PCM.
 * Combines:
 *  - Adaptive exponential-moving-average (EMA) ambient noise floor estimation
 *  - Signal-to-noise ratio (SNR) scoring
 *  - 1st-order 300 Hz – 3400 Hz voice-band energy ratio (rejects low thumps & high hiss/sneezes)
 *  - Zero-crossing rate (ZCR) vocal range check
 *  - Peak-to-RMS crest factor transient impulse detector (rejects coughs, claps, door slams)
 */
class AdvancedVoiceActivityDetector(
    private val config: VadConfig = VadConfig()
) {
    // Persistent filter state across frames for continuous 300-3400 Hz voice-band extraction
    private var hpPrevInput = 0f
    private var hpPrevOutput = 0f
    private var lpPrevOutput = 0f

    // Adaptive ambient noise floor (normalized 0f..1f)
    private var noiseFloor = 0.025f
    private var prevFrameRms = 0f

    // Filter coefficients for 16 kHz:
    // High-pass ~260 Hz: alpha = 1 / (1 + 2*pi*fc/fs) ≈ 0.907
    // Low-pass  ~3400 Hz: alpha = (2*pi*fc/fs) / (1 + 2*pi*fc/fs) ≈ 0.572
    private val hpAlpha = 0.907f
    private val lpAlpha = 0.572f

    fun reset() {
        hpPrevInput = 0f
        hpPrevOutput = 0f
        lpPrevOutput = 0f
        noiseFloor = 0.025f
        prevFrameRms = 0f
    }

    fun analyzeFrame(
        pcm16Le: ByteArray,
        length: Int,
        isPlaybackActive: Boolean,
        aecActive: Boolean
    ): VadFrameAnalysis {
        val sampleCount = length / 2
        if (sampleCount <= 0) {
            return VadFrameAnalysis(
                rms = 0f,
                noiseFloor = noiseFloor,
                snrRatio = 0f,
                voiceBandRatio = 0f,
                zeroCrossingRate = 0f,
                crestFactor = 0f,
                speechConfidence = 0f,
                isTransientImpulse = false,
                isSpeechCandidate = false
            )
        }

        var fullEnergySum = 0.0
        var voiceEnergySum = 0.0
        var peakAbs = 0f
        var zeroCrossings = 0
        var prevSample = 0f

        var i = 0
        var idx = 0
        while (i + 1 < length) {
            val low = pcm16Le[i].toInt() and 0xFF
            val high = pcm16Le[i + 1].toInt()
            val sample = ((high shl 8) or low).toFloat()
            val absVal = abs(sample)
            if (absVal > peakAbs) peakAbs = absVal

            fullEnergySum += (sample * sample).toDouble()

            if (idx > 0 && ((sample >= 0f && prevSample < 0f) || (sample < 0f && prevSample >= 0f))) {
                zeroCrossings++
            }
            prevSample = sample

            // 1st-order high-pass (~260 Hz) followed by 1st-order low-pass (~3400 Hz)
            val hp = hpAlpha * (hpPrevOutput + sample - hpPrevInput)
            hpPrevInput = sample
            hpPrevOutput = hp
            val bp = lpPrevOutput + lpAlpha * (hp - lpPrevOutput)
            lpPrevOutput = bp
            voiceEnergySum += (bp * bp).toDouble()

            i += 2
            idx++
        }

        val rawRms = sqrt(fullEnergySum / sampleCount).toFloat()
        val normRms = (rawRms / 8000f).coerceIn(0f, 1f)
        val voiceRms = sqrt(voiceEnergySum / sampleCount).toFloat()
        val voiceBandRatio = if (rawRms > 1f) (voiceRms / rawRms).coerceIn(0f, 1.2f) else 0f
        val zcr = (zeroCrossings.toFloat() / sampleCount.toFloat()).coerceIn(0f, 1f)
        val crestFactor = if (rawRms > 1f) (peakAbs / rawRms) else 0f

        // Detect sudden sharp transient impulses (coughs, sneezes, claps, mic bumps)
        val suddenSpike = prevFrameRms > 0f && (normRms > prevFrameRms * 5.2f) && (crestFactor > 4.8f)
        val isTransientImpulse = (crestFactor > config.maxImpulseCrestFactor) ||
            suddenSpike ||
            (zcr > 0.44f && voiceBandRatio < 0.48f)

        val effectiveFloor = max(noiseFloor, 0.012f)
        val snrRatio = normRms / effectiveFloor

        // Compute multi-feature speech confidence (0f..1f)
        val snrScore = ((snrRatio - 1.35f) / 2.4f).coerceIn(0f, 1f)
        val voiceBandScore = ((voiceBandRatio - 0.30f) / 0.38f).coerceIn(0f, 1f)
        val zcrScore = when {
            zcr in 0.035f..0.28f -> 1.0f
            zcr in 0.02f..0.36f -> 0.65f
            zcr in 0.36f..0.44f -> 0.25f
            else -> 0.0f
        }
        val impulsePenalty = if (isTransientImpulse) 0.45f else 0f

        val rawConfidence = (
            snrScore * 0.42f +
                voiceBandScore * 0.34f +
                zcrScore * 0.24f -
                impulsePenalty
            ).coerceIn(0f, 1f)

        // Adapt ambient noise floor ONLY when playback is idle and frame is not strong speech
        if (!isPlaybackActive && rawConfidence < 0.38f && !isTransientImpulse) {
            val alpha = if (normRms < noiseFloor) config.noiseFloorAlpha * 1.5f else config.noiseFloorAlpha
            noiseFloor = (noiseFloor * (1f - alpha) + normRms * alpha).coerceIn(0.010f, 0.18f)
        }

        prevFrameRms = normRms

        val isSpeechCandidate = if (isPlaybackActive) {
            val minRms = if (aecActive) config.minBargeInRmsAec else config.minBargeInRmsNoAec
            val snrReq = if (aecActive) config.bargeInSnrMultiplierAec else config.bargeInSnrMultiplierNoAec
            !isTransientImpulse &&
                rawConfidence >= config.bargeInConfidenceThreshold &&
                normRms >= max(minRms, effectiveFloor * snrReq)
        } else {
            !isTransientImpulse &&
                rawConfidence >= config.listeningConfidenceThreshold &&
                normRms >= max(0.028f, effectiveFloor * 1.65f)
        }

        return VadFrameAnalysis(
            rms = normRms,
            noiseFloor = effectiveFloor,
            snrRatio = snrRatio,
            voiceBandRatio = min(voiceBandRatio, 1f),
            zeroCrossingRate = zcr,
            crestFactor = crestFactor,
            speechConfidence = rawConfidence,
            isTransientImpulse = isTransientImpulse,
            isSpeechCandidate = isSpeechCandidate
        )
    }
}
