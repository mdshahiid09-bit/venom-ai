package com.venomai.free.cursor

/**
 * Runtime state rendered by the click-through Live Visual AI Cursor overlay.
 */
enum class CursorState(val pillLabel: String) {
    IDLE("Ready"),
    THINKING("Thinking"),
    MOVING("Moving"),
    TAPPING("Tapping"),
    SCROLLING("Scrolling"),
    PAUSED("Paused"),
    WARNING("Protected")
}

/**
 * Idle visibility behaviour when Screen Vision and Cursor Master Toggle are both ON.
 */
enum class CursorIdleVisibility(val id: String, val label: String) {
    DIM_MINI("dim_mini", "Dim / Mini"),
    HIDE_WHEN_IDLE("hide_when_idle", "Hide when idle");

    companion object {
        fun fromId(raw: String?): CursorIdleVisibility =
            entries.firstOrNull { it.id.equals(raw, ignoreCase = true) } ?: DIM_MINI
    }
}

/**
 * Balanced Bezier glide duration presets.
 */
enum class CursorSpeedPreset(val id: String, val label: String, val glideDurationMs: Long) {
    FAST("fast", "Fast (200ms)", 200L),
    BALANCED("balanced", "Balanced (520ms)", 520L),
    SLOW_DEMO("slow_demo", "Slow Demo (850ms)", 850L);

    companion object {
        fun fromId(raw: String?): CursorSpeedPreset =
            entries.firstOrNull { it.id.equals(raw, ignoreCase = true) } ?: BALANCED
    }
}

/**
 * Local-only settings for Live Visual AI Cursor (zero Firebase dependency).
 * Sensitive-screen pause & risky-action confirmation are permanently enforced.
 */
data class CursorSettings(
    val masterEnabled: Boolean = false,
    val idleVisibility: CursorIdleVisibility = CursorIdleVisibility.DIM_MINI,
    val speedPreset: CursorSpeedPreset = CursorSpeedPreset.BALANCED,
    val motionTrailEnabled: Boolean = true,
    val tapRippleEnabled: Boolean = true,
    val statusPillEnabled: Boolean = true,
    val manualTouchAutoPause: Boolean = true
) {
    val bankingWarningLockedOn: Boolean get() = true
    val riskyActionConfirmLockedOn: Boolean get() = true
}

data class CursorPoint(val x: Float, val y: Float)

enum class CursorActionType {
    OBSERVE,
    TAP,
    SCROLL_DOWN,
    SCROLL_UP,
    TYPE_TEXT,
    BACK,
    HOME,
    WAIT
}

data class CursorActionStep(
    val id: String,
    val actionType: CursorActionType,
    val label: String,
    val targetText: String = "",
    val targetPoint: CursorPoint? = null,
    val usedVisionFallback: Boolean = false,
    val isSensitiveScreen: Boolean = false,
    val sensitiveReason: String = "",
    val isSecureWindow: Boolean = false,
    val explicitlyConfirmed: Boolean = false
)

enum class CursorTaskStatus {
    COMPLETED,
    PAUSED_EMERGENCY,
    PAUSED_SENSITIVE,
    AWAITING_CONFIRMATION,
    CAP_REACHED,
    FAILED,
    DISABLED_OR_LOCKED
}

data class CursorTaskResult(
    val status: CursorTaskStatus,
    val stepsExecuted: Int,
    val retriesUsed: Int,
    val message: String,
    val warnings: List<String> = emptyList()
)

data class CursorUiSnapshot(
    val visible: Boolean = false,
    val state: CursorState = CursorState.IDLE,
    val position: CursorPoint = CursorPoint(0f, 0f),
    val trailPoints: List<CursorPoint> = emptyList(),
    val rippleProgress: Float = 0f,
    val rippleCenter: CursorPoint? = null,
    val statusText: String = "Ready",
    val isDimMini: Boolean = true,
    val isWarningAlert: Boolean = false,
    val screenWidthPx: Int = 1080,
    val screenHeightPx: Int = 2400
)
