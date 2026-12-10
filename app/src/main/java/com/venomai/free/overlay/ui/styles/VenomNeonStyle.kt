package com.venomai.free.overlay.ui.styles

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import com.venomai.free.R
import com.venomai.free.overlay.OverlayState
import com.venomai.free.overlay.data.OverlayRenderParams
import kotlin.math.abs
import kotlin.math.sin

/**
 * Default Style (Free & Paid): "Venom Neon"
 * Cyan (#00E5FF) -> Blue -> Neon Green (#39FF14) dark glass card with multi-ring rotating mic orb,
 * dual-side waveform bars, fading edge dots, rotating hints, and soft lower wave glow.
 */
@Composable
fun VenomNeonStyleRenderer(params: OverlayRenderParams) {
    val cfg = params.config
    val cyan = Color(cfg.primaryColorHex)
    val blue = Color(cfg.secondaryColorHex)
    val green = Color(cfg.accentColorHex)
    val phase = rememberOverlayAnimPhase(cfg.animationSpeed)
    val shape = RoundedCornerShape(cfg.cornerRadiusDp.dp)

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = cfg.sheetHeight.minDp.dp, max = cfg.sheetHeight.maxDp.dp)
            .clip(shape)
            .border(
                width = cfg.borderThicknessDp.dp,
                brush = Brush.horizontalGradient(listOf(cyan, blue, green)),
                shape = shape
            ),
        color = Color(0xF5070D1D),
        shadowElevation = (16f * cfg.glowIntensity).dp
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .drawBehind {
                    // Soft glowing wave shapes in lower background
                    val w = size.width
                    val h = size.height
                    val wavePath = Path().apply {
                        moveTo(0f, h * 0.84f)
                        cubicTo(
                            w * 0.3f, h * (0.72f + 0.04f * sin(phase)),
                            w * 0.7f, h * (0.94f - 0.04f * sin(phase)),
                            w, h * 0.80f
                        )
                        lineTo(w, h)
                        lineTo(0f, h)
                        close()
                    }
                    drawPath(
                        path = wavePath,
                        brush = Brush.horizontalGradient(
                            listOf(
                                cyan.copy(alpha = 0.16f * cfg.glowIntensity),
                                blue.copy(alpha = 0.14f * cfg.glowIntensity),
                                green.copy(alpha = 0.16f * cfg.glowIntensity)
                            )
                        )
                    )
                    // Glowing dual-ribbon stroke curve matching reference design
                    val ribbon1 = Path().apply {
                        moveTo(0f, h * 0.78f)
                        cubicTo(
                            w * 0.28f, h * (0.68f + 0.03f * sin(phase)),
                            w * 0.68f, h * (0.92f - 0.03f * sin(phase)),
                            w, h * 0.76f
                        )
                    }
                    val ribbon2 = Path().apply {
                        moveTo(0f, h * 0.88f)
                        cubicTo(
                            w * 0.34f, h * (0.96f - 0.03f * sin(phase)),
                            w * 0.72f, h * (0.72f + 0.03f * sin(phase)),
                            w, h * 0.86f
                        )
                    }
                    drawPath(
                        path = ribbon1,
                        brush = Brush.horizontalGradient(
                            listOf(
                                cyan.copy(alpha = 0.55f * cfg.glowIntensity),
                                blue.copy(alpha = 0.35f * cfg.glowIntensity),
                                green.copy(alpha = 0.55f * cfg.glowIntensity)
                            )
                        ),
                        style = Stroke(width = 2.4f, cap = StrokeCap.Round)
                    )
                    drawPath(
                        path = ribbon2,
                        brush = Brush.horizontalGradient(
                            listOf(
                                cyan.copy(alpha = 0.38f * cfg.glowIntensity),
                                green.copy(alpha = 0.48f * cfg.glowIntensity)
                            )
                        ),
                        style = Stroke(width = 1.8f, cap = StrokeCap.Round)
                    )
                }
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 18.dp, vertical = 12.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                OverlayDragHandle(Color(0x66CBD5E1))
                Spacer(modifier = Modifier.height(10.dp))

                OverlayHeaderRow(
                    state = params.state,
                    primaryColor = cyan,
                    secondaryColor = green,
                    titleColor = Color(0xFFF8FAFC),
                    subtitleColor = cyan,
                    phase = phase,
                    onCloseClicked = { params.callbacks.onDismiss("close_x") }
                )

                Spacer(modifier = Modifier.height(12.dp))

                // Center: Dual-side waveform + multi-ring rotating mic orb
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.Center
                ) {
                    VenomNeonSideBars(
                        color = cyan,
                        phase = phase,
                        isLeft = true,
                        voiceLevelProvider = params.voiceLevelProvider,
                        modifier = Modifier.weight(1f)
                    )

                    Box(
                        modifier = Modifier.size(84.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Canvas(modifier = Modifier.size(84.dp)) {
                            val amp = params.voiceLevelProvider().coerceIn(0.08f, 1f)
                            val cx = size.width / 2f
                            val cy = size.height / 2f
                            val outerR = (size.minDimension / 2f) - 4f

                            // Outer pulsing glow
                            drawCircle(
                                brush = Brush.radialGradient(
                                    listOf(cyan.copy(alpha = 0.34f * cfg.glowIntensity), Color.Transparent)
                                ),
                                radius = outerR * (0.85f + amp * 0.25f),
                                center = Offset(cx, cy)
                            )
                            // Rotating arc segments
                            val deg = (phase * 57.2958f) % 360f
                            drawArc(
                                brush = Brush.sweepGradient(listOf(cyan, green, cyan)),
                                startAngle = deg,
                                sweepAngle = 120f,
                                useCenter = false,
                                style = Stroke(width = 3.2f, cap = StrokeCap.Round)
                            )
                            drawArc(
                                brush = Brush.sweepGradient(listOf(green, blue, green)),
                                startAngle = deg + 180f,
                                sweepAngle = 110f,
                                useCenter = false,
                                style = Stroke(width = 3.2f, cap = StrokeCap.Round)
                            )
                            // Inner core circle
                            drawCircle(
                                color = Color(0xFF0E1730),
                                radius = outerR * 0.64f,
                                center = Offset(cx, cy)
                            )
                        }
                        Icon(
                            painter = painterResource(id = R.drawable.ic_mic),
                            contentDescription = "Mic",
                            tint = if (params.state is OverlayState.Processing) blue else cyan,
                            modifier = Modifier.size(26.dp)
                        )
                    }

                    VenomNeonSideBars(
                        color = green,
                        phase = phase,
                        isLeft = false,
                        voiceLevelProvider = params.voiceLevelProvider,
                        modifier = Modifier.weight(1f)
                    )
                }

                Spacer(modifier = Modifier.height(10.dp))

                OverlayStateBodySection(
                    state = params.state,
                    params = params,
                    primaryColor = cyan,
                    accentColor = green,
                    textColor = Color(0xFFF8FAFC),
                    mutedColor = Color(0xFF94A3B8),
                    cardBgColor = Color(0xFF0F1A36)
                )

                Spacer(modifier = Modifier.height(12.dp))

                OverlayBottomActionBar(
                    params = params,
                    primaryColor = cyan,
                    secondaryColor = green,
                    iconTint = Color(0xFFF1F5F9)
                )
            }
        }
    }
}

@Composable
private fun VenomNeonSideBars(
    color: Color,
    phase: Float,
    isLeft: Boolean,
    voiceLevelProvider: () -> Float,
    modifier: Modifier = Modifier
) {
    Canvas(modifier = modifier.height(44.dp)) {
        val bars = 8
        val step = size.width / bars
        val cy = size.height / 2f
        val amp = voiceLevelProvider().coerceIn(0.08f, 1f)
        for (i in 0 until bars) {
            val dist = if (isLeft) (bars - 1 - i).toFloat() / bars else i.toFloat() / bars
            val fade = (1f - dist * 0.72f).coerceIn(0.2f, 1f)
            val wave = 0.5f + 0.5f * sin(phase * 2.4f + i * 0.7f)
            val h = if (dist > 0.75f) 4f else ((amp * size.height * 0.78f * fade) + wave * 8f).coerceIn(4f, size.height * 0.9f)
            val x = i * step + step / 2f
            drawLine(
                color = color.copy(alpha = fade),
                start = Offset(x, cy - h / 2f),
                end = Offset(x, cy + h / 2f),
                strokeWidth = 4.2f,
                cap = StrokeCap.Round
            )
        }
    }
}
