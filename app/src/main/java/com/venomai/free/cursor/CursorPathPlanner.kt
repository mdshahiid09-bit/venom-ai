package com.venomai.free.cursor

import com.venomai.free.automation.ScreenVisionPrivacyGuard
import kotlin.math.abs
import kotlin.math.hypot

/**
 * Pure-JVM planning, Bezier path interpolation, bounds clamping, and safety policy guards
 * for the Live Visual AI Cursor. Zero Android framework dependencies.
 */
object CursorPathPlanner {

    const val MAX_STEPS = 8
    const val MAX_RETRIES_PER_STEP = 2
    const val STEP_TIMEOUT_MS = 8_000L
    const val TASK_TIMEOUT_MS = 60_000L
    const val MIN_MARGIN_PX = 24f
    const val HUMAN_GLIDE_MIN_MS = 140L
    const val HUMAN_GLIDE_MAX_MS = 220L
    const val HUMAN_TAP_GESTURE_MS = 70L
    const val HUMAN_SCROLL_DRAG_MS = 240L
    const val HUMAN_VERIFY_SETTLE_MS = 140L
    // Strictly <= 0.80f to comply with Android 12-15 MAXIMUM_OBSCURING_OPACITY_FOR_TOUCH
    const val OVERLAY_MAX_SAFE_ALPHA = 0.78f

    private val emergencyStopPhrases = listOf(
        "ruko",
        "ruk jao",
        "rukjao",
        "stop",
        "pause",
        "bas karo",
        "bas",
        "cancel",
        "chhod do",
        "mat karo"
    )

    private val riskyKeywords = listOf(
        "send",
        "bhej",
        "bhejo",
        "pay",
        "payment",
        "transfer",
        "buy",
        "upi",
        "confirm pay",
        "delete",
        "remove",
        "erase",
        "uninstall",
        "factory reset",
        "settings reset",
        "reset all",
        "clear data",
        "format"
    )

    private val secureScreenKeywords = listOf(
        "enter otp",
        "one time password",
        "upi pin",
        "enter pin",
        "enter mpin",
        "cvv",
        "card number",
        "netbanking",
        "verify otp",
        "biometric",
        "password"
    )

    /**
     * Exact desktop-style arrow hotspot mapping: tip `(0, 0)` aligns 1:1 with real click `(tx, ty)`.
     */
    fun hotspotToCanvasOffset(targetX: Float, targetY: Float): CursorPoint =
        CursorPoint(targetX, targetY)

    /**
     * PRO / MAX + Verified Master Admin exclusive gate.
     */
    fun canAccessCursor(isPaidPlan: Boolean, isAdmin: Boolean): Boolean = isPaidPlan || isAdmin

    /**
     * Clamps any coordinate cleanly inside the visible screen bounds.
     */
    fun clampToBounds(
        point: CursorPoint,
        screenWidthPx: Int,
        screenHeightPx: Int,
        marginPx: Float = MIN_MARGIN_PX
    ): CursorPoint {
        val safeW = screenWidthPx.coerceAtLeast(100).toFloat()
        val safeH = screenHeightPx.coerceAtLeast(100).toFloat()
        val mX = marginPx.coerceIn(0f, safeW * 0.25f)
        val mY = marginPx.coerceIn(0f, safeH * 0.25f)
        return CursorPoint(
            x = point.x.coerceIn(mX, safeW - mX),
            y = point.y.coerceIn(mY, safeH - mY)
        )
    }

    /**
     * Computes a natural resting idle anchor in the lower-right safe zone.
     */
    fun defaultIdleAnchor(screenWidthPx: Int, screenHeightPx: Int): CursorPoint {
        return clampToBounds(
            CursorPoint(screenWidthPx * 0.86f, screenHeightPx * 0.72f),
            screenWidthPx,
            screenHeightPx
        )
    }

    /**
     * Safely remaps and clamps cursor position when device orientation or display size changes,
     * clearing any in-flight Bezier trail so the cursor never floats off-screen.
     */
    fun resetForOrientationChange(
        current: CursorPoint,
        oldWidthPx: Int,
        oldHeightPx: Int,
        newWidthPx: Int,
        newHeightPx: Int
    ): CursorUiSnapshot {
        val normX = if (oldWidthPx > 0) (current.x / oldWidthPx.toFloat()).coerceIn(0f, 1f) else 0.86f
        val normY = if (oldHeightPx > 0) (current.y / oldHeightPx.toFloat()).coerceIn(0f, 1f) else 0.72f
        val clamped = clampToBounds(
            CursorPoint(normX * newWidthPx, normY * newHeightPx),
            newWidthPx,
            newHeightPx
        )
        return CursorUiSnapshot(
            position = clamped,
            trailPoints = emptyList(),
            rippleProgress = 0f,
            rippleCenter = null,
            screenWidthPx = newWidthPx.coerceAtLeast(100),
            screenHeightPx = newHeightPx.coerceAtLeast(100)
        )
    }

    fun easeInOutCubic(tRaw: Float): Float {
        val t = tRaw.coerceIn(0f, 1f)
        return if (t < 0.5f) {
            4f * t * t * t
        } else {
            val f = -2f * t + 2f
            1f - (f * f * f) / 2f
        }
    }

    /**
     * Smooth human mouse easing with slight natural micro-overshoot before settling exactly at 1.0f.
     */
    fun easeHumanOvershoot(tRaw: Float): Float {
        val t = tRaw.coerceIn(0f, 1f)
        if (t == 0f || t == 1f) return t
        val c1 = 0.85f
        val c3 = c1 + 1f
        val tm1 = t - 1f
        return (1f + c3 * tm1 * tm1 * tm1 + c1 * tm1 * tm1).coerceIn(0f, 1.06f)
    }

    /**
     * Distance-scaled human mouse glide duration clamped to [180..280]ms for snappy Balanced speed.
     */
    fun computeHumanGlideDurationMs(
        start: CursorPoint,
        end: CursorPoint,
        baseDurationMs: Long = CursorSpeedPreset.BALANCED.glideDurationMs
    ): Long {
        if (baseDurationMs > HUMAN_GLIDE_MAX_MS) return baseDurationMs
        val dist = hypot(end.x - start.x, end.y - start.y)
        val scaled = HUMAN_GLIDE_MIN_MS + (dist / 12f).toLong()
        return scaled.coerceIn(HUMAN_GLIDE_MIN_MS, HUMAN_GLIDE_MAX_MS)
    }

    /**
     * Resolves safe, screen-clamped free cursor movement waypoints (zero accidental taps).
     */
    fun resolveFreeMoveWaypoints(
        command: String,
        current: CursorPoint,
        screenWidthPx: Int,
        screenHeightPx: Int
    ): List<CursorPoint> {
        val w = screenWidthPx.coerceAtLeast(200).toFloat()
        val h = screenHeightPx.coerceAtLeast(200).toFloat()
        fun pt(fx: Float, fy: Float) = clampToBounds(CursorPoint(w * fx, h * fy), screenWidthPx, screenHeightPx)

        val norm = command.trim().lowercase().replace(" ", "_")
        return when {
            norm in setOf("move_left", "left") -> listOf(
                clampToBounds(CursorPoint((current.x - w * 0.30f), current.y), screenWidthPx, screenHeightPx)
            )
            norm in setOf("move_right", "right") -> listOf(
                clampToBounds(CursorPoint((current.x + w * 0.30f), current.y), screenWidthPx, screenHeightPx)
            )
            norm in setOf("move_up", "up") -> listOf(
                clampToBounds(CursorPoint(current.x, (current.y - h * 0.25f)), screenWidthPx, screenHeightPx)
            )
            norm in setOf("move_down", "down") -> listOf(
                clampToBounds(CursorPoint(current.x, (current.y + h * 0.25f)), screenWidthPx, screenHeightPx)
            )
            norm in setOf("move_center", "center", "middle") -> listOf(pt(0.50f, 0.50f))
            norm in setOf("top_left", "move_top_left") -> listOf(pt(0.14f, 0.14f))
            norm in setOf("top_right", "move_top_right") -> listOf(pt(0.86f, 0.14f))
            norm in setOf("bottom_left", "move_bottom_left") -> listOf(pt(0.14f, 0.84f))
            norm in setOf("bottom_right", "move_bottom_right") -> listOf(pt(0.86f, 0.84f))
            norm in setOf("move_circle", "circle", "wave", "demo") -> listOf(
                pt(0.50f, 0.26f),
                pt(0.80f, 0.44f),
                pt(0.50f, 0.66f),
                pt(0.20f, 0.44f),
                pt(0.50f, 0.50f)
            )
            else -> emptyList()
        }
    }

    fun sampleQuadraticBezier(
        start: CursorPoint,
        control: CursorPoint,
        end: CursorPoint,
        tRaw: Float
    ): CursorPoint {
        val t = tRaw.coerceIn(0f, 1f)
        val u = 1f - t
        return CursorPoint(
            x = u * u * start.x + 2f * u * t * control.x + t * t * end.x,
            y = u * u * start.y + 2f * u * t * control.y + t * t * end.y
        )
    }

    fun sampleCubicBezier(
        start: CursorPoint,
        c1: CursorPoint,
        c2: CursorPoint,
        end: CursorPoint,
        tRaw: Float
    ): CursorPoint {
        val t = tRaw.coerceIn(0f, 1f)
        val u = 1f - t
        return CursorPoint(
            x = u * u * u * start.x +
                3f * u * u * t * c1.x +
                3f * u * t * t * c2.x +
                t * t * t * end.x,
            y = u * u * u * start.y +
                3f * u * u * t * c1.y +
                3f * u * t * t * c2.y +
                t * t * t * end.y
        )
    }

    /**
     * Generates a smooth, human-like clamped cubic Bezier glide path from [start] to [end].
     */
    fun buildGlidePath(
        start: CursorPoint,
        end: CursorPoint,
        screenWidthPx: Int,
        screenHeightPx: Int,
        steps: Int = 24
    ): List<CursorPoint> {
        val s = clampToBounds(start, screenWidthPx, screenHeightPx)
        val e = clampToBounds(end, screenWidthPx, screenHeightPx)
        val count = steps.coerceIn(2, 60)
        val dx = e.x - s.x
        val dy = e.y - s.y
        val dist = hypot(dx, dy).coerceAtLeast(1f)
        val arc = (dist * 0.14f).coerceIn(18f, 140f)
        val nx = -dy / dist
        val ny = dx / dist
        val c1 = clampToBounds(
            CursorPoint(s.x + dx * 0.30f + nx * arc, s.y + dy * 0.30f + ny * arc),
            screenWidthPx,
            screenHeightPx
        )
        val c2 = clampToBounds(
            CursorPoint(s.x + dx * 0.72f - nx * arc * 0.45f, s.y + dy * 0.72f - ny * arc * 0.45f),
            screenWidthPx,
            screenHeightPx
        )
        return (0..count).map { idx ->
            val rawT = idx.toFloat() / count.toFloat()
            val eased = if (idx == count) 1f else easeHumanOvershoot(rawT)
            val pt = if (abs(dist) < 2f) e else sampleCubicBezier(s, c1, c2, e, eased)
            clampToBounds(pt, screenWidthPx, screenHeightPx)
        }
    }

    fun isEmergencyStopCommand(utterance: String?): Boolean {
        val clean = utterance?.trim()?.lowercase().orEmpty()
        if (clean.isEmpty()) return false
        val tokens = clean.split(Regex("[^a-z0-9]+")).filter { it.isNotBlank() }
        if (tokens.size <= 4 && tokens.any { it == "ruko" || it == "stop" || it == "pause" || it == "cancel" }) {
            return true
        }
        return emergencyStopPhrases.any { phrase ->
            clean == phrase || clean.startsWith("$phrase ") || clean.endsWith(" $phrase")
        }
    }

    /**
     * Checks Banking / UPI / Password / OTP / FLAG_SECURE screens.
     * Reuses [ScreenVisionPrivacyGuard.detectSensitiveApp] so policies stay 100% unified.
     */
    fun detectSensitiveScreenReason(
        activeAppInfo: String?,
        screenTextSample: String? = null,
        isSecureWindow: Boolean = false
    ): String? {
        if (isSecureWindow) return "FLAG_SECURE protected screen"
        ScreenVisionPrivacyGuard.detectSensitiveApp(activeAppInfo)?.let { return it }
        val text = screenTextSample?.trim()?.lowercase().orEmpty()
        if (text.isNotEmpty()) {
            ScreenVisionPrivacyGuard.detectSensitiveApp(text)?.let { return it }
            secureScreenKeywords.firstOrNull { text.contains(it) }?.let { kw ->
                return "Sensitive screen ($kw)"
            }
        }
        return null
    }

    /**
     * Always enforces confirmation before Send, Pay, Transfer, Buy, Delete, Uninstall, or Settings Reset.
     */
    fun isRiskyAction(actionLabel: String?, targetText: String? = null): Boolean {
        val combined = "${actionLabel.orEmpty()} ${targetText.orEmpty()}".trim().lowercase()
        if (combined.isEmpty()) return false
        return riskyKeywords.any { kw -> combined.contains(kw) }
    }
}
