package com.venomai.free.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.venomai.free.data.chat.ChatVisionConfig
import com.venomai.free.data.chat.ChatVisionProviderType
import com.venomai.free.data.model.VenomUiState
import com.venomai.free.ui.components.GlassCard
import com.venomai.free.ui.theme.VenomColors

@Composable
fun ChatVisionSettingsScreen(
    uiState: VenomUiState,
    onBack: () -> Unit,
    onSaveConfig: (ChatVisionConfig) -> Unit,
    onTestConnection: (ChatVisionConfig) -> Unit
) {
    val saved = uiState.chatVisionConfig
    var selectedProvider by remember(saved.provider) { mutableStateOf(saved.provider) }
    var modelId by remember(saved.modelId, saved.provider) { mutableStateOf(saved.effectiveModel()) }
    var customBaseUrl by remember(saved.customBaseUrl, saved.provider) { mutableStateOf(saved.customBaseUrl) }
    var apiKeyInput by remember(saved.apiKey) { mutableStateOf(saved.apiKey) }
    var showKey by remember { mutableStateOf(false) }

    SectionScaffold(
        title = "Chat Image Vision AI",
        subtitle = "Dedicated provider ONLY for analyzing chat photos (isolated from Live Voice).",
        onBack = onBack
    ) {
        GlassCard(
            modifier = Modifier.fillMaxWidth(),
            borderAccent = if (saved.hasApiKey()) VenomColors.EmeraldAccent.copy(alpha = 0.55f) else VenomColors.AmberAccent.copy(alpha = 0.6f)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Active Image Analyzer",
                    style = MaterialTheme.typography.titleMedium,
                    color = VenomColors.TextPrimary,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = if (saved.hasApiKey()) "READY" else "SETUP",
                    style = MaterialTheme.typography.labelLarge,
                    color = if (saved.hasApiKey()) VenomColors.EmeraldAccent else VenomColors.AmberAccent,
                    fontWeight = FontWeight.Bold
                )
            }
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = "Provider: ${saved.provider.displayName} • Model: ${saved.effectiveModel()} • Key: ${saved.maskedKey()}",
                style = MaterialTheme.typography.bodySmall,
                color = VenomColors.TextSecondary
            )
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = "When you send any image via '+' in Chat, ONLY this provider & model analyzes it — never the main Gemini Live model.",
                style = MaterialTheme.typography.labelSmall,
                color = VenomColors.CyanAccent
            )
        }

        GlassCard(modifier = Modifier.fillMaxWidth()) {
            Text(
                text = "1. Select Vision Provider",
                style = MaterialTheme.typography.titleSmall,
                color = VenomColors.TextPrimary,
                fontWeight = FontWeight.Bold
            )
            Spacer(modifier = Modifier.height(8.dp))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                ChatVisionProviderType.entries.forEach { provider ->
                    val isSelected = selectedProvider == provider
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(14.dp))
                            .background(
                                if (isSelected) VenomColors.CyanAccent.copy(alpha = 0.2f)
                                else Color(0x14FFFFFF)
                            )
                            .border(
                                1.dp,
                                if (isSelected) VenomColors.CyanAccent else Color(0x28FFFFFF),
                                RoundedCornerShape(14.dp)
                            )
                            .clickable {
                                selectedProvider = provider
                                modelId = provider.defaultModel
                                if (provider != ChatVisionProviderType.CUSTOM_OPENAI) {
                                    customBaseUrl = ""
                                }
                            }
                            .padding(horizontal = 12.dp, vertical = 9.dp)
                    ) {
                        Text(
                            text = provider.displayName,
                            style = MaterialTheme.typography.labelMedium,
                            color = if (isSelected) VenomColors.CyanAccent else VenomColors.TextPrimary,
                            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                            maxLines = 1
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(14.dp))
            Text(
                text = "2. Vision Model ID",
                style = MaterialTheme.typography.titleSmall,
                color = VenomColors.TextPrimary,
                fontWeight = FontWeight.Bold
            )
            if (selectedProvider.presetModels.isNotEmpty()) {
                Spacer(modifier = Modifier.height(6.dp))
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    selectedProvider.presetModels.forEach { preset ->
                        val active = modelId.trim() == preset
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(10.dp))
                                .background(if (active) VenomColors.EmeraldAccent.copy(alpha = 0.2f) else Color(0x14FFFFFF))
                                .border(
                                    1.dp,
                                    if (active) VenomColors.EmeraldAccent else Color(0x26FFFFFF),
                                    RoundedCornerShape(10.dp)
                                )
                                .clickable { modelId = preset }
                                .padding(horizontal = 10.dp, vertical = 6.dp)
                        ) {
                            Text(
                                text = preset,
                                style = MaterialTheme.typography.labelSmall,
                                color = if (active) VenomColors.EmeraldAccent else VenomColors.TextSecondary,
                                fontWeight = if (active) FontWeight.Bold else FontWeight.Normal,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }
            Spacer(modifier = Modifier.height(8.dp))
            OutlinedTextField(
                value = modelId,
                onValueChange = { modelId = it },
                modifier = Modifier.fillMaxWidth(),
                label = { Text("Model ID") },
                placeholder = { Text(selectedProvider.defaultModel.ifBlank { "e.g. gpt-4o-mini or llama-4-scout..." }) },
                singleLine = true,
                shape = RoundedCornerShape(14.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = VenomColors.CyanAccent,
                    unfocusedBorderColor = Color(0x33FFFFFF),
                    focusedTextColor = VenomColors.TextPrimary,
                    unfocusedTextColor = VenomColors.TextPrimary
                )
            )

            Spacer(modifier = Modifier.height(14.dp))
            Text(
                text = "3. Base URL (${if (selectedProvider == ChatVisionProviderType.CUSTOM_OPENAI) "Required" else "Optional Override"})",
                style = MaterialTheme.typography.titleSmall,
                color = VenomColors.TextPrimary,
                fontWeight = FontWeight.Bold
            )
            Spacer(modifier = Modifier.height(6.dp))
            OutlinedTextField(
                value = customBaseUrl,
                onValueChange = { customBaseUrl = it },
                modifier = Modifier.fillMaxWidth(),
                label = { Text("Endpoint Base URL") },
                placeholder = { Text(selectedProvider.defaultBaseUrl.ifBlank { "https://your-endpoint.com/v1" }) },
                singleLine = true,
                shape = RoundedCornerShape(14.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = VenomColors.CyanAccent,
                    unfocusedBorderColor = Color(0x33FFFFFF),
                    focusedTextColor = VenomColors.TextPrimary,
                    unfocusedTextColor = VenomColors.TextPrimary
                )
            )

            Spacer(modifier = Modifier.height(14.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "4. ${selectedProvider.displayName} API Key",
                    style = MaterialTheme.typography.titleSmall,
                    color = VenomColors.TextPrimary,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = if (showKey) "Hide" else "Show",
                    style = MaterialTheme.typography.labelMedium,
                    color = VenomColors.CyanAccent,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.clickable { showKey = !showKey }
                )
            }
            Spacer(modifier = Modifier.height(6.dp))
            OutlinedTextField(
                value = apiKeyInput,
                onValueChange = { apiKeyInput = it },
                modifier = Modifier.fillMaxWidth(),
                label = { Text("Dedicated Vision API Key (Encrypted)") },
                placeholder = {
                    Text(
                        when (selectedProvider) {
                            ChatVisionProviderType.GROQ -> "gsk_..."
                            ChatVisionProviderType.OPENROUTER -> "sk-or-v1-..."
                            ChatVisionProviderType.OPENAI -> "sk-..."
                            ChatVisionProviderType.GEMINI -> "AIza..."
                            ChatVisionProviderType.CUSTOM_OPENAI -> "Bearer API key"
                        }
                    )
                },
                visualTransformation = if (showKey) VisualTransformation.None else PasswordVisualTransformation(),
                singleLine = true,
                shape = RoundedCornerShape(14.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = VenomColors.CyanAccent,
                    unfocusedBorderColor = Color(0x33FFFFFF),
                    focusedTextColor = VenomColors.TextPrimary,
                    unfocusedTextColor = VenomColors.TextPrimary
                )
            )

            Spacer(modifier = Modifier.height(16.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Button(
                    onClick = {
                        onSaveConfig(
                            ChatVisionConfig(
                                provider = selectedProvider,
                                modelId = modelId.trim().ifBlank { selectedProvider.defaultModel },
                                customBaseUrl = customBaseUrl.trim(),
                                apiKey = apiKeyInput.trim()
                            )
                        )
                    },
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(14.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = VenomColors.EmeraldAccent,
                        contentColor = Color(0xFF04130D)
                    )
                ) {
                    Text("Save Vision AI", fontWeight = FontWeight.Bold)
                }

                OutlinedButton(
                    onClick = {
                        onTestConnection(
                            ChatVisionConfig(
                                provider = selectedProvider,
                                modelId = modelId.trim().ifBlank { selectedProvider.defaultModel },
                                customBaseUrl = customBaseUrl.trim(),
                                apiKey = apiKeyInput.trim()
                            )
                        )
                    },
                    enabled = !uiState.isChatVisionTesting,
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(14.dp),
                    border = BorderStroke(1.dp, VenomColors.CyanAccent)
                ) {
                    if (uiState.isChatVisionTesting) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(16.dp),
                            strokeWidth = 2.dp,
                            color = VenomColors.CyanAccent
                        )
                    } else {
                        Text("Test Vision API", color = VenomColors.CyanAccent, fontWeight = FontWeight.Bold)
                    }
                }
            }

            if (!uiState.chatVisionTestStatus.isNullOrBlank()) {
                Spacer(modifier = Modifier.height(10.dp))
                val isOk = uiState.chatVisionTestStatus.startsWith("OK", ignoreCase = true)
                Text(
                    text = uiState.chatVisionTestStatus,
                    style = MaterialTheme.typography.bodySmall,
                    color = if (isOk) VenomColors.EmeraldAccent else VenomColors.CrimsonAccent,
                    fontWeight = FontWeight.SemiBold
                )
            }
        }
    }
}
