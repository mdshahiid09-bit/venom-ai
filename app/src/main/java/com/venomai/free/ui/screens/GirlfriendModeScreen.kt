package com.venomai.free.ui.screens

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
import com.venomai.free.config.DeveloperIdentity
import com.venomai.free.data.model.GirlfriendModeConfig
import com.venomai.free.data.model.VenomUiState
import com.venomai.free.data.model.VoiceCatalog
import com.venomai.free.ui.components.GlassCard
import com.venomai.free.ui.components.GlassConfirmationDialog
import com.venomai.free.ui.theme.VenomColors

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun GirlfriendModeScreen(
    uiState: VenomUiState,
    onBack: () -> Unit,
    onSaveConfig: (GirlfriendModeConfig) -> Unit,
    onResetConfig: () -> Unit,
    onPreviewFemaleVoice: (String) -> Unit
) {
    val saved = uiState.girlfriendMode
    var enabled by remember(saved) { mutableStateOf(saved.enabled) }
    var companionName by remember(saved) { mutableStateOf(saved.companionName) }
    var femaleVoiceId by remember(saved) { mutableStateOf(saved.femaleVoiceId) }
    var language by remember(saved) { mutableStateOf(saved.conversationLanguage) }
    var emotionalStyle by remember(saved) { mutableStateOf(saved.emotionalStyle) }
    var addressUserAs by remember(saved) { mutableStateOf(saved.addressUserAs) }
    var topics by remember(saved) { mutableStateOf(saved.favoriteTopics) }
    var newTopicDraft by remember { mutableStateOf("") }
    var rememberPrefs by remember(saved) { mutableStateOf(saved.rememberPreferences) }
    var voiceCommandsEnabled by remember(saved) { mutableStateOf(saved.voiceCommandsEnabled) }
    var showResetDialog by remember { mutableStateOf(false) }

    val femaleVoices = remember { VoiceCatalog.femaleVoices() }
    val nameValidation = GirlfriendModeConfig.validateCompanionName(companionName)
    val voiceValidation = VoiceCatalog.validateGirlfriendVoice(femaleVoiceId)

    val draft = GirlfriendModeConfig(
        enabled = enabled,
        companionName = companionName.trim(),
        femaleVoiceId = femaleVoiceId,
        conversationLanguage = language,
        emotionalStyle = emotionalStyle,
        addressUserAs = addressUserAs.trim(),
        favoriteTopics = topics,
        rememberPreferences = rememberPrefs,
        voiceCommandsEnabled = voiceCommandsEnabled
    )
    val hasChanges = draft != saved
    val canSave = hasChanges && nameValidation.isSuccess && voiceValidation.isSuccess
    val accentPink = Color(0xFFEC4899)

    SectionScaffold(
        title = "Girlfriend Mode",
        subtitle = "Optional warm AI companion mode (female voices only)",
        onBack = onBack
    ) {
        // 1. Main ON/OFF Toggle Card
        GlassCard(
            modifier = Modifier.fillMaxWidth(),
            borderAccent = if (enabled) accentPink.copy(alpha = 0.65f) else VenomColors.GlassBorderSubtle
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = "Girlfriend Mode",
                            style = MaterialTheme.typography.titleLarge,
                            color = VenomColors.TextPrimary,
                            fontWeight = FontWeight.Bold
                        )
                        val (statusLabel, statusColor) = when {
                            hasChanges -> "UNSAVED" to VenomColors.AmberAccent
                            saved.enabled -> "ON" to accentPink
                            else -> "OFF" to VenomColors.TextMuted
                        }
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(10.dp))
                                .background(statusColor.copy(alpha = 0.16f))
                                .padding(horizontal = 8.dp, vertical = 2.dp)
                        ) {
                            Text(
                                text = statusLabel,
                                style = MaterialTheme.typography.labelSmall,
                                color = statusColor,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = if (enabled) {
                            "Active as AI companion '${companionName.ifBlank { GirlfriendModeConfig.DEFAULT_NAME }}'. Normal ${DeveloperIdentity.APP_NAME} voice & identity stay preserved separately."
                        } else {
                            "Currently OFF — standard ${DeveloperIdentity.APP_NAME} voice and persona are active."
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = VenomColors.TextSecondary
                    )
                }
                Spacer(modifier = Modifier.width(8.dp))
                Switch(
                    checked = enabled,
                    onCheckedChange = { enabled = it },
                    colors = SwitchDefaults.colors(
                        checkedThumbColor = Color.White,
                        checkedTrackColor = accentPink
                    )
                )
            }
        }

        // 2. Custom Girlfriend Display Name
        GlassCard(modifier = Modifier.fillMaxWidth()) {
            Text(
                text = "Custom Girlfriend Name",
                style = MaterialTheme.typography.titleSmall,
                color = VenomColors.TextPrimary,
                fontWeight = FontWeight.Bold
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = "Used only inside Girlfriend Mode. Official ${DeveloperIdentity.APP_NAME} & ${DeveloperIdentity.DEVELOPER_NAME} identity remains unchanged.",
                style = MaterialTheme.typography.bodySmall,
                color = VenomColors.TextMuted
            )
            Spacer(modifier = Modifier.height(8.dp))
            OutlinedTextField(
                value = companionName,
                onValueChange = { if (it.length <= GirlfriendModeConfig.MAX_NAME_LENGTH) companionName = it },
                modifier = Modifier.fillMaxWidth(),
                singleLine = true,
                isError = nameValidation.isFailure,
                placeholder = { Text(GirlfriendModeConfig.DEFAULT_NAME) },
                shape = RoundedCornerShape(14.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = accentPink,
                    unfocusedBorderColor = VenomColors.GlassBorderSubtle,
                    focusedTextColor = VenomColors.TextPrimary,
                    unfocusedTextColor = VenomColors.TextPrimary
                )
            )
            if (nameValidation.isFailure) {
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = nameValidation.exceptionOrNull()?.message ?: "Invalid companion name.",
                    style = MaterialTheme.typography.bodySmall,
                    color = VenomColors.CrimsonAccent
                )
            }
        }

        // 3. Verified Female Gemini Live Voices ONLY
        GlassCard(
            modifier = Modifier.fillMaxWidth(),
            borderAccent = accentPink.copy(alpha = 0.45f)
        ) {
            Text(
                text = "Female Gemini Live Voice (Verified Only)",
                style = MaterialTheme.typography.titleSmall,
                color = VenomColors.TextPrimary,
                fontWeight = FontWeight.Bold
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = "Only verified female Gemini Live HD voices are available here. Male voices are blocked and your normal ${DeveloperIdentity.APP_NAME} voice remains separate.",
                style = MaterialTheme.typography.bodySmall,
                color = VenomColors.TextMuted
            )
            Spacer(modifier = Modifier.height(10.dp))

            if (femaleVoices.isEmpty()) {
                Text(
                    text = "No verified female Gemini Live voices are currently available.",
                    style = MaterialTheme.typography.bodySmall,
                    color = VenomColors.CrimsonAccent
                )
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    femaleVoices.forEach { voice ->
                        val isPicked = voice.id.equals(femaleVoiceId, ignoreCase = true)
                        val isPreviewing = uiState.previewingVoiceId.equals(voice.id, ignoreCase = true)
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(14.dp))
                                .background(
                                    if (isPicked) accentPink.copy(alpha = 0.14f)
                                    else Color(0x10475569)
                                )
                                .border(
                                    width = 1.dp,
                                    color = if (isPicked) accentPink else Color.Transparent,
                                    shape = RoundedCornerShape(14.dp)
                                )
                                .clickable { femaleVoiceId = voice.id }
                                .padding(horizontal = 12.dp, vertical = 10.dp),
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
                                        style = MaterialTheme.typography.titleSmall,
                                        color = VenomColors.TextPrimary,
                                        fontWeight = FontWeight.Bold
                                    )
                                    Text(
                                        text = "FEMALE • ${voice.toneTag}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = accentPink,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                }
                                Text(
                                    text = voice.description,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = VenomColors.TextSecondary
                                )
                            }
                            Spacer(modifier = Modifier.width(8.dp))
                            Box(
                                modifier = Modifier
                                    .size(36.dp)
                                    .clip(CircleShape)
                                    .background(
                                        if (isPreviewing) VenomColors.CrimsonAccent.copy(alpha = 0.18f)
                                        else accentPink.copy(alpha = 0.16f)
                                    )
                                    .clickable(enabled = uiState.settings.hasApiKey) {
                                        femaleVoiceId = voice.id
                                        onPreviewFemaleVoice(voice.id)
                                    },
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    painter = painterResource(id = R.drawable.ic_speaker),
                                    contentDescription = "Preview ${voice.displayName}",
                                    tint = if (isPreviewing) VenomColors.CrimsonAccent else accentPink,
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                        }
                    }
                }
            }
        }

        // 4. Conversation Language & 5. Emotional Conversation Style
        GlassCard(modifier = Modifier.fillMaxWidth()) {
            Text(
                text = "Conversation Language",
                style = MaterialTheme.typography.titleSmall,
                color = VenomColors.TextPrimary,
                fontWeight = FontWeight.Bold
            )
            Spacer(modifier = Modifier.height(8.dp))
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                GirlfriendModeConfig.SUPPORTED_LANGUAGES.forEach { lang ->
                    val selected = language.equals(lang, ignoreCase = true)
                    GirlfriendChip(
                        label = if (lang == GirlfriendModeConfig.DEFAULT_LANGUAGE) "$lang (Default)" else lang,
                        selected = selected,
                        accent = accentPink,
                        onClick = { language = lang }
                    )
                }
            }

            Spacer(modifier = Modifier.height(16.dp))

            Text(
                text = "Emotional Conversation Style",
                style = MaterialTheme.typography.titleSmall,
                color = VenomColors.TextPrimary,
                fontWeight = FontWeight.Bold
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = "Context-aware warmth, care, empathy, encouragement & light humour as a transparent AI companion.",
                style = MaterialTheme.typography.bodySmall,
                color = VenomColors.TextMuted
            )
            Spacer(modifier = Modifier.height(8.dp))
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                GirlfriendModeConfig.EMOTIONAL_STYLES.forEach { style ->
                    GirlfriendChip(
                        label = style,
                        selected = emotionalStyle.equals(style, ignoreCase = true),
                        accent = accentPink,
                        onClick = { emotionalStyle = style }
                    )
                }
            }
        }

        // 6. Conversation Preferences & Memory Controls
        GlassCard(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Conversation Preferences Memory",
                        style = MaterialTheme.typography.titleSmall,
                        color = VenomColors.TextPrimary,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = if (rememberPrefs) "Active — remembers saved style & topics" else "Paused — preferences won't be used",
                        style = MaterialTheme.typography.bodySmall,
                        color = VenomColors.TextMuted
                    )
                }
                Switch(
                    checked = rememberPrefs,
                    onCheckedChange = { rememberPrefs = it },
                    colors = SwitchDefaults.colors(
                        checkedThumbColor = Color.White,
                        checkedTrackColor = VenomColors.EmeraldAccent
                    )
                )
            }

            Spacer(modifier = Modifier.height(12.dp))

            OutlinedTextField(
                value = addressUserAs,
                onValueChange = { if (it.length <= GirlfriendModeConfig.MAX_ADDRESS_LENGTH) addressUserAs = it },
                modifier = Modifier.fillMaxWidth(),
                singleLine = true,
                label = { Text("How should she address you? (Optional)") },
                placeholder = { Text("e.g. Shahid, Jaan, Buddy") },
                shape = RoundedCornerShape(14.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = accentPink,
                    unfocusedBorderColor = VenomColors.GlassBorderSubtle,
                    focusedTextColor = VenomColors.TextPrimary,
                    unfocusedTextColor = VenomColors.TextPrimary
                )
            )

            Spacer(modifier = Modifier.height(12.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedTextField(
                    value = newTopicDraft,
                    onValueChange = { if (it.length <= GirlfriendModeConfig.MAX_TOPIC_LENGTH) newTopicDraft = it },
                    modifier = Modifier.weight(1f),
                    singleLine = true,
                    placeholder = { Text("Add favourite topic or preference...") },
                    shape = RoundedCornerShape(14.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = accentPink,
                        unfocusedBorderColor = VenomColors.GlassBorderSubtle,
                        focusedTextColor = VenomColors.TextPrimary,
                        unfocusedTextColor = VenomColors.TextPrimary
                    )
                )
                Button(
                    onClick = {
                        val cleaned = newTopicDraft.trim()
                        if (cleaned.isNotEmpty() && topics.size < GirlfriendModeConfig.MAX_TOPICS) {
                            if (topics.none { it.equals(cleaned, ignoreCase = true) }) {
                                topics = topics + cleaned
                            }
                            newTopicDraft = ""
                        }
                    },
                    enabled = newTopicDraft.trim().isNotEmpty() && topics.size < GirlfriendModeConfig.MAX_TOPICS,
                    colors = ButtonDefaults.buttonColors(containerColor = accentPink, contentColor = Color.White),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.height(52.dp)
                ) {
                    Text("Add", fontWeight = FontWeight.Bold)
                }
            }

            if (topics.isNotEmpty()) {
                Spacer(modifier = Modifier.height(10.dp))
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    topics.forEach { item ->
                        Row(
                            modifier = Modifier
                                .clip(RoundedCornerShape(12.dp))
                                .background(accentPink.copy(alpha = 0.12f))
                                .border(1.dp, accentPink.copy(alpha = 0.35f), RoundedCornerShape(12.dp))
                                .padding(horizontal = 10.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Text(
                                text = item,
                                style = MaterialTheme.typography.labelSmall,
                                color = VenomColors.TextPrimary
                            )
                            Icon(
                                painter = painterResource(id = R.drawable.ic_close),
                                contentDescription = "Remove $item",
                                tint = VenomColors.CrimsonAccent,
                                modifier = Modifier
                                    .size(14.dp)
                                    .clickable { topics = topics.filterNot { it == item } }
                            )
                        }
                    }
                }
            }
        }

        // 7. Voice Command Control Toggle
        GlassCard(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Voice Command Control",
                        style = MaterialTheme.typography.titleSmall,
                        color = VenomColors.TextPrimary,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = "Allow commands like 'Girlfriend Mode on/off karo', 'Apna naam change karo', 'Voice change karo', 'Hinglish mein baat karo'.",
                        style = MaterialTheme.typography.bodySmall,
                        color = VenomColors.TextSecondary
                    )
                }
                Spacer(modifier = Modifier.width(8.dp))
                Switch(
                    checked = voiceCommandsEnabled,
                    onCheckedChange = { voiceCommandsEnabled = it },
                    colors = SwitchDefaults.colors(
                        checkedThumbColor = Color.White,
                        checkedTrackColor = VenomColors.VioletAccent
                    )
                )
            }
        }

        // 8. Save & Reset Actions
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Button(
                onClick = { onSaveConfig(draft) },
                enabled = canSave,
                modifier = Modifier
                    .weight(1f)
                    .height(50.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = accentPink,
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
                    text = if (hasChanges) "Save Settings" else "Saved",
                    fontWeight = FontWeight.Bold
                )
            }

            OutlinedButton(
                onClick = { showResetDialog = true },
                modifier = Modifier.height(50.dp),
                border = BorderStroke(1.dp, VenomColors.CrimsonAccent.copy(alpha = 0.6f)),
                shape = RoundedCornerShape(14.dp)
            ) {
                Text("Reset", color = VenomColors.CrimsonAccent, fontWeight = FontWeight.Bold)
            }
        }
    }

    if (showResetDialog) {
        GlassConfirmationDialog(
            iconRes = R.drawable.ic_trash,
            title = "Reset Girlfriend Mode?",
            message = "This will turn Girlfriend Mode OFF and restore default companion name (${GirlfriendModeConfig.DEFAULT_NAME}), female voice (${VoiceCatalog.DEFAULT_GIRLFRIEND_VOICE_ID}), Hinglish language, and clear saved companion preferences.",
            confirmText = "Reset",
            accentColor = VenomColors.CrimsonAccent,
            onConfirm = {
                showResetDialog = false
                onResetConfig()
            },
            onDismiss = { showResetDialog = false }
        )
    }
}

@Composable
private fun GirlfriendChip(
    label: String,
    selected: Boolean,
    accent: Color,
    onClick: () -> Unit
) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(12.dp))
            .background(if (selected) accent.copy(alpha = 0.16f) else Color(0x12475569))
            .border(
                width = 1.dp,
                color = if (selected) accent else Color.Transparent,
                shape = RoundedCornerShape(12.dp)
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 8.dp)
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = if (selected) accent else VenomColors.TextSecondary,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
        )
    }
}
