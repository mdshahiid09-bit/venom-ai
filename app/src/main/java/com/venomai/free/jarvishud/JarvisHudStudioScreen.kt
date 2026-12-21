package com.venomai.free.jarvishud

import android.content.Intent
import android.net.Uri
import android.provider.Settings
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
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.venomai.free.R
import com.venomai.free.data.tools.VenomNotificationListenerService
import com.venomai.free.ui.components.GlassCard
import com.venomai.free.ui.screens.SectionScaffold
import com.venomai.free.ui.theme.VenomColors

/**
 * Dedicated Premium Studio inside Venom Lab for the Iron Man JARVIS Holographic HUD.
 * Includes:
 * - Master ON/OFF toggle control
 * - Real live 2x3 Holographic Component Grid (Reference Image 2 — 100% live data)
 * - 1-tap Full-Screen Holographic HUD launch (Reference Image 1)
 * - Theme, display mode, opacity, scale, auto-fade, FX, and per-module toggles
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun JarvisHudStudioScreen(
    isPaidPlan: Boolean,
    onShowMessage: (String) -> Unit,
    onOpenUpgrade: () -> Unit,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    LaunchedEffect(Unit) {
        JarvisHudRepository.init(context)
        JarvisHudOverlayController.setPaidPlan(isPaidPlan)
        JarvisHudOverlayController.refreshLiveData(context, includeLocationAndWeather = true)
    }

    val config by JarvisHudRepository.configFlow.collectAsState()
    val webIntel by JarvisHudRepository.webIntelFlow.collectAsState()
    val weather by JarvisHudRepository.weatherFlow.collectAsState()
    val location by JarvisHudRepository.locationFlow.collectAsState()
    val telemetry by JarvisHudRepository.telemetryFlow.collectAsState()
    val comm by JarvisHudRepository.commFlow.collectAsState()
    val missionSteps by JarvisHudRepository.missionStepsFlow.collectAsState()
    val phase by JarvisHudRepository.assistantPhaseFlow.collectAsState()
    val theme = config.resolvedTheme(isPaidPlan)
    val primary = Color(theme.primaryHex)
    val secondary = Color(theme.secondaryHex)
    val accent = Color(theme.accentHex)

    val canOverlay = JarvisHudOverlayController.canDrawOverlay(context)
    val hasLocation = JarvisHudLiveDataEngine.hasLocationPermission(context)
    val hasNotifAccess = VenomNotificationListenerService.isNotificationAccessEnabled(context)

    var selectedTab by remember { mutableIntStateOf(0) } // 0 = Live 2x3 Grid, 1 = Controls

    SectionScaffold(
        title = "JARVIS HUD Studio",
        subtitle = "Holographic 3D floating overlay & live component grid",
        onBack = onBack
    ) {
        // Hero Master ON/OFF Control Card
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .jarvisGlassFrame(
                    primary = primary,
                    secondary = secondary,
                    accent = accent,
                    glassColor = Color(theme.glassHex),
                    glassOpacity = 0.90f,
                    cutCornerDp = 16.dp,
                    drawBrackets = true
                )
                .padding(14.dp)
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    ArcReactorVEmblemCore(
                        size = 54.dp,
                        primary = primary,
                        secondary = secondary,
                        accent = accent,
                        rotationAngleDeg = if (config.hudEnabled) 32f else 0f,
                        pulse = 0.6f,
                        showAzimuthDials = false,
                        showParticles = false
                    )
                    Spacer(modifier = Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Holographic HUD Engine",
                            color = Color(0xFFF4F9FF),
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.ExtraBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = when {
                                !config.hudEnabled -> "OFF — floating projections disabled"
                                !canOverlay -> "Permission needed: Draw Over Other Apps"
                                else -> "ONLINE — ${config.displayMode.label} • ${theme.label}"
                            },
                            color = if (config.hudEnabled && canOverlay) accent else Color(0xFFFFB300),
                            fontSize = 11.sp,
                            fontFamily = FontFamily.Monospace,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    Switch(
                        checked = config.hudEnabled,
                        onCheckedChange = { enabled ->
                            JarvisHudRepository.setEnabled(enabled)
                            onShowMessage(if (enabled) "JARVIS Holographic HUD enabled." else "JARVIS Holographic HUD turned off.")
                        },
                        colors = SwitchDefaults.colors(
                            checkedThumbColor = Color(0xFF030610),
                            checkedTrackColor = primary
                        )
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Button(
                        onClick = {
                            if (!canOverlay) {
                                runCatching {
                                    context.startActivity(
                                        Intent(
                                            Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                                            Uri.parse("package:${context.packageName}")
                                        ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                    )
                                }
                                onShowMessage("Enable 'Display over other apps' to project the HUD.")
                            } else {
                                JarvisHudRepository.setEnabled(true)
                                JarvisHudOverlayController.launchFullScreenHud(context)
                            }
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = primary, contentColor = Color(0xFF030610)),
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(painterResource(R.drawable.ic_layers), null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(
                            text = if (canOverlay) "Launch Full HUD" else "Allow Overlay",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.ExtraBold,
                            maxLines = 1
                        )
                    }
                    OutlinedButton(
                        onClick = {
                            JarvisHudOverlayController.dismiss("studio_hide")
                            JarvisHudOverlayController.refreshLiveData(context, includeLocationAndWeather = true)
                            onShowMessage("Live telemetry refreshed.")
                        },
                        shape = RoundedCornerShape(10.dp)
                    ) {
                        Icon(painterResource(R.drawable.ic_refresh), null, tint = accent, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Refresh", color = Color(0xFFF4F9FF), fontSize = 12.sp, maxLines = 1)
                    }
                }
            }
        }

        // Clean Segmented Switcher: Live 2x3 Grid (Ref Image 2) | Controls
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(12.dp))
                .background(VenomColors.GlassFill)
                .border(1.dp, primary.copy(alpha = 0.28f), RoundedCornerShape(12.dp))
                .padding(4.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            listOf("Live 2×3 Grid", "HUD Controls").forEachIndexed { idx, label ->
                val active = selectedTab == idx
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(9.dp))
                        .background(
                            if (active) Brush.horizontalGradient(listOf(primary.copy(alpha = 0.28f), secondary.copy(alpha = 0.30f)))
                            else Brush.horizontalGradient(listOf(Color.Transparent, Color.Transparent))
                        )
                        .border(
                            width = if (active) 1.dp else 0.dp,
                            color = if (active) primary.copy(alpha = 0.7f) else Color.Transparent,
                            shape = RoundedCornerShape(9.dp)
                        )
                        .clickable { selectedTab = idx }
                        .padding(vertical = 9.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = label,
                        color = if (active) VenomColors.TextPrimary else VenomColors.TextSecondary,
                        fontSize = 12.sp,
                        fontWeight = if (active) FontWeight.ExtraBold else FontWeight.SemiBold,
                        maxLines = 1
                    )
                }
            }
        }

        if (selectedTab == 0) {
            // Embedded 100% REAL 2x3 Holographic Component Grid (Reference Image 2)
            JarvisComponentGridContent(
                theme = theme,
                glassOpacity = config.glassOpacity,
                webIntel = webIntel,
                weather = weather,
                location = location,
                telemetry = telemetry,
                comm = comm,
                missionSteps = missionSteps,
                voiceLevelProvider = {
                    val live = JarvisHudOverlayController.getCurrentVoiceLevel()
                    if (phase != JarvisAssistantPhase.IDLE) live else {
                        val t = (System.currentTimeMillis() % 2400L) / 2400.0
                        (0.20f + 0.14f * kotlin.math.abs(kotlin.math.sin(t * Math.PI * 2.0)).toFloat())
                    }
                },
                onOpenUrl = { url ->
                    runCatching {
                        context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                    }
                }
            )

            // Honest System Sensor Access Status
            GlassCard(modifier = Modifier.fillMaxWidth()) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "Live Data Connections",
                        style = MaterialTheme.typography.titleSmall,
                        color = VenomColors.TextPrimary,
                        fontWeight = FontWeight.Bold
                    )
                    SensorStatusRow("Draw Over Other Apps", canOverlay) {
                        runCatching {
                            context.startActivity(
                                Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:${context.packageName}"))
                                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                            )
                        }
                    }
                    SensorStatusRow("GPS Location & Live Weather", hasLocation) {
                        onShowMessage("Grant Location in Permission Manager to unlock live GPS & weather.")
                    }
                    SensorStatusRow("Notification Access (Comm HUD)", hasNotifAccess) {
                        runCatching {
                            context.startActivity(
                                Intent("android.settings.ACTION_NOTIFICATION_LISTENER_SETTINGS")
                                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                            )
                        }
                    }
                }
            }
        } else {
            // Display Mode Selector
            GlassCard(modifier = Modifier.fillMaxWidth()) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Display Mode", style = MaterialTheme.typography.titleSmall, color = VenomColors.TextPrimary, fontWeight = FontWeight.Bold)
                    JarvisHudDisplayMode.entries.forEach { mode ->
                        val selected = config.displayMode == mode
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .background(if (selected) primary.copy(alpha = 0.14f) else Color.Transparent)
                                .border(1.dp, if (selected) primary else VenomColors.TextSecondary.copy(alpha = 0.22f), RoundedCornerShape(10.dp))
                                .clickable { JarvisHudRepository.updateConfig { it.copy(displayMode = mode) } }
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(mode.label, color = VenomColors.TextPrimary, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                                Text(mode.subtitle, color = VenomColors.TextSecondary, fontSize = 11.sp)
                            }
                            if (selected) {
                                Icon(painterResource(R.drawable.ic_check), null, tint = primary, modifier = Modifier.size(18.dp))
                            }
                        }
                    }
                }
            }

            // Holographic Lighting Theme Selector
            GlassCard(modifier = Modifier.fillMaxWidth()) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Lighting Palette", style = MaterialTheme.typography.titleSmall, color = VenomColors.TextPrimary, fontWeight = FontWeight.Bold)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        JarvisHudThemePreset.entries.forEach { preset ->
                            val locked = preset.isPaid && !isPaidPlan
                            val selected = theme.id == preset.id
                            Row(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(999.dp))
                                    .background(if (selected) Color(preset.primaryHex).copy(alpha = 0.20f) else VenomColors.GlassFill)
                                    .border(1.dp, if (selected) Color(preset.primaryHex) else VenomColors.TextSecondary.copy(alpha = 0.25f), RoundedCornerShape(999.dp))
                                    .clickable {
                                        if (locked) {
                                            onShowMessage("${preset.label} requires an active PRO or MAX plan.")
                                            onOpenUpgrade()
                                        } else {
                                            JarvisHudRepository.updateConfig { it.copy(themeId = preset.id) }
                                        }
                                    }
                                    .padding(horizontal = 12.dp, vertical = 7.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Box(Modifier.size(10.dp).clip(CircleShape).background(Brush.linearGradient(listOf(Color(preset.primaryHex), Color(preset.secondaryHex)))))
                                Spacer(Modifier.width(6.dp))
                                Text(
                                    text = if (locked) "${preset.label} (PRO)" else preset.label,
                                    color = VenomColors.TextPrimary,
                                    fontSize = 11.sp,
                                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                    maxLines = 1
                                )
                            }
                        }
                    }
                }
            }

            // Auto-Display Content Modules (Voice-driven)
            GlassCard(modifier = Modifier.fillMaxWidth()) {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("Auto-Display Voice Content", style = MaterialTheme.typography.titleSmall, color = VenomColors.TextPrimary, fontWeight = FontWeight.Bold)
                    HudToggleRow("Show Over Other Apps", "Project HUD when Venom runs in background", config.showOverOtherApps) { v ->
                        JarvisHudRepository.updateConfig { it.copy(showOverOtherApps = v) }
                    }
                    HudToggleRow("AI Voice Responses", "Auto-display live assistant replies", config.showAiResponses) { v ->
                        JarvisHudRepository.updateConfig { it.copy(showAiResponses = v) }
                    }
                    HudToggleRow("Web Search Intel", "Grounded search results & source links", config.showWebSearchCards) { v ->
                        JarvisHudRepository.updateConfig { it.copy(showWebSearchCards = v) }
                    }
                    HudToggleRow("Weather Live HUD", "Real GPS temperature & 4-hour forecast", config.showWeatherCards) { v ->
                        JarvisHudRepository.updateConfig { it.copy(showWeatherCards = v) }
                    }
                    HudToggleRow("Location Radar Globe", "3D rotating Earth & exact GPS coordinates", config.showLocationCards) { v ->
                        JarvisHudRepository.updateConfig { it.copy(showLocationCards = v) }
                    }
                    HudToggleRow("System Telemetry Gauges", "Real battery, temp, RAM & ping gauges", config.showSystemCards) { v ->
                        JarvisHudRepository.updateConfig { it.copy(showSystemCards = v) }
                    }
                    HudToggleRow("Communication HUD", "Safe incoming notification preview", config.showCommCards) { v ->
                        JarvisHudRepository.updateConfig { it.copy(showCommCards = v) }
                    }
                    HudToggleRow("Mission Execution Steps", "Live DONE / ACTIVE step tracker", config.showMissionCards) { v ->
                        JarvisHudRepository.updateConfig { it.copy(showMissionCards = v) }
                    }
                }
            }

            // Optical Glass & 3D FX Fine-Tuning
            GlassCard(modifier = Modifier.fillMaxWidth()) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Optical Glass & 3D Effects", style = MaterialTheme.typography.titleSmall, color = VenomColors.TextPrimary, fontWeight = FontWeight.Bold)
                    Text("Glass Opacity: ${(config.glassOpacity * 100).toInt()}%", color = VenomColors.TextSecondary, fontSize = 11.5.sp)
                    Slider(
                        value = config.glassOpacity,
                        onValueChange = { v -> JarvisHudRepository.updateConfig { it.copy(glassOpacity = v) } },
                        valueRange = 0.55f..0.95f,
                        colors = SliderDefaults.colors(thumbColor = primary, activeTrackColor = primary)
                    )
                    Text("HUD Scale: ${(config.cardScale * 100).toInt()}%", color = VenomColors.TextSecondary, fontSize = 11.5.sp)
                    Slider(
                        value = config.cardScale,
                        onValueChange = { v -> JarvisHudRepository.updateConfig { it.copy(cardScale = v) } },
                        valueRange = 0.85f..1.15f,
                        colors = SliderDefaults.colors(thumbColor = secondary, activeTrackColor = secondary)
                    )
                    Text(
                        text = if (config.autoFadeSeconds <= 0) "Auto-Fade: Stay Open (Manual Close)" else "Auto-Fade Delay: ${config.autoFadeSeconds}s",
                        color = VenomColors.TextSecondary,
                        fontSize = 11.5.sp
                    )
                    Slider(
                        value = config.autoFadeSeconds.toFloat(),
                        onValueChange = { v -> JarvisHudRepository.updateConfig { it.copy(autoFadeSeconds = if (v < 3.5f) 0 else v.toInt()) } },
                        valueRange = 0f..20f,
                        colors = SliderDefaults.colors(thumbColor = accent, activeTrackColor = accent)
                    )
                    HudToggleRow("3D Arc Reactor FX", "Multi-ring V emblem & rotating ticks", config.arcReactorFxEnabled) { v ->
                        JarvisHudRepository.updateConfig { it.copy(arcReactorFxEnabled = v) }
                    }
                    HudToggleRow("Floating Micro-Particles", "Sine-wave cyan/violet ambient emitters", config.particlesEnabled) { v ->
                        JarvisHudRepository.updateConfig { it.copy(particlesEnabled = v) }
                    }
                    HudToggleRow("Scanline & L-Brackets", "Chamfered HUD brackets & sweep sheen", config.scanlineAndBracketsEnabled) { v ->
                        JarvisHudRepository.updateConfig { it.copy(scanlineAndBracketsEnabled = v) }
                    }
                    HudToggleRow("Voice-Synced Glow", "React border & rings to live audio level", config.voiceSyncedGlowEnabled) { v ->
                        JarvisHudRepository.updateConfig { it.copy(voiceSyncedGlowEnabled = v) }
                    }
                    HudToggleRow("Pause on Thermal Warning", "Auto-hide HUD if device gets too warm", config.pauseOnThermalWarning) { v ->
                        JarvisHudRepository.updateConfig { it.copy(pauseOnThermalWarning = v) }
                    }
                }
            }

            OutlinedButton(
                onClick = {
                    JarvisHudRepository.resetDefaults()
                    onShowMessage("JARVIS HUD settings reset to defaults.")
                },
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Text("Reset HUD Defaults", color = VenomColors.TextPrimary, fontWeight = FontWeight.Bold)
            }
        }
    }
}

@Composable
private fun HudToggleRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(title, color = VenomColors.TextPrimary, fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(subtitle, color = VenomColors.TextSecondary, fontSize = 10.5.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Spacer(Modifier.width(8.dp))
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}

@Composable
private fun SensorStatusRow(
    label: String,
    granted: Boolean,
    onTap: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(8.dp))
            .clickable { onTap() }
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(8.dp)
                .clip(CircleShape)
                .background(if (granted) Color(0xFF10F5A0) else Color(0xFFFFB300))
        )
        Spacer(Modifier.width(8.dp))
        Text(
            text = label,
            color = VenomColors.TextPrimary,
            fontSize = 12.sp,
            modifier = Modifier.weight(1f),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Text(
            text = if (granted) "GRANTED" else "ENABLE",
            color = if (granted) Color(0xFF10F5A0) else Color(0xFFFFB300),
            fontSize = 10.sp,
            fontWeight = FontWeight.ExtraBold,
            fontFamily = FontFamily.Monospace
        )
    }
}
