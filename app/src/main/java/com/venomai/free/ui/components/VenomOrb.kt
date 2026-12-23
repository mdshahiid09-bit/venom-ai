package com.venomai.free.ui.components

import android.graphics.BlurMaskFilter
import android.graphics.Paint
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import androidx.compose.ui.platform.LocalContext
import kotlinx.coroutines.delay
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.venomai.free.data.model.LiveConnectionState
import com.venomai.free.data.model.OrbStyle
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

@Composable
fun VenomOrb(
    connectionState: LiveConnectionState,
    inputAmplitude: Float,
    outputAmplitude: Float,
    onTap: () -> Unit,
    modifier: Modifier = Modifier,
    orbSize: Dp = 230.dp,
    orbStyle: OrbStyle = OrbStyle.DEFAULT,
    isPreview: Boolean = false,
    lowPowerMode: Boolean = false,
    pauseParticles: Boolean = false
) {
    // Lifecycle-aware animation gating: pause only when Activity is truly backgrounded
    val lifecycleOwner = LocalLifecycleOwner.current
    var isResumed by remember { mutableStateOf(true) }
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> isResumed = true
                Lifecycle.Event.ON_PAUSE, Lifecycle.Event.ON_STOP -> isResumed = false
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val voiceAmp = when (connectionState) {
        LiveConnectionState.SPEAKING -> (outputAmplitude * 1.18f).coerceIn(0.20f, 1.0f)
        LiveConnectionState.LISTENING, LiveConnectionState.INTERRUPTED -> (inputAmplitude * 1.12f).coerceIn(0.08f, 0.92f)
        LiveConnectionState.THINKING, LiveConnectionState.CONNECTING, LiveConnectionState.RECONNECTING -> 0.26f
        else -> 0f
    }

    val smoothAmp by animateFloatAsState(
        targetValue = voiceAmp,
        animationSpec = spring(dampingRatio = 0.64f, stiffness = 185f),
        label = "orbAmp"
    )

    val speedMultiplier = when (connectionState) {
        LiveConnectionState.SPEAKING -> 1.55f
        LiveConnectionState.THINKING, LiveConnectionState.CONNECTING, LiveConnectionState.RECONNECTING -> 1.35f
        LiveConnectionState.LISTENING, LiveConnectionState.INTERRUPTED -> 1.18f
        LiveConnectionState.ERROR -> 0.55f
        LiveConnectionState.IDLE -> 0.78f
    }

    // Passive sticky battery temperature monitor (reads once every 15s, zero permissions, auto-throttles >= 39°C)
    val context = LocalContext.current
    var batteryTempC by remember { mutableFloatStateOf(30f) }
    LaunchedEffect(isResumed) {
        if (!isResumed) return@LaunchedEffect
        while (true) {
            val intent = runCatching {
                context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
            }.getOrNull()
            val tenths = intent?.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, 300) ?: 300
            batteryTempC = (tenths / 10f).coerceIn(10f, 70f)
            delay(15_000L)
        }
    }

    // Adaptive thermal-safe animation clock (deferred to Canvas draw phase -> 0 per-frame recompositions!)
    val elapsedState = remember { mutableFloatStateOf(0f) }
    val minStepSec = ThermalOrbFpsPolicy.resolveOrbMinStepSec(
        lowPowerMode = lowPowerMode,
        isPreview = isPreview,
        connectionState = connectionState,
        batteryTempC = batteryTempC
    )
    LaunchedEffect(isResumed, minStepSec, speedMultiplier) {
        if (!isResumed) return@LaunchedEffect
        var lastNanos = 0L
        var accSec = 0f
        while (true) {
            withFrameNanos { frameNanos ->
                if (lastNanos != 0L) {
                    val dt = ((frameNanos - lastNanos) / 1_000_000_000f).coerceIn(0f, 0.08f)
                    accSec += dt
                    if (accSec >= minStepSec) {
                        elapsedState.floatValue += accSec * speedMultiplier
                        accSec = 0f
                    }
                }
                lastNanos = frameNanos
            }
        }
    }

    val stateAccent by animateColorAsState(
        targetValue = when (connectionState) {
            LiveConnectionState.SPEAKING -> Color(0xFFEC4899)
            LiveConnectionState.THINKING, LiveConnectionState.CONNECTING, LiveConnectionState.RECONNECTING -> Color(0xFF8B5CF6)
            LiveConnectionState.LISTENING, LiveConnectionState.INTERRUPTED -> Color(0xFF06B6D4)
            LiveConnectionState.ERROR -> Color(0xFFF43F5E)
            LiveConnectionState.IDLE -> Color(0xFF3B82F6)
        },
        animationSpec = tween(420),
        label = "stateAccent"
    )

    val interactionSource = remember { MutableInteractionSource() }
    val shadowPaint = remember { Paint(Paint.ANTI_ALIAS_FLAG) }
    val cachedAgslShader = remember { createCachedAgslOrbShader() }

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
            val elapsedSeconds = elapsedState.floatValue
            val phase = (elapsedSeconds * 58f) % 360f
            val breathe = (sin(elapsedSeconds * 2.5f) + 1f) * 0.5f
            val center = Offset(size.width / 2f, size.height / 2f)
            val baseRadius = size.minDimension * 0.365f
            val dynamicScale = 1f + (smoothAmp * 0.13f) + (breathe * 0.032f)

            // Hardware-accelerated radial glow (replaces heavy per-frame native BlurMaskFilter -> 0 allocations!)
            if (!pauseParticles) {
                val glowAlpha = (0.28f + smoothAmp * 0.20f).coerceIn(0f, 0.60f)
                val glowCenter = Offset(center.x, center.y + baseRadius * 0.08f)
                val glowRadius = baseRadius * dynamicScale * 1.38f
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(
                            stateAccent.copy(alpha = glowAlpha),
                            stateAccent.copy(alpha = glowAlpha * 0.38f),
                            Color.Transparent
                        ),
                        center = glowCenter,
                        radius = glowRadius
                    ),
                    radius = glowRadius,
                    center = glowCenter
                )
            }

            // Live voice-reactive expanding aura & soundwave ripples on HomeScreen & main preview
            if (!isPreview) {
                val isActiveVoice = connectionState != LiveConnectionState.IDLE &&
                    connectionState != LiveConnectionState.ERROR
                val rippleCount = if (isActiveVoice) 2 else 1
                for (i in 0 until rippleCount) {
                    val progress = ((elapsedSeconds * (if (isActiveVoice) 0.72f else 0.38f) + i * 0.5f) % 1f)
                    val ringRadius = baseRadius * (1.02f + progress * (0.34f + smoothAmp * 0.18f))
                    val ringAlpha = ((1f - progress) * (if (isActiveVoice) 0.44f + smoothAmp * 0.24f else 0.22f))
                        .coerceIn(0f, 0.75f)
                    drawCircle(
                        color = stateAccent.copy(alpha = ringAlpha),
                        radius = ringRadius,
                        center = center,
                        style = Stroke(width = (baseRadius * 0.032f * (1f - progress * 0.45f)).coerceAtLeast(1.5f))
                    )
                }
            }

            scale(scale = dynamicScale, pivot = center) {
                when (orbStyle) {
                    OrbStyle.NEON_PULSE -> drawNeonPulse(center, baseRadius, phase, breathe, smoothAmp, stateAccent)
                    OrbStyle.AURORA -> drawAurora(center, baseRadius, phase, breathe, smoothAmp, stateAccent)
                    OrbStyle.PLASMA -> drawPlasma(center, baseRadius, phase, breathe, smoothAmp, stateAccent)
                    OrbStyle.HOLOGRAPHIC -> drawHolographic(center, baseRadius, phase, breathe, smoothAmp, stateAccent)
                    OrbStyle.COSMIC -> drawCosmic(center, baseRadius, phase, breathe, smoothAmp, stateAccent)
                    OrbStyle.CRYSTAL -> drawCrystal(center, baseRadius, phase, breathe, smoothAmp, stateAccent)
                    OrbStyle.MINIMAL_GLOW -> drawMinimalGlow(center, baseRadius, breathe, smoothAmp, stateAccent)
                    OrbStyle.ENERGY_WAVE -> drawEnergyWave(center, baseRadius, phase, breathe, smoothAmp, stateAccent)
                    else -> drawPremiumOrb(
                        style = orbStyle,
                        center = center,
                        r = baseRadius,
                        phase = phase,
                        breathe = breathe,
                        amp = smoothAmp,
                        accent = stateAccent,
                        lowPowerMode = lowPowerMode,
                        timeSec = elapsedSeconds,
                        cachedShader = cachedAgslShader
                    )
                }
            }
        }
    }
}

private fun DrawScope.drawNeonPulse(
    center: Offset,
    r: Float,
    phase: Float,
    breathe: Float,
    amp: Float,
    accent: Color
) {
    // Outer dual pulsing neon rings
    drawCircle(
        color = accent.copy(alpha = 0.18f + amp * 0.22f),
        radius = r * (1.20f + breathe * 0.06f),
        center = center,
        style = Stroke(width = r * 0.055f)
    )
    rotate(degrees = phase, pivot = center) {
        drawArc(
            brush = Brush.sweepGradient(
                listOf(Color.Transparent, Color(0xFF38BDF8), Color(0xFF6366F1), Color.Transparent),
                center = center
            ),
            startAngle = 0f,
            sweepAngle = 220f,
            useCenter = false,
            topLeft = Offset(center.x - r * 1.10f, center.y - r * 1.10f),
            size = Size(r * 2.20f, r * 2.20f),
            style = Stroke(width = r * 0.075f, cap = StrokeCap.Round)
        )
    }
    // 3D glossy neon sphere
    drawCircle(
        brush = Brush.radialGradient(
            colors = listOf(Color(0xFFFFFFFF), Color(0xFF38BDF8), Color(0xFF2563EB), Color(0xFF312E81)),
            center = Offset(center.x - r * 0.28f, center.y - r * 0.30f),
            radius = r * 1.35f
        ),
        radius = r,
        center = center
    )
    drawSpecularGloss(center, r)
}

private fun DrawScope.drawAurora(
    center: Offset,
    r: Float,
    phase: Float,
    breathe: Float,
    amp: Float,
    accent: Color
) {
    // Flowing emerald-cyan-violet-magenta base
    drawCircle(
        brush = Brush.linearGradient(
            colors = listOf(Color(0xFF10B981), Color(0xFF06B6D4), Color(0xFF6366F1), Color(0xFFA855F7)),
            start = Offset(center.x - r, center.y - r),
            end = Offset(center.x + r, center.y + r)
        ),
        radius = r,
        center = center
    )
    // Counter-rotating aurora ribbons
    rotate(degrees = phase, pivot = center) {
        drawArc(
            brush = Brush.sweepGradient(
                listOf(Color(0x0010B981), Color(0xCC34D399), Color(0xCC38BDF8), Color(0x00A855F7)),
                center = center
            ),
            startAngle = 10f,
            sweepAngle = 210f,
            useCenter = false,
            topLeft = Offset(center.x - r * 1.14f, center.y - r * 1.14f),
            size = Size(r * 2.28f, r * 2.28f),
            style = Stroke(width = r * (0.10f + amp * 0.04f), cap = StrokeCap.Round)
        )
    }
    rotate(degrees = -phase * 0.8f, pivot = center) {
        drawArc(
            brush = Brush.sweepGradient(
                listOf(Color(0x00EC4899), Color(0xCCE879F9), Color(0xCC60A5FA), Color(0x0034D399)),
                center = center
            ),
            startAngle = 140f,
            sweepAngle = 180f,
            useCenter = false,
            topLeft = Offset(center.x - r * 0.84f, center.y - r * 0.84f),
            size = Size(r * 1.68f, r * 1.68f),
            style = Stroke(width = r * 0.08f, cap = StrokeCap.Round)
        )
    }
    drawCircle(
        color = accent.copy(alpha = 0.16f + breathe * 0.12f),
        radius = r * 0.56f,
        center = center
    )
    drawSpecularGloss(center, r)
}

private fun DrawScope.drawPlasma(
    center: Offset,
    r: Float,
    phase: Float,
    breathe: Float,
    amp: Float,
    accent: Color
) {
    // Hot violet-magenta-amber plasma core
    drawCircle(
        brush = Brush.radialGradient(
            colors = listOf(Color(0xFFFFF1F2), Color(0xFFFB7185), Color(0xFFD946EF), Color(0xFF4C1D95)),
            center = center,
            radius = r * 1.05f
        ),
        radius = r,
        center = center
    )
    // 3 orbiting plasma energy arcs
    for (k in 0..2) {
        rotate(degrees = phase * (1.2f + k * 0.35f) + k * 120f, pivot = center) {
            val ringR = r * (1.06f + k * 0.08f + amp * 0.05f)
            drawArc(
                color = if (k == 0) Color(0xFFF472B6) else if (k == 1) Color(0xFFFBBF24) else accent,
                startAngle = 0f,
                sweepAngle = 95f + breathe * 35f,
                useCenter = false,
                topLeft = Offset(center.x - ringR, center.y - ringR),
                size = Size(ringR * 2f, ringR * 2f),
                style = Stroke(width = r * 0.055f, cap = StrokeCap.Round)
            )
        }
    }
    drawCircle(
        brush = Brush.radialGradient(
            colors = listOf(Color(0xDDFFFFFF), Color.Transparent),
            center = center,
            radius = r * (0.45f + amp * 0.18f)
        ),
        radius = r * 0.50f,
        center = center
    )
}

private fun DrawScope.drawHolographic(
    center: Offset,
    r: Float,
    phase: Float,
    breathe: Float,
    amp: Float,
    accent: Color
) {
    // Iridescent prismatic sweep
    rotate(degrees = phase * 0.7f, pivot = center) {
        drawCircle(
            brush = Brush.sweepGradient(
                colors = listOf(
                    Color(0xFF67E8F9),
                    Color(0xFFA7F3D0),
                    Color(0xFFFDE68A),
                    Color(0xFFF9A8D4),
                    Color(0xFFC4B5FD),
                    Color(0xFF67E8F9)
                ),
                center = center
            ),
            radius = r,
            center = center
        )
    }
    // Frosted inner glass overlay
    drawCircle(
        brush = Brush.radialGradient(
            colors = listOf(Color(0xCCFFFFFF), Color(0x55E0F2FE), Color(0x336366F1)),
            center = Offset(center.x - r * 0.25f, center.y - r * 0.28f),
            radius = r * 1.15f
        ),
        radius = r * 0.92f,
        center = center
    )
    // Prismatic rim ring
    drawCircle(
        color = Color.White.copy(alpha = 0.75f),
        radius = r,
        center = center,
        style = Stroke(width = r * 0.05f)
    )
    drawCircle(
        color = accent.copy(alpha = 0.28f + amp * 0.20f),
        radius = r * (1.13f + breathe * 0.04f),
        center = center,
        style = Stroke(width = r * 0.035f)
    )
}

private fun DrawScope.drawCosmic(
    center: Offset,
    r: Float,
    phase: Float,
    breathe: Float,
    amp: Float,
    accent: Color
) {
    // Deep-space obsidian/indigo nebula sphere
    drawCircle(
        brush = Brush.radialGradient(
            colors = listOf(Color(0xFF312E81), Color(0xFF1E1B4B), Color(0xFF090D1F)),
            center = Offset(center.x - r * 0.2f, center.y - r * 0.2f),
            radius = r * 1.2f
        ),
        radius = r,
        center = center
    )
    // Nebula glow pocket
    drawCircle(
        brush = Brush.radialGradient(
            colors = listOf(accent.copy(alpha = 0.55f + amp * 0.25f), Color.Transparent),
            center = Offset(center.x + r * 0.18f, center.y - r * 0.14f),
            radius = r * 0.72f
        ),
        radius = r * 0.75f,
        center = center
    )
    // Tilted planetary ring
    rotate(degrees = -22f, pivot = center) {
        drawOval(
            brush = Brush.horizontalGradient(
                listOf(Color(0x3338BDF8), Color(0xEE38BDF8), Color(0xEEA855F7), Color(0x33A855F7))
            ),
            topLeft = Offset(center.x - r * 1.32f, center.y - r * 0.34f),
            size = Size(r * 2.64f, r * 0.68f),
            style = Stroke(width = r * 0.06f)
        )
    }
    // Orbiting luminous star particles
    for (s in 0..5) {
        val angleRad = ((phase + s * 60f) * PI / 180.0)
        val dist = r * (0.45f + (s % 3) * 0.28f)
        val px = center.x + (cos(angleRad) * dist).toFloat()
        val py = center.y + (sin(angleRad) * dist).toFloat()
        drawCircle(
            color = Color.White.copy(alpha = 0.65f + breathe * 0.35f),
            radius = r * (0.032f + (s % 2) * 0.015f),
            center = Offset(px, py)
        )
    }
}

private fun DrawScope.drawCrystal(
    center: Offset,
    r: Float,
    phase: Float,
    breathe: Float,
    amp: Float,
    accent: Color
) {
    // Outer crystalline aura
    drawCircle(
        brush = Brush.radialGradient(
            colors = listOf(Color(0x5538BDF8), Color.Transparent),
            center = center,
            radius = r * 1.32f
        ),
        radius = r * 1.32f,
        center = center
    )
    // Rotating faceted octagonal diamond crystal
    rotate(degrees = phase * 0.35f, pivot = center) {
        val sides = 8
        val outerPath = Path()
        val innerPath = Path()
        for (i in 0 until sides) {
            val a = (i * 2.0 * PI / sides) - PI / 2.0
            val ox = center.x + (cos(a) * r).toFloat()
            val oy = center.y + (sin(a) * r).toFloat()
            val ix = center.x + (cos(a + PI / sides) * r * 0.58f).toFloat()
            val iy = center.y + (sin(a + PI / sides) * r * 0.58f).toFloat()
            if (i == 0) {
                outerPath.moveTo(ox, oy)
                innerPath.moveTo(ix, iy)
            } else {
                outerPath.lineTo(ox, oy)
                innerPath.lineTo(ix, iy)
            }
        }
        outerPath.close()
        innerPath.close()

        drawPath(
            path = outerPath,
            brush = Brush.linearGradient(
                colors = listOf(Color(0xFFE0F2FE), Color(0xFF38BDF8), Color(0xFF3B82F6), Color(0xFF6366F1)),
                start = Offset(center.x - r, center.y - r),
                end = Offset(center.x + r, center.y + r)
            )
        )
        drawPath(
            path = outerPath,
            color = Color.White.copy(alpha = 0.85f),
            style = Stroke(width = r * 0.045f)
        )
        drawPath(
            path = innerPath,
            color = Color.White.copy(alpha = 0.55f + breathe * 0.25f),
            style = Stroke(width = r * 0.035f)
        )
        // Facet lines from center to vertices
        for (i in 0 until sides) {
            val a = (i * 2.0 * PI / sides) - PI / 2.0
            drawLine(
                color = Color.White.copy(alpha = 0.35f + amp * 0.25f),
                start = center,
                end = Offset(center.x + (cos(a) * r).toFloat(), center.y + (sin(a) * r).toFloat()),
                strokeWidth = r * 0.025f
            )
        }
    }
    drawCircle(
        color = accent.copy(alpha = 0.28f),
        radius = r * 0.32f,
        center = center
    )
}

private fun DrawScope.drawMinimalGlow(
    center: Offset,
    r: Float,
    breathe: Float,
    amp: Float,
    accent: Color
) {
    // Single calm breathing luminescence ring
    drawCircle(
        color = accent.copy(alpha = 0.20f + breathe * 0.18f + amp * 0.20f),
        radius = r * (1.16f + breathe * 0.05f),
        center = center,
        style = Stroke(width = r * 0.045f)
    )
    // Clean matte-satin flagship sphere
    drawCircle(
        brush = Brush.radialGradient(
            colors = listOf(Color(0xFFFFFFFF), Color(0xFFEFF6FF), Color(0xFFDBEAFE)),
            center = Offset(center.x - r * 0.25f, center.y - r * 0.28f),
            radius = r * 1.25f
        ),
        radius = r,
        center = center
    )
    drawCircle(
        color = accent.copy(alpha = 0.55f),
        radius = r,
        center = center,
        style = Stroke(width = r * 0.04f)
    )
    // Subtle center dot pulse
    drawCircle(
        color = accent.copy(alpha = 0.85f),
        radius = r * (0.20f + amp * 0.14f + breathe * 0.04f),
        center = center
    )
}

private fun DrawScope.drawEnergyWave(
    center: Offset,
    r: Float,
    phase: Float,
    breathe: Float,
    amp: Float,
    accent: Color
) {
    // 3 expanding concentric acoustic sonar waves
    val baseProgress = (phase / 360f)
    for (w in 0..2) {
        val p = (baseProgress + w / 3f) % 1f
        val waveRadius = r * (0.78f + p * (0.58f + amp * 0.16f))
        val waveAlpha = ((1f - p) * (0.55f + amp * 0.35f)).coerceIn(0f, 0.9f)
        drawCircle(
            color = if (w % 2 == 0) Color(0xFF06B6D4).copy(alpha = waveAlpha) else accent.copy(alpha = waveAlpha),
            radius = waveRadius,
            center = center,
            style = Stroke(width = r * (0.05f * (1f - p * 0.4f)))
        )
    }
    // Acoustic core sphere
    drawCircle(
        brush = Brush.radialGradient(
            colors = listOf(Color(0xFFECFEFF), Color(0xFF06B6D4), Color(0xFF1D4ED8)),
            center = Offset(center.x - r * 0.22f, center.y - r * 0.22f),
            radius = r * 1.1f
        ),
        radius = r * (0.78f + breathe * 0.03f),
        center = center
    )
    drawSpecularGloss(center, r * 0.78f)
}

private fun DrawScope.drawSpecularGloss(center: Offset, r: Float) {
    drawOval(
        brush = Brush.verticalGradient(
            listOf(Color.White.copy(alpha = 0.58f), Color.Transparent)
        ),
        topLeft = Offset(center.x - r * 0.48f, center.y - r * 0.72f),
        size = Size(r * 0.72f, r * 0.34f)
    )
}
