package com.venomai.free.cursor

import kotlin.math.ceil

/**
 * Pure-JVM Smart Yield (3s) & self-gesture outside-touch suppression controller.
 * Ensures genuine user finger touches ALWAYS win 100% priority over Venom automation,
 * while preventing Venom's own Accessibility dispatchGesture() calls from triggering yield.
 */
class CursorSmartYieldController(
    val yieldDurationMs: Long = SMART_YIELD_DURATION_MS,
    val selfGestureBufferMs: Long = SELF_GESTURE_BUFFER_MS
) {
    companion object {
        const val SMART_YIELD_DURATION_MS = 3_000L
        const val SELF_GESTURE_BUFFER_MS = 180L
        const val MAX_HISTORY_LINES = 5
    }

    @Volatile
    private var ignoreOutsideTouchUntilMs: Long = 0L

    @Volatile
    private var yieldUntilMs: Long = 0L

    @Volatile
    private var needsReobserve: Boolean = false

    @Synchronized
    fun recordSelfGestureDispatch(nowMs: Long, gestureDurationMs: Long) {
        val safeDur = gestureDurationMs.coerceAtLeast(0L)
        val until = nowMs + safeDur + selfGestureBufferMs
        if (until > ignoreOutsideTouchUntilMs) {
            ignoreOutsideTouchUntilMs = until
        }
    }

    /**
     * Handles a `MotionEvent.ACTION_OUTSIDE` observation.
     * Returns `true` ONLY when it is a genuine user touch (starts/extends 3s Smart Yield).
     * Returns `false` when suppressed as Venom's own self-gesture.
     */
    @Synchronized
    fun onOutsideTouchEvent(nowMs: Long): Boolean {
        if (nowMs <= ignoreOutsideTouchUntilMs) {
            return false
        }
        yieldUntilMs = nowMs + yieldDurationMs
        needsReobserve = true
        return true
    }

    @Synchronized
    fun isYielding(nowMs: Long): Boolean = nowMs < yieldUntilMs

    @Synchronized
    fun remainingYieldMs(nowMs: Long): Long = (yieldUntilMs - nowMs).coerceAtLeast(0L)

    @Synchronized
    fun remainingYieldSeconds(nowMs: Long): Int {
        val rem = remainingYieldMs(nowMs)
        if (rem <= 0L) return 0
        return ceil(rem / 1000.0).toInt().coerceAtLeast(1)
    }

    /**
     * Must be consumed after yield expires so the coordinator re-observes the current UI tree
     * before dispatching the next step (never reuses stale coordinates).
     */
    @Synchronized
    fun consumeNeedsReobserve(): Boolean {
        val flag = needsReobserve
        needsReobserve = false
        return flag
    }

    @Synchronized
    fun isSuppressed(nowMs: Long): Boolean = nowMs <= ignoreOutsideTouchUntilMs

    @Synchronized
    fun reset() {
        ignoreOutsideTouchUntilMs = 0L
        yieldUntilMs = 0L
        needsReobserve = false
    }
}
