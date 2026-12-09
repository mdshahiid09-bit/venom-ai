package com.venomai.free.buildstudio.ui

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
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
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
import com.venomai.free.ui.theme.BuildStudioPalette
import com.venomai.free.ui.theme.VenomColors
import kotlinx.coroutines.delay

/**
 * Lightweight, real syntax highlighter for Kotlin, JS/JSX/TS, HTML, CSS, and JSON.
 */
fun highlightSourceCode(code: String, filePath: String): AnnotatedString {
    val ext = filePath.substringAfterLast('.', "").lowercase()
    val keywords = when (ext) {
        "kt", "java" -> setOf("package", "import", "class", "data", "object", "fun", "val", "var", "if", "else", "when", "for", "while", "return", "private", "public", "internal", "override", "suspend", "true", "false", "null", "try", "catch")
        "js", "jsx", "ts", "tsx", "mjs" -> setOf("import", "export", "default", "from", "const", "let", "var", "function", "return", "if", "else", "for", "while", "async", "await", "try", "catch", "new", "class", "true", "false", "null", "undefined")
        "css" -> setOf("display", "flex", "grid", "color", "background", "padding", "margin", "border", "font-family", "font-size", "position", "width", "height")
        else -> emptySet()
    }

    val kwColor = Color(0xFFFF7B72)
    val strColor = Color(0xFFA5D6FF)
    val commentColor = Color(0xFF8B949E)
    val tagColor = Color(0xFF7EE787)
    val numColor = Color(0xFF79C0FF)
    val defaultColor = Color(0xFFE6EDF3)

    return buildAnnotatedString {
        val lines = code.lines()
        lines.forEachIndexed { lineIdx, line ->
            val trimmed = line.trimStart()
            when {
                trimmed.startsWith("//") || trimmed.startsWith("#") || trimmed.startsWith("/*") || trimmed.startsWith("*") -> {
                    withStyle(SpanStyle(color = commentColor)) { append(line) }
                }
                ext == "html" || ext == "xml" -> {
                    var i = 0
                    while (i < line.length) {
                        if (line[i] == '<') {
                            val end = line.indexOf('>', i)
                            if (end > i) {
                                withStyle(SpanStyle(color = tagColor)) { append(line.substring(i, end + 1)) }
                                i = end + 1
                                continue
                            }
                        }
                        withStyle(SpanStyle(color = defaultColor)) { append(line[i]) }
                        i++
                    }
                }
                else -> {
                    val tokenRegex = Regex("""("[^"]*"|'[^']*'|\b[A-Za-z_][A-Za-z0-9_-]*\b|\b\d+(?:\.\d+)?\b)""")
                    var cursor = 0
                    for (m in tokenRegex.findAll(line)) {
                        if (m.range.first > cursor) {
                            withStyle(SpanStyle(color = defaultColor)) { append(line.substring(cursor, m.range.first)) }
                        }
                        val tok = m.value
                        val color = when {
                            tok.startsWith("\"") || tok.startsWith("'") -> strColor
                            tok in keywords -> kwColor
                            tok[0].isDigit() -> numColor
                            else -> defaultColor
                        }
                        withStyle(SpanStyle(color = color)) { append(tok) }
                        cursor = m.range.last + 1
                    }
                    if (cursor < line.length) {
                        withStyle(SpanStyle(color = defaultColor)) { append(line.substring(cursor)) }
                    }
                }
            }
            if (lineIdx < lines.lastIndex) append("\n")
        }
    }
}

private data class TreeRow(
    val path: String,
    val name: String,
    val depth: Int,
    val isFolder: Boolean
)

/**
 * D. Dedicated File Explorer Screen with real directory tree, folder creation, rename/move, delete, and search.
 */
@Composable
fun StudioFileExplorerScreen(
    projectId: String?,
    projectName: String,
    files: Map<String, String>,
    modifiedPaths: Set<String>,
    palette: BuildStudioPalette,
    onPickWorkspace: () -> Unit,
    onOpenFile: (String) -> Unit,
    onCreateFile: (String, String, String) -> Unit,
    onRenameFile: (String, String, String) -> Unit,
    onDeleteFile: (String, String) -> Unit
) {
    var search by remember { mutableStateOf("") }
    val collapsedFolders = remember { mutableStateMapOf<String, Boolean>() }
    var showNewFileDialog by remember { mutableStateOf(false) }
    var showNewFolderDialog by remember { mutableStateOf(false) }
    var newEntryPath by remember { mutableStateOf("") }
    var renamingPath by remember { mutableStateOf<String?>(null) }
    var renameDraft by remember { mutableStateOf("") }

    val treeRows = remember(files, search, collapsedFolders.toMap()) {
        val q = search.trim()
        val sortedFiles = files.keys.sorted().filter { q.isEmpty() || it.contains(q, ignoreCase = true) }
        val rows = mutableListOf<TreeRow>()
        val emittedFolders = mutableSetOf<String>()

        sortedFiles.forEach { fullPath ->
            val segments = fullPath.split('/').filter { it.isNotBlank() }
            var hiddenByCollapsed = false
            var prefix = ""
            for (i in 0 until segments.lastIndex) {
                prefix = if (prefix.isEmpty()) segments[i] else "$prefix/${segments[i]}"
                if (!hiddenByCollapsed && emittedFolders.add(prefix)) {
                    rows.add(TreeRow(path = prefix, name = segments[i], depth = i, isFolder = true))
                }
                if (collapsedFolders[prefix] == true) {
                    hiddenByCollapsed = true
                }
            }
            if (!hiddenByCollapsed) {
                rows.add(
                    TreeRow(
                        path = fullPath,
                        name = segments.lastOrNull() ?: fullPath,
                        depth = (segments.size - 1).coerceAtLeast(0),
                        isFolder = false
                    )
                )
            }
        }
        rows
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 14.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        // Explorer Toolbar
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
                    fontWeight = FontWeight.SemiBold,
                    color = palette.textPrimary,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp)
                )
            }
            if (projectId != null) {
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = palette.primary.copy(alpha = 0.16f),
                    border = BorderStroke(1.dp, palette.primary.copy(alpha = 0.45f)),
                    modifier = Modifier.clickable {
                        newEntryPath = ""
                        showNewFileDialog = true
                    }
                ) {
                    Text("+ File", style = MaterialTheme.typography.labelMedium, color = palette.primary, fontWeight = FontWeight.Bold, modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp))
                }
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = palette.surfaceElevated,
                    border = BorderStroke(1.dp, palette.border),
                    modifier = Modifier.clickable {
                        newEntryPath = "src/components"
                        showNewFolderDialog = true
                    }
                ) {
                    Text("+ Folder", style = MaterialTheme.typography.labelMedium, color = palette.secondary, modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp))
                }
            }
        }

        OutlinedTextField(
            value = search,
            onValueChange = { search = it },
            placeholder = { Text("Search workspace files...") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(12.dp)
        )

        if (projectId == null || files.isEmpty()) {
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
                shape = RoundedCornerShape(14.dp),
                color = palette.surfaceElevated,
                border = BorderStroke(1.dp, palette.border)
            ) {
                Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(24.dp)) {
                    Text(
                        text = "No files in active workspace. Select or create a project to browse its directory tree.",
                        style = MaterialTheme.typography.bodySmall,
                        color = palette.textSecondary
                    )
                }
            }
        } else {
            LazyColumn(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                items(treeRows, key = { (if (it.isFolder) "D:" else "F:") + it.path }) { row ->
                    val isMod = !row.isFolder && row.path in modifiedPaths
                    val collapsed = collapsedFolders[row.path] == true
                    Surface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable {
                                if (row.isFolder) {
                                    collapsedFolders[row.path] = !collapsed
                                } else {
                                    onOpenFile(row.path)
                                }
                            },
                        shape = RoundedCornerShape(10.dp),
                        color = palette.surface,
                        border = BorderStroke(1.dp, palette.border.copy(alpha = 0.4f))
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(start = (12 + row.depth * 16).dp, end = 10.dp, top = 9.dp, bottom = 9.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(
                                modifier = Modifier.weight(1f),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Text(
                                    text = if (row.isFolder) (if (collapsed) "▸ 📁" else "▾ 📂") else "📄",
                                    fontSize = 13.sp
                                )
                                Text(
                                    text = row.name,
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontFamily = FontFamily.Monospace,
                                    fontWeight = if (row.isFolder) FontWeight.SemiBold else FontWeight.Normal,
                                    color = if (row.isFolder) palette.secondary else palette.textPrimary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                if (isMod) {
                                    Text("M", style = MaterialTheme.typography.labelSmall, color = palette.warning, fontWeight = FontWeight.Bold)
                                }
                            }
                            if (!row.isFolder) {
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Text(
                                        text = "Rename",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = palette.primary,
                                        modifier = Modifier.clickable {
                                            renamingPath = row.path
                                            renameDraft = row.path
                                        }
                                    )
                                    Text(
                                        text = "Del",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = palette.danger,
                                        modifier = Modifier.clickable { onDeleteFile(projectId, row.path) }
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showNewFileDialog && projectId != null) {
        AlertDialog(
            onDismissRequest = { showNewFileDialog = false },
            title = { Text("Create File") },
            text = {
                OutlinedTextField(
                    value = newEntryPath,
                    onValueChange = { newEntryPath = it },
                    label = { Text("Path (e.g. src/components/Navbar.jsx)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                Button(onClick = {
                    val clean = newEntryPath.trim().trimStart('/')
                    if (clean.isNotEmpty()) {
                        onCreateFile(projectId, clean, "")
                        onOpenFile(clean)
                    }
                    showNewFileDialog = false
                }) { Text("Create") }
            },
            dismissButton = { TextButton(onClick = { showNewFileDialog = false }) { Text("Cancel") } }
        )
    }

    if (showNewFolderDialog && projectId != null) {
        AlertDialog(
            onDismissRequest = { showNewFolderDialog = false },
            title = { Text("Create Folder") },
            text = {
                OutlinedTextField(
                    value = newEntryPath,
                    onValueChange = { newEntryPath = it },
                    label = { Text("Folder path (e.g. src/components)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                Button(onClick = {
                    val clean = newEntryPath.trim().trim('/').trimStart('/')
                    if (clean.isNotEmpty()) {
                        onCreateFile(projectId, "$clean/.gitkeep", "")
                    }
                    showNewFolderDialog = false
                }) { Text("Create") }
            },
            dismissButton = { TextButton(onClick = { showNewFolderDialog = false }) { Text("Cancel") } }
        )
    }

    renamingPath?.let { oldP ->
        if (projectId != null) {
            AlertDialog(
                onDismissRequest = { renamingPath = null },
                title = { Text("Rename / Move File") },
                text = {
                    OutlinedTextField(
                        value = renameDraft,
                        onValueChange = { renameDraft = it },
                        label = { Text("New path (supports folders)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                },
                confirmButton = {
                    Button(onClick = {
                        val clean = renameDraft.trim().trimStart('/')
                        if (clean.isNotEmpty() && clean != oldP) {
                            onRenameFile(projectId, oldP, clean)
                        }
                        renamingPath = null
                    }) { Text("Rename") }
                },
                dismissButton = { TextButton(onClick = { renamingPath = null }) { Text("Cancel") } }
            )
        }
    }
}

/**
 * E. Dedicated Multi-Tab Syntax-Highlighted Code Editor Screen with Autosave, In-File Search & Diff Restore.
 */
@Composable
fun StudioCodeEditorIdeScreen(
    projectId: String?,
    projectName: String,
    files: Map<String, String>,
    openTabs: List<String>,
    activeTabPath: String?,
    autosaveEnabled: Boolean,
    palette: BuildStudioPalette,
    onSelectTab: (String) -> Unit,
    onCloseTab: (String) -> Unit,
    onOpenExplorer: () -> Unit,
    onSaveFile: (String, String, String) -> Unit,
    onToggleAutosave: (Boolean) -> Unit,
    onRollbackCheckpoint: () -> Unit,
    onRunPreview: () -> Unit
) {
    val effectivePath = activeTabPath?.takeIf { files.containsKey(it) }
        ?: openTabs.lastOrNull { files.containsKey(it) }
        ?: files.keys.firstOrNull { it.equals("index.html", true) }
        ?: files.keys.sorted().firstOrNull()

    var editorText by remember(effectivePath, files[effectivePath]) {
        mutableStateOf(effectivePath?.let { files[it] }.orEmpty())
    }
    var highlightedReadMode by remember { mutableStateOf(false) }
    var showSearchBar by remember { mutableStateOf(false) }
    var searchQuery by remember { mutableStateOf("") }

    val savedText = effectivePath?.let { files[it] }.orEmpty()
    val hasUnsaved = effectivePath != null && editorText != savedText

    // Real debounced autosave (1.5s after typing stops)
    LaunchedEffect(editorText, autosaveEnabled, effectivePath, projectId) {
        if (autosaveEnabled && hasUnsaved && projectId != null && effectivePath != null) {
            delay(1500L)
            onSaveFile(projectId, effectivePath, editorText)
        }
    }

    val searchMatches = remember(editorText, searchQuery) {
        if (searchQuery.isBlank()) 0
        else Regex(Regex.escape(searchQuery), RegexOption.IGNORE_CASE).findAll(editorText).count()
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 12.dp, vertical = 6.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        // Multi-file tab bar
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            val displayTabs = if (openTabs.isNotEmpty()) openTabs.filter { files.containsKey(it) }
            else listOfNotNull(effectivePath)

            displayTabs.forEach { path ->
                val isSel = path == effectivePath
                val isDirty = isSel && hasUnsaved
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = if (isSel) palette.primary.copy(alpha = 0.2f) else palette.surfaceElevated,
                    border = BorderStroke(1.dp, if (isSel) palette.primary else palette.border),
                    modifier = Modifier.clickable { onSelectTab(path) }
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        if (isDirty) {
                            Box(modifier = Modifier.size(7.dp).clip(CircleShape).background(palette.warning))
                        }
                        Text(
                            text = path.substringAfterLast('/'),
                            style = MaterialTheme.typography.labelSmall,
                            fontFamily = FontFamily.Monospace,
                            color = if (isSel) palette.primary else palette.textPrimary,
                            fontWeight = if (isSel) FontWeight.Bold else FontWeight.Normal
                        )
                        if (displayTabs.size > 1) {
                            Text(
                                text = "×",
                                style = MaterialTheme.typography.labelSmall,
                                color = palette.textSecondary,
                                modifier = Modifier.clickable { onCloseTab(path) }
                            )
                        }
                    }
                }
            }
            Surface(
                shape = RoundedCornerShape(10.dp),
                color = palette.surfaceElevated,
                border = BorderStroke(1.dp, palette.border),
                modifier = Modifier.clickable { onOpenExplorer() }
            ) {
                Text("+ Files", style = MaterialTheme.typography.labelSmall, color = palette.secondary, modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp))
            }
        }

        // Editor Action Bar
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Surface(
                shape = RoundedCornerShape(8.dp),
                color = if (highlightedReadMode) palette.primary.copy(alpha = 0.18f) else palette.surfaceElevated,
                border = BorderStroke(1.dp, palette.border),
                modifier = Modifier.clickable { highlightedReadMode = !highlightedReadMode }
            ) {
                Text(
                    if (highlightedReadMode) "Syntax View ✓" else "Edit Mode",
                    style = MaterialTheme.typography.labelSmall,
                    color = palette.textPrimary,
                    modifier = Modifier.padding(horizontal = 9.dp, vertical = 6.dp)
                )
            }
            Surface(
                shape = RoundedCornerShape(8.dp),
                color = if (showSearchBar) palette.primary.copy(alpha = 0.18f) else palette.surfaceElevated,
                border = BorderStroke(1.dp, palette.border),
                modifier = Modifier.clickable { showSearchBar = !showSearchBar }
            ) {
                Text("Find", style = MaterialTheme.typography.labelSmall, color = palette.textPrimary, modifier = Modifier.padding(horizontal = 9.dp, vertical = 6.dp))
            }
            Surface(
                shape = RoundedCornerShape(8.dp),
                color = if (autosaveEnabled) palette.success.copy(alpha = 0.16f) else palette.surfaceElevated,
                border = BorderStroke(1.dp, palette.border),
                modifier = Modifier.clickable { onToggleAutosave(!autosaveEnabled) }
            ) {
                Text(
                    if (autosaveEnabled) "Autosave ON" else "Autosave OFF",
                    style = MaterialTheme.typography.labelSmall,
                    color = if (autosaveEnabled) palette.success else palette.textSecondary,
                    modifier = Modifier.padding(horizontal = 9.dp, vertical = 6.dp)
                )
            }
            Surface(
                shape = RoundedCornerShape(8.dp),
                color = palette.surfaceElevated,
                border = BorderStroke(1.dp, palette.border),
                modifier = Modifier.clickable { onRollbackCheckpoint() }
            ) {
                Text("Restore", style = MaterialTheme.typography.labelSmall, color = palette.warning, modifier = Modifier.padding(horizontal = 9.dp, vertical = 6.dp))
            }
            if (files.keys.any { it.endsWith(".html", true) }) {
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = palette.success,
                    modifier = Modifier.clickable { onRunPreview() }
                ) {
                    Text("▶ Run", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold, color = VenomColors.onAccent(palette.success), modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp))
                }
            }
        }

        if (showSearchBar) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                OutlinedTextField(
                    value = searchQuery,
                    onValueChange = { searchQuery = it },
                    placeholder = { Text("Search in ${effectivePath?.substringAfterLast('/') ?: "file"}...") },
                    singleLine = true,
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(10.dp)
                )
                Text("$searchMatches hits", style = MaterialTheme.typography.labelSmall, color = palette.secondary)
            }
        }

        if (projectId == null || effectivePath == null) {
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
                shape = RoundedCornerShape(14.dp),
                color = palette.surfaceElevated,
                border = BorderStroke(1.dp, palette.border)
            ) {
                Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(24.dp)) {
                    Text("Open any file from File Explorer to edit code.", style = MaterialTheme.typography.bodySmall, color = palette.textSecondary)
                }
            }
        } else {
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
                            .padding(horizontal = 12.dp, vertical = 7.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "$effectivePath • ${editorText.lines().size} lines${if (hasUnsaved) " • Modified" else " • Saved"}",
                            style = MaterialTheme.typography.labelSmall,
                            fontFamily = FontFamily.Monospace,
                            color = if (hasUnsaved) Color(0xFFFBBF24) else Color(0xFF8B949E),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                        Button(
                            onClick = { onSaveFile(projectId, effectivePath, editorText) },
                            enabled = hasUnsaved,
                            colors = ButtonDefaults.buttonColors(containerColor = palette.success, contentColor = VenomColors.onAccent(palette.success)),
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
                        if (highlightedReadMode) {
                            val highlighted = remember(editorText, effectivePath) {
                                highlightSourceCode(editorText, effectivePath)
                            }
                            Text(
                                text = highlighted,
                                style = TextStyle(
                                    fontFamily = FontFamily.Monospace,
                                    fontSize = 12.5.sp,
                                    lineHeight = 19.sp
                                )
                            )
                        } else {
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
    }
}
