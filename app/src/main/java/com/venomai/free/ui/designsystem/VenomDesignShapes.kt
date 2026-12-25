package com.venomai.free.ui.designsystem

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.shape.CutCornerShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * Pure geometry helper returning a real chamfered/octagonal CutCornerShape when
 * `cutCornerSize > 0.dp` (ZERO triangles), or RoundedCornerShape otherwise.
 */
fun venomSurfaceShape(cornerRadius: Dp, cutCornerSize: Dp = 0.dp): Shape =
    if (cutCornerSize > 0.dp) CutCornerShape(cutCornerSize) else RoundedCornerShape(cornerRadius)

/**
 * Draws a crisp hard solid offset shadow (zero blur!) for Neo-Brutalist Pop geometry,
 * supporting both rounded and chamfered rectangles cleanly.
 */
fun Modifier.hardOffsetShadow(
    offset: Dp,
    color: Color,
    cornerRadius: Dp = 6.dp,
    cutCornerSize: Dp = 0.dp
): Modifier {
    if (offset <= 0.dp) return this
    return this.drawBehind {
        val off = offset.toPx()
        if (cutCornerSize > 0.dp) {
            val c = cutCornerSize.toPx().coerceAtMost(size.minDimension / 2f)
            val path = Path().apply {
                moveTo(off + c, off)
                lineTo(off + size.width - c, off)
                lineTo(off + size.width, off + c)
                lineTo(off + size.width, off + size.height - c)
                lineTo(off + size.width - c, off + size.height)
                lineTo(off + c, off + size.height)
                lineTo(off, off + size.height - c)
                lineTo(off, off + c)
                close()
            }
            drawPath(path = path, color = color)
        } else {
            val r = cornerRadius.toPx()
            drawRoundRect(
                color = color,
                topLeft = Offset(off, off),
                size = Size(size.width, size.height),
                cornerRadius = CornerRadius(r, r)
            )
        }
    }
}

/**
 * Single semantic surface modifier honoring all 5 `SurfaceStyle` geometries:
 * - `CLAY_3D`: soft dual raised highlight/shadow pearl surface
 * - `GLASS_FROSTED`: calm translucent neutral glass + subtle hairline border
 * - `HUD_CHAMFERED`: octagonal CutCornerShape + crisp tactical border
 * - `BRUTALIST_FLAT`: solid hard offset shadow (4dp x 4dp, zero blur) + thick dark border
 * - `DEFAULT`: soft elevated card + subtle border
 */
fun Modifier.venomSurface(
    ds: VenomDesignSystem,
    surfaceColor: Color = ds.colors.surface,
    borderColor: Color = ds.colors.outline,
    overrideCornerRadius: Dp? = null,
    overrideBorderWidth: Dp? = null,
    overrideHardOffset: Dp? = null,
    isElevated: Boolean = false
): Modifier {
    val cs = ds.cardStyle
    val corner = overrideCornerRadius ?: cs.cornerRadius
    val cut = cs.cutCornerSize
    val shape = venomSurfaceShape(corner, cut)
    val bw = overrideBorderWidth ?: cs.borderWidth
    val hardOff = overrideHardOffset ?: cs.hardOffsetShadowDp
    val fill = surfaceColor.copy(alpha = if (cs.surfaceStyle == SurfaceStyle.GLASS_FROSTED) cs.surfaceAlpha else 1f)

    return when (cs.surfaceStyle) {
        SurfaceStyle.BRUTALIST_FLAT -> this
            .hardOffsetShadow(
                offset = hardOff,
                color = ds.colors.outlineStrong,
                cornerRadius = corner,
                cutCornerSize = cut
            )
            .clip(shape)
            .background(fill)
            .border(width = bw.coerceAtLeast(2.dp), color = ds.colors.outlineStrong, shape = shape)

        SurfaceStyle.HUD_CHAMFERED -> this
            .clip(shape)
            .background(fill)
            .border(width = bw.coerceAtLeast(1.2.dp), color = borderColor, shape = shape)

        SurfaceStyle.CLAY_3D -> {
            val elev = (if (isElevated) cs.elevation + 3.dp else cs.elevation).coerceAtLeast(4.dp)
            this
                .shadow(
                    elevation = elev,
                    shape = shape,
                    ambientColor = ds.colors.onBackground.copy(alpha = 0.14f),
                    spotColor = ds.colors.onBackground.copy(alpha = 0.18f)
                )
                .clip(shape)
                .background(fill)
                .then(
                    if (bw > 0.dp) Modifier.border(bw, borderColor, shape) else Modifier
                )
        }

        SurfaceStyle.GLASS_FROSTED -> this
            .clip(shape)
            .background(fill)
            .border(width = bw.coerceAtLeast(0.8.dp), color = borderColor, shape = shape)

        SurfaceStyle.DEFAULT -> this
            .then(
                if (cs.elevation > 0.dp) {
                    Modifier.shadow(
                        elevation = cs.elevation,
                        shape = shape,
                        ambientColor = ds.colors.onBackground.copy(alpha = 0.10f),
                        spotColor = ds.colors.onBackground.copy(alpha = 0.12f)
                    )
                } else this
            )
            .clip(shape)
            .background(fill)
            .then(if (bw > 0.dp) Modifier.border(bw, borderColor, shape) else Modifier)
    }
}
