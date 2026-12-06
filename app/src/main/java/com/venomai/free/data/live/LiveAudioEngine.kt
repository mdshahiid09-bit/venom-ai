package com.venomai.free.data.live

import android.annotation.SuppressLint
import android.content.Context
import android.media.AudioAttributes
import android.media.AudioDeviceInfo
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioRecord
import android.media.AudioTrack
import android.media.MediaRecorder
import android.media.audiofx.AcousticEchoCanceler
import android.media.audiofx.AutomaticGainControl
import android.media.audiofx.NoiseSuppressor
import android.os.Build
import android.os.Process
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.sqrt

class LiveAudioEngine(
    context: Context,
    private val onPcmCaptured: (ByteArray) -> Unit,
    private val onInputAmplitude: (Float) -> Unit,
    private val onOutputAmplitude: (Float) -> Unit,
    private val onAudioEffectsStatus: (aecActive: Boolean, nsActive: Boolean, agcActive: Boolean, loudspeakerActive: Boolean) -> Unit,
    private val onAudioError: (String) -> Unit
) {
    private val audioManager = context.applicationContext.getSystemService(Context.AUDIO_SERVICE) as AudioManager
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var captureJob: Job? = null
    private var playbackJob: Job? = null

    private var audioRecord: AudioRecord? = null
    private var audioTrack: AudioTrack? = null
    private var echoCanceler: AcousticEchoCanceler? = null
    private var noiseSuppressor: NoiseSuppressor? = null
    private var automaticGainControl: AutomaticGainControl? = null

    private var previousAudioMode: Int = AudioManager.MODE_NORMAL
    private var previousSpeakerphone: Boolean = false

    private val playbackQueue = LinkedBlockingQueue<ByteArray>()
    private val isRunning = AtomicBoolean(false)

    @SuppressLint("MissingPermission")
    fun start(loudspeakerEnabled: Boolean, micGainBoostEnabled: Boolean) {
        if (!isRunning.compareAndSet(false, true)) return

        try {
            configureAudioRouting(loudspeakerEnabled)

            val minRecBuf = AudioRecord.getMinBufferSize(
                INPUT_SAMPLE_RATE,
                AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT
            ).coerceAtLeast(CAPTURE_CHUNK_BYTES * 2)

            val record = AudioRecord(
                MediaRecorder.AudioSource.VOICE_COMMUNICATION,
                INPUT_SAMPLE_RATE,
                AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT,
                minRecBuf
            )

            if (record.state != AudioRecord.STATE_INITIALIZED) {
                record.release()
                restoreAudioRouting()
                isRunning.set(false)
                onAudioError("Microphone hardware failed to initialize.")
                return
            }

            audioRecord = record

            var aecEnabled = false
            var nsEnabled = false
            var agcEnabled = false
            val sessionId = record.audioSessionId

            if (AcousticEchoCanceler.isAvailable()) {
                echoCanceler = AcousticEchoCanceler.create(sessionId)?.apply {
                    setEnabled(true)
                    aecEnabled = this.enabled
                }
            }
            if (NoiseSuppressor.isAvailable()) {
                noiseSuppressor = NoiseSuppressor.create(sessionId)?.apply {
                    setEnabled(true)
                    nsEnabled = this.enabled
                }
            }
            if (micGainBoostEnabled && AutomaticGainControl.isAvailable()) {
                automaticGainControl = AutomaticGainControl.create(sessionId)?.apply {
                    setEnabled(true)
                    agcEnabled = this.enabled
                }
            }

            onAudioEffectsStatus(aecEnabled, nsEnabled, agcEnabled, loudspeakerEnabled)

            val minPlayBuf = AudioTrack.getMinBufferSize(
                OUTPUT_SAMPLE_RATE,
                AudioFormat.CHANNEL_OUT_MONO,
                AudioFormat.ENCODING_PCM_16BIT
            ).coerceAtLeast(3840)

            // USAGE_MEDIA routes to full-volume Loudspeaker (or BT/headset if connected), NEVER call earpiece!
            val audioUsage = if (loudspeakerEnabled) {
                AudioAttributes.USAGE_MEDIA
            } else {
                AudioAttributes.USAGE_VOICE_COMMUNICATION
            }

            val trackBuilder = AudioTrack.Builder()
                .setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(audioUsage)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                        .build()
                )
                .setAudioFormat(
                    AudioFormat.Builder()
                        .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                        .setSampleRate(OUTPUT_SAMPLE_RATE)
                        .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                        .build()
                )
                .setTransferMode(AudioTrack.MODE_STREAM)
                .setBufferSizeInBytes(minPlayBuf)
                .setPerformanceMode(AudioTrack.PERFORMANCE_MODE_LOW_LATENCY)

            val track = trackBuilder.build()
            audioTrack = track
            track.play()
            record.startRecording()

            startCaptureLoop(record, micGainBoostEnabled)
            startPlaybackLoop(track)
        } catch (e: Exception) {
            stop()
            onAudioError(e.localizedMessage ?: "Audio engine startup failed.")
        }
    }

    @Suppress("DEPRECATION")
    private fun configureAudioRouting(loudspeakerEnabled: Boolean) {
        try {
            previousAudioMode = audioManager.mode
            previousSpeakerphone = audioManager.isSpeakerphoneOn

            if (loudspeakerEnabled) {
                // Keep MODE_NORMAL so Android uses full-volume Media Loudspeaker instead of phone-call earpiece
                audioManager.mode = AudioManager.MODE_NORMAL
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    audioManager.clearCommunicationDevice()
                } else {
                    audioManager.isSpeakerphoneOn = true
                }
            } else {
                audioManager.mode = AudioManager.MODE_IN_COMMUNICATION
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    val earpiece = audioManager.availableCommunicationDevices
                        .firstOrNull { it.type == AudioDeviceInfo.TYPE_BUILTIN_EARPIECE }
                    if (earpiece != null) {
                        audioManager.setCommunicationDevice(earpiece)
                    }
                } else {
                    audioManager.isSpeakerphoneOn = false
                }
            }
        } catch (_: Exception) {
            // Safe fallback
        }
    }

    @Suppress("DEPRECATION")
    private fun restoreAudioRouting() {
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                audioManager.clearCommunicationDevice()
            } else {
                audioManager.isSpeakerphoneOn = previousSpeakerphone
            }
            audioManager.mode = previousAudioMode
        } catch (_: Exception) {
            // Ignore
        }
    }

    private fun startCaptureLoop(record: AudioRecord, micGainBoostEnabled: Boolean) {
        captureJob = scope.launch {
            Process.setThreadPriority(Process.THREAD_PRIORITY_URGENT_AUDIO)
            val chunkBuffer = ByteArray(CAPTURE_CHUNK_BYTES)
            while (isActive && isRunning.get()) {
                val read = record.read(chunkBuffer, 0, chunkBuffer.size)
                if (read > 0) {
                    val data = if (read == chunkBuffer.size) {
                        chunkBuffer.copyOf()
                    } else {
                        chunkBuffer.copyOfRange(0, read)
                    }
                    if (micGainBoostEnabled) {
                        applySoftMicGain(data, read, gain = 1.45f)
                    }
                    onInputAmplitude(calculateNormalizedRms(data, read))
                    onPcmCaptured(data)
                }
            }
        }
    }

    private fun startPlaybackLoop(track: AudioTrack) {
        playbackJob = scope.launch {
            Process.setThreadPriority(Process.THREAD_PRIORITY_URGENT_AUDIO)
            while (isActive && isRunning.get()) {
                try {
                    val chunk = playbackQueue.take()
                    if (!isRunning.get()) break
                    onOutputAmplitude(calculateNormalizedRms(chunk, chunk.size))
                    track.write(chunk, 0, chunk.size, AudioTrack.WRITE_BLOCKING)
                    if (playbackQueue.isEmpty()) {
                        onOutputAmplitude(0f)
                    }
                } catch (_: InterruptedException) {
                    break
                } catch (_: Exception) {
                    // Continue safely
                }
            }
        }
    }

    private fun applySoftMicGain(bytes: ByteArray, length: Int, gain: Float) {
        var i = 0
        while (i + 1 < length) {
            val low = bytes[i].toInt() and 0xFF
            val high = bytes[i + 1].toInt()
            val sample = (high shl 8) or low
            val boosted = (sample * gain).toInt().coerceIn(-32768, 32767)
            bytes[i] = (boosted and 0xFF).toByte()
            bytes[i + 1] = ((boosted shr 8) and 0xFF).toByte()
            i += 2
        }
    }

    fun enqueueOutputPcm(pcm24kBytes: ByteArray) {
        if (isRunning.get() && pcm24kBytes.isNotEmpty()) {
            playbackQueue.offer(pcm24kBytes)
        }
    }

    fun flushPlayback() {
        playbackQueue.clear()
        onOutputAmplitude(0f)
        try {
            audioTrack?.let { track ->
                if (track.playState == AudioTrack.PLAYSTATE_PLAYING) {
                    track.pause()
                    track.flush()
                    track.play()
                }
            }
        } catch (_: Exception) {
            // Ignore
        }
    }

    fun stop() {
        if (!isRunning.compareAndSet(true, false)) {
            cleanupHardware()
            return
        }
        captureJob?.cancel()
        playbackJob?.cancel()
        playbackQueue.clear()
        onInputAmplitude(0f)
        onOutputAmplitude(0f)
        cleanupHardware()
        restoreAudioRouting()
    }

    private fun cleanupHardware() {
        try { echoCanceler?.release() } catch (_: Exception) {}
        echoCanceler = null
        try { noiseSuppressor?.release() } catch (_: Exception) {}
        noiseSuppressor = null
        try { automaticGainControl?.release() } catch (_: Exception) {}
        automaticGainControl = null

        try { audioRecord?.stop() } catch (_: Exception) {}
        try { audioRecord?.release() } catch (_: Exception) {}
        audioRecord = null

        try {
            audioTrack?.pause()
            audioTrack?.flush()
            audioTrack?.stop()
        } catch (_: Exception) {}
        try { audioTrack?.release() } catch (_: Exception) {}
        audioTrack = null
    }

    private fun calculateNormalizedRms(bytes: ByteArray, length: Int): Float {
        if (length < 2) return 0f
        var sumSq = 0.0
        var count = 0
        var i = 0
        while (i + 1 < length) {
            val low = bytes[i].toInt() and 0xFF
            val high = bytes[i + 1].toInt()
            val sample = (high shl 8) or low
            sumSq += (sample * sample).toDouble()
            count++
            i += 2
        }
        if (count == 0) return 0f
        val rms = sqrt(sumSq / count)
        return ((rms / 8000.0).toFloat()).coerceIn(0f, 1f)
    }

    companion object {
        const val INPUT_SAMPLE_RATE = 16000
        const val OUTPUT_SAMPLE_RATE = 24000
        // 40ms of 16kHz 16-bit mono PCM = 1280 bytes (ultra-low latency streaming)
        private const val CAPTURE_CHUNK_BYTES = 1280
    }
}
