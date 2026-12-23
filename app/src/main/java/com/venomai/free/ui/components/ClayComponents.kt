package com.venomai.free.ui.components

import android.graphics.BlurMaskFilter
import android.graphics.Paint
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.venomai.free.ui.theme.VenomColors

object ClayColors {
    private val dark: Boolean get() = VenomColors.isDarkMode
    private val custom: Boolean get() = VenomColors.activeDesignTheme != com.venomai.free.data.model.UiDesignTheme.DEFAULT
    private val spec get() = VenomColors.activeDesignTheme.spec

    val BgTop: Color get() = when {
        custom -> spec.bgTop
        dark -> Color(0xFF0B1020)
        else -> Color(0xFFEEF1FB)
    }
    val BgBottom: Color get() = when {
        custom -> spec.bgBottom
        dark -> Color(0xFF121B33)
        else -> Color(0xFFDCE3F6)
    }

    val BlobPink: Color get() = when {
        custom -> spec.accentSecondary.copy(alpha = if (spec.isDark) 0.16f else 0.22f)
        dark -> Color(0x24EC4899)
        else -> Color(0x52F7C9DD)
    }
    val BlobSky: Color get() = when {
        custom -> spec.accentPrimary.copy(alpha = if (spec.isDark) 0.18f else 0.24f)
        dark -> Color(0x260EA5E9)
        else -> Color(0x52BFE3FF)
    }
    val BlobLavender: Color get() = when {
        custom -> spec.accentPrimary.copy(alpha = if (spec.isDark) 0.14f else 0.18f)
        dark -> Color(0x286366F1)
        else -> Color(0x52D3C8FF)
    }

    val SurfaceWhite: Color get() = when {
        custom -> spec.surface
        dark -> Color(0xFF18223A)
        else -> Color(0xFFF8FAFF)
    }
    val SurfaceSoft: Color get() = when {
        custom -> spec.surfaceSoft
        dark -> Color(0xFF141D32)
        else -> Color(0xFFEEF3FD)
    }
    val UserBubbleSky: Color get() = when {
        custom -> spec.accentPrimary.copy(alpha = if (spec.isDark) 0.26f else 0.18f)
        dark -> Color(0xFF1B3358)
        else -> Color(0xFFD7EEFF)
    }
    val AssistantBubbleWhite: Color get() = when {
        custom -> spec.surface
        dark -> Color(0xFF1A2540)
        else -> Color(0xFFFAFBFD)
    }

    val ChipRunningYellow: Color get() = if (dark) Color(0xFF3E3110) else Color(0xFFFEF08A)
    val ChipSuccessGreen: Color get() = if (dark) Color(0xFF123627) else Color(0xFFBBF7D0)
    val ChipErrorPink: Color get() = if (dark) Color(0xFF421724) else Color(0xFFFECDD3)

    val TextDark: Color get() = when {
        custom -> spec.textPrimary
        dark -> Color(0xFFF1F5FF)
        else -> Color(0xFF2B3350)
    }
    val TextMuted: Color get() = when {
        custom -> spec.textSecondary
        dark -> Color(0xFFA3B4D9)
        else -> Color(0xFF5D6A8A)
    }
    val AccentCyan: Color get() = when {
        custom -> spec.accentSecondary
        dark -> Color(0xFF38BDF8)
        else -> Color(0xFF5AD7F5)
    }
    val AccentBlue: Color get() = when {
        custom -> spec.accentPrimary
        dark -> Color(0xFF7B93FF)
        else -> Color(0xFF5B7CFA)
    }
    val ShadowDark: Color get() = if (dark) Color(0x88040812) else Color(0x366B7CA8)
    val HighlightLight: Color get() = if (dark) Color(0x244B6399) else Color(0xE8FFFFFF)
}

/**
 * Reusable 3D Claymorphism renderer taking color, corner radius, depth, and pressed state.
 * Outer bottom-right soft dark shadow + outer top-left light highlight,
 * plus inner top-left highlight bevel + inner bottom-right soft shade.
 * When pressed = true, outer & inner shading invert so the clay surface sinks inward.
 */
class ClayDrawable(
    val color: Color,
    val cornerRadius: Dp = 28.dp,
    val depth: Dp = 10.dp,
    val isPressed: Boolean = false
) {
    fun draw(scope: DrawScope) {
        with(scope) {
            val radiusPx = cornerRadius.toPx().coerceAtMost(size.minDimension / 2f)
            val depthPx = depth.toPx()
            val blurPx = (depthPx * 1.45f).coerceAtLeast(4f)

            val darkShadowColor = ClayColors.ShadowDark
            val lightHighlightColor = ClayColors.HighlightLight

            // 1. Outer soft shadows (reuses cached BlurMaskFilter -> zero per-frame native allocations)
            drawIntoCanvas { canvas ->
                val darkPaint = ClayBlurCache.obtainPaint(darkShadowColor.toArgb(), blurPx)
                val lightPaint = ClayBlurCache.obtainPaint(lightHighlightColor.toArgb(), blurPx * 0.9f)

                val shift = if (isPressed) depthPx * 0.35f else depthPx * 0.72f
                if (!isPressed) {
                    // Bottom-right soft dark shadow
                    canvas.nativeCanvas.drawRoundRect(
                        shift,
                        shift,
                        size.width + shift,
                        size.height + shift,
                        radiusPx,
                        radiusPx,
                        darkPaint
                    )
                    // Top-left soft white glow
                    canvas.nativeCanvas.drawRoundRect(
                        -shift * 0.8f,
                        -shift * 0.8f,
                        size.width - shift * 0.8f,
                        size.height - shift * 0.8f,
                        radiusPx,
                        radiusPx,
                        lightPaint
                    )
                } else {
                    // Pressed inward subtle rim
                    canvas.nativeCanvas.drawRoundRect(
                        shift * 0.4f,
                        shift * 0.4f,
                        size.width + shift * 0.4f,
                        size.height + shift * 0.4f,
                        radiusPx,
                        radiusPx,
                        lightPaint
                    )
                }
            }

            val isDark = VenomColors.isDarkMode
            val topLightTint = if (isDark) Color(0xFF334770) else Color.White
            val bottomShadeTint = if (isDark) Color(0xFF070B16) else Color(0xFF7B8DB8)
            val topHighlightRatio = if (isDark) 0.14f else 0.20f

            // 2. Main puffy clay body fill
            drawRoundRect(
                brush = Brush.linearGradient(
                    colors = if (!isPressed) {
                        listOf(
                            blendColor(color, topLightTint, topHighlightRatio),
                            color,
                            blendColor(color, bottomShadeTint, 0.12f)
                        )
                    } else {
                        listOf(
                            blendColor(color, bottomShadeTint, 0.16f),
                            color,
                            blendColor(color, topLightTint, 0.10f)
                        )
                    },
                    start = Offset.Zero,
                    end = Offset(size.width, size.height)
                ),
                cornerRadius = CornerRadius(radiusPx, radiusPx)
            )

            // 3. Inner bevels: top-left light + bottom-right soft shade (inverted when pressed)
            val bevelStroke = (depthPx * 0.32f).coerceIn(2f, 5f)
            val bevelLight = if (isDark) Color.White.copy(alpha = 0.16f) else Color.White.copy(alpha = 0.82f)
            val bevelLightPressed = if (isDark) Color.White.copy(alpha = 0.12f) else Color.White.copy(alpha = 0.65f)
            val bevelDark = if (isDark) Color(0x55040812) else Color(0x285A6C99)
            drawRoundRect(
                brush = Brush.linearGradient(
                    colors = if (!isPressed) {
                        listOf(
                            bevelLight,
                            Color.Transparent,
                            bevelDark
                        )
                    } else {
                        listOf(
                            bevelDark,
                            Color.Transparent,
                            bevelLightPressed
                        )
                    },
                    start = Offset.Zero,
                    end = Offset(size.width, size.height)
                ),
                topLeft = Offset(bevelStroke / 2f, bevelStroke / 2f),
                size = Size(
                    (size.width - bevelStroke).coerceAtLeast(1f),
                    (size.height - bevelStroke).coerceAtLeast(1f)
                ),
                cornerRadius = CornerRadius(radiusPx, radiusPx),
                style = Stroke(width = bevelStroke)
            )
        }
    }

    private fun blendColor(base: Color, target: Color, ratio: Float): Color {
        val inv = 1f - ratio
        return Color(
            red = (base.red * inv + target.red * ratio).coerceIn(0f, 1f),
            green = (base.green * inv + target.green * ratio).coerceIn(0f, 1f),
            blue = (base.blue * inv + target.blue * ratio).coerceIn(0f, 1f),
            alpha = base.alpha
        )
    }
}

fun Modifier.claySurface(
    color: Color = ClayColors.SurfaceWhite,
    cornerRadius: Dp = 28.dp,
    depth: Dp = 9.dp,
    isPressed: Boolean = false
): Modifier = this.drawBehind {
    ClayDrawable(
        color = color,
        cornerRadius = cornerRadius,
        depth = depth,
        isPressed = isPressed
    ).draw(this)
}

@Composable
fun ClayPastelBackground(
    modifier: Modifier = Modifier,
    content: @Composable BoxScope.() -> Unit
) {
    Box(
        modifier = modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    colors = listOf(ClayColors.BgTop, ClayColors.BgBottom)
                )
            )
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val w = size.width
            val h = size.height

            // Soft Pink blurred pastel orb (top-left)
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(ClayColors.BlobPink, Color.Transparent),
                    center = Offset(w * 0.16f, h * 0.14f),
                    radius = w * 0.62f
                ),
                radius = w * 0.62f,
                center = Offset(w * 0.16f, h * 0.14f)
            )

            // Soft Sky Blue blurred pastel orb (mid-right)
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(ClayColors.BlobSky, Color.Transparent),
                    center = Offset(w * 0.88f, h * 0.44f),
                    radius = w * 0.66f
                ),
                radius = w * 0.66f,
                center = Offset(w * 0.88f, h * 0.44f)
            )

            // Soft Lavender blurred pastel orb (bottom-left)
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(ClayColors.BlobLavender, Color.Transparent),
                    center = Offset(w * 0.24f, h * 0.84f),
                    radius = w * 0.68f
                ),
                radius = w * 0.68f,
                center = Offset(w * 0.24f, h * 0.84f)
            )
        }
        content()
    }
}

private object ClayBlurCache {
    private val filterCache = java.util.concurrent.ConcurrentHashMap<Int, BlurMaskFilter>()
    private val paintCache = java.util.concurrent.ConcurrentHashMap<Long, Paint>()

    fun obtainPaint(colorArgb: Int, blurPx: Float): Paint {
        val quantizedBlur = blurPx.toInt().coerceIn(4, 120)
        val key = (colorArgb.toLong() shl 16) xor quantizedBlur.toLong()
        return paintCache.getOrPut(key) {
            val filter = filterCache.getOrPut(quantizedBlur) {
                BlurMaskFilter(quantizedBlur.toFloat(), BlurMaskFilter.Blur.NORMAL)
            }
            Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = colorArgb
                maskFilter = filter
            }
        }
    }
}
