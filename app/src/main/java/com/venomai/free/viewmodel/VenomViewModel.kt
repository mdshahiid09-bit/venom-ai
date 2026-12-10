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
import com.venomai.free.buildstudio.androidbuilder.AndroidBuildStage
import com.venomai.free.buildstudio.androidbuilder.AndroidZipGenerator
import com.venomai.free.buildstudio.backup.BackupScheduleFrequency
import com.venomai.free.buildstudio.backup.BackupSection
import com.venomai.free.buildstudio.backup.BuildStudioBackupManager
import com.venomai.free.buildstudio.backup.RestoreExecuteResult
import com.venomai.free.buildstudio.chat.BuildStudioChatEngine
import com.venomai.free.buildstudio.chat.BuildStudioTaskEngine
import com.venomai.free.buildstudio.chat.StudioChatMessage
import com.venomai.free.buildstudio.chat.StudioChatRole
import com.venomai.free.buildstudio.chat.StudioConversation
import com.venomai.free.buildstudio.chat.StudioConversationRepository
import com.venomai.free.buildstudio.chat.StudioTaskStatus
import com.venomai.free.buildstudio.chat.WorkspacePatchAndCommandEngine
import com.venomai.free.buildstudio.deploy.HostingProviderOption
import com.venomai.free.buildstudio.deploy.WebsiteDeploymentAssistant
import com.venomai.free.buildstudio.intelligence.BuildStudioProjectIntelligenceEngine
import com.venomai.free.buildstudio.intelligence.BuildStudioVoiceCoordinator
import com.venomai.free.buildstudio.intelligence.BuildStudioVoiceIntent
import com.venomai.free.buildstudio.intelligence.ProjectInspectionReport
import com.venomai.free.buildstudio.providers.BuildProviderType
import com.venomai.free.buildstudio.providers.BuildStudioFallbackExecutor
import com.venomai.free.buildstudio.providers.BuildStudioProviderClient
import com.venomai.free.buildstudio.providers.BuildTargetType
import com.venomai.free.buildstudio.providers.ProviderHealthStatus
import com.venomai.free.buildstudio.providers.ProviderSlotConfig
import com.venomai.free.buildstudio.providers.TargetAiPipelineSettings
import com.venomai.free.buildstudio.storage.BuildProjectType
import com.venomai.free.buildstudio.storage.BuildStudioProject
import com.venomai.free.buildstudio.storage.BuildStudioProjectRepository
import com.venomai.free.buildstudio.storage.BuildStudioStorageUsage
import com.venomai.free.buildstudio.storage.BuildVerificationStatus
import com.venomai.free.buildstudio.storage.ProjectSaveResult
import com.venomai.free.buildstudio.web.EditableHtmlElement
import com.venomai.free.buildstudio.web.LocalWebsiteServer
import com.venomai.free.buildstudio.web.WebsiteBuildStage
import com.venomai.free.buildstudio.web.WebsiteGeneratorEngine
import com.venomai.free.buildstudio.web.WebsitePatchEngine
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
import com.venomai.free.data.model.VenomSettings
import com.venomai.free.data.model.CustomerLicenseState
import com.venomai.free.data.model.GirlfriendModeConfig
import com.venomai.free.data.model.LicenseEvaluator
import com.venomai.free.data.model.PlanEntitlementEngine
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
import kotlinx.serialization.json.jsonPrimitive
import java.io.File
import java.time.LocalDate
import java.util.UUID

class VenomViewModel(application: Application) : AndroidViewModel(application) {

    private val appContext = application.applicationContext
    private val storage = SecurePreferences(appContext)
    private val ownerVoiceStore = OwnerVoiceStore(appContext)
    val ownerVoiceRecorder = OwnerVoiceEnrollmentRecorder(appContext)
    private val memoryStore = MemoryStore(appContext)
    private val favoriteContactsRepo = FavoriteContactsRepository.create(appContext)
    val updateManager = GitHubUpdateManager(appContext)
    val rtdbRepository = FirebaseRtdbRepository(appContext)
    private val analytics = VenomAnalytics(appContext)

    private val phaseToolRegistry = VenomToolRegistry(application)
    @Volatile
    private var latestCameraFrameJpeg: ByteArray? = null

    private val toolsExecutor = DeviceToolsExecutor(
        context = appContext,
        memoryStore = memoryStore,
        isMemoryPaused = { _uiState.value.settings.memoryPaused },
        onMemoriesChanged = { reloadMemories() },
        favoriteContactsRepo = favoriteContactsRepo,
        onFavoriteContactsChanged = { reloadFavoriteContacts() }
    )
    private val aiBrain = AIBrain(memoryStore, toolsExecutor)

    private val _uiState = MutableStateFlow(VenomUiState())
    val uiState: StateFlow<VenomUiState> = _uiState.asStateFlow()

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
    private val buildStudioProviderClient = BuildStudioProviderClient(aiBrain.validator)
    private val buildStudioFallbackExecutor = BuildStudioFallbackExecutor(buildStudioProviderClient, storage)
    private val projectRepository = BuildStudioProjectRepository(File(appContext.filesDir, "buildstudio"))
    private val websiteGenerator = WebsiteGeneratorEngine(buildStudioFallbackExecutor)
    private val androidZipGenerator = AndroidZipGenerator(buildStudioFallbackExecutor)
    private val studioChatEngine = BuildStudioChatEngine(buildStudioFallbackExecutor)
    private val studioConversationRepo = StudioConversationRepository(File(appContext.filesDir, "buildstudio"))
    private val studioTaskEngine = BuildStudioTaskEngine(File(appContext.filesDir, "buildstudio"))
    private var studioChatJob: kotlinx.coroutines.Job? = null
    private val backupManager = BuildStudioBackupManager(File(appContext.filesDir, "buildstudio/backups"))
    private val localWebsiteServer = LocalWebsiteServer()
    val persistentShellManager = com.venomai.free.buildstudio.terminal.PersistentShellSessionManager()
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
    @Volatile private var liveFallbackModelOverride: String? = null
    private val triedLiveFallbackModels = java.util.Collections.synchronizedSet(mutableSetOf<String>())
    private val sentAudioPacketCounter = java.util.concurrent.atomic.AtomicLong(0L)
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
            val previewPrompt = pendingVoicePreviewPrompt
            if (previewPrompt != null) {
                pendingVoicePreviewPrompt = null
                liveClient.sendTextMessage(previewPrompt)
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
            val dispatch = playbackController.enqueueAudioChunk(
                sessionId = sessionId,
                responseId = responseId,
                chunkIndex = chunkIndex,
                pcmBytes = pcmBytes
            )
            if (dispatch != PlaybackDispatchResult.PLAYED) return
            lastModelAudioAtMs = System.currentTimeMillis()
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
            val safeForTools = SpeechConfidenceFilter.isSafeForToolExecution(
                hasRecentConfirmedTranscript = (nowMs - lastConfirmedInputTranscriptAtMs) <= 6000L,
                hasRecentLocalSpeech = (nowMs - lastLocalSpeechConfirmedAtMs) <= 6000L,
                isMicMuted = _uiState.value.isMuted || audioEngine.isMuted(),
                isRecentTextTurn = (nowMs - lastLiveTextExchangeAtMs) <= 8000L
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
            toolExecutionJob = viewModelScope.launch {
                _uiState.update {
                    it.copy(
                        connectionState = LiveConnectionState.THINKING,
                        statusMessage = "Thinking"
                    )
                }

                val executedRuns = executeUnifiedToolBatch(calls, isLiveSession = true)
                val wireBatch = executedRuns.map { run ->
                    Triple(run.call.id, run.call.name, run.wireResponse)
                }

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
            playbackController.markResponseCompleted(sessionId, responseId)
            audioEngine.resetVadForNextTurn()
            commitPendingUserTurnIfNeeded()
            commitPendingModelTurnIfNeeded()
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
        onInputAmplitude = { amp -> _uiState.update { if (amp == 0f && it.inputAmplitude == 0f) it else it.copy(inputAmplitude = amp) } },
        onOutputAmplitude = { amp -> _uiState.update { it.copy(outputAmplitude = amp) } },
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
                syncAudioEngineOwnerGate()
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
        },
        onUserBargeIn = {
            lastInterruptHandledMs = System.currentTimeMillis()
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

    init {
        val loadedSettings = storage.loadSettings()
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
                buildStudioAiConfig = storage.loadBuildStudioAiConfig(),
                buildStudioSecretPreviews = storage.loadAllBuildStudioSecretPreviews(),
                buildStudioProjects = projectRepository.listProjects(),
                buildStudioStorageUsage = projectRepository.calculateStorageUsage(),
                backupHistory = backupManager.listBackupHistory(),
                backupScheduleFrequency = storage.loadBackupScheduleFrequency(),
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
        syncAudioEngineOwnerGate()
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
        if (savedLicenseKey.isNotBlank()) {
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
                val current = _uiState.value
                val currentEnt = current.currentEntitlements()
                if (snapshot.featureFlags.announcementsEnabled && snapshot.announcements.isNotEmpty()) {
                    val nowServerMs = com.venomai.free.data.remote.AnnouncementEvaluator.serverNowMs(current.serverTimeOffsetMs)
                    val hasPaid = currentEnt.effectivePlan != com.venomai.free.data.model.PlanTier.FREE
                    snapshot.announcements.forEach { ann ->
                        if (ann.active &&
                            (ann.title.isNotBlank() || ann.message.isNotBlank()) &&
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
                            _uiState.update {
                                it.copy(snackbarMessage = combinedNotice ?: "Plan policy updated by owner — syncing live session...")
                            }
                            reconnectLiveWithCurrentState("Plan policy updated by owner")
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
            launch { checkForUpdates(silent = true) }
            delay(1400L)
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
        val outcome = memoryStore.add(cleaned, category, isManual = true)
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
        _uiState.update { state ->
            val parent = when (screen) {
                AppScreen.SettingsHub, AppScreen.MenuHub, AppScreen.Main -> AppScreen.Main
                else -> state.currentScreen
            }
            state.copy(previousScreen = parent, currentScreen = screen)
        }
    }

    fun navigateBack() {
        _uiState.update { state ->
            val target = when (state.currentScreen) {
                AppScreen.SettingsHub, AppScreen.MenuHub -> AppScreen.Main
                AppScreen.ApiKeySection,
                AppScreen.ChatVisionSection,
                AppScreen.ModelsSection,
                AppScreen.VoiceAudioSection,
                AppScreen.PersonaSection,
                AppScreen.TelemetrySection,
                AppScreen.UpdatesSection,
                AppScreen.AboutSection,
                AppScreen.CustomizationSection,
                AppScreen.VoiceStudioSection,
                AppScreen.PersonalInfoSection,
                AppScreen.CustomInstructionsSection,
                AppScreen.GirlfriendModeSection,
                AppScreen.PlansLicenseSection,
                AppScreen.BuyPlanSection,
                AppScreen.OwnerVoiceIdSection,
                AppScreen.InterruptBargeInSection,
                AppScreen.BuildStudioSection,
                AppScreen.BuildStudioAiProvidersSection,
                AppScreen.BuildStudioProjectsSection,
                AppScreen.BuildStudioWebsiteBuilderSection,
                AppScreen.BuildStudioAndroidBuilderSection,
                AppScreen.BuildStudioDeploySection,
                AppScreen.BuildStudioBackupSection,
                AppScreen.PermissionsSection,
                AppScreen.MemoriesSection,
                AppScreen.LogsSection,
                AppScreen.VoicePersonalitySection -> state.previousScreen
                else -> AppScreen.Main
            }
            state.copy(currentScreen = target, previousScreen = AppScreen.Main)
        }
    }

    fun selectTab(tab: MainTab) {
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
        // Atomic mic handoff: release Vosk AudioRecord BEFORE Gemini Live acquires microphone
        pauseWakeWordForLiveSession()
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
        val settings = rawSettings.copy(
            modelId = PlanEntitlementEngine.sanitizeModelForPlan(rawSettings.modelId, ent),
            voiceName = PlanEntitlementEngine.sanitizeVoiceForPlan(rawSettings.voiceName, ent),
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
            developerName = _uiState.value.effectiveDeveloperName()
        )
    }

    fun stopLiveSession() {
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
        liveClient.disconnect()
        stopAudioAndService()
        commitPendingUserTurnIfNeeded()
        commitPendingModelTurnIfNeeded()
        liveDisableGoogleSearchForSession = false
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

    fun sendLiveText(
        text: String,
        attachments: List<com.venomai.free.data.chat.ChatAttachment> = emptyList()
    ) {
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

        chatRequestJob = viewModelScope.launch {
            try {
                // Bridge coding / project creation / edit commands only when no image/file attachment is being analyzed
                if (attachments.isEmpty()) {
                    val studioIntent = BuildStudioVoiceCoordinator.detectVoiceIntent(
                        transcript = cleaned,
                        awaitingLocalhostConfirmation = _uiState.value.awaitingLocalhostRunConfirmation,
                        hasActiveWebsite = !_uiState.value.activeWebsiteProjectId.isNullOrBlank()
                    )
                    if (studioIntent != null) {
                        val studioReply = handleBuildStudioTextBridge(studioIntent)
                        appendTranscriptMessage(TranscriptRole.VENOM, studioReply)
                        _uiState.update { it.copy(liveOutputPreview = "") }
                        return@launch
                    }
                }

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
                    chatClient.sendMessage(
                        apiKey = current.settings.apiKey,
                        systemInstruction = systemPrompt,
                        recentContext = historySnapshot,
                        userText = cleaned,
                        attachments = attachments,
                        systemInstructionProvider = { buildTextChatSystemPrompt(historySnapshot) },
                        onExecuteTools = { calls -> executeUnifiedToolBatch(calls, isLiveSession = false) }
                    )
                }
                _uiState.update {
                    it.copy(
                        liveOutputPreview = "",
                        activeChatModelId = outcome.usedModelId ?: it.activeChatModelId,
                        isUsingFallbackChatModel = outcome.usedModelId != null &&
                            outcome.usedModelId != com.venomai.free.data.chat.GeminiChatClient.DEFAULT_CHAT_MODEL
                    )
                }
                if (outcome.replyText != null) {
                    val formatted = aiBrain.formatAndValidateAssistantText(outcome.replyText)
                        ?: outcome.replyText.trim()
                    appendTranscriptMessage(TranscriptRole.VENOM, formatted)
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
                    if (attachments.isNotEmpty()) {
                        appendTranscriptMessage(
                            TranscriptRole.VENOM,
                            "Image analyze karne me error aaya: $errMsg"
                        )
                    }
                    _uiState.update { it.copy(errorBanner = errMsg) }
                }
            } catch (e: CancellationException) {
                _uiState.update { it.copy(liveOutputPreview = "") }
                throw e
            } catch (e: Exception) {
                val errMsg = aiBrain.handleFailure(
                    e.localizedMessage ?: "AI Chat error.",
                    _uiState.value.settings.apiKey
                )
                addLog("CHAT", errMsg, isError = true)
                _uiState.update { it.copy(liveOutputPreview = "", errorBanner = errMsg) }
            }
        }
    }

    private suspend fun handleBuildStudioTextBridge(intent: BuildStudioVoiceIntent): String {
        val ent = _uiState.value.currentEntitlements()
        return when (intent) {
            is BuildStudioVoiceIntent.ConfirmRunLocalhost -> {
                val url = startLocalhostForActiveWebsite(openInChrome = true)
                if (url != null) "Started localhost HTTP server at $url and launched Chrome."
                else "No website project found with index.html to run on localhost."
            }
            is BuildStudioVoiceIntent.InspectProject -> {
                val all = projectRepository.listProjects()
                val match = BuildStudioProjectIntelligenceEngine.findMatchingProject(intent.query, all)
                    ?: return "No projects exist in Build Studio My Projects yet."
                val report = BuildStudioProjectIntelligenceEngine.inspectProject(match, projectRepository.getProjectFiles(match.id))
                report.summaryText
            }
            is BuildStudioVoiceIntent.CreateWebsite -> {
                if (!ent.buildStudioWebsiteBuilderAllowed) {
                    return "Website Builder is locked on the ${ent.effectivePlan.label} plan. Activate PRO or MAX to generate websites."
                }
                val reply = studioChatEngine.sendStudioChat(
                    config = _uiState.value.buildStudioAiConfig,
                    target = BuildTargetType.WEBSITE,
                    userPrompt = intent.prompt,
                    allProjects = projectRepository.listProjects(),
                    projectRepository = projectRepository
                )
                refreshBuildStudioProjects()
                reply.targetProjectId?.let { pid ->
                    val files = projectRepository.getProjectFiles(pid)
                    val html = files["index.html"].orEmpty()
                    _uiState.update {
                        it.copy(
                            activeStudioWorkspaceProjectId = pid,
                            activeWebsiteProjectId = pid,
                            activeWebsiteHtml = html
                        )
                    }
                    if (html.isNotBlank()) notifyAndAnnounceWebsiteCompletion(pid, reply.targetProjectName ?: "Website", 1)
                }
                buildString {
                    append(reply.text)
                    if (!reply.targetProjectName.isNullOrBlank()) append("\n\nProject Saved: ${reply.targetProjectName}")
                    if (reply.fileChanges.isNotEmpty()) append("\nFiles: ${reply.fileChanges.joinToString(", ") { it.path }}")
                }
            }
            is BuildStudioVoiceIntent.EditWebsite -> {
                if (!ent.buildStudioWebsiteBuilderAllowed) {
                    return "AI Website Editing is locked on the ${ent.effectivePlan.label} plan."
                }
                val all = projectRepository.listProjects()
                val targetProj = (_uiState.value.activeStudioWorkspaceProjectId ?: _uiState.value.activeWebsiteProjectId)?.let { id ->
                    all.firstOrNull { it.id == id }
                } ?: BuildStudioProjectIntelligenceEngine.findMatchingProject(intent.instruction, all)
                    ?: return "No existing project found to update. Create a project first."
                val reply = studioChatEngine.sendStudioChat(
                    config = _uiState.value.buildStudioAiConfig,
                    target = if (targetProj.type == BuildProjectType.ANDROID_APP) BuildTargetType.ANDROID else BuildTargetType.WEBSITE,
                    userPrompt = intent.instruction,
                    activeProject = targetProj,
                    projectFiles = projectRepository.getProjectFiles(targetProj.id),
                    allProjects = all,
                    projectRepository = projectRepository
                )
                refreshBuildStudioProjects()
                buildString {
                    append(reply.text)
                    if (reply.fileChanges.isNotEmpty()) {
                        append("\nUpdated '${targetProj.name}': ${reply.fileChanges.joinToString(", ") { "${it.action.name} ${it.path}" }}")
                    }
                }
            }
            is BuildStudioVoiceIntent.CreateAndroidApp -> {
                if (!ent.buildStudioAndroidZipBuilderAllowed) {
                    return "Android ZIP Builder is locked on the ${ent.effectivePlan.label} plan."
                }
                val outcome = androidZipGenerator.generateAndroidZip(appContext, _uiState.value.buildStudioAiConfig, intent.prompt)
                if (!outcome.success) return "Android ZIP generation failed: ${outcome.errorMessage}"
                val saveRes = projectRepository.saveProject(
                    name = outcome.appName,
                    type = BuildProjectType.ANDROID_APP,
                    files = outcome.textFiles,
                    packageName = outcome.packageName,
                    preferredProvider = outcome.providerUsed,
                    verificationStatus = BuildVerificationStatus.UNVERIFIED,
                    promptSummary = intent.prompt,
                    providerUsed = outcome.providerUsed?.displayName.orEmpty(),
                    modelUsed = outcome.modelUsed.orEmpty(),
                    binaryArtifacts = mapOf("exports/${outcome.zipFileName}" to outcome.zipBytes),
                    zipArtifactFileName = outcome.zipFileName,
                    zipArtifactSizeBytes = outcome.zipBytes.size.toLong(),
                    zipArtifactSha256 = outcome.integrity?.sha256.orEmpty()
                )
                refreshBuildStudioProjects()
                (saveRes as? ProjectSaveResult.Success)?.project?.let { p ->
                    _uiState.update { it.copy(activeStudioWorkspaceProjectId = p.id, activeAndroidProjectId = p.id) }
                }
                "Created Android project '${outcome.appName}' (${outcome.zipFileName}) in Build Studio My Projects (Status: Unverified)."
            }
        }
    }

    private fun buildTextChatSystemPrompt(historySnapshot: List<String>): String {
        val current = _uiState.value
        val studioProjects = projectRepository.listProjects()
        val studioSummary = if (studioProjects.isEmpty()) {
            "Build Studio Projects: None saved yet."
        } else {
            "Build Studio Projects (${studioProjects.size}): " +
                studioProjects.take(15).joinToString("; ") { "${it.name} [${it.type.label} v${it.currentVersionNumber}]" }
        }
        return aiBrain.assembleSystemPrompt(
            settings = current.settings,
            memories = memoryStore.all(),
            recentContext = historySnapshot,
            mode = PromptMode.TEXT_CHAT,
            userProfile = current.userProfile,
            customInstructions = current.customInstructions,
            girlfriendMode = current.girlfriendMode,
            licenseState = current.licenseState,
            supportLinks = current.rtdbState.snapshot.supportLinks,
            freePlanPolicy = current.rtdbState.snapshot.freePlanPolicy,
            adminDiagnosticContext = buildCombinedAiContext(current, studioSummary),
            plans = current.rtdbState.snapshot.plans,
            featureFlags = current.rtdbState.snapshot.featureFlags,
            appName = current.effectiveAppName(),
            developerName = current.effectiveDeveloperName()
        )
    }

    private suspend fun executeUnifiedToolBatch(
        calls: List<LiveFunctionCall>,
        isLiveSession: Boolean
    ): List<OrchestratedToolRun> {
        val standardAndAppCalls = calls.filter { it.name != "control_girlfriend_mode" }
        val legacyGfCalls = calls.filter { it.name == "control_girlfriend_mode" }
        val allRuns = mutableListOf<OrchestratedToolRun>()

        if (standardAndAppCalls.isNotEmpty()) {
            val state = _uiState.value
            val ent = PlanEntitlementEngine.resolve(
                state.licenseState,
                state.rtdbState.snapshot.freePlanPolicy,
                state.rtdbState.snapshot.featureFlags
            )
            val runs = aiBrain.toolOrchestrator.executeBatch(
                calls = standardAndAppCalls,
                maxToolsOverride = ent.maxToolsPerTurn,
                blockedTools = ent.blockedTools,
                planLabel = ent.effectivePlan.name,
                lockMessageOverride = ent.freeLockMessage,
                onToolStarted = { call ->
                    val chipId = UUID.randomUUID().toString()
                    appendToolChip(chipId, call.name, "running...", ToolChipStatus.RUNNING)
                    addLog("TOOL", "Executing ${call.name}")
                    chipId
                },
                onToolFinished = { chipId, call, res ->
                    updateToolChip(
                        chipId = chipId,
                        text = res.chatNotice,
                        status = if (res.isError) ToolChipStatus.ERROR else ToolChipStatus.SUCCESS
                    )
                    addLog("TOOL", "${call.name} -> ${res.chatNotice}", isError = res.isError)
                },
                customAppToolExecutor = { call ->
                    when {
                        call.name == "run_website" -> executeRunWebsiteTool(call)
                        call.name == "set_ui_design_tool" -> executeSetUiDesignTool(call)
                        phaseToolRegistry.handles(call.name) -> phaseToolRegistry.execute(
                            toolName = call.name,
                            args = call.args,
                            latestCameraJpegProvider = { if (_uiState.value.isLiveCameraEnabled) latestCameraFrameJpeg else null }
                        )
                        else -> executeApprovedAppTool(call, isLiveSession)
                    }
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
            val chipId = UUID.randomUUID().toString()
            appendToolChip(chipId, call.name, "updating...", ToolChipStatus.RUNNING)
            val (wireResp, notice, isErr, shouldReconnect) = handleGirlfriendModeVoiceCommand(call)
            updateToolChip(
                chipId = chipId,
                text = notice,
                status = if (isErr) ToolChipStatus.ERROR else ToolChipStatus.SUCCESS
            )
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
            else -> ToolExecutionResult(
                responseText = "Unknown app tool: ${call.name}",
                chatNotice = "unknown tool",
                isError = true
            )
        }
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
        val target = UiDesignTheme.resolveByQuery(rawTheme)
            ?: return ToolExecutionResult(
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
            val supported = VenomPresets.locales.joinToString(", ") { "${it.label} [${it.code}]" }
            return ToolExecutionResult(
                responseText = "Supported assistant speech/response locales: $supported. Note: app UI labels remain English while assistant speech, STT, and response style adapt to your selected locale.",
                chatNotice = "${VenomPresets.locales.size} locales"
            )
        }
        if (action == "get_current") {
            val cur = VenomPresets.locales.firstOrNull { it.code == state.settings.languageCode }
            return ToolExecutionResult(
                responseText = "Current assistant speech/response locale is ${cur?.label ?: state.settings.languageCode} (${state.settings.languageCode}). App UI remains English.",
                chatNotice = state.settings.languageCode
            )
        }

        val selection = AppToolRegistry.resolveLanguageSelection(rawLang)
            ?: return ToolExecutionResult(
                responseText = "Unsupported language '$rawLang'. Supported options: Hinglish (hi-IN), Hindi (hi-IN), English India (en-IN), English US (en-US), English UK (en-GB), English Australia (en-AU).",
                chatNotice = "unsupported language",
                isError = true
            )

        val updatedSettings = state.settings.copy(languageCode = selection.locale.code)
        storage.saveSettings(updatedSettings)
        val updatedGf = if (state.girlfriendMode.conversationLanguage != selection.companionLanguageLabel) {
            val nextGf = state.girlfriendMode.copy(conversationLanguage = selection.companionLanguageLabel)
            storage.saveGirlfriendMode(nextGf).getOrNull() ?: state.girlfriendMode
        } else {
            state.girlfriendMode
        }

        _uiState.update {
            it.copy(
                settings = updatedSettings,
                girlfriendMode = updatedGf,
                snackbarMessage = "Assistant language set to ${selection.displayLabel}."
            )
        }
        if (isLiveSession) {
            pendingLiveReconnectAfterTurnReason = "Language switched to ${selection.displayLabel}"
        }
        return ToolExecutionResult(
            responseText = "Assistant response and speech locale switched to ${selection.displayLabel} [${selection.locale.code}] and persisted. Note: App UI buttons/labels remain English, while Venom AI STT/TTS and replies now use ${selection.displayLabel}.",
            chatNotice = "Lang -> ${selection.locale.code}"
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
            maybeHandleBuildStudioVoiceCommand(text)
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
        val cleaned = line.trim().take(280)
        if (cleaned.isEmpty()) return
        if (conversationContext.size >= MAX_CONTEXT_MESSAGES) {
            conversationContext.removeFirst()
        }
        conversationContext.addLast(cleaned)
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
        _uiState.update { state ->
            val updated = state.transcripts + msg
            storage.saveTranscripts(updated)
            state.copy(transcripts = updated)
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
        _uiState.update { state ->
            val updated = state.transcripts + chip
            storage.saveTranscripts(updated)
            state.copy(transcripts = updated)
        }
    }

    private fun updateToolChip(chipId: String, text: String, status: ToolChipStatus) {
        _uiState.update { state ->
            val updated = state.transcripts.map { msg ->
                if (msg.id == chipId) msg.copy(text = text, toolStatus = status) else msg
            }
            storage.saveTranscripts(updated)
            state.copy(transcripts = updated)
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
        val updated = _uiState.value.settings.copy(apiKey = cleaned)
        storage.saveApiKey(cleaned)
        addLog("VAULT", if (cleaned.isNotEmpty()) "Gemini API key updated (masked)" else "Gemini API key cleared")
        _uiState.update {
            it.copy(
                settings = updated,
                errorBanner = null,
                snackbarMessage = if (cleaned.isNotEmpty()) "Gemini API key saved securely." else "Gemini API key cleared."
            )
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
        storage.saveUserProfile(clean)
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
        val effectiveSettings = liveFallbackModelOverride?.let { settings.copy(modelId = it) } ?: settings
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
            includeGoogleSearch = !liveDisableGoogleSearchForSession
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
        val updated = rawUpdated
        storage.saveSettings(updated)
        _uiState.update {
            it.copy(
                settings = updated,
                isBargeInEnabled = updated.bargeInEnabled,
                snackbarMessage = feedback
            )
        }
    }

    fun checkForUpdates(silent: Boolean = false) {
        viewModelScope.launch {
            if (!silent) _uiState.update { it.copy(updateState = UpdateUiState.Checking) }
            val result = updateManager.checkLatestRelease()
            result.onSuccess { release ->
                if (release != null) {
                    stopLiveSession()
                    addLog("UPDATE", "New release found: ${release.tagName}")
                    _uiState.update {
                        it.copy(
                            updateState = UpdateUiState.UpdateRequired(
                                currentVersion = updateManager.currentCleanVersion(),
                                release = release
                            )
                        )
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
        storage.clearBuildStudioAiConfig()
        memoryStore.clearAll()
        _uiState.update {
            it.copy(
                settings = VenomSettings(),
                buildStudioAiConfig = storage.loadBuildStudioAiConfig(),
                buildStudioSecretPreviews = storage.loadAllBuildStudioSecretPreviews(),
                buildStudioInferenceOutput = "",
                buildStudioInferenceStatus = "",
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
            LiveSessionService.stop(appContext)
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
        private const val MAX_CONTEXT_MESSAGES = 20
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

    fun onAppReopenedFromBackground() {
        if (_uiState.value.dismissedAnnouncementKeys.isNotEmpty()) {
            _uiState.update { it.copy(dismissedAnnouncementKeys = emptySet()) }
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

    fun activateLicenseKey(rawKey: String) {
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
            val outcome = LicenseEvaluator.evaluate(
                rawKey = cleanKey,
                remote = remoteResult.getOrNull(),
                deviceId = deviceId,
                previousState = _uiState.value.licenseState
            )
            if (outcome.isSuccess && !outcome.nextState.isAdminLicense() && outcome.nextState.maxDevices < 999) {
                val claim = rtdbRepository.claimOrVerifyDeviceBinding(
                    sanitizedKeyId = cleanKey,
                    deviceId = deviceId,
                    maxDevices = outcome.nextState.maxDevices,
                    modelName = android.os.Build.MODEL ?: "Android"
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
            if (remoteResult.getOrNull() != null) {
                attachActiveLicenseListener(cleanKey)
            }
        }
    }

    private fun attachActiveLicenseListener(rawKey: String) {
        val cleanKey = LicenseEvaluator.sanitizeKey(rawKey)
        if (cleanKey.length < 6) return
        val deviceId = storage.getOrCreateDeviceInstallId()
        rtdbRepository.attachLicenseListener(cleanKey) { remote: RemoteLicenseStatusSnapshot? ->
            val prev = _uiState.value.licenseState
            if (prev.licenseKeyId != cleanKey) return@attachLicenseListener
            val outcome = LicenseEvaluator.evaluate(
                rawKey = cleanKey,
                remote = remote,
                deviceId = deviceId,
                previousState = prev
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
        val key = _uiState.value.licenseState.licenseKeyId
        if (key.isNotBlank()) {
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
    }

    private var batteryReceiver: android.content.BroadcastReceiver? = null

    fun setAppDarkMode(enabled: Boolean) {
        storage.saveAppDarkMode(enabled)
        _uiState.update { it.copy(appDarkMode = enabled) }
    }

    fun setReadingModeEnabled(enabled: Boolean) {
        storage.saveReadingModeEnabled(enabled)
        _uiState.update { it.copy(readingModeEnabled = enabled) }
    }

    fun updateUltraBatterySaverConfig(config: com.venomai.free.data.model.UltraBatterySaverConfig) {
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

    @Volatile private var isClearingViewModel = false
    private var offlineTts: android.speech.tts.TextToSpeech? = null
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
                com.venomai.free.data.wakeword.WakeSensitivity.fromId(_uiState.value.settings.wakeSensitivity).rmsThreshold
            }
        )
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

    private fun speakOfflineFeedback(text: String) {
        if (text.isBlank()) return
        runCatching {
            val existing = offlineTts
            if (existing != null) {
                existing.speak(text, android.speech.tts.TextToSpeech.QUEUE_FLUSH, null, "venom_offline_wake")
            } else {
                var engine: android.speech.tts.TextToSpeech? = null
                engine = android.speech.tts.TextToSpeech(appContext) { status ->
                    if (status == android.speech.tts.TextToSpeech.SUCCESS) {
                        engine?.language = java.util.Locale("en", "IN")
                        engine?.speak(text, android.speech.tts.TextToSpeech.QUEUE_FLUSH, null, "venom_offline_wake")
                    }
                }
                offlineTts = engine
            }
        }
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

    @Volatile private var isDownloadingVoskModel = false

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
                com.venomai.free.data.assistant.VenomAssistantBridge.sessionActiveFlag.set(active)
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
            speakOfflineFeedback("Yes? Offline mode active.")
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
                            val result = toolsExecutor.execute(parsed.toolName, argsJson)
                            val msg = "${parsed.humanLabel}: ${result.responseText}"
                            addLog("WAKE_OFFLINE", "Spoken='$spoken' -> $msg", isError = result.isError)
                            _uiState.update {
                                it.copy(
                                    wakeWord = it.wakeWord.copy(lastOfflineCommandResult = msg),
                                    snackbarMessage = msg
                                )
                            }
                            speakOfflineFeedback(result.responseText)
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
                            speakOfflineFeedback(if (spoken.isBlank()) "No offline command heard." else "Internet is needed for Gemini Live.")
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
        runCatching { offlineTts?.stop(); offlineTts?.shutdown() }
        offlineTts = null
        unregisterBatteryMonitorReceiver()
        pendingFallbackSwitchDeferred?.complete(false)
        pendingFallbackSwitchDeferred = null
        rtdbRepository.detachListeners()
        liveClient.disconnect()
        localWebsiteServer.stop()
        persistentShellManager.shutdownAll()
        stopAudioAndService()
        super.onCleared()
    }

    // --- Build Studio Part 2/10: AI Providers & Fallback Controls (Strictly Isolated from Live Voice Key) ---

    fun selectBuildStudioTarget(target: BuildTargetType) {
        _uiState.update {
            it.copy(
                buildStudioSelectedTarget = target,
                buildStudioInferenceOutput = "",
                buildStudioInferenceStatus = ""
            )
        }
    }

    fun selectBuildStudioEditingProvider(provider: BuildProviderType) {
        _uiState.update { it.copy(buildStudioEditingProvider = provider) }
    }

    fun loadBuildStudioProviderSecrets(target: BuildTargetType, provider: BuildProviderType): Pair<String, String> {
        return storage.loadProviderApiKey(target, provider) to storage.loadCustomHeaders(target, provider)
    }

    fun saveBuildStudioProviderConfig(
        slot: ProviderSlotConfig,
        apiKey: String,
        customHeadersRaw: String,
        setAsPrimary: Boolean = false
    ): Boolean {
        val cleanSlot = slot.sanitizedForStorage()
        val validation = buildStudioProviderClient.validateConfig(
            slot = cleanSlot,
            apiKey = apiKey,
            customHeadersRaw = customHeadersRaw,
            requireModel = cleanSlot.enabled
        )
        if (!validation.isValid) {
            val err = validation.errorMessage ?: "Invalid provider configuration."
            val errSlot = cleanSlot.copy(
                status = ProviderHealthStatus.ERROR,
                statusMessage = err
            )
            persistBuildStudioSlot(errSlot, apiKey, customHeadersRaw)
            _uiState.update { it.copy(snackbarMessage = err) }
            return false
        }

        val readySlot = cleanSlot.copy(
            status = if (cleanSlot.status == ProviderHealthStatus.VERIFIED) {
                ProviderHealthStatus.VERIFIED
            } else {
                ProviderHealthStatus.READY
            },
            statusMessage = "Configuration saved & validated"
        )
        persistBuildStudioSlot(readySlot, apiKey, customHeadersRaw, setAsPrimary = setAsPrimary)
        addLog("BUILD_STUDIO", "Saved ${readySlot.target.shortLabel} provider ${readySlot.provider.displayName} (model=${readySlot.modelId})")
        _uiState.update {
            it.copy(snackbarMessage = "${readySlot.provider.displayName} saved for ${readySlot.target.shortLabel}.")
        }
        return true
    }

    private fun persistBuildStudioSlot(
        slot: ProviderSlotConfig,
        apiKey: String,
        customHeadersRaw: String,
        setAsPrimary: Boolean = false
    ) {
        storage.saveProviderApiKey(slot.target, slot.provider, apiKey)
        storage.saveCustomHeaders(slot.target, slot.provider, customHeadersRaw)
        val current = _uiState.value.buildStudioAiConfig
        var updated = current.withUpdatedSlot(slot)
        if (setAsPrimary) {
            val prevSettings = updated.settingsFor(slot.target)
            updated = updated.withUpdatedSettings(
                slot.target,
                prevSettings.copy(primaryProvider = slot.provider)
            )
        }
        storage.saveBuildStudioAiConfig(updated)
        _uiState.update {
            it.copy(
                buildStudioAiConfig = updated.normalized(),
                buildStudioSecretPreviews = storage.loadAllBuildStudioSecretPreviews()
            )
        }
    }

    fun fetchBuildStudioProviderModels(
        slot: ProviderSlotConfig,
        apiKey: String,
        customHeadersRaw: String
    ) {
        val cleanSlot = slot.sanitizedForStorage()
        persistBuildStudioSlot(
            cleanSlot.copy(status = ProviderHealthStatus.TESTING, statusMessage = "Fetching models..."),
            apiKey,
            customHeadersRaw
        )
        viewModelScope.launch {
            _uiState.update { it.copy(isBuildStudioProviderBusy = true) }
            val outcome = buildStudioProviderClient.fetchModels(cleanSlot, apiKey, customHeadersRaw)
            val nextSlot = if (outcome.success) {
                val nextModelId = if (cleanSlot.modelId.isBlank() && outcome.models.isNotEmpty()) {
                    outcome.models.first()
                } else {
                    cleanSlot.modelId
                }
                cleanSlot.copy(
                    modelId = nextModelId,
                    fetchedModels = outcome.models,
                    status = ProviderHealthStatus.VERIFIED,
                    statusMessage = "Fetched ${outcome.models.size} models (${outcome.latencyMs}ms)",
                    lastLatencyMs = outcome.latencyMs,
                    lastVerifiedAtMs = System.currentTimeMillis()
                )
            } else {
                cleanSlot.copy(
                    status = if (outcome.isTemporaryFailure) ProviderHealthStatus.DEGRADED else ProviderHealthStatus.ERROR,
                    statusMessage = outcome.errorMessage ?: "Model fetch failed",
                    lastLatencyMs = outcome.latencyMs
                )
            }
            persistBuildStudioSlot(nextSlot, apiKey, customHeadersRaw)
            _uiState.update {
                it.copy(
                    isBuildStudioProviderBusy = false,
                    snackbarMessage = nextSlot.statusMessage
                )
            }
        }
    }

    fun testBuildStudioProviderConnection(
        slot: ProviderSlotConfig,
        apiKey: String,
        customHeadersRaw: String
    ) {
        val cleanSlot = slot.sanitizedForStorage()
        persistBuildStudioSlot(
            cleanSlot.copy(status = ProviderHealthStatus.TESTING, statusMessage = "Testing connection..."),
            apiKey,
            customHeadersRaw
        )
        viewModelScope.launch {
            _uiState.update { it.copy(isBuildStudioProviderBusy = true) }
            val outcome = buildStudioProviderClient.testConnection(cleanSlot, apiKey, customHeadersRaw)
            val nextSlot = cleanSlot.copy(
                status = when {
                    outcome.success -> ProviderHealthStatus.VERIFIED
                    outcome.isTemporaryFailure -> ProviderHealthStatus.DEGRADED
                    else -> ProviderHealthStatus.ERROR
                },
                statusMessage = outcome.summary,
                lastLatencyMs = outcome.latencyMs,
                lastVerifiedAtMs = if (outcome.success) System.currentTimeMillis() else cleanSlot.lastVerifiedAtMs
            )
            persistBuildStudioSlot(nextSlot, apiKey, customHeadersRaw)
            addLog("BUILD_STUDIO", "${cleanSlot.provider.displayName} connection test -> ${outcome.summary}", isError = !outcome.success)
            _uiState.update {
                it.copy(
                    isBuildStudioProviderBusy = false,
                    snackbarMessage = outcome.summary
                )
            }
        }
    }

    fun applyBuildStudioProviderModel(
        target: BuildTargetType,
        provider: BuildProviderType,
        modelId: String,
        customModelName: String
    ) {
        val cleanModel = modelId.trim()
        if (cleanModel.isEmpty()) {
            _uiState.update { it.copy(snackbarMessage = "Enter or select a valid Model ID first.") }
            return
        }
        val current = _uiState.value.buildStudioAiConfig
        val nextSlot = current.slotFor(target, provider).copy(
            modelId = cleanModel,
            customModelName = customModelName.trim(),
            status = ProviderHealthStatus.READY,
            statusMessage = "Applied model: $cleanModel"
        )
        val updated = current.withUpdatedSlot(nextSlot).normalized()
        storage.saveBuildStudioAiConfig(updated)
        _uiState.update {
            it.copy(
                buildStudioAiConfig = updated,
                snackbarMessage = "Applied ${nextSlot.effectiveModelLabel()} to ${provider.displayName}."
            )
        }
    }

    fun setBuildStudioPrimaryProvider(target: BuildTargetType, provider: BuildProviderType) {
        updateBuildStudioTargetSettings(target, "${provider.displayName} set as primary for ${target.shortLabel}.") {
            it.copy(primaryProvider = provider)
        }
    }

    fun updateBuildStudioTargetSettings(
        target: BuildTargetType,
        feedback: String = "${target.shortLabel} pipeline updated.",
        transform: (TargetAiPipelineSettings) -> TargetAiPipelineSettings
    ) {
        val current = _uiState.value.buildStudioAiConfig
        val nextTargetSettings = transform(current.settingsFor(target))
        val updated = current.withUpdatedSettings(target, nextTargetSettings).normalized()
        storage.saveBuildStudioAiConfig(updated)
        _uiState.update {
            it.copy(
                buildStudioAiConfig = updated,
                snackbarMessage = feedback
            )
        }
    }

    fun moveBuildStudioPriority(target: BuildTargetType, provider: BuildProviderType, moveUp: Boolean) {
        val currentOrder = _uiState.value.buildStudioAiConfig.settingsFor(target).priorityOrder.toMutableList()
        val idx = currentOrder.indexOf(provider)
        if (idx < 0) return
        val swapIdx = if (moveUp) idx - 1 else idx + 1
        if (swapIdx !in currentOrder.indices) return
        currentOrder[idx] = currentOrder[swapIdx]
        currentOrder[swapIdx] = provider
        updateBuildStudioTargetSettings(target, "${provider.displayName} priority updated.") {
            it.copy(priorityOrder = currentOrder)
        }
    }

    fun setBuildStudioProjectProviderOverride(
        target: BuildTargetType,
        projectId: String,
        provider: BuildProviderType?
    ) {
        val pid = projectId.trim()
        if (pid.isEmpty()) return
        updateBuildStudioTargetSettings(target, "Project provider preference updated.") { settings ->
            val nextOverrides = if (provider == null) {
                settings.projectProviderOverrides - pid
            } else {
                settings.projectProviderOverrides + (pid to provider)
            }
            settings.copy(projectProviderOverrides = nextOverrides)
        }
    }

    fun runBuildStudioInferenceTest(
        target: BuildTargetType,
        prompt: String,
        projectId: String? = null
    ) {
        val cleanPrompt = prompt.trim().ifBlank { "Reply strictly with READY and your model name." }
        viewModelScope.launch {
            _uiState.update {
                it.copy(
                    isBuildStudioProviderBusy = true,
                    buildStudioInferenceOutput = "",
                    buildStudioInferenceStatus = "Running inference test on ${target.shortLabel} pipeline..."
                )
            }
            val config = _uiState.value.buildStudioAiConfig
            val outcome = buildStudioFallbackExecutor.executeInference(
                config = config,
                target = target,
                prompt = cleanPrompt,
                projectId = projectId,
                onConfirmFallbackSwitch = { promptInfo ->
                    val deferred = CompletableDeferred<Boolean>()
                    pendingFallbackSwitchDeferred = deferred
                    _uiState.update { it.copy(pendingFallbackSwitchPrompt = promptInfo) }
                    try {
                        deferred.await()
                    } finally {
                        pendingFallbackSwitchDeferred = null
                        _uiState.update { it.copy(pendingFallbackSwitchPrompt = null) }
                    }
                }
            )

            val trace = outcome.attempts.joinToString("\n") { a ->
                val stateLabel = if (a.success) "OK" else if (a.isTemporaryFailure) "TEMP_ERR" else "ERR"
                "${a.provider.displayName} #${a.attemptNumber} [$stateLabel]: ${a.message}"
            }

            if (outcome.success) {
                val finalProv = outcome.finalProvider
                if (finalProv != null) {
                    val slot = _uiState.value.buildStudioAiConfig.slotFor(target, finalProv).copy(
                        status = ProviderHealthStatus.VERIFIED,
                        statusMessage = "Inference verified (${outcome.attempts.lastOrNull()?.latencyMs ?: 0}ms)",
                        lastLatencyMs = outcome.attempts.lastOrNull()?.latencyMs ?: 0L,
                        lastVerifiedAtMs = System.currentTimeMillis()
                    )
                    val updatedCfg = _uiState.value.buildStudioAiConfig.withUpdatedSlot(slot).normalized()
                    storage.saveBuildStudioAiConfig(updatedCfg)
                    _uiState.update { it.copy(buildStudioAiConfig = updatedCfg) }
                }
                val summary = buildString {
                    append("Success via ${outcome.finalProvider?.displayName} (${outcome.finalModelId})")
                    if (outcome.wasFallbackUsed) append(" • FALLBACK USED")
                    if (outcome.totalRetries > 0) append(" • Retries: ${outcome.totalRetries}")
                }
                addLog("BUILD_STUDIO", "$summary | Attempts: ${outcome.attempts.size}")
                _uiState.update {
                    it.copy(
                        isBuildStudioProviderBusy = false,
                        buildStudioInferenceStatus = summary,
                        buildStudioInferenceOutput = "${outcome.responseText}\n\n--- Execution Trace ---\n$trace",
                        snackbarMessage = summary
                    )
                }
            } else {
                val errSummary = outcome.errorSummary ?: "Inference test failed."
                addLog("BUILD_STUDIO", "Inference failed: $errSummary", isError = true)
                _uiState.update {
                    it.copy(
                        isBuildStudioProviderBusy = false,
                        buildStudioInferenceStatus = errSummary,
                        buildStudioInferenceOutput = if (trace.isNotBlank()) "--- Execution Trace ---\n$trace" else errSummary,
                        snackbarMessage = errSummary
                    )
                }
            }
        }
    }

    fun resolvePendingFallbackSwitch(approved: Boolean) {
        pendingFallbackSwitchDeferred?.complete(approved)
        pendingFallbackSwitchDeferred = null
        _uiState.update { it.copy(pendingFallbackSwitchPrompt = null) }
    }

    // --- Build Studio Part 3/10: My Projects, Local Storage & Exports ---

    fun refreshBuildStudioProjects() {
        val convs = studioConversationRepo.loadConversations()
        val tasks = studioTaskEngine.loadTasks()
        val activeConv = convs.firstOrNull { it.id == _uiState.value.activeStudioConversationId } ?: convs.firstOrNull()
        _uiState.update {
            it.copy(
                buildStudioProjects = projectRepository.listProjects(),
                buildStudioStorageUsage = projectRepository.calculateStorageUsage(),
                studioConversations = convs,
                activeStudioConversationId = activeConv?.id.orEmpty(),
                studioChatMessages = activeConv?.messages ?: it.studioChatMessages,
                studioTaskQueue = tasks
            )
        }
    }

    fun getBuildStudioProjectFiles(projectId: String): Map<String, String> =
        projectRepository.getProjectFiles(projectId)

    fun createEmptyBuildStudioProject(name: String, type: BuildProjectType, folder: String = "General") {
        val clean = name.trim()
        if (clean.isEmpty()) {
            showSnackbar("Project name cannot be empty.")
            return
        }
        val starterFiles = when (type) {
            BuildProjectType.WEBSITE -> mapOf(
                "index.html" to "<!DOCTYPE html>\n<html lang=\"en\">\n<head><meta charset=\"UTF-8\"><meta name=\"viewport\" content=\"width=device-width,initial-scale=1\"><title>$clean</title></head>\n<body><h1>$clean</h1></body>\n</html>"
            )
            BuildProjectType.ANDROID_APP -> mapOf(
                "README.md" to "# $clean\n\nAndroid Jetpack Compose project.",
                "app/src/main/java/MainActivity.kt" to "package com.example.app\n\nclass MainActivity\n"
            )
        }
        when (val res = projectRepository.saveProject(name = clean, type = type, files = starterFiles, folder = folder.ifBlank { "General" })) {
            is ProjectSaveResult.Success -> {
                refreshBuildStudioProjects()
                showSnackbar("Created project '${res.project.name}'.")
            }
            is ProjectSaveResult.NameConflict -> showSnackbar(res.message)
            is ProjectSaveResult.Error -> showSnackbar(res.message)
        }
    }

    fun saveProjectFileInExplorer(projectId: String, filePath: String, content: String) {
        val cleanPath = filePath.trim().trimStart('/').replace("..", "")
        if (cleanPath.isEmpty()) return
        val project = projectRepository.listProjects().firstOrNull { it.id == projectId } ?: return
        val existing = projectRepository.getProjectFiles(projectId).toMutableMap()
        projectRepository.createAutoBackupBeforeEdit(projectId, "Auto-backup before editing $cleanPath")
        existing[cleanPath] = content
        projectRepository.commitEditedVersion(
            projectId = projectId,
            newFiles = existing,
            label = "Edited $cleanPath",
            promptSummary = "Manual Explorer Edit",
            providerUsed = "Local Explorer",
            modelUsed = ""
        )
        refreshBuildStudioProjects()
        showSnackbar("Saved $cleanPath in '${project.name}' (backup saved).")
    }

    fun deleteProjectFileInExplorer(projectId: String, filePath: String) {
        val existing = projectRepository.getProjectFiles(projectId).toMutableMap()
        if (existing.size <= 1) {
            showSnackbar("Cannot delete the last remaining file in a project.")
            return
        }
        if (existing.remove(filePath) != null) {
            projectRepository.createAutoBackupBeforeEdit(projectId, "Auto-backup before deleting $filePath")
            projectRepository.commitEditedVersion(
                projectId = projectId,
                newFiles = existing,
                label = "Deleted $filePath",
                promptSummary = "Manual Explorer Delete",
                providerUsed = "Local Explorer",
                modelUsed = ""
            )
            refreshBuildStudioProjects()
            showSnackbar("Deleted $filePath.")
        }
    }

    fun renameProjectFileInExplorer(projectId: String, oldPath: String, newPath: String) {
        val cleanNew = newPath.trim().trimStart('/').replace("..", "")
        if (cleanNew.isEmpty() || cleanNew == oldPath) return
        val existing = projectRepository.getProjectFiles(projectId).toMutableMap()
        val body = existing.remove(oldPath) ?: return
        existing[cleanNew] = body
        projectRepository.createAutoBackupBeforeEdit(projectId, "Auto-backup before renaming $oldPath")
        projectRepository.commitEditedVersion(
            projectId = projectId,
            newFiles = existing,
            label = "Renamed $oldPath -> $cleanNew",
            promptSummary = "Manual Explorer Rename",
            providerUsed = "Local Explorer",
            modelUsed = ""
        )
        refreshBuildStudioProjects()
        showSnackbar("Renamed to $cleanNew.")
    }

    fun clearStudioTerminalHistory() {
        _uiState.update { it.copy(studioTerminalHistory = emptyList()) }
    }

    fun getActiveWorkspaceDirectory(): File {
        val wsId = _uiState.value.activeStudioWorkspaceProjectId
        return if (wsId != null) {
            projectRepository.getWorkspaceDirectory(wsId)
        } else {
            File(appContext.filesDir, "buildstudio/scratch_ws").apply { if (!exists()) mkdirs() }
        }
    }

    fun createStarterStudioProject(name: String, template: String) {
        val cleanName = name.trim().ifBlank { "Studio Project" }
        val isAndroid = template.equals("android", ignoreCase = true)
        val type = if (isAndroid) BuildProjectType.ANDROID_APP else BuildProjectType.WEBSITE
        val starterFiles: Map<String, String> = when (template.lowercase()) {
            "react" -> linkedMapOf(
                "package.json" to """{
  "name": "${cleanName.lowercase().replace(Regex("[^a-z0-9]+"), "-")}",
  "private": true,
  "version": "1.0.0",
  "type": "module",
  "scripts": {
    "dev": "vite",
    "build": "vite build",
    "preview": "vite preview"
  },
  "dependencies": {
    "react": "^18.3.1",
    "react-dom": "^18.3.1"
  },
  "devDependencies": {
    "@vitejs/plugin-react": "^4.3.1",
    "vite": "^5.4.0"
  }
}
""".trimIndent(),
                "index.html" to """<!DOCTYPE html>
<html lang="en">
<head>
  <meta charset="UTF-8" />
  <meta name="viewport" content="width=device-width, initial-scale=1.0" />
  <title>$cleanName</title>
  <link rel="stylesheet" href="src/styles.css" />
  <script crossorigin src="https://unpkg.com/react@18/umd/react.production.min.js"></script>
  <script crossorigin src="https://unpkg.com/react-dom@18/umd/react-dom.production.min.js"></script>
  <script src="https://unpkg.com/@babel/standalone/babel.min.js"></script>
</head>
<body>
  <div id="root"></div>
  <script type="text/babel" src="src/App.jsx"></script>
</body>
</html>
""".trimIndent(),
                "src/App.jsx" to """const { useState } = React;

function App() {
  const [count, setCount] = useState(0);
  return (
    <main className="shell">
      <div className="card">
        <span className="pill">React 18 + Vite Starter</span>
        <h1>$cleanName</h1>
        <p>Edit <code>src/App.jsx</code> or ask Venom Build Studio AI to add components, routes, and styles.</p>
        <button className="btn" onClick={() => setCount(c => c + 1)}>
          Interactive Counter: {count}
        </button>
      </div>
    </main>
  );
}

ReactDOM.createRoot(document.getElementById('root')).render(<App />);
""".trimIndent(),
                "src/styles.css" to """* { box-sizing: border-box; margin: 0; padding: 0; }
body { font-family: system-ui, -apple-system, sans-serif; background: #0b1020; color: #f1f5f9; min-height: 100vh; display: grid; place-items: center; }
.shell { padding: 24px; width: 100%; max-width: 560px; }
.card { background: #131b31; border: 1px solid #26355c; border-radius: 18px; padding: 28px; display: flex; flex-direction: column; gap: 14px; }
.pill { width: fit-content; font-size: 12px; font-weight: 700; color: #38bdf8; background: rgba(56,189,248,.14); padding: 4px 10px; border-radius: 999px; }
h1 { font-size: 28px; }
p { color: #94a3b8; line-height: 1.5; }
.btn { background: #6366f1; color: #fff; border: 0; border-radius: 12px; padding: 12px 18px; font-weight: 700; cursor: pointer; }
""".trimIndent()
            )
            "android" -> linkedMapOf(
                "README.md" to listOf(
                    "# $cleanName",
                    "",
                    "Kotlin Jetpack Compose project created in Venom Build Studio."
                ).joinToString("\n"),
                "app/src/main/java/MainScreen.kt" to listOf(
                    "package com.example.app",
                    "",
                    "import androidx.compose.material3.Text",
                    "import androidx.compose.runtime.Composable",
                    "",
                    "@Composable",
                    "fun MainScreen() {",
                    "    Text(\"$cleanName\")",
                    "}"
                ).joinToString("\n")
            )
            else -> linkedMapOf(
                "index.html" to listOf(
                    "<!DOCTYPE html>",
                    "<html lang=\"en\">",
                    "<head>",
                    "  <meta charset=\"UTF-8\" />",
                    "  <meta name=\"viewport\" content=\"width=device-width, initial-scale=1.0\" />",
                    "  <title>$cleanName</title>",
                    "  <link rel=\"stylesheet\" href=\"styles.css\" />",
                    "</head>",
                    "<body>",
                    "  <main class=\"hero\"><h1>$cleanName</h1><p>Built in Venom Build Studio IDE.</p><button id=\"cta\">Click Me</button></main>",
                    "  <script src=\"app.js\"></script>",
                    "</body>",
                    "</html>"
                ).joinToString("\n"),
                "styles.css" to listOf(
                    "body { margin: 0; font-family: system-ui, sans-serif; background: #0f172a; color: #f8fafc; min-height: 100vh; display: grid; place-items: center; }",
                    ".hero { text-align: center; padding: 32px; background: #1e293b; border-radius: 16px; }",
                    "button { margin-top: 12px; padding: 10px 18px; border-radius: 10px; border: 0; background: #38bdf8; color: #0f172a; font-weight: 700; }"
                ).joinToString("\n"),
                "app.js" to "document.getElementById('cta')?.addEventListener('click', () => alert('Hello from $cleanName!'));\n"
            )
        }
        val saved = projectRepository.saveProject(
            name = cleanName,
            type = type,
            files = starterFiles,
            tags = listOf(template.lowercase()),
            versionLabel = "Starter template ($template)",
            allowOverwrite = true
        )
        if (saved is com.venomai.free.buildstudio.storage.ProjectSaveResult.Success) {
            refreshBuildStudioProjects()
            selectStudioWorkspaceProject(saved.project.id)
            persistentShellManager.switchWorkspaceDir(projectRepository.getWorkspaceDirectory(saved.project.id))
            showSnackbar("Created '$cleanName' ($template starter).")
        } else if (saved is com.venomai.free.buildstudio.storage.ProjectSaveResult.Error) {
            showSnackbar(saved.message)
        }
    }

    fun openBuildStudioProject(project: BuildStudioProject) {
        when (project.type) {
            BuildProjectType.WEBSITE -> {
                val html = projectRepository.getPrimaryHtml(project.id).orEmpty()
                _uiState.update {
                    it.copy(
                        activeWebsiteProjectId = project.id,
                        activeWebsiteHtml = html,
                        websiteEditableElements = WebsitePatchEngine.extractEditableElements(html),
                        websiteBuildStage = if (html.isNotBlank()) WebsiteBuildStage.COMPLETED else WebsiteBuildStage.IDLE,
                        websiteBuildError = null,
                        lastPatchDiffLines = emptyList()
                    )
                }
                navigateTo(AppScreen.BuildStudioWebsiteBuilderSection)
            }
            BuildProjectType.ANDROID_APP -> {
                val zipFile = projectRepository.getProjectZipFile(project.id)
                val zipBytes = zipFile?.readBytes() ?: ByteArray(0)
                val integrity = if (zipBytes.isNotEmpty()) androidZipGenerator.verifyZipArchive(zipBytes) else null
                val files = projectRepository.getProjectFiles(project.id)
                _uiState.update {
                    it.copy(
                        activeAndroidProjectId = project.id,
                        androidBuildStage = if (zipBytes.isNotEmpty()) AndroidBuildStage.COMPLETED else AndroidBuildStage.IDLE,
                        androidBuildError = null,
                        androidLastOutcome = com.venomai.free.buildstudio.androidbuilder.AndroidZipGenerationOutcome(
                            success = zipBytes.isNotEmpty(),
                            appName = project.name,
                            packageName = project.packageName,
                            summary = project.currentVersion()?.promptSummary.orEmpty(),
                            zipFileName = project.zipArtifactFileName.ifBlank { "${project.name.lowercase().replace(' ', '-')}.zip" },
                            zipBytes = zipBytes,
                            textFiles = files,
                            integrity = integrity,
                            verificationStatus = project.verificationStatus
                        )
                    )
                }
                navigateTo(AppScreen.BuildStudioAndroidBuilderSection)
            }
        }
    }

    fun renameBuildStudioProject(projectId: String, newName: String, allowOverwrite: Boolean = false): ProjectSaveResult {
        val result = projectRepository.renameProject(projectId, newName, allowOverwrite)
        refreshBuildStudioProjects()
        when (result) {
            is ProjectSaveResult.Success ->
                _uiState.update { it.copy(snackbarMessage = "Renamed project to '${result.project.name}'.") }
            is ProjectSaveResult.NameConflict ->
                _uiState.update { it.copy(snackbarMessage = result.message) }
            is ProjectSaveResult.Error ->
                _uiState.update { it.copy(snackbarMessage = result.message) }
        }
        return result
    }

    fun duplicateBuildStudioProject(projectId: String) {
        val copy = projectRepository.duplicateProject(projectId)
        refreshBuildStudioProjects()
        _uiState.update {
            it.copy(
                snackbarMessage = if (copy != null) "Duplicated as '${copy.name}'." else "Unable to duplicate project."
            )
        }
    }

    fun deleteBuildStudioProject(projectId: String) {
        val deleted = projectRepository.deleteProject(projectId)
        refreshBuildStudioProjects()
        _uiState.update {
            it.copy(
                activeWebsiteProjectId = if (it.activeWebsiteProjectId == projectId) null else it.activeWebsiteProjectId,
                activeAndroidProjectId = if (it.activeAndroidProjectId == projectId) null else it.activeAndroidProjectId,
                snackbarMessage = if (deleted) "Project deleted." else "Project not found."
            )
        }
    }

    fun toggleBuildStudioProjectFavorite(projectId: String) {
        projectRepository.toggleFavorite(projectId)
        refreshBuildStudioProjects()
    }

    fun updateBuildStudioProjectMeta(projectId: String, folder: String, tagsCsv: String) {
        val tags = tagsCsv.split(",").map { it.trim() }.filter { it.isNotEmpty() }
        projectRepository.updateFolderAndTags(projectId, folder, tags)
        refreshBuildStudioProjects()
        _uiState.update { it.copy(snackbarMessage = "Updated folder & tags.") }
    }

    fun exportBytesToSafUri(uri: Uri, bytes: ByteArray) {
        viewModelScope.launch(Dispatchers.IO) {
            val res = projectRepository.exportToSafUri(appContext, uri, bytes)
            _uiState.update { it.copy(snackbarMessage = res.message) }
        }
    }

    fun exportBytesToDownloads(fileName: String, mimeType: String, bytes: ByteArray) {
        viewModelScope.launch(Dispatchers.IO) {
            val res = projectRepository.exportToDownloads(appContext, fileName, mimeType, bytes)
            _uiState.update { state ->
                val nextHistory = if (res.success) {
                    (listOf("$fileName (${BuildStudioStorageUsage.formatBytes(bytes.size.toLong())})") + state.studioDownloadHistory).take(50)
                } else state.studioDownloadHistory
                state.copy(snackbarMessage = res.message, studioDownloadHistory = nextHistory)
            }
        }
    }

    fun createProjectShareIntent(fileName: String, mimeType: String, bytes: ByteArray): Intent {
        return projectRepository.createShareIntent(appContext, fileName, mimeType, bytes)
    }

    // --- Build Studio Part 4 & 5: Website Generation, Live Monitoring, Preview, Targeted AI Edit & History ---

    private suspend fun confirmFallbackPromptFromUi(promptInfo: com.venomai.free.buildstudio.providers.PendingFallbackSwitchPrompt): Boolean {
        val deferred = CompletableDeferred<Boolean>()
        pendingFallbackSwitchDeferred = deferred
        _uiState.update { it.copy(pendingFallbackSwitchPrompt = promptInfo) }
        return try {
            deferred.await()
        } finally {
            pendingFallbackSwitchDeferred = null
            _uiState.update { it.copy(pendingFallbackSwitchPrompt = null) }
        }
    }

    fun startWebsiteGeneration(
        projectName: String,
        masterPrompt: String,
        allowOverwrite: Boolean = false
    ) {
        val ent = _uiState.value.currentEntitlements()
        if (!ent.buildStudioWebsiteBuilderAllowed) {
            _uiState.update {
                it.copy(
                    websiteBuildStage = WebsiteBuildStage.FAILED,
                    websiteBuildError = "Website Builder is locked on the Free plan. Activate PRO or MAX to generate websites.",
                    snackbarMessage = "Website Builder requires PRO or MAX plan."
                )
            }
            return
        }
        val cleanPrompt = masterPrompt.trim()
        if (cleanPrompt.isEmpty()) {
            _uiState.update { it.copy(snackbarMessage = "Enter a Master Prompt first.") }
            return
        }
        lastWebsitePrompt = cleanPrompt
        val cleanName = projectName.trim().ifBlank { "Website ${System.currentTimeMillis() % 10000}" }

        websiteBuildJob?.cancel()
        websiteBuildJob = viewModelScope.launch {
            _uiState.update {
                it.copy(
                    websiteBuildStage = WebsiteBuildStage.PREPARING,
                    websiteDetectedSections = emptyList(),
                    websiteBackendNotice = null,
                    websiteBuildError = null,
                    lastPatchDiffLines = emptyList()
                )
            }
            postBuildStudioNotification(NOTIF_WEBSITE_ID, "Venom Website Builder", "Preparing AI website build...", ongoing = true)

            try {
                val outcome = websiteGenerator.generateWebsite(
                    config = _uiState.value.buildStudioAiConfig,
                    masterPrompt = cleanPrompt,
                    projectId = _uiState.value.activeWebsiteProjectId,
                    onStageChanged = { stage, sections ->
                        _uiState.update {
                            it.copy(
                                websiteBuildStage = stage,
                                websiteDetectedSections = if (sections.isNotEmpty()) sections else it.websiteDetectedSections
                            )
                        }
                        if (stage == WebsiteBuildStage.CALLING_AI || stage == WebsiteBuildStage.VALIDATING) {
                            postBuildStudioNotification(NOTIF_WEBSITE_ID, "Venom Website Builder", stage.label, ongoing = true)
                        }
                    },
                    onConfirmFallbackSwitch = { promptInfo -> confirmFallbackPromptFromUi(promptInfo) }
                )

                if (!outcome.success) {
                    val err = outcome.errorMessage ?: "Website generation failed."
                    postBuildStudioNotification(NOTIF_WEBSITE_ID, "Website Build Failed", err, ongoing = false)
                    _uiState.update {
                        it.copy(
                            websiteBuildStage = WebsiteBuildStage.FAILED,
                            websiteBuildError = err,
                            snackbarMessage = err
                        )
                    }
                    return@launch
                }

                _uiState.update { it.copy(websiteBuildStage = WebsiteBuildStage.SAVING) }
                val saveRes = projectRepository.saveProject(
                    existingProjectId = _uiState.value.activeWebsiteProjectId,
                    name = cleanName,
                    type = BuildProjectType.WEBSITE,
                    files = mapOf("index.html" to outcome.html),
                    preferredProvider = outcome.providerUsed,
                    verificationStatus = BuildVerificationStatus.VALIDATED,
                    versionLabel = "AI Generated",
                    promptSummary = cleanPrompt,
                    providerUsed = outcome.providerUsed?.displayName.orEmpty(),
                    modelUsed = outcome.modelUsed.orEmpty(),
                    allowOverwrite = allowOverwrite
                )
                refreshBuildStudioProjects()

                val savedProject = when (saveRes) {
                    is ProjectSaveResult.Success -> saveRes.project
                    is ProjectSaveResult.NameConflict -> {
                        val fallbackSave = projectRepository.saveProject(
                            name = "$cleanName (${System.currentTimeMillis() % 1000})",
                            type = BuildProjectType.WEBSITE,
                            files = mapOf("index.html" to outcome.html),
                            preferredProvider = outcome.providerUsed,
                            verificationStatus = BuildVerificationStatus.VALIDATED,
                            versionLabel = "AI Generated",
                            promptSummary = cleanPrompt,
                            providerUsed = outcome.providerUsed?.displayName.orEmpty(),
                            modelUsed = outcome.modelUsed.orEmpty(),
                            allowOverwrite = false
                        )
                        refreshBuildStudioProjects()
                        (fallbackSave as? ProjectSaveResult.Success)?.project
                    }
                    is ProjectSaveResult.Error -> null
                }

                val elements = WebsitePatchEngine.extractEditableElements(outcome.html)
                _uiState.update {
                    it.copy(
                        activeWebsiteProjectId = savedProject?.id ?: it.activeWebsiteProjectId,
                        activeStudioWorkspaceProjectId = savedProject?.id ?: it.activeStudioWorkspaceProjectId,
                        activeWebsiteHtml = outcome.html,
                        websiteEditableElements = elements,
                        websiteDetectedSections = outcome.detectedSections,
                        websiteBackendNotice = outcome.backendNotice,
                        websiteBuildStage = WebsiteBuildStage.COMPLETED,
                        websiteBuildError = null,
                        snackbarMessage = "Website generated & saved to My Projects."
                    )
                }
                notifyAndAnnounceWebsiteCompletion(
                    projectId = savedProject?.id.orEmpty(),
                    projectName = cleanName,
                    versionNumber = savedProject?.currentVersionNumber ?: 1
                )
                addLog("BUILD_STUDIO", "Generated website '$cleanName' via ${outcome.providerUsed?.displayName} (${outcome.html.length} chars)")
            } catch (_: CancellationException) {
                postBuildStudioNotification(NOTIF_WEBSITE_ID, "Website Build Cancelled", "Generation stopped by user.", ongoing = false)
                _uiState.update {
                    it.copy(
                        websiteBuildStage = WebsiteBuildStage.CANCELLED,
                        snackbarMessage = "Website generation cancelled."
                    )
                }
            }
        }
    }

    fun cancelWebsiteGeneration() {
        websiteBuildJob?.cancel()
        websiteBuildJob = null
    }

    fun retryWebsiteGeneration(projectName: String) {
        if (lastWebsitePrompt.isNotBlank()) {
            startWebsiteGeneration(projectName, lastWebsitePrompt, allowOverwrite = true)
        }
    }

    fun openWebsiteInChrome(html: String): Intent? {
        if (html.isBlank()) return null
        val uri = projectRepository.prepareExportShareUri(appContext, "index.html", html.toByteArray(Charsets.UTF_8))
        val viewIntent = Intent(Intent.ACTION_VIEW, uri).apply {
            setDataAndType(uri, "text/html")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        val chromeIntent = Intent(viewIntent).apply { setPackage("com.android.chrome") }
        val pm = appContext.packageManager
        return if (chromeIntent.resolveActivity(pm) != null) {
            chromeIntent
        } else {
            Intent.createChooser(viewIntent, "Open Website Preview").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
    }

    fun applyAiWebsitePatch(
        editInstruction: String,
        selectedElement: EditableHtmlElement? = null
    ) {
        val ent = _uiState.value.currentEntitlements()
        if (!ent.buildStudioWebsiteBuilderAllowed) {
            _uiState.update { it.copy(snackbarMessage = "AI Website Editing requires a PRO or MAX plan.") }
            return
        }
        val currentHtml = _uiState.value.activeWebsiteHtml
        if (currentHtml.isBlank()) {
            _uiState.update { it.copy(snackbarMessage = "Generate or open a website project first.") }
            return
        }
        val projectId = _uiState.value.activeWebsiteProjectId

        websiteBuildJob?.cancel()
        websiteBuildJob = viewModelScope.launch {
            _uiState.update {
                it.copy(
                    websiteBuildStage = WebsiteBuildStage.CALLING_AI,
                    websiteBuildError = null
                )
            }
            val backupVersion = projectId?.let { projectRepository.createAutoBackupBeforeEdit(it) }
            val patchOutcome = WebsitePatchEngine.requestAndApplyTargetedEdit(
                fallbackExecutor = buildStudioFallbackExecutor,
                config = _uiState.value.buildStudioAiConfig,
                projectId = projectId,
                currentHtml = currentHtml,
                editInstruction = editInstruction,
                selectedElement = selectedElement,
                onConfirmFallbackSwitch = { promptInfo -> confirmFallbackPromptFromUi(promptInfo) }
            )

            if (!patchOutcome.success) {
                // Automatic rollback safety: restore pre-edit snapshot cleanly if anything changed
                if (projectId != null && backupVersion != null) {
                    projectRepository.restoreVersion(projectId, backupVersion.versionNumber)
                    refreshBuildStudioProjects()
                }
                val err = patchOutcome.errorMessage ?: "Targeted AI patch failed — rolled back to backup."
                _uiState.update {
                    it.copy(
                        websiteBuildStage = WebsiteBuildStage.FAILED,
                        websiteBuildError = err,
                        snackbarMessage = err
                    )
                }
                return@launch
            }

            if (projectId != null) {
                projectRepository.commitEditedVersion(
                    projectId = projectId,
                    newFiles = mapOf("index.html" to patchOutcome.patchedHtml),
                    label = "AI Patch (${patchOutcome.patchesApplied} block${if (patchOutcome.patchesApplied == 1) "" else "s"})",
                    promptSummary = editInstruction,
                    providerUsed = patchOutcome.providerUsed?.displayName.orEmpty(),
                    modelUsed = patchOutcome.modelUsed.orEmpty()
                )
                refreshBuildStudioProjects()
            }

            addLog("BUILD_STUDIO", "Applied ${patchOutcome.patchesApplied} targeted website patch(es)")
            _uiState.update {
                it.copy(
                    activeWebsiteHtml = patchOutcome.patchedHtml,
                    websiteEditableElements = WebsitePatchEngine.extractEditableElements(patchOutcome.patchedHtml),
                    lastPatchDiffLines = patchOutcome.diffLines,
                    websiteBuildStage = WebsiteBuildStage.COMPLETED,
                    websiteBuildError = null,
                    snackbarMessage = "Applied ${patchOutcome.patchesApplied} targeted edit(s) with auto-backup."
                )
            }
        }
    }

    fun undoWebsiteEdit() {
        val projectId = _uiState.value.activeWebsiteProjectId ?: return
        val before = _uiState.value.activeWebsiteHtml
        val updated = projectRepository.undoVersion(projectId) ?: return
        val after = projectRepository.getPrimaryHtml(projectId).orEmpty()
        refreshBuildStudioProjects()
        _uiState.update {
            it.copy(
                activeWebsiteHtml = after,
                websiteEditableElements = WebsitePatchEngine.extractEditableElements(after),
                lastPatchDiffLines = WebsitePatchEngine.computeLineDiff(before, after),
                snackbarMessage = "Undid to v${updated.currentVersionNumber}."
            )
        }
    }

    fun redoWebsiteEdit() {
        val projectId = _uiState.value.activeWebsiteProjectId ?: return
        val before = _uiState.value.activeWebsiteHtml
        val updated = projectRepository.redoVersion(projectId) ?: return
        val after = projectRepository.getPrimaryHtml(projectId).orEmpty()
        refreshBuildStudioProjects()
        _uiState.update {
            it.copy(
                activeWebsiteHtml = after,
                websiteEditableElements = WebsitePatchEngine.extractEditableElements(after),
                lastPatchDiffLines = WebsitePatchEngine.computeLineDiff(before, after),
                snackbarMessage = "Redid to v${updated.currentVersionNumber}."
            )
        }
    }

    fun restoreWebsiteVersion(versionNumber: Int) {
        val projectId = _uiState.value.activeWebsiteProjectId ?: return
        val before = _uiState.value.activeWebsiteHtml
        val updated = projectRepository.restoreVersion(projectId, versionNumber) ?: return
        val after = projectRepository.getPrimaryHtml(projectId).orEmpty()
        refreshBuildStudioProjects()
        _uiState.update {
            it.copy(
                activeWebsiteHtml = after,
                websiteEditableElements = WebsitePatchEngine.extractEditableElements(after),
                lastPatchDiffLines = WebsitePatchEngine.computeLineDiff(before, after),
                snackbarMessage = "Restored version v${updated.currentVersionNumber}."
            )
        }
    }

    // --- Build Studio Part 6: Android App ZIP Builder (Paid Only) ---

    fun startAndroidZipGeneration(
        projectName: String,
        masterPrompt: String
    ) {
        val ent = _uiState.value.currentEntitlements()
        if (!ent.buildStudioAndroidZipBuilderAllowed) {
            _uiState.update {
                it.copy(
                    androidBuildStage = AndroidBuildStage.FAILED,
                    androidBuildError = "Android ZIP Builder is locked on the Free plan. Activate PRO or MAX to build Android Studio ZIPs.",
                    snackbarMessage = "Android ZIP Builder requires PRO or MAX plan."
                )
            }
            return
        }
        val cleanPrompt = masterPrompt.trim()
        if (cleanPrompt.isEmpty()) {
            _uiState.update { it.copy(snackbarMessage = "Enter an Android App Master Prompt first.") }
            return
        }
        lastAndroidPrompt = cleanPrompt

        androidBuildJob?.cancel()
        androidBuildJob = viewModelScope.launch {
            _uiState.update {
                it.copy(
                    androidBuildStage = AndroidBuildStage.PREPARING,
                    androidBuildError = null
                )
            }
            postBuildStudioNotification(NOTIF_ANDROID_ID, "Venom Android ZIP Builder", "Preparing Kotlin/Compose project...", ongoing = true)

            try {
                val outcome = androidZipGenerator.generateAndroidZip(
                    context = appContext,
                    config = _uiState.value.buildStudioAiConfig,
                    masterPrompt = cleanPrompt,
                    projectId = _uiState.value.activeAndroidProjectId,
                    onStageChanged = { stage ->
                        _uiState.update { it.copy(androidBuildStage = stage) }
                        if (stage == AndroidBuildStage.CALLING_AI || stage == AndroidBuildStage.PACKAGING_ZIP) {
                            postBuildStudioNotification(NOTIF_ANDROID_ID, "Venom Android ZIP Builder", stage.label, ongoing = true)
                        }
                    },
                    onConfirmFallbackSwitch = { promptInfo -> confirmFallbackPromptFromUi(promptInfo) }
                )

                if (!outcome.success) {
                    val err = outcome.errorMessage ?: "Android ZIP generation failed."
                    postBuildStudioNotification(NOTIF_ANDROID_ID, "Android ZIP Failed", err, ongoing = false)
                    _uiState.update {
                        it.copy(
                            androidBuildStage = AndroidBuildStage.FAILED,
                            androidBuildError = err,
                            snackbarMessage = err
                        )
                    }
                    return@launch
                }

                _uiState.update { it.copy(androidBuildStage = AndroidBuildStage.SAVING) }
                val finalName = projectName.trim().ifBlank { outcome.appName }
                val saveRes = projectRepository.saveProject(
                    existingProjectId = _uiState.value.activeAndroidProjectId,
                    name = finalName,
                    type = BuildProjectType.ANDROID_APP,
                    files = outcome.textFiles,
                    packageName = outcome.packageName,
                    preferredProvider = outcome.providerUsed,
                    verificationStatus = BuildVerificationStatus.UNVERIFIED,
                    versionLabel = "Android ZIP (Unverified)",
                    promptSummary = cleanPrompt,
                    providerUsed = outcome.providerUsed?.displayName.orEmpty(),
                    modelUsed = outcome.modelUsed.orEmpty(),
                    allowOverwrite = false,
                    binaryArtifacts = mapOf("exports/${outcome.zipFileName}" to outcome.zipBytes),
                    zipArtifactFileName = outcome.zipFileName,
                    zipArtifactSizeBytes = outcome.zipBytes.size.toLong(),
                    zipArtifactSha256 = outcome.integrity?.sha256.orEmpty()
                )
                refreshBuildStudioProjects()
                val savedProject = when (saveRes) {
                    is ProjectSaveResult.Success -> saveRes.project
                    is ProjectSaveResult.NameConflict -> {
                        val alt = projectRepository.saveProject(
                            name = "$finalName (${System.currentTimeMillis() % 1000})",
                            type = BuildProjectType.ANDROID_APP,
                            files = outcome.textFiles,
                            packageName = outcome.packageName,
                            preferredProvider = outcome.providerUsed,
                            verificationStatus = BuildVerificationStatus.UNVERIFIED,
                            versionLabel = "Android ZIP (Unverified)",
                            promptSummary = cleanPrompt,
                            providerUsed = outcome.providerUsed?.displayName.orEmpty(),
                            modelUsed = outcome.modelUsed.orEmpty(),
                            binaryArtifacts = mapOf("exports/${outcome.zipFileName}" to outcome.zipBytes),
                            zipArtifactFileName = outcome.zipFileName,
                            zipArtifactSizeBytes = outcome.zipBytes.size.toLong(),
                            zipArtifactSha256 = outcome.integrity?.sha256.orEmpty()
                        )
                        refreshBuildStudioProjects()
                        (alt as? ProjectSaveResult.Success)?.project
                    }
                    is ProjectSaveResult.Error -> null
                }

                postBuildStudioNotification(NOTIF_ANDROID_ID, "Android ZIP Ready (Unverified)", "${outcome.zipFileName} saved to My Projects.", ongoing = false)
                addLog("BUILD_STUDIO", "Generated Android ZIP '${outcome.zipFileName}' (${outcome.zipBytes.size} bytes, Unverified)")
                _uiState.update {
                    it.copy(
                        activeAndroidProjectId = savedProject?.id ?: it.activeAndroidProjectId,
                        androidLastOutcome = outcome,
                        androidBuildStage = AndroidBuildStage.COMPLETED,
                        androidBuildError = null,
                        snackbarMessage = "Android Studio ZIP ready & saved (Unverified)."
                    )
                }
            } catch (_: CancellationException) {
                postBuildStudioNotification(NOTIF_ANDROID_ID, "Android ZIP Cancelled", "Generation stopped by user.", ongoing = false)
                _uiState.update {
                    it.copy(
                        androidBuildStage = AndroidBuildStage.CANCELLED,
                        snackbarMessage = "Android ZIP generation cancelled."
                    )
                }
            }
        }
    }

    fun cancelAndroidZipGeneration() {
        androidBuildJob?.cancel()
        androidBuildJob = null
    }

    fun retryAndroidZipGeneration(projectName: String) {
        if (lastAndroidPrompt.isNotBlank()) {
            startAndroidZipGeneration(projectName, lastAndroidPrompt)
        }
    }

    private fun postBuildStudioNotification(
        notificationId: Int,
        title: String,
        message: String,
        ongoing: Boolean,
        projectId: String = "",
        targetScreen: AppScreen = AppScreen.BuildStudioWebsiteBuilderSection
    ) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(appContext, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            return
        }
        val launchIntent = Intent(appContext, com.venomai.free.MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra("venom_open_screen", targetScreen::class.simpleName ?: "BuildStudioSection")
            if (projectId.isNotBlank()) putExtra("venom_project_id", projectId)
        }
        val pendingIntent = android.app.PendingIntent.getActivity(
            appContext,
            notificationId,
            launchIntent,
            android.app.PendingIntent.FLAG_UPDATE_CURRENT or android.app.PendingIntent.FLAG_IMMUTABLE
        )
        val builder = NotificationCompat.Builder(appContext, VenomApplication.CHANNEL_BUILD_STUDIO)
            .setSmallIcon(R.drawable.ic_venom_notif)
            .setContentTitle(title)
            .setContentText(message)
            .setStyle(NotificationCompat.BigTextStyle().bigText(message))
            .setContentIntent(pendingIntent)
            .setAutoCancel(!ongoing)
            .setOngoing(ongoing)
            .setOnlyAlertOnce(true)
            .setPriority(if (ongoing) NotificationCompat.PRIORITY_LOW else NotificationCompat.PRIORITY_HIGH)
        if (ongoing) {
            builder.setProgress(0, 0, true)
        }
        try {
            NotificationManagerCompat.from(appContext).notify(notificationId, builder.build())
        } catch (_: SecurityException) {
            // Ignored gracefully
        }
    }

    fun handleBuildStudioNotificationIntent(intent: Intent?) {
        val screenName = intent?.getStringExtra("venom_open_screen") ?: return
        val projectId = intent.getStringExtra("venom_project_id").orEmpty()
        if (projectId.isNotBlank()) {
            val proj = projectRepository.getProject(projectId)
            if (proj != null) {
                openBuildStudioProject(proj)
                return
            }
        }
        val target = when (screenName) {
            "BuildStudioWebsiteBuilderSection" -> AppScreen.BuildStudioWebsiteBuilderSection
            "BuildStudioAndroidBuilderSection" -> AppScreen.BuildStudioAndroidBuilderSection
            "BuildStudioProjectsSection" -> AppScreen.BuildStudioProjectsSection
            else -> AppScreen.BuildStudioSection
        }
        navigateTo(target)
    }

    private fun notifyAndAnnounceWebsiteCompletion(
        projectId: String,
        projectName: String,
        versionNumber: Int
    ) {
        val sig = "$projectId:$versionNumber"
        if (sig == lastAnnouncedCompletionSignature && sig.isNotBlank()) return
        lastAnnouncedCompletionSignature = sig

        val autoRun = _uiState.value.settings.autoRunWebsite
        postBuildStudioNotification(
            notificationId = NOTIF_WEBSITE_ID,
            title = "Website Ready: $projectName",
            message = if (autoRun) {
                "$projectName (v$versionNumber) ready & auto-running on localhost."
            } else {
                "$projectName (v$versionNumber) index.html created & verified. Tap to preview or run on localhost."
            },
            ongoing = false,
            projectId = projectId,
            targetScreen = AppScreen.BuildStudioWebsiteBuilderSection
        )
        if (autoRun) {
            val url = startLocalhostForActiveWebsite(openInChrome = true)
            _uiState.update {
                it.copy(
                    awaitingLocalhostRunConfirmation = false,
                    liveSummaryText = "Completed '$projectName' (v$versionNumber) • Running at ${url ?: "localhost"}."
                )
            }
            val liveState = _uiState.value.connectionState
            if (liveState != LiveConnectionState.IDLE && liveState != LiveConnectionState.ERROR) {
                liveClient.sendTextMessage(
                    "[BUILD STUDIO COMPLETED] Speak clearly to the user: \"Your website has been successfully created and is now running on localhost.\""
                )
            }
        } else {
            _uiState.update {
                it.copy(
                    awaitingLocalhostRunConfirmation = true,
                    liveSummaryText = "Completed '$projectName' (v$versionNumber) • Single-file index.html ready."
                )
            }
            val liveState = _uiState.value.connectionState
            if (liveState != LiveConnectionState.IDLE && liveState != LiveConnectionState.ERROR) {
                liveClient.sendTextMessage(
                    "[BUILD STUDIO COMPLETED] Speak clearly to the user: \"Your website has been successfully created.\" " +
                        "Then ask: \"Your website is ready. Would you like me to run it?\""
                )
            }
        }
    }

    fun toggleAutoRunWebsite(enabled: Boolean) {
        val updated = _uiState.value.settings.copy(autoRunWebsite = enabled)
        storage.saveSettings(updated)
        _uiState.update {
            it.copy(
                settings = updated,
                snackbarMessage = if (enabled) "Auto Run Website ON" else "Auto Run Website OFF"
            )
        }
    }

    private fun executeRunWebsiteTool(call: LiveFunctionCall): com.venomai.free.data.tools.ToolExecutionResult {
        val action = call.args["action"]?.jsonPrimitive?.contentOrNull?.trim()?.lowercase() ?: "start"
        return when (action) {
            "start", "open_chrome" -> {
                val url = startLocalhostForActiveWebsite(openInChrome = true)
                if (url != null) {
                    com.venomai.free.data.tools.ToolExecutionResult(
                        responseText = "Website local server started at $url and opened in Chrome.",
                        chatNotice = "Running $url"
                    )
                } else {
                    val err = _uiState.value.localServerState.errorMessage ?: "No website project found."
                    com.venomai.free.data.tools.ToolExecutionResult(
                        responseText = "Failed to start website: $err",
                        chatNotice = err,
                        isError = true
                    )
                }
            }
            "refresh" -> {
                restartLocalhostServer()
                val st = _uiState.value.localServerState
                if (st.isRunning) {
                    com.venomai.free.data.tools.ToolExecutionResult(
                        responseText = "Website server refreshed at ${st.url}.",
                        chatNotice = "Refreshed ${st.url}"
                    )
                } else {
                    com.venomai.free.data.tools.ToolExecutionResult(
                        responseText = "Website refresh failed: ${st.errorMessage ?: "server not running"}",
                        chatNotice = "refresh failed",
                        isError = true
                    )
                }
            }
            "stop" -> {
                stopLocalhostServer()
                com.venomai.free.data.tools.ToolExecutionResult(
                    responseText = "Localhost website server stopped.",
                    chatNotice = "Server stopped"
                )
            }
            "status" -> {
                val st = _uiState.value.localServerState
                if (st.isRunning) {
                    com.venomai.free.data.tools.ToolExecutionResult(
                        responseText = "Website '${st.projectName}' is running at ${st.url}.",
                        chatNotice = st.url
                    )
                } else {
                    com.venomai.free.data.tools.ToolExecutionResult(
                        responseText = "Localhost website server is currently stopped.",
                        chatNotice = "Stopped"
                    )
                }
            }
            else -> com.venomai.free.data.tools.ToolExecutionResult(
                responseText = "Unsupported run_website action '$action'.",
                chatNotice = "invalid action",
                isError = true
            )
        }
    }

    private fun notifyAndAnnounceBuildError(title: String, errorMsg: String, projectId: String = "") {
        postBuildStudioNotification(
            notificationId = NOTIF_WEBSITE_ID,
            title = title,
            message = errorMsg.take(220),
            ongoing = false,
            projectId = projectId,
            targetScreen = AppScreen.BuildStudioSection
        )
        _uiState.update { it.copy(liveSummaryText = "$title: ${errorMsg.take(140)}") }
        val liveState = _uiState.value.connectionState
        if (liveState != LiveConnectionState.IDLE && liveState != LiveConnectionState.ERROR) {
            liveClient.sendTextMessage(
                "[BUILD STUDIO ERROR] Inform the user briefly by voice that $title occurred: ${errorMsg.take(160)}"
            )
        }
    }

    fun startLocalhostForActiveWebsite(openInChrome: Boolean = true): String? {
        val projectId = _uiState.value.activeWebsiteProjectId
            ?: _uiState.value.activeStudioWorkspaceProjectId
            ?: projectRepository.listProjects().firstOrNull { it.type == BuildProjectType.WEBSITE }?.id
        if (projectId == null) {
            showSnackbar("No website project found to run on localhost.")
            return null
        }
        val project = projectRepository.getProject(projectId) ?: return null
        val wsDir = projectRepository.getWorkspaceDirectory(projectId)
        val indexFile = File(wsDir, "index.html")
        if (!indexFile.exists() && _uiState.value.activeWebsiteHtml.isNotBlank()) {
            indexFile.writeText(_uiState.value.activeWebsiteHtml, Charsets.UTF_8)
        }
        val state = localWebsiteServer.start(wsDir, projectId, project.name)
        _uiState.update {
            it.copy(
                localServerState = state,
                awaitingLocalhostRunConfirmation = false,
                snackbarMessage = if (state.isRunning) "Local server running at ${state.url}" else (state.errorMessage ?: "Local server failed")
            )
        }
        if (state.isRunning && openInChrome) {
            launchUrlInChrome(state.url)
        }
        return if (state.isRunning) state.url else null
    }

    fun restartLocalhostServer() {
        val state = localWebsiteServer.restart()
        _uiState.update {
            it.copy(
                localServerState = state,
                snackbarMessage = if (state.isRunning) "Restarted localhost server on ${state.url}" else (state.errorMessage ?: "Restart failed")
            )
        }
    }

    fun stopLocalhostServer() {
        val state = localWebsiteServer.stop()
        _uiState.update {
            it.copy(
                localServerState = state,
                snackbarMessage = "Localhost server stopped."
            )
        }
    }

    fun launchUrlInChrome(url: String) {
        val viewIntent = Intent(Intent.ACTION_VIEW, Uri.parse(url)).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        val chromeIntent = Intent(viewIntent).apply { setPackage("com.android.chrome") }
        try {
            if (chromeIntent.resolveActivity(appContext.packageManager) != null) {
                appContext.startActivity(chromeIntent)
            } else {
                appContext.startActivity(viewIntent)
            }
        } catch (e: Exception) {
            showSnackbar("Could not open browser for $url: ${e.message}")
        }
    }

    // --- Build Studio Dedicated Chat UI (Multi-Format Tasks: PDF, ZIP, MD, TXT, HTML, JSON, KT) ---

    fun selectStudioChatTarget(target: BuildTargetType) {
        _uiState.update { it.copy(studioChatTarget = target) }
    }

    fun selectStudioWorkspaceProject(projectId: String?) {
        _uiState.update { it.copy(activeStudioWorkspaceProjectId = projectId) }
    }

    fun importZipToStudioWorkspace(fileName: String, zipBytes: ByteArray) {
        when (val res = projectRepository.importZipArchiveAsProject(fileName, zipBytes)) {
            is ProjectSaveResult.Success -> {
                refreshBuildStudioProjects()
                _uiState.update {
                    it.copy(
                        activeStudioWorkspaceProjectId = res.project.id,
                        snackbarMessage = "Imported '${res.project.name}' into persistent workspace."
                    )
                }
            }
            is ProjectSaveResult.NameConflict -> showSnackbar(res.message)
            is ProjectSaveResult.Error -> showSnackbar(res.message)
        }
    }

    fun exportActiveWorkspaceZip() {
        val wsId = _uiState.value.activeStudioWorkspaceProjectId ?: run {
            showSnackbar("Select a workspace project first.")
            return
        }
        val proj = projectRepository.listProjects().firstOrNull { it.id == wsId } ?: return
        val bytes = projectRepository.exportProjectAsVerifiedZip(wsId)
        if (bytes == null) {
            showSnackbar("Workspace has no files to export.")
            return
        }
        val zipName = "${proj.name.lowercase().replace(Regex("[^a-z0-9-]+"), "-")}-v${proj.currentVersionNumber}.zip"
        exportBytesToDownloads(zipName, "application/zip", bytes)
    }

    fun rollbackStudioWorkspaceCheckpoint() {
        val wsId = _uiState.value.activeStudioWorkspaceProjectId ?: run {
            showSnackbar("No active workspace project selected.")
            return
        }
        val restored = projectRepository.undoVersion(wsId)
        if (restored != null) {
            refreshBuildStudioProjects()
            showSnackbar("Restored '${restored.name}' to checkpoint v${restored.currentVersionNumber}.")
        } else {
            showSnackbar("Already at the earliest checkpoint.")
        }
    }

    fun executeStudioWorkspaceCommand(rawCommand: String) {
        val clean = rawCommand.trim()
        if (clean.isEmpty()) return
        val wsId = _uiState.value.activeStudioWorkspaceProjectId
        val wsDir = if (wsId != null) {
            projectRepository.getWorkspaceDirectory(wsId)
        } else {
            File(appContext.filesDir, "buildstudio/scratch_ws").apply { if (!exists()) mkdirs() }
        }
        viewModelScope.launch {
            val runResult = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                WorkspacePatchAndCommandEngine.executeWorkspaceCommand(wsDir, clean)
            }
            val msg = StudioChatMessage(
                role = StudioChatRole.ASSISTANT,
                text = "Executed command in `${wsDir.name}` (exit=${runResult.exitCode}, ${runResult.durationMs}ms).",
                commandRuns = listOf(runResult)
            )
            val updatedMsgs = _uiState.value.studioChatMessages + msg
            if (wsId != null && runResult.exitCode == 0) {
                kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                    val synced = linkedMapOf<String, String>()
                    wsDir.walkTopDown().filter { it.isFile && it.length() <= 512 * 1024 }.forEach { f ->
                        val rel = f.relativeTo(wsDir).path.replace('\\', '/')
                        if (!rel.startsWith(".")) {
                            runCatching { synced[rel] = f.readText(Charsets.UTF_8) }
                        }
                    }
                    if (synced.isNotEmpty()) {
                        projectRepository.commitEditedVersion(
                            projectId = wsId,
                            newFiles = synced,
                            label = "Terminal: ${clean.take(40)}",
                            promptSummary = clean,
                            providerUsed = "Workspace Terminal",
                            modelUsed = ""
                        )
                    }
                }
                refreshBuildStudioProjects()
            }
            _uiState.update {
                it.copy(
                    studioChatMessages = updatedMsgs,
                    studioTerminalHistory = (listOf(runResult) + it.studioTerminalHistory).take(40)
                )
            }
            persistActiveConversation(updatedMsgs, clean)
        }
    }

    fun toggleStudioAutoVerify(enabled: Boolean) {
        _uiState.update { it.copy(studioAutoVerifyFiles = enabled) }
    }

    fun toggleStudioAutoCheckpoint(enabled: Boolean) {
        _uiState.update { it.copy(studioAutoCheckpoint = enabled) }
    }

    fun toggleStudioAutoExportZip(enabled: Boolean) {
        _uiState.update { it.copy(studioAutoExportZip = enabled) }
    }

    private fun persistActiveConversation(messages: List<StudioChatMessage>, titleHint: String? = null) {
        val existingList = studioConversationRepo.loadConversations().toMutableList()
        val activeId = _uiState.value.activeStudioConversationId.ifBlank { java.util.UUID.randomUUID().toString() }
        val idx = existingList.indexOfFirst { it.id == activeId }
        val currentTitle = if (idx >= 0) existingList[idx].title else (titleHint?.take(40)?.ifBlank { "Studio Session" } ?: "Studio Session")
        val updated = StudioConversation(
            id = activeId,
            title = if (currentTitle == "New Studio Session" && !titleHint.isNullOrBlank()) titleHint.take(40) else currentTitle,
            target = _uiState.value.studioChatTarget,
            createdAtMs = if (idx >= 0) existingList[idx].createdAtMs else System.currentTimeMillis(),
            updatedAtMs = System.currentTimeMillis(),
            messages = messages.map { it.copy(artifactIds = it.artifacts.map { a -> a.id }.ifEmpty { it.artifactIds }) }
        )
        if (idx >= 0) existingList[idx] = updated else existingList.add(0, updated)
        studioConversationRepo.saveConversations(existingList)
        _uiState.update {
            it.copy(
                activeStudioConversationId = activeId,
                studioConversations = existingList.sortedByDescending { c -> c.updatedAtMs }
            )
        }
    }

    fun createNewStudioConversation() {
        val newConv = StudioConversation(
            title = "New Studio Session",
            target = _uiState.value.studioChatTarget
        )
        val list = listOf(newConv) + studioConversationRepo.loadConversations()
        studioConversationRepo.saveConversations(list)
        _uiState.update {
            it.copy(
                activeStudioConversationId = newConv.id,
                studioConversations = list,
                studioChatMessages = emptyList(),
                studioLiveExecutionSteps = emptyList()
            )
        }
    }

    fun selectStudioConversation(conversationId: String) {
        val conv = studioConversationRepo.loadConversations().firstOrNull { it.id == conversationId } ?: return
        _uiState.update {
            it.copy(
                activeStudioConversationId = conv.id,
                studioChatTarget = conv.target,
                studioChatMessages = conv.messages,
                studioLiveExecutionSteps = emptyList()
            )
        }
    }

    fun renameStudioConversation(conversationId: String, newTitle: String) {
        val clean = newTitle.trim()
        if (clean.isEmpty()) return
        val list = studioConversationRepo.loadConversations().map {
            if (it.id == conversationId) it.copy(title = clean, updatedAtMs = System.currentTimeMillis()) else it
        }
        studioConversationRepo.saveConversations(list)
        _uiState.update { it.copy(studioConversations = list) }
    }

    fun deleteStudioConversation(conversationId: String) {
        val list = studioConversationRepo.loadConversations().filterNot { it.id == conversationId }
        studioConversationRepo.saveConversations(list)
        val nextActive = if (_uiState.value.activeStudioConversationId == conversationId) list.firstOrNull() else list.firstOrNull { it.id == _uiState.value.activeStudioConversationId }
        _uiState.update {
            it.copy(
                studioConversations = list,
                activeStudioConversationId = nextActive?.id.orEmpty(),
                studioChatMessages = nextActive?.messages ?: emptyList()
            )
        }
    }

    fun clearBuildStudioChat() {
        persistActiveConversation(emptyList())
        _uiState.update { it.copy(studioChatMessages = emptyList(), studioLiveExecutionSteps = emptyList(), snackbarMessage = "Build Studio chat cleared.") }
    }

    fun stopBuildStudioChatGeneration() {
        studioChatJob?.cancel()
        studioChatJob = null
        val running = _uiState.value.studioTaskQueue.firstOrNull {
            it.status == StudioTaskStatus.RUNNING || it.status == StudioTaskStatus.PLANNING
        }
        val tasks = if (running != null) {
            studioTaskEngine.updateStatus(running.id, StudioTaskStatus.CANCELLED, "Cancelled by user")
        } else _uiState.value.studioTaskQueue
        _uiState.update {
            it.copy(
                isStudioChatBusy = false,
                studioTaskQueue = tasks,
                snackbarMessage = "Generation stopped."
            )
        }
    }

    fun regenerateLastStudioResponse() {
        if (_uiState.value.isStudioChatBusy) return
        val msgs = _uiState.value.studioChatMessages
        val lastUserIdx = msgs.indexOfLast { it.role == StudioChatRole.USER }
        if (lastUserIdx < 0) return
        val prompt = msgs[lastUserIdx].text
        val trimmedHistory = msgs.take(lastUserIdx)
        _uiState.update { it.copy(studioChatMessages = trimmedHistory) }
        sendBuildStudioChatMessage(prompt)
    }

    fun continueStudioResponse() {
        if (_uiState.value.isStudioChatBusy || _uiState.value.studioChatMessages.isEmpty()) return
        sendBuildStudioChatMessage("Continue from your previous response with full remaining details, code, or missing sections without repeating what you already wrote.")
    }

    fun editAndResubmitStudioPrompt(messageId: String, newPrompt: String) {
        if (_uiState.value.isStudioChatBusy) return
        val clean = newPrompt.trim()
        if (clean.isEmpty()) return
        val msgs = _uiState.value.studioChatMessages
        val idx = msgs.indexOfFirst { it.id == messageId }
        if (idx < 0) return
        _uiState.update { it.copy(studioChatMessages = msgs.take(idx)) }
        sendBuildStudioChatMessage(clean)
    }

    fun updateStudioArtifact(artifactId: String, newBytes: ByteArray, newPreview: String, pageCount: Int = 1) {
        val updated = studioConversationRepo.updateArtifactContent(artifactId, newBytes, newPreview, pageCount) ?: return
        val updatedMsgs = _uiState.value.studioChatMessages.map { m ->
            m.copy(artifacts = m.artifacts.map { a -> if (a.id == artifactId) updated else a })
        }
        persistActiveConversation(updatedMsgs)
        _uiState.update { it.copy(studioChatMessages = updatedMsgs) }
    }

    fun renameStudioArtifact(artifactId: String, newFileName: String) {
        val updated = studioConversationRepo.renameArtifact(artifactId, newFileName) ?: return
        val updatedMsgs = _uiState.value.studioChatMessages.map { m ->
            m.copy(artifacts = m.artifacts.map { a -> if (a.id == artifactId) updated else a })
        }
        persistActiveConversation(updatedMsgs)
        _uiState.update { it.copy(studioChatMessages = updatedMsgs, snackbarMessage = "Renamed to ${updated.fileName}") }
    }

    fun deleteStudioArtifact(artifactId: String) {
        if (!studioConversationRepo.deleteArtifact(artifactId)) return
        val updatedMsgs = _uiState.value.studioChatMessages.map { m ->
            m.copy(
                artifacts = m.artifacts.filterNot { it.id == artifactId },
                artifactIds = m.artifactIds.filterNot { it == artifactId }
            )
        }
        persistActiveConversation(updatedMsgs)
        _uiState.update { it.copy(studioChatMessages = updatedMsgs, snackbarMessage = "Deleted generated file.") }
    }

    fun pauseOrResumeStudioTask(taskId: String) {
        val task = _uiState.value.studioTaskQueue.firstOrNull { it.id == taskId } ?: return
        val nextStatus = if (task.status == StudioTaskStatus.PAUSED) StudioTaskStatus.RUNNING else StudioTaskStatus.PAUSED
        val tasks = studioTaskEngine.updateStatus(taskId, nextStatus, if (nextStatus == StudioTaskStatus.PAUSED) "Paused by user" else "Resumed")
        _uiState.update { it.copy(studioTaskQueue = tasks) }
    }

    fun cancelStudioTask(taskId: String) {
        val tasks = studioTaskEngine.updateStatus(taskId, StudioTaskStatus.CANCELLED, "Cancelled")
        _uiState.update { it.copy(studioTaskQueue = tasks) }
    }

    fun retryStudioTask(taskId: String) {
        if (!studioTaskEngine.canRetry(taskId)) {
            showSnackbar("Task already completed — duplicate retry prevented.")
            return
        }
        val task = _uiState.value.studioTaskQueue.firstOrNull { it.id == taskId } ?: return
        sendBuildStudioChatMessage(task.prompt)
    }

    fun clearFinishedStudioTasks() {
        val tasks = studioTaskEngine.clearFinishedTasks()
        _uiState.update { it.copy(studioTaskQueue = tasks) }
    }

    fun sendBuildStudioChatMessage(rawPrompt: String) {
        val clean = rawPrompt.trim()
        if (clean.isEmpty() || _uiState.value.isStudioChatBusy) return
        val target = _uiState.value.studioChatTarget
        val userMsg = StudioChatMessage(role = StudioChatRole.USER, text = clean)
        val historyBefore = _uiState.value.studioChatMessages
        val newMsgsAfterUser = historyBefore + userMsg
        val queuedTask = studioTaskEngine.enqueueTask(clean, clean, target.shortLabel)

        _uiState.update {
            it.copy(
                studioChatMessages = newMsgsAfterUser,
                isStudioChatBusy = true,
                studioLiveExecutionSteps = emptyList(),
                studioTaskQueue = listOf(queuedTask) + it.studioTaskQueue.filterNot { t -> t.id == queuedTask.id }
            )
        }
        persistActiveConversation(newMsgsAfterUser, clean)

        studioChatJob?.cancel()
        studioChatJob = viewModelScope.launch {
            try {
                val activeProjectId = _uiState.value.activeStudioWorkspaceProjectId
                    ?: when (target) {
                        BuildTargetType.WEBSITE -> _uiState.value.activeWebsiteProjectId
                        BuildTargetType.ANDROID -> _uiState.value.activeAndroidProjectId
                    }
                val allProjectsList = projectRepository.listProjects()
                val activeProj = activeProjectId?.let { id ->
                    allProjectsList.firstOrNull { it.id == id }
                }
                val projFiles = activeProj?.let { projectRepository.getProjectFiles(it.id) } ?: emptyMap()

                val runningTasks = studioTaskEngine.updateStatus(queuedTask.id, StudioTaskStatus.RUNNING, "Executing via ${target.shortLabel} AI...")
                _uiState.update { it.copy(studioTaskQueue = runningTasks) }

                val reply = studioChatEngine.sendStudioChat(
                    config = _uiState.value.buildStudioAiConfig,
                    target = target,
                    userPrompt = clean,
                    activeProject = activeProj,
                    projectFiles = projFiles,
                    allProjects = allProjectsList,
                    projectRepository = projectRepository,
                    history = historyBefore,
                    onStageUpdate = { steps ->
                        _uiState.update { it.copy(studioLiveExecutionSteps = steps) }
                    },
                    onConfirmFallbackSwitch = { promptInfo -> confirmFallbackPromptFromUi(promptInfo) },
                    onCommandExecuted = { run ->
                        val dir = getActiveWorkspaceDirectory()
                        persistentShellManager.appendAgentCommandRun(dir, run)
                        _uiState.update { st ->
                            st.copy(studioTerminalHistory = (listOf(run) + st.studioTerminalHistory).take(40))
                        }
                    }
                )

                reply.artifacts.forEach { studioConversationRepo.saveArtifact(it) }
                if (reply.fileChanges.isNotEmpty() || reply.targetProjectId != null) {
                    refreshBuildStudioProjects()
                }
                if (reply.targetProjectId != null) {
                    val targetFiles = projectRepository.getProjectFiles(reply.targetProjectId)
                    val html = targetFiles["index.html"]
                    _uiState.update {
                        it.copy(
                            activeStudioWorkspaceProjectId = reply.targetProjectId,
                            activeWebsiteProjectId = if (html != null) reply.targetProjectId else it.activeWebsiteProjectId,
                            activeWebsiteHtml = html ?: it.activeWebsiteHtml
                        )
                    }
                }
                val hasFailed = reply.tasks.any { it.status == StudioTaskStatus.FAILED }
                val finalTasks = studioTaskEngine.updateStatus(
                    queuedTask.id,
                    if (hasFailed) StudioTaskStatus.FAILED else StudioTaskStatus.COMPLETED,
                    if (hasFailed) reply.text.take(80) else "Completed (${reply.artifacts.size} file(s))"
                )

                addLog("BUILD_STUDIO_CHAT", "Reply via ${reply.providerUsed.ifBlank { "Pipeline" }} (${reply.artifacts.size} artifact(s))")
                val finalMsgs = _uiState.value.studioChatMessages + reply
                _uiState.update {
                    it.copy(
                        studioChatMessages = finalMsgs,
                        isStudioChatBusy = false,
                        studioTaskQueue = finalTasks
                    )
                }
                persistActiveConversation(finalMsgs, clean)
            } catch (_: CancellationException) {
                val cancelledTasks = studioTaskEngine.updateStatus(queuedTask.id, StudioTaskStatus.CANCELLED, "Cancelled")
                _uiState.update { it.copy(isStudioChatBusy = false, studioTaskQueue = cancelledTasks) }
            } catch (e: Exception) {
                val failedTasks = studioTaskEngine.updateStatus(queuedTask.id, StudioTaskStatus.FAILED, "Error", e.message)
                _uiState.update {
                    it.copy(
                        isStudioChatBusy = false,
                        studioTaskQueue = failedTasks,
                        snackbarMessage = e.message ?: "Studio execution failed."
                    )
                }
            }
        }
    }

    // --- Part 7: Gemini Live Voice <-> Project Intelligence & Coding Bridge ---

    private fun maybeHandleBuildStudioVoiceCommand(transcript: String) {
        val intent = BuildStudioVoiceCoordinator.detectVoiceIntent(
            transcript = transcript,
            awaitingLocalhostConfirmation = _uiState.value.awaitingLocalhostRunConfirmation,
            hasActiveWebsite = !_uiState.value.activeWebsiteProjectId.isNullOrBlank()
        ) ?: return
        val ent = _uiState.value.currentEntitlements()
        viewModelScope.launch {
            when (intent) {
                is BuildStudioVoiceIntent.ConfirmRunLocalhost -> {
                    val url = startLocalhostForActiveWebsite(openInChrome = true)
                    if (url != null) {
                        liveClient.sendTextMessage(
                            "[LOCALHOST SERVER RUNNING] Opened the user's website in Chrome at $url. Confirm this briefly."
                        )
                    } else {
                        liveClient.sendTextMessage(
                            "[LOCALHOST SERVER ERROR] Could not start localhost server because no index.html project was found."
                        )
                    }
                }
                is BuildStudioVoiceIntent.InspectProject -> {
                    val projects = projectRepository.listProjects()
                    val match = BuildStudioProjectIntelligenceEngine.findMatchingProject(intent.query, projects)
                    if (match == null) {
                        liveClient.sendTextMessage(
                            "[BUILD STUDIO RESULT] No projects exist in My Projects yet. Inform the user honestly."
                        )
                        return@launch
                    }
                    val files = projectRepository.getProjectFiles(match.id)
                    val report = BuildStudioProjectIntelligenceEngine.inspectProject(match, files)
                    liveClient.sendTextMessage(
                        "[BUILD STUDIO PROJECT INSPECTION]\n${report.summaryText}\nSummarize completed sections, pending items, and any issues clearly for the user."
                    )
                }
                is BuildStudioVoiceIntent.CreateWebsite -> {
                    if (!ent.buildStudioWebsiteBuilderAllowed) {
                        liveClient.sendTextMessage(
                            "[BUILD STUDIO ACCESS LOCKED] Website Builder requires a PRO or MAX paid plan (currently ${ent.effectivePlan.label}). Inform the user honestly without claiming success."
                        )
                        return@launch
                    }
                    val outcome = websiteGenerator.generateWebsite(
                        config = _uiState.value.buildStudioAiConfig,
                        masterPrompt = intent.prompt
                    )
                    if (outcome.success) {
                        val saveRes = projectRepository.saveProject(
                            name = "Voice Website ${System.currentTimeMillis() % 1000}",
                            type = BuildProjectType.WEBSITE,
                            files = mapOf("index.html" to outcome.html),
                            preferredProvider = outcome.providerUsed,
                            verificationStatus = BuildVerificationStatus.VALIDATED,
                            promptSummary = intent.prompt,
                            providerUsed = outcome.providerUsed?.displayName.orEmpty(),
                            modelUsed = outcome.modelUsed.orEmpty()
                        )
                        refreshBuildStudioProjects()
                        val proj = (saveRes as? ProjectSaveResult.Success)?.project
                        if (proj != null) {
                            _uiState.update {
                                it.copy(
                                    activeWebsiteProjectId = proj.id,
                                    activeStudioWorkspaceProjectId = proj.id,
                                    activeWebsiteHtml = outcome.html,
                                    websiteEditableElements = WebsitePatchEngine.extractEditableElements(outcome.html)
                                )
                            }
                            notifyAndAnnounceWebsiteCompletion(proj.id, proj.name, proj.currentVersionNumber)
                        } else {
                            notifyAndAnnounceWebsiteCompletion("", "Voice Website", 1)
                        }
                    } else {
                        notifyAndAnnounceBuildError("Website Build Failed", outcome.errorMessage ?: "Unknown build failure")
                    }
                }
                is BuildStudioVoiceIntent.EditWebsite -> {
                    if (!ent.buildStudioWebsiteBuilderAllowed) {
                        liveClient.sendTextMessage(
                            "[BUILD STUDIO ACCESS LOCKED] AI Website Editing requires a PRO or MAX paid plan."
                        )
                        return@launch
                    }
                    val projects = projectRepository.listProjects().filter { it.type == BuildProjectType.WEBSITE }
                    val targetProj = _uiState.value.activeWebsiteProjectId?.let { id -> projects.firstOrNull { it.id == id } }
                        ?: BuildStudioProjectIntelligenceEngine.findMatchingProject(intent.instruction, projects)
                    if (targetProj == null) {
                        liveClient.sendTextMessage("[BUILD STUDIO RESULT] No saved website project found to edit.")
                        return@launch
                    }
                    val html = projectRepository.getPrimaryHtml(targetProj.id).orEmpty()
                    val backup = projectRepository.createAutoBackupBeforeEdit(targetProj.id)
                    val patch = WebsitePatchEngine.requestAndApplyTargetedEdit(
                        fallbackExecutor = buildStudioFallbackExecutor,
                        config = _uiState.value.buildStudioAiConfig,
                        projectId = targetProj.id,
                        currentHtml = html,
                        editInstruction = intent.instruction
                    )
                    if (patch.success) {
                        projectRepository.commitEditedVersion(
                            projectId = targetProj.id,
                            newFiles = mapOf("index.html" to patch.patchedHtml),
                            label = "Voice Patch",
                            promptSummary = intent.instruction,
                            providerUsed = patch.providerUsed?.displayName.orEmpty(),
                            modelUsed = patch.modelUsed.orEmpty()
                        )
                        refreshBuildStudioProjects()
                        _uiState.update {
                            it.copy(
                                activeWebsiteProjectId = targetProj.id,
                                activeWebsiteHtml = patch.patchedHtml,
                                websiteEditableElements = WebsitePatchEngine.extractEditableElements(patch.patchedHtml),
                                lastPatchDiffLines = patch.diffLines
                            )
                        }
                        liveClient.sendTextMessage(
                            "[BUILD STUDIO RESULT] Applied ${patch.patchesApplied} targeted patch(es) to '${targetProj.name}' via ${patch.providerUsed?.displayName} with automatic backup. Ask: \"Would you like me to run the updated website on localhost?\""
                        )
                        _uiState.update { it.copy(awaitingLocalhostRunConfirmation = true) }
                        postBuildStudioNotification(
                            NOTIF_WEBSITE_ID,
                            "Website Updated: ${targetProj.name}",
                            "Applied ${patch.patchesApplied} incremental patch(es).",
                            ongoing = false,
                            projectId = targetProj.id
                        )
                    } else {
                        if (backup != null) projectRepository.restoreVersion(targetProj.id, backup.versionNumber)
                        notifyAndAnnounceBuildError("Website Edit Failed", patch.errorMessage ?: "Rolled back safely", targetProj.id)
                    }
                }
                is BuildStudioVoiceIntent.CreateAndroidApp -> {
                    if (!ent.buildStudioAndroidZipBuilderAllowed) {
                        liveClient.sendTextMessage(
                            "[BUILD STUDIO ACCESS LOCKED] Android ZIP Builder requires a PRO or MAX paid plan."
                        )
                        return@launch
                    }
                    val outcome = androidZipGenerator.generateAndroidZip(
                        context = appContext,
                        config = _uiState.value.buildStudioAiConfig,
                        masterPrompt = intent.prompt
                    )
                    if (outcome.success) {
                        projectRepository.saveProject(
                            name = outcome.appName,
                            type = BuildProjectType.ANDROID_APP,
                            files = outcome.textFiles,
                            packageName = outcome.packageName,
                            preferredProvider = outcome.providerUsed,
                            verificationStatus = BuildVerificationStatus.UNVERIFIED,
                            promptSummary = intent.prompt,
                            providerUsed = outcome.providerUsed?.displayName.orEmpty(),
                            modelUsed = outcome.modelUsed.orEmpty(),
                            binaryArtifacts = mapOf("exports/${outcome.zipFileName}" to outcome.zipBytes),
                            zipArtifactFileName = outcome.zipFileName,
                            zipArtifactSizeBytes = outcome.zipBytes.size.toLong(),
                            zipArtifactSha256 = outcome.integrity?.sha256.orEmpty()
                        )
                        refreshBuildStudioProjects()
                        liveClient.sendTextMessage(
                            "[BUILD STUDIO RESULT] Android Studio project ZIP '${outcome.zipFileName}' created via ${outcome.providerUsed?.displayName} and saved in My Projects (Status: Unverified until compiled in supported Gradle environment)."
                        )
                    } else {
                        liveClient.sendTextMessage(
                            "[BUILD STUDIO ERROR] Android ZIP generation failed: ${outcome.errorMessage}"
                        )
                    }
                }
            }
        }
    }

    fun toggleBargeIn() {
        toggleBargeInEnabled(!_uiState.value.isBargeInEnabled)
    }

    fun toggleBargeInEnabled(enabled: Boolean) {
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

    fun inspectProjectIntelligence(projectId: String): ProjectInspectionReport? {
        val project = projectRepository.getProject(projectId) ?: return null
        val files = projectRepository.getProjectFiles(projectId)
        return BuildStudioProjectIntelligenceEngine.inspectProject(project, files)
    }

    fun updateProjectIntelligenceNotes(projectId: String, purpose: String, pendingCsv: String) {
        val project = projectRepository.getProject(projectId) ?: return
        val updated = project.intelligence.copy(
            purpose = purpose.trim(),
            pendingFeatures = pendingCsv.split(",").map { it.trim() }.filter { it.isNotEmpty() }
        )
        projectRepository.updateProjectIntelligence(projectId, updated)
        refreshBuildStudioProjects()
        _uiState.update { it.copy(snackbarMessage = "Updated Project Intelligence memory.") }
    }

    fun clearProjectIntelligenceMemory(projectId: String) {
        projectRepository.clearProjectIntelligence(projectId)
        refreshBuildStudioProjects()
        _uiState.update { it.copy(snackbarMessage = "Cleared Project Intelligence memory.") }
    }

    // --- Part 8: Website Deployment Assistant ---

    fun selectDeployProvider(provider: HostingProviderOption) {
        _uiState.update { it.copy(selectedDeployProvider = provider) }
    }

    fun saveAndVerifyHostingUrl(
        projectId: String,
        provider: HostingProviderOption,
        siteUrl: String,
        customDomain: String
    ) {
        val cleanUrl = siteUrl.trim()
        if (cleanUrl.isEmpty()) {
            _uiState.update { it.copy(snackbarMessage = "Enter a live URL to save & verify.") }
            return
        }
        viewModelScope.launch {
            _uiState.update { it.copy(isVerifyingLiveUrl = true, liveUrlVerificationResult = null) }
            val result = WebsiteDeploymentAssistant.verifyLiveUrl(cleanUrl)
            val meta = com.venomai.free.buildstudio.storage.BuildHostingMetadata(
                providerLabel = provider.displayName,
                siteUrl = cleanUrl,
                customDomain = customDomain.trim(),
                lastDeployedAtMs = System.currentTimeMillis(),
                isVerifiedLive = result.isLive,
                lastVerificationStatus = result.message
            )
            projectRepository.updateHostingMetadata(projectId, meta)
            refreshBuildStudioProjects()
            _uiState.update {
                it.copy(
                    isVerifyingLiveUrl = false,
                    liveUrlVerificationResult = result,
                    snackbarMessage = result.message
                )
            }
        }
    }

    // --- Part 9: Encrypted Backup & Restore Center (Paid Only) ---

    fun setBackupScheduleFrequency(freq: BackupScheduleFrequency) {
        storage.saveBackupScheduleFrequency(freq)
        _uiState.update {
            it.copy(
                backupScheduleFrequency = freq,
                snackbarMessage = "Backup schedule set to ${freq.label}."
            )
        }
    }

    fun createEncryptedBackup(
        password: String,
        sections: Set<BackupSection>
    ) {
        val ent = _uiState.value.currentEntitlements()
        if (!ent.buildStudioBackupRestoreAllowed) {
            _uiState.update { it.copy(snackbarMessage = "Encrypted Backup & Restore requires a PRO or MAX paid plan.") }
            return
        }
        viewModelScope.launch(Dispatchers.IO) {
            _uiState.update { it.copy(isBackupBusy = true, backupStatusMessage = "Encrypting backup archive...") }
            val current = _uiState.value
            val result = backupManager.createEncryptedBackup(
                password = password,
                sections = sections,
                appVersionName = BuildConfig.VERSION_NAME,
                settings = current.settings,
                customInstructions = current.customInstructions,
                girlfriendMode = current.girlfriendMode,
                memories = memoryStore.all(),
                transcripts = current.transcripts,
                aiConfig = current.buildStudioAiConfig,
                projectRepository = projectRepository,
                isScheduled = false
            )
            if (result.success) {
                storage.saveLastScheduledBackupAtMs(System.currentTimeMillis())
                addLog("BACKUP", "Created encrypted backup ${result.fileName} (${result.archiveBytes.size} bytes)")
                _uiState.update {
                    it.copy(
                        isBackupBusy = false,
                        backupHistory = backupManager.listBackupHistory(),
                        backupStatusMessage = "Encrypted backup created: ${result.fileName}",
                        snackbarMessage = "Backup encrypted & saved (${result.fileName})."
                    )
                }
            } else {
                _uiState.update {
                    it.copy(
                        isBackupBusy = false,
                        backupStatusMessage = result.errorMessage ?: "Backup failed.",
                        snackbarMessage = result.errorMessage
                    )
                }
            }
        }
    }

    fun previewEncryptedBackup(archiveBytes: ByteArray, password: String) {
        val ent = _uiState.value.currentEntitlements()
        if (!ent.buildStudioBackupRestoreAllowed) {
            _uiState.update { it.copy(snackbarMessage = "Encrypted Backup & Restore requires a PRO or MAX paid plan.") }
            return
        }
        viewModelScope.launch(Dispatchers.IO) {
            val preview = backupManager.inspectAndDecryptBackup(archiveBytes, password)
            _uiState.update {
                it.copy(
                    restorePreview = preview,
                    backupStatusMessage = preview.errorMessage ?: "Backup decrypted & verified — ready to preview/restore."
                )
            }
        }
    }

    fun previewBackupHistoryItem(fileName: String, password: String) {
        val bytes = backupManager.getBackupArchiveBytes(fileName)
        if (bytes == null) {
            _uiState.update { it.copy(snackbarMessage = "Backup file not found on disk.") }
            return
        }
        previewEncryptedBackup(bytes, password)
    }

    fun executeRestoreFromPreview(selectedSections: Set<BackupSection>) {
        val ent = _uiState.value.currentEntitlements()
        if (!ent.buildStudioBackupRestoreAllowed) {
            _uiState.update { it.copy(snackbarMessage = "Restore requires a PRO or MAX paid plan.") }
            return
        }
        val preview = _uiState.value.restorePreview
        val payload = preview?.payload
        if (preview == null || !preview.isValid || payload == null) {
            _uiState.update { it.copy(snackbarMessage = "Decrypt a valid backup archive first.") }
            return
        }

        viewModelScope.launch(Dispatchers.IO) {
            _uiState.update { it.copy(isBackupBusy = true, backupStatusMessage = "Creating pre-restore safety snapshot...") }
            val current = _uiState.value
            val prevSettings = current.settings
            val prevInstructions = current.customInstructions
            val prevGf = current.girlfriendMode
            val prevMemories = memoryStore.all()
            val prevTranscripts = current.transcripts
            val prevAiConfig = current.buildStudioAiConfig
            val prevProjectsSnapshot = projectRepository.snapshotAllProjectsForRollback()

            try {
                if (BackupSection.SETTINGS_CUSTOMIZATION in selectedSections && payload.safeSettings != null) {
                    val s = payload.safeSettings
                    val mergedSettings = prevSettings.copy(
                        modelId = s.modelId,
                        voiceName = s.voiceName,
                        languageCode = s.languageCode,
                        systemInstruction = s.systemInstruction,
                        bargeInEnabled = s.bargeInEnabled,
                        loudspeakerEnabled = s.loudspeakerEnabled,
                        vadSilenceMs = s.vadSilenceMs,
                        highSpeechSensitivity = s.highSpeechSensitivity,
                        micGainBoostEnabled = s.micGainBoostEnabled,
                        memoryPaused = s.memoryPaused,
                        voicePersonality = s.voicePersonality,
                        orbStyleId = s.orbStyleId,
                        girlfriendVoiceName = s.girlfriendVoiceName,
                        buildStudioThemeMode = com.venomai.free.data.model.BuildStudioThemeMode.fromId(s.buildStudioThemeId)
                    )
                    storage.saveSettings(mergedSettings)
                    storage.saveCustomInstructions(s.customInstructions)
                    storage.saveGirlfriendMode(s.girlfriendMode)
                }
                if (BackupSection.MEMORIES in selectedSections) {
                    memoryStore.clearAll()
                    payload.memories.forEach { m -> memoryStore.add(m.text, m.category, m.isManual) }
                }
                if (BackupSection.TRANSCRIPTS in selectedSections) {
                    storage.saveTranscripts(payload.transcripts)
                }
                if (BackupSection.AI_PROVIDERS in selectedSections && payload.aiProvidersConfig != null) {
                    storage.saveBuildStudioAiConfig(payload.aiProvidersConfig)
                }
                if (BackupSection.WEBSITE_PROJECTS in selectedSections) {
                    projectRepository.restoreProjectsBundle(
                        payload.websiteProjects.map { it.project to it.files },
                        replaceMatchingType = BuildProjectType.WEBSITE
                    )
                }
                if (BackupSection.ANDROID_PROJECTS in selectedSections) {
                    projectRepository.restoreProjectsBundle(
                        payload.androidProjects.map { it.project to it.files },
                        replaceMatchingType = BuildProjectType.ANDROID_APP
                    )
                }

                _uiState.update {
                    it.copy(
                        isBackupBusy = false,
                        settings = storage.loadSettings(),
                        customInstructions = storage.loadCustomInstructions(),
                        girlfriendMode = storage.loadGirlfriendMode(),
                        memories = memoryStore.all(),
                        transcripts = storage.loadTranscripts(),
                        buildStudioAiConfig = storage.loadBuildStudioAiConfig(),
                        buildStudioProjects = projectRepository.listProjects(),
                        buildStudioStorageUsage = projectRepository.calculateStorageUsage(),
                        restorePreview = null,
                        backupStatusMessage = "Restored ${selectedSections.size} section(s) cleanly.",
                        snackbarMessage = "Backup restored cleanly."
                    )
                }
            } catch (e: Exception) {
                // Automatic rollback on restore failure
                storage.saveSettings(prevSettings)
                storage.saveCustomInstructions(prevInstructions)
                storage.saveGirlfriendMode(prevGf)
                memoryStore.clearAll()
                prevMemories.forEach { m -> memoryStore.add(m.text, m.category, m.isManual) }
                storage.saveTranscripts(prevTranscripts)
                storage.saveBuildStudioAiConfig(prevAiConfig)
                projectRepository.restoreProjectsBundle(prevProjectsSnapshot, replaceMatchingType = null)

                val msg = "Restore failed (${e.localizedMessage}) — rolled back automatically."
                addLog("BACKUP", msg, isError = true)
                _uiState.update {
                    it.copy(
                        isBackupBusy = false,
                        backupStatusMessage = msg,
                        snackbarMessage = msg
                    )
                }
            }
        }
    }

    fun deleteBackupHistoryEntry(id: String) {
        backupManager.deleteBackupHistoryEntry(id)
        _uiState.update {
            it.copy(
                backupHistory = backupManager.listBackupHistory(),
                snackbarMessage = "Backup entry deleted."
            )
        }
    }

    fun getBackupBytesForExport(fileName: String): ByteArray? =
        backupManager.getBackupArchiveBytes(fileName)

    // ==================== FAVORITE CONTACTS MODULE ====================

    private fun buildCombinedAiContext(state: VenomUiState, extra: String = ""): String {
        val base = AdminSystemAdvisor.buildDiagnostics(state)
        val favSummary = favoriteContactsRepo.buildAiContextSummary()
        return listOf(base, extra, favSummary)
            .filter { it.isNotBlank() }
            .joinToString("\n\n")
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
}
