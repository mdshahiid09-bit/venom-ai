package com.venomai.free.ui.screens

import com.venomai.free.ui.theme.VenomColors

import android.Manifest
import android.content.pm.PackageManager
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.TextButton
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.venomai.free.terminal.VenomLinuxSandbox
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import android.provider.Settings
import androidx.compose.animation.Crossfade
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.runtime.derivedStateOf
import androidx.compose.ui.draw.scale
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush as ComposeBrush
import androidx.compose.ui.platform.LocalConfiguration
import java.util.Calendar
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.ime
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.ui.graphics.Brush
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import com.venomai.free.R
import com.venomai.free.ui.screens.imagestudio.*
import com.venomai.free.data.chat.ChatAttachment
import com.venomai.free.taskagent.AgyDiffPreviewUtils
import com.venomai.free.taskagent.AgyErrorUtils
import com.venomai.free.taskagent.BoundedLogRingBuffer
import com.venomai.free.taskagent.LogLineEntry
import com.venomai.free.taskagent.TruncatedPreview
import com.venomai.free.taskagent.TaskAgentUiState
import com.venomai.free.taskagent.TaskChatMessage
import com.venomai.free.taskagent.TaskInputMode
import com.venomai.free.taskagent.TaskMacro
import com.venomai.free.taskagent.TaskMediaArtifact
import com.venomai.free.taskagent.TaskMediaExporter
import com.venomai.free.taskagent.TaskMediaType
import com.venomai.free.taskagent.TaskMessageRole
import com.venomai.free.terminal.TerminalFormatters
import com.venomai.free.ui.chat.AgentActionKind
import com.venomai.free.ui.chat.AgentActionLog
import com.venomai.free.ui.chat.AgentChecklistStep
import com.venomai.free.ui.chat.AgentProgressCard
import com.venomai.free.ui.chat.AgentProgressCardState
import com.venomai.free.ui.chat.AgentProgressUtils
import com.venomai.free.ui.chat.AgentStepStatus
import com.venomai.free.ui.components.ClayColors
import com.venomai.free.ui.components.claySurface
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Renders the Tasks tab inside ChatScreen using the EXACT same Transcript bubble/chip aesthetic,
 * plus '+' mode menu (Photo/Camera/File-PDF/Generate Image/Generate Video/Macros),
 * inline media/file preview/download/modify cards, 2s subtle hidden terminal chip,
 * and destructive action confirmation card.
 */
private object TasksUiTokens {
    val SurfaceDark: Color get() = VenomColors.DeepSpace
    val SurfaceElevated: Color get() = VenomColors.GlassFillStrong
    val GlassAlpha4: Color get() = VenomColors.GlassFill.copy(alpha = 0.72f)
    val GlassAlpha6: Color get() = VenomColors.GlassFill
    val GlassAlpha9: Color get() = VenomColors.GlassFillStrong
    val BorderSubtle: Color get() = VenomColors.GlassBorderSubtle
    val BorderStrong: Color get() = VenomColors.GlassBorder
    val BorderFocus: Color get() = VenomColors.CyanAccent.copy(alpha = 0.75f)
    val AccentStart: Color get() = VenomColors.VioletAccent
    val AccentEnd: Color get() = VenomColors.CyanAccent
    val AccentSubtle: Color get() = VenomColors.CyanAccent
    val AccentGlow: Color get() = VenomColors.CyanAccent.copy(alpha = 0.18f)
    val UserBubbleStart: Color get() = VenomColors.GlassFillStrong
    val UserBubbleEnd: Color get() = VenomColors.GlassFill
    val TextPrimary: Color get() = VenomColors.TextPrimary
    val TextSecondary: Color get() = VenomColors.TextSecondary
    val TextMuted: Color get() = VenomColors.TextMuted
    val SuccessGreen: Color get() = VenomColors.EmeraldAccent
    val ErrorRed: Color get() = VenomColors.CrimsonAccent
    val GoldHairline: Color get() = VenomColors.AmberAccent.copy(alpha = 0.42f)
    val GoldText: Color get() = VenomColors.AmberAccent
    val RadiusChip = 12.dp
    val RadiusCard = 18.dp
    val RadiusBubble = 20.dp
    val RadiusComposer = 28.dp
}

private class TasksTabUiHolder(
    initialWorkspace: VenomLinuxSandbox.BigWorkspaceSummary = VenomLinuxSandbox.BigWorkspaceSummary(
        rootPath = "",
        isExternalStorage = false,
        totalFiles = 0,
        totalFolders = 0,
        usedBytes = 0L
    )
) {
    val logRingBuffer = BoundedLogRingBuffer(maxLines = BoundedLogRingBuffer.DEFAULT_MAX_LINES)

    var inputText by mutableStateOf("")
    var pendingAttachments by mutableStateOf<List<ChatAttachment>>(emptyList())
    var showModeMenu by mutableStateOf(false)
    var showMacrosRow by mutableStateOf(false)
    var isProcessingAttachment by mutableStateOf(false)
    var attachNotice by mutableStateOf<String?>(null)
    var pendingCameraUri by mutableStateOf<Uri?>(null)
    var previewArtifact by mutableStateOf<TaskMediaArtifact?>(null)
    var showBigWorkspaceModal by mutableStateOf(false)
    var showSessionsModal by mutableStateOf(false)
    var showHistoryDrawer by mutableStateOf(false)
    var showOverflowMenu by mutableStateOf(false)
    var infoArtifact by mutableStateOf<TaskMediaArtifact?>(null)
    var drawerMenuSessionId by mutableStateOf<String?>(null)
    var pendingDeleteSession by mutableStateOf<com.venomai.free.taskagent.AgySessionRecord?>(null)
    var isComposerFocused by mutableStateOf(false)
    var linuxSetupDismissed by mutableStateOf(false)
    var showInlineLogsExpanded by mutableStateOf(false)
    var showAuthCardOverride by mutableStateOf(false)
    var authCardState by mutableStateOf(com.venomai.free.taskagent.AgyAuthCardState())
    var authVerifyJob by mutableStateOf<kotlinx.coroutines.Job?>(null)
    var isLaunchingAuthBrowser by mutableStateOf(false)
    var saveToastArtifact by mutableStateOf<TaskMediaArtifact?>(null)
    var historySearchQuery by mutableStateOf("")
    var renameTargetSession by mutableStateOf<com.venomai.free.taskagent.AgySessionRecord?>(null)
    var renameDraftText by mutableStateOf("")
    var folderTargetSession by mutableStateOf<com.venomai.free.taskagent.AgySessionRecord?>(null)
    var folderDraftText by mutableStateOf("")
    var modelTargetSession by mutableStateOf<com.venomai.free.taskagent.AgySessionRecord?>(null)
    var sessionClockNowMs by mutableStateOf(System.currentTimeMillis())
    var showTerminalDrawer by mutableStateOf(false)
    var terminalCmdInput by mutableStateOf("")
    var terminalLogLines by mutableStateOf<List<LogLineEntry>>(emptyList())
    var isRunningTerminalCmd by mutableStateOf(false)
    var codePreviewPath by mutableStateOf<String?>(null)
    var codePreviewResult by mutableStateOf<com.venomai.free.taskagent.TaskProviderClient.FileCodeDiffResult?>(null)
    var codePreviewTruncated by mutableStateOf<TruncatedPreview?>(null)
    var codePreviewLoading by mutableStateOf(false)
    var codePreviewTab by mutableStateOf("CODE")
    var workspaceRefreshTick by mutableStateOf(0)
    var workspaceSummary by mutableStateOf(initialWorkspace)
    var rootfsInstalledRoot by mutableStateOf(true)
    var queuedMessages by mutableStateOf<List<Pair<String, List<ChatAttachment>>>>(emptyList())
    var messageMenuId by mutableStateOf<String?>(null)
    var showAgentMonitor by mutableStateOf(false)
    var lastShellExitCode by mutableStateOf<Int?>(null)
    var showProjectPickerSheet by mutableStateOf(false)
    var showShieldPermissionPopup by mutableStateOf(false)
    var showTurnActivitySheet by mutableStateOf(false)
    var showReviewChangesDialog by mutableStateOf(false)
    var activeHtmlArtifact by mutableStateOf<TaskMediaArtifact?>(null)
    var changedFilesDiffs by mutableStateOf<List<com.venomai.free.taskagent.AgyChangedFileDiff>>(emptyList())
    var hasMirroredAuthHint by mutableStateOf(false)
    var authCheckBootDone by mutableStateOf(false)
    var showRunningSwitcherFromLimit by mutableStateOf(false)
    var editTargetMessage by mutableStateOf<TaskChatMessage?>(null)
    var editMessageDraft by mutableStateOf("")
    var deleteTargetMessage by mutableStateOf<TaskChatMessage?>(null)

    fun appendTerminalOutput(block: String) {
        logRingBuffer.appendBlock(block)
        terminalLogLines = logRingBuffer.snapshot()
    }
}

@Composable
fun TasksTabBody(
    taskState: TaskAgentUiState,
    onSubmitTask: (String, List<ChatAttachment>) -> Unit,
    onSelectInputMode: (TaskInputMode) -> Unit,
    onConfirmPending: () -> Unit,
    onCancelPending: () -> Unit,
    onRunMacro: (TaskMacro) -> Unit,
    onModifyFileWithAi: (TaskMediaArtifact, String) -> Unit,
    onRegenerateMedia: (TaskMediaArtifact, String) -> Unit,
    onOpenTaskSettings: () -> Unit,
    onFeedback: (String) -> Unit,
    onNavigateBackToTranscript: () -> Unit = {},
    isVerifiedMasterAdmin: Boolean = false,
    onOpenAdminCenter: () -> Unit = {},
    onClearTaskChat: () -> Unit = {},
    externalDrawerOpenRequest: Int = 0,
    externalOverflowOpenRequest: Int = 0,
    externalArtifactsOpenRequest: Int = 0,
    modifier: Modifier = Modifier
) {
    val ui = remember { TasksTabUiHolder() }
    val initialTasksScroll = remember { SectionScrollRegistry.getLazyState("tasks_tab_list") }
    val listState = rememberLazyListState(
        initialFirstVisibleItemIndex = initialTasksScroll.first,
        initialFirstVisibleItemScrollOffset = initialTasksScroll.second
    )
    val context = LocalContext.current

    DisposableEffect(Unit) {
        onDispose {
            SectionScrollRegistry.putLazyState(
                "tasks_tab_list",
                listState.firstVisibleItemIndex,
                listState.firstVisibleItemScrollOffset
            )
            ui.authVerifyJob?.cancel()
            ui.authVerifyJob = null
        }
    }

    TasksTabEffectsHost(
        ui = ui,
        taskState = taskState,
        listState = listState,
        externalDrawerOpenRequest = externalDrawerOpenRequest,
        externalOverflowOpenRequest = externalOverflowOpenRequest,
        externalArtifactsOpenRequest = externalArtifactsOpenRequest
    )

    val bridgeSvcRoot by com.venomai.free.terminal.VenomBridgeService.state.collectAsStateWithLifecycle()
    val linuxEnvRoot by com.venomai.free.terminal.VenomLinuxEnvManager.state.collectAsStateWithLifecycle()
    LaunchedEffect(linuxEnvRoot.status) {
        ui.rootfsInstalledRoot = withContext(Dispatchers.IO) {
            com.venomai.free.terminal.VenomLinuxEnvManager.isInstalled(context)
        }
    }
    LaunchedEffect(Unit) {
        ui.hasMirroredAuthHint = withContext(Dispatchers.IO) {
            com.venomai.free.taskagent.AgyAuthPersistenceMirror.hasMirroredAuth(context)
        }
        com.venomai.free.taskagent.TaskAgentRuntimeBridge.orchestrator?.silentRestoreAndRefreshAgyAuth()
        ui.authCheckBootDone = true
    }
    LaunchedEffect(taskState.isRunning, ui.queuedMessages.size) {
        if (!taskState.isRunning && ui.queuedMessages.isNotEmpty()) {
            val (nextTxt, nextAtts) = ui.queuedMessages.first()
            ui.queuedMessages = ui.queuedMessages.drop(1)
            onSubmitTask(nextTxt, nextAtts)
        }
    }

    val agyOnlineRoot by remember(taskState.agyBridgeStatus.bridgeOnline, bridgeSvcRoot.bridgeReachable) {
        derivedStateOf { taskState.agyBridgeStatus.bridgeOnline || bridgeSvcRoot.bridgeReachable }
    }
    val activeSessionRecRoot = taskState.sessions.firstOrNull { it.id == taskState.activeSessionId }
    val activeModelRoot = activeSessionRecRoot?.modelId?.takeIf { it.isNotBlank() }
        ?: taskState.config.primaryModel.ifBlank { taskState.config.primaryProvider.displayName }.removePrefix("models/")

    val isAgyProvider = taskState.config.primaryProvider == com.venomai.free.taskagent.TaskAiProvider.ANTIGRAVITY_CLI
    val showLinuxSetupGate = isAgyProvider && !ui.linuxSetupDismissed && (
        !ui.rootfsInstalledRoot ||
            linuxEnvRoot.status == com.venomai.free.terminal.LinuxEnvStatus.DOWNLOADING ||
            linuxEnvRoot.status == com.venomai.free.terminal.LinuxEnvStatus.EXTRACTING ||
            linuxEnvRoot.status == com.venomai.free.terminal.LinuxEnvStatus.ERROR
        )
    val showGoogleAuthGate = isAgyProvider && ui.rootfsInstalledRoot && !showLinuxSetupGate && (
        ui.showAuthCardOverride ||
            ui.authCardState.phase == com.venomai.free.taskagent.AgyAuthCardPhase.SUCCESS ||
            (
                ui.authCheckBootDone &&
                    !taskState.isSilentReconnecting &&
                    com.venomai.free.taskagent.AgyAuthPersistenceMirror.shouldShowGoogleSignInCard(taskState.sessionAuthState)
                )
        )

    TasksTabBackHandler(ui, taskState.isRunning, onFeedback, onNavigateBackToTranscript)
    TasksTabDialogsHost(
        ui = ui,
        taskState = taskState,
        activeModelRoot = activeModelRoot,
        activeSessionRecRoot = activeSessionRecRoot,
        onSubmitTask = onSubmitTask,
        onModifyFileWithAi = onModifyFileWithAi,
        onRegenerateMedia = onRegenerateMedia,
        onOpenTaskSettings = onOpenTaskSettings,
        onFeedback = onFeedback
    )

    TasksFilePickerHost(ui = ui) { onPickGallery, onPickImageDoc, onPickPdf, onPickCode, onPickFile, onRequestCamera ->
        Box(modifier = modifier.fillMaxSize()) {
            Column(modifier = Modifier.fillMaxSize()) {
                if (showLinuxSetupGate) {
                    AgyLinuxSetupCard(
                        linuxEnv = linuxEnvRoot,
                        onInstallOrRetry = { com.venomai.free.terminal.VenomLinuxEnvManager.startInstall(context) },
                        onLater = { ui.linuxSetupDismissed = true },
                        modifier = Modifier.weight(1f)
                    )
                } else if (showGoogleAuthGate) {
                    TasksTabGoogleAuthHost(
                        ui = ui,
                        bridgeOnline = agyOnlineRoot,
                        onFeedback = onFeedback,
                        modifier = Modifier.weight(1f)
                    )
                } else {
                    TasksTabWorkspaceContent(
                        ui = ui,
                        taskState = taskState,
                        engineLogs = bridgeSvcRoot.engineLogs,
                        isAgyProvider = isAgyProvider,
                        listState = listState,
                        onSubmitTask = onSubmitTask,
                        onSelectInputMode = onSelectInputMode,
                        onConfirmPending = onConfirmPending,
                        onCancelPending = onCancelPending,
                        onRunMacro = onRunMacro,
                        onPickGallery = onPickGallery,
                        onPickImageDoc = onPickImageDoc,
                        onPickPdf = onPickPdf,
                        onPickCode = onPickCode,
                        onPickFile = onPickFile,
                        onRequestCamera = onRequestCamera,
                        onOpenTaskSettings = onOpenTaskSettings,
                        onFeedback = onFeedback,
                        modifier = Modifier.weight(1f)
                    )
                }
            }
            TasksTabDrawerHost(
                ui = ui,
                taskState = taskState,
                agyOnlineRoot = agyOnlineRoot,
                activeSessionRecRoot = activeSessionRecRoot,
                isVerifiedMasterAdmin = isVerifiedMasterAdmin,
                onOpenTaskSettings = onOpenTaskSettings,
                onOpenAdminCenter = onOpenAdminCenter,
                onClearTaskChat = onClearTaskChat,
                onFeedback = onFeedback
            )
        }
    }
}

@Composable
private fun TasksTabEffectsHost(
    ui: TasksTabUiHolder,
    taskState: TaskAgentUiState,
    listState: androidx.compose.foundation.lazy.LazyListState,
    externalDrawerOpenRequest: Int,
    externalOverflowOpenRequest: Int,
    externalArtifactsOpenRequest: Int = 0
) {
    val context = LocalContext.current
    LaunchedEffect(ui.saveToastArtifact) {
        if (ui.saveToastArtifact != null) {
            kotlinx.coroutines.delay(3500L)
            ui.saveToastArtifact = null
        }
    }
    LaunchedEffect(taskState.activeSessionId) {
        val saved = SectionScrollRegistry.getLazyState("tasks_tab_list_${taskState.activeSessionId}")
        if (saved.first > 0 || saved.second > 0) {
            runCatching { listState.scrollToItem(saved.first, saved.second) }
        }
    }
    LaunchedEffect(listState.firstVisibleItemIndex, listState.firstVisibleItemScrollOffset, taskState.activeSessionId) {
        SectionScrollRegistry.putLazyState(
            "tasks_tab_list_${taskState.activeSessionId}",
            listState.firstVisibleItemIndex,
            listState.firstVisibleItemScrollOffset
        )
    }
    LaunchedEffect(externalDrawerOpenRequest) {
        if (externalDrawerOpenRequest > 0) ui.showHistoryDrawer = true
    }
    LaunchedEffect(externalArtifactsOpenRequest) {
        if (externalArtifactsOpenRequest > 0) {
            ui.workspaceRefreshTick++
            ui.showBigWorkspaceModal = true
        }
    }
    LaunchedEffect(externalOverflowOpenRequest) {
        if (externalOverflowOpenRequest > 0) ui.showOverflowMenu = true
    }
    LaunchedEffect(ui.showHistoryDrawer && taskState.runningSessionIds.isNotEmpty()) {
        while (ui.showHistoryDrawer && taskState.runningSessionIds.isNotEmpty()) {
            ui.sessionClockNowMs = System.currentTimeMillis()
            kotlinx.coroutines.delay(1000L)
        }
    }
    LaunchedEffect(ui.workspaceRefreshTick, taskState.isRunning, taskState.activeSessionId) {
        ui.workspaceSummary = withContext(Dispatchers.IO) {
            VenomLinuxSandbox.inspectBigWorkspace(context)
        }
        if (!taskState.isRunning && taskState.messages.isNotEmpty() && taskState.agyBridgeStatus.bridgeOnline) {
            val activeDir = taskState.sessions
                .firstOrNull { it.id == taskState.activeSessionId }
                ?.workspaceDir?.takeIf { it.isNotBlank() }
                ?: ui.workspaceSummary.rootPath
            val escapedDir = activeDir.replace("'", "'\"'\"'")
            val cmd = if (activeDir.isNotBlank()) {
                "cd '$escapedDir' && git diff --numstat && echo '__VENOM_DIFF__' && git diff && echo '__VENOM_UNTRACKED__' && git ls-files --others --exclude-standard"
            } else {
                "git diff --numstat && echo '__VENOM_DIFF__' && git diff && echo '__VENOM_UNTRACKED__' && git ls-files --others --exclude-standard"
            }
            com.venomai.free.taskagent.TaskAgentRuntimeBridge.orchestrator?.runAgyCliCommand(cmd) { rawOut ->
                val sec1 = rawOut.substringBefore("__VENOM_DIFF__", "")
                val afterDiff = rawOut.substringAfter("__VENOM_DIFF__", "")
                val diffPart = afterDiff.substringBefore("__VENOM_UNTRACKED__", "")
                val untrackedPart = afterDiff.substringAfter("__VENOM_UNTRACKED__", "")
                val untracked = untrackedPart.lineSequence().map { it.trim() }.filter { it.isNotEmpty() && !it.startsWith("Command error") }.toList()
                val parsed = com.venomai.free.taskagent.parseGitNumstatAndDiff(sec1, diffPart, untracked)
                ui.changedFilesDiffs = parsed
            }
        }
    }
    val isNearBottom by remember {
        derivedStateOf {
            val total = listState.layoutInfo.totalItemsCount
            if (total <= 1) true
            else {
                val lastVisible = listState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0
                lastVisible >= total - 3
            }
        }
    }
    val lastMsg = taskState.messages.lastOrNull()
    val lastMsgLen = lastMsg?.text?.length ?: 0
    val streamLen = taskState.streamingPreviewText.length
    val density = LocalDensity.current
    val imeBottomPx = WindowInsets.ime.getBottom(density)
    LaunchedEffect(
        taskState.messages.size,
        lastMsg?.id,
        lastMsgLen,
        taskState.isRunning,
        taskState.liveWorkSteps.size,
        streamLen,
        ui.queuedMessages.size,
        imeBottomPx > 0
    ) {
        val total = listState.layoutInfo.totalItemsCount
        if (total <= 0) return@LaunchedEffect
        val userJustSent = lastMsg?.role == TaskMessageRole.USER
        if (isNearBottom || userJustSent || ui.queuedMessages.isNotEmpty()) {
            listState.animateScrollToItem(total - 1)
        }
    }
}

@Composable
private fun TasksTabBackHandler(
    ui: TasksTabUiHolder,
    isRunning: Boolean,
    onFeedback: (String) -> Unit,
    onNavigateBackToTranscript: () -> Unit
) {
    BackHandler(enabled = true) {
        when {
            ui.previewArtifact != null -> ui.previewArtifact = null
            ui.codePreviewPath != null -> { ui.codePreviewPath = null; ui.codePreviewResult = null }
            ui.showTerminalDrawer -> ui.showTerminalDrawer = false
            ui.modelTargetSession != null -> ui.modelTargetSession = null
            ui.folderTargetSession != null -> ui.folderTargetSession = null
            ui.renameTargetSession != null -> ui.renameTargetSession = null
            ui.editTargetMessage != null -> ui.editTargetMessage = null
            ui.deleteTargetMessage != null -> ui.deleteTargetMessage = null
            ui.infoArtifact != null -> ui.infoArtifact = null
            ui.pendingDeleteSession != null -> ui.pendingDeleteSession = null
            ui.showOverflowMenu -> ui.showOverflowMenu = false
            ui.showHistoryDrawer -> ui.showHistoryDrawer = false
            ui.showSessionsModal -> ui.showSessionsModal = false
            ui.showBigWorkspaceModal -> ui.showBigWorkspaceModal = false
            ui.showModeMenu -> ui.showModeMenu = false
            ui.showMacrosRow -> ui.showMacrosRow = false
            isRunning -> {
                onFeedback("Venom Code is running in the background — switching to Transcript.")
                onNavigateBackToTranscript()
            }
            else -> onNavigateBackToTranscript()
        }
    }
}

@Composable
private fun TasksFilePickerHost(
    ui: TasksTabUiHolder,
    content: @Composable (
        onPickGallery: () -> Unit,
        onPickImageDoc: () -> Unit,
        onPickPdf: () -> Unit,
        onPickCode: () -> Unit,
        onPickFile: () -> Unit,
        onRequestCamera: () -> Unit
    ) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    val handleSingleUri: (Uri?, Boolean) -> Unit = { uri, forceImg ->
        ui.showModeMenu = false
        if (uri != null) {
            ui.isProcessingAttachment = true
            ui.attachNotice = null
            scope.launch {
                val res = withContext(Dispatchers.IO) {
                    loadTaskAttachmentChecked(context, uri, forceImage = forceImg)
                }
                ui.isProcessingAttachment = false
                if (res.first != null) {
                    ui.pendingAttachments = (ui.pendingAttachments + res.first!!)
                        .takeLast(com.venomai.free.ui.components.VenomCodeAttachmentValidator.MAX_ATTACHMENTS)
                } else {
                    ui.attachNotice = res.second ?: "Unsupported or unreadable file."
                }
            }
        }
    }

    val imagePicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.GetMultipleContents()
    ) { uris ->
        ui.showModeMenu = false
        if (uris.isNotEmpty()) {
            ui.isProcessingAttachment = true
            ui.attachNotice = null
            scope.launch {
                val results = withContext(Dispatchers.IO) {
                    uris.take(com.venomai.free.ui.components.VenomCodeAttachmentValidator.MAX_ATTACHMENTS)
                        .map { loadTaskAttachmentChecked(context, it, forceImage = true) }
                }
                ui.isProcessingAttachment = false
                val loaded = results.mapNotNull { it.first }
                if (loaded.isNotEmpty()) {
                    ui.pendingAttachments = (ui.pendingAttachments + loaded)
                        .takeLast(com.venomai.free.ui.components.VenomCodeAttachmentValidator.MAX_ATTACHMENTS)
                    val firstErr = results.firstOrNull { it.first == null }?.second
                    if (!firstErr.isNullOrBlank()) ui.attachNotice = firstErr
                } else {
                    ui.attachNotice = results.firstOrNull()?.second ?: "Could not load selected image(s)."
                }
            }
        }
    }

    val imageDocPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri -> handleSingleUri(uri, true) }

    val filePicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri -> handleSingleUri(uri, false) }

    val cameraLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.TakePicture()
    ) { ok ->
        ui.showModeMenu = false
        val uri = ui.pendingCameraUri
        ui.pendingCameraUri = null
        if (ok && uri != null) {
            handleSingleUri(uri, true)
        }
    }

    val launchCamera: () -> Unit = {
        runCatching {
            val dir = File(context.cacheDir, "task_camera").apply { mkdirs() }
            val photo = File(dir, "task_cam_${System.currentTimeMillis()}.jpg")
            val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", photo)
            ui.pendingCameraUri = uri
            cameraLauncher.launch(uri)
        }.onFailure { ui.attachNotice = "Could not open camera." }
    }

    val cameraPermLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) launchCamera() else ui.attachNotice = "Camera permission is required."
    }

    content(
        { imagePicker.launch("image/*") },
        { imageDocPicker.launch(arrayOf("image/*")) },
        { filePicker.launch(arrayOf("application/pdf")) },
        { filePicker.launch(com.venomai.free.ui.components.VenomCodeAttachmentValidator.codePickerMimeTypes) },
        { filePicker.launch(arrayOf("*/*")) },
        {
            val granted = ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED
            if (granted) launchCamera() else cameraPermLauncher.launch(Manifest.permission.CAMERA)
        }
    )
}

@Composable
private fun TasksTabGoogleAuthHost(
    ui: TasksTabUiHolder,
    bridgeOnline: Boolean,
    onFeedback: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val customTabToolbarColor = VenomColors.MidnightSurface.toArgb()

    val startAuthVerification: (String) -> Unit = { rawInput ->
        val extracted = com.venomai.free.taskagent.AgyAuthStateMachine.extractAuthorizeCode(rawInput)
        if (!com.venomai.free.taskagent.AgyAuthStateMachine.isValidLookingAuthCode(extracted)) {
            ui.authCardState = com.venomai.free.taskagent.AgyAuthStateMachine.onVerifyFailed(
                ui.authCardState,
                "Invalid Authorize code format. Copy the full code from Google's browser page and paste it again."
            )
        } else {
            ui.authVerifyJob?.cancel()
            ui.authCardState = com.venomai.free.taskagent.AgyAuthStateMachine.onVerifyStarted(ui.authCardState)
            ui.authVerifyJob = scope.launch {
                val orch = com.venomai.free.taskagent.TaskAgentRuntimeBridge.orchestrator
                if (orch == null) {
                    ui.authCardState = com.venomai.free.taskagent.AgyAuthStateMachine.onVerifyFailed(
                        ui.authCardState,
                        "Antigravity engine is unavailable. Restart the engine and retry."
                    )
                    return@launch
                }
                val outcome = try {
                    kotlinx.coroutines.withTimeoutOrNull(35_000L) {
                        kotlinx.coroutines.suspendCancellableCoroutine<Pair<Boolean, String>> { cont ->
                            orch.submitAgyAuthCode(extracted) { authed, msg ->
                                if (cont.isActive) cont.resumeWith(Result.success(authed to msg))
                            }
                        }
                    } ?: (false to "Request timed out while verifying Authorize code. Check internet and retry.")
                } catch (_: kotlinx.coroutines.CancellationException) {
                    return@launch
                }
                if (outcome.first) {
                    ui.authCardState = com.venomai.free.taskagent.AgyAuthStateMachine.onVerifySucceeded(ui.authCardState)
                    onFeedback("Signed in to Google successfully!")
                    kotlinx.coroutines.delay(850L)
                    ui.showAuthCardOverride = false
                    ui.authCardState = com.venomai.free.taskagent.AgyAuthCardState()
                } else {
                    ui.authCardState = com.venomai.free.taskagent.AgyAuthStateMachine.onVerifyFailed(
                        ui.authCardState,
                        outcome.second
                    )
                }
            }
        }
    }

    val launchGoogleOAuthBrowser: () -> Unit = {
        val orch = com.venomai.free.taskagent.TaskAgentRuntimeBridge.orchestrator
        if (orch == null) {
            ui.authCardState = com.venomai.free.taskagent.AgyAuthStateMachine.onVerifyFailed(
                ui.authCardState,
                "Engine is offline — start the Linux Engine first."
            )
        } else {
            ui.isLaunchingAuthBrowser = true
            orch.triggerAgyLogin { authUrl, msg ->
                ui.isLaunchingAuthBrowser = false
                if (authUrl.isNotBlank()) {
                    val opened = openInCustomTabOrBrowser(context, authUrl, customTabToolbarColor)
                    ui.authCardState = com.venomai.free.taskagent.AgyAuthStateMachine.onBrowserOpened(ui.authCardState, authUrl)
                    if (!opened) {
                        onFeedback("Could not open browser automatically. Check your default browser.")
                    }
                } else {
                    ui.authCardState = com.venomai.free.taskagent.AgyAuthStateMachine.onVerifyFailed(
                        ui.authCardState,
                        msg.ifBlank { "Could not generate Google Sign-In URL. Check connection and retry." }
                    )
                }
            }
        }
    }

    AgyGoogleAuthCard(
        authState = ui.authCardState,
        bridgeOnline = bridgeOnline,
        isLaunchingBrowser = ui.isLaunchingAuthBrowser,
        onSignInClick = launchGoogleOAuthBrowser,
        onCodeChanged = { newText ->
            val (nextState, shouldAutoVerify) = com.venomai.free.taskagent.AgyAuthStateMachine.onCodeChanged(ui.authCardState, newText)
            ui.authCardState = nextState
            if (shouldAutoVerify) startAuthVerification(newText)
        },
        onManualVerifyClick = { startAuthVerification(ui.authCardState.codeInput) },
        onCancelVerify = {
            ui.authVerifyJob?.cancel()
            ui.authVerifyJob = null
            ui.authCardState = com.venomai.free.taskagent.AgyAuthStateMachine.onVerifyCancelled(ui.authCardState)
        },
        onRetry = {
            if (ui.authCardState.codeInput.isNotBlank() &&
                com.venomai.free.taskagent.AgyAuthStateMachine.isValidLookingAuthCode(ui.authCardState.codeInput)
            ) {
                startAuthVerification(ui.authCardState.codeInput)
            } else {
                ui.authCardState = com.venomai.free.taskagent.AgyAuthStateMachine.onRetry(ui.authCardState)
                com.venomai.free.taskagent.TaskAgentRuntimeBridge.orchestrator?.refreshAgyBridgeStatus()
            }
        },
        onStartEngineClick = {
            com.venomai.free.taskagent.TaskAgentRuntimeBridge.orchestrator?.startOrRestartBridgeService()
        },
        modifier = modifier
    )
}

@Composable
private fun TasksTabDialogsHost(
    ui: TasksTabUiHolder,
    taskState: TaskAgentUiState,
    activeModelRoot: String,
    activeSessionRecRoot: com.venomai.free.taskagent.AgySessionRecord?,
    onSubmitTask: (String, List<ChatAttachment>) -> Unit,
    onModifyFileWithAi: (TaskMediaArtifact, String) -> Unit,
    onRegenerateMedia: (TaskMediaArtifact, String) -> Unit,
    onOpenTaskSettings: () -> Unit = {},
    onFeedback: (String) -> Unit
) {
    TasksTabCodePreviewDialog(ui = ui, onFeedback = onFeedback)
    TasksTabTerminalDialog(ui = ui, taskState = taskState, onSubmitTask = onSubmitTask)
    TasksTabRenameAndFolderDialogs(ui = ui, onFeedback = onFeedback)
    TasksTabModelDialog(ui = ui, taskState = taskState, onFeedback = onFeedback)
    TasksTabDeleteAndSessionsDialogs(ui = ui, taskState = taskState, onFeedback = onFeedback)
    TasksTabBigWorkspaceDialog(ui = ui, onFeedback = onFeedback)
    if (ui.showProjectPickerSheet) {
        val ctx = LocalContext.current
        val scope = rememberCoroutineScope()
        val recentProjects = remember(ui.showProjectPickerSheet, taskState.sessions) {
            (com.venomai.free.taskagent.AgyReferencePreferences.loadRecentProjects(ctx) +
                taskState.sessions.mapNotNull { it.workspaceDir.takeIf { d -> d.isNotBlank() } })
                .distinct()
                .take(8)
        }
        val activeDir = activeSessionRecRoot?.workspaceDir.orEmpty()
        AgyProjectPickerBottomSheet(
            currentPath = activeDir,
            recentProjects = recentProjects,
            onSelectProject = { path ->
                scope.launch(Dispatchers.IO) {
                    com.venomai.free.taskagent.AgyReferencePreferences.recordRecentProject(ctx, path)
                }
                activeSessionRecRoot?.let { rec ->
                    com.venomai.free.taskagent.TaskAgentRuntimeBridge.orchestrator?.updateSessionWorkspace(rec.id, path)
                }
                onFeedback("Project: ${com.venomai.free.taskagent.AgyReferencePreferences.extractProjectName(path)}")
            },
            onClearProject = {
                activeSessionRecRoot?.let { rec ->
                    com.venomai.free.taskagent.TaskAgentRuntimeBridge.orchestrator?.updateSessionWorkspace(rec.id, "")
                }
                onFeedback("Project cleared.")
            },
            onBrowseFolder = {
                ui.workspaceRefreshTick++
                ui.showBigWorkspaceModal = true
            },
            onDismiss = { ui.showProjectPickerSheet = false }
        )
    }
    if (ui.showShieldPermissionPopup) {
        val ctx = LocalContext.current
        LaunchedEffect(ctx) { com.venomai.free.taskagent.AgyPermissionStore.init(ctx) }
        val curMode by com.venomai.free.taskagent.AgyPermissionStore.modeFlow.collectAsStateWithLifecycle()
        val bridgeUrlNow = taskState.config.effectiveBaseUrl(com.venomai.free.taskagent.TaskAiProvider.ANTIGRAVITY_CLI)
        AgyShieldPermissionDialog(
            currentMode = curMode,
            onSelectMode = { permMode ->
                com.venomai.free.taskagent.AgyPermissionStore.setBridgeUrl(bridgeUrlNow)
                com.venomai.free.taskagent.AgyPermissionStore.setMode(ctx, permMode, syncToBridge = true)
                com.venomai.free.taskagent.TaskAgentRuntimeBridge.orchestrator?.updateConfig { cfg ->
                    cfg.copy(agyMode = permMode.agyCliMode)
                }
                onFeedback("Permission: ${permMode.label}")
            },
            onOpenAllPermissions = {
                com.venomai.free.taskagent.AgyStudioNavBridge.requestPage("SAFETY")
                onOpenTaskSettings()
            },
            onDismiss = { ui.showShieldPermissionPopup = false }
        )
    }
    if (ui.showTurnActivitySheet) {
        val liveEventsMap by com.venomai.free.taskagent.liveactivity.AgyLiveActivityRuntime.eventsBySession.collectAsStateWithLifecycle()
        val sessionEvents = liveEventsMap[taskState.activeSessionId].orEmpty()
        if (sessionEvents.isNotEmpty()) {
            com.venomai.free.taskagent.liveactivity.AgyLiveActivityTimelineSheet(
                events = sessionEvents,
                isRunning = taskState.isRunning,
                onRetry = {
                    val lastUser = taskState.messages.lastOrNull { it.role == TaskMessageRole.USER }?.text.orEmpty()
                    if (lastUser.isNotBlank()) onSubmitTask(lastUser, emptyList())
                },
                onDismiss = { ui.showTurnActivitySheet = false },
                onFeedback = onFeedback
            )
        } else {
            AgyTurnActivitySheet(
                steps = taskState.liveWorkSteps,
                isRunning = taskState.isRunning,
                onDismiss = { ui.showTurnActivitySheet = false },
                onFeedback = onFeedback
            )
        }
    }
    ui.activeHtmlArtifact?.let { htmlArt ->
        AgyHtmlArtifactViewerDialog(
            artifact = htmlArt,
            onDismiss = { ui.activeHtmlArtifact = null },
            onFeedback = onFeedback
        )
    }
    if (ui.showReviewChangesDialog) {
        AgyReviewChangesDialog(
            diffs = ui.changedFilesDiffs,
            onViewFile = { relPath ->
                val baseRoot = activeSessionRecRoot?.workspaceDir?.takeIf { it.isNotBlank() }
                    ?: ui.workspaceSummary.rootPath.ifBlank { "/storage/emulated/0" }
                ui.showReviewChangesDialog = false
                ui.codePreviewPath = File(baseRoot, relPath).absolutePath
            },
            onDismiss = { ui.showReviewChangesDialog = false }
        )
    }
    ui.editTargetMessage?.let { target ->
        com.venomai.free.ui.components.VenomCodeEditMessageDialog(
            draftText = ui.editMessageDraft,
            isUserMessage = target.role == TaskMessageRole.USER,
            onDraftChange = { ui.editMessageDraft = it },
            onDismiss = { ui.editTargetMessage = null },
            onSave = {
                com.venomai.free.taskagent.TaskAgentRuntimeBridge.orchestrator?.editMessage(target.id, ui.editMessageDraft)
                onFeedback("Message updated.")
                ui.editTargetMessage = null
            },
            onSaveAndResend = {
                val updated = ui.editMessageDraft.trim()
                if (updated.isNotBlank()) {
                    com.venomai.free.taskagent.TaskAgentRuntimeBridge.orchestrator?.editMessage(target.id, updated)
                    ui.editTargetMessage = null
                    onSubmitTask(updated, emptyList())
                }
            }
        )
    }
    ui.deleteTargetMessage?.let { target ->
        com.venomai.free.ui.components.VenomCodeDeleteMessageDialog(
            previewText = target.text,
            onDismiss = { ui.deleteTargetMessage = null },
            onConfirmDelete = {
                com.venomai.free.taskagent.TaskAgentRuntimeBridge.orchestrator?.deleteMessage(target.id)
                onFeedback("Message deleted.")
                ui.deleteTargetMessage = null
            }
        )
    }
    if (ui.showAgentMonitor) {
        AgyAgentMonitorDialog(
            taskState = taskState,
            onSwitchSession = { id -> com.venomai.free.taskagent.TaskAgentRuntimeBridge.orchestrator?.switchSession(id) },
            onStopSession = { id -> com.venomai.free.taskagent.TaskAgentRuntimeBridge.orchestrator?.stopSession(id) },
            onNewAgentSession = { com.venomai.free.taskagent.TaskAgentRuntimeBridge.orchestrator?.createNewSession() },
            onDismiss = { ui.showAgentMonitor = false }
        )
    }
    val multiCtrl = com.venomai.free.taskagent.TaskAgentRuntimeBridge.orchestrator?.multiSessionController
    val maxLimitVisible = multiCtrl?.maxLimitDialogVisibleFlow?.collectAsStateWithLifecycle()?.value ?: false
    if (maxLimitVisible) {
        AlertDialog(
            onDismissRequest = { multiCtrl?.dismissMaxTasksLimitDialog() },
            containerColor = ClayColors.SurfaceWhite,
            title = {
                Text(
                    text = "3 tasks are already running",
                    color = VenomColors.TextPrimary,
                    fontWeight = FontWeight.SemiBold
                )
            },
            text = {
                Text(
                    text = "To protect RAM and battery, up to 3 Antigravity CLI processes can run at once. Stop one or wait for a task to finish.",
                    color = VenomColors.TextSecondary,
                    style = MaterialTheme.typography.bodySmall
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    multiCtrl?.dismissMaxTasksLimitDialog()
                    ui.showRunningSwitcherFromLimit = true
                }) {
                    Text("View Running Tasks", color = VenomColors.CyanAccent, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { multiCtrl?.dismissMaxTasksLimitDialog() }) {
                    Text("OK", color = VenomColors.TextSecondary)
                }
            }
        )
    }
    if (ui.showRunningSwitcherFromLimit) {
        AgyQuickSessionSwitcherSheet(
            taskState = taskState,
            onNewSession = { com.venomai.free.taskagent.TaskAgentRuntimeBridge.orchestrator?.createNewSession() },
            onSelectSession = { sid -> com.venomai.free.taskagent.TaskAgentRuntimeBridge.orchestrator?.switchSession(sid) },
            onStopSession = { sid -> com.venomai.free.taskagent.TaskAgentRuntimeBridge.orchestrator?.stopSession(sid) },
            onDismiss = { ui.showRunningSwitcherFromLimit = false }
        )
    }
    TasksTabArtifactDialogs(
        ui = ui,
        taskState = taskState,
        activeModelRoot = activeModelRoot,
        activeSessionRecRoot = activeSessionRecRoot,
        onSubmitTask = onSubmitTask,
        onModifyFileWithAi = onModifyFileWithAi,
        onRegenerateMedia = onRegenerateMedia,
        onOpenTaskSettings = onOpenTaskSettings,
        onFeedback = onFeedback
    )
}

@Composable
private fun TasksTabCodePreviewDialog(ui: TasksTabUiHolder, onFeedback: (String) -> Unit) {
    val clipboard = LocalClipboardManager.current
    ui.codePreviewPath?.let { targetPath ->
        LaunchedEffect(targetPath) {
            ui.codePreviewLoading = true
            ui.codePreviewTab = "CODE"
            com.venomai.free.taskagent.TaskAgentRuntimeBridge.orchestrator?.readFileAndDiff(targetPath) { res ->
                ui.codePreviewResult = res.getOrNull()
                ui.codePreviewLoading = false
            }
        }
        AlertDialog(
            onDismissRequest = { ui.codePreviewPath = null; ui.codePreviewResult = null },
            containerColor = ClayColors.SurfaceWhite,
            titleContentColor = VenomColors.TextPrimary,
            textContentColor = VenomColors.TextSecondary,
            title = {
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = File(targetPath).name,
                        style = MaterialTheme.typography.titleMedium,
                        color = VenomColors.TextPrimary,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = ui.codePreviewResult?.let { "${it.lineCount} lines • ${TerminalFormatters.formatBytes(it.sizeBytes)}" } ?: targetPath,
                        style = MaterialTheme.typography.labelSmall,
                        color = VenomColors.TextSecondary
                    )
                }
            },
            text = {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(10.dp))
                                .background(if (ui.codePreviewTab == "CODE") VenomColors.VioletAccent else VenomColors.GlassFillStrong)
                                .clickable { ui.codePreviewTab = "CODE" }
                                .padding(horizontal = 12.dp, vertical = 6.dp)
                        ) {
                            Text("Code", style = MaterialTheme.typography.labelSmall, color = if (ui.codePreviewTab == "CODE") VenomColors.onAccent(VenomColors.VioletAccent) else VenomColors.TextPrimary, fontWeight = FontWeight.Bold)
                        }
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(10.dp))
                                .background(if (ui.codePreviewTab == "DIFF") VenomColors.VioletAccent else VenomColors.GlassFillStrong)
                                .clickable { ui.codePreviewTab = "DIFF" }
                                .padding(horizontal = 12.dp, vertical = 6.dp)
                        ) {
                            Text("Git Diff", style = MaterialTheme.typography.labelSmall, color = if (ui.codePreviewTab == "DIFF") VenomColors.onAccent(VenomColors.VioletAccent) else VenomColors.TextPrimary, fontWeight = FontWeight.Bold)
                        }
                    }
                    LaunchedEffect(ui.codePreviewResult, ui.codePreviewTab) {
                        val preview = ui.codePreviewResult
                        ui.codePreviewTruncated = if (preview == null) {
                            null
                        } else {
                            val rawText = if (ui.codePreviewTab == "DIFF") {
                                preview.diff.ifBlank { "No uncommitted git diff for this file." }
                            } else {
                                preview.content.ifBlank { "(Empty file)" }
                            }
                            withContext(Dispatchers.IO) {
                                AgyDiffPreviewUtils.truncateForPreview(rawText)
                            }
                        }
                    }
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 160.dp, max = 360.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(ClayColors.SurfaceSoft)
                            .border(1.dp, VenomColors.GlassBorderSubtle, RoundedCornerShape(12.dp))
                            .padding(10.dp)
                    ) {
                        val parsed = ui.codePreviewTruncated
                        when {
                            ui.codePreviewLoading -> {
                                Text("Loading file...", style = MaterialTheme.typography.bodySmall, color = VenomColors.TextSecondary, fontFamily = FontFamily.Monospace)
                            }
                            ui.codePreviewResult == null || parsed == null -> {
                                Text("Could not read file.", style = MaterialTheme.typography.bodySmall, color = VenomColors.TextSecondary, fontFamily = FontFamily.Monospace)
                            }
                            else -> {
                                LazyColumn(modifier = Modifier.fillMaxWidth()) {
                                    items(parsed.entries, key = { it.id }) { line ->
                                        Text(
                                            text = line.text,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = if (ui.codePreviewTab == "DIFF") VenomColors.EmeraldAccent else VenomColors.TextPrimary,
                                            fontFamily = FontFamily.Monospace
                                        )
                                    }
                                    if (parsed.truncated) {
                                        item(key = "truncation_notice") {
                                            Text(
                                                text = parsed.notice,
                                                style = MaterialTheme.typography.labelSmall,
                                                color = VenomColors.AmberAccent,
                                                fontWeight = FontWeight.SemiBold,
                                                modifier = Modifier.padding(top = 8.dp)
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TextButton(onClick = {
                        val txt = if (ui.codePreviewTab == "DIFF") ui.codePreviewResult?.diff.orEmpty() else ui.codePreviewResult?.content.orEmpty()
                        if (txt.isNotBlank()) {
                            clipboard.setText(androidx.compose.ui.text.AnnotatedString(txt))
                            onFeedback("Copied to clipboard.")
                        }
                    }) {
                        Text("Copy", color = VenomColors.CyanAccent)
                    }
                    TextButton(onClick = { ui.codePreviewPath = null; ui.codePreviewResult = null }) {
                        Text("Close", color = VenomColors.TextSecondary)
                    }
                }
            }
        )
    }


}

@Composable
private fun TasksTabTerminalDialog(
    ui: TasksTabUiHolder,
    taskState: TaskAgentUiState,
    onSubmitTask: (String, List<ChatAttachment>) -> Unit
) {
    if (ui.showTerminalDrawer) {
        val bridgeLogsState by com.venomai.free.terminal.VenomBridgeService.state.collectAsStateWithLifecycle()
        val agyLogEntries by remember(taskState.liveWorkSteps, bridgeLogsState.engineLogs) {
            derivedStateOf {
                val list = ArrayList<LogLineEntry>(32)
                taskState.liveWorkSteps.takeLast(20).forEachIndexed { idx, s ->
                    list.add(LogLineEntry(-100L - idx, "• ${s.title}" + if (s.detail.isNotBlank()) ": ${s.detail}" else ""))
                }
                bridgeLogsState.engineLogs.takeLast(20).forEachIndexed { idx, log ->
                    list.add(LogLineEntry(-200L - idx, log))
                }
                list
            }
        }
        AgyMultiTabConsoleDialog(
            agyLogEntries = agyLogEntries,
            shellEntries = ui.terminalLogLines,
            isRunning = ui.isRunningTerminalCmd,
            lastExitCode = ui.lastShellExitCode,
            onRunCommand = { cmd ->
                ui.isRunningTerminalCmd = true
                com.venomai.free.taskagent.TaskAgentRuntimeBridge.orchestrator?.runAgyCliCommand(cmd) { out ->
                    val failed = out.contains("Command error:", ignoreCase = true) || out.contains("not found", ignoreCase = true)
                    ui.lastShellExitCode = if (failed) 1 else 0
                    ui.appendTerminalOutput("$ $cmd\n$out")
                    ui.isRunningTerminalCmd = false
                }
            },
            onFixErrorWithAgy = { errSnippet ->
                onSubmitTask("Fix this exact terminal/build error in the workspace and verify:\n\n$errSnippet", emptyList())
            },
            onDismiss = { ui.showTerminalDrawer = false },
            onFeedback = { }
        )
    }


}

@Composable
private fun TasksTabRenameAndFolderDialogs(ui: TasksTabUiHolder, onFeedback: (String) -> Unit) {
    ui.renameTargetSession?.let { target ->
        AlertDialog(
            onDismissRequest = { ui.renameTargetSession = null },
            containerColor = ClayColors.SurfaceWhite,
            titleContentColor = VenomColors.TextPrimary,
            textContentColor = VenomColors.TextSecondary,
            title = { Text("Rename Session", fontWeight = FontWeight.Bold) },
            text = {
                OutlinedTextField(
                    value = ui.renameDraftText,
                    onValueChange = { ui.renameDraftText = it },
                    singleLine = true,
                    placeholder = { Text("Session title", color = VenomColors.TextMuted) },
                    modifier = Modifier.fillMaxWidth(),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedTextColor = VenomColors.TextPrimary,
                        unfocusedTextColor = VenomColors.TextPrimary,
                        focusedContainerColor = ClayColors.SurfaceSoft,
                        unfocusedContainerColor = ClayColors.SurfaceSoft,
                        focusedBorderColor = VenomColors.CyanAccent,
                        unfocusedBorderColor = VenomColors.GlassBorderSubtle
                    )
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    val clean = ui.renameDraftText.trim()
                    if (clean.isNotBlank()) {
                        com.venomai.free.taskagent.TaskAgentRuntimeBridge.orchestrator?.renameSession(target.id, clean)
                        onFeedback("Renamed session to $clean")
                    }
                    ui.renameTargetSession = null
                }) { Text("Save", color = VenomColors.CyanAccent) }
            },
            dismissButton = {
                TextButton(onClick = { ui.renameTargetSession = null }) { Text("Cancel", color = VenomColors.TextSecondary) }
            }
        )
    }

    ui.folderTargetSession?.let { target ->
        AlertDialog(
            onDismissRequest = { ui.folderTargetSession = null },
            containerColor = ClayColors.SurfaceWhite,
            titleContentColor = VenomColors.TextPrimary,
            textContentColor = VenomColors.TextSecondary,
            title = { Text("Session Working Folder", fontWeight = FontWeight.Bold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "Leave blank to use global default workspace.",
                        style = MaterialTheme.typography.labelSmall,
                        color = VenomColors.TextSecondary
                    )
                    OutlinedTextField(
                        value = ui.folderDraftText,
                        onValueChange = { ui.folderDraftText = it },
                        singleLine = true,
                        placeholder = { Text("/storage/emulated/0/Venom Ai/venom-ai", color = VenomColors.TextMuted) },
                        modifier = Modifier.fillMaxWidth(),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedTextColor = VenomColors.TextPrimary,
                            unfocusedTextColor = VenomColors.TextPrimary,
                            focusedContainerColor = ClayColors.SurfaceSoft,
                            unfocusedContainerColor = ClayColors.SurfaceSoft,
                            focusedBorderColor = VenomColors.CyanAccent,
                            unfocusedBorderColor = VenomColors.GlassBorderSubtle
                        )
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        listOf(
                            "Default" to "",
                            "Venom Ai" to "/storage/emulated/0/Venom Ai/venom-ai",
                            "Downloads" to "/storage/emulated/0/Download"
                        ).forEach { (label, pathVal) ->
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(VenomColors.GlassFillStrong)
                                    .clickable { ui.folderDraftText = pathVal }
                                    .padding(horizontal = 9.dp, vertical = 5.dp)
                            ) {
                                Text(label, style = MaterialTheme.typography.labelSmall, color = VenomColors.CyanAccent, softWrap = false)
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    com.venomai.free.taskagent.TaskAgentRuntimeBridge.orchestrator?.updateSessionWorkspace(target.id, ui.folderDraftText)
                    onFeedback(if (ui.folderDraftText.isBlank()) "Session reset to global workspace." else "Session folder updated.")
                    ui.folderTargetSession = null
                }) { Text("Apply", color = VenomColors.CyanAccent) }
            },
            dismissButton = {
                TextButton(onClick = { ui.folderTargetSession = null }) { Text("Cancel", color = VenomColors.TextSecondary) }
            }
        )
    }


}

@Composable
private fun TasksTabModelDialog(
    ui: TasksTabUiHolder,
    taskState: TaskAgentUiState,
    onFeedback: (String) -> Unit
) {
    ui.modelTargetSession?.let { target ->
        val liveModels = com.venomai.free.taskagent.AgySelectionAndDedupeHelpers.resolveRealAvailableModels(
            discoveredModels = taskState.agyBridgeStatus.models,
            activeModel = target.modelId
        )
        var pickedModel by remember(target.id) { mutableStateOf(target.modelId) }
        var pickedEffort by remember(target.id) { mutableStateOf(target.effort) }
        AlertDialog(
            onDismissRequest = { ui.modelTargetSession = null },
            containerColor = ClayColors.SurfaceWhite,
            titleContentColor = VenomColors.TextPrimary,
            textContentColor = VenomColors.TextSecondary,
            title = { Text("Session Model & Thinking", fontWeight = FontWeight.Bold) },
            text = {
                Column(
                    modifier = Modifier.fillMaxWidth().heightIn(max = 320.dp).verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text("Model Override", style = MaterialTheme.typography.labelSmall, color = VenomColors.TextSecondary)
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .background(if (pickedModel.isBlank()) VenomColors.VioletAccent else ClayColors.SurfaceSoft)
                                .border(1.dp, VenomColors.GlassBorderSubtle, RoundedCornerShape(10.dp))
                                .clickable { pickedModel = "" }
                                .padding(horizontal = 10.dp, vertical = 8.dp)
                        ) {
                            Text(
                                "Use Global Default Model",
                                style = MaterialTheme.typography.labelMedium,
                                color = if (pickedModel.isBlank()) VenomColors.onAccent(VenomColors.VioletAccent) else VenomColors.TextPrimary
                            )
                        }
                        liveModels.forEach { m ->
                            val selected = pickedModel.equals(m, ignoreCase = true)
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(if (selected) VenomColors.VioletAccent else ClayColors.SurfaceSoft)
                                    .border(1.dp, if (selected) VenomColors.CyanAccent else VenomColors.GlassBorderSubtle, RoundedCornerShape(10.dp))
                                    .clickable { pickedModel = m }
                                    .padding(horizontal = 10.dp, vertical = 8.dp)
                            ) {
                                Text(
                                    m,
                                    style = MaterialTheme.typography.labelMedium,
                                    color = if (selected) VenomColors.onAccent(VenomColors.VioletAccent) else VenomColors.TextPrimary
                                )
                            }
                        }
                    Text("Thinking Level", style = MaterialTheme.typography.labelSmall, color = VenomColors.TextSecondary)
                    Row(
                        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        listOf("" to "Default", "none" to "None", "low" to "Low", "medium" to "Medium", "high" to "High", "xhigh" to "xhigh").forEach { (valStr, lbl) ->
                            val selected = pickedEffort.equals(valStr, ignoreCase = true)
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(if (selected) VenomColors.CyanAccent else VenomColors.GlassBorderSubtle)
                                    .clickable { pickedEffort = valStr }
                                    .padding(horizontal = 8.dp, vertical = 4.dp)
                            ) {
                                Text(lbl, style = MaterialTheme.typography.labelSmall, color = if (selected) VenomColors.onAccent(VenomColors.CyanAccent) else VenomColors.TextPrimary, softWrap = false)
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    com.venomai.free.taskagent.TaskAgentRuntimeBridge.orchestrator?.updateSessionModel(target.id, pickedModel, pickedEffort)
                    onFeedback("Session model updated.")
                    ui.modelTargetSession = null
                }) { Text("Save", color = VenomColors.CyanAccent) }
            },
            dismissButton = {
                TextButton(onClick = { ui.modelTargetSession = null }) { Text("Cancel", color = VenomColors.TextSecondary) }
            }
        )
    }

    // V2: Left Slide-In Glass History Drawer is rendered as an overlay Box wrapping TasksTabBody content below.

}

@Composable
private fun TasksTabDeleteAndSessionsDialogs(
    ui: TasksTabUiHolder,
    taskState: TaskAgentUiState,
    onFeedback: (String) -> Unit
) {
    ui.pendingDeleteSession?.let { delTarget ->
        AlertDialog(
            onDismissRequest = { ui.pendingDeleteSession = null },
            containerColor = ClayColors.SurfaceWhite,
            title = { Text("Delete session?", color = TasksUiTokens.TextPrimary, fontWeight = FontWeight.SemiBold) },
            text = {
                Text(
                    text = "\"${delTarget.title.ifBlank { "Untitled session" }}\" permanently hat jaayega.",
                    color = TasksUiTokens.TextSecondary,
                    style = MaterialTheme.typography.bodySmall
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        com.venomai.free.taskagent.TaskAgentRuntimeBridge.orchestrator?.deleteSession(delTarget.id)
                        ui.pendingDeleteSession = null
                    }
                ) { Text("Delete", color = TasksUiTokens.ErrorRed, fontWeight = FontWeight.SemiBold) }
            },
            dismissButton = {
                TextButton(onClick = { ui.pendingDeleteSession = null }) {
                    Text("Cancel", color = TasksUiTokens.TextSecondary)
                }
            }
        )
    }

    if (ui.showSessionsModal) {
        LaunchedEffect(Unit) {
            com.venomai.free.taskagent.TaskAgentRuntimeBridge.orchestrator?.refreshAgyExtensions()
        }
        AlertDialog(
            onDismissRequest = { ui.showSessionsModal = false },
            containerColor = ClayColors.SurfaceWhite,
            titleContentColor = VenomColors.TextPrimary,
            textContentColor = VenomColors.TextSecondary,
            title = {
                Text(
                    text = "Agy Coding Sessions",
                    style = MaterialTheme.typography.titleMedium,
                    color = VenomColors.TextPrimary,
                    fontWeight = FontWeight.Bold
                )
            },
            text = {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(10.dp))
                                .background(VenomColors.CyanAccent)
                                .clickable {
                                    com.venomai.free.taskagent.TaskAgentRuntimeBridge.orchestrator?.startFreshAgySession { onFeedback(it) }
                                    ui.showSessionsModal = false
                                }
                                .padding(vertical = 9.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text("New Session", style = MaterialTheme.typography.labelMedium, color = VenomColors.onAccent(VenomColors.CyanAccent), fontWeight = FontWeight.SemiBold)
                        }
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(10.dp))
                                .background(VenomColors.GlassFillStrong)
                                .clickable {
                                    com.venomai.free.taskagent.TaskAgentRuntimeBridge.orchestrator?.cleanAgyConversations { onFeedback(it) }
                                }
                                .padding(vertical = 9.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text("Clean All", style = MaterialTheme.typography.labelMedium, color = VenomColors.CrimsonAccent, fontWeight = FontWeight.SemiBold)
                        }
                    }
                    val convs = taskState.agyBridgeStatus.conversations
                    if (convs.isEmpty()) {
                        Text(
                            text = "No saved Agy CLI sessions yet. Start coding in Tasks to create one.",
                            style = MaterialTheme.typography.bodySmall,
                            color = VenomColors.TextSecondary
                        )
                    } else {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(max = 260.dp)
                                .verticalScroll(rememberScrollState()),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            convs.forEach { sessionLine ->
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(VenomColors.GlassFillStrong)
                                        .border(1.dp, VenomColors.GlassBorderSubtle, RoundedCornerShape(10.dp))
                                        .clickable {
                                            com.venomai.free.taskagent.TaskAgentRuntimeBridge.orchestrator?.updateConfig {
                                                it.copy(agyContinueSession = true)
                                            }
                                            onFeedback("Session context enabled: $sessionLine")
                                            ui.showSessionsModal = false
                                        }
                                        .padding(horizontal = 10.dp, vertical = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = sessionLine,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = VenomColors.TextPrimary,
                                        fontFamily = FontFamily.Monospace
                                    )
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { ui.showSessionsModal = false }) {
                    Text("Close", color = VenomColors.CyanAccent)
                }
            }
        )
    }


}

@Composable
private fun TasksTabBigWorkspaceDialog(ui: TasksTabUiHolder, onFeedback: (String) -> Unit) {
    if (ui.showBigWorkspaceModal) {
        AgyWorkspaceManagerDialog(
            rootDir = File(ui.workspaceSummary.rootPath.ifBlank { "/storage/emulated/0" }),
            onDismiss = { ui.showBigWorkspaceModal = false },
            onChanged = { ui.workspaceRefreshTick++ },
            onFeedback = onFeedback
        )
    }


}

@Composable
private fun TasksTabArtifactDialogs(
    ui: TasksTabUiHolder,
    taskState: TaskAgentUiState,
    activeModelRoot: String,
    activeSessionRecRoot: com.venomai.free.taskagent.AgySessionRecord?,
    onSubmitTask: (String, List<ChatAttachment>) -> Unit,
    onModifyFileWithAi: (TaskMediaArtifact, String) -> Unit,
    onRegenerateMedia: (TaskMediaArtifact, String) -> Unit,
    onOpenTaskSettings: () -> Unit = {},
    onFeedback: (String) -> Unit
) {
    val scope = rememberCoroutineScope()
    // Full-screen Media/File Preview, Download, Info & AI Modify Modal
    val activeArt = ui.previewArtifact
    if (activeArt != null) {
        TaskArtifactPreviewDialog(
            artifact = activeArt,
            onDismiss = { ui.previewArtifact = null },
            onFeedback = onFeedback,
            onRegeneratePrompt = onRegenerateMedia,
            onModifyFileWithAi = onModifyFileWithAi,
            engineLabel = if (taskState.config.primaryProvider == com.venomai.free.taskagent.TaskAiProvider.ANTIGRAVITY_CLI) "Antigravity CLI" else taskState.config.primaryProvider.displayName,
            modelLabel = activeModelRoot,
            effortLabel = activeSessionRecRoot?.effort?.takeIf { it.isNotBlank() },
            modeLabel = taskState.inputMode.name.takeIf { it.isNotBlank() },
            onSendImageStudioTask = { instruction, paths ->
                scope.launch {
                    val atts = withContext(Dispatchers.IO) {
                        paths.mapNotNull { pathStr ->
                            val f = File(pathStr)
                            if (f.exists() && f.isFile) {
                                val bytes = f.readBytes()
                                ChatAttachment(
                                    displayName = f.name,
                                    mimeType = if (f.extension.equals("png", true)) "image/png" else "image/jpeg",
                                    base64Data = android.util.Base64.encodeToString(bytes, android.util.Base64.NO_WRAP),
                                    isImage = true,
                                    sizeBytes = f.length(),
                                    localFilePath = f.absolutePath
                                )
                            } else null
                        }
                    }
                    onSubmitTask(instruction, atts)
                }
            }
        )
    }

    val activeInfoArt = ui.infoArtifact
    if (activeInfoArt != null) {
        TaskArtifactInfoDialog(
            artifact = activeInfoArt,
            engineLabel = if (taskState.config.primaryProvider == com.venomai.free.taskagent.TaskAiProvider.ANTIGRAVITY_CLI) "Antigravity CLI" else taskState.config.primaryProvider.displayName,
            modelLabel = activeModelRoot,
            effortLabel = activeSessionRecRoot?.effort?.takeIf { it.isNotBlank() },
            modeLabel = taskState.inputMode.name.takeIf { it.isNotBlank() },
            onDismiss = { ui.infoArtifact = null }
        )
    }

}

@Composable
private fun TasksTabWorkspaceContent(
    ui: TasksTabUiHolder,
    taskState: TaskAgentUiState,
    engineLogs: List<String>,
    isAgyProvider: Boolean,
    listState: androidx.compose.foundation.lazy.LazyListState,
    onSubmitTask: (String, List<ChatAttachment>) -> Unit,
    onSelectInputMode: (TaskInputMode) -> Unit,
    onConfirmPending: () -> Unit,
    onCancelPending: () -> Unit,
    onRunMacro: (TaskMacro) -> Unit,
    onPickGallery: () -> Unit,
    onPickImageDoc: () -> Unit,
    onPickPdf: () -> Unit,
    onPickCode: () -> Unit,
    onPickFile: () -> Unit,
    onRequestCamera: () -> Unit,
    onOpenTaskSettings: () -> Unit,
    onFeedback: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val clipboard = LocalClipboardManager.current
    Column(modifier = modifier.fillMaxWidth()) {
        // Minimal connecting dot-wave ONLY (ZERO visible "Connecting..." / debug / auth banners in normal chat!)
        if (taskState.isSilentReconnecting) {
            AgySilentReconnectPill()
        }
        // Subtle clickable background task completion banner (only when another session finished/errored)
        val multiCtrlBanner = com.venomai.free.taskagent.TaskAgentRuntimeBridge.orchestrator?.multiSessionController
        val bgAlert = multiCtrlBanner?.completionAlertFlow?.collectAsStateWithLifecycle()?.value
        if (bgAlert != null && bgAlert.sessionId != taskState.activeSessionId) {
            val alertAccent = if (bgAlert.isError) VenomColors.CrimsonAccent else VenomColors.EmeraldAccent
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 6.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(alertAccent.copy(alpha = 0.12f))
                    .border(1.dp, alertAccent.copy(alpha = 0.38f), RoundedCornerShape(14.dp))
                    .clickable {
                        multiCtrlBanner.dismissCompletionAlert()
                        com.venomai.free.taskagent.TaskAgentRuntimeBridge.orchestrator?.switchSession(bgAlert.sessionId)
                    }
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(7.dp)
                        .clip(CircleShape)
                        .background(alertAccent)
                )
                Text(
                    text = if (bgAlert.isError) "${bgAlert.sessionTitle} failed — Tap to view" else "${bgAlert.sessionTitle} finished — Tap to view",
                    style = MaterialTheme.typography.labelSmall,
                    color = VenomColors.TextPrimary,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                Icon(
                    painter = painterResource(id = R.drawable.ic_close),
                    contentDescription = "Dismiss",
                    tint = VenomColors.TextMuted,
                    modifier = Modifier
                        .size(14.dp)
                        .clickable { multiCtrlBanner.dismissCompletionAlert() }
                )
            }
        }

        TasksTabMessagesSection(
            ui = ui,
            taskState = taskState,
            listState = listState,
            onSubmitTask = onSubmitTask,
            onFeedback = onFeedback,
            modifier = Modifier.weight(1f)
        )
        TasksTabPendingConfirmCard(
            pendingAction = taskState.pendingConfirmation,
            onConfirmPending = onConfirmPending,
            onCancelPending = onCancelPending
        )
        TasksTabComposerSection(
            ui = ui,
            taskState = taskState,
            onSubmitTask = onSubmitTask,
            onSelectInputMode = onSelectInputMode,
            onRunMacro = onRunMacro,
            onPickGallery = onPickGallery,
            onPickImageDoc = onPickImageDoc,
            onPickPdf = onPickPdf,
            onPickCode = onPickCode,
            onPickFile = onPickFile,
            onRequestCamera = onRequestCamera,
            onOpenTaskSettings = onOpenTaskSettings,
            onFeedback = onFeedback
        )
    }
}

@Composable
private fun TasksTabMessagesSection(
    ui: TasksTabUiHolder,
    taskState: TaskAgentUiState,
    listState: androidx.compose.foundation.lazy.LazyListState,
    onSubmitTask: (String, List<ChatAttachment>) -> Unit,
    onFeedback: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    val scope = rememberCoroutineScope()
    val allSummariesMap by com.venomai.free.taskagent.liveactivity.AgyLiveActivityRuntime.summariesBySession.collectAsStateWithLifecycle()
    val pendingApprovalsList by com.venomai.free.taskagent.liveactivity.AgyLiveActivityRuntime.pendingApprovals.collectAsStateWithLifecycle()
    LaunchedEffect(taskState.activeSessionId) {
        com.venomai.free.taskagent.liveactivity.AgyLiveActivityRuntime.loadSessionFromDb(taskState.activeSessionId)
    }
    val sessionApprovals = remember(pendingApprovalsList, taskState.activeSessionId) {
        pendingApprovalsList.filter { it.sessionId == taskState.activeSessionId }
    }
    val latestTurnSummary = remember(allSummariesMap, taskState.activeSessionId) {
        allSummariesMap[taskState.activeSessionId].orEmpty().firstOrNull()
    }
    Column(modifier = modifier.fillMaxWidth()) {
        // Messages Area (Exact same Transcript-style bubble & chip UI)
        if (taskState.messages.isEmpty() && !taskState.isRunning) {
            TasksTabEmptyOrbHero(
                accountEmail = taskState.agyBridgeStatus.accountEmail,
                modifier = Modifier.weight(1f)
            )
        } else {
            val displayEntries = remember(taskState.messages) {
                groupTaskTimelineEntries(taskState.messages)
            }
            val lastIsTimeline = displayEntries.lastOrNull() is TaskDisplayEntry.TimelineGroup
            val lastAssistantMsgId = remember(taskState.messages) {
                taskState.messages.lastOrNull { it.role == TaskMessageRole.ASSISTANT }?.id
            }
            val latestTurnCoveredPaths = remember(latestTurnSummary, taskState.isRunning) {
                if (latestTurnSummary != null && !taskState.isRunning) {
                    com.venomai.free.taskagent.AgySelectionAndDedupeHelpers.buildCoveredPathSet(
                        latestTurnSummary.changedFiles
                    )
                } else emptySet()
            }

            val showScrollToLatest by remember {
                derivedStateOf {
                    val lastVisible = listState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0
                    val totalItems = listState.layoutInfo.totalItemsCount
                    totalItems > 3 && lastVisible < totalItems - 2
                }
            }
            Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
            LazyColumn(
                state = listState,
                modifier = Modifier.fillMaxSize(),
                verticalArrangement = Arrangement.spacedBy(14.dp),
                contentPadding = PaddingValues(top = 8.dp, bottom = 36.dp)
            ) {
                items(displayEntries, key = { it.key }) { entry ->
                    when (entry) {
                        is TaskDisplayEntry.SingleMessage -> {
                            val msg = entry.message
                            TaskMessageItem(
                                msg = msg,
                                availableModels = taskState.agyBridgeStatus.models,
                                activeModel = taskState.config.primaryModel,
                                webSearchEnabled = taskState.config.webSearchMode != com.venomai.free.taskagent.AgyWebSearchMode.OFF,
                                summaryCoveredPaths = if (msg.id == lastAssistantMsgId) latestTurnCoveredPaths else emptySet(),
                                onSelectModel = { newModel ->
                                    val orch = com.venomai.free.taskagent.TaskAgentRuntimeBridge.orchestrator
                                    val embeddedEff = com.venomai.free.taskagent.AgySelectionAndDedupeHelpers.extractEmbeddedEffort(newModel)
                                    val nextEffort = embeddedEff ?: taskState.config.agyEffort
                                    orch?.updateConfig { cfg ->
                                        cfg.copy(agyEffort = nextEffort)
                                            .withSavedModelFor(cfg.primaryProvider, newModel, clearValidationFlag = true)
                                    }
                                    if (taskState.activeSessionId.isNotBlank()) {
                                        orch?.updateSessionModel(taskState.activeSessionId, newModel, nextEffort)
                                    }
                                    onFeedback("Switched model to ${shortAgyModelName(newModel)}")
                                },
                                onCopy = {
                                    clipboard.setText(AnnotatedString(msg.text))
                                    onFeedback("Copied to clipboard.")
                                },
                                onEdit = {
                                    ui.editTargetMessage = msg
                                    ui.editMessageDraft = msg.text
                                },
                                onDelete = {
                                    ui.deleteTargetMessage = msg
                                },
                                onRetryOrRegenerate = {
                                    val prompt = if (msg.role == TaskMessageRole.USER) msg.text
                                    else taskState.messages.lastOrNull { it.role == TaskMessageRole.USER }?.text.orEmpty()
                                    if (prompt.isNotBlank()) onSubmitTask(prompt, emptyList())
                                },
                                onFork = {
                                    com.venomai.free.taskagent.TaskAgentRuntimeBridge.orchestrator?.forkSessionFromMessage(msg.id)
                                    onFeedback("Forked new chat from message.")
                                },
                                onSaveToMemory = {
                                    com.venomai.free.taskagent.TaskAgentRuntimeBridge.orchestrator?.addCodingMemoryNote("task", "note", msg.text.take(400))
                                    onFeedback("Saved to coding memory.")
                                },
                                onRunCode = { code ->
                                    ui.showTerminalDrawer = true
                                    ui.appendTerminalOutput("$ $code")
                                    com.venomai.free.taskagent.TaskAgentRuntimeBridge.orchestrator?.runAgyCliCommand(code) { out ->
                                        ui.appendTerminalOutput(out)
                                    }
                                },
                                onApplyDiff = { diff ->
                                    onSubmitTask("Apply this exact diff safely to the workspace:\n```diff\n$diff\n```", emptyList())
                                },
                                onOpenTurnActivity = { ui.showTurnActivitySheet = true },
                                onViewAllFiles = { ui.workspaceRefreshTick++; ui.showBigWorkspaceModal = true },
                                onPreviewArtifact = { art ->
                                    if (com.venomai.free.taskagent.isHtmlArtifact(art)) {
                                        ui.activeHtmlArtifact = art
                                    } else if (art.mediaType == TaskMediaType.FILE && art.localPath.isNotBlank() && !art.localPath.endsWith(".pdf", ignoreCase = true) && !art.localPath.endsWith(".zip", ignoreCase = true)) {
                                        ui.codePreviewPath = art.localPath
                                    } else {
                                        ui.previewArtifact = art
                                    }
                                },
                                onSaveArtifact = { art ->
                                    scope.launch {
                                        val res = TaskMediaExporter.saveToPublicStorage(context, art)
                                        if (res.isSuccess) {
                                            if (art.mediaType == TaskMediaType.IMAGE && !art.isUserUploaded) ui.saveToastArtifact = art
                                            onFeedback(res.getOrNull().orEmpty())
                                        } else {
                                            onFeedback("Save failed: ${res.exceptionOrNull()?.message}")
                                        }
                                    }
                                },
                                onShareArtifact = { art ->
                                    TaskMediaExporter.shareArtifact(context, art)
                                        .onFailure { onFeedback("Share failed: ${it.message}") }
                                },
                                onInfoArtifact = { art -> ui.infoArtifact = art },
                                onStartFreshSession = {
                                    com.venomai.free.taskagent.TaskAgentRuntimeBridge.orchestrator?.startFreshAgySession { msgOut ->
                                        onFeedback(msgOut)
                                    }
                                },
                                onFeedback = onFeedback
                            )
                        }
                        is TaskDisplayEntry.TimelineGroup -> {
                            val isActiveTail = taskState.isRunning && entry == displayEntries.lastOrNull()
                            val nextAssistantDuration = displayEntries
                                .drop(displayEntries.indexOf(entry) + 1)
                                .filterIsInstance<TaskDisplayEntry.SingleMessage>()
                                .firstOrNull { it.message.role == TaskMessageRole.ASSISTANT && it.message.workedDurationSec > 0 }
                                ?.message?.workedDurationSec ?: 0
                            val firstTs = entry.steps.firstOrNull()?.timestampMs ?: 0L
                            val lastTs = entry.steps.lastOrNull()?.timestampMs ?: firstTs
                            val computedSec = ((lastTs - firstTs) / 1000L).toInt().coerceAtLeast(1)
                            val realSec = if (nextAssistantDuration > 0) nextAssistantDuration else computedSec
                            AgyDynamicMorphPill(
                                isRunning = isActiveTail,
                                liveLabel = taskState.activeStepLabel ?: taskState.liveWorkSteps.lastOrNull()?.title,
                                workedDurationSec = realSec,
                                onClick = { ui.showTurnActivitySheet = true }
                            )
                        }
                    }
                }

                // Queued user bubbles appear immediately with subtle "Queued" badge
                if (ui.queuedMessages.isNotEmpty()) {
                    items(ui.queuedMessages.size, key = { "queued_$it" }) { idx ->
                        val (qText, _) = ui.queuedMessages[idx]
                        Column(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalAlignment = Alignment.End
                        ) {
                            Box(
                                modifier = Modifier
                                    .widthIn(max = 310.dp)
                                    .clip(RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp, bottomStart = 20.dp, bottomEnd = 6.dp))
                                    .background(ClayColors.SurfaceSoft)
                                    .border(1.dp, VenomColors.CyanAccent.copy(alpha = 0.35f), RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp, bottomStart = 20.dp, bottomEnd = 6.dp))
                                    .padding(horizontal = 14.dp, vertical = 10.dp)
                            ) {
                                Text(text = qText, style = MaterialTheme.typography.bodyMedium, color = VenomColors.TextPrimary)
                            }
                            Text(
                                text = "Queued",
                                style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                                color = VenomColors.CyanAccent,
                                fontWeight = FontWeight.SemiBold,
                                modifier = Modifier.padding(top = 3.dp, end = 4.dp)
                            )
                        }
                    }
                }

                if (sessionApprovals.isNotEmpty()) {
                    items(sessionApprovals, key = { "appr_${it.id}" }) { apprReq ->
                        com.venomai.free.taskagent.liveactivity.AgyCommandApprovalCard(
                            request = apprReq,
                            onAllowOnce = {
                                com.venomai.free.taskagent.liveactivity.AgyLiveActivityRuntime.decideApproval(apprReq.id, "allow_once")
                            },
                            onAlwaysAllowProject = {
                                com.venomai.free.taskagent.liveactivity.AgyLiveActivityRuntime.decideApproval(apprReq.id, "always_allow_project")
                            },
                            onDeny = {
                                com.venomai.free.taskagent.liveactivity.AgyLiveActivityRuntime.decideApproval(apprReq.id, "deny")
                            }
                        )
                    }
                }

                if (latestTurnSummary != null && !taskState.isRunning) {
                    item(key = "turn_summary_${latestTurnSummary.turnId}") {
                        com.venomai.free.taskagent.liveactivity.AgyChangedFilesSummaryCard(
                            summary = latestTurnSummary,
                            onViewDiff = { rec ->
                                ui.codePreviewPath = rec.absolutePath
                                ui.codePreviewTab = "DIFF"
                            },
                            onOpenFile = { rec ->
                                ui.codePreviewPath = rec.absolutePath
                                ui.codePreviewTab = "CODE"
                            },
                            onOpenPreview = { url ->
                                runCatching {
                                    val i = android.content.Intent(android.content.Intent.ACTION_VIEW, Uri.parse(url))
                                        .addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
                                    context.startActivity(i)
                                }.onFailure { onFeedback("Could not open preview URL.") }
                            },
                            onOpenTimeline = { ui.showTurnActivitySheet = true },
                            onFeedback = onFeedback
                        )
                    }
                }

                if (taskState.isRunning) {
                    val isImageRun = com.venomai.free.taskagent.AgyModelAndImageHelpers.isImageGenerationRunning(
                        inputMode = taskState.inputMode,
                        activeStepLabel = taskState.activeStepLabel,
                        liveWorkSteps = taskState.liveWorkSteps
                    )
                    if (isImageRun) {
                        item(key = "task_running_image_card") {
                            ImageGeneratingDotGrid(
                                stageText = taskState.liveWorkSteps.lastOrNull()?.title ?: taskState.activeStepLabel,
                                startedAtMs = taskState.runningSessionStartMs[taskState.activeSessionId],
                                aspectRatio = 1f
                            )
                        }
                    } else if (!lastIsTimeline) {
                        item(key = "task_running_step") {
                            AgyDynamicMorphPill(
                                isRunning = true,
                                liveLabel = taskState.activeStepLabel ?: taskState.liveWorkSteps.lastOrNull()?.title,
                                workedDurationSec = 1,
                                onClick = { ui.showTurnActivitySheet = true }
                            )
                        }
                    }
                }

                if (taskState.isRunning && taskState.streamingPreviewText.isNotBlank()) {
                    item(key = "task_streaming_preview") {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .claySurface(
                                    color = ClayColors.SurfaceWhite.copy(alpha = 0.92f),
                                    cornerRadius = 20.dp,
                                    depth = 6.dp
                                )
                                .border(
                                    1.dp,
                                    ClayColors.AccentBlue.copy(alpha = 0.28f),
                                    RoundedCornerShape(20.dp)
                                )
                                .padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(8.dp)
                                        .clip(CircleShape)
                                        .background(VenomColors.EmeraldAccent)
                                )
                                Text(
                                    text = "LIVE OUTPUT • ${shortAgyModelName(taskState.config.primaryModel)}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = ClayColors.AccentBlue,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                            com.venomai.free.ui.components.RichAgyMarkdownRenderer(
                                markdown = taskState.streamingPreviewText,
                                webSearchEnabled = taskState.config.webSearchMode != com.venomai.free.taskagent.AgyWebSearchMode.OFF,
                                onFeedback = onFeedback
                            )
                        }
                    }
                }
            }
                if (showScrollToLatest) {
                    Box(
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .padding(bottom = 10.dp)
                            .clip(CircleShape)
                            .background(VenomColors.MidnightSurface.copy(alpha = 0.94f))
                            .border(1.dp, VenomColors.GlassBorder, CircleShape)
                            .clickable {
                                scope.launch {
                                    val lastIdx = (listState.layoutInfo.totalItemsCount - 1).coerceAtLeast(0)
                                    listState.animateScrollToItem(lastIdx)
                                }
                            }
                            .padding(horizontal = 14.dp, vertical = 7.dp)
                    ) {
                        Text(
                            text = "Latest ↓",
                            style = MaterialTheme.typography.labelSmall,
                            color = TasksUiTokens.TextPrimary,
                            fontWeight = FontWeight.Medium
                        )
                    }
                }
            }
        }


    }
}

@Composable
private fun TasksTabEmptyOrbHero(
    accountEmail: String = "",
    modifier: Modifier = Modifier
) {
    // Ultra-clean Welcome Screen: single clean Venom logo (no variant clutter, ZERO triangles) + greeting + subtitle.
    val cachedProfile by com.venomai.free.taskagent.AgyReferencePreferences.profileFlow.collectAsStateWithLifecycle()
    val greeting = remember(accountEmail, cachedProfile.displayName, cachedProfile.email) {
        val realFirstName = cachedProfile.displayName.trim().split(Regex("\\s+")).firstOrNull { it.isNotBlank() }
        val hour = java.util.Calendar.getInstance().get(java.util.Calendar.HOUR_OF_DAY)
        if (!realFirstName.isNullOrBlank()) {
            com.venomai.free.taskagent.AgyReferencePreferences.resolveGreetingForHour(hour, realFirstName)
        } else {
            com.venomai.free.taskagent.AgyReferencePreferences.currentGreeting(accountEmail.ifBlank { cachedProfile.email })
        }
    }
    Column(
        modifier = modifier.fillMaxWidth().padding(horizontal = 28.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        com.venomai.free.ui.components.AgyVenomLogoMark(
            variant = com.venomai.free.taskagent.AgyLogoVariant.FULL_COLOR,
            darkSurface = VenomColors.isDarkMode,
            size = 64.dp
        )
        Spacer(modifier = Modifier.height(18.dp))
        Text(
            text = greeting,
            style = MaterialTheme.typography.headlineSmall.copy(fontSize = 24.sp),
            color = VenomColors.TextPrimary,
            fontWeight = FontWeight.SemiBold,
            textAlign = TextAlign.Center
        )
        Spacer(modifier = Modifier.height(6.dp))
        Text(
            text = "What should we work on?",
            style = MaterialTheme.typography.bodyMedium,
            color = VenomColors.TextMuted,
            textAlign = TextAlign.Center
        )
    }
}

@Composable
private fun TasksTabPendingConfirmCard(
    pendingAction: com.venomai.free.terminal.PendingDestructiveAction?,
    onConfirmPending: () -> Unit,
    onCancelPending: () -> Unit
) {
        // Destructive Action Confirmation Guard Card (Delete / Overwrite / rm)
        val pending = pendingAction
        if (pending != null) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 6.dp)
                    .claySurface(color = ClayColors.ChipErrorPink, cornerRadius = 22.dp, depth = 7.dp)
                    .padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = "Confirm ${pending.actionType}: ${pending.fileName}",
                    style = MaterialTheme.typography.labelLarge,
                    color = ClayColors.TextDark,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = pending.summaryPrompt,
                    style = MaterialTheme.typography.bodySmall,
                    color = ClayColors.TextDark
                )
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(14.dp))
                            .background(Color(0xFFBE123C))
                            .clickable(onClick = onConfirmPending)
                            .padding(vertical = 10.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text("Haan / Confirm", style = MaterialTheme.typography.labelMedium, color = Color.White, fontWeight = FontWeight.Bold)
                    }
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(14.dp))
                            .background(ClayColors.SurfaceWhite)
                            .clickable(onClick = onCancelPending)
                            .padding(vertical = 10.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text("Cancel", style = MaterialTheme.typography.labelMedium, color = ClayColors.TextDark, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }


}

@Composable
private fun TasksTabComposerSection(
    ui: TasksTabUiHolder,
    taskState: TaskAgentUiState,
    onSubmitTask: (String, List<ChatAttachment>) -> Unit,
    onSelectInputMode: (TaskInputMode) -> Unit,
    onRunMacro: (TaskMacro) -> Unit,
    onPickGallery: () -> Unit,
    onPickImageDoc: () -> Unit,
    onPickPdf: () -> Unit,
    onPickCode: () -> Unit,
    onPickFile: () -> Unit,
    onRequestCamera: () -> Unit,
    onOpenTaskSettings: () -> Unit,
    onFeedback: (String) -> Unit
) {
        Spacer(modifier = Modifier.height(8.dp))

        // Sleek Venom Code attachment bottom sheet (Camera / Gallery / Image / PDF / Code / Files + Macros)
        com.venomai.free.ui.components.VenomCodeAttachmentBottomSheet(
            visible = ui.showModeMenu,
            onDismiss = { ui.showModeMenu = false },
            onPickImage = onPickImageDoc,
            onPickGallery = onPickGallery,
            onPickCamera = onRequestCamera,
            onPickPdf = onPickPdf,
            onPickCodeFile = onPickCode,
            onPickAnyFile = onPickFile,
            onOpenMacros = { ui.showMacrosRow = !ui.showMacrosRow },
            webSearchMode = taskState.config.webSearchMode,
            onCycleWebSearch = {
                com.venomai.free.taskagent.TaskAgentRuntimeBridge.orchestrator?.setWebSearchMode(
                    taskState.config.webSearchMode.next()
                )
            }
        )

        // Quick Macros Strip
        AnimatedVisibility(visible = ui.showMacrosRow && taskState.config.macros.isNotEmpty()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(bottom = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                taskState.config.macros.filter { it.enabled }.forEach { macro ->
                    Row(
                        modifier = Modifier
                            .clip(RoundedCornerShape(14.dp))
                            .background(ClayColors.UserBubbleSky)
                            .border(1.dp, ClayColors.AccentBlue.copy(alpha = 0.35f), RoundedCornerShape(14.dp))
                            .clickable {
                                ui.showMacrosRow = false
                                onRunMacro(macro)
                            }
                            .padding(horizontal = 12.dp, vertical = 7.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        Icon(
                            painter = painterResource(id = R.drawable.ic_bolt),
                            contentDescription = null,
                            tint = ClayColors.AccentBlue,
                            modifier = Modifier.size(13.dp)
                        )
                        Text(
                            text = macro.title,
                            style = MaterialTheme.typography.labelSmall,
                            color = ClayColors.TextDark,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }
        }

        // Minimal active non-default input mode reset chip (only if set programmatically)
        if (taskState.inputMode != TaskInputMode.ASK_OR_TASK) {
            Row(
                modifier = Modifier
                    .padding(bottom = 6.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(ClayColors.AccentBlue.copy(alpha = 0.16f))
                    .padding(horizontal = 10.dp, vertical = 5.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = "Mode: ${taskState.inputMode.label}",
                    style = MaterialTheme.typography.labelSmall,
                    color = ClayColors.AccentBlue,
                    fontWeight = FontWeight.Bold
                )
                Icon(
                    painter = painterResource(id = R.drawable.ic_close),
                    contentDescription = "Clear Mode",
                    tint = ClayColors.TextDark,
                    modifier = Modifier
                        .size(14.dp)
                        .clickable { onSelectInputMode(TaskInputMode.ASK_OR_TASK) }
                )
            }
        }

        com.venomai.free.ui.components.VenomCodePendingAttachmentsStrip(
            attachments = ui.pendingAttachments,
            isProcessing = ui.isProcessingAttachment,
            errorNotice = ui.attachNotice,
            onDismissError = { ui.attachNotice = null },
            onRemove = { idx ->
                ui.pendingAttachments = ui.pendingAttachments.filterIndexed { i, _ -> i != idx }
            }
        )

        // Phase 3: Direct `/` Slash Command Picker (Termux Agy CLI Parity)
        val trimmedSlash = ui.inputText.trimStart()
        val showSlashMenu = trimmedSlash.startsWith("/") && !trimmedSlash.contains(" ")
        if (showSlashMenu) {
            val slashCommands = listOf(
                Triple("/models", "Sync & switch live Agy models", "models"),
                Triple("/usage", "Check live Agy quota & account usage", "usage"),
                Triple("/sessions", "Switch or start a fresh Agy session", "sessions"),
                Triple("/agents", "Manage custom Agy agents", "settings"),
                Triple("/mcp", "Manage MCP servers", "settings"),
                Triple("/plugins", "Manage Agy CLI plugins", "settings"),
                Triple("/clean", "Clean old Agy CLI conversations", "clean")
            ).filter { it.first.startsWith(trimmedSlash, ignoreCase = true) }

            if (slashCommands.isNotEmpty()) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 6.dp)
                        .clip(RoundedCornerShape(16.dp))
                        .background(ClayColors.SurfaceSoft)
                        .border(1.dp, VenomColors.GlassBorderSubtle, RoundedCornerShape(16.dp))
                        .padding(6.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    slashCommands.forEach { (cmd, desc, action) ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .background(VenomColors.GlassFillStrong)
                                .clickable {
                                    ui.inputText = ""
                                    when (action) {
                                        "models" -> {
                                            com.venomai.free.taskagent.TaskAgentRuntimeBridge.orchestrator?.refreshAgyBridgeStatus { st ->
                                                onFeedback("Synced ${st.models.size} live Agy models.")
                                            }
                                            onOpenTaskSettings()
                                        }
                                        "usage" -> {
                                            com.venomai.free.taskagent.TaskAgentRuntimeBridge.orchestrator?.refreshAgyBridgeStatus { st ->
                                                onFeedback(st.quotaText.ifBlank { "Quota synced (${st.models.size} models active)." })
                                            }
                                        }
                                        "sessions" -> ui.showSessionsModal = true
                                        "settings" -> onOpenTaskSettings()
                                        "clean" -> {
                                            com.venomai.free.taskagent.TaskAgentRuntimeBridge.orchestrator?.cleanAgyConversations { msg ->
                                                onFeedback(msg)
                                            }
                                        }
                                    }
                                }
                                .padding(horizontal = 10.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Text(
                                text = cmd,
                                style = MaterialTheme.typography.labelMedium,
                                color = VenomColors.CyanAccent,
                                fontFamily = FontFamily.Monospace,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = desc,
                                style = MaterialTheme.typography.labelSmall,
                                color = VenomColors.TextSecondary
                            )
                        }
                    }
                }
            }
        }

        // Floating "+ No project ⌄" pill cleanly above composer box (hidden when attached N/N tray is active)
        val allLiveEventsForTray by com.venomai.free.taskagent.liveactivity.AgyLiveActivityRuntime.eventsBySession.collectAsStateWithLifecycle()
        val realPlanItemsForTray = remember(allLiveEventsForTray, taskState.activeSessionId) {
            allLiveEventsForTray[taskState.activeSessionId].orEmpty()
                .lastOrNull { it.kind == com.venomai.free.taskagent.liveactivity.AgyEventKind.PLAN }
                ?.planItems.orEmpty()
        }
        val hasRealPlanTray = realPlanItemsForTray.size >= 2
        val activeProjectDir = taskState.sessions.firstOrNull { it.id == taskState.activeSessionId }?.workspaceDir.orEmpty()
        val projectLabel = com.venomai.free.taskagent.AgyReferencePreferences.extractProjectName(activeProjectDir)
        val showAttachedStepsTray = hasRealPlanTray || taskState.liveWorkSteps.size >= 2
        if (!showAttachedStepsTray) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(bottom = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    modifier = Modifier
                        .clip(CircleShape)
                        .background(ClayColors.SurfaceWhite)
                        .border(1.dp, TasksUiTokens.BorderSubtle, CircleShape)
                        .clickable { ui.showProjectPickerSheet = true }
                        .padding(horizontal = 12.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    Text(
                        text = if (activeProjectDir.isBlank()) "+ No project" else projectLabel,
                        style = MaterialTheme.typography.labelSmall,
                        color = if (activeProjectDir.isBlank()) VenomColors.TextSecondary else VenomColors.CyanAccent,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Icon(
                        painter = painterResource(id = R.drawable.ic_arc_chevron_right),
                        contentDescription = null,
                        tint = VenomColors.TextMuted,
                        modifier = Modifier
                            .size(12.dp)
                            .graphicsLayer { rotationZ = 90f }
                    )
                }
            }
        }

        // Floating Gemini-style Live Voice Transcribe Pill (keeps existing typed composer text visible underneath!)
        val transcribeCtx = LocalContext.current
        val transcribeController = remember(transcribeCtx) {
            com.venomai.free.taskagent.AgyVoiceTranscribeController(transcribeCtx)
        }
        val transcribeState by transcribeController.stateFlow.collectAsStateWithLifecycle()
        var showMicDeniedDialog by remember { mutableStateOf(false) }
        val micPermLauncher = androidx.activity.compose.rememberLauncherForActivityResult(
            androidx.activity.result.contract.ActivityResultContracts.RequestPermission()
        ) { granted ->
            if (granted) transcribeController.startListening() else showMicDeniedDialog = true
        }
        DisposableEffect(transcribeController) {
            onDispose { transcribeController.dispose() }
        }
        if (showMicDeniedDialog) {
            AlertDialog(
                onDismissRequest = { showMicDeniedDialog = false },
                containerColor = ClayColors.SurfaceWhite,
                title = { Text("Microphone Permission Needed", color = VenomColors.TextPrimary, fontWeight = FontWeight.SemiBold) },
                text = { Text("Allow microphone access to dictate tasks directly inside the composer.", color = VenomColors.TextSecondary) },
                confirmButton = {
                    TextButton(onClick = { showMicDeniedDialog = false }) {
                        Text("OK", color = VenomColors.CyanAccent, fontWeight = FontWeight.Bold)
                    }
                }
            )
        }
        val activeBridgeUrl = taskState.config.effectiveBaseUrl(com.venomai.free.taskagent.TaskAiProvider.ANTIGRAVITY_CLI)
        val activePolishModel = taskState.sessions.firstOrNull { it.id == taskState.activeSessionId }?.modelId
            ?.takeIf { it.isNotBlank() } ?: taskState.config.primaryModel
        com.venomai.free.ui.components.AgyVoiceTranscribePill(
            state = transcribeState,
            onCancel = { transcribeController.cancel() },
            onStopAndInsert = {
                transcribeController.stopAndPolish(activeBridgeUrl, activePolishModel) { cleaned, usedRaw ->
                    if (cleaned.isNotBlank()) {
                        ui.inputText = com.venomai.free.taskagent.AgyVoiceTranscribeUtils.appendToComposer(ui.inputText, cleaned)
                        if (usedRaw) onFeedback("Inserted raw transcript — polish unavailable")
                    }
                }
            },
            onSendDirect = {
                transcribeController.stopAndPolish(activeBridgeUrl, activePolishModel) { cleaned, usedRaw ->
                    val merged = com.venomai.free.taskagent.AgyVoiceTranscribeUtils.appendToComposer(ui.inputText, cleaned)
                    if (merged.isNotBlank()) {
                        val atts = ui.pendingAttachments
                        ui.inputText = ""
                        ui.pendingAttachments = emptyList()
                        ui.showModeMenu = false
                        if (usedRaw) onFeedback("Inserted raw transcript — polish unavailable")
                        if (taskState.isRunning) {
                            ui.queuedMessages = ui.queuedMessages + (merged to atts)
                            onFeedback("Added to queue.")
                        } else {
                            onSubmitTask(merged, atts)
                        }
                    }
                }
            }
        )

        // Attached N/N steps expandable tray (official Antigravity bottom tray) — flush above composer!
        Column(modifier = Modifier.fillMaxWidth()) {
            when {
                hasRealPlanTray -> com.venomai.free.taskagent.liveactivity.AgyBottomPlanProgressTray(
                    items = realPlanItemsForTray,
                    sessionKey = taskState.activeSessionId
                )
                showAttachedStepsTray -> AgyAttachedStepsTray(
                    steps = taskState.liveWorkSteps,
                    isRunning = taskState.isRunning
                )
            }

            // Rounded minimal composer box with bottom control row
            // [+] [✦ Model Pill] [Shield Permission] [Mic] [↑ Send / Stop square]
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(
                        if (showAttachedStepsTray) RoundedCornerShape(bottomStart = 26.dp, bottomEnd = 26.dp)
                        else RoundedCornerShape(26.dp)
                    )
                    .background(ClayColors.SurfaceWhite)
                    .border(
                        width = 1.dp,
                        color = if (ui.isComposerFocused) TasksUiTokens.BorderFocus else TasksUiTokens.BorderSubtle,
                        shape = if (showAttachedStepsTray) RoundedCornerShape(bottomStart = 26.dp, bottomEnd = 26.dp)
                        else RoundedCornerShape(26.dp)
                    )
                    .padding(horizontal = 10.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
            OutlinedTextField(
                value = ui.inputText,
                onValueChange = { ui.inputText = it },
                placeholder = {
                    Text(
                        text = when {
                            taskState.isRunning -> "Steer or ask"
                            taskState.inputMode == TaskInputMode.ASK_OR_TASK -> "Describe a task or ask a question"
                            else -> taskState.inputMode.placeholder
                        },
                        style = MaterialTheme.typography.bodyMedium,
                        color = VenomColors.TextMuted,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                },
                minLines = 1,
                maxLines = 5,
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier.fillMaxWidth().onFocusChanged { ui.isComposerFocused = it.isFocused },
                colors = OutlinedTextFieldDefaults.colors(
                    focusedContainerColor = Color.Transparent,
                    unfocusedContainerColor = Color.Transparent,
                    focusedTextColor = TasksUiTokens.TextPrimary,
                    unfocusedTextColor = TasksUiTokens.TextPrimary,
                    cursorColor = TasksUiTokens.BorderFocus,
                    focusedBorderColor = Color.Transparent,
                    unfocusedBorderColor = Color.Transparent
                )
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                // Left scrollable controls take remaining width so right-side Mic & Send NEVER squish or clip
                Row(
                    modifier = Modifier
                        .weight(1f)
                        .horizontalScroll(rememberScrollState()),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                // [+] Attach / Mode sheet button
                Box(
                    modifier = Modifier
                        .size(36.dp)
                        .clip(CircleShape)
                        .background(if (ui.showModeMenu) VenomColors.CyanAccent else ClayColors.SurfaceSoft)
                        .clickable { ui.showModeMenu = !ui.showModeMenu },
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        painter = painterResource(id = if (ui.showModeMenu) R.drawable.ic_close else R.drawable.ic_add),
                        contentDescription = if (ui.showModeMenu) "Close Menu" else "Attach or Mode",
                        tint = if (ui.showModeMenu) VenomColors.onAccent(VenomColors.CyanAccent) else VenomColors.TextPrimary,
                        modifier = Modifier.size(18.dp)
                    )
                }

                // [✦ Model Pill] + [Effort Pill]
                val activeComposerSession = taskState.sessions.firstOrNull { it.id == taskState.activeSessionId }
                val activeComposerModel = activeComposerSession?.modelId?.takeIf { it.isNotBlank() }
                    ?: taskState.config.primaryModel
                val activeComposerEffort = activeComposerSession?.effort?.takeIf { it.isNotBlank() }
                    ?: taskState.config.agyEffort
                AgyModelSwitcherHeader(
                    currentModel = activeComposerModel,
                    availableModels = taskState.agyBridgeStatus.models,
                    currentEffort = activeComposerEffort,
                    onRefreshModels = {
                        com.venomai.free.taskagent.TaskAgentRuntimeBridge.orchestrator?.refreshAgyBridgeStatus()
                    },
                    onSelectModel = { newModel ->
                        val orch = com.venomai.free.taskagent.TaskAgentRuntimeBridge.orchestrator
                        val embeddedEff = com.venomai.free.taskagent.AgySelectionAndDedupeHelpers.extractEmbeddedEffort(newModel)
                        val nextEffort = embeddedEff ?: activeComposerEffort
                        orch?.updateConfig { cfg ->
                            cfg.copy(agyEffort = nextEffort)
                                .withSavedModelFor(cfg.primaryProvider, newModel, clearValidationFlag = true)
                        }
                        if (taskState.activeSessionId.isNotBlank()) {
                            orch?.updateSessionModel(taskState.activeSessionId, newModel, nextEffort)
                        }
                        onFeedback("Model: ${shortAgyModelName(newModel)}")
                    },
                    onSelectEffort = { resolvedModel, resolvedEffort ->
                        val orch = com.venomai.free.taskagent.TaskAgentRuntimeBridge.orchestrator
                        val modelChanged = resolvedModel.isNotBlank() &&
                            !resolvedModel.equals(
                                com.venomai.free.taskagent.AgySelectionAndDedupeHelpers.sanitizeModelId(activeComposerModel),
                                ignoreCase = true
                            )
                        orch?.updateConfig { cfg ->
                            val withEff = cfg.copy(agyEffort = resolvedEffort)
                            if (modelChanged) withEff.withSavedModelFor(cfg.primaryProvider, resolvedModel, clearValidationFlag = true)
                            else withEff
                        }
                        if (taskState.activeSessionId.isNotBlank()) {
                            orch?.updateSessionModel(
                                taskState.activeSessionId,
                                if (modelChanged) resolvedModel else activeComposerModel,
                                resolvedEffort
                            )
                        }
                        val label = com.venomai.free.taskagent.AgySelectionAndDedupeHelpers.formatEffortLabel(resolvedEffort)
                        onFeedback(if (modelChanged) "Model: ${shortAgyModelName(resolvedModel)}" else "Effort: $label")
                    }
                )
                com.venomai.free.taskagent.AgyEffortSwitcherPill(
                    currentModel = activeComposerModel,
                    currentEffort = activeComposerEffort,
                    availableModels = taskState.agyBridgeStatus.models,
                    onSelectEffort = { resolvedModel, resolvedEffort ->
                        val orch = com.venomai.free.taskagent.TaskAgentRuntimeBridge.orchestrator
                        val modelChanged = resolvedModel.isNotBlank() &&
                            !resolvedModel.equals(
                                com.venomai.free.taskagent.AgySelectionAndDedupeHelpers.sanitizeModelId(activeComposerModel),
                                ignoreCase = true
                            )
                        orch?.updateConfig { cfg ->
                            val withEff = cfg.copy(agyEffort = resolvedEffort)
                            if (modelChanged) withEff.withSavedModelFor(cfg.primaryProvider, resolvedModel, clearValidationFlag = true)
                            else withEff
                        }
                        if (taskState.activeSessionId.isNotBlank()) {
                            orch?.updateSessionModel(
                                taskState.activeSessionId,
                                if (modelChanged) resolvedModel else activeComposerModel,
                                resolvedEffort
                            )
                        }
                        val label = com.venomai.free.taskagent.AgySelectionAndDedupeHelpers.formatEffortLabel(resolvedEffort)
                        onFeedback(if (modelChanged) "Model: ${shortAgyModelName(resolvedModel)}" else "Effort: $label")
                    }
                )

                // [Shield Permission] — single source of truth (`Ask` / `Auto-Edit` / `Full Access`)
                val shieldCtx = LocalContext.current
                LaunchedEffect(shieldCtx) { com.venomai.free.taskagent.AgyPermissionStore.init(shieldCtx) }
                val curPermMode by com.venomai.free.taskagent.AgyPermissionStore.modeFlow.collectAsStateWithLifecycle()
                val shieldTint = when (curPermMode) {
                    com.venomai.free.taskagent.AgyPolicyMode.FULL_ACCESS -> VenomColors.AmberAccent
                    com.venomai.free.taskagent.AgyPolicyMode.AUTO_EDIT -> VenomColors.EmeraldAccent
                    com.venomai.free.taskagent.AgyPolicyMode.ASK -> VenomColors.CyanAccent
                }
                Row(
                    modifier = Modifier
                        .height(34.dp)
                        .clip(CircleShape)
                        .background(ClayColors.SurfaceSoft)
                        .border(1.dp, shieldTint.copy(alpha = 0.50f), CircleShape)
                        .clickable { ui.showShieldPermissionPopup = true }
                        .padding(horizontal = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Icon(
                        painter = painterResource(id = R.drawable.ic_shield),
                        contentDescription = "Tool Permissions: ${curPermMode.label}",
                        tint = shieldTint,
                        modifier = Modifier.size(14.dp)
                    )
                    Text(
                        text = curPermMode.shortLabel,
                        style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                        color = shieldTint,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        softWrap = false
                    )
                }
                } // end left scrollable controls (Modifier.weight(1f))

                // Fixed right action group: crisp circular Mic + optional Stop + 44dp circular Send (8dp spacing)
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                // [Mic] Live silent background voice transcribe -> floating pill above composer
                val micActive = transcribeState.phase != com.venomai.free.taskagent.TranscribePhase.IDLE
                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .aspectRatio(1f)
                        .clip(CircleShape)
                        .background(if (micActive) VenomColors.CyanAccent.copy(alpha = 0.20f) else ClayColors.SurfaceSoft)
                        .border(
                            width = if (micActive) 1.dp else 0.dp,
                            color = if (micActive) VenomColors.CyanAccent.copy(alpha = 0.5f) else Color.Transparent,
                            shape = CircleShape
                        )
                        .clickable {
                            if (micActive) {
                                transcribeController.cancel()
                            } else {
                                val granted = androidx.core.content.ContextCompat.checkSelfPermission(
                                    transcribeCtx,
                                    android.Manifest.permission.RECORD_AUDIO
                                ) == android.content.pm.PackageManager.PERMISSION_GRANTED
                                if (granted) {
                                    transcribeController.startListening()
                                } else {
                                    micPermLauncher.launch(android.Manifest.permission.RECORD_AUDIO)
                                }
                            }
                        },
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        painter = painterResource(id = R.drawable.ic_mic),
                        contentDescription = if (micActive) "Cancel voice transcribe" else "Dictate prompt",
                        tint = if (micActive) VenomColors.CyanAccent else VenomColors.TextSecondary,
                        modifier = Modifier.size(18.dp)
                    )
                }

                // Separate Stop square button when busy + typing live steer
                val canSendNow = ui.inputText.isNotBlank() || ui.pendingAttachments.isNotEmpty()
                if (taskState.isRunning && canSendNow) {
                    Box(
                        modifier = Modifier
                            .size(40.dp)
                            .aspectRatio(1f)
                            .clip(CircleShape)
                            .background(VenomColors.CrimsonAccent.copy(alpha = 0.18f))
                            .border(1.dp, VenomColors.CrimsonAccent.copy(alpha = 0.55f), CircleShape)
                            .clickable {
                                com.venomai.free.taskagent.TaskAgentRuntimeBridge.orchestrator?.stopActiveTask()
                            },
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            painter = painterResource(id = R.drawable.ic_stop_squircle),
                            contentDescription = "Stop active run",
                            tint = VenomColors.CrimsonAccent,
                            modifier = Modifier.size(14.dp)
                        )
                    }
                }

                // [↑ Send / Stop square] — 44dp circular icon button, never squished
                AgySmartSendOrStopButton(
                    hasTextOrAttachments = canSendNow,
                    isRunning = taskState.isRunning,
                    onSend = {
                        val txt = ui.inputText.trim()
                        if (txt.isNotBlank() || ui.pendingAttachments.isNotEmpty()) {
                            val toSend = ui.pendingAttachments
                            ui.inputText = ""
                            ui.pendingAttachments = emptyList()
                            ui.showModeMenu = false
                            if (taskState.isRunning) {
                                ui.queuedMessages = ui.queuedMessages + (txt.ifBlank { "Analyze attached file(s)" } to toSend)
                                onFeedback("Added to queue.")
                            } else {
                                onSubmitTask(txt, toSend)
                            }
                        }
                    },
                    onStop = {
                        com.venomai.free.taskagent.TaskAgentRuntimeBridge.orchestrator?.stopActiveTask()
                    }
                )
                } // end fixed right action group
            }
        }
        }

}

@Composable
private fun TasksTabDrawerHost(
    ui: TasksTabUiHolder,
    taskState: TaskAgentUiState,
    agyOnlineRoot: Boolean,
    activeSessionRecRoot: com.venomai.free.taskagent.AgySessionRecord?,
    isVerifiedMasterAdmin: Boolean,
    onOpenTaskSettings: () -> Unit,
    onOpenAdminCenter: () -> Unit,
    onClearTaskChat: () -> Unit,
    onFeedback: (String) -> Unit
) {
    // Phase 1: 5-Category Theme-Native Left Slide-In Drawer Menu
    AgyDrawerOverlay(
        visible = ui.showHistoryDrawer,
        taskState = taskState,
        agyOnline = agyOnlineRoot,
        workspaceFileCount = ui.workspaceSummary.totalFiles,
        historySearchQuery = ui.historySearchQuery,
        sessionClockNowMs = ui.sessionClockNowMs,
        isVerifiedMasterAdmin = isVerifiedMasterAdmin,
        drawerMenuSessionId = ui.drawerMenuSessionId,
        onDismiss = { ui.showHistoryDrawer = false },
        onHistorySearchChange = { ui.historySearchQuery = it },
        onNewTask = {
            com.venomai.free.taskagent.TaskAgentRuntimeBridge.orchestrator?.createNewSession()
        },
        onSelectSession = { rec ->
            com.venomai.free.taskagent.TaskAgentRuntimeBridge.orchestrator?.switchSession(rec.id)
        },
        onOpenSessionMenu = { id -> ui.drawerMenuSessionId = id },
        onDismissSessionMenu = { ui.drawerMenuSessionId = null },
        onTogglePinSession = { rec ->
            com.venomai.free.taskagent.TaskAgentRuntimeBridge.orchestrator?.togglePinSession(rec.id)
            ui.drawerMenuSessionId = null
        },
        onToggleArchiveSession = { rec ->
            com.venomai.free.taskagent.TaskAgentRuntimeBridge.orchestrator?.toggleArchiveSession(rec.id)
            onFeedback(if (rec.archived) "Session restored from Archive." else "Session archived.")
            ui.drawerMenuSessionId = null
        },
        onRenameSession = { rec ->
            ui.renameTargetSession = rec
            ui.renameDraftText = rec.title
            ui.drawerMenuSessionId = null
        },
        onDeleteSession = { rec ->
            ui.pendingDeleteSession = rec
            ui.drawerMenuSessionId = null
        },
        onOpenSavedContext = {
            val count = taskState.codingMemories.size
            if (count > 0) {
                onFeedback("$count saved context memory item(s) active.")
            } else {
                onOpenTaskSettings()
            }
        },
        onOpenAgentMonitor = {
            ui.showAgentMonitor = true
        },
        onOpenProjectFiles = {
            ui.workspaceRefreshTick++
            ui.showBigWorkspaceModal = true
        },
        onOpenFolder = {
            val rec = activeSessionRecRoot
            if (rec != null) {
                ui.folderTargetSession = rec
                ui.folderDraftText = rec.workspaceDir
            } else {
                ui.workspaceRefreshTick++
                ui.showBigWorkspaceModal = true
            }
        },
        onOpenPendingDiffs = {
            ui.showInlineLogsExpanded = true
            ui.isRunningTerminalCmd = true
            com.venomai.free.taskagent.TaskAgentRuntimeBridge.orchestrator?.runAgyCliCommand("git diff --stat") { out ->
                ui.appendTerminalOutput("$ git diff --stat\n$out")
                ui.isRunningTerminalCmd = false
            }
        },
        onOpenGitBranchStatus = {
            ui.showInlineLogsExpanded = true
            ui.isRunningTerminalCmd = true
            com.venomai.free.taskagent.TaskAgentRuntimeBridge.orchestrator?.runAgyCliCommand("git status -sb") { out ->
                ui.appendTerminalOutput("$ git status -sb\n$out")
                ui.isRunningTerminalCmd = false
            }
        },
        onOpenTestRunner = {
            ui.showTerminalDrawer = true
        },
        onOpenAuthAction = {
            if (!ui.rootfsInstalledRoot) {
                ui.linuxSetupDismissed = false
            } else {
                ui.showAuthCardOverride = true
            }
        },
        onSignOut = {
            com.venomai.free.taskagent.TaskAgentRuntimeBridge.orchestrator?.logoutAgyBridge { msg ->
                onFeedback(msg)
            }
        },
        onOpenSafetySettings = onOpenTaskSettings,
        onOpenChatSettings = {
            val rec = activeSessionRecRoot
            if (rec != null) ui.modelTargetSession = rec else onOpenTaskSettings()
        },
        onExpandLiveLogs = { ui.showInlineLogsExpanded = true },
        onClearChat = onClearTaskChat,
        onOpenAdminCenter = onOpenAdminCenter
    )


}

@Composable
private fun TasksTabOverflowMenu(
    ui: TasksTabUiHolder,
    taskState: TaskAgentUiState,
    activeModelRoot: String,
    activeSessionRecRoot: com.venomai.free.taskagent.AgySessionRecord?,
    isVerifiedMasterAdmin: Boolean,
    onOpenTaskSettings: () -> Unit,
    onClearTaskChat: () -> Unit
) {
    // V2 Theme-Native Overflow Menu (Engine Info + Actions + Destructive Clear)
    if (ui.showOverflowMenu) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = if (VenomColors.isDarkMode) 0.42f else 0.22f))
                .clickable { ui.showOverflowMenu = false }
        ) {
            Column(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(top = 6.dp, end = 4.dp)
                    .width(236.dp)
                    .clip(RoundedCornerShape(18.dp))
                    .background(ClayColors.SurfaceWhite)
                    .border(1.dp, TasksUiTokens.BorderStrong, RoundedCornerShape(18.dp))
                    .clickable(enabled = false) {}
                    .padding(vertical = 8.dp)
            ) {
                Column(
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp),
                    verticalArrangement = Arrangement.spacedBy(3.dp)
                ) {
                    Text(
                        text = "Antigravity CLI",
                        style = MaterialTheme.typography.labelMedium,
                        color = TasksUiTokens.TextPrimary,
                        fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        text = activeModelRoot,
                        style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace, fontSize = 10.sp),
                        color = TasksUiTokens.TextMuted,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (isVerifiedMasterAdmin) {
                        Spacer(modifier = Modifier.height(2.dp))
                        Text(
                            text = "ADMIN • CREATOR",
                            style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.sp, letterSpacing = 0.8.sp),
                            color = TasksUiTokens.GoldText,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
                HorizontalDivider(color = TasksUiTokens.BorderSubtle, modifier = Modifier.padding(vertical = 4.dp))
                Text(
                    text = "WORKSPACE",
                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.sp, letterSpacing = 0.9.sp),
                    color = TasksUiTokens.TextMuted,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 3.dp)
                )
                OverflowMenuRow(
                    label = "Console",
                    iconRes = R.drawable.ic_bolt
                ) {
                    ui.showOverflowMenu = false
                    ui.showTerminalDrawer = true
                }
                OverflowMenuRow(
                    label = "Folder",
                    iconRes = R.drawable.ic_document
                ) {
                    ui.showOverflowMenu = false
                    val rec = activeSessionRecRoot
                    if (rec != null) {
                        ui.folderTargetSession = rec
                        ui.folderDraftText = rec.workspaceDir
                    }
                }
                OverflowMenuRow(
                    label = "Files",
                    iconRes = R.drawable.ic_document,
                    badgeText = "${ui.workspaceSummary.totalFiles}"
                ) {
                    ui.showOverflowMenu = false
                    ui.workspaceRefreshTick++
                    ui.showBigWorkspaceModal = true
                }
                HorizontalDivider(color = TasksUiTokens.BorderSubtle, modifier = Modifier.padding(vertical = 4.dp))
                Text(
                    text = "SETTINGS",
                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.sp, letterSpacing = 0.9.sp),
                    color = TasksUiTokens.TextMuted,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 3.dp)
                )
                OverflowMenuRow(
                    label = "Settings (Agy Studio)",
                    iconRes = R.drawable.ic_settings
                ) {
                    ui.showOverflowMenu = false
                    onOpenTaskSettings()
                }
                OverflowMenuRow(
                    label = "Chat settings",
                    iconRes = R.drawable.ic_chat
                ) {
                    ui.showOverflowMenu = false
                    val rec = activeSessionRecRoot
                    if (rec != null) ui.modelTargetSession = rec else onOpenTaskSettings()
                }
                if (taskState.messages.isNotEmpty()) {
                    HorizontalDivider(color = TasksUiTokens.BorderSubtle, modifier = Modifier.padding(vertical = 4.dp))
                    OverflowMenuRow(
                        label = "Clear chat",
                        iconRes = R.drawable.ic_trash,
                        isDestructive = true
                    ) {
                        ui.showOverflowMenu = false
                        onClearTaskChat()
                    }
                }
            }
        }
    }


}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun TaskMessageItem(
    msg: TaskChatMessage,
    onCopy: () -> Unit,
    onPreviewArtifact: (TaskMediaArtifact) -> Unit,
    onSaveArtifact: (TaskMediaArtifact) -> Unit,
    onShareArtifact: (TaskMediaArtifact) -> Unit,
    onInfoArtifact: (TaskMediaArtifact) -> Unit = {},
    onStartFreshSession: () -> Unit = {},
    onFeedback: (String) -> Unit = {},
    availableModels: List<String> = emptyList(),
    activeModel: String = "",
    webSearchEnabled: Boolean = false,
    summaryCoveredPaths: Set<String> = emptySet(),
    onSelectModel: (String) -> Unit = {},
    onRetryOrRegenerate: () -> Unit = {},
    onEdit: () -> Unit = {},
    onDelete: () -> Unit = {},
    onFork: () -> Unit = {},
    onSaveToMemory: () -> Unit = {},
    onRunCode: ((String) -> Unit)? = null,
    onApplyDiff: ((String) -> Unit)? = null,
    onOpenTurnActivity: (() -> Unit)? = null,
    onViewAllFiles: () -> Unit = {}
) {
    val timeStr = remember(msg.timestampMs) {
        SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date(msg.timestampMs))
    }

    if (msg.role == TaskMessageRole.TOOL) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .claySurface(
                    color = if (msg.isError) ClayColors.ChipErrorPink else ClayColors.ChipSuccessGreen,
                    cornerRadius = 18.dp,
                    depth = 5.dp
                )
                .padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Icon(
                painter = painterResource(id = if (msg.isError) R.drawable.ic_error else R.drawable.ic_check),
                contentDescription = null,
                tint = if (msg.isError) Color(0xFFBE123C) else Color(0xFF047857),
                modifier = Modifier.size(16.dp)
            )
            Text(
                text = "${msg.toolName ?: "tool"}: ${msg.text}",
                style = MaterialTheme.typography.labelMedium,
                color = ClayColors.TextDark,
                maxLines = 2,
                overflow = TextOverflow.Clip
            )
        }
        return
    }

    val isUser = msg.role == TaskMessageRole.USER
    val headerLabel = when (msg.role) {
        TaskMessageRole.USER -> "YOU"
        TaskMessageRole.INSPECTOR -> "SAFETY GUARD"
        else -> msg.providerLabel?.uppercase() ?: "TASK AGENT"
    }

    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = if (isUser) Alignment.End else Alignment.Start
    ) {
        if (!isUser) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.padding(start = 2.dp, bottom = 5.dp)
            ) {
                AgyAssistantOrbBadge()
                AgyModelSwitcherHeader(
                    currentModel = com.venomai.free.taskagent.AgySelectionAndDedupeHelpers.sanitizeModelId(
                        msg.providerLabel?.takeIf { it.isNotBlank() } ?: activeModel
                    ),
                    availableModels = availableModels,
                    onRefreshModels = {
                        com.venomai.free.taskagent.TaskAgentRuntimeBridge.orchestrator?.refreshAgyBridgeStatus()
                    },
                    onSelectModel = onSelectModel
                )
            }
        }

        if (msg.isError) {
            val parsedError = remember(msg.text, msg.rawErrorDetails, msg.isSafetyBlocked) {
                val base = AgyErrorUtils.parseAgyError(msg.text, msg.rawErrorDetails)
                if (msg.isSafetyBlocked && !base.isSafetyBlocked) {
                    base.copy(
                        title = "Request Blocked",
                        isSafetyBlocked = true,
                        shouldResetSession = true
                    )
                } else base
            }
            TaskHighContrastErrorCard(
                parsed = parsedError,
                onStartFreshSession = onStartFreshSession,
                onCopyDetails = { copiedText ->
                    onFeedback("Copied error details.")
                }
            )
            val visibleErrorArtifacts = remember(msg.artifacts, summaryCoveredPaths, isUser) {
                com.venomai.free.taskagent.AgySelectionAndDedupeHelpers.filterInlineArtifactsExcludingSummary(
                    artifacts = msg.artifacts,
                    summaryCoveredPaths = summaryCoveredPaths,
                    isUserMessage = isUser
                )
            }
            if (visibleErrorArtifacts.isNotEmpty()) {
                Spacer(modifier = Modifier.height(8.dp))
                visibleErrorArtifacts.forEach { art ->
                    ArtifactInlineCard(
                        artifact = art,
                        onPreview = { onPreviewArtifact(art) },
                        onSave = { onSaveArtifact(art) },
                        onShare = { onShareArtifact(art) },
                        onInfo = { onInfoArtifact(art) }
                    )
                }
            }
        } else {
            val bubbleShape = if (isUser) {
                RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp, bottomStart = 20.dp, bottomEnd = 6.dp)
            } else {
                RoundedCornerShape(topStart = 6.dp, topEnd = 20.dp, bottomStart = 20.dp, bottomEnd = 20.dp)
            }
            val bubbleBrush = if (isUser) {
                Brush.linearGradient(listOf(TasksUiTokens.UserBubbleStart, TasksUiTokens.UserBubbleEnd))
            } else {
                Brush.linearGradient(listOf(TasksUiTokens.SurfaceElevated, TasksUiTokens.SurfaceDark))
            }
            val bubbleBorder = if (isUser) VenomColors.CyanAccent.copy(alpha = 0.34f) else TasksUiTokens.BorderSubtle

            var showLongPressMenu by remember { mutableStateOf(false) }
            var longPressBounce by remember { mutableStateOf(false) }
            val msgHaptic = androidx.compose.ui.platform.LocalHapticFeedback.current
            val msgView = androidx.compose.ui.platform.LocalView.current
            LaunchedEffect(longPressBounce) {
                if (longPressBounce) {
                    kotlinx.coroutines.delay(110L)
                    longPressBounce = false
                }
            }
            val pressScale by androidx.compose.animation.core.animateFloatAsState(
                targetValue = if (longPressBounce) 0.98f else 1f,
                animationSpec = androidx.compose.animation.core.tween(durationMillis = 110),
                label = "msgLongPressScale"
            )
            val msgContext = LocalContext.current
            val shareMessage: () -> Unit = {
                runCatching {
                    val share = android.content.Intent(android.content.Intent.ACTION_SEND).apply {
                        type = "text/plain"
                        putExtra(android.content.Intent.EXTRA_TEXT, msg.text)
                        addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
                    }
                    msgContext.startActivity(android.content.Intent.createChooser(share, "Share message").addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK))
                }
            }
            val triggerLongPress: () -> Unit = {
                msgHaptic.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.LongPress)
                msgView.performHapticFeedback(android.view.HapticFeedbackConstants.LONG_PRESS)
                longPressBounce = true
                showLongPressMenu = true
            }
            Box {
            Column(
                modifier = Modifier
                    .graphicsLayer {
                        scaleX = pressScale
                        scaleY = pressScale
                    }
                    .then(
                        if (isUser) {
                            Modifier
                                .widthIn(max = 310.dp)
                                .clip(bubbleShape)
                                .background(bubbleBrush)
                                .border(1.dp, bubbleBorder, bubbleShape)
                                .combinedClickable(
                                    onClick = {},
                                    onLongClick = triggerLongPress
                                )
                                .padding(horizontal = 14.dp, vertical = 11.dp)
                        } else {
                            // Clean borderless AI response; actions open on long-press floating glass popup
                            Modifier
                                .fillMaxWidth()
                                .combinedClickable(
                                    onClick = {},
                                    onLongClick = triggerLongPress
                                )
                                .padding(horizontal = 2.dp, vertical = 2.dp)
                        }
                    ),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                if (msg.text.isNotBlank()) {
                    if (!isUser) {
                        AgyAdaptiveRichMarkdown(
                            markdown = msg.text,
                            citations = msg.citations,
                            webSearchEnabled = webSearchEnabled,
                            onRunCode = onRunCode,
                            onApplyDiff = onApplyDiff,
                            onFeedback = onFeedback,
                            onLongPress = triggerLongPress
                        )
                    } else {
                        Text(
                            text = msg.text,
                            style = MaterialTheme.typography.bodyMedium.copy(fontSize = 15.sp, lineHeight = 22.sp),
                            color = TasksUiTokens.TextPrimary
                        )
                    }
                }

                val livePreviewUrl = remember(msg.previewUrl, msg.text) {
                    msg.previewUrl.ifBlank {
                        Regex("https?://(?:localhost|127\\.0\\.0\\.1):\\d+(?:/[^\\s`\"'<>()\\]]*)?", RegexOption.IGNORE_CASE)
                            .find(msg.text)?.value.orEmpty()
                    }
                }
                if (!isUser && livePreviewUrl.isNotBlank()) {
                    LocalhostPreviewInlineCard(url = livePreviewUrl)
                }

                val visibleArtifacts = remember(msg.artifacts, summaryCoveredPaths, isUser) {
                    com.venomai.free.taskagent.AgySelectionAndDedupeHelpers.filterInlineArtifactsExcludingSummary(
                        artifacts = msg.artifacts,
                        summaryCoveredPaths = summaryCoveredPaths,
                        isUserMessage = isUser
                    )
                }
                visibleArtifacts.forEach { art ->
                    ArtifactInlineCard(
                        artifact = art,
                        isUserUploaded = isUser || art.isUserUploaded,
                        onPreview = { onPreviewArtifact(art) },
                        onSave = { onSaveArtifact(art) },
                        onShare = { onShareArtifact(art) },
                        onInfo = { onInfoArtifact(art) }
                    )
                }
                if (visibleArtifacts.size > 1) {
                    Text(
                        text = "View all ${visibleArtifacts.size} files",
                        style = MaterialTheme.typography.labelSmall,
                        color = VenomColors.CyanAccent,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier
                            .clickable(onClick = onViewAllFiles)
                            .padding(vertical = 2.dp, horizontal = 2.dp)
                    )
                }
            }
            if (showLongPressMenu) {
                com.venomai.free.ui.components.VenomCodeMessageActionsSheet(
                    messagePreview = msg.text.ifBlank { msg.artifacts.firstOrNull()?.displayName.orEmpty() },
                    isUser = isUser,
                    onDismiss = { showLongPressMenu = false },
                    onCopy = onCopy,
                    onRegenerate = onRetryOrRegenerate,
                    onEdit = onEdit,
                    onShare = shareMessage,
                    onDelete = onDelete
                )
            }
            }
        }
        if (isUser) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier.padding(top = 4.dp, end = 4.dp)
            ) {
                Text(
                    text = timeStr,
                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.sp),
                    color = TasksUiTokens.TextMuted
                )
                com.venomai.free.ui.components.VenomCodeMiniCopyButton(
                    onCopy = onCopy,
                    contentDescription = "Copy message",
                    iconSize = 13.dp
                )
            }
        } else {
            AgyResponseActionRow(
                timestampMs = msg.timestampMs,
                onCopy = onCopy
            )
        }
    }
}

@Composable
private fun ArtifactInlineCard(
    artifact: TaskMediaArtifact,
    isUserUploaded: Boolean = artifact.isUserUploaded,
    onPreview: () -> Unit,
    onSave: () -> Unit,
    onShare: () -> Unit,
    onInfo: () -> Unit = {}
) {
    val maxImgHeight = (LocalConfiguration.current.screenHeightDp * 0.56f).dp
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .background(TasksUiTokens.GlassAlpha6)
            .border(1.dp, TasksUiTokens.BorderSubtle, RoundedCornerShape(18.dp))
            .clickable(onClick = onPreview)
            .padding(10.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        if (artifact.mediaType == TaskMediaType.IMAGE) {
            val imagePayload by produceState<Pair<androidx.compose.ui.graphics.ImageBitmap, Pair<Int, Int>?>?>(
                initialValue = null,
                artifact.localPath
            ) {
                value = withContext(Dispatchers.IO) {
                    runCatching {
                        val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                        BitmapFactory.decodeFile(artifact.localPath, opts)
                        val dimsPair = if (opts.outWidth > 0 && opts.outHeight > 0) opts.outWidth to opts.outHeight else null
                        val decoded = BitmapFactory.decodeFile(artifact.localPath)?.asImageBitmap()
                        if (decoded != null) decoded to dimsPair else null
                    }.getOrNull()
                }
            }
            val bmp = imagePayload?.first
            val dims = imagePayload?.second
            val imgAlpha by androidx.compose.animation.core.animateFloatAsState(
                targetValue = if (bmp != null) 1f else 0f,
                animationSpec = androidx.compose.animation.core.tween(380),
                label = "inlineImgFadeIn"
            )
            if (bmp != null) {
                val aspect = if (dims != null && dims.second > 0) {
                    (dims.first.toFloat() / dims.second.toFloat()).coerceIn(0.45f, 2.5f)
                } else 1f
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = maxImgHeight)
                        .graphicsLayer { alpha = imgAlpha }
                        .clip(RoundedCornerShape(14.dp))
                        .background(Color(0xFF070A0F))
                ) {
                    Image(
                        bitmap = bmp,
                        contentDescription = artifact.displayName,
                        contentScale = ContentScale.Fit,
                        modifier = Modifier
                            .fillMaxWidth()
                            .then(
                                if (aspect >= 1f) Modifier.aspectRatio(aspect)
                                else Modifier.heightIn(max = maxImgHeight)
                            )
                            .align(Alignment.Center)
                    )
                    val cardCtx = LocalContext.current
                    val isFavCard = remember(artifact.localPath) { ImageFavoritesStore.isFavorite(cardCtx, artifact.localPath) }
                    // Top-left Favorite star badge (if favorited)
                    if (isFavCard) {
                        Box(
                            modifier = Modifier
                                .align(Alignment.TopStart)
                                .padding(8.dp)
                                .size(26.dp)
                                .clip(CircleShape)
                                .background(Color(0xB8080B10)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                painter = painterResource(id = R.drawable.ic_spark),
                                contentDescription = "Favorite",
                                tint = Color(0xFFFCD34D),
                                modifier = Modifier.size(14.dp)
                            )
                        }
                    }
                    // Top-right Info (i) glass button
                    Box(
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .padding(8.dp)
                            .size(30.dp)
                            .clip(CircleShape)
                            .background(Color(0x99080B10))
                            .border(1.dp, Color(0x33FFFFFF), CircleShape)
                            .clickable(onClick = onInfo),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            painter = painterResource(id = R.drawable.ic_info),
                            contentDescription = "Image Info",
                            tint = Color(0xEBFFFFFF),
                            modifier = Modifier.size(15.dp)
                        )
                    }
                    // Bottom-right quick Share glass circle
                    Box(
                        modifier = Modifier
                            .align(Alignment.BottomEnd)
                            .padding(8.dp)
                            .size(30.dp)
                            .clip(CircleShape)
                            .background(Color(0x99080B10))
                            .border(1.dp, Color(0x33FFFFFF), CircleShape)
                            .clickable(onClick = onShare),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            painter = painterResource(id = R.drawable.ic_share),
                            contentDescription = "Quick Share",
                            tint = Color(0xEBFFFFFF),
                            modifier = Modifier.size(14.dp)
                        )
                    }
                }
            }
        }

        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            val ext = artifact.displayName.substringAfterLast('.', artifact.mediaType.name).uppercase().take(4)
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .background(TasksUiTokens.GlassAlpha9)
                    .border(1.dp, TasksUiTokens.BorderSubtle, RoundedCornerShape(8.dp))
                    .padding(horizontal = 8.dp, vertical = 4.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = ext,
                    fontSize = 10.sp,
                    fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.SemiBold,
                    color = TasksUiTokens.TextSecondary
                )
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = artifact.displayName,
                    style = MaterialTheme.typography.labelMedium,
                    color = TasksUiTokens.TextPrimary,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = TerminalFormatters.formatBytes(artifact.sizeBytes),
                    style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace, fontSize = 10.sp),
                    color = TasksUiTokens.TextMuted
                )
            }
        }

        val artCtx = LocalContext.current
        var showCardMoreMenu by remember { mutableStateOf(false) }
        var isFavToggle by remember(artifact.localPath) { mutableStateOf(ImageFavoritesStore.isFavorite(artCtx, artifact.localPath)) }
        if (artifact.mediaType == TaskMediaType.IMAGE && !isUserUploaded) {
            val isHdImg = remember(artifact.localPath) { ImageStudioBitmapOps.isHd(artifact.localPath) }
            val parsedMeta = remember(artifact.promptUsed, artifact.displayName) {
                parseImageStudioReply(artifact.promptUsed.orEmpty(), artifact.displayName)
            }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                Icon(
                    painter = painterResource(id = R.drawable.ic_check),
                    contentDescription = null,
                    tint = TasksUiTokens.SuccessGreen,
                    modifier = Modifier.size(13.dp)
                )
                Text(
                    text = if (isHdImg) "HD Image Created" else "Image Created",
                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.sp),
                    color = TasksUiTokens.SuccessGreen,
                    fontWeight = FontWeight.Medium
                )
            }
            if (parsedMeta.title.isNotBlank()) {
                Text(
                    text = parsedMeta.title,
                    style = MaterialTheme.typography.bodySmall,
                    color = TasksUiTokens.TextPrimary,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        } else if (artifact.mediaType == TaskMediaType.IMAGE && isUserUploaded) {
            // Strict separation: user-attached image NEVER shows "HD Image Created"!
            Text(
                text = "Attached image",
                style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.sp),
                color = VenomColors.TextMuted,
                fontWeight = FontWeight.Medium
            )
        }
        Box {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                MiniCardButton(
                    label = when (artifact.mediaType) {
                        TaskMediaType.VIDEO -> "Play"
                        TaskMediaType.IMAGE -> "Preview"
                        else -> "Open"
                    },
                    onClick = onPreview
                )
                MiniCardButton("Download", onClick = onSave)
                MiniCardButton("Share", onClick = onShare)
                if (artifact.mediaType == TaskMediaType.IMAGE) {
                    MiniCardButton("More", onClick = { showCardMoreMenu = true })
                } else {
                    MiniCardButton("Info", onClick = onInfo)
                }
            }
            DropdownMenu(
                expanded = showCardMoreMenu,
                onDismissRequest = { showCardMoreMenu = false },
                modifier = Modifier.background(ClayColors.SurfaceWhite)
            ) {
                DropdownMenuItem(
                    text = {
                        Text(
                            if (isFavToggle) "Remove from Favorites" else "Add to Favorites",
                            color = TasksUiTokens.TextPrimary
                        )
                    },
                    onClick = {
                        isFavToggle = ImageFavoritesStore.toggle(artCtx, artifact.localPath)
                        showCardMoreMenu = false
                    }
                )
                DropdownMenuItem(
                    text = { Text("Image info", color = TasksUiTokens.TextPrimary) },
                    onClick = {
                        showCardMoreMenu = false
                        onInfo()
                    }
                )
            }
        }
    }
}

@Composable
private fun MiniCardButton(label: String, onClick: () -> Unit) {
    Text(
        text = label,
        style = MaterialTheme.typography.labelSmall,
        color = ClayColors.AccentBlue,
        fontWeight = FontWeight.Bold,
        modifier = Modifier
            .clip(RoundedCornerShape(10.dp))
            .background(ClayColors.SurfaceWhite)
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 5.dp)
    )
}

@Composable
private fun ModeTile(
    iconRes: Int,
    label: String,
    bg: Color,
    border: Color,
    iconTint: Color,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    Row(
        modifier = modifier
            .clip(RoundedCornerShape(14.dp))
            .background(bg)
            .border(1.dp, border, RoundedCornerShape(14.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 6.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp, Alignment.CenterHorizontally)
    ) {
        Icon(
            painter = painterResource(id = iconRes),
            contentDescription = label,
            tint = iconTint,
            modifier = Modifier.size(15.dp)
        )
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = ClayColors.TextDark,
            fontWeight = FontWeight.Bold,
            maxLines = 1,
            overflow = TextOverflow.Clip
        )
    }
}

private fun loadTaskAttachmentChecked(
    context: android.content.Context,
    uri: Uri,
    forceImage: Boolean
): Pair<ChatAttachment?, String?> {
    return runCatching {
        val resolver = context.contentResolver
        val mime = resolver.getType(uri) ?: if (forceImage) "image/jpeg" else "application/octet-stream"
        val displayName = runCatching {
            resolver.query(uri, arrayOf(android.provider.OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
                if (c.moveToFirst()) c.getString(0) else null
            }
        }.getOrNull() ?: "file_${System.currentTimeMillis()}"

        val dir = File(context.cacheDir, "task_attachments").apply { mkdirs() }
        val localFile = File(dir, "${System.currentTimeMillis()}_${displayName.replace(Regex("[^a-zA-Z0-9._-]"), "_")}")
        resolver.openInputStream(uri)?.use { input ->
            localFile.outputStream().use { output -> input.copyTo(output) }
        } ?: return null to "Could not read \"$displayName\"."

        val isImg = forceImage || mime.startsWith("image/")
        val validationError = com.venomai.free.ui.components.VenomCodeAttachmentValidator.validate(
            displayName = displayName,
            mimeType = mime,
            sizeBytes = localFile.length(),
            isImage = isImg
        )
        if (validationError != null) {
            runCatching { localFile.delete() }
            return null to validationError
        }

        val b64 = if (isImg && localFile.length() <= 6 * 1024 * 1024) {
            android.util.Base64.encodeToString(localFile.readBytes(), android.util.Base64.NO_WRAP)
        } else {
            ""
        }

        ChatAttachment(
            displayName = displayName,
            mimeType = mime,
            base64Data = b64,
            isImage = isImg,
            localFilePath = localFile.absolutePath
        ) to null
    }.getOrElse { err ->
        null to (err.localizedMessage?.take(100) ?: "Could not load selected file.")
    }
}

private fun loadTaskAttachmentFromUri(
    context: android.content.Context,
    uri: Uri,
    forceImage: Boolean
): ChatAttachment? = loadTaskAttachmentChecked(context, uri, forceImage).first


private sealed class TaskDisplayEntry(val key: String) {
    data class SingleMessage(val message: TaskChatMessage) : TaskDisplayEntry("msg_${message.id}")
    data class TimelineGroup(val groupKey: String, val steps: List<TaskChatMessage>) : TaskDisplayEntry(groupKey)
}

private fun groupTaskTimelineEntries(messages: List<TaskChatMessage>): List<TaskDisplayEntry> {
    val out = mutableListOf<TaskDisplayEntry>()
    val pendingTools = mutableListOf<TaskChatMessage>()
    fun flushTools() {
        if (pendingTools.isNotEmpty()) {
            out += TaskDisplayEntry.TimelineGroup(
                groupKey = "tl_${pendingTools.first().id}",
                steps = pendingTools.toList()
            )
            pendingTools.clear()
        }
    }
    for (msg in messages) {
        if (msg.role == TaskMessageRole.TOOL) {
            pendingTools += msg
        } else {
            flushTools()
            out += TaskDisplayEntry.SingleMessage(msg)
        }
    }
    flushTools()
    return out
}

@Composable
private fun TaskHighContrastErrorCard(
    parsed: com.venomai.free.taskagent.ParsedAgyError,
    onStartFreshSession: () -> Unit,
    onCopyDetails: (String) -> Unit
) {
    val isDark = VenomColors.isDarkMode
    val cardBg = if (isDark) Color(0xFF2A1216) else Color(0xFFFFF1F2)
    val cardBorder = if (isDark) Color(0xFFFB7185) else Color(0xFFE11D48)
    val titleColor = if (isDark) Color(0xFFFFE4E6) else Color(0xFF881337)
    val bodyColor = if (isDark) Color(0xFFFFE4E6) else Color(0xFF1F2937)
    val detailsBg = if (isDark) Color(0xFF1B0A0D) else Color(0xFFFFE4E6)
    val detailsText = if (isDark) Color(0xFFFDA4AF) else Color(0xFF374151)
    val actionBg = if (isDark) Color(0xFFFB7185) else Color(0xFFE11D48)
    val actionText = if (isDark) Color(0xFF2A1216) else Color.White

    val clipboard = LocalClipboardManager.current
    var showDetails by remember(parsed.rawDetails) { mutableStateOf(false) }
    var copied by remember(parsed.rawDetails) { mutableStateOf(false) }
    LaunchedEffect(copied) {
        if (copied) {
            kotlinx.coroutines.delay(1500L)
            copied = false
        }
    }

    val shape = RoundedCornerShape(16.dp)
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(cardBg)
            .border(1.dp, cardBorder, shape)
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Icon(
                painter = painterResource(id = R.drawable.ic_error),
                contentDescription = parsed.title,
                tint = cardBorder,
                modifier = Modifier.size(18.dp)
            )
            Text(
                text = parsed.title,
                color = titleColor,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
        }

        Text(
            text = parsed.summary,
            color = bodyColor,
            style = MaterialTheme.typography.bodyMedium.copy(fontSize = 14.sp, lineHeight = 20.sp)
        )

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            if (parsed.isSafetyBlocked || parsed.shouldResetSession) {
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(10.dp))
                        .background(actionBg)
                        .clickable(onClick = onStartFreshSession)
                        .padding(horizontal = 12.dp, vertical = 7.dp)
                ) {
                    Text(
                        text = "Start Fresh Session",
                        color = actionText,
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        softWrap = false
                    )
                }
            }
            if (parsed.rawDetails.isNotBlank()) {
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(10.dp))
                        .border(1.dp, cardBorder.copy(alpha = 0.65f), RoundedCornerShape(10.dp))
                        .clickable { showDetails = !showDetails }
                        .padding(horizontal = 10.dp, vertical = 6.dp)
                ) {
                    Text(
                        text = if (showDetails) "Hide Details" else "Details",
                        color = titleColor,
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Medium,
                        maxLines = 1,
                        softWrap = false
                    )
                }
                Box(
                    modifier = Modifier
                        .size(30.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .border(1.dp, cardBorder.copy(alpha = 0.45f), RoundedCornerShape(8.dp))
                        .clickable {
                            clipboard.setText(AnnotatedString(parsed.rawDetails))
                            copied = true
                            onCopyDetails(parsed.rawDetails)
                        },
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        painter = painterResource(id = if (copied) R.drawable.ic_check else R.drawable.ic_copy),
                        contentDescription = if (copied) "Copied" else "Copy raw error",
                        tint = if (copied) Color(0xFF10B981) else titleColor,
                        modifier = Modifier.size(14.dp)
                    )
                }
            }
        }

        AnimatedVisibility(visible = showDetails && parsed.rawDetails.isNotBlank()) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 170.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(detailsBg)
                    .border(0.6.dp, cardBorder.copy(alpha = 0.4f), RoundedCornerShape(10.dp))
                    .verticalScroll(rememberScrollState())
                    .horizontalScroll(rememberScrollState())
                    .padding(10.dp)
            ) {
                Text(
                    text = parsed.rawDetails,
                    color = detailsText,
                    fontSize = 11.sp,
                    lineHeight = 15.sp,
                    fontFamily = FontFamily.Monospace
                )
            }
        }
    }
}

private fun buildTaskAgentProgressState(
    cardId: String,
    steps: List<TaskChatMessage>,
    isRunning: Boolean,
    activeStepLabel: String?,
    liveWorkSteps: List<com.venomai.free.taskagent.LiveWorkStep>,
    runStartMs: Long?
): AgentProgressCardState {
    val actions = mutableListOf<AgentActionLog>()
    val checklist = mutableListOf<AgentChecklistStep>()

    var prevTs: Long? = runStartMs
    steps.forEach { msg ->
        val rawTitle = msg.toolName?.takeIf { it.isNotBlank() }
            ?: msg.text.lineSequence().firstOrNull()?.trim().orEmpty().ifBlank { "task_step" }
        val kind = AgentProgressUtils.classifyToolAction(rawTitle)
        val status = if (msg.isError) AgentStepStatus.FAILED else AgentStepStatus.DONE
        val previousTs = prevTs
        val elapsed = if (previousTs != null && msg.timestampMs > previousTs) msg.timestampMs - previousTs else 0L
        prevTs = msg.timestampMs
        actions += AgentActionLog(
            id = "msg_${msg.id}",
            kind = kind,
            title = rawTitle.take(80),
            detail = AgentProgressUtils.truncateDetail(msg.text),
            elapsedMs = elapsed,
            status = status
        )
        checklist += AgentChecklistStep(
            id = "step_msg_${msg.id}",
            label = AgentProgressUtils.humanizeToolLabel(rawTitle),
            status = status
        )
    }

    liveWorkSteps.forEachIndexed { idx, ls ->
        val kind = when (ls.icon.lowercase(Locale.US)) {
            "think" -> AgentActionKind.THOUGHT
            "read", "file" -> AgentActionKind.EXPLORED
            "edit" -> AgentActionKind.EDITED
            "cmd" -> AgentActionKind.RAN
            "search" -> AgentActionKind.SEARCHED
            else -> AgentProgressUtils.classifyToolAction(ls.title)
        }
        val status = when {
            ls.icon.equals("error", ignoreCase = true) -> AgentStepStatus.FAILED
            isRunning && idx == liveWorkSteps.lastIndex -> AgentStepStatus.ACTIVE
            else -> AgentStepStatus.DONE
        }
        val previousTs = prevTs
        val elapsed = if (previousTs != null && ls.timestampMs > previousTs) ls.timestampMs - previousTs else 0L
        prevTs = ls.timestampMs
        actions += AgentActionLog(
            id = "live_${ls.id}",
            kind = kind,
            title = ls.title.ifBlank { "Working..." }.take(80),
            detail = AgentProgressUtils.truncateDetail(ls.detail),
            elapsedMs = elapsed,
            status = status
        )
        checklist += AgentChecklistStep(
            id = "step_live_${ls.id}",
            label = ls.title.ifBlank { "Working..." },
            status = status
        )
    }

    val allTimestamps = buildList {
        runStartMs?.let { add(it) }
        steps.forEach { add(it.timestampMs) }
        liveWorkSteps.forEach { add(it.timestampMs) }
    }
    val totalThoughtMs = when {
        isRunning && runStartMs != null -> (System.currentTimeMillis() - runStartMs).coerceAtLeast(0L)
        allTimestamps.size >= 2 -> (allTimestamps.max() - allTimestamps.min()).coerceAtLeast(0L)
        else -> 0L
    }

    val hasError = checklist.any { it.status == AgentStepStatus.FAILED }
    val statusLine = when {
        isRunning -> activeStepLabel?.takeIf { it.isNotBlank() }
            ?: liveWorkSteps.lastOrNull()?.title?.takeIf { it.isNotBlank() }
            ?: "Working..."
        hasError -> "Completed with errors"
        else -> "Done"
    }
    val summary = checklist.take(8).joinToString(" • ") { it.label }
        .let { if (checklist.size > 8) "$it (+${checklist.size - 8} more)" else it }

    return AgentProgressCardState(
        messageId = cardId,
        isRunning = isRunning,
        activeStatusLine = statusLine,
        totalThoughtMs = totalThoughtMs,
        thoughtSummary = summary,
        actions = actions,
        steps = checklist
    )
}

@Composable
private fun TaskAgentActiveActionsRow(
    onDetails: () -> Unit,
    onStop: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .clip(RoundedCornerShape(8.dp))
                .background(ClayColors.SurfaceSoft)
                .border(0.6.dp, VenomColors.GlassBorderSubtle, RoundedCornerShape(8.dp))
                .clickable(onClick = onDetails)
                .padding(horizontal = 10.dp, vertical = 5.dp)
        ) {
            Text(
                text = "Terminal",
                color = VenomColors.TextSecondary,
                fontSize = 11.sp,
                fontFamily = FontFamily.Monospace,
                fontWeight = FontWeight.Medium,
                maxLines = 1
            )
        }
        Box(
            modifier = Modifier
                .clip(RoundedCornerShape(8.dp))
                .background(Color(0x33EF4444))
                .border(0.6.dp, Color(0x88EF4444), RoundedCornerShape(8.dp))
                .clickable(onClick = onStop)
                .padding(horizontal = 10.dp, vertical = 5.dp)
        ) {
            Text(
                text = "Stop",
                color = Color(0xFFFCA5A5),
                fontSize = 11.sp,
                fontFamily = FontFamily.Monospace,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1
            )
        }
    }
}

@Composable
private fun GeminiThinkingTimelineCard(
    steps: List<TaskChatMessage>,
    isRunning: Boolean,
    activeStepLabel: String?,
    liveWorkSteps: List<com.venomai.free.taskagent.LiveWorkStep> = emptyList(),
    modelLabel: String? = null,
    onStop: (() -> Unit)? = null,
    onDetails: (() -> Unit)? = null
) {
    val context = LocalContext.current
    val animationsEnabled = remember(context) {
        runCatching {
            Settings.Global.getFloat(
                context.contentResolver,
                Settings.Global.ANIMATOR_DURATION_SCALE,
                1f
            ) > 0f
        }.getOrDefault(true)
    }

    var userToggled by remember { mutableStateOf<Boolean?>(null) }
    val expanded = userToggled ?: false
    var elapsedSec by remember(isRunning) { mutableStateOf(0) }
    LaunchedEffect(isRunning) {
        if (isRunning) {
            elapsedSec = 0
            while (true) {
                kotlinx.coroutines.delay(1000L)
                elapsedSec++
            }
        }
    }
    val elapsedText = String.format(Locale.US, "%02d:%02d", elapsedSec / 60, elapsedSec % 60)

    // Slide-up + fade entrance (240ms)
    var entered by remember { mutableStateOf(!animationsEnabled) }
    LaunchedEffect(Unit) { entered = true }
    val enterAlpha by animateFloatAsState(
        targetValue = if (entered) 1f else 0f,
        animationSpec = tween(durationMillis = if (animationsEnabled) 240 else 0, easing = FastOutSlowInEasing),
        label = "cardEnterAlpha"
    )
    val enterOffsetY by animateFloatAsState(
        targetValue = if (entered) 0f else 24f,
        animationSpec = tween(durationMillis = if (animationsEnabled) 240 else 0, easing = FastOutSlowInEasing),
        label = "cardEnterY"
    )

    val latestLive = liveWorkSteps.lastOrNull()
    val currentStepName = remember(latestLive) {
        latestLive?.title?.trim()?.takeIf { it.isNotBlank() }
    }
    val hasError = !isRunning && (steps.any { it.isError } || liveWorkSteps.any { it.icon == "error" })
    val totalSteps = (steps.size + liveWorkSteps.size).coerceAtLeast(1)
    // Raw status text kept UNMODIFIED — zero string parsing
    val primaryLineText = when {
        isRunning -> activeStepLabel?.takeIf { it.isNotBlank() }
            ?: latestLive?.let { st -> if (st.detail.isNotBlank()) "${st.title}: ${st.detail}" else st.title }
            ?: "Working with Antigravity CLI..."
        hasError -> steps.lastOrNull { it.isError }?.text?.takeIf { it.isNotBlank() }
            ?: "Task stopped with error"
        totalSteps == 1 -> "Completed 1 step"
        else -> "Completed $totalSteps steps"
    }

    // Completed check pop scale
    val completePopScale by animateFloatAsState(
        targetValue = if (!isRunning && !hasError) 1f else 0.85f,
        animationSpec = tween(durationMillis = if (animationsEnabled) 220 else 0, easing = FastOutSlowInEasing),
        label = "completePop"
    )

    // Infinite animations ONLY live while isRunning && animationsEnabled
    val infTransition = if (isRunning && animationsEnabled) {
        rememberInfiniteTransition(label = "miniTerminalAnim")
    } else null

    val ringAngle by (infTransition?.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1600, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "glowRingAngle"
    ) ?: remember { mutableStateOf(0f) })

    val cursorAlpha by (infTransition?.animateFloat(
        initialValue = 1f,
        targetValue = 0.15f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 550, easing = LinearEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "cursorBlink"
    ) ?: remember { mutableStateOf(1f) })

    val shimmerFrac by (infTransition?.animateFloat(
        initialValue = -0.35f,
        targetValue = 1.35f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1500, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "bottomShimmer"
    ) ?: remember { mutableStateOf(0.5f) })

    val stopInteraction = remember { MutableInteractionSource() }
    val stopPressed by stopInteraction.collectIsPressedAsState()
    val stopScale by animateFloatAsState(
        targetValue = if (stopPressed) 0.96f else 1f,
        animationSpec = tween(durationMillis = 100),
        label = "stopPressScale"
    )

    val semanticSummary = when {
        isRunning -> "Antigravity running, $primaryLineText"
        hasError -> "Antigravity error, $primaryLineText"
        else -> "Antigravity completed, $primaryLineText"
    }

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 2.dp)
            .graphicsLayer {
                alpha = enterAlpha
                translationY = enterOffsetY
            }
            .clip(RoundedCornerShape(18.dp))
            .background(TasksUiTokens.GlassAlpha6)
            .border(1.dp, TasksUiTokens.BorderSubtle, RoundedCornerShape(18.dp))
            .animateContentSize(
                animationSpec = tween(
                    durationMillis = if (animationsEnabled) 220 else 0,
                    easing = FastOutSlowInEasing
                )
            )
            .semantics { contentDescription = semanticSummary }
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            // Main compact mini-terminal row (~60–72dp)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 60.dp)
                    .clickable { userToggled = !expanded }
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                // LEFT: 32dp circular glass badge + rotating blue glow arc ring (or check/error)
                Box(
                    modifier = Modifier.size(32.dp),
                    contentAlignment = Alignment.Center
                ) {
                    if (isRunning) {
                        Canvas(modifier = Modifier.fillMaxSize()) {
                            val strokePx = 2.dp.toPx()
                            rotate(degrees = ringAngle) {
                                drawArc(
                                    brush = Brush.sweepGradient(
                                        colors = listOf(
                                            Color.Transparent,
                                            Color(0x5560A5FA),
                                            TasksUiTokens.AccentSubtle,
                                            Color(0xCC93C5FD)
                                        )
                                    ),
                                    startAngle = 0f,
                                    sweepAngle = 270f,
                                    useCenter = false,
                                    style = Stroke(width = strokePx, cap = StrokeCap.Round)
                                )
                            }
                        }
                        Box(
                            modifier = Modifier
                                .size(26.dp)
                                .clip(CircleShape)
                                .background(VenomColors.GlassFillStrong),
                            contentAlignment = Alignment.Center
                        ) {
                            // Crisp ">_" terminal vector glyph
                            Canvas(modifier = Modifier.size(13.dp)) {
                                val w = size.width
                                val h = size.height
                                val p = Path().apply {
                                    moveTo(w * 0.16f, h * 0.24f)
                                    lineTo(w * 0.46f, h * 0.50f)
                                    lineTo(w * 0.16f, h * 0.76f)
                                }
                                drawPath(
                                    path = p,
                                    color = TasksUiTokens.TextPrimary,
                                    style = Stroke(width = 1.7.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
                                )
                                drawLine(
                                    color = TasksUiTokens.AccentSubtle,
                                    start = Offset(w * 0.54f, h * 0.76f),
                                    end = Offset(w * 0.86f, h * 0.76f),
                                    strokeWidth = 1.7.dp.toPx(),
                                    cap = StrokeCap.Round
                                )
                            }
                        }
                    } else if (hasError) {
                        Box(
                            modifier = Modifier
                                .size(28.dp)
                                .clip(CircleShape)
                                .background(Color(0x22EF4444))
                                .border(1.dp, Color(0x55F87171), CircleShape),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                painter = painterResource(id = R.drawable.ic_error),
                                contentDescription = "Error",
                                tint = TasksUiTokens.ErrorRed,
                                modifier = Modifier.size(14.dp)
                            )
                        }
                    } else {
                        Box(
                            modifier = Modifier
                                .size(28.dp)
                                .scale(completePopScale)
                                .clip(CircleShape)
                                .background(Color(0x1E10B981))
                                .border(1.dp, Color(0x5534D399), CircleShape),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                painter = painterResource(id = R.drawable.ic_check),
                                contentDescription = "Completed",
                                tint = TasksUiTokens.SuccessGreen,
                                modifier = Modifier.size(14.dp)
                            )
                        }
                    }
                }

                // MIDDLE: Line 1 (raw mono status + blinking cursor) & Line 2 (real model chip + current step)
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Crossfade(
                        targetState = primaryLineText,
                        animationSpec = tween(durationMillis = if (animationsEnabled) 200 else 0),
                        label = "statusCrossfade"
                    ) { shownText ->
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = shownText,
                                style = MaterialTheme.typography.bodySmall.copy(
                                    fontFamily = FontFamily.Monospace,
                                    fontSize = 13.sp,
                                    lineHeight = 18.sp
                                ),
                                color = if (hasError) TasksUiTokens.ErrorRed else TasksUiTokens.TextPrimary,
                                fontWeight = FontWeight.Medium,
                                maxLines = if (expanded) Int.MAX_VALUE else 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f, fill = false)
                            )
                            if (isRunning) {
                                Spacer(modifier = Modifier.width(3.dp))
                                Box(
                                    modifier = Modifier
                                        .width(2.dp)
                                        .height(14.dp)
                                        .alpha(cursorAlpha)
                                        .clip(RoundedCornerShape(1.dp))
                                        .background(TasksUiTokens.AccentSubtle)
                                )
                            }
                        }
                    }

                    // Line 2: Only render when real separate modelLabel or currentStepName exists
                    val hasModel = isRunning && !modelLabel.isNullOrBlank()
                    val hasStep = isRunning && !currentStepName.isNullOrBlank()
                    if (hasModel || hasStep) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            if (hasModel) {
                                Box(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(6.dp))
                                        .background(VenomColors.GlassFillStrong)
                                        .border(1.dp, VenomColors.GlassBorderSubtle, RoundedCornerShape(6.dp))
                                        .padding(horizontal = 6.dp, vertical = 1.dp)
                                ) {
                                    Text(
                                        text = modelLabel.orEmpty(),
                                        style = MaterialTheme.typography.labelSmall.copy(
                                            fontFamily = FontFamily.Monospace,
                                            fontSize = 10.sp
                                        ),
                                        color = TasksUiTokens.TextSecondary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                            if (hasStep) {
                                Text(
                                    text = currentStepName.orEmpty(),
                                    style = MaterialTheme.typography.labelSmall.copy(
                                        fontFamily = FontFamily.Monospace,
                                        fontSize = 11.sp
                                    ),
                                    color = TasksUiTokens.TextSecondary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f, fill = false)
                                )
                            }
                        }
                    }
                }

                // RIGHT: Compact tonal Stop pill (32dp) + Details circular glass button (36dp)
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    if (isRunning) {
                        Box(
                            modifier = Modifier
                                .height(32.dp)
                                .scale(stopScale)
                                .clip(RoundedCornerShape(16.dp))
                                .background(Color(0x24EF4444))
                                .border(1.dp, Color(0x44F87171), RoundedCornerShape(16.dp))
                                .clickable(
                                    interactionSource = stopInteraction,
                                    indication = null,
                                    onClick = {
                                        if (onStop != null) onStop()
                                        else com.venomai.free.taskagent.TaskAgentRuntimeBridge.orchestrator?.stopActiveTask()
                                    }
                                )
                                .padding(horizontal = 11.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = "Stop",
                                style = MaterialTheme.typography.labelSmall,
                                color = TasksUiTokens.ErrorRed,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1
                            )
                        }
                    }
                    Box(
                        modifier = Modifier
                            .size(36.dp)
                            .clip(CircleShape)
                            .background(VenomColors.GlassFillStrong)
                            .border(1.dp, TasksUiTokens.BorderSubtle, CircleShape)
                            .clickable {
                                if (onDetails != null && !isRunning) onDetails()
                                else userToggled = !expanded
                            },
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            painter = painterResource(id = R.drawable.ic_info),
                            contentDescription = "Details",
                            tint = TasksUiTokens.TextSecondary,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                }
            }

            // Expanded view: Live elapsed timer (hidden in main row!) + real timeline steps
            AnimatedVisibility(visible = expanded) {
                GeminiThinkingExpandedBody(
                    steps = steps,
                    isRunning = isRunning,
                    activeStepLabel = activeStepLabel,
                    liveWorkSteps = liveWorkSteps,
                    elapsedText = elapsedText,
                    totalSteps = totalSteps,
                    onDetails = onDetails
                )
            }
        }

        // BOTTOM: 2dp indeterminate blue shimmer line (clipped inside 18dp card corners, NO fake percent)
        if (isRunning) {
            Canvas(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .height(2.dp)
            ) {
                val w = size.width
                val bandW = w * 0.36f
                val startX = (w * shimmerFrac) - bandW * 0.5f
                drawRect(color = Color(0x14FFFFFF))
                drawRect(
                    brush = Brush.horizontalGradient(
                        colors = listOf(
                            Color.Transparent,
                            Color(0x9960A5FA),
                            TasksUiTokens.AccentSubtle,
                            Color(0x9960A5FA),
                            Color.Transparent
                        ),
                        startX = startX,
                        endX = startX + bandW
                    ),
                    topLeft = Offset(startX, 0f),
                    size = Size(bandW, size.height)
                )
            }
        }
    }
}

@Composable
private fun GeminiThinkingExpandedBody(
    steps: List<TaskChatMessage>,
    isRunning: Boolean,
    activeStepLabel: String?,
    liveWorkSteps: List<com.venomai.free.taskagent.LiveWorkStep>,
    elapsedText: String,
    totalSteps: Int,
    onDetails: (() -> Unit)?
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 12.dp, top = 0.dp, end = 12.dp, bottom = 10.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        HorizontalDivider(color = VenomColors.GlassBorderSubtle)
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = if (isRunning) "Elapsed $elapsedText" else "$totalSteps step${if (totalSteps == 1) "" else "s"}",
                style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace, fontSize = 11.sp),
                color = TasksUiTokens.TextMuted
            )
            if (onDetails != null) {
                Text(
                    text = "Open console",
                    style = MaterialTheme.typography.labelSmall,
                    color = TasksUiTokens.AccentSubtle,
                    fontWeight = FontWeight.Medium,
                    modifier = Modifier.clickable(onClick = onDetails)
                )
            }
        }
        steps.forEachIndexed { idx, step ->
            val isLastItem = idx == steps.lastIndex && !isRunning && liveWorkSteps.isEmpty()
            val isHighlight = !isRunning && idx == steps.lastIndex
            GeminiTimelineRow(
                label = formatFriendlyTimelineStep(step),
                iconType = step.toolName ?: "cmd",
                isActive = false,
                isHighlight = isHighlight,
                isError = step.isError,
                showConnectorBelow = !isLastItem
            )
        }
        liveWorkSteps.forEachIndexed { idx, ls ->
            val isLastLive = idx == liveWorkSteps.lastIndex
            val displayLine = if (ls.detail.isNotBlank() && !ls.title.contains(ls.detail)) "${ls.title} — ${ls.detail}" else ls.title
            GeminiTimelineRow(
                label = displayLine,
                iconType = ls.icon,
                isActive = isRunning && isLastLive,
                isHighlight = isLastLive,
                isError = ls.icon == "error",
                showConnectorBelow = !isLastLive
            )
        }
        if (isRunning && liveWorkSteps.isEmpty() && !activeStepLabel.isNullOrBlank()) {
            GeminiTimelineRow(
                label = activeStepLabel,
                iconType = "think",
                isActive = true,
                isHighlight = true,
                isError = false,
                showConnectorBelow = false
            )
        }
    }
}

@Composable
private fun GeminiStepVectorIcon(
    iconType: String,
    tint: Color,
    modifier: Modifier = Modifier
) {
    val kind = iconType.lowercase()
    Canvas(modifier = modifier.size(16.dp)) {
        val w = size.width
        val h = size.height
        val stroke = Stroke(width = 1.5.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
        when {
            kind in setOf("search", "read", "list_dir") -> {
                // Magnifying glass / scan icon
                drawCircle(color = tint, radius = w * 0.28f, center = Offset(w * 0.42f, h * 0.42f), style = stroke)
                drawLine(color = tint, start = Offset(w * 0.64f, h * 0.64f), end = Offset(w * 0.88f, h * 0.88f), strokeWidth = 1.6.dp.toPx(), cap = StrokeCap.Round)
            }
            kind in setOf("file", "write_file", "edit", "edit_file") -> {
                // Document / code file icon
                drawRoundRect(
                    color = tint,
                    topLeft = Offset(w * 0.18f, h * 0.10f),
                    size = Size(w * 0.64f, h * 0.80f),
                    cornerRadius = CornerRadius(2.dp.toPx(), 2.dp.toPx()),
                    style = stroke
                )
                drawLine(color = tint, start = Offset(w * 0.34f, h * 0.42f), end = Offset(w * 0.66f, h * 0.42f), strokeWidth = 1.3.dp.toPx(), cap = StrokeCap.Round)
                drawLine(color = tint, start = Offset(w * 0.34f, h * 0.62f), end = Offset(w * 0.58f, h * 0.62f), strokeWidth = 1.3.dp.toPx(), cap = StrokeCap.Round)
            }
            kind == "error" -> {
                drawCircle(color = tint, radius = w * 0.40f, center = Offset(w * 0.5f, h * 0.5f), style = stroke)
                drawLine(color = tint, start = Offset(w * 0.5f, h * 0.28f), end = Offset(w * 0.5f, h * 0.55f), strokeWidth = 1.6.dp.toPx(), cap = StrokeCap.Round)
                drawCircle(color = tint, radius = 1.dp.toPx(), center = Offset(w * 0.5f, h * 0.72f))
            }
            kind == "ok" -> {
                val p = Path().apply {
                    moveTo(w * 0.20f, h * 0.52f)
                    lineTo(w * 0.42f, h * 0.74f)
                    lineTo(w * 0.82f, h * 0.28f)
                }
                drawPath(path = p, color = tint, style = stroke)
            }
            kind == "think" -> {
                // Sparkle / thought node
                drawCircle(color = tint, radius = w * 0.20f, center = Offset(w * 0.5f, h * 0.5f), style = stroke)
                drawLine(color = tint, start = Offset(w * 0.5f, h * 0.10f), end = Offset(w * 0.5f, h * 0.24f), strokeWidth = 1.4.dp.toPx(), cap = StrokeCap.Round)
                drawLine(color = tint, start = Offset(w * 0.5f, h * 0.76f), end = Offset(w * 0.5f, h * 0.90f), strokeWidth = 1.4.dp.toPx(), cap = StrokeCap.Round)
                drawLine(color = tint, start = Offset(w * 0.10f, h * 0.5f), end = Offset(w * 0.24f, h * 0.5f), strokeWidth = 1.4.dp.toPx(), cap = StrokeCap.Round)
                drawLine(color = tint, start = Offset(w * 0.76f, h * 0.5f), end = Offset(w * 0.90f, h * 0.5f), strokeWidth = 1.4.dp.toPx(), cap = StrokeCap.Round)
            }
            else -> {
                // Terminal prompt >_
                val p = Path().apply {
                    moveTo(w * 0.18f, h * 0.28f)
                    lineTo(w * 0.44f, h * 0.50f)
                    lineTo(w * 0.18f, h * 0.72f)
                }
                drawPath(path = p, color = tint, style = stroke)
                drawLine(color = tint, start = Offset(w * 0.52f, h * 0.72f), end = Offset(w * 0.84f, h * 0.72f), strokeWidth = 1.5.dp.toPx(), cap = StrokeCap.Round)
            }
        }
    }
}

@Composable
private fun GeminiTimelineRow(
    label: String,
    iconType: String = "cmd",
    isActive: Boolean,
    isHighlight: Boolean,
    isError: Boolean,
    showConnectorBelow: Boolean
) {
    val tint = when {
        isError -> VenomColors.CrimsonAccent
        isActive || isHighlight -> ClayColors.TextDark
        else -> ClayColors.TextMuted.copy(alpha = 0.65f)
    }
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.Top,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier.width(24.dp)
        ) {
            Box(
                modifier = Modifier.size(20.dp),
                contentAlignment = Alignment.Center
            ) {
                GeminiStepVectorIcon(iconType = iconType, tint = tint)
            }
            if (showConnectorBelow) {
                Box(
                    modifier = Modifier
                        .padding(vertical = 2.dp)
                        .width(1.5.dp)
                        .height(16.dp)
                        .background(ClayColors.TextMuted.copy(alpha = 0.22f))
                )
            }
        }

        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall,
            color = when {
                isError -> VenomColors.CrimsonAccent
                isActive || isHighlight -> ClayColors.TextDark
                else -> ClayColors.TextMuted.copy(alpha = 0.78f)
            },
            fontWeight = if (isActive || isHighlight) FontWeight.Medium else FontWeight.Normal,
            maxLines = 2,
            overflow = TextOverflow.Clip,
            modifier = Modifier
                .weight(1f)
                .padding(bottom = if (showConnectorBelow) 8.dp else 2.dp)
        )
    }
}

private fun formatFriendlyTimelineStep(step: TaskChatMessage): String {
    val cleanMsg = step.text.trim()
    if (cleanMsg.isNotBlank()) return cleanMsg
    return when (step.toolName) {
        "write_file" -> "Created file in Linux sandbox"
        "edit_file" -> "Updated file in-place"
        "create_pdf" -> "Built formatted PDF document"
        "create_rtf" -> "Created Word-compatible RTF"
        "html_to_pdf" -> "Converted HTML to PDF"
        "zip_path" -> "Packed files into ZIP archive"
        "run_shell" -> "Executed Linux sandbox command"
        else -> "Completed ${step.toolName ?: "sandbox"} step"
    }
}


@Composable
private fun PremiumMarkdownText(
    markdown: String,
    textColor: Color
) {
    val blocks = remember(markdown) { parseMarkdownBlocks(markdown) }
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        blocks.forEach { block ->
            if (block.isCode) {
                val cbClip = LocalClipboardManager.current
                var copiedRecently by remember(block.content) { mutableStateOf(false) }
                LaunchedEffect(copiedRecently) {
                    if (copiedRecently) {
                        kotlinx.coroutines.delay(1500L)
                        copiedRecently = false
                    }
                }
                val isDark = VenomColors.isDarkMode
                val codeBg = if (isDark) Color(0xFF070A10) else ClayColors.SurfaceSoft
                val codeHeaderBg = if (isDark) Color(0x0DFFFFFF) else Color(0x0A0F172A)
                val highlighted = remember(block.content, isDark) { highlightCodeSyntax(block.content, isDark) }
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(codeBg)
                        .border(1.dp, TasksUiTokens.BorderSubtle, RoundedCornerShape(14.dp))
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(codeHeaderBg)
                            .padding(horizontal = 12.dp, vertical = 6.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "CODE",
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontSize = 10.sp,
                                letterSpacing = 0.8.sp,
                                fontFamily = FontFamily.Monospace
                            ),
                            color = TasksUiTokens.TextMuted,
                            fontWeight = FontWeight.Medium
                        )
                        Text(
                            text = if (copiedRecently) "Copied" else "Copy",
                            style = MaterialTheme.typography.labelSmall,
                            color = if (copiedRecently) TasksUiTokens.SuccessGreen else TasksUiTokens.AccentSubtle,
                            fontWeight = FontWeight.Medium,
                            modifier = Modifier.clickable {
                                cbClip.setText(AnnotatedString(block.content))
                                copiedRecently = true
                            }
                        )
                    }
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState())
                            .padding(horizontal = 12.dp, vertical = 10.dp)
                    ) {
                        Text(
                            text = highlighted,
                            style = MaterialTheme.typography.bodySmall.copy(
                                fontFamily = FontFamily.Monospace,
                                lineHeight = 19.sp
                            ),
                            color = VenomColors.TextPrimary
                        )
                    }
                }
            } else {
                val annotated = remember(block.content, textColor) {
                    renderInlineMarkdown(block.content, textColor)
                }
                Text(
                    text = annotated,
                    style = MaterialTheme.typography.bodyMedium,
                    lineHeight = 21.sp,
                    color = textColor
                )
            }
        }
    }
}

private data class MdBlock(val content: String, val isCode: Boolean)

private fun parseMarkdownBlocks(raw: String): List<MdBlock> {
    val result = mutableListOf<MdBlock>()
    val lines = raw.lines()
    val buf = StringBuilder()
    var inCode = false
    fun flush(asCode: Boolean) {
        val text = buf.toString().trimEnd()
        if (text.isNotBlank()) result += MdBlock(text, asCode)
        buf.clear()
    }
    for (line in lines) {
        if (line.trimStart().startsWith("```")) {
            flush(inCode)
            inCode = !inCode
        } else {
            if (buf.isNotEmpty()) buf.append('\n')
            buf.append(line)
        }
    }
    flush(inCode)
    return if (result.isEmpty()) listOf(MdBlock(raw, false)) else result
}

private fun renderInlineMarkdown(text: String, baseColor: Color) = buildAnnotatedString {
    val lines = text.lines()
    lines.forEachIndexed { lineIdx, rawLine ->
        val trimmed = rawLine.trimStart()
        when {
            trimmed.startsWith("### ") -> {
                withStyle(SpanStyle(fontWeight = FontWeight.Bold, fontSize = 15.sp, color = baseColor)) {
                    appendInlineSpans(trimmed.removePrefix("### "), baseColor)
                }
            }
            trimmed.startsWith("## ") -> {
                withStyle(SpanStyle(fontWeight = FontWeight.Bold, fontSize = 16.sp, color = baseColor)) {
                    appendInlineSpans(trimmed.removePrefix("## "), baseColor)
                }
            }
            trimmed.startsWith("# ") -> {
                withStyle(SpanStyle(fontWeight = FontWeight.ExtraBold, fontSize = 17.sp, color = baseColor)) {
                    appendInlineSpans(trimmed.removePrefix("# "), baseColor)
                }
            }
            trimmed.startsWith("- ") || trimmed.startsWith("* ") -> {
                withStyle(SpanStyle(fontWeight = FontWeight.Bold, color = VenomColors.CyanAccent)) {
                    append("• ")
                }
                appendInlineSpans(trimmed.drop(2), baseColor)
            }
            else -> appendInlineSpans(rawLine, baseColor)
        }
        if (lineIdx < lines.lastIndex) append("\n")
    }
}

private fun AnnotatedString.Builder.appendInlineSpans(line: String, baseColor: Color) {
    var i = 0
    val n = line.length
    while (i < n) {
        if (i + 1 < n && line[i] == '*' && line[i + 1] == '*') {
            val end = line.indexOf("**", i + 2)
            if (end > i + 2) {
                withStyle(SpanStyle(fontWeight = FontWeight.Bold, color = baseColor)) {
                    append(line.substring(i + 2, end))
                }
                i = end + 2
                continue
            }
        }
        if (line[i] == '`') {
            val end = line.indexOf('`', i + 1)
            if (end > i + 1) {
                withStyle(
                    SpanStyle(
                        fontFamily = FontFamily.Monospace,
                        fontWeight = FontWeight.SemiBold,
                        color = VenomColors.CyanAccent,
                        background = VenomColors.CyanAccent.copy(alpha = 0.14f)
                    )
                ) {
                    append(" " + line.substring(i + 1, end) + " ")
                }
                i = end + 1
                continue
            }
        }
        append(line[i])
        i++
    }
}


@Composable
private fun LocalhostPreviewInlineCard(url: String) {
    val ctx = LocalContext.current
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(ClayColors.SurfaceWhite)
            .border(1.dp, VenomColors.EmeraldAccent.copy(alpha = 0.50f), RoundedCornerShape(16.dp))
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(8.dp)
                        .clip(CircleShape)
                        .background(VenomColors.EmeraldAccent)
                )
                Text(
                    text = "LIVE ON LOCALHOST",
                    style = MaterialTheme.typography.labelSmall,
                    color = VenomColors.EmeraldAccent,
                    fontWeight = FontWeight.Bold
                )
            }
            Text(
                text = "Auto-Hosted",
                style = MaterialTheme.typography.labelSmall,
                color = VenomColors.TextSecondary
            )
        }

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(10.dp))
                .background(ClayColors.SurfaceSoft)
                .padding(horizontal = 10.dp, vertical = 7.dp)
        ) {
            Text(
                text = url,
                style = MaterialTheme.typography.labelSmall,
                color = VenomColors.CyanAccent,
                fontFamily = androidx.compose.ui.text.font.FontFamily.Monospace,
                maxLines = 2,
                overflow = TextOverflow.Clip
            )
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Box(
                modifier = Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(12.dp))
                    .background(Color(0xFF2563EB))
                    .clickable {
                        val cm = ctx.getSystemService(android.content.Context.CLIPBOARD_SERVICE) as? android.content.ClipboardManager
                        cm?.setPrimaryClip(android.content.ClipData.newPlainText("Localhost URL", url))
                        android.widget.Toast.makeText(ctx, "Link copied: $url", android.widget.Toast.LENGTH_SHORT).show()
                    }
                    .padding(vertical = 8.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = "Copy Link",
                    style = MaterialTheme.typography.labelSmall,
                    color = Color.White,
                    fontWeight = FontWeight.Bold
                )
            }

            Box(
                modifier = Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(12.dp))
                    .background(Color(0xFF059669))
                    .clickable {
                        runCatching {
                            val intent = android.content.Intent(android.content.Intent.ACTION_VIEW, android.net.Uri.parse(url)).apply {
                                addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
                            }
                            ctx.startActivity(intent)
                        }.onFailure {
                            android.widget.Toast.makeText(ctx, "Could not open browser: ${it.message}", android.widget.Toast.LENGTH_SHORT).show()
                        }
                    }
                    .padding(vertical = 8.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = "Open Live",
                    style = MaterialTheme.typography.labelSmall,
                    color = Color.White,
                    fontWeight = FontWeight.Bold
                )
            }

            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(12.dp))
                    .background(Color(0xFFDC2626))
                    .clickable {
                        com.venomai.free.taskagent.TaskAgentRuntimeBridge.orchestrator?.stopLocalhostPreview { msg ->
                            android.os.Handler(android.os.Looper.getMainLooper()).post {
                                android.widget.Toast.makeText(ctx, msg, android.widget.Toast.LENGTH_SHORT).show()
                            }
                        }
                    }
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = "Stop",
                    style = MaterialTheme.typography.labelSmall,
                    color = Color.White,
                    fontWeight = FontWeight.Bold
                )
            }
        }
    }
}


@Composable
private fun BigWorkspaceExplorerDialog(
    rootDir: File,
    summary: VenomLinuxSandbox.BigWorkspaceSummary,
    onDismiss: () -> Unit,
    onChanged: () -> Unit,
    onAskAgyOnFolder: (String) -> Unit,
    onFeedback: (String) -> Unit
) {
    var currentDir by remember(rootDir) { mutableStateOf(rootDir) }
    var refreshKey by remember { mutableStateOf(0) }
    var newFolderName by remember { mutableStateOf("") }
    var showNewFolderDialog by remember { mutableStateOf(false) }
    var inspectingFile by remember { mutableStateOf<File?>(null) }
    var editingText by remember { mutableStateOf("") }
    var deleteTarget by remember { mutableStateOf<File?>(null) }

    val entries = remember(currentDir, refreshKey) {
        (currentDir.listFiles()?.toList().orEmpty())
            .sortedWith(compareBy<File> { !it.isDirectory }.thenBy { it.name.lowercase() })
    }

    Dialog(
        onDismissRequest = {
            when {
                inspectingFile != null -> inspectingFile = null
                currentDir.absolutePath != rootDir.absolutePath -> currentDir = currentDir.parentFile ?: rootDir
                else -> onDismiss()
            }
        },
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(ClayColors.BgTop)
                .statusBarsPadding()
                .navigationBarsPadding()
                .padding(16.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Big Coding Workspace (2.0 GB)",
                        style = MaterialTheme.typography.titleMedium,
                        color = ClayColors.TextDark,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = currentDir.absolutePath,
                        style = MaterialTheme.typography.labelSmall,
                        color = ClayColors.TextMuted,
                        maxLines = 1,
                        overflow = TextOverflow.Clip
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (currentDir.absolutePath != rootDir.absolutePath) {
                        MiniCardButton(label = "Up") {
                            currentDir = currentDir.parentFile ?: rootDir
                        }
                    }
                    MiniCardButton(label = "+ Folder") { showNewFolderDialog = true }
                    MiniCardButton(label = "Close") { onDismiss() }
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            val f = inspectingFile
            if (f != null) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = f.name,
                        style = MaterialTheme.typography.titleSmall,
                        color = ClayColors.TextDark,
                        fontWeight = FontWeight.Bold
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        MiniCardButton(label = "Save") {
                            runCatching {
                                f.writeText(editingText)
                                onFeedback("Saved ${f.name}")
                                onChanged()
                                refreshKey++
                            }.onFailure { onFeedback("Save failed: ${it.message}") }
                        }
                        MiniCardButton(label = "Back") { inspectingFile = null }
                    }
                }
                Spacer(modifier = Modifier.height(8.dp))
                OutlinedTextField(
                    value = editingText,
                    onValueChange = { editingText = it },
                    modifier = Modifier.fillMaxSize(),
                    textStyle = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace)
                )
            } else if (entries.isEmpty()) {
                Box(
                    modifier = Modifier.fillMaxSize(),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "Workspace folder khali hai.\n'+ Folder' dabao ya Antigravity CLI se project banwao.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = ClayColors.TextMuted,
                        textAlign = TextAlign.Center
                    )
                }
            } else {
                LazyColumn(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(entries, key = { it.absolutePath }) { item ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .claySurface(color = ClayColors.SurfaceSoft, cornerRadius = 14.dp, depth = 4.dp)
                                .clickable {
                                    if (item.isDirectory) {
                                        currentDir = item
                                    } else {
                                        inspectingFile = item
                                        editingText = runCatching { item.readText().take(120_000) }.getOrDefault("")
                                    }
                                }
                                .padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(
                                modifier = Modifier.weight(1f),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Icon(
                                    painter = painterResource(
                                        id = if (item.isDirectory) R.drawable.ic_layers else R.drawable.ic_document
                                    ),
                                    contentDescription = null,
                                    tint = if (item.isDirectory) VenomColors.CyanAccent else ClayColors.TextMuted,
                                    modifier = Modifier.size(18.dp)
                                )
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = item.name,
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = ClayColors.TextDark,
                                        fontWeight = FontWeight.SemiBold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Clip
                                    )
                                    Text(
                                        text = if (item.isDirectory) "${item.listFiles()?.size ?: 0} items" else "${item.length() / 1024} KB",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = ClayColors.TextMuted
                                    )
                                }
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                if (item.isDirectory) {
                                    MiniCardButton(label = "Use with Agy") {
                                        onAskAgyOnFolder(item.absolutePath)
                                    }
                                }
                                MiniCardButton(label = "Del") {
                                    deleteTarget = item
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showNewFolderDialog) {
        AlertDialog(
            onDismissRequest = { showNewFolderDialog = false },
            containerColor = ClayColors.SurfaceWhite,
            titleContentColor = VenomColors.TextPrimary,
            textContentColor = VenomColors.TextSecondary,
            title = { Text("Create Workspace Folder") },
            text = {
                OutlinedTextField(
                    value = newFolderName,
                    onValueChange = { newFolderName = it },
                    placeholder = { Text("e.g. expense-tracker") },
                    singleLine = true
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    val clean = newFolderName.trim().replace(Regex("[^a-zA-Z0-9._-]"), "-")
                    if (clean.isNotBlank()) {
                        File(currentDir, clean).mkdirs()
                        newFolderName = ""
                        showNewFolderDialog = false
                        refreshKey++
                        onChanged()
                    }
                }) { Text("Create") }
            },
            dismissButton = {
                TextButton(onClick = { showNewFolderDialog = false }) { Text("Cancel") }
            }
        )
    }

    deleteTarget?.let { target ->
        AlertDialog(
            onDismissRequest = { deleteTarget = null },
            containerColor = ClayColors.SurfaceWhite,
            titleContentColor = VenomColors.TextPrimary,
            textContentColor = VenomColors.TextSecondary,
            title = { Text("Delete ${target.name}?") },
            text = { Text("Ye action undo nahi ho sakta.") },
            confirmButton = {
                TextButton(onClick = {
                    target.deleteRecursively()
                    deleteTarget = null
                    refreshKey++
                    onChanged()
                }) { Text("Delete") }
            },
            dismissButton = {
                TextButton(onClick = { deleteTarget = null }) { Text("Cancel") }
            }
        )
    }
}


@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun DrawerSessionRow(
    rec: com.venomai.free.taskagent.AgySessionRecord,
    isActive: Boolean,
    isRunning: Boolean,
    nowMs: Long,
    menuExpanded: Boolean,
    onSelect: () -> Unit,
    onOpenMenu: () -> Unit,
    onDismissMenu: () -> Unit,
    onTogglePin: () -> Unit,
    onRename: () -> Unit,
    onDelete: () -> Unit
) {
    val ageText = remember(rec.updatedAtMs, nowMs) {
        val diffMin = ((nowMs - rec.updatedAtMs).coerceAtLeast(0L) / 60000L)
        when {
            diffMin < 1L -> "Just now"
            diffMin < 60L -> "${diffMin}m"
            diffMin < 1440L -> "${diffMin / 60L}h"
            else -> "${diffMin / 1440L}d"
        }
    }
    Box(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(12.dp))
                .background(if (isActive) VenomColors.CyanAccent.copy(alpha = 0.12f) else Color.Transparent)
                .combinedClickable(
                    onClick = onSelect,
                    onLongClick = onOpenMenu
                )
                .padding(horizontal = 10.dp, vertical = 9.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            if (isActive) {
                Box(
                    modifier = Modifier
                        .width(3.dp)
                        .height(22.dp)
                        .clip(CircleShape)
                        .background(TasksUiTokens.AccentSubtle)
                )
            }
            if (isRunning) {
                Box(
                    modifier = Modifier
                        .size(7.dp)
                        .clip(CircleShape)
                        .background(TasksUiTokens.AccentSubtle)
                )
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = rec.title.ifBlank { "Untitled session" },
                    style = MaterialTheme.typography.bodySmall,
                    color = if (isActive) TasksUiTokens.TextPrimary else TasksUiTokens.TextSecondary,
                    fontWeight = if (isActive) FontWeight.SemiBold else FontWeight.Normal,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = if (isRunning) "Running • $ageText" else ageText,
                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                    color = if (isRunning) TasksUiTokens.AccentSubtle else TasksUiTokens.TextMuted,
                    maxLines = 1
                )
            }
            if (rec.pinned) {
                Text(
                    text = "PIN",
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontSize = 9.sp,
                        fontFamily = FontFamily.Monospace
                    ),
                    color = TasksUiTokens.TextMuted
                )
            }
        }
        DropdownMenu(
            expanded = menuExpanded,
            onDismissRequest = onDismissMenu,
            modifier = Modifier.background(ClayColors.SurfaceWhite)
        ) {
            DropdownMenuItem(
                text = { Text(if (rec.pinned) "Unpin" else "Pin", color = TasksUiTokens.TextPrimary) },
                onClick = onTogglePin
            )
            DropdownMenuItem(
                text = { Text("Rename", color = TasksUiTokens.TextPrimary) },
                onClick = onRename
            )
            DropdownMenuItem(
                text = { Text("Delete", color = TasksUiTokens.ErrorRed) },
                onClick = onDelete
            )
        }
    }
}

@Composable
private fun OverflowMenuRow(
    label: String,
    iconRes: Int? = null,
    badgeText: String? = null,
    isDestructive: Boolean = false,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 11.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier.weight(1f)
        ) {
            if (iconRes != null) {
                Icon(
                    painter = painterResource(id = iconRes),
                    contentDescription = null,
                    tint = if (isDestructive) TasksUiTokens.ErrorRed else TasksUiTokens.TextSecondary,
                    modifier = Modifier.size(16.dp)
                )
            }
            Text(
                text = label,
                style = MaterialTheme.typography.bodySmall,
                color = if (isDestructive) TasksUiTokens.ErrorRed else TasksUiTokens.TextPrimary,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        if (!badgeText.isNullOrBlank()) {
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(6.dp))
                    .background(Color(0x2238BDF8))
                    .padding(horizontal = 6.dp, vertical = 2.dp)
            ) {
                Text(
                    text = badgeText,
                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                    color = Color(0xFF38BDF8),
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    softWrap = false
                )
            }
        }
    }
}

private fun highlightCodeSyntax(code: String, isDark: Boolean = VenomColors.isDarkMode): AnnotatedString = buildAnnotatedString {
    append(code)
    val kwRegex = Regex("\\b(fun|val|var|class|object|if|else|when|return|for|while|import|package|private|public|const|let|def|async|await|try|catch|true|false|null|None)\\b")
    val strRegex = Regex("\"[^\"\\n]*\"|'[^'\\n]*'")
    val numRegex = Regex("\\b\\d+(?:\\.\\d+)?\\b")
    val cmtRegex = Regex("(//[^\\n]*|#[^\\n]*)")
    val kwColor = if (isDark) Color(0xFF93C5FD) else Color(0xFF1D4ED8)
    val numColor = if (isDark) Color(0xFFFCD34D) else Color(0xFFB45309)
    val strColor = if (isDark) Color(0xFF86EFAC) else Color(0xFF047857)

    kwRegex.findAll(code).forEach { m ->
        addStyle(SpanStyle(color = kwColor, fontWeight = FontWeight.Medium), m.range.first, m.range.last + 1)
    }
    numRegex.findAll(code).forEach { m ->
        addStyle(SpanStyle(color = numColor), m.range.first, m.range.last + 1)
    }
    strRegex.findAll(code).forEach { m ->
        addStyle(SpanStyle(color = strColor), m.range.first, m.range.last + 1)
    }
    cmtRegex.findAll(code).forEach { m ->
        addStyle(SpanStyle(color = VenomColors.TextMuted), m.range.first, m.range.last + 1)
    }
}
