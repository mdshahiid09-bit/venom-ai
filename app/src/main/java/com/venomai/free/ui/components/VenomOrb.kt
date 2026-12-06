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
    orbSize: Dp = 250.dp
) {
    val activeAmp = when (connectionState) {
        LiveConnectionState.SPEAKING -> outputAmplitude.coerceAtLeast(0.18f)
        LiveConnectionState.LISTENING -> inputAmplitude.coerceAtLeast(0.08f)
        LiveConnectionState.CONNECTING -> 0.25f
        else -> 0f
    }

    val smoothAmp by animateFloatAsState(
        targetValue = activeAmp,
        animationSpec = spring(dampingRatio = 0.55f, stiffness = 240f),
        label = "orbAmplitude"
    )

    val primaryColor by animateColorAsState(
        targetValue = when (connectionState) {
            LiveConnectionState.LISTENING -> VenomColors.EmeraldAccent
            LiveConnectionState.SPEAKING -> VenomColors.VioletAccent
            LiveConnectionState.CONNECTING -> VenomColors.AmberAccent
            LiveConnectionState.ERROR -> VenomColors.CrimsonAccent
            LiveConnectionState.IDLE -> VenomColors.CyanAccent
        },
        animationSpec = tween(550),
        label = "orbPrimaryColor"
    )

    val secondaryColor by animateColorAsState(
        targetValue = when (connectionState) {
            LiveConnectionState.LISTENING -> VenomColors.CyanAccent
            LiveConnectionState.SPEAKING -> Color(0xFFEC4899)
            LiveConnectionState.CONNECTING -> VenomColors.CyanAccent
            LiveConnectionState.ERROR -> Color(0xFFFF8A65)
            LiveConnectionState.IDLE -> VenomColors.VioletAccent
        },
        animationSpec = tween(550),
        label = "orbSecondaryColor"
    )

    val infinite = rememberInfiniteTransition(label = "orbMotion")
    val rotation by infinite.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 7000, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "orbRotation"
    )
    val breath by infinite.animateFloat(
        initialValue = 0.94f,
        targetValue = 1.06f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 2600, easing = FastOutSlowInEasing),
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
            val maxRadius = size.minDimension / 2f
            val pulseScale = breath + (smoothAmp * 0.22f)

            // 1. Outer ambient aura
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        primaryColor.copy(alpha = 0.34f + smoothAmp * 0.24f),
                        secondaryColor.copy(alpha = 0.14f),
                        Color.Transparent
                    ),
                    center = center,
                    radius = maxRadius * pulseScale
                ),
                radius = maxRadius * pulseScale,
                center = center
            )

            // 2. Reactive harmonic pulse ring
            val outerRingRadius = maxRadius * (0.76f + smoothAmp * 0.12f)
            drawCircle(
                color = primaryColor.copy(alpha = 0.26f + smoothAmp * 0.35f),
                radius = outerRingRadius,
                center = center,
                style = Stroke(width = 2.2f)
            )

            // 3. Rotating dual-arc orbital rings (Jarvis HUD aesthetic)
            val arcRadius1 = maxRadius * 0.68f
            drawArc(
                brush = Brush.sweepGradient(
                    colors = listOf(Color.Transparent, primaryColor, Color.Transparent),
                    center = center
                ),
                startAngle = rotation,
                sweepAngle = 140f,
                useCenter = false,
                topLeft = Offset(center.x - arcRadius1, center.y - arcRadius1),
                size = Size(arcRadius1 * 2f, arcRadius1 * 2f),
                style = Stroke(width = 4.5f, cap = StrokeCap.Round)
            )

            val arcRadius2 = maxRadius * 0.60f
            drawArc(
                brush = Brush.sweepGradient(
                    colors = listOf(Color.Transparent, secondaryColor, Color.Transparent),
                    center = center
                ),
                startAngle = -rotation * 1.4f + 90f,
                sweepAngle = 165f,
                useCenter = false,
                topLeft = Offset(center.x - arcRadius2, center.y - arcRadius2),
                size = Size(arcRadius2 * 2f, arcRadius2 * 2f),
                style = Stroke(width = 3.5f, cap = StrokeCap.Round)
            )

            // 4. Frosted glass sphere core
            val coreRadius = maxRadius * (0.48f + smoothAmp * 0.08f)
            val coreShift = Offset(
                x = center.x - coreRadius * 0.24f,
                y = center.y - coreRadius * 0.26f
            )
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        Color.White.copy(alpha = 0.85f),
                        primaryColor.copy(alpha = 0.92f),
                        secondaryColor.copy(alpha = 0.78f),
                        Color(0xCC060A18)
                    ),
                    center = coreShift,
                    radius = coreRadius * 1.35f
                ),
                radius = coreRadius,
                center = center
            )

            // 5. Specular glass rim highlight
            drawCircle(
                brush = Brush.linearGradient(
                    colors = listOf(
                        Color.White.copy(alpha = 0.65f),
                        Color.Transparent,
                        primaryColor.copy(alpha = 0.45f)
                    )
                ),
                radius = coreRadius,
                center = center,
                style = Stroke(width = 2.5f)
            )

            // 6. Orbiting energy nodes
            for (i in 0 until 3) {
                val angleRad = Math.toRadians((rotation * 1.2 + i * 120.0))
                val nodeDist = maxRadius * (0.68f + (i % 2) * 0.06f)
                val nodePos = Offset(
                    x = center.x + (cos(angleRad) * nodeDist).toFloat(),
                    y = center.y + (sin(angleRad) * nodeDist).toFloat()
                )
                drawCircle(
                    color = if (i % 2 == 0) primaryColor else secondaryColor,
                    radius = 4.5f + smoothAmp * 3.5f,
                    center = nodePos
                )
            }
        }
    }
}
