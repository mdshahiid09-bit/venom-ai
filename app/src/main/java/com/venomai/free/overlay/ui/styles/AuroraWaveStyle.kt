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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.unit.dp
import com.venomai.free.overlay.OverlayState
import com.venomai.free.overlay.data.OverlayRenderParams
import kotlin.math.sin

/**
 * Premium Style 4: "Aurora Wave" — Flowing northern lights gradient + smooth multi-layer sine waves.
 */
@Composable
fun AuroraWaveStyleRenderer(params: OverlayRenderParams) {
    val cfg = params.config
    val teal = Color(cfg.primaryColorHex)
    val violet = Color(cfg.secondaryColorHex)
    val emerald = Color(cfg.accentColorHex)
    val phase = rememberOverlayAnimPhase(cfg.animationSpeed)
    val shape = RoundedCornerShape(cfg.cornerRadiusDp.dp)

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = cfg.sheetHeight.minDp.dp, max = cfg.sheetHeight.maxDp.dp)
            .clip(shape)
            .border(
                width = cfg.borderThicknessDp.dp,
                brush = Brush.horizontalGradient(listOf(teal, emerald, violet)),
                shape = shape
            ),
        color = Color(0xF5071222),
        shadowElevation = (16f * cfg.glowIntensity).dp
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .drawBehind {
                    val w = size.width
                    val h = size.height
                    for (layer in 0..1) {
                        val path = Path()
                        val base = h * (0.62f + layer * 0.14f)
                        path.moveTo(0f, base)
                        for (i in 0..24) {
                            val t = i / 24f
                            val y = base + sin(phase + t * 5f + layer * 1.4f) * 18f
                            path.lineTo(t * w, y)
                        }
                        path.lineTo(w, h)
                        path.lineTo(0f, h)
                        path.close()
                        drawPath(
                            path = path,
                            brush = Brush.horizontalGradient(
                                if (layer == 0) listOf(teal.copy(alpha = 0.16f), violet.copy(alpha = 0.18f))
                                else listOf(emerald.copy(alpha = 0.14f), teal.copy(alpha = 0.14f))
                            )
                        )
                    }
                }
                .padding(horizontal = 18.dp, vertical = 12.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            OverlayDragHandle(teal.copy(alpha = 0.55f))
            Spacer(modifier = Modifier.height(10.dp))

            OverlayHeaderRow(
                state = params.state,
                primaryColor = teal,
                secondaryColor = violet,
                titleColor = Color(0xFFF0FDFA),
                subtitleColor = emerald,
                phase = phase,
                onCloseClicked = { params.callbacks.onDismiss("close_x") }
            )

            Spacer(modifier = Modifier.height(14.dp))

            OverlayCenterAmplitudeWaveform(
                waveformType = cfg.waveformType,
                leftColor = teal,
                rightColor = violet,
                phase = phase,
                voiceLevelProvider = params.voiceLevelProvider,
                isProcessing = params.state is OverlayState.Processing
            )

            Spacer(modifier = Modifier.height(12.dp))

            OverlayStateBodySection(
                state = params.state,
                params = params,
                primaryColor = teal,
                accentColor = emerald,
                textColor = Color(0xFFF0FDFA),
                mutedColor = Color(0xFF99F6E4),
                cardBgColor = Color(0xFF0C2233)
            )

            Spacer(modifier = Modifier.height(12.dp))

            OverlayBottomActionBar(
                params = params,
                primaryColor = teal,
                secondaryColor = violet,
                iconTint = Color(0xFFE0F2FE)
            )
        }
    }
}
