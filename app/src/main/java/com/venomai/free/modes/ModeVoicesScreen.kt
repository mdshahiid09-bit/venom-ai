package com.venomai.free.modes

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import com.venomai.free.data.model.VoiceCatalog
import com.venomai.free.ui.components.GlassCard
import com.venomai.free.ui.screens.SectionScaffold
import com.venomai.free.ui.theme.VenomColors

@Composable
fun ModeVoicesScreen(
    config: VenomModeConfig,
    isPaidAgenticAllowed: Boolean = false,
    activeLiveModelId: String = "",
    onBack: () -> Unit,
    onPreviewVoice: (String) -> Unit = {},
    onOpenBuyPlan: () -> Unit = {},
    onApplyConfig: (VenomModeConfig) -> Unit
) {
    var draftExecutionMode by remember(config, isPaidAgenticAllowed) {
        mutableStateOf(
            if (config.executionMode == VenomExecutionMode.ADVANCED_AGENTIC && !isPaidAgenticAllowed) {
                VenomExecutionMode.NORMAL
            } else {
                config.executionMode
            }
        )
    }
    var draftPreset by remember(config) { mutableStateOf(config.normalPreset) }
    var draftSmartConfirm by remember(config) { mutableStateOf(config.smartConfirmSensitiveActions) }
    var draftShowStepPill by remember(config) { mutableStateOf(config.showHomeStepPill) }
    var draftVoiceId by remember(config) { mutableStateOf(config.selectedVoiceId) }
    var playingVoiceId by remember { mutableStateOf<String?>(null) }
    var appliedBanner by remember { mutableStateOf<String?>(null) }

    SectionScaffold(
        title = "Mode & Voices",
        subtitle = "Normal presets (FREE), Advanced Agentic (PRO/MAX) & Gemini Live voice previews",
        onBack = onBack
    ) {
        // Execution Mode Switcher: Normal vs Advanced Agentic
        GlassCard(
            modifier = Modifier.fillMaxWidth(),
            borderAccent = if (draftExecutionMode == VenomExecutionMode.ADVANCED_AGENTIC) VenomColors.VioletAccent else VenomColors.CyanAccent
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(
                    text = "Brain Execution Mode",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = VenomColors.TextPrimary
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    VenomExecutionMode.entries.forEach { mode ->
                        val selected = draftExecutionMode == mode
                        val isLocked = mode == VenomExecutionMode.ADVANCED_AGENTIC && !isPaidAgenticAllowed
                        val accent = if (mode == VenomExecutionMode.ADVANCED_AGENTIC) VenomColors.VioletAccent else VenomColors.CyanAccent
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(16.dp))
                                .background(if (selected) accent.copy(alpha = 0.18f) else VenomColors.GlassFill)
                                .border(1.dp, if (selected) accent else VenomColors.GlassBorderSubtle, RoundedCornerShape(16.dp))
                                .clickable {
                                    draftExecutionMode = mode
                                }
                                .padding(12.dp)
                        ) {
                            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Text(
                                    text = if (isLocked) "${mode.label} • PRO/MAX" else if (mode == VenomExecutionMode.NORMAL) "${mode.label} • FREE" else mode.label,
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = FontWeight.Bold,
                                    color = if (isLocked) VenomColors.AmberAccent else if (selected) accent else VenomColors.TextPrimary
                                )
                                Text(
                                    text = mode.subtitle,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = VenomColors.TextSecondary
                                )
                            }
                        }
                    }
                }
            }
        }

        // Normal Mode 3 Presets OR Advanced Agentic Options
        if (draftExecutionMode == VenomExecutionMode.NORMAL) {
            GlassCard(
                modifier = Modifier.fillMaxWidth(),
                borderAccent = VenomColors.CyanAccent
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = "Normal Mode — Choose One",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color = VenomColors.TextPrimary
                    )
                    VenomNormalPreset.entries.forEach { preset ->
                        val selected = draftPreset == preset
                        val accent = when (preset) {
                            VenomNormalPreset.SWIFT -> VenomColors.CyanAccent
                            VenomNormalPreset.SOUL -> VenomColors.EmeraldAccent
                            VenomNormalPreset.VENOM -> VenomColors.VioletAccent
                        }
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(16.dp))
                                .background(if (selected) accent.copy(alpha = 0.15f) else VenomColors.GlassFill)
                                .border(1.dp, if (selected) accent else VenomColors.GlassBorderSubtle, RoundedCornerShape(16.dp))
                                .clickable { draftPreset = preset }
                                .padding(14.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Text(
                                        text = preset.title,
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.Bold,
                                        color = VenomColors.TextPrimary
                                    )
                                    Text(
                                        text = preset.tagline,
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = FontWeight.SemiBold,
                                        color = accent
                                    )
                                }
                                Text(
                                    text = preset.description,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = VenomColors.TextSecondary
                                )
                                Text(
                                    text = "Model: ${preset.targetLiveModel}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = VenomColors.TextMuted
                                )
                            }
                            if (selected) {
                                Box(
                                    modifier = Modifier
                                        .size(28.dp)
                                        .clip(CircleShape)
                                        .background(accent),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        painter = painterResource(R.drawable.ic_check),
                                        contentDescription = "Selected",
                                        tint = Color.Black,
                                        modifier = Modifier.size(16.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }
        } else {
            GlassCard(
                modifier = Modifier.fillMaxWidth(),
                borderAccent = VenomColors.VioletAccent
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(
                        text = "Advanced Agentic Engine",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color = VenomColors.VioletAccent
                    )
                    Text(
                        text = "Multi-step planning + automatic tool chaining using your active supported Gemini Live model${if (activeLiveModelId.isNotBlank()) " ($activeLiveModelId)" else ""}.",
                        style = MaterialTheme.typography.bodySmall,
                        color = VenomColors.TextSecondary
                    )
                    if (!isPaidAgenticAllowed) {
                        OutlinedButton(
                            onClick = onOpenBuyPlan,
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(14.dp),
                            border = BorderStroke(1.dp, VenomColors.AmberAccent)
                        ) {
                            Text(
                                text = "Advanced Agentic requires PRO or MAX — Upgrade Plan",
                                color = VenomColors.AmberAccent,
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Smart Confirmation Guard",
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.SemiBold,
                                color = VenomColors.TextPrimary
                            )
                            Text(
                                text = "Require confirmation before WhatsApp send, Phone Calls, Email send, or Delete actions",
                                style = MaterialTheme.typography.labelSmall,
                                color = VenomColors.TextSecondary
                            )
                        }
                        Switch(
                            checked = draftSmartConfirm,
                            onCheckedChange = { draftSmartConfirm = it },
                            colors = SwitchDefaults.colors(
                                checkedThumbColor = Color.White,
                                checkedTrackColor = VenomColors.VioletAccent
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
                                text = "Home Live Step Pill",
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.SemiBold,
                                color = VenomColors.TextPrimary
                            )
                            Text(
                                text = "Show live multi-step execution progress on the Home screen",
                                style = MaterialTheme.typography.labelSmall,
                                color = VenomColors.TextSecondary
                            )
                        }
                        Switch(
                            checked = draftShowStepPill,
                            onCheckedChange = { draftShowStepPill = it },
                            colors = SwitchDefaults.colors(
                                checkedThumbColor = Color.White,
                                checkedTrackColor = VenomColors.VioletAccent
                            )
                        )
                    }
                }
            }
        }

        // Voices List (Tap karke suno, phir chuno)
        GlassCard(
            modifier = Modifier.fillMaxWidth(),
            borderAccent = VenomColors.EmeraldAccent
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = "Voices (Tap to Preview via Gemini Live)",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    color = VenomColors.TextPrimary
                )
                Text(
                    text = "Tap any voice card to stream a real Gemini Live voice preview and select it (no Android local TTS).",
                    style = MaterialTheme.typography.labelSmall,
                    color = VenomColors.TextSecondary
                )
                VoiceCatalog.allVoices.forEach { voice ->
                    val selected = draftVoiceId.equals(voice.id, ignoreCase = true)
                    val isPlaying = playingVoiceId == voice.id
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .background(if (selected) VenomColors.EmeraldAccent.copy(alpha = 0.14f) else VenomColors.GlassFill)
                            .border(
                                1.dp,
                                if (selected) VenomColors.EmeraldAccent else VenomColors.GlassBorderSubtle,
                                RoundedCornerShape(14.dp)
                            )
                            .clickable {
                                draftVoiceId = voice.id
                                playingVoiceId = voice.id
                                onPreviewVoice(voice.id)
                            }
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(34.dp)
                                    .clip(CircleShape)
                                    .background(
                                        if (isPlaying) VenomColors.CyanAccent.copy(alpha = 0.22f)
                                        else VenomColors.GlassBorderSubtle.copy(alpha = 0.5f)
                                    ),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    painter = painterResource(R.drawable.ic_speaker),
                                    contentDescription = "Preview voice",
                                    tint = if (isPlaying) VenomColors.CyanAccent else VenomColors.TextSecondary,
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                            Column {
                                Text(
                                    text = "${voice.displayName} • ${voice.gender.label} (${voice.toneTag})",
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = FontWeight.SemiBold,
                                    color = VenomColors.TextPrimary
                                )
                                Text(
                                    text = voice.description,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = VenomColors.TextSecondary
                                )
                            }
                        }
                        if (selected) {
                            Icon(
                                painter = painterResource(R.drawable.ic_check),
                                contentDescription = "Selected voice",
                                tint = VenomColors.EmeraldAccent,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                }
            }
        }

        // Apply Button
        Button(
            onClick = {
                val effectiveMode = if (draftExecutionMode == VenomExecutionMode.ADVANCED_AGENTIC && !isPaidAgenticAllowed) {
                    onOpenBuyPlan()
                    return@Button
                } else {
                    draftExecutionMode
                }
                val updated = VenomModeConfig(
                    executionMode = effectiveMode,
                    normalPreset = draftPreset,
                    smartConfirmSensitiveActions = draftSmartConfirm,
                    showHomeStepPill = draftShowStepPill,
                    selectedVoiceId = draftVoiceId
                )
                onApplyConfig(updated)
                appliedBanner = "Applied: ${if (updated.executionMode == VenomExecutionMode.ADVANCED_AGENTIC) "Advanced Agentic" else updated.normalPreset.title} • Voice: ${updated.selectedVoiceId}"
            },
            modifier = Modifier.fillMaxWidth().height(52.dp),
            shape = RoundedCornerShape(18.dp),
            colors = ButtonDefaults.buttonColors(
                containerColor = VenomColors.EmeraldAccent,
                contentColor = Color.Black
            )
        ) {
            Icon(
                painter = painterResource(R.drawable.ic_check),
                contentDescription = null,
                modifier = Modifier.size(18.dp)
            )
            Spacer(modifier = Modifier.width(8.dp))
            Text(
                text = "Apply Mode & Voice",
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold
            )
        }

        appliedBanner?.let { msg ->
            Text(
                text = msg,
                style = MaterialTheme.typography.labelMedium,
                color = VenomColors.EmeraldAccent
            )
        }
    }
}
