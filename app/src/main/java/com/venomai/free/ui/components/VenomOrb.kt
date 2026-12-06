package com.venomai.free.ui.components

import android.graphics.BlurMaskFilter
import android.graphics.Paint
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.venomai.free.data.model.LiveConnectionState

@Composable
fun VenomOrb(
    connectionState: LiveConnectionState,
    inputAmplitude: Float,
    outputAmplitude: Float,
    onTap: () -> Unit,
    modifier: Modifier = Modifier,
    orbSize: Dp = 230.dp
) {
    val voiceAmp = when (connectionState) {
        LiveConnectionState.SPEAKING -> outputAmplitude.coerceAtLeast(0.12f)
        LiveConnectionState.LISTENING, LiveConnectionState.INTERRUPTED -> inputAmplitude.coerceAtLeast(0.05f)
        LiveConnectionState.THINKING, LiveConnectionState.CONNECTING, LiveConnectionState.RECONNECTING -> 0.16f
        else -> 0f
    }

    val smoothAmp by animateFloatAsState(
        targetValue = voiceAmp,
        animationSpec = spring(dampingRatio = 0.52f, stiffness = 210f),
        label = "clayAmp"
    )

    // Three distinct pastel 3D clay palettes for Listening, Thinking, Speaking (default #5AD7F5 -> #5B7CFA)
    val topColor by animateColorAsState(
        targetValue = when (connectionState) {
            LiveConnectionState.LISTENING, LiveConnectionState.INTERRUPTED -> Color(0xFF6CE5F5)
            LiveConnectionState.THINKING, LiveConnectionState.CONNECTING, LiveConnectionState.RECONNECTING -> Color(0xFFD2C4FF)
            LiveConnectionState.SPEAKING -> Color(0xFFFFB8D9)
            LiveConnectionState.ERROR -> Color(0xFFFFA8B8)
            LiveConnectionState.IDLE -> Color(0xFF5AD7F5)
        },
        animationSpec = tween(550),
        label = "clayTop"
    )

    val bottomColor by animateColorAsState(
        targetValue = when (connectionState) {
            LiveConnectionState.LISTENING, LiveConnectionState.INTERRUPTED -> Color(0xFF5B7CFA)
            LiveConnectionState.THINKING, LiveConnectionState.CONNECTING, LiveConnectionState.RECONNECTING -> Color(0xFF7E8DF8)
            LiveConnectionState.SPEAKING -> Color(0xFF9C7CF8)
            LiveConnectionState.ERROR -> Color(0xFFF05A78)
            LiveConnectionState.IDLE -> Color(0xFF5B7CFA)
        },
        animationSpec = tween(550),
        label = "clayBottom"
    )

    val infinite = rememberInfiniteTransition(label = "clayBreath")
    val breath by infinite.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 2600, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "breathVal"
    )

    val interaction = remember { MutableInteractionSource() }

    Box(
        modifier = modifier
            .size(orbSize)
            .clickable(
                interactionSource = interaction,
                indication = null,
                onClick = onTap
            ),
        contentAlignment = Alignment.Center
    ) {
        Canvas(modifier = Modifier.size(orbSize)) {
            val w = size.width
            val h = size.height
            val floatOffsetY = (0.5f - breath) * 10f - (smoothAmp * 8f)
            val ballCenter = Offset(w / 2f, h * 0.44f + floatOffsetY)
            val baseRadius = (size.minDimension * 0.38f)

            // Organic clay squash & stretch driven by voice level + gentle breathing
            val scaleX = 1f + (smoothAmp * 0.14f) + (breath * 0.025f)
            val scaleY = 1f - (smoothAmp * 0.06f) + ((1f - breath) * 0.025f) + (smoothAmp * 0.11f)

            // 1. Soft ground shadow underneath the clay ball (scales with orb)
            val shadowWidth = baseRadius * (1.55f + smoothAmp * 0.25f - breath * 0.08f)
            val shadowHeight = baseRadius * 0.34f
            val shadowY = h * 0.88f

            drawIntoCanvas { canvas ->
                val shadowPaint = Paint().apply {
                    isAntiAlias = true
                    color = bottomColor.copy(alpha = 0.26f).toArgb()
                    maskFilter = BlurMaskFilter(26f, BlurMaskFilter.Blur.NORMAL)
                }
                canvas.nativeCanvas.drawOval(
                    w / 2f - shadowWidth / 2f,
                    shadowY - shadowHeight / 2f,
                    w / 2f + shadowWidth / 2f,
                    shadowY + shadowHeight / 2f,
                    shadowPaint
                )
            }

            // 2. 3D Clay Sphere with Squash & Stretch
            scale(scaleX = scaleX, scaleY = scaleY, pivot = ballCenter) {
                // Soft outer ambient clay glow
                drawIntoCanvas { canvas ->
                    val glowPaint = Paint().apply {
                        isAntiAlias = true
                        color = bottomColor.copy(alpha = 0.30f).toArgb()
                        maskFilter = BlurMaskFilter(36f, BlurMaskFilter.Blur.NORMAL)
                    }
                    canvas.nativeCanvas.drawCircle(
                        ballCenter.x + 10f,
                        ballCenter.y + 16f,
                        baseRadius * 0.98f,
                        glowPaint
                    )
                }

                // Main 3D radial gradient sphere (#5AD7F5 -> #5B7CFA)
                val lightOrigin = Offset(
                    ballCenter.x - baseRadius * 0.32f,
                    ballCenter.y - baseRadius * 0.34f
                )
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(
                            Color.White.copy(alpha = 0.82f),
                            topColor,
                            bottomColor,
                            bottomColor.copy(alpha = 0.96f)
                        ),
                        center = lightOrigin,
                        radius = baseRadius * 1.48f
                    ),
                    radius = baseRadius,
                    center = ballCenter
                )

                // Soft bottom-right inner rim bounce light for 3D clay fullness
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(
                            Color.Transparent,
                            Color.Transparent,
                            Color.White.copy(alpha = 0.26f)
                        ),
                        center = Offset(ballCenter.x - baseRadius * 0.15f, ballCenter.y - baseRadius * 0.15f),
                        radius = baseRadius * 1.05f
                    ),
                    radius = baseRadius,
                    center = ballCenter
                )

                // Top-left glossy soft white clay highlight patch
                val spotW = baseRadius * 0.44f
                val spotH = baseRadius * 0.26f
                drawOval(
                    brush = Brush.radialGradient(
                        colors = listOf(
                            Color.White.copy(alpha = 0.88f),
                            Color.White.copy(alpha = 0.25f),
                            Color.Transparent
                        ),
                        center = Offset(
                            ballCenter.x - baseRadius * 0.34f,
                            ballCenter.y - baseRadius * 0.38f
                        ),
                        radius = spotW * 0.7f
                    ),
                    topLeft = Offset(
                        ballCenter.x - baseRadius * 0.56f,
                        ballCenter.y - baseRadius * 0.52f
                    ),
                    size = Size(spotW, spotH)
                )
            }
        }
    }
}
