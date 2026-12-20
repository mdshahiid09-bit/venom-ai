package com.venomai.free.data.live

import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.media.AudioFormat
import android.media.AudioRecord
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
import com.venomai.free.data.model.EnrollmentLanguage
import com.venomai.free.data.model.EnrollmentStepCheckResult
import com.venomai.free.data.model.OwnerVoiceEnrollmentSentences
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.io.ByteArrayOutputStream
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.coroutines.resume
import kotlin.math.sqrt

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
    private val recordedBuffer = ByteArrayOutputStream()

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
        synchronized(recordedBuffer) {
            recordedBuffer.reset()
        }
    }

    suspend fun verifyEnrollmentRecording(
        pcm16Le: ByteArray,
        expectedSentence: String,
        language: EnrollmentLanguage,
        roomNoiseFloor: Float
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

        // Optional SpeechRecognizer word verification on Android 13+ (zero mic contention via pipe)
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

        // Offline / pre-API-33 fallback: HONEST reporting (never fake 100% word match)
        EnrollmentStepCheckResult(
            passed = true,
            clarityScore = quality.clarityScorePercent,
            snrDb = quality.snrDb,
            voicedRatio = quality.voicedRatio,
            clippingRatio = quality.clippingRatio,
            wordMatchPercent = -1,
            recognizedText = "Audio Quality Verified (Offline — Word Check Unavailable)",
            rejectionReason = null,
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
        private const val SAMPLE_RATE = 16000
    }
}
