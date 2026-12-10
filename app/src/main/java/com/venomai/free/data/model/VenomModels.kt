package com.venomai.free.data.model

import com.venomai.free.buildstudio.androidbuilder.AndroidBuildStage
import com.venomai.free.buildstudio.androidbuilder.AndroidZipGenerationOutcome
import com.venomai.free.buildstudio.backup.BackupHistoryEntry
import com.venomai.free.buildstudio.backup.BackupScheduleFrequency
import com.venomai.free.buildstudio.backup.RestorePreviewResult
import com.venomai.free.buildstudio.chat.PersistedStudioTask
import com.venomai.free.buildstudio.chat.StudioChatMessage
import com.venomai.free.buildstudio.chat.StudioConversation
import com.venomai.free.buildstudio.chat.StudioExecutionStep
import com.venomai.free.buildstudio.chat.WorkspaceCommandRun
import com.venomai.free.buildstudio.deploy.HostingProviderOption
import com.venomai.free.buildstudio.deploy.LiveUrlVerificationResult
import com.venomai.free.buildstudio.providers.BuildProviderType
import com.venomai.free.data.contacts.FavoriteContact
import com.venomai.free.data.contacts.FavoriteContactsSettings
import com.venomai.free.buildstudio.providers.BuildStudioAiConfigStorage
import com.venomai.free.buildstudio.providers.BuildTargetType
import com.venomai.free.buildstudio.providers.PendingFallbackSwitchPrompt
import com.venomai.free.buildstudio.providers.ProviderSecretPreview
import com.venomai.free.buildstudio.storage.BuildStudioProject
import com.venomai.free.buildstudio.storage.BuildStudioStorageUsage
import com.venomai.free.buildstudio.web.DiffLine
import com.venomai.free.buildstudio.web.EditableHtmlElement
import com.venomai.free.buildstudio.web.LocalServerState
import com.venomai.free.buildstudio.web.WebsiteBuildStage
import com.venomai.free.data.remote.RtdbUiState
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
    val attachments: List<TranscriptAttachmentRef> = emptyList()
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

enum class BuildStudioThemeMode(val id: String, val label: String) {
    SYSTEM("system", "System"),
    LIGHT("light", "Light"),
    DARK("dark", "Dark");

    companion object {
        fun fromId(raw: String?): BuildStudioThemeMode {
            val cleaned = raw?.trim()?.lowercase().orEmpty()
            return entries.firstOrNull { it.id == cleaned } ?: SYSTEM
        }
    }
}

enum class BargeInSensitivity(
    val id: String,
    val label: String,
    val minConsecutiveFrames: Int,
    val minVoicedFrames: Int,
    val minRmsFloor: Float
) {
    LOW("low", "Strict (Anti-Echo)", 6, 5, 0.088f),
    BALANCED("balanced", "Balanced", 4, 3, 0.062f),
    HIGH("high", "Instant", 3, 2, 0.045f);

    companion object {
        fun fromId(raw: String?): BargeInSensitivity =
            entries.firstOrNull { it.id == raw?.trim()?.lowercase() } ?: BALANCED
    }
}

data class InterruptGateTelemetry(
    val aecHardwareActive: Boolean = false,
    val confirmedBargeInCount: Int = 0,
    val suppressedEchoInterruptCount: Int = 0,
    val lastInterruptReason: String = "None",
    val lastInterruptAtMs: Long = 0L
)

data class VenomSettings(
    val apiKey: String = "",
    val modelId: String = "gemini-3.8-live",
    val voiceName: String = "Fenrir",
    val languageCode: String = "hi-IN",
    val systemInstruction: String = DEFAULT_SYSTEM_INSTRUCTION,
    val bargeInEnabled: Boolean = true,
    val antiSelfInterruptGuardEnabled: Boolean = true,
    val bargeInSensitivity: BargeInSensitivity = BargeInSensitivity.BALANCED,
    val bargeInCooldownMs: Int = 850,
    val loudspeakerEnabled: Boolean = true,
    val vadSilenceMs: Int = 280,
    val highSpeechSensitivity: Boolean = false,
    val micGainBoostEnabled: Boolean = true,
    val memoryPaused: Boolean = false,
    val voicePersonality: String = "Professional Jarvis",
    val orbStyleId: String = OrbStyle.DEFAULT.id,
    val uiDesignThemeId: String = UiDesignTheme.DEFAULT.id,
    val girlfriendVoiceName: String = VoiceCatalog.DEFAULT_GIRLFRIEND_VOICE_ID,
    val buildStudioThemeMode: BuildStudioThemeMode = BuildStudioThemeMode.SYSTEM,
    val autoRunWebsite: Boolean = false,
    val wakeWordEnabled: Boolean = false,
    val wakeWordBackgroundEnabled: Boolean = true,
    val wakeActivationSoundEnabled: Boolean = true,
    val wakeSensitivity: String = "MEDIUM",
    val wakePopupAnimationEnabled: Boolean = true,
    val wakePopupSilenceTimeoutSec: Int = 8
) {
    val hasApiKey: Boolean
        get() = apiKey.isNotBlank()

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
            id = "gemini-3.8-live",
            label = "Gemini 3.8 Live",
            subtitle = "Default low-latency native audio live model",
            supportsLanguageCode = false,
            supportsThinkingLevel = false
        ),
        ModelOption(
            id = "gemini-4-live",
            label = "Gemini 4 Live (3x Faster)",
            subtitle = "Ultra-fast Time to First Audio with minimal latency",
            supportsLanguageCode = false,
            supportsThinkingLevel = false
        ),
        ModelOption(
            id = "gemini-3.8-live-extended-thinking",
            label = "Gemini 3.8 Live Extended Thinking",
            subtitle = "Deep background reasoning for complex tasks",
            supportsLanguageCode = false,
            supportsThinkingLevel = true
        ),
        ModelOption(
            id = "gemini-3.1-flash-live-preview",
            label = "Gemini 3.1 Flash Live Preview",
            subtitle = "Lightweight ultra-responsive flash voice model",
            supportsLanguageCode = false,
            supportsThinkingLevel = false
        ),
        ModelOption(
            id = "gemini-2.5-flash-native-audio-preview-12-2025",
            label = "Gemini 2.5 Flash Native Audio",
            subtitle = "Stable native audio live compatibility model",
            supportsLanguageCode = false,
            supportsThinkingLevel = false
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
            "gemini-3.1-flash-live-preview" -> "Gemini 3.1 Flash"
            "gemini-2.5-flash-native-audio-preview-12-2025" -> "Gemini 2.5 Native"
            "gemini-2.5-flash" -> "Gemini 2.5 Flash"
            "gemini-2.5-flash-lite" -> "Gemini 2.5 Lite"
            "gemini-2.0-flash" -> "Gemini 2.0 Flash"
            else -> clean
        }
    }

    fun modelById(id: String): ModelOption {
        return models.firstOrNull { it.id == id } ?: models.first()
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
    data object PersonaSection : AppScreen
    data object TelemetrySection : AppScreen
    data object UpdatesSection : AppScreen
    data object AboutSection : AppScreen
    data object CustomizationSection : AppScreen
    data object UiDesignStudioSection : AppScreen
    data object VoiceStudioSection : AppScreen
    data object PersonalInfoSection : AppScreen
    data object CustomInstructionsSection : AppScreen
    data object GirlfriendModeSection : AppScreen
    data object PlansLicenseSection : AppScreen
    data object BuyPlanSection : AppScreen
    data object PermissionsSection : AppScreen
    data object MemoriesSection : AppScreen
    data object LogsSection : AppScreen
    data object VoicePersonalitySection : AppScreen
    data object OwnerVoiceIdSection : AppScreen
    data object InterruptBargeInSection : AppScreen
    data object FavoriteContactsSection : AppScreen
    data object FavoriteContactsSettingsSection : AppScreen
    data object BuildStudioSection : AppScreen
    data object BuildStudioAiProvidersSection : AppScreen
    data object BuildStudioProjectsSection : AppScreen
    data object BuildStudioWebsiteBuilderSection : AppScreen
    data object BuildStudioAndroidBuilderSection : AppScreen
    data object BuildStudioDeploySection : AppScreen
    data object BuildStudioBackupSection : AppScreen
    data object UltraBatterySaverSection : AppScreen
}

data class VenomUiState(
    val currentScreen: AppScreen = AppScreen.Splash,
    val previousScreen: AppScreen = AppScreen.Main,
    val activeTab: MainTab = MainTab.HOME,
    val settings: VenomSettings = VenomSettings(),
    val chatVisionConfig: com.venomai.free.data.chat.ChatVisionConfig = com.venomai.free.data.chat.ChatVisionConfig(),
    val isChatVisionTesting: Boolean = false,
    val chatVisionTestStatus: String? = null,
    val buildStudioAiConfig: BuildStudioAiConfigStorage = BuildStudioAiConfigStorage(),
    val buildStudioSelectedTarget: BuildTargetType = BuildTargetType.WEBSITE,
    val buildStudioEditingProvider: BuildProviderType = BuildProviderType.GEMINI,
    val buildStudioSecretPreviews: Map<Pair<BuildTargetType, BuildProviderType>, ProviderSecretPreview> = emptyMap(),
    val buildStudioInferenceOutput: String = "",
    val buildStudioInferenceStatus: String = "",
    val isBuildStudioProviderBusy: Boolean = false,
    val pendingFallbackSwitchPrompt: PendingFallbackSwitchPrompt? = null,
    val buildStudioProjects: List<BuildStudioProject> = emptyList(),
    val buildStudioStorageUsage: BuildStudioStorageUsage? = null,
    val activeWebsiteProjectId: String? = null,
    val activeWebsiteHtml: String = "",
    val websiteBuildStage: WebsiteBuildStage = WebsiteBuildStage.IDLE,
    val websiteDetectedSections: List<String> = emptyList(),
    val websiteBackendNotice: String? = null,
    val websiteBuildError: String? = null,
    val websiteEditableElements: List<EditableHtmlElement> = emptyList(),
    val lastPatchDiffLines: List<DiffLine> = emptyList(),
    val activeAndroidProjectId: String? = null,
    val androidBuildStage: AndroidBuildStage = AndroidBuildStage.IDLE,
    val androidLastOutcome: AndroidZipGenerationOutcome? = null,
    val androidBuildError: String? = null,
    val studioChatTarget: BuildTargetType = BuildTargetType.WEBSITE,
    val activeStudioWorkspaceProjectId: String? = null,
    val studioChatMessages: List<StudioChatMessage> = emptyList(),
    val studioConversations: List<StudioConversation> = emptyList(),
    val activeStudioConversationId: String = "",
    val studioLiveExecutionSteps: List<StudioExecutionStep> = emptyList(),
    val studioTaskQueue: List<PersistedStudioTask> = emptyList(),
    val studioTerminalHistory: List<WorkspaceCommandRun> = emptyList(),
    val studioDownloadHistory: List<String> = emptyList(),
    val studioAutoVerifyFiles: Boolean = true,
    val studioAutoCheckpoint: Boolean = true,
    val studioAutoExportZip: Boolean = true,
    val isStudioChatBusy: Boolean = false,
    val localServerState: LocalServerState = LocalServerState(),
    val awaitingLocalhostRunConfirmation: Boolean = false,
    val liveSummaryText: String = "",
    val selectedDeployProvider: HostingProviderOption = HostingProviderOption.FIREBASE_HOSTING,
    val liveUrlVerificationResult: LiveUrlVerificationResult? = null,
    val isVerifyingLiveUrl: Boolean = false,
    val backupHistory: List<BackupHistoryEntry> = emptyList(),
    val backupScheduleFrequency: BackupScheduleFrequency = BackupScheduleFrequency.OFF,
    val restorePreview: RestorePreviewResult? = null,
    val backupStatusMessage: String = "",
    val isBackupBusy: Boolean = false,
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
    val bypassedMaintenanceUpdatedAtMs: Long? = null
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
