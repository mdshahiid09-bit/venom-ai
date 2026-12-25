package com.venomai.free.data.live

import android.content.Context
import android.util.Log
import com.venomai.free.data.wakeword.VoskModelHealth
import com.venomai.free.data.wakeword.VoskModelManager
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.vosk.Model
import org.vosk.Recognizer
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong

/**
 * Single-mic-owner offline stop-word spotter ("stop", "ruko", "bas", "chup", "band karo").
 *
 * NEVER opens an AudioRecord. Receives 16 kHz PCM frames pushed directly from
 * [LiveAudioEngine]'s single capture loop during active AI playback so Noisy Mode
 * and normal mode can both halt playback in ~300-500 ms without self-triggering.
 */
class VoskStopCommandSpotter(
    private val context: Context,
    private val onStopCommandAccepted: (word: String) -> Unit
) {
    private val lock = Any()
    private var model: Model? = null
    private var recognizer: Recognizer? = null
    private val isReady = AtomicBoolean(false)
    private val initAttempted = AtomicBoolean(false)
    @Volatile private var isReleased = false
    private val lastTriggerAtMs = AtomicLong(0L)
    private val json = Json { ignoreUnknownKeys = true }

    @Volatile private var recentAssistantOutput: String = ""
    @Volatile private var recentAssistantOutputAtMs: Long = 0L

    fun recordAssistantOutput(text: String) {
        if (text.isBlank()) return
        recentAssistantOutput = (recentAssistantOutput + " " + text).takeLast(180)
        recentAssistantOutputAtMs = System.currentTimeMillis()
    }

    fun isAcceptedStopTranscript(transcript: String): Boolean =
        SmartInterruptionPolicy.shouldAcceptStopCommand(
            recognizedText = transcript,
            recentAssistantOutputText = recentAssistantOutput,
            msSinceAssistantOutput = System.currentTimeMillis() - recentAssistantOutputAtMs,
            micRms = 0.15f,
            speakerOutputRms = 0f,
            aecActive = true
        )

    fun ensureInitializedAsync() {
        if (isReleased || initAttempted.getAndSet(true)) return
        Thread({
            synchronized(lock) {
                if (isReleased) return@synchronized
                try {
                    val dir = VoskModelManager.getInternalModelDir(context)
                    val validation = VoskModelManager.validateModelDir(dir, "StopSpotter")
                    if (validation.health != VoskModelHealth.READY || validation.modelDir == null) {
                        Log.i(TAG, "[BARGE_IN_DIAG] VoskStopCommandSpotter inactive (Vosk model not installed; transcription + tap stop active)")
                        return@synchronized
                    }
                    if (isReleased) return@synchronized
                    val loadedModel = Model(validation.modelDir.absolutePath)
                    val rec = Recognizer(loadedModel, 16000.0f, STOP_GRAMMAR_JSON)
                    rec.setWords(false)
                    if (isReleased) {
                        runCatching { rec.close() }
                        runCatching { loadedModel.close() }
                        return@synchronized
                    }
                    model = loadedModel
                    recognizer = rec
                    isReady.set(true)
                    Log.i(TAG, "[BARGE_IN_DIAG] VoskStopCommandSpotter READY (single-mic-owner grammar active)")
                } catch (t: Throwable) {
                    Log.w(TAG, "[BARGE_IN_DIAG] VoskStopCommandSpotter init fallback: ${t.message}")
                    isReady.set(false)
                }
            }
        }, "venom-stop-spotter-init").start()
    }

    fun feedPlaybackPcm(
        pcm16kBytes: ByteArray,
        length: Int,
        micRms: Float,
        speakerRms: Float,
        aecActive: Boolean
    ) {
        if (isReleased || !isReady.get() || length <= 0) return
        val now = System.currentTimeMillis()
        if (now - lastTriggerAtMs.get() < TRIGGER_COOLDOWN_MS) return
        if (micRms < 0.018f) return

        val detectedWord: String? = synchronized(lock) {
            if (isReleased) return@synchronized null
            val rec = recognizer ?: return@synchronized null
            try {
                val isFinal = rec.acceptWaveForm(pcm16kBytes, length)
                val rawJson = if (isFinal) rec.result else rec.partialResult
                val key = if (isFinal) "text" else "partial"
                val text = runCatching {
                    json.parseToJsonElement(rawJson).jsonObject[key]?.jsonPrimitive?.contentOrNull
                }.getOrNull()?.trim().orEmpty()
                if (SmartInterruptionPolicy.isStopCommandText(text)) {
                    rec.reset()
                    text
                } else {
                    null
                }
            } catch (_: Throwable) {
                null
            }
        }

        if (!detectedWord.isNullOrBlank()) {
            val allowed = SmartInterruptionPolicy.shouldAcceptStopCommand(
                recognizedText = detectedWord,
                recentAssistantOutputText = recentAssistantOutput,
                msSinceAssistantOutput = now - recentAssistantOutputAtMs,
                micRms = micRms,
                speakerOutputRms = speakerRms,
                aecActive = aecActive
            )
            if (allowed) {
                lastTriggerAtMs.set(now)
                Log.i(TAG, "[BARGE_IN_DIAG] STOP_COMMAND_VOSK accepted='$detectedWord' micRms=${"%.3f".format(micRms)} spkRms=${"%.3f".format(speakerRms)} aec=$aecActive")
                onStopCommandAccepted(detectedWord)
            } else {
                Log.i(TAG, "[BARGE_IN_DIAG] STOP_COMMAND_VOSK rejected_self_echo='$detectedWord'")
            }
        }
    }

    fun resetSession() {
        synchronized(lock) {
            if (isReleased) return@synchronized
            runCatching { recognizer?.reset() }
        }
    }

    fun release() {
        isReady.set(false)
        synchronized(lock) {
            isReleased = true
            runCatching { recognizer?.close() }
            runCatching { model?.close() }
            recognizer = null
            model = null
        }
    }

    companion object {
        private const val TAG = "VoskStopSpotter"
        private const val TRIGGER_COOLDOWN_MS = 450L
        private const val STOP_GRAMMAR_JSON = """["stop", "ruko", "bas", "chup", "band karo", "[unk]"]"""
    }
}
