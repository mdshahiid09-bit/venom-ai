package com.venomai.free.ui.designsystem

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.venomai.free.R
import com.venomai.free.data.model.UiDesignTheme

/**
 * Full-Screen Interactive Preview opened before applying any theme in UI/UX Design Studio.
 * Renders a real live Header, Card, Orb, Chips, Input field, Primary/Secondary Buttons,
 * List Row, and Bottom Nav Bar using that theme's exact `VenomDesignSystem` tokens.
 */
@Composable
fun DesignSystemPreviewScreen(
    theme: UiDesignTheme,
    isLocked: Boolean,
    isAlreadyApplied: Boolean,
    onApply: () -> Unit,
    onUpgrade: () -> Unit,
    onCancel: () -> Unit
) {
    val ds = remember(theme) { VenomDesignSystems.forTheme(theme) }
    var sampleInput by remember { mutableStateOf("Build a responsive portfolio") }
    var activeNavTab by remember { mutableStateOf(0) }
    var selectedChip by remember { mutableStateOf(0) }

    Dialog(
        onDismissRequest = onCancel,
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false
        )
    ) {
        CompositionLocalProvider(LocalVenomDesignSystem provides ds) {
            val c = ds.colors
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .background(c.background)
                    .statusBarsPadding()
                    .navigationBarsPadding()
            ) {
                // Live Sample Header (exact HeaderStyle)
                Box(modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)) {
                    VenomTopBar(
                        title = ds.displayName,
                        subtitle = if (ds.isDark) "DARK DESIGN SYSTEM" else "LIGHT DESIGN SYSTEM",
                        leftIconRes = R.drawable.ic_close,
                        rightIconRes = R.drawable.ic_spark,
                        onLeftClick = onCancel,
                        onRightClick = {}
                    )
                }

                // Scrollable Interactive Live Sandbox
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = 16.dp, vertical = 6.dp),
                    verticalArrangement = Arrangement.spacedBy(ds.spacing.sectionSpacing)
                ) {
                    // Badge strip + orb hero
                    VenomCard(elevated = true) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(
                                modifier = Modifier.weight(1f),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    PreviewBadge(
                                        text = if (ds.isDark) "DARK" else "LIGHT",
                                        bg = c.surfaceVariant,
                                        fg = c.onSurface,
                                        ds = ds
                                    )
                                    PreviewBadge(
                                        text = ds.cardStyle.surfaceStyle.name.replace('_', ' '),
                                        bg = c.primary.copy(alpha = 0.16f),
                                        fg = c.onSurface,
                                        ds = ds
                                    )
                                }
                                Text(
                                    text = "Live System Preview",
                                    style = MaterialTheme.typography.titleMedium.copy(
                                        fontFamily = ds.typography.fontFamily,
                                        fontWeight = ds.typography.composeTitleWeight
                                    ),
                                    color = c.onSurface
                                )
                                Text(
                                    text = ds.subtitle,
                                    style = MaterialTheme.typography.bodySmall.copy(
                                        fontFamily = ds.typography.fontFamily
                                    ),
                                    color = c.onSurfaceMuted
                                )
                            }
                            Spacer(modifier = Modifier.width(12.dp))
                            VenomDesignOrb(size = 64.dp, ds = ds)
                        }

                        Spacer(modifier = Modifier.height(12.dp))
                        VenomDivider(ds = ds)
                        Spacer(modifier = Modifier.height(10.dp))

                        // Interactive Chips
                        val chipLabels = listOf("Overview", "Geometry", "Contrast")
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            chipLabels.forEachIndexed { i, label ->
                                val active = selectedChip == i
                                val chipShape = venomSurfaceShape(
                                    if (ds.buttonStyle.isPill) 999.dp else ds.buttonStyle.cornerRadius,
                                    ds.buttonStyle.cutCornerSize
                                )
                                Text(
                                    text = label,
                                    style = MaterialTheme.typography.labelSmall.copy(
                                        fontFamily = ds.typography.fontFamily,
                                        fontWeight = FontWeight.SemiBold
                                    ),
                                    color = if (active) c.onPrimary else c.onSurface,
                                    modifier = Modifier
                                        .clip(chipShape)
                                        .background(if (active) c.primary else c.surfaceVariant)
                                        .border(
                                            width = ds.cardStyle.borderWidth.coerceAtLeast(0.8.dp),
                                            color = if (active) c.primary else c.outlineStrong.copy(alpha = 0.45f),
                                            shape = chipShape
                                        )
                                        .clickable { selectedChip = i }
                                        .padding(horizontal = 12.dp, vertical = 7.dp)
                                )
                            }
                        }
                    }

                    // Sample Input Field
                    VenomCard {
                        Text(
                            text = "Sample Prompt Input",
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontFamily = ds.typography.fontFamily,
                                fontWeight = FontWeight.SemiBold
                            ),
                            color = c.onSurfaceMuted
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                        val inputShape = venomSurfaceShape(
                            ds.cardStyle.cornerRadius.coerceAtMost(18.dp),
                            ds.cardStyle.cutCornerSize
                        )
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(inputShape)
                                .background(c.surfaceVariant)
                                .border(ds.cardStyle.borderWidth.coerceAtLeast(1.dp), c.outlineStrong.copy(alpha = 0.6f), inputShape)
                                .padding(horizontal = 14.dp, vertical = 12.dp)
                        ) {
                            BasicTextField(
                                value = sampleInput,
                                onValueChange = { sampleInput = it },
                                singleLine = true,
                                textStyle = MaterialTheme.typography.bodyMedium.copy(
                                    color = c.onSurface,
                                    fontFamily = ds.typography.fontFamily
                                ),
                                cursorBrush = SolidColor(c.primary),
                                modifier = Modifier.fillMaxWidth()
                            )
                        }

                        Spacer(modifier = Modifier.height(14.dp))

                        // Primary + Secondary Buttons
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            VenomButton(
                                text = "Primary Action",
                                onClick = {},
                                primary = true,
                                leadingIconRes = R.drawable.ic_bolt,
                                ds = ds,
                                modifier = Modifier.weight(1f)
                            )
                            VenomButton(
                                text = "Secondary",
                                onClick = {},
                                primary = false,
                                ds = ds,
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }

                    // Sample List Row Card
                    VenomCard(padding = 12.dp) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(38.dp)
                                    .clip(venomSurfaceShape(12.dp, ds.buttonStyle.cutCornerSize))
                                    .background(c.secondary.copy(alpha = 0.2f)),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    painter = painterResource(id = R.drawable.ic_layers),
                                    contentDescription = null,
                                    tint = c.icon,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Semantic Surface Row",
                                    style = MaterialTheme.typography.bodyMedium.copy(
                                        fontFamily = ds.typography.fontFamily,
                                        fontWeight = FontWeight.SemiBold
                                    ),
                                    color = c.onSurface,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = "Nav: ${ds.navBarStyle.name.replace('_', ' ')} · Font: ${ds.typography.fontToken.name}",
                                    style = MaterialTheme.typography.labelSmall.copy(
                                        fontFamily = ds.typography.fontFamily,
                                        fontSize = 10.sp
                                    ),
                                    color = c.onSurfaceMuted,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            Box(
                                modifier = Modifier
                                    .size(8.dp)
                                    .clip(CircleShape)
                                    .background(c.success)
                            )
                        }
                    }

                    // Live Bottom Nav Bar Preview
                    Text(
                        text = "Bottom Navigation Style",
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontFamily = ds.typography.fontFamily,
                            fontWeight = FontWeight.SemiBold
                        ),
                        color = c.onSurfaceMuted,
                        modifier = Modifier.padding(horizontal = 4.dp)
                    )
                    VenomBottomNav(
                        activeIndex = activeNavTab,
                        onSelectIndex = { activeNavTab = it },
                        ds = ds
                    )
                }

                // Pinned Apply / Cancel Footer
                VenomDivider(ds = ds)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(c.surface)
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    VenomButton(
                        text = "Cancel",
                        onClick = onCancel,
                        primary = false,
                        ds = ds,
                        modifier = Modifier.weight(0.9f)
                    )
                    VenomButton(
                        text = when {
                            isLocked -> "Upgrade to Apply"
                            isAlreadyApplied -> "Active Theme"
                            else -> "Apply Theme"
                        },
                        onClick = {
                            if (isLocked) onUpgrade() else onApply()
                        },
                        primary = true,
                        enabled = isLocked || !isAlreadyApplied,
                        ds = ds,
                        modifier = Modifier.weight(1.3f)
                    )
                }
            }
        }
    }
}

@Composable
private fun PreviewBadge(
    text: String,
    bg: androidx.compose.ui.graphics.Color,
    fg: androidx.compose.ui.graphics.Color,
    ds: VenomDesignSystem
) {
    val shape = venomSurfaceShape(
        if (ds.buttonStyle.isPill) 999.dp else ds.buttonStyle.cornerRadius,
        if (ds.buttonStyle.cutCornerSize > 0.dp) 6.dp else 0.dp
    )
    Text(
        text = text,
        style = MaterialTheme.typography.labelSmall.copy(
            fontFamily = ds.typography.fontFamily,
            fontSize = 9.5.sp,
            fontWeight = FontWeight.Bold
        ),
        color = fg,
        maxLines = 1,
        modifier = Modifier
            .clip(shape)
            .background(bg)
            .padding(horizontal = 8.dp, vertical = 3.dp)
    )
}
