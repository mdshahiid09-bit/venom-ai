package com.venomai.free.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.venomai.free.data.live.BargeInGateMode
import com.venomai.free.data.model.BargeInSensitivity
import com.venomai.free.data.model.VenomUiState
import com.venomai.free.ui.components.GlassCard
import com.venomai.free.ui.theme.VenomColors

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun InterruptBargeInScreen(
    uiState: VenomUiState,
    onBack: () -> Unit,
    onToggleBargeIn: (Boolean) -> Unit,
    onToggleAntiSelfInterrupt: (Boolean) -> Unit,
    onSelectSensitivity: (BargeInSensitivity) -> Unit,
    onSelectCooldownMs: (Int) -> Unit,
    onSelectGateMode: (BargeInGateMode) -> Unit = {},
    onManualInterruptNow: () -> Unit,
    onRefreshTelemetry: () -> Unit,
    onResetTelemetry: () -> Unit
) {
    val s = uiState.settings
    val tel = uiState.interruptTelemetry

    SectionScaffold(
        title = "Interrupt & Barge-In",
        subtitle = "Voice interruption control & anti-echo self-interrupt guard",
        onBack = onBack
    ) {
        GlassCard(
            modifier = Modifier.fillMaxWidth(),
            borderAccent = VenomColors.CyanAccent.copy(alpha = 0.7f)
        ) {
            Text(
                text = "Interrupt & Barge-In Controls",
                style = MaterialTheme.typography.titleLarge,
                color = VenomColors.TextPrimary
            )
            Spacer(modifier = Modifier.height(10.dp))
            InterruptToggleRow(
                title = "Voice Barge-In (Speak to Interrupt)",
                subtitle = if (uiState.isBargeInEnabled) {
                    "ON: Speaking mid-sentence interrupts AI playback immediately after confirmation."
                } else {
                    "OFF: AI finishes speaking uninterrupted; server echo interrupts are suppressed."
                },
                checked = uiState.isBargeInEnabled,
                onCheckedChange = onToggleBargeIn
            )
            Spacer(modifier = Modifier.height(14.dp))
            InterruptToggleRow(
                title = "Anti-Self-Interrupt Echo Guard",
                subtitle = "Prevents Venom AI's loudspeaker voice & room echo tail from falsely interrupting itself.",
                checked = s.antiSelfInterruptGuardEnabled,
                onCheckedChange = onToggleAntiSelfInterrupt
            )
            Spacer(modifier = Modifier.height(14.dp))
            InterruptToggleRow(
                title = "Noisy Mode (Stop Word / Tap Only)",
                subtitle = "Disables automatic voice interruption around TV or loud crowds. Only saying 'Stop', 'Ruko', 'Bas' or tapping stops playback.",
                checked = s.bargeInGateMode == BargeInGateMode.NOISY_MODE,
                onCheckedChange = { enabled ->
                    onSelectGateMode(
                        if (enabled) BargeInGateMode.NOISY_MODE else BargeInGateMode.DUAL_GATE_SMART
                    )
                }
            )
        }

        Spacer(modifier = Modifier.height(14.dp))

        GlassCard(
            modifier = Modifier.fillMaxWidth(),
            borderAccent = VenomColors.VioletAccent.copy(alpha = 0.65f)
        ) {
            Text(
                text = "Dual-Gate Smart Mode (Default)",
                style = MaterialTheme.typography.titleMedium,
                color = VenomColors.TextPrimary,
                fontWeight = FontWeight.Bold
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = "Auto-adapts to room noise: responsive ducking in quiet rooms, strict SNR + Owner Voiceprint in loud crowds.",
                style = MaterialTheme.typography.bodySmall,
                color = VenomColors.TextSecondary
            )
            Spacer(modifier = Modifier.height(8.dp))
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                BargeInGateMode.entries.forEach { mode ->
                    FilterChip(
                        selected = s.bargeInGateMode == mode,
                        onClick = { onSelectGateMode(mode) },
                        label = { Text(mode.label) }
                    )
                }
            }

            Spacer(modifier = Modifier.height(12.dp))
            Text(
                text = "Speak-to-Interrupt Sensitivity",
                style = MaterialTheme.typography.titleMedium,
                color = VenomColors.TextPrimary,
                fontWeight = FontWeight.Bold
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = "Strict requires sustained voiced speech above room echo; Instant reacts faster.",
                style = MaterialTheme.typography.bodySmall,
                color = VenomColors.TextSecondary
            )
            Spacer(modifier = Modifier.height(8.dp))
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                BargeInSensitivity.entries.forEach { option ->
                    FilterChip(
                        selected = s.bargeInSensitivity == option,
                        onClick = { onSelectSensitivity(option) },
                        label = { Text(option.label) }
                    )
                }
            }

            Spacer(modifier = Modifier.height(12.dp))
            Text(
                text = "Re-Interrupt Cooldown (${s.bargeInCooldownMs}ms)",
                style = MaterialTheme.typography.titleMedium,
                color = VenomColors.TextPrimary,
                fontWeight = FontWeight.Bold
            )
            Spacer(modifier = Modifier.height(6.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(500, 850, 1200).forEach { ms ->
                    FilterChip(
                        selected = s.bargeInCooldownMs == ms,
                        onClick = { onSelectCooldownMs(ms) },
                        label = { Text("${ms}ms") }
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(14.dp))

        GlassCard(
            modifier = Modifier.fillMaxWidth(),
            borderAccent = VenomColors.EmeraldAccent.copy(alpha = 0.65f)
        ) {
            Text(
                text = "Live Interrupt Telemetry & Actions",
                style = MaterialTheme.typography.titleMedium,
                color = VenomColors.TextPrimary,
                fontWeight = FontWeight.Bold
            )
            Spacer(modifier = Modifier.height(8.dp))
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    text = "Environment: ${tel.ambientEnvironmentLabel}",
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = if (tel.isCrowdShieldActive) VenomColors.AmberAccent else VenomColors.EmeraldAccent
                )
                Text(
                    text = "Ambient Floor: ${tel.ambientNoiseDbFs.toInt()} dBFS • Last SNR: ${tel.lastSnrDb.toInt()} dB",
                    style = MaterialTheme.typography.bodySmall,
                    color = VenomColors.TextSecondary
                )
                Text(
                    text = "Owner Voiceprint Gate: ${if (tel.ownerGateRequired) "Required (Crowd / Owner Lock)" else "Optional in Quiet Room"}",
                    style = MaterialTheme.typography.bodySmall,
                    color = if (tel.ownerGateRequired) VenomColors.CyanAccent else VenomColors.TextSecondary
                )
                Text(
                    text = "Hardware Audio FX: AEC ${if (tel.aecHardwareActive) "ON" else "OFF (Software Guard)"} • NS ${if (tel.nsHardwareActive) "ON" else "OFF"} • AGC ${if (tel.agcHardwareActive) "ON" else "OFF"}",
                    style = MaterialTheme.typography.bodyMedium,
                    color = VenomColors.TextPrimary
                )
                Text(
                    text = "Confirmed User Barge-Ins: ${tel.confirmedBargeInCount}",
                    style = MaterialTheme.typography.bodyMedium,
                    color = VenomColors.EmeraldAccent
                )
                Text(
                    text = "Blocked False Echo Self-Interrupts: ${tel.suppressedEchoInterruptCount}",
                    style = MaterialTheme.typography.bodyMedium,
                    color = VenomColors.CyanAccent
                )
                Text(
                    text = "Last Interrupt Reason: ${tel.lastInterruptReason}",
                    style = MaterialTheme.typography.bodySmall,
                    color = VenomColors.TextSecondary
                )
            }

            Spacer(modifier = Modifier.height(12.dp))
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Button(
                    onClick = onManualInterruptNow,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = VenomColors.CrimsonAccent,
                        contentColor = Color.White
                    )
                ) {
                    Text("Interrupt AI Now")
                }
                OutlinedButton(onClick = onRefreshTelemetry) {
                    Text("Refresh")
                }
                OutlinedButton(onClick = onResetTelemetry) {
                    Text("Reset Counters")
                }
            }
        }
    }
}

@Composable
private fun InterruptToggleRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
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
