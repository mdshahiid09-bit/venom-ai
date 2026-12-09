package com.venomai.free.buildstudio.ui

import android.content.Intent
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalDrawerSheet
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.NavigationDrawerItem
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDrawerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.venomai.free.R
import com.venomai.free.buildstudio.BuildStudioAccessResolver
import com.venomai.free.buildstudio.chat.StudioChatMessage
import com.venomai.free.buildstudio.chat.StudioChatRole
import com.venomai.free.buildstudio.chat.StudioGeneratedArtifact
import com.venomai.free.buildstudio.providers.BuildProviderType
import com.venomai.free.buildstudio.providers.BuildTargetType
import com.venomai.free.buildstudio.terminal.PersistentShellSessionManager
import com.venomai.free.data.model.BuildStudioThemeMode
import com.venomai.free.data.model.VenomUiState
import com.venomai.free.ui.theme.LocalBuildStudioPalette
import com.venomai.free.ui.theme.VenomBuildStudioTheme
import com.venomai.free.ui.theme.VenomColors
import kotlinx.coroutines.launch
import java.io.File

@Composable
fun BuildStudioScreen(
    uiState: VenomUiState,
    onBack: () -> Unit,
    onSelectThemeMode: (BuildStudioThemeMode) -> Unit,
    onSelectChatTarget: (BuildTargetType) -> Unit,
    onSelectWorkspaceProject: (String?) -> Unit,
    onImportZipToWorkspace: (String, ByteArray) -> Unit,
    onExportWorkspaceZip: () -> Unit,
    onRollbackWorkspace: () -> Unit,
    onExecuteWorkspaceCommand: (String) -> Unit,
    onStartLocalhost: () -> Unit,
    onRestartLocalhost: () -> Unit,
    onStopLocalhost: () -> Unit,
    onOpenLocalhostChrome: (String) -> Unit,
    onSendChatMessage: (String) -> Unit,
    onStopChatGeneration: () -> Unit,
    onRegenerateLast: () -> Unit,
    onContinueLast: () -> Unit,
    onEditAndResubmit: (String, String) -> Unit,
    onNewConversation: () -> Unit,
    onSelectConversation: (String) -> Unit,
    onRenameConversation: (String, String) -> Unit,
    onDeleteConversation: (String) -> Unit,
    onClearChat: () -> Unit,
    onUpdateArtifact: (String, ByteArray, String, Int) -> Unit,
    onRenameArtifact: (String, String) -> Unit,
    onDeleteArtifact: (String) -> Unit,
    onPauseOrResumeTask: (String) -> Unit,
    onCancelTask: (String) -> Unit,
    onRetryTask: (String) -> Unit,
    onClearFinishedTasks: () -> Unit,
    onExportDownloads: (String, String, ByteArray) -> Unit,
    onExportSafUri: (Uri, ByteArray) -> Unit,
    onCreateShareIntent: (String, String, ByteArray) -> Intent,
    onResolveFallbackPrompt: (Boolean) -> Unit,
    onOpenPlansLicense: () -> Unit,
    onOpenBuyPlan: () -> Unit,
    onOpenApiKey: () -> Unit,
    onOpenAiProviders: () -> Unit,
    onOpenProjects: () -> Unit,
    onOpenWebsiteBuilder: () -> Unit,
    onOpenAndroidBuilder: () -> Unit,
    onOpenDeploy: () -> Unit,
    onOpenBackup: () -> Unit,
    onGetProjectFiles: (String) -> Map<String, String>,
    onSaveProjectFile: (String, String, String) -> Unit,
    onToggleAutoVerify: (Boolean) -> Unit,
    onToggleAutoCheckpoint: (Boolean) -> Unit,
    onToggleAutoExportZip: (Boolean) -> Unit,
    onToggleAutoRunWebsite: (Boolean) -> Unit = {},
    onRenameProjectFile: (String, String, String) -> Unit = { _, _, _ -> },
    onDeleteProjectFile: (String, String) -> Unit = { _, _ -> },
    onClearTerminal: () -> Unit = {},
    onCreateStarterProject: (name: String, template: String) -> Unit = { _, _ -> },
    onRenameProject: (String, String) -> Unit = { _, _ -> },
    onDeleteProject: (String) -> Unit = {},
    onStartLocalhostInApp: () -> Unit = onStartLocalhost,
    shellManager: PersistentShellSessionManager? = null,
    getActiveWorkspaceDir: () -> File = { File(".") }
) {
    VenomBuildStudioTheme(themeMode = uiState.settings.buildStudioThemeMode) {
        val palette = LocalBuildStudioPalette.current
        val context = LocalContext.current
        val clipboard = LocalClipboardManager.current
        val scope = rememberCoroutineScope()

        val entitlements = uiState.currentEntitlements()
        val access = remember(uiState.licenseState, entitlements) {
            BuildStudioAccessResolver.resolve(uiState.licenseState, entitlements)
        }

        // Centralized 8-Tier Android Back Navigation State
        var navState by remember { mutableStateOf(StudioBackStackState()) }
        var draftPrompt by remember { mutableStateOf("") }
        var autosaveEnabled by remember { mutableStateOf(true) }
        var editingMessageTarget by remember { mutableStateOf<StudioChatMessage?>(null) }
        var editPromptDraft by remember { mutableStateOf("") }
        var viewingArtifact by remember { mutableStateOf<StudioGeneratedArtifact?>(null) }

        val drawerState = rememberDrawerState(DrawerValue.Closed)
        LaunchedEffect(drawerState.isOpen) {
            if (navState.isDrawerOpen != drawerState.isOpen) {
                navState = navState.copy(isDrawerOpen = drawerState.isOpen)
            }
        }

        // Sync modal dialog flags into StudioBackStackState so Back closes them first
        val anyOpenDialog = when {
            editingMessageTarget != null -> "edit_msg"
            viewingArtifact != null -> "view_artifact"
            uiState.pendingFallbackSwitchPrompt != null -> "fallback"
            else -> navState.activeDialog
        }

        // PERMANENT ANDROID BACK BUTTON & PREDICTIVE BACK HANDLER (8-Tier Priority)
        BackHandler(enabled = true) {
            when {
                navState.showExitConfirmDialog -> navState = navState.copy(showExitConfirmDialog = false)
                editingMessageTarget != null -> editingMessageTarget = null
                viewingArtifact != null -> viewingArtifact = null
                uiState.pendingFallbackSwitchPrompt != null -> onResolveFallbackPrompt(false)
                navState.activeDialog != null -> navState = navState.copy(activeDialog = null)
                navState.activeBottomSheet != null -> navState = navState.copy(activeBottomSheet = null)
                drawerState.isOpen -> {
                    scope.launch { drawerState.close() }
                    navState = navState.copy(isDrawerOpen = false)
                }
                else -> navState = navState.handleBackPress()
            }
        }

        val zipImportLauncher = rememberLauncherForActivityResult(
            contract = ActivityResultContracts.OpenDocument()
        ) { uri ->
            if (uri != null) {
                runCatching {
                    val bytes = context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
                    val name = uri.lastPathSegment?.substringAfterLast('/')?.substringAfterLast(':') ?: "imported-project.zip"
                    if (bytes != null && bytes.isNotEmpty()) {
                        onImportZipToWorkspace(name, bytes)
                    }
                }
            }
        }

        // Active Workspace & Provider Metadata
        val activeProject = uiState.buildStudioProjects.firstOrNull {
            it.id == uiState.activeStudioWorkspaceProjectId
        }
        val activeProjectFiles = remember(
            uiState.activeStudioWorkspaceProjectId,
            uiState.buildStudioProjects,
            uiState.studioChatMessages.size,
            uiState.studioTerminalHistory.size
        ) {
            val pid = uiState.activeStudioWorkspaceProjectId
            if (pid != null) onGetProjectFiles(pid) else emptyMap()
        }
        val hasIndexHtml = remember(activeProjectFiles) {
            activeProjectFiles.keys.any { it.equals("index.html", ignoreCase = true) || it.endsWith(".html", ignoreCase = true) }
        }
        val modifiedPaths = remember(uiState.studioChatMessages) {
            uiState.studioChatMessages.lastOrNull()?.fileChanges?.map { it.path }?.toSet() ?: emptySet()
        }

        val activeTargetSettings = if (uiState.studioChatTarget == BuildTargetType.WEBSITE) {
            uiState.buildStudioAiConfig.websiteSettings
        } else {
            uiState.buildStudioAiConfig.androidSettings
        }
        val selectedProvider = activeTargetSettings.primaryProvider
        val activeSlot = uiState.buildStudioAiConfig.slotFor(uiState.studioChatTarget, selectedProvider)
        val secretPreview = uiState.buildStudioSecretPreviews[uiState.studioChatTarget to selectedProvider]
        val hasProviderKey = secretPreview?.hasApiKey == true ||
            (selectedProvider == BuildProviderType.CUSTOM && activeSlot.baseUrl.isNotBlank())

        // Persistent multi-session terminal state
        val localFallbackShell = remember { PersistentShellSessionManager() }
        val activeShell = shellManager ?: localFallbackShell
        val terminalSessions by activeShell.sessions.collectAsState()
        val activeTermSessionId by activeShell.activeSessionId.collectAsState()

        LaunchedEffect(uiState.activeStudioWorkspaceProjectId) {
            val dir = runCatching { getActiveWorkspaceDir() }.getOrElse { File(context.filesDir, "buildstudio/scratch_ws") }
            activeShell.ensureDefaultSession(dir)
            activeShell.switchWorkspaceDir(dir)
        }

        val chatListState = rememberLazyListState()
        LaunchedEffect(uiState.studioChatMessages.size) {
            if (navState.currentRoute == StudioIdeRoute.CHAT && uiState.studioChatMessages.isNotEmpty()) {
                chatListState.animateScrollToItem(uiState.studioChatMessages.lastIndex)
            }
        }

        ModalNavigationDrawer(
            drawerState = drawerState,
            drawerContent = {
                ModalDrawerSheet(
                    drawerContainerColor = palette.surfaceElevated,
                    drawerContentColor = palette.textPrimary
                ) {
                    Column(
                        modifier = Modifier
                            .verticalScroll(rememberScrollState())
                            .padding(vertical = 14.dp, horizontal = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(3.dp)
                    ) {
                        Text(
                            text = "Venom Build Studio",
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold,
                            color = palette.textPrimary,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp)
                        )
                        Text(
                            text = "${access.planTitle} • ${selectedProvider.displayName}",
                            style = MaterialTheme.typography.labelSmall,
                            color = palette.secondary,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 2.dp)
                        )
                        HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp))
                        StudioIdeRoute.entries.forEach { route ->
                            NavigationDrawerItem(
                                label = {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text("${route.iconGlyph}  ${route.label}", fontWeight = FontWeight.Medium)
                                        val badge = when (route) {
                                            StudioIdeRoute.PROJECTS -> "${uiState.buildStudioProjects.size}"
                                            StudioIdeRoute.EXPLORER -> "${activeProjectFiles.size}"
                                            StudioIdeRoute.TERMINAL -> "${terminalSessions.size}"
                                            StudioIdeRoute.HISTORY -> "${uiState.studioConversations.size}"
                                            else -> ""
                                        }
                                        if (badge.isNotEmpty()) {
                                            Text(badge, style = MaterialTheme.typography.labelSmall, color = palette.primary)
                                        }
                                    }
                                },
                                selected = navState.currentRoute == route,
                                onClick = {
                                    scope.launch { drawerState.close() }
                                    navState = navState.navigateTo(route)
                                }
                            )
                        }
                    }
                }
            }
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Brush.verticalGradient(listOf(palette.bgTop, palette.bgBottom)))
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .statusBarsPadding()
                        .navigationBarsPadding()
                        .imePadding()
                ) {
                    // Clean Claude-Inspired IDE Top Bar
                    val headerTitle = when {
                        navState.currentRoute == StudioIdeRoute.SETTINGS && navState.settingsSubScreen != StudioSettingsSubScreen.ROOT ->
                            navState.settingsSubScreen.title
                        navState.currentRoute == StudioIdeRoute.PROJECTS && navState.selectedProjectDetailId != null ->
                            uiState.buildStudioProjects.firstOrNull { it.id == navState.selectedProjectDetailId }?.name ?: "Project"
                        else -> navState.currentRoute.label
                    }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        FilledTonalIconButton(
                            onClick = { scope.launch { drawerState.open() } },
                            modifier = Modifier.size(36.dp),
                            colors = IconButtonDefaults.filledTonalIconButtonColors(
                                containerColor = palette.primary.copy(alpha = 0.14f),
                                contentColor = palette.primary
                            )
                        ) {
                            Text("☰", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                        }
                        FilledTonalIconButton(
                            onClick = { navState = navState.handleBackPress() },
                            modifier = Modifier.size(36.dp),
                            colors = IconButtonDefaults.filledTonalIconButtonColors(
                                containerColor = palette.surfaceElevated,
                                contentColor = palette.textPrimary
                            )
                        ) {
                            Icon(
                                painter = painterResource(R.drawable.ic_arrow_back),
                                contentDescription = "Back",
                                modifier = Modifier.size(18.dp)
                            )
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = headerTitle,
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                color = palette.textPrimary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = "${activeProject?.name ?: "No Workspace"} • ${activeSlot.modelId.ifBlank { selectedProvider.displayName }}",
                                style = MaterialTheme.typography.labelSmall,
                                color = palette.secondary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        FilledTonalIconButton(
                            onClick = { navState = navState.navigateTo(StudioIdeRoute.ACTIVITY) },
                            modifier = Modifier.size(36.dp),
                            colors = IconButtonDefaults.filledTonalIconButtonColors(
                                containerColor = if (uiState.isStudioChatBusy) palette.primary.copy(alpha = 0.22f) else palette.surfaceElevated,
                                contentColor = if (uiState.isStudioChatBusy) palette.primary else palette.textPrimary
                            )
                        ) {
                            Text("◎", style = MaterialTheme.typography.titleSmall)
                        }
                        FilledTonalIconButton(
                            onClick = { navState = navState.navigateTo(StudioIdeRoute.SETTINGS) },
                            modifier = Modifier.size(36.dp),
                            colors = IconButtonDefaults.filledTonalIconButtonColors(
                                containerColor = palette.surfaceElevated,
                                contentColor = palette.textPrimary
                            )
                        ) {
                            Text("⚙", style = MaterialTheme.typography.titleSmall)
                        }
                    }

                    // Active Agent Live Strip (compact, single-line, tap to open Activity)
                    AnimatedVisibility(visible = uiState.isStudioChatBusy) {
                        val latestStep = uiState.studioLiveExecutionSteps.lastOrNull()
                        Surface(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 2.dp)
                                .clickable { navState = navState.navigateTo(StudioIdeRoute.ACTIVITY) },
                            shape = RoundedCornerShape(10.dp),
                            color = palette.primary.copy(alpha = 0.14f),
                            border = BorderStroke(1.dp, palette.primary.copy(alpha = 0.4f))
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp, vertical = 7.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "● ${latestStep?.stage ?: "Agent working"}: ${latestStep?.detail ?: "..."}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = palette.primary,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f)
                                )
                                Text(
                                    text = "Stop",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = palette.danger,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier
                                        .padding(start = 10.dp)
                                        .clickable { onStopChatGeneration() }
                                )
                            }
                        }
                    }

                    // Dedicated IDE Screen Router
                    AnimatedContent(
                        targetState = navState.currentRoute,
                        transitionSpec = { fadeIn() togetherWith fadeOut() },
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth(),
                        label = "StudioIdeRouteContent"
                    ) { route ->
                        when (route) {
                            StudioIdeRoute.HOME -> StudioIdeHomeScreen(
                                uiState = uiState,
                                activeProject = activeProject,
                                activeProjectFileCount = activeProjectFiles.size,
                                providerLabel = selectedProvider.displayName,
                                modelLabel = activeSlot.modelId.ifBlank { selectedProvider.defaultModelId },
                                hasProviderKey = hasProviderKey,
                                palette = palette,
                                onNavigate = { navState = navState.navigateTo(it) },
                                onNewProject = { name, tpl ->
                                    onCreateStarterProject(name, tpl)
                                    navState = navState.navigateTo(StudioIdeRoute.EXPLORER)
                                },
                                onSelectProject = { onSelectWorkspaceProject(it) },
                                onSelectConversation = { onSelectConversation(it) },
                                onNewChat = { onNewConversation() },
                                onImportZip = { zipImportLauncher.launch(arrayOf("application/zip", "application/x-zip-compressed", "*/*")) }
                            )

                            StudioIdeRoute.PROJECTS -> StudioIdeProjectsScreen(
                                uiState = uiState,
                                selectedDetailId = navState.selectedProjectDetailId,
                                palette = palette,
                                onCreateProject = { name, tpl -> onCreateStarterProject(name, tpl) },
                                onSelectWorkspace = { onSelectWorkspaceProject(it) },
                                onOpenDetail = { navState = navState.openProjectDetail(it) },
                                onRenameProject = { id, newName -> onRenameProject(id, newName) },
                                onDeleteProject = { onDeleteProject(it) },
                                onImportZip = { zipImportLauncher.launch(arrayOf("application/zip", "application/x-zip-compressed", "*/*")) },
                                onOpenInExplorer = { navState = navState.navigateTo(StudioIdeRoute.EXPLORER) },
                                onOpenInPreview = {
                                    onStartLocalhostInApp()
                                    navState = navState.navigateTo(StudioIdeRoute.PREVIEW)
                                }
                            )

                            StudioIdeRoute.EXPLORER -> StudioFileExplorerScreen(
                                projectId = uiState.activeStudioWorkspaceProjectId,
                                projectName = activeProject?.name ?: "Select Workspace",
                                files = activeProjectFiles,
                                modifiedPaths = modifiedPaths,
                                palette = palette,
                                onPickWorkspace = { navState = navState.navigateTo(StudioIdeRoute.PROJECTS) },
                                onOpenFile = { path -> navState = navState.openFileInEditor(path) },
                                onCreateFile = onSaveProjectFile,
                                onRenameFile = onRenameProjectFile,
                                onDeleteFile = onDeleteProjectFile
                            )

                            StudioIdeRoute.EDITOR -> StudioCodeEditorIdeScreen(
                                projectId = uiState.activeStudioWorkspaceProjectId,
                                projectName = activeProject?.name ?: "Workspace",
                                files = activeProjectFiles,
                                openTabs = navState.editorTabStack,
                                activeTabPath = navState.activeEditorFile,
                                autosaveEnabled = autosaveEnabled,
                                palette = palette,
                                onSelectTab = { path -> navState = navState.openFileInEditor(path) },
                                onCloseTab = { path -> navState = navState.closeEditorTab(path) },
                                onOpenExplorer = { navState = navState.navigateTo(StudioIdeRoute.EXPLORER) },
                                onSaveFile = onSaveProjectFile,
                                onToggleAutosave = { autosaveEnabled = it },
                                onRollbackCheckpoint = onRollbackWorkspace,
                                onRunPreview = {
                                    onStartLocalhostInApp()
                                    navState = navState.navigateTo(StudioIdeRoute.PREVIEW)
                                }
                            )

                            StudioIdeRoute.TERMINAL -> StudioPersistentTerminalScreen(
                                sessions = terminalSessions,
                                activeSessionId = activeTermSessionId,
                                palette = palette,
                                onCreateSession = { activeShell.createSession(getActiveWorkspaceDir()) },
                                onSelectSession = { activeShell.selectSession(it) },
                                onCloseSession = { activeShell.closeSession(it) },
                                onRunCommand = { sid, cmd ->
                                    activeShell.runCommand(sid, cmd)
                                    onExecuteWorkspaceCommand(cmd)
                                },
                                onStopProcess = { activeShell.stopProcess(it) },
                                onRestartSession = { activeShell.restartSession(it) },
                                onClearSession = {
                                    activeShell.clearSession(it)
                                    onClearTerminal()
                                }
                            )

                            StudioIdeRoute.PREVIEW -> StudioLivePreviewIdeScreen(
                                projectName = activeProject?.name,
                                hasIndexHtml = hasIndexHtml,
                                serverState = uiState.localServerState,
                                palette = palette,
                                onStartServer = onStartLocalhostInApp,
                                onRestartServer = onRestartLocalhost,
                                onStopServer = onStopLocalhost,
                                onOpenChrome = onOpenLocalhostChrome,
                                onAskAiToFixError = { err ->
                                    draftPrompt = "Fix these runtime console errors in the active project:\n$err"
                                    navState = navState.navigateTo(StudioIdeRoute.CHAT)
                                },
                                onAskAiToBuildReact = {
                                    draftPrompt = "Build a modern interactive React 18 + Vite web app with responsive UI, dark mode, and clean modular components."
                                    navState = navState.navigateTo(StudioIdeRoute.CHAT)
                                }
                            )

                            StudioIdeRoute.ACTIVITY -> StudioAgentActivityScreen(
                                uiState = uiState,
                                palette = palette,
                                onOpenFile = { path -> navState = navState.openFileInEditor(path) },
                                onOpenTerminal = { navState = navState.navigateTo(StudioIdeRoute.TERMINAL) }
                            )

                            StudioIdeRoute.HISTORY -> StudioChatHistoryIdeScreen(
                                conversations = uiState.studioConversations,
                                activeConversationId = uiState.activeStudioConversationId,
                                palette = palette,
                                onNewConversation = {
                                    onNewConversation()
                                    navState = navState.navigateTo(StudioIdeRoute.CHAT)
                                },
                                onSelectConversation = { id ->
                                    onSelectConversation(id)
                                    navState = navState.navigateTo(StudioIdeRoute.CHAT)
                                },
                                onRenameConversation = onRenameConversation,
                                onDeleteConversation = onDeleteConversation
                            )

                            StudioIdeRoute.SETTINGS -> StudioSettingsHubScreen(
                                subScreen = navState.settingsSubScreen,
                                uiState = uiState,
                                autosaveEnabled = autosaveEnabled,
                                palette = palette,
                                onSelectSubScreen = { sub -> navState = navState.openSettingsSubScreen(sub) },
                                onSelectThemeMode = onSelectThemeMode,
                                onToggleAutoVerify = onToggleAutoVerify,
                                onToggleAutoCheckpoint = onToggleAutoCheckpoint,
                                onToggleAutoExportZip = onToggleAutoExportZip,
                                onToggleAutoRunWebsite = onToggleAutoRunWebsite,
                                onToggleAutosave = { autosaveEnabled = it },
                                onOpenAiProviders = onOpenAiProviders,
                                onOpenBackup = onOpenBackup,
                                onOpenApiKey = onOpenApiKey,
                                onOpenPlans = onOpenPlansLicense
                            )

                            StudioIdeRoute.CHAT -> {
                                Column(modifier = Modifier.fillMaxSize()) {
                                    LazyColumn(
                                        state = chatListState,
                                        modifier = Modifier
                                            .weight(1f)
                                            .fillMaxWidth()
                                            .padding(horizontal = 14.dp),
                                        verticalArrangement = Arrangement.spacedBy(12.dp)
                                    ) {
                                        if (uiState.studioChatMessages.isEmpty()) {
                                            item {
                                                Column(
                                                    modifier = Modifier
                                                        .fillMaxWidth()
                                                        .padding(top = 24.dp, bottom = 12.dp),
                                                    horizontalAlignment = Alignment.CenterHorizontally,
                                                    verticalArrangement = Arrangement.spacedBy(10.dp)
                                                ) {
                                                    Surface(
                                                        shape = CircleShape,
                                                        color = palette.primary.copy(alpha = 0.16f),
                                                        border = BorderStroke(1.dp, palette.primary.copy(alpha = 0.45f))
                                                    ) {
                                                        Text("✦", style = MaterialTheme.typography.headlineMedium, color = palette.primary, modifier = Modifier.padding(horizontal = 18.dp, vertical = 10.dp))
                                                    }
                                                    Text("Claude-Grade AI Coding Workspace", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, color = palette.textPrimary)
                                                    Text(
                                                        "Build React & HTML apps, edit & rename files, run real terminal commands, and inspect live previews.",
                                                        style = MaterialTheme.typography.bodySmall,
                                                        color = palette.textSecondary
                                                    )
                                                    listOf(
                                                        "⚛ Build a React 18 interactive task dashboard app" to "Build a modern responsive React 18 task dashboard web app with dark mode, filters, and live stats in index.html, package.json, src/App.jsx, and src/styles.css.",
                                                        "🌐 Create a sleek SaaS landing page with pricing toggle" to "Build a modern SaaS landing page with interactive monthly/annual pricing toggle and animations in index.html, styles.css, and app.js.",
                                                        "🔍 Audit & refactor my active workspace files" to "Inspect all files in the active workspace, run ls -la in terminal, and suggest or apply clean structural improvements."
                                                    ).forEach { (title, prompt) ->
                                                        Surface(
                                                            modifier = Modifier
                                                                .fillMaxWidth()
                                                                .clickable { if (!uiState.isStudioChatBusy) onSendChatMessage(prompt) },
                                                            shape = RoundedCornerShape(14.dp),
                                                            color = palette.surfaceElevated,
                                                            border = BorderStroke(1.dp, palette.border.copy(alpha = 0.6f))
                                                        ) {
                                                            Text(title, style = MaterialTheme.typography.bodyMedium, color = palette.textPrimary, modifier = Modifier.padding(14.dp))
                                                        }
                                                    }
                                                }
                                            }
                                        }

                                        items(uiState.studioChatMessages, key = { it.id }) { msg ->
                                            val isUser = msg.role == StudioChatRole.USER
                                            Column(
                                                modifier = Modifier.fillMaxWidth(),
                                                horizontalAlignment = if (isUser) Alignment.End else Alignment.Start
                                            ) {
                                                Surface(
                                                    modifier = Modifier.fillMaxWidth(if (isUser) 0.88f else 1f),
                                                    shape = RoundedCornerShape(
                                                        topStart = 16.dp,
                                                        topEnd = 16.dp,
                                                        bottomStart = if (isUser) 16.dp else 4.dp,
                                                        bottomEnd = if (isUser) 4.dp else 16.dp
                                                    ),
                                                    color = if (isUser) palette.primary.copy(alpha = 0.16f) else palette.surfaceElevated,
                                                    border = BorderStroke(1.dp, if (isUser) palette.primary.copy(alpha = 0.4f) else palette.border.copy(alpha = 0.55f))
                                                ) {
                                                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                                        Row(
                                                            modifier = Modifier.fillMaxWidth(),
                                                            horizontalArrangement = Arrangement.SpaceBetween,
                                                            verticalAlignment = Alignment.CenterVertically
                                                        ) {
                                                            Text(
                                                                text = if (isUser) "You" else "✦ Venom Studio AI",
                                                                style = MaterialTheme.typography.labelMedium,
                                                                fontWeight = FontWeight.Bold,
                                                                color = if (isUser) palette.primary else palette.secondary
                                                            )
                                                            if (!isUser && msg.modelUsed.isNotBlank()) {
                                                                Text(msg.modelUsed, style = MaterialTheme.typography.labelSmall, color = palette.textSecondary)
                                                            }
                                                        }

                                                        RichStudioMessageBody(text = msg.text, palette = palette)

                                                        val msgHasHtml = msg.fileChanges.any { it.path.endsWith(".html", ignoreCase = true) } ||
                                                            (msg.targetProjectId != null && msg.targetProjectId == uiState.activeStudioWorkspaceProjectId && hasIndexHtml)
                                                        if (!isUser && (msg.fileChanges.isNotEmpty() || msgHasHtml)) {
                                                            InlineWorkspaceResultCard(
                                                                projectName = msg.targetProjectName ?: activeProject?.name,
                                                                fileChanges = msg.fileChanges,
                                                                hasHtml = msgHasHtml,
                                                                palette = palette,
                                                                onRunPreview = {
                                                                    msg.targetProjectId?.let { onSelectWorkspaceProject(it) }
                                                                    onStartLocalhostInApp()
                                                                    navState = navState.navigateTo(StudioIdeRoute.PREVIEW)
                                                                },
                                                                onOpenCode = { path ->
                                                                    msg.targetProjectId?.let { onSelectWorkspaceProject(it) }
                                                                    if (path != null) navState = navState.openFileInEditor(path)
                                                                    else navState = navState.navigateTo(StudioIdeRoute.EDITOR)
                                                                }
                                                            )
                                                        }

                                                        if (!isUser && msg.commandRuns.isNotEmpty()) {
                                                            Text(
                                                                text = "▸ Ran ${msg.commandRuns.size} terminal command(s) — Tap to inspect in Terminal",
                                                                style = MaterialTheme.typography.labelSmall,
                                                                color = palette.secondary,
                                                                modifier = Modifier.clickable { navState = navState.navigateTo(StudioIdeRoute.TERMINAL) }
                                                            )
                                                        }

                                                        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                                            Text("Copy", style = MaterialTheme.typography.labelSmall, color = palette.textSecondary, modifier = Modifier.clickable { clipboard.setText(AnnotatedString(msg.text)) })
                                                            if (isUser) {
                                                                Text("Edit", style = MaterialTheme.typography.labelSmall, color = palette.primary, modifier = Modifier.clickable {
                                                                    editingMessageTarget = msg
                                                                    editPromptDraft = msg.text
                                                                })
                                                            } else if (msg.id == uiState.studioChatMessages.lastOrNull()?.id && !uiState.isStudioChatBusy) {
                                                                Text("Regenerate", style = MaterialTheme.typography.labelSmall, color = palette.primary, modifier = Modifier.clickable { onRegenerateLast() })
                                                                Text("Continue", style = MaterialTheme.typography.labelSmall, color = palette.secondary, modifier = Modifier.clickable { onContinueLast() })
                                                            }
                                                        }
                                                    }
                                                }
                                            }
                                        }
                                        item { Spacer(Modifier.height(6.dp)) }
                                    }

                                    // Clean Claude-Style Chat Composer
                                    Surface(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 12.dp, vertical = 6.dp),
                                        shape = RoundedCornerShape(18.dp),
                                        color = palette.surfaceElevated,
                                        border = BorderStroke(1.dp, palette.border.copy(alpha = 0.7f))
                                    ) {
                                        Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                            Row(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .horizontalScroll(rememberScrollState()),
                                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                                            ) {
                                                val isWeb = uiState.studioChatTarget == BuildTargetType.WEBSITE
                                                Surface(
                                                    shape = RoundedCornerShape(999.dp),
                                                    color = palette.primary.copy(alpha = 0.16f),
                                                    modifier = Modifier.clickable {
                                                        onSelectChatTarget(if (isWeb) BuildTargetType.ANDROID else BuildTargetType.WEBSITE)
                                                    }
                                                ) {
                                                    Text(
                                                        if (isWeb) "🌐 Web / React ⇄" else "🤖 Android ⇄",
                                                        style = MaterialTheme.typography.labelSmall,
                                                        color = palette.primary,
                                                        fontWeight = FontWeight.Bold,
                                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                                                    )
                                                }
                                                Surface(
                                                    shape = RoundedCornerShape(999.dp),
                                                    color = palette.surface,
                                                    border = BorderStroke(1.dp, palette.border),
                                                    modifier = Modifier.clickable { navState = navState.navigateTo(StudioIdeRoute.PROJECTS) }
                                                ) {
                                                    Text(
                                                        "📁 ${activeProject?.name ?: "No Project"}",
                                                        style = MaterialTheme.typography.labelSmall,
                                                        color = palette.textPrimary,
                                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                                                    )
                                                }
                                                Surface(
                                                    shape = RoundedCornerShape(999.dp),
                                                    color = palette.surface,
                                                    border = BorderStroke(1.dp, palette.border),
                                                    modifier = Modifier.clickable { onNewConversation() }
                                                ) {
                                                    Text("+ New Chat", style = MaterialTheme.typography.labelSmall, color = palette.textSecondary, modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp))
                                                }
                                            }
                                            Row(
                                                modifier = Modifier.fillMaxWidth(),
                                                verticalAlignment = Alignment.Bottom,
                                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                                            ) {
                                                OutlinedTextField(
                                                    value = draftPrompt,
                                                    onValueChange = { draftPrompt = it },
                                                    placeholder = { Text("Ask AI to build, edit files, or run commands...") },
                                                    maxLines = 4,
                                                    modifier = Modifier.weight(1f),
                                                    shape = RoundedCornerShape(14.dp)
                                                )
                                                Button(
                                                    onClick = {
                                                        if (uiState.isStudioChatBusy) {
                                                            onStopChatGeneration()
                                                        } else {
                                                            val q = draftPrompt.trim()
                                                            if (q.isNotEmpty()) {
                                                                draftPrompt = ""
                                                                onSendChatMessage(q)
                                                            }
                                                        }
                                                    },
                                                    shape = RoundedCornerShape(14.dp),
                                                    colors = ButtonDefaults.buttonColors(
                                                        containerColor = if (uiState.isStudioChatBusy) palette.danger else palette.primary,
                                                        contentColor = VenomColors.onAccent(if (uiState.isStudioChatBusy) palette.danger else palette.primary)
                                                    )
                                                ) {
                                                    Text(if (uiState.isStudioChatBusy) "Stop" else "Send", fontWeight = FontWeight.Bold)
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }

                    // Compact Bottom IDE Dock (6 primary IDE surfaces)
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        color = palette.surfaceElevated,
                        border = BorderStroke(1.dp, palette.border.copy(alpha = 0.55f))
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 6.dp, vertical = 6.dp),
                            horizontalArrangement = Arrangement.SpaceEvenly,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            listOf(
                                StudioIdeRoute.HOME,
                                StudioIdeRoute.CHAT,
                                StudioIdeRoute.EXPLORER,
                                StudioIdeRoute.EDITOR,
                                StudioIdeRoute.TERMINAL,
                                StudioIdeRoute.PREVIEW
                            ).forEach { tab ->
                                val selected = navState.currentRoute == tab
                                Column(
                                    modifier = Modifier
                                        .weight(1f)
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(if (selected) palette.primary.copy(alpha = 0.16f) else Color.Transparent)
                                        .clickable { navState = navState.navigateTo(tab) }
                                        .padding(vertical = 5.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally
                                ) {
                                    Text(
                                        text = tab.iconGlyph,
                                        fontSize = 14.sp,
                                        color = if (selected) palette.primary else palette.textSecondary,
                                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal
                                    )
                                    Text(
                                        text = tab.shortLabel,
                                        style = MaterialTheme.typography.labelSmall,
                                        fontSize = 10.sp,
                                        color = if (selected) palette.primary else palette.textSecondary,
                                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
                                        maxLines = 1
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        // Controlled Root Exit Confirmation Dialog (Tier 8 of Back Navigation)
        if (navState.showExitConfirmDialog) {
            AlertDialog(
                onDismissRequest = { navState = navState.copy(showExitConfirmDialog = false) },
                title = { Text("Leave Build Studio?") },
                text = { Text("Your active workspace, open files, and terminal sessions remain saved. Return to Venom AI main screen?") },
                confirmButton = {
                    Button(
                        onClick = {
                            navState = navState.copy(showExitConfirmDialog = false)
                            onBack()
                        }
                    ) { Text("Leave Studio") }
                },
                dismissButton = {
                    TextButton(onClick = { navState = navState.copy(showExitConfirmDialog = false) }) {
                        Text("Stay")
                    }
                }
            )
        }

        // Edit Prompt Dialog
        editingMessageTarget?.let { targetMsg ->
            AlertDialog(
                onDismissRequest = { editingMessageTarget = null },
                title = { Text("Edit & Resubmit Prompt") },
                text = {
                    OutlinedTextField(
                        value = editPromptDraft,
                        onValueChange = { editPromptDraft = it },
                        modifier = Modifier.fillMaxWidth(),
                        maxLines = 5
                    )
                },
                confirmButton = {
                    Button(onClick = {
                        val clean = editPromptDraft.trim()
                        if (clean.isNotEmpty()) onEditAndResubmit(targetMsg.id, clean)
                        editingMessageTarget = null
                    }) { Text("Resubmit") }
                },
                dismissButton = { TextButton(onClick = { editingMessageTarget = null }) { Text("Cancel") } }
            )
        }

        // Provider Fallback Confirmation Dialog
        uiState.pendingFallbackSwitchPrompt?.let { fb ->
            AlertDialog(
                onDismissRequest = { onResolveFallbackPrompt(false) },
                title = { Text("Switch AI Provider?") },
                text = { Text("Primary provider ${fb.fromProvider.displayName} failed (${fb.failureReason}). Switch to ${fb.toProvider.displayName}?") },
                confirmButton = { Button(onClick = { onResolveFallbackPrompt(true) }) { Text("Switch") } },
                dismissButton = { TextButton(onClick = { onResolveFallbackPrompt(false) }) { Text("Cancel") } }
            )
        }
    }
}
