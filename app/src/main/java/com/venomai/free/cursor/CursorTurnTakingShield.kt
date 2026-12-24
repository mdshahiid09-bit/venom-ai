package com.venomai.free.cursor

/**
 * Pure-JVM state machine enforcing Strict Turn-Taking Touch Control:
 * - IDLE / FINISHED / PAUSED / STOPPED / FAILED -> DETACHED (100% native user touch everywhere)
 * - ACTIVE cursor task (thinking/gliding/polling) -> SHIELD_BLOCKING (consumes stray taps)
 * - Active AccessibilityService.dispatchGesture() -> SHIELD_GESTURE_PASSTHROUGH
 *   (temporarily sets FLAG_NOT_TOUCHABLE so Android 15 delivers Venom's own gesture to the target app)
 * - Hard 65s safety watchdog guarantees the shield can NEVER leave the user's screen locked.
 */
enum class CursorShieldState {
    DETACHED,
    SHIELD_BLOCKING,
    SHIELD_GESTURE_PASSTHROUGH
}

class CursorTurnTakingShieldController(
    val watchdogTimeoutMs: Long = DEFAULT_WATCHDOG_TIMEOUT_MS
) {
    companion object {
        const val DEFAULT_WATCHDOG_TIMEOUT_MS = 65_000L
    }

    @Volatile
    var state: CursorShieldState = CursorShieldState.DETACHED
        private set

    @Volatile
    var attachedAtMs: Long = 0L
        private set

    @Volatile
    var lastDetachedAtMs: Long = 0L
        private set

    @Volatile
    var attachCount: Int = 0
        private set

    @Volatile
    var detachCount: Int = 0
        private set

    @Synchronized
    fun acquire(nowMs: Long): Boolean {
        val wasDetached = state == CursorShieldState.DETACHED
        state = CursorShieldState.SHIELD_BLOCKING
        if (wasDetached) {
            attachedAtMs = nowMs
            attachCount++
        }
        return wasDetached
    }

    @Synchronized
    fun beginGesturePassThrough(): Boolean {
        if (state == CursorShieldState.DETACHED) return false
        state = CursorShieldState.SHIELD_GESTURE_PASSTHROUGH
        return true
    }

    @Synchronized
    fun endGesturePassThrough(): Boolean {
        if (state == CursorShieldState.DETACHED) return false
        state = CursorShieldState.SHIELD_BLOCKING
        return true
    }

    @Synchronized
    fun release(nowMs: Long): Boolean {
        val wasAttached = state != CursorShieldState.DETACHED
        state = CursorShieldState.DETACHED
        if (wasAttached) {
            lastDetachedAtMs = nowMs
            detachCount++
        }
        return wasAttached
    }

    @Synchronized
    fun isAttached(): Boolean = state != CursorShieldState.DETACHED

    @Synchronized
    fun shouldWatchdogRelease(nowMs: Long): Boolean =
        state != CursorShieldState.DETACHED && (nowMs - attachedAtMs) >= watchdogTimeoutMs

    @Synchronized
    fun reset() {
        state = CursorShieldState.DETACHED
        attachedAtMs = 0L
        lastDetachedAtMs = 0L
        attachCount = 0
        detachCount = 0
    }
}
