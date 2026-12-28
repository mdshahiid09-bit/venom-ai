package com.venomai.free.viewmodel

import android.Manifest
import android.app.Application
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.venomai.free.R
import com.venomai.free.VenomApplication
import com.venomai.free.brain.AIBrain
import com.venomai.free.brain.AIRequest
import com.venomai.free.brain.AdminSystemAdvisor
import com.venomai.free.brain.OrchestratedToolRun
import com.venomai.free.brain.PromptMode
import com.venomai.free.data.contacts.FavoriteContact
import com.venomai.free.data.contacts.FavoriteContactMutationResult
import com.venomai.free.data.contacts.FavoriteContactsActions
import com.venomai.free.data.contacts.FavoriteContactsRepository
import com.venomai.free.data.contacts.FavoriteContactsSettings
import com.venomai.free.data.live.SpeechConfidenceFilter
import com.venomai.free.brain.tools.AppToolRegistry
import com.venomai.free.brain.tools.CustomInstructionMutationResult
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import com.venomai.free.data.chat.GeminiChatClient
import com.venomai.free.data.live.GeminiLiveClient
import com.venomai.free.data.live.LiveAudioEngine
import com.venomai.free.data.live.OwnerVoiceEnrollmentRecorder
import com.venomai.free.data.live.SpeakerEmbeddingEngine
import com.venomai.free.data.model.OwnerVoiceConfig
import com.venomai.free.data.model.OwnerVoiceProfile
import com.venomai.free.data.model.BargeInSensitivity
import com.venomai.free.data.model.LiveVoiceGateTelemetry
import com.venomai.free.data.storage.OwnerVoiceStore
import com.venomai.free.data.live.PlaybackDispatchResult
import com.venomai.free.data.live.ResponsePlaybackController
import com.venomai.free.data.live.LiveFunctionCall
import com.venomai.free.data.live.LiveNotificationAction
import com.venomai.free.data.live.LiveSessionControlBus
import com.venomai.free.ui.chat.AgentActionLog
import com.venomai.free.ui.chat.AgentChecklistStep
import com.venomai.free.ui.chat.AgentProgressCardState
import com.venomai.free.ui.chat.AgentProgressUtils
import com.venomai.free.ui.chat.AgentStepStatus
import com.venomai.free.data.live.LiveSessionService
import com.venomai.free.data.model.AppLogEntry
import com.venomai.free.data.model.AppScreen
import com.venomai.free.data.model.LiveConnectionState
import com.venomai.free.data.model.LiveTelemetry
import com.venomai.free.data.model.MainTab
import com.venomai.free.data.model.ToolChipStatus
import com.venomai.free.data.model.TranscriptMessage
import com.venomai.free.data.model.TranscriptAttachmentRef
import com.venomai.free.data.model.TranscriptRole
import com.venomai.free.data.model.UpdateUiState
import com.venomai.free.data.model.VenomGenderOption
import com.venomai.free.data.model.VenomLanguageCatalog
import com.venomai.free.data.model.VenomSettings
import com.venomai.free.data.model.CustomerLicenseState
import com.venomai.free.data.model.GirlfriendModeConfig
import com.venomai.free.data.model.LicenseEvaluator
import com.venomai.free.data.model.PlanEntitlementEngine
import com.venomai.free.security.ApiKeyVerificationResult
import com.venomai.free.security.ApiKeyVerificationService
import com.venomai.free.security.Entitlement
import com.venomai.free.security.EntitlementManager
import com.venomai.free.security.PaidFeature
import com.venomai.free.security.VenomEntitlementManager
import com.venomai.free.security.VerifiedEntitlementSnapshot
import com.venomai.free.data.model.PlanTier
import com.venomai.free.data.model.GlobalCustomInstructionsConfig
import com.venomai.free.data.model.OrbStyle
import com.venomai.free.data.model.UserPersonalProfile
import com.venomai.free.data.model.VenomPresets
import com.venomai.free.data.model.VenomUiState
import com.venomai.free.data.model.VoiceCatalog
import com.venomai.free.data.remote.FirebaseRtdbRepository
import com.venomai.free.data.remote.RemoteLicenseStatusSnapshot
import com.venomai.free.data.remote.RtdbConnectionState
import com.venomai.free.data.remote.VenomAnalytics
import com.venomai.free.data.storage.MemoryAddOutcome
import com.venomai.free.data.backup.BackupRestoreResult
import com.venomai.free.data.backup.BackupRestoreUiPhase
import com.venomai.free.data.backup.BackupValidationOutcome
import com.venomai.free.data.backup.RestoreStage
import com.venomai.free.data.backup.VenomBackupRestoreEngine
import com.venomai.free.data.storage.MemoryStore
import com.venomai.free.data.storage.SecurePreferences
import com.venomai.free.data.model.UiDesignTheme
import com.venomai.free.data.tools.DeviceToolsExecutor
import com.venomai.free.data.tools.VenomToolRegistry
import com.venomai.free.data.tools.ToolExecutionResult
import com.venomai.free.BuildConfig
import com.venomai.free.data.update.GitHubUpdateManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonPrimitive
import java.io.File
import java.time.LocalDate
import java.util.UUID

class VenomViewModel(application: Application) : AndroidViewModel(application) {

    internal val appContext = application.applicationContext
    internal val storage = SecurePreferences(appContext)
    internal val ownerVoiceStore = OwnerVoiceStore(appContext)
    val ownerVoiceRecorder = OwnerVoiceEnrollmentRecorder(appContext)
    internal val voiceGuardianAssetManager = com.venomai.free.voiceguardian.ModelAssetManager(appContext)
    internal val voiceGuardianStore = com.venomai.free.voiceguardian.VoiceProfileStore(appContext)
    internal val voiceGuardianEngine = com.venomai.free.voiceguardian.VoiceGuardianEngine(
        assetManager = voiceGuardianAssetManager,
        profileStore = voiceGuardianStore
    )
    internal val _voiceGuardianUiState = MutableStateFlow(
        com.venomai.free.voiceguardian.VoiceGuardianUiState(
            isEnabled = voiceGuardianStore.isGuardianEnabled(),
            hasEnrolledVoice = voiceGuardianStore.hasEnrolledVoice(),
            isNeuralEmbedding = voiceGuardianStore.isNeuralEmbedding(),
            enrolledAtMs = voiceGuardianStore.getEnrolledAtMs(),
            strictness = voiceGuardianStore.getStrictnessLevel(),
            modelStatus = voiceGuardianAssetManager.status.value
        )
    )
    val voiceGuardianUiState: StateFlow<com.venomai.free.voiceguardian.VoiceGuardianUiState> =
        _voiceGuardianUiState.asStateFlow()

    // v1.0.167 Modular Stores & States (7 Dedicated Systems)
    internal val venomModeStore = com.venomai.free.modes.VenomModeStore(appContext)
    internal val _venomModeConfig = MutableStateFlow(venomModeStore.load())
    val venomModeConfig: StateFlow<com.venomai.free.modes.VenomModeConfig> = _venomModeConfig.asStateFlow()
    internal val _agenticProgress = MutableStateFlow(com.venomai.free.modes.AgenticProgressState())
    val agenticProgress: StateFlow<com.venomai.free.modes.AgenticProgressState> = _agenticProgress.asStateFlow()

    internal val venomRulesStore = com.venomai.free.rules.VenomRulesStore(appContext)
    internal val _venomRules = MutableStateFlow(venomRulesStore.loadAll())
    val venomRules: StateFlow<List<com.venomai.free.rules.VenomRuleItem>> = _venomRules.asStateFlow()
    internal val _venomRulesPendingRestart = MutableStateFlow(false)
    val venomRulesPendingRestart: StateFlow<Boolean> = _venomRulesPendingRestart.asStateFlow()

    internal val musicYouTubeStore = com.venomai.free.media.MusicYouTubeStore(appContext)
    internal val _musicYouTubeConfig = MutableStateFlow(musicYouTubeStore.load())
    val musicYouTubeConfig: StateFlow<com.venomai.free.media.MusicYouTubeConfig> = _musicYouTubeConfig.asStateFlow()

    internal val smtpEmailStore = com.venomai.free.comms.SmtpEmailStore(appContext)
    internal val _smtpEmailConfig = MutableStateFlow(smtpEmailStore.load())
    val smtpEmailConfig: StateFlow<com.venomai.free.comms.SmtpEmailConfig> = _smtpEmailConfig.asStateFlow()

    internal val messageAlertStore = com.venomai.free.comms.MessageAlertStore(appContext)
    internal val _messageAlertConfig = MutableStateFlow(messageAlertStore.load())
    val messageAlertConfig: StateFlow<com.venomai.free.comms.MessageAlertConfig> = _messageAlertConfig.asStateFlow()

    internal val socialMediaStore = com.venomai.free.comms.SocialMediaStore(appContext)
    internal val _socialMediaConfig = MutableStateFlow(socialMediaStore.loadConfig())
    val socialMediaConfig: StateFlow<com.venomai.free.comms.SocialMediaConfig> = _socialMediaConfig.asStateFlow()
    internal val _scheduledPosts = MutableStateFlow(socialMediaStore.loadScheduledPosts())
    val scheduledPosts: StateFlow<List<com.venomai.free.comms.ScheduledPostItem>> = _scheduledPosts.asStateFlow()

    internal val secretGfStore = com.venomai.free.secret.SecretGirlfriendStore(appContext)
    internal val _secretGfConfig = MutableStateFlow(secretGfStore.load())
    val secretGfConfig: StateFlow<com.venomai.free.secret.SecretGirlfriendConfig> = _secretGfConfig.asStateFlow()
    @Volatile internal var sessionForcedFriendlyDueToMinor: Boolean = false
    @Volatile internal var latestUserMoodText: String = ""
    @Volatile internal var lastSilentMoodAutoShiftMs: Long = 0L

    internal val appLockStore = com.venomai.free.applock.AppLockStore(appContext)
    internal val _appLockConfig = MutableStateFlow(appLockStore.load())
    val appLockConfig: StateFlow<com.venomai.free.applock.AppLockConfig> = _appLockConfig.asStateFlow()
    internal val _isAppLocked = MutableStateFlow(appLockStore.load().let { it.enabled && it.hasRealPin && com.venomai.free.applock.AppLockSection.FULL_APP.id in it.lockedSections })
    val isAppLocked: StateFlow<Boolean> = _isAppLocked.asStateFlow()
    internal val _isDecoyModeActive = MutableStateFlow(false)
    val isDecoyModeActive: StateFlow<Boolean> = _isDecoyModeActive.asStateFlow()
    internal var appBackgroundedAtMs: Long = 0L
    internal var pendingLockedScreen: AppScreen? = null
    internal val unlockedSectionsInSession = mutableSetOf<String>()

    internal var appLockScreenOffReceiver: android.content.BroadcastReceiver? = null
    @Volatile internal var appLockScreenOffRelockPending: Boolean = false
    internal val eventTriggersStore = com.venomai.free.triggers.EventTriggersStore(appContext)
    internal val _eventTriggersConfig = MutableStateFlow(eventTriggersStore.loadConfig())
    val eventTriggersConfig: StateFlow<com.venomai.free.triggers.EventTriggersConfig> = _eventTriggersConfig.asStateFlow()
    internal val _eventTriggerRules = MutableStateFlow(eventTriggersStore.loadRules())
    val eventTriggerRules: StateFlow<List<com.venomai.free.triggers.EventTriggerRule>> = _eventTriggerRules.asStateFlow()
    internal val _eventTriggerLogs = MutableStateFlow(eventTriggersStore.loadLogs())
    val eventTriggerLogs: StateFlow<List<com.venomai.free.triggers.TriggerLogEntry>> = _eventTriggerLogs.asStateFlow()

    internal val chatSessionStore = com.venomai.free.data.chat.ChatSessionHistoryStore(appContext)
    internal val googleAuthManager = com.venomai.free.auth.VenomGoogleAuthManager(appContext)
    internal val _authState = MutableStateFlow(com.venomai.free.auth.VenomAuthUiState(isChecking = true))
    val authState: StateFlow<com.venomai.free.auth.VenomAuthUiState> = _authState.asStateFlow()
    internal val _chatSessions = MutableStateFlow(chatSessionStore.loadAllSessions())
    val chatSessions: StateFlow<List<com.venomai.free.data.chat.LocalChatSession>> = _chatSessions.asStateFlow()
    internal val _activeChatSessionId = MutableStateFlow(chatSessionStore.getActiveSessionId())
    val activeChatSessionId: StateFlow<String> = _activeChatSessionId.asStateFlow()
    internal val memoryStore = MemoryStore(appContext)
    internal val favoriteContactsRepo = FavoriteContactsRepository.create(appContext)
    val updateManager = GitHubUpdateManager(appContext)
    val rtdbRepository = FirebaseRtdbRepository(appContext)
    internal val analytics = VenomAnalytics(appContext)

    internal val phaseToolRegistry = VenomToolRegistry(application)
    @Volatile
    internal var latestCameraFrameJpeg: ByteArray? = null

    internal val _uiState = MutableStateFlow(VenomUiState())
    val uiState: StateFlow<VenomUiState> = _uiState.asStateFlow()

    internal val toolsExecutor = DeviceToolsExecutor(
        context = appContext,
        memoryStore = memoryStore,
        isMemoryPaused = { _uiState.value.settings.memoryPaused },
        onMemoriesChanged = { reloadMemories() },
        favoriteContactsRepo = favoriteContactsRepo,
        onFavoriteContactsChanged = { reloadFavoriteContacts() },
        chatSessionStore = chatSessionStore,
        isCrossSessionRecallEnabled = { _uiState.value.settings.crossSessionRecallEnabled },
        adminToolHandler = { name, args -> executeAdminTool(name, args) }
    )
    internal val adminLabStore = com.venomai.free.auth.AdminLabStore(appContext)
    internal val _adminLabConfig = MutableStateFlow(adminLabStore.loadConfig())
    val adminLabConfig: StateFlow<com.venomai.free.auth.AdminLabConfig> = _adminLabConfig.asStateFlow()
    internal val _adminRoadmapItems = MutableStateFlow(adminLabStore.loadRoadmap())
    val adminRoadmapItems: StateFlow<List<com.venomai.free.auth.AdminRoadmapItem>> = _adminRoadmapItems.asStateFlow()
    internal val _adminPlanPreviewMode = MutableStateFlow(com.venomai.free.auth.AdminPlanPreviewMode.ADMIN)
    val adminPlanPreviewMode: StateFlow<com.venomai.free.auth.AdminPlanPreviewMode> = _adminPlanPreviewMode.asStateFlow()
    internal val _promptTokenBudget = MutableStateFlow(com.venomai.free.auth.PromptTokenBudgetSnapshot())
    val promptTokenBudget: StateFlow<com.venomai.free.auth.PromptTokenBudgetSnapshot> = _promptTokenBudget.asStateFlow()
    internal val sessionMemoryExtractor = com.venomai.free.brain.SessionMemoryExtractor()
    internal var sessionInsightJob: kotlinx.coroutines.Job? = null
    internal var turnsSinceLastInsightExtraction: Int = 0
    internal val aiBrain = AIBrain(memoryStore, toolsExecutor)


    internal val apiKeyVerificationService = ApiKeyVerificationService()

    val taskAgentOrchestrator = com.venomai.free.taskagent.TaskAgentOrchestrator(
        context = appContext,
        fallbackGeminiKeyProvider = { _uiState.value.settings.apiKey },
        isPaidPlanProvider = {
            val st = _uiState.value
            val isLiveMasterAdmin = com.venomai.free.auth.MasterAdminConfig.isVerifiedMasterAdmin(_authState.value.user) &&
                _adminPlanPreviewMode.value == com.venomai.free.auth.AdminPlanPreviewMode.ADMIN
            isLiveMasterAdmin ||
                st.licenseState.isAdminLicense() ||
                st.licenseState.hasActivePaidOrEvalAccess() ||
                st.rtdbState.snapshot.freePlanPolicy.allowPremiumFeaturesOnFree ||
                entitlementManager.entitlement.value.isPaidSubscription
        },
        onLiveInspectorMessage = { summary ->
            val cleanSummary = summary.trim()
            if (cleanSummary.isNotBlank()) {
                appendTranscriptMessage(
                    role = TranscriptRole.VENOM,
                    text = cleanSummary
                )
                if (isLiveSessionActive(_uiState.value.connectionState)) {
                    liveClient.sendTextMessage(
                        "[SYSTEM TASK UPDATE — Speak this naturally to Boss right now in Hinglish in your own voice, concise and accurate, mentioning all key details/filenames]: $cleanSummary"
                    )
                }
            }
        },
        isByokVerifiedProvider = { entitlementManager.entitlement.value.isUserOwnApiKeyVerified },
        onVerificationChanged = { refreshEntitlementsNow() }
    ).also {
        com.venomai.free.taskagent.TaskAgentRuntimeBridge.orchestrator = it
    }

    val entitlementManager: VenomEntitlementManager = VenomEntitlementManager(
        snapshotProvider = {
            val st = _uiState.value
            val taskCfg = taskAgentOrchestrator.uiState.value.config
            val primaryProv = taskCfg.primaryProvider
            VerifiedEntitlementSnapshot(
                licenseState = st.licenseState,
                freePlanPolicy = st.rtdbState.snapshot.freePlanPolicy,
                featureFlags = st.rtdbState.snapshot.featureFlags,
                activeProviderId = "GEMINI",
                activeBaseUrl = "https://generativelanguage.googleapis.com/v1beta",
                activeModelId = st.settings.modelId,
                activeRawApiKey = st.settings.apiKey,
                storedKeyRecord = storage.loadApiKeyVerificationRecord(),
                secondaryProviderId = primaryProv.name,
                secondaryBaseUrl = taskCfg.effectiveBaseUrl(primaryProv),
                secondaryModelId = taskCfg.primaryModel,
                secondaryRawApiKey = taskAgentOrchestrator.configStore.getProviderApiKey(primaryProv),
                secondaryKeyRecord = taskAgentOrchestrator.configStore.loadProviderVerificationRecord(primaryProv)
            )
        },
        onInvalidateStoredKeyRecord = { providerId, reason ->
            if (providerId.equals("GEMINI", ignoreCase = true) || providerId.isBlank()) {
                storage.clearApiKeyVerificationRecord(reason)
            }
            com.venomai.free.taskagent.TaskAiProvider.entries
                .firstOrNull { it.name.equals(providerId, ignoreCase = true) }
                ?.let { prov -> taskAgentOrchestrator.configStore.clearProviderVerificationRecord(prov, reason) }
        }
    )
    val entitlement: StateFlow<Entitlement> = entitlementManager.entitlement

    fun refreshEntitlementsNow() {
        entitlementManager.refreshNow()
        val entNow = entitlementManager.entitlement.value
        _uiState.update { it.copy(isApiKeyLiveVerified = entNow.isUserOwnApiKeyVerified) }
    }
    val taskAgentState: StateFlow<com.venomai.free.taskagent.TaskAgentUiState> = taskAgentOrchestrator.uiState

    val imageGenerateController = com.venomai.free.imagegen.ImageGenerateController(appContext).also {
        com.venomai.free.imagegen.ImageGenerateRuntimeBridge.controller = it
    }
    val imageGenerateConfig: StateFlow<com.venomai.free.imagegen.ImageGenerateConfig> = imageGenerateController.config
    val imageGenerateStatus: StateFlow<com.venomai.free.imagegen.ImageGenerateStatus> = imageGenerateController.status

    fun updateImageGenerateConfig(transform: (com.venomai.free.imagegen.ImageGenerateConfig) -> com.venomai.free.imagegen.ImageGenerateConfig) {
        imageGenerateController.updateConfig(transform)
    }

    internal val transcriptChatModelStore = com.venomai.free.data.chat.TranscriptChatModelStore(appContext)
    internal val _transcriptChatModelConfig = MutableStateFlow(transcriptChatModelStore.load())
    val transcriptChatModelConfig: StateFlow<com.venomai.free.data.chat.TranscriptChatModelConfig> = _transcriptChatModelConfig.asStateFlow()
    internal val _transcriptFetchedModels = MutableStateFlow<List<String>>(emptyList())
    val transcriptFetchedModels: StateFlow<List<String>> = _transcriptFetchedModels.asStateFlow()
    internal val _isTranscriptFetchingModels = MutableStateFlow(false)
    val isTranscriptFetchingModels: StateFlow<Boolean> = _isTranscriptFetchingModels.asStateFlow()
    internal val _isTranscriptTestingConnection = MutableStateFlow(false)
    val isTranscriptTestingConnection: StateFlow<Boolean> = _isTranscriptTestingConnection.asStateFlow()
    internal val _transcriptModelStatusMessage = MutableStateFlow<String?>(null)
    val transcriptModelStatusMessage: StateFlow<String?> = _transcriptModelStatusMessage.asStateFlow()

    fun updateTranscriptChatModelConfig(
        transform: (com.venomai.free.data.chat.TranscriptChatModelConfig) -> com.venomai.free.data.chat.TranscriptChatModelConfig
    ) {
        val updated = transform(_transcriptChatModelConfig.value)
        _transcriptChatModelConfig.value = updated
        transcriptChatModelStore.save(updated)
    }

    fun fetchTranscriptLiveModels() {
        val key = _uiState.value.settings.apiKey.trim()
        if (key.isBlank()) {
            _transcriptModelStatusMessage.value = "Gemini API key set nahi hai. Settings -> API Key mein key add karein."
            return
        }
        _isTranscriptFetchingModels.value = true
        _transcriptModelStatusMessage.value = null
        viewModelScope.launch {
            val res = taskAgentOrchestrator.providerClient.fetchLiveModels(
                com.venomai.free.taskagent.TaskAiProvider.GEMINI,
                key,
                ""
            )
            _isTranscriptFetchingModels.value = false
            res.fold(
                onSuccess = { list ->
                    val filtered = list.filter { it.contains("gemini", ignoreCase = true) && !it.contains("embedding", ignoreCase = true) }
                    _transcriptFetchedModels.value = filtered
                    _transcriptModelStatusMessage.value = "Fetched ${filtered.size} live Gemini models."
                },
                onFailure = { err ->
                    _transcriptModelStatusMessage.value = "Fetch failed: ${err.message}"
                }
            )
        }
    }

    fun testTranscriptChatConnection() {
        val key = _uiState.value.settings.apiKey.trim()
        val model = _transcriptChatModelConfig.value.effectivePrimaryModel()
        if (key.isBlank()) {
            _transcriptModelStatusMessage.value = "Gemini API key set nahi hai."
            return
        }
        _isTranscriptTestingConnection.value = true
        _transcriptModelStatusMessage.value = null
        viewModelScope.launch {
            val msg = taskAgentOrchestrator.providerClient.testConnection(
                provider = com.venomai.free.taskagent.TaskAiProvider.GEMINI,
                apiKey = key,
                modelId = model,
                baseUrl = com.venomai.free.taskagent.TaskAiProvider.GEMINI.defaultBaseUrl
            )
            _isTranscriptTestingConnection.value = false
            _transcriptModelStatusMessage.value = msg
        }
    }

    fun submitTaskPrompt(prompt: String, attachments: List<com.venomai.free.data.chat.ChatAttachment> = emptyList()) {
        taskAgentOrchestrator.submitUserPrompt(prompt, attachments, fromGeminiLive = false)
    }

    fun updateTaskConfig(transform: (com.venomai.free.taskagent.TaskAgentConfig) -> com.venomai.free.taskagent.TaskAgentConfig) {
        taskAgentOrchestrator.updateConfig(transform)
    }

    fun saveTaskApiKey(slot: String, key: String) = taskAgentOrchestrator.saveApiKey(slot, key)
    fun setTaskInputMode(mode: com.venomai.free.taskagent.TaskInputMode) = taskAgentOrchestrator.setInputMode(mode)
    fun confirmPendingTaskAction() = taskAgentOrchestrator.confirmPendingAction { msg -> showSnackbar(msg) }
    fun cancelPendingTaskAction() = showSnackbar(taskAgentOrchestrator.cancelPendingAction())
    fun clearTaskHistory() = taskAgentOrchestrator.clearHistory()
    fun fetchTaskModels() = taskAgentOrchestrator.fetchModelsForPrimary()
    fun fetchTaskImageModels() = taskAgentOrchestrator.fetchImageModels()
    fun fetchTaskVideoModels() = taskAgentOrchestrator.fetchVideoModels()
    fun testTaskConnection() = taskAgentOrchestrator.testPrimaryConnection()
    fun refreshTaskTrash() = taskAgentOrchestrator.refreshTrash()
    fun restoreTaskTrash(entryId: String?) = taskAgentOrchestrator.restoreTrash(entryId) { msg -> showSnackbar(msg) }
    fun emptyTaskTrash() = taskAgentOrchestrator.emptyTrash { msg -> showSnackbar(msg) }
    fun runTaskMacro(macro: com.venomai.free.taskagent.TaskMacro) = taskAgentOrchestrator.submitUserPrompt(macro.prompt, emptyList(), fromGeminiLive = false)
    fun modifyTaskFileWithAi(artifact: com.venomai.free.taskagent.TaskMediaArtifact, instruction: String) =
        taskAgentOrchestrator.modifyFileWithAi(artifact, instruction)

    fun regenerateTaskMedia(artifact: com.venomai.free.taskagent.TaskMediaArtifact, newPrompt: String) {
        val mode = if (artifact.mediaType == com.venomai.free.taskagent.TaskMediaType.VIDEO) {
            com.venomai.free.taskagent.TaskInputMode.GENERATE_VIDEO
        } else {
            com.venomai.free.taskagent.TaskInputMode.GENERATE_IMAGE
        }
        taskAgentOrchestrator.setInputMode(mode)
        taskAgentOrchestrator.submitUserPrompt(newPrompt, emptyList(), fromGeminiLive = false)
    }

    internal val transcriptLock = Any()
    internal val pendingUserTranscript = StringBuilder()
    internal var lastCommittedUserText: String = ""
    internal var lastCommittedUserAtMs: Long = 0L
    internal var lastCommittedModelText: String = ""
    internal var lastCommittedModelAtMs: Long = 0L
    internal val pendingModelTranscript = StringBuilder()
    internal val conversationContext = ArrayDeque<String>(MAX_CONTEXT_MESSAGES)
    internal var retryAttempts = 0
    internal var userRequestedStop = false
    internal val chatClient = GeminiChatClient()
    internal val chatVisionClient = com.venomai.free.data.chat.ChatVisionClient()
    internal val announcementAnalyticsTracker = com.venomai.free.data.remote.AnnouncementAnalyticsTracker(appContext)
    @Volatile internal var lastAnnouncedCompletionSignature: String = ""
    @Volatile internal var pendingFallbackSwitchDeferred: CompletableDeferred<Boolean>? = null
    internal var websiteBuildJob: kotlinx.coroutines.Job? = null
    internal var androidBuildJob: kotlinx.coroutines.Job? = null
    internal var lastWebsitePrompt: String = ""
    internal var lastAndroidPrompt: String = ""
    internal var retryJob: kotlinx.coroutines.Job? = null
    internal var toolExecutionJob: kotlinx.coroutines.Job? = null
    internal var chatRequestJob: kotlinx.coroutines.Job? = null
    internal var backgroundUpdateJob: kotlinx.coroutines.Job? = null
    internal var freeVoiceTimerJob: kotlinx.coroutines.Job? = null
    internal var brainAnalysisJob: kotlinx.coroutines.Job? = null
    internal var liveScreenVisionJob: kotlinx.coroutines.Job? = null
    @Volatile internal var companionSleeping: Boolean = false
    internal val sleepWakeMatcher = com.venomai.free.brain.SleepWakeWordMatcher()
    internal val venomMoodStore = com.venomai.free.mood.VenomMoodStore(appContext)
    internal val _venomMoodState = MutableStateFlow(venomMoodStore.load())
    val venomMoodState: StateFlow<com.venomai.free.mood.VenomMoodState> = _venomMoodState.asStateFlow()
    internal val telegramAutomationStore = com.venomai.free.telegram.TelegramAutomationStore(appContext)
    internal val telegramApiClient = com.venomai.free.telegram.TelegramApiClient()
    internal val _telegramState = MutableStateFlow(buildInitialTelegramUiState())
    val telegramState: StateFlow<com.venomai.free.telegram.TelegramRuntimeUiState> = _telegramState.asStateFlow()
    internal val youtubeStore = com.venomai.free.youtube.YouTubeAutomationStore(appContext)
    internal val youtubeApiClient = com.venomai.free.youtube.YouTubeDataApiClient()
    internal val _youtubeState = MutableStateFlow(youtubeStore.buildState())
    val youtubeState: StateFlow<com.venomai.free.youtube.YouTubeAutomationState> = _youtubeState.asStateFlow()
    @Volatile internal var companionSleepAudioMuted: Boolean = false
    @Volatile internal var companionPrivacyStopped: Boolean = false
    @Volatile internal var companionAutoSpeechEnabled: Boolean = false
    @Volatile internal var companionInitialGreetingSent: Boolean = true
    internal val lastInputAmpUiUpdateMs = java.util.concurrent.atomic.AtomicLong(0L)
    internal val lastOutputAmpUiUpdateMs = java.util.concurrent.atomic.AtomicLong(0L)
    @Volatile internal var lastProactiveSpeechAtMs: Long = 0L
    internal var proactiveHomeMonitorJob: kotlinx.coroutines.Job? = null
    internal var advanceBrainMonitorJob: kotlinx.coroutines.Job? = null
    internal val proactiveHomeState = com.venomai.free.brain.ProactiveHomeState()
    internal val recentExecutedToolCalls = java.util.concurrent.ConcurrentHashMap<String, Long>()
    internal var lastSentText: String = ""
    internal var lastSentAtMs: Long = 0L
    internal var lastActiveChatImages: List<com.venomai.free.data.chat.ChatAttachment> = emptyList()
    internal var lastActiveChatImagesAtMs: Long = 0L
    internal var lastInterruptHandledMs: Long = 0L
    private val voskStopSpotter by lazy { com.venomai.free.data.live.VoskStopCommandSpotter(getApplication()) { w -> viewModelScope.launch { if (_uiState.value.connectionState == LiveConnectionState.SPEAKING || _uiState.value.connectionState == LiveConnectionState.THINKING) { audioEngine.recordExternalInterrupt("Stop Command ($w)"); liveClient.notifyLocalInterrupt(); playbackController.cancelActiveResponse(liveClient.currentSessionId(), null, "vosk_stop_word"); audioEngine.flushPlayback(); _uiState.update { it.copy(connectionState = LiveConnectionState.LISTENING, statusMessage = "Listening", outputAmplitude = 0f, interruptTelemetry = audioEngine.currentInterruptTelemetry()) } } } } }
    @Volatile internal var pendingVoicePreviewPrompt: String? = null
    @Volatile internal var pendingLiveReconnectAfterTurnReason: String? = null
    @Volatile internal var pendingModelSwitchRollbackId: String? = null
    @Volatile internal var activeVoiceTurnRequestId: String? = null
    @Volatile internal var lastAudioDropWarnMs: Long = 0L
    @Volatile internal var lastLiveTextExchangeAtMs: Long = 0L
    @Volatile internal var lastConfirmedInputTranscriptAtMs: Long = 0L
    @Volatile internal var lastLocalSpeechConfirmedAtMs: Long = 0L
    @Volatile internal var recentPeakSpeechConfidence: Float = 0f
    @Volatile internal var lastModelAudioAtMs: Long = 0L
    @Volatile internal var liveDisableGoogleSearchForSession: Boolean = false
    @Volatile internal var liveCompatSetupMode: Boolean = false
    @Volatile internal var liveFallbackModelOverride: String? = null
    internal val triedLiveFallbackModels = java.util.Collections.synchronizedSet(mutableSetOf<String>())
    internal val sentAudioPacketCounter = java.util.concurrent.atomic.AtomicLong(0L)
    internal val audioChunksPlayedInTurn = java.util.concurrent.atomic.AtomicInteger(0)
    internal var rtdbTriggeredUpdateCheck: Boolean = false
    internal var lastRtdbPolicySignature: String? = null

    internal val liveClient: GeminiLiveClient = GeminiLiveClient(
        com.venomai.free.elevenlabs.ElevenLabsRuntime.wrapListener(appContext, { audioEngine }, { companionSleeping && companionSleepAudioMuted }, { lastModelAudioAtMs = it }, { fn -> _uiState.update(fn) }, { addLog("ELEVEN", it) }, object : GeminiLiveClient.Listener {
        override fun onSetupComplete(sessionId: Long, handshakeLatencyMs: Long) {
            val currentSettings = _uiState.value.settings
            pendingModelSwitchRollbackId = null
            playbackController.beginSession(sessionId)
            audioEngine.setMuted(_uiState.value.isMuted)
            audioEngine.updateHybridVadConfig(currentSettings.vadSilenceMs)
            audioEngine.setBargeInGateMode(currentSettings.bargeInGateMode)
            audioEngine.start(
                loudspeakerEnabled = currentSettings.loudspeakerEnabled,
                micGainBoostEnabled = currentSettings.micGainBoostEnabled,
                bargeInEnabled = currentSettings.bargeInEnabled,
                antiSelfInterruptGuard = currentSettings.antiSelfInterruptGuardEnabled,
                bargeInSensitivity = currentSettings.bargeInSensitivity,
                bargeInCooldownMs = currentSettings.bargeInCooldownMs
            )
            val activeModel = liveFallbackModelOverride ?: currentSettings.modelId
            LiveSessionService.start(appContext, isMuted = _uiState.value.isMuted, status = if (_uiState.value.isMuted) "Microphone muted" else "Listening on $activeModel")
            retryAttempts = 0
            addLog("LIVE", "Connected to $activeModel in ${handshakeLatencyMs}ms" + if (liveFallbackModelOverride != null) " (fallback)" else "")
            companionSleeping = false
            companionSleepAudioMuted = false
            companionInitialGreetingSent = true
            lastProactiveSpeechAtMs = System.currentTimeMillis()
            startContinuousLiveScreenVision()
            startProactiveHomeMonitor()
            startAdvanceBrainMonitor()
            val previewPrompt = pendingVoicePreviewPrompt
            if (previewPrompt != null) {
                pendingVoicePreviewPrompt = null
                liveClient.sendGuaranteedSpokenDirective(previewPrompt)
            }
            val pendingFaceGuard = com.venomai.free.facelock.FaceGuardVoiceAnnouncer.consumePendingDirective()
            if (!pendingFaceGuard.isNullOrBlank()) {
                liveClient.sendGuaranteedSpokenDirective(pendingFaceGuard)
            }
            _uiState.update { state ->
                state.copy(
                    connectionState = LiveConnectionState.LISTENING,
                    statusMessage = "Listening",
                    errorBanner = null,
                    interruptTelemetry = audioEngine.currentInterruptTelemetry(),
                    telemetry = state.telemetry.copy(
                        handshakeLatencyMs = handshakeLatencyMs,
                        sessionStartedAtMs = System.currentTimeMillis(),
                        loudspeakerActive = currentSettings.loudspeakerEnabled
                    )
                )
            }
        }

        override fun onAudioChunkReceived(sessionId: Long, responseId: String, chunkIndex: Int, pcmBytes: ByteArray) {
            if (companionSleeping && companionSleepAudioMuted) return
            val dispatch = playbackController.enqueueAudioChunk(
                sessionId = sessionId,
                responseId = responseId,
                chunkIndex = chunkIndex,
                pcmBytes = pcmBytes
            )
            if (dispatch != PlaybackDispatchResult.PLAYED) return
            audioChunksPlayedInTurn.incrementAndGet()
            lastModelAudioAtMs = System.currentTimeMillis()
            com.venomai.free.keyboard.VenomKeyboardBridge.setAssistantSpeaking(true, lastModelAudioAtMs)
            _uiState.update { state ->
                state.copy(
                    connectionState = LiveConnectionState.SPEAKING,
                    statusMessage = "Speaking",
                    telemetry = state.telemetry.copy(
                        packetsReceived = state.telemetry.packetsReceived + 1
                    )
                )
            }
        }

        override fun onVoiceIdentityResetRequested(utterance: String) {
            handleVoiceIdentityResetRequestImpl(utterance)
        }

        override fun onGoAwayReconnectRequested(timeLeft: String?) { viewModelScope.launch { com.venomai.free.brain.ContextWindowManager.waitForGoAwaySafeWindow(timeLeft) { _uiState.value.connectionState == LiveConnectionState.SPEAKING || _uiState.value.connectionState == LiveConnectionState.THINKING }; reconnectLiveWithCurrentState("Server GoAway — silent resume") } }

        override fun onInputTranscription(text: String) {
            val nowMs = System.currentTimeMillis()
            if (companionSleeping) {
                if (sleepWakeMatcher.appendChunkAndCheckWake(text, nowMs)) {
                    companionSleeping = false
                    companionSleepAudioMuted = false
                    lastProactiveSpeechAtMs = nowMs
                    _uiState.update { it.copy(statusMessage = "Listening", snackbarMessage = "Venom is awake!") }
                    startContinuousLiveScreenVision()
                    liveClient.sendGuaranteedSpokenDirective(
                        "System wake-up: User just woke you up from sleep saying '${text.trim()}'. Respond warmly in 1 short Hinglish sentence that you are awake and ready to help!"
                    )
                }
            }
            latestUserMoodText = text
            maybeAutoDetectMoodSilently(text, isLiveSession = true)
            if (com.venomai.free.secret.HumanEmotionEngine.detectMinorContext(text)) {
                sessionForcedFriendlyDueToMinor = true
            }
            if (com.venomai.free.comms.NotificationAlertFilter.isVoiceDisableCommand(text)) {
                messageAlertStore.disableByVoice()
                _messageAlertConfig.update { it.copy(alertsEnabled = false) }
            }
            com.venomai.free.rules.VenomRulesVoiceParser.extractVoiceRule(text)?.let { voiceRule ->
                if (!com.venomai.free.rules.VenomRulesVoiceParser.isBlockedBySafetyPolicy(voiceRule)) {
                    val (updated, _) = venomRulesStore.upsertRule(voiceRule, source = "voice")
                    _venomRules.value = updated
                    _venomRulesPendingRestart.value = false
                    if (isLiveSessionActive(_uiState.value.connectionState)) {
                        reconnectLiveWithCurrentState("Venom Rule applied")
                    }
                    showSnackbar("Venom Rule saved & active now: $voiceRule")
                }
            }
            if (com.venomai.free.media.MusicVoiceTriggerParser.isFavouriteSongCommand(text)) {
                val mCfg = _musicYouTubeConfig.value
                val playRes = com.venomai.free.media.MusicPlayerLauncher.playSong(appContext, mCfg.favouriteSong, mCfg.defaultMusicApp)
                playRes.onSuccess { okMsg ->
                    showSnackbar(okMsg)
                }.onFailure { err ->
                    val errMsg = err.message ?: "${mCfg.defaultMusicApp.label} app install nahi hai."
                    showSnackbar(errMsg)
                    speakWithGeminiLive(errMsg)
                }
            }
            com.venomai.free.comms.SocialVoiceScheduleParser.parseTomorrowStoryTimeMs(text)?.let { targetMs ->
                val topic = com.venomai.free.comms.PrivacyTopicFilter.pickSafeSingleWordTopic(_uiState.value.memories.map { it.text })
                val quote = com.venomai.free.comms.PrivacyTopicFilter.quoteForTopic(topic)
                scheduleSocialPost(
                    com.venomai.free.comms.ScheduledPostItem(
                        topicWord = topic,
                        quoteLine = quote,
                        platform = _socialMediaConfig.value.defaultPlatform,
                        scheduledAtMs = targetMs,
                        status = "SCHEDULED"
                    )
                )
                showSnackbar("Story scheduled for tomorrow on ${_socialMediaConfig.value.defaultPlatform.label}!")
            }
            val eval = SpeechConfidenceFilter.evaluate(
                rawTranscript = text,
                hadRecentLocalSpeech = (nowMs - lastLocalSpeechConfirmedAtMs) <= 2400L,
                isMicMuted = _uiState.value.isMuted || audioEngine.isMuted(),
                peakSpeechConfidence = recentPeakSpeechConfidence,
                languageCode = _uiState.value.settings.languageCode
            )
            when (eval.decision) {
                SpeechConfidenceFilter.TranscriptDecision.IGNORE_SILENTLY -> {
                    android.util.Log.d("VenomVoiceTurn", "[NOISE_IGNORED] ${eval.reason}")
                    return
                }
                SpeechConfidenceFilter.TranscriptDecision.REQUEST_CLARIFICATION -> {
                    android.util.Log.i("VenomVoiceTurn", "[LOW_CONF_TRANSCRIPT] ${eval.reason}")
                    _uiState.update { it.copy(statusMessage = "Audio unclear — please repeat") }
                    return
                }
                SpeechConfidenceFilter.TranscriptDecision.ACCEPT -> {
                    val recentModelText = synchronized(transcriptLock) {
                        (pendingModelTranscript.toString() + " " + lastCommittedModelText)
                    }
                    val lastAiAudioMs = maxOf(lastModelAudioAtMs, audioEngine.lastAudioPlaybackTimestampMs())
                    val isEcho = SpeechConfidenceFilter.isLikelySelfEcho(
                        incomingText = eval.cleanedText,
                        recentModelText = recentModelText,
                        msSinceAiAudio = (nowMs - lastAiAudioMs).coerceAtLeast(0L),
                        isAiActivelyPlaying = audioEngine.isActivelyPlayingAudio()
                    )
                    if (isEcho) {
                        android.util.Log.d("VenomVoiceTurn", "[SELF_ECHO_IGNORED] dropped loudspeaker echo transcript")
                        return
                    }
                    if (eval.cleanedText.length >= 2) {
                        lastConfirmedInputTranscriptAtMs = nowMs
                    }
                }
            }
            activeVoiceTurnRequestId?.let { reqId ->
                android.util.Log.i("VenomVoiceTurn", "[$reqId] INPUT_TRANSCRIPT chars=${eval.cleanedText.length}")
            }
            val lowerText = eval.cleanedText.lowercase()
            val isExplicitStopCommand = voskStopSpotter.isAcceptedStopTranscript(lowerText)
            if (isExplicitStopCommand) {
                val st = _uiState.value.connectionState
                if (st == LiveConnectionState.SPEAKING || st == LiveConnectionState.THINKING) {
                    liveClient.notifyLocalInterrupt()
                    playbackController.cancelActiveResponse(liveClient.currentSessionId(), null, "voice_stop_word")
                    audioEngine.flushPlayback()
                    _uiState.update {
                        it.copy(
                            connectionState = LiveConnectionState.LISTENING,
                            statusMessage = "Listening",
                            outputAmplitude = 0f
                        )
                    }
                }
            }
            commitPendingModelTurnIfNeeded()
            val preview = synchronized(transcriptLock) {
                val cur = pendingUserTranscript.toString()
                if (cur.isNotEmpty() && text.startsWith(cur)) {
                    pendingUserTranscript.clear()
                    pendingUserTranscript.append(text)
                } else if (cur.isEmpty() || !cur.endsWith(text)) {
                    pendingUserTranscript.append(text)
                }
                pendingUserTranscript.toString().trim()
            }
            _uiState.update { it.copy(liveInputPreview = preview) }
            com.venomai.free.data.wakeword.VenomOverlayController.resetSilenceTimer()
            if (com.venomai.free.data.wakeword.WakeWordMatcher.isVoiceCloseCommand(preview)) {
                addLog("WAKE", "Voice close command matched: '$preview'")
                dismissWakeOverlayAndSuppress(stopSession = true, reason = "voice_close_command")
            }
        }

        override fun onOutputTranscription(text: String) {
            voskStopSpotter.recordAssistantOutput(text)
            commitPendingUserTurnIfNeeded()
            val preview = synchronized(transcriptLock) {
                val cur = pendingModelTranscript.toString()
                if (cur.isNotEmpty() && text.startsWith(cur)) {
                    pendingModelTranscript.clear()
                    pendingModelTranscript.append(text)
                } else if (cur.isEmpty() || !cur.endsWith(text)) {
                    pendingModelTranscript.append(text)
                }
                pendingModelTranscript.toString().trim()
            }
            _uiState.update { it.copy(liveOutputPreview = preview) }
            if (preview.isNotBlank()) {
                com.venomai.free.jarvishud.JarvisHudOverlayController.showFromAiResponse(appContext, preview)
            }
        }

        override fun onModelTextPart(text: String) {
            val preview = synchronized(transcriptLock) {
                if (pendingModelTranscript.isEmpty()) {
                    pendingModelTranscript.append(text)
                    pendingModelTranscript.toString().trim()
                } else {
                    null
                }
            }
            if (preview != null) {
                _uiState.update { it.copy(liveOutputPreview = preview) }
            }
        }

        override fun onGroundingMetadata(
            searchQueries: List<String>,
            sources: List<com.venomai.free.data.model.SearchSourceLink>
        ) {
            val queryLabel = searchQueries.firstOrNull()?.trim().orEmpty()
                .ifBlank { if (sources.isNotEmpty()) "Google Search" else "" }
            if (queryLabel.isBlank() && sources.isEmpty()) return
            _uiState.update { state ->
                val list = state.transcripts.toMutableList()
                val idx = list.indexOfLast { it.role == TranscriptRole.VENOM }
                if (idx >= 0) {
                    val cur = list[idx]
                    val mergedSources = (cur.searchSources + sources).distinctBy { it.url }.take(5)
                    list[idx] = cur.copy(
                        searchQuery = cur.searchQuery ?: queryLabel,
                        searchSources = mergedSources
                    )
                } else {
                    list.add(
                        TranscriptMessage(
                            id = "search_${System.currentTimeMillis()}",
                            role = TranscriptRole.VENOM,
                            text = "Searched the web for \"$queryLabel\".",
                            timestampMs = System.currentTimeMillis(),
                            searchQuery = queryLabel,
                            searchSources = sources.take(5)
                        )
                    )
                }
                state.copy(transcripts = list)
            }
            com.venomai.free.jarvishud.JarvisHudOverlayController.showFromWebGrounding(
                context = appContext,
                searchQueries = searchQueries,
                sources = sources,
                summaryText = _uiState.value.liveOutputPreview
            )
        }

        override fun onToolCalls(calls: List<LiveFunctionCall>) {
            val nowMs = System.currentTimeMillis()
            val readOnlyInstantTools = setOf(
                "get_time", "get_battery", "get_calendar_agenda", "morning_daily_briefing",
                "smart_thermal_cooling_guard", "get_network_info", "get_device_info",
                "get_storage_info", "audio_routing_and_bt_info", "get_wifi_status",
                "get_bluetooth_status", "get_brightness", "get_dnd_status"
            )
            val allReadOnlyInstant = calls.isNotEmpty() && calls.all { it.name in readOnlyInstantTools }
            val isWakeUpCall = calls.any {
                it.name == "proactive_screen_companion" &&
                    (it.args["action"]?.jsonPrimitive?.contentOrNull?.trim()?.lowercase() in setOf("wake_up", "wake"))
            }
            val micIsMutedNow = _uiState.value.isMuted || audioEngine.isMuted()
            val liveUnmutedActiveTurn = liveClient.isConnected() && !micIsMutedNow && (!companionSleeping || isWakeUpCall)
            val safeForTools = allReadOnlyInstant || liveUnmutedActiveTurn || SpeechConfidenceFilter.isSafeForToolExecution(
                hasRecentConfirmedTranscript = (nowMs - lastConfirmedInputTranscriptAtMs) <= 10_000L,
                hasRecentLocalSpeech = (nowMs - lastLocalSpeechConfirmedAtMs) <= 10_000L,
                isMicMuted = micIsMutedNow,
                isRecentTextTurn = (nowMs - lastLiveTextExchangeAtMs) <= 12_000L
            )
            if (!safeForTools) {
                android.util.Log.w("VenomVoiceTurn", "[NOISE_GUARD] Blocked ${calls.size} tool call(s) without confirmed user speech")
                addLog("NOISE_GUARD", "Blocked tool execution (${calls.joinToString { it.name }}): no clear user speech confirmed")
                val blockedBatch = calls.map { call ->
                    Triple(
                        call.id,
                        call.name,
                        "Blocked: no clear user speech detected (possible background noise or muted mic). Ask user to repeat clearly if needed."
                    )
                }
                liveClient.sendToolResponses(blockedBatch)
                return
            }
            toolExecutionJob?.cancel()
            toolExecutionJob = viewModelScope.launch(kotlinx.coroutines.Dispatchers.IO) {
                _uiState.update {
                    it.copy(
                        connectionState = LiveConnectionState.THINKING,
                        statusMessage = "Thinking"
                    )
                }

                val dedupNowMs = System.currentTimeMillis()
                val seenInBatch = HashSet<String>()
                val freshCalls = mutableListOf<LiveFunctionCall>()
                val skippedDuplicateResponses = mutableListOf<Triple<String, String, String>>()
                calls.forEach { call ->
                    val sig = "${call.name}|${call.args.toString().trim().lowercase()}"
                    val prevAt = recentExecutedToolCalls[sig]
                    val isDupInBatch = !seenInBatch.add(sig)
                    val isReadOnlyFresh = call.name in readOnlyInstantTools
                    val isDupRecent = !isReadOnlyFresh && prevAt != null && (dedupNowMs - prevAt) < 8_000L
                    if (isDupInBatch || isDupRecent) {
                        addLog("DEDUP", "Skipped duplicate live tool call: ${call.name}")
                        skippedDuplicateResponses += Triple(
                            call.id,
                            call.name,
                            "Already executed just now (duplicate call skipped). Do NOT call ${call.name} again for this same action."
                        )
                    } else {
                        recentExecutedToolCalls[sig] = dedupNowMs
                        freshCalls += call
                    }
                }
                if (recentExecutedToolCalls.size > 40) {
                    recentExecutedToolCalls.entries.removeIf { dedupNowMs - it.value > 20_000L }
                }
                val executedRuns = if (freshCalls.isNotEmpty()) {
                    executeUnifiedToolBatch(freshCalls, isLiveSession = true)
                } else {
                    emptyList()
                }
                val wireBatch = executedRuns.map { run ->
                    Triple(run.call.id, run.call.name, run.wireResponse)
                } + skippedDuplicateResponses

                val sent = liveClient.sendToolResponses(wireBatch)
                if (!sent) {
                    addLog("LIVE", "Failed to send tool responses over WebSocket", isError = true)
                    val pendingReason = pendingLiveReconnectAfterTurnReason
                    if (pendingReason != null) {
                        pendingLiveReconnectAfterTurnReason = null
                        reconnectLiveWithCurrentState(pendingReason)
                    }
                }
            }
        }

        override fun onInteractionStatus(sessionId: Long, status: String) {
            handleLiveInteractionStatusImpl(sessionId, status)
        }

        override fun onInterrupted(sessionId: Long, responseId: String?) {
            com.venomai.free.keyboard.VenomKeyboardBridge.setAssistantSpeaking(false)
            val now = System.currentTimeMillis()
            val settings = _uiState.value.settings
            if ((!settings.bargeInEnabled || settings.bargeInGateMode == com.venomai.free.data.live.BargeInGateMode.NOISY_MODE) && audioEngine.isActivelyPlayingAudio()) {
                audioEngine.recordExternalInterrupt("Server Echo Suppressed (Barge-In OFF)", wasSuppressed = true)
                _uiState.update { it.copy(interruptTelemetry = audioEngine.currentInterruptTelemetry()) }
                return
            }
            if (now - lastInterruptHandledMs < 280L) {
                audioEngine.clearBargeInGate()
                _uiState.update { state ->
                    if (state.connectionState == LiveConnectionState.INTERRUPTED) {
                        state.copy(
                            connectionState = LiveConnectionState.LISTENING,
                            statusMessage = "Listening",
                            interruptTelemetry = audioEngine.currentInterruptTelemetry()
                        )
                    } else {
                        state
                    }
                }
                return
            }
            lastInterruptHandledMs = now
            audioEngine.recordExternalInterrupt("Server VAD Interrupt")
            playbackController.cancelActiveResponse(sessionId, responseId, "server_interrupted")
            audioEngine.clearBargeInGate()
            commitPendingModelTurnIfNeeded()
            val muted = _uiState.value.isMuted
            audioEngine.setMuted(muted)
            _uiState.update {
                it.copy(
                    connectionState = LiveConnectionState.LISTENING,
                    statusMessage = if (muted) "Muted" else "Listening",
                    interruptTelemetry = audioEngine.currentInterruptTelemetry()
                )
            }
        }

        override fun onTurnComplete(sessionId: Long, responseId: String?) {
            activeVoiceTurnRequestId?.let { reqId ->
                android.util.Log.i("VenomVoiceTurn", "[$reqId] TURN_COMPLETE session=$sessionId responseId=$responseId")
            }
            activeVoiceTurnRequestId = null
            val silentTranscriptFallback = synchronized(transcriptLock) {
                pendingModelTranscript.toString().trim()
            }
            val playedAudioChunks = audioChunksPlayedInTurn.getAndSet(0)
            playbackController.markResponseCompleted(sessionId, responseId)
            com.venomai.free.keyboard.VenomKeyboardBridge.setAssistantSpeaking(false)
            audioEngine.resetVadForNextTurn()
            commitPendingUserTurnIfNeeded()
            commitPendingModelTurnIfNeeded()
            // Gemini Live audio only — never invoke local Android TTS fallback (prevents 1x voice repeats)
            // Keep THINKING state alive while a non-blocking server interaction/tool is still running.
            val serverBusy = liveClient.isServerInteractionInProgress()
            _uiState.update { state ->
                if (serverBusy) {
                    state.copy(previewingVoiceId = null, connectionState = LiveConnectionState.THINKING, statusMessage = "Working...")
                } else if (state.connectionState == LiveConnectionState.SPEAKING ||
                    state.connectionState == LiveConnectionState.THINKING ||
                    state.connectionState == LiveConnectionState.INTERRUPTED ||
                    state.connectionState == LiveConnectionState.LISTENING
                ) {
                    state.copy(
                        previewingVoiceId = null,
                        connectionState = LiveConnectionState.LISTENING,
                        statusMessage = if (state.isMuted) "Muted" else "Listening"
                    )
                } else {
                    state
                }
            }
            val pendingReconnect = pendingLiveReconnectAfterTurnReason
            if (pendingReconnect != null) {
                pendingLiveReconnectAfterTurnReason = null
                viewModelScope.launch {
                    delay(1000L)
                    reconnectLiveWithCurrentState(pendingReconnect)
                }
            }
        }

        override fun onDisconnected(code: Int, reason: String) {
            stopContinuousLiveScreenVisionAndHomeMonitor()
            stopAudioAndService()
            commitPendingUserTurnIfNeeded()
            commitPendingModelTurnIfNeeded()
            addLog("LIVE", "Disconnected ($code): $reason", isError = code != 1000)
            val isQuotaOrUnsupported = code == 1008 ||
                code == 1007 ||
                reason.contains("quota", ignoreCase = true) ||
                reason.contains("exceeded", ignoreCase = true) ||
                reason.contains("RESOURCE_EXHAUSTED", ignoreCase = true) ||
                reason.contains("not found", ignoreCase = true) ||
                reason.contains("not supported", ignoreCase = true)
            val curModel = liveFallbackModelOverride ?: _uiState.value.settings.modelId
            val isExplicitNotFoundOrQuota = reason.contains("not found", ignoreCase = true) ||
                reason.contains("quota", ignoreCase = true) ||
                reason.contains("RESOURCE_EXHAUSTED", ignoreCase = true)
            // Stage 1: Retry the EXACT SAME model (e.g. gemini-3.8-live, gemini-4-live, or Custom Model) in clean compat setup mode before falling back
            if (!userRequestedStop && (code == 1007 || code == 1008 || reason.contains("not supported", ignoreCase = true)) && !liveCompatSetupMode && !isExplicitNotFoundOrQuota) {
                liveCompatSetupMode = true
                liveDisableGoogleSearchForSession = true
                addLog("LIVE", "Retrying $curModel in clean compatibility setup mode (code=$code)")
                _uiState.update {
                    it.copy(
                        connectionState = LiveConnectionState.RECONNECTING,
                        statusMessage = "Optimizing $curModel...",
                        activeLiveModelId = curModel,
                        errorBanner = null
                    )
                }
                retryJob?.cancel()
                retryJob = viewModelScope.launch {
                    delay(350L)
                    if (!userRequestedStop) connectLiveWithState()
                }
                return
            }
            if (liveDisableGoogleSearchForSession) triedLiveFallbackModels.add(curModel)
            val nextFallback = nextLiveFallbackModel(curModel, liveDisableGoogleSearchForSession)
            if (!userRequestedStop && isQuotaOrUnsupported && nextFallback != null) {
                liveDisableGoogleSearchForSession = true
                liveFallbackModelOverride = nextFallback
                triedLiveFallbackModels.add(nextFallback)
                addLog("LIVE", "Quota/model error ($reason) — switching to $nextFallback (without googleSearch).")
                _uiState.update {
                    it.copy(
                        connectionState = LiveConnectionState.RECONNECTING,
                        statusMessage = "Switching to $nextFallback...",
                        activeLiveModelId = nextFallback,
                        isUsingFallbackLiveModel = true,
                        errorBanner = null
                    )
                }
                retryJob?.cancel()
                retryJob = viewModelScope.launch {
                    delay(500L)
                    if (!userRequestedStop) connectLiveWithState()
                }
                return
            }
            _uiState.update {
                it.copy(
                    previewingVoiceId = null,
                    connectionState = LiveConnectionState.IDLE,
                    statusMessage = "Offline",
                    activeLiveModelId = null,
                    isUsingFallbackLiveModel = false,
                    errorBanner = if (code != 1000) reason else null
                )
            }
        }

        override fun onError(message: String) {
            stopAudioAndService()
            commitPendingUserTurnIfNeeded()
            commitPendingModelTurnIfNeeded()
            addLog("ERROR", message, isError = true)

            val rollbackModelId = pendingModelSwitchRollbackId
            if (rollbackModelId != null) {
                pendingModelSwitchRollbackId = null
                val restoredSettings = _uiState.value.settings.copy(modelId = rollbackModelId)
                storage.saveSettings(restoredSettings)
                addLog("MODEL_SWITCH", "Rolled back Live model to previous working model: $rollbackModelId", isError = true)
                _uiState.update {
                    it.copy(
                        settings = restoredSettings,
                        previewingVoiceId = null,
                        connectionState = LiveConnectionState.IDLE,
                        statusMessage = "Offline",
                        errorBanner = "Switched model failed ($message). Restored previous working model: $rollbackModelId.",
                        snackbarMessage = "Model switch failed — restored $rollbackModelId."
                    )
                }
                return
            }

            val isQuotaOrUnsupported = message.contains("429") ||
                message.contains("quota", ignoreCase = true) ||
                message.contains("exceeded", ignoreCase = true) ||
                message.contains("RESOURCE_EXHAUSTED", ignoreCase = true) ||
                message.contains("1008")
            val curModel = liveFallbackModelOverride ?: _uiState.value.settings.modelId
            if (liveDisableGoogleSearchForSession) triedLiveFallbackModels.add(curModel)
            val nextFallback = nextLiveFallbackModel(curModel, liveDisableGoogleSearchForSession)
            if (!userRequestedStop && isQuotaOrUnsupported && nextFallback != null) {
                liveDisableGoogleSearchForSession = true
                liveFallbackModelOverride = nextFallback
                triedLiveFallbackModels.add(nextFallback)
                addLog("LIVE", "Quota/rate error ($message) — retrying on $nextFallback without googleSearch.")
                _uiState.update {
                    it.copy(
                        connectionState = LiveConnectionState.RECONNECTING,
                        statusMessage = "Switching to $nextFallback...",
                        activeLiveModelId = nextFallback,
                        isUsingFallbackLiveModel = true,
                        errorBanner = null
                    )
                }
                retryJob?.cancel()
                retryJob = viewModelScope.launch {
                    delay(600L)
                    if (!userRequestedStop) connectLiveWithState()
                }
                return
            }

            val isAuthError = message.contains("401") ||
                message.contains("403") ||
                message.contains("API key", ignoreCase = true) ||
                isQuotaOrUnsupported

            if (message.contains("401") || message.contains("403")) {
                val httpCode = if (message.contains("403")) 403 else 401
                entitlementManager.onAuthFailure("GEMINI", httpCode, "Gemini API key rejected (HTTP $httpCode).")
                _uiState.update {
                    it.copy(
                        isApiKeyLiveVerified = false,
                        apiKeyVerificationMessage = "API key rejected (HTTP $httpCode). Access downgraded to FREE until re-verified."
                    )
                }
            }

            if (!userRequestedStop && !isAuthError && retryAttempts < MAX_AUTO_RETRIES) {
                retryAttempts++
                val attempt = retryAttempts
                val delayMs = attempt * 1500L
                addLog("LIVE", "Transient error — auto-retrying ($attempt/$MAX_AUTO_RETRIES)...")
                _uiState.update {
                    it.copy(
                        connectionState = LiveConnectionState.RECONNECTING,
                        statusMessage = "Reconnecting ($attempt/$MAX_AUTO_RETRIES)...",
                        errorBanner = null
                    )
                }
                retryJob?.cancel()
                retryJob = viewModelScope.launch {
                    delay(delayMs)
                    if (!userRequestedStop) {
                        connectLiveWithState()
                    }
                }
            } else {
                _uiState.update {
                    it.copy(
                        previewingVoiceId = null,
                        connectionState = LiveConnectionState.ERROR,
                        statusMessage = "Offline",
                        activeLiveModelId = null,
                        isUsingFallbackLiveModel = false,
                        errorBanner = aiBrain.handleFailure(message, _uiState.value.settings.apiKey)
                    )
                }
            }
        }
    }))

    internal val audioEngine: LiveAudioEngine = LiveAudioEngine(
        context = appContext,
        onPcmCaptured = { chunk ->
            val sent = liveClient.sendAudioChunk(chunk)
            if (sent) {
                val count = sentAudioPacketCounter.incrementAndGet()
                if (count % 10L == 0L || count == 1L) {
                    _uiState.update { state ->
                        state.copy(telemetry = state.telemetry.copy(packetsSent = count))
                    }
                }
            } else {
                val reqId = activeVoiceTurnRequestId
                val nowMs = System.currentTimeMillis()
                if (reqId != null && nowMs - lastAudioDropWarnMs > 2500L) {
                    lastAudioDropWarnMs = nowMs
                    android.util.Log.w("VenomVoiceTurn", "[$reqId] AUDIO_DROP socket_not_ready")
                    addLog("VOICE_TURN", "[$reqId] Audio dropped: Gemini Live socket not connected", isError = true)
                    _uiState.update {
                        it.copy(errorBanner = "Voice connection dropped before reaching Gemini. Tap Retry.")
                    }
                }
            }
        },
        onInputAmplitude = { amp ->
            val nowMs = System.currentTimeMillis()
            val cur = _uiState.value.inputAmplitude
            val isZeroTransition = (amp == 0f && cur != 0f)
            if (isZeroTransition || (nowMs - lastInputAmpUiUpdateMs.get() >= 65L && kotlin.math.abs(amp - cur) >= 0.02f)) {
                lastInputAmpUiUpdateMs.set(nowMs)
                _uiState.update { if (amp == 0f && it.inputAmplitude == 0f) it else it.copy(inputAmplitude = amp) }
            }
        },
        onOutputAmplitude = { amp ->
            val nowMs = System.currentTimeMillis()
            val cur = _uiState.value.outputAmplitude
            val isZeroTransition = (amp == 0f && cur != 0f)
            if (isZeroTransition || (nowMs - lastOutputAmpUiUpdateMs.get() >= 65L && kotlin.math.abs(amp - cur) >= 0.02f)) {
                lastOutputAmpUiUpdateMs.set(nowMs)
                _uiState.update { if (amp == 0f && it.outputAmplitude == 0f) it else it.copy(outputAmplitude = amp) }
            }
        },
        onAudioEffectsStatus = { aec, ns, agc, speaker ->
            _uiState.update { state ->
                state.copy(
                    telemetry = state.telemetry.copy(
                        aecActive = aec,
                        nsActive = ns,
                        agcActive = agc,
                        loudspeakerActive = speaker
                    )
                )
            }
        },
        onVoiceGateDecision = { decision, noiseFloor, utteranceLocked, requestId ->
            if (utteranceLocked && requestId != null) {
                activeVoiceTurnRequestId = requestId
                android.util.Log.i(
                    "VenomVoiceTurn",
                    "[$requestId] ACCEPTED owner=${decision.matchedOwnerName} sim=${decision.similarity} threshold=${decision.usedThreshold}"
                )
                addLog("VOICE_TURN", "[$requestId] ${decision.reason}")
            } else if (!decision.allowed) {
                android.util.Log.d("VenomVoiceTurn", "[BLOCKED] ${decision.reason}")
            }
            _uiState.update { state ->
                val prev = state.voiceGateTelemetry
                val isBlockedEvent = !decision.allowed
                val isAcceptedEvent = decision.allowed && decision.matchedOwnerId != null && !prev.utteranceLocked
                state.copy(
                    voiceGateTelemetry = prev.copy(
                        lastSimilarity = decision.similarity,
                        lastThreshold = decision.usedThreshold,
                        lastMatchedOwner = decision.matchedOwnerName ?: prev.lastMatchedOwner,
                        lastReason = decision.reason,
                        lastRequestId = requestId ?: prev.lastRequestId,
                        lastDecisionAllowed = decision.allowed,
                        blockedCount = if (isBlockedEvent) prev.blockedCount + 1 else prev.blockedCount,
                        acceptedCount = if (isAcceptedEvent) prev.acceptedCount + 1 else prev.acceptedCount,
                        lastEvaluatedAtMs = System.currentTimeMillis(),
                        ambientNoiseFloor = noiseFloor,
                        utteranceLocked = utteranceLocked
                    )
                )
            }
        },
        onOwnerAutoAdapt = { ownerId, incomingEmbedding ->
            val currentOwners = _uiState.value.enrolledOwners
            val target = currentOwners.firstOrNull { it.id == ownerId } ?: return@LiveAudioEngine
            val adapted = SpeakerEmbeddingEngine.adaptEmbedding(
                existing = target.embedding,
                incoming = incomingEmbedding,
                originalAnchor = target.originalEmbedding.ifEmpty { target.embedding },
                weight = 0.04f,
                minAnchorSimilarity = 0.85f
            )
            if (adapted != target.embedding) {
                val updatedList = ownerVoiceStore.upsertOwner(target.copy(embedding = adapted))
                _uiState.update { it.copy(enrolledOwners = updatedList) }
                refreshEntitlementsNow()
        syncAudioEngineOwnerGate()
        com.venomai.free.overlay.data.OverlaySettingsRepository.init(appContext)
        com.venomai.free.overlay.edge.EdgeVisionRepository.init(appContext)
        val initialPaid = _uiState.value.currentEntitlements().effectivePlan != PlanTier.FREE
        com.venomai.free.overlay.data.OverlaySettingsRepository.enforcePlanEntitlement(appContext, initialPaid)
        com.venomai.free.overlay.edge.EdgeVisionRepository.enforcePlanEntitlement(appContext, initialPaid)
            }
        },
        onSpeechConfidenceFrame = { confirmedSpeech, confidence ->
            val nowMs = System.currentTimeMillis()
            if (confirmedSpeech) {
                lastLocalSpeechConfirmedAtMs = nowMs
                if (confidence > recentPeakSpeechConfidence) {
                    recentPeakSpeechConfidence = confidence
                }
            } else if (nowMs - lastLocalSpeechConfirmedAtMs > 2000L) {
                recentPeakSpeechConfidence = confidence
            }
        },
        onSpeechTurnEnded = {
            liveClient.sendAudioStreamEnd()
            _uiState.update { state ->
                if (state.connectionState == LiveConnectionState.INTERRUPTED) {
                    state.copy(
                        connectionState = LiveConnectionState.THINKING,
                        statusMessage = "Thinking..."
                    )
                } else {
                    state
                }
            }
        },
        onPlaybackPcmForStopSpotter = { pcm, len, micRms, spkRms, aec -> voskStopSpotter.ensureInitializedAsync(); voskStopSpotter.feedPlaybackPcm(pcm, len, micRms, spkRms, aec) },
        onUserBargeIn = {
            lastInterruptHandledMs = System.currentTimeMillis()
            liveClient.notifyLocalInterrupt()
            playbackController.cancelActiveResponse(liveClient.currentSessionId(), null, "user_barge_in")
            commitPendingModelTurnIfNeeded()
            addLog("AUDIO", "Confirmed speech barge-in — flushed AI playback")
            _uiState.update { state ->
                val tel = audioEngine.currentInterruptTelemetry()
                if (state.connectionState == LiveConnectionState.SPEAKING) {
                    state.copy(
                        connectionState = LiveConnectionState.INTERRUPTED,
                        statusMessage = "Interrupted — Listening",
                        interruptTelemetry = tel
                    )
                } else {
                    state.copy(interruptTelemetry = tel)
                }
            }
        },
        onAudioError = { msg ->
            stopLiveSession()
            addLog("AUDIO", msg, isError = true)
            _uiState.update {
                it.copy(
                    connectionState = LiveConnectionState.ERROR,
                    errorBanner = msg,
                    statusMessage = "Offline"
                )
            }
        }
    )

    internal val playbackController: ResponsePlaybackController = ResponsePlaybackController(
        enqueueToAudioEngine = { pcm -> audioEngine.enqueueOutputPcm(pcm) },
        flushAudioEngine = { audioEngine.flushPlayback() },
        clearBargeInGate = { audioEngine.clearBargeInGate() },
        onDiagnosticLog = { msg -> addLog("PLAYBACK", msg) }
    )

    // Startup-safe declarations: all StateFlows, receivers, locks & lazy delegates MUST be
    // initialized BEFORE init { } because viewModelScope runs on Dispatchers.Main.immediate.
    internal val _backupRestorePhase = MutableStateFlow<BackupRestoreUiPhase>(BackupRestoreUiPhase.Idle)
    val backupRestorePhase: StateFlow<BackupRestoreUiPhase> = _backupRestorePhase.asStateFlow()
    @Volatile internal var lastAnnouncedUpdateTag: String? = null
    internal var batteryReceiver: android.content.BroadcastReceiver? = null
    @Volatile internal var isClearingViewModel = false
    internal var updateAnnounceClient: GeminiLiveClient? = null
    internal var updateAnnounceTrack: android.media.AudioTrack? = null
    internal var updateAnnounceTimeoutJob: kotlinx.coroutines.Job? = null
    internal var updateAnnouncePlaybackJob: kotlinx.coroutines.Job? = null
    internal val updateAnnounceAudioLock = Any()
    @Volatile internal var cachedVoskModelDir: java.io.File? = null

    internal val wakeWordEngine: com.venomai.free.data.wakeword.VoskWakeWordEngine by lazy {
        com.venomai.free.data.wakeword.VoskWakeWordEngine(
            onWakeDetected = { phrase, isTest -> handleWakeWordDetected(phrase, isTest) },
            onStatusChanged = { st ->
                _uiState.update { it.copy(wakeWord = it.wakeWord.copy(listeningStatus = st)) }
            },
            onError = { err ->
                addLog("WAKE", err, isError = true)
                _uiState.update {
                    it.copy(
                        wakeWord = it.wakeWord.copy(
                            listeningStatus = com.venomai.free.data.wakeword.WakeWordListeningStatus.ERROR,
                            testStatusMessage = err
                        ),
                        snackbarMessage = err
                    )
                }
            },
            rmsThresholdProvider = {
                com.venomai.free.data.wakeword.WakeWordMatcher.sensitivityToRmsThreshold(
                    _uiState.value.settings.wakeSensitivityLevel
                )
            }
        )
    }
    @Volatile internal var isDownloadingVoskModel = false


    internal val navBackStack = com.venomai.free.data.model.NavigationBackStack()

    init {
        runCatching { com.venomai.free.brain.ContextWindowManager.init(appContext) }
        runCatching { audioEngine.setVoiceGuardianEngine(voiceGuardianEngine) }
        runCatching { bindEventTriggersServiceBridge() }
        runCatching { bindAppLockScreenOffObserver() }
        runCatching { initializeGoogleAuthSession() }
        com.venomai.free.comms.MessageAlertRuntimeBus.onNotificationReceived = { event ->
            handleIncomingMessageAlert(event)
        }
        com.venomai.free.automation.AppInstallMonitorEngine.register(appContext) { directive, allowIdleVoice ->
            handleAppInstallMonitorDirective(directive, allowIdleVoice)
        }
        com.venomai.free.automation.ProductivityToolsEngine.registerVoiceCallback { directive, allowIdleVoice ->
            handleAppInstallMonitorDirective(directive, allowIdleVoice)
        }
        bindVenomKeyboardBridgeHooks()
        bindWhatsAppVoiceNoteHooks()
        viewModelScope.launch {
            voiceGuardianAssetManager.status.collect { status ->
                _voiceGuardianUiState.update { it.copy(modelStatus = status) }
            }
        }
        val loadedSettings = storage.loadSettings()
        syncMonitorConfigsFromSettings(loadedSettings)
        com.venomai.free.automation.ThermalCoolingEngine.readSnapshot(
            context = appContext,
            warningCelsius = loadedSettings.thermalWarningCelsius.toFloat(),
            autoCoolCelsius = loadedSettings.thermalAutoCoolCelsius.toFloat()
        )
        val loadedTranscripts = storage.loadTranscripts()
        val loadedMemories = memoryStore.all()
        val loadedFavContacts = favoriteContactsRepo.getContacts()
        val loadedFavSettings = favoriteContactsRepo.getSettings()
        val initialGoogleUser = googleAuthManager.getCurrentUser()
        val initialLicense = if (com.venomai.free.auth.MasterAdminConfig.isVerifiedMasterAdmin(initialGoogleUser) && initialGoogleUser != null) {
            com.venomai.free.auth.MasterAdminConfig.buildMasterAdminLicenseState(initialGoogleUser).also {
                storage.saveCustomerLicenseState(it)
            }
        } else {
            storage.loadCustomerLicenseState()
        }
        _uiState.update {
            it.copy(
                settings = loadedSettings,
                chatVisionConfig = storage.loadChatVisionConfig(),
                favoriteContacts = loadedFavContacts,
                favoriteContactsSettings = loadedFavSettings,
                userProfile = storage.loadUserProfile(),
                customInstructions = storage.loadCustomInstructions(),
                girlfriendMode = storage.loadGirlfriendMode(),
                ownerVoiceConfig = ownerVoiceStore.loadConfig(),
                enrolledOwners = ownerVoiceStore.loadOwners(),
                licenseState = initialLicense,
                appDarkMode = storage.loadAppDarkMode(),
                readingModeEnabled = storage.loadReadingModeEnabled(),
                ultraBatterySaver = storage.loadUltraBatterySaverConfig(),
                dismissedAnnouncements = storage.loadDismissedAnnouncements(),
                dailyVoiceSecondsUsed = storage.loadDailyVoiceSecondsUsed(),
                dailyGirlfriendSecondsUsed = storage.loadDailyGirlfriendSecondsUsed(),
                transcripts = loadedTranscripts,
                memories = loadedMemories,
                statusMessage = "Offline"
            )
        }
        seedConversationContextFromTranscripts(loadedTranscripts)
        syncAudioEngineOwnerGate()
        registerFaceGuardLiveVoiceBridge()
        toolsExecutor.phase1Executor = com.venomai.free.data.tools.Phase1UtilityToolsExecutor(
            context = appContext,
            isAppDarkMode = { _uiState.value.appDarkMode },
            onSetAppDarkMode = { enabled -> setAppDarkMode(enabled) },
            isReadingModeEnabled = { _uiState.value.readingModeEnabled },
            onSetReadingMode = { enabled -> setReadingModeEnabled(enabled) },
            isUltraBatterySaverEnabled = { _uiState.value.ultraBatterySaver.enabled },
            onSetUltraBatterySaver = { enabled, threshold ->
                val cur = _uiState.value.ultraBatterySaver
                val next = cur.copy(
                    enabled = enabled,
                    autoThresholdPercent = (threshold ?: cur.autoThresholdPercent).coerceIn(5, 50)
                )
                updateUltraBatterySaverConfig(next)
                next.autoThresholdPercent
            },
            loadSavedMediaVolume = { storage.loadSavedMediaVolumeForMute() },
            saveMediaVolume = { vol -> storage.saveMediaVolumeForMute(vol) },
            onRecordWebSearch = { query, sources ->
                val msg = TranscriptMessage(
                    id = "websearch_${System.currentTimeMillis()}",
                    role = TranscriptRole.VENOM,
                    text = "Searching web for \"$query\"...",
                    timestampMs = System.currentTimeMillis(),
                    searchQuery = query,
                    searchSources = sources
                )
                _uiState.update { state ->
                    val nextList = (state.transcripts + msg).takeLast(250)
                    storage.saveTranscripts(nextList)
                    state.copy(transcripts = nextList)
                }
            }
        )
        registerBatteryMonitorReceiver()
        addLog("INIT", "Venom Ai initialized (${loadedMemories.size} memories loaded)")
        analytics.logSafeEvent("venom_app_started")
        syncFreeVoiceUsageFromCloud()
        val savedLicenseKey = _uiState.value.licenseState.licenseKeyId
        val isLocalAdminOrSimKey = savedLicenseKey == com.venomai.free.auth.MasterAdminConfig.MASTER_ADMIN_LICENSE_KEY_ID ||
            savedLicenseKey.startsWith("SIM-", ignoreCase = true) ||
            com.venomai.free.auth.MasterAdminConfig.isVerifiedMasterAdmin(_authState.value.user)
        if (savedLicenseKey.isNotBlank() && !isLocalAdminOrSimKey) {
            attachActiveLicenseListener(savedLicenseKey)
        }
        viewModelScope.launch {
            rtdbRepository.serverTimeOffsetMs.collect { offsetMs ->
                _uiState.update { it.copy(serverTimeOffsetMs = offsetMs) }
            }
        }
        viewModelScope.launch {
            rtdbRepository.state.collect { remoteState ->
                val snapshot = remoteState.snapshot
                val quotaOutcome = storage.applyRemoteQuotaControl(
                    todayDate = LocalDate.now().toString(),
                    policy = snapshot.freePlanPolicy
                )
                if (quotaOutcome.actionTaken != "NONE") {
                    pushFreeVoiceUsageToCloud(quotaOutcome.voiceSeconds, quotaOutcome.gfSeconds)
                }
                var settingsChangedByPolicy = false
                var gfAutoDisabledReason: String? = null
                _uiState.update { state ->
                    val flags = snapshot.featureFlags
                    val nextEnt = PlanEntitlementEngine.resolve(
                        licenseState = state.licenseState,
                        freePolicy = snapshot.freePlanPolicy,
                        featureFlags = flags
                    )
                    val curVoiceUsed = if (quotaOutcome.actionTaken != "NONE") {
                        quotaOutcome.voiceSeconds
                    } else {
                        storage.loadDailyVoiceSecondsUsed()
                    }
                    val curGfUsed = if (quotaOutcome.actionTaken != "NONE") {
                        quotaOutcome.gfSeconds
                    } else {
                        storage.loadDailyGirlfriendSecondsUsed()
                    }
                    val gfLockedOrQuotaDone = !nextEnt.girlfriendModeAllowed ||
                        (nextEnt.dailyGirlfriendSecondsLimit >= 0 && nextEnt.isDailyGirlfriendTimeExceeded(curGfUsed))
                    val nextGirlfriend = if (gfLockedOrQuotaDone && state.girlfriendMode.enabled) {
                        val disabled = state.girlfriendMode.copy(enabled = false)
                        storage.saveGirlfriendMode(disabled)
                        gfAutoDisabledReason = if (!nextEnt.girlfriendModeAllowed) {
                            "Owner locked Girlfriend Mode on Free plan — switched to standard Venom AI."
                        } else {
                            val gfLimitTxt = PlanEntitlementEngine.formatMinutesShort(nextEnt.dailyGirlfriendSecondsLimit / 60)
                            "Daily $gfLimitTxt Free Girlfriend Mode limit reached — continuing in standard Venom AI."
                        }
                        disabled
                    } else {
                        state.girlfriendMode
                    }
                    val safeModel = PlanEntitlementEngine.sanitizeModelForPlan(state.settings.modelId, nextEnt)
                    val safeVoice = PlanEntitlementEngine.sanitizeVoiceForPlan(state.settings.voiceName, nextEnt)
                    val safeOrb = PlanEntitlementEngine.sanitizeOrbForPlan(state.settings.orbStyleId, nextEnt)
                    val nextSettings = if (
                        safeModel != state.settings.modelId ||
                        safeVoice != state.settings.voiceName ||
                        safeOrb != state.settings.orbStyleId
                    ) {
                        settingsChangedByPolicy = true
                        val sanitized = state.settings.copy(
                            modelId = safeModel,
                            voiceName = safeVoice,
                            orbStyleId = safeOrb
                        )
                        storage.saveSettings(sanitized)
                        sanitized
                    } else {
                        state.settings
                    }
                    val maint = snapshot.maintenance
                    val nextBypassTs = if (!maint.enabled || state.bypassedMaintenanceUpdatedAtMs != maint.updatedAtMs) {
                        null
                    } else {
                        state.bypassedMaintenanceUpdatedAtMs
                    }
                    state.copy(
                        rtdbState = remoteState,
                        settings = nextSettings,
                        girlfriendMode = nextGirlfriend,
                        dailyVoiceSecondsUsed = curVoiceUsed,
                        dailyGirlfriendSecondsUsed = curGfUsed,
                        bypassedMaintenanceUpdatedAtMs = nextBypassTs
                    )
                }
                syncAudioEngineOwnerGate()
                val rp = snapshot.runtimePolicy
                com.venomai.free.automation.ScreenVisionPrivacyGuard.updateRemotePolicy(
                    screenVisionEnabledGlobally = rp.screenVisionEnabledGlobally,
                    extraPackages = rp.extraVisionBlockedPackages,
                    extraKeywords = rp.extraVisionBlockedKeywords
                )
                refreshDailyStreakState(snapshot.dailyStreak)
                val current = _uiState.value
                val currentEnt = current.currentEntitlements()
                if (snapshot.featureFlags.announcementsEnabled && snapshot.announcements.isNotEmpty()) {
                    val nowServerMs = com.venomai.free.data.remote.AnnouncementEvaluator.serverNowMs(current.serverTimeOffsetMs)
                    val hasPaid = currentEnt.effectivePlan != com.venomai.free.data.model.PlanTier.FREE
                    snapshot.announcements.forEach { ann ->
                        if (ann.active &&
                            (ann.title.isNotBlank() || ann.message.isNotBlank() || ann.imageUrl.isNotBlank()) &&
                            com.venomai.free.data.remote.AnnouncementEvaluator.isAudienceEligible(ann.audience, hasPaid) &&
                            com.venomai.free.data.remote.AnnouncementEvaluator.isWithinSchedule(ann, nowServerMs)
                        ) {
                            viewModelScope.launch {
                                announcementAnalyticsTracker.recordEventOnce(
                                    ann.id,
                                    com.venomai.free.data.remote.AnnouncementAnalyticsEvent.DELIVERED
                                )
                            }
                        }
                    }
                }
                val quotaNotice = when (quotaOutcome.actionTaken) {
                    "RESET" -> if (!currentEnt.isAdminUnlimited && !current.licenseState.hasActivePaidOrEvalAccess()) {
                        val limitTxt = PlanEntitlementEngine.formatMinutesShort((currentEnt.dailyVoiceSecondsLimit / 60).coerceAtLeast(1))
                        "Admin ne sabhi Free users ka daily quota reset kar diya hai! Aapko naya $limitTxt limit mil gaya hai."
                    } else null
                    "REWIND" -> if (!currentEnt.isAdminUnlimited && !current.licenseState.hasActivePaidOrEvalAccess()) {
                        val restoredTxt = PlanEntitlementEngine.formatSecondsShort(quotaOutcome.voiceSeconds)
                        "Admin ne pichhla quota reset undo/rewind kar diya hai ($restoredTxt used restored)."
                    } else null
                    else -> null
                }
                if (quotaOutcome.actionTaken != "NONE") {
                    addLog("QUOTA", "Remote quota ${quotaOutcome.actionTaken} applied (epoch=${quotaOutcome.activeEpoch}, voice=${quotaOutcome.voiceSeconds}s, gf=${quotaOutcome.gfSeconds}s)")
                }
                if (snapshot.maintenance.enabled && !current.isMaintenanceBypassed() && isLiveSessionActive(current.connectionState)) {
                    stopLiveSession()
                    _uiState.update { it.copy(snackbarMessage = "Live session paused: Maintenance Mode is active.") }
                } else if (currentEnt.dailyVoiceSecondsLimit >= 0 &&
                    currentEnt.isDailyVoiceTimeExceeded(current.dailyVoiceSecondsUsed) &&
                    isLiveSessionActive(current.connectionState)
                ) {
                    val limitTxt = PlanEntitlementEngine.formatMinutesShort(currentEnt.dailyVoiceSecondsLimit / 60)
                    stopLiveSession()
                    _uiState.update {
                        it.copy(
                            snackbarMessage = quotaNotice ?: "Aaj ka $limitTxt Free talk limit poora ho gaya hai. License key activate karo."
                        )
                    }
                } else {
                    val policySig = "${snapshot.appConfig}|${snapshot.freePlanPolicy}|${snapshot.featureFlags}|${snapshot.supportLinks}|${snapshot.plans.hashCode()}"
                    val prevSig = lastRtdbPolicySignature
                    lastRtdbPolicySignature = policySig
                    val combinedNotice = gfAutoDisabledReason ?: quotaNotice
                    if (prevSig != null && prevSig != policySig && (isLiveSessionActive(current.connectionState) || settingsChangedByPolicy || gfAutoDisabledReason != null)) {
                        addLog("RTDB", "Live plan/policy update detected; syncing session")
                        if (isLiveSessionActive(current.connectionState)) {
                            val liveDevName = snapshot.appConfig.displayDeveloperName.trim()
                                .ifBlank { com.venomai.free.config.DeveloperIdentity.DEVELOPER_NAME }
                            val liveAppName = snapshot.appConfig.displayAppName.trim()
                                .ifBlank { com.venomai.free.config.DeveloperIdentity.APP_NAME }
                            liveClient.injectSilentContext(
                                "[AUTHORITATIVE LIVE IDENTITY UPDATE]: App name is '$liveAppName' and official developer/creator is '$liveDevName'. Use '$liveDevName' whenever asked who created you."
                            )
                            _uiState.update {
                                it.copy(snackbarMessage = combinedNotice ?: "App policy updated — syncing live session...")
                            }
                            reconnectLiveWithCurrentState("App policy updated")
                        } else if (combinedNotice != null) {
                            _uiState.update { it.copy(snackbarMessage = combinedNotice) }
                        }
                    } else if (combinedNotice != null) {
                        _uiState.update { it.copy(snackbarMessage = combinedNotice) }
                    }
                }
                val vp = snapshot.versionPolicy
                val cleanCurrent = updateManager.currentCleanVersion()
                val policyNeedsUpdate = (vp.minVersionCode > BuildConfig.VERSION_CODE) ||
                    (vp.forceUpdate && vp.latestVersionName.isNotBlank() &&
                        GitHubUpdateManager.isNewerVersion(vp.latestVersionName, cleanCurrent))
                if (policyNeedsUpdate && !rtdbTriggeredUpdateCheck && _uiState.value.updateState !is UpdateUiState.UpdateRequired) {
                    rtdbTriggeredUpdateCheck = true
                    checkForUpdates(silent = true)
                } else if (!policyNeedsUpdate) {
                    rtdbTriggeredUpdateCheck = false
                }
            }
        }
        viewModelScope.launch {
            rtdbRepository.attachMaintenanceListener()
            val synced = rtdbRepository.syncPublicSnapshot(force = false)
            if (synced.connectionState == RtdbConnectionState.ONLINE_SYNCED) {
                analytics.logSafeEvent("venom_rtdb_sync_ok")
                addLog("RTDB", "Public config synced (plans=${synced.snapshot.plans.size})")
            } else {
                analytics.logSafeEvent("venom_rtdb_sync_fallback")
                addLog("RTDB", "RTDB state=${synced.connectionState.name} (cached=${synced.isFromCache})")
            }
        }

        viewModelScope.launch {
            LiveSessionControlBus.actions.collect { action ->
                when (action) {
                    LiveNotificationAction.TOGGLE_MUTE -> toggleMute()
                    LiveNotificationAction.STOP_SESSION -> stopLiveSession()
                    LiveNotificationAction.STOP_WAKE_WORD -> setWakeWordEnabled(false)
                }
            }
        }

        viewModelScope.launch {
            com.venomai.free.data.wakeword.WakeWordServiceBus.state.collect { svc ->
                val st = _uiState.value
                if (st.settings.wakeWordEnabled && st.settings.wakeWordBackgroundEnabled && !st.wakeWord.isTestingWakeWord) {
                    _uiState.update { cur ->
                        cur.copy(
                            wakeWord = cur.wakeWord.copy(
                                listeningStatus = svc.listeningStatus,
                                lastDetectedPhrase = svc.lastDetectedPhrase.ifBlank { cur.wakeWord.lastDetectedPhrase },
                                lastWakeAtMs = if (svc.lastWakeAtMs > 0L) svc.lastWakeAtMs else cur.wakeWord.lastWakeAtMs
                            )
                        )
                    }
                }
            }
        }
        viewModelScope.launch {
            com.venomai.free.data.wakeword.WakeWordServiceBus.stopEvents.collect {
                setWakeWordEnabled(false)
            }
        }

        // Phase 9: Check Vosk offline wake-word model status & auto-resume if user enabled wake word
        refreshVoskModelStatus(autoStartIfEnabled = true)
        setupAssistantAndOverlayBridge()

        viewModelScope.launch {
            _uiState.update { it.copy(splashProgress = 0.28f, splashStageLabel = "Loading voice & profile...") }
            delay(280L)
            _uiState.update { it.copy(splashProgress = 0.56f, splashStageLabel = "Initializing AI tools & sensors...") }
            launch { checkForUpdates(silent = true) }
            delay(380L)
            _uiState.update { it.copy(splashProgress = 0.84f, splashStageLabel = "Syncing cloud & updates...") }
            delay(420L)
            _uiState.update { it.copy(splashProgress = 1.0f, splashStageLabel = "Ready") }
            delay(260L)
            _uiState.update { state ->
                if (state.currentScreen == AppScreen.Splash) {
                    state.copy(currentScreen = AppScreen.Main)
                } else {
                    state
                }
            }
        }
    }

    internal fun addLog(tag: String, rawMessage: String, isError: Boolean = false) {
        // Never allow Live or Build Studio API keys to appear in logs
        val sanitized = aiBrain.sanitizeLog(
            raw = rawMessage,
            apiKey = _uiState.value.settings.apiKey,
            extraSecrets = storage.allStoredSecrets()
        )
        val entry = AppLogEntry(System.currentTimeMillis(), tag, sanitized, isError)
        _uiState.update { state ->
            state.copy(logs = (state.logs + entry).takeLast(120))
        }
    }

    fun clearLogs() {
        _uiState.update { it.copy(logs = emptyList(), snackbarMessage = "Logs cleared.") }
    }

    fun navigateTo(screen: AppScreen) {
        val flags = _uiState.value.rtdbState.snapshot.featureFlags
        val adminBypass = hasAdminUnlimitedAccess()
        if (!adminBypass && screen == AppScreen.GirlfriendModeSection && !flags.girlfriendModeEnabled) {
            _uiState.update { it.copy(snackbarMessage = "Girlfriend Mode is currently disabled by owner config.") }
            return
        }
        if (!adminBypass && screen == AppScreen.VoiceStudioSection && !flags.voiceStudioEnabled) {
            _uiState.update { it.copy(snackbarMessage = "Voice Studio is currently disabled by owner config.") }
            return
        }
        if (!adminBypass && (screen == AppScreen.PlansLicenseSection || screen == AppScreen.BuyPlanSection) && !flags.plansScreenEnabled) {
            _uiState.update { it.copy(snackbarMessage = "Plans & License screen is currently disabled by owner config.") }
            return
        }
        val secDecision = com.venomai.free.data.remote.AdminRealtimePolicyEvaluator.evaluateSectionAccess(
            sectionName = screen.javaClass.simpleName,
            effectiveTier = _uiState.value.currentEntitlements().effectivePlan,
            snapshot = _uiState.value.rtdbState.snapshot,
            isOwnerBypass = adminBypass
        )
        if (!secDecision.allowed) {
            _uiState.update { it.copy(snackbarMessage = secDecision.reason) }
            if (secDecision.requiresUpgrade && screen != AppScreen.PlansLicenseSection && flags.plansScreenEnabled) {
                _uiState.update { it.copy(currentScreen = AppScreen.PlansLicenseSection) }
            }
            return
        }
        val sectionId = mapScreenToAppLockSection(screen)
        val lockCfg = _appLockConfig.value
        if (lockCfg.enabled && lockCfg.hasRealPin && sectionId != null &&
            sectionId in lockCfg.lockedSections && sectionId !in unlockedSectionsInSession
        ) {
            pendingLockedScreen = screen
            _isAppLocked.value = true
            return
        }
        _uiState.update { state ->
            navBackStack.onNavigate(state.currentScreen, screen)
            val parent = navBackStack.peek()
            state.copy(previousScreen = parent, currentScreen = screen)
        }
    }

    fun navigateBack() {
        _uiState.update { state ->
            val target = navBackStack.pop(state.currentScreen)
            state.copy(currentScreen = target, previousScreen = navBackStack.peek())
        }
    }

    fun selectTab(tab: MainTab) {
        navBackStack.clear()
        _uiState.update { it.copy(currentScreen = AppScreen.Main, previousScreen = AppScreen.Main, activeTab = tab) }
    }

    internal fun bindVenomKeyboardBridgeHooks() {
        com.venomai.free.keyboard.VenomKeyboardRepository.init(appContext)
        com.venomai.free.keyboard.VenomKeyboardBridge.onTranslateRequested = { sourceText ->
            viewModelScope.launch {
                val paid = isKeyboardPaidUnlocked()
                val gate = com.venomai.free.keyboard.VenomKeyboardBridge.canLiveType(isPaidPlan = paid)
                if (gate != com.venomai.free.keyboard.LiveTypeGateResult.ALLOWED) {
                    val msg = com.venomai.free.keyboard.VenomKeyboardBridge.refusalMessage(gate)
                    com.venomai.free.keyboard.VenomKeyboardBridge.updateLiveState {
                        it.copy(meaningPreview = msg, translatorModeActive = false)
                    }
                    return@launch
                }
                val targetLang = com.venomai.free.keyboard.VenomKeyboardRepository.settingsFlow.value
                    .translatorTargetLanguage.displayName
                val result = com.venomai.free.keyboard.VenomKeyboardAiEngine.translateWithPreview(
                    context = appContext,
                    text = sourceText,
                    targetLanguage = targetLang
                )
                if (!result.isSuccess) {
                    val err = result.errorMessage ?: "Translation failed."
                    com.venomai.free.keyboard.VenomKeyboardBridge.updateLiveState {
                        it.copy(meaningPreview = err, translatorModeActive = false)
                    }
                    return@launch
                }
                val enqueueRes = com.venomai.free.keyboard.VenomKeyboardBridge.enqueueLiveType(
                    text = result.translatedText.orEmpty(),
                    isPaidPlan = paid,
                    meaningPreview = result.meaningPreview,
                    autoSendAfter = false
                )
                if (enqueueRes != com.venomai.free.keyboard.LiveTypeGateResult.ALLOWED) {
                    val msg = com.venomai.free.keyboard.VenomKeyboardBridge.refusalMessage(enqueueRes)
                    com.venomai.free.keyboard.VenomKeyboardBridge.updateLiveState {
                        it.copy(meaningPreview = msg)
                    }
                }
            }
        }
        com.venomai.free.keyboard.VenomKeyboardBridge.onMicRequested = {
            if (!isKeyboardPaidUnlocked()) {
                val msg = com.venomai.free.keyboard.VenomKeyboardBridge.refusalMessage(
                    com.venomai.free.keyboard.LiveTypeGateResult.PLAN_REQUIRED
                )
                _uiState.update { it.copy(snackbarMessage = msg) }
            } else if (!com.venomai.free.keyboard.VenomKeyboardBridge.liveState.value.isPrivacyLocked) {
                viewModelScope.launch { toggleLiveSession() }
            }
        }
        com.venomai.free.keyboard.VenomKeyboardBridge.onOpenSettingsRequested = {
            navigateTo(AppScreen.VenomKeyboardStudioSection)
        }
    }

    internal fun executeVenomKeyboardStatusTool(): ToolExecutionResult {
        com.venomai.free.keyboard.VenomKeyboardRepository.init(appContext)
        val isPaid = isKeyboardPaidUnlocked()
        val settings = com.venomai.free.keyboard.VenomKeyboardRepository.settingsFlow.value
        val enabled = com.venomai.free.keyboard.VenomKeyboardBridge.isKeyboardEnabledInSystem(appContext)
        val selected = com.venomai.free.keyboard.VenomKeyboardBridge.isKeyboardSelectedAsDefault(appContext)
        val bound = com.venomai.free.keyboard.VenomKeyboardBridge.isServiceBound.value
        val privacyLocked = com.venomai.free.keyboard.VenomKeyboardBridge.liveState.value.isPrivacyLocked
        val jsonPayload = org.json.JSONObject().apply {
            put("isPaidPlan", isPaid)
            put("liveTypingEnabled", settings.liveTypingEnabled)
            put("enabledInSystem", enabled)
            put("selectedAsDefault", selected)
            put("isServiceBound", bound)
            put("isPrivacyLocked", privacyLocked)
            put("configuredProvider", settings.selectedProvider.name)
            put("configuredModel", settings.selectedModelId.ifBlank { "auto-live-fetch" })
            put("defaultSpeedPreset", settings.speedPreset.name)
        }.toString()
        return ToolExecutionResult(
            responseText = jsonPayload,
            chatNotice = if (isPaid && settings.liveTypingEnabled && (selected || bound) && !privacyLocked) {
                "keyboard ready"
            } else {
                "keyboard status checked"
            }
        )
    }

    internal fun executeVenomKeyboardReadCurrentInputTool(): ToolExecutionResult {
        if (!isKeyboardPaidUnlocked()) {
            val msg = com.venomai.free.keyboard.VenomKeyboardBridge.refusalMessage(
                com.venomai.free.keyboard.LiveTypeGateResult.PLAN_REQUIRED
            )
            return ToolExecutionResult(responseText = msg, chatNotice = "PRO/MAX required", isError = true)
        }
        val snap = com.venomai.free.keyboard.VenomKeyboardBridge.getCurrentInputSnapshot()
        if (snap.isPrivacyLocked) {
            val msg = com.venomai.free.keyboard.VenomKeyboardBridge.refusalMessage(
                com.venomai.free.keyboard.LiveTypeGateResult.PRIVACY_LOCKED
            )
            return ToolExecutionResult(responseText = msg, chatNotice = "privacy lock ON", isError = true)
        }
        if (!com.venomai.free.keyboard.VenomKeyboardBridge.isServiceBound.value) {
            val msg = com.venomai.free.keyboard.VenomKeyboardBridge.refusalMessage(
                com.venomai.free.keyboard.LiveTypeGateResult.IME_NOT_ACTIVE
            )
            return ToolExecutionResult(responseText = msg, chatNotice = "keyboard inactive", isError = true)
        }
        val payload = org.json.JSONObject().apply {
            put("beforeCursor", snap.beforeCursor)
            put("afterCursor", snap.afterCursor)
            put("selectedText", snap.selectedText)
            put("clipboardSnippet", if (snap.beforeCursor.isBlank() && snap.afterCursor.isBlank()) snap.clipboardSnippet else "")
        }.toString()
        return ToolExecutionResult(responseText = payload, chatNotice = "read input box")
    }

    internal fun executeVenomKeyboardLiveTypeTool(call: LiveFunctionCall): ToolExecutionResult {
        val rawText = call.args["text"]?.jsonPrimitive?.contentOrNull.orEmpty()
        val text = com.venomai.free.keyboard.VenomKeyboardBridge.sanitizeKeyboardPayload(rawText)
        val replaceChars = call.args["replacePreviousChars"]?.jsonPrimitive?.contentOrNull
            ?.toIntOrNull()?.coerceAtLeast(0) ?: 0
        val speedPreset = com.venomai.free.keyboard.KeyboardSpeedPreset.fromRaw(
            call.args["speedPreset"]?.jsonPrimitive?.contentOrNull
        )
        val meaningPreview = call.args["meaningPreview"]?.jsonPrimitive?.contentOrNull
            ?.trim()?.takeIf { it.isNotEmpty() }
        val gate = com.venomai.free.keyboard.VenomKeyboardBridge.enqueueLiveType(
            text = text,
            isPaidPlan = isKeyboardPaidUnlocked(),
            speedPreset = speedPreset,
            replacePreviousChars = replaceChars,
            meaningPreview = meaningPreview,
            autoSendAfter = false
        )
        return if (gate == com.venomai.free.keyboard.LiveTypeGateResult.ALLOWED) {
            val action = if (replaceChars > 0) "correcting $replaceChars char(s) & typing" else "live-typing"
            ToolExecutionResult(
                responseText = "Venom Keyboard started $action (${text.length} chars). Manual Send required.",
                chatNotice = "Venom Keyboard live typing"
            )
        } else {
            val msg = com.venomai.free.keyboard.VenomKeyboardBridge.refusalMessage(gate)
            ToolExecutionResult(responseText = msg, chatNotice = "keyboard blocked", isError = true)
        }
    }

    internal fun executeSetUiDesignTool(call: LiveFunctionCall): ToolExecutionResult {
        val rawTheme = call.args["theme"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
        val state = _uiState.value
        val ent = state.currentEntitlements()
        if (rawTheme.equals("list", ignoreCase = true)) {
            val names = UiDesignTheme.entries.joinToString(", ") { it.displayName }
            return ToolExecutionResult(
                responseText = "Available UI/UX Design Themes (${UiDesignTheme.entries.size}): $names",
                chatNotice = "${UiDesignTheme.entries.size} UI themes"
            )
        }
        val lowerTheme = rawTheme.lowercase()
        val wantsCycle = lowerTheme.isBlank() ||
            lowerTheme in setOf("next", "change", "switch", "random", "agla", "badlo", "new", "another", "dusra")
        val target = if (wantsCycle) {
            val allowed = UiDesignTheme.entries.filter { ent.isUiDesignAllowed(it.id) }
            val pool = if (allowed.isNotEmpty()) allowed else listOf(UiDesignTheme.DEFAULT)
            val curIdx = pool.indexOfFirst { it.id == state.settings.uiDesignThemeId }
            pool[(curIdx + 1) % pool.size]
        } else {
            UiDesignTheme.resolveByQuery(rawTheme)
                ?: UiDesignTheme.entries.firstOrNull {
                    it.displayName.contains(lowerTheme, ignoreCase = true) ||
                        it.id.contains(lowerTheme.replace(" ", "_"), ignoreCase = true)
                }
        } ?: return ToolExecutionResult(
            responseText = "Unknown UI Design theme '$rawTheme'. Available: ${UiDesignTheme.entries.joinToString(", ") { it.displayName }}.",
            chatNotice = "Unknown UI theme",
            isError = true
        )
        if (!ent.isUiDesignAllowed(target.id)) {
            navigateTo(AppScreen.PlansLicenseSection)
            return ToolExecutionResult(
                responseText = "locked: UI Design '${target.displayName}' requires PRO or MAX plan. Opened Upgrade Plan screen.",
                chatNotice = "PRO UI Theme locked",
                isError = true
            )
        }
        val updated = state.settings.copy(uiDesignThemeId = target.id)
        storage.saveSettings(updated)
        syncMonitorConfigsFromSettings(updated)
        _uiState.update {
            it.copy(
                settings = updated,
                snackbarMessage = "UI Design set to ${target.displayName}."
            )
        }
        return ToolExecutionResult(
            responseText = "UI Design theme switched to ${target.displayName} (${target.id}) across the entire app.",
            chatNotice = "UI -> ${target.displayName}"
        )
    }

    // PHASE 5: LIVE CAMERA VISION PIP (STRICT PRIVACY: 0% STREAM WHEN OFF)
    internal fun executeChangeLanguageTool(call: LiveFunctionCall, isLiveSession: Boolean): ToolExecutionResult {
        val action = call.args["action"]?.jsonPrimitive?.contentOrNull?.trim()?.lowercase().orEmpty()
        val rawLang = call.args["language"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
        val state = _uiState.value

        if (action == "list") {
            val sample = VenomLanguageCatalog.allLanguages.take(18).joinToString(", ") { "${it.name} [${it.bcp47Code}]" }
            return ToolExecutionResult(
                responseText = "Venom A.I. supports ${VenomLanguageCatalog.allLanguages.size} languages (Default: Hinglish) across Indian, Global, Asian, European, Middle Eastern, and African families. Highlights: $sample, and ${VenomLanguageCatalog.allLanguages.size - 18} more in Identity & Language Studio.",
                chatNotice = "${VenomLanguageCatalog.allLanguages.size} languages"
            )
        }
        if (action == "get_current") {
            val curLang = VenomLanguageCatalog.getOrDefault(state.settings.preferredLanguageId)
            val vGender = VenomGenderOption.fromId(state.settings.venomGender)
            val uGender = state.userProfile.gender.ifBlank { "Not set" }
            return ToolExecutionResult(
                responseText = "Active language is ${curLang.name} (${curLang.nativeName}, ${curLang.bcp47Code}), 100+ auto-understand is ${if (state.settings.understandAllLanguages) "ON" else "OFF"}, Venom A.I. gender is ${vGender.label}, and user gender is $uGender.",
                chatNotice = curLang.name
            )
        }

        val catalogMatch = VenomLanguageCatalog.findByIdOrQuery(rawLang)
        val legacySelection = if (catalogMatch == null) AppToolRegistry.resolveLanguageSelection(rawLang) else null
        if (catalogMatch == null && legacySelection == null) {
            return ToolExecutionResult(
                responseText = "Could not match language '$rawLang' in the ${VenomLanguageCatalog.allLanguages.size}-language catalog. Try Hinglish, Hindi, English, Urdu, Bengali, Tamil, Telugu, Marathi, Arabic, Spanish, French, Japanese, etc.",
                chatNotice = "unsupported language",
                isError = true
            )
        }

        val targetLangId = catalogMatch?.id ?: VenomLanguageCatalog.DEFAULT_LANGUAGE_ID
        val targetCode = catalogMatch?.bcp47Code ?: legacySelection?.locale?.code ?: "hi-IN"
        val targetLabel = catalogMatch?.name ?: legacySelection?.displayLabel ?: "Hinglish (Default)"
        val companionLabel = when {
            targetLangId == "hinglish" -> "Hinglish"
            targetLangId == "hindi" -> "Hindi"
            legacySelection != null -> legacySelection.companionLanguageLabel
            else -> targetLabel
        }

        val nextAllowed = (state.settings.effectiveAllowedLanguageIds() + targetLangId)
        val updatedSettings = state.settings.copy(
            preferredLanguageId = targetLangId,
            allowedLanguageIds = nextAllowed,
            languageCode = targetCode
        )
        storage.saveSettings(updatedSettings)
        val updatedGf = if (state.girlfriendMode.conversationLanguage != companionLabel) {
            val nextGf = state.girlfriendMode.copy(conversationLanguage = companionLabel)
            storage.saveGirlfriendMode(nextGf).getOrNull() ?: state.girlfriendMode
        } else {
            state.girlfriendMode
        }

        _uiState.update {
            it.copy(
                settings = updatedSettings,
                girlfriendMode = updatedGf,
                snackbarMessage = "Assistant language set to $targetLabel."
            )
        }
        if (isLiveSession && liveClient.isConnected()) {
            liveClient.injectSilentContext("[LANGUAGE STUDIO UPDATED]: Active primary language is now $targetLabel ($targetCode). Selected whitelist: ${nextAllowed.joinToString(", ")}. Apply immediately.")
            pendingLiveReconnectAfterTurnReason = "Language switched to $targetLabel"
        }
        return ToolExecutionResult(
            responseText = "Assistant response and speech language switched to $targetLabel [$targetCode] and persisted. Note: App UI buttons/labels remain English, while Venom A.I. STT/TTS and replies now use $targetLabel.",
            chatNotice = "Lang -> $targetCode"
        )
    }

    // TOOL 3: CUSTOM INSTRUCTIONS MANAGER
    internal fun executeManageCustomInstructionsTool(
        call: LiveFunctionCall,
        isLiveSession: Boolean
    ): ToolExecutionResult {
        val action = call.args["action"]?.jsonPrimitive?.contentOrNull?.trim()?.lowercase().orEmpty()
        val content = call.args["content"]?.jsonPrimitive?.contentOrNull.orEmpty()
        val target = call.args["target"]?.jsonPrimitive?.contentOrNull.orEmpty()
        val confirm = call.args["confirm"]?.jsonPrimitive?.booleanOrNull ?: false

        val state = _uiState.value
        val ent = state.currentEntitlements()
        if (action in setOf("add", "edit", "enable") && !ent.customInstructionsAllowed) {
            return ToolExecutionResult(
                responseText = "Global Custom Instructions require PRO or MAX plan (Current: ${ent.effectivePlan.label}).",
                chatNotice = "PRO/MAX required",
                isError = true
            )
        }
        val maxChars = if (ent.maxCustomInstructionChars > 0) {
            ent.maxCustomInstructionChars
        } else {
            GlobalCustomInstructionsConfig.MAX_CHARS
        }

        return when (val outcome = AppToolRegistry.applyCustomInstructionMutation(
            current = state.customInstructions,
            action = action,
            content = content,
            target = target,
            confirm = confirm,
            maxChars = maxChars
        )) {
            is CustomInstructionMutationResult.Success -> {
                if (outcome.updatedConfig != state.customInstructions) {
                    val clean = outcome.updatedConfig
                    storage.saveCustomInstructions(clean)
                    _uiState.update {
                        it.copy(
                            customInstructions = clean,
                            snackbarMessage = "Custom Instructions updated."
                        )
                    }
                    if (isLiveSession) {
                        pendingLiveReconnectAfterTurnReason = "Custom instructions updated"
                    }
                }
                ToolExecutionResult(
                    responseText = outcome.summary,
                    chatNotice = "instructions: $action"
                )
            }
            is CustomInstructionMutationResult.NeedsConfirmation -> {
                ToolExecutionResult(
                    responseText = outcome.promptMessage,
                    chatNotice = "confirm delete?",
                    isError = false
                )
            }
            is CustomInstructionMutationResult.NeedsClarification -> {
                ToolExecutionResult(
                    responseText = outcome.message,
                    chatNotice = "clarification needed",
                    isError = false
                )
            }
            is CustomInstructionMutationResult.Error -> {
                ToolExecutionResult(
                    responseText = "Custom Instructions error: ${outcome.message}",
                    chatNotice = "instruction rejected",
                    isError = true
                )
            }
        }
    }

    // TOOL 4: GEMINI LIVE MODEL SWITCH
    internal fun executeToggleGirlfriendModeTool(
        call: LiveFunctionCall,
        isLiveSession: Boolean
    ): ToolExecutionResult {
        val enabled = AppToolRegistry.resolveGirlfriendToggleEnabled(call.args)
            ?: return ToolExecutionResult(
                responseText = "Invalid argument: 'enabled' boolean (true or false) is required.",
                chatNotice = "missing enabled flag",
                isError = true
            )

        val state = _uiState.value
        val current = state.girlfriendMode
        val ent = state.currentEntitlements()

        if (enabled && !ent.girlfriendModeAllowed) {
            return ToolExecutionResult(
                responseText = "Girlfriend Mode is currently locked on the ${ent.effectivePlan.label} plan by Admin. Upgrade to PRO/MAX or enable it in Admin config.",
                chatNotice = "Girlfriend Mode locked",
                isError = true
            )
        }
        val gfUsed = storage.loadDailyGirlfriendSecondsUsed()
        if (enabled && ent.dailyGirlfriendSecondsLimit >= 0 && ent.isDailyGirlfriendTimeExceeded(gfUsed)) {
            val gfLimitTxt = PlanEntitlementEngine.formatMinutesShort(ent.dailyGirlfriendSecondsLimit / 60)
            return ToolExecutionResult(
                responseText = "Today's $gfLimitTxt Free Girlfriend Mode limited time is finished. Upgrade to PRO/MAX for unlimited Girlfriend Mode.",
                chatNotice = "GF daily limit reached",
                isError = true
            )
        }

        if (current.enabled == enabled) {
            return ToolExecutionResult(
                responseText = if (enabled) {
                    "Girlfriend Mode is already ON (${current.companionName})."
                } else {
                    "Girlfriend Mode is already OFF; normal Venom AI mode is active."
                },
                chatNotice = if (enabled) "GF Mode already ON" else "Normal mode active"
            )
        }

        val saved = storage.saveGirlfriendMode(current.copy(enabled = enabled))
        val clean = saved.getOrElse { err ->
            return ToolExecutionResult(
                responseText = "Unable to update Girlfriend Mode: ${err.message ?: "invalid configuration"}",
                chatNotice = "GF update failed",
                isError = true
            )
        }

        _uiState.update {
            it.copy(
                girlfriendMode = clean,
                settings = it.settings.copy(girlfriendVoiceName = clean.femaleVoiceId),
                snackbarMessage = if (enabled) {
                    "Girlfriend Mode ON (${clean.companionName})."
                } else {
                    "Girlfriend Mode OFF. Normal Venom AI mode restored."
                }
            )
        }
        if (isLiveSession) {
            pendingLiveReconnectAfterTurnReason = if (enabled) "Girlfriend Mode enabled" else "Normal assistant mode restored"
        }
        return ToolExecutionResult(
            responseText = if (enabled) {
                "Girlfriend Mode turned ON (${clean.companionName}, female voice ${clean.femaleVoiceId}, language ${clean.conversationLanguage}) and persisted."
            } else {
                "Girlfriend Mode turned OFF and normal Venom AI mode restored (${state.settings.voiceName}, ${state.settings.voicePersonality})."
            },
            chatNotice = if (enabled) "GF Mode ON (${clean.companionName})" else "GF Mode OFF"
        )
    }

    // TOOL 8: GF NAME MANAGER
    internal fun executeManageGfNameTool(
        call: LiveFunctionCall,
        isLiveSession: Boolean
    ): ToolExecutionResult {
        val action = call.args["action"]?.jsonPrimitive?.contentOrNull?.trim()?.lowercase().orEmpty()
        val rawName = call.args["name"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
        val state = _uiState.value
        val current = state.girlfriendMode

        return when (action) {
            "get" -> ToolExecutionResult(
                responseText = "Current Girlfriend Mode companion name is '${current.companionName}' (Girlfriend Mode is currently ${if (current.enabled) "ON" else "OFF"}).",
                chatNotice = "GF name: ${current.companionName}"
            )
            "reset" -> {
                val updated = current.copy(companionName = GirlfriendModeConfig.DEFAULT_NAME)
                val saved = storage.saveGirlfriendMode(updated).getOrElse { err ->
                    return ToolExecutionResult(
                        responseText = "Failed to reset companion name: ${err.message}",
                        chatNotice = "reset failed",
                        isError = true
                    )
                }
                _uiState.update {
                    it.copy(
                        girlfriendMode = saved,
                        snackbarMessage = "Companion name reset to ${saved.companionName}."
                    )
                }
                if (isLiveSession && saved.enabled) {
                    pendingLiveReconnectAfterTurnReason = "Companion name reset to ${saved.companionName}"
                }
                ToolExecutionResult(
                    responseText = "Girlfriend Mode companion name reset to default '${saved.companionName}' and saved.",
                    chatNotice = "GF name -> ${saved.companionName}"
                )
            }
            "set" -> {
                val check = GirlfriendModeConfig.validateCompanionName(rawName)
                if (check.isFailure) {
                    val errMsg = check.exceptionOrNull()?.message ?: "Invalid companion name."
                    return ToolExecutionResult(
                        responseText = "Invalid companion name '$rawName': $errMsg",
                        chatNotice = "invalid GF name",
                        isError = true
                    )
                }
                val validName = check.getOrThrow()
                val saved = storage.saveGirlfriendMode(current.copy(companionName = validName)).getOrElse { err ->
                    return ToolExecutionResult(
                        responseText = "Failed to save companion name: ${err.message}",
                        chatNotice = "save failed",
                        isError = true
                    )
                }
                _uiState.update {
                    it.copy(
                        girlfriendMode = saved,
                        snackbarMessage = "Girlfriend Mode name updated to ${saved.companionName}."
                    )
                }
                if (isLiveSession && saved.enabled) {
                    pendingLiveReconnectAfterTurnReason = "Companion name set to ${saved.companionName}"
                }
                ToolExecutionResult(
                    responseText = "Girlfriend Mode companion name updated to '${saved.companionName}' and persisted.${
                        if (!saved.enabled) " Note: Girlfriend Mode is currently OFF, so this name will apply as soon as Girlfriend Mode is enabled." else ""
                    }",
                    chatNotice = "GF name -> ${saved.companionName}"
                )
            }
            else -> ToolExecutionResult(
                responseText = "Unsupported GF name action '$action'. Use get, set, or reset.",
                chatNotice = "invalid GF name action",
                isError = true
            )
        }
    }

    internal fun isLiveSessionActive(state: LiveConnectionState): Boolean {
        return state == LiveConnectionState.LISTENING ||
            state == LiveConnectionState.SPEAKING ||
            state == LiveConnectionState.THINKING ||
            state == LiveConnectionState.INTERRUPTED
    }

    fun updateSettings(
        feedback: String = "Configuration updated.",
        transform: (VenomSettings) -> VenomSettings
    ) {
        val ent = _uiState.value.currentEntitlements()
        val rawUpdated = transform(_uiState.value.settings)
        if (rawUpdated.modelId != _uiState.value.settings.modelId && !ent.isModelAllowed(rawUpdated.modelId)) {
            _uiState.update {
                it.copy(snackbarMessage = "Model '${rawUpdated.modelId}' requires a higher plan (Current: ${ent.effectivePlan.label}).")
            }
            return
        }
        if (rawUpdated.orbStyleId != _uiState.value.settings.orbStyleId && !ent.isOrbAllowed(rawUpdated.orbStyleId)) {
            _uiState.update {
                it.copy(snackbarMessage = "ORB style '${rawUpdated.orbStyleId}' requires PRO or MAX plan.")
            }
            return
        }
        val prevSettings = _uiState.value.settings
        val prevModelId = prevSettings.modelId
        val updated = rawUpdated.copy(
            modelId = VenomPresets.normalizeCustomModelId(rawUpdated.modelId).ifBlank { prevModelId }
        )
        val modelChanged = updated.modelId != prevModelId
        val voiceChanged = updated.voiceName != prevSettings.voiceName ||
            updated.girlfriendVoiceName != prevSettings.girlfriendVoiceName
        val langChanged = updated.languageCode != prevSettings.languageCode ||
            updated.preferredLanguageId != prevSettings.preferredLanguageId
        if (modelChanged) {
            liveFallbackModelOverride = null
            liveDisableGoogleSearchForSession = false
            liveCompatSetupMode = false
            triedLiveFallbackModels.clear()
        }
        storage.saveSettings(updated)
        val currentConn = _uiState.value.connectionState
        val isLiveActive = currentConn == LiveConnectionState.LISTENING ||
            currentConn == LiveConnectionState.SPEAKING ||
            currentConn == LiveConnectionState.THINKING ||
            currentConn == LiveConnectionState.INTERRUPTED
        _uiState.update {
            it.copy(
                settings = updated,
                isBargeInEnabled = updated.bargeInEnabled,
                activeLiveModelId = if (modelChanged) updated.modelId else it.activeLiveModelId,
                isUsingFallbackLiveModel = if (modelChanged) false else it.isUsingFallbackLiveModel,
                snackbarMessage = if ((modelChanged || voiceChanged) && isLiveActive) "$feedback — updating Live session..." else feedback
            )
        }
        val diffs = com.venomai.free.brain.LiveSettingsReactionEngine.describeSettingsChanges(prevSettings, updated)
        if ((modelChanged || voiceChanged || langChanged) && isLiveActive && updated.hasApiKey) {
            if (diffs.isNotEmpty()) {
                pendingVoicePreviewPrompt = com.venomai.free.brain.LiveSettingsReactionEngine.buildInstantReactionPrompt(diffs.joinToString("; "))
            }
            stopAudioAndService()
            liveClient.disconnect()
            connectLiveWithState(settings = updated)
        } else if (diffs.isNotEmpty() && isLiveActive) {
            notifyInstantLiveSettingChange(diffs.joinToString("; "))
        }
    }

    fun dismissApiKeyDialog() = _uiState.update { it.copy(showApiKeyMissingDialog = false) }
    fun requestClearChat() = _uiState.update { it.copy(showClearChatDialog = true) }
    fun dismissClearChatDialog() = _uiState.update { it.copy(showClearChatDialog = false) }
    fun requestResetSettings() = _uiState.update { it.copy(showResetSettingsDialog = true) }
    fun dismissResetSettingsDialog() = _uiState.update { it.copy(showResetSettingsDialog = false) }
    fun confirmResetSettings() {
        stopLiveSession()
        rtdbRepository.detachLicenseListener()
        storage.clearAll()
        storage.clearUserProfile()
        storage.clearGirlfriendMode()
        storage.clearCustomerLicenseState()
        memoryStore.clearAll()
        _uiState.update {
            it.copy(
                settings = VenomSettings(),
                userProfile = UserPersonalProfile(),
                customInstructions = GlobalCustomInstructionsConfig(),
                girlfriendMode = GirlfriendModeConfig.defaultConfig(),
                licenseState = CustomerLicenseState(authorizedDeviceId = storage.getOrCreateDeviceInstallId()),
                transcripts = emptyList(),
                memories = emptyList(),
                liveInputPreview = "",
                liveOutputPreview = "",
                showResetSettingsDialog = false,
                statusMessage = "Offline",
                snackbarMessage = "All local settings, memories, and transcripts cleared."
            )
        }
    }

    fun dismissInstallPermissionDialog() = _uiState.update { it.copy(showInstallPermissionDialog = false) }
    fun dismissErrorBanner() = _uiState.update { it.copy(errorBanner = null) }
    fun showSnackbar(message: String) = _uiState.update { it.copy(snackbarMessage = message) }
    fun consumeSnackbar() = _uiState.update { it.copy(snackbarMessage = null) }
    fun notifyPermissionDenied(message: String) = _uiState.update { it.copy(errorBanner = aiBrain.handleFailure(message, _uiState.value.settings.apiKey)) }

    companion object {
        internal const val MAX_CONTEXT_MESSAGES = 80
        internal const val MAX_AUTO_RETRIES = 2
        const val COMPAT_LIVE_FALLBACK_MODEL = com.venomai.free.data.live.GeminiLiveModelCatalog.DEFAULT_STABLE_FALLBACK_MODEL
        val LIVE_FALLBACK_CHAIN = com.venomai.free.data.live.GeminiLiveModelCatalog.STATIC_STABLE_FALLBACK_CHAIN

        fun resolveNextLiveFallbackModel(
            currentModelId: String,
            googleSearchDisabled: Boolean,
            triedFallbackModels: Set<String>,
            dynamicLiveModels: List<String> = emptyList()
        ): String? {
            val effectiveChain = com.venomai.free.data.live.GeminiLiveModelCatalog.effectiveFallbackChain(dynamicLiveModels)
            if (!googleSearchDisabled && currentModelId in effectiveChain && currentModelId !in triedFallbackModels) {
                return currentModelId
            }
            return effectiveChain.firstOrNull { candidate ->
                candidate != currentModelId && candidate !in triedFallbackModels
            }
        }
        internal const val NOTIF_WEBSITE_ID = 4101
        internal const val NOTIF_ANDROID_ID = 4102
    }

    internal fun syncFreeVoiceUsageFromCloud() {
        viewModelScope.launch {
            val today = LocalDate.now().toString()
            val deviceHash = storage.getPermanentDeviceQuotaHash()
            val localVoice = storage.loadDailyVoiceSecondsUsed()
            val localGf = storage.loadDailyGirlfriendSecondsUsed()
            val activeEpoch = storage.loadAppliedQuotaEpoch()
            val (mergedVoice, mergedGf) = rtdbRepository.syncFreeVoiceUsage(
                deviceHash, today, localVoice, localGf, activeEpoch
            )
            val savedVoice = storage.setDailyVoiceSecondsUsed(mergedVoice)
            val savedGf = storage.setDailyGirlfriendSecondsUsed(mergedGf)
            _uiState.update {
                it.copy(
                    dailyVoiceSecondsUsed = savedVoice,
                    dailyGirlfriendSecondsUsed = savedGf
                )
            }
        }
    }

    internal fun startFreeVoiceUsageTickerIfNeeded() {
        freeVoiceTimerJob?.cancel()
        freeVoiceTimerJob = viewModelScope.launch {
            var tickCount = 0
            while (true) {
                kotlinx.coroutines.delay(1000L)
                val state = _uiState.value
                val isLive = isLiveSessionActive(state.connectionState)
                if (!isLive) {
                    if (state.isFreeVoiceMeterActive) {
                        _uiState.update { it.copy(isFreeVoiceMeterActive = false) }
                    }
                    if (state.connectionState == LiveConnectionState.IDLE || state.connectionState == LiveConnectionState.ERROR) {
                        break
                    }
                    continue
                }
                val ent = PlanEntitlementEngine.resolve(
                    state.licenseState,
                    state.rtdbState.snapshot.freePlanPolicy,
                    state.rtdbState.snapshot.featureFlags
                )
                if (ent.dailyVoiceSecondsLimit < 0) {
                    if (state.isFreeVoiceMeterActive) {
                        _uiState.update { it.copy(isFreeVoiceMeterActive = false) }
                    }
                    continue
                }
                val currentUsed = storage.loadDailyVoiceSecondsUsed()
                if (ent.isDailyVoiceTimeExceeded(currentUsed)) {
                    val curGf = storage.loadDailyGirlfriendSecondsUsed()
                    pushFreeVoiceUsageToCloud(currentUsed, curGf)
                    val limitTxt = PlanEntitlementEngine.formatMinutesShort(ent.dailyVoiceSecondsLimit / 60)
                    addLog("LICENSE", "Daily Free talk limit ($limitTxt) reached; ending live session.")
                    stopLiveSession()
                    _uiState.update {
                        it.copy(
                            dailyVoiceSecondsUsed = currentUsed,
                            isFreeVoiceMeterActive = false,
                            snackbarMessage = "Aaj ka $limitTxt Free talk limit poora ho gaya hai. Unlimited access & tools ke liye license key activate karo."
                        )
                    }
                    break
                }
                val currentGfUsed = storage.loadDailyGirlfriendSecondsUsed()
                if (ent.dailyGirlfriendSecondsLimit >= 0 && state.girlfriendMode.enabled && ent.isDailyGirlfriendTimeExceeded(currentGfUsed)) {
                    val disabled = state.girlfriendMode.copy(enabled = false)
                    storage.saveGirlfriendMode(disabled)
                    val gfLimitTxt = PlanEntitlementEngine.formatMinutesShort(ent.dailyGirlfriendSecondsLimit / 60)
                    addLog("GIRLFRIEND_MODE", "Free GF daily limit ($gfLimitTxt) reached; reverting to standard Venom AI.")
                    pushFreeVoiceUsageToCloud(currentUsed, currentGfUsed)
                    _uiState.update {
                        it.copy(
                            girlfriendMode = disabled,
                            dailyGirlfriendSecondsUsed = currentGfUsed,
                            snackbarMessage = "Aaj ka $gfLimitTxt Free Girlfriend Mode limited time poora ho gaya hai! Standard Venom AI continue hai."
                        )
                    }
                    reconnectLiveWithCurrentState("Free Girlfriend Mode daily limit reached")
                    continue
                }
                val nowMs = System.currentTimeMillis()
                val aiActive = state.connectionState == LiveConnectionState.SPEAKING ||
                    state.connectionState == LiveConnectionState.THINKING ||
                    state.connectionState == LiveConnectionState.INTERRUPTED
                val recentTextTurn = (nowMs - lastLiveTextExchangeAtMs) <= 2500L
                val recentSpeechTranscript = (nowMs - lastConfirmedInputTranscriptAtMs) <= 1200L
                val isTalkingNow = aiActive ||
                    recentTextTurn ||
                    recentSpeechTranscript ||
                    audioEngine.isConversationActivelyOngoing(hangoverMs = 950L)
                if (state.isFreeVoiceMeterActive != isTalkingNow) {
                    _uiState.update { it.copy(isFreeVoiceMeterActive = isTalkingNow) }
                }
                if (!isTalkingNow) {
                    // Mic open/idle or muted in silence: keep Free quota paused until real conversation resumes
                    continue
                }
                val nextSeconds = storage.addDailyVoiceSecondsUsed(1)
                val gfActive = ent.dailyGirlfriendSecondsLimit >= 0 && state.girlfriendMode.enabled
                val nextGfSeconds = if (gfActive) storage.addDailyGirlfriendSecondsUsed(1) else currentGfUsed
                _uiState.update {
                    it.copy(
                        dailyVoiceSecondsUsed = nextSeconds,
                        dailyGirlfriendSecondsUsed = nextGfSeconds
                    )
                }
                tickCount++
                if (tickCount % 10 == 0) {
                    pushFreeVoiceUsageToCloud(nextSeconds, nextGfSeconds)
                }
                if (ent.isDailyVoiceTimeExceeded(nextSeconds)) {
                    pushFreeVoiceUsageToCloud(nextSeconds, nextGfSeconds)
                    val limitTxt = PlanEntitlementEngine.formatMinutesShort(ent.dailyVoiceSecondsLimit / 60)
                    addLog("LICENSE", "Daily Free talk limit ($limitTxt) reached; ending live session.")
                    stopLiveSession()
                    _uiState.update {
                        it.copy(
                            snackbarMessage = "Aaj ka $limitTxt Free talk limit poora ho gaya hai. Unlimited access & tools ke liye license key activate karo."
                        )
                    }
                    break
                } else if (gfActive && ent.isDailyGirlfriendTimeExceeded(nextGfSeconds)) {
                    pushFreeVoiceUsageToCloud(nextSeconds, nextGfSeconds)
                    val disabled = state.girlfriendMode.copy(enabled = false)
                    storage.saveGirlfriendMode(disabled)
                    val gfLimitTxt = PlanEntitlementEngine.formatMinutesShort(ent.dailyGirlfriendSecondsLimit / 60)
                    addLog("GIRLFRIEND_MODE", "Free GF daily limit ($gfLimitTxt) reached; reverting to standard Venom AI.")
                    _uiState.update {
                        it.copy(
                            girlfriendMode = disabled,
                            snackbarMessage = "Aaj ka $gfLimitTxt Free Girlfriend Mode limited time poora ho gaya hai! Standard Venom AI continue hai."
                        )
                    }
                    reconnectLiveWithCurrentState("Free Girlfriend Mode daily limit reached")
                }
            }
        }
    }

    fun refreshRemoteConfig(force: Boolean = true) {
        viewModelScope.launch {
            val synced = rtdbRepository.syncPublicSnapshot(force = force)
            addLog("RTDB", "Manual RTDB refresh -> ${synced.connectionState.name}")
        }
    }

    fun markAnnouncementViewed(ann: com.venomai.free.data.remote.RemoteAnnouncement) {
        viewModelScope.launch {
            announcementAnalyticsTracker.recordEventOnce(
                ann.id,
                com.venomai.free.data.remote.AnnouncementAnalyticsEvent.VIEWED
            )
        }
    }

    fun dismissAnnouncement(ann: com.venomai.free.data.remote.RemoteAnnouncement) {
        viewModelScope.launch {
            announcementAnalyticsTracker.recordEventOnce(
                ann.id,
                com.venomai.free.data.remote.AnnouncementAnalyticsEvent.DISMISSED
            )
        }
        val policy = com.venomai.free.data.remote.AnnouncementEvaluator.effectiveDismissPolicy(ann)
        if (policy == "every_open") {
            val sessionKey = com.venomai.free.data.remote.AnnouncementEvaluator.sessionKey(ann)
            _uiState.update { it.copy(dismissedAnnouncementKeys = it.dismissedAnnouncementKeys + sessionKey) }
            return
        }
        val state = _uiState.value
        val serverNow = com.venomai.free.data.remote.AnnouncementEvaluator.serverNowMs(state.serverTimeOffsetMs)
        val serverDate = com.venomai.free.data.remote.AnnouncementEvaluator.serverDateString(serverNow)
        val record = com.venomai.free.data.remote.DismissedAnnouncementRecord(
            id = ann.id,
            dismissPolicy = policy,
            reshowVersion = ann.reshowVersion.coerceAtLeast(1),
            dismissedAtMs = serverNow,
            dismissedDate = serverDate
        )
        val updated = state.dismissedAnnouncements + (ann.id to record)
        storage.saveDismissedAnnouncements(updated)
        _uiState.update { it.copy(dismissedAnnouncements = updated) }
    }

    fun dismissAllAnnouncements(remaining: List<com.venomai.free.data.remote.RemoteAnnouncement>) {
        if (remaining.isEmpty()) return
        viewModelScope.launch {
            remaining.forEach { ann ->
                announcementAnalyticsTracker.recordEventOnce(
                    ann.id,
                    com.venomai.free.data.remote.AnnouncementAnalyticsEvent.DISMISSED
                )
            }
        }
        val state = _uiState.value
        val serverNow = com.venomai.free.data.remote.AnnouncementEvaluator.serverNowMs(state.serverTimeOffsetMs)
        val serverDate = com.venomai.free.data.remote.AnnouncementEvaluator.serverDateString(serverNow)
        val newSessionKeys = state.dismissedAnnouncementKeys.toMutableSet()
        val newPersisted = state.dismissedAnnouncements.toMutableMap()
        var persistedChanged = false
        remaining.forEach { ann ->
            val policy = com.venomai.free.data.remote.AnnouncementEvaluator.effectiveDismissPolicy(ann)
            if (policy == "every_open") {
                newSessionKeys.add(com.venomai.free.data.remote.AnnouncementEvaluator.sessionKey(ann))
            } else {
                newPersisted[ann.id] = com.venomai.free.data.remote.DismissedAnnouncementRecord(
                    id = ann.id,
                    dismissPolicy = policy,
                    reshowVersion = ann.reshowVersion.coerceAtLeast(1),
                    dismissedAtMs = serverNow,
                    dismissedDate = serverDate
                )
                persistedChanged = true
            }
        }
        if (persistedChanged) {
            storage.saveDismissedAnnouncements(newPersisted)
        }
        _uiState.update {
            it.copy(
                dismissedAnnouncementKeys = newSessionKeys,
                dismissedAnnouncements = newPersisted
            )
        }
    }

    internal fun initializeGoogleAuthSession() {
        val current = googleAuthManager.getCurrentUser()
        _authState.value = com.venomai.free.auth.VenomAuthUiState(
            isChecking = false,
            isSigningIn = false,
            user = current,
            errorMessage = null
        )
        if (current != null) {
            onUserAuthenticated(current)
        }
    }

    fun signInWithGoogle(activityContext: android.content.Context) {
        if (_authState.value.isSigningIn) return
        viewModelScope.launch {
            _authState.update { it.copy(isSigningIn = true, errorMessage = null) }
            val result = googleAuthManager.signInWithGoogle(activityContext)
            result.fold(
                onSuccess = { user ->
                    _authState.value = com.venomai.free.auth.VenomAuthUiState(
                        isChecking = false,
                        isSigningIn = false,
                        user = user,
                        errorMessage = null
                    )
                    showSnackbar("Welcome, ${user.bestDisplayName()}!")
                    onUserAuthenticated(user)
                },
                onFailure = { err ->
                    val msg = err.localizedMessage ?: "Google Sign-In failed."
                    _authState.update { it.copy(isSigningIn = false, errorMessage = msg) }
                }
            )
        }
    }

    fun signOutGoogleAccount(context: android.content.Context) {
        viewModelScope.launch {
            _adminPlanPreviewMode.value = com.venomai.free.auth.AdminPlanPreviewMode.ADMIN
            com.venomai.free.auth.MasterAdminConfig.clearVerifiedRtdbAdmins()
            googleAuthManager.signOut(context)
            rtdbRepository.detachLicenseListener()
            val resetLicense = CustomerLicenseState()
            storage.saveCustomerLicenseState(resetLicense)
            storage.setActiveProfileAccountScope(null)
            val localPrivateProfile = storage.loadUserProfile()
            _uiState.update {
                it.copy(
                    licenseState = resetLicense,
                    userProfile = localPrivateProfile,
                    snackbarMessage = "Signed out. Please sign in with Google."
                )
            }
            _authState.value = com.venomai.free.auth.VenomAuthUiState(
                isChecking = false,
                isSigningIn = false,
                user = null,
                errorMessage = null
            )
            syncAudioEngineOwnerGate()
        }
    }

    internal fun onUserAuthenticated(user: com.venomai.free.auth.VenomAuthUser) {
        viewModelScope.launch {
            // 0. Switch encrypted profile slot to this Google account (strict account isolation, local-only)
            val scopeId = user.uid.ifBlank { user.email }
            storage.setActiveProfileAccountScope(scopeId)
            val scopedProfile = storage.loadUserProfile()
            _uiState.update { it.copy(userProfile = scopedProfile) }

            // Auto-fill empty local personal profile from Google Display Name (100% local on-device only)
            val currentProfile = scopedProfile
            val googleName = user.displayName.trim().take(UserPersonalProfile.MAX_NAME_LENGTH)
            if (currentProfile.name.isBlank() && googleName.isNotBlank()) {
                val autoNickname = if (currentProfile.nickname.isBlank()) {
                    googleName.substringBefore(" ").take(UserPersonalProfile.MAX_NICKNAME_LENGTH)
                } else {
                    currentProfile.nickname
                }
                val autoFilled = currentProfile.copy(
                    name = googleName,
                    nickname = autoNickname
                ).sanitized()
                storage.saveUserProfile(autoFilled)
                _uiState.update { it.copy(userProfile = autoFilled) }
                addLog("PROFILE", "Auto-filled local profile name from Google Account (local-only)")
            }

            // 1A. Verified Master Admin Auto-Unlock (built-in email OR read-only RTDB admin_allowlist/{uid})
            val rtdbAllowlisted = if (!com.venomai.free.auth.MasterAdminConfig.isVerifiedMasterAdmin(user)) {
                val allowed = runCatching { rtdbRepository.isUserInAdminAllowlist(user.uid, user.email) }.getOrDefault(false)
                if (allowed) com.venomai.free.auth.MasterAdminConfig.registerVerifiedRtdbAdmin(user.uid, user.email, true)
                allowed
            } else true
            if (rtdbAllowlisted && com.venomai.free.auth.MasterAdminConfig.isVerifiedMasterAdmin(user)) {
                _adminPlanPreviewMode.value = com.venomai.free.auth.AdminPlanPreviewMode.ADMIN
                val adminLicense = com.venomai.free.auth.MasterAdminConfig.buildMasterAdminLicenseState(user)
                rtdbRepository.detachLicenseListener()
                storage.saveCustomerLicenseState(adminLicense)
                _uiState.update { it.copy(licenseState = adminLicense, errorBanner = null) }
                refreshEntitlementsNow()
                syncCurrentAuthUserToRtdb(licenseOverride = adminLicense)
                syncAudioEngineOwnerGate()
                addLog("ADMIN", "Verified Master Admin signed in (${user.email}) — Lifetime Admin Unlimited active")
                return@launch
            }

            // 1B. Instant Clean Downgrade Guard: non-admin account can NEVER inherit Master Admin state
            val currentLicense = _uiState.value.licenseState
            if (currentLicense.licenseKeyId == com.venomai.free.auth.MasterAdminConfig.MASTER_ADMIN_LICENSE_KEY_ID ||
                (currentLicense.ownerUid.isNotBlank() && currentLicense.ownerUid != user.uid)
            ) {
                rtdbRepository.detachLicenseListener()
                val cleanFree = CustomerLicenseState(ownerUid = user.uid, ownerEmail = user.email)
                storage.saveCustomerLicenseState(cleanFree)
                _uiState.update { it.copy(licenseState = cleanFree) }
                refreshEntitlementsNow()
            }

            // 2. Auto-restore BOTH RTDB-bound license key AND encrypted Gemini API key for this Google UID
            val remoteProfile = runCatching { rtdbRepository.fetchUserAccountRecord(user.uid) }.getOrNull()
            val localApiKey = _uiState.value.settings.apiKey.trim()
            if (localApiKey.isBlank() && !remoteProfile?.encryptedGeminiApiKey.isNullOrBlank()) {
                val decryptedKey = com.venomai.free.security.AccountCloudRestoreHelper.decryptApiKeyForUid(
                    uid = user.uid,
                    payload = remoteProfile!!.encryptedGeminiApiKey
                )
                if (decryptedKey.isNotBlank()) {
                    storage.saveApiKey(decryptedKey)
                    val restoredSettings = _uiState.value.settings.copy(apiKey = decryptedKey)
                    storage.saveSettings(restoredSettings)
                    _uiState.update { it.copy(settings = restoredSettings) }
                    addLog("API_KEY", "Auto-restored encrypted Gemini API key from signed-in account.")
                }
            }
            val activeLocalKey = _uiState.value.licenseState.licenseKeyId
            val restoredKey = remoteProfile?.licenseKeyId?.takeIf { it.length >= 6 }
            if (activeLocalKey.isBlank() && !restoredKey.isNullOrBlank()) {
                activateLicenseKey(restoredKey)
            } else if (remoteProfile != null) {
                syncCurrentAuthUserToRtdb()
            } else {
                // Network hiccup / timeout: attach governance listener without overwriting cloud license
                rtdbRepository.attachUserGovernanceListener(user.uid) { gov ->
                    _uiState.update { it.copy(userGovernance = gov) }
                }
            }
        }
    }

    internal fun syncCurrentAuthUserToRtdb(licenseOverride: CustomerLicenseState? = null) {
        val user = _authState.value.user ?: return
        val lic = licenseOverride ?: _uiState.value.licenseState
        val apiKey = _uiState.value.settings.apiKey.trim()
        val keyPreview = if (apiKey.length >= 8) "${apiKey.take(4)}••••${apiKey.takeLast(4)}" else ""
        val encryptedKey = if (apiKey.isNotEmpty()) {
            com.venomai.free.security.AccountCloudRestoreHelper.encryptApiKeyForUid(user.uid, apiKey)
        } else {
            ""
        }
        val record = com.venomai.free.data.remote.RemoteUserAccountRecord(
            uid = user.uid,
            email = user.email,
            displayName = user.bestDisplayName(),
            photoUrl = user.photoUrl,
            planTier = if (lic.isAdminLicense()) "ADMIN" else lic.planTier.name,
            planLabel = lic.formattedPlanTitle(),
            licenseKeyId = lic.licenseKeyId,
            licenseStatus = lic.status.name,
            expiresAtMs = lic.expiresAtMs,
            geminiKeyConfigured = apiKey.isNotEmpty(),
            geminiKeyPreview = keyPreview,
            encryptedGeminiApiKey = encryptedKey,
            boundDeviceId = storage.getOrCreateDeviceInstallId(),
            appVersion = com.venomai.free.BuildConfig.VERSION_NAME,
            lastActiveAtMs = System.currentTimeMillis()
        )
        rtdbRepository.syncUserAccountRecord(record)
        rtdbRepository.attachUserGovernanceListener(user.uid) { gov ->
            _uiState.update { it.copy(userGovernance = gov) }
            if (gov.banned && !_uiState.value.licenseState.isOwnerMasterBypass() && isLiveSessionActive(_uiState.value.connectionState)) {
                stopLiveSession()
            }
        }
    }

    fun dismissUserGovernanceNotice() {
        val sig = _uiState.value.userGovernance.activeNoticeSignature()
        if (sig.isNotBlank()) {
            _uiState.update { it.copy(dismissedUserNoticeSignature = sig) }
        }
    }

    fun isVerifiedMasterAdmin(): Boolean =
        com.venomai.free.auth.MasterAdminConfig.isVerifiedMasterAdmin(_authState.value.user)

    fun hasAdminUnlimitedAccess(): Boolean {
        if (com.venomai.free.auth.MasterAdminConfig.isVerifiedAdminForPreview(_authState.value.user, _adminPlanPreviewMode.value)) {
            return true
        }
        return _uiState.value.licenseState.isOwnerMasterBypass() || _uiState.value.currentEntitlements().isAdminUnlimited
    }

    fun selectAdminPlanPreview(mode: com.venomai.free.auth.AdminPlanPreviewMode) {
        val user = _authState.value.user ?: return
        if (!com.venomai.free.auth.MasterAdminConfig.isVerifiedMasterAdmin(user)) return
        _adminPlanPreviewMode.value = mode
        val simulated = com.venomai.free.auth.MasterAdminConfig.buildSimulatedPlanState(user, mode)
        _uiState.update {
            it.copy(
                licenseState = simulated,
                snackbarMessage = "Admin Plan Preview switched to ${mode.label} (auto-resets to ADMIN on restart)."
            )
        }
        refreshEntitlementsNow()
        addLog("ADMIN", "Plan Preview switched to ${mode.label}")
    }

    fun saveAdminLabConfig(config: com.venomai.free.auth.AdminLabConfig) {
        if (!isVerifiedMasterAdmin()) return
        adminLabStore.saveConfig(config)
        _adminLabConfig.value = config
        showSnackbar("Admin Experimental Lab settings saved.")
        addLog("ADMIN", "Updated Admin Lab (verbose=${config.verboseDebugLogging}, liveOverride='${config.customLiveModelOverride}', chatOverride='${config.customChatModelOverride}')")
    }

    fun forceAdminRefreshRtdbAndRole() {
        if (!isVerifiedMasterAdmin()) return
        refreshRemoteConfig(force = true)
        val user = _authState.value.user
        if (user != null && _adminPlanPreviewMode.value == com.venomai.free.auth.AdminPlanPreviewMode.ADMIN) {
            val adminLic = com.venomai.free.auth.MasterAdminConfig.buildMasterAdminLicenseState(user)
            storage.saveCustomerLicenseState(adminLic)
            _uiState.update { it.copy(licenseState = adminLic) }
            refreshEntitlementsNow()
            syncCurrentAuthUserToRtdb(licenseOverride = adminLic)
        }
        showSnackbar("RTDB Remote Config & Admin Role synced.")
    }

    fun addAdminRoadmapItem(title: String, note: String = "") {
        if (!isVerifiedMasterAdmin()) return
        _adminRoadmapItems.value = adminLabStore.addRoadmapItem(title, note)
        showSnackbar("Added to Admin Roadmap.")
    }

    fun toggleAdminRoadmapItem(id: String) {
        if (!isVerifiedMasterAdmin()) return
        _adminRoadmapItems.value = adminLabStore.toggleRoadmapItem(id)
    }

    fun deleteAdminRoadmapItem(id: String) {
        if (!isVerifiedMasterAdmin()) return
        _adminRoadmapItems.value = adminLabStore.deleteRoadmapItem(id)
    }

    internal suspend fun executeAdminTool(
        name: String,
        args: kotlinx.serialization.json.JsonObject
    ): ToolExecutionResult {
        if (!isVerifiedMasterAdmin()) {
            return ToolExecutionResult(
                responseText = "Access denied: This exclusive Admin tool is only unlocked for the verified Master Admin account.",
                chatNotice = "Admin access required",
                isError = true
            )
        }
        val state = _uiState.value
        val sessionsCount = _chatSessions.value.size
        return when (name) {
            "admin_system_audit" -> {
                val report = com.venomai.free.brain.AdminSystemAdvisor.buildFullSystemAuditReport(
                    context = appContext,
                    state = state,
                    chatSessionsCount = sessionsCount,
                    labConfig = _adminLabConfig.value,
                    previewMode = _adminPlanPreviewMode.value,
                    tokenBudget = _promptTokenBudget.value
                )
                ToolExecutionResult(report, "Completed Admin System Audit")
            }
            "admin_inspect_logs" -> {
                val filter = args["filter"]?.jsonPrimitive?.contentOrNull.orEmpty()
                val limit = args["limit"]?.jsonPrimitive?.intOrNull ?: 15
                val report = com.venomai.free.brain.AdminSystemAdvisor.buildFilteredLogsReport(state, filter, limit)
                ToolExecutionResult(report, "Inspected Admin logs (${filter.ifBlank { "all" }})")
            }
            "admin_user_plan_inspector" -> {
                val liveStats = runCatching { rtdbRepository.fetchLiveAdminStats() }.getOrNull()
                val report = com.venomai.free.brain.AdminSystemAdvisor.buildPlanInspectorReport(
                    state = state,
                    previewMode = _adminPlanPreviewMode.value,
                    liveStats = liveStats
                )
                ToolExecutionResult(report, "Inspected live RTDB stats & plans")
            }
            "admin_export_diagnostics" -> {
                val json = com.venomai.free.brain.AdminSystemAdvisor.buildExportDiagnosticsJson(
                    context = appContext,
                    state = state,
                    chatSessionsCount = sessionsCount,
                    labConfig = _adminLabConfig.value,
                    previewMode = _adminPlanPreviewMode.value,
                    tokenBudget = _promptTokenBudget.value
                )
                ToolExecutionResult(json, "Exported redacted diagnostics JSON")
            }
            "admin_feature_lab" -> {
                val action = args["action"]?.jsonPrimitive?.contentOrNull?.trim()?.lowercase().orEmpty()
                val value = args["value"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
                when (action) {
                    "open_admin_center", "open", "open_command_center" -> {
                        navigateTo(AppScreen.AdminCommandCenterSection)
                        ToolExecutionResult(
                            "Opened Admin Command Center screen for Boss.",
                            "Opened Admin Command Center"
                        )
                    }
                    "set_verbose_logging" -> {
                        val enabled = value.equals("true", ignoreCase = true) || value.equals("on", ignoreCase = true)
                        saveAdminLabConfig(_adminLabConfig.value.copy(verboseDebugLogging = enabled))
                        ToolExecutionResult("Verbose debug logging set to $enabled.", "Verbose logging: $enabled")
                    }
                    "set_plan_preview" -> {
                        val mode = com.venomai.free.auth.AdminPlanPreviewMode.entries.firstOrNull {
                            it.label.equals(value, ignoreCase = true)
                        } ?: com.venomai.free.auth.AdminPlanPreviewMode.ADMIN
                        selectAdminPlanPreview(mode)
                        ToolExecutionResult("Admin Plan Preview mode switched to ${mode.label}.", "Preview: ${mode.label}")
                    }
                    "force_refresh_rtdb", "force_rtdb_sync" -> {
                        forceAdminRefreshRtdbAndRole()
                        ToolExecutionResult("Triggered RTDB Remote Config refresh & Admin role sync.", "Synced RTDB & Admin Role")
                    }
                    "add_roadmap_idea", "add_roadmap" -> {
                        if (value.isBlank()) {
                            ToolExecutionResult("Please provide a title in 'value' for the roadmap idea.", "Missing roadmap title", isError = true)
                        } else {
                            addAdminRoadmapItem(value)
                            ToolExecutionResult("Saved '$value' to local Admin App Improvement Roadmap.", "Saved to Admin Roadmap")
                        }
                    }
                    else -> {
                        val cfg = _adminLabConfig.value
                        val status = "Admin Lab Status: PlanPreview=${_adminPlanPreviewMode.value.label} | VerboseLog=${cfg.verboseDebugLogging} | LiveModelOverride='${cfg.customLiveModelOverride.ifBlank { "none" }}' | ChatModelOverride='${cfg.customChatModelOverride.ifBlank { "none" }}' | PendingRoadmapItems=${_adminRoadmapItems.value.count { !it.done }}"
                        ToolExecutionResult(status, "Checked Admin Lab status")
                    }
                }
            }
            else -> ToolExecutionResult("Unknown admin tool: $name", "Unknown admin tool", isError = true)
        }
    }

    fun activateLicenseKey(rawKey: String) {
        if (rawKey.trim().startsWith("AIza", ignoreCase = false)) {
            _uiState.update {
                it.copy(
                    licenseState = it.licenseState.copy(
                        isVerifying = false,
                        errorMessage = "Yeh Gemini API Key hai, Venom License Key nahi! Ise Settings -> API Key mein daalein."
                    ),
                    snackbarMessage = "Gemini API Key ko Settings -> API Key mein daalein."
                )
            }
            return
        }
        val cleanKey = LicenseEvaluator.sanitizeKey(rawKey)
        if (cleanKey.length < 6) {
            _uiState.update {
                it.copy(
                    licenseState = it.licenseState.copy(
                        isVerifying = false,
                        errorMessage = "Enter a valid license key (minimum 6 characters)."
                    ),
                    snackbarMessage = "Invalid license key format."
                )
            }
            return
        }
        viewModelScope.launch {
            _uiState.update {
                it.copy(licenseState = it.licenseState.copy(isVerifying = true, errorMessage = null))
            }
            val remoteResult = rtdbRepository.fetchLicenseStatus(cleanKey)
            val deviceId = storage.getOrCreateDeviceInstallId()
            if (remoteResult.isFailure) {
                val errMsg = remoteResult.exceptionOrNull()?.localizedMessage ?: "Unable to verify license right now."
                addLog("LICENSE", "License verification failed: $errMsg", isError = true)
                _uiState.update {
                    it.copy(
                        licenseState = it.licenseState.copy(isVerifying = false, errorMessage = errMsg),
                        snackbarMessage = errMsg
                    )
                }
                return@launch
            }
            val signedInUser = _authState.value.user
            val outcome = LicenseEvaluator.evaluate(
                rawKey = cleanKey,
                remote = remoteResult.getOrNull(),
                deviceId = deviceId,
                previousState = _uiState.value.licenseState,
                currentUid = signedInUser?.uid.orEmpty(),
                currentEmail = signedInUser?.email.orEmpty()
            )
            if (outcome.isSuccess && !outcome.nextState.isAdminLicense() && outcome.nextState.maxDevices < 999) {
                val claim = rtdbRepository.claimOrVerifyDeviceBinding(
                    sanitizedKeyId = cleanKey,
                    deviceId = deviceId,
                    maxDevices = outcome.nextState.maxDevices,
                    modelName = android.os.Build.MODEL ?: "Android",
                    ownerUid = signedInUser?.uid.orEmpty(),
                    ownerEmail = signedInUser?.email.orEmpty()
                )
                if (!claim.allowed) {
                    addLog("LICENSE", "Device binding rejected for $cleanKey: ${claim.message}", isError = true)
                    _uiState.update {
                        it.copy(
                            licenseState = it.licenseState.copy(isVerifying = false, errorMessage = claim.message),
                            snackbarMessage = claim.message
                        )
                    }
                    return@launch
                }
            }
            storage.saveCustomerLicenseState(outcome.nextState)
            addLog("LICENSE", "${outcome.nextState.planTier.name} (${outcome.nextState.status.name})", isError = !outcome.isSuccess)
            _uiState.update {
                it.copy(
                    licenseState = outcome.nextState,
                    snackbarMessage = outcome.userMessage
                )
            }
            syncAudioEngineOwnerGate()
            syncCurrentAuthUserToRtdb(outcome.nextState)
            if (remoteResult.getOrNull() != null) {
                attachActiveLicenseListener(cleanKey)
            }
        }
    }

    internal fun attachActiveLicenseListener(rawKey: String) {
        val cleanKey = LicenseEvaluator.sanitizeKey(rawKey)
        if (cleanKey.length < 6) return
        if (cleanKey == com.venomai.free.auth.MasterAdminConfig.MASTER_ADMIN_LICENSE_KEY_ID ||
            cleanKey.startsWith("SIM-", ignoreCase = true) ||
            com.venomai.free.auth.MasterAdminConfig.isVerifiedMasterAdmin(_authState.value.user)
        ) {
            rtdbRepository.detachLicenseListener()
            return
        }
        val deviceId = storage.getOrCreateDeviceInstallId()
        rtdbRepository.attachLicenseListener(cleanKey) { remote: RemoteLicenseStatusSnapshot? ->
            if (com.venomai.free.auth.MasterAdminConfig.isVerifiedMasterAdmin(_authState.value.user)) {
                rtdbRepository.detachLicenseListener()
                return@attachLicenseListener
            }
            val prev = _uiState.value.licenseState
            if (prev.licenseKeyId != cleanKey) return@attachLicenseListener
            val signedInUser = _authState.value.user
            val outcome = LicenseEvaluator.evaluate(
                rawKey = cleanKey,
                remote = remote,
                deviceId = deviceId,
                previousState = prev,
                currentUid = signedInUser?.uid.orEmpty(),
                currentEmail = signedInUser?.email.orEmpty()
            )
            val next = outcome.nextState
            val keyDeleted = remote == null && prev.licenseKeyId == cleanKey
            val changed = keyDeleted ||
                next.licenseKeyId != prev.licenseKeyId ||
                next.planTier != prev.planTier ||
                next.status != prev.status ||
                next.expiresAtMs != prev.expiresAtMs ||
                next.isEvaluation != prev.isEvaluation ||
                next.evaluationType != prev.evaluationType ||
                next.maxDevices != prev.maxDevices ||
                next.entitlements != prev.entitlements ||
                next.errorMessage != prev.errorMessage
            if (changed) {
                if (keyDeleted) {
                    rtdbRepository.detachLicenseListener()
                }
                storage.saveCustomerLicenseState(next)
                addLog("LICENSE", "Live RTDB update: ${next.planTier.name} (${next.status.name})", isError = !outcome.isSuccess)
                _uiState.update {
                    it.copy(
                        licenseState = next,
                        errorBanner = if (keyDeleted || !outcome.isSuccess) outcome.userMessage else it.errorBanner,
                        snackbarMessage = outcome.userMessage
                    )
                }
                syncAudioEngineOwnerGate()
            }
        }
    }

    fun refreshCurrentLicense() {
        val user = _authState.value.user
        if (com.venomai.free.auth.MasterAdminConfig.isVerifiedMasterAdmin(user) && user != null) {
            rtdbRepository.detachLicenseListener()
            if (_adminPlanPreviewMode.value == com.venomai.free.auth.AdminPlanPreviewMode.ADMIN) {
                val adminLicense = com.venomai.free.auth.MasterAdminConfig.buildMasterAdminLicenseState(user)
                storage.saveCustomerLicenseState(adminLicense)
                _uiState.update {
                    it.copy(
                        licenseState = adminLicense,
                        errorBanner = null,
                        snackbarMessage = "Master Admin Lifetime Unlimited verified."
                    )
                }
                refreshEntitlementsNow()
                syncCurrentAuthUserToRtdb(licenseOverride = adminLicense)
            }
            return
        }
        val key = _uiState.value.licenseState.licenseKeyId
        if (key.isNotBlank() &&
            key != com.venomai.free.auth.MasterAdminConfig.MASTER_ADMIN_LICENSE_KEY_ID &&
            !key.startsWith("SIM-", ignoreCase = true)
        ) {
            activateLicenseKey(key)
        }
    }

    fun clearActiveLicense() {
        rtdbRepository.detachLicenseListener()
        storage.clearCustomerLicenseState()
        val fresh = CustomerLicenseState(
            authorizedDeviceId = storage.getOrCreateDeviceInstallId(),
            history = _uiState.value.licenseState.history
        )
        storage.saveCustomerLicenseState(fresh)
        addLog("LICENSE", "Cleared active license; reverted to FREE tier")
        _uiState.update {
            it.copy(
                licenseState = fresh,
                bypassedMaintenanceUpdatedAtMs = null,
                snackbarMessage = "Switched back to Free tier."
            )
        }
        syncAudioEngineOwnerGate()
        syncCurrentAuthUserToRtdb()
    }

    internal fun stopUpdateVoiceAnnouncement() {
        updateAnnounceTimeoutJob?.cancel()
        updateAnnounceTimeoutJob = null
        updateAnnouncePlaybackJob?.cancel()
        updateAnnouncePlaybackJob = null
        runCatching { updateAnnounceClient?.disconnect() }
        updateAnnounceClient = null
        synchronized(updateAnnounceAudioLock) {
            runCatching {
                updateAnnounceTrack?.pause()
                updateAnnounceTrack?.flush()
                updateAnnounceTrack?.release()
            }
            updateAnnounceTrack = null
        }
    }

    /**
     * Announces an incoming app update / briefing / alert using real Gemini Live native AI voice
     * (output-only AudioTrack with full queued playback drain so speech NEVER cuts off mid-sentence).
     */
    override fun onCleared() {
        isClearingViewModel = true
        val keepBgWake = _uiState.value.settings.wakeWordEnabled && _uiState.value.settings.wakeWordBackgroundEnabled
        if (!keepBgWake) {
            com.venomai.free.data.wakeword.VenomOverlayController.dismiss("viewmodel_cleared")
            com.venomai.free.jarvishud.JarvisHudOverlayController.dismiss("viewmodel_cleared")
        }
        com.venomai.free.jarvishud.JarvisHudOverlayController.setMicPortalCallback(null)
        com.venomai.free.data.assistant.VenomAssistantBridge.onStartAssistantSession = null
        com.venomai.free.data.assistant.VenomAssistantBridge.onStopAssistantSession = null
        com.venomai.free.data.assistant.VenomAssistantBridge.sessionActiveFlag.set(false)
        wakeWordEngine.shutdown()
        voiceGuardianEngine.release()
        com.venomai.free.comms.MessageAlertRuntimeBus.onNotificationReceived = null
        com.venomai.free.automation.AppInstallMonitorEngine.clearLiveAnnouncer()
        com.venomai.free.automation.ProductivityToolsEngine.clearVoiceCallback()
        com.venomai.free.keyboard.VenomKeyboardBridge.onTranslateRequested = null
        com.venomai.free.triggers.EventTriggerRuntimeBus.activeLiveSpeaker = null
        com.venomai.free.triggers.EventTriggerRuntimeBus.customPromptRunner = null
        com.venomai.free.callerid.CallerVoiceAnnouncer.clearLiveVoiceCallback()
        com.venomai.free.applock.AppLockScreenOffMonitor.unregister(appContext, appLockScreenOffReceiver)
        appLockScreenOffReceiver = null
        stopUpdateVoiceAnnouncement()
        unregisterBatteryMonitorReceiver()
        pendingFallbackSwitchDeferred?.complete(false)
        pendingFallbackSwitchDeferred = null
        rtdbRepository.detachListeners()
        liveClient.disconnect()
        stopAudioAndService()
        super.onCleared()
    }

    internal fun executeAutoUpdateAppTool(call: LiveFunctionCall): ToolExecutionResult {
        val action = call.args["action"]?.jsonPrimitive?.contentOrNull?.trim()?.lowercase().orEmpty()
        return when (action) {
            "enable", "on" -> {
                updateSettings("Auto-Update enabled") { it.copy(autoUpdateWithoutConfirmation = true) }
                ToolExecutionResult("Auto-update without confirmation is now ON. New updates will download and launch automatically.", "Auto-Update ON")
            }
            "disable", "off" -> {
                updateSettings("Auto-Update disabled") { it.copy(autoUpdateWithoutConfirmation = false) }
                ToolExecutionResult("Auto-update without confirmation is now OFF. I will ask before downloading.", "Auto-Update OFF")
            }
            "enable_auto_install" -> {
                updateSettings("Auto-Install via Accessibility enabled") {
                    it.copy(autoUpdateWithoutConfirmation = true, autoInstallViaAccessibility = true)
                }
                val accNote = if (com.venomai.free.data.tools.VenomAccessibilityService.isRunning()) {
                    "Accessibility is active for hands-free Update button tap."
                } else {
                    "Note: Enable Venom Accessibility Service for hands-free Update button tap."
                }
                ToolExecutionResult("Hands-free Auto-Update & Auto-Install enabled. $accNote", "Auto-Install ON")
            }
            "disable_auto_install" -> {
                updateSettings("Auto-Install disabled") { it.copy(autoInstallViaAccessibility = false) }
                ToolExecutionResult("Hands-free Accessibility Auto-Install disabled.", "Auto-Install OFF")
            }
            "run_now", "check_and_install" -> {
                updateSettings("Auto-Update triggered") { it.copy(autoUpdateWithoutConfirmation = true) }
                checkForUpdates(silent = false)
                ToolExecutionResult("Checking GitHub Releases now; any newer update will auto-download and install without confirmation.", "Checking auto-update")
            }
            "status" -> {
                val st = _uiState.value.settings
                ToolExecutionResult(
                    "Auto-Update without confirmation: ${if (st.autoUpdateWithoutConfirmation) "ON" else "OFF"}, Hands-Free Auto-Install (Accessibility): ${if (st.autoInstallViaAccessibility) "ON" else "OFF"}.",
                    "Auto-update status"
                )
            }
            else -> ToolExecutionResult("Invalid action '$action'. Use: enable, disable, enable_auto_install, disable_auto_install, run_now, or status.", "Invalid action", isError = true)
        }
    }

    fun getEffectiveDailyImageQuota(): Int =
        com.venomai.free.data.remote.AdminPhaseBPolicyEvaluator.resolveDailyImageQuota(
            tier = _uiState.value.currentEntitlements().effectivePlan,
            governance = _uiState.value.rtdbState.snapshot.apiGovernance
        )

    internal fun refreshDailyStreakState(config: com.venomai.free.data.remote.RemoteDailyStreakConfig) {
        val prefs = phaseCPrefs()
        val today = LocalDate.now().toString()
        val lastDate = prefs.getString("streak_last_date", "").orEmpty()
        var streakDays = prefs.getInt("streak_days", 0)
        if (lastDate != today) {
            val yesterday = LocalDate.now().minusDays(1).toString()
            streakDays = if (lastDate == yesterday && streakDays >= 1) streakDays + 1 else 1
            prefs.edit()
                .putString("streak_last_date", today)
                .putInt("streak_days", streakDays)
                .apply()
        }
        val effectiveTier = _uiState.value.currentEntitlements().effectivePlan
        val decision = com.venomai.free.data.remote.AdminPhaseCPolicyEvaluator.evaluateDailyStreakReward(
            config = config,
            currentStreakDays = streakDays.coerceAtLeast(1),
            effectiveTier = effectiveTier
        )
        _uiState.update {
            it.copy(
                dailyStreakDays = decision.streakDays,
                dailyStreakBonusMinutes = decision.bonusMinutesToday
            )
        }
    }

    fun openSupportTicketDialog() {
        _uiState.update { it.copy(showSupportTicketDialog = true) }
    }

    fun dismissSupportTicketDialog() {
        _uiState.update { it.copy(showSupportTicketDialog = false, isSubmittingSupportTicket = false) }
    }

    fun submitSupportTicket(category: String, subject: String, message: String) {
        val validation = com.venomai.free.data.remote.AdminPhaseCPolicyEvaluator.validateSupportTicket(
            category = category,
            subject = subject,
            message = message
        )
        if (!validation.isValid) {
            _uiState.update { it.copy(snackbarMessage = validation.errorMessage) }
            return
        }
        val state = _uiState.value
        val user = _authState.value.user
        val nowMs = System.currentTimeMillis()
        val ticketId = com.venomai.free.data.remote.AdminPhaseCPolicyEvaluator.generateTicketId(nowMs)
        val submission = com.venomai.free.data.remote.RemoteSupportTicketSubmission(
            ticketId = ticketId,
            uid = user?.uid.orEmpty(),
            email = user?.email.orEmpty(),
            displayName = user?.displayName.orEmpty().ifBlank { state.userProfile.name },
            planTier = state.currentEntitlements().effectivePlan.name,
            appVersion = com.venomai.free.BuildConfig.VERSION_NAME,
            category = validation.sanitizedCategory,
            subject = validation.sanitizedSubject,
            message = validation.sanitizedMessage,
            status = "OPEN",
            createdAtMs = nowMs
        )
        _uiState.update { it.copy(isSubmittingSupportTicket = true) }
        viewModelScope.launch {
            val res = rtdbRepository.submitSupportTicket(submission)
            if (res.isSuccess) {
                _uiState.update {
                    it.copy(
                        isSubmittingSupportTicket = false,
                        showSupportTicketDialog = false,
                        snackbarMessage = "Support ticket $ticketId submitted."
                    )
                }
            } else {
                _uiState.update {
                    it.copy(
                        isSubmittingSupportTicket = false,
                        snackbarMessage = "Could not submit ticket right now. Please try again."
                    )
                }
            }
        }
    }

    fun recordCompletedSessionAndCheckReviewPrompt() {
        val prefs = phaseCPrefs()
        val sessions = prefs.getInt("completed_sessions", 0) + 1
        prefs.edit().putInt("completed_sessions", sessions).apply()
        val lastPrompted = prefs.getLong("last_review_prompt_ms", 0L)
        val cfg = _uiState.value.rtdbState.snapshot.reviewPrompt
        val nowMs = System.currentTimeMillis()
        if (com.venomai.free.data.remote.AdminPhaseCPolicyEvaluator.shouldShowSmartReviewPrompt(
                config = cfg,
                completedSessions = sessions,
                lastPromptedAtMs = lastPrompted,
                nowMs = nowMs
            )
        ) {
            prefs.edit().putLong("last_review_prompt_ms", nowMs).apply()
            _uiState.update { it.copy(showSmartReviewDialog = true) }
        }
    }

    fun dismissSmartReviewPrompt(rated: Boolean) {
        if (rated) {
            phaseCPrefs().edit().putLong("last_review_prompt_ms", System.currentTimeMillis() + 365L * 86_400_000L).apply()
        }
        _uiState.update { it.copy(showSmartReviewDialog = false) }
    }

    internal suspend fun executeTelegramAutomationTool(call: LiveFunctionCall): ToolExecutionResult {
        val currentUi = _uiState.value
        val ent = PlanEntitlementEngine.resolve(currentUi.licenseState, currentUi.rtdbState.snapshot.freePlanPolicy)
        if (!com.venomai.free.telegram.TelegramAutomationEngine.isPaidUnlocked(ent)) {
            return ToolExecutionResult(
                responseText = "Telegram Automation is a PRO/MAX feature. Upgrade to PRO or MAX plan to unlock Telegram Bot API & Hybrid Notification Quick-Reply.",
                chatNotice = "PRO feature locked: Telegram Automation",
                isError = true
            )
        }

        val action = call.args["action"]?.jsonPrimitive?.contentOrNull?.trim()?.lowercase().orEmpty()
        val to = call.args["to"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
        val message = call.args["message"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
        val filePath = call.args["file_path"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
        val confirmed = call.args["confirmed"]?.jsonPrimitive?.booleanOrNull ?: false
        val limit = call.args["limit"]?.jsonPrimitive?.intOrNull ?: 10

        val cfg = _telegramState.value.config
        if (action == "toggle_automation") {
            val enabled = call.args["enabled"]?.jsonPrimitive?.booleanOrNull ?: !cfg.enabled
            updateTelegramConfig { it.copy(enabled = enabled) }
            return ToolExecutionResult(
                responseText = "Telegram Automation is now ${if (enabled) "ENABLED" else "PAUSED"}.",
                chatNotice = "Telegram ${if (enabled) "ON" else "PAUSED"}",
                isError = false
            )
        }

        if (!cfg.enabled) {
            return ToolExecutionResult(
                responseText = "Telegram Automation is currently OFF. Enable it in Menu Hub -> Telegram Automation or ask me to turn Telegram Automation ON.",
                chatNotice = "Telegram Automation OFF",
                isError = true
            )
        }

        return when (action) {
            "list_chats" -> {
                if (cfg.savedChats.isEmpty()) {
                    ToolExecutionResult(
                        responseText = "No saved Telegram chats yet. Ask me to discover_chats or add one in Menu Hub -> Telegram Automation.",
                        chatNotice = "0 saved Telegram chats",
                        isError = false
                    )
                } else {
                    val summary = cfg.savedChats.joinToString("; ") { "${it.alias} (${it.chatType}, ID ${it.chatId})" }
                    ToolExecutionResult(
                        responseText = "Saved Telegram chats (${cfg.savedChats.size}): $summary",
                        chatNotice = "${cfg.savedChats.size} Telegram chats",
                        isError = false
                    )
                }
            }
            "discover_chats", "read_updates" -> {
                if (!cfg.botApiEnabled) {
                    return ToolExecutionResult("Official Bot API mode is OFF in Telegram Automation settings.", "Bot API OFF", true)
                }
                val token = telegramAutomationStore.loadBotToken()
                if (token.isBlank()) {
                    return ToolExecutionResult("No Telegram Bot Token saved. Open Menu Hub -> Telegram Automation and follow the BotFather guide.", "Bot Token missing", true)
                }
                val res = telegramApiClient.getUpdates(token, offset = 0L, limit = limit)
                if (!res.success || res.data == null) {
                    return ToolExecutionResult("Telegram error: ${res.errorMessage}", "Telegram error", true)
                }
                val merged = com.venomai.free.telegram.TelegramAutomationEngine.mergeDiscoveredChats(cfg.savedChats, res.data.discoveredChats)
                updateTelegramConfig { it.copy(savedChats = merged) }
                _telegramState.update { it.copy(recentUpdates = res.data.updates) }
                val updatesText = if (res.data.updates.isEmpty()) {
                    "No recent bot updates."
                } else {
                    res.data.updates.take(limit.coerceIn(1, 10)).joinToString(" | ") { "${it.senderName} (${it.chatTitle}): ${it.text}" }
                }
                ToolExecutionResult(
                    responseText = "Discovered ${merged.size} chat(s). Recent Telegram updates: $updatesText",
                    chatNotice = "${res.data.updates.size} Telegram updates",
                    isError = false
                )
            }
            "read_notifications" -> {
                if (!cfg.hybridNotificationEnabled) {
                    return ToolExecutionResult("Hybrid Notification mode is OFF in Telegram Automation settings.", "Hybrid OFF", true)
                }
                val list = com.venomai.free.telegram.TelegramHybridNotificationBridge.getRecentNotifications(limit)
                if (list.isEmpty()) {
                    ToolExecutionResult("No recent Telegram app notifications found.", "0 Telegram notifications", false)
                } else {
                    val txt = list.joinToString(" | ") { "${it.sender}: ${it.text}" }
                    ToolExecutionResult("Recent Telegram notifications (${list.size}): $txt", "${list.size} Telegram notifications", false)
                }
            }
            "reply_notification" -> {
                if (!cfg.hybridNotificationEnabled) {
                    return ToolExecutionResult("Hybrid Notification Quick-Reply is OFF in Telegram Automation settings.", "Hybrid OFF", true)
                }
                if (message.isBlank()) {
                    return ToolExecutionResult("Please provide the reply message text.", "Reply text required", true)
                }
                if (cfg.confirmBeforeSend && !confirmed) {
                    return ToolExecutionResult(
                        responseText = "Confirmation required: Reply '$message' to Telegram sender '${to.ifBlank { "latest" }}'? Ask the user to confirm, then call again with confirmed=true.",
                        chatNotice = "Confirm Telegram reply",
                        isError = false
                    )
                }
                val (ok, detail) = com.venomai.free.telegram.TelegramHybridNotificationBridge.sendQuickReply(appContext, to, message)
                ToolExecutionResult(detail, if (ok) "Telegram reply sent" else "Telegram reply failed", !ok)
            }
            "send_message" -> {
                if (!cfg.botApiEnabled) {
                    return ToolExecutionResult("Official Bot API mode is OFF in Telegram Automation settings.", "Bot API OFF", true)
                }
                val token = telegramAutomationStore.loadBotToken()
                if (token.isBlank()) {
                    return ToolExecutionResult("No Telegram Bot Token configured. Open Menu Hub -> Telegram Automation to paste your BotFather token.", "Bot Token missing", true)
                }
                if (message.isBlank()) {
                    return ToolExecutionResult("Please specify the message to send.", "Message required", true)
                }
                val resolvedChat = com.venomai.free.telegram.TelegramAutomationEngine.resolveSavedChat(to, cfg.savedChats)
                val targetChatId = resolvedChat?.chatId ?: to.takeIf { it.startsWith("@") || it.all { ch -> ch.isDigit() || ch == '-' } }.orEmpty()
                if (targetChatId.isBlank()) {
                    return ToolExecutionResult(
                        responseText = "Telegram chat '$to' not found in saved chats. Saved chats: ${cfg.savedChats.joinToString { it.alias }.ifBlank { "none" }}.",
                        chatNotice = "Chat not found",
                        isError = true
                    )
                }
                if (cfg.confirmBeforeSend && !confirmed) {
                    return ToolExecutionResult(
                        responseText = "Confirmation required: Send '$message' to Telegram chat '${resolvedChat?.alias ?: targetChatId}'? Ask user to confirm, then call again with confirmed=true.",
                        chatNotice = "Confirm Telegram send",
                        isError = false
                    )
                }
                val res = telegramApiClient.sendMessage(token, targetChatId, message)
                if (res.success) {
                    ToolExecutionResult(
                        responseText = "Sent Telegram message to ${resolvedChat?.alias ?: targetChatId}.",
                        chatNotice = "Sent to ${resolvedChat?.alias ?: targetChatId}",
                        isError = false
                    )
                } else {
                    ToolExecutionResult("Telegram send failed: ${res.errorMessage}", "Telegram send failed", true)
                }
            }
            "send_file" -> {
                if (!cfg.botApiEnabled) {
                    return ToolExecutionResult("Official Bot API mode is OFF in Telegram Automation settings.", "Bot API OFF", true)
                }
                val token = telegramAutomationStore.loadBotToken()
                if (token.isBlank()) {
                    return ToolExecutionResult("No Telegram Bot Token configured.", "Bot Token missing", true)
                }
                if (filePath.isBlank()) {
                    return ToolExecutionResult("Please specify file_path to send.", "File path required", true)
                }
                val resolvedChat = com.venomai.free.telegram.TelegramAutomationEngine.resolveSavedChat(to, cfg.savedChats)
                val targetChatId = resolvedChat?.chatId ?: to.takeIf { it.startsWith("@") || it.all { ch -> ch.isDigit() || ch == '-' } }.orEmpty()
                if (targetChatId.isBlank()) {
                    return ToolExecutionResult("Telegram chat '$to' not found in saved chats.", "Chat not found", true)
                }
                val file = java.io.File(filePath)
                if (cfg.confirmBeforeSend && !confirmed) {
                    return ToolExecutionResult(
                        responseText = "Confirmation required: Upload file '${file.name}' to Telegram chat '${resolvedChat?.alias ?: targetChatId}'? Call again with confirmed=true after user confirms.",
                        chatNotice = "Confirm Telegram file",
                        isError = false
                    )
                }
                val res = telegramApiClient.sendFile(token, targetChatId, file, caption = message)
                if (res.success) {
                    ToolExecutionResult(
                        responseText = "Uploaded '${file.name}' to Telegram chat ${resolvedChat?.alias ?: targetChatId}.",
                        chatNotice = "Sent ${file.name}",
                        isError = false
                    )
                } else {
                    ToolExecutionResult("Telegram file upload failed: ${res.errorMessage}", "Upload failed", true)
                }
            }
            else -> ToolExecutionResult(
                responseText = "Unsupported telegram_automation_gateway action '$action'. Use send_message, send_file, read_updates, read_notifications, reply_notification, list_chats, discover_chats, or toggle_automation.",
                chatNotice = "Invalid Telegram action",
                isError = true
            )
        }
    }

    fun saveYouTubeOAuthToken(rawToken: String) {
        val clean = rawToken.trim().removePrefix("Bearer ").trim()
        if (clean.length < 16) {
            refreshYouTubeUiState(statusMessage = "Please enter a valid OAuth Bearer access token.")
            return
        }
        youtubeStore.saveOAuthToken(clean)
        refreshYouTubeUiState(statusMessage = "YouTube OAuth token saved securely for replies & SEO edits.")
    }

    fun clearYouTubeOAuthToken() {
        youtubeStore.clearOAuthToken()
        refreshYouTubeUiState(statusMessage = "YouTube OAuth token disconnected.")
    }

    internal suspend fun executeYouTubeAutomationTool(call: LiveFunctionCall): ToolExecutionResult {
        val ent = _uiState.value.currentEntitlements()
        if (!com.venomai.free.youtube.YouTubeAutomationEngine.isPaidUnlocked(ent)) {
            return ToolExecutionResult(
                responseText = "YouTube Automation requires PRO or MAX plan. Ask the user to upgrade in Plans & License.",
                chatNotice = "PRO/MAX required",
                isError = true
            )
        }
        val action = call.args["action"]?.jsonPrimitive?.contentOrNull?.trim()?.lowercase().orEmpty()
        val apiKey = youtubeStore.loadApiKey()
        val oauthToken = youtubeStore.loadOAuthToken()

        return when (action) {
            "channel_status" -> {
                if (apiKey.isBlank()) {
                    return ToolExecutionResult("YouTube Data API key is not configured yet. Ask the user to add it in Menu -> YouTube Automation.", "API key missing", isError = true)
                }
                val rawHandle = com.venomai.free.youtube.YouTubeAutomationEngine.resolveDefaultTargetChannel(
                    channels = youtubeStore.loadTrackedChannels(),
                    configOwnHandle = youtubeStore.loadConfig().ownChannelHandle,
                    requestedHandle = call.args["handle"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
                )
                if (rawHandle.isBlank()) {
                    return ToolExecutionResult("No YouTube @handle specified or tracked yet. Ask the user for a channel @handle.", "Missing handle", isError = true)
                }
                val res = youtubeApiClient.fetchChannelWithRecentVideos(apiKey, rawHandle)
                youtubeStore.recordQuotaUnits(3)
                val ch = res.getOrNull() ?: return ToolExecutionResult(res.exceptionOrNull()?.message ?: "Channel lookup failed.", "Lookup failed", isError = true)
                val latest = ch.recentVideos.take(3).joinToString("; ") { v ->
                    "'${v.title}' (${com.venomai.free.youtube.YouTubeAutomationEngine.formatCompactNumber(v.viewCount)} views, ${v.likeCount} likes, id=${v.videoId})"
                }
                ToolExecutionResult(
                    responseText = "Channel ${ch.title} (${ch.handle}): ${com.venomai.free.youtube.YouTubeAutomationEngine.formatCompactNumber(ch.subscriberCount)} subscribers, ${com.venomai.free.youtube.YouTubeAutomationEngine.formatCompactNumber(ch.viewCount)} total views, ${ch.videoCount} videos. Recent: $latest",
                    chatNotice = "${ch.handle} synced"
                )
            }
            "add_watchlist" -> {
                if (apiKey.isBlank()) return ToolExecutionResult("YouTube Data API key not configured.", "API key missing", isError = true)
                val handle = call.args["handle"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
                val isOwn = call.args["is_own_channel"]?.jsonPrimitive?.contentOrNull?.equals("true", ignoreCase = true) == true
                val existing = youtubeStore.loadTrackedChannels()
                if (existing.size >= com.venomai.free.youtube.YouTubeAutomationEngine.MAX_WATCHLIST_CHANNELS) {
                    return ToolExecutionResult("Watchlist is full (max ${com.venomai.free.youtube.YouTubeAutomationEngine.MAX_WATCHLIST_CHANNELS} channels).", "Watchlist full", isError = true)
                }
                val res = youtubeApiClient.fetchChannelWithRecentVideos(apiKey, handle, isOwnChannel = isOwn)
                youtubeStore.recordQuotaUnits(3)
                val ch = res.getOrNull() ?: return ToolExecutionResult(res.exceptionOrNull()?.message ?: "Could not add channel.", "Add failed", isError = true)
                val merged = (existing.filterNot { it.channelId == ch.channelId } + ch).sortedByDescending { it.isOwnChannel }
                youtubeStore.saveTrackedChannels(merged)
                refreshYouTubeUiState(statusMessage = "Now tracking ${ch.title}.")
                ToolExecutionResult("Added ${ch.title} (${ch.handle}) to YouTube watchlist (${merged.size}/${com.venomai.free.youtube.YouTubeAutomationEngine.MAX_WATCHLIST_CHANNELS}).", "Tracking ${ch.handle}")
            }
            "remove_watchlist" -> {
                val handle = call.args["handle"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
                val norm = com.venomai.free.youtube.YouTubeAutomationEngine.normalizeHandleOrId(handle)
                val before = youtubeStore.loadTrackedChannels()
                val after = before.filterNot {
                    it.handle.equals(norm, ignoreCase = true) ||
                        it.channelId.equals(handle, ignoreCase = true) ||
                        it.title.equals(handle, ignoreCase = true)
                }
                youtubeStore.saveTrackedChannels(after)
                refreshYouTubeUiState()
                ToolExecutionResult("Removed '$handle' from YouTube watchlist (${after.size} remaining).", "Removed from watchlist")
            }
            "check_watchlist" -> {
                if (apiKey.isBlank()) return ToolExecutionResult("YouTube Data API key not configured.", "API key missing", isError = true)
                val channels = youtubeStore.loadTrackedChannels()
                if (channels.isEmpty()) return ToolExecutionResult("Watchlist is empty. Ask user which @handle to track.", "Empty watchlist")
                val updated = mutableListOf<com.venomai.free.youtube.TrackedYouTubeChannel>()
                val alerts = mutableListOf<com.venomai.free.youtube.YouTubeMonitorEvent>()
                for (ch in channels) {
                    val res = youtubeApiClient.fetchChannelWithRecentVideos(apiKey, ch.channelId.ifBlank { ch.handle }, ch.isOwnChannel, ch)
                    youtubeStore.recordQuotaUnits(3)
                    val fresh = res.getOrNull()
                    if (fresh != null) {
                        updated.add(fresh)
                        alerts.addAll(com.venomai.free.youtube.YouTubeAutomationEngine.detectMonitorEvents(ch, fresh))
                    } else {
                        updated.add(ch)
                    }
                }
                youtubeStore.saveTrackedChannels(updated)
                if (alerts.isNotEmpty()) youtubeStore.appendMonitorEvents(alerts)
                refreshYouTubeUiState()
                val summary = if (alerts.isNotEmpty()) {
                    "New alerts: " + alerts.joinToString(" | ") { "${it.channelTitle}: ${it.message}" }
                } else {
                    "Checked ${updated.size} channels. No new uploads or viral spikes since last check. Latest: " +
                        updated.joinToString("; ") { "${it.title}: '${it.lastKnownVideoTitle}'" }
                }
                ToolExecutionResult(summary, "Watchlist checked")
            }
            "read_comments" -> {
                if (apiKey.isBlank()) return ToolExecutionResult("YouTube Data API key not configured.", "API key missing", isError = true)
                val channels = youtubeStore.loadTrackedChannels()
                val defaultCh = channels.firstOrNull { it.isOwnChannel } ?: channels.firstOrNull()
                val videoId = call.args["video_id"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
                    .ifBlank { defaultCh?.lastKnownVideoId.orEmpty() }
                if (videoId.isBlank()) return ToolExecutionResult("No video_id provided or tracked yet.", "Missing video_id", isError = true)
                val res = youtubeApiClient.fetchVideoComments(apiKey, videoId, maxResults = 10)
                youtubeStore.recordQuotaUnits(1)
                val list = res.getOrNull() ?: return ToolExecutionResult(res.exceptionOrNull()?.message ?: "Failed to read comments.", "Comments failed", isError = true)
                youtubeStore.saveRecentComments(list)
                refreshYouTubeUiState()
                val formatted = list.take(8).joinToString(" | ") { "${it.authorName} (id=${it.commentId}): ${it.text.take(140)}" }
                ToolExecutionResult("Latest ${list.size} comments on $videoId: $formatted", "Loaded ${list.size} comments")
            }
            "reply_comment" -> {
                val confirmed = call.args["confirmed"]?.jsonPrimitive?.contentOrNull?.equals("true", ignoreCase = true) == true
                val commentId = call.args["comment_id"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
                val replyText = call.args["reply_text"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
                val draftVideoId = call.args["video_id"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
                if (!confirmed) {
                    if (replyText.isNotBlank()) {
                        youtubeStore.upsertDraftCommentReply(
                            commentId = commentId,
                            videoId = draftVideoId,
                            replyText = replyText,
                            selectedForBatch = true
                        )
                        refreshYouTubeUiState(statusMessage = "Draft reply saved to Comments Queue.")
                    }
                    val oauthNote = if (oauthToken.isBlank()) {
                        " Note: Live posting needs a YouTube OAuth token in Menu -> YouTube Automation."
                    } else ""
                    return ToolExecutionResult(
                        "DRAFT SAVED TO QUEUE (NOT POSTED): Read this draft reply to the user and ask for explicit approval ('haan post karo') before calling reply_comment with confirmed=true. Draft for $commentId: \"$replyText\".$oauthNote",
                        "Draft queued"
                    )
                }
                if (oauthToken.isBlank()) {
                    if (replyText.isNotBlank()) {
                        youtubeStore.upsertDraftCommentReply(
                            commentId = commentId,
                            videoId = draftVideoId,
                            replyText = replyText,
                            selectedForBatch = true
                        )
                        refreshYouTubeUiState(statusMessage = "Draft saved. Add OAuth token to post live.")
                    }
                    return ToolExecutionResult("Draft saved to Comments Queue, but live posting requires a YouTube OAuth token in Menu -> YouTube Automation.", "OAuth missing", isError = true)
                }
                val res = youtubeApiClient.postCommentReply(oauthToken, commentId, replyText)
                youtubeStore.recordQuotaUnits(50)
                if (res.isSuccess) {
                    ToolExecutionResult("Reply posted successfully to YouTube comment $commentId.", "Reply posted")
                } else {
                    ToolExecutionResult(res.exceptionOrNull()?.message ?: "Reply failed.", "Reply failed", isError = true)
                }
            }
            "update_video_metadata" -> {
                val confirmed = call.args["confirmed"]?.jsonPrimitive?.contentOrNull?.equals("true", ignoreCase = true) == true
                val videoId = call.args["video_id"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
                val title = call.args["title"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
                val desc = call.args["description"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
                val tagsCsv = call.args["tags"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
                if (!confirmed) {
                    return ToolExecutionResult(
                        "CONFIRMATION REQUIRED: Show the proposed title/tags to the user and ask for explicit approval before calling update_video_metadata with confirmed=true. Video=$videoId, Title=\"$title\"",
                        "Awaiting user confirm"
                    )
                }
                if (oauthToken.isBlank()) return ToolExecutionResult("YouTube OAuth token is not configured in Menu -> YouTube Automation.", "OAuth missing", isError = true)
                val tags = tagsCsv.split(",").map { it.trim() }.filter { it.isNotEmpty() }
                val res = youtubeApiClient.updateVideoMetadata(oauthToken, videoId, title, desc, tags)
                youtubeStore.recordQuotaUnits(50)
                if (res.isSuccess) {
                    ToolExecutionResult("Video $videoId SEO metadata updated live on YouTube.", "SEO updated")
                } else {
                    ToolExecutionResult(res.exceptionOrNull()?.message ?: "Metadata update failed.", "SEO update failed", isError = true)
                }
            }
            "set_own_channel" -> {
                val handle = call.args["handle"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
                val norm = com.venomai.free.youtube.YouTubeAutomationEngine.normalizeHandleOrId(handle)
                val target = youtubeStore.loadTrackedChannels().firstOrNull {
                    it.handle.equals(norm, ignoreCase = true) ||
                        it.channelId.equals(handle, ignoreCase = true) ||
                        it.title.contains(handle, ignoreCase = true)
                }
                if (target == null) {
                    return ToolExecutionResult("Channel '$handle' not found in watchlist. Add it first with add_watchlist.", "Not found", isError = true)
                }
                setOwnYouTubeChannel(target.channelId)
                ToolExecutionResult("Marked ${target.title.ifBlank { target.handle }} as default Own Channel.", "Own channel set")
            }
            "toggle_monitor" -> {
                val en = call.args["enabled"]?.jsonPrimitive?.contentOrNull?.equals("true", ignoreCase = true) == true
                val mins = call.args["interval_minutes"]?.jsonPrimitive?.contentOrNull?.toIntOrNull() ?: youtubeStore.loadConfig().monitorIntervalMinutes
                toggleYouTubeAutoMonitor(en, mins)
                ToolExecutionResult(
                    if (en) "Background YouTube channel monitor enabled (every ${mins}m)." else "Background YouTube channel monitor paused.",
                    if (en) "Monitor ON" else "Monitor OFF"
                )
            }
            "open_screen" -> {
                navigateTo(AppScreen.YouTubeAutomationSection)
                ToolExecutionResult("Opened the YouTube Automation screen.", "Opened YouTube Automation")
            }
            else -> ToolExecutionResult(
                "Unsupported youtube_automation_gateway action '$action'. Use channel_status, add_watchlist, remove_watchlist, check_watchlist, set_own_channel, read_comments, reply_comment, update_video_metadata, toggle_monitor, or open_screen.",
                "Invalid action",
                isError = true
            )
        }
    }

    // --- Domain Delegations (Voice/Chat & Studios/Tools) ---
    fun reloadMemories() = reloadMemoriesImpl()
    fun addManualMemory(text: String, category: String): MemoryAddOutcome = addManualMemoryImpl(text, category)
    fun editMemory(id: String, newText: String, newCategory: String) = editMemoryImpl(id, newText, newCategory)
    fun toggleMemoryPaused(paused: Boolean) = toggleMemoryPausedImpl(paused)
    fun toggleAutoMemoryEnabled(enabled: Boolean) = toggleAutoMemoryEnabledImpl(enabled)
    fun toggleCrossSessionRecallEnabled(enabled: Boolean) = toggleCrossSessionRecallEnabledImpl(enabled)
    fun deleteMemory(id: String) = deleteMemoryImpl(id)
    fun toggleMute() = toggleMuteImpl()
    fun toggleLiveSession() = toggleLiveSessionImpl()
    fun startLiveSession() = startLiveSessionImpl()
    fun stopLiveSession() = stopLiveSessionImpl()
    fun isTypedChatLockedByOwnerVoice(): Boolean = isTypedChatLockedByOwnerVoiceImpl()
    fun sendLiveText(text: String, attachments: List<com.venomai.free.data.chat.ChatAttachment> = emptyList()) = sendLiveTextImpl(text, attachments)
    fun toggleLiveCamera() = toggleLiveCameraImpl()
    fun closeLiveCamera(silent: Boolean = false) = closeLiveCameraImpl(silent)
    fun flipLiveCameraLens() = flipLiveCameraLensImpl()
    fun onCameraFrameCaptured(jpegBytes: ByteArray) = onCameraFrameCapturedImpl(jpegBytes)
    fun captureCameraFrameAndAsk() = captureCameraFrameAndAskImpl()
    fun saveChatVisionConfig(config: com.venomai.free.data.chat.ChatVisionConfig) = saveChatVisionConfigImpl(config)
    fun testChatVisionConnection(config: com.venomai.free.data.chat.ChatVisionConfig) = testChatVisionConnectionImpl(config)
    fun saveApiKey(rawKey: String) = saveApiKeyImpl(rawKey)
    fun testAndVerifyGeminiApiKey(rawKeyOverride: String? = null) = testAndVerifyGeminiApiKeyImpl(rawKeyOverride)
    fun previewVoice(voiceId: String, girlfriendPreview: Boolean = false) = previewVoiceImpl(voiceId, girlfriendPreview)
    fun applyVoice(voiceId: String, testInLiveSession: Boolean = false) = applyVoiceImpl(voiceId, testInLiveSession)
    fun saveUserProfile(profile: UserPersonalProfile) = saveUserProfileImpl(profile)
    fun buildCurrentBackupJson(): String = buildCurrentBackupJsonImpl()
    fun notifyBackupExportMessage(message: String) = notifyBackupExportMessageImpl(message)
    fun reportBackupError(title: String, message: String) = reportBackupErrorImpl(title, message)
    fun resetBackupRestorePhase() = resetBackupRestorePhaseImpl()
    fun inspectBackupJson(fileName: String, fileSizeBytes: Long, rawJson: String) = inspectBackupJsonImpl(fileName, fileSizeBytes, rawJson)
    fun toggleBackupRestoreCategories(memories: Boolean, conversations: Boolean, contacts: Boolean) = toggleBackupRestoreCategoriesImpl(memories, conversations, contacts)
    fun executeBackupRestoreNow() = executeBackupRestoreNowImpl()
    fun applyIdentityAndLanguageSettings(userGender: String, venomGenderId: String, autoMatchVoice: Boolean, languageId: String, understandAllLanguages: Boolean, allowedLanguageIds: Set<String> = emptySet()) = applyIdentityAndLanguageSettingsImpl(userGender, venomGenderId, autoMatchVoice, languageId, understandAllLanguages, allowedLanguageIds)
    fun clearUserProfile() = clearUserProfileImpl()
    fun saveCustomInstructions(config: GlobalCustomInstructionsConfig) = saveCustomInstructionsImpl(config)
    fun clearCustomInstructions() = clearCustomInstructionsImpl()
    fun saveGirlfriendMode(config: GirlfriendModeConfig) = saveGirlfriendModeImpl(config)
    fun startLiveWithGirlfriendMode() = startLiveWithGirlfriendModeImpl()
    fun resetGirlfriendMode() = resetGirlfriendModeImpl()
    fun speakGitHubOpsSummary(summary: String) = speakGitHubOpsSummaryImpl(summary)
    fun skipUpdateForNow() = skipUpdateForNowImpl()
    fun continueUpdateDownloadInBackground() = continueUpdateDownloadInBackgroundImpl()
    fun checkForUpdates(silent: Boolean = false) = checkForUpdatesImpl(silent)
    fun startForcedUpdateDownload() = startForcedUpdateDownloadImpl()
    fun installDownloadedUpdate() = installDownloadedUpdateImpl()
    fun startNewChatSession() = startNewChatSessionImpl()
    fun openChatSession(sessionId: String) = openChatSessionImpl(sessionId)
    fun renameChatSession(sessionId: String, newTitle: String) = renameChatSessionImpl(sessionId, newTitle)
    fun deleteChatSession(sessionId: String) = deleteChatSessionImpl(sessionId)
    fun confirmClearChat() = confirmClearChatImpl()
    fun onAppBackgrounded() = onAppBackgroundedImpl()
    fun onAppReopenedFromBackground() = onAppReopenedFromBackgroundImpl()
    fun bypassMaintenanceForSession() = bypassMaintenanceForSessionImpl()
    fun updateOwnerVoiceConfig(config: OwnerVoiceConfig) = updateOwnerVoiceConfigImpl(config)
    fun saveEnrolledOwner(profile: OwnerVoiceProfile, autoEnableLock: Boolean = true) = saveEnrolledOwnerImpl(profile, autoEnableLock)
    fun resetOwnerAdaptation(ownerId: String) = resetOwnerAdaptationImpl(ownerId)
    fun deleteEnrolledOwner(ownerId: String) = deleteEnrolledOwnerImpl(ownerId)
    fun pauseOwnerVoiceLock15Min() = pauseOwnerVoiceLock15MinImpl()
    fun resumeOwnerVoiceLock() = resumeOwnerVoiceLockImpl()
    fun pauseLiveMicForVoiceEnrollment() = pauseLiveMicForVoiceEnrollmentImpl()
    fun setAppDarkMode(enabled: Boolean) = setAppDarkModeImpl(enabled)
    fun setReadingModeEnabled(enabled: Boolean) = setReadingModeEnabledImpl(enabled)
    fun updateUltraBatterySaverConfig(config: com.venomai.free.data.model.UltraBatterySaverConfig) = updateUltraBatterySaverConfigImpl(config)
    fun refreshVoskModelStatus(autoStartIfEnabled: Boolean = false) = refreshVoskModelStatusImpl(autoStartIfEnabled)
    fun importVoskModelFromFolder(treeUri: android.net.Uri) = importVoskModelFromFolderImpl(treeUri)
    fun importVoskModelFromZip(zipUri: android.net.Uri) = importVoskModelFromZipImpl(zipUri)
    fun downloadOfflineWakeWordModel(autoEnableAfter: Boolean = false) = downloadOfflineWakeWordModelImpl(autoEnableAfter)
    fun setWakeWordEnabled(enabled: Boolean) = setWakeWordEnabledImpl(enabled)
    fun setWakeWordBackgroundEnabled(enabled: Boolean) = setWakeWordBackgroundEnabledImpl(enabled)
    fun startWakeWordTest() = startWakeWordTestImpl()
    fun stopWakeWordTest() = stopWakeWordTestImpl()
    fun handleExternalWakeWordTrigger(phrase: String = "Hey Venom") = handleExternalWakeWordTriggerImpl(phrase)
    suspend fun executeMacroStepTool(toolName: String, args: kotlinx.serialization.json.JsonObject): Pair<Boolean, String> = executeMacroStepToolImpl(toolName, args)
    fun downloadVoiceGuardianModels() = downloadVoiceGuardianModelsImpl()
    fun setVoiceGuardianEnabled(enabled: Boolean) = setVoiceGuardianEnabledImpl(enabled)
    fun setVoiceGuardianStrictness(level: com.venomai.free.voiceguardian.GuardianStrictness) = setVoiceGuardianStrictnessImpl(level)
    fun verifyVoiceGuardianModels() = verifyVoiceGuardianModelsImpl()
    suspend fun testVoiceGuardianSample(pcmBytes: ByteArray): com.venomai.free.voiceguardian.VerificationResult = testVoiceGuardianSampleImpl(pcmBytes)
    suspend fun processVoiceGuardianEnrollmentSample(pcmBytes: ByteArray, expectedNeuralMode: Boolean? = null): Pair<com.venomai.free.voiceguardian.EnrollmentQualityCheck, Pair<FloatArray?, Boolean>> = processVoiceGuardianEnrollmentSampleImpl(pcmBytes, expectedNeuralMode)
    fun saveVoiceGuardianEnrollment(samples: List<FloatArray>, usedNeuralOnnx: Boolean) = saveVoiceGuardianEnrollmentImpl(samples, usedNeuralOnnx)
    fun applyVenomModeConfig(config: com.venomai.free.modes.VenomModeConfig) = applyVenomModeConfigImpl(config)
    fun addVenomRule(text: String) = addVenomRuleImpl(text)
    fun toggleVenomRule(id: String, enabled: Boolean) = toggleVenomRuleImpl(id, enabled)
    fun deleteVenomRule(id: String) = deleteVenomRuleImpl(id)
    fun restartVenomSessionForRules() = restartVenomSessionForRulesImpl()
    fun saveMusicYouTubeConfig(config: com.venomai.free.media.MusicYouTubeConfig) = saveMusicYouTubeConfigImpl(config)
    fun saveSmtpEmailConfig(config: com.venomai.free.comms.SmtpEmailConfig) = saveSmtpEmailConfigImpl(config)
    fun deleteSmtpEmailConfig() = deleteSmtpEmailConfigImpl()
    fun saveMessageAlertConfig(config: com.venomai.free.comms.MessageAlertConfig) = saveMessageAlertConfigImpl(config)
    fun testSpeakMessageAlertWithGeminiLive() = testSpeakMessageAlertWithGeminiLiveImpl()
    fun saveSocialMediaConfig(config: com.venomai.free.comms.SocialMediaConfig) = saveSocialMediaConfigImpl(config)
    fun scheduleSocialPost(item: com.venomai.free.comms.ScheduledPostItem) = scheduleSocialPostImpl(item)
    fun deleteScheduledSocialPost(id: String) = deleteScheduledSocialPostImpl(id)
    fun saveSecretGirlfriendConfig(config: com.venomai.free.secret.SecretGirlfriendConfig) = saveSecretGirlfriendConfigImpl(config)
    fun setAppLockRealPin(pin: String): Boolean = setAppLockRealPinImpl(pin)
    fun setAppLockDecoyPin(pin: String): Boolean = setAppLockDecoyPinImpl(pin)
    fun clearAppLockDecoyPin() = clearAppLockDecoyPinImpl()
    fun saveAppLockConfig(config: com.venomai.free.applock.AppLockConfig) = saveAppLockConfigImpl(config)
    fun verifyAppLockPin(pin: String): com.venomai.free.applock.PinVerifyResult = verifyAppLockPinImpl(pin)
    fun unlockAppViaBiometricOrVoice() = unlockAppViaBiometricOrVoiceImpl()
    suspend fun verifyVoiceUnlockWithMic(): Result<String> = verifyVoiceUnlockWithMicImpl()
    fun lockAppNow() = lockAppNowImpl()
    fun saveEventTriggersConfig(config: com.venomai.free.triggers.EventTriggersConfig) = saveEventTriggersConfigImpl(config)
    fun addEventTriggerRule(rule: com.venomai.free.triggers.EventTriggerRule) = addEventTriggerRuleImpl(rule)
    fun toggleEventTriggerRule(id: String, enabled: Boolean) = toggleEventTriggerRuleImpl(id, enabled)
    fun deleteEventTriggerRule(id: String) = deleteEventTriggerRuleImpl(id)
    fun testFireEventTriggerRule(rule: com.venomai.free.triggers.EventTriggerRule) = testFireEventTriggerRuleImpl(rule)
    fun deleteVoiceGuardianProfile() = deleteVoiceGuardianProfileImpl()
    fun toggleBargeIn() = toggleBargeInImpl()
    fun toggleBargeInEnabled(enabled: Boolean) = toggleBargeInEnabledImpl(enabled)
    fun toggleAntiSelfInterruptGuard(enabled: Boolean) = toggleAntiSelfInterruptGuardImpl(enabled)
    fun selectBargeInSensitivity(sensitivity: BargeInSensitivity) = selectBargeInSensitivityImpl(sensitivity)
    fun setBargeInCooldownMs(cooldownMs: Int) = setBargeInCooldownMsImpl(cooldownMs)
    fun setBargeInGateMode(mode: com.venomai.free.data.live.BargeInGateMode) = setBargeInGateModeImpl(mode)
    fun manualInterruptCurrentSpeech() = manualInterruptCurrentSpeechImpl()
    fun resetInterruptTelemetry() = resetInterruptTelemetryImpl()
    fun refreshInterruptTelemetry() = refreshInterruptTelemetryImpl()
    fun toggleLiveScreenVision() = toggleLiveScreenVisionImpl()
    fun testAppInstallVoiceAlert() = testAppInstallVoiceAlertImpl()
    fun clearAppInstallHistory() = clearAppInstallHistoryImpl()
    fun refreshThermalSensor() = refreshThermalSensorImpl()
    fun triggerManualCoolDownNow() = triggerManualCoolDownNowImpl()
    fun testThermalVoiceAlert() = testThermalVoiceAlertImpl()
    fun startPomodoroFromSettings() = startPomodoroFromSettingsImpl()
    fun stopPomodoroFromSettings() = stopPomodoroFromSettingsImpl()
    fun cancelScheduledReminder(id: String) = cancelScheduledReminderImpl(id)
    fun speakMorningBriefingNow() = speakMorningBriefingNowImpl()
    fun getEffectiveGoogleAiStudioUrl(): String = getEffectiveGoogleAiStudioUrlImpl()
    fun getEffectiveYoutubeTutorialUrl(): String = getEffectiveYoutubeTutorialUrlImpl()
    fun getEffectiveFreeDailyVoiceLimitSeconds(): Int = getEffectiveFreeDailyVoiceLimitSecondsImpl()
    fun dismissSponsorCard() = dismissSponsorCardImpl()
    fun getLiveFaqItems(): List<com.venomai.free.data.remote.RemoteFaqItem> = getLiveFaqItemsImpl()
    fun getLiveConsentDisclosureText(): String = getLiveConsentDisclosureTextImpl()
    fun selectMoodFromUi(moodId: String) = selectMoodFromUiImpl(moodId)
    fun resetMoodToNormal() = resetMoodToNormalImpl()
    fun updateMoodSettings(transform: (com.venomai.free.mood.VenomMoodState) -> com.venomai.free.mood.VenomMoodState) = updateMoodSettingsImpl(transform)
    fun saveCustomMoodFromUi(existingId: String?, name: String, emoji: String, stylePrompt: String, accentColorHex: Long, preferredVoiceId: String) = saveCustomMoodFromUiImpl(existingId, name, emoji, stylePrompt, accentColorHex, preferredVoiceId)
    fun deleteCustomMoodFromUi(customMoodId: String) = deleteCustomMoodFromUiImpl(customMoodId)
    fun updateTelegramConfig(transform: (com.venomai.free.telegram.TelegramAutomationConfig) -> com.venomai.free.telegram.TelegramAutomationConfig) = updateTelegramConfigImpl(transform)
    fun saveAndVerifyTelegramBotToken(rawToken: String) = saveAndVerifyTelegramBotTokenImpl(rawToken)
    fun clearTelegramBotToken() = clearTelegramBotTokenImpl()
    fun discoverTelegramChatsAndUpdates() = discoverTelegramChatsAndUpdatesImpl()
    fun addManualTelegramChat(chatId: String, alias: String) = addManualTelegramChatImpl(chatId, alias)
    fun deleteSavedTelegramChat(chatId: String) = deleteSavedTelegramChatImpl(chatId)
    fun sendTelegramTestMessage(chatId: String, message: String) = sendTelegramTestMessageImpl(chatId, message)
    fun reloadFavoriteContacts() = reloadFavoriteContactsImpl()
    fun addFavoriteContact(contact: FavoriteContact): FavoriteContactMutationResult = addFavoriteContactImpl(contact)
    fun updateFavoriteContact(contact: FavoriteContact): FavoriteContactMutationResult = updateFavoriteContactImpl(contact)
    fun deleteFavoriteContact(contactId: String) = deleteFavoriteContactImpl(contactId)
    fun updateFavoriteContactsSettings(transform: (FavoriteContactsSettings) -> FavoriteContactsSettings) = updateFavoriteContactsSettingsImpl(transform)
    fun callFavoriteContact(contact: FavoriteContact) = callFavoriteContactImpl(contact)
    fun openFavoriteContactWhatsApp(contact: FavoriteContact, message: String = "") = openFavoriteContactWhatsAppImpl(contact, message)
    fun saveYouTubeApiKey(rawKey: String) = saveYouTubeApiKeyImpl(rawKey)
    fun clearYouTubeApiKey() = clearYouTubeApiKeyImpl()
    fun toggleYouTubeAutoMonitor(enabled: Boolean, intervalMinutes: Int) = toggleYouTubeAutoMonitorImpl(enabled, intervalMinutes)
    fun addTrackedYouTubeChannel(rawHandleOrId: String, isOwnChannel: Boolean) = addTrackedYouTubeChannelImpl(rawHandleOrId, isOwnChannel)
    fun removeTrackedYouTubeChannel(channelId: String) = removeTrackedYouTubeChannelImpl(channelId)
    fun syncAllYouTubeChannels() = syncAllYouTubeChannelsImpl()
    fun loadYouTubeVideoComments(videoId: String, videoTitle: String) = loadYouTubeVideoCommentsImpl(videoId, videoTitle)
    fun updateYouTubeCommentDraft(commentId: String, draft: String, selected: Boolean) = updateYouTubeCommentDraftImpl(commentId, draft, selected)
    fun postSingleYouTubeCommentReply(commentId: String, replyText: String) = postSingleYouTubeCommentReplyImpl(commentId, replyText)
    fun postBatchYouTubeCommentReplies() = postBatchYouTubeCommentRepliesImpl()
    fun setOwnYouTubeChannel(channelId: String) = setOwnYouTubeChannelImpl(channelId)
    fun updateYouTubeVideoMetadata(videoId: String, title: String, description: String, tagsCsv: String) = updateYouTubeVideoMetadataImpl(videoId, title, description, tagsCsv)
}
