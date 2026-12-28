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
import com.venomai.free.data.model.BargeInSensitivity
import com.venomai.free.data.model.InterruptGateTelemetry
import com.venomai.free.data.model.OwnerVoiceConfig
import com.venomai.free.data.model.OwnerVoiceProfile
import com.venomai.free.data.model.VoiceVerificationDecision
import java.io.ByteArrayOutputStream
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong
import java.util.UUID
import java.util.concurrent.atomic.AtomicReference
import kotlin.math.sqrt

class LiveAudioEngine(
    context: Context,
    private val onPcmCaptured: (ByteArray) -> Unit,
    private val onInputAmplitude: (Float) -> Unit,
    private val onOutputAmplitude: (Float) -> Unit,
    private val onAudioEffectsStatus: (aecActive: Boolean, nsActive: Boolean, agcActive: Boolean, loudspeakerActive: Boolean) -> Unit,
    private val onUserBargeIn: () -> Unit = {},
    private val onPlaybackPcmForStopSpotter: (ByteArray, Int, Float, Float, Boolean) -> Unit = { _, _, _, _, _ -> },
    private val onVoiceGateDecision: (decision: VoiceVerificationDecision, noiseFloor: Float, utteranceLocked: Boolean, requestId: String?) -> Unit = { _, _, _, _ -> },
    private val onOwnerAutoAdapt: (ownerId: String, embedding: FloatArray) -> Unit = { _, _ -> },
    private val onSpeechConfidenceFrame: (confirmedSpeech: Boolean, confidence: Float) -> Unit = { _, _ -> },
    private val onSpeechTurnEnded: () -> Unit = {},
    private val onAudioError: (String) -> Unit,
    private val vadConfig: VadConfig = VadConfig(),
    private val onExternalAudioFocusLost: () -> Unit = {}
) {
    private val audioManager = context.applicationContext.getSystemService(Context.AUDIO_SERVICE) as AudioManager
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var captureJob: Job? = null
    private var playbackJob: Job? = null

    private var audioFocusRequest: AudioFocusRequest? = null
    private var audioRecord: AudioRecord? = null
    private val audioTrackLock = Any()
    @Volatile private var audioTrack: AudioTrack? = null
    private val lastOutputRmsBits = AtomicInteger(0)
    private val writtenFramesSinceFlush = AtomicLong(0L)
    @Volatile private var elevenSinkGate: AudioSinkGate? = null
    @Volatile private var elevenModeActive: Boolean = false

    interface AudioSinkGate {
        fun canWrite(epoch: Long, sourceId: Int): Boolean
        fun onFlushEpochIncrementLocked()
        fun onFlushAfterUnlock()
        fun isRoutedSpeakingOrBuffering(): Boolean
    }

    private class QueuedPcm(
        val bytes: ByteArray,
        val epoch: Long = -1L,
        val sourceId: Int = 0,
        val isRouted: Boolean = false
    )
    private var echoCanceler: AcousticEchoCanceler? = null
    private var noiseSuppressor: NoiseSuppressor? = null
    private var automaticGainControl: AutomaticGainControl? = null

    private val vad = AdvancedVoiceActivityDetector(vadConfig)
    private val adaptiveBargeInGate = AdaptiveBargeInGate()
    private val voiceGate = VoiceGateStateMachine(
        preBufferFrames = 14,
        verifyWindowFrames = 14,
        maxUnvoicedToleranceFrames = 4,
        utteranceHangoverFrames = 20,
        rejectCooldownMs = 80L,
        listeningOnsetFrames = vadConfig.listeningMinConsecutiveFrames,
        maxVerifyWindowFrames = 24
    )
    private val playbackQueue = LinkedBlockingQueue<QueuedPcm>()
    private val isRunning = AtomicBoolean(false)
    private val isMutedFlag = AtomicBoolean(false)
    private val aecActiveFlag = AtomicBoolean(false)
    private val nsActiveFlag = AtomicBoolean(false)
    private val agcActiveFlag = AtomicBoolean(false)
    private val bargeInEnabledFlag = AtomicBoolean(true)
    private val antiSelfInterruptGuardFlag = AtomicBoolean(true)
    private val bargeInSensitivityRef = AtomicReference(BargeInSensitivity.BALANCED)
    private val bargeInCooldownMsRef = AtomicLong(420L)
    private val hybridEndHangFramesRef = AtomicInteger(LiveModelCapabilities.computeHybridEndHangFrames(40, 400))
    private val suppressedEchoCount = AtomicInteger(0)
    private val confirmedBargeInCount = AtomicInteger(0)
    private val lastInterruptReasonRef = AtomicReference("None")
    private val lastInterruptAtMsRef = AtomicLong(0L)
    private val lastPlaybackActiveMs = AtomicLong(0L)
    private val lastUserSpeechAtMs = AtomicLong(0L)
    private val engineStartedAtMs = AtomicLong(0L)
    private val bargeInHoldUntilMs = AtomicLong(0L)
    private val bargeInCooldownUntilMs = AtomicLong(0L)
    private val playbackGeneration = AtomicLong(0L)
    private val ownerVoiceConfigRef = AtomicReference(OwnerVoiceConfig())
    private val enrolledOwnersRef = AtomicReference<List<OwnerVoiceProfile>>(emptyList())
    private val voiceGuardianEngineRef = AtomicReference<com.venomai.free.voiceguardian.VoiceGuardianEngine?>(null)
    private val bluetoothMicActiveFlag = AtomicBoolean(false)
    private val isPausedForExternalMic = AtomicBoolean(false)
    @Volatile private var lastLoudspeakerEnabled: Boolean = true
    @Volatile private var lastMicGainBoostEnabled: Boolean = true

    data class ExternalMicAudioSnapshot(
        val wasRunning: Boolean,
        val prevMode: Int,
        val prevSpeakerphone: Boolean,
        val prevLoudspeakerEnabled: Boolean,
        val prevMicGainBoostEnabled: Boolean
    )

    @SuppressLint("MissingPermission")
    fun start(
        loudspeakerEnabled: Boolean,
        micGainBoostEnabled: Boolean,
        bargeInEnabled: Boolean = true,
        antiSelfInterruptGuard: Boolean = true,
        bargeInSensitivity: BargeInSensitivity = BargeInSensitivity.BALANCED,
        bargeInCooldownMs: Int = 420
    ) {
        if (!isRunning.compareAndSet(false, true)) return
        isPausedForExternalMic.set(false)
        lastLoudspeakerEnabled = loudspeakerEnabled
        lastMicGainBoostEnabled = micGainBoostEnabled
        bargeInEnabledFlag.set(bargeInEnabled)
        antiSelfInterruptGuardFlag.set(antiSelfInterruptGuard)
        bargeInSensitivityRef.set(bargeInSensitivity)
        bargeInCooldownMsRef.set(bargeInCooldownMs.coerceIn(300, 1500).toLong())
        engineStartedAtMs.set(System.currentTimeMillis())
        lastUserSpeechAtMs.set(0L)
        bargeInHoldUntilMs.set(0L)
        vad.reset()
        adaptiveBargeInGate.reset()
        voiceGate.reset()

        startAudioPipeline(loudspeakerEnabled, micGainBoostEnabled)
    }

    @SuppressLint("MissingPermission")
    private fun startAudioPipeline(loudspeakerEnabled: Boolean, micGainBoostEnabled: Boolean) {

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
                    android.util.Log.i("LiveAudioEngine", "Hardware AcousticEchoCanceler active=$aecEnabled")
                } else {
                    android.util.Log.w("LiveAudioEngine", "Hardware AcousticEchoCanceler unavailable on this device — using software echo guard")
                }
            } catch (e: Exception) {
                android.util.Log.w("LiveAudioEngine", "AcousticEchoCanceler init failed", e)
                aecEnabled = false
            }

            try {
                if (NoiseSuppressor.isAvailable()) {
                    noiseSuppressor = NoiseSuppressor.create(sessionId)?.apply {
                        setEnabled(true)
                        nsEnabled = this.enabled
                    }
                    android.util.Log.i("LiveAudioEngine", "Hardware NoiseSuppressor active=$nsEnabled")
                } else {
                    android.util.Log.w("LiveAudioEngine", "Hardware NoiseSuppressor unavailable on this device")
                }
            } catch (e: Exception) {
                android.util.Log.w("LiveAudioEngine", "NoiseSuppressor init failed", e)
                nsEnabled = false
            }

            try {
                if (micGainBoostEnabled && AutomaticGainControl.isAvailable()) {
                    automaticGainControl = AutomaticGainControl.create(sessionId)?.apply {
                        setEnabled(true)
                        agcEnabled = this.enabled
                    }
                    android.util.Log.i("LiveAudioEngine", "Hardware AutomaticGainControl active=$agcEnabled")
                } else if (micGainBoostEnabled) {
                    android.util.Log.w("LiveAudioEngine", "Hardware AutomaticGainControl unavailable on this device — using soft mic gain")
                }
            } catch (e: Exception) {
                android.util.Log.w("LiveAudioEngine", "AutomaticGainControl init failed", e)
                agcEnabled = false
            }

            aecActiveFlag.set(aecEnabled)
            nsActiveFlag.set(nsEnabled)
            agcActiveFlag.set(agcEnabled)
            onAudioEffectsStatus(aecEnabled, nsEnabled, agcEnabled, loudspeakerEnabled)

            val track = createOutputAudioTrack()
            synchronized(audioTrackLock) {
                audioTrack = track
                track.play()
            }
            record.startRecording()

            startCaptureLoop(record, micGainBoostEnabled)
            startPlaybackLoop()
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
                .setOnAudioFocusChangeListener { focusChange ->
                    if (isPausedForExternalMic.get()) return@setOnAudioFocusChangeListener
                    val currentMode = runCatching { audioManager.mode }.getOrDefault(AudioManager.MODE_NORMAL)
                    val isPhoneCall = currentMode == AudioManager.MODE_IN_CALL ||
                        currentMode == AudioManager.MODE_RINGTONE
                    if (isPhoneCall) {
                        scope.launch {
                            stop()
                            onExternalAudioFocusLost()
                        }
                    } else if (focusChange == AudioManager.AUDIOFOCUS_LOSS ||
                        focusChange == AudioManager.AUDIOFOCUS_LOSS_TRANSIENT
                    ) {
                        // External media (e.g., YouTube opened by Venom AI) took audio focus:
                        // keep output AudioTrack alive so Venom AI finishes speaking its confirmation!
                        bargeInHoldUntilMs.set(0L)
                    }
                }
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
            val bargePreBuffer = ArrayDeque<ByteArray>(12)
            val echoTailPreBuffer = ArrayDeque<ByteArray>(3)
            var bargeInConfirmFrames = 0
            var bargeInVoicedFrames = 0
            var agcPausedForPlayback = false
            var bargeInMissStreak = 0
            var talkConfirmStreak = 0
            var echoTailConfirmStreak = 0
            var wasStreamingUserSpeech = false
            var postSpeechSilenceFrames = 0
            var hybridSpeechOnsetFrames = 0
            var consecutiveEmptyReads = 0
            voiceGate.reset()

            while (isActive && isRunning.get()) {
                val read = record.read(chunkBuffer, 0, chunkBuffer.size)
                if (read <= 0) {
                    consecutiveEmptyReads++
                    if (consecutiveEmptyReads == 20 || consecutiveEmptyReads % 120 == 0) {
                        android.util.Log.w("LiveAudioEngine", "AudioRecord read stalled (code=$read, streak=$consecutiveEmptyReads)")
                    }
                    kotlinx.coroutines.delay(25L)
                    continue
                }
                consecutiveEmptyReads = 0
                if (read > 0) {
                    val data = if (read == chunkBuffer.size) {
                        chunkBuffer.copyOf()
                    } else {
                        chunkBuffer.copyOfRange(0, read)
                    }

                    val now = System.currentTimeMillis()
                    val isInBargeInHold = now < bargeInHoldUntilMs.get()
                    val elapsedSincePlayback = now - lastPlaybackActiveMs.get()
                    val strictEchoGuard = antiSelfInterruptGuardFlag.get()
                    val sensitivity = bargeInSensitivityRef.get()
                    val activeWindowMs = if (strictEchoGuard) 400L else ACTIVE_PLAYBACK_WINDOW_MS
                    val echoTailMs = if (strictEchoGuard) 1150L else ECHO_GATE_TAIL_MS
                    val isActivelyPlaying = !isInBargeInHold && LiveAudioPlaybackPolicy.isActivelyPlaying(
                        elevenModeActive = elevenModeActive,
                        queueNotEmpty = playbackQueue.isNotEmpty(),
                        elapsedSincePlaybackMs = elapsedSincePlayback,
                        activeWindowMs = activeWindowMs,
                        elevenDrainOrBuffering = elevenModeActive && (
                            hasPendingAudioToDrainForEleven() ||
                                elevenSinkGate?.isRoutedSpeakingOrBuffering() == true
                            )
                    )
                    val shouldPauseAgcNow = isActivelyPlaying && !bluetoothMicActiveFlag.get()
                    if (shouldPauseAgcNow != agcPausedForPlayback) {
                        agcPausedForPlayback = shouldPauseAgcNow
                        runCatching { automaticGainControl?.setEnabled(!shouldPauseAgcNow) }
                    }
                    val isInEchoTail = !isInBargeInHold && !isActivelyPlaying &&
                        elapsedSincePlayback <= echoTailMs

                    if (isMutedFlag.get()) {
                        bargeInConfirmFrames = 0
                        bargeInVoicedFrames = 0
                        talkConfirmStreak = 0
                        echoTailConfirmStreak = 0
                        echoTailPreBuffer.clear()
                        bargePreBuffer.clear()
                        voiceGate.reset()
                        if (wasStreamingUserSpeech) {
                            wasStreamingUserSpeech = false
                            postSpeechSilenceFrames = 0
                            onSpeechTurnEnded()
                        }
                        onSpeechConfidenceFrame(false, 0f)
                        onInputAmplitude(0f)
                        continue
                    }

                    val ownerConfig = ownerVoiceConfigRef.get()
                    val ownerTemporarilyPaused = ownerConfig.isTemporarilyPaused(now)
                    val voiceGuardian = voiceGuardianEngineRef.get()
                    val voiceGuardianActive = !ownerTemporarilyPaused && voiceGuardian?.isGateActive() == true
                    val enrolledOwners = enrolledOwnersRef.get()
                    val ownerGateActive = voiceGuardianActive || ownerConfig.isEffectivelyLocked(enrolledOwners.size, now)

                    val analysis = vad.analyzeFrame(
                        pcm16Le = data,
                        length = read,
                        isPlaybackActive = isActivelyPlaying || isInEchoTail,
                        aecActive = aecActiveFlag.get()
                    )
                    val warmupDone = (now - engineStartedAtMs.get()) >= TALK_METER_WARMUP_MS
                    val sustainedTalkFrame = warmupDone && isSustainedTalkSpeechFrame(analysis)

                    when {
                        isInBargeInHold -> {
                            // User confirmed barge-in: stream continuous unchopped PCM so full interrupting sentence is heard
                            bargeInConfirmFrames = 0
                            bargeInVoicedFrames = 0
                            bargeInMissStreak = 0
                            bargePreBuffer.clear()
                            synchronized(audioTrackLock) {
                                runCatching { audioTrack?.setVolume(1.0f) }
                            }
                            if (!ownerGateActive) {
                                if (sustainedTalkFrame) {
                                    talkConfirmStreak++
                                    if (talkConfirmStreak >= TALK_CONFIRM_CONSECUTIVE_FRAMES) {
                                        lastUserSpeechAtMs.set(now)
                                    }
                                } else {
                                    talkConfirmStreak = 0
                                }
                                onSpeechConfidenceFrame(analysis.isSpeechCandidate || sustainedTalkFrame, analysis.speechConfidence)
                                onInputAmplitude(analysis.rms)
                                if (micGainBoostEnabled && !agcActiveFlag.get()) {
                                    applySoftMicGain(data, read, gain = 1.10f)
                                }
                                onPcmCaptured(data)
                                continue
                            }
                            val bargeSpeechActive = sustainedTalkFrame ||
                                (analysis.isSpeechCandidate && !analysis.isTransientImpulse && analysis.rms >= maxOf(0.020f, analysis.noiseFloor * 1.5f))
                            if (sustainedTalkFrame) {
                                talkConfirmStreak++
                                if (talkConfirmStreak >= TALK_CONFIRM_CONSECUTIVE_FRAMES) {
                                    lastUserSpeechAtMs.set(now)
                                }
                            } else {
                                talkConfirmStreak = 0
                            }
                            if (bargeSpeechActive) {
                                postSpeechSilenceFrames = 0
                                wasStreamingUserSpeech = true
                                onSpeechConfidenceFrame(true, analysis.speechConfidence)
                                if (micGainBoostEnabled && !agcActiveFlag.get()) {
                                    applySoftMicGain(data, read, gain = 1.10f)
                                }
                                onInputAmplitude(analysis.rms)
                                onPcmCaptured(data)
                            } else {
                                onSpeechConfidenceFrame(false, analysis.speechConfidence)
                                onInputAmplitude(0f)
                                if (wasStreamingUserSpeech) {
                                    postSpeechSilenceFrames++
                                    if (postSpeechSilenceFrames <= 4) {
                                        onPcmCaptured(if (read == CAPTURE_CHUNK_BYTES) silenceChunk else ByteArray(read))
                                    } else {
                                        // User finished interrupting speech -> release hold & signal turn end immediately
                                        bargeInHoldUntilMs.set(0L)
                                        wasStreamingUserSpeech = false
                                        postSpeechSilenceFrames = 0
                                        onSpeechTurnEnded()
                                    }
                                }
                            }
                        }

                        isActivelyPlaying -> {
                            val currentSpeakerRms = java.lang.Float.intBitsToFloat(lastOutputRmsBits.get())
                            onPlaybackPcmForStopSpotter(data, read, analysis.rms, currentSpeakerRms, aecActiveFlag.get())
                            val strongUserSpeech = shouldConfirmBargeInFrame(
                                analysis = analysis,
                                sensitivity = sensitivity,
                                antiSelfInterruptGuard = strictEchoGuard,
                                speakerOutputRms = currentSpeakerRms,
                                aecActive = aecActiveFlag.get()
                            )
                            val sensLevel = when (sensitivity) {
                                BargeInSensitivity.LOW -> 0
                                BargeInSensitivity.BALANCED -> 1
                                BargeInSensitivity.HIGH -> 2
                            }
                            val dualGateEval = if (bargeInEnabledFlag.get() && now >= bargeInCooldownUntilMs.get()) {
                                adaptiveBargeInGate.evaluatePlaybackFrame(
                                    rms = analysis.rms,
                                    isSpeechCandidate = analysis.isSpeechCandidate && (
                                        strongUserSpeech || (
                                            !EchoShieldPolicy.shouldRequireStrongSpeechOnPlayback(
                                                strictEchoGuard = strictEchoGuard,
                                                isHeadsetOrBluetooth = bluetoothMicActiveFlag.get()
                                            ) && adaptiveBargeInGate.effectiveEnvironment() == AmbientEnvironment.QUIET_ROOM
                                        )
                                    ),
                                    isVoicedSpeech = analysis.isVoicedSpeech,
                                    isTransientImpulse = analysis.isTransientImpulse,
                                    speechConfidence = analysis.speechConfidence,
                                    sensitivityLevel = sensLevel,
                                    aecActive = aecActiveFlag.get(),
                                    ownerEnrolled = voiceGuardianActive || enrolledOwners.isNotEmpty(),
                                    strictOwnerLockEnabled = ownerGateActive,
                                    ownerMatched = null
                                )
                            } else {
                                null
                            }

                            if (dualGateEval != null && dualGateEval.action in setOf(
                                    BargeInGateAction.DUCK_ONSET,
                                    BargeInGateAction.VERIFY_OWNER_REQUIRED,
                                    BargeInGateAction.TRIGGER_INTERRUPT
                                )
                            ) {
                                bargeInMissStreak = 0
                                // Smooth ChatGPT-grade 30% volume ducking on initial speech onset
                                synchronized(audioTrackLock) {
                                    runCatching { audioTrack?.setVolume(dualGateEval.targetPlaybackVolume.coerceIn(0f, 1f)) }
                                }
                                if (bargePreBuffer.size >= MAX_PRE_BUFFER_FRAMES) {
                                    bargePreBuffer.removeFirst()
                                }
                                bargePreBuffer.addLast(data)

                                if (dualGateEval.action == BargeInGateAction.DUCK_ONSET) {
                                    talkConfirmStreak = 0
                                    val suppressUnconfirmed = EchoShieldPolicy.shouldSuppressUnconfirmedOnsetPcm(
                                        ownerGateActive = ownerGateActive,
                                        strictEchoGuard = strictEchoGuard,
                                        isHeadsetOrBluetooth = bluetoothMicActiveFlag.get()
                                    )
                                    if (suppressUnconfirmed) {
                                        // Keep onset syllables in bargePreBuffer; send silence so speaker echo cannot trigger Gemini server VAD
                                        onInputAmplitude(0f)
                                        onPcmCaptured(if (read == CAPTURE_CHUNK_BYTES) silenceChunk else ByteArray(read))
                                    } else {
                                        // Fast headset path when Strict Echo Shield & Owner Lock are off
                                        onInputAmplitude(analysis.rms)
                                        onPcmCaptured(data)
                                    }
                                } else {
                                    val gateAllowed = if (dualGateEval.action == BargeInGateAction.TRIGGER_INTERRUPT) {
                                        true
                                    } else {
                                        val decision = evaluateBufferedSpeaker(
                                            frames = bargePreBuffer,
                                            owners = enrolledOwners,
                                            config = ownerConfig,
                                            isAiSpeaking = true,
                                            isBluetoothMic = bluetoothMicActiveFlag.get(),
                                            ambientFloor = dualGateEval.ambientNoiseFloor,
                                            forceVoiceprintCheck = dualGateEval.ownerGateRequired
                                        )
                                        val bargeReqId = if (decision.allowed) "vt_" + UUID.randomUUID().toString().replace("-", "").take(8) else null
                                        onVoiceGateDecision(decision, dualGateEval.ambientNoiseFloor, decision.allowed, bargeReqId)
                                        if (decision.allowed && decision.matchedOwnerId != "voice_guardian_owner") {
                                            maybeAutoAdaptOwner(bargePreBuffer, decision, ownerConfig)
                                        }
                                        decision.allowed
                                    }

                                    if (gateAllowed) {
                                        val reqId = voiceGate.activeRequestId ?: ("vt_" + UUID.randomUUID().toString().replace("-", "").take(8))
                                        voiceGate.markAcceptedFromBargeIn(reqId)
                                        talkConfirmStreak = TALK_CONFIRM_CONSECUTIVE_FRAMES
                                        lastUserSpeechAtMs.set(now)
                                        bargeInHoldUntilMs.set(now + BARGE_IN_DROP_HOLD_MS)
                                        bargeInCooldownUntilMs.set(now + bargeInCooldownMsRef.get())
                                        confirmedBargeInCount.incrementAndGet()
                                        lastInterruptReasonRef.set(
                                            if (dualGateEval.environment == AmbientEnvironment.NOISY_CROWD) {
                                                "Crowd Shield Owner Barge-In"
                                            } else {
                                                "Quiet Room Dual-Gate Barge-In"
                                            }
                                        )
                                        lastInterruptAtMsRef.set(now)
                                        adaptiveBargeInGate.resetOnsetCounters()
                                        android.util.Log.i("LiveAudioEngine", "[BARGE_IN_DIAG] LOCAL_VAD_CONFIRMED env=${dualGateEval.environment} snr=${"%.1f".format(dualGateEval.snrDb)}dB floor=${"%.3f".format(dualGateEval.ambientNoiseFloor)} preRollFrames=${bargePreBuffer.size}")
                                        flushPlayback()
                                        onUserBargeIn()
                                        bargeInConfirmFrames = 0
                                        bargeInVoicedFrames = 0
                                        onInputAmplitude(analysis.rms)
                                        while (bargePreBuffer.isNotEmpty()) {
                                            onPcmCaptured(bargePreBuffer.removeFirst())
                                        }
                                    } else {
                                        // Non-owner / TV / crowd noise: silently drop, restore full volume, do NOT pollute audioStreamEnd
                                        bargeInConfirmFrames = 0
                                        bargeInVoicedFrames = 0
                                        talkConfirmStreak = 0
                                        adaptiveBargeInGate.resetOnsetCounters()
                                        bargePreBuffer.clear()
                                        suppressedEchoCount.incrementAndGet()
                                        synchronized(audioTrackLock) {
                                            runCatching { audioTrack?.setVolume(1.0f) }
                                        }
                                        onInputAmplitude(0f)
                                        onPcmCaptured(if (read == CAPTURE_CHUNK_BYTES) silenceChunk else ByteArray(read))
                                    }
                                }
                            } else {
                                if (analysis.isSpeechCandidate && (!strongUserSpeech || dualGateEval?.action == BargeInGateAction.BLOCK_NOISE)) {
                                    suppressedEchoCount.incrementAndGet()
                                }
                                bargeInMissStreak++
                                if (bargeInMissStreak > 1) {
                                    bargeInConfirmFrames = 0
                                    bargeInVoicedFrames = 0
                                    adaptiveBargeInGate.resetOnsetCounters()
                                    bargePreBuffer.clear()
                                    synchronized(audioTrackLock) {
                                        runCatching { audioTrack?.setVolume(1.0f) }
                                    }
                                }
                                talkConfirmStreak = 0
                                onInputAmplitude(0f)
                                onPcmCaptured(if (read == CAPTURE_CHUNK_BYTES) silenceChunk else ByteArray(read))
                            }
                        }

                        isInEchoTail && !ownerGateActive -> {
                            bargeInConfirmFrames = 0
                            bargeInVoicedFrames = 0
                            bargePreBuffer.clear()
                            val allowTailSpeech = shouldBreakEchoTail(
                                analysis = analysis,
                                sensitivity = sensitivity,
                                antiSelfInterruptGuard = strictEchoGuard
                            )
                            if (allowTailSpeech) {
                                echoTailConfirmStreak++
                                if (echoTailPreBuffer.size >= 3) echoTailPreBuffer.removeFirst()
                                echoTailPreBuffer.addLast(data)
                            } else {
                                echoTailConfirmStreak = 0
                                echoTailPreBuffer.clear()
                            }
                            if (allowTailSpeech && echoTailConfirmStreak >= 3) {
                                lastPlaybackActiveMs.set(0L)
                                echoTailConfirmStreak = 0
                                if (sustainedTalkFrame) {
                                    talkConfirmStreak++
                                    if (talkConfirmStreak >= TALK_CONFIRM_CONSECUTIVE_FRAMES) {
                                        lastUserSpeechAtMs.set(now)
                                    }
                                } else {
                                    talkConfirmStreak = 0
                                }
                                onSpeechConfidenceFrame(true, analysis.speechConfidence)
                                onInputAmplitude(analysis.rms)
                                wasStreamingUserSpeech = true
                                postSpeechSilenceFrames = 0
                                while (echoTailPreBuffer.isNotEmpty()) {
                                    val buffered = echoTailPreBuffer.removeFirst()
                                    if (micGainBoostEnabled && !agcActiveFlag.get()) {
                                        applySoftMicGain(buffered, buffered.size, gain = 1.10f)
                                    }
                                    onPcmCaptured(buffered)
                                }
                            } else {
                                if (analysis.isSpeechCandidate) {
                                    suppressedEchoCount.incrementAndGet()
                                }
                                talkConfirmStreak = 0
                                onSpeechConfidenceFrame(false, analysis.speechConfidence)
                                onInputAmplitude(0f)
                                onPcmCaptured(if (read == CAPTURE_CHUNK_BYTES) silenceChunk else ByteArray(read))
                            }
                        }

                        else -> {
                            bargeInConfirmFrames = 0
                            bargeInVoicedFrames = 0
                            echoTailConfirmStreak = 0
                            echoTailPreBuffer.clear()
                            bargePreBuffer.clear()

                            if (!ownerGateActive) {
                                // Continuously update rolling ambient noise floor during non-speech idle frames
                                if (!analysis.isSpeechCandidate && !sustainedTalkFrame) {
                                    adaptiveBargeInGate.recordAmbientFrame(analysis.rms)
                                }
                                // Stream continuous, unchopped 16kHz PCM directly to Gemini Live server VAD
                                // (matches v1.0.371 baseline) so multi-step commands and natural mid-sentence
                                // pauses are NEVER prematurely ended by client-side audioStreamEnd.
                                if (sustainedTalkFrame) {
                                    talkConfirmStreak++
                                    if (talkConfirmStreak >= TALK_CONFIRM_CONSECUTIVE_FRAMES) {
                                        lastUserSpeechAtMs.set(now)
                                    }
                                } else {
                                    talkConfirmStreak = 0
                                }
                                hybridSpeechOnsetFrames = 0
                                postSpeechSilenceFrames = 0
                                onSpeechConfidenceFrame(analysis.isSpeechCandidate || sustainedTalkFrame, analysis.speechConfidence)
                                onInputAmplitude(analysis.rms)
                                if (micGainBoostEnabled && !agcActiveFlag.get()) {
                                    applySoftMicGain(data, read, gain = 1.10f)
                                }
                                onPcmCaptured(data)
                                continue
                            }

                            val isSpeechEnergy = analysis.rms >= maxOf(0.009f, analysis.noiseFloor * 1.30f) &&
                                !analysis.isTransientImpulse &&
                                analysis.voiceBandRatio >= 0.26f &&
                                analysis.speechConfidence >= 0.18f

                            val outcome = voiceGate.processIdleFrame(
                                frame = data,
                                isSpeechCandidate = analysis.isSpeechCandidate,
                                isVoicedOrSpeechEnergy = isSpeechEnergy,
                                ownerGateActive = ownerGateActive,
                                nowMs = now,
                                verifyWindowFn = { combinedPcm ->
                                    if (voiceGuardianActive && voiceGuardian != null) {
                                        val vg = voiceGuardian.verifyPcm16Bytes(
                                            pcmBytes = combinedPcm,
                                            sampleRateHz = INPUT_SAMPLE_RATE,
                                            minSpeechDurationMs = com.venomai.free.voiceguardian.VoiceGuardianMath.MIN_RUNTIME_IDLE_SPEECH_MS
                                        )
                                        VoiceVerificationDecision(
                                            allowed = vg.isOwner,
                                            similarity = vg.score,
                                            matchedOwnerId = if (vg.isOwner) "voice_guardian_owner" else null,
                                            matchedOwnerName = if (vg.isOwner) "Voice Guardian Owner" else null,
                                            reason = vg.reason,
                                            usedThreshold = voiceGuardian.currentThreshold()
                                        )
                                    } else {
                                        SpeakerEmbeddingEngine.verifyWindow(
                                            pcm16Le = combinedPcm,
                                            length = combinedPcm.size,
                                            enrolledOwners = enrolledOwners,
                                            config = ownerConfig,
                                            isAiSpeaking = false,
                                            isBluetoothMic = bluetoothMicActiveFlag.get(),
                                            ambientNoiseFloor = analysis.noiseFloor
                                        )
                                    }
                                }
                            )

                            when (outcome) {
                                is VoiceGateStateMachine.FrameOutcome.PassAudio -> {
                                    if (sustainedTalkFrame) {
                                        talkConfirmStreak++
                                        if (talkConfirmStreak >= TALK_CONFIRM_CONSECUTIVE_FRAMES) {
                                            lastUserSpeechAtMs.set(now)
                                        }
                                    } else {
                                        talkConfirmStreak = 0
                                    }
                                    if (outcome.acceptedNow && outcome.decision != null) {
                                        if (outcome.decision.allowed) {
                                            lastUserSpeechAtMs.set(now)
                                        }
                                        onVoiceGateDecision(outcome.decision, analysis.noiseFloor, true, outcome.requestId)
                                        if (outcome.decision.matchedOwnerId != "voice_guardian_owner") {
                                            val dq = ArrayDeque<ByteArray>(outcome.chunks.size)
                                            dq.addAll(outcome.chunks)
                                            maybeAutoAdaptOwner(dq, outcome.decision, ownerConfig)
                                        }
                                    }
                                    wasStreamingUserSpeech = true
                                    postSpeechSilenceFrames = 0
                                    onSpeechConfidenceFrame(true, analysis.speechConfidence)
                                    onInputAmplitude(analysis.rms)
                                    for (chunk in outcome.chunks) {
                                        if (micGainBoostEnabled && !agcActiveFlag.get()) {
                                            applySoftMicGain(chunk, chunk.size, gain = 1.10f)
                                        }
                                        onPcmCaptured(chunk)
                                    }
                                }
                                is VoiceGateStateMachine.FrameOutcome.DropSilence -> {
                                    if (!analysis.isSpeechCandidate) {
                                        adaptiveBargeInGate.recordAmbientFrame(analysis.rms)
                                    }
                                    talkConfirmStreak = 0
                                    outcome.decision?.let { d ->
                                        onVoiceGateDecision(d, analysis.noiseFloor, false, null)
                                    }
                                    onSpeechConfidenceFrame(false, analysis.speechConfidence)
                                    onInputAmplitude(0f)
                                    if (wasStreamingUserSpeech) {
                                        postSpeechSilenceFrames++
                                        if (postSpeechSilenceFrames <= 8) {
                                            // Send 320ms clean silence tail so server VAD closes the turn cleanly
                                            onPcmCaptured(if (read == CAPTURE_CHUNK_BYTES) silenceChunk else ByteArray(read))
                                        } else {
                                            // Flush cached audio immediately on Gemini Live so response starts without 15-30s delay
                                            wasStreamingUserSpeech = false
                                            postSpeechSilenceFrames = 0
                                            onSpeechTurnEnded()
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    private fun createOutputAudioTrack(): AudioTrack {
        val minPlayBuf = AudioTrack.getMinBufferSize(
            OUTPUT_SAMPLE_RATE,
            AudioFormat.CHANNEL_OUT_MONO,
            AudioFormat.ENCODING_PCM_16BIT
        ).coerceAtLeast(4800)
        val bufferSize = (minPlayBuf * 2).coerceAtLeast(9600)
        // USAGE_VOICE_COMMUNICATION + CONTENT_TYPE_SPEECH enables Android hardware AEC reference
        return AudioTrack.Builder()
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
            .setBufferSizeInBytes(bufferSize)
            .setPerformanceMode(AudioTrack.PERFORMANCE_MODE_LOW_LATENCY)
            .build()
    }

    private fun recreateAudioTrackLocked(): AudioTrack? {
        try {
            audioTrack?.let { old ->
                try { old.pause() } catch (_: Exception) {}
                try { old.flush() } catch (_: Exception) {}
                try { old.stop() } catch (_: Exception) {}
                try { old.release() } catch (_: Exception) {}
            }
        } catch (_: Exception) {}
        return try {
            val fresh = createOutputAudioTrack()
            fresh.play()
            audioTrack = fresh
            writtenFramesSinceFlush.set(0L)
            fresh
        } catch (_: Exception) {
            audioTrack = null
            writtenFramesSinceFlush.set(0L)
            null
        }
    }

    private fun startPlaybackLoop() {
        playbackJob = scope.launch {
            Process.setThreadPriority(Process.THREAD_PRIORITY_URGENT_AUDIO)
            while (isActive && isRunning.get()) {
                try {
                    val entry = playbackQueue.take()
                    val chunk = entry.bytes
                    if (!isRunning.get()) break
                    val gen = playbackGeneration.get()
                    if (System.currentTimeMillis() < bargeInHoldUntilMs.get()) {
                        continue
                    }
                    val rms = calculateNormalizedRms(chunk, chunk.size)
                    lastOutputRmsBits.set(java.lang.Float.floatToRawIntBits(rms))
                    lastPlaybackActiveMs.set(System.currentTimeMillis())
                    onOutputAmplitude(rms)

                    // Write in 40ms sub-chunks (1920 bytes @ 24kHz 16-bit mono) so flushPlayback() interrupts in <40ms without AudioTrack lock contention
                    var offset = 0
                    while (offset < chunk.size && isRunning.get()) {
                        if (playbackGeneration.get() != gen || System.currentTimeMillis() < bargeInHoldUntilMs.get()) {
                            break
                        }
                        val subLen = minOf(PLAYBACK_SUBCHUNK_BYTES, chunk.size - offset) and 1.inv()
                        if (subLen < 2) break

                        val written = synchronized(audioTrackLock) {
                            // Check epoch & route under the EXACT same lock as flush() when routed via ElevenLabs.
                            if (entry.isRouted && elevenSinkGate?.canWrite(entry.epoch, entry.sourceId) == false) {
                                return@synchronized WRITE_REJECTED_BY_GATE
                            }
                            var track = audioTrack
                            if (track == null || track.state != AudioTrack.STATE_INITIALIZED) {
                                track = recreateAudioTrackLocked()
                            }
                            if (track == null) return@synchronized -1
                            if (track.playState != AudioTrack.PLAYSTATE_PLAYING) {
                                try {
                                    track.play()
                                } catch (_: Exception) {
                                    track = recreateAudioTrackLocked() ?: return@synchronized -1
                                }
                            }
                            LiveSpeechPlaybackSync.markChunkWritten()
                            val res = track.write(chunk, offset, subLen, AudioTrack.WRITE_BLOCKING)
                            val finalRes = if (res < 0) {
                                // Self-heal AudioTrack on ERROR_DEAD_OBJECT / HAL reset so voice never goes silent
                                val healed = recreateAudioTrackLocked()
                                if (healed != null) {
                                    healed.write(chunk, offset, subLen, AudioTrack.WRITE_BLOCKING)
                                } else {
                                    res
                                }
                            } else {
                                res
                            }
                            if (finalRes > 0) {
                                writtenFramesSinceFlush.addAndGet((finalRes / 2).toLong())
                            }
                            finalRes
                        }
                        if (written == WRITE_REJECTED_BY_GATE || written <= 0) break
                        offset += written
                    }

                    // Only refresh lastPlaybackActiveMs if flushPlayback() did not run during write
                    if (playbackGeneration.get() == gen && System.currentTimeMillis() >= bargeInHoldUntilMs.get()) {
                        lastPlaybackActiveMs.set(System.currentTimeMillis())
                    }
                    val keepAmplitudeAlive = LiveAudioPlaybackPolicy.shouldEmitIdleAmplitudeZero(
                        elevenModeActive = elevenModeActive,
                        queueIsEmpty = playbackQueue.isEmpty(),
                        elevenStillDrainingOrBuffering = elevenModeActive && (
                            hasPendingAudioToDrainForEleven() ||
                                elevenSinkGate?.isRoutedSpeakingOrBuffering() == true
                            )
                    )
                    if (keepAmplitudeAlive) {
                        lastOutputRmsBits.set(0)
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

    /**
     * Returns true ONLY while an active live conversation is occurring (sustained voiced
     * user speech into unmuted mic or AI actively playing audio, within a brief turn grace window).
     */
    fun isConversationActivelyOngoing(hangoverMs: Long = 950L): Boolean {
        if (!isRunning.get()) return false
        val now = System.currentTimeMillis()
        val aiActive = playbackQueue.isNotEmpty() || (now - lastPlaybackActiveMs.get()) <= hangoverMs
        val userActive = !isMutedFlag.get() && (now - lastUserSpeechAtMs.get()) <= hangoverMs
        return aiActive || userActive
    }

    fun clearBargeInGate() {
        bargeInHoldUntilMs.set(0L)
        synchronized(audioTrackLock) {
            runCatching { audioTrack?.setVolume(1.0f) }
        }
    }

    fun resetVadForNextTurn() {
        vad.resetForNextTurn()
    }

    fun updateHybridVadConfig(userVadSilenceMs: Int) {
        hybridEndHangFramesRef.set(
            LiveModelCapabilities.computeHybridEndHangFrames(
                frameDurationMs = 40,
                userVadSilenceMs = userVadSilenceMs
            )
        )
    }

    fun updateOwnerVoiceGate(config: OwnerVoiceConfig, owners: List<OwnerVoiceProfile>) {
        ownerVoiceConfigRef.set(config)
        enrolledOwnersRef.set(owners)
    }

    fun setVoiceGuardianEngine(engine: com.venomai.free.voiceguardian.VoiceGuardianEngine?) {
        voiceGuardianEngineRef.set(engine)
    }

    private fun evaluateBufferedSpeaker(
        frames: ArrayDeque<ByteArray>,
        owners: List<OwnerVoiceProfile>,
        config: OwnerVoiceConfig,
        isAiSpeaking: Boolean,
        isBluetoothMic: Boolean,
        ambientFloor: Float,
        forceVoiceprintCheck: Boolean = false
    ): VoiceVerificationDecision {
        val out = ByteArrayOutputStream(frames.size * CAPTURE_CHUNK_BYTES)
        for (chunk in frames) {
            out.write(chunk)
        }
        val pcm = out.toByteArray()
        val guardian = voiceGuardianEngineRef.get()
        if (guardian != null && (guardian.isGateActive() || (forceVoiceprintCheck && owners.isEmpty()))) {
            val minMs = if (isAiSpeaking) {
                com.venomai.free.voiceguardian.VoiceGuardianMath.MIN_RUNTIME_BARGE_IN_SPEECH_MS
            } else {
                com.venomai.free.voiceguardian.VoiceGuardianMath.MIN_RUNTIME_IDLE_SPEECH_MS
            }
            val vg = guardian.verifyPcm16Bytes(pcm, INPUT_SAMPLE_RATE, minSpeechDurationMs = minMs)
            return VoiceVerificationDecision(
                allowed = vg.isOwner,
                similarity = vg.score,
                matchedOwnerId = if (vg.isOwner) "voice_guardian_owner" else null,
                matchedOwnerName = if (vg.isOwner) "Voice Guardian Owner" else null,
                reason = vg.reason,
                usedThreshold = guardian.currentThreshold()
            )
        }
        val effectiveConfig = if (forceVoiceprintCheck && owners.isNotEmpty()) {
            config.copy(ownerLockEnabled = true, temporaryPauseUntilMs = 0L)
        } else {
            config
        }
        return SpeakerEmbeddingEngine.verifyWindow(
            pcm16Le = pcm,
            length = pcm.size,
            enrolledOwners = owners,
            config = effectiveConfig,
            isAiSpeaking = isAiSpeaking,
            isBluetoothMic = isBluetoothMic,
            ambientNoiseFloor = ambientFloor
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

    fun setElevenLabsSinkGate(gate: AudioSinkGate?) {
        elevenSinkGate = gate
    }

    fun setElevenLabsModeActive(active: Boolean) {
        elevenModeActive = active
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
        playbackQueue.offer(QueuedPcm(alignedBytes))
        return true
    }

    fun enqueueRoutedOutputPcm(pcm24kBytes: ByteArray, epoch: Long, sourceId: Int): Boolean {
        if (!isRunning.get() || pcm24kBytes.size < 2) return false
        if (System.currentTimeMillis() < bargeInHoldUntilMs.get()) return false
        val alignedLen = pcm24kBytes.size and 1.inv()
        val alignedBytes = if (alignedLen == pcm24kBytes.size) pcm24kBytes else pcm24kBytes.copyOf(alignedLen)
        lastPlaybackActiveMs.set(System.currentTimeMillis())
        playbackQueue.offer(QueuedPcm(alignedBytes, epoch = epoch, sourceId = sourceId, isRouted = true))
        return true
    }

    fun hasPendingAudioToDrainForEleven(): Boolean {
        if (playbackQueue.isNotEmpty()) return true
        val writtenFrames = writtenFramesSinceFlush.get()
        if (writtenFrames <= 0L) return false
        val headFrames = synchronized(audioTrackLock) {
            val track = audioTrack ?: return@synchronized writtenFrames
            if (track.state != AudioTrack.STATE_INITIALIZED) return@synchronized writtenFrames
            runCatching { track.playbackHeadPosition.toLong() and 0xFFFFFFFFL }.getOrDefault(writtenFrames)
        }
        return LiveAudioPlaybackPolicy.hasUnplayedFrames(writtenFrames, headFrames)
    }

    fun setBargeInEnabled(enabled: Boolean) {
        bargeInEnabledFlag.set(enabled)
    }

    fun setAntiSelfInterruptGuard(enabled: Boolean) {
        antiSelfInterruptGuardFlag.set(enabled)
    }

    fun setBargeInSensitivity(sensitivity: BargeInSensitivity) {
        bargeInSensitivityRef.set(sensitivity)
    }

    fun setBargeInCooldownMs(cooldownMs: Int) {
        bargeInCooldownMsRef.set(cooldownMs.coerceIn(400, 1500).toLong())
    }

    fun setBargeInGateMode(mode: BargeInGateMode) {
        adaptiveBargeInGate.setMode(mode)
    }

    fun recordExternalInterrupt(reason: String, wasSuppressed: Boolean = false) {
        if (wasSuppressed) {
            suppressedEchoCount.incrementAndGet()
        } else {
            lastInterruptReasonRef.set(reason)
            lastInterruptAtMsRef.set(System.currentTimeMillis())
        }
    }

    fun resetInterruptTelemetry() {
        suppressedEchoCount.set(0)
        confirmedBargeInCount.set(0)
        lastInterruptReasonRef.set("None")
        lastInterruptAtMsRef.set(0L)
    }

    fun currentInterruptTelemetry(): InterruptGateTelemetry {
        val snap = adaptiveBargeInGate.snapshot()
        return InterruptGateTelemetry(
            aecHardwareActive = aecActiveFlag.get(),
            nsHardwareActive = nsActiveFlag.get(),
            agcHardwareActive = agcActiveFlag.get(),
            confirmedBargeInCount = confirmedBargeInCount.get(),
            suppressedEchoInterruptCount = suppressedEchoCount.get(),
            lastInterruptReason = lastInterruptReasonRef.get(),
            lastInterruptAtMs = lastInterruptAtMsRef.get(),
            ambientEnvironmentLabel = snap.environment.label,
            isCrowdShieldActive = snap.environment == AmbientEnvironment.NOISY_CROWD,
            ambientNoiseDbFs = snap.ambientNoiseDbFs,
            lastSnrDb = snap.lastSnrDb,
            ownerGateRequired = snap.ownerGateRequired,
            bargeInGateModeId = snap.mode.id
        )
    }

    fun isActivelyPlayingAudio(): Boolean {
        val now = System.currentTimeMillis()
        val elapsed = now - lastPlaybackActiveMs.get()
        return LiveAudioPlaybackPolicy.isActivelyPlaying(
            elevenModeActive = elevenModeActive,
            queueNotEmpty = playbackQueue.isNotEmpty(),
            elapsedSincePlaybackMs = elapsed,
            activeWindowMs = 320L,
            elevenDrainOrBuffering = elevenModeActive && (
                hasPendingAudioToDrainForEleven() ||
                    elevenSinkGate?.isRoutedSpeakingOrBuffering() == true
                )
        )
    }

    fun lastAudioPlaybackTimestampMs(): Long = lastPlaybackActiveMs.get()

    fun flushAudioTrackOnlyForRouter() {
        playbackGeneration.incrementAndGet()
        playbackQueue.clear()
        lastPlaybackActiveMs.set(0L)
        lastOutputRmsBits.set(0)
        onOutputAmplitude(0f)
        synchronized(audioTrackLock) {
            writtenFramesSinceFlush.set(0L)
            try {
                audioTrack?.let { track ->
                    if (track.state == AudioTrack.STATE_INITIALIZED) {
                        if (track.playState == AudioTrack.PLAYSTATE_PLAYING) {
                            track.pause()
                        }
                        track.flush()
                        runCatching { track.setVolume(1.0f) }
                        track.play()
                    }
                }
            } catch (_: Exception) {
                recreateAudioTrackLocked()
            }
        }
    }

    fun flushPlayback() {
        playbackGeneration.incrementAndGet()
        playbackQueue.clear()
        lastPlaybackActiveMs.set(0L)
        lastOutputRmsBits.set(0)
        onOutputAmplitude(0f)
        synchronized(audioTrackLock) {
            elevenSinkGate?.onFlushEpochIncrementLocked()
            writtenFramesSinceFlush.set(0L)
            try {
                audioTrack?.let { track ->
                    if (track.state == AudioTrack.STATE_INITIALIZED) {
                        if (track.playState == AudioTrack.PLAYSTATE_PLAYING) {
                            track.pause()
                        }
                        track.flush()
                        runCatching { track.setVolume(1.0f) }
                        track.play()
                    }
                }
            } catch (_: Exception) {
                recreateAudioTrackLocked()
            }
        }
        elevenSinkGate?.onFlushAfterUnlock()
    }

    /**
     * 3-layer mic/audio release for external recording (e.g., WhatsApp voice note mic hold):
     * 1) Stop & release AudioRecord + hardware effects + active AudioTrack playback.
     * 2) Abandon AudioFocusRequest so OS releases communication audio ownership.
     * 3) Clear communication device and switch AudioManager to MODE_NORMAL.
     */
    @Suppress("DEPRECATION")
    fun pauseAndReleaseForExternalMic(): ExternalMicAudioSnapshot {
        val wasRunning = isRunning.get()
        val prevMode = runCatching { audioManager.mode }.getOrDefault(AudioManager.MODE_NORMAL)
        val prevSpeaker = runCatching { audioManager.isSpeakerphoneOn }.getOrDefault(false)
        val snap = ExternalMicAudioSnapshot(
            wasRunning = wasRunning,
            prevMode = prevMode,
            prevSpeakerphone = prevSpeaker,
            prevLoudspeakerEnabled = lastLoudspeakerEnabled,
            prevMicGainBoostEnabled = lastMicGainBoostEnabled
        )
        isPausedForExternalMic.set(true)
        captureJob?.cancel()
        captureJob = null
        playbackJob?.cancel()
        playbackJob = null
        playbackGeneration.incrementAndGet()
        playbackQueue.clear()
        lastPlaybackActiveMs.set(0L)
        lastOutputRmsBits.set(0)
        onInputAmplitude(0f)
        onOutputAmplitude(0f)
        cleanupHardware()
        restoreAudioRouting()
        return snap
    }

    /**
     * Restores AudioFocus, communication routing, speakerphone, AudioTrack, and AudioRecord
     * capture after external mic recording finishes — ONLY if LiveAudioEngine was running before
     * and has not been explicitly stopped in the meantime.
     */
    @Suppress("DEPRECATION")
    fun resumeAfterExternalMic(snapshot: ExternalMicAudioSnapshot) {
        if (!snapshot.wasRunning || !isRunning.get()) {
            isPausedForExternalMic.set(false)
            return
        }
        if (!isPausedForExternalMic.compareAndSet(true, false)) return
        vad.reset()
        adaptiveBargeInGate.reset()
        voiceGate.reset()
        lastUserSpeechAtMs.set(0L)
        bargeInHoldUntilMs.set(0L)
        startAudioPipeline(snapshot.prevLoudspeakerEnabled, snapshot.prevMicGainBoostEnabled)
    }

    fun stop() {
        isPausedForExternalMic.set(false)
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
        lastUserSpeechAtMs.set(0L)
        bargeInHoldUntilMs.set(0L)
        vad.reset()
        adaptiveBargeInGate.reset()
        voiceGate.reset()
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

        synchronized(audioTrackLock) {
            try {
                audioTrack?.pause()
                audioTrack?.flush()
                audioTrack?.stop()
            } catch (_: Exception) {}
            try { audioTrack?.release() } catch (_: Exception) {}
            audioTrack = null
        }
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
        // Active playback window & post-speech echo tail (absorbs full AudioTrack hardware buffer + room reverb)
        private const val ACTIVE_PLAYBACK_WINDOW_MS = 320L
        private const val ECHO_GATE_TAIL_MS = 900L
        // 20ms of 24kHz 16-bit mono PCM = 960 bytes for ultra-snappy <20ms interrupt latency
        private const val PLAYBACK_SUBCHUNK_BYTES = 960
        private const val WRITE_REJECTED_BY_GATE = -2
        // Drop residual server audio packets briefly (420ms) after local barge-in; auto-cleared immediately on new responseId
        private const val BARGE_IN_DROP_HOLD_MS = 280L
        // Keep up to 5 frames (200ms) pre-speech buffer so interrupting opening syllables are never clipped
        private const val MAX_PRE_BUFFER_FRAMES = 12
        private const val BARGE_IN_COOLDOWN_MS = 480L
        // 10 * 40ms = 400ms rolling pre-buffer so opening syllables are never clipped
        private const val IDLE_PRE_BUFFER_FRAMES = 10
        // 5 * 40ms = 200ms voiced onset window for instant <15ms speaker verification
        private const val OWNER_VERIFY_WINDOW_FRAMES = 8
        // 20 * 40ms = 800ms utterance grace hangover so Owner speech never cuts off mid-sentence
        private const val OWNER_UTTERANCE_HANGOVER_FRAMES = 20
        private const val REJECT_COOLDOWN_MS = 900L
        // Talk-time quota guard: ignore mic-startup ambient transient + require 5 voiced frames (200ms)
        private const val TALK_METER_WARMUP_MS = 750L
        private const val TALK_CONFIRM_CONSECUTIVE_FRAMES = 5

        /**
         * Strict sustained voiced-speech gate used for Free Talk-Time metering so room fans,
         * AC hum, traffic noise, wind, claps, and mic hiss never advance the Free quota timer.
         */
        fun shouldConfirmBargeInFrame(
            analysis: VadFrameAnalysis,
            sensitivity: BargeInSensitivity,
            antiSelfInterruptGuard: Boolean,
            speakerOutputRms: Float = 0f,
            aecActive: Boolean = true
        ): Boolean {
            if (!analysis.isSpeechCandidate || analysis.isTransientImpulse) return false
            var minRms = if (antiSelfInterruptGuard) {
                maxOf(sensitivity.minRmsFloor * 0.76f, analysis.noiseFloor * 2.15f)
            } else {
                maxOf(sensitivity.minRmsFloor * 0.62f, analysis.noiseFloor * 1.85f)
            }
            // Adaptive echo-ratio protection when hardware AEC is unavailable on loudspeaker
            if (antiSelfInterruptGuard && !aecActive && speakerOutputRms > 0.04f) {
                minRms = maxOf(minRms, speakerOutputRms * 0.55f)
            }
            val minConf = if (antiSelfInterruptGuard) 0.52f else 0.42f
            return analysis.rms >= minRms && analysis.speechConfidence >= minConf
        }

        fun shouldBreakEchoTail(
            analysis: VadFrameAnalysis,
            sensitivity: BargeInSensitivity,
            antiSelfInterruptGuard: Boolean
        ): Boolean {
            if (!analysis.isSpeechCandidate || !analysis.isVoicedSpeech) return false
            if (!antiSelfInterruptGuard) return !analysis.isTransientImpulse
            return !analysis.isTransientImpulse &&
                analysis.speechConfidence >= 0.60f &&
                analysis.rms >= maxOf(0.062f, analysis.noiseFloor * 2.5f)
        }

        fun isSustainedTalkSpeechFrame(analysis: VadFrameAnalysis): Boolean {
            return !analysis.isTransientImpulse &&
                analysis.isSpeechCandidate &&
                analysis.voicingScore >= 0.36f &&
                analysis.voiceBandRatio >= 0.44f &&
                analysis.speechConfidence >= 0.56f &&
                analysis.rms >= maxOf(0.052f, analysis.noiseFloor * 2.2f)
        }
    }
}

/**
 * Pure-JVM playback timing policy so Toggle-OFF parity and ElevenLabs drain gating
 * can be verified directly in unit tests.
 */
object LiveAudioPlaybackPolicy {
    fun isActivelyPlaying(
        elevenModeActive: Boolean,
        queueNotEmpty: Boolean,
        elapsedSincePlaybackMs: Long,
        activeWindowMs: Long,
        elevenDrainOrBuffering: Boolean
    ): Boolean {
        // Toggle OFF path: identical to original LiveAudioEngine behavior.
        if (!elevenModeActive) {
            return queueNotEmpty || elapsedSincePlaybackMs <= activeWindowMs
        }
        return queueNotEmpty || elapsedSincePlaybackMs <= activeWindowMs || elevenDrainOrBuffering
    }

    fun shouldEmitIdleAmplitudeZero(
        elevenModeActive: Boolean,
        queueIsEmpty: Boolean,
        elevenStillDrainingOrBuffering: Boolean
    ): Boolean {
        if (!elevenModeActive) {
            return queueIsEmpty
        }
        return queueIsEmpty && !elevenStillDrainingOrBuffering
    }

    fun hasUnplayedFrames(writtenFrames: Long, playbackHeadFrames: Long): Boolean {
        if (writtenFrames <= 0L) return false
        val safeHead = playbackHeadFrames.coerceAtLeast(0L)
        return safeHead < writtenFrames
    }
}

/**
 * Real AudioTrack playback tracker so device actions wait until Venom finishes
 * speaking her lead-in sentence (zero fixed guesses, zero hardcoded scripts).
 */
object LiveSpeechPlaybackSync {
    @Volatile private var lastChunkEpochMs: Long = 0L

    fun markChunkWritten() {
        lastChunkEpochMs = System.currentTimeMillis()
    }

    fun clear() {
        lastChunkEpochMs = 0L
    }

    suspend fun awaitSpeechFinished(
        initialWaitMs: Long = 900L,
        silenceTailMs: Long = 450L,
        maxTotalWaitMs: Long = 3_500L
    ) {
        val startMs = System.currentTimeMillis()
        while (true) {
            val now = System.currentTimeMillis()
            val elapsed = now - startMs
            if (elapsed >= maxTotalWaitMs) break
            val last = lastChunkEpochMs
            if (last <= 0L || (now - last) > 1_200L) {
                // Waiting briefly for the first audio chunk of the lead-in sentence
                if (elapsed >= initialWaitMs) break
            } else {
                // Audio is actively playing; wait until silenceTailMs after the last chunk
                if ((now - last) >= silenceTailMs) break
            }
            kotlinx.coroutines.delay(60L)
        }
    }
}
