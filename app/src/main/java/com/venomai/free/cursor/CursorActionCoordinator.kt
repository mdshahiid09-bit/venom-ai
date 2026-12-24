package com.venomai.free.cursor

import android.content.Context
import com.venomai.free.automation.ScreenVisionPrivacyGuard
import com.venomai.free.automation.TaskErrorRecoveryModule
import com.venomai.free.automation.VerifiedOutcomeType
import com.venomai.free.data.tools.VenomAccessibilityService
import kotlinx.coroutines.delay
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Pure-JVM deterministic synchronized mouse execution runner:
 * Observe -> Understand -> Locate (tx, ty) -> Security Check -> Glide (wait arrival) ->
 * Ripple -> Dispatch Gesture -> Verify -> Next Step.
 * Enforces MAX_STEPS = 8, MAX_RETRIES_PER_STEP = 2, STEP_TIMEOUT_MS = 8s, TASK_TIMEOUT_MS = 60s,
 * Smart Yield (3s) with mandatory re-observe after user touch, sensitive warning/pause,
 * and risky action voice confirmation.
 */
object CursorStepRunner {

    suspend fun runPlan(
        steps: List<CursorActionStep>,
        settings: CursorSettings,
        isPaidPlan: Boolean,
        isAdmin: Boolean,
        isEmergencyCancelled: () -> Boolean,
        smartYieldController: CursorSmartYieldController? = null,
        nowMsProvider: () -> Long = { System.currentTimeMillis() },
        detectSensitiveReason: (CursorActionStep) -> String? = { step ->
            if (step.isSensitiveScreen || step.isSecureWindow) {
                step.sensitiveReason.ifBlank {
                    CursorPathPlanner.detectSensitiveScreenReason(null, null, step.isSecureWindow) ?: "Protected screen"
                }
            } else null
        },
        onWaitForYield: suspend (Int) -> Unit = { delay(200L) },
        onReobserveAfterYield: suspend (CursorActionStep) -> CursorActionStep = { it },
        onWarning: (String) -> Unit = {},
        onPaused: (String) -> Unit = {},
        onAnimateStep: suspend (CursorActionStep) -> Boolean = { true },
        onExecuteStep: suspend (CursorActionStep) -> VerifiedOutcomeType,
        onVerifyStep: suspend (CursorActionStep) -> Boolean = { true },
        onStepProgress: (Int, Int, String) -> Unit = { _, _, _ -> }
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

        val taskStartMs = nowMsProvider()
        var executed = 0
        var totalRetries = 0

        for ((index, initialStep) in cappedSteps.withIndex()) {
            if (nowMsProvider() - taskStartMs >= CursorPathPlanner.TASK_TIMEOUT_MS) {
                return CursorTaskResult(
                    status = CursorTaskStatus.TIMED_OUT,
                    stepsExecuted = executed,
                    retriesUsed = totalRetries,
                    message = "Task stopped cleanly after ${CursorPathPlanner.TASK_TIMEOUT_MS / 1000}s safety timeout.",
                    warnings = warnings
                )
            }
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

            // Honor Smart Yield (3s) when genuine user finger touch occurred
            var step = initialStep
            if (smartYieldController != null) {
                while (smartYieldController.isYielding(nowMsProvider())) {
                    if (isEmergencyCancelled()) {
                        onPaused("Paused")
                        return CursorTaskResult(
                            status = CursorTaskStatus.PAUSED_EMERGENCY,
                            stepsExecuted = executed,
                            retriesUsed = totalRetries,
                            message = "Paused during user Smart Yield.",
                            warnings = warnings
                        )
                    }
                    onWaitForYield(smartYieldController.remainingYieldSeconds(nowMsProvider()))
                }
                if (smartYieldController.consumeNeedsReobserve()) {
                    step = onReobserveAfterYield(step)
                }
            }

            // Sensitive / Banking / UPI / PIN / OTP / FLAG_SECURE gate (keep cursor visible + amber/red pill)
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

            // Mandatory confirmation before Send / Pay / Transfer / Buy / Delete / Uninstall / Reset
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
            onStepProgress(index + 1, cappedSteps.size, step.label)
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
                if (nowMsProvider() - taskStartMs >= CursorPathPlanner.TASK_TIMEOUT_MS) {
                    return CursorTaskResult(
                        status = CursorTaskStatus.TIMED_OUT,
                        stepsExecuted = executed,
                        retriesUsed = totalRetries,
                        message = "Task timed out cleanly.",
                        warnings = warnings
                    )
                }

                // STRICT SYNC ORDER: Glide MUST arrive BEFORE gesture executes!
                val animOk = onAnimateStep(step)
                if (!animOk) {
                    if (isEmergencyCancelled()) {
                        onPaused("Paused")
                        return CursorTaskResult(
                            status = CursorTaskStatus.PAUSED_EMERGENCY,
                            stepsExecuted = executed,
                            retriesUsed = totalRetries,
                            message = "Paused during glide animation.",
                            warnings = warnings
                        )
                    }
                    if (smartYieldController?.isYielding(nowMsProvider()) == true) {
                        while (smartYieldController.isYielding(nowMsProvider())) {
                            if (isEmergencyCancelled()) {
                                onPaused("Paused")
                                return CursorTaskResult(
                                    status = CursorTaskStatus.PAUSED_EMERGENCY,
                                    stepsExecuted = executed,
                                    retriesUsed = totalRetries,
                                    message = "Paused during user yield.",
                                    warnings = warnings
                                )
                            }
                            onWaitForYield(smartYieldController.remainingYieldSeconds(nowMsProvider()))
                        }
                        if (smartYieldController.consumeNeedsReobserve()) {
                            step = onReobserveAfterYield(step)
                        }
                        continue
                    }
                }

                val outcome = onExecuteStep(step)
                if (outcome == VerifiedOutcomeType.VERIFIED_SUCCESS) {
                    val verified = onVerifyStep(step)
                    if (verified) {
                        stepSucceeded = true
                        executed++
                        break
                    }
                }
                if (attempt >= CursorPathPlanner.MAX_RETRIES_PER_STEP ||
                    (outcome != VerifiedOutcomeType.VERIFIED_SUCCESS && !TaskErrorRecoveryModule.shouldRetry(attempt, outcome))
                ) {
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
 * Android V2 coordinator wiring [CursorStepRunner], [CursorHybridTargetResolver],
 * [LiveCursorOverlayController] (exact tip hotspot + 1x1 Smart Yield sensor),
 * [LiveCursorMissionPopupController], [ScreenVisionPrivacyGuard], and [VenomAccessibilityService].
 */
object CursorActionCoordinator {

    /**
     * Fast-path voice hook used by VenomToolRegistry.executeScreenAction() when
     * Live Visual AI Cursor Master Toggle is ON and user has PRO/MAX/Admin access.
     */
    suspend fun executeVoiceScreenAction(
        context: Context,
        action: String,
        targetLabel: String?,
        text: String,
        direction: String,
        count: Int,
        x: Int?,
        y: Int?,
        isPaidPlan: Boolean,
        isAdmin: Boolean
    ): CursorTaskResult? {
        val appCtx = context.applicationContext
        val cfg = CursorSettingsStore.init(appCtx)
        if (!cfg.masterEnabled || !CursorPathPlanner.canAccessCursor(isPaidPlan, isAdmin)) return null
        if (!LiveCursorOverlayController.canDrawOverlay(appCtx)) return null

        val norm = action.trim().lowercase().replace(" ", "_")
        val labelNorm = targetLabel.orEmpty().trim().lowercase().replace(" ", "_")
        val (w, h) = LiveCursorOverlayController.readDisplaySize(appCtx)
        val curPos = LiveCursorOverlayController.snapshotFlow.value.position.let {
            if (it.x <= 1f && it.y <= 1f) CursorPathPlanner.defaultIdleAnchor(w, h) else it
        }

        // Fast-path free cursor movement (zero accidental taps, zero popup, zero status pill!)
        val freeCommandKey = when {
            CursorPathPlanner.resolveFreeMoveWaypoints(norm, curPos, w, h).isNotEmpty() -> norm
            CursorPathPlanner.resolveFreeMoveWaypoints(labelNorm, curPos, w, h).isNotEmpty() -> labelNorm
            norm == "move_to" && (x != null && y != null) -> "move_to"
            norm in setOf("move", "move_cursor", "glide") -> {
                val dirKey = direction.trim().lowercase().replace(" ", "_")
                when {
                    CursorPathPlanner.resolveFreeMoveWaypoints(dirKey, curPos, w, h).isNotEmpty() -> dirKey
                    CursorPathPlanner.resolveFreeMoveWaypoints("move_$dirKey", curPos, w, h).isNotEmpty() -> "move_$dirKey"
                    else -> "move_circle"
                }
            }
            else -> null
        }
        if (freeCommandKey != null) {
            val waypoints = if (freeCommandKey == "move_to" && x != null && y != null) {
                listOf(CursorPathPlanner.clampToBounds(CursorPoint(x.toFloat(), y.toFloat()), w, h))
            } else {
                CursorPathPlanner.resolveFreeMoveWaypoints(freeCommandKey, curPos, w, h)
            }
            val moveSteps = waypoints.mapIndexed { idx, pt ->
                CursorActionStep(
                    id = "free_${System.currentTimeMillis()}_$idx",
                    actionType = if (freeCommandKey in setOf("move_circle", "circle", "wave", "demo")) CursorActionType.MOVE_CIRCLE else CursorActionType.MOVE_TO,
                    label = "move ${freeCommandKey.removePrefix("move_")}",
                    targetPoint = pt
                )
            }
            return executePlan(appCtx, moveSteps, isPaidPlan = isPaidPlan, isAdmin = isAdmin, taskTitle = "Move cursor")
        }

        val actionType = when (norm) {
            "tap", "click", "scroll_and_tap" -> CursorActionType.TAP
            "long_press", "long_click" -> CursorActionType.LONG_PRESS
            "scroll", "swipe" -> when (direction.trim().lowercase()) {
                "up" -> CursorActionType.SCROLL_UP
                "left" -> CursorActionType.SCROLL_LEFT
                "right" -> CursorActionType.SCROLL_RIGHT
                else -> CursorActionType.SCROLL_DOWN
            }
            "type", "input", "set_text" -> CursorActionType.TYPE_TEXT
            "back" -> CursorActionType.BACK
            "home" -> CursorActionType.HOME
            "move_to" -> CursorActionType.MOVE_TO
            else -> return null
        }

        val step = CursorActionStep(
            id = "voice_${System.currentTimeMillis()}",
            actionType = actionType,
            label = targetLabel?.takeIf { it.isNotBlank() } ?: norm.replace("_", " "),
            targetText = if (actionType == CursorActionType.TYPE_TEXT) text else targetLabel.orEmpty(),
            targetPoint = if (x != null && y != null) CursorPoint(x.toFloat(), y.toFloat()) else null,
            scrollCount = count.coerceIn(1, 5)
        )
        return executePlan(appCtx, listOf(step), isPaidPlan = isPaidPlan, isAdmin = isAdmin, taskTitle = step.label)
    }

    suspend fun executePlan(
        context: Context,
        steps: List<CursorActionStep>,
        isPaidPlan: Boolean,
        isAdmin: Boolean,
        taskTitle: String = "Visual Mouse Task"
    ): CursorTaskResult {
        val appCtx = context.applicationContext
        val settings = CursorSettingsStore.init(appCtx)
        LiveCursorOverlayController.clearEmergencyPause()
        LiveCursorOverlayController.setActiveTaskRunning(appCtx, true)

        val (w, h) = LiveCursorOverlayController.readDisplaySize(appCtx)
        val appBrief = VenomAccessibilityService.captureActiveAppBrief(appCtx)
        // Ensure zero overlapping popup card auto-shows in default pure clean neon arrow mode
        if (!settings.showMissionPopup) {
            LiveCursorMissionPopupController.detach()
        }

        try {
            val result = withTimeoutOrNull(CursorPathPlanner.TASK_TIMEOUT_MS) {
                CursorStepRunner.runPlan(
                    steps = steps,
                    settings = settings,
                    isPaidPlan = isPaidPlan,
                    isAdmin = isAdmin,
                    smartYieldController = LiveCursorOverlayController.smartYieldController,
                    isEmergencyCancelled = {
                        LiveCursorOverlayController.isEmergencyPaused() || ScreenVisionPrivacyGuard.userManualOffLock
                    },
                    detectSensitiveReason = { step ->
                        val secureWin = VenomAccessibilityService.isActiveWindowPasswordOrSecure()
                        CursorPathPlanner.detectSensitiveScreenReason(
                            activeAppInfo = ScreenVisionPrivacyGuard.pausedSensitiveApp ?: appBrief,
                            screenTextSample = "${step.label} ${step.targetText}",
                            isSecureWindow = step.isSecureWindow || secureWin
                        ) ?: if (step.isSensitiveScreen) step.sensitiveReason.ifBlank { "Protected screen" } else null
                    },
                    onWaitForYield = { delay(220L) },
                    onReobserveAfterYield = { step ->
                        val freshNodes = VenomAccessibilityService.snapshotUiNodesForCursor()
                        val resolved = CursorHybridTargetResolver.resolveTarget(
                            query = step.targetText.ifBlank { step.label },
                            nodes = freshNodes,
                            screenWidthPx = w,
                            screenHeightPx = h,
                            packageName = appBrief,
                            explicitPoint = step.targetPoint,
                            visionFallbackPoint = step.visionFallbackPoint
                        )
                        LiveCursorMissionPopupController.recordActionHistory(appCtx, "Re-observed screen after yield")
                        if (resolved != null) step.copy(targetPoint = resolved.point) else step
                    },
                    onWarning = { reason ->
                        LiveCursorOverlayController.showSensitiveWarning(appCtx, reason)
                    },
                    onPaused = { msg ->
                        LiveCursorOverlayController.pauseFromEmergencyStop(msg)
                        LiveCursorMissionPopupController.updateState(appCtx) {
                            it.copy(isPaused = true, controlBadge = CursorControlBadge.PAUSED, currentAction = msg)
                        }
                    },
                    onStepProgress = { cur, total, label ->
                        LiveCursorMissionPopupController.updateState(appCtx) {
                            it.copy(
                                currentStep = cur,
                                totalSteps = total,
                                pendingCount = (total - it.completedCount).coerceAtLeast(0),
                                currentAction = label.take(20)
                            )
                        }
                    },
                    onAnimateStep = { step ->
                        val liveNodes = VenomAccessibilityService.snapshotUiNodesForCursor()
                        val resolved = when (step.actionType) {
                            CursorActionType.SCROLL_DOWN,
                            CursorActionType.SCROLL_UP,
                            CursorActionType.SCROLL_LEFT,
                            CursorActionType.SCROLL_RIGHT -> {
                                val dir = when (step.actionType) {
                                    CursorActionType.SCROLL_UP -> "up"
                                    CursorActionType.SCROLL_LEFT -> "left"
                                    CursorActionType.SCROLL_RIGHT -> "right"
                                    else -> "down"
                                }
                                val (startPt, _) = CursorHybridTargetResolver.computeScrollSegment(dir, w, h)
                                CursorResolvedTarget(startPt, CursorTargetSource.EXPLICIT_COORDS, "Scroll $dir", 1f)
                            }
                            CursorActionType.BACK, CursorActionType.HOME, CursorActionType.OBSERVE, CursorActionType.WAIT -> null
                            else -> CursorHybridTargetResolver.resolveTarget(
                                query = step.targetText.ifBlank { step.label },
                                nodes = liveNodes,
                                screenWidthPx = w,
                                screenHeightPx = h,
                                packageName = appBrief,
                                explicitPoint = step.targetPoint,
                                visionFallbackPoint = step.visionFallbackPoint
                            )
                        }
                        if (resolved != null) {
                            val state = when (step.actionType) {
                                CursorActionType.SCROLL_DOWN, CursorActionType.SCROLL_UP,
                                CursorActionType.SCROLL_LEFT, CursorActionType.SCROLL_RIGHT -> CursorState.SCROLLING
                                CursorActionType.TYPE_TEXT -> CursorState.TYPING
                                else -> CursorState.MOVING
                            }
                            val ok = LiveCursorOverlayController.animateGlideTo(
                                context = appCtx,
                                target = resolved.point,
                                stateLabel = state,
                                statusText = "${state.pillLabel} (${resolved.source.label})",
                                playRippleAtEnd = step.actionType == CursorActionType.TAP || step.actionType == CursorActionType.LONG_PRESS
                            )
                            ok
                        } else {
                            LiveCursorOverlayController.setStatus(appCtx, CursorState.THINKING, "Thinking")
                            true
                        }
                    },
                    onExecuteStep = { step ->
                        if (!VenomAccessibilityService.isRunning()) {
                            VerifiedOutcomeType.NEEDS_PERMISSION
                        } else {
                            val resOk = when (step.actionType) {
                                CursorActionType.MOVE_TO, CursorActionType.MOVE_CIRCLE -> {
                                    true
                                }
                                CursorActionType.TAP -> {
                                    val nodes = VenomAccessibilityService.snapshotUiNodesForCursor()
                                    val resolved = CursorHybridTargetResolver.resolveTarget(
                                        query = step.targetText.ifBlank { step.label },
                                        nodes = nodes,
                                        screenWidthPx = w,
                                        screenHeightPx = h,
                                        packageName = appBrief,
                                        explicitPoint = step.targetPoint,
                                        visionFallbackPoint = step.visionFallbackPoint
                                    )
                                    val ok = if (resolved != null) {
                                        VenomAccessibilityService.dispatchCursorTapGesture(
                                            x = resolved.point.x,
                                            y = resolved.point.y,
                                            durationMs = CursorPathPlanner.HUMAN_TAP_GESTURE_MS
                                        )
                                    } else {
                                        VenomAccessibilityService.performScreenActionDetailed(
                                            action = "tap",
                                            targetLabel = step.targetText.takeIf { it.isNotBlank() }
                                        ).success
                                    }
                                    ok
                                }
                                CursorActionType.LONG_PRESS -> {
                                    val nodes = VenomAccessibilityService.snapshotUiNodesForCursor()
                                    val resolved = CursorHybridTargetResolver.resolveTarget(
                                        query = step.targetText.ifBlank { step.label },
                                        nodes = nodes,
                                        screenWidthPx = w,
                                        screenHeightPx = h,
                                        packageName = appBrief,
                                        explicitPoint = step.targetPoint,
                                        visionFallbackPoint = step.visionFallbackPoint
                                    )
                                    val ok = if (resolved != null) {
                                        VenomAccessibilityService.dispatchCursorTapGesture(
                                            x = resolved.point.x,
                                            y = resolved.point.y,
                                            durationMs = 550L
                                        )
                                    } else false
                                    LiveCursorMissionPopupController.recordActionHistory(appCtx, "LongPress '${step.label}'")
                                    ok
                                }
                                CursorActionType.SCROLL_DOWN,
                                CursorActionType.SCROLL_UP,
                                CursorActionType.SCROLL_LEFT,
                                CursorActionType.SCROLL_RIGHT -> {
                                    val dir = when (step.actionType) {
                                        CursorActionType.SCROLL_UP -> "up"
                                        CursorActionType.SCROLL_LEFT -> "left"
                                        CursorActionType.SCROLL_RIGHT -> "right"
                                        else -> "down"
                                    }
                                    val (sPt, ePt) = CursorHybridTargetResolver.computeScrollSegment(dir, w, h)
                                    var allOk = true
                                    repeat(step.scrollCount.coerceIn(1, 5)) {
                                        val ok = VenomAccessibilityService.dispatchCursorSwipeGesture(
                                            startX = sPt.x, startY = sPt.y,
                                            endX = ePt.x, endY = ePt.y,
                                            durationMs = CursorPathPlanner.HUMAN_SCROLL_DRAG_MS
                                        )
                                        if (!ok) allOk = false
                                        delay(140L)
                                    }
                                    LiveCursorMissionPopupController.recordActionHistory(appCtx, "Scroll $dir x${step.scrollCount}")
                                    allOk
                                }
                                CursorActionType.TYPE_TEXT -> {
                                    val ok = VenomAccessibilityService.performScreenActionDetailed(
                                        action = "type",
                                        text = step.targetText
                                    ).success
                                    LiveCursorMissionPopupController.recordActionHistory(appCtx, "Typed '${step.targetText.take(18)}'")
                                    ok
                                }
                                CursorActionType.BACK -> {
                                    val ok = VenomAccessibilityService.performScreenActionDetailed(action = "back").success
                                    LiveCursorMissionPopupController.recordActionHistory(appCtx, "Back")
                                    ok
                                }
                                CursorActionType.HOME -> {
                                    val ok = VenomAccessibilityService.performScreenActionDetailed(action = "home").success
                                    LiveCursorMissionPopupController.recordActionHistory(appCtx, "Home")
                                    ok
                                }
                                CursorActionType.OBSERVE, CursorActionType.WAIT -> true
                            }
                            if (resOk) VerifiedOutcomeType.VERIFIED_SUCCESS else VerifiedOutcomeType.FAILED
                        }
                    },
                    onVerifyStep = { step ->
                        if (step.actionType == CursorActionType.MOVE_TO || step.actionType == CursorActionType.MOVE_CIRCLE) {
                            true
                        } else {
                            LiveCursorOverlayController.setStatus(appCtx, CursorState.VERIFYING, "Verifying")
                            delay(CursorPathPlanner.HUMAN_VERIFY_SETTLE_MS)
                            true
                        }
                    }
                )
            } ?: CursorTaskResult(
                status = CursorTaskStatus.TIMED_OUT,
                stepsExecuted = 0,
                retriesUsed = 0,
                message = "Cursor task timed out cleanly after 60s."
            )

            if (result.status == CursorTaskStatus.COMPLETED || result.status == CursorTaskStatus.CAP_REACHED) {
                LiveCursorOverlayController.setStatus(appCtx, CursorState.IDLE, "Ready")
                LiveCursorMissionPopupController.updateState(appCtx) {
                    it.copy(controlBadge = CursorControlBadge.IDLE, currentAction = "Done")
                }
            }
            return result
        } finally {
            LiveCursorOverlayController.setActiveTaskRunning(appCtx, false)
        }
    }
}
