package com.venomai.free.wavoice

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import com.venomai.free.data.live.GeminiLiveClient
import com.venomai.free.data.live.LiveAudioEngine
import com.venomai.free.data.live.LiveFunctionCall
import com.venomai.free.data.model.CustomerLicenseState
import com.venomai.free.data.model.GirlfriendModeConfig
import com.venomai.free.data.model.GlobalCustomInstructionsConfig
import com.venomai.free.data.model.UserPersonalProfile
import com.venomai.free.data.model.VenomSettings
import com.venomai.free.data.remote.RemoteFeatureFlags
import com.venomai.free.data.remote.RemoteFreePlanPolicy
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.io.ByteArrayOutputStream
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicReference

/**
 * Real Gemini Live voice synthesizer & loudspeaker AudioTrack player for WhatsApp AI Voice Notes.
 * Uses ONLY Venom's real Gemini Live WebSocket audio stream (24 kHz 16-bit mono PCM) played via
 * USAGE_MEDIA AudioTrack so WhatsApp's mic captures Venom cleanly while AudioManager is in MODE_NORMAL.
 *
 * ZERO local Android TextToSpeech usage anywhere.
 */
object WhatsAppGeminiVoicePlayer {
    private val preparedScriptRef = AtomicReference<String?>(null)
    private val preparedPcmRef = AtomicReference<ByteArray?>(null)
    @Volatile private var activeClient: GeminiLiveClient? = null
    @Volatile private var activeTrack: AudioTrack? = null
    private val trackLock = Any()

    fun clearPrepared() {
        preparedScriptRef.set(null)
        preparedPcmRef.set(null)
        runCatching { activeClient?.disconnect() }
        activeClient = null
        synchronized(trackLock) {
            runCatching {
                activeTrack?.pause()
                activeTrack?.flush()
                activeTrack?.stop()
            }
            runCatching { activeTrack?.release() }
            activeTrack = null
        }
    }

    /**
     * Pre-synthesizes real Gemini Live 24kHz PCM audio BEFORE holding WhatsApp's mic button,
     * eliminating startup dead-silence and preventing empty WhatsApp recordings if the network fails.
     */
    suspend fun prepareSpeech(
        script: String,
        maxDurationSeconds: Int,
        settings: VenomSettings,
        userProfile: UserPersonalProfile = UserPersonalProfile(),
        customInstructions: GlobalCustomInstructionsConfig = GlobalCustomInstructionsConfig(),
        girlfriendMode: GirlfriendModeConfig = GirlfriendModeConfig(),
        licenseState: CustomerLicenseState = CustomerLicenseState(),
        freePlanPolicy: RemoteFreePlanPolicy = RemoteFreePlanPolicy(),
        featureFlags: RemoteFeatureFlags = RemoteFeatureFlags(),
        isCancelled: () -> Boolean = { false }
    ): Boolean = withContext(Dispatchers.IO) {
        val cleanScript = script.trim()
        if (cleanScript.isEmpty() || settings.apiKey.isBlank() || isCancelled()) {
            clearPrepared()
            return@withContext false
        }
        clearPrepared()

        val maxSec = maxDurationSeconds.coerceIn(
            WhatsAppVoiceNoteEngine.MIN_DURATION_SEC,
            WhatsAppVoiceNoteEngine.MAX_DURATION_SEC
        )
        val maxPcmBytes = maxSec * LiveAudioEngine.OUTPUT_SAMPLE_RATE * 2
        val pcmBuffer = ByteArrayOutputStream(minOf(maxPcmBytes, 240_000))
        val bufferLock = Any()
        val done = CompletableDeferred<Boolean>()
        val completedOrFailed = AtomicBoolean(false)

        val prompt =
            "Speak ONLY the exact following message aloud naturally in your voice for a WhatsApp voice note. " +
                "Do NOT add any greeting, intro, outro, explanation, or extra words. Do NOT call any tools.\n\n" +
                cleanScript

        val client = GeminiLiveClient(object : GeminiLiveClient.Listener {
            override fun onSetupComplete(sessionId: Long, handshakeLatencyMs: Long) {
                if (isCancelled()) {
                    if (completedOrFailed.compareAndSet(false, true)) done.complete(false)
                    return
                }
                val sent = activeClient?.sendTextMessage(prompt) ?: false
                if (!sent && completedOrFailed.compareAndSet(false, true)) {
                    done.complete(false)
                }
            }

            override fun onAudioChunkReceived(
                sessionId: Long,
                responseId: String,
                chunkIndex: Int,
                pcmBytes: ByteArray
            ) {
                if (isCancelled()) {
                    if (completedOrFailed.compareAndSet(false, true)) done.complete(false)
                    return
                }
                if (pcmBytes.size >= 2) {
                    val alignedLen = pcmBytes.size and 1.inv()
                    val reachedCap = synchronized(bufferLock) {
                        val remaining = maxPcmBytes - pcmBuffer.size()
                        if (remaining >= 2) {
                            val toWrite = minOf(alignedLen, remaining) and 1.inv()
                            if (toWrite >= 2) pcmBuffer.write(pcmBytes, 0, toWrite)
                        }
                        pcmBuffer.size() >= maxPcmBytes
                    }
                    if (reachedCap && completedOrFailed.compareAndSet(false, true)) {
                        done.complete(true)
                    }
                }
            }

            override fun onInputTranscription(text: String) {}
            override fun onOutputTranscription(text: String) {}
            override fun onModelTextPart(text: String) {}
            override fun onToolCalls(calls: List<LiveFunctionCall>) {}
            override fun onInterrupted(sessionId: Long, responseId: String?) {}

            override fun onTurnComplete(sessionId: Long, responseId: String?) {
                val hasAudio = synchronized(bufferLock) { pcmBuffer.size() >= 2 }
                if (completedOrFailed.compareAndSet(false, true)) done.complete(hasAudio)
            }

            override fun onDisconnected(code: Int, reason: String) {
                val hasAudio = synchronized(bufferLock) { pcmBuffer.size() >= 2 }
                if (completedOrFailed.compareAndSet(false, true)) done.complete(hasAudio)
            }

            override fun onError(message: String) {
                if (completedOrFailed.compareAndSet(false, true)) done.complete(false)
            }
        })

        activeClient = client
        try {
            client.connect(
                settings = settings,
                memories = emptyList(),
                userProfile = userProfile,
                customInstructions = customInstructions,
                girlfriendMode = girlfriendMode,
                licenseState = licenseState,
                freePlanPolicy = freePlanPolicy,
                featureFlags = featureFlags,
                includeGoogleSearch = false
            )
            val ok = withTimeoutOrNull((maxSec + 18) * 1000L) {
                done.await()
            } ?: synchronized(bufferLock) { pcmBuffer.size() >= 24_000 }
            val bytes = synchronized(bufferLock) { pcmBuffer.toByteArray() }
            if (ok && bytes.size >= 4_800 && !isCancelled()) {
                preparedScriptRef.set(cleanScript)
                preparedPcmRef.set(bytes)
                true
            } else {
                false
            }
        } finally {
            runCatching { client.disconnect() }
            if (activeClient === client) activeClient = null
        }
    }

    /**
     * Plays prepared real Gemini Live PCM audio (or synthesizes first if not pre-buffered)
     * on loudspeaker via USAGE_MEDIA AudioTrack and returns true ONLY when playback genuinely completes.
     */
    suspend fun playPreparedOrSynthesize(
        script: String,
        maxDurationSeconds: Int,
        settings: VenomSettings,
        userProfile: UserPersonalProfile = UserPersonalProfile(),
        customInstructions: GlobalCustomInstructionsConfig = GlobalCustomInstructionsConfig(),
        girlfriendMode: GirlfriendModeConfig = GirlfriendModeConfig(),
        licenseState: CustomerLicenseState = CustomerLicenseState(),
        freePlanPolicy: RemoteFreePlanPolicy = RemoteFreePlanPolicy(),
        featureFlags: RemoteFeatureFlags = RemoteFeatureFlags(),
        isCancelled: () -> Boolean = { false }
    ): Boolean = withContext(Dispatchers.IO) {
        val cleanScript = script.trim()
        if (cleanScript.isEmpty() || isCancelled()) return@withContext false

        val pcm = if (preparedScriptRef.get() == cleanScript && preparedPcmRef.get() != null) {
            preparedPcmRef.getAndSet(null)
        } else {
            val prepared = prepareSpeech(
                script = cleanScript,
                maxDurationSeconds = maxDurationSeconds,
                settings = settings,
                userProfile = userProfile,
                customInstructions = customInstructions,
                girlfriendMode = girlfriendMode,
                licenseState = licenseState,
                freePlanPolicy = freePlanPolicy,
                featureFlags = featureFlags,
                isCancelled = isCancelled
            )
            if (!prepared) return@withContext false
            preparedPcmRef.getAndSet(null)
        } ?: return@withContext false

        preparedScriptRef.set(null)
        playPcmOnLoudspeaker(pcm, isCancelled)
    }

    private suspend fun playPcmOnLoudspeaker(
        pcmBytes: ByteArray,
        isCancelled: () -> Boolean
    ): Boolean {
        val alignedLen = pcmBytes.size and 1.inv()
        if (alignedLen < 2 || isCancelled()) return false

        val sampleRate = LiveAudioEngine.OUTPUT_SAMPLE_RATE
        val minBuf = AudioTrack.getMinBufferSize(
            sampleRate,
            AudioFormat.CHANNEL_OUT_MONO,
            AudioFormat.ENCODING_PCM_16BIT
        ).coerceAtLeast(4800)

        val track = runCatching {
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
                        .setSampleRate(sampleRate)
                        .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                        .build()
                )
                .setBufferSizeInBytes(minBuf * 4)
                .setTransferMode(AudioTrack.MODE_STREAM)
                .build()
                .apply {
                    setVolume(1.0f)
                    play()
                }
        }.getOrNull() ?: return false

        synchronized(trackLock) {
            activeTrack = track
        }

        val subChunkSize = 1920 // 40ms at 24kHz 16-bit mono
        var totalFramesWritten = 0L
        var completedCleanly = false

        return try {
            var offset = 0
            while (offset < alignedLen) {
                if (isCancelled()) return false
                val len = minOf(subChunkSize, alignedLen - offset) and 1.inv()
                if (len < 2) break
                val written = synchronized(trackLock) {
                    val t = activeTrack ?: return@synchronized -1
                    runCatching {
                        t.write(pcmBytes, offset, len, AudioTrack.WRITE_BLOCKING)
                    }.getOrDefault(-1)
                }
                if (written <= 0) return false
                offset += written
                totalFramesWritten += (written / 2).toLong()
            }

            if (totalFramesWritten <= 0L) return false

            val expectedDurationMs = (totalFramesWritten * 1000L) / sampleRate
            val deadlineMs = System.currentTimeMillis() + expectedDurationMs + 3_500L
            while (System.currentTimeMillis() < deadlineMs) {
                if (isCancelled()) return false
                val headPos = synchronized(trackLock) {
                    runCatching { activeTrack?.playbackHeadPosition?.toLong() ?: totalFramesWritten }
                        .getOrDefault(totalFramesWritten)
                }
                val remainingFrames = (totalFramesWritten - headPos).coerceAtLeast(0L)
                if (remainingFrames <= 0L) {
                    completedCleanly = true
                    break
                }
                val waitMs = ((remainingFrames * 1000L) / sampleRate).coerceIn(50L, 250L)
                delay(waitMs)
            }
            if (completedCleanly && !isCancelled()) {
                // Brief capture tail so WhatsApp's mic records the final syllable before tapping Send
                delay(350L)
                !isCancelled()
            } else {
                false
            }
        } finally {
            synchronized(trackLock) {
                if (activeTrack === track) activeTrack = null
                runCatching {
                    track.pause()
                    track.flush()
                    track.stop()
                }
                runCatching { track.release() }
            }
        }
    }
}
