package com.venomai.free.antigravity.ui

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.webkit.WebChromeClient
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.venomai.free.antigravity.AgentToolExecution
import com.venomai.free.antigravity.AntigravityAuthMode
import com.venomai.free.antigravity.AntigravityMessage
import com.venomai.free.antigravity.AntigravityRoute
import com.venomai.free.antigravity.AntigravityTemplate
import com.venomai.free.antigravity.AntigravityUiState
import com.venomai.free.antigravity.AntigravityViewModel
import com.venomai.free.data.storage.AppStoragePermissions
import com.venomai.free.data.wakeword.VenomOverlayController
import com.venomai.free.ui.theme.VenomColors

// 1. Developer Console Style Autonomous Agent Chat Screen
@Composable
fun AntigravityChatScreen(
    state: AntigravityUiState,
    viewModel: AntigravityViewModel
) {
    val session = state.activeSession()
    val messages = session?.messages.orEmpty()
    val listState = rememberLazyListState()

    var inputText by remember { mutableStateOf("") }
    var attachedImageUri by remember { mutableStateOf<Uri?>(null) }
    val attachedFiles = remember { mutableStateListOf<String>() }
    var showFilePicker by remember { mutableStateOf(false) }

    val imagePickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.GetContent()
    ) { uri ->
        if (uri != null) attachedImageUri = uri
    }

    LaunchedEffect(messages.size, state.isAgentRunning) {
        if (messages.isNotEmpty()) {
            listState.animateScrollToItem(messages.lastIndex)
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .imePadding()
            .padding(horizontal = 12.dp, vertical = 6.dp)
    ) {
        // Quick IDE Navigation & Auto-Context Strip
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            ConsoleChip("Terminal >_", VenomColors.EmeraldAccent) { viewModel.navigate(AntigravityRoute.TERMINAL) }
            ConsoleChip("Files (${state.projectFiles.count { !it.isDirectory }})", VenomColors.CyanAccent) { viewModel.navigate(AntigravityRoute.FILES) }
            ConsoleChip(if (state.isPreviewRunning) "Preview • LIVE" else "Preview", VenomColors.VioletAccent) { viewModel.navigate(AntigravityRoute.PREVIEW) }
            ConsoleChip("Quota (${state.usage.totalTokensToday}t)", VenomColors.AmberAccent) { viewModel.navigate(AntigravityRoute.ACCOUNT_QUOTA) }
        }

        Spacer(modifier = Modifier.height(8.dp))

        if (!state.account.hasValidCredential()) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(VenomColors.AmberAccent.copy(alpha = 0.14f))
                    .border(1.dp, VenomColors.AmberAccent.copy(alpha = 0.6f), RoundedCornerShape(12.dp))
                    .clickable { viewModel.navigate(AntigravityRoute.ACCOUNT_QUOTA) }
                    .padding(10.dp)
            ) {
                Text(
                    text = "Sign in with Chrome (Google OAuth) or add a Free Gemini API Key to run Antigravity Agent → Tap here",
                    style = MaterialTheme.typography.labelMedium,
                    color = VenomColors.AmberAccent,
                    fontWeight = FontWeight.SemiBold
                )
            }
            Spacer(modifier = Modifier.height(8.dp))
        }

        // Message Stream
        LazyColumn(
            state = listState,
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            if (messages.isEmpty()) {
                item {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(16.dp))
                            .background(VenomColors.GlassFillStrong)
                            .border(1.dp, VenomColors.GlassBorder, RoundedCornerShape(16.dp))
                            .padding(16.dp)
                    ) {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(
                                text = "ANTIGRAVITY AUTONOMOUS CODING AGENT",
                                style = MaterialTheme.typography.labelMedium,
                                fontFamily = FontFamily.Monospace,
                                color = VenomColors.CyanAccent,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = "Active Workspace: ${state.activeProject?.name ?: "None"} (${state.activeProject?.templateId ?: ""})\nOpen File: ${state.openFilePath.ifBlank { "none" }}",
                                style = MaterialTheme.typography.bodySmall,
                                fontFamily = FontFamily.Monospace,
                                color = VenomColors.TextSecondary
                            )
                            Text(
                                text = "Try asking:\n• Build a full React 18 SaaS dashboard with charts & dark mode\n• Install lodash via npm and create a utility demo\n• Inspect all files, fix errors, and start live preview",
                                style = MaterialTheme.typography.bodySmall,
                                color = VenomColors.TextPrimary
                            )
                        }
                    }
                }
            } else {
                items(messages, key = { it.id }) { msg ->
                    AgentConsoleMessageCard(msg = msg)
                }
            }

            if (state.isAgentRunning) {
                item {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(VenomColors.CyanAccent.copy(alpha = 0.12f))
                            .border(1.dp, VenomColors.CyanAccent.copy(alpha = 0.45f), RoundedCornerShape(12.dp))
                            .padding(10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(16.dp),
                            strokeWidth = 2.dp,
                            color = VenomColors.CyanAccent
                        )
                        Text(
                            text = state.agentLiveStatus.ifBlank { "Agent executing..." },
                            style = MaterialTheme.typography.labelMedium,
                            fontFamily = FontFamily.Monospace,
                            color = VenomColors.CyanAccent
                        )
                    }
                }
            }
        }

        // Attached Chips Row
        if (attachedImageUri != null || attachedFiles.isNotEmpty() || state.openFilePath.isNotBlank()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 4.dp)
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                if (state.openFilePath.isNotBlank()) {
                    ConsoleChip("Auto: ${state.openFilePath}", VenomColors.TextSecondary) {}
                }
                if (attachedImageUri != null) {
                    ConsoleChip("Img: ${attachedImageUri?.lastPathSegment ?: "photo"} ×", VenomColors.EmeraldAccent) {
                        attachedImageUri = null
                    }
                }
                attachedFiles.forEach { f ->
                    ConsoleChip("@$f ×", VenomColors.CyanAccent) { attachedFiles.remove(f) }
                }
            }
        }

        // Input Composer
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 4.dp, bottom = 4.dp),
            verticalAlignment = Alignment.Bottom,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            OutlinedButton(
                onClick = { showFilePicker = true },
                shape = RoundedCornerShape(12.dp),
                border = BorderStroke(1.dp, VenomColors.GlassBorder),
                modifier = Modifier.height(48.dp)
            ) {
                Text("@", color = VenomColors.CyanAccent, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold)
            }
            OutlinedButton(
                onClick = { imagePickerLauncher.launch("image/*") },
                shape = RoundedCornerShape(12.dp),
                border = BorderStroke(1.dp, VenomColors.GlassBorder),
                modifier = Modifier.height(48.dp)
            ) {
                Text("+", color = VenomColors.EmeraldAccent, fontWeight = FontWeight.Bold)
            }
            OutlinedTextField(
                value = inputText,
                onValueChange = { inputText = it },
                placeholder = { Text("Command Antigravity Agent...", style = MaterialTheme.typography.bodySmall) },
                modifier = Modifier.weight(1f),
                maxLines = 4,
                shape = RoundedCornerShape(14.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = VenomColors.CyanAccent,
                    unfocusedBorderColor = VenomColors.GlassBorder,
                    focusedTextColor = VenomColors.TextPrimary,
                    unfocusedTextColor = VenomColors.TextPrimary
                )
            )
            Button(
                onClick = {
                    val prompt = inputText.trim()
                    if (prompt.isNotEmpty()) {
                        viewModel.sendAgentMessage(
                            prompt = prompt,
                            attachedFiles = attachedFiles.toList(),
                            attachedImageUri = attachedImageUri
                        )
                        inputText = ""
                        attachedImageUri = null
                        attachedFiles.clear()
                    }
                },
                enabled = !state.isAgentRunning && inputText.isNotBlank(),
                shape = RoundedCornerShape(14.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = VenomColors.CyanAccent,
                    contentColor = VenomColors.onAccent(VenomColors.CyanAccent)
                ),
                modifier = Modifier.height(48.dp)
            ) {
                Text("Run", fontWeight = FontWeight.Bold)
            }
        }
    }

    if (showFilePicker) {
        AlertDialog(
            onDismissRequest = { showFilePicker = false },
            containerColor = VenomColors.DeepSpace,
            title = { Text("Attach Workspace File (@file)", color = VenomColors.TextPrimary) },
            text = {
                Column(
                    modifier = Modifier.verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    state.projectFiles.filter { !it.isDirectory }.forEach { file ->
                        val picked = file.relativePath in attachedFiles
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .background(if (picked) VenomColors.CyanAccent.copy(alpha = 0.16f) else VenomColors.GlassFillStrong)
                                .clickable {
                                    if (picked) attachedFiles.remove(file.relativePath) else attachedFiles.add(file.relativePath)
                                }
                                .padding(10.dp)
                        ) {
                            Text(
                                text = "${if (picked) "✓ " else ""}${file.relativePath}",
                                color = VenomColors.TextPrimary,
                                fontFamily = FontFamily.Monospace,
                                style = MaterialTheme.typography.bodySmall
                            )
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showFilePicker = false }) {
                    Text("Done", color = VenomColors.CyanAccent)
                }
            }
        )
    }
}

@Composable
private fun AgentConsoleMessageCard(msg: AntigravityMessage) {
    val isUser = msg.role == "user"
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(if (isUser) VenomColors.VioletAccent.copy(alpha = 0.14f) else VenomColors.GlassFillStrong)
            .border(
                1.dp,
                if (isUser) VenomColors.VioletAccent.copy(alpha = 0.45f) else VenomColors.GlassBorder,
                RoundedCornerShape(14.dp)
            )
            .padding(12.dp)
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = if (isUser) "USER >" else "ANTIGRAVITY AGENT",
                    style = MaterialTheme.typography.labelSmall,
                    fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.Bold,
                    color = if (isUser) VenomColors.VioletAccent else VenomColors.CyanAccent
                )
                msg.tokenUsage?.let { tok ->
                    if (tok.totalTokens > 0) {
                        Text(
                            text = "${tok.promptTokens}in / ${tok.outputTokens}out (${tok.totalTokens}t)",
                            style = MaterialTheme.typography.labelSmall,
                            fontFamily = FontFamily.Monospace,
                            color = VenomColors.TextMuted
                        )
                    }
                }
            }

            if (msg.toolExecutions.isNotEmpty()) {
                msg.toolExecutions.forEach { tool ->
                    ToolExecutionConsoleBlock(tool)
                }
            }

            if (msg.text.isNotBlank()) {
                Text(
                    text = msg.text,
                    style = MaterialTheme.typography.bodySmall,
                    color = VenomColors.TextPrimary
                )
            }
        }
    }
}

@Composable
private fun ToolExecutionConsoleBlock(tool: AgentToolExecution) {
    var expanded by remember { mutableStateOf(false) }
    val accent = if (tool.isError) VenomColors.CrimsonAccent else VenomColors.EmeraldAccent
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .background(Color(0xFF0A0E14))
            .border(1.dp, accent.copy(alpha = 0.45f), RoundedCornerShape(10.dp))
            .clickable { expanded = !expanded }
            .padding(8.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = "${if (tool.isError) "✗" else "✓"} ${tool.toolName}(${tool.argsSummary.take(36)})",
                style = MaterialTheme.typography.labelSmall,
                fontFamily = FontFamily.Monospace,
                color = accent,
                modifier = Modifier.weight(1f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = "${tool.durationMs}ms ${if (expanded) "▲" else "▼"}",
                style = MaterialTheme.typography.labelSmall,
                fontFamily = FontFamily.Monospace,
                color = VenomColors.TextMuted
            )
        }
        if (expanded && tool.output.isNotBlank()) {
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = tool.output,
                style = MaterialTheme.typography.labelSmall,
                fontFamily = FontFamily.Monospace,
                color = VenomColors.TextSecondary
            )
        }
    }
}

@Composable
private fun ConsoleChip(label: String, accent: Color, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(999.dp))
            .background(VenomColors.GlassFillStrong)
            .border(1.dp, accent.copy(alpha = 0.55f), RoundedCornerShape(999.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 6.dp)
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            fontFamily = FontFamily.Monospace,
            color = accent,
            fontWeight = FontWeight.Bold
        )
    }
}

// 2. Saved Sessions History Screen
@Composable
fun AntigravityHistoryScreen(state: AntigravityUiState, viewModel: AntigravityViewModel) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Button(
            onClick = { viewModel.createNewSession() },
            modifier = Modifier.fillMaxWidth(),
            colors = ButtonDefaults.buttonColors(containerColor = VenomColors.CyanAccent, contentColor = VenomColors.onAccent(VenomColors.CyanAccent)),
            shape = RoundedCornerShape(14.dp)
        ) {
            Text("+ Start New Coding Chat", fontWeight = FontWeight.Bold)
        }

        LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            items(state.sessions, key = { it.id }) { sess ->
                val isCurrent = sess.id == state.activeSessionId
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(if (isCurrent) VenomColors.CyanAccent.copy(alpha = 0.14f) else VenomColors.GlassFillStrong)
                        .border(1.dp, if (isCurrent) VenomColors.CyanAccent else VenomColors.GlassBorder, RoundedCornerShape(14.dp))
                        .clickable { viewModel.selectSession(sess.id) }
                        .padding(12.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = sess.title,
                                style = MaterialTheme.typography.titleSmall,
                                color = VenomColors.TextPrimary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = "${sess.messages.size} messages • ${sess.modelId}",
                                style = MaterialTheme.typography.labelSmall,
                                fontFamily = FontFamily.Monospace,
                                color = VenomColors.TextSecondary
                            )
                        }
                        TextButton(onClick = { viewModel.deleteSession(sess.id) }) {
                            Text("Delete", color = VenomColors.CrimsonAccent, style = MaterialTheme.typography.labelSmall)
                        }
                    }
                }
            }
        }
    }
}

// 3. Projects & Multi-Stack Templates Screen
@Composable
fun AntigravityProjectsScreen(state: AntigravityUiState, viewModel: AntigravityViewModel) {
    var newProjectName by remember { mutableStateOf("") }
    var selectedTemplate by remember { mutableStateOf(AntigravityTemplate.REACT_18) }

    val zipImportLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) viewModel.importZipProject(uri)
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(16.dp))
                .background(VenomColors.GlassFillStrong)
                .border(1.dp, VenomColors.CyanAccent.copy(alpha = 0.5f), RoundedCornerShape(16.dp))
                .padding(14.dp)
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("Create Multi-Stack Project", style = MaterialTheme.typography.titleMedium, color = VenomColors.TextPrimary, fontWeight = FontWeight.Bold)
                OutlinedTextField(
                    value = newProjectName,
                    onValueChange = { newProjectName = it },
                    label = { Text("Project Name") },
                    placeholder = { Text("e.g. pulse-dashboard") },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp)
                )
                AntigravityTemplate.entries.forEach { tpl ->
                    val picked = tpl == selectedTemplate
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(if (picked) VenomColors.CyanAccent.copy(alpha = 0.16f) else VenomColors.DeepSpace.copy(alpha = 0.5f))
                            .border(1.dp, if (picked) VenomColors.CyanAccent else VenomColors.GlassBorder, RoundedCornerShape(12.dp))
                            .clickable { selectedTemplate = tpl }
                            .padding(10.dp)
                    ) {
                        Column {
                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                Text(tpl.label, color = VenomColors.TextPrimary, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.bodyMedium)
                                Text(tpl.badge, color = VenomColors.CyanAccent, fontFamily = FontFamily.Monospace, style = MaterialTheme.typography.labelSmall)
                            }
                            Text(tpl.description, color = VenomColors.TextSecondary, style = MaterialTheme.typography.labelSmall)
                        }
                    }
                }
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(
                        onClick = {
                            viewModel.createProject(newProjectName.ifBlank { "antigravity-app" }, selectedTemplate)
                            newProjectName = ""
                        },
                        modifier = Modifier.weight(1f),
                        colors = ButtonDefaults.buttonColors(containerColor = VenomColors.CyanAccent, contentColor = VenomColors.onAccent(VenomColors.CyanAccent)),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Text("+ Create Project", fontWeight = FontWeight.Bold)
                    }
                    OutlinedButton(
                        onClick = { zipImportLauncher.launch(arrayOf("application/zip", "application/octet-stream")) },
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Text("Import ZIP", color = VenomColors.TextPrimary)
                    }
                }
            }
        }

        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Text("Saved Workspaces (${state.projects.size})", style = MaterialTheme.typography.titleMedium, color = VenomColors.TextPrimary, fontWeight = FontWeight.Bold)
            OutlinedButton(onClick = { viewModel.exportActiveProjectZip() }, shape = RoundedCornerShape(12.dp)) {
                Text("Export Active ZIP", style = MaterialTheme.typography.labelSmall, color = VenomColors.EmeraldAccent)
            }
        }

        state.projects.forEach { proj ->
            val isActive = proj.id == state.activeProject?.id
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(if (isActive) VenomColors.EmeraldAccent.copy(alpha = 0.14f) else VenomColors.GlassFillStrong)
                    .border(1.dp, if (isActive) VenomColors.EmeraldAccent else VenomColors.GlassBorder, RoundedCornerShape(14.dp))
                    .clickable {
                        viewModel.switchActiveProject(proj)
                        viewModel.navigate(AntigravityRoute.CHAT)
                    }
                    .padding(12.dp)
            ) {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(proj.name, color = VenomColors.TextPrimary, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleSmall)
                        Text(
                            text = "${proj.templateId.uppercase()} • ${if (isActive) "ACTIVE" else "Tap to open"}",
                            color = if (isActive) VenomColors.EmeraldAccent else VenomColors.TextSecondary,
                            fontFamily = FontFamily.Monospace,
                            style = MaterialTheme.typography.labelSmall
                        )
                    }
                    TextButton(onClick = { viewModel.deleteProject(proj.id) }) {
                        Text("Delete", color = VenomColors.CrimsonAccent, style = MaterialTheme.typography.labelSmall)
                    }
                }
            }
        }
    }
}

// 4. Dedicated Termux-Style Terminal & Package/Unpack Manager Screen
@Composable
fun AntigravityTerminalScreen(state: AntigravityUiState, viewModel: AntigravityViewModel) {
    var cmdInput by remember { mutableStateOf("") }
    val listState = rememberLazyListState()

    LaunchedEffect(state.terminalLines.size) {
        if (state.terminalLines.isNotEmpty()) listState.animateScrollToItem(state.terminalLines.lastIndex)
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .imePadding()
            .padding(12.dp)
    ) {
        Text(
            text = "CWD: ${state.currentTerminalDir}",
            style = MaterialTheme.typography.labelSmall,
            fontFamily = FontFamily.Monospace,
            color = VenomColors.CyanAccent,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Spacer(modifier = Modifier.height(6.dp))

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            listOf("help", "ls -la", "pwd", "npm install lodash", "env", "clear").forEach { quick ->
                ConsoleChip(quick, VenomColors.EmeraldAccent) {
                    if (quick == "npm install lodash") {
                        cmdInput = "npm install "
                    } else {
                        viewModel.runTerminalCommand(quick)
                    }
                }
            }
        }
        Spacer(modifier = Modifier.height(8.dp))

        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .clip(RoundedCornerShape(14.dp))
                .background(Color(0xFF070B10))
                .border(1.dp, VenomColors.GlassBorder, RoundedCornerShape(14.dp))
                .padding(10.dp)
        ) {
            LazyColumn(state = listState, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                items(state.terminalLines, key = { it.id }) { line ->
                    Text(
                        text = line.text,
                        style = TextStyle(
                            fontFamily = FontFamily.Monospace,
                            fontSize = 12.sp,
                            color = when {
                                line.isCommand -> VenomColors.CyanAccent
                                line.isError -> VenomColors.CrimsonAccent
                                else -> Color(0xFFD0D7DE)
                            }
                        )
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(8.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            OutlinedTextField(
                value = cmdInput,
                onValueChange = { cmdInput = it },
                placeholder = { Text("ls, curl, unzip, tar -xzf, npm install, git clone...", style = MaterialTheme.typography.labelSmall) },
                modifier = Modifier.weight(1f),
                singleLine = true,
                textStyle = TextStyle(fontFamily = FontFamily.Monospace, fontSize = 13.sp, color = VenomColors.TextPrimary),
                shape = RoundedCornerShape(12.dp)
            )
            Button(
                onClick = {
                    viewModel.runTerminalCommand(cmdInput)
                    cmdInput = ""
                },
                enabled = !state.isShellRunning && cmdInput.isNotBlank(),
                colors = ButtonDefaults.buttonColors(containerColor = VenomColors.EmeraldAccent, contentColor = VenomColors.onAccent(VenomColors.EmeraldAccent)),
                shape = RoundedCornerShape(12.dp)
            ) {
                Text(if (state.isShellRunning) "..." else "Exec", fontWeight = FontWeight.Bold)
            }
        }
    }
}

// 5. Dedicated Files Tree & Code Editor Screen
@Composable
fun AntigravityFilesEditorScreen(state: AntigravityUiState, viewModel: AntigravityViewModel) {
    var showNewFileDialog by remember { mutableStateOf(false) }
    var newFilePath by remember { mutableStateOf("") }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .imePadding()
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = state.openFilePath.ifBlank { "Select a file" },
                style = MaterialTheme.typography.labelMedium,
                fontFamily = FontFamily.Monospace,
                color = VenomColors.CyanAccent,
                modifier = Modifier.weight(1f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                OutlinedButton(onClick = { showNewFileDialog = true }, shape = RoundedCornerShape(10.dp)) {
                    Text("+ File", style = MaterialTheme.typography.labelSmall, color = VenomColors.TextPrimary)
                }
                Button(
                    onClick = { viewModel.saveOpenFile() },
                    enabled = state.isFileDirty && state.openFilePath.isNotBlank(),
                    colors = ButtonDefaults.buttonColors(containerColor = VenomColors.EmeraldAccent, contentColor = VenomColors.onAccent(VenomColors.EmeraldAccent)),
                    shape = RoundedCornerShape(10.dp)
                ) {
                    Text(if (state.isFileDirty) "Save*" else "Saved", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold)
                }
            }
        }

        // Horizontal File Tabs Strip
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            state.projectFiles.filter { !it.isDirectory }.forEach { f ->
                val selected = f.relativePath == state.openFilePath
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(10.dp))
                        .background(if (selected) VenomColors.CyanAccent.copy(alpha = 0.2f) else VenomColors.GlassFillStrong)
                        .border(1.dp, if (selected) VenomColors.CyanAccent else VenomColors.GlassBorder, RoundedCornerShape(10.dp))
                        .clickable { viewModel.openFile(f.relativePath) }
                        .padding(horizontal = 10.dp, vertical = 6.dp)
                ) {
                    Text(
                        text = f.relativePath,
                        style = MaterialTheme.typography.labelSmall,
                        fontFamily = FontFamily.Monospace,
                        color = if (selected) VenomColors.CyanAccent else VenomColors.TextSecondary
                    )
                }
            }
        }

        // Code Editor Surface
        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .clip(RoundedCornerShape(14.dp))
                .background(Color(0xFF0A0E14))
                .border(1.dp, VenomColors.GlassBorder, RoundedCornerShape(14.dp))
                .padding(12.dp)
        ) {
            BasicTextField(
                value = state.openFileContent,
                onValueChange = { viewModel.updateOpenFileContent(it) },
                textStyle = TextStyle(
                    fontFamily = FontFamily.Monospace,
                    fontSize = 13.sp,
                    color = Color(0xFFE6EDF3),
                    lineHeight = 19.sp
                ),
                cursorBrush = SolidColor(VenomColors.CyanAccent),
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
            )
        }
    }

    if (showNewFileDialog) {
        AlertDialog(
            onDismissRequest = { showNewFileDialog = false },
            containerColor = VenomColors.DeepSpace,
            title = { Text("Create New File", color = VenomColors.TextPrimary) },
            text = {
                OutlinedTextField(
                    value = newFilePath,
                    onValueChange = { newFilePath = it },
                    label = { Text("Relative path (e.g. src/Button.jsx)") },
                    singleLine = true
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    viewModel.createNewFile(newFilePath)
                    newFilePath = ""
                    showNewFileDialog = false
                }) {
                    Text("Create", color = VenomColors.CyanAccent)
                }
            },
            dismissButton = {
                TextButton(onClick = { showNewFileDialog = false }) {
                    Text("Cancel", color = VenomColors.TextSecondary)
                }
            }
        )
    }
}

// 6. Dedicated Live Preview Screen
@Composable
fun AntigravityPreviewScreen(state: AntigravityUiState, viewModel: AntigravityViewModel) {
    val context = LocalContext.current
    var reloadTick by remember { mutableIntStateOf(0) }
    var desktopMode by remember { mutableStateOf(false) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(10.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = state.previewUrl.ifBlank { "Server stopped" },
                style = MaterialTheme.typography.labelSmall,
                fontFamily = FontFamily.Monospace,
                color = VenomColors.EmeraldAccent,
                modifier = Modifier.weight(1f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            OutlinedButton(onClick = {
                viewModel.startOrRefreshPreview()
                reloadTick++
            }, shape = RoundedCornerShape(10.dp)) {
                Text("Reload", style = MaterialTheme.typography.labelSmall, color = VenomColors.TextPrimary)
            }
            OutlinedButton(onClick = { desktopMode = !desktopMode }, shape = RoundedCornerShape(10.dp)) {
                Text(if (desktopMode) "Desktop" else "Mobile", style = MaterialTheme.typography.labelSmall, color = VenomColors.CyanAccent)
            }
            Button(
                onClick = { viewModel.openPreviewInChrome(context) },
                colors = ButtonDefaults.buttonColors(containerColor = VenomColors.AmberAccent, contentColor = VenomColors.onAccent(VenomColors.AmberAccent)),
                shape = RoundedCornerShape(10.dp)
            ) {
                Text("Chrome", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold)
            }
        }

        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .clip(RoundedCornerShape(14.dp))
                .background(Color.White)
                .border(1.dp, VenomColors.GlassBorder, RoundedCornerShape(14.dp))
        ) {
            if (state.previewUrl.isNotBlank()) {
                AndroidView(
                    factory = { ctx ->
                        WebView(ctx).apply {
                            webViewClient = WebViewClient()
                            webChromeClient = WebChromeClient()
                            settings.javaScriptEnabled = true
                            settings.domStorageEnabled = true
                            settings.cacheMode = WebSettings.LOAD_NO_CACHE
                            settings.useWideViewPort = desktopMode
                            settings.loadWithOverviewMode = desktopMode
                            loadUrl(state.previewUrl)
                        }
                    },
                    update = { wv ->
                        wv.settings.useWideViewPort = desktopMode
                        wv.settings.loadWithOverviewMode = desktopMode
                        if (reloadTick > 0) wv.reload()
                    },
                    modifier = Modifier.fillMaxSize()
                )
            }
        }
    }
}

// 7. Dedicated Account, Chrome OAuth Sign-In, Real Quota & Usage Screen
@Composable
fun AntigravityAccountQuotaScreen(state: AntigravityUiState, viewModel: AntigravityViewModel) {
    val context = LocalContext.current
    var clientIdInput by remember(state.account.oauthClientId) { mutableStateOf(state.account.oauthClientId) }
    var clientSecretInput by remember(state.account.oauthClientSecret) { mutableStateOf(state.account.oauthClientSecret) }
    var includeGenScope by remember { mutableStateOf(true) }
    var manualPasteInput by remember { mutableStateOf("") }
    var freeKeyInput by remember(state.account.freeApiKey) { mutableStateOf(state.account.freeApiKey) }
    var bridgeCallbackInput by remember { mutableStateOf("") }
    var showBridgeLogs by remember { mutableStateOf(false) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Bundled AGY IDE Bridge (libagy_ide_bridge.so) & AGY Hub Card
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(16.dp))
                .background(VenomColors.GlassFillStrong)
                .border(
                    1.dp,
                    if (state.bridge.isBridgeOnline) VenomColors.EmeraldAccent.copy(alpha = 0.7f) else VenomColors.CyanAccent.copy(alpha = 0.5f),
                    RoundedCornerShape(16.dp)
                )
                .padding(14.dp)
        ) {
            val b = state.bridge
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Text("AGY IDE BRIDGE (NATIVE ELF)", style = MaterialTheme.typography.labelMedium, fontFamily = FontFamily.Monospace, color = VenomColors.CyanAccent, fontWeight = FontWeight.Bold)
                    Text(
                        text = when {
                            b.isBridgeStarting -> "STARTING..."
                            b.isBridgeOnline -> "ONLINE :${b.bridgePort}"
                            else -> "OFFLINE"
                        },
                        style = MaterialTheme.typography.labelSmall,
                        fontFamily = FontFamily.Monospace,
                        color = if (b.isBridgeOnline) VenomColors.EmeraldAccent else VenomColors.AmberAccent,
                        fontWeight = FontWeight.Bold
                    )
                }
                Text(
                    text = b.statusMessage,
                    style = MaterialTheme.typography.bodySmall,
                    color = VenomColors.TextPrimary
                )
                if (b.lastError.isNotBlank()) {
                    Text(b.lastError, style = MaterialTheme.typography.bodySmall, color = VenomColors.CrimsonAccent)
                }
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(
                        onClick = { if (b.isBridgeOnline) viewModel.stopIdeBridge() else viewModel.startIdeBridge() },
                        enabled = !b.isBridgeStarting,
                        modifier = Modifier.weight(1f),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = if (b.isBridgeOnline) VenomColors.CrimsonAccent else VenomColors.EmeraldAccent,
                            contentColor = VenomColors.onAccent(if (b.isBridgeOnline) VenomColors.CrimsonAccent else VenomColors.EmeraldAccent)
                        ),
                        shape = RoundedCornerShape(10.dp)
                    ) {
                        Text(if (b.isBridgeOnline) "Stop Bridge" else "Start Bridge", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold)
                    }
                    OutlinedButton(
                        onClick = { viewModel.refreshBridgeStatusAndData() },
                        shape = RoundedCornerShape(10.dp)
                    ) {
                        Text("Refresh", style = MaterialTheme.typography.labelSmall, color = VenomColors.TextPrimary)
                    }
                    OutlinedButton(
                        onClick = { viewModel.installOrUpdateAgyCli(b.isAgyCliInstalled) },
                        enabled = b.isBridgeOnline,
                        shape = RoundedCornerShape(10.dp)
                    ) {
                        Text(if (b.isAgyCliInstalled) "Update AGY" else "Install AGY", style = MaterialTheme.typography.labelSmall, color = VenomColors.CyanAccent)
                    }
                }

                // AGY Hub OAuth Login + Callback Forward
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(
                        onClick = { viewModel.startBridgeChromeLogin(context) },
                        enabled = b.isBridgeOnline,
                        modifier = Modifier.weight(1f),
                        colors = ButtonDefaults.buttonColors(containerColor = VenomColors.CyanAccent, contentColor = VenomColors.onAccent(VenomColors.CyanAccent)),
                        shape = RoundedCornerShape(10.dp)
                    ) {
                        Text("AGY Hub Chrome Login", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold)
                    }
                    OutlinedButton(
                        onClick = { showBridgeLogs = !showBridgeLogs },
                        shape = RoundedCornerShape(10.dp)
                    ) {
                        Text(if (showBridgeLogs) "Hide Logs" else "Logs (${b.logs.size})", style = MaterialTheme.typography.labelSmall, color = VenomColors.TextSecondary)
                    }
                }

                OutlinedTextField(
                    value = bridgeCallbackInput,
                    onValueChange = { bridgeCallbackInput = it },
                    placeholder = { Text("Paste http://127.0.0.1... callback URL for AGY Hub", style = MaterialTheme.typography.labelSmall) },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true
                )
                OutlinedButton(
                    onClick = {
                        viewModel.forwardBridgeOAuthCallback(bridgeCallbackInput)
                        bridgeCallbackInput = ""
                    },
                    enabled = b.isBridgeOnline && bridgeCallbackInput.isNotBlank(),
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(10.dp)
                ) {
                    Text("Forward Callback to AGY Hub", style = MaterialTheme.typography.labelSmall, color = VenomColors.EmeraldAccent)
                }

                if (b.accounts.isNotEmpty()) {
                    Text("AGY Hub Signed-In Accounts:", style = MaterialTheme.typography.labelSmall, color = VenomColors.CyanAccent, fontFamily = FontFamily.Monospace)
                    b.accounts.forEach { acc ->
                        Text(
                            text = "• ${acc.email} ${if (acc.tier.isNotBlank()) "(${acc.tier})" else ""} ${if (acc.active) "[ACTIVE]" else ""}",
                            style = MaterialTheme.typography.labelSmall,
                            color = VenomColors.TextPrimary
                        )
                    }
                }

                if (b.quotas.isNotEmpty()) {
                    Text("AGY Hub Live Quotas:", style = MaterialTheme.typography.labelSmall, color = VenomColors.EmeraldAccent, fontFamily = FontFamily.Monospace)
                    b.quotas.forEach { q ->
                        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(
                                text = "${q.label}: ${q.remainingPercent}% remaining ${if (q.resetTime.isNotBlank()) "• Reset: ${q.resetTime}" else ""}",
                                style = MaterialTheme.typography.labelSmall,
                                fontFamily = FontFamily.Monospace,
                                color = VenomColors.TextSecondary
                            )
                            LinearProgressIndicator(
                                progress = { (q.remainingPercent / 100f).coerceIn(0f, 1f) },
                                modifier = Modifier.fillMaxWidth().height(4.dp).clip(RoundedCornerShape(999.dp)),
                                color = VenomColors.EmeraldAccent,
                                trackColor = VenomColors.DeepSpace
                            )
                        }
                    }
                }

                if (showBridgeLogs && b.logs.isNotEmpty()) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(140.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(Color(0xFF070B10))
                            .padding(8.dp)
                    ) {
                        Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                            Text(
                                text = b.logs.takeLast(50).joinToString("\n"),
                                style = TextStyle(fontFamily = FontFamily.Monospace, fontSize = 11.sp, color = Color(0xFFD0D7DE))
                            )
                        }
                    }
                }
            }
        }

        // Real Account Profile Card
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(16.dp))
                .background(VenomColors.GlassFillStrong)
                .border(
                    1.dp,
                    if (state.account.hasValidCredential()) VenomColors.EmeraldAccent.copy(alpha = 0.6f) else VenomColors.AmberAccent.copy(alpha = 0.6f),
                    RoundedCornerShape(16.dp)
                )
                .padding(14.dp)
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text("ANTIGRAVITY ACCOUNT", style = MaterialTheme.typography.labelMedium, fontFamily = FontFamily.Monospace, color = VenomColors.CyanAccent, fontWeight = FontWeight.Bold)
                    Text(
                        text = state.account.authMode.label,
                        style = MaterialTheme.typography.labelSmall,
                        color = if (state.account.hasValidCredential()) VenomColors.EmeraldAccent else VenomColors.AmberAccent,
                        fontWeight = FontWeight.Bold
                    )
                }
                if (state.account.googleEmail.isNotBlank() || state.account.googleName.isNotBlank()) {
                    Text(
                        text = state.account.googleName.ifBlank { "Google Account" },
                        style = MaterialTheme.typography.titleMedium,
                        color = VenomColors.TextPrimary,
                        fontWeight = FontWeight.Bold
                    )
                    if (state.account.googleEmail.isNotBlank()) {
                        Text(state.account.googleEmail, style = MaterialTheme.typography.bodySmall, color = VenomColors.TextSecondary)
                    }
                }
                Text(
                    text = "Active Credential: ${state.account.maskedCredential()} • Selected Model: ${state.selectedModelId}",
                    style = MaterialTheme.typography.labelSmall,
                    fontFamily = FontFamily.Monospace,
                    color = VenomColors.TextSecondary
                )
                Text(
                    text = state.account.authStatusMessage,
                    style = MaterialTheme.typography.bodySmall,
                    color = VenomColors.TextPrimary
                )
                if (state.account.lastAuthError.isNotBlank()) {
                    Text(state.account.lastAuthError, style = MaterialTheme.typography.bodySmall, color = VenomColors.CrimsonAccent)
                }
                if (state.account.hasValidCredential()) {
                    OutlinedButton(onClick = { viewModel.signOutAccount() }, shape = RoundedCornerShape(10.dp)) {
                        Text("Sign Out / Clear Credentials", color = VenomColors.CrimsonAccent, style = MaterialTheme.typography.labelSmall)
                    }
                }
            }
        }

        // Real Quota & Token Usage Card
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(16.dp))
                .background(VenomColors.GlassFillStrong)
                .border(1.dp, VenomColors.CyanAccent.copy(alpha = 0.5f), RoundedCornerShape(16.dp))
                .padding(14.dp)
        ) {
            val u = state.usage
            val freeDailyQuotaEstimate = 250_000f
            val usageProgress = (u.totalTokensToday / freeDailyQuotaEstimate).coerceIn(0f, 1f)
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("REAL QUOTA & TOKEN USAGE (${u.dailyDateKey})", style = MaterialTheme.typography.labelMedium, fontFamily = FontFamily.Monospace, color = VenomColors.CyanAccent, fontWeight = FontWeight.Bold)
                Text(
                    text = "Today: ${u.totalRequestsToday} requests • ${u.totalTokensToday} tokens (${u.promptTokensToday} prompt + ${u.outputTokensToday} output)",
                    style = MaterialTheme.typography.bodySmall,
                    fontFamily = FontFamily.Monospace,
                    color = VenomColors.TextPrimary
                )
                LinearProgressIndicator(
                    progress = { usageProgress },
                    modifier = Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(999.dp)),
                    color = VenomColors.CyanAccent,
                    trackColor = VenomColors.DeepSpace
                )
                Text(
                    text = "All-Time: ${u.totalRequestsAllTime} req • ${u.totalTokensAllTime} tok • Last HTTP: ${if (u.lastHttpStatus > 0) u.lastHttpStatus else "-"} (${u.lastRequestLatencyMs}ms)",
                    style = MaterialTheme.typography.labelSmall,
                    fontFamily = FontFamily.Monospace,
                    color = VenomColors.TextSecondary
                )
                if (u.lastRateLimitRemaining.isNotBlank()) {
                    Text(
                        text = "API Rate-Limit Remaining Header: ${u.lastRateLimitRemaining}",
                        style = MaterialTheme.typography.labelSmall,
                        fontFamily = FontFamily.Monospace,
                        color = VenomColors.EmeraldAccent
                    )
                }
                if (u.perModelUsage.isNotEmpty()) {
                    Text("Per-Model Real Usage:", style = MaterialTheme.typography.labelSmall, color = VenomColors.TextMuted)
                    u.perModelUsage.values.forEach { stat ->
                        Text(
                            text = "• ${stat.modelId}: ${stat.requests} req | ${stat.totalTokens} tok (${stat.promptTokens} in / ${stat.outputTokens} out)",
                            style = MaterialTheme.typography.labelSmall,
                            fontFamily = FontFamily.Monospace,
                            color = VenomColors.TextSecondary
                        )
                    }
                }
            }
        }

        // Chrome Google OAuth PKCE + Token Paste Card
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(16.dp))
                .background(VenomColors.GlassFillStrong)
                .border(1.dp, VenomColors.GlassBorder, RoundedCornerShape(16.dp))
                .padding(14.dp)
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("1. Official Chrome Google OAuth PKCE", style = MaterialTheme.typography.titleSmall, color = VenomColors.TextPrimary, fontWeight = FontWeight.Bold)
                OutlinedTextField(
                    value = clientIdInput,
                    onValueChange = { clientIdInput = it },
                    label = { Text("Google OAuth Client ID") },
                    placeholder = { Text("xxxx.apps.googleusercontent.com") },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true
                )
                OutlinedTextField(
                    value = clientSecretInput,
                    onValueChange = { clientSecretInput = it },
                    label = { Text("Client Secret (Optional)") },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Include Gemini Generative Scope", style = MaterialTheme.typography.bodySmall, color = VenomColors.TextSecondary)
                    Switch(checked = includeGenScope, onCheckedChange = { includeGenScope = it })
                }
                Button(
                    onClick = { viewModel.startChromeOAuth(context, clientIdInput, clientSecretInput, includeGenScope) },
                    enabled = !state.account.isAuthenticating,
                    modifier = Modifier.fillMaxWidth(),
                    colors = ButtonDefaults.buttonColors(containerColor = VenomColors.CyanAccent, contentColor = VenomColors.onAccent(VenomColors.CyanAccent)),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Text(if (state.account.isAuthenticating) "Waiting for Chrome..." else "Sign in with Chrome (Pick Account)", fontWeight = FontWeight.Bold)
                }

                Spacer(modifier = Modifier.height(4.dp))
                Text("2. Paste OAuth Redirect URL / Code / Bearer Token", style = MaterialTheme.typography.labelMedium, color = VenomColors.TextPrimary, fontWeight = FontWeight.SemiBold)
                OutlinedTextField(
                    value = manualPasteInput,
                    onValueChange = { manualPasteInput = it },
                    placeholder = { Text("Paste http://127.0.0.1...?code=... or ya29.... token") },
                    modifier = Modifier.fillMaxWidth(),
                    maxLines = 2
                )
                OutlinedButton(
                    onClick = {
                        viewModel.submitManualTokenOrCode(manualPasteInput)
                        manualPasteInput = ""
                    },
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Text("Verify & Connect Pasted Token", color = VenomColors.EmeraldAccent)
                }
            }
        }

        // Free Gemini API Key Card
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(16.dp))
                .background(VenomColors.GlassFillStrong)
                .border(1.dp, VenomColors.GlassBorder, RoundedCornerShape(16.dp))
                .padding(14.dp)
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("3. Free Google Gemini API Key (Antigravity Free Tier)", style = MaterialTheme.typography.titleSmall, color = VenomColors.TextPrimary, fontWeight = FontWeight.Bold)
                OutlinedTextField(
                    value = freeKeyInput,
                    onValueChange = { freeKeyInput = it },
                    label = { Text("Gemini API Key (AIza...)") },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true
                )
                Button(
                    onClick = { viewModel.saveFreeApiKey(freeKeyInput) },
                    modifier = Modifier.fillMaxWidth(),
                    colors = ButtonDefaults.buttonColors(containerColor = VenomColors.EmeraldAccent, contentColor = VenomColors.onAccent(VenomColors.EmeraldAccent)),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Text("Save Free Gemini API Key", fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}

// 8. Dedicated Permissions & Agent Config Screen
@Composable
fun AntigravityPermissionsConfigScreen(state: AntigravityUiState, viewModel: AntigravityViewModel) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    var refreshTick by remember { mutableIntStateOf(0) }
    var systemPromptText by remember(state.permissions.customSystemPrompt) { mutableStateOf(state.permissions.customSystemPrompt) }

    DisposableEffect(lifecycleOwner) {
        val obs = LifecycleEventObserver { _, ev ->
            if (ev == Lifecycle.Event.ON_RESUME) refreshTick++
        }
        lifecycleOwner.lifecycle.addObserver(obs)
        onDispose { lifecycleOwner.lifecycle.removeObserver(obs) }
    }

    val storageState = remember(refreshTick) { AppStoragePermissions.inspect(context) }
    val overlayGranted = remember(refreshTick) { VenomOverlayController.canShowOverlay(context) }
    val micGranted = remember(refreshTick) {
        ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
    }
    val notifGranted = remember(refreshTick) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
        } else true
    }

    val permLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) { refreshTick++ }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Android System Permissions Card
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(16.dp))
                .background(VenomColors.GlassFillStrong)
                .border(1.dp, VenomColors.CyanAccent.copy(alpha = 0.5f), RoundedCornerShape(16.dp))
                .padding(14.dp)
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("ANDROID SYSTEM PERMISSIONS", style = MaterialTheme.typography.labelMedium, fontFamily = FontFamily.Monospace, color = VenomColors.CyanAccent, fontWeight = FontWeight.Bold)
                PermissionStatusRow("All Files / Storage", storageState.hasDirectExternalAccess) {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                        runCatching { context.startActivity(AppStoragePermissions.createAllFilesAccessIntent(context)) }
                    } else {
                        permLauncher.launch(AppStoragePermissions.legacyRuntimePermissions())
                    }
                }
                PermissionStatusRow("Display Over Other Apps", overlayGranted) {
                    runCatching {
                        context.startActivity(
                            Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:${context.packageName}"))
                                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                        )
                    }
                }
                PermissionStatusRow("Microphone (Voice & Wake)", micGranted) {
                    permLauncher.launch(arrayOf(Manifest.permission.RECORD_AUDIO))
                }
                PermissionStatusRow("Notifications", notifGranted) {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                        permLauncher.launch(arrayOf(Manifest.permission.POST_NOTIFICATIONS))
                    }
                }
            }
        }

        // Autonomous Agent Tool Permissions Card
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(16.dp))
                .background(VenomColors.GlassFillStrong)
                .border(1.dp, VenomColors.GlassBorder, RoundedCornerShape(16.dp))
                .padding(14.dp)
        ) {
            val p = state.permissions
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("ANTIGRAVITY AGENT TOOL PERMISSIONS", style = MaterialTheme.typography.labelMedium, fontFamily = FontFamily.Monospace, color = VenomColors.EmeraldAccent, fontWeight = FontWeight.Bold)
                AgentToggleRow("Auto-Write & Delete Project Files", p.autoWriteFiles) { v ->
                    viewModel.updatePermissions { it.copy(autoWriteFiles = v) }
                }
                AgentToggleRow("Auto-Run Shell Commands", p.autoRunShell) { v ->
                    viewModel.updatePermissions { it.copy(autoRunShell = v) }
                }
                AgentToggleRow("Allow Network Downloads (curl / npm / git)", p.allowNetworkDownloads) { v ->
                    viewModel.updatePermissions { it.copy(allowNetworkDownloads = v) }
                }
                AgentToggleRow("Allow Archive Unpack (zip / tar.gz / tgz)", p.allowArchiveUnpack) { v ->
                    viewModel.updatePermissions { it.copy(allowArchiveUnpack = v) }
                }
                AgentToggleRow("Allow Chrome Preview Launch", p.allowChromePreview) { v ->
                    viewModel.updatePermissions { it.copy(allowChromePreview = v) }
                }
            }
        }

        // Custom System Prompt
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(16.dp))
                .background(VenomColors.GlassFillStrong)
                .border(1.dp, VenomColors.GlassBorder, RoundedCornerShape(16.dp))
                .padding(14.dp)
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("AGENT SYSTEM INSTRUCTIONS", style = MaterialTheme.typography.labelMedium, fontFamily = FontFamily.Monospace, color = VenomColors.TextPrimary, fontWeight = FontWeight.Bold)
                OutlinedTextField(
                    value = systemPromptText,
                    onValueChange = { systemPromptText = it },
                    placeholder = { Text("e.g. Always use Tailwind CSS & TypeScript-clean React 18 components...") },
                    modifier = Modifier.fillMaxWidth(),
                    minLines = 3,
                    maxLines = 6
                )
                Button(
                    onClick = { viewModel.updatePermissions { it.copy(customSystemPrompt = systemPromptText.trim()) } },
                    modifier = Modifier.fillMaxWidth(),
                    colors = ButtonDefaults.buttonColors(containerColor = VenomColors.CyanAccent, contentColor = VenomColors.onAccent(VenomColors.CyanAccent)),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Text("Save Agent Instructions", fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}

@Composable
private fun PermissionStatusRow(label: String, granted: Boolean, onGrant: () -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = "$label • ${if (granted) "Granted ✓" else "Off"}",
            style = MaterialTheme.typography.bodySmall,
            color = if (granted) VenomColors.EmeraldAccent else VenomColors.AmberAccent,
            modifier = Modifier.weight(1f)
        )
        if (!granted) {
            OutlinedButton(onClick = onGrant, shape = RoundedCornerShape(10.dp)) {
                Text("Allow", style = MaterialTheme.typography.labelSmall, color = VenomColors.TextPrimary)
            }
        }
    }
}

@Composable
private fun AgentToggleRow(label: String, checked: Boolean, onCheckedChange: (Boolean) -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(label, style = MaterialTheme.typography.bodySmall, color = VenomColors.TextPrimary, modifier = Modifier.weight(1f))
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}
