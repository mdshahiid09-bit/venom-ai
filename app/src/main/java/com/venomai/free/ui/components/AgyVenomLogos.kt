package com.venomai.free.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.venomai.free.taskagent.AgyLogoVariant

/**
 * Pure Jetpack Compose Venom Logo marks (Full color, Zenith, Graphite).
 * STRICT GEOMETRY: ZERO triangle shapes — uses ONLY circles, rounded squircles, and curved arcs.
 */
@Composable
fun AgyVenomLogoMark(
    variant: AgyLogoVariant,
    darkSurface: Boolean,
    size: Dp = 56.dp,
    modifier: Modifier = Modifier
) {
    val containerBg = when (variant) {
        AgyLogoVariant.FULL_COLOR -> if (darkSurface) Color(0xFF0E172A) else Color(0xFFEEF4FF)
        AgyLogoVariant.ZENITH -> if (darkSurface) Color(0xFF10131A) else Color(0xFFF6F7FB)
        AgyLogoVariant.GRAPHITE -> if (darkSurface) Color(0xFF1F242D) else Color(0xFFE4E7EE)
    }
    val borderColor = when (variant) {
        AgyLogoVariant.FULL_COLOR -> if (darkSurface) Color(0x5538BDF8) else Color(0x440EA5E9)
        AgyLogoVariant.ZENITH -> if (darkSurface) Color(0x33FFFFFF) else Color(0x22181E2B)
        AgyLogoVariant.GRAPHITE -> if (darkSurface) Color(0x3394A3B8) else Color(0x33475569)
    }

    Box(
        modifier = modifier
            .size(size)
            .clip(RoundedCornerShape(size * 0.30f))
            .background(containerBg)
            .border(1.dp, borderColor, RoundedCornerShape(size * 0.30f)),
        contentAlignment = Alignment.Center
    ) {
        Canvas(modifier = Modifier.size(size * 0.62f)) {
            val w = this.size.width
            val h = this.size.height
            val stroke = w * 0.135f
            val brush = when (variant) {
                AgyLogoVariant.FULL_COLOR -> Brush.sweepGradient(
                    listOf(Color(0xFF38BDF8), Color(0xFF7B93FF), Color(0xFF34D399), Color(0xFF38BDF8))
                )
                AgyLogoVariant.ZENITH -> Brush.linearGradient(
                    if (darkSurface) listOf(Color(0xFFF8FAFC), Color(0xFFCBD5E1))
                    else listOf(Color(0xFF0F172A), Color(0xFF334155))
                )
                AgyLogoVariant.GRAPHITE -> Brush.linearGradient(
                    if (darkSurface) listOf(Color(0xFFCBD5E1), Color(0xFF64748B))
                    else listOf(Color(0xFF475569), Color(0xFF1E293B))
                )
            }

            // Outer open curved Venom arc (circular, ZERO triangles)
            drawArc(
                brush = brush,
                startAngle = 140f,
                sweepAngle = 260f,
                useCenter = false,
                topLeft = Offset(stroke / 2f, stroke / 2f),
                size = Size(w - stroke, h - stroke),
                style = Stroke(width = stroke, cap = StrokeCap.Round)
            )
            // Inner glowing core circle
            val dotColor = when (variant) {
                AgyLogoVariant.FULL_COLOR -> Color(0xFF38BDF8)
                AgyLogoVariant.ZENITH -> if (darkSurface) Color.White else Color(0xFF0F172A)
                AgyLogoVariant.GRAPHITE -> if (darkSurface) Color(0xFF94A3B8) else Color(0xFF475569)
            }
            drawCircle(
                color = dotColor,
                radius = w * 0.135f,
                center = Offset(w / 2f, h * 0.50f)
            )
            // Small bottom orbital pill dot
            drawCircle(
                color = dotColor.copy(alpha = 0.72f),
                radius = w * 0.068f,
                center = Offset(w / 2f, h * 0.84f)
            )
        }
    }
}

/**
 * Light + Dark icon pair preview rendered inside Appearance Logo selection cards.
 */
@Composable
fun AgyLogoPairPreview(
    variant: AgyLogoVariant,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        AgyVenomLogoMark(variant = variant, darkSurface = false, size = 38.dp)
        AgyVenomLogoMark(variant = variant, darkSurface = true, size = 38.dp)
    }
}
