package com.venomai.free.taskagent

import android.content.Context
import com.venomai.free.data.chat.ChatAttachment
import com.venomai.free.terminal.FileOperationResult
import com.venomai.free.terminal.PendingDestructiveAction
import com.venomai.free.terminal.TerminalFormatters
import com.venomai.free.terminal.VenomFileManagerEngine
import com.venomai.free.terminal.VenomTerminalEngine
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.io.File
import java.util.UUID

/**
 * Central orchestrator for Venom AI's Tasks Tab, Multi-Provider AI Agent,
 * Hidden Terminal + File Manager automation, Multimodal Analysis, and Image/Video Generation.
 * Exposes live state for ChatScreen (Tasks tab) and TaskAgentSettingsScreen,
 * and bridges Gemini Live voice commands via TaskAgentRuntimeBridge.
 */
class TaskAgentOrchestrator(
    context: Context,
    private val fallbackGeminiKeyProvider: () -> String,
    private val isPaidPlanProvider: () -> Boolean,
    private val onLiveInspectorMessage: (String) -> Unit = {},
    private val isByokVerifiedProvider: () -> Boolean = { false },
    private val onVerificationChanged: () -> Unit = {}
) {
    private val appContext = context.applicationContext
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val json = Json { ignoreUnknownKeys = true }

    val configStore = TaskAgentConfigStore(appContext)
    val providerClient = TaskProviderClient(appContext)
    val fileEngine = VenomFileManagerEngine(appContext)
    val terminalEngine = VenomTerminalEngine()
    val codingMemoryStore = CodingMemoryStore(appContext)
    val dispatchGuard = TaskDispatchGuard()
    val multiSessionController = TaskMultiSessionController()
    @Volatile var activeWebsiteProjectDir: String? = null
    @Volatile private var lastVoiceMilestoneMs: Long = 0L
    private val lastVoiceMilestoneKeyMap = java.util.concurrent.ConcurrentHashMap<String, String>()
    private val recentVoicePromptMap = java.util.concurrent.ConcurrentHashMap<String, Long>()
    private val sessionLiveStepsMap = java.util.concurrent.ConcurrentHashMap<String, List<LiveWorkStep>>()
    private val sessionJobsMap = java.util.concurrent.ConcurrentHashMap<String, kotlinx.coroutines.Job>()

    private val _uiState = MutableStateFlow(TaskAgentUiState())
    val uiState: StateFlow<TaskAgentUiState> = _uiState.asStateFlow()

    init {
        scope.launch {
            val loadedCfg = configStore.loadConfig()
            val (migratedCfg, migrated) = configStore.migrateStaleModelsOnce(loadedCfg)
            var cfg = migratedCfg
            var didFixModel = migrated
            // Permanently migrate Tasks Agent away from rate-limited API providers to dedicated Antigravity CLI (agy)
            if (cfg.primaryProvider != TaskAiProvider.ANTIGRAVITY_CLI || cfg.fallbackEnabled) {
                val agySaved = cfg.savedModelsByProvider[TaskAiProvider.ANTIGRAVITY_CLI.name].orEmpty().trim()
                cfg = cfg.copy(
                    primaryProvider = TaskAiProvider.ANTIGRAVITY_CLI,
                    primaryModel = agySaved,
                    fastModel = agySaved,
                    fallbackEnabled = false
                )
                didFixModel = true
            }
            // Permanently scrub all stale legacy non-Antigravity models (llama, gemma, deepseek, qwen, mixtral, gpt-4, heavyModel, fastModel)
            fun isLegacyNonAgyModel(m: String): Boolean {
                val lm = m.lowercase()
                return lm.contains("llama") || lm.contains("gemma") || lm.contains("allam") ||
                    lm.contains("deepseek") || lm.contains("qwen") || lm.contains("mixtral") ||
                    lm.contains("mistral") || lm.contains("gpt-4") || lm.contains("gpt-3")
            }
            if (isLegacyNonAgyModel(cfg.primaryModel) || cfg.heavyModel.isNotBlank() || cfg.fastModel.isNotBlank() || cfg.fallbackModel.isNotBlank() || cfg.useHeavyModelForComplex) {
                cfg = cfg.copy(
                    primaryModel = if (isLegacyNonAgyModel(cfg.primaryModel)) "" else cfg.primaryModel,
                    heavyModel = "",
                    fastModel = "",
                    fallbackModel = "",
                    useHeavyModelForComplex = false,
                    fallbackEnabled = false
                )
                didFixModel = true
            }
            if (didFixModel) {
                configStore.saveConfig(cfg)
            }
            com.venomai.free.taskagent.liveactivity.AgyLiveActivityRuntime.init(
                appContext,
                cfg.effectiveBaseUrl(TaskAiProvider.ANTIGRAVITY_CLI)
            )
            // Thermal guard: only auto-start Built-In Linux Engine on app launch when user explicitly enabled 24/7 Keep-Alive.
            // Otherwise it starts automatically on-demand when Coding Studio / terminal / hidden tools run.
            if (cfg.agyKeepAlive24x7) {
                com.venomai.free.terminal.VenomBridgeService.start(appContext, keepAlive24x7 = true)
            }
            providerClient.preferNativeTermuxBridge = cfg.preferNativeTermuxBridge
            val cached = configStore.loadCachedModels(cfg.primaryProvider)
            val hist = if (cfg.keepTaskHistory) configStore.loadHistory() else emptyList()
            val loadedSessions = if (cfg.keepTaskHistory) configStore.loadSessions() else emptyList()
            val initialSessions = if (loadedSessions.isNotEmpty()) {
                loadedSessions
            } else {
                listOf(
                    AgySessionRecord(
                        id = "default",
                        title = hist.firstOrNull { it.role == TaskMessageRole.USER }?.text?.trim()?.take(32)?.ifBlank { "Session 1" } ?: "Session 1",
                        messages = hist
                    )
                )
            }
            val savedActiveId = configStore.loadActiveSessionId()
            val activeSession = initialSessions.firstOrNull { it.id == savedActiveId } ?: initialSessions.first()
            val trash = fileEngine.listTrash()
            _uiState.update {
                it.copy(
                    config = cfg,
                    messages = activeSession.messages,
                    sessions = initialSessions,
                    activeSessionId = activeSession.id,
                    hasPrimaryKey = configStore.getProviderApiKey(cfg.primaryProvider).isNotBlank(),
                    hasFallbackKey = configStore.getProviderApiKey(cfg.fallbackProvider).isNotBlank() || configStore.getFallbackApiKey().isNotBlank(),
                    hasImageKey = configStore.getImageApiKey().isNotBlank(),
                    hasVideoKey = configStore.getVideoApiKey().isNotBlank(),
                    primaryMaskedKey = configStore.getMaskedProviderKey(cfg.primaryProvider),
                    fallbackMaskedKey = configStore.getMaskedProviderKey(cfg.fallbackProvider).ifBlank { TaskAgentConfigStore.maskKey(configStore.getFallbackApiKey()) },
                    savedProviders = configStore.getSavedProvidersSet(),
                    primaryKeyMismatchProvider = configStore.getMismatchedDetectedProvider(cfg.primaryProvider),
                    fetchedModels = cached.models,
                    fetchedModelsAtMs = cached.fetchedAtMs,
                    trashEntries = trash,
                    codingMemories = codingMemoryStore.getAll()
                )
            }
            if (cfg.primaryProvider == TaskAiProvider.ANTIGRAVITY_CLI) {
                refreshAgyBridgeStatus()
            }
        }
        // Auto-sync Agy status the instant Built-In Linux Engine becomes reachable on 127.0.0.1:8787
        scope.launch {
            var wasReachable = false
            com.venomai.free.terminal.VenomBridgeService.state.collect { svc ->
                val nowReachable = svc.bridgeReachable
                if (nowReachable && !wasReachable) {
                    _uiState.update { st ->
                        if (!st.agyBridgeStatus.bridgeOnline) {
                            st.copy(
                                agyBridgeStatus = st.agyBridgeStatus.copy(
                                    bridgeOnline = true,
                                    agyInstalled = st.agyBridgeStatus.agyInstalled || svc.hasAgy,
                                    errorMessage = null
                                )
                            )
                        } else st
                    }
                    refreshAgyBridgeStatus()
                }
                wasReachable = nowReachable
            }
        }
    }

    private fun syncKeyStatus(cfg: TaskAgentConfig) {
        _uiState.update {
            it.copy(
                config = cfg,
                hasPrimaryKey = configStore.getProviderApiKey(cfg.primaryProvider).isNotBlank(),
                hasFallbackKey = configStore.getProviderApiKey(cfg.fallbackProvider).isNotBlank() || configStore.getFallbackApiKey().isNotBlank(),
                hasImageKey = configStore.getImageApiKey().isNotBlank(),
                hasVideoKey = configStore.getVideoApiKey().isNotBlank(),
                primaryMaskedKey = configStore.getMaskedProviderKey(cfg.primaryProvider),
                fallbackMaskedKey = configStore.getMaskedProviderKey(cfg.fallbackProvider).ifBlank { TaskAgentConfigStore.maskKey(configStore.getFallbackApiKey()) },
                savedProviders = configStore.getSavedProvidersSet(),
                primaryKeyMismatchProvider = configStore.getMismatchedDetectedProvider(cfg.primaryProvider)
            )
        }
    }

    fun updateConfig(transform: (TaskAgentConfig) -> TaskAgentConfig) {
        val prevCfg = _uiState.value.config
        val prevProvider = prevCfg.primaryProvider
        var updated = transform(prevCfg)
        if (prevProvider != updated.primaryProvider) {
            // Restore saved model for the newly selected provider (empty if never selected — zero hardcoded default)
            val restoredModel = updated.savedModelFor(updated.primaryProvider)
            updated = updated.copy(primaryModel = restoredModel, fastModel = restoredModel)
            val cached = configStore.loadCachedModels(updated.primaryProvider)
            syncKeyStatus(updated)
            _uiState.update {
                it.copy(
                    fetchedModels = cached.models,
                    fetchedModelsAtMs = cached.fetchedAtMs,
                    connectionStatusMessage = null
                )
            }
            if (updated.primaryProvider == TaskAiProvider.ANTIGRAVITY_CLI) {
                refreshAgyBridgeStatus()
            }
        } else {
            if (updated.primaryModel != prevCfg.primaryModel) {
                updated = updated.withSavedModelFor(updated.primaryProvider, updated.primaryModel)
            }
            syncKeyStatus(updated)
        }
        onVerificationChanged()
        providerClient.preferNativeTermuxBridge = updated.preferNativeTermuxBridge
        scope.launch { configStore.saveConfig(updated) }
    }

    fun saveApiKey(slot: String, key: String) {
        var cfg = _uiState.value.config
        when (slot) {
            "primary" -> {
                val detected = if (cfg.primaryProvider != TaskAiProvider.CUSTOM) {
                    TaskAgentConfigStore.detectProviderFromKey(key)
                } else null
                if (detected != null && detected != cfg.primaryProvider) {
                    configStore.saveProviderApiKey(detected, key)
                    val restored = cfg.savedModelFor(detected)
                    val cached = configStore.loadCachedModels(detected)
                    cfg = cfg.copy(
                        primaryProvider = detected,
                        primaryModel = restored,
                        fastModel = restored
                    )
                    scope.launch { configStore.saveConfig(cfg) }
                    _uiState.update {
                        it.copy(
                            fetchedModels = cached.models,
                            fetchedModelsAtMs = cached.fetchedAtMs,
                            connectionStatusMessage = "${detected.displayName} key auto-detected & switched to ${detected.displayName}."
                        )
                    }
                } else {
                    configStore.saveProviderApiKey(cfg.primaryProvider, key)
                }
            }
            "move_primary_to_detected" -> {
                val detected = configStore.getMismatchedDetectedProvider(cfg.primaryProvider)
                if (detected != null && configStore.moveProviderKey(cfg.primaryProvider, detected)) {
                    val restored = cfg.savedModelFor(detected)
                    val cached = configStore.loadCachedModels(detected)
                    cfg = cfg.copy(
                        primaryProvider = detected,
                        primaryModel = restored,
                        fastModel = restored
                    )
                    scope.launch { configStore.saveConfig(cfg) }
                    _uiState.update {
                        it.copy(
                            fetchedModels = cached.models,
                            fetchedModelsAtMs = cached.fetchedAtMs,
                            connectionStatusMessage = "Key moved to ${detected.displayName} successfully."
                        )
                    }
                }
            }
            "clear_primary" -> configStore.clearProviderApiKey(cfg.primaryProvider)
            "fallback" -> {
                configStore.saveProviderApiKey(cfg.fallbackProvider, key)
                configStore.saveFallbackApiKey(key)
            }
            "image" -> configStore.saveImageApiKey(key)
            "video" -> configStore.saveVideoApiKey(key)
        }
        syncKeyStatus(cfg)
    }

    fun setInputMode(mode: TaskInputMode) {
        _uiState.update { it.copy(inputMode = mode) }
    }

    fun clearHistory() {
        val sid = _uiState.value.activeSessionId
        _uiState.update { st ->
            val updatedSessions = st.sessions.map { s ->
                if (s.id == sid) s.copy(messages = emptyList(), updatedAtMs = System.currentTimeMillis()) else s
            }
            st.copy(messages = emptyList(), sessions = updatedSessions, pendingConfirmation = null)
        }
        scope.launch {
            configStore.clearHistory()
            configStore.saveSessions(_uiState.value.sessions)
        }
    }

    fun refreshTrash() {
        scope.launch {
            val list = fileEngine.listTrash()
            _uiState.update { it.copy(trashEntries = list) }
        }
    }

    fun restoreTrash(entryId: String? = null, onDone: (String) -> Unit = {}) {
        scope.launch {
            val res = fileEngine.restoreTrashEntry(entryId)
            val list = fileEngine.listTrash()
            _uiState.update { it.copy(trashEntries = list) }
            onDone(res.message)
        }
    }

    fun emptyTrash(onDone: (String) -> Unit = {}) {
        scope.launch {
            val count = fileEngine.emptyTrash()
            _uiState.update { it.copy(trashEntries = emptyList()) }
            onDone("Safe Trash cleared ($count items removed).")
        }
    }

    fun refreshAgyBridgeStatus(onResult: ((AgyBridgeStatus) -> Unit)? = null) {
        val cfg = _uiState.value.config
        val url = cfg.effectiveBaseUrl(TaskAiProvider.ANTIGRAVITY_CLI)
        _uiState.update { it.copy(isCheckingAgyBridge = true) }
        scope.launch {
            val st = providerClient.fetchAgyBridgeStatus(url)
            val hasSavedSession = AgyAuthPersistenceMirror.hasMirroredAuth(appContext)
            if (st.authenticated) {
                AgyAuthPersistenceMirror.persistFromVault(appContext, st)
                if (st.accountEmail.isNotBlank() || st.accountName.isNotBlank() || st.accountPictureUrl.isNotBlank()) {
                    AgyReferencePreferences.saveProfile(
                        context = appContext,
                        email = st.accountEmail,
                        displayName = st.accountName,
                        pictureUrl = st.accountPictureUrl,
                        plan = st.accountPlan
                    )
                }
            }
            val nextAuthState = AgyAuthPersistenceMirror.resolveSessionAuthState(
                hasSavedSession = hasSavedSession || st.authenticated,
                bridgeOnline = st.bridgeOnline,
                authenticated = st.authenticated,
                errorMessage = st.errorMessage
            )
            var updatedCfg = _uiState.value.config
            if (st.authenticated && st.models.isNotEmpty()) {
                val now = System.currentTimeMillis()
                configStore.saveCachedModels(TaskAiProvider.ANTIGRAVITY_CLI, st.models, now)
                if (updatedCfg.primaryProvider == TaskAiProvider.ANTIGRAVITY_CLI &&
                    (updatedCfg.primaryModel.isBlank() || st.models.none { it.equals(updatedCfg.primaryModel, true) })
                ) {
                    val best = st.models.first()
                    updatedCfg = updatedCfg.withSavedModelFor(TaskAiProvider.ANTIGRAVITY_CLI, best, clearValidationFlag = true)
                    configStore.saveConfig(updatedCfg)
                }
            }
            _uiState.update { state ->
                state.copy(
                    config = updatedCfg,
                    agyBridgeStatus = st,
                    isCheckingAgyBridge = false,
                    isSilentReconnecting = nextAuthState == AgySessionAuthState.BOOTING_WITH_SAVED_SESSION,
                    sessionAuthState = nextAuthState,
                    fetchedModels = if (updatedCfg.primaryProvider == TaskAiProvider.ANTIGRAVITY_CLI && st.models.isNotEmpty()) st.models else state.fetchedModels,
                    connectionStatusMessage = when {
                        nextAuthState == AgySessionAuthState.BOOTING_WITH_SAVED_SESSION -> "Engine starting — restoring saved session..."
                        !st.bridgeOnline -> st.errorMessage ?: "Antigravity CLI bridge offline."
                        !st.authenticated -> "Bridge online (agy ${st.cliVersion}) — Official Google sign-in required."
                        else -> "Connected: Antigravity CLI ${st.cliVersion} (${st.models.size} models synced)"
                    }
                )
            }
            onResult?.invoke(st)
        }
    }

    fun triggerAgyLogin(onOutcome: (authUrl: String, message: String) -> Unit) {
        val url = _uiState.value.config.effectiveBaseUrl(TaskAiProvider.ANTIGRAVITY_CLI)
        val keepAlive = _uiState.value.config.agyKeepAlive24x7
        scope.launch {
            // If Built-In Linux Engine is installed but not yet reachable, start it automatically and wait briefly.
            if (!com.venomai.free.terminal.VenomBridgeService.state.value.bridgeReachable &&
                !providerClient.pingAgyBridge(url)
            ) {
                com.venomai.free.terminal.VenomBridgeService.start(appContext, keepAlive24x7 = keepAlive)
                var ready = false
                repeat(20) {
                    kotlinx.coroutines.delay(500L)
                    if (com.venomai.free.terminal.VenomBridgeService.state.value.bridgeReachable ||
                        providerClient.pingAgyBridge(url)
                    ) {
                        ready = true
                        return@repeat
                    }
                }
                if (ready) {
                    _uiState.update { st ->
                        st.copy(agyBridgeStatus = st.agyBridgeStatus.copy(bridgeOnline = true, errorMessage = null))
                    }
                }
            }
            val res = providerClient.triggerAgyBridgeLogin(url)
            res.fold(
                onSuccess = { (authUrl, msg) ->
                    _uiState.update { it.copy(connectionStatusMessage = msg) }
                    onOutcome(authUrl, msg)
                },
                onFailure = { err ->
                    val msg = "Login trigger failed: ${err.message}"
                    _uiState.update { it.copy(connectionStatusMessage = msg) }
                    onOutcome("", msg)
                }
            )
        }
    }

    fun submitAgyAuthCode(code: String, onDone: (authenticated: Boolean, message: String) -> Unit = { _, _ -> }) {
        val url = _uiState.value.config.effectiveBaseUrl(TaskAiProvider.ANTIGRAVITY_CLI)
        _uiState.update { it.copy(isCheckingAgyBridge = true) }
        scope.launch {
            val res = providerClient.submitAgyAuthCode(url, code)
            res.fold(
                onSuccess = { (st, msg) ->
                    if (st.authenticated) {
                        AgyAuthPersistenceMirror.persistFromVault(appContext, st)
                    }
                    val nextAuthState = AgyAuthPersistenceMirror.resolveSessionAuthState(
                        hasSavedSession = st.authenticated || AgyAuthPersistenceMirror.hasMirroredAuth(appContext),
                        bridgeOnline = st.bridgeOnline,
                        authenticated = st.authenticated,
                        errorMessage = st.errorMessage
                    )
                    var updatedCfg = _uiState.value.config
                    if (st.authenticated && st.models.isNotEmpty()) {
                        val now = System.currentTimeMillis()
                        configStore.saveCachedModels(TaskAiProvider.ANTIGRAVITY_CLI, st.models, now)
                        if (updatedCfg.primaryProvider == TaskAiProvider.ANTIGRAVITY_CLI &&
                            (updatedCfg.primaryModel.isBlank() || st.models.none { it.equals(updatedCfg.primaryModel, true) })
                        ) {
                            updatedCfg = updatedCfg.withSavedModelFor(TaskAiProvider.ANTIGRAVITY_CLI, st.models.first(), clearValidationFlag = true)
                            configStore.saveConfig(updatedCfg)
                        }
                    }
                    _uiState.update { state ->
                        state.copy(
                            config = updatedCfg,
                            agyBridgeStatus = st,
                            isCheckingAgyBridge = false,
                            isSilentReconnecting = false,
                            sessionAuthState = nextAuthState,
                            fetchedModels = if (updatedCfg.primaryProvider == TaskAiProvider.ANTIGRAVITY_CLI && st.models.isNotEmpty()) st.models else state.fetchedModels,
                            connectionStatusMessage = msg
                        )
                    }
                    onDone(st.authenticated, msg)
                },
                onFailure = { err ->
                    val msg = "Token submit failed: ${err.message}"
                    _uiState.update { it.copy(isCheckingAgyBridge = false, connectionStatusMessage = msg) }
                    onDone(false, msg)
                }
            )
        }
    }

    fun logoutAgyBridge(onDone: (String) -> Unit = {}) {
        val url = _uiState.value.config.effectiveBaseUrl(TaskAiProvider.ANTIGRAVITY_CLI)
        scope.launch {
            AgyAuthPersistenceMirror.clearMirror(appContext)
            AgyReferencePreferences.clearProfile(appContext)
            _uiState.update { it.copy(sessionAuthState = AgySessionAuthState.UNAUTHENTICATED, isSilentReconnecting = false) }
            val res = providerClient.logoutAgyBridge(url)
            val msg = res.getOrElse { "Logout failed: ${it.message}" }
            refreshAgyBridgeStatus()
            onDone(msg)
        }
    }

    fun updateAgyCli(onDone: (String) -> Unit = {}) {
        val url = _uiState.value.config.effectiveBaseUrl(TaskAiProvider.ANTIGRAVITY_CLI)
        scope.launch {
            val msg = providerClient.updateAgyCli(url).getOrElse { "Update failed: ${it.message}" }
            refreshAgyBridgeStatus()
            onDone(msg)
        }
    }

    fun refreshAgyExtensions(onDone: (String) -> Unit = {}) {
        val url = _uiState.value.config.effectiveBaseUrl(TaskAiProvider.ANTIGRAVITY_CLI)
        scope.launch {
            val res = providerClient.fetchAgyExtensions(url)
            res.fold(
                onSuccess = { ext ->
                    _uiState.update { st ->
                        st.copy(
                            agyBridgeStatus = st.agyBridgeStatus.copy(
                                agents = ext.agents,
                                mcpServers = ext.mcpServers,
                                plugins = ext.plugins,
                                conversations = ext.conversations
                            )
                        )
                    }
                    onDone("Synced ${ext.agents.size} agents, ${ext.mcpServers.size} MCP, ${ext.plugins.size} plugins, ${ext.conversations.size} sessions.")
                },
                onFailure = { err ->
                    onDone("Extensions sync failed: ${err.message}")
                }
            )
        }
    }

    fun stopActiveTask(onDone: (String) -> Unit = {}) {
        stopSession(_uiState.value.activeSessionId, onDone)
    }

    fun stopSession(sessionId: String, onDone: (String) -> Unit = {}) {
        val url = _uiState.value.config.effectiveBaseUrl(TaskAiProvider.ANTIGRAVITY_CLI)
        sessionJobsMap.remove(sessionId)?.cancel()
        sessionLiveStepsMap.remove(sessionId)
        multiSessionController.finishAndRemove(sessionId)
        _uiState.update { st ->
            val nextRunning = st.runningSessionIds - sessionId
            val nextStarts = st.runningSessionStartMs - sessionId
            val nextLabels = st.runningSessionStepLabels - sessionId
            val isActive = st.activeSessionId == sessionId
            st.copy(
                runningSessionIds = nextRunning,
                runningSessionStartMs = nextStarts,
                runningSessionStepLabels = nextLabels,
                isRunning = if (isActive) false else (st.activeSessionId in nextRunning),
                activeStepLabel = if (isActive) null else st.activeStepLabel,
                liveWorkSteps = if (isActive) emptyList() else st.liveWorkSteps,
                streamingPreviewText = if (isActive) "" else st.streamingPreviewText,
                messages = if (isActive && st.messages.isNotEmpty()) {
                    val lastIdx = st.messages.lastIndex
                    if (st.messages[lastIdx].role == TaskMessageRole.USER) {
                        st.messages.toMutableList().apply {
                            this[lastIdx] = this[lastIdx].copy(isCancelled = true)
                        }
                    } else st.messages
                } else st.messages
            )
        }
        scope.launch {
            val res = providerClient.stopAgyStream(url, sessionId)
            onDone(res.getOrElse { "Stopped session." })
        }
    }

    fun createNewSession(
        workspaceDir: String = "",
        modelId: String = "",
        effort: String = ""
    ): String {
        val newId = UUID.randomUUID().toString()
        val count = _uiState.value.sessions.size + 1
        val rec = AgySessionRecord(
            id = newId,
            title = "New Chat $count",
            workspaceDir = workspaceDir.trim(),
            modelId = modelId.trim(),
            effort = effort.trim()
        )
        _uiState.update { st ->
            st.copy(
                sessions = listOf(rec) + st.sessions,
                activeSessionId = newId,
                messages = emptyList(),
                isRunning = false,
                activeStepLabel = null,
                liveWorkSteps = emptyList(),
                streamingPreviewText = ""
            )
        }
        configStore.saveActiveSessionId(newId)
        scope.launch { configStore.saveSessions(_uiState.value.sessions) }
        return newId
    }

    fun switchSession(sessionId: String) {
        val target = _uiState.value.sessions.firstOrNull { it.id == sessionId } ?: return
        val rt = multiSessionController.runtimeFor(sessionId)
        if (multiSessionController.completionAlertFlow.value?.sessionId == sessionId) {
            multiSessionController.dismissCompletionAlert()
        }
        _uiState.update { st ->
            val runningNow = sessionId in st.runningSessionIds
            st.copy(
                activeSessionId = sessionId,
                messages = target.messages,
                isRunning = runningNow,
                activeStepLabel = if (runningNow) (rt?.activeStepLabel ?: st.runningSessionStepLabels[sessionId]) else null,
                liveWorkSteps = if (runningNow) (rt?.liveSteps ?: sessionLiveStepsMap[sessionId].orEmpty()) else emptyList(),
                streamingPreviewText = if (runningNow) (rt?.streamingPreview.orEmpty()) else ""
            )
        }
        configStore.saveActiveSessionId(sessionId)
    }

    fun renameSession(sessionId: String, newTitle: String) {
        val clean = newTitle.trim().take(48)
        if (clean.isBlank()) return
        _uiState.update { st ->
            st.copy(
                sessions = st.sessions.map { s ->
                    if (s.id == sessionId) s.copy(title = clean, updatedAtMs = System.currentTimeMillis()) else s
                }
            )
        }
        scope.launch { configStore.saveSessions(_uiState.value.sessions) }
    }

    fun togglePinSession(sessionId: String) {
        _uiState.update { st ->
            st.copy(
                sessions = st.sessions.map { s ->
                    if (s.id == sessionId) s.copy(pinned = !s.pinned) else s
                }
            )
        }
        scope.launch { configStore.saveSessions(_uiState.value.sessions) }
    }

    fun toggleArchiveSession(sessionId: String) {
        _uiState.update { st ->
            st.copy(
                sessions = st.sessions.map { s ->
                    if (s.id == sessionId) s.copy(archived = !s.archived, pinned = if (!s.archived) false else s.pinned) else s
                }
            )
        }
        scope.launch { configStore.saveSessions(_uiState.value.sessions) }
    }

    fun deleteSession(sessionId: String) {
        if (sessionId in _uiState.value.runningSessionIds) {
            stopSession(sessionId)
        }
        var nextActiveId = ""
        _uiState.update { st ->
            val remaining = st.sessions.filterNot { it.id == sessionId }
            val finalSessions = remaining.ifEmpty {
                listOf(AgySessionRecord(id = UUID.randomUUID().toString(), title = "New Chat 1"))
            }
            val nextActive = if (st.activeSessionId == sessionId) finalSessions.first() else (finalSessions.firstOrNull { it.id == st.activeSessionId } ?: finalSessions.first())
            nextActiveId = nextActive.id
            val runningNow = nextActive.id in st.runningSessionIds
            st.copy(
                sessions = finalSessions,
                activeSessionId = nextActive.id,
                messages = nextActive.messages,
                isRunning = runningNow,
                activeStepLabel = if (runningNow) st.runningSessionStepLabels[nextActive.id] else null,
                liveWorkSteps = if (runningNow) sessionLiveStepsMap[nextActive.id].orEmpty() else emptyList(),
                streamingPreviewText = ""
            )
        }
        if (nextActiveId.isNotBlank()) configStore.saveActiveSessionId(nextActiveId)
        scope.launch { configStore.saveSessions(_uiState.value.sessions) }
    }

    fun deleteMessage(messageId: String) {
        val activeId = _uiState.value.activeSessionId
        _uiState.update { st ->
            val nextSessions = st.sessions.map { s ->
                if (s.id != activeId) s
                else s.copy(
                    messages = s.messages.filterNot { it.id == messageId },
                    updatedAtMs = System.currentTimeMillis()
                )
            }
            val nextMessages = nextSessions.firstOrNull { it.id == activeId }?.messages
                ?: st.messages.filterNot { it.id == messageId }
            st.copy(sessions = nextSessions, messages = nextMessages)
        }
        scope.launch { configStore.saveSessions(_uiState.value.sessions) }
    }

    fun editMessage(messageId: String, newText: String) {
        val clean = newText.trim()
        if (clean.isEmpty()) return
        val activeId = _uiState.value.activeSessionId
        _uiState.update { st ->
            val nextSessions = st.sessions.map { s ->
                if (s.id != activeId) s
                else s.copy(
                    messages = s.messages.map { m -> if (m.id == messageId) m.copy(text = clean) else m },
                    updatedAtMs = System.currentTimeMillis()
                )
            }
            val nextMessages = nextSessions.firstOrNull { it.id == activeId }?.messages
                ?: st.messages.map { m -> if (m.id == messageId) m.copy(text = clean) else m }
            st.copy(sessions = nextSessions, messages = nextMessages)
        }
        scope.launch { configStore.saveSessions(_uiState.value.sessions) }
    }

    fun updateSessionWorkspace(sessionId: String, workspaceDir: String) {
        _uiState.update { st ->
            st.copy(
                sessions = st.sessions.map { s ->
                    if (s.id == sessionId) s.copy(workspaceDir = workspaceDir.trim(), updatedAtMs = System.currentTimeMillis()) else s
                }
            )
        }
        scope.launch { configStore.saveSessions(_uiState.value.sessions) }
    }

    fun updateSessionModel(sessionId: String, modelId: String, effort: String = "") {
        _uiState.update { st ->
            st.copy(
                sessions = st.sessions.map { s ->
                    if (s.id == sessionId) s.copy(
                        modelId = modelId.trim(),
                        effort = effort.trim(),
                        updatedAtMs = System.currentTimeMillis()
                    ) else s
                }
            )
        }
        scope.launch { configStore.saveSessions(_uiState.value.sessions) }
    }

    fun readFileAndDiff(filePath: String, onResult: (Result<TaskProviderClient.FileCodeDiffResult>) -> Unit) {
        val url = _uiState.value.config.effectiveBaseUrl(TaskAiProvider.ANTIGRAVITY_CLI)
        scope.launch {
            val res = providerClient.readWorkspaceFileWithDiff(url, filePath)
            onResult(res)
        }
    }

    @Volatile
    private var forceFreshNextAgySession: Boolean = false
    private val poisonedAgySessionIds = java.util.Collections.synchronizedSet(mutableSetOf<String>())

    fun startFreshAgySession(onDone: (String) -> Unit = {}) {
        forceFreshNextAgySession = true
        poisonedAgySessionIds.clear()
        clearHistory()
        updateConfig { it.copy(agyContinueSession = false) }
        onDone("Started a fresh Agy coding session.")
    }

    fun cleanAgyConversations(onDone: (String) -> Unit = {}) {
        val url = _uiState.value.config.effectiveBaseUrl(TaskAiProvider.ANTIGRAVITY_CLI)
        scope.launch {
            val msg = providerClient.cleanAgyConversations(url).getOrElse { "Clean failed: ${it.message}" }
            refreshAgyBridgeStatus()
            onDone(msg)
        }
    }

    fun addAgyMcpServer(name: String, target: String, onDone: (String) -> Unit = {}) {
        val url = _uiState.value.config.effectiveBaseUrl(TaskAiProvider.ANTIGRAVITY_CLI)
        scope.launch {
            val msg = providerClient.addAgyMcpServer(url, name, target).getOrElse { "MCP add failed: ${it.message}" }
            refreshAgyBridgeStatus()
            onDone(msg)
        }
    }

    fun removeAgyMcpServer(name: String, onDone: (String) -> Unit = {}) {
        val url = _uiState.value.config.effectiveBaseUrl(TaskAiProvider.ANTIGRAVITY_CLI)
        scope.launch {
            val msg = providerClient.removeAgyMcpServer(url, name).getOrElse { "MCP remove failed: ${it.message}" }
            refreshAgyBridgeStatus()
            onDone(msg)
        }
    }

    fun installAgyPlugin(name: String, onDone: (String) -> Unit = {}) {
        val url = _uiState.value.config.effectiveBaseUrl(TaskAiProvider.ANTIGRAVITY_CLI)
        scope.launch {
            val msg = providerClient.installAgyPlugin(url, name).getOrElse { "Plugin install failed: ${it.message}" }
            refreshAgyBridgeStatus()
            onDone(msg)
        }
    }

    fun removeAgyPlugin(name: String, onDone: (String) -> Unit = {}) {
        val url = _uiState.value.config.effectiveBaseUrl(TaskAiProvider.ANTIGRAVITY_CLI)
        scope.launch {
            val msg = providerClient.removeAgyPlugin(url, name).getOrElse { "Plugin remove failed: ${it.message}" }
            refreshAgyBridgeStatus()
            onDone(msg)
        }
    }

    fun stopLocalhostPreview(onDone: (String) -> Unit = {}) {
        val url = _uiState.value.config.effectiveBaseUrl(TaskAiProvider.ANTIGRAVITY_CLI)
        scope.launch {
            val msg = providerClient.stopAgyPreviewServer(url).getOrElse { "Stop failed: ${it.message}" }
            onDone(msg)
        }
    }

    private fun ensureLinuxBridgeOnDemand() {
        if (com.venomai.free.terminal.VenomLinuxEnvManager.isInstalled(appContext) &&
            !com.venomai.free.terminal.VenomBridgeService.state.value.serviceRunning
        ) {
            com.venomai.free.terminal.VenomBridgeService.start(appContext, keepAlive24x7 = false)
        }
    }

    fun runAgyCliCommand(command: String, onDone: (String) -> Unit = {}) {
        ensureLinuxBridgeOnDemand()
        val url = _uiState.value.config.effectiveBaseUrl(TaskAiProvider.ANTIGRAVITY_CLI)
        scope.launch {
            val out = providerClient.runAgyCliCommand(url, command).getOrElse { "Command error: ${it.message}" }
            onDone(out)
        }
    }

        fun setBridgeKeepAlive24x7(enabled: Boolean) {
        updateConfig { it.copy(agyKeepAlive24x7 = enabled) }
        if (enabled) {
            com.venomai.free.terminal.VenomBridgeService.start(appContext, keepAlive24x7 = true)
        } else {
            com.venomai.free.terminal.VenomBridgeService.stop(appContext)
        }
    }

    fun startOrRestartBridgeService() {
        val keep = _uiState.value.config.agyKeepAlive24x7
        com.venomai.free.terminal.VenomBridgeService.restart(appContext, keepAlive24x7 = keep)
        scope.launch {
            delay(2500)
            refreshAgyBridgeStatus()
        }
    }

        fun addCodingMemoryNote(scopeName: String, category: String, content: String) {
        val updated = codingMemoryStore.addNote(scopeName, category, content)
        _uiState.update { it.copy(codingMemories = updated) }
    }

    fun setWebSearchMode(mode: AgyWebSearchMode) {
        updateConfig { it.copy(webSearchMode = mode) }
    }

    fun forkSessionFromMessage(messageId: String): String {
        val cur = _uiState.value
        val cutIdx = cur.messages.indexOfFirst { it.id == messageId }
        val forkedMessages = if (cutIdx >= 0) cur.messages.take(cutIdx + 1) else cur.messages
        val baseTitle = cur.sessions.firstOrNull { it.id == cur.activeSessionId }?.title.orEmpty().ifBlank { "Chat" }
        val newId = UUID.randomUUID().toString()
        val rec = AgySessionRecord(
            id = newId,
            title = "Fork: $baseTitle".take(42),
            messages = forkedMessages
        )
        _uiState.update { st ->
            st.copy(
                sessions = listOf(rec) + st.sessions,
                activeSessionId = newId,
                messages = forkedMessages,
                isRunning = false,
                activeStepLabel = null,
                liveWorkSteps = emptyList(),
                streamingPreviewText = ""
            )
        }
        return newId
    }

    @Volatile
    private var silentReconnectJob: kotlinx.coroutines.Job? = null

    /**
     * Checks local Auth Vault cache off the Main thread, explicitly ensures the Built-In Linux
     * Engine / :8787 bridge is started, polls with bounded backoff (~20s max), triggers 1 clean
     * auto-restart if needed, and transitions cleanly to AUTHENTICATED, EXPIRED/UNAUTHENTICATED,
     * or Reconnect Failed (Retry/Logs pill) — NEVER spins infinitely!
     */
    fun silentRestoreAndRefreshAgyAuth(manualRetry: Boolean = false) {
        if (!manualRetry && silentReconnectJob?.isActive == true) return
        silentReconnectJob?.cancel()
        val url = _uiState.value.config.effectiveBaseUrl(TaskAiProvider.ANTIGRAVITY_CLI)
        val keepAlive = _uiState.value.config.agyKeepAlive24x7
        silentReconnectJob = scope.launch(kotlinx.coroutines.Dispatchers.IO) {
            // 1. Silently restore PRoot vault + /root/.gemini + /root/.local from filesDir/agy_auth_vault + EncryptedSharedPreferences
            val restoredFromMirror = AgyAuthPersistenceMirror.restoreIfMissingOrStale(appContext)
            val vaultDir = com.venomai.free.terminal.VenomLinuxEnvManager.getAuthVaultDir(appContext)
            val hasSavedSession = restoredFromMirror || AgyAuthPersistenceMirror.hasMirroredAuth(appContext) || runCatching {
                vaultDir.exists() && (vaultDir.walkTopDown().maxDepth(4).any { it.isFile && it.length() > 16L })
            }.getOrDefault(false)

            if (hasSavedSession && !_uiState.value.agyBridgeStatus.authenticated) {
                _uiState.update {
                    it.copy(
                        isSilentReconnecting = true,
                        reconnectFailed = false,
                        reconnectFailureReason = "",
                        sessionAuthState = AgySessionAuthState.BOOTING_WITH_SAVED_SESSION
                    )
                }
            }

            // 2. Bounded poll + automatic start + 1 clean restart on hang/timeout
            val outcome = AgyAuthPersistenceMirror.runBoundedReconnect(
                hasSavedSession = hasSavedSession,
                ensureBridgeStarted = {
                    val isInstalled = com.venomai.free.terminal.VenomLinuxEnvManager.isInstalled(appContext)
                    val reachable = com.venomai.free.terminal.VenomBridgeService.state.value.bridgeReachable
                    if (isInstalled && !reachable) {
                        com.venomai.free.terminal.VenomBridgeService.recordExternalLog(
                            "Auto-starting Built-In Linux Engine for saved session..."
                        )
                        com.venomai.free.terminal.VenomBridgeService.start(appContext, keepAlive24x7 = keepAlive)
                    } else if (!isInstalled) {
                        com.venomai.free.terminal.VenomBridgeService.recordExternalLog(
                            "Engine boot skipped: RootFS/PRoot environment not installed."
                        )
                    }
                },
                restartBridge = {
                    val isInstalled = com.venomai.free.terminal.VenomLinuxEnvManager.isInstalled(appContext)
                    if (isInstalled) {
                        com.venomai.free.terminal.VenomBridgeService.recordExternalLog(
                            "Bridge timed out during reconnect — triggering 1 clean auto-restart..."
                        )
                        com.venomai.free.terminal.VenomBridgeService.restart(appContext, keepAlive24x7 = keepAlive)
                    }
                },
                probeStatus = {
                    providerClient.fetchAgyBridgeStatus(url)
                }
            )

            val st = outcome.lastStatus
            if (st.authenticated) {
                AgyAuthPersistenceMirror.persistFromVault(appContext, st)
                if (st.accountEmail.isNotBlank() || st.accountName.isNotBlank() || st.accountPictureUrl.isNotBlank()) {
                    AgyReferencePreferences.saveProfile(
                        context = appContext,
                        email = st.accountEmail,
                        displayName = st.accountName,
                        pictureUrl = st.accountPictureUrl,
                        plan = st.accountPlan
                    )
                }
            }
            if (outcome.reconnectFailed) {
                com.venomai.free.terminal.VenomBridgeService.recordExternalLog(
                    "Reconnect failed after auto-restart: ${outcome.failureReason}"
                )
            }

            var updatedCfg = _uiState.value.config
            if (st.authenticated && st.models.isNotEmpty()) {
                val now = System.currentTimeMillis()
                configStore.saveCachedModels(TaskAiProvider.ANTIGRAVITY_CLI, st.models, now)
                if (updatedCfg.primaryProvider == TaskAiProvider.ANTIGRAVITY_CLI &&
                    (updatedCfg.primaryModel.isBlank() || st.models.none { it.equals(updatedCfg.primaryModel, true) })
                ) {
                    updatedCfg = updatedCfg.withSavedModelFor(TaskAiProvider.ANTIGRAVITY_CLI, st.models.first(), clearValidationFlag = true)
                    configStore.saveConfig(updatedCfg)
                }
            }
            _uiState.update { state ->
                state.copy(
                    config = updatedCfg,
                    agyBridgeStatus = st,
                    isSilentReconnecting = false,
                    reconnectFailed = outcome.reconnectFailed,
                    reconnectFailureReason = outcome.failureReason,
                    sessionAuthState = outcome.finalState,
                    isCheckingAgyBridge = false,
                    lastErrorLog = if (outcome.failureReason.isNotBlank()) outcome.failureReason else state.lastErrorLog,
                    fetchedModels = if (updatedCfg.primaryProvider == TaskAiProvider.ANTIGRAVITY_CLI && st.models.isNotEmpty()) st.models else state.fetchedModels
                )
            }
        }
    }

    fun deleteCodingMemoryNote(id: String) {
        val updated = codingMemoryStore.deleteNote(id)
        _uiState.update { it.copy(codingMemories = updated) }
    }

    fun clearCodingMemory() {
        val updated = codingMemoryStore.clearAll()
        _uiState.update { it.copy(codingMemories = updated) }
    }

    fun fetchModelsForPrimary() {
        val cfg = _uiState.value.config
        if (cfg.primaryProvider == TaskAiProvider.ANTIGRAVITY_CLI) {
            refreshAgyBridgeStatus()
            return
        }
        val apiKey = resolvePrimaryKey(cfg)
        _uiState.update { it.copy(isFetchingModels = true, connectionStatusMessage = null) }
        scope.launch {
            val result = providerClient.fetchLiveModels(cfg.primaryProvider, apiKey, cfg.customBaseUrl)
            result.fold(
                onSuccess = { models ->
                    val now = System.currentTimeMillis()
                    configStore.saveCachedModels(cfg.primaryProvider, models, now)
                    val latestCfg = _uiState.value.config
                    val currentModel = latestCfg.primaryModel.trim()
                    val isCurrentValid = currentModel.isNotBlank() &&
                        models.any { it.equals(currentModel, ignoreCase = true) }

                    var finalCfg = latestCfg
                    var statusMsg = "Fetched ${models.size} chat models from ${cfg.primaryProvider.displayName}."

                    if (models.isNotEmpty() && !isCurrentValid) {
                        val best = TaskProviderClient.pickBestChatModel(models)
                        if (best != null) {
                            finalCfg = latestCfg.withSavedModelFor(cfg.primaryProvider, best, clearValidationFlag = true)
                            configStore.saveConfig(finalCfg)
                            statusMsg = if (currentModel.isNotBlank()) {
                                "Model $currentModel is not available on your key — switched to $best."
                            } else {
                                "Fetched ${models.size} chat models — selected $best."
                            }
                        }
                    } else if (isCurrentValid && cfg.primaryProvider.name in latestCfg.needsValidationProviders) {
                        finalCfg = latestCfg.withSavedModelFor(cfg.primaryProvider, currentModel, clearValidationFlag = true)
                        configStore.saveConfig(finalCfg)
                    }

                    _uiState.update { state ->
                        state.copy(
                            config = finalCfg,
                            isFetchingModels = false,
                            fetchedModels = models,
                            fetchedModelsAtMs = now,
                            connectionStatusMessage = statusMsg
                        )
                    }
                },
                onFailure = { err ->
                    _uiState.update { state ->
                        state.copy(
                            isFetchingModels = false,
                            connectionStatusMessage = "Fetch failed: ${err.message}"
                        )
                    }
                }
            )
        }
    }

    fun testPrimaryConnection() {
        val cfg = _uiState.value.config
        if (cfg.primaryProvider == TaskAiProvider.ANTIGRAVITY_CLI) {
            refreshAgyBridgeStatus()
            return
        }
        val apiKey = resolvePrimaryKey(cfg)
        _uiState.update { it.copy(isTestingConnection = true, connectionStatusMessage = null) }
        scope.launch {
            val outcome = providerClient.testConnectionWithAutoHeal(
                provider = cfg.primaryProvider,
                apiKey = apiKey,
                modelId = cfg.primaryModel.trim(),
                baseUrl = cfg.effectiveBaseUrl(cfg.primaryProvider)
            )
            var finalCfg = _uiState.value.config
            val now = System.currentTimeMillis()
            if (outcome.refreshedModels != null) {
                configStore.saveCachedModels(cfg.primaryProvider, outcome.refreshedModels, now)
            }
            if (outcome.healedModelId != null) {
                finalCfg = finalCfg.withSavedModelFor(cfg.primaryProvider, outcome.healedModelId, clearValidationFlag = true)
                configStore.saveConfig(finalCfg)
            } else if (outcome.success && cfg.primaryProvider.name in finalCfg.needsValidationProviders) {
                finalCfg = finalCfg.withSavedModelFor(cfg.primaryProvider, finalCfg.primaryModel, clearValidationFlag = true)
                configStore.saveConfig(finalCfg)
            }
            if (outcome.success && apiKey.isNotBlank()) {
                val verifiedRecord = com.venomai.free.security.ApiKeyVerificationRecord(
                    providerId = cfg.primaryProvider.name,
                    baseUrl = finalCfg.effectiveBaseUrl(cfg.primaryProvider),
                    modelId = finalCfg.primaryModel.trim(),
                    keyFingerprint = com.venomai.free.security.ApiKeyFingerprinter.sha256Hex(apiKey),
                    validated = true,
                    validatedAt = now,
                    lastFailureReason = ""
                )
                configStore.saveProviderVerificationRecord(cfg.primaryProvider, verifiedRecord)
            } else {
                configStore.clearProviderVerificationRecord(cfg.primaryProvider, outcome.message)
            }
            onVerificationChanged()
            _uiState.update { state ->
                state.copy(
                    config = finalCfg,
                    isTestingConnection = false,
                    fetchedModels = outcome.refreshedModels ?: state.fetchedModels,
                    fetchedModelsAtMs = if (outcome.refreshedModels != null) now else state.fetchedModelsAtMs,
                    connectionStatusMessage = outcome.message
                )
            }
        }
    }

    // ─── BYOK PLAN GATING ────────────────────────────────────────────────────────

    private fun canUseAdvancedFeature(needsKeySlot: String = "primary"): Pair<Boolean, String?> {
        if (isPaidPlanProvider()) return true to null
        if (isByokVerifiedProvider()) return true to null
        return false to "Linux Sandbox file builder PRO/MAX/ADMIN plans mein unlocked hai — ya Settings -> AI Configuration mein apni valid API key verify karein."
    }

    private fun resolvePrimaryKey(cfg: TaskAgentConfig): String {
        val custom = configStore.getProviderApiKey(cfg.primaryProvider)
        if (custom.isNotBlank()) return custom
        return if (cfg.primaryProvider == TaskAiProvider.GEMINI) fallbackGeminiKeyProvider() else ""
    }

    private fun resolveFallbackKey(cfg: TaskAgentConfig): String {
        val specific = configStore.getProviderApiKey(cfg.fallbackProvider)
        if (specific.isNotBlank()) return specific
        val custom = configStore.getFallbackApiKey()
        if (custom.isNotBlank()) return custom
        return if (cfg.fallbackProvider == TaskAiProvider.GEMINI) fallbackGeminiKeyProvider() else ""
    }

    private fun resolveImageKey(cfg: TaskAgentConfig): String {
        configStore.getImageApiKey().takeIf { it.isNotBlank() }?.let { return it }
        return when (cfg.imageProvider) {
            ImageGenProvider.GEMINI_IMAGEN -> configStore.getProviderApiKey(TaskAiProvider.GEMINI).ifBlank { fallbackGeminiKeyProvider() }
            ImageGenProvider.OPENROUTER_IMAGE -> configStore.getProviderApiKey(TaskAiProvider.OPENROUTER)
            ImageGenProvider.OPENAI_DALLE -> configStore.getProviderApiKey(TaskAiProvider.OPENAI)
            ImageGenProvider.CUSTOM_IMAGE -> configStore.getProviderApiKey(TaskAiProvider.CUSTOM)
        }
    }

    private fun resolveVideoKey(cfg: TaskAgentConfig): String {
        configStore.getVideoApiKey().takeIf { it.isNotBlank() }?.let { return it }
        return when (cfg.videoProvider) {
            VideoGenProvider.GOOGLE_VEO_FLOW -> configStore.getProviderApiKey(TaskAiProvider.GEMINI).ifBlank { fallbackGeminiKeyProvider() }
            VideoGenProvider.CUSTOM_VIDEO_API -> configStore.getProviderApiKey(TaskAiProvider.CUSTOM)
        }
    }

    fun fetchImageModels() {
        val cfg = _uiState.value.config
        val apiKey = resolveImageKey(cfg)
        _uiState.update { it.copy(isFetchingImageModels = true, mediaStatusMessage = null) }
        scope.launch {
            val res = providerClient.fetchLiveImageModels(cfg.imageProvider, apiKey, cfg.customImageBaseUrl)
            res.fold(
                onSuccess = { models ->
                    val latest = _uiState.value.config
                    val cur = latest.imageModel.trim()
                    val valid = cur.isNotBlank() && models.any { it.equals(cur, ignoreCase = true) }
                    val updatedCfg = if (models.isNotEmpty() && !valid) {
                        latest.copy(imageModel = models.first()).also { configStore.saveConfig(it) }
                    } else latest
                    val msg = when {
                        models.isEmpty() -> "No image models found on this key."
                        !valid && cur.isNotBlank() -> "Image model $cur unavailable — switched to ${models.first()}."
                        !valid -> "Fetched ${models.size} image models — selected ${models.first()}."
                        else -> "Fetched ${models.size} live image models."
                    }
                    _uiState.update {
                        it.copy(
                            config = updatedCfg,
                            isFetchingImageModels = false,
                            fetchedImageModels = models,
                            mediaStatusMessage = msg
                        )
                    }
                },
                onFailure = { err ->
                    _uiState.update {
                        it.copy(
                            isFetchingImageModels = false,
                            mediaStatusMessage = "Image model fetch failed: ${err.message}"
                        )
                    }
                }
            )
        }
    }

    fun fetchVideoModels() {
        val cfg = _uiState.value.config
        val apiKey = resolveVideoKey(cfg)
        _uiState.update { it.copy(isFetchingVideoModels = true, mediaStatusMessage = null) }
        scope.launch {
            val res = providerClient.fetchLiveVideoModels(cfg.videoProvider, apiKey)
            res.fold(
                onSuccess = { models ->
                    val latest = _uiState.value.config
                    val cur = latest.videoModel.trim()
                    val valid = cur.isNotBlank() && models.any { it.equals(cur, ignoreCase = true) }
                    val updatedCfg = if (models.isNotEmpty() && !valid) {
                        latest.copy(videoModel = models.first()).also { configStore.saveConfig(it) }
                    } else latest
                    _uiState.update {
                        it.copy(
                            config = updatedCfg,
                            isFetchingVideoModels = false,
                            fetchedVideoModels = models,
                            mediaStatusMessage = if (models.isEmpty()) "No video models found on this key." else "Fetched ${models.size} live video models."
                        )
                    }
                },
                onFailure = { err ->
                    _uiState.update {
                        it.copy(
                            isFetchingVideoModels = false,
                            mediaStatusMessage = "Video model fetch failed: ${err.message}"
                        )
                    }
                }
            )
        }
    }

    // ─── MAIN SUBMISSION ENTRYPOINT ──────────────────────────────────────────────

    fun submitUserPrompt(
        prompt: String,
        attachments: List<ChatAttachment> = emptyList(),
        fromGeminiLive: Boolean = false
    ) {
        val cleanPrompt = prompt.trim()
        if (cleanPrompt.isBlank() && attachments.isEmpty()) return

        val mode = if (fromGeminiLive) TaskInputMode.ASK_OR_TASK else _uiState.value.inputMode
        val targetSid = _uiState.value.activeSessionId
        val job = scope.launch {
            executePromptSuspend(cleanPrompt, attachments, mode, fromGeminiLive, targetSid)
        }
        sessionJobsMap[targetSid] = job
    }

    /**
     * Launches a voice-triggered task/image/video asynchronously in a dedicated background session
     * so Gemini Live's tool call returns STARTED in <1s and NEVER hits AIToolOrchestrator timeout.
     */
    fun launchPromptFromVoiceAsync(
        prompt: String,
        mode: TaskInputMode
    ): String {
        val cleanPrompt = prompt.trim()
        val normKey = "${mode.name}:${cleanPrompt.lowercase()}"
        val nowMs = System.currentTimeMillis()
        val prevMs = recentVoicePromptMap[normKey] ?: 0L
        if (nowMs - prevMs < 8_000L) {
            return "STARTED_ALREADY: Ye request abhi launch ho chuki hai. Live progress updates milte rahenge."
        }
        recentVoicePromptMap[normKey] = nowMs

        // If another task is already running in the active session, open a fresh parallel session (up to max 3).
        val st = _uiState.value
        val activeBusy = st.activeSessionId in st.runningSessionIds
        if (activeBusy && st.runningSessionIds.size < 3) {
            createNewSession()
        }

        val startAck = when (mode) {
            TaskInputMode.GENERATE_IMAGE -> "STARTED: Haan, image bana rahi hoon — jaise hi ready hogi ya koi naya step hoga, turant bataungi."
            TaskInputMode.GENERATE_VIDEO -> "STARTED: Haan, video bana rahi hoon — live updates deti rahungi."
            else -> "STARTED: Haan, kaam shuru kar diya hai — real progress updates aur final result turant bataungi."
        }
        lastVoiceMilestoneKeyMap.remove(_uiState.value.activeSessionId)

        scope.launch {
            try {
                executePromptSuspend(cleanPrompt, emptyList(), mode, fromGeminiLive = true)
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                val errMsg = e.localizedMessage?.take(180) ?: "unexpected error"
                onLiveInspectorMessage("Ye kaam fail ho gaya: $errMsg. Retry karoon?")
            }
        }
        return startAck
    }

    private fun stripMarkdownForVoiceAndTranscript(raw: String): String {
        return raw
            .replace(Regex("\\[([^\\]]+)]\\([^)]+\\)"), "$1")
            .replace(Regex("file:///\\S+"), "")
            .replace(Regex("\\*\\*|__|`|\\*"), "")
            .replace(Regex("(?m)^#{1,6}\\s+"), "")
            .replace(Regex("(?im)^generating\\b[^\\n]*\\n+"), "")
            .replace(Regex("[ \\t]{2,}"), " ")
            .replace(Regex("\\n{2,}"), "\n")
            .trim()
    }

    suspend fun executePromptSuspend(
        prompt: String,
        attachments: List<ChatAttachment> = emptyList(),
        mode: TaskInputMode = TaskInputMode.ASK_OR_TASK,
        fromGeminiLive: Boolean = false,
        targetSessionId: String = _uiState.value.activeSessionId
    ): String {
        val cfg = _uiState.value.config
        val userArtifacts = attachments.mapNotNull { att ->
            val path = att.localFilePath ?: return@mapNotNull null
            val mediaType = when {
                att.isImage -> TaskMediaType.IMAGE
                att.mimeType.contains("pdf", ignoreCase = true) -> TaskMediaType.PDF
                att.mimeType.startsWith("video/") -> TaskMediaType.VIDEO
                else -> TaskMediaType.FILE
            }
            TaskMediaArtifact(
                id = UUID.randomUUID().toString(),
                displayName = att.displayName,
                localPath = path,
                mimeType = att.mimeType,
                mediaType = mediaType,
                sizeBytes = File(path).takeIf { it.exists() }?.length() ?: 0L,
                isUserUploaded = true
            )
        }

        appendMessageToSession(
            targetSessionId,
            TaskChatMessage(
                id = UUID.randomUUID().toString(),
                role = TaskMessageRole.USER,
                text = prompt.ifBlank { "Analyze attached file(s)" },
                providerLabel = if (fromGeminiLive) "Dispatched by Gemini Live" else null,
                artifacts = userArtifacts
            )
        )

        // Reset mode after submission so user returns smoothly to default Ask/Task
        if (!fromGeminiLive && mode != TaskInputMode.ASK_OR_TASK) {
            _uiState.update { it.copy(inputMode = TaskInputMode.ASK_OR_TASK) }
        }

        return when {
            mode == TaskInputMode.GENERATE_IMAGE || (mode == TaskInputMode.ASK_OR_TASK && attachments.isEmpty() && isImageGenerationPrompt(prompt)) ->
                runAgyImageGeneration(cfg, prompt, fromGeminiLive, targetSessionId)
            mode == TaskInputMode.GENERATE_VIDEO -> runVideoGeneration(cfg, prompt, fromGeminiLive)
            else -> runMultiStepTaskAgent(cfg, prompt, attachments, fromGeminiLive, targetSessionId)
        }
    }

    private suspend fun runAgyImageGeneration(
        cfg: TaskAgentConfig,
        prompt: String,
        fromGeminiLive: Boolean,
        targetSessionId: String
    ): String {
        val workspaceDir = _uiState.value.sessions.firstOrNull { it.id == targetSessionId }?.workspaceDir?.takeIf { it.isNotBlank() }
            ?: if (cfg.codingWorkspaceMode == "CUSTOM" && cfg.customCodingWorkspacePath.isNotBlank()) cfg.customCodingWorkspacePath.trim()
            else com.venomai.free.terminal.VenomLinuxSandbox.getBigWorkspaceRoot(appContext).absolutePath
        // STRICTLY Antigravity CLI only — NEVER call the Gemini Live / Voice API key!
        // Venom Android app copies the generated file from PRoot brain/ to host filesDir/agy_generated_images/.
        val agyPrompt = buildString {
            append("Generate an image strictly using Antigravity CLI's native image-generator / generate_image tool for this request:\n")
            append(prompt.trim())
            append("\n\nRULES:\n")
            append("- Wait until the image file is completely written to disk (do NOT reply early right after launching a background subagent).\n")
            append("- Do NOT waste tool calls copying the file to other folders; just reply with the exact saved image file path and a 1-line description.\n")
            append("- If image generation fails (e.g., server unavailable or 503 capacity error), state the exact error clearly without pretending the image is ready.")
        }
        return runMultiStepTaskAgent(
            cfg = cfg,
            prompt = agyPrompt,
            attachments = emptyList(),
            fromGeminiLive = fromGeminiLive,
            targetSessionId = targetSessionId,
            explicitImagePrompt = prompt.trim()
        )
    }

    private suspend fun runImageGeneration(
        cfg: TaskAgentConfig,
        prompt: String,
        fromGeminiLive: Boolean
    ): String {
        val (allowed, reason) = canUseAdvancedFeature("image")
        if (!allowed) {
            val denyReason = reason ?: "This feature is currently unavailable."
            appendAssistant(denyReason, isError = true)
            return denyReason
        }
        _uiState.update { it.copy(isRunning = true, activeStepLabel = "Generating image (${cfg.imageProvider.displayName})...") }
        val res = providerClient.generateImage(cfg, resolveImageKey(cfg), prompt)
        _uiState.update { it.copy(isRunning = false, activeStepLabel = null) }

        val usedModel = res.healedModelId ?: cfg.imageModel
        if (res.healedModelId != null) {
            val healedCfg = _uiState.value.config.copy(imageModel = res.healedModelId)
            _uiState.update { it.copy(config = healedCfg) }
            configStore.saveConfig(healedCfg)
        }
        return if (res.success && res.artifact != null) {
            appendMessage(
                TaskChatMessage(
                    id = UUID.randomUUID().toString(),
                    role = TaskMessageRole.ASSISTANT,
                    text = res.caption,
                    providerLabel = "${cfg.imageProvider.displayName} • $usedModel",
                    artifacts = listOf(res.artifact)
                )
            )
            if (fromGeminiLive && cfg.autoVoiceSummaryEnabled) {
                onLiveInspectorMessage("Image generate ho gayi hai aur Tasks tab mein preview ke liye ready hai.")
            }
            res.caption
        } else {
            val err = res.errorMessage ?: "Image generation failed."
            appendAssistant(err, isError = true)
            err
        }
    }

    private suspend fun runVideoGeneration(
        cfg: TaskAgentConfig,
        prompt: String,
        fromGeminiLive: Boolean
    ): String {
        val (allowed, reason) = canUseAdvancedFeature("video")
        if (!allowed) {
            val denyReason = reason ?: "This feature is currently unavailable."
            appendAssistant(denyReason, isError = true)
            return denyReason
        }
        _uiState.update { it.copy(isRunning = true, activeStepLabel = "Starting Google Flow / Veo video render...") }
        val res = providerClient.generateVideo(cfg, resolveVideoKey(cfg), prompt) { step ->
            _uiState.update { it.copy(activeStepLabel = step) }
        }
        _uiState.update { it.copy(isRunning = false, activeStepLabel = null) }

        return if (res.success && res.artifact != null) {
            appendMessage(
                TaskChatMessage(
                    id = UUID.randomUUID().toString(),
                    role = TaskMessageRole.ASSISTANT,
                    text = res.caption,
                    providerLabel = "${cfg.videoProvider.displayName} • ${cfg.videoModel}",
                    artifacts = listOf(res.artifact)
                )
            )
            if (fromGeminiLive && cfg.autoVoiceSummaryEnabled) {
                onLiveInspectorMessage("Video generate ho gayi hai aur Tasks tab mein player ke saath ready hai.")
            }
            res.caption
        } else {
            val err = res.errorMessage ?: "Video generation failed."
            appendAssistant(err, isError = true)
            err
        }
    }

    // ─── MULTI-STEP AGENT LOOP (TASK AI + HIDDEN TERMINAL + FILE ENGINE) ─────────

    private suspend fun runMultiStepTaskAgent(
        cfg: TaskAgentConfig,
        prompt: String,
        attachments: List<ChatAttachment>,
        fromGeminiLive: Boolean,
        targetSessionId: String = _uiState.value.activeSessionId,
        explicitImagePrompt: String? = null
    ): String {
        _uiState.update { it.copy(isRunning = true, activeStepLabel = "Thinking with ${cfg.primaryProvider.displayName}...") }

        val isCasualGreeting = attachments.isEmpty() && isPureCasualChat(prompt)
        val systemPrompt = if (isCasualGreeting) {
            buildCasualChatSystemPrompt(cfg)
        } else {
            buildTaskAgentSystemPrompt(cfg)
        }
        val initialParts = mutableListOf<MultimodalPart>()
        val attachmentContext = StringBuilder()

        val activeWsDir = _uiState.value.sessions.firstOrNull { it.id == targetSessionId }?.workspaceDir?.takeIf { it.isNotBlank() }
            ?: if (cfg.codingWorkspaceMode == "CUSTOM" && cfg.customCodingWorkspacePath.isNotBlank()) cfg.customCodingWorkspacePath.trim()
            else com.venomai.free.terminal.VenomLinuxSandbox.getBigWorkspaceRoot(appContext).absolutePath
        val attachStageDir = File(activeWsDir, ".venom_attachments").apply { mkdirs() }

        attachments.forEach { att ->
            val safeName = att.displayName.replace(Regex("[^a-zA-Z0-9._-]"), "_").ifBlank { "attachment_${System.currentTimeMillis()}" }
            var stagedPath = att.localFilePath.orEmpty()
            runCatching {
                val srcFile = att.localFilePath?.let { File(it) }?.takeIf { it.exists() && it.isFile }
                val destFile = File(attachStageDir, safeName)
                if (srcFile != null) {
                    srcFile.copyTo(destFile, overwrite = true)
                    stagedPath = destFile.absolutePath
                } else if (att.isImage && !att.base64Data.isNullOrBlank()) {
                    val bytes = android.util.Base64.decode(att.base64Data, android.util.Base64.DEFAULT)
                    destFile.writeBytes(bytes)
                    stagedPath = destFile.absolutePath
                }
            }
            val sizeInfo = stagedPath.takeIf { it.isNotBlank() }?.let { File(it).takeIf { f -> f.exists() }?.length() } ?: 0L
            when {
                att.isImage -> {
                    if (!att.base64Data.isNullOrBlank()) {
                        initialParts.add(MultimodalPart(imageBase64 = att.base64Data, mimeType = att.mimeType))
                    }
                    attachmentContext.append("\n[Attached Image: ${att.displayName} | mime=${att.mimeType} | size=${sizeInfo}B | workspacePath=$stagedPath]")
                    attachmentContext.append("\nAnalyze this real image directly at the path above (describe visuals, text/OCR, layout, bugs, or details requested).")
                }
                att.mimeType.startsWith("video/", ignoreCase = true) -> {
                    attachmentContext.append("\n[Attached Video: ${att.displayName} | mime=${att.mimeType} | size=${sizeInfo}B | workspacePath=$stagedPath]")
                    attachmentContext.append("\nInspect this real video file at the path above (use ffprobe/ffmpeg or frame extraction if available in shell to analyze content, duration, resolution, and frames).")
                }
                stagedPath.isNotBlank() -> {
                    val readRes = fileEngine.readFileSmart(stagedPath, cfg.defaultWorkingDir, cfg.enableApkZipPdfOcr)
                    attachmentContext.append("\n[Attached File: ${att.displayName} | mime=${att.mimeType} | size=${sizeInfo}B | workspacePath=$stagedPath]\n${readRes.contentPreview?.take(8000) ?: readRes.message}\n")
                }
            }
        }

        val wantsAgyImageGen = Regex(
            "(?:image|photo|pic|picture|logo|poster|banner|thumbnail|wallpaper|avatar)\\s+(?:banao|banado|create|generate|make|draw)|(?:generate|create|draw|make)\\s+(?:an?\\s+)?(?:image|photo|picture|logo|poster|banner|wallpaper)",
            RegexOption.IGNORE_CASE
        ).containsMatchIn(prompt)

        val combinedUserPrompt = buildString {
            append(prompt.ifBlank { "Analyze the attached media/file carefully." })
            if (attachmentContext.isNotBlank()) {
                append("\n\n--- ATTACHED MEDIA & FILES (STAGED IN WORKSPACE) ---\n")
                append(attachmentContext)
            }
            if (wantsAgyImageGen) {
                val imgOutDir = File(activeWsDir, "generated_images").apply { mkdirs() }
                append("\n\n[IMAGE OUTPUT REQUIREMENT]: Generate this image using Antigravity (Agy) native image generation and save the resulting .png/.jpg/.webp file directly inside ${imgOutDir.absolutePath} so it displays inline in chat with Save to Gallery.")
            }
        }
        initialParts.add(0, MultimodalPart(text = combinedUserPrompt))

        val conversation = mutableListOf<AgentConversationTurn>()
        // Include recent 6 chat turns (excluding current user msg & errors) so follow-ups like "2 new line add karo" know exact active file!
        val priorHistory = _uiState.value.messages
            .dropLast(1)
            .filter { !it.isError && (it.role == TaskMessageRole.USER || it.role == TaskMessageRole.ASSISTANT) }
            .takeLast(6)
        priorHistory.forEach { hm ->
            val roleStr = if (hm.role == TaskMessageRole.USER) "user" else "assistant"
            val artNote = if (hm.artifacts.isNotEmpty()) {
                "\n[Files in this turn: " + hm.artifacts.joinToString(", ") { "${it.displayName} (${it.localPath})" } + "]"
            } else ""
            val txt = (hm.text.take(900) + artNote).trim()
            if (txt.isNotBlank()) {
                conversation.add(AgentConversationTurn(roleStr, listOf(MultimodalPart(text = txt))))
            }
        }
        conversation.add(AgentConversationTurn("user", initialParts))
        val createdArtifacts = mutableListOf<TaskMediaArtifact>()
        var lastProviderLabel = "${cfg.primaryProvider.displayName} • ${cfg.primaryModel}"
        val maxSteps = cfg.maxStepsPerTask.coerceIn(1, 15)

        val liveAgyModels = _uiState.value.agyBridgeStatus.models
        val candidateModel = cfg.primaryModel.trim()
        val isStaleLegacy = candidateModel.lowercase().let { lm ->
            lm.contains("llama") || lm.contains("gemma") || lm.contains("allam") ||
                lm.contains("deepseek") || lm.contains("qwen") || lm.contains("mixtral") ||
                lm.contains("mistral") || lm.contains("gpt-4") || lm.contains("gpt-3")
        }
        val selectedModel = when {
            candidateModel.isBlank() || isStaleLegacy -> liveAgyModels.firstOrNull().orEmpty()
            liveAgyModels.isNotEmpty() && liveAgyModels.none { it.equals(candidateModel, ignoreCase = true) } -> liveAgyModels.first()
            else -> candidateModel
        }

        // Dedicated Antigravity CLI (agy) real-time streaming execution (supports up to 3 true parallel sessions)
        if (cfg.primaryProvider == TaskAiProvider.ANTIGRAVITY_CLI) {
            val currentRunning = _uiState.value.runningSessionIds
            if (!multiSessionController.canStartTask(currentRunning, targetSessionId)) {
                multiSessionController.notifyMaxTasksLimitReached()
                return "3 tasks are already running. Stop one or wait for it to finish."
            }
            val sessionRec = _uiState.value.sessions.firstOrNull { it.id == targetSessionId }
            val workspaceDir = sessionRec?.workspaceDir?.takeIf { it.isNotBlank() } ?: if (cfg.codingWorkspaceMode == "CUSTOM" && cfg.customCodingWorkspacePath.isNotBlank()) {
                cfg.customCodingWorkspacePath.trim()
            } else {
                com.venomai.free.terminal.VenomLinuxSandbox.getBigWorkspaceRoot(appContext).absolutePath
            }
            val effectiveModel = sessionRec?.modelId?.takeIf { it.isNotBlank() } ?: selectedModel.ifBlank {
                _uiState.value.agyBridgeStatus.models.firstOrNull().orEmpty()
            }
            val effectiveEffort = sessionRec?.effort?.takeIf { it.isNotBlank() } ?: cfg.agyEffort
            val startLabel = if (!explicitImagePrompt.isNullOrBlank()) "Creating image..." else "Thinking..."
            val turnStartMs = System.currentTimeMillis()
            val turnId = UUID.randomUUID().toString()
            val bridgeUrl = cfg.effectiveBaseUrl(TaskAiProvider.ANTIGRAVITY_CLI)
            AgyPermissionStore.init(appContext)
            AgyPermissionStore.setBridgeUrl(bridgeUrl)
            val activePermMode = AgyPermissionStore.modeFlow.value
            val approvalMode = activePermMode.id
            val effectiveAgyCliMode = activePermMode.agyCliMode
            // Push active policy + persistent Always Allow rules immediately before every turn
            AgyPermissionStore.pushStateToBridge(activePermMode, AgyPermissionStore.rulesFlow.value)
            com.venomai.free.taskagent.liveactivity.AgyLiveActivityRuntime.setBridgeUrl(bridgeUrl)
            val shadowSnapshot = com.venomai.free.taskagent.liveactivity.AgyShadowGitUndo.captureBeforeTurn(appContext, workspaceDir)
            com.venomai.free.taskagent.liveactivity.AgyTaskForegroundService.updateProgress(
                appContext,
                targetSessionId,
                if (!explicitImagePrompt.isNullOrBlank()) "Creating image..." else "Running task...",
                turnStartMs
            )
            val prootRootfsDir = com.venomai.free.terminal.VenomLinuxEnvManager.getRootfsDir(appContext)
            val imgScanRoots = listOf(
                File(workspaceDir),
                AgyProotImageBridge.getHostProotBrainDir(appContext),
                AgyProotImageBridge.getHostProotMediaCasDir(appContext)
            )
            val beforeImgSnap = AgyProotImageBridge.snapshotImageDirs(imgScanRoots)
            sessionLiveStepsMap[targetSessionId] = emptyList()
            multiSessionController.markStarted(targetSessionId, startLabel, turnStartMs)
            _uiState.update { st ->
                val isActive = st.activeSessionId == targetSessionId
                st.copy(
                    runningSessionIds = st.runningSessionIds + targetSessionId,
                    runningSessionStartMs = st.runningSessionStartMs + (targetSessionId to turnStartMs),
                    runningSessionStepLabels = st.runningSessionStepLabels + (targetSessionId to startLabel),
                    isRunning = if (isActive) true else st.isRunning,
                    liveWorkSteps = if (isActive) emptyList() else st.liveWorkSteps,
                    streamingPreviewText = if (isActive) "" else st.streamingPreviewText,
                    activeStepLabel = if (isActive) startLabel else st.activeStepLabel
                )
            }

            val shouldContinueSession = cfg.agyContinueSession &&
                !forceFreshNextAgySession &&
                (targetSessionId !in poisonedAgySessionIds)
            val streamRes = providerClient.streamAgyBridgeChat(
                bridgeBaseUrl = cfg.effectiveBaseUrl(TaskAiProvider.ANTIGRAVITY_CLI),
                modelId = effectiveModel,
                effort = effectiveEffort,
                mode = effectiveAgyCliMode,
                agentName = cfg.agyAgent,
                sandboxMode = cfg.agySandbox,
                continueSession = shouldContinueSession,
                workspaceDir = workspaceDir,
                systemPrompt = buildAntigravitySystemPrompt(cfg, workspaceDir),
                turns = conversation,
                sessionId = targetSessionId,
                approvalMode = approvalMode,
                onActivityLine = { rawActivityJson ->
                    val ev = com.venomai.free.taskagent.liveactivity.AgyActivityMerger.parseNdjsonToEvent(
                        rawLine = rawActivityJson,
                        sessionId = targetSessionId,
                        turnId = turnId
                    )
                    if (ev != null) {
                        com.venomai.free.taskagent.liveactivity.AgyLiveActivityRuntime.recordEvent(ev)
                        if (ev.title.isNotBlank() && ev.kind != com.venomai.free.taskagent.liveactivity.AgyEventKind.THOUGHT) {
                            com.venomai.free.taskagent.liveactivity.AgyTaskForegroundService.updateProgress(
                                appContext,
                                targetSessionId,
                                ev.title,
                                turnStartMs
                            )
                        }
                    }
                },
                onApprovalRequest = { req ->
                    com.venomai.free.taskagent.liveactivity.AgyLiveActivityRuntime.postApprovalRequest(req)
                },
                onLiveStep = { liveStep ->
                    val updatedSteps = multiSessionController.recordLiveStep(targetSessionId, liveStep)
                    sessionLiveStepsMap[targetSessionId] = updatedSteps
                    _uiState.update { st ->
                        val isActive = st.activeSessionId == targetSessionId
                        st.copy(
                            runningSessionStepLabels = st.runningSessionStepLabels + (targetSessionId to liveStep.title),
                            activeStepLabel = if (isActive) liveStep.title else st.activeStepLabel,
                            liveWorkSteps = if (isActive) updatedSteps else st.liveWorkSteps
                        )
                    }
                    if (fromGeminiLive && cfg.agyVoiceMilestonesEnabled && liveStep.title.isNotBlank()) {
                        val rawTitle = liveStep.title.trim()
                        val rawLow = rawTitle.lowercase()
                        // Skip repetitive boot/CLI flag noise; speak ONLY real distinct milestones in natural Hinglish
                        val isBootNoise = rawLow.startsWith("starting antigravity cli") ||
                            rawLow.contains("mode=accept-edits") ||
                            rawLow.contains("initializing")
                        if (!isBootNoise) {
                            val stepKey = "${rawTitle.take(64)}|${liveStep.detail.take(36)}"
                            val prevKey = lastVoiceMilestoneKeyMap[targetSessionId]
                            if (stepKey != prevKey) {
                                lastVoiceMilestoneKeyMap[targetSessionId] = stepKey
                                val friendly = when {
                                    rawLow.contains("generat") && rawLow.contains("image") -> "Image generate ho rahi hai."
                                    rawLow.contains("save") || rawLow.contains("write") -> "File save ho rahi hai."
                                    rawLow.contains("build") || rawLow.contains("compile") -> "Build chal raha hai."
                                    rawLow.contains("test") || rawLow.contains("verify") -> "Output verify ho raha hai."
                                    rawLow.contains("read") || rawLow.contains("inspect") || rawLow.contains("search") -> "Files check kar rahi hoon."
                                    rawLow.contains("edit") || rawLow.contains("update") -> "Code update ho raha hai."
                                    rawLow.contains("error") || rawLow.contains("fail") -> "Ek issue aaya: ${rawTitle.take(70)}"
                                    else -> rawTitle.take(80)
                                }
                                onLiveInspectorMessage(friendly)
                            }
                        }
                    }
                },
                onTextDelta = { partial ->
                    multiSessionController.updateStreamingPreview(targetSessionId, partial)
                    _uiState.update { st ->
                        if (st.activeSessionId == targetSessionId) st.copy(streamingPreviewText = partial) else st
                    }
                }
            )

            val capturedSteps = sessionLiveStepsMap.remove(targetSessionId).orEmpty()
            multiSessionController.finishAndRemove(targetSessionId)
            sessionJobsMap.remove(targetSessionId)
            com.venomai.free.taskagent.liveactivity.AgyLiveActivityRuntime.clearApprovalsForSession(targetSessionId)
            val realChangedFiles = AgySelectionAndDedupeHelpers.deduplicateChangedFiles(
                com.venomai.free.taskagent.liveactivity.AgyShadowGitUndo.diffSinceSnapshot(shadowSnapshot),
                prootRootfsDir = prootRootfsDir.absolutePath
            )
            val turnEventsNow = com.venomai.free.taskagent.liveactivity.AgyLiveActivityRuntime.eventsForTurn(targetSessionId, turnId)
            val turnCmdCount = turnEventsNow.count { it.kind == com.venomai.free.taskagent.liveactivity.AgyEventKind.COMMAND }
            val turnStepCount = turnEventsNow.count {
                it.kind != com.venomai.free.taskagent.liveactivity.AgyEventKind.PLAN &&
                    it.kind != com.venomai.free.taskagent.liveactivity.AgyEventKind.RESULT &&
                    it.kind != com.venomai.free.taskagent.liveactivity.AgyEventKind.MESSAGE
            }
            if (!streamRes.success) {
                val endStatus = if (streamRes.cancelled) "CANCELLED" else "FAILED"
                val totalDurMs = (System.currentTimeMillis() - turnStartMs).coerceAtLeast(1L)
                com.venomai.free.taskagent.liveactivity.AgyLiveActivityRuntime.saveTurnSummary(
                    com.venomai.free.taskagent.liveactivity.AgyTurnSummary(
                        turnId = turnId,
                        sessionId = targetSessionId,
                        status = endStatus,
                        durationMs = totalDurMs,
                        stepCount = turnStepCount,
                        commandCount = turnCmdCount,
                        changedFiles = realChangedFiles,
                        totalAdded = realChangedFiles.sumOf { it.addedLines },
                        totalRemoved = realChangedFiles.sumOf { it.removedLines },
                        snapshotAvailable = shadowSnapshot.available,
                        snapshotCommitSha = shadowSnapshot.baseCommitSha,
                        snapshotNote = shadowSnapshot.reason,
                        workspaceDir = workspaceDir
                    )
                )
                com.venomai.free.taskagent.liveactivity.AgyTaskForegroundService.finishTask(
                    appContext,
                    targetSessionId,
                    if (streamRes.cancelled) "Task cancelled" else "Task failed"
                )
                _uiState.update { st ->
                    val nextRunning = st.runningSessionIds - targetSessionId
                    val isActive = st.activeSessionId == targetSessionId
                    st.copy(
                        runningSessionIds = nextRunning,
                        runningSessionStartMs = st.runningSessionStartMs - targetSessionId,
                        runningSessionStepLabels = st.runningSessionStepLabels - targetSessionId,
                        isRunning = if (isActive) false else (st.activeSessionId in nextRunning),
                        activeStepLabel = if (isActive) null else st.activeStepLabel,
                        liveWorkSteps = if (isActive) emptyList() else st.liveWorkSteps,
                        streamingPreviewText = if (isActive) "" else st.streamingPreviewText
                    )
                }
                if (streamRes.httpCode == 401) {
                    refreshAgyBridgeStatus()
                }
                val rawErr = streamRes.errorMessage ?: "Antigravity CLI execution error."
                val parsedErr = AgyErrorUtils.parseAgyError(rawErr)
                if (parsedErr.shouldResetSession) {
                    poisonedAgySessionIds.add(targetSessionId)
                    forceFreshNextAgySession = true
                    updateConfig { it.copy(agyContinueSession = false) }
                }
                lastVoiceMilestoneKeyMap.remove(targetSessionId)
                appendMessageToSession(
                    targetSessionId,
                    TaskChatMessage(
                        id = UUID.randomUUID().toString(),
                        role = TaskMessageRole.ASSISTANT,
                        text = parsedErr.summary,
                        providerLabel = streamRes.usedProviderLabel,
                        isError = true,
                        rawErrorDetails = parsedErr.rawDetails.ifBlank { null },
                        isSafetyBlocked = parsedErr.isSafetyBlocked
                    )
                )
                val bgAlertErr = multiSessionController.emitBackgroundCompletionIfNeeded(
                    finishedSessionId = targetSessionId,
                    activeSessionId = _uiState.value.activeSessionId,
                    sessionTitle = sessionRec?.title.orEmpty(),
                    isError = true
                )
                if (bgAlertErr != null) {
                    multiSessionController.postBackgroundCompletionNotification(appContext, bgAlertErr)
                }
                if (fromGeminiLive) {
                    val voiceMsg = if (parsedErr.isSafetyBlocked) {
                        "Ye prompt safety filter ne block kar diya tha. Maine session reset kar diya hai — ab agla message bhejo."
                    } else {
                        "Ye kaam fail ho gaya: ${parsedErr.summary.take(140)}"
                    }
                    onLiveInspectorMessage(voiceMsg)
                }
                return parsedErr.summary
            }

            // Successful non-safety turn clears any prior poisoned/reset flag so normal continuity resumes
            forceFreshNextAgySession = false
            poisonedAgySessionIds.remove(targetSessionId)

            val workedSec = ((System.currentTimeMillis() - turnStartMs) / 1000L).toInt().coerceAtLeast(1)

            // Phase 1.1: Resolve virtual PRoot paths (/root/.gemini/antigravity-cli/brain/...) onto host rootfs,
            // scan new per-turn images strictly by timestamp >= turnStartMs - 1000L, validate decodable image bytes,
            // and auto-copy into context.filesDir/agy_generated_images/ (zero permission errors, strict isolation!).
            val convIdFromOutput = Regex("([0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12})", RegexOption.IGNORE_CASE)
                .find(streamRes.text)?.groupValues?.get(1)
            val newBrainImages = AgyProotImageBridge.findNewImagesSinceTurn(
                before = beforeImgSnap,
                roots = imgScanRoots,
                turnStartMs = turnStartMs,
                preferredConversationId = convIdFromOutput
            )
            val rawCandidatePaths = (streamRes.touchedFiles + extractImagePathsFromText(streamRes.text)).distinct()
            val mappedHostFiles = rawCandidatePaths.map { AgyProotImageBridge.mapVirtualPathToHost(it, prootRootfsDir) } + newBrainImages
            val seenCanonical = mutableSetOf<String>()
            val prootRootPath = prootRootfsDir.absolutePath
            mappedHostFiles.forEach { rawFile ->
                if (!rawFile.exists() || !rawFile.isFile || rawFile.length() <= 0L) return@forEach
                val canon = AgySelectionAndDedupeHelpers.normalizeArtifactPath(rawFile.absolutePath, prootRootPath)
                if (canon.isBlank() || !seenCanonical.add(canon)) return@forEach
                val isImg = rawFile.extension.lowercase() in setOf("png", "jpg", "jpeg", "webp")
                val finalFile = if (isImg) {
                    AgyProotImageBridge.copyValidImageToHostVault(appContext, rawFile, targetSessionId) ?: return@forEach
                } else {
                    rawFile
                }
                val finalNorm = AgySelectionAndDedupeHelpers.normalizeArtifactPath(finalFile.absolutePath, prootRootPath)
                createdArtifacts.removeAll {
                    AgySelectionAndDedupeHelpers.normalizeArtifactPath(it.localPath, prootRootPath) == finalNorm
                }
                createdArtifacts.add(
                    TaskMediaArtifact(
                        id = UUID.randomUUID().toString(),
                        displayName = finalFile.name,
                        localPath = finalFile.absolutePath,
                        mimeType = guessMimeType(finalFile.extension),
                        mediaType = when {
                            finalFile.extension.equals("pdf", true) -> TaskMediaType.PDF
                            isImg -> TaskMediaType.IMAGE
                            else -> TaskMediaType.FILE
                        },
                        sizeBytes = finalFile.length(),
                        promptUsed = if (isImg && !explicitImagePrompt.isNullOrBlank()) explicitImagePrompt else null
                    )
                )
            }
            val finalUniqueArtifacts = AgySelectionAndDedupeHelpers.deduplicateArtifacts(createdArtifacts, prootRootPath)
            createdArtifacts.clear()
            createdArtifacts.addAll(finalUniqueArtifacts)

            val cleanFinal = sanitizeAssistantReply(streamRes.text)
            val hasGeneratedImage = createdArtifacts.any { it.mediaType == TaskMediaType.IMAGE }
            val imageFailedHonest = !explicitImagePrompt.isNullOrBlank() && !hasGeneratedImage
            val finalDisplayText = if (imageFailedHonest) {
                val firstSentence = cleanFinal
                    .replace(Regex("[*_`#]+"), "")
                    .lineSequence()
                    .map { it.trim() }
                    .firstOrNull { it.length > 8 }
                    ?: "No image file was saved to disk."
                "Antigravity CLI did not generate an image file.\n\n$firstSentence"
            } else {
                cleanFinal
            }
            val detectedLocalUrl = streamRes.previewUrl.ifBlank {
                Regex("https?://(?:localhost|127\\.0\\.0\\.1):\\d+(?:/[^\\s`\"'<>()\\]]*)?", RegexOption.IGNORE_CASE)
                    .find(cleanFinal)?.value.orEmpty()
            }
            val batchMessages = buildList {
                capturedSteps.takeLast(50).forEach { ls ->
                    val detailSuffix = if (ls.detail.isNotBlank()) " — ${ls.detail}" else ""
                    add(
                        TaskChatMessage(
                            id = UUID.randomUUID().toString(),
                            role = TaskMessageRole.TOOL,
                            text = "${ls.title}$detailSuffix",
                            toolName = ls.icon,
                            isError = ls.icon == "error"
                        )
                    )
                }
                add(
                    TaskChatMessage(
                        id = UUID.randomUUID().toString(),
                        role = TaskMessageRole.ASSISTANT,
                        text = finalDisplayText,
                        providerLabel = streamRes.usedProviderLabel,
                        isError = imageFailedHonest,
                        rawErrorDetails = if (imageFailedHonest) cleanFinal.take(1600) else null,
                        workedDurationSec = workedSec,
                        artifacts = createdArtifacts,
                        previewUrl = detectedLocalUrl
                    )
                )
            }
            _uiState.update { st ->
                val nextRunning = st.runningSessionIds - targetSessionId
                val isActive = st.activeSessionId == targetSessionId
                st.copy(
                    runningSessionIds = nextRunning,
                    runningSessionStartMs = st.runningSessionStartMs - targetSessionId,
                    runningSessionStepLabels = st.runningSessionStepLabels - targetSessionId,
                    isRunning = if (isActive) false else (st.activeSessionId in nextRunning),
                    activeStepLabel = if (isActive) null else st.activeStepLabel,
                    liveWorkSteps = if (isActive) emptyList() else st.liveWorkSteps,
                    streamingPreviewText = if (isActive) "" else st.streamingPreviewText
                )
            }
            appendMessagesToSession(targetSessionId, batchMessages)
            val bgAlertOk = multiSessionController.emitBackgroundCompletionIfNeeded(
                finishedSessionId = targetSessionId,
                activeSessionId = _uiState.value.activeSessionId,
                sessionTitle = sessionRec?.title.orEmpty(),
                isError = imageFailedHonest
            )
            val okDurMs = (System.currentTimeMillis() - turnStartMs).coerceAtLeast(1L)
            com.venomai.free.taskagent.liveactivity.AgyLiveActivityRuntime.saveTurnSummary(
                com.venomai.free.taskagent.liveactivity.AgyTurnSummary(
                    turnId = turnId,
                    sessionId = targetSessionId,
                    status = if (imageFailedHonest) "FAILED" else "COMPLETED",
                    durationMs = okDurMs,
                    stepCount = turnStepCount,
                    commandCount = turnCmdCount,
                    changedFiles = realChangedFiles,
                    totalAdded = realChangedFiles.sumOf { it.addedLines },
                    totalRemoved = realChangedFiles.sumOf { it.removedLines },
                    snapshotAvailable = shadowSnapshot.available,
                    snapshotCommitSha = shadowSnapshot.baseCommitSha,
                    snapshotNote = shadowSnapshot.reason,
                    workspaceDir = workspaceDir,
                    previewUrl = detectedLocalUrl
                )
            )
            com.venomai.free.taskagent.liveactivity.AgyTaskForegroundService.finishTask(
                appContext,
                targetSessionId,
                if (imageFailedHonest) "Task failed" else "Task completed (${realChangedFiles.size} files changed)"
            )
            if (bgAlertOk != null) {
                multiSessionController.postBackgroundCompletionNotification(appContext, bgAlertOk)
            }
            val isLikelyWebsiteOrProject = detectedLocalUrl.isNotBlank() ||
                createdArtifacts.any {
                    it.displayName.lowercase() in setOf("index.html", "package.json", "vite.config.js", "vite.config.ts")
                }
            if (isLikelyWebsiteOrProject) {
                val detectedProjectDir = createdArtifacts
                    .firstOrNull { it.displayName.equals("package.json", true) || it.displayName.equals("index.html", true) }
                    ?.localPath?.let { File(it).parentFile?.absolutePath }
                    ?: workspaceDir
                activeWebsiteProjectDir = detectedProjectDir
                val projectSlug = File(detectedProjectDir).name.ifBlank { "venom_project" }
                val techLabel = if (createdArtifacts.any { it.displayName.equals("package.json", true) }) "React/Vite" else "HTML/CSS/JS"
                recordProjectInMasterIndex(
                    projectName = projectSlug,
                    folderPath = detectedProjectDir,
                    techStack = techLabel,
                    previewUrl = detectedLocalUrl,
                    sessionId = targetSessionId,
                    summary = stripMarkdownForVoiceAndTranscript(cleanFinal).take(160)
                )
            }
            if (!fromGeminiLive && detectedLocalUrl.isNotBlank() && cfg.autoOpenLocalhostPreview) {
                runCatching {
                    val viewIntent = android.content.Intent(
                        android.content.Intent.ACTION_VIEW,
                        android.net.Uri.parse(detectedLocalUrl)
                    ).apply {
                        addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
                    }
                    appContext.startActivity(viewIntent)
                }
            }
            // Always post Android system push notification when a coding/website/file task finishes
            if (createdArtifacts.isNotEmpty() || detectedLocalUrl.isNotBlank()) {
                val notifTitle = if (detectedLocalUrl.isNotBlank()) "Website Ready — Venom AI" else "Task Complete — Venom AI"
                val notifBody = if (detectedLocalUrl.isNotBlank()) {
                    "Preview ready: $detectedLocalUrl"
                } else {
                    "${createdArtifacts.size} file(s) ready in Tasks tab."
                }
                postTaskCompletionNotification(notifTitle, notifBody, detectedLocalUrl)
            }
            if (!_uiState.value.agyBridgeStatus.bridgeOnline || !_uiState.value.agyBridgeStatus.authenticated) {
                refreshAgyBridgeStatus()
            }
            if (createdArtifacts.isNotEmpty()) {
                val activeProject = if (cfg.codingWorkspaceMode == "CUSTOM") {
                    File(cfg.customCodingWorkspacePath.trim()).name.ifBlank { "custom_project" }
                } else "venom_sandbox"
                val updatedMem = codingMemoryStore.recordCodingExperience(
                    projectName = activeProject,
                    userPrompt = prompt,
                    touchedFiles = createdArtifacts.map { it.displayName }
                )
                _uiState.update { it.copy(codingMemories = updatedMem) }
            }
            if (fromGeminiLive && cfg.autoVoiceSummaryEnabled) {
                lastVoiceMilestoneKeyMap.remove(targetSessionId)
                val imgArtifacts = createdArtifacts.filter { it.mediaType == TaskMediaType.IMAGE }
                val spokenAnnouncement = when {
                    imgArtifacts.isNotEmpty() -> {
                        val names = imgArtifacts.joinToString(", ") {
                            "${it.displayName} (${TerminalFormatters.formatBytes(it.sizeBytes)})"
                        }
                        val extra = stripMarkdownForVoiceAndTranscript(cleanFinal).take(260).trim()
                        if (extra.isNotBlank()) {
                            "Boss, image ban chuki hai! Saved: $names. Tasks tab mein preview, Gallery save aur share ke liye ready hai. $extra"
                        } else {
                            "Boss, image ban chuki hai! Saved: $names. Tasks tab mein preview, Gallery save aur share ke liye ready hai."
                        }
                    }
                    createdArtifacts.isNotEmpty() -> {
                        val names = createdArtifacts.take(4).joinToString(", ") { it.displayName }
                        val urlNote = if (detectedLocalUrl.isNotBlank()) " Live preview ready hai: $detectedLocalUrl." else ""
                        val confirmAsk = if (detectedLocalUrl.isNotBlank()) {
                            " Preview open karoon ya project ZIP share karoon?"
                        } else {
                            " Project ZIP share karoon?"
                        }
                        "Boss, kaam complete ho gaya! Files ready: $names.$urlNote$confirmAsk ${stripMarkdownForVoiceAndTranscript(cleanFinal).take(200).trim()}"
                    }
                    else -> "Boss, kaam complete ho gaya! ${stripMarkdownForVoiceAndTranscript(cleanFinal).take(360).trim()}"
                }
                onLiveInspectorMessage(spokenAnnouncement)
            }
            return cleanFinal
        }

                for (step in 1..maxSteps) {
            _uiState.update { it.copy(activeStepLabel = if (step == 1) "Thinking it through..." else "Reviewing sandbox output (step $step)...") }
            var completion = callProviderWithFallback(cfg, selectedModel, systemPrompt, conversation)
            if (!completion.success && cfg.primaryProvider == TaskAiProvider.GROQ &&
                (completion.errorMessage?.contains("Empty response", ignoreCase = true) == true) &&
                !selectedModel.equals(selectedModel, ignoreCase = true)
            ) {
                completion = callProviderWithFallback(cfg, selectedModel, systemPrompt, conversation)
            }
            lastProviderLabel = completion.usedProviderLabel

            if (!completion.success) {
                _uiState.update { it.copy(isRunning = false, activeStepLabel = null) }
                val err = completion.errorMessage ?: "Task AI provider error."
                appendAssistant(err, providerLabel = lastProviderLabel, isError = true)
                return err
            }

            var rawReply = completion.text.trim()
            if (isDegenerateRepetitionLoop(rawReply)) {
                // Auto-retry once on a stronger model if a weak model entered a gibberish loop
                val retryModel = if (cfg.primaryProvider == TaskAiProvider.GROQ) selectedModel else selectedModel
                val retry = callProviderWithFallback(cfg, retryModel, buildCasualChatSystemPrompt(cfg), conversation)
                if (retry.success && !isDegenerateRepetitionLoop(retry.text)) {
                    rawReply = retry.text.trim()
                    lastProviderLabel = retry.usedProviderLabel
                } else {
                    rawReply = sanitizeAssistantReply(rawReply)
                }
            }
            val parsedTool = if (isCasualGreeting) null else tryParseToolCall(rawReply)

            if (parsedTool == null) {
                val cleanFinal = sanitizeAssistantReply(rawReply)
                _uiState.update { it.copy(isRunning = false, activeStepLabel = null) }
                appendMessage(
                    TaskChatMessage(
                        id = UUID.randomUUID().toString(),
                        role = TaskMessageRole.ASSISTANT,
                        text = cleanFinal,
                        providerLabel = lastProviderLabel,
                        artifacts = createdArtifacts
                    )
                )
                if (createdArtifacts.isNotEmpty()) {
                    val activeProject = if (cfg.codingWorkspaceMode == "CUSTOM") {
                        File(cfg.customCodingWorkspacePath.trim()).name.ifBlank { "custom_project" }
                    } else "venom_sandbox"
                    val updatedMem = codingMemoryStore.recordCodingExperience(
                        projectName = activeProject,
                        userPrompt = prompt,
                        touchedFiles = createdArtifacts.map { it.displayName }
                    )
                    _uiState.update { it.copy(codingMemories = updatedMem) }
                }
                if (fromGeminiLive && cfg.liveInspectionEnabled && cfg.autoVoiceSummaryEnabled) {
                    onLiveInspectorMessage(cleanFinal.take(400))
                }
                return cleanFinal
            }

            val (toolName, toolArgs) = parsedTool
            if (toolName == "final_answer") {
                val summary = toolArgs["summary"]?.jsonPrimitive?.contentOrNull
                    ?: toolArgs["text"]?.jsonPrimitive?.contentOrNull
                    ?: rawReply
                _uiState.update { it.copy(isRunning = false, activeStepLabel = null) }
                appendMessage(
                    TaskChatMessage(
                        id = UUID.randomUUID().toString(),
                        role = TaskMessageRole.ASSISTANT,
                        text = summary,
                        providerLabel = lastProviderLabel,
                        artifacts = createdArtifacts
                    )
                )
                if (fromGeminiLive && cfg.liveInspectionEnabled && cfg.autoVoiceSummaryEnabled) {
                    onLiveInspectorMessage(summary.take(400))
                }
                return summary
            }

            // Execute hidden terminal / file engine tool
            if (cfg.showSubtleTerminalChip) {
                flashSubtleTerminalChip("Terminal: $toolName")
            }
            _uiState.update { it.copy(activeStepLabel = describeActiveStep(toolName, toolArgs)) }
            val toolOutcome = executeHiddenTool(cfg, toolName, toolArgs, confirmed = false)

            appendMessage(
                TaskChatMessage(
                    id = UUID.randomUUID().toString(),
                    role = TaskMessageRole.TOOL,
                    text = toolOutcome.message,
                    toolName = toolName,
                    isError = !toolOutcome.success && !toolOutcome.requiresConfirmation
                )
            )

            // Track newly created or edited files as previewable/downloadable artifacts (deduped by path for in-place edits)
            if (toolOutcome.success && !toolOutcome.affectedPath.isNullOrBlank() &&
                toolName in setOf("write_file", "edit_file", "create_pdf", "create_rtf", "html_to_pdf", "zip_path")
            ) {
                val f = File(toolOutcome.affectedPath)
                if (f.exists() && f.isFile) {
                    val fNorm = AgySelectionAndDedupeHelpers.normalizeArtifactPath(f.absolutePath)
                    createdArtifacts.removeAll {
                        AgySelectionAndDedupeHelpers.normalizeArtifactPath(it.localPath) == fNorm
                    }
                    createdArtifacts.add(
                        TaskMediaArtifact(
                            id = UUID.randomUUID().toString(),
                            displayName = f.name,
                            localPath = f.absolutePath,
                            mimeType = guessMimeType(f.extension),
                            mediaType = if (f.extension.equals("pdf", true)) TaskMediaType.PDF else TaskMediaType.FILE,
                            sizeBytes = f.length()
                        )
                    )
                }
            }

            // If destructive action requires user confirmation -> pause cleanly and ask user!
            if (toolOutcome.requiresConfirmation && toolOutcome.pendingAction != null) {
                _uiState.update {
                    it.copy(
                        isRunning = false,
                        activeStepLabel = null,
                        pendingConfirmation = toolOutcome.pendingAction
                    )
                }
                appendMessage(
                    TaskChatMessage(
                        id = UUID.randomUUID().toString(),
                        role = TaskMessageRole.INSPECTOR,
                        text = toolOutcome.pendingAction.summaryPrompt,
                        providerLabel = "Safety Guard"
                    )
                )
                return toolOutcome.pendingAction.summaryPrompt
            }

            // Feed tool result back into conversation for next step
            conversation.add(AgentConversationTurn("assistant", listOf(MultimodalPart(text = rawReply))))
            val obs = buildString {
                append("TOOL_RESULT ($toolName): success=${toolOutcome.success}\n")
                append(toolOutcome.message)
                if (!toolOutcome.contentPreview.isNullOrBlank()) {
                    append("\nOUTPUT:\n")
                    append(toolOutcome.contentPreview.take(8000))
                }
            }
            conversation.add(AgentConversationTurn("user", listOf(MultimodalPart(text = obs))))
        }

        _uiState.update { it.copy(isRunning = false, activeStepLabel = null) }
        val maxMsg = "Task $maxSteps steps ke baad complete/stop hua."
        appendAssistant(maxMsg, providerLabel = lastProviderLabel, artifacts = createdArtifacts)
        return maxMsg
    }

    // ─── CONFIRM / CANCEL PENDING DESTRUCTIVE ACTION ─────────────────────────────

    fun confirmPendingAction(onResult: (String) -> Unit = {}) {
        scope.launch {
            val result = confirmPendingActionSuspend()
            onResult(result)
        }
    }

    suspend fun confirmPendingActionSuspend(): String {
        val pending = _uiState.value.pendingConfirmation
            ?: return "Koi pending confirmation action nahi hai."
        val cfg = _uiState.value.config
        _uiState.update { it.copy(pendingConfirmation = null, isRunning = true, activeStepLabel = "Executing confirmed action...") }

        val res = when (pending.actionType) {
            "DELETE" -> fileEngine.deletePath(
                rawPath = pending.targetPath,
                workingDir = cfg.defaultWorkingDir,
                requireConfirmation = false,
                confirmed = true,
                useSafeTrash = cfg.safeTrashEnabled,
                protectedFolders = cfg.protectedFolders
            )
            "OVERWRITE" -> {
                if (!pending.destPath.isNullOrBlank()) {
                    fileEngine.renameOrMove(
                        sourceRaw = pending.targetPath,
                        destRaw = pending.destPath,
                        workingDir = cfg.defaultWorkingDir,
                        requireOverwriteConfirmation = false,
                        confirmed = true,
                        protectedFolders = cfg.protectedFolders
                    )
                } else {
                    fileEngine.writeFile(
                        rawPath = pending.targetPath,
                        content = pending.newContent.orEmpty(),
                        workingDir = cfg.defaultWorkingDir,
                        append = false,
                        requireOverwriteConfirmation = false,
                        confirmed = true,
                        protectedFolders = cfg.protectedFolders
                    )
                }
            }
            "SHELL_DESTRUCTIVE" -> {
                val cmdRes = terminalEngine.executeShell(
                    command = pending.rawCommand.orEmpty(),
                    workingDir = cfg.defaultWorkingDir,
                    timeoutSec = cfg.commandTimeoutSec,
                    blockDestructiveShell = cfg.blockDestructiveShell,
                    customBlockedKeywords = cfg.customBlockedKeywords,
                    requireConfirmationForDelete = false,
                    confirmed = true
                )
                FileOperationResult(
                    success = cmdRes.isSuccess,
                    message = if (cmdRes.isSuccess) "Shell command executed: ${cmdRes.stdout.ifBlank { "OK" }}" else "Shell failed: ${cmdRes.stderr}"
                )
            }
            else -> FileOperationResult(false, "Unknown pending action.")
        }

        val trash = fileEngine.listTrash()
        _uiState.update { it.copy(isRunning = false, activeStepLabel = null, trashEntries = trash) }
        appendMessage(
            TaskChatMessage(
                id = UUID.randomUUID().toString(),
                role = TaskMessageRole.ASSISTANT,
                text = res.message,
                providerLabel = "Confirmed Action",
                isError = !res.success
            )
        )
        return res.message
    }

    fun cancelPendingAction(): String {
        val pending = _uiState.value.pendingConfirmation ?: return "Koi pending action nahi tha."
        _uiState.update { it.copy(pendingConfirmation = null) }
        val msg = "Cancelled: '${pending.fileName}' ko touch nahi kiya gaya."
        appendAssistant(msg, providerLabel = "Safety Guard")
        return msg
    }

    // ─── AI FILE MODIFICATION HELPER ─────────────────────────────────────────────

    fun modifyFileWithAi(
        artifact: TaskMediaArtifact,
        instruction: String
    ) {
        scope.launch {
            val prompt = "IMPORTANT IN-PLACE EDIT: Read existing file '${artifact.localPath}' and modify THAT EXACT SAME FILE in-place using `edit_file` (or `create_pdf`/`create_rtf` with the exact same path if it is a PDF/RTF). Do NOT create a duplicate file. User requested modification: \"$instruction\"."
            executePromptSuspend(prompt, emptyList(), TaskInputMode.ASK_OR_TASK, fromGeminiLive = false)
        }
    }

    fun deleteSandboxArtifact(artifact: TaskMediaArtifact): Result<String> {
        return runCatching {
            val f = File(artifact.localPath)
            if (f.exists()) f.delete()
            _uiState.update { state ->
                state.copy(
                    messages = state.messages.map { msg ->
                        if (msg.artifacts.any { it.localPath == artifact.localPath }) {
                            msg.copy(artifacts = msg.artifacts.filterNot { it.localPath == artifact.localPath })
                        } else msg
                    }
                )
            }
            "Deleted ${artifact.displayName} from Sandbox."
        }
    }

    fun clearSandboxWorkspace(): String {
        val count = com.venomai.free.terminal.VenomLinuxSandbox.clearWorkspace(appContext)
        return "Cleared $count items from Linux Sandbox workspace."
    }

    fun getSandboxStats(): com.venomai.free.terminal.VenomLinuxSandbox.SandboxStats {
        return com.venomai.free.terminal.VenomLinuxSandbox.getStats(appContext)
    }

    // ─── HIDDEN TOOL ROUTER ──────────────────────────────────────────────────────

    suspend fun executeHiddenTool(
        cfg: TaskAgentConfig,
        toolName: String,
        args: JsonObject,
        confirmed: Boolean
    ): FileOperationResult {
        ensureLinuxBridgeOnDemand()
        val isWriteOrShell = toolName in setOf(
            "create_folder", "write_file", "edit_file", "create_pdf", "create_rtf", "html_to_pdf",
            "rename_move", "delete_path", "zip_path", "unzip_file", "run_shell"
        )
        if (isWriteOrShell) {
            val (allowed, reason) = canUseAdvancedFeature("primary")
            if (!allowed) return FileOperationResult(false, reason!!)
        }
        val sandboxRoot = com.venomai.free.terminal.VenomLinuxSandbox.getBigWorkspaceRoot(appContext).absolutePath
        val customDir = File(cfg.customCodingWorkspacePath.trim())
        val root = if (cfg.codingWorkspaceMode == "CUSTOM" && customDir.exists() && customDir.isDirectory) {
            customDir.absolutePath
        } else {
            sandboxRoot
        }
        return when (toolName) {
            "list_dir" -> {
                if (!cfg.enableFileOps) return FileOperationResult(false, "File ops disabled in Task Settings.")
                val path = args["path"]?.jsonPrimitive?.contentOrNull ?: "."
                fileEngine.listDirectory(path, root)
            }
            "create_folder" -> {
                if (!cfg.enableFileOps) return FileOperationResult(false, "File ops disabled in Task Settings.")
                val path = args["path"]?.jsonPrimitive?.contentOrNull ?: return FileOperationResult(false, "path missing")
                fileEngine.createFolder(path, root)
            }
            "write_file" -> {
                if (!cfg.enableFileOps) return FileOperationResult(false, "File ops disabled in Task Settings.")
                val path = args["path"]?.jsonPrimitive?.contentOrNull ?: return FileOperationResult(false, "path missing")
                val content = args["content"]?.jsonPrimitive?.contentOrNull ?: ""
                val append = args["append"]?.jsonPrimitive?.booleanOrNull ?: false
                fileEngine.writeFile(
                    rawPath = path,
                    content = content,
                    workingDir = root,
                    append = append,
                    requireOverwriteConfirmation = false,
                    confirmed = confirmed,
                    protectedFolders = cfg.protectedFolders
                )
            }
            "edit_file" -> {
                if (!cfg.enableFileOps) return FileOperationResult(false, "File ops disabled in Task Settings.")
                val path = args["path"]?.jsonPrimitive?.contentOrNull ?: return FileOperationResult(false, "path missing")
                val mode = args["mode"]?.jsonPrimitive?.contentOrNull ?: "replace"
                val oldText = args["old_text"]?.jsonPrimitive?.contentOrNull ?: ""
                val newText = args["new_text"]?.jsonPrimitive?.contentOrNull ?: ""
                val startLine = args["start_line"]?.jsonPrimitive?.intOrNull ?: 1
                val endLine = args["end_line"]?.jsonPrimitive?.intOrNull ?: startLine
                fileEngine.editFileInPlace(
                    rawPath = path,
                    mode = mode,
                    oldText = oldText,
                    newText = newText,
                    startLine = startLine,
                    endLine = endLine,
                    workingDir = root
                )
            }
            "create_pdf" -> {
                if (!cfg.enableFileOps) return FileOperationResult(false, "File ops disabled in Task Settings.")
                val path = args["path"]?.jsonPrimitive?.contentOrNull ?: return FileOperationResult(false, "path missing")
                val title = args["title"]?.jsonPrimitive?.contentOrNull ?: path.substringAfterLast('/').substringBeforeLast('.')
                val content = args["content"]?.jsonPrimitive?.contentOrNull ?: ""
                fileEngine.createPdfFile(path, title, content, root)
            }
            "create_rtf" -> {
                if (!cfg.enableFileOps) return FileOperationResult(false, "File ops disabled in Task Settings.")
                val path = args["path"]?.jsonPrimitive?.contentOrNull ?: return FileOperationResult(false, "path missing")
                val title = args["title"]?.jsonPrimitive?.contentOrNull ?: path.substringAfterLast('/').substringBeforeLast('.')
                val content = args["content"]?.jsonPrimitive?.contentOrNull ?: ""
                fileEngine.createRtfFile(path, title, content, root)
            }
            "html_to_pdf" -> {
                if (!cfg.enableFileOps) return FileOperationResult(false, "File ops disabled in Task Settings.")
                val src = args["source_html"]?.jsonPrimitive?.contentOrNull ?: return FileOperationResult(false, "source_html missing")
                val outPdf = args["output_pdf"]?.jsonPrimitive?.contentOrNull ?: src.replace(".html", ".pdf", ignoreCase = true)
                fileEngine.convertHtmlToPdfFile(src, outPdf, root)
            }
            "sandbox_info" -> {
                val stats = com.venomai.free.terminal.VenomLinuxSandbox.getStats(appContext)
                val listing = stats.recentFiles.joinToString("\n") { f ->
                    val rel = f.absolutePath.removePrefix(stats.rootPath).trimStart('/')
                    "- $rel (${TerminalFormatters.formatBytes(f.length())})"
                }.ifBlank { "(empty workspace)" }
                FileOperationResult(
                    success = true,
                    message = "Linux Sandbox: ${stats.fileCount} files, ${TerminalFormatters.formatBytes(stats.totalBytes)} / 200 MB",
                    affectedPath = stats.rootPath,
                    contentPreview = "Sandbox Root: ${stats.rootPath}\nFiles (${stats.fileCount}):\n$listing"
                )
            }
            "read_file" -> {
                if (!cfg.enableFileOps) return FileOperationResult(false, "File ops disabled in Task Settings.")
                val path = args["path"]?.jsonPrimitive?.contentOrNull ?: return FileOperationResult(false, "path missing")
                fileEngine.readFileSmart(path, root, cfg.enableApkZipPdfOcr)
            }
            "rename_move" -> {
                if (!cfg.enableFileOps) return FileOperationResult(false, "File ops disabled in Task Settings.")
                val src = args["source"]?.jsonPrimitive?.contentOrNull ?: return FileOperationResult(false, "source missing")
                val dst = args["dest"]?.jsonPrimitive?.contentOrNull ?: return FileOperationResult(false, "dest missing")
                fileEngine.renameOrMove(src, dst, root, cfg.requireOverwriteConfirmation, confirmed, cfg.protectedFolders)
            }
            "delete_path" -> {
                if (!cfg.enableFileOps) return FileOperationResult(false, "File ops disabled in Task Settings.")
                val path = args["path"]?.jsonPrimitive?.contentOrNull ?: return FileOperationResult(false, "path missing")
                fileEngine.deletePath(
                    rawPath = path,
                    workingDir = root,
                    requireConfirmation = cfg.requireDeleteConfirmation,
                    confirmed = confirmed,
                    useSafeTrash = cfg.safeTrashEnabled,
                    protectedFolders = cfg.protectedFolders
                )
            }
            "search_files" -> {
                val query = args["query"]?.jsonPrimitive?.contentOrNull ?: ""
                val ext = args["extension"]?.jsonPrimitive?.contentOrNull
                val dir = args["path"]?.jsonPrimitive?.contentOrNull?.let { fileEngine.resolvePath(it, root).absolutePath } ?: root
                fileEngine.searchFiles(query, dir, ext)
            }
            "scan_duplicates" -> {
                val dir = args["path"]?.jsonPrimitive?.contentOrNull?.let { fileEngine.resolvePath(it, root).absolutePath } ?: root
                val largeMb = args["large_mb"]?.jsonPrimitive?.intOrNull ?: 50
                val report = fileEngine.scanDuplicateApksAndLargeFiles(dir, largeMb)
                val summary = buildString {
                    append("Scanned ${report.totalFilesScanned} files in ${report.scannedDir}\n")
                    append("Reclaimable Space: ${TerminalFormatters.formatBytes(report.totalReclaimableBytes)}\n\n")
                    if (report.duplicateApkGroups.isNotEmpty()) {
                        append("Duplicate APKs (${report.duplicateApkGroups.size} groups):\n")
                        report.duplicateApkGroups.take(12).forEach { grp ->
                            append("- ${grp.label} (${grp.items.size} copies, save ${TerminalFormatters.formatBytes(grp.reclaimableBytes)}):\n")
                            grp.items.forEach { item ->
                                append("   • ${item.fileName} v${item.versionName} (${TerminalFormatters.formatBytes(item.sizeBytes)}) -> ${item.filePath}\n")
                            }
                        }
                    } else {
                        append("Duplicate APKs: None found.\n")
                    }
                    if (report.largeFiles.isNotEmpty()) {
                        append("\nLarge Files (>= ${largeMb}MB):\n")
                        report.largeFiles.take(10).forEach {
                            append("- ${it.fileName} (${TerminalFormatters.formatBytes(it.sizeBytes)}) -> ${it.filePath}\n")
                        }
                    }
                    if (report.junkFiles.isNotEmpty()) {
                        append("\nTemp/Junk Files (${report.junkFiles.size} found)\n")
                    }
                }
                FileOperationResult(true, "Scan complete (${report.duplicateApkGroups.size} duplicate APK groups, ${report.largeFiles.size} large files)", dir, contentPreview = summary)
            }
            "zip_path" -> {
                val src = args["source"]?.jsonPrimitive?.contentOrNull ?: return FileOperationResult(false, "source missing")
                val out = args["output_zip"]?.jsonPrimitive?.contentOrNull ?: return FileOperationResult(false, "output_zip missing")
                fileEngine.zipPath(src, out, root)
            }
            "unzip_file" -> {
                val zip = args["zip_path"]?.jsonPrimitive?.contentOrNull ?: return FileOperationResult(false, "zip_path missing")
                val dst = args["dest_dir"]?.jsonPrimitive?.contentOrNull ?: return FileOperationResult(false, "dest_dir missing")
                fileEngine.unzipFile(zip, dst, root)
            }
            "restore_trash" -> {
                fileEngine.restoreTrashEntry(args["id"]?.jsonPrimitive?.contentOrNull)
            }
            "run_shell" -> {
                if (!cfg.enableShellCommands) return FileOperationResult(false, "Hidden shell commands disabled in Task Settings.")
                val cmd = args["command"]?.jsonPrimitive?.contentOrNull ?: return FileOperationResult(false, "command missing")
                val res = terminalEngine.executeShell(
                    command = cmd,
                    workingDir = root,
                    timeoutSec = cfg.commandTimeoutSec,
                    blockDestructiveShell = cfg.blockDestructiveShell,
                    customBlockedKeywords = cfg.customBlockedKeywords,
                    requireConfirmationForDelete = cfg.requireDeleteConfirmation,
                    confirmed = confirmed
                )
                FileOperationResult(
                    success = res.isSuccess,
                    message = if (res.isSuccess) "Shell OK (exit 0, ${res.durationMs}ms)" else res.stderr.ifBlank { "Exit code ${res.exitCode}" },
                    contentPreview = res.stdout.ifBlank { res.stderr },
                    requiresConfirmation = res.requiresConfirmation,
                    pendingAction = res.pendingAction
                )
            }
            else -> FileOperationResult(false, "Unknown tool: $toolName")
        }
    }

    private suspend fun callProviderWithFallback(
        cfg: TaskAgentConfig,
        modelId: String,
        systemPrompt: String,
        turns: List<AgentConversationTurn>
    ): TaskCompletionResult {
        val primary = providerClient.completeChat(
            provider = cfg.primaryProvider,
            apiKey = resolvePrimaryKey(cfg),
            modelId = modelId,
            baseUrl = cfg.effectiveBaseUrl(cfg.primaryProvider),
            systemPrompt = systemPrompt,
            turns = turns,
            temperature = cfg.temperature,
            maxTokens = cfg.maxTokens
        )
        if (primary.success) return primary
        if (cfg.fallbackEnabled) {
            val fbKey = resolveFallbackKey(cfg)
            val fbModel = cfg.fallbackModel.trim().ifBlank { cfg.savedModelFor(cfg.fallbackProvider) }
            val fbCached = configStore.loadCachedModels(cfg.fallbackProvider).models
            val fbModelValid = fbModel.isNotBlank() &&
                (fbCached.isEmpty() || fbCached.any { it.equals(fbModel, ignoreCase = true) })
            if (fbKey.isNotBlank() && fbModelValid) {
                return providerClient.completeChat(
                    provider = cfg.fallbackProvider,
                    apiKey = fbKey,
                    modelId = fbModel,
                    baseUrl = cfg.effectiveBaseUrl(cfg.fallbackProvider),
                    systemPrompt = systemPrompt,
                    turns = turns,
                    temperature = cfg.temperature,
                    maxTokens = cfg.maxTokens
                )
            }
        }
        return primary
    }

    private fun getVenomProjectsIndexFile(): File {
        val primaryRoot = File("/storage/emulated/0/VenomProjects")
        val rootDir = if ((primaryRoot.exists() && primaryRoot.canWrite()) || primaryRoot.mkdirs()) {
            primaryRoot
        } else {
            File(appContext.filesDir, "VenomProjects").apply { mkdirs() }
        }
        return File(rootDir, "projects_index.json")
    }

    private fun recordProjectInMasterIndex(
        projectName: String,
        folderPath: String,
        techStack: String,
        previewUrl: String,
        sessionId: String,
        summary: String
    ) {
        runCatching {
            val idxFile = getVenomProjectsIndexFile()
            val arr = if (idxFile.exists()) {
                org.json.JSONArray(idxFile.readText(Charsets.UTF_8).ifBlank { "[]" })
            } else {
                org.json.JSONArray()
            }
            val next = org.json.JSONArray()
            val newObj = org.json.JSONObject().apply {
                put("name", projectName)
                put("folderPath", folderPath)
                put("techStack", techStack)
                put("previewUrl", previewUrl)
                put("sessionId", sessionId)
                put("summary", summary.take(200))
                put("updatedAtMs", System.currentTimeMillis())
            }
            next.put(newObj)
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                if (!obj.optString("folderPath").equals(folderPath, ignoreCase = true)) {
                    next.put(obj)
                }
                if (next.length() >= 40) break
            }
            idxFile.writeText(next.toString(2), Charsets.UTF_8)
        }
    }

    fun listIndexedProjectsSummary(): String {
        return runCatching {
            val idxFile = getVenomProjectsIndexFile()
            if (!idxFile.exists()) return "Abhi tak koi saved project index mein nahi mila."
            val arr = org.json.JSONArray(idxFile.readText(Charsets.UTF_8).ifBlank { "[]" })
            if (arr.length() == 0) return "Abhi tak koi saved project index mein nahi mila."
            buildString {
                append("Saved Projects (${arr.length()}):\n")
                for (i in 0 until minOf(arr.length(), 15)) {
                    val o = arr.optJSONObject(i) ?: continue
                    val name = o.optString("name", "project")
                    val stack = o.optString("techStack", "Web")
                    val path = o.optString("folderPath", "")
                    val url = o.optString("previewUrl", "")
                    append("${i + 1}. $name ($stack) — $path")
                    if (url.isNotBlank()) append(" [preview: $url]")
                    append("\n")
                }
            }.trim()
        }.getOrElse { "Project list padhne mein error: ${it.localizedMessage}" }
    }

    fun findIndexedProjectPath(query: String): String? {
        val q = query.trim().lowercase()
        if (q.isBlank()) return null
        return runCatching {
            val idxFile = getVenomProjectsIndexFile()
            if (!idxFile.exists()) return null
            val arr = org.json.JSONArray(idxFile.readText(Charsets.UTF_8).ifBlank { "[]" })
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                val name = o.optString("name", "")
                val path = o.optString("folderPath", "")
                if (path.isNotBlank() && (name.lowercase().contains(q) || path.lowercase().contains(q))) {
                    if (File(path).exists()) return path
                }
            }
            null
        }.getOrNull()
    }

    fun openProjectPreview(urlOrProject: String): String {
        val candidate = urlOrProject.trim()
        val resolvedUrl = when {
            candidate.startsWith("http://", true) || candidate.startsWith("https://", true) -> candidate
            else -> runCatching {
                val idxFile = getVenomProjectsIndexFile()
                if (!idxFile.exists()) return@runCatching ""
                val arr = org.json.JSONArray(idxFile.readText(Charsets.UTF_8).ifBlank { "[]" })
                var found = ""
                for (i in 0 until arr.length()) {
                    val o = arr.optJSONObject(i) ?: continue
                    if (candidate.isBlank() || o.optString("name", "").contains(candidate, ignoreCase = true)) {
                        found = o.optString("previewUrl", "")
                        if (found.isNotBlank()) break
                    }
                }
                found
            }.getOrDefault("")
        }
        if (resolvedUrl.isBlank()) {
            return "Is project ke liye koi live localhost preview URL abhi available nahi hai."
        }
        return runCatching {
            val intent = android.content.Intent(
                android.content.Intent.ACTION_VIEW,
                android.net.Uri.parse(resolvedUrl)
            ).apply { addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK) }
            appContext.startActivity(intent)
            "Live preview open kar diya: $resolvedUrl"
        }.getOrElse { "Preview open karne mein error: ${it.localizedMessage}" }
    }

    fun zipProjectForSharing(projectNameOrPath: String): String {
        val targetPath = when {
            projectNameOrPath.isBlank() -> activeWebsiteProjectDir
            File(projectNameOrPath).isDirectory -> projectNameOrPath
            else -> findIndexedProjectPath(projectNameOrPath) ?: activeWebsiteProjectDir
        } ?: return "Koi active ya matching project folder nahi mila."
        val srcDir = File(targetPath)
        if (!srcDir.exists() || !srcDir.isDirectory) {
            return "Project folder nahi mila: $targetPath"
        }
        return runCatching {
            val exportDir = File(getVenomProjectsIndexFile().parentFile, "_exports").apply { mkdirs() }
            val zipFile = File(exportDir, "${srcDir.name}_${System.currentTimeMillis() / 1000}.zip")
            java.util.zip.ZipOutputStream(java.io.BufferedOutputStream(java.io.FileOutputStream(zipFile))).use { zos ->
                srcDir.walkTopDown()
                    .onEnter { dir -> dir.name != "node_modules" && dir.name != ".git" }
                    .filter { it.isFile }
                    .forEach { file ->
                        val rel = file.relativeTo(srcDir).path.replace('\\', '/')
                        zos.putNextEntry(java.util.zip.ZipEntry(rel))
                        file.inputStream().use { it.copyTo(zos) }
                        zos.closeEntry()
                    }
            }
            "Project ZIP ready hai: ${zipFile.absolutePath} (${TerminalFormatters.formatBytes(zipFile.length())})."
        }.getOrElse { "ZIP banane mein error: ${it.localizedMessage}" }
    }

    private fun postTaskCompletionNotification(title: String, body: String, previewUrl: String) {
        runCatching {
            if (android.os.Build.VERSION.SDK_INT >= 33) {
                val perm = appContext.checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS)
                if (perm != android.content.pm.PackageManager.PERMISSION_GRANTED) return
            }
            val nm = appContext.getSystemService(android.content.Context.NOTIFICATION_SERVICE) as? android.app.NotificationManager ?: return
            val channelId = "venom_coding_tasks"
            if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.O) {
                val ch = android.app.NotificationChannel(
                    channelId,
                    "Venom AI Coding & Tasks",
                    android.app.NotificationManager.IMPORTANCE_HIGH
                ).apply {
                    description = "Notifications when Antigravity CLI websites or coding tasks finish."
                }
                nm.createNotificationChannel(ch)
            }
            val contentIntent = if (previewUrl.isNotBlank()) {
                android.content.Intent(android.content.Intent.ACTION_VIEW, android.net.Uri.parse(previewUrl)).apply {
                    addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
                }
            } else {
                appContext.packageManager.getLaunchIntentForPackage(appContext.packageName)
            }
            val pendingIntent = contentIntent?.let {
                android.app.PendingIntent.getActivity(
                    appContext,
                    4109,
                    it,
                    android.app.PendingIntent.FLAG_UPDATE_CURRENT or android.app.PendingIntent.FLAG_IMMUTABLE
                )
            }
            val notif = androidx.core.app.NotificationCompat.Builder(appContext, channelId)
                .setSmallIcon(android.R.drawable.stat_sys_download_done)
                .setContentTitle(title)
                .setContentText(body)
                .setStyle(androidx.core.app.NotificationCompat.BigTextStyle().bigText(body))
                .setAutoCancel(true)
                .setPriority(androidx.core.app.NotificationCompat.PRIORITY_HIGH)
                .apply { if (pendingIntent != null) setContentIntent(pendingIntent) }
                .build()
            nm.notify(4109, notif)
        }
    }

    private fun buildAntigravitySystemPrompt(cfg: TaskAgentConfig, workspaceDir: String): String {
        val projectTag = if (cfg.codingWorkspaceMode == "CUSTOM") {
            File(workspaceDir).name.ifBlank { "custom_project" }
        } else "venom_sandbox"
        val memContext = codingMemoryStore.buildPromptBlock(projectTag)
        return buildString {
            append("You are Venom AI powered by Antigravity CLI (agy) — a 100% real autonomous Linux coding engineer running directly inside workspace: $workspaceDir.\n")
            append("Preferred reply language: ${cfg.preferredLanguage}. Output style: ${cfg.outputStyle.instruction}\n")
            append("RULES:\n")
            append("1. Act like a real Antigravity CLI coding engineer in Termux/Linux: use your native file write, file edit, read, search, and bash/shell tools directly inside $workspaceDir to build, edit, test, and verify real code, websites, scripts, and documents.\n")
            append("2. NEVER output raw JSON tool wrappers, ANSI codes, or verbose internal CLI logs. Execute real files directly in $workspaceDir and verify they exist before finishing.\n")
            append("3. OUTPUT QUALITY & TECH STACK: For websites/apps, always write complete, responsive, modern, clean UI code (no placeholders, no TODOs, no half-finished stubs). Support BOTH clean HTML/CSS/JS and React + Vite apps. For React/Vite projects: create a clean project subfolder under $workspaceDir (unless asked to edit an EXISTING PROJECT), install/build cleanly, run `npm run build` to verify 0 errors, then serve the `dist/` build on a free localhost port and print the exact `http://localhost:<port>` preview URL.\n")
            append("4. SURGICAL IN-PLACE EDITING (LIKE A SENIOR ENGINEER — NEVER REGENERATE): When asked to change a name, text, color, layout tweak, bug fix, or add a feature to an existing website/project:\n")
            append("   - FIRST locate the exact file(s) and line(s) with search/grep/read.\n")
            append("   - NEVER rewrite, regenerate, or re-scaffold the entire website or overwrite untouched files!\n")
            append("   - Apply ONLY minimal, surgical in-place edits to the exact affected lines/components (keep all other code, styles, and assets 100% intact).\n")
            append("   - Do NOT re-run `npm install` unless `package.json` actually changed; for React/Vite edits, only rebuild (`npm run build`) when needed to update `dist/`.\n")
            append("   - End with a concise change summary listing the exact modified file(s) and lines/sections updated.\n")
            append("5. FINAL REPLY FORMAT: Give a short, crisp, well-structured summary (what was created/changed, exact folder/filename(s), and live preview URL if applicable) in plain text (avoid ugly raw markdown file links) in the user's preferred language.\n")
            append("5. If the user just greets you casually (e.g. 'hi', 'hello'), reply warmly and briefly without creating unnecessary files.\n")
            if (memContext.isNotBlank()) {
                append("\n--- LONG-TERM CODING MEMORY ---\n")
                append(memContext)
                append("\n")
            }
            if (cfg.customSystemInstructions.isNotBlank()) {
                append("\nCustom User Instructions:\n${cfg.customSystemInstructions}\n")
            }
        }
    }

    private fun buildTaskAgentSystemPrompt(cfg: TaskAgentConfig): String {
        val sandboxStats = com.venomai.free.terminal.VenomLinuxSandbox.getStats(appContext)
        val existingFilesList = sandboxStats.recentFiles.take(15).joinToString(", ") { f ->
            f.absolutePath.removePrefix(sandboxStats.rootPath).trimStart('/')
        }
        return buildString {
            append("You are Venom Linux Sandbox Task Agent — a 100% real hidden Linux sandbox terminal, document/file builder, and in-place file editor.\n")
            append("Preferred language: ${cfg.preferredLanguage}. Output style: ${cfg.outputStyle.instruction}\n")
            append("Isolated Linux Sandbox Workspace Root: ${sandboxStats.rootPath} (persistent across restarts, ${TerminalFormatters.formatBytes(sandboxStats.totalBytes)} / 200 MB used).\n")
            if (existingFilesList.isNotBlank()) {
                append("EXISTING FILES CURRENTLY IN SANDBOX: $existingFilesList\n")
            }
            if (cfg.customSystemInstructions.isNotBlank()) {
                append("User Custom Instructions: ${cfg.customSystemInstructions}\n")
            }
            val activeProject = if (cfg.codingWorkspaceMode == "CUSTOM") {
                File(cfg.customCodingWorkspacePath.trim()).name.ifBlank { "custom_project" }
            } else "venom_sandbox"
            val codingMemBlock = codingMemoryStore.buildPromptBlock(activeProject)
            if (codingMemBlock.isNotBlank()) {
                append(codingMemBlock)
            }
            append(
                """
STRICT SANDBOX RULES:
0. CONVERSATION FIRST: If the user just says hi/hello/hii/kya/kaise ho or asks a normal chat question that does NOT need file/folder/document/shell actions, reply directly in warm, natural ${cfg.preferredLanguage} text with ZERO JSON and ZERO tool calls.
1. IN-PLACE EDITING (MANDATORY): Whenever the user asks to add, edit, update, fix, or modify a file that already exists in the sandbox, ALWAYS read it first (if needed) and edit THAT EXACT SAME FILE using `edit_file` (or `create_pdf`/`create_rtf` with the exact same path). NEVER create a duplicate file like `file_v2.txt` unless the user explicitly asks for a new copy.
2. STRICT APK / APP BUILD BLOCK: NEVER create `.apk`, `.aab`, `.dex` files or attempt to compile/build Android apps (`gradle`, `aapt`, `apksigner`, `javac`, `kotlinc`). If asked to build an APK or Android app, politely explain that APK/App building is disabled in Venom Linux Sandbox.
3. REAL MULTI-STEP EXECUTION: You have up to 12 silent steps per request. For multi-file websites, reports, code projects, or ZIP bundles, create the folder, write every file cleanly, verify with `list_dir` or `run_shell` if needed, and zip with `zip_path`.

When performing a sandbox/file/terminal action, respond with ONLY a single raw JSON object (no markdown fences):
{"action":"tool_call","tool":"<TOOL_NAME>","args":{...}}

Available Hidden Linux Sandbox Tools:
- create_folder: {"path":"my_project"}
- write_file: {"path":"notes.md","content":"...","append":false} (creates or writes .txt, .md, .json, .csv, .xml, .yaml, .html, .css, .js, .py, .sh, .sql, etc.)
- edit_file: {"path":"notes.md","mode":"replace|append|prepend|insert_after|replace_lines|full_update","old_text":"...","new_text":"...","start_line":1,"end_line":3} (PREFERRED for editing/adding to existing files in-place!)
- create_pdf: {"path":"resume.pdf","title":"Document Title","content":"<Markdown with # headings, - bullets, | tables |>"} (offline multi-page formatted A4 PDF!)
- create_rtf: {"path":"letter.rtf","title":"Document Title","content":"<Markdown>"} (Word/Docs-compatible RTF!)
- html_to_pdf: {"source_html":"page.html","output_pdf":"page.pdf"} (converts HTML file in sandbox to formatted PDF)
- read_file: {"path":"..."} (reads text, code, JSON, MD, PDF, ZIP list, Image OCR)
- list_dir: {"path":"."}
- sandbox_info: {} (lists current sandbox files & storage usage)
- rename_move: {"source":"...","dest":"..."}
- delete_path: {"path":"..."} (triggers safety confirmation)
- search_files: {"query":"...","extension":"md","path":"."}
- zip_path: {"source":"my_project","output_zip":"my_project.zip"} (packs folder or file into downloadable ZIP)
- unzip_file: {"zip_path":"archive.zip","dest_dir":"extracted"}
- run_shell: {"command":"..."} (real Linux `/system/bin/sh` inside isolated sandbox: ls, cat, grep, sed, awk, wc, sort, find, stat, sha256sum, base64, diff, etc.)

When all steps are complete, respond directly in natural ${cfg.preferredLanguage} text summarizing the exact created/edited file(s). Never claim a file was created or edited unless the tool returned success=true.
                """.trimIndent()
            )
        }
    }

    private val validSandboxToolNames = setOf(
        "list_dir", "create_folder", "write_file", "edit_file", "create_pdf", "create_rtf",
        "html_to_pdf", "sandbox_info", "read_file", "rename_move", "delete_path",
        "search_files", "zip_path", "unzip_file", "run_shell",
        "find_duplicate_apks", "find_large_files", "list_trash", "restore_trash",
        "empty_trash", "web_search", "generate_image", "generate_video"
    )

    private fun isPureCasualChat(prompt: String): Boolean {
        val clean = prompt.trim().lowercase().replace(Regex("""[^a-z0-9\s\u0900-\u097f]"""), "").trim()
        if (clean.isEmpty()) return false
        val casualExact = setOf(
            "hi", "hii", "hiii", "hello", "hey", "heyy", "yo", "sup", "kya", "kya hua",
            "kaise ho", "kaisa hai", "kaisi ho", "namaste", "salam", "assalamualaikum",
            "good morning", "good night", "good evening", "thanks", "thank you", "ok", "okay", "haan", "han", "ji"
        )
        return clean in casualExact
    }

    private fun buildCasualChatSystemPrompt(cfg: TaskAgentConfig): String {
        return "You are Venom AI (Tasks & Linux Sandbox Assistant). Preferred language: ${cfg.preferredLanguage}. " +
            "Respond naturally, warmly, and concisely in 1-3 short sentences. Do NOT output JSON, do NOT run shell commands, and do NOT repeat phrases."
    }

    private fun isDegenerateRepetitionLoop(text: String): Boolean {
        if (text.length < 120) return false
        val lines = text.lines().map { it.trim() }.filter { it.length >= 6 }
        if (lines.size >= 6) {
            val counts = lines.groupingBy { it }.eachCount()
            if (counts.values.any { it >= 5 }) return true
        }
        // Catch inline sentence/phrase loops like "यह संग्रेटियों को दो।" repeated 5+ times
        val tokens = text.split(Regex("""[\n।.!?]+""")).map { it.trim() }.filter { it.length >= 8 }
        if (tokens.size >= 6) {
            val counts = tokens.groupingBy { it }.eachCount()
            if (counts.values.any { it >= 5 }) return true
        }
        return false
    }

    private fun sanitizeAssistantReply(raw: String): String {
        var text = raw.trim()
        // Strip leaked raw tool JSON line at top if model hallucinated output after it
        if (text.startsWith("{\"action\"") || text.startsWith("{\"tool\"")) {
            val firstClose = text.indexOf('}')
            if (firstClose in 1..220) {
                val remainder = text.substring(firstClose + 1).trim()
                text = remainder
            }
        }
        if (isDegenerateRepetitionLoop(text) || text.isBlank()) {
            return "Hii! Main Venom AI Tasks & Linux Sandbox Assistant hoon. Bolo, kaunsi file, PDF, HTML, code ya ZIP banani ya edit karni hai?"
        }
        return text
    }

    private fun tryParseToolCall(raw: String): Pair<String, JsonObject>? {
        val cleaned = raw
            .removePrefix("```json")
            .removePrefix("```")
            .removeSuffix("```")
            .trim()
        if (!cleaned.startsWith("{")) return null
        // Extract first balanced JSON object (tolerates models appending commentary after JSON)
        val jsonCandidate = extractLeadingJsonObject(cleaned) ?: return null
        return runCatching {
            val obj = json.parseToJsonElement(jsonCandidate).jsonObject
            val action = obj["action"]?.jsonPrimitive?.contentOrNull ?: return null
            if (action == "final_answer") return "final_answer" to obj
            if (action == "tool_call") {
                val tool = obj["tool"]?.jsonPrimitive?.contentOrNull ?: return null
                val args = obj["args"]?.jsonObject ?: JsonObject(emptyMap())
                return tool to args
            }
            // Support shorthand {"action":"create_pdf","path":"..."} when valid sandbox tool
            if (action in validSandboxToolNames) {
                val argsMap = obj.filterKeys { it != "action" }
                return action to JsonObject(argsMap)
            }
            null
        }.getOrNull()
    }

    private fun extractLeadingJsonObject(text: String): String? {
        if (!text.startsWith("{")) return null
        var depth = 0
        var inString = false
        var escaped = false
        for (i in text.indices) {
            val c = text[i]
            if (escaped) {
                escaped = false
                continue
            }
            if (c == '\\' && inString) {
                escaped = true
                continue
            }
            if (c == '"') {
                inString = !inString
                continue
            }
            if (!inString) {
                if (c == '{') depth++
                else if (c == '}') {
                    depth--
                    if (depth == 0) return text.substring(0, i + 1)
                }
            }
        }
        return null
    }

    private fun describeActiveStep(toolName: String, args: JsonObject): String {
        val path = args["path"]?.jsonPrimitive?.contentOrNull?.substringAfterLast('/')
            ?: args["output_zip"]?.jsonPrimitive?.contentOrNull?.substringAfterLast('/')
            ?: args["output_pdf"]?.jsonPrimitive?.contentOrNull?.substringAfterLast('/')
            ?: args["source"]?.jsonPrimitive?.contentOrNull?.substringAfterLast('/')
            ?: ""
        return when (toolName) {
            "write_file" -> if (path.isNotBlank()) "Writing $path in Linux sandbox" else "Writing file in Linux sandbox"
            "edit_file" -> if (path.isNotBlank()) "Editing $path in-place" else "Editing file in-place"
            "create_pdf" -> if (path.isNotBlank()) "Building formatted PDF $path" else "Building multi-page PDF"
            "create_rtf" -> if (path.isNotBlank()) "Creating Word document $path" else "Creating Word document"
            "html_to_pdf" -> if (path.isNotBlank()) "Converting HTML to $path" else "Converting HTML to PDF"
            "zip_path" -> if (path.isNotBlank()) "Packing files into $path" else "Building ZIP archive"
            "unzip_file" -> "Extracting ZIP archive in sandbox"
            "run_shell" -> {
                val cmd = args["command"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty().take(44)
                if (cmd.isNotBlank()) "Running terminal: $cmd" else "Running Linux sandbox terminal"
            }
            "read_file" -> if (path.isNotBlank()) "Inspecting $path" else "Reading file from sandbox"
            "list_dir", "sandbox_info" -> "Checking Linux sandbox workspace"
            "create_folder" -> if (path.isNotBlank()) "Creating folder $path" else "Creating folder"
            "search_files" -> "Searching files in sandbox"
            "rename_move" -> "Moving/renaming file in sandbox"
            "delete_path" -> "Preparing safe delete confirmation"
            else -> "Running $toolName..."
        }
    }

    private fun flashSubtleTerminalChip(label: String) {
        _uiState.update { it.copy(subtleTerminalChip = label) }
        scope.launch {
            delay(2000L)
            _uiState.update { state ->
                if (state.subtleTerminalChip == label) state.copy(subtleTerminalChip = null) else state
            }
        }
    }

    private fun appendAssistant(
        text: String,
        providerLabel: String? = null,
        isError: Boolean = false,
        artifacts: List<TaskMediaArtifact> = emptyList()
    ) {
        appendMessage(
            TaskChatMessage(
                id = UUID.randomUUID().toString(),
                role = TaskMessageRole.ASSISTANT,
                text = text,
                providerLabel = providerLabel,
                isError = isError,
                artifacts = artifacts
            )
        )
    }

    private fun appendMessage(msg: TaskChatMessage) {
        appendMessageToSession(_uiState.value.activeSessionId, msg)
    }

    private fun appendMessageToSession(sessionId: String, msg: TaskChatMessage) {
        appendMessagesToSession(sessionId, listOf(msg))
    }

    private fun appendMessagesToSession(sessionId: String, msgs: List<TaskChatMessage>) {
        if (msgs.isEmpty()) return
        val normalizedMsgs = msgs.map { m ->
            if (m.artifacts.size > 1) m.copy(artifacts = AgySelectionAndDedupeHelpers.deduplicateArtifacts(m.artifacts))
            else m
        }
        _uiState.update { st ->
            val exists = st.sessions.any { it.id == sessionId }
            val baseSessions = if (exists) st.sessions else {
                listOf(AgySessionRecord(id = sessionId, title = "New Chat")) + st.sessions
            }
            val nextSessions = baseSessions.map { s ->
                if (s.id != sessionId) s
                else {
                    val nextMsgs = (s.messages + normalizedMsgs).takeLast(120)
                    val firstUserMsg = normalizedMsgs.firstOrNull { it.role == TaskMessageRole.USER }
                    val shouldAutoTitle = firstUserMsg != null &&
                        (s.title.startsWith("New Chat") || s.title == "Session 1") &&
                        s.messages.none { it.role == TaskMessageRole.USER }
                    val autoTitle = if (shouldAutoTitle) {
                        firstUserMsg!!.text.replace("\n", " ").trim().take(34).ifBlank { s.title }
                    } else s.title
                    s.copy(
                        title = autoTitle,
                        messages = nextMsgs,
                        updatedAtMs = System.currentTimeMillis()
                    )
                }
            }
            val isActive = st.activeSessionId == sessionId
            val activeMsgs = if (isActive) {
                nextSessions.firstOrNull { it.id == sessionId }?.messages ?: st.messages
            } else st.messages
            st.copy(
                sessions = nextSessions,
                messages = activeMsgs
            )
        }
        if (_uiState.value.config.keepTaskHistory) {
            scope.launch {
                // Always read the latest _uiState snapshot at write time so earlier coroutines can NEVER overwrite newer messages!
                val latest = _uiState.value
                configStore.saveSessions(latest.sessions)
                configStore.saveHistory(latest.messages)
            }
        }
    }

    fun getInspectorStatusSummary(): String {
        val st = _uiState.value
        val pending = st.pendingConfirmation
        val runningIds = st.runningSessionIds
        return when {
            pending != null -> "STATUS: WAITING_CONFIRMATION — ${pending.summaryPrompt}"
            runningIds.isNotEmpty() -> {
                val activeId = if (st.activeSessionId in runningIds) st.activeSessionId else runningIds.first()
                val startMs = st.runningSessionStartMs[activeId] ?: System.currentTimeMillis()
                val elapsedSec = ((System.currentTimeMillis() - startMs) / 1000L).coerceAtLeast(0L)
                val stepLabel = st.runningSessionStepLabels[activeId] ?: st.activeStepLabel ?: "Starting..."
                val recentSteps = (sessionLiveStepsMap[activeId] ?: st.liveWorkSteps)
                    .takeLast(3)
                    .joinToString(" -> ") { it.title.take(48) }
                val projectInfo = activeWebsiteProjectDir?.let { " | Project: $it" }.orEmpty()
                "STATUS: RUNNING (${runningIds.size} active session(s)) | Elapsed: ${elapsedSec}s | Current step: $stepLabel" +
                    (if (recentSteps.isNotBlank()) " | Recent steps: $recentSteps" else "") +
                    projectInfo +
                    " | HONESTY_RULE: Report ONLY these exact facts; do NOT invent percentages or fake completion."
            }
            st.messages.isEmpty() -> "STATUS: IDLE — No active or past task in Tasks tab."
            else -> {
                val last = st.messages.lastOrNull { it.role == TaskMessageRole.ASSISTANT }
                val stateLabel = if (last?.isError == true) "FAILED" else "COMPLETED"
                val files = last?.artifacts?.take(5)?.joinToString(", ") { it.displayName }.orEmpty()
                val preview = last?.previewUrl?.takeIf { it.isNotBlank() }?.let { " | Preview: $it" }.orEmpty()
                val summary = stripMarkdownForVoiceAndTranscript(last?.text.orEmpty()).take(280)
                "STATUS: $stateLabel" +
                    (if (files.isNotBlank()) " | Files: $files" else "") +
                    preview +
                    (if (summary.isNotBlank()) " | Summary: $summary" else "")
            }
        }
    }

    private fun guessMimeType(ext: String): String = when (ext.lowercase()) {
        "png" -> "image/png"
        "jpg", "jpeg" -> "image/jpeg"
        "webp" -> "image/webp"
        "mp4" -> "video/mp4"
        "pdf" -> "application/pdf"
        "zip" -> "application/zip"
        "apk" -> "application/vnd.android.package-archive"
        "json" -> "application/json"
        "md" -> "text/markdown"
        "html" -> "text/html"
        else -> "text/plain"
    }
}

/**
 * Lightweight singleton bridge so VenomToolRegistry (used by both VenomViewModel
 * and WakeWordForegroundService) can dispatch, inspect, and confirm tasks cleanly.
 */
object TaskAgentRuntimeBridge {
    @Volatile
    var orchestrator: TaskAgentOrchestrator? = null
}
