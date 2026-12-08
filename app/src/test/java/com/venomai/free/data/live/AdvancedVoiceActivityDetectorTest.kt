package com.venomai.free.data.live

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.sin
import kotlin.random.Random

/**
 * Controlled DSP PCM regression tests covering real-world noise vs genuine speech scenarios.
 * Test fixtures live strictly in src/test/ and are never bundled into the production APK.
 */
class AdvancedVoiceActivityDetectorTest {

    private val sampleRate = 16000
    private val frameSamples = 640 // 40ms @ 16 kHz

    private fun pcmFromSamples(samples: FloatArray): ByteArray {
        val out = ByteArray(samples.size * 2)
        for (i in samples.indices) {
            val v = samples[i].toInt().coerceIn(-32768, 32767)
            out[i * 2] = (v and 0xFF).toByte()
            out[i * 2 + 1] = ((v shr 8) and 0xFF).toByte()
        }
        return out
    }

    private fun generateNoiseFrame(seed: Int, amplitude: Float, lowPassFactor: Float = 1f): ByteArray {
        val rng = Random(seed)
        val samples = FloatArray(frameSamples)
        var prev = 0f
        for (i in 0 until frameSamples) {
            val white = (rng.nextFloat() * 2f - 1f) * amplitude
            prev = prev + lowPassFactor * (white - prev)
            samples[i] = prev
        }
        return pcmFromSamples(samples)
    }

    private fun generateVoicedSpeechFrame(
        frameIdx: Int,
        amplitude: Float,
        f0Hz: Double = 145.0,
        noiseAmp: Float = 0f
    ): ByteArray {
        val rng = Random(9000 + frameIdx)
        val samples = FloatArray(frameSamples)
        val tOffset = frameIdx * frameSamples
        for (i in 0 until frameSamples) {
            val t = (tOffset + i).toDouble() / sampleRate.toDouble()
            // Rich harmonic vocal-cord glottal wave (f0 + 2*f0 + 3*f0 + 5*f0 formants)
            val voice = (
                0.55 * sin(2.0 * PI * f0Hz * t) +
                    0.30 * sin(2.0 * PI * (f0Hz * 2.0) * t) +
                    0.20 * sin(2.0 * PI * (f0Hz * 3.0) * t) +
                    0.12 * sin(2.0 * PI * (f0Hz * 5.0) * t)
                ).toFloat() * amplitude
            val noise = if (noiseAmp > 0f) (rng.nextFloat() * 2f - 1f) * noiseAmp else 0f
            samples[i] = voice + noise
        }
        return pcmFromSamples(samples)
    }

    private fun generateImpulseFrame(peakAmp: Float): ByteArray {
        val samples = FloatArray(frameSamples)
        for (i in 0 until 24) {
            samples[i] = peakAmp * (1f - i / 24f) * (if (i % 2 == 0) 1f else -1f)
        }
        return pcmFromSamples(samples)
    }

    private fun simulateBargeIn(
        vad: AdvancedVoiceActivityDetector,
        frames: List<ByteArray>,
        aecActive: Boolean = true,
        config: VadConfig = VadConfig()
    ): Boolean {
        var confirm = 0
        var voiced = 0
        for (frame in frames) {
            val a = vad.analyzeFrame(frame, frame.size, isPlaybackActive = true, aecActive = aecActive)
            if (a.isSpeechCandidate) {
                confirm++
                if (a.isVoicedSpeech) voiced++
                if (confirm >= config.bargeInMinConsecutiveFrames && voiced >= config.bargeInMinVoicedFrames) {
                    return true
                }
            } else {
                confirm = 0
                voiced = 0
            }
        }
        return false
    }

    @Test
    fun test01_fanNoiseDuringPlaybackDoesNotFalseInterrupt() {
        val vad = AdvancedVoiceActivityDetector()
        val fanFrames = (0 until 20).map { generateNoiseFrame(100 + it, amplitude = 1600f, lowPassFactor = 0.25f) }
        assertFalse(simulateBargeIn(vad, fanFrames))
    }

    @Test
    fun test02_trafficAndHornDuringPlaybackDoesNotFalseInterrupt() {
        val vad = AdvancedVoiceActivityDetector()
        val trafficFrames = (0 until 15).map { idx ->
            if (idx == 6) generateImpulseFrame(24000f)
            else generateNoiseFrame(200 + idx, amplitude = 2400f, lowPassFactor = 0.35f)
        }
        assertFalse(simulateBargeIn(vad, trafficFrames))
    }

    @Test
    fun test03_tvAndBackgroundMusicDuringPlaybackDoesNotFalseInterrupt() {
        val vad = AdvancedVoiceActivityDetector()
        // Distant/moderate background TV/music (low near-field RMS below adapted playback floor)
        val tvFrames = (0 until 25).map { idx ->
            generateVoicedSpeechFrame(idx, amplitude = 1100f, f0Hz = 210.0, noiseAmp = 500f)
        }
        assertFalse(simulateBargeIn(vad, tvFrames))
    }

    @Test
    fun test04_suddenLoudSoundDoesNotFalseInterrupt() {
        val vad = AdvancedVoiceActivityDetector()
        val frames = listOf(
            generateNoiseFrame(1, 200f),
            generateImpulseFrame(28000f),
            generateImpulseFrame(22000f),
            generateNoiseFrame(2, 200f)
        )
        assertFalse(simulateBargeIn(vad, frames))
    }

    @Test
    fun test05_coughAndSneezeBurstDuringPlaybackDoesNotFalseInterrupt() {
        val vad = AdvancedVoiceActivityDetector()
        // 280ms (7 frames) aperiodic broadband cough/sneeze burst
        val coughFrames = (0 until 7).map { idx ->
            generateNoiseFrame(500 + idx, amplitude = 6500f, lowPassFactor = 0.85f)
        }
        assertFalse(simulateBargeIn(vad, coughFrames))
    }

    @Test
    fun test06_genuineClearUserSpeechDuringPlaybackConfirmsBargeIn() {
        val vad = AdvancedVoiceActivityDetector()
        // Prime ambient floor with quiet room frames
        repeat(8) { vad.analyzeFrame(generateNoiseFrame(it, 180f), frameSamples * 2, isPlaybackActive = false, aecActive = true) }
        // User clearly says "Stop" / "Ruko, ek minute" (8 frames = 320ms harmonic voiced speech)
        val speechFrames = (0 until 8).map { idx ->
            generateVoicedSpeechFrame(idx, amplitude = 4200f, f0Hz = 140.0)
        }
        assertTrue(simulateBargeIn(vad, speechFrames))
    }

    @Test
    fun test07_softSpokenUserWhenIdleIsStillDetected() {
        val vad = AdvancedVoiceActivityDetector()
        repeat(8) { vad.analyzeFrame(generateNoiseFrame(it, 120f), frameSamples * 2, isPlaybackActive = false, aecActive = true) }
        var detectedFrames = 0
        for (idx in 0 until 6) {
            val softFrame = generateVoicedSpeechFrame(idx, amplitude = 650f, f0Hz = 155.0)
            val a = vad.analyzeFrame(softFrame, softFrame.size, isPlaybackActive = false, aecActive = true)
            if (a.isSpeechCandidate) detectedFrames++
        }
        assertTrue(detectedFrames >= 3)
    }

    @Test
    fun test08_userSpeakingAboveModerateNoiseIsDetected() {
        val vad = AdvancedVoiceActivityDetector()
        repeat(10) { vad.analyzeFrame(generateNoiseFrame(it, 450f), frameSamples * 2, isPlaybackActive = false, aecActive = true) }
        val speechInNoise = (0 until 8).map { idx ->
            generateVoicedSpeechFrame(idx, amplitude = 4800f, f0Hz = 150.0, noiseAmp = 450f)
        }
        assertTrue(simulateBargeIn(vad, speechInNoise))
    }

    @Test
    fun test09_resetForNextTurnRestoresIdleFloorCleanly() {
        val vad = AdvancedVoiceActivityDetector()
        // Raise playback floor with loud background noise during playback
        repeat(15) {
            vad.analyzeFrame(generateNoiseFrame(700 + it, 3200f), frameSamples * 2, isPlaybackActive = true, aecActive = true)
        }
        vad.resetForNextTurn()
        val nextSpeech = generateVoicedSpeechFrame(0, amplitude = 1600f, f0Hz = 145.0)
        val a = vad.analyzeFrame(nextSpeech, nextSpeech.size, isPlaybackActive = false, aecActive = true)
        assertTrue(a.isSpeechCandidate)
    }

    @Test
    fun test10_emptyAudioFrameHandledGracefullyWithoutCrash() {
        val vad = AdvancedVoiceActivityDetector()
        val a = vad.analyzeFrame(ByteArray(0), 0, isPlaybackActive = true, aecActive = false)
        assertFalse(a.isSpeechCandidate)
        assertFalse(a.isVoicedSpeech)
    }

    @Test
    fun test11_backgroundFanNoiseAndImpulsesNeverCountTowardsTalkTimeMeter() {
        val vad = AdvancedVoiceActivityDetector()
        // Simulate steady room fan/AC background noise
        repeat(15) { idx ->
            val fan = generateNoiseFrame(900 + idx, amplitude = 420f, lowPassFactor = 0.72f)
            val a = vad.analyzeFrame(fan, fan.size, isPlaybackActive = false, aecActive = true)
            assertFalse(
                "Fan noise frame $idx should not advance Free talk-time meter",
                LiveAudioEngine.isSustainedTalkSpeechFrame(a)
            )
        }
        // Genuine near-field user speech counts cleanly across consecutive voiced frames
        var confirmedFrames = 0
        repeat(8) { idx ->
            val voice = generateVoicedSpeechFrame(idx, amplitude = 4200f, f0Hz = 145.0, noiseAmp = 220f)
            val a = vad.analyzeFrame(voice, voice.size, isPlaybackActive = false, aecActive = true)
            if (LiveAudioEngine.isSustainedTalkSpeechFrame(a)) confirmedFrames++
        }
        assertTrue("Expected >= 5 consecutive voiced frames, got $confirmedFrames", confirmedFrames >= 5)
    }
}
