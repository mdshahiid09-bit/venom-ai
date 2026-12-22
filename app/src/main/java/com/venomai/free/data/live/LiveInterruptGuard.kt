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

    companion object {
        const val DEFAULT_POST_INTERRUPT_WATCHDOG_MS = 4_000L
        private const val MAX_CANCELED_HISTORY = 128
        private const val MAX_QUEUED_DIRECTIVES = 4
    }
}
