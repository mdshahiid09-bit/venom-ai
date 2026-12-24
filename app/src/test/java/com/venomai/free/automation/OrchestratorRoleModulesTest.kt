package com.venomai.free.automation

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class OrchestratorRoleModulesTest {

    @Test
    fun errorRecovery_capsRetriesAndStopsOnPermissionErrors() {
        assertTrue(TaskErrorRecoveryModule.shouldRetry(0, VerifiedOutcomeType.FAILED))
        assertTrue(TaskErrorRecoveryModule.shouldRetry(1, VerifiedOutcomeType.FAILED))
        assertFalse(TaskErrorRecoveryModule.shouldRetry(2, VerifiedOutcomeType.FAILED))
        assertFalse(TaskErrorRecoveryModule.shouldRetry(0, VerifiedOutcomeType.NEEDS_PERMISSION))
        assertEquals(450L, TaskErrorRecoveryModule.backoffMs(0))
        assertEquals(900L, TaskErrorRecoveryModule.backoffMs(1))
    }

    @Test
    fun errorRecovery_classifiesPermissionAndOsRestrictions() {
        assertEquals(
            VerifiedOutcomeType.NEEDS_PERMISSION,
            TaskErrorRecoveryModule.classifyError("SecurityException: permission not granted")
        )
        assertEquals(
            VerifiedOutcomeType.RESTRICTED_BY_OS,
            TaskErrorRecoveryModule.classifyError("Action restricted on Android 10+")
        )
        assertEquals(
            VerifiedOutcomeType.FAILED,
            TaskErrorRecoveryModule.classifyError("Camera busy")
        )
    }

    @Test
    fun securityGuard_flagsOsRestrictedSilentTogglesOnAndroid10Plus() {
        assertTrue(TaskSecurityGuard.isSilentToggleBlockedByOs("toggle_airplane_mode", 33))
        assertTrue(TaskSecurityGuard.isSilentToggleBlockedByOs("toggle_gps", 29))
        assertFalse(TaskSecurityGuard.isSilentToggleBlockedByOs("set_torch", 33))
    }

    @Test
    fun hardwareSnapshot_formatsConciseContextLine() {
        val snap = DeviceHardwareTruthSnapshot(
            isTorchOn = true,
            batteryPercent = 82,
            isCharging = true,
            mediaVolumePercent = 50,
            ringerMode = "NORMAL",
            isDndOn = false,
            isWifiOn = true,
            isBluetoothOn = false,
            isScreenOn = true,
            isMusicActive = false
        )
        val line = snap.toContextLine()
        assertTrue(line.contains("torch=ON"))
        assertTrue(line.contains("battery=82%+charging"))
        assertTrue(line.contains("volume=50%"))
        assertTrue(line.contains("dnd=OFF"))
    }
}
