package com.venomai.free.antigravity

import android.app.Application
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.util.Base64
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.venomai.free.antigravity.agent.AntigravityAgentEngine
import com.venomai.free.antigravity.auth.AntigravityAuthManager
import com.venomai.free.antigravity.auth.OAuthFlowResult
import com.venomai.free.antigravity.runtime.AntigravityBridgeClient
import com.venomai.free.antigravity.runtime.AntigravityShellRuntime
import com.venomai.free.antigravity.runtime.LocalWebsiteServer
import com.venomai.free.antigravity.storage.AntigravityWorkspaceRepository
import com.venomai.free.data.storage.SecurePreferences
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.UUID

class AntigravityViewModel(application: Application) : AndroidViewModel(application) {

    private val appContext = application.applicationContext
    private val prefs = SecurePreferences(appContext)
    private val repository = AntigravityWorkspaceRepository(appContext)
    private val authManager = AntigravityAuthManager()
    private val shellRuntime = AntigravityShellRuntime()
    private val bridgeClient = AntigravityBridgeClient()
    private val agentEngine = AntigravityAgentEngine(repository, shellRuntime, authManager)
    private val previewServer = LocalWebsiteServer()

    private val _uiState = MutableStateFlow(AntigravityUiState())
    val uiState: StateFlow<AntigravityUiState> = _uiState.asStateFlow()

    init {
        loadInitialState()
        startIdeBridge()
    }

    private fun loadInitialState() {
        val projects = repository.loadProjects().ifEmpty {
            listOf(repository.createProject("Antigravity Starter", AntigravityTemplate.REACT_18))
        }
        val activeProj = projects.firstOrNull()
        val files = activeProj?.let { repository.listProjectFiles(it) } ?: emptyList()
        val firstFile = files.firstOrNull { !it.isDirectory }
        val firstContent = if (activeProj != null && firstFile != null) {
            repository.readFile(activeProj, firstFile.relativePath).orEmpty()
        } else ""

        val sessions = repository.loadSessions().ifEmpty {
            listOf(
                AntigravityChatSession(
                    id = UUID.randomUUID().toString().take(8),
                    title = "New Coding Session",
                    projectId = activeProj?.id.orEmpty(),
                    modelId = prefs.loadAntigravityModelId()
                )
            ).also { repository.saveSessions(it) }
        }

        val account = prefs.loadAntigravityAccount()
        val usage = repository.loadUsage()
        val permissions = repository.loadPermissions()
        val selectedModel = prefs.loadAntigravityModelId()

        _uiState.update {
            it.copy(
                selectedModelId = selectedModel,
                account = account,
                usage = usage,
                permissions = permissions,
                projects = projects,
                activeProject = activeProj,
                projectFiles = files,
                openFilePath = firstFile?.relativePath.orEmpty(),
                openFileContent = firstContent,
                sessions = sessions,
                activeSessionId = sessions.first().id,
                currentTerminalDir = activeProj?.rootPath.orEmpty(),
                terminalLines = listOf(
                    TerminalLine(
                        id = "boot",
                        text = "Venom Antigravity In-App Shell ready. Type 'help' for curl, npm, unzip, tar, git, and sh."
                    )
                )
            )
        }
    }

    fun navigate(route: AntigravityRoute) {
        _uiState.update { it.copy(currentRoute = route) }
        if (route == AntigravityRoute.PREVIEW) {
            startOrRefreshPreview()
        }
    }

    fun consumeBanner() {
        _uiState.update { it.copy(statusBanner = null) }
    }

    fun selectModel(modelId: String) {
        prefs.saveAntigravityModelId(modelId)
        _uiState.update { it.copy(selectedModelId = modelId, statusBanner = "Model set to $modelId") }
    }

    // --- Chrome OAuth + Token Paste + Free API Key ---

    fun startChromeOAuth(
        context: Context,
        clientId: String,
        clientSecret: String,
        includeGenerativeScope: Boolean
    ) {
        val updatedAcct = _uiState.value.account.copy(
            oauthClientId = clientId.trim(),
            oauthClientSecret = clientSecret.trim(),
            isAuthenticating = true,
            authStatusMessage = "Opening Chrome for Google account picker...",
            lastAuthError = ""
        )
        prefs.saveAntigravityAccount(updatedAcct)
        _uiState.update { it.copy(account = updatedAcct) }

        viewModelScope.launch {
            val result = authManager.startChromeOAuthAndAwait(
                context = context,
                clientId = clientId,
                clientSecret = clientSecret,
                includeGenerativeScope = includeGenerativeScope,
                onBrowserOpened = { session ->
                    _uiState.update {
                        it.copy(
                            account = it.account.copy(
                                authStatusMessage = "Chrome opened! Pick your Google account. Listening on ${session.redirectUri} (or paste code/token below)."
                            )
                        )
                    }
                }
            )
            when (result) {
                is OAuthFlowResult.Success -> {
                    prefs.saveAntigravityAccount(result.account)
                    _uiState.update {
                        it.copy(
                            account = result.account,
                            statusBanner = result.account.authStatusMessage
                        )
                    }
                }
                is OAuthFlowResult.Failure -> {
                    val failAcct = _uiState.value.account.copy(
                        isAuthenticating = false,
                        lastAuthError = result.message
                    )
                    _uiState.update { it.copy(account = failAcct) }
                }
            }
        }
    }

    fun submitManualTokenOrCode(rawInput: String) {
        _uiState.update {
            it.copy(
                account = it.account.copy(
                    isAuthenticating = true,
                    lastAuthError = "",
                    authStatusMessage = "Verifying pasted token/code..."
                )
            )
        }
        viewModelScope.launch {
            val result = authManager.handleManualTokenOrCodePaste(rawInput, _uiState.value.account)
            when (result) {
                is OAuthFlowResult.Success -> {
                    prefs.saveAntigravityAccount(result.account)
                    _uiState.update {
                        it.copy(
                            account = result.account,
                            statusBanner = result.account.authStatusMessage
                        )
                    }
                }
                is OAuthFlowResult.Failure -> {
                    _uiState.update {
                        it.copy(
                            account = it.account.copy(
                                isAuthenticating = false,
                                lastAuthError = result.message
                            )
                        )
                    }
                }
            }
        }
    }

    fun saveFreeApiKey(apiKey: String) {
        val clean = apiKey.trim()
        val updated = _uiState.value.account.copy(
            authMode = if (clean.isNotBlank()) AntigravityAuthMode.FREE_API_KEY else AntigravityAuthMode.NONE,
            freeApiKey = clean,
            authStatusMessage = if (clean.isNotBlank()) "Free Gemini API Key active." else "API Key cleared.",
            lastAuthError = ""
        )
        prefs.saveAntigravityAccount(updated)
        _uiState.update { it.copy(account = updated, statusBanner = updated.authStatusMessage) }
    }

    fun signOutAccount() {
        authManager.stopCallbackServer()
        prefs.clearAntigravityAccount()
        val fresh = AntigravityAccountState()
        _uiState.update { it.copy(account = fresh, statusBanner = "Signed out of Antigravity Account.") }
    }

    // --- Sessions & Autonomous Agent Chat ---

    fun createNewSession() {
        val session = AntigravityChatSession(
            id = UUID.randomUUID().toString().take(8),
            title = "New Coding Session",
            projectId = _uiState.value.activeProject?.id.orEmpty(),
            modelId = _uiState.value.selectedModelId
        )
        val updated = listOf(session) + _uiState.value.sessions
        repository.saveSessions(updated)
        _uiState.update {
            it.copy(
                sessions = updated,
                activeSessionId = session.id,
                currentRoute = AntigravityRoute.CHAT
            )
        }
    }

    fun selectSession(sessionId: String) {
        _uiState.update { it.copy(activeSessionId = sessionId, currentRoute = AntigravityRoute.CHAT) }
    }

    fun deleteSession(sessionId: String) {
        val remaining = _uiState.value.sessions.filterNot { it.id == sessionId }.ifEmpty {
            listOf(
                AntigravityChatSession(
                    id = UUID.randomUUID().toString().take(8),
                    title = "New Coding Session",
                    projectId = _uiState.value.activeProject?.id.orEmpty(),
                    modelId = _uiState.value.selectedModelId
                )
            )
        }
        repository.saveSessions(remaining)
        val nextActive = if (_uiState.value.activeSessionId == sessionId) remaining.first().id else _uiState.value.activeSessionId
        _uiState.update { it.copy(sessions = remaining, activeSessionId = nextActive) }
    }

    fun sendAgentMessage(
        prompt: String,
        attachedFiles: List<String> = emptyList(),
        attachedImageUri: Uri? = null
    ) {
        val cleanPrompt = prompt.trim()
        if (cleanPrompt.isBlank() || _uiState.value.isAgentRunning) return

        viewModelScope.launch {
            val imageBase64 = attachedImageUri?.let { encodeImageUriToBase64(it) }
            val userMsg = AntigravityMessage(
                id = UUID.randomUUID().toString().take(8),
                role = "user",
                text = cleanPrompt,
                attachedFiles = attachedFiles,
                attachedImageName = attachedImageUri?.lastPathSegment,
                attachedImageBase64 = imageBase64
            )
            appendMessageToActiveSession(userMsg, renameTitleIfDefault = cleanPrompt.take(42))

            _uiState.update {
                it.copy(
                    isAgentRunning = true,
                    agentLiveStatus = "Initializing ${_uiState.value.selectedModelId}..."
                )
            }

            val st = _uiState.value
            val history = st.activeSession()?.messages?.dropLast(1) ?: emptyList()

            val result = agentEngine.runAutonomousTurn(
                userPrompt = cleanPrompt,
                history = history,
                project = st.activeProject,
                openFilePath = st.openFilePath,
                openFileContent = st.openFileContent,
                lastTerminalError = st.lastTerminalError,
                attachedImageBase64 = imageBase64,
                attachedFiles = attachedFiles,
                modelId = st.selectedModelId,
                accountState = st.account,
                permissions = st.permissions,
                onLiveStatus = { status ->
                    _uiState.update { it.copy(agentLiveStatus = status) }
                },
                onStartPreviewCallback = {
                    startOrRefreshPreviewSync()
                }
            )

            prefs.saveAntigravityAccount(result.updatedAccount)
            val assistantMsg = AntigravityMessage(
                id = UUID.randomUUID().toString().take(8),
                role = "assistant",
                text = result.assistantText,
                toolExecutions = result.toolExecutions,
                tokenUsage = result.tokenUsage
            )
            appendMessageToActiveSession(assistantMsg)

            if (result.filesChanged) {
                refreshActiveProjectFiles()
            }

            _uiState.update {
                it.copy(
                    isAgentRunning = false,
                    agentLiveStatus = "",
                    account = result.updatedAccount,
                    usage = result.updatedUsage
                )
            }
        }
    }

    private fun appendMessageToActiveSession(msg: AntigravityMessage, renameTitleIfDefault: String? = null) {
        val activeId = _uiState.value.activeSessionId
        val updated = _uiState.value.sessions.map { s ->
            if (s.id == activeId) {
                val newTitle = if (renameTitleIfDefault != null && s.title == "New Coding Session") {
                    renameTitleIfDefault
                } else s.title
                s.copy(
                    title = newTitle,
                    modelId = _uiState.value.selectedModelId,
                    messages = s.messages + msg,
                    updatedAtMs = System.currentTimeMillis()
                )
            } else s
        }.sortedByDescending { it.updatedAtMs }
        repository.saveSessions(updated)
        _uiState.update { it.copy(sessions = updated) }
    }

    // --- Projects & Templates ---

    fun createProject(name: String, template: AntigravityTemplate) {
        val proj = repository.createProject(name, template)
        switchActiveProject(proj)
        _uiState.update { it.copy(currentRoute = AntigravityRoute.CHAT, statusBanner = "Created ${proj.name} (${template.label})") }
    }

    fun switchActiveProject(project: AntigravityProject) {
        val files = repository.listProjectFiles(project)
        val firstFile = files.firstOrNull { !it.isDirectory }
        val content = firstFile?.let { repository.readFile(project, it.relativePath).orEmpty() }.orEmpty()
        _uiState.update {
            it.copy(
                projects = repository.loadProjects(),
                activeProject = project,
                projectFiles = files,
                openFilePath = firstFile?.relativePath.orEmpty(),
                openFileContent = content,
                isFileDirty = false,
                currentTerminalDir = project.rootPath
            )
        }
    }

    fun deleteProject(projectId: String) {
        val remaining = repository.deleteProject(projectId).ifEmpty {
            listOf(repository.createProject("Antigravity Starter", AntigravityTemplate.REACT_18))
        }
        if (_uiState.value.activeProject?.id == projectId) {
            switchActiveProject(remaining.first())
        } else {
            _uiState.update { it.copy(projects = remaining) }
        }
    }

    fun importZipProject(uri: Uri) {
        viewModelScope.launch(Dispatchers.IO) {
            val res = repository.importZipProject(uri, uri.lastPathSegment)
            res.onSuccess { proj ->
                switchActiveProject(proj)
                _uiState.update { it.copy(statusBanner = "Imported ${proj.name}") }
            }.onFailure { err ->
                _uiState.update { it.copy(statusBanner = "ZIP import failed: ${err.message}") }
            }
        }
    }

    fun exportActiveProjectZip() {
        val proj = _uiState.value.activeProject ?: return
        viewModelScope.launch(Dispatchers.IO) {
            repository.exportProjectZip(proj).onSuccess { file ->
                _uiState.update { it.copy(statusBanner = "Exported ZIP: ${file.name}") }
            }.onFailure { err ->
                _uiState.update { it.copy(statusBanner = "Export failed: ${err.message}") }
            }
        }
    }

    // --- Files & Code Editor ---

    fun refreshActiveProjectFiles() {
        val proj = _uiState.value.activeProject ?: return
        val files = repository.listProjectFiles(proj)
        val openPath = _uiState.value.openFilePath
        val updatedContent = if (openPath.isNotBlank() && !_uiState.value.isFileDirty) {
            repository.readFile(proj, openPath) ?: _uiState.value.openFileContent
        } else _uiState.value.openFileContent

        _uiState.update {
            it.copy(
                projectFiles = files,
                openFileContent = updatedContent
            )
        }
    }

    fun openFile(relativePath: String) {
        val proj = _uiState.value.activeProject ?: return
        val content = repository.readFile(proj, relativePath) ?: return
        _uiState.update {
            it.copy(
                openFilePath = relativePath,
                openFileContent = content,
                isFileDirty = false
            )
        }
    }

    fun updateOpenFileContent(newContent: String) {
        _uiState.update { it.copy(openFileContent = newContent, isFileDirty = true) }
    }

    fun saveOpenFile() {
        val st = _uiState.value
        val proj = st.activeProject ?: return
        if (st.openFilePath.isBlank()) return
        val ok = repository.writeFile(proj, st.openFilePath, st.openFileContent)
        if (ok) {
            refreshActiveProjectFiles()
            _uiState.update { it.copy(isFileDirty = false, statusBanner = "Saved ${st.openFilePath}") }
        }
    }

    fun createNewFile(relativePath: String) {
        val proj = _uiState.value.activeProject ?: return
        val clean = relativePath.trim().trimStart('/')
        if (clean.isBlank()) return
        if (repository.writeFile(proj, clean, "")) {
            refreshActiveProjectFiles()
            openFile(clean)
        }
    }

    fun deleteProjectFile(relativePath: String) {
        val proj = _uiState.value.activeProject ?: return
        if (repository.deleteFile(proj, relativePath)) {
            refreshActiveProjectFiles()
            if (_uiState.value.openFilePath == relativePath) {
                _uiState.update { it.copy(openFilePath = "", openFileContent = "", isFileDirty = false) }
            }
        }
    }

    // --- Interactive Terminal & Packages ---

    fun runTerminalCommand(rawCommand: String) {
        val cmd = rawCommand.trim()
        if (cmd.isBlank() || _uiState.value.isShellRunning) return
        val proj = _uiState.value.activeProject ?: return
        val projectRoot = File(proj.rootPath)
        val cwd = File(_uiState.value.currentTerminalDir).takeIf { it.exists() } ?: projectRoot

        val cmdLine = TerminalLine(
            id = UUID.randomUUID().toString().take(8),
            text = "$ $cmd",
            isCommand = true
        )
        _uiState.update {
            it.copy(
                isShellRunning = true,
                terminalLines = (it.terminalLines + cmdLine).takeLast(300)
            )
        }

        viewModelScope.launch {
            val perms = _uiState.value.permissions
            val res = shellRuntime.execute(
                rawCommand = cmd,
                projectRoot = projectRoot,
                currentDir = cwd,
                allowNetworkDownloads = perms.allowNetworkDownloads,
                allowArchiveUnpack = perms.allowArchiveUnpack
            )
            if (res.filesChanged) {
                refreshActiveProjectFiles()
            }
            _uiState.update { cur ->
                val baseLines = if (res.clearTerminal) emptyList() else cur.terminalLines
                val outLines = if (res.output.isNotBlank()) {
                    baseLines + TerminalLine(
                        id = UUID.randomUUID().toString().take(8),
                        text = res.output,
                        isError = res.isError
                    )
                } else baseLines
                cur.copy(
                    isShellRunning = false,
                    terminalLines = outLines.takeLast(300),
                    currentTerminalDir = res.newWorkingDir?.absolutePath ?: cur.currentTerminalDir,
                    lastTerminalError = if (res.isError) "$cmd -> ${res.output}" else ""
                )
            }
        }
    }

    // --- Live Preview ---

    fun startOrRefreshPreview() {
        startOrRefreshPreviewSync()
    }

    private fun startOrRefreshPreviewSync(): String {
        val proj = _uiState.value.activeProject ?: return ""
        val state = previewServer.start(File(proj.rootPath), proj.id, proj.name)
        _uiState.update {
            it.copy(
                previewUrl = state.url,
                isPreviewRunning = state.isRunning
            )
        }
        return state.url
    }

    fun stopPreview() {
        previewServer.stop()
        _uiState.update { it.copy(isPreviewRunning = false, previewUrl = "") }
    }

    fun openPreviewInChrome(context: Context) {
        val url = _uiState.value.previewUrl.ifBlank { startOrRefreshPreviewSync() }
        if (url.isBlank()) return
        val chromeIntent = Intent(Intent.ACTION_VIEW, Uri.parse(url)).apply {
            setPackage("com.android.chrome")
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        runCatching { context.startActivity(chromeIntent) }.onFailure {
            runCatching {
                context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            }
        }
    }

    // --- Permissions & Agent Config ---

    fun updatePermissions(transform: (AntigravityPermissionsConfig) -> AntigravityPermissionsConfig) {
        val updated = transform(_uiState.value.permissions)
        repository.savePermissions(updated)
        _uiState.update { it.copy(permissions = updated) }
    }

    private suspend fun encodeImageUriToBase64(uri: Uri): String? = withContext(Dispatchers.IO) {
        runCatching {
            appContext.contentResolver.openInputStream(uri)?.use { stream ->
                val bmp = BitmapFactory.decodeStream(stream) ?: return@withContext null
                val maxSide = 1280
                val scale = minOf(1f, maxSide.toFloat() / maxOf(bmp.width, bmp.height).toFloat())
                val scaled = if (scale < 1f) {
                    Bitmap.createScaledBitmap(
                        bmp,
                        (bmp.width * scale).toInt().coerceAtLeast(1),
                        (bmp.height * scale).toInt().coerceAtLeast(1),
                        true
                    )
                } else bmp
                val baos = ByteArrayOutputStream()
                scaled.compress(Bitmap.CompressFormat.JPEG, 85, baos)
                Base64.encodeToString(baos.toByteArray(), Base64.NO_WRAP)
            }
        }.getOrNull()
    }

    // --- Bundled AGY IDE Bridge (libagy_ide_bridge.so) ---

    fun startIdeBridge() {
        val workspaceDir = File(_uiState.value.activeProject?.rootPath ?: appContext.filesDir.absolutePath)
        _uiState.update {
            it.copy(
                bridge = it.bridge.copy(
                    isBridgeStarting = true,
                    lastError = "",
                    statusMessage = "Starting bundled AGY IDE Bridge..."
                )
            )
        }
        viewModelScope.launch {
            val res = bridgeClient.startBridge(appContext, workspaceDir)
            refreshBridgeStatusAndDataSync(extraMessage = res.message, extraError = if (res.success) "" else res.message)
        }
    }

    fun stopIdeBridge() {
        viewModelScope.launch {
            bridgeClient.stopBridge()
            _uiState.update {
                it.copy(
                    bridge = it.bridge.copy(
                        isBridgeOnline = false,
                        isBridgeStarting = false,
                        isHubOnline = false,
                        statusMessage = "AGY IDE Bridge stopped",
                        logs = bridgeClient.getLogs()
                    )
                )
            }
        }
    }

    fun refreshBridgeStatusAndData() {
        viewModelScope.launch {
            refreshBridgeStatusAndDataSync()
        }
    }

    private suspend fun refreshBridgeStatusAndDataSync(extraMessage: String? = null, extraError: String? = null) {
        val snap = bridgeClient.fetchStatusSnapshot()
        val accounts = if (snap.bridgeOnline) bridgeClient.fetchAccounts() else emptyList()
        val quotas = if (snap.bridgeOnline) bridgeClient.fetchQuotas(refresh = false) else emptyList()
        val models = if (snap.bridgeOnline) bridgeClient.fetchModels(refresh = false) else emptyList()
        _uiState.update { cur ->
            cur.copy(
                bridge = cur.bridge.copy(
                    isBridgeOnline = snap.bridgeOnline,
                    isBridgeStarting = false,
                    isHubOnline = snap.hubOnline,
                    isAgyCliInstalled = snap.agyCliInstalled,
                    bridgePort = snap.bridgePort,
                    hubPort = snap.hubPort,
                    bridgeVersion = snap.version,
                    statusMessage = extraMessage?.takeIf { !snap.bridgeOnline } ?: snap.statusMessage,
                    lastError = extraError ?: "",
                    accounts = accounts,
                    quotas = quotas,
                    bridgeModels = models,
                    logs = bridgeClient.getLogs()
                )
            )
        }
    }

    fun installOrUpdateAgyCli(update: Boolean = false) {
        _uiState.update {
            it.copy(
                bridge = it.bridge.copy(
                    statusMessage = if (update) "Updating AGY CLI..." else "Installing AGY CLI via Bridge...",
                    lastError = ""
                )
            )
        }
        viewModelScope.launch {
            val res = bridgeClient.installOrUpdateAgyCli(update)
            refreshBridgeStatusAndDataSync(
                extraMessage = res.message,
                extraError = if (res.success) "" else res.message
            )
            _uiState.update { it.copy(statusBanner = res.message) }
        }
    }

    fun startBridgeChromeLogin(context: Context) {
        _uiState.update {
            it.copy(
                bridge = it.bridge.copy(
                    statusMessage = "Requesting OAuth URL from AGY Hub...",
                    lastError = ""
                )
            )
        }
        viewModelScope.launch {
            val res = bridgeClient.startLogin()
            if (res.success && res.url.isNotBlank()) {
                val chromeIntent = Intent(Intent.ACTION_VIEW, Uri.parse(res.url)).apply {
                    setPackage("com.android.chrome")
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                runCatching { context.startActivity(chromeIntent) }.onFailure {
                    runCatching {
                        context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(res.url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                    }
                }
                _uiState.update {
                    it.copy(
                        bridge = it.bridge.copy(
                            statusMessage = "Chrome opened! Sign in, then paste the http://127.0.0.1 callback URL below.",
                            logs = bridgeClient.getLogs()
                        ),
                        statusBanner = "Chrome opened for AGY Hub sign-in"
                    )
                }
            } else {
                _uiState.update {
                    it.copy(
                        bridge = it.bridge.copy(
                            lastError = res.message,
                            logs = bridgeClient.getLogs()
                        ),
                        statusBanner = res.message
                    )
                }
            }
        }
    }

    fun forwardBridgeOAuthCallback(callbackUrl: String) {
        viewModelScope.launch {
            val res = bridgeClient.forwardCallback(callbackUrl)
            refreshBridgeStatusAndDataSync(
                extraMessage = res.message,
                extraError = if (res.success) "" else res.message
            )
            _uiState.update { it.copy(statusBanner = res.message) }
        }
    }

    override fun onCleared() {
        authManager.stopCallbackServer()
        previewServer.stop()
        kotlinx.coroutines.CoroutineScope(Dispatchers.IO).launch { bridgeClient.stopBridge() }
        super.onCleared()
    }
}
