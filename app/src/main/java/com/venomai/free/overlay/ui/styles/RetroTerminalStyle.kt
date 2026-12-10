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
 * Premium Style 9: "Retro Terminal" — Amber CRT scanlines + phosphor monospace typography.
 */
@Composable
fun RetroTerminalStyleRenderer(params: OverlayRenderParams) {
    val cfg = params.config
    val amber = Color(cfg.primaryColorHex)
    val warmGold = Color(cfg.accentColorHex)
    val phase = rememberOverlayAnimPhase(cfg.animationSpeed)
    val shape = RoundedCornerShape(cfg.cornerRadiusDp.dp)

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = cfg.sheetHeight.minDp.dp, max = cfg.sheetHeight.maxDp.dp)
            .clip(shape)
            .border(cfg.borderThicknessDp.dp, amber.copy(alpha = 0.85f), shape),
        color = Color(0xFA120B02),
        shadowElevation = (12f * cfg.glowIntensity).dp
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .drawBehind {
                    // Horizontal CRT scanlines
                    var y = 0f
                    while (y < size.height) {
                        drawLine(
                            color = amber.copy(alpha = 0.07f),
                            start = Offset(0f, y),
                            end = Offset(size.width, y),
                            strokeWidth = 1f
                        )
                        y += 6f
                    }
                }
                .padding(horizontal = 18.dp, vertical = 12.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            OverlayDragHandle(amber.copy(alpha = 0.6f))
            Spacer(modifier = Modifier.height(10.dp))

            OverlayHeaderRow(
                state = params.state,
                primaryColor = amber,
                secondaryColor = warmGold,
                titleColor = amber,
                subtitleColor = warmGold,
                phase = phase,
                fontFamily = FontFamily.Monospace,
                onCloseClicked = { params.callbacks.onDismiss("close_x") }
            )

            Spacer(modifier = Modifier.height(12.dp))

            OverlayCenterAmplitudeWaveform(
                waveformType = cfg.waveformType,
                leftColor = amber,
                rightColor = warmGold,
                phase = phase,
                voiceLevelProvider = params.voiceLevelProvider,
                isProcessing = params.state is OverlayState.Processing
            )

            Spacer(modifier = Modifier.height(10.dp))

            OverlayStateBodySection(
                state = params.state,
                params = params,
                primaryColor = amber,
                accentColor = warmGold,
                textColor = Color(0xFFFEF3C7),
                mutedColor = amber,
                cardBgColor = Color(0xFF1F1404),
                fontFamily = FontFamily.Monospace
            )

            Spacer(modifier = Modifier.height(12.dp))

            OverlayBottomActionBar(
                params = params,
                primaryColor = amber,
                secondaryColor = warmGold,
                iconTint = Color(0xFFFDE68A)
            )
        }
    }
}
