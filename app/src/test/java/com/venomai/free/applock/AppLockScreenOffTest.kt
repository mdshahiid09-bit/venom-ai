package com.venomai.free.applock

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AppLockScreenOffTest {

    private fun enabledFullAppConfig(timeout: AutoLockTimeout): AppLockConfig = AppLockConfig(
        enabled = true,
        hasRealPin = true,
        autoLockTimeout = timeout,
        lockedSections = setOf(AppLockSection.FULL_APP.id)
    )

    @Test
    fun screenOffTimeout_onlyLocksWhenScreenActuallyTurnsOff() {
        val cfg = enabledFullAppConfig(AutoLockTimeout.SCREEN_OFF)
        val now = 1_000_000L
        assertTrue(AppLockTimeoutPolicy.shouldLockOnScreenOff(cfg))
        assertFalse(
            AppLockTimeoutPolicy.shouldRelock(
                lastBackgroundedAtMs = now - 600_000L,
                config = cfg,
                nowMs = now,
                screenOffOccurred = false
            )
        )
        assertTrue(
            AppLockTimeoutPolicy.shouldRelock(
                lastBackgroundedAtMs = now - 500L,
                config = cfg,
                nowMs = now,
                screenOffOccurred = true
            )
        )
    }

    @Test
    fun screenOffTimeout_doesNotLockWhenDisabledNoPinOrFullAppExcluded() {
        assertFalse(
            AppLockTimeoutPolicy.shouldLockOnScreenOff(
                enabledFullAppConfig(AutoLockTimeout.SCREEN_OFF).copy(enabled = false)
            )
        )
        assertFalse(
            AppLockTimeoutPolicy.shouldLockOnScreenOff(
                enabledFullAppConfig(AutoLockTimeout.SCREEN_OFF).copy(hasRealPin = false)
            )
        )
        assertFalse(
            AppLockTimeoutPolicy.shouldLockOnScreenOff(
                enabledFullAppConfig(AutoLockTimeout.SCREEN_OFF).copy(
                    lockedSections = setOf(AppLockSection.CHATS.id)
                )
            )
        )
        assertFalse(
            AppLockTimeoutPolicy.shouldLockOnScreenOff(
                enabledFullAppConfig(AutoLockTimeout.ONE_MIN)
            )
        )
    }

    @Test
    fun immediateAndTimedModes_remainConsistent() {
        val now = 500_000L
        assertTrue(
            AppLockTimeoutPolicy.shouldRelock(
                lastBackgroundedAtMs = now - 10L,
                config = enabledFullAppConfig(AutoLockTimeout.IMMEDIATE),
                nowMs = now,
                screenOffOccurred = false
            )
        )
        assertFalse(
            AppLockTimeoutPolicy.shouldRelock(
                lastBackgroundedAtMs = now - 30_000L,
                config = enabledFullAppConfig(AutoLockTimeout.ONE_MIN),
                nowMs = now,
                screenOffOccurred = false
            )
        )
        assertTrue(
            AppLockTimeoutPolicy.shouldRelock(
                lastBackgroundedAtMs = now - 60_000L,
                config = enabledFullAppConfig(AutoLockTimeout.ONE_MIN),
                nowMs = now,
                screenOffOccurred = false
            )
        )
        assertTrue(
            AppLockTimeoutPolicy.shouldRelock(
                lastBackgroundedAtMs = 0L,
                config = enabledFullAppConfig(AutoLockTimeout.SCREEN_OFF),
                nowMs = now,
                screenOffOccurred = false
            )
        )
    }
}
