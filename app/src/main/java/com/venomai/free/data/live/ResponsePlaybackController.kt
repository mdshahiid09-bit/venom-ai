package com.venomai.free.data.live

import java.util.zip.CRC32

enum class ResponsePlaybackState {
    IDLE,
    ACTIVE,
    PLAYING,
    COMPLETED,
    CANCELLED
}

enum class PlaybackDispatchResult {
    PLAYED,
    REJECTED_STALE_SESSION,
    REJECTED_RESPONSE_ALREADY_FINALIZED,
    REJECTED_DUPLICATE_CHUNK,
    REJECTED_EMPTY_AUDIO,
    REJECTED_AUDIO_ENGINE_BUSY_OR_DROPPED
}

/**
 * Centralized, thread-safe, exactly-once AI response audio playback controller.
 *
 * Guarantees:
 * - Every AI response is tracked by (sessionId, responseId) across its full lifecycle.
 * - Completed or cancelled responses can never accept late chunks or automatically replay.
 * - Duplicate chunk callbacks for the same response are safely rejected.
 * - Separate genuine responses (even with identical content) receive distinct responseIds and play normally.
 * - Stale callbacks from previous/disconnected sessions are strictly ignored.
 * - Completion callback fires at most once per responseId.
 */
class ResponsePlaybackController(
    private val enqueueToAudioEngine: (ByteArray) -> Boolean,
    private val flushAudioEngine: () -> Unit,
    private val clearBargeInGate: () -> Unit,
    private val onDiagnosticLog: (String) -> Unit = {}
) {
    private val lock = Any()

    private var activeSessionId: Long = 0L
    private var activeResponseId: String? = null
    private var activeState: ResponsePlaybackState = ResponsePlaybackState.IDLE
    private var activeChunksPlayed: Int = 0
    private var lastChunkIndex: Int = -1
    private var lastChunkSignature: Long = 0L
    private var pendingLocalInterruptCancel: Boolean = false
    private var cancelledResponseIdAtLocalInterrupt: String? = null

    // Bounded FIFO set of finalized (COMPLETED or CANCELLED) responseIds
    private val finalizedResponses = LinkedHashSet<String>()
    private val completionCallbackFired = LinkedHashSet<String>()

    fun beginSession(sessionId: Long) = synchronized(lock) {
        if (sessionId <= 0L) return@synchronized
        if (activeSessionId != sessionId) {
            flushAudioEngine()
            clearBargeInGate()
            activeResponseId?.let { recordFinalized(it) }
            activeSessionId = sessionId
            activeResponseId = null
            activeState = ResponsePlaybackState.IDLE
            activeChunksPlayed = 0
            lastChunkIndex = -1
            lastChunkSignature = 0L
            pendingLocalInterruptCancel = false
            cancelledResponseIdAtLocalInterrupt = null
            onDiagnosticLog("Playback session started (session=$sessionId)")
        }
    }

    fun endSession(sessionId: Long? = null) = synchronized(lock) {
        if (sessionId != null && sessionId != activeSessionId) return@synchronized
        activeResponseId?.let { recordFinalized(it) }
        flushAudioEngine()
        clearBargeInGate()
        val prev = activeSessionId
        activeSessionId = 0L
        activeResponseId = null
        activeState = ResponsePlaybackState.IDLE
        activeChunksPlayed = 0
        lastChunkIndex = -1
        lastChunkSignature = 0L
        if (prev != 0L) {
            onDiagnosticLog("Playback session ended (session=$prev)")
        }
    }

    fun enqueueAudioChunk(
        sessionId: Long,
        responseId: String,
        chunkIndex: Int,
        pcmBytes: ByteArray
    ): PlaybackDispatchResult = synchronized(lock) {
        if (pcmBytes.size < 2) {
            return PlaybackDispatchResult.REJECTED_EMPTY_AUDIO
        }
        if (sessionId <= 0L || sessionId != activeSessionId) {
            onDiagnosticLog("Rejected stale audio chunk (session=$sessionId, active=$activeSessionId)")
            return PlaybackDispatchResult.REJECTED_STALE_SESSION
        }
        if (responseId.isBlank() || finalizedResponses.contains(responseId)) {
            onDiagnosticLog("Rejected duplicate/late audio for finalized response=$responseId")
            return PlaybackDispatchResult.REJECTED_RESPONSE_ALREADY_FINALIZED
        }

        if (pendingLocalInterruptCancel && responseId == cancelledResponseIdAtLocalInterrupt) {
            onDiagnosticLog("Dropped late chunk from locally interrupted response=$responseId")
            return PlaybackDispatchResult.REJECTED_RESPONSE_ALREADY_FINALIZED
        }
        if (pendingLocalInterruptCancel && responseId != cancelledResponseIdAtLocalInterrupt) {
            // Fresh response arrived after local interrupt — clear drop guard and play normally
            pendingLocalInterruptCancel = false
            cancelledResponseIdAtLocalInterrupt = null
        }

        // New genuine response arriving while an older response was still open -> finalize the older one cleanly
        val prevId = activeResponseId
        if (prevId != null && prevId != responseId) {
            recordFinalized(prevId)
            onDiagnosticLog("Transitioned playback $prevId -> $responseId")
            activeResponseId = null
            activeChunksPlayed = 0
            lastChunkIndex = -1
            lastChunkSignature = 0L
        }

        if (activeResponseId == null) {
            // Brand-new genuine response: release any residual barge-in drop hold so its audio plays immediately
            clearBargeInGate()
            activeResponseId = responseId
            activeState = ResponsePlaybackState.ACTIVE
            activeChunksPlayed = 0
            lastChunkIndex = -1
            lastChunkSignature = 0L
            onDiagnosticLog("Response playback started (id=$responseId)")
        }

        // Reject duplicate chunkIndex or identical back-to-back chunk callback within the same response
        val sig = computeChunkSignature(pcmBytes)
        if (chunkIndex >= 0 && chunkIndex <= lastChunkIndex) {
            onDiagnosticLog("Rejected out-of-order/duplicate chunkIndex=$chunkIndex (id=$responseId)")
            return PlaybackDispatchResult.REJECTED_DUPLICATE_CHUNK
        }
        // Reject duplicate non-silent audio frame while allowing consecutive genuine silence/pause frames
        val isNonSilent = pcmBytes.any { it.toInt() != 0 }
        if (activeChunksPlayed > 0 && isNonSilent && sig == lastChunkSignature && pcmBytes.size >= 64) {
            onDiagnosticLog("Rejected identical duplicate audio frame (id=$responseId, idx=$chunkIndex)")
            return PlaybackDispatchResult.REJECTED_DUPLICATE_CHUNK
        }

        val accepted = enqueueToAudioEngine(pcmBytes)
        if (!accepted) {
            return PlaybackDispatchResult.REJECTED_AUDIO_ENGINE_BUSY_OR_DROPPED
        }

        activeState = ResponsePlaybackState.PLAYING
        activeChunksPlayed++
        if (chunkIndex >= 0) lastChunkIndex = chunkIndex
        lastChunkSignature = sig
        return PlaybackDispatchResult.PLAYED
    }

    fun markResponseCompleted(
        sessionId: Long,
        responseId: String?,
        onCompletedOnce: () -> Unit = {}
    ): Boolean = synchronized(lock) {
        if (sessionId <= 0L || sessionId != activeSessionId) return false
        val targetId = responseId ?: activeResponseId
        clearBargeInGate()

        if (targetId == null) {
            activeState = ResponsePlaybackState.IDLE
            return false
        }

        if (completionCallbackFired.contains(targetId)) {
            return false
        }

        recordFinalized(targetId)
        recordCompletionCallbackFired(targetId)

        if (activeResponseId == targetId) {
            val played = activeChunksPlayed
            activeState = ResponsePlaybackState.COMPLETED
            activeResponseId = null
            activeChunksPlayed = 0
            lastChunkIndex = -1
            lastChunkSignature = 0L
            onDiagnosticLog("Response playback completed (id=$targetId, chunks=$played)")
        }
        onCompletedOnce()
        return true
    }

    fun cancelActiveResponse(
        sessionId: Long,
        responseId: String? = null,
        reason: String = "interrupted"
    ): Boolean = synchronized(lock) {
        if (sessionId <= 0L || sessionId != activeSessionId) return false
        val targetId = responseId ?: activeResponseId
        flushAudioEngine()

        if (targetId != null) {
            recordFinalized(targetId)
            pendingLocalInterruptCancel = true
            cancelledResponseIdAtLocalInterrupt = targetId
            if (activeResponseId == targetId) {
                activeState = ResponsePlaybackState.CANCELLED
                activeResponseId = null
                activeChunksPlayed = 0
                lastChunkIndex = -1
                lastChunkSignature = 0L
                onDiagnosticLog("Response playback cancelled (id=$targetId, reason=$reason)")
                return true
            }
        } else {
            pendingLocalInterruptCancel = true
            cancelledResponseIdAtLocalInterrupt = null
            activeState = ResponsePlaybackState.CANCELLED
            onDiagnosticLog("Response playback cancelled before first chunk (reason=$reason)")
            return true
        }
        return false
    }

    fun currentState(): ResponsePlaybackState = synchronized(lock) { activeState }
    fun currentResponseId(): String? = synchronized(lock) { activeResponseId }
    fun currentSessionId(): Long = synchronized(lock) { activeSessionId }

    private fun recordFinalized(responseId: String) {
        finalizedResponses.add(responseId)
        while (finalizedResponses.size > MAX_TRACKED_RESPONSES) {
            val first = finalizedResponses.iterator().next()
            finalizedResponses.remove(first)
        }
    }

    private fun recordCompletionCallbackFired(responseId: String) {
        completionCallbackFired.add(responseId)
        while (completionCallbackFired.size > MAX_TRACKED_RESPONSES) {
            val first = completionCallbackFired.iterator().next()
            completionCallbackFired.remove(first)
        }
    }

    private fun computeChunkSignature(bytes: ByteArray): Long {
        val crc = CRC32()
        crc.update(bytes)
        return (crc.value shl 16) xor bytes.size.toLong()
    }

    companion object {
        private const val MAX_TRACKED_RESPONSES = 64
    }
}
