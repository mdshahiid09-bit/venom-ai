package com.venomai.free.ui.screens

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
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
import com.venomai.free.brain.advance.AdvanceBrainConfig
import com.venomai.free.brain.advance.AdvanceBrainRuntime
import com.venomai.free.brain.advance.HabitEntry
import com.venomai.free.brain.advance.OngoingTopic
import com.venomai.free.ui.components.GlassCard
import com.venomai.free.ui.theme.VenomColors
import kotlin.math.roundToInt

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AdvanceBrainScreen(
    isAdmin: Boolean,
    activePersonaLabel: String,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val store = remember { AdvanceBrainRuntime.store(context) }
    var config by remember { mutableStateOf(store.loadConfig()) }
    var memory by remember { mutableStateOf(store.current()) }
    var statusText by remember { mutableStateOf<String?>(null) }
    var habitCategory by remember { mutableStateOf("routine") }
    var habitSummary by remember { mutableStateOf("") }
    var topicInput by remember { mutableStateOf("") }
    var replaceOnImport by remember { mutableStateOf(false) }

    fun applyConfig(next: AdvanceBrainConfig) {
        AdvanceBrainRuntime.updateConfig(context, next)
        config = store.loadConfig()
    }

    fun refreshMemory() {
        memory = store.current()
    }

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
            val imported = store.importJsonl(raw, replaceExisting = replaceOnImport)
            refreshMemory()
            statusText = "Imported $imported records (${if (replaceOnImport) "replaced" else "merged"})."
        }.onFailure { err ->
            statusText = "Import failed: ${err.message ?: "unknown error"}"
        }
    }

    val fieldColors = OutlinedTextFieldDefaults.colors(
        focusedBorderColor = VenomColors.CyanAccent,
        unfocusedBorderColor = VenomColors.TextSecondary.copy(alpha = 0.4f),
        focusedTextColor = VenomColors.TextPrimary,
        unfocusedTextColor = VenomColors.TextPrimary
    )

    SectionScaffold(
        title = "Advance Venom Brain",
        subtitle = "Autonomous speech, live reactions & 4-layer self-learning",
        onBack = onBack
    ) {
        GlassCard(
            modifier = Modifier.fillMaxWidth(),
            borderAccent = if (config.enabled) VenomColors.EmeraldAccent.copy(alpha = 0.7f) else VenomColors.AmberAccent.copy(alpha = 0.6f)
        ) {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = if (config.enabled) "BRAIN ACTIVE" else "BRAIN PAUSED",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = if (config.enabled) VenomColors.EmeraldAccent else VenomColors.AmberAccent
                    )
                    Text(
                        text = "Persona: $activePersonaLabel • Thermal Cap: ${"%.1f".format(config.maxThermalCelsius)}°C",
                        style = MaterialTheme.typography.bodySmall,
                        color = VenomColors.TextSecondary
                    )
                }
                Switch(
                    checked = config.enabled,
                    onCheckedChange = { applyConfig(config.copy(enabled = it)) },
                    colors = SwitchDefaults.colors(checkedThumbColor = VenomColors.TextPrimary, checkedTrackColor = VenomColors.EmeraldAccent)
                )
            }
            Spacer(modifier = Modifier.height(10.dp))
            val openCount = memory.ongoingTopics.count { it.status == "open" }
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text("Habits: ${memory.habits.size}", style = MaterialTheme.typography.labelMedium, color = VenomColors.CyanAccent)
                Text("Open Topics: $openCount", style = MaterialTheme.typography.labelMedium, color = VenomColors.VioletAccent)
                Text("Score: ${memory.engagement.score}", style = MaterialTheme.typography.labelMedium, color = VenomColors.EmeraldAccent)
            }
        }

        GlassCard(modifier = Modifier.fillMaxWidth(), borderAccent = VenomColors.CyanAccent.copy(alpha = 0.45f)) {
            Text("Engine Controls", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, color = VenomColors.TextPrimary)
            Spacer(modifier = Modifier.height(8.dp))
            Text("Silence Interval: ${config.silenceIntervalSeconds}s (10–15s)", style = MaterialTheme.typography.bodySmall, color = VenomColors.TextPrimary)
            Slider(
                value = config.silenceIntervalSeconds.toFloat(),
                onValueChange = {
                    val sec = it.roundToInt().coerceIn(AdvanceBrainConfig.MIN_SILENCE_INTERVAL_SECONDS, AdvanceBrainConfig.MAX_SILENCE_INTERVAL_SECONDS)
                    applyConfig(config.copy(silenceIntervalSeconds = sec))
                },
                valueRange = AdvanceBrainConfig.MIN_SILENCE_INTERVAL_SECONDS.toFloat()..AdvanceBrainConfig.MAX_SILENCE_INTERVAL_SECONDS.toFloat(),
                steps = 4,
                colors = SliderDefaults.colors(thumbColor = VenomColors.CyanAccent, activeTrackColor = VenomColors.CyanAccent)
            )
            Text("Max Autonomous Turns: ${config.maxConsecutiveAutonomousTurns}", style = MaterialTheme.typography.bodySmall, color = VenomColors.TextPrimary)
            Slider(
                value = config.maxConsecutiveAutonomousTurns.toFloat(),
                onValueChange = { applyConfig(config.copy(maxConsecutiveAutonomousTurns = it.roundToInt().coerceIn(1, 5))) },
                valueRange = 1f..5f,
                steps = 3,
                colors = SliderDefaults.colors(thumbColor = VenomColors.VioletAccent, activeTrackColor = VenomColors.VioletAccent)
            )
            Text("Thermal Safety Limit: ${"%.1f".format(config.maxThermalCelsius)}°C", style = MaterialTheme.typography.bodySmall, color = VenomColors.TextPrimary)
            Slider(
                value = config.maxThermalCelsius,
                onValueChange = { applyConfig(config.copy(maxThermalCelsius = (it * 2f).roundToInt() / 2f)) },
                valueRange = 38f..43f,
                colors = SliderDefaults.colors(thumbColor = VenomColors.AmberAccent, activeTrackColor = VenomColors.AmberAccent)
            )
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Text("Live Setting Change Reactions", style = MaterialTheme.typography.bodyMedium, color = VenomColors.TextPrimary)
                Switch(checked = config.reactToSettingChanges, onCheckedChange = { applyConfig(config.copy(reactToSettingChanges = it)) })
            }
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Text("Visual / Screen Change Reactions", style = MaterialTheme.typography.bodyMedium, color = VenomColors.TextPrimary)
                Switch(checked = config.reactToVisualChanges, onCheckedChange = { applyConfig(config.copy(reactToVisualChanges = it)) })
            }
        }

        GlassCard(modifier = Modifier.fillMaxWidth(), borderAccent = VenomColors.CyanAccent.copy(alpha = 0.4f)) {
            Text("Layer 1 • Habits (${memory.habits.size})", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, color = VenomColors.TextPrimary)
            Spacer(modifier = Modifier.height(6.dp))
            OutlinedTextField(value = habitSummary, onValueChange = { habitSummary = it }, modifier = Modifier.fillMaxWidth(), label = { Text("Add habit (e.g. Codes late night)") }, singleLine = true, colors = fieldColors)
            Spacer(modifier = Modifier.height(6.dp))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf("routine", "preference", "mood").forEach { cat ->
                    FilterChip(selected = habitCategory == cat, onClick = { habitCategory = cat }, label = { Text(cat) })
                }
            }
            Spacer(modifier = Modifier.height(6.dp))
            Button(
                onClick = {
                    val clean = habitSummary.trim()
                    if (clean.isNotEmpty()) {
                        store.recordHabit(HabitEntry(id = "h_${System.currentTimeMillis()}", category = habitCategory, summary = clean, confidence = 0.8f, lastObservedAtMs = System.currentTimeMillis()))
                        habitSummary = ""
                        refreshMemory()
                        statusText = "Habit saved."
                    }
                },
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(14.dp),
                colors = ButtonDefaults.buttonColors(containerColor = VenomColors.CyanAccent)
            ) { Text("Save Habit", color = VenomColors.TextPrimary) }
            memory.habits.take(8).forEach { h ->
                Spacer(modifier = Modifier.height(6.dp))
                Text("• [${h.category}] ${h.summary}", style = MaterialTheme.typography.bodySmall, color = VenomColors.TextSecondary)
            }
        }

        GlassCard(modifier = Modifier.fillMaxWidth(), borderAccent = VenomColors.VioletAccent.copy(alpha = 0.45f)) {
            Text("Layer 2 • Ongoing Topics (${memory.ongoingTopics.size})", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, color = VenomColors.TextPrimary)
            Spacer(modifier = Modifier.height(6.dp))
            OutlinedTextField(value = topicInput, onValueChange = { topicInput = it }, modifier = Modifier.fillMaxWidth(), label = { Text("Add open topic to recall naturally") }, singleLine = true, colors = fieldColors)
            Spacer(modifier = Modifier.height(6.dp))
            Button(
                onClick = {
                    val clean = topicInput.trim()
                    if (clean.isNotEmpty()) {
                        store.upsertOngoingTopic(OngoingTopic(id = "t_${System.currentTimeMillis()}", topic = clean, status = "open", updatedAtMs = System.currentTimeMillis()))
                        topicInput = ""
                        refreshMemory()
                        statusText = "Topic added."
                    }
                },
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(14.dp),
                colors = ButtonDefaults.buttonColors(containerColor = VenomColors.VioletAccent)
            ) { Text("Add Open Topic", color = VenomColors.TextPrimary) }
            memory.ongoingTopics.take(8).forEach { t ->
                Spacer(modifier = Modifier.height(6.dp))
                Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                    Text(
                        text = "${if (t.status == "open") "●" else "✓"} ${t.topic}",
                        style = MaterialTheme.typography.bodySmall,
                        color = if (t.status == "open") VenomColors.TextPrimary else VenomColors.TextSecondary,
                        modifier = Modifier.weight(1f)
                    )
                    if (t.status == "open") {
                        Spacer(modifier = Modifier.width(8.dp))
                        OutlinedButton(
                            onClick = { store.resolveTopic(t.id); refreshMemory() },
                            shape = RoundedCornerShape(10.dp),
                            border = BorderStroke(1.dp, VenomColors.EmeraldAccent.copy(alpha = 0.6f))
                        ) { Text("Done", style = MaterialTheme.typography.labelSmall, color = VenomColors.EmeraldAccent) }
                    }
                }
            }
        }

        GlassCard(modifier = Modifier.fillMaxWidth(), borderAccent = VenomColors.EmeraldAccent.copy(alpha = 0.45f)) {
            val dampening = if (memory.engagement.score <= -3) "2x Cooldown Active" else "Normal Cadence"
            Text("Layer 3 • Engagement Score", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, color = VenomColors.TextPrimary)
            Text("Score: ${memory.engagement.score} • Engaged: ${memory.engagement.engagedCount} • Ignored: ${memory.engagement.ignoredCount} ($dampening)", style = MaterialTheme.typography.bodySmall, color = VenomColors.TextSecondary)
            Spacer(modifier = Modifier.height(8.dp))
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(
                    onClick = { store.recordEngagement(engaged = true); refreshMemory() },
                    modifier = Modifier.weight(1f),
                    border = BorderStroke(1.dp, VenomColors.EmeraldAccent.copy(alpha = 0.7f)),
                    shape = RoundedCornerShape(12.dp)
                ) { Text("+1 Engaged", color = VenomColors.EmeraldAccent) }
                OutlinedButton(
                    onClick = { store.recordEngagement(engaged = false); refreshMemory() },
                    modifier = Modifier.weight(1f),
                    border = BorderStroke(1.dp, VenomColors.AmberAccent.copy(alpha = 0.7f)),
                    shape = RoundedCornerShape(12.dp)
                ) { Text("-1 Ignored", color = VenomColors.AmberAccent) }
            }
        }

        GlassCard(modifier = Modifier.fillMaxWidth(), borderAccent = VenomColors.CyanAccent.copy(alpha = 0.4f)) {
            val style = memory.styleProfile
            Text("Layer 4 • Dynamic Style & Vibe", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, color = VenomColors.TextPrimary)
            Spacer(modifier = Modifier.height(6.dp))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf("casual_hinglish", "playful_hinglish", "sharp_boss", "warm_caring").forEach { vibe ->
                    FilterChip(
                        selected = style.preferredVibe == vibe,
                        onClick = { store.updateStyleProfile(style.copy(preferredVibe = vibe, updatedAtMs = System.currentTimeMillis())); refreshMemory() },
                        label = { Text(vibe) }
                    )
                }
            }
            Text("Humor Level: ${style.humorLevel}/5", style = MaterialTheme.typography.bodySmall, color = VenomColors.TextPrimary)
            Slider(value = style.humorLevel.toFloat(), onValueChange = { store.updateStyleProfile(style.copy(humorLevel = it.roundToInt().coerceIn(0, 5), updatedAtMs = System.currentTimeMillis())); refreshMemory() }, valueRange = 0f..5f, steps = 4)
            Text("Warmth Level: ${style.warmthLevel}/5", style = MaterialTheme.typography.bodySmall, color = VenomColors.TextPrimary)
            Slider(value = style.warmthLevel.toFloat(), onValueChange = { store.updateStyleProfile(style.copy(warmthLevel = it.roundToInt().coerceIn(0, 5), updatedAtMs = System.currentTimeMillis())); refreshMemory() }, valueRange = 0f..5f, steps = 4)
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Text("Prefer Short 1–2 Sentence Replies", style = MaterialTheme.typography.bodyMedium, color = VenomColors.TextPrimary)
                Switch(checked = style.prefersShortReplies, onCheckedChange = { store.updateStyleProfile(style.copy(prefersShortReplies = it, updatedAtMs = System.currentTimeMillis())); refreshMemory() })
            }
        }

        GlassCard(modifier = Modifier.fillMaxWidth(), borderAccent = VenomColors.AmberAccent.copy(alpha = 0.55f)) {
            Text("Memory Data & Dataset", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, color = VenomColors.TextPrimary)
            if (isAdmin) {
                Spacer(modifier = Modifier.height(6.dp))
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Text("Replace existing memory on import", style = MaterialTheme.typography.bodySmall, color = VenomColors.TextSecondary)
                    Switch(checked = replaceOnImport, onCheckedChange = { replaceOnImport = it })
                }
                Spacer(modifier = Modifier.height(6.dp))
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = { exportLauncher.launch("venom_brain_memory.jsonl") }, modifier = Modifier.weight(1f), border = BorderStroke(1.dp, VenomColors.EmeraldAccent.copy(alpha = 0.7f)), shape = RoundedCornerShape(14.dp)) { Text("Export JSONL", color = VenomColors.TextPrimary) }
                    OutlinedButton(onClick = { importLauncher.launch(arrayOf("*/*")) }, modifier = Modifier.weight(1f), border = BorderStroke(1.dp, VenomColors.CyanAccent.copy(alpha = 0.7f)), shape = RoundedCornerShape(14.dp)) { Text("Import JSONL", color = VenomColors.TextPrimary) }
                }
            }
            Spacer(modifier = Modifier.height(8.dp))
            OutlinedButton(
                onClick = { store.clearAll(); refreshMemory(); statusText = "All 4-layer Brain Memory cleared." },
                modifier = Modifier.fillMaxWidth(),
                border = BorderStroke(1.dp, VenomColors.CrimsonAccent.copy(alpha = 0.65f)),
                shape = RoundedCornerShape(14.dp)
            ) { Text("Clear All 4-Layer Memory", color = VenomColors.TextPrimary) }
            if (!statusText.isNullOrBlank()) {
                Spacer(modifier = Modifier.height(8.dp))
                Text(statusText.orEmpty(), style = MaterialTheme.typography.bodySmall, color = VenomColors.EmeraldAccent)
            }
        }
    }
}
