package com.venomai.free.ui.screens

import androidx.annotation.DrawableRes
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.venomai.free.BuildConfig
import com.venomai.free.R
import com.venomai.free.data.model.VenomPresets
import com.venomai.free.data.model.VenomSettings
import com.venomai.free.data.model.VenomUiState
import com.venomai.free.ui.components.GlassCard
import com.venomai.free.ui.components.GlassIconButton
import com.venomai.free.ui.theme.VenomColors

private enum class MenuModule {
    HUB,
    TELEMETRY,
    LOCALE_STUDIO
}

@Composable
fun MenuHubScreen(
    uiState: VenomUiState,
    onBack: () -> Unit,
    onOpenSettings: () -> Unit,
    onOpenChat: () -> Unit,
    onCheckUpdates: () -> Unit,
    onUpdateSettings: ((VenomSettings) -> VenomSettings) -> Unit
) {
    var activeModule by remember { mutableStateOf(MenuModule.HUB) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .statusBarsPadding()
            .navigationBarsPadding()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            GlassIconButton(
                iconRes = R.drawable.ic_arrow_back,
                contentDescription = "Back",
                onClick = {
                    if (activeModule == MenuModule.HUB) onBack() else activeModule = MenuModule.HUB
                }
            )
            Spacer(modifier = Modifier.width(14.dp))
            Column {
                Text(
                    text = when (activeModule) {
                        MenuModule.HUB -> "Command Modules"
                        MenuModule.TELEMETRY -> "Live Audio Telemetry"
                        MenuModule.LOCALE_STUDIO -> "Accent & Locale Studio"
                    },
                    style = MaterialTheme.typography.headlineSmall,
                    color = VenomColors.TextPrimary
                )
                Text(
                    text = when (activeModule) {
                        MenuModule.HUB -> "Modular workspace built for future upgrades"
                        MenuModule.TELEMETRY -> "Real-time WebSocket & PCM audio metrics"
                        MenuModule.LOCALE_STUDIO -> "Gemini 3.8 Live regional voice conditioning"
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    color = VenomColors.TextSecondary
                )
            }
        }

        when (activeModule) {
            MenuModule.HUB -> {
                ModuleCard(
                    iconRes = R.drawable.ic_bolt,
                    accent = VenomColors.CyanAccent,
                    title = "Live Audio Telemetry",
                    subtitle = "Inspect real-time WebSocket handshake latency, 16kHz/24kHz PCM stream stats, and hardware AEC/NS status.",
                    badge = if (uiState.telemetry.handshakeLatencyMs > 0) "${uiState.telemetry.handshakeLatencyMs} ms" else "READY",
                    onClick = { activeModule = MenuModule.TELEMETRY }
                )

                ModuleCard(
                    iconRes = R.drawable.ic_speaker,
                    accent = VenomColors.VioletAccent,
                    title = "Accent & Locale Studio",
                    subtitle = "Configure BCP-47 voice conditioning (${uiState.settings.languageCode}) for Gemini 3.8 Live native audio.",
                    badge = uiState.settings.languageCode,
                    onClick = { activeModule = MenuModule.LOCALE_STUDIO }
                )

                ModuleCard(
                    iconRes = R.drawable.ic_chat,
                    accent = VenomColors.EmeraldAccent,
                    title = "Live Transcript Archive",
                    subtitle = "Review, copy, or manage ${uiState.transcripts.size} saved live voice transcript entries.",
                    badge = "${uiState.transcripts.size} MSG",
                    onClick = onOpenChat
                )

                ModuleCard(
                    iconRes = R.drawable.ic_update,
                    accent = VenomColors.AmberAccent,
                    title = "Software Update Center",
                    subtitle = "Check GitHub Releases for Venom Ai upgrades beyond v${BuildConfig.VERSION_NAME}.",
                    badge = "v${BuildConfig.VERSION_NAME}",
                    onClick = onCheckUpdates
                )

                ModuleCard(
                    iconRes = R.drawable.ic_shield,
                    accent = VenomColors.CyanAccent,
                    title = "API Key & Security Vault",
                    subtitle = if (uiState.settings.hasApiKey) {
                        "Gemini API key is encrypted on-device."
                    } else {
                        "No API key configured yet. Tap to configure."
                    },
                    badge = if (uiState.settings.hasApiKey) "ACTIVE" else "SETUP",
                    onClick = onOpenSettings
                )
            }

            MenuModule.TELEMETRY -> {
                GlassCard(modifier = Modifier.fillMaxWidth()) {
                    TelemetryRow("Active Model", uiState.settings.modelId)
                    TelemetryRow("Voice Profile", "${uiState.settings.voiceName} (${uiState.settings.languageCode})")
                    TelemetryRow(
                        "Handshake Latency",
                        if (uiState.telemetry.handshakeLatencyMs > 0) "${uiState.telemetry.handshakeLatencyMs} ms" else "Not connected"
                    )
                    TelemetryRow("Input Stream", "${uiState.telemetry.inputSampleRateHz} Hz • 16-bit Mono PCM")
                    TelemetryRow("Output Stream", "${uiState.telemetry.outputSampleRateHz} Hz • 16-bit Mono PCM")
                    TelemetryRow("Audio Packets Sent", uiState.telemetry.packetsSent.toString())
                    TelemetryRow("Audio Packets Received", uiState.telemetry.packetsReceived.toString())
                    TelemetryRow("Hardware Echo Canceler", if (uiState.telemetry.aecActive) "Active" else "Standby")
                    TelemetryRow("Hardware Noise Suppressor", if (uiState.telemetry.nsActive) "Active" else "Standby")
                }
            }

            MenuModule.LOCALE_STUDIO -> {
                GlassCard(modifier = Modifier.fillMaxWidth()) {
                    Text(
                        text = "Select Spoken Locale",
                        style = MaterialTheme.typography.titleLarge,
                        color = VenomColors.TextPrimary
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = "Gemini 3.8 Live supports BCP-47 voice conditioning for natural regional accents.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = VenomColors.TextSecondary
                    )
                    Spacer(modifier = Modifier.height(14.dp))
                    VenomPresets.locales.forEach { locale ->
                        val selected = uiState.settings.languageCode == locale.code
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(14.dp))
                                .background(if (selected) Color(0x2200E5FF) else Color(0x10FFFFFF))
                                .border(
                                    1.dp,
                                    if (selected) VenomColors.CyanAccent else VenomColors.GlassBorderSubtle,
                                    RoundedCornerShape(14.dp)
                                )
                                .clickable {
                                    onUpdateSettings { it.copy(languageCode = locale.code) }
                                }
                                .padding(horizontal = 14.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column {
                                Text(
                                    text = locale.label,
                                    style = MaterialTheme.typography.titleMedium,
                                    color = VenomColors.TextPrimary
                                )
                                Text(
                                    text = locale.code,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = VenomColors.TextSecondary
                                )
                            }
                            if (selected) {
                                Icon(
                                    painter = painterResource(id = R.drawable.ic_check),
                                    contentDescription = "Selected",
                                    tint = VenomColors.CyanAccent,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                        }
                        Spacer(modifier = Modifier.height(8.dp))
                    }
                }
            }
        }
    }
}

@Composable
private fun ModuleCard(
    @DrawableRes iconRes: Int,
    accent: Color,
    title: String,
    subtitle: String,
    badge: String,
    onClick: () -> Unit
) {
    GlassCard(
        modifier = Modifier.fillMaxWidth(),
        borderAccent = accent.copy(alpha = 0.5f),
        onClick = onClick
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(44.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(accent.copy(alpha = 0.16f))
                    .border(1.dp, accent.copy(alpha = 0.45f), RoundedCornerShape(14.dp)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    painter = painterResource(id = iconRes),
                    contentDescription = title,
                    tint = accent,
                    modifier = Modifier.size(22.dp)
                )
            }
            Spacer(modifier = Modifier.width(14.dp))
            Column(modifier = Modifier.weight(1f)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.titleMedium,
                        color = VenomColors.TextPrimary
                    )
                    Text(
                        text = badge,
                        style = MaterialTheme.typography.labelSmall,
                        color = accent,
                        fontWeight = FontWeight.Bold
                    )
                }
                Spacer(modifier = Modifier.height(3.dp))
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodyMedium,
                    color = VenomColors.TextSecondary
                )
            }
            Spacer(modifier = Modifier.width(8.dp))
            Icon(
                painter = painterResource(id = R.drawable.ic_chevron_right),
                contentDescription = null,
                tint = VenomColors.TextSecondary,
                modifier = Modifier.size(18.dp)
            )
        }
    }
}

@Composable
private fun TelemetryRow(label: String, value: String) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 7.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            color = VenomColors.TextSecondary
        )
        Text(
            text = value,
            style = MaterialTheme.typography.titleMedium,
            color = VenomColors.TextPrimary
        )
    }
}
