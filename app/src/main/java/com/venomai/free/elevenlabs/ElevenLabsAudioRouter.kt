package com.venomai.free.elevenlabs

import java.io.ByteArrayOutputStream

/**
 * Carries an odd trailing byte across raw 16-bit PCM chunks so sample alignment
 * is never shifted or silently dropped.
 */
class PcmEvenFrameCarry {
    private var carriedByte: Byte? = null

    fun align(chunk: ByteArray): ByteArray {
        if (chunk.isEmpty()) return ByteArray(0)
        val combinedSize = chunk.size + if (carriedByte != null) 1 else 0
        if (combinedSize < 2) {
            carriedByte = chunk[0]
            return ByteArray(0)
        }
        val evenLen = combinedSize and 1.inv()
        val out = ByteArray(evenLen)
        var dst = 0
        var src = 0
        carriedByte?.let { prev ->
            out[dst++] = prev
            carriedByte = null
        }
        val toCopy = evenLen - dst
        System.arraycopy(chunk, src, out, dst, toCopy)
        src += toCopy
        if (src < chunk.size) {
            carriedByte = chunk[src]
        }
        return out
    }

    fun hasCarriedByte(): Boolean = carriedByte != null

    fun reset() {
        carriedByte = null
    }
}

/**
 * Bounded in-memory buffer holding a turn's Gemini PCM solely so "Allow fallback to Gemini"
 * can replay from the start of the turn if ElevenLabs fails BEFORE any ElevenLabs audio played.
 */
class BoundedPcmFallbackBuffer(
    private val maxBytes: Int = DEFAULT_MAX_BYTES
) {
    private val chunks = ArrayDeque<ByteArray>()
    private var totalBytes = 0

    fun append(pcm: ByteArray) {
        if (pcm.isEmpty() || totalBytes >= maxBytes) return
        val remaining = maxBytes - totalBytes
        val slice = if (pcm.size <= remaining) pcm else pcm.copyOf(remaining)
        chunks.addLast(slice)
        totalBytes += slice.size
    }

    fun drainAll(): List<ByteArray> {
        val out = chunks.toList()
        chunks.clear()
        totalBytes = 0
        return out
    }

    fun sizeBytes(): Int = totalBytes

    fun clear() {
        chunks.clear()
        totalBytes = 0
    }

    companion object {
        // 5 seconds of 24 kHz 16-bit mono PCM (48,000 bytes/sec * 5 = 240,000 bytes)
        const val DEFAULT_MAX_BYTES = 240_000
    }
}

/**
 * Transport abstraction for a single-turn ElevenLabs stream (implemented by ElevenLabsTurnWebSocket
 * at runtime and faked in pure-JVM tests).
 */
interface ElevenLabsStreamTransport {
    fun sendChunk(textEndingWithSpace: String, flush: Boolean = false)
    fun sendEndOfStreamOnce()
    fun cancel()
}

/**
 * Single playback sink abstraction (wired to LiveAudioEngine in production).
 */
interface RoutedAudioSink {
    fun enqueue(chunk: RoutedAudioChunk): Boolean
    fun pauseAndFlushAudioTrack()
    fun hasPendingAudioToDrain(): Boolean
}

data class AudioRouterConfig(
    val enabled: Boolean = false,
    val voiceId: String = "",
    val modelId: String = ElevenLabsModelWhitelist.DEFAULT_MODEL_ID,
    val voiceSettings: ElevenLabsVoiceSettings = ElevenLabsVoiceSettings(),
    val allowGeminiFallback: Boolean = false
)

/**
 * Thread-safe single-voice state machine owning route (GEMINI | ELEVEN), voiceId, modelId, and epoch.
 *
 * Invariants:
 * - Only caller of `sink.enqueue(...)` for routed live audio.
 * - Every chunk carries `(epoch, source)`. `canWriteUnderSinkLock(epoch, source)` checks BOTH
 *   under the exact same lock held by `flush()` so a flush can never slip between check and write.
 * - Route and voice are latched when a model turn starts.
 * - During an ELEVEN turn, Gemini inline audio is dropped before reaching the sink (never muted via volume=0).
 * - Mid-turn toggle / voice / model changes flush immediately and drop the rest of the turn (both sources).
 * - Odd-length chunks carry their trailing byte to the next chunk.
 * - ~150 ms jitter buffer (7,200 bytes @ 24 kHz 16-bit mono) before first ElevenLabs write.
 * - Fallback ON: pre-audio failure plays buffered Gemini PCM; mid-speech failure drops remainder & uses Gemini next turn.
 * - Fallback OFF: turn stays silent, text stays visible, error banner shows.
 */
class ElevenLabsAudioRouter(
    private val sink: RoutedAudioSink,
    private val streamFactory: (
        epoch: Long,
        voiceId: String,
        modelId: String,
        settings: ElevenLabsVoiceSettings,
        callbacks: ElevenLabsTurnWebSocket.Callbacks
    ) -> ElevenLabsStreamTransport,
    private val onErrorChanged: (ElevenLabsError?) -> Unit = {},
    private val onFallbackBadgeChanged: (Boolean) -> Unit = {},
    private val onTurnDrainReady: (epoch: Long) -> Unit = {},
    private val jitterBufferBytes: Int = DEFAULT_JITTER_BUFFER_BYTES,
    private val maxFallbackBytes: Int = BoundedPcmFallbackBuffer.DEFAULT_MAX_BYTES
) {
    private val stateLock = Any()
    private val chunker = ElevenLabsTextChunker()
    private val oddByteCarry = PcmEvenFrameCarry()
    private val jitterBuffer = ByteArrayOutputStream(jitterBufferBytes)
    private val fallbackBuffer = BoundedPcmFallbackBuffer(maxFallbackBytes)

    @Volatile private var config = AudioRouterConfig()
    @Volatile private var epoch: Long = 1L

    private var turnActive = false
    private var currentTurnRoute: VoiceRoute = VoiceRoute.GEMINI
    private var latchedVoiceId: String = ""
    private var latchedModelId: String = ElevenLabsModelWhitelist.DEFAULT_MODEL_ID
    private var latchedSettings: ElevenLabsVoiceSettings = ElevenLabsVoiceSettings()
    private var dropRestOfTurn = false
    private var fallbackNextTurnToGemini = false
    private var isFallbackBadgeActive = false
    private var elevenAudioReceivedInTurn = false
    private var elevenAudioWrittenToSinkInTurn = false
    private var jitterPrimed = false
    private var turnCompleteReceived = false
    private var elevenStreamFinal = false
    private var activeStream: ElevenLabsStreamTransport? = null
    private var activeStreamEpoch: Long = 0L

    fun currentEpoch(): Long = synchronized(stateLock) { epoch }
    fun currentTurnRoute(): VoiceRoute = synchronized(stateLock) { currentTurnRoute }
    fun isTurnActive(): Boolean = synchronized(stateLock) { turnActive }
    fun isDropRestOfTurn(): Boolean = synchronized(stateLock) { dropRestOfTurn }
    fun isFallbackBadgeActive(): Boolean = synchronized(stateLock) { isFallbackBadgeActive }

    fun effectiveConfiguredRoute(): VoiceRoute = synchronized(stateLock) {
        when {
            !config.enabled || config.voiceId.isBlank() || !ElevenLabsModelWhitelist.isAllowed(config.modelId) -> VoiceRoute.GEMINI
            fallbackNextTurnToGemini -> VoiceRoute.GEMINI
            else -> VoiceRoute.ELEVEN
        }
    }

    /**
     * True strictly when an ELEVEN turn is buffering, streaming, or waiting for hardware sink drain.
     */
    fun isElevenTurnSpeakingOrBuffering(): Boolean {
        val checkSinkDrain: Boolean
        synchronized(stateLock) {
            if (!turnActive || currentTurnRoute != VoiceRoute.ELEVEN || dropRestOfTurn) return false
            val waitingForStream = activeStream != null && !elevenStreamFinal
            val hasJitterBytes = jitterBuffer.size() > 0
            if (waitingForStream || hasJitterBytes) return true
            checkSinkDrain = elevenAudioWrittenToSinkInTurn
        }
        return checkSinkDrain && sink.hasPendingAudioToDrain()
    }

    /**
     * Updates user config (toggle, voiceId, modelId, settings, fallback flag).
     * If toggle, voiceId, or modelId changed mid-turn: calls flush() and drops the REST of that turn (both sources).
     */
    fun updateConfig(newConfig: AudioRouterConfig, reason: String = "config_change") {
        val normalized = newConfig.copy(
            voiceId = newConfig.voiceId.trim(),
            modelId = ElevenLabsModelWhitelist.validateOrDefault(newConfig.modelId),
            voiceSettings = newConfig.voiceSettings.sanitized()
        )
        val shouldFlushAndDropTurn: Boolean
        val shouldClearFallbackLatch: Boolean
        synchronized(stateLock) {
            val prev = config
            val toggleChanged = prev.enabled != normalized.enabled
            val voiceChanged = prev.voiceId != normalized.voiceId
            val modelChanged = prev.modelId != normalized.modelId
            shouldFlushAndDropTurn = (toggleChanged || voiceChanged || modelChanged) && turnActive
            shouldClearFallbackLatch = toggleChanged || voiceChanged || modelChanged
            config = normalized
            if (shouldClearFallbackLatch) {
                fallbackNextTurnToGemini = false
                isFallbackBadgeActive = false
            }
        }
        if (shouldClearFallbackLatch) {
            onFallbackBadgeChanged(false)
            onErrorChanged(null)
        }
        if (shouldFlushAndDropTurn) {
            flush(reason = reason, dropRemainingTurn = true)
        } else if (shouldClearFallbackLatch) {
            flush(reason = reason, dropRemainingTurn = false)
        }
    }

    /**
     * Fast check invoked under the SAME lock as AudioTrack.write() and pause/flush().
     * Guarantees no chunk from a stale epoch or wrong route can ever slip into the sink.
     */
    fun canWriteUnderSinkLock(chunkEpoch: Long, source: VoiceRoute): Boolean = synchronized(stateLock) {
        chunkEpoch == epoch &&
            !dropRestOfTurn &&
            source == currentTurnRoute
    }

    /**
     * Called atomically from LiveAudioEngine.flushPlayback() under audioTrackLock.
     * Increments epoch immediately so any in-flight write fails canWriteUnderSinkLock().
     */
    fun incrementEpochOnlyLocked(): Long = synchronized(stateLock) {
        epoch++
        epoch
    }

    /**
     * Full flush: increment epoch, cancel WebSocket (cancel(), not close), clear text buffer
     * and audio queues, pause+flush AudioTrack.
     */
    fun flush(reason: String, dropRemainingTurn: Boolean = false, flushAudioTrack: Boolean = true) {
        val streamToCancel: ElevenLabsStreamTransport?
        val newEpoch: Long
        synchronized(stateLock) {
            epoch++
            newEpoch = epoch
            streamToCancel = activeStream
            activeStream = null
            activeStreamEpoch = 0L
            chunker.reset()
            oddByteCarry.reset()
            jitterBuffer.reset()
            fallbackBuffer.clear()
            jitterPrimed = false
            elevenAudioReceivedInTurn = false
            elevenAudioWrittenToSinkInTurn = false
            if (dropRemainingTurn && turnActive) {
                dropRestOfTurn = true
            } else {
                turnActive = false
                dropRestOfTurn = false
                turnCompleteReceived = false
                elevenStreamFinal = true
            }
        }
        streamToCancel?.cancel()
        if (flushAudioTrack) {
            sink.pauseAndFlushAudioTrack()
        }
        // Notify caller if a flush occurred so deferred UI transitions settle safely.
        if (!dropRemainingTurn) {
            onTurnDrainReady(newEpoch)
        }
    }

    /**
     * Handles an incoming Gemini inline PCM chunk.
     * - On GEMINI turn (or toggle OFF): forwards straight to sink.
     * - On ELEVEN turn: drops Gemini PCM before sink (optionally retains bounded copy if fallback ON).
     * - On dropped turn: drops chunk.
     */
    fun onGeminiAudioChunk(pcmBytes: ByteArray): Boolean {
        if (pcmBytes.isEmpty()) return false
        val chunkEpoch: Long
        val shouldForwardToSink: Boolean
        synchronized(stateLock) {
            ensureTurnLatchedLocked()
            if (dropRestOfTurn) return false
            if (currentTurnRoute == VoiceRoute.GEMINI) {
                chunkEpoch = epoch
                shouldForwardToSink = true
            } else {
                // ELEVEN turn: NEVER send Gemini inline audio to the sink.
                if (config.allowGeminiFallback && !elevenAudioReceivedInTurn) {
                    fallbackBuffer.append(pcmBytes)
                }
                return false
            }
        }
        return if (shouldForwardToSink) {
            sink.enqueue(RoutedAudioChunk(chunkEpoch, VoiceRoute.GEMINI, pcmBytes))
        } else {
            false
        }
    }

    /**
     * Handles a raw Gemini outputTranscription fragment EXACTLY as received.
     * Returns true if this fragment was consumed by an ELEVEN turn.
     */
    fun onOutputTranscriptionFragment(fragment: String): Boolean {
        if (fragment.isEmpty()) return false
        val chunksToSend: List<ChunkerChunk>
        val streamEpoch: Long
        val stream: ElevenLabsStreamTransport?
        synchronized(stateLock) {
            ensureTurnLatchedLocked()
            if (dropRestOfTurn || currentTurnRoute != VoiceRoute.ELEVEN) {
                return false
            }
            chunksToSend = chunker.appendFragment(fragment)
            if (chunksToSend.isEmpty()) {
                return true
            }
            streamEpoch = epoch
            stream = getOrCreateStreamLocked(streamEpoch)
        }
        if (stream != null) {
            chunksToSend.forEach { chunk ->
                stream.sendChunk(chunk.text, flush = chunk.flush)
            }
        }
        return true
    }

    fun onGenerationComplete() {
        val chunksToSend: List<ChunkerChunk>
        val stream: ElevenLabsStreamTransport?
        synchronized(stateLock) {
            if (!turnActive || dropRestOfTurn || currentTurnRoute != VoiceRoute.ELEVEN) return
            chunksToSend = chunker.onGenerationComplete()
            stream = if (chunksToSend.isNotEmpty()) getOrCreateStreamLocked(epoch) else activeStream
        }
        if (stream != null) {
            chunksToSend.forEach { chunk ->
                stream.sendChunk(chunk.text, flush = true)
            }
        }
    }

    /**
     * Handles Gemini turnComplete.
     * - Returns true if caller should wait for ElevenLabs drain before exiting SPEAKING state.
     * - Never cuts playback; sends any late remainder + "" exactly once.
     */
    fun onTurnComplete(): Boolean {
        val emission: TurnCompleteEmission
        val stream: ElevenLabsStreamTransport?
        val currentEpochSnapshot: Long
        val remainingJitter: ByteArray?
        val waitingForStream: Boolean
        val needsSinkDrainCheck: Boolean
        synchronized(stateLock) {
            if (!turnActive) return false
            if (dropRestOfTurn) {
                finishTurnLocked()
                return false
            }
            if (currentTurnRoute != VoiceRoute.ELEVEN) {
                finishTurnLocked()
                return false
            }
            turnCompleteReceived = true
            emission = chunker.onTurnComplete()
            currentEpochSnapshot = epoch
            val existingStream = activeStream
            stream = if (emission.chunks.isNotEmpty() && existingStream == null) {
                getOrCreateStreamLocked(currentEpochSnapshot)
            } else {
                existingStream
            }
            waitingForStream = stream != null && !elevenStreamFinal
            remainingJitter = if (!waitingForStream) takeRemainingJitterLocked() else null
            needsSinkDrainCheck = !waitingForStream && (elevenAudioWrittenToSinkInTurn || remainingJitter != null)
            if (!waitingForStream && !needsSinkDrainCheck) {
                finishTurnLocked()
            }
        }
        if (stream != null) {
            emission.chunks.forEach { chunk ->
                stream.sendChunk(chunk.text, flush = true)
            }
            if (emission.sendEndOfStream) {
                stream.sendEndOfStreamOnce()
            }
        }
        if (remainingJitter != null && remainingJitter.isNotEmpty()) {
            sink.enqueue(RoutedAudioChunk(currentEpochSnapshot, VoiceRoute.ELEVEN, remainingJitter))
        }
        if (waitingForStream) return true
        if (needsSinkDrainCheck) {
            if (sink.hasPendingAudioToDrain()) {
                return true
            }
            synchronized(stateLock) {
                if (turnActive && epoch == currentEpochSnapshot && elevenStreamFinal) {
                    finishTurnLocked()
                }
            }
        }
        return false
    }

    private fun ensureTurnLatchedLocked() {
        if (turnActive) return
        turnActive = true
        dropRestOfTurn = false
        turnCompleteReceived = false
        elevenStreamFinal = false
        elevenAudioReceivedInTurn = false
        elevenAudioWrittenToSinkInTurn = false
        jitterPrimed = false
        chunker.reset()
        oddByteCarry.reset()
        jitterBuffer.reset()
        fallbackBuffer.clear()

        val canUseEleven = config.enabled &&
            config.voiceId.isNotBlank() &&
            ElevenLabsModelWhitelist.isAllowed(config.modelId) &&
            !fallbackNextTurnToGemini

        if (canUseEleven) {
            currentTurnRoute = VoiceRoute.ELEVEN
            latchedVoiceId = config.voiceId
            latchedModelId = config.modelId
            latchedSettings = config.voiceSettings
        } else {
            currentTurnRoute = VoiceRoute.GEMINI
            latchedVoiceId = ""
            latchedModelId = ElevenLabsModelWhitelist.DEFAULT_MODEL_ID
            latchedSettings = ElevenLabsVoiceSettings()
        }
    }

    private fun getOrCreateStreamLocked(streamEpoch: Long): ElevenLabsStreamTransport? {
        activeStream?.let { existing ->
            if (activeStreamEpoch == streamEpoch) return existing
        }
        if (latchedVoiceId.isBlank() || !ElevenLabsModelWhitelist.isAllowed(latchedModelId)) {
            return null
        }
        val callbacks = object : ElevenLabsTurnWebSocket.Callbacks {
            override fun onAudioChunk(epoch: Long, pcmBytes: ByteArray) {
                handleElevenAudioChunk(epoch, pcmBytes)
            }

            override fun onFinal(epoch: Long) {
                handleElevenFinal(epoch)
            }

            override fun onError(epoch: Long, error: ElevenLabsError, receivedAnyAudio: Boolean) {
                handleElevenError(epoch, error, receivedAnyAudio)
            }
        }
        val created = streamFactory(streamEpoch, latchedVoiceId, latchedModelId, latchedSettings, callbacks)
        activeStream = created
        activeStreamEpoch = streamEpoch
        elevenStreamFinal = false
        return created
    }

    private fun handleElevenAudioChunk(callbackEpoch: Long, rawPcm: ByteArray) {
        val toEnqueue: ByteArray?
        synchronized(stateLock) {
            if (callbackEpoch != epoch || dropRestOfTurn || currentTurnRoute != VoiceRoute.ELEVEN) {
                return
            }
            elevenAudioReceivedInTurn = true
            // Once real ElevenLabs audio arrives, discard buffered Gemini fallback PCM.
            fallbackBuffer.clear()

            val aligned = oddByteCarry.align(rawPcm)
            if (aligned.isEmpty()) return

            if (!jitterPrimed) {
                jitterBuffer.write(aligned)
                if (jitterBuffer.size() >= jitterBufferBytes) {
                    val primedBytes = jitterBuffer.toByteArray()
                    jitterBuffer.reset()
                    jitterPrimed = true
                    elevenAudioWrittenToSinkInTurn = true
                    toEnqueue = primedBytes
                } else {
                    return
                }
            } else {
                elevenAudioWrittenToSinkInTurn = true
                toEnqueue = aligned
            }
        }
        if (toEnqueue != null && toEnqueue.isNotEmpty()) {
            sink.enqueue(RoutedAudioChunk(callbackEpoch, VoiceRoute.ELEVEN, toEnqueue))
        }
    }

    private fun handleElevenFinal(callbackEpoch: Long) {
        val remainder: ByteArray?
        val shouldNotifyDrain: Boolean
        synchronized(stateLock) {
            if (callbackEpoch != epoch) return
            elevenStreamFinal = true
            activeStream = null
            activeStreamEpoch = 0L
            remainder = if (!dropRestOfTurn && currentTurnRoute == VoiceRoute.ELEVEN && jitterBuffer.size() > 0) {
                val bytes = jitterBuffer.toByteArray()
                jitterBuffer.reset()
                jitterPrimed = true
                elevenAudioWrittenToSinkInTurn = true
                bytes
            } else {
                null
            }
            shouldNotifyDrain = turnCompleteReceived
        }
        if (remainder != null && remainder.isNotEmpty()) {
            sink.enqueue(RoutedAudioChunk(callbackEpoch, VoiceRoute.ELEVEN, remainder))
        }
        if (shouldNotifyDrain) {
            onTurnDrainReady(callbackEpoch)
        }
    }

    private fun handleElevenError(callbackEpoch: Long, error: ElevenLabsError, receivedAnyAudioInStream: Boolean) {
        val bufferedFallback: List<ByteArray>
        val activatedFallbackNow: Boolean
        val shouldNotifyTurnEnd: Boolean
        synchronized(stateLock) {
            if (callbackEpoch != epoch || currentTurnRoute != VoiceRoute.ELEVEN) return
            activeStream = null
            activeStreamEpoch = 0L
            elevenStreamFinal = true
            val audioAlreadyPlayed = elevenAudioReceivedInTurn || receivedAnyAudioInStream

            if (config.allowGeminiFallback) {
                activatedFallbackNow = true
                isFallbackBadgeActive = true
                if (!audioAlreadyPlayed) {
                    // Pre-audio failure: switch THIS turn to Gemini and replay bounded buffered PCM.
                    currentTurnRoute = VoiceRoute.GEMINI
                    dropRestOfTurn = false
                    jitterBuffer.reset()
                    oddByteCarry.reset()
                    bufferedFallback = fallbackBuffer.drainAll()
                    shouldNotifyTurnEnd = turnCompleteReceived
                } else {
                    // Mid-speech failure: do NOT replay; drop remainder and switch NEXT turn to Gemini.
                    dropRestOfTurn = true
                    fallbackNextTurnToGemini = true
                    jitterBuffer.reset()
                    oddByteCarry.reset()
                    fallbackBuffer.clear()
                    bufferedFallback = emptyList()
                    shouldNotifyTurnEnd = turnCompleteReceived
                }
            } else {
                // Fallback OFF: keep turn silent (never play Gemini PCM), show banner.
                activatedFallbackNow = false
                dropRestOfTurn = true
                jitterBuffer.reset()
                oddByteCarry.reset()
                fallbackBuffer.clear()
                bufferedFallback = emptyList()
                shouldNotifyTurnEnd = turnCompleteReceived
            }
        }
        onErrorChanged(error)
        if (activatedFallbackNow) {
            onFallbackBadgeChanged(true)
        }
        bufferedFallback.forEach { pcm ->
            sink.enqueue(RoutedAudioChunk(callbackEpoch, VoiceRoute.GEMINI, pcm))
        }
        if (shouldNotifyTurnEnd) {
            onTurnDrainReady(callbackEpoch)
        }
    }

    /**
     * Marks turn finished once the hardware sink has actually drained.
     */
    fun completeTurnIfDrained(expectedEpoch: Long): Boolean {
        val checkSinkDrain: Boolean
        synchronized(stateLock) {
            if (!turnActive || expectedEpoch != epoch) return false
            if (currentTurnRoute == VoiceRoute.ELEVEN && !elevenStreamFinal && !dropRestOfTurn) {
                return false
            }
            if (jitterBuffer.size() > 0) return false
            checkSinkDrain = elevenAudioWrittenToSinkInTurn
        }
        if (checkSinkDrain && sink.hasPendingAudioToDrain()) return false
        return synchronized(stateLock) {
            if (!turnActive || expectedEpoch != epoch) return@synchronized false
            finishTurnLocked()
            true
        }
    }

    private fun takeRemainingJitterLocked(): ByteArray? {
        if (jitterBuffer.size() <= 0 || dropRestOfTurn || currentTurnRoute != VoiceRoute.ELEVEN) {
            return null
        }
        val bytes = jitterBuffer.toByteArray()
        jitterBuffer.reset()
        jitterPrimed = true
        elevenAudioWrittenToSinkInTurn = true
        return bytes
    }

    private fun finishTurnLocked() {
        turnActive = false
        dropRestOfTurn = false
        turnCompleteReceived = false
        elevenStreamFinal = true
        elevenAudioReceivedInTurn = false
        elevenAudioWrittenToSinkInTurn = false
        jitterPrimed = false
        chunker.reset()
        oddByteCarry.reset()
        jitterBuffer.reset()
        fallbackBuffer.clear()
        activeStream = null
        activeStreamEpoch = 0L
    }

    companion object {
        // ~150 ms jitter buffer at 24 kHz 16-bit mono PCM (48,000 bytes/s * 0.15s = 7,200 bytes)
        const val DEFAULT_JITTER_BUFFER_BYTES = 7_200
    }
}
