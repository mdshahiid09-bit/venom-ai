package com.venomai.free.data.live

/**
 * Pure-JVM state guard enforcing Gemini Live BidiGenerateContent turn/interrupt invariants:
 * - Never sends clientContent(turnComplete = true) while the model is actively generating
 *   (queues directives and flushes cleanly once turnComplete arrives).
 * - Tracks pending toolCall IDs and records toolCallCancellation IDs so stale results
 *   never contaminate a subsequent turn.
 * - Tracks server generationComplete vs turnComplete vs interrupted ordering.
 * - Arms a one-shot post-interrupt freeze watchdog (default 4,000ms) so the client can
 *   detect and recover if the server stays silent after an interruption.
 */
class LiveInterruptGuard(
    private val postInterruptWatchdogTimeoutMs: Long = DEFAULT_POST_INTERRUPT_WATCHDOG_MS
) {
    private val lock = Any()
    private var modelGenerating: Boolean = false
    private var generationCompleteReceived: Boolean = false
    private var awaitingPostInterruptReply: Boolean = false
    private var lastInterruptedAtMs: Long = 0L
    private var watchdogFiredForCurrentInterrupt: Boolean = false
    private var turnGeneration: Long = 0L
    private val pendingToolCallIds = LinkedHashSet<String>()
    private val canceledToolCallIds = LinkedHashSet<String>()
    private val queuedSpokenDirectives = ArrayDeque<String>()

    fun reset() = synchronized(lock) {
        modelGenerating = false
        generationCompleteReceived = false
        awaitingPostInterruptReply = false
        lastInterruptedAtMs = 0L
        watchdogFiredForCurrentInterrupt = false
        turnGeneration = 0L
        pendingToolCallIds.clear()
        canceledToolCallIds.clear()
        queuedSpokenDirectives.clear()
        lastStopAckAtMs = 0L
        recentInterruptUntilMs = 0L
        userUtteranceBuffer.setLength(0)
        lastTranscriptChunkAtMs = 0L
    }

    fun currentTurnGeneration(): Long = synchronized(lock) { turnGeneration }

    fun isModelGenerating(): Boolean = synchronized(lock) { modelGenerating }

    fun isAwaitingPostInterruptReply(): Boolean = synchronized(lock) { awaitingPostInterruptReply }

    fun onModelOutputStarted() = synchronized(lock) {
        modelGenerating = true
        generationCompleteReceived = false
        awaitingPostInterruptReply = false
        watchdogFiredForCurrentInterrupt = false
    }

    fun onGenerationComplete() = synchronized(lock) {
        generationCompleteReceived = true
        modelGenerating = false
    }

    fun onToolCallsReceived(ids: Collection<String>) = synchronized(lock) {
        ids.forEach { raw ->
            val id = raw.trim()
            if (id.isNotEmpty() && id !in canceledToolCallIds) {
                pendingToolCallIds.add(id)
            }
        }
    }

    /**
     * Records server-sent toolCallCancellation IDs and returns the sanitized distinct list.
     */
    fun onToolCallCancellation(ids: Collection<String>): List<String> = synchronized(lock) {
        val cleaned = ids.map { it.trim() }.filter { it.isNotEmpty() }.distinct()
        cleaned.forEach { id ->
            pendingToolCallIds.remove(id)
            canceledToolCallIds.add(id)
        }
        // Keep canceled set bounded for long sessions.
        while (canceledToolCallIds.size > MAX_CANCELED_HISTORY) {
            val first = canceledToolCallIds.firstOrNull() ?: break
            canceledToolCallIds.remove(first)
        }
        cleaned
    }

    fun isToolCallCanceled(callId: String): Boolean = synchronized(lock) {
        callId.trim() in canceledToolCallIds
    }

    /**
     * Handles server `interrupted: true` or local confirmed barge-in.
     * Returns any pending tool-call IDs that should be treated as canceled.
     */
    fun onInterrupted(nowMs: Long): List<String> = synchronized(lock) {
        turnGeneration++
        modelGenerating = false
        generationCompleteReceived = false
        awaitingPostInterruptReply = true
        lastInterruptedAtMs = nowMs
        recentInterruptUntilMs = nowMs + INTERRUPT_WINDOW_MS
        userUtteranceBuffer.setLength(0)
        watchdogFiredForCurrentInterrupt = false
        val canceled = pendingToolCallIds.toList()
        canceled.forEach { id ->
            canceledToolCallIds.add(id)
        }
        pendingToolCallIds.clear()
        while (canceledToolCallIds.size > MAX_CANCELED_HISTORY) {
            val first = canceledToolCallIds.firstOrNull() ?: break
            canceledToolCallIds.remove(first)
        }
        canceled
    }

    /**
     * Marks turnComplete and returns any spoken directives queued while the model was speaking.
     */
    fun onTurnComplete(): List<String> = synchronized(lock) {
        turnGeneration++
        modelGenerating = false
        generationCompleteReceived = false
        awaitingPostInterruptReply = false
        watchdogFiredForCurrentInterrupt = false
        val drained = if (queuedSpokenDirectives.isNotEmpty()) {
            queuedSpokenDirectives.toList().also { queuedSpokenDirectives.clear() }
        } else {
            emptyList()
        }
        drained
    }

    /**
     * Queues a spoken directive if the model is actively generating (preventing accidental
     * self-interruption from mid-turn clientContent with turnComplete=true).
     * Returns true if queued, false if safe to send immediately.
     */
    fun queueSpokenDirectiveIfGenerating(directiveText: String): Boolean = synchronized(lock) {
        if (!modelGenerating) return false
        val clean = directiveText.trim()
        if (clean.isEmpty()) return false
        if (queuedSpokenDirectives.size >= MAX_QUEUED_DIRECTIVES) {
            queuedSpokenDirectives.removeFirst()
        }
        queuedSpokenDirectives.addLast(clean)
        true
    }

    /**
     * One-shot check: returns true EXACTLY ONCE if the server has stayed silent for at least
     * [postInterruptWatchdogTimeoutMs] after an interruption.
     */
    fun checkPostInterruptWatchdog(nowMs: Long): Boolean = synchronized(lock) {
        if (!awaitingPostInterruptReply || watchdogFiredForCurrentInterrupt) return false
        if (lastInterruptedAtMs <= 0L) return false
        if (nowMs - lastInterruptedAtMs >= postInterruptWatchdogTimeoutMs) {
            watchdogFiredForCurrentInterrupt = true
            return true
        }
        false
    }

    private var lastStopAckAtMs: Long = 0L
    private var recentInterruptUntilMs: Long = 0L
    private val userUtteranceBuffer = StringBuilder()
    private var lastTranscriptChunkAtMs: Long = 0L

    /**
     * Returns true at most once per cooldown window so interim transcription chunks
     * for the same 'ruko' / 'stop' utterance never send duplicate turn directives.
     */
    fun isWithinRecentInterruptWindow(nowMs: Long): Boolean = synchronized(lock) {
        awaitingPostInterruptReply || nowMs <= recentInterruptUntilMs
    }

    /**
     * Accumulates streaming inputTranscription chunks (e.g. 'Ru' + 'ko' -> 'Ruko')
     * within a 2.5s window and returns the combined trimmed transcript.
     */
    fun appendInputTranscriptChunk(chunk: String, nowMs: Long): String = synchronized(lock) {
        if (nowMs - lastTranscriptChunkAtMs > 2_500L) {
            userUtteranceBuffer.setLength(0)
        }
        lastTranscriptChunkAtMs = nowMs
        if (userUtteranceBuffer.length + chunk.length <= 200) {
            userUtteranceBuffer.append(chunk)
        }
        userUtteranceBuffer.toString().trim()
    }

    fun claimStopAckTurn(nowMs: Long, cooldownMs: Long = 1_800L): Boolean = synchronized(lock) {
        if (nowMs - lastStopAckAtMs < cooldownMs) return false
        lastStopAckAtMs = nowMs
        awaitingPostInterruptReply = false
        recentInterruptUntilMs = 0L
        modelGenerating = false
        watchdogFiredForCurrentInterrupt = true
        userUtteranceBuffer.setLength(0)
        true
    }

    companion object {
        const val DEFAULT_POST_INTERRUPT_WATCHDOG_MS = 4_000L
        const val INTERRUPT_WINDOW_MS = 5_000L
        private const val MAX_CANCELED_HISTORY = 128
        private const val MAX_QUEUED_DIRECTIVES = 4

        private val STOP_TOKENS = setOf(
            "stop", "wait", "hold", "pause", "quiet", "enough",
            "ruko", "ruk", "rukja", "rukiye", "bas", "thamo", "abhi", "jao", "ja",
            "are", "arey", "arre", "oye", "yaar", "bhai", "sun", "suno", "ek", "second", "min", "minute", "please", "plz",
            "रुको", "रुक", "जाओ", "जा", "अभी", "बस", "चुप", "सुनो", "अरे", "एक", "मिनट", "सेकंड", "थामो"
        )
        private val CORE_STOP_WORDS = setOf(
            "stop", "wait", "pause", "ruko", "ruk", "rukja", "rukiye", "bas", "thamo", "quiet",
            "रुको", "रुक", "बस", "चुप", "थामो"
        )

        /**
         * Detects a standalone stop/wait interruption (English, Hinglish, or Devanagari)
         * with NO new question or command attached.
         */
        fun isStandaloneStopUtterance(rawTranscript: String): Boolean {
            val cleaned = rawTranscript
                .lowercase()
                .replace(Regex("""[.,!?;:'"\-–—]+"""), " ")
                .trim()
            if (cleaned.isEmpty()) return false
            val tokens = cleaned.split(Regex("""\s+""")).filter { it.isNotEmpty() }
            if (tokens.isEmpty() || tokens.size > 5) return false
            val hasCoreStop = tokens.any { it in CORE_STOP_WORDS }
            if (!hasCoreStop) return false
            return tokens.all { it in STOP_TOKENS }
        }
    }
}
