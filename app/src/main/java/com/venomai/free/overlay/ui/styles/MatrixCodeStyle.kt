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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import com.venomai.free.overlay.OverlayState
import com.venomai.free.overlay.data.OverlayRenderParams

/**
 * Premium Style 3: "Matrix Code" — Pitch black + green falling digital streams, monospace terminal font.
 */
@Composable
fun MatrixCodeStyleRenderer(params: OverlayRenderParams) {
    val cfg = params.config
    val green = Color(cfg.primaryColorHex)
    val brightGreen = Color(cfg.accentColorHex)
    val phase = rememberOverlayAnimPhase(cfg.animationSpeed)
    val shape = RoundedCornerShape(cfg.cornerRadiusDp.dp)

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = cfg.sheetHeight.minDp.dp, max = cfg.sheetHeight.maxDp.dp)
            .clip(shape)
            .border(cfg.borderThicknessDp.dp, green.copy(alpha = 0.85f), shape),
        color = Color(0xFA020A04),
        shadowElevation = (14f * cfg.glowIntensity).dp
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .drawBehind {
                    val cols = 16
                    val step = size.width / cols
                    val progress = (phase / 6.28318f)
                    for (c in 0 until cols) {
                        val x = c * step + step / 2f
                        val offsetY = ((progress + (c * 0.19f)) % 1f) * size.height
                        drawLine(
                            color = green.copy(alpha = 0.22f),
                            start = Offset(x, (offsetY - 56f).coerceAtLeast(0f)),
                            end = Offset(x, offsetY),
                            strokeWidth = 3f
                        )
                        drawCircle(
                            color = brightGreen.copy(alpha = 0.45f),
                            radius = 2.6f,
                            center = Offset(x, offsetY)
                        )
                    }
                }
                .padding(horizontal = 18.dp, vertical = 12.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            OverlayDragHandle(green.copy(alpha = 0.55f))
            Spacer(modifier = Modifier.height(10.dp))

            OverlayHeaderRow(
                state = params.state,
                primaryColor = green,
                secondaryColor = brightGreen,
                titleColor = brightGreen,
                subtitleColor = green,
                phase = phase,
                fontFamily = FontFamily.Monospace,
                onCloseClicked = { params.callbacks.onDismiss("close_x") }
            )

            Spacer(modifier = Modifier.height(12.dp))

            OverlayCenterAmplitudeWaveform(
                waveformType = cfg.waveformType,
                leftColor = green,
                rightColor = brightGreen,
                phase = phase,
                voiceLevelProvider = params.voiceLevelProvider,
                isProcessing = params.state is OverlayState.Processing
            )

            Spacer(modifier = Modifier.height(10.dp))

            OverlayStateBodySection(
                state = params.state,
                params = params,
                primaryColor = green,
                accentColor = brightGreen,
                textColor = Color(0xFFD1FAE5),
                mutedColor = Color(0xFF4ADE80),
                cardBgColor = Color(0xFF041D0B),
                fontFamily = FontFamily.Monospace
            )

            Spacer(modifier = Modifier.height(12.dp))

            OverlayBottomActionBar(
                params = params,
                primaryColor = green,
                secondaryColor = brightGreen,
                iconTint = Color(0xFFBBF7D0)
            )
        }
    }
}
