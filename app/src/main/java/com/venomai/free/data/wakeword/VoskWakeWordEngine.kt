package com.venomai.free.data.wakeword

import android.annotation.SuppressLint
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.media.audiofx.AcousticEchoCanceler
import android.media.audiofx.NoiseSuppressor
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
import java.io.File
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong
import kotlin.math.sqrt

/**
 * Real offline microphone-based Vosk Wake Word Engine for "Hey Venom".
 *
 * Anti-YouTube / Anti-Music / Anti-False-Trigger Architecture:
 * 1. Direct AudioRecord with hardware AcousticEchoCanceler (AEC) + NoiseSuppressor (NS)
 * 2. Real-time Loudspeaker Media Playback Guard (pauses recognition during speaker YouTube/music
 *    with a 1.5s echo-tail grace period, while keeping headset/Bluetooth listening active)
 * 3. Distractor-hardened Vosk constrained grammar
 * 4. Strict per-word confidence + duration + [unk] ratio + RMS energy verification on FINAL results only
 */
class VoskWakeWordEngine(
    private val onWakeDetected: (phrase: String, isTestMode: Boolean) -> Unit,
    private val onStatusChanged: (WakeWordListeningStatus) -> Unit,
    private val onError: (String) -> Unit,
    private val rmsThresholdProvider: () -> Int = { WakeSensitivity.MEDIUM.rmsThreshold },
    private val mediaPlaybackStateProvider: () -> MediaPlaybackGuardState = { MediaPlaybackGuardState.IDLE }
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val mainHandler = Handler(Looper.getMainLooper())
    private val lock = Any()

    @Volatile private var voskModel: Model? = null
    @Volatile private var loadedModelPath: String? = null
    @Volatile private var activeRecognizer: Recognizer? = null
    @Volatile private var audioRecord: AudioRecord? = null
    @Volatile private var echoCanceler: AcousticEchoCanceler? = null
    @Volatile private var noiseSuppressor: NoiseSuppressor? = null
    @Volatile private var activeJob: Job? = null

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
     * Starts real offline microphone capture with hardware AEC + NS + Media Playback Guard
     * + distractor-hardened Vosk grammar for "Hey Venom".
     */
    @SuppressLint("MissingPermission")
    fun startListening(modelDir: File, isTest: Boolean = false): Boolean {
        if (!loadModel(modelDir)) return false

        // Always stop any prior capture cleanly before opening AudioRecord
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
            "Model + hardened grammar Recognizer ready (${modelDir.name})"
        )

        val record = createProtectedAudioRecord()
        if (record == null) {
            try { recognizer.close() } catch (_: Throwable) {}
            val msg = "AudioRecord init failed (microphone busy or unavailable)"
            WakeWordDebugTracker.updateStage("S5", DebugStageState.FAIL, msg)
            WakeWordDebugTracker.setEngineStatus("ERROR: $msg")
            onError(msg)
            return false
        }

        val sessionId = record.audioSessionId
        val aec = attachAcousticEchoCanceler(sessionId)
        val ns = attachNoiseSuppressor(sessionId)

        synchronized(lock) {
            activeRecognizer = recognizer
            audioRecord = record
            echoCanceler = aec
            noiseSuppressor = ns
        }
        testMode.set(isTest)
        running.set(true)

        try {
            record.startRecording()
        } catch (err: Throwable) {
            val msg = "AudioRecord.startRecording failed: ${err.javaClass.simpleName}: ${err.message}"
            WakeWordDebugTracker.updateStage("S5", DebugStageState.FAIL, msg)
            WakeWordDebugTracker.setEngineStatus("ERROR: $msg")
            stopListeningSync(WakeWordListeningStatus.ERROR)
            onError(msg)
            return false
        }

        val aecLabel = if (aec != null) "AEC+NS" else "Std"
        WakeWordDebugTracker.updateStage(
            "S5",
            DebugStageState.OK,
            "Vosk listening (16kHz $aecLabel + Media Guard)"
        )
        WakeWordDebugTracker.setEngineStatus(if (isTest) "TESTING" else "RUNNING")
        onStatusChanged(if (isTest) WakeWordListeningStatus.TESTING else WakeWordListeningStatus.LISTENING)

        activeJob = scope.launch {
            val pcm = ShortArray(FRAME_SAMPLES)
            var isMediaPaused = false
            var lastMediaCheckMs = 0L
            var currentMediaState = MediaPlaybackGuardState.IDLE
            var consecutiveSilentFrames = 0

            try {
                while (isActive && running.get()) {
                    val now = System.currentTimeMillis()
                    if (!isTest && (now - lastMediaCheckMs) >= MEDIA_CHECK_INTERVAL_MS) {
                        lastMediaCheckMs = now
                        currentMediaState = runCatching { mediaPlaybackStateProvider() }
                            .getOrDefault(MediaPlaybackGuardState.IDLE)
                        if (currentMediaState == MediaPlaybackGuardState.LOUDSPEAKER_MEDIA_ACTIVE) {
                            lastLoudspeakerMediaMs.set(now)
                        }
                    }

                    val inMediaGraceWindow = !isTest && (
                        currentMediaState == MediaPlaybackGuardState.LOUDSPEAKER_MEDIA_ACTIVE ||
                            (lastLoudspeakerMediaMs.get() > 0L && (now - lastLoudspeakerMediaMs.get()) < MEDIA_ECHO_TAIL_MS)
                        )

                    if (inMediaGraceWindow) {
                        if (!isMediaPaused) {
                            isMediaPaused = true
                            runCatching { recognizer.reset() }
                            WakeWordDebugTracker.log("S5", "Loudspeaker media detected — wake word paused")
                            onStatusChanged(WakeWordListeningStatus.PAUSED_FOR_MEDIA)
                        }
                        // Drain mic buffer cleanly without feeding Vosk so playback speech never queues up
                        record.read(pcm, 0, pcm.size)
                        delay(40L)
                        continue
                    } else if (isMediaPaused) {
                        isMediaPaused = false
                        runCatching { recognizer.reset() }
                        WakeWordDebugTracker.log("S5", "Media stopped — wake word resumed")
                        onStatusChanged(WakeWordListeningStatus.LISTENING)
                    }

                    val nRead = record.read(pcm, 0, pcm.size)
                    if (nRead <= 0) {
                        if (nRead == AudioRecord.ERROR_INVALID_OPERATION || nRead == AudioRecord.ERROR_BAD_VALUE) {
                            break
                        }
                        continue
                    }

                    // RMS energy gate: ignore near-silent ambient noise to prevent low-level false decodes
                    val rms = computeRms(pcm, nRead)
                    val threshold = rmsThresholdProvider().coerceIn(80, 900)
                    if (rms < (threshold * 0.45).toInt()) {
                        consecutiveSilentFrames++
                        // Feed a few trailing silent frames so Vosk can finalize end-of-utterance,
                        // then skip continuous silence to save CPU and prevent drift.
                        if (consecutiveSilentFrames > 14) {
                            continue
                        }
                    } else {
                        consecutiveSilentFrames = 0
                    }

                    val isFinal = try {
                        recognizer.acceptWaveForm(pcm, nRead)
                    } catch (err: Throwable) {
                        WakeWordDebugTracker.log("S5", "acceptWaveForm error: ${err.message}", isError = true)
                        false
                    }

                    if (isFinal) {
                        val resultJson = try { recognizer.result } catch (_: Throwable) { "" }
                        handleVoskFinalJson(resultJson, currentMediaState)
                    }
                }
            } catch (err: Throwable) {
                if (running.get()) {
                    val msg = "Vosk capture loop error: ${err.javaClass.simpleName}: ${err.message}"
                    WakeWordDebugTracker.updateStage("S5", DebugStageState.FAIL, msg)
                    WakeWordDebugTracker.setEngineStatus("ERROR: $msg")
                    onError(msg)
                }
            }
        }
        return true
    }

    @SuppressLint("MissingPermission")
    private fun createProtectedAudioRecord(): AudioRecord? {
        val minBuf = AudioRecord.getMinBufferSize(
            SAMPLE_RATE,
            AudioFormat.CHANNEL_IN_MONO,
            AudioFormat.ENCODING_PCM_16BIT
        )
        if (minBuf <= 0) return null
        val bufferBytes = maxOf(minBuf * 2, SAMPLE_RATE / 2)

        // Prefer VOICE_COMMUNICATION when hardware AEC is available so Android HAL cancels
        // phone loudspeaker output (YouTube/music/Reels) before PCM reaches Vosk.
        val sources = if (AcousticEchoCanceler.isAvailable()) {
            listOf(
                MediaRecorder.AudioSource.VOICE_COMMUNICATION,
                MediaRecorder.AudioSource.VOICE_RECOGNITION,
                MediaRecorder.AudioSource.MIC
            )
        } else {
            listOf(
                MediaRecorder.AudioSource.VOICE_RECOGNITION,
                MediaRecorder.AudioSource.MIC
            )
        }

        for (source in sources) {
            val rec = runCatching {
                AudioRecord(
                    source,
                    SAMPLE_RATE,
                    AudioFormat.CHANNEL_IN_MONO,
                    AudioFormat.ENCODING_PCM_16BIT,
                    bufferBytes
                )
            }.getOrNull()
            if (rec != null && rec.state == AudioRecord.STATE_INITIALIZED) {
                return rec
            }
            runCatching { rec?.release() }
        }
        return null
    }

    private fun attachAcousticEchoCanceler(sessionId: Int): AcousticEchoCanceler? {
        return runCatching {
            if (AcousticEchoCanceler.isAvailable()) {
                AcousticEchoCanceler.create(sessionId)?.apply { enabled = true }
            } else null
        }.getOrNull()
    }

    private fun attachNoiseSuppressor(sessionId: Int): NoiseSuppressor? {
        return runCatching {
            if (NoiseSuppressor.isAvailable()) {
                NoiseSuppressor.create(sessionId)?.apply { enabled = true }
            } else null
        }.getOrNull()
    }

    private fun computeRms(pcm: ShortArray, count: Int): Int {
        if (count <= 0) return 0
        var sumSq = 0.0
        for (i in 0 until count) {
            val s = pcm[i].toDouble()
            sumSq += s * s
        }
        return sqrt(sumSq / count).toInt()
    }

    private fun handleVoskFinalJson(hypothesis: String?, mediaState: MediaPlaybackGuardState) {
        if (!running.get() || hypothesis.isNullOrBlank()) return
        val detailed = WakeWordMatcher.parseVoskDetailedResult(hypothesis)
        if (detailed.text.isBlank()) return

        val now = System.currentTimeMillis()
        val isTest = testMode.get()
        val suppressed = now < suppressWakeUntilMs.get()
        val inCooldown = lastTriggerAtMs.get() > 0L && (now - lastTriggerAtMs.get()) < WakeWordMatcher.DEFAULT_COOLDOWN_MS

        // Double-check live media state right at trigger time so sudden YouTube start never leaks through
        val liveMediaState = if (isTest) MediaPlaybackGuardState.IDLE
        else runCatching { mediaPlaybackStateProvider() }.getOrDefault(mediaState)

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
            Log.d(TAG, "WAKE_TRIGGER phrase='${detailed.text}' avgConf=${detailed.avgConfidence} minConf=${detailed.minWordConfidence} dur=${detailed.durationSec}s")
            WakeWordDebugTracker.updateStage(
                "S6",
                DebugStageState.OK,
                "Detected '${detailed.text}' (avg=${String.format(java.util.Locale.US, "%.2f", detailed.avgConfidence)}, min=${String.format(java.util.Locale.US, "%.2f", detailed.minWordConfidence)})"
            )
            // Post to Main Thread -> release AudioRecord/AEC/NS synchronously -> start session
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
            audioRecord = record
            activeRecognizer = recognizer
        }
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
                    val isFinal = recognizer.acceptWaveForm(pcm, nRead)
                    val text = WakeWordMatcher.extractTextFromVoskJson(
                        if (isFinal) recognizer.result else recognizer.partialResult,
                        isPartial = !isFinal
                    )
                    if (text.isNotBlank()) bestText = text
                    if (isFinal && bestText.isNotBlank()) break
                }
                if (bestText.isBlank()) {
                    bestText = WakeWordMatcher.extractTextFromVoskJson(recognizer.finalResult, isPartial = false)
                }
            } catch (e: Exception) {
                WakeWordDebugTracker.log("OFFLINE_CMD", "captureOfflineCommand error: ${e.message}", isError = true)
            } finally {
                try { recognizer.close() } catch (_: Throwable) {}
                stopOfflineAudioRecordInternal(record)
                onCaptured(bestText.trim())
            }
        }
    }

    /**
     * Synchronously stops and releases AudioRecord, AEC, NS, and Vosk Recognizer so Gemini Live
     * can acquire the microphone cleanly with zero contention.
     */
    fun stopListeningSync(newStatus: WakeWordListeningStatus? = null) {
        val wasRunning = running.getAndSet(false)
        testMode.set(false)

        activeJob?.cancel()
        activeJob = null

        val rec: Recognizer?
        val ar: AudioRecord?
        val aec: AcousticEchoCanceler?
        val ns: NoiseSuppressor?
        synchronized(lock) {
            rec = activeRecognizer
            activeRecognizer = null
            ar = audioRecord
            audioRecord = null
            aec = echoCanceler
            echoCanceler = null
            ns = noiseSuppressor
            noiseSuppressor = null
        }

        if (ar != null) {
            try { ar.stop() } catch (_: Throwable) {}
            try { ar.release() } catch (_: Throwable) {}
        }
        if (aec != null) {
            try { aec.release() } catch (_: Throwable) {}
        }
        if (ns != null) {
            try { ns.release() } catch (_: Throwable) {}
        }
        if (rec != null) {
            try { rec.close() } catch (_: Throwable) {}
        }

        if (wasRunning || ar != null) {
            WakeWordDebugTracker.updateStage("S7", DebugStageState.OK, "Vosk AudioRecord + AEC/NS stopped & mic released")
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
            releaseModelLocked()
        }
    }

    private fun releaseModelLocked() {
        try { voskModel?.close() } catch (_: Throwable) {}
        voskModel = null
        loadedModelPath = null
    }

    private fun stopOfflineAudioRecordInternal(record: AudioRecord) {
        running.set(false)
        synchronized(lock) {
            if (audioRecord === record) {
                audioRecord = null
            }
        }
        try { record.stop() } catch (_: Throwable) {}
        try { record.release() } catch (_: Throwable) {}
    }

    companion object {
        private const val TAG = "VenomWake"
        const val SAMPLE_RATE = 16000
        private const val FRAME_SAMPLES = 2048 // ~128ms @ 16kHz
        private const val MEDIA_CHECK_INTERVAL_MS = 160L
        private const val MEDIA_ECHO_TAIL_MS = 1500L
    }
}
