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
import java.util.concurrent.atomic.AtomicLong
import kotlin.math.sqrt

class LiveAudioEngine(
    context: Context,
    private val onPcmCaptured: (ByteArray) -> Unit,
    private val onInputAmplitude: (Float) -> Unit,
    private val onOutputAmplitude: (Float) -> Unit,
    private val onAudioEffectsStatus: (aecActive: Boolean, nsActive: Boolean, agcActive: Boolean, loudspeakerActive: Boolean) -> Unit,
    private val onUserBargeIn: () -> Unit = {},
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

    private val playbackQueue = LinkedBlockingQueue<ByteArray>()
    private val isRunning = AtomicBoolean(false)
    private val isMutedFlag = AtomicBoolean(false)
    private val aecActiveFlag = AtomicBoolean(false)
    private val bargeInEnabledFlag = AtomicBoolean(true)
    private val lastPlaybackActiveMs = AtomicLong(0L)
    private val bargeInHoldUntilMs = AtomicLong(0L)
    private val playbackGeneration = AtomicLong(0L)

    @SuppressLint("MissingPermission")
    fun start(
        loudspeakerEnabled: Boolean,
        micGainBoostEnabled: Boolean,
        bargeInEnabled: Boolean = true
    ) {
        if (!isRunning.compareAndSet(false, true)) return
        bargeInEnabledFlag.set(bargeInEnabled)
        bargeInHoldUntilMs.set(0L)

        try {
            configureCommunicationRouting(loudspeakerEnabled)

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

            aecActiveFlag.set(aecEnabled)
            onAudioEffectsStatus(aecEnabled, nsEnabled, agcEnabled, loudspeakerEnabled)

            val minPlayBuf = AudioTrack.getMinBufferSize(
                OUTPUT_SAMPLE_RATE,
                AudioFormat.CHANNEL_OUT_MONO,
                AudioFormat.ENCODING_PCM_16BIT
            ).coerceAtLeast(3840)

            // USAGE_VOICE_COMMUNICATION + CONTENT_TYPE_SPEECH enables Android hardware AEC reference
            val track = AudioTrack.Builder()
                .setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_VOICE_COMMUNICATION)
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
                .build()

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
    private fun configureCommunicationRouting(loudspeakerEnabled: Boolean) {
        try {
            audioManager.mode = AudioManager.MODE_IN_COMMUNICATION
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                val targetType = if (loudspeakerEnabled) {
                    AudioDeviceInfo.TYPE_BUILTIN_SPEAKER
                } else {
                    AudioDeviceInfo.TYPE_BUILTIN_EARPIECE
                }
                val targetDevice = audioManager.availableCommunicationDevices
                    .firstOrNull { it.type == targetType }
                if (targetDevice != null) {
                    audioManager.setCommunicationDevice(targetDevice)
                }
            } else {
                audioManager.isSpeakerphoneOn = loudspeakerEnabled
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
                audioManager.isSpeakerphoneOn = false
            }
            audioManager.mode = AudioManager.MODE_NORMAL
        } catch (_: Exception) {
            // Ignore
        }
    }

    private fun startCaptureLoop(record: AudioRecord, micGainBoostEnabled: Boolean) {
        captureJob = scope.launch {
            Process.setThreadPriority(Process.THREAD_PRIORITY_URGENT_AUDIO)
            val chunkBuffer = ByteArray(CAPTURE_CHUNK_BYTES)
            var consecutiveLoudFrames = 0
            var previousFrame: ByteArray? = null

            while (isActive && isRunning.get()) {
                val read = record.read(chunkBuffer, 0, chunkBuffer.size)
                if (read > 0) {
                    val data = if (read == chunkBuffer.size) {
                        chunkBuffer.copyOf()
                    } else {
                        chunkBuffer.copyOfRange(0, read)
                    }

                    val now = System.currentTimeMillis()
                    val isInBargeInHold = now < bargeInHoldUntilMs.get()
                    val elapsedSincePlayback = now - lastPlaybackActiveMs.get()
                    val isActivelyPlaying = !isInBargeInHold && (
                        playbackQueue.isNotEmpty() ||
                            elapsedSincePlayback <= ACTIVE_PLAYBACK_WINDOW_MS
                        )
                    val isInEchoTail = !isInBargeInHold && !isActivelyPlaying &&
                        elapsedSincePlayback <= ECHO_GATE_TAIL_MS

                    // Boost mic gently when not actively playing; during barge-in hold stream full voice
                    if (micGainBoostEnabled && !isActivelyPlaying) {
                        applySoftMicGain(data, read, gain = 1.28f)
                    }

                    val rms = calculateNormalizedRms(data, read)
                    val bargeThreshold = if (aecActiveFlag.get()) BARGE_IN_RMS_AEC else BARGE_IN_RMS_NO_AEC
                    val echoTailThreshold = if (aecActiveFlag.get()) ECHO_TAIL_RMS_AEC else ECHO_TAIL_RMS_NO_AEC

                    if (isMutedFlag.get()) {
                        consecutiveLoudFrames = 0
                        previousFrame = null
                        onInputAmplitude(0f)
                    } else if (isInBargeInHold) {
                        // User just barged in: stream 100% of voice cleanly to Gemini so it hears 'Stop'/'Ruko'
                        consecutiveLoudFrames = 0
                        previousFrame = null
                        onInputAmplitude(rms)
                        onPcmCaptured(data)
                    } else if (isActivelyPlaying) {
                        if (bargeInEnabledFlag.get() && rms >= bargeThreshold) {
                            consecutiveLoudFrames++
                        } else {
                            consecutiveLoudFrames = 0
                        }
                        if (bargeInEnabledFlag.get() && consecutiveLoudFrames >= BARGE_IN_REQUIRED_FRAMES) {
                            // Instant local barge-in (<80ms): flush speaker, hold drop-gate for residual packets,
                            // and send pre-frame + current frame so Gemini never misses the start of 'Stop'/'Ruko'
                            bargeInHoldUntilMs.set(now + BARGE_IN_DROP_HOLD_MS)
                            flushPlayback()
                            onUserBargeIn()
                            consecutiveLoudFrames = 0
                            onInputAmplitude(rms)
                            previousFrame?.let { onPcmCaptured(it) }
                            previousFrame = null
                            onPcmCaptured(data)
                        } else {
                            // Keep latest frame as 40ms pre-buffer for barge-in, send silence to prevent echo loop
                            previousFrame = if (rms >= bargeThreshold * 0.75f) data else null
                            onInputAmplitude(0f)
                            onPcmCaptured(ByteArray(read))
                        }
                    } else if (isInEchoTail) {
                        if (rms >= echoTailThreshold) {
                            lastPlaybackActiveMs.set(0L)
                            previousFrame = null
                            onInputAmplitude(rms)
                            onPcmCaptured(data)
                        } else {
                            previousFrame = null
                            onInputAmplitude(0f)
                            onPcmCaptured(ByteArray(read))
                        }
                    } else {
                        consecutiveLoudFrames = 0
                        previousFrame = null
                        onInputAmplitude(rms)
                        onPcmCaptured(data)
                    }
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
                    val gen = playbackGeneration.get()
                    if (System.currentTimeMillis() < bargeInHoldUntilMs.get()) {
                        continue
                    }
                    lastPlaybackActiveMs.set(System.currentTimeMillis())
                    onOutputAmplitude(calculateNormalizedRms(chunk, chunk.size))
                    track.write(chunk, 0, chunk.size, AudioTrack.WRITE_BLOCKING)
                    // Only refresh lastPlaybackActiveMs if flushPlayback() did not run during track.write()
                    if (playbackGeneration.get() == gen && System.currentTimeMillis() >= bargeInHoldUntilMs.get()) {
                        lastPlaybackActiveMs.set(System.currentTimeMillis())
                    }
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

    fun setMuted(muted: Boolean) {
        isMutedFlag.set(muted)
        if (muted) onInputAmplitude(0f)
    }

    fun clearBargeInGate() {
        bargeInHoldUntilMs.set(0L)
    }

    fun enqueueOutputPcm(pcm24kBytes: ByteArray): Boolean {
        if (!isRunning.get() || pcm24kBytes.size < 2) return false
        if (System.currentTimeMillis() < bargeInHoldUntilMs.get()) {
            // Drop stale in-flight packets from the interrupted AI turn
            return false
        }
        // Guarantee 16-bit PCM even-byte frame alignment so AudioTrack never shifts sample boundaries
        val alignedLen = pcm24kBytes.size and 1.inv()
        val alignedBytes = if (alignedLen == pcm24kBytes.size) pcm24kBytes else pcm24kBytes.copyOf(alignedLen)
        lastPlaybackActiveMs.set(System.currentTimeMillis())
        playbackQueue.offer(alignedBytes)
        return true
    }

    fun flushPlayback() {
        playbackGeneration.incrementAndGet()
        playbackQueue.clear()
        lastPlaybackActiveMs.set(0L)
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
            restoreAudioRouting()
            return
        }
        captureJob?.cancel()
        playbackJob?.cancel()
        playbackGeneration.incrementAndGet()
        playbackQueue.clear()
        lastPlaybackActiveMs.set(0L)
        bargeInHoldUntilMs.set(0L)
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
        // 40ms of 16kHz 16-bit mono PCM = 1280 bytes
        private const val CAPTURE_CHUNK_BYTES = 1280
        // Active playback window & post-speech echo tail
        private const val ACTIVE_PLAYBACK_WINDOW_MS = 180L
        private const val ECHO_GATE_TAIL_MS = 550L
        // Drop residual server audio packets for up to 1.6s after local barge-in until server confirms interrupted/turnComplete
        private const val BARGE_IN_DROP_HOLD_MS = 1600L
        // Adaptive thresholds: conversational speech ('Stop'/'Ruko') triggers easily with hardware AEC while blocking echo
        private const val BARGE_IN_RMS_AEC = 0.14f
        private const val BARGE_IN_RMS_NO_AEC = 0.24f
        private const val BARGE_IN_REQUIRED_FRAMES = 2
        private const val ECHO_TAIL_RMS_AEC = 0.14f
        private const val ECHO_TAIL_RMS_NO_AEC = 0.20f
    }
}
