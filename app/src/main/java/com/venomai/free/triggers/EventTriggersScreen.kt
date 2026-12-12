package com.venomai.free.triggers

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.PowerManager
import android.provider.Settings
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
import androidx.compose.foundation.shape.CircleShape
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
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.venomai.free.R
import com.venomai.free.ui.components.GlassCard
import com.venomai.free.ui.screens.SectionScaffold
import com.venomai.free.ui.theme.VenomColors
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private fun checkBatteryUnrestricted(context: Context): Boolean {
    val pm = context.getSystemService(Context.POWER_SERVICE) as? PowerManager ?: return false
    return runCatching { pm.isIgnoringBatteryOptimizations(context.packageName) }.getOrDefault(false)
}

private fun openBatteryUnrestrictedSettings(context: Context) {
    val directIntent = Intent(
        Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS,
        Uri.parse("package:${context.packageName}")
    ).apply { addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) }

    val openedDirect = runCatching {
        context.startActivity(directIntent)
        true
    }.getOrDefault(false)

    if (!openedDirect) {
        runCatching {
            val fallback = Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(fallback)
        }
    }
}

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
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val isServiceRunning by EventTriggerRuntimeBus.isServiceRunning.collectAsStateWithLifecycle()
    var isBatteryUnrestricted by remember { mutableStateOf(checkBatteryUnrestricted(context)) }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                isBatteryUnrestricted = checkBatteryUnrestricted(context)
                VenomEventTriggersService.sync(context)
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    var customTitle by remember { mutableStateOf("") }
    var selectedEvent by remember { mutableStateOf(TriggerEventType.CHARGER_CONNECTED) }
    var selectedAction by remember { mutableStateOf(TriggerActionType.SPEAK_ANNOUNCEMENT) }
    var customPayload by remember { mutableStateOf("") }

    val builtInRules = remember(rules) { rules.filter { it.isBuiltIn } }
    val customRules = remember(rules) { rules.filterNot { it.isBuiltIn } }

    SectionScaffold(
        title = "Event Triggers",
        subtitle = "24/7 Foreground Service • Gemini Live voice alerts even when app is closed",
        onBack = onBack
    ) {
        // Master, 24/7 Foreground Service Status & Battery Unrestricted Card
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
                            text = "24/7 Foreground Service + Gemini Live Voice • Cooldown: ${config.cooldownSeconds}s",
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

                // Live Foreground Service + Battery Unrestricted Status Strip
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(VenomColors.GlassFill)
                        .border(
                            1.dp,
                            if (isServiceRunning) VenomColors.EmeraldAccent.copy(alpha = 0.5f)
                            else VenomColors.AmberAccent.copy(alpha = 0.5f),
                            RoundedCornerShape(12.dp)
                        )
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        modifier = Modifier.weight(1f),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(9.dp)
                                .clip(CircleShape)
                                .background(
                                    if (isServiceRunning) VenomColors.EmeraldAccent
                                    else VenomColors.AmberAccent
                                )
                        )
                        Column {
                            Text(
                                text = if (isServiceRunning) "Background Service: Running 24/7"
                                else "Background Service: Stopped",
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.Bold,
                                color = if (isServiceRunning) VenomColors.EmeraldAccent else VenomColors.AmberAccent
                            )
                            Text(
                                text = if (isBatteryUnrestricted) {
                                    "Battery: Unrestricted (App band hone par bhi kaam karega)"
                                } else {
                                    "Battery Optimized hai — 24/7 background ke liye Unrestricted karein"
                                },
                                style = MaterialTheme.typography.labelSmall,
                                color = VenomColors.TextSecondary
                            )
                        }
                    }
                    if (!isBatteryUnrestricted) {
                        Spacer(modifier = Modifier.width(8.dp))
                        OutlinedButton(
                            onClick = { openBatteryUnrestrictedSettings(context) },
                            shape = RoundedCornerShape(10.dp),
                            border = BorderStroke(1.dp, VenomColors.AmberAccent)
                        ) {
                            Text(
                                "Allow",
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                color = VenomColors.AmberAccent
                            )
                        }
                    }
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
                            text = "ON hone par sleep hours mein spoken alerts auto-mute rahenge",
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

        // Dedicated Per-Event ON/OFF Toggles (Charger Connected/Disconnected, Battery, BT, Headphones, Wi-Fi)
        GlassCard(modifier = Modifier.fillMaxWidth(), borderAccent = VenomColors.EmeraldAccent) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = "System Event Toggles (${builtInRules.count { it.enabled }}/${builtInRules.size} ON)",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    color = VenomColors.TextPrimary
                )
                Text(
                    text = "Har event ka apna ON/OFF toggle control — Test tap karke turant Gemini Live voice sun sakte ho.",
                    style = MaterialTheme.typography.labelSmall,
                    color = VenomColors.TextSecondary
                )
                builtInRules.forEach { rule ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(VenomColors.GlassFill)
                            .border(
                                1.dp,
                                if (rule.enabled) VenomColors.EmeraldAccent.copy(alpha = 0.45f) else VenomColors.GlassBorderSubtle,
                                RoundedCornerShape(12.dp)
                            )
                            .padding(horizontal = 10.dp, vertical = 8.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                            Text(
                                text = rule.title,
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.Bold,
                                color = VenomColors.TextPrimary
                            )
                            Text(
                                text = "${rule.actionType.label} • ${rule.payloadText.ifBlank { rule.eventType.label }}",
                                style = MaterialTheme.typography.labelSmall,
                                color = VenomColors.TextSecondary,
                                maxLines = 2
                            )
                        }
                        OutlinedButton(
                            onClick = { onTestFireRule(rule) },
                            shape = RoundedCornerShape(10.dp),
                            border = BorderStroke(1.dp, VenomColors.CyanAccent)
                        ) {
                            Text("Test", style = MaterialTheme.typography.labelSmall, color = VenomColors.CyanAccent)
                        }
                        Spacer(modifier = Modifier.width(6.dp))
                        Switch(
                            checked = rule.enabled,
                            onCheckedChange = { onToggleRule(rule.id, it) },
                            colors = SwitchDefaults.colors(
                                checkedThumbColor = Color.White,
                                checkedTrackColor = VenomColors.EmeraldAccent
                            )
                        )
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
                                payloadText = customPayload.trim(),
                                isBuiltIn = false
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
                    Text("Add Custom Trigger", fontWeight = FontWeight.Bold)
                }

                // Quick Extra Templates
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
                                .clickable { onAddRule(tpl.copy(id = java.util.UUID.randomUUID().toString(), isBuiltIn = false)) }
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

        // Custom User Rules List
        if (customRules.isNotEmpty()) {
            GlassCard(modifier = Modifier.fillMaxWidth(), borderAccent = VenomColors.CyanAccent) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "Your Custom Triggers (${customRules.size})",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color = VenomColors.TextPrimary
                    )
                    customRules.forEach { rule ->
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
                        text = "Abhi tak koi event trigger fire nahi hua hai — upar kisi bhi event par 'Test' tap karein ya charger lagayein.",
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
