package com.venomai.free.triggers

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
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
import androidx.compose.ui.unit.dp
import com.venomai.free.R
import com.venomai.free.ui.components.GlassCard
import com.venomai.free.ui.screens.SectionScreenScaffold
import com.venomai.free.ui.theme.VenomColors
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun EventTriggersScreen(
    config: EventTriggersConfig,
    rules: List<EventTriggerRule>,
    logs: List<TriggerLogEntry>,
    onBack: () -> Unit,
    onSaveConfig: (EventTriggersConfig) -> Unit,
    onAddRule: (EventTriggerRule) -> Unit,
    onToggleRule: (String, Boolean) -> Unit,
    onDeleteRule: (String) -> Unit,
    onTestFireRule: (EventTriggerRule) -> Unit
) {
    var customTitle by remember { mutableStateOf("") }
    var selectedEvent by remember { mutableStateOf(TriggerEventType.BATTERY_LOW) }
    var selectedAction by remember { mutableStateOf(TriggerActionType.SPEAK_ANNOUNCEMENT) }
    var customPayload by remember { mutableStateOf("") }

    SectionScreenScaffold(
        title = "Event Triggers",
        subtitle = "Smart phone-event routines, Quiet Hours & live history log",
        onBack = onBack
    ) {
        // Master & Quiet Hours Card
        GlassCard(modifier = Modifier.fillMaxWidth(), borderAccent = VenomColors.CyanAccent) {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Event Triggers Engine",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = VenomColors.TextPrimary
                        )
                        Text(
                            text = "Cooldown Guard: ${config.cooldownSeconds}s anti-spam",
                            style = MaterialTheme.typography.labelSmall,
                            color = VenomColors.TextSecondary
                        )
                    }
                    Switch(
                        checked = config.masterEnabled,
                        onCheckedChange = { onSaveConfig(config.copy(masterEnabled = it)) },
                        colors = SwitchDefaults.colors(
                            checkedThumbColor = Color.White,
                            checkedTrackColor = VenomColors.CyanAccent
                        )
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Quiet Hours (${config.quietStartHour}:00 - ${config.quietEndHour}:00)",
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.SemiBold,
                            color = VenomColors.TextPrimary
                        )
                        Text(
                            text = "Sleep time mein spoken announcements automatically mute rahenge",
                            style = MaterialTheme.typography.labelSmall,
                            color = VenomColors.TextSecondary
                        )
                    }
                    Switch(
                        checked = config.quietHoursEnabled,
                        onCheckedChange = { onSaveConfig(config.copy(quietHoursEnabled = it)) },
                        colors = SwitchDefaults.colors(
                            checkedThumbColor = Color.White,
                            checkedTrackColor = VenomColors.EmeraldAccent
                        )
                    )
                }
            }
        }

        // 1-Tap Pre-built Templates
        GlassCard(modifier = Modifier.fillMaxWidth(), borderAccent = VenomColors.EmeraldAccent) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = "1-Tap Pre-built Templates",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    color = VenomColors.TextPrimary
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    EventTriggerTemplates.presets.forEach { tpl ->
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(12.dp))
                                .background(VenomColors.EmeraldAccent.copy(alpha = 0.14f))
                                .border(1.dp, VenomColors.EmeraldAccent.copy(alpha = 0.5f), RoundedCornerShape(12.dp))
                                .clickable { onAddRule(tpl.copy(id = java.util.UUID.randomUUID().toString())) }
                                .padding(horizontal = 12.dp, vertical = 8.dp)
                        ) {
                            Text(
                                text = "+ ${tpl.title}",
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.SemiBold,
                                color = VenomColors.EmeraldAccent
                            )
                        }
                    }
                }
            }
        }

        // Custom Rule Builder
        GlassCard(modifier = Modifier.fillMaxWidth(), borderAccent = VenomColors.VioletAccent) {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = "Custom Rule Builder",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    color = VenomColors.TextPrimary
                )
                OutlinedTextField(
                    value = customTitle,
                    onValueChange = { customTitle = it },
                    label = { Text("Rule Name (e.g. Earbuds Music)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = VenomColors.VioletAccent,
                        unfocusedBorderColor = VenomColors.GlassBorderSubtle,
                        focusedTextColor = VenomColors.TextPrimary,
                        unfocusedTextColor = VenomColors.TextPrimary
                    )
                )
                Text("When Event Happens:", style = MaterialTheme.typography.labelSmall, color = VenomColors.TextSecondary)
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    TriggerEventType.entries.forEach { ev ->
                        val active = selectedEvent == ev
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(10.dp))
                                .background(if (active) VenomColors.VioletAccent.copy(alpha = 0.2f) else VenomColors.GlassFill)
                                .border(1.dp, if (active) VenomColors.VioletAccent else VenomColors.GlassBorderSubtle, RoundedCornerShape(10.dp))
                                .clickable { selectedEvent = ev }
                                .padding(horizontal = 10.dp, vertical = 6.dp)
                        ) {
                            Text(ev.label, style = MaterialTheme.typography.labelSmall, color = if (active) VenomColors.VioletAccent else VenomColors.TextPrimary)
                        }
                    }
                }
                Text("Then Venom Does:", style = MaterialTheme.typography.labelSmall, color = VenomColors.TextSecondary)
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    TriggerActionType.entries.forEach { act ->
                        val active = selectedAction == act
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(10.dp))
                                .background(if (active) VenomColors.CyanAccent.copy(alpha = 0.2f) else VenomColors.GlassFill)
                                .border(1.dp, if (active) VenomColors.CyanAccent else VenomColors.GlassBorderSubtle, RoundedCornerShape(10.dp))
                                .clickable { selectedAction = act }
                                .padding(horizontal = 10.dp, vertical = 6.dp)
                        ) {
                            Text(act.label, style = MaterialTheme.typography.labelSmall, color = if (active) VenomColors.CyanAccent else VenomColors.TextPrimary)
                        }
                    }
                }
                OutlinedTextField(
                    value = customPayload,
                    onValueChange = { customPayload = it },
                    label = { Text("Announcement / Custom Venom Prompt (Optional)") },
                    singleLine = false,
                    maxLines = 2,
                    modifier = Modifier.fillMaxWidth(),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = VenomColors.VioletAccent,
                        unfocusedBorderColor = VenomColors.GlassBorderSubtle,
                        focusedTextColor = VenomColors.TextPrimary,
                        unfocusedTextColor = VenomColors.TextPrimary
                    )
                )
                Button(
                    onClick = {
                        val title = customTitle.trim().ifEmpty { "${selectedEvent.label} -> ${selectedAction.label}" }
                        onAddRule(
                            EventTriggerRule(
                                title = title,
                                eventType = selectedEvent,
                                actionType = selectedAction,
                                payloadText = customPayload.trim()
                            )
                        )
                        customTitle = ""
                        customPayload = ""
                    },
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(14.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = VenomColors.VioletAccent,
                        contentColor = Color.White
                    )
                ) {
                    Icon(painter = painterResource(R.drawable.ic_add), contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Add Event Trigger", fontWeight = FontWeight.Bold)
                }
            }
        }

        // Active Rules List
        GlassCard(modifier = Modifier.fillMaxWidth(), borderAccent = VenomColors.CyanAccent) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = "Your Triggers (${rules.size})",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    color = VenomColors.TextPrimary
                )
                if (rules.isEmpty()) {
                    Text(
                        text = "Abhi koi trigger active nahi hai — upar 1-tap template ya custom rule add karein.",
                        style = MaterialTheme.typography.bodySmall,
                        color = VenomColors.TextSecondary
                    )
                } else {
                    rules.forEach { rule ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .background(VenomColors.GlassFill)
                                .border(1.dp, VenomColors.GlassBorderSubtle, RoundedCornerShape(12.dp))
                                .padding(10.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(rule.title, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold, color = VenomColors.TextPrimary)
                                Text("${rule.eventType.label} -> ${rule.actionType.label}", style = MaterialTheme.typography.labelSmall, color = VenomColors.CyanAccent)
                            }
                            OutlinedButton(
                                onClick = { onTestFireRule(rule) },
                                shape = RoundedCornerShape(10.dp),
                                border = BorderStroke(1.dp, VenomColors.EmeraldAccent)
                            ) {
                                Text("Test", style = MaterialTheme.typography.labelSmall, color = VenomColors.EmeraldAccent)
                            }
                            Switch(
                                checked = rule.enabled,
                                onCheckedChange = { onToggleRule(rule.id, it) },
                                colors = SwitchDefaults.colors(checkedThumbColor = Color.White, checkedTrackColor = VenomColors.EmeraldAccent)
                            )
                            IconButton(onClick = { onDeleteRule(rule.id) }) {
                                Icon(painter = painterResource(R.drawable.ic_trash), contentDescription = "Delete", tint = VenomColors.CrimsonAccent, modifier = Modifier.size(18.dp))
                            }
                        }
                    }
                }
            }
        }

        // Live Timestamped History Log
        GlassCard(modifier = Modifier.fillMaxWidth(), borderAccent = VenomColors.EmeraldAccent) {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    text = "Live Trigger History (${logs.size})",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    color = VenomColors.TextPrimary
                )
                if (logs.isEmpty()) {
                    Text(
                        text = "Abhi tak koi event trigger fire nahi hua hai.",
                        style = MaterialTheme.typography.labelSmall,
                        color = VenomColors.TextSecondary
                    )
                } else {
                    val fmt = remember { SimpleDateFormat("dd MMM, hh:mm:ss a", Locale.getDefault()) }
                    logs.take(12).forEach { log ->
                        Text(
                            text = "[${fmt.format(Date(log.timestampMs))}] ${log.ruleTitle} (${log.eventLabel}) -> ${log.actionOutcome}",
                            style = MaterialTheme.typography.labelSmall,
                            color = VenomColors.TextSecondary
                        )
                    }
                }
            }
        }
    }
}
