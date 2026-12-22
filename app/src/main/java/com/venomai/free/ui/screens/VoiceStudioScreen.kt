package com.venomai.free.ui.screens

import com.venomai.free.ui.components.VenomSectionHeroBanner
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
import com.venomai.free.data.model.GeminiVoiceProfile
import com.venomai.free.data.model.LiveConnectionState
import com.venomai.free.data.model.VenomUiState
import com.venomai.free.data.model.VoiceCatalog
import com.venomai.free.data.model.VoiceGender
import com.venomai.free.ui.components.GlassCard
import com.venomai.free.ui.theme.VenomColors

private enum class VoiceFilter(val label: String) {
    ALL("All (8)"),
    MALE("Male (4)"),
    FEMALE("Female (4)")
}

@Composable
fun VoiceStudioScreen(
    uiState: VenomUiState,
    onBack: () -> Unit,
    onApplyVoice: (voiceId: String, testInLiveSession: Boolean) -> Unit,
    onPreviewVoice: (voiceId: String) -> Unit
) {
    val savedVoice = VoiceCatalog.findById(uiState.settings.voiceName)
    var selectedVoiceId by remember(uiState.settings.voiceName) {
        mutableStateOf(savedVoice?.id ?: VoiceCatalog.DEFAULT_VOICE_ID)
    }
    var filter by remember { mutableStateOf(VoiceFilter.ALL) }

    val selectedProfile = VoiceCatalog.findById(selectedVoiceId)
    val hasUnsavedChange = !selectedVoiceId.equals(uiState.settings.voiceName, ignoreCase = true)
    val isSelectedPreviewing = uiState.previewingVoiceId.equals(selectedVoiceId, ignoreCase = true)
    val isLiveActive = uiState.connectionState == LiveConnectionState.LISTENING ||
        uiState.connectionState == LiveConnectionState.SPEAKING ||
        uiState.connectionState == LiveConnectionState.THINKING ||
        uiState.connectionState == LiveConnectionState.INTERRUPTED

    val visibleVoices = remember(filter) {
        when (filter) {
            VoiceFilter.ALL -> VoiceCatalog.allVoices
            VoiceFilter.MALE -> VoiceCatalog.femaleVoices()
            VoiceFilter.FEMALE -> VoiceCatalog.femaleVoices()
        }
    }

    SectionScaffold(
        title = "Voice Studio",
        subtitle = "Verified Gemini Live prebuilt HD voices",
        onBack = onBack
    ) {
        VenomSectionHeroBanner(
            imageRes = R.drawable.bg_voice_studio_hero_banner,
            badgeText = "🎧 GEMINI LIVE HD",
            title = "Voice Studio",
            subtitle = "Preview & switch verified studio-grade Gemini Live voices.",
            accentColor = Color(0xFF38BDF8)
        )
        // 1. Active Selection & Real Live Voice Preview Card
        GlassCard(
            modifier = Modifier.fillMaxWidth(),
            borderAccent = VenomColors.CyanAccent.copy(alpha = 0.55f)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = selectedProfile?.displayName ?: "Unsupported Voice",
                        style = MaterialTheme.typography.titleLarge,
                        color = VenomColors.TextPrimary,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = selectedProfile?.description
                            ?: "Current voice ID '${uiState.settings.voiceName}' is unsupported. Select a verified voice below.",
                        style = MaterialTheme.typography.bodySmall,
                        color = if (selectedProfile == null) VenomColors.CrimsonAccent else VenomColors.TextSecondary
                    )
                }
                Spacer(modifier = Modifier.width(8.dp))
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(12.dp))
                        .background(
                            if (hasUnsavedChange) VenomColors.AmberAccent.copy(alpha = 0.16f)
                            else VenomColors.EmeraldAccent.copy(alpha = 0.16f)
                        )
                        .padding(horizontal = 10.dp, vertical = 4.dp)
                ) {
                    Text(
                        text = if (hasUnsavedChange) "UNSAVED" else "ACTIVE",
                        style = MaterialTheme.typography.labelSmall,
                        color = if (hasUnsavedChange) VenomColors.AmberAccent else VenomColors.EmeraldAccent,
                        fontWeight = FontWeight.Bold
                    )
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            Text(
                text = if (isLiveActive) {
                    "Tap Voice Preview to hear a real live sample from Gemini Live, or Apply & Save to switch your active session."
                } else {
                    "Tap Voice Preview to hear a real live Gemini HD voice sample directly from your speaker before saving."
                },
                style = MaterialTheme.typography.bodySmall,
                color = VenomColors.TextMuted
            )

            Spacer(modifier = Modifier.height(14.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Button(
                    onClick = { onApplyVoice(selectedVoiceId, false) },
                    enabled = selectedProfile != null && hasUnsavedChange,
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = VenomColors.VioletAccent,
                        contentColor = Color.White
                    ),
                    shape = RoundedCornerShape(14.dp)
                ) {
                    Icon(
                        painter = painterResource(id = R.drawable.ic_check),
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = if (hasUnsavedChange) "Apply & Save" else "Saved",
                        fontWeight = FontWeight.Bold
                    )
                }

                OutlinedButton(
                    onClick = {
                        selectedVoiceId = VoiceCatalog.DEFAULT_VOICE_ID
                        if (!uiState.settings.voiceName.equals(VoiceCatalog.DEFAULT_VOICE_ID, ignoreCase = true)) {
                            onApplyVoice(VoiceCatalog.DEFAULT_VOICE_ID, false)
                        }
                    },
                    enabled = !selectedVoiceId.equals(VoiceCatalog.DEFAULT_VOICE_ID, ignoreCase = true) ||
                        !uiState.settings.voiceName.equals(VoiceCatalog.DEFAULT_VOICE_ID, ignoreCase = true),
                    modifier = Modifier.height(48.dp),
                    border = BorderStroke(1.dp, VenomColors.GlassBorder),
                    shape = RoundedCornerShape(14.dp)
                ) {
                    Text("Reset", color = VenomColors.TextPrimary, fontWeight = FontWeight.SemiBold)
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            // 100% Real Gemini Live Voice Preview Button
            Button(
                onClick = { onPreviewVoice(selectedVoiceId) },
                enabled = selectedProfile != null && uiState.settings.hasApiKey,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = if (isSelectedPreviewing) VenomColors.CrimsonAccent else VenomColors.CyanAccent,
                    contentColor = Color.White
                ),
                shape = RoundedCornerShape(14.dp)
            ) {
                Icon(
                    painter = painterResource(id = R.drawable.ic_speaker),
                    contentDescription = null,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = when {
                        !uiState.settings.hasApiKey -> "Add Gemini API Key for Voice Preview"
                        isSelectedPreviewing -> "Stop ${selectedProfile?.displayName ?: ""} Preview"
                        else -> "Voice Preview (${selectedProfile?.displayName ?: "Voice"})"
                    },
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }

        // 2. Category Filter Tabs (All / Male / Female)
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            VoiceFilter.entries.filter { it != VoiceFilter.MALE }.forEach { tab ->
                val isCurrent = tab == filter
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(14.dp))
                        .background(
                            if (isCurrent) VenomColors.VioletAccent.copy(alpha = 0.18f)
                            else Color(0x12475569)
                        )
                        .border(
                            width = 1.dp,
                            color = if (isCurrent) VenomColors.VioletAccent else Color.Transparent,
                            shape = RoundedCornerShape(14.dp)
                        )
                        .clickable { filter = tab }
                        .padding(vertical = 9.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = tab.label,
                        style = MaterialTheme.typography.labelMedium,
                        color = if (isCurrent) VenomColors.VioletAccent else VenomColors.TextSecondary,
                        fontWeight = if (isCurrent) FontWeight.Bold else FontWeight.Medium
                    )
                }
            }
        }

        // 3. Verified Gemini Live Voice Catalog (with direct per-voice Preview button)
        visibleVoices.forEach { voice ->
            VoiceCatalogRowCard(
                voice = voice,
                isSelected = voice.id.equals(selectedVoiceId, ignoreCase = true),
                isApplied = voice.id.equals(uiState.settings.voiceName, ignoreCase = true),
                isPreviewing = uiState.previewingVoiceId.equals(voice.id, ignoreCase = true),
                canPreview = uiState.settings.hasApiKey,
                onSelect = { selectedVoiceId = voice.id },
                onPreview = {
                    selectedVoiceId = voice.id
                    onPreviewVoice(voice.id)
                }
            )
        }
    }
}

@Composable
private fun VoiceCatalogRowCard(
    voice: GeminiVoiceProfile,
    isSelected: Boolean,
    isApplied: Boolean,
    isPreviewing: Boolean,
    canPreview: Boolean,
    onSelect: () -> Unit,
    onPreview: () -> Unit
) {
    val genderColor = if (voice.gender == VoiceGender.FEMALE) Color(0xFFEC4899) else VenomColors.CyanAccent

    GlassCard(
        modifier = Modifier.fillMaxWidth(),
        borderAccent = when {
            isPreviewing -> VenomColors.CyanAccent
            isSelected -> VenomColors.VioletAccent
            isApplied -> VenomColors.EmeraldAccent.copy(alpha = 0.7f)
            else -> VenomColors.GlassBorderSubtle
        },
        onClick = onSelect
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = voice.displayName,
                        style = MaterialTheme.typography.titleMedium,
                        color = VenomColors.TextPrimary,
                        fontWeight = FontWeight.Bold
                    )
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .background(genderColor.copy(alpha = 0.14f))
                            .padding(horizontal = 7.dp, vertical = 2.dp)
                    ) {
                        Text(
                            text = voice.gender.label.uppercase(),
                            style = MaterialTheme.typography.labelSmall,
                            color = genderColor,
                            fontWeight = FontWeight.Bold
                        )
                    }
                    if (isApplied) {
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .background(VenomColors.EmeraldAccent.copy(alpha = 0.16f))
                                .padding(horizontal = 6.dp, vertical = 2.dp)
                        ) {
                            Text(
                                text = "SAVED",
                                style = MaterialTheme.typography.labelSmall,
                                color = VenomColors.EmeraldAccent,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }
                Spacer(modifier = Modifier.height(3.dp))
                Text(
                    text = voice.description,
                    style = MaterialTheme.typography.bodySmall,
                    color = VenomColors.TextSecondary
                )
            }

            Spacer(modifier = Modifier.width(10.dp))

            // Quick 1-tap Real Live Voice Preview icon button
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(CircleShape)
                    .background(
                        when {
                            isPreviewing -> VenomColors.CrimsonAccent.copy(alpha = 0.18f)
                            canPreview -> VenomColors.CyanAccent.copy(alpha = 0.16f)
                            else -> Color(0x1464748B)
                        }
                    )
                    .border(
                        width = 1.dp,
                        color = if (isPreviewing) VenomColors.CrimsonAccent else VenomColors.CyanAccent.copy(alpha = 0.45f),
                        shape = CircleShape
                    )
                    .clickable(enabled = canPreview, onClick = onPreview),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    painter = painterResource(id = R.drawable.ic_speaker),
                    contentDescription = "Preview ${voice.displayName}",
                    tint = if (isPreviewing) VenomColors.CrimsonAccent else VenomColors.CyanAccent,
                    modifier = Modifier.size(18.dp)
                )
            }
        }
    }
}
