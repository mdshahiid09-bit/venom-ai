package com.venomai.free.cursor

/**
 * Pure-JVM configuration & honesty gate for Venom AI Skydive Mode (7/7 locked decisions).
 *
 * Locked decisions preserved verbatim:
 * 1. Ultra-Fast adaptive stream (RAM-safe bitmap recycling for Vivo V2351 3.54 GB RAM)
 * 2. Switchable overlay mode in Venom Lab: ACT / GUIDE / BOTH
 * 3. Wait for full sentence before acting (zero false starts)
 * 4. Quick launch via existing "Hey Venom" wake word + Home button (no extra handle)
 * 5. 3 speed presets: DELIBERATE / BALANCED / FAST (default FAST)
 * 6. Standard 2-Tier Safety: Banking/UPI/PIN/OTP pause + voice confirm for risky verbs + zero frame storage
 * 7. Wake Word "Hey Venom" -> "screen dekho" full Screen Vision + Live Cursor parity
 */
enum class SkydiveVisualMode {
    ACT,
    GUIDE,
    BOTH
}

enum class SkydiveSpeedPreset(
    val glideMinMs: Long,
    val glideMaxMs: Long,
    val tapGestureMs: Long,
    val scrollDragMs: Long,
    val verifyPollMs: Long
) {
    DELIBERATE(glideMinMs = 420L, glideMaxMs = 620L, tapGestureMs = 110L, scrollDragMs = 420L, verifyPollMs = 260L),
    BALANCED(glideMinMs = 260L, glideMaxMs = 400L, tapGestureMs = 85L, scrollDragMs = 310L, verifyPollMs = 200L),
    FAST(glideMinMs = 140L, glideMaxMs = 220L, tapGestureMs = 70L, scrollDragMs = 240L, verifyPollMs = 140L)
}

data class SkydiveModeSettings(
    val enabled: Boolean = true,
    val visualMode: SkydiveVisualMode = SkydiveVisualMode.ACT,
    val speedPreset: SkydiveSpeedPreset = SkydiveSpeedPreset.FAST,
    val waitForFullSentence: Boolean = true,
    val zeroFrameStorage: Boolean = true,
    val wakeWordVisionCursorParity: Boolean = true,
    val pureArrowOnly: Boolean = true,
    val maxSteps: Int = 8,
    val maxRetriesPerStep: Int = 2
)

enum class GestureOutcome {
    COMPLETED,
    CANCELLED,
    TIMEOUT,
    NOT_DISPATCHED
}

data class VerifiedClickEvaluation(
    val ok: Boolean,
    val shouldRunActionClickFallback: Boolean,
    val code: String,
    val message: String
)

/**
 * Hard honesty gate ensuring Venom NEVER claims "maine click kar diya" when a gesture
 * was merely queued, cancelled, timed out, or produced zero real UI change.
 */
object SkydiveVerifiedClickEvaluator {

    fun evaluate(
        gestureOutcome: GestureOutcome,
        uiChangedAfterGesture: Boolean,
        actionClickFallbackSucceeded: Boolean = false,
        uiChangedAfterFallback: Boolean = false,
        alreadyTriedFallback: Boolean = false
    ): VerifiedClickEvaluation {
        if (gestureOutcome == GestureOutcome.COMPLETED && uiChangedAfterGesture) {
            return VerifiedClickEvaluation(
                ok = true,
                shouldRunActionClickFallback = false,
                code = "verified_gesture_click",
                message = "VERIFIED_CLICK_OK: Gesture completed and UI change confirmed."
            )
        }

        if (alreadyTriedFallback) {
            return if (actionClickFallbackSucceeded && uiChangedAfterFallback) {
                VerifiedClickEvaluation(
                    ok = true,
                    shouldRunActionClickFallback = false,
                    code = "verified_action_click_fallback",
                    message = "VERIFIED_CLICK_OK: Fallback ACTION_CLICK succeeded and UI change confirmed."
                )
            } else {
                VerifiedClickEvaluation(
                    ok = false,
                    shouldRunActionClickFallback = false,
                    code = "no_ui_change_verified",
                    message = "VERIFIED_CLICK_FAILED: Do NOT claim you clicked it — no real screen change was verified."
                )
            }
        }

        return when (gestureOutcome) {
            GestureOutcome.CANCELLED -> VerifiedClickEvaluation(
                ok = false,
                shouldRunActionClickFallback = true,
                code = "gesture_cancelled",
                message = "VERIFIED_CLICK_FAILED: Gesture was cancelled by Android; trying ACTION_CLICK fallback."
            )
            GestureOutcome.TIMEOUT -> VerifiedClickEvaluation(
                ok = false,
                shouldRunActionClickFallback = true,
                code = "gesture_timeout",
                message = "VERIFIED_CLICK_FAILED: Gesture callback timed out; trying ACTION_CLICK fallback."
            )
            GestureOutcome.NOT_DISPATCHED -> VerifiedClickEvaluation(
                ok = false,
                shouldRunActionClickFallback = true,
                code = "gesture_not_dispatched",
                message = "VERIFIED_CLICK_FAILED: Gesture was not dispatched; trying ACTION_CLICK fallback."
            )
            GestureOutcome.COMPLETED -> VerifiedClickEvaluation(
                ok = false,
                shouldRunActionClickFallback = true,
                code = "no_ui_change_after_gesture",
                message = "VERIFIED_CLICK_FAILED: Gesture completed without UI change; trying ACTION_CLICK fallback."
            )
        }
    }
}
