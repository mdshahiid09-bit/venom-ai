package com.venomai.free.automation

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ThermalVisionCadencePolicyTest {

    @Test
    fun cameraConfig_isFastWhenCoolAndThrottlesOrPausesWhenHot() {
        val cool = ThermalVisionCadencePolicy.cameraConfig(tempCelsius = 34.0f)
        assertFalse(cool.shouldPause)
        assertEquals(750L, cool.minIntervalMs)
        assertEquals(768, cool.maxDim)

        val warm = ThermalVisionCadencePolicy.cameraConfig(tempCelsius = 38.2f)
        assertFalse(warm.shouldPause)
        assertEquals(1_200L, warm.minIntervalMs)
        assertEquals(640, warm.maxDim)

        val hot = ThermalVisionCadencePolicy.cameraConfig(tempCelsius = 40.5f)
        assertFalse(hot.shouldPause)
        assertEquals(2_000L, hot.minIntervalMs)
        assertEquals(512, hot.maxDim)

        val critical = ThermalVisionCadencePolicy.cameraConfig(tempCelsius = 42.0f)
        assertTrue(critical.shouldPause)
    }

    @Test
    fun screenVisionConfig_isSmoothWhenCoolAndRespectsThermalSafety() {
        val activeCool = ThermalVisionCadencePolicy.screenVisionConfig(35.0f, false, unchangedStreak = 0)
        assertFalse(activeCool.shouldPause)
        assertEquals(1_100L, activeCool.nextDelayMs)
        assertEquals(768, activeCool.maxDim)

        val idleCool = ThermalVisionCadencePolicy.screenVisionConfig(35.0f, false, unchangedStreak = 5)
        assertEquals(4_000L, idleCool.nextDelayMs)

        val hotActive = ThermalVisionCadencePolicy.screenVisionConfig(40.0f, false, unchangedStreak = 0)
        assertEquals(2_500L, hotActive.nextDelayMs)

        val critical = ThermalVisionCadencePolicy.screenVisionConfig(42.2f, false, unchangedStreak = 0)
        assertTrue(critical.shouldPause)
    }

    @Test
    fun uiSummaryRateLimiter_firesOnAppChangeOrFiveSecondInterval() {
        assertTrue(ThermalVisionCadencePolicy.shouldInjectUiSummary(appChanged = true, nowMs = 1000L, lastUiSummaryInjectedAtMs = 900L))
        assertFalse(ThermalVisionCadencePolicy.shouldInjectUiSummary(appChanged = false, nowMs = 3000L, lastUiSummaryInjectedAtMs = 1000L))
        assertTrue(ThermalVisionCadencePolicy.shouldInjectUiSummary(appChanged = false, nowMs = 6500L, lastUiSummaryInjectedAtMs = 1000L))
    }
}
