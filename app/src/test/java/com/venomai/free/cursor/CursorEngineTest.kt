package com.venomai.free.cursor

import com.venomai.free.automation.VerifiedOutcomeType
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CursorEngineTest {

    @Test
    fun bezierGlidePathStartsAndEndsAccuratelyAndClampsWithinBounds() {
        val start = CursorPoint(-50f, 3000f)
        val end = CursorPoint(1200f, -100f)
        val path = CursorPathPlanner.buildGlidePath(
            start = start,
            end = end,
            screenWidthPx = 1080,
            screenHeightPx = 2400,
            steps = 20
        )

        assertEquals(21, path.size)
        val clampedStart = CursorPathPlanner.clampToBounds(start, 1080, 2400)
        val clampedEnd = CursorPathPlanner.clampToBounds(end, 1080, 2400)
        assertEquals(clampedStart.x, path.first().x, 0.01f)
        assertEquals(clampedStart.y, path.first().y, 0.01f)
        assertEquals(clampedEnd.x, path.last().x, 0.01f)
        assertEquals(clampedEnd.y, path.last().y, 0.01f)

        path.forEach { pt ->
            assertTrue("x out of bounds: ${pt.x}", pt.x in CursorPathPlanner.MIN_MARGIN_PX..(1080f - CursorPathPlanner.MIN_MARGIN_PX))
            assertTrue("y out of bounds: ${pt.y}", pt.y in CursorPathPlanner.MIN_MARGIN_PX..(2400f - CursorPathPlanner.MIN_MARGIN_PX))
        }
    }

    @Test
    fun orientationSwapResetsTrailAndClampsCursorSafely() {
        val reset = CursorPathPlanner.resetForOrientationChange(
            current = CursorPoint(980f, 2200f),
            oldWidthPx = 1080,
            oldHeightPx = 2400,
            newWidthPx = 2400,
            newHeightPx = 1080
        )

        assertTrue(reset.trailPoints.isEmpty())
        assertEquals(0f, reset.rippleProgress, 0.001f)
        assertEquals(2400, reset.screenWidthPx)
        assertEquals(1080, reset.screenHeightPx)
        assertTrue(reset.position.x in CursorPathPlanner.MIN_MARGIN_PX..(2400f - CursorPathPlanner.MIN_MARGIN_PX))
        assertTrue(reset.position.y in CursorPathPlanner.MIN_MARGIN_PX..(1080f - CursorPathPlanner.MIN_MARGIN_PX))
    }

    @Test
    fun loopCapStrictlyEnforcesMaxEightStepsAndMaxTwoRetriesPerStep() = runBlocking {
        val twelveSteps = (1..12).map { i ->
            CursorActionStep(
                id = "s$i",
                actionType = CursorActionType.TAP,
                label = "Open item $i",
                targetText = "Item $i"
            )
        }
        val capResult = CursorStepRunner.runPlan(
            steps = twelveSteps,
            settings = CursorSettings(masterEnabled = true),
            isPaidPlan = true,
            isAdmin = false,
            isEmergencyCancelled = { false },
            onExecuteStep = { VerifiedOutcomeType.VERIFIED_SUCCESS }
        )
        assertEquals(CursorTaskStatus.CAP_REACHED, capResult.status)
        assertEquals(CursorPathPlanner.MAX_STEPS, capResult.stepsExecuted)

        var attempts = 0
        val retryResult = CursorStepRunner.runPlan(
            steps = listOf(
                CursorActionStep(id = "f1", actionType = CursorActionType.TAP, label = "Open card", targetText = "Card")
            ),
            settings = CursorSettings(masterEnabled = true),
            isPaidPlan = true,
            isAdmin = false,
            isEmergencyCancelled = { false },
            onExecuteStep = {
                attempts++
                VerifiedOutcomeType.FAILED
            }
        )
        assertEquals(CursorTaskStatus.FAILED, retryResult.status)
        assertEquals(CursorPathPlanner.MAX_RETRIES_PER_STEP, retryResult.retriesUsed)
        assertEquals(CursorPathPlanner.MAX_RETRIES_PER_STEP + 1, attempts)
    }

    @Test
    fun emergencyStopAndVoiceRukoPauseActiveLoopImmediately() = runBlocking {
        assertTrue(CursorPathPlanner.isEmergencyStopCommand("Ruko"))
        assertTrue(CursorPathPlanner.isEmergencyStopCommand("Stop"))
        assertTrue(CursorPathPlanner.isEmergencyStopCommand("Venom ruk jao"))
        assertFalse(CursorPathPlanner.isEmergencyStopCommand("YouTube par song play karo"))

        var cancelled = false
        var pausedLabel = ""
        val steps = (1..5).map { i ->
            CursorActionStep(id = "e$i", actionType = CursorActionType.TAP, label = "Step $i")
        }
        val result = CursorStepRunner.runPlan(
            steps = steps,
            settings = CursorSettings(masterEnabled = true),
            isPaidPlan = true,
            isAdmin = false,
            isEmergencyCancelled = { cancelled },
            onPaused = { pausedLabel = it },
            onExecuteStep = { step ->
                if (step.id == "e2") cancelled = true
                VerifiedOutcomeType.VERIFIED_SUCCESS
            }
        )
        assertEquals(CursorTaskStatus.PAUSED_EMERGENCY, result.status)
        assertEquals(2, result.stepsExecuted)
        assertEquals("Paused", pausedLabel)
    }

    @Test
    fun sensitiveScreensAndSecureWindowsTriggerWarningAndPauseWithoutHidingCursor() = runBlocking {
        assertNotNull(CursorPathPlanner.detectSensitiveScreenReason("com.google.android.apps.nbu.paisa.user"))
        assertNotNull(CursorPathPlanner.detectSensitiveScreenReason(null, "Please enter OTP to continue"))
        assertNotNull(CursorPathPlanner.detectSensitiveScreenReason(null, null, isSecureWindow = true))

        var warningFired: String? = null
        var executedAny = false
        val result = CursorStepRunner.runPlan(
            steps = listOf(
                CursorActionStep(
                    id = "sec1",
                    actionType = CursorActionType.TAP,
                    label = "Tap UPI PIN",
                    targetText = "UPI PIN",
                    isSensitiveScreen = true,
                    sensitiveReason = "Google Pay (UPI)"
                )
            ),
            settings = CursorSettings(masterEnabled = true),
            isPaidPlan = true,
            isAdmin = false,
            isEmergencyCancelled = { false },
            onWarning = { warningFired = it },
            onExecuteStep = {
                executedAny = true
                VerifiedOutcomeType.VERIFIED_SUCCESS
            }
        )
        assertEquals(CursorTaskStatus.PAUSED_SENSITIVE, result.status)
        assertEquals("Google Pay (UPI)", warningFired)
        assertFalse(executedAny)
    }

    @Test
    fun riskyActionsAlwaysRequireExplicitConfirmationAndFreePlanIsBlocked() = runBlocking {
        listOf("Send WhatsApp", "Pay now", "Delete file", "Uninstall app", "Settings reset").forEach { label ->
            assertTrue("Risky action must require confirmation: $label", CursorPathPlanner.isRiskyAction(label))
        }

        val freeBlocked = CursorStepRunner.runPlan(
            steps = listOf(CursorActionStep(id = "p1", actionType = CursorActionType.TAP, label = "Open")),
            settings = CursorSettings(masterEnabled = true),
            isPaidPlan = false,
            isAdmin = false,
            isEmergencyCancelled = { false },
            onExecuteStep = { VerifiedOutcomeType.VERIFIED_SUCCESS }
        )
        assertEquals(CursorTaskStatus.DISABLED_OR_LOCKED, freeBlocked.status)

        val confirmNeeded = CursorStepRunner.runPlan(
            steps = listOf(
                CursorActionStep(id = "r1", actionType = CursorActionType.TAP, label = "Delete photo", explicitlyConfirmed = false)
            ),
            settings = CursorSettings(masterEnabled = true),
            isPaidPlan = true,
            isAdmin = false,
            isEmergencyCancelled = { false },
            onExecuteStep = { VerifiedOutcomeType.VERIFIED_SUCCESS }
        )
        assertEquals(CursorTaskStatus.AWAITING_CONFIRMATION, confirmNeeded.status)

        val confirmedOk = CursorStepRunner.runPlan(
            steps = listOf(
                CursorActionStep(id = "r2", actionType = CursorActionType.TAP, label = "Delete photo", explicitlyConfirmed = true)
            ),
            settings = CursorSettings(masterEnabled = true),
            isPaidPlan = false,
            isAdmin = true,
            isEmergencyCancelled = { false },
            onExecuteStep = { VerifiedOutcomeType.VERIFIED_SUCCESS }
        )
        assertEquals(CursorTaskStatus.COMPLETED, confirmedOk.status)
        assertEquals(1, confirmedOk.stepsExecuted)
    }
}
