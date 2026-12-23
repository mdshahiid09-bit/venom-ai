package com.venomai.free.games

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.view.HapticFeedbackConstants
import android.view.View
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.sin

object VenomGamesSfxEngine {
    private const val SAMPLE_RATE = 22050
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    fun playEntryChime(settings: VenomGamesSettings) {
        if (!settings.sfxEnabled || settings.sfxVolume <= 0.01f) return
        playChordSequence(listOf(523.25 to 140, 659.25 to 140, 783.99 to 180, 1046.50 to 320), settings.sfxVolume * 0.45f)
    }

    fun playTapX(settings: VenomGamesSettings) {
        if (!settings.sfxEnabled || settings.sfxVolume <= 0.01f) return
        playChordSequence(listOf(620.0 to 70), settings.sfxVolume * 0.35f)
    }

    fun playTapO(settings: VenomGamesSettings) {
        if (!settings.sfxEnabled || settings.sfxVolume <= 0.01f) return
        playChordSequence(listOf(440.0 to 80), settings.sfxVolume * 0.35f)
    }

    fun playWin(settings: VenomGamesSettings) {
        if (!settings.sfxEnabled || settings.sfxVolume <= 0.01f) return
        playChordSequence(listOf(523.25 to 110, 659.25 to 110, 783.99 to 110, 1046.50 to 260), settings.sfxVolume * 0.50f)
    }

    fun playLoss(settings: VenomGamesSettings) {
        if (!settings.sfxEnabled || settings.sfxVolume <= 0.01f) return
        playChordSequence(listOf(392.0 to 130, 329.63 to 150, 261.63 to 240), settings.sfxVolume * 0.42f)
    }

    fun playDraw(settings: VenomGamesSettings) {
        if (!settings.sfxEnabled || settings.sfxVolume <= 0.01f) return
        playChordSequence(listOf(440.0 to 110, 440.0 to 140), settings.sfxVolume * 0.35f)
    }

    fun hapticTap(view: View?, settings: VenomGamesSettings) {
        if (!settings.hapticsEnabled || view == null) return
        runCatching { view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK) }
    }

    fun hapticConfirm(view: View?, settings: VenomGamesSettings) {
        if (!settings.hapticsEnabled || view == null) return
        runCatching { view.performHapticFeedback(HapticFeedbackConstants.CONFIRM) }
    }

    private fun playChordSequence(notes: List<Pair<Double, Int>>, volume: Float) {
        val clampedVol = volume.coerceIn(0f, 1f)
        scope.launch {
            runCatching {
                val totalSamples = notes.sumOf { (SAMPLE_RATE * it.second) / 1000 }
                val pcm = ShortArray(totalSamples)
                var offset = 0
                for ((freq, durMs) in notes) {
                    val count = (SAMPLE_RATE * durMs) / 1000
                    for (i in 0 until count) {
                        val t = i.toDouble() / SAMPLE_RATE
                        val env = exp(-4.0 * i.toDouble() / count.coerceAtLeast(1))
                        val sample = sin(2.0 * PI * freq * t) * env * clampedVol
                        pcm[offset + i] = (sample * Short.MAX_VALUE).toInt()
                            .coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt()).toShort()
                    }
                    offset += count
                }
                val track = AudioTrack.Builder()
                    .setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_GAME).setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build())
                    .setAudioFormat(AudioFormat.Builder().setEncoding(AudioFormat.ENCODING_PCM_16BIT).setSampleRate(SAMPLE_RATE).setChannelMask(AudioFormat.CHANNEL_OUT_MONO).build())
                    .setBufferSizeInBytes(pcm.size * 2)
                    .setTransferMode(AudioTrack.MODE_STATIC)
                    .build()
                track.write(pcm, 0, pcm.size)
                track.play()
                Thread.sleep(notes.sumOf { it.second }.toLong() + 80L)
                track.release()
            }
        }
    }
}
