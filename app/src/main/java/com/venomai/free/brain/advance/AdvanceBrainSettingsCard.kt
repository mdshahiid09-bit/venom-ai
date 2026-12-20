package com.venomai.free.brain.advance

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.venomai.free.ui.components.GlassCard
import com.venomai.free.ui.theme.VenomColors
import kotlin.math.roundToInt

@Composable
fun AdvanceBrainSettingsCard(isAdmin: Boolean) {
    val context = LocalContext.current
    val store = remember { AdvanceBrainRuntime.store(context) }
    var config by remember { mutableStateOf(store.loadConfig()) }
    var memory by remember { mutableStateOf(store.current()) }
    var expanded by remember { mutableStateOf(false) }
    var statusText by remember { mutableStateOf<String?>(null) }

    val exportLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/x-ndjson")
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        runCatching {
            val payload = store.exportJsonl()
            val lineCount = payload.lineSequence().count { it.isNotBlank() }
            context.contentResolver.openOutputStream(uri)?.use { out ->
                out.write(payload.toByteArray(Charsets.UTF_8))
            } ?: error("Unable to open output stream")
            statusText = "Exported $lineCount JSONL lines."
        }.onFailure { err ->
            statusText = "Export failed: ${err.message ?: "unknown error"}"
        }
    }

    val importLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        runCatching {
            val raw = context.contentResolver.openInputStream(uri)?.use { input ->
                input.bufferedReader(Charsets.UTF_8).readText()
            } ?: error("Unable to open input stream")
            val imported = store.importJsonl(raw, replaceExisting = false)
            memory = store.current()
            statusText = "Imported $imported memory records."
        }.onFailure { err ->
            statusText = "Import failed: ${err.message ?: "unknown error"}"
        }
    }

    fun applyConfig(next: AdvanceBrainConfig) {
        AdvanceBrainRuntime.updateConfig(context, next)
        config = store.loadConfig()
    }

    GlassCard(
        modifier = Modifier.fillMaxWidth(),
        borderAccent = if (config.enabled) VenomColors.CyanAccent.copy(alpha = 0.65f) else VenomColors.VioletAccent.copy(alpha = 0.45f)
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable {
                        memory = store.current()
                        expanded = !expanded
                    },
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Advance Venom Brain",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = VenomColors.TextPrimary
                    )
                    Text(
                        text = if (config.enabled) {
                            "Autonomous silence speech (${config.silenceIntervalSeconds}s) & 4-layer learning active."
                        } else {
                            "Tap to configure silence speech, live reactions & 4-layer memory."
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = VenomColors.TextSecondary
                    )
                }
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = if (config.enabled) "ON · ${config.silenceIntervalSeconds}s" else "OFF",
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.Bold,
                    color = if (config.enabled) VenomColors.EmeraldAccent else VenomColors.AmberAccent
                )
            }

            AnimatedVisibility(visible = expanded) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    Spacer(modifier = Modifier.height(12.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text("Enable Autonomous Brain", style = MaterialTheme.typography.bodyMedium, color = VenomColors.TextPrimary)
                        Switch(
                            checked = config.enabled,
                            onCheckedChange = { applyConfig(config.copy(enabled = it)) },
                            colors = SwitchDefaults.colors(
                                checkedThumbColor = VenomColors.TextPrimary,
                                checkedTrackColor = VenomColors.CyanAccent
                            )
                        )
                    }
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        text = "Silence Interval: ${config.silenceIntervalSeconds}s (10–15s)",
                        style = MaterialTheme.typography.bodySmall,
                        fontWeight = FontWeight.Medium,
                        color = VenomColors.TextPrimary
                    )
                    Slider(
                        value = config.silenceIntervalSeconds.toFloat(),
                        onValueChange = {
                            val sec = it.roundToInt().coerceIn(
                                AdvanceBrainConfig.MIN_SILENCE_INTERVAL_SECONDS,
                                AdvanceBrainConfig.MAX_SILENCE_INTERVAL_SECONDS
                            )
                            applyConfig(config.copy(silenceIntervalSeconds = sec))
                        },
                        valueRange = AdvanceBrainConfig.MIN_SILENCE_INTERVAL_SECONDS.toFloat()..
                            AdvanceBrainConfig.MAX_SILENCE_INTERVAL_SECONDS.toFloat(),
                        steps = 4,
                        colors = SliderDefaults.colors(
                            thumbColor = VenomColors.CyanAccent,
                            activeTrackColor = VenomColors.CyanAccent
                        )
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text("Live Setting Change Reactions", style = MaterialTheme.typography.bodyMedium, color = VenomColors.TextPrimary)
                        Switch(checked = config.reactToSettingChanges, onCheckedChange = { applyConfig(config.copy(reactToSettingChanges = it)) })
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text("Visual / Screen Change Reactions", style = MaterialTheme.typography.bodyMedium, color = VenomColors.TextPrimary)
                        Switch(checked = config.reactToVisualChanges, onCheckedChange = { applyConfig(config.copy(reactToVisualChanges = it)) })
                    }
                    Spacer(modifier = Modifier.height(10.dp))
                    val openTopics = memory.ongoingTopics.count { it.status == "open" }
                    Text(
                        text = "4-Layer Memory: ${memory.habits.size} Habits • $openTopics Open Topics • Score ${memory.engagement.score} • ${memory.styleProfile.preferredVibe}",
                        style = MaterialTheme.typography.bodySmall,
                        color = VenomColors.TextSecondary
                    )
                    Spacer(modifier = Modifier.height(10.dp))
                    OutlinedButton(
                        onClick = {
                            store.clearAll()
                            memory = store.current()
                            statusText = "4-Layer Brain Memory cleared."
                        },
                        modifier = Modifier.fillMaxWidth(),
                        border = BorderStroke(1.dp, VenomColors.CrimsonAccent.copy(alpha = 0.6f)),
                        shape = RoundedCornerShape(14.dp)
                    ) { Text("Clear 4-Layer Memory", color = VenomColors.TextPrimary) }

                    if (isAdmin) {
                        Spacer(modifier = Modifier.height(10.dp))
                        Text(
                            text = "Admin Training Dataset (Local-Only JSONL)",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = VenomColors.AmberAccent
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedButton(
                                onClick = { exportLauncher.launch("venom_brain_memory.jsonl") },
                                modifier = Modifier.weight(1f),
                                border = BorderStroke(1.dp, VenomColors.EmeraldAccent.copy(alpha = 0.7f)),
                                shape = RoundedCornerShape(14.dp)
                            ) { Text("Export JSONL", color = VenomColors.TextPrimary) }
                            OutlinedButton(
                                onClick = { importLauncher.launch(arrayOf("*/*")) },
                                modifier = Modifier.weight(1f),
                                border = BorderStroke(1.dp, VenomColors.CyanAccent.copy(alpha = 0.7f)),
                                shape = RoundedCornerShape(14.dp)
                            ) { Text("Import JSONL", color = VenomColors.TextPrimary) }
                        }
                    }
                    if (!statusText.isNullOrBlank()) {
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(statusText.orEmpty(), style = MaterialTheme.typography.bodySmall, color = VenomColors.EmeraldAccent)
                    }
                }
            }
        }
    }
}
