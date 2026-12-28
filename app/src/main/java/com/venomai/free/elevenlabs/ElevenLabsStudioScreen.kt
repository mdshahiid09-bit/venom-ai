package com.venomai.free.elevenlabs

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
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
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
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.venomai.free.R
import com.venomai.free.ui.components.GlassCard
import com.venomai.free.ui.screens.SectionScaffold
import com.venomai.free.ui.theme.VenomColors
import java.util.Locale

@Composable
fun ElevenLabsStudioScreen(
    isLiveSessionActive: Boolean,
    onBack: () -> Unit,
    onShowMessage: (String) -> Unit
) {
    val context = LocalContext.current
    val state by ElevenLabsRuntime.studioState.collectAsStateWithLifecycle()

    LaunchedEffect(Unit) {
        ElevenLabsRuntime.refreshFromAuth(context)
        ElevenLabsRuntime.syncLiveSessionFlag(isLiveSessionActive)
    }
    LaunchedEffect(isLiveSessionActive) {
        ElevenLabsRuntime.syncLiveSessionFlag(isLiveSessionActive)
    }
    LaunchedEffect(state.statusMessage) {
        state.statusMessage?.let { msg ->
            onShowMessage(msg)
            ElevenLabsRuntime.clearStatusMessage()
        }
    }

    val activeProfile = state.config.activeProfile()
    var apiKeyInput by remember { mutableStateOf("") }
    var showApiKey by remember { mutableStateOf(false) }
    var manualVoiceId by remember(activeProfile?.id) { mutableStateOf(activeProfile?.voiceId.orEmpty()) }
    var newProfileName by remember { mutableStateOf("") }
    var newProfileVoiceId by remember { mutableStateOf("") }
    var showAddProfileDialog by remember { mutableStateOf(false) }
    var renameTarget by remember { mutableStateOf<ElevenLabsProfile?>(null) }
    var renameInput by remember { mutableStateOf("") }
    var deleteTarget by remember { mutableStateOf<ElevenLabsProfile?>(null) }

    val canEnableToggle = state.runtime.hasKey &&
        activeProfile != null &&
        activeProfile.isValidatedForSelectedModel &&
        state.runtime.accountScopeLabel == "signed_in"

    SectionScaffold(
        title = "ElevenLabs Studio",
        subtitle = "Optional output voice for Gemini Live",
        onBack = onBack
    ) {
        // 1. Active Route Badge & Master Toggle Card
        GlassCard(
            modifier = Modifier.fillMaxWidth(),
            borderAccent = when {
                state.runtime.isFallbackGeminiActive -> VenomColors.AmberAccent.copy(alpha = 0.7f)
                state.runtime.activeRoute == VoiceRoute.ELEVEN -> VenomColors.EmeraldAccent.copy(alpha = 0.65f)
                else -> VenomColors.CyanAccent.copy(alpha = 0.5f)
            }
        ) {
            val badgeAccent = when {
                state.runtime.isFallbackGeminiActive -> VenomColors.AmberAccent
                state.runtime.activeRoute == VoiceRoute.ELEVEN -> VenomColors.EmeraldAccent
                else -> VenomColors.CyanAccent
            }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(badgeAccent.copy(alpha = 0.14f))
                    .border(1.dp, badgeAccent.copy(alpha = 0.45f), RoundedCornerShape(14.dp))
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    painter = painterResource(
                        id = if (state.runtime.activeRoute == VoiceRoute.ELEVEN) R.drawable.ic_waveform else R.drawable.ic_speaker
                    ),
                    contentDescription = null,
                    tint = badgeAccent,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = state.runtime.routeBadgeText,
                    style = MaterialTheme.typography.labelLarge,
                    color = badgeAccent,
                    fontWeight = FontWeight.Bold,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
            }

            Spacer(modifier = Modifier.height(12.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Use ElevenLabs Voice Output",
                        style = MaterialTheme.typography.titleMedium,
                        color = VenomColors.TextPrimary,
                        fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        text = when {
                            state.runtime.accountScopeLabel != "signed_in" ->
                                "Sign in with Google to store an encrypted per-account key."
                            !state.runtime.hasKey ->
                                "Save your ElevenLabs API key below to enable."
                            activeProfile == null ->
                                "Add and select a voice profile below to enable."
                            !activeProfile.isValidatedForSelectedModel ->
                                "Run Test Synthesis with ${activeProfile.modelId} to validate."
                            else ->
                                "Ready with ${activeProfile.voiceName.ifBlank { activeProfile.name }} (${activeProfile.modelId})."
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = VenomColors.TextSecondary
                    )
                }
                Spacer(modifier = Modifier.width(12.dp))
                Switch(
                    checked = state.config.enabled,
                    enabled = canEnableToggle || state.config.enabled,
                    onCheckedChange = { checked -> ElevenLabsRuntime.setEnabled(checked) },
                    colors = SwitchDefaults.colors(
                        checkedThumbColor = Color.White,
                        checkedTrackColor = VenomColors.EmeraldAccent
                    )
                )
            }

            Spacer(modifier = Modifier.height(10.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Allow fallback to Gemini on error",
                        style = MaterialTheme.typography.bodyMedium,
                        color = VenomColors.TextPrimary,
                        fontWeight = FontWeight.Medium
                    )
                    Text(
                        text = "OFF (default): errors keep the turn silent with a banner. ON: pre-audio failure replays Gemini; mid-speech failure uses Gemini next turn.",
                        style = MaterialTheme.typography.bodySmall,
                        color = VenomColors.TextSecondary
                    )
                }
                Spacer(modifier = Modifier.width(12.dp))
                Switch(
                    checked = state.config.allowGeminiFallback,
                    onCheckedChange = { ElevenLabsRuntime.setAllowGeminiFallback(it) },
                    colors = SwitchDefaults.colors(
                        checkedThumbColor = Color.White,
                        checkedTrackColor = VenomColors.AmberAccent
                    )
                )
            }
        }

        // 2. Scope & Deprecation Notice Card
        GlassCard(
            modifier = Modifier.fillMaxWidth(),
            borderAccent = VenomColors.VioletAccent.copy(alpha = 0.45f)
        ) {
            Row(verticalAlignment = Alignment.Top) {
                Icon(
                    painter = painterResource(id = R.drawable.ic_info),
                    contentDescription = null,
                    tint = VenomColors.VioletAccent,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Important Notes",
                        style = MaterialTheme.typography.titleSmall,
                        color = VenomColors.TextPrimary,
                        fontWeight = FontWeight.SemiBold
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = "Scope: Main Gemini Live voice session only. Wake Word overlay, trigger alerts, and app announcements keep using Gemini voice.",
                        style = MaterialTheme.typography.bodySmall,
                        color = VenomColors.TextSecondary
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = "ElevenLabs Default voices expire 31 Dec 2026. Free ElevenLabs plans cannot use Voice Library voices through the API.",
                        style = MaterialTheme.typography.bodySmall,
                        color = VenomColors.AmberAccent
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = "Audio format is locked to pcm_24000 across all tiers for single-sink AEC and barge-in.",
                        style = MaterialTheme.typography.bodySmall,
                        color = VenomColors.TextSecondary
                    )
                }
            }
        }

        // 3. Keystore Warning / Error Banner
        state.runtime.keystoreWarning?.let { warn ->
            GlassCard(
                modifier = Modifier.fillMaxWidth(),
                borderAccent = VenomColors.CrimsonAccent.copy(alpha = 0.7f)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        painter = painterResource(id = R.drawable.ic_shield),
                        contentDescription = null,
                        tint = VenomColors.CrimsonAccent,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = warn,
                        style = MaterialTheme.typography.bodySmall,
                        color = VenomColors.CrimsonAccent
                    )
                }
            }
        }

        state.runtime.bannerError?.let { err ->
            GlassCard(
                modifier = Modifier.fillMaxWidth(),
                borderAccent = VenomColors.CrimsonAccent.copy(alpha = 0.75f)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.Top
                ) {
                    Icon(
                        painter = painterResource(id = R.drawable.ic_error),
                        contentDescription = null,
                        tint = VenomColors.CrimsonAccent,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = err.kind.title + (err.httpCode?.let { " (HTTP $it)" } ?: ""),
                            style = MaterialTheme.typography.titleSmall,
                            color = VenomColors.CrimsonAccent,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = err.userMessage,
                            style = MaterialTheme.typography.bodySmall,
                            color = VenomColors.TextPrimary
                        )
                    }
                    IconButton(onClick = { ElevenLabsRuntime.clearBannerError() }) {
                        Icon(
                            painter = painterResource(id = R.drawable.ic_close),
                            contentDescription = "Dismiss error",
                            tint = VenomColors.TextSecondary,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }
        }

        // 4. Encrypted API Key & Quota Card
        GlassCard(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                    Icon(
                        painter = painterResource(id = R.drawable.ic_key),
                        contentDescription = null,
                        tint = VenomColors.CyanAccent,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = "API Key Vault",
                        style = MaterialTheme.typography.titleMedium,
                        color = VenomColors.TextPrimary,
                        fontWeight = FontWeight.SemiBold
                    )
                }
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(10.dp))
                        .background(VenomColors.GlassFillStrong)
                        .padding(horizontal = 8.dp, vertical = 4.dp)
                ) {
                    Text(
                        text = ElevenLabsKeyMasker.displaySavedSummary(state.runtime.keyLast4),
                        style = MaterialTheme.typography.labelSmall,
                        color = if (state.runtime.hasKey) VenomColors.EmeraldAccent else VenomColors.TextSecondary,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = "Stored per Google account in EncryptedSharedPreferences only (excluded from backups, never logged, deleted on logout).",
                style = MaterialTheme.typography.bodySmall,
                color = VenomColors.TextSecondary
            )
            Spacer(modifier = Modifier.height(10.dp))

            OutlinedTextField(
                value = apiKeyInput,
                onValueChange = { apiKeyInput = it },
                modifier = Modifier.fillMaxWidth(),
                singleLine = true,
                label = { Text("ElevenLabs API Key") },
                placeholder = { Text("Enter xi-api-key") },
                visualTransformation = if (showApiKey) VisualTransformation.None else PasswordVisualTransformation(),
                trailingIcon = {
                    IconButton(onClick = { showApiKey = !showApiKey }) {
                        Icon(
                            painter = painterResource(id = if (showApiKey) R.drawable.ic_eye_off else R.drawable.ic_eye),
                            contentDescription = if (showApiKey) "Hide key" else "Show key",
                            tint = VenomColors.TextSecondary,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                },
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = VenomColors.CyanAccent,
                    unfocusedBorderColor = VenomColors.GlassBorderSubtle,
                    focusedTextColor = VenomColors.TextPrimary,
                    unfocusedTextColor = VenomColors.TextPrimary
                )
            )
            Spacer(modifier = Modifier.height(10.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Button(
                    onClick = {
                        ElevenLabsRuntime.saveApiKey(apiKeyInput)
                        apiKeyInput = ""
                        showApiKey = false
                    },
                    enabled = apiKeyInput.isNotBlank() && state.runtime.accountScopeLabel == "signed_in",
                    modifier = Modifier.weight(1f),
                    colors = ButtonDefaults.buttonColors(containerColor = VenomColors.CyanAccent)
                ) {
                    Icon(
                        painter = painterResource(id = R.drawable.ic_check),
                        contentDescription = null,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Save Key", maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                OutlinedButton(
                    onClick = { ElevenLabsRuntime.clearApiKey() },
                    enabled = state.runtime.hasKey,
                    border = BorderStroke(1.dp, VenomColors.CrimsonAccent.copy(alpha = 0.6f))
                ) {
                    Icon(
                        painter = painterResource(id = R.drawable.ic_trash),
                        contentDescription = null,
                        tint = VenomColors.CrimsonAccent,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Clear", color = VenomColors.CrimsonAccent, maxLines = 1)
                }
            }

            Spacer(modifier = Modifier.height(12.dp))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(VenomColors.GlassFillStrong)
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = state.quotaStatusLabel,
                    style = MaterialTheme.typography.bodySmall,
                    color = VenomColors.TextPrimary,
                    fontWeight = FontWeight.Medium,
                    modifier = Modifier.weight(1f)
                )
                IconButton(
                    onClick = { ElevenLabsRuntime.fetchQuota() },
                    enabled = state.runtime.hasKey && !state.isLoadingQuota
                ) {
                    if (state.isLoadingQuota) {
                        CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                    } else {
                        Icon(
                            painter = painterResource(id = R.drawable.ic_refresh),
                            contentDescription = "Refresh quota",
                            tint = VenomColors.CyanAccent,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }
        }

        // 5. Saved Profiles Card
        GlassCard(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = "Saved Profiles",
                    style = MaterialTheme.typography.titleMedium,
                    color = VenomColors.TextPrimary,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.weight(1f)
                )
                OutlinedButton(
                    onClick = {
                        newProfileName = ""
                        newProfileVoiceId = ""
                        showAddProfileDialog = true
                    },
                    enabled = state.runtime.accountScopeLabel == "signed_in"
                ) {
                    Icon(
                        painter = painterResource(id = R.drawable.ic_add),
                        contentDescription = null,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("Add")
                }
            }
            Spacer(modifier = Modifier.height(8.dp))
            if (state.config.profiles.isEmpty()) {
                Text(
                    text = "No profiles saved yet. Add a profile or pick a voice from My Voices below.",
                    style = MaterialTheme.typography.bodySmall,
                    color = VenomColors.TextSecondary
                )
            } else {
                state.config.profiles.forEach { profile ->
                    val isActive = profile.id == state.config.activeProfileId
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 4.dp)
                            .clip(RoundedCornerShape(14.dp))
                            .background(
                                if (isActive) VenomColors.CyanAccent.copy(alpha = 0.14f)
                                else VenomColors.GlassFillStrong
                            )
                            .border(
                                1.dp,
                                if (isActive) VenomColors.CyanAccent.copy(alpha = 0.6f)
                                else VenomColors.GlassBorderSubtle,
                                RoundedCornerShape(14.dp)
                            )
                            .clickable { ElevenLabsRuntime.selectProfile(profile.id) }
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier
                                .size(10.dp)
                                .clip(CircleShape)
                                .background(
                                    when {
                                        isActive && profile.isValidatedForSelectedModel -> VenomColors.EmeraldAccent
                                        isActive -> VenomColors.AmberAccent
                                        else -> VenomColors.TextSecondary.copy(alpha = 0.35f)
                                    }
                                )
                        )
                        Spacer(modifier = Modifier.width(10.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = profile.name,
                                style = MaterialTheme.typography.bodyMedium,
                                color = VenomColors.TextPrimary,
                                fontWeight = if (isActive) FontWeight.Bold else FontWeight.Medium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = "${profile.voiceName.ifBlank { profile.voiceId }} · ${profile.modelId} · " +
                                    if (profile.isValidatedForSelectedModel) "Validated" else "Needs test",
                                style = MaterialTheme.typography.bodySmall,
                                color = VenomColors.TextSecondary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        TextButton(onClick = {
                            renameTarget = profile
                            renameInput = profile.name
                        }) {
                            Text("Rename")
                        }
                        IconButton(onClick = { deleteTarget = profile }) {
                            Icon(
                                painter = painterResource(id = R.drawable.ic_trash),
                                contentDescription = "Delete profile",
                                tint = VenomColors.CrimsonAccent,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                }
            }
        }

        // 6. Model & Voice Settings Sliders Card
        if (activeProfile != null) {
            GlassCard(modifier = Modifier.fillMaxWidth()) {
                Text(
                    text = "Model & Voice Settings",
                    style = MaterialTheme.typography.titleMedium,
                    color = VenomColors.TextPrimary,
                    fontWeight = FontWeight.SemiBold
                )
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = "Active Profile: ${activeProfile.name}",
                    style = MaterialTheme.typography.bodySmall,
                    color = VenomColors.TextSecondary
                )
                Spacer(modifier = Modifier.height(10.dp))

                ElevenLabsModelWhitelist.ALLOWED_MODELS.forEach { modelId ->
                    val selected = activeProfile.modelId == modelId
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 3.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(
                                if (selected) VenomColors.VioletAccent.copy(alpha = 0.16f)
                                else VenomColors.GlassFillStrong
                            )
                            .border(
                                1.dp,
                                if (selected) VenomColors.VioletAccent else VenomColors.GlassBorderSubtle,
                                RoundedCornerShape(12.dp)
                            )
                            .clickable { ElevenLabsRuntime.updateActiveProfileModel(modelId) }
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            painter = painterResource(id = if (selected) R.drawable.ic_check else R.drawable.ic_spark),
                            contentDescription = null,
                            tint = if (selected) VenomColors.VioletAccent else VenomColors.TextSecondary,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = ElevenLabsModelWhitelist.labelFor(modelId),
                            style = MaterialTheme.typography.bodySmall,
                            color = VenomColors.TextPrimary,
                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }

                Spacer(modifier = Modifier.height(12.dp))
                VoiceSettingSlider(
                    label = "Stability",
                    value = activeProfile.settings.stability,
                    range = 0f..1f,
                    onValueChangeFinished = { v ->
                        ElevenLabsRuntime.updateActiveProfileSettings(activeProfile.settings.copy(stability = v))
                    }
                )
                VoiceSettingSlider(
                    label = "Similarity",
                    value = activeProfile.settings.similarityBoost,
                    range = 0f..1f,
                    onValueChangeFinished = { v ->
                        ElevenLabsRuntime.updateActiveProfileSettings(activeProfile.settings.copy(similarityBoost = v))
                    }
                )
                VoiceSettingSlider(
                    label = "Speed",
                    value = activeProfile.settings.speed,
                    range = 0.7f..1.2f,
                    onValueChangeFinished = { v ->
                        ElevenLabsRuntime.updateActiveProfileSettings(activeProfile.settings.copy(speed = v))
                    }
                )
                VoiceSettingSlider(
                    label = "Style (Optional)",
                    value = activeProfile.settings.style,
                    range = 0f..1f,
                    onValueChangeFinished = { v ->
                        ElevenLabsRuntime.updateActiveProfileSettings(activeProfile.settings.copy(style = v))
                    }
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = "Speaker Boost (Optional)",
                        style = MaterialTheme.typography.bodyMedium,
                        color = VenomColors.TextPrimary
                    )
                    Switch(
                        checked = activeProfile.settings.useSpeakerBoost,
                        onCheckedChange = { checked ->
                            ElevenLabsRuntime.updateActiveProfileSettings(
                                activeProfile.settings.copy(useSpeakerBoost = checked)
                            )
                        }
                    )
                }

                Spacer(modifier = Modifier.height(10.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Button(
                        onClick = { ElevenLabsRuntime.runTestSynthesisAndValidate() },
                        enabled = state.runtime.hasKey && !state.isLiveSessionActive && !state.isValidatingVoice,
                        modifier = Modifier.weight(1f),
                        colors = ButtonDefaults.buttonColors(containerColor = VenomColors.EmeraldAccent)
                    ) {
                        if (state.isValidatingVoice) {
                            CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp, color = Color.White)
                        } else {
                            Icon(
                                painter = painterResource(id = R.drawable.ic_pomodoro_play),
                                contentDescription = null,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = if (state.isLiveSessionActive) "Disabled in Live" else "Test Synthesis (Uses Credits)",
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    if (state.isPreviewPlaying) {
                        OutlinedButton(onClick = { ElevenLabsRuntime.stopPreviewPlayback() }) {
                            Icon(
                                painter = painterResource(id = R.drawable.ic_stop_squircle),
                                contentDescription = "Stop preview",
                                modifier = Modifier.size(16.dp)
                            )
                        }
                    }
                }
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = "A voice is marked Validated only after test synthesis succeeds with the chosen model (uses ElevenLabs credits). Disabled while a live session is active.",
                    style = MaterialTheme.typography.bodySmall,
                    color = VenomColors.TextSecondary
                )
            }
        }

        // 7. Manual Voice ID Lookup & My Voices List
        GlassCard(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = "My Voices & Voice ID",
                    style = MaterialTheme.typography.titleMedium,
                    color = VenomColors.TextPrimary,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.weight(1f)
                )
                OutlinedButton(
                    onClick = { ElevenLabsRuntime.fetchMyVoices() },
                    enabled = state.runtime.hasKey && !state.isLoadingVoices
                ) {
                    if (state.isLoadingVoices) {
                        CircularProgressIndicator(modifier = Modifier.size(14.dp), strokeWidth = 2.dp)
                    } else {
                        Icon(
                            painter = painterResource(id = R.drawable.ic_refresh),
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("Load")
                }
            }
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = "Loads voices from your ElevenLabs account (GET /v1/voices), not the public Voice Library.",
                style = MaterialTheme.typography.bodySmall,
                color = VenomColors.TextSecondary
            )
            Spacer(modifier = Modifier.height(8.dp))

            OutlinedTextField(
                value = manualVoiceId,
                onValueChange = { manualVoiceId = it.trim() },
                modifier = Modifier.fillMaxWidth(),
                singleLine = true,
                label = { Text("Manual Voice ID") },
                placeholder = { Text("Paste ElevenLabs voice ID") },
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = VenomColors.CyanAccent,
                    unfocusedBorderColor = VenomColors.GlassBorderSubtle,
                    focusedTextColor = VenomColors.TextPrimary,
                    unfocusedTextColor = VenomColors.TextPrimary
                )
            )
            Spacer(modifier = Modifier.height(8.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedButton(
                    onClick = { ElevenLabsRuntime.lookupVoiceById(manualVoiceId) },
                    enabled = state.runtime.hasKey && manualVoiceId.isNotBlank() && !state.isValidatingVoice,
                    modifier = Modifier.weight(1f)
                ) {
                    Text("Lookup ID", maxLines = 1)
                }
                Button(
                    onClick = {
                        val lookup = state.lastLookedUpVoice?.takeIf { it.voiceId == manualVoiceId }
                        val resolvedName = lookup?.name.orEmpty()
                        if (activeProfile != null) {
                            ElevenLabsRuntime.updateActiveProfileVoice(manualVoiceId, resolvedName)
                        } else {
                            ElevenLabsRuntime.addProfile(
                                name = resolvedName.ifBlank { "Custom Voice" },
                                voiceId = manualVoiceId,
                                voiceName = resolvedName,
                                modelId = ElevenLabsModelWhitelist.DEFAULT_MODEL_ID
                            )
                        }
                    },
                    enabled = manualVoiceId.isNotBlank() && state.runtime.accountScopeLabel == "signed_in",
                    modifier = Modifier.weight(1f)
                ) {
                    Text(if (activeProfile != null) "Use on Profile" else "Create Profile", maxLines = 1)
                }
            }

            state.lastLookedUpVoice?.let { found ->
                Spacer(modifier = Modifier.height(8.dp))
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(VenomColors.EmeraldAccent.copy(alpha = 0.12f))
                        .padding(10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = found.name,
                            style = MaterialTheme.typography.bodyMedium,
                            color = VenomColors.TextPrimary,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            text = "${found.voiceId} · ${found.category.ifBlank { "account voice" }}",
                            style = MaterialTheme.typography.bodySmall,
                            color = VenomColors.TextSecondary
                        )
                    }
                    if (!found.previewUrl.isNullOrBlank()) {
                        OutlinedButton(
                            onClick = { ElevenLabsRuntime.playPreviewUrl(found.previewUrl) },
                            enabled = !state.isLiveSessionActive
                        ) {
                            Text("Preview", maxLines = 1)
                        }
                    }
                }
            }

            if (state.myVoices.isNotEmpty()) {
                Spacer(modifier = Modifier.height(10.dp))
                state.myVoices.forEach { voice ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 4.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(VenomColors.GlassFillStrong)
                            .border(1.dp, VenomColors.GlassBorderSubtle, RoundedCornerShape(12.dp))
                            .padding(horizontal = 10.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = voice.name,
                                style = MaterialTheme.typography.bodyMedium,
                                color = VenomColors.TextPrimary,
                                fontWeight = FontWeight.Medium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = buildString {
                                    append(voice.category.ifBlank { "voice" })
                                    if (voice.labelsSummary.isNotBlank()) append(" · ").append(voice.labelsSummary)
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = VenomColors.TextSecondary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        if (!voice.previewUrl.isNullOrBlank()) {
                            IconButton(
                                onClick = { ElevenLabsRuntime.playPreviewUrl(voice.previewUrl) },
                                enabled = !state.isLiveSessionActive
                            ) {
                                Icon(
                                    painter = painterResource(id = R.drawable.ic_pomodoro_play),
                                    contentDescription = "Preview voice sample",
                                    tint = if (state.isLiveSessionActive) VenomColors.TextSecondary else VenomColors.CyanAccent,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                        TextButton(onClick = {
                            manualVoiceId = voice.voiceId
                            if (activeProfile != null) {
                                ElevenLabsRuntime.updateActiveProfileVoice(voice.voiceId, voice.name)
                            } else {
                                ElevenLabsRuntime.addProfile(
                                    name = voice.name,
                                    voiceId = voice.voiceId,
                                    voiceName = voice.name,
                                    modelId = ElevenLabsModelWhitelist.DEFAULT_MODEL_ID
                                )
                            }
                        }) {
                            Text("Select")
                        }
                    }
                }
            }
        }
    }

    if (showAddProfileDialog) {
        AlertDialog(
            onDismissRequest = { showAddProfileDialog = false },
            title = { Text("Add ElevenLabs Profile") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = newProfileName,
                        onValueChange = { newProfileName = it },
                        singleLine = true,
                        label = { Text("Profile Name") }
                    )
                    OutlinedTextField(
                        value = newProfileVoiceId,
                        onValueChange = { newProfileVoiceId = it.trim() },
                        singleLine = true,
                        label = { Text("Voice ID") }
                    )
                }
            },
            confirmButton = {
                Button(onClick = {
                    ElevenLabsRuntime.addProfile(
                        name = newProfileName,
                        voiceId = newProfileVoiceId,
                        voiceName = "",
                        modelId = ElevenLabsModelWhitelist.DEFAULT_MODEL_ID
                    )
                    showAddProfileDialog = false
                }) { Text("Save") }
            },
            dismissButton = {
                TextButton(onClick = { showAddProfileDialog = false }) { Text("Cancel") }
            }
        )
    }

    renameTarget?.let { target ->
        AlertDialog(
            onDismissRequest = { renameTarget = null },
            title = { Text("Rename Profile") },
            text = {
                OutlinedTextField(
                    value = renameInput,
                    onValueChange = { renameInput = it },
                    singleLine = true,
                    label = { Text("New Name") }
                )
            },
            confirmButton = {
                Button(onClick = {
                    ElevenLabsRuntime.renameProfile(target.id, renameInput)
                    renameTarget = null
                }) { Text("Rename") }
            },
            dismissButton = {
                TextButton(onClick = { renameTarget = null }) { Text("Cancel") }
            }
        )
    }

    deleteTarget?.let { target ->
        val isActive = target.id == state.config.activeProfileId
        AlertDialog(
            onDismissRequest = { deleteTarget = null },
            title = { Text("Delete Profile") },
            text = {
                Text(
                    if (isActive) {
                        "Delete active profile '${target.name}'? This will turn ElevenLabs voice OFF."
                    } else {
                        "Delete profile '${target.name}'?"
                    }
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        ElevenLabsRuntime.deleteProfile(target.id)
                        deleteTarget = null
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = VenomColors.CrimsonAccent)
                ) { Text("Delete") }
            },
            dismissButton = {
                TextButton(onClick = { deleteTarget = null }) { Text("Cancel") }
            }
        )
    }
}

@Composable
private fun VoiceSettingSlider(
    label: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    onValueChangeFinished: (Float) -> Unit
) {
    var draft by remember(value) { mutableFloatStateOf(value.coerceIn(range.start, range.endInclusive)) }
    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(text = label, style = MaterialTheme.typography.bodySmall, color = VenomColors.TextPrimary)
            Text(
                text = String.format(Locale.US, "%.2f", draft),
                style = MaterialTheme.typography.bodySmall,
                color = VenomColors.CyanAccent,
                fontWeight = FontWeight.SemiBold
            )
        }
        Slider(
            value = draft,
            onValueChange = { draft = it },
            valueRange = range,
            onValueChangeFinished = { onValueChangeFinished(draft) },
            colors = SliderDefaults.colors(
                thumbColor = VenomColors.CyanAccent,
                activeTrackColor = VenomColors.CyanAccent
            )
        )
    }
}
