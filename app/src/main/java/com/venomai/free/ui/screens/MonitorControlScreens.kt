package com.venomai.free.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.venomai.free.automation.AppInstallMonitorEngine
import com.venomai.free.automation.ProductivityToolsEngine
import com.venomai.free.automation.ThermalCoolingEngine
import com.venomai.free.data.model.LiveConnectionState
import com.venomai.free.data.model.VenomSettings
import com.venomai.free.data.model.VenomUiState
import com.venomai.free.ui.components.GlassCard
import com.venomai.free.ui.theme.VenomColors
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.roundToInt

@Composable
fun AppInstallMonitorSectionScreen(
    uiState: VenomUiState,
    onBack: () -> Unit,
    onUpdateSettings: (String, (VenomSettings) -> VenomSettings) -> Unit,
    onTestGeminiVoiceAlert: () -> Unit,
    onClearHistory: () -> Unit
) {
    val settings = uiState.settings
    val recentEvents by AppInstallMonitorEngine.recentEvents.collectAsState()

    SectionScaffold(
        title = "App Install & Uninstall",
        subtitle = "Gemini Live voice alerts & Play Store automation",
        onBack = onBack
    ) {
        GlassCard(
            modifier = Modifier.fillMaxWidth(),
            borderAccent = VenomColors.CyanAccent.copy(alpha = 0.55f)
        ) {
            Text(
                text = "MONITOR CONTROLS",
                style = MaterialTheme.typography.labelLarge,
                color = VenomColors.CyanAccent
            )
            Spacer(modifier = Modifier.height(6.dp))
            MonitorToggleRow(
                title = "Master App Monitor",
                subtitle = "Enable or disable all Play Store install & uninstall voice alerts",
                checked = settings.appInstallMonitorEnabled,
                onCheckedChange = { enabled ->
                    onUpdateSettings(if (enabled) "App Monitor enabled" else "App Monitor disabled") {
                        it.copy(appInstallMonitorEnabled = enabled)
                    }
                }
            )
            MonitorToggleRow(
                title = "New App Install Voice Alert",
                subtitle = "Announce via Gemini Live whenever a new app finishes installing",
                checked = settings.announceAppInstall,
                onCheckedChange = { enabled ->
                    onUpdateSettings(if (enabled) "Install alerts ON" else "Install alerts OFF") {
                        it.copy(announceAppInstall = enabled)
                    }
                }
            )
            MonitorToggleRow(
                title = "App Uninstall Voice Alert",
                subtitle = "Announce via Gemini Live whenever any app is uninstalled",
                checked = settings.announceAppUninstall,
                onCheckedChange = { enabled ->
                    onUpdateSettings(if (enabled) "Uninstall alerts ON" else "Uninstall alerts OFF") {
                        it.copy(announceAppUninstall = enabled)
                    }
                }
            )
            MonitorToggleRow(
                title = "Play Store Auto-Tap Install",
                subtitle = "Use Accessibility Service to auto-tap Install button on Play Store",
                checked = settings.playStoreAutoTapInstall,
                onCheckedChange = { enabled ->
                    onUpdateSettings(if (enabled) "Play Store Auto-Tap ON" else "Play Store Auto-Tap OFF") {
                        it.copy(playStoreAutoTapInstall = enabled)
                    }
                }
            )
            MonitorToggleRow(
                title = "Quiet / Ignore System Updates",
                subtitle = "Only announce user apps — skip background Android system package updates",
                checked = settings.ignoreSystemAppUpdates,
                onCheckedChange = { enabled ->
                    onUpdateSettings(if (enabled) "System updates ignored" else "System updates announced") {
                        it.copy(ignoreSystemAppUpdates = enabled)
                    }
                }
            )
        }

        GlassCard(
            modifier = Modifier.fillMaxWidth(),
            borderAccent = VenomColors.EmeraldAccent.copy(alpha = 0.50f)
        ) {
            Text(
                text = "GEMINI LIVE VOICE MODE",
                style = MaterialTheme.typography.labelLarge,
                color = VenomColors.EmeraldAccent
            )
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = "100% Gemini Live native voice — Android local robotic TTS is completely disabled.",
                style = MaterialTheme.typography.bodySmall,
                color = VenomColors.TextSecondary
            )
            Spacer(modifier = Modifier.height(10.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                val alwaysOn = settings.appMonitorAlwaysGeminiVoice
                Button(
                    onClick = {
                        onUpdateSettings("Voice mode: Always Gemini Live") {
                            it.copy(appMonitorAlwaysGeminiVoice = true)
                        }
                    },
                    modifier = Modifier.weight(1f),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = if (alwaysOn) VenomColors.EmeraldAccent else VenomColors.MidnightSurface,
                        contentColor = if (alwaysOn) Color.Black else VenomColors.TextPrimary
                    ),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Text("Always Gemini Live", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold)
                }
                Button(
                    onClick = {
                        onUpdateSettings("Voice mode: Active Live Session Only") {
                            it.copy(appMonitorAlwaysGeminiVoice = false)
                        }
                    },
                    modifier = Modifier.weight(1f),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = if (!alwaysOn) VenomColors.CyanAccent else VenomColors.MidnightSurface,
                        contentColor = if (!alwaysOn) Color.Black else VenomColors.TextPrimary
                    ),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Text("Active Live Only", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold)
                }
            }
            Spacer(modifier = Modifier.height(10.dp))
            OutlinedButton(
                onClick = onTestGeminiVoiceAlert,
                modifier = Modifier.fillMaxWidth(),
                border = BorderStroke(1.dp, VenomColors.CyanAccent.copy(alpha = 0.6f)),
                shape = RoundedCornerShape(12.dp)
            ) {
                Text("Test Gemini Voice Alert", color = VenomColors.CyanAccent)
            }
        }

        GlassCard(
            modifier = Modifier.fillMaxWidth(),
            borderAccent = VenomColors.VioletAccent.copy(alpha = 0.45f)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "RECENT ACTIVITY (${recentEvents.size}/10)",
                    style = MaterialTheme.typography.labelLarge,
                    color = VenomColors.VioletAccent
                )
                if (recentEvents.isNotEmpty()) {
                    OutlinedButton(
                        onClick = onClearHistory,
                        shape = RoundedCornerShape(10.dp)
                    ) {
                        Text("Clear", style = MaterialTheme.typography.labelSmall, color = VenomColors.TextSecondary)
                    }
                }
            }
            Spacer(modifier = Modifier.height(8.dp))
            if (recentEvents.isEmpty()) {
                Text(
                    text = "No app install or uninstall events recorded yet in this session.",
                    style = MaterialTheme.typography.bodySmall,
                    color = VenomColors.TextMuted
                )
            } else {
                val fmt = SimpleDateFormat("h:mm a", Locale.ENGLISH)
                recentEvents.forEach { ev ->
                    val badgeColor = if (ev.isInstall) VenomColors.EmeraldAccent else VenomColors.CrimsonAccent
                    val badgeLabel = if (ev.isInstall) "INSTALLED" else "UNINSTALLED"
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 5.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = ev.appName,
                                style = MaterialTheme.typography.bodyMedium,
                                color = VenomColors.TextPrimary,
                                fontWeight = FontWeight.Medium
                            )
                            Text(
                                text = "${ev.packageName} • ${fmt.format(Date(ev.timestampMs))}",
                                style = MaterialTheme.typography.labelSmall,
                                color = VenomColors.TextMuted
                            )
                        }
                        Text(
                            text = badgeLabel,
                            style = MaterialTheme.typography.labelSmall,
                            color = badgeColor,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier
                                .background(badgeColor.copy(alpha = 0.14f), RoundedCornerShape(8.dp))
                                .padding(horizontal = 8.dp, vertical = 3.dp)
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun ThermalCoolingSectionScreen(
    uiState: VenomUiState,
    onBack: () -> Unit,
    onUpdateSettings: (String, (VenomSettings) -> VenomSettings) -> Unit,
    onRefreshSensor: () -> Unit,
    onCoolDownNow: () -> Unit,
    onTestThermalAlert: () -> Unit
) {
    val settings = uiState.settings
    val snap by ThermalCoolingEngine.snapshot.collectAsState()
    val history by ThermalCoolingEngine.actionHistory.collectAsState()

    LaunchedEffect(Unit) {
        onRefreshSensor()
    }

    val tempColor = when (snap.severity) {
        com.venomai.free.automation.ThermalSeverity.CRITICAL -> VenomColors.CrimsonAccent
        com.venomai.free.automation.ThermalSeverity.HOT -> VenomColors.CrimsonAccent
        com.venomai.free.automation.ThermalSeverity.WARM -> VenomColors.AmberAccent
        com.venomai.free.automation.ThermalSeverity.NORMAL -> VenomColors.EmeraldAccent
    }
    val updatedLabel = remember(snap.updatedAtMs) {
        if (snap.updatedAtMs > 0L) {
            SimpleDateFormat("HH:mm:ss", Locale.ENGLISH).format(Date(snap.updatedAtMs))
        } else {
            "Never"
        }
    }

    SectionScaffold(
        title = "Thermal & Cooling Guard",
        subtitle = "Real battery temp, Android thermal status & safe Venom throttling",
        onBack = onBack
    ) {
        GlassCard(
            modifier = Modifier.fillMaxWidth(),
            borderAccent = tempColor.copy(alpha = 0.65f)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Text(
                        text = "BATTERY TEMPERATURE (NOT CPU)",
                        style = MaterialTheme.typography.labelMedium,
                        color = VenomColors.TextMuted
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = if (snap.tempCelsius > 0f) String.format(Locale.ENGLISH, "%.1f°C", snap.tempCelsius) else "Unavailable",
                        style = MaterialTheme.typography.headlineMedium,
                        color = tempColor,
                        fontWeight = FontWeight.Bold
                    )
                }
                Column(horizontalAlignment = Alignment.End) {
                    Text(
                        text = snap.severity.label,
                        style = MaterialTheme.typography.labelMedium,
                        color = tempColor,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier
                            .background(tempColor.copy(alpha = 0.16f), RoundedCornerShape(10.dp))
                            .padding(horizontal = 10.dp, vertical = 4.dp)
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = if (snap.isCharging) "Charging" else "On Battery",
                        style = MaterialTheme.typography.labelSmall,
                        color = VenomColors.TextSecondary
                    )
                }
            }
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = "Android Thermal Status: ${snap.thermalStatusLabel}",
                style = MaterialTheme.typography.bodySmall,
                color = VenomColors.TextPrimary
            )
            Text(
                text = "Thermal Headroom (10s, API 30+): ${com.venomai.free.automation.ThermalGuardEvaluator.formatHeadroom(snap.thermalHeadroom)} • Updated: $updatedLabel",
                style = MaterialTheme.typography.labelSmall,
                color = VenomColors.TextSecondary
            )
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = "Last action: ${snap.lastActionSummary}",
                style = MaterialTheme.typography.bodySmall,
                color = VenomColors.TextSecondary
            )
            Spacer(modifier = Modifier.height(12.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Button(
                    onClick = onCoolDownNow,
                    modifier = Modifier.weight(1f),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = VenomColors.CyanAccent,
                        contentColor = Color.Black
                    ),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Text("Cool Down Now", fontWeight = FontWeight.SemiBold)
                }
                OutlinedButton(
                    onClick = onRefreshSensor,
                    border = BorderStroke(1.dp, VenomColors.TextMuted.copy(alpha = 0.4f)),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Text("Refresh", color = VenomColors.TextPrimary)
                }
            }
        }

        GlassCard(
            modifier = Modifier.fillMaxWidth(),
            borderAccent = VenomColors.AmberAccent.copy(alpha = 0.55f)
        ) {
            Text(
                text = "TEMPERATURE THRESHOLDS",
                style = MaterialTheme.typography.labelLarge,
                color = VenomColors.AmberAccent
            )
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = "Warning Alert: ${settings.thermalWarningCelsius}°C",
                style = MaterialTheme.typography.bodyMedium,
                color = VenomColors.TextPrimary,
                fontWeight = FontWeight.SemiBold
            )
            Slider(
                value = settings.thermalWarningCelsius.toFloat(),
                onValueChange = { v ->
                    val warn = v.roundToInt().coerceIn(37, 44)
                    val cool = settings.thermalAutoCoolCelsius.coerceAtLeast(warn + 1)
                    onUpdateSettings("Warning threshold set to ${warn}°C") {
                        it.copy(thermalWarningCelsius = warn, thermalAutoCoolCelsius = cool)
                    }
                },
                valueRange = 37f..44f,
                steps = 6,
                colors = SliderDefaults.colors(
                    thumbColor = VenomColors.AmberAccent,
                    activeTrackColor = VenomColors.AmberAccent
                )
            )
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = "Auto-Cool Trigger: ${settings.thermalAutoCoolCelsius}°C",
                style = MaterialTheme.typography.bodyMedium,
                color = VenomColors.TextPrimary,
                fontWeight = FontWeight.SemiBold
            )
            Slider(
                value = settings.thermalAutoCoolCelsius.toFloat(),
                onValueChange = { v ->
                    val cool = v.roundToInt().coerceIn(40, 47)
                    val warn = settings.thermalWarningCelsius.coerceAtMost(cool - 1)
                    onUpdateSettings("Auto-Cool threshold set to ${cool}°C") {
                        it.copy(thermalAutoCoolCelsius = cool, thermalWarningCelsius = warn)
                    }
                },
                valueRange = 40f..47f,
                steps = 6,
                colors = SliderDefaults.colors(
                    thumbColor = VenomColors.CrimsonAccent,
                    activeTrackColor = VenomColors.CrimsonAccent
                )
            )
        }

        GlassCard(
            modifier = Modifier.fillMaxWidth(),
            borderAccent = VenomColors.CyanAccent.copy(alpha = 0.50f)
        ) {
            Text(
                text = "AUTO-COOLING & ALERTS",
                style = MaterialTheme.typography.labelLarge,
                color = VenomColors.CyanAccent
            )
            Spacer(modifier = Modifier.height(6.dp))
            MonitorToggleRow(
                title = "Master Thermal Guard",
                subtitle = "Monitor phone temperature automatically with 10-minute alert cooldown",
                checked = settings.thermalGuardEnabled,
                onCheckedChange = { enabled ->
                    onUpdateSettings(if (enabled) "Thermal Guard ON" else "Thermal Guard OFF") {
                        it.copy(thermalGuardEnabled = enabled)
                    }
                }
            )
            MonitorToggleRow(
                title = "Pause Live Screen Vision",
                subtitle = "Temporarily pause continuous screen JPEG capture when hot (biggest heat reducer)",
                checked = settings.thermalPauseScreenVision,
                onCheckedChange = { enabled ->
                    onUpdateSettings(if (enabled) "Thermal Screen Vision pause ON" else "Thermal Screen Vision pause OFF") {
                        it.copy(thermalPauseScreenVision = enabled)
                    }
                }
            )
            MonitorToggleRow(
                title = "Stop Idle Linux Coding Engine",
                subtitle = "Stop background PRoot Linux engine when temperature crosses Auto-Cool threshold",
                checked = settings.thermalStopIdleLinuxEngine,
                onCheckedChange = { enabled ->
                    onUpdateSettings(if (enabled) "Thermal Linux Engine stop ON" else "Thermal Linux Engine stop OFF") {
                        it.copy(thermalStopIdleLinuxEngine = enabled)
                    }
                }
            )
            MonitorToggleRow(
                title = "Always Gemini Live Voice Alerts",
                subtitle = "Speak live °C warning & real cooling tips in Gemini Live voice (10-min cooldown)",
                checked = settings.thermalVoiceAlertsEnabled,
                onCheckedChange = { enabled ->
                    onUpdateSettings(if (enabled) "Thermal voice alerts ON" else "Thermal voice alerts OFF") {
                        it.copy(thermalVoiceAlertsEnabled = enabled)
                    }
                }
            )
            Spacer(modifier = Modifier.height(8.dp))
            OutlinedButton(
                onClick = onTestThermalAlert,
                modifier = Modifier.fillMaxWidth(),
                border = BorderStroke(1.dp, VenomColors.AmberAccent.copy(alpha = 0.65f)),
                shape = RoundedCornerShape(12.dp)
            ) {
                Text("Test Thermal Gemini Alert", color = VenomColors.AmberAccent)
            }
        }

        if (history.isNotEmpty()) {
            GlassCard(modifier = Modifier.fillMaxWidth()) {
                Text(
                    text = "RECENT COOLING ACTIONS",
                    style = MaterialTheme.typography.labelLarge,
                    color = VenomColors.TextPrimary
                )
                Spacer(modifier = Modifier.height(6.dp))
                val fmt = remember { SimpleDateFormat("HH:mm:ss", Locale.ENGLISH) }
                history.take(6).forEach { log ->
                    Text(
                        text = "${fmt.format(Date(log.timestampMs))} — ${log.summary}",
                        style = MaterialTheme.typography.labelSmall,
                        color = VenomColors.TextSecondary,
                        modifier = Modifier.padding(vertical = 2.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun MonitorToggleRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Column(
            modifier = Modifier
                .weight(1f)
                .padding(end = 12.dp)
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                color = VenomColors.TextPrimary
            )
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = VenomColors.TextSecondary
            )
        }
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            colors = SwitchDefaults.colors(
                checkedThumbColor = Color.Black,
                checkedTrackColor = VenomColors.CyanAccent,
                uncheckedThumbColor = VenomColors.TextSecondary,
                uncheckedTrackColor = VenomColors.MidnightSurface
            )
        )
    }
}

@Composable
fun ProductivitySectionScreen(
    uiState: VenomUiState,
    onBack: () -> Unit,
    onUpdateSettings: (String, (VenomSettings) -> VenomSettings) -> Unit,
    onStartPomodoro: () -> Unit,
    onStopPomodoro: () -> Unit,
    onSpeakMorningBriefing: () -> Unit,
    onCancelReminder: (String) -> Unit
) {
    val context = LocalContext.current
    val settings = uiState.settings
    val pomo by ProductivityToolsEngine.pomodoroState.collectAsState()
    val reminders by ProductivityToolsEngine.reminders.collectAsState()
    val savedDocs by ProductivityToolsEngine.savedDocs.collectAsState()
    var calPermTick by remember { mutableIntStateOf(0) }
    val calPermLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) { _ -> calPermTick++ }
    val hasCalendarRead = remember(calPermTick) {
        ContextCompat.checkSelfPermission(context, Manifest.permission.READ_CALENDAR) == PackageManager.PERMISSION_GRANTED
    }
    val hasCalendarWrite = remember(calPermTick) {
        ContextCompat.checkSelfPermission(context, Manifest.permission.WRITE_CALENDAR) == PackageManager.PERMISSION_GRANTED
    }
    val calendarReady = hasCalendarRead && hasCalendarWrite

    SectionScaffold(
        title = "Productivity & Daily Briefing",
        subtitle = "Pomodoro coach, morning briefing, reminders & docs",
        onBack = onBack
    ) {
        GlassCard(
            modifier = Modifier.fillMaxWidth(),
            borderAccent = VenomColors.CyanAccent.copy(alpha = 0.60f)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Text(
                        text = "FOCUS POMODORO COACH",
                        style = MaterialTheme.typography.labelLarge,
                        color = VenomColors.CyanAccent
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = ProductivityToolsEngine.formatCountdown(pomo.remainingSeconds),
                        style = MaterialTheme.typography.headlineMedium,
                        color = VenomColors.TextPrimary,
                        fontWeight = FontWeight.Bold
                    )
                }
                Column(horizontalAlignment = Alignment.End) {
                    Text(
                        text = pomo.phase,
                        style = MaterialTheme.typography.labelMedium,
                        color = if (pomo.isRunning) VenomColors.EmeraldAccent else VenomColors.TextSecondary,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier
                            .background(VenomColors.MidnightSurface, RoundedCornerShape(8.dp))
                            .padding(horizontal = 10.dp, vertical = 4.dp)
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = "Sessions: ${pomo.completedSessions}",
                        style = MaterialTheme.typography.labelSmall,
                        color = VenomColors.TextMuted
                    )
                }
            }
            Spacer(modifier = Modifier.height(10.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Button(
                    onClick = onStartPomodoro,
                    modifier = Modifier.weight(1f),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = VenomColors.EmeraldAccent,
                        contentColor = Color.Black
                    ),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Text(if (pomo.isRunning) "Restart ${settings.pomodoroFocusMinutes}m" else "Start ${settings.pomodoroFocusMinutes}m Focus", fontWeight = FontWeight.SemiBold)
                }
                OutlinedButton(
                    onClick = onStopPomodoro,
                    border = BorderStroke(1.dp, VenomColors.CrimsonAccent.copy(alpha = 0.6f)),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Text("Stop", color = VenomColors.CrimsonAccent)
                }
            }
            Spacer(modifier = Modifier.height(10.dp))
            Text(
                text = "Focus Duration: ${settings.pomodoroFocusMinutes} min",
                style = MaterialTheme.typography.bodyMedium,
                color = VenomColors.TextPrimary
            )
            Slider(
                value = settings.pomodoroFocusMinutes.toFloat(),
                onValueChange = { v ->
                    val mins = v.roundToInt().coerceIn(10, 60)
                    onUpdateSettings("Focus duration: ${mins}m") { it.copy(pomodoroFocusMinutes = mins) }
                },
                valueRange = 10f..60f,
                steps = 9,
                colors = SliderDefaults.colors(thumbColor = VenomColors.CyanAccent, activeTrackColor = VenomColors.CyanAccent)
            )
            Text(
                text = "Break Duration: ${settings.pomodoroBreakMinutes} min",
                style = MaterialTheme.typography.bodyMedium,
                color = VenomColors.TextPrimary
            )
            Slider(
                value = settings.pomodoroBreakMinutes.toFloat(),
                onValueChange = { v ->
                    val mins = v.roundToInt().coerceIn(3, 15)
                    onUpdateSettings("Break duration: ${mins}m") { it.copy(pomodoroBreakMinutes = mins) }
                },
                valueRange = 3f..15f,
                steps = 11,
                colors = SliderDefaults.colors(thumbColor = VenomColors.EmeraldAccent, activeTrackColor = VenomColors.EmeraldAccent)
            )
        }

        GlassCard(
            modifier = Modifier.fillMaxWidth(),
            borderAccent = if (calendarReady) VenomColors.EmeraldAccent.copy(alpha = 0.55f) else VenomColors.AmberAccent.copy(alpha = 0.65f)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "ANDROID CALENDAR INTEGRATION",
                        style = MaterialTheme.typography.labelLarge,
                        color = if (calendarReady) VenomColors.EmeraldAccent else VenomColors.AmberAccent
                    )
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = if (calendarReady) "Read & Write Calendar access active for agenda & event creation." else "Grant Calendar access so Venom can read your agenda & create events.",
                        style = MaterialTheme.typography.bodySmall,
                        color = VenomColors.TextSecondary
                    )
                }
                if (calendarReady) {
                    Text(
                        text = "ACTIVE",
                        style = MaterialTheme.typography.labelMedium,
                        color = VenomColors.EmeraldAccent,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier
                            .background(VenomColors.MidnightSurface, RoundedCornerShape(8.dp))
                            .padding(horizontal = 10.dp, vertical = 4.dp)
                    )
                } else {
                    Button(
                        onClick = {
                            calPermLauncher.launch(
                                arrayOf(Manifest.permission.READ_CALENDAR, Manifest.permission.WRITE_CALENDAR)
                            )
                        },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = VenomColors.AmberAccent,
                            contentColor = Color.Black
                        ),
                        shape = RoundedCornerShape(10.dp)
                    ) {
                        Text("Grant", fontWeight = FontWeight.SemiBold)
                    }
                }
            }
        }

        GlassCard(
            modifier = Modifier.fillMaxWidth(),
            borderAccent = VenomColors.AmberAccent.copy(alpha = 0.55f)
        ) {
            Text(
                text = "MORNING DAILY BRIEFING",
                style = MaterialTheme.typography.labelLarge,
                color = VenomColors.AmberAccent
            )
            Spacer(modifier = Modifier.height(6.dp))
            MonitorToggleRow(
                title = "Include Calendar Agenda",
                subtitle = "Read today's Android Calendar events in briefing",
                checked = settings.briefingIncludeCalendar,
                onCheckedChange = { on ->
                    onUpdateSettings("Briefing Calendar ${if (on) "ON" else "OFF"}") { it.copy(briefingIncludeCalendar = on) }
                }
            )
            MonitorToggleRow(
                title = "Include Battery & Thermal °C",
                subtitle = "Include live battery level & phone temperature",
                checked = settings.briefingIncludeBatteryThermal,
                onCheckedChange = { on ->
                    onUpdateSettings("Briefing Battery/Temp ${if (on) "ON" else "OFF"}") { it.copy(briefingIncludeBatteryThermal = on) }
                }
            )
            MonitorToggleRow(
                title = "Include Network Status",
                subtitle = "Include Wi-Fi / 5G speed & status in briefing",
                checked = settings.briefingIncludeNetwork,
                onCheckedChange = { on ->
                    onUpdateSettings("Briefing Network ${if (on) "ON" else "OFF"}") { it.copy(briefingIncludeNetwork = on) }
                }
            )
            MonitorToggleRow(
                title = "Always Gemini Live Voice",
                subtitle = "Speak Pomodoro transitions & voice reminders in Gemini Live voice even when idle",
                checked = settings.productivityAlwaysGeminiVoice,
                onCheckedChange = { on ->
                    onUpdateSettings("Productivity Gemini Voice ${if (on) "Always ON" else "Active Live Only"}") {
                        it.copy(productivityAlwaysGeminiVoice = on)
                    }
                }
            )
            Spacer(modifier = Modifier.height(8.dp))
            Button(
                onClick = onSpeakMorningBriefing,
                modifier = Modifier.fillMaxWidth(),
                colors = ButtonDefaults.buttonColors(
                    containerColor = VenomColors.AmberAccent,
                    contentColor = Color.Black
                ),
                shape = RoundedCornerShape(12.dp)
            ) {
                Text("Speak Morning Briefing Now", fontWeight = FontWeight.SemiBold)
            }
        }

        GlassCard(
            modifier = Modifier.fillMaxWidth(),
            borderAccent = VenomColors.VioletAccent.copy(alpha = 0.50f)
        ) {
            Text(
                text = "SCHEDULED VOICE REMINDERS (${reminders.size})",
                style = MaterialTheme.typography.labelLarge,
                color = VenomColors.VioletAccent
            )
            Spacer(modifier = Modifier.height(6.dp))
            if (reminders.isEmpty()) {
                Text(
                    text = "No active voice reminders. Try saying: 'Remind me to drink water in 5 minutes'.",
                    style = MaterialTheme.typography.bodySmall,
                    color = VenomColors.TextMuted
                )
            } else {
                val fmt = SimpleDateFormat("h:mm:ss a", Locale.ENGLISH)
                reminders.forEach { rem ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 4.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(rem.message, style = MaterialTheme.typography.bodyMedium, color = VenomColors.TextPrimary)
                            Text("Due: ${fmt.format(Date(rem.triggerAtMs))}", style = MaterialTheme.typography.labelSmall, color = VenomColors.TextMuted)
                        }
                        OutlinedButton(onClick = { onCancelReminder(rem.id) }, shape = RoundedCornerShape(10.dp)) {
                            Text("Cancel", style = MaterialTheme.typography.labelSmall, color = VenomColors.CrimsonAccent)
                        }
                    }
                }
            }
            Spacer(modifier = Modifier.height(10.dp))
            Text(
                text = "RECENT SAVED SUMMARY DOCS (${savedDocs.size})",
                style = MaterialTheme.typography.labelLarge,
                color = VenomColors.CyanAccent
            )
            Spacer(modifier = Modifier.height(4.dp))
            if (savedDocs.isEmpty()) {
                Text(
                    text = "No summary docs saved yet. Try saying: 'Save a summary document of this chat'.",
                    style = MaterialTheme.typography.bodySmall,
                    color = VenomColors.TextMuted
                )
            } else {
                savedDocs.forEach { doc ->
                    Text(
                        text = "• ${doc.title}\n  ${doc.filePath}",
                        style = MaterialTheme.typography.labelSmall,
                        color = VenomColors.TextSecondary,
                        modifier = Modifier.padding(vertical = 3.dp)
                    )
                }
            }
        }
    }
}


@Composable
fun ScreenVisionControlSectionScreen(
    uiState: VenomUiState,
    onBack: () -> Unit,
    onUpdateSettings: (String, (VenomSettings) -> VenomSettings) -> Unit,
    onToggleLiveScreenVision: () -> Unit,
    onOpenGlowStudio: () -> Unit
) {
    val context = LocalContext.current
    val settings = uiState.settings
    val isLive = uiState.connectionState != LiveConnectionState.IDLE &&
        uiState.connectionState != LiveConnectionState.ERROR
    val hasOverlayPerm = remember(uiState.isScreenVisionActive, uiState.connectionState) {
        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.M) {
            android.provider.Settings.canDrawOverlays(context)
        } else true
    }
    val hasAcc = remember(uiState.isScreenVisionActive, uiState.connectionState) {
        com.venomai.free.data.tools.VenomAccessibilityService.isRunning()
    }
    val statusText = when {
        !isLive -> if (settings.screenVisionAutoStartOnLaunch) "Standby (Auto-ON when Venom starts)" else "Standby (Starts OFF until toggled)"
        uiState.isScreenVisionActive && !uiState.screenVisionPausedSensitiveApp.isNullOrBlank() ->
            "Paused for Privacy (${uiState.screenVisionPausedSensitiveApp})"
        uiState.isScreenVisionActive ->
            if (settings.screenVisionNeonGlowSync && hasOverlayPerm) "ACTIVE — Screen Vision + 4-Side Neon Glow ON"
            else "ACTIVE — Screen Vision ON"
        else -> "OFF — Capture & 4-Side Neon Glow 100% Stopped"
    }
    val statusAccent = when {
        uiState.isScreenVisionActive && !uiState.screenVisionPausedSensitiveApp.isNullOrBlank() -> VenomColors.AmberAccent
        uiState.isScreenVisionActive -> VenomColors.EmeraldAccent
        else -> VenomColors.CyanAccent
    }

    SectionScaffold(
        title = "Screen Vision Control",
        subtitle = "Privacy toggle, Banking/UPI auto-pause & 4-side neon glow sync",
        onBack = onBack
    ) {
        GlassCard(modifier = Modifier.fillMaxWidth(), borderAccent = statusAccent.copy(alpha = 0.55f)) {
            Text(
                text = "LIVE STATUS",
                style = MaterialTheme.typography.labelLarge,
                color = statusAccent
            )
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = statusText,
                style = MaterialTheme.typography.bodyMedium,
                color = VenomColors.TextPrimary,
                fontWeight = FontWeight.SemiBold
            )
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = "Overlay Permission: ${if (hasOverlayPerm) "Granted" else "Missing (needed for 4-side neon glow)"}  |  Accessibility: ${if (hasAcc) "Active" else "Off"}",
                style = MaterialTheme.typography.labelSmall,
                color = VenomColors.TextSecondary
            )

            if (!hasOverlayPerm) {
                Spacer(modifier = Modifier.height(10.dp))
                OutlinedButton(
                    onClick = {
                        runCatching {
                            val intent = android.content.Intent(
                                android.provider.Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                                android.net.Uri.parse("package:${context.packageName}")
                            ).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
                            context.startActivity(intent)
                        }
                    },
                    modifier = Modifier.fillMaxWidth(),
                    border = BorderStroke(1.dp, VenomColors.AmberAccent),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Text("Grant 'Display Over Other Apps' for 4-Side Glow", color = VenomColors.AmberAccent, fontWeight = FontWeight.SemiBold)
                }
            }

            if (isLive) {
                Spacer(modifier = Modifier.height(10.dp))
                Button(
                    onClick = onToggleLiveScreenVision,
                    modifier = Modifier.fillMaxWidth(),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = if (uiState.isScreenVisionActive) VenomColors.CrimsonAccent else VenomColors.EmeraldAccent
                    ),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Text(
                        text = if (uiState.isScreenVisionActive) "Turn Screen Vision & Glow OFF" else "Turn Screen Vision & Glow ON",
                        color = Color.White,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }

        GlassCard(modifier = Modifier.fillMaxWidth()) {
            Text(
                text = "PRIVACY & SYNC CONTROLS",
                style = MaterialTheme.typography.labelLarge,
                color = VenomColors.CyanAccent
            )
            Spacer(modifier = Modifier.height(8.dp))

            MonitorToggleRow(
                title = "Auto-Start on Venom Launch",
                subtitle = "Automatically enable Screen Vision & 4-side glow when live voice starts.",
                checked = settings.screenVisionAutoStartOnLaunch,
                onCheckedChange = { enabled ->
                    onUpdateSettings(
                        if (enabled) "Screen Vision Auto-Start ON" else "Screen Vision Auto-Start OFF"
                    ) { it.copy(screenVisionAutoStartOnLaunch = enabled) }
                }
            )
            Spacer(modifier = Modifier.height(10.dp))

            MonitorToggleRow(
                title = "Banking / UPI / Password Auto-Pause",
                subtitle = "Instantly pauses capture & hides glow on GPay, PhonePe, Paytm, Bank & Vault apps.",
                checked = settings.screenVisionSensitiveAppAutoPause,
                onCheckedChange = { enabled ->
                    onUpdateSettings(
                        if (enabled) "Sensitive App Auto-Pause ON" else "Sensitive App Auto-Pause OFF"
                    ) { it.copy(screenVisionSensitiveAppAutoPause = enabled) }
                }
            )
            Spacer(modifier = Modifier.height(10.dp))

            MonitorToggleRow(
                title = "4-Side Neon Glow Strict Sync",
                subtitle = "Shows 4-side neon border whenever Screen Vision is ON; hides 100% when OFF or paused.",
                checked = settings.screenVisionNeonGlowSync,
                onCheckedChange = { enabled ->
                    onUpdateSettings(
                        if (enabled) "4-Side Neon Glow Sync ON" else "4-Side Neon Glow Sync OFF"
                    ) { it.copy(screenVisionNeonGlowSync = enabled) }
                }
            )
        }

        GlassCard(modifier = Modifier.fillMaxWidth()) {
            Text(
                text = "GLOW STYLE & COLORS",
                style = MaterialTheme.typography.labelLarge,
                color = VenomColors.EmeraldAccent
            )
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = "Customize 20 FREE 4-side neon animations, thickness, speed, direction, and custom multi-color gradients.",
                style = MaterialTheme.typography.bodySmall,
                color = VenomColors.TextSecondary
            )
            Spacer(modifier = Modifier.height(10.dp))
            OutlinedButton(
                onClick = onOpenGlowStudio,
                modifier = Modifier.fillMaxWidth(),
                border = BorderStroke(1.dp, VenomColors.EmeraldAccent),
                shape = RoundedCornerShape(12.dp)
            ) {
                Text("Open Screen Vision Glow Studio", color = VenomColors.EmeraldAccent, fontWeight = FontWeight.Bold)
            }
        }
    }
}
