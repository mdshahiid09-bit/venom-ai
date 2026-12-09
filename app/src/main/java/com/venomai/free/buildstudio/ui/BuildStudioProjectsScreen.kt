package com.venomai.free.buildstudio.ui

import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.venomai.free.R
import com.venomai.free.buildstudio.intelligence.ProjectInspectionReport
import com.venomai.free.buildstudio.storage.BuildProjectType
import com.venomai.free.buildstudio.storage.BuildStudioProject
import com.venomai.free.buildstudio.storage.BuildStudioStoragePermissions
import com.venomai.free.buildstudio.storage.BuildStudioStorageUsage
import com.venomai.free.buildstudio.storage.ProjectSaveResult
import com.venomai.free.buildstudio.storage.ProjectSortOrder
import com.venomai.free.data.model.VenomUiState
import com.venomai.free.ui.theme.LocalBuildStudioPalette
import com.venomai.free.ui.theme.VenomBuildStudioTheme
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private enum class ProjectTypeFilter(val label: String) {
    ALL("All"),
    WEBSITE("Website"),
    ANDROID("Android"),
    FAVORITES("Favorites")
}

@Composable
fun BuildStudioProjectsScreen(
    uiState: VenomUiState,
    onBack: () -> Unit,
    onOpenProject: (BuildStudioProject) -> Unit,
    onRenameProject: (String, String, Boolean) -> ProjectSaveResult,
    onDuplicateProject: (String) -> Unit,
    onDeleteProject: (String) -> Unit,
    onToggleFavorite: (String) -> Unit,
    onUpdateFolderTags: (String, String, String) -> Unit,
    onInspectIntelligence: (String) -> ProjectInspectionReport?,
    onSaveIntelligenceNotes: (String, String, String) -> Unit,
    onClearIntelligence: (String) -> Unit,
    onCreateProject: (String, BuildProjectType, String) -> Unit,
    onGetProjectFiles: (String) -> Map<String, String>,
    onSaveProjectFile: (String, String, String) -> Unit,
    onDeleteProjectFile: (String, String) -> Unit,
    onRenameProjectFile: (String, String, String) -> Unit
) {
    VenomBuildStudioTheme(themeMode = uiState.settings.buildStudioThemeMode) {
        val palette = LocalBuildStudioPalette.current
        val context = LocalContext.current
        val lifecycleOwner = LocalLifecycleOwner.current
        var refreshTick by remember { mutableIntStateOf(0) }

        DisposableEffect(lifecycleOwner) {
            val obs = LifecycleEventObserver { _, ev ->
                if (ev == Lifecycle.Event.ON_RESUME) refreshTick++
            }
            lifecycleOwner.lifecycle.addObserver(obs)
            onDispose { lifecycleOwner.lifecycle.removeObserver(obs) }
        }

        val storagePerm = remember(refreshTick) { BuildStudioStoragePermissions.inspect(context) }
        val legacyPermLauncher = rememberLauncherForActivityResult(
            contract = ActivityResultContracts.RequestMultiplePermissions()
        ) { refreshTick++ }

        var searchQuery by remember { mutableStateOf("") }
        var typeFilter by remember { mutableStateOf(ProjectTypeFilter.ALL) }
        var folderFilter by remember { mutableStateOf("All Folders") }
        var sortOrder by remember { mutableStateOf(ProjectSortOrder.UPDATED_DESC) }

        var renameTarget by remember { mutableStateOf<BuildStudioProject?>(null) }
        var renameDraft by remember { mutableStateOf("") }
        var overwriteConflict by remember { mutableStateOf<Pair<BuildStudioProject, String>?>(null) }
        var deleteTarget by remember { mutableStateOf<BuildStudioProject?>(null) }
        var metaTarget by remember { mutableStateOf<BuildStudioProject?>(null) }
        var folderDraft by remember { mutableStateOf("") }
        var tagsDraft by remember { mutableStateOf("") }
        var intelligenceTarget by remember { mutableStateOf<BuildStudioProject?>(null) }
        var intelligenceReport by remember { mutableStateOf<ProjectInspectionReport?>(null) }
        var purposeDraft by remember { mutableStateOf("") }
        var pendingDraft by remember { mutableStateOf("") }
        var showCreateDialog by remember { mutableStateOf(false) }
        var newProjName by remember { mutableStateOf("") }
        var newProjFolder by remember { mutableStateOf("General") }
        var newProjType by remember { mutableStateOf(BuildProjectType.WEBSITE) }
        var explorerTarget by remember { mutableStateOf<BuildStudioProject?>(null) }
        var explorerFiles by remember { mutableStateOf<Map<String, String>>(emptyMap()) }
        var explorerSearch by remember { mutableStateOf("") }
        var selectedFilePath by remember { mutableStateOf<String?>(null) }
        var selectedFileDraft by remember { mutableStateOf("") }
        var newFilePathDraft by remember { mutableStateOf("") }
        var renameFileDraft by remember { mutableStateOf("") }

        val folders = remember(uiState.buildStudioProjects) {
            listOf("All Folders") + uiState.buildStudioProjects.map { it.folder }.distinct().sorted()
        }

        val filteredProjects = remember(
            uiState.buildStudioProjects,
            searchQuery,
            typeFilter,
            folderFilter,
            sortOrder
        ) {
            val q = searchQuery.trim().lowercase()
            val filtered = uiState.buildStudioProjects.filter { p ->
                val matchesType = when (typeFilter) {
                    ProjectTypeFilter.ALL -> true
                    ProjectTypeFilter.WEBSITE -> p.type == BuildProjectType.WEBSITE
                    ProjectTypeFilter.ANDROID -> p.type == BuildProjectType.ANDROID_APP
                    ProjectTypeFilter.FAVORITES -> p.isFavorite
                }
                val matchesFolder = folderFilter == "All Folders" || p.folder.equals(folderFilter, ignoreCase = true)
                val matchesQuery = q.isEmpty() ||
                    p.name.lowercase().contains(q) ||
                    p.folder.lowercase().contains(q) ||
                    p.tags.any { it.lowercase().contains(q) } ||
                    p.packageName.lowercase().contains(q)
                matchesType && matchesFolder && matchesQuery
            }
            when (sortOrder) {
                ProjectSortOrder.UPDATED_DESC -> filtered.sortedByDescending { it.updatedAtMs }
                ProjectSortOrder.NAME_ASC -> filtered.sortedBy { it.name.lowercase() }
                ProjectSortOrder.SIZE_DESC -> filtered.sortedByDescending { it.sizeBytes }
            }
        }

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
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 18.dp, vertical = 14.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    FilledTonalIconButton(
                        onClick = onBack,
                        colors = IconButtonDefaults.filledTonalIconButtonColors(
                            containerColor = palette.surfaceElevated,
                            contentColor = palette.textPrimary
                        )
                    ) {
                        Icon(
                            painter = painterResource(R.drawable.ic_arrow_back),
                            contentDescription = "Back",
                            modifier = Modifier.size(20.dp)
                        )
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "My Projects & Storage",
                            style = MaterialTheme.typography.headlineSmall,
                            color = palette.textPrimary,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = "${uiState.buildStudioProjects.size} local project(s)",
                            style = MaterialTheme.typography.bodyMedium,
                            color = palette.textSecondary
                        )
                    }
                }

                // Storage Permission Card (MANAGE_EXTERNAL_STORAGE + Android <=10 + SAF Fallback)
                ElevatedCard(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(20.dp),
                    colors = CardDefaults.elevatedCardColors(containerColor = palette.surface)
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "Storage Permissions",
                                style = MaterialTheme.typography.titleMedium,
                                color = palette.textPrimary,
                                fontWeight = FontWeight.Bold
                            )
                            val badgeColor = if (storagePerm.hasDirectExternalAccess) palette.success else palette.warning
                            Surface(
                                color = badgeColor.copy(alpha = 0.16f),
                                shape = RoundedCornerShape(10.dp)
                            ) {
                                Text(
                                    text = if (storagePerm.hasDirectExternalAccess) "GRANTED" else "SAF FALLBACK",
                                    style = MaterialTheme.typography.labelLarge,
                                    color = badgeColor,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                                )
                            }
                        }
                        Text(
                            text = storagePerm.effectiveModeLabel,
                            style = MaterialTheme.typography.bodyLarge,
                            color = palette.textPrimary,
                            fontWeight = FontWeight.Medium
                        )
                        Text(
                            text = storagePerm.explanationText,
                            style = MaterialTheme.typography.bodyMedium,
                            color = palette.textSecondary
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Button(
                                onClick = {
                                    if (storagePerm.isAllFilesAccessRequired) {
                                        try {
                                            context.startActivity(BuildStudioStoragePermissions.createAllFilesAccessIntent(context))
                                        } catch (_: Exception) {
                                            val fallback = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${context.packageName}"))
                                                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                            try { context.startActivity(fallback) } catch (_: Exception) {}
                                        }
                                    } else {
                                        val perms = BuildStudioStoragePermissions.legacyRuntimePermissions()
                                        if (perms.isNotEmpty() && !storagePerm.hasDirectExternalAccess) {
                                            legacyPermLauncher.launch(perms)
                                        } else {
                                            val appSettings = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${context.packageName}"))
                                                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                            try { context.startActivity(appSettings) } catch (_: Exception) {}
                                        }
                                    }
                                },
                                modifier = Modifier.weight(1f),
                                shape = RoundedCornerShape(14.dp),
                                colors = ButtonDefaults.buttonColors(containerColor = palette.primary, contentColor = Color.White)
                            ) {
                                Text(
                                    if (storagePerm.hasDirectExternalAccess) "Manage Storage Settings"
                                    else if (storagePerm.isAllFilesAccessRequired) "Grant All Files Access"
                                    else "Grant Storage Permission"
                                )
                            }
                        }
                    }
                }

                // Storage Usage Card
                val usage = uiState.buildStudioStorageUsage
                if (usage != null) {
                    ElevatedCard(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(20.dp),
                        colors = CardDefaults.elevatedCardColors(containerColor = palette.surface)
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(16.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column {
                                Text(
                                    text = "Workspace Storage Used",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = palette.textSecondary
                                )
                                Text(
                                    text = "${BuildStudioStorageUsage.formatBytes(usage.totalBytesUsed)} (${usage.websiteCount} Web • ${usage.androidCount} Android)",
                                    style = MaterialTheme.typography.titleMedium,
                                    color = palette.textPrimary,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                            Button(
                                onClick = { showCreateDialog = true },
                                shape = RoundedCornerShape(12.dp),
                                colors = ButtonDefaults.buttonColors(containerColor = palette.primary)
                            ) { Text("+ New Project") }
                            Text(
                                text = "Free: ${BuildStudioStorageUsage.formatBytes(usage.availableBytesOnDevice)}",
                                style = MaterialTheme.typography.labelLarge,
                                color = palette.secondary
                            )
                        }
                    }
                }

                // Search, Filters & Sort
                OutlinedTextField(
                    value = searchQuery,
                    onValueChange = { searchQuery = it },
                    label = { Text("Search projects, folders, tags, or package") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    ProjectTypeFilter.entries.forEach { f ->
                        FilterChip(
                            selected = typeFilter == f,
                            onClick = { typeFilter = f },
                            label = { Text(f.label) }
                        )
                    }
                    ProjectSortOrder.entries.forEach { s ->
                        FilterChip(
                            selected = sortOrder == s,
                            onClick = { sortOrder = s },
                            label = { Text("Sort: ${s.label}") }
                        )
                    }
                }

                if (folders.size > 1) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        folders.forEach { f ->
                            FilterChip(
                                selected = folderFilter == f,
                                onClick = { folderFilter = f },
                                label = { Text(f) }
                            )
                        }
                    }
                }

                if (filteredProjects.isEmpty()) {
                    ElevatedCard(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(20.dp),
                        colors = CardDefaults.elevatedCardColors(containerColor = palette.surface)
                    ) {
                        Column(modifier = Modifier.padding(20.dp)) {
                            Text(
                                text = "No matching projects yet",
                                style = MaterialTheme.typography.titleMedium,
                                color = palette.textPrimary,
                                fontWeight = FontWeight.SemiBold
                            )
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(
                                text = "Generate a website or Android project ZIP in Build Studio and it will automatically appear here.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = palette.textSecondary
                            )
                        }
                    }
                } else {
                    filteredProjects.forEach { project ->
                        ProjectItemCard(
                            project = project,
                            onOpen = { onOpenProject(project) },
                            onToggleFavorite = { onToggleFavorite(project.id) },
                            onRename = {
                                renameTarget = project
                                renameDraft = project.name
                            },
                            onDuplicate = { onDuplicateProject(project.id) },
                            onEditMeta = {
                                metaTarget = project
                                folderDraft = project.folder
                                tagsDraft = project.tags.joinToString(", ")
                            },
                            onInspect = {
                                val report = onInspectIntelligence(project.id)
                                intelligenceTarget = project
                                intelligenceReport = report
                                purposeDraft = report?.purpose ?: project.intelligence.purpose
                                pendingDraft = (report?.pendingItems ?: project.intelligence.pendingFeatures).joinToString(", ")
                            },
                            onExploreFiles = {
                                val files = onGetProjectFiles(project.id)
                                explorerTarget = project
                                explorerFiles = files
                                explorerSearch = ""
                                val first = files.keys.sorted().firstOrNull()
                                selectedFilePath = first
                                selectedFileDraft = first?.let { files[it] }.orEmpty()
                                renameFileDraft = first.orEmpty()
                            },
                            onDelete = { deleteTarget = project }
                        )
                    }
                }

                Spacer(modifier = Modifier.height(14.dp))
            }
        }

        // Rename Dialog (respects overwrite confirmation)
        val ren = renameTarget
        if (ren != null) {
            AlertDialog(
                onDismissRequest = { renameTarget = null },
                title = { Text("Rename Project") },
                text = {
                    OutlinedTextField(
                        value = renameDraft,
                        onValueChange = { renameDraft = it },
                        label = { Text("New Project Name") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                },
                confirmButton = {
                    Button(
                        onClick = {
                            when (val res = onRenameProject(ren.id, renameDraft, false)) {
                                is ProjectSaveResult.NameConflict -> {
                                    overwriteConflict = ren to renameDraft
                                    renameTarget = null
                                }
                                is ProjectSaveResult.Success -> renameTarget = null
                                is ProjectSaveResult.Error -> Unit
                            }
                        }
                    ) { Text("Save") }
                },
                dismissButton = {
                    TextButton(onClick = { renameTarget = null }) { Text("Cancel") }
                }
            )
        }

        val conflict = overwriteConflict
        if (conflict != null) {
            AlertDialog(
                onDismissRequest = { overwriteConflict = null },
                title = { Text("Confirm Overwrite") },
                text = { Text("A project named '${conflict.second}' already exists. Replace it?") },
                confirmButton = {
                    Button(onClick = {
                        onRenameProject(conflict.first.id, conflict.second, true)
                        overwriteConflict = null
                    }) { Text("Overwrite") }
                },
                dismissButton = {
                    TextButton(onClick = { overwriteConflict = null }) { Text("Cancel") }
                }
            )
        }

        val meta = metaTarget
        if (meta != null) {
            AlertDialog(
                onDismissRequest = { metaTarget = null },
                title = { Text("Folder & Tags") },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(
                            value = folderDraft,
                            onValueChange = { folderDraft = it },
                            label = { Text("Folder") },
                            singleLine = true
                        )
                        OutlinedTextField(
                            value = tagsDraft,
                            onValueChange = { tagsDraft = it },
                            label = { Text("Tags (comma separated)") },
                            singleLine = true
                        )
                    }
                },
                confirmButton = {
                    Button(onClick = {
                        onUpdateFolderTags(meta.id, folderDraft, tagsDraft)
                        metaTarget = null
                    }) { Text("Save") }
                },
                dismissButton = {
                    TextButton(onClick = { metaTarget = null }) { Text("Cancel") }
                }
            )
        }

        val del = deleteTarget
        if (del != null) {
            AlertDialog(
                onDismissRequest = { deleteTarget = null },
                title = { Text("Delete Project?") },
                text = { Text("Permanently delete '${del.name}' and all its local files and version history?") },
                confirmButton = {
                    Button(
                        onClick = {
                            onDeleteProject(del.id)
                            deleteTarget = null
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = palette.danger, contentColor = Color.White)
                    ) { Text("Delete") }
                },
                dismissButton = {
                    TextButton(onClick = { deleteTarget = null }) { Text("Cancel") }
                }
            )
        }

        val intelProj = intelligenceTarget
        if (intelProj != null) {
            AlertDialog(
                onDismissRequest = { intelligenceTarget = null },
                title = { Text("Project Intelligence: ${intelProj.name}") },
                text = {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        val rep = intelligenceReport
                        if (rep != null) {
                            Text(
                                text = "Files (${rep.fileReferences.size}): ${rep.fileReferences.take(8).joinToString(", ")}",
                                style = MaterialTheme.typography.bodySmall,
                                color = palette.textSecondary
                            )
                            Text(
                                text = "Implemented: ${rep.implementedItems.ifEmpty { listOf("None") }.joinToString(", ")}",
                                style = MaterialTheme.typography.bodySmall,
                                color = palette.secondary
                            )
                            if (rep.detectedIssues.isNotEmpty()) {
                                Text(
                                    text = "Issues: ${rep.detectedIssues.joinToString("; ")}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = palette.danger
                                )
                            }
                            if (intelProj.hosting.siteUrl.isNotBlank()) {
                                Text(
                                    text = "Live URL (${if (intelProj.hosting.isVerifiedLive) "Verified" else "Unverified"}): ${intelProj.hosting.siteUrl}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = palette.primary
                                )
                            }
                        }
                        OutlinedTextField(
                            value = purposeDraft,
                            onValueChange = { purposeDraft = it },
                            label = { Text("Project Purpose") },
                            maxLines = 3,
                            modifier = Modifier.fillMaxWidth()
                        )
                        OutlinedTextField(
                            value = pendingDraft,
                            onValueChange = { pendingDraft = it },
                            label = { Text("Pending Features (comma separated)") },
                            maxLines = 3,
                            modifier = Modifier.fillMaxWidth()
                        )
                        TextButton(
                            onClick = {
                                onClearIntelligence(intelProj.id)
                                intelligenceTarget = null
                            }
                        ) {
                            Text("Clear Project Memory", color = palette.danger)
                        }
                    }
                },
                confirmButton = {
                    Button(
                        onClick = {
                            onSaveIntelligenceNotes(intelProj.id, purposeDraft, pendingDraft)
                            intelligenceTarget = null
                        }
                    ) { Text("Save Memory") }
                },
                dismissButton = {
                    TextButton(onClick = { intelligenceTarget = null }) { Text("Close") }
                }
            )
        }

        if (showCreateDialog) {
            AlertDialog(
                onDismissRequest = { showCreateDialog = false },
                title = { Text("Create New Project") },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(
                            value = newProjName,
                            onValueChange = { newProjName = it },
                            label = { Text("Project Name") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        OutlinedTextField(
                            value = newProjFolder,
                            onValueChange = { newProjFolder = it },
                            label = { Text("Folder") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            FilterChip(
                                selected = newProjType == BuildProjectType.WEBSITE,
                                onClick = { newProjType = BuildProjectType.WEBSITE },
                                label = { Text("Website") }
                            )
                            FilterChip(
                                selected = newProjType == BuildProjectType.ANDROID_APP,
                                onClick = { newProjType = BuildProjectType.ANDROID_APP },
                                label = { Text("Android App") }
                            )
                        }
                    }
                },
                confirmButton = {
                    Button(
                        onClick = {
                            onCreateProject(newProjName, newProjType, newProjFolder)
                            newProjName = ""
                            showCreateDialog = false
                        },
                        enabled = newProjName.isNotBlank()
                    ) { Text("Create") }
                },
                dismissButton = {
                    TextButton(onClick = { showCreateDialog = false }) { Text("Cancel") }
                }
            )
        }

        val expProj = explorerTarget
        if (expProj != null) {
            AlertDialog(
                onDismissRequest = { explorerTarget = null },
                title = { Text("File Explorer • ${expProj.name}") },
                text = {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedTextField(
                            value = explorerSearch,
                            onValueChange = { explorerSearch = it },
                            label = { Text("Search project files") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                            OutlinedTextField(
                                value = newFilePathDraft,
                                onValueChange = { newFilePathDraft = it },
                                label = { Text("New file path") },
                                singleLine = true,
                                modifier = Modifier.weight(1f)
                            )
                            Button(
                                onClick = {
                                    val p = newFilePathDraft.trim()
                                    if (p.isNotEmpty()) {
                                        onSaveProjectFile(expProj.id, p, "// New file: $p\n")
                                        val updated = onGetProjectFiles(expProj.id)
                                        explorerFiles = updated
                                        selectedFilePath = p
                                        selectedFileDraft = updated[p].orEmpty()
                                        renameFileDraft = p
                                        newFilePathDraft = ""
                                    }
                                },
                                enabled = newFilePathDraft.isNotBlank()
                            ) { Text("+ File") }
                        }

                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            explorerFiles.keys.sorted()
                                .filter { explorerSearch.isBlank() || it.contains(explorerSearch, ignoreCase = true) }
                                .forEach { path ->
                                    FilterChip(
                                        selected = selectedFilePath == path,
                                        onClick = {
                                            selectedFilePath = path
                                            selectedFileDraft = explorerFiles[path].orEmpty()
                                            renameFileDraft = path
                                        },
                                        label = { Text(path, style = MaterialTheme.typography.labelSmall) }
                                    )
                                }
                        }

                        val activePath = selectedFilePath
                        if (activePath != null) {
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                                OutlinedTextField(
                                    value = renameFileDraft,
                                    onValueChange = { renameFileDraft = it },
                                    label = { Text("Rename file") },
                                    singleLine = true,
                                    modifier = Modifier.weight(1f)
                                )
                                OutlinedButton(
                                    onClick = {
                                        onRenameProjectFile(expProj.id, activePath, renameFileDraft)
                                        val updated = onGetProjectFiles(expProj.id)
                                        explorerFiles = updated
                                        selectedFilePath = renameFileDraft.trim()
                                    },
                                    enabled = renameFileDraft.isNotBlank() && renameFileDraft.trim() != activePath
                                ) { Text("Rename") }
                                OutlinedButton(
                                    onClick = {
                                        onDeleteProjectFile(expProj.id, activePath)
                                        val updated = onGetProjectFiles(expProj.id)
                                        explorerFiles = updated
                                        val next = updated.keys.sorted().firstOrNull()
                                        selectedFilePath = next
                                        selectedFileDraft = next?.let { updated[it] }.orEmpty()
                                    }
                                ) { Text("Del", color = palette.danger) }
                            }
                            OutlinedTextField(
                                value = selectedFileDraft,
                                onValueChange = { selectedFileDraft = it },
                                label = { Text("Editing: $activePath") },
                                minLines = 6,
                                maxLines = 12,
                                modifier = Modifier.fillMaxWidth()
                            )
                            Button(
                                onClick = {
                                    onSaveProjectFile(expProj.id, activePath, selectedFileDraft)
                                    explorerFiles = onGetProjectFiles(expProj.id)
                                },
                                modifier = Modifier.fillMaxWidth()
                            ) { Text("Save File (Auto-Backup)") }
                        }
                    }
                },
                confirmButton = {
                    TextButton(onClick = { explorerTarget = null }) { Text("Close") }
                }
            )
        }
    }
}

@Composable
private fun ProjectItemCard(
    project: BuildStudioProject,
    onOpen: () -> Unit,
    onToggleFavorite: () -> Unit,
    onRename: () -> Unit,
    onDuplicate: () -> Unit,
    onEditMeta: () -> Unit,
    onInspect: () -> Unit,
    onExploreFiles: () -> Unit,
    onDelete: () -> Unit
) {
    val palette = LocalBuildStudioPalette.current
    val dateLabel = remember(project.updatedAtMs) {
        SimpleDateFormat("dd MMM, HH:mm", Locale.US).format(Date(project.updatedAtMs))
    }

    ElevatedCard(
        modifier = Modifier
            .fillMaxWidth()
            .animateContentSize(),
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.elevatedCardColors(containerColor = palette.surface)
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = project.name,
                        style = MaterialTheme.typography.titleMedium,
                        color = palette.textPrimary,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = "${project.type.label} • v${project.currentVersionNumber} • ${BuildStudioStorageUsage.formatBytes(project.sizeBytes)} • $dateLabel",
                        style = MaterialTheme.typography.bodyMedium,
                        color = palette.textSecondary
                    )
                }
                Surface(
                    color = palette.primary.copy(alpha = 0.14f),
                    shape = RoundedCornerShape(10.dp),
                    border = BorderStroke(1.dp, palette.primary.copy(alpha = 0.35f))
                ) {
                    Text(
                        text = project.verificationStatus.label.uppercase(),
                        style = MaterialTheme.typography.labelSmall,
                        color = palette.primary,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                    )
                }
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Surface(color = palette.surfaceSubtle, shape = RoundedCornerShape(8.dp)) {
                    Text(
                        text = "Folder: ${project.folder}",
                        style = MaterialTheme.typography.labelSmall,
                        color = palette.textSecondary,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                    )
                }
                project.tags.forEach { t ->
                    Surface(color = palette.secondary.copy(alpha = 0.12f), shape = RoundedCornerShape(8.dp)) {
                        Text(
                            text = "#$t",
                            style = MaterialTheme.typography.labelSmall,
                            color = palette.secondary,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                        )
                    }
                }
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Button(
                    onClick = onOpen,
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = palette.primary, contentColor = Color.White)
                ) { Text("Open") }
                OutlinedButton(onClick = onToggleFavorite, shape = RoundedCornerShape(12.dp)) {
                    Text(if (project.isFavorite) "Unfavorite" else "Favorite")
                }
                OutlinedButton(onClick = onRename, shape = RoundedCornerShape(12.dp)) { Text("Rename") }
                OutlinedButton(onClick = onDuplicate, shape = RoundedCornerShape(12.dp)) { Text("Duplicate") }
                OutlinedButton(onClick = onEditMeta, shape = RoundedCornerShape(12.dp)) { Text("Folder/Tags") }
                OutlinedButton(onClick = onInspect, shape = RoundedCornerShape(12.dp)) { Text("Intelligence") }
                OutlinedButton(onClick = onExploreFiles, shape = RoundedCornerShape(12.dp)) { Text("Files") }
                OutlinedButton(
                    onClick = onDelete,
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(1.dp, palette.danger.copy(alpha = 0.6f))
                ) { Text("Delete", color = palette.danger) }
            }
        }
    }
}
