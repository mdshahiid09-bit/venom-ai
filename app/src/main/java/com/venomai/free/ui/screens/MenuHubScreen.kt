package com.venomai.free.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.venomai.free.BuildConfig
import com.venomai.free.R
import com.venomai.free.data.model.AppScreen
import com.venomai.free.data.model.OrbStyle
import com.venomai.free.data.model.VenomGenderOption
import com.venomai.free.data.model.VenomLanguageCatalog
import com.venomai.free.data.model.VenomUiState
import com.venomai.free.ui.components.VenomSectionHeroBanner
import com.venomai.free.ui.theme.VenomColors

private data class MenuHubCategoryMeta(
    val id: String,
    val title: String,
    val subtitle: String,
    val iconRes: Int,
    val accent: Color,
    val badge: String
)

@Composable
fun MenuHubScreen(
    uiState: VenomUiState,
    onBack: (() -> Unit)?,
    onNavigateSection: (AppScreen) -> Unit,
    onOpenChat: () -> Unit,
    isVerifiedMasterAdmin: Boolean = false,
    activeMoodBadge: String = "✨ Normal",
    telegramBadge: String = "PRO",
    extraBottomPadding: androidx.compose.ui.unit.Dp = 16.dp
) {
    val selectedCategoryId = VenomCategoryHubState.menuCategoryId

    val systemCount = if (isVerifiedMasterAdmin) 5 else 4
    val categories = listOf(
        MenuHubCategoryMeta(
            id = "ai_brain_persona",
            title = "AI Brain & Persona",
            subtitle = "Mood, Persona Studio, Rules, Instructions, Companion & Memories",
            iconRes = R.drawable.ic_layers,
            accent = VenomColors.VioletAccent,
            badge = "10 MODULES"
        ),
        MenuHubCategoryMeta(
            id = "live_voice_audio",
            title = "Live Voice & Audio",
            subtitle = "Voice Studio, Barge-In, Live Models, Telemetry & Loudspeaker",
            iconRes = R.drawable.ic_speaker,
            accent = VenomColors.CyanAccent,
            badge = "5 MODULES"
        ),
        MenuHubCategoryMeta(
            id = "screen_vision_display",
            title = "Screen Vision & Display",
            subtitle = "30 ORBs, UI/UX Design Studio, Glow Animations & Cinematic Intro",
            iconRes = R.drawable.ic_eye,
            accent = VenomColors.EmeraldAccent,
            badge = "4 MODULES"
        ),
        MenuHubCategoryMeta(
            id = "automation_triggers",
            title = "Automation & Triggers",
            subtitle = "Event Triggers, Scheduled Routines & Music / YouTube Media",
            iconRes = R.drawable.ic_bolt,
            accent = VenomColors.AmberAccent,
            badge = "2 MODULES"
        ),
        MenuHubCategoryMeta(
            id = "comms_social_bots",
            title = "Comms & Social Bots",
            subtitle = "Telegram, YouTube, AI Voice Notes, Contacts & Comms Studio",
            iconRes = R.drawable.ic_send,
            accent = VenomColors.CyanAccent,
            badge = "5 MODULES"
        ),
        MenuHubCategoryMeta(
            id = "security_privacy",
            title = "Security & Privacy",
            subtitle = "Caller Shield, AppLock, Voice ID, Face Lock & Permissions",
            iconRes = R.drawable.ic_shield,
            accent = VenomColors.CrimsonAccent,
            badge = "5 MODULES"
        ),
        MenuHubCategoryMeta(
            id = "power_labs_studios",
            title = "Power Labs & Studios",
            subtitle = "Venom Lab advanced power tools & Keyboard Studio",
            iconRes = R.drawable.ic_spark,
            accent = Color(0xFFFFD54F),
            badge = "1 MODULE"
        ),
        MenuHubCategoryMeta(
            id = "history_data_backup",
            title = "History, Data & Backup",
            subtitle = "Backup & Restore, Transcript Archive & Local Chat History",
            iconRes = R.drawable.ic_history,
            accent = VenomColors.EmeraldAccent,
            badge = "3 MODULES"
        ),
        MenuHubCategoryMeta(
            id = "system_keys_plans",
            title = "System, Keys & Plans",
            subtitle = if (isVerifiedMasterAdmin) {
                "Admin Center, Plans, Battery Saver, API Key & Updates"
            } else {
                "Plans & License, Battery Saver, API Key Vault & Updates"
            },
            iconRes = R.drawable.ic_key,
            accent = VenomColors.AmberAccent,
            badge = "$systemCount MODULES"
        )
    )

    val activeCategory = categories.firstOrNull { it.id == selectedCategoryId }

    BackHandler(enabled = activeCategory != null) {
        VenomCategoryHubState.returnToMenuHub()
    }

    val flags = uiState.rtdbState.snapshot.featureFlags
    val isAdminUnlimited = uiState.licenseState.isAdminLicense() || uiState.currentEntitlements().isAdminUnlimited

    androidx.compose.runtime.key(activeCategory?.id ?: "menu_hub_root") {
    SectionScaffold(
        title = activeCategory?.title ?: "Command Modules",
        subtitle = activeCategory?.subtitle ?: "Dedicated production sections & upgrade hub",
        onBack = if (activeCategory != null) {
            { VenomCategoryHubState.returnToMenuHub() }
        } else {
            onBack
        },
        extraBottomPadding = extraBottomPadding,
        smoothReturnToTop = activeCategory == null && VenomCategoryHubState.pendingMenuSmoothTop,
        onSmoothReturnHandled = { VenomCategoryHubState.pendingMenuSmoothTop = false }
    ) {
        if (activeCategory == null) {
            VenomSectionHeroBanner(
                imageRes = R.drawable.bg_menu_hub_hero_banner,
                badgeText = "NEURAL CORE",
                title = "Venom Command Hub",
                subtitle = "85+ real tools, live automation, voice & security modules.",
                accentColor = Color(0xFF38BDF8)
            )

            categories.forEach { category ->
                SectionNavCard(
                    iconRes = category.iconRes,
                    accent = category.accent,
                    title = category.title,
                    subtitle = category.subtitle,
                    badge = category.badge,
                    onClick = { VenomCategoryHubState.menuCategoryId = category.id }
                )
            }
        } else {
            when (activeCategory.id) {
                "ai_brain_persona" -> {
                    SectionNavCard(
                        iconRes = R.drawable.ic_spark,
                        accent = VenomColors.CyanAccent,
                        title = "Venom Mood",
                        subtitle = "25 built-in moods (6 Free + 19 PRO), Custom Mood Studio & Home shortcut chip.",
                        badge = activeMoodBadge,
                        onClick = { onNavigateSection(AppScreen.VenomMoodSection) }
                    )

                    SectionNavCard(
                        iconRes = R.drawable.ic_info,
                        accent = VenomColors.EmeraldAccent,
                        title = "Personal Information",
                        subtitle = "Optional local profile (${uiState.userProfile.savedFieldCount()} / 7 fields saved) for accurate AI recall.",
                        badge = "PROFILE",
                        onClick = { onNavigateSection(AppScreen.PersonalInfoSection) }
                    )

                    SectionNavCard(
                        iconRes = R.drawable.ic_layers,
                        accent = VenomColors.VioletAccent,
                        title = "Custom Instructions",
                        subtitle = if (uiState.customInstructions.isActive()) {
                            "Active global instructions (${uiState.customInstructions.characterCount()} / 2500 chars)."
                        } else {
                            "Set global AI preferences for Chat & Gemini Live (up to 2500 chars)."
                        },
                        badge = if (uiState.customInstructions.isActive()) "ACTIVE" else "GLOBAL",
                        onClick = { onNavigateSection(AppScreen.CustomInstructionsSection) }
                    )

                    val gfEnt = uiState.currentEntitlements()
                    SectionNavCard(
                        iconRes = R.drawable.ic_spark,
                        accent = if (uiState.girlfriendMode.enabled && gfEnt.girlfriendModeAllowed) VenomColors.CrimsonAccent else VenomColors.VioletAccent,
                        title = "Girlfriend Mode",
                        subtitle = if (!isAdminUnlimited && !flags.girlfriendModeEnabled) {
                            "Currently disabled globally by owner config."
                        } else if (!gfEnt.girlfriendModeAllowed) {
                            "Locked on Free plan — enable via Admin toggle or upgrade to PRO/MAX."
                        } else if (uiState.girlfriendMode.enabled) {
                            "Active: ${uiState.girlfriendMode.companionName} • ${uiState.girlfriendMode.femaleVoiceId} (Female) • ${uiState.girlfriendMode.conversationLanguage}."
                        } else if (gfEnt.dailyGirlfriendSecondsLimit > 0) {
                            val gfLimitTxt = com.venomai.free.data.model.PlanEntitlementEngine.formatMinutesShort(gfEnt.dailyGirlfriendSecondsLimit / 60)
                            "Free Limited Time ($gfLimitTxt/day active talk) — tap to customize & enable."
                        } else {
                            "Optional warm AI companion mode with verified female-only voices & Hinglish."
                        },
                        badge = if (!isAdminUnlimited && !flags.girlfriendModeEnabled) "OFFLINE" else if (!gfEnt.girlfriendModeAllowed) "LOCKED" else if (uiState.girlfriendMode.enabled) "ON" else "OFF",
                        onClick = { onNavigateSection(AppScreen.GirlfriendModeSection) }
                    )

                    val activeLang = VenomLanguageCatalog.getOrDefault(uiState.settings.preferredLanguageId)
                    val activeVenomGender = VenomGenderOption.fromId(uiState.settings.venomGender)
                    SectionNavCard(
                        iconRes = R.drawable.ic_waveform,
                        accent = VenomColors.CyanAccent,
                        title = "Identity & Language Studio",
                        subtitle = "User Gender (${uiState.userProfile.gender.ifBlank { "Set" }}) • Venom (${activeVenomGender.label}) • ${activeLang.name} & 108+ languages.",
                        badge = "108 LANG",
                        onClick = { onNavigateSection(AppScreen.IdentityLanguageStudioSection) }
                    )

                    SectionNavCard(
                        iconRes = R.drawable.ic_spark,
                        accent = VenomColors.CyanAccent,
                        title = "Mode & Voices",
                        subtitle = "Venom Swift / Soul / Deep Brain, Advanced Agentic & tap-to-preview Voices.",
                        badge = "BRAIN",
                        onClick = { onNavigateSection(AppScreen.ModeVoicesSection) }
                    )

                    SectionNavCard(
                        iconRes = R.drawable.ic_document,
                        accent = VenomColors.VioletAccent,
                        title = "Venom Rules",
                        subtitle = "Personal priority rules, voice auto-save ('ab se hamesha...') & instant restart.",
                        badge = "RULES",
                        onClick = { onNavigateSection(AppScreen.VenomRulesSection) }
                    )

                    SectionNavCard(
                        iconRes = R.drawable.ic_waveform,
                        accent = VenomColors.VioletAccent,
                        title = "Secret Settings",
                        subtitle = "Real Human Emotions Girlfriend Mode (Friendly / Romantic / Intense 18+).",
                        badge = "3-TIER",
                        onClick = { onNavigateSection(AppScreen.SecretSettingsSection) }
                    )

                    SectionNavCard(
                        iconRes = R.drawable.ic_spark,
                        accent = VenomColors.CyanAccent,
                        title = "Memories",
                        subtitle = "View or delete ${uiState.memories.size} saved user facts remembered across sessions.",
                        badge = "${uiState.memories.size} SAVED",
                        onClick = { onNavigateSection(AppScreen.MemoriesSection) }
                    )

                    SectionNavCard(
                        iconRes = R.drawable.ic_layers,
                        accent = VenomColors.CyanAccent,
                        title = "Persona Studio",
                        subtitle = "Switch between JARVIS Tactical, Ultra-Concise, Architect, or custom prompt.",
                        badge = "STUDIO",
                        onClick = { onNavigateSection(AppScreen.PersonaSection) }
                    )
                }

                "live_voice_audio" -> {
                    SectionNavCard(
                        iconRes = R.drawable.ic_speaker,
                        accent = VenomColors.CyanAccent,
                        title = "Voice Studio",
                        subtitle = if (isAdminUnlimited || flags.voiceStudioEnabled) {
                            "Verified Gemini Live Male & Female HD voices (${uiState.settings.voiceName} active)."
                        } else {
                            "Currently disabled by owner config."
                        },
                        badge = if (isAdminUnlimited || flags.voiceStudioEnabled) "8 VOICES" else "OFFLINE",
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
                        accent = VenomColors.EmeraldAccent,
                        title = "Interrupt & Barge-In",
                        subtitle = if (uiState.settings.bargeInEnabled) {
                            "Barge-In ON (${uiState.settings.bargeInSensitivity.label}) • Echo Guard ${if (uiState.settings.antiSelfInterruptGuardEnabled) "ON" else "OFF"}."
                        } else {
                            "Barge-In OFF (uninterrupted AI speech) • Manual Tap Interrupt ready."
                        },
                        badge = if (uiState.settings.bargeInEnabled) "BARGE-IN" else "LOCKED",
                        onClick = { onNavigateSection(AppScreen.InterruptBargeInSection) }
                    )

                    SectionNavCard(
                        iconRes = R.drawable.ic_bolt,
                        accent = VenomColors.CyanAccent,
                        title = "Live Audio Telemetry",
                        subtitle = "Real-time mic/speaker dB meters, WebSocket latency & hardware audio effects.",
                        badge = if (uiState.telemetry.handshakeLatencyMs > 0) "${uiState.telemetry.handshakeLatencyMs}ms" else "READY",
                        onClick = { onNavigateSection(AppScreen.TelemetrySection) }
                    )

                    SectionNavCard(
                        iconRes = R.drawable.ic_spark,
                        accent = VenomColors.EmeraldAccent,
                        title = "Live Models & Speed Engine",
                        subtitle = "Gemini 3.8 Live, Gemini 4 Live (3x Faster), 3.1 Flash & 2.5 Native Audio.",
                        badge = "${uiState.settings.vadSilenceMs}ms",
                        onClick = { onNavigateSection(AppScreen.ModelsSection) }
                    )

                    SectionNavCard(
                        iconRes = R.drawable.ic_speaker,
                        accent = VenomColors.VioletAccent,
                        title = "Voice, Accent & Loudspeaker",
                        subtitle = "Full-volume Loudspeaker routing, mic gain boost, voices & regional accents.",
                        badge = uiState.settings.voiceName.uppercase(),
                        onClick = { onNavigateSection(AppScreen.VoiceAudioSection) }
                    )
                }

                "screen_vision_display" -> {
                    SectionNavCard(
                        iconRes = R.drawable.ic_spark,
                        accent = VenomColors.VioletAccent,
                        title = "Customization",
                        subtitle = "Choose from ${OrbStyle.entries.size} live ORB styles (${OrbStyle.freeOrbs.size} Free + ${OrbStyle.premiumOrbs.size} PRO) (${OrbStyle.fromId(uiState.settings.orbStyleId).displayName} active).",
                        badge = "30 ORBS",
                        onClick = { onNavigateSection(AppScreen.CustomizationSection) }
                    )

                    SectionNavCard(
                        iconRes = R.drawable.ic_layers,
                        accent = VenomColors.AmberAccent,
                        title = "UI/UX Design Studio",
                        subtitle = "12 Paid Full-App Design Systems (${com.venomai.free.data.model.UiDesignTheme.fromId(uiState.settings.uiDesignThemeId).displayName} active).",
                        badge = "12 PRO",
                        onClick = { onNavigateSection(AppScreen.UiDesignStudioSection) }
                    )

                    SectionNavCard(
                        iconRes = R.drawable.ic_eye,
                        accent = VenomColors.EmeraldAccent,
                        title = "Screen Vision Glow Studio",
                        subtitle = "Customize 20 FREE 4-side screen glow animations whenever Venom AI watches your screen.",
                        badge = "20 FREE",
                        onClick = { onNavigateSection(AppScreen.ScreenVisionGlowStudioSection) }
                    )

                    SectionNavCard(
                        iconRes = R.drawable.ic_spark,
                        accent = VenomColors.CyanAccent,
                        title = "Cinematic Experience",
                        subtitle = "Replay movie-style boot intro, switch AI voice persona & verify live setup.",
                        badge = "REPLAY",
                        onClick = { com.venomai.free.ui.onboarding.cinematic.CinematicReplayController.triggerReplay() }
                    )
                }

                "automation_triggers" -> {
                    SectionNavCard(
                        iconRes = R.drawable.ic_speaker,
                        accent = VenomColors.EmeraldAccent,
                        title = "Music & YouTube",
                        subtitle = "Default player (YT Music / Spotify / YouTube), Favourite Song & @yourchannel API.",
                        badge = "MEDIA",
                        onClick = { onNavigateSection(AppScreen.MusicYouTubeSection) }
                    )

                    SectionNavCard(
                        iconRes = R.drawable.ic_bolt,
                        accent = VenomColors.AmberAccent,
                        title = "Event Triggers",
                        subtitle = "Battery, Bluetooth, Wi-Fi & Scheduled routines with Quiet Hours & live log.",
                        badge = "AUTOMATION",
                        onClick = { onNavigateSection(AppScreen.EventTriggersSection) }
                    )
                }

                "comms_social_bots" -> {
                    SectionNavCard(
                        iconRes = R.drawable.ic_spark,
                        accent = VenomColors.CyanAccent,
                        title = "Telegram Automation",
                        subtitle = "Hybrid Bot API + Personal Notification Quick-Reply & BotFather Setup Guide.",
                        badge = telegramBadge,
                        onClick = { onNavigateSection(AppScreen.TelegramAutomationSection) }
                    )

                    SectionNavCard(
                        iconRes = R.drawable.ic_spark,
                        accent = VenomColors.CrimsonAccent,
                        title = "YouTube Automation",
                        subtitle = "Real Data API v3 @handle Watchlist, Live Stats, Viral Spike Alerts, Comment Replies & Video SEO.",
                        badge = "PRO",
                        onClick = { onNavigateSection(AppScreen.YouTubeAutomationSection) }
                    )

                    SectionNavCard(
                        iconRes = R.drawable.ic_spark,
                        accent = VenomColors.CyanAccent,
                        title = "Favorite Contacts",
                        subtitle = "${uiState.favoriteContacts.size} saved • Nicknames, WhatsApp, Call & AI Rules",
                        badge = if (uiState.favoriteContactsSettings.moduleEnabled) "ACTIVE" else "PAUSED",
                        onClick = { onNavigateSection(AppScreen.FavoriteContactsSection) }
                    )

                    SectionNavCard(
                        iconRes = R.drawable.ic_speaker,
                        accent = VenomColors.EmeraldAccent,
                        title = "AI Voice Note Studio",
                        subtitle = "WhatsApp mic-hold voice messages spoken by Venom AI (PRO / MAX).",
                        badge = "PRO",
                        onClick = { onNavigateSection(AppScreen.WhatsAppVoiceNoteSection) }
                    )

                    SectionNavCard(
                        iconRes = R.drawable.ic_send,
                        accent = VenomColors.CyanAccent,
                        title = "Comms & Social Studio",
                        subtitle = "Direct TLS Email SMTP, silence-only Message Alerts & 9:16 Daily Story Scheduler.",
                        badge = "EMAIL",
                        onClick = { onNavigateSection(AppScreen.CommsSocialStudioSection) }
                    )
                }

                "security_privacy" -> {
                    SectionNavCard(
                        iconRes = R.drawable.ic_shield,
                        accent = VenomColors.CrimsonAccent,
                        title = "Caller ID & Scam Shield",
                        subtitle = "Live incoming Fraud/Scam/Safe detection, TRAI rules & spoken caller announcements.",
                        badge = "SHIELD",
                        onClick = { onNavigateSection(AppScreen.CallerIdShieldSection) }
                    )

                    SectionNavCard(
                        iconRes = R.drawable.ic_shield,
                        accent = VenomColors.EmeraldAccent,
                        title = "AppLock & Privacy",
                        subtitle = "PIN, Fake Decoy PIN, Fingerprint/Face, Voice Unlock & FLAG_SECURE shield.",
                        badge = "SECURITY",
                        onClick = { onNavigateSection(AppScreen.AppLockPrivacySection) }
                    )

                    SectionNavCard(
                        iconRes = R.drawable.ic_shield,
                        accent = VenomColors.EmeraldAccent,
                        title = "Owner Voice ID",
                        subtitle = if (uiState.ownerVoiceConfig.isEffectivelyLocked(uiState.enrolledOwners.size)) {
                            "Active (${uiState.enrolledOwners.size} owner) • Ignores non-owners, TV & ambient noise."
                        } else {
                            "Biometric speaker lock & 5-sample voiceprint enrollment."
                        },
                        badge = if (!uiState.currentEntitlements().ownerVoiceIdAllowed) "PRO"
                        else if (uiState.ownerVoiceConfig.isEffectivelyLocked(uiState.enrolledOwners.size)) "LOCKED"
                        else "OPEN",
                        onClick = { onNavigateSection(AppScreen.OwnerVoiceIdSection) }
                    )

                    SectionNavCard(
                        iconRes = R.drawable.ic_camera,
                        accent = VenomColors.CrimsonAccent,
                        title = "Owner Face Lock",
                        subtitle = "5-angle AI face enrollment, strict owner match, silent intruder photo to Gallery & owner alerts.",
                        badge = "FACE GUARD",
                        onClick = { onNavigateSection(AppScreen.OwnerFaceLockSection) }
                    )

                    SectionNavCard(
                        iconRes = R.drawable.ic_shield,
                        accent = VenomColors.EmeraldAccent,
                        title = "Permission Manager",
                        subtitle = "Manage Microphone, Notifications, Contacts, Install APKs & WhatsApp Accessibility.",
                        badge = "CONTROL",
                        onClick = { onNavigateSection(AppScreen.PermissionsSection) }
                    )
                }

                "power_labs_studios" -> {
                    SectionNavCard(
                        iconRes = R.drawable.ic_spark,
                        accent = Color(0xFFFFD54F),
                        title = "Venom Lab",
                        subtitle = "Advance power tools & studios — includes Venom Keyboard Studio (PRO / MAX).",
                        badge = "PREMIUM",
                        onClick = { onNavigateSection(AppScreen.VenomLabSection) }
                    )
                }

                "history_data_backup" -> {
                    SectionNavCard(
                        iconRes = R.drawable.ic_shield,
                        accent = VenomColors.EmeraldAccent,
                        title = "Backup & Restore",
                        subtitle = "Export/Share safe .json (${uiState.memories.size} memories • ${uiState.transcripts.size} chats • ${uiState.favoriteContacts.size} contacts) & merge-only restore.",
                        badge = "JSON",
                        onClick = { onNavigateSection(AppScreen.BackupRestoreSection) }
                    )

                    SectionNavCard(
                        iconRes = R.drawable.ic_chat,
                        accent = VenomColors.EmeraldAccent,
                        title = "Live Transcript Archive",
                        subtitle = "Review, copy, or clear ${uiState.transcripts.size} saved live conversation entries.",
                        badge = "${uiState.transcripts.size} MSG",
                        onClick = onOpenChat
                    )

                    SectionNavCard(
                        iconRes = R.drawable.ic_history,
                        accent = VenomColors.CyanAccent,
                        title = "Chat History (Local)",
                        subtitle = "Browse, search, rename, delete, or resume saved local phone chat sessions.",
                        badge = "LOCAL",
                        onClick = { onNavigateSection(AppScreen.ChatHistorySection) }
                    )
                }

                "system_keys_plans" -> {
                    if (isVerifiedMasterAdmin) {
                        SectionNavCard(
                            iconRes = R.drawable.ic_shield,
                            accent = Color(0xFFF59E0B),
                            title = "Admin Command Center",
                            subtitle = "Master Dashboard • Health, Plans, Lab & Logs.",
                            badge = "ADMIN",
                            onClick = { onNavigateSection(AppScreen.AdminCommandCenterSection) }
                        )
                    }

                    SectionNavCard(
                        iconRes = R.drawable.ic_key,
                        accent = VenomColors.EmeraldAccent,
                        title = "Plans & License",
                        subtitle = if (isAdminUnlimited || flags.plansScreenEnabled) {
                            "Current: ${uiState.licenseState.formattedPlanTitle()} (${uiState.licenseState.status.name}) • ${uiState.licenseState.formattedExpiry()}."
                        } else {
                            "Currently disabled by owner config."
                        },
                        badge = if (!isAdminUnlimited && !flags.plansScreenEnabled) "OFFLINE" else if (isAdminUnlimited) "ADMIN" else uiState.licenseState.planTier.name,
                        onClick = { onNavigateSection(AppScreen.PlansLicenseSection) }
                    )

                    SectionNavCard(
                        iconRes = R.drawable.ic_spark,
                        accent = VenomColors.AmberAccent,
                        title = "Ultra Battery Saver",
                        subtitle = if (uiState.ultraBatterySaver.enabled) {
                            "ACTIVE • Threshold ${uiState.ultraBatterySaver.autoThresholdPercent}% • Charger alerts ON"
                        } else {
                            "Auto threshold (${uiState.ultraBatterySaver.autoThresholdPercent}%), Orb FPS cap & charger alerts."
                        },
                        badge = if (uiState.ultraBatterySaver.enabled) "ON" else "${uiState.ultraBatterySaver.autoThresholdPercent}%",
                        onClick = { onNavigateSection(AppScreen.UltraBatterySaverSection) }
                    )

                    SectionNavCard(
                        iconRes = R.drawable.ic_key,
                        accent = if (uiState.settings.hasApiKey) VenomColors.EmeraldAccent else VenomColors.AmberAccent,
                        title = "Gemini API Key Vault",
                        subtitle = "Manage your encrypted key or get a free Gemini API key from Google AI Studio.",
                        badge = if (uiState.settings.hasApiKey) "ACTIVE" else "SETUP",
                        onClick = { onNavigateSection(AppScreen.ApiKeySection) }
                    )

                    SectionNavCard(
                        iconRes = R.drawable.ic_update,
                        accent = VenomColors.AmberAccent,
                        title = "Software Updates",
                        subtitle = "Check GitHub Releases for Venom Ai upgrades beyond v${BuildConfig.VERSION_NAME}.",
                        badge = "v${BuildConfig.VERSION_NAME}",
                        onClick = { onNavigateSection(AppScreen.UpdatesSection) }
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(116.dp))
    }
    }
}