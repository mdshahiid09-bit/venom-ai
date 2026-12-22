package com.venomai.free.overlay.data

import androidx.compose.ui.graphics.Color
import com.venomai.free.overlay.OverlayState
import kotlinx.serialization.Serializable

enum class OverlaySheetHeight(val label: String, val minDp: Int, val maxDp: Int) {
    SMALL("Small", 310, 400),
    MEDIUM("Medium", 350, 470),
    LARGE("Large", 420, 560)
}

enum class OverlayWaveformType(val label: String) {
    BARS("Bars"),
    LINE("Line"),
    DOTS("Dots"),
    CIRCULAR("Circular")
}

@Serializable
data class StyleCustomization(
    val primaryColorHex: Long = 0xFF00E5FF,
    val secondaryColorHex: Long = 0xFF2979FF,
    val accentColorHex: Long = 0xFF39FF14,
    val glowIntensity: Float = 0.85f,
    val borderThicknessDp: Float = 1.8f,
    val cornerRadiusDp: Float = 32f,
    val sheetHeight: OverlaySheetHeight = OverlaySheetHeight.MEDIUM,
    val waveformType: OverlayWaveformType = OverlayWaveformType.BARS,
    val animationSpeed: Float = 1.0f,
    val backgroundDimEnabled: Boolean = true,
    val blurEnabled: Boolean = true,
    val customHints: List<String> = DEFAULT_HINTS,
    val showKeyboardButton: Boolean = true,
    val showCancelButton: Boolean = true,
    val showStopButton: Boolean = true,
    val showSettingsButton: Boolean = true,
    val showVoiceModeButton: Boolean = true,
    val autoDismissSeconds: Int = 6,
    val soundEnabled: Boolean = true,
    val hapticEnabled: Boolean = true
) {
    companion object {
        val DEFAULT_HINTS = listOf(
            "Try: \"Open YouTube\" or \"Search something\"",
            "Try: \"Look at my screen\" or \"Turn on torch\"",
            "Try: \"What's the weather\" or \"Set alarm 7 AM\""
        )
    }
}

@Serializable
data class OverlaySettings(
    val activeStyleId: String = "venom_neon",
    val savedPremiumStyleId: String? = null,
    val perStyleConfigs: Map<String, StyleCustomization> = emptyMap(),
    val continuousVoiceMode: Boolean = true,
    val showOnLockScreen: Boolean = false
) {
    fun configFor(styleId: String, fallback: StyleCustomization): StyleCustomization {
        return perStyleConfigs[styleId] ?: fallback
    }
}

data class OverlayActionCallbacks(
    val onDismiss: (reason: String) -> Unit = {},
    val onStopSession: () -> Unit = {},
    val onResumeSession: () -> Unit = {},
    val onMinimize: () -> Unit = {},
    val onToggleKeyboard: (enabled: Boolean) -> Unit = {},
    val onSubmitText: (String) -> Unit = {},
    val onOpenSettings: () -> Unit = {},
    val onToggleVoiceMode: () -> Unit = {},
    val onRetry: () -> Unit = {}
)

data class OverlayRenderParams(
    val state: OverlayState,
    val config: StyleCustomization,
    val voiceLevelProvider: () -> Float,
    val isKeyboardMode: Boolean,
    val isContinuousVoiceMode: Boolean,
    val isDemoMode: Boolean,
    val isSessionPaused: Boolean = false,
    val callbacks: OverlayActionCallbacks
)

data class OverlayStyle(
    val id: String,
    val name: String,
    val tagline: String,
    val isPremium: Boolean,
    val previewColors: List<Color>,
    val defaultConfig: StyleCustomization,
    val renderer: @androidx.compose.runtime.Composable (OverlayRenderParams) -> Unit
)
