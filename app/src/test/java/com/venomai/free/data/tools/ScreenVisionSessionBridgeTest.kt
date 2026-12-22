package com.venomai.free.data.tools

import com.venomai.free.overlay.edge.EdgeGlowStateGuard
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ScreenVisionSessionBridgeTest {

    @Test
    fun parseAction_handlesStartStopSleepAndStatusAliases() {
        assertEquals(ScreenVisionVoiceAction.START_WATCH, ScreenVisionPolicyHelper.parseAction("start_watch"))
        assertEquals(ScreenVisionVoiceAction.START_WATCH, ScreenVisionPolicyHelper.parseAction("wake_up"))
        assertEquals(ScreenVisionVoiceAction.STOP_WATCHING, ScreenVisionPolicyHelper.parseAction("stop_watching"))
        assertEquals(ScreenVisionVoiceAction.STOP_WATCHING, ScreenVisionPolicyHelper.parseAction("privacy_stop"))
        assertEquals(ScreenVisionVoiceAction.SLEEP, ScreenVisionPolicyHelper.parseAction("sleep"))
        assertEquals(ScreenVisionVoiceAction.STATUS, ScreenVisionPolicyHelper.parseAction("status"))
        assertEquals(ScreenVisionVoiceAction.UNKNOWN, ScreenVisionPolicyHelper.parseAction("bogus"))
    }

    @Test
    fun evaluateWatchGate_allowsNormalAppBlocksLockedAndAutoPausesBanking() {
        val allowed = ScreenVisionPolicyHelper.evaluateWatchGate(
            isDeviceLocked = false,
            sensitiveAppLabel = null,
            accessibilityRunning = true
        )
        assertTrue(allowed.allowed)
        assertFalse(allowed.shouldHideOverlay)
        assertFalse(allowed.shouldAutoPause)

        val locked = ScreenVisionPolicyHelper.evaluateWatchGate(
            isDeviceLocked = true,
            sensitiveAppLabel = null,
            accessibilityRunning = true
        )
        assertFalse(locked.allowed)
        assertTrue(locked.shouldHideOverlay)
        assertTrue(locked.shouldAutoPause)

        val banking = ScreenVisionPolicyHelper.evaluateWatchGate(
            isDeviceLocked = false,
            sensitiveAppLabel = "PhonePe (UPI)",
            accessibilityRunning = true
        )
        assertFalse(banking.allowed)
        assertTrue(banking.shouldHideOverlay)
        assertTrue(banking.shouldAutoPause)
        assertTrue(banking.reason.contains("PhonePe"))

        val noAcc = ScreenVisionPolicyHelper.evaluateWatchGate(
            isDeviceLocked = false,
            sensitiveAppLabel = null,
            accessibilityRunning = false
        )
        assertFalse(noAcc.allowed)
        assertTrue(noAcc.shouldHideOverlay)
        assertFalse(noAcc.shouldAutoPause)
    }

    @Test
    fun watchingPillAndBorderStateStaySynced() {
        assertTrue(EdgeGlowStateGuard.shouldShowWatchingPill(isPersistentScreenVision = true, isOverlayShowing = true))
        assertFalse(EdgeGlowStateGuard.shouldShowWatchingPill(isPersistentScreenVision = true, isOverlayShowing = false))
        assertFalse(EdgeGlowStateGuard.shouldShowWatchingPill(isPersistentScreenVision = false, isOverlayShowing = true))
        assertFalse(EdgeGlowStateGuard.shouldShowWatchingPill(isPersistentScreenVision = false, isOverlayShowing = false))
    }

    @Test
    fun preReadyAudioBufferCapsSafelyAndDrainsFifo() {
        val buffer = PreReadyAudioBuffer(maxBytes = 10)
        buffer.enqueue(byteArrayOf(1, 2, 3, 4))
        buffer.enqueue(byteArrayOf(5, 6, 7, 8))
        assertEquals(8, buffer.bufferedBytes())

        // Adding 5 bytes exceeds 10 -> oldest chunk [1,2,3,4] evicted, keeps [5,6,7,8] + [9,10,11,12,13] = 9 bytes
        buffer.enqueue(byteArrayOf(9, 10, 11, 12, 13))
        assertEquals(9, buffer.bufferedBytes())

        val drained = buffer.drainAll()
        assertEquals(2, drained.size)
        assertEquals(listOf<Byte>(5, 6, 7, 8), drained[0].toList())
        assertEquals(listOf<Byte>(9, 10, 11, 12, 13), drained[1].toList())
        assertEquals(0, buffer.bufferedBytes())
    }

    @Test
    fun googleSearchParityAndOnceOnlyPermissionPrompt() {
        assertTrue(ScreenVisionPolicyHelper.shouldEnableGoogleSearch(isFallbackRetry = false))
        assertFalse(ScreenVisionPolicyHelper.shouldEnableGoogleSearch(isFallbackRetry = true))

        val prompted = mutableSetOf<String>()
        assertTrue(ScreenVisionPolicyHelper.shouldPromptPermissionOnce("accessibility_screen_vision", prompted))
        assertFalse(ScreenVisionPolicyHelper.shouldPromptPermissionOnce("accessibility_screen_vision", prompted))
    }

    @Test
    fun screenshotErrorHelper_describesCodesRetriesOnlyRateLimitAndFormatsFallback() {
        assertTrue(ScreenCaptureErrorHelper.describeScreenshotError(ScreenCaptureErrorHelper.ERROR_SECURE_WINDOW).contains("FLAG_SECURE"))
        assertTrue(ScreenCaptureErrorHelper.describeScreenshotError(ScreenCaptureErrorHelper.ERROR_INTERVAL_TIME_SHORT).contains("rate-limited"))
        assertTrue(ScreenCaptureErrorHelper.describeScreenshotError(99).contains("99"))

        assertTrue(ScreenCaptureErrorHelper.shouldRetryScreenshotError(ScreenCaptureErrorHelper.ERROR_INTERVAL_TIME_SHORT))
        assertFalse(ScreenCaptureErrorHelper.shouldRetryScreenshotError(ScreenCaptureErrorHelper.ERROR_SECURE_WINDOW))
        assertFalse(ScreenCaptureErrorHelper.shouldRetryScreenshotError(ScreenCaptureErrorHelper.ERROR_NO_ACCESSIBILITY_ACCESS))

        val fallbackNote = ScreenCaptureErrorHelper.formatVisionFallbackNote("dynamic-vision-model")
        assertTrue(fallbackNote.contains("dynamic-vision-model"))
        assertTrue(fallbackNote.contains("Switched to vision-capable model"))

        val genericFallbackNote = ScreenCaptureErrorHelper.formatVisionFallbackNote("")
        assertTrue(genericFallbackNote.contains("a vision-capable model"))
        assertFalse(genericFallbackNote.contains("2.5"))

        val offPermHint = ScreenCaptureErrorHelper.buildGreetingVisionHint(
            isScreenLocked = false,
            accessibilityRunning = false,
            isScreenVisionBlocked = false,
            blockSummary = ""
        )
        assertTrue(offPermHint.contains("Accessibility Service permission is currently OFF"))
        assertTrue(offPermHint.contains("never call it a system error"))

        val blockedHint = ScreenCaptureErrorHelper.buildGreetingVisionHint(
            isScreenLocked = false,
            accessibilityRunning = true,
            isScreenVisionBlocked = true,
            blockSummary = "Screen Vision is OFF"
        )
        assertTrue(blockedHint.contains("paused/OFF"))
        assertTrue(blockedHint.contains("never call it a system error"))
    }

    @Test
    fun accessibilityStateAndActualErrorReportExposeExactCause() {
        val disabled = ScreenCaptureErrorHelper.describeAccessibilityState(
            isRunning = false,
            isEnabledInSettings = false
        )
        assertTrue(disabled.contains("PERMISSION_REQUIRED"))
        assertTrue(disabled.contains("turned OFF"))

        val unbound = ScreenCaptureErrorHelper.describeAccessibilityState(
            isRunning = false,
            isEnabledInSettings = true
        )
        assertTrue(unbound.contains("PERMISSION_DISCONNECTED"))
        assertTrue(unbound.contains("OFF and ON once"))

        val report = ScreenCaptureErrorHelper.formatActualVisionErrorReport(
            captureError = "FLAG_SECURE window (code 6)",
            liveSendError = "WebSocket rejected video frame",
            fallbackError = "HTTP 429 quota exceeded"
        )
        assertTrue(report.contains("screenshot=FLAG_SECURE window (code 6)"))
        assertTrue(report.contains("liveFrameSend=WebSocket rejected video frame"))
        assertTrue(report.contains("visionFallback=HTTP 429 quota exceeded"))
        assertTrue(report.contains("Tell the user this exact reason"))

        assertEquals("", ScreenCaptureErrorHelper.formatActualVisionErrorReport(null, "  ", null))
    }
}
