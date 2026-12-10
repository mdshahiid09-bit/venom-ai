package com.venomai.free.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.venomai.free.R
import com.venomai.free.data.chat.TranscriptChatModelConfig
import com.venomai.free.ui.components.ClayColors
import com.venomai.free.ui.components.claySurface

@Composable
fun TranscriptChatModelSettingsScreen(
    config: TranscriptChatModelConfig,
    fetchedModels: List<String>,
    isFetchingModels: Boolean,
    isTestingConnection: Boolean,
    statusMessage: String?,
    onBack: () -> Unit,
    onUpdateConfig: ((TranscriptChatModelConfig) -> TranscriptChatModelConfig) -> Unit,
    onFetchLiveModels: () -> Unit,
    onTestConnection: () -> Unit
) {
    val defaultSuggested = remember {
        listOf(
            "gemini-2.5-flash",
            "gemini-2.5-flash-lite",
            "gemini-3.5-flash-lite",
            "gemini-2.5-pro"
        )
    }
    val allChips = remember(fetchedModels) {
        (fetchedModels.filter { !it.contains("2.0-flash") }.take(14) + defaultSuggested).distinct()
    }
    var fallbackText by remember(config.fallbackModels) {
        mutableStateOf(config.fallbackModels.joinToString(", "))
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .statusBarsPadding()
            .padding(horizontal = 18.dp, vertical = 12.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(44.dp)
                    .claySurface(color = ClayColors.SurfaceWhite, cornerRadius = 22.dp, depth = 7.dp)
                    .clickable(onClick = onBack),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    painter = painterResource(id = R.drawable.ic_arrow_back),
                    contentDescription = "Back",
                    tint = ClayColors.TextDark,
                    modifier = Modifier.size(20.dp)
                )
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "Transcript Chat Models",
                    style = MaterialTheme.typography.titleLarge,
                    color = ClayColors.TextDark,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = "Primary: ${config.effectivePrimaryModel()} • Dynamic Fallback",
                    style = MaterialTheme.typography.labelSmall,
                    color = ClayColors.AccentBlue,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }

        Spacer(modifier = Modifier.height(14.dp))

        Column(
            modifier = Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // Primary Transcript Text-Chat Model Card
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .claySurface(color = ClayColors.SurfaceWhite, cornerRadius = 22.dp, depth = 7.dp)
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = "Primary Transcript Chat Model",
                    style = MaterialTheme.typography.titleMedium,
                    color = ClayColors.TextDark,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = "Used when you type text messages in the Live Transcript tab (uses your Gemini API key).",
                    style = MaterialTheme.typography.bodySmall,
                    color = ClayColors.TextMuted
                )

                OutlinedTextField(
                    value = config.primaryModel,
                    onValueChange = { m -> onUpdateConfig { it.copy(primaryModel = m) } },
                    label = { Text("Primary Model ID") },
                    placeholder = { Text("gemini-2.5-flash") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedTextColor = ClayColors.TextDark,
                        unfocusedTextColor = ClayColors.TextDark,
                        focusedBorderColor = ClayColors.AccentBlue,
                        unfocusedBorderColor = ClayColors.TextMuted.copy(alpha = 0.35f)
                    )
                )

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    allChips.forEach { m ->
                        val selected = config.effectivePrimaryModel() == m
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(14.dp))
                                .background(if (selected) ClayColors.AccentBlue else ClayColors.UserBubbleSky.copy(alpha = 0.65f))
                                .border(
                                    1.dp,
                                    if (selected) ClayColors.AccentBlue else ClayColors.AccentBlue.copy(alpha = 0.25f),
                                    RoundedCornerShape(14.dp)
                                )
                                .clickable { onUpdateConfig { it.copy(primaryModel = m) } }
                                .padding(horizontal = 12.dp, vertical = 7.dp)
                        ) {
                            Text(
                                text = m,
                                style = MaterialTheme.typography.labelSmall,
                                color = if (selected) Color.White else ClayColors.TextDark,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(14.dp))
                            .background(ClayColors.AccentBlue)
                            .clickable(onClick = onFetchLiveModels)
                            .padding(horizontal = 12.dp, vertical = 8.dp)
                    ) {
                        Text(
                            text = if (isFetchingModels) "Fetching..." else "Fetch Live Models",
                            style = MaterialTheme.typography.labelSmall,
                            color = Color.White,
                            fontWeight = FontWeight.Bold
                        )
                    }
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(14.dp))
                            .background(ClayColors.AccentBlue)
                            .clickable(onClick = onTestConnection)
                            .padding(horizontal = 12.dp, vertical = 8.dp)
                    ) {
                        Text(
                            text = if (isTestingConnection) "Testing..." else "Test Connection",
                            style = MaterialTheme.typography.labelSmall,
                            color = Color.White,
                            fontWeight = FontWeight.Bold
                        )
                    }
                    if (isFetchingModels || isTestingConnection) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(18.dp),
                            strokeWidth = 2.dp,
                            color = ClayColors.AccentBlue
                        )
                    }
                }

                if (!statusMessage.isNullOrBlank()) {
                    Text(
                        text = statusMessage,
                        style = MaterialTheme.typography.labelSmall,
                        color = if (statusMessage.startsWith("Connected") || statusMessage.startsWith("Fetched")) Color(0xFF10B981) else Color(0xFFEF4444),
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }

            // Dynamic Fallback Chain Card
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .claySurface(color = ClayColors.SurfaceWhite, cornerRadius = 22.dp, depth = 7.dp)
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Dynamic Fallback Chain",
                            style = MaterialTheme.typography.titleMedium,
                            color = ClayColors.TextDark,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = "Auto-retries next model if primary hits quota (429) or error — no retired models.",
                            style = MaterialTheme.typography.bodySmall,
                            color = ClayColors.TextMuted
                        )
                    }
                    Switch(
                        checked = config.fallbackEnabled,
                        onCheckedChange = { enabled -> onUpdateConfig { it.copy(fallbackEnabled = enabled) } },
                        colors = SwitchDefaults.colors(
                            checkedThumbColor = Color.White,
                            checkedTrackColor = ClayColors.AccentBlue
                        )
                    )
                }

                if (config.fallbackEnabled) {
                    OutlinedTextField(
                        value = fallbackText,
                        onValueChange = { raw ->
                            fallbackText = raw
                            val parsed = raw.split(",").map { it.trim() }.filter { it.isNotBlank() }
                            onUpdateConfig { it.copy(fallbackModels = parsed) }
                        },
                        label = { Text("Fallback Models (comma-separated)") },
                        placeholder = { Text("gemini-2.5-flash-lite, gemini-3.5-flash-lite, gemini-2.5-pro") },
                        singleLine = false,
                        maxLines = 3,
                        modifier = Modifier.fillMaxWidth(),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedTextColor = ClayColors.TextDark,
                            unfocusedTextColor = ClayColors.TextDark,
                            focusedBorderColor = ClayColors.AccentBlue,
                            unfocusedBorderColor = ClayColors.TextMuted.copy(alpha = 0.35f)
                        )
                    )

                    Text(
                        text = "Tap any model to add to fallback chain:",
                        style = MaterialTheme.typography.labelSmall,
                        color = ClayColors.TextMuted
                    )
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        defaultSuggested.forEach { m ->
                            val included = config.fallbackModels.contains(m)
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(14.dp))
                                    .background(if (included) ClayColors.AccentBlue.copy(alpha = 0.16f) else ClayColors.UserBubbleSky.copy(alpha = 0.55f))
                                    .border(
                                        1.dp,
                                        if (included) ClayColors.AccentBlue else ClayColors.TextMuted.copy(alpha = 0.25f),
                                        RoundedCornerShape(14.dp)
                                    )
                                    .clickable {
                                        val next = if (included) config.fallbackModels.filterNot { it == m }
                                        else (config.fallbackModels + m).distinct()
                                        fallbackText = next.joinToString(", ")
                                        onUpdateConfig { it.copy(fallbackModels = next) }
                                    }
                                    .padding(horizontal = 10.dp, vertical = 6.dp)
                            ) {
                                Text(
                                    text = if (included) "$m (Active)" else "+ $m",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (included) ClayColors.AccentBlue else ClayColors.TextDark,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(24.dp))
        }
    }
}
