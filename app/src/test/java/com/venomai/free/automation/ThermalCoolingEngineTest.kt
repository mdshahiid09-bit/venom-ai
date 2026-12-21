package com.venomai.free.automation

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ThermalCoolingEngineTest {

    @Test
    fun classifySeverityMapsThresholdsAndThermalStatus() {
        assertEquals(ThermalSeverity.NORMAL, ThermalGuardEvaluator.classifySeverity(35f, 40f, 43f, 0))
        assertEquals(ThermalSeverity.WARM, ThermalGuardEvaluator.classifySeverity(40.2f, 40f, 43f, 0))
        assertEquals(ThermalSeverity.HOT, ThermalGuardEvaluator.classifySeverity(43.1f, 40f, 43f, 0))
        assertEquals(ThermalSeverity.CRITICAL, ThermalGuardEvaluator.classifySeverity(45.5f, 40f, 43f, 0))
        assertEquals(ThermalSeverity.CRITICAL, ThermalGuardEvaluator.classifySeverity(36f, 40f, 43f, 4))
    }

    @Test
    fun evaluateTransitionHandlesWarningCriticalAndRecoveryHysteresis() {
        assertEquals(
            ThermalEventType.WARNING,
            ThermalGuardEvaluator.evaluateTransition(ThermalSeverity.NORMAL, ThermalSeverity.WARM, 40.5f, 40f)
        )
        assertEquals(
            ThermalEventType.CRITICAL,
            ThermalGuardEvaluator.evaluateTransition(ThermalSeverity.HOT, ThermalSeverity.CRITICAL, 45f, 40f)
        )
        assertEquals(
            ThermalEventType.NONE,
            ThermalGuardEvaluator.evaluateTransition(ThermalSeverity.WARM, ThermalSeverity.NORMAL, 39.2f, 40f)
        )
        assertEquals(
            ThermalEventType.RECOVERY,
            ThermalGuardEvaluator.evaluateTransition(ThermalSeverity.WARM, ThermalSeverity.NORMAL, 38.0f, 40f)
        )
    }

    @Test
    fun cooldownPreventsAlertSpamAndAllowsAfterWindow() {
        assertTrue(ThermalGuardEvaluator.shouldFireAlert(0L, 1000L, 600_000L))
        assertFalse(ThermalGuardEvaluator.shouldFireAlert(1000L, 300_000L, 600_000L))
        assertTrue(ThermalGuardEvaluator.shouldFireAlert(1000L, 601_000L, 600_000L))
    }

    @Test
    fun formatHeadroomReportsUnavailableHonestly() {
        assertEquals("Unavailable", ThermalGuardEvaluator.formatHeadroom(null))
        assertEquals("Unavailable", ThermalGuardEvaluator.formatHeadroom(Float.NaN))
        assertEquals("0.85", ThermalGuardEvaluator.formatHeadroom(0.854f))
    }

    @Test
    fun decideLinuxStopActionNeverKillsActiveBuild() {
        assertEquals("disabled", ThermalGuardEvaluator.decideLinuxStopAction(false, true, false))
        assertEquals("idle", ThermalGuardEvaluator.decideLinuxStopAction(true, false, false))
        assertEquals("skipped_active_build", ThermalGuardEvaluator.decideLinuxStopAction(true, true, true))
        assertEquals("stop", ThermalGuardEvaluator.decideLinuxStopAction(true, true, false))
    }
}
