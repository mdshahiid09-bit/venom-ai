package com.venomai.free.ui.designsystem

import androidx.annotation.DrawableRes
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.venomai.free.R
import java.util.Locale

@Composable
fun VenomCard(
    modifier: Modifier = Modifier,
    ds: VenomDesignSystem = LocalVenomDesignSystem.current,
    elevated: Boolean = false,
    padding: Dp = ds.spacing.cardPadding,
    onClick: (() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit
) {
    val bg = if (elevated) ds.colors.surfaceElevated else ds.colors.surface
    Column(
        modifier = modifier
            .fillMaxWidth()
            .venomSurface(ds = ds, surfaceColor = bg, isElevated = elevated)
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
            .padding(padding),
        content = content
    )
}

@Composable
fun VenomButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    primary: Boolean = true,
    enabled: Boolean = true,
    ds: VenomDesignSystem = LocalVenomDesignSystem.current,
    @DrawableRes leadingIconRes: Int? = null
) {
    val bs = ds.buttonStyle
    val shape = venomSurfaceShape(
        cornerRadius = if (bs.isPill) 999.dp else bs.cornerRadius,
        cutCornerSize = bs.cutCornerSize
    )
    val bg = when {
        !enabled -> ds.colors.surfaceVariant
        primary -> ds.colors.primary
        else -> ds.colors.surface
    }
    val fg = when {
        !enabled -> ds.colors.onSurfaceMuted
        primary -> ds.colors.onPrimary
        else -> ds.colors.onSurface
    }
    val borderCol = when {
        !enabled -> ds.colors.outline
        primary && ds.cardStyle.surfaceStyle == SurfaceStyle.BRUTALIST_FLAT -> ds.colors.outlineStrong
        primary -> ds.colors.primary
        else -> ds.colors.outlineStrong
    }
    val displayLabel = if (bs.textTransform == VenomTextTransform.UPPERCASE) {
        text.uppercase(Locale.ROOT)
    } else text

    Row(
        modifier = modifier
            .then(
                if (bs.hardOffsetShadowDp > 0.dp && enabled) {
                    Modifier.hardOffsetShadow(
                        offset = bs.hardOffsetShadowDp,
                        color = ds.colors.outlineStrong,
                        cornerRadius = if (bs.isPill) 999.dp else bs.cornerRadius,
                        cutCornerSize = bs.cutCornerSize
                    )
                } else if (bs.elevation > 0.dp && enabled) {
                    Modifier.shadow(
                        elevation = bs.elevation,
                        shape = shape,
                        ambientColor = (if (bs.useGlow) ds.colors.primary else ds.colors.onBackground).copy(alpha = 0.25f),
                        spotColor = (if (bs.useGlow) ds.colors.primary else ds.colors.onBackground).copy(alpha = 0.28f)
                    )
                } else Modifier
            )
            .clip(shape)
            .background(bg)
            .then(
                if (bs.borderWidth > 0.dp) Modifier.border(bs.borderWidth, borderCol, shape) else Modifier
            )
            .then(if (enabled) Modifier.clickable(onClick = onClick) else Modifier)
            .padding(horizontal = bs.horizontalPadding, vertical = bs.verticalPadding),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center
    ) {
        if (leadingIconRes != null) {
            Icon(
                painter = painterResource(id = leadingIconRes),
                contentDescription = null,
                tint = fg,
                modifier = Modifier.size(16.dp)
            )
            Spacer(modifier = Modifier.width(8.dp))
        }
        Text(
            text = displayLabel,
            style = MaterialTheme.typography.labelLarge.copy(
                fontFamily = ds.typography.fontFamily,
                fontWeight = ds.typography.composeTitleWeight,
                letterSpacing = ds.typography.letterSpacingSp.sp
            ),
            color = fg,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
fun VenomDivider(
    modifier: Modifier = Modifier,
    ds: VenomDesignSystem = LocalVenomDesignSystem.current
) {
    when (ds.dividerStyle) {
        DividerStyle.NONE_SOFT_GAP -> Spacer(modifier = modifier.height(ds.spacing.sectionSpacing * 0.55f))
        DividerStyle.HAIRLINE -> Box(
            modifier = modifier
                .fillMaxWidth()
                .height(0.8.dp)
                .background(ds.colors.outline)
        )
        DividerStyle.HEAVY_SOLID_BRUTAL -> Box(
            modifier = modifier
                .fillMaxWidth()
                .height(2.5.dp)
                .background(ds.colors.outlineStrong)
        )
        DividerStyle.DOUBLE_DASHED_HUD -> {
            val lineCol = ds.colors.primary.copy(alpha = 0.7f)
            Canvas(
                modifier = modifier
                    .fillMaxWidth()
                    .height(6.dp)
            ) {
                val dash = PathEffect.dashPathEffect(floatArrayOf(12f, 8f), 0f)
                drawLine(
                    color = lineCol,
                    start = Offset(0f, 1.5f),
                    end = Offset(size.width, 1.5f),
                    strokeWidth = 1.6f,
                    pathEffect = dash
                )
                drawLine(
                    color = lineCol.copy(alpha = 0.4f),
                    start = Offset(0f, size.height - 1.5f),
                    end = Offset(size.width, size.height - 1.5f),
                    strokeWidth = 1f
                )
            }
        }
    }
}

@Composable
fun VenomTopBar(
    title: String,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    ds: VenomDesignSystem = LocalVenomDesignSystem.current,
    @DrawableRes leftIconRes: Int = R.drawable.ic_menu,
    @DrawableRes rightIconRes: Int = R.drawable.ic_settings,
    onLeftClick: () -> Unit = {},
    onRightClick: () -> Unit = {}
) {
    val label = if (ds.buttonStyle.textTransform == VenomTextTransform.UPPERCASE) {
        title.uppercase(Locale.ROOT)
    } else title

    val iconBtnShape = when (ds.headerStyle) {
        HeaderStyle.TACTICAL_BORDERED_STRIP -> venomSurfaceShape(0.dp, 8.dp)
        HeaderStyle.FLAT_BORDERLESS -> RoundedCornerShape(6.dp)
        HeaderStyle.FLOATING_CIRCLES, HeaderStyle.CLAY_SOFT_RAISED -> CircleShape
    }

    val containerMod = when (ds.headerStyle) {
        HeaderStyle.TACTICAL_BORDERED_STRIP -> modifier
            .fillMaxWidth()
            .venomSurface(ds = ds, surfaceColor = ds.colors.surface, borderColor = ds.colors.primary.copy(alpha = 0.7f))
            .padding(horizontal = 12.dp, vertical = 10.dp)
        HeaderStyle.FLAT_BORDERLESS -> modifier
            .fillMaxWidth()
            .background(ds.colors.surface)
            .border(
                width = 0.dp,
                color = Color.Transparent
            )
            .padding(horizontal = 14.dp, vertical = 12.dp)
        HeaderStyle.CLAY_SOFT_RAISED -> modifier
            .fillMaxWidth()
            .venomSurface(ds = ds, surfaceColor = ds.colors.surfaceElevated, isElevated = true)
            .padding(horizontal = 14.dp, vertical = 10.dp)
        HeaderStyle.FLOATING_CIRCLES -> modifier
            .fillMaxWidth()
            .padding(horizontal = 4.dp, vertical = 6.dp)
    }

    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = containerMod,
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .then(
                        if (ds.headerStyle == HeaderStyle.FLAT_BORDERLESS && ds.cardStyle.surfaceStyle == SurfaceStyle.BRUTALIST_FLAT) {
                            Modifier
                                .hardOffsetShadow(2.dp, ds.colors.outlineStrong, 6.dp)
                                .clip(iconBtnShape)
                                .background(ds.colors.surfaceVariant)
                                .border(2.dp, ds.colors.outlineStrong, iconBtnShape)
                        } else if (ds.headerStyle == HeaderStyle.FLOATING_CIRCLES) {
                            Modifier
                                .clip(iconBtnShape)
                                .background(ds.colors.surface.copy(alpha = ds.cardStyle.surfaceAlpha))
                                .border(1.dp, ds.colors.outline, iconBtnShape)
                        } else {
                            Modifier
                                .clip(iconBtnShape)
                                .background(ds.colors.surfaceVariant)
                                .border(ds.cardStyle.borderWidth.coerceAtLeast(0.8.dp), ds.colors.outlineStrong.copy(alpha = 0.55f), iconBtnShape)
                        }
                    )
                    .clickable(onClick = onLeftClick),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    painter = painterResource(id = leftIconRes),
                    contentDescription = "Menu",
                    tint = ds.colors.icon,
                    modifier = Modifier.size(18.dp)
                )
            }

            Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.weight(1f).padding(horizontal = 10.dp)) {
                Text(
                    text = label,
                    style = MaterialTheme.typography.titleMedium.copy(
                        fontFamily = ds.typography.fontFamily,
                        fontWeight = ds.typography.composeTitleWeight,
                        letterSpacing = ds.typography.letterSpacingSp.sp
                    ),
                    color = ds.colors.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (!subtitle.isNullOrBlank()) {
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontFamily = ds.typography.fontFamily,
                            fontSize = 10.sp
                        ),
                        color = ds.colors.onSurfaceMuted,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            Box(
                modifier = Modifier
                    .size(40.dp)
                    .then(
                        if (ds.headerStyle == HeaderStyle.FLAT_BORDERLESS && ds.cardStyle.surfaceStyle == SurfaceStyle.BRUTALIST_FLAT) {
                            Modifier
                                .hardOffsetShadow(2.dp, ds.colors.outlineStrong, 6.dp)
                                .clip(iconBtnShape)
                                .background(ds.colors.primary)
                                .border(2.dp, ds.colors.outlineStrong, iconBtnShape)
                        } else if (ds.headerStyle == HeaderStyle.FLOATING_CIRCLES) {
                            Modifier
                                .clip(iconBtnShape)
                                .background(ds.colors.surface.copy(alpha = ds.cardStyle.surfaceAlpha))
                                .border(1.dp, ds.colors.outline, iconBtnShape)
                        } else {
                            Modifier
                                .clip(iconBtnShape)
                                .background(ds.colors.surfaceVariant)
                                .border(ds.cardStyle.borderWidth.coerceAtLeast(0.8.dp), ds.colors.outlineStrong.copy(alpha = 0.55f), iconBtnShape)
                        }
                    )
                    .clickable(onClick = onRightClick),
                contentAlignment = Alignment.Center
            ) {
                val rTint = if (ds.headerStyle == HeaderStyle.FLAT_BORDERLESS && ds.cardStyle.surfaceStyle == SurfaceStyle.BRUTALIST_FLAT) {
                    ds.colors.onPrimary
                } else ds.colors.icon
                Icon(
                    painter = painterResource(id = rightIconRes),
                    contentDescription = "Action",
                    tint = rTint,
                    modifier = Modifier.size(18.dp)
                )
            }
        }
        if (ds.headerStyle == HeaderStyle.FLAT_BORDERLESS && ds.cardStyle.surfaceStyle == SurfaceStyle.BRUTALIST_FLAT) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(2.5.dp)
                    .background(ds.colors.outlineStrong)
            )
        }
    }
}

@Composable
fun VenomBottomNav(
    activeIndex: Int,
    onSelectIndex: (Int) -> Unit,
    modifier: Modifier = Modifier,
    ds: VenomDesignSystem = LocalVenomDesignSystem.current,
    labels: List<String> = listOf("Home", "Chat", "Memory", "Vision"),
    @DrawableRes icons: List<Int> = listOf(
        R.drawable.ic_home,
        R.drawable.ic_chat,
        R.drawable.ic_spark,
        R.drawable.ic_camera
    )
) {
    val barModifier = when (ds.navBarStyle) {
        NavBarStyle.ELEVATED_CLAY_DOCK -> modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 6.dp)
            .venomSurface(ds = ds, surfaceColor = ds.colors.surfaceElevated, overrideCornerRadius = 32.dp, isElevated = true)
            .padding(horizontal = 8.dp, vertical = 8.dp)

        NavBarStyle.FLOATING_PILL -> modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 6.dp)
            .venomSurface(ds = ds, surfaceColor = ds.colors.surface, overrideCornerRadius = 32.dp)
            .padding(horizontal = 8.dp, vertical = 8.dp)

        NavBarStyle.CHAMFERED_HUD -> modifier
            .fillMaxWidth()
            .padding(horizontal = 10.dp, vertical = 4.dp)
            .venomSurface(
                ds = ds,
                surfaceColor = ds.colors.surface,
                borderColor = ds.colors.primary.copy(alpha = 0.85f),
                overrideBorderWidth = 1.5.dp
            )
            .padding(horizontal = 8.dp, vertical = 8.dp)

        NavBarStyle.FULL_WIDTH_FLAT -> modifier
            .fillMaxWidth()
            .background(ds.colors.surface)
            .border(width = ds.cardStyle.borderWidth.coerceAtLeast(1.dp), color = ds.colors.outlineStrong)
            .padding(horizontal = 8.dp, vertical = 10.dp)
    }

    Row(
        modifier = barModifier,
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        labels.indices.forEach { idx ->
            val selected = idx == activeIndex
            val itemShape = when (ds.navBarStyle) {
                NavBarStyle.CHAMFERED_HUD -> venomSurfaceShape(0.dp, 8.dp)
                NavBarStyle.FULL_WIDTH_FLAT -> RoundedCornerShape(6.dp)
                else -> RoundedCornerShape(22.dp)
            }
            val bg = if (selected) ds.colors.primary else Color.Transparent
            val fg = if (selected) ds.colors.onPrimary else ds.colors.iconMuted

            Column(
                modifier = Modifier
                    .weight(1f)
                    .padding(horizontal = 3.dp)
                    .clip(itemShape)
                    .background(bg)
                    .then(
                        if (selected && ds.navBarStyle == NavBarStyle.FULL_WIDTH_FLAT && ds.cardStyle.surfaceStyle == SurfaceStyle.BRUTALIST_FLAT) {
                            Modifier.border(2.dp, ds.colors.outlineStrong, itemShape)
                        } else Modifier
                    )
                    .clickable { onSelectIndex(idx) }
                    .padding(vertical = 7.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                Icon(
                    painter = painterResource(id = icons.getOrElse(idx) { R.drawable.ic_home }),
                    contentDescription = labels[idx],
                    tint = fg,
                    modifier = Modifier.size(18.dp)
                )
                Text(
                    text = if (ds.buttonStyle.textTransform == VenomTextTransform.UPPERCASE) {
                        labels[idx].uppercase(Locale.ROOT)
                    } else labels[idx],
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontFamily = ds.typography.fontFamily,
                        fontSize = 9.5.sp,
                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
                    ),
                    color = fg,
                    maxLines = 1
                )
            }
        }
    }
}

/**
 * Token-styled orb emblem demonstrating all 4 hero `OrbStyle` finishes:
 * SOFT_CLAY, LIQUID_GLASS, TACTICAL_HUD_RING, BOLD_POP_FLAT (ZERO triangles).
 */
@Composable
fun VenomDesignOrb(
    modifier: Modifier = Modifier,
    size: Dp = 76.dp,
    ds: VenomDesignSystem = LocalVenomDesignSystem.current
) {
    val c = ds.colors
    Box(
        modifier = modifier.size(size),
        contentAlignment = Alignment.Center
    ) {
        when (ds.orbStyle) {
            OrbStyle.SOFT_CLAY -> {
                Box(
                    modifier = Modifier
                        .size(size)
                        .shadow(14.dp, CircleShape, ambientColor = c.primary.copy(alpha = 0.28f), spotColor = c.primary.copy(alpha = 0.34f))
                        .clip(CircleShape)
                        .background(Brush.radialGradient(listOf(c.surfaceElevated, c.primary.copy(alpha = 0.55f), c.primary)))
                )
                Box(
                    modifier = Modifier
                        .size(size * 0.42f)
                        .clip(CircleShape)
                        .background(c.surfaceElevated.copy(alpha = 0.55f))
                )
            }
            OrbStyle.LIQUID_GLASS -> {
                Box(
                    modifier = Modifier
                        .size(size)
                        .clip(CircleShape)
                        .background(Brush.linearGradient(listOf(c.primary.copy(alpha = 0.32f), c.secondary.copy(alpha = 0.22f), c.surfaceElevated.copy(alpha = 0.6f))))
                        .border(1.2.dp, c.outline.copy(alpha = 0.85f), CircleShape)
                )
                Box(
                    modifier = Modifier
                        .size(size * 0.58f)
                        .clip(CircleShape)
                        .background(Brush.radialGradient(listOf(c.primary.copy(alpha = 0.72f), Color.Transparent)))
                )
            }
            OrbStyle.TACTICAL_HUD_RING -> {
                Canvas(modifier = Modifier.size(size)) {
                    val r = this.size.minDimension / 2f
                    drawCircle(
                        color = c.primary,
                        radius = r - 4f,
                        style = Stroke(width = 3f, pathEffect = PathEffect.dashPathEffect(floatArrayOf(18f, 10f), 0f))
                    )
                    drawCircle(
                        color = c.secondary,
                        radius = r * 0.72f,
                        style = Stroke(width = 2.5f)
                    )
                    drawCircle(
                        color = c.primary.copy(alpha = 0.28f),
                        radius = r * 0.44f
                    )
                    drawCircle(
                        color = c.primary,
                        radius = r * 0.20f
                    )
                }
            }
            OrbStyle.BOLD_POP_FLAT -> {
                Box(
                    modifier = Modifier
                        .size(size * 0.86f)
                        .hardOffsetShadow(5.dp, c.outlineStrong, cornerRadius = 999.dp)
                        .clip(CircleShape)
                        .background(c.primary)
                        .border(3.dp, c.outlineStrong, CircleShape),
                    contentAlignment = Alignment.Center
                ) {
                    Box(
                        modifier = Modifier
                            .size(size * 0.34f)
                            .clip(CircleShape)
                            .background(c.secondary)
                            .border(2.dp, c.outlineStrong, CircleShape)
                    )
                }
            }
        }
    }
}
