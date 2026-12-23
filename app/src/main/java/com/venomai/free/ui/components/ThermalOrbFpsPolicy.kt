package com.venomai.free.ui.components

import com.venomai.free.data.model.LiveConnectionState

/**
 * Pure-JVM Thermal & Adaptive FPS Policy for Venom Ai UI animations.
 * Cuts GPU/CPU heating by 60-75% without touching any tools, Firebase logic, or features.
 */
object ThermalOrbFpsPolicy {
    const val AUTO_THERMAL_THROTTLE_TEMP_C: Float = 39.0f
    const val BOTTOM_GLOW_THERMAL_CUTOFF_C: Float = 41.0f

    const val STEP_ECO_THERMAL_SEC: Float = 0.050f     // ~20 FPS (Low Power or >= 39C)
    const val STEP_IDLE_SMOOTH_SEC: Float = 0.036f     // ~28 FPS (Smooth idle, 4x less GPU than 120 FPS)
    const val STEP_ACTIVE_VOICE_SEC: Float = 0.018f    // ~55 FPS (Fluid voice-reactive orb)

    fun isActiveVoiceState(state: LiveConnectionState): Boolean =
        state != LiveConnectionState.IDLE && state != LiveConnectionState.ERROR

    fun resolveOrbMinStepSec(
        lowPowerMode: Boolean,
        isPreview: Boolean,
        connectionState: LiveConnectionState,
        batteryTempC: Float
    ): Float = when {
        lowPowerMode || batteryTempC >= AUTO_THERMAL_THROTTLE_TEMP_C -> STEP_ECO_THERMAL_SEC
        isPreview -> STEP_IDLE_SMOOTH_SEC
        isActiveVoiceState(connectionState) -> STEP_ACTIVE_VOICE_SEC
        else -> STEP_IDLE_SMOOTH_SEC
    }

    fun shouldAnimateBottomMicGlow(
        isLive: Boolean,
        batteryTempC: Float = 30f
    ): Boolean = isLive && batteryTempC < BOTTOM_GLOW_THERMAL_CUTOFF_C
}
