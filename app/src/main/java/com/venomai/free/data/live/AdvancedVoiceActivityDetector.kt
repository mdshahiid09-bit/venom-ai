package com.venomai.free.data.live

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/**
 * Configurable parameters for adaptive, noise-resistant Voice Activity Detection & Smart Barge-In.
 * All frame durations assume 40ms PCM chunks at 16 kHz (640 samples / 1280 bytes).
 */
data class VadConfig(
    val sampleRateHz: Int = 16000,
    val bargeInConfidenceThreshold: Float = 0.64f,
    val listeningConfidenceThreshold: Float = 0.34f,
    val bargeInMinConsecutiveFrames: Int = 5, // 3 * 40ms = 120ms responsive ChatGPT-grade interrupt while rejecting impulses
    val bargeInMinVoicedFrames: Int = 2, // At least 2 of 3 frames must exhibit periodic vocal-cord pitch
    val minVoicingScoreForBargeIn: Float = 0.36f, // Rejects aperiodic coughs, fan & traffic while catching soft normal speech
    val listeningMinConsecutiveFrames: Int = 2, // 2 * 40ms = 80ms fast onset while rejecting 40ms clicks/pops
    val listeningHangoverFrames: Int = 12, // 12 * 40ms = 480ms snappy turn-end hysteresis
    val bargeInSnrMultiplierAec: Float = 2.75f,
    val bargeInSnrMultiplierNoAec: Float = 3.6f,
    val minBargeInRmsAec: Float = 0.085f,
    val minBargeInRmsNoAec: Float = 0.19f,
    val minListeningRms: Float = 0.015f, // Fast pickup for normal/soft user speech when AI is idle
    val maxImpulseCrestFactor: Float = 4.6f, // Rejects sharp claps, horns, cough bursts & mic bumps
    val noiseFloorAlpha: Float = 0.035f,
    val playbackNoiseFloorAlpha: Float = 0.05f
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
 * Real-time, allocation-free DSP Voice Activity Detector for 16 kHz 16-bit mono PCM.
 * Combines:
 *  - Dual adaptive ambient noise-floor estimators (idle room floor + active-playback noise floor
 *    so TV/music/traffic/fan starting mid-response never freezes SNR at a quiet baseline)
 *  - 260 Hz – 3400 Hz voice-band energy ratio
 *  - Zero-crossing rate (ZCR) vocal range check
 *  - Peak-to-RMS crest factor transient impulse detector
 *  - 80–330 Hz normalized autocorrelation pitch-periodicity (voicingScore) detector
 */
class AdvancedVoiceActivityDetector(
    private val config: VadConfig = VadConfig()
) {
    private var hpPrevInput = 0f
    private var hpPrevOutput = 0f
    private var lpPrevOutput = 0f

    private var idleNoiseFloor = 0.024f
    private var playbackAmbientFloor = 0.024f
    private var prevFrameRms = 0f

    // Reusable 8 kHz decimated voice-band buffer (zero heap allocation per audio frame)
    private val decimatedVoice = FloatArray(340)

    private val hpAlpha = 0.907f
    private val lpAlpha = 0.572f

    fun reset() {
        hpPrevInput = 0f
        hpPrevOutput = 0f
        lpPrevOutput = 0f
        idleNoiseFloor = 0.024f
        playbackAmbientFloor = 0.024f
        prevFrameRms = 0f
    }

    /**
     * Resets playback-specific ambient floor after AI playback finishes so the next
     * user utterance is evaluated against the normal room noise floor immediately.
     */
    fun resetForNextTurn() {
        playbackAmbientFloor = idleNoiseFloor
        prevFrameRms = 0f
    }

    fun currentNoiseFloor(isPlaybackActive: Boolean): Float {
        return if (isPlaybackActive) max(idleNoiseFloor, playbackAmbientFloor) else idleNoiseFloor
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
                noiseFloor = currentNoiseFloor(isPlaybackActive),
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

        val voicingScore = if (normRms >= 0.020f && decLen >= 160) {
            computePitchPeriodicity(decimatedVoice, decLen)
        } else {
            0f
        }

        // Detect sudden impulsive bursts (coughs, sneezes, horns, claps, door slams, mic taps)
        val suddenExplosiveBurst = prevFrameRms > 0f && (normRms > prevFrameRms * 4.0f) && (voicingScore < 0.50f)
        val isTransientImpulse = (crestFactor > config.maxImpulseCrestFactor) ||
            suddenExplosiveBurst ||
            (zcr > 0.42f && voiceBandRatio < 0.52f) ||
            (isPlaybackActive && voicingScore < 0.36f && crestFactor > 3.5f)

        val effectiveFloor = max(currentNoiseFloor(isPlaybackActive), 0.012f)
        val snrRatio = normRms / effectiveFloor

        val snrScore = ((snrRatio - 1.35f) / 2.4f).coerceIn(0f, 1f)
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

        // Adaptive noise-floor tracking:
        // - Idle mode: adapt idleNoiseFloor on non-speech frames
        // - Active playback: adapt playbackAmbientFloor on moderate/non-barge-in frames so TV/fan/traffic
        //   starting mid-speech raises the playback floor instead of false-triggering barge-in
        if (!isPlaybackActive) {
            if (rawConfidence < 0.36f && !isTransientImpulse) {
                val alpha = if (normRms < idleNoiseFloor) config.noiseFloorAlpha * 1.5f else config.noiseFloorAlpha
                idleNoiseFloor = (idleNoiseFloor * (1f - alpha) + normRms * alpha).coerceIn(0.010f, 0.18f)
            }
            playbackAmbientFloor = idleNoiseFloor
        } else {
            val looksLikeStrongNearSpeech = !isTransientImpulse &&
                voicingScore >= config.minVoicingScoreForBargeIn &&
                normRms >= max(if (aecActive) config.minBargeInRmsAec else config.minBargeInRmsNoAec, effectiveFloor * 2.4f)
            if (!looksLikeStrongNearSpeech) {
                val alpha = config.playbackNoiseFloorAlpha
                playbackAmbientFloor = (playbackAmbientFloor * (1f - alpha) + normRms * alpha).coerceIn(0.012f, 0.24f)
            }
        }

        prevFrameRms = normRms

        val isVoicedSpeech = !isTransientImpulse && voicingScore >= config.minVoicingScoreForBargeIn

        val isSpeechCandidate = if (isPlaybackActive) {
            val minRms = if (aecActive) config.minBargeInRmsAec else config.minBargeInRmsNoAec
            val snrReq = if (aecActive) config.bargeInSnrMultiplierAec else config.bargeInSnrMultiplierNoAec
            !isTransientImpulse &&
                voicingScore >= 0.38f &&
                rawConfidence >= config.bargeInConfidenceThreshold &&
                normRms >= max(minRms, effectiveFloor * snrReq)
        } else {
            !isTransientImpulse &&
                rawConfidence >= config.listeningConfidenceThreshold &&
                normRms >= max(config.minListeningRms, effectiveFloor * 1.55f)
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
     * Normalized autocorrelation across human vocal pitch lags (80 Hz – 330 Hz)
     * on 8 kHz decimated voice-band PCM (lags 24..100).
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
        var lag = 24
        while (lag <= 100) {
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
