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
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.unit.dp
import com.venomai.free.overlay.OverlayState
import com.venomai.free.overlay.data.OverlayRenderParams

/**
 * Premium Style 5: "Holo Orb" — 3D holographic sphere with orbital rings morphing with voice.
 */
@Composable
fun HoloOrbStyleRenderer(params: OverlayRenderParams) {
    val cfg = params.config
    val cyan = Color(cfg.primaryColorHex)
    val indigo = Color(cfg.secondaryColorHex)
    val pink = Color(cfg.accentColorHex)
    val phase = rememberOverlayAnimPhase(cfg.animationSpeed)
    val shape = RoundedCornerShape(cfg.cornerRadiusDp.dp)

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = cfg.sheetHeight.minDp.dp, max = cfg.sheetHeight.maxDp.dp)
            .clip(shape)
            .border(cfg.borderThicknessDp.dp, Brush.linearGradient(listOf(cyan, indigo, pink)), shape),
        color = Color(0xF6080D1F),
        shadowElevation = (18f * cfg.glowIntensity).dp
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 18.dp, vertical = 12.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            OverlayDragHandle(cyan.copy(alpha = 0.5f))
            Spacer(modifier = Modifier.height(10.dp))

            OverlayHeaderRow(
                state = params.state,
                primaryColor = cyan,
                secondaryColor = pink,
                titleColor = Color.White,
                subtitleColor = cyan,
                phase = phase,
                onCloseClicked = { params.callbacks.onDismiss("close_x") }
            )

            Spacer(modifier = Modifier.height(8.dp))

            Box(
                modifier = Modifier.size(92.dp),
                contentAlignment = Alignment.Center
            ) {
                Canvas(modifier = Modifier.size(92.dp)) {
                    val amp = params.voiceLevelProvider().coerceIn(0.08f, 1f)
                    val cx = size.width / 2f
                    val cy = size.height / 2f
                    val r = (size.minDimension / 2f) * (0.64f + amp * 0.22f)
                    drawCircle(
                        brush = Brush.radialGradient(
                            colors = listOf(Color.White.copy(alpha = 0.85f), cyan, indigo, Color.Transparent),
                            center = Offset(cx - r * 0.25f, cy - r * 0.25f),
                            radius = r * 1.3f
                        ),
                        radius = r,
                        center = Offset(cx, cy)
                    )
                    val deg = phase * 57.2958f
                    rotate(deg, Offset(cx, cy)) {
                        drawOval(
                            brush = Brush.linearGradient(listOf(cyan, pink)),
                            topLeft = Offset(cx - r * 1.25f, cy - r * 0.42f),
                            size = androidx.compose.ui.geometry.Size(r * 2.5f, r * 0.84f),
                            style = Stroke(width = 2.4f)
                        )
                    }
                    rotate(-deg * 0.7f, Offset(cx, cy)) {
                        drawOval(
                            brush = Brush.linearGradient(listOf(pink, indigo)),
                            topLeft = Offset(cx - r * 1.15f, cy - r * 0.35f),
                            size = androidx.compose.ui.geometry.Size(r * 2.3f, r * 0.70f),
                            style = Stroke(width = 2.0f)
                        )
                    }
                }
            }

            OverlayStateBodySection(
                state = params.state,
                params = params,
                primaryColor = cyan,
                accentColor = pink,
                textColor = Color.White,
                mutedColor = Color(0xFFA5B4FC),
                cardBgColor = Color(0xFF101938)
            )

            Spacer(modifier = Modifier.height(12.dp))

            OverlayBottomActionBar(
                params = params,
                primaryColor = cyan,
                secondaryColor = pink,
                iconTint = Color.White
            )
        }
    }
}
