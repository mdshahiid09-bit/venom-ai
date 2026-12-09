package com.venomai.free.buildstudio.ui

import android.annotation.SuppressLint
import android.webkit.WebChromeClient
import android.webkit.WebView
import android.webkit.WebViewClient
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import com.venomai.free.buildstudio.chat.WorkspaceCommandRun
import com.venomai.free.buildstudio.chat.WorkspaceFileChange
import com.venomai.free.ui.theme.BuildStudioPalette
import com.venomai.free.ui.theme.VenomColors

enum class StudioWorkspaceTab(val label: String) {
    CHAT("Chat"),
    CODE("Code"),
    PREVIEW("Preview"),
    TERMINAL("Terminal")
}

@Composable
fun StudioWorkspaceTabBar(
    activeTab: StudioWorkspaceTab,
    fileCount: Int,
    hasPreviewableHtml: Boolean,
    terminalCount: Int,
    palette: BuildStudioPalette,
    onSelectTab: (StudioWorkspaceTab) -> Unit
) {
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 4.dp),
        shape = RoundedCornerShape(14.dp),
        color = palette.surfaceElevated,
        border = BorderStroke(1.dp, palette.border.copy(alpha = 0.7f))
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(4.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            StudioWorkspaceTab.entries.forEach { tab ->
                val selected = tab == activeTab
                val badge = when (tab) {
                    StudioWorkspaceTab.CODE -> if (fileCount > 0) " ($fileCount)" else ""
                    StudioWorkspaceTab.PREVIEW -> if (hasPreviewableHtml) " ●" else ""
                    StudioWorkspaceTab.TERMINAL -> if (terminalCount > 0) " ($terminalCount)" else ""
                    else -> ""
                }
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(10.dp))
                        .background(if (selected) palette.primary else Color.Transparent)
                        .clickable { onSelectTab(tab) }
                        .padding(vertical = 8.dp, horizontal = 4.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "${tab.label}$badge",
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                        color = if (selected) VenomColors.onAccent(palette.primary) else palette.textSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}

private sealed class MarkdownSegment {
    data class Prose(val text: String) : MarkdownSegment()
    data class CodeBlock(val language: String, val code: String) : MarkdownSegment()
}

private fun parseStudioMarkdown(raw: String): List<MarkdownSegment> {
    val result = mutableListOf<MarkdownSegment>()
    val regex = Regex("```([a-zA-Z0-9_+\\-.]*)\\n([\\s\\S]*?)```")
    var cursor = 0
    for (m in regex.findAll(raw)) {
        if (m.range.first > cursor) {
            val prose = raw.substring(cursor, m.range.first).trim()
            if (prose.isNotEmpty()) result.add(MarkdownSegment.Prose(prose))
        }
        result.add(
            MarkdownSegment.CodeBlock(
                language = m.groupValues[1].ifBlank { "code" },
                code = m.groupValues[2].trimEnd()
            )
        )
        cursor = m.range.last + 1
    }
    if (cursor < raw.length) {
        val tail = raw.substring(cursor).trim()
        if (tail.isNotEmpty()) result.add(MarkdownSegment.Prose(tail))
    }
    if (result.isEmpty() && raw.isNotBlank()) {
        result.add(MarkdownSegment.Prose(raw.trim()))
    }
    return result
}

@Composable
fun RichStudioMessageBody(
    text: String,
    palette: BuildStudioPalette,
    textColor: Color = palette.textPrimary
) {
    val clipboard = LocalClipboardManager.current
    val segments = remember(text) { parseStudioMarkdown(text) }

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        segments.forEach { seg ->
            when (seg) {
                is MarkdownSegment.Prose -> {
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        seg.text.lines().forEach { line ->
                            val trimmed = line.trim()
                            when {
                                trimmed.startsWith("### ") -> Text(
                                    text = trimmed.removePrefix("### "),
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = palette.primary
                                )
                                trimmed.startsWith("## ") -> Text(
                                    text = trimmed.removePrefix("## "),
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = textColor
                                )
                                trimmed.startsWith("# ") -> Text(
                                    text = trimmed.removePrefix("# "),
                                    style = MaterialTheme.typography.titleLarge,
                                    fontWeight = FontWeight.Bold,
                                    color = textColor
                                )
                                trimmed.startsWith("- ") || trimmed.startsWith("* ") -> {
                                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                        Text("•", color = palette.secondary, fontWeight = FontWeight.Bold)
                                        Text(
                                            text = formatInlineBoldAndCode(trimmed.drop(2), palette),
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = textColor
                                        )
                                    }
                                }
                                trimmed.isNotEmpty() -> Text(
                                    text = formatInlineBoldAndCode(trimmed, palette),
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = textColor
                                )
                            }
                        }
                    }
                }
                is MarkdownSegment.CodeBlock -> {
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(12.dp),
                        color = Color(0xFF0D1117),
                        border = BorderStroke(1.dp, palette.border.copy(alpha = 0.6f))
                    ) {
                        Column {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .background(Color(0xFF161B22))
                                    .padding(horizontal = 12.dp, vertical = 6.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = seg.language.uppercase(),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = Color(0xFF79C0FF),
                                    fontWeight = FontWeight.Bold
                                )
                                Text(
                                    text = "Copy",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = Color(0xFFD2A8FF),
                                    fontWeight = FontWeight.SemiBold,
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(6.dp))
                                        .clickable { clipboard.setText(AnnotatedString(seg.code)) }
                                        .padding(horizontal = 6.dp, vertical = 2.dp)
                                )
                            }
                            Text(
                                text = seg.code,
                                style = TextStyle(
                                    fontFamily = FontFamily.Monospace,
                                    fontSize = 12.sp,
                                    lineHeight = 18.sp,
                                    color = Color(0xFFE6EDF3)
                                ),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .horizontalScroll(rememberScrollState())
                                    .padding(12.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}

private fun formatInlineBoldAndCode(line: String, palette: BuildStudioPalette): AnnotatedString {
    return buildAnnotatedString {
        var i = 0
        while (i < line.length) {
            if (line.startsWith("**", i)) {
                val end = line.indexOf("**", i + 2)
                if (end > i + 2) {
                    withStyle(SpanStyle(fontWeight = FontWeight.Bold)) {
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
                            color = palette.secondary,
                            fontWeight = FontWeight.Medium
                        )
                    ) {
                        append(line.substring(i + 1, end))
                    }
                    i = end + 1
                    continue
                }
            }
            append(line[i])
            i++
        }
    }
}

@Composable
fun InlineWorkspaceResultCard(
    projectName: String?,
    fileChanges: List<WorkspaceFileChange>,
    hasHtml: Boolean,
    palette: BuildStudioPalette,
    onRunPreview: () -> Unit,
    onOpenCode: (String?) -> Unit
) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
        color = palette.surfaceElevated,
        border = BorderStroke(1.dp, palette.primary.copy(alpha = 0.45f))
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = if (hasHtml) "🌐 Website Ready${if (!projectName.isNullOrBlank()) " • $projectName" else ""}"
                    else "📁 Workspace Updated (${fileChanges.size} file${if (fileChanges.size == 1) "" else "s"})",
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.Bold,
                    color = palette.textPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
            }
            if (fileChanges.isNotEmpty()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    fileChanges.take(8).forEach { ch ->
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = palette.surface,
                            border = BorderStroke(1.dp, palette.border),
                            modifier = Modifier.clickable { onOpenCode(ch.path) }
                        ) {
                            Text(
                                text = "${ch.action.name.take(3)} ${ch.path}",
                                style = MaterialTheme.typography.labelSmall,
                                fontFamily = FontFamily.Monospace,
                                color = palette.secondary,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                            )
                        }
                    }
                }
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (hasHtml) {
                    Button(
                        onClick = onRunPreview,
                        modifier = Modifier.weight(1f),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = palette.success,
                            contentColor = VenomColors.onAccent(palette.success)
                        ),
                        shape = RoundedCornerShape(10.dp)
                    ) {
                        Text("▶ Run Live Preview", fontWeight = FontWeight.Bold, style = MaterialTheme.typography.labelMedium)
                    }
                }
                OutlinedButton(
                    onClick = { onOpenCode(fileChanges.firstOrNull()?.path) },
                    modifier = Modifier.weight(1f),
                    border = BorderStroke(1.dp, palette.primary.copy(alpha = 0.6f)),
                    shape = RoundedCornerShape(10.dp)
                ) {
                    Text("</> Open in Code", color = palette.primary, style = MaterialTheme.typography.labelMedium)
                }
            }
        }
    }
}

@Composable
fun StudioCodeWorkspaceTab(
    projectId: String?,
    projectName: String,
    files: Map<String, String>,
    initialSelectedPath: String?,
    palette: BuildStudioPalette,
    onPickWorkspace: () -> Unit,
    onSaveFile: (String, String, String) -> Unit,
    onRenameFile: (String, String, String) -> Unit,
    onDeleteFile: (String, String) -> Unit,
    onExportZip: () -> Unit,
    onRunPreview: () -> Unit
) {
    val sortedPaths = remember(files) { files.keys.sorted() }
    var selectedPath by remember(projectId, sortedPaths) {
        mutableStateOf(
            when {
                initialSelectedPath != null && files.containsKey(initialSelectedPath) -> initialSelectedPath
                files.containsKey("index.html") -> "index.html"
                else -> sortedPaths.firstOrNull()
            }
        )
    }
    LaunchedEffect(initialSelectedPath) {
        if (initialSelectedPath != null && files.containsKey(initialSelectedPath)) {
            selectedPath = initialSelectedPath
        }
    }
    var editorText by remember(selectedPath, files[selectedPath]) {
        mutableStateOf(selectedPath?.let { files[it] }.orEmpty())
    }
    val hasUnsaved = selectedPath != null && editorText != (files[selectedPath] ?: "")

    var showNewFileDialog by remember { mutableStateOf(false) }
    var newFileName by remember { mutableStateOf("script.js") }
    var showRenameDialog by remember { mutableStateOf(false) }
    var renameDraft by remember { mutableStateOf("") }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 12.dp, vertical = 6.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        // Workspace toolbar
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Surface(
                shape = RoundedCornerShape(10.dp),
                color = palette.surfaceElevated,
                border = BorderStroke(1.dp, palette.border),
                modifier = Modifier.clickable { onPickWorkspace() }
            ) {
                Text(
                    text = "📁 $projectName ▾",
                    style = MaterialTheme.typography.labelMedium,
                    color = palette.textPrimary,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp)
                )
            }
            if (projectId != null) {
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = palette.primary.copy(alpha = 0.16f),
                    border = BorderStroke(1.dp, palette.primary.copy(alpha = 0.45f)),
                    modifier = Modifier.clickable {
                        newFileName = ""
                        showNewFileDialog = true
                    }
                ) {
                    Text(
                        text = "+ File",
                        style = MaterialTheme.typography.labelMedium,
                        color = palette.primary,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp)
                    )
                }
                if (selectedPath != null) {
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = palette.surfaceElevated,
                        border = BorderStroke(1.dp, palette.border),
                        modifier = Modifier.clickable {
                            renameDraft = selectedPath.orEmpty()
                            showRenameDialog = true
                        }
                    ) {
                        Text(
                            text = "Rename",
                            style = MaterialTheme.typography.labelMedium,
                            color = palette.textPrimary,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp)
                        )
                    }
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = palette.danger.copy(alpha = 0.14f),
                        border = BorderStroke(1.dp, palette.danger.copy(alpha = 0.4f)),
                        modifier = Modifier.clickable {
                            val del = selectedPath ?: return@clickable
                            onDeleteFile(projectId, del)
                        }
                    ) {
                        Text(
                            text = "Delete",
                            style = MaterialTheme.typography.labelMedium,
                            color = palette.danger,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp)
                        )
                    }
                }
                if (files.keys.any { it.endsWith(".html", ignoreCase = true) }) {
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = palette.success,
                        modifier = Modifier.clickable { onRunPreview() }
                    ) {
                        Text(
                            text = "▶ Run",
                            style = MaterialTheme.typography.labelMedium,
                            color = VenomColors.onAccent(palette.success),
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp)
                        )
                    }
                }
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = palette.surfaceElevated,
                    border = BorderStroke(1.dp, palette.border),
                    modifier = Modifier.clickable { onExportZip() }
                ) {
                    Text(
                        text = "Export ZIP",
                        style = MaterialTheme.typography.labelMedium,
                        color = palette.secondary,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp)
                    )
                }
            }
        }

        if (projectId == null || sortedPaths.isEmpty()) {
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
                shape = RoundedCornerShape(16.dp),
                color = palette.surfaceElevated,
                border = BorderStroke(1.dp, palette.border)
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(24.dp),
                    verticalArrangement = Arrangement.Center,
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text(
                        text = "No Active Project Selected",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = palette.textPrimary
                    )
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = "Ask Build Studio AI in the Chat tab to create a website or Android project, or pick an existing project.",
                        style = MaterialTheme.typography.bodySmall,
                        color = palette.textSecondary
                    )
                    Spacer(Modifier.height(14.dp))
                    Button(
                        onClick = onPickWorkspace,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = palette.primary,
                            contentColor = VenomColors.onAccent(palette.primary)
                        )
                    ) {
                        Text("Select / Import Project")
                    }
                }
            }
        } else {
            // File tabs strip
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                sortedPaths.forEach { path ->
                    val isSel = path == selectedPath
                    val dotColor = when {
                        path.endsWith(".html", true) -> Color(0xFFF97316)
                        path.endsWith(".css", true) -> Color(0xFF38BDF8)
                        path.endsWith(".js", true) || path.endsWith(".ts", true) -> Color(0xFFFACC15)
                        path.endsWith(".kt", true) -> Color(0xFFA78BFA)
                        else -> Color(0xFF34D399)
                    }
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = if (isSel) palette.primary.copy(alpha = 0.2f) else palette.surface,
                        border = BorderStroke(1.dp, if (isSel) palette.primary else palette.border),
                        modifier = Modifier.clickable { selectedPath = path }
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(7.dp)
                                    .clip(CircleShape)
                                    .background(dotColor)
                            )
                            Text(
                                text = path,
                                style = MaterialTheme.typography.labelSmall,
                                fontFamily = FontFamily.Monospace,
                                color = if (isSel) palette.primary else palette.textPrimary,
                                fontWeight = if (isSel) FontWeight.Bold else FontWeight.Normal
                            )
                        }
                    }
                }
            }

            // Editor Card
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
                shape = RoundedCornerShape(14.dp),
                color = Color(0xFF0D1117),
                border = BorderStroke(1.dp, palette.border)
            ) {
                Column(modifier = Modifier.fillMaxSize()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(Color(0xFF161B22))
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "${selectedPath.orEmpty()} • ${editorText.lines().size} lines${if (hasUnsaved) " • Unsaved" else ""}",
                            style = MaterialTheme.typography.labelSmall,
                            fontFamily = FontFamily.Monospace,
                            color = if (hasUnsaved) Color(0xFFFBBF24) else Color(0xFF8B949E),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                        Button(
                            onClick = {
                                val p = selectedPath ?: return@Button
                                onSaveFile(projectId, p, editorText)
                            },
                            enabled = hasUnsaved,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = palette.success,
                                contentColor = VenomColors.onAccent(palette.success)
                            ),
                            shape = RoundedCornerShape(8.dp)
                        ) {
                            Text("Save", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold)
                        }
                    }
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .verticalScroll(rememberScrollState())
                            .horizontalScroll(rememberScrollState())
                            .padding(12.dp)
                    ) {
                        BasicTextField(
                            value = editorText,
                            onValueChange = { editorText = it },
                            textStyle = TextStyle(
                                fontFamily = FontFamily.Monospace,
                                fontSize = 12.5.sp,
                                lineHeight = 19.sp,
                                color = Color(0xFFE6EDF3)
                            ),
                            cursorBrush = SolidColor(palette.secondary),
                            modifier = Modifier.fillMaxSize()
                        )
                    }
                }
            }
        }
    }

    if (showNewFileDialog && projectId != null) {
        AlertDialog(
            onDismissRequest = { showNewFileDialog = false },
            title = { Text("New File") },
            text = {
                OutlinedTextField(
                    value = newFileName,
                    onValueChange = { newFileName = it },
                    label = { Text("File path (e.g. app.js or css/style.css)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        val clean = newFileName.trim().trimStart('/')
                        if (clean.isNotEmpty()) {
                            onSaveFile(projectId, clean, "")
                            selectedPath = clean
                        }
                        showNewFileDialog = false
                    }
                ) { Text("Create") }
            },
            dismissButton = {
                TextButton(onClick = { showNewFileDialog = false }) { Text("Cancel") }
            }
        )
    }

    if (showRenameDialog && projectId != null && selectedPath != null) {
        AlertDialog(
            onDismissRequest = { showRenameDialog = false },
            title = { Text("Rename File") },
            text = {
                OutlinedTextField(
                    value = renameDraft,
                    onValueChange = { renameDraft = it },
                    label = { Text("New file path") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        val oldP = selectedPath ?: return@Button
                        val newP = renameDraft.trim().trimStart('/')
                        if (newP.isNotEmpty() && newP != oldP) {
                            onRenameFile(projectId, oldP, newP)
                            selectedPath = newP
                        }
                        showRenameDialog = false
                    }
                ) { Text("Rename") }
            },
            dismissButton = {
                TextButton(onClick = { showRenameDialog = false }) { Text("Cancel") }
            }
        )
    }
}

private fun buildInlinedPreviewHtml(files: Map<String, String>): String? {
    val htmlEntry = files.entries.firstOrNull { it.key.equals("index.html", ignoreCase = true) }
        ?: files.entries.firstOrNull { it.key.endsWith(".html", ignoreCase = true) }
        ?: return null
    var html = htmlEntry.value

    // Inline local CSS files referenced by <link href="...">
    val cssFiles = files.filterKeys { it.endsWith(".css", ignoreCase = true) }
    cssFiles.forEach { (path, css) ->
        val fileName = path.substringAfterLast('/')
        val linkRegex = Regex("""<link[^>]*href=["'](?:\./)?(?:${Regex.escape(path)}|${Regex.escape(fileName)})["'][^>]*>""", RegexOption.IGNORE_CASE)
        if (linkRegex.containsMatchIn(html)) {
            html = linkRegex.replace(html) { "<style>\n$css\n</style>" }
        }
    }

    // Inline local JS files referenced by <script src="...">
    val jsFiles = files.filterKeys { it.endsWith(".js", ignoreCase = true) }
    jsFiles.forEach { (path, js) ->
        val fileName = path.substringAfterLast('/')
        val scriptRegex = Regex("""<script[^>]*src=["'](?:\./)?(?:${Regex.escape(path)}|${Regex.escape(fileName)})["'][^>]*>\s*</script>""", RegexOption.IGNORE_CASE)
        if (scriptRegex.containsMatchIn(html)) {
            html = scriptRegex.replace(html) { "<script>\n$js\n</script>" }
        }
    }
    return html
}

@SuppressLint("SetJavaScriptEnabled")
@Composable
fun StudioLivePreviewTab(
    projectName: String,
    files: Map<String, String>,
    palette: BuildStudioPalette,
    onOpenInChrome: () -> Unit,
    onEditCode: () -> Unit,
    onAskAiToBuildSite: () -> Unit
) {
    val previewHtml = remember(files) { buildInlinedPreviewHtml(files) }
    var reloadNonce by remember { mutableIntStateOf(0) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 12.dp, vertical = 6.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "Live Preview • $projectName",
                style = MaterialTheme.typography.labelLarge,
                color = palette.textPrimary,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = palette.surfaceElevated,
                    border = BorderStroke(1.dp, palette.border),
                    modifier = Modifier.clickable { reloadNonce++ }
                ) {
                    Text("↻ Reload", style = MaterialTheme.typography.labelSmall, color = palette.textPrimary, modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp))
                }
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = palette.surfaceElevated,
                    border = BorderStroke(1.dp, palette.border),
                    modifier = Modifier.clickable { onEditCode() }
                ) {
                    Text("</> Code", style = MaterialTheme.typography.labelSmall, color = palette.primary, modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp))
                }
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = palette.primary,
                    modifier = Modifier.clickable { onOpenInChrome() }
                ) {
                    Text("🌐 Chrome", style = MaterialTheme.typography.labelSmall, color = VenomColors.onAccent(palette.primary), fontWeight = FontWeight.Bold, modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp))
                }
            }
        }

        if (previewHtml == null) {
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
                shape = RoundedCornerShape(16.dp),
                color = palette.surfaceElevated,
                border = BorderStroke(1.dp, palette.border)
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(24.dp),
                    verticalArrangement = Arrangement.Center,
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text(
                        text = "No Website Built Yet",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = palette.textPrimary
                    )
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = "Ask Build Studio AI to build any landing page, dashboard, portfolio, or web app and run it live right here.",
                        style = MaterialTheme.typography.bodySmall,
                        color = palette.textSecondary
                    )
                    Spacer(Modifier.height(14.dp))
                    Button(
                        onClick = onAskAiToBuildSite,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = palette.primary,
                            contentColor = VenomColors.onAccent(palette.primary)
                        )
                    ) {
                        Text("Build a Website in Chat")
                    }
                }
            }
        } else {
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
                shape = RoundedCornerShape(14.dp),
                border = BorderStroke(1.dp, palette.border)
            ) {
                AndroidView(
                    modifier = Modifier.fillMaxSize(),
                    factory = { ctx ->
                        WebView(ctx).apply {
                            settings.javaScriptEnabled = true
                            settings.domStorageEnabled = true
                            settings.loadWithOverviewMode = true
                            settings.useWideViewPort = true
                            webViewClient = WebViewClient()
                            webChromeClient = WebChromeClient()
                        }
                    },
                    update = { webView ->
                        val tagKey = "${previewHtml.hashCode()}_$reloadNonce"
                        if (webView.tag != tagKey) {
                            webView.tag = tagKey
                            webView.loadDataWithBaseURL("https://venom.local/", previewHtml, "text/html", "UTF-8", null)
                        }
                    }
                )
            }
        }
    }
}

@Composable
fun StudioTerminalTab(
    projectName: String,
    history: List<WorkspaceCommandRun>,
    palette: BuildStudioPalette,
    onExecuteCommand: (String) -> Unit,
    onClearTerminal: () -> Unit
) {
    var cmdInput by remember { mutableStateOf("") }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 12.dp, vertical = 6.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        // Quick command chips
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            listOf("ls -la", "tree", "pwd", "help").forEach { quick ->
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = Color(0xFF161B22),
                    border = BorderStroke(1.dp, palette.border),
                    modifier = Modifier.clickable { onExecuteCommand(quick) }
                ) {
                    Text(
                        text = "$ $quick",
                        style = MaterialTheme.typography.labelSmall,
                        fontFamily = FontFamily.Monospace,
                        color = Color(0xFF79C0FF),
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                    )
                }
            }
            Surface(
                shape = RoundedCornerShape(8.dp),
                color = palette.danger.copy(alpha = 0.14f),
                border = BorderStroke(1.dp, palette.danger.copy(alpha = 0.4f)),
                modifier = Modifier.clickable { onClearTerminal() }
            ) {
                Text(
                    text = "Clear",
                    style = MaterialTheme.typography.labelSmall,
                    fontFamily = FontFamily.Monospace,
                    color = palette.danger,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                )
            }
        }

        // Terminal console output
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f),
            shape = RoundedCornerShape(14.dp),
            color = Color(0xFF0A0E14),
            border = BorderStroke(1.dp, palette.border)
        ) {
            if (history.isEmpty()) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = "venom@workspace:${projectName.lowercase().replace(' ', '-')} $",
                        fontFamily = FontFamily.Monospace,
                        fontSize = 12.5.sp,
                        color = Color(0xFF34D399),
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = "Built-in Build Studio Terminal ready.\nSupports: ls, tree, pwd, cat <file>, mv <old> <new>, touch <file>, mkdir <dir>, rm <file>, and Android sh commands.\nFile edits & renames auto-sync with the Code tab.",
                        fontFamily = FontFamily.Monospace,
                        fontSize = 12.sp,
                        color = Color(0xFF8B949E)
                    )
                }
            } else {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    items(history.reversed()) { run ->
                        Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "$ ${run.command}",
                                    fontFamily = FontFamily.Monospace,
                                    fontSize = 12.5.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = Color(0xFF34D399),
                                    modifier = Modifier.weight(1f)
                                )
                                Text(
                                    text = "exit ${run.exitCode} • ${run.durationMs}ms",
                                    fontFamily = FontFamily.Monospace,
                                    fontSize = 10.5.sp,
                                    color = if (run.exitCode == 0) Color(0xFF34D399) else Color(0xFFFB7185)
                                )
                            }
                            if (run.stdout.isNotBlank()) {
                                Text(
                                    text = run.stdout,
                                    fontFamily = FontFamily.Monospace,
                                    fontSize = 12.sp,
                                    color = Color(0xFFE6EDF3)
                                )
                            }
                            if (run.stderr.isNotBlank()) {
                                Text(
                                    text = run.stderr,
                                    fontFamily = FontFamily.Monospace,
                                    fontSize = 12.sp,
                                    color = Color(0xFFFB7185)
                                )
                            }
                            HorizontalDivider(color = Color(0xFF1F2937), modifier = Modifier.padding(top = 4.dp))
                        }
                    }
                }
            }
        }

        // Command input bar
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(14.dp),
            color = Color(0xFF0D1117),
            border = BorderStroke(1.dp, palette.primary.copy(alpha = 0.5f))
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = "$",
                    fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.Bold,
                    color = Color(0xFF34D399)
                )
                Box(modifier = Modifier.weight(1f)) {
                    if (cmdInput.isEmpty()) {
                        Text(
                            text = "Enter command (e.g. ls -la, mv old.js app.js)...",
                            fontFamily = FontFamily.Monospace,
                            fontSize = 12.5.sp,
                            color = Color(0xFF6E7681)
                        )
                    }
                    BasicTextField(
                        value = cmdInput,
                        onValueChange = { cmdInput = it },
                        singleLine = true,
                        textStyle = TextStyle(
                            fontFamily = FontFamily.Monospace,
                            fontSize = 13.sp,
                            color = Color(0xFFE6EDF3)
                        ),
                        cursorBrush = SolidColor(Color(0xFF34D399)),
                        modifier = Modifier.fillMaxWidth()
                    )
                }
                Button(
                    onClick = {
                        val c = cmdInput.trim()
                        if (c.equals("clear", ignoreCase = true)) {
                            onClearTerminal()
                            cmdInput = ""
                        } else if (c.isNotEmpty()) {
                            onExecuteCommand(c)
                            cmdInput = ""
                        }
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = palette.primary,
                        contentColor = VenomColors.onAccent(palette.primary)
                    ),
                    shape = RoundedCornerShape(10.dp)
                ) {
                    Text("Run", fontWeight = FontWeight.Bold, style = MaterialTheme.typography.labelMedium)
                }
            }
        }
    }
}
