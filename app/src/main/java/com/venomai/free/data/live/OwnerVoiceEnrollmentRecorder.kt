package com.venomai.free.data.live

import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.AudioTrack
import android.media.MediaRecorder
import android.media.audiofx.NoiseSuppressor
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.ParcelFileDescriptor
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.util.Base64
import android.util.Log
import com.venomai.free.data.model.EnrollmentLanguage
import com.venomai.free.data.model.EnrollmentStepCheckResult
import com.venomai.free.data.model.OwnerVoiceEnrollmentSentences
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.add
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
import java.io.ByteArrayOutputStream
import java.util.Arrays
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.coroutines.resume
import kotlin.math.sqrt

data class RecordedSampleMetrics(
    val durationMs: Long,
    val snrDb: Float,
    val clippingPercent: Float,
    val rms: Float,
    val dspPassed: Boolean,
    val dspReason: String
)

/**
 * Handles 16kHz PCM capture for:
 *  - 1.5s Silent Room Noise Baseline calibration
 *  - 10-sentence Owner Voice Enrollment steps (with live waveform + DSP clarity + SpeechRecognizer word check)
 *  - Live "Test My Voice" verification probe
 */
class OwnerVoiceEnrollmentRecorder(context: Context) {

    private val appContext = context.applicationContext
    private val isRecordingFlag = AtomicBoolean(false)
    private val isCaptureLoopRunning = AtomicBoolean(false)
    private val isPlayingPreview = AtomicBoolean(false)
    @Volatile private var previewTrack: AudioTrack? = null
    private val recordedBuffer = ByteArrayOutputStream()
    private val json = Json { ignoreUnknownKeys = true }
    private val httpClient = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(25, TimeUnit.SECONDS)
        .build()

    @Volatile private var cachedVerifyModel: String? = null
    @Volatile private var cachedVerifyModelAtMs: Long = 0L

    suspend fun measureRoomNoiseAssessment(durationMs: Long = 1400L): RoomNoiseAssessment {
        val rms = measureRoomNoiseFloor(durationMs)
        return OwnerVoiceEnrollmentLogic.assessRoomNoise(rms)
    }

    fun inspectSampleMetrics(pcm16Le: ByteArray, roomNoiseFloor: Float): RecordedSampleMetrics {
        val quality = SpeakerEmbeddingEngine.analyzeEnrollmentSample(
            pcm16Le = pcm16Le,
            roomBaselineRms = roomNoiseFloor
        )
        val durationMs = (quality.durationSec * 1000f).toLong().coerceAtLeast(0L)
        val rms = computeNormalizedRms(pcm16Le, pcm16Le.size)
        return RecordedSampleMetrics(
            durationMs = durationMs,
            snrDb = quality.snrDb,
            clippingPercent = (quality.clippingRatio * 100f).coerceIn(0f, 100f),
            rms = rms,
            dspPassed = quality.passed && quality.embedding != null,
            dspReason = quality.rejectionReason ?: if (quality.passed) "DSP voiceprint extracted" else "Weak or noisy sample"
        )
    }

    /**
     * Plays back the exact captured 16kHz mono 16-bit PCM buffer through AudioTrack so the user
     * can honestly hear what Venom recorded before choosing Confirm & Add or Re-record.
     */
    suspend fun playPcmPreview(
        pcm16Le: ByteArray,
        onFinished: () -> Unit = {}
    ) = withContext(Dispatchers.IO) {
        stopPlayback()
        if (pcm16Le.size < 2) {
            withContext(Dispatchers.Main) { onFinished() }
            return@withContext
        }
        val alignedLen = pcm16Le.size and 1.inv()
        val minBuf = AudioTrack.getMinBufferSize(
            SAMPLE_RATE,
            AudioFormat.CHANNEL_OUT_MONO,
            AudioFormat.ENCODING_PCM_16BIT
        ).coerceAtLeast(3200)
        val track = try {
            AudioTrack.Builder()
                .setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_MEDIA)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                        .build()
                )
                .setAudioFormat(
                    AudioFormat.Builder()
                        .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                        .setSampleRate(SAMPLE_RATE)
                        .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                        .build()
                )
                .setBufferSizeInBytes(minBuf)
                .setTransferMode(AudioTrack.MODE_STREAM)
                .build()
        } catch (e: Exception) {
            Log.w(TAG, "AudioTrack preview init failed", e)
            withContext(Dispatchers.Main) { onFinished() }
            return@withContext
        }

        if (track.state != AudioTrack.STATE_INITIALIZED) {
            track.release()
            withContext(Dispatchers.Main) { onFinished() }
            return@withContext
        }

        previewTrack = track
        isPlayingPreview.set(true)
        try {
            track.play()
            var offset = 0
            while (isPlayingPreview.get() && offset < alignedLen) {
                val chunkLen = minOf(3200, alignedLen - offset)
                val written = track.write(pcm16Le, offset, chunkLen)
                if (written <= 0) break
                offset += written
            }
            // Brief drain for final frames
            if (isPlayingPreview.get()) {
                kotlinx.coroutines.delay(140L)
            }
        } catch (e: Exception) {
            Log.w(TAG, "AudioTrack preview playback error", e)
        } finally {
            isPlayingPreview.set(false)
            try { track.pause(); track.flush(); track.stop() } catch (_: Exception) {}
            try { track.release() } catch (_: Exception) {}
            if (previewTrack === track) previewTrack = null
            withContext(Dispatchers.Main) { onFinished() }
        }
    }

    fun stopPlayback() {
        isPlayingPreview.set(false)
        previewTrack?.let { t ->
            try { t.pause(); t.flush(); t.stop() } catch (_: Exception) {}
            try { t.release() } catch (_: Exception) {}
        }
        previewTrack = null
    }

    /**
     * Explicitly wipes raw enrollment PCM bytes from memory after Confirm or Re-record so
     * only encrypted voiceprint embeddings persist in OwnerVoiceStore.
     */
    fun wipeRawPcm(pcm: ByteArray?) {
        if (pcm != null) {
            Arrays.fill(pcm, 0.toByte())
        }
        synchronized(recordedBuffer) {
            recordedBuffer.reset()
        }
    }

    suspend fun verifySampleWithGemini(
        pcm16Le: ByteArray,
        expectedSentence: String,
        apiKey: String
    ): GeminiVoiceCheckResult = withContext(Dispatchers.IO) {
        val cleanKey = apiKey.trim()
        if (cleanKey.isBlank() || pcm16Le.size < 3200) {
            return@withContext GeminiVoiceCheckResult.unavailable(
                if (cleanKey.isBlank()) "No Gemini API key configured" else "Clip too short for Gemini check"
            )
        }
        val modelId = resolveActiveGenerateContentModel(cleanKey)
            ?: return@withContext GeminiVoiceCheckResult.unavailable("No Gemini audio-verification model reachable")

        val wavBytes = OwnerVoiceEnrollmentLogic.buildWavBytesFromPcm16(pcm16Le, SAMPLE_RATE)
        val wavB64 = Base64.encodeToString(wavBytes, Base64.NO_WRAP)
        val prompt = buildString {
            append("Inspect this short voice enrollment clip carefully. ")
            append("The user was asked to speak this phrase: \"").append(expectedSentence).append("\". ")
            append("Respond ONLY with strict JSON matching these exact keys:\n")
            append("{\"spokenTranscript\":\"...\",\"matchesPrompt\":true,\"backgroundNoiseLevel\":\"LOW\",\"singleSpeakerOnly\":true,\"qualityReason\":\"...\"}\n")
            append("Rules: backgroundNoiseLevel must be LOW, MEDIUM, or HIGH. ")
            append("Set singleSpeakerOnly=false if more than one human voice overlaps or crowd/TV speech is audible. ")
            append("Set matchesPrompt=false if the speaker said clearly different words, remained silent, or was unintelligible.")
        }

        val payload = buildJsonObject {
            put("contents", buildJsonArray {
                add(buildJsonObject {
                    put("parts", buildJsonArray {
                        add(buildJsonObject {
                            put("inlineData", buildJsonObject {
                                put("mimeType", "audio/wav")
                                put("data", wavB64)
                            })
                        })
                        add(buildJsonObject { put("text", prompt) })
                    })
                })
            })
            put("generationConfig", buildJsonObject {
                put("temperature", 0.0)
                put("responseMimeType", "application/json")
            })
        }

        val url = "https://generativelanguage.googleapis.com/v1beta/models/$modelId:generateContent?key=$cleanKey"
        return@withContext runCatching {
            val req = Request.Builder()
                .url(url)
                .post(payload.toString().toRequestBody("application/json; charset=utf-8".toMediaType()))
                .build()
            httpClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) {
                    return@use GeminiVoiceCheckResult.unavailable("Gemini HTTP ${resp.code}")
                }
                val body = resp.body?.string().orEmpty()
                val text = extractFirstCandidateText(body)
                    ?: return@use GeminiVoiceCheckResult.unavailable("Empty Gemini response")
                OwnerVoiceEnrollmentLogic.parseGeminiVoiceCheckJson(text, usedModel = modelId)
                    ?: GeminiVoiceCheckResult.unavailable("Invalid Gemini JSON format")
            }
        }.getOrElse { e ->
            Log.w(TAG, "Gemini audio verification unavailable", e)
            GeminiVoiceCheckResult.unavailable("Offline / network error")
        }
    }

    suspend fun transcribeProbeWithGemini(
        pcm16Le: ByteArray,
        apiKey: String
    ): String? = withContext(Dispatchers.IO) {
        val cleanKey = apiKey.trim()
        if (cleanKey.isBlank() || pcm16Le.size < 3200) return@withContext null
        val modelId = resolveActiveGenerateContentModel(cleanKey) ?: return@withContext null
        val wavBytes = OwnerVoiceEnrollmentLogic.buildWavBytesFromPcm16(pcm16Le, SAMPLE_RATE)
        val wavB64 = Base64.encodeToString(wavBytes, Base64.NO_WRAP)
        val payload = buildJsonObject {
            put("contents", buildJsonArray {
                add(buildJsonObject {
                    put("parts", buildJsonArray {
                        add(buildJsonObject {
                            put("inlineData", buildJsonObject {
                                put("mimeType", "audio/wav")
                                put("data", wavB64)
                            })
                        })
                        add(buildJsonObject {
                            put("text", "Transcribe verbatim only the spoken words in this clip. Return plain text only (no quotes or explanation). If silent, return [silence].")
                        })
                    })
                })
            })
            put("generationConfig", buildJsonObject { put("temperature", 0.0) })
        }
        val url = "https://generativelanguage.googleapis.com/v1beta/models/$modelId:generateContent?key=$cleanKey"
        runCatching {
            val req = Request.Builder()
                .url(url)
                .post(payload.toString().toRequestBody("application/json; charset=utf-8".toMediaType()))
                .build()
            httpClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return@use null
                extractFirstCandidateText(resp.body?.string().orEmpty())?.trim()?.takeIf { it.isNotBlank() }
            }
        }.getOrNull()
    }

    private fun resolveActiveGenerateContentModel(cleanKey: String): String? {
        val now = System.currentTimeMillis()
        val cached = cachedVerifyModel
        if (!cached.isNullOrBlank() && (now - cachedVerifyModelAtMs) < 15 * 60_000L) {
            return cached
        }
        val url = "https://generativelanguage.googleapis.com/v1beta/models?pageSize=100&key=$cleanKey"
        return runCatching {
            val req = Request.Builder().url(url).get().build()
            httpClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return@use null
                val body = resp.body?.string().orEmpty()
                val arr = json.parseToJsonElement(body).jsonObject["models"]?.jsonArray ?: return@use null
                val candidates = arr.mapNotNull { el ->
                    val obj = el.jsonObject
                    val name = obj["name"]?.jsonPrimitive?.contentOrNull?.removePrefix("models/")?.trim().orEmpty()
                    val methods = obj["supportedGenerationMethods"]?.jsonArray
                        ?.mapNotNull { it.jsonPrimitive.contentOrNull?.lowercase() }
                        .orEmpty()
                    if (name.contains("gemini") && methods.any { it == "generatecontent" } &&
                        !name.contains("tts") && !name.contains("image") && !name.contains("embedding")
                    ) name else null
                }
                val chosen = candidates.sortedBy { id ->
                    val l = id.lowercase()
                    when {
                        l.contains("2.5-flash") && !l.contains("lite") -> 0
                        l.contains("2.0-flash") && !l.contains("lite") -> 1
                        l.contains("flash") && !l.contains("lite") && !l.contains("preview") -> 2
                        l.contains("flash") -> 3
                        else -> 8
                    }
                }.firstOrNull()
                if (chosen != null) {
                    cachedVerifyModel = chosen
                    cachedVerifyModelAtMs = now
                }
                chosen
            }
        }.getOrNull()
    }

    private fun extractFirstCandidateText(responseBody: String): String? = runCatching {
        val root = json.parseToJsonElement(responseBody).jsonObject
        root["candidates"]?.jsonArray
            ?.firstOrNull()?.jsonObject
            ?.get("content")?.jsonObject
            ?.get("parts")?.jsonArray
            ?.mapNotNull { it.jsonObject["text"]?.jsonPrimitive?.contentOrNull }
            ?.joinToString(" ")
            ?.trim()
    }.getOrNull()

    @SuppressLint("MissingPermission")
    suspend fun measureRoomNoiseFloor(durationMs: Long = 1400L): Float = withContext(Dispatchers.IO) {
        val minBuf = AudioRecord.getMinBufferSize(
            SAMPLE_RATE,
            AudioFormat.CHANNEL_IN_MONO,
            AudioFormat.ENCODING_PCM_16BIT
        ).coerceAtLeast(2048)

        val record = try {
            AudioRecord(
                MediaRecorder.AudioSource.VOICE_COMMUNICATION,
                SAMPLE_RATE,
                AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT,
                minBuf
            )
        } catch (_: Exception) {
            return@withContext 0.005f
        }

        if (record.state != AudioRecord.STATE_INITIALIZED) {
            record.release()
            return@withContext 0.005f
        }

        val buf = ByteArray(1280)
        var rmsSum = 0f
        var frames = 0
        try {
            record.startRecording()
            val deadline = System.currentTimeMillis() + durationMs
            while (System.currentTimeMillis() < deadline) {
                val read = record.read(buf, 0, buf.size)
                if (read > 1) {
                    rmsSum += computeNormalizedRms(buf, read)
                    frames++
                }
            }
        } catch (_: Exception) {
            // Fallback
        } finally {
            try { record.stop() } catch (_: Exception) {}
            try { record.release() } catch (_: Exception) {}
        }

        if (frames == 0) 0.005f else (rmsSum / frames).coerceIn(0.002f, 0.15f)
    }

    @SuppressLint("MissingPermission")
    suspend fun startCapture(
        onAmplitude: (Float) -> Unit,
        onError: (String) -> Unit
    ) = withContext(Dispatchers.IO) {
        if (!isRecordingFlag.compareAndSet(false, true)) return@withContext
        isCaptureLoopRunning.set(true)
        synchronized(recordedBuffer) {
            recordedBuffer.reset()
        }

        val minBuf = AudioRecord.getMinBufferSize(
            SAMPLE_RATE,
            AudioFormat.CHANNEL_IN_MONO,
            AudioFormat.ENCODING_PCM_16BIT
        ).coerceAtLeast(2560)

        val record = try {
            AudioRecord(
                MediaRecorder.AudioSource.VOICE_COMMUNICATION,
                SAMPLE_RATE,
                AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT,
                minBuf
            )
        } catch (e: Exception) {
            isCaptureLoopRunning.set(false)
            isRecordingFlag.set(false)
            onError(e.localizedMessage ?: "Microphone unavailable.")
            return@withContext
        }

        if (record.state != AudioRecord.STATE_INITIALIZED) {
            record.release()
            isCaptureLoopRunning.set(false)
            isRecordingFlag.set(false)
            onError("Microphone failed to initialize for enrollment.")
            return@withContext
        }

        var ns: NoiseSuppressor? = null
        try {
            if (NoiseSuppressor.isAvailable()) {
                ns = NoiseSuppressor.create(record.audioSessionId)?.apply { enabled = true }
            }
        } catch (_: Exception) {}

        val chunk = ByteArray(1280)
        try {
            record.startRecording()
            val maxDeadline = System.currentTimeMillis() + 12_000L
            while (isRecordingFlag.get() && System.currentTimeMillis() < maxDeadline) {
                val read = record.read(chunk, 0, chunk.size)
                if (read > 0) {
                    synchronized(recordedBuffer) {
                        recordedBuffer.write(chunk, 0, read)
                    }
                    onAmplitude((computeNormalizedRms(chunk, read) * 7.5f).coerceIn(0f, 1f))
                }
            }
        } catch (e: Exception) {
            onError(e.localizedMessage ?: "Recording interrupted.")
        } finally {
            isRecordingFlag.set(false)
            isCaptureLoopRunning.set(false)
            onAmplitude(0f)
            try { ns?.release() } catch (_: Exception) {}
            try { record.stop() } catch (_: Exception) {}
            try { record.release() } catch (_: Exception) {}
        }
    }

    suspend fun awaitStopCaptureAndGetPcm(): ByteArray = withContext(Dispatchers.IO) {
        isRecordingFlag.set(false)
        val deadline = System.currentTimeMillis() + 380L
        while (isCaptureLoopRunning.get() && System.currentTimeMillis() < deadline) {
            kotlinx.coroutines.delay(15L)
        }
        synchronized(recordedBuffer) {
            recordedBuffer.toByteArray()
        }
    }

    fun stopCaptureAndGetPcm(): ByteArray {
        isRecordingFlag.set(false)
        return synchronized(recordedBuffer) {
            recordedBuffer.toByteArray()
        }
    }

    fun cancelCapture() {
        isRecordingFlag.set(false)
        stopPlayback()
        synchronized(recordedBuffer) {
            recordedBuffer.reset()
        }
    }

    suspend fun verifyEnrollmentRecording(
        pcm16Le: ByteArray,
        expectedSentence: String,
        language: EnrollmentLanguage,
        roomNoiseFloor: Float,
        apiKey: String = ""
    ): EnrollmentStepCheckResult = withContext(Dispatchers.Default) {
        val quality = SpeakerEmbeddingEngine.analyzeEnrollmentSample(
            pcm16Le = pcm16Le,
            roomBaselineRms = roomNoiseFloor
        )
        if (!quality.passed || quality.embedding == null) {
            return@withContext EnrollmentStepCheckResult(
                passed = false,
                clarityScore = quality.clarityScorePercent,
                snrDb = quality.snrDb,
                voicedRatio = quality.voicedRatio,
                clippingRatio = quality.clippingRatio,
                wordMatchPercent = 0,
                recognizedText = "",
                rejectionReason = quality.rejectionReason ?: "Voice quality check failed.",
                embedding = null,
                pitchHz = quality.avgPitchHz
            )
        }

        // Verify sufficient active voiced speech duration (rejects brief clicks/single syllables while passing connected sentences)
        val activeSpeechSec = quality.durationSec * quality.voicedRatio
        if (activeSpeechSec < 0.35f) {
            return@withContext EnrollmentStepCheckResult(
                passed = false,
                clarityScore = quality.clarityScorePercent,
                snrDb = quality.snrDb,
                voicedRatio = quality.voicedRatio,
                clippingRatio = quality.clippingRatio,
                wordMatchPercent = 0,
                recognizedText = "",
                rejectionReason = "Speech was too brief. Please read the complete sentence clearly.",
                embedding = null,
                pitchHz = quality.avgPitchHz
            )
        }

        // 1. Primary online check: Gemini audio quality + spoken-word + single-speaker verification
        val geminiCheck = verifySampleWithGemini(
            pcm16Le = pcm16Le,
            expectedSentence = expectedSentence,
            apiKey = apiKey
        )
        if (geminiCheck.available) {
            val (combinedOk, combinedMsg) = OwnerVoiceEnrollmentLogic.evaluateCombinedSampleDecision(
                dspPassed = true,
                dspRejectionReason = null,
                gemini = geminiCheck
            )
            val matchPct = if (geminiCheck.spokenTranscript.isNotBlank()) {
                OwnerVoiceEnrollmentSentences.computeWordMatchPercent(expectedSentence, geminiCheck.spokenTranscript)
            } else {
                if (geminiCheck.matchesPrompt) 100 else 0
            }
            return@withContext EnrollmentStepCheckResult(
                passed = combinedOk,
                clarityScore = quality.clarityScorePercent,
                snrDb = quality.snrDb,
                voicedRatio = quality.voicedRatio,
                clippingRatio = quality.clippingRatio,
                wordMatchPercent = matchPct,
                recognizedText = geminiCheck.spokenTranscript,
                rejectionReason = if (combinedOk) null else combinedMsg,
                feedbackMessage = combinedMsg,
                embedding = if (combinedOk) quality.embedding else null,
                pitchHz = quality.avgPitchHz
            )
        }

        // 2. Fallback: on-device SpeechRecognizer word verification on Android 13+ (zero mic contention via pipe)
        val transcript = transcribePcmIfSupported(pcm16Le, language.speechLocaleTag)
        if (!transcript.isNullOrBlank()) {
            val matchPercent = OwnerVoiceEnrollmentSentences.computeWordMatchPercent(
                expectedSentence = expectedSentence,
                recognizedTranscript = transcript
            )
            if (matchPercent < 35) {
                return@withContext EnrollmentStepCheckResult(
                    passed = false,
                    clarityScore = quality.clarityScorePercent,
                    snrDb = quality.snrDb,
                    voicedRatio = quality.voicedRatio,
                    clippingRatio = quality.clippingRatio,
                    wordMatchPercent = matchPercent,
                    recognizedText = transcript,
                    rejectionReason = "Wrong words detected ($matchPercent% match). Please read the exact sentence clearly.",
                    embedding = null,
                    pitchHz = quality.avgPitchHz
                )
            }
            return@withContext EnrollmentStepCheckResult(
                passed = true,
                clarityScore = quality.clarityScorePercent,
                snrDb = quality.snrDb,
                voicedRatio = quality.voicedRatio,
                clippingRatio = quality.clippingRatio,
                wordMatchPercent = matchPercent,
                recognizedText = transcript,
                rejectionReason = null,
                embedding = quality.embedding,
                pitchHz = quality.avgPitchHz
            )
        }

        // 3. Honest offline fallback (NEVER fake a 100% word match!)
        EnrollmentStepCheckResult(
            passed = true,
            clarityScore = quality.clarityScorePercent,
            snrDb = quality.snrDb,
            voicedRatio = quality.voicedRatio,
            clippingRatio = quality.clippingRatio,
            wordMatchPercent = -1,
            recognizedText = "",
            rejectionReason = null,
            feedbackMessage = "Offline DSP check passed — Gemini word check unavailable",
            embedding = quality.embedding,
            pitchHz = quality.avgPitchHz
        )
    }

    private suspend fun transcribePcmIfSupported(pcm16Le: ByteArray, localeTag: String): String? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return null
        if (!SpeechRecognizer.isRecognitionAvailable(appContext)) return null

        return withTimeoutOrNull(3600L) {
            suspendCancellableCoroutine { cont ->
                val mainHandler = Handler(Looper.getMainLooper())
                mainHandler.post {
                    var recognizer: SpeechRecognizer? = null
                    var readFd: ParcelFileDescriptor? = null
                    var writeFd: ParcelFileDescriptor? = null
                    try {
                        val pipe = ParcelFileDescriptor.createPipe()
                        readFd = pipe[0]
                        writeFd = pipe[1]

                        recognizer = SpeechRecognizer.createSpeechRecognizer(appContext)
                        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                            putExtra(RecognizerIntent.EXTRA_LANGUAGE, localeTag)
                            putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
                            putExtra(RecognizerIntent.EXTRA_AUDIO_SOURCE, readFd)
                            putExtra(RecognizerIntent.EXTRA_AUDIO_SOURCE_CHANNEL_COUNT, 1)
                            putExtra(RecognizerIntent.EXTRA_AUDIO_SOURCE_ENCODING, AudioFormat.ENCODING_PCM_16BIT)
                            putExtra(RecognizerIntent.EXTRA_AUDIO_SOURCE_SAMPLING_RATE, SAMPLE_RATE)
                        }

                        recognizer.setRecognitionListener(object : RecognitionListener {
                            override fun onReadyForSpeech(params: Bundle?) {}
                            override fun onBeginningOfSpeech() {}
                            override fun onRmsChanged(rmsdB: Float) {}
                            override fun onBufferReceived(buffer: ByteArray?) {}
                            override fun onEndOfSpeech() {}
                            override fun onPartialResults(partialResults: Bundle?) {}
                            override fun onEvent(eventType: Int, params: Bundle?) {}

                            override fun onError(error: Int) {
                                try { recognizer?.destroy() } catch (_: Exception) {}
                                try { readFd?.close() } catch (_: Exception) {}
                                if (cont.isActive) cont.resume(null)
                            }

                            override fun onResults(results: Bundle?) {
                                val text = results
                                    ?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                                    ?.firstOrNull()
                                try { recognizer?.destroy() } catch (_: Exception) {}
                                try { readFd?.close() } catch (_: Exception) {}
                                if (cont.isActive) cont.resume(text)
                            }
                        })

                        recognizer.startListening(intent)
                        Thread {
                            try {
                                ParcelFileDescriptor.AutoCloseOutputStream(writeFd).use { os ->
                                    os.write(pcm16Le)
                                    os.flush()
                                }
                            } catch (_: Exception) {
                            }
                        }.start()
                    } catch (_: Exception) {
                        try { recognizer?.destroy() } catch (_: Exception) {}
                        try { readFd?.close() } catch (_: Exception) {}
                        try { writeFd?.close() } catch (_: Exception) {}
                        if (cont.isActive) cont.resume(null)
                    }
                }
            }
        }
    }

    private fun countSpeechSyllablePeaks(pcm16Le: ByteArray): Int {
        val windowBytes = 1280 // 40ms
        var peaks = 0
        var inSyllable = false
        var offset = 0
        while (offset + windowBytes <= pcm16Le.size) {
            val rms = computeNormalizedRms(pcm16Le, windowBytes, offset)
            if (rms >= 0.009f && !inSyllable) {
                peaks++
                inSyllable = true
            } else if (rms < 0.005f) {
                inSyllable = false
            }
            offset += windowBytes
        }
        return peaks
    }

    private fun computeNormalizedRms(bytes: ByteArray, length: Int, offset: Int = 0): Float {
        if (length < 2) return 0f
        var sumSq = 0.0
        var count = 0
        var i = offset
        val end = (offset + length).coerceAtMost(bytes.size)
        while (i + 1 < end) {
            val low = bytes[i].toInt() and 0xFF
            val high = bytes[i + 1].toInt()
            val sample = (high shl 8) or low
            sumSq += (sample * sample).toDouble()
            count++
            i += 2
        }
        if (count == 0) return 0f
        val rms = sqrt(sumSq / count)
        return (rms / 32768.0).toFloat().coerceIn(0f, 1f)
    }

    companion object {
        private const val TAG = "OwnerVoiceRecorder"
        private const val SAMPLE_RATE = 16000
    }
}
