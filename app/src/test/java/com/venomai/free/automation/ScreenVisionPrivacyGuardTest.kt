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
}
