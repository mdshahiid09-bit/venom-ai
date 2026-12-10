package com.venomai.free.overlay.ui.styles

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import com.venomai.free.R
import com.venomai.free.overlay.OverlayState
import com.venomai.free.overlay.data.OverlayRenderParams
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * Premium Style 1: "Cyber Pulse" — Red/Magenta neon, hexagon mic core, glitch accent lines.
 */
@Composable
fun CyberPulseStyleRenderer(params: OverlayRenderParams) {
    val cfg = params.config
    val red = Color(cfg.primaryColorHex)
    val magenta = Color(cfg.secondaryColorHex)
    val accent = Color(cfg.accentColorHex)
    val phase = rememberOverlayAnimPhase(cfg.animationSpeed)
    val shape = RoundedCornerShape(cfg.cornerRadiusDp.dp)

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = cfg.sheetHeight.minDp.dp, max = cfg.sheetHeight.maxDp.dp)
            .clip(shape)
            .border(
                width = cfg.borderThicknessDp.dp,
                brush = Brush.linearGradient(listOf(red, magenta, accent)),
                shape = shape
            ),
        color = Color(0xF712050D),
        shadowElevation = (16f * cfg.glowIntensity).dp
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .drawBehind {
                    // Subtle cyber glitch scanlines
                    val glitchY = ((sin(phase * 3f) * 0.5f + 0.5f) * size.height)
                    drawLine(
                        color = magenta.copy(alpha = 0.22f * cfg.glowIntensity),
                        start = Offset(0f, glitchY),
                        end = Offset(size.width, glitchY),
                        strokeWidth = 2.5f
                    )
                    drawLine(
                        color = red.copy(alpha = 0.16f * cfg.glowIntensity),
                        start = Offset(0f, (glitchY + 18f) % size.height),
                        end = Offset(size.width * 0.72f, (glitchY + 18f) % size.height),
                        strokeWidth = 1.5f
                    )
                }
                .padding(horizontal = 18.dp, vertical = 12.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            OverlayDragHandle(red.copy(alpha = 0.55f))
            Spacer(modifier = Modifier.height(10.dp))

            OverlayHeaderRow(
                state = params.state,
                primaryColor = red,
                secondaryColor = magenta,
                titleColor = Color(0xFFFFF1F2),
                subtitleColor = magenta,
                phase = phase,
                fontFamily = FontFamily.Monospace,
                onCloseClicked = { params.callbacks.onDismiss("close_x") }
            )

            Spacer(modifier = Modifier.height(10.dp))

            // Hexagon mic core
            Box(
                modifier = Modifier.size(76.dp),
                contentAlignment = Alignment.Center
            ) {
                Canvas(modifier = Modifier.size(76.dp)) {
                    val amp = params.voiceLevelProvider().coerceIn(0.08f, 1f)
                    val cx = size.width / 2f
                    val cy = size.height / 2f
                    val r = (size.minDimension / 2f) * (0.76f + amp * 0.18f)
                    val hex = Path()
                    for (i in 0 until 6) {
                        val a = (PI / 3.0) * i + phase * 0.35
                        val px = cx + r * cos(a).toFloat()
                        val py = cy + r * sin(a).toFloat()
                        if (i == 0) hex.moveTo(px, py) else hex.lineTo(px, py)
                    }
                    hex.close()
                    drawPath(
                        path = hex,
                        brush = Brush.linearGradient(listOf(red, magenta)),
                        style = Stroke(width = 3.5f)
                    )
                }
                Icon(
                    painter = painterResource(id = R.drawable.ic_mic),
                    contentDescription = "Mic",
                    tint = accent,
                    modifier = Modifier.size(24.dp)
                )
            }

            OverlayCenterAmplitudeWaveform(
                waveformType = cfg.waveformType,
                leftColor = red,
                rightColor = magenta,
                phase = phase,
                voiceLevelProvider = params.voiceLevelProvider,
                isProcessing = params.state is OverlayState.Processing
            )

            Spacer(modifier = Modifier.height(8.dp))

            OverlayStateBodySection(
                state = params.state,
                params = params,
                primaryColor = red,
                accentColor = magenta,
                textColor = Color(0xFFFFF1F2),
                mutedColor = Color(0xFFFDA4AF),
                cardBgColor = Color(0xFF240918),
                fontFamily = FontFamily.Monospace
            )

            Spacer(modifier = Modifier.height(10.dp))

            OverlayBottomActionBar(
                params = params,
                primaryColor = red,
                secondaryColor = magenta,
                iconTint = Color(0xFFFFE4E6)
            )
        }
    }
}
