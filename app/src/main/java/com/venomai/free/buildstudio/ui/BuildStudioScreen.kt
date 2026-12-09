package com.venomai.free.buildstudio.ui

import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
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
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.foundation.layout.width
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
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalDrawerSheet
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.NavigationDrawerItem
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDrawerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import kotlinx.coroutines.launch
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.venomai.free.BuildConfig
import com.venomai.free.R
import com.venomai.free.buildstudio.BuildStudioAccessResolver
import com.venomai.free.buildstudio.chat.PersistedStudioTask
import com.venomai.free.buildstudio.chat.StudioChatMessage
import com.venomai.free.buildstudio.chat.StudioChatRole
import com.venomai.free.buildstudio.chat.StudioConversation
import com.venomai.free.buildstudio.chat.StudioExecutionStep
import com.venomai.free.buildstudio.chat.StudioGeneratedArtifact
import com.venomai.free.buildstudio.chat.StudioTaskItem
import com.venomai.free.buildstudio.chat.StudioTaskStatus
import com.venomai.free.buildstudio.providers.BuildProviderType
import com.venomai.free.buildstudio.providers.BuildTargetType
import com.venomai.free.buildstudio.storage.BuildStudioStorageUsage
import com.venomai.free.data.model.BuildStudioThemeMode
import com.venomai.free.data.model.VenomUiState
import com.venomai.free.ui.theme.LocalBuildStudioPalette
import com.venomai.free.ui.theme.VenomBuildStudioTheme
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@OptIn(ExperimentalLayoutApi::class)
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
    onClearTerminal: () -> Unit = {}
) {
    VenomBuildStudioTheme(themeMode = uiState.settings.buildStudioThemeMode) {
        val palette = LocalBuildStudioPalette.current
        val context = LocalContext.current
        val clipboard = LocalClipboardManager.current
        val entitlements = uiState.currentEntitlements()
        val access = remember(uiState.licenseState, entitlements) {
            BuildStudioAccessResolver.resolve(uiState.licenseState, entitlements)
        }

        var draftPrompt by remember { mutableStateOf("") }
        var editingMessageTarget by remember { mutableStateOf<StudioChatMessage?>(null) }
        var editPromptDraft by remember { mutableStateOf("") }
        var pendingSafArtifact by remember { mutableStateOf<StudioGeneratedArtifact?>(null) }
        var viewingArtifact by remember { mutableStateOf<StudioGeneratedArtifact?>(null) }
        var renamingArtifact by remember { mutableStateOf<StudioGeneratedArtifact?>(null) }
        var renameArtifactDraft by remember { mutableStateOf("") }

        var showSessionsDialog by remember { mutableStateOf(false) }
        var showTasksDialog by remember { mutableStateOf(false) }
        var showSettingsDialog by remember { mutableStateOf(false) }
        var showWorkspacePickerDialog by remember { mutableStateOf(false) }
        var showRunCommandDialog by remember { mutableStateOf(false) }
        var showLiveSummaryDialog by remember { mutableStateOf(false) }
        var commandDraft by remember { mutableStateOf("python3 --version || ls -la") }
        var activeDrawerSection by remember { mutableStateOf(StudioDrawerSection.AI_CHAT) }
        var activeWorkspaceTab by remember { mutableStateOf(StudioWorkspaceTab.CHAT) }
        var selectedCodeFilePath by remember { mutableStateOf<String?>(null) }
        val drawerState = rememberDrawerState(DrawerValue.Closed)
        val drawerScope = rememberCoroutineScope()

        val zipImportLauncher = rememberLauncherForActivityResult(
            contract = ActivityResultContracts.OpenDocument()
        ) { uri ->
            if (uri != null) {
                try {
                    val bytes = context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
                    val name = uri.lastPathSegment?.substringAfterLast('/')?.substringAfterLast(':') ?: "imported-project.zip"
                    if (bytes != null && bytes.isNotEmpty()) {
                        onImportZipToWorkspace(name, bytes)
                    }
                } catch (_: Exception) {}
            }
        }

        val safLauncher = rememberLauncherForActivityResult(
            contract = ActivityResultContracts.CreateDocument("*/*")
        ) { uri ->
            val artifact = pendingSafArtifact
            if (uri != null && artifact != null) {
                onExportSafUri(uri, artifact.bytes)
            }
            pendingSafArtifact = null
        }

        val listState = rememberLazyListState()
        LaunchedEffect(uiState.studioChatMessages.size, uiState.studioLiveExecutionSteps.size) {
            if (uiState.studioChatMessages.isNotEmpty()) {
                listState.animateScrollToItem(uiState.studioChatMessages.lastIndex)
            }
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
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Text(
                            text = "Venom Build Studio",
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold,
                            color = palette.textPrimary,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                        )
                        Text(
                            text = "${access.planTitle} • ${selectedProvider.displayName}",
                            style = MaterialTheme.typography.labelSmall,
                            color = palette.secondary,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 2.dp)
                        )
                        HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp))
                        StudioDrawerSection.entries.forEach { sec ->
                            NavigationDrawerItem(
                                label = {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text(sec.label, fontWeight = FontWeight.SemiBold)
                                        Text(sec.badge, style = MaterialTheme.typography.labelSmall, color = palette.primary)
                                    }
                                },
                                selected = activeDrawerSection == sec,
                                onClick = {
                                    drawerScope.launch { drawerState.close() }
                                    when (sec) {
                                        StudioDrawerSection.AI_CONFIG -> onOpenAiProviders()
                                        StudioDrawerSection.PROJECTS -> onOpenProjects()
                                        StudioDrawerSection.WEBSITE_BUILDER -> onOpenWebsiteBuilder()
                                        StudioDrawerSection.ANDROID_BUILDER -> onOpenAndroidBuilder()
                                        else -> activeDrawerSection = sec
                                    }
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
                // Clean Gemini / Claude-Style Header (zero truncated text)
                val activeProjectObj = uiState.buildStudioProjects.firstOrNull {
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
                val hasPreviewableHtml = remember(activeProjectFiles) {
                    activeProjectFiles.keys.any { it.endsWith(".html", ignoreCase = true) }
                }

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    FilledTonalIconButton(
                        onClick = { drawerScope.launch { drawerState.open() } },
                        modifier = Modifier.size(38.dp),
                        colors = IconButtonDefaults.filledTonalIconButtonColors(
                            containerColor = palette.primary.copy(alpha = 0.14f),
                            contentColor = palette.primary
                        )
                    ) {
                        Text("☰", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                    }
                    FilledTonalIconButton(
                        onClick = onBack,
                        modifier = Modifier.size(38.dp),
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
                            text = "Build Studio",
                            style = MaterialTheme.typography.titleMedium,
                            color = palette.textPrimary,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = "${activeProjectObj?.name ?: "New Workspace"} • ${activeSlot.selectedModel.ifBlank { selectedProvider.displayName }}",
                            style = MaterialTheme.typography.labelSmall,
                            color = palette.secondary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    FilledTonalIconButton(
                        onClick = {
                            onNewConversation()
                            activeDrawerSection = StudioDrawerSection.AI_CHAT
                            activeWorkspaceTab = StudioWorkspaceTab.CHAT
                        },
                        modifier = Modifier.size(36.dp),
                        colors = IconButtonDefaults.filledTonalIconButtonColors(
                            containerColor = palette.surfaceElevated,
                            contentColor = palette.textPrimary
                        )
                    ) {
                        Text("+", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    }
                    FilledTonalIconButton(
                        onClick = { showSettingsDialog = true },
                        modifier = Modifier.size(36.dp),
                        colors = IconButtonDefaults.filledTonalIconButtonColors(
                            containerColor = palette.surfaceElevated,
                            contentColor = palette.textPrimary
                        )
                    ) {
                        Text("⚙", style = MaterialTheme.typography.titleSmall)
                    }
                }

                // 4-Tab Coding Workspace Bar (Chat | Code | Preview | Terminal)
                if (activeDrawerSection == StudioDrawerSection.AI_CHAT) {
                    StudioWorkspaceTabBar(
                        activeTab = activeWorkspaceTab,
                        fileCount = activeProjectFiles.size,
                        hasPreviewableHtml = hasPreviewableHtml,
                        terminalCount = uiState.studioTerminalHistory.size,
                        palette = palette,
                        onSelectTab = { activeWorkspaceTab = it }
                    )
                }

                // Live Agent Execution Dashboard (real timeline + progress + Stop button)
                AnimatedVisibility(visible = uiState.isStudioChatBusy && uiState.studioLiveExecutionSteps.isNotEmpty()) {
                    StudioExecutionProgressCard(
                        steps = uiState.studioLiveExecutionSteps,
                        onStop = onStopChatGeneration,
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 4.dp)
                    )
                }

                // Animated Content Area across all Dedicated Drawer Screens
                AnimatedContent(
                    targetState = activeDrawerSection,
                    transitionSpec = { fadeIn() togetherWith fadeOut() },
                    modifier = Modifier.weight(1f).fillMaxWidth(),
                    label = "StudioDrawerContent"
                ) { section ->
                    when (section) {
                        StudioDrawerSection.CODING_WORKSPACE -> StudioCodingWorkspacePane(
                            uiState = uiState,
                            onPickWorkspace = { showWorkspacePickerDialog = true },
                            onImportZip = { zipImportLauncher.launch(arrayOf("application/zip", "application/x-zip-compressed", "*/*")) },
                            onExportZip = onExportWorkspaceZip,
                            onRollback = onRollbackWorkspace,
                            onGetProjectFiles = onGetProjectFiles,
                            onSaveProjectFile = onSaveProjectFile
                        )
                        StudioDrawerSection.FILE_MANAGER -> StudioFileManagerPane(
                            uiState = uiState,
                            onPreviewArtifact = { art -> viewingArtifact = art },
                            onDownloadArtifact = { art -> onExportDownloads(art.fileName, art.format.mimeType, art.bytes) },
                            onSafArtifact = { art ->
                                pendingSafArtifact = art
                                safLauncher.launch(art.fileName)
                            },
                            onShareArtifact = { art ->
                                val shareIntent = onCreateShareIntent(art.fileName, art.format.mimeType, art.bytes)
                                context.startActivity(Intent.createChooser(shareIntent, "Share ${art.fileName}"))
                            },
                            onRenameArtifact = { art ->
                                renamingArtifact = art
                                renameArtifactDraft = art.fileName
                            },
                            onDeleteArtifact = { art -> onDeleteArtifact(art.id) }
                        )
                        StudioDrawerSection.TERMINAL -> StudioTerminalPane(
                            uiState = uiState,
                            onExecuteCommand = onExecuteWorkspaceCommand
                        )
                        StudioDrawerSection.LIVE_EXECUTION -> StudioLiveExecutionPane(
                            uiState = uiState,
                            onStopActive = onStopChatGeneration,
                            onPauseResumeTask = onPauseOrResumeTask,
                            onCancelTask = onCancelTask,
                            onRetryTask = onRetryTask,
                            onClearFinished = onClearFinishedTasks
                        )
                        StudioDrawerSection.LIVE_SUMMARY -> StudioLiveSummaryPane(
                            uiState = uiState,
                            onStartLocalhost = onStartLocalhost,
                            onRestartLocalhost = onRestartLocalhost,
                            onStopLocalhost = onStopLocalhost,
                            onOpenLocalhostChrome = onOpenLocalhostChrome
                        )
                        StudioDrawerSection.HISTORY -> StudioHistoryPane(
                            uiState = uiState,
                            onNewConversation = {
                                onNewConversation()
                                activeDrawerSection = StudioDrawerSection.AI_CHAT
                            },
                            onSelectConversation = { id ->
                                onSelectConversation(id)
                                activeDrawerSection = StudioDrawerSection.AI_CHAT
                            },
                            onRenameConversation = onRenameConversation,
                            onDeleteConversation = onDeleteConversation
                        )
                        StudioDrawerSection.DOWNLOADS -> StudioDownloadsPane(
                            uiState = uiState,
                            onDownloadArtifact = { art -> onExportDownloads(art.fileName, art.format.mimeType, art.bytes) },
                            onShareArtifact = { art ->
                                val shareIntent = onCreateShareIntent(art.fileName, art.format.mimeType, art.bytes)
                                context.startActivity(Intent.createChooser(shareIntent, "Share ${art.fileName}"))
                            }
                        )
                        StudioDrawerSection.SETTINGS -> StudioDedicatedSettingsPane(
                            uiState = uiState,
                            isPaidUnlocked = access.hasAnyBuilderAccess,
                            onSelectThemeMode = onSelectThemeMode,
                            onToggleAutoVerify = onToggleAutoVerify,
                            onToggleAutoCheckpoint = onToggleAutoCheckpoint,
                            onToggleAutoExportZip = onToggleAutoExportZip,
                            onToggleAutoRunWebsite = onToggleAutoRunWebsite,
                            onOpenAiProviders = onOpenAiProviders,
                            onOpenApiKey = onOpenApiKey,
                            onOpenBackup = onOpenBackup,
                            onOpenPlans = onOpenPlansLicense
                        )
                        else -> Column(modifier = Modifier.fillMaxSize()) {
                            when (activeWorkspaceTab) {
                                StudioWorkspaceTab.CODE -> {
                                    StudioCodeWorkspaceTab(
                                        projectId = uiState.activeStudioWorkspaceProjectId,
                                        projectName = activeProjectObj?.name ?: "No Project",
                                        files = activeProjectFiles,
                                        initialSelectedPath = selectedCodeFilePath,
                                        palette = palette,
                                        onPickWorkspace = { showWorkspacePickerDialog = true },
                                        onSaveFile = onSaveProjectFile,
                                        onRenameFile = onRenameProjectFile,
                                        onDeleteFile = onDeleteProjectFile,
                                        onExportZip = onExportWorkspaceZip,
                                        onRunPreview = { activeWorkspaceTab = StudioWorkspaceTab.PREVIEW }
                                    )
                                }
                                StudioWorkspaceTab.PREVIEW -> {
                                    StudioLivePreviewTab(
                                        projectName = activeProjectObj?.name ?: "Workspace",
                                        files = activeProjectFiles,
                                        palette = palette,
                                        onOpenInChrome = onStartLocalhost,
                                        onEditCode = { activeWorkspaceTab = StudioWorkspaceTab.CODE },
                                        onAskAiToBuildSite = {
                                            activeWorkspaceTab = StudioWorkspaceTab.CHAT
                                            draftPrompt = "Build a modern, responsive interactive portfolio website with dark mode toggle, smooth animations, and clean layout in index.html, styles.css, and app.js."
                                        }
                                    )
                                }
                                StudioWorkspaceTab.TERMINAL -> {
                                    StudioTerminalTab(
                                        projectName = activeProjectObj?.name ?: "scratch",
                                        history = uiState.studioTerminalHistory,
                                        palette = palette,
                                        onExecuteCommand = onExecuteWorkspaceCommand,
                                        onClearTerminal = onClearTerminal
                                    )
                                }
                                StudioWorkspaceTab.CHAT -> {
                                    LazyColumn(
                                        state = listState,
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
                                                        border = BorderStroke(1.dp, palette.primary.copy(alpha = 0.5f))
                                                    ) {
                                                        Text(
                                                            text = "✦",
                                                            style = MaterialTheme.typography.headlineMedium,
                                                            color = palette.primary,
                                                            modifier = Modifier.padding(horizontal = 18.dp, vertical = 10.dp)
                                                        )
                                                    }
                                                    Text(
                                                        text = "What shall we build?",
                                                        style = MaterialTheme.typography.headlineSmall,
                                                        fontWeight = FontWeight.Bold,
                                                        color = palette.textPrimary
                                                    )
                                                    Text(
                                                        text = "Chat with Build Studio AI to create websites, edit & rename files, run live previews, and execute terminal commands.",
                                                        style = MaterialTheme.typography.bodySmall,
                                                        color = palette.textSecondary,
                                                        modifier = Modifier.padding(horizontal = 12.dp)
                                                    )
                                                    Spacer(Modifier.height(4.dp))
                                                    listOf(
                                                        "🌐 Build a modern SaaS landing page with interactive pricing & dark mode" to "Build a modern SaaS landing page with interactive pricing toggle, hero section, features grid, and smooth animations in index.html, styles.css, and app.js.",
                                                        "⚡ Create a sleek interactive calculator / dashboard web app" to "Build a sleek interactive scientific calculator & unit converter web app with glassmorphism UI in index.html, styles.css, and app.js.",
                                                        "📱 Generate a Jetpack Compose screen + README.md" to "Create a clean Jetpack Compose Profile screen in ProfileScreen.kt with README.md documentation."
                                                    ).forEach { (title, prompt) ->
                                                        Surface(
                                                            modifier = Modifier
                                                                .fillMaxWidth()
                                                                .clickable {
                                                                    if (!uiState.isStudioChatBusy) onSendChatMessage(prompt)
                                                                },
                                                            shape = RoundedCornerShape(14.dp),
                                                            color = palette.surfaceElevated,
                                                            border = BorderStroke(1.dp, palette.border)
                                                        ) {
                                                            Text(
                                                                text = title,
                                                                style = MaterialTheme.typography.bodyMedium,
                                                                fontWeight = FontWeight.Medium,
                                                                color = palette.textPrimary,
                                                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp)
                                                            )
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
                                                        topStart = 18.dp,
                                                        topEnd = 18.dp,
                                                        bottomStart = if (isUser) 18.dp else 6.dp,
                                                        bottomEnd = if (isUser) 6.dp else 18.dp
                                                    ),
                                                    color = if (isUser) palette.primary.copy(alpha = 0.18f) else palette.surfaceElevated,
                                                    border = BorderStroke(
                                                        1.dp,
                                                        if (isUser) palette.primary.copy(alpha = 0.45f) else palette.border.copy(alpha = 0.8f)
                                                    )
                                                ) {
                                                    Column(
                                                        modifier = Modifier.padding(14.dp),
                                                        verticalArrangement = Arrangement.spacedBy(10.dp)
                                                    ) {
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
                                                                Text(
                                                                    text = msg.modelUsed,
                                                                    style = MaterialTheme.typography.labelSmall,
                                                                    color = palette.textSecondary
                                                                )
                                                            }
                                                        }

                                                        RichStudioMessageBody(
                                                            text = msg.text,
                                                            palette = palette
                                                        )

                                                        // Inline Live Website Preview & Code Workspace Card right inside the AI reply!
                                                        val msgHasHtml = msg.fileChanges.any { it.path.endsWith(".html", ignoreCase = true) } ||
                                                            (msg.targetProjectId != null && msg.targetProjectId == uiState.activeStudioWorkspaceProjectId && hasPreviewableHtml)
                                                        if (!isUser && (msg.fileChanges.isNotEmpty() || msgHasHtml)) {
                                                            InlineWorkspaceResultCard(
                                                                projectName = msg.targetProjectName ?: activeProjectObj?.name,
                                                                fileChanges = msg.fileChanges,
                                                                hasHtml = msgHasHtml,
                                                                palette = palette,
                                                                onRunPreview = {
                                                                    msg.targetProjectId?.let { onSelectWorkspaceProject(it) }
                                                                    activeWorkspaceTab = StudioWorkspaceTab.PREVIEW
                                                                },
                                                                onOpenCode = { path ->
                                                                    msg.targetProjectId?.let { onSelectWorkspaceProject(it) }
                                                                    selectedCodeFilePath = path
                                                                    activeWorkspaceTab = StudioWorkspaceTab.CODE
                                                                }
                                                            )
                                                        }

                                                        // Generated Artifact Chips (.pdf, .md, .zip, .txt)
                                                        if (msg.artifacts.isNotEmpty()) {
                                                            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                                                msg.artifacts.forEach { art ->
                                                                    Surface(
                                                                        shape = RoundedCornerShape(12.dp),
                                                                        color = palette.surface,
                                                                        border = BorderStroke(1.dp, palette.border),
                                                                        modifier = Modifier
                                                                            .fillMaxWidth()
                                                                            .clickable { viewingArtifact = art }
                                                                    ) {
                                                                        Row(
                                                                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp),
                                                                            horizontalArrangement = Arrangement.SpaceBetween,
                                                                            verticalAlignment = Alignment.CenterVertically
                                                                        ) {
                                                                            Column(modifier = Modifier.weight(1f)) {
                                                                                Text(
                                                                                    text = "📄 ${art.fileName}",
                                                                                    style = MaterialTheme.typography.labelLarge,
                                                                                    color = palette.textPrimary,
                                                                                    fontWeight = FontWeight.SemiBold,
                                                                                    maxLines = 1,
                                                                                    overflow = TextOverflow.Ellipsis
                                                                                )
                                                                                Text(
                                                                                    text = "${art.format.name} • Tap to preview / export",
                                                                                    style = MaterialTheme.typography.labelSmall,
                                                                                    color = palette.textSecondary
                                                                                )
                                                                            }
                                                                            TextButton(onClick = {
                                                                                renamingArtifact = art
                                                                                renameArtifactDraft = art.fileName
                                                                            }) { Text("Rename", style = MaterialTheme.typography.labelSmall) }
                                                                        }
                                                                    }
                                                                }
                                                            }
                                                        }

                                                        // Clean compact message actions
                                                        Row(
                                                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                                                            verticalAlignment = Alignment.CenterVertically
                                                        ) {
                                                            Text(
                                                                text = "Copy",
                                                                style = MaterialTheme.typography.labelSmall,
                                                                color = palette.textSecondary,
                                                                modifier = Modifier.clickable {
                                                                    clipboard.setText(AnnotatedString(msg.text))
                                                                }
                                                            )
                                                            if (isUser) {
                                                                Text(
                                                                    text = "Edit",
                                                                    style = MaterialTheme.typography.labelSmall,
                                                                    color = palette.primary,
                                                                    modifier = Modifier.clickable {
                                                                        editingMessageTarget = msg
                                                                        editPromptDraft = msg.text
                                                                    }
                                                                )
                                                            } else if (msg.id == uiState.studioChatMessages.lastOrNull()?.id && !uiState.isStudioChatBusy) {
                                                                Text(
                                                                    text = "Regenerate",
                                                                    style = MaterialTheme.typography.labelSmall,
                                                                    color = palette.primary,
                                                                    modifier = Modifier.clickable { onRegenerateLast() }
                                                                )
                                                                Text(
                                                                    text = "Continue",
                                                                    style = MaterialTheme.typography.labelSmall,
                                                                    color = palette.secondary,
                                                                    modifier = Modifier.clickable { onContinueLast() }
                                                                )
                                                            }
                                                        }
                                                    }
                                                }
                                            }
                                        }

                                        if (uiState.isStudioChatBusy) {
                                            item {
                                                Surface(
                                                    shape = RoundedCornerShape(14.dp),
                                                    color = palette.surfaceElevated,
                                                    border = BorderStroke(1.dp, palette.primary.copy(alpha = 0.4f)),
                                                    modifier = Modifier.fillMaxWidth()
                                                ) {
                                                    Row(
                                                        modifier = Modifier.padding(12.dp),
                                                        verticalAlignment = Alignment.CenterVertically,
                                                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                                                    ) {
                                                        CircularProgressIndicator(
                                                            modifier = Modifier.size(18.dp),
                                                            strokeWidth = 2.dp,
                                                            color = palette.primary
                                                        )
                                                        Text(
                                                            text = uiState.studioLiveExecutionSteps.lastOrNull()?.detail
                                                                ?: "Venom Studio AI is building...",
                                                            style = MaterialTheme.typography.bodySmall,
                                                            color = palette.textPrimary,
                                                            modifier = Modifier.weight(1f)
                                                        )
                                                    }
                                                }
                                            }
                                        }
                                        item { Spacer(Modifier.height(6.dp)) }
                                    }

                                    // Sleek Gemini / Claude Bottom Pill Composer
                                    Surface(
                                        modifier = Modifier.fillMaxWidth(),
                                        color = palette.surface,
                                        border = BorderStroke(1.dp, palette.border.copy(alpha = 0.7f))
                                    ) {
                                        Column(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(horizontal = 12.dp, vertical = 8.dp),
                                            verticalArrangement = Arrangement.spacedBy(8.dp)
                                        ) {
                                            // Compact context row: Mode toggle + Workspace picker + Import ZIP + History
                                            Row(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .horizontalScroll(rememberScrollState()),
                                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                                verticalAlignment = Alignment.CenterVertically
                                            ) {
                                                val isWeb = uiState.studioChatTarget == BuildTargetType.WEBSITE
                                                Surface(
                                                    shape = RoundedCornerShape(999.dp),
                                                    color = palette.primary.copy(alpha = 0.16f),
                                                    border = BorderStroke(1.dp, palette.primary.copy(alpha = 0.45f)),
                                                    modifier = Modifier.clickable {
                                                        onSelectChatTarget(if (isWeb) BuildTargetType.ANDROID_APP else BuildTargetType.WEBSITE)
                                                    }
                                                ) {
                                                    Text(
                                                        text = if (isWeb) "🌐 Web AI ⇄" else "🤖 Android AI ⇄",
                                                        style = MaterialTheme.typography.labelSmall,
                                                        color = palette.primary,
                                                        fontWeight = FontWeight.Bold,
                                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                                                    )
                                                }
                                                Surface(
                                                    shape = RoundedCornerShape(999.dp),
                                                    color = palette.surfaceElevated,
                                                    border = BorderStroke(1.dp, palette.border),
                                                    modifier = Modifier.clickable { showWorkspacePickerDialog = true }
                                                ) {
                                                    Text(
                                                        text = "📁 ${activeProjectObj?.name ?: "Workspace"} ▾",
                                                        style = MaterialTheme.typography.labelSmall,
                                                        color = palette.textPrimary,
                                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                                                    )
                                                }
                                                Surface(
                                                    shape = RoundedCornerShape(999.dp),
                                                    color = palette.surfaceElevated,
                                                    border = BorderStroke(1.dp, palette.border),
                                                    modifier = Modifier.clickable { showSessionsDialog = true }
                                                ) {
                                                    Text(
                                                        text = "💬 Chats (${uiState.studioConversations.size})",
                                                        style = MaterialTheme.typography.labelSmall,
                                                        color = palette.textSecondary,
                                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                                                    )
                                                }
                                                Surface(
                                                    shape = RoundedCornerShape(999.dp),
                                                    color = palette.surfaceElevated,
                                                    border = BorderStroke(1.dp, palette.border),
                                                    modifier = Modifier.clickable {
                                                        zipImportLauncher.launch(arrayOf("application/zip", "application/octet-stream", "*/*"))
                                                    }
                                                ) {
                                                    Text(
                                                        text = "+ Import ZIP",
                                                        style = MaterialTheme.typography.labelSmall,
                                                        color = palette.secondary,
                                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                                                    )
                                                }
                                            }

                                            // Sleek Rounded Prompt Input Pill
                                            Row(
                                                modifier = Modifier.fillMaxWidth(),
                                                verticalAlignment = Alignment.Bottom,
                                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                                            ) {
                                                OutlinedTextField(
                                                    value = draftPrompt,
                                                    onValueChange = { draftPrompt = it },
                                                    placeholder = {
                                                        Text(
                                                            text = "Ask Build Studio AI to build, edit, or rename...",
                                                            style = MaterialTheme.typography.bodySmall
                                                        )
                                                    },
                                                    modifier = Modifier.weight(1f),
                                                    maxLines = 4,
                                                    shape = RoundedCornerShape(22.dp)
                                                )
                                                if (uiState.isStudioChatBusy) {
                                                    Button(
                                                        onClick = onStopChatGeneration,
                                                        shape = CircleShape,
                                                        colors = ButtonDefaults.buttonColors(
                                                            containerColor = palette.danger,
                                                            contentColor = Color.White
                                                        )
                                                    ) {
                                                        Text("■", fontWeight = FontWeight.Bold)
                                                    }
                                                } else {
                                                    Button(
                                                        onClick = {
                                                            val clean = draftPrompt.trim()
                                                            if (clean.isNotEmpty()) {
                                                                draftPrompt = ""
                                                                onSendChatMessage(clean)
                                                            }
                                                        },
                                                        enabled = draftPrompt.isNotBlank(),
                                                        shape = CircleShape,
                                                        colors = ButtonDefaults.buttonColors(
                                                            containerColor = palette.primary,
                                                            contentColor = com.venomai.free.ui.theme.VenomColors.onAccent(palette.primary)
                                                        )
                                                    ) {
                                                        Text("↑", fontWeight = FontWeight.Bold)
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        } // End AI_CHAT Column
                    } // End when(section)
                } // End AnimatedContent
            }
        }
        } // End ModalNavigationDrawer

        // Studio Artifact Preview / Editor Dialog (Markdown / PDF / ZIP / TXT / Code)
        val activeArt = viewingArtifact
        if (activeArt != null) {
            val latestArt = uiState.studioChatMessages
                .flatMap { it.artifacts }
                .firstOrNull { it.id == activeArt.id } ?: activeArt
            StudioArtifactViewerDialog(
                artifact = latestArt,
                onDismiss = { viewingArtifact = null },
                onSaveUpdatedArtifact = onUpdateArtifact,
                onDownload = { art -> onExportDownloads(art.fileName, art.format.mimeType, art.bytes) },
                onSafExport = { art ->
                    pendingSafArtifact = art
                    safLauncher.launch(art.fileName)
                },
                onShare = { art ->
                    val shareIntent = onCreateShareIntent(art.fileName, art.format.mimeType, art.bytes)
                    context.startActivity(Intent.createChooser(shareIntent, "Share ${art.fileName}"))
                }
            )
        }

        // Edit & Resubmit Prompt Dialog
        val editTarget = editingMessageTarget
        if (editTarget != null) {
            AlertDialog(
                onDismissRequest = { editingMessageTarget = null },
                title = { Text("Edit & Resubmit Prompt") },
                text = {
                    OutlinedTextField(
                        value = editPromptDraft,
                        onValueChange = { editPromptDraft = it },
                        maxLines = 5,
                        modifier = Modifier.fillMaxWidth()
                    )
                },
                confirmButton = {
                    Button(onClick = {
                        onEditAndResubmit(editTarget.id, editPromptDraft)
                        editingMessageTarget = null
                    }) { Text("Resubmit") }
                },
                dismissButton = {
                    TextButton(onClick = { editingMessageTarget = null }) { Text("Cancel") }
                }
            )
        }

        // Rename Generated File Dialog
        val renArt = renamingArtifact
        if (renArt != null) {
            AlertDialog(
                onDismissRequest = { renamingArtifact = null },
                title = { Text("Rename File") },
                text = {
                    OutlinedTextField(
                        value = renameArtifactDraft,
                        onValueChange = { renameArtifactDraft = it },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                },
                confirmButton = {
                    Button(onClick = {
                        onRenameArtifact(renArt.id, renameArtifactDraft)
                        renamingArtifact = null
                    }) { Text("Rename") }
                },
                dismissButton = {
                    TextButton(onClick = { renamingArtifact = null }) { Text("Cancel") }
                }
            )
        }

        // Conversations History / Search / Rename / Delete Dialog
        if (showSessionsDialog) {
            StudioConversationsDialog(
                conversations = uiState.studioConversations,
                activeId = uiState.activeStudioConversationId,
                onDismiss = { showSessionsDialog = false },
                onNew = {
                    onNewConversation()
                    showSessionsDialog = false
                },
                onSelect = {
                    onSelectConversation(it)
                    showSessionsDialog = false
                },
                onRename = onRenameConversation,
                onDelete = onDeleteConversation
            )
        }

        // Task Execution Queue Dialog
        if (showTasksDialog) {
            StudioTaskQueueDialog(
                tasks = uiState.studioTaskQueue,
                onDismiss = { showTasksDialog = false },
                onPauseResume = onPauseOrResumeTask,
                onCancel = onCancelTask,
                onRetry = onRetryTask,
                onClearFinished = onClearFinishedTasks
            )
        }

        // Dedicated Build Studio Settings Dialog (Implemented sections only)
        if (showSettingsDialog) {
            StudioSettingsDialog(
                uiState = uiState,
                isPaidUnlocked = access.hasAnyBuilderAccess,
                onDismiss = { showSettingsDialog = false },
                onSelectThemeMode = onSelectThemeMode,
                onOpenAiProviders = { showSettingsDialog = false; onOpenAiProviders() },
                onOpenApiKey = { showSettingsDialog = false; onOpenApiKey() },
                onOpenBackup = { showSettingsDialog = false; onOpenBackup() },
                onOpenPlans = { showSettingsDialog = false; onOpenPlansLicense() }
            )
        }

        val fallbackPrompt = uiState.pendingFallbackSwitchPrompt
        if (fallbackPrompt != null) {
            AlertDialog(
                onDismissRequest = { onResolveFallbackPrompt(false) },
                title = { Text("Switch AI Provider?") },
                text = {
                    Text(
                        "${fallbackPrompt.fromProvider.displayName} failed (${fallbackPrompt.failureReason}). Switch to ${fallbackPrompt.toProvider.displayName}?"
                    )
                },
                confirmButton = {
                    Button(onClick = { onResolveFallbackPrompt(true) }) { Text("Switch & Retry") }
                },
                dismissButton = {
                    TextButton(onClick = { onResolveFallbackPrompt(false) }) { Text("Cancel") }
                }
            )
        }

        if (showWorkspacePickerDialog) {
            AlertDialog(
                onDismissRequest = { showWorkspacePickerDialog = false },
                title = { Text("Persistent Workspace Project") },
                text = {
                    Column(
                        modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            border = BorderStroke(
                                1.dp,
                                if (uiState.activeStudioWorkspaceProjectId == null) palette.primary else palette.border
                            ),
                            modifier = Modifier.fillMaxWidth().clickable {
                                onSelectWorkspaceProject(null)
                                showWorkspacePickerDialog = false
                            }
                        ) {
                            Text("Standalone (No Active Project)", modifier = Modifier.padding(10.dp), fontWeight = FontWeight.SemiBold)
                        }
                        uiState.buildStudioProjects.forEach { proj ->
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                border = BorderStroke(
                                    1.dp,
                                    if (uiState.activeStudioWorkspaceProjectId == proj.id) palette.primary else palette.border
                                ),
                                modifier = Modifier.fillMaxWidth().clickable {
                                    onSelectWorkspaceProject(proj.id)
                                    showWorkspacePickerDialog = false
                                }
                            ) {
                                Column(modifier = Modifier.padding(10.dp)) {
                                    Text("${proj.name} (v${proj.currentVersionNumber})", fontWeight = FontWeight.Bold)
                                    Text("${proj.type.label} • ${proj.folder}", style = MaterialTheme.typography.labelSmall)
                                }
                            }
                        }
                    }
                },
                confirmButton = {
                    TextButton(onClick = { showWorkspacePickerDialog = false }) { Text("Close") }
                }
            )
        }

        if (showRunCommandDialog) {
            AlertDialog(
                onDismissRequest = { showRunCommandDialog = false },
                title = { Text("Run Workspace Command / Python") },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            "Executes directly inside the active project workspace directory using ProcessBuilder (stdout, stderr, and exit code captured honestly).",
                            style = MaterialTheme.typography.bodySmall
                        )
                        OutlinedTextField(
                            value = commandDraft,
                            onValueChange = { commandDraft = it },
                            label = { Text("Shell or python3 command") },
                            singleLine = false,
                            maxLines = 3,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                },
                confirmButton = {
                    Button(
                        onClick = {
                            onExecuteWorkspaceCommand(commandDraft)
                            showRunCommandDialog = false
                        },
                        enabled = commandDraft.isNotBlank()
                    ) { Text("Run") }
                },
                dismissButton = {
                    TextButton(onClick = { showRunCommandDialog = false }) { Text("Cancel") }
                }
            )
        }

        if (showLiveSummaryDialog) {
            val ls = uiState.localServerState
            val activeWs = uiState.buildStudioProjects.firstOrNull {
                it.id == (uiState.activeStudioWorkspaceProjectId ?: uiState.activeWebsiteProjectId)
            }
            AlertDialog(
                onDismissRequest = { showLiveSummaryDialog = false },
                title = { Text("Live Summary & Localhost Server") },
                text = {
                    Column(
                        modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = if (activeWs != null) "Active Project: ${activeWs.name} (v${activeWs.currentVersionNumber})" else "Active Project: None",
                            fontWeight = FontWeight.Bold
                        )
                        if (uiState.liveSummaryText.isNotBlank()) {
                            Text(uiState.liveSummaryText, style = MaterialTheme.typography.bodySmall)
                        }
                        if (uiState.studioLiveExecutionSteps.isNotEmpty()) {
                            Text("Latest Execution Timeline:", fontWeight = FontWeight.SemiBold, style = MaterialTheme.typography.labelMedium)
                            uiState.studioLiveExecutionSteps.forEach { st ->
                                Text("• ${st.stage}: ${st.detail}", style = MaterialTheme.typography.labelSmall)
                            }
                        }
                        HorizontalDivider()
                        Text("Localhost HTTP Server (127.0.0.1)", fontWeight = FontWeight.Bold)
                        Text(
                            text = if (ls.isRunning) "RUNNING at ${ls.url} (serving '${ls.projectName}')" else (ls.errorMessage ?: "Stopped"),
                            style = MaterialTheme.typography.bodySmall,
                            color = if (ls.isRunning) palette.secondary else palette.textSecondary
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            if (!ls.isRunning) {
                                Button(onClick = onStartLocalhost) { Text("Run Localhost") }
                            } else {
                                Button(onClick = { onOpenLocalhostChrome(ls.url) }) { Text("Open Chrome") }
                                OutlinedButton(onClick = onRestartLocalhost) { Text("Restart") }
                                OutlinedButton(onClick = onStopLocalhost) { Text("Stop", color = palette.danger) }
                            }
                        }
                    }
                },
                confirmButton = {
                    TextButton(onClick = { showLiveSummaryDialog = false }) { Text("Close") }
                }
            )
        }
    }
}

@Composable
private fun StudioExecutionProgressCard(
    steps: List<StudioExecutionStep>,
    onStop: () -> Unit,
    modifier: Modifier = Modifier
) {
    val palette = LocalBuildStudioPalette.current
    val completedCount = steps.count { it.completed }
    val progress = if (steps.isEmpty()) 0f else completedCount.toFloat() / steps.size.toFloat()
    ElevatedCard(
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.elevatedCardColors(containerColor = palette.surfaceElevated),
        modifier = modifier.fillMaxWidth().animateContentSize()
    ) {
        Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Real-Time Execution ($completedCount/${steps.size})",
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.Bold,
                    color = palette.primary
                )
                TextButton(onClick = onStop) {
                    Text("Stop", color = palette.danger, style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold)
                }
            }
            LinearProgressIndicator(
                progress = { progress },
                modifier = Modifier.fillMaxWidth()
            )
            steps.forEach { st ->
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Box(
                        modifier = Modifier
                            .size(8.dp)
                            .clip(CircleShape)
                            .background(if (st.completed) palette.secondary else palette.primary)
                    )
                    Text(
                        text = "${st.stage}: ${st.detail}",
                        style = MaterialTheme.typography.labelSmall,
                        color = palette.textSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}

@Composable
private fun StudioChatEmptyHero(
    isPaid: Boolean,
    onQuickPrompt: (String) -> Unit,
    onOpenBuyPlan: () -> Unit,
    onOpenApiKey: () -> Unit
) {
    val palette = LocalBuildStudioPalette.current
    ElevatedCard(
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.elevatedCardColors(containerColor = palette.surfaceElevated),
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 8.dp)
            .animateContentSize()
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text(
                text = "Venom Build Studio Agent",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = palette.textPrimary
            )
            Text(
                text = "Plans tasks, inspects active project files, generates production code & documentation (.md, .pdf, .zip, .txt, .html, .kt, .json), and opens interactive Studio previews & editors.",
                style = MaterialTheme.typography.bodyMedium,
                color = palette.textSecondary
            )
            listOf(
                "Create a professional Android Jetpack Compose architecture guide in ARCHITECTURE.md",
                "Generate a multi-page REST API & security specification in api-spec.pdf",
                "Build a clean starter project with README.md, config.json, and package as starter.zip"
            ).forEach { starter ->
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = palette.surfaceSubtle,
                    border = BorderStroke(1.dp, palette.border.copy(alpha = 0.45f)),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onQuickPrompt(starter) }
                ) {
                    Text(
                        text = starter,
                        style = MaterialTheme.typography.bodySmall,
                        color = palette.primary,
                        fontWeight = FontWeight.Medium,
                        modifier = Modifier.padding(11.dp)
                    )
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (!isPaid) {
                    Button(
                        onClick = onOpenBuyPlan,
                        shape = RoundedCornerShape(10.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = palette.primary)
                    ) { Text("Upgrade Plan") }
                }
                OutlinedButton(onClick = onOpenApiKey, shape = RoundedCornerShape(10.dp)) {
                    Text("Voice Live Key")
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun StudioChatBubble(
    message: StudioChatMessage,
    showRegenerateContinue: Boolean,
    onCopyFullText: () -> Unit,
    onEditUserPrompt: () -> Unit,
    onRegenerate: () -> Unit,
    onContinue: () -> Unit,
    onPreviewArtifact: (StudioGeneratedArtifact) -> Unit,
    onDownloadArtifact: (StudioGeneratedArtifact) -> Unit,
    onSafArtifact: (StudioGeneratedArtifact) -> Unit,
    onShareArtifact: (StudioGeneratedArtifact) -> Unit,
    onRenameArtifact: (StudioGeneratedArtifact) -> Unit,
    onDeleteArtifact: (StudioGeneratedArtifact) -> Unit
) {
    val palette = LocalBuildStudioPalette.current
    val isUser = message.role == StudioChatRole.USER
    var expandExecution by remember { mutableStateOf(false) }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .animateContentSize(),
        horizontalAlignment = if (isUser) Alignment.End else Alignment.Start
    ) {
        Surface(
            shape = RoundedCornerShape(16.dp),
            color = if (isUser) palette.primary else palette.surfaceElevated,
            border = if (isUser) null else BorderStroke(1.dp, palette.border.copy(alpha = 0.5f)),
            modifier = Modifier.fillMaxWidth(if (isUser) 0.9f else 0.99f)
        ) {
            Column(
                modifier = Modifier.padding(13.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (!isUser && message.providerUsed.isNotBlank()) {
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = palette.secondary.copy(alpha = 0.14f)
                    ) {
                        Text(
                            text = "${message.providerUsed} • ${message.modelUsed}",
                            style = MaterialTheme.typography.labelSmall,
                            color = palette.secondary,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                        )
                    }
                }

                if (isUser) {
                    Text(
                        text = message.text,
                        style = MaterialTheme.typography.bodyMedium,
                        color = Color.White
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            text = "Edit & Resubmit",
                            style = MaterialTheme.typography.labelSmall,
                            color = Color.White.copy(alpha = 0.85f),
                            modifier = Modifier.clickable(onClick = onEditUserPrompt)
                        )
                        Text(
                            text = "Copy",
                            style = MaterialTheme.typography.labelSmall,
                            color = Color.White.copy(alpha = 0.85f),
                            modifier = Modifier.clickable(onClick = onCopyFullText)
                        )
                    }
                } else {
                    RichMarkdownView(
                        markdown = message.text,
                        textColor = palette.textPrimary,
                        modifier = Modifier.fillMaxWidth()
                    )

                    if (message.executionSteps.isNotEmpty() || message.tasks.isNotEmpty()) {
                        TextButton(onClick = { expandExecution = !expandExecution }) {
                            Text(
                                text = if (expandExecution) "Hide Execution Details" else "Execution Details (${message.tasks.size} steps)",
                                style = MaterialTheme.typography.labelSmall
                            )
                        }
                        AnimatedVisibility(visible = expandExecution) {
                            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                message.executionSteps.forEach { step ->
                                    Text(
                                        text = "• ${step.stage}: ${step.detail}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = palette.textSecondary
                                    )
                                }
                                message.tasks.forEach { task ->
                                    StudioTaskRow(task)
                                }
                            }
                        }
                    }

                    if (message.fileChanges.isNotEmpty()) {
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(
                                text = "Incremental Workspace Changes (${message.fileChanges.size})",
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.Bold,
                                color = palette.secondary
                            )
                            message.fileChanges.forEach { ch ->
                                Text(
                                    text = "[${ch.action.name}] ${ch.path}" + if (ch.detail.isNotBlank()) " — ${ch.detail}" else "",
                                    style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
                                    color = palette.textPrimary
                                )
                            }
                        }
                    }

                    if (message.commandRuns.isNotEmpty()) {
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            message.commandRuns.forEach { run ->
                                Surface(
                                    shape = RoundedCornerShape(10.dp),
                                    color = Color(0xFF0F172A),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                        Text(
                                            text = "$ ${run.command}  [exit=${run.exitCode}, ${run.durationMs}ms]",
                                            style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
                                            color = if (run.exitCode == 0) Color(0xFF86EFAC) else Color(0xFFFCA5A5),
                                            fontWeight = FontWeight.Bold
                                        )
                                        if (run.stdout.isNotBlank()) {
                                            Text(
                                                text = run.stdout,
                                                style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                                                color = Color(0xFFE2E8F0)
                                            )
                                        }
                                        if (run.stderr.isNotBlank()) {
                                            Text(
                                                text = run.stderr,
                                                style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                                                color = Color(0xFFFCA5A5)
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }

                    if (message.artifacts.isNotEmpty()) {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(
                                text = "Generated Files (${message.artifacts.size})",
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.Bold,
                                color = palette.textSecondary
                            )
                            message.artifacts.forEach { art ->
                                StudioArtifactCard(
                                    artifact = art,
                                    onPreviewEdit = { onPreviewArtifact(art) },
                                    onDownload = { onDownloadArtifact(art) },
                                    onSaf = { onSafArtifact(art) },
                                    onShare = { onShareArtifact(art) },
                                    onRename = { onRenameArtifact(art) },
                                    onDelete = { onDeleteArtifact(art) }
                                )
                            }
                        }
                    }

                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        TextButton(onClick = onCopyFullText) {
                            Text("Copy Response", style = MaterialTheme.typography.labelSmall)
                        }
                        if (showRegenerateContinue) {
                            TextButton(onClick = onRegenerate) {
                                Text("Regenerate", style = MaterialTheme.typography.labelSmall)
                            }
                            TextButton(onClick = onContinue) {
                                Text("Continue", style = MaterialTheme.typography.labelSmall)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun StudioTaskRow(task: StudioTaskItem) {
    val palette = LocalBuildStudioPalette.current
    val badgeColor = when (task.status) {
        StudioTaskStatus.COMPLETED -> palette.secondary
        StudioTaskStatus.FAILED -> palette.danger
        StudioTaskStatus.CANCELLED -> palette.warning
        else -> palette.primary
    }
    Surface(
        shape = RoundedCornerShape(10.dp),
        color = palette.surfaceSubtle,
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier.padding(9.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(8.dp)
                    .clip(CircleShape)
                    .background(badgeColor)
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = task.title,
                    style = MaterialTheme.typography.labelMedium,
                    color = palette.textPrimary,
                    fontWeight = FontWeight.SemiBold
                )
                if (task.detail.isNotBlank()) {
                    Text(
                        text = task.detail,
                        style = MaterialTheme.typography.bodySmall,
                        color = palette.textSecondary
                    )
                }
            }
            Text(
                text = task.status.name,
                style = MaterialTheme.typography.labelSmall,
                color = badgeColor,
                fontWeight = FontWeight.Bold
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun StudioArtifactCard(
    artifact: StudioGeneratedArtifact,
    onPreviewEdit: () -> Unit,
    onDownload: () -> Unit,
    onSaf: () -> Unit,
    onShare: () -> Unit,
    onRename: () -> Unit,
    onDelete: () -> Unit
) {
    val palette = LocalBuildStudioPalette.current
    val createdLabel = remember(artifact.createdAtMs) {
        SimpleDateFormat("HH:mm", Locale.US).format(Date(artifact.createdAtMs))
    }
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = palette.surfaceSubtle,
        border = BorderStroke(1.dp, palette.primary.copy(alpha = 0.35f)),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(11.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = artifact.fileName,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color = palette.textPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = "${artifact.format.label} (${artifact.format.mimeType}) • ${BuildStudioStorageUsage.formatBytes(artifact.bytes.size.toLong())} • $createdLabel",
                        style = MaterialTheme.typography.labelSmall,
                        color = palette.textSecondary
                    )
                }
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = palette.primary.copy(alpha = 0.14f)
                ) {
                    Text(
                        text = ".${artifact.format.ext.uppercase()}",
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        color = palette.primary,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                    )
                }
            }

            if (!artifact.validationWarning.isNullOrBlank()) {
                Text(
                    text = "Warning: ${artifact.validationWarning}",
                    style = MaterialTheme.typography.labelSmall,
                    color = palette.warning
                )
            }

            if (artifact.previewText.isNotBlank()) {
                Text(
                    text = artifact.previewText.take(220),
                    style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                    color = palette.textSecondary,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis
                )
            }

            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Button(
                    onClick = onPreviewEdit,
                    shape = RoundedCornerShape(10.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = palette.primary)
                ) { Text("Open Studio") }
                OutlinedButton(onClick = onDownload, shape = RoundedCornerShape(10.dp)) { Text("Download") }
                OutlinedButton(onClick = onSaf, shape = RoundedCornerShape(10.dp)) { Text("Save Folder") }
                OutlinedButton(onClick = onShare, shape = RoundedCornerShape(10.dp)) { Text("Share") }
                OutlinedButton(onClick = onRename, shape = RoundedCornerShape(10.dp)) { Text("Rename") }
                OutlinedButton(
                    onClick = onDelete,
                    shape = RoundedCornerShape(10.dp),
                    border = BorderStroke(1.dp, palette.danger.copy(alpha = 0.55f))
                ) { Text("Delete", color = palette.danger) }
            }
        }
    }
}

@Composable
private fun StudioConversationsDialog(
    conversations: List<StudioConversation>,
    activeId: String,
    onDismiss: () -> Unit,
    onNew: () -> Unit,
    onSelect: (String) -> Unit,
    onRename: (String, String) -> Unit,
    onDelete: (String) -> Unit
) {
    var search by remember { mutableStateOf("") }
    var renameTarget by remember { mutableStateOf<StudioConversation?>(null) }
    var renameDraft by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Studio Conversations (${conversations.size})") },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedTextField(
                    value = search,
                    onValueChange = { search = it },
                    label = { Text("Search sessions") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Button(onClick = onNew, modifier = Modifier.fillMaxWidth()) {
                    Text("+ New Studio Session")
                }
                val filtered = conversations.filter {
                    search.isBlank() || it.title.contains(search, ignoreCase = true) ||
                        it.messages.any { m -> m.text.contains(search, ignoreCase = true) }
                }
                filtered.forEach { conv ->
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        border = BorderStroke(
                            1.dp,
                            if (conv.id == activeId) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline.copy(alpha = 0.4f)
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onSelect(conv.id) }
                    ) {
                        Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(conv.title, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text("${conv.target.shortLabel} • ${conv.messages.size} message(s)", style = MaterialTheme.typography.labelSmall)
                            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                TextButton(onClick = {
                                    renameTarget = conv
                                    renameDraft = conv.title
                                }) { Text("Rename") }
                                TextButton(onClick = { onDelete(conv.id) }) {
                                    Text("Delete", color = MaterialTheme.colorScheme.error)
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("Close") }
        }
    )

    val rt = renameTarget
    if (rt != null) {
        AlertDialog(
            onDismissRequest = { renameTarget = null },
            title = { Text("Rename Session") },
            text = {
                OutlinedTextField(
                    value = renameDraft,
                    onValueChange = { renameDraft = it },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                Button(onClick = {
                    onRename(rt.id, renameDraft)
                    renameTarget = null
                }) { Text("Save") }
            },
            dismissButton = {
                TextButton(onClick = { renameTarget = null }) { Text("Cancel") }
            }
        )
    }
}

@Composable
private fun StudioTaskQueueDialog(
    tasks: List<PersistedStudioTask>,
    onDismiss: () -> Unit,
    onPauseResume: (String) -> Unit,
    onCancel: (String) -> Unit,
    onRetry: (String) -> Unit,
    onClearFinished: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Task Queue & History (${tasks.size})") },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (tasks.isEmpty()) {
                    Text("No tasks recorded yet.")
                } else {
                    OutlinedButton(onClick = onClearFinished, modifier = Modifier.fillMaxWidth()) {
                        Text("Clear Finished Tasks")
                    }
                    tasks.forEach { t ->
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.4f)),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Text(t.title, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text("${t.targetLabel} • ${t.status.name} • ${t.progressNote}", style = MaterialTheme.typography.labelSmall)
                                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    if (t.status == StudioTaskStatus.RUNNING || t.status == StudioTaskStatus.PAUSED) {
                                        TextButton(onClick = { onPauseResume(t.id) }) {
                                            Text(if (t.status == StudioTaskStatus.PAUSED) "Resume" else "Pause")
                                        }
                                        TextButton(onClick = { onCancel(t.id) }) { Text("Cancel") }
                                    }
                                    if (t.status == StudioTaskStatus.FAILED || t.status == StudioTaskStatus.CANCELLED || t.status == StudioTaskStatus.PAUSED) {
                                        TextButton(onClick = { onRetry(t.id) }) { Text("Retry") }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("Close") }
        }
    )
}

@Composable
private fun StudioSettingsDialog(
    uiState: VenomUiState,
    isPaidUnlocked: Boolean,
    onDismiss: () -> Unit,
    onSelectThemeMode: (BuildStudioThemeMode) -> Unit,
    onOpenAiProviders: () -> Unit,
    onOpenApiKey: () -> Unit,
    onOpenBackup: () -> Unit,
    onOpenPlans: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Build Studio Settings") },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text("Appearance & Theme", fontWeight = FontWeight.Bold)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    BuildStudioThemeMode.entries.forEach { mode ->
                        FilterChip(
                            selected = uiState.settings.buildStudioThemeMode == mode,
                            onClick = { onSelectThemeMode(mode) },
                            label = { Text(mode.label) }
                        )
                    }
                }
                HorizontalDivider()
                Text("AI Providers & Key Isolation", fontWeight = FontWeight.Bold)
                Text(
                    "Website AI (${uiState.buildStudioAiConfig.websiteSettings.primaryProvider.displayName}) and Android AI (${uiState.buildStudioAiConfig.androidSettings.primaryProvider.displayName}) use encrypted keys strictly isolated from Gemini Live voice.",
                    style = MaterialTheme.typography.bodySmall
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = onOpenAiProviders) { Text("Coding Providers") }
                    OutlinedButton(onClick = onOpenApiKey) { Text("Voice Live Key") }
                }
                HorizontalDivider()
                Text("Storage, Backup & License", fontWeight = FontWeight.Bold)
                val usage = uiState.buildStudioStorageUsage
                Text(
                    "Projects: ${uiState.buildStudioProjects.size} • Storage: ${BuildStudioStorageUsage.formatBytes(usage?.totalBytesUsed ?: 0L)} • Plan: ${uiState.licenseState.formattedPlanTitle()} (${if (isPaidUnlocked) "Unlocked" else "Free"})",
                    style = MaterialTheme.typography.bodySmall
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = onOpenBackup) { Text("Backup & Restore") }
                    OutlinedButton(onClick = onOpenPlans) { Text("Plans") }
                }
                HorizontalDivider()
                Text(
                    "About: Venom Build Studio v${BuildConfig.VERSION_NAME} (Build ${BuildConfig.VERSION_CODE})",
                    style = MaterialTheme.typography.labelSmall
                )
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("Done") }
        }
    )
}
