package com.venomai.free.ui.screens

import com.venomai.free.ui.components.VenomSectionHeroBanner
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
import com.venomai.free.data.model.GirlfriendVoiceEngine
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
    onPreviewFemaleVoice: (String) -> Unit,
    onStartLiveWithGirlfriend: () -> Unit
) {
    val saved = uiState.girlfriendMode
    val ent = uiState.currentEntitlements()
    val gfLocked = !ent.girlfriendModeAllowed
    val gfQuotaExceeded = ent.dailyGirlfriendSecondsLimit >= 0 &&
        ent.isDailyGirlfriendTimeExceeded(uiState.dailyGirlfriendSecondsUsed)
    var companionName by remember(saved.companionName) { mutableStateOf(saved.companionName) }
    var addressUserAs by remember(saved.addressUserAs) { mutableStateOf(saved.addressUserAs) }
    var newTopicDraft by remember { mutableStateOf("") }
    var showResetDialog by remember { mutableStateOf(false) }

    val femaleVoices = remember { VoiceCatalog.femaleVoices() }
    val nameValidation = GirlfriendModeConfig.validateCompanionName(companionName)
    val nameChanged = companionName.trim() != saved.companionName
    val addressChanged = addressUserAs.trim() != saved.addressUserAs
    val accentPink = Color(0xFFEC4899)

    fun saveInstant(transform: (GirlfriendModeConfig) -> GirlfriendModeConfig) {
        val base = saved.copy(
            companionName = if (nameValidation.isSuccess) companionName.trim() else saved.companionName,
            addressUserAs = addressUserAs.trim()
        )
        onSaveConfig(transform(base))
    }

    SectionScaffold(
        title = "Girlfriend Mode",
        subtitle = "Instant-apply warm AI companion (verified female voices only)",
        onBack = onBack
    ) {
        VenomSectionHeroBanner(
            imageRes = R.drawable.bg_girlfriend_hero_banner,
            badgeText = "💜 AI COMPANION",
            title = "Girlfriend Mode",
            subtitle = "Warm emotional voice acting & custom relationship personality.",
            accentColor = Color(0xFFEC4899)
        )
        // 0. Plan Access / Free Limited-Time Quota Banner
        if (gfLocked || ent.dailyGirlfriendSecondsLimit > 0) {
            val bannerAccent = if (gfLocked || gfQuotaExceeded) VenomColors.CrimsonAccent else accentPink
            GlassCard(
                modifier = Modifier.fillMaxWidth(),
                borderAccent = bannerAccent.copy(alpha = 0.70f)
            ) {
                when {
                    gfLocked -> {
                        Text(
                            text = "LOCKED ON FREE PLAN",
                            style = MaterialTheme.typography.labelLarge,
                            color = VenomColors.CrimsonAccent,
                            fontWeight = FontWeight.Bold
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = "Admin ne Free plan mein Girlfriend Mode OFF rakha hai. PRO/MAX license activate karein ya Admin 'Allow Girlfriend Mode on Free' ON karein.",
                            style = MaterialTheme.typography.bodySmall,
                            color = VenomColors.TextSecondary
                        )
                    }
                    gfQuotaExceeded -> {
                        val gfLimitTxt = com.venomai.free.data.model.PlanEntitlementEngine.formatMinutesShort(
                            ent.dailyGirlfriendSecondsLimit / 60
                        )
                        Text(
                            text = "FREE GF TIME FINISHED TODAY ($gfLimitTxt)",
                            style = MaterialTheme.typography.labelLarge,
                            color = VenomColors.CrimsonAccent,
                            fontWeight = FontWeight.Bold
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = "Aaj ka Free Girlfriend Mode limited time poora ho gaya hai. Kal phir milega ya PRO/MAX se unlimited use karein.",
                            style = MaterialTheme.typography.bodySmall,
                            color = VenomColors.TextSecondary
                        )
                    }
                    else -> {
                        val gfUsedTxt = com.venomai.free.data.model.PlanEntitlementEngine.formatSecondsShort(
                            uiState.dailyGirlfriendSecondsUsed
                        )
                        val gfLimitTxt = com.venomai.free.data.model.PlanEntitlementEngine.formatMinutesShort(
                            ent.dailyGirlfriendSecondsLimit / 60
                        )
                        Text(
                            text = "FREE LIMITED TIME • $gfUsedTxt / $gfLimitTxt (Active Talk Only)",
                            style = MaterialTheme.typography.labelLarge,
                            color = accentPink,
                            fontWeight = FontWeight.Bold
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = "Admin ne Free users ke liye Girlfriend Mode limited time ke liye unlock kiya hai. Unlimited GF Mode ke liye PRO/MAX lein.",
                            style = MaterialTheme.typography.bodySmall,
                            color = VenomColors.TextSecondary
                        )
                    }
                }
            }
        }

        // 1. Main ON/OFF Toggle Card (Instant Auto-Save + Live Apply)
        GlassCard(
            modifier = Modifier.fillMaxWidth(),
            borderAccent = if (saved.enabled) accentPink.copy(alpha = 0.70f) else VenomColors.GlassBorderSubtle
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
                        val (statusLabel, statusColor) = if (saved.enabled) {
                            "LIVE ON" to accentPink
                        } else {
                            "OFF" to VenomColors.TextMuted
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
                        text = if (saved.enabled) {
                            "Active as '${saved.companionName}' • Voice: ${saved.femaleVoiceId} (Female) • ${saved.conversationLanguage} • ${saved.emotionalStyle}. Changes apply immediately."
                        } else {
                            "Currently OFF — standard ${DeveloperIdentity.APP_NAME} voice and persona are active. Toggle ON to activate instantly."
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = VenomColors.TextSecondary
                    )
                }
                Spacer(modifier = Modifier.width(8.dp))
                Switch(
                    checked = saved.enabled && !gfLocked && !gfQuotaExceeded,
                    enabled = !gfLocked && (!gfQuotaExceeded || saved.enabled),
                    onCheckedChange = { turnOn ->
                        saveInstant { it.copy(enabled = turnOn) }
                    },
                    colors = SwitchDefaults.colors(
                        checkedThumbColor = Color.White,
                        checkedTrackColor = accentPink
                    )
                )
            }

            if (saved.enabled) {
                Spacer(modifier = Modifier.height(12.dp))
                Button(
                    onClick = onStartLiveWithGirlfriend,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(46.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = accentPink,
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
                        text = "Talk Live with ${saved.companionName} (${saved.femaleVoiceId})",
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }

        // 2. Custom Girlfriend Display Name (Inline Apply)
        GlassCard(modifier = Modifier.fillMaxWidth()) {
            Text(
                text = "Custom Girlfriend Name",
                style = MaterialTheme.typography.titleSmall,
                color = VenomColors.TextPrimary,
                fontWeight = FontWeight.Bold
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = "Used inside Girlfriend Mode. Official ${DeveloperIdentity.APP_NAME} & ${DeveloperIdentity.DEVELOPER_NAME} identity stays protected.",
                style = MaterialTheme.typography.bodySmall,
                color = VenomColors.TextMuted
            )
            Spacer(modifier = Modifier.height(8.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedTextField(
                    value = companionName,
                    onValueChange = { if (it.length <= GirlfriendModeConfig.MAX_NAME_LENGTH) companionName = it },
                    modifier = Modifier.weight(1f),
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
                Button(
                    onClick = {
                        if (nameValidation.isSuccess) {
                            onSaveConfig(saved.copy(companionName = companionName.trim()))
                        }
                    },
                    enabled = nameChanged && nameValidation.isSuccess,
                    colors = ButtonDefaults.buttonColors(containerColor = accentPink, contentColor = Color.White),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.height(52.dp)
                ) {
                    Text(if (nameChanged) "Save" else "Saved", fontWeight = FontWeight.Bold)
                }
            }
            if (nameValidation.isFailure) {
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = nameValidation.exceptionOrNull()?.message ?: "Invalid companion name.",
                    style = MaterialTheme.typography.bodySmall,
                    color = VenomColors.CrimsonAccent
                )
            }
        }

        // 3. Verified Female Gemini Live Voices ONLY (Instant Save + Live Voice Preview)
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
                text = "Tap any female voice to apply immediately, or tap the speaker button for a live voice preview. Male voices are strictly blocked here.",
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
                        val isPicked = voice.id.equals(saved.femaleVoiceId, ignoreCase = true)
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
                                .clickable {
                                    saveInstant { it.copy(femaleVoiceId = voice.id) }
                                }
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
                                        text = if (isPicked) "ACTIVE • FEMALE" else "FEMALE • ${voice.toneTag}",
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
                                    .size(38.dp)
                                    .clip(CircleShape)
                                    .background(
                                        if (isPreviewing) VenomColors.CrimsonAccent.copy(alpha = 0.18f)
                                        else accentPink.copy(alpha = 0.16f)
                                    )
                                    .clickable {
                                        if (!isPicked) {
                                            saveInstant { it.copy(femaleVoiceId = voice.id) }
                                        }
                                        onPreviewFemaleVoice(voice.id)
                                    },
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    painter = painterResource(id = R.drawable.ic_speaker),
                                    contentDescription = "Preview ${voice.displayName}",
                                    tint = if (isPreviewing) VenomColors.CrimsonAccent else accentPink,
                                    modifier = Modifier.size(17.dp)
                                )
                            }
                        }
                    }
                }
            }
        }

        // 4. Conversation Language & 5. Emotional Conversation Style (Instant Auto-Save)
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
                    val selected = saved.conversationLanguage.equals(lang, ignoreCase = true)
                    GirlfriendChip(
                        label = if (lang == GirlfriendModeConfig.DEFAULT_LANGUAGE) "$lang (Default)" else lang,
                        selected = selected,
                        accent = accentPink,
                        onClick = { saveInstant { it.copy(conversationLanguage = lang) } }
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
                text = "Context-aware warmth, care, empathy, excitement & light humour as a transparent AI companion.",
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
                        selected = saved.emotionalStyle.equals(style, ignoreCase = true),
                        accent = accentPink,
                        onClick = { saveInstant { it.copy(emotionalStyle = style) } }
                    )
                }
            }
        }

        // 5B. 45-Tone Voice Palette (5 Families) & 6 Couple Conversation Behaviours
        GlassCard(modifier = Modifier.fillMaxWidth()) {
            Text(
                text = "Real Girlfriend Voice Engine (45 Tones • Female Lock)",
                style = MaterialTheme.typography.titleSmall,
                color = VenomColors.TextPrimary,
                fontWeight = FontWeight.Bold
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = "Strict Female Voice Lock active (${GirlfriendVoiceEngine.resolveLockedFemaleVoiceId(saved.femaleVoiceId)}) — zero male-voice switching.",
                style = MaterialTheme.typography.bodySmall,
                color = VenomColors.EmeraldAccent
            )
            Spacer(modifier = Modifier.height(10.dp))

            Text(
                text = "Tone Family",
                style = MaterialTheme.typography.labelMedium,
                color = VenomColors.TextSecondary,
                fontWeight = FontWeight.SemiBold
            )
            Spacer(modifier = Modifier.height(6.dp))
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                GirlfriendVoiceEngine.TONE_FAMILIES.forEach { family ->
                    GirlfriendChip(
                        label = family.label,
                        selected = saved.activeToneFamily.equals(family.id, ignoreCase = true),
                        accent = accentPink,
                        onClick = {
                            val firstTone = family.tones.first()
                            val matchedVoice = GirlfriendVoiceEngine.recommendedVoiceForToneFamily(family.id)
                            val matchedBehaviour = GirlfriendVoiceEngine.recommendedBehaviourForToneFamily(family.id)
                            saveInstant {
                                it.copy(
                                    activeToneFamily = family.id,
                                    activeTonePreset = firstTone,
                                    femaleVoiceId = matchedVoice,
                                    conversationBehaviour = matchedBehaviour
                                )
                            }
                        }
                    )
                }
            }

            Spacer(modifier = Modifier.height(12.dp))
            Text(
                text = "Active Voice Tone (${saved.activeToneFamily})",
                style = MaterialTheme.typography.labelMedium,
                color = VenomColors.TextSecondary,
                fontWeight = FontWeight.SemiBold
            )
            Spacer(modifier = Modifier.height(6.dp))
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                GirlfriendVoiceEngine.tonesForFamily(saved.activeToneFamily).forEach { tone ->
                    GirlfriendChip(
                        label = tone,
                        selected = saved.activeTonePreset.equals(tone, ignoreCase = true),
                        accent = VenomColors.VioletAccent,
                        onClick = { saveInstant { it.copy(activeTonePreset = tone) } }
                    )
                }
            }

            Spacer(modifier = Modifier.height(14.dp))
            Text(
                text = "Boyfriend–Girlfriend Conversation Behaviour",
                style = MaterialTheme.typography.labelMedium,
                color = VenomColors.TextSecondary,
                fontWeight = FontWeight.SemiBold
            )
            Spacer(modifier = Modifier.height(6.dp))
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                GirlfriendVoiceEngine.CONVERSATION_BEHAVIOURS.forEach { beh ->
                    GirlfriendChip(
                        label = beh,
                        selected = saved.conversationBehaviour.equals(beh, ignoreCase = true),
                        accent = accentPink,
                        onClick = { saveInstant { it.copy(conversationBehaviour = beh) } }
                    )
                }
            }

            Spacer(modifier = Modifier.height(14.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Natural Voice Reactions",
                        style = MaterialTheme.typography.bodyMedium,
                        color = VenomColors.TextPrimary,
                        fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        text = "Context-aware Hmm, Awww, Oops, Areyyy, Hayeee, Hehe (non-repetitive)",
                        style = MaterialTheme.typography.bodySmall,
                        color = VenomColors.TextMuted
                    )
                }
                Switch(
                    checked = saved.naturalReactionsEnabled,
                    onCheckedChange = { v -> saveInstant { it.copy(naturalReactionsEnabled = v) } },
                    colors = SwitchDefaults.colors(
                        checkedThumbColor = Color.White,
                        checkedTrackColor = accentPink
                    )
                )
            }

            Spacer(modifier = Modifier.height(8.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Dynamic Pitch, Pauses & Transitions",
                        style = MaterialTheme.typography.bodyMedium,
                        color = VenomColors.TextPrimary,
                        fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        text = "Natural breaths, giggles, whispers & smooth mood shifts",
                        style = MaterialTheme.typography.bodySmall,
                        color = VenomColors.TextMuted
                    )
                }
                Switch(
                    checked = saved.dynamicPitchAndPausesEnabled,
                    onCheckedChange = { v -> saveInstant { it.copy(dynamicPitchAndPausesEnabled = v) } },
                    colors = SwitchDefaults.colors(
                        checkedThumbColor = Color.White,
                        checkedTrackColor = accentPink
                    )
                )
            }
        }

        // 6. Conversation Preferences & Memory Controls (Instant Auto-Save)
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
                        text = if (saved.rememberPreferences) "Active — remembers saved style & topics" else "Paused — preferences won't be used",
                        style = MaterialTheme.typography.bodySmall,
                        color = VenomColors.TextMuted
                    )
                }
                Switch(
                    checked = saved.rememberPreferences,
                    onCheckedChange = { enabledPref ->
                        saveInstant { it.copy(rememberPreferences = enabledPref) }
                    },
                    colors = SwitchDefaults.colors(
                        checkedThumbColor = Color.White,
                        checkedTrackColor = VenomColors.EmeraldAccent
                    )
                )
            }

            Spacer(modifier = Modifier.height(12.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedTextField(
                    value = addressUserAs,
                    onValueChange = { if (it.length <= GirlfriendModeConfig.MAX_ADDRESS_LENGTH) addressUserAs = it },
                    modifier = Modifier.weight(1f),
                    singleLine = true,
                    label = { Text("How should she address you?") },
                    placeholder = { Text("e.g. Shahid, Jaan, Buddy") },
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
                        onSaveConfig(saved.copy(addressUserAs = addressUserAs.trim()))
                    },
                    enabled = addressChanged,
                    colors = ButtonDefaults.buttonColors(containerColor = accentPink, contentColor = Color.White),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.height(52.dp)
                ) {
                    Text(if (addressChanged) "Save" else "Saved", fontWeight = FontWeight.Bold)
                }
            }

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
                        if (cleaned.isNotEmpty() && saved.favoriteTopics.size < GirlfriendModeConfig.MAX_TOPICS) {
                            if (saved.favoriteTopics.none { it.equals(cleaned, ignoreCase = true) }) {
                                saveInstant { it.copy(favoriteTopics = it.favoriteTopics + cleaned) }
                            }
                            newTopicDraft = ""
                        }
                    },
                    enabled = newTopicDraft.trim().isNotEmpty() && saved.favoriteTopics.size < GirlfriendModeConfig.MAX_TOPICS,
                    colors = ButtonDefaults.buttonColors(containerColor = accentPink, contentColor = Color.White),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.height(52.dp)
                ) {
                    Text("Add", fontWeight = FontWeight.Bold)
                }
            }

            if (saved.favoriteTopics.isNotEmpty()) {
                Spacer(modifier = Modifier.height(10.dp))
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    saved.favoriteTopics.forEach { item ->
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
                                    .clickable {
                                        saveInstant { cfg ->
                                            cfg.copy(favoriteTopics = cfg.favoriteTopics.filterNot { it == item })
                                        }
                                    }
                            )
                        }
                    }
                }
                Spacer(modifier = Modifier.height(8.dp))
                OutlinedButton(
                    onClick = { saveInstant { it.copy(favoriteTopics = emptyList(), addressUserAs = "") } },
                    border = BorderStroke(1.dp, VenomColors.CrimsonAccent.copy(alpha = 0.45f)),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Text("Clear Saved Preferences", color = VenomColors.CrimsonAccent, style = MaterialTheme.typography.labelMedium)
                }
            }
        }

        // 7. Voice Command Control Toggle (Instant Auto-Save)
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
                        text = "Allow commands like 'Girlfriend Mode on/off karo', 'Apna naam Riya rakho', 'Voice change karo', 'Hinglish mein baat karo'.",
                        style = MaterialTheme.typography.bodySmall,
                        color = VenomColors.TextSecondary
                    )
                }
                Spacer(modifier = Modifier.width(8.dp))
                Switch(
                    checked = saved.voiceCommandsEnabled,
                    onCheckedChange = { allowVoice ->
                        saveInstant { it.copy(voiceCommandsEnabled = allowVoice) }
                    },
                    colors = SwitchDefaults.colors(
                        checkedThumbColor = Color.White,
                        checkedTrackColor = VenomColors.VioletAccent
                    )
                )
            }
        }

        // 8. Reset Girlfriend Mode Settings
        OutlinedButton(
            onClick = { showResetDialog = true },
            modifier = Modifier
                .fillMaxWidth()
                .height(50.dp),
            border = BorderStroke(1.dp, VenomColors.CrimsonAccent.copy(alpha = 0.6f)),
            shape = RoundedCornerShape(14.dp)
        ) {
            Icon(
                painter = painterResource(id = R.drawable.ic_trash),
                contentDescription = null,
                tint = VenomColors.CrimsonAccent,
                modifier = Modifier.size(18.dp)
            )
            Spacer(modifier = Modifier.width(8.dp))
            Text("Reset Girlfriend Mode Settings", color = VenomColors.CrimsonAccent, fontWeight = FontWeight.Bold)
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
