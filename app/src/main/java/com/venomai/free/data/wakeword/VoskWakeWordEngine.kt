package com.venomai.free.data.wakeword

import android.annotation.SuppressLint
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.os.Handler
import android.os.Looper
import android.util.Log
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import org.vosk.LibVosk
import org.vosk.LogLevel
import org.vosk.Model
import org.vosk.Recognizer
import org.vosk.android.RecognitionListener
import org.vosk.android.SpeechService
import java.io.File
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong

/**
 * Real offline microphone-based Vosk Wake Word Engine for "Hey Venom".
 *
 * Uses Vosk's proven SpeechService (VOICE_RECOGNITION) + hardened constrained grammar
 * + real-time Loudspeaker Media Playback Guard (pauses Vosk while YouTube/music plays
 * on phone speaker, resumes automatically when paused/stopped).
 */
class VoskWakeWordEngine(
    private val onWakeDetected: (phrase: String, isTestMode: Boolean) -> Unit,
    private val onStatusChanged: (WakeWordListeningStatus) -> Unit,
    private val onError: (String) -> Unit,
    @Suppress("UNUSED_PARAMETER")
    private val rmsThresholdProvider: () -> Int = { WakeSensitivity.MEDIUM.rmsThreshold },
    private val mediaPlaybackStateProvider: () -> MediaPlaybackGuardState = { MediaPlaybackGuardState.IDLE }
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val mainHandler = Handler(Looper.getMainLooper())
    private val lock = Any()

    @Volatile private var voskModel: Model? = null
    @Volatile private var loadedModelPath: String? = null
    @Volatile private var speechService: SpeechService? = null
    @Volatile private var activeRecognizer: Recognizer? = null

    // Used for media-guard watcher and captureOfflineCommand()
    @Volatile private var audioRecord: AudioRecord? = null
    private var offlineJobRunning: Boolean = false
    private var pendingModelShutdown: Boolean = false
    @Volatile private var activeJob: Job? = null
    @Volatile private var mediaGuardJob: Job? = null

    private val running = AtomicBoolean(false)
    private val testMode = AtomicBoolean(false)
    private val lastTriggerAtMs = AtomicLong(0L)
    private val suppressWakeUntilMs = AtomicLong(0L)
    private val lastLoudspeakerMediaMs = AtomicLong(0L)

    fun suppressWakeFor(durationMs: Long = WakeWordMatcher.POST_CLOSE_SUPPRESS_MS) {
        suppressWakeUntilMs.set(System.currentTimeMillis() + durationMs)
    }

    fun isListening(): Boolean = running.get()

    fun loadModel(modelDir: File): Boolean {
        synchronized(lock) {
            if (voskModel != null && loadedModelPath == modelDir.absolutePath) {
                return true
            }
            releaseModelLocked()
            return try {
                LibVosk.setLogLevel(LogLevel.WARNINGS)
                voskModel = Model(modelDir.absolutePath)
                loadedModelPath = modelDir.absolutePath
                WakeWordDebugTracker.log("S4", "Vosk Model loaded from ${modelDir.absolutePath}")
                true
            } catch (err: Throwable) {
                val msg = "Failed to initialize Vosk model: ${err.javaClass.simpleName}: ${err.message}"
                WakeWordDebugTracker.updateStage("S4", DebugStageState.FAIL, msg)
                WakeWordDebugTracker.setEngineStatus("ERROR: $msg")
                onError(msg)
                false
            }
        }
    }

    /**
     * Starts real offline microphone capture via Vosk SpeechService + constrained grammar for "Hey Venom",
     * guarded against loudspeaker YouTube/music playback.
     */
    @SuppressLint("MissingPermission")
    fun startListening(modelDir: File, isTest: Boolean = false): Boolean {
        if (!loadModel(modelDir)) return false

        // Always stop any prior capture cleanly before opening SpeechService
        stopListeningSync()

        val model = synchronized(lock) { voskModel } ?: run {
            WakeWordDebugTracker.updateStage("S4", DebugStageState.FAIL, "Vosk Model is null after loadModel")
            return false
        }

        val recognizer = try {
            Recognizer(model, SAMPLE_RATE.toFloat(), WakeWordMatcher.CONSTRAINED_GRAMMAR_JSON).apply {
                setWords(true)
            }
        } catch (err: Throwable) {
            val msg = "Vosk Recognizer init failed: ${err.javaClass.simpleName}: ${err.message}"
            WakeWordDebugTracker.updateStage("S4", DebugStageState.FAIL, msg)
            WakeWordDebugTracker.setEngineStatus("ERROR: $msg")
            onError(msg)
            return false
        }

        WakeWordDebugTracker.updateStage(
            "S4",
            DebugStageState.OK,
            "Model + grammar Recognizer ready (${modelDir.name})"
        )

        val service = try {
            SpeechService(recognizer, SAMPLE_RATE.toFloat())
        } catch (err: Throwable) {
            try {
                recognizer.close()
            } catch (_: Throwable) {
            }
            val msg = "Vosk SpeechService init failed: ${err.javaClass.simpleName}: ${err.message}"
            WakeWordDebugTracker.updateStage("S5", DebugStageState.FAIL, msg)
            WakeWordDebugTracker.setEngineStatus("ERROR: $msg")
            onError(msg)
            return false
        }

        synchronized(lock) {
            activeRecognizer = recognizer
            speechService = service
        }
        testMode.set(isTest)
        running.set(true)

        val started = try {
            service.startListening(object : RecognitionListener {
                override fun onPartialResult(hypothesis: String?) {
                    // Never trigger on partial results — prevents normal speech false triggers
                }

                override fun onResult(hypothesis: String?) {
                    handleVoskFinalJson(hypothesis)
                }

                override fun onFinalResult(hypothesis: String?) {
                    handleVoskFinalJson(hypothesis)
                }

                override fun onError(exception: Exception?) {
                    val msg = "Vosk SpeechService error: ${exception?.javaClass?.simpleName}: ${exception?.message}"
                    WakeWordDebugTracker.updateStage("S5", DebugStageState.FAIL, msg)
                    WakeWordDebugTracker.setEngineStatus("ERROR: $msg")
                    if (running.get()) {
                        this@VoskWakeWordEngine.onError(msg)
                    }
                }

                override fun onTimeout() {
                    WakeWordDebugTracker.log("S5", "Vosk SpeechService timeout; keeping engine state")
                }
            })
        } catch (err: Throwable) {
            val msg = "SpeechService.startListening threw ${err.javaClass.simpleName}: ${err.message}"
            WakeWordDebugTracker.updateStage("S5", DebugStageState.FAIL, msg)
            WakeWordDebugTracker.setEngineStatus("ERROR: $msg")
            stopListeningSync(WakeWordListeningStatus.ERROR)
            onError(msg)
            false
        }

        if (started) {
            WakeWordDebugTracker.updateStage("S5", DebugStageState.OK, "Vosk SpeechService listening (16kHz + Media Guard)")
            WakeWordDebugTracker.setEngineStatus(if (isTest) "TESTING" else "RUNNING")
            onStatusChanged(if (isTest) WakeWordListeningStatus.TESTING else WakeWordListeningStatus.LISTENING)
            if (!isTest) {
                startMediaGuardWatcher(service, recognizer)
            }
        } else {
            WakeWordDebugTracker.updateStage("S5", DebugStageState.FAIL, "SpeechService.startListening returned false")
            WakeWordDebugTracker.setEngineStatus("ERROR: startListening returned false")
            stopListeningSync(WakeWordListeningStatus.ERROR)
        }
        return started
    }

    private fun startMediaGuardWatcher(service: SpeechService, recognizer: Recognizer) {
        mediaGuardJob?.cancel()
        mediaGuardJob = scope.launch {
            var isMediaPaused = false
            while (isActive && running.get()) {
                val now = System.currentTimeMillis()
                val mediaState = runCatching { mediaPlaybackStateProvider() }
                    .getOrDefault(MediaPlaybackGuardState.IDLE)
                if (mediaState == MediaPlaybackGuardState.LOUDSPEAKER_MEDIA_ACTIVE) {
                    lastLoudspeakerMediaMs.set(now)
                }
                val shouldPause = mediaState == MediaPlaybackGuardState.LOUDSPEAKER_MEDIA_ACTIVE ||
                    (lastLoudspeakerMediaMs.get() > 0L && (now - lastLoudspeakerMediaMs.get()) < MEDIA_ECHO_TAIL_MS)

                if (shouldPause && !isMediaPaused) {
                    isMediaPaused = true
                    runCatching { service.setPause(true) }
                    runCatching { recognizer.reset() }
                    WakeWordDebugTracker.log("S5", "Loudspeaker media playing — wake word paused")
                    onStatusChanged(WakeWordListeningStatus.PAUSED_FOR_MEDIA)
                } else if (!shouldPause && isMediaPaused) {
                    isMediaPaused = false
                    runCatching { recognizer.reset() }
                    runCatching { service.setPause(false) }
                    WakeWordDebugTracker.log("S5", "Media stopped — wake word resumed")
                    onStatusChanged(WakeWordListeningStatus.LISTENING)
                }
                delay(MEDIA_CHECK_INTERVAL_MS)
            }
        }
    }

    private fun handleVoskFinalJson(hypothesis: String?) {
        if (!running.get() || hypothesis.isNullOrBlank()) return
        val detailed = WakeWordMatcher.parseVoskDetailedResult(hypothesis)
        if (detailed.text.isBlank()) return

        val now = System.currentTimeMillis()
        val isTest = testMode.get()
        val suppressed = now < suppressWakeUntilMs.get()
        val inCooldown = lastTriggerAtMs.get() > 0L && (now - lastTriggerAtMs.get()) < WakeWordMatcher.DEFAULT_COOLDOWN_MS

        val liveMediaState = if (isTest) MediaPlaybackGuardState.IDLE
        else runCatching { mediaPlaybackStateProvider() }.getOrDefault(MediaPlaybackGuardState.IDLE)

        if (!isTest && liveMediaState == MediaPlaybackGuardState.LOUDSPEAKER_MEDIA_ACTIVE) {
            lastLoudspeakerMediaMs.set(now)
            WakeWordDebugTracker.recordVoskResult(detailed.text, detailed.avgConfidence, triggered = false)
            WakeWordDebugTracker.log("S6", "Blocked '${detailed.text}': loudspeaker media active")
            return
        }

        val minAvg = if (!isTest && liveMediaState == MediaPlaybackGuardState.HEADSET_MEDIA_ACTIVE) {
            WakeWordMatcher.HEADSET_MEDIA_MIN_AVG_CONFIDENCE
        } else {
            WakeWordMatcher.DEFAULT_MIN_AVG_CONFIDENCE
        }
        val minWord = if (!isTest && liveMediaState == MediaPlaybackGuardState.HEADSET_MEDIA_ACTIVE) {
            WakeWordMatcher.HEADSET_MEDIA_MIN_WORD_CONFIDENCE
        } else {
            WakeWordMatcher.DEFAULT_MIN_WORD_CONFIDENCE
        }

        val (verified, reason) = WakeWordMatcher.isVerifiedHeyVenomTrigger(
            result = detailed,
            minAvgConfidence = minAvg,
            minWordConfidence = minWord
        )
        val shouldFire = verified && !suppressed && !inCooldown

        WakeWordDebugTracker.recordVoskResult(detailed.text, detailed.avgConfidence, triggered = shouldFire)

        if (!shouldFire && detailed.text.contains("venom", ignoreCase = true)) {
            WakeWordDebugTracker.log(
                "S6",
                "Rejected '${detailed.text}' ($reason, avg=${"%.2f".format(java.util.Locale.US, detailed.avgConfidence)}, min=${"%.2f".format(java.util.Locale.US, detailed.minWordConfidence)})"
            )
        }

        if (shouldFire) {
            lastTriggerAtMs.set(now)
            Log.d(TAG, "WAKE_TRIGGER phrase='${detailed.text}' avgConf=${detailed.avgConfidence} minConf=${detailed.minWordConfidence}")
            WakeWordDebugTracker.updateStage(
                "S6",
                DebugStageState.OK,
                "Detected '${detailed.text}' (avg=${String.format(java.util.Locale.US, "%.2f", detailed.avgConfidence)})"
            )
            // Post to Main Thread -> stop() + shutdown() SpeechService -> start session
            mainHandler.post {
                stopListeningSync(WakeWordListeningStatus.PAUSED_FOR_LIVE)
                onWakeDetected(detailed.text, isTest)
            }
        }
    }

    /**
     * Captures a short offline voice command (~5 seconds) right after "Hey Venom" is detected
     * while internet is OFF, using Vosk's full offline vocabulary.
     */
    @SuppressLint("MissingPermission")
    fun captureOfflineCommand(
        modelDir: File,
        timeoutMs: Long = 5000L,
        onCaptured: (String) -> Unit
    ) {
        if (!loadModel(modelDir)) {
            onCaptured("")
            return
        }
        stopListeningSync()

        val model = synchronized(lock) { voskModel } ?: run {
            onCaptured("")
            return
        }
        val minBuf = AudioRecord.getMinBufferSize(
            SAMPLE_RATE,
            AudioFormat.CHANNEL_IN_MONO,
            AudioFormat.ENCODING_PCM_16BIT
        )
        if (minBuf <= 0) {
            onCaptured("")
            return
        }
        val record = try {
            AudioRecord(
                MediaRecorder.AudioSource.VOICE_RECOGNITION,
                SAMPLE_RATE,
                AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT,
                maxOf(minBuf * 2, SAMPLE_RATE / 2)
            )
        } catch (_: Throwable) {
            null
        }

        if (record == null || record.state != AudioRecord.STATE_INITIALIZED) {
            try { record?.release() } catch (_: Throwable) {}
            onCaptured("")
            return
        }

        val recognizer = try { Recognizer(model, SAMPLE_RATE.toFloat()) } catch (_: Throwable) { null }
        if (recognizer == null) {
            try { record.release() } catch (_: Throwable) {}
            onCaptured("")
            return
        }

        synchronized(lock) {
            activeRecognizer = recognizer
            offlineJobRunning = true
            pendingModelShutdown = false
        }
        audioRecord = record
        running.set(true)
        onStatusChanged(WakeWordListeningStatus.OFFLINE_COMMAND)

        activeJob = scope.launch {
            val pcm = ShortArray(2048)
            var bestText = ""
            val startMs = System.currentTimeMillis()
            try {
                record.startRecording()
                while (isActive && running.get() && (System.currentTimeMillis() - startMs) < timeoutMs) {
                    val nRead = record.read(pcm, 0, pcm.size)
                    if (nRead <= 0) continue
                    val stepResult = synchronized(lock) {
                        if (!running.get() || activeRecognizer !== recognizer || voskModel == null) {
                            null
                        } else {
                            val isFinal = recognizer.acceptWaveForm(pcm, nRead)
                            val raw = if (isFinal) recognizer.result else recognizer.partialResult
                            isFinal to raw
                        }
                    } ?: break
                    val text = WakeWordMatcher.extractTextFromVoskJson(
                        stepResult.second,
                        isPartial = !stepResult.first
                    )
                    if (text.isNotBlank()) bestText = text
                    if (stepResult.first && bestText.isNotBlank()) break
                }
                if (bestText.isBlank()) {
                    val finalJson = synchronized(lock) {
                        if (activeRecognizer === recognizer && voskModel != null) {
                            recognizer.finalResult
                        } else {
                            ""
                        }
                    }
                    if (finalJson.isNotBlank()) {
                        bestText = WakeWordMatcher.extractTextFromVoskJson(finalJson, isPartial = false)
                    }
                }
            } catch (e: Exception) {
                WakeWordDebugTracker.log("OFFLINE_CMD", "captureOfflineCommand error: ${e.message}", isError = true)
            } finally {
                synchronized(lock) {
                    try { recognizer.close() } catch (_: Throwable) {}
                    if (activeRecognizer === recognizer) {
                        activeRecognizer = null
                    }
                    offlineJobRunning = false
                    if (pendingModelShutdown) {
                        pendingModelShutdown = false
                        releaseModelLocked()
                    }
                }
                stopOfflineAudioRecordInternal(record)
                onCaptured(bestText.trim())
            }
        }
    }

    /**
     * Synchronously stops and releases SpeechService/mic so Gemini Live can acquire it cleanly.
     */
    fun stopListeningSync(newStatus: WakeWordListeningStatus? = null) {
        val wasRunning = running.getAndSet(false)
        testMode.set(false)

        mediaGuardJob?.cancel()
        mediaGuardJob = null

        val svc: SpeechService?
        val rec: Recognizer?
        val isOfflineActive: Boolean
        synchronized(lock) {
            svc = speechService
            speechService = null
            isOfflineActive = offlineJobRunning
            if (!isOfflineActive) {
                rec = activeRecognizer
                activeRecognizer = null
            } else {
                rec = null
            }
        }

        if (svc != null) {
            try { svc.stop() } catch (e: Throwable) {
                WakeWordDebugTracker.log("S7", "SpeechService.stop() error: ${e.message}", isError = true)
            }
            try { svc.shutdown() } catch (e: Throwable) {
                WakeWordDebugTracker.log("S7", "SpeechService.shutdown() error: ${e.message}", isError = true)
            }
        }
        if (rec != null) {
            synchronized(lock) {
                try { rec.close() } catch (_: Throwable) {}
            }
        }

        val ar = audioRecord
        if (!isOfflineActive) {
            audioRecord = null
        }
        if (ar != null) {
            try { ar.stop() } catch (_: Throwable) {}
            if (!isOfflineActive) {
                try { ar.release() } catch (_: Throwable) {}
            }
        }
        activeJob?.cancel()
        activeJob = null

        if (wasRunning || svc != null) {
            WakeWordDebugTracker.updateStage("S7", DebugStageState.OK, "Vosk SpeechService stopped & mic released")
        }
        if (newStatus != null) {
            if (newStatus == WakeWordListeningStatus.OFF) {
                WakeWordDebugTracker.setEngineStatus("STOPPED")
            }
            onStatusChanged(newStatus)
        }
    }

    /**
     * Releases microphone AND frees native Vosk Model RAM when Wake Word is turned OFF.
     */
    fun shutdown() {
        stopListeningSync(WakeWordListeningStatus.OFF)
        synchronized(lock) {
            if (offlineJobRunning) {
                pendingModelShutdown = true
            } else {
                releaseModelLocked()
            }
        }
    }

    private fun releaseModelLocked() {
        try { voskModel?.close() } catch (_: Throwable) {}
        voskModel = null
        loadedModelPath = null
    }

    private fun stopOfflineAudioRecordInternal(record: AudioRecord) {
        running.set(false)
        if (audioRecord === record) {
            audioRecord = null
        }
        try { record.stop() } catch (_: Throwable) {}
        try { record.release() } catch (_: Throwable) {}
    }

    companion object {
        private const val TAG = "VenomWake"
        const val SAMPLE_RATE = 16000
        private const val MEDIA_CHECK_INTERVAL_MS = 300L
        private const val MEDIA_ECHO_TAIL_MS = 1200L
    }
}
