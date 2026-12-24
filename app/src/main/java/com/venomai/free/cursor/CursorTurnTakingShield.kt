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

/**
 * Pure-JVM verified click result enforcing the Hard Honesty Gate:
 * ok=true ONLY when execution succeeded (onCompleted OR ACTION_CLICK==true)
 * AND a real UI change was observed. NEVER fakes success!
 */
data class CursorClickVerificationResult(
    val ok: Boolean,
    val errorCode: String,
    val gestureOutcome: CursorGestureOutcome,
    val actionClickFallbackUsed: Boolean,
    val uiChanged: Boolean,
    val message: String
)

object CursorRealClickExecutor {

    const val VERIFIED_CLICK_FAILED_PREFIX =
        "VERIFIED_CLICK_FAILED: Do NOT claim you clicked it — report the exact reason honestly."

    suspend fun executeVerifiedClick(
        targetLabel: String,
        x: Float,
        y: Float,
        enableShieldPassThrough: suspend () -> Unit,
        restoreShield: () -> Unit,
        dispatchGestureAwait: suspend () -> CursorGestureOutcome,
        performActionClickFallback: () -> Boolean,
        checkUiChanged: suspend (waitMs: Long) -> Boolean,
        onDiagnosticLog: (CursorClickVerificationResult) -> Unit = {}
    ): CursorClickVerificationResult {
        var gestureOutcome = CursorGestureOutcome.FAILED_START
        enableShieldPassThrough()
        try {
            gestureOutcome = dispatchGestureAwait()
        } finally {
            restoreShield()
        }

        // Fast verification window after gesture callback
        var uiChanged = if (gestureOutcome == CursorGestureOutcome.COMPLETED) {
            checkUiChanged(280L)
        } else {
            false
        }

        var fallbackUsed = false
        var fallbackOk = false
        if (gestureOutcome != CursorGestureOutcome.COMPLETED || !uiChanged) {
            fallbackUsed = true
            fallbackOk = performActionClickFallback()
            if (fallbackOk) {
                uiChanged = checkUiChanged(450L)
            }
        }

        val executionSucceeded = gestureOutcome == CursorGestureOutcome.COMPLETED || fallbackOk
        val result = if (executionSucceeded && uiChanged) {
            CursorClickVerificationResult(
                ok = true,
                errorCode = "",
                gestureOutcome = gestureOutcome,
                actionClickFallbackUsed = fallbackUsed,
                uiChanged = true,
                message = "Verified click on '$targetLabel' at (${x.toInt()}, ${y.toInt()}) [fallback=$fallbackUsed]."
            )
        } else {
            val code = when {
                gestureOutcome == CursorGestureOutcome.CANCELLED && !fallbackOk -> "gesture_cancelled"
                gestureOutcome == CursorGestureOutcome.TIMEOUT && !fallbackOk -> "gesture_timeout"
                gestureOutcome == CursorGestureOutcome.FAILED_START && !fallbackOk -> "shield_intercepted"
                !executionSucceeded -> "target_not_clickable"
                else -> "no_ui_change_verified"
            }
            CursorClickVerificationResult(
                ok = false,
                errorCode = code,
                gestureOutcome = gestureOutcome,
                actionClickFallbackUsed = fallbackUsed,
                uiChanged = uiChanged,
                message = "$VERIFIED_CLICK_FAILED_PREFIX Target='$targetLabel' xy=(${x.toInt()}, ${y.toInt()}) code=$code gesture=$gestureOutcome fallback=$fallbackUsed uiChanged=$uiChanged"
            )
        }
        onDiagnosticLog(result)
        return result
    }
}
