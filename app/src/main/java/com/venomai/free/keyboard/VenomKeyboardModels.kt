package com.venomai.free.keyboard

import androidx.compose.ui.graphics.Color
import kotlinx.serialization.Serializable

@Serializable
enum class KeyboardSpeedPreset(
    val label: String,
    val charDelayMs: Long,
    val wpmHint: String
) {
    GHOST_LIGHTNING("Ghost", 20L, "~500 WPM"),
    PRO_FAST("Pro Fast", 45L, "~220 WPM"),
    DEMO_REEL("Demo", 85L, "~115 WPM"),
    INSTANT("Instant", 0L, "Instant")
}

@Serializable
enum class KeyboardHeightPreset(
    val label: String,
    val keyHeightDp: Float
) {
    COMPACT("Compact", 40f),
    NORMAL("Normal", 46f),
    TALL("Tall", 52f)
}

@Serializable
enum class KeyboardGlowTheme(
    val label: String,
    val primaryHex: Long,
    val secondaryHex: Long,
    val trailHex: Long
) {
    VENOM_PRISM("Prism", 0xFF00E5FFL, 0xFF7C4DFFL, 0xFFFF007FL),
    CYAN_PULSE("Cyan", 0xFF00E5FFL, 0xFF2979FFL, 0xFF18FFFFL),
    VIOLET_NEON("Violet", 0xFFD500F9L, 0xFF7C4DFFL, 0xFFFF4081L),
    EMERALD_MATRIX("Emerald", 0xFF00E676L, 0xFF1DE9B6L, 0xFF76FF03L),
    SOLAR_GOLD("Gold", 0xFFFFD54FL, 0xFFFFB300L, 0xFFFF6D00L);

    val primary: Color get() = Color(primaryHex)
    val secondary: Color get() = Color(secondaryHex)
    val trail: Color get() = Color(trailHex)
}

enum class KeyboardLayer {
    ALPHA,
    SYMBOLS,
    SYMBOLS_EXTRA,
    EMOJI
}

enum class LiveTypeGateResult {
    ALLOWED,
    PLAN_REQUIRED,
    TOGGLE_OFF,
    IME_NOT_ACTIVE,
    PRIVACY_LOCKED,
    EMPTY_TEXT
}

@Serializable
data class VenomKeyboardSettings(
    val liveTypingEnabled: Boolean = true,
    val speedPreset: KeyboardSpeedPreset = KeyboardSpeedPreset.PRO_FAST,
    val heightPreset: KeyboardHeightPreset = KeyboardHeightPreset.NORMAL,
    val glowTheme: KeyboardGlowTheme = KeyboardGlowTheme.VENOM_PRISM,
    val showNumberRow: Boolean = true,
    val hapticsEnabled: Boolean = true,
    val keySoundEnabled: Boolean = false,
    val autoSend: Boolean = false
)

data class PressedTrailPoint(
    val keyId: String,
    val timestampMs: Long
)

data class VenomKeyboardLiveState(
    val isTyping: Boolean = false,
    val statusText: String = "",
    val currentWpm: Int = 0,
    val activeKeyId: String? = null,
    val activeKeyLabel: String? = null,
    val activeKeyIsDelete: Boolean = false,
    val activeKeySeq: Long = 0L,
    val trailPoints: List<PressedTrailPoint> = emptyList(),
    val meaningPreview: String? = null,
    val clipboardPreview: String? = null,
    val canUndo: Boolean = false,
    val isPrivacyLocked: Boolean = false,
    val imeActionLabel: String = "Enter",
    val imeActionCode: Int = 0
)

data class LiveTypeCommand(
    val text: String,
    val speedPreset: KeyboardSpeedPreset? = null,
    val replacePreviousChars: Int = 0,
    val meaningPreview: String? = null,
    val autoSendAfter: Boolean = false
)
