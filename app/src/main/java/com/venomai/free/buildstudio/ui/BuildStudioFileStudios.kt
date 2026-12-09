package com.venomai.free.buildstudio.ui

import android.graphics.Bitmap
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.venomai.free.buildstudio.chat.PurePdfDocumentBuilder
import com.venomai.free.buildstudio.chat.StudioArtifactFormat
import com.venomai.free.buildstudio.chat.StudioGeneratedArtifact
import com.venomai.free.buildstudio.chat.ZipArchiveInspector
import com.venomai.free.buildstudio.storage.BuildStudioStorageUsage
import com.venomai.free.ui.theme.LocalBuildStudioPalette
import kotlinx.coroutines.delay
import java.io.File

private sealed interface MdBlock {
    data class Heading(val level: Int, val text: String) : MdBlock
    data class Paragraph(val text: String) : MdBlock
    data class CodeFence(val lang: String, val code: String) : MdBlock
    data class BlockQuote(val text: String) : MdBlock
    data class BulletItem(val text: String, val checked: Boolean? = null) : MdBlock
    data class TableBlock(val rows: List<List<String>>) : MdBlock
    data object Divider : MdBlock
}

private fun parseMarkdownBlocks(raw: String): List<MdBlock> {
    val lines = raw.replace("\r\n", "\n").lines()
    val out = mutableListOf<MdBlock>()
    var i = 0
    while (i < lines.size) {
        val line = lines[i]
        val trimmed = line.trim()
        when {
            trimmed.startsWith("```") -> {
                val lang = trimmed.removePrefix("```").trim()
                val codeLines = mutableListOf<String>()
                i++
                while (i < lines.size && !lines[i].trim().startsWith("```")) {
                    codeLines.add(lines[i])
                    i++
                }
                out.add(MdBlock.CodeFence(lang, codeLines.joinToString("\n")))
            }
            trimmed == "---" || trimmed == "***" -> out.add(MdBlock.Divider)
            trimmed.startsWith("#### ") -> out.add(MdBlock.Heading(4, trimmed.drop(5)))
            trimmed.startsWith("### ") -> out.add(MdBlock.Heading(3, trimmed.drop(4)))
            trimmed.startsWith("## ") -> out.add(MdBlock.Heading(2, trimmed.drop(3)))
            trimmed.startsWith("# ") -> out.add(MdBlock.Heading(1, trimmed.drop(2)))
            trimmed.startsWith("> ") -> out.add(MdBlock.BlockQuote(trimmed.drop(2)))
            trimmed.startsWith("- [x] ") || trimmed.startsWith("- [X] ") ->
                out.add(MdBlock.BulletItem(trimmed.drop(6), checked = true))
            trimmed.startsWith("- [ ] ") ->
                out.add(MdBlock.BulletItem(trimmed.drop(6), checked = false))
            trimmed.startsWith("- ") || trimmed.startsWith("* ") ->
                out.add(MdBlock.BulletItem(trimmed.drop(2)))
            trimmed.startsWith("|") && trimmed.contains("|") -> {
                val rows = mutableListOf<List<String>>()
                while (i < lines.size && lines[i].trim().startsWith("|")) {
                    val rowStr = lines[i].trim().trim('|')
                    val cells = rowStr.split('|').map { it.trim() }
                    val isSeparator = cells.all { it.matches(Regex("^:?-{2,}:?$")) }
                    if (!isSeparator) rows.add(cells)
                    i++
                }
                if (rows.isNotEmpty()) out.add(MdBlock.TableBlock(rows))
                continue
            }
            trimmed.isNotEmpty() -> out.add(MdBlock.Paragraph(trimmed))
        }
        i++
    }
    return out
}

@Composable
fun RichMarkdownView(
    markdown: String,
    textColor: Color,
    modifier: Modifier = Modifier
) {
    val palette = LocalBuildStudioPalette.current
    val clipboard = LocalClipboardManager.current
    val uriHandler = LocalUriHandler.current
    val blocks = remember(markdown) { parseMarkdownBlocks(markdown) }

    SelectionContainer {
        Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(8.dp)) {
            blocks.forEach { block ->
                when (block) {
                    is MdBlock.Heading -> {
                        val style = when (block.level) {
                            1 -> MaterialTheme.typography.titleLarge
                            2 -> MaterialTheme.typography.titleMedium
                            else -> MaterialTheme.typography.titleSmall
                        }
                        Text(
                            text = buildInlineMarkdown(block.text, textColor, palette.primary, uriHandler::openUri),
                            style = style,
                            fontWeight = FontWeight.Bold,
                            color = textColor
                        )
                    }
                    is MdBlock.Paragraph -> {
                        Text(
                            text = buildInlineMarkdown(block.text, textColor, palette.primary, uriHandler::openUri),
                            style = MaterialTheme.typography.bodyMedium,
                            color = textColor
                        )
                    }
                    is MdBlock.BlockQuote -> {
                        Surface(
                            color = palette.surfaceSubtle,
                            border = BorderStroke(1.dp, palette.primary.copy(alpha = 0.4f)),
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = buildInlineMarkdown(block.text, palette.textSecondary, palette.primary, uriHandler::openUri),
                                style = MaterialTheme.typography.bodyMedium,
                                fontStyle = FontStyle.Italic,
                                modifier = Modifier.padding(10.dp)
                            )
                        }
                    }
                    is MdBlock.BulletItem -> {
                        val prefix = when (block.checked) {
                            true -> "[✓] "
                            false -> "[ ] "
                            null -> "• "
                        }
                        Text(
                            text = buildInlineMarkdown(prefix + block.text, textColor, palette.primary, uriHandler::openUri),
                            style = MaterialTheme.typography.bodyMedium,
                            color = textColor,
                            modifier = Modifier.padding(start = 6.dp)
                        )
                    }
                    is MdBlock.TableBlock -> {
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            border = BorderStroke(1.dp, palette.border),
                            color = palette.surfaceSubtle,
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState())
                        ) {
                            Column(modifier = Modifier.padding(8.dp)) {
                                block.rows.forEachIndexed { rIdx, row ->
                                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                        row.forEach { cell ->
                                            Text(
                                                text = cell,
                                                style = MaterialTheme.typography.bodySmall,
                                                fontWeight = if (rIdx == 0) FontWeight.Bold else FontWeight.Normal,
                                                color = textColor,
                                                modifier = Modifier
                                                    .width(120.dp)
                                                    .padding(vertical = 4.dp)
                                            )
                                        }
                                    }
                                    if (rIdx < block.rows.lastIndex) {
                                        HorizontalDivider(color = palette.border.copy(alpha = 0.5f))
                                    }
                                }
                            }
                        }
                    }
                    is MdBlock.CodeFence -> {
                        var copied by remember { mutableStateOf(false) }
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = Color(0xFF0F172A),
                            border = BorderStroke(1.dp, palette.border.copy(alpha = 0.45f)),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(modifier = Modifier.padding(10.dp)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = block.lang.ifBlank { "code" }.uppercase(),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = Color(0xFF93C5FD),
                                        fontWeight = FontWeight.Bold
                                    )
                                    TextButton(
                                        onClick = {
                                            clipboard.setText(AnnotatedString(block.code))
                                            copied = true
                                        }
                                    ) {
                                        Text(
                                            text = if (copied) "Copied" else "Copy Code",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = Color(0xFF38BDF8)
                                        )
                                    }
                                }
                                SyntaxHighlightedCodeText(
                                    code = block.code,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .horizontalScroll(rememberScrollState())
                                )
                            }
                        }
                    }
                    MdBlock.Divider -> HorizontalDivider(color = palette.border.copy(alpha = 0.6f))
                }
            }
        }
    }
}

@Composable
private fun SyntaxHighlightedCodeText(code: String, modifier: Modifier = Modifier) {
    val keywords = remember {
        setOf(
            "fun", "val", "var", "class", "object", "interface", "return", "if", "else", "when",
            "for", "while", "import", "package", "private", "public", "suspend", "data",
            "function", "const", "let", "async", "await", "export", "true", "false", "null"
        )
    }
    val annotated = remember(code) {
        buildAnnotatedString {
            code.lines().forEachIndexed { lineIdx, line ->
                if (line.trimStart().startsWith("//") || line.trimStart().startsWith("#")) {
                    withStyle(SpanStyle(color = Color(0xFF64748B))) { append(line) }
                } else {
                    val tokens = Regex("""("[^"]*"|'[^']*'|\b[A-Za-z_][A-Za-z0-9_]*\b|\b\d+\b|[^\w\s]+|\s+)""")
                        .findAll(line)
                    tokens.forEach { m ->
                        val tok = m.value
                        when {
                            tok.startsWith("\"") || tok.startsWith("'") ->
                                withStyle(SpanStyle(color = Color(0xFF86EFAC))) { append(tok) }
                            tok in keywords ->
                                withStyle(SpanStyle(color = Color(0xFFC084FC), fontWeight = FontWeight.SemiBold)) { append(tok) }
                            tok.all { it.isDigit() } && tok.isNotEmpty() ->
                                withStyle(SpanStyle(color = Color(0xFFFBBF24))) { append(tok) }
                            else ->
                                withStyle(SpanStyle(color = Color(0xFFE2E8F0))) { append(tok) }
                        }
                    }
                }
                if (lineIdx < code.lines().lastIndex) append("\n")
            }
        }
    }
    Text(
        text = annotated,
        style = MaterialTheme.typography.bodySmall.copy(
            fontFamily = FontFamily.Monospace,
            lineHeight = 18.sp
        ),
        modifier = modifier
    )
}

private fun buildInlineMarkdown(
    text: String,
    baseColor: Color,
    linkColor: Color,
    onOpenUrl: (String) -> Unit
): AnnotatedString = buildAnnotatedString {
    val pattern = Regex("""(\*\*[^*]+\*\*|`[^`]+`|\*[^*]+\*|\[[^\]]+\]\([^)]+\))""")
    var cursor = 0
    pattern.findAll(text).forEach { m ->
        if (m.range.first > cursor) {
            withStyle(SpanStyle(color = baseColor)) {
                append(text.substring(cursor, m.range.first))
            }
        }
        val tok = m.value
        when {
            tok.startsWith("**") && tok.endsWith("**") -> {
                withStyle(SpanStyle(color = baseColor, fontWeight = FontWeight.Bold)) {
                    append(tok.drop(2).dropLast(2))
                }
            }
            tok.startsWith("*") && tok.endsWith("*") -> {
                withStyle(SpanStyle(color = baseColor, fontStyle = FontStyle.Italic)) {
                    append(tok.drop(1).dropLast(1))
                }
            }
            tok.startsWith("`") && tok.endsWith("`") -> {
                withStyle(
                    SpanStyle(
                        color = Color(0xFF0EA5E9),
                        background = Color(0xFF0EA5E9).copy(alpha = 0.12f),
                        fontFamily = FontFamily.Monospace
                    )
                ) {
                    append(" ${tok.drop(1).dropLast(1)} ")
                }
            }
            tok.startsWith("[") && tok.contains("](") -> {
                val label = tok.substringAfter("[").substringBefore("]")
                val url = tok.substringAfter("](").substringBeforeLast(")")
                pushLink(LinkAnnotation.Url(url) { onOpenUrl(url) })
                withStyle(SpanStyle(color = linkColor, textDecoration = TextDecoration.Underline)) {
                    append(label)
                }
                pop()
            }
        }
        cursor = m.range.last + 1
    }
    if (cursor < text.length) {
        withStyle(SpanStyle(color = baseColor)) {
            append(text.substring(cursor))
        }
    }
}

private enum class MarkdownViewMode(val label: String) {
    SOURCE("Source"),
    SPLIT("Split"),
    PREVIEW("Preview"),
    FULLSCREEN("Full")
}

@Composable
fun StudioArtifactViewerDialog(
    artifact: StudioGeneratedArtifact,
    onDismiss: () -> Unit,
    onSaveUpdatedArtifact: (String, ByteArray, String, Int) -> Unit,
    onDownload: (StudioGeneratedArtifact) -> Unit,
    onSafExport: (StudioGeneratedArtifact) -> Unit,
    onShare: (StudioGeneratedArtifact) -> Unit
) {
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        when (artifact.format) {
            StudioArtifactFormat.MARKDOWN -> MarkdownStudioDialogBody(
                artifact = artifact,
                onDismiss = onDismiss,
                onSave = { updatedText ->
                    onSaveUpdatedArtifact(artifact.id, updatedText.toByteArray(Charsets.UTF_8), updatedText, 1)
                },
                onDownload = { onDownload(artifact) },
                onSafExport = { onSafExport(artifact) },
                onShare = { onShare(artifact) }
            )
            StudioArtifactFormat.PDF -> PdfStudioDialogBody(
                artifact = artifact,
                onDismiss = onDismiss,
                onDownload = { onDownload(artifact) },
                onSafExport = { onSafExport(artifact) },
                onShare = { onShare(artifact) }
            )
            StudioArtifactFormat.ZIP -> ZipStudioDialogBody(
                artifact = artifact,
                onDismiss = onDismiss,
                onDownload = { onDownload(artifact) },
                onSafExport = { onSafExport(artifact) },
                onShare = { onShare(artifact) }
            )
            else -> TextCodeStudioDialogBody(
                artifact = artifact,
                onDismiss = onDismiss,
                onSave = { updatedText ->
                    onSaveUpdatedArtifact(artifact.id, updatedText.toByteArray(Charsets.UTF_8), updatedText, 1)
                },
                onDownload = { onDownload(artifact) },
                onSafExport = { onSafExport(artifact) },
                onShare = { onShare(artifact) }
            )
        }
    }
}

@Composable
private fun MarkdownStudioDialogBody(
    artifact: StudioGeneratedArtifact,
    onDismiss: () -> Unit,
    onSave: (String) -> Unit,
    onDownload: () -> Unit,
    onSafExport: () -> Unit,
    onShare: () -> Unit
) {
    val palette = LocalBuildStudioPalette.current
    val initialText = remember(artifact.id) { String(artifact.bytes, Charsets.UTF_8) }
    var textDraft by remember(artifact.id) { mutableStateOf(initialText) }
    var viewMode by remember { mutableStateOf(MarkdownViewMode.PREVIEW) }
    var showSearchBar by remember { mutableStateOf(false) }
    var searchQuery by remember { mutableStateOf("") }
    var replaceQuery by remember { mutableStateOf("") }
    var statusNote by remember { mutableStateOf("Auto-save active") }

    val undoStack = remember(artifact.id) { mutableStateListOf<String>() }
    val redoStack = remember(artifact.id) { mutableStateListOf<String>() }

    fun applyEdit(next: String) {
        if (next != textDraft) {
            undoStack.add(textDraft)
            if (undoStack.size > 40) undoStack.removeAt(0)
            redoStack.clear()
            textDraft = next
        }
    }

    LaunchedEffect(textDraft) {
        if (textDraft != initialText) {
            delay(850)
            onSave(textDraft)
            statusNote = "Auto-saved (${textDraft.length} chars)"
        }
    }

    Surface(
        modifier = Modifier
            .fillMaxSize()
            .statusBarsPadding()
            .navigationBarsPadding(),
        color = palette.bgTop
    ) {
        Column(modifier = Modifier.fillMaxSize().padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Markdown Studio • ${artifact.fileName}",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = palette.textPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(statusNote, style = MaterialTheme.typography.labelSmall, color = palette.secondary)
                }
                TextButton(onClick = onDismiss) { Text("Close") }
            }

            SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                MarkdownViewMode.entries.forEachIndexed { idx, mode ->
                    SegmentedButton(
                        selected = viewMode == mode,
                        onClick = { viewMode = mode },
                        shape = SegmentedButtonDefaults.itemShape(idx, MarkdownViewMode.entries.size),
                        label = { Text(mode.label, style = MaterialTheme.typography.labelSmall, maxLines = 1) }
                    )
                }
            }

            if (viewMode != MarkdownViewMode.FULLSCREEN) {
                // Formatting & Undo/Redo/Search Toolbar
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    FilterChip(
                        selected = false,
                        enabled = undoStack.isNotEmpty(),
                        onClick = {
                            if (undoStack.isNotEmpty()) {
                                redoStack.add(textDraft)
                                textDraft = undoStack.removeAt(undoStack.lastIndex)
                            }
                        },
                        label = { Text("Undo") }
                    )
                    FilterChip(
                        selected = false,
                        enabled = redoStack.isNotEmpty(),
                        onClick = {
                            if (redoStack.isNotEmpty()) {
                                undoStack.add(textDraft)
                                textDraft = redoStack.removeAt(redoStack.lastIndex)
                            }
                        },
                        label = { Text("Redo") }
                    )
                    FilterChip(
                        selected = showSearchBar,
                        onClick = { showSearchBar = !showSearchBar },
                        label = { Text("Find/Replace") }
                    )
                    listOf(
                        "H1" to "\n# Heading\n",
                        "H2" to "\n## Section\n",
                        "Bold" to " **bold** ",
                        "Italic" to " *italic* ",
                        "Code" to "\n```kotlin\n// code\n```\n",
                        "Quote" to "\n> Quote\n",
                        "Checklist" to "\n- [ ] Task item\n",
                        "Table" to "\n| Column 1 | Column 2 |\n|---|---|\n| Value 1 | Value 2 |\n",
                        "Link" to " [Label](https://example.com) "
                    ).forEach { (label, snippet) ->
                        FilterChip(
                            selected = false,
                            onClick = { applyEdit(textDraft + snippet) },
                            label = { Text(label, style = MaterialTheme.typography.labelSmall) }
                        )
                    }
                }
            }

            if (showSearchBar && viewMode != MarkdownViewMode.FULLSCREEN) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    OutlinedTextField(
                        value = searchQuery,
                        onValueChange = { searchQuery = it },
                        label = { Text("Find") },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedTextField(
                        value = replaceQuery,
                        onValueChange = { replaceQuery = it },
                        label = { Text("Replace") },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    Button(
                        onClick = {
                            if (searchQuery.isNotEmpty()) {
                                val count = Regex(Regex.escape(searchQuery)).findAll(textDraft).count()
                                applyEdit(textDraft.replace(searchQuery, replaceQuery))
                                statusNote = "Replaced $count match(es)"
                            }
                        }
                    ) { Text("All") }
                }
            }

            Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                when (viewMode) {
                    MarkdownViewMode.SOURCE -> {
                        OutlinedTextField(
                            value = textDraft,
                            onValueChange = { applyEdit(it) },
                            textStyle = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                            modifier = Modifier.fillMaxSize()
                        )
                    }
                    MarkdownViewMode.PREVIEW, MarkdownViewMode.FULLSCREEN -> {
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = palette.surface,
                            border = BorderStroke(1.dp, palette.border),
                            modifier = Modifier.fillMaxSize()
                        ) {
                            RichMarkdownView(
                                markdown = textDraft,
                                textColor = palette.textPrimary,
                                modifier = Modifier
                                    .fillMaxSize()
                                    .verticalScroll(rememberScrollState())
                                    .padding(14.dp)
                            )
                        }
                    }
                    MarkdownViewMode.SPLIT -> {
                        Column(modifier = Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedTextField(
                                value = textDraft,
                                onValueChange = { applyEdit(it) },
                                label = { Text("Markdown Source") },
                                textStyle = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                                modifier = Modifier.weight(1f).fillMaxWidth()
                            )
                            Surface(
                                shape = RoundedCornerShape(14.dp),
                                color = palette.surface,
                                border = BorderStroke(1.dp, palette.border),
                                modifier = Modifier.weight(1f).fillMaxWidth()
                            ) {
                                RichMarkdownView(
                                    markdown = textDraft,
                                    textColor = palette.textPrimary,
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .verticalScroll(rememberScrollState())
                                        .padding(12.dp)
                                )
                            }
                        }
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
                    onClick = {
                        onSave(textDraft)
                        statusNote = "Saved!"
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = palette.primary)
                ) { Text("Save") }
                OutlinedButton(onClick = onDownload) { Text("Download .md") }
                OutlinedButton(onClick = onSafExport) { Text("Save Folder") }
                OutlinedButton(onClick = onShare) { Text("Share") }
            }
        }
    }
}

@Composable
private fun PdfStudioDialogBody(
    artifact: StudioGeneratedArtifact,
    onDismiss: () -> Unit,
    onDownload: () -> Unit,
    onSafExport: () -> Unit,
    onShare: () -> Unit
) {
    val palette = LocalBuildStudioPalette.current
    val context = LocalContext.current
    val validation = remember(artifact.bytes) { PurePdfDocumentBuilder.validatePdfBytes(artifact.bytes) }
    var currentPageIdx by remember { mutableIntStateOf(0) }
    var pageCount by remember { mutableIntStateOf(artifact.pageCount) }
    var zoomScale by remember { mutableFloatStateOf(1f) }
    var renderedBitmap by remember { mutableStateOf<Bitmap?>(null) }
    var renderError by remember { mutableStateOf<String?>(null) }

    val tempPdfFile = remember(artifact.id, artifact.bytes.size) {
        File(context.cacheDir, "preview_${artifact.id}.pdf").apply {
            writeBytes(artifact.bytes)
        }
    }

    DisposableEffect(tempPdfFile, currentPageIdx, zoomScale) {
        var pfd: ParcelFileDescriptor? = null
        var renderer: PdfRenderer? = null
        try {
            pfd = ParcelFileDescriptor.open(tempPdfFile, ParcelFileDescriptor.MODE_READ_ONLY)
            renderer = PdfRenderer(pfd)
            pageCount = renderer.pageCount
            val safeIdx = currentPageIdx.coerceIn(0, maxOf(0, pageCount - 1))
            if (pageCount > 0) {
                renderer.openPage(safeIdx).use { page ->
                    val w = (page.width * 1.4f * zoomScale).toInt().coerceIn(300, 2400)
                    val h = (page.height * 1.4f * zoomScale).toInt().coerceIn(400, 3200)
                    val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
                    bmp.eraseColor(android.graphics.Color.WHITE)
                    page.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                    renderedBitmap = bmp
                    renderError = null
                }
            }
        } catch (e: Exception) {
            renderError = e.message ?: "PDF rendering unavailable"
        }
        onDispose {
            try { renderer?.close() } catch (_: Exception) {}
            try { pfd?.close() } catch (_: Exception) {}
        }
    }

    Surface(
        modifier = Modifier
            .fillMaxSize()
            .statusBarsPadding()
            .navigationBarsPadding(),
        color = palette.bgTop
    ) {
        Column(modifier = Modifier.fillMaxSize().padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "PDF Studio • ${artifact.fileName}",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = palette.textPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = "$pageCount page(s) • ${BuildStudioStorageUsage.formatBytes(artifact.bytes.size.toLong())} • " +
                            if (validation.first) "Valid PDF 1.4" else (validation.second ?: "Invalid PDF"),
                        style = MaterialTheme.typography.labelSmall,
                        color = if (validation.first) palette.secondary else palette.danger
                    )
                }
                TextButton(onClick = onDismiss) { Text("Close") }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                    OutlinedButton(
                        onClick = { if (currentPageIdx > 0) currentPageIdx-- },
                        enabled = currentPageIdx > 0
                    ) { Text("Prev") }
                    Text(
                        text = "${currentPageIdx + 1} / ${maxOf(1, pageCount)}",
                        style = MaterialTheme.typography.labelLarge,
                        color = palette.textPrimary
                    )
                    OutlinedButton(
                        onClick = { if (currentPageIdx < pageCount - 1) currentPageIdx++ },
                        enabled = currentPageIdx < pageCount - 1
                    ) { Text("Next") }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                    OutlinedButton(onClick = { zoomScale = maxOf(0.75f, zoomScale - 0.25f) }) { Text("-") }
                    Text("${(zoomScale * 100).toInt()}%", style = MaterialTheme.typography.labelMedium, color = palette.textPrimary)
                    OutlinedButton(onClick = { zoomScale = minOf(2.0f, zoomScale + 0.25f) }) { Text("+") }
                }
            }

            Surface(
                shape = RoundedCornerShape(14.dp),
                color = palette.surface,
                border = BorderStroke(1.dp, palette.border),
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
            ) {
                val bmp = renderedBitmap
                if (bmp != null) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .verticalScroll(rememberScrollState())
                            .horizontalScroll(rememberScrollState())
                            .padding(8.dp)
                    ) {
                        Image(
                            bitmap = bmp.asImageBitmap(),
                            contentDescription = "PDF Page ${currentPageIdx + 1}",
                            contentScale = ContentScale.Fit,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                } else {
                    SelectionContainer {
                        Text(
                            text = renderError ?: artifact.previewText,
                            style = MaterialTheme.typography.bodyMedium,
                            color = palette.textPrimary,
                            modifier = Modifier
                                .fillMaxSize()
                                .verticalScroll(rememberScrollState())
                                .padding(14.dp)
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
                    onClick = onDownload,
                    colors = ButtonDefaults.buttonColors(containerColor = palette.primary)
                ) { Text("Download .pdf") }
                OutlinedButton(onClick = onSafExport) { Text("Save Folder") }
                OutlinedButton(onClick = onShare) { Text("Share") }
            }
        }
    }
}

@Composable
private fun ZipStudioDialogBody(
    artifact: StudioGeneratedArtifact,
    onDismiss: () -> Unit,
    onDownload: () -> Unit,
    onSafExport: () -> Unit,
    onShare: () -> Unit
) {
    val palette = LocalBuildStudioPalette.current
    val inspection = remember(artifact.bytes) { ZipArchiveInspector.inspect(artifact.bytes) }

    Surface(
        modifier = Modifier
            .fillMaxSize()
            .statusBarsPadding()
            .navigationBarsPadding(),
        color = palette.bgTop
    ) {
        Column(modifier = Modifier.fillMaxSize().padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "ZIP Studio • ${artifact.fileName}",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = palette.textPrimary
                    )
                    Text(
                        text = if (inspection.isValid) {
                            "Valid ZIP • ${inspection.entryCount} entries • Uncompressed ${BuildStudioStorageUsage.formatBytes(inspection.totalUncompressedBytes)}"
                        } else {
                            "Invalid ZIP: ${inspection.errorMessage}"
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = if (inspection.isValid) palette.secondary else palette.danger
                    )
                }
                TextButton(onClick = onDismiss) { Text("Close") }
            }

            Surface(
                shape = RoundedCornerShape(14.dp),
                color = palette.surface,
                border = BorderStroke(1.dp, palette.border),
                modifier = Modifier.weight(1f).fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .verticalScroll(rememberScrollState())
                        .padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    inspection.entries.forEach { entry ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = entry.path,
                                style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                                color = palette.textPrimary,
                                modifier = Modifier.weight(1f)
                            )
                            Text(
                                text = BuildStudioStorageUsage.formatBytes(entry.sizeBytes),
                                style = MaterialTheme.typography.labelSmall,
                                color = palette.textSecondary
                            )
                        }
                        HorizontalDivider(color = palette.border.copy(alpha = 0.35f))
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
                    onClick = onDownload,
                    enabled = inspection.isValid,
                    colors = ButtonDefaults.buttonColors(containerColor = palette.primary)
                ) { Text("Download .zip") }
                OutlinedButton(onClick = onSafExport, enabled = inspection.isValid) { Text("Save Folder") }
                OutlinedButton(onClick = onShare, enabled = inspection.isValid) { Text("Share") }
            }
        }
    }
}

@Composable
private fun TextCodeStudioDialogBody(
    artifact: StudioGeneratedArtifact,
    onDismiss: () -> Unit,
    onSave: (String) -> Unit,
    onDownload: () -> Unit,
    onSafExport: () -> Unit,
    onShare: () -> Unit
) {
    val palette = LocalBuildStudioPalette.current
    val clipboard = LocalClipboardManager.current
    val initialText = remember(artifact.id) { String(artifact.bytes, Charsets.UTF_8) }
    var textDraft by remember(artifact.id) { mutableStateOf(initialText) }
    var searchQuery by remember { mutableStateOf("") }
    var replaceQuery by remember { mutableStateOf("") }
    var statusNote by remember { mutableStateOf("${artifact.format.label} Studio • Auto-save active") }

    LaunchedEffect(textDraft) {
        if (textDraft != initialText) {
            delay(850)
            onSave(textDraft)
            statusNote = "Auto-saved (${textDraft.length} chars)"
        }
    }

    Surface(
        modifier = Modifier
            .fillMaxSize()
            .statusBarsPadding()
            .navigationBarsPadding(),
        color = palette.bgTop
    ) {
        Column(modifier = Modifier.fillMaxSize().padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "${artifact.format.label} Studio • ${artifact.fileName}",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = palette.textPrimary
                    )
                    Text(statusNote, style = MaterialTheme.typography.labelSmall, color = palette.secondary)
                }
                TextButton(onClick = onDismiss) { Text("Close") }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                OutlinedTextField(
                    value = searchQuery,
                    onValueChange = { searchQuery = it },
                    label = { Text("Find") },
                    singleLine = true,
                    modifier = Modifier.weight(1f)
                )
                OutlinedTextField(
                    value = replaceQuery,
                    onValueChange = { replaceQuery = it },
                    label = { Text("Replace") },
                    singleLine = true,
                    modifier = Modifier.weight(1f)
                )
                Button(
                    onClick = {
                        if (searchQuery.isNotEmpty()) {
                            textDraft = textDraft.replace(searchQuery, replaceQuery)
                            statusNote = "Replaced matches"
                        }
                    }
                ) { Text("All") }
            }

            OutlinedTextField(
                value = textDraft,
                onValueChange = { textDraft = it },
                textStyle = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                modifier = Modifier.weight(1f).fillMaxWidth()
            )

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Button(
                    onClick = {
                        onSave(textDraft)
                        statusNote = "Saved!"
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = palette.primary)
                ) { Text("Save") }
                OutlinedButton(onClick = {
                    clipboard.setText(AnnotatedString(textDraft))
                    statusNote = "Copied to clipboard"
                }) { Text("Copy") }
                OutlinedButton(onClick = onDownload) { Text("Download") }
                OutlinedButton(onClick = onSafExport) { Text("Save Folder") }
                OutlinedButton(onClick = onShare) { Text("Share") }
            }
        }
    }
}
