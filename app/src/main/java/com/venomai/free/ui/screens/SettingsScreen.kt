package com.venomai.free.ui.screens

import androidx.compose.runtime.Composable
import com.venomai.free.BuildConfig
import com.venomai.free.R
import com.venomai.free.data.model.AppScreen
import com.venomai.free.data.model.VenomUiState
import com.venomai.free.ui.theme.VenomColors

@Composable
fun SettingsScreen(
    uiState: VenomUiState,
    onBack: () -> Unit,
    onNavigateSection: (AppScreen) -> Unit
) {
    SectionScaffold(
        title = "Settings",
        subtitle = "Dedicated controls for every Venom Ai system",
        onBack = onBack
    ) {
        SectionNavCard(
            iconRes = R.drawable.ic_key,
            accent = if (uiState.settings.hasApiKey) VenomColors.EmeraldAccent else VenomColors.AmberAccent,
            title = "Gemini API Key Vault",
            subtitle = "Configure encrypted API key or generate a free key in Google AI Studio.",
            badge = if (uiState.settings.hasApiKey) "ACTIVE" else "SETUP",
            onClick = { onNavigateSection(AppScreen.ApiKeySection) }
        )

        SectionNavCard(
            iconRes = R.drawable.ic_spark,
            accent = VenomColors.CyanAccent,
            title = "Live Models & Speed Engine",
            subtitle = "Switch between all Gemini Live models and ultra-fast ${uiState.settings.vadSilenceMs}ms VAD.",
            badge = uiState.settings.modelId,
            onClick = { onNavigateSection(AppScreen.ModelsSection) }
        )

        SectionNavCard(
            iconRes = R.drawable.ic_speaker,
            accent = VenomColors.VioletAccent,
            title = "Voice, Accent & Loudspeaker",
            subtitle = "${uiState.settings.voiceName} (${uiState.settings.languageCode}) • ${if (uiState.settings.loudspeakerEnabled) "Loudspeaker ON" else "Earpiece Mode"}",
            badge = if (uiState.settings.loudspeakerEnabled) "SPEAKER" else "EARPIECE",
            onClick = { onNavigateSection(AppScreen.VoiceAudioSection) }
        )

        SectionNavCard(
            iconRes = R.drawable.ic_layers,
            accent = VenomColors.CyanAccent,
            title = "Persona & System Prompt",
            subtitle = "Choose JARVIS tactical presets or customize Venom Ai's spoken behavior.",
            badge = "CUSTOM",
            onClick = { onNavigateSection(AppScreen.PersonaSection) }
        )

        SectionNavCard(
            iconRes = R.drawable.ic_bolt,
            accent = VenomColors.EmeraldAccent,
            title = "Live Audio Telemetry",
            subtitle = "Inspect real-time WebSocket latency, signal levels, and hardware AEC/NS/AGC.",
            badge = if (uiState.telemetry.handshakeLatencyMs > 0) "${uiState.telemetry.handshakeLatencyMs}ms" else "LIVE",
            onClick = { onNavigateSection(AppScreen.TelemetrySection) }
        )

        SectionNavCard(
            iconRes = R.drawable.ic_shield,
            accent = VenomColors.EmeraldAccent,
            title = "Permission Manager",
            subtitle = "Grant and inspect Mic, Notifications, Contacts, APK Installer & Accessibility.",
            badge = "PERMS",
            onClick = { onNavigateSection(AppScreen.PermissionsSection) }
        )

        SectionNavCard(
            iconRes = R.drawable.ic_update,
            accent = VenomColors.AmberAccent,
            title = "Software Updates & Storage",
            subtitle = "Check GitHub Releases for OTA forced updates or reset local data.",
            badge = "v${BuildConfig.VERSION_NAME}",
            onClick = { onNavigateSection(AppScreen.UpdatesSection) }
        )
    }
}
