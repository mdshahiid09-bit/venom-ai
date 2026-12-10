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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.venomai.free.overlay.OverlayState
import com.venomai.free.overlay.data.OverlayRenderParams

/**
 * Premium Style 6: "Minimal Mono" — Clean black/white, ultra-thin hairline border, zero glow, compact height.
 */
@Composable
fun MinimalMonoStyleRenderer(params: OverlayRenderParams) {
    val cfg = params.config
    val white = Color(cfg.primaryColorHex)
    val gray = Color(cfg.secondaryColorHex)
    val phase = rememberOverlayAnimPhase(cfg.animationSpeed)
    val shape = RoundedCornerShape(cfg.cornerRadiusDp.dp)

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 230.dp, max = cfg.sheetHeight.maxDp.dp)
            .clip(shape)
            .border(1.dp, Color(0x55FFFFFF), shape),
        color = Color(0xFA09090B),
        shadowElevation = 0.dp
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 18.dp, vertical = 10.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            OverlayDragHandle(Color(0x44FFFFFF))
            Spacer(modifier = Modifier.height(8.dp))

            OverlayHeaderRow(
                state = params.state,
                primaryColor = white,
                secondaryColor = gray,
                titleColor = Color.White,
                subtitleColor = Color(0xFFA1A1AA),
                phase = phase,
                onCloseClicked = { params.callbacks.onDismiss("close_x") }
            )

            Spacer(modifier = Modifier.height(10.dp))

            OverlayCenterAmplitudeWaveform(
                waveformType = cfg.waveformType,
                leftColor = Color.White,
                rightColor = Color(0xFFA1A1AA),
                phase = phase,
                voiceLevelProvider = params.voiceLevelProvider,
                isProcessing = params.state is OverlayState.Processing
            )

            Spacer(modifier = Modifier.height(8.dp))

            OverlayStateBodySection(
                state = params.state,
                params = params,
                primaryColor = Color.White,
                accentColor = Color(0xFFD4D4D8),
                textColor = Color.White,
                mutedColor = Color(0xFFA1A1AA),
                cardBgColor = Color(0xFF18181B)
            )

            Spacer(modifier = Modifier.height(10.dp))

            OverlayBottomActionBar(
                params = params,
                primaryColor = Color.White,
                secondaryColor = Color(0xFFA1A1AA),
                iconTint = Color.White
            )
        }
    }
}
