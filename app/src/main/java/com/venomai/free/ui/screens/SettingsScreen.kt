package com.venomai.free.ui.screens

import android.content.Intent
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.venomai.free.BuildConfig
import com.venomai.free.R
import com.venomai.free.config.DeveloperIdentity
import com.venomai.free.data.model.AppScreen
import com.venomai.free.data.model.OrbStyle
import com.venomai.free.data.model.VenomGenderOption
import com.venomai.free.data.model.VenomLanguageCatalog
import com.venomai.free.data.model.VenomSettings
import com.venomai.free.data.model.VenomUiState
import com.venomai.free.data.tools.VenomAccessibilityService
import com.venomai.free.data.tools.VenomNotificationListenerService
import com.venomai.free.ui.components.GlassCard
import com.venomai.free.ui.haptics.HapticStyle
import com.venomai.free.ui.haptics.VenomHaptics
import com.venomai.free.ui.theme.VenomColors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private data class SettingsCategoryMeta(
    val id: String,
    val title: String,
    val subtitle: String,
    val iconRes: Int,
    val accent: Color,
    val badge: String
)

@Composable
fun SettingsScreen(
    uiState: VenomUiState,
    onBack: () -> Unit,
    onNavigateSection: (AppScreen) -> Unit,
    onUpdateSettings: (String, (VenomSettings) -> VenomSettings) -> Unit
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    var refreshTick by remember { mutableIntStateOf(0) }
    val selectedCategoryId = VenomCategoryHubState.settingsCategoryId

    DisposableEffect(lifecycleOwner) {
        val obs = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) refreshTick++
        }
        lifecycleOwner.lifecycle.addObserver(obs)
        onDispose { lifecycleOwner.lifecycle.removeObserver(obs) }
    }

    val view = LocalView.current
    val hapticsEnabled by VenomHaptics.enabledFlow.collectAsState()
    var accessibilityOn by remember { mutableStateOf(false) }
    var notificationAccessOn by remember { mutableStateOf(false) }

    LaunchedEffect(refreshTick) {
        val statusPair = withContext(Dispatchers.IO) {
            VenomHaptics.init(context)
            Pair(
                VenomAccessibilityService.isServiceEnabled(context),
                VenomNotificationListenerService.isNotificationAccessEnabled(context)
            )
        }
        accessibilityOn = statusPair.first
        notificationAccessOn = statusPair.second
    }

    val categories = listOf(
        SettingsCategoryMeta(
            id = "ai_brain_persona",
            title = "AI Brain & Persona",
            subtitle = "Language, Profile, Instructions, Girlfriend, Memories, Prompt & Brain",
            iconRes = R.drawable.ic_layers,
            accent = VenomColors.VioletAccent,
            badge = "7 ITEMS"
        ),
        SettingsCategoryMeta(
            id = "live_voice_audio",
            title = "Live Voice & Audio",
            subtitle = "Vision AI, Chat Models, Overlay, Voice Studio, ElevenLabs Studio & Speed",
            iconRes = R.drawable.ic_speaker,
            accent = VenomColors.CyanAccent,
            badge = "9 ITEMS"
        ),
        SettingsCategoryMeta(
            id = "screen_vision_display",
            title = "Screen Vision & Display",
            subtitle = "Haptic Feedback, Vision Control, Glow Studio & Customization",
            iconRes = R.drawable.ic_eye,
            accent = VenomColors.EmeraldAccent,
            badge = "4 ITEMS"
        ),
        SettingsCategoryMeta(
            id = "automation_triggers",
            title = "Automation & Triggers",
            subtitle = "Accessibility, Notifications, Install Monitor & Daily Briefing",
            iconRes = R.drawable.ic_bolt,
            accent = VenomColors.AmberAccent,
            badge = "4 ITEMS"
        ),
        SettingsCategoryMeta(
            id = "comms_social_bots",
            title = "Comms & Social Bots",
            subtitle = "Native Accessibility voice notes with Venom AI HD voice",
            iconRes = R.drawable.ic_send,
            accent = VenomColors.EmeraldAccent,
            badge = "1 ITEM"
        ),
        SettingsCategoryMeta(
            id = "security_privacy",
            title = "Security & Privacy",
            subtitle = "Owner Voice ID biometric lock & Permission Manager",
            iconRes = R.drawable.ic_shield,
            accent = VenomColors.CrimsonAccent,
            badge = "2 ITEMS"
        ),
        SettingsCategoryMeta(
            id = "power_labs_studios",
            title = "Power Labs & Studios",
            subtitle = "Image Generate Studio providers for voice image generation",
            iconRes = R.drawable.ic_spark,
            accent = Color(0xFFFFD54F),
            badge = "1 ITEM"
        ),
        SettingsCategoryMeta(
            id = "history_data_backup",
            title = "History, Data & Backup",
            subtitle = "Safe .json Backup & Restore with merge-only protection",
            iconRes = R.drawable.ic_history,
            accent = VenomColors.EmeraldAccent,
            badge = "1 ITEM"
        ),
        SettingsCategoryMeta(
            id = "system_keys_plans",
            title = "System, Keys & Plans",
            subtitle = "API Key, Plans, Logs, Thermal Guard, Updates & About",
            iconRes = R.drawable.ic_key,
            accent = VenomColors.AmberAccent,
            badge = "6 ITEMS"
        )
    )

    val activeCategory = categories.firstOrNull { it.id == selectedCategoryId }

    BackHandler(enabled = activeCategory != null) {
        VenomCategoryHubState.returnToSettingsHub()
    }

    androidx.compose.runtime.key(activeCategory?.id ?: "settings_hub_root") {
    SectionScaffold(
        title = activeCategory?.title ?: "Settings",
        subtitle = activeCategory?.subtitle ?: "Configure voice, API key, memory & automation",
        onBack = if (activeCategory != null) {
            { VenomCategoryHubState.returnToSettingsHub() }
        } else {
            onBack
        },
        smoothReturnToTop = activeCategory == null && VenomCategoryHubState.pendingSettingsSmoothTop,
        onSmoothReturnHandled = { VenomCategoryHubState.pendingSettingsSmoothTop = false }
    ) {
        if (activeCategory == null) {
            categories.forEach { category ->
                SectionNavCard(
                    iconRes = category.iconRes,
                    accent = category.accent,
                    title = category.title,
                    subtitle = category.subtitle,
                    badge = category.badge,
                    onClick = { VenomCategoryHubState.settingsCategoryId = category.id }
                )
            }
        } else {
            when (activeCategory.id) {
                "ai_brain_persona" -> {
                    val activeLang = VenomLanguageCatalog.getOrDefault(uiState.settings.preferredLanguageId)
                    val activeVenomGender = VenomGenderOption.fromId(uiState.settings.venomGender)
                    SectionNavCard(
                        iconRes = R.drawable.ic_waveform,
                        accent = VenomColors.CyanAccent,
                        title = "Identity & Language Studio",
                        subtitle = "User Gender (${uiState.userProfile.gender.ifBlank { "Set" }}) • Venom (${activeVenomGender.label}) • ${activeLang.name} + 108+ languages.",
                        badge = "108 LANG",
                        onClick = { onNavigateSection(AppScreen.IdentityLanguageStudioSection) }
                    )

                    SectionNavCard(
                        iconRes = R.drawable.ic_info,
                        accent = VenomColors.EmeraldAccent,
                        title = "Personal Information",
                        subtitle = "Optional private profile (${uiState.userProfile.savedFieldCount()} / 7 saved) — edit or delete anytime.",
                        badge = "PROFILE",
                        onClick = { onNavigateSection(AppScreen.PersonalInfoSection) }
                    )

                    SectionNavCard(
                        iconRes = R.drawable.ic_layers,
                        accent = VenomColors.VioletAccent,
                        title = "Custom Instructions",
                        subtitle = if (uiState.customInstructions.isActive()) {
                            "Active (${uiState.customInstructions.characterCount()} / 2500 chars) across Chat & Live."
                        } else {
                            "Global preferences for AI Chat & Gemini Live (max 2500 chars)."
                        },
                        badge = "2500",
                        onClick = { onNavigateSection(AppScreen.CustomInstructionsSection) }
                    )

                    SectionNavCard(
                        iconRes = R.drawable.ic_spark,
                        accent = if (uiState.girlfriendMode.enabled) VenomColors.CrimsonAccent else VenomColors.VioletAccent,
                        title = "Girlfriend Mode",
                        subtitle = if (uiState.girlfriendMode.enabled) {
                            "ON • ${uiState.girlfriendMode.companionName} (${uiState.girlfriendMode.femaleVoiceId}, ${uiState.girlfriendMode.conversationLanguage})."
                        } else {
                            "OFF • Warm AI companion mode with verified female-only voices."
                        },
                        badge = if (uiState.girlfriendMode.enabled) "ON" else "OFF",
                        onClick = { onNavigateSection(AppScreen.GirlfriendModeSection) }
                    )

                    SectionNavCard(
                        iconRes = R.drawable.ic_spark,
                        accent = VenomColors.CyanAccent,
                        title = "Memories",
                        subtitle = "View and delete saved long-term facts remembered about you.",
                        badge = "${uiState.memories.size} SAVED",
                        onClick = { onNavigateSection(AppScreen.MemoriesSection) }
                    )

                    SectionNavCard(
                        iconRes = R.drawable.ic_layers,
                        accent = VenomColors.VioletAccent,
                        title = "Persona & System Prompt",
                        subtitle = "Customize how your assistant speaks and behaves.",
                        badge = "PROMPT",
                        onClick = { onNavigateSection(AppScreen.PersonaSection) }
                    )

                    val brainCfg = remember(refreshTick) {
                        com.venomai.free.brain.advance.AdvanceBrainRuntime.store(context).loadConfig()
                    }
                    SectionNavCard(
                        iconRes = R.drawable.ic_bolt,
                        accent = if (brainCfg.enabled) VenomColors.CyanAccent else VenomColors.VioletAccent,
                        title = "Advance Venom Brain",
                        subtitle = "Full-screen studio: autonomous speech, live reactions & 4-layer self-learning.",
                        badge = if (brainCfg.enabled) "ON · ${brainCfg.silenceIntervalSeconds}s" else "OPEN",
                        onClick = { onNavigateSection(AppScreen.AdvanceBrainSection) }
                    )
                }

                "live_voice_audio" -> {
                    val visionCfg = uiState.chatVisionConfig
                    SectionNavCard(
                        iconRes = R.drawable.ic_spark,
                        accent = if (visionCfg.hasApiKey()) VenomColors.CyanAccent else VenomColors.AmberAccent,
                        title = "Chat Image Vision AI",
                        subtitle = "Dedicated image analyzer (${visionCfg.provider.displayName}).",
                        badge = if (visionCfg.hasApiKey()) "VISION" else "SETUP",
                        onClick = { onNavigateSection(AppScreen.ChatVisionSection) }
                    )

                    SectionNavCard(
                        iconRes = R.drawable.ic_chat,
                        accent = VenomColors.CyanAccent,
                        title = "Transcript Chat Models",
                        subtitle = "Configure Live Transcript text-chat primary model, live fetch & fallback chain.",
                        badge = "CHAT AI",
                        onClick = { onNavigateSection(AppScreen.TranscriptChatModelSection) }
                    )

                    SectionNavCard(
                        iconRes = R.drawable.ic_waveform,
                        accent = VenomColors.CyanAccent,
                        title = "Voice Overlay",
                        subtitle = "Wake-word bottom sheet styles (1 Free + 10 PRO), animations & controls.",
                        badge = "11 STYLES",
                        onClick = { onNavigateSection(AppScreen.VoiceOverlaySection) }
                    )

                    SectionNavCard(
                        iconRes = R.drawable.ic_speaker,
                        accent = VenomColors.CyanAccent,
                        title = "Voice Studio",
                        subtitle = "Verified Male & Female Gemini Live voices — active: ${uiState.settings.voiceName}.",
                        badge = "8 VOICES",
                        onClick = { onNavigateSection(AppScreen.VoiceStudioSection) }
                    )

                    SectionNavCard(
                        iconRes = R.drawable.ic_waveform,
                        accent = VenomColors.EmeraldAccent,
                        title = "ElevenLabs Studio",
                        subtitle = "Optional ElevenLabs output voice for main Gemini Live session (pcm_24000).",
                        badge = "BYOK",
                        onClick = { onNavigateSection(AppScreen.ElevenLabsStudioSection) }
                    )

                    SectionNavCard(
                        iconRes = R.drawable.ic_speaker,
                        accent = VenomColors.VioletAccent,
                        title = "Voice & Loudspeaker",
                        subtitle = "Choose voice (${uiState.settings.voiceName}), accent (${uiState.settings.languageCode}) & speaker routing.",
                        badge = uiState.settings.voiceName.uppercase(),
                        onClick = { onNavigateSection(AppScreen.VoiceAudioSection) }
                    )

                    SectionNavCard(
                        iconRes = R.drawable.ic_spark,
                        accent = VenomColors.CyanAccent,
                        title = "Wake Word Debug",
                        subtitle = "Live S1–S12 pipeline checks, Test Overlay, Test AI & Simulate Wake Word.",
                        badge = "DEBUG",
                        onClick = { onNavigateSection(AppScreen.WakeWordDebugSection) }
                    )

                    SectionNavCard(
                        iconRes = R.drawable.ic_waveform,
                        accent = VenomColors.VioletAccent,
                        title = "Voice Personality",
                        subtitle = "Choose Professional, Friendly, Funny, Calm, or Confident speaking style.",
                        badge = uiState.settings.voicePersonality.uppercase(),
                        onClick = { onNavigateSection(AppScreen.VoicePersonalitySection) }
                    )

                    SectionNavCard(
                        iconRes = R.drawable.ic_bolt,
                        accent = VenomColors.CyanAccent,
                        title = "Live Models & Speed",
                        subtitle = "Switch Gemini Live models and adjust ${uiState.settings.vadSilenceMs}ms VAD latency.",
                        badge = uiState.settings.modelId,
                        onClick = { onNavigateSection(AppScreen.ModelsSection) }
                    )
                }

                "screen_vision_display" -> {
                    GlassCard(
                        modifier = Modifier.fillMaxWidth(),
                        borderAccent = if (hapticsEnabled) VenomColors.CyanAccent.copy(alpha = 0.55f) else VenomColors.GlassBorder
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Icon(
                                painter = painterResource(id = R.drawable.ic_waveform),
                                contentDescription = "Haptic Feedback",
                                tint = if (hapticsEnabled) VenomColors.CyanAccent else VenomColors.TextSecondary,
                                modifier = Modifier.size(22.dp)
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Haptic Feedback",
                                    style = MaterialTheme.typography.titleMedium,
                                    color = VenomColors.TextPrimary,
                                    fontWeight = FontWeight.SemiBold
                                )
                                Text(
                                    text = if (hapticsEnabled) {
                                        "Crisp micro-taps on tabs, Orb, switches & actions"
                                    } else {
                                        "Tactile vibration disabled across the app"
                                    },
                                    style = MaterialTheme.typography.bodySmall,
                                    color = VenomColors.TextSecondary
                                )
                            }
                            Switch(
                                checked = hapticsEnabled,
                                onCheckedChange = { enabled ->
                                    VenomHaptics.setEnabled(context, enabled)
                                    if (enabled) {
                                        VenomHaptics.perform(view, HapticStyle.CONFIRM)
                                    }
                                },
                                colors = SwitchDefaults.colors(
                                    checkedThumbColor = Color.White,
                                    checkedTrackColor = VenomColors.CyanAccent
                                )
                            )
                        }
                    }

                    val visionBadge = when {
                        uiState.isScreenVisionActive && !uiState.screenVisionPausedSensitiveApp.isNullOrBlank() -> "PAUSED"
                        uiState.isScreenVisionActive -> "ACTIVE"
                        uiState.settings.screenVisionAutoStartOnLaunch -> "AUTO ON"
                        else -> "OFF"
                    }
                    SectionNavCard(
                        iconRes = R.drawable.ic_shield,
                        accent = VenomColors.CyanAccent,
                        title = "Screen Vision Control",
                        subtitle = "Quick Screen ON/OFF, Banking/UPI auto-pause & 4-side neon glow strict sync.",
                        badge = visionBadge,
                        onClick = { onNavigateSection(AppScreen.ScreenVisionControlSection) }
                    )

                    SectionNavCard(
                        iconRes = R.drawable.ic_eye,
                        accent = VenomColors.EmeraldAccent,
                        title = "Screen Vision Glow Studio",
                        subtitle = "20 FREE 4-side screen glow animations, corner radius, direction & custom multi-color gradients.",
                        badge = "20 FREE",
                        onClick = { onNavigateSection(AppScreen.ScreenVisionGlowStudioSection) }
                    )

                    SectionNavCard(
                        iconRes = R.drawable.ic_spark,
                        accent = VenomColors.VioletAccent,
                        title = "Customization",
                        subtitle = "${OrbStyle.entries.size} live ORB styles (${OrbStyle.freeOrbs.size} Free + ${OrbStyle.premiumOrbs.size} PRO) — active: ${OrbStyle.fromId(uiState.settings.orbStyleId).displayName}.",
                        badge = "30 ORBS",
                        onClick = { onNavigateSection(AppScreen.CustomizationSection) }
                    )
                }

                "automation_triggers" -> {
                    GlassCard(
                        modifier = Modifier.fillMaxWidth(),
                        borderAccent = if (accessibilityOn) VenomColors.EmeraldAccent.copy(alpha = 0.55f) else VenomColors.AmberAccent.copy(alpha = 0.6f)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "Accessibility Automation",
                                style = MaterialTheme.typography.titleMedium,
                                color = VenomColors.TextPrimary
                            )
                            Text(
                                text = if (accessibilityOn) "ON" else "OFF",
                                style = MaterialTheme.typography.labelLarge,
                                color = if (accessibilityOn) VenomColors.EmeraldAccent else VenomColors.AmberAccent,
                                fontWeight = FontWeight.Bold
                            )
                        }
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = "Enables automatic WhatsApp Send and YouTube first-video auto-play.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = VenomColors.TextSecondary
                        )
                        Spacer(modifier = Modifier.height(10.dp))
                        OutlinedButton(
                            onClick = {
                                val intent = Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS).apply {
                                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                }
                                try { context.startActivity(intent) } catch (_: Exception) {}
                            },
                            modifier = Modifier.fillMaxWidth(),
                            border = BorderStroke(
                                1.dp,
                                if (accessibilityOn) VenomColors.EmeraldAccent else VenomColors.AmberAccent
                            ),
                            shape = RoundedCornerShape(14.dp)
                        ) {
                            Text(
                                text = if (accessibilityOn) "Manage Accessibility Service" else "Enable Accessibility Service",
                                color = VenomColors.TextPrimary
                            )
                        }
                    }

                    GlassCard(
                        modifier = Modifier.fillMaxWidth(),
                        borderAccent = if (notificationAccessOn) VenomColors.EmeraldAccent.copy(alpha = 0.55f) else VenomColors.AmberAccent.copy(alpha = 0.6f)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "Notification Access",
                                style = MaterialTheme.typography.titleMedium,
                                color = VenomColors.TextPrimary
                            )
                            Text(
                                text = if (notificationAccessOn) "ON" else "OFF",
                                style = MaterialTheme.typography.labelLarge,
                                color = if (notificationAccessOn) VenomColors.EmeraldAccent else VenomColors.AmberAccent,
                                fontWeight = FontWeight.Bold
                            )
                        }
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = "Allows Venom Ai to read your 10 most recent notifications when asked (in-memory only).",
                            style = MaterialTheme.typography.bodyMedium,
                            color = VenomColors.TextSecondary
                        )
                        Spacer(modifier = Modifier.height(10.dp))
                        OutlinedButton(
                            onClick = {
                                val intent = Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS).apply {
                                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                }
                                try { context.startActivity(intent) } catch (_: Exception) {}
                            },
                            modifier = Modifier.fillMaxWidth(),
                            border = BorderStroke(
                                1.dp,
                                if (notificationAccessOn) VenomColors.EmeraldAccent else VenomColors.AmberAccent
                            ),
                            shape = RoundedCornerShape(14.dp)
                        ) {
                            Text(
                                text = if (notificationAccessOn) "Manage Notification Access" else "Enable Notification Access",
                                color = VenomColors.TextPrimary
                            )
                        }
                    }

                    SectionNavCard(
                        iconRes = R.drawable.ic_install,
                        accent = VenomColors.EmeraldAccent,
                        title = "App Install & Uninstall",
                        subtitle = "Gemini Live install/uninstall alerts, Play Store Auto-Tap & recent 10 log.",
                        badge = if (uiState.settings.appInstallMonitorEnabled) "ACTIVE" else "OFF",
                        onClick = { onNavigateSection(AppScreen.AppInstallMonitorSection) }
                    )

                    SectionNavCard(
                        iconRes = R.drawable.ic_document,
                        accent = VenomColors.CyanAccent,
                        title = "Productivity & Daily Briefing",
                        subtitle = "Calendar agenda, Morning Briefing, Pomodoro coach, voice reminders & summary docs.",
                        badge = "5 TOOLS",
                        onClick = { onNavigateSection(AppScreen.ProductivitySection) }
                    )
                }

                "comms_social_bots" -> {
                    SectionNavCard(
                        iconRes = R.drawable.ic_speaker,
                        accent = VenomColors.EmeraldAccent,
                        title = "AI Voice Note Studio",
                        subtitle = "WhatsApp mic-hold voice messages spoken by Venom AI (PRO / MAX).",
                        badge = "PRO",
                        onClick = { onNavigateSection(AppScreen.WhatsAppVoiceNoteSection) }
                    )
                }

                "security_privacy" -> {
                    SectionNavCard(
                        iconRes = R.drawable.ic_shield,
                        accent = VenomColors.EmeraldAccent,
                        title = "Owner Voice ID",
                        subtitle = when {
                            !uiState.currentEntitlements().ownerVoiceIdAllowed -> "PRO / MAX Exclusive • Biometric speaker lock & anti-TV filter."
                            uiState.ownerVoiceConfig.isEffectivelyLocked(uiState.enrolledOwners.size) ->
                                "LOCKED • ${uiState.enrolledOwners.size} owner(s) • ${uiState.ownerVoiceConfig.strictness.label}"
                            uiState.ownerVoiceConfig.isTemporarilyPaused() -> "PAUSED (15m) • Tap to resume Owner Voice Lock."
                            else -> "OFF • Enroll your voice so Venom only obeys you."
                        },
                        badge = when {
                            !uiState.currentEntitlements().ownerVoiceIdAllowed -> "PRO"
                            uiState.ownerVoiceConfig.isEffectivelyLocked(uiState.enrolledOwners.size) -> "LOCKED"
                            else -> "OPEN"
                        },
                        onClick = { onNavigateSection(AppScreen.OwnerVoiceIdSection) }
                    )

                    SectionNavCard(
                        iconRes = R.drawable.ic_shield,
                        accent = VenomColors.EmeraldAccent,
                        title = "Permission Manager",
                        subtitle = "Manage Mic, Notifications, Contacts, APK Installer & Accessibility.",
                        badge = "PERMS",
                        onClick = { onNavigateSection(AppScreen.PermissionsSection) }
                    )
                }

                "power_labs_studios" -> {
                    SectionNavCard(
                        iconRes = R.drawable.ic_spark,
                        accent = VenomColors.VioletAccent,
                        title = "Image Generate Studio",
                        subtitle = "Choose ChatGPT, Gemini, Custom App, or Tasks Tab API for voice image generation.",
                        badge = "IMAGE GEN",
                        onClick = { onNavigateSection(AppScreen.ImageGenerateSection) }
                    )
                }

                "history_data_backup" -> {
                    SectionNavCard(
                        iconRes = R.drawable.ic_shield,
                        accent = VenomColors.EmeraldAccent,
                        title = "Backup & Restore",
                        subtitle = "Safe .json export (${uiState.memories.size} memories • ${uiState.transcripts.size} chats • ${uiState.favoriteContacts.size} contacts) & merge-only restore.",
                        badge = "JSON",
                        onClick = { onNavigateSection(AppScreen.BackupRestoreSection) }
                    )
                }

                "system_keys_plans" -> {
                    val keyBadge = if (uiState.settings.hasApiKey) {
                        "••••${uiState.settings.apiKey.takeLast(4)}"
                    } else {
                        "SETUP"
                    }
                    SectionNavCard(
                        iconRes = R.drawable.ic_key,
                        accent = if (uiState.settings.hasApiKey) VenomColors.EmeraldAccent else VenomColors.AmberAccent,
                        title = "Gemini API Key",
                        subtitle = "Hidden as password with last 4 chars only; never printed in logs.",
                        badge = keyBadge,
                        onClick = { onNavigateSection(AppScreen.ApiKeySection) }
                    )

                    val isAdminPlan = uiState.licenseState.isAdminLicense() || uiState.currentEntitlements().isAdminUnlimited
                    SectionNavCard(
                        iconRes = R.drawable.ic_key,
                        accent = VenomColors.EmeraldAccent,
                        title = "Plans & License",
                        subtitle = if (isAdminPlan) {
                            "Plan: Admin Unlimited (Lifetime) • Full unrestricted owner access."
                        } else {
                            "Plan: ${uiState.licenseState.planTier.label} (${uiState.licenseState.status.name}) • Free/Pro/Max & support."
                        },
                        badge = if (isAdminPlan) "ADMIN" else uiState.licenseState.planTier.name,
                        onClick = { onNavigateSection(AppScreen.PlansLicenseSection) }
                    )

                    SectionNavCard(
                        iconRes = R.drawable.ic_info,
                        accent = VenomColors.CyanAccent,
                        title = "Logs & Diagnostics",
                        subtitle = "Inspect connection, audio & tool execution logs (API key redacted).",
                        badge = "${uiState.logs.size} LOGS",
                        onClick = { onNavigateSection(AppScreen.LogsSection) }
                    )

                    SectionNavCard(
                        iconRes = R.drawable.ic_bolt,
                        accent = VenomColors.AmberAccent,
                        title = "Thermal & Cooling Guard",
                        subtitle = "Live °C sensor, ${uiState.settings.thermalWarningCelsius}°C/${uiState.settings.thermalAutoCoolCelsius}°C thresholds, auto-cool & Gemini alerts.",
                        badge = if (uiState.settings.thermalGuardEnabled) "${uiState.settings.thermalAutoCoolCelsius}°C" else "OFF",
                        onClick = { onNavigateSection(AppScreen.ThermalCoolingSection) }
                    )

                    SectionNavCard(
                        iconRes = R.drawable.ic_update,
                        accent = VenomColors.AmberAccent,
                        title = "Software Updates & Reset",
                        subtitle = "Check GitHub Releases for forced OTA updates or clear local data.",
                        badge = "v${BuildConfig.VERSION_NAME}",
                        onClick = { onNavigateSection(AppScreen.UpdatesSection) }
                    )

                    SectionNavCard(
                        iconRes = R.drawable.venom_official_logo,
                        accent = VenomColors.EmeraldAccent,
                        title = "About ${DeveloperIdentity.APP_NAME}",
                        subtitle = "Created & Developed by ${DeveloperIdentity.DEVELOPER_NAME} (${DeveloperIdentity.DEVELOPER_DISPLAY_ROLE}).",
                        badge = "ABOUT",
                        preserveIconColors = true,
                        onClick = { onNavigateSection(AppScreen.AboutSection) }
                    )
                }
            }
        }
    }
    }
}