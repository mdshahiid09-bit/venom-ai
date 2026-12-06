package com.venomai.free.ui.screens

import android.content.Intent
import android.provider.Settings
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.venomai.free.BuildConfig
import com.venomai.free.config.DeveloperIdentity
import com.venomai.free.R
import com.venomai.free.data.model.AppScreen
import com.venomai.free.data.model.VenomSettings
import com.venomai.free.data.model.VenomUiState
import com.venomai.free.data.tools.VenomAccessibilityService
import com.venomai.free.data.tools.VenomNotificationListenerService
import com.venomai.free.ui.components.GlassCard
import com.venomai.free.ui.theme.VenomColors

@Composable
fun SettingsScreen(
    uiState: VenomUiState,
    onBack: () -> Unit,
    onNavigateSection: (AppScreen) -> Unit,
    onUpdateSettings: (String, (VenomSettings) -> VenomSettings) -> Unit
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    var refreshTick by remember { mutableIntStateOf(0) }
    var nameDraft by remember(uiState.settings.assistantName) {
        mutableStateOf(uiState.settings.assistantName)
    }

    DisposableEffect(lifecycleOwner) {
        val obs = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) refreshTick++
        }
        lifecycleOwner.lifecycle.addObserver(obs)
        onDispose { lifecycleOwner.lifecycle.removeObserver(obs) }
    }

    val accessibilityOn = remember(refreshTick) {
        VenomAccessibilityService.isServiceEnabled(context)
    }
    val notificationAccessOn = remember(refreshTick) {
        VenomNotificationListenerService.isNotificationAccessEnabled(context)
    }

    SectionScaffold(
        title = "Settings",
        subtitle = "Configure assistant identity, voice, keys & automation",
        onBack = onBack
    ) {
        // 1. Assistant Name Card (injected into SYSTEM_PROMPT)
        GlassCard(
            modifier = Modifier.fillMaxWidth(),
            borderAccent = VenomColors.CyanAccent.copy(alpha = 0.55f)
        ) {
            Text(
                text = "Assistant Name",
                style = MaterialTheme.typography.titleMedium,
                color = VenomColors.TextPrimary
            )
            Spacer(modifier = Modifier.height(3.dp))
            Text(
                text = "Displayed on the HUD header and sent inside the system prompt.",
                style = MaterialTheme.typography.bodyMedium,
                color = VenomColors.TextSecondary
            )
            Spacer(modifier = Modifier.height(10.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedTextField(
                    value = nameDraft,
                    onValueChange = { nameDraft = it },
                    modifier = Modifier.weight(1f),
                    singleLine = true,
                    placeholder = { Text("Venom Ai") },
                    shape = RoundedCornerShape(14.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = VenomColors.CyanAccent,
                        unfocusedBorderColor = VenomColors.GlassBorderSubtle,
                        focusedTextColor = VenomColors.TextPrimary,
                        unfocusedTextColor = VenomColors.TextPrimary
                    )
                )
                Button(
                    onClick = {
                        val cleaned = nameDraft.trim().ifEmpty { "Venom Ai" }
                        onUpdateSettings("Assistant renamed to $cleaned.") {
                            it.copy(assistantName = cleaned)
                        }
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = VenomColors.CyanAccent,
                        contentColor = Color.White
                    ),
                    shape = RoundedCornerShape(14.dp)
                ) {
                    Text("Save", fontWeight = FontWeight.Bold)
                }
            }
        }

        // 2. API Key Vault (Last-4 masked)
        val keyBadge = if (uiState.settings.hasApiKey) {
            "••••${uiState.settings.apiKey.takeLast(4)}"
        } else {
            "SETUP"
        }
        SectionNavCard(
            iconRes = R.drawable.ic_key,
            accent = if (uiState.settings.hasApiKey) VenomColors.EmeraldAccent else VenomColors.AmberAccent,
            title = "Gemini API Key",
            subtitle = "Hidden as password with last 4 chars only; never printed in logs.",
            badge = keyBadge,
            onClick = { onNavigateSection(AppScreen.ApiKeySection) }
        )

        // 3. Voice, Accent & Loudspeaker
        SectionNavCard(
            iconRes = R.drawable.ic_speaker,
            accent = VenomColors.VioletAccent,
            title = "Voice & Loudspeaker",
            subtitle = "Choose voice (${uiState.settings.voiceName}), accent (${uiState.settings.languageCode}) & speaker routing.",
            badge = uiState.settings.voiceName.uppercase(),
            onClick = { onNavigateSection(AppScreen.VoiceAudioSection) }
        )

        // Voice Personality Section
        SectionNavCard(
            iconRes = R.drawable.ic_waveform,
            accent = VenomColors.VioletAccent,
            title = "Voice Personality",
            subtitle = "Choose Professional, Friendly, Funny, Calm, or Confident speaking style.",
            badge = uiState.settings.voicePersonality.uppercase(),
            onClick = { onNavigateSection(AppScreen.VoicePersonalitySection) }
        )

        // 4. Memories (Yaadein)
        SectionNavCard(
            iconRes = R.drawable.ic_spark,
            accent = VenomColors.CyanAccent,
            title = "Memories",
            subtitle = "View and delete saved long-term facts remembered about you.",
            badge = "${uiState.memories.size} SAVED",
            onClick = { onNavigateSection(AppScreen.MemoriesSection) }
        )

        // 5. Accessibility Status Card (ON / OFF + 1-tap Enable)
        GlassCard(
            modifier = Modifier.fillMaxWidth(),
            borderAccent = if (accessibilityOn) VenomColors.EmeraldAccent.copy(alpha = 0.55f) else VenomColors.AmberAccent.copy(alpha = 0.6f)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Accessibility Automation",
                    style = MaterialTheme.typography.titleMedium,
                    color = VenomColors.TextPrimary
                )
                Text(
                    text = if (accessibilityOn) "ON" else "OFF",
                    style = MaterialTheme.typography.labelLarge,
                    color = if (accessibilityOn) VenomColors.EmeraldAccent else VenomColors.AmberAccent,
                    fontWeight = FontWeight.Bold
                )
            }
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = "Enables automatic WhatsApp Send and YouTube first-video auto-play.",
                style = MaterialTheme.typography.bodyMedium,
                color = VenomColors.TextSecondary
            )
            Spacer(modifier = Modifier.height(10.dp))
            OutlinedButton(
                onClick = {
                    val intent = Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS).apply {
                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    }
                    try { context.startActivity(intent) } catch (_: Exception) {}
                },
                modifier = Modifier.fillMaxWidth(),
                border = BorderStroke(
                    1.dp,
                    if (accessibilityOn) VenomColors.EmeraldAccent else VenomColors.AmberAccent
                ),
                shape = RoundedCornerShape(14.dp)
            ) {
                Text(
                    text = if (accessibilityOn) "Manage Accessibility Service" else "Enable Accessibility Service",
                    color = VenomColors.TextPrimary
                )
            }
        }

        // Notification Access Status Card (ON / OFF + Enable Notification Access button)
        GlassCard(
            modifier = Modifier.fillMaxWidth(),
            borderAccent = if (notificationAccessOn) VenomColors.EmeraldAccent.copy(alpha = 0.55f) else VenomColors.AmberAccent.copy(alpha = 0.6f)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Notification Access",
                    style = MaterialTheme.typography.titleMedium,
                    color = VenomColors.TextPrimary
                )
                Text(
                    text = if (notificationAccessOn) "ON" else "OFF",
                    style = MaterialTheme.typography.labelLarge,
                    color = if (notificationAccessOn) VenomColors.EmeraldAccent else VenomColors.AmberAccent,
                    fontWeight = FontWeight.Bold
                )
            }
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = "Allows Venom Ai to read your 10 most recent notifications when asked (in-memory only).",
                style = MaterialTheme.typography.bodyMedium,
                color = VenomColors.TextSecondary
            )
            Spacer(modifier = Modifier.height(10.dp))
            OutlinedButton(
                onClick = {
                    val intent = Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS).apply {
                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    }
                    try { context.startActivity(intent) } catch (_: Exception) {}
                },
                modifier = Modifier.fillMaxWidth(),
                border = BorderStroke(
                    1.dp,
                    if (notificationAccessOn) VenomColors.EmeraldAccent else VenomColors.AmberAccent
                ),
                shape = RoundedCornerShape(14.dp)
            ) {
                Text(
                    text = if (notificationAccessOn) "Manage Notification Access" else "Enable Notification Access",
                    color = VenomColors.TextPrimary
                )
            }
        }

        // 6. Live Models & Speed Engine
        SectionNavCard(
            iconRes = R.drawable.ic_bolt,
            accent = VenomColors.CyanAccent,
            title = "Live Models & Speed",
            subtitle = "Switch Gemini Live models and adjust ${uiState.settings.vadSilenceMs}ms VAD latency.",
            badge = uiState.settings.modelId,
            onClick = { onNavigateSection(AppScreen.ModelsSection) }
        )

        // 7. Permission Manager
        SectionNavCard(
            iconRes = R.drawable.ic_shield,
            accent = VenomColors.EmeraldAccent,
            title = "Permission Manager",
            subtitle = "Manage Mic, Notifications, Contacts, APK Installer & Accessibility.",
            badge = "PERMS",
            onClick = { onNavigateSection(AppScreen.PermissionsSection) }
        )

        // 8. Persona Studio
        SectionNavCard(
            iconRes = R.drawable.ic_layers,
            accent = VenomColors.VioletAccent,
            title = "Persona & System Prompt",
            subtitle = "Customize how your assistant speaks and behaves.",
            badge = "PROMPT",
            onClick = { onNavigateSection(AppScreen.PersonaSection) }
        )

        // 9. System Logs
        SectionNavCard(
            iconRes = R.drawable.ic_info,
            accent = VenomColors.CyanAccent,
            title = "Logs & Diagnostics",
            subtitle = "Inspect connection, audio & tool execution logs (API key redacted).",
            badge = "${uiState.logs.size} LOGS",
            onClick = { onNavigateSection(AppScreen.LogsSection) }
        )

        // 10. Software Updates & Storage
        SectionNavCard(
            iconRes = R.drawable.ic_update,
            accent = VenomColors.AmberAccent,
            title = "Software Updates & Reset",
            subtitle = "Check GitHub Releases for forced OTA updates or clear local data.",
            badge = "v${BuildConfig.VERSION_NAME}",
            onClick = { onNavigateSection(AppScreen.UpdatesSection) }
        )

        // 11. About & Developer Profile (Read-Only, Locked)
        SectionNavCard(
            iconRes = R.drawable.ic_venom_logo,
            accent = VenomColors.EmeraldAccent,
            title = "About ${DeveloperIdentity.APP_NAME}",
            subtitle = "Created & Developed by ${DeveloperIdentity.DEVELOPER_NAME} (${DeveloperIdentity.DEVELOPER_DISPLAY_ROLE}).",
            badge = "ABOUT",
            onClick = { onNavigateSection(AppScreen.AboutSection) }
        )
    }
}
