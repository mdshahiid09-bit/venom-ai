package com.venomai.free.automation

import org.junit.After
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class ScreenVisionPrivacyGuardTest {

    @Before
    @After
    fun resetGuard() {
        ScreenVisionPrivacyGuard.updateRemotePolicy(
            screenVisionEnabledGlobally = true,
            extraPackages = emptyList(),
            extraKeywords = emptyList()
        )
        ScreenVisionPrivacyGuard.userScreenVisionEnabled = true
        ScreenVisionPrivacyGuard.userManualOffLock = false
        ScreenVisionPrivacyGuard.pausedSensitiveApp = null
    }

    @Test
    fun detectSensitiveApp_blocksUpiAndIgnoresVenomAndNormalApps() {
        assertNotNull(ScreenVisionPrivacyGuard.detectSensitiveApp("com.google.android.apps.nbu.paisa.user"))
        assertNull(ScreenVisionPrivacyGuard.detectSensitiveApp("com.venomai.free"))
        assertNull(ScreenVisionPrivacyGuard.detectSensitiveApp("com.example.notes"))
        assertNull(ScreenVisionPrivacyGuard.detectSensitiveApp(""))
    }

    @Test
    fun isScreenVisionBlocked_respectsRemoteDisableAndManualToggle() {
        assertFalse(ScreenVisionPrivacyGuard.isScreenVisionBlocked())

        ScreenVisionPrivacyGuard.updateRemotePolicy(
            screenVisionEnabledGlobally = false,
            extraPackages = emptyList(),
            extraKeywords = emptyList()
        )
        assertTrue(ScreenVisionPrivacyGuard.isScreenVisionBlocked())
        assertTrue(ScreenVisionPrivacyGuard.blockReasonMessage().contains("owner runtime policy"))
    }

    @Test
    fun evaluateWatchGate_autoPausesOnScreenOffAndSensitiveApps() {
        val screenOffDecision = com.venomai.free.data.tools.ScreenVisionPolicyHelper.evaluateWatchGate(
            isDeviceLocked = true,
            sensitiveAppLabel = null,
            accessibilityRunning = true
        )
        assertFalse(screenOffDecision.allowed)
        assertTrue(screenOffDecision.shouldHideOverlay)
        assertTrue(screenOffDecision.shouldAutoPause)

        val sensitiveApps = listOf(
            "com.phonepe.app",
            "com.snapwork.hdfc",
            "com.x8bit.bitwarden",
            "com.google.android.apps.authenticator2"
        )
        for (pkg in sensitiveApps) {
            val label = ScreenVisionPrivacyGuard.detectSensitiveApp(pkg)
            assertNotNull("Expected sensitive detection for $pkg", label)
            val decision = com.venomai.free.data.tools.ScreenVisionPolicyHelper.evaluateWatchGate(
                isDeviceLocked = false,
                sensitiveAppLabel = label,
                accessibilityRunning = true
            )
            assertFalse(decision.allowed)
            assertTrue(decision.shouldHideOverlay)
            assertTrue(decision.shouldAutoPause)
        }

        val normalDecision = com.venomai.free.data.tools.ScreenVisionPolicyHelper.evaluateWatchGate(
            isDeviceLocked = false,
            sensitiveAppLabel = ScreenVisionPrivacyGuard.detectSensitiveApp("com.google.android.calculator"),
            accessibilityRunning = true
        )
        assertTrue(normalDecision.allowed)
        assertFalse(normalDecision.shouldHideOverlay)
        assertFalse(normalDecision.shouldAutoPause)
    }
}
