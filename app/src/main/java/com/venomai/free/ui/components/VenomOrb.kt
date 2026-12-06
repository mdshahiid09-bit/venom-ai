package com.venomai.free.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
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
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.venomai.free.data.model.LiveConnectionState
import com.venomai.free.ui.theme.VenomColors
import kotlin.math.cos
import kotlin.math.sin

@Composable
fun VenomOrb(
    connectionState: LiveConnectionState,
    inputAmplitude: Float,
    outputAmplitude: Float,
    onTap: () -> Unit,
    modifier: Modifier = Modifier,
    orbSize: Dp = 220.dp
) {
    val activeAmp = when (connectionState) {
        LiveConnectionState.SPEAKING -> outputAmplitude.coerceAtLeast(0.14f)
        LiveConnectionState.LISTENING -> inputAmplitude.coerceAtLeast(0.05f)
        LiveConnectionState.THINKING, LiveConnectionState.CONNECTING -> 0.20f
        else -> 0f
    }

    val smoothAmp by animateFloatAsState(
        targetValue = activeAmp,
        animationSpec = spring(dampingRatio = 0.72f, stiffness = 190f),
        label = "orbAmplitude"
    )

    // Distinct colors for Listening, Thinking, Speaking, Error, Idle
    val primaryColor by animateColorAsState(
        targetValue = when (connectionState) {
            LiveConnectionState.LISTENING -> VenomColors.CyanAccent
            LiveConnectionState.THINKING, LiveConnectionState.CONNECTING -> VenomColors.VioletAccent
            LiveConnectionState.SPEAKING -> Color(0xFF7CF7FF)
            LiveConnectionState.ERROR -> VenomColors.CrimsonAccent
            LiveConnectionState.IDLE -> VenomColors.CyanAccent.copy(alpha = 0.72f)
        },
        animationSpec = tween(480),
        label = "orbPrimary"
    )

    val secondaryColor by animateColorAsState(
        targetValue = when (connectionState) {
            LiveConnectionState.LISTENING -> VenomColors.EmeraldAccent
            LiveConnectionState.THINKING, LiveConnectionState.CONNECTING -> VenomColors.CyanAccent
            LiveConnectionState.SPEAKING -> VenomColors.VioletAccent
            LiveConnectionState.ERROR -> Color(0xFFFF8A65)
            LiveConnectionState.IDLE -> VenomColors.VioletAccent.copy(alpha = 0.65f)
        },
        animationSpec = tween(480),
        label = "orbSecondary"
    )

    val infinite = rememberInfiniteTransition(label = "hudOrb")
    val rotation by infinite.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 8200, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "orbRot"
    )
    val breath by infinite.animateFloat(
        initialValue = 0.95f,
        targetValue = 1.04f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 2800, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "orbBreath"
    )

    val interactionSource = remember { MutableInteractionSource() }

    Box(
        modifier = modifier
            .size(orbSize)
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                onClick = onTap
            ),
        contentAlignment = Alignment.Center
    ) {
        Canvas(modifier = Modifier.size(orbSize)) {
            val center = Offset(size.width / 2f, size.height / 2f)
            val maxR = size.minDimension / 2f
            val scale = breath + (smoothAmp * 0.19f)

            // 1. Soft HUD radial glow
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        primaryColor.copy(alpha = 0.30f + smoothAmp * 0.22f),
                        secondaryColor.copy(alpha = 0.12f),
                        Color.Transparent
                    ),
                    center = center,
                    radius = maxR * scale
                ),
                radius = maxR * scale,
                center = center
            )

            // 2. Outer thin HUD ring #1
            val r1 = maxR * (0.86f + smoothAmp * 0.06f)
            drawArc(
                brush = Brush.sweepGradient(
                    listOf(Color.Transparent, primaryColor.copy(alpha = 0.85f), Color.Transparent),
                    center = center
                ),
                startAngle = rotation,
                sweepAngle = 150f,
                useCenter = false,
                topLeft = Offset(center.x - r1, center.y - r1),
                size = Size(r1 * 2f, r1 * 2f),
                style = Stroke(width = 2.4f, cap = StrokeCap.Round)
            )

            // 3. Mid thin HUD ring #2 (counter-rotating)
            val r2 = maxR * (0.75f + smoothAmp * 0.05f)
            drawArc(
                brush = Brush.sweepGradient(
                    listOf(Color.Transparent, secondaryColor.copy(alpha = 0.9f), Color.Transparent),
                    center = center
                ),
                startAngle = -rotation * 1.35f + 60f,
                sweepAngle = 175f,
                useCenter = false,
                topLeft = Offset(center.x - r2, center.y - r2),
                size = Size(r2 * 2f, r2 * 2f),
                style = Stroke(width = 2.0f, cap = StrokeCap.Round)
            )

            // 4. Inner thin HUD ring #3
            val r3 = maxR * (0.64f + smoothAmp * 0.04f)
            drawCircle(
                color = primaryColor.copy(alpha = 0.24f + smoothAmp * 0.25f),
                radius = r3,
                center = center,
                style = Stroke(width = 1.4f)
            )

            // 5. Glowing energy core sphere
            val coreR = maxR * (0.46f + smoothAmp * 0.08f)
            val highlightCenter = Offset(center.x - coreR * 0.24f, center.y - coreR * 0.24f)
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        Color.White.copy(alpha = 0.92f),
                        primaryColor.copy(alpha = 0.90f),
                        secondaryColor.copy(alpha = 0.72f),
                        Color(0xDD05080F)
                    ),
                    center = highlightCenter,
                    radius = coreR * 1.35f
                ),
                radius = coreR,
                center = center
            )

            // 6. Crisp specular rim
            drawCircle(
                brush = Brush.linearGradient(
                    listOf(Color.White.copy(alpha = 0.6f), Color.Transparent, primaryColor.copy(alpha = 0.5f))
                ),
                radius = coreR,
                center = center,
                style = Stroke(width = 1.8f)
            )

            // 7. Orbiting telemetry dots
            for (i in 0 until 3) {
                val angle = Math.toRadians((rotation * 1.15 + i * 120.0))
                val dist = if (i % 2 == 0) r1 else r2
                val pos = Offset(
                    x = center.x + (cos(angle) * dist).toFloat(),
                    y = center.y + (sin(angle) * dist).toFloat()
                )
                drawCircle(
                    color = if (i % 2 == 0) primaryColor else secondaryColor,
                    radius = 3.2f + smoothAmp * 2.5f,
                    center = pos
                )
            }
        }
    }
}
