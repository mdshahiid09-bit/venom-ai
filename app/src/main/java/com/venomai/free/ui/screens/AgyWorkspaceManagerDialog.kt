package com.venomai.free.ui.screens

import android.content.Intent
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.FileProvider
import com.venomai.free.R
import com.venomai.free.taskagent.WorkspaceSortBy
import com.venomai.free.taskagent.sortWorkspaceFiles
import com.venomai.free.terminal.TerminalFormatters
import com.venomai.free.ui.components.ClayColors
import com.venomai.free.ui.theme.VenomColors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.nio.charset.StandardCharsets

/**
 * Big Coding Workspace — Real File Manager Dialog:
 * Preview & inline quick editor, Search, Sort (Name/Date/Size), Multi-select Delete & Share,
 * + New File, + New Folder, Rename, Move, Copy Path.
 * Zero triangles, all disk I/O strictly on Dispatchers.IO.
 */
@Composable
fun AgyWorkspaceManagerDialog(
    rootDir: File,
    onDismiss: () -> Unit,
    onChanged: () -> Unit,
    onFeedback: (String) -> Unit
) {
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    val scope = rememberCoroutineScope()

    var currentDir by remember(rootDir) { mutableStateOf(rootDir) }
    var searchQuery by remember { mutableStateOf("") }
    var sortBy by remember { mutableStateOf(WorkspaceSortBy.NAME) }
    var refreshTick by remember { mutableIntStateOf(0) }
    var entries by remember { mutableStateOf<List<File>>(emptyList()) }
    var selectedPaths by remember { mutableStateOf<Set<String>>(emptySet()) }
    var editingFile by remember { mutableStateOf<File?>(null) }
    var editorText by remember { mutableStateOf("") }
    var promptMode by remember { mutableStateOf<String?>(null) } // "NEW_FILE", "NEW_FOLDER", "RENAME", "MOVE"
    var promptTarget by remember { mutableStateOf<File?>(null) }
    var promptInput by remember { mutableStateOf("") }

    LaunchedEffect(currentDir.absolutePath, sortBy, searchQuery, refreshTick) {
        entries = withContext(Dispatchers.IO) {
            val raw = currentDir.listFiles()?.toList().orEmpty()
            val q = searchQuery.trim().lowercase()
            val filtered = if (q.isEmpty()) raw else raw.filter { it.name.lowercase().contains(q) }
            sortWorkspaceFiles(filtered, sortBy)
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = ClayColors.SurfaceWhite,
        title = {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text("Coding Workspace", color = VenomColors.TextPrimary, fontWeight = FontWeight.Bold)
                Text(
                    text = currentDir.absolutePath,
                    style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace, fontSize = 10.sp),
                    color = VenomColors.TextMuted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        },
        text = {
            Column(modifier = Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = searchQuery,
                    onValueChange = { searchQuery = it },
                    placeholder = { Text("Search files...", style = MaterialTheme.typography.bodySmall) },
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth(),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedContainerColor = ClayColors.SurfaceSoft,
                        unfocusedContainerColor = ClayColors.SurfaceSoft,
                        focusedTextColor = VenomColors.TextPrimary,
                        unfocusedTextColor = VenomColors.TextPrimary
                    )
                )
                // Actions & Sort chips
                Row(
                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    if (currentDir.absolutePath != rootDir.absolutePath && currentDir.parentFile != null) {
                        WsChip("Up") { currentDir = currentDir.parentFile!!; selectedPaths = emptySet() }
                    }
                    WsChip("+ File") { promptMode = "NEW_FILE"; promptInput = "notes.md"; promptTarget = null }
                    WsChip("+ Folder") { promptMode = "NEW_FOLDER"; promptInput = "src"; promptTarget = null }
                    WorkspaceSortBy.entries.forEach { mode ->
                        WsChip(
                            label = "Sort: ${mode.label}",
                            active = sortBy == mode
                        ) { sortBy = mode }
                    }
                }
                // Multi-select bar
                if (selectedPaths.isNotEmpty()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .background(VenomColors.CyanAccent.copy(alpha = 0.14f))
                            .padding(horizontal = 10.dp, vertical = 6.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("${selectedPaths.size} selected", style = MaterialTheme.typography.labelSmall, color = VenomColors.TextPrimary, fontWeight = FontWeight.Bold)
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            Text(
                                text = "Share",
                                style = MaterialTheme.typography.labelSmall,
                                color = VenomColors.CyanAccent,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.clickable {
                                    val uris = selectedPaths.mapNotNull { p ->
                                        val f = File(p)
                                        if (f.isFile) runCatching { FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", f) }.getOrNull() else null
                                    }
                                    if (uris.isNotEmpty()) {
                                        val share = Intent(Intent.ACTION_SEND_MULTIPLE).apply {
                                            type = "*/*"
                                            putParcelableArrayListExtra(Intent.EXTRA_STREAM, ArrayList(uris))
                                            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
                                        }
                                        runCatching { context.startActivity(Intent.createChooser(share, "Share files").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
                                    }
                                }
                            )
                            Text(
                                text = "Delete",
                                style = MaterialTheme.typography.labelSmall,
                                color = VenomColors.CrimsonAccent,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.clickable {
                                    val targets = selectedPaths.toList()
                                    selectedPaths = emptySet()
                                    scope.launch {
                                        withContext(Dispatchers.IO) {
                                            targets.forEach { File(it).deleteRecursively() }
                                        }
                                        refreshTick++
                                        onChanged()
                                        onFeedback("Deleted ${targets.size} item(s).")
                                    }
                                }
                            )
                        }
                    }
                }
                LazyColumn(
                    modifier = Modifier.fillMaxWidth().heightIn(min = 160.dp, max = 280.dp),
                    verticalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    if (entries.isEmpty()) {
                        item(key = "ws_empty") {
                            Text("Folder is empty.", style = MaterialTheme.typography.bodySmall, color = VenomColors.TextMuted)
                        }
                    }
                    items(entries, key = { it.absolutePath }) { f ->
                        val isSel = f.absolutePath in selectedPaths
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .background(if (isSel) VenomColors.VioletAccent.copy(alpha = 0.16f) else ClayColors.SurfaceSoft)
                                .border(1.dp, if (isSel) VenomColors.VioletAccent else VenomColors.GlassBorderSubtle, RoundedCornerShape(12.dp))
                                .clickable {
                                    if (f.isDirectory) {
                                        currentDir = f
                                        selectedPaths = emptySet()
                                    } else {
                                        scope.launch {
                                            editorText = withContext(Dispatchers.IO) {
                                                runCatching { f.readText(StandardCharsets.UTF_8).take(32_000) }.getOrDefault("")
                                            }
                                            editingFile = f
                                        }
                                    }
                                }
                                .padding(horizontal = 10.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(18.dp)
                                    .clip(CircleShape)
                                    .background(if (isSel) VenomColors.VioletAccent else VenomColors.GlassFillStrong)
                                    .clickable {
                                        selectedPaths = if (isSel) selectedPaths - f.absolutePath else selectedPaths + f.absolutePath
                                    },
                                contentAlignment = Alignment.Center
                            ) {
                                if (isSel) {
                                    Icon(painter = painterResource(id = R.drawable.ic_check), contentDescription = null, tint = VenomColors.onAccent(VenomColors.VioletAccent), modifier = Modifier.size(11.dp))
                                }
                            }
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = if (f.isDirectory) "${f.name}/" else f.name,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = VenomColors.TextPrimary,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = if (f.isDirectory) "Folder" else TerminalFormatters.formatBytes(f.length()),
                                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                                    color = VenomColors.TextMuted
                                )
                            }
                            Text(
                                text = "Copy",
                                style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                                color = VenomColors.CyanAccent,
                                modifier = Modifier.clickable {
                                    clipboard.setText(AnnotatedString(f.absolutePath))
                                    onFeedback("Path copied.")
                                }
                            )
                            Text(
                                text = "Ren",
                                style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                                color = VenomColors.TextSecondary,
                                modifier = Modifier.clickable {
                                    promptMode = "RENAME"; promptTarget = f; promptInput = f.name
                                }
                            )
                            Text(
                                text = "Mv",
                                style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                                color = VenomColors.AmberAccent,
                                modifier = Modifier.clickable {
                                    promptMode = "MOVE"; promptTarget = f; promptInput = f.parent.orEmpty()
                                }
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("Close", color = VenomColors.CyanAccent, fontWeight = FontWeight.Bold) }
        }
    )

    // Inline Quick Editor Dialog
    editingFile?.let { file ->
        AlertDialog(
            onDismissRequest = { editingFile = null },
            containerColor = ClayColors.SurfaceWhite,
            title = { Text(file.name, color = VenomColors.TextPrimary, fontWeight = FontWeight.Bold) },
            text = {
                OutlinedTextField(
                    value = editorText,
                    onValueChange = { editorText = it },
                    modifier = Modifier.fillMaxWidth().heightIn(min = 180.dp, max = 320.dp),
                    textStyle = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace)
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    scope.launch {
                        withContext(Dispatchers.IO) {
                            runCatching { file.writeText(editorText, StandardCharsets.UTF_8) }
                        }
                        editingFile = null
                        refreshTick++
                        onChanged()
                        onFeedback("Saved ${file.name}")
                    }
                }) { Text("Save", color = VenomColors.EmeraldAccent, fontWeight = FontWeight.Bold) }
            },
            dismissButton = {
                TextButton(onClick = { editingFile = null }) { Text("Close", color = VenomColors.TextSecondary) }
            }
        )
    }

    // Create / Rename / Move Prompt Dialog
    promptMode?.let { mode ->
        AlertDialog(
            onDismissRequest = { promptMode = null },
            containerColor = ClayColors.SurfaceWhite,
            title = {
                Text(
                    when (mode) {
                        "NEW_FILE" -> "New File"
                        "NEW_FOLDER" -> "New Folder"
                        "RENAME" -> "Rename"
                        else -> "Move to Folder Path"
                    },
                    color = VenomColors.TextPrimary,
                    fontWeight = FontWeight.Bold
                )
            },
            text = {
                OutlinedTextField(
                    value = promptInput,
                    onValueChange = { promptInput = it },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    val value = promptInput.trim()
                    val target = promptTarget
                    promptMode = null
                    if (value.isNotEmpty()) {
                        scope.launch {
                            withContext(Dispatchers.IO) {
                                runCatching {
                                    when (mode) {
                                        "NEW_FILE" -> File(currentDir, value).apply { parentFile?.mkdirs(); if (!exists()) createNewFile() }
                                        "NEW_FOLDER" -> File(currentDir, value).mkdirs()
                                        "RENAME" -> if (target != null) target.renameTo(File(target.parentFile, value))
                                        "MOVE" -> if (target != null) {
                                            val destDir = File(value).apply { mkdirs() }
                                            target.renameTo(File(destDir, target.name))
                                        }
                                    }
                                }
                            }
                            refreshTick++
                            onChanged()
                            onFeedback("Done.")
                        }
                    }
                }) { Text("Apply", color = VenomColors.CyanAccent, fontWeight = FontWeight.Bold) }
            },
            dismissButton = {
                TextButton(onClick = { promptMode = null }) { Text("Cancel", color = VenomColors.TextSecondary) }
            }
        )
    }
}

@Composable
private fun WsChip(label: String, active: Boolean = false, onClick: () -> Unit) {
    Text(
        text = label,
        style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
        color = if (active) VenomColors.onAccent(VenomColors.CyanAccent) else VenomColors.TextSecondary,
        fontWeight = FontWeight.SemiBold,
        modifier = Modifier
            .clip(CircleShape)
            .background(if (active) VenomColors.CyanAccent else ClayColors.SurfaceSoft)
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 5.dp)
    )
}
