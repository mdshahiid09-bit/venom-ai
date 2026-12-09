package com.venomai.free.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.venomai.free.data.model.UltraBatterySaverConfig
import com.venomai.free.data.model.VenomUiState
import com.venomai.free.ui.components.GlassCard
import com.venomai.free.ui.theme.VenomColors

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun UltraBatterySaverScreen(
    uiState: VenomUiState,
    onBack: () -> Unit,
    onUpdateConfig: (UltraBatterySaverConfig) -> Unit,
    onFeedback: (String) -> Unit
) {
    val cfg = uiState.ultraBatterySaver
    var customThresholdInput by remember(cfg.autoThresholdPercent) {
        mutableStateOf(cfg.autoThresholdPercent.toString())
    }
    val presets = listOf(10, 15, 20, 30)

    SectionScaffold(
        title = "Ultra Battery Saver",
        subtitle = "Auto-threshold Orb FPS cap & proactive charger alerts",
        onBack = onBack
    ) {
        // Live Battery Status
        GlassCard(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = if (uiState.batteryLevelPercent >= 0) {
                            "Battery: ${uiState.batteryLevelPercent}% • ${if (uiState.isBatteryCharging) "Charging" else "On Battery"}"
                        } else {
                            "Battery monitor active"
                        },
                        style = MaterialTheme.typography.titleMedium,
                        color = VenomColors.TextPrimary,
                        fontWeight = FontWeight.Bold
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = if (cfg.enabled) {
                            "Ultra Battery Saver is ACTIVE (threshold ${cfg.autoThresholdPercent}%)."
                        } else {
                            "Auto-triggers at ${cfg.autoThresholdPercent}% when unplugged."
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = if (cfg.enabled) VenomColors.EmeraldAccent else VenomColors.TextSecondary
                    )
                }
                Switch(
                    checked = cfg.enabled,
                    onCheckedChange = { checked ->
                        onUpdateConfig(cfg.copy(enabled = checked))
                        onFeedback(if (checked) "Ultra Battery Saver enabled." else "Ultra Battery Saver disabled.")
                    }
                )
            }
        }

        Spacer(modifier = Modifier.height(14.dp))

        // Threshold Presets + Custom Input (5%-50%)
        GlassCard(modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(16.dp)) {
                Text(
                    text = "Auto-Trigger Threshold (${cfg.autoThresholdPercent}%)",
                    style = MaterialTheme.typography.titleMedium,
                    color = VenomColors.TextPrimary,
                    fontWeight = FontWeight.Bold
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = "When battery drops to or below this level (while not charging), Venom Ai caps Orb FPS and alerts you to plug in the charger.",
                    style = MaterialTheme.typography.bodySmall,
                    color = VenomColors.TextSecondary
                )
                Spacer(modifier = Modifier.height(10.dp))

                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    presets.forEach { pct ->
                        FilterChip(
                            selected = cfg.autoThresholdPercent == pct,
                            onClick = {
                                customThresholdInput = pct.toString()
                                onUpdateConfig(cfg.copy(autoThresholdPercent = pct))
                                onFeedback("Threshold set to $pct%.")
                            },
                            label = { Text("$pct%") },
                            border = BorderStroke(
                                1.dp,
                                if (cfg.autoThresholdPercent == pct) VenomColors.VioletAccent else Color(0x336B7CA8)
                            )
                        )
                    }
                }

                Spacer(modifier = Modifier.height(12.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    OutlinedTextField(
                        value = customThresholdInput,
                        onValueChange = { raw ->
                            customThresholdInput = raw.filter { it.isDigit() }.take(2)
                        },
                        label = { Text("Custom % (5–50)") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(14.dp)
                    )
                    Button(
                        onClick = {
                            val parsed = customThresholdInput.toIntOrNull()
                            if (parsed == null || parsed !in 5..50) {
                                onFeedback("Enter a percentage between 5 and 50.")
                            } else {
                                onUpdateConfig(cfg.copy(autoThresholdPercent = parsed))
                                onFeedback("Custom threshold set to $parsed%.")
                            }
                        },
                        shape = RoundedCornerShape(14.dp)
                    ) {
                        Text("Apply")
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(14.dp))

        // Power-Saving Options
        GlassCard(modifier = Modifier.fillMaxWidth()) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text(
                    text = "Power-Saving & Alert Controls",
                    style = MaterialTheme.typography.titleMedium,
                    color = VenomColors.TextPrimary,
                    fontWeight = FontWeight.Bold
                )

                UltraSaverToggleRow(
                    title = "Cap Orb FPS",
                    subtitle = "Limit animated Orb frame rate when Ultra Saver is active",
                    checked = cfg.capOrbFps,
                    onCheckedChange = { onUpdateConfig(cfg.copy(capOrbFps = it)) }
                )
                UltraSaverToggleRow(
                    title = "Pause Background Particles",
                    subtitle = "Disable extra glow/particle animations to reduce GPU draw",
                    checked = cfg.pauseParticles,
                    onCheckedChange = { onUpdateConfig(cfg.copy(pauseParticles = it)) }
                )
                UltraSaverToggleRow(
                    title = "Auto Voice Charger Alert",
                    subtitle = "AI proactively speaks a charger reminder when threshold is hit",
                    checked = cfg.autoVoiceAlert,
                    onCheckedChange = { onUpdateConfig(cfg.copy(autoVoiceAlert = it)) }
                )
                UltraSaverToggleRow(
                    title = "Local Charger Reminder",
                    subtitle = "Show an instant low-battery charger reminder even when offline",
                    checked = cfg.chargerReminderEnabled,
                    onCheckedChange = { onUpdateConfig(cfg.copy(chargerReminderEnabled = it)) }
                )
            }
        }
    }
}

@Composable
private fun UltraSaverToggleRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyMedium,
                color = VenomColors.TextPrimary,
                fontWeight = FontWeight.SemiBold
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = VenomColors.TextSecondary
            )
        }
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}
