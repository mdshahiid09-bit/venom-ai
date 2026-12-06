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
    val bargeInConfidenceThreshold: Float = 0.66f,
    val listeningConfidenceThreshold: Float = 0.44f,
    val bargeInMinConsecutiveFrames: Int = 5, // 5 * 40ms = 200ms sustained voiced speech to confirm barge-in
    val bargeInMinVoicedFrames: Int = 3, // At least 3 of 5 frames must show true human vocal-cord pitch periodicity
    val minVoicingScoreForBargeIn: Float = 0.44f, // Coughs/sneezes are aperiodic (<0.32); vowels/speech are >=0.45..0.88
    val listeningMinConsecutiveFrames: Int = 2, // 2 * 40ms = 80ms onset for idle listening
    val listeningHangoverFrames: Int = 8, // 8 * 40ms = 320ms speech offset hangover
    val bargeInSnrMultiplierAec: Float = 2.8f,
    val bargeInSnrMultiplierNoAec: Float = 3.8f,
    val minBargeInRmsAec: Float = 0.12f,
    val minBargeInRmsNoAec: Float = 0.23f,
    val maxImpulseCrestFactor: Float = 4.7f, // Tightened to catch explosive coughs, sneezes & mic taps
    val noiseFloorAlpha: Float = 0.035f
)

data class VadFrameAnalysis(
    val rms: Float,
    val noiseFloor: Float,
    val snrRatio: Float,
    val voiceBandRatio: Float,
    val zeroCrossingRate: Float,
    val crestFactor: Float,
    val voicingScore: Float,
    val speechConfidence: Float,
    val isTransientImpulse: Boolean,
    val isVoicedSpeech: Boolean,
    val isSpeechCandidate: Boolean
)

/**
 * Real-time DSP Voice Activity Detector designed for 16 kHz 16-bit mono PCM.
 * Combines:
 *  - Adaptive exponential-moving-average (EMA) ambient noise floor estimation
 *  - Signal-to-noise ratio (SNR) scoring
 *  - 1st-order 260 Hz – 3400 Hz voice-band energy ratio
 *  - Zero-crossing rate (ZCR) vocal range check
 *  - Peak-to-RMS crest factor transient impulse detector
 *  - Normalized autocorrelation pitch-periodicity (voicing) detector (80–330 Hz) to reliably
 *    distinguish periodic human vocal-cord speech from aperiodic coughs, sneezes, and noise bursts.
 */
class AdvancedVoiceActivityDetector(
    private val config: VadConfig = VadConfig()
) {
    private var hpPrevInput = 0f
    private var hpPrevOutput = 0f
    private var lpPrevOutput = 0f

    private var noiseFloor = 0.025f
    private var prevFrameRms = 0f

    // Reusable decimated 8 kHz voice-band buffer (320 samples max for 40ms @ 16 kHz)
    private val decimatedVoice = FloatArray(340)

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
                voicingScore = 0f,
                speechConfidence = 0f,
                isTransientImpulse = false,
                isVoicedSpeech = false,
                isSpeechCandidate = false
            )
        }

        var fullEnergySum = 0.0
        var voiceEnergySum = 0.0
        var peakAbs = 0f
        var zeroCrossings = 0
        var prevSample = 0f
        var decLen = 0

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

            // 1st-order bandpass (~260 Hz – 3400 Hz)
            val hp = hpAlpha * (hpPrevOutput + sample - hpPrevInput)
            hpPrevInput = sample
            hpPrevOutput = hp
            val bp = lpPrevOutput + lpAlpha * (hp - lpPrevOutput)
            lpPrevOutput = bp
            voiceEnergySum += (bp * bp).toDouble()

            if ((idx and 1) == 0 && decLen < decimatedVoice.size) {
                decimatedVoice[decLen++] = bp
            }

            i += 2
            idx++
        }

        val rawRms = sqrt(fullEnergySum / sampleCount).toFloat()
        val normRms = (rawRms / 8000f).coerceIn(0f, 1f)
        val voiceRms = sqrt(voiceEnergySum / sampleCount).toFloat()
        val voiceBandRatio = if (rawRms > 1f) (voiceRms / rawRms).coerceIn(0f, 1.2f) else 0f
        val zcr = (zeroCrossings.toFloat() / sampleCount.toFloat()).coerceIn(0f, 1f)
        val crestFactor = if (rawRms > 1f) (peakAbs / rawRms) else 0f

        // Compute vocal-cord pitch periodicity (voicingScore 0..1) via normalized autocorrelation at 8 kHz
        val voicingScore = if (normRms >= 0.025f && decLen >= 160) {
            computePitchPeriodicity(decimatedVoice, decLen)
        } else {
            0f
        }

        // Coughs, sneezes, claps, and mic bumps have explosive onset / high crest factor and low pitch periodicity
        val suddenExplosiveBurst = prevFrameRms > 0f && (normRms > prevFrameRms * 4.2f) && (voicingScore < 0.48f)
        val isTransientImpulse = (crestFactor > config.maxImpulseCrestFactor) ||
            suddenExplosiveBurst ||
            (zcr > 0.42f && voiceBandRatio < 0.50f) ||
            (isPlaybackActive && voicingScore < 0.34f && crestFactor > 3.6f)

        val effectiveFloor = max(noiseFloor, 0.012f)
        val snrRatio = normRms / effectiveFloor

        val snrScore = ((snrRatio - 1.40f) / 2.4f).coerceIn(0f, 1f)
        val voiceBandScore = ((voiceBandRatio - 0.32f) / 0.36f).coerceIn(0f, 1f)
        val zcrScore = when {
            zcr in 0.035f..0.26f -> 1.0f
            zcr in 0.02f..0.35f -> 0.65f
            zcr in 0.35f..0.42f -> 0.20f
            else -> 0.0f
        }
        val periodicityScore = ((voicingScore - 0.25f) / 0.40f).coerceIn(0f, 1f)
        val impulsePenalty = if (isTransientImpulse) 0.55f else 0f

        val rawConfidence = (
            snrScore * 0.28f +
                voiceBandScore * 0.22f +
                zcrScore * 0.16f +
                periodicityScore * 0.34f -
                impulsePenalty
            ).coerceIn(0f, 1f)

        // Adapt ambient noise floor ONLY when playback is idle and frame is not speech
        if (!isPlaybackActive && rawConfidence < 0.36f && !isTransientImpulse) {
            val alpha = if (normRms < noiseFloor) config.noiseFloorAlpha * 1.5f else config.noiseFloorAlpha
            noiseFloor = (noiseFloor * (1f - alpha) + normRms * alpha).coerceIn(0.010f, 0.18f)
        }

        prevFrameRms = normRms

        val isVoicedSpeech = !isTransientImpulse && voicingScore >= config.minVoicingScoreForBargeIn

        val isSpeechCandidate = if (isPlaybackActive) {
            val minRms = if (aecActive) config.minBargeInRmsAec else config.minBargeInRmsNoAec
            val snrReq = if (aecActive) config.bargeInSnrMultiplierAec else config.bargeInSnrMultiplierNoAec
            !isTransientImpulse &&
                voicingScore >= 0.36f &&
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
            voicingScore = voicingScore,
            speechConfidence = rawConfidence,
            isTransientImpulse = isTransientImpulse,
            isVoicedSpeech = isVoicedSpeech,
            isSpeechCandidate = isSpeechCandidate
        )
    }

    /**
     * Normalized autocorrelation across human vocal fundamental pitch lags (80 Hz – 330 Hz)
     * on the 8 kHz decimated voice-band signal (lags 24..100).
     * Periodic voiced speech scores ~0.45..0.88; aperiodic coughs/sneezes/noise score ~0.10..0.32.
     */
    private fun computePitchPeriodicity(signal: FloatArray, len: Int): Float {
        val window = min(len - 102, 200)
        if (window <= 40) return 0f

        var baseEnergy = 0.0
        for (n in 0 until window) {
            val s = signal[n].toDouble()
            baseEnergy += s * s
        }
        if (baseEnergy < 1e-4) return 0f

        var bestCorr = 0f
        var lag = 24 // ~333 Hz at 8 kHz
        while (lag <= 100) { // ~80 Hz at 8 kHz
            var dot = 0.0
            var lagEnergy = 0.0
            var n = 0
            while (n < window) {
                val a = signal[n].toDouble()
                val b = signal[n + lag].toDouble()
                dot += a * b
                lagEnergy += b * b
                n += 2
            }
            val denom = sqrt((baseEnergy * 0.5) * lagEnergy)
            if (denom > 1e-4) {
                val corr = (dot / denom).toFloat()
                if (corr > bestCorr) bestCorr = corr
            }
            lag += 2
        }
        return bestCorr.coerceIn(0f, 1f)
    }
}
