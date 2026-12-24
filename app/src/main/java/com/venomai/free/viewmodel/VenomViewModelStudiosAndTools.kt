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

// Cohesive domain extension for Personal Info, Smart Auto-Memory, Cross-Session Recall,
// Language/Persona/Custom Instructions, Secret Companion, Thermal Guard, Backup/Restore,
// OTA Updates, Mood, Telegram, YouTube, Macros, AppLock & Caller ID coordinators.
// Extracted from VenomViewModel.kt with zero behavior change.

internal fun VenomViewModel.reloadMemoriesImpl() {
    _uiState.update { it.copy(memories = memoryStore.all()) }
}


internal fun VenomViewModel.addManualMemoryImpl(text: String, category: String): MemoryAddOutcome {
    val cleaned = text.trim()
    if (cleaned.isEmpty()) {
        _uiState.update { it.copy(snackbarMessage = "Memory content cannot be empty.") }
        return MemoryAddOutcome(entry = null)
    }
    val activeMemCap = if (hasAdminUnlimitedAccess()) MemoryStore.MAX_MEMORIES_ADMIN else MemoryStore.MAX_MEMORIES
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


internal fun VenomViewModel.editMemoryImpl(id: String, newText: String, newCategory: String) {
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
        com.venomai.free.brain.ContextWindowManager.forgetAndStartFresh()
        reloadMemories()
        addLog("MEMORY", "Updated memory [$newCategory]")
        _uiState.update { it.copy(snackbarMessage = "Memory updated.") }
        refreshLiveSessionAfterMemoryChange("Memory edited")
    }
}


internal fun VenomViewModel.toggleMemoryPausedImpl(paused: Boolean) {
    updateSettings(if (paused) "Memory paused." else "Memory resumed.") {
        it.copy(memoryPaused = paused)
    }
}


internal fun VenomViewModel.toggleAutoMemoryEnabledImpl(enabled: Boolean) {
    updateSettings(if (enabled) "Smart Auto-Memory enabled." else "Smart Auto-Memory disabled.") {
        it.copy(autoMemoryEnabled = enabled)
    }
    refreshLiveSessionAfterMemoryChange("Smart Auto-Memory toggled")
}


internal fun VenomViewModel.deleteMemoryImpl(id: String) {
    if (memoryStore.removeById(id)) {
        reloadMemories()
        addLog("MEMORY", "Deleted a saved memory")
        _uiState.update { it.copy(snackbarMessage = "Memory deleted.") }
        refreshLiveSessionAfterMemoryChange("Memory deleted")
    }
}


internal fun VenomViewModel.refreshLiveSessionAfterMemoryChange(reason: String) {
    val current = _uiState.value
    if (current.settings.hasApiKey && isLiveSessionActive(current.connectionState)) {
        reconnectLiveWithCurrentState(reason)
    }
}


internal fun VenomViewModel.isLikelyImageFollowUpQuery(text: String, ageMs: Long): Boolean {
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


internal fun VenomViewModel.isKeyboardPaidUnlocked(): Boolean {
    val st = _uiState.value
    return st.licenseState.isOwnerMasterBypass() ||
        com.venomai.free.telegram.TelegramAutomationEngine.isPaidUnlocked(st.currentEntitlements())
}

/**
 * Wires real Gemini Live voice playback (ZERO local Android TextToSpeech), 3-layer mic/audio
 * release & restore, and real plan entitlement into WhatsAppVoiceNoteController.
 */
internal fun VenomViewModel.bindWhatsAppVoiceNoteHooks() {
    val ctrl = com.venomai.free.wavoice.WhatsAppVoiceNoteController
    ctrl.activeEntitlementChecker = {
        val st = _uiState.value
        val isLiveMasterAdmin = com.venomai.free.auth.MasterAdminConfig.isVerifiedMasterAdmin(_authState.value.user) &&
            _adminPlanPreviewMode.value == com.venomai.free.auth.AdminPlanPreviewMode.ADMIN
        isLiveMasterAdmin ||
            st.licenseState.isOwnerMasterBypass() ||
            st.licenseState.isAdminLicense() ||
            st.licenseState.hasActivePaidOrEvalAccess() ||
            st.rtdbState.snapshot.freePlanPolicy.allowPremiumFeaturesOnFree ||
            entitlementManager.entitlement.value.isPaidSubscription
    }
    ctrl.activeAudioReleaseHook = {
        audioEngine.pauseAndReleaseForExternalMic()
    }
    ctrl.activeAudioRestoreHook = { snap ->
        (snap as? LiveAudioEngine.ExternalMicAudioSnapshot)?.let {
            audioEngine.resumeAfterExternalMic(it)
        }
    }
    ctrl.activePrepareSpeechHook = { script, maxSec ->
        val st = _uiState.value
        com.venomai.free.wavoice.WhatsAppGeminiVoicePlayer.prepareSpeech(
            script = script,
            maxDurationSeconds = maxSec,
            settings = st.settings,
            userProfile = st.userProfile,
            customInstructions = st.customInstructions,
            girlfriendMode = st.girlfriendMode,
            licenseState = st.licenseState,
            freePlanPolicy = st.rtdbState.snapshot.freePlanPolicy,
            featureFlags = st.rtdbState.snapshot.featureFlags,
            isCancelled = { ctrl.isCancelRequested() }
        )
    }
    ctrl.activeSpeakHook = { script ->
        val st = _uiState.value
        val cfg = com.venomai.free.wavoice.WhatsAppVoiceNoteStore(appContext).loadConfig()
        com.venomai.free.wavoice.WhatsAppGeminiVoicePlayer.playPreparedOrSynthesize(
            script = script,
            maxDurationSeconds = cfg.maxDurationSeconds,
            settings = st.settings,
            userProfile = st.userProfile,
            customInstructions = st.customInstructions,
            girlfriendMode = st.girlfriendMode,
            licenseState = st.licenseState,
            freePlanPolicy = st.rtdbState.snapshot.freePlanPolicy,
            featureFlags = st.rtdbState.snapshot.featureFlags,
            isCancelled = { ctrl.isCancelRequested() }
        )
    }
    ctrl.activeClearPreparedSpeechHook = {
        com.venomai.free.wavoice.WhatsAppGeminiVoicePlayer.clearPrepared()
    }
}


internal suspend fun VenomViewModel.executeVenomKeyboardTranslateTypeTool(call: LiveFunctionCall): ToolExecutionResult {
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


internal suspend fun VenomViewModel.executeVenomKeyboardAiEditTool(call: LiveFunctionCall): ToolExecutionResult {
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


internal fun VenomViewModel.executeVenomKeyboardUndoTool(): ToolExecutionResult {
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

internal suspend fun VenomViewModel.executeManageAppUpdateTool(call: LiveFunctionCall): ToolExecutionResult {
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


internal fun VenomViewModel.startBackgroundApkDownload(release: com.venomai.free.data.model.GitHubReleaseInfo, currentVersion: String) {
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
            val isNewer = GitHubUpdateManager.isNewerVersion(info.versionName, currentVersion) ||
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

internal suspend fun VenomViewModel.executeManagePersonaStudioTool(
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

internal fun VenomViewModel.pushConversationContext(line: String) {
    val cleaned = line.trim().take(600)
    if (cleaned.isEmpty()) return
    if (conversationContext.size >= VenomViewModel.MAX_CONTEXT_MESSAGES) {
        conversationContext.removeFirst()
    }
    conversationContext.addLast(cleaned)
}


internal fun VenomViewModel.saveApiKeyImpl(rawKey: String) {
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


internal fun VenomViewModel.testAndVerifyGeminiApiKeyImpl(rawKeyOverride: String?) {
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



internal fun VenomViewModel.saveUserProfileImpl(profile: UserPersonalProfile) {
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



internal fun VenomViewModel.buildCurrentBackupJsonImpl(): String {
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


internal fun VenomViewModel.notifyBackupExportMessageImpl(message: String) {
    addLog("BACKUP", message)
    _uiState.update { it.copy(snackbarMessage = message) }
}


internal fun VenomViewModel.reportBackupErrorImpl(title: String, message: String) {
    addLog("BACKUP", "$title: $message")
    _backupRestorePhase.value = BackupRestoreUiPhase.Error(title = title, message = message)
}


internal fun VenomViewModel.resetBackupRestorePhaseImpl() {
    _backupRestorePhase.value = BackupRestoreUiPhase.Idle
}


internal fun VenomViewModel.inspectBackupJsonImpl(fileName: String, fileSizeBytes: Long, rawJson: String) {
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


internal fun VenomViewModel.toggleBackupRestoreCategoriesImpl(memories: Boolean, conversations: Boolean, contacts: Boolean) {
    val cur = _backupRestorePhase.value as? BackupRestoreUiPhase.PreviewReady ?: return
    _backupRestorePhase.value = cur.copy(
        includeMemories = memories,
        includeConversations = conversations,
        includeContacts = contacts
    )
}


internal fun VenomViewModel.executeBackupRestoreNowImpl() {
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


internal fun VenomViewModel.applyIdentityAndLanguageSettingsImpl(userGender: String, venomGenderId: String, autoMatchVoice: Boolean, languageId: String, understandAllLanguages: Boolean, allowedLanguageIds: Set<String>) {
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


internal fun VenomViewModel.clearUserProfileImpl() {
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



internal fun VenomViewModel.saveCustomInstructionsImpl(config: GlobalCustomInstructionsConfig) {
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


internal fun VenomViewModel.clearCustomInstructionsImpl() {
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


internal fun VenomViewModel.saveGirlfriendModeImpl(config: GirlfriendModeConfig) {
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


internal fun VenomViewModel.startLiveWithGirlfriendModeImpl() {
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


internal fun VenomViewModel.resetGirlfriendModeImpl() {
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


internal fun VenomViewModel.handleGirlfriendModeVoiceCommand(call: LiveFunctionCall): GirlfriendVoiceCommandOutcome {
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


internal fun VenomViewModel.currentAdvanceBrainPersona(): com.venomai.free.brain.advance.BrainPersona {
    val state = _uiState.value
    return when {
        state.girlfriendMode.enabled -> com.venomai.free.brain.advance.BrainPersona.GIRLFRIEND
        state.licenseState.isAdminLicense() -> com.venomai.free.brain.advance.BrainPersona.BOSS_ADMIN
        else -> com.venomai.free.brain.advance.BrainPersona.FRIEND
    }
}


internal fun VenomViewModel.buildAdvanceBrainContext(appLabel: String = ""): com.venomai.free.brain.advance.BrainObservationContext {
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


internal fun VenomViewModel.startAdvanceBrainMonitor() {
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


internal fun VenomViewModel.speakGitHubOpsSummaryImpl(summary: String) {
    if (summary.isBlank()) return
    if (liveClient.isConnected()) {
        liveClient.sendGuaranteedSpokenDirective(summary)
    } else {
        showSnackbar(summary)
    }
}


internal fun VenomViewModel.skipUpdateForNowImpl() {
    val cur = _uiState.value.updateState as? UpdateUiState.UpdateRequired ?: return
    _uiState.update {
        it.copy(
            updateState = cur.copy(isBackgroundMode = true),
            snackbarMessage = "Update postponed. You can download it later from Settings -> Updates."
        )
    }
}


internal fun VenomViewModel.continueUpdateDownloadInBackgroundImpl() {
    val cur = _uiState.value.updateState as? UpdateUiState.UpdateRequired ?: return
    _uiState.update {
        it.copy(
            updateState = cur.copy(isBackgroundMode = true),
            snackbarMessage = "Downloading update in the background. Check your notifications for live progress."
        )
    }
}


internal fun VenomViewModel.checkForUpdatesImpl(silent: Boolean) {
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


internal fun VenomViewModel.startForcedUpdateDownloadImpl() {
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


internal fun VenomViewModel.installDownloadedUpdateImpl() {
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


internal fun VenomViewModel.onAppBackgroundedImpl() {
    appBackgroundedAtMs = System.currentTimeMillis()
    val bgMode = if (isLiveSessionActive(_uiState.value.connectionState)) {
        com.venomai.free.data.memory.SessionMode.LIVE_VOICE
    } else {
        com.venomai.free.data.memory.SessionMode.CHAT
    }
    finalizePersistentSession(_activeChatSessionId.value, bgMode)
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


internal fun VenomViewModel.onAppReopenedFromBackgroundImpl() {
    if (_uiState.value.dismissedAnnouncementKeys.isNotEmpty()) {
        _uiState.update { it.copy(dismissedAnnouncementKeys = emptySet()) }
    }
    val lockCfg = _appLockConfig.value
    val screenOffOccurred = appLockScreenOffRelockPending
    appLockScreenOffRelockPending = false
    unlockedSectionsInSession.clear()
    if (appLockStore.shouldRelock(appBackgroundedAtMs, lockCfg, screenOffOccurred = screenOffOccurred)) {
        _isDecoyModeActive.value = false
        _isAppLocked.value = true
    }
}


internal fun VenomViewModel.saveEnrolledOwnerImpl(profile: OwnerVoiceProfile, autoEnableLock: Boolean) {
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
            snackbarMessage = "${profile.name} voiceprint saved & active! Go Home and tap Mic to talk."
        )
    }
    syncAudioEngineOwnerGate()
    addLog("VOICE_ID", "Saved Owner voiceprint '${profile.name}' (lang=${profile.languageCode}, quality=${profile.qualityScorePercent}%)")
}


internal fun VenomViewModel.resetOwnerAdaptationImpl(ownerId: String) {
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


internal fun VenomViewModel.deleteEnrolledOwnerImpl(ownerId: String) {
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


internal fun VenomViewModel.setAppDarkModeImpl(enabled: Boolean) {
    notifyInstantLiveSettingChange("App Dark Mode turned ${if (enabled) "ON" else "OFF"}")
    storage.saveAppDarkMode(enabled)
    _uiState.update { it.copy(appDarkMode = enabled) }
}


internal fun VenomViewModel.setReadingModeEnabledImpl(enabled: Boolean) {
    notifyInstantLiveSettingChange("Reading Mode turned ${if (enabled) "ON" else "OFF"}")
    storage.saveReadingModeEnabled(enabled)
    _uiState.update { it.copy(readingModeEnabled = enabled) }
}


internal fun VenomViewModel.updateUltraBatterySaverConfigImpl(config: com.venomai.free.data.model.UltraBatterySaverConfig) {
    notifyInstantLiveSettingChange("Ultra Battery Saver updated (enabled=${config.enabled})")
    val safe = config.copy(autoThresholdPercent = config.clampedThreshold())
    storage.saveUltraBatterySaverConfig(safe)
    _uiState.update { it.copy(ultraBatterySaver = safe) }
}


internal fun VenomViewModel.registerBatteryMonitorReceiver() {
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


internal fun VenomViewModel.unregisterBatteryMonitorReceiver() {
    val r = batteryReceiver ?: return
    batteryReceiver = null
    runCatching { appContext.unregisterReceiver(r) }
}



internal fun VenomViewModel.isInternetConnected(): Boolean = runCatching {
    val cm = appContext.getSystemService(android.content.Context.CONNECTIVITY_SERVICE)
        as? android.net.ConnectivityManager ?: return@runCatching false
    val network = cm.activeNetwork ?: return@runCatching false
    val caps = cm.getNetworkCapabilities(network) ?: return@runCatching false
    caps.hasCapability(android.net.NetworkCapabilities.NET_CAPABILITY_INTERNET) &&
        caps.hasCapability(android.net.NetworkCapabilities.NET_CAPABILITY_VALIDATED)
}.getOrDefault(false)


internal fun VenomViewModel.announceUpdateWithGeminiVoice(prompt: String) {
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


internal fun VenomViewModel.playWakeActivationBeep() {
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


internal fun VenomViewModel.handleExternalWakeWordTriggerImpl(phrase: String) {
    if (!hasRecordAudioPermission()) return
    if (isLiveSessionActive(_uiState.value.connectionState)) return
    handleWakeWordDetected(phrase, isTestMode = false)
}


internal suspend fun VenomViewModel.executeMacroStepToolImpl(toolName: String, args: kotlinx.serialization.json.JsonObject): Pair<Boolean, String> {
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


internal fun VenomViewModel.applyVenomModeConfigImpl(config: com.venomai.free.modes.VenomModeConfig) {
    val currentEnt = _uiState.value.currentEntitlements()
    val isAdmin = hasAdminUnlimitedAccess()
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
    val safeVoice = PlanEntitlementEngine.sanitizeVoiceForPlan(config.selectedVoiceId, currentEnt)
    val updatedSettings = currentSettings.copy(
        modelId = targetModel,
        voiceName = safeVoice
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


internal fun VenomViewModel.addVenomRuleImpl(text: String) {
    val (updated, _) = venomRulesStore.upsertRule(text, source = "manual")
    _venomRules.value = updated
    syncActiveLiveAfterRulesOrMusicChange("Venom Rule added")
}


internal fun VenomViewModel.toggleVenomRuleImpl(id: String, enabled: Boolean) {
    notifyInstantLiveSettingChange("Venom custom rule '$id' turned ${if (enabled) "ON" else "OFF"}")
    _venomRules.value = venomRulesStore.toggleRule(id, enabled)
    syncActiveLiveAfterRulesOrMusicChange("Venom Rule updated")
}


internal fun VenomViewModel.deleteVenomRuleImpl(id: String) {
    _venomRules.value = venomRulesStore.deleteRule(id)
    syncActiveLiveAfterRulesOrMusicChange("Venom Rule removed")
}


internal fun VenomViewModel.syncActiveLiveAfterRulesOrMusicChange(reason: String) {
    _venomRulesPendingRestart.value = false
    if (isLiveSessionActive(_uiState.value.connectionState)) {
        reconnectLiveWithCurrentState(reason)
        showSnackbar("$reason — Live AI synced immediately!")
    } else {
        showSnackbar("$reason — active in chat & next voice session.")
    }
}


internal fun VenomViewModel.restartVenomSessionForRulesImpl() {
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


internal fun VenomViewModel.saveMusicYouTubeConfigImpl(config: com.venomai.free.media.MusicYouTubeConfig) {
    musicYouTubeStore.save(config)
    _musicYouTubeConfig.value = config
    syncActiveLiveAfterRulesOrMusicChange("Music & YouTube preferences saved")
}


internal fun VenomViewModel.saveSmtpEmailConfigImpl(config: com.venomai.free.comms.SmtpEmailConfig) {
    smtpEmailStore.save(config)
    _smtpEmailConfig.value = config
}


internal fun VenomViewModel.deleteSmtpEmailConfigImpl() {
    smtpEmailStore.delete()
    _smtpEmailConfig.value = com.venomai.free.comms.SmtpEmailConfig()
}


internal fun VenomViewModel.saveMessageAlertConfigImpl(config: com.venomai.free.comms.MessageAlertConfig) {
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

internal fun VenomViewModel.handleIncomingMessageAlert(event: com.venomai.free.comms.IncomingNotificationEvent) {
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


internal fun VenomViewModel.saveSocialMediaConfigImpl(config: com.venomai.free.comms.SocialMediaConfig) {
    socialMediaStore.saveConfig(config)
    socialMediaStore.syncDailyStorySchedule(appContext, config)
    _socialMediaConfig.value = config
}


internal fun VenomViewModel.scheduleSocialPostImpl(item: com.venomai.free.comms.ScheduledPostItem) {
    socialMediaStore.scheduleOneOffPost(appContext, item)
    _scheduledPosts.value = socialMediaStore.loadScheduledPosts()
}


internal fun VenomViewModel.deleteScheduledSocialPostImpl(id: String) {
    val updated = _scheduledPosts.value.filterNot { it.id == id }
    socialMediaStore.saveScheduledPosts(updated)
    _scheduledPosts.value = updated
}


internal fun VenomViewModel.saveSecretGirlfriendConfigImpl(config: com.venomai.free.secret.SecretGirlfriendConfig) {
    val current = _uiState.value
    val isPaid = hasAdminUnlimitedAccess() ||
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


internal fun VenomViewModel.setAppLockRealPinImpl(pin: String): Boolean {
    val ok = appLockStore.setRealPin(pin)
    _appLockConfig.value = appLockStore.load()
    return ok
}


internal fun VenomViewModel.setAppLockDecoyPinImpl(pin: String): Boolean {
    val ok = appLockStore.setDecoyPin(pin)
    _appLockConfig.value = appLockStore.load()
    return ok
}


internal fun VenomViewModel.clearAppLockDecoyPinImpl() {
    appLockStore.clearDecoyPin()
    _appLockConfig.value = appLockStore.load()
}


internal fun VenomViewModel.saveAppLockConfigImpl(config: com.venomai.free.applock.AppLockConfig) {
    appLockStore.saveSettings(config)
    _appLockConfig.value = appLockStore.load()
}


internal fun VenomViewModel.verifyAppLockPinImpl(pin: String): com.venomai.free.applock.PinVerifyResult {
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


internal fun VenomViewModel.mapScreenToAppLockSection(screen: AppScreen): String? = when (screen) {
    AppScreen.ChatVisionSection -> com.venomai.free.applock.AppLockSection.CHATS.id
    AppScreen.MemoriesSection -> com.venomai.free.applock.AppLockSection.MEMORIES.id
    AppScreen.SecretSettingsSection, AppScreen.GirlfriendModeSection -> com.venomai.free.applock.AppLockSection.SECRET_SETTINGS.id
    AppScreen.BackupRestoreSection -> com.venomai.free.applock.AppLockSection.BACKUP.id
    AppScreen.CommsSocialStudioSection -> com.venomai.free.applock.AppLockSection.EMAIL.id
    AppScreen.SettingsHub -> com.venomai.free.applock.AppLockSection.SETTINGS.id
    else -> null
}


internal fun VenomViewModel.completeUnlockAndResumePendingScreen() {
    _isDecoyModeActive.value = false
    _isAppLocked.value = false
    val pending = pendingLockedScreen
    if (pending != null) {
        pendingLockedScreen = null
        mapScreenToAppLockSection(pending)?.let { unlockedSectionsInSession.add(it) }
        navigateTo(pending)
    }
}


internal fun VenomViewModel.lockAppNowImpl() {
    _isDecoyModeActive.value = false
    _isAppLocked.value = true
}


internal fun VenomViewModel.saveEventTriggersConfigImpl(config: com.venomai.free.triggers.EventTriggersConfig) {
    eventTriggersStore.saveConfig(config)
    _eventTriggersConfig.value = config
    com.venomai.free.triggers.VenomEventTriggersService.sync(appContext)
}


internal fun VenomViewModel.addEventTriggerRuleImpl(rule: com.venomai.free.triggers.EventTriggerRule) {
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


internal fun VenomViewModel.toggleEventTriggerRuleImpl(id: String, enabled: Boolean) {
    notifyInstantLiveSettingChange("Automation event trigger '$id' turned ${if (enabled) "ON" else "OFF"}")
    val updated = _eventTriggerRules.value.map { if (it.id == id) it.copy(enabled = enabled) else it }
    eventTriggersStore.saveRules(updated)
    _eventTriggerRules.value = updated
    com.venomai.free.triggers.VenomEventTriggersService.sync(appContext)
}


internal fun VenomViewModel.deleteEventTriggerRuleImpl(id: String) {
    val updated = _eventTriggerRules.value.filterNot { it.id == id }
    eventTriggersStore.saveRules(updated)
    _eventTriggerRules.value = updated
    com.venomai.free.triggers.VenomEventTriggersService.sync(appContext)
}


internal fun VenomViewModel.testFireEventTriggerRuleImpl(rule: com.venomai.free.triggers.EventTriggerRule) {
    com.venomai.free.triggers.VenomEventTriggersService.testFire(appContext, rule.id)
    showSnackbar("Testing via 24/7 Gemini Live Trigger Service...")
}


internal fun VenomViewModel.bindAppLockScreenOffObserver() {
    if (appLockScreenOffReceiver != null) return
    appLockScreenOffReceiver = com.venomai.free.applock.AppLockScreenOffMonitor.register(appContext) {
        if (com.venomai.free.applock.AppLockTimeoutPolicy.shouldLockOnScreenOff(_appLockConfig.value)) {
            appLockScreenOffRelockPending = true
            unlockedSectionsInSession.clear()
            _isDecoyModeActive.value = false
            _isAppLocked.value = true
        }
    }
}


internal fun VenomViewModel.bindEventTriggersServiceBridge() {
    com.venomai.free.callerid.CallerVoiceAnnouncer.registerLiveVoiceCallback { directive ->
        if (liveClient.isConnected() && isLiveSessionActive(_uiState.value.connectionState)) {
            liveClient.sendGuaranteedSpokenDirective(directive)
        } else {
            false
        }
    }
    com.venomai.free.triggers.EventTriggerRuntimeBus.activeLiveSpeaker = { prompt ->
        val active = liveClient.isConnected() && isLiveSessionActive(_uiState.value.connectionState)
        if (active) {
            // Route through LiveInterruptGuard queue so event triggers NEVER hijack an active turn mid-sentence
            liveClient.sendGuaranteedSpokenDirective(prompt)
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
        val key = _uiState.value.settings.apiKey.trim()
        if (key.isNotBlank()) {
            runCatching { com.venomai.free.data.live.GeminiLiveModelCatalog.fetchAvailableLiveModels(key) }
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


internal fun VenomViewModel.deleteVoiceGuardianProfileImpl() {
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


internal fun VenomViewModel.toggleAntiSelfInterruptGuardImpl(enabled: Boolean) {
    audioEngine.setAntiSelfInterruptGuard(enabled)
    updateSettings(if (enabled) "Anti-Self-Interrupt Echo Guard ON." else "Anti-Self-Interrupt Echo Guard OFF.") {
        it.copy(antiSelfInterruptGuardEnabled = enabled)
    }
}


internal fun VenomViewModel.setBargeInCooldownMsImpl(cooldownMs: Int) {
    val clamped = cooldownMs.coerceIn(400, 1500)
    audioEngine.setBargeInCooldownMs(clamped)
    updateSettings("Interrupt cooldown: ${clamped}ms") {
        it.copy(bargeInCooldownMs = clamped)
    }
}

internal fun VenomViewModel.setBargeInGateModeImpl(mode: com.venomai.free.data.live.BargeInGateMode) {
    audioEngine.setBargeInGateMode(mode)
    updateSettings("Barge-In mode: ${mode.label}") {
        it.copy(bargeInGateMode = mode)
    }
    _uiState.update { it.copy(interruptTelemetry = audioEngine.currentInterruptTelemetry()) }
}


internal fun VenomViewModel.manualInterruptCurrentSpeechImpl() {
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


internal fun VenomViewModel.resetInterruptTelemetryImpl() {
    audioEngine.resetInterruptTelemetry()
    _uiState.update {
        it.copy(
            interruptTelemetry = audioEngine.currentInterruptTelemetry(),
            snackbarMessage = "Interrupt telemetry reset."
        )
    }
}


internal fun VenomViewModel.refreshInterruptTelemetryImpl() {
    _uiState.update { it.copy(interruptTelemetry = audioEngine.currentInterruptTelemetry()) }
}

// ==================== FAVORITE CONTACTS MODULE ====================


internal fun VenomViewModel.stopContinuousLiveScreenVisionAndHomeMonitor() {
    liveScreenVisionJob?.cancel()
    liveScreenVisionJob = null
    proactiveHomeMonitorJob?.cancel()
    proactiveHomeMonitorJob = null
    advanceBrainMonitorJob?.cancel()
    advanceBrainMonitorJob = null
    com.venomai.free.automation.ScreenVisionPrivacyGuard.userScreenVisionEnabled = false
    com.venomai.free.automation.ScreenVisionPrivacyGuard.pausedSensitiveApp = null
    _uiState.update { it.copy(isScreenVisionActive = false, screenVisionPausedSensitiveApp = null) }
    com.venomai.free.overlay.edge.EdgeVisionOverlayController.hide()
}


internal fun VenomViewModel.syncMonitorConfigsFromSettings(settings: VenomSettings) {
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


internal fun VenomViewModel.handleAppInstallMonitorDirective(directive: String, allowIdleVoice: Boolean = true): Boolean {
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


internal fun VenomViewModel.testAppInstallVoiceAlertImpl() {
    val ok = handleAppInstallMonitorDirective(
        "[TEST APP MONITOR ALERT]: Speak 1 short, natural Hinglish sentence confirming that Venom AI App Install & Uninstall Gemini Live alerts bilkul sahi kaam kar rahe hain.",
        allowIdleVoice = true
    )
    showSnackbar(if (ok) "Speaking via Gemini Live voice..." else "Set Gemini API key & internet to test voice alert.")
}


internal fun VenomViewModel.clearAppInstallHistoryImpl() {
    com.venomai.free.automation.AppInstallMonitorEngine.clearHistory()
    showSnackbar("App install/uninstall history cleared.")
}


internal fun VenomViewModel.refreshThermalSensorImpl() {
    com.venomai.free.automation.ThermalCoolingEngine.readSnapshot(appContext)
}


internal fun VenomViewModel.triggerManualCoolDownNowImpl() {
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


internal fun VenomViewModel.testThermalVoiceAlertImpl() {
    val snap = com.venomai.free.automation.ThermalCoolingEngine.readSnapshot(appContext)
    val tempStr = String.format(java.util.Locale.ENGLISH, "%.1f°C", snap.tempCelsius)
    val ok = handleAppInstallMonitorDirective(
        "[TEST THERMAL GUARD ALERT]: Current phone temperature is $tempStr (${snap.thermalStatusLabel}). Speak 1 short, natural Hinglish sentence confirming Thermal Cooling Guard alerts are working with this live temperature.",
        allowIdleVoice = true
    )
    showSnackbar(if (ok) "Speaking live thermal alert ($tempStr)..." else "Set Gemini API key & internet to test thermal alert.")
}


internal fun VenomViewModel.startPomodoroFromSettingsImpl() {
    val s = _uiState.value.settings
    com.venomai.free.automation.ProductivityToolsEngine.startPomodoro(
        focusMin = s.pomodoroFocusMinutes,
        breakMin = s.pomodoroBreakMinutes
    )
    showSnackbar("Pomodoro started (${s.pomodoroFocusMinutes}m focus / ${s.pomodoroBreakMinutes}m break)")
}


internal fun VenomViewModel.stopPomodoroFromSettingsImpl() {
    com.venomai.free.automation.ProductivityToolsEngine.stopPomodoro()
    showSnackbar("Pomodoro stopped.")
}


internal fun VenomViewModel.cancelScheduledReminderImpl(id: String) {
    com.venomai.free.automation.ProductivityToolsEngine.cancelReminder(id)
    showSnackbar("Reminder cancelled.")
}


internal fun VenomViewModel.speakMorningBriefingNowImpl() {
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


internal fun VenomViewModel.evaluateThermalGuardTick() {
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


internal fun VenomViewModel.startProactiveHomeMonitor() {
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


internal fun VenomViewModel.buildCombinedAiContext(state: VenomUiState, extra: String = ""): String {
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
    val base = if (hasAdminUnlimitedAccess()) AdminSystemAdvisor.buildDiagnostics(state) else ""
    val activeEnt = state.currentEntitlements()
    val isProOrMax = hasAdminUnlimitedAccess() ||
        activeEnt.effectivePlan == com.venomai.free.data.model.PlanTier.PRO ||
        activeEnt.effectivePlan == com.venomai.free.data.model.PlanTier.MAX
    val secretCfg = _secretGfConfig.value
    val secretBlock = if (secretCfg.enabled && isProOrMax) {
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
    val githubOpsBlock = if (hasAdminUnlimitedAccess()) {
        com.venomai.free.githubops.GitHubOpsRuntime.buildLivePromptBlock()
    } else ""
    val notesBlock = com.venomai.free.notes.VenomNotesRuntime.buildAiContextBlock(appContext)
    return listOf(githubOpsBlock, notesBlock, keyboardBlock, homeBlock, rulesBlock, adminVoiceBlock, moodBlock, nudgeBlock, ytBlock, musicBlock, modeBlock, favSummary, secretBlock, extra, base)
        .filter { it.isNotBlank() }
        .joinToString("\n\n")
}


internal fun VenomViewModel.getEffectiveGoogleAiStudioUrlImpl(): String =
    com.venomai.free.data.remote.AdminPhaseBPolicyEvaluator.resolveGoogleAiStudioUrl(
        _uiState.value.rtdbState.snapshot.apiGovernance
    )


internal fun VenomViewModel.getEffectiveYoutubeTutorialUrlImpl(): String =
    com.venomai.free.data.remote.AdminPhaseBPolicyEvaluator.resolveYoutubeTutorialUrl(
        _uiState.value.rtdbState.snapshot.apiGovernance
    )


internal fun VenomViewModel.phaseCPrefs() =
    appContext.getSharedPreferences("venom_phase_c_prefs", android.content.Context.MODE_PRIVATE)


internal fun VenomViewModel.dismissSponsorCardImpl() {
    val sig = _uiState.value.rtdbState.snapshot.sponsorCard.signature()
    _uiState.update { it.copy(dismissedSponsorSignature = sig) }
}


internal fun VenomViewModel.maybeAutoDetectMoodSilently(userText: String, isLiveSession: Boolean) {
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


internal fun VenomViewModel.refreshMoodLifecycleGuards(isPaidUnlocked: Boolean): com.venomai.free.mood.VenomMoodState {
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


internal fun VenomViewModel.resolveMoodVoiceForNextSession(
    fallbackVoice: String,
    ent: com.venomai.free.data.model.PlanEntitlements
): String {
    val isPaid = com.venomai.free.mood.VenomMoodEngine.isPaidUnlocked(ent)
    val guarded = refreshMoodLifecycleGuards(isPaid)
    if (!guarded.featureEnabled || !guarded.voiceSwitchingEnabled) return fallbackVoice
    val active = com.venomai.free.mood.VenomMoodEngine.resolveActiveMood(guarded, isPaid)
    return active.preferredVoiceId?.takeIf { it.isNotBlank() } ?: fallbackVoice
}


internal fun VenomViewModel.executeSetMoodTool(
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


internal fun VenomViewModel.selectMoodFromUiImpl(moodId: String) {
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


internal fun VenomViewModel.resetMoodToNormalImpl() {
    selectMoodFromUi(com.venomai.free.mood.VenomMoodCatalog.DEFAULT_MOOD_ID)
}


internal fun VenomViewModel.updateMoodSettingsImpl(transform: (com.venomai.free.mood.VenomMoodState) -> com.venomai.free.mood.VenomMoodState) {
    val updated = transform(_venomMoodState.value)
    _venomMoodState.value = updated
    venomMoodStore.save(updated)
}


internal fun VenomViewModel.saveCustomMoodFromUiImpl(existingId: String?, name: String, emoji: String, stylePrompt: String, accentColorHex: Long, preferredVoiceId: String) {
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


internal fun VenomViewModel.deleteCustomMoodFromUiImpl(customMoodId: String) {
    val updated = com.venomai.free.mood.VenomMoodEngine.deleteCustomMood(_venomMoodState.value, customMoodId)
    _venomMoodState.value = updated
    venomMoodStore.save(updated)
    showSnackbar("Custom mood deleted.")
}


internal fun VenomViewModel.executeGetMoodTool(): ToolExecutionResult {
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


internal fun VenomViewModel.buildInitialTelegramUiState(): com.venomai.free.telegram.TelegramRuntimeUiState {
    val cfg = telegramAutomationStore.loadConfig()
    val token = telegramAutomationStore.loadBotToken()
    return com.venomai.free.telegram.TelegramRuntimeUiState(
        config = cfg,
        hasBotToken = token.isNotBlank(),
        maskedTokenPreview = com.venomai.free.telegram.TelegramAutomationEngine.maskBotToken(token)
    )
}


internal fun VenomViewModel.updateTelegramConfigImpl(transform: (com.venomai.free.telegram.TelegramAutomationConfig) -> com.venomai.free.telegram.TelegramAutomationConfig) {
    val updated = transform(_telegramState.value.config)
    telegramAutomationStore.saveConfig(updated)
    _telegramState.update { it.copy(config = updated) }
}


internal fun VenomViewModel.saveAndVerifyTelegramBotTokenImpl(rawToken: String) {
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


internal fun VenomViewModel.clearTelegramBotTokenImpl() {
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


internal fun VenomViewModel.discoverTelegramChatsAndUpdatesImpl() {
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


internal fun VenomViewModel.addManualTelegramChatImpl(chatId: String, alias: String) {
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


internal fun VenomViewModel.deleteSavedTelegramChatImpl(chatId: String) {
    updateTelegramConfig { cfg -> cfg.copy(savedChats = cfg.savedChats.filterNot { it.chatId == chatId }) }
    showSnackbar("Removed saved Telegram chat.")
}


internal fun VenomViewModel.sendTelegramTestMessageImpl(chatId: String, message: String) {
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


internal fun VenomViewModel.reloadFavoriteContactsImpl() {
    _uiState.update {
        it.copy(
            favoriteContacts = favoriteContactsRepo.getContacts(),
            favoriteContactsSettings = favoriteContactsRepo.getSettings()
        )
    }
}


internal fun VenomViewModel.addFavoriteContactImpl(contact: FavoriteContact): FavoriteContactMutationResult {
    val res = favoriteContactsRepo.addContact(contact)
    if (res is FavoriteContactMutationResult.Success) {
        reloadFavoriteContacts()
        _uiState.update { it.copy(snackbarMessage = res.message) }
    }
    return res
}


internal fun VenomViewModel.updateFavoriteContactImpl(contact: FavoriteContact): FavoriteContactMutationResult {
    val res = favoriteContactsRepo.updateContact(contact)
    if (res is FavoriteContactMutationResult.Success) {
        reloadFavoriteContacts()
        _uiState.update { it.copy(snackbarMessage = res.message) }
    }
    return res
}


internal fun VenomViewModel.deleteFavoriteContactImpl(contactId: String) {
    if (favoriteContactsRepo.deleteContact(contactId)) {
        reloadFavoriteContacts()
        _uiState.update { it.copy(snackbarMessage = "Contact removed from Favorite Contacts.") }
    }
}


internal fun VenomViewModel.updateFavoriteContactsSettingsImpl(transform: (FavoriteContactsSettings) -> FavoriteContactsSettings) {
    val next = transform(favoriteContactsRepo.getSettings())
    favoriteContactsRepo.saveSettings(next)
    _uiState.update { it.copy(favoriteContactsSettings = next) }
}


internal fun VenomViewModel.callFavoriteContactImpl(contact: FavoriteContact) {
    val res = FavoriteContactsActions.launchCall(appContext, contact.phoneNumber)
    val msg = res.getOrElse { it.localizedMessage ?: "Unable to call ${contact.name}" }
    if (_uiState.value.favoriteContactsSettings.showActionNotifications || res.isFailure) {
        _uiState.update { it.copy(snackbarMessage = msg) }
    }
    addLog("FAVORITE_CONTACTS", "Call ${contact.name}: $msg", isError = res.isFailure)
}


internal fun VenomViewModel.openFavoriteContactWhatsAppImpl(contact: FavoriteContact, message: String) {
    val res = FavoriteContactsActions.launchWhatsAppChat(appContext, contact.effectiveWhatsAppNumber(), message)
    val msg = res.getOrElse { it.localizedMessage ?: "Unable to open WhatsApp for ${contact.name}" }
    if (_uiState.value.favoriteContactsSettings.showActionNotifications || res.isFailure) {
        _uiState.update { it.copy(snackbarMessage = msg) }
    }
    addLog("FAVORITE_CONTACTS", "WhatsApp ${contact.name}: $msg", isError = res.isFailure)
}

// === YOUTUBE DATA API v3 AUTOMATION (PRO / MAX) ===

internal fun VenomViewModel.refreshYouTubeUiState(isBusy: Boolean = false, statusMessage: String = _youtubeState.value.statusMessage) {
    _youtubeState.value = youtubeStore.buildState(isBusy = isBusy, statusMessage = statusMessage)
}


internal fun VenomViewModel.saveYouTubeApiKeyImpl(rawKey: String) {
    val clean = rawKey.trim()
    if (clean.length < 20) {
        refreshYouTubeUiState(statusMessage = "Please enter a valid YouTube Data API v3 key.")
        return
    }
    youtubeStore.saveApiKey(clean)
    refreshYouTubeUiState(statusMessage = "YouTube Data API v3 key saved securely.")
}


internal fun VenomViewModel.clearYouTubeApiKeyImpl() {
    youtubeStore.clearApiKey()
    toggleYouTubeAutoMonitor(false, _youtubeState.value.config.monitorIntervalMinutes)
    refreshYouTubeUiState(statusMessage = "YouTube Data API key removed.")
}


internal fun VenomViewModel.toggleYouTubeAutoMonitorImpl(enabled: Boolean, intervalMinutes: Int) {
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


internal fun VenomViewModel.addTrackedYouTubeChannelImpl(rawHandleOrId: String, isOwnChannel: Boolean) {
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


internal fun VenomViewModel.removeTrackedYouTubeChannelImpl(channelId: String) {
    val remaining = youtubeStore.loadTrackedChannels().filterNot { it.channelId == channelId }
    youtubeStore.saveTrackedChannels(remaining)
    refreshYouTubeUiState(statusMessage = "Channel removed from watchlist.")
}


internal fun VenomViewModel.syncAllYouTubeChannelsImpl() {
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


internal fun VenomViewModel.loadYouTubeVideoCommentsImpl(videoId: String, videoTitle: String) {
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


internal fun VenomViewModel.updateYouTubeCommentDraftImpl(commentId: String, draft: String, selected: Boolean) {
    val updated = youtubeStore.loadRecentComments().map { c ->
        if (c.commentId == commentId) c.copy(draftReply = draft, selectedForBatch = selected) else c
    }
    youtubeStore.saveRecentComments(updated)
    refreshYouTubeUiState()
}


internal fun VenomViewModel.postSingleYouTubeCommentReplyImpl(commentId: String, replyText: String) {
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


internal fun VenomViewModel.postBatchYouTubeCommentRepliesImpl() {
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


internal fun VenomViewModel.setOwnYouTubeChannelImpl(channelId: String) {
    val chosen = youtubeStore.setOwnChannel(channelId)
    if (chosen != null) {
        refreshYouTubeUiState(statusMessage = "${chosen.title.ifBlank { chosen.handle }} set as My Own Channel.")
    }
}


internal fun VenomViewModel.updateYouTubeVideoMetadataImpl(videoId: String, title: String, description: String, tagsCsv: String) {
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


