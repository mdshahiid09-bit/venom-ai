package com.venomai.free.buildstudio.ui

import androidx.compose.animation.AnimatedVisibility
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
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
import androidx.compose.ui.unit.sp
import com.venomai.free.buildstudio.chat.StudioChatMessage
import com.venomai.free.buildstudio.chat.StudioConversation
import com.venomai.free.buildstudio.storage.BuildProjectType
import com.venomai.free.buildstudio.storage.BuildStudioProject
import com.venomai.free.data.model.VenomUiState
import com.venomai.free.ui.theme.BuildStudioPalette
import com.venomai.free.ui.theme.VenomColors
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private fun formatShortTimestamp(ms: Long): String {
    if (ms <= 0L) return "Just now"
    return SimpleDateFormat("dd MMM, HH:mm", Locale.getDefault()).format(Date(ms))
}

/**
 * A. Dedicated Home / AI Workspace Hub Screen (Claude Code-inspired).
 */
@Composable
fun StudioIdeHomeScreen(
    uiState: VenomUiState,
    activeProject: BuildStudioProject?,
    activeProjectFileCount: Int,
    providerLabel: String,
    modelLabel: String,
    hasProviderKey: Boolean,
    palette: BuildStudioPalette,
    onNavigate: (StudioIdeRoute) -> Unit,
    onNewProject: (name: String, template: String) -> Unit,
    onSelectProject: (String) -> Unit,
    onSelectConversation: (String) -> Unit,
    onNewChat: () -> Unit,
    onImportZip: () -> Unit
) {
    var showCreateDialog by remember { mutableStateOf(false) }
    var newProjectName by remember { mutableStateOf("") }
    var selectedTemplate by remember { mutableStateOf("react") }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item { Spacer(Modifier.height(4.dp)) }

        // Hero Workspace Status Banner
        item {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(18.dp),
                color = palette.surfaceElevated,
                border = BorderStroke(1.dp, palette.border.copy(alpha = 0.7f))
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = activeProject?.name ?: "No Active Workspace",
                                style = MaterialTheme.typography.titleLarge,
                                fontWeight = FontWeight.Bold,
                                color = palette.textPrimary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = if (activeProject != null) {
                                    "${activeProject.type.label} • $activeProjectFileCount files • v${activeProject.currentVersionNumber}"
                                } else {
                                    "Create a React, HTML, or Android workspace to start coding"
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = palette.textSecondary
                            )
                        }
                        Surface(
                            shape = RoundedCornerShape(999.dp),
                            color = if (hasProviderKey) palette.success.copy(alpha = 0.16f) else palette.warning.copy(alpha = 0.16f)
                        ) {
                            Text(
                                text = if (hasProviderKey) "● Ready" else "● Setup Key",
                                style = MaterialTheme.typography.labelSmall,
                                color = if (hasProviderKey) palette.success else palette.warning,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                            )
                        }
                    }

                    // Active Provider & Model Chip
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onNavigate(StudioIdeRoute.SETTINGS) },
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "$providerLabel • $modelLabel",
                            style = MaterialTheme.typography.labelMedium,
                            fontFamily = FontFamily.Monospace,
                            color = palette.secondary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                        if (uiState.localServerState.isRunning) {
                            Text(
                                text = "● ${uiState.localServerState.url}",
                                style = MaterialTheme.typography.labelSmall,
                                fontFamily = FontFamily.Monospace,
                                color = palette.success
                            )
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Button(
                            onClick = { onNavigate(StudioIdeRoute.CHAT) },
                            modifier = Modifier.weight(1f),
                            shape = RoundedCornerShape(12.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = palette.primary,
                                contentColor = VenomColors.onAccent(palette.primary)
                            )
                        ) {
                            Text("✦ AI Chat", fontWeight = FontWeight.Bold)
                        }
                        OutlinedButton(
                            onClick = {
                                newProjectName = ""
                                showCreateDialog = true
                            },
                            modifier = Modifier.weight(1f),
                            shape = RoundedCornerShape(12.dp),
                            border = BorderStroke(1.dp, palette.border)
                        ) {
                            Text("+ New Project", color = palette.textPrimary)
                        }
                    }
                }
            }
        }

        // Quick IDE Tools Strip
        item {
            Text(
                text = "IDE WORKSPACE",
                style = MaterialTheme.typography.labelSmall,
                color = palette.textSecondary,
                fontWeight = FontWeight.Bold,
                letterSpacing = 1.sp
            )
            Spacer(Modifier.height(8.dp))
            val quickTools = listOf(
                Triple(StudioIdeRoute.EXPLORER, "Files", "$activeProjectFileCount"),
                Triple(StudioIdeRoute.EDITOR, "Editor", "Code"),
                Triple(StudioIdeRoute.TERMINAL, "Terminal", "sh"),
                Triple(StudioIdeRoute.PREVIEW, "Preview", if (uiState.localServerState.isRunning) "Live" else "Off"),
                Triple(StudioIdeRoute.ACTIVITY, "Activity", "${uiState.studioTerminalHistory.size}"),
                Triple(StudioIdeRoute.PROJECTS, "Projects", "${uiState.buildStudioProjects.size}")
            )
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                quickTools.chunked(3).forEach { rowItems ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        rowItems.forEach { (route, title, badge) ->
                            Surface(
                                modifier = Modifier
                                    .weight(1f)
                                    .clickable { onNavigate(route) },
                                shape = RoundedCornerShape(14.dp),
                                color = palette.surface,
                                border = BorderStroke(1.dp, palette.border.copy(alpha = 0.6f))
                            ) {
                                Column(
                                    modifier = Modifier.padding(12.dp),
                                    verticalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text(
                                            text = route.iconGlyph,
                                            style = MaterialTheme.typography.titleMedium,
                                            color = palette.primary
                                        )
                                        Text(
                                            text = badge,
                                            style = MaterialTheme.typography.labelSmall,
                                            fontFamily = FontFamily.Monospace,
                                            color = palette.textSecondary
                                        )
                                    }
                                    Text(
                                        text = title,
                                        style = MaterialTheme.typography.labelLarge,
                                        fontWeight = FontWeight.SemiBold,
                                        color = palette.textPrimary
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        // Recent Projects
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "RECENT PROJECTS",
                    style = MaterialTheme.typography.labelSmall,
                    color = palette.textSecondary,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 1.sp
                )
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(
                        text = "Import ZIP",
                        style = MaterialTheme.typography.labelSmall,
                        color = palette.secondary,
                        modifier = Modifier.clickable { onImportZip() }
                    )
                    Text(
                        text = "See all →",
                        style = MaterialTheme.typography.labelSmall,
                        color = palette.primary,
                        modifier = Modifier.clickable { onNavigate(StudioIdeRoute.PROJECTS) }
                    )
                }
            }
        }

        if (uiState.buildStudioProjects.isEmpty()) {
            item {
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(14.dp),
                    color = palette.surface,
                    border = BorderStroke(1.dp, palette.border.copy(alpha = 0.5f))
                ) {
                    Text(
                        text = "No projects yet. Tap '+ New Project' or ask AI Chat to scaffold a React or HTML app.",
                        style = MaterialTheme.typography.bodySmall,
                        color = palette.textSecondary,
                        modifier = Modifier.padding(16.dp)
                    )
                }
            }
        } else {
            items(uiState.buildStudioProjects.take(4), key = { it.id }) { proj ->
                val isActive = proj.id == uiState.activeStudioWorkspaceProjectId
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable {
                            onSelectProject(proj.id)
                            onNavigate(StudioIdeRoute.EXPLORER)
                        },
                    shape = RoundedCornerShape(14.dp),
                    color = if (isActive) palette.primary.copy(alpha = 0.10f) else palette.surface,
                    border = BorderStroke(1.dp, if (isActive) palette.primary.copy(alpha = 0.5f) else palette.border.copy(alpha = 0.5f))
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 12.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = proj.name,
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold,
                                color = palette.textPrimary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = "${proj.type.label} • v${proj.currentVersionNumber} • ${formatShortTimestamp(proj.updatedAtMs)}",
                                style = MaterialTheme.typography.labelSmall,
                                color = palette.textSecondary
                            )
                        }
                        if (isActive) {
                            Text(
                                text = "ACTIVE",
                                style = MaterialTheme.typography.labelSmall,
                                color = palette.primary,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }
            }
        }

        // Recent Conversations
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "RECENT CONVERSATIONS",
                    style = MaterialTheme.typography.labelSmall,
                    color = palette.textSecondary,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 1.sp
                )
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(
                        text = "+ New Chat",
                        style = MaterialTheme.typography.labelSmall,
                        color = palette.secondary,
                        modifier = Modifier.clickable {
                            onNewChat()
                            onNavigate(StudioIdeRoute.CHAT)
                        }
                    )
                    Text(
                        text = "History →",
                        style = MaterialTheme.typography.labelSmall,
                        color = palette.primary,
                        modifier = Modifier.clickable { onNavigate(StudioIdeRoute.HISTORY) }
                    )
                }
            }
        }

        items(uiState.studioConversations.take(4), key = { it.id }) { conv ->
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable {
                        onSelectConversation(conv.id)
                        onNavigate(StudioIdeRoute.CHAT)
                    },
                shape = RoundedCornerShape(12.dp),
                color = palette.surface,
                border = BorderStroke(1.dp, palette.border.copy(alpha = 0.45f))
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 11.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = conv.title,
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.Medium,
                            color = palette.textPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = "${conv.messages.size} messages • ${formatShortTimestamp(conv.updatedAtMs)}",
                            style = MaterialTheme.typography.labelSmall,
                            color = palette.textSecondary
                        )
                    }
                    Text("›", color = palette.textSecondary, fontSize = 18.sp)
                }
            }
        }

        item { Spacer(Modifier.height(16.dp)) }
    }

    if (showCreateDialog) {
        AlertDialog(
            onDismissRequest = { showCreateDialog = false },
            title = { Text("Create New Project") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(
                        value = newProjectName,
                        onValueChange = { newProjectName = it },
                        label = { Text("Project name (e.g. Portfolio React App)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Text("Starter Template", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold)
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        listOf("react" to "React + Vite", "html" to "HTML/CSS/JS", "android" to "Android").forEach { (id, lbl) ->
                            val sel = selectedTemplate == id
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = if (sel) palette.primary else palette.surfaceElevated,
                                border = BorderStroke(1.dp, if (sel) palette.primary else palette.border),
                                modifier = Modifier
                                    .weight(1f)
                                    .clickable { selectedTemplate = id }
                            ) {
                                Text(
                                    text = lbl,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (sel) VenomColors.onAccent(palette.primary) else palette.textPrimary,
                                    fontWeight = if (sel) FontWeight.Bold else FontWeight.Medium,
                                    modifier = Modifier.padding(vertical = 8.dp, horizontal = 6.dp),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        val finalName = newProjectName.trim().ifBlank {
                            when (selectedTemplate) {
                                "react" -> "React Studio App"
                                "android" -> "Android Compose App"
                                else -> "Web Studio Site"
                            }
                        }
                        onNewProject(finalName, selectedTemplate)
                        showCreateDialog = false
                    }
                ) { Text("Create") }
            },
            dismissButton = {
                TextButton(onClick = { showCreateDialog = false }) { Text("Cancel") }
            }
        )
    }
}

/**
 * C. Dedicated Projects Management Screen.
 */
@Composable
fun StudioIdeProjectsScreen(
    uiState: VenomUiState,
    selectedDetailId: String?,
    palette: BuildStudioPalette,
    onCreateProject: (name: String, template: String) -> Unit,
    onSelectWorkspace: (String) -> Unit,
    onOpenDetail: (String) -> Unit,
    onRenameProject: (String, String) -> Unit,
    onDeleteProject: (String) -> Unit,
    onImportZip: () -> Unit,
    onOpenInExplorer: (String) -> Unit,
    onOpenInPreview: (String) -> Unit
) {
    var search by remember { mutableStateOf("") }
    var showCreate by remember { mutableStateOf(false) }
    var newName by remember { mutableStateOf("") }
    var newTemplate by remember { mutableStateOf("react") }
    var renamingTarget by remember { mutableStateOf<BuildStudioProject?>(null) }
    var renameDraft by remember { mutableStateOf("") }

    val detailProj = selectedDetailId?.let { id -> uiState.buildStudioProjects.firstOrNull { it.id == id } }
    if (detailProj != null) {
        val fileCount = detailProj.currentVersion()?.filesSnapshot?.size ?: 0
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item {
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(16.dp),
                    color = palette.surfaceElevated,
                    border = BorderStroke(1.dp, palette.border)
                ) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(detailProj.name, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, color = palette.textPrimary)
                        Text(
                            "${detailProj.type.label} • $fileCount files • v${detailProj.currentVersionNumber} • Updated ${formatShortTimestamp(detailProj.updatedAtMs)}",
                            style = MaterialTheme.typography.bodySmall,
                            color = palette.textSecondary
                        )
                        if (detailProj.intelligence.purpose.isNotBlank()) {
                            Text(detailProj.intelligence.purpose, style = MaterialTheme.typography.bodyMedium, color = palette.textPrimary)
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button(
                                onClick = {
                                    onSelectWorkspace(detailProj.id)
                                    onOpenInExplorer(detailProj.id)
                                },
                                modifier = Modifier.weight(1f),
                                colors = ButtonDefaults.buttonColors(containerColor = palette.primary, contentColor = VenomColors.onAccent(palette.primary))
                            ) { Text("Open Files") }
                            if (detailProj.type == BuildProjectType.WEBSITE) {
                                OutlinedButton(
                                    onClick = {
                                        onSelectWorkspace(detailProj.id)
                                        onOpenInPreview(detailProj.id)
                                    },
                                    modifier = Modifier.weight(1f)
                                ) { Text("Live Preview", color = palette.primary) }
                            }
                        }
                    }
                }
            }
            item {
                Text("VERSION CHECKPOINTS (${detailProj.versions.size})", style = MaterialTheme.typography.labelSmall, color = palette.textSecondary, fontWeight = FontWeight.Bold)
            }
            items(detailProj.versions.reversed(), key = { it.versionId }) { ver ->
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(12.dp),
                    color = palette.surface,
                    border = BorderStroke(1.dp, palette.border.copy(alpha = 0.5f))
                ) {
                    Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        Text("v${ver.versionNumber} • ${ver.label}", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold, color = palette.textPrimary)
                        Text("${ver.filesSnapshot.size} files • ${formatShortTimestamp(ver.timestampMs)}", style = MaterialTheme.typography.labelSmall, color = palette.textSecondary)
                    }
                }
            }
        }
        return
    }

    val filtered = remember(uiState.buildStudioProjects, search) {
        val q = search.trim()
        if (q.isEmpty()) uiState.buildStudioProjects
        else uiState.buildStudioProjects.filter { it.name.contains(q, ignoreCase = true) || it.folder.contains(q, ignoreCase = true) }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(
                value = search,
                onValueChange = { search = it },
                placeholder = { Text("Search projects...") },
                singleLine = true,
                modifier = Modifier.weight(1f),
                shape = RoundedCornerShape(12.dp)
            )
            Button(
                onClick = {
                    newName = ""
                    showCreate = true
                },
                shape = RoundedCornerShape(12.dp),
                colors = ButtonDefaults.buttonColors(containerColor = palette.primary, contentColor = VenomColors.onAccent(palette.primary))
            ) { Text("+ New") }
        }

        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = onImportZip, shape = RoundedCornerShape(10.dp)) {
                Text("Import ZIP Workspace", style = MaterialTheme.typography.labelMedium, color = palette.secondary)
            }
        }

        LazyColumn(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            items(filtered, key = { it.id }) { proj ->
                val active = proj.id == uiState.activeStudioWorkspaceProjectId
                val fileCount = proj.currentVersion()?.filesSnapshot?.size ?: 0
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onOpenDetail(proj.id) },
                    shape = RoundedCornerShape(14.dp),
                    color = if (active) palette.primary.copy(alpha = 0.09f) else palette.surfaceElevated,
                    border = BorderStroke(1.dp, if (active) palette.primary.copy(alpha = 0.55f) else palette.border.copy(alpha = 0.6f))
                ) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(proj.name, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, color = palette.textPrimary)
                                Text(
                                    "${proj.type.label} • $fileCount files • v${proj.currentVersionNumber} • ${formatShortTimestamp(proj.updatedAtMs)}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = palette.textSecondary
                                )
                            }
                            if (active) {
                                Text("ACTIVE", style = MaterialTheme.typography.labelSmall, color = palette.primary, fontWeight = FontWeight.Bold)
                            }
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            TextButton(onClick = {
                                onSelectWorkspace(proj.id)
                                onOpenInExplorer(proj.id)
                            }) { Text("Open") }
                            TextButton(onClick = {
                                renamingTarget = proj
                                renameDraft = proj.name
                            }) { Text("Rename") }
                            TextButton(onClick = { onDeleteProject(proj.id) }) {
                                Text("Delete", color = palette.danger)
                            }
                        }
                    }
                }
            }
        }
    }

    if (showCreate) {
        AlertDialog(
            onDismissRequest = { showCreate = false },
            title = { Text("New Project") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(
                        value = newName,
                        onValueChange = { newName = it },
                        label = { Text("Project name") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        listOf("react" to "React", "html" to "HTML", "android" to "Android").forEach { (id, lbl) ->
                            val sel = newTemplate == id
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = if (sel) palette.primary else palette.surfaceElevated,
                                border = BorderStroke(1.dp, if (sel) palette.primary else palette.border),
                                modifier = Modifier
                                    .weight(1f)
                                    .clickable { newTemplate = id }
                            ) {
                                Text(
                                    lbl,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (sel) VenomColors.onAccent(palette.primary) else palette.textPrimary,
                                    modifier = Modifier.padding(8.dp)
                                )
                            }
                        }
                    }
                }
            },
            confirmButton = {
                Button(onClick = {
                    onCreateProject(newName.trim().ifBlank { "New ${newTemplate.uppercase()} Project" }, newTemplate)
                    showCreate = false
                }) { Text("Create") }
            },
            dismissButton = { TextButton(onClick = { showCreate = false }) { Text("Cancel") } }
        )
    }

    renamingTarget?.let { target ->
        AlertDialog(
            onDismissRequest = { renamingTarget = null },
            title = { Text("Rename Project") },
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
                    val clean = renameDraft.trim()
                    if (clean.isNotEmpty()) onRenameProject(target.id, clean)
                    renamingTarget = null
                }) { Text("Save") }
            },
            dismissButton = { TextButton(onClick = { renamingTarget = null }) { Text("Cancel") } }
        )
    }
}

/**
 * H. Dedicated Agent Activity & Live Development Tracking Screen.
 */
@Composable
fun StudioAgentActivityScreen(
    uiState: VenomUiState,
    palette: BuildStudioPalette,
    onOpenFile: (String) -> Unit,
    onOpenTerminal: () -> Unit
) {
    val assistantMsgs = remember(uiState.studioChatMessages) {
        uiState.studioChatMessages.filter {
            it.fileChanges.isNotEmpty() || it.commandRuns.isNotEmpty() || it.executionSteps.isNotEmpty()
        }.reversed()
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        // Active running steps
        if (uiState.isStudioChatBusy && uiState.studioLiveExecutionSteps.isNotEmpty()) {
            item {
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(14.dp),
                    color = palette.primary.copy(alpha = 0.12f),
                    border = BorderStroke(1.dp, palette.primary.copy(alpha = 0.5f))
                ) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text("● AGENT RUNNING", style = MaterialTheme.typography.labelMedium, color = palette.primary, fontWeight = FontWeight.Bold)
                        uiState.studioLiveExecutionSteps.forEach { st ->
                            Text(
                                text = "${if (st.completed) "✓" else "◌"} ${st.title} — ${st.detail}",
                                style = MaterialTheme.typography.bodySmall,
                                color = palette.textPrimary
                            )
                        }
                    }
                }
            }
        }

        if (assistantMsgs.isEmpty() && uiState.studioTerminalHistory.isEmpty()) {
            item {
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(14.dp),
                    color = palette.surfaceElevated,
                    border = BorderStroke(1.dp, palette.border)
                ) {
                    Text(
                        text = "No agent activity recorded yet. File edits, terminal commands, builds, and verifications appear here in real time.",
                        style = MaterialTheme.typography.bodySmall,
                        color = palette.textSecondary,
                        modifier = Modifier.padding(16.dp)
                    )
                }
            }
        }

        items(assistantMsgs, key = { it.id }) { msg ->
            AgentActivityEntryCard(
                msg = msg,
                palette = palette,
                onOpenFile = onOpenFile,
                onOpenTerminal = onOpenTerminal
            )
        }
    }
}

@Composable
private fun AgentActivityEntryCard(
    msg: StudioChatMessage,
    palette: BuildStudioPalette,
    onOpenFile: (String) -> Unit,
    onOpenTerminal: () -> Unit
) {
    var expanded by remember { mutableStateOf(false) }
    val hasErrors = msg.commandRuns.any { it.exitCode != 0 }

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { expanded = !expanded },
        shape = RoundedCornerShape(14.dp),
        color = palette.surfaceElevated,
        border = BorderStroke(1.dp, if (hasErrors) palette.danger.copy(alpha = 0.5f) else palette.border.copy(alpha = 0.6f))
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = msg.targetProjectName ?: "Workspace Run",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    color = palette.textPrimary
                )
                Text(
                    text = formatShortTimestamp(msg.timestampMs),
                    style = MaterialTheme.typography.labelSmall,
                    color = palette.textSecondary
                )
            }

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (msg.fileChanges.isNotEmpty()) {
                    Text("${msg.fileChanges.size} file(s)", style = MaterialTheme.typography.labelSmall, color = palette.secondary, fontWeight = FontWeight.SemiBold)
                }
                if (msg.commandRuns.isNotEmpty()) {
                    Text(
                        "${msg.commandRuns.size} command(s)",
                        style = MaterialTheme.typography.labelSmall,
                        color = if (hasErrors) palette.danger else palette.success,
                        fontWeight = FontWeight.SemiBold
                    )
                }
                Text(if (expanded) "Hide details ▲" else "Inspect details ▼", style = MaterialTheme.typography.labelSmall, color = palette.primary)
            }

            if (msg.fileChanges.isNotEmpty()) {
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    msg.fileChanges.forEach { ch ->
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = palette.surface,
                            border = BorderStroke(1.dp, palette.border),
                            modifier = Modifier.clickable { onOpenFile(ch.path) }
                        ) {
                            Text(
                                text = "${ch.action.name} ${ch.path}",
                                style = MaterialTheme.typography.labelSmall,
                                fontFamily = FontFamily.Monospace,
                                color = palette.primary,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                            )
                        }
                    }
                }
            }

            AnimatedVisibility(visible = expanded) {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    HorizontalDivider(color = palette.border.copy(alpha = 0.5f))
                    msg.executionSteps.forEach { step ->
                        Text(
                            text = "${if (step.completed) "✓" else "✕"} ${step.title}: ${step.detail}",
                            style = MaterialTheme.typography.labelSmall,
                            color = palette.textSecondary
                        )
                    }
                    msg.commandRuns.forEach { run ->
                        Surface(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { onOpenTerminal() },
                            shape = RoundedCornerShape(10.dp),
                            color = Color(0xFF0D1117)
                        ) {
                            Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Text(
                                    text = "$ ${run.command}  [exit ${run.exitCode} • ${run.durationMs}ms]",
                                    fontFamily = FontFamily.Monospace,
                                    fontSize = 11.5.sp,
                                    color = if (run.exitCode == 0) Color(0xFF34D399) else Color(0xFFFB7185)
                                )
                                if (run.stdout.isNotBlank()) {
                                    Text(run.stdout.take(500), fontFamily = FontFamily.Monospace, fontSize = 11.sp, color = Color(0xFFE6EDF3))
                                }
                                if (run.stderr.isNotBlank()) {
                                    Text(run.stderr.take(400), fontFamily = FontFamily.Monospace, fontSize = 11.sp, color = Color(0xFFFB7185))
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

/**
 * I. Dedicated Chat History Screen.
 */
@Composable
fun StudioChatHistoryIdeScreen(
    conversations: List<StudioConversation>,
    activeConversationId: String,
    palette: BuildStudioPalette,
    onNewConversation: () -> Unit,
    onSelectConversation: (String) -> Unit,
    onRenameConversation: (String, String) -> Unit,
    onDeleteConversation: (String) -> Unit
) {
    var query by remember { mutableStateOf("") }
    var renaming by remember { mutableStateOf<StudioConversation?>(null) }
    var renameText by remember { mutableStateOf("") }

    val filtered = remember(conversations, query) {
        val q = query.trim()
        if (q.isEmpty()) conversations else conversations.filter { it.title.contains(q, ignoreCase = true) }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                placeholder = { Text("Search conversations...") },
                singleLine = true,
                modifier = Modifier.weight(1f),
                shape = RoundedCornerShape(12.dp)
            )
            Button(
                onClick = onNewConversation,
                shape = RoundedCornerShape(12.dp),
                colors = ButtonDefaults.buttonColors(containerColor = palette.primary, contentColor = VenomColors.onAccent(palette.primary))
            ) { Text("+ New") }
        }

        LazyColumn(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            items(filtered, key = { it.id }) { conv ->
                val isCurrent = conv.id == activeConversationId
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onSelectConversation(conv.id) },
                    shape = RoundedCornerShape(14.dp),
                    color = if (isCurrent) palette.primary.copy(alpha = 0.10f) else palette.surfaceElevated,
                    border = BorderStroke(1.dp, if (isCurrent) palette.primary.copy(alpha = 0.5f) else palette.border.copy(alpha = 0.5f))
                ) {
                    Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(conv.title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold, color = palette.textPrimary)
                        Text(
                            "${conv.messages.size} messages • ${conv.target.shortLabel} • ${formatShortTimestamp(conv.updatedAtMs)}",
                            style = MaterialTheme.typography.labelSmall,
                            color = palette.textSecondary
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            TextButton(onClick = { onSelectConversation(conv.id) }) { Text("Restore") }
                            TextButton(onClick = {
                                renaming = conv
                                renameText = conv.title
                            }) { Text("Rename") }
                            TextButton(onClick = { onDeleteConversation(conv.id) }) { Text("Delete", color = palette.danger) }
                        }
                    }
                }
            }
        }
    }

    renaming?.let { conv ->
        AlertDialog(
            onDismissRequest = { renaming = null },
            title = { Text("Rename Conversation") },
            text = {
                OutlinedTextField(value = renameText, onValueChange = { renameText = it }, singleLine = true, modifier = Modifier.fillMaxWidth())
            },
            confirmButton = {
                Button(onClick = {
                    if (renameText.isNotBlank()) onRenameConversation(conv.id, renameText.trim())
                    renaming = null
                }) { Text("Save") }
            },
            dismissButton = { TextButton(onClick = { renaming = null }) { Text("Cancel") } }
        )
    }
}
