package com.venomai.free.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.venomai.free.R
import com.venomai.free.taskagent.VenomProjectItem
import com.venomai.free.taskagent.VenomProjectType
import com.venomai.free.taskagent.VenomProjectsManager
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MyProjectsGridScreen(
    onBack: () -> Unit,
    onLaunchWebsiteLocalhost: (VenomProjectItem) -> Unit = {},
    onOpenProjectInTasks: (VenomProjectItem) -> Unit = {}
) {
    val context = LocalContext.current
    val manager = remember { VenomProjectsManager(context) }

    var projects by remember { mutableStateOf<List<VenomProjectItem>>(emptyList()) }
    var errorText by remember { mutableStateOf<String?>(null) }
    var renameTarget by remember { mutableStateOf<VenomProjectItem?>(null) }
    var renameDraft by remember { mutableStateOf("") }
    var deleteTarget by remember { mutableStateOf<VenomProjectItem?>(null) }
    var showExitConfirm by remember { mutableStateOf(false) }

    fun reload() {
        manager.listProjects().fold(
            onSuccess = {
                projects = it
                errorText = null
            },
            onFailure = { err ->
                errorText = err.message ?: "Projects load nahi ho paaye."
            }
        )
    }

    LaunchedEffect(Unit) { reload() }

    BackHandler {
        if (renameTarget != null) {
            renameTarget = null
        } else if (deleteTarget != null) {
            deleteTarget = null
        } else {
            showExitConfirm = true
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text("My Projects", fontWeight = FontWeight.Bold)
                        Text(
                            text = manager.getProjectsRootPath(),
                            style = MaterialTheme.typography.labelSmall,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                },
                navigationIcon = {
                    TextButton(onClick = { showExitConfirm = true }) {
                        Text("←", fontSize = 20.sp, fontWeight = FontWeight.Bold)
                    }
                },
                actions = {
                    TextButton(onClick = { reload() }) {
                        Text("Refresh", fontWeight = FontWeight.SemiBold)
                    }
                }
            )
        }
    ) { padding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
        ) {
            when {
                errorText != null -> {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(24.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center
                    ) {
                        Text(
                            text = "⚠",
                            fontSize = 40.sp,
                            color = MaterialTheme.colorScheme.error
                        )
                        Spacer(Modifier.height(12.dp))
                        Text(
                            text = errorText.orEmpty(),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.error
                        )
                        Spacer(Modifier.height(12.dp))
                        Button(onClick = { reload() }) {
                            Text("Retry")
                        }
                    }
                }

                projects.isEmpty() -> {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(24.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center
                    ) {
                        Icon(
                            painter = painterResource(id = R.drawable.ic_document),
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary
                        )
                        Spacer(Modifier.height(12.dp))
                        Text(
                            text = "Abhi koi project ya file nahi hai",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold
                        )
                        Spacer(Modifier.height(6.dp))
                        Text(
                            text = "Tasks tab ya Voice se website, React app, PDF, CSV ya ZIP banayein — sab yahan GridView mein save honge.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                else -> {
                    LazyVerticalGrid(
                        columns = GridCells.Adaptive(minSize = 160.dp),
                        contentPadding = PaddingValues(12.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier.fillMaxSize()
                    ) {
                        items(projects, key = { it.absolutePath }) { item ->
                            ProjectGridCard(
                                item = item,
                                onOpen = { onOpenProjectInTasks(item) },
                                onLaunchLocalhost = { onLaunchWebsiteLocalhost(item) },
                                onRename = {
                                    renameTarget = item
                                    renameDraft = item.name
                                },
                                onDelete = { deleteTarget = item }
                            )
                        }
                    }
                }
            }
        }
    }

    renameTarget?.let { target ->
        AlertDialog(
            onDismissRequest = { renameTarget = null },
            title = { Text("Rename Project") },
            text = {
                OutlinedTextField(
                    value = renameDraft,
                    onValueChange = { renameDraft = it },
                    singleLine = true,
                    label = { Text("New Name") },
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                Button(onClick = {
                    manager.renameProject(target.absolutePath, renameDraft).fold(
                        onSuccess = {
                            renameTarget = null
                            reload()
                        },
                        onFailure = { err ->
                            errorText = err.message
                            renameTarget = null
                        }
                    )
                }) { Text("Save") }
            },
            dismissButton = {
                TextButton(onClick = { renameTarget = null }) { Text("Cancel") }
            }
        )
    }

    deleteTarget?.let { target ->
        AlertDialog(
            onDismissRequest = { deleteTarget = null },
            title = { Text("Permanent Delete Warning") },
            text = {
                Text("Kya aap sach mein '${target.name}' (${target.type.label}) ko permanently delete karna chahte hain? Yeh wapas nahi aayega.")
            },
            confirmButton = {
                Button(
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
                    onClick = {
                        manager.deleteProject(target.absolutePath).fold(
                            onSuccess = {
                                deleteTarget = null
                                reload()
                            },
                            onFailure = { err ->
                                errorText = err.message
                                deleteTarget = null
                            }
                        )
                    }
                ) { Text("Delete") }
            },
            dismissButton = {
                TextButton(onClick = { deleteTarget = null }) { Text("Cancel") }
            }
        )
    }

    if (showExitConfirm) {
        AlertDialog(
            onDismissRequest = { showExitConfirm = false },
            title = { Text("Exit My Projects?") },
            text = { Text("Kya aap My Projects screen band karke wapas jaana chahte hain?") },
            confirmButton = {
                Button(onClick = {
                    showExitConfirm = false
                    onBack()
                }) { Text("Haan, Back") }
            },
            dismissButton = {
                TextButton(onClick = { showExitConfirm = false }) { Text("Ruko") }
            }
        )
    }
}

@Composable
private fun ProjectGridCard(
    item: VenomProjectItem,
    onOpen: () -> Unit,
    onLaunchLocalhost: () -> Unit,
    onRename: () -> Unit,
    onDelete: () -> Unit
) {
    val iconRes = when (item.type) {
        VenomProjectType.REACT_WEB, VenomProjectType.STATIC_WEB -> R.drawable.ic_external_link
        VenomProjectType.ZIP_ARCHIVE -> R.drawable.ic_attach_file
        else -> R.drawable.ic_document
    }
    val dateStr = remember(item.lastModifiedMs) {
        SimpleDateFormat("dd MMM, HH:mm", Locale.getDefault()).format(Date(item.lastModifiedMs))
    }

    Card(
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f)),
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onOpen() }
    ) {
        Column(modifier = Modifier.padding(12.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth()
            ) {
                Icon(
                    painter = painterResource(id = iconRes),
                    contentDescription = item.type.label,
                    tint = MaterialTheme.colorScheme.primary
                )
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = MaterialTheme.colorScheme.primary.copy(alpha = 0.14f)
                ) {
                    Text(
                        text = item.type.label,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                    )
                }
            }
            Spacer(Modifier.height(8.dp))
            Text(
                text = item.name,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(Modifier.height(4.dp))
            Text(
                text = "${formatBytesShort(item.sizeBytes)} • $dateStr",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(Modifier.height(8.dp))
            Row(
                horizontalArrangement = Arrangement.End,
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth()
            ) {
                if (item.hasIndexHtml || item.hasPackageJson) {
                    TextButton(onClick = onLaunchLocalhost, contentPadding = PaddingValues(horizontal = 6.dp, vertical = 2.dp)) {
                        Text("Run", color = Color(0xFF22C55E), style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold)
                    }
                    Spacer(Modifier.width(2.dp))
                }
                TextButton(onClick = onRename, contentPadding = PaddingValues(horizontal = 6.dp, vertical = 2.dp)) {
                    Text("Edit", style = MaterialTheme.typography.labelSmall)
                }
                TextButton(onClick = onDelete, contentPadding = PaddingValues(horizontal = 6.dp, vertical = 2.dp)) {
                    Text("Del", color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.labelSmall)
                }
            }
        }
    }
}

private fun formatBytesShort(bytes: Long): String {
    if (bytes < 1024L) return "$bytes B"
    val kb = bytes / 1024.0
    if (kb < 1024.0) return String.format(Locale.US, "%.1f KB", kb)
    val mb = kb / 1024.0
    return String.format(Locale.US, "%.1f MB", mb)
}
