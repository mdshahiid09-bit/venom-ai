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
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import org.vosk.LibVosk
import org.vosk.LogLevel
import org.vosk.Model
import org.vosk.Recognizer
import java.io.File
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong

/**
 * Real offline microphone-based Vosk Wake Word Engine for "Hey Venom".
 *
 * Uses direct AudioRecord + Vosk Recognizer with constrained grammar ("[unk]") for:
 * - Zero internet dependency (100% on-device offline speech recognition)
 * - Low CPU/RAM overhead & reduced false triggers from TV/music
 * - Deterministic synchronous microphone release (<20ms) before Gemini Live opens its mic
 */
class VoskWakeWordEngine(
    private val onWakeDetected: (phrase: String, isTestMode: Boolean) -> Unit,
    private val onStatusChanged: (WakeWordListeningStatus) -> Unit,
    private val onError: (String) -> Unit,
    private val rmsThresholdProvider: () -> Int = { WakeSensitivity.MEDIUM.rmsThreshold }
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val mainHandler = Handler(Looper.getMainLooper())
    private val lock = Any()

    @Volatile private var voskModel: Model? = null
    @Volatile private var loadedModelPath: String? = null
    @Volatile private var audioRecord: AudioRecord? = null
    @Volatile private var activeJob: Job? = null
    private val running = AtomicBoolean(false)
    private val testMode = AtomicBoolean(false)
    private val lastTriggerAtMs = AtomicLong(0L)
    private val suppressWakeUntilMs = AtomicLong(0L)

    fun suppressWakeFor(durationMs: Long = WakeWordMatcher.POST_CLOSE_SUPPRESS_MS) {
        suppressWakeUntilMs.set(System.currentTimeMillis() + durationMs)
    }

    private fun computeRms(pcm: ShortArray, count: Int): Double {
        if (count <= 0) return 0.0
        var sum = 0.0
        for (i in 0 until count) {
            val s = pcm[i].toDouble()
            sum += s * s
        }
        return kotlin.math.sqrt(sum / count)
    }

    fun isListening(): Boolean = running.get()

    fun loadModel(modelDir: File): Boolean {
        synchronized(lock) {
            if (voskModel != null && loadedModelPath == modelDir.absolutePath) return true
            releaseModelLocked()
            return runCatching {
                LibVosk.setLogLevel(LogLevel.WARNINGS)
                voskModel = Model(modelDir.absolutePath)
                loadedModelPath = modelDir.absolutePath
                true
            }.getOrElse { err ->
                onError("Failed to initialize Vosk model: ${err.localizedMessage ?: "native load error"}")
                false
            }
        }
    }

    /**
     * Starts real offline microphone capture & Vosk constrained-grammar recognition for "Hey Venom".
     */
    @SuppressLint("MissingPermission")
    fun startListening(modelDir: File, isTest: Boolean = false): Boolean {
        if (!loadModel(modelDir)) return false

        // Always stop any prior capture cleanly before opening AudioRecord
        stopListeningSync()

        val model = synchronized(lock) { voskModel } ?: return false
        val minBuf = AudioRecord.getMinBufferSize(
            SAMPLE_RATE,
            AudioFormat.CHANNEL_IN_MONO,
            AudioFormat.ENCODING_PCM_16BIT
        )
        if (minBuf == AudioRecord.ERROR || minBuf == AudioRecord.ERROR_BAD_VALUE) {
            onError("Microphone AudioRecord buffer unavailable on this device.")
            return false
        }

        val bufferSize = maxOf(minBuf * 2, SAMPLE_RATE / 2) // ~250ms buffer
        val record = runCatching {
            AudioRecord(
                MediaRecorder.AudioSource.VOICE_RECOGNITION,
                SAMPLE_RATE,
                AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT,
                bufferSize
            )
        }.getOrElse { err ->
            onError("Could not open microphone for wake word: ${err.localizedMessage ?: "permission error"}")
            return false
        }

        if (record.state != AudioRecord.STATE_INITIALIZED) {
            runCatching { record.release() }
            onError("Microphone failed to initialize for offline wake word.")
            return false
        }

        val recognizer = runCatching {
            Recognizer(model, SAMPLE_RATE.toFloat(), WakeWordMatcher.CONSTRAINED_GRAMMAR_JSON)
        }.getOrElse { err ->
            runCatching { record.release() }
            onError("Vosk recognizer init failed: ${err.localizedMessage ?: "error"}")
            return false
        }

        audioRecord = record
        testMode.set(isTest)
        running.set(true)
        onStatusChanged(if (isTest) WakeWordListeningStatus.TESTING else WakeWordListeningStatus.LISTENING)

        activeJob = scope.launch {
            val pcm = ShortArray(2048)
            var activeRecord = record
            try {
                activeRecord.startRecording()
                var consecutiveReadErrors = 0
                while (isActive && running.get()) {
                    val nRead = activeRecord.read(pcm, 0, pcm.size)
                    if (nRead <= 0) {
                        consecutiveReadErrors++
                        if (consecutiveReadErrors >= 8) {
                            stopListeningInternal(activeRecord)
                            Thread.sleep(250L)
                            val recreated = runCatching {
                                AudioRecord(
                                    MediaRecorder.AudioSource.VOICE_RECOGNITION,
                                    SAMPLE_RATE,
                                    AudioFormat.CHANNEL_IN_MONO,
                                    AudioFormat.ENCODING_PCM_16BIT,
                                    bufferSize
                                )
                            }.getOrNull()
                            if (recreated == null || recreated.state != AudioRecord.STATE_INITIALIZED) {
                                runCatching { recreated?.release() }
                                onError("Microphone read failed repeatedly — wake word paused.")
                                break
                            }
                            audioRecord = recreated
                            activeRecord = recreated
                            runCatching { activeRecord.startRecording() }
                            consecutiveReadErrors = 0
                        }
                        continue
                    }
                    consecutiveReadErrors = 0

                    val rmsThreshold = rmsThresholdProvider().coerceIn(150, 2000)
                    val rms = computeRms(pcm, nRead)
                    val isFinal = recognizer.acceptWaveForm(pcm, nRead)
                    // Strict final-result only: never act on partial/incomplete speech
                    if (!isFinal) continue
                    val text = WakeWordMatcher.extractTextFromVoskJson(recognizer.result, isPartial = false)

                    if (text.isNotEmpty()) {
                        val now = System.currentTimeMillis()
                        if (now < suppressWakeUntilMs.get()) continue
                        val wasTest = testMode.get()
                        if (!wasTest && rms < rmsThreshold) continue
                        if (WakeWordMatcher.shouldTriggerWake(text, now, lastTriggerAtMs.get())) {
                            lastTriggerAtMs.set(now)
                            Log.d("VenomWakeWord", "WAKE_TRIGGER source=VoskWakeWordEngine phrase='$text' rms=${rms.toInt()} threshold=$rmsThreshold")
                            runCatching { recognizer.reset() }
                            stopListeningInternal(activeRecord)
                            mainHandler.post {
                                onWakeDetected(text, wasTest)
                            }
                            return@launch
                        }
                    }
                }
            } catch (e: Exception) {
                if (running.get()) {
                    onError("Wake word mic error: ${e.localizedMessage ?: "capture stopped"}")
                }
            } finally {
                runCatching { recognizer.close() }
                stopListeningInternal(activeRecord)
            }
        }
        return true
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
        val record = runCatching {
            AudioRecord(
                MediaRecorder.AudioSource.VOICE_RECOGNITION,
                SAMPLE_RATE,
                AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT,
                maxOf(minBuf * 2, SAMPLE_RATE / 2)
            )
        }.getOrNull()

        if (record == null || record.state != AudioRecord.STATE_INITIALIZED) {
            runCatching { record?.release() }
            onCaptured("")
            return
        }

        val recognizer = runCatching { Recognizer(model, SAMPLE_RATE.toFloat()) }.getOrNull()
        if (recognizer == null) {
            runCatching { record.release() }
            onCaptured("")
            return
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
            } catch (_: Exception) {
                // Best effort offline command capture
            } finally {
                runCatching { recognizer.close() }
                stopListeningInternal(record)
                onCaptured(bestText.trim())
            }
        }
    }

    /**
     * Synchronously stops and releases the microphone so Gemini Live can acquire it immediately
     * with zero AudioRecord conflict.
     */
    fun stopListeningSync(newStatus: WakeWordListeningStatus? = null) {
        running.set(false)
        testMode.set(false)
        val rec = audioRecord
        audioRecord = null
        if (rec != null) {
            runCatching { rec.stop() }
            runCatching { rec.release() }
        }
        activeJob?.cancel()
        activeJob = null
        if (newStatus != null) {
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

    private fun stopListeningInternal(record: AudioRecord) {
        running.set(false)
        if (audioRecord === record) {
            audioRecord = null
        }
        runCatching {
            if (record.recordingState == AudioRecord.RECORDSTATE_RECORDING) {
                record.stop()
            }
        }
        runCatching { record.release() }
    }

    private fun releaseModelLocked() {
        runCatching { voskModel?.close() }
        voskModel = null
        loadedModelPath = null
    }

    companion object {
        const val SAMPLE_RATE = 16000
    }
}
