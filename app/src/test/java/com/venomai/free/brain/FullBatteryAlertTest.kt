package com.venomai.free.brain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class FullBatteryAlertTest {

    private fun makeSnapshot(
        batteryPercent: Int,
        isCharging: Boolean,
        chargeSource: String = if (isCharging) "AC Charger" else "Not charging"
    ) = DeviceHomeSnapshot(
        deviceModel = "Test Phone",
        androidVersion = "15",
        batteryPercent = batteryPercent,
        isCharging = isCharging,
        chargeSource = chargeSource,
        batteryTempC = 32.0f,
        powerSaveMode = false,
        ramUsedMb = 2000L,
        ramTotalMb = 8000L,
        storageFreeGb = 50f,
        storageTotalGb = 128f,
        networkStatus = "Wi-Fi",
        bluetoothOn = false,
        brightnessPercent = 50,
        mediaVolumePercent = 70,
        ringVolumePercent = 70,
        dndStatus = "OFF",
        isMusicPlaying = false,
        screenInteractive = true,
        accessibilityRunning = true,
        activeAppBrief = "Venom AI",
        installedUserAppsCount = 10,
        topInstalledApps = emptyList(),
        recentNotifications = emptyList(),
        latestNotificationKey = null,
        latestNotificationSummary = null
    )

    @Test
    fun triggersUpToThreeEscalatingGirlfriendRemindersThenStopsUntilUnplugged() {
        val state = ProactiveHomeState()
        val snapFull = makeSnapshot(batteryPercent = 100, isCharging = true)

        val first = DeviceHomeAwarenessEngine.evaluateProactiveAlert(
            snapshot = snapFull,
            state = state,
            nowMs = 10_000L,
            girlfriendModeActive = true
        )
        assertNotNull(first)
        assertEquals("FULL_BATTERY", first?.type)
        assertTrue(first?.promptDirective?.contains("Reminder 1/3") == true)
        assertTrue(first?.promptDirective?.contains("Girlfriend") == true)

        // Within 2-minute cooldown -> no duplicate
        val tooSoon = DeviceHomeAwarenessEngine.evaluateProactiveAlert(
            snapshot = snapFull,
            state = state,
            nowMs = 60_000L,
            girlfriendModeActive = true
        )
        assertNull(tooSoon)

        // After 2 min -> 2nd reminder
        val second = DeviceHomeAwarenessEngine.evaluateProactiveAlert(
            snapshot = snapFull,
            state = state,
            nowMs = 10_000L + 120_000L,
            girlfriendModeActive = true
        )
        assertNotNull(second)
        assertTrue(second?.promptDirective?.contains("Reminder 2/3") == true)

        // After another 2 min -> 3rd final strict warning
        val third = DeviceHomeAwarenessEngine.evaluateProactiveAlert(
            snapshot = snapFull,
            state = state,
            nowMs = 10_000L + 240_000L,
            girlfriendModeActive = true
        )
        assertNotNull(third)
        assertTrue(third?.promptDirective?.contains("Reminder 3/3") == true)

        // 4th attempt while still plugged in -> suppressed (max 3)
        val fourth = DeviceHomeAwarenessEngine.evaluateProactiveAlert(
            snapshot = snapFull,
            state = state,
            nowMs = 10_000L + 400_000L,
            girlfriendModeActive = true
        )
        assertNull(fourth)

        // Unplug resets counter so next full charge alerts again
        val unplugged = DeviceHomeAwarenessEngine.evaluateProactiveAlert(
            snapshot = makeSnapshot(batteryPercent = 100, isCharging = false),
            state = state,
            nowMs = 10_000L + 500_000L,
            girlfriendModeActive = true
        )
        assertNull(unplugged)
        assertEquals(0, state.fullBatteryReminderCount)
    }
}
