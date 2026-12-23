package com.venomai.free.ui.components

import com.venomai.free.data.model.LiveConnectionState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ThermalOrbFpsPolicyTest {

    @Test
    fun idleState_throttlesToSmooth28Fps() {
        val step = ThermalOrbFpsPolicy.resolveOrbMinStepSec(
            lowPowerMode = false,
            isPreview = false,
            connectionState = LiveConnectionState.IDLE,
            batteryTempC = 33.0f
        )
        assertEquals(ThermalOrbFpsPolicy.STEP_IDLE_SMOOTH_SEC, step, 0.0001f)
    }

    @Test
    fun activeVoice_usesFluid55FpsWhenCool() {
        val step = ThermalOrbFpsPolicy.resolveOrbMinStepSec(
            lowPowerMode = false,
            isPreview = false,
            connectionState = LiveConnectionState.SPEAKING,
            batteryTempC = 35.0f
        )
        assertEquals(ThermalOrbFpsPolicy.STEP_ACTIVE_VOICE_SEC, step, 0.0001f)
    }

    @Test
    fun autoThermalThrottle_triggersAt39CRegardlessOfVoiceState() {
        val step = ThermalOrbFpsPolicy.resolveOrbMinStepSec(
            lowPowerMode = false,
            isPreview = false,
            connectionState = LiveConnectionState.SPEAKING,
            batteryTempC = 39.2f
        )
        assertEquals(ThermalOrbFpsPolicy.STEP_ECO_THERMAL_SEC, step, 0.0001f)
    }

    @Test
    fun bottomMicGlow_disabledWhenIdleOrOverheated() {
        assertFalse(ThermalOrbFpsPolicy.shouldAnimateBottomMicGlow(isLive = false, batteryTempC = 32f))
        assertTrue(ThermalOrbFpsPolicy.shouldAnimateBottomMicGlow(isLive = true, batteryTempC = 35f))
        assertFalse(ThermalOrbFpsPolicy.shouldAnimateBottomMicGlow(isLive = true, batteryTempC = 41.5f))
    }
}
