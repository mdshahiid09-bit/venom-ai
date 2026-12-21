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

    private val appContext = application.applicationContext
    private val storage = SecurePreferences(appContext)
    private val ownerVoiceStore = OwnerVoiceStore(appContext)
    val ownerVoiceRecorder = OwnerVoiceEnrollmentRecorder(appContext)
    private val voiceGuardianAssetManager = com.venomai.free.voiceguardian.ModelAssetManager(appContext)
    private val voiceGuardianStore = com.venomai.free.voiceguardian.VoiceProfileStore(appContext)
    private val voiceGuardianEngine = com.venomai.free.voiceguardian.VoiceGuardianEngine(
        assetManager = voiceGuardianAssetManager,
        profileStore = voiceGuardianStore
    )
    private val _voiceGuardianUiState = MutableStateFlow(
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
    private val venomModeStore = com.venomai.free.modes.VenomModeStore(appContext)
    private val _venomModeConfig = MutableStateFlow(venomModeStore.load())
    val venomModeConfig: StateFlow<com.venomai.free.modes.VenomModeConfig> = _venomModeConfig.asStateFlow()
    private val _agenticProgress = MutableStateFlow(com.venomai.free.modes.AgenticProgressState())
    val agenticProgress: StateFlow<com.venomai.free.modes.AgenticProgressState> = _agenticProgress.asStateFlow()

    private val venomRulesStore = com.venomai.free.rules.VenomRulesStore(appContext)
    private val _venomRules = MutableStateFlow(venomRulesStore.loadAll())
    val venomRules: StateFlow<List<com.venomai.free.rules.VenomRuleItem>> = _venomRules.asStateFlow()
    private val _venomRulesPendingRestart = MutableStateFlow(false)
    val venomRulesPendingRestart: StateFlow<Boolean> = _venomRulesPendingRestart.asStateFlow()

    private val musicYouTubeStore = com.venomai.free.media.MusicYouTubeStore(appContext)
    private val _musicYouTubeConfig = MutableStateFlow(musicYouTubeStore.load())
    val musicYouTubeConfig: StateFlow<com.venomai.free.media.MusicYouTubeConfig> = _musicYouTubeConfig.asStateFlow()

    private val smtpEmailStore = com.venomai.free.comms.SmtpEmailStore(appContext)
    private val _smtpEmailConfig = MutableStateFlow(smtpEmailStore.load())
    val smtpEmailConfig: StateFlow<com.venomai.free.comms.SmtpEmailConfig> = _smtpEmailConfig.asStateFlow()

    private val messageAlertStore = com.venomai.free.comms.MessageAlertStore(appContext)
    private val _messageAlertConfig = MutableStateFlow(messageAlertStore.load())
    val messageAlertConfig: StateFlow<com.venomai.free.comms.MessageAlertConfig> = _messageAlertConfig.asStateFlow()

    private val socialMediaStore = com.venomai.free.comms.SocialMediaStore(appContext)
    private val _socialMediaConfig = MutableStateFlow(socialMediaStore.loadConfig())
    val socialMediaConfig: StateFlow<com.venomai.free.comms.SocialMediaConfig> = _socialMediaConfig.asStateFlow()
    private val _scheduledPosts = MutableStateFlow(socialMediaStore.loadScheduledPosts())
    val scheduledPosts: StateFlow<List<com.venomai.free.comms.ScheduledPostItem>> = _scheduledPosts.asStateFlow()

    private val secretGfStore = com.venomai.free.secret.SecretGirlfriendStore(appContext)
    private val _secretGfConfig = MutableStateFlow(secretGfStore.load())
    val secretGfConfig: StateFlow<com.venomai.free.secret.SecretGirlfriendConfig> = _secretGfConfig.asStateFlow()
    @Volatile private var sessionForcedFriendlyDueToMinor: Boolean = false
    @Volatile private var latestUserMoodText: String = ""
    @Volatile private var lastSilentMoodAutoShiftMs: Long = 0L

    private val appLockStore = com.venomai.free.applock.AppLockStore(appContext)
    private val _appLockConfig = MutableStateFlow(appLockStore.load())
    val appLockConfig: StateFlow<com.venomai.free.applock.AppLockConfig> = _appLockConfig.asStateFlow()
    private val _isAppLocked = MutableStateFlow(appLockStore.load().let { it.enabled && it.hasRealPin && com.venomai.free.applock.AppLockSection.FULL_APP.id in it.lockedSections })
    val isAppLocked: StateFlow<Boolean> = _isAppLocked.asStateFlow()
    private val _isDecoyModeActive = MutableStateFlow(false)
    val isDecoyModeActive: StateFlow<Boolean> = _isDecoyModeActive.asStateFlow()
    private var appBackgroundedAtMs: Long = 0L
    private var pendingLockedScreen: AppScreen? = null
    private val unlockedSectionsInSession = mutableSetOf<String>()

    private val eventTriggersStore = com.venomai.free.triggers.EventTriggersStore(appContext)
    private val _eventTriggersConfig = MutableStateFlow(eventTriggersStore.loadConfig())
    val eventTriggersConfig: StateFlow<com.venomai.free.triggers.EventTriggersConfig> = _eventTriggersConfig.asStateFlow()
    private val _eventTriggerRules = MutableStateFlow(eventTriggersStore.loadRules())
    val eventTriggerRules: StateFlow<List<com.venomai.free.triggers.EventTriggerRule>> = _eventTriggerRules.asStateFlow()
    private val _eventTriggerLogs = MutableStateFlow(eventTriggersStore.loadLogs())
    val eventTriggerLogs: StateFlow<List<com.venomai.free.triggers.TriggerLogEntry>> = _eventTriggerLogs.asStateFlow()

    private val spokenAnnouncer = com.venomai.free.triggers.VenomSpokenAnnouncer(appContext)
    private val chatSessionStore = com.venomai.free.data.chat.ChatSessionHistoryStore(appContext)
    private val googleAuthManager = com.venomai.free.auth.VenomGoogleAuthManager(appContext)
    private val _authState = MutableStateFlow(com.venomai.free.auth.VenomAuthUiState(isChecking = true))
    val authState: StateFlow<com.venomai.free.auth.VenomAuthUiState> = _authState.asStateFlow()
    private val _chatSessions = MutableStateFlow(chatSessionStore.loadAllSessions())
    val chatSessions: StateFlow<List<com.venomai.free.data.chat.LocalChatSession>> = _chatSessions.asStateFlow()
    private val _activeChatSessionId = MutableStateFlow(chatSessionStore.getActiveSessionId())
    val activeChatSessionId: StateFlow<String> = _activeChatSessionId.asStateFlow()
    private val memoryStore = MemoryStore(appContext)
    private val favoriteContactsRepo = FavoriteContactsRepository.create(appContext)
    val updateManager = GitHubUpdateManager(appContext)
    val rtdbRepository = FirebaseRtdbRepository(appContext)
    private val analytics = VenomAnalytics(appContext)

    private val phaseToolRegistry = VenomToolRegistry(application)
    @Volatile
    private var latestCameraFrameJpeg: ByteArray? = null

    private val _uiState = MutableStateFlow(VenomUiState())
    val uiState: StateFlow<VenomUiState> = _uiState.asStateFlow()

    private val toolsExecutor = DeviceToolsExecutor(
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
    private val adminLabStore = com.venomai.free.auth.AdminLabStore(appContext)
    private val _adminLabConfig = MutableStateFlow(adminLabStore.loadConfig())
    val adminLabConfig: StateFlow<com.venomai.free.auth.AdminLabConfig> = _adminLabConfig.asStateFlow()
    private val _adminRoadmapItems = MutableStateFlow(adminLabStore.loadRoadmap())
    val adminRoadmapItems: StateFlow<List<com.venomai.free.auth.AdminRoadmapItem>> = _adminRoadmapItems.asStateFlow()
    private val _adminPlanPreviewMode = MutableStateFlow(com.venomai.free.auth.AdminPlanPreviewMode.ADMIN)
    val adminPlanPreviewMode: StateFlow<com.venomai.free.auth.AdminPlanPreviewMode> = _adminPlanPreviewMode.asStateFlow()
    private val _promptTokenBudget = MutableStateFlow(com.venomai.free.auth.PromptTokenBudgetSnapshot())
    val promptTokenBudget: StateFlow<com.venomai.free.auth.PromptTokenBudgetSnapshot> = _promptTokenBudget.asStateFlow()
    private val sessionMemoryExtractor = com.venomai.free.brain.SessionMemoryExtractor()
    private var sessionInsightJob: kotlinx.coroutines.Job? = null
    private var turnsSinceLastInsightExtraction: Int = 0
    private val aiBrain = AIBrain(memoryStore, toolsExecutor)


    private val apiKeyVerificationService = ApiKeyVerificationService()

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

    private val transcriptChatModelStore = com.venomai.free.data.chat.TranscriptChatModelStore(appContext)
    private val _transcriptChatModelConfig = MutableStateFlow(transcriptChatModelStore.load())
    val transcriptChatModelConfig: StateFlow<com.venomai.free.data.chat.TranscriptChatModelConfig> = _transcriptChatModelConfig.asStateFlow()
    private val _transcriptFetchedModels = MutableStateFlow<List<String>>(emptyList())
    val transcriptFetchedModels: StateFlow<List<String>> = _transcriptFetchedModels.asStateFlow()
    private val _isTranscriptFetchingModels = MutableStateFlow(false)
    val isTranscriptFetchingModels: StateFlow<Boolean> = _isTranscriptFetchingModels.asStateFlow()
    private val _isTranscriptTestingConnection = MutableStateFlow(false)
    val isTranscriptTestingConnection: StateFlow<Boolean> = _isTranscriptTestingConnection.asStateFlow()
    private val _transcriptModelStatusMessage = MutableStateFlow<String?>(null)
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

    private val transcriptLock = Any()
    private val pendingUserTranscript = StringBuilder()
    private var lastCommittedUserText: String = ""
    private var lastCommittedUserAtMs: Long = 0L
    private var lastCommittedModelText: String = ""
    private var lastCommittedModelAtMs: Long = 0L
    private val pendingModelTranscript = StringBuilder()
    private val conversationContext = ArrayDeque<String>(MAX_CONTEXT_MESSAGES)
    private var retryAttempts = 0
    private var userRequestedStop = false
    private val chatClient = GeminiChatClient()
    private val chatVisionClient = com.venomai.free.data.chat.ChatVisionClient()
    private val announcementAnalyticsTracker = com.venomai.free.data.remote.AnnouncementAnalyticsTracker(appContext)
    @Volatile private var lastAnnouncedCompletionSignature: String = ""
    @Volatile private var pendingFallbackSwitchDeferred: CompletableDeferred<Boolean>? = null
    private var websiteBuildJob: kotlinx.coroutines.Job? = null
    private var androidBuildJob: kotlinx.coroutines.Job? = null
    private var lastWebsitePrompt: String = ""
    private var lastAndroidPrompt: String = ""
    private var retryJob: kotlinx.coroutines.Job? = null
    private var toolExecutionJob: kotlinx.coroutines.Job? = null
    private var chatRequestJob: kotlinx.coroutines.Job? = null
    private var backgroundUpdateJob: kotlinx.coroutines.Job? = null
    private var freeVoiceTimerJob: kotlinx.coroutines.Job? = null
    private var brainAnalysisJob: kotlinx.coroutines.Job? = null
    private var liveScreenVisionJob: kotlinx.coroutines.Job? = null
    @Volatile private var companionSleeping: Boolean = false
    private val sleepWakeMatcher = com.venomai.free.brain.SleepWakeWordMatcher()
    private val venomMoodStore = com.venomai.free.mood.VenomMoodStore(appContext)
    private val _venomMoodState = MutableStateFlow(venomMoodStore.load())
    val venomMoodState: StateFlow<com.venomai.free.mood.VenomMoodState> = _venomMoodState.asStateFlow()
    private val telegramAutomationStore = com.venomai.free.telegram.TelegramAutomationStore(appContext)
    private val telegramApiClient = com.venomai.free.telegram.TelegramApiClient()
    private val _telegramState = MutableStateFlow(buildInitialTelegramUiState())
    val telegramState: StateFlow<com.venomai.free.telegram.TelegramRuntimeUiState> = _telegramState.asStateFlow()
    private val youtubeStore = com.venomai.free.youtube.YouTubeAutomationStore(appContext)
    private val youtubeApiClient = com.venomai.free.youtube.YouTubeDataApiClient()
    private val _youtubeState = MutableStateFlow(youtubeStore.buildState())
    val youtubeState: StateFlow<com.venomai.free.youtube.YouTubeAutomationState> = _youtubeState.asStateFlow()
    @Volatile private var companionSleepAudioMuted: Boolean = false
    @Volatile private var companionPrivacyStopped: Boolean = false
    @Volatile private var companionAutoSpeechEnabled: Boolean = false
    @Volatile private var companionInitialGreetingSent: Boolean = true
    private val lastInputAmpUiUpdateMs = java.util.concurrent.atomic.AtomicLong(0L)
    private val lastOutputAmpUiUpdateMs = java.util.concurrent.atomic.AtomicLong(0L)
    @Volatile private var lastProactiveSpeechAtMs: Long = 0L
    private var proactiveHomeMonitorJob: kotlinx.coroutines.Job? = null
    private var advanceBrainMonitorJob: kotlinx.coroutines.Job? = null
    private val proactiveHomeState = com.venomai.free.brain.ProactiveHomeState()
    private val recentExecutedToolCalls = java.util.concurrent.ConcurrentHashMap<String, Long>()
    private var lastSentText: String = ""
    private var lastSentAtMs: Long = 0L
    private var lastActiveChatImages: List<com.venomai.free.data.chat.ChatAttachment> = emptyList()
    private var lastActiveChatImagesAtMs: Long = 0L
    private var lastInterruptHandledMs: Long = 0L
    @Volatile private var pendingVoicePreviewPrompt: String? = null
    @Volatile private var pendingLiveReconnectAfterTurnReason: String? = null
    @Volatile private var pendingModelSwitchRollbackId: String? = null
    @Volatile private var activeVoiceTurnRequestId: String? = null
    @Volatile private var lastAudioDropWarnMs: Long = 0L
    @Volatile private var lastLiveTextExchangeAtMs: Long = 0L
    @Volatile private var lastConfirmedInputTranscriptAtMs: Long = 0L
    @Volatile private var lastLocalSpeechConfirmedAtMs: Long = 0L
    @Volatile private var recentPeakSpeechConfidence: Float = 0f
    @Volatile private var lastModelAudioAtMs: Long = 0L
    @Volatile private var liveDisableGoogleSearchForSession: Boolean = false
    @Volatile private var liveCompatSetupMode: Boolean = false
    @Volatile private var liveFallbackModelOverride: String? = null
    private val triedLiveFallbackModels = java.util.Collections.synchronizedSet(mutableSetOf<String>())
    private val sentAudioPacketCounter = java.util.concurrent.atomic.AtomicLong(0L)
    private val audioChunksPlayedInTurn = java.util.concurrent.atomic.AtomicInteger(0)
    private var rtdbTriggeredUpdateCheck: Boolean = false
    private var lastRtdbPolicySignature: String? = null

    private val liveClient: GeminiLiveClient = GeminiLiveClient(object : GeminiLiveClient.Listener {
        override fun onSetupComplete(sessionId: Long, handshakeLatencyMs: Long) {
            val currentSettings = _uiState.value.settings
            pendingModelSwitchRollbackId = null
            playbackController.beginSession(sessionId)
            audioEngine.setMuted(_uiState.value.isMuted)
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
            val isExplicitStopCommand = Regex("\\b(stop|ruko|ruk ja|chup|bas kar|band karo|cancel)\\b").containsMatchIn(lowerText)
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

        override fun onInterrupted(sessionId: Long, responseId: String?) {
            com.venomai.free.keyboard.VenomKeyboardBridge.setAssistantSpeaking(false)
            val now = System.currentTimeMillis()
            val settings = _uiState.value.settings
            if (!settings.bargeInEnabled && audioEngine.isActivelyPlayingAudio()) {
                audioEngine.recordExternalInterrupt("Server Echo Suppressed (Barge-In OFF)", wasSuppressed = true)
                _uiState.update { it.copy(interruptTelemetry = audioEngine.currentInterruptTelemetry()) }
                return
            }
            if (now - lastInterruptHandledMs < 280L) {
                audioEngine.clearBargeInGate()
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
            _uiState.update { state ->
                if (state.connectionState == LiveConnectionState.SPEAKING ||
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
    })

    private val audioEngine: LiveAudioEngine = LiveAudioEngine(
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

    private val playbackController: ResponsePlaybackController = ResponsePlaybackController(
        enqueueToAudioEngine = { pcm -> audioEngine.enqueueOutputPcm(pcm) },
        flushAudioEngine = { audioEngine.flushPlayback() },
        clearBargeInGate = { audioEngine.clearBargeInGate() },
        onDiagnosticLog = { msg -> addLog("PLAYBACK", msg) }
    )

    // Startup-safe declarations: all StateFlows, receivers, locks & lazy delegates MUST be
    // initialized BEFORE init { } because viewModelScope runs on Dispatchers.Main.immediate.
    private val _backupRestorePhase = MutableStateFlow<BackupRestoreUiPhase>(BackupRestoreUiPhase.Idle)
    val backupRestorePhase: StateFlow<BackupRestoreUiPhase> = _backupRestorePhase.asStateFlow()
    @Volatile private var lastAnnouncedUpdateTag: String? = null
    private var batteryReceiver: android.content.BroadcastReceiver? = null
    @Volatile private var isClearingViewModel = false
    private var updateAnnounceClient: GeminiLiveClient? = null
    private var updateAnnounceTrack: android.media.AudioTrack? = null
    private var updateAnnounceTimeoutJob: kotlinx.coroutines.Job? = null
    private var updateAnnouncePlaybackJob: kotlinx.coroutines.Job? = null
    private val updateAnnounceAudioLock = Any()
    @Volatile private var cachedVoskModelDir: java.io.File? = null

    private val wakeWordEngine: com.venomai.free.data.wakeword.VoskWakeWordEngine by lazy {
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
    @Volatile private var isDownloadingVoskModel = false

    init {
        runCatching { audioEngine.setVoiceGuardianEngine(voiceGuardianEngine) }
        runCatching { bindEventTriggersServiceBridge() }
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
        viewModelScope.launch {
            voiceGuardianAssetManager.status.collect { status ->
                _voiceGuardianUiState.update { it.copy(modelStatus = status) }
            }
        }
        val loadedSettings = storage.loadSettings()
        syncMonitorConfigsFromSettings(loadedSettings)
        com.venomai.free.automation.ThermalCoolingEngine.readSnapshot(appContext)
        val loadedTranscripts = storage.loadTranscripts()
        val loadedMemories = memoryStore.all()
        val loadedFavContacts = favoriteContactsRepo.getContacts()
        val loadedFavSettings = favoriteContactsRepo.getSettings()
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
                licenseState = storage.loadCustomerLicenseState(),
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
                            "Aaj ka $gfLimitTxt Free Girlfriend Mode limit poora ho gaya hai — standard Venom AI continue hai."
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
                    "RESET" -> if (!current.licenseState.hasActivePaidOrEvalAccess()) {
                        val limitTxt = PlanEntitlementEngine.formatMinutesShort((currentEnt.dailyVoiceSecondsLimit / 60).coerceAtLeast(1))
                        "Admin ne sabhi Free users ka daily quota reset kar diya hai! Aapko naya $limitTxt limit mil gaya hai."
                    } else null
                    "REWIND" -> if (!current.licenseState.hasActivePaidOrEvalAccess()) {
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

    private fun addLog(tag: String, rawMessage: String, isError: Boolean = false) {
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

    fun reloadMemories() {
        _uiState.update { it.copy(memories = memoryStore.all()) }
    }

    fun addManualMemory(text: String, category: String): MemoryAddOutcome {
        val cleaned = text.trim()
        if (cleaned.isEmpty()) {
            _uiState.update { it.copy(snackbarMessage = "Memory content cannot be empty.") }
            return MemoryAddOutcome(entry = null)
        }
        val activeMemCap = if (_uiState.value.licenseState.isAdminLicense()) MemoryStore.MAX_MEMORIES_ADMIN else MemoryStore.MAX_MEMORIES
        val outcome = memoryStore.add(cleaned, category, isManual = true, maxLimit = activeMemCap)
        if (outcome.limitReached) {
            addLog("MEMORY", "Manual memory blocked: ${MemoryStore.MAX_MEMORIES}/${MemoryStore.MAX_MEMORIES} limit reached", isError = true)
            _uiState.update {
                it.copy(
                    snackbarMessage = "Memory limit reached (${MemoryStore.MAX_MEMORIES} / ${MemoryStore.MAX_MEMORIES}). Delete an existing memory first."
                )
            }
            return outcome
        }
        val saved = outcome.entry ?: return outcome
        reloadMemories()
        val msg = if (outcome.wasDuplicateUpdated) {
            addLog("MEMORY", "Updated duplicate manual memory [${saved.category}]")
            "Duplicate memory updated [${saved.category}]."
        } else {
            addLog("MEMORY", "Saved manual memory [${saved.category}]")
            "Memory saved permanently [${saved.category}]."
        }
        _uiState.update { it.copy(snackbarMessage = msg) }
        refreshLiveSessionAfterMemoryChange("Memories updated")
        return outcome
    }

    fun editMemory(id: String, newText: String, newCategory: String) {
        val cleaned = newText.trim()
        if (cleaned.isEmpty()) {
            _uiState.update { it.copy(snackbarMessage = "Memory content cannot be empty.") }
            return
        }
        if (memoryStore.containsNormalized(cleaned, excludeId = id)) {
            _uiState.update { it.copy(snackbarMessage = "A matching memory already exists.") }
            return
        }
        if (memoryStore.update(id, cleaned, newCategory)) {
            reloadMemories()
            addLog("MEMORY", "Updated memory [$newCategory]")
            _uiState.update { it.copy(snackbarMessage = "Memory updated.") }
            refreshLiveSessionAfterMemoryChange("Memory edited")
        }
    }

    fun toggleMemoryPaused(paused: Boolean) {
        updateSettings(if (paused) "Memory paused." else "Memory resumed.") {
            it.copy(memoryPaused = paused)
        }
    }

    fun toggleAutoMemoryEnabled(enabled: Boolean) {
        updateSettings(if (enabled) "Smart Auto-Memory enabled." else "Smart Auto-Memory disabled.") {
            it.copy(autoMemoryEnabled = enabled)
        }
        refreshLiveSessionAfterMemoryChange("Smart Auto-Memory toggled")
    }

    fun toggleCrossSessionRecallEnabled(enabled: Boolean) {
        updateSettings(if (enabled) "Cross-Session Recall enabled." else "Cross-Session Recall disabled.") {
            it.copy(crossSessionRecallEnabled = enabled)
        }
        refreshLiveSessionAfterMemoryChange("Cross-Session Recall toggled")
    }

    fun deleteMemory(id: String) {
        if (memoryStore.removeById(id)) {
            reloadMemories()
            addLog("MEMORY", "Deleted a saved memory")
            _uiState.update { it.copy(snackbarMessage = "Memory deleted.") }
            refreshLiveSessionAfterMemoryChange("Memory deleted")
        }
    }

    private fun refreshLiveSessionAfterMemoryChange(reason: String) {
        val current = _uiState.value
        if (current.settings.hasApiKey && isLiveSessionActive(current.connectionState)) {
            reconnectLiveWithCurrentState(reason)
        }
    }

    fun toggleMute() {
        val next = !_uiState.value.isMuted
        audioEngine.setMuted(next)
        _uiState.update { state ->
            val nextStatus = when {
                state.connectionState == LiveConnectionState.LISTENING && next -> "Muted"
                state.connectionState == LiveConnectionState.LISTENING && !next -> "Listening"
                else -> state.statusMessage
            }
            state.copy(isMuted = next, statusMessage = nextStatus)
        }
        val active = _uiState.value.connectionState
        if (active == LiveConnectionState.LISTENING || active == LiveConnectionState.SPEAKING || active == LiveConnectionState.THINKING || active == LiveConnectionState.INTERRUPTED) {
            LiveSessionService.updateState(
                appContext,
                isMuted = next,
                status = if (next) "Microphone muted — tap Resume Mic" else "Listening on ${_uiState.value.settings.modelId}"
            )
        }
    }

    private val navBackStack = com.venomai.free.data.model.NavigationBackStack()

    fun navigateTo(screen: AppScreen) {
        val flags = _uiState.value.rtdbState.snapshot.featureFlags
        if (screen == AppScreen.GirlfriendModeSection && !flags.girlfriendModeEnabled) {
            _uiState.update { it.copy(snackbarMessage = "Girlfriend Mode is currently disabled by owner config.") }
            return
        }
        if (screen == AppScreen.VoiceStudioSection && !flags.voiceStudioEnabled) {
            _uiState.update { it.copy(snackbarMessage = "Voice Studio is currently disabled by owner config.") }
            return
        }
        if ((screen == AppScreen.PlansLicenseSection || screen == AppScreen.BuyPlanSection) && !flags.plansScreenEnabled) {
            _uiState.update { it.copy(snackbarMessage = "Plans & License screen is currently disabled by owner config.") }
            return
        }
        val secDecision = com.venomai.free.data.remote.AdminRealtimePolicyEvaluator.evaluateSectionAccess(
            sectionName = screen.javaClass.simpleName,
            effectiveTier = _uiState.value.currentEntitlements().effectivePlan,
            snapshot = _uiState.value.rtdbState.snapshot,
            isOwnerBypass = _uiState.value.licenseState.isOwnerMasterBypass()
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

    fun toggleLiveSession() {
        val state = _uiState.value
        val isActive = state.connectionState == LiveConnectionState.CONNECTING ||
            state.connectionState == LiveConnectionState.RECONNECTING ||
            state.connectionState == LiveConnectionState.LISTENING ||
            state.connectionState == LiveConnectionState.INTERRUPTED ||
            state.connectionState == LiveConnectionState.THINKING ||
            state.connectionState == LiveConnectionState.SPEAKING
        if (isActive) stopLiveSession() else startLiveSession()
    }

    fun startLiveSession() {
        stopUpdateVoiceAnnouncement()
        // Atomic mic handoff: release Vosk AudioRecord BEFORE Gemini Live acquires microphone
        pauseWakeWordForLiveSession()
        // Pre-warm Voice Guardian ONNX sessions off the audio thread so first owner turn is fast
        if (voiceGuardianEngine.isGateActive()) {
            viewModelScope.launch {
                runCatching { voiceGuardianAssetManager.verifyOnnxSessionsLoad() }
            }
        }
        val currentState = _uiState.value
        val snap = currentState.rtdbState.snapshot
        if (snap.maintenance.enabled && !currentState.isMaintenanceBypassed()) {
            _uiState.update {
                it.copy(
                    statusMessage = "Maintenance",
                    snackbarMessage = snap.maintenance.message.ifBlank { "App is in Maintenance Mode." }
                )
            }
            return
        }
        val rawSettings = _uiState.value.settings
        if (!rawSettings.hasApiKey) {
            _uiState.update { it.copy(showApiKeyMissingDialog = true, statusMessage = "Offline") }
            return
        }
        val ent = PlanEntitlementEngine.resolve(
            _uiState.value.licenseState,
            _uiState.value.rtdbState.snapshot.freePlanPolicy,
            _uiState.value.rtdbState.snapshot.featureFlags
        )
        val usedSeconds = storage.loadDailyVoiceSecondsUsed()
        if (ent.isDailyVoiceTimeExceeded(usedSeconds)) {
            val limitTxt = PlanEntitlementEngine.formatMinutesShort(ent.dailyVoiceSecondsLimit / 60)
            _uiState.update {
                it.copy(
                    dailyVoiceSecondsUsed = usedSeconds,
                    isFreeVoiceMeterActive = false,
                    statusMessage = "Offline",
                    snackbarMessage = "Aaj ka $limitTxt Free talk limit poora ho gaya hai. Pehle license key activate karo."
                )
            }
            return
        }
        startFreeVoiceUsageTickerIfNeeded()
        val planSanitizedModel = PlanEntitlementEngine.sanitizeModelForPlan(rawSettings.modelId, ent)
        val governedStartModel = com.venomai.free.data.remote.AdminPhaseBPolicyEvaluator.resolveGovernedLiveModel(
            requestedModelId = planSanitizedModel,
            fallbackDefaultModelId = COMPAT_LIVE_FALLBACK_MODEL,
            governance = _uiState.value.rtdbState.snapshot.apiGovernance
        )
        if (governedStartModel.wasOverridden) {
            addLog("API_GOV", governedStartModel.reason)
        }
        val settings = rawSettings.copy(
            modelId = governedStartModel.effectiveModelId,
            voiceName = PlanEntitlementEngine.sanitizeVoiceForPlan(resolveMoodVoiceForNextSession(rawSettings.voiceName, ent), ent),
            orbStyleId = PlanEntitlementEngine.sanitizeOrbForPlan(rawSettings.orbStyleId, ent)
        )
        val currentMemories = memoryStore.all()
        addLog("LIVE", "Connecting to ${settings.modelId} (${currentMemories.size} memories)")
        _uiState.update {
            it.copy(
                connectionState = LiveConnectionState.CONNECTING,
                statusMessage = "Connecting",
                errorBanner = null,
                memories = currentMemories,
                telemetry = LiveTelemetry(loudspeakerActive = settings.loudspeakerEnabled)
            )
        }
        userRequestedStop = false
        liveDisableGoogleSearchForSession = false
        liveCompatSetupMode = false
        liveFallbackModelOverride = null
        triedLiveFallbackModels.clear()
        _uiState.update {
            it.copy(
                activeLiveModelId = settings.modelId,
                isUsingFallbackLiveModel = false
            )
        }
        lastLiveTextExchangeAtMs = 0L
        lastConfirmedInputTranscriptAtMs = 0L
        lastLocalSpeechConfirmedAtMs = 0L
        recentPeakSpeechConfidence = 0f
        retryAttempts = 0
        retryJob?.cancel()
        toolExecutionJob?.cancel()
        aiBrain.toolOrchestrator.resetSessionGuards()
        liveClient.connect(
            settings = settings,
            memories = currentMemories,
            recentContext = conversationContext.toList(),
            userProfile = _uiState.value.userProfile,
            customInstructions = _uiState.value.customInstructions,
            girlfriendMode = _uiState.value.girlfriendMode,
            licenseState = _uiState.value.licenseState,
            supportLinks = _uiState.value.rtdbState.snapshot.supportLinks,
            freePlanPolicy = _uiState.value.rtdbState.snapshot.freePlanPolicy,
            adminDiagnosticContext = buildCombinedAiContext(_uiState.value),
            plans = _uiState.value.rtdbState.snapshot.plans,
            featureFlags = _uiState.value.rtdbState.snapshot.featureFlags,
            appName = _uiState.value.effectiveAppName(),
            developerName = _uiState.value.effectiveDeveloperName(),
            pastSessionsDigest = buildCrossSessionDigestIfEnabled()
        )
    }

    fun stopLiveSession() {
        val finishedMessages = _uiState.value.transcripts
        if (finishedMessages.size >= 2) {
            triggerSessionInsightExtraction(_activeChatSessionId.value, finishedMessages, immediate = true)
            recordCompletedSessionAndCheckReviewPrompt()
        }
        freeVoiceTimerJob?.cancel()
        freeVoiceTimerJob = null
        val used = storage.loadDailyVoiceSecondsUsed()
        val usedGf = storage.loadDailyGirlfriendSecondsUsed()
        if (used > 0 || usedGf > 0) pushFreeVoiceUsageToCloud(used, usedGf)
        userRequestedStop = true
        lastLiveTextExchangeAtMs = 0L
        lastConfirmedInputTranscriptAtMs = 0L
        lastLocalSpeechConfirmedAtMs = 0L
        recentPeakSpeechConfidence = 0f
        retryJob?.cancel()
        toolExecutionJob?.cancel()
        brainAnalysisJob?.cancel()
        stopContinuousLiveScreenVisionAndHomeMonitor()
        liveClient.disconnect()
        stopAudioAndService()
        commitPendingUserTurnIfNeeded()
        commitPendingModelTurnIfNeeded()
        liveDisableGoogleSearchForSession = false
        liveCompatSetupMode = false
        liveFallbackModelOverride = null
        triedLiveFallbackModels.clear()
        _uiState.update {
            it.copy(
                connectionState = LiveConnectionState.IDLE,
                statusMessage = "Offline",
                activeLiveModelId = null,
                isUsingFallbackLiveModel = false,
                isFreeVoiceMeterActive = false,
                inputAmplitude = 0f,
                outputAmplitude = 0f
            )
        }
    }

    fun isTypedChatLockedByOwnerVoice(): Boolean {
        val state = _uiState.value
        val vg = _voiceGuardianUiState.value
        return com.venomai.free.data.live.VoiceGateStateMachine.isTypedChatLocked(
            voiceGuardianEnabled = vg.isEnabled,
            voiceGuardianHasVoice = vg.hasEnrolledVoice,
            ownerLockEnabled = state.ownerVoiceConfig.ownerLockEnabled,
            enrolledOwnersCount = state.enrolledOwners.size,
            temporaryPauseUntilMs = state.ownerVoiceConfig.temporaryPauseUntilMs
        )
    }

    fun sendLiveText(
        text: String,
        attachments: List<com.venomai.free.data.chat.ChatAttachment> = emptyList()
    ) {
        if (isTypedChatLockedByOwnerVoice()) {
            _uiState.update {
                it.copy(
                    snackbarMessage = com.venomai.free.data.live.VoiceGateStateMachine.TYPED_CHAT_LOCK_MESSAGE
                )
            }
            return
        }
        val cleaned = text.trim()
        if (cleaned.isEmpty() && attachments.isEmpty()) return
        val now = System.currentTimeMillis()
        if (attachments.isEmpty() && cleaned.equals(lastSentText, ignoreCase = true) && (now - lastSentAtMs) < 1200L) {
            return
        }
        lastSentText = cleaned
        lastSentAtMs = now
        val state = _uiState.value
        val hasDedicatedVisionReady = attachments.any { it.isImage } && state.chatVisionConfig.hasApiKey()
        if (!state.settings.hasApiKey && !hasDedicatedVisionReady) {
            _uiState.update { it.copy(showApiKeyMissingDialog = true) }
            return
        }

        val liveActiveNow = isLiveSessionActive(state.connectionState)
        val hasFreshActiveImage = lastActiveChatImages.isNotEmpty() &&
            (now - lastActiveChatImagesAtMs) <= 10 * 60_000L
        val isImageFollowUpQuestion = attachments.isEmpty() &&
            hasFreshActiveImage &&
            isLikelyImageFollowUpQuery(cleaned, now - lastActiveChatImagesAtMs)

        // Always route image/file attachments AND follow-up questions about recently uploaded images
        // through native Multimodal Gemini Vision (inlineData) in BOTH Live & Idle modes.
        if (!liveActiveNow || attachments.isNotEmpty() || isImageFollowUpQuestion) {
            val effectiveAttachments = if (attachments.isNotEmpty()) {
                attachments
            } else if (isImageFollowUpQuestion) {
                lastActiveChatImages
            } else {
                emptyList()
            }
            sendStandaloneChatText(
                cleaned = cleaned,
                attachments = effectiveAttachments,
                showAttachmentInBubble = attachments.isNotEmpty(),
                syncToLiveVoiceContext = liveActiveNow && effectiveAttachments.isNotEmpty()
            )
            return
        }

        val ent = PlanEntitlementEngine.resolve(
            state.licenseState,
            state.rtdbState.snapshot.freePlanPolicy,
            state.rtdbState.snapshot.featureFlags
        )
        val usedSeconds = storage.loadDailyVoiceSecondsUsed()
        if (ent.isDailyVoiceTimeExceeded(usedSeconds)) {
            val limitTxt = PlanEntitlementEngine.formatMinutesShort(ent.dailyVoiceSecondsLimit / 60)
            _uiState.update {
                it.copy(
                    dailyVoiceSecondsUsed = usedSeconds,
                    isFreeVoiceMeterActive = false,
                    snackbarMessage = "Aaj ka $limitTxt Free talk limit poora ho gaya hai. Pehle license key activate karo."
                )
            }
            return
        }
        viewModelScope.launch {
            val res = aiBrain.processInput(
                AIRequest(
                    rawInput = cleaned,
                    isVoiceTurn = false,
                    recentContext = conversationContext.toList(),
                    settings = _uiState.value.settings
                )
            )
            addLog(
                "BRAIN",
                "Intent=${res.intent.type.name} (${String.format(java.util.Locale.US, "%.2f", res.intent.confidence)}) depth=${res.blueprint.depth.name} lang=${res.blueprint.preferredLanguage.name} subtasks=${res.reasoningAnalysis.subtasks.size}"
            )
        }
        if (liveClient.sendTextMessage(cleaned)) {
            lastLiveTextExchangeAtMs = System.currentTimeMillis()
            val nextUsed = storage.incrementDailyTurnsUsed()
            _uiState.update { it.copy(dailyTurnsUsed = nextUsed) }
            appendTranscriptMessage(TranscriptRole.USER, cleaned)
        } else {
            _uiState.update { it.copy(errorBanner = "Failed to send message over live socket.") }
        }
    }

    private fun isLikelyImageFollowUpQuery(text: String, ageMs: Long): Boolean {
        val lower = text.lowercase(java.util.Locale.ROOT)
        if (lower.isBlank()) return false
        val imageKeywords = listOf(
            "image", "photo", "pic", "picture", "screenshot", "ss", "describe", "explain",
            "what is this", "what's in", "whats in", "read this", "read it", "tell me about",
            "kya hai", "kya likha", "isme", "is me", "ye kya", "yeh kya", "batao", "bata",
            "dikha", "dikh", "detail", "color", "colour", "price", "number", "text", "naam",
            "इमेज", "फोटो", "तस्वीर", "इसमें", "क्या है", "क्या लिखा", "बताओ", "बता", "डिस्क्राइब", "ये क्या"
        )
        if (imageKeywords.any { lower.contains(it) }) return true
        // Within 90 seconds of uploading an image, treat short direct questions as follow-ups about it
        return ageMs <= 90_000L && lower.length <= 120
    }

    private fun sendStandaloneChatText(
        cleaned: String,
        attachments: List<com.venomai.free.data.chat.ChatAttachment> = emptyList(),
        showAttachmentInBubble: Boolean = attachments.isNotEmpty(),
        syncToLiveVoiceContext: Boolean = false
    ) {
        if (chatRequestJob?.isActive == true) {
            _uiState.update { it.copy(snackbarMessage = "Waiting for previous AI Chat reply...") }
            return
        }
        val nextUsed = storage.incrementDailyTurnsUsed()
        val hasImageAttachments = attachments.any { it.isImage && !it.base64Data.isNullOrBlank() }
        if (showAttachmentInBubble && hasImageAttachments) {
            lastActiveChatImages = attachments.filter { it.isImage && !it.base64Data.isNullOrBlank() }
            lastActiveChatImagesAtMs = System.currentTimeMillis()
        }
        _uiState.update {
            it.copy(
                dailyTurnsUsed = nextUsed,
                errorBanner = null,
                liveOutputPreview = when {
                    hasImageAttachments -> "Analyzing image..."
                    attachments.isNotEmpty() -> "Analyzing attachment..."
                    else -> "Thinking..."
                }
            )
        }
        // CRITICAL: Capture prior conversation history BEFORE appending the current user message
        // so Gemini REST API never receives two consecutive role="user" turns!
        val historySnapshot = conversationContext.toList()

        val bubbleAttachments = if (showAttachmentInBubble) attachments else emptyList()
        val attachmentRefs = bubbleAttachments.map { att ->
            TranscriptAttachmentRef(
                displayName = att.displayName,
                mimeType = att.mimeType,
                localFilePath = att.localFilePath,
                isImage = att.isImage,
                sizeBytes = att.sizeBytes
            )
        }
        // Only fall back to text badges if an attachment has no visual thumbnail file path
        val hasVisualThumbnails = attachmentRefs.any { it.isImage && !it.localFilePath.isNullOrBlank() }
        val displayMsg = if (bubbleAttachments.isNotEmpty() && !hasVisualThumbnails) {
            val badges = bubbleAttachments.joinToString(" • ") { att ->
                val icon = if (att.isImage) "🖼️" else "📎"
                "$icon ${att.displayName}"
            }
            if (cleaned.isNotBlank()) "$badges\n$cleaned" else badges
        } else {
            cleaned
        }
        appendTranscriptMessage(
            role = TranscriptRole.USER,
            text = displayMsg,
            attachments = attachmentRefs
        )
        if (cleaned.isNotBlank()) {
            latestUserMoodText = cleaned
            maybeAutoDetectMoodSilently(cleaned, isLiveSession = false)
            if (com.venomai.free.secret.HumanEmotionEngine.detectMinorContext(cleaned)) {
                sessionForcedFriendlyDueToMinor = true
            }
            if (_secretGfConfig.value.enabled) {
                val touched = _secretGfConfig.value.copy(lastChatAtMs = System.currentTimeMillis())
                secretGfStore.save(touched)
                _secretGfConfig.value = touched
            }
            com.venomai.free.rules.VenomRulesVoiceParser.extractVoiceRule(cleaned)?.let { chatRule ->
                if (!com.venomai.free.rules.VenomRulesVoiceParser.isBlockedBySafetyPolicy(chatRule)) {
                    val (updated, _) = venomRulesStore.upsertRule(chatRule, source = "voice")
                    _venomRules.value = updated
                    _venomRulesPendingRestart.value = true
                    showSnackbar("Venom Rule saved: $chatRule")
                }
            }
            if (com.venomai.free.media.MusicVoiceTriggerParser.isFavouriteSongCommand(cleaned)) {
                val mCfg = _musicYouTubeConfig.value
                if (mCfg.favouriteSong.isNotBlank()) {
                    com.venomai.free.media.MusicPlayerLauncher.playSong(appContext, mCfg.favouriteSong, mCfg.defaultMusicApp)
                }
            }
        }

        chatRequestJob = viewModelScope.launch {
            try {
                val res = aiBrain.processInput(
                    AIRequest(
                        rawInput = cleaned,
                        isVoiceTurn = false,
                        recentContext = historySnapshot,
                        settings = _uiState.value.settings
                    )
                )
                addLog(
                    "CHAT",
                    "Intent=${res.intent.type.name} (${String.format(java.util.Locale.US, "%.2f", res.intent.confidence)})"
                )
                val current = _uiState.value
                val systemPrompt = buildTextChatSystemPrompt(historySnapshot)
                val turnAgentTracker = AgentTurnCardTracker()
                val outcome = if (hasImageAttachments) {
                    val visionCfg = current.chatVisionConfig
                    addLog(
                        "CHAT_VISION",
                        "Routing image(s) to dedicated Vision AI: ${visionCfg.provider.displayName} (${visionCfg.effectiveModel()})"
                    )
                    val visionRes = chatVisionClient.analyzeImages(
                        config = visionCfg,
                        userText = cleaned,
                        attachments = attachments,
                        recentContext = historySnapshot,
                        systemInstruction = systemPrompt
                    )
                    com.venomai.free.data.chat.GeminiChatOutcome(
                        replyText = visionRes.replyText,
                        errorMessage = visionRes.errorMessage,
                        usedModelId = visionRes.modelUsed ?: visionCfg.effectiveModel()
                    )
                } else {
                    val txCfg = _transcriptChatModelConfig.value
                    chatClient.sendMessage(
                        apiKey = current.settings.apiKey,
                        systemInstruction = systemPrompt,
                        recentContext = historySnapshot,
                        userText = cleaned,
                        attachments = attachments,
                        chatModelId = txCfg.effectivePrimaryModel(),
                        fallbackModels = txCfg.effectiveFallbacks(),
                        systemInstructionProvider = { buildTextChatSystemPrompt(historySnapshot) },
                        onExecuteTools = { calls ->
                            executeUnifiedToolBatch(
                                calls = calls,
                                isLiveSession = false,
                                agentTracker = turnAgentTracker
                            )
                        }
                    )
                }
                val primaryTxModel = _transcriptChatModelConfig.value.effectivePrimaryModel()
                _uiState.update {
                    it.copy(
                        liveOutputPreview = "",
                        activeChatModelId = outcome.usedModelId ?: it.activeChatModelId,
                        isUsingFallbackChatModel = outcome.usedModelId != null &&
                            outcome.usedModelId != primaryTxModel
                    )
                }
                if (!outcome.replyText.isNullOrBlank()) {
                    val formatted = aiBrain.formatAndValidateAssistantText(outcome.replyText)
                        ?.takeIf { it.isNotBlank() }
                        ?: outcome.replyText.trim()
                    if (turnAgentTracker.hasProgress()) {
                        finalizeAgentCardMessage(
                            tracker = turnAgentTracker,
                            text = formatted,
                            failureMessage = null
                        )
                    } else {
                        appendTranscriptMessage(TranscriptRole.VENOM, formatted)
                    }
                    if (syncToLiveVoiceContext && isLiveSessionActive(_uiState.value.connectionState)) {
                        attachments.filter { it.isImage && !it.base64Data.isNullOrBlank() }.forEach { att ->
                            runCatching {
                                val bytes = android.util.Base64.decode(att.base64Data, android.util.Base64.DEFAULT)
                                if (bytes.isNotEmpty()) liveClient.sendVideoFrame(bytes, bypassCameraGate = true)
                            }
                        }
                        val names = attachments.joinToString(", ") { it.displayName }
                        liveClient.injectSilentContext(
                            "[Context update: The user just sent image/file attachment(s) ($names) in chat. " +
                                "User prompt: ${cleaned.ifBlank { "(image only)" }}. " +
                                "Verified visual analysis already shown to user: $formatted]"
                        )
                    }
                } else {
                    val errMsg = aiBrain.handleFailure(
                        outcome.errorMessage ?: "AI Chat request failed.",
                        current.settings.apiKey
                    )
                    addLog("CHAT", errMsg, isError = true)
                    if (turnAgentTracker.hasProgress()) {
                        finalizeAgentCardMessage(
                            tracker = turnAgentTracker,
                            text = if (attachments.isNotEmpty()) "Image analyze karne me error aaya: $errMsg" else "",
                            failureMessage = errMsg
                        )
                    } else {
                        appendTranscriptMessage(
                            TranscriptRole.VENOM,
                            if (attachments.isNotEmpty()) {
                                "Image analyze karne me error aaya: $errMsg"
                            } else {
                                "Reply error: $errMsg"
                            }
                        )
                    }
                    _uiState.update { it.copy(errorBanner = errMsg, liveOutputPreview = "") }
                }
            } catch (e: CancellationException) {
                var cancelledToPersist: List<TranscriptMessage>? = null
                _uiState.update { state ->
                    val updated = state.transcripts.map { msg ->
                        val prog = msg.agentProgress
                        if (!msg.isFinal && prog != null && prog.isRunning) {
                            msg.copy(
                                isFinal = true,
                                agentProgress = AgentProgressUtils.finalizeCard(
                                    state = prog,
                                    totalThoughtMs = (System.currentTimeMillis() - msg.timestampMs).coerceAtLeast(prog.totalThoughtMs),
                                    failureMessage = "Cancelled"
                                )
                            )
                        } else msg
                    }
                    if (updated != state.transcripts) {
                        cancelledToPersist = updated
                        state.copy(liveOutputPreview = "", transcripts = updated)
                    } else {
                        state.copy(liveOutputPreview = "")
                    }
                }
                cancelledToPersist?.let { list ->
                    viewModelScope.launch(kotlinx.coroutines.Dispatchers.IO + kotlinx.coroutines.NonCancellable) {
                        storage.saveTranscripts(list)
                    }
                }
                throw e
            } catch (e: Exception) {
                val errMsg = aiBrain.handleFailure(
                    e.localizedMessage ?: "AI Chat error.",
                    _uiState.value.settings.apiKey
                )
                addLog("CHAT", errMsg, isError = true)
                var erroredToPersist: List<TranscriptMessage>? = null
                _uiState.update { state ->
                    val updated = state.transcripts.map { msg ->
                        val prog = msg.agentProgress
                        if (!msg.isFinal && prog != null && prog.isRunning) {
                            msg.copy(
                                isFinal = true,
                                agentProgress = AgentProgressUtils.finalizeCard(
                                    state = prog,
                                    totalThoughtMs = (System.currentTimeMillis() - msg.timestampMs).coerceAtLeast(prog.totalThoughtMs),
                                    failureMessage = errMsg
                                )
                            )
                        } else msg
                    }
                    if (updated != state.transcripts) {
                        erroredToPersist = updated
                    }
                    state.copy(liveOutputPreview = "", errorBanner = errMsg, transcripts = updated)
                }
                erroredToPersist?.let { list ->
                    viewModelScope.launch(kotlinx.coroutines.Dispatchers.IO) {
                        storage.saveTranscripts(list)
                    }
                }
            }
        }
    }

    private fun buildTextChatSystemPrompt(historySnapshot: List<String>): String {
        val current = _uiState.value

        val allMemories = memoryStore.all()
        val digest = buildCrossSessionDigestIfEnabled()
        val prompt = aiBrain.assembleSystemPrompt(
            settings = current.settings,
            memories = allMemories,
            recentContext = historySnapshot,
            mode = PromptMode.TEXT_CHAT,
            userProfile = current.userProfile,
            customInstructions = current.customInstructions,
            girlfriendMode = current.girlfriendMode,
            licenseState = current.licenseState,
            supportLinks = current.rtdbState.snapshot.supportLinks,
            freePlanPolicy = current.rtdbState.snapshot.freePlanPolicy,
            adminDiagnosticContext = buildCombinedAiContext(current),
            plans = current.rtdbState.snapshot.plans,
            featureFlags = current.rtdbState.snapshot.featureFlags,
            appName = current.effectiveAppName(),
            developerName = current.effectiveDeveloperName(),
            verifiedEntitlement = entitlementManager.entitlement.value,
            pastSessionsDigest = digest
        )
        _promptTokenBudget.value = com.venomai.free.auth.PromptTokenBudgetSnapshot(
            systemPromptChars = prompt.length,
            estimatedTokens = (prompt.length / 4).coerceAtLeast(1),
            memoriesInjected = allMemories.size.coerceAtMost(com.venomai.free.auth.MasterAdminConfig.ADMIN_MAX_MEMORIES_IN_PROMPT),
            memoriesTotal = allMemories.size,
            activeContextTurns = historySnapshot.size,
            pastSessionsChars = digest.length,
            modelId = _adminLabConfig.value.customChatModelOverride.ifBlank { current.settings.modelId },
            modeLabel = "TEXT_CHAT",
            updatedAtMs = System.currentTimeMillis()
        )
        return prompt
    }

    private data class InFlightAgentStep(
        val stepId: String,
        val actionId: String,
        val startedAtMs: Long
    )

    private class AgentTurnCardTracker {
        val messageId: String = UUID.randomUUID().toString()
        val createdAtMs: Long = System.currentTimeMillis()
        private val lock = Any()
        private var currentState: AgentProgressCardState? = null
        private val pendingStepIds = ArrayDeque<Pair<String, String>>()
        private val inFlightByKey = mutableMapOf<String, InFlightAgentStep>()

        fun hasProgress(): Boolean = synchronized(lock) { currentState != null }

        fun snapshot(): AgentProgressCardState? = synchronized(lock) { currentState }

        fun registerBatch(calls: List<LiveFunctionCall>): AgentProgressCardState = synchronized(lock) {
            val newSteps = calls.map { call ->
                val stepId = UUID.randomUUID().toString()
                pendingStepIds.addLast(stepId to call.name)
                AgentChecklistStep(
                    id = stepId,
                    label = AgentProgressUtils.humanizeToolLabel(call.name),
                    status = AgentStepStatus.PENDING
                )
            }
            val existing = currentState
            val totalSteps = (existing?.steps?.size ?: 0) + newSteps.size
            val summary = "Executing $totalSteps real tool step${if (totalSteps == 1) "" else "s"}: " +
                ((existing?.steps ?: emptyList()) + newSteps).joinToString(", ") { it.label }
            val next = if (existing == null) {
                AgentProgressCardState(
                    messageId = messageId,
                    isRunning = true,
                    activeStatusLine = "Preparing ${calls.size} step${if (calls.size == 1) "" else "s"}...",
                    totalThoughtMs = (System.currentTimeMillis() - createdAtMs).coerceAtLeast(0L),
                    thoughtSummary = summary,
                    steps = newSteps
                )
            } else {
                existing.copy(
                    isRunning = true,
                    activeStatusLine = "Running next step...",
                    totalThoughtMs = (System.currentTimeMillis() - createdAtMs).coerceAtLeast(existing.totalThoughtMs),
                    thoughtSummary = summary,
                    steps = existing.steps + newSteps
                )
            }
            currentState = next
            next
        }

        fun markCallStarted(call: LiveFunctionCall): Pair<String, AgentProgressCardState> = synchronized(lock) {
            val key = UUID.randomUUID().toString()
            val matchIdx = pendingStepIds.indexOfFirst { it.second == call.name }
            val stepId = if (matchIdx >= 0) {
                pendingStepIds.removeAt(matchIdx).first
            } else {
                UUID.randomUUID().toString()
            }
            val actionId = "act_$key"
            val nowMs = System.currentTimeMillis()
            inFlightByKey[key] = InFlightAgentStep(stepId = stepId, actionId = actionId, startedAtMs = nowMs)

            val argsSummary = AgentProgressUtils.summarizeToolArgs(call.args)
            val action = AgentActionLog(
                id = actionId,
                kind = AgentProgressUtils.classifyToolAction(call.name),
                title = AgentProgressUtils.formatActionTitle(call.name, argsSummary),
                status = AgentStepStatus.ACTIVE
            )
            val base = currentState ?: AgentProgressCardState(
                messageId = messageId,
                isRunning = true,
                activeStatusLine = "Running ${call.name}...",
                totalThoughtMs = (nowMs - createdAtMs).coerceAtLeast(0L)
            )
            val next = AgentProgressUtils.startStep(
                state = base.copy(totalThoughtMs = (nowMs - createdAtMs).coerceAtLeast(base.totalThoughtMs)),
                stepId = stepId,
                action = action,
                statusLine = "Running ${call.name}..."
            )
            currentState = next
            key to next
        }

        fun markCallFinished(
            key: String,
            rawDetail: String,
            isError: Boolean
        ): AgentProgressCardState? = synchronized(lock) {
            val inflight = inFlightByKey.remove(key) ?: return@synchronized currentState
            val base = currentState ?: return@synchronized null
            val nowMs = System.currentTimeMillis()
            val next = AgentProgressUtils.finishStep(
                state = base,
                stepId = inflight.stepId,
                actionId = inflight.actionId,
                finalStatus = if (isError) AgentStepStatus.FAILED else AgentStepStatus.DONE,
                detail = rawDetail,
                elapsedMs = (nowMs - inflight.startedAtMs).coerceAtLeast(0L),
                totalThoughtMs = (nowMs - createdAtMs).coerceAtLeast(base.totalThoughtMs)
            )
            currentState = next
            next
        }

        fun finalize(failureMessage: String?): AgentProgressCardState? = synchronized(lock) {
            val base = currentState ?: return@synchronized null
            val nowMs = System.currentTimeMillis()
            val next = AgentProgressUtils.finalizeCard(
                state = base,
                totalThoughtMs = (nowMs - createdAtMs).coerceAtLeast(base.totalThoughtMs),
                failureMessage = failureMessage
            )
            currentState = next
            next
        }
    }

    private fun upsertAgentCardMessage(tracker: AgentTurnCardTracker, cardState: AgentProgressCardState) {
        _uiState.update { state ->
            val idx = state.transcripts.indexOfFirst { it.id == tracker.messageId }
            val updated = if (idx >= 0) {
                state.transcripts.toMutableList().apply {
                    this[idx] = this[idx].copy(agentProgress = cardState)
                }
            } else {
                state.transcripts + TranscriptMessage(
                    id = tracker.messageId,
                    role = TranscriptRole.VENOM,
                    text = "",
                    timestampMs = tracker.createdAtMs,
                    isFinal = false,
                    agentProgress = cardState
                )
            }
            state.copy(transcripts = updated)
        }
    }

    private fun finalizeAgentCardMessage(
        tracker: AgentTurnCardTracker,
        text: String,
        failureMessage: String?
    ) {
        val finalized = tracker.finalize(failureMessage) ?: return
        val cleanedText = text.trim()
        if (cleanedText.isNotEmpty()) {
            pushConversationContext("Assistant: $cleanedText")
        }
        var savedList: List<TranscriptMessage> = emptyList()
        _uiState.update { state ->
            val idx = state.transcripts.indexOfFirst { it.id == tracker.messageId }
            val updated = if (idx >= 0) {
                state.transcripts.toMutableList().apply {
                    this[idx] = this[idx].copy(
                        text = text,
                        isFinal = true,
                        agentProgress = finalized
                    )
                }
            } else {
                state.transcripts + TranscriptMessage(
                    id = tracker.messageId,
                    role = TranscriptRole.VENOM,
                    text = text,
                    timestampMs = tracker.createdAtMs,
                    isFinal = true,
                    agentProgress = finalized
                )
            }
            savedList = updated
            state.copy(transcripts = updated)
        }
        if (savedList.isNotEmpty()) {
            val activeSid = _activeChatSessionId.value
            viewModelScope.launch(kotlinx.coroutines.Dispatchers.IO) {
                storage.saveTranscripts(savedList)
            }
            _chatSessions.value = chatSessionStore.saveOrUpdateSession(
                sessionId = activeSid,
                messages = savedList
            )
            if (cleanedText.isNotEmpty()) {
                turnsSinceLastInsightExtraction++
                if (turnsSinceLastInsightExtraction >= 3) {
                    turnsSinceLastInsightExtraction = 0
                    triggerSessionInsightExtraction(activeSid, savedList, immediate = false)
                }
            }
        }
    }

    private suspend fun executeUnifiedToolBatch(
        calls: List<LiveFunctionCall>,
        isLiveSession: Boolean,
        agentTracker: AgentTurnCardTracker? = null
    ): List<OrchestratedToolRun> {
        val standardAndAppCalls = calls.filter { it.name != "control_girlfriend_mode" }
        val activeTracker = if (calls.isNotEmpty()) agentTracker ?: AgentTurnCardTracker() else null
        if (activeTracker != null) {
            val plannedState = activeTracker.registerBatch(calls)
            upsertAgentCardMessage(activeTracker, plannedState)
        }
        val modeCfg = _venomModeConfig.value
        val curEnt = _uiState.value.currentEntitlements()
        val effectiveMode = com.venomai.free.modes.VenomModePolicy.resolveEffectiveMode(
            requested = modeCfg.executionMode,
            planTier = curEnt.effectivePlan,
            isAdmin = _uiState.value.licenseState.isAdminLicense()
        )
        val trackAgentic = effectiveMode == com.venomai.free.modes.VenomExecutionMode.ADVANCED_AGENTIC &&
            modeCfg.showHomeStepPill && calls.isNotEmpty()
        if (trackAgentic) {
            _agenticProgress.value = com.venomai.free.modes.AgenticProgressState(
                active = true,
                goalTitle = "Agentic Execution (${calls.size} step${if (calls.size > 1) "s" else ""})",
                steps = calls.mapIndexed { idx, c ->
                    com.venomai.free.modes.AgenticStepItem(idx + 1, c.name.replace("_", " "), "running")
                }
            )
        }
        val legacyGfCalls = calls.filter { it.name == "control_girlfriend_mode" }
        val allRuns = mutableListOf<OrchestratedToolRun>()

        if (standardAndAppCalls.isNotEmpty()) {
            val state = _uiState.value
            val ent = PlanEntitlementEngine.resolve(
                state.licenseState,
                state.rtdbState.snapshot.freePlanPolicy,
                state.rtdbState.snapshot.featureFlags
            )
            refreshEntitlementsNow()
            val effectiveBlockedTools = if (entitlementManager.canUse(PaidFeature.ALL_DEVICE_TOOLS)) {
                emptySet()
            } else {
                ent.blockedTools
            }
            val runs = aiBrain.toolOrchestrator.executeBatch(
                calls = standardAndAppCalls,
                maxToolsOverride = ent.maxToolsPerTurn,
                blockedTools = effectiveBlockedTools,
                planLabel = ent.effectivePlan.name,
                lockMessageOverride = ent.freeLockMessage,
                onToolStarted = { call ->
                    val stepKey = if (activeTracker != null) {
                        val (key, cardState) = activeTracker.markCallStarted(call)
                        upsertAgentCardMessage(activeTracker, cardState)
                        key
                    } else {
                        val chipId = UUID.randomUUID().toString()
                        appendToolChip(chipId, call.name, "running...", ToolChipStatus.RUNNING)
                        chipId
                    }
                    addLog("TOOL", "Executing ${call.name}")
                    stepKey
                },
                onToolFinished = { stepKey, call, res ->
                    if (activeTracker != null) {
                        val rawDetail = res.responseText.ifBlank { res.chatNotice }
                        activeTracker.markCallFinished(stepKey, rawDetail, res.isError)?.let { updated ->
                            upsertAgentCardMessage(activeTracker, updated)
                        }
                    } else {
                        updateToolChip(
                            chipId = stepKey,
                            text = res.chatNotice,
                            status = if (res.isError) ToolChipStatus.ERROR else ToolChipStatus.SUCCESS
                        )
                    }
                    addLog("TOOL", "${call.name} -> ${res.chatNotice}", isError = res.isError)
                },
                customAppToolExecutor = { call ->
                    if (!entitlementManager.canUseTool(call.name)) {
                        navigateTo(AppScreen.PlansLicenseSection)
                        ToolExecutionResult(
                            responseText = ent.freeLockMessage.ifBlank {
                                "${call.name} requires an active PRO/MAX plan or a live-verified API key in Settings -> AI Configuration."
                            },
                            chatNotice = "Plan or verified key required",
                            isError = true
                        )
                    } else when {
                        call.name == "set_ui_design_tool" -> executeSetUiDesignTool(call)
                        com.venomai.free.overlay.data.OverlayAiToolHandler.handles(call.name) -> {
                            val isPaid = _uiState.value.currentEntitlements().effectivePlan != PlanTier.FREE
                            com.venomai.free.overlay.data.OverlayAiToolHandler.execute(
                                context = appContext,
                                toolName = call.name,
                                args = call.args,
                                isPaidPlan = isPaid,
                                onOpenUpgrade = { navigateTo(AppScreen.BuyPlanSection) }
                            )
                        }
                        phaseToolRegistry.handles(call.name) -> phaseToolRegistry.execute(
                            toolName = call.name,
                            args = call.args,
                            latestCameraJpegProvider = { if (_uiState.value.isLiveCameraEnabled) latestCameraFrameJpeg else null },
                            liveFrameSender = { bytes -> liveClient.sendVideoFrame(bytes, bypassCameraGate = true) }
                        )
                        else -> executeApprovedAppTool(call, isLiveSession)
                    }
                },
                toolPolicyGate = { toolName ->
                    val st = _uiState.value
                    com.venomai.free.data.tools.ToolPolicyManager.gateToolOrNull(
                        toolName = toolName,
                        effectiveTier = st.currentEntitlements().effectivePlan,
                        snapshot = st.rtdbState.snapshot,
                        isOwnerBypass = st.licenseState.isOwnerMasterBypass()
                    )
                }
            )
            runs.forEach { run ->
                if (run.call.name != "get_time") {
                    pushConversationContext("Tool(${run.call.name}): ${run.wireResponse}")
                }
            }
            allRuns.addAll(runs)
        }

        legacyGfCalls.forEach { call ->
            val stepKey = if (activeTracker != null) {
                val (key, cardState) = activeTracker.markCallStarted(call)
                upsertAgentCardMessage(activeTracker, cardState)
                key
            } else {
                val chipId = UUID.randomUUID().toString()
                appendToolChip(chipId, call.name, "updating...", ToolChipStatus.RUNNING)
                chipId
            }
            val gfPolicy = com.venomai.free.data.tools.ToolPolicyManager.checkToolAccess(
                toolName = call.name,
                effectiveTier = _uiState.value.currentEntitlements().effectivePlan,
                snapshot = _uiState.value.rtdbState.snapshot,
                isOwnerBypass = _uiState.value.licenseState.isOwnerMasterBypass()
            )
            if (!gfPolicy.allowed) {
                if (activeTracker != null) {
                    activeTracker.markCallFinished(stepKey, gfPolicy.reason, isError = true)?.let { updated ->
                        upsertAgentCardMessage(activeTracker, updated)
                    }
                } else {
                    updateToolChip(chipId = stepKey, text = gfPolicy.reason, status = ToolChipStatus.ERROR)
                }
                addLog("GIRLFRIEND_MODE", "${call.name} BLOCKED -> ${gfPolicy.reason}", isError = true)
                pushConversationContext("Tool(${call.name}): ${gfPolicy.reason}")
                allRuns.add(
                    OrchestratedToolRun(
                        call = call,
                        result = ToolExecutionResult(gfPolicy.reason, gfPolicy.reason, isError = true),
                        wireResponse = gfPolicy.reason
                    )
                )
                return@forEach
            }
            val (wireResp, notice, isErr, shouldReconnect) = handleGirlfriendModeVoiceCommand(call)
            if (activeTracker != null) {
                activeTracker.markCallFinished(stepKey, wireResp.ifBlank { notice }, isError = isErr)?.let { updated ->
                    upsertAgentCardMessage(activeTracker, updated)
                }
            } else {
                updateToolChip(
                    chipId = stepKey,
                    text = notice,
                    status = if (isErr) ToolChipStatus.ERROR else ToolChipStatus.SUCCESS
                )
            }
            addLog("GIRLFRIEND_MODE", "${call.name} -> $notice", isError = isErr)
            pushConversationContext("Tool(${call.name}): $wireResp")
            if (shouldReconnect && isLiveSession) {
                pendingLiveReconnectAfterTurnReason = "Girlfriend Mode updated"
            }
            allRuns.add(
                OrchestratedToolRun(
                    call = call,
                    result = ToolExecutionResult(wireResp, notice, isError = isErr),
                    wireResponse = wireResp
                )
            )
        }

        if (activeTracker != null && agentTracker == null) {
            finalizeAgentCardMessage(tracker = activeTracker, text = "", failureMessage = null)
        }

        if (trackAgentic) {
            _agenticProgress.value = com.venomai.free.modes.AgenticProgressState(
                active = true,
                goalTitle = "Agentic Complete (${allRuns.size} step${if (allRuns.size > 1) "s" else ""})",
                steps = allRuns.mapIndexed { idx, run ->
                    com.venomai.free.modes.AgenticStepItem(
                        index = idx + 1,
                        title = run.call.name.replace("_", " "),
                        status = if (run.result.isError) "failed" else "done"
                    )
                }
            )
            viewModelScope.launch {
                kotlinx.coroutines.delay(2500L)
                _agenticProgress.value = com.venomai.free.modes.AgenticProgressState(active = false)
            }
        }
        return allRuns
    }

    private suspend fun executeApprovedAppTool(
        call: LiveFunctionCall,
        isLiveSession: Boolean
    ): ToolExecutionResult {
        return when (call.name) {
            AppToolRegistry.TOOL_CHANGE_ORB -> executeChangeOrbTool(call)
            AppToolRegistry.TOOL_CHANGE_LANGUAGE -> executeChangeLanguageTool(call, isLiveSession)
            AppToolRegistry.TOOL_MANAGE_CUSTOM_INSTRUCTIONS -> executeManageCustomInstructionsTool(call, isLiveSession)
            AppToolRegistry.TOOL_SWITCH_LIVE_MODEL -> executeSwitchLiveModelTool(call, isLiveSession)
            AppToolRegistry.TOOL_MANAGE_APP_UPDATE -> executeManageAppUpdateTool(call)
            AppToolRegistry.TOOL_MANAGE_PERSONA_STUDIO -> executeManagePersonaStudioTool(call, isLiveSession)
            AppToolRegistry.TOOL_TOGGLE_GIRLFRIEND_MODE -> executeToggleGirlfriendModeTool(call, isLiveSession)
            AppToolRegistry.TOOL_MANAGE_GF_NAME -> executeManageGfNameTool(call, isLiveSession)
            "auto_update_app" -> executeAutoUpdateAppTool(call)
            "proactive_screen_companion" -> executeProactiveScreenCompanionTool(call, isLiveSession)
            "set_mood" -> executeSetMoodTool(call, isLiveSession)
            "get_mood" -> executeGetMoodTool()
            "telegram_automation_gateway" -> executeTelegramAutomationTool(call)
            "youtube_automation_gateway" -> executeYouTubeAutomationTool(call)
            "venom_keyboard_status" -> executeVenomKeyboardStatusTool()
            "venom_keyboard_read_current_input" -> executeVenomKeyboardReadCurrentInputTool()
            "venom_keyboard_live_type" -> executeVenomKeyboardLiveTypeTool(call)
            "venom_keyboard_translate_type" -> executeVenomKeyboardTranslateTypeTool(call)
            "venom_keyboard_ai_edit" -> executeVenomKeyboardAiEditTool(call)
            "venom_keyboard_undo" -> executeVenomKeyboardUndoTool()
            else -> ToolExecutionResult(
                responseText = "Unknown app tool: ${call.name}",
                chatNotice = "unknown tool",
                isError = true
            )
        }
    }

    private fun isKeyboardPaidUnlocked(): Boolean {
        val st = _uiState.value
        return st.licenseState.isOwnerMasterBypass() ||
            com.venomai.free.telegram.TelegramAutomationEngine.isPaidUnlocked(st.currentEntitlements())
    }

    private fun bindVenomKeyboardBridgeHooks() {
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

    private fun executeVenomKeyboardStatusTool(): ToolExecutionResult {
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

    private fun executeVenomKeyboardReadCurrentInputTool(): ToolExecutionResult {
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

    private fun executeVenomKeyboardLiveTypeTool(call: LiveFunctionCall): ToolExecutionResult {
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

    private suspend fun executeVenomKeyboardTranslateTypeTool(call: LiveFunctionCall): ToolExecutionResult {
        val text = call.args["text"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
        val targetLang = call.args["targetLanguage"]?.jsonPrimitive?.contentOrNull?.trim()
            ?.ifBlank {
                com.venomai.free.keyboard.VenomKeyboardRepository.settingsFlow.value
                    .translatorTargetLanguage.displayName
            } ?: "English"
        val suppliedPreview = call.args["meaningPreview"]?.jsonPrimitive?.contentOrNull
            ?.trim()?.takeIf { it.isNotEmpty() }
        val paid = isKeyboardPaidUnlocked()
        val gate = com.venomai.free.keyboard.VenomKeyboardBridge.canLiveType(isPaidPlan = paid)
        if (gate != com.venomai.free.keyboard.LiveTypeGateResult.ALLOWED) {
            val msg = com.venomai.free.keyboard.VenomKeyboardBridge.refusalMessage(gate)
            return ToolExecutionResult(responseText = msg, chatNotice = "keyboard blocked", isError = true)
        }
        val result = com.venomai.free.keyboard.VenomKeyboardAiEngine.translateWithPreview(
            context = appContext,
            text = text,
            targetLanguage = targetLang
        )
        if (!result.isSuccess) {
            val err = result.errorMessage ?: "Translation failed."
            return ToolExecutionResult(responseText = err, chatNotice = "translate failed", isError = true)
        }
        val finalPreview = suppliedPreview ?: result.meaningPreview
        val enqueueRes = com.venomai.free.keyboard.VenomKeyboardBridge.enqueueLiveType(
            text = result.translatedText.orEmpty(),
            isPaidPlan = paid,
            meaningPreview = finalPreview,
            autoSendAfter = false
        )
        return if (enqueueRes == com.venomai.free.keyboard.LiveTypeGateResult.ALLOWED) {
            ToolExecutionResult(
                responseText = "Translated to $targetLang and started live-typing. Meaning preview: ${finalPreview.orEmpty()}. Manual Send only.",
                chatNotice = "translated -> $targetLang"
            )
        } else {
            val msg = com.venomai.free.keyboard.VenomKeyboardBridge.refusalMessage(enqueueRes)
            ToolExecutionResult(responseText = msg, chatNotice = "keyboard blocked", isError = true)
        }
    }

    private suspend fun executeVenomKeyboardAiEditTool(call: LiveFunctionCall): ToolExecutionResult {
        val paid = isKeyboardPaidUnlocked()
        val gate = com.venomai.free.keyboard.VenomKeyboardBridge.canLiveType(isPaidPlan = paid)
        if (gate != com.venomai.free.keyboard.LiveTypeGateResult.ALLOWED) {
            val msg = com.venomai.free.keyboard.VenomKeyboardBridge.refusalMessage(gate)
            return ToolExecutionResult(responseText = msg, chatNotice = "keyboard blocked", isError = true)
        }
        val draft = com.venomai.free.keyboard.VenomKeyboardBridge.getCurrentDraftBeforeCursor(500)
        if (draft.isBlank()) {
            return ToolExecutionResult(
                responseText = "No draft text found before cursor to edit.",
                chatNotice = "no draft text",
                isError = true
            )
        }
        val mode = com.venomai.free.keyboard.KeyboardTransformMode.fromRaw(
            call.args["mode"]?.jsonPrimitive?.contentOrNull
        )
        val rawInstruction = call.args["instruction"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
        val finalInstruction = if (rawInstruction.isNotBlank()) rawInstruction else mode.instruction
        val result = com.venomai.free.keyboard.VenomKeyboardAiEngine.rewriteWithInstruction(
            context = appContext,
            text = draft,
            instruction = finalInstruction
        )
        if (!result.isSuccess) {
            val err = result.errorMessage ?: "AI edit failed."
            return ToolExecutionResult(responseText = err, chatNotice = "edit failed", isError = true)
        }
        val enqueueRes = com.venomai.free.keyboard.VenomKeyboardBridge.enqueueLiveType(
            text = result.correctedText.orEmpty(),
            isPaidPlan = paid,
            replacePreviousChars = draft.length,
            meaningPreview = result.summary,
            autoSendAfter = false
        )
        return if (enqueueRes == com.venomai.free.keyboard.LiveTypeGateResult.ALLOWED) {
            ToolExecutionResult(
                responseText = "Replaced ${draft.length} chars using Venom Keyboard AI editor (${result.summary.orEmpty()}). Manual Send required.",
                chatNotice = "keyboard AI edit"
            )
        } else {
            val msg = com.venomai.free.keyboard.VenomKeyboardBridge.refusalMessage(enqueueRes)
            ToolExecutionResult(responseText = msg, chatNotice = "keyboard blocked", isError = true)
        }
    }

    private fun executeVenomKeyboardUndoTool(): ToolExecutionResult {
        if (!isKeyboardPaidUnlocked()) {
            val msg = com.venomai.free.keyboard.VenomKeyboardBridge.refusalMessage(
                com.venomai.free.keyboard.LiveTypeGateResult.PLAN_REQUIRED
            )
            return ToolExecutionResult(responseText = msg, chatNotice = "PRO/MAX required", isError = true)
        }
        com.venomai.free.keyboard.VenomKeyboardBridge.undoLastAiEdit()
        return ToolExecutionResult(
            responseText = "Requested undo of last Venom Keyboard AI edit.",
            chatNotice = "keyboard undo"
        )
    }

    // PHASE 3: FULL-APP UI/UX DESIGN THEME SWITCHER
    private fun executeSetUiDesignTool(call: LiveFunctionCall): ToolExecutionResult {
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
    fun toggleLiveCamera() {
        val state = _uiState.value
        if (state.isLiveCameraEnabled) {
            closeLiveCamera()
            return
        }
        val ent = state.currentEntitlements()
        val usedToday = storage.loadDailyVisionSessionsUsed()
        if (ent.isDailyVisionExceeded(usedToday)) {
            _uiState.update {
                it.copy(
                    dailyVisionSessionsUsed = usedToday,
                    snackbarMessage = "Free daily Live Vision limit (${ent.dailyVisionSessionsLimit}/day) reached. Upgrade to PRO/MAX for unlimited vision."
                )
            }
            navigateTo(AppScreen.PlansLicenseSection)
            return
        }
        val nextCount = storage.incrementDailyVisionSessionsUsed()
        liveClient.isVideoStreamingAllowed = true
        _uiState.update {
            it.copy(
                isLiveCameraEnabled = true,
                dailyVisionSessionsUsed = nextCount,
                snackbarMessage = "Live Camera Vision ON (streams only while Camera is open)."
            )
        }
        addLog("VISION", "Live Camera Vision ON (session #$nextCount today)")
    }

    fun closeLiveCamera(silent: Boolean = false) {
        val wasOpen = _uiState.value.isLiveCameraEnabled
        liveClient.isVideoStreamingAllowed = false
        latestCameraFrameJpeg = null
        _uiState.update {
            it.copy(
                isLiveCameraEnabled = false,
                snackbarMessage = if (silent || !wasOpen) it.snackbarMessage else "Live Camera Vision OFF (camera released)."
            )
        }
        if (wasOpen && isLiveSessionActive(_uiState.value.connectionState)) {
            liveClient.sendTextMessage("[SYSTEM: Live Camera is now OFF. You can no longer see anything through the camera. Do not describe or pretend to see the user until Live Camera is opened again.]")
        }
        if (wasOpen) addLog("VISION", "Live Camera Vision OFF (hard gate closed)")
    }

    fun flipLiveCameraLens() {
        _uiState.update { it.copy(useFrontCamera = !it.useFrontCamera) }
    }

    fun onCameraFrameCaptured(jpegBytes: ByteArray) {
        val st = _uiState.value
        if (!st.isLiveCameraEnabled || !liveClient.isVideoStreamingAllowed) {
            latestCameraFrameJpeg = null
            return
        }
        latestCameraFrameJpeg = jpegBytes
        if (isLiveSessionActive(st.connectionState)) {
            liveClient.sendVideoFrame(jpegBytes)
        }
    }

    fun captureCameraFrameAndAsk() {
        val state = _uiState.value
        val frame = latestCameraFrameJpeg
        if (isLiveSessionActive(state.connectionState)) {
            if (frame != null) liveClient.sendVideoFrame(frame)
            liveClient.sendTextMessage("Look at what is right in front of my camera right now and tell me clearly what you see.")
            _uiState.update { it.copy(snackbarMessage = "Frame sent to Venom AI Live Vision.") }
        } else if (frame != null && state.settings.hasApiKey) {
            val b64 = android.util.Base64.encodeToString(frame, android.util.Base64.NO_WRAP)
            val att = com.venomai.free.data.chat.ChatAttachment(
                displayName = "camera_capture.jpg",
                mimeType = "image/jpeg",
                base64Data = b64,
                isImage = true,
                sizeBytes = frame.size.toLong()
            )
            sendStandaloneChatText("Look at this photo I just captured with the camera and describe clearly what you see.", listOf(att))
            _uiState.update { it.copy(snackbarMessage = "Captured frame sent to Venom AI.") }
        } else if (!state.settings.hasApiKey) {
            _uiState.update { it.copy(showApiKeyMissingDialog = true) }
        } else {
            _uiState.update { it.copy(snackbarMessage = "Camera warming up — tap Capture again in a moment.") }
        }
    }

    // TOOL 1: ORB CHANGE
    private fun executeChangeOrbTool(call: LiveFunctionCall): ToolExecutionResult {
        val action = call.args["action"]?.jsonPrimitive?.contentOrNull?.trim()?.lowercase().orEmpty()
        val rawStyle = call.args["style"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
        val state = _uiState.value
        val currentStyle = OrbStyle.fromId(state.settings.orbStyleId)
        val ent = state.currentEntitlements()

        if (action == "list") {
            val styles = OrbStyle.entries.joinToString(", ") { "${it.displayName} (${it.id})" }
            return ToolExecutionResult(
                responseText = "Current Orb: ${currentStyle.displayName}. Supported Orb styles: $styles",
                chatNotice = "${OrbStyle.entries.size} Orb styles"
            )
        }

        val targetStyle: OrbStyle = if (action == "restore_previous") {
            val prevId = storage.loadPreviousOrbStyleId()
                ?: return ToolExecutionResult(
                    responseText = "No previous Orb design saved yet. Current Orb is ${currentStyle.displayName}.",
                    chatNotice = "no previous Orb",
                    isError = true
                )
            OrbStyle.fromId(prevId)
        } else {
            AppToolRegistry.resolveOrbStyle(rawStyle)
                ?: return ToolExecutionResult(
                    responseText = "Unsupported Orb style '$rawStyle'. Supported styles are: ${
                        OrbStyle.entries.joinToString(", ") { it.displayName }
                    }.",
                    chatNotice = "unsupported Orb style",
                    isError = true
                )
        }

        if (!ent.isOrbAllowed(targetStyle.id)) {
            navigateTo(AppScreen.PlansLicenseSection)
            return ToolExecutionResult(
                responseText = "locked: Orb style '${targetStyle.displayName}' requires PRO or MAX plan (Current: ${ent.effectivePlan.label}). Opened Upgrade Plan screen.",
                chatNotice = "PRO Orb locked — Upgrade Plan opened",
                isError = true
            )
        }

        if (targetStyle == currentStyle) {
            return ToolExecutionResult(
                responseText = "Orb style is already set to ${targetStyle.displayName}.",
                chatNotice = "${targetStyle.displayName} active"
            )
        }

        val updated = state.settings.copy(orbStyleId = targetStyle.id)
        storage.saveSettings(updated)
        _uiState.update {
            it.copy(
                settings = updated,
                snackbarMessage = "ORB style set to ${targetStyle.displayName}."
            )
        }
        return ToolExecutionResult(
            responseText = "Orb style changed from ${currentStyle.displayName} to ${targetStyle.displayName} (${targetStyle.id}) and saved permanently.",
            chatNotice = "Orb -> ${targetStyle.displayName}"
        )
    }

    // TOOL 2: LANGUAGE CHANGE
    private fun executeChangeLanguageTool(call: LiveFunctionCall, isLiveSession: Boolean): ToolExecutionResult {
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
        val targetCode = catalogMatch?.bcp47Code ?: legacySelection!!.locale.code
        val targetLabel = catalogMatch?.name ?: legacySelection!!.displayLabel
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
    private fun executeManageCustomInstructionsTool(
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
    private fun executeSwitchLiveModelTool(
        call: LiveFunctionCall,
        isLiveSession: Boolean
    ): ToolExecutionResult {
        val action = call.args["action"]?.jsonPrimitive?.contentOrNull?.trim()?.lowercase().orEmpty()
        val rawModel = call.args["model"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
        val state = _uiState.value
        val ent = state.currentEntitlements()
        val currentModel = VenomPresets.modelById(state.settings.modelId)

        if (action == "list") {
            val available = VenomPresets.models.filter { ent.isModelAllowed(it.id) }
            val locked = VenomPresets.models.filterNot { ent.isModelAllowed(it.id) }
            val availText = available.joinToString(", ") { "${it.label} (${it.id})" }
            val lockedText = if (locked.isEmpty()) "" else " | Locked on ${ent.effectivePlan.label}: ${locked.joinToString(", ") { it.label }}"
            return ToolExecutionResult(
                responseText = "Current Gemini Live model: ${currentModel.label} (${currentModel.id}). Available models: $availText$lockedText. Standalone AI Chat model remains unchanged.",
                chatNotice = "${available.size} live models"
            )
        }

        if (action == "get_current") {
            return ToolExecutionResult(
                responseText = "Active Gemini Live model is ${currentModel.label} (${currentModel.id}). Default model is gemini-3.8-live.",
                chatNotice = currentModel.id
            )
        }

        val targetModel = if (action == "restore_previous") {
            val prevId = storage.loadPreviousModelId()
                ?: return ToolExecutionResult(
                    responseText = "No previous Gemini Live model saved. Current model is ${currentModel.label} (${currentModel.id}).",
                    chatNotice = "no previous model",
                    isError = true
                )
            VenomPresets.models.firstOrNull { it.id == prevId }
                ?: return ToolExecutionResult(
                    responseText = "Saved previous model '$prevId' is no longer compatible.",
                    chatNotice = "incompatible model",
                    isError = true
                )
        } else {
            AppToolRegistry.resolveLiveModel(rawModel)
                ?: return ToolExecutionResult(
                    responseText = "Unsupported Gemini Live model '$rawModel'. Available models: ${
                        VenomPresets.models.joinToString(", ") { "${it.label} (${it.id})" }
                    }.",
                    chatNotice = "unsupported model",
                    isError = true
                )
        }

        if (!ent.isModelAllowed(targetModel.id)) {
            return ToolExecutionResult(
                responseText = "Gemini Live model '${targetModel.label}' (${targetModel.id}) is locked on ${ent.effectivePlan.label} plan.",
                chatNotice = "model locked on ${ent.effectivePlan.label}",
                isError = true
            )
        }

        if (targetModel.id == currentModel.id) {
            return ToolExecutionResult(
                responseText = "Gemini Live model is already set to ${targetModel.label} (${targetModel.id}).",
                chatNotice = targetModel.id
            )
        }

        val updatedSettings = state.settings.copy(modelId = targetModel.id)
        storage.saveSettings(updatedSettings)
        _uiState.update {
            it.copy(
                settings = updatedSettings,
                snackbarMessage = "Switched Gemini Live model to ${targetModel.label}."
            )
        }
        if (isLiveSession) {
            pendingModelSwitchRollbackId = currentModel.id
            pendingLiveReconnectAfterTurnReason = "Live model switched to ${targetModel.id}"
        }
        return ToolExecutionResult(
            responseText = "Gemini Live model switched from ${currentModel.label} (${currentModel.id}) to ${targetModel.label} (${targetModel.id}). ${
                if (isLiveSession) "Reconnecting Live session to ${targetModel.id} after this reply (auto-restores ${currentModel.id} if handshake fails)." else "Next Live session will use ${targetModel.id}."
            } Chat AI provider configuration remains untouched.",
            chatNotice = "Model -> ${targetModel.id}"
        )
    }

    // TOOL 5: BACKGROUND APP UPDATE
    private suspend fun executeManageAppUpdateTool(call: LiveFunctionCall): ToolExecutionResult {
        val action = call.args["action"]?.jsonPrimitive?.contentOrNull?.trim()?.lowercase().orEmpty()
        val currentVersion = updateManager.currentCleanVersion()

        return when (action) {
            "check" -> {
                _uiState.update { it.copy(updateState = UpdateUiState.Checking) }
                val res = updateManager.checkLatestRelease()
                res.fold(
                    onSuccess = { release ->
                        if (release != null) {
                            _uiState.update {
                                it.copy(
                                    updateState = UpdateUiState.UpdateRequired(
                                        currentVersion = currentVersion,
                                        release = release,
                                        isBackgroundMode = true
                                    )
                                )
                            }
                            ToolExecutionResult(
                                responseText = "Update available: Venom AI v${release.versionName} (${GitHubUpdateManager.formatFileSize(release.apkSizeBytes)}). Current version is v$currentVersion. Ask to download in background when ready.",
                                chatNotice = "v${release.versionName} available"
                            )
                        } else {
                            _uiState.update {
                                it.copy(updateState = UpdateUiState.UpToDate(currentVersion))
                            }
                            ToolExecutionResult(
                                responseText = "Venom AI v$currentVersion is already up to date with the latest GitHub release.",
                                chatNotice = "up to date (v$currentVersion)"
                            )
                        }
                    },
                    onFailure = { err ->
                        val msg = err.localizedMessage ?: "Unable to reach GitHub Releases."
                        _uiState.update { it.copy(updateState = UpdateUiState.CheckError(msg)) }
                        ToolExecutionResult(
                            responseText = "Update check failed: $msg",
                            chatNotice = "check failed",
                            isError = true
                        )
                    }
                )
            }

            "download" -> {
                val existingState = _uiState.value.updateState
                if (existingState is UpdateUiState.UpdateRequired && existingState.isDownloading) {
                    return ToolExecutionResult(
                        responseText = "Background download is already running for v${existingState.release.versionName}: ${existingState.progressPercent}% (${GitHubUpdateManager.formatFileSize(existingState.downloadedBytes)} / ${GitHubUpdateManager.formatFileSize(existingState.totalBytes)}).",
                        chatNotice = "downloading ${existingState.progressPercent}%"
                    )
                }
                if (existingState is UpdateUiState.UpdateRequired && !existingState.downloadedApkPath.isNullOrBlank()) {
                    val file = File(existingState.downloadedApkPath)
                    if (file.exists()) {
                        return ToolExecutionResult(
                            responseText = "Venom AI v${existingState.release.versionName} APK is already downloaded and ready to install.",
                            chatNotice = "v${existingState.release.versionName} ready"
                        )
                    }
                }

                val targetRelease = if (existingState is UpdateUiState.UpdateRequired) {
                    existingState.release
                } else {
                    val checkRes = updateManager.checkLatestRelease()
                    if (checkRes.isFailure) {
                        val msg = checkRes.exceptionOrNull()?.localizedMessage ?: "Unable to check GitHub Releases."
                        _uiState.update { it.copy(updateState = UpdateUiState.CheckError(msg)) }
                        return ToolExecutionResult(
                            responseText = "Cannot start update download — GitHub check failed: $msg",
                            chatNotice = "update check failed",
                            isError = true
                        )
                    }
                    checkRes.getOrNull() ?: run {
                        _uiState.update { it.copy(updateState = UpdateUiState.UpToDate(currentVersion)) }
                        return ToolExecutionResult(
                            responseText = "Venom AI v$currentVersion is already the latest release — no download needed.",
                            chatNotice = "already up to date"
                        )
                    }
                }

                startBackgroundApkDownload(targetRelease, currentVersion)
                val notifPermOk = if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.TIRAMISU) {
                    androidx.core.content.ContextCompat.checkSelfPermission(
                        appContext,
                        android.Manifest.permission.POST_NOTIFICATIONS
                    ) == android.content.pm.PackageManager.PERMISSION_GRANTED
                } else {
                    true
                }
                val permNote = if (!notifPermOk) {
                    " Note: Notification permission is disabled, so progress is tracked inside Venom AI rather than the status bar."
                } else {
                    " Progress notification is visible in the notification bar."
                }
                ToolExecutionResult(
                    responseText = "Started background download for Venom AI v${targetRelease.versionName} (${GitHubUpdateManager.formatFileSize(targetRelease.apkSizeBytes)}).$permNote Ask for download progress anytime.",
                    chatNotice = "downloading v${targetRelease.versionName}"
                )
            }

            "status" -> {
                when (val st = _uiState.value.updateState) {
                    UpdateUiState.Idle -> ToolExecutionResult(
                        responseText = "No update check or download running right now. Current version is v$currentVersion.",
                        chatNotice = "idle (v$currentVersion)"
                    )
                    UpdateUiState.Checking -> ToolExecutionResult(
                        responseText = "Checking GitHub Releases for updates...",
                        chatNotice = "checking..."
                    )
                    is UpdateUiState.UpToDate -> ToolExecutionResult(
                        responseText = "Venom AI v${st.currentVersion} is up to date.",
                        chatNotice = "up to date"
                    )
                    is UpdateUiState.CheckError -> ToolExecutionResult(
                        responseText = "Last update check failed: ${st.message}",
                        chatNotice = "check error",
                        isError = true
                    )
                    is UpdateUiState.UpdateRequired -> when {
                        st.isDownloading -> ToolExecutionResult(
                            responseText = "Downloading Venom AI v${st.release.versionName}: ${st.progressPercent}% (${GitHubUpdateManager.formatFileSize(st.downloadedBytes)} / ${GitHubUpdateManager.formatFileSize(st.totalBytes)}, ${GitHubUpdateManager.formatSpeed(st.speedBytesPerSec)}).",
                            chatNotice = "${st.progressPercent}% downloaded"
                        )
                        !st.downloadedApkPath.isNullOrBlank() && File(st.downloadedApkPath).exists() -> ToolExecutionResult(
                            responseText = "Venom AI v${st.release.versionName} APK download is 100% complete (${GitHubUpdateManager.formatFileSize(st.downloadedBytes)}) and verified. Say 'install update' to open the Android installer.",
                            chatNotice = "100% ready to install"
                        )
                        !st.errorMessage.isNullOrBlank() -> ToolExecutionResult(
                            responseText = "Background update download failed for v${st.release.versionName}: ${st.errorMessage}",
                            chatNotice = "download failed",
                            isError = true
                        )
                        else -> ToolExecutionResult(
                            responseText = "Update v${st.release.versionName} is available and waiting to download.",
                            chatNotice = "v${st.release.versionName} pending"
                        )
                    }
                }
            }

            "install" -> {
                val st = _uiState.value.updateState as? UpdateUiState.UpdateRequired
                val apkPath = st?.downloadedApkPath
                if (st == null || apkPath.isNullOrBlank() || !File(apkPath).exists()) {
                    return ToolExecutionResult(
                        responseText = "No downloaded update APK is ready to install. Check and download the update first.",
                        chatNotice = "no APK downloaded",
                        isError = true
                    )
                }
                val apkFile = File(apkPath)
                val info = updateManager.inspectDownloadedApk(apkFile)
                if (info == null || (info.packageName.isNotBlank() && info.packageName != appContext.packageName)) {
                    apkFile.delete()
                    return ToolExecutionResult(
                        responseText = "Downloaded APK failed package compatibility verification (${info?.packageName ?: "corrupt archive"}) and was removed.",
                        chatNotice = "incompatible APK",
                        isError = true
                    )
                }
                if (!updateManager.canInstallPackages()) {
                    _uiState.update { it.copy(showInstallPermissionDialog = true) }
                    return ToolExecutionResult(
                        responseText = "Android 'Install unknown apps' permission is required before Venom AI can open the package installer. Prompted permission settings dialog — please allow it and tap/say install again.",
                        chatNotice = "install permission needed",
                        isError = true
                    )
                }
                val launched = withContext(Dispatchers.Main) {
                    updateManager.launchApkInstaller(apkFile)
                }
                if (launched) {
                    ToolExecutionResult(
                        responseText = "Opened Android system package installer for Venom AI v${st.release.versionName}. Please confirm installation on screen.",
                        chatNotice = "installer opened"
                    )
                } else {
                    ToolExecutionResult(
                        responseText = "Failed to launch Android package installer for v${st.release.versionName}.",
                        chatNotice = "installer launch failed",
                        isError = true
                    )
                }
            }

            else -> ToolExecutionResult(
                responseText = "Unsupported app update action '$action'.",
                chatNotice = "invalid update action",
                isError = true
            )
        }
    }

    private fun startBackgroundApkDownload(release: com.venomai.free.data.model.GitHubReleaseInfo, currentVersion: String) {
        backgroundUpdateJob?.cancel()
        backgroundUpdateJob = viewModelScope.launch {
            _uiState.update {
                it.copy(
                    updateState = UpdateUiState.UpdateRequired(
                        currentVersion = currentVersion,
                        release = release,
                        isDownloading = true,
                        progressPercent = 0,
                        downloadedBytes = 0L,
                        totalBytes = release.apkSizeBytes,
                        errorMessage = null,
                        isBackgroundMode = true
                    )
                )
            }
            val result = updateManager.downloadApk(release) { pct, downloaded, total, speed ->
                _uiState.update { state ->
                    val upd = state.updateState as? UpdateUiState.UpdateRequired ?: return@update state
                    state.copy(
                        updateState = upd.copy(
                            isDownloading = pct < 100,
                            progressPercent = pct,
                            downloadedBytes = downloaded,
                            totalBytes = total,
                            speedBytesPerSec = speed,
                            isBackgroundMode = true
                        )
                    )
                }
            }
            result.onSuccess { apkFile ->
                val info = updateManager.inspectDownloadedApk(apkFile)
                val packageMismatch = info == null || (info.packageName.isNotBlank() && info.packageName != appContext.packageName)
                if (packageMismatch) {
                    apkFile.delete()
                    val errMsg = "Downloaded APK failed package verification and was discarded."
                    addLog("UPDATE", errMsg, isError = true)
                    _uiState.update { state ->
                        val upd = state.updateState as? UpdateUiState.UpdateRequired ?: return@update state
                        state.copy(
                            updateState = upd.copy(
                                isDownloading = false,
                                downloadedApkPath = null,
                                errorMessage = errMsg,
                                isBackgroundMode = true
                            ),
                            snackbarMessage = errMsg
                        )
                    }
                    return@onSuccess
                }
                val isNewer = GitHubUpdateManager.isNewerVersion(info!!.versionName, currentVersion) ||
                    info.versionCode > BuildConfig.VERSION_CODE.toLong()
                if (!isNewer) {
                    apkFile.delete()
                    _uiState.update {
                        it.copy(
                            updateState = UpdateUiState.UpToDate(currentVersion),
                            snackbarMessage = "Already on latest v$currentVersion."
                        )
                    }
                    return@onSuccess
                }
                val actualBytes = apkFile.length()
                addLog("UPDATE", "Background download verified: ${apkFile.name} ($actualBytes bytes)")
                _uiState.update { state ->
                    val upd = state.updateState as? UpdateUiState.UpdateRequired ?: return@update state
                    state.copy(
                        updateState = upd.copy(
                            isDownloading = false,
                            progressPercent = 100,
                            downloadedBytes = actualBytes,
                            totalBytes = actualBytes.takeIf { it > 0L } ?: upd.totalBytes,
                            downloadedApkPath = apkFile.absolutePath,
                            errorMessage = null,
                            isBackgroundMode = true
                        ),
                        snackbarMessage = "Update v${release.versionName} downloaded! Ask Venom to install or check Updates."
                    )
                }
            }.onFailure { err ->
                val errMsg = err.localizedMessage ?: "Background APK download failed."
                addLog("UPDATE", errMsg, isError = true)
                _uiState.update { state ->
                    val upd = state.updateState as? UpdateUiState.UpdateRequired ?: return@update state
                    state.copy(
                        updateState = upd.copy(
                            isDownloading = false,
                            errorMessage = errMsg,
                            isBackgroundMode = true
                        ),
                        snackbarMessage = errMsg
                    )
                }
            }
        }
    }

    // TOOL 6: PERSONA STUDIO SWITCH
    private suspend fun executeManagePersonaStudioTool(
        call: LiveFunctionCall,
        isLiveSession: Boolean
    ): ToolExecutionResult {
        val rawAction = call.args["action"]?.jsonPrimitive?.contentOrNull?.trim()?.lowercase().orEmpty()
        val rawPersona = call.args["persona"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
        val state = _uiState.value
        val previousPersonaAliases = setOf("previous", "prev", "last", "pichla", "pichli", "restore", "back")
        val action = when {
            rawAction == "restore" -> "restore_previous"
            rawAction == "set" && rawPersona.lowercase() in previousPersonaAliases -> "restore_previous"
            else -> rawAction
        }

        val currentPreset = VenomPresets.personaPresets.firstOrNull {
            it.prompt.trim() == state.settings.systemInstruction.trim()
        }
        val currentLabel = currentPreset?.name ?: "Custom (${state.settings.voicePersonality})"
        val gfOverrideNote = if (state.girlfriendMode.enabled) {
            " Note: Girlfriend Mode (${state.girlfriendMode.companionName}) is currently ON and temporarily overrides Persona Studio tone until Girlfriend Mode is turned OFF."
        } else {
            ""
        }

        fun applyPersonaSelection(rawInput: String): ToolExecutionResult {
            val resolved = AppToolRegistry.resolvePersona(rawInput)
                ?: return ToolExecutionResult(
                    responseText = "Unsupported persona '$rawInput'. Supported personas: ${
                        VenomPresets.personaPresets.joinToString(", ") { it.name }
                    } (or speaking styles: ${VenomPresets.voicePersonalities.joinToString(", ") { it.label }}).",
                    chatNotice = "unsupported persona",
                    isError = true
                )

            val updated = when {
                resolved.personaPreset != null -> state.settings.copy(systemInstruction = resolved.personaPreset.prompt)
                resolved.voicePersonality != null -> state.settings.copy(voicePersonality = resolved.voicePersonality.id)
                else -> state.settings
            }
            storage.saveSettings(updated)
            _uiState.update {
                it.copy(
                    settings = updated,
                    snackbarMessage = "Applied ${resolved.label} persona."
                )
            }
            if (isLiveSession && !state.girlfriendMode.enabled) {
                pendingLiveReconnectAfterTurnReason = "Persona switched to ${resolved.label}"
            }
            return ToolExecutionResult(
                responseText = "Switched Persona Studio to '${resolved.label}' and persisted it. Active AI responses now use ${resolved.label}.$gfOverrideNote",
                chatNotice = "Persona -> ${resolved.label}"
            )
        }

        return when (action) {
            "open" -> {
                val applyResult = if (rawPersona.isNotBlank()) applyPersonaSelection(rawPersona) else null
                if (applyResult != null && applyResult.isError) {
                    return applyResult
                }
                withContext(Dispatchers.Main) {
                    navigateTo(AppScreen.PersonaSection)
                }
                if (applyResult != null) {
                    ToolExecutionResult(
                        responseText = "Opened Persona Studio screen. ${applyResult.responseText}",
                        chatNotice = applyResult.chatNotice
                    )
                } else {
                    ToolExecutionResult(
                        responseText = "Opened Persona Studio screen. Current active persona: $currentLabel.$gfOverrideNote",
                        chatNotice = "opened Persona Studio"
                    )
                }
            }
            "list" -> {
                val presets = VenomPresets.personaPresets.joinToString(", ") { "${it.name} (${it.summary})" }
                val styles = VenomPresets.voicePersonalities.joinToString(", ") { it.label }
                ToolExecutionResult(
                    responseText = "Current persona: $currentLabel. Supported Persona Studio presets: $presets. Speaking styles: $styles.$gfOverrideNote",
                    chatNotice = "${VenomPresets.personaPresets.size} persona presets"
                )
            }
            "get_current" -> {
                ToolExecutionResult(
                    responseText = "Current active Persona Studio preset is $currentLabel (speaking tone: ${state.settings.voicePersonality}).$gfOverrideNote",
                    chatNotice = currentLabel
                )
            }
            "restore_previous" -> {
                val prevPrompt = storage.loadPreviousPersonaPrompt()
                val prevStyle = storage.loadPreviousVoicePersonality()
                val hasPromptChange = prevPrompt != null && prevPrompt.trim() != state.settings.systemInstruction.trim()
                val hasStyleChange = prevStyle != null && prevStyle != state.settings.voicePersonality
                if (!hasPromptChange && !hasStyleChange) {
                    return ToolExecutionResult(
                        responseText = "No previous persona is saved yet. Current persona is $currentLabel.",
                        chatNotice = "no previous persona",
                        isError = true
                    )
                }
                val updated = state.settings.copy(
                    systemInstruction = if (hasPromptChange) prevPrompt!! else state.settings.systemInstruction,
                    voicePersonality = if (!hasPromptChange && hasStyleChange) prevStyle!! else state.settings.voicePersonality
                )
                storage.saveSettings(updated)
                val restoredPreset = VenomPresets.personaPresets.firstOrNull {
                    it.prompt.trim() == updated.systemInstruction.trim()
                }
                val restoredName = restoredPreset?.name ?: updated.voicePersonality
                _uiState.update {
                    it.copy(
                        settings = updated,
                        snackbarMessage = "Restored previous persona: $restoredName."
                    )
                }
                if (isLiveSession && !state.girlfriendMode.enabled) {
                    pendingLiveReconnectAfterTurnReason = "Persona restored to $restoredName"
                }
                ToolExecutionResult(
                    responseText = "Restored previous persona ($restoredName) and persisted settings.$gfOverrideNote",
                    chatNotice = "Persona -> $restoredName"
                )
            }
            "set" -> applyPersonaSelection(rawPersona)
            else -> ToolExecutionResult(
                responseText = "Unsupported Persona Studio action '$action'.",
                chatNotice = "invalid persona action",
                isError = true
            )
        }
    }

    // TOOL 7: GIRLFRIEND MODE ON/OFF
    private fun executeToggleGirlfriendModeTool(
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
    private fun executeManageGfNameTool(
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

    private fun commitPendingUserTurnIfNeeded() {
        val text = synchronized(transcriptLock) {
            val t = pendingUserTranscript.toString().trim()
            if (t.isNotEmpty()) pendingUserTranscript.clear()
            t
        }
        if (text.isNotEmpty()) {
            val added = appendTranscriptMessage(TranscriptRole.USER, text)
            if (!added) {
                _uiState.update { it.copy(liveInputPreview = "") }
                return
            }
            val nextUsed = storage.incrementDailyTurnsUsed()
            _uiState.update { it.copy(dailyTurnsUsed = nextUsed) }
            viewModelScope.launch {
                val res = aiBrain.processInput(
                    AIRequest(
                        rawInput = text,
                        isVoiceTurn = true,
                        recentContext = conversationContext.toList(),
                        settings = _uiState.value.settings
                    )
                )
                addLog(
                    "BRAIN",
                    "Intent=${res.intent.type.name} (${String.format(java.util.Locale.US, "%.2f", res.intent.confidence)}) depth=${res.blueprint.depth.name} lang=${res.blueprint.preferredLanguage.name} subtasks=${res.reasoningAnalysis.subtasks.size}"
                )
            }
            _uiState.update { it.copy(liveInputPreview = "") }
        }
    }

    private fun commitPendingModelTurnIfNeeded() {
        val text = synchronized(transcriptLock) {
            val t = pendingModelTranscript.toString().trim()
            if (t.isNotEmpty()) pendingModelTranscript.clear()
            t
        }
        if (text.isNotEmpty()) {
            aiBrain.formatAndValidateAssistantText(text)?.let { appendTranscriptMessage(TranscriptRole.VENOM, it) }
            _uiState.update { it.copy(liveOutputPreview = "") }
        }
    }

    private fun pushConversationContext(line: String) {
        val cleaned = line.trim().take(600)
        if (cleaned.isEmpty()) return
        if (conversationContext.size >= MAX_CONTEXT_MESSAGES) {
            conversationContext.removeFirst()
        }
        conversationContext.addLast(cleaned)
    }

    private fun seedConversationContextFromTranscripts(messages: List<TranscriptMessage>) {
        conversationContext.clear()
        messages.takeLast(MAX_CONTEXT_MESSAGES).forEach { m ->
            when (m.role) {
                TranscriptRole.USER -> if (m.text.isNotBlank()) pushConversationContext("User: ${m.text.trim()}")
                TranscriptRole.VENOM -> if (m.text.isNotBlank()) pushConversationContext("Assistant: ${m.text.trim()}")
                else -> Unit
            }
        }
    }

    private fun buildCrossSessionDigestIfEnabled(): String {
        if (!_uiState.value.settings.crossSessionRecallEnabled) return ""
        return chatSessionStore.buildCrossSessionDigest(
            activeSessionId = _activeChatSessionId.value,
            maxSessions = 18,
            maxChars = 4500
        )
    }

    private fun triggerSessionInsightExtraction(
        sessionId: String,
        messages: List<TranscriptMessage>,
        immediate: Boolean
    ) {
        val settings = _uiState.value.settings
        val apiKey = settings.apiKey.trim()
        if (apiKey.isEmpty()) return
        val shouldExtractMemories = settings.autoMemoryEnabled && !settings.memoryPaused
        val shouldExtractSummary = settings.crossSessionRecallEnabled
        if (!shouldExtractMemories && !shouldExtractSummary) return
        if (messages.count { (it.role == TranscriptRole.USER || it.role == TranscriptRole.VENOM) && it.text.isNotBlank() } < 2) return

        val snapshotMessages = messages.toList()
        if (immediate) {
            turnsSinceLastInsightExtraction = 0
            viewModelScope.launch(Dispatchers.IO) {
                runSessionInsightExtraction(sessionId, snapshotMessages, apiKey, shouldExtractMemories, shouldExtractSummary)
            }
        } else {
            sessionInsightJob?.cancel()
            sessionInsightJob = viewModelScope.launch(Dispatchers.IO) {
                delay(4500L)
                runSessionInsightExtraction(sessionId, snapshotMessages, apiKey, shouldExtractMemories, shouldExtractSummary)
            }
        }
    }

    private suspend fun runSessionInsightExtraction(
        sessionId: String,
        messages: List<TranscriptMessage>,
        apiKey: String,
        extractMemories: Boolean,
        extractSummary: Boolean
    ) {
        val existing = memoryStore.all()
        val result = sessionMemoryExtractor.extractInsights(
            apiKey = apiKey,
            messages = messages,
            existingMemories = existing,
            extractMemories = extractMemories,
            extractSummary = extractSummary
        ) ?: return

        if (extractSummary && result.sessionSummary.isNotBlank()) {
            val updatedSessions = chatSessionStore.updateSessionSummary(sessionId, result.sessionSummary)
            _chatSessions.value = updatedSessions
        }

        if (extractMemories && result.memories.isNotEmpty() && !_uiState.value.settings.memoryPaused) {
            var addedCount = 0
            result.memories.forEach { item ->
                val activeMemCap = if (_uiState.value.licenseState.isAdminLicense()) MemoryStore.MAX_MEMORIES_ADMIN else MemoryStore.MAX_MEMORIES
                val outcome = memoryStore.add(
                    text = item.fact,
                    category = item.category,
                    isManual = false,
                    maxLimit = activeMemCap
                )
                if (outcome.entry != null && !outcome.wasDuplicateUpdated && !outcome.blockedManualOverwrite) {
                    addedCount++
                }
            }
            if (addedCount > 0) {
                reloadMemories()
                addLog("AUTO_MEMORY", "Auto-learned $addedCount new memory insight(s) from session")
                if (liveClient.isConnected()) {
                    val learnedSummary = result.memories.joinToString("; ") { "[${it.category}] ${it.fact}" }
                    liveClient.injectSilentContext("[NEWLY LEARNED USER MEMORIES]: $learnedSummary")
                }
            }
        }
    }

    private fun appendTranscriptMessage(
        role: TranscriptRole,
        text: String,
        attachments: List<TranscriptAttachmentRef> = emptyList()
    ): Boolean {
        val cleaned = text.trim()
        if (cleaned.isEmpty() && attachments.isEmpty()) return false
        val now = System.currentTimeMillis()
        val dedupKey = if (attachments.isEmpty()) cleaned else "${cleaned}|att:${attachments.joinToString(",") { it.localFilePath ?: it.displayName }}"
        val isDuplicate = synchronized(transcriptLock) {
            when (role) {
                TranscriptRole.USER -> {
                    if (dedupKey.equals(lastCommittedUserText, ignoreCase = true) && now - lastCommittedUserAtMs < 5000L) {
                        true
                    } else {
                        lastCommittedUserText = dedupKey
                        lastCommittedUserAtMs = now
                        false
                    }
                }
                TranscriptRole.VENOM -> {
                    if (dedupKey.equals(lastCommittedModelText, ignoreCase = true) && now - lastCommittedModelAtMs < 5000L) {
                        true
                    } else {
                        lastCommittedModelText = dedupKey
                        lastCommittedModelAtMs = now
                        false
                    }
                }
                else -> false
            }
        }
        if (isDuplicate) return false

        val contextSummary = when {
            cleaned.isNotEmpty() && attachments.isNotEmpty() ->
                "[Attached: ${attachments.joinToString(", ") { it.displayName }}] $cleaned"
            attachments.isNotEmpty() ->
                "[Attached: ${attachments.joinToString(", ") { it.displayName }}]"
            else -> cleaned
        }
        if (role == TranscriptRole.USER) {
            pushConversationContext("User: $contextSummary")
        } else if (role == TranscriptRole.VENOM) {
            pushConversationContext("Assistant: $contextSummary")
        }
        val msg = TranscriptMessage(
            id = UUID.randomUUID().toString(),
            role = role,
            text = text,
            timestampMs = System.currentTimeMillis(),
            isFinal = true,
            attachments = attachments
        )
        var savedList: List<TranscriptMessage> = emptyList()
        _uiState.update { state ->
            val updated = state.transcripts + msg
            savedList = updated
            storage.saveTranscripts(updated)
            state.copy(transcripts = updated)
        }
        if (savedList.isNotEmpty()) {
            val activeSid = _activeChatSessionId.value
            _chatSessions.value = chatSessionStore.saveOrUpdateSession(
                sessionId = activeSid,
                messages = savedList
            )
            if (role == TranscriptRole.VENOM) {
                turnsSinceLastInsightExtraction++
                if (turnsSinceLastInsightExtraction >= 3) {
                    turnsSinceLastInsightExtraction = 0
                    triggerSessionInsightExtraction(activeSid, savedList, immediate = false)
                }
            }
        }
        return true
    }

    private fun appendToolChip(id: String, toolName: String, text: String, status: ToolChipStatus) {
        val chip = TranscriptMessage(
            id = id,
            role = TranscriptRole.TOOL,
            text = text,
            timestampMs = System.currentTimeMillis(),
            isFinal = true,
            toolName = toolName,
            toolStatus = status
        )
        var snapshotToPersist: List<TranscriptMessage>? = null
        _uiState.update { state ->
            val updated = state.transcripts + chip
            snapshotToPersist = updated
            state.copy(transcripts = updated)
        }
        snapshotToPersist?.let { list ->
            viewModelScope.launch(kotlinx.coroutines.Dispatchers.IO) {
                storage.saveTranscripts(list)
            }
        }
    }

    private fun updateToolChip(chipId: String, text: String, status: ToolChipStatus) {
        var snapshotToPersist: List<TranscriptMessage>? = null
        _uiState.update { state ->
            val updated = state.transcripts.map { msg ->
                if (msg.id == chipId) msg.copy(text = text, toolStatus = status) else msg
            }
            snapshotToPersist = updated
            state.copy(transcripts = updated)
        }
        snapshotToPersist?.let { list ->
            viewModelScope.launch(kotlinx.coroutines.Dispatchers.IO) {
                storage.saveTranscripts(list)
            }
        }
    }

    fun saveChatVisionConfig(config: com.venomai.free.data.chat.ChatVisionConfig) {
        storage.saveChatVisionConfig(config)
        val reloaded = storage.loadChatVisionConfig()
        _uiState.update {
            it.copy(
                chatVisionConfig = reloaded,
                chatVisionTestStatus = null,
                snackbarMessage = "Chat Image Vision AI saved (${reloaded.provider.displayName} • ${reloaded.effectiveModel()})."
            )
        }
        addLog("VISION", "Updated Chat Vision AI -> ${reloaded.provider.displayName} (${reloaded.effectiveModel()})")
    }

    fun testChatVisionConnection(config: com.venomai.free.data.chat.ChatVisionConfig) {
        val sanitized = config.copy(
            apiKey = com.venomai.free.data.chat.ChatVisionClient.sanitizeApiKey(config.apiKey)
        )
        _uiState.update { it.copy(isChatVisionTesting = true, chatVisionTestStatus = "Testing ${sanitized.provider.displayName}...") }
        viewModelScope.launch {
            val outcome = chatVisionClient.testConnection(sanitized)
            if (!outcome.replyText.isNullOrBlank()) {
                storage.saveChatVisionConfig(sanitized)
                val reloaded = storage.loadChatVisionConfig()
                _uiState.update {
                    it.copy(
                        chatVisionConfig = reloaded,
                        isChatVisionTesting = false,
                        chatVisionTestStatus = "OK: ${reloaded.provider.displayName} (${reloaded.effectiveModel()}) connected & saved!"
                    )
                }
            } else {
                _uiState.update {
                    it.copy(
                        isChatVisionTesting = false,
                        chatVisionTestStatus = "FAILED: ${outcome.errorMessage ?: "Connection test failed."}"
                    )
                }
            }
        }
    }

    fun saveApiKey(rawKey: String) {
        val cleaned = rawKey.trim()
        if (cleaned.startsWith("VNM-", ignoreCase = true)) {
            _uiState.update {
                it.copy(
                    apiKeyVerificationMessage = "Yeh Venom License Key hai! Ise Plans & License screen mein daalein — yahan Gemini API Key (AIza...) daalein.",
                    snackbarMessage = "Venom License Key ko Plans & License screen mein activate karein."
                )
            }
            return
        }
        val updated = _uiState.value.settings.copy(apiKey = cleaned)
        storage.saveApiKey(cleaned)
        addLog("VAULT", if (cleaned.isNotEmpty()) "Gemini API key updated (masked)" else "Gemini API key cleared")
        _uiState.update {
            it.copy(
                settings = updated,
                errorBanner = null,
                isApiKeyLiveVerified = false,
                apiKeyVerificationMessage = if (cleaned.isNotEmpty()) {
                    "Key saved securely. Tap 'Test & Verify Connection' to validate it live."
                } else null,
                snackbarMessage = if (cleaned.isNotEmpty()) "Gemini API key saved. Tap Test & Verify to activate." else "Gemini API key cleared."
            )
        }
        refreshEntitlementsNow()
        syncCurrentAuthUserToRtdb()
    }

    fun testAndVerifyGeminiApiKey(rawKeyOverride: String? = null) {
        val candidate = (rawKeyOverride ?: _uiState.value.settings.apiKey).trim()
        if (candidate != _uiState.value.settings.apiKey) {
            storage.saveApiKey(candidate)
            _uiState.update { it.copy(settings = it.settings.copy(apiKey = candidate)) }
        }
        val modelId = _uiState.value.settings.modelId
        _uiState.update {
            it.copy(
                isTestingApiKey = true,
                apiKeyVerificationMessage = "Testing live connection..."
            )
        }
        viewModelScope.launch {
            val result = apiKeyVerificationService.verifyLive(
                providerId = "GEMINI",
                rawKey = candidate,
                baseUrl = "https://generativelanguage.googleapis.com/v1beta",
                modelId = modelId
            )
            when (result) {
                is ApiKeyVerificationResult.Valid -> {
                    storage.saveApiKeyVerificationRecord(result.record)
                    refreshEntitlementsNow()
                    addLog("VAULT", "Gemini API key live verification succeeded (masked)")
                    _uiState.update {
                        it.copy(
                            isTestingApiKey = false,
                            isApiKeyLiveVerified = true,
                            apiKeyVerificationMessage = result.message,
                            snackbarMessage = "API key verified live!"
                        )
                    }
                }
                is ApiKeyVerificationResult.Invalid -> {
                    storage.clearApiKeyVerificationRecord(result.reason)
                    if (result.httpCode == 401 || result.httpCode == 403) {
                        entitlementManager.onAuthFailure("GEMINI", result.httpCode, result.reason)
                    } else {
                        refreshEntitlementsNow()
                    }
                    addLog("VAULT", "Gemini API key live verification failed: ${result.reason}", isError = true)
                    _uiState.update {
                        it.copy(
                            isTestingApiKey = false,
                            isApiKeyLiveVerified = false,
                            apiKeyVerificationMessage = result.reason,
                            snackbarMessage = result.reason
                        )
                    }
                }
            }
        }
    }


    fun previewVoice(voiceId: String, girlfriendPreview: Boolean = false) {
        val ent = PlanEntitlementEngine.resolve(_uiState.value.licenseState, _uiState.value.rtdbState.snapshot.freePlanPolicy)
        if (!girlfriendPreview && !ent.isVoiceAllowed(voiceId)) {
            _uiState.update {
                it.copy(snackbarMessage = "Voice '$voiceId' requires PRO or MAX plan (Current: ${ent.effectivePlan.label}).")
            }
            return
        }
        if (girlfriendPreview && !ent.girlfriendModeAllowed) {
            _uiState.update {
                it.copy(snackbarMessage = "Girlfriend Mode voices require the MAX plan.")
            }
            return
        }
        val validation = VoiceCatalog.validateVoice(voiceId)
        val profile = validation.getOrElse { err ->
            val msg = err.message ?: "Unsupported Gemini Live voice."
            addLog("VOICE", msg, isError = true)
            _uiState.update { it.copy(snackbarMessage = msg) }
            return
        }
        val current = _uiState.value
        if (!current.settings.hasApiKey) {
            _uiState.update {
                it.copy(snackbarMessage = "Add your Gemini API key in Settings to hear live voice previews.")
            }
            return
        }

        // If tapping the currently previewing voice, stop preview cleanly
        if (current.previewingVoiceId.equals(profile.id, ignoreCase = true)) {
            pendingVoicePreviewPrompt = null
            stopLiveSession()
            _uiState.update { it.copy(previewingVoiceId = null, snackbarMessage = "Voice preview stopped.") }
            return
        }

        userRequestedStop = false
        liveDisableGoogleSearchForSession = false
        liveCompatSetupMode = false
        liveFallbackModelOverride = null
        triedLiveFallbackModels.clear()
        _uiState.update {
            it.copy(
                activeLiveModelId = it.settings.modelId,
                isUsingFallbackLiveModel = false
            )
        }
        lastLiveTextExchangeAtMs = 0L
        lastConfirmedInputTranscriptAtMs = 0L
        lastLocalSpeechConfirmedAtMs = 0L
        recentPeakSpeechConfidence = 0f
        retryAttempts = 0
        retryJob?.cancel()
        stopAudioAndService()
        liveClient.disconnect()

        val previewSettings = current.settings.copy(voiceName = profile.id)
        pendingVoicePreviewPrompt = if (girlfriendPreview) {
            val gf = _uiState.value.girlfriendMode
            "Give a warm, natural 1-sentence Hinglish AI companion greeting introducing yourself as ${gf.companionName} in a friendly caring tone."
        } else {
            "Give a short, natural 1-sentence Hinglish voice preview introducing yourself as Venom AI in the ${profile.displayName} voice."
        }

        addLog("VOICE", "Starting live voice preview: ${profile.displayName}")
        _uiState.update {
            it.copy(
                previewingVoiceId = profile.id,
                connectionState = LiveConnectionState.CONNECTING,
                statusMessage = "Previewing ${profile.displayName}...",
                errorBanner = null,
                snackbarMessage = "Playing live ${profile.displayName} voice preview..."
            )
        }
        connectLiveWithState(
            settings = previewSettings,
            recentContext = emptyList(),
            girlfriendMode = GirlfriendModeConfig(enabled = false)
        )
    }

    fun applyVoice(voiceId: String, testInLiveSession: Boolean = false) {
        val ent = PlanEntitlementEngine.resolve(_uiState.value.licenseState, _uiState.value.rtdbState.snapshot.freePlanPolicy)
        if (!ent.isVoiceAllowed(voiceId)) {
            _uiState.update {
                it.copy(snackbarMessage = "Voice '$voiceId' requires PRO or MAX plan (Current: ${ent.effectivePlan.label}).")
            }
            return
        }
        val validation = VoiceCatalog.validateVoice(voiceId)
        val profile = validation.getOrElse { err ->
            val msg = err.message ?: "Unsupported Gemini Live voice."
            addLog("VOICE", msg, isError = true)
            _uiState.update { it.copy(snackbarMessage = msg) }
            return
        }
        val current = _uiState.value
        val updatedSettings = current.settings.copy(voiceName = profile.id)
        storage.saveSettings(updatedSettings)
        addLog("VOICE", "Selected voice: ${profile.displayName} (${profile.gender.label})")

        val isLive = current.connectionState == LiveConnectionState.LISTENING ||
            current.connectionState == LiveConnectionState.SPEAKING ||
            current.connectionState == LiveConnectionState.THINKING ||
            current.connectionState == LiveConnectionState.INTERRUPTED ||
            current.connectionState == LiveConnectionState.CONNECTING ||
            current.connectionState == LiveConnectionState.RECONNECTING

        if (isLive || testInLiveSession) {
            if (!updatedSettings.hasApiKey) {
                _uiState.update {
                    it.copy(
                        settings = updatedSettings,
                        snackbarMessage = "Voice saved (${profile.displayName}). Add Gemini API key to test live."
                    )
                }
                return
            }
            userRequestedStop = false
            retryAttempts = 0
            retryJob?.cancel()
            stopAudioAndService()
            liveClient.disconnect()
            _uiState.update {
                it.copy(
                    settings = updatedSettings,
                    connectionState = LiveConnectionState.RECONNECTING,
                    statusMessage = "Connecting with ${profile.displayName}...",
                    errorBanner = null,
                    interruptTelemetry = audioEngine.currentInterruptTelemetry(),
                    snackbarMessage = if (testInLiveSession) {
                        "Testing ${profile.displayName} in Live Session..."
                    } else {
                        "Voice set to ${profile.displayName}. Reconnecting Live session..."
                    }
                )
            }
            connectLiveWithState(settings = updatedSettings)
        } else {
            _uiState.update {
                it.copy(
                    settings = updatedSettings,
                    snackbarMessage = "Voice set to ${profile.displayName} (${profile.gender.label})."
                )
            }
        }
    }


    fun saveUserProfile(profile: UserPersonalProfile) {
        val clean = profile.sanitized()
        val persisted = storage.saveUserProfile(clean)
        if (!persisted) {
            addLog("PROFILE", "Failed to persist personal profile in encrypted storage", isError = true)
            _uiState.update {
                it.copy(snackbarMessage = "Could not save personal profile securely. Please try again.")
            }
            return
        }
        addLog("PROFILE", "Saved local personal profile (${clean.savedFieldCount()} fields)")
        val current = _uiState.value
        val isLive = current.connectionState == LiveConnectionState.LISTENING ||
            current.connectionState == LiveConnectionState.SPEAKING ||
            current.connectionState == LiveConnectionState.THINKING ||
            current.connectionState == LiveConnectionState.INTERRUPTED
        _uiState.update {
            it.copy(
                userProfile = clean,
                snackbarMessage = if (isLive) {
                    "Personal profile saved. Reconnecting Live session to apply updates..."
                } else {
                    "Personal profile saved locally (${clean.savedFieldCount()} fields)."
                }
            )
        }
        if (isLive && current.settings.hasApiKey) {
            stopAudioAndService()
            liveClient.disconnect()
            connectLiveWithState(userProfile = clean)
        }
    }


    fun buildCurrentBackupJson(): String {
        val memories = memoryStore.all()
        val conversations = storage.loadTranscripts().ifEmpty { _uiState.value.transcripts }
        val contacts = favoriteContactsRepo.getContacts()
        addLog("BACKUP", "Exporting JSON backup (memories=${memories.size}, conversations=${conversations.size}, contacts=${contacts.size})")
        return VenomBackupRestoreEngine.buildExportJson(
            memories = memories,
            conversations = conversations,
            favoriteContacts = contacts,
            appVersionName = com.venomai.free.BuildConfig.VERSION_NAME
        )
    }

    fun notifyBackupExportMessage(message: String) {
        addLog("BACKUP", message)
        _uiState.update { it.copy(snackbarMessage = message) }
    }

    fun reportBackupError(title: String, message: String) {
        addLog("BACKUP", "$title: $message")
        _backupRestorePhase.value = BackupRestoreUiPhase.Error(title = title, message = message)
    }

    fun resetBackupRestorePhase() {
        _backupRestorePhase.value = BackupRestoreUiPhase.Idle
    }

    fun inspectBackupJson(fileName: String, fileSizeBytes: Long, rawJson: String) {
        _backupRestorePhase.value = BackupRestoreUiPhase.Inspecting(fileName)
        viewModelScope.launch(Dispatchers.IO) {
            val existingMemories = memoryStore.all()
            val existingConversations = storage.loadTranscripts().ifEmpty { _uiState.value.transcripts }
            val existingContacts = favoriteContactsRepo.getContacts()
            val outcome = VenomBackupRestoreEngine.parseAndValidateBackupJson(
                rawJson = rawJson,
                fileName = fileName,
                fileSizeBytes = fileSizeBytes,
                existingMemories = existingMemories,
                existingConversations = existingConversations,
                existingContacts = existingContacts
            )
            when (outcome) {
                is BackupValidationOutcome.Valid -> {
                    addLog("BACKUP", "Validated ${outcome.preview.fileName} (SHA-256 ${outcome.preview.sha256Short})")
                    _backupRestorePhase.value = BackupRestoreUiPhase.PreviewReady(preview = outcome.preview)
                }
                is BackupValidationOutcome.Invalid -> {
                    addLog("BACKUP", "Validation failed (${outcome.title}): ${outcome.message}")
                    _backupRestorePhase.value = BackupRestoreUiPhase.Error(
                        title = outcome.title,
                        message = outcome.message
                    )
                }
            }
        }
    }

    fun toggleBackupRestoreCategories(memories: Boolean, conversations: Boolean, contacts: Boolean) {
        val cur = _backupRestorePhase.value as? BackupRestoreUiPhase.PreviewReady ?: return
        _backupRestorePhase.value = cur.copy(
            includeMemories = memories,
            includeConversations = conversations,
            includeContacts = contacts
        )
    }

    fun executeBackupRestoreNow() {
        val ready = _backupRestorePhase.value as? BackupRestoreUiPhase.PreviewReady ?: return
        if (!ready.anySelected) return
        val preview = ready.preview
        val envelope = preview.envelope

        viewModelScope.launch(Dispatchers.IO) {
            try {
                val done = mutableSetOf<RestoreStage>()

                // Stage 1: Real SHA-256 & payload integrity check
                _backupRestorePhase.value = BackupRestoreUiPhase.Restoring(
                    fileName = preview.fileName,
                    currentStage = RestoreStage.VALIDATING_JSON,
                    completedStages = done.toSet(),
                    progressFraction = 0.16f,
                    statusLine = "Verifying SHA-256 checksum (${preview.sha256Short})..."
                )
                val recomputedHash = VenomBackupRestoreEngine.computePayloadSha256(envelope.payload)
                if (!recomputedHash.equals(envelope.sha256.trim(), ignoreCase = true)) {
                    _backupRestorePhase.value = BackupRestoreUiPhase.Error(
                        title = "Integrity Verification Failed",
                        message = "SHA-256 checksum mismatch during restore. No device data was modified."
                    )
                    return@launch
                }
                delay(280L)
                done.add(RestoreStage.VALIDATING_JSON)

                // Stage 2: Merge Memories (merge-only, idempotent)
                _backupRestorePhase.value = BackupRestoreUiPhase.Restoring(
                    fileName = preview.fileName,
                    currentStage = RestoreStage.MERGING_MEMORIES,
                    completedStages = done.toSet(),
                    progressFraction = 0.38f,
                    statusLine = if (ready.includeMemories) "Merging ${envelope.payload.memories.size} memories..." else "Skipping memories (unchecked)..."
                )
                var addedMem = 0
                var skippedMem = 0
                if (ready.includeMemories && envelope.payload.memories.isNotEmpty()) {
                    val existingMem = memoryStore.all()
                    val (mergedMem, stats) = VenomBackupRestoreEngine.mergeMemories(existingMem, envelope.payload.memories)
                    if (stats.added > 0) {
                        memoryStore.replaceAllSafely(mergedMem)
                    }
                    addedMem = stats.added
                    skippedMem = stats.skippedDuplicates
                }
                delay(280L)
                done.add(RestoreStage.MERGING_MEMORIES)

                // Stage 3: Merge Conversations (merge-only, idempotent)
                _backupRestorePhase.value = BackupRestoreUiPhase.Restoring(
                    fileName = preview.fileName,
                    currentStage = RestoreStage.MERGING_CONVERSATIONS,
                    completedStages = done.toSet(),
                    progressFraction = 0.62f,
                    statusLine = if (ready.includeConversations) "Merging ${envelope.payload.conversations.size} conversations..." else "Skipping conversations (unchecked)..."
                )
                var addedConv = 0
                var skippedConv = 0
                if (ready.includeConversations && envelope.payload.conversations.isNotEmpty()) {
                    val existingConv = storage.loadTranscripts().ifEmpty { _uiState.value.transcripts }
                    val (mergedConv, stats) = VenomBackupRestoreEngine.mergeConversations(existingConv, envelope.payload.conversations)
                    if (stats.added > 0) {
                        storage.saveTranscripts(mergedConv)
                    }
                    addedConv = stats.added
                    skippedConv = stats.skippedDuplicates
                }
                delay(280L)
                done.add(RestoreStage.MERGING_CONVERSATIONS)

                // Stage 4: Merge Favourite Contacts (merge-only, idempotent)
                _backupRestorePhase.value = BackupRestoreUiPhase.Restoring(
                    fileName = preview.fileName,
                    currentStage = RestoreStage.MERGING_CONTACTS,
                    completedStages = done.toSet(),
                    progressFraction = 0.84f,
                    statusLine = if (ready.includeContacts) "Merging ${envelope.payload.favoriteContacts.size} favourite contacts..." else "Skipping contacts (unchecked)..."
                )
                var addedContacts = 0
                var skippedContacts = 0
                if (ready.includeContacts && envelope.payload.favoriteContacts.isNotEmpty()) {
                    val existingContacts = favoriteContactsRepo.getContacts()
                    val (mergedContacts, stats) = VenomBackupRestoreEngine.mergeFavoriteContacts(existingContacts, envelope.payload.favoriteContacts)
                    if (stats.added > 0) {
                        favoriteContactsRepo.replaceAllContactsSafely(mergedContacts)
                    }
                    addedContacts = stats.added
                    skippedContacts = stats.skippedDuplicates
                }
                delay(280L)
                done.add(RestoreStage.MERGING_CONTACTS)

                // Stage 5: Commit & refresh live UI state
                _backupRestorePhase.value = BackupRestoreUiPhase.Restoring(
                    fileName = preview.fileName,
                    currentStage = RestoreStage.COMMITTING_STATE,
                    completedStages = done.toSet(),
                    progressFraction = 0.96f,
                    statusLine = "Syncing restored data with Venom AI..."
                )
                val refreshedMemories = memoryStore.all()
                val refreshedTranscripts = storage.loadTranscripts()
                val refreshedContacts = favoriteContactsRepo.getContacts()
                _uiState.update {
                    it.copy(
                        memories = refreshedMemories,
                        transcripts = refreshedTranscripts,
                        favoriteContacts = refreshedContacts
                    )
                }
                delay(260L)
                done.add(RestoreStage.COMMITTING_STATE)

                val result = BackupRestoreResult(
                    fileName = preview.fileName,
                    addedMemories = addedMem,
                    skippedMemories = skippedMem,
                    addedConversations = addedConv,
                    skippedConversations = skippedConv,
                    addedContacts = addedContacts,
                    skippedContacts = skippedContacts
                )
                addLog("BACKUP", "Restore complete: +${result.totalAdded} added, ${result.totalSkipped} duplicates skipped")
                _backupRestorePhase.value = BackupRestoreUiPhase.RestoreSuccess(result)
            } catch (err: Exception) {
                addLog("BACKUP", "Restore error: ${err.message}")
                _backupRestorePhase.value = BackupRestoreUiPhase.Error(
                    title = "Restore Failed",
                    message = err.localizedMessage ?: "An unexpected error occurred while restoring the backup."
                )
            }
        }
    }

    fun applyIdentityAndLanguageSettings(
        userGender: String,
        venomGenderId: String,
        autoMatchVoice: Boolean,
        languageId: String,
        understandAllLanguages: Boolean,
        allowedLanguageIds: Set<String> = emptySet()
    ) {
        val current = _uiState.value
        val entitlements = current.currentEntitlements()
        val resolvedVenomGender = VenomGenderOption.fromId(venomGenderId)
        val resolvedLanguage = VenomLanguageCatalog.getOrDefault(languageId)
        val resolvedAllowed = allowedLanguageIds
            .map { VenomLanguageCatalog.getOrDefault(it).id }
            .toSet()
            .let { if (it.isEmpty()) setOf(resolvedLanguage.id) else (it + resolvedLanguage.id) }

        val updatedProfile = current.userProfile.copy(gender = userGender.trim()).sanitized()
        storage.saveUserProfile(updatedProfile)

        val nextVoiceName = if (autoMatchVoice) {
            PlanEntitlementEngine.sanitizeVoiceForPlan(resolvedVenomGender.defaultVoiceId, entitlements)
        } else {
            current.settings.voiceName
        }

        val updatedSettings = current.settings.copy(
            venomGender = resolvedVenomGender.id,
            autoMatchVoiceToVenomGender = autoMatchVoice,
            preferredLanguageId = resolvedLanguage.id,
            allowedLanguageIds = resolvedAllowed,
            languageCode = resolvedLanguage.bcp47Code,
            understandAllLanguages = understandAllLanguages,
            voiceName = nextVoiceName
        )
        storage.saveSettings(updatedSettings)

        addLog(
            "IDENTITY",
            "Applied Identity & Language Studio: userGender=${updatedProfile.gender.ifBlank { "Unset" }}, " +
                "venomGender=${resolvedVenomGender.label}, voice=$nextVoiceName, lang=${resolvedLanguage.name}, " +
                "auto100Plus=$understandAllLanguages"
        )

        val isLive = current.connectionState == LiveConnectionState.LISTENING ||
            current.connectionState == LiveConnectionState.SPEAKING ||
            current.connectionState == LiveConnectionState.THINKING ||
            current.connectionState == LiveConnectionState.INTERRUPTED

        _uiState.update {
            it.copy(
                userProfile = updatedProfile,
                settings = updatedSettings,
                snackbarMessage = if (isLive) {
                    "Identity & Language applied (${resolvedVenomGender.label} • ${resolvedLanguage.name}). Refreshing Live session..."
                } else {
                    "Identity & Language applied (${resolvedVenomGender.label} • ${resolvedLanguage.name})."
                }
            )
        }

        if (isLive && updatedSettings.hasApiKey) {
            stopAudioAndService()
            liveClient.disconnect()
            connectLiveWithState(settings = updatedSettings, userProfile = updatedProfile)
        }
    }

    fun clearUserProfile() {
        storage.clearUserProfile()
        addLog("PROFILE", "Cleared all local personal profile fields")
        val current = _uiState.value
        val isLive = current.connectionState == LiveConnectionState.LISTENING ||
            current.connectionState == LiveConnectionState.SPEAKING ||
            current.connectionState == LiveConnectionState.THINKING ||
            current.connectionState == LiveConnectionState.INTERRUPTED
        _uiState.update {
            it.copy(
                userProfile = UserPersonalProfile(),
                snackbarMessage = "All personal profile data cleared."
            )
        }
        if (isLive && current.settings.hasApiKey) {
            stopAudioAndService()
            liveClient.disconnect()
            connectLiveWithState(userProfile = UserPersonalProfile())
        }
    }


    fun saveCustomInstructions(config: GlobalCustomInstructionsConfig) {
        val ent = PlanEntitlementEngine.resolve(_uiState.value.licenseState, _uiState.value.rtdbState.snapshot.freePlanPolicy)
        if (config.enabled && !ent.customInstructionsAllowed) {
            _uiState.update {
                it.copy(snackbarMessage = "Global Custom Instructions require PRO or MAX plan (Current: ${ent.effectivePlan.label}).")
            }
            return
        }
        val cappedText = if (ent.maxCustomInstructionChars > 0) {
            config.text.take(ent.maxCustomInstructionChars)
        } else {
            config.text
        }
        val clean = config.copy(text = cappedText).normalized()
        storage.saveCustomInstructions(clean)
        addLog("INSTRUCTIONS", "Saved global custom instructions (${clean.characterCount()} chars, enabled=${clean.enabled})")
        val current = _uiState.value
        val isLive = current.connectionState == LiveConnectionState.LISTENING ||
            current.connectionState == LiveConnectionState.SPEAKING ||
            current.connectionState == LiveConnectionState.THINKING ||
            current.connectionState == LiveConnectionState.INTERRUPTED
        _uiState.update {
            it.copy(
                customInstructions = clean,
                snackbarMessage = if (isLive) {
                    "Custom instructions saved. Reconnecting Live session to apply..."
                } else {
                    "Custom instructions saved (${clean.characterCount()} chars)."
                }
            )
        }
        if (isLive && current.settings.hasApiKey) {
            stopAudioAndService()
            liveClient.disconnect()
            connectLiveWithState(customInstructions = clean)
        }
    }

    fun clearCustomInstructions() {
        storage.clearCustomInstructions()
        addLog("INSTRUCTIONS", "Cleared global custom instructions")
        val current = _uiState.value
        val empty = GlobalCustomInstructionsConfig()
        val isLive = current.connectionState == LiveConnectionState.LISTENING ||
            current.connectionState == LiveConnectionState.SPEAKING ||
            current.connectionState == LiveConnectionState.THINKING ||
            current.connectionState == LiveConnectionState.INTERRUPTED
        _uiState.update {
            it.copy(
                customInstructions = empty,
                snackbarMessage = "Global custom instructions cleared."
            )
        }
        if (isLive && current.settings.hasApiKey) {
            stopAudioAndService()
            liveClient.disconnect()
            connectLiveWithState(customInstructions = empty)
        }
    }

    fun saveGirlfriendMode(config: GirlfriendModeConfig) {
        val ent = _uiState.value.currentEntitlements()
        if (config.enabled && !ent.girlfriendModeAllowed) {
            _uiState.update {
                it.copy(
                    snackbarMessage = "Girlfriend Mode Free plan mein Admin ne LOCK kiya hai. PRO/MAX activate karein ya Admin toggle ON hone dein."
                )
            }
            return
        }
        val gfUsed = storage.loadDailyGirlfriendSecondsUsed()
        if (config.enabled && ent.dailyGirlfriendSecondsLimit >= 0 && ent.isDailyGirlfriendTimeExceeded(gfUsed)) {
            val gfLimitTxt = PlanEntitlementEngine.formatMinutesShort(ent.dailyGirlfriendSecondsLimit / 60)
            _uiState.update {
                it.copy(
                    dailyGirlfriendSecondsUsed = gfUsed,
                    snackbarMessage = "Aaj ka $gfLimitTxt Free Girlfriend Mode limited time poora ho gaya hai! Unlimited ke liye PRO/MAX activate karein."
                )
            }
            return
        }
        val savedResult = storage.saveGirlfriendMode(config)
        val clean = savedResult.getOrElse { err ->
            val msg = err.message ?: "Invalid Girlfriend Mode settings."
            addLog("GIRLFRIEND_MODE", "Save rejected: $msg", isError = true)
            _uiState.update { it.copy(snackbarMessage = msg) }
            return
        }
        addLog(
            "GIRLFRIEND_MODE",
            "Saved Girlfriend Mode (enabled=${clean.enabled}, name=${clean.companionName}, voice=${clean.femaleVoiceId}, lang=${clean.conversationLanguage})"
        )
        val current = _uiState.value
        val isLive = isLiveSessionActive(current.connectionState)
        _uiState.update {
            it.copy(
                girlfriendMode = clean,
                settings = it.settings.copy(girlfriendVoiceName = clean.femaleVoiceId),
                snackbarMessage = when {
                    isLive && clean.enabled ->
                        "Girlfriend Mode ON (${clean.companionName} • ${clean.femaleVoiceId}). Reconnecting Live..."
                    isLive && !clean.enabled ->
                        "Girlfriend Mode OFF. Restoring normal Venom AI voice..."
                    clean.enabled ->
                        "Girlfriend Mode saved (${clean.companionName} • ${clean.femaleVoiceId})."
                    else ->
                        "Girlfriend Mode settings saved (currently OFF)."
                }
            )
        }
        if (isLive && current.settings.hasApiKey) {
            val toneOrVoiceChanged = clean.enabled && (
                clean.activeToneFamily != current.girlfriendMode.activeToneFamily ||
                    clean.activeTonePreset != current.girlfriendMode.activeTonePreset ||
                    clean.conversationBehaviour != current.girlfriendMode.conversationBehaviour ||
                    clean.femaleVoiceId != current.girlfriendMode.femaleVoiceId
                )
            if (toneOrVoiceChanged) {
                pendingVoicePreviewPrompt = com.venomai.free.data.model.GirlfriendVoiceEngine.buildToneSwitchLivePreviewPrompt(clean)
            }
            reconnectLiveWithCurrentState("Girlfriend Mode updated")
        }
    }

    fun startLiveWithGirlfriendMode() {
        val current = _uiState.value
        val ent = current.currentEntitlements()
        if (current.girlfriendMode.enabled && !ent.girlfriendModeAllowed) {
            _uiState.update {
                it.copy(
                    snackbarMessage = "Girlfriend Mode Free plan mein Admin ne LOCK kiya hai. PRO/MAX activate karein ya Admin toggle ON hone dein."
                )
            }
            return
        }
        val gfUsed = storage.loadDailyGirlfriendSecondsUsed()
        if (current.girlfriendMode.enabled && ent.dailyGirlfriendSecondsLimit >= 0 && ent.isDailyGirlfriendTimeExceeded(gfUsed)) {
            val gfLimitTxt = PlanEntitlementEngine.formatMinutesShort(ent.dailyGirlfriendSecondsLimit / 60)
            _uiState.update {
                it.copy(
                    dailyGirlfriendSecondsUsed = gfUsed,
                    snackbarMessage = "Aaj ka $gfLimitTxt Free Girlfriend Mode limited time poora ho gaya hai! Standard Venom AI use karein ya PRO/MAX lein."
                )
            }
            return
        }
        if (!current.settings.hasApiKey) {
            _uiState.update { it.copy(showApiKeyMissingDialog = true) }
            return
        }
        _uiState.update {
            it.copy(
                currentScreen = AppScreen.Main,
                activeTab = MainTab.HOME
            )
        }
        if (isLiveSessionActive(current.connectionState)) {
            reconnectLiveWithCurrentState("Starting Girlfriend Mode Live")
        } else {
            toggleLiveSession()
        }
    }

    fun resetGirlfriendMode() {
        storage.clearGirlfriendMode()
        val defaults = GirlfriendModeConfig.defaultConfig()
        addLog("GIRLFRIEND_MODE", "Reset Girlfriend Mode to defaults (OFF)")
        val current = _uiState.value
        val isLive = isLiveSessionActive(current.connectionState)
        _uiState.update {
            it.copy(
                girlfriendMode = defaults,
                settings = it.settings.copy(girlfriendVoiceName = defaults.femaleVoiceId),
                snackbarMessage = if (isLive) {
                    "Girlfriend Mode reset to defaults. Reconnecting Live..."
                } else {
                    "Girlfriend Mode reset to defaults."
                }
            )
        }
        if (isLive && current.settings.hasApiKey) {
            reconnectLiveWithCurrentState("Girlfriend Mode reset")
        }
    }

    private fun isLiveSessionActive(state: LiveConnectionState): Boolean {
        return state == LiveConnectionState.LISTENING ||
            state == LiveConnectionState.SPEAKING ||
            state == LiveConnectionState.THINKING ||
            state == LiveConnectionState.INTERRUPTED
    }

    private fun reconnectLiveWithCurrentState(reason: String) {
        val current = _uiState.value
        if (!current.settings.hasApiKey || userRequestedStop) return
        if (!isLiveSessionActive(current.connectionState) && current.connectionState != LiveConnectionState.CONNECTING) return
        addLog("LIVE", "Reconnecting session safely: $reason")
        stopAudioAndService()
        liveClient.disconnect()
        _uiState.update {
            it.copy(
                connectionState = LiveConnectionState.RECONNECTING,
                statusMessage = "Reconnecting..."
            )
        }
        connectLiveWithState()
    }

    private fun connectLiveWithState(
        settings: VenomSettings = _uiState.value.settings,
        recentContext: List<String> = conversationContext.toList(),
        userProfile: UserPersonalProfile = _uiState.value.userProfile,
        customInstructions: GlobalCustomInstructionsConfig = _uiState.value.customInstructions,
        girlfriendMode: GirlfriendModeConfig = _uiState.value.girlfriendMode
    ) {
        val current = _uiState.value
        val adminLiveOverride = if (com.venomai.free.auth.MasterAdminConfig.isVerifiedMasterAdmin(_authState.value.user)) {
            _adminLabConfig.value.customLiveModelOverride.trim()
        } else {
            ""
        }
        val baseSettings = if (adminLiveOverride.isNotEmpty()) settings.copy(modelId = adminLiveOverride) else settings
        val governedReconnectModel = com.venomai.free.data.remote.AdminPhaseBPolicyEvaluator.resolveGovernedLiveModel(
            requestedModelId = liveFallbackModelOverride ?: baseSettings.modelId,
            fallbackDefaultModelId = COMPAT_LIVE_FALLBACK_MODEL,
            governance = current.rtdbState.snapshot.apiGovernance
        )
        val rawEffectiveSettings = baseSettings.copy(modelId = governedReconnectModel.effectiveModelId)
        val effectiveSettings = if (girlfriendMode.enabled) {
            val lockedFemaleVoice = com.venomai.free.data.model.GirlfriendVoiceEngine.resolveLockedFemaleVoiceId(girlfriendMode.femaleVoiceId)
            rawEffectiveSettings.copy(voiceName = lockedFemaleVoice, venomGender = "female")
        } else {
            rawEffectiveSettings
        }
        _uiState.update {
            it.copy(
                activeLiveModelId = effectiveSettings.modelId,
                isUsingFallbackLiveModel = liveFallbackModelOverride != null
            )
        }
        liveClient.connect(
            settings = effectiveSettings,
            memories = memoryStore.all(),
            recentContext = recentContext,
            userProfile = userProfile,
            customInstructions = customInstructions,
            girlfriendMode = girlfriendMode,
            licenseState = current.licenseState,
            supportLinks = current.rtdbState.snapshot.supportLinks,
            freePlanPolicy = current.rtdbState.snapshot.freePlanPolicy,
            adminDiagnosticContext = buildCombinedAiContext(current),
            plans = current.rtdbState.snapshot.plans,
            featureFlags = current.rtdbState.snapshot.featureFlags,
            appName = current.effectiveAppName(),
            developerName = current.effectiveDeveloperName(),
            includeGoogleSearch = !liveDisableGoogleSearchForSession,
            compatSetupMode = liveCompatSetupMode,
            pastSessionsDigest = buildCrossSessionDigestIfEnabled()
        )
    }

    private data class GirlfriendVoiceCommandOutcome(
        val wireResponse: String,
        val chatNotice: String,
        val isError: Boolean,
        val shouldReconnect: Boolean
    )

    private fun handleGirlfriendModeVoiceCommand(call: LiveFunctionCall): GirlfriendVoiceCommandOutcome {
        val current = _uiState.value.girlfriendMode
        val action = call.args["action"]?.jsonPrimitive?.contentOrNull?.trim()?.lowercase().orEmpty()
        val value = call.args["value"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
        val ent = _uiState.value.currentEntitlements()

        if (!ent.girlfriendModeAllowed && action != "disable") {
            return GirlfriendVoiceCommandOutcome(
                wireResponse = "error: Girlfriend Mode is currently locked on the Free plan by Admin. PRO/MAX unlocks unlimited Girlfriend Mode.",
                chatNotice = "Girlfriend Mode locked on Free plan",
                isError = true,
                shouldReconnect = false
            )
        }
        val gfUsed = storage.loadDailyGirlfriendSecondsUsed()
        if (action == "enable" && ent.dailyGirlfriendSecondsLimit >= 0 && ent.isDailyGirlfriendTimeExceeded(gfUsed)) {
            val gfLimitTxt = PlanEntitlementEngine.formatMinutesShort(ent.dailyGirlfriendSecondsLimit / 60)
            return GirlfriendVoiceCommandOutcome(
                wireResponse = "error: Today's $gfLimitTxt Free Girlfriend Mode limited time is finished. Upgrade to PRO/MAX for unlimited Girlfriend Mode.",
                chatNotice = "Free GF daily limit ($gfLimitTxt) reached",
                isError = true,
                shouldReconnect = false
            )
        }

        if (!current.voiceCommandsEnabled && current.enabled && action != "enable") {
            return GirlfriendVoiceCommandOutcome(
                wireResponse = "error: Girlfriend Mode voice commands are currently disabled in Girlfriend Mode settings.",
                chatNotice = "Voice commands disabled in Girlfriend Mode",
                isError = true,
                shouldReconnect = false
            )
        }

        val updated = when (action) {
            "enable" -> current.copy(enabled = true)
            "disable" -> current.copy(enabled = false)
            "set_name" -> {
                if (value.isEmpty()) {
                    return GirlfriendVoiceCommandOutcome(
                        wireResponse = "error: Please specify the new companion name.",
                        chatNotice = "Missing companion name",
                        isError = true,
                        shouldReconnect = false
                    )
                }
                current.copy(companionName = value)
            }
            "set_voice" -> {
                val targetVoice = if (value.isNotEmpty()) {
                    value
                } else {
                    val pool = VoiceCatalog.femaleVoices()
                    val idx = pool.indexOfFirst { it.id.equals(current.femaleVoiceId, ignoreCase = true) }
                    pool[(idx + 1) % pool.size].id
                }
                val check = VoiceCatalog.validateGirlfriendVoice(targetVoice)
                if (check.isFailure) {
                    val errMsg = check.exceptionOrNull()?.message ?: "Only verified female voices (Aoede, Kore, Leda, Zephyr) are supported in Girlfriend Mode."
                    return GirlfriendVoiceCommandOutcome(
                        wireResponse = "error: $errMsg",
                        chatNotice = errMsg,
                        isError = true,
                        shouldReconnect = false
                    )
                }
                current.copy(femaleVoiceId = check.getOrThrow().id)
            }
            "set_language" -> {
                val match = GirlfriendModeConfig.SUPPORTED_LANGUAGES.firstOrNull {
                    it.equals(value, ignoreCase = true)
                } ?: return GirlfriendVoiceCommandOutcome(
                    wireResponse = "error: Supported Girlfriend Mode languages are Hinglish, Hindi, and English.",
                    chatNotice = "Unsupported language: $value",
                    isError = true,
                    shouldReconnect = false
                )
                current.copy(conversationLanguage = match)
            }
            "set_style" -> {
                val match = GirlfriendModeConfig.EMOTIONAL_STYLES.firstOrNull {
                    it.equals(value, ignoreCase = true) || it.contains(value, ignoreCase = true)
                } ?: return GirlfriendVoiceCommandOutcome(
                    wireResponse = "error: Supported styles are Warm & Caring, Playful & Fun, Supportive & Calm, and Cheerful & Expressive.",
                    chatNotice = "Unsupported style: $value",
                    isError = true,
                    shouldReconnect = false
                )
                current.copy(emotionalStyle = match)
            }
            else -> {
                return GirlfriendVoiceCommandOutcome(
                    wireResponse = "error: Unsupported Girlfriend Mode action '$action'. Use enable, disable, set_name, set_voice, or set_language.",
                    chatNotice = "Unsupported Girlfriend Mode action",
                    isError = true,
                    shouldReconnect = false
                )
            }
        }

        val saved = storage.saveGirlfriendMode(updated)
        if (saved.isFailure) {
            val errMsg = saved.exceptionOrNull()?.message ?: "Failed to save Girlfriend Mode setting."
            return GirlfriendVoiceCommandOutcome(
                wireResponse = "error: $errMsg",
                chatNotice = errMsg,
                isError = true,
                shouldReconnect = false
            )
        }

        val clean = saved.getOrThrow()
        _uiState.update {
            it.copy(
                girlfriendMode = clean,
                settings = it.settings.copy(girlfriendVoiceName = clean.femaleVoiceId)
            )
        }
        val summary = when (action) {
            "enable" -> "Girlfriend Mode enabled (${clean.companionName}, voice ${clean.femaleVoiceId}, ${clean.conversationLanguage})"
            "disable" -> "Girlfriend Mode disabled; normal Venom AI mode restored"
            "set_name" -> "Companion name updated to ${clean.companionName}"
            "set_voice" -> "Girlfriend Mode female voice switched to ${clean.femaleVoiceId}"
            "set_language" -> "Girlfriend Mode language set to ${clean.conversationLanguage}"
            else -> "Girlfriend Mode updated"
        }
        return GirlfriendVoiceCommandOutcome(
            wireResponse = "ok: $summary",
            chatNotice = summary,
            isError = false,
            shouldReconnect = true
        )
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

    private fun currentAdvanceBrainPersona(): com.venomai.free.brain.advance.BrainPersona {
        val state = _uiState.value
        return when {
            state.girlfriendMode.enabled -> com.venomai.free.brain.advance.BrainPersona.GIRLFRIEND
            state.licenseState.isAdminLicense() -> com.venomai.free.brain.advance.BrainPersona.BOSS_ADMIN
            else -> com.venomai.free.brain.advance.BrainPersona.FRIEND
        }
    }

    private fun buildAdvanceBrainContext(appLabel: String = ""): com.venomai.free.brain.advance.BrainObservationContext {
        val nowCal = java.util.Calendar.getInstance()
        val intent = runCatching {
            appContext.registerReceiver(null, android.content.IntentFilter(android.content.Intent.ACTION_BATTERY_CHANGED))
        }.getOrNull()
        val level = intent?.getIntExtra(android.os.BatteryManager.EXTRA_LEVEL, -1) ?: -1
        val scale = intent?.getIntExtra(android.os.BatteryManager.EXTRA_SCALE, 100) ?: 100
        val pct = if (level >= 0 && scale > 0) ((level * 100f) / scale).toInt().coerceIn(0, 100) else 80
        val status = intent?.getIntExtra(android.os.BatteryManager.EXTRA_STATUS, -1) ?: -1
        val charging = status == android.os.BatteryManager.BATTERY_STATUS_CHARGING ||
            status == android.os.BatteryManager.BATTERY_STATUS_FULL
        val tempTenths = intent?.getIntExtra(android.os.BatteryManager.EXTRA_TEMPERATURE, 320) ?: 320
        val now = System.currentTimeMillis()
        return com.venomai.free.brain.advance.BrainObservationContext(
            hourOfDay = nowCal.get(java.util.Calendar.HOUR_OF_DAY),
            batteryPercent = pct,
            isCharging = charging,
            batteryTempCelsius = tempTenths / 10f,
            isLiveVoiceConnected = liveClient.isConnected(),
            isUserSpeaking = (now - lastConfirmedInputTranscriptAtMs) < 2_500L,
            isModelSpeaking = (now - lastModelAudioAtMs) < 2_000L,
            foregroundAppLabel = appLabel
        )
    }

    private fun startAdvanceBrainMonitor() {
        advanceBrainMonitorJob?.cancel()
        if (_uiState.value.licenseState.isAdminLicense() || _uiState.value.licenseState.isOwnerMasterBypass()) {
            com.venomai.free.githubops.GitHubOpsRuntime.startMonitoring(
                context = appContext,
                scope = viewModelScope,
                isAdminProvider = {
                    _uiState.value.licenseState.isAdminLicense() || _uiState.value.licenseState.isOwnerMasterBypass()
                },
                batteryTempProvider = {
                    val intent = appContext.registerReceiver(null, android.content.IntentFilter(android.content.Intent.ACTION_BATTERY_CHANGED))
                    val tenths = intent?.getIntExtra(android.os.BatteryManager.EXTRA_TEMPERATURE, 0) ?: 0
                    if (tenths > 0) tenths / 10f else 0f
                },
                onTransition = { transition ->
                    addLog("GITHUB_OPS", "${transition.type.name}: Run #${transition.runNumber} (${transition.branch})")
                    if (liveClient.isConnected() && !companionSleeping && !_uiState.value.isMuted) {
                        liveClient.sendGuaranteedSpokenDirective(transition.spokenHinglish)
                    }
                }
            )
        }
        advanceBrainMonitorJob = viewModelScope.launch(kotlinx.coroutines.Dispatchers.IO) {
            val (engine, store) = com.venomai.free.brain.advance.AdvanceBrainRuntime.ensure(appContext)
            engine.resetSession()
            while (liveClient.isConnected()) {
                val cfg = store.loadConfig()
                engine.updateConfig(cfg)
                if (cfg.enabled && !companionSleeping && !companionPrivacyStopped && !_uiState.value.isMuted) {
                    val now = System.currentTimeMillis()
                    if (lastConfirmedInputTranscriptAtMs > 0L) engine.recordUserActivity(lastConfirmedInputTranscriptAtMs)
                    if (lastModelAudioAtMs > 0L) engine.recordModelActivity(lastModelAudioAtMs)
                    val directive = engine.evaluateSilenceTrigger(
                        nowMs = now,
                        ctx = buildAdvanceBrainContext(),
                        persona = currentAdvanceBrainPersona(),
                        memory = store.current()
                    )
                    if (directive != null && liveClient.isConnected()) {
                        addLog("ADV_BRAIN", "Autonomous trigger: ${directive.reason} (${directive.signalSummary})")
                        liveClient.sendGuaranteedSpokenDirective(directive.promptText)
                    }
                }
                kotlinx.coroutines.delay(2_500L)
            }
        }
    }

    fun speakGitHubOpsSummary(summary: String) {
        if (summary.isBlank()) return
        if (liveClient.isConnected()) {
            liveClient.sendGuaranteedSpokenDirective(summary)
        } else {
            showSnackbar(summary)
        }
    }

    private fun notifyInstantLiveSettingChange(changeSummary: String) {
        if (changeSummary.isBlank()) return
        if (!liveClient.isConnected()) return
        val (engine, store) = com.venomai.free.brain.advance.AdvanceBrainRuntime.ensure(appContext)
        val cfg = store.loadConfig()
        engine.updateConfig(cfg)
        if (cfg.enabled && cfg.reactToSettingChanges) {
            val parts = changeSummary.split("->", limit = 2)
            val label = parts.getOrNull(0)?.trim().orEmpty().ifBlank { "Setting" }
            val value = parts.getOrNull(1)?.trim().orEmpty().ifBlank { changeSummary }
            val brainDirective = engine.onSettingChanged(
                nowMs = System.currentTimeMillis(),
                settingLabel = label,
                newValueLabel = value,
                ctx = buildAdvanceBrainContext(),
                persona = currentAdvanceBrainPersona(),
                memory = store.current()
            )
            if (brainDirective != null) {
                addLog("ADV_BRAIN", "Setting reaction: ${brainDirective.signalSummary}")
                liveClient.sendGuaranteedSpokenDirective(brainDirective.promptText)
                return
            }
        }
        val directive = com.venomai.free.brain.LiveSettingsReactionEngine.buildInstantReactionPrompt(changeSummary)
        addLog("LIVE_REACT", "Instant setting reaction: $changeSummary")
        liveClient.sendGuaranteedSpokenDirective(directive)
    }


    fun skipUpdateForNow() {
        val cur = _uiState.value.updateState as? UpdateUiState.UpdateRequired ?: return
        _uiState.update {
            it.copy(
                updateState = cur.copy(isBackgroundMode = true),
                snackbarMessage = "Update postponed. You can download it later from Settings -> Updates."
            )
        }
    }

    fun continueUpdateDownloadInBackground() {
        val cur = _uiState.value.updateState as? UpdateUiState.UpdateRequired ?: return
        _uiState.update {
            it.copy(
                updateState = cur.copy(isBackgroundMode = true),
                snackbarMessage = "Downloading update in the background. Check your notifications for live progress."
            )
        }
    }

    fun checkForUpdates(silent: Boolean = false) {
        viewModelScope.launch {
            if (!silent) _uiState.update { it.copy(updateState = UpdateUiState.Checking) }
            val result = updateManager.checkLatestRelease()
            result.onSuccess { release ->
                if (release != null) {
                    addLog("UPDATE", "New release found: ${release.tagName}")
                    val curState = _uiState.value.updateState
                    val keepBackground = curState is UpdateUiState.UpdateRequired &&
                        curState.release.tagName == release.tagName &&
                        curState.isBackgroundMode
                    _uiState.update {
                        it.copy(
                            updateState = UpdateUiState.UpdateRequired(
                                currentVersion = updateManager.currentCleanVersion(),
                                release = release,
                                isBackgroundMode = keepBackground
                            ),
                            snackbarMessage = "New update ${release.tagName} available!"
                        )
                    }
                    val autoUpdateNoConfirm = _uiState.value.settings.autoUpdateWithoutConfirmation
                    if (autoUpdateNoConfirm) {
                        if (lastAnnouncedUpdateTag != release.tagName) {
                            lastAnnouncedUpdateTag = release.tagName
                            val autoPrompt =
                                "System notice: Venom A.I. ka naya update version ${release.versionName} mil gaya hai aur Auto-Update ON hai. " +
                                    "Speak 1 short friendly Hinglish sentence telling the user that automatic download and install is starting now without waiting for confirmation."
                            if (isLiveSessionActive(_uiState.value.connectionState)) {
                                liveClient.sendGuaranteedSpokenDirective(autoPrompt)
                            } else {
                                announceUpdateWithGeminiVoice(autoPrompt)
                            }
                        }
                        startForcedUpdateDownload()
                    } else if (lastAnnouncedUpdateTag != release.tagName) {
                        lastAnnouncedUpdateTag = release.tagName
                        val shortNotes = release.releaseNotes.replace("\n", " ").trim().take(180)
                        val geminiUpdatePrompt =
                            "System notice: Venom A.I. (pronounced 'Venom ए-आई', clearly saying A and I separately) ka naya update version ${release.versionName} (${release.tagName}) aa gaya hai. " +
                                (if (shortNotes.isNotBlank()) "Highlights: $shortNotes. " else "") +
                                "Speak a warm 2-sentence Hindi/Hinglish voice announcement telling the user about Venom A.I. version ${release.versionName} and its key update, and explicitly ask for their confirmation: 'Kya main abhi automatic download aur install start kar doon, ya aap baad mein download karna chahenge?' Wait for user confirmation before downloading."
                        if (isLiveSessionActive(_uiState.value.connectionState)) {
                            liveClient.sendGuaranteedSpokenDirective(geminiUpdatePrompt)
                        } else {
                            announceUpdateWithGeminiVoice(geminiUpdatePrompt)
                        }
                    }
                } else if (!silent) {
                    _uiState.update {
                        it.copy(
                            updateState = UpdateUiState.UpToDate(updateManager.currentCleanVersion()),
                            snackbarMessage = "Venom Ai v${updateManager.currentCleanVersion()} is up to date."
                        )
                    }
                }
            }.onFailure { err ->
                if (!silent) {
                    _uiState.update {
                        it.copy(updateState = UpdateUiState.CheckError(err.localizedMessage ?: "Unable to reach GitHub Releases."))
                    }
                }
            }
        }
    }

    fun startForcedUpdateDownload() {
        val current = _uiState.value.updateState as? UpdateUiState.UpdateRequired ?: return
        if (current.isDownloading) return
        viewModelScope.launch {
            _uiState.update {
                it.copy(updateState = current.copy(isDownloading = true, progressPercent = 0, downloadedBytes = 0L, errorMessage = null))
            }
            val downloadResult = updateManager.downloadApk(current.release) { pct, downloaded, total, speed ->
                _uiState.update { state ->
                    val upd = state.updateState as? UpdateUiState.UpdateRequired ?: return@update state
                    state.copy(
                        updateState = upd.copy(
                            isDownloading = pct < 100,
                            progressPercent = pct,
                            downloadedBytes = downloaded,
                            totalBytes = total,
                            speedBytesPerSec = speed
                        )
                    )
                }
            }
            downloadResult.onSuccess { apkFile ->
                val actualBytes = apkFile.length()
                _uiState.update { state ->
                    val upd = state.updateState as? UpdateUiState.UpdateRequired ?: return@update state
                    state.copy(
                        updateState = upd.copy(
                            isDownloading = false,
                            progressPercent = 100,
                            downloadedBytes = actualBytes,
                            totalBytes = actualBytes.takeIf { it > 0L } ?: upd.totalBytes,
                            downloadedApkPath = apkFile.absolutePath,
                            errorMessage = null
                        )
                    )
                }
                if (isLiveSessionActive(_uiState.value.connectionState)) {
                    liveClient.sendGuaranteedSpokenDirective(
                        "System notice: Venom A.I. update download 100% complete ho gaya hai aur installer open ho raha hai. Tell the user in 1 short friendly sentence that the update is ready to install."
                    )
                }
                installDownloadedUpdate()
            }.onFailure { err ->
                _uiState.update { state ->
                    val upd = state.updateState as? UpdateUiState.UpdateRequired ?: return@update state
                    state.copy(updateState = upd.copy(isDownloading = false, errorMessage = err.localizedMessage ?: "Download failed."))
                }
            }
        }
    }

    fun installDownloadedUpdate() {
        val current = _uiState.value.updateState as? UpdateUiState.UpdateRequired ?: return
        val path = current.downloadedApkPath ?: return
        val apkFile = File(path)
        if (!apkFile.exists()) {
            startForcedUpdateDownload()
            return
        }
        val apkInfo = updateManager.inspectDownloadedApk(apkFile)
        val currentVersion = updateManager.currentCleanVersion()
        val currentCode = BuildConfig.VERSION_CODE.toLong()
        if (apkInfo != null) {
            val isApkNewer = GitHubUpdateManager.isNewerVersion(apkInfo.versionName, currentVersion) ||
                apkInfo.versionCode > currentCode
            if (!isApkNewer) {
                apkFile.delete()
                addLog(
                    "UPDATE",
                    "Blocked update loop: release ${current.release.tagName} has APK v${apkInfo.versionName} (code ${apkInfo.versionCode}), already on v$currentVersion (code $currentCode)."
                )
                _uiState.update {
                    it.copy(
                        updateState = UpdateUiState.UpToDate(currentVersion),
                        snackbarMessage = "Already on v$currentVersion — skipped mismatched release APK."
                    )
                }
                return
            }
        }
        if (!updateManager.canInstallPackages()) {
            _uiState.update { it.copy(showInstallPermissionDialog = true) }
            return
        }
        if (_uiState.value.settings.autoInstallViaAccessibility &&
            com.venomai.free.data.tools.VenomAccessibilityService.isRunning()
        ) {
            com.venomai.free.data.tools.VenomAccessibilityService.armSelfUpdateAutoInstall(15_000L)
        }
        if (!updateManager.launchApkInstaller(apkFile)) {
            _uiState.update { state ->
                val upd = state.updateState as? UpdateUiState.UpdateRequired ?: return@update state
                state.copy(updateState = upd.copy(errorMessage = "Could not open Android package installer."))
            }
        }
    }

    fun dismissApiKeyDialog() = _uiState.update { it.copy(showApiKeyMissingDialog = false) }
    fun requestClearChat() = _uiState.update { it.copy(showClearChatDialog = true) }
    fun dismissClearChatDialog() = _uiState.update { it.copy(showClearChatDialog = false) }
    fun startNewChatSession() {
        val currentMessages = _uiState.value.transcripts
        val finishingSessionId = _activeChatSessionId.value
        if (currentMessages.isNotEmpty()) {
            _chatSessions.value = chatSessionStore.saveOrUpdateSession(
                sessionId = finishingSessionId,
                messages = currentMessages
            )
            triggerSessionInsightExtraction(finishingSessionId, currentMessages, immediate = true)
        }
        val newId = UUID.randomUUID().toString()
        chatSessionStore.setActiveSessionId(newId)
        _activeChatSessionId.value = newId
        conversationContext.clear()
        lastActiveChatImages = emptyList()
        lastActiveChatImagesAtMs = 0L
        storage.clearTranscripts()
        pendingUserTranscript.clear()
        pendingModelTranscript.clear()
        _uiState.update {
            it.copy(
                currentScreen = AppScreen.Main,
                activeTab = MainTab.CHAT,
                transcripts = emptyList(),
                liveInputPreview = "",
                liveOutputPreview = "",
                snackbarMessage = if (currentMessages.isNotEmpty()) {
                    "New chat session started — pichhli chat local history mein save ho gayi."
                } else {
                    "New chat session ready."
                }
            )
        }
    }

    fun openChatSession(sessionId: String) {
        val currentMessages = _uiState.value.transcripts
        val prevSessionId = _activeChatSessionId.value
        if (currentMessages.isNotEmpty() && prevSessionId != sessionId) {
            _chatSessions.value = chatSessionStore.saveOrUpdateSession(
                sessionId = prevSessionId,
                messages = currentMessages
            )
            triggerSessionInsightExtraction(prevSessionId, currentMessages, immediate = true)
        }
        val target = chatSessionStore.getSession(sessionId) ?: return
        chatSessionStore.setActiveSessionId(target.id)
        _activeChatSessionId.value = target.id
        storage.saveTranscripts(target.messages)
        conversationContext.clear()
        target.messages.takeLast(MAX_CONTEXT_MESSAGES).forEach { m ->
            when (m.role) {
                TranscriptRole.USER -> if (m.text.isNotBlank()) pushConversationContext("User: ${m.text.trim()}")
                TranscriptRole.VENOM -> if (m.text.isNotBlank()) pushConversationContext("Assistant: ${m.text.trim()}")
                else -> Unit
            }
        }
        pendingUserTranscript.clear()
        pendingModelTranscript.clear()
        _uiState.update {
            it.copy(
                currentScreen = AppScreen.Main,
                activeTab = MainTab.CHAT,
                transcripts = target.messages,
                liveInputPreview = "",
                liveOutputPreview = "",
                snackbarMessage = "Resumed: ${target.title}"
            )
        }
    }

    fun renameChatSession(sessionId: String, newTitle: String) {
        _chatSessions.value = chatSessionStore.renameSession(sessionId, newTitle)
        showSnackbar("Session renamed.")
    }

    fun deleteChatSession(sessionId: String) {
        _chatSessions.value = chatSessionStore.deleteSession(sessionId)
        if (_activeChatSessionId.value == sessionId) {
            val freshId = UUID.randomUUID().toString()
            chatSessionStore.setActiveSessionId(freshId)
            _activeChatSessionId.value = freshId
            conversationContext.clear()
            storage.clearTranscripts()
            _uiState.update {
                it.copy(
                    transcripts = emptyList(),
                    liveInputPreview = "",
                    liveOutputPreview = ""
                )
            }
        }
        showSnackbar("Chat session deleted.")
    }

    fun confirmClearChat() {
        conversationContext.clear()
        lastActiveChatImages = emptyList()
        lastActiveChatImagesAtMs = 0L
        storage.clearTranscripts()
        runCatching {
            val attDir = java.io.File(getApplication<Application>().filesDir, "chat_attachments")
            if (attDir.exists()) attDir.deleteRecursively()
        }
        pendingUserTranscript.clear()
        pendingModelTranscript.clear()
        _uiState.update {
            it.copy(
                transcripts = emptyList(),
                liveInputPreview = "",
                liveOutputPreview = "",
                showClearChatDialog = false,
                snackbarMessage = "Chat cleared."
            )
        }
    }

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

    private fun stopAudioAndService() {
        liveClient.isVideoStreamingAllowed = false
        latestCameraFrameJpeg = null
        if (_uiState.value.isLiveCameraEnabled) {
            _uiState.update { it.copy(isLiveCameraEnabled = false) }
        }
        playbackController.endSession()
        audioEngine.stop()
        val settings = _uiState.value.settings
        val shouldKeepWakeWordInApp = settings.wakeWordEnabled && !isClearingViewModel
        val shouldKeepBgWakeService = settings.wakeWordEnabled && settings.wakeWordBackgroundEnabled
        if (shouldKeepWakeWordInApp) {
            resumeWakeWordIfEligible()
        } else if (shouldKeepBgWakeService) {
            LiveSessionService.stop(appContext)
            com.venomai.free.data.wakeword.WakeWordForegroundService.startOrResume(appContext)
        } else {
            syncBackgroundGuardianService()
        }
    }

    private fun nextLiveFallbackModel(currentModelId: String, googleSearchDisabled: Boolean): String? {
        val triedSnapshot = synchronized(triedLiveFallbackModels) { triedLiveFallbackModels.toSet() }
        return resolveNextLiveFallbackModel(
            currentModelId = currentModelId,
            googleSearchDisabled = googleSearchDisabled,
            triedFallbackModels = triedSnapshot
        )
    }

    companion object {
        private const val MAX_CONTEXT_MESSAGES = 80
        private const val MAX_AUTO_RETRIES = 2
        const val COMPAT_LIVE_FALLBACK_MODEL = "gemini-2.5-flash-native-audio-preview-12-2025"
        val LIVE_FALLBACK_CHAIN = listOf(
            "gemini-2.5-flash-native-audio-preview-12-2025",
            "gemini-3.1-flash-live-preview"
        )

        fun resolveNextLiveFallbackModel(
            currentModelId: String,
            googleSearchDisabled: Boolean,
            triedFallbackModels: Set<String>
        ): String? {
            if (!googleSearchDisabled && currentModelId in LIVE_FALLBACK_CHAIN && currentModelId !in triedFallbackModels) {
                return currentModelId
            }
            return LIVE_FALLBACK_CHAIN.firstOrNull { candidate ->
                candidate != currentModelId && candidate !in triedFallbackModels
            }
        }
        private const val NOTIF_WEBSITE_ID = 4101
        private const val NOTIF_ANDROID_ID = 4102
    }

    private fun syncFreeVoiceUsageFromCloud() {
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

    private fun pushFreeVoiceUsageToCloud(
        secondsUsed: Int,
        gfSecondsUsed: Int = storage.loadDailyGirlfriendSecondsUsed()
    ) {
        val today = LocalDate.now().toString()
        val deviceHash = storage.getPermanentDeviceQuotaHash()
        val activeEpoch = storage.loadAppliedQuotaEpoch()
        rtdbRepository.pushFreeVoiceUsage(deviceHash, today, secondsUsed, gfSecondsUsed, activeEpoch)
    }

    private fun startFreeVoiceUsageTickerIfNeeded() {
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

    fun onAppBackgrounded() {
        appBackgroundedAtMs = System.currentTimeMillis()
        if (isLiveSessionActive(_uiState.value.connectionState)) {
            val activeModel = liveFallbackModelOverride ?: _uiState.value.settings.modelId
            LiveSessionService.start(
                appContext,
                isMuted = _uiState.value.isMuted,
                status = if (_uiState.value.isMuted) "Microphone muted" else "Listening on $activeModel"
            )
        } else {
            syncBackgroundGuardianService()
        }
    }

    fun onAppReopenedFromBackground() {
        if (_uiState.value.dismissedAnnouncementKeys.isNotEmpty()) {
            _uiState.update { it.copy(dismissedAnnouncementKeys = emptySet()) }
        }
        val lockCfg = _appLockConfig.value
        unlockedSectionsInSession.clear()
        if (appLockStore.shouldRelock(appBackgroundedAtMs, lockCfg)) {
            _isDecoyModeActive.value = false
            _isAppLocked.value = true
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

    fun bypassMaintenanceForSession() {
        val state = _uiState.value
        if (!state.licenseState.isOwnerMasterBypass()) {
            _uiState.update { it.copy(snackbarMessage = "Owner Master Key required to bypass maintenance.") }
            return
        }
        val ts = state.rtdbState.snapshot.maintenance.updatedAtMs
        _uiState.update {
            it.copy(
                bypassedMaintenanceUpdatedAtMs = ts,
                snackbarMessage = "Owner maintenance bypass enabled for this maintenance window."
            )
        }
    }

    private fun initializeGoogleAuthSession() {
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

    private fun onUserAuthenticated(user: com.venomai.free.auth.VenomAuthUser) {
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

            // 1A. Verified Master Admin Auto-Unlock (Zero License Key Required + RTDB Sync)
            if (com.venomai.free.auth.MasterAdminConfig.isVerifiedMasterAdmin(user)) {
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

    private fun syncCurrentAuthUserToRtdb(licenseOverride: CustomerLicenseState? = null) {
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

    private suspend fun executeAdminTool(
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

    private fun attachActiveLicenseListener(rawKey: String) {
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

    private fun registerFaceGuardLiveVoiceBridge() {
        com.venomai.free.facelock.FaceGuardVoiceAnnouncer.registerLiveVoiceHandler { directive ->
            if (liveClient.isConnected()) {
                liveClient.sendGuaranteedSpokenDirective(directive)
                addLog("FACE_GUARD", "Spoken via active Gemini Live voice")
                true
            } else {
                val currentSettings = _uiState.value.settings
                if (currentSettings.hasApiKey) {
                    pendingVoicePreviewPrompt = directive
                    val conn = _uiState.value.connectionState
                    if (conn != LiveConnectionState.CONNECTING && conn != LiveConnectionState.RECONNECTING) {
                        viewModelScope.launch {
                            addLog("FACE_GUARD", "Auto-connecting Gemini Live for Face Guard voice alert...")
                            connectLiveWithState(settings = currentSettings)
                        }
                    }
                    true
                } else {
                    addLog("FACE_GUARD", "Gemini Live API key missing — Face Guard voice alert queued")
                    false
                }
            }
        }
    }

    private fun syncAudioEngineOwnerGate() {
        val state = _uiState.value
        val entitlements = state.currentEntitlements()
        val effectiveConfig = if (entitlements.ownerVoiceIdAllowed) {
            state.ownerVoiceConfig
        } else {
            state.ownerVoiceConfig.copy(ownerLockEnabled = false)
        }
        audioEngine.updateOwnerVoiceGate(effectiveConfig, state.enrolledOwners)
    }

    fun updateOwnerVoiceConfig(config: OwnerVoiceConfig) {
        val owners = _uiState.value.enrolledOwners
        val safeConfig = if (owners.isEmpty() && config.ownerLockEnabled) {
            config.copy(ownerLockEnabled = false)
        } else {
            config
        }
        ownerVoiceStore.saveConfig(safeConfig)
        _uiState.update { it.copy(ownerVoiceConfig = safeConfig) }
        syncAudioEngineOwnerGate()
        addLog("VOICE_ID", "Updated Owner Voice config: lock=${safeConfig.ownerLockEnabled}, strictness=${safeConfig.strictness.id}")
    }

    fun saveEnrolledOwner(profile: OwnerVoiceProfile, autoEnableLock: Boolean = true) {
        val updatedOwners = ownerVoiceStore.upsertOwner(profile)
        var updatedConfig = _uiState.value.ownerVoiceConfig
        if (autoEnableLock && _uiState.value.currentEntitlements().ownerVoiceIdAllowed && !updatedConfig.ownerLockEnabled) {
            updatedConfig = updatedConfig.copy(ownerLockEnabled = true, temporaryPauseUntilMs = 0L)
            ownerVoiceStore.saveConfig(updatedConfig)
        }
        _uiState.update {
            it.copy(
                enrolledOwners = updatedOwners,
                ownerVoiceConfig = updatedConfig,
                snackbarMessage = "${profile.name} voiceprint saved (${profile.qualityScorePercent}% quality)."
            )
        }
        syncAudioEngineOwnerGate()
        addLog("VOICE_ID", "Saved Owner voiceprint '${profile.name}' (lang=${profile.languageCode}, quality=${profile.qualityScorePercent}%)")
    }

    fun resetOwnerAdaptation(ownerId: String) {
        val updatedOwners = ownerVoiceStore.resetAdaptation(ownerId)
        _uiState.update {
            it.copy(
                enrolledOwners = updatedOwners,
                snackbarMessage = "Owner voiceprint reset to original enrollment."
            )
        }
        syncAudioEngineOwnerGate()
        addLog("VOICE_ID", "Reset adaptation for owner ($ownerId)")
    }

    fun deleteEnrolledOwner(ownerId: String) {
        val updatedOwners = ownerVoiceStore.deleteOwner(ownerId)
        val updatedConfig = ownerVoiceStore.loadConfig()
        _uiState.update {
            it.copy(
                enrolledOwners = updatedOwners,
                ownerVoiceConfig = updatedConfig,
                snackbarMessage = if (updatedOwners.isEmpty()) "All owners removed — Owner Lock turned OFF." else "Owner voiceprint deleted."
            )
        }
        syncAudioEngineOwnerGate()
        addLog("VOICE_ID", "Deleted Owner voiceprint ($ownerId); remaining=${updatedOwners.size}")
    }

    fun pauseOwnerVoiceLock15Min() {
        val updated = ownerVoiceStore.pauseForMinutes(15)
        _uiState.update {
            it.copy(
                ownerVoiceConfig = updated,
                snackbarMessage = "Owner Voice Lock paused for 15 minutes."
            )
        }
        syncAudioEngineOwnerGate()
        addLog("VOICE_ID", "Owner Voice Lock paused for 15 minutes")
    }

    fun resumeOwnerVoiceLock() {
        val updated = ownerVoiceStore.resumeLock()
        _uiState.update {
            it.copy(
                ownerVoiceConfig = updated,
                snackbarMessage = "Owner Voice Lock resumed."
            )
        }
        syncAudioEngineOwnerGate()
        addLog("VOICE_ID", "Owner Voice Lock resumed")
    }

    fun pauseLiveMicForVoiceEnrollment() {
        val state = _uiState.value.connectionState
        if (state != LiveConnectionState.IDLE && state != LiveConnectionState.ERROR) {
            stopLiveSession()
        }
        runCatching {
            com.venomai.free.data.wakeword.WakeWordForegroundService.pauseForLive(getApplication())
        }
    }


    fun setAppDarkMode(enabled: Boolean) {
        notifyInstantLiveSettingChange("App Dark Mode turned ${if (enabled) "ON" else "OFF"}")
        storage.saveAppDarkMode(enabled)
        _uiState.update { it.copy(appDarkMode = enabled) }
    }

    fun setReadingModeEnabled(enabled: Boolean) {
        notifyInstantLiveSettingChange("Reading Mode turned ${if (enabled) "ON" else "OFF"}")
        storage.saveReadingModeEnabled(enabled)
        _uiState.update { it.copy(readingModeEnabled = enabled) }
    }

    fun updateUltraBatterySaverConfig(config: com.venomai.free.data.model.UltraBatterySaverConfig) {
        notifyInstantLiveSettingChange("Ultra Battery Saver updated (enabled=${config.enabled})")
        val safe = config.copy(autoThresholdPercent = config.clampedThreshold())
        storage.saveUltraBatterySaverConfig(safe)
        _uiState.update { it.copy(ultraBatterySaver = safe) }
    }

    private fun registerBatteryMonitorReceiver() {
        if (batteryReceiver != null) return
        val receiver = object : android.content.BroadcastReceiver() {
            override fun onReceive(context: android.content.Context?, intent: android.content.Intent?) {
                if (intent == null) return
                val level = intent.getIntExtra(android.os.BatteryManager.EXTRA_LEVEL, -1)
                val scale = intent.getIntExtra(android.os.BatteryManager.EXTRA_SCALE, 100)
                val status = intent.getIntExtra(android.os.BatteryManager.EXTRA_STATUS, -1)
                if (level < 0 || scale <= 0) return
                val pct = ((level * 100f) / scale).toInt().coerceIn(0, 100)
                val charging = status == android.os.BatteryManager.BATTERY_STATUS_CHARGING ||
                    status == android.os.BatteryManager.BATTERY_STATUS_FULL

                val state = _uiState.value
                val cfg = state.ultraBatterySaver
                val threshold = cfg.clampedThreshold()
                var nextCfg = cfg
                var nextAlertAtMs = state.lastBatteryAlertAtMs
                var snackbarNotice: String? = null

                if (!charging && pct in 1..threshold) {
                    if (!cfg.enabled) {
                        nextCfg = cfg.copy(enabled = true)
                        storage.saveUltraBatterySaverConfig(nextCfg)
                    }
                    val now = System.currentTimeMillis()
                    if ((cfg.autoVoiceAlert || cfg.chargerReminderEnabled) && now - state.lastBatteryAlertAtMs > 15 * 60_000L) {
                        nextAlertAtMs = now
                        val alertMsg = "Battery is at $pct% (threshold $threshold%). Ultra Battery Saver is ON — please plug in your charger."
                        snackbarNotice = alertMsg
                        if (cfg.autoVoiceAlert && isLiveSessionActive(state.connectionState)) {
                            liveClient.sendTextMessage(
                                "Proactively alert the user in their preferred language: Battery is low at $pct% and Ultra Battery Saver is now active. Remind them to plug in their charger."
                            )
                        }
                    }
                }

                _uiState.update {
                    it.copy(
                        batteryLevelPercent = pct,
                        isBatteryCharging = charging,
                        ultraBatterySaver = nextCfg,
                        lastBatteryAlertAtMs = nextAlertAtMs,
                        snackbarMessage = snackbarNotice ?: it.snackbarMessage
                    )
                }
            }
        }
        batteryReceiver = receiver
        runCatching {
            androidx.core.content.ContextCompat.registerReceiver(
                appContext,
                receiver,
                android.content.IntentFilter(android.content.Intent.ACTION_BATTERY_CHANGED),
                androidx.core.content.ContextCompat.RECEIVER_NOT_EXPORTED
            )
        }
    }

    private fun unregisterBatteryMonitorReceiver() {
        val r = batteryReceiver ?: return
        batteryReceiver = null
        runCatching { appContext.unregisterReceiver(r) }
    }


    private fun hasRecordAudioPermission(): Boolean =
        androidx.core.content.ContextCompat.checkSelfPermission(
            appContext,
            android.Manifest.permission.RECORD_AUDIO
        ) == android.content.pm.PackageManager.PERMISSION_GRANTED

    private fun isInternetConnected(): Boolean = runCatching {
        val cm = appContext.getSystemService(android.content.Context.CONNECTIVITY_SERVICE)
            as? android.net.ConnectivityManager ?: return@runCatching false
        val network = cm.activeNetwork ?: return@runCatching false
        val caps = cm.getNetworkCapabilities(network) ?: return@runCatching false
        caps.hasCapability(android.net.NetworkCapabilities.NET_CAPABILITY_INTERNET) &&
            caps.hasCapability(android.net.NetworkCapabilities.NET_CAPABILITY_VALIDATED)
    }.getOrDefault(false)

    private fun stopUpdateVoiceAnnouncement() {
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
    private fun announceUpdateWithGeminiVoice(prompt: String) {
        val state = _uiState.value
        val settings = state.settings
        if (prompt.isBlank() || settings.apiKey.isBlank() || !isInternetConnected()) return
        if (isLiveSessionActive(state.connectionState) || isClearingViewModel) return

        stopUpdateVoiceAnnouncement()

        val track = runCatching {
            val minBuf = android.media.AudioTrack.getMinBufferSize(
                LiveAudioEngine.OUTPUT_SAMPLE_RATE,
                android.media.AudioFormat.CHANNEL_OUT_MONO,
                android.media.AudioFormat.ENCODING_PCM_16BIT
            ).coerceAtLeast(4800)
            android.media.AudioTrack.Builder()
                .setAudioAttributes(
                    android.media.AudioAttributes.Builder()
                        .setUsage(android.media.AudioAttributes.USAGE_MEDIA)
                        .setContentType(android.media.AudioAttributes.CONTENT_TYPE_SPEECH)
                        .build()
                )
                .setAudioFormat(
                    android.media.AudioFormat.Builder()
                        .setEncoding(android.media.AudioFormat.ENCODING_PCM_16BIT)
                        .setSampleRate(LiveAudioEngine.OUTPUT_SAMPLE_RATE)
                        .setChannelMask(android.media.AudioFormat.CHANNEL_OUT_MONO)
                        .build()
                )
                .setBufferSizeInBytes(minBuf * 4)
                .setTransferMode(android.media.AudioTrack.MODE_STREAM)
                .build()
                .apply { play() }
        }.getOrNull() ?: return

        synchronized(updateAnnounceAudioLock) {
            updateAnnounceTrack = track
        }

        val audioQueue = java.util.concurrent.LinkedBlockingQueue<ByteArray>()
        val turnCompleteFlag = java.util.concurrent.atomic.AtomicBoolean(false)
        val totalFramesWritten = java.util.concurrent.atomic.AtomicLong(0L)

        updateAnnouncePlaybackJob = viewModelScope.launch(kotlinx.coroutines.Dispatchers.IO) {
            try {
                while (true) {
                    val chunk = audioQueue.poll(120L, java.util.concurrent.TimeUnit.MILLISECONDS)
                    if (chunk != null) {
                        val written = synchronized(updateAnnounceAudioLock) {
                            val activeTrack = updateAnnounceTrack ?: return@synchronized -1
                            runCatching {
                                activeTrack.write(chunk, 0, chunk.size, android.media.AudioTrack.WRITE_BLOCKING)
                            }.getOrDefault(-1)
                        }
                        if (written > 0) {
                            totalFramesWritten.addAndGet((written / 2).toLong())
                        }
                    } else if (turnCompleteFlag.get()) {
                        val writtenFrames = totalFramesWritten.get()
                        if (writtenFrames > 0L) {
                            val deadlineMs = System.currentTimeMillis() + 18_000L
                            while (System.currentTimeMillis() < deadlineMs) {
                                val headPos = synchronized(updateAnnounceAudioLock) {
                                    runCatching { updateAnnounceTrack?.playbackHeadPosition?.toLong() ?: writtenFrames }
                                        .getOrDefault(writtenFrames)
                                }
                                val remainingFrames = (writtenFrames - headPos).coerceAtLeast(0L)
                                if (remainingFrames <= 0L) break
                                val stepWait = ((remainingFrames * 1000L) / LiveAudioEngine.OUTPUT_SAMPLE_RATE).coerceIn(80L, 400L)
                                kotlinx.coroutines.delay(stepWait)
                            }
                            kotlinx.coroutines.delay(500L)
                        }
                        break
                    }
                }
            } finally {
                viewModelScope.launch { stopUpdateVoiceAnnouncement() }
            }
        }

        val announcer = GeminiLiveClient(object : GeminiLiveClient.Listener {
            override fun onSetupComplete(sessionId: Long, handshakeLatencyMs: Long) {
                updateAnnounceClient?.sendTextMessage(prompt)
            }

            override fun onAudioChunkReceived(
                sessionId: Long,
                responseId: String,
                chunkIndex: Int,
                pcmBytes: ByteArray
            ) {
                if (pcmBytes.isNotEmpty()) {
                    audioQueue.offer(pcmBytes)
                }
            }

            override fun onInputTranscription(text: String) {}
            override fun onOutputTranscription(text: String) {}
            override fun onModelTextPart(text: String) {}
            override fun onToolCalls(calls: List<LiveFunctionCall>) {}
            override fun onInterrupted(sessionId: Long, responseId: String?) {}

            override fun onTurnComplete(sessionId: Long, responseId: String?) {
                turnCompleteFlag.set(true)
            }

            override fun onDisconnected(code: Int, reason: String) {
                turnCompleteFlag.set(true)
            }

            override fun onError(message: String) {
                addLog("UPDATE_VOICE", "Gemini update announcement skipped: $message")
                stopUpdateVoiceAnnouncement()
            }
        })

        updateAnnounceClient = announcer
        updateAnnounceTimeoutJob = viewModelScope.launch {
            kotlinx.coroutines.delay(75_000L)
            stopUpdateVoiceAnnouncement()
        }

        announcer.connect(
            settings = settings,
            memories = emptyList(),
            userProfile = state.userProfile,
            customInstructions = state.customInstructions,
            girlfriendMode = state.girlfriendMode,
            licenseState = state.licenseState,
            freePlanPolicy = state.rtdbState.snapshot.freePlanPolicy,
            featureFlags = state.rtdbState.snapshot.featureFlags,
            includeGoogleSearch = false
        )
    }

    fun refreshVoskModelStatus(autoStartIfEnabled: Boolean = false) {
        viewModelScope.launch {
            _uiState.update {
                it.copy(
                    wakeWord = it.wakeWord.copy(
                        modelHealth = com.venomai.free.data.wakeword.VoskModelHealth.EXTRACTING,
                        modelMessage = "Checking vosk-model-small-en-in-0.4..."
                    )
                )
            }
            val res = com.venomai.free.data.wakeword.VoskModelManager.ensureModelReady(appContext)
            cachedVoskModelDir = res.modelDir
            _uiState.update {
                it.copy(
                    wakeWord = it.wakeWord.copy(
                        modelHealth = res.health,
                        modelPath = res.modelDir?.absolutePath.orEmpty(),
                        modelSource = res.source,
                        modelSizeMb = res.sizeMb,
                        modelMessage = res.message
                    )
                )
            }
            addLog("WAKE", "Model check: ${res.health.label} — ${res.message}")
            if (autoStartIfEnabled && res.health == com.venomai.free.data.wakeword.VoskModelHealth.READY && _uiState.value.settings.wakeWordEnabled) {
                resumeWakeWordIfEligible()
            }
        }
    }

    fun importVoskModelFromFolder(treeUri: android.net.Uri) {
        viewModelScope.launch {
            _uiState.update {
                it.copy(
                    wakeWord = it.wakeWord.copy(
                        modelHealth = com.venomai.free.data.wakeword.VoskModelHealth.EXTRACTING,
                        modelMessage = "Copying vosk-model-small-en-in-0.4 into app storage..."
                    )
                )
            }
            val res = com.venomai.free.data.wakeword.VoskModelManager.importModelFromTreeUri(appContext, treeUri)
            cachedVoskModelDir = res.modelDir
            _uiState.update {
                it.copy(
                    wakeWord = it.wakeWord.copy(
                        modelHealth = res.health,
                        modelPath = res.modelDir?.absolutePath.orEmpty(),
                        modelSource = res.source,
                        modelSizeMb = res.sizeMb,
                        modelMessage = res.message
                    ),
                    snackbarMessage = res.message
                )
            }
            if (res.health == com.venomai.free.data.wakeword.VoskModelHealth.READY && _uiState.value.settings.wakeWordEnabled) {
                resumeWakeWordIfEligible()
            }
        }
    }

    fun importVoskModelFromZip(zipUri: android.net.Uri) {
        viewModelScope.launch {
            _uiState.update {
                it.copy(
                    wakeWord = it.wakeWord.copy(
                        modelHealth = com.venomai.free.data.wakeword.VoskModelHealth.EXTRACTING,
                        modelMessage = "Extracting Vosk model ZIP into app storage..."
                    )
                )
            }
            val res = com.venomai.free.data.wakeword.VoskModelManager.importModelFromZipUri(appContext, zipUri)
            cachedVoskModelDir = res.modelDir
            _uiState.update {
                it.copy(
                    wakeWord = it.wakeWord.copy(
                        modelHealth = res.health,
                        modelPath = res.modelDir?.absolutePath.orEmpty(),
                        modelSource = res.source,
                        modelSizeMb = res.sizeMb,
                        modelMessage = res.message
                    ),
                    snackbarMessage = res.message
                )
            }
            if (res.health == com.venomai.free.data.wakeword.VoskModelHealth.READY && _uiState.value.settings.wakeWordEnabled) {
                resumeWakeWordIfEligible()
            }
        }
    }


    fun downloadOfflineWakeWordModel(autoEnableAfter: Boolean = false) {
        if (isDownloadingVoskModel) return
        if (!isInternetConnected()) {
            val msg = "Connect to internet once to download the 36 MB offline voice engine."
            _uiState.update {
                it.copy(
                    wakeWord = it.wakeWord.copy(
                        modelHealth = com.venomai.free.data.wakeword.VoskModelHealth.MISSING,
                        modelMessage = msg,
                        downloadProgress = null
                    ),
                    snackbarMessage = msg
                )
            }
            if (autoEnableAfter) {
                updateSettings(msg) { it.copy(wakeWordEnabled = false) }
            }
            return
        }

        isDownloadingVoskModel = true
        viewModelScope.launch {
            try {
                _uiState.update {
                    it.copy(
                        wakeWord = it.wakeWord.copy(
                            modelHealth = com.venomai.free.data.wakeword.VoskModelHealth.DOWNLOADING,
                            modelMessage = "Starting one-time 36 MB offline voice engine download...",
                            downloadProgress = 1
                        )
                    )
                }
                val res = com.venomai.free.data.wakeword.VoskModelManager.downloadAndInstallOfficialModel(
                    context = appContext,
                    onProgress = { pct, statusText ->
                        _uiState.update {
                            it.copy(
                                wakeWord = it.wakeWord.copy(
                                    modelHealth = if (pct >= 92) {
                                        com.venomai.free.data.wakeword.VoskModelHealth.EXTRACTING
                                    } else {
                                        com.venomai.free.data.wakeword.VoskModelHealth.DOWNLOADING
                                    },
                                    modelMessage = statusText,
                                    downloadProgress = pct
                                )
                            )
                        }
                    }
                )
                cachedVoskModelDir = res.modelDir
                _uiState.update {
                    it.copy(
                        wakeWord = it.wakeWord.copy(
                            modelHealth = res.health,
                            modelPath = res.modelDir?.absolutePath.orEmpty(),
                            modelSource = res.source,
                            modelSizeMb = res.sizeMb,
                            modelMessage = res.message,
                            downloadProgress = null
                        ),
                        snackbarMessage = if (res.health == com.venomai.free.data.wakeword.VoskModelHealth.READY) {
                            "Offline voice engine ready! 'Hey Venom' now works 100% offline."
                        } else {
                            res.message
                        }
                    )
                }
                if (res.health == com.venomai.free.data.wakeword.VoskModelHealth.READY && (autoEnableAfter || _uiState.value.settings.wakeWordEnabled)) {
                    if (!_uiState.value.settings.wakeWordEnabled) {
                        updateSettings("Offline Wake Word ('Hey Venom') enabled.") { it.copy(wakeWordEnabled = true) }
                    }
                    resumeWakeWordIfEligible()
                } else if (autoEnableAfter) {
                    updateSettings(res.message) { it.copy(wakeWordEnabled = false) }
                }
            } finally {
                isDownloadingVoskModel = false
            }
        }
    }

    fun setWakeWordEnabled(enabled: Boolean) {
        notifyInstantLiveSettingChange("Hey Venom Wake Word turned ${if (enabled) "ON" else "OFF"}")
        if (!enabled) {
            updateSettings("Offline Wake Word ('Hey Venom') turned OFF.") { it.copy(wakeWordEnabled = false) }
            wakeWordEngine.shutdown()
            com.venomai.free.data.wakeword.WakeWordForegroundService.stop(appContext)
            if (!isLiveSessionActive(_uiState.value.connectionState)) {
                LiveSessionService.stop(appContext)
            }
            _uiState.update {
                it.copy(
                    wakeWord = it.wakeWord.copy(
                        listeningStatus = com.venomai.free.data.wakeword.WakeWordListeningStatus.OFF,
                        isTestingWakeWord = false
                    )
                )
            }
            return
        }

        if (!hasRecordAudioPermission()) {
            _uiState.update { it.copy(snackbarMessage = "Microphone permission is required for 'Hey Venom' wake word.") }
            return
        }

        updateSettings("Offline Wake Word ('Hey Venom') enabled.") { it.copy(wakeWordEnabled = true) }
        viewModelScope.launch {
            val dir = cachedVoskModelDir ?: com.venomai.free.data.wakeword.VoskModelManager.ensureModelReady(appContext).also { res ->
                cachedVoskModelDir = res.modelDir
                _uiState.update {
                    it.copy(
                        wakeWord = it.wakeWord.copy(
                            modelHealth = res.health,
                            modelPath = res.modelDir?.absolutePath.orEmpty(),
                            modelSource = res.source,
                            modelSizeMb = res.sizeMb,
                            modelMessage = res.message
                        )
                    )
                }
            }.modelDir

            if (dir == null) {
                downloadOfflineWakeWordModel(autoEnableAfter = true)
                return@launch
            }
            resumeWakeWordIfEligible()
        }
    }

    fun setWakeWordBackgroundEnabled(enabled: Boolean) {
        updateSettings(
            if (enabled) "24/7 Background Wake Word listening enabled." else "Background Wake Word disabled (app-only)."
        ) { it.copy(wakeWordBackgroundEnabled = enabled) }
        if (_uiState.value.settings.wakeWordEnabled && !isLiveSessionActive(_uiState.value.connectionState)) {
            if (enabled) {
                wakeWordEngine.stopListeningSync(com.venomai.free.data.wakeword.WakeWordListeningStatus.OFF)
                LiveSessionService.stop(appContext)
                com.venomai.free.data.wakeword.WakeWordForegroundService.startOrResume(appContext)
            } else {
                com.venomai.free.data.wakeword.WakeWordForegroundService.stop(appContext)
                resumeWakeWordIfEligible()
            }
        } else if (!enabled) {
            com.venomai.free.data.wakeword.WakeWordForegroundService.stop(appContext)
        }
    }

    fun startWakeWordTest() {
        if (!hasRecordAudioPermission()) {
            _uiState.update { it.copy(snackbarMessage = "Grant Microphone permission to test 'Hey Venom'.") }
            return
        }
        if (isLiveSessionActive(_uiState.value.connectionState)) {
            _uiState.update { it.copy(snackbarMessage = "Stop active Gemini Live call before testing Wake Word.") }
            return
        }
        viewModelScope.launch {
            val dir = cachedVoskModelDir ?: com.venomai.free.data.wakeword.VoskModelManager.ensureModelReady(appContext).let { res ->
                cachedVoskModelDir = res.modelDir
                _uiState.update {
                    it.copy(
                        wakeWord = it.wakeWord.copy(
                            modelHealth = res.health,
                            modelPath = res.modelDir?.absolutePath.orEmpty(),
                            modelSource = res.source,
                            modelSizeMb = res.sizeMb,
                            modelMessage = res.message
                        )
                    )
                }
                res.modelDir
            }
            if (dir == null) {
                _uiState.update { it.copy(snackbarMessage = "Vosk model not found. Import vosk-model-small-en-in-0.4 first.") }
                return@launch
            }
            com.venomai.free.data.wakeword.WakeWordForegroundService.pauseForLive(appContext)
            _uiState.update {
                it.copy(
                    wakeWord = it.wakeWord.copy(
                        isTestingWakeWord = true,
                        testStatusMessage = "Listening offline... Say 'Hey Venom' now!"
                    )
                )
            }
            wakeWordEngine.startListening(dir, isTest = true)
        }
    }

    fun stopWakeWordTest() {
        wakeWordEngine.stopListeningSync(com.venomai.free.data.wakeword.WakeWordListeningStatus.OFF)
        _uiState.update {
            it.copy(
                wakeWord = it.wakeWord.copy(
                    isTestingWakeWord = false,
                    testStatusMessage = ""
                )
            )
        }
        resumeWakeWordIfEligible()
    }

    private fun playWakeActivationBeep() {
        com.venomai.free.overlay.edge.EdgeVisionOverlayController.showIfVoiceTriggerEnabled(appContext, durationMs = 3500L)
        if (!_uiState.value.settings.wakeActivationSoundEnabled) return
        runCatching {
            val tg = android.media.ToneGenerator(android.media.AudioManager.STREAM_NOTIFICATION, 75)
            tg.startTone(android.media.ToneGenerator.TONE_PROP_BEEP, 130)
            viewModelScope.launch {
                delay(220L)
                runCatching { tg.release() }
            }
        }
    }

    private fun dismissWakeOverlayAndSuppress(stopSession: Boolean, reason: String) {
        wakeWordEngine.suppressWakeFor(com.venomai.free.data.wakeword.WakeWordMatcher.POST_CLOSE_SUPPRESS_MS)
        com.venomai.free.data.wakeword.WakeWordForegroundService.suppressRetrigger(appContext)
        com.venomai.free.data.wakeword.VenomOverlayController.dismiss(reason)
        if (stopSession && isLiveSessionActive(_uiState.value.connectionState)) {
            stopLiveSession()
        }
    }

    private fun showWakePopupOverlay(initialStatus: String) {
        val settings = _uiState.value.settings
        com.venomai.free.data.wakeword.VenomOverlayController.show(
            context = appContext,
            initialStatus = initialStatus,
            animate = settings.wakePopupAnimationEnabled,
            silenceTimeoutSec = settings.wakePopupSilenceTimeoutSec,
            onDismissed = { reason ->
                wakeWordEngine.suppressWakeFor(com.venomai.free.data.wakeword.WakeWordMatcher.POST_CLOSE_SUPPRESS_MS)
                if ((reason == "manual_close" || reason == "silence_timeout") &&
                    isLiveSessionActive(_uiState.value.connectionState)
                ) {
                    stopLiveSession()
                }
            }
        )
    }

    private fun setupAssistantAndOverlayBridge() {
        com.venomai.free.data.assistant.VenomAssistantBridge.onStartAssistantSession = { showOverlay, source ->
            viewModelScope.launch {
                addLog("ASSISTANT", "Triggered via $source (overlay=$showOverlay)")
                if (showOverlay) {
                    showWakePopupOverlay("I'm listening...")
                }
                if (!isLiveSessionActive(_uiState.value.connectionState)) {
                    startLiveSession()
                }
            }
        }
        com.venomai.free.data.assistant.VenomAssistantBridge.onStopAssistantSession = { reason ->
            viewModelScope.launch {
                addLog("ASSISTANT", "Stopped via $reason")
                dismissWakeOverlayAndSuppress(stopSession = true, reason = reason)
            }
        }
        viewModelScope.launch {
            var lastLabel = ""
            uiState.collect { st ->
                val active = isLiveSessionActive(st.connectionState)
                com.venomai.free.data.assistant.VenomAssistantBridge.sessionActiveFlag.set(
                    active || com.venomai.free.data.wakeword.VenomOverlayController.isShowing()
                )
                val label = when (st.connectionState) {
                    LiveConnectionState.SPEAKING -> "Venom is speaking..."
                    LiveConnectionState.THINKING, LiveConnectionState.CONNECTING -> "Thinking..."
                    LiveConnectionState.LISTENING, LiveConnectionState.INTERRUPTED -> "I'm listening..."
                    else -> ""
                }
                if (label.isNotEmpty() && label != lastLabel) {
                    lastLabel = label
                    com.venomai.free.data.wakeword.VenomOverlayController.updateStatus(label)
                    com.venomai.free.data.assistant.VenomAssistantBridge.notifyStatus(label)
                }
                if (active) {
                    val level = maxOf(st.inputAmplitude, st.outputAmplitude)
                    com.venomai.free.data.wakeword.VenomOverlayController.updateAudioLevel(level)
                    com.venomai.free.data.assistant.VenomAssistantBridge.notifyLevel(level)
                }
            }
        }
    }

    private fun pauseWakeWordForLiveSession() {
        val enabled = _uiState.value.settings.wakeWordEnabled
        if (wakeWordEngine.isListening() || enabled) {
            wakeWordEngine.stopListeningSync(
                if (enabled) {
                    com.venomai.free.data.wakeword.WakeWordListeningStatus.PAUSED_FOR_LIVE
                } else {
                    com.venomai.free.data.wakeword.WakeWordListeningStatus.OFF
                }
            )
        }
        if (enabled) {
            com.venomai.free.data.wakeword.WakeWordForegroundService.pauseForLive(appContext)
            addLog("WAKE", "Released Vosk microphone for Gemini Live handoff")
        }
    }

    private fun resumeWakeWordIfEligible() {
        val state = _uiState.value
        if (isClearingViewModel) return
        if (!state.settings.wakeWordEnabled) return
        if (isLiveSessionActive(state.connectionState)) return
        if (!hasRecordAudioPermission()) return
        val dir = cachedVoskModelDir ?: return

        if (state.settings.wakeWordBackgroundEnabled) {
            if (wakeWordEngine.isListening()) {
                wakeWordEngine.stopListeningSync(com.venomai.free.data.wakeword.WakeWordListeningStatus.OFF)
            }
            com.venomai.free.data.wakeword.WakeWordForegroundService.startOrResume(appContext)
            addLog("WAKE", "24/7 Background Wake Word service active ('Hey Venom')")
        } else {
            com.venomai.free.data.wakeword.WakeWordForegroundService.stop(appContext)
            val started = wakeWordEngine.startListening(dir, isTest = false)
            if (started) {
                addLog("WAKE", "Resumed in-app Vosk offline wake word ('Hey Venom')")
            }
        }
    }

    fun handleExternalWakeWordTrigger(phrase: String = "Hey Venom") {
        if (!hasRecordAudioPermission()) return
        if (isLiveSessionActive(_uiState.value.connectionState)) return
        handleWakeWordDetected(phrase, isTestMode = false)
    }

    private fun handleWakeWordDetected(phrase: String, isTestMode: Boolean) {
        val now = System.currentTimeMillis()
        addLog("WAKE", "Detected '$phrase' (test=$isTestMode)")

        if (isTestMode) {
            _uiState.update {
                it.copy(
                    wakeWord = it.wakeWord.copy(
                        isTestingWakeWord = false,
                        lastDetectedPhrase = phrase,
                        lastWakeAtMs = now,
                        testStatusMessage = "SUCCESS: Detected '$phrase' offline via Vosk!"
                    ),
                    snackbarMessage = "Wake Word Test Passed: '$phrase' detected!"
                )
            }
            resumeWakeWordIfEligible()
            return
        }

        val online = isInternetConnected()
        if (online) {
            _uiState.update {
                it.copy(
                    wakeWord = it.wakeWord.copy(
                        lastDetectedPhrase = phrase,
                        lastWakeAtMs = now,
                        lastWakeMode = "Online → Gemini Live",
                        listeningStatus = com.venomai.free.data.wakeword.WakeWordListeningStatus.PAUSED_FOR_LIVE
                    ),
                    snackbarMessage = "'Hey Venom' detected! Starting Gemini Live..."
                )
            }
            viewModelScope.launch {
                startLiveSession()
            }
        } else {
            // OFFLINE MODE: Never pretend Gemini Live works offline; execute real supported on-device tools!
            _uiState.update {
                it.copy(
                    wakeWord = it.wakeWord.copy(
                        lastDetectedPhrase = phrase,
                        lastWakeAtMs = now,
                        lastWakeMode = "Offline Mode (No Internet)",
                        lastOfflineCommandResult = "Listening for offline command..."
                    ),
                    snackbarMessage = "Offline Wake: 'Hey Venom' detected — speak an offline command (torch, battery, time, volume, mute...)"
                )
            }
            val dir = cachedVoskModelDir
            if (dir != null) {
                wakeWordEngine.captureOfflineCommand(dir, timeoutMs = 5500L) { spoken ->
                    viewModelScope.launch {
                        val parsed = com.venomai.free.data.wakeword.OfflineWakeCommandParser.parse(spoken)
                        if (parsed != null) {
                            val argsJson = kotlinx.serialization.json.buildJsonObject {
                                parsed.argsMap.forEach { (k, v) ->
                                    when (v) {
                                        is Boolean -> put(k, kotlinx.serialization.json.JsonPrimitive(v))
                                        is Int -> put(k, kotlinx.serialization.json.JsonPrimitive(v))
                                        else -> put(k, kotlinx.serialization.json.JsonPrimitive(v.toString()))
                                    }
                                }
                            }
                            val wakePolicy = com.venomai.free.data.tools.ToolPolicyManager.checkToolAccessFromCache(
                                toolName = parsed.toolName,
                                overrideTier = _uiState.value.currentEntitlements().effectivePlan
                            )
                            val result = if (!wakePolicy.allowed) {
                                com.venomai.free.data.tools.ToolExecutionResult(wakePolicy.reason, wakePolicy.reason, isError = true)
                            } else {
                                toolsExecutor.execute(parsed.toolName, argsJson)
                            }
                            val msg = "${parsed.humanLabel}: ${result.responseText}"
                            addLog("WAKE_OFFLINE", "Spoken='$spoken' -> $msg", isError = result.isError)
                            _uiState.update {
                                it.copy(
                                    wakeWord = it.wakeWord.copy(lastOfflineCommandResult = msg),
                                    snackbarMessage = msg
                                )
                            }
                        } else {
                            val msg = if (spoken.isBlank()) {
                                "Offline mode: No command heard. Internet is required for Gemini Live."
                            } else {
                                "Offline mode heard '$spoken' (unsupported offline — internet required for Gemini Live)."
                            }
                            addLog("WAKE_OFFLINE", msg)
                            _uiState.update {
                                it.copy(
                                    wakeWord = it.wakeWord.copy(lastOfflineCommandResult = msg),
                                    snackbarMessage = msg
                                )
                            }
                        }
                        resumeWakeWordIfEligible()
                    }
                }
            } else {
                resumeWakeWordIfEligible()
            }
        }
    }

    override fun onCleared() {
        isClearingViewModel = true
        val keepBgWake = _uiState.value.settings.wakeWordEnabled && _uiState.value.settings.wakeWordBackgroundEnabled
        if (!keepBgWake) {
            com.venomai.free.data.wakeword.VenomOverlayController.dismiss("viewmodel_cleared")
        }
        com.venomai.free.data.assistant.VenomAssistantBridge.onStartAssistantSession = null
        com.venomai.free.data.assistant.VenomAssistantBridge.onStopAssistantSession = null
        com.venomai.free.data.assistant.VenomAssistantBridge.sessionActiveFlag.set(false)
        wakeWordEngine.shutdown()
        voiceGuardianEngine.release()
        com.venomai.free.comms.MessageAlertRuntimeBus.onNotificationReceived = null
        com.venomai.free.triggers.EventTriggerRuntimeBus.activeLiveSpeaker = null
        com.venomai.free.triggers.EventTriggerRuntimeBus.customPromptRunner = null
        spokenAnnouncer.release()
        stopUpdateVoiceAnnouncement()
        unregisterBatteryMonitorReceiver()
        pendingFallbackSwitchDeferred?.complete(false)
        pendingFallbackSwitchDeferred = null
        rtdbRepository.detachListeners()
        liveClient.disconnect()
        stopAudioAndService()
        super.onCleared()
    }

    suspend fun executeMacroStepTool(
        toolName: String,
        args: kotlinx.serialization.json.JsonObject
    ): Pair<Boolean, String> {
        val policy = com.venomai.free.data.tools.ToolPolicyManager.checkToolAccessFromCache(
            toolName = toolName,
            overrideTier = _uiState.value.currentEntitlements().effectivePlan
        )
        if (!policy.allowed) {
            return false to policy.reason
        }
        val res = if (phaseToolRegistry.handles(toolName)) {
            phaseToolRegistry.execute(toolName, args)
        } else {
            toolsExecutor.execute(toolName, args)
        }
        return !res.isError to (res.chatNotice.ifBlank { res.responseText })
    }

    fun downloadVoiceGuardianModels() {
        viewModelScope.launch {
            voiceGuardianAssetManager.downloadMissingModels()
        }
    }

    fun setVoiceGuardianEnabled(enabled: Boolean) {
        notifyInstantLiveSettingChange("Voice Guardian security shield turned ${if (enabled) "ON" else "OFF"}")
        val effective = enabled && voiceGuardianStore.hasEnrolledVoice()
        voiceGuardianStore.setGuardianEnabled(effective)
        _voiceGuardianUiState.update { it.copy(isEnabled = effective) }
    }

    fun setVoiceGuardianStrictness(level: com.venomai.free.voiceguardian.GuardianStrictness) {
        voiceGuardianStore.setStrictnessLevel(level)
        _voiceGuardianUiState.update { it.copy(strictness = level) }
    }

    fun verifyVoiceGuardianModels() {
        viewModelScope.launch {
            voiceGuardianAssetManager.verifyOnnxSessionsLoad()
        }
    }

    suspend fun testVoiceGuardianSample(pcmBytes: ByteArray): com.venomai.free.voiceguardian.VerificationResult {
        return voiceGuardianEngine.verifyPcm16Bytes(
            pcmBytes = pcmBytes,
            sampleRateHz = 16000,
            minSpeechDurationMs = com.venomai.free.voiceguardian.VoiceGuardianMath.MIN_RUNTIME_IDLE_SPEECH_MS
        )
    }

    suspend fun processVoiceGuardianEnrollmentSample(
        pcmBytes: ByteArray,
        expectedNeuralMode: Boolean? = null
    ): Pair<com.venomai.free.voiceguardian.EnrollmentQualityCheck, Pair<FloatArray?, Boolean>> {
        return voiceGuardianEngine.evaluateEnrollmentPcm16Bytes(
            pcmBytes = pcmBytes,
            expectedNeuralMode = expectedNeuralMode
        )
    }

    fun saveVoiceGuardianEnrollment(samples: List<FloatArray>, usedNeuralOnnx: Boolean) {
        if (!com.venomai.free.voiceguardian.VoiceGuardianMath.validateEnrollmentConsistency(samples)) {
            return
        }
        val centroid = com.venomai.free.voiceguardian.VoiceGuardianMath.computeCentroidEmbedding(samples) ?: return
        voiceGuardianStore.saveOwnerEmbedding(
            embedding = centroid,
            usedNeuralOnnx = usedNeuralOnnx,
            sampleEmbeddings = samples
        )
        voiceGuardianStore.setGuardianEnabled(true)
        _voiceGuardianUiState.update {
            it.copy(
                isEnabled = true,
                hasEnrolledVoice = true,
                isNeuralEmbedding = usedNeuralOnnx,
                enrolledAtMs = voiceGuardianStore.getEnrolledAtMs()
            )
        }
    }

    // --- v1.0.167 Modular Actions ---
    fun applyVenomModeConfig(config: com.venomai.free.modes.VenomModeConfig) {
        val currentEnt = _uiState.value.currentEntitlements()
        val isAdmin = _uiState.value.licenseState.isAdminLicense()
        val paidAllowed = com.venomai.free.modes.VenomModePolicy.isAdvancedAgenticAllowed(
            planTier = currentEnt.effectivePlan,
            isAdmin = isAdmin
        )
        if (config.executionMode == com.venomai.free.modes.VenomExecutionMode.ADVANCED_AGENTIC && !paidAllowed) {
            val safeConfig = config.copy(executionMode = com.venomai.free.modes.VenomExecutionMode.NORMAL)
            venomModeStore.save(safeConfig)
            _venomModeConfig.value = safeConfig
            showSnackbar("Advanced Agentic Mode requires an active PRO or MAX plan. Switched to Normal Mode.")
            return
        }
        venomModeStore.save(config)
        _venomModeConfig.value = config
        val targetModel = if (config.executionMode == com.venomai.free.modes.VenomExecutionMode.ADVANCED_AGENTIC) {
            com.venomai.free.modes.VenomNormalPreset.VENOM.targetLiveModel
        } else {
            config.normalPreset.targetLiveModel
        }
        val currentSettings = _uiState.value.settings
        val updatedSettings = currentSettings.copy(
            modelId = targetModel,
            voiceName = config.selectedVoiceId
        )
        storage.saveSettings(updatedSettings)
        _uiState.update { it.copy(settings = updatedSettings) }
        val conn = _uiState.value.connectionState
        val isLiveActive = conn == LiveConnectionState.LISTENING ||
            conn == LiveConnectionState.SPEAKING ||
            conn == LiveConnectionState.THINKING ||
            conn == LiveConnectionState.INTERRUPTED
        if (isLiveActive) {
            reconnectLiveWithCurrentState("Mode & Voice updated")
            showSnackbar("Mode & Voice applied — Live session reconnected!")
        } else {
            showSnackbar("Mode & Voice applied!")
        }
    }

    fun addVenomRule(text: String) {
        val (updated, _) = venomRulesStore.upsertRule(text, source = "manual")
        _venomRules.value = updated
        syncActiveLiveAfterRulesOrMusicChange("Venom Rule added")
    }

    fun toggleVenomRule(id: String, enabled: Boolean) {
        notifyInstantLiveSettingChange("Venom custom rule '$id' turned ${if (enabled) "ON" else "OFF"}")
        _venomRules.value = venomRulesStore.toggleRule(id, enabled)
        syncActiveLiveAfterRulesOrMusicChange("Venom Rule updated")
    }

    fun deleteVenomRule(id: String) {
        _venomRules.value = venomRulesStore.deleteRule(id)
        syncActiveLiveAfterRulesOrMusicChange("Venom Rule removed")
    }

    private fun syncActiveLiveAfterRulesOrMusicChange(reason: String) {
        _venomRulesPendingRestart.value = false
        if (isLiveSessionActive(_uiState.value.connectionState)) {
            reconnectLiveWithCurrentState(reason)
            showSnackbar("$reason — Live AI synced immediately!")
        } else {
            showSnackbar("$reason — active in chat & next voice session.")
        }
    }

    fun restartVenomSessionForRules() {
        _venomRulesPendingRestart.value = false
        sessionForcedFriendlyDueToMinor = false
        val conn = _uiState.value.connectionState
        val wasLiveActive = conn == LiveConnectionState.LISTENING ||
            conn == LiveConnectionState.SPEAKING ||
            conn == LiveConnectionState.THINKING ||
            conn == LiveConnectionState.INTERRUPTED ||
            conn == LiveConnectionState.CONNECTING
        if (wasLiveActive) {
            reconnectLiveWithCurrentState("Venom Rules updated")
            showSnackbar("Venom Live session restarted — naye rules ab active hain.")
        } else {
            showSnackbar("Naye Venom Rules active ho gaye hain (chat & next voice session mein).")
        }
    }

    fun saveMusicYouTubeConfig(config: com.venomai.free.media.MusicYouTubeConfig) {
        musicYouTubeStore.save(config)
        _musicYouTubeConfig.value = config
        syncActiveLiveAfterRulesOrMusicChange("Music & YouTube preferences saved")
    }

    fun saveSmtpEmailConfig(config: com.venomai.free.comms.SmtpEmailConfig) {
        smtpEmailStore.save(config)
        _smtpEmailConfig.value = config
    }

    fun deleteSmtpEmailConfig() {
        smtpEmailStore.delete()
        _smtpEmailConfig.value = com.venomai.free.comms.SmtpEmailConfig()
    }

    fun saveMessageAlertConfig(config: com.venomai.free.comms.MessageAlertConfig) {
        messageAlertStore.save(config)
        _messageAlertConfig.value = config
        syncBackgroundGuardianService()
    }

    /**
     * Speaks Event Trigger announcements & Message Alerts using real Gemini Live native AI voice
     * (never robotic local phone TTS):
     * - If Live session is active: speaks directly through the active Gemini Live session.
     * - If idle/minimized: opens a quick output-only Gemini Live native audio stream via AudioTrack.
     */
    private fun speakWithGeminiLive(announcementText: String) {
        val clean = announcementText.trim()
        if (clean.isEmpty()) return
        val state = _uiState.value
        val prompt = "Announce this short alert naturally in your voice in 1 short Hinglish sentence (no extra filler): $clean"
        if (isLiveSessionActive(state.connectionState)) {
            liveClient.sendTextMessage(prompt)
            return
        }
        if (state.settings.apiKey.isBlank()) {
            showSnackbar("Gemini Live voice ke liye Settings mein API key set karein.")
            return
        }
        if (!isInternetConnected()) {
            showSnackbar("Gemini Live voice ke liye internet connection chahiye.")
            return
        }
        announceUpdateWithGeminiVoice(prompt)
    }

    fun testSpeakMessageAlertWithGeminiLive() {
        speakWithGeminiLive("WhatsApp se test message aaya hai. Venom Gemini Live alerts bilkul theek kaam kar rahe hain.")
        showSnackbar("Speaking via Gemini Live voice...")
    }

    private fun syncBackgroundGuardianService() {
        com.venomai.free.triggers.VenomEventTriggersService.sync(appContext)
        val state = _uiState.value
        if (isLiveSessionActive(state.connectionState)) return
        if (state.settings.wakeWordEnabled) return
        val alertsActive = _messageAlertConfig.value.alertsEnabled
        if (alertsActive) {
            LiveSessionService.startBackgroundGuard(
                appContext,
                status = "Message Alerts active in background"
            )
        } else {
            LiveSessionService.stop(appContext)
        }
    }

    private fun handleIncomingMessageAlert(event: com.venomai.free.comms.IncomingNotificationEvent) {
        val now = System.currentTimeMillis()
        val isSpeaking = audioEngine.isActivelyPlayingAudio() || (now - lastLocalSpeechConfirmedAtMs) < 3500L
        val decision = com.venomai.free.comms.NotificationAlertFilter.evaluate(
            event = event,
            config = _messageAlertConfig.value,
            ownPackageName = appContext.packageName,
            isUserOrAiSpeaking = isSpeaking,
            msSinceLastSpeech = (now - lastLocalSpeechConfirmedAtMs).coerceAtLeast(0L)
        )
        if (decision is com.venomai.free.comms.AlertFilterDecision.Speak) {
            speakWithGeminiLive(decision.spokenText)
            showSnackbar(decision.spokenText)
        }
    }

    fun saveSocialMediaConfig(config: com.venomai.free.comms.SocialMediaConfig) {
        socialMediaStore.saveConfig(config)
        socialMediaStore.syncDailyStorySchedule(appContext, config)
        _socialMediaConfig.value = config
    }

    fun scheduleSocialPost(item: com.venomai.free.comms.ScheduledPostItem) {
        socialMediaStore.scheduleOneOffPost(appContext, item)
        _scheduledPosts.value = socialMediaStore.loadScheduledPosts()
    }

    fun deleteScheduledSocialPost(id: String) {
        val updated = _scheduledPosts.value.filterNot { it.id == id }
        socialMediaStore.saveScheduledPosts(updated)
        _scheduledPosts.value = updated
    }

    fun saveSecretGirlfriendConfig(config: com.venomai.free.secret.SecretGirlfriendConfig) {
        val current = _uiState.value
        val isPaid = current.licenseState.isAdminLicense() ||
            current.currentEntitlements().effectivePlan == com.venomai.free.data.model.PlanTier.PRO ||
            current.currentEntitlements().effectivePlan == com.venomai.free.data.model.PlanTier.MAX
        if (!isPaid) {
            val locked = config.copy(enabled = false)
            secretGfStore.save(locked)
            _secretGfConfig.value = locked
            showSnackbar("Secret Settings require an active PRO or MAX plan.")
            return
        }
        val persisted = secretGfStore.save(config)
        if (!persisted) {
            showSnackbar("Could not save Secret Settings securely. Please try again.")
            return
        }
        _secretGfConfig.value = config
        if (liveClient.isConnected()) {
            val promptBlock = com.venomai.free.secret.HumanEmotionEngine.buildSessionPrompt(
                config = config,
                isProOrMaxPlan = true,
                sessionForcedFriendlyDueToMinor = false,
                mood = com.venomai.free.secret.HumanEmotionEngine.computeMood("", config.lastChatAtMs)
            )
            if (promptBlock.isNotBlank()) {
                liveClient.injectSilentContext(promptBlock)
            }
            reconnectLiveWithCurrentState("Secret Settings updated")
        }
    }

    fun setAppLockRealPin(pin: String): Boolean {
        val ok = appLockStore.setRealPin(pin)
        _appLockConfig.value = appLockStore.load()
        return ok
    }

    fun setAppLockDecoyPin(pin: String): Boolean {
        val ok = appLockStore.setDecoyPin(pin)
        _appLockConfig.value = appLockStore.load()
        return ok
    }

    fun clearAppLockDecoyPin() {
        appLockStore.clearDecoyPin()
        _appLockConfig.value = appLockStore.load()
    }

    fun saveAppLockConfig(config: com.venomai.free.applock.AppLockConfig) {
        appLockStore.saveSettings(config)
        _appLockConfig.value = appLockStore.load()
    }

    fun verifyAppLockPin(pin: String): com.venomai.free.applock.PinVerifyResult {
        val res = appLockStore.verifyPin(pin)
        _appLockConfig.value = appLockStore.load()
        when (res) {
            com.venomai.free.applock.PinVerifyResult.UnlockedReal -> {
                completeUnlockAndResumePendingScreen()
            }
            com.venomai.free.applock.PinVerifyResult.UnlockedDecoy -> {
                _isDecoyModeActive.value = true
                _isAppLocked.value = false
            }
            else -> Unit
        }
        return res
    }

    private fun mapScreenToAppLockSection(screen: AppScreen): String? = when (screen) {
        AppScreen.ChatVisionSection -> com.venomai.free.applock.AppLockSection.CHATS.id
        AppScreen.MemoriesSection -> com.venomai.free.applock.AppLockSection.MEMORIES.id
        AppScreen.SecretSettingsSection, AppScreen.GirlfriendModeSection -> com.venomai.free.applock.AppLockSection.SECRET_SETTINGS.id
        AppScreen.BackupRestoreSection -> com.venomai.free.applock.AppLockSection.BACKUP.id
        AppScreen.CommsSocialStudioSection -> com.venomai.free.applock.AppLockSection.EMAIL.id
        AppScreen.SettingsHub -> com.venomai.free.applock.AppLockSection.SETTINGS.id
        else -> null
    }

    private fun completeUnlockAndResumePendingScreen() {
        _isDecoyModeActive.value = false
        _isAppLocked.value = false
        val pending = pendingLockedScreen
        if (pending != null) {
            pendingLockedScreen = null
            mapScreenToAppLockSection(pending)?.let { unlockedSectionsInSession.add(it) }
            navigateTo(pending)
        }
    }

    fun unlockAppViaBiometricOrVoice() {
        completeUnlockAndResumePendingScreen()
    }

    suspend fun verifyVoiceUnlockWithMic(): Result<String> {
        if (!voiceGuardianStore.hasEnrolledVoice()) {
            return Result.failure(IllegalStateException("Voice Guardian voiceprint enrolled nahi hai."))
        }
        pauseLiveMicForVoiceEnrollment()
        var captureErr: String? = null
        val captureJob = viewModelScope.launch {
            ownerVoiceRecorder.startCapture(
                onAmplitude = {},
                onError = { err -> captureErr = err }
            )
        }
        kotlinx.coroutines.delay(2200L)
        val pcm = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            ownerVoiceRecorder.stopCaptureAndGetPcm()
        }
        captureJob.cancel()
        if (captureErr != null) {
            return Result.failure(IllegalStateException(captureErr))
        }
        val verify = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) {
            voiceGuardianEngine.verifyPcm16Bytes(pcm, 16000)
        }
        return if (verify.isOwner) {
            completeUnlockAndResumePendingScreen()
            Result.success("Voice verified (${String.format(java.util.Locale.US, "%.2f", verify.score)})")
        } else {
            Result.failure(IllegalStateException("Awaaz match nahi hui — PIN ya Fingerprint use karein."))
        }
    }

    fun lockAppNow() {
        _isDecoyModeActive.value = false
        _isAppLocked.value = true
    }

    fun saveEventTriggersConfig(config: com.venomai.free.triggers.EventTriggersConfig) {
        eventTriggersStore.saveConfig(config)
        _eventTriggersConfig.value = config
        com.venomai.free.triggers.VenomEventTriggersService.sync(appContext)
    }

    fun addEventTriggerRule(rule: com.venomai.free.triggers.EventTriggerRule) {
        val existing = _eventTriggerRules.value
        val duplicate = existing.any {
            it.eventType == rule.eventType &&
                it.actionType == rule.actionType &&
                (it.isBuiltIn || it.payloadText.trim().equals(rule.payloadText.trim(), ignoreCase = true))
        }
        if (duplicate) {
            showSnackbar("Ye event trigger pehle se maujood hai — upar toggle se control karein.")
            return
        }
        val updated = existing + rule
        eventTriggersStore.saveRules(updated)
        _eventTriggerRules.value = updated
        com.venomai.free.triggers.VenomEventTriggersService.sync(appContext)
    }

    fun toggleEventTriggerRule(id: String, enabled: Boolean) {
        notifyInstantLiveSettingChange("Automation event trigger '$id' turned ${if (enabled) "ON" else "OFF"}")
        val updated = _eventTriggerRules.value.map { if (it.id == id) it.copy(enabled = enabled) else it }
        eventTriggersStore.saveRules(updated)
        _eventTriggerRules.value = updated
        com.venomai.free.triggers.VenomEventTriggersService.sync(appContext)
    }

    fun deleteEventTriggerRule(id: String) {
        val updated = _eventTriggerRules.value.filterNot { it.id == id }
        eventTriggersStore.saveRules(updated)
        _eventTriggerRules.value = updated
        com.venomai.free.triggers.VenomEventTriggersService.sync(appContext)
    }

    fun testFireEventTriggerRule(rule: com.venomai.free.triggers.EventTriggerRule) {
        com.venomai.free.triggers.VenomEventTriggersService.testFire(appContext, rule.id)
        showSnackbar("Testing via 24/7 Gemini Live Trigger Service...")
    }

    private fun bindEventTriggersServiceBridge() {
        com.venomai.free.triggers.EventTriggerRuntimeBus.activeLiveSpeaker = { prompt ->
            val active = isLiveSessionActive(_uiState.value.connectionState)
            if (active) {
                liveClient.sendTextMessage(prompt)
                true
            } else {
                false
            }
        }
        com.venomai.free.triggers.EventTriggerRuntimeBus.customPromptRunner = { prompt ->
            if (!isClearingViewModel) {
                sendStandaloneChatText(prompt)
                true
            } else {
                false
            }
        }
        viewModelScope.launch {
            com.venomai.free.triggers.EventTriggerRuntimeBus.eventsRefresh.collect {
                _eventTriggerRules.value = eventTriggersStore.loadRules()
                _eventTriggerLogs.value = eventTriggersStore.loadLogs()
            }
        }
        com.venomai.free.triggers.VenomEventTriggersService.sync(appContext)
        syncBackgroundGuardianService()
    }

    fun deleteVoiceGuardianProfile() {
        voiceGuardianStore.clearOwnerProfile()
        _voiceGuardianUiState.update {
            it.copy(
                isEnabled = false,
                hasEnrolledVoice = false,
                isNeuralEmbedding = false,
                enrolledAtMs = 0L
            )
        }
    }

    fun toggleBargeIn() {
        toggleBargeInEnabled(!_uiState.value.isBargeInEnabled)
    }

    fun toggleBargeInEnabled(enabled: Boolean) {
        notifyInstantLiveSettingChange("Barge-In voice interrupt turned ${if (enabled) "ON" else "OFF"}")
        audioEngine.setBargeInEnabled(enabled)
        updateSettings(if (enabled) "Voice Barge-In enabled." else "Voice Barge-In disabled (no accidental voice interrupts).") {
            it.copy(bargeInEnabled = enabled)
        }
        _uiState.update { it.copy(isBargeInEnabled = enabled) }
    }

    fun toggleAntiSelfInterruptGuard(enabled: Boolean) {
        audioEngine.setAntiSelfInterruptGuard(enabled)
        updateSettings(if (enabled) "Anti-Self-Interrupt Echo Guard ON." else "Anti-Self-Interrupt Echo Guard OFF.") {
            it.copy(antiSelfInterruptGuardEnabled = enabled)
        }
    }

    fun selectBargeInSensitivity(sensitivity: BargeInSensitivity) {
        audioEngine.setBargeInSensitivity(sensitivity)
        updateSettings("Barge-In sensitivity: ${sensitivity.label}") {
            it.copy(bargeInSensitivity = sensitivity)
        }
    }

    fun setBargeInCooldownMs(cooldownMs: Int) {
        val clamped = cooldownMs.coerceIn(400, 1500)
        audioEngine.setBargeInCooldownMs(clamped)
        updateSettings("Interrupt cooldown: ${clamped}ms") {
            it.copy(bargeInCooldownMs = clamped)
        }
    }

    fun manualInterruptCurrentSpeech() {
        lastInterruptHandledMs = System.currentTimeMillis()
        liveClient.notifyLocalInterrupt()
        audioEngine.flushPlayback()
        audioEngine.recordExternalInterrupt("Manual Tap Interrupt")
        playbackController.cancelActiveResponse(liveClient.currentSessionId(), null, "manual_tap_interrupt")
        commitPendingModelTurnIfNeeded()
        addLog("AUDIO", "Manual tap interrupt executed")
        _uiState.update { state ->
            state.copy(
                connectionState = if (state.connectionState == LiveConnectionState.SPEAKING) LiveConnectionState.INTERRUPTED else state.connectionState,
                statusMessage = if (state.connectionState == LiveConnectionState.IDLE) state.statusMessage else "Interrupted — Listening",
                interruptTelemetry = audioEngine.currentInterruptTelemetry(),
                snackbarMessage = "Interrupted AI speech."
            )
        }
    }

    fun resetInterruptTelemetry() {
        audioEngine.resetInterruptTelemetry()
        _uiState.update {
            it.copy(
                interruptTelemetry = audioEngine.currentInterruptTelemetry(),
                snackbarMessage = "Interrupt telemetry reset."
            )
        }
    }

    fun refreshInterruptTelemetry() {
        _uiState.update { it.copy(interruptTelemetry = audioEngine.currentInterruptTelemetry()) }
    }

    // ==================== FAVORITE CONTACTS MODULE ====================

    private fun executeAutoUpdateAppTool(call: LiveFunctionCall): ToolExecutionResult {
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

    private fun executeProactiveScreenCompanionTool(call: LiveFunctionCall, isLiveSession: Boolean): ToolExecutionResult {
        val rawAction = call.args["action"]?.jsonPrimitive?.contentOrNull?.trim()?.lowercase().orEmpty()
        val lastUtterance = latestUserMoodText.trim().lowercase()
        val isScreenStopUtterance = lastUtterance.contains("screen") ||
            lastUtterance.contains("dekhna") ||
            lastUtterance.contains("dekho") ||
            lastUtterance.contains("watching") ||
            lastUtterance.contains("vision") ||
            lastUtterance.contains("neon") ||
            lastUtterance.contains("glow") ||
            lastUtterance.contains("स्क्रीन") ||
            lastUtterance.contains("देखना") ||
            lastUtterance.contains("देखो")
        val isExplicitSleepUtterance = lastUtterance.contains("so ja") ||
            lastUtterance.contains("soja") ||
            lastUtterance.contains("go to sleep") ||
            lastUtterance.contains("सो जा") ||
            lastUtterance.contains("mic band") ||
            lastUtterance.contains("माइक बंद")
        // Safety guard: if Gemini mistakenly called 'sleep' for a "screen dekhna band karo" command,
        // NEVER shut down the mic — reroute cleanly to 'stop_watching' so voice stays 100% live.
        val action = if (rawAction == "sleep" && isScreenStopUtterance && !isExplicitSleepUtterance) {
            "stop_watching"
        } else {
            rawAction
        }
        return when (action) {
            "sleep" -> {
                companionSleeping = true
                companionSleepAudioMuted = false
                companionAutoSpeechEnabled = false
                sleepWakeMatcher.reset()
                com.venomai.free.automation.ScreenVisionPrivacyGuard.userScreenVisionEnabled = false
                com.venomai.free.automation.ScreenVisionPrivacyGuard.pausedSensitiveApp = null
                _uiState.update { it.copy(isScreenVisionActive = false, screenVisionPausedSensitiveApp = null) }
                com.venomai.free.overlay.edge.EdgeVisionOverlayController.hide()
                val canHandoffToVosk = _uiState.value.settings.wakeWordEnabled && cachedVoskModelDir != null
                if (isLiveSession) {
                    viewModelScope.launch {
                        kotlinx.coroutines.delay(2_800L)
                        if (companionSleeping && liveClient.isConnected()) {
                            if (canHandoffToVosk) {
                                companionSleeping = false
                                companionSleepAudioMuted = false
                                sleepWakeMatcher.reset()
                                stopLiveSession()
                                kotlinx.coroutines.delay(350L)
                                resumeWakeWordIfEligible()
                            } else {
                                companionSleepAudioMuted = true
                                liveClient.injectSilentContext(
                                    "[SLEEP STANDBY MODE ACTIVE]: User told you to sleep. Stay 100% SILENT and do NOT respond to noise or unrelated talk. Only wake up if user explicitly says 'Venom wake up', 'Hey Venom', or 'jaag jaao'."
                                )
                                _uiState.update { it.copy(statusMessage = "Sleeping (Say 'Venom wake up')") }
                            }
                        }
                    }
                }
                ToolExecutionResult(
                    "Sleep mode activated: screen watching and proactive speech stopped. Say 'Venom wake up' anytime to wake me up.",
                    "Sleeping (standby)"
                )
            }
            "wake_up", "wake", "start_watch" -> {
                if (com.venomai.free.automation.ScreenVisionPrivacyGuard.remoteScreenVisionDisabled) {
                    return ToolExecutionResult(
                        "BLOCKED: Screen Vision is paused globally by owner runtime policy.",
                        "Screen Vision Paused (Policy)",
                        isError = true
                    )
                }
                companionSleeping = false
                companionSleepAudioMuted = false
                companionPrivacyStopped = false
                companionAutoSpeechEnabled = action == "wake_up" || action == "wake" || action == "start_watch"
                lastProactiveSpeechAtMs = System.currentTimeMillis()
                // Clear any previous manual OFF lock immediately because user explicitly commanded to watch screen
                com.venomai.free.automation.ScreenVisionPrivacyGuard.userManualOffLock = false
                com.venomai.free.automation.ScreenVisionPrivacyGuard.userScreenVisionEnabled = true
                com.venomai.free.automation.ScreenVisionPrivacyGuard.pausedSensitiveApp = null
                _uiState.update {
                    it.copy(
                        statusMessage = "Listening",
                        isScreenVisionActive = true,
                        screenVisionPausedSensitiveApp = null
                    )
                }
                syncScreenVisionGlowOverlay(!com.venomai.free.automation.ThermalCoolingEngine.screenVisionThermalPaused)
                val accRunning = com.venomai.free.data.tools.VenomAccessibilityService.isRunning()
                if (liveClient.isConnected()) {
                    liveClient.injectSilentContext(
                        "[SCREEN VISION IS NOW 100% ON — FULL HIGH-CLARITY MODE]: User explicitly turned Screen Vision ON by voice. " +
                            "Screen Vision & 4-side neon glow are active RIGHT NOW. NEVER say Screen Vision is OFF. " +
                            "Call read_screen_tool if you need an immediate screenshot."
                    )
                    startContinuousLiveScreenVision(respectAutoStartSetting = false)
                }
                if (!accRunning) {
                    ToolExecutionResult(
                        "Screen Vision & glow turned ON, but Venom Accessibility Service is not running yet. Honestly ask user to enable Accessibility Service in Permission Manager so screenshots can be captured.",
                        "Enable Accessibility",
                        isError = true
                    )
                } else {
                    ToolExecutionResult(
                        "Screen Vision & 4-side neon glow are NOW ON. You can see the screen — call read_screen_tool right now if the user asked what is on screen.",
                        "Screen Vision ON"
                    )
                }
            }
            "stop_watching", "privacy_stop" -> {
                // Keep mic & live voice conversation 100% ACTIVE — ONLY stop Screen Vision & 4-side neon glow!
                companionSleeping = false
                companionSleepAudioMuted = false
                companionPrivacyStopped = true
                companionAutoSpeechEnabled = false
                com.venomai.free.automation.ScreenVisionPrivacyGuard.userManualOffLock = true
                com.venomai.free.automation.ScreenVisionPrivacyGuard.userScreenVisionEnabled = false
                com.venomai.free.automation.ScreenVisionPrivacyGuard.pausedSensitiveApp = null
                liveScreenVisionJob?.cancel()
                liveScreenVisionJob = null
                _uiState.update {
                    it.copy(
                        isScreenVisionActive = false,
                        screenVisionPausedSensitiveApp = null,
                        statusMessage = "Listening"
                    )
                }
                com.venomai.free.overlay.edge.EdgeVisionOverlayController.hide()
                if (liveClient.isConnected()) {
                    liveClient.injectSilentContext(
                        "[STRICT SCREEN VISION PRIVACY LOCK — SCREEN VISION IS NOW 100% OFF, MIC & VOICE STAY 100% ON]: " +
                            "User told you to stop watching the screen. ONLY Screen Vision & 4-side neon glow are OFF. " +
                            "Your mic and voice conversation are still FULLY ACTIVE — keep talking naturally with the user. " +
                            "NEVER describe or guess screen content until user says 'screen dekho' or taps SCREEN ON."
                    )
                }
                ToolExecutionResult(
                    "Screen Vision and 4-side neon glow are now OFF, and my mic is still ON so we can keep talking normally.",
                    "Screen Vision OFF (Mic ON)"
                )
            }
            "status" -> {
                val acc = com.venomai.free.data.tools.VenomAccessibilityService.isRunning()
                ToolExecutionResult(
                    "Companion state: sleeping=$companionSleeping, privacyStopped=$companionPrivacyStopped, autoSpeech15s=$companionAutoSpeechEnabled, accessibilityRunning=$acc.",
                    "Companion status"
                )
            }
            else -> ToolExecutionResult("Invalid action '$action'. Use: start_watch, sleep, wake_up, stop_watching, or status.", "Invalid action", isError = true)
        }
    }

    private fun syncScreenVisionGlowOverlay(shouldShow: Boolean) {
        val glowSyncEnabled = _uiState.value.settings.screenVisionNeonGlowSync
        if (shouldShow && glowSyncEnabled) {
            com.venomai.free.overlay.edge.EdgeVisionOverlayController.showPersistentForScreenVision(appContext)
        } else {
            com.venomai.free.overlay.edge.EdgeVisionOverlayController.hide()
        }
    }

    fun toggleLiveScreenVision() {
        val turningOn = companionPrivacyStopped || !_uiState.value.isScreenVisionActive
        if (turningOn) {
            companionPrivacyStopped = false
            companionSleeping = false
            com.venomai.free.automation.ScreenVisionPrivacyGuard.userManualOffLock = false
            com.venomai.free.automation.ScreenVisionPrivacyGuard.userScreenVisionEnabled = true
            com.venomai.free.automation.ScreenVisionPrivacyGuard.pausedSensitiveApp = null
            _uiState.update { it.copy(isScreenVisionActive = true, screenVisionPausedSensitiveApp = null) }
            val glowSync = _uiState.value.settings.screenVisionNeonGlowSync
            val hasOverlay = if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.M) {
                android.provider.Settings.canDrawOverlays(appContext)
            } else true
            if (glowSync) {
                if (hasOverlay) {
                    com.venomai.free.overlay.edge.EdgeVisionOverlayController.showPersistentForScreenVision(appContext)
                    showSnackbar("Screen Vision & 4-side neon glow ON")
                } else {
                    showSnackbar("Screen Vision ON — grant 'Display over other apps' permission for 4-side neon glow.")
                }
            } else {
                showSnackbar("Screen Vision ON")
            }
            if (liveClient.isConnected()) {
                liveClient.injectSilentContext(
                    "[SCREEN VISION IS NOW 100% ON — FULL HIGH-CLARITY MODE]: Screen Vision is active. " +
                        "You are receiving crisp high-resolution screenshots AND full UI text/element summaries of everything on the user's screen. " +
                        "Read and understand 100% of visible text, buttons, and context carefully without skipping anything."
                )
                // Force immediate fresh HD capture + full UI summary with zero delay
                startContinuousLiveScreenVision(respectAutoStartSetting = false)
            }
        } else {
            companionPrivacyStopped = true
            com.venomai.free.automation.ScreenVisionPrivacyGuard.userManualOffLock = true
            com.venomai.free.automation.ScreenVisionPrivacyGuard.userScreenVisionEnabled = false
            com.venomai.free.automation.ScreenVisionPrivacyGuard.pausedSensitiveApp = null
            liveScreenVisionJob?.cancel()
            liveScreenVisionJob = null
            _uiState.update { it.copy(isScreenVisionActive = false, screenVisionPausedSensitiveApp = null) }
            com.venomai.free.overlay.edge.EdgeVisionOverlayController.hide()
            if (liveClient.isConnected()) {
                liveClient.injectSilentContext(
                    "[STRICT SCREEN VISION PRIVACY LOCK — SCREEN VISION IS NOW 100% OFF]: The user turned Screen Vision OFF. " +
                        "You CANNOT see the screen anymore. NEVER describe, read, guess, or reference any screen content (not even from earlier screenshots). " +
                        "If asked what is on the screen, honestly say: 'Screen Vision abhi OFF hai, main aapki screen nahi dekh rahi hoon — dekhne ke liye Screen ON kar dijiye.'"
                )
            }
            showSnackbar("Screen Vision & 4-side neon glow OFF")
        }
    }

    private fun stopContinuousLiveScreenVisionAndHomeMonitor() {
        liveScreenVisionJob?.cancel()
        liveScreenVisionJob = null
        proactiveHomeMonitorJob?.cancel()
        proactiveHomeMonitorJob = null
        advanceBrainMonitorJob?.cancel()
        advanceBrainMonitorJob = null
        com.venomai.free.automation.ScreenVisionPrivacyGuard.userManualOffLock = false
        com.venomai.free.automation.ScreenVisionPrivacyGuard.userScreenVisionEnabled = false
        com.venomai.free.automation.ScreenVisionPrivacyGuard.pausedSensitiveApp = null
        _uiState.update { it.copy(isScreenVisionActive = false, screenVisionPausedSensitiveApp = null) }
        com.venomai.free.overlay.edge.EdgeVisionOverlayController.hide()
    }

    private fun syncMonitorConfigsFromSettings(settings: VenomSettings) {
        com.venomai.free.automation.AppInstallMonitorEngine.updateConfig(
            master = settings.appInstallMonitorEnabled,
            announceInstall = settings.announceAppInstall,
            announceUninstall = settings.announceAppUninstall,
            playStoreAutoTap = settings.playStoreAutoTapInstall,
            ignoreSystemApps = settings.ignoreSystemAppUpdates,
            alwaysGeminiVoice = settings.appMonitorAlwaysGeminiVoice
        )
        if (liveClient.isConnected()) {
            val activeNow = !companionPrivacyStopped &&
                !companionSleeping &&
                _uiState.value.isScreenVisionActive &&
                _uiState.value.screenVisionPausedSensitiveApp.isNullOrBlank() &&
                !com.venomai.free.automation.ThermalCoolingEngine.screenVisionThermalPaused
            if (activeNow && settings.screenVisionNeonGlowSync) {
                com.venomai.free.overlay.edge.EdgeVisionOverlayController.showPersistentForScreenVision(appContext)
            } else {
                com.venomai.free.overlay.edge.EdgeVisionOverlayController.hide()
            }
        }
        com.venomai.free.automation.ProductivityToolsEngine.updateConfig(
            focusMinutes = settings.pomodoroFocusMinutes,
            breakMinutes = settings.pomodoroBreakMinutes,
            alwaysVoice = settings.productivityAlwaysGeminiVoice,
            includeCalendar = settings.briefingIncludeCalendar,
            includeBatteryThermal = settings.briefingIncludeBatteryThermal,
            includeNetwork = settings.briefingIncludeNetwork
        )
    }

    private fun handleAppInstallMonitorDirective(directive: String, allowIdleVoice: Boolean = true): Boolean {
        val clean = directive.trim()
        if (clean.isEmpty()) return false
        if (liveClient.isConnected()) {
            return liveClient.sendGuaranteedSpokenDirective(clean)
        }
        if (!allowIdleVoice) return false
        val state = _uiState.value
        if (state.settings.apiKey.isBlank() || !isInternetConnected()) return false
        announceUpdateWithGeminiVoice(clean)
        return true
    }

    fun testAppInstallVoiceAlert() {
        val ok = handleAppInstallMonitorDirective(
            "[TEST APP MONITOR ALERT]: Speak 1 short, natural Hinglish sentence confirming that Venom AI App Install & Uninstall Gemini Live alerts bilkul sahi kaam kar rahe hain.",
            allowIdleVoice = true
        )
        showSnackbar(if (ok) "Speaking via Gemini Live voice..." else "Set Gemini API key & internet to test voice alert.")
    }

    fun clearAppInstallHistory() {
        com.venomai.free.automation.AppInstallMonitorEngine.clearHistory()
        showSnackbar("App install/uninstall history cleared.")
    }

    fun refreshThermalSensor() {
        com.venomai.free.automation.ThermalCoolingEngine.readSnapshot(appContext)
    }

    fun triggerManualCoolDownNow() {
        val s = _uiState.value.settings
        val summary = com.venomai.free.automation.ThermalCoolingEngine.executeRealCoolDown(
            context = appContext,
            pauseScreenVision = s.thermalPauseScreenVision,
            stopIdleLinuxEngine = s.thermalStopIdleLinuxEngine
        )
        showSnackbar("Cool-Down applied: $summary")
        if (s.thermalVoiceAlertsEnabled) {
            val snap = com.venomai.free.automation.ThermalCoolingEngine.readSnapshot(appContext)
            val tempStr = String.format(java.util.Locale.ENGLISH, "%.1f°C", snap.tempCelsius)
            val tips = com.venomai.free.automation.ThermalCoolingEngine.buildContextualTips(snap)
            handleAppInstallMonitorDirective(
                "[THERMAL COOL-DOWN APPLIED]: Phone temperature is $tempStr (${snap.thermalStatusLabel}). Actions done: $summary. Speak 1-2 short natural Hinglish sentences sharing this real temperature, what you paused, and this tip: $tips.",
                allowIdleVoice = true
            )
        }
    }

    fun testThermalVoiceAlert() {
        val snap = com.venomai.free.automation.ThermalCoolingEngine.readSnapshot(appContext)
        val tempStr = String.format(java.util.Locale.ENGLISH, "%.1f°C", snap.tempCelsius)
        val ok = handleAppInstallMonitorDirective(
            "[TEST THERMAL GUARD ALERT]: Current phone temperature is $tempStr (${snap.thermalStatusLabel}). Speak 1 short, natural Hinglish sentence confirming Thermal Cooling Guard alerts are working with this live temperature.",
            allowIdleVoice = true
        )
        showSnackbar(if (ok) "Speaking live thermal alert ($tempStr)..." else "Set Gemini API key & internet to test thermal alert.")
    }

    fun startPomodoroFromSettings() {
        val s = _uiState.value.settings
        com.venomai.free.automation.ProductivityToolsEngine.startPomodoro(
            focusMin = s.pomodoroFocusMinutes,
            breakMin = s.pomodoroBreakMinutes
        )
        showSnackbar("Pomodoro started (${s.pomodoroFocusMinutes}m focus / ${s.pomodoroBreakMinutes}m break)")
    }

    fun stopPomodoroFromSettings() {
        com.venomai.free.automation.ProductivityToolsEngine.stopPomodoro()
        showSnackbar("Pomodoro stopped.")
    }

    fun cancelScheduledReminder(id: String) {
        com.venomai.free.automation.ProductivityToolsEngine.cancelReminder(id)
        showSnackbar("Reminder cancelled.")
    }

    fun speakMorningBriefingNow() {
        viewModelScope.launch(kotlinx.coroutines.Dispatchers.IO) {
            val briefPolicy = com.venomai.free.data.tools.ToolPolicyManager.checkToolAccessFromCache(
                toolName = "morning_daily_briefing",
                overrideTier = _uiState.value.currentEntitlements().effectivePlan
            )
            val res = if (!briefPolicy.allowed) {
                com.venomai.free.data.tools.ToolExecutionResult(briefPolicy.reason, briefPolicy.reason, isError = true)
            } else {
                toolsExecutor.execute("morning_daily_briefing", kotlinx.serialization.json.buildJsonObject {})
            }
            val ok = handleAppInstallMonitorDirective(res.responseText, allowIdleVoice = true)
            showSnackbar(if (ok) "Speaking Morning Briefing via Gemini Live..." else "Set Gemini API key & internet to speak briefing.")
        }
    }

    private fun evaluateThermalGuardTick() {
        val s = _uiState.value.settings
        if (!s.thermalGuardEnabled) return
        val snap = com.venomai.free.automation.ThermalCoolingEngine.readSnapshot(
            context = appContext,
            warningCelsius = s.thermalWarningCelsius.toFloat(),
            autoCoolCelsius = s.thermalAutoCoolCelsius.toFloat()
        )
        if (snap.tempCelsius <= 0f && !snap.thermalStatusAvailable) return
        val now = System.currentTimeMillis()
        val transition = com.venomai.free.automation.ThermalCoolingEngine.consumeTransitionEvent(
            snap = snap,
            warningCelsius = s.thermalWarningCelsius.toFloat()
        )
        val tempStr = if (snap.tempCelsius > 0f) String.format(java.util.Locale.ENGLISH, "%.1f°C", snap.tempCelsius) else "Unavailable"
        val tips = com.venomai.free.automation.ThermalCoolingEngine.buildContextualTips(snap)

        if (transition == com.venomai.free.automation.ThermalEventType.RECOVERY) {
            com.venomai.free.automation.ThermalCoolingEngine.postThermalNotification(
                context = appContext,
                title = "Temperature Back to Normal",
                body = "Battery temperature recovered to $tempStr (Status: ${snap.thermalStatusLabel})."
            )
            return
        }

        if (snap.tempCelsius >= s.thermalAutoCoolCelsius || snap.severity == com.venomai.free.automation.ThermalSeverity.CRITICAL) {
            val summary = com.venomai.free.automation.ThermalCoolingEngine.executeRealCoolDown(
                context = appContext,
                pauseScreenVision = s.thermalPauseScreenVision,
                stopIdleLinuxEngine = s.thermalStopIdleLinuxEngine,
                isActiveBuildRunning = taskAgentState.value.isRunning
            )
            if (com.venomai.free.automation.ThermalCoolingEngine.shouldFireNotification(now)) {
                com.venomai.free.automation.ThermalCoolingEngine.markNotificationSent(now)
                com.venomai.free.automation.ThermalCoolingEngine.postThermalNotification(
                    context = appContext,
                    title = "Auto-Cool Guard Triggered ($tempStr)",
                    body = "$summary. Tip: $tips",
                    isCoolReport = true
                )
            }
            if (s.thermalVoiceAlertsEnabled && com.venomai.free.automation.ThermalCoolingEngine.shouldFireVoiceAlert(now)) {
                com.venomai.free.automation.ThermalCoolingEngine.markVoiceAlertSpoken(now)
                handleAppInstallMonitorDirective(
                    "[AUTO THERMAL COOL-DOWN TRIGGERED]: Battery temperature reached $tempStr (Android status: ${snap.thermalStatusLabel}). Venom applied: $summary. Briefly tell the user in 1-2 short sentences and share this practical tip: $tips.",
                    allowIdleVoice = true
                )
            }
        } else if (snap.tempCelsius >= s.thermalWarningCelsius || snap.severity == com.venomai.free.automation.ThermalSeverity.WARM) {
            if (com.venomai.free.automation.ThermalCoolingEngine.shouldFireNotification(now)) {
                com.venomai.free.automation.ThermalCoolingEngine.markNotificationSent(now)
                com.venomai.free.automation.ThermalCoolingEngine.postThermalNotification(
                    context = appContext,
                    title = "Battery Temperature Warning ($tempStr)",
                    body = "Android thermal status: ${snap.thermalStatusLabel}. Tip: $tips"
                )
            }
            if (s.thermalVoiceAlertsEnabled && com.venomai.free.automation.ThermalCoolingEngine.shouldFireVoiceAlert(now)) {
                com.venomai.free.automation.ThermalCoolingEngine.markVoiceAlertSpoken(now)
                handleAppInstallMonitorDirective(
                    "[THERMAL WARNING]: Battery temperature is $tempStr (Android status: ${snap.thermalStatusLabel}). Briefly alert the user in 1-2 short sentences and share this tip: $tips.",
                    allowIdleVoice = true
                )
            }
        }
    }

    private fun startContinuousLiveScreenVision(respectAutoStartSetting: Boolean = true) {
        if (respectAutoStartSetting && com.venomai.free.automation.ScreenVisionPrivacyGuard.userManualOffLock) {
            companionPrivacyStopped = true
            com.venomai.free.automation.ScreenVisionPrivacyGuard.userScreenVisionEnabled = false
            liveScreenVisionJob?.cancel()
            liveScreenVisionJob = null
            _uiState.update { it.copy(isScreenVisionActive = false, screenVisionPausedSensitiveApp = null) }
            com.venomai.free.overlay.edge.EdgeVisionOverlayController.hide()
            if (liveClient.isConnected()) {
                liveClient.injectSilentContext(
                    "[STRICT SCREEN VISION PRIVACY LOCK — SCREEN VISION IS 100% OFF]: User manually turned Screen Vision OFF. " +
                        "You CANNOT see the screen. If asked about the screen, honestly say Screen Vision is OFF."
                )
            }
            return
        }
        if (respectAutoStartSetting) {
            val autoStart = _uiState.value.settings.screenVisionAutoStartOnLaunch
            companionPrivacyStopped = !autoStart
        }
        val initiallyActive = !companionPrivacyStopped && !companionSleeping
        com.venomai.free.automation.ScreenVisionPrivacyGuard.userScreenVisionEnabled = initiallyActive
        com.venomai.free.automation.ScreenVisionPrivacyGuard.pausedSensitiveApp = null
        _uiState.update { it.copy(isScreenVisionActive = initiallyActive, screenVisionPausedSensitiveApp = null) }
        if (liveClient.isConnected()) {
            if (initiallyActive) {
                liveClient.injectSilentContext(
                    "[SCREEN VISION IS 100% ON]: Screen Vision & 4-side neon glow are ACTIVE right now. " +
                        "NEVER say Screen Vision is OFF while active. Use live screenshots/UI map or call read_screen_tool."
                )
            } else {
                liveClient.injectSilentContext(
                    "[STRICT SCREEN VISION PRIVACY LOCK — SCREEN VISION IS 100% OFF]: Screen Vision is OFF at launch. " +
                        "You CANNOT see the screen until user says 'screen dekho' or taps SCREEN ON."
                )
            }
        }
        syncScreenVisionGlowOverlay(initiallyActive && !com.venomai.free.automation.ThermalCoolingEngine.screenVisionThermalPaused)
        com.venomai.free.brain.DeviceHomeAwarenessEngine.ensureTorchTrackerRegistered(appContext)
        com.venomai.free.automation.AppInstallMonitorEngine.register(appContext) { directive, allowIdleVoice ->
            handleAppInstallMonitorDirective(directive, allowIdleVoice)
        }
        com.venomai.free.automation.TimedActionSchedulerEngine.registerCallbacks(
            onLiveAnnounce = { directive ->
                if (liveClient.isConnected()) liveClient.sendGuaranteedSpokenDirective(directive) else false
            },
            onExecuteStepTool = { stepToolName, stepArgs ->
                val stepPolicy = com.venomai.free.data.tools.ToolPolicyManager.checkToolAccessFromCache(
                    toolName = stepToolName,
                    overrideTier = _uiState.value.currentEntitlements().effectivePlan
                )
                if (!stepPolicy.allowed) {
                    com.venomai.free.data.tools.ToolExecutionResult(stepPolicy.reason, stepPolicy.reason, isError = true)
                } else if (phaseToolRegistry.handles(stepToolName)) {
                    phaseToolRegistry.execute(stepToolName, stepArgs)
                } else {
                    toolsExecutor.execute(stepToolName, stepArgs)
                }
            }
        )
        recentExecutedToolCalls.clear()
        liveScreenVisionJob?.cancel()
        liveScreenVisionJob = viewModelScope.launch(kotlinx.coroutines.Dispatchers.IO) {
            var lastSignature = 0L
            var lastActiveApp = ""
            var lastTorchState: Boolean? = null
            var unchangedFrameStreak = 0
            kotlinx.coroutines.delay(200L)
            while (true) {
                if (!liveClient.isConnected()) break
                if (companionSleeping) {
                    com.venomai.free.overlay.edge.EdgeVisionOverlayController.hide()
                    kotlinx.coroutines.delay(5_000L)
                    continue
                }
                val pm = appContext.getSystemService(android.content.Context.POWER_SERVICE) as? android.os.PowerManager
                val isScreenOn = runCatching { pm?.isInteractive == true }.getOrDefault(true)
                if (!isScreenOn) {
                    com.venomai.free.overlay.edge.EdgeVisionOverlayController.hide()
                    kotlinx.coroutines.delay(6_000L)
                    continue
                }
                val accRunning = com.venomai.free.data.tools.VenomAccessibilityService.isRunning()
                val currentApp = if (accRunning && !companionPrivacyStopped) {
                    com.venomai.free.data.tools.VenomAccessibilityService.captureActiveAppBrief(appContext)
                } else ""
                val curSettings = _uiState.value.settings
                val sensitiveAppLabel = if (!companionPrivacyStopped && curSettings.screenVisionSensitiveAppAutoPause) {
                    com.venomai.free.automation.ScreenVisionPrivacyGuard.detectSensitiveApp(currentApp)
                } else null
                com.venomai.free.automation.ScreenVisionPrivacyGuard.userScreenVisionEnabled = !companionPrivacyStopped
                com.venomai.free.automation.ScreenVisionPrivacyGuard.pausedSensitiveApp = sensitiveAppLabel
                val prevSensitive = _uiState.value.screenVisionPausedSensitiveApp
                if (sensitiveAppLabel != prevSensitive || _uiState.value.isScreenVisionActive != !companionPrivacyStopped) {
                    _uiState.update {
                        it.copy(
                            isScreenVisionActive = !companionPrivacyStopped,
                            screenVisionPausedSensitiveApp = sensitiveAppLabel
                        )
                    }
                    if (sensitiveAppLabel != null && prevSensitive == null) {
                        liveClient.injectSilentContext(
                            "[STRICT PRIVACY AUTO-PAUSE]: User opened sensitive app ($sensitiveAppLabel). Screen Vision is PAUSED — do NOT describe or read this screen."
                        )
                    }
                }
                val shouldShowGlowNow = !companionPrivacyStopped &&
                    com.venomai.free.automation.ScreenVisionPrivacyGuard.userScreenVisionEnabled &&
                    !com.venomai.free.automation.ScreenVisionPrivacyGuard.userManualOffLock &&
                    sensitiveAppLabel == null &&
                    !com.venomai.free.automation.ThermalCoolingEngine.screenVisionThermalPaused
                syncScreenVisionGlowOverlay(shouldShowGlowNow)

                val currentTorch = com.venomai.free.brain.DeviceHomeAwarenessEngine.isTorchCurrentlyOn()
                val appChanged = currentApp.isNotBlank() && currentApp != lastActiveApp
                val torchChanged = currentTorch != null && currentTorch != lastTorchState
                if (appChanged || torchChanged) {
                    lastActiveApp = currentApp
                    lastTorchState = currentTorch
                    val torchTxt = when (currentTorch) { true -> "ON"; false -> "OFF"; null -> "Unknown" }
                    val appTxt = when {
                        companionPrivacyStopped -> "Privacy-Locked"
                        sensitiveAppLabel != null -> "Privacy-Paused ($sensitiveAppLabel)"
                        else -> currentApp.ifBlank { "Unknown" }
                    }
                    liveClient.injectSilentContext(
                        "[LIVE DEVICE STATE SYNC]: Active foreground app is now '$appTxt' | Phone Flashlight/Torch is currently $torchTxt. Always use this exact live truth."
                    )
                }
                if (isScreenOn && accRunning && !companionPrivacyStopped && sensitiveAppLabel == null && !com.venomai.free.automation.ThermalCoolingEngine.screenVisionThermalPaused) {
                    val jpeg = runCatching {
                        com.venomai.free.data.tools.VenomAccessibilityService.captureScreenJpegFast(
                            maxDim = 720,
                            quality = 62
                        )
                    }.getOrNull()
                    if (jpeg != null && jpeg.isNotEmpty()) {
                        var sig = jpeg.size.toLong() * 31L
                        val step = (jpeg.size / 32).coerceAtLeast(1)
                        var idx = 0
                        while (idx < jpeg.size) {
                            sig = sig * 131L + (jpeg[idx].toInt() and 0xFF)
                            idx += step
                        }
                        if (sig != lastSignature || appChanged) {
                            lastSignature = sig
                            unchangedFrameStreak = 0
                            liveClient.sendLiveScreenFrame(jpeg)
                            val (advEngine, advStore) = com.venomai.free.brain.advance.AdvanceBrainRuntime.ensure(appContext)
                            val advCfg = advStore.loadConfig()
                            advEngine.updateConfig(advCfg)
                            if (advCfg.enabled && advCfg.reactToVisualChanges && !companionPrivacyStopped && sensitiveAppLabel == null) {
                                val visualDir = advEngine.onVisualSceneSample(
                                    nowMs = System.currentTimeMillis(),
                                    frameSignature = (sig and 0x7FFFFFFFL).toInt(),
                                    foregroundAppLabel = currentApp,
                                    ctx = buildAdvanceBrainContext(appLabel = currentApp),
                                    persona = currentAdvanceBrainPersona(),
                                    memory = advStore.current()
                                )
                                if (visualDir != null && liveClient.isConnected()) {
                                    addLog("ADV_BRAIN", "Visual reaction: ${visualDir.signalSummary}")
                                    liveClient.sendGuaranteedSpokenDirective(visualDir.promptText)
                                }
                            }
                            // Pair crisp HD visual frame with full UI text/element map so zero screen details are skipped
                            val fullUiMap = runCatching {
                                com.venomai.free.data.tools.VenomAccessibilityService.captureScreenSummary(maxElements = 55)
                            }.getOrDefault("")
                            if (fullUiMap.isNotBlank() && !companionPrivacyStopped && sensitiveAppLabel == null) {
                                liveClient.injectSilentContext(
                                    "[LIVE SCREEN FULL TEXT & UI MAP — SCREEN VISION ON]:\n${fullUiMap.take(2400)}"
                                )
                            }
                        } else {
                            unchangedFrameStreak = (unchangedFrameStreak + 1).coerceAtMost(4)
                        }
                    }
                }

                // Opt-in only proactive screen check-in (OFF by default so AI NEVER talks unprompted)
                val now = System.currentTimeMillis()
                val isListeningIdle = _uiState.value.connectionState == LiveConnectionState.LISTENING
                val userSilentLongEnough = (now - lastConfirmedInputTranscriptAtMs) >= 15_000L
                if (companionAutoSpeechEnabled && !companionPrivacyStopped && isListeningIdle &&
                    userSilentLongEnough && (now - lastProactiveSpeechAtMs >= 30_000L)
                ) {
                    lastProactiveSpeechAtMs = now
                    val appLabel = currentApp.ifBlank { "current screen" }
                    val proactivePrompt =
                        "System opt-in screen check-in: User explicitly enabled proactive screen companion while viewing '$appLabel'. " +
                            "Speak 1 short, genuinely helpful Hinglish suggestion only if useful (do NOT repeat old remarks)."
                    liveClient.sendGuaranteedSpokenDirective(proactivePrompt)
                }

                val nextDelayMs = when {
                    companionPrivacyStopped -> 15_000L
                    unchangedFrameStreak == 0 -> 5_000L
                    unchangedFrameStreak == 1 -> 8_000L
                    unchangedFrameStreak == 2 -> 14_000L
                    else -> 20_000L
                }
                kotlinx.coroutines.delay(nextDelayMs)
            }
        }
    }

    private fun startProactiveHomeMonitor() {
        proactiveHomeMonitorJob?.cancel()
        proactiveHomeMonitorJob = viewModelScope.launch(kotlinx.coroutines.Dispatchers.IO) {
            // Seed initial notification key so old notifications aren't announced on connect
            runCatching {
                val initSnap = com.venomai.free.brain.DeviceHomeAwarenessEngine.captureHomeSnapshot(appContext)
                proactiveHomeState.lastAlertedNotifKey = initSnap.latestNotificationKey
            }
            kotlinx.coroutines.delay(15_000L)
            while (true) {
                if (!liveClient.isConnected()) break
                val snap = runCatching {
                    com.venomai.free.brain.DeviceHomeAwarenessEngine.captureHomeSnapshot(appContext)
                }.getOrNull()
                if (snap != null) {
                    val alert = com.venomai.free.brain.DeviceHomeAwarenessEngine.evaluateProactiveAlert(
                        snapshot = snap,
                        state = proactiveHomeState,
                        girlfriendModeActive = _uiState.value.girlfriendMode.enabled
                    )
                    if (alert != null && (companionAutoSpeechEnabled || alert.type == "FULL_BATTERY") && liveClient.isConnected()) {
                        addLog("HOME", "Proactive alert triggered: ${alert.type}")
                        liveClient.sendTextMessage(alert.promptDirective)
                    }
                }
                runCatching { evaluateThermalGuardTick() }
                kotlinx.coroutines.delay(25_000L)
            }
        }
    }

    private fun buildCombinedAiContext(state: VenomUiState, extra: String = ""): String {
        val homeBlock = com.venomai.free.brain.DeviceHomeAwarenessEngine.buildHomePromptBlock(appContext)
        val rulesBlock = venomRulesStore.buildPromptBlock()
        val musicBlock = musicYouTubeStore.buildAiContextBlock(appContext)
        val modeBlock = venomModeStore.buildPromptBlock(_venomModeConfig.value)
        val moodEnt = PlanEntitlementEngine.resolve(state.licenseState, state.rtdbState.snapshot.freePlanPolicy)
        val moodPaid = com.venomai.free.mood.VenomMoodEngine.isPaidUnlocked(moodEnt)
        val guardedMood = refreshMoodLifecycleGuards(moodPaid)
        val moodBlock = com.venomai.free.mood.VenomMoodEngine.buildMoodPromptBlock(
            state = guardedMood,
            isPaidUnlocked = moodPaid,
            latestUserText = latestUserMoodText
        )
        val favSummary = favoriteContactsRepo.buildAiContextSummary()
        val base = if (state.licenseState.isAdminLicense()) AdminSystemAdvisor.buildDiagnostics(state) else ""
        val isProOrMax = state.licenseState.isAdminLicense() ||
            state.licenseState.planTier == com.venomai.free.data.model.PlanTier.PRO ||
            state.licenseState.planTier == com.venomai.free.data.model.PlanTier.MAX
        val secretCfg = _secretGfConfig.value
        val secretBlock = if (secretCfg.enabled) {
            val mood = com.venomai.free.secret.HumanEmotionEngine.computeMood(
                latestUserText = latestUserMoodText,
                lastChatAtMs = secretCfg.lastChatAtMs
            )
            com.venomai.free.secret.HumanEmotionEngine.buildSessionPrompt(
                config = secretCfg,
                isProOrMaxPlan = isProOrMax,
                sessionForcedFriendlyDueToMinor = sessionForcedFriendlyDueToMinor,
                mood = mood
            )
        } else ""
        val dailyLimitSec = state.rtdbState.snapshot.freePlanPolicy.dailyVoiceMinutes.coerceIn(1, 1440) * 60
        val nudge = com.venomai.free.data.model.EmotionalQuotaNudgeEngine.evaluate(
            licenseState = state.licenseState,
            dailyLimitSeconds = dailyLimitSec,
            secondsUsedToday = state.dailyVoiceSecondsUsed
        )
        val nudgeBlock = nudge.spokenPromptDirective
        val nowMs = System.currentTimeMillis()
        val daysLeft = if (state.licenseState.expiresAtMs > nowMs) {
            ((state.licenseState.expiresAtMs - nowMs) / 86_400_000L).toInt().coerceAtLeast(1)
        } else {
            0
        }
        val proPrice = state.rtdbState.snapshot.plans
            .firstOrNull { it.id.equals("PRO", ignoreCase = true) }
            ?.let { kotlin.math.round(it.effectivePriceInr()).toInt().toString() }
            .orEmpty()
        val adminVoiceBlock = com.venomai.free.data.remote.AdminPhaseBPolicyEvaluator.buildLiveVoiceDirectivesBlock(
            greetings = state.rtdbState.snapshot.voiceGreetings,
            vars = com.venomai.free.data.remote.GreetingTemplateVariables(
                userName = state.userProfile.nickname.ifBlank { state.userProfile.name },
                planName = state.licenseState.planTier.name,
                daysLeft = daysLeft,
                newVersion = state.rtdbState.snapshot.versionPolicy.latestVersionName,
                priceInr = proPrice
            ),
            hasUpdateAvailable = state.updateState is UpdateUiState.UpdateRequired,
            isFreeUnlicensed = !state.licenseState.hasActivePaidOrEvalAccess(),
            isPlanExpired = state.licenseState.status == com.venomai.free.data.model.LicenseStatus.EXPIRED
        )
        // Top priority order: Mandatory Venom Rules -> Admin Realtime Prompt/Greetings -> Quota/Renewal Emotional Nudge -> Music/YouTube Prefs -> Mode -> Favourites -> Secret GF -> Admin Diagnostics
        val ytBlock = com.venomai.free.youtube.YouTubeAutomationEngine.buildAiContextSummary(_youtubeState.value)
        val keyboardBlock = com.venomai.free.keyboard.VenomKeyboardBridge.buildLiveStatusPromptBlock(
            context = appContext,
            isPaidPlan = isKeyboardPaidUnlocked()
        )
        val githubOpsBlock = if (state.licenseState.isAdminLicense() || state.licenseState.isOwnerMasterBypass()) {
            com.venomai.free.githubops.GitHubOpsRuntime.buildLivePromptBlock()
        } else ""
        val notesBlock = com.venomai.free.notes.VenomNotesRuntime.buildAiContextBlock(appContext)
        return listOf(githubOpsBlock, notesBlock, keyboardBlock, homeBlock, rulesBlock, adminVoiceBlock, moodBlock, nudgeBlock, ytBlock, musicBlock, modeBlock, favSummary, secretBlock, extra, base)
            .filter { it.isNotBlank() }
            .joinToString("\n\n")
    }

    fun getEffectiveGoogleAiStudioUrl(): String =
        com.venomai.free.data.remote.AdminPhaseBPolicyEvaluator.resolveGoogleAiStudioUrl(
            _uiState.value.rtdbState.snapshot.apiGovernance
        )

    fun getEffectiveYoutubeTutorialUrl(): String =
        com.venomai.free.data.remote.AdminPhaseBPolicyEvaluator.resolveYoutubeTutorialUrl(
            _uiState.value.rtdbState.snapshot.apiGovernance
        )

    fun getEffectiveDailyImageQuota(): Int =
        com.venomai.free.data.remote.AdminPhaseBPolicyEvaluator.resolveDailyImageQuota(
            tier = _uiState.value.currentEntitlements().effectivePlan,
            governance = _uiState.value.rtdbState.snapshot.apiGovernance
        )

    private fun phaseCPrefs() =
        appContext.getSharedPreferences("venom_phase_c_prefs", android.content.Context.MODE_PRIVATE)

    private fun refreshDailyStreakState(config: com.venomai.free.data.remote.RemoteDailyStreakConfig) {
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

    fun getEffectiveFreeDailyVoiceLimitSeconds(): Int {
        val baseSec = _uiState.value.rtdbState.snapshot.freePlanPolicy.dailyVoiceMinutes.coerceIn(1, 1440) * 60
        val bonusSec = _uiState.value.dailyStreakBonusMinutes.coerceAtLeast(0) * 60
        return baseSec + bonusSec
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

    fun dismissSponsorCard() {
        val sig = _uiState.value.rtdbState.snapshot.sponsorCard.signature()
        _uiState.update { it.copy(dismissedSponsorSignature = sig) }
    }

    fun getLiveFaqItems(): List<com.venomai.free.data.remote.RemoteFaqItem> =
        _uiState.value.rtdbState.snapshot.onboardingFaq.faqItems

    fun getLiveConsentDisclosureText(): String =
        _uiState.value.rtdbState.snapshot.onboardingFaq.consentDisclosureText

    private fun maybeAutoDetectMoodSilently(userText: String, isLiveSession: Boolean) {
        val current = _venomMoodState.value
        if (!current.featureEnabled || !current.voiceSwitchingEnabled) return
        val nowMs = System.currentTimeMillis()
        if (nowMs - lastSilentMoodAutoShiftMs < 15_000L) return
        val detectedId = com.venomai.free.mood.VenomMoodEngine.detectMoodIdFromConversation(userText) ?: return
        if (detectedId == current.activeMoodId) return
        val ent = _uiState.value.currentEntitlements()
        val isPaid = com.venomai.free.mood.VenomMoodEngine.isPaidUnlocked(ent)
        val res = com.venomai.free.mood.VenomMoodEngine.selectMood(
            state = current,
            moodIdOrQuery = detectedId,
            isPaidUnlocked = isPaid,
            todayLocalDate = venomMoodStore.todayIsoDate()
        )
        if (res is com.venomai.free.mood.MoodSelectionResult.Success) {
            lastSilentMoodAutoShiftMs = nowMs
            _venomMoodState.value = res.updatedState
            venomMoodStore.save(res.updatedState)
            if (isLiveSession && liveClient.isConnected()) {
                liveClient.injectSilentContext(
                    com.venomai.free.mood.VenomMoodEngine.buildLiveMoodSwitchInjection(
                        res.mood,
                        silentAutoDetected = true
                    )
                )
            }
        }
    }

    private fun refreshMoodLifecycleGuards(isPaidUnlocked: Boolean): com.venomai.free.mood.VenomMoodState {
        val current = _venomMoodState.value
        val today = venomMoodStore.todayIsoDate()
        val guarded = com.venomai.free.mood.VenomMoodEngine.applyLifecycleGuards(
            state = current,
            isPaidUnlocked = isPaidUnlocked,
            todayLocalDate = today
        )
        if (guarded != current) {
            _venomMoodState.value = guarded
            venomMoodStore.save(guarded)
        }
        return guarded
    }

    private fun resolveMoodVoiceForNextSession(
        fallbackVoice: String,
        ent: com.venomai.free.data.model.PlanEntitlements
    ): String {
        val isPaid = com.venomai.free.mood.VenomMoodEngine.isPaidUnlocked(ent)
        val guarded = refreshMoodLifecycleGuards(isPaid)
        if (!guarded.featureEnabled || !guarded.voiceSwitchingEnabled) return fallbackVoice
        val active = com.venomai.free.mood.VenomMoodEngine.resolveActiveMood(guarded, isPaid)
        return active.preferredVoiceId?.takeIf { it.isNotBlank() } ?: fallbackVoice
    }

    private fun executeSetMoodTool(
        call: LiveFunctionCall,
        isLiveSession: Boolean
    ): ToolExecutionResult {
        val currentUi = _uiState.value
        val ent = PlanEntitlementEngine.resolve(currentUi.licenseState, currentUi.rtdbState.snapshot.freePlanPolicy)
        val isPaid = com.venomai.free.mood.VenomMoodEngine.isPaidUnlocked(ent)
        val guarded = refreshMoodLifecycleGuards(isPaid)
        val action = call.args["action"]?.jsonPrimitive?.contentOrNull?.trim()?.lowercase().orEmpty()
        val rawMood = if (action == "reset") {
            com.venomai.free.mood.VenomMoodCatalog.DEFAULT_MOOD_ID
        } else {
            call.args["mood"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
        }
        if (rawMood.isBlank()) {
            return ToolExecutionResult(
                responseText = "Please specify a mood name such as Normal, Happy, Sad, Angry, Tired, or Focus.",
                chatNotice = "mood required",
                isError = true
            )
        }
        return when (
            val res = com.venomai.free.mood.VenomMoodEngine.selectMood(
                state = guarded,
                moodIdOrQuery = rawMood,
                isPaidUnlocked = isPaid,
                todayLocalDate = venomMoodStore.todayIsoDate()
            )
        ) {
            is com.venomai.free.mood.MoodSelectionResult.Success -> {
                _venomMoodState.value = res.updatedState
                venomMoodStore.save(res.updatedState)
                if (isLiveSession && liveClient.isConnected()) {
                    liveClient.injectSilentContext(
                        com.venomai.free.mood.VenomMoodEngine.buildLiveMoodSwitchInjection(res.mood)
                    )
                }
                ToolExecutionResult(
                    responseText = "Mood switched to ${res.mood.emoji} ${res.mood.name}. Tone adapted immediately without dropping the session.",
                    chatNotice = "Mood: ${res.mood.emoji} ${res.mood.name}",
                    isError = false
                )
            }
            is com.venomai.free.mood.MoodSelectionResult.LockedPaid -> {
                ToolExecutionResult(
                    responseText = "${res.mood.emoji} ${res.mood.name} is a PRO/MAX mood. Free plan includes Normal, Happy, Sad, Angry, Tired, and Focus. Upgrade to PRO or MAX to unlock all 25 moods and Custom Mood Studio.",
                    chatNotice = "PRO mood locked: ${res.mood.name}",
                    isError = true
                )
            }
            com.venomai.free.mood.MoodSelectionResult.FeatureDisabled -> {
                ToolExecutionResult(
                    responseText = "Venom Mood is currently turned OFF in settings.",
                    chatNotice = "Venom Mood OFF",
                    isError = true
                )
            }
            is com.venomai.free.mood.MoodSelectionResult.NotFound -> {
                ToolExecutionResult(
                    responseText = "Mood '${res.query}' was not found. Available free moods: Normal, Happy, Sad, Angry, Tired, Focus.",
                    chatNotice = "mood not found",
                    isError = true
                )
            }
        }
    }

    fun selectMoodFromUi(moodId: String) {
        val currentUi = _uiState.value
        val ent = PlanEntitlementEngine.resolve(currentUi.licenseState, currentUi.rtdbState.snapshot.freePlanPolicy)
        val isPaid = com.venomai.free.mood.VenomMoodEngine.isPaidUnlocked(ent)
        val guarded = refreshMoodLifecycleGuards(isPaid)
        when (
            val res = com.venomai.free.mood.VenomMoodEngine.selectMood(
                state = guarded,
                moodIdOrQuery = moodId,
                isPaidUnlocked = isPaid,
                todayLocalDate = venomMoodStore.todayIsoDate()
            )
        ) {
            is com.venomai.free.mood.MoodSelectionResult.Success -> {
                _venomMoodState.value = res.updatedState
                venomMoodStore.save(res.updatedState)
                if (liveClient.isConnected()) {
                    liveClient.injectSilentContext(
                        com.venomai.free.mood.VenomMoodEngine.buildLiveMoodSwitchInjection(res.mood)
                    )
                }
                showSnackbar("Mood set to ${res.mood.emoji} ${res.mood.name}")
            }
            is com.venomai.free.mood.MoodSelectionResult.LockedPaid -> {
                showSnackbar("${res.mood.emoji} ${res.mood.name} requires PRO or MAX plan.")
            }
            com.venomai.free.mood.MoodSelectionResult.FeatureDisabled -> {
                showSnackbar("Turn ON Venom Mood in Menu Hub -> Venom Mood first.")
            }
            is com.venomai.free.mood.MoodSelectionResult.NotFound -> {
                showSnackbar("Mood not found.")
            }
        }
    }

    fun resetMoodToNormal() {
        selectMoodFromUi(com.venomai.free.mood.VenomMoodCatalog.DEFAULT_MOOD_ID)
    }

    fun updateMoodSettings(transform: (com.venomai.free.mood.VenomMoodState) -> com.venomai.free.mood.VenomMoodState) {
        val updated = transform(_venomMoodState.value)
        _venomMoodState.value = updated
        venomMoodStore.save(updated)
    }

    fun saveCustomMoodFromUi(
        existingId: String?,
        name: String,
        emoji: String,
        stylePrompt: String,
        accentColorHex: Long,
        preferredVoiceId: String
    ) {
        val currentUi = _uiState.value
        val ent = PlanEntitlementEngine.resolve(currentUi.licenseState, currentUi.rtdbState.snapshot.freePlanPolicy)
        val isPaid = com.venomai.free.mood.VenomMoodEngine.isPaidUnlocked(ent)
        when (
            val res = com.venomai.free.mood.VenomMoodEngine.upsertCustomMood(
                state = _venomMoodState.value,
                isPaidUnlocked = isPaid,
                existingId = existingId,
                name = name,
                emoji = emoji,
                stylePrompt = stylePrompt,
                accentColorHex = accentColorHex,
                preferredVoiceId = preferredVoiceId
            )
        ) {
            is com.venomai.free.mood.CustomMoodMutationResult.Success -> {
                _venomMoodState.value = res.updatedState
                venomMoodStore.save(res.updatedState)
                showSnackbar("Saved custom mood: ${res.customMood.emoji} ${res.customMood.name}")
            }
            com.venomai.free.mood.CustomMoodMutationResult.LockedPaid -> {
                showSnackbar("Custom Mood Studio requires PRO or MAX plan.")
            }
            com.venomai.free.mood.CustomMoodMutationResult.LimitReached -> {
                showSnackbar("Maximum ${com.venomai.free.mood.VenomMoodCatalog.MAX_CUSTOM_MOODS} custom moods reached.")
            }
            is com.venomai.free.mood.CustomMoodMutationResult.InvalidInput -> {
                showSnackbar(res.reason)
            }
        }
    }

    fun deleteCustomMoodFromUi(customMoodId: String) {
        val updated = com.venomai.free.mood.VenomMoodEngine.deleteCustomMood(_venomMoodState.value, customMoodId)
        _venomMoodState.value = updated
        venomMoodStore.save(updated)
        showSnackbar("Custom mood deleted.")
    }

    private fun executeGetMoodTool(): ToolExecutionResult {
        val currentUi = _uiState.value
        val ent = PlanEntitlementEngine.resolve(currentUi.licenseState, currentUi.rtdbState.snapshot.freePlanPolicy)
        val isPaid = com.venomai.free.mood.VenomMoodEngine.isPaidUnlocked(ent)
        val guarded = refreshMoodLifecycleGuards(isPaid)
        val active = com.venomai.free.mood.VenomMoodEngine.resolveActiveMood(guarded, isPaid)
        val statusText = if (guarded.featureEnabled) "ON" else "OFF"
        val customCount = guarded.customMoods.size
        return ToolExecutionResult(
            responseText = "Active mood: ${active.emoji} ${active.name} (${active.category.label}). Venom Mood is $statusText. Plan access: ${if (isPaid) "All 25 built-in + $customCount custom moods unlocked" else "6 Free moods (Normal, Happy, Sad, Angry, Tired, Focus)"}.",
            chatNotice = "Current mood: ${active.emoji} ${active.name}",
            isError = false
        )
    }

    private fun buildInitialTelegramUiState(): com.venomai.free.telegram.TelegramRuntimeUiState {
        val cfg = telegramAutomationStore.loadConfig()
        val token = telegramAutomationStore.loadBotToken()
        return com.venomai.free.telegram.TelegramRuntimeUiState(
            config = cfg,
            hasBotToken = token.isNotBlank(),
            maskedTokenPreview = com.venomai.free.telegram.TelegramAutomationEngine.maskBotToken(token)
        )
    }

    fun updateTelegramConfig(
        transform: (com.venomai.free.telegram.TelegramAutomationConfig) -> com.venomai.free.telegram.TelegramAutomationConfig
    ) {
        val updated = transform(_telegramState.value.config)
        telegramAutomationStore.saveConfig(updated)
        _telegramState.update { it.copy(config = updated) }
    }

    fun saveAndVerifyTelegramBotToken(rawToken: String) {
        val clean = rawToken.trim()
        if (!com.venomai.free.telegram.TelegramAutomationEngine.isPlausibleBotToken(clean)) {
            _telegramState.update { it.copy(statusMessage = "Invalid BotFather token format (expected 123456:AAH...).") }
            return
        }
        viewModelScope.launch {
            _telegramState.update { it.copy(isBusy = true, statusMessage = "Verifying Telegram bot...") }
            val meRes = telegramApiClient.getMe(clean)
            if (!meRes.success || meRes.data == null) {
                _telegramState.update {
                    it.copy(isBusy = false, statusMessage = "Verification failed: ${meRes.errorMessage}")
                }
                return@launch
            }
            telegramAutomationStore.saveBotToken(clean)
            val updatesRes = telegramApiClient.getUpdates(clean, offset = 0L, limit = 25)
            val currentCfg = _telegramState.value.config
            val mergedChats = if (updatesRes.success && updatesRes.data != null) {
                com.venomai.free.telegram.TelegramAutomationEngine.mergeDiscoveredChats(
                    currentCfg.savedChats,
                    updatesRes.data.discoveredChats
                )
            } else currentCfg.savedChats
            val nextCfg = currentCfg.copy(
                enabled = true,
                botUsername = meRes.data.username,
                botDisplayName = meRes.data.firstName,
                savedChats = mergedChats,
                lastVerifiedAtMs = System.currentTimeMillis()
            )
            telegramAutomationStore.saveConfig(nextCfg)
            _telegramState.update {
                it.copy(
                    config = nextCfg,
                    hasBotToken = true,
                    maskedTokenPreview = com.venomai.free.telegram.TelegramAutomationEngine.maskBotToken(clean),
                    recentUpdates = updatesRes.data?.updates.orEmpty(),
                    isBusy = false,
                    statusMessage = "Verified @${meRes.data.username}! Discovered ${mergedChats.size} chat(s)."
                )
            }
            showSnackbar("Telegram bot @${meRes.data.username} connected!")
        }
    }

    fun clearTelegramBotToken() {
        telegramAutomationStore.clearBotToken()
        val nextCfg = _telegramState.value.config.copy(botUsername = "", botDisplayName = "", lastVerifiedAtMs = 0L)
        telegramAutomationStore.saveConfig(nextCfg)
        _telegramState.update {
            it.copy(
                config = nextCfg,
                hasBotToken = false,
                maskedTokenPreview = "",
                statusMessage = "Bot token removed from encrypted vault."
            )
        }
        showSnackbar("Telegram bot token removed.")
    }

    fun discoverTelegramChatsAndUpdates() {
        val token = telegramAutomationStore.loadBotToken()
        if (token.isBlank()) {
            _telegramState.update { it.copy(statusMessage = "Please save a BotFather token first.") }
            return
        }
        viewModelScope.launch {
            _telegramState.update { it.copy(isBusy = true, statusMessage = "Fetching Telegram chats & updates...") }
            val res = telegramApiClient.getUpdates(token, offset = 0L, limit = 25)
            if (!res.success || res.data == null) {
                _telegramState.update { it.copy(isBusy = false, statusMessage = "Error: ${res.errorMessage}") }
                return@launch
            }
            val merged = com.venomai.free.telegram.TelegramAutomationEngine.mergeDiscoveredChats(
                _telegramState.value.config.savedChats,
                res.data.discoveredChats
            )
            val nextCfg = _telegramState.value.config.copy(savedChats = merged)
            telegramAutomationStore.saveConfig(nextCfg)
            _telegramState.update {
                it.copy(
                    config = nextCfg,
                    recentUpdates = res.data.updates,
                    isBusy = false,
                    statusMessage = "Synced ${merged.size} chat(s) & ${res.data.updates.size} recent update(s)."
                )
            }
        }
    }

    fun addManualTelegramChat(chatId: String, alias: String) {
        val cleanId = chatId.trim()
        val cleanAlias = alias.trim()
        if (cleanId.isBlank() || cleanAlias.isBlank()) return
        val newItem = com.venomai.free.telegram.TelegramSavedChat(
            chatId = cleanId,
            alias = cleanAlias,
            title = cleanAlias,
            chatType = if (cleanId.startsWith("@") || cleanId.startsWith("-100")) "channel" else "private"
        )
        val merged = com.venomai.free.telegram.TelegramAutomationEngine.mergeDiscoveredChats(
            _telegramState.value.config.savedChats,
            listOf(newItem)
        )
        updateTelegramConfig { it.copy(savedChats = merged) }
        showSnackbar("Saved Telegram chat: $cleanAlias")
    }

    fun deleteSavedTelegramChat(chatId: String) {
        updateTelegramConfig { cfg -> cfg.copy(savedChats = cfg.savedChats.filterNot { it.chatId == chatId }) }
        showSnackbar("Removed saved Telegram chat.")
    }

    fun sendTelegramTestMessage(chatId: String, message: String) {
        val token = telegramAutomationStore.loadBotToken()
        if (token.isBlank()) {
            showSnackbar("Save a BotFather token first.")
            return
        }
        viewModelScope.launch {
            _telegramState.update { it.copy(isBusy = true, statusMessage = "Sending test message...") }
            val res = telegramApiClient.sendMessage(token, chatId, message)
            _telegramState.update {
                it.copy(
                    isBusy = false,
                    statusMessage = if (res.success) "Test message sent successfully!" else "Failed: ${res.errorMessage}"
                )
            }
            showSnackbar(if (res.success) "Telegram test message sent!" else "Telegram send failed: ${res.errorMessage}")
        }
    }

    private suspend fun executeTelegramAutomationTool(call: LiveFunctionCall): ToolExecutionResult {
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

    fun reloadFavoriteContacts() {
        _uiState.update {
            it.copy(
                favoriteContacts = favoriteContactsRepo.getContacts(),
                favoriteContactsSettings = favoriteContactsRepo.getSettings()
            )
        }
    }

    fun addFavoriteContact(contact: FavoriteContact): FavoriteContactMutationResult {
        val res = favoriteContactsRepo.addContact(contact)
        if (res is FavoriteContactMutationResult.Success) {
            reloadFavoriteContacts()
            _uiState.update { it.copy(snackbarMessage = res.message) }
        }
        return res
    }

    fun updateFavoriteContact(contact: FavoriteContact): FavoriteContactMutationResult {
        val res = favoriteContactsRepo.updateContact(contact)
        if (res is FavoriteContactMutationResult.Success) {
            reloadFavoriteContacts()
            _uiState.update { it.copy(snackbarMessage = res.message) }
        }
        return res
    }

    fun deleteFavoriteContact(contactId: String) {
        if (favoriteContactsRepo.deleteContact(contactId)) {
            reloadFavoriteContacts()
            _uiState.update { it.copy(snackbarMessage = "Contact removed from Favorite Contacts.") }
        }
    }

    fun updateFavoriteContactsSettings(transform: (FavoriteContactsSettings) -> FavoriteContactsSettings) {
        val next = transform(favoriteContactsRepo.getSettings())
        favoriteContactsRepo.saveSettings(next)
        _uiState.update { it.copy(favoriteContactsSettings = next) }
    }

    fun callFavoriteContact(contact: FavoriteContact) {
        val res = FavoriteContactsActions.launchCall(appContext, contact.phoneNumber)
        val msg = res.getOrElse { it.localizedMessage ?: "Unable to call ${contact.name}" }
        if (_uiState.value.favoriteContactsSettings.showActionNotifications || res.isFailure) {
            _uiState.update { it.copy(snackbarMessage = msg) }
        }
        addLog("FAVORITE_CONTACTS", "Call ${contact.name}: $msg", isError = res.isFailure)
    }

    fun openFavoriteContactWhatsApp(contact: FavoriteContact, message: String = "") {
        val res = FavoriteContactsActions.launchWhatsAppChat(appContext, contact.effectiveWhatsAppNumber(), message)
        val msg = res.getOrElse { it.localizedMessage ?: "Unable to open WhatsApp for ${contact.name}" }
        if (_uiState.value.favoriteContactsSettings.showActionNotifications || res.isFailure) {
            _uiState.update { it.copy(snackbarMessage = msg) }
        }
        addLog("FAVORITE_CONTACTS", "WhatsApp ${contact.name}: $msg", isError = res.isFailure)
    }

    // === YOUTUBE DATA API v3 AUTOMATION (PRO / MAX) ===
    private fun refreshYouTubeUiState(isBusy: Boolean = false, statusMessage: String = _youtubeState.value.statusMessage) {
        _youtubeState.value = youtubeStore.buildState(isBusy = isBusy, statusMessage = statusMessage)
    }

    fun saveYouTubeApiKey(rawKey: String) {
        val clean = rawKey.trim()
        if (clean.length < 20) {
            refreshYouTubeUiState(statusMessage = "Please enter a valid YouTube Data API v3 key.")
            return
        }
        youtubeStore.saveApiKey(clean)
        refreshYouTubeUiState(statusMessage = "YouTube Data API v3 key saved securely.")
    }

    fun clearYouTubeApiKey() {
        youtubeStore.clearApiKey()
        toggleYouTubeAutoMonitor(false, _youtubeState.value.config.monitorIntervalMinutes)
        refreshYouTubeUiState(statusMessage = "YouTube Data API key removed.")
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

    fun toggleYouTubeAutoMonitor(enabled: Boolean, intervalMinutes: Int) {
        val safeMins = intervalMinutes.coerceIn(15, 360)
        val updated = youtubeStore.loadConfig().copy(
            autoMonitorEnabled = enabled,
            monitorIntervalMinutes = safeMins
        )
        youtubeStore.saveConfig(updated)
        com.venomai.free.youtube.YouTubeMonitorWorker.syncSchedule(appContext, enabled, safeMins)
        refreshYouTubeUiState(
            statusMessage = if (enabled) "Background YouTube monitor active (every ${safeMins}m)." else "Background YouTube monitor paused."
        )
    }

    fun addTrackedYouTubeChannel(rawHandleOrId: String, isOwnChannel: Boolean) {
        val apiKey = youtubeStore.loadApiKey()
        if (apiKey.isBlank()) {
            refreshYouTubeUiState(statusMessage = "Save your YouTube Data API v3 key first.")
            return
        }
        val existing = youtubeStore.loadTrackedChannels()
        if (existing.size >= com.venomai.free.youtube.YouTubeAutomationEngine.MAX_WATCHLIST_CHANNELS) {
            refreshYouTubeUiState(statusMessage = "Watchlist full (max ${com.venomai.free.youtube.YouTubeAutomationEngine.MAX_WATCHLIST_CHANNELS} channels).")
            return
        }
        refreshYouTubeUiState(isBusy = true, statusMessage = "Fetching channel from YouTube...")
        viewModelScope.launch {
            val res = youtubeApiClient.fetchChannelWithRecentVideos(
                apiKey = apiKey,
                handleOrId = rawHandleOrId,
                isOwnChannel = isOwnChannel
            )
            youtubeStore.recordQuotaUnits(3)
            val ch = res.getOrNull()
            if (ch != null) {
                val merged = (existing.filterNot { it.channelId == ch.channelId } + ch)
                    .sortedByDescending { it.isOwnChannel }
                youtubeStore.saveTrackedChannels(merged)
                if (isOwnChannel) {
                    youtubeStore.saveConfig(youtubeStore.loadConfig().copy(ownChannelHandle = ch.handle))
                }
                refreshYouTubeUiState(isBusy = false, statusMessage = "Tracking ${ch.title} (${ch.handle}).")
            } else {
                refreshYouTubeUiState(isBusy = false, statusMessage = res.exceptionOrNull()?.message ?: "Failed to fetch channel.")
            }
        }
    }

    fun removeTrackedYouTubeChannel(channelId: String) {
        val remaining = youtubeStore.loadTrackedChannels().filterNot { it.channelId == channelId }
        youtubeStore.saveTrackedChannels(remaining)
        refreshYouTubeUiState(statusMessage = "Channel removed from watchlist.")
    }

    fun syncAllYouTubeChannels() {
        val apiKey = youtubeStore.loadApiKey()
        val channels = youtubeStore.loadTrackedChannels()
        if (apiKey.isBlank() || channels.isEmpty()) {
            refreshYouTubeUiState(statusMessage = "Add API key and at least one channel first.")
            return
        }
        refreshYouTubeUiState(isBusy = true, statusMessage = "Syncing ${channels.size} channel(s)...")
        viewModelScope.launch {
            val updated = mutableListOf<com.venomai.free.youtube.TrackedYouTubeChannel>()
            val newEvents = mutableListOf<com.venomai.free.youtube.YouTubeMonitorEvent>()
            var quota = 0
            for (ch in channels) {
                val res = youtubeApiClient.fetchChannelWithRecentVideos(
                    apiKey = apiKey,
                    handleOrId = ch.channelId.ifBlank { ch.handle },
                    isOwnChannel = ch.isOwnChannel,
                    previous = ch
                )
                quota += 3
                val fresh = res.getOrNull()
                if (fresh != null) {
                    updated.add(fresh)
                    newEvents.addAll(com.venomai.free.youtube.YouTubeAutomationEngine.detectMonitorEvents(ch, fresh))
                } else {
                    updated.add(ch)
                }
            }
            youtubeStore.saveTrackedChannels(updated)
            youtubeStore.recordQuotaUnits(quota)
            youtubeStore.saveConfig(youtubeStore.loadConfig().copy(lastMonitorCheckMs = System.currentTimeMillis()))
            if (newEvents.isNotEmpty()) youtubeStore.appendMonitorEvents(newEvents)
            val msg = if (newEvents.isNotEmpty()) {
                "Synced ${updated.size} channels — ${newEvents.size} new alert(s) detected."
            } else {
                "Synced ${updated.size} channels. No new alerts."
            }
            refreshYouTubeUiState(isBusy = false, statusMessage = msg)
        }
    }

    fun loadYouTubeVideoComments(videoId: String, videoTitle: String) {
        val apiKey = youtubeStore.loadApiKey()
        if (apiKey.isBlank()) {
            refreshYouTubeUiState(statusMessage = "YouTube Data API key is required.")
            return
        }
        refreshYouTubeUiState(isBusy = true, statusMessage = "Loading comments...")
        viewModelScope.launch {
            val res = youtubeApiClient.fetchVideoComments(apiKey, videoId, videoTitle)
            youtubeStore.recordQuotaUnits(1)
            val list = res.getOrNull()
            if (list != null) {
                youtubeStore.saveRecentComments(list)
                refreshYouTubeUiState(isBusy = false, statusMessage = "Loaded ${list.size} comment(s) from '$videoTitle'.")
            } else {
                refreshYouTubeUiState(isBusy = false, statusMessage = res.exceptionOrNull()?.message ?: "Could not load comments.")
            }
        }
    }

    fun updateYouTubeCommentDraft(commentId: String, draft: String, selected: Boolean) {
        val updated = youtubeStore.loadRecentComments().map { c ->
            if (c.commentId == commentId) c.copy(draftReply = draft, selectedForBatch = selected) else c
        }
        youtubeStore.saveRecentComments(updated)
        refreshYouTubeUiState()
    }

    fun postSingleYouTubeCommentReply(commentId: String, replyText: String) {
        val token = youtubeStore.loadOAuthToken()
        if (token.isBlank()) {
            refreshYouTubeUiState(statusMessage = "Connect YouTube OAuth token to post replies.")
            return
        }
        refreshYouTubeUiState(isBusy = true, statusMessage = "Posting reply to YouTube...")
        viewModelScope.launch {
            val res = youtubeApiClient.postCommentReply(token, commentId, replyText)
            youtubeStore.recordQuotaUnits(50)
            if (res.isSuccess) {
                val updated = youtubeStore.loadRecentComments().map { c ->
                    if (c.commentId == commentId) c.copy(replied = true, selectedForBatch = false) else c
                }
                youtubeStore.saveRecentComments(updated)
                refreshYouTubeUiState(isBusy = false, statusMessage = "Reply posted live on YouTube.")
            } else {
                refreshYouTubeUiState(isBusy = false, statusMessage = res.exceptionOrNull()?.message ?: "Reply failed.")
            }
        }
    }

    fun postBatchYouTubeCommentReplies() {
        val token = youtubeStore.loadOAuthToken()
        if (token.isBlank()) {
            refreshYouTubeUiState(statusMessage = "Connect YouTube OAuth token to post batch replies.")
            return
        }
        val targets = youtubeStore.loadRecentComments().filter { it.selectedForBatch && it.draftReply.isNotBlank() && !it.replied }
        if (targets.isEmpty()) return
        refreshYouTubeUiState(isBusy = true, statusMessage = "Posting ${targets.size} approved replies...")
        viewModelScope.launch {
            var successCount = 0
            val repliedIds = mutableSetOf<String>()
            for (item in targets) {
                val res = youtubeApiClient.postCommentReply(token, item.commentId, item.draftReply)
                youtubeStore.recordQuotaUnits(50)
                if (res.isSuccess) {
                    successCount++
                    repliedIds.add(item.commentId)
                }
            }
            val updated = youtubeStore.loadRecentComments().map { c ->
                if (c.commentId in repliedIds) c.copy(replied = true, selectedForBatch = false) else c
            }
            youtubeStore.saveRecentComments(updated)
            refreshYouTubeUiState(isBusy = false, statusMessage = "Posted $successCount of ${targets.size} comment replies.")
        }
    }

    fun setOwnYouTubeChannel(channelId: String) {
        val chosen = youtubeStore.setOwnChannel(channelId)
        if (chosen != null) {
            refreshYouTubeUiState(statusMessage = "${chosen.title.ifBlank { chosen.handle }} set as My Own Channel.")
        }
    }

    fun updateYouTubeVideoMetadata(videoId: String, title: String, description: String, tagsCsv: String) {
        val token = youtubeStore.loadOAuthToken()
        if (token.isBlank()) {
            refreshYouTubeUiState(statusMessage = "Connect YouTube OAuth token to edit video SEO.")
            return
        }
        val tags = tagsCsv.split(",").map { it.trim() }.filter { it.isNotEmpty() }
        refreshYouTubeUiState(isBusy = true, statusMessage = "Updating video SEO on YouTube...")
        viewModelScope.launch {
            val res = youtubeApiClient.updateVideoMetadata(token, videoId, title, description, tags)
            youtubeStore.recordQuotaUnits(50)
            if (res.isSuccess) {
                refreshYouTubeUiState(isBusy = false, statusMessage = "Video metadata updated live on YouTube.")
            } else {
                refreshYouTubeUiState(isBusy = false, statusMessage = res.exceptionOrNull()?.message ?: "Metadata update failed.")
            }
        }
    }

    private suspend fun executeYouTubeAutomationTool(call: LiveFunctionCall): ToolExecutionResult {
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
}
