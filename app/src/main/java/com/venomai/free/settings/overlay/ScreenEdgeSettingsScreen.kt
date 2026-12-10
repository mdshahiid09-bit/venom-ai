package com.venomai.free.settings.overlay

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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.venomai.free.data.model.PlanTier
import com.venomai.free.data.model.VenomUiState
import com.venomai.free.overlay.edge.EdgeAnimationStyle
import com.venomai.free.overlay.edge.EdgeStyleRegistry
import com.venomai.free.overlay.edge.EdgeVisionOverlayController
import com.venomai.free.overlay.edge.EdgeVisionRepository
import com.venomai.free.ui.components.GlassCard
import com.venomai.free.ui.screens.SectionScaffold
import com.venomai.free.ui.theme.VenomColors

@Composable
fun ScreenEdgeSettingsScreen(
    uiState: VenomUiState,
    onBack: () -> Unit,
    onOpenUpgrade: () -> Unit
) {
    val context = LocalContext.current
    EdgeVisionRepository.init(context)
    val settings by EdgeVisionRepository.settingsFlow.collectAsState()
    val isPaidPlan = uiState.currentEntitlements().effectivePlan != PlanTier.FREE
    var selectedStyleId by remember(settings.activeStyleId) { mutableStateOf(settings.activeStyleId) }
    var upgradePromptStyle by remember { mutableStateOf<EdgeAnimationStyle?>(null) }

    val activeStyle = EdgeStyleRegistry.getOrDefault(settings.activeStyleId)

    SectionScaffold(
        title = "Screen Vision & Edge Glow",
        subtitle = "4-side running neon border when Venom AI views your screen",
        onBack = onBack
    ) {
        GlassCard(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "4-Side Screen Edge Animation",
                        color = VenomColors.TextPrimary,
                        fontWeight = FontWeight.Bold,
                        fontSize = 15.sp
                    )
                    Text(
                        text = "Shows thin running neon lines on all 4 edges when AI reads your screen",
                        color = VenomColors.TextSecondary,
                        fontSize = 12.sp
                    )
                }
                Switch(
                    checked = settings.enabled,
                    onCheckedChange = { enabled ->
                        EdgeVisionRepository.update(context) { it.copy(enabled = enabled) }
                    }
                )
            }
        }

        GlassCard(modifier = Modifier.fillMaxWidth()) {
            Text(
                text = "Edge Neon Styles (1 Free + 10 PRO)",
                color = VenomColors.TextPrimary,
                fontWeight = FontWeight.Bold,
                fontSize = 15.sp
            )
            Text(
                text = "Active: ${activeStyle.name}",
                color = VenomColors.CyanAccent,
                fontSize = 12.sp
            )
            Spacer(modifier = Modifier.height(10.dp))

            EdgeStyleRegistry.styles.chunked(2).forEach { pair ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    pair.forEach { style ->
                        val isSelected = style.id == selectedStyleId
                        val isApplied = style.id == settings.activeStyleId
                        val isLocked = style.isPremium && !isPaidPlan
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(14.dp))
                                .background(Color(0xFF0E162B))
                                .border(
                                    width = if (isSelected) 2.dp else 1.dp,
                                    brush = Brush.horizontalGradient(style.colors),
                                    shape = RoundedCornerShape(14.dp)
                                )
                                .clickable {
                                    selectedStyleId = style.id
                                    if (isLocked) upgradePromptStyle = style
                                }
                                .padding(10.dp)
                        ) {
                            Column {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(6.dp)
                                        .clip(RoundedCornerShape(999.dp))
                                        .background(Brush.horizontalGradient(style.colors))
                                )
                                Spacer(modifier = Modifier.height(6.dp))
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = style.name,
                                        color = VenomColors.TextPrimary,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 12.sp
                                    )
                                    when {
                                        isApplied -> Text("✓", color = VenomColors.EmeraldAccent, fontWeight = FontWeight.ExtraBold)
                                        isLocked -> Text("🔒 PRO", color = VenomColors.AmberAccent, fontSize = 10.sp)
                                        else -> Text("FREE", color = VenomColors.CyanAccent, fontSize = 10.sp)
                                    }
                                }
                                Text(
                                    text = style.subtitle,
                                    color = VenomColors.TextSecondary,
                                    fontSize = 10.sp,
                                    maxLines = 2
                                )
                            }
                        }
                    }
                    if (pair.size == 1) Spacer(modifier = Modifier.weight(1f))
                }
            }

            Spacer(modifier = Modifier.height(10.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedButton(
                    onClick = {
                        EdgeVisionOverlayController.show(context, durationMs = 4000L, overrideStyleId = selectedStyleId)
                    },
                    modifier = Modifier.weight(1f),
                    border = BorderStroke(1.dp, VenomColors.CyanAccent)
                ) {
                    Text("Preview", color = VenomColors.CyanAccent)
                }
                Button(
                    onClick = {
                        val chosen = EdgeStyleRegistry.getOrDefault(selectedStyleId)
                        if (chosen.isPremium && !isPaidPlan) {
                            upgradePromptStyle = chosen
                        } else {
                            EdgeVisionRepository.update(context) {
                                it.copy(
                                    activeStyleId = chosen.id,
                                    savedPremiumStyleId = if (chosen.isPremium) chosen.id else it.savedPremiumStyleId
                                )
                            }
                        }
                    },
                    modifier = Modifier.weight(1f),
                    colors = ButtonDefaults.buttonColors(containerColor = VenomColors.CyanAccent)
                ) {
                    Text("Apply", color = Color.Black, fontWeight = FontWeight.Bold)
                }
            }
        }

        GlassCard(modifier = Modifier.fillMaxWidth()) {
            Text(
                text = "Line Thickness & Speed",
                color = VenomColors.TextPrimary,
                fontWeight = FontWeight.Bold,
                fontSize = 15.sp
            )
            Spacer(modifier = Modifier.height(8.dp))
            Text("Thickness (${String.format("%.1f", settings.thicknessDp)} dp)", color = VenomColors.TextSecondary, fontSize = 12.sp)
            Slider(
                value = settings.thicknessDp,
                onValueChange = { v -> EdgeVisionRepository.update(context) { it.copy(thicknessDp = v) } },
                valueRange = 2f..8f
            )
            Text("Animation Speed (${String.format("%.1fx", settings.speedMultiplier)})", color = VenomColors.TextSecondary, fontSize = 12.sp)
            Slider(
                value = settings.speedMultiplier,
                onValueChange = { v -> EdgeVisionRepository.update(context) { it.copy(speedMultiplier = v) } },
                valueRange = 0.4f..2.5f
            )
            Text("Glow Intensity (${(settings.glowIntensity * 100).toInt()}%)", color = VenomColors.TextSecondary, fontSize = 12.sp)
            Slider(
                value = settings.glowIntensity,
                onValueChange = { v -> EdgeVisionRepository.update(context) { it.copy(glowIntensity = v) } },
                valueRange = 0.1f..1.0f
            )
            OutlinedButton(
                onClick = { EdgeVisionRepository.resetToDefault(context) },
                modifier = Modifier.fillMaxWidth(),
                border = BorderStroke(1.dp, Color(0xFFFB7185))
            ) {
                Text("Reset to Default", color = Color(0xFFFB7185))
            }
        }
    }

    upgradePromptStyle?.let { locked ->
        AlertDialog(
            onDismissRequest = { upgradePromptStyle = null },
            title = { Text("${locked.name} is a PRO Edge Animation") },
            text = { Text("Upgrade to PRO or MAX to apply this 4-side neon edge animation. You can preview it right now!") },
            confirmButton = {
                Button(onClick = {
                    upgradePromptStyle = null
                    onOpenUpgrade()
                }) { Text("Upgrade Plan") }
            },
            dismissButton = {
                TextButton(onClick = {
                    val id = locked.id
                    upgradePromptStyle = null
                    EdgeVisionOverlayController.show(context, durationMs = 4000L, overrideStyleId = id)
                }) { Text("Preview") }
            }
        )
    }
}
