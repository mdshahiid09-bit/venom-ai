package com.venomai.free.data.live

import java.util.concurrent.ConcurrentLinkedQueue
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Universal Busy-Speech Queue for proactive announcements (GitHub alerts, Battery triggers, etc.).
 * Ensures background alerts never cut off Venom or the user mid-sentence.
 */
object BusySpeechQueue {
    private val queue = ConcurrentLinkedQueue<String>()
    private val isDraining = AtomicBoolean(false)
    private val recentDispatched = java.util.concurrent.ConcurrentHashMap<String, Long>()
    const val DEDUP_WINDOW_MS = 6_000L

    const val QUIET_WINDOW_MS = 850L
    const val POLL_INTERVAL_MS = 250L
    const val MAX_WAIT_PER_ITEM_MS = 25_000L

    fun enqueue(
        prompt: String,
        scope: CoroutineScope,
        isBusy: () -> Boolean,
        dispatch: (String) -> Unit
    ) {
        val clean = prompt.trim()
        if (clean.isEmpty()) return
        val normKey = clean.lowercase().replace(Regex("\\s+"), " ")
        val nowMs = System.currentTimeMillis()
        val prevMs = recentDispatched[normKey]
        if (prevMs != null && nowMs - prevMs < DEDUP_WINDOW_MS) return
        if (queue.any { it.lowercase().replace(Regex("\\s+"), " ") == normKey }) return
        queue.add(clean)
        if (!isDraining.compareAndSet(false, true)) return

        scope.launch {
            try {
                while (true) {
                    val next = queue.poll() ?: break
                    val startMs = System.currentTimeMillis()
                    var quietMs = 0L
                    while (System.currentTimeMillis() - startMs < MAX_WAIT_PER_ITEM_MS) {
                        if (isBusy()) {
                            quietMs = 0L
                        } else {
                            quietMs += POLL_INTERVAL_MS
                            if (quietMs >= QUIET_WINDOW_MS) break
                        }
                        delay(POLL_INTERVAL_MS)
                    }
                    recentDispatched[next.lowercase().replace(Regex("\\s+"), " ")] = System.currentTimeMillis()
                    dispatch(next)
                    // Small spacing between chained proactive announcements
                    if (queue.isNotEmpty()) delay(1_200L)
                }
            } finally {
                isDraining.set(false)
                // Re-trigger if an item arrived right before finally
                if (queue.isNotEmpty()) {
                    val pending = queue.poll()
                    if (pending != null) enqueue(pending, scope, isBusy, dispatch)
                }
            }
        }
    }

    fun pendingCount(): Int = queue.size

    fun clearForTest() {
        queue.clear()
        recentDispatched.clear()
        isDraining.set(false)
    }
}
