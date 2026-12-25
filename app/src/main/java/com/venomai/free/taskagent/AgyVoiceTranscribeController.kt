package com.venomai.free.taskagent

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.util.Locale
import java.util.concurrent.TimeUnit

enum class TranscribePhase { IDLE, LISTENING, POLISHING }

data class AgyVoiceTranscribeState(
    val phase: TranscribePhase = TranscribePhase.IDLE,
    val partialTranscript: String = "",
    val committedTranscript: String = "",
    val waveformLevels: List<Float> = List(7) { 0f },
    val elapsedSec: Int = 0,
    val errorMessage: String? = null
) {
    val fullTranscript: String
        get() = listOf(committedTranscript.trim(), partialTranscript.trim())
            .filter { it.isNotEmpty() }
            .joinToString(" ")
            .trim()
}

/**
 * Pure-Kotlin helpers (unit-testable on JVM without Android Context).
 */
object AgyVoiceTranscribeUtils {
    private const val MIN_RMS_DB = -1f
    private const val MAX_RMS_DB = 11f

    fun normalizeRmsToBar(rmsDb: Float): Float {
        if (rmsDb.isNaN() || rmsDb.isInfinite()) return 0f
        return ((rmsDb - MIN_RMS_DB) / (MAX_RMS_DB - MIN_RMS_DB)).coerceIn(0f, 1f)
    }

    fun formatTimer(elapsedSec: Int): String {
        val s = elapsedSec.coerceAtLeast(0)
        return String.format(Locale.US, "%d:%02d", s / 60, s % 60)
    }

    fun appendToComposer(existingText: String, transcribed: String): String {
        val cleanNew = transcribed.trim()
        if (cleanNew.isEmpty()) return existingText
        val existing = existingText.trimEnd()
        return if (existing.isEmpty()) cleanNew else "$existing $cleanNew"
    }

    fun cleanPolishedTranscript(rawOutput: String): String {
        var s = rawOutput.trim()
        // Remove accidental surrounding quotes or fenced code wrappers
        if (s.startsWith("```") && s.endsWith("```") && s.length >= 6) {
            s = s.removePrefix("```").removeSuffix("```").trim()
        }
        s = s.replace(Regex("^(?:cleaned prompt|english prompt|prompt|output)\\s*:\\s*", RegexOption.IGNORE_CASE), "").trim()
        if ((s.startsWith("\"") && s.endsWith("\"")) || (s.startsWith("'") && s.endsWith("'"))) {
            if (s.length >= 2) s = s.substring(1, s.length - 1).trim()
        }
        return s.replace(Regex("[\\r\\n]+"), " ").replace(Regex("[ \\t]{2,}"), " ").trim()
    }
}

/**
 * Gemini-style Live Voice Transcribe Controller for the Tasks tab:
 * - Live phase: silent background Android SpeechRecognizer (ZERO popup dialog!), en-IN with hi-IN fallback.
 * - Real amplitude waveform driven ONLY by onRmsChanged (zero fake wave motion).
 * - Polish phase: STRICTLY via local Antigravity CLI bridge (`POST /v1/chat/completions`) —
 *   NEVER uses the user's Gemini Live / Voice API key!
 * - Honest fallback: inserts raw transcript if `agy` is offline/fails.
 */
class AgyVoiceTranscribeController(context: Context) {
    private val appContext = context.applicationContext
    private val mainHandler = Handler(Looper.getMainLooper())
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val json = Json { ignoreUnknownKeys = true }
    private val polishClient = OkHttpClient.Builder()
        .connectTimeout(2, TimeUnit.SECONDS)
        .readTimeout(25, TimeUnit.SECONDS)
        .writeTimeout(10, TimeUnit.SECONDS)
        .build()

    private val _state = MutableStateFlow(AgyVoiceTranscribeState())
    val stateFlow: StateFlow<AgyVoiceTranscribeState> = _state.asStateFlow()

    private var recognizer: SpeechRecognizer? = null
    private var timerJob: Job? = null
    private var polishJob: Job? = null
    private var activeLocale: String = "en-IN"
    private var triedLocaleFallback: Boolean = false
    @Volatile private var userCancelledOrStopped: Boolean = false

    fun startListening() {
        mainHandler.post {
            if (!SpeechRecognizer.isRecognitionAvailable(appContext)) {
                _state.value = AgyVoiceTranscribeState(
                    phase = TranscribePhase.IDLE,
                    errorMessage = "Speech recognition is not available on this device."
                )
                return@post
            }
            polishJob?.cancel()
            destroyRecognizerOnMain()
            userCancelledOrStopped = false
            activeLocale = "en-IN"
            triedLocaleFallback = false
            _state.value = AgyVoiceTranscribeState(phase = TranscribePhase.LISTENING)
            startTimer()
            launchRecognizerOnMain(activeLocale)
        }
    }

    private fun startTimer() {
        timerJob?.cancel()
        timerJob = scope.launch {
            var sec = 0
            while (_state.value.phase == TranscribePhase.LISTENING) {
                delay(1000L)
                if (_state.value.phase == TranscribePhase.LISTENING) {
                    sec++
                    _state.update { it.copy(elapsedSec = sec) }
                }
            }
        }
    }

    private fun launchRecognizerOnMain(localeTag: String) {
        val sr = SpeechRecognizer.createSpeechRecognizer(appContext)
        recognizer = sr
        sr.setRecognitionListener(object : RecognitionListener {
            override fun onReadyForSpeech(params: Bundle?) = Unit
            override fun onBeginningOfSpeech() = Unit
            override fun onBufferReceived(buffer: ByteArray?) = Unit
            override fun onEndOfSpeech() {
                // Flatten bars gently when speech ends
                _state.update { it.copy(waveformLevels = List(7) { 0f }) }
            }

            override fun onRmsChanged(rmsdB: Float) {
                val bar = AgyVoiceTranscribeUtils.normalizeRmsToBar(rmsdB)
                _state.update { cur ->
                    if (cur.phase != TranscribePhase.LISTENING) cur
                    else cur.copy(waveformLevels = cur.waveformLevels.drop(1) + bar)
                }
            }

            override fun onPartialResults(partialResults: Bundle?) {
                val txt = partialResults
                    ?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                    ?.firstOrNull()
                    ?.trim()
                    .orEmpty()
                if (txt.isNotEmpty()) {
                    _state.update { it.copy(partialTranscript = txt) }
                }
            }

            override fun onResults(results: Bundle?) {
                val chunk = results
                    ?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                    ?.firstOrNull()
                    ?.trim()
                    .orEmpty()
                _state.update { cur ->
                    val merged = listOf(cur.committedTranscript.trim(), chunk)
                        .filter { it.isNotEmpty() }
                        .joinToString(" ")
                    cur.copy(committedTranscript = merged, partialTranscript = "")
                }
                // Continue listening seamlessly until user taps Stop / Send / Cancel
                if (!userCancelledOrStopped && _state.value.phase == TranscribePhase.LISTENING) {
                    mainHandler.postDelayed({
                        if (!userCancelledOrStopped && _state.value.phase == TranscribePhase.LISTENING) {
                            destroyRecognizerOnMain()
                            launchRecognizerOnMain(activeLocale)
                        }
                    }, 120L)
                }
            }

            override fun onError(error: Int) {
                if (userCancelledOrStopped || _state.value.phase != TranscribePhase.LISTENING) return
                val isQuietTimeout = error == SpeechRecognizer.ERROR_NO_MATCH || error == SpeechRecognizer.ERROR_SPEECH_TIMEOUT
                if (isQuietTimeout && !triedLocaleFallback && _state.value.fullTranscript.isBlank()) {
                    triedLocaleFallback = true
                    activeLocale = "hi-IN"
                    mainHandler.postDelayed({
                        if (!userCancelledOrStopped && _state.value.phase == TranscribePhase.LISTENING) {
                            destroyRecognizerOnMain()
                            launchRecognizerOnMain(activeLocale)
                        }
                    }, 150L)
                    return
                }
                if (isQuietTimeout) {
                    // Restart silently so user can keep speaking naturally
                    mainHandler.postDelayed({
                        if (!userCancelledOrStopped && _state.value.phase == TranscribePhase.LISTENING) {
                            destroyRecognizerOnMain()
                            launchRecognizerOnMain(activeLocale)
                        }
                    }, 220L)
                    return
                }
                _state.update { it.copy(waveformLevels = List(7) { 0f }, errorMessage = mapSpeechError(error)) }
            }

            override fun onEvent(eventType: Int, params: Bundle?) = Unit
        })

        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, localeTag)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, localeTag)
            putExtra(RecognizerIntent.EXTRA_CALLING_PACKAGE, appContext.packageName)
            putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
        }
        runCatching { sr.startListening(intent) }.onFailure {
            _state.value = AgyVoiceTranscribeState(
                phase = TranscribePhase.IDLE,
                errorMessage = "Could not start microphone."
            )
        }
    }

    fun cancel() {
        userCancelledOrStopped = true
        timerJob?.cancel()
        polishJob?.cancel()
        mainHandler.post { destroyRecognizerOnMain() }
        _state.value = AgyVoiceTranscribeState(phase = TranscribePhase.IDLE)
    }

    /**
     * Stops live listening, polishes the raw transcript into clean English STRICTLY via local `agy` CLI bridge,
     * and delivers `(finalText, usedRawFallback)` back on the Main thread.
     */
    fun stopAndPolish(
        bridgeBaseUrl: String,
        modelId: String,
        onComplete: (finalText: String, usedRawFallback: Boolean) -> Unit
    ) {
        userCancelledOrStopped = true
        timerJob?.cancel()
        val raw = _state.value.fullTranscript
        mainHandler.post { destroyRecognizerOnMain() }

        if (raw.isBlank()) {
            _state.value = AgyVoiceTranscribeState(phase = TranscribePhase.IDLE)
            onComplete("", false)
            return
        }

        _state.update {
            it.copy(
                phase = TranscribePhase.POLISHING,
                waveformLevels = List(7) { 0f },
                errorMessage = null
            )
        }

        polishJob?.cancel()
        polishJob = scope.launch {
            val polished = polishViaAgyBridge(bridgeBaseUrl, modelId, raw)
            val usedFallback = polished.isNullOrBlank()
            val result = if (usedFallback) raw else polished!!
            withContext(Dispatchers.Main) {
                _state.value = AgyVoiceTranscribeState(phase = TranscribePhase.IDLE)
                onComplete(result, usedFallback)
            }
        }
    }

    private fun polishViaAgyBridge(bridgeBaseUrl: String, modelId: String, rawSpeech: String): String? {
        val base = bridgeBaseUrl.trim().trimEnd('/').ifBlank { "http://127.0.0.1:8787" }
        val payload = buildJsonObject {
            if (modelId.isNotBlank()) put("model", modelId)
            put("messages", buildJsonArray {
                add(buildJsonObject {
                    put("role", "system")
                    put(
                        "content",
                        "You are a speech-to-prompt cleaner. Translate and clean the user's raw speech (Hindi, Hinglish, or English) into ONE crisp, grammatically clean, properly punctuated English prompt. Output ONLY the cleaned English prompt — zero filler, zero quotes, zero explanations, zero markdown."
                    )
                })
                add(buildJsonObject {
                    put("role", "user")
                    put("content", rawSpeech)
                })
            })
        }
        return runCatching {
            val token = com.venomai.free.terminal.VenomBridgeService.authToken()
            val req = Request.Builder()
                .url("$base/v1/chat/completions")
                .apply { if (token.isNotBlank()) addHeader("Authorization", "Bearer $token") }
                .post(payload.toString().toRequestBody("application/json; charset=utf-8".toMediaType()))
                .addHeader("Accept", "application/json")
                .build()
            polishClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return@runCatching null
                val body = resp.body?.string().orEmpty()
                val root = json.parseToJsonElement(body).jsonObject
                val text = root["choices"]?.jsonArray?.firstOrNull()?.jsonObject
                    ?.get("message")?.jsonObject?.get("content")?.jsonPrimitive?.contentOrNull.orEmpty()
                val cleaned = AgyVoiceTranscribeUtils.cleanPolishedTranscript(text)
                cleaned.takeIf { it.isNotBlank() }
            }
        }.getOrNull()
    }

    private fun mapSpeechError(code: Int): String = when (code) {
        SpeechRecognizer.ERROR_AUDIO -> "Microphone audio error."
        SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> "Microphone permission required."
        SpeechRecognizer.ERROR_NETWORK, SpeechRecognizer.ERROR_NETWORK_TIMEOUT -> "Speech network error."
        SpeechRecognizer.ERROR_RECOGNIZER_BUSY -> "Microphone is busy."
        else -> "Listening interrupted."
    }

    private fun destroyRecognizerOnMain() {
        runCatching {
            recognizer?.stopListening()
            recognizer?.cancel()
            recognizer?.destroy()
        }
        recognizer = null
    }

    fun dispose() {
        userCancelledOrStopped = true
        timerJob?.cancel()
        polishJob?.cancel()
        mainHandler.post { destroyRecognizerOnMain() }
    }
}
