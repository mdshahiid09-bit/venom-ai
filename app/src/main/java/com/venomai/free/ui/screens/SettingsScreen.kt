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
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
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
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import com.venomai.free.BuildConfig
import com.venomai.free.R
import com.venomai.free.data.model.UpdateUiState
import com.venomai.free.data.model.VenomPresets
import com.venomai.free.data.model.VenomSettings
import com.venomai.free.data.model.VenomUiState
import com.venomai.free.ui.components.GlassCard
import com.venomai.free.ui.components.GlassIconButton
import com.venomai.free.ui.theme.VenomColors

@Composable
fun SettingsScreen(
    uiState: VenomUiState,
    onBack: () -> Unit,
    onSaveApiKey: (String) -> Unit,
    onOpenAiStudio: () -> Unit,
    onUpdateSettings: ((VenomSettings) -> VenomSettings) -> Unit,
    onCheckUpdates: () -> Unit,
    onRequestReset: () -> Unit
) {
    var apiKeyDraft by remember(uiState.settings.apiKey) { mutableStateOf(uiState.settings.apiKey) }
    var showKey by remember { mutableStateOf(false) }
    var systemPromptDraft by remember(uiState.settings.systemInstruction) {
        mutableStateOf(uiState.settings.systemInstruction)
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .statusBarsPadding()
            .navigationBarsPadding()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        // Header
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            GlassIconButton(
                iconRes = R.drawable.ic_arrow_back,
                contentDescription = "Back",
                onClick = onBack
            )
            Spacer(modifier = Modifier.width(14.dp))
            Column {
                Text(
                    text = "Settings",
                    style = MaterialTheme.typography.headlineSmall,
                    color = VenomColors.TextPrimary
                )
                Text(
                    text = "API Key, Gemini 3.8 Live & Updates",
                    style = MaterialTheme.typography.bodyMedium,
                    color = VenomColors.TextSecondary
                )
            }
        }

        // 1. Gemini API Key Card
        GlassCard(
            modifier = Modifier.fillMaxWidth(),
            borderAccent = if (uiState.settings.hasApiKey) VenomColors.EmeraldAccent else VenomColors.AmberAccent
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        painter = painterResource(id = R.drawable.ic_key),
                        contentDescription = "API Key",
                        tint = VenomColors.CyanAccent,
                        modifier = Modifier.size(20.dp)
                    )
                    Spacer(modifier = Modifier.width(10.dp))
                    Text(
                        text = "Gemini API Key",
                        style = MaterialTheme.typography.titleLarge,
                        color = VenomColors.TextPrimary
                    )
                }

                Text(
                    text = if (uiState.settings.hasApiKey) "CONFIGURED" else "NOT SET",
                    style = MaterialTheme.typography.labelSmall,
                    color = if (uiState.settings.hasApiKey) VenomColors.EmeraldAccent else VenomColors.AmberAccent,
                    fontWeight = FontWeight.Bold
                )
            }

            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = "Stored locally inside Android hardware-backed encrypted storage. Never shared with third parties.",
                style = MaterialTheme.typography.bodyMedium,
                color = VenomColors.TextSecondary
            )

            Spacer(modifier = Modifier.height(12.dp))

            OutlinedTextField(
                value = apiKeyDraft,
                onValueChange = { apiKeyDraft = it },
                modifier = Modifier.fillMaxWidth(),
                singleLine = true,
                label = { Text("Paste Gemini API Key (AIza...)") },
                visualTransformation = if (showKey) VisualTransformation.None else PasswordVisualTransformation(),
                trailingIcon = {
                    Icon(
                        painter = painterResource(id = if (showKey) R.drawable.ic_eye_off else R.drawable.ic_eye),
                        contentDescription = if (showKey) "Hide key" else "Show key",
                        tint = VenomColors.TextSecondary,
                        modifier = Modifier
                            .size(20.dp)
                            .clickable { showKey = !showKey }
                    )
                },
                shape = RoundedCornerShape(16.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = VenomColors.CyanAccent,
                    unfocusedBorderColor = VenomColors.GlassBorderSubtle,
                    focusedTextColor = VenomColors.TextPrimary,
                    unfocusedTextColor = VenomColors.TextPrimary,
                    focusedLabelColor = VenomColors.CyanAccent,
                    unfocusedLabelColor = VenomColors.TextMuted
                )
            )

            Spacer(modifier = Modifier.height(12.dp))

            Button(
                onClick = { onSaveApiKey(apiKeyDraft) },
                modifier = Modifier.fillMaxWidth(),
                colors = ButtonDefaults.buttonColors(
                    containerColor = VenomColors.CyanAccent,
                    contentColor = Color(0xFF041318)
                ),
                shape = RoundedCornerShape(14.dp)
            ) {
                Icon(
                    painter = painterResource(id = R.drawable.ic_check),
                    contentDescription = null,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(text = "Save Gemini API Key", fontWeight = FontWeight.SemiBold)
            }

            Spacer(modifier = Modifier.height(10.dp))

            // Dedicated "Get Free Gemini API Key" button opening Google AI Studio
            OutlinedButton(
                onClick = onOpenAiStudio,
                modifier = Modifier.fillMaxWidth(),
                border = BorderStroke(1.dp, VenomColors.VioletAccent.copy(alpha = 0.75f)),
                shape = RoundedCornerShape(14.dp)
            ) {
                Icon(
                    painter = painterResource(id = R.drawable.ic_external_link),
                    contentDescription = null,
                    tint = VenomColors.VioletAccent,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = "Get Free Gemini API Key (Google AI Studio)",
                    color = VenomColors.TextPrimary,
                    fontWeight = FontWeight.SemiBold
                )
            }
        }

        // 2. Live Model Selection
        GlassCard(modifier = Modifier.fillMaxWidth()) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    painter = painterResource(id = R.drawable.ic_spark),
                    contentDescription = "Live Model",
                    tint = VenomColors.CyanAccent,
                    modifier = Modifier.size(20.dp)
                )
                Spacer(modifier = Modifier.width(10.dp))
                Text(
                    text = "Gemini Live Model",
                    style = MaterialTheme.typography.titleLarge,
                    color = VenomColors.TextPrimary
                )
            }
            Spacer(modifier = Modifier.height(12.dp))
            VenomPresets.models.forEach { model ->
                val selected = uiState.settings.modelId == model.id
                SelectableOptionRow(
                    title = model.label,
                    subtitle = "${model.id} • ${model.subtitle}",
                    selected = selected,
                    onClick = { onUpdateSettings { it.copy(modelId = model.id) } }
                )
                Spacer(modifier = Modifier.height(8.dp))
            }
        }

        // 3. Voice & Barge-In Controls
        GlassCard(modifier = Modifier.fillMaxWidth()) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    painter = painterResource(id = R.drawable.ic_speaker),
                    contentDescription = "Voice",
                    tint = VenomColors.VioletAccent,
                    modifier = Modifier.size(20.dp)
                )
                Spacer(modifier = Modifier.width(10.dp))
                Text(
                    text = "Voice & Interruption",
                    style = MaterialTheme.typography.titleLarge,
                    color = VenomColors.TextPrimary
                )
            }
            Spacer(modifier = Modifier.height(12.dp))
            VenomPresets.voices.forEach { voice ->
                val selected = uiState.settings.voiceName == voice.id
                SelectableOptionRow(
                    title = voice.label,
                    subtitle = voice.profile,
                    selected = selected,
                    onClick = { onUpdateSettings { it.copy(voiceName = voice.id) } }
                )
                Spacer(modifier = Modifier.height(8.dp))
            }

            Spacer(modifier = Modifier.height(8.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Instant Voice Barge-In",
                        style = MaterialTheme.typography.titleMedium,
                        color = VenomColors.TextPrimary
                    )
                    Text(
                        text = "Interrupt Venom Ai mid-sentence when you start speaking.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = VenomColors.TextSecondary
                    )
                }
                Switch(
                    checked = uiState.settings.bargeInEnabled,
                    onCheckedChange = { enabled ->
                        onUpdateSettings { it.copy(bargeInEnabled = enabled) }
                    },
                    colors = SwitchDefaults.colors(
                        checkedThumbColor = Color(0xFF041318),
                        checkedTrackColor = VenomColors.CyanAccent
                    )
                )
            }
        }

        // 4. Persona / System Instruction
        GlassCard(modifier = Modifier.fillMaxWidth()) {
            Text(
                text = "Assistant Persona",
                style = MaterialTheme.typography.titleLarge,
                color = VenomColors.TextPrimary
            )
            Spacer(modifier = Modifier.height(8.dp))
            OutlinedTextField(
                value = systemPromptDraft,
                onValueChange = { systemPromptDraft = it },
                modifier = Modifier.fillMaxWidth(),
                minLines = 3,
                maxLines = 5,
                shape = RoundedCornerShape(16.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = VenomColors.CyanAccent,
                    unfocusedBorderColor = VenomColors.GlassBorderSubtle,
                    focusedTextColor = VenomColors.TextPrimary,
                    unfocusedTextColor = VenomColors.TextPrimary
                )
            )
            Spacer(modifier = Modifier.height(10.dp))
            OutlinedButton(
                onClick = {
                    onUpdateSettings { it.copy(systemInstruction = systemPromptDraft.trim()) }
                },
                modifier = Modifier.fillMaxWidth(),
                border = BorderStroke(1.dp, VenomColors.CyanAccent.copy(alpha = 0.65f)),
                shape = RoundedCornerShape(14.dp)
            ) {
                Text("Apply Persona", color = VenomColors.CyanAccent)
            }
        }

        // 5. GitHub Update System & App Info
        GlassCard(modifier = Modifier.fillMaxWidth()) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    painter = painterResource(id = R.drawable.ic_update),
                    contentDescription = "Updates",
                    tint = VenomColors.EmeraldAccent,
                    modifier = Modifier.size(20.dp)
                )
                Spacer(modifier = Modifier.width(10.dp))
                Text(
                    text = "App Updates & Build Info",
                    style = MaterialTheme.typography.titleLarge,
                    color = VenomColors.TextPrimary
                )
            }
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = "Installed Version: v${BuildConfig.VERSION_NAME} (Code ${BuildConfig.VERSION_CODE})",
                style = MaterialTheme.typography.bodyMedium,
                color = VenomColors.TextPrimary
            )
            Text(
                text = "Release Channel: github.com/${BuildConfig.GITHUB_OWNER}/${BuildConfig.GITHUB_REPO}",
                style = MaterialTheme.typography.bodyMedium,
                color = VenomColors.TextSecondary
            )

            if (uiState.updateState is UpdateUiState.CheckError) {
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = uiState.updateState.message,
                    style = MaterialTheme.typography.bodyMedium,
                    color = VenomColors.CrimsonAccent
                )
            }

            Spacer(modifier = Modifier.height(12.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Button(
                    onClick = onCheckUpdates,
                    enabled = uiState.updateState !is UpdateUiState.Checking,
                    modifier = Modifier.weight(1f),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = VenomColors.EmeraldAccent,
                        contentColor = Color(0xFF041A12)
                    ),
                    shape = RoundedCornerShape(14.dp)
                ) {
                    Icon(
                        painter = painterResource(id = R.drawable.ic_refresh),
                        contentDescription = null,
                        modifier = Modifier.size(17.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = if (uiState.updateState is UpdateUiState.Checking) "Checking..." else "Check Updates",
                        fontWeight = FontWeight.SemiBold
                    )
                }

                OutlinedButton(
                    onClick = onRequestReset,
                    border = BorderStroke(1.dp, VenomColors.CrimsonAccent.copy(alpha = 0.65f)),
                    shape = RoundedCornerShape(14.dp)
                ) {
                    Icon(
                        painter = painterResource(id = R.drawable.ic_trash),
                        contentDescription = "Reset",
                        tint = VenomColors.CrimsonAccent,
                        modifier = Modifier.size(17.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Reset", color = VenomColors.CrimsonAccent)
                }
            }
        }

        Spacer(modifier = Modifier.height(16.dp))
    }
}

@Composable
private fun SelectableOptionRow(
    title: String,
    subtitle: String,
    selected: Boolean,
    onClick: () -> Unit
) {
    val border = if (selected) VenomColors.CyanAccent else VenomColors.GlassBorderSubtle
    val fill = if (selected) Color(0x2200E5FF) else Color(0x10FFFFFF)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(fill)
            .border(1.dp, border, RoundedCornerShape(14.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 11.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                color = VenomColors.TextPrimary
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodyMedium,
                color = VenomColors.TextSecondary
            )
        }
        if (selected) {
            Box(
                modifier = Modifier
                    .size(24.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .background(VenomColors.CyanAccent),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    painter = painterResource(id = R.drawable.ic_check),
                    contentDescription = "Selected",
                    tint = Color(0xFF041318),
                    modifier = Modifier.size(15.dp)
                )
            }
        }
    }
}
