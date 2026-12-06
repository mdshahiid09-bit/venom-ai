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

object ClayColors {
    val BgTop = Color(0xFFEEF1FB)
    val BgBottom = Color(0xFFDCE3F6)

    val BlobPink = Color(0x52F7C9DD)
    val BlobSky = Color(0x52BFE3FF)
    val BlobLavender = Color(0x52D3C8FF)

    val SurfaceWhite = Color(0xFFF8FAFF)
    val SurfaceSoft = Color(0xFFEEF3FD)
    val UserBubbleSky = Color(0xFFD7EEFF)
    val AssistantBubbleWhite = Color(0xFFFAFBFD)

    val ChipRunningYellow = Color(0xFFFEF08A)
    val ChipSuccessGreen = Color(0xFFBBF7D0)
    val ChipErrorPink = Color(0xFFFECDD3)

    val TextDark = Color(0xFF2B3350)
    val TextMuted = Color(0xFF5D6A8A)
    val AccentCyan = Color(0xFF5AD7F5)
    val AccentBlue = Color(0xFF5B7CFA)
    val ShadowDark = Color(0x366B7CA8)
    val HighlightLight = Color(0xE8FFFFFF)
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

            // 1. Outer soft shadows (inverted when pressed)
            drawIntoCanvas { canvas ->
                val darkPaint = Paint().apply {
                    isAntiAlias = true
                    color = darkShadowColor.toArgb()
                    maskFilter = BlurMaskFilter(blurPx, BlurMaskFilter.Blur.NORMAL)
                }
                val lightPaint = Paint().apply {
                    isAntiAlias = true
                    color = lightHighlightColor.toArgb()
                    maskFilter = BlurMaskFilter(blurPx * 0.9f, BlurMaskFilter.Blur.NORMAL)
                }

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

            // 2. Main puffy clay body fill
            drawRoundRect(
                brush = Brush.linearGradient(
                    colors = if (!isPressed) {
                        listOf(
                            blendColor(color, Color.White, 0.20f),
                            color,
                            blendColor(color, Color(0xFF7B8DB8), 0.10f)
                        )
                    } else {
                        listOf(
                            blendColor(color, Color(0xFF7B8DB8), 0.14f),
                            color,
                            blendColor(color, Color.White, 0.12f)
                        )
                    },
                    start = Offset.Zero,
                    end = Offset(size.width, size.height)
                ),
                cornerRadius = CornerRadius(radiusPx, radiusPx)
            )

            // 3. Inner bevels: top-left light + bottom-right soft shade (inverted when pressed)
            val bevelStroke = (depthPx * 0.32f).coerceIn(2f, 5f)
            drawRoundRect(
                brush = Brush.linearGradient(
                    colors = if (!isPressed) {
                        listOf(
                            Color.White.copy(alpha = 0.82f),
                            Color.Transparent,
                            Color(0x285A6C99)
                        )
                    } else {
                        listOf(
                            Color(0x385A6C99),
                            Color.Transparent,
                            Color.White.copy(alpha = 0.65f)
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
