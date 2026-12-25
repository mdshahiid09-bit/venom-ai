package com.venomai.free.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import com.venomai.free.data.model.UiDesignTheme
import com.venomai.free.data.model.VenomSettings
import com.venomai.free.data.model.VenomUiState
import com.venomai.free.ui.components.GlassCard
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
    var lockedPrompt by remember { mutableStateOf<UiDesignTheme?>(null) }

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
                        containerColor = VenomColors.VioletAccent,
                        contentColor = VenomColors.onAccent(VenomColors.VioletAccent)
                    ),
                    shape = RoundedCornerShape(14.dp)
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
                    shape = RoundedCornerShape(14.dp)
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
                    val locked = !entitlements.isUiDesignAllowed(theme.id)
                    val isApplied = theme == savedTheme
                    val isSelected = theme == selectedTheme
                    GlassCard(
                        modifier = Modifier.weight(1f),
                        borderAccent = when {
                            isSelected -> theme.spec.accentPrimary
                            isApplied -> VenomColors.EmeraldAccent
                            else -> VenomColors.GlassBorderSubtle
                        },
                        onClick = {
                            if (locked) {
                                lockedPrompt = theme
                            } else {
                                selectedTheme = theme
                            }
                        }
                    ) {
                        Column(modifier = Modifier.fillMaxWidth()) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = if (locked) "LOCKED • PRO" else if (isApplied) "ACTIVE" else if (theme.spec.isDark) "DARK" else "LIGHT",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = when {
                                        locked -> VenomColors.AmberAccent
                                        isApplied -> VenomColors.EmeraldAccent
                                        else -> VenomColors.TextMuted
                                    },
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                ThemeSwatchPreview(theme = theme)
                            }
                            Spacer(modifier = Modifier.height(10.dp))
                            Text(
                                text = theme.displayName,
                                style = MaterialTheme.typography.titleSmall,
                                color = VenomColors.TextPrimary,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Spacer(modifier = Modifier.height(3.dp))
                            Text(
                                text = theme.subtitle,
                                style = MaterialTheme.typography.bodySmall,
                                color = VenomColors.TextSecondary,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
                if (rowThemes.size == 1) Spacer(modifier = Modifier.weight(1f))
            }
        }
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
