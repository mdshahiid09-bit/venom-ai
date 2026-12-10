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
import kotlin.math.sin

/**
 * Premium Style 7: "Plasma Fire" — Orange/yellow reactive fire particles rising with voice amplitude.
 */
@Composable
fun PlasmaFireStyleRenderer(params: OverlayRenderParams) {
    val cfg = params.config
    val orange = Color(cfg.primaryColorHex)
    val gold = Color(cfg.secondaryColorHex)
    val ember = Color(cfg.accentColorHex)
    val phase = rememberOverlayAnimPhase(cfg.animationSpeed)
    val shape = RoundedCornerShape(cfg.cornerRadiusDp.dp)

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = cfg.sheetHeight.minDp.dp, max = cfg.sheetHeight.maxDp.dp)
            .clip(shape)
            .border(cfg.borderThicknessDp.dp, Brush.horizontalGradient(listOf(ember, orange, gold)), shape),
        color = Color(0xF7160803),
        shadowElevation = (16f * cfg.glowIntensity).dp
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .drawBehind {
                    val amp = params.voiceLevelProvider().coerceIn(0.1f, 1f)
                    val pCount = 18
                    val progress = phase / 6.28318f
                    for (i in 0 until pCount) {
                        val t = (progress + i * 0.13f) % 1f
                        val x = ((i * 0.618f) % 1f) * size.width + sin(phase * 2f + i) * 12f
                        val y = size.height * (1f - t * (0.55f + amp * 0.45f))
                        val r = (2.5f + amp * 4f) * (1f - t * 0.6f)
                        drawCircle(
                            color = (if (i % 2 == 0) gold else orange).copy(alpha = (1f - t) * 0.65f),
                            radius = r,
                            center = Offset(x, y)
                        )
                    }
                }
                .padding(horizontal = 18.dp, vertical = 12.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            OverlayDragHandle(orange.copy(alpha = 0.6f))
            Spacer(modifier = Modifier.height(10.dp))

            OverlayHeaderRow(
                state = params.state,
                primaryColor = orange,
                secondaryColor = gold,
                titleColor = Color(0xFFFFF7ED),
                subtitleColor = gold,
                phase = phase,
                onCloseClicked = { params.callbacks.onDismiss("close_x") }
            )

            Spacer(modifier = Modifier.height(12.dp))

            OverlayCenterAmplitudeWaveform(
                waveformType = cfg.waveformType,
                leftColor = ember,
                rightColor = gold,
                phase = phase,
                voiceLevelProvider = params.voiceLevelProvider,
                isProcessing = params.state is OverlayState.Processing
            )

            Spacer(modifier = Modifier.height(10.dp))

            OverlayStateBodySection(
                state = params.state,
                params = params,
                primaryColor = orange,
                accentColor = gold,
                textColor = Color(0xFFFFF7ED),
                mutedColor = Color(0xFFFED7AA),
                cardBgColor = Color(0xFF281004)
            )

            Spacer(modifier = Modifier.height(12.dp))

            OverlayBottomActionBar(
                params = params,
                primaryColor = orange,
                secondaryColor = gold,
                iconTint = Color(0xFFFFEDD5)
            )
        }
    }
}
