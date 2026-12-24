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
            val eased = easeInOutCubic(rawT)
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
