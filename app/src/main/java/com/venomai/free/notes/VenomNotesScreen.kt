package com.venomai.free.notes

import android.app.Activity
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.speech.RecognizerIntent
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.venomai.free.R
import kotlinx.coroutines.delay
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

// Apple Notes Warm Dark Grey + Gold/Amber Palette
private val AppleBg = Color(0xFF1C1C1E)
private val AppleSurface = Color(0xFF242426)
private val AppleSurfaceAlt = Color(0xFF2C2C2E)
private val AppleDivider = Color(0xFF38383A)
private val AppleGold = Color(0xFFF5B841)
private val AppleGoldSoft = Color(0x28F5B841)
private val AppleText = Color(0xFFF5F5F7)
private val AppleMuted = Color(0xFF98989D)
private val AppleDanger = Color(0xFFFF6961)
private val AppleSuccess = Color(0xFF30D158)

private fun formatShortDate(ms: Long): String {
    val now = Calendar.getInstance()
    val then = Calendar.getInstance().apply { timeInMillis = ms }
    return when {
        now.get(Calendar.YEAR) == then.get(Calendar.YEAR) &&
            now.get(Calendar.DAY_OF_YEAR) == then.get(Calendar.DAY_OF_YEAR) ->
            SimpleDateFormat("h:mm a", Locale.getDefault()).format(Date(ms))
        now.get(Calendar.YEAR) == then.get(Calendar.YEAR) ->
            SimpleDateFormat("d MMM", Locale.getDefault()).format(Date(ms))
        else -> SimpleDateFormat("d MMM yy", Locale.getDefault()).format(Date(ms))
    }
}

private fun formatReminder(ms: Long): String =
    SimpleDateFormat("d MMM, h:mm a", Locale.getDefault()).format(Date(ms))

private fun nextEveningMs(): Long = Calendar.getInstance().apply {
    set(Calendar.HOUR_OF_DAY, 19)
    set(Calendar.MINUTE, 0)
    set(Calendar.SECOND, 0)
    if (timeInMillis <= System.currentTimeMillis()) add(Calendar.DAY_OF_YEAR, 1)
}.timeInMillis

private fun tomorrowMorningMs(): Long = Calendar.getInstance().apply {
    add(Calendar.DAY_OF_YEAR, 1)
    set(Calendar.HOUR_OF_DAY, 9)
    set(Calendar.MINUTE, 0)
    set(Calendar.SECOND, 0)
}.timeInMillis

private fun nextWeekMs(): Long = Calendar.getInstance().apply {
    add(Calendar.DAY_OF_YEAR, 7)
    set(Calendar.HOUR_OF_DAY, 9)
    set(Calendar.MINUTE, 0)
    set(Calendar.SECOND, 0)
}.timeInMillis

private enum class PinDialogMode {
    SET_PIN, UNLOCK_NOTE, MANAGE_PIN
}

@Composable
fun VenomNotesScreen(
    isPaidPlan: Boolean,
    onShowMessage: (String) -> Unit,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val store = remember { VenomNotesRuntime.store(context) }
    val allNotes by store.notesFlow.collectAsState()

    var showCinematicIntro by remember { mutableStateOf(!VenomNotesIntroPrefs.hasSeenIntro(context)) }
    var searchQuery by remember { mutableStateOf("") }
    var activeTab by remember { mutableStateOf(NotesTabFilter.ALL) }
    var activeCategoryFilter by remember { mutableStateOf<VenomNoteCategory?>(null) }

    // Editor state
    var editorOpen by remember { mutableStateOf(false) }
    var editId by remember { mutableStateOf<String?>(null) }
    var editTitle by remember { mutableStateOf("") }
    var editContent by remember { mutableStateOf("") }
    var editCategory by remember { mutableStateOf(VenomNoteCategory.NOTE) }
    var editTagsText by remember { mutableStateOf("") }
    var editFolder by remember { mutableStateOf("") }
    var editPinned by remember { mutableStateOf(false) }
    var editArchived by remember { mutableStateOf(false) }
    var editLocked by remember { mutableStateOf(false) }
    var editColor by remember { mutableStateOf(VenomNoteColorTone.DEFAULT) }
    var editReminder by remember { mutableStateOf<Long?>(null) }
    var previewMode by remember { mutableStateOf(false) }
    var savedStatus by remember { mutableStateOf("Saved") }

    val undoHistory = remember { NoteUndoHistory(maxEntries = 60) }
    var undoCountTick by remember { mutableStateOf(0) }

    // Dialog states
    var showExportDialog by remember { mutableStateOf(false) }
    var showMetaDialog by remember { mutableStateOf(false) }
    var showEmptyTrashConfirm by remember { mutableStateOf(false) }
    var showSummaryDialog by remember { mutableStateOf<String?>(null) }

    // PIN lock dialog state
    var pinDialogMode by remember { mutableStateOf<PinDialogMode?>(null) }
    var pendingUnlockAction by remember { mutableStateOf<(() -> Unit)?>(null) }
    var pinInput by remember { mutableStateOf("") }
    var pinError by remember { mutableStateOf<String?>(null) }

    // Voice-to-Note speech recognizer launcher
    val speechLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            val matches = result.data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)
            val spoken = matches?.firstOrNull()?.trim().orEmpty()
            if (spoken.isNotBlank()) {
                undoHistory.record(editContent, if (editContent.isBlank()) spoken else "$editContent\n$spoken")
                editContent = if (editContent.isBlank()) spoken else "$editContent\n$spoken"
                undoCountTick++
                onShowMessage("Voice added to note")
            }
        }
    }

    fun launchVoiceDictation() {
        runCatching {
            val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                putExtra(RecognizerIntent.EXTRA_LANGUAGE, "hi-IN")
                putExtra(RecognizerIntent.EXTRA_PROMPT, "Boliye Boss — Notes Studio sun raha hai...")
            }
            speechLauncher.launch(intent)
        }.onFailure {
            onShowMessage("Voice input unavailable on this device")
        }
    }

    fun parseTags(raw: String): List<String> =
        raw.split(",").map { it.trim() }.filter { it.isNotBlank() }

    fun persistCurrentEditor() {
        if (!editorOpen) return
        if (editTitle.isBlank() && editContent.isBlank() && editId == null) return
        val saved = store.upsertNote(
            id = editId,
            title = editTitle,
            content = editContent,
            category = editCategory,
            tags = parseTags(editTagsText),
            pinned = editPinned,
            archived = editArchived,
            colorTone = editColor,
            isLocked = editLocked,
            folder = editFolder,
            reminderAtMs = editReminder
        )
        editId = saved.id
        savedStatus = "Saved"
    }

    // Auto-save every keystroke with tiny 350ms debounce
    LaunchedEffect(
        editorOpen, editTitle, editContent, editCategory, editTagsText,
        editFolder, editPinned, editArchived, editLocked, editColor, editReminder
    ) {
        if (!editorOpen) return@LaunchedEffect
        if (editTitle.isBlank() && editContent.isBlank() && editId == null) return@LaunchedEffect
        savedStatus = "Saving..."
        delay(350L)
        persistCurrentEditor()
    }

    fun openNewNote() {
        editId = null
        editTitle = ""
        editContent = ""
        editCategory = activeCategoryFilter ?: VenomNoteCategory.NOTE
        editTagsText = ""
        editFolder = ""
        editPinned = false
        editArchived = false
        editLocked = false
        editColor = VenomNoteColorTone.DEFAULT
        editReminder = null
        previewMode = false
        savedStatus = "New"
        undoHistory.clear()
        undoCountTick++
        editorOpen = true
    }

    fun openExistingNote(note: VenomNoteItem) {
        fun doOpen() {
            editId = note.id
            editTitle = note.title
            editContent = note.content
            editCategory = note.category
            editTagsText = note.tags.joinToString(", ")
            editFolder = note.folder
            editPinned = note.pinned
            editArchived = note.archived
            editLocked = note.isLocked
            editColor = note.colorTone
            editReminder = note.reminderAtMs
            previewMode = false
            savedStatus = "Saved"
            undoHistory.clear()
            undoCountTick++
            editorOpen = true
        }
        if (note.isLocked && store.hasPin()) {
            pinInput = ""
            pinError = null
            pendingUnlockAction = { doOpen() }
            pinDialogMode = PinDialogMode.UNLOCK_NOTE
        } else {
            doOpen()
        }
    }

    fun updateContentWithHistory(newText: String) {
        if (newText == editContent) return
        undoHistory.record(editContent, newText)
        editContent = newText
        undoCountTick++
    }

    fun insertSnippet(prefix: String, suffix: String = "", newline: Boolean = false) {
        val base = editContent
        val addition = if (newline && base.isNotEmpty() && !base.endsWith("\n")) "\n$prefix$suffix" else "$prefix$suffix"
        updateContentWithHistory(base + addition)
    }

    fun copyToClipboard(label: String, text: String) {
        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        cm.setPrimaryClip(ClipData.newPlainText(label, text))
        onShowMessage("Copied $label")
    }

    fun shareText(title: String, body: String) {
        val sendIntent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_SUBJECT, title.ifBlank { "Venom Note" })
            putExtra(Intent.EXTRA_TEXT, body)
        }
        context.startActivity(Intent.createChooser(sendIntent, "Share note"))
    }

    fun exportAndSave(ext: String, shareAfter: Boolean = false) {
        persistCurrentEditor()
        VenomNotesRuntime.saveNoteToFileManager(
            context = context,
            title = editTitle.ifBlank { VenomNotesRuntime.autoTitleFromContent(editContent) },
            body = editContent,
            extension = ext
        ).onSuccess { (path, uri) ->
            onShowMessage("Saved: $path")
            if (shareAfter && uri != null) {
                val mime = when (ext) {
                    "pdf" -> "application/pdf"
                    "md" -> "text/markdown"
                    else -> "text/plain"
                }
                val shareIntent = Intent(Intent.ACTION_SEND).apply {
                    type = mime
                    putExtra(Intent.EXTRA_STREAM, uri)
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                }
                runCatching { context.startActivity(Intent.createChooser(shareIntent, "Share .$ext")) }
            }
        }.onFailure { err ->
            onShowMessage("Export failed: ${err.message ?: "error"}")
        }
    }

    BackHandler(enabled = editorOpen || showCinematicIntro) {
        when {
            showCinematicIntro -> showCinematicIntro = false
            editorOpen -> {
                persistCurrentEditor()
                editorOpen = false
            }
        }
    }

    // Filtered list calculation
    val activeCount = allNotes.count { !it.isInTrash && !it.archived }
    val pinnedCount = allNotes.count { !it.isInTrash && !it.archived && it.pinned }
    val archiveCount = allNotes.count { !it.isInTrash && it.archived }
    val trashCount = allNotes.count { it.isInTrash }

    val filteredNotes = remember(allNotes, activeTab, activeCategoryFilter, searchQuery) {
        val q = searchQuery.trim().lowercase()
        allNotes.filter { note ->
            val tabOk = when (activeTab) {
                NotesTabFilter.ALL -> !note.isInTrash && !note.archived
                NotesTabFilter.PINNED -> !note.isInTrash && !note.archived && note.pinned
                NotesTabFilter.ARCHIVE -> !note.isInTrash && note.archived
                NotesTabFilter.TRASH -> note.isInTrash
            }
            val catOk = activeCategoryFilter == null || note.category == activeCategoryFilter
            val searchOk = q.isBlank() ||
                note.title.lowercase().contains(q) ||
                (!note.isLocked && note.content.lowercase().contains(q)) ||
                note.folder.lowercase().contains(q) ||
                note.tags.any { it.lowercase().contains(q) }
            tabOk && catOk && searchOk
        }
    }

    // Root container — allows full-screen cinematic intro overlay OUTSIDE any scroll area
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(AppleBg)
    ) {
        if (!editorOpen) {
            // ================= MAIN APPLE NOTES 2-COLUMN GRID SCREEN =================
            Column(modifier = Modifier.fillMaxSize()) {
                // Header
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            modifier = Modifier
                                .size(38.dp)
                                .clip(CircleShape)
                                .background(AppleSurfaceAlt)
                                .clickable { onBack() },
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                painter = painterResource(R.drawable.ic_arrow_back),
                                contentDescription = "Back",
                                tint = AppleGold,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                        Spacer(Modifier.width(12.dp))
                        Column {
                            Text(
                                text = "Notes",
                                color = AppleText,
                                fontSize = 24.sp,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = "$activeCount notes • Local Offline Vault",
                                color = AppleMuted,
                                fontSize = 11.sp
                            )
                        }
                    }

                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        // Replay Cinematic Intro button (always 1-tap accessible)
                        HeaderChipButton(
                            label = "Intro",
                            accent = true,
                            onClick = { showCinematicIntro = true }
                        )
                        HeaderChipButton(
                            label = if (store.hasPin()) "PIN" else "Lock",
                            accent = false,
                            onClick = {
                                pinInput = ""
                                pinError = null
                                pinDialogMode = if (store.hasPin()) PinDialogMode.MANAGE_PIN else PinDialogMode.SET_PIN
                            }
                        )
                    }
                }

                // Search Bar
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(AppleSurfaceAlt)
                        .border(0.75.dp, AppleDivider, RoundedCornerShape(12.dp))
                        .padding(horizontal = 14.dp, vertical = 11.dp)
                ) {
                    if (searchQuery.isEmpty()) {
                        Text(
                            text = "Search notes, folders, tags...",
                            color = AppleMuted,
                            fontSize = 14.sp
                        )
                    }
                    BasicTextField(
                        value = searchQuery,
                        onValueChange = { searchQuery = it },
                        singleLine = true,
                        textStyle = TextStyle(color = AppleText, fontSize = 14.sp),
                        cursorBrush = SolidColor(AppleGold),
                        modifier = Modifier.fillMaxWidth()
                    )
                }

                Spacer(Modifier.height(12.dp))

                // Primary Tabs: All / Pinned / Archive / Trash
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                        .padding(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    val tabItems = listOf(
                        NotesTabFilter.ALL to "All ($activeCount)",
                        NotesTabFilter.PINNED to "Pinned ($pinnedCount)",
                        NotesTabFilter.ARCHIVE to "Archive ($archiveCount)",
                        NotesTabFilter.TRASH to "Trash ($trashCount)"
                    )
                    tabItems.forEach { (tab, label) ->
                        val selected = activeTab == tab
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(50))
                                .background(if (selected) AppleGold else AppleSurfaceAlt)
                                .border(0.75.dp, if (selected) AppleGold else AppleDivider, RoundedCornerShape(50))
                                .clickable { activeTab = tab }
                                .padding(horizontal = 14.dp, vertical = 7.dp)
                        ) {
                            Text(
                                text = label,
                                color = if (selected) Color(0xFF141416) else AppleText,
                                fontSize = 12.sp,
                                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
                            )
                        }
                    }
                }

                Spacer(Modifier.height(8.dp))

                // Category Chips
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                        .padding(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    FilterMiniPill(
                        label = "All Types",
                        selected = activeCategoryFilter == null,
                        onClick = { activeCategoryFilter = null }
                    )
                    VenomNoteCategory.entries.forEach { cat ->
                        FilterMiniPill(
                            label = cat.label,
                            selected = activeCategoryFilter == cat,
                            onClick = {
                                activeCategoryFilter = if (activeCategoryFilter == cat) null else cat
                            }
                        )
                    }
                }

                Spacer(Modifier.height(10.dp))
                HorizontalDivider(color = AppleDivider, thickness = 0.6.dp)

                // Trash Warning Banner
                if (activeTab == NotesTabFilter.TRASH && trashCount > 0) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(Color(0xFF2B1E1E))
                            .padding(horizontal = 16.dp, vertical = 10.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Items auto-delete after 30 days",
                            color = AppleDanger,
                            fontSize = 12.sp
                        )
                        Text(
                            text = "Empty Trash",
                            color = AppleDanger,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.clickable { showEmptyTrashConfirm = true }
                        )
                    }
                }

                // 2-Column Note Card Grid
                if (filteredNotes.isEmpty()) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(32.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Text(
                                text = when (activeTab) {
                                    NotesTabFilter.TRASH -> "Trash is empty"
                                    NotesTabFilter.ARCHIVE -> "No archived notes"
                                    NotesTabFilter.PINNED -> "No pinned notes yet"
                                    NotesTabFilter.ALL -> "No notes yet"
                                },
                                color = AppleText,
                                fontSize = 17.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                            Spacer(Modifier.height(6.dp))
                            Text(
                                text = if (activeTab == NotesTabFilter.ALL) "Tap + to create a rich offline note, checklist or prompt." else "Nothing here right now.",
                                color = AppleMuted,
                                fontSize = 13.sp
                            )
                        }
                    }
                } else {
                    val rows = remember(filteredNotes) { filteredNotes.chunked(2) }
                    LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 14.dp, bottom = 96.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        items(rows) { pair ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                pair.forEach { note ->
                                    NoteGridCard(
                                        note = note,
                                        trashDaysLeft = if (note.isInTrash) store.trashDaysRemaining(note) else null,
                                        modifier = Modifier.weight(1f),
                                        onClick = {
                                            if (note.isInTrash) {
                                                store.restoreFromTrash(note.id)
                                                onShowMessage("Note restored")
                                            } else {
                                                openExistingNote(note)
                                            }
                                        },
                                        onPin = { store.togglePin(note.id) },
                                        onRestore = {
                                            store.restoreFromTrash(note.id)
                                            onShowMessage("Note restored")
                                        },
                                        onDeleteForever = {
                                            store.deleteForever(note.id)
                                            onShowMessage("Deleted permanently")
                                        }
                                    )
                                }
                                if (pair.size == 1) {
                                    Spacer(Modifier.weight(1f))
                                }
                            }
                        }
                    }
                }
            }

            // Floating Gold + FAB
            if (activeTab != NotesTabFilter.TRASH) {
                FloatingActionButton(
                    onClick = { openNewNote() },
                    containerColor = AppleGold,
                    contentColor = Color(0xFF141416),
                    shape = CircleShape,
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(20.dp)
                ) {
                    Icon(
                        painter = painterResource(R.drawable.ic_add),
                        contentDescription = "New Note",
                        modifier = Modifier.size(26.dp)
                    )
                }
            }
        } else {
            // ================= FULL-SCREEN REAL NOTEPAD EDITOR =================
            val words = remember(editContent) {
                val t = editContent.trim()
                if (t.isEmpty()) 0 else t.split(Regex("\\s+")).count { it.isNotBlank() }
            }
            val canUndo = remember(undoCountTick) { undoHistory.canUndo() }
            val canRedo = remember(undoCountTick) { undoHistory.canRedo() }

            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color(editColor.cardHex).let { if (editColor == VenomNoteColorTone.DEFAULT) AppleBg else it })
            ) {
                // Top Editor Action Bar
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            modifier = Modifier
                                .size(36.dp)
                                .clip(CircleShape)
                                .background(AppleSurfaceAlt)
                                .clickable {
                                    persistCurrentEditor()
                                    editorOpen = false
                                },
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                painter = painterResource(R.drawable.ic_arrow_back),
                                contentDescription = "Back",
                                tint = AppleGold,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                        Spacer(Modifier.width(8.dp))
                        // Undo & Redo
                        EditorMiniPill(
                            label = "↩",
                            enabled = canUndo,
                            onClick = {
                                undoHistory.undo(editContent)?.let {
                                    editContent = it
                                    undoCountTick++
                                }
                            }
                        )
                        Spacer(Modifier.width(4.dp))
                        EditorMiniPill(
                            label = "↪",
                            enabled = canRedo,
                            onClick = {
                                undoHistory.redo(editContent)?.let {
                                    editContent = it
                                    undoCountTick++
                                }
                            }
                        )
                    }

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        EditorMiniPill(
                            label = if (previewMode) "Edit" else "Preview",
                            active = previewMode,
                            onClick = { previewMode = !previewMode }
                        )
                        EditorMiniPill(
                            label = if (editPinned) "Pinned" else "Pin",
                            active = editPinned,
                            onClick = { editPinned = !editPinned }
                        )
                        EditorMiniPill(
                            label = if (editLocked) "Locked" else "Lock",
                            active = editLocked,
                            onClick = {
                                if (!store.hasPin()) {
                                    pinInput = ""
                                    pinError = null
                                    pinDialogMode = PinDialogMode.SET_PIN
                                } else {
                                    editLocked = !editLocked
                                    onShowMessage(if (editLocked) "Note locked" else "Note unlocked")
                                }
                            }
                        )
                        EditorMiniPill(
                            label = "Export",
                            active = true,
                            onClick = { showExportDialog = true }
                        )
                    }
                }

                // Meta strip: status, counts, folder, color, reminder
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                        .padding(horizontal = 16.dp, vertical = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "$savedStatus • $words words • ${editContent.length} chars",
                        color = AppleMuted,
                        fontSize = 11.sp
                    )
                    Text(text = "•", color = AppleDivider, fontSize = 11.sp)
                    Text(
                        text = "${editCategory.label}${if (editFolder.isNotBlank()) " / $editFolder" else ""}",
                        color = AppleGold,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.clickable { showMetaDialog = true }
                    )
                    if (editReminder != null) {
                        Text(
                            text = "⏰ ${formatReminder(editReminder!!)}",
                            color = AppleGold,
                            fontSize = 11.sp,
                            modifier = Modifier.clickable { showMetaDialog = true }
                        )
                    }
                    Text(
                        text = "Details",
                        color = AppleMuted,
                        fontSize = 11.sp,
                        textDecoration = TextDecoration.Underline,
                        modifier = Modifier.clickable { showMetaDialog = true }
                    )
                }

                HorizontalDivider(color = AppleDivider, thickness = 0.6.dp)

                // Title Field
                BasicTextField(
                    value = editTitle,
                    onValueChange = { editTitle = it },
                    textStyle = TextStyle(
                        color = AppleText,
                        fontSize = 23.sp,
                        fontWeight = FontWeight.Bold
                    ),
                    cursorBrush = SolidColor(AppleGold),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 18.dp, vertical = 14.dp),
                    decorationBox = { inner ->
                        if (editTitle.isEmpty()) {
                            Text("Title", color = AppleMuted.copy(alpha = 0.6f), fontSize = 23.sp, fontWeight = FontWeight.Bold)
                        }
                        inner()
                    }
                )

                // Main Content: Edit vs Live Markdown Preview
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = 18.dp)
                ) {
                    if (!previewMode) {
                        BasicTextField(
                            value = editContent,
                            onValueChange = { updateContentWithHistory(it) },
                            textStyle = TextStyle(
                                color = AppleText.copy(alpha = 0.94f),
                                fontSize = 15.5.sp,
                                lineHeight = 23.5.sp
                            ),
                            cursorBrush = SolidColor(AppleGold),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(560.dp),
                            decorationBox = { inner ->
                                if (editContent.isEmpty()) {
                                    Text(
                                        "Start writing or tap Mic / AI tools below...",
                                        color = AppleMuted.copy(alpha = 0.55f),
                                        fontSize = 15.5.sp
                                    )
                                }
                                inner()
                            }
                        )
                    } else {
                        MarkdownPreviewView(
                            content = editContent,
                            onToggleChecklist = { lineIdx ->
                                updateContentWithHistory(
                                    VenomNotesRuntime.toggleChecklistLine(editContent, lineIdx)
                                )
                            }
                        )
                    }
                }

                // AI Action Strip (Voice Mic + Auto-Title + Clean Format + Summarize + Venom Keyboard)
                HorizontalDivider(color = AppleDivider, thickness = 0.6.dp)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(AppleSurface)
                        .horizontalScroll(rememberScrollState())
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    ToolStripChip("Mic", AppleGold, onClick = { launchVoiceDictation() })
                    ToolStripChip("Auto-Title", AppleText, onClick = {
                        val generated = VenomNotesRuntime.autoTitleFromContent(editContent)
                        editTitle = generated
                        onShowMessage("Title updated")
                    })
                    ToolStripChip("AI Clean", AppleText, onClick = {
                        val cleaned = VenomNotesRuntime.buildFormattedExportText("", editContent)
                        updateContentWithHistory(cleaned)
                        onShowMessage("Formatted cleanly")
                    })
                    ToolStripChip("Summarize", AppleText, onClick = {
                        showSummaryDialog = VenomNotesRuntime.buildQuickSummary(editTitle, editContent)
                    })
                    ToolStripChip("Type KB", AppleGold, onClick = {
                        val res = VenomNotesRuntime.sendToVenomKeyboard(editTitle, editContent, isPaidPlan)
                        onShowMessage(if (res == com.venomai.free.keyboard.LiveTypeGateResult.ALLOWED) "Queued in Venom Keyboard" else com.venomai.free.keyboard.VenomKeyboardBridge.refusalMessage(res))
                    })
                }

                // Rich Formatting Toolbar
                HorizontalDivider(color = AppleDivider, thickness = 0.6.dp)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(AppleSurfaceAlt)
                        .horizontalScroll(rememberScrollState())
                        .padding(horizontal = 10.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    FormatKey("B", FontWeight.ExtraBold) { insertSnippet("**", "**") }
                    FormatKey("I", FontWeight.Normal, italic = true) { insertSnippet("*", "*") }
                    FormatKey("H1", FontWeight.Bold) { insertSnippet("# ", "", newline = true) }
                    FormatKey("H2", FontWeight.Bold) { insertSnippet("## ", "", newline = true) }
                    FormatKey("☐ Todo", FontWeight.Medium) { insertSnippet("- [ ] ", "", newline = true) }
                    FormatKey("• List", FontWeight.Medium) { insertSnippet("- ", "", newline = true) }
                    FormatKey("</>", FontWeight.Bold) { insertSnippet("\n```\n", "\n```\n") }
                    FormatKey("— Line", FontWeight.Medium) { insertSnippet("──────────", "\n", newline = true) }
                    FormatKey("Time", FontWeight.Medium) {
                        val stamp = SimpleDateFormat("d MMM h:mm a", Locale.getDefault()).format(Date())
                        insertSnippet("[$stamp] ", "")
                    }
                }
            }
        }

        // True Full-Screen Cinematic Intro Overlay (zIndex 50, outside scroll)
        if (showCinematicIntro) {
            VenomNotesIntroOverlay(
                onFinished = { showCinematicIntro = false }
            )
        }
    }

    // ================= DIALOGS =================

    // Export / Actions Dialog (.txt, .md, .pdf, Share, Copy, Archive, Move to Trash)
    if (showExportDialog) {
        AlertDialog(
            onDismissRequest = { showExportDialog = false },
            containerColor = AppleSurfaceAlt,
            title = { Text("Export & Note Actions", color = AppleText, fontWeight = FontWeight.Bold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        "Files save to Downloads/VenomNotes/",
                        color = AppleMuted,
                        fontSize = 12.sp
                    )
                    DialogRowAction("Save as .txt (Clean Text)") {
                        showExportDialog = false
                        exportAndSave("txt")
                    }
                    DialogRowAction("Save as .md (Markdown)") {
                        showExportDialog = false
                        exportAndSave("md")
                    }
                    DialogRowAction("Save as .pdf (Printable A4)") {
                        showExportDialog = false
                        exportAndSave("pdf")
                    }
                    DialogRowAction("Share PDF") {
                        showExportDialog = false
                        exportAndSave("pdf", shareAfter = true)
                    }
                    DialogRowAction("Share Text") {
                        showExportDialog = false
                        shareText(editTitle, VenomNotesRuntime.buildFormattedExportText(editTitle, editContent))
                    }
                    DialogRowAction("Copy Clean Text") {
                        showExportDialog = false
                        copyToClipboard("Note", VenomNotesRuntime.buildFormattedExportText(editTitle, editContent))
                    }
                    DialogRowAction(if (editArchived) "Unarchive Note" else "Archive Note") {
                        editArchived = !editArchived
                        persistCurrentEditor()
                        showExportDialog = false
                        onShowMessage(if (editArchived) "Moved to Archive" else "Unarchived")
                    }
                    if (editId != null) {
                        DialogRowAction("Move to Trash (30 days)", danger = true) {
                            store.moveToTrash(editId!!)
                            showExportDialog = false
                            editorOpen = false
                            onShowMessage("Moved to Trash")
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showExportDialog = false }) {
                    Text("Close", color = AppleGold)
                }
            }
        )
    }

    // Details Dialog: Category, Folder, Tags, Color Tint, Reminder
    if (showMetaDialog) {
        AlertDialog(
            onDismissRequest = { showMetaDialog = false },
            containerColor = AppleSurfaceAlt,
            title = { Text("Note Details", color = AppleText, fontWeight = FontWeight.Bold) },
            text = {
                Column(
                    modifier = Modifier.verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text("Category", color = AppleMuted, fontSize = 12.sp)
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        VenomNoteCategory.entries.forEach { cat ->
                            FilterMiniPill(
                                label = cat.label,
                                selected = editCategory == cat,
                                onClick = { editCategory = cat }
                            )
                        }
                    }
                    Text("Card Color", color = AppleMuted, fontSize = 12.sp)
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        VenomNoteColorTone.entries.forEach { tone ->
                            val selected = editColor == tone
                            Box(
                                modifier = Modifier
                                    .size(30.dp)
                                    .clip(CircleShape)
                                    .background(Color(tone.cardHex))
                                    .border(
                                        width = if (selected) 2.5.dp else 1.dp,
                                        color = if (selected) AppleGold else Color(tone.borderHex),
                                        shape = CircleShape
                                    )
                                    .clickable { editColor = tone }
                            )
                        }
                    }
                    OutlinedTextField(
                        value = editFolder,
                        onValueChange = { editFolder = it },
                        label = { Text("Folder (e.g. Work, Ideas)", color = AppleMuted) },
                        singleLine = true,
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = AppleGold,
                            unfocusedBorderColor = AppleDivider,
                            focusedTextColor = AppleText,
                            unfocusedTextColor = AppleText
                        ),
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = editTagsText,
                        onValueChange = { editTagsText = it },
                        label = { Text("Tags (comma separated)", color = AppleMuted) },
                        singleLine = true,
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = AppleGold,
                            unfocusedBorderColor = AppleDivider,
                            focusedTextColor = AppleText,
                            unfocusedTextColor = AppleText
                        ),
                        modifier = Modifier.fillMaxWidth()
                    )
                    Text("Reminder", color = AppleMuted, fontSize = 12.sp)
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        FilterMiniPill("7 PM", false) { editReminder = nextEveningMs() }
                        FilterMiniPill("Tmrw 9 AM", false) { editReminder = tomorrowMorningMs() }
                        FilterMiniPill("Next Week", false) { editReminder = nextWeekMs() }
                        if (editReminder != null) {
                            FilterMiniPill("Clear", true) { editReminder = null }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showMetaDialog = false }) {
                    Text("Done", color = AppleGold, fontWeight = FontWeight.Bold)
                }
            }
        )
    }

    // Quick AI Summary Dialog
    showSummaryDialog?.let { summary ->
        AlertDialog(
            onDismissRequest = { showSummaryDialog = null },
            containerColor = AppleSurfaceAlt,
            title = { Text("Quick Summary", color = AppleGold, fontWeight = FontWeight.Bold) },
            text = { Text(summary, color = AppleText, fontSize = 14.sp, lineHeight = 20.sp) },
            confirmButton = {
                TextButton(onClick = {
                    copyToClipboard("Summary", summary)
                    showSummaryDialog = null
                }) { Text("Copy", color = AppleGold, fontWeight = FontWeight.Bold) }
            },
            dismissButton = {
                TextButton(onClick = { showSummaryDialog = null }) {
                    Text("Close", color = AppleMuted)
                }
            }
        )
    }

    // Empty Trash Confirmation
    if (showEmptyTrashConfirm) {
        AlertDialog(
            onDismissRequest = { showEmptyTrashConfirm = false },
            containerColor = AppleSurfaceAlt,
            title = { Text("Empty Trash?", color = AppleDanger, fontWeight = FontWeight.Bold) },
            text = { Text("All $trashCount trashed notes will be permanently deleted.", color = AppleText) },
            confirmButton = {
                TextButton(onClick = {
                    store.emptyTrash()
                    showEmptyTrashConfirm = false
                    onShowMessage("Trash emptied")
                }) { Text("Delete All", color = AppleDanger, fontWeight = FontWeight.Bold) }
            },
            dismissButton = {
                TextButton(onClick = { showEmptyTrashConfirm = false }) {
                    Text("Cancel", color = AppleMuted)
                }
            }
        )
    }

    // PIN Lock Dialog (Set / Unlock / Manage)
    pinDialogMode?.let { mode ->
        AlertDialog(
            onDismissRequest = {
                pinDialogMode = null
                pendingUnlockAction = null
            },
            containerColor = AppleSurfaceAlt,
            title = {
                Text(
                    when (mode) {
                        PinDialogMode.SET_PIN -> "Set 4-Digit Notes PIN"
                        PinDialogMode.UNLOCK_NOTE -> "Enter PIN to Unlock"
                        PinDialogMode.MANAGE_PIN -> "Notes Lock PIN"
                    },
                    color = AppleText,
                    fontWeight = FontWeight.Bold
                )
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (mode == PinDialogMode.MANAGE_PIN) {
                        Text("Your private notes are protected by a 4-digit PIN.", color = AppleMuted, fontSize = 13.sp)
                        DialogRowAction("Remove PIN & Unlock All", danger = true) {
                            store.clearPin()
                            editLocked = false
                            pinDialogMode = null
                            onShowMessage("PIN removed & notes unlocked")
                        }
                        DialogRowAction("Change PIN") {
                            pinInput = ""
                            pinError = null
                            pinDialogMode = PinDialogMode.SET_PIN
                        }
                    } else {
                        OutlinedTextField(
                            value = pinInput,
                            onValueChange = { if (it.length <= 4 && it.all(Char::isDigit)) pinInput = it },
                            label = { Text("4-digit PIN", color = AppleMuted) },
                            singleLine = true,
                            visualTransformation = PasswordVisualTransformation(),
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedBorderColor = AppleGold,
                                unfocusedBorderColor = AppleDivider,
                                focusedTextColor = AppleText,
                                unfocusedTextColor = AppleText
                            ),
                            modifier = Modifier.fillMaxWidth()
                        )
                        pinError?.let {
                            Text(it, color = AppleDanger, fontSize = 12.sp)
                        }
                    }
                }
            },
            confirmButton = {
                if (mode != PinDialogMode.MANAGE_PIN) {
                    TextButton(onClick = {
                        when (mode) {
                            PinDialogMode.SET_PIN -> {
                                if (store.setPin(pinInput)) {
                                    pinDialogMode = null
                                    if (editorOpen) editLocked = true
                                    onShowMessage("PIN saved & note locked")
                                } else {
                                    pinError = "Enter exactly 4 digits"
                                }
                            }
                            PinDialogMode.UNLOCK_NOTE -> {
                                if (store.verifyPin(pinInput)) {
                                    val action = pendingUnlockAction
                                    pinDialogMode = null
                                    pendingUnlockAction = null
                                    action?.invoke()
                                } else {
                                    pinError = "Incorrect PIN"
                                }
                            }
                            PinDialogMode.MANAGE_PIN -> Unit
                        }
                    }) {
                        Text(if (mode == PinDialogMode.SET_PIN) "Save PIN" else "Unlock", color = AppleGold, fontWeight = FontWeight.Bold)
                    }
                }
            },
            dismissButton = {
                TextButton(onClick = {
                    pinDialogMode = null
                    pendingUnlockAction = null
                }) { Text("Close", color = AppleMuted) }
            }
        )
    }
}

@Composable
private fun NoteGridCard(
    note: VenomNoteItem,
    trashDaysLeft: Int?,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
    onPin: () -> Unit,
    onRestore: () -> Unit,
    onDeleteForever: () -> Unit
) {
    val (done, total) = remember(note.content) { note.checklistStats() }
    val bg = Color(note.colorTone.cardHex)
    val border = Color(note.colorTone.borderHex)
    val snippet = remember(note.content, note.isLocked) {
        if (note.isLocked) {
            "🔒 Locked note — enter PIN to view"
        } else {
            note.content.replace("**", "").replace("## ", "").replace("# ", "").trim()
        }
    }

    Column(
        modifier = modifier
            .clip(RoundedCornerShape(16.dp))
            .background(bg)
            .border(0.8.dp, border, RoundedCornerShape(16.dp))
            .clickable { onClick() }
            .padding(13.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = note.category.label.uppercase(),
                color = AppleGold,
                fontSize = 9.5.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = 0.7.sp
            )
            if (note.pinned && !note.isInTrash) {
                Text("PIN", color = AppleGold, fontSize = 9.sp, fontWeight = FontWeight.Bold,
                    modifier = Modifier.clickable { onPin() })
            } else if (note.isLocked) {
                Text("LOCK", color = AppleMuted, fontSize = 9.sp, fontWeight = FontWeight.Bold)
            }
        }

        Spacer(Modifier.height(6.dp))

        Text(
            text = note.normalizedTitle(),
            color = AppleText,
            fontSize = 15.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis
        )

        if (snippet.isNotBlank()) {
            Spacer(Modifier.height(5.dp))
            Text(
                text = snippet,
                color = if (note.isLocked) AppleGold.copy(alpha = 0.85f) else AppleMuted,
                fontSize = 12.5.sp,
                lineHeight = 17.sp,
                maxLines = 4,
                overflow = TextOverflow.Ellipsis
            )
        }

        if (total > 0 && !note.isLocked) {
            Spacer(Modifier.height(8.dp))
            LinearProgressIndicator(
                progress = { done.toFloat() / total.toFloat() },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(3.dp)
                    .clip(RoundedCornerShape(50)),
                color = AppleGold,
                trackColor = AppleDivider
            )
            Spacer(Modifier.height(3.dp))
            Text("$done/$total done", color = AppleMuted, fontSize = 10.sp)
        }

        Spacer(Modifier.height(10.dp))

        if (trashDaysLeft != null) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = "Restore",
                    color = AppleSuccess,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.clickable { onRestore() }
                )
                Text(
                    text = "Delete (${trashDaysLeft}d)",
                    color = AppleDanger,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.clickable { onDeleteForever() }
                )
            }
        } else {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = if (note.folder.isNotBlank()) note.folder else formatShortDate(note.updatedAtMs),
                    color = AppleMuted,
                    fontSize = 10.5.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (note.reminderAtMs != null) {
                    Text("⏰", fontSize = 10.sp)
                }
            }
        }
    }
}

@Composable
private fun MarkdownPreviewView(
    content: String,
    onToggleChecklist: (Int) -> Unit
) {
    val lines = content.split("\n")
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(bottom = 28.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        if (content.isBlank()) {
            Text("Nothing to preview yet.", color = AppleMuted, fontSize = 14.sp)
            return@Column
        }
        var inCodeBlock = false
        lines.forEachIndexed { idx, raw ->
            val trimmed = raw.trim()
            if (trimmed.startsWith("```")) {
                inCodeBlock = !inCodeBlock
                return@forEachIndexed
            }
            when {
                inCodeBlock -> {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(8.dp))
                            .background(Color(0xFF141416))
                            .padding(horizontal = 10.dp, vertical = 5.dp)
                    ) {
                        Text(raw, color = Color(0xFFE5C07B), fontFamily = FontFamily.Monospace, fontSize = 12.5.sp)
                    }
                }
                trimmed.startsWith("# ") -> {
                    Spacer(Modifier.height(4.dp))
                    Text(
                        trimmed.removePrefix("# "),
                        color = AppleText,
                        fontSize = 20.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
                trimmed.startsWith("## ") || trimmed.startsWith("▸ ") -> {
                    Spacer(Modifier.height(3.dp))
                    Text(
                        trimmed.removePrefix("## ").removePrefix("▸ "),
                        color = AppleGold,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                }
                trimmed.startsWith("- [x] ") || trimmed.startsWith("- [X] ") || trimmed.startsWith("☑ ") -> {
                    val label = trimmed.removePrefix("- [x] ").removePrefix("- [X] ").removePrefix("☑ ")
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onToggleChecklist(idx) }
                            .padding(vertical = 2.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("☑", color = AppleGold, fontSize = 17.sp)
                        Spacer(Modifier.width(8.dp))
                        Text(
                            label,
                            color = AppleMuted,
                            fontSize = 15.sp,
                            textDecoration = TextDecoration.LineThrough
                        )
                    }
                }
                trimmed.startsWith("- [ ] ") || trimmed.startsWith("☐ ") -> {
                    val label = trimmed.removePrefix("- [ ] ").removePrefix("☐ ")
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onToggleChecklist(idx) }
                            .padding(vertical = 2.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("☐", color = AppleGold, fontSize = 17.sp)
                        Spacer(Modifier.width(8.dp))
                        Text(label, color = AppleText, fontSize = 15.sp)
                    }
                }
                trimmed.startsWith("- ") || trimmed.startsWith("• ") -> {
                    Row(verticalAlignment = Alignment.Top) {
                        Text("•", color = AppleGold, fontSize = 16.sp, modifier = Modifier.padding(end = 8.dp))
                        Text(parseInlineMarkdown(trimmed.removePrefix("- ").removePrefix("• ")), fontSize = 15.sp, lineHeight = 22.sp)
                    }
                }
                trimmed.all { it == '─' || it == '━' || it == '-' } && trimmed.length >= 3 -> {
                    HorizontalDivider(color = AppleDivider, thickness = 0.8.dp, modifier = Modifier.padding(vertical = 4.dp))
                }
                trimmed.isBlank() -> Spacer(Modifier.height(4.dp))
                else -> {
                    Text(parseInlineMarkdown(raw), fontSize = 15.sp, lineHeight = 22.sp)
                }
            }
        }
    }
}

private fun parseInlineMarkdown(input: String) = buildAnnotatedString {
    var i = 0
    while (i < input.length) {
        when {
            input.startsWith("**", i) -> {
                val end = input.indexOf("**", i + 2)
                if (end > i + 2) {
                    pushStyle(SpanStyle(color = AppleText, fontWeight = FontWeight.Bold))
                    append(input.substring(i + 2, end))
                    pop()
                    i = end + 2
                } else {
                    pushStyle(SpanStyle(color = AppleText))
                    append("**")
                    pop()
                    i += 2
                }
            }
            input.startsWith("`", i) -> {
                val end = input.indexOf("`", i + 1)
                if (end > i + 1) {
                    pushStyle(SpanStyle(color = AppleGold, fontFamily = FontFamily.Monospace, background = Color(0xFF141416)))
                    append(input.substring(i + 1, end))
                    pop()
                    i = end + 1
                } else {
                    pushStyle(SpanStyle(color = AppleText))
                    append("`")
                    pop()
                    i++
                }
            }
            input.startsWith("*", i) -> {
                val end = input.indexOf("*", i + 1)
                if (end > i + 1) {
                    pushStyle(SpanStyle(color = AppleText, fontStyle = FontStyle.Italic))
                    append(input.substring(i + 1, end))
                    pop()
                    i = end + 1
                } else {
                    pushStyle(SpanStyle(color = AppleText))
                    append("*")
                    pop()
                    i++
                }
            }
            else -> {
                pushStyle(SpanStyle(color = AppleText.copy(alpha = 0.94f)))
                append(input[i])
                pop()
                i++
            }
        }
    }
}

@Composable
private fun HeaderChipButton(label: String, accent: Boolean, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(50))
            .background(if (accent) AppleGoldSoft else AppleSurfaceAlt)
            .border(0.8.dp, if (accent) AppleGold else AppleDivider, RoundedCornerShape(50))
            .clickable { onClick() }
            .padding(horizontal = 12.dp, vertical = 7.dp)
    ) {
        Text(
            text = label,
            color = if (accent) AppleGold else AppleText,
            fontSize = 11.5.sp,
            fontWeight = FontWeight.SemiBold
        )
    }
}

@Composable
private fun FilterMiniPill(label: String, selected: Boolean, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(8.dp))
            .background(if (selected) AppleGoldSoft else Color.Transparent)
            .border(0.75.dp, if (selected) AppleGold else AppleDivider, RoundedCornerShape(8.dp))
            .clickable { onClick() }
            .padding(horizontal = 10.dp, vertical = 5.dp)
    ) {
        Text(
            text = label,
            color = if (selected) AppleGold else AppleMuted,
            fontSize = 11.5.sp,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal
        )
    }
}

@Composable
private fun EditorMiniPill(
    label: String,
    active: Boolean = false,
    enabled: Boolean = true,
    onClick: () -> Unit
) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(8.dp))
            .background(if (active) AppleGold else AppleSurfaceAlt)
            .border(0.75.dp, if (active) AppleGold else AppleDivider, RoundedCornerShape(8.dp))
            .clickable(enabled = enabled) { onClick() }
            .padding(horizontal = 10.dp, vertical = 6.dp)
    ) {
        Text(
            text = label,
            color = when {
                !enabled -> AppleMuted.copy(alpha = 0.35f)
                active -> Color(0xFF141416)
                else -> AppleText
            },
            fontSize = 11.5.sp,
            fontWeight = FontWeight.SemiBold
        )
    }
}

@Composable
private fun ToolStripChip(label: String, color: Color, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(50))
            .background(AppleSurfaceAlt)
            .border(0.75.dp, AppleDivider, RoundedCornerShape(50))
            .clickable { onClick() }
            .padding(horizontal = 12.dp, vertical = 6.dp)
    ) {
        Text(text = label, color = color, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
    }
}

@Composable
private fun FormatKey(
    label: String,
    weight: FontWeight,
    italic: Boolean = false,
    onClick: () -> Unit
) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(8.dp))
            .background(AppleSurface)
            .border(0.7.dp, AppleDivider, RoundedCornerShape(8.dp))
            .clickable { onClick() }
            .padding(horizontal = 11.dp, vertical = 7.dp)
    ) {
        Text(
            text = label,
            color = AppleText,
            fontSize = 12.5.sp,
            fontWeight = weight,
            fontStyle = if (italic) FontStyle.Italic else FontStyle.Normal
        )
    }
}

@Composable
private fun DialogRowAction(label: String, danger: Boolean = false, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .background(if (danger) Color(0xFF332020) else AppleSurface)
            .border(0.7.dp, if (danger) AppleDanger.copy(alpha = 0.4f) else AppleDivider, RoundedCornerShape(10.dp))
            .clickable { onClick() }
            .padding(horizontal = 14.dp, vertical = 12.dp)
    ) {
        Text(
            text = label,
            color = if (danger) AppleDanger else AppleText,
            fontSize = 13.5.sp,
            fontWeight = FontWeight.Medium
        )
    }
}
