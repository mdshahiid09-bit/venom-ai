package com.venomai.free.data.live

import android.annotation.SuppressLint
import android.content.Context
import android.media.AudioAttributes
import android.media.AudioDeviceInfo
import android.media.AudioFocusRequest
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
import com.venomai.free.data.model.OwnerVoiceConfig
import com.venomai.free.data.model.OwnerVoiceProfile
import com.venomai.free.data.model.VoiceVerificationDecision
import java.io.ByteArrayOutputStream
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong
import java.util.concurrent.atomic.AtomicReference
import kotlin.math.sqrt

class LiveAudioEngine(
    context: Context,
    private val onPcmCaptured: (ByteArray) -> Unit,
    private val onInputAmplitude: (Float) -> Unit,
    private val onOutputAmplitude: (Float) -> Unit,
    private val onAudioEffectsStatus: (aecActive: Boolean, nsActive: Boolean, agcActive: Boolean, loudspeakerActive: Boolean) -> Unit,
    private val onUserBargeIn: () -> Unit = {},
    private val onVoiceGateDecision: (decision: VoiceVerificationDecision, noiseFloor: Float, utteranceLocked: Boolean) -> Unit = { _, _, _ -> },
    private val onOwnerAutoAdapt: (ownerId: String, embedding: FloatArray) -> Unit = { _, _ -> },
    private val onAudioError: (String) -> Unit,
    private val vadConfig: VadConfig = VadConfig()
) {
    private val audioManager = context.applicationContext.getSystemService(Context.AUDIO_SERVICE) as AudioManager
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var captureJob: Job? = null
    private var playbackJob: Job? = null

    private var audioFocusRequest: AudioFocusRequest? = null
    private var audioRecord: AudioRecord? = null
    private var audioTrack: AudioTrack? = null
    private var echoCanceler: AcousticEchoCanceler? = null
    private var noiseSuppressor: NoiseSuppressor? = null
    private var automaticGainControl: AutomaticGainControl? = null

    private val vad = AdvancedVoiceActivityDetector(vadConfig)
    private val playbackQueue = LinkedBlockingQueue<ByteArray>()
    private val isRunning = AtomicBoolean(false)
    private val isMutedFlag = AtomicBoolean(false)
    private val aecActiveFlag = AtomicBoolean(false)
    private val bargeInEnabledFlag = AtomicBoolean(true)
    private val lastPlaybackActiveMs = AtomicLong(0L)
    private val bargeInHoldUntilMs = AtomicLong(0L)
    private val bargeInCooldownUntilMs = AtomicLong(0L)
    private val playbackGeneration = AtomicLong(0L)
    private val ownerVoiceConfigRef = AtomicReference(OwnerVoiceConfig())
    private val enrolledOwnersRef = AtomicReference<List<OwnerVoiceProfile>>(emptyList())
    private val bluetoothMicActiveFlag = AtomicBoolean(false)

    @SuppressLint("MissingPermission")
    fun start(
        loudspeakerEnabled: Boolean,
        micGainBoostEnabled: Boolean,
        bargeInEnabled: Boolean = true
    ) {
        if (!isRunning.compareAndSet(false, true)) return
        bargeInEnabledFlag.set(bargeInEnabled)
        bargeInHoldUntilMs.set(0L)
        vad.reset()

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

            // Safely attach each hardware audio effect only if supported by the device
            try {
                if (AcousticEchoCanceler.isAvailable()) {
                    echoCanceler = AcousticEchoCanceler.create(sessionId)?.apply {
                        setEnabled(true)
                        aecEnabled = this.enabled
                    }
                }
            } catch (_: Exception) {
                aecEnabled = false
            }

            try {
                if (NoiseSuppressor.isAvailable()) {
                    noiseSuppressor = NoiseSuppressor.create(sessionId)?.apply {
                        setEnabled(true)
                        nsEnabled = this.enabled
                    }
                }
            } catch (_: Exception) {
                nsEnabled = false
            }

            try {
                if (micGainBoostEnabled && AutomaticGainControl.isAvailable()) {
                    automaticGainControl = AutomaticGainControl.create(sessionId)?.apply {
                        setEnabled(true)
                        agcEnabled = this.enabled
                    }
                }
            } catch (_: Exception) {
                agcEnabled = false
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
            val focusReq = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT)
                .setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_VOICE_COMMUNICATION)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                        .build()
                )
                .setAcceptsDelayedFocusGain(false)
                .setWillPauseWhenDucked(false)
                .build()
            audioFocusRequest = focusReq
            audioManager.requestAudioFocus(focusReq)
            audioManager.mode = AudioManager.MODE_IN_COMMUNICATION
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                val devices = audioManager.availableCommunicationDevices
                val headsetPriority = listOf(
                    AudioDeviceInfo.TYPE_BLE_HEADSET,
                    AudioDeviceInfo.TYPE_BLUETOOTH_SCO,
                    AudioDeviceInfo.TYPE_USB_HEADSET,
                    AudioDeviceInfo.TYPE_WIRED_HEADSET
                )
                val connectedHeadset = headsetPriority.firstNotNullOfOrNull { type ->
                    devices.firstOrNull { it.type == type }
                }
                val targetDevice = connectedHeadset ?: run {
                    val fallbackType = if (loudspeakerEnabled) {
                        AudioDeviceInfo.TYPE_BUILTIN_SPEAKER
                    } else {
                        AudioDeviceInfo.TYPE_BUILTIN_EARPIECE
                    }
                    devices.firstOrNull { it.type == fallbackType }
                }
                bluetoothMicActiveFlag.set(
                    targetDevice?.type == AudioDeviceInfo.TYPE_BLE_HEADSET ||
                        targetDevice?.type == AudioDeviceInfo.TYPE_BLUETOOTH_SCO
                )
                if (targetDevice != null) {
                    audioManager.setCommunicationDevice(targetDevice)
                }
            } else {
                val outputs = audioManager.getDevices(AudioManager.GET_DEVICES_OUTPUTS)
                val hasExternalHeadset = outputs.any {
                    it.type == AudioDeviceInfo.TYPE_BLUETOOTH_SCO ||
                        it.type == AudioDeviceInfo.TYPE_WIRED_HEADSET ||
                        it.type == AudioDeviceInfo.TYPE_USB_HEADSET
                }
                bluetoothMicActiveFlag.set(
                    outputs.any {
                        it.type == AudioDeviceInfo.TYPE_BLUETOOTH_SCO ||
                            it.type == AudioDeviceInfo.TYPE_BLE_HEADSET
                    }
                )
                audioManager.isSpeakerphoneOn = if (hasExternalHeadset) false else loudspeakerEnabled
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
            audioFocusRequest?.let { req ->
                audioManager.abandonAudioFocusRequest(req)
            }
            audioFocusRequest = null
        } catch (_: Exception) {
            // Ignore
        }
    }

    private fun startCaptureLoop(record: AudioRecord, micGainBoostEnabled: Boolean) {
        captureJob = scope.launch {
            Process.setThreadPriority(Process.THREAD_PRIORITY_URGENT_AUDIO)
            val chunkBuffer = ByteArray(CAPTURE_CHUNK_BYTES)
            val silenceChunk = ByteArray(CAPTURE_CHUNK_BYTES)
            val bargePreBuffer = ArrayDeque<ByteArray>(6)
            val idlePreBuffer = ArrayDeque<ByteArray>(IDLE_PRE_BUFFER_FRAMES + 1)
            val ownerVerifyBuffer = ArrayDeque<ByteArray>(6)
            var bargeInConfirmFrames = 0
            var bargeInVoicedFrames = 0
            var listeningOnsetFrames = 0
            var listeningHangover = 0
            var utteranceOwnerVerified = false
            var lastVerifyRejectAtMs = 0L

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

                    // Boost mic gently when not actively playing; avoid amplifying speaker bleed
                    if (micGainBoostEnabled && !isActivelyPlaying) {
                        applySoftMicGain(data, read, gain = 1.24f)
                    }

                    if (isMutedFlag.get()) {
                        bargeInConfirmFrames = 0
                        bargeInVoicedFrames = 0
                        listeningOnsetFrames = 0
                        listeningHangover = 0
                        utteranceOwnerVerified = false
                        bargePreBuffer.clear()
                        idlePreBuffer.clear()
                        ownerVerifyBuffer.clear()
                        onInputAmplitude(0f)
                        continue
                    }

                    val ownerConfig = ownerVoiceConfigRef.get()
                    val enrolledOwners = enrolledOwnersRef.get()
                    val ownerGateActive = ownerConfig.isEffectivelyLocked(enrolledOwners.size, now)

                    val analysis = vad.analyzeFrame(
                        pcm16Le = data,
                        length = read,
                        isPlaybackActive = isActivelyPlaying || isInEchoTail,
                        aecActive = aecActiveFlag.get()
                    )

                    when {
                        isInBargeInHold -> {
                            // User confirmed barge-in: stream full voice cleanly so Gemini hears 'Stop'/'Ruko'/command
                            bargeInConfirmFrames = 0
                            bargeInVoicedFrames = 0
                            bargePreBuffer.clear()
                            listeningHangover = vadConfig.listeningHangoverFrames
                            onInputAmplitude(analysis.rms)
                            onPcmCaptured(data)
                        }

                        isActivelyPlaying -> {
                            listeningOnsetFrames = 0
                            listeningHangover = 0
                            idlePreBuffer.clear()

                            if (bargeInEnabledFlag.get() && now >= bargeInCooldownUntilMs.get() && analysis.isSpeechCandidate) {
                                bargeInConfirmFrames++
                                if (analysis.isVoicedSpeech) {
                                    bargeInVoicedFrames++
                                }
                                if (bargePreBuffer.size >= MAX_PRE_BUFFER_FRAMES) {
                                    bargePreBuffer.removeFirst()
                                }
                                bargePreBuffer.addLast(data)

                                if (bargeInConfirmFrames >= vadConfig.bargeInMinConsecutiveFrames &&
                                    bargeInVoicedFrames >= vadConfig.bargeInMinVoicedFrames
                                ) {
                                    val gateAllowed = if (!ownerGateActive) {
                                        true
                                    } else {
                                        val decision = evaluateBufferedSpeaker(
                                            frames = bargePreBuffer,
                                            owners = enrolledOwners,
                                            config = ownerConfig,
                                            isAiSpeaking = true,
                                            isBluetoothMic = bluetoothMicActiveFlag.get(),
                                            ambientFloor = analysis.noiseFloor
                                        )
                                        onVoiceGateDecision(decision, analysis.noiseFloor, decision.allowed)
                                        if (decision.allowed) {
                                            maybeAutoAdaptOwner(bargePreBuffer, decision, ownerConfig)
                                            true
                                        } else {
                                            false
                                        }
                                    }

                                    if (gateAllowed) {
                                        // Confirmed sustained voiced human speech from verified Owner:
                                        // Flushes speaker and replays pre-buffered frames with zero first-word clipping
                                        utteranceOwnerVerified = true
                                        bargeInHoldUntilMs.set(now + BARGE_IN_DROP_HOLD_MS)
                                        bargeInCooldownUntilMs.set(now + BARGE_IN_COOLDOWN_MS)
                                        flushPlayback()
                                        onUserBargeIn()
                                        bargeInConfirmFrames = 0
                                        bargeInVoicedFrames = 0
                                        listeningHangover = OWNER_UTTERANCE_HANGOVER_FRAMES
                                        onInputAmplitude(analysis.rms)
                                        while (bargePreBuffer.isNotEmpty()) {
                                            onPcmCaptured(bargePreBuffer.removeFirst())
                                        }
                                    } else {
                                        // Non-owner / TV / noise: silently drop without interrupting AI playback
                                        bargeInConfirmFrames = 0
                                        bargeInVoicedFrames = 0
                                        bargePreBuffer.clear()
                                        lastVerifyRejectAtMs = now
                                        onInputAmplitude(0f)
                                        onPcmCaptured(if (read == CAPTURE_CHUNK_BYTES) silenceChunk else ByteArray(read))
                                    }
                                } else {
                                    // Still confirming — do NOT interrupt playback on short cough/sneeze/noise
                                    onInputAmplitude(0f)
                                    onPcmCaptured(if (read == CAPTURE_CHUNK_BYTES) silenceChunk else ByteArray(read))
                                }
                            } else {
                                bargeInConfirmFrames = 0
                                bargeInVoicedFrames = 0
                                bargePreBuffer.clear()
                                onInputAmplitude(0f)
                                onPcmCaptured(if (read == CAPTURE_CHUNK_BYTES) silenceChunk else ByteArray(read))
                            }
                        }

                        isInEchoTail && !ownerGateActive -> {
                            bargeInConfirmFrames = 0
                            bargeInVoicedFrames = 0
                            bargePreBuffer.clear()
                            idlePreBuffer.clear()
                            if (analysis.isSpeechCandidate && analysis.isVoicedSpeech) {
                                lastPlaybackActiveMs.set(0L)
                                listeningHangover = vadConfig.listeningHangoverFrames
                                onInputAmplitude(analysis.rms)
                                onPcmCaptured(data)
                            } else {
                                onInputAmplitude(0f)
                                onPcmCaptured(if (read == CAPTURE_CHUNK_BYTES) silenceChunk else ByteArray(read))
                            }
                        }

                        else -> {
                            // Idle listening: 400ms idlePreBuffer + Stage 4 Owner Voice Gate + 800ms Utterance Grace Lock
                            // Ensures zero first-word clipping AND zero mid-sentence cutoff once Owner is verified.
                            bargeInConfirmFrames = 0
                            bargeInVoicedFrames = 0
                            bargePreBuffer.clear()

                            val isVoiceOrLoud = if (ownerGateActive && !utteranceOwnerVerified) {
                                analysis.isSpeechCandidate && analysis.isVoicedSpeech
                            } else {
                                analysis.isSpeechCandidate ||
                                    (analysis.rms >= analysis.noiseFloor * 1.45f && !analysis.isTransientImpulse && analysis.voiceBandRatio >= 0.35f)
                            }

                            if (isVoiceOrLoud) {
                                listeningOnsetFrames++
                                if (!ownerGateActive) {
                                    ownerVerifyBuffer.clear()
                                    utteranceOwnerVerified = false
                                    if (listeningHangover > 0 || listeningOnsetFrames >= vadConfig.listeningMinConsecutiveFrames) {
                                        listeningHangover = OWNER_UTTERANCE_HANGOVER_FRAMES
                                        onInputAmplitude(analysis.rms)
                                        while (idlePreBuffer.isNotEmpty()) {
                                            onPcmCaptured(idlePreBuffer.removeFirst())
                                        }
                                        onPcmCaptured(data)
                                    } else {
                                        if (idlePreBuffer.size >= IDLE_PRE_BUFFER_FRAMES) idlePreBuffer.removeFirst()
                                        idlePreBuffer.addLast(data)
                                        onInputAmplitude(0f)
                                        onPcmCaptured(if (read == CAPTURE_CHUNK_BYTES) silenceChunk else ByteArray(read))
                                    }
                                } else if (utteranceOwnerVerified) {
                                    // Owner already verified for this utterance: stream seamlessly with zero mid-sentence drop!
                                    listeningHangover = OWNER_UTTERANCE_HANGOVER_FRAMES
                                    onInputAmplitude(analysis.rms)
                                    onPcmCaptured(data)
                                } else {
                                    // Accumulate voiced onset frames for <15ms speaker verification
                                    if (now - lastVerifyRejectAtMs < REJECT_COOLDOWN_MS) {
                                        onInputAmplitude(0f)
                                        onPcmCaptured(if (read == CAPTURE_CHUNK_BYTES) silenceChunk else ByteArray(read))
                                    } else {
                                        ownerVerifyBuffer.addLast(data)
                                        if (ownerVerifyBuffer.size >= OWNER_VERIFY_WINDOW_FRAMES) {
                                            val decision = evaluateBufferedSpeaker(
                                                frames = ownerVerifyBuffer,
                                                owners = enrolledOwners,
                                                config = ownerConfig,
                                                isAiSpeaking = false,
                                                isBluetoothMic = bluetoothMicActiveFlag.get(),
                                                ambientFloor = analysis.noiseFloor
                                            )
                                            onVoiceGateDecision(decision, analysis.noiseFloor, decision.allowed)
                                            if (decision.allowed) {
                                                utteranceOwnerVerified = true
                                                listeningHangover = OWNER_UTTERANCE_HANGOVER_FRAMES
                                                maybeAutoAdaptOwner(ownerVerifyBuffer, decision, ownerConfig)
                                                onInputAmplitude(analysis.rms)
                                                while (idlePreBuffer.isNotEmpty()) {
                                                    onPcmCaptured(idlePreBuffer.removeFirst())
                                                }
                                                while (ownerVerifyBuffer.isNotEmpty()) {
                                                    onPcmCaptured(ownerVerifyBuffer.removeFirst())
                                                }
                                            } else if (decision.similarity >= (decision.usedThreshold - 0.14f) && ownerVerifyBuffer.size == OWNER_VERIFY_WINDOW_FRAMES) {
                                                // Borderline onset (e.g. breathy consonant 'Hey'/'Sun'): slide 3 frames (120ms) and re-check vowel body
                                                repeat(3) { if (ownerVerifyBuffer.isNotEmpty()) ownerVerifyBuffer.removeFirst() }
                                                onInputAmplitude(0f)
                                                onPcmCaptured(if (read == CAPTURE_CHUNK_BYTES) silenceChunk else ByteArray(read))
                                            } else {
                                                // Silently drop non-owner / TV / noise
                                                ownerVerifyBuffer.clear()
                                                idlePreBuffer.clear()
                                                listeningOnsetFrames = 0
                                                lastVerifyRejectAtMs = now
                                                onInputAmplitude(0f)
                                                onPcmCaptured(if (read == CAPTURE_CHUNK_BYTES) silenceChunk else ByteArray(read))
                                            }
                                        } else {
                                            onInputAmplitude(0f)
                                            onPcmCaptured(if (read == CAPTURE_CHUNK_BYTES) silenceChunk else ByteArray(read))
                                        }
                                    }
                                }
                            } else if (listeningHangover > 0) {
                                listeningHangover--
                                listeningOnsetFrames = 0
                                if (listeningHangover == 0) {
                                    utteranceOwnerVerified = false
                                    if (ownerGateActive) {
                                        onVoiceGateDecision(
                                            VoiceVerificationDecision(
                                                allowed = true,
                                                similarity = 0f,
                                                reason = "Utterance complete — standing by",
                                                usedThreshold = ownerConfig.strictness.threshold
                                            ),
                                            analysis.noiseFloor,
                                            false
                                        )
                                    }
                                }
                                onInputAmplitude(analysis.rms * 0.6f)
                                onPcmCaptured(data)
                            } else {
                                listeningOnsetFrames = 0
                                utteranceOwnerVerified = false
                                ownerVerifyBuffer.clear()
                                if (idlePreBuffer.size >= IDLE_PRE_BUFFER_FRAMES) idlePreBuffer.removeFirst()
                                idlePreBuffer.addLast(data)
                                onInputAmplitude(0f)
                                onPcmCaptured(if (read == CAPTURE_CHUNK_BYTES) silenceChunk else ByteArray(read))
                            }
                        }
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

    fun isMuted(): Boolean = isMutedFlag.get()

    fun clearBargeInGate() {
        bargeInHoldUntilMs.set(0L)
    }

    fun resetVadForNextTurn() {
        vad.resetForNextTurn()
    }

    fun updateOwnerVoiceGate(config: OwnerVoiceConfig, owners: List<OwnerVoiceProfile>) {
        ownerVoiceConfigRef.set(config)
        enrolledOwnersRef.set(owners)
    }

    private fun evaluateBufferedSpeaker(
        frames: ArrayDeque<ByteArray>,
        owners: List<OwnerVoiceProfile>,
        config: OwnerVoiceConfig,
        isAiSpeaking: Boolean,
        isBluetoothMic: Boolean,
        ambientFloor: Float
    ): VoiceVerificationDecision {
        val out = ByteArrayOutputStream(frames.size * CAPTURE_CHUNK_BYTES)
        for (chunk in frames) {
            out.write(chunk)
        }
        val pcm = out.toByteArray()
        return SpeakerEmbeddingEngine.verifyWindow(
            pcm16Le = pcm,
            length = pcm.size,
            enrolledOwners = owners,
            config = config,
            isAiSpeaking = isAiSpeaking,
            isBluetoothMic = isBluetoothMic,
            ambientNoiseFloor = ambientFloor * (8000f / 32768f)
        )
    }

    private fun maybeAutoAdaptOwner(
        frames: ArrayDeque<ByteArray>,
        decision: VoiceVerificationDecision,
        config: OwnerVoiceConfig
    ) {
        if (!config.autoAdaptHighConfidence || decision.similarity < 0.90f) return
        val ownerId = decision.matchedOwnerId ?: return
        val out = ByteArrayOutputStream(frames.size * CAPTURE_CHUNK_BYTES)
        for (chunk in frames) out.write(chunk)
        val pcm = out.toByteArray()
        val emb = SpeakerEmbeddingEngine.extractEmbedding(pcm, pcm.size) ?: return
        onOwnerAutoAdapt(ownerId, emb)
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
        vad.reset()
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
        private const val ECHO_GATE_TAIL_MS = 780L
        // Drop residual server audio packets for up to 1.6s after local barge-in until server confirms interrupted/turnComplete
        private const val BARGE_IN_DROP_HOLD_MS = 1600L
        // Keep up to 3 frames (120ms) pre-speech buffer so initial syllables are never clipped
        private const val MAX_PRE_BUFFER_FRAMES = 5
        private const val BARGE_IN_COOLDOWN_MS = 650L
        // 10 * 40ms = 400ms rolling pre-buffer so opening syllables are never clipped
        private const val IDLE_PRE_BUFFER_FRAMES = 10
        // 5 * 40ms = 200ms voiced onset window for instant <15ms speaker verification
        private const val OWNER_VERIFY_WINDOW_FRAMES = 8
        // 20 * 40ms = 800ms utterance grace hangover so Owner speech never cuts off mid-sentence
        private const val OWNER_UTTERANCE_HANGOVER_FRAMES = 20
        private const val REJECT_COOLDOWN_MS = 900L
    }
}
