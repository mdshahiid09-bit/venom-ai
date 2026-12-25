package com.venomai.free.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.venomai.free.data.model.UiDesignTheme
import com.venomai.free.data.model.VenomSettings
import com.venomai.free.data.model.VenomUiState
import com.venomai.free.ui.components.GlassCard
import com.venomai.free.ui.designsystem.DesignSystemPreviewScreen
import com.venomai.free.ui.designsystem.LocalVenomDesignSystem
import com.venomai.free.ui.designsystem.VenomButton
import com.venomai.free.ui.designsystem.VenomDesignSystems
import com.venomai.free.ui.designsystem.venomSurface
import com.venomai.free.ui.designsystem.venomSurfaceShape
import com.venomai.free.ui.theme.ThemeContrastAudit
import com.venomai.free.ui.theme.VenomColors

/**
 * Phase 3: Dedicated UI/UX Design Studio Screen featuring 12 Paid-Only Full-App Design Systems
 * plus Default Clay reset. Transforms colors, surfaces, borders, and contrast app-wide.
 */
@Composable
fun UiDesignCustomizationScreen(
    uiState: VenomUiState,
    onBack: () -> Unit,
    onUpdateSettings: (String, (VenomSettings) -> VenomSettings) -> Unit,
    onOpenPlansLicense: () -> Unit
) {
    val entitlements = uiState.currentEntitlements()
    val savedTheme = UiDesignTheme.fromId(uiState.settings.uiDesignThemeId)
    var selectedTheme by remember(savedTheme) { mutableStateOf(savedTheme) }
    var previewingTheme by remember { mutableStateOf<UiDesignTheme?>(null) }
    var lockedPrompt by remember { mutableStateOf<UiDesignTheme?>(null) }
    val activeDs = LocalVenomDesignSystem.current

    SectionScaffold(
        title = "UI/UX Design Studio",
        subtitle = "12 Paid Full-App Design Systems • Active: ${savedTheme.displayName}",
        onBack = onBack
    ) {
        // Active preview summary & Apply/Reset controls
        GlassCard(
            modifier = Modifier.fillMaxWidth(),
            borderAccent = selectedTheme.spec.accentPrimary.copy(alpha = 0.7f)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = selectedTheme.displayName,
                        style = MaterialTheme.typography.titleMedium,
                        color = VenomColors.TextPrimary,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = selectedTheme.subtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = VenomColors.TextSecondary
                    )
                }
                Spacer(modifier = Modifier.width(8.dp))
                ThemeSwatchPreview(theme = selectedTheme)
            }

            Spacer(modifier = Modifier.height(14.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Button(
                    onClick = {
                        if (!entitlements.isUiDesignAllowed(selectedTheme.id)) {
                            lockedPrompt = selectedTheme
                        } else {
                            onUpdateSettings("UI Design set to ${selectedTheme.displayName}.") {
                                it.copy(uiDesignThemeId = selectedTheme.id)
                            }
                        }
                    },
                    enabled = selectedTheme != savedTheme,
                    modifier = Modifier.weight(1f).height(46.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = selectedTheme.spec.accentPrimary,
                        contentColor = ThemeContrastAudit.bestOnColor(selectedTheme.spec.accentPrimary),
                        disabledContainerColor = VenomColors.GlassFillStrong,
                        disabledContentColor = VenomColors.TextMuted
                    ),
                    shape = RoundedCornerShape(selectedTheme.spec.buttonCornerRadiusDp.dp)
                ) {
                    Text(
                        text = if (selectedTheme != savedTheme) "Apply Design" else "Applied",
                        fontWeight = FontWeight.Bold
                    )
                }

                OutlinedButton(
                    onClick = {
                        selectedTheme = UiDesignTheme.DEFAULT
                        if (savedTheme != UiDesignTheme.DEFAULT) {
                            onUpdateSettings("UI Design reset to Default Clay.") {
                                it.copy(uiDesignThemeId = UiDesignTheme.DEFAULT.id)
                            }
                        }
                    },
                    enabled = savedTheme != UiDesignTheme.DEFAULT || selectedTheme != UiDesignTheme.DEFAULT,
                    modifier = Modifier.height(46.dp),
                    border = BorderStroke(1.dp, VenomColors.GlassBorder),
                    shape = RoundedCornerShape(selectedTheme.spec.buttonCornerRadiusDp.dp)
                ) {
                    Text("Reset", color = VenomColors.TextPrimary, fontWeight = FontWeight.SemiBold)
                }
            }
        }

        Spacer(modifier = Modifier.height(10.dp))

        Text(
            text = "12 FULL-APP PRO DESIGN THEMES",
            style = MaterialTheme.typography.labelSmall,
            color = VenomColors.AmberAccent,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.padding(horizontal = 4.dp)
        )

        val pairs = remember { UiDesignTheme.paidThemes.chunked(2) }
        pairs.forEach { rowThemes ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                rowThemes.forEach { theme ->
                    val cardDs = remember(theme) { VenomDesignSystems.forTheme(theme) }
                    val locked = !entitlements.isUiDesignAllowed(theme.id)
                    val isApplied = theme == savedTheme
                    val isSelected = theme == selectedTheme
                    val cardBorderColor = when {
                        isSelected -> cardDs.colors.primary
                        isApplied -> cardDs.colors.success
                        else -> cardDs.colors.outline
                    }
                    val badgeLabel = when {
                        locked -> "PRO"
                        isApplied -> "ACTIVE"
                        cardDs.isHeroTheme -> "HERO"
                        cardDs.isDark -> "DARK"
                        else -> "LIGHT"
                    }
                    val badgeBg = when {
                        locked -> cardDs.colors.primary.copy(alpha = 0.20f)
                        isApplied -> cardDs.colors.success.copy(alpha = 0.22f)
                        else -> cardDs.colors.surfaceVariant
                    }
                    val badgeFg = ThemeContrastAudit.ensureReadableForeground(
                        preferred = when {
                            locked -> cardDs.colors.primary
                            isApplied -> cardDs.colors.success
                            else -> cardDs.colors.onSurface
                        },
                        background = cardDs.colors.surface,
                        minRatio = 3.5
                    )

                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .venomSurface(
                                ds = cardDs,
                                surfaceColor = cardDs.colors.surface,
                                borderColor = cardBorderColor
                            )
                            .clickable {
                                previewingTheme = theme
                            }
                            .padding(14.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = badgeLabel,
                                style = MaterialTheme.typography.labelSmall.copy(
                                    fontSize = 9.5.sp,
                                    fontFamily = cardDs.typography.fontFamily
                                ),
                                color = badgeFg,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                modifier = Modifier
                                    .clip(venomSurfaceShape(cardDs.buttonStyle.cornerRadius, if (cardDs.buttonStyle.cutCornerSize > 0.dp) 6.dp else 0.dp))
                                    .background(badgeBg)
                                    .padding(horizontal = 8.dp, vertical = 3.dp)
                            )
                            ThemeSwatchPreview(theme = theme)
                        }
                        Spacer(modifier = Modifier.height(10.dp))
                        // Full non-truncated title (no ugly ellipsis clipping!)
                        Text(
                            text = theme.displayName,
                            style = MaterialTheme.typography.titleSmall.copy(
                                fontSize = 13.sp,
                                lineHeight = 17.sp,
                                fontFamily = cardDs.typography.fontFamily,
                                fontWeight = cardDs.typography.composeTitleWeight
                            ),
                            color = cardDs.colors.onSurface,
                            maxLines = 2
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = theme.subtitle,
                            style = MaterialTheme.typography.bodySmall.copy(
                                fontSize = 11.sp,
                                lineHeight = 14.sp,
                                fontFamily = cardDs.typography.fontFamily
                            ),
                            color = cardDs.colors.onSurfaceMuted,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .height(24.dp)
                                    .clip(venomSurfaceShape(cardDs.buttonStyle.cornerRadius, if (cardDs.buttonStyle.cutCornerSize > 0.dp) 6.dp else 0.dp))
                                    .background(cardDs.colors.primary),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = "Tap to Preview",
                                    style = MaterialTheme.typography.labelSmall.copy(
                                        fontSize = 9.sp,
                                        fontFamily = cardDs.typography.fontFamily
                                    ),
                                    color = cardDs.colors.onPrimary,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1
                                )
                            }
                            Box(
                                modifier = Modifier
                                    .size(24.dp)
                                    .clip(venomSurfaceShape(cardDs.buttonStyle.cornerRadius, if (cardDs.buttonStyle.cutCornerSize > 0.dp) 6.dp else 0.dp))
                                    .background(cardDs.colors.secondary)
                            )
                        }
                    }
                }
                if (rowThemes.size == 1) Spacer(modifier = Modifier.weight(1f))
            }
        }
    }

    previewingTheme?.let { theme ->
        val locked = !entitlements.isUiDesignAllowed(theme.id)
        DesignSystemPreviewScreen(
            theme = theme,
            isLocked = locked,
            isAlreadyApplied = theme == savedTheme,
            onApply = {
                selectedTheme = theme
                previewingTheme = null
                onUpdateSettings("UI Design set to ${theme.displayName}.") {
                    it.copy(uiDesignThemeId = theme.id)
                }
            },
            onUpgrade = {
                previewingTheme = null
                lockedPrompt = theme
            },
            onCancel = { previewingTheme = null }
        )
    }

    lockedPrompt?.let { theme ->
        AlertDialog(
            onDismissRequest = { lockedPrompt = null },
            title = { Text("${theme.displayName} (PRO)", fontWeight = FontWeight.Bold) },
            text = {
                Text("${theme.subtitle}. Upgrade to Venom PRO or MAX to unlock all 12 Full-App UI/UX Design Themes.")
            },
            confirmButton = {
                Button(onClick = {
                    lockedPrompt = null
                    onOpenPlansLicense()
                }) {
                    Text("Upgrade Plan")
                }
            },
            dismissButton = {
                TextButton(onClick = { lockedPrompt = null }) {
                    Text("Not Now")
                }
            }
        )
    }
}

@Composable
private fun ThemeSwatchPreview(theme: UiDesignTheme) {
    val s = theme.spec
    Box(
        modifier = Modifier
            .size(34.dp)
            .clip(CircleShape)
            .background(Brush.linearGradient(listOf(s.bgTop, s.surface, s.accentPrimary)))
            .border(1.5.dp, s.accentPrimary, CircleShape),
        contentAlignment = Alignment.Center
    ) {
        Box(
            modifier = Modifier
                .size(12.dp)
                .clip(CircleShape)
                .background(s.accentSecondary)
        )
    }
}
