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
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.unit.dp
import com.venomai.free.overlay.data.OverlayRenderParams
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * Premium Style 10: "Liquid Metal" — Chrome/silver organic rippling blob mic reacting to voice.
 */
@Composable
fun LiquidMetalStyleRenderer(params: OverlayRenderParams) {
    val cfg = params.config
    val silver = Color(cfg.primaryColorHex)
    val steel = Color(cfg.secondaryColorHex)
    val ice = Color(cfg.accentColorHex)
    val phase = rememberOverlayAnimPhase(cfg.animationSpeed)
    val shape = RoundedCornerShape(cfg.cornerRadiusDp.dp)

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = cfg.sheetHeight.minDp.dp, max = cfg.sheetHeight.maxDp.dp)
            .clip(shape)
            .border(cfg.borderThicknessDp.dp, Brush.linearGradient(listOf(Color.White, steel, silver)), shape),
        color = Color(0xF60F131A),
        shadowElevation = (16f * cfg.glowIntensity).dp
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 18.dp, vertical = 12.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            OverlayDragHandle(silver.copy(alpha = 0.6f))
            Spacer(modifier = Modifier.height(10.dp))

            OverlayHeaderRow(
                state = params.state,
                primaryColor = silver,
                secondaryColor = ice,
                titleColor = Color(0xFFF8FAFC),
                subtitleColor = ice,
                phase = phase,
                onCloseClicked = { params.callbacks.onDismiss("close_x") }
            )

            Spacer(modifier = Modifier.height(8.dp))

            // Rippling liquid chrome blob
            Box(
                modifier = Modifier.size(86.dp),
                contentAlignment = Alignment.Center
            ) {
                Canvas(modifier = Modifier.size(86.dp)) {
                    val amp = params.voiceLevelProvider().coerceIn(0.08f, 1f)
                    val cx = size.width / 2f
                    val cy = size.height / 2f
                    val baseR = (size.minDimension / 2f) * 0.68f
                    val pts = 32
                    val path = Path()
                    for (i in 0 until pts) {
                        val a = (2.0 * PI * i) / pts
                        val wobble = sin(a * 3.0 + phase * 2.0).toFloat() * (4f + amp * 9f)
                        val r = baseR + wobble
                        val px = cx + r * cos(a).toFloat()
                        val py = cy + r * sin(a).toFloat()
                        if (i == 0) path.moveTo(px, py) else path.lineTo(px, py)
                    }
                    path.close()
                    drawPath(
                        path = path,
                        brush = Brush.radialGradient(
                            colors = listOf(Color.White, silver, steel),
                            center = Offset(cx - baseR * 0.3f, cy - baseR * 0.3f),
                            radius = baseR * 1.4f
                        )
                    )
                }
            }

            OverlayStateBodySection(
                state = params.state,
                params = params,
                primaryColor = silver,
                accentColor = ice,
                textColor = Color(0xFFF8FAFC),
                mutedColor = Color(0xFFCBD5E1),
                cardBgColor = Color(0xFF1C2330)
            )

            Spacer(modifier = Modifier.height(12.dp))

            OverlayBottomActionBar(
                params = params,
                primaryColor = silver,
                secondaryColor = ice,
                iconTint = Color(0xFFF1F5F9)
            )
        }
    }
}
