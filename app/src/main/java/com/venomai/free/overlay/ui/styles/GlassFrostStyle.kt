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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import com.venomai.free.R
import com.venomai.free.overlay.OverlayState
import com.venomai.free.overlay.data.OverlayRenderParams

/**
 * Premium Style 2: "Glass Frost" — Light frosted glassmorphism with soft pastel orb.
 */
@Composable
fun GlassFrostStyleRenderer(params: OverlayRenderParams) {
    val cfg = params.config
    val pastelBlue = Color(cfg.primaryColorHex)
    val pastelPink = Color(cfg.secondaryColorHex)
    val phase = rememberOverlayAnimPhase(cfg.animationSpeed)
    val shape = RoundedCornerShape(cfg.cornerRadiusDp.dp)

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = cfg.sheetHeight.minDp.dp, max = cfg.sheetHeight.maxDp.dp)
            .clip(shape)
            .border(
                width = cfg.borderThicknessDp.dp,
                brush = Brush.linearGradient(listOf(Color.White.copy(alpha = 0.85f), pastelBlue.copy(alpha = 0.7f))),
                shape = shape
            ),
        color = Color(0xEBEEF4FF),
        shadowElevation = (12f * cfg.glowIntensity).dp
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 18.dp, vertical = 12.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            OverlayDragHandle(Color(0x55334155))
            Spacer(modifier = Modifier.height(10.dp))

            OverlayHeaderRow(
                state = params.state,
                primaryColor = pastelBlue,
                secondaryColor = pastelPink,
                titleColor = Color(0xFF0F172A),
                subtitleColor = Color(0xFF2563EB),
                phase = phase,
                onCloseClicked = { params.callbacks.onDismiss("close_x") }
            )

            Spacer(modifier = Modifier.height(10.dp))

            Box(
                modifier = Modifier.size(72.dp),
                contentAlignment = Alignment.Center
            ) {
                Canvas(modifier = Modifier.size(72.dp)) {
                    val amp = params.voiceLevelProvider().coerceIn(0.08f, 1f)
                    val r = (size.minDimension / 2f) * (0.72f + amp * 0.24f)
                    drawCircle(
                        brush = Brush.radialGradient(
                            listOf(pastelPink.copy(alpha = 0.7f), pastelBlue.copy(alpha = 0.35f), Color.Transparent)
                        ),
                        radius = r,
                        center = Offset(size.width / 2f, size.height / 2f)
                    )
                }
                Icon(
                    painter = painterResource(id = R.drawable.ic_mic),
                    contentDescription = "Mic",
                    tint = Color(0xFF1E293B),
                    modifier = Modifier.size(24.dp)
                )
            }

            OverlayCenterAmplitudeWaveform(
                waveformType = cfg.waveformType,
                leftColor = pastelBlue,
                rightColor = pastelPink,
                phase = phase,
                voiceLevelProvider = params.voiceLevelProvider,
                isProcessing = params.state is OverlayState.Processing
            )

            Spacer(modifier = Modifier.height(8.dp))

            OverlayStateBodySection(
                state = params.state,
                params = params,
                primaryColor = Color(0xFF2563EB),
                accentColor = pastelPink,
                textColor = Color(0xFF0F172A),
                mutedColor = Color(0xFF475569),
                cardBgColor = Color(0xB8FFFFFF)
            )

            Spacer(modifier = Modifier.height(10.dp))

            OverlayBottomActionBar(
                params = params,
                primaryColor = Color(0xFF2563EB),
                secondaryColor = pastelPink,
                iconTint = Color(0xFF1E293B)
            )
        }
    }
}
