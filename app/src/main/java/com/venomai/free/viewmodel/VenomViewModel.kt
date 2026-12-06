package com.venomai.free.viewmodel

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.venomai.free.data.live.GeminiLiveClient
import com.venomai.free.data.live.LiveFunctionCall
import com.venomai.free.data.tools.DeviceToolsExecutor
import com.venomai.free.data.live.LiveAudioEngine
import com.venomai.free.data.live.LiveSessionService
import com.venomai.free.data.model.AppScreen
import com.venomai.free.data.model.LiveConnectionState
import com.venomai.free.data.model.LiveTelemetry
import com.venomai.free.data.model.MainTab
import com.venomai.free.data.model.TranscriptMessage
import com.venomai.free.data.model.TranscriptRole
import com.venomai.free.data.model.UpdateUiState
import com.venomai.free.data.model.VenomSettings
import com.venomai.free.data.model.VenomUiState
import com.venomai.free.data.storage.SecurePreferences
import com.venomai.free.data.update.GitHubUpdateManager
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.io.File
import java.util.UUID

class VenomViewModel(application: Application) : AndroidViewModel(application) {

    private val appContext = application.applicationContext
    private val storage = SecurePreferences(appContext)
    val updateManager = GitHubUpdateManager(appContext)
    private val toolsExecutor = DeviceToolsExecutor(appContext)

    private val _uiState = MutableStateFlow(VenomUiState())
    val uiState: StateFlow<VenomUiState> = _uiState.asStateFlow()

    private val pendingUserTranscript = StringBuilder()
    private val pendingModelTranscript = StringBuilder()

    private val liveClient: GeminiLiveClient = GeminiLiveClient(object : GeminiLiveClient.Listener {
        override fun onSetupComplete(handshakeLatencyMs: Long) {
            val currentSettings = _uiState.value.settings
            audioEngine.start(
                loudspeakerEnabled = currentSettings.loudspeakerEnabled,
                micGainBoostEnabled = currentSettings.micGainBoostEnabled
            )
            LiveSessionService.start(appContext)
            _uiState.update { state ->
                state.copy(
                    connectionState = LiveConnectionState.LISTENING,
                    statusMessage = "Listening on ${state.settings.modelId}",
                    errorBanner = null,
                    telemetry = state.telemetry.copy(
                        handshakeLatencyMs = handshakeLatencyMs,
                        sessionStartedAtMs = System.currentTimeMillis(),
                        loudspeakerActive = currentSettings.loudspeakerEnabled
                    )
                )
            }
        }

        override fun onAudioChunkReceived(pcmBytes: ByteArray) {
            audioEngine.enqueueOutputPcm(pcmBytes)
            _uiState.update { state ->
                state.copy(
                    connectionState = LiveConnectionState.SPEAKING,
                    statusMessage = "Venom Ai is speaking",
                    telemetry = state.telemetry.copy(
                        packetsReceived = state.telemetry.packetsReceived + 1
                    )
                )
            }
        }

        override fun onInputTranscription(text: String) {
            commitPendingModelTurnIfNeeded()
            pendingUserTranscript.append(text)
            _uiState.update { it.copy(liveInputPreview = pendingUserTranscript.toString().trim()) }
        }

        override fun onOutputTranscription(text: String) {
            commitPendingUserTurnIfNeeded()
            pendingModelTranscript.append(text)
            _uiState.update { it.copy(liveOutputPreview = pendingModelTranscript.toString().trim()) }
        }

        override fun onModelTextPart(text: String) {
            if (pendingModelTranscript.isEmpty()) {
                pendingModelTranscript.append(text)
                _uiState.update { it.copy(liveOutputPreview = pendingModelTranscript.toString().trim()) }
            }
        }


        override fun onToolCalls(calls: List<LiveFunctionCall>) {
            viewModelScope.launch {
                calls.forEach { call ->
                    val execResult = toolsExecutor.execute(call.name, call.args)
                    liveClient.sendToolResponse(call.id, call.name, execResult.responseText)
                    appendTranscriptMessage(TranscriptRole.VENOM, "[Tool: ${call.name}] ${execResult.chatNotice}")
                    _uiState.update { it.copy(statusMessage = execResult.chatNotice) }
                }
            }
        }

        override fun onInterrupted() {
            audioEngine.flushPlayback()
            commitPendingModelTurnIfNeeded()
            _uiState.update {
                it.copy(
                    connectionState = LiveConnectionState.LISTENING,
                    statusMessage = "Listening..."
                )
            }
        }

        override fun onTurnComplete() {
            commitPendingUserTurnIfNeeded()
            commitPendingModelTurnIfNeeded()
            _uiState.update { state ->
                if (state.connectionState == LiveConnectionState.SPEAKING ||
                    state.connectionState == LiveConnectionState.LISTENING
                ) {
                    state.copy(
                        connectionState = LiveConnectionState.LISTENING,
                        statusMessage = "Listening..."
                    )
                } else {
                    state
                }
            }
        }

        override fun onDisconnected(code: Int, reason: String) {
            stopAudioAndService()
            commitPendingUserTurnIfNeeded()
            commitPendingModelTurnIfNeeded()
            _uiState.update {
                it.copy(
                    connectionState = LiveConnectionState.IDLE,
                    statusMessage = reason,
                    errorBanner = if (code != 1000) reason else null
                )
            }
        }

        override fun onError(message: String) {
            stopAudioAndService()
            commitPendingUserTurnIfNeeded()
            commitPendingModelTurnIfNeeded()
            _uiState.update {
                it.copy(
                    connectionState = LiveConnectionState.ERROR,
                    statusMessage = "Connection interrupted",
                    errorBanner = message
                )
            }
        }
    })

    private val audioEngine: LiveAudioEngine = LiveAudioEngine(
        context = appContext,
        onPcmCaptured = { chunk ->
            val sent = liveClient.sendAudioChunk(chunk)
            if (sent) {
                _uiState.update { state ->
                    state.copy(
                        telemetry = state.telemetry.copy(
                            packetsSent = state.telemetry.packetsSent + 1
                        )
                    )
                }
            }
        },
        onInputAmplitude = { amp ->
            _uiState.update { it.copy(inputAmplitude = amp) }
        },
        onOutputAmplitude = { amp ->
            _uiState.update { it.copy(outputAmplitude = amp) }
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
        onAudioError = { msg ->
            stopLiveSession()
            _uiState.update {
                it.copy(
                    connectionState = LiveConnectionState.ERROR,
                    errorBanner = msg,
                    statusMessage = "Microphone unavailable"
                )
            }
        }
    )

    init {
        val loadedSettings = storage.loadSettings()
        val loadedTranscripts = storage.loadTranscripts()
        _uiState.update {
            it.copy(
                settings = loadedSettings,
                transcripts = loadedTranscripts,
                statusMessage = if (loadedSettings.hasApiKey) {
                    "Ready • Tap the mic to connect"
                } else {
                    "Configure your Gemini API key in Settings"
                }
            )
        }

        viewModelScope.launch {
            launch { checkForUpdates(silent = true) }
            delay(1600L)
            _uiState.update { state ->
                if (state.currentScreen == AppScreen.Splash) {
                    state.copy(currentScreen = AppScreen.Main)
                } else {
                    state
                }
            }
        }
    }

    fun navigateTo(screen: AppScreen) {
        _uiState.update { state ->
            val parent = when (screen) {
                AppScreen.SettingsHub, AppScreen.MenuHub, AppScreen.Main -> AppScreen.Main
                else -> state.currentScreen
            }
            state.copy(
                previousScreen = parent,
                currentScreen = screen
            )
        }
    }

    fun navigateBack() {
        _uiState.update { state ->
            val target = when (state.currentScreen) {
                AppScreen.SettingsHub, AppScreen.MenuHub -> AppScreen.Main
                AppScreen.ApiKeySection,
                AppScreen.ModelsSection,
                AppScreen.VoiceAudioSection,
                AppScreen.PersonaSection,
                AppScreen.TelemetrySection,
                AppScreen.UpdatesSection,
                AppScreen.PermissionsSection -> state.previousScreen
                else -> AppScreen.Main
            }
            state.copy(currentScreen = target, previousScreen = AppScreen.Main)
        }
    }

    fun selectTab(tab: MainTab) {
        _uiState.update {
            it.copy(
                currentScreen = AppScreen.Main,
                previousScreen = AppScreen.Main,
                activeTab = tab
            )
        }
    }

    fun toggleLiveSession() {
        val state = _uiState.value
        val isActive = state.connectionState == LiveConnectionState.CONNECTING ||
            state.connectionState == LiveConnectionState.LISTENING ||
            state.connectionState == LiveConnectionState.SPEAKING

        if (isActive) stopLiveSession() else startLiveSession()
    }

    fun startLiveSession() {
        val settings = _uiState.value.settings
        if (!settings.hasApiKey) {
            _uiState.update {
                it.copy(
                    showApiKeyMissingDialog = true,
                    statusMessage = "Gemini API key required"
                )
            }
            return
        }

        _uiState.update {
            it.copy(
                connectionState = LiveConnectionState.CONNECTING,
                statusMessage = "Connecting to ${settings.modelId}...",
                errorBanner = null,
                telemetry = LiveTelemetry(loudspeakerActive = settings.loudspeakerEnabled)
            )
        }
        liveClient.connect(settings)
    }

    fun stopLiveSession() {
        liveClient.disconnect()
        stopAudioAndService()
        commitPendingUserTurnIfNeeded()
        commitPendingModelTurnIfNeeded()
        _uiState.update { state ->
            state.copy(
                connectionState = LiveConnectionState.IDLE,
                statusMessage = if (state.settings.hasApiKey) {
                    "Standby • Tap the mic to start"
                } else {
                    "Configure your Gemini API key in Settings"
                },
                inputAmplitude = 0f,
                outputAmplitude = 0f
            )
        }
    }

    fun sendLiveText(text: String) {
        val cleaned = text.trim()
        if (cleaned.isEmpty()) return

        val state = _uiState.value
        if (!state.settings.hasApiKey) {
            _uiState.update { it.copy(showApiKeyMissingDialog = true) }
            return
        }

        if (state.connectionState != LiveConnectionState.LISTENING &&
            state.connectionState != LiveConnectionState.SPEAKING
        ) {
            _uiState.update {
                it.copy(snackbarMessage = "Start the live session with the mic button first.")
            }
            return
        }

        if (liveClient.sendTextMessage(cleaned)) {
            appendTranscriptMessage(TranscriptRole.USER, cleaned)
        } else {
            _uiState.update { it.copy(errorBanner = "Failed to send message over live socket.") }
        }
    }

    private fun commitPendingUserTurnIfNeeded() {
        val text = pendingUserTranscript.toString().trim()
        if (text.isNotEmpty()) {
            pendingUserTranscript.clear()
            appendTranscriptMessage(TranscriptRole.USER, text)
            _uiState.update { it.copy(liveInputPreview = "") }
        }
    }

    private fun commitPendingModelTurnIfNeeded() {
        val text = pendingModelTranscript.toString().trim()
        if (text.isNotEmpty()) {
            pendingModelTranscript.clear()
            appendTranscriptMessage(TranscriptRole.VENOM, text)
            _uiState.update { it.copy(liveOutputPreview = "") }
        }
    }

    private fun appendTranscriptMessage(role: TranscriptRole, text: String) {
        val msg = TranscriptMessage(
            id = UUID.randomUUID().toString(),
            role = role,
            text = text,
            timestampMs = System.currentTimeMillis(),
            isFinal = true
        )
        _uiState.update { state ->
            val updated = state.transcripts + msg
            storage.saveTranscripts(updated)
            state.copy(transcripts = updated)
        }
    }

    fun saveApiKey(rawKey: String) {
        val cleaned = rawKey.trim()
        val updated = _uiState.value.settings.copy(apiKey = cleaned)
        storage.saveApiKey(cleaned)
        _uiState.update {
            it.copy(
                settings = updated,
                errorBanner = null,
                statusMessage = if (cleaned.isNotEmpty()) {
                    "API key saved • Ready to connect"
                } else {
                    "Configure your Gemini API key in Settings"
                },
                snackbarMessage = if (cleaned.isNotEmpty()) {
                    "Gemini API key saved securely."
                } else {
                    "Gemini API key cleared."
                }
            )
        }
    }

    fun updateSettings(
        feedback: String = "Configuration updated.",
        transform: (VenomSettings) -> VenomSettings
    ) {
        val updated = transform(_uiState.value.settings)
        storage.saveSettings(updated)
        _uiState.update {
            it.copy(
                settings = updated,
                snackbarMessage = feedback
            )
        }
    }

    fun checkForUpdates(silent: Boolean = false) {
        viewModelScope.launch {
            if (!silent) {
                _uiState.update { it.copy(updateState = UpdateUiState.Checking) }
            }
            val result = updateManager.checkLatestRelease()
            result.onSuccess { release ->
                if (release != null) {
                    stopLiveSession()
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
                        it.copy(
                            updateState = UpdateUiState.CheckError(
                                err.localizedMessage ?: "Unable to reach GitHub Releases."
                            )
                        )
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
                it.copy(
                    updateState = current.copy(
                        isDownloading = true,
                        progressPercent = 0,
                        downloadedBytes = 0L,
                        errorMessage = null
                    )
                )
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
                _uiState.update { state ->
                    val upd = state.updateState as? UpdateUiState.UpdateRequired ?: return@update state
                    state.copy(
                        updateState = upd.copy(
                            isDownloading = false,
                            progressPercent = 100,
                            downloadedApkPath = apkFile.absolutePath,
                            errorMessage = null
                        )
                    )
                }
                installDownloadedUpdate()
            }.onFailure { err ->
                _uiState.update { state ->
                    val upd = state.updateState as? UpdateUiState.UpdateRequired ?: return@update state
                    state.copy(
                        updateState = upd.copy(
                            isDownloading = false,
                            errorMessage = err.localizedMessage ?: "Download failed. Please retry."
                        )
                    )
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

        if (!updateManager.canInstallPackages()) {
            _uiState.update { it.copy(showInstallPermissionDialog = true) }
            return
        }

        if (!updateManager.launchApkInstaller(apkFile)) {
            _uiState.update { state ->
                val upd = state.updateState as? UpdateUiState.UpdateRequired ?: return@update state
                state.copy(
                    updateState = upd.copy(
                        errorMessage = "Could not open Android package installer. Tap Install Update to retry."
                    )
                )
            }
        }
    }

    fun dismissApiKeyDialog() = _uiState.update { it.copy(showApiKeyMissingDialog = false) }
    fun requestClearChat() = _uiState.update { it.copy(showClearChatDialog = true) }
    fun dismissClearChatDialog() = _uiState.update { it.copy(showClearChatDialog = false) }
    fun confirmClearChat() {
        storage.clearTranscripts()
        pendingUserTranscript.clear()
        pendingModelTranscript.clear()
        _uiState.update {
            it.copy(
                transcripts = emptyList(),
                liveInputPreview = "",
                liveOutputPreview = "",
                showClearChatDialog = false,
                snackbarMessage = "Conversation transcript cleared."
            )
        }
    }

    fun requestResetSettings() = _uiState.update { it.copy(showResetSettingsDialog = true) }
    fun dismissResetSettingsDialog() = _uiState.update { it.copy(showResetSettingsDialog = false) }
    fun confirmResetSettings() {
        stopLiveSession()
        storage.clearAll()
        _uiState.update {
            it.copy(
                settings = VenomSettings(),
                transcripts = emptyList(),
                liveInputPreview = "",
                liveOutputPreview = "",
                showResetSettingsDialog = false,
                statusMessage = "Configure your Gemini API key in Settings",
                snackbarMessage = "All local settings and transcripts cleared."
            )
        }
    }

    fun dismissInstallPermissionDialog() = _uiState.update { it.copy(showInstallPermissionDialog = false) }
    fun dismissErrorBanner() = _uiState.update { it.copy(errorBanner = null) }
    fun showSnackbar(message: String) = _uiState.update { it.copy(snackbarMessage = message) }
    fun consumeSnackbar() = _uiState.update { it.copy(snackbarMessage = null) }
    fun notifyPermissionDenied(message: String) {
        _uiState.update { it.copy(errorBanner = message) }
    }

    private fun stopAudioAndService() {
        audioEngine.stop()
        LiveSessionService.stop(appContext)
    }

    override fun onCleared() {
        liveClient.disconnect()
        stopAudioAndService()
        super.onCleared()
    }
}
