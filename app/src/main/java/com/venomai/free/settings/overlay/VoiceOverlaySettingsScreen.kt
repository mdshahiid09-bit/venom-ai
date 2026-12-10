package com.venomai.free.settings.overlay

import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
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
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.venomai.free.data.model.PlanTier
import com.venomai.free.data.model.VenomUiState
import com.venomai.free.data.wakeword.VenomOverlayController
import com.venomai.free.overlay.data.OverlaySettingsRepository
import com.venomai.free.overlay.data.OverlaySheetHeight
import com.venomai.free.overlay.data.OverlayStyle
import com.venomai.free.overlay.data.OverlayStyleRegistry
import com.venomai.free.overlay.data.OverlayWaveformType
import com.venomai.free.overlay.ui.styles.rememberOverlayAnimPhase
import com.venomai.free.ui.components.GlassCard
import com.venomai.free.ui.screens.SectionScaffold
import com.venomai.free.ui.theme.VenomColors
import kotlin.math.sin

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun VoiceOverlaySettingsScreen(
    uiState: VenomUiState,
    onBack: () -> Unit,
    onOpenUpgrade: () -> Unit
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    OverlaySettingsRepository.init(context)

    val settings by OverlaySettingsRepository.settingsFlow.collectAsState()
    val isPaidPlan = uiState.currentEntitlements().effectivePlan != PlanTier.FREE
    var refreshTick by remember { mutableIntStateOf(0) }
    var selectedForPreview by remember(settings.activeStyleId) { mutableStateOf(settings.activeStyleId) }
    var upgradePromptStyle by remember { mutableStateOf<OverlayStyle?>(null) }
    var newHintText by remember { mutableStateOf("") }

    DisposableEffect(lifecycleOwner) {
        val obs = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) refreshTick++
        }
        lifecycleOwner.lifecycle.addObserver(obs)
        onDispose { lifecycleOwner.lifecycle.removeObserver(obs) }
    }

    val canDrawOverlay = remember(refreshTick) {
        VenomOverlayController.canShowOverlay(context)
    }

    val activeStyle = OverlayStyleRegistry.getOrDefault(settings.activeStyleId)
    val activeConfig = settings.configFor(activeStyle.id, activeStyle.defaultConfig)

    SectionScaffold(
        title = "Voice Overlay",
        subtitle = "Wake-word bottom sheet styles, animations & controls",
        onBack = onBack
    ) {
        // 1. Overlay Permission Row
        GlassCard(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Display Over Other Apps",
                        color = VenomColors.TextPrimary,
                        fontWeight = FontWeight.Bold,
                        fontSize = 15.sp
                    )
                    Text(
                        text = if (canDrawOverlay) {
                            "Granted — overlay opens over any app on 'Hey Venom'"
                        } else {
                            "Required to show bottom sheet over other apps"
                        },
                        color = if (canDrawOverlay) VenomColors.EmeraldAccent else VenomColors.AmberAccent,
                        fontSize = 12.sp
                    )
                }
                if (!canDrawOverlay) {
                    Button(
                        onClick = {
                            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                                val intent = Intent(
                                    Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                                    Uri.parse("package:${context.packageName}")
                                ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                runCatching { context.startActivity(intent) }
                            }
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = VenomColors.CyanAccent)
                    ) {
                        Text("Grant", color = Color.Black, fontWeight = FontWeight.Bold)
                    }
                } else {
                    Text(
                        text = "ACTIVE",
                        color = VenomColors.EmeraldAccent,
                        fontWeight = FontWeight.ExtraBold,
                        fontSize = 12.sp
                    )
                }
            }
        }

        // 2. Style Gallery (1 Free + 10 Pro)
        GlassCard(modifier = Modifier.fillMaxWidth()) {
            Text(
                text = "Overlay Style Gallery (1 Free + 10 PRO)",
                color = VenomColors.TextPrimary,
                fontWeight = FontWeight.Bold,
                fontSize = 15.sp
            )
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = "Active: ${activeStyle.name} • Plan: ${uiState.currentEntitlements().effectivePlan.label}",
                color = VenomColors.CyanAccent,
                fontSize = 12.sp
            )
            Spacer(modifier = Modifier.height(10.dp))

            val phase = rememberOverlayAnimPhase(1.0f)
            OverlayStyleRegistry.styles.chunked(2).forEach { pair ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    pair.forEach { style ->
                        val isSelected = style.id == selectedForPreview
                        val isApplied = style.id == settings.activeStyleId
                        val isLocked = style.isPremium && !isPaidPlan
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(16.dp))
                                .background(Color(0xFF0E162B))
                                .border(
                                    width = if (isSelected) 2.dp else 1.dp,
                                    brush = if (isSelected) {
                                        Brush.linearGradient(style.previewColors)
                                    } else {
                                        Brush.linearGradient(listOf(Color(0x33FFFFFF), Color(0x22FFFFFF)))
                                    },
                                    shape = RoundedCornerShape(16.dp)
                                )
                                .clickable {
                                    selectedForPreview = style.id
                                    if (isLocked) {
                                        upgradePromptStyle = style
                                    }
                                }
                                .padding(10.dp)
                        ) {
                            Column {
                                // Live animated mini-preview canvas
                                Canvas(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(38.dp)
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(Color(0xFF060B18))
                                ) {
                                    val bars = 12
                                    val step = size.width / bars
                                    val cy = size.height / 2f
                                    for (i in 0 until bars) {
                                        val h = 6f + 20f * (0.5f + 0.5f * sin(phase * 2f + i * 0.6f))
                                        val c = style.previewColors[i % style.previewColors.size]
                                        drawLine(
                                            color = c,
                                            start = Offset(i * step + step / 2f, cy - h / 2f),
                                            end = Offset(i * step + step / 2f, cy + h / 2f),
                                            strokeWidth = 3.5f
                                        )
                                    }
                                }
                                Spacer(modifier = Modifier.height(6.dp))
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = style.name,
                                        color = VenomColors.TextPrimary,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 12.5.sp
                                    )
                                    when {
                                        isApplied -> Text("✓", color = VenomColors.EmeraldAccent, fontWeight = FontWeight.ExtraBold)
                                        isLocked -> Text("🔒 PRO", color = VenomColors.AmberAccent, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                                        !style.isPremium -> Text("FREE", color = VenomColors.CyanAccent, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                                    }
                                }
                                Text(
                                    text = style.tagline,
                                    color = VenomColors.TextSecondary,
                                    fontSize = 10.sp,
                                    maxLines = 2
                                )
                            }
                        }
                    }
                    if (pair.size == 1) Spacer(modifier = Modifier.weight(1f))
                }
            }

            Spacer(modifier = Modifier.height(10.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedButton(
                    onClick = {
                        VenomOverlayController.showDemoPreview(context, selectedForPreview)
                    },
                    modifier = Modifier.weight(1f),
                    border = BorderStroke(1.dp, VenomColors.CyanAccent)
                ) {
                    Text("Preview", color = VenomColors.CyanAccent)
                }
                Button(
                    onClick = {
                        val chosen = OverlayStyleRegistry.getOrDefault(selectedForPreview)
                        if (chosen.isPremium && !isPaidPlan) {
                            upgradePromptStyle = chosen
                        } else {
                            OverlaySettingsRepository.setActiveStyle(context, chosen.id, isPaidPlan)
                        }
                    },
                    modifier = Modifier.weight(1f),
                    colors = ButtonDefaults.buttonColors(containerColor = VenomColors.CyanAccent)
                ) {
                    Text("Apply", color = Color.Black, fontWeight = FontWeight.Bold)
                }
            }
        }

        // 3. Per-Style Customization
        GlassCard(modifier = Modifier.fillMaxWidth()) {
            Text(
                text = "Customize: ${activeStyle.name}",
                color = VenomColors.TextPrimary,
                fontWeight = FontWeight.Bold,
                fontSize = 15.sp
            )
            Spacer(modifier = Modifier.height(8.dp))

            // Primary Accent Color Swatches
            Text("Accent Color", color = VenomColors.TextSecondary, fontSize = 12.sp)
            Spacer(modifier = Modifier.height(6.dp))
            val colorSwatches = listOf(
                0xFF00E5FFL, 0xFF39FF14L, 0xFFFF1744L, 0xFFA855F7L, 0xFFFFD600L, 0xFFEC4899L, 0xFFFFFFFFL
            )
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                colorSwatches.forEach { hex ->
                    val selected = activeConfig.primaryColorHex == hex
                    Box(
                        modifier = Modifier
                            .size(28.dp)
                            .clip(CircleShape)
                            .background(Color(hex))
                            .border(
                                width = if (selected) 2.5.dp else 1.dp,
                                color = if (selected) Color.White else Color(0x44FFFFFF),
                                shape = CircleShape
                            )
                            .clickable {
                                OverlaySettingsRepository.updateActiveStyleConfig(context) {
                                    it.copy(primaryColorHex = hex)
                                }
                            }
                    )
                }
            }

            Spacer(modifier = Modifier.height(10.dp))
            Text("Sheet Height", color = VenomColors.TextSecondary, fontSize = 12.sp)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OverlaySheetHeight.entries.forEach { h ->
                    FilterChip(
                        selected = activeConfig.sheetHeight == h,
                        onClick = {
                            OverlaySettingsRepository.updateActiveStyleConfig(context) {
                                it.copy(sheetHeight = h)
                            }
                        },
                        label = { Text(h.label) }
                    )
                }
            }

            Spacer(modifier = Modifier.height(8.dp))
            Text("Waveform Style", color = VenomColors.TextSecondary, fontSize = 12.sp)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OverlayWaveformType.entries.forEach { wf ->
                    FilterChip(
                        selected = activeConfig.waveformType == wf,
                        onClick = {
                            OverlaySettingsRepository.updateActiveStyleConfig(context) {
                                it.copy(waveformType = wf)
                            }
                        },
                        label = { Text(wf.label) }
                    )
                }
            }

            Spacer(modifier = Modifier.height(8.dp))
            Text("Glow Intensity (${(activeConfig.glowIntensity * 100).toInt()}%)", color = VenomColors.TextSecondary, fontSize = 12.sp)
            Slider(
                value = activeConfig.glowIntensity,
                onValueChange = { v ->
                    OverlaySettingsRepository.updateActiveStyleConfig(context) { it.copy(glowIntensity = v) }
                },
                valueRange = 0f..1f
            )

            Text("Border Thickness (${String.format("%.1f", activeConfig.borderThicknessDp)} dp)", color = VenomColors.TextSecondary, fontSize = 12.sp)
            Slider(
                value = activeConfig.borderThicknessDp,
                onValueChange = { v ->
                    OverlaySettingsRepository.updateActiveStyleConfig(context) { it.copy(borderThicknessDp = v) }
                },
                valueRange = 0.5f..4.0f
            )

            Text("Corner Radius (${activeConfig.cornerRadiusDp.toInt()} dp)", color = VenomColors.TextSecondary, fontSize = 12.sp)
            Slider(
                value = activeConfig.cornerRadiusDp,
                onValueChange = { v ->
                    OverlaySettingsRepository.updateActiveStyleConfig(context) { it.copy(cornerRadiusDp = v) }
                },
                valueRange = 8f..40f
            )

            Text("Animation Speed (${String.format("%.1fx", activeConfig.animationSpeed)})", color = VenomColors.TextSecondary, fontSize = 12.sp)
            Slider(
                value = activeConfig.animationSpeed,
                onValueChange = { v ->
                    OverlaySettingsRepository.updateActiveStyleConfig(context) { it.copy(animationSpeed = v) }
                },
                valueRange = 0.5f..2.2f
            )

            Text("Auto-Dismiss Timeout (${activeConfig.autoDismissSeconds}s)", color = VenomColors.TextSecondary, fontSize = 12.sp)
            Slider(
                value = activeConfig.autoDismissSeconds.toFloat(),
                onValueChange = { v ->
                    OverlaySettingsRepository.updateActiveStyleConfig(context) { it.copy(autoDismissSeconds = v.toInt()) }
                },
                valueRange = 3f..20f
            )

            ToggleRow("Background Dim", activeConfig.backgroundDimEnabled) { v ->
                OverlaySettingsRepository.updateActiveStyleConfig(context) { it.copy(backgroundDimEnabled = v) }
            }
            ToggleRow("Glass Blur Effect", activeConfig.blurEnabled) { v ->
                OverlaySettingsRepository.updateActiveStyleConfig(context) { it.copy(blurEnabled = v) }
            }
            ToggleRow("Open/Close Sound", activeConfig.soundEnabled) { v ->
                OverlaySettingsRepository.updateActiveStyleConfig(context) { it.copy(soundEnabled = v) }
            }
            ToggleRow("Haptic Feedback", activeConfig.hapticEnabled) { v ->
                OverlaySettingsRepository.updateActiveStyleConfig(context) { it.copy(hapticEnabled = v) }
            }
            ToggleRow("Show Keyboard Button", activeConfig.showKeyboardButton) { v ->
                OverlaySettingsRepository.updateActiveStyleConfig(context) { it.copy(showKeyboardButton = v) }
            }
            ToggleRow("Show Cancel Button", activeConfig.showCancelButton) { v ->
                OverlaySettingsRepository.updateActiveStyleConfig(context) { it.copy(showCancelButton = v) }
            }
            ToggleRow("Show Stop Button", activeConfig.showStopButton) { v ->
                OverlaySettingsRepository.updateActiveStyleConfig(context) { it.copy(showStopButton = v) }
            }
            ToggleRow("Show Settings Button", activeConfig.showSettingsButton) { v ->
                OverlaySettingsRepository.updateActiveStyleConfig(context) { it.copy(showSettingsButton = v) }
            }
            ToggleRow("Show Voice Mode Button", activeConfig.showVoiceModeButton) { v ->
                OverlaySettingsRepository.updateActiveStyleConfig(context) { it.copy(showVoiceModeButton = v) }
            }
            ToggleRow("Show Over Lock Screen", settings.showOnLockScreen) { v ->
                OverlaySettingsRepository.update(context) { it.copy(showOnLockScreen = v) }
            }

            Spacer(modifier = Modifier.height(10.dp))
            Text("Custom Hint Texts", color = VenomColors.TextSecondary, fontSize = 12.sp)
            activeConfig.customHints.forEachIndexed { idx, hint ->
                Row(
                    modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(hint, color = VenomColors.TextPrimary, fontSize = 12.sp, modifier = Modifier.weight(1f))
                    TextButton(onClick = {
                        OverlaySettingsRepository.updateActiveStyleConfig(context) { cfg ->
                            cfg.copy(customHints = cfg.customHints.filterIndexed { i, _ -> i != idx })
                        }
                    }) {
                        Text("Remove", color = Color(0xFFFB7185), fontSize = 11.sp)
                    }
                }
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedTextField(
                    value = newHintText,
                    onValueChange = { newHintText = it },
                    modifier = Modifier.weight(1f),
                    singleLine = true,
                    placeholder = { Text("Add custom hint…", fontSize = 12.sp) }
                )
                Button(onClick = {
                    val clean = newHintText.trim()
                    if (clean.isNotEmpty()) {
                        OverlaySettingsRepository.updateActiveStyleConfig(context) { cfg ->
                            cfg.copy(customHints = cfg.customHints + clean)
                        }
                        newHintText = ""
                    }
                }) {
                    Text("Add")
                }
            }

            Spacer(modifier = Modifier.height(12.dp))
            OutlinedButton(
                onClick = { OverlaySettingsRepository.resetActiveStyleToDefault(context) },
                modifier = Modifier.fillMaxWidth(),
                border = BorderStroke(1.dp, Color(0xFFFB7185))
            ) {
                Text("Reset to Default", color = Color(0xFFFB7185))
            }
        }
    }

    upgradePromptStyle?.let { locked ->
        AlertDialog(
            onDismissRequest = { upgradePromptStyle = null },
            title = { Text("${locked.name} is a PRO Style") },
            text = {
                Text("Upgrade to PRO or MAX to unlock all 10 premium voice overlay styles and full customization. You can still preview it first!")
            },
            confirmButton = {
                Button(onClick = {
                    upgradePromptStyle = null
                    onOpenUpgrade()
                }) {
                    Text("Upgrade Plan")
                }
            },
            dismissButton = {
                TextButton(onClick = {
                    val id = locked.id
                    upgradePromptStyle = null
                    VenomOverlayController.showDemoPreview(context, id)
                }) {
                    Text("Preview Demo")
                }
            }
        )
    }
}

@Composable
private fun ToggleRow(label: String, checked: Boolean, onCheckedChange: (Boolean) -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(label, color = VenomColors.TextPrimary, fontSize = 13.sp)
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}
