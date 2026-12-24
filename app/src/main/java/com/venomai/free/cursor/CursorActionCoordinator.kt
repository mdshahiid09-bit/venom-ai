package com.venomai.free.cursor

import android.content.Context
import com.venomai.free.automation.ScreenVisionPrivacyGuard
import com.venomai.free.automation.TaskErrorRecoveryModule
import com.venomai.free.automation.VerifiedOutcomeType
import com.venomai.free.data.tools.VenomAccessibilityService

/**
 * Pure-JVM deterministic multi-step cursor execution runner:
 * Observe -> Locate (UI-Tree first, Vision fallback) -> Security Check -> Animate -> Dispatch -> Verify.
 * Strictly enforces MAX_STEPS = 8, MAX_RETRIES_PER_STEP = 2, emergency pause, sensitive-screen
 * warning/pause (without hiding cursor), and mandatory confirmation on risky actions.
 */
object CursorStepRunner {

    suspend fun runPlan(
        steps: List<CursorActionStep>,
        settings: CursorSettings,
        isPaidPlan: Boolean,
        isAdmin: Boolean,
        isEmergencyCancelled: () -> Boolean,
        detectSensitiveReason: (CursorActionStep) -> String? = { step ->
            if (step.isSensitiveScreen || step.isSecureWindow) {
                step.sensitiveReason.ifBlank {
                    CursorPathPlanner.detectSensitiveScreenReason(null, null, step.isSecureWindow) ?: "Protected screen"
                }
            } else null
        },
        onWarning: (String) -> Unit = {},
        onPaused: (String) -> Unit = {},
        onAnimateStep: suspend (CursorActionStep) -> Boolean = { true },
        onExecuteStep: suspend (CursorActionStep) -> VerifiedOutcomeType
    ): CursorTaskResult {
        if (!CursorPathPlanner.canAccessCursor(isPaidPlan, isAdmin)) {
            return CursorTaskResult(
                status = CursorTaskStatus.DISABLED_OR_LOCKED,
                stepsExecuted = 0,
                retriesUsed = 0,
                message = "Live Visual AI Cursor requires PRO/MAX or Master Admin."
            )
        }
        if (!settings.masterEnabled) {
            return CursorTaskResult(
                status = CursorTaskStatus.DISABLED_OR_LOCKED,
                stepsExecuted = 0,
                retriesUsed = 0,
                message = "Live Visual AI Cursor is turned OFF in Venom Lab."
            )
        }
        if (steps.isEmpty()) {
            return CursorTaskResult(
                status = CursorTaskStatus.COMPLETED,
                stepsExecuted = 0,
                retriesUsed = 0,
                message = "No cursor actions requested."
            )
        }

        val cappedSteps = steps.take(CursorPathPlanner.MAX_STEPS)
        val warnings = mutableListOf<String>()
        val hitStepCap = steps.size > CursorPathPlanner.MAX_STEPS
        if (hitStepCap) {
            warnings += "Step cap enforced: running max ${CursorPathPlanner.MAX_STEPS} steps."
        }

        var executed = 0
        var totalRetries = 0

        for (step in cappedSteps) {
            if (isEmergencyCancelled()) {
                onPaused("Paused")
                return CursorTaskResult(
                    status = CursorTaskStatus.PAUSED_EMERGENCY,
                    stepsExecuted = executed,
                    retriesUsed = totalRetries,
                    message = "Paused immediately by emergency stop.",
                    warnings = warnings
                )
            }

            // Sensitive / Banking / UPI / PIN / OTP / FLAG_SECURE gate (pause + warn, keep cursor visible)
            val sensitive = detectSensitiveReason(step)
            if (!sensitive.isNullOrBlank()) {
                onWarning(sensitive)
                warnings += "Paused on sensitive screen: $sensitive"
                return CursorTaskResult(
                    status = CursorTaskStatus.PAUSED_SENSITIVE,
                    stepsExecuted = executed,
                    retriesUsed = totalRetries,
                    message = "Paused for safety on $sensitive.",
                    warnings = warnings
                )
            }

            // Mandatory confirmation before Send / Pay / Delete / Uninstall / Settings reset
            if (CursorPathPlanner.isRiskyAction(step.label, step.targetText) && !step.explicitlyConfirmed) {
                onPaused("Confirm required")
                return CursorTaskResult(
                    status = CursorTaskStatus.AWAITING_CONFIRMATION,
                    stepsExecuted = executed,
                    retriesUsed = totalRetries,
                    message = "Confirmation required before '${step.label.ifBlank { step.targetText }}'.",
                    warnings = warnings
                )
            }

            var attempt = 0
            var stepSucceeded = false
            while (true) {
                if (isEmergencyCancelled()) {
                    onPaused("Paused")
                    return CursorTaskResult(
                        status = CursorTaskStatus.PAUSED_EMERGENCY,
                        stepsExecuted = executed,
                        retriesUsed = totalRetries,
                        message = "Paused immediately during cursor movement.",
                        warnings = warnings
                    )
                }
                val animOk = onAnimateStep(step)
                if (!animOk && isEmergencyCancelled()) {
                    onPaused("Paused")
                    return CursorTaskResult(
                        status = CursorTaskStatus.PAUSED_EMERGENCY,
                        stepsExecuted = executed,
                        retriesUsed = totalRetries,
                        message = "Paused during glide animation.",
                        warnings = warnings
                    )
                }
                val outcome = onExecuteStep(step)
                if (outcome == VerifiedOutcomeType.VERIFIED_SUCCESS) {
                    stepSucceeded = true
                    executed++
                    break
                }
                if (attempt >= CursorPathPlanner.MAX_RETRIES_PER_STEP || !TaskErrorRecoveryModule.shouldRetry(attempt, outcome)) {
                    warnings += "Step '${step.label}' stopped after $attempt retry(s): $outcome"
                    return CursorTaskResult(
                        status = CursorTaskStatus.FAILED,
                        stepsExecuted = executed,
                        retriesUsed = totalRetries,
                        message = "Step '${step.label}' failed ($outcome).",
                        warnings = warnings
                    )
                }
                attempt++
                totalRetries++
            }
            if (!stepSucceeded) break
        }

        return CursorTaskResult(
            status = if (hitStepCap) CursorTaskStatus.CAP_REACHED else CursorTaskStatus.COMPLETED,
            stepsExecuted = executed,
            retriesUsed = totalRetries,
            message = if (hitStepCap) {
                "Completed first ${CursorPathPlanner.MAX_STEPS} steps (safety cap reached)."
            } else {
                "Completed $executed cursor step(s)."
            },
            warnings = warnings
        )
    }
}

/**
 * Android coordinator wiring [CursorStepRunner] to [LiveCursorOverlayController],
 * [ScreenVisionPrivacyGuard], and existing [VenomAccessibilityService] actions.
 */
object CursorActionCoordinator {

    suspend fun executePlan(
        context: Context,
        steps: List<CursorActionStep>,
        isPaidPlan: Boolean,
        isAdmin: Boolean
    ): CursorTaskResult {
        val appCtx = context.applicationContext
        val settings = CursorSettingsStore.init(appCtx)
        LiveCursorOverlayController.clearEmergencyPause()

        val result = CursorStepRunner.runPlan(
            steps = steps,
            settings = settings,
            isPaidPlan = isPaidPlan,
            isAdmin = isAdmin,
            isEmergencyCancelled = {
                LiveCursorOverlayController.isEmergencyPaused() || ScreenVisionPrivacyGuard.userManualOffLock
            },
            detectSensitiveReason = { step ->
                val active = ScreenVisionPrivacyGuard.pausedSensitiveApp
                CursorPathPlanner.detectSensitiveScreenReason(
                    activeAppInfo = active,
                    screenTextSample = "${step.label} ${step.targetText}",
                    isSecureWindow = step.isSecureWindow
                ) ?: if (step.isSensitiveScreen) step.sensitiveReason.ifBlank { "Protected screen" } else null
            },
            onWarning = { reason ->
                LiveCursorOverlayController.showSensitiveWarning(appCtx, reason)
            },
            onPaused = { msg ->
                LiveCursorOverlayController.pauseFromEmergencyStop(msg)
            },
            onAnimateStep = { step ->
                val target = step.targetPoint
                if (target != null) {
                    val state = when (step.actionType) {
                        CursorActionType.SCROLL_DOWN, CursorActionType.SCROLL_UP -> CursorState.SCROLLING
                        CursorActionType.OBSERVE, CursorActionType.WAIT -> CursorState.THINKING
                        else -> CursorState.MOVING
                    }
                    LiveCursorOverlayController.animateGlideTo(
                        context = appCtx,
                        target = target,
                        stateLabel = state,
                        statusText = state.pillLabel,
                        playRippleAtEnd = step.actionType == CursorActionType.TAP
                    )
                } else {
                    LiveCursorOverlayController.setStatus(appCtx, CursorState.THINKING, "Thinking")
                    true
                }
            },
            onExecuteStep = { step ->
                if (!VenomAccessibilityService.isRunning()) {
                    VerifiedOutcomeType.NEEDS_PERMISSION
                } else {
                    val res = when (step.actionType) {
                        CursorActionType.TAP -> VenomAccessibilityService.performScreenActionDetailed(
                            action = "tap",
                            targetLabel = step.targetText.takeIf { it.isNotBlank() },
                            x = step.targetPoint?.x?.toInt(),
                            y = step.targetPoint?.y?.toInt()
                        )
                        CursorActionType.SCROLL_DOWN -> VenomAccessibilityService.performScreenActionDetailed(
                            action = "scroll",
                            direction = "down",
                            count = 1
                        )
                        CursorActionType.SCROLL_UP -> VenomAccessibilityService.performScreenActionDetailed(
                            action = "scroll",
                            direction = "up",
                            count = 1
                        )
                        CursorActionType.TYPE_TEXT -> VenomAccessibilityService.performScreenActionDetailed(
                            action = "type",
                            text = step.targetText
                        )
                        CursorActionType.BACK -> VenomAccessibilityService.performScreenActionDetailed(
                            action = "back"
                        )
                        CursorActionType.HOME -> VenomAccessibilityService.performScreenActionDetailed(
                            action = "home"
                        )
                        CursorActionType.OBSERVE, CursorActionType.WAIT -> null
                    }
                    if (res == null || res.success) VerifiedOutcomeType.VERIFIED_SUCCESS else VerifiedOutcomeType.FAILED
                }
            }
        )

        if (result.status == CursorTaskStatus.COMPLETED || result.status == CursorTaskStatus.CAP_REACHED) {
            LiveCursorOverlayController.setStatus(appCtx, CursorState.IDLE, "Ready")
        }
        return result
    }
}
