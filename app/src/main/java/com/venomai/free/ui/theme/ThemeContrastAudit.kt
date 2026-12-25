package com.venomai.free.ui.theme

import androidx.compose.ui.graphics.Color
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow

/**
 * Pure WCAG 2.1 contrast & semantic readability helpers used across all 12 UI/UX Design Studio themes.
 * Ensures zero invisible buttons, icons, labels, or card text in both Light and Dark design systems.
 */
object ThemeContrastAudit {

    private fun linearizeChannel(channel: Float): Double {
        val c = channel.toDouble().coerceIn(0.0, 1.0)
        return if (c <= 0.03928) c / 12.92 else ((c + 0.055) / 1.055).pow(2.4)
    }

    fun relativeLuminance(color: Color): Double =
        0.2126 * linearizeChannel(color.red) +
            0.7152 * linearizeChannel(color.green) +
            0.0722 * linearizeChannel(color.blue)

    fun contrastRatio(fg: Color, bg: Color): Double {
        val l1 = relativeLuminance(fg)
        val l2 = relativeLuminance(bg)
        val lighter = max(l1, l2)
        val darker = min(l1, l2)
        return (lighter + 0.05) / (darker + 0.05)
    }

    /**
     * Picks the highest-contrast readable ink color (dark obsidian or pure white) against `background`.
     */
    fun bestOnColor(background: Color): Color {
        val darkInk = Color(0xFF0A0F1E)
        val lightInk = Color(0xFFFFFFFF)
        return if (contrastRatio(darkInk, background) >= contrastRatio(lightInk, background)) darkInk else lightInk
    }

    /**
     * Returns `preferred` if it already meets `minRatio` contrast on `background`, otherwise
     * falls back to the highest-contrast safe ink color.
     */
    fun ensureReadableForeground(
        preferred: Color,
        background: Color,
        minRatio: Double = 4.5
    ): Color = if (contrastRatio(preferred, background) >= minRatio) preferred else bestOnColor(background)
}
