package com.venomai.free.ui.screens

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
import com.venomai.free.data.chat.ChatAttachment
import com.venomai.free.taskagent.TaskAgentUiState
import com.venomai.free.taskagent.TaskChatMessage
import com.venomai.free.taskagent.TaskInputMode
import com.venomai.free.taskagent.TaskMacro
import com.venomai.free.taskagent.TaskMediaArtifact
import com.venomai.free.taskagent.TaskMediaExporter
import com.venomai.free.taskagent.TaskMediaType
import com.venomai.free.taskagent.TaskMessageRole
import com.venomai.free.terminal.TerminalFormatters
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
    val SurfaceDark = Color(0xFF0C1322)
    val SurfaceElevated = Color(0xFF111A2E)
    val BorderSubtle = Color(0x1EFFFFFF)
    val BorderFocus = Color(0xFF38BDF8)
    val AccentStart = Color(0xFF2563EB)
    val AccentEnd = Color(0xFF38BDF8)
    val UserBubbleStart = Color(0xFF1E3A5F)
    val UserBubbleEnd = Color(0xFF152945)
    val TextPrimary = Color(0xFFF8FAFC)
    val TextSecondary = Color(0xFFCBD5E1)
    val TextMuted = Color(0xFF94A3B8)
    val SuccessGreen = Color(0xFF10B981)
    val ErrorRed = Color(0xFFFB7185)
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
    modifier: Modifier = Modifier
) {
    val listState = rememberLazyListState()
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
                                    .padding(horizontal = 10.dp, vertical = 6.dp)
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

    if (showHistoryDrawer) {
        val sortedSessions = remember(taskState.sessions, historySearchQuery) {
            val q = historySearchQuery.trim()
            taskState.sessions
                .filter { s ->
                    q.isBlank() ||
                        s.title.contains(q, ignoreCase = true) ||
                        s.workspaceDir.contains(q, ignoreCase = true) ||
                        s.messages.any { it.text.contains(q, ignoreCase = true) }
                }
                .sortedWith(compareByDescending<com.venomai.free.taskagent.AgySessionRecord> { it.pinned }.thenByDescending { it.updatedAtMs })
        }
        val runningSessionsList = sortedSessions.filter { it.id in taskState.runningSessionIds }
        AlertDialog(
            onDismissRequest = { showHistoryDrawer = false },
            containerColor = Color(0xFF090D16),
            titleContentColor = Color(0xFFF8FAFC),
            textContentColor = Color(0xFFCBD5E1),
            title = {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Sessions & Chat History", style = MaterialTheme.typography.titleMedium, color = Color(0xFFF8FAFC), fontWeight = FontWeight.Bold)
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(10.dp))
                            .background(Color(0xFF2563EB))
                            .clickable {
                                com.venomai.free.taskagent.TaskAgentRuntimeBridge.orchestrator?.createNewSession()
                                showHistoryDrawer = false
                                onFeedback("New Agy session created.")
                            }
                            .padding(horizontal = 10.dp, vertical = 5.dp)
                    ) {
                        Text("+ New Chat", style = MaterialTheme.typography.labelSmall, color = Color.White, fontWeight = FontWeight.Bold, softWrap = false)
                    }
                }
            },
            text = {
                Column(
                    modifier = Modifier.fillMaxWidth().heightIn(min = 200.dp, max = 420.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedTextField(
                        value = historySearchQuery,
                        onValueChange = { historySearchQuery = it },
                        singleLine = true,
                        placeholder = { Text("Search sessions or messages", color = Color(0xFF64748B)) },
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
                    Column(
                        modifier = Modifier.fillMaxWidth().weight(1f, fill = false).verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        if (runningSessionsList.isNotEmpty()) {
                            Text(
                                text = "ACTIVE RUNNING (${runningSessionsList.size}/3)",
                                style = MaterialTheme.typography.labelSmall,
                                color = Color(0xFF34D399),
                                fontWeight = FontWeight.Bold
                            )
                            runningSessionsList.forEach { rs ->
                                val elapsedSec = (((sessionClockNowMs - (taskState.runningSessionStartMs[rs.id] ?: sessionClockNowMs)).coerceAtLeast(0L)) / 1000L).toInt()
                                val timerStr = "%02d:%02d".format(elapsedSec / 60, elapsedSec % 60)
                                val stepLbl = taskState.runningSessionStepLabels[rs.id] ?: "Working"
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(12.dp))
                                        .background(Color(0xFF0F1F1C))
                                        .border(1.dp, Color(0xFF10B981), RoundedCornerShape(12.dp))
                                        .clickable {
                                            com.venomai.free.taskagent.TaskAgentRuntimeBridge.orchestrator?.switchSession(rs.id)
                                            showHistoryDrawer = false
                                        }
                                        .padding(10.dp),
                                    verticalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                            Box(modifier = Modifier.size(8.dp).clip(CircleShape).background(Color(0xFF10B981)))
                                            Text(rs.title, style = MaterialTheme.typography.labelMedium, color = Color(0xFFF8FAFC), fontWeight = FontWeight.Bold)
                                        }
                                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                            Text(timerStr, style = MaterialTheme.typography.labelSmall, color = Color(0xFF34D399), fontFamily = FontFamily.Monospace)
                                            Box(
                                                modifier = Modifier
                                                    .clip(RoundedCornerShape(8.dp))
                                                    .background(Color(0xFF7F1D1D))
                                                    .clickable {
                                                        com.venomai.free.taskagent.TaskAgentRuntimeBridge.orchestrator?.stopSession(rs.id) { msg -> onFeedback(msg) }
                                                    }
                                                    .padding(horizontal = 8.dp, vertical = 4.dp)
                                            ) {
                                                Text("Stop", style = MaterialTheme.typography.labelSmall, color = Color(0xFFFCA5A5), fontWeight = FontWeight.Bold, softWrap = false)
                                            }
                                        }
                                    }
                                    Text(stepLbl, style = MaterialTheme.typography.labelSmall, color = Color(0xFF94A3B8))
                                }
                            }
                        }

                        Text(
                            text = "ALL SESSIONS (${sortedSessions.size})",
                            style = MaterialTheme.typography.labelSmall,
                            color = Color(0xFF94A3B8),
                            fontWeight = FontWeight.Bold
                        )
                        if (sortedSessions.isEmpty()) {
                            Text("No matching sessions.", style = MaterialTheme.typography.bodySmall, color = Color(0xFF64748B))
                        }
                        sortedSessions.forEach { s ->
                            val isActive = s.id == taskState.activeSessionId
                            val isRunningHere = s.id in taskState.runningSessionIds
                            val folderShort = s.workspaceDir.takeIf { it.isNotBlank() }?.let { File(it).name.ifBlank { it } } ?: "Default Folder"
                            val modelShort = s.modelId.ifBlank { "Global Model" }
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(if (isActive) Color(0xFF172033) else Color(0xFF0F172A))
                                    .border(1.dp, if (isActive) Color(0xFF38BDF8) else Color(0xFF1E293B), RoundedCornerShape(12.dp))
                                    .clickable {
                                        com.venomai.free.taskagent.TaskAgentRuntimeBridge.orchestrator?.switchSession(s.id)
                                        showHistoryDrawer = false
                                    }
                                    .padding(10.dp),
                                verticalArrangement = Arrangement.spacedBy(5.dp)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                        if (isRunningHere) {
                                            Box(modifier = Modifier.size(7.dp).clip(CircleShape).background(Color(0xFF10B981)))
                                        }
                                        if (s.pinned) {
                                            Text("PIN", style = MaterialTheme.typography.labelSmall, color = Color(0xFFFBBF24), fontWeight = FontWeight.Bold)
                                        }
                                        Text(s.title, style = MaterialTheme.typography.labelMedium, color = Color(0xFFF8FAFC), fontWeight = FontWeight.SemiBold)
                                    }
                                    Text("${s.messages.size} msgs", style = MaterialTheme.typography.labelSmall, color = Color(0xFF64748B), softWrap = false)
                                }
                                Text(
                                    text = "$modelShort • $folderShort",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = Color(0xFF94A3B8)
                                )
                                Row(
                                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Box(
                                        modifier = Modifier.clip(RoundedCornerShape(8.dp)).background(Color(0xFF1E293B))
                                            .clickable { com.venomai.free.taskagent.TaskAgentRuntimeBridge.orchestrator?.togglePinSession(s.id) }
                                            .padding(horizontal = 8.dp, vertical = 4.dp)
                                    ) { Text(if (s.pinned) "Unpin" else "Pin", style = MaterialTheme.typography.labelSmall, color = Color(0xFFFBBF24), softWrap = false) }
                                    Box(
                                        modifier = Modifier.clip(RoundedCornerShape(8.dp)).background(Color(0xFF1E293B))
                                            .clickable { renameTargetSession = s; renameDraftText = s.title }
                                            .padding(horizontal = 8.dp, vertical = 4.dp)
                                    ) { Text("Rename", style = MaterialTheme.typography.labelSmall, color = Color(0xFFE2E8F0), softWrap = false) }
                                    Box(
                                        modifier = Modifier.clip(RoundedCornerShape(8.dp)).background(Color(0xFF1E293B))
                                            .clickable { modelTargetSession = s }
                                            .padding(horizontal = 8.dp, vertical = 4.dp)
                                    ) { Text("Model", style = MaterialTheme.typography.labelSmall, color = Color(0xFF38BDF8), softWrap = false) }
                                    Box(
                                        modifier = Modifier.clip(RoundedCornerShape(8.dp)).background(Color(0xFF1E293B))
                                            .clickable { folderTargetSession = s; folderDraftText = s.workspaceDir }
                                            .padding(horizontal = 8.dp, vertical = 4.dp)
                                    ) { Text("Folder", style = MaterialTheme.typography.labelSmall, color = Color(0xFF34D399), softWrap = false) }
                                    Box(
                                        modifier = Modifier.clip(RoundedCornerShape(8.dp)).background(Color(0xFF3F1D2B))
                                            .clickable { com.venomai.free.taskagent.TaskAgentRuntimeBridge.orchestrator?.deleteSession(s.id) }
                                            .padding(horizontal = 8.dp, vertical = 4.dp)
                                    ) { Text("Delete", style = MaterialTheme.typography.labelSmall, color = Color(0xFFFCA5A5), softWrap = false) }
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showHistoryDrawer = false }) { Text("Close", color = Color(0xFF38BDF8)) }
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

    Column(modifier = modifier.fillMaxSize()) {
        // Ultra-Clean 1-Row Minimal AI Studio Top Bar (Live AGY status + Model pill + Files + Settings)
        val agyTop = taskState.agyBridgeStatus
        val bridgeSvcTop by com.venomai.free.terminal.VenomBridgeService.state.collectAsState()
        val linuxEnvTop by com.venomai.free.terminal.VenomLinuxEnvManager.state.collectAsState()
        val agyOnlineNow = agyTop.bridgeOnline || bridgeSvcTop.bridgeReachable
        val agyStatusColor = when {
            taskState.config.primaryProvider != com.venomai.free.taskagent.TaskAiProvider.ANTIGRAVITY_CLI -> Color(0xFF38BDF8)
            agyOnlineNow && agyTop.authenticated -> Color(0xFF10B981)
            agyOnlineNow -> Color(0xFFF59E0B)
            else -> Color(0xFFEF4444)
        }
        val activeModelLabel = taskState.config.primaryModel
            .ifBlank { taskState.config.primaryProvider.displayName }
            .removePrefix("models/")
        val activeSessionRec = taskState.sessions.firstOrNull { it.id == taskState.activeSessionId }
        val displayedModelLabel = activeSessionRec?.modelId?.takeIf { it.isNotBlank() } ?: activeModelLabel
        val orderedTabs = remember(taskState.sessions) {
            taskState.sessions.sortedWith(
                compareByDescending<com.venomai.free.taskagent.AgySessionRecord> { it.pinned }
                    .thenByDescending { it.updatedAtMs }
            )
        }
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = 8.dp)
                .clip(RoundedCornerShape(16.dp))
                .background(Color(0xFF0F172A))
                .border(1.dp, Color(0xFF1E293B), RoundedCornerShape(16.dp))
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    modifier = Modifier
                        .weight(1f)
                        .clickable(onClick = onOpenTaskSettings)
                        .horizontalScroll(rememberScrollState()),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    val dotPulse = rememberInfiniteTransition(label = "agyDotPulse").animateFloat(
                        initialValue = 0.55f,
                        targetValue = 1.0f,
                        animationSpec = infiniteRepeatable(
                            animation = tween(durationMillis = if (taskState.isRunning) 650 else 1600, easing = LinearEasing),
                            repeatMode = RepeatMode.Reverse
                        ),
                        label = "dotAlpha"
                    )
                    Box(
                        modifier = Modifier
                            .size(9.dp)
                            .clip(CircleShape)
                            .background(agyStatusColor.copy(alpha = dotPulse.value))
                    )
                    Text(
                        text = if (taskState.config.primaryProvider == com.venomai.free.taskagent.TaskAiProvider.ANTIGRAVITY_CLI) "AGY" else "AI",
                        style = MaterialTheme.typography.labelMedium,
                        color = Color(0xFFF8FAFC),
                        fontWeight = FontWeight.Bold,
                        softWrap = false
                    )
                    Text(
                        text = displayedModelLabel,
                        style = MaterialTheme.typography.labelSmall,
                        color = Color(0xFF94A3B8),
                        fontWeight = FontWeight.Medium,
                        softWrap = false
                    )
                }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(10.dp))
                            .background(Color(0xFF2563EB))
                            .clickable {
                                com.venomai.free.taskagent.TaskAgentRuntimeBridge.orchestrator?.createNewSession()
                                onFeedback("New chat session opened.")
                            }
                            .padding(horizontal = 10.dp, vertical = 5.dp)
                    ) {
                        Text(
                            text = "+ New",
                            style = MaterialTheme.typography.labelSmall,
                            color = Color.White,
                            fontWeight = FontWeight.Bold,
                            softWrap = false
                        )
                    }
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(10.dp))
                            .background(Color(0xFF1E293B))
                            .clickable { showHistoryDrawer = true }
                            .padding(horizontal = 10.dp, vertical = 5.dp)
                    ) {
                        val runCnt = taskState.runningSessionIds.size
                        Text(
                            text = if (runCnt > 0) "History ($runCnt live)" else "History",
                            style = MaterialTheme.typography.labelSmall,
                            color = if (runCnt > 0) Color(0xFF34D399) else Color(0xFFE2E8F0),
                            fontWeight = FontWeight.SemiBold,
                            softWrap = false
                        )
                    }
                }
            }
            // Termux-style horizontal Multi-Session Tabs Strip
            if (orderedTabs.isNotEmpty()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    orderedTabs.forEach { tab ->
                        val selected = tab.id == taskState.activeSessionId
                        val running = tab.id in taskState.runningSessionIds
                        val elapsedSec = if (running) {
                            (((sessionClockNowMs - (taskState.runningSessionStartMs[tab.id] ?: sessionClockNowMs)).coerceAtLeast(0L)) / 1000L).toInt()
                        } else 0
                        val timerBadge = if (running) " %02d:%02d".format(elapsedSec / 60, elapsedSec % 60) else ""
                        Row(
                            modifier = Modifier
                                .clip(RoundedCornerShape(10.dp))
                                .background(if (selected) Color(0xFF172554) else Color(0xFF111827))
                                .border(
                                    1.dp,
                                    when {
                                        running -> Color(0xFF10B981)
                                        selected -> Color(0xFF38BDF8)
                                        else -> Color(0xFF1E293B)
                                    },
                                    RoundedCornerShape(10.dp)
                                )
                                .clickable {
                                    com.venomai.free.taskagent.TaskAgentRuntimeBridge.orchestrator?.switchSession(tab.id)
                                }
                                .padding(horizontal = 9.dp, vertical = 5.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(7.dp)
                                    .clip(CircleShape)
                                    .background(
                                        when {
                                            running -> Color(0xFF10B981)
                                            tab.pinned -> Color(0xFFFBBF24)
                                            selected -> Color(0xFF38BDF8)
                                            else -> Color(0xFF475569)
                                        }
                                    )
                            )
                            Text(
                                text = "${tab.title}$timerBadge",
                                style = MaterialTheme.typography.labelSmall,
                                color = if (selected) Color(0xFFF8FAFC) else Color(0xFFCBD5E1),
                                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                softWrap = false
                            )
                            if (orderedTabs.size > 1) {
                                Text(
                                    text = "×",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = Color(0xFF94A3B8),
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier.clickable {
                                        com.venomai.free.taskagent.TaskAgentRuntimeBridge.orchestrator?.deleteSession(tab.id)
                                    }
                                )
                            }
                        }
                    }
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(10.dp))
                            .background(Color(0xFF1E293B))
                            .clickable {
                                com.venomai.free.taskagent.TaskAgentRuntimeBridge.orchestrator?.createNewSession()
                            }
                            .padding(horizontal = 10.dp, vertical = 5.dp)
                    ) {
                        Text("+", style = MaterialTheme.typography.labelSmall, color = Color(0xFF38BDF8), fontWeight = FontWeight.Bold, softWrap = false)
                    }
                }
            }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(10.dp))
                        .background(Color(0xFF1E293B))
                        .clickable { showTerminalDrawer = true }
                        .padding(horizontal = 10.dp, vertical = 6.dp)
                ) {
                    Text(
                        text = "Console",
                        style = MaterialTheme.typography.labelSmall,
                        color = Color(0xFF34D399),
                        fontWeight = FontWeight.SemiBold,
                        softWrap = false
                    )
                }
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(10.dp))
                        .background(Color(0xFF1E293B))
                        .clickable {
                            activeSessionRec?.let {
                                folderTargetSession = it
                                folderDraftText = it.workspaceDir
                            }
                        }
                        .padding(horizontal = 10.dp, vertical = 6.dp)
                ) {
                    val fName = activeSessionRec?.workspaceDir?.takeIf { it.isNotBlank() }?.let { File(it).name.ifBlank { "Folder" } } ?: "Folder"
                    Text(
                        text = fName,
                        style = MaterialTheme.typography.labelSmall,
                        color = Color(0xFFFBBF24),
                        fontWeight = FontWeight.SemiBold,
                        softWrap = false
                    )
                }
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(10.dp))
                        .background(Color(0xFF1E293B))
                        .clickable { showBigWorkspaceModal = true }
                        .padding(horizontal = 10.dp, vertical = 6.dp)
                ) {
                    Text(
                        text = "Files (${workspaceSummary.totalFiles})",
                        style = MaterialTheme.typography.labelSmall,
                        color = Color(0xFFE2E8F0),
                        fontWeight = FontWeight.SemiBold,
                        softWrap = false
                    )
                }
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(10.dp))
                        .background(Color(0xFF1E293B))
                        .clickable(onClick = onOpenTaskSettings)
                        .padding(horizontal = 10.dp, vertical = 6.dp)
                ) {
                    Text(
                        text = "Settings",
                        style = MaterialTheme.typography.labelSmall,
                        color = Color(0xFF38BDF8),
                        fontWeight = FontWeight.SemiBold,
                        softWrap = false
                    )
                }
            }
        }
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
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
                contentAlignment = Alignment.Center
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(24.dp))
                        .background(Color(0xFF0F172A))
                        .border(1.dp, Color(0xFF1E293B), RoundedCornerShape(24.dp))
                        .padding(horizontal = 20.dp, vertical = 24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Box(
                        modifier = Modifier
                            .size(52.dp)
                            .clip(CircleShape)
                            .background(Brush.linearGradient(listOf(Color(0x282563EB), Color(0x2838BDF8))))
                            .border(1.dp, Color(0x5538BDF8), CircleShape),
                        contentAlignment = Alignment.Center
                    ) {
                        Canvas(modifier = Modifier.size(24.dp)) {
                            val w = size.width
                            val h = size.height
                            val p = Path().apply {
                                moveTo(w * 0.25f, h * 0.30f)
                                lineTo(w * 0.50f, h * 0.50f)
                                lineTo(w * 0.25f, h * 0.70f)
                            }
                            drawPath(
                                path = p,
                                color = Color(0xFF38BDF8),
                                style = Stroke(width = 2.6f * density, cap = StrokeCap.Round, join = StrokeJoin.Round)
                            )
                            drawLine(
                                color = Color(0xFFE2E8F0),
                                start = Offset(w * 0.54f, h * 0.70f),
                                end = Offset(w * 0.80f, h * 0.70f),
                                strokeWidth = 2.4f * density,
                                cap = StrokeCap.Round
                            )
                        }
                    }
                    Spacer(modifier = Modifier.height(12.dp))
                    Text(
                        text = "Kya banana hai?",
                        style = MaterialTheme.typography.titleLarge,
                        color = TasksUiTokens.TextPrimary,
                        fontWeight = FontWeight.Bold
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = "Website, bug fix, script ya repo inspection — chip tap karke sirf prompt prefill hoga.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = TasksUiTokens.TextMuted,
                        textAlign = TextAlign.Center
                    )
                    Spacer(modifier = Modifier.height(18.dp))

                    val starters = listOf(
                        "Website banao" to "Build a modern responsive portfolio website in my workspace and launch live preview.",
                        "Bug fix karo" to "Inspect my workspace project files, identify any errors, and fix them cleanly.",
                        "APK build karo" to "Check my Android project build configuration and help verify a clean APK build.",
                        "Code explain karo" to "Inspect the main files in my workspace and explain the architecture clearly."
                    )
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        starters.chunked(2).forEach { pair ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                pair.forEach { (chipTitle, chipPrompt) ->
                                    Box(
                                        modifier = Modifier
                                            .weight(1f)
                                            .clip(RoundedCornerShape(14.dp))
                                            .background(Color(0xFF1E293B))
                                            .border(1.dp, Color(0xFF334155), RoundedCornerShape(14.dp))
                                            .clickable { inputText = chipPrompt }
                                            .padding(horizontal = 12.dp, vertical = 12.dp),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Text(
                                            text = chipTitle,
                                            style = MaterialTheme.typography.labelMedium,
                                            color = Color(0xFFE2E8F0),
                                            fontWeight = FontWeight.Medium
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        } else {
            val displayEntries = remember(taskState.messages) {
                groupTaskTimelineEntries(taskState.messages)
            }
            val lastIsTimeline = displayEntries.lastOrNull() is TaskDisplayEntry.TimelineGroup

            LazyColumn(
                state = listState,
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(12.dp),
                contentPadding = PaddingValues(vertical = 8.dp)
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
                                        onFeedback(res.getOrElse { "Save failed: ${it.message}" })
                                    }
                                },
                                onShareArtifact = { art ->
                                    TaskMediaExporter.shareArtifact(context, art)
                                        .onFailure { onFeedback("Share failed: ${it.message}") }
                                }
                            )
                        }
                        is TaskDisplayEntry.TimelineGroup -> {
                            val isActiveTail = taskState.isRunning && entry == displayEntries.lastOrNull()
                            GeminiThinkingTimelineCard(
                                steps = entry.steps,
                                isRunning = isActiveTail,
                                activeStepLabel = if (isActiveTail) taskState.activeStepLabel else null,
                                liveWorkSteps = if (isActiveTail) taskState.liveWorkSteps else emptyList()
                            )
                        }
                    }
                }

                if (taskState.isRunning && !lastIsTimeline) {
                    item(key = "task_running_step") {
                        GeminiThinkingTimelineCard(
                            steps = emptyList(),
                            isRunning = true,
                            activeStepLabel = taskState.activeStepLabel ?: "Working with Antigravity CLI...",
                            liveWorkSteps = taskState.liveWorkSteps
                        )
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
        AnimatedVisibility(visible = showModeMenu) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 8.dp)
                    .claySurface(color = ClayColors.SurfaceWhite, cornerRadius = 22.dp, depth = 8.dp)
                    .padding(10.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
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
                            .padding(horizontal = 10.dp, vertical = 6.dp),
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

        // Minimal AI Studio Floating Pill Composer
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(28.dp))
                .background(Color(0xFF0F172A))
                .border(1.dp, Color(0xFF1E293B), RoundedCornerShape(28.dp))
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
                modifier = Modifier.weight(1f),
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
                            onSubmitTask(txt, toSend)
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

    // Full-screen Media/File Preview, Download & AI Modify Modal
    val activeArt = previewArtifact
    if (activeArt != null) {
        TaskArtifactPreviewDialog(
            artifact = activeArt,
            onDismiss = { previewArtifact = null },
            onFeedback = onFeedback,
            onRegeneratePrompt = onRegenerateMedia,
            onModifyFileWithAi = onModifyFileWithAi
        )
    }
}

@Composable
private fun TaskMessageItem(
    msg: TaskChatMessage,
    onCopy: () -> Unit,
    onPreviewArtifact: (TaskMediaArtifact) -> Unit,
    onSaveArtifact: (TaskMediaArtifact) -> Unit,
    onShareArtifact: (TaskMediaArtifact) -> Unit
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

        val bubbleShape = if (isUser) {
            RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp, bottomStart = 20.dp, bottomEnd = 6.dp)
        } else {
            RoundedCornerShape(topStart = 6.dp, topEnd = 20.dp, bottomStart = 20.dp, bottomEnd = 20.dp)
        }
        val bubbleBrush = when {
            msg.isError -> Brush.linearGradient(listOf(Color(0x2EEF4444), Color(0x227F1D1D)))
            isUser -> Brush.linearGradient(listOf(TasksUiTokens.UserBubbleStart, TasksUiTokens.UserBubbleEnd))
            else -> Brush.linearGradient(listOf(TasksUiTokens.SurfaceElevated, TasksUiTokens.SurfaceDark))
        }
        val bubbleBorder = when {
            msg.isError -> Color(0x66EF4444)
            isUser -> Color(0x4D38BDF8)
            else -> TasksUiTokens.BorderSubtle
        }

        Column(
            modifier = Modifier
                .then(if (isUser) Modifier.widthIn(max = 310.dp) else Modifier.fillMaxWidth(0.94f))
                .clip(bubbleShape)
                .background(bubbleBrush)
                .border(1.dp, bubbleBorder, bubbleShape)
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            if (msg.text.isNotBlank()) {
                if (!isUser && !msg.isError) {
                    PremiumMarkdownText(
                        markdown = msg.text,
                        textColor = TasksUiTokens.TextPrimary
                    )
                } else {
                    Text(
                        text = msg.text,
                        style = MaterialTheme.typography.bodyMedium.copy(fontSize = 15.sp, lineHeight = 22.sp),
                        color = if (msg.isError) Color(0xFFFECACA) else TasksUiTokens.TextPrimary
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
                    onShare = { onShareArtifact(art) }
                )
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
    onShare: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(ClayColors.UserBubbleSky.copy(alpha = 0.45f))
            .border(1.dp, ClayColors.AccentBlue.copy(alpha = 0.25f), RoundedCornerShape(16.dp))
            .clickable(onClick = onPreview)
            .padding(10.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        if (artifact.mediaType == TaskMediaType.IMAGE) {
            val bmp = remember(artifact.localPath) {
                runCatching { BitmapFactory.decodeFile(artifact.localPath)?.asImageBitmap() }.getOrNull()
            }
            if (bmp != null) {
                Image(
                    bitmap = bmp,
                    contentDescription = artifact.displayName,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(170.dp)
                        .clip(RoundedCornerShape(12.dp))
                )
            }
        }

        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            val ext = artifact.displayName.substringAfterLast('.', artifact.mediaType.name).uppercase().take(4)
            val badgeColor = when (ext) {
                "PDF" -> Color(0xFFDC2626)
                "ZIP" -> Color(0xFFD97706)
                "HTML", "HTM" -> Color(0xFF0891B2)
                "TXT", "MD", "RTF" -> Color(0xFF059669)
                "JSON", "CSV", "PY", "JS", "SH", "SQL" -> Color(0xFF7C3AED)
                else -> Color(0xFF2563EB)
            }
            Box(
                modifier = Modifier
                    .size(width = 40.dp, height = 36.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(badgeColor.copy(alpha = 0.18f))
                    .border(1.dp, badgeColor.copy(alpha = 0.5f), RoundedCornerShape(10.dp)),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = ext,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.ExtraBold,
                    color = badgeColor
                )
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = artifact.displayName,
                    style = MaterialTheme.typography.labelLarge,
                    color = ClayColors.TextDark,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Clip
                )
                Text(
                    text = "$ext • ${TerminalFormatters.formatBytes(artifact.sizeBytes)} • Sandbox",
                    style = MaterialTheme.typography.labelSmall,
                    color = ClayColors.TextMuted
                )
            }
        }

        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            MiniCardButton(
                label = when (artifact.mediaType) {
                    TaskMediaType.VIDEO -> "Play"
                    TaskMediaType.IMAGE -> "Preview"
                    else -> "Open / Modify"
                },
                onClick = onPreview
            )
            MiniCardButton("Download", onClick = onSave)
            MiniCardButton("Share", onClick = onShare)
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
private fun GeminiThinkingTimelineCard(
    steps: List<TaskChatMessage>,
    isRunning: Boolean,
    activeStepLabel: String?,
    liveWorkSteps: List<com.venomai.free.taskagent.LiveWorkStep> = emptyList()
) {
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
    val latestLive = liveWorkSteps.lastOrNull()
    val liveActionText = latestLive?.let { st ->
        if (st.detail.isNotBlank()) "${st.title}: ${st.detail.take(42)}" else st.title
    }
    val totalSteps = (steps.size + liveWorkSteps.size).coerceAtLeast(1)
    val headerTitle = when {
        isRunning -> liveActionText ?: activeStepLabel?.takeIf { it.isNotBlank() } ?: "Working with Agy..."
        totalSteps == 1 -> "Completed 1 step"
        else -> "Completed $totalSteps steps"
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 2.dp)
    ) {
        // Minimal 1-line live progress pill (tap to expand/collapse full live step logs)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(14.dp))
                .background(Color(0xFF0F172A))
                .border(1.dp, Color(0xFF1E293B), RoundedCornerShape(14.dp))
                .clickable { userToggled = !expanded }
                .padding(horizontal = 12.dp, vertical = 9.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                modifier = Modifier.weight(1f),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (isRunning) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(15.dp),
                        strokeWidth = 2.dp,
                        color = Color(0xFF38BDF8)
                    )
                } else {
                    Box(
                        modifier = Modifier
                            .size(18.dp)
                            .clip(CircleShape)
                            .background(Color(0x2210B981))
                            .border(1.dp, Color(0x6610B981), CircleShape),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            painter = painterResource(id = R.drawable.ic_check),
                            contentDescription = "Completed",
                            tint = Color(0xFF34D399),
                            modifier = Modifier.size(11.dp)
                        )
                    }
                }
                Text(
                    text = headerTitle,
                    style = MaterialTheme.typography.labelMedium,
                    color = Color(0xFFE2E8F0),
                    fontWeight = FontWeight.Medium
                )
            }
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.padding(start = 8.dp)
            ) {
                if (isRunning) {
                    Text(
                        text = elapsedText,
                        style = MaterialTheme.typography.labelSmall,
                        color = Color(0xFF94A3B8),
                        fontFamily = FontFamily.Monospace
                    )
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .background(Color(0x33EF4444))
                            .clickable {
                                com.venomai.free.taskagent.TaskAgentRuntimeBridge.orchestrator?.stopActiveTask()
                            }
                            .padding(horizontal = 8.dp, vertical = 3.dp)
                    ) {
                        Text(
                            text = "Stop",
                            style = MaterialTheme.typography.labelSmall,
                            color = Color(0xFFF87171),
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
                Text(
                    text = if (expanded) "Hide" else "Details",
                    style = MaterialTheme.typography.labelSmall,
                    color = Color(0xFF38BDF8),
                    fontWeight = FontWeight.SemiBold
                )
            }
        }

        if (isRunning) {
            LinearProgressIndicator(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 10.dp)
                    .height(2.dp)
                    .clip(CircleShape),
                color = Color(0xFF38BDF8),
                trackColor = Color(0xFF1E293B)
            )
        }
        AnimatedVisibility(visible = expanded) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 6.dp, top = 4.dp, end = 6.dp, bottom = 4.dp)
            ) {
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
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(Color(0xFF060A12))
                        .border(1.dp, Color(0x26FFFFFF), RoundedCornerShape(14.dp))
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(Color(0xFF0F172A))
                            .padding(horizontal = 10.dp, vertical = 5.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "CODE",
                            style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp, letterSpacing = 0.8.sp),
                            color = Color(0xFF94A3B8),
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = "Copy",
                            style = MaterialTheme.typography.labelSmall,
                            color = Color(0xFF38BDF8),
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.clickable {
                                cbClip.setText(AnnotatedString(block.content))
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
                            text = block.content,
                            style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace, lineHeight = 19.sp),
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
