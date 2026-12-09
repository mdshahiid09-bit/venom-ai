package com.venomai.free.buildstudio.ui

import androidx.compose.animation.animateContentSize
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.venomai.free.BuildConfig
import com.venomai.free.buildstudio.chat.StudioGeneratedArtifact
import com.venomai.free.buildstudio.chat.StudioTaskStatus
import com.venomai.free.buildstudio.storage.BuildStudioStorageUsage
import com.venomai.free.data.model.BuildStudioThemeMode
import com.venomai.free.data.model.VenomUiState
import com.venomai.free.ui.theme.LocalBuildStudioPalette

enum class StudioDrawerSection(val label: String, val badge: String) {
    AI_CHAT("AI Chat", "AGENT"),
    AI_CONFIG("AI Config", "PROVIDERS"),
    PROJECTS("Projects", "EXPLORER"),
    WEBSITE_BUILDER("Website Builder", "PRO"),
    ANDROID_BUILDER("Android Builder", "PRO"),
    CODING_WORKSPACE("Coding Workspace", "IDE"),
    FILE_MANAGER("File Manager", "FILES"),
    TERMINAL("Terminal", "EXEC"),
    LIVE_EXECUTION("Live Execution", "QUEUE"),
    LIVE_SUMMARY("Live Summary", "HOST"),
    HISTORY("History", "CHATS"),
    DOWNLOADS("Downloads", "EXPORTS"),
    SETTINGS("Settings", "CONFIG")
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun StudioCodingWorkspacePane(
    uiState: VenomUiState,
    onPickWorkspace: () -> Unit,
    onImportZip: () -> Unit,
    onExportZip: () -> Unit,
    onRollback: () -> Unit,
    onGetProjectFiles: (String) -> Map<String, String>,
    onSaveProjectFile: (String, String, String) -> Unit
) {
    val palette = LocalBuildStudioPalette.current
    val activeProj = uiState.buildStudioProjects.firstOrNull {
        it.id == (uiState.activeStudioWorkspaceProjectId ?: uiState.activeWebsiteProjectId)
    }
    var filesMap by remember(activeProj?.id, activeProj?.currentVersionNumber) {
        mutableStateOf(activeProj?.let { onGetProjectFiles(it.id) } ?: emptyMap())
    }
    var selectedPath by remember(activeProj?.id) { mutableStateOf(filesMap.keys.sorted().firstOrNull()) }
    var editorDraft by remember(selectedPath, activeProj?.id) { mutableStateOf(selectedPath?.let { filesMap[it] }.orEmpty()) }
    var newFilePath by remember { mutableStateOf("") }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        ElevatedCard(
            shape = RoundedCornerShape(16.dp),
            colors = CardDefaults.elevatedCardColors(containerColor = palette.surfaceElevated),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = if (activeProj != null) "${activeProj.name} (v${activeProj.currentVersionNumber})" else "No Active Project Selected",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = palette.textPrimary
                )
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Button(onClick = onPickWorkspace) { Text("Select Project") }
                    OutlinedButton(onClick = onImportZip) { Text("Import ZIP") }
                    if (activeProj != null) {
                        OutlinedButton(onClick = onRollback) { Text("Rollback") }
                        OutlinedButton(onClick = onExportZip) { Text("Export ZIP") }
                    }
                }
            }
        }

        if (activeProj != null) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                OutlinedTextField(
                    value = newFilePath,
                    onValueChange = { newFilePath = it },
                    label = { Text("Create file (e.g. style.css)") },
                    singleLine = true,
                    modifier = Modifier.weight(1f)
                )
                Button(
                    onClick = {
                        val p = newFilePath.trim()
                        if (p.isNotEmpty()) {
                            onSaveProjectFile(activeProj.id, p, "// Created in Coding Workspace\n")
                            filesMap = onGetProjectFiles(activeProj.id)
                            selectedPath = p
                            editorDraft = filesMap[p].orEmpty()
                            newFilePath = ""
                        }
                    },
                    enabled = newFilePath.isNotBlank()
                ) { Text("+ Add") }
            }

            Row(
                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                filesMap.keys.sorted().forEach { path ->
                    FilterChip(
                        selected = selectedPath == path,
                        onClick = {
                            selectedPath = path
                            editorDraft = filesMap[path].orEmpty()
                        },
                        label = { Text(path, style = MaterialTheme.typography.labelSmall) }
                    )
                }
            }

            val currentFile = selectedPath
            if (currentFile != null) {
                OutlinedTextField(
                    value = editorDraft,
                    onValueChange = { editorDraft = it },
                    label = { Text("Editing: $currentFile") },
                    textStyle = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                    minLines = 10,
                    maxLines = 18,
                    modifier = Modifier.fillMaxWidth()
                )
                Button(
                    onClick = {
                        onSaveProjectFile(activeProj.id, currentFile, editorDraft)
                        filesMap = onGetProjectFiles(activeProj.id)
                    },
                    modifier = Modifier.fillMaxWidth()
                ) { Text("Save Incremental Edit (Auto-Checkpoint)") }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun StudioFileManagerPane(
    uiState: VenomUiState,
    onPreviewArtifact: (StudioGeneratedArtifact) -> Unit,
    onDownloadArtifact: (StudioGeneratedArtifact) -> Unit,
    onSafArtifact: (StudioGeneratedArtifact) -> Unit,
    onShareArtifact: (StudioGeneratedArtifact) -> Unit,
    onRenameArtifact: (StudioGeneratedArtifact) -> Unit,
    onDeleteArtifact: (StudioGeneratedArtifact) -> Unit
) {
    val palette = LocalBuildStudioPalette.current
    val allArtifacts = remember(uiState.studioChatMessages) {
        uiState.studioChatMessages.flatMap { it.artifacts }.reversed()
    }
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Text(
            text = "Generated File Manager (${allArtifacts.size})",
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold,
            color = palette.textPrimary
        )
        if (allArtifacts.isEmpty()) {
            ElevatedCard(
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.elevatedCardColors(containerColor = palette.surfaceElevated),
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = "No generated artifacts in this session yet. Ask AI Chat to build .md, .pdf, .zip, .txt, .html, or code files.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = palette.textSecondary,
                    modifier = Modifier.padding(16.dp)
                )
            }
        } else {
            allArtifacts.forEach { art ->
                ElevatedCard(
                    shape = RoundedCornerShape(14.dp),
                    colors = CardDefaults.elevatedCardColors(containerColor = palette.surfaceElevated),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(art.fileName, fontWeight = FontWeight.Bold, color = palette.textPrimary)
                        Text(
                            "${art.format.label} (${art.format.mimeType}) • ${BuildStudioStorageUsage.formatBytes(art.bytes.size.toLong())}",
                            style = MaterialTheme.typography.labelSmall,
                            color = palette.textSecondary
                        )
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Button(onClick = { onPreviewArtifact(art) }) { Text("Open Studio") }
                            OutlinedButton(onClick = { onDownloadArtifact(art) }) { Text("Download") }
                            OutlinedButton(onClick = { onSafArtifact(art) }) { Text("Save Folder") }
                            OutlinedButton(onClick = { onShareArtifact(art) }) { Text("Share") }
                            OutlinedButton(onClick = { onRenameArtifact(art) }) { Text("Rename") }
                            OutlinedButton(onClick = { onDeleteArtifact(art) }) { Text("Delete", color = palette.danger) }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun StudioTerminalPane(
    uiState: VenomUiState,
    onExecuteCommand: (String) -> Unit
) {
    val palette = LocalBuildStudioPalette.current
    var commandInput by remember { mutableStateOf("") }
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Text(
            text = "Workspace Terminal (Real ProcessBuilder)",
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold,
            color = palette.textPrimary
        )
        Row(
            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            listOf("ls -la", "pwd", "python3 --version", "find . -maxdepth 3").forEach { quick ->
                FilterChip(
                    selected = false,
                    onClick = { onExecuteCommand(quick) },
                    label = { Text(quick, style = MaterialTheme.typography.labelSmall) }
                )
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(
                value = commandInput,
                onValueChange = { commandInput = it },
                label = { Text("Enter shell or python3 command") },
                singleLine = true,
                modifier = Modifier.weight(1f)
            )
            Button(
                onClick = {
                    val cmd = commandInput.trim()
                    if (cmd.isNotEmpty()) {
                        commandInput = ""
                        onExecuteCommand(cmd)
                    }
                },
                enabled = commandInput.isNotBlank()
            ) { Text("Run") }
        }
        uiState.studioTerminalHistory.forEach { run ->
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = Color(0xFF0F172A),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        text = "$ ${run.command}  [exit=${run.exitCode}, ${run.durationMs}ms]",
                        style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
                        color = if (run.exitCode == 0) Color(0xFF86EFAC) else Color(0xFFFCA5A5),
                        fontWeight = FontWeight.Bold
                    )
                    if (run.stdout.isNotBlank()) {
                        Text(run.stdout, style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace), color = Color(0xFFE2E8F0))
                    }
                    if (run.stderr.isNotBlank()) {
                        Text(run.stderr, style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace), color = Color(0xFFFCA5A5))
                    }
                }
            }
        }
    }
}

@Composable
fun StudioLiveExecutionPane(
    uiState: VenomUiState,
    onStopActive: () -> Unit,
    onPauseResumeTask: (String) -> Unit,
    onCancelTask: (String) -> Unit,
    onRetryTask: (String) -> Unit,
    onClearFinished: () -> Unit
) {
    val palette = LocalBuildStudioPalette.current
    val steps = uiState.studioLiveExecutionSteps
    val completed = steps.count { it.completed }
    val progress = if (steps.isEmpty()) 0f else completed.toFloat() / steps.size.toFloat()

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        ElevatedCard(
            shape = RoundedCornerShape(16.dp),
            colors = CardDefaults.elevatedCardColors(containerColor = palette.surfaceElevated),
            modifier = Modifier.fillMaxWidth().animateContentSize()
        ) {
            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = if (uiState.isStudioChatBusy) "Live Execution Running ($completed/${steps.size})" else "Execution Timeline",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = palette.textPrimary
                    )
                    if (uiState.isStudioChatBusy) {
                        Button(
                            onClick = onStopActive,
                            colors = ButtonDefaults.buttonColors(containerColor = palette.danger, contentColor = Color.White)
                        ) { Text("Stop") }
                    }
                }
                if (steps.isNotEmpty()) {
                    LinearProgressIndicator(progress = { progress }, modifier = Modifier.fillMaxWidth())
                    steps.forEach { st ->
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Box(
                                modifier = Modifier
                                    .size(8.dp)
                                    .clip(CircleShape)
                                    .background(if (st.completed) palette.secondary else palette.primary)
                            )
                            Text("${st.stage}: ${st.detail}", style = MaterialTheme.typography.bodySmall, color = palette.textSecondary)
                        }
                    }
                } else {
                    Text("No active execution steps yet.", style = MaterialTheme.typography.bodySmall, color = palette.textSecondary)
                }
            }
        }

        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Text("Task Queue (${uiState.studioTaskQueue.size})", fontWeight = FontWeight.Bold, color = palette.textPrimary)
            OutlinedButton(onClick = onClearFinished) { Text("Clear Finished") }
        }

        uiState.studioTaskQueue.forEach { t ->
            ElevatedCard(
                shape = RoundedCornerShape(14.dp),
                colors = CardDefaults.elevatedCardColors(containerColor = palette.surfaceElevated),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(t.title, fontWeight = FontWeight.Bold, color = palette.textPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text("${t.targetLabel} • ${t.status.name} • ${t.progressNote}", style = MaterialTheme.typography.labelSmall, color = palette.textSecondary)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (t.status == StudioTaskStatus.RUNNING || t.status == StudioTaskStatus.PAUSED) {
                            TextButton(onClick = { onPauseResumeTask(t.id) }) { Text(if (t.status == StudioTaskStatus.PAUSED) "Resume" else "Pause") }
                            TextButton(onClick = { onCancelTask(t.id) }) { Text("Cancel") }
                        }
                        if (t.status == StudioTaskStatus.FAILED || t.status == StudioTaskStatus.CANCELLED || t.status == StudioTaskStatus.PAUSED) {
                            TextButton(onClick = { onRetryTask(t.id) }) { Text("Retry") }
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun StudioLiveSummaryPane(
    uiState: VenomUiState,
    onStartLocalhost: () -> Unit,
    onRestartLocalhost: () -> Unit,
    onStopLocalhost: () -> Unit,
    onOpenLocalhostChrome: (String) -> Unit
) {
    val palette = LocalBuildStudioPalette.current
    val ls = uiState.localServerState
    val activeWs = uiState.buildStudioProjects.firstOrNull {
        it.id == (uiState.activeStudioWorkspaceProjectId ?: uiState.activeWebsiteProjectId)
    }
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        ElevatedCard(
            shape = RoundedCornerShape(16.dp),
            colors = CardDefaults.elevatedCardColors(containerColor = palette.surfaceElevated),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("Live Workspace Summary", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = palette.textPrimary)
                Text(
                    if (activeWs != null) "Active Project: ${activeWs.name} (v${activeWs.currentVersionNumber})" else "Active Project: Standalone",
                    color = palette.textPrimary
                )
                Text(
                    "Total Projects: ${uiState.buildStudioProjects.size} • Messages: ${uiState.studioChatMessages.size}",
                    style = MaterialTheme.typography.bodySmall,
                    color = palette.textSecondary
                )
                if (uiState.liveSummaryText.isNotBlank()) {
                    Text(uiState.liveSummaryText, style = MaterialTheme.typography.bodySmall, color = palette.secondary)
                }
            }
        }

        ElevatedCard(
            shape = RoundedCornerShape(16.dp),
            colors = CardDefaults.elevatedCardColors(containerColor = palette.surfaceElevated),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Localhost HTTP Server (127.0.0.1)", fontWeight = FontWeight.Bold, color = palette.textPrimary)
                Text(
                    if (ls.isRunning) "RUNNING at ${ls.url} • Project: ${ls.projectName}" else (ls.errorMessage ?: "Server stopped"),
                    style = MaterialTheme.typography.bodySmall,
                    color = if (ls.isRunning) palette.secondary else palette.textSecondary
                )
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    if (!ls.isRunning) {
                        Button(onClick = onStartLocalhost) { Text("Run Localhost") }
                    } else {
                        Button(onClick = { onOpenLocalhostChrome(ls.url) }) { Text("Open Chrome") }
                        OutlinedButton(onClick = onRestartLocalhost) { Text("Restart") }
                        OutlinedButton(onClick = onStopLocalhost) { Text("Stop", color = palette.danger) }
                    }
                }
            }
        }
    }
}

@Composable
fun StudioHistoryPane(
    uiState: VenomUiState,
    onNewConversation: () -> Unit,
    onSelectConversation: (String) -> Unit,
    onRenameConversation: (String, String) -> Unit,
    onDeleteConversation: (String) -> Unit
) {
    val palette = LocalBuildStudioPalette.current
    var search by remember { mutableStateOf("") }
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Text("Conversation History (${uiState.studioConversations.size})", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = palette.textPrimary)
            Button(onClick = onNewConversation) { Text("+ New") }
        }
        OutlinedTextField(
            value = search,
            onValueChange = { search = it },
            label = { Text("Search sessions") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
        )
        uiState.studioConversations.filter {
            search.isBlank() || it.title.contains(search, ignoreCase = true)
        }.forEach { conv ->
            ElevatedCard(
                shape = RoundedCornerShape(14.dp),
                colors = CardDefaults.elevatedCardColors(containerColor = palette.surfaceElevated),
                modifier = Modifier.fillMaxWidth().clickable { onSelectConversation(conv.id) }
            ) {
                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(conv.title, fontWeight = FontWeight.Bold, color = palette.textPrimary)
                    Text("${conv.target.shortLabel} • ${conv.messages.size} messages", style = MaterialTheme.typography.labelSmall, color = palette.textSecondary)
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        TextButton(onClick = { onSelectConversation(conv.id) }) { Text("Open") }
                        TextButton(onClick = { onRenameConversation(conv.id, "${conv.title} *") }) { Text("Tag") }
                        TextButton(onClick = { onDeleteConversation(conv.id) }) { Text("Delete", color = palette.danger) }
                    }
                }
            }
        }
    }
}

@Composable
fun StudioDownloadsPane(
    uiState: VenomUiState,
    onDownloadArtifact: (StudioGeneratedArtifact) -> Unit,
    onShareArtifact: (StudioGeneratedArtifact) -> Unit
) {
    val palette = LocalBuildStudioPalette.current
    val allArtifacts = remember(uiState.studioChatMessages) {
        uiState.studioChatMessages.flatMap { it.artifacts }.reversed()
    }
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Text("Downloads & Exports", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = palette.textPrimary)
        if (uiState.studioDownloadHistory.isNotEmpty()) {
            ElevatedCard(
                shape = RoundedCornerShape(14.dp),
                colors = CardDefaults.elevatedCardColors(containerColor = palette.surfaceElevated),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text("Completed Downloads (${uiState.studioDownloadHistory.size})", fontWeight = FontWeight.Bold, color = palette.secondary)
                    uiState.studioDownloadHistory.forEach { entry ->
                        Text("✓ $entry", style = MaterialTheme.typography.bodySmall, color = palette.textPrimary)
                    }
                }
            }
        }
        allArtifacts.forEach { art ->
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = palette.surfaceElevated,
                border = BorderStroke(1.dp, palette.border),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(modifier = Modifier.padding(12.dp), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(art.fileName, fontWeight = FontWeight.Bold, color = palette.textPrimary)
                        Text(BuildStudioStorageUsage.formatBytes(art.bytes.size.toLong()), style = MaterialTheme.typography.labelSmall, color = palette.textSecondary)
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Button(onClick = { onDownloadArtifact(art) }) { Text("Save") }
                        OutlinedButton(onClick = { onShareArtifact(art) }) { Text("Share") }
                    }
                }
            }
        }
    }
}

@Composable
fun StudioDedicatedSettingsPane(
    uiState: VenomUiState,
    isPaidUnlocked: Boolean,
    onSelectThemeMode: (BuildStudioThemeMode) -> Unit,
    onToggleAutoVerify: (Boolean) -> Unit,
    onToggleAutoCheckpoint: (Boolean) -> Unit,
    onToggleAutoExportZip: (Boolean) -> Unit,
    onToggleAutoRunWebsite: (Boolean) -> Unit = {},
    onOpenAiProviders: () -> Unit,
    onOpenApiKey: () -> Unit,
    onOpenBackup: () -> Unit,
    onOpenPlans: () -> Unit
) {
    val palette = LocalBuildStudioPalette.current
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        ElevatedCard(shape = RoundedCornerShape(16.dp), colors = CardDefaults.elevatedCardColors(containerColor = palette.surfaceElevated), modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Theme & Appearance", fontWeight = FontWeight.Bold, color = palette.textPrimary)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    BuildStudioThemeMode.entries.forEach { mode ->
                        FilterChip(
                            selected = uiState.settings.buildStudioThemeMode == mode,
                            onClick = { onSelectThemeMode(mode) },
                            label = { Text(mode.label) }
                        )
                    }
                }
            }
        }

        ElevatedCard(shape = RoundedCornerShape(16.dp), colors = CardDefaults.elevatedCardColors(containerColor = palette.surfaceElevated), modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Web AI & Android AI Providers", fontWeight = FontWeight.Bold, color = palette.textPrimary)
                Text("Website AI: ${uiState.buildStudioAiConfig.websiteSettings.primaryProvider.displayName}", style = MaterialTheme.typography.bodySmall, color = palette.textSecondary)
                Text("Android AI: ${uiState.buildStudioAiConfig.androidSettings.primaryProvider.displayName}", style = MaterialTheme.typography.bodySmall, color = palette.textSecondary)
                Text("Gemini Live voice key is strictly isolated from coding generation.", style = MaterialTheme.typography.labelSmall, color = palette.secondary)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onClick = onOpenAiProviders) { Text("Configure Web & Android AI") }
                    OutlinedButton(onClick = onOpenApiKey) { Text("Voice Key") }
                }
            }
        }

        ElevatedCard(shape = RoundedCornerShape(16.dp), colors = CardDefaults.elevatedCardColors(containerColor = palette.surfaceElevated), modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Feature ON/OFF Controls", fontWeight = FontWeight.Bold, color = palette.textPrimary)
                SettingsSwitchRow("Auto-Verify Modified Files", "Validate JSON, HTML & ZIP integrity after edits", uiState.studioAutoVerifyFiles, onToggleAutoVerify)
                HorizontalDivider()
                SettingsSwitchRow("Automatic Pre-Edit Checkpoints", "Save rollback checkpoint before every workspace edit", uiState.studioAutoCheckpoint, onToggleAutoCheckpoint)
                HorizontalDivider()
                SettingsSwitchRow("Auto-Export Updated ZIP", "Package updated ZIP automatically on ZIP workspaces", uiState.studioAutoExportZip, onToggleAutoExportZip)
                HorizontalDivider()
                SettingsSwitchRow("Auto Run Website", "Automatically start localhost & open Chrome when website finishes", uiState.settings.autoRunWebsite, onToggleAutoRunWebsite)
            }
        }

        ElevatedCard(shape = RoundedCornerShape(16.dp), colors = CardDefaults.elevatedCardColors(containerColor = palette.surfaceElevated), modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Backup, Plan & About", fontWeight = FontWeight.Bold, color = palette.textPrimary)
                Text("Plan: ${uiState.licenseState.formattedPlanTitle()} (${if (isPaidUnlocked) "Unlocked" else "Free"}) • v${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})", style = MaterialTheme.typography.bodySmall, color = palette.textSecondary)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = onOpenBackup) { Text("Backup & Restore") }
                    OutlinedButton(onClick = onOpenPlans) { Text("Plans & License") }
                }
            }
        }
    }
}

@Composable
private fun SettingsSwitchRow(title: String, subtitle: String, checked: Boolean, onCheckedChange: (Boolean) -> Unit) {
    val palette = LocalBuildStudioPalette.current
    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(modifier = Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold, color = palette.textPrimary)
            Text(subtitle, style = MaterialTheme.typography.labelSmall, color = palette.textSecondary)
        }
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}
