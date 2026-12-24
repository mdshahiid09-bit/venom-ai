package com.venomai.free.cursor

/**
 * Runtime state rendered by the click-through Live Visual AI Cursor overlay.
 */
enum class CursorState(val pillLabel: String) {
    IDLE("Ready"),
    THINKING("Thinking"),
    MOVING("Moving"),
    TAPPING("Clicking"),
    SCROLLING("Scrolling"),
    TYPING("Typing"),
    VERIFYING("Verifying"),
    YIELDING("Yielding · 3s"),
    PAUSED("Paused"),
    WARNING("Sensitive Screen")
}

enum class CursorControlBadge(val label: String) {
    IDLE("Standby"),
    VENOM_ACTIVE("Venom Active"),
    YIELDING("Yielding · 3s"),
    PAUSED("Paused"),
    SENSITIVE("Sensitive Screen")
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
    FAST("fast", "Fast (140ms)", 140L),
    BALANCED("balanced", "Balanced (180ms)", 180L),
    SLOW_DEMO("slow_demo", "Demo (420ms)", 420L);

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
    val statusPillEnabled: Boolean = false,
    val pureArrowOnly: Boolean = true,
    val showMissionPopup: Boolean = false,
    val manualTouchAutoPause: Boolean = true
) {
    val bankingWarningLockedOn: Boolean get() = true
    val riskyActionConfirmLockedOn: Boolean get() = true
}

data class CursorPoint(val x: Float, val y: Float)

enum class CursorActionType {
    OBSERVE,
    MOVE_TO,
    MOVE_CIRCLE,
    TAP,
    LONG_PRESS,
    SCROLL_DOWN,
    SCROLL_UP,
    SCROLL_LEFT,
    SCROLL_RIGHT,
    TYPE_TEXT,
    BACK,
    HOME,
    WAIT
}

enum class CursorTargetSource(val label: String) {
    UI_TREE("UI Tree"),
    VISION_FALLBACK("Vision Fallback"),
    EXPLICIT_COORDS("Coordinates"),
    ICON_HEURISTIC("Icon Heuristic")
}

/**
 * Pure-JVM snapshot of an AccessibilityNodeInfo element used by hybrid targeting.
 */
data class CursorUiNodeInfo(
    val text: String = "",
    val contentDescription: String = "",
    val viewId: String = "",
    val className: String = "",
    val isClickable: Boolean = false,
    val isEditable: Boolean = false,
    val isVisibleToUser: Boolean = true,
    val contextLabel: String = "",
    val left: Int = 0,
    val top: Int = 0,
    val right: Int = 0,
    val bottom: Int = 0
) {
    val width: Int get() = (right - left).coerceAtLeast(0)
    val height: Int get() = (bottom - top).coerceAtLeast(0)
    val center: CursorPoint get() = CursorPoint((left + right) / 2f, (top + bottom) / 2f)
    val area: Int get() = width * height
}

data class CursorResolvedTarget(
    val point: CursorPoint,
    val source: CursorTargetSource,
    val label: String,
    val confidence: Float
)

data class CursorResolutionResult(
    val target: CursorResolvedTarget? = null,
    val ambiguous: Boolean = false,
    val candidateCount: Int = 0,
    val candidateHints: List<String> = emptyList(),
    val reason: String = ""
)

data class CursorActionStep(
    val id: String,
    val actionType: CursorActionType,
    val label: String,
    val targetText: String = "",
    val targetPoint: CursorPoint? = null,
    val visionFallbackPoint: CursorPoint? = null,
    val usedVisionFallback: Boolean = false,
    val isSensitiveScreen: Boolean = false,
    val sensitiveReason: String = "",
    val isSecureWindow: Boolean = false,
    val explicitlyConfirmed: Boolean = false,
    val scrollCount: Int = 1,
    val submitAfterType: Boolean = false,
    val optionalWakeControls: Boolean = false,
    val isFirstNonAdPick: Boolean = false,
    val fallbackLabels: List<String> = emptyList(),
    val waitForResultsMs: Long = 0L,
    val errorCodeHint: String = ""
)

enum class CursorGestureOutcome {
    COMPLETED,
    CANCELLED,
    TIMEOUT,
    FAILED_START
}

enum class CursorTaskStatus {
    COMPLETED,
    PAUSED_EMERGENCY,
    PAUSED_SENSITIVE,
    AWAITING_CONFIRMATION,
    CAP_REACHED,
    TIMED_OUT,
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
    val controlBadge: CursorControlBadge = CursorControlBadge.IDLE,
    val position: CursorPoint = CursorPoint(0f, 0f),
    val trailPoints: List<CursorPoint> = emptyList(),
    val rippleProgress: Float = 0f,
    val rippleCenter: CursorPoint? = null,
    val statusText: String = "Ready",
    val yieldRemainingSec: Int = 0,
    val isDimMini: Boolean = true,
    val isWarningAlert: Boolean = false,
    val screenWidthPx: Int = 1080,
    val screenHeightPx: Int = 2400
)

/**
 * Live state rendered by the draggable, collapsible Floating Mission Control Popup.
 */
data class CursorMissionSnapshot(
    val visible: Boolean = false,
    val collapsed: Boolean = false,
    val foregroundApp: String = "Idle",
    val controlBadge: CursorControlBadge = CursorControlBadge.IDLE,
    val yieldRemainingSec: Int = 0,
    val cursorX: Int = 0,
    val cursorY: Int = 0,
    val currentAction: String = "Ready",
    val taskTitle: String = "No active task",
    val currentStep: Int = 0,
    val totalSteps: Int = CursorPathPlanner.MAX_STEPS,
    val completedCount: Int = 0,
    val pendingCount: Int = 0,
    val isPaused: Boolean = false,
    val historyLines: List<String> = emptyList()
)
