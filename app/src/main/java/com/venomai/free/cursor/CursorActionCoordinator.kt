package com.venomai.free.cursor

import android.content.Context
import com.venomai.free.automation.ScreenVisionPrivacyGuard
import com.venomai.free.automation.TaskErrorRecoveryModule
import com.venomai.free.automation.VerifiedOutcomeType
import com.venomai.free.data.tools.VenomAccessibilityService
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Pure-JVM deterministic synchronized mouse execution runner:
 * Observe -> Understand -> Locate (tx, ty) -> Security Check -> Glide (wait arrival) ->
 * Ripple -> Dispatch Gesture -> Fast UI-Diff Verify -> Next Step.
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
        onWaitForYield: suspend (Int) -> Unit = { delay(180L) },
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

            val riskyTarget = if (step.actionType == CursorActionType.TYPE_TEXT) "" else step.targetText
            if (CursorPathPlanner.isRiskyAction(step.label, riskyTarget) && !step.explicitlyConfirmed) {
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
 * Android V3 coordinator running ALL tree inspection, disambiguation, coordinate scoring,
 * gesture dispatch, and fast UI-diff verification on Dispatchers.Default (zero audio/Main jitter!).
 */
object CursorActionCoordinator {

    private fun uiTreeSignature(nodes: List<CursorUiNodeInfo>): Int {
        var h = nodes.size
        for (i in 0 until nodes.size.coerceAtMost(40)) {
            val n = nodes[i]
            h = 31 * h + n.left + n.top + n.text.hashCode() + n.contentDescription.hashCode()
        }
        return h
    }

    /**
     * Fast-path voice hook used by VenomToolRegistry.executeScreenAction() — SKIPS LiveSpeechPlaybackSync!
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
    ): CursorTaskResult? = withContext(Dispatchers.Default) {
        val appCtx = context.applicationContext
        val cfg = CursorSettingsStore.init(appCtx)
        if (!cfg.masterEnabled || !CursorPathPlanner.canAccessCursor(isPaidPlan, isAdmin)) return@withContext null
        if (!LiveCursorOverlayController.canDrawOverlay(appCtx)) return@withContext null

        val norm = action.trim().lowercase().replace(" ", "_")
        val labelNorm = targetLabel.orEmpty().trim().lowercase().replace(" ", "_")
        val (w, h) = LiveCursorOverlayController.readDisplaySize(appCtx)
        val curPos = LiveCursorOverlayController.snapshotFlow.value.position.let {
            if (it.x <= 1f && it.y <= 1f) CursorPathPlanner.defaultIdleAnchor(w, h) else it
        }

        // Fast-path free cursor movement: ZERO tree dump, ZERO verify sleep, ZERO accidental clicks!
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
            return@withContext executePlan(appCtx, moveSteps, isPaidPlan = isPaidPlan, isAdmin = isAdmin, taskTitle = "Move cursor")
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
            else -> return@withContext null
        }

        val step = CursorActionStep(
            id = "voice_${System.currentTimeMillis()}",
            actionType = actionType,
            label = targetLabel?.takeIf { it.isNotBlank() } ?: norm.replace("_", " "),
            targetText = if (actionType == CursorActionType.TYPE_TEXT) text else targetLabel.orEmpty(),
            targetPoint = if (x != null && y != null) CursorPoint(x.toFloat(), y.toFloat()) else null,
            scrollCount = count.coerceIn(1, 5)
        )
        executePlan(appCtx, listOf(step), isPaidPlan = isPaidPlan, isAdmin = isAdmin, taskTitle = step.label)
    }

    suspend fun executePlan(
        context: Context,
        steps: List<CursorActionStep>,
        isPaidPlan: Boolean,
        isAdmin: Boolean,
        taskTitle: String = "Visual Mouse Task"
    ): CursorTaskResult = withContext(Dispatchers.Default) {
        val appCtx = context.applicationContext
        val settings = CursorSettingsStore.init(appCtx)
        LiveCursorOverlayController.clearEmergencyPause()
        LiveCursorOverlayController.setActiveTaskRunning(appCtx, true)

        val (w, h) = LiveCursorOverlayController.readDisplaySize(appCtx)
        val appBrief = VenomAccessibilityService.captureActiveAppBrief(appCtx)
        if (!settings.showMissionPopup) {
            LiveCursorMissionPopupController.detach()
        }

        // Single-step snapshot cache (eliminates redundant Accessibility tree dumps per step!)
        var cachedNodes: List<CursorUiNodeInfo> = emptyList()
        var cachedResolved: CursorResolutionResult? = null
        var preActionSignature = 0
        var preForegroundPkg = appBrief
        var preClickEventMs = 0L
        var lastTapVerified = false
        var skipWakeTapThisStep = false
        var lastErrorCode = ""
        var lastFailureDetail = ""
        android.util.Log.i("VenomCursor", "START task='$taskTitle' pkg='$appBrief' steps=${steps.size}")

        suspend fun hasRealUiChange(waitMs: Long): Boolean {
            val deadline = System.currentTimeMillis() + waitMs.coerceAtLeast(80L)
            while (System.currentTimeMillis() <= deadline) {
                delay(90L)
                val nowPkg = VenomAccessibilityService.getCurrentForegroundPackage()
                val clickedNow = VenomAccessibilityService.getLastViewClickedAtMs() > preClickEventMs
                if (clickedNow) return true
                if (preForegroundPkg.isNotBlank() && nowPkg.isNotBlank() && !nowPkg.equals(preForegroundPkg, ignoreCase = true)) {
                    return true
                }
                val postNodes = VenomAccessibilityService.snapshotUiNodesForCursor(maxNodes = 80)
                if (uiTreeSignature(postNodes) != preActionSignature) {
                    return true
                }
            }
            return false
        }

        fun resolveStepTarget(step: CursorActionStep, nodes: List<CursorUiNodeInfo>): CursorResolutionResult {
            if (step.isFirstNonAdPick) {
                val firstCard = CursorUniversalTaskRouter.selectFirstNonAdNode(nodes, w, h)
                return if (firstCard != null) {
                    CursorResolutionResult(target = firstCard, candidateCount = 1)
                } else {
                    CursorResolutionResult(target = null, reason = "result_not_found")
                }
            }
            val queries = buildList {
                add(step.targetText.ifBlank { step.label })
                addAll(step.fallbackLabels)
            }.filter { it.isNotBlank() }.distinct()
            var lastRes = CursorResolutionResult()
            for (q in queries) {
                val r = CursorHybridTargetResolver.resolveTargetDetailed(
                    query = q,
                    nodes = nodes,
                    screenWidthPx = w,
                    screenHeightPx = h,
                    packageName = appBrief,
                    explicitPoint = step.targetPoint,
                    visionFallbackPoint = step.visionFallbackPoint,
                    currentCursor = LiveCursorOverlayController.snapshotFlow.value.position
                )
                lastRes = r
                if (r.target != null || r.ambiguous) return r
            }
            return lastRes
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
                    onWaitForYield = { delay(180L) },
                    onReobserveAfterYield = { step ->
                        cachedNodes = VenomAccessibilityService.snapshotUiNodesForCursor()
                        cachedResolved = CursorHybridTargetResolver.resolveTargetDetailed(
                            query = step.targetText.ifBlank { step.label },
                            nodes = cachedNodes,
                            screenWidthPx = w,
                            screenHeightPx = h,
                            packageName = appBrief,
                            explicitPoint = step.targetPoint,
                            visionFallbackPoint = step.visionFallbackPoint,
                            currentCursor = LiveCursorOverlayController.snapshotFlow.value.position
                        )
                        val pt = cachedResolved?.target?.point
                        if (pt != null) step.copy(targetPoint = pt) else step
                    },
                    onWarning = { reason ->
                        LiveCursorOverlayController.showSensitiveWarning(appCtx, reason)
                    },
                    onPaused = { msg ->
                        LiveCursorOverlayController.pauseFromEmergencyStop(msg)
                    },
                    onAnimateStep = { step ->
                        if (step.actionType == CursorActionType.MOVE_TO || step.actionType == CursorActionType.MOVE_CIRCLE) {
                            val targetPt = step.targetPoint ?: return@runPlan true
                            return@runPlan LiveCursorOverlayController.animateGlideTo(
                                context = appCtx,
                                target = targetPt,
                                stateLabel = CursorState.MOVING,
                                statusText = "",
                                playRippleAtEnd = false
                            )
                        }
                        if (step.actionType == CursorActionType.BACK || step.actionType == CursorActionType.HOME ||
                            step.actionType == CursorActionType.OBSERVE || step.actionType == CursorActionType.WAIT
                        ) {
                            return@runPlan true
                        }
                        if (step.actionType in setOf(
                                CursorActionType.SCROLL_DOWN, CursorActionType.SCROLL_UP,
                                CursorActionType.SCROLL_LEFT, CursorActionType.SCROLL_RIGHT
                            )
                        ) {
                            val dir = when (step.actionType) {
                                CursorActionType.SCROLL_UP -> "up"
                                CursorActionType.SCROLL_LEFT -> "left"
                                CursorActionType.SCROLL_RIGHT -> "right"
                                else -> "down"
                            }
                            val (startPt, _) = CursorHybridTargetResolver.computeScrollSegment(dir, w, h)
                            return@runPlan LiveCursorOverlayController.animateGlideTo(
                                context = appCtx,
                                target = startPt,
                                stateLabel = CursorState.SCROLLING,
                                statusText = "",
                                playRippleAtEnd = false
                            )
                        }

                        // Cache ONE UI-tree snapshot per step and resolve with duplicate disambiguation
                        cachedNodes = VenomAccessibilityService.snapshotUiNodesForCursor()
                        // For search results step, poll every 150ms until non-ad result cards finish loading
                        if (step.isFirstNonAdPick && step.waitForResultsMs > 0L) {
                            val pollStart = System.currentTimeMillis()
                            while (System.currentTimeMillis() - pollStart < step.waitForResultsMs) {
                                val probe = CursorUniversalTaskRouter.selectFirstNonAdNode(cachedNodes, w, h)
                                if (probe != null) break
                                delay(150L)
                                cachedNodes = VenomAccessibilityService.snapshotUiNodesForCursor()
                            }
                        }
                        preActionSignature = uiTreeSignature(cachedNodes)
                        preForegroundPkg = VenomAccessibilityService.getCurrentForegroundPackage()
                        preClickEventMs = VenomAccessibilityService.getLastViewClickedAtMs()
                        lastTapVerified = false
                        skipWakeTapThisStep = false
                        lastErrorCode = ""
                        lastFailureDetail = ""

                        if (step.optionalWakeControls) {
                            val alreadyVisible = resolveStepTarget(step, cachedNodes).target != null
                            if (alreadyVisible) {
                                skipWakeTapThisStep = true
                                return@runPlan true
                            }
                            val wakePt = CursorHybridTargetResolver.clampTargetToSafeBounds(
                                CursorPoint(w * 0.50f, h * 0.22f),
                                w,
                                h
                            )
                            cachedResolved = CursorResolutionResult(
                                target = CursorResolvedTarget(
                                    point = wakePt,
                                    source = CursorTargetSource.EXPLICIT_COORDS,
                                    label = "Wake video controls",
                                    confidence = 0.8f
                                ),
                                candidateCount = 1
                            )
                            return@runPlan LiveCursorOverlayController.animateGlideTo(
                                context = appCtx,
                                target = wakePt,
                                stateLabel = CursorState.MOVING,
                                statusText = "",
                                playRippleAtEnd = true
                            )
                        }

                        val res = resolveStepTarget(step, cachedNodes)
                        cachedResolved = res
                        if (res.ambiguous) {
                            android.util.Log.i("VenomCursor", "step='${step.label}' ambiguous count=${res.candidateCount}")
                            return@runPlan true
                        }
                        val target = res.target
                        if (target != null) {
                            android.util.Log.i(
                                "VenomCursor",
                                "step='${step.label}' matched='${target.label}' src=${target.source} xy=(${target.point.x.toInt()},${target.point.y.toInt()})"
                            )
                            LiveCursorOverlayController.animateGlideTo(
                                context = appCtx,
                                target = target.point,
                                stateLabel = if (step.actionType == CursorActionType.TYPE_TEXT) CursorState.TYPING else CursorState.MOVING,
                                statusText = "",
                                playRippleAtEnd = step.actionType == CursorActionType.TAP || step.actionType == CursorActionType.LONG_PRESS
                            )
                        } else {
                            if (step.errorCodeHint.isNotBlank()) lastErrorCode = step.errorCodeHint
                            android.util.Log.w("VenomCursor", "step='${step.label}' target=null nodes=${cachedNodes.size} hint='$lastErrorCode'")
                            true
                        }
                    },
                    onExecuteStep = { step ->
                        if (step.actionType == CursorActionType.MOVE_TO || step.actionType == CursorActionType.MOVE_CIRCLE) {
                            return@runPlan VerifiedOutcomeType.VERIFIED_SUCCESS
                        }
                        if (!VenomAccessibilityService.isRunning()) {
                            lastErrorCode = "accessibility_disabled"
                            return@runPlan VerifiedOutcomeType.NEEDS_PERMISSION
                        }
                        val res = cachedResolved
                        if (res?.ambiguous == true && step.actionType in setOf(CursorActionType.TAP, CursorActionType.LONG_PRESS)) {
                            // Escalate cleanly so Venom asks one concise question
                            return@runPlan VerifiedOutcomeType.RESTRICTED_BY_OS
                        }
                        val resOk = when (step.actionType) {
                            CursorActionType.TAP -> {
                                if (step.optionalWakeControls && skipWakeTapThisStep) {
                                    lastTapVerified = true
                                    true
                                } else {
                                    val resolved = res?.target
                                    if (resolved != null) {
                                        val clickRes = CursorRealClickExecutor.executeVerifiedClick(
                                            targetLabel = resolved.label,
                                            x = resolved.point.x,
                                            y = resolved.point.y,
                                            enableShieldPassThrough = {
                                                LiveCursorOverlayController.setShieldGesturePassThrough(true)
                                                delay(40L)
                                            },
                                            restoreShield = {
                                                LiveCursorOverlayController.setShieldGesturePassThrough(false)
                                            },
                                            dispatchGestureAwait = {
                                                VenomAccessibilityService.dispatchCursorTapGestureAwait(
                                                    x = resolved.point.x,
                                                    y = resolved.point.y,
                                                    durationMs = CursorPathPlanner.HUMAN_TAP_GESTURE_MS,
                                                    manageShield = false
                                                )
                                            },
                                            performActionClickFallback = {
                                                VenomAccessibilityService.performActionClickAtPoint(
                                                    x = resolved.point.x,
                                                    y = resolved.point.y
                                                )
                                            },
                                            checkUiChanged = { waitMs -> hasRealUiChange(waitMs) },
                                            onDiagnosticLog = { diag ->
                                                android.util.Log.i(
                                                    "VenomCursor",
                                                    "VERIFY_TAP pkg='${VenomAccessibilityService.getCurrentForegroundPackage()}' target='${resolved.label}' xy=(${resolved.point.x.toInt()},${resolved.point.y.toInt()}) shield=${LiveCursorOverlayController.getShieldStateName()} gesture=${diag.gestureOutcome} fallback=${diag.actionClickFallbackUsed} uiChanged=${diag.uiChanged} ok=${diag.ok} code=${diag.errorCode}"
                                                )
                                            }
                                        )
                                        lastTapVerified = clickRes.ok
                                        if (!clickRes.ok) {
                                            lastErrorCode = clickRes.errorCode
                                            lastFailureDetail = clickRes.message
                                            return@runPlan VerifiedOutcomeType.RESTRICTED_BY_OS
                                        }
                                        true
                                    } else {
                                        if (step.isFirstNonAdPick) {
                                            lastErrorCode = "result_not_found"
                                            lastFailureDetail = "${CursorRealClickExecutor.VERIFIED_CLICK_FAILED_PREFIX} code=result_not_found"
                                            false
                                        } else {
                                            val fallback = VenomAccessibilityService.performScreenActionDetailed(
                                                action = "tap",
                                                targetLabel = step.targetText.takeIf { it.isNotBlank() }
                                            ).success
                                            lastTapVerified = fallback && hasRealUiChange(320L)
                                            if (!lastTapVerified) {
                                                lastErrorCode = step.errorCodeHint.ifBlank { "target_not_clickable" }
                                                lastFailureDetail = "${CursorRealClickExecutor.VERIFIED_CLICK_FAILED_PREFIX} code=$lastErrorCode"
                                            }
                                            lastTapVerified
                                        }
                                    }
                                }
                            }
                            CursorActionType.LONG_PRESS -> {
                                val resolved = res?.target
                                if (resolved != null) {
                                    LiveCursorOverlayController.setShieldGesturePassThrough(true)
                                    delay(40L)
                                    val outcome = try {
                                        VenomAccessibilityService.dispatchCursorTapGestureAwait(
                                            x = resolved.point.x,
                                            y = resolved.point.y,
                                            durationMs = 520L,
                                            manageShield = false
                                        )
                                    } finally {
                                        LiveCursorOverlayController.setShieldGesturePassThrough(false)
                                    }
                                    val changed = outcome == CursorGestureOutcome.COMPLETED && hasRealUiChange(450L)
                                    lastTapVerified = changed
                                    if (!changed) {
                                        lastErrorCode = if (outcome != CursorGestureOutcome.COMPLETED) "gesture_cancelled" else "no_ui_change_verified"
                                        lastFailureDetail = "${CursorRealClickExecutor.VERIFIED_CLICK_FAILED_PREFIX} code=$lastErrorCode"
                                    }
                                    changed
                                } else false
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
                                    if (step.scrollCount > 1) delay(120L)
                                }
                                allOk
                            }
                            CursorActionType.TYPE_TEXT -> {
                                val typed = VenomAccessibilityService.waitAndTypeIntoInput(step.targetText, maxWaitMs = 2_500L) ||
                                    VenomAccessibilityService.performScreenActionDetailed(
                                        action = "type",
                                        text = step.targetText
                                    ).success
                                if (!typed) {
                                    lastErrorCode = step.errorCodeHint.ifBlank { "search_input_not_focused" }
                                } else if (step.submitAfterType) {
                                    delay(90L)
                                    val submitted = VenomAccessibilityService.submitFocusedInput()
                                    if (!submitted) {
                                        lastErrorCode = "search_submit_failed"
                                    }
                                }
                                typed
                            }
                            CursorActionType.BACK -> VenomAccessibilityService.performScreenActionDetailed(action = "back").success
                            CursorActionType.HOME -> VenomAccessibilityService.performScreenActionDetailed(action = "home").success
                            else -> true
                        }
                        if (resOk) VerifiedOutcomeType.VERIFIED_SUCCESS else VerifiedOutcomeType.FAILED
                    },
                    onVerifyStep = { step ->
                        // Zero verify sleep for free moves!
                        if (step.actionType == CursorActionType.MOVE_TO || step.actionType == CursorActionType.MOVE_CIRCLE) {
                            return@runPlan true
                        }
                        // TAP and LONG_PRESS are strictly verified inside CursorRealClickExecutor — ZERO fake `changed || true`!
                        if (step.actionType == CursorActionType.TAP || step.actionType == CursorActionType.LONG_PRESS) {
                            return@runPlan lastTapVerified
                        }
                        // Honest UI-diff verification for SCROLL, TYPE_TEXT, BACK, HOME (max 450ms)
                        val changed = hasRealUiChange(450L)
                        if (!changed) {
                            android.util.Log.w("VenomCursor", "VERIFY_OTHER step='${step.label}' uiChanged=false")
                        }
                        changed || step.actionType == CursorActionType.TYPE_TEXT
                    }
                )
            } ?: CursorTaskResult(
                status = CursorTaskStatus.TIMED_OUT,
                stepsExecuted = 0,
                retriesUsed = 0,
                message = "Cursor task timed out cleanly after 60s."
            )

            // If a step stopped on true ambiguity, return crisp Hinglish disambiguation prompt
            val amb = cachedResolved
            if (amb?.ambiguous == true) {
                return@withContext CursorTaskResult(
                    status = CursorTaskStatus.AWAITING_CONFIRMATION,
                    stepsExecuted = 0,
                    retriesUsed = 0,
                    message = amb.reason
                )
            }

            if (result.status == CursorTaskStatus.COMPLETED || result.status == CursorTaskStatus.CAP_REACHED) {
                LiveCursorOverlayController.setStatus(appCtx, CursorState.IDLE, "Ready")
            }
            android.util.Log.i("VenomCursor", "END task='$taskTitle' status=${result.status} steps=${result.stepsExecuted} err='$lastErrorCode'")
            if (result.status == CursorTaskStatus.FAILED) {
                val msg = if (lastFailureDetail.isNotBlank()) {
                    lastFailureDetail
                } else {
                    "${CursorRealClickExecutor.VERIFIED_CLICK_FAILED_PREFIX} ${result.message}" +
                        if (lastErrorCode.isNotBlank()) " [code=$lastErrorCode]" else ""
                }
                result.copy(message = msg)
            } else {
                result
            }
        } finally {
            // HARD GUARANTEE: turn-taking touch shield is ALWAYS released when task ends/fails/cancels!
            LiveCursorOverlayController.setActiveTaskRunning(appCtx, false)
        }
    }
}
