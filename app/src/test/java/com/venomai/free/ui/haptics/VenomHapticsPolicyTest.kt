package com.venomai.free.ui.haptics

import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class VenomHapticsPolicyTest {

    @After
    fun tearDown() {
        VenomHaptics.setEnabledForTest(true)
    }

    @Test
    fun `haptics defaults to enabled and toggles cleanly in memory`() {
        assertTrue(VenomHaptics.isEnabled())
        VenomHaptics.setEnabledForTest(false)
        assertFalse(VenomHaptics.isEnabled())
        assertFalse(VenomHaptics.enabledFlow.value)
        VenomHaptics.setEnabledForTest(true)
        assertTrue(VenomHaptics.isEnabled())
    }

    @Test
    fun `all haptic styles remain crisp short micro pulses`() {
        HapticStyle.entries.forEach { style ->
            assertTrue(
                "Style ${style.name} duration should stay crisp (<=25ms)",
                style.fallbackDurationMs in 5L..25L
            )
            assertTrue(
                "Style ${style.name} amplitude should be valid 1..255",
                style.fallbackAmplitude in 1..255
            )
        }
        assertTrue(HapticStyle.TICK.fallbackDurationMs < HapticStyle.REJECT.fallbackDurationMs)
        assertEquals(6, HapticStyle.entries.size)
    }
}
