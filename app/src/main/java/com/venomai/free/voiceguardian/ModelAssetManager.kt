package com.venomai.free.voiceguardian

import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtSession
import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.FileOutputStream
import java.util.concurrent.TimeUnit

data class VoiceGuardianModelStatus(
    val sileroVadReady: Boolean = false,
    val speakerModelReady: Boolean = false,
    val isDownloading: Boolean = false,
    val downloadProgress: Float = 0f,
    val statusText: String = "ONNX models not downloaded (MFCC fallback active)",
    val errorMessage: String? = null
) {
    val allModelsReady: Boolean get() = sileroVadReady && speakerModelReady
}

/**
 * Manages offline `.onnx` model files (`silero_vad.onnx` + `nemo_en_titanet_small.onnx`).
 *
 * Resolution order:
 * 1. Existing file in `context.filesDir/voice_guardian/`
 * 2. Bundled file in `app/src/main/assets/` (copied once to `filesDir`)
 * 3. First-run 1-tap download inside Owner Mode from official k2-fsa/sherpa-onnx GitHub Releases
 */
class ModelAssetManager(context: Context) {

    private val appContext = context.applicationContext
    private val modelsDir = File(appContext.filesDir, "voice_guardian").apply { mkdirs() }
    private val httpClient = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .followRedirects(true)
        .build()

    private val _status = MutableStateFlow(VoiceGuardianModelStatus())
    val status: StateFlow<VoiceGuardianModelStatus> = _status.asStateFlow()

    @Volatile private var ortEnv: OrtEnvironment? = null
    @Volatile private var vadSession: OrtSession? = null
    @Volatile private var speakerSession: OrtSession? = null
    @Volatile private var lastLoadError: String? = null
    private val sessionLock = Any()

    init {
        refreshStatus()
    }

    fun vadModelFile(): File = File(modelsDir, SILERO_VAD_FILENAME)
    fun speakerModelFile(): File = File(modelsDir, SPEAKER_MODEL_FILENAME)

    fun refreshStatus(): VoiceGuardianModelStatus {
        copyBundledAssetIfPresent(SILERO_VAD_FILENAME, vadModelFile(), MIN_VAD_BYTES)
        copyBundledAssetIfPresent(SPEAKER_MODEL_FILENAME, speakerModelFile(), MIN_SPEAKER_BYTES)

        val vadOk = vadModelFile().let { it.exists() && it.length() > MIN_VAD_BYTES }
        val spkOk = speakerModelFile().let { it.exists() && it.length() > MIN_SPEAKER_BYTES }
        val vadLoaded = vadSession != null
        val spkLoaded = speakerSession != null
        val next = VoiceGuardianModelStatus(
            sileroVadReady = vadOk,
            speakerModelReady = spkOk,
            isDownloading = false,
            downloadProgress = if (vadOk && spkOk) 1f else 0f,
            statusText = when {
                vadLoaded && spkLoaded -> "Neural ONNX Loaded & Verified (Silero VAD + TitaNet-Small)"
                vadOk && spkOk -> "ONNX files downloaded — session will verify on first run"
                vadOk -> "Silero VAD ready — TitaNet-Small download pending"
                spkOk -> "TitaNet-Small ready — Silero VAD download pending"
                else -> "Neural ONNX not downloaded (Offline MFCC active)"
            },
            errorMessage = lastLoadError
        )
        _status.value = next
        return next
    }

    suspend fun verifyOnnxSessionsLoad(): VoiceGuardianModelStatus = withContext(Dispatchers.IO) {
        refreshStatus()
        val vadFile = vadModelFile()
        val spkFile = speakerModelFile()
        val vadLoaded = if (vadFile.exists() && vadFile.length() > MIN_VAD_BYTES) getOrCreateVadSession() != null else false
        val spkLoaded = if (spkFile.exists() && spkFile.length() > MIN_SPEAKER_BYTES) getOrCreateSpeakerSession() != null else false
        val next = _status.value.copy(
            sileroVadReady = vadFile.exists() && vadFile.length() > MIN_VAD_BYTES && vadLoaded,
            speakerModelReady = spkFile.exists() && spkFile.length() > MIN_SPEAKER_BYTES && spkLoaded,
            statusText = when {
                vadLoaded && spkLoaded -> "Neural ONNX Loaded & Verified (Silero VAD + TitaNet-Small)"
                lastLoadError != null -> "ONNX Load Failed — Offline MFCC Fallback Active"
                !vadFile.exists() && !spkFile.exists() -> "Neural ONNX not downloaded (Offline MFCC active)"
                else -> "Partial ONNX ready (VAD=${if (vadLoaded) "OK" else "NO"}, TitaNet=${if (spkLoaded) "OK" else "NO"})"
            },
            errorMessage = lastLoadError
        )
        _status.value = next
        next
    }

    suspend fun downloadMissingModels(): Result<Unit> = withContext(Dispatchers.IO) {
        try {
            refreshStatus()
            val cur = _status.value
            if (cur.allModelsReady) return@withContext Result.success(Unit)

            _status.value = cur.copy(
                isDownloading = true,
                downloadProgress = 0.05f,
                statusText = "Downloading Silero VAD (MIT)...",
                errorMessage = null
            )

            if (!cur.sileroVadReady) {
                downloadFileAtomic(SILERO_VAD_URL, vadModelFile()) { frac ->
                    _status.value = _status.value.copy(
                        downloadProgress = 0.05f + frac * 0.25f,
                        statusText = "Downloading silero_vad.onnx (${(frac * 100).toInt()}%)..."
                    )
                }
            }

            if (!cur.speakerModelReady) {
                _status.value = _status.value.copy(
                    downloadProgress = 0.30f,
                    statusText = "Downloading TitaNet-Small speaker model..."
                )
                downloadFileAtomic(SPEAKER_MODEL_URL, speakerModelFile()) { frac ->
                    _status.value = _status.value.copy(
                        downloadProgress = 0.30f + frac * 0.68f,
                        statusText = "Downloading nemo_en_titanet_small.onnx (${(frac * 100).toInt()}%)..."
                    )
                }
            }

            refreshStatus()
            if (_status.value.allModelsReady) {
                verifyOnnxSessionsLoad()
                Result.success(Unit)
            } else {
                val msg = "Downloaded ONNX files failed size verification."
                _status.value = _status.value.copy(isDownloading = false, errorMessage = msg)
                Result.failure(IllegalStateException(msg))
            }
        } catch (err: Exception) {
            val msg = err.localizedMessage ?: "Failed to download Voice Guardian ONNX models."
            _status.value = _status.value.copy(
                isDownloading = false,
                statusText = "Download failed — MFCC fallback still safe",
                errorMessage = msg
            )
            Result.failure(err)
        }
    }

    fun getLastLoadError(): String? = lastLoadError

    fun getOrCreateEnvironment(): OrtEnvironment? = synchronized(sessionLock) {
        try {
            ortEnv ?: OrtEnvironment.getEnvironment().also { ortEnv = it }
        } catch (t: Throwable) {
            lastLoadError = "ORT init error: ${t.javaClass.simpleName}: ${t.localizedMessage ?: "unknown"}"
            null
        }
    }

    fun getOrCreateVadSession(): OrtSession? = synchronized(sessionLock) {
        if (vadSession != null) return vadSession
        val file = vadModelFile()
        if (!file.exists() || file.length() < MIN_VAD_BYTES) return null
        return try {
            val env = getOrCreateEnvironment() ?: return null
            val opts = OrtSession.SessionOptions().apply {
                setIntraOpNumThreads(1)
            }
            env.createSession(file.absolutePath, opts).also {
                vadSession = it
                lastLoadError = null
            }
        } catch (t: Throwable) {
            lastLoadError = "Silero VAD load failed: ${t.javaClass.simpleName}: ${t.localizedMessage ?: "corrupt model"}"
            null
        }
    }

    fun getOrCreateSpeakerSession(): OrtSession? = synchronized(sessionLock) {
        if (speakerSession != null) return speakerSession
        val file = speakerModelFile()
        if (!file.exists() || file.length() < MIN_SPEAKER_BYTES) return null
        return try {
            val env = getOrCreateEnvironment() ?: return null
            val opts = OrtSession.SessionOptions().apply {
                setIntraOpNumThreads(2)
            }
            env.createSession(file.absolutePath, opts).also {
                speakerSession = it
                lastLoadError = null
            }
        } catch (t: Throwable) {
            lastLoadError = "TitaNet load failed: ${t.javaClass.simpleName}: ${t.localizedMessage ?: "corrupt model"}"
            null
        }
    }

    fun release() = synchronized(sessionLock) {
        runCatching { vadSession?.close() }
        runCatching { speakerSession?.close() }
        vadSession = null
        speakerSession = null
    }

    private fun copyBundledAssetIfPresent(assetName: String, target: File, minBytes: Long) {
        if (target.exists() && target.length() > minBytes) return
        try {
            appContext.assets.open(assetName).use { input ->
                val tmp = File(target.parentFile, "${target.name}.tmp")
                FileOutputStream(tmp).use { out -> input.copyTo(out) }
                if (target.exists()) target.delete()
                tmp.renameTo(target)
            }
        } catch (_: Exception) {
            // Not bundled in assets — user can download via 1-tap button in Owner Mode
        }
    }

    private fun downloadFileAtomic(url: String, dest: File, onProgress: (Float) -> Unit) {
        val req = Request.Builder().url(url).build()
        httpClient.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) {
                error("HTTP ${resp.code} downloading ${dest.name}")
            }
            val body = resp.body ?: error("Empty response body for ${dest.name}")
            val total = body.contentLength()
            val tmp = File(dest.parentFile, "${dest.name}.tmp")
            body.byteStream().use { input ->
                FileOutputStream(tmp).use { out ->
                    val buf = ByteArray(16 * 1024)
                    var readTotal = 0L
                    while (true) {
                        val n = input.read(buf)
                        if (n <= 0) break
                        out.write(buf, 0, n)
                        readTotal += n
                        if (total > 0L) {
                            onProgress((readTotal.toFloat() / total.toFloat()).coerceIn(0f, 1f))
                        }
                    }
                    out.flush()
                }
            }
            if (dest.exists()) dest.delete()
            if (!tmp.renameTo(dest)) {
                tmp.copyTo(dest, overwrite = true)
                tmp.delete()
            }
        }
    }

    companion object {
        const val SILERO_VAD_FILENAME = "silero_vad.onnx"
        const val SPEAKER_MODEL_FILENAME = "nemo_en_titanet_small.onnx"
        const val SILERO_VAD_URL =
            "https://github.com/k2-fsa/sherpa-onnx/releases/download/asr-models/silero_vad.onnx"
        const val SPEAKER_MODEL_URL =
            "https://github.com/k2-fsa/sherpa-onnx/releases/download/speaker-recongition-models/nemo_en_titanet_small.onnx"
        private const val MIN_VAD_BYTES = 100_000L
        private const val MIN_SPEAKER_BYTES = 1_000_000L
    }
}
