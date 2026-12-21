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
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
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
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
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
import com.venomai.free.taskagent.AgyErrorUtils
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
    val SuccessGreen = Color(0xFF34D399)
    val ErrorRed: Color get() = if (VenomColors.isDarkMode) Color(0xFFFB7185) else Color(0xFFBE123C)
    val GoldHairline = Color(0x66FBBF24)
    val GoldText = Color(0xFFFCD34D)
    val RadiusChip = 12.dp
    val RadiusCard = 18.dp
    val RadiusBubble = 20.dp
    val RadiusComposer = 28.dp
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
    modifier: Modifier = Modifier
) {
    val initialTasksScroll = remember { SectionScrollRegistry.getLazyState("tasks_tab_list") }
    val listState = rememberLazyListState(
        initialFirstVisibleItemIndex = initialTasksScroll.first,
        initialFirstVisibleItemScrollOffset = initialTasksScroll.second
    )
    androidx.compose.runtime.DisposableEffect(Unit) {
        onDispose {
            SectionScrollRegistry.putLazyState(
                "tasks_tab_list",
                listState.firstVisibleItemIndex,
                listState.firstVisibleItemScrollOffset
            )
        }
    }
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    val scope = rememberCoroutineScope()

    var inputText by remember { mutableStateOf("") }
    var pendingAttachments by remember { mutableStateOf<List<ChatAttachment>>(emptyList()) }
    var showModeMenu by remember { mutableStateOf(false) }
    var showMacrosRow by remember { mutableStateOf(false) }
    var isProcessingAttachment by remember { mutableStateOf(false) }
    var attachNotice by remember { mutableStateOf<String?>(null) }
    var pendingCameraUri by remember { mutableStateOf<Uri?>(null) }
    var previewArtifact by remember { mutableStateOf<TaskMediaArtifact?>(null) }
    var showBigWorkspaceModal by remember { mutableStateOf(false) }
    var showSessionsModal by remember { mutableStateOf(false) }
    var showHistoryDrawer by remember { mutableStateOf(false) }
    var showOverflowMenu by remember { mutableStateOf(false) }
    var infoArtifact by remember { mutableStateOf<TaskMediaArtifact?>(null) }
    var drawerMenuSessionId by remember { mutableStateOf<String?>(null) }
    var pendingDeleteSession by remember { mutableStateOf<com.venomai.free.taskagent.AgySessionRecord?>(null) }
    var isComposerFocused by remember { mutableStateOf(false) }
    var imageModeEnabled by remember { mutableStateOf(false) }
    var selectedImageStyle by remember { mutableStateOf(ImageStylePreset.AUTO) }
    var enhanceImagePrompt by remember { mutableStateOf(true) }
    var saveToastArtifact by remember { mutableStateOf<TaskMediaArtifact?>(null) }
    var favRefreshTick by remember { mutableStateOf(0) }
    LaunchedEffect(saveToastArtifact) {
        if (saveToastArtifact != null) {
            kotlinx.coroutines.delay(3500L)
            saveToastArtifact = null
        }
    }

    LaunchedEffect(externalDrawerOpenRequest) {
        if (externalDrawerOpenRequest > 0) showHistoryDrawer = true
    }
    LaunchedEffect(externalOverflowOpenRequest) {
        if (externalOverflowOpenRequest > 0) showOverflowMenu = true
    }
    var historySearchQuery by remember { mutableStateOf("") }
    var renameTargetSession by remember { mutableStateOf<com.venomai.free.taskagent.AgySessionRecord?>(null) }
    var renameDraftText by remember { mutableStateOf("") }
    var folderTargetSession by remember { mutableStateOf<com.venomai.free.taskagent.AgySessionRecord?>(null) }
    var folderDraftText by remember { mutableStateOf("") }
    var modelTargetSession by remember { mutableStateOf<com.venomai.free.taskagent.AgySessionRecord?>(null) }
    var sessionClockNowMs by remember { mutableStateOf(System.currentTimeMillis()) }
    LaunchedEffect(taskState.runningSessionIds.isNotEmpty()) {
        while (taskState.runningSessionIds.isNotEmpty()) {
            sessionClockNowMs = System.currentTimeMillis()
            kotlinx.coroutines.delay(1000L)
        }
    }
    var showTerminalDrawer by remember { mutableStateOf(false) }
    var terminalCmdInput by remember { mutableStateOf("") }
    var terminalOutputLog by remember { mutableStateOf("") }
    var isRunningTerminalCmd by remember { mutableStateOf(false) }
    var codePreviewPath by remember { mutableStateOf<String?>(null) }
    var codePreviewResult by remember { mutableStateOf<com.venomai.free.taskagent.TaskProviderClient.FileCodeDiffResult?>(null) }
    var codePreviewLoading by remember { mutableStateOf(false) }
    var codePreviewTab by remember { mutableStateOf("CODE") }
    var workspaceRefreshTick by remember { mutableStateOf(0) }
    val workspaceSummary = remember(workspaceRefreshTick, taskState.messages.size, taskState.isRunning) {
        VenomLinuxSandbox.inspectBigWorkspace(context)
    }

    BackHandler(enabled = true) {
        when {
            previewArtifact != null -> previewArtifact = null
            codePreviewPath != null -> { codePreviewPath = null; codePreviewResult = null }
            showTerminalDrawer -> showTerminalDrawer = false
            modelTargetSession != null -> modelTargetSession = null
            folderTargetSession != null -> folderTargetSession = null
            renameTargetSession != null -> renameTargetSession = null
            infoArtifact != null -> infoArtifact = null
            pendingDeleteSession != null -> pendingDeleteSession = null
            showOverflowMenu -> showOverflowMenu = false
            showHistoryDrawer -> showHistoryDrawer = false
            showSessionsModal -> showSessionsModal = false
            showBigWorkspaceModal -> showBigWorkspaceModal = false
            showModeMenu -> showModeMenu = false
            showMacrosRow -> showMacrosRow = false
            taskState.isRunning -> {
                onFeedback("Agy background mein chal raha hai — Home par switch ho rahe hain.")
                onNavigateBackToTranscript()
            }
            else -> onNavigateBackToTranscript()
        }
    }

    if (codePreviewPath != null) {
        val targetPath = codePreviewPath!!
        LaunchedEffect(targetPath) {
            codePreviewLoading = true
            codePreviewTab = "CODE"
            com.venomai.free.taskagent.TaskAgentRuntimeBridge.orchestrator?.readFileAndDiff(targetPath) { res ->
                codePreviewResult = res.getOrNull()
                codePreviewLoading = false
            }
        }
        AlertDialog(
            onDismissRequest = { codePreviewPath = null; codePreviewResult = null },
            containerColor = Color(0xFF090D16),
            titleContentColor = Color(0xFFF8FAFC),
            textContentColor = Color(0xFFCBD5E1),
            title = {
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = File(targetPath).name,
                        style = MaterialTheme.typography.titleMedium,
                        color = Color(0xFFF8FAFC),
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = codePreviewResult?.let { "${it.lineCount} lines • ${TerminalFormatters.formatBytes(it.sizeBytes)}" } ?: targetPath,
                        style = MaterialTheme.typography.labelSmall,
                        color = Color(0xFF94A3B8)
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
                                .background(if (codePreviewTab == "CODE") Color(0xFF2563EB) else Color(0xFF172033))
                                .clickable { codePreviewTab = "CODE" }
                                .padding(horizontal = 12.dp, vertical = 6.dp)
                        ) {
                            Text("Code", style = MaterialTheme.typography.labelSmall, color = Color.White, fontWeight = FontWeight.Bold)
                        }
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(10.dp))
                                .background(if (codePreviewTab == "DIFF") Color(0xFF2563EB) else Color(0xFF172033))
                                .clickable { codePreviewTab = "DIFF" }
                                .padding(horizontal = 12.dp, vertical = 6.dp)
                        ) {
                            Text("Git Diff", style = MaterialTheme.typography.labelSmall, color = Color.White, fontWeight = FontWeight.Bold)
                        }
                    }
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 160.dp, max = 360.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(Color(0xFF0F172A))
                            .border(1.dp, Color(0xFF1E293B), RoundedCornerShape(12.dp))
                            .padding(10.dp)
                            .verticalScroll(rememberScrollState())
                    ) {
                        val bodyText = when {
                            codePreviewLoading -> "Loading file..."
                            codePreviewResult == null -> "Could not read file."
                            codePreviewTab == "DIFF" -> codePreviewResult!!.diff.ifBlank { "No uncommitted git diff for this file." }
                            else -> codePreviewResult!!.content.ifBlank { "(Empty file)" }
                        }
                        Text(
                            text = bodyText,
                            style = MaterialTheme.typography.bodySmall,
                            color = if (codePreviewTab == "DIFF") Color(0xFF34D399) else Color(0xFFE2E8F0),
                            fontFamily = FontFamily.Monospace
                        )
                    }
                }
            },
            confirmButton = {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TextButton(onClick = {
                        val txt = if (codePreviewTab == "DIFF") codePreviewResult?.diff.orEmpty() else codePreviewResult?.content.orEmpty()
                        if (txt.isNotBlank()) {
                            clipboard.setText(androidx.compose.ui.text.AnnotatedString(txt))
                            onFeedback("Copied to clipboard.")
                        }
                    }) {
                        Text("Copy", color = Color(0xFF38BDF8))
                    }
                    TextButton(onClick = { codePreviewPath = null; codePreviewResult = null }) {
                        Text("Close", color = Color(0xFF94A3B8))
                    }
                }
            }
        )
    }

    if (showTerminalDrawer) {
        val bridgeLogsState by com.venomai.free.terminal.VenomBridgeService.state.collectAsState()
        val combinedConsole = buildString {
            if (terminalOutputLog.isNotBlank()) {
                append(terminalOutputLog.trim())
                append("\n\n")
            }
            if (taskState.liveWorkSteps.isNotEmpty()) {
                append("── Live Agy Steps ──\n")
                taskState.liveWorkSteps.takeLast(12).forEach { s ->
                    append("• ${s.title}")
                    if (s.detail.isNotBlank()) append(": ${s.detail}")
                    append("\n")
                }
                append("\n")
            }
            if (bridgeLogsState.engineLogs.isNotEmpty()) {
                append("── Engine Logs ──\n")
                bridgeLogsState.engineLogs.takeLast(12).forEach { append("$it\n") }
            }
        }.ifBlank { "Terminal ready. Enter any shell or agy command below." }

        val hasConsoleError = terminalOutputLog.contains("error", ignoreCase = true) ||
            terminalOutputLog.contains("failed", ignoreCase = true) ||
            terminalOutputLog.contains("exception", ignoreCase = true)

        AlertDialog(
            onDismissRequest = { showTerminalDrawer = false },
            containerColor = Color(0xFF090D16),
            titleContentColor = Color(0xFFF8FAFC),
            textContentColor = Color(0xFFCBD5E1),
            title = {
                Text(
                    text = "Live Terminal Console",
                    style = MaterialTheme.typography.titleMedium,
                    color = Color(0xFFF8FAFC),
                    fontWeight = FontWeight.Bold
                )
            },
            text = {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 160.dp, max = 280.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(Color(0xFF050810))
                            .border(1.dp, Color(0xFF1E293B), RoundedCornerShape(12.dp))
                            .padding(10.dp)
                            .verticalScroll(rememberScrollState())
                    ) {
                        Text(
                            text = combinedConsole,
                            style = MaterialTheme.typography.bodySmall,
                            color = Color(0xFF34D399),
                            fontFamily = FontFamily.Monospace
                        )
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        OutlinedTextField(
                            value = terminalCmdInput,
                            onValueChange = { terminalCmdInput = it },
                            placeholder = { Text("e.g. ls -la or git status", color = Color(0xFF64748B)) },
                            singleLine = true,
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.weight(1f),
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedTextColor = Color(0xFFF8FAFC),
                                unfocusedTextColor = Color(0xFFE2E8F0),
                                focusedContainerColor = Color(0xFF0F172A),
                                unfocusedContainerColor = Color(0xFF0F172A),
                                focusedBorderColor = Color(0xFF38BDF8),
                                unfocusedBorderColor = Color(0xFF1E293B)
                            )
                        )
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(10.dp))
                                .background(if (isRunningTerminalCmd) Color(0xFF334155) else Color(0xFF2563EB))
                                .clickable(enabled = !isRunningTerminalCmd && terminalCmdInput.isNotBlank()) {
                                    val cmd = terminalCmdInput.trim()
                                    terminalCmdInput = ""
                                    isRunningTerminalCmd = true
                                    com.venomai.free.taskagent.TaskAgentRuntimeBridge.orchestrator?.runAgyCliCommand(cmd) { out ->
                                        terminalOutputLog = "$ $cmd\n$out\n\n" + terminalOutputLog.take(2500)
                                        isRunningTerminalCmd = false
                                    }
                                }
                                .padding(horizontal = 12.dp, vertical = 14.dp)
                        ) {
                            Text(if (isRunningTerminalCmd) "..." else "Run", style = MaterialTheme.typography.labelMedium, color = Color.White, fontWeight = FontWeight.Bold)
                        }
                    }
                    if (hasConsoleError) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .background(Color(0x33F59E0B))
                                .border(1.dp, Color(0xFFF59E0B), RoundedCornerShape(10.dp))
                                .clickable {
                                    val errSnippet = terminalOutputLog.take(1200)
                                    showTerminalDrawer = false
                                    onSubmitTask("Fix this exact terminal/build error in the workspace and verify:\n\n$errSnippet", emptyList())
                                }
                                .padding(vertical = 9.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text("Fix with Agy", style = MaterialTheme.typography.labelMedium, color = Color(0xFFFBBF24), fontWeight = FontWeight.Bold)
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showTerminalDrawer = false }) {
                    Text("Close", color = Color(0xFF38BDF8))
                }
            }
        )
    }

    if (renameTargetSession != null) {
        val target = renameTargetSession!!
        AlertDialog(
            onDismissRequest = { renameTargetSession = null },
            containerColor = Color(0xFF090D16),
            titleContentColor = Color(0xFFF8FAFC),
            textContentColor = Color(0xFFCBD5E1),
            title = { Text("Rename Session", fontWeight = FontWeight.Bold) },
            text = {
                OutlinedTextField(
                    value = renameDraftText,
                    onValueChange = { renameDraftText = it },
                    singleLine = true,
                    placeholder = { Text("Session title", color = Color(0xFF64748B)) },
                    modifier = Modifier.fillMaxWidth(),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedTextColor = Color(0xFFF8FAFC),
                        unfocusedTextColor = Color(0xFFE2E8F0),
                        focusedContainerColor = Color(0xFF0F172A),
                        unfocusedContainerColor = Color(0xFF0F172A),
                        focusedBorderColor = Color(0xFF38BDF8),
                        unfocusedBorderColor = Color(0xFF1E293B)
                    )
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    val clean = renameDraftText.trim()
                    if (clean.isNotBlank()) {
                        com.venomai.free.taskagent.TaskAgentRuntimeBridge.orchestrator?.renameSession(target.id, clean)
                        onFeedback("Renamed session to $clean")
                    }
                    renameTargetSession = null
                }) { Text("Save", color = Color(0xFF38BDF8)) }
            },
            dismissButton = {
                TextButton(onClick = { renameTargetSession = null }) { Text("Cancel", color = Color(0xFF94A3B8)) }
            }
        )
    }

    if (folderTargetSession != null) {
        val target = folderTargetSession!!
        AlertDialog(
            onDismissRequest = { folderTargetSession = null },
            containerColor = Color(0xFF090D16),
            titleContentColor = Color(0xFFF8FAFC),
            textContentColor = Color(0xFFCBD5E1),
            title = { Text("Session Working Folder", fontWeight = FontWeight.Bold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "Leave blank to use global default workspace.",
                        style = MaterialTheme.typography.labelSmall,
                        color = Color(0xFF94A3B8)
                    )
                    OutlinedTextField(
                        value = folderDraftText,
                        onValueChange = { folderDraftText = it },
                        singleLine = true,
                        placeholder = { Text("/storage/emulated/0/Venom Ai/venom-ai", color = Color(0xFF64748B)) },
                        modifier = Modifier.fillMaxWidth(),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedTextColor = Color(0xFFF8FAFC),
                            unfocusedTextColor = Color(0xFFE2E8F0),
                            focusedContainerColor = Color(0xFF0F172A),
                            unfocusedContainerColor = Color(0xFF0F172A),
                            focusedBorderColor = Color(0xFF38BDF8),
                            unfocusedBorderColor = Color(0xFF1E293B)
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
                                    .background(Color(0xFF1E293B))
                                    .clickable { folderDraftText = pathVal }
                                    .padding(horizontal = 9.dp, vertical = 5.dp)
                            ) {
                                Text(label, style = MaterialTheme.typography.labelSmall, color = Color(0xFF38BDF8), softWrap = false)
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    com.venomai.free.taskagent.TaskAgentRuntimeBridge.orchestrator?.updateSessionWorkspace(target.id, folderDraftText)
                    onFeedback(if (folderDraftText.isBlank()) "Session reset to global workspace." else "Session folder updated.")
                    folderTargetSession = null
                }) { Text("Apply", color = Color(0xFF38BDF8)) }
            },
            dismissButton = {
                TextButton(onClick = { folderTargetSession = null }) { Text("Cancel", color = Color(0xFF94A3B8)) }
            }
        )
    }

    if (modelTargetSession != null) {
        val target = modelTargetSession!!
        val liveModels = taskState.agyBridgeStatus.models.ifEmpty {
            listOf("gemini-helium-high", "gemini-helium-xhigh", "gemini-4-neon-high", "gemini-4-carbon-high")
        }
        var pickedModel by remember(target.id) { mutableStateOf(target.modelId) }
        var pickedEffort by remember(target.id) { mutableStateOf(target.effort) }
        AlertDialog(
            onDismissRequest = { modelTargetSession = null },
            containerColor = Color(0xFF090D16),
            titleContentColor = Color(0xFFF8FAFC),
            textContentColor = Color(0xFFCBD5E1),
            title = { Text("Session Model & Thinking", fontWeight = FontWeight.Bold) },
            text = {
                Column(
                    modifier = Modifier.fillMaxWidth().heightIn(max = 320.dp).verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text("Model Override", style = MaterialTheme.typography.labelSmall, color = Color(0xFF94A3B8))
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .background(if (pickedModel.isBlank()) Color(0xFF1D4ED8) else Color(0xFF0F172A))
                            .border(1.dp, Color(0xFF1E293B), RoundedCornerShape(10.dp))
                            .clickable { pickedModel = "" }
                            .padding(horizontal = 10.dp, vertical = 8.dp)
                    ) {
                        Text("Use Global Default Model", style = MaterialTheme.typography.labelMedium, color = Color(0xFFF8FAFC))
                    }
                    liveModels.forEach { m ->
                        val selected = pickedModel.equals(m, ignoreCase = true)
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .background(if (selected) Color(0xFF1D4ED8) else Color(0xFF0F172A))
                                .border(1.dp, if (selected) Color(0xFF38BDF8) else Color(0xFF1E293B), RoundedCornerShape(10.dp))
                                .clickable { pickedModel = m }
                                .padding(horizontal = 10.dp, vertical = 8.dp)
                        ) {
                            Text(m, style = MaterialTheme.typography.labelMedium, color = Color(0xFFF8FAFC))
                        }
                    }
                    Text("Thinking Level", style = MaterialTheme.typography.labelSmall, color = Color(0xFF94A3B8))
                    Row(
                        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        listOf("" to "Default", "low" to "Low", "medium" to "Medium", "high" to "High", "xhigh" to "Extra").forEach { (valStr, lbl) ->
                            val selected = pickedEffort.equals(valStr, ignoreCase = true)
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(if (selected) Color(0xFF2563EB) else Color(0xFF1E293B))
                                    .clickable { pickedEffort = valStr }
                                    .padding(horizontal = 8.dp, vertical = 4.dp)
                            ) {
                                Text(lbl, style = MaterialTheme.typography.labelSmall, color = Color.White, softWrap = false)
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    com.venomai.free.taskagent.TaskAgentRuntimeBridge.orchestrator?.updateSessionModel(target.id, pickedModel, pickedEffort)
                    onFeedback("Session model updated.")
                    modelTargetSession = null
                }) { Text("Save", color = Color(0xFF38BDF8)) }
            },
            dismissButton = {
                TextButton(onClick = { modelTargetSession = null }) { Text("Cancel", color = Color(0xFF94A3B8)) }
            }
        )
    }

    // V2: Left Slide-In Glass History Drawer is rendered as an overlay Box wrapping TasksTabBody content below.
    if (pendingDeleteSession != null) {
        val delTarget = pendingDeleteSession!!
        AlertDialog(
            onDismissRequest = { pendingDeleteSession = null },
            containerColor = Color(0xFF0E121A),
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
                        pendingDeleteSession = null
                    }
                ) { Text("Delete", color = TasksUiTokens.ErrorRed, fontWeight = FontWeight.SemiBold) }
            },
            dismissButton = {
                TextButton(onClick = { pendingDeleteSession = null }) {
                    Text("Cancel", color = TasksUiTokens.TextSecondary)
                }
            }
        )
    }

    if (showSessionsModal) {
        LaunchedEffect(Unit) {
            com.venomai.free.taskagent.TaskAgentRuntimeBridge.orchestrator?.refreshAgyExtensions()
        }
        AlertDialog(
            onDismissRequest = { showSessionsModal = false },
            containerColor = Color(0xFF0F172A),
            titleContentColor = Color(0xFFF8FAFC),
            textContentColor = Color(0xFFCBD5E1),
            title = {
                Text(
                    text = "Agy Coding Sessions",
                    style = MaterialTheme.typography.titleMedium,
                    color = Color(0xFFF8FAFC),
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
                                .background(Color(0xFF2563EB))
                                .clickable {
                                    com.venomai.free.taskagent.TaskAgentRuntimeBridge.orchestrator?.startFreshAgySession { onFeedback(it) }
                                    showSessionsModal = false
                                }
                                .padding(vertical = 9.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text("New Session", style = MaterialTheme.typography.labelMedium, color = Color.White, fontWeight = FontWeight.SemiBold)
                        }
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(10.dp))
                                .background(Color(0xFF1E293B))
                                .clickable {
                                    com.venomai.free.taskagent.TaskAgentRuntimeBridge.orchestrator?.cleanAgyConversations { onFeedback(it) }
                                }
                                .padding(vertical = 9.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text("Clean All", style = MaterialTheme.typography.labelMedium, color = Color(0xFFF87171), fontWeight = FontWeight.SemiBold)
                        }
                    }
                    val convs = taskState.agyBridgeStatus.conversations
                    if (convs.isEmpty()) {
                        Text(
                            text = "No saved Agy CLI sessions yet. Start coding in Tasks to create one.",
                            style = MaterialTheme.typography.bodySmall,
                            color = Color(0xFF94A3B8)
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
                                        .background(Color(0xFF172033))
                                        .border(1.dp, Color(0xFF23304A), RoundedCornerShape(10.dp))
                                        .clickable {
                                            com.venomai.free.taskagent.TaskAgentRuntimeBridge.orchestrator?.updateConfig {
                                                it.copy(agyContinueSession = true)
                                            }
                                            onFeedback("Session context enabled: $sessionLine")
                                            showSessionsModal = false
                                        }
                                        .padding(horizontal = 10.dp, vertical = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = sessionLine,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = Color(0xFFE2E8F0),
                                        fontFamily = FontFamily.Monospace
                                    )
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showSessionsModal = false }) {
                    Text("Close", color = Color(0xFF38BDF8))
                }
            }
        )
    }

    if (showBigWorkspaceModal) {
        BigWorkspaceExplorerDialog(
            rootDir = File(workspaceSummary.rootPath),
            summary = workspaceSummary,
            onDismiss = { showBigWorkspaceModal = false },
            onChanged = { workspaceRefreshTick++ },
            onAskAgyOnFolder = { folderPath ->
                showBigWorkspaceModal = false
                inputText = "Open workspace folder $folderPath and inspect all files."
            },
            onFeedback = onFeedback
        )
    }

    val imagePicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.GetMultipleContents()
    ) { uris ->
        showModeMenu = false
        if (uris.isNotEmpty()) {
            isProcessingAttachment = true
            attachNotice = null
            scope.launch {
                val loaded = withContext(Dispatchers.IO) {
                    uris.take(4).mapNotNull { loadTaskAttachmentFromUri(context, it, forceImage = true) }
                }
                isProcessingAttachment = false
                if (loaded.isNotEmpty()) {
                    pendingAttachments = (pendingAttachments + loaded).takeLast(4)
                } else {
                    attachNotice = "Photo load nahi ho saki."
                }
            }
        }
    }

    val filePicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        showModeMenu = false
        if (uri != null) {
            isProcessingAttachment = true
            attachNotice = null
            scope.launch {
                val loaded = withContext(Dispatchers.IO) {
                    loadTaskAttachmentFromUri(context, uri, forceImage = false)
                }
                isProcessingAttachment = false
                if (loaded != null) {
                    pendingAttachments = (pendingAttachments + loaded).takeLast(4)
                } else {
                    attachNotice = "File read nahi ho saki."
                }
            }
        }
    }

    val cameraLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.TakePicture()
    ) { ok ->
        showModeMenu = false
        val uri = pendingCameraUri
        pendingCameraUri = null
        if (ok && uri != null) {
            isProcessingAttachment = true
            scope.launch {
                val loaded = withContext(Dispatchers.IO) {
                    loadTaskAttachmentFromUri(context, uri, forceImage = true)
                }
                isProcessingAttachment = false
                if (loaded != null) pendingAttachments = (pendingAttachments + loaded).takeLast(4)
            }
        }
    }

    val launchCamera: () -> Unit = {
        runCatching {
            val dir = File(context.cacheDir, "task_camera").apply { mkdirs() }
            val photo = File(dir, "task_cam_${System.currentTimeMillis()}.jpg")
            val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", photo)
            pendingCameraUri = uri
            cameraLauncher.launch(uri)
        }.onFailure { attachNotice = "Camera open nahi ho saka." }
    }

    val cameraPermLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) launchCamera() else attachNotice = "Camera permission chahiye."
    }

    LaunchedEffect(taskState.messages.size, taskState.isRunning, taskState.liveWorkSteps.size) {
        val total = listState.layoutInfo.totalItemsCount
        if (total > 0) {
            listState.animateScrollToItem(total - 1)
        }
    }

    val agyRoot = taskState.agyBridgeStatus
    val bridgeSvcRoot by com.venomai.free.terminal.VenomBridgeService.state.collectAsState()
    val linuxEnvRoot by com.venomai.free.terminal.VenomLinuxEnvManager.state.collectAsState()
    val agyOnlineRoot = agyRoot.bridgeOnline || bridgeSvcRoot.bridgeReachable
    val activeSessionRecRoot = taskState.sessions.firstOrNull { it.id == taskState.activeSessionId }
    val activeModelRoot = activeSessionRecRoot?.modelId?.takeIf { it.isNotBlank() }
        ?: taskState.config.primaryModel.ifBlank { taskState.config.primaryProvider.displayName }.removePrefix("models/")

    Box(modifier = modifier.fillMaxSize()) {
    Column(modifier = Modifier.fillMaxSize()) {
        // V2 Redesign: Old AGY header card, History/New chips, session tabs, and colored pills removed.
        // All controls live in ChatScreen's minimal 56dp header, Left History Drawer, and Glass Overflow Menu.
        val agyTop = agyRoot
        val linuxEnvTop = linuxEnvRoot
        val activeSessionRec = activeSessionRecRoot
        val displayedModelLabel = activeModelRoot
        // Live Linux Engine Download Telemetry Banner (visible whenever downloading/extracting)
        if (linuxEnvTop.status == com.venomai.free.terminal.LinuxEnvStatus.DOWNLOADING ||
            linuxEnvTop.status == com.venomai.free.terminal.LinuxEnvStatus.EXTRACTING
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 8.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(Color(0xFF111827))
                    .border(1.dp, Color(0xFF1E3A5F), RoundedCornerShape(14.dp))
                    .padding(horizontal = 12.dp, vertical = 9.dp),
                verticalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = linuxEnvTop.currentStage.ifBlank { "Downloading Linux Engine" },
                        style = MaterialTheme.typography.labelMedium,
                        color = Color(0xFF38BDF8),
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = "${linuxEnvTop.progressPercent}%",
                        style = MaterialTheme.typography.labelSmall,
                        color = Color(0xFFF8FAFC),
                        fontWeight = FontWeight.Bold
                    )
                }
                androidx.compose.material3.LinearProgressIndicator(
                    progress = { (linuxEnvTop.progressPercent / 100f).coerceIn(0f, 1f) },
                    modifier = Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(4.dp)),
                    color = Color(0xFF38BDF8),
                    trackColor = Color(0xFF1E293B)
                )
                Text(
                    text = "${linuxEnvTop.currentFileName} • ${linuxEnvTop.statusMessage}",
                    style = MaterialTheme.typography.labelSmall,
                    color = Color(0xFF94A3B8)
                )
            }
        }
        // 2-Second Subtle Hidden Terminal Status Chip
        AnimatedVisibility(
            visible = !taskState.subtleTerminalChip.isNullOrBlank(),
            enter = fadeIn(),
            exit = fadeOut()
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 6.dp),
                contentAlignment = Alignment.Center
            ) {
                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(14.dp))
                        .background(ClayColors.AccentBlue.copy(alpha = 0.14f))
                        .padding(horizontal = 12.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(
                        painter = painterResource(id = R.drawable.ic_bolt),
                        contentDescription = null,
                        tint = ClayColors.AccentBlue,
                        modifier = Modifier.size(14.dp)
                    )
                    Text(
                        text = taskState.subtleTerminalChip.orEmpty(),
                        style = MaterialTheme.typography.labelSmall,
                        color = ClayColors.AccentBlue,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }

        // Inline Antigravity CLI Auth & Bridge Card (shown when ANTIGRAVITY_CLI needs sign-in or bridge)
        if (taskState.config.primaryProvider == com.venomai.free.taskagent.TaskAiProvider.ANTIGRAVITY_CLI &&
            (!taskState.agyBridgeStatus.bridgeOnline || !taskState.agyBridgeStatus.authenticated)
        ) {
            val agy = taskState.agyBridgeStatus
            val rootfsInstalled = com.venomai.free.terminal.VenomLinuxEnvManager.isInstalled(context)
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 6.dp)
                    .claySurface(
                        color = if (!agy.bridgeOnline) ClayColors.ChipErrorPink else Color(0xFF1E293B),
                        cornerRadius = 18.dp,
                        depth = 6.dp
                    )
                    .padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(9.dp)
                            .clip(CircleShape)
                            .background(if (agy.bridgeOnline) Color(0xFFF59E0B) else Color(0xFFEF4444))
                    )
                    Text(
                        text = if (!agy.bridgeOnline) (if (rootfsInstalled) "Built-In Linux Engine Starting..." else "Built-In Linux Engine Setup Required") else "Antigravity CLI Sign-In Required",
                        style = MaterialTheme.typography.labelLarge,
                        color = if (agy.bridgeOnline) Color.White else ClayColors.TextDark,
                        fontWeight = FontWeight.Bold
                    )
                }
                Text(
                    text = if (!agy.bridgeOnline) {
                        if (rootfsInstalled) "Built-In Linux Engine start karein ya 2 second baad Sync Engine tap karein." else "Zero-Termux coding ke liye Tasks Settings -> Built-In Linux Engine se 1-tap install karein."
                    } else {
                        "Antigravity CLI (${agy.cliVersion.ifBlank { "agy" }}) connected hai — Google account se official auth complete karein taaki aapke plan ke models aur quota unlock hon."
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = if (agy.bridgeOnline) Color(0xFFCBD5E1) else ClayColors.TextMuted
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (agy.bridgeOnline && !agy.authenticated) {
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(12.dp))
                                .background(Color(0xFF2563EB))
                                .clickable {
                                    com.venomai.free.taskagent.TaskAgentRuntimeBridge.orchestrator?.triggerAgyLogin { authUrl, msg ->
                                        onFeedback(msg)
                                        if (authUrl.isNotBlank()) {
                                            runCatching {
                                                val intent = android.content.Intent(android.content.Intent.ACTION_VIEW, android.net.Uri.parse(authUrl))
                                                intent.addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
                                                context.startActivity(intent)
                                            }
                                        }
                                    }
                                }
                                .padding(horizontal = 12.dp, vertical = 7.dp)
                        ) {
                            Text("Official Sign-In", color = Color.White, style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold)
                        }
                    } else {
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(12.dp))
                                .background(Color(0xFF2563EB))
                                .clickable {
                                    if (rootfsInstalled) {
                                        com.venomai.free.taskagent.TaskAgentRuntimeBridge.orchestrator?.startOrRestartBridgeService()
                                        onFeedback("Starting Built-In Linux Engine...")
                                    } else {
                                        onOpenTaskSettings()
                                    }
                                }
                                .padding(horizontal = 12.dp, vertical = 7.dp)
                        ) {
                            Text(if (rootfsInstalled) "Start Engine" else "Setup Linux Engine", color = Color.White, style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold)
                        }
                    }
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(12.dp))
                            .background(Color(0x33FFFFFF))
                            .clickable {
                                com.venomai.free.taskagent.TaskAgentRuntimeBridge.orchestrator?.refreshAgyBridgeStatus()
                                onFeedback("Checking Antigravity CLI bridge...")
                            }
                            .padding(horizontal = 12.dp, vertical = 7.dp)
                    ) {
                        Text(
                            text = if (taskState.isCheckingAgyBridge) "Checking..." else "Sync Engine",
                            color = if (agy.bridgeOnline) Color.White else ClayColors.TextDark,
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
                if (agy.bridgeOnline && !agy.authenticated) {
                    var agyTokenInput by remember { mutableStateOf("") }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedTextField(
                            value = agyTokenInput,
                            onValueChange = { agyTokenInput = it },
                            placeholder = { Text("Paste Antigravity Auth Code / Token...", color = Color(0xFF94A3B8), style = MaterialTheme.typography.bodySmall) },
                            singleLine = true,
                            modifier = Modifier.weight(1f),
                            textStyle = MaterialTheme.typography.bodySmall.copy(color = Color.White),
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedTextColor = Color.White,
                                unfocusedTextColor = Color.White,
                                focusedBorderColor = Color(0xFF38BDF8),
                                unfocusedBorderColor = Color(0x44FFFFFF)
                            )
                        )
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(12.dp))
                                .background(Color(0xFF10B981))
                                .clickable {
                                    if (agyTokenInput.isNotBlank()) {
                                        val codeToSend = agyTokenInput.trim()
                                        agyTokenInput = ""
                                        com.venomai.free.taskagent.TaskAgentRuntimeBridge.orchestrator?.submitAgyAuthCode(codeToSend) { _, msg ->
                                            onFeedback(msg)
                                        }
                                    } else {
                                        onFeedback("Pehle copied Auth Code / Token paste karo.")
                                    }
                                }
                                .padding(horizontal = 12.dp, vertical = 12.dp)
                        ) {
                            Text("Submit", color = Color.White, style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
        }

        // Messages Area (Exact same Transcript-style bubble & chip UI)
        if (taskState.messages.isEmpty() && !taskState.isRunning) {
            val greeting = remember {
                val hour = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
                when (hour) {
                    in 5..11 -> "Good morning"
                    in 12..16 -> "Good afternoon"
                    in 17..20 -> "Good evening"
                    else -> "Good night"
                }
            }
            val inf = rememberInfiniteTransition(label = "v2EmptyOrb")
            val breathScale by inf.animateFloat(
                initialValue = 0.94f,
                targetValue = 1.06f,
                animationSpec = infiniteRepeatable(
                    animation = tween(durationMillis = 4800, easing = FastOutSlowInEasing),
                    repeatMode = RepeatMode.Reverse
                ),
                label = "orbBreath"
            )
            val orbHighlightAngle by inf.animateFloat(
                initialValue = 0f,
                targetValue = 360f,
                animationSpec = infiniteRepeatable(
                    animation = tween(durationMillis = 9000, easing = LinearEasing),
                    repeatMode = RepeatMode.Restart
                ),
                label = "orbSpin"
            )
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
                contentAlignment = Alignment.Center
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(14.dp),
                    modifier = Modifier.padding(horizontal = 28.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(92.dp)
                            .scale(breathScale),
                        contentAlignment = Alignment.Center
                    ) {
                        Canvas(modifier = Modifier.fillMaxSize()) {
                            val r = size.minDimension / 2f
                            // Soft outer atmospheric radial glow
                            drawCircle(
                                brush = Brush.radialGradient(
                                    colors = listOf(Color(0x3860A5FA), Color(0x143B82F6), Color.Transparent),
                                    center = center,
                                    radius = r
                                ),
                                radius = r
                            )
                            // Glass core sphere
                            drawCircle(
                                brush = Brush.radialGradient(
                                    colors = listOf(Color(0x30FFFFFF), Color(0x1460A5FA), Color(0x0AFFFFFF)),
                                    center = Offset(center.x - r * 0.16f, center.y - r * 0.18f),
                                    radius = r * 0.68f
                                ),
                                radius = r * 0.62f
                            )
                            drawCircle(
                                color = Color(0x28FFFFFF),
                                radius = r * 0.62f,
                                style = Stroke(width = 1.dp.toPx())
                            )
                            // Subtle orbiting highlight dot
                            val rad = Math.toRadians(orbHighlightAngle.toDouble())
                            val hx = center.x + (r * 0.62f * kotlin.math.cos(rad)).toFloat()
                            val hy = center.y + (r * 0.62f * kotlin.math.sin(rad)).toFloat()
                            drawCircle(
                                color = Color(0xCC93C5FD),
                                radius = 3.2.dp.toPx(),
                                center = Offset(hx, hy)
                            )
                        }
                    }
                    Text(
                        text = greeting,
                        style = MaterialTheme.typography.headlineSmall.copy(fontSize = 24.sp),
                        color = TasksUiTokens.TextPrimary,
                        fontWeight = FontWeight.SemiBold,
                        textAlign = TextAlign.Center
                    )
                    Text(
                        text = "Kya banana hai aaj?",
                        style = MaterialTheme.typography.bodyMedium.copy(fontSize = 15.sp),
                        color = TasksUiTokens.TextSecondary,
                        textAlign = TextAlign.Center
                    )
                }
            }
        } else {
            val displayEntries = remember(taskState.messages) {
                groupTaskTimelineEntries(taskState.messages)
            }
            val lastIsTimeline = displayEntries.lastOrNull() is TaskDisplayEntry.TimelineGroup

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
                contentPadding = PaddingValues(top = 8.dp, bottom = 28.dp)
            ) {
                items(displayEntries, key = { it.key }) { entry ->
                    when (entry) {
                        is TaskDisplayEntry.SingleMessage -> {
                            val msg = entry.message
                            TaskMessageItem(
                                msg = msg,
                                onCopy = {
                                    clipboard.setText(AnnotatedString(msg.text))
                                    onFeedback("Copied to clipboard.")
                                },
                                onPreviewArtifact = { art ->
                                    if (art.mediaType == TaskMediaType.FILE && art.localPath.isNotBlank() && !art.localPath.endsWith(".pdf", ignoreCase = true) && !art.localPath.endsWith(".zip", ignoreCase = true)) {
                                        codePreviewPath = art.localPath
                                    } else {
                                        previewArtifact = art
                                    }
                                },
                                onSaveArtifact = { art ->
                                    scope.launch {
                                        val res = TaskMediaExporter.saveToPublicStorage(context, art)
                                        if (res.isSuccess) {
                                            if (art.mediaType == TaskMediaType.IMAGE) saveToastArtifact = art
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
                                onInfoArtifact = { art -> infoArtifact = art },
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
                            val sessionStartMs = taskState.runningSessionStartMs[taskState.activeSessionId]
                            val cardState = buildTaskAgentProgressState(
                                cardId = entry.steps.firstOrNull()?.id ?: "task_group_${entry.hashCode()}",
                                steps = entry.steps,
                                isRunning = isActiveTail,
                                activeStepLabel = if (isActiveTail) taskState.activeStepLabel else null,
                                liveWorkSteps = if (isActiveTail) taskState.liveWorkSteps else emptyList(),
                                runStartMs = if (isActiveTail) sessionStartMs else null
                            )
                            Column(
                                modifier = Modifier.fillMaxWidth(),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                AgentProgressCard(state = cardState)
                                if (isActiveTail) {
                                    TaskAgentActiveActionsRow(
                                        onDetails = { showTerminalDrawer = true },
                                        onStop = { com.venomai.free.taskagent.TaskAgentRuntimeBridge.orchestrator?.stopActiveTask() }
                                    )
                                }
                            }
                        }
                    }
                }

                if (taskState.isRunning && !lastIsTimeline) {
                    item(key = "task_running_step") {
                        val isImageRun = imageModeEnabled ||
                            taskState.inputMode == TaskInputMode.GENERATE_IMAGE ||
                            (taskState.activeStepLabel?.contains("image", ignoreCase = true) == true)
                        if (isImageRun) {
                            ImageGeneratingDotGrid(
                                stageText = taskState.liveWorkSteps.lastOrNull()?.title ?: taskState.activeStepLabel,
                                realPercent = null,
                                aspectRatio = 1f
                            )
                        } else {
                            val sessionStartMs = taskState.runningSessionStartMs[taskState.activeSessionId]
                            val cardState = buildTaskAgentProgressState(
                                cardId = "task_live_${taskState.activeSessionId}_${sessionStartMs ?: 0L}",
                                steps = emptyList(),
                                isRunning = true,
                                activeStepLabel = taskState.activeStepLabel ?: "Working with Antigravity CLI...",
                                liveWorkSteps = taskState.liveWorkSteps,
                                runStartMs = sessionStartMs
                            )
                            Column(
                                modifier = Modifier.fillMaxWidth(),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                AgentProgressCard(state = cardState)
                                TaskAgentActiveActionsRow(
                                    onDetails = { showTerminalDrawer = true },
                                    onStop = { com.venomai.free.taskagent.TaskAgentRuntimeBridge.orchestrator?.stopActiveTask() }
                                )
                            }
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
                                        .background(Color(0xFF10B981))
                                )
                                Text(
                                    text = "LIVE OUTPUT • ${taskState.config.primaryModel.ifBlank { "ANTIGRAVITY CLI" }.uppercase()}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = ClayColors.AccentBlue,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                            PremiumMarkdownText(
                                markdown = taskState.streamingPreviewText,
                                textColor = ClayColors.TextDark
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
                            .background(Color(0xE610151F))
                            .border(1.dp, Color(0x2EFFFFFF), CircleShape)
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

        // Destructive Action Confirmation Guard Card (Delete / Overwrite / rm)
        val pending = taskState.pendingConfirmation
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

        Spacer(modifier = Modifier.height(8.dp))

        // '+' Mode Menu (Strictly triggers Photo/Camera/File-PDF/Generate Image/Generate Video/Macros)
        // Image Mode active chip OR subtle intent suggestion chip above composer
        if (imageModeEnabled) {
            Row(
                modifier = Modifier
                    .padding(bottom = 6.dp)
                    .clip(CircleShape)
                    .background(Color(0x2460A5FA))
                    .border(1.dp, Color(0x6660A5FA), CircleShape)
                    .clickable { showModeMenu = true }
                    .padding(horizontal = 11.dp, vertical = 5.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text(
                    text = "Image: ${selectedImageStyle.label}",
                    style = MaterialTheme.typography.labelSmall,
                    color = TasksUiTokens.TextPrimary,
                    fontWeight = FontWeight.Medium
                )
                Icon(
                    painter = painterResource(id = R.drawable.ic_close),
                    contentDescription = "Disable Image mode",
                    tint = TasksUiTokens.TextSecondary,
                    modifier = Modifier
                        .size(13.dp)
                        .clickable { imageModeEnabled = false }
                )
            }
        } else if (ImageStyleDirectives.looksLikeImageIntent(inputText)) {
            Row(
                modifier = Modifier
                    .padding(bottom = 6.dp)
                    .clip(CircleShape)
                    .background(TasksUiTokens.GlassAlpha6)
                    .border(1.dp, TasksUiTokens.BorderSubtle, CircleShape)
                    .clickable { imageModeEnabled = true }
                    .padding(horizontal = 11.dp, vertical = 5.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Image mode on karo?",
                    style = MaterialTheme.typography.labelSmall,
                    color = TasksUiTokens.AccentSubtle,
                    fontWeight = FontWeight.Medium
                )
            }
        }

        // Save Toast with 40dp thumbnail + Share button
        val toastArt = saveToastArtifact
        if (toastArt != null) {
            val toastBmp = remember(toastArt.localPath) {
                ImageStudioBitmapOps.decodeSampled(toastArt.localPath, 160)?.asImageBitmap()
            }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 6.dp)
                    .clip(RoundedCornerShape(16.dp))
                    .background(Color(0xF010151F))
                    .border(1.dp, TasksUiTokens.BorderStrong, RoundedCornerShape(16.dp))
                    .padding(horizontal = 10.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                if (toastBmp != null) {
                    Image(
                        bitmap = toastBmp,
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.size(40.dp).clip(RoundedCornerShape(8.dp))
                    )
                }
                Text(
                    text = "Image saved. Share it with someone.",
                    style = MaterialTheme.typography.labelSmall,
                    color = TasksUiTokens.TextPrimary,
                    modifier = Modifier.weight(1f)
                )
                Text(
                    text = "Share",
                    style = MaterialTheme.typography.labelSmall,
                    color = TasksUiTokens.AccentSubtle,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.clickable {
                        saveToastArtifact = null
                        TaskMediaExporter.shareArtifact(context, toastArt)
                            .onFailure { onFeedback("Share failed: ${it.message}") }
                    }
                )
            }
        }

        AnimatedVisibility(visible = showModeMenu) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 8.dp)
                    .claySurface(color = ClayColors.SurfaceWhite, cornerRadius = 22.dp, depth = 8.dp)
                    .padding(10.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                // Image Studio Style Selector (explicit opt-in; off for normal coding tasks)
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text("Image Mode", style = MaterialTheme.typography.labelMedium, color = ClayColors.TextDark, fontWeight = FontWeight.SemiBold)
                        Box(
                            modifier = Modifier
                                .clip(CircleShape)
                                .background(if (imageModeEnabled) Color(0xFF3B82F6) else Color(0xFF1E293B))
                                .clickable { imageModeEnabled = !imageModeEnabled }
                                .padding(horizontal = 12.dp, vertical = 4.dp)
                        ) {
                            Text(if (imageModeEnabled) "ON" else "OFF", color = Color.White, style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold)
                        }
                    }
                    if (imageModeEnabled) {
                        Row(
                            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            ImageStylePreset.values().forEach { preset ->
                                val sel = selectedImageStyle == preset
                                Box(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(12.dp))
                                        .background(if (sel) Color(0x2E60A5FA) else Color(0x14FFFFFF))
                                        .border(1.dp, if (sel) TasksUiTokens.AccentSubtle else TasksUiTokens.BorderSubtle, RoundedCornerShape(12.dp))
                                        .clickable {
                                            selectedImageStyle = preset
                                            if (preset == ImageStylePreset.AS_IS) enhanceImagePrompt = false
                                        }
                                        .padding(horizontal = 10.dp, vertical = 6.dp)
                                ) {
                                    Text(preset.label, style = MaterialTheme.typography.labelSmall, color = if (sel) Color.White else Color(0xFF94A3B8), maxLines = 1)
                                }
                            }
                        }
                        val canToggleEnhance = selectedImageStyle != ImageStylePreset.AS_IS
                        Row(
                            modifier = Modifier
                                .clip(RoundedCornerShape(10.dp))
                                .clickable(enabled = canToggleEnhance) { enhanceImagePrompt = !enhanceImagePrompt }
                                .padding(vertical = 2.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Text(
                                text = "Enhance prompt: ${if (canToggleEnhance && enhanceImagePrompt) "ON" else "OFF"}",
                                style = MaterialTheme.typography.labelSmall,
                                color = if (canToggleEnhance) TasksUiTokens.AccentSubtle else Color(0xFF64748B)
                            )
                        }
                    }
                }
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ModeTile(R.drawable.ic_camera, "Camera", Color(0x1FF59E0B), Color(0x55F59E0B), Color(0xFFD97706), Modifier.weight(1f)) {
                        showModeMenu = false
                        val granted = ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED
                        if (granted) launchCamera() else cameraPermLauncher.launch(Manifest.permission.CAMERA)
                    }
                    ModeTile(R.drawable.ic_image, "Photo", ClayColors.AccentBlue.copy(alpha = 0.14f), ClayColors.AccentBlue.copy(alpha = 0.35f), ClayColors.AccentBlue, Modifier.weight(1f)) {
                        imagePicker.launch("image/*")
                    }
                    ModeTile(R.drawable.ic_attach_file, "File/PDF", Color(0x1F10B981), Color(0x5510B981), Color(0xFF059669), Modifier.weight(1f)) {
                        filePicker.launch(arrayOf("*/*"))
                    }
                }
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ModeTile(R.drawable.ic_spark, "Image Gen", Color(0x1FA855F7), Color(0x55A855F7), Color(0xFF9333EA), Modifier.weight(1f)) {
                        showModeMenu = false
                        onSelectInputMode(TaskInputMode.GENERATE_IMAGE)
                    }
                    ModeTile(R.drawable.ic_video, "Flow Video", Color(0x1FEC4899), Color(0x55EC4899), Color(0xFFDB2777), Modifier.weight(1f)) {
                        showModeMenu = false
                        onSelectInputMode(TaskInputMode.GENERATE_VIDEO)
                    }
                    ModeTile(R.drawable.ic_bolt, "Macros", Color(0x1F0EA5E9), Color(0x550EA5E9), Color(0xFF0284C7), Modifier.weight(1f)) {
                        showModeMenu = false
                        showMacrosRow = !showMacrosRow
                    }
                }
            }
        }

        // Quick Macros Strip
        AnimatedVisibility(visible = showMacrosRow && taskState.config.macros.isNotEmpty()) {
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
                                showMacrosRow = false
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

        // Active Mode Indicator Chip (when Image Gen or Video Gen selected from '+')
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

        if (isProcessingAttachment) {
            Text("Preparing file...", style = MaterialTheme.typography.labelSmall, color = ClayColors.TextMuted, modifier = Modifier.padding(bottom = 4.dp))
        }
        if (!attachNotice.isNullOrBlank()) {
            Text(attachNotice!!, style = MaterialTheme.typography.labelSmall, color = Color(0xFFEF4444), modifier = Modifier.padding(bottom = 4.dp))
        }

        // Pending Attachments Strip
        if (pendingAttachments.isNotEmpty()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(bottom = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                pendingAttachments.forEachIndexed { idx, att ->
                    Row(
                        modifier = Modifier
                            .clip(RoundedCornerShape(14.dp))
                            .background(ClayColors.UserBubbleSky)
                            .border(1.dp, ClayColors.AccentBlue.copy(alpha = 0.35f), RoundedCornerShape(14.dp))
                            .padding(horizontal = 8.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            painter = painterResource(id = if (att.isImage) R.drawable.ic_image else R.drawable.ic_attach_file),
                            contentDescription = null,
                            tint = ClayColors.AccentBlue,
                            modifier = Modifier.size(14.dp)
                        )
                        Text(
                            text = att.displayName,
                            style = MaterialTheme.typography.labelSmall,
                            color = ClayColors.TextDark,
                            maxLines = 1,
                            overflow = TextOverflow.Clip
                        )
                        Icon(
                            painter = painterResource(id = R.drawable.ic_close),
                            contentDescription = "Remove",
                            tint = ClayColors.TextMuted,
                            modifier = Modifier
                                .size(14.dp)
                                .clickable {
                                    pendingAttachments = pendingAttachments.filterIndexed { i, _ -> i != idx }
                                }
                        )
                    }
                }
            }
        }

        // Phase 3: Direct `/` Slash Command Picker (Termux Agy CLI Parity)
        val trimmedSlash = inputText.trimStart()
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
                        .background(Color(0xFF0F172A))
                        .border(1.dp, Color(0xFF1E293B), RoundedCornerShape(16.dp))
                        .padding(6.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    slashCommands.forEach { (cmd, desc, action) ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .background(Color(0xFF172033))
                                .clickable {
                                    inputText = ""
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
                                        "sessions" -> showSessionsModal = true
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
                                color = Color(0xFF38BDF8),
                                fontFamily = FontFamily.Monospace,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = desc,
                                style = MaterialTheme.typography.labelSmall,
                                color = Color(0xFF94A3B8)
                            )
                        }
                    }
                }
            }
        }

        // V2 Glass Pill Composer (radius 28, hairline border + subtle blue focus glow)
        Spacer(modifier = Modifier.height(6.dp))
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(28.dp))
                .background(Color(0x14FFFFFF))
                .border(
                    width = 1.dp,
                    color = if (isComposerFocused) TasksUiTokens.BorderFocus else TasksUiTokens.BorderSubtle,
                    shape = RoundedCornerShape(28.dp)
                )
                .padding(horizontal = 8.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(CircleShape)
                    .background(if (showModeMenu) Color(0xFF38BDF8) else Color(0xFF1E293B))
                    .clickable { showModeMenu = !showModeMenu },
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    painter = painterResource(id = if (showModeMenu) R.drawable.ic_close else R.drawable.ic_add),
                    contentDescription = if (showModeMenu) "Close Menu" else "Attach or Mode",
                    tint = Color(0xFFF8FAFC),
                    modifier = Modifier.size(19.dp)
                )
            }

            OutlinedTextField(
                value = inputText,
                onValueChange = { inputText = it },
                placeholder = {
                    Text(
                        text = if (taskState.inputMode == TaskInputMode.ASK_OR_TASK) "Ask anything or run a task..." else taskState.inputMode.placeholder,
                        style = MaterialTheme.typography.bodyMedium,
                        color = Color(0xFF64748B),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                },
                minLines = 1,
                maxLines = 5,
                shape = RoundedCornerShape(20.dp),
                modifier = Modifier.weight(1f).onFocusChanged { isComposerFocused = it.isFocused },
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

            val canSendNow = inputText.isNotBlank() || pendingAttachments.isNotEmpty()
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(CircleShape)
                    .background(
                        if (canSendNow) {
                            Brush.linearGradient(listOf(TasksUiTokens.AccentStart, TasksUiTokens.AccentEnd))
                        } else {
                            Brush.linearGradient(listOf(Color(0xFF1E293B), Color(0xFF1E293B)))
                        }
                    )
                    .clickable {
                        val txt = inputText.trim()
                        if (txt.isNotBlank() || pendingAttachments.isNotEmpty()) {
                            val toSend = pendingAttachments
                            inputText = ""
                            pendingAttachments = emptyList()
                            showModeMenu = false
                            val finalTxt = if (imageModeEnabled && selectedImageStyle != ImageStylePreset.AS_IS) {
                                txt + ImageStyleDirectives.buildDirective(selectedImageStyle, enhanceImagePrompt)
                            } else txt
                            onSubmitTask(finalTxt, toSend)
                        }
                    },
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    painter = painterResource(id = R.drawable.ic_send),
                    contentDescription = "Send Task",
                    tint = Color(0xFFF8FAFC),
                    modifier = Modifier.size(18.dp)
                )
            }
        }
    }

    // (main Column closed above inside root Box)

    // V2 Left Slide-In Glass History Drawer (82% width, max 360dp, black 50% scrim)
    AnimatedVisibility(
        visible = showHistoryDrawer,
        enter = fadeIn(animationSpec = tween(200)),
        exit = fadeOut(animationSpec = tween(180))
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color(0x80000000))
                .clickable { showHistoryDrawer = false }
        )
    }
    AnimatedVisibility(
        visible = showHistoryDrawer,
        enter = slideInHorizontally(initialOffsetX = { -it }, animationSpec = tween(250, easing = FastOutSlowInEasing)),
        exit = slideOutHorizontally(targetOffsetX = { -it }, animationSpec = tween(220, easing = FastOutSlowInEasing))
    ) {
        val screenWidthDp = LocalConfiguration.current.screenWidthDp.dp
        val drawerWidth = (screenWidthDp * 0.82f).coerceAtMost(360.dp)
        val filteredSessions = remember(taskState.sessions, historySearchQuery) {
            val q = historySearchQuery.trim()
            if (q.isEmpty()) taskState.sessions
            else taskState.sessions.filter { it.title.contains(q, ignoreCase = true) }
        }
        val pinnedSessions = remember(filteredSessions) {
            filteredSessions.filter { it.pinned }.sortedByDescending { it.updatedAtMs }
        }
        val recentSessions = remember(filteredSessions) {
            filteredSessions.filter { !it.pinned }.sortedByDescending { it.updatedAtMs }
        }

        Column(
            modifier = Modifier
                .fillMaxHeight()
                .width(drawerWidth)
                .background(Color(0xF50B0F17))
                .border(1.dp, Color(0x14FFFFFF))
                .clickable(enabled = false) {}
                .padding(horizontal = 14.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            // Top: Full-width New Chat glass button
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .background(TasksUiTokens.GlassAlpha9)
                    .border(1.dp, TasksUiTokens.BorderStrong, RoundedCornerShape(16.dp))
                    .clickable {
                        com.venomai.free.taskagent.TaskAgentRuntimeBridge.orchestrator?.createNewSession()
                        showHistoryDrawer = false
                    }
                    .padding(horizontal = 14.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Icon(
                    painter = painterResource(id = R.drawable.ic_add),
                    contentDescription = "New Chat",
                    tint = TasksUiTokens.AccentSubtle,
                    modifier = Modifier.size(18.dp)
                )
                Text(
                    text = "New Chat",
                    style = MaterialTheme.typography.titleSmall,
                    color = TasksUiTokens.TextPrimary,
                    fontWeight = FontWeight.SemiBold
                )
            }

            // Search bar
            OutlinedTextField(
                value = historySearchQuery,
                onValueChange = { historySearchQuery = it },
                placeholder = {
                    Text(
                        text = "Search sessions...",
                        color = TasksUiTokens.TextMuted,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                },
                singleLine = true,
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier.fillMaxWidth(),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedContainerColor = TasksUiTokens.GlassAlpha6,
                    unfocusedContainerColor = TasksUiTokens.GlassAlpha4,
                    focusedTextColor = TasksUiTokens.TextPrimary,
                    unfocusedTextColor = TasksUiTokens.TextPrimary,
                    focusedBorderColor = TasksUiTokens.BorderFocus,
                    unfocusedBorderColor = TasksUiTokens.BorderSubtle,
                    cursorColor = TasksUiTokens.AccentSubtle
                )
            )

            // Sessions list (Pinned + Recent-first)
            LazyColumn(
                modifier = Modifier.weight(1f).fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                if (pinnedSessions.isEmpty() && recentSessions.isEmpty()) {
                    item(key = "drawer_empty") {
                        Text(
                            text = "Koi session nahi mila",
                            style = MaterialTheme.typography.bodySmall,
                            color = TasksUiTokens.TextMuted,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.fillMaxWidth().padding(vertical = 28.dp)
                        )
                    }
                }
                if (pinnedSessions.isNotEmpty()) {
                    item(key = "drawer_pinned_hdr") {
                        Text(
                            text = "PINNED",
                            style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp, letterSpacing = 0.8.sp),
                            color = TasksUiTokens.TextMuted,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                        )
                    }
                    items(pinnedSessions, key = { "pin_${it.id}" }) { rec ->
                        DrawerSessionRow(
                            rec = rec,
                            isActive = rec.id == taskState.activeSessionId,
                            isRunning = rec.id in taskState.runningSessionIds,
                            nowMs = sessionClockNowMs,
                            menuExpanded = drawerMenuSessionId == rec.id,
                            onSelect = {
                                com.venomai.free.taskagent.TaskAgentRuntimeBridge.orchestrator?.switchSession(rec.id)
                                showHistoryDrawer = false
                            },
                            onOpenMenu = { drawerMenuSessionId = rec.id },
                            onDismissMenu = { drawerMenuSessionId = null },
                            onTogglePin = {
                                com.venomai.free.taskagent.TaskAgentRuntimeBridge.orchestrator?.togglePinSession(rec.id)
                                drawerMenuSessionId = null
                            },
                            onRename = {
                                renameTargetSession = rec
                                renameDraftText = rec.title
                                drawerMenuSessionId = null
                            },
                            onDelete = {
                                pendingDeleteSession = rec
                                drawerMenuSessionId = null
                            }
                        )
                    }
                }
                if (recentSessions.isNotEmpty()) {
                    item(key = "drawer_recent_hdr") {
                        Text(
                            text = "RECENT",
                            style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp, letterSpacing = 0.8.sp),
                            color = TasksUiTokens.TextMuted,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.padding(start = 6.dp, top = if (pinnedSessions.isNotEmpty()) 8.dp else 2.dp, bottom = 2.dp)
                        )
                    }
                    items(recentSessions, key = { "rec_${it.id}" }) { rec ->
                        DrawerSessionRow(
                            rec = rec,
                            isActive = rec.id == taskState.activeSessionId,
                            isRunning = rec.id in taskState.runningSessionIds,
                            nowMs = sessionClockNowMs,
                            menuExpanded = drawerMenuSessionId == rec.id,
                            onSelect = {
                                com.venomai.free.taskagent.TaskAgentRuntimeBridge.orchestrator?.switchSession(rec.id)
                                showHistoryDrawer = false
                            },
                            onOpenMenu = { drawerMenuSessionId = rec.id },
                            onDismissMenu = { drawerMenuSessionId = null },
                            onTogglePin = {
                                com.venomai.free.taskagent.TaskAgentRuntimeBridge.orchestrator?.togglePinSession(rec.id)
                                drawerMenuSessionId = null
                            },
                            onRename = {
                                renameTargetSession = rec
                                renameDraftText = rec.title
                                drawerMenuSessionId = null
                            },
                            onDelete = {
                                pendingDeleteSession = rec
                                drawerMenuSessionId = null
                            }
                        )
                    }
                }
            }

            // Footer: refined gold hairline ADMIN • CREATOR badge + engine status
            HorizontalDivider(color = TasksUiTokens.BorderSubtle)
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (isVerifiedMasterAdmin) {
                    Box(
                        modifier = Modifier
                            .clip(CircleShape)
                            .background(Color(0x14F59E0B))
                            .border(1.dp, TasksUiTokens.GoldHairline, CircleShape)
                            .clickable {
                                showHistoryDrawer = false
                                onOpenAdminCenter()
                            }
                            .padding(horizontal = 10.dp, vertical = 4.dp)
                    ) {
                        Text(
                            text = "ADMIN • CREATOR",
                            style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp, letterSpacing = 0.8.sp),
                            color = TasksUiTokens.GoldText,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(7.dp),
                    modifier = Modifier.padding(horizontal = 2.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(7.dp)
                            .clip(CircleShape)
                            .background(
                                when {
                                    agyOnlineRoot && agyRoot.authenticated -> TasksUiTokens.SuccessGreen
                                    agyOnlineRoot -> Color(0xFFFBBF24)
                                    else -> TasksUiTokens.ErrorRed
                                }
                            )
                    )
                    Text(
                        text = "Antigravity CLI",
                        style = MaterialTheme.typography.labelSmall,
                        color = TasksUiTokens.TextSecondary
                    )
                }
            }
        }
    }

    // V2 Glass Overflow Menu (Engine Info + Actions + Destructive Clear)
    if (showOverflowMenu) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color(0x55000000))
                .clickable { showOverflowMenu = false }
        ) {
            Column(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(top = 6.dp, end = 4.dp)
                    .width(236.dp)
                    .clip(RoundedCornerShape(18.dp))
                    .background(Color(0xF510151F))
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
                    showOverflowMenu = false
                    showTerminalDrawer = true
                }
                OverflowMenuRow(
                    label = "Folder",
                    iconRes = R.drawable.ic_document
                ) {
                    showOverflowMenu = false
                    val rec = activeSessionRecRoot
                    if (rec != null) {
                        folderTargetSession = rec
                        folderDraftText = rec.workspaceDir
                    }
                }
                OverflowMenuRow(
                    label = "Files",
                    iconRes = R.drawable.ic_document,
                    badgeText = "${workspaceSummary.totalFiles}"
                ) {
                    showOverflowMenu = false
                    workspaceRefreshTick++
                    showBigWorkspaceModal = true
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
                    showOverflowMenu = false
                    onOpenTaskSettings()
                }
                OverflowMenuRow(
                    label = "Chat settings",
                    iconRes = R.drawable.ic_chat
                ) {
                    showOverflowMenu = false
                    val rec = activeSessionRecRoot
                    if (rec != null) modelTargetSession = rec else onOpenTaskSettings()
                }
                if (taskState.messages.isNotEmpty()) {
                    HorizontalDivider(color = TasksUiTokens.BorderSubtle, modifier = Modifier.padding(vertical = 4.dp))
                    OverflowMenuRow(
                        label = "Clear chat",
                        iconRes = R.drawable.ic_trash,
                        isDestructive = true
                    ) {
                        showOverflowMenu = false
                        onClearTaskChat()
                    }
                }
            }
        }
    }

    } // End root Box

    // Full-screen Media/File Preview, Download, Info & AI Modify Modal
    val activeArt = previewArtifact
    if (activeArt != null) {
        TaskArtifactPreviewDialog(
            artifact = activeArt,
            onDismiss = { previewArtifact = null },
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

    val activeInfoArt = infoArtifact
    if (activeInfoArt != null) {
        TaskArtifactInfoDialog(
            artifact = activeInfoArt,
            engineLabel = if (taskState.config.primaryProvider == com.venomai.free.taskagent.TaskAiProvider.ANTIGRAVITY_CLI) "Antigravity CLI" else taskState.config.primaryProvider.displayName,
            modelLabel = activeModelRoot,
            effortLabel = activeSessionRecRoot?.effort?.takeIf { it.isNotBlank() },
            modeLabel = taskState.inputMode.name.takeIf { it.isNotBlank() },
            onDismiss = { infoArtifact = null }
        )
    }
}

@Composable
private fun TaskMessageItem(
    msg: TaskChatMessage,
    onCopy: () -> Unit,
    onPreviewArtifact: (TaskMediaArtifact) -> Unit,
    onSaveArtifact: (TaskMediaArtifact) -> Unit,
    onShareArtifact: (TaskMediaArtifact) -> Unit,
    onInfoArtifact: (TaskMediaArtifact) -> Unit = {},
    onStartFreshSession: () -> Unit = {},
    onFeedback: (String) -> Unit = {}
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
                Box(
                    modifier = Modifier
                        .size(22.dp)
                        .clip(CircleShape)
                        .background(Brush.linearGradient(listOf(Color(0x332563EB), Color(0x3338BDF8))))
                        .border(1.dp, Color(0x6638BDF8), CircleShape),
                    contentAlignment = Alignment.Center
                ) {
                    Canvas(modifier = Modifier.size(11.dp)) {
                        val p = Path().apply {
                            moveTo(size.width * 0.5f, 0f)
                            lineTo(size.width, size.height)
                            lineTo(0f, size.height)
                            close()
                        }
                        drawPath(p, color = Color(0xFF38BDF8))
                    }
                }
                Text(
                    text = headerLabel,
                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.sp),
                    color = TasksUiTokens.TextSecondary,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false)
                )
                Text(
                    text = timeStr,
                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.sp),
                    color = TasksUiTokens.TextMuted
                )
                Icon(
                    painter = painterResource(id = R.drawable.ic_copy),
                    contentDescription = "Copy reply",
                    tint = TasksUiTokens.TextMuted,
                    modifier = Modifier
                        .size(14.dp)
                        .clickable(onClick = onCopy)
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
            if (msg.artifacts.isNotEmpty()) {
                Spacer(modifier = Modifier.height(8.dp))
                msg.artifacts.forEach { art ->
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
            val bubbleBorder = if (isUser) Color(0x4D38BDF8) else TasksUiTokens.BorderSubtle

            Column(
                modifier = Modifier
                    .then(
                        if (isUser) {
                            Modifier
                                .widthIn(max = 310.dp)
                                .clip(bubbleShape)
                                .background(bubbleBrush)
                                .border(1.dp, bubbleBorder, bubbleShape)
                                .padding(horizontal = 14.dp, vertical = 11.dp)
                        } else {
                            // V2: Agy replies render FLAT directly on background (no boxed bubble)
                            Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 2.dp, vertical = 2.dp)
                        }
                    ),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                if (msg.text.isNotBlank()) {
                    if (!isUser) {
                        PremiumMarkdownText(
                            markdown = msg.text,
                            textColor = TasksUiTokens.TextPrimary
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

                msg.artifacts.forEach { art ->
                    ArtifactInlineCard(
                        artifact = art,
                        onPreview = { onPreviewArtifact(art) },
                        onSave = { onSaveArtifact(art) },
                        onShare = { onShareArtifact(art) },
                        onInfo = { onInfoArtifact(art) }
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
                Icon(
                    painter = painterResource(id = R.drawable.ic_copy),
                    contentDescription = "Copy message",
                    tint = TasksUiTokens.TextMuted,
                    modifier = Modifier
                        .size(13.dp)
                        .clickable(onClick = onCopy)
                )
            }
        }
    }
}

@Composable
private fun ArtifactInlineCard(
    artifact: TaskMediaArtifact,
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
            val dims = remember(artifact.localPath) {
                runCatching {
                    val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                    BitmapFactory.decodeFile(artifact.localPath, opts)
                    if (opts.outWidth > 0 && opts.outHeight > 0) opts.outWidth to opts.outHeight else null
                }.getOrNull()
            }
            val bmp = remember(artifact.localPath) {
                runCatching { BitmapFactory.decodeFile(artifact.localPath)?.asImageBitmap() }.getOrNull()
            }
            if (bmp != null) {
                val aspect = if (dims != null && dims.second > 0) {
                    (dims.first.toFloat() / dims.second.toFloat()).coerceIn(0.45f, 2.5f)
                } else 1f
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = maxImgHeight)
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
        if (artifact.mediaType == TaskMediaType.IMAGE) {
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
                modifier = Modifier.background(Color(0xFF121826))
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

private fun loadTaskAttachmentFromUri(
    context: android.content.Context,
    uri: Uri,
    forceImage: Boolean
): ChatAttachment? {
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
        } ?: return null

        val isImg = forceImage || mime.startsWith("image/")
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
        )
    }.getOrNull()
}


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
        val elapsed = if (prevTs != null && msg.timestampMs > prevTs!!) msg.timestampMs - prevTs!! else 0L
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
        val elapsed = if (prevTs != null && ls.timestampMs > prevTs!!) ls.timestampMs - prevTs!! else 0L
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
                .background(Color(0xFF161D29))
                .border(0.6.dp, Color(0xFF283344), RoundedCornerShape(8.dp))
                .clickable(onClick = onDetails)
                .padding(horizontal = 10.dp, vertical = 5.dp)
        ) {
            Text(
                text = "Terminal",
                color = Color(0xFF9BA6B8),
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
                                .background(Color(0x14FFFFFF)),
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
                                        .background(Color(0x0FFFFFFF))
                                        .border(1.dp, Color(0x1AFFFFFF), RoundedCornerShape(6.dp))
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
                            .background(Color(0x0FFFFFFF))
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
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 12.dp, top = 0.dp, end = 12.dp, bottom = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    HorizontalDivider(color = Color(0x12FFFFFF))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = if (isRunning) "Elapsed $elapsedText" else "$totalSteps step${if (totalSteps == 1) "" else "s"}",
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontFamily = FontFamily.Monospace,
                                fontSize = 11.sp
                            ),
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
                        val displayLine = if (ls.detail.isNotBlank() && !ls.title.contains(ls.detail)) {
                            "${ls.title} — ${ls.detail}"
                        } else ls.title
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
        isError -> Color(0xFFFB7185)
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
                isError -> Color(0xFFFB7185)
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
                val highlighted = remember(block.content) { highlightCodeSyntax(block.content) }
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(Color(0xFF070A10))
                        .border(1.dp, TasksUiTokens.BorderSubtle, RoundedCornerShape(14.dp))
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(Color(0x0DFFFFFF))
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
                            color = Color(0xFFE2E8F0)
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
                withStyle(SpanStyle(fontWeight = FontWeight.Bold, color = Color(0xFF38BDF8))) {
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
                        color = Color(0xFF38BDF8),
                        background = Color(0x2238BDF8)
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
            .background(Color(0xFF0B1324))
            .border(1.dp, Color(0xFF10B981).copy(alpha = 0.55f), RoundedCornerShape(16.dp))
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
                        .background(Color(0xFF10B981))
                )
                Text(
                    text = "LIVE ON LOCALHOST",
                    style = MaterialTheme.typography.labelSmall,
                    color = Color(0xFF34D399),
                    fontWeight = FontWeight.Bold
                )
            }
            Text(
                text = "Auto-Hosted",
                style = MaterialTheme.typography.labelSmall,
                color = Color(0xFF94A3B8)
            )
        }

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(10.dp))
                .background(Color(0xFF111C33))
                .padding(horizontal = 10.dp, vertical = 7.dp)
        ) {
            Text(
                text = url,
                style = MaterialTheme.typography.labelSmall,
                color = Color(0xFF38BDF8),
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

            if (inspectingFile != null) {
                val f = inspectingFile!!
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
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = if (item.isDirectory) "📁 ${item.name}" else "📄 ${item.name}",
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

    if (deleteTarget != null) {
        val target = deleteTarget!!
        AlertDialog(
            onDismissRequest = { deleteTarget = null },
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
                .background(if (isActive) Color(0x14FFFFFF) else Color.Transparent)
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
            modifier = Modifier.background(Color(0xFF121826))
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

private fun highlightCodeSyntax(code: String): AnnotatedString = buildAnnotatedString {
    append(code)
    val kwRegex = Regex("\\b(fun|val|var|class|object|if|else|when|return|for|while|import|package|private|public|const|let|def|async|await|try|catch|true|false|null|None)\\b")
    val strRegex = Regex("\"[^\"\\n]*\"|'[^'\\n]*'")
    val numRegex = Regex("\\b\\d+(?:\\.\\d+)?\\b")
    val cmtRegex = Regex("(//[^\\n]*|#[^\\n]*)")

    kwRegex.findAll(code).forEach { m ->
        addStyle(SpanStyle(color = Color(0xFF93C5FD), fontWeight = FontWeight.Medium), m.range.first, m.range.last + 1)
    }
    numRegex.findAll(code).forEach { m ->
        addStyle(SpanStyle(color = Color(0xFFFCD34D)), m.range.first, m.range.last + 1)
    }
    strRegex.findAll(code).forEach { m ->
        addStyle(SpanStyle(color = Color(0xFF86EFAC)), m.range.first, m.range.last + 1)
    }
    cmtRegex.findAll(code).forEach { m ->
        addStyle(SpanStyle(color = Color(0xFF64748B)), m.range.first, m.range.last + 1)
    }
}
