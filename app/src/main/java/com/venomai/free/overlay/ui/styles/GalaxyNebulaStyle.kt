package com.venomai.free.overlay.ui.styles

import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.venomai.free.overlay.OverlayState
import com.venomai.free.overlay.data.OverlayRenderParams
import kotlin.math.cos
import kotlin.math.sin

/**
 * Premium Style 8: "Galaxy Nebula" — Deep space backdrop, twinkling stars, purple nebula, orbiting particles.
 */
@Composable
fun GalaxyNebulaStyleRenderer(params: OverlayRenderParams) {
    val cfg = params.config
    val purple = Color(cfg.primaryColorHex)
    val starBlue = Color(cfg.secondaryColorHex)
    val nebulaPink = Color(cfg.accentColorHex)
    val phase = rememberOverlayAnimPhase(cfg.animationSpeed)
    val shape = RoundedCornerShape(cfg.cornerRadiusDp.dp)

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = cfg.sheetHeight.minDp.dp, max = cfg.sheetHeight.maxDp.dp)
            .clip(shape)
            .border(cfg.borderThicknessDp.dp, Brush.linearGradient(listOf(purple, starBlue, nebulaPink)), shape),
        color = Color(0xF7070414),
        shadowElevation = (16f * cfg.glowIntensity).dp
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .drawBehind {
                    // Twinkling stars
                    for (i in 0 until 24) {
                        val sx = ((i * 0.37f + 0.11f) % 1f) * size.width
                        val sy = ((i * 0.53f + 0.07f) % 1f) * size.height
                        val alpha = 0.25f + 0.55f * (0.5f + 0.5f * sin(phase * 2f + i))
                        drawCircle(Color.White.copy(alpha = alpha), radius = if (i % 3 == 0) 2.3f else 1.4f, center = Offset(sx, sy))
                    }
                    // Orbiting nebula glow
                    val ox = size.width * 0.5f + cos(phase) * (size.width * 0.24f)
                    val oy = size.height * 0.45f + sin(phase) * 26f
                    drawCircle(
                        brush = Brush.radialGradient(listOf(purple.copy(alpha = 0.28f), Color.Transparent)),
                        radius = size.width * 0.4f,
                        center = Offset(ox, oy)
                    )
                }
                .padding(horizontal = 18.dp, vertical = 12.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            OverlayDragHandle(purple.copy(alpha = 0.6f))
            Spacer(modifier = Modifier.height(10.dp))

            OverlayHeaderRow(
                state = params.state,
                primaryColor = purple,
                secondaryColor = starBlue,
                titleColor = Color(0xFFF5F3FF),
                subtitleColor = starBlue,
                phase = phase,
                onCloseClicked = { params.callbacks.onDismiss("close_x") }
            )

            Spacer(modifier = Modifier.height(12.dp))

            OverlayCenterAmplitudeWaveform(
                waveformType = cfg.waveformType,
                leftColor = purple,
                rightColor = nebulaPink,
                phase = phase,
                voiceLevelProvider = params.voiceLevelProvider,
                isProcessing = params.state is OverlayState.Processing
            )

            Spacer(modifier = Modifier.height(10.dp))

            OverlayStateBodySection(
                state = params.state,
                params = params,
                primaryColor = purple,
                accentColor = nebulaPink,
                textColor = Color(0xFFF5F3FF),
                mutedColor = Color(0xFFDDD6FE),
                cardBgColor = Color(0xFF150D30)
            )

            Spacer(modifier = Modifier.height(12.dp))

            OverlayBottomActionBar(
                params = params,
                primaryColor = purple,
                secondaryColor = starBlue,
                iconTint = Color(0xFFEDE9FE)
            )
        }
    }
}
