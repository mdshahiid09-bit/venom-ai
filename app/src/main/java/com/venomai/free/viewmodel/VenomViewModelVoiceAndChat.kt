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

// Cohesive domain extension for Gemini Live Voice, Audio, Camera, Screen Vision,
// Wake-Word/Vosk, Voice Guardian, Text Chat, Tool Execution Bridge & Agentic Mode.
// Extracted from VenomViewModel.kt with zero behavior change.

internal fun VenomViewModel.toggleCrossSessionRecallEnabledImpl(enabled: Boolean) {
    updateSettings(if (enabled) "Cross-Session Recall enabled." else "Cross-Session Recall disabled.") {
        it.copy(crossSessionRecallEnabled = enabled)
    }
    refreshLiveSessionAfterMemoryChange("Cross-Session Recall toggled")
}


internal fun VenomViewModel.toggleMuteImpl() {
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


internal fun VenomViewModel.toggleLiveSessionImpl() {
    val state = _uiState.value
    val isActive = state.connectionState == LiveConnectionState.CONNECTING ||
        state.connectionState == LiveConnectionState.RECONNECTING ||
        state.connectionState == LiveConnectionState.LISTENING ||
        state.connectionState == LiveConnectionState.INTERRUPTED ||
        state.connectionState == LiveConnectionState.THINKING ||
        state.connectionState == LiveConnectionState.SPEAKING
    if (isActive) stopLiveSession() else startLiveSession()
}


internal fun VenomViewModel.startLiveSessionImpl() {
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
        fallbackDefaultModelId = VenomViewModel.COMPAT_LIVE_FALLBACK_MODEL,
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


internal fun VenomViewModel.stopLiveSessionImpl() {
    val finishedMessages = _uiState.value.transcripts
    if (finishedMessages.size >= 2) {
        triggerSessionInsightExtraction(_activeChatSessionId.value, finishedMessages, immediate = true)
        recordCompletedSessionAndCheckReviewPrompt()
    }
    finalizePersistentSession(_activeChatSessionId.value, com.venomai.free.data.memory.SessionMode.LIVE_VOICE)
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


internal fun VenomViewModel.isTypedChatLockedByOwnerVoiceImpl(): Boolean {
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


internal fun VenomViewModel.sendLiveTextImpl(text: String, attachments: List<com.venomai.free.data.chat.ChatAttachment>) {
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


internal fun VenomViewModel.sendStandaloneChatText(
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
                if (current.girlfriendMode.enabled) {
                    textChatVocalReactionTracker.recordFromAssistantText(formatted)
                }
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


private val textChatVocalReactionTracker = com.venomai.free.brain.VocalReactionTracker()

internal fun VenomViewModel.buildTextChatSystemPrompt(historySnapshot: List<String>): String {
    val current = _uiState.value

    val allMemories = memoryStore.all()
    val digest = buildCrossSessionDigestIfEnabled()
    val basePrompt = aiBrain.assembleSystemPrompt(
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
    val prompt = if (current.girlfriendMode.enabled && current.girlfriendMode.naturalReactionsEnabled) {
        val antiRepeat = textChatVocalReactionTracker.buildAvoidRepeatDirective()
        val gfTextAnchor = "\n\n[GF TEXT PARITY]: Follow the shared Girlfriend Mode personality core — warm, mature, emotionally intelligent, respectful of boundaries, ~70/30 natural Hinglish. No fake audio stage directions (*sighs*, *giggles*) and no forced 'hmm'/'aww' prefixes on ordinary or technical replies."
        basePrompt + gfTextAnchor + (if (!antiRepeat.isNullOrBlank()) "\n$antiRepeat" else "")
    } else {
        basePrompt
    }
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


internal data class InFlightAgentStep(
    val stepId: String,
    val actionId: String,
    val startedAtMs: Long
)


internal class AgentTurnCardTracker {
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


internal fun VenomViewModel.upsertAgentCardMessage(tracker: AgentTurnCardTracker, cardState: AgentProgressCardState) {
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


internal fun VenomViewModel.finalizeAgentCardMessage(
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
            recordPersistentSessionTurn(
                sessionId = activeSid,
                mode = if (isLiveSessionActive(_uiState.value.connectionState)) {
                    com.venomai.free.data.memory.SessionMode.LIVE_VOICE
                } else {
                    com.venomai.free.data.memory.SessionMode.CHAT
                },
                role = "VENOM",
                rawText = cleanedText
            )
            turnsSinceLastInsightExtraction++
            if (turnsSinceLastInsightExtraction >= 3) {
                turnsSinceLastInsightExtraction = 0
                triggerSessionInsightExtraction(activeSid, savedList, immediate = false)
            }
        }
    }
}


internal suspend fun VenomViewModel.executeUnifiedToolBatch(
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
        isAdmin = hasAdminUnlimitedAccess()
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
        val lastUserBubble = state.transcripts.lastOrNull { it.role == TranscriptRole.USER }?.text.orEmpty()
        val effectiveUtterance = if (
            com.venomai.free.automation.TimedActionSchedulerEngine.parseUtteranceDelayMs(latestUserMoodText) > 0L
        ) {
            latestUserMoodText
        } else {
            lastUserBubble.ifBlank { latestUserMoodText }
        }
        val runs = aiBrain.toolOrchestrator.executeBatch(
            calls = standardAndAppCalls,
            maxToolsOverride = ent.maxToolsPerTurn,
            blockedTools = effectiveBlockedTools,
            planLabel = ent.effectivePlan.name,
            lockMessageOverride = ent.freeLockMessage,
            currentUserUtterance = effectiveUtterance,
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
                com.venomai.free.jarvishud.JarvisHudRepository.recordMissionStepStarted(stepKey, call.name)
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
                if (call.name == com.venomai.free.data.tools.ExactLocationResolver.TOOL_NAME) {
                    toolsExecutor.consumeLastExactLocationCard()?.let { card ->
                        val locMsg = TranscriptMessage(
                            id = UUID.randomUUID().toString(),
                            role = TranscriptRole.VENOM,
                            text = "",
                            timestampMs = System.currentTimeMillis(),
                            isFinal = true,
                            toolName = call.name,
                            locationCard = card
                        )
                        _uiState.update { st -> st.copy(transcripts = (st.transcripts + locMsg).takeLast(40)) }
                        com.venomai.free.jarvishud.JarvisHudOverlayController.showFromLocation(appContext, card)
                    }
                } else {
                    if (call.name.equals("deep_phone_scan", ignoreCase = true)) {
                        com.venomai.free.jarvishud.JarvisHudOverlayController.showDeepScanStarted(
                            context = appContext,
                            isAppInForeground = true
                        )
                        viewModelScope.launch {
                            com.venomai.free.guardian.DeepPhoneScannerEngine.stageEvents.collect { ev ->
                                com.venomai.free.jarvishud.JarvisHudOverlayController.updateDeepScanProgress(
                                    context = appContext,
                                    event = ev,
                                    isAppInForeground = true
                                )
                                val muted = com.venomai.free.guardian.DeepPhoneScannerEngine.progressFlow.value.narrationMuted
                                if (!muted && liveClient.isConnected()) {
                                    liveClient.sendGuaranteedSpokenDirective(
                                        com.venomai.free.guardian.DeepScanNarrationCoalescer.buildDynamicNarrationPrompt(ev)
                                    )
                                }
                                if (ev.stage == com.venomai.free.guardian.DeepScanStage.COMPLETED) {
                                    throw kotlinx.coroutines.CancellationException("deep_scan_completed")
                                }
                            }
                        }
                    } else {
                        com.venomai.free.jarvishud.JarvisHudOverlayController.showFromToolResult(
                            context = appContext,
                            toolName = call.name,
                            args = call.args.mapValues { (_, v) ->
                                (v as? kotlinx.serialization.json.JsonPrimitive)?.content ?: v.toString()
                            },
                            responseText = res.responseText,
                            chatNotice = res.chatNotice,
                            isError = res.isError,
                            isAppInForeground = true
                        )
                    }
                }
                com.venomai.free.jarvishud.JarvisHudRepository.recordMissionStepFinished(stepKey, res.isError)
                addLog("TOOL", "${call.name} -> ${res.chatNotice}", isError = res.isError)
            },
            customAppToolExecutor = { call ->
                if (call.name == com.venomai.free.data.tools.DynamicToolGateway.TOOL_NAME) {
                    com.venomai.free.data.tools.DynamicToolGateway.execute(
                        args = call.args,
                        policyGate = { policyKey ->
                            val st = _uiState.value
                            com.venomai.free.data.tools.ToolPolicyManager.gateToolOrNull(
                                toolName = policyKey,
                                effectiveTier = st.currentEntitlements().effectivePlan,
                                snapshot = st.rtdbState.snapshot,
                                isOwnerBypass = st.licenseState.isOwnerMasterBypass()
                            )
                        },
                        toolRunner = { canonicalName, parsedArgs ->
                            if (!entitlementManager.canUseTool(canonicalName)) {
                                ToolExecutionResult(
                                    responseText = ent.freeLockMessage.ifBlank {
                                        "$canonicalName requires an active PRO/MAX plan or a live-verified API key in Settings -> AI Configuration."
                                    },
                                    chatNotice = "Plan or verified key required",
                                    isError = true
                                )
                            } else {
                                val targetCall = LiveFunctionCall(id = "${call.id}_dyn", name = canonicalName, args = parsedArgs)
                                when {
                                    canonicalName == "set_ui_design_tool" -> executeSetUiDesignTool(targetCall)
                                    canonicalName == "auto_update_app" || canonicalName == "proactive_screen_companion" ||
                                        canonicalName == "set_mood" || canonicalName == "get_mood" ||
                                        canonicalName == "telegram_automation_gateway" || canonicalName == "youtube_automation_gateway" ||
                                        canonicalName == "run_website" || canonicalName.startsWith("venom_keyboard_") ||
                                        com.venomai.free.brain.tools.AppToolRegistry.isApprovedAppTool(canonicalName) ->
                                        executeApprovedAppTool(targetCall, isLiveSession)
                                    com.venomai.free.overlay.data.OverlayAiToolHandler.handles(canonicalName) -> {
                                        val isPaid = hasAdminUnlimitedAccess() || _uiState.value.currentEntitlements().let {
                                            it.isAdminUnlimited || it.effectivePlan != PlanTier.FREE
                                        }
                                        com.venomai.free.overlay.data.OverlayAiToolHandler.execute(
                                            context = appContext,
                                            toolName = canonicalName,
                                            args = parsedArgs,
                                            isPaidPlan = isPaid,
                                            onOpenUpgrade = { navigateTo(AppScreen.BuyPlanSection) }
                                        )
                                    }
                                    phaseToolRegistry.handles(canonicalName) -> phaseToolRegistry.execute(
                                        toolName = canonicalName,
                                        args = parsedArgs,
                                        latestCameraJpegProvider = { if (_uiState.value.isLiveCameraEnabled) latestCameraFrameJpeg else null },
                                        liveFrameSender = { bytes -> liveClient.sendVideoFrame(bytes, bypassCameraGate = true) }
                                    )
                                    else -> toolsExecutor.execute(canonicalName, parsedArgs)
                                }
                            }
                        }
                    )
                } else if (!entitlementManager.canUseTool(call.name)) {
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
                        val isPaid = hasAdminUnlimitedAccess() || _uiState.value.currentEntitlements().let {
                            it.isAdminUnlimited || it.effectivePlan != PlanTier.FREE
                        }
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


internal suspend fun VenomViewModel.executeApprovedAppTool(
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
        "run_website" -> {
            val action = call.args["action"]?.jsonPrimitive?.contentOrNull?.trim()?.lowercase().orEmpty().ifBlank { "status" }
            val bridgeState = com.venomai.free.terminal.VenomBridgeService.state.value
            when (action) {
                "status" -> ToolExecutionResult(
                    responseText = "Local website preview server status: running=${bridgeState.serviceRunning}, mode=${bridgeState.mode}, port=${bridgeState.activePort}.",
                    chatNotice = if (bridgeState.serviceRunning) "Server running" else "Server idle"
                )
                "start", "refresh", "open_chrome" -> {
                    if (!bridgeState.serviceRunning) {
                        ToolExecutionResult(
                            responseText = "Built-In Linux Engine is not running right now. Start it from Tasks -> Console before launching the local website preview.",
                            chatNotice = "Engine stopped",
                            isError = true
                        )
                    } else {
                        val url = "http://127.0.0.1:${bridgeState.activePort}"
                        if (action == "open_chrome") {
                            runCatching {
                                val intent = android.content.Intent(
                                    android.content.Intent.ACTION_VIEW,
                                    android.net.Uri.parse(url)
                                ).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
                                appContext.startActivity(intent)
                            }
                        }
                        ToolExecutionResult(
                            responseText = "Local preview endpoint ready at $url (action=$action, engine running).",
                            chatNotice = "Preview ready"
                        )
                    }
                }
                "stop" -> {
                    if (bridgeState.serviceRunning) {
                        com.venomai.free.terminal.VenomBridgeService.stop(appContext)
                        ToolExecutionResult("Stopped the local preview engine.", "Server stopped")
                    } else {
                        ToolExecutionResult("Local preview engine is already stopped.", "Already stopped")
                    }
                }
                else -> ToolExecutionResult("Unsupported run_website action '$action'.", "Invalid action", isError = true)
            }
        }
        else -> ToolExecutionResult(
            responseText = "Unknown app tool: ${call.name}",
            chatNotice = "unknown tool",
            isError = true
        )
    }
}


internal fun VenomViewModel.toggleLiveCameraImpl() {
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


internal fun VenomViewModel.closeLiveCameraImpl(silent: Boolean) {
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


internal fun VenomViewModel.flipLiveCameraLensImpl() {
    _uiState.update { it.copy(useFrontCamera = !it.useFrontCamera) }
}


internal fun VenomViewModel.onCameraFrameCapturedImpl(jpegBytes: ByteArray) {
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


internal fun VenomViewModel.captureCameraFrameAndAskImpl() {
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

internal fun VenomViewModel.executeChangeOrbTool(call: LiveFunctionCall): ToolExecutionResult {
    val action = call.args["action"]?.jsonPrimitive?.contentOrNull?.trim()?.lowercase().orEmpty()
    val rawStyle = listOf("style", "style_id", "name", "orb", "orb_style", "preset")
        .firstNotNullOfOrNull { key -> call.args[key]?.jsonPrimitive?.contentOrNull?.trim()?.takeIf { it.isNotEmpty() } }
        .orEmpty()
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
    } else if (com.venomai.free.overlay.data.OverlayAiToolHandler.shouldCyclePreset(rawStyle) ||
        com.venomai.free.overlay.data.OverlayAiToolHandler.shouldCyclePreset(action).takeIf { action.isNotEmpty() } == true
    ) {
        val allowedOrbs = OrbStyle.entries.filter { ent.isOrbAllowed(it.id) }.ifEmpty { listOf(OrbStyle.fromId("neon_pulse")) }
        com.venomai.free.overlay.data.OverlayAiToolHandler.pickNextPreset(currentStyle.id, allowedOrbs) { it.id }
            ?: currentStyle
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

internal fun VenomViewModel.executeSwitchLiveModelTool(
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

internal fun VenomViewModel.commitPendingUserTurnIfNeeded() {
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


internal fun VenomViewModel.commitPendingModelTurnIfNeeded() {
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


internal fun VenomViewModel.seedConversationContextFromTranscripts(messages: List<TranscriptMessage>) {
    com.venomai.free.brain.ContextWindowManager.forgetAndStartFresh()
    conversationContext.clear()
    messages.takeLast(VenomViewModel.MAX_CONTEXT_MESSAGES).forEach { m ->
        when (m.role) {
            TranscriptRole.USER -> if (m.text.isNotBlank()) pushConversationContext("User: ${m.text.trim()}")
            TranscriptRole.VENOM -> if (m.text.isNotBlank()) pushConversationContext("Assistant: ${m.text.trim()}")
            else -> Unit
        }
    }
}


internal fun VenomViewModel.resolveSessionMemoryAccountKey(): String {
    val uid = _authState.value.user?.uid
        ?: runCatching { com.google.firebase.auth.FirebaseAuth.getInstance().currentUser?.uid }.getOrNull()
    return com.venomai.free.data.memory.SessionMemoryStore.resolveAccountKey(uid)
}

internal fun VenomViewModel.resolveSessionMemoryTierAndAdmin(): Pair<PlanTier, Boolean> {
    val isAdmin = hasAdminUnlimitedAccess()
    val tier = _uiState.value.currentEntitlements().effectivePlan
    return tier to isAdmin
}

internal fun VenomViewModel.recordPersistentSessionTurn(
    sessionId: String,
    mode: com.venomai.free.data.memory.SessionMode,
    role: String,
    rawText: String
) {
    if (rawText.isBlank()) return
    val accountKey = resolveSessionMemoryAccountKey()
    val store = com.venomai.free.data.memory.SessionMemoryStore.getInstance(appContext)
    val (tier, isAdmin) = resolveSessionMemoryTierAndAdmin()
    val apiKey = _uiState.value.settings.apiKey.trim()
    viewModelScope.launch(Dispatchers.IO) {
        val updated = store.recordTurn(
            sessionId = sessionId,
            accountKey = accountKey,
            mode = mode,
            role = role,
            rawText = rawText
        ) ?: return@launch
        if (store.shouldTriggerRollingSummary(sessionId, accountKey)) {
            val (summary, facts) = com.venomai.free.data.memory.SessionSummaryEngine.summarizeWithFallback(
                turns = updated.turns,
                previousSummary = updated.rollingSummary,
                existingFacts = updated.keyFacts,
                remoteSummarizer = if (apiKey.isNotEmpty()) {
                    { turns ->
                        val msgs = turns.mapIndexed { idx, t ->
                            TranscriptMessage(
                                id = "rs_$idx",
                                role = if (t.role == "USER") TranscriptRole.USER else TranscriptRole.VENOM,
                                text = t.text,
                                timestampMs = t.timestampMs,
                                isFinal = true
                            )
                        }
                        val insight = sessionMemoryExtractor.extractInsights(
                            apiKey = apiKey,
                            messages = msgs,
                            existingMemories = memoryStore.all(),
                            extractMemories = _uiState.value.settings.autoMemoryEnabled && !_uiState.value.settings.memoryPaused,
                            extractSummary = true
                        )
                        insight?.let { it.sessionSummary to it.memories.map { m -> m.fact } }
                    }
                } else null
            )
            store.updateSummaryAndFacts(
                sessionId = sessionId,
                accountKey = accountKey,
                summary = summary,
                keyFacts = facts,
                tier = tier,
                isAdminUnlimited = isAdmin
            )
        }
    }
}

internal fun VenomViewModel.finalizePersistentSession(
    sessionId: String,
    mode: com.venomai.free.data.memory.SessionMode
) {
    val accountKey = resolveSessionMemoryAccountKey()
    val store = com.venomai.free.data.memory.SessionMemoryStore.getInstance(appContext)
    if (!store.claimFinalization(sessionId, accountKey)) return
    val (tier, isAdmin) = resolveSessionMemoryTierAndAdmin()
    val apiKey = _uiState.value.settings.apiKey.trim()
    viewModelScope.launch(Dispatchers.IO) {
        val existing = store.getSession(sessionId, accountKey) ?: return@launch
        if (existing.turns.isEmpty()) return@launch
        val (summary, facts) = com.venomai.free.data.memory.SessionSummaryEngine.summarizeWithFallback(
            turns = existing.turns,
            previousSummary = existing.rollingSummary,
            existingFacts = existing.keyFacts,
            remoteSummarizer = if (apiKey.isNotEmpty() && existing.turns.size >= 2) {
                { turns ->
                    val msgs = turns.mapIndexed { idx, t ->
                        TranscriptMessage(
                            id = "fs_$idx",
                            role = if (t.role == "USER") TranscriptRole.USER else TranscriptRole.VENOM,
                            text = t.text,
                            timestampMs = t.timestampMs,
                            isFinal = true
                        )
                    }
                    val insight = sessionMemoryExtractor.extractInsights(
                        apiKey = apiKey,
                        messages = msgs,
                        existingMemories = memoryStore.all(),
                        extractMemories = _uiState.value.settings.autoMemoryEnabled && !_uiState.value.settings.memoryPaused,
                        extractSummary = true
                    )
                    insight?.let { it.sessionSummary to it.memories.map { m -> m.fact } }
                }
            } else null
        )
        store.updateSummaryAndFacts(
            sessionId = sessionId,
            accountKey = accountKey,
            summary = summary,
            keyFacts = facts,
            endedAtMs = System.currentTimeMillis(),
            tier = tier,
            isAdminUnlimited = isAdmin
        )
    }
}

internal fun VenomViewModel.buildCrossSessionDigestIfEnabled(): String {
    if (!_uiState.value.settings.crossSessionRecallEnabled) return ""
    val accountKey = resolveSessionMemoryAccountKey()
    val store = com.venomai.free.data.memory.SessionMemoryStore.getInstance(appContext)
    val activeSid = _activeChatSessionId.value
    val activeSummary = store.getSession(activeSid, accountKey)?.rollingSummary.orEmpty()
    val compactRecall = store.buildCompactRecallContext(
        accountKey = accountKey,
        activeSessionId = activeSid,
        activeSessionSummary = activeSummary
    )
    if (compactRecall.isNotBlank()) return compactRecall
    return chatSessionStore.buildCrossSessionDigest(
        activeSessionId = activeSid,
        maxSessions = 6,
        maxChars = com.venomai.free.data.memory.SessionMemoryPolicy.RECALL_CONTEXT_MAX_CHARS
    )
}


internal fun VenomViewModel.triggerSessionInsightExtraction(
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


internal suspend fun VenomViewModel.runSessionInsightExtraction(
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
            val activeMemCap = if (hasAdminUnlimitedAccess()) MemoryStore.MAX_MEMORIES_ADMIN else MemoryStore.MAX_MEMORIES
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


internal fun VenomViewModel.appendTranscriptMessage(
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
        if (role == TranscriptRole.USER || role == TranscriptRole.VENOM) {
            recordPersistentSessionTurn(
                sessionId = activeSid,
                mode = if (isLiveSessionActive(_uiState.value.connectionState)) {
                    com.venomai.free.data.memory.SessionMode.LIVE_VOICE
                } else {
                    com.venomai.free.data.memory.SessionMode.CHAT
                },
                role = if (role == TranscriptRole.USER) "USER" else "VENOM",
                rawText = text
            )
        }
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


internal fun VenomViewModel.appendToolChip(id: String, toolName: String, text: String, status: ToolChipStatus) {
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


internal fun VenomViewModel.updateToolChip(chipId: String, text: String, status: ToolChipStatus) {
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


internal fun VenomViewModel.saveChatVisionConfigImpl(config: com.venomai.free.data.chat.ChatVisionConfig) {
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


internal fun VenomViewModel.testChatVisionConnectionImpl(config: com.venomai.free.data.chat.ChatVisionConfig) {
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


internal fun VenomViewModel.previewVoiceImpl(voiceId: String, girlfriendPreview: Boolean) {
    val ent = PlanEntitlementEngine.resolve(
        licenseState = _uiState.value.licenseState,
        freePolicy = _uiState.value.rtdbState.snapshot.freePlanPolicy,
        featureFlags = _uiState.value.rtdbState.snapshot.featureFlags
    )
    if (!girlfriendPreview && !ent.isVoiceAllowed(voiceId)) {
        _uiState.update {
            it.copy(snackbarMessage = "Voice '$voiceId' requires PRO or MAX plan (Current: ${ent.effectivePlan.label}).")
        }
        return
    }
    if (girlfriendPreview && !ent.girlfriendModeAllowed) {
        _uiState.update {
            it.copy(snackbarMessage = "Girlfriend Mode voices require an active PRO or MAX plan.")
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
    stopAudioAndService(resumeWakeWord = false)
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


internal fun VenomViewModel.applyVoiceImpl(voiceId: String, testInLiveSession: Boolean) {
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

    val isLive = isLiveSessionActiveOrConnecting(current.connectionState)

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
        stopAudioAndService(resumeWakeWord = false)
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



internal fun VenomViewModel.handleVoiceIdentityResetRequestImpl(utterance: String) {
    val current = _uiState.value
    if (!isLiveSessionActive(current.connectionState)) return
    addLog("LIVE", "Voice Identity Shield re-anchor triggered by: '$utterance'")
    audioEngine.flushPlayback()
    showSnackbar("Voice Identity Shield: Refreshing voice anchor...")
    reconnectLiveWithCurrentState("Voice Identity Shield re-anchor")
}

internal fun isLiveSessionActiveOrConnecting(state: LiveConnectionState): Boolean =
    state == LiveConnectionState.CONNECTING ||
        state == LiveConnectionState.RECONNECTING ||
        state == LiveConnectionState.LISTENING ||
        state == LiveConnectionState.SPEAKING ||
        state == LiveConnectionState.THINKING ||
        state == LiveConnectionState.INTERRUPTED

internal fun VenomViewModel.startLiveAudioForSetup(currentSettings: VenomSettings) {
    pauseWakeWordForLiveSession()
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
}

internal fun VenomViewModel.reconnectLiveWithCurrentState(reason: String) {
    val current = _uiState.value
    if (!current.settings.hasApiKey || userRequestedStop) return
    if (!isLiveSessionActiveOrConnecting(current.connectionState)) return
    addLog("LIVE", "Reconnecting session safely: $reason")
    stopAudioAndService(resumeWakeWord = false)
    liveClient.disconnect()
    _uiState.update {
        it.copy(
            connectionState = LiveConnectionState.RECONNECTING,
            statusMessage = "Reconnecting..."
        )
    }
    connectLiveWithState()
}


internal fun VenomViewModel.connectLiveWithState(
    settings: VenomSettings = _uiState.value.settings,
    recentContext: List<String> = conversationContext.toList(),
    userProfile: UserPersonalProfile = _uiState.value.userProfile,
    customInstructions: GlobalCustomInstructionsConfig = _uiState.value.customInstructions,
    girlfriendMode: GirlfriendModeConfig = _uiState.value.girlfriendMode
) {
    pauseWakeWordForLiveSession()
    val current = _uiState.value
    val adminLiveOverride = if (com.venomai.free.auth.MasterAdminConfig.isVerifiedMasterAdmin(_authState.value.user)) {
        _adminLabConfig.value.customLiveModelOverride.trim()
    } else {
        ""
    }
    val baseSettings = if (adminLiveOverride.isNotEmpty()) settings.copy(modelId = adminLiveOverride) else settings
    val governedReconnectModel = com.venomai.free.data.remote.AdminPhaseBPolicyEvaluator.resolveGovernedLiveModel(
        requestedModelId = liveFallbackModelOverride ?: baseSettings.modelId,
        fallbackDefaultModelId = VenomViewModel.COMPAT_LIVE_FALLBACK_MODEL,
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


internal data class GirlfriendVoiceCommandOutcome(
    val wireResponse: String,
    val chatNotice: String,
    val isError: Boolean,
    val shouldReconnect: Boolean
)


internal fun VenomViewModel.notifyInstantLiveSettingChange(changeSummary: String) {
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



internal fun VenomViewModel.startNewChatSessionImpl() {
    val currentMessages = _uiState.value.transcripts
    val finishingSessionId = _activeChatSessionId.value
    if (currentMessages.isNotEmpty()) {
        _chatSessions.value = chatSessionStore.saveOrUpdateSession(
            sessionId = finishingSessionId,
            messages = currentMessages
        )
        triggerSessionInsightExtraction(finishingSessionId, currentMessages, immediate = true)
        finalizePersistentSession(finishingSessionId, com.venomai.free.data.memory.SessionMode.CHAT)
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


internal fun VenomViewModel.openChatSessionImpl(sessionId: String) {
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
    target.messages.takeLast(VenomViewModel.MAX_CONTEXT_MESSAGES).forEach { m ->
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


internal fun VenomViewModel.renameChatSessionImpl(sessionId: String, newTitle: String) {
    _chatSessions.value = chatSessionStore.renameSession(sessionId, newTitle)
    showSnackbar("Session renamed.")
}


internal fun VenomViewModel.deleteChatSessionImpl(sessionId: String) {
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


internal fun VenomViewModel.confirmClearChatImpl() {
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


internal fun VenomViewModel.stopAudioAndService(resumeWakeWord: Boolean = true) {
    liveClient.isVideoStreamingAllowed = false
    latestCameraFrameJpeg = null
    if (_uiState.value.isLiveCameraEnabled) {
        _uiState.update { it.copy(isLiveCameraEnabled = false) }
    }
    playbackController.endSession()
    audioEngine.stop()
    if (!resumeWakeWord) {
        pauseWakeWordForLiveSession()
        return
    }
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


internal fun VenomViewModel.nextLiveFallbackModel(currentModelId: String, googleSearchDisabled: Boolean): String? {
    val triedSnapshot = synchronized(triedLiveFallbackModels) { triedLiveFallbackModels.toSet() }
    return VenomViewModel.resolveNextLiveFallbackModel(
        currentModelId = currentModelId,
        googleSearchDisabled = googleSearchDisabled,
        triedFallbackModels = triedSnapshot,
        dynamicLiveModels = com.venomai.free.data.live.GeminiLiveModelCatalog.cachedModels()
    )
}


internal fun VenomViewModel.pushFreeVoiceUsageToCloud(
    secondsUsed: Int,
    gfSecondsUsed: Int = storage.loadDailyGirlfriendSecondsUsed()
) {
    val today = LocalDate.now().toString()
    val deviceHash = storage.getPermanentDeviceQuotaHash()
    val activeEpoch = storage.loadAppliedQuotaEpoch()
    rtdbRepository.pushFreeVoiceUsage(deviceHash, today, secondsUsed, gfSecondsUsed, activeEpoch)
}


internal fun VenomViewModel.bypassMaintenanceForSessionImpl() {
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


internal fun VenomViewModel.registerFaceGuardLiveVoiceBridge() {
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


internal fun VenomViewModel.syncAudioEngineOwnerGate() {
    val state = _uiState.value
    val entitlements = state.currentEntitlements()
    val effectiveConfig = if (entitlements.ownerVoiceIdAllowed) {
        state.ownerVoiceConfig
    } else {
        state.ownerVoiceConfig.copy(ownerLockEnabled = false)
    }
    audioEngine.updateOwnerVoiceGate(effectiveConfig, state.enrolledOwners)
}


internal fun VenomViewModel.updateOwnerVoiceConfigImpl(config: OwnerVoiceConfig) {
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


internal fun VenomViewModel.pauseOwnerVoiceLock15MinImpl() {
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


internal fun VenomViewModel.resumeOwnerVoiceLockImpl() {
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


internal fun VenomViewModel.pauseLiveMicForVoiceEnrollmentImpl() {
    val state = _uiState.value.connectionState
    if (state != LiveConnectionState.IDLE && state != LiveConnectionState.ERROR) {
        stopLiveSession()
    }
    runCatching {
        com.venomai.free.data.wakeword.WakeWordForegroundService.pauseForLive(getApplication())
    }
}



internal fun VenomViewModel.hasRecordAudioPermission(): Boolean =
    androidx.core.content.ContextCompat.checkSelfPermission(
        appContext,
        android.Manifest.permission.RECORD_AUDIO
    ) == android.content.pm.PackageManager.PERMISSION_GRANTED


internal fun VenomViewModel.refreshVoskModelStatusImpl(autoStartIfEnabled: Boolean) {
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


internal fun VenomViewModel.importVoskModelFromFolderImpl(treeUri: android.net.Uri) {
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


internal fun VenomViewModel.importVoskModelFromZipImpl(zipUri: android.net.Uri) {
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



internal fun VenomViewModel.downloadOfflineWakeWordModelImpl(autoEnableAfter: Boolean) {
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


internal fun VenomViewModel.setWakeWordEnabledImpl(enabled: Boolean) {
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


internal fun VenomViewModel.setWakeWordBackgroundEnabledImpl(enabled: Boolean) {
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


internal fun VenomViewModel.startWakeWordTestImpl() {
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


internal fun VenomViewModel.stopWakeWordTestImpl() {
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


internal fun VenomViewModel.dismissWakeOverlayAndSuppress(stopSession: Boolean, reason: String) {
    wakeWordEngine.suppressWakeFor(com.venomai.free.data.wakeword.WakeWordMatcher.POST_CLOSE_SUPPRESS_MS)
    com.venomai.free.data.wakeword.WakeWordForegroundService.suppressRetrigger(appContext)
    com.venomai.free.data.wakeword.VenomOverlayController.dismiss(reason)
    if (stopSession && isLiveSessionActive(_uiState.value.connectionState)) {
        stopLiveSession()
    }
}


internal fun VenomViewModel.showWakePopupOverlay(initialStatus: String) {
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


internal fun VenomViewModel.setupAssistantAndOverlayBridge() {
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
    com.venomai.free.jarvishud.JarvisHudRepository.init(appContext)
    com.venomai.free.jarvishud.JarvisHudOverlayController.setMicPortalCallback { toggleLiveSession() }
    viewModelScope.launch {
        var lastLabel = ""
        uiState.collect { st ->
            val active = isLiveSessionActive(st.connectionState)
            com.venomai.free.data.assistant.VenomAssistantBridge.sessionActiveFlag.set(
                active || com.venomai.free.data.wakeword.VenomOverlayController.isShowing()
            )
            com.venomai.free.jarvishud.JarvisHudOverlayController.setPaidPlan(
                st.licenseState.isOwnerMasterBypass() || st.currentEntitlements().effectivePlan != PlanTier.FREE
            )
            com.venomai.free.jarvishud.JarvisHudOverlayController.updatePhase(
                when (st.connectionState) {
                    LiveConnectionState.SPEAKING -> com.venomai.free.jarvishud.JarvisAssistantPhase.SPEAKING
                    LiveConnectionState.THINKING -> com.venomai.free.jarvishud.JarvisAssistantPhase.THINKING
                    LiveConnectionState.CONNECTING, LiveConnectionState.RECONNECTING -> com.venomai.free.jarvishud.JarvisAssistantPhase.PROCESSING
                    LiveConnectionState.LISTENING, LiveConnectionState.INTERRUPTED -> com.venomai.free.jarvishud.JarvisAssistantPhase.LISTENING
                    LiveConnectionState.ERROR -> com.venomai.free.jarvishud.JarvisAssistantPhase.ERROR
                    else -> com.venomai.free.jarvishud.JarvisAssistantPhase.IDLE
                }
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
                com.venomai.free.jarvishud.JarvisHudOverlayController.updateVoiceLevel(level)
                com.venomai.free.data.assistant.VenomAssistantBridge.notifyLevel(level)
            }
        }
    }
}


internal fun VenomViewModel.pauseWakeWordForLiveSession() {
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


internal fun VenomViewModel.resumeWakeWordIfEligible() {
    val state = _uiState.value
    if (isClearingViewModel) return
    if (!state.settings.wakeWordEnabled) return
    if (isLiveSessionActiveOrConnecting(state.connectionState)) return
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


internal fun VenomViewModel.handleWakeWordDetected(phrase: String, isTestMode: Boolean) {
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


internal fun VenomViewModel.downloadVoiceGuardianModelsImpl() {
    viewModelScope.launch {
        voiceGuardianAssetManager.downloadMissingModels()
    }
}


internal fun VenomViewModel.setVoiceGuardianEnabledImpl(enabled: Boolean) {
    notifyInstantLiveSettingChange("Voice Guardian security shield turned ${if (enabled) "ON" else "OFF"}")
    val effective = enabled && voiceGuardianStore.hasEnrolledVoice()
    voiceGuardianStore.setGuardianEnabled(effective)
    _voiceGuardianUiState.update { it.copy(isEnabled = effective) }
}


internal fun VenomViewModel.setVoiceGuardianStrictnessImpl(level: com.venomai.free.voiceguardian.GuardianStrictness) {
    voiceGuardianStore.setStrictnessLevel(level)
    _voiceGuardianUiState.update { it.copy(strictness = level) }
}


internal fun VenomViewModel.verifyVoiceGuardianModelsImpl() {
    viewModelScope.launch {
        voiceGuardianAssetManager.verifyOnnxSessionsLoad()
    }
}


internal suspend fun VenomViewModel.testVoiceGuardianSampleImpl(pcmBytes: ByteArray): com.venomai.free.voiceguardian.VerificationResult {
    return voiceGuardianEngine.verifyPcm16Bytes(
        pcmBytes = pcmBytes,
        sampleRateHz = 16000,
        minSpeechDurationMs = com.venomai.free.voiceguardian.VoiceGuardianMath.MIN_RUNTIME_IDLE_SPEECH_MS
    )
}


internal suspend fun VenomViewModel.processVoiceGuardianEnrollmentSampleImpl(pcmBytes: ByteArray, expectedNeuralMode: Boolean?): Pair<com.venomai.free.voiceguardian.EnrollmentQualityCheck, Pair<FloatArray?, Boolean>> {
    return voiceGuardianEngine.evaluateEnrollmentPcm16Bytes(
        pcmBytes = pcmBytes,
        expectedNeuralMode = expectedNeuralMode
    )
}


internal fun VenomViewModel.saveVoiceGuardianEnrollmentImpl(samples: List<FloatArray>, usedNeuralOnnx: Boolean) {
    if (!com.venomai.free.voiceguardian.VoiceGuardianMath.validateEnrollmentConsistency(samples)) {
        _uiState.update {
            it.copy(snackbarMessage = "Enrollment samples were inconsistent. Please re-enroll all 5 samples.")
        }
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
    syncAudioEngineOwnerGate()
    audioEngine.resetVadForNextTurn()
    _uiState.update {
        it.copy(snackbarMessage = "Voice Guardian enrolled & active! Go Home and tap Mic to talk.")
    }
    addLog("VOICE_ID", "Saved Voice Guardian voiceprint (samples=${samples.size}, neural=$usedNeuralOnnx)")
}

// --- v1.0.167 Modular Actions ---

internal fun VenomViewModel.speakWithGeminiLive(announcementText: String) {
    val clean = announcementText.trim()
    if (clean.isEmpty()) return
    val state = _uiState.value
    val prompt = "Announce this short alert naturally in your voice in 1 short Hinglish sentence (no extra filler): $clean"
    if (isLiveSessionActive(state.connectionState)) {
        com.venomai.free.data.live.BusySpeechQueue.enqueue(
            prompt = prompt,
            scope = viewModelScope,
            isBusy = {
                val cur = _uiState.value
                cur.outputAmplitude > 0.03f || cur.inputAmplitude > 0.04f
            },
            dispatch = { queuedPrompt ->
                if (isLiveSessionActive(_uiState.value.connectionState)) {
                    liveClient.sendTextMessage(queuedPrompt)
                }
            }
        )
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


internal fun VenomViewModel.testSpeakMessageAlertWithGeminiLiveImpl() {
    speakWithGeminiLive("WhatsApp se test message aaya hai. Venom Live voice alerts bilkul theek kaam kar rahe hain.")
    showSnackbar("Speaking via Gemini Live voice...")
}


internal fun VenomViewModel.syncBackgroundGuardianService() {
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


internal fun VenomViewModel.unlockAppViaBiometricOrVoiceImpl() {
    completeUnlockAndResumePendingScreen()
}


internal suspend fun VenomViewModel.verifyVoiceUnlockWithMicImpl(): Result<String> {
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


internal fun VenomViewModel.toggleBargeInImpl() {
    toggleBargeInEnabled(!_uiState.value.isBargeInEnabled)
}


internal fun VenomViewModel.toggleBargeInEnabledImpl(enabled: Boolean) {
    notifyInstantLiveSettingChange("Barge-In voice interrupt turned ${if (enabled) "ON" else "OFF"}")
    audioEngine.setBargeInEnabled(enabled)
    updateSettings(if (enabled) "Voice Barge-In enabled." else "Voice Barge-In disabled (no accidental voice interrupts).") {
        it.copy(bargeInEnabled = enabled)
    }
    _uiState.update { it.copy(isBargeInEnabled = enabled) }
}


internal fun VenomViewModel.selectBargeInSensitivityImpl(sensitivity: BargeInSensitivity) {
    audioEngine.setBargeInSensitivity(sensitivity)
    updateSettings("Barge-In sensitivity: ${sensitivity.label}") {
        it.copy(bargeInSensitivity = sensitivity)
    }
}


internal fun VenomViewModel.executeProactiveScreenCompanionTool(call: LiveFunctionCall, isLiveSession: Boolean): ToolExecutionResult {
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


internal fun VenomViewModel.syncScreenVisionGlowOverlay(shouldShow: Boolean) {
    val glowSyncEnabled = _uiState.value.settings.screenVisionNeonGlowSync
    val targetVisible = shouldShow && glowSyncEnabled
    val currentlyShowing = com.venomai.free.overlay.edge.EdgeVisionOverlayController.isShowing()
    if (com.venomai.free.overlay.edge.EdgeGlowStateGuard.shouldCallShow(targetVisible, currentlyShowing)) {
        val ok = com.venomai.free.overlay.edge.EdgeVisionOverlayController.showPersistentForScreenVision(appContext)
        if (!ok) {
            val err = com.venomai.free.overlay.edge.EdgeVisionOverlayController.lastError ?: "Overlay permission missing"
            addLog("EDGE_GLOW", "4-side neon glow could not start: $err", isError = true)
        }
    } else if (com.venomai.free.overlay.edge.EdgeGlowStateGuard.shouldCallHide(targetVisible, currentlyShowing)) {
        com.venomai.free.overlay.edge.EdgeVisionOverlayController.hide()
    }
}


internal fun VenomViewModel.toggleLiveScreenVisionImpl() {
    val turningOn = companionPrivacyStopped || !_uiState.value.isScreenVisionActive
    if (turningOn) {
        companionPrivacyStopped = false
        companionSleeping = false
        com.venomai.free.automation.ScreenVisionPrivacyGuard.userManualOffLock = false
        com.venomai.free.automation.ScreenVisionPrivacyGuard.userScreenVisionEnabled = true
        com.venomai.free.automation.ScreenVisionPrivacyGuard.pausedSensitiveApp = null
        com.venomai.free.automation.ThermalCoolingEngine.screenVisionThermalPaused = false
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


internal fun VenomViewModel.startContinuousLiveScreenVision(respectAutoStartSetting: Boolean = true) {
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
            } else if (
                com.venomai.free.brain.tools.AppToolRegistry.isApprovedAppTool(stepToolName) ||
                stepToolName in setOf(
                    "run_website", "auto_update_app", "proactive_screen_companion",
                    "set_mood", "get_mood", "telegram_automation_gateway", "youtube_automation_gateway",
                    "venom_keyboard_status", "venom_keyboard_read_current_input", "venom_keyboard_live_type",
                    "venom_keyboard_translate_type", "venom_keyboard_ai_edit", "venom_keyboard_undo"
                )
            ) {
                executeApprovedAppTool(
                    LiveFunctionCall(id = "chain_${System.currentTimeMillis()}", name = stepToolName, args = stepArgs),
                    isLiveSession = liveClient.isConnected()
                )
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
        var lastScreenUiMapInjectedAtMs = 0L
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
                liveClient.isVideoStreamingAllowed = false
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
            liveClient.isVideoStreamingAllowed = shouldShowGlowNow
            if (!shouldShowGlowNow) {
                com.venomai.free.overlay.edge.EdgeVisionOverlayController.hide()
            }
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
                val thermalSvCfg = com.venomai.free.automation.ThermalVisionCadencePolicy.screenVisionConfig(
                    tempCelsius = com.venomai.free.automation.ThermalCoolingEngine.snapshot.value.tempCelsius,
                    thermalPausedFlag = com.venomai.free.automation.ThermalCoolingEngine.screenVisionThermalPaused,
                    unchangedStreak = unchangedFrameStreak,
                    privacyStopped = companionPrivacyStopped
                )
                val jpeg = if (!thermalSvCfg.shouldPause) {
                    runCatching {
                        com.venomai.free.data.tools.VenomAccessibilityService.captureScreenJpegFast(
                            maxDim = thermalSvCfg.maxDim,
                            quality = thermalSvCfg.jpegQuality
                        )
                    }.getOrNull()
                } else null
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
                        val uiNowMs = System.currentTimeMillis()
                        if (com.venomai.free.automation.ThermalVisionCadencePolicy.shouldInjectUiSummary(appChanged, uiNowMs, lastScreenUiMapInjectedAtMs)) {
                            lastScreenUiMapInjectedAtMs = uiNowMs
                            val fullUiMap = runCatching {
                                com.venomai.free.data.tools.VenomAccessibilityService.captureScreenSummary(maxElements = 45)
                            }.getOrDefault("")
                            if (fullUiMap.isNotBlank() && !companionPrivacyStopped && sensitiveAppLabel == null) {
                                liveClient.injectSilentContext(
                                    "[LIVE SCREEN FULL TEXT & UI MAP — SCREEN VISION ON]:\n${fullUiMap.take(1800)}"
                                )
                            }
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

            val nextDelayMs = com.venomai.free.automation.ThermalVisionCadencePolicy.screenVisionConfig(
                tempCelsius = com.venomai.free.automation.ThermalCoolingEngine.snapshot.value.tempCelsius,
                thermalPausedFlag = com.venomai.free.automation.ThermalCoolingEngine.screenVisionThermalPaused,
                unchangedStreak = unchangedFrameStreak,
                privacyStopped = companionPrivacyStopped
            ).nextDelayMs
            kotlinx.coroutines.delay(nextDelayMs)
        }
    }
}


internal fun VenomViewModel.getEffectiveFreeDailyVoiceLimitSecondsImpl(): Int {
    val baseSec = _uiState.value.rtdbState.snapshot.freePlanPolicy.dailyVoiceMinutes.coerceIn(1, 1440) * 60
    val bonusSec = _uiState.value.dailyStreakBonusMinutes.coerceAtLeast(0) * 60
    return baseSec + bonusSec
}


internal fun VenomViewModel.getLiveFaqItemsImpl(): List<com.venomai.free.data.remote.RemoteFaqItem> =
    _uiState.value.rtdbState.snapshot.onboardingFaq.faqItems


internal fun VenomViewModel.getLiveConsentDisclosureTextImpl(): String =
    _uiState.value.rtdbState.snapshot.onboardingFaq.consentDisclosureText

internal fun VenomViewModel.handleLiveInteractionStatusImpl(sessionId: Long, status: String) {
    if (sessionId != liveClient.currentSessionId()) return
    val inProgress = com.venomai.free.data.live.LiveModelCapabilities.isInteractionInProgress(status)
    addLog("LIVE_STATUS", "interactionStatus=$status (inProgress=$inProgress)")
    if (inProgress) {
        _uiState.update { state ->
            if (state.connectionState == LiveConnectionState.LISTENING ||
                state.connectionState == LiveConnectionState.THINKING
            ) {
                state.copy(
                    connectionState = LiveConnectionState.THINKING,
                    statusMessage = "Working..."
                )
            } else {
                state
            }
        }
    } else if (com.venomai.free.data.live.LiveModelCapabilities.isInteractionDone(status)) {
        _uiState.update { state ->
            if (state.connectionState == LiveConnectionState.THINKING && state.statusMessage == "Working...") {
                state.copy(
                    connectionState = LiveConnectionState.LISTENING,
                    statusMessage = if (state.isMuted) "Muted" else "Listening"
                )
            } else {
                state
            }
        }
    }
}

internal fun VenomViewModel.sendLiveContextUpdateIfSupportedImpl(
    systemInstructionText: String? = null,
    includeTools: Boolean = false
): Boolean {
    val activeModel = _uiState.value.activeLiveModelId ?: _uiState.value.settings.modelId
    val requestedLevel = com.venomai.free.data.live.LiveThinkingLevel.fromWireOrNull(
        _uiState.value.settings.liveThinkingLevelId
    )
    val nonBlocking = com.venomai.free.data.live.LiveModelCapabilities.requiresNonBlockingTools(
        modelId = activeModel,
        requestedLevel = requestedLevel
    )
    return liveClient.sendContextUpdate(
        systemInstructionText = systemInstructionText,
        includeTools = includeTools,
        nonBlockingTools = nonBlocking
    )
}



