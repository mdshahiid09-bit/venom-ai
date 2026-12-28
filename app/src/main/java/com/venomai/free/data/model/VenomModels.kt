package com.venomai.free.data.model

import com.venomai.free.data.contacts.FavoriteContact
import com.venomai.free.data.contacts.FavoriteContactsSettings
import com.venomai.free.data.remote.RtdbUiState
import com.venomai.free.ui.chat.AgentProgressCardState
import kotlinx.serialization.Serializable

enum class LiveConnectionState {
    IDLE,
    CONNECTING,
    LISTENING,
    THINKING,
    SPEAKING,
    INTERRUPTED,
    RECONNECTING,
    ERROR
}

enum class TranscriptRole {
    USER,
    VENOM,
    TOOL
}

enum class ToolChipStatus {
    RUNNING,
    SUCCESS,
    ERROR
}

@Serializable
data class SearchSourceLink(
    val title: String,
    val url: String
)

@Serializable
data class TranscriptAttachmentRef(
    val displayName: String,
    val mimeType: String,
    val localFilePath: String? = null,
    val isImage: Boolean = false,
    val sizeBytes: Long = 0L
)

@Serializable
data class TranscriptMessage(
    val id: String,
    val role: TranscriptRole,
    val text: String,
    val timestampMs: Long,
    val isFinal: Boolean = true,
    val toolName: String? = null,
    val toolStatus: ToolChipStatus? = null,
    val searchQuery: String? = null,
    val searchSources: List<SearchSourceLink> = emptyList(),
    val attachments: List<TranscriptAttachmentRef> = emptyList(),
    val agentProgress: AgentProgressCardState? = null,
    val locationCard: ExactLocationCardState? = null
)

@Serializable
data class ExactLocationCardState(
    val status: String,
    val formattedLocation: String = "",
    val village: String = "",
    val city: String = "",
    val state: String = "",
    val latitude: Double? = null,
    val longitude: Double? = null,
    val accuracyMeters: Int? = null,
    val provider: String = "",
    val mapsUrl: String = "",
    val message: String = ""
)

@Serializable
data class UltraBatterySaverConfig(
    val enabled: Boolean = false,
    val autoThresholdPercent: Int = 15,
    val capOrbFps: Boolean = true,
    val pauseParticles: Boolean = true,
    val autoVoiceAlert: Boolean = true,
    val chargerReminderEnabled: Boolean = true
) {
    fun clampedThreshold(): Int = autoThresholdPercent.coerceIn(5, 50)
}

object MemoryCategories {
    const val PERSONAL = "Personal"
    const val PREFERENCES = "Preferences"
    const val WORK = "Work"
    const val IMPORTANT = "Important"
    const val GENERAL = "General"

    val all = listOf(PERSONAL, PREFERENCES, WORK, IMPORTANT, GENERAL)

    fun normalize(raw: String?): String {
        val cleaned = raw?.trim().orEmpty()
        return all.firstOrNull { it.equals(cleaned, ignoreCase = true) } ?: GENERAL
    }
}

@Serializable
data class MemoryEntry(
    val id: String,
    val text: String,
    val category: String = MemoryCategories.GENERAL,
    val createdAt: Long = 0L,
    val updatedAt: Long = 0L,
    val timestampMs: Long = 0L,
    val isManual: Boolean = false
) {
    val effectiveUpdatedAt: Long
        get() = when {
            updatedAt > 0L -> updatedAt
            createdAt > 0L -> createdAt
            else -> timestampMs
        }
}

data class AppLogEntry(
    val timestampMs: Long,
    val tag: String,
    val message: String,
    val isError: Boolean = false
)

enum class BargeInSensitivity(
    val id: String,
    val label: String,
    val minConsecutiveFrames: Int,
    val minVoicedFrames: Int,
    val minRmsFloor: Float
) {
    LOW("low", "Low (Strict)", 9, 7, 0.088f),
    BALANCED("balanced", "Medium (Default)", 7, 5, 0.062f),
    HIGH("high", "High (Fast)", 6, 4, 0.045f);

    companion object {
        fun fromId(raw: String?): BargeInSensitivity {
            val norm = raw?.trim()?.lowercase()
            if (norm == "medium") return BALANCED
            return entries.firstOrNull { it.id == norm } ?: BALANCED
        }
    }
}

data class InterruptGateTelemetry(
    val aecHardwareActive: Boolean = false,
    val nsHardwareActive: Boolean = false,
    val agcHardwareActive: Boolean = false,
    val confirmedBargeInCount: Int = 0,
    val suppressedEchoInterruptCount: Int = 0,
    val lastInterruptReason: String = "None",
    val lastInterruptAtMs: Long = 0L,
    val ambientEnvironmentLabel: String = "Quiet Room",
    val isCrowdShieldActive: Boolean = false,
    val ambientNoiseDbFs: Float = -42f,
    val lastSnrDb: Float = 0f,
    val ownerGateRequired: Boolean = false,
    val bargeInGateModeId: String = "dual_gate_smart"
)

data class VenomSettings(
    val apiKey: String = "",
    val modelId: String = "gemini-3.8-live",
    val voiceName: String = "Aoede",
    val languageCode: String = "hi-IN",
    val systemInstruction: String = DEFAULT_SYSTEM_INSTRUCTION,
    val bargeInEnabled: Boolean = true,
    val antiSelfInterruptGuardEnabled: Boolean = true,
    val bargeInSensitivity: BargeInSensitivity = BargeInSensitivity.BALANCED,
    val bargeInGateMode: com.venomai.free.data.live.BargeInGateMode = com.venomai.free.data.live.BargeInGateMode.DUAL_GATE_SMART,
    val bargeInCooldownMs: Int = 850,
    val loudspeakerEnabled: Boolean = true,
    val vadSilenceMs: Int = 400,
    val vadExplicitAdvancedOverride: Boolean = false,
    val liveThinkingLevelId: String = "",
    val highSpeechSensitivity: Boolean = false,
    val micGainBoostEnabled: Boolean = true,
    val memoryPaused: Boolean = false,
    val autoMemoryEnabled: Boolean = true,
    val crossSessionRecallEnabled: Boolean = true,
    val voicePersonality: String = "Professional Jarvis",
    val orbStyleId: String = OrbStyle.DEFAULT.id,
    val uiDesignThemeId: String = UiDesignTheme.DEFAULT.id,
    val girlfriendVoiceName: String = VoiceCatalog.DEFAULT_GIRLFRIEND_VOICE_ID,
    val autoRunWebsite: Boolean = false,
    val wakeWordEnabled: Boolean = false,
    val wakeWordBackgroundEnabled: Boolean = true,
    val wakeActivationSoundEnabled: Boolean = true,
    val wakeSensitivity: String = "MEDIUM",
    val wakeSensitivityLevel: Float = 0.5f,
    val wakePopupAnimationEnabled: Boolean = true,
    val wakePopupSilenceTimeoutSec: Int = 8,
    val venomGender: String = VenomGenderOption.FEMALE.id,
    val autoMatchVoiceToVenomGender: Boolean = true,
    val preferredLanguageId: String = VenomLanguageCatalog.DEFAULT_LANGUAGE_ID,
    val allowedLanguageIds: Set<String> = emptySet(),
    val understandAllLanguages: Boolean = false,
    val autoUpdateWithoutConfirmation: Boolean = false,
    val autoInstallViaAccessibility: Boolean = false,
    val appInstallMonitorEnabled: Boolean = true,
    val announceAppInstall: Boolean = true,
    val announceAppUninstall: Boolean = true,
    val playStoreAutoTapInstall: Boolean = true,
    val ignoreSystemAppUpdates: Boolean = true,
    val appMonitorAlwaysGeminiVoice: Boolean = true,
    val thermalGuardEnabled: Boolean = true,
    val thermalWarningCelsius: Int = 38,
    val thermalAutoCoolCelsius: Int = 41,
    val thermalPauseScreenVision: Boolean = true,
    val thermalStopIdleLinuxEngine: Boolean = true,
    val thermalVoiceAlertsEnabled: Boolean = true,
    val pomodoroFocusMinutes: Int = 25,
    val pomodoroBreakMinutes: Int = 5,
    val productivityAlwaysGeminiVoice: Boolean = true,
    val briefingIncludeCalendar: Boolean = true,
    val briefingIncludeBatteryThermal: Boolean = true,
    val briefingIncludeNetwork: Boolean = true,
    val screenVisionAutoStartOnLaunch: Boolean = true,
    val screenVisionSensitiveAppAutoPause: Boolean = true,
    val screenVisionNeonGlowSync: Boolean = true
) {
    val hasApiKey: Boolean
        get() = apiKey.isNotBlank()

    fun effectiveAllowedLanguageIds(): Set<String> {
        val primary = VenomLanguageCatalog.getOrDefault(preferredLanguageId).id
        val valid = allowedLanguageIds
            .map { VenomLanguageCatalog.getOrDefault(it).id }
            .filter { it.isNotBlank() }
            .toSet()
        return if (valid.isEmpty()) setOf(primary) else (valid + primary)
    }

    companion object {
        const val DEFAULT_SYSTEM_INSTRUCTION =
            "You are an ultra-responsive, intelligent personal voice assistant inspired by JARVIS. " +
            "Respond immediately, clearly, and concisely in natural spoken conversation."
    }
}

data class VoiceOption(
    val id: String,
    val label: String,
    val profile: String
)

data class ModelOption(
    val id: String,
    val label: String,
    val subtitle: String,
    val supportsLanguageCode: Boolean = true,
    val supportsThinkingLevel: Boolean = false
)

data class LocaleOption(
    val code: String,
    val label: String
)

data class VadPreset(
    val silenceMs: Int,
    val label: String,
    val description: String
)

data class VoicePersonalityOption(
    val id: String,
    val label: String,
    val summary: String,
    val instruction: String
)

data class PersonaPreset(
    val name: String,
    val summary: String,
    val prompt: String
)

object VenomPresets {
    val models = listOf(
        ModelOption(
            id = "gemini-live-1",
            label = "Gemini Live 1 (Default GA)",
            subtitle = "Production native audio live model — 70+ languages (Hindi, Hinglish, English & more)",
            supportsLanguageCode = false,
            supportsThinkingLevel = false
        ),
        ModelOption(
            id = "gemini-4-live",
            label = "Gemini 4 Live",
            subtitle = "Fast default (thinking omitted), optional LOW/MEDIUM/HIGH non-blocking reasoning, proactive video & context updates",
            supportsLanguageCode = false,
            supportsThinkingLevel = true
        ),
        ModelOption(
            id = "gemini-live-duplex-1",
            label = "Gemini Live Duplex 1",
            subtitle = "Optimized for English + preset voices with 1 FPS live vision (use Gemini Live 1 for 70+ languages)",
            supportsLanguageCode = false,
            supportsThinkingLevel = false
        ),
        ModelOption(
            id = "gemini-3.8-live",
            label = "Gemini 3.8 Live",
            subtitle = "Low-latency multilingual dialogue (thinkingConfig omitted for stability)",
            supportsLanguageCode = false,
            supportsThinkingLevel = false
        ),
        ModelOption(
            id = "gemini-3.8-live-extended-thinking",
            label = "Gemini 3.8 Live Extended Thinking",
            subtitle = "Background reasoning (LOW/MEDIUM/HIGH only) with mandatory NON_BLOCKING tools",
            supportsLanguageCode = false,
            supportsThinkingLevel = true
        )
    )

    val voices: List<VoiceOption> = VoiceCatalog.allVoices.map {
        VoiceOption(it.id, it.displayName, "${it.gender.label} • ${it.description}")
    }

    val locales = listOf(
        LocaleOption("hi-IN", "Hinglish / Hindi + English (India)"),
        LocaleOption("en-IN", "English (India)"),
        LocaleOption("en-US", "English (United States)"),
        LocaleOption("en-GB", "English (United Kingdom)"),
        LocaleOption("en-AU", "English (Australia)")
    )

    val vadPresets = listOf(
        VadPreset(220, "Ultra-Fast (220 ms)", "Instant reply right after you finish speaking"),
        VadPreset(400, "Balanced (400 ms)", "Smooth conversational pacing with brief pauses"),
        VadPreset(650, "Relaxed (650 ms)", "Allows longer thinking pauses mid-sentence")
    )

    val voicePersonalities = listOf(
        VoicePersonalityOption(
            id = "Professional Jarvis",
            label = "Professional Jarvis",
            summary = "Composed, sharp, efficient executive assistant (Default)",
            instruction = "Speak in a composed, sharp, professional tone. Give clear, structured, efficient spoken answers without unnecessary filler."
        ),
        VoicePersonalityOption(
            id = "Friendly Assistant",
            label = "Friendly Assistant",
            summary = "Warm, approachable, easy-going everyday partner",
            instruction = "Speak in a warm, friendly, approachable tone like a helpful everyday companion while staying concise and clear."
        ),
        VoicePersonalityOption(
            id = "Funny Jarvis",
            label = "Funny Jarvis",
            summary = "Light dry wit and clever humor while staying helpful",
            instruction = "Use subtle, dry, clever wit when appropriate while still answering helpfully and accurately. Keep humor natural and never force jokes."
        ),
        VoicePersonalityOption(
            id = "Calm Jarvis",
            label = "Calm Jarvis",
            summary = "Steady, unhurried, reassuring and peaceful tone",
            instruction = "Speak in a calm, steady, unhurried, and reassuring tone with smooth natural phrasing."
        ),
        VoicePersonalityOption(
            id = "Confident Jarvis",
            label = "Confident Jarvis",
            summary = "Crisp, decisive, direct and assured delivery",
            instruction = "Speak with crisp confidence and clarity. Be decisive, direct, and assured without sounding arrogant."
        )
    )

    fun personalityById(id: String): VoicePersonalityOption {
        return voicePersonalities.firstOrNull { it.id.equals(id, ignoreCase = true) }
            ?: voicePersonalities.first()
    }

    val personaPresets = listOf(
        PersonaPreset(
            name = "JARVIS Tactical",
            summary = "Sharp, composed, ultra-responsive AI aide",
            prompt = VenomSettings.DEFAULT_SYSTEM_INSTRUCTION
        ),
        PersonaPreset(
            name = "Ultra-Concise",
            summary = "Short 1-2 sentence direct spoken replies",
            prompt = "Answer every question directly in 1 to 2 crisp spoken sentences with zero filler."
        ),
        PersonaPreset(
            name = "Technical Architect",
            summary = "Engineering-grade explanations and debugging",
            prompt = "You are a senior systems and software architect. Give accurate, structured, practical technical answers."
        ),
        PersonaPreset(
            name = "Friendly Companion",
            summary = "Warm, natural, relaxed everyday voice partner",
            prompt = "You are a warm and engaging personal voice companion. Speak naturally and conversationally."
        )
    )

    fun shortModelDisplayName(modelId: String): String {
        val clean = modelId.removePrefix("models/").trim()
        return when (clean) {
            "gemini-4-live" -> "Gemini 4 Live"
            "gemini-3.8-live" -> "Gemini 3.8 Live"
            "gemini-3.8-live-extended-thinking" -> "Gemini 3.8 Thinking"
            "gemini-live-1" -> "Gemini Live 1"
            "gemini-live-duplex-1" -> "Gemini Live Duplex 1"
            "gemini-2.5-flash" -> "Gemini 2.5 Flash"
            "gemini-2.5-flash-lite" -> "Gemini 2.5 Lite"
            "gemini-3.5-flash-lite" -> "Gemini 3.5 Lite"
            else -> clean
        }
    }

    private val VALID_MODEL_ID_REGEX = Regex("^[A-Za-z0-9][A-Za-z0-9._-]{1,127}$")

    fun normalizeCustomModelId(raw: String): String {
        return raw.trim().removePrefix("models/").trim()
    }

    fun isValidCustomModelId(raw: String): Boolean {
        val clean = normalizeCustomModelId(raw)
        return VALID_MODEL_ID_REGEX.matches(clean)
    }

    fun isCustomModelId(id: String): Boolean {
        val clean = normalizeCustomModelId(id)
        return clean.isNotBlank() && models.none { it.id.equals(clean, ignoreCase = true) }
    }

    fun modelById(id: String): ModelOption {
        val clean = normalizeCustomModelId(id)
        if (clean.isBlank()) return models.first()
        return models.firstOrNull { it.id.equals(clean, ignoreCase = true) } ?: ModelOption(
            id = clean,
            label = "Custom: $clean",
            subtitle = "Manually configured Gemini Live model",
            supportsLanguageCode = false,
            supportsThinkingLevel = clean.contains("extended-thinking", ignoreCase = true)
        )
    }
}

data class LiveTelemetry(
    val handshakeLatencyMs: Long = 0L,
    val inputSampleRateHz: Int = 16000,
    val outputSampleRateHz: Int = 24000,
    val captureChunkMs: Int = 40,
    val packetsSent: Long = 0L,
    val packetsReceived: Long = 0L,
    val sessionStartedAtMs: Long? = null,
    val aecActive: Boolean = false,
    val nsActive: Boolean = false,
    val agcActive: Boolean = false,
    val loudspeakerActive: Boolean = true
)

data class GitHubReleaseInfo(
    val tagName: String,
    val versionName: String,
    val releaseTitle: String,
    val releaseNotes: String,
    val apkDownloadUrl: String,
    val apkFileName: String,
    val apkSizeBytes: Long,
    val htmlUrl: String,
    val publishedAt: String
)

sealed interface UpdateUiState {
    data object Idle : UpdateUiState
    data object Checking : UpdateUiState
    data class UpToDate(val currentVersion: String) : UpdateUiState
    data class UpdateRequired(
        val currentVersion: String,
        val release: GitHubReleaseInfo,
        val isDownloading: Boolean = false,
        val progressPercent: Int = 0,
        val downloadedBytes: Long = 0L,
        val totalBytes: Long = release.apkSizeBytes,
        val speedBytesPerSec: Long = 0L,
        val downloadedApkPath: String? = null,
        val errorMessage: String? = null,
        val isBackgroundMode: Boolean = false
    ) : UpdateUiState
    data class CheckError(val message: String) : UpdateUiState
}

enum class MainTab {
    HOME,
    CHAT,
    MEMORIES,
    MODULES
}

sealed interface AppScreen {
    data object Splash : AppScreen
    data object Main : AppScreen
    data object SettingsHub : AppScreen
    data object MenuHub : AppScreen
    data object ApiKeySection : AppScreen
    data object ChatVisionSection : AppScreen
    data object ModelsSection : AppScreen
    data object VoiceAudioSection : AppScreen
    data object WakeWordDebugSection : AppScreen
    data object PersonaSection : AppScreen
    data object TelemetrySection : AppScreen
    data object UpdatesSection : AppScreen
    data object AppInstallMonitorSection : AppScreen
    data object ThermalCoolingSection : AppScreen
    data object ProductivitySection : AppScreen
    data object AdvanceBrainSection : AppScreen
    data object AboutSection : AppScreen
    data object CustomizationSection : AppScreen
    data object UiDesignStudioSection : AppScreen
    data object VoiceStudioSection : AppScreen
    data object ElevenLabsStudioSection : AppScreen
    data object PersonalInfoSection : AppScreen
    data object CustomInstructionsSection : AppScreen
    data object GirlfriendModeSection : AppScreen
    data object PlansLicenseSection : AppScreen
    data object AdminCommandCenterSection : AppScreen
    data object BuyPlanSection : AppScreen
    data object PermissionsSection : AppScreen
    data object MemoriesSection : AppScreen
    data object LogsSection : AppScreen
    data object VoicePersonalitySection : AppScreen
    data object OwnerVoiceIdSection : AppScreen
    data object OwnerFaceLockSection : AppScreen
    data object InterruptBargeInSection : AppScreen
    data object FavoriteContactsSection : AppScreen
    data object WhatsAppVoiceNoteSection : AppScreen
    data object CallerIdShieldSection : AppScreen
    data object FavoriteContactsSettingsSection : AppScreen
    data object UltraBatterySaverSection : AppScreen
    data object VoiceOverlaySection : AppScreen
    data object ScreenEdgeSection : AppScreen
    data object ScreenVisionGlowStudioSection : AppScreen
    data object VenomLabSection : AppScreen
    data object VenomKeyboardStudioSection : AppScreen
    data object MySkillsSection : AppScreen
    data object AdminGitHubOpsSection : AppScreen
    data object VenomNotesSection : AppScreen
    data object DiagnosticsLabSection : AppScreen
    data object VoiceMacrosSection : AppScreen
    data object ScreenVisionControlSection : AppScreen
    data object VenomMoodSection : AppScreen
    data object TelegramAutomationSection : AppScreen
    data object YouTubeAutomationSection : AppScreen
    data object IdentityLanguageStudioSection : AppScreen
    data object BackupRestoreSection : AppScreen
    data object ModeVoicesSection : AppScreen
    data object VenomRulesSection : AppScreen
    data object MusicYouTubeSection : AppScreen
    data object CommsSocialStudioSection : AppScreen
    data object SecretSettingsSection : AppScreen
    data object AppLockPrivacySection : AppScreen
    data object EventTriggersSection : AppScreen
    data object ChatHistorySection : AppScreen
    data object TaskAgentSettingsHub : AppScreen
    data object ImageGenerateSection : AppScreen
    data object TranscriptChatModelSection : AppScreen
    data object WhatsAppAutomationSection : AppScreen
    data object JarvisHudStudioSection : AppScreen
    data object ShortcutsHubSection : AppScreen
    data object VenomAlarmSection : AppScreen
    data object VenomGamesHubSection : AppScreen
}

data class VenomUiState(
    val currentScreen: AppScreen = AppScreen.Splash,
    val splashProgress: Float = 0.08f,
    val splashStageLabel: String = "Initializing Venom A.I....",
    val previousScreen: AppScreen = AppScreen.Main,
    val activeTab: MainTab = MainTab.HOME,
    val settings: VenomSettings = VenomSettings(),
    val chatVisionConfig: com.venomai.free.data.chat.ChatVisionConfig = com.venomai.free.data.chat.ChatVisionConfig(),
    val isChatVisionTesting: Boolean = false,
    val chatVisionTestStatus: String? = null,
    val userProfile: UserPersonalProfile = UserPersonalProfile(),
    val customInstructions: GlobalCustomInstructionsConfig = GlobalCustomInstructionsConfig(),
    val girlfriendMode: GirlfriendModeConfig = GirlfriendModeConfig(),
    val ownerVoiceConfig: OwnerVoiceConfig = OwnerVoiceConfig(),
    val enrolledOwners: List<OwnerVoiceProfile> = emptyList(),
    val voiceGateTelemetry: LiveVoiceGateTelemetry = LiveVoiceGateTelemetry(),
    val isBargeInEnabled: Boolean = true,
    val interruptTelemetry: InterruptGateTelemetry = InterruptGateTelemetry(),
    val favoriteContacts: List<FavoriteContact> = emptyList(),
    val favoriteContactsSettings: FavoriteContactsSettings = FavoriteContactsSettings(),
    val rtdbState: RtdbUiState = RtdbUiState(),
    val licenseState: CustomerLicenseState = CustomerLicenseState(),
    val dailyTurnsUsed: Int = 0,
    val dailyVoiceSecondsUsed: Int = 0,
    val dailyGirlfriendSecondsUsed: Int = 0,
    val isFreeVoiceMeterActive: Boolean = false,
    val connectionState: LiveConnectionState = LiveConnectionState.IDLE,
    val isMuted: Boolean = false,
    val statusMessage: String = "Offline",
    val errorBanner: String? = null,
    val inputAmplitude: Float = 0f,
    val outputAmplitude: Float = 0f,
    val transcripts: List<TranscriptMessage> = emptyList(),
    val memories: List<MemoryEntry> = emptyList(),
    val logs: List<AppLogEntry> = emptyList(),
    val liveInputPreview: String = "",
    val liveOutputPreview: String = "",
    val telemetry: LiveTelemetry = LiveTelemetry(),
    val updateState: UpdateUiState = UpdateUiState.Idle,
    val showApiKeyMissingDialog: Boolean = false,
    val showClearChatDialog: Boolean = false,
    val showResetSettingsDialog: Boolean = false,
    val showInstallPermissionDialog: Boolean = false,
    val previewingVoiceId: String? = null,
    val snackbarMessage: String? = null,
    val activeLiveModelId: String? = null,
    val isUsingFallbackLiveModel: Boolean = false,
    val activeChatModelId: String? = null,
    val isUsingFallbackChatModel: Boolean = false,
    val appDarkMode: Boolean = false,
    val isLiveCameraEnabled: Boolean = false,
    val useFrontCamera: Boolean = false,
    val isScreenVisionActive: Boolean = false,
    val screenVisionPausedSensitiveApp: String? = null,
    val dailyVisionSessionsUsed: Int = 0,
    val readingModeEnabled: Boolean = false,
    val ultraBatterySaver: UltraBatterySaverConfig = UltraBatterySaverConfig(),
    val wakeWord: com.venomai.free.data.wakeword.WakeWordUiState = com.venomai.free.data.wakeword.WakeWordUiState(),
    val batteryLevelPercent: Int = -1,
    val isBatteryCharging: Boolean = false,
    val lastBatteryAlertAtMs: Long = 0L,
    val dismissedAnnouncementKeys: Set<String> = emptySet(),
    val dismissedAnnouncements: Map<String, com.venomai.free.data.remote.DismissedAnnouncementRecord> = emptyMap(),
    val serverTimeOffsetMs: Long = 0L,
    val bypassedMaintenanceUpdatedAtMs: Long? = null,
    val isApiKeyLiveVerified: Boolean = false,
    val isTestingApiKey: Boolean = false,
    val apiKeyVerificationMessage: String? = null,
    val userGovernance: com.venomai.free.data.remote.RemoteUserGovernanceState = com.venomai.free.data.remote.RemoteUserGovernanceState(),
    val dismissedUserNoticeSignature: String = "",
    val dailyStreakDays: Int = 1,
    val dailyStreakBonusMinutes: Int = 0,
    val showSupportTicketDialog: Boolean = false,
    val isSubmittingSupportTicket: Boolean = false,
    val showSmartReviewDialog: Boolean = false,
    val dismissedSponsorSignature: String = ""
) {
    fun effectiveAppName(): String =
        rtdbState.snapshot.appConfig.displayAppName.trim().ifBlank {
            com.venomai.free.config.DeveloperIdentity.APP_NAME
        }

    fun effectiveDeveloperName(): String =
        rtdbState.snapshot.appConfig.displayDeveloperName.trim().ifBlank {
            com.venomai.free.config.DeveloperIdentity.DEVELOPER_NAME
        }

    fun currentEntitlements(): PlanEntitlements {
        return PlanEntitlementEngine.resolve(
            licenseState = licenseState,
            freePolicy = rtdbState.snapshot.freePlanPolicy,
            featureFlags = rtdbState.snapshot.featureFlags
        )
    }

    fun isMaintenanceBypassed(): Boolean {
        val maint = rtdbState.snapshot.maintenance
        return licenseState.isOwnerMasterBypass() &&
            bypassedMaintenanceUpdatedAtMs != null &&
            bypassedMaintenanceUpdatedAtMs == maint.updatedAtMs
    }
}
