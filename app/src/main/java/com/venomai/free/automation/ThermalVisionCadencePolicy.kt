package com.venomai.free.automation

/**
 * Pure-JVM Thermal-Aware Adaptive Cadence Policy for Live Camera & Screen Vision.
 *
 * Balances buttery-smooth real-time vision (when phone is cool) with strict
 * battery/SoC thermal safety (progressive throttling >= 37.5C, safe pause >= 41.5C).
 * Zero Android imports — 100% JVM unit-testable.
 */
object ThermalVisionCadencePolicy {

    const val TEMP_WARM_C: Float = 37.5f
    const val TEMP_HOT_C: Float = 39.5f
    const val TEMP_CRITICAL_C: Float = 41.5f
    const val UI_SUMMARY_MIN_INTERVAL_MS: Long = 5_000L

    enum class ThermalTier { COOL, WARM, HOT, CRITICAL }

    data class CameraFrameConfig(
        val tier: ThermalTier,
        val shouldPause: Boolean,
        val minIntervalMs: Long,
        val maxDim: Int,
        val jpegQuality: Int
    )

    data class ScreenVisionConfig(
        val tier: ThermalTier,
        val shouldPause: Boolean,
        val nextDelayMs: Long,
        val maxDim: Int,
        val jpegQuality: Int
    )

    fun classifyTier(tempCelsius: Float, thermalPausedFlag: Boolean = false): ThermalTier {
        if (thermalPausedFlag) return ThermalTier.CRITICAL
        // 0f means temperature sensor not yet sampled -> treat safely as COOL
        if (tempCelsius <= 0f) return ThermalTier.COOL
        return when {
            tempCelsius >= TEMP_CRITICAL_C -> ThermalTier.CRITICAL
            tempCelsius >= TEMP_HOT_C -> ThermalTier.HOT
            tempCelsius >= TEMP_WARM_C -> ThermalTier.WARM
            else -> ThermalTier.COOL
        }
    }

    fun cameraConfig(
        tempCelsius: Float,
        thermalPausedFlag: Boolean = false,
        forcedCapture: Boolean = false
    ): CameraFrameConfig {
        val tier = classifyTier(tempCelsius, thermalPausedFlag)
        if (tier == ThermalTier.CRITICAL && !forcedCapture) {
            return CameraFrameConfig(
                tier = tier,
                shouldPause = true,
                minIntervalMs = 3_500L,
                maxDim = 512,
                jpegQuality = 58
            )
        }
        return when (tier) {
            ThermalTier.COOL -> CameraFrameConfig(
                tier = tier,
                shouldPause = false,
                minIntervalMs = if (forcedCapture) 350L else 750L,
                maxDim = if (forcedCapture) 896 else 768,
                jpegQuality = if (forcedCapture) 80 else 74
            )
            ThermalTier.WARM -> CameraFrameConfig(
                tier = tier,
                shouldPause = false,
                minIntervalMs = if (forcedCapture) 450L else 1_200L,
                maxDim = if (forcedCapture) 768 else 640,
                jpegQuality = if (forcedCapture) 74 else 66
            )
            ThermalTier.HOT -> CameraFrameConfig(
                tier = tier,
                shouldPause = false,
                minIntervalMs = if (forcedCapture) 700L else 2_000L,
                maxDim = 512,
                jpegQuality = 58
            )
            ThermalTier.CRITICAL -> CameraFrameConfig(
                tier = tier,
                shouldPause = false,
                minIntervalMs = 1_500L,
                maxDim = 512,
                jpegQuality = 58
            )
        }
    }

    fun screenVisionConfig(
        tempCelsius: Float,
        thermalPausedFlag: Boolean,
        unchangedStreak: Int,
        privacyStopped: Boolean = false
    ): ScreenVisionConfig {
        if (privacyStopped) {
            return ScreenVisionConfig(
                tier = classifyTier(tempCelsius, thermalPausedFlag),
                shouldPause = true,
                nextDelayMs = 4_000L,
                maxDim = 640,
                jpegQuality = 62
            )
        }
        val tier = classifyTier(tempCelsius, thermalPausedFlag)
        if (tier == ThermalTier.CRITICAL) {
            return ScreenVisionConfig(
                tier = tier,
                shouldPause = true,
                nextDelayMs = 6_000L,
                maxDim = 512,
                jpegQuality = 56
            )
        }
        val streak = unchangedStreak.coerceAtLeast(0)
        return when (tier) {
            ThermalTier.COOL -> ScreenVisionConfig(
                tier = tier,
                shouldPause = false,
                nextDelayMs = when {
                    streak == 0 -> 1_100L
                    streak == 1 -> 1_800L
                    streak == 2 -> 2_800L
                    else -> 4_000L
                },
                maxDim = 768,
                jpegQuality = 68
            )
            ThermalTier.WARM -> ScreenVisionConfig(
                tier = tier,
                shouldPause = false,
                nextDelayMs = when {
                    streak == 0 -> 1_600L
                    streak == 1 -> 2_600L
                    streak == 2 -> 4_000L
                    else -> 6_000L
                },
                maxDim = 640,
                jpegQuality = 62
            )
            ThermalTier.HOT -> ScreenVisionConfig(
                tier = tier,
                shouldPause = false,
                nextDelayMs = when {
                    streak == 0 -> 2_500L
                    streak == 1 -> 4_000L
                    streak == 2 -> 6_000L
                    else -> 8_500L
                },
                maxDim = 512,
                jpegQuality = 56
            )
            ThermalTier.CRITICAL -> ScreenVisionConfig(
                tier = tier,
                shouldPause = true,
                nextDelayMs = 6_000L,
                maxDim = 512,
                jpegQuality = 56
            )
        }
    }

    /**
     * Prevents flooding Gemini Live's clientContent with 2KB UI text dumps on every single scroll frame.
     * Sends UI summary immediately on app/window switch, or at most once every [UI_SUMMARY_MIN_INTERVAL_MS].
     */
    fun shouldInjectUiSummary(
        appChanged: Boolean,
        nowMs: Long,
        lastUiSummaryInjectedAtMs: Long
    ): Boolean = appChanged || (nowMs - lastUiSummaryInjectedAtMs) >= UI_SUMMARY_MIN_INTERVAL_MS
}
