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
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.displayCutoutPadding
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.FloatingActionButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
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
import com.venomai.free.keyboard.LiveTypeGateResult
import com.venomai.free.keyboard.VenomKeyboardBridge
import com.venomai.free.ui.theme.VenomColors
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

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

private fun categoryIconRes(cat: VenomNoteCategory): Int = when (cat) {
    VenomNoteCategory.NOTE -> R.drawable.ic_document
    VenomNoteCategory.PROMPT -> R.drawable.ic_bolt
    VenomNoteCategory.IDEA -> R.drawable.ic_spark
    VenomNoteCategory.TODO -> R.drawable.ic_check
    VenomNoteCategory.MEETING -> R.drawable.ic_chat
    VenomNoteCategory.CODE -> R.drawable.ic_layers
}

private fun categoryTintColor(tone: VenomNoteColorTone): Color = when (tone) {
    VenomNoteColorTone.DEFAULT -> Color.Transparent
    VenomNoteColorTone.AMBER -> VenomColors.AmberAccent
    VenomNoteColorTone.SLATE -> VenomColors.CyanAccent
    VenomNoteColorTone.SAGE -> VenomColors.EmeraldAccent
    VenomNoteColorTone.ROSE -> VenomColors.CrimsonAccent
    VenomNoteColorTone.NAVY -> VenomColors.VioletAccent
}

private enum class PinDialogMode {
    SET_PIN, UNLOCK_NOTE, MANAGE_PIN
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
fun VenomNotesScreen(
    isPaidPlan: Boolean,
    onShowMessage: (String) -> Unit,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val store = remember { VenomNotesRuntime.store(context) }
    val allNotes by store.notesFlow.collectAsState()
    val focusManager = LocalFocusManager.current
    val keyboardController = LocalSoftwareKeyboardController.current
    val density = LocalDensity.current
    val isImeVisible = WindowInsets.ime.getBottom(density) > 0
    val coroutineScope = rememberCoroutineScope()
    val bodyBringIntoView = remember { BringIntoViewRequester() }
    val searchFocusRequester = remember { FocusRequester() }

    // UI state (preserves all existing logic)
    var showCinematicIntro by remember { mutableStateOf(!VenomNotesIntroPrefs.hasSeenIntro(context)) }
    var searchExpanded by remember { mutableStateOf(false) }
    var searchQuery by remember { mutableStateOf("") }
    var activeTab by remember { mutableStateOf(NotesTabFilter.ALL) }
    var activeCategoryFilter by remember { mutableStateOf<VenomNoteCategory?>(null) }
    var isGridView by remember { mutableStateOf(true) }
    var showListMenu by remember { mutableStateOf(false) }

    // Editor state
    var editorOpen by remember { mutableStateOf(false) }
    var showEditorMenu by remember { mutableStateOf(false) }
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

    // Sheets & Dialog states
    var showExportSheet by remember { mutableStateOf(false) }
    var showMetaSheet by remember { mutableStateOf(false) }
    var showTypePickerSheet by remember { mutableStateOf(false) }
    var showEmptyTrashConfirm by remember { mutableStateOf(false) }
    var showSummaryDialog by remember { mutableStateOf<String?>(null) }

    // PIN lock state
    var pinDialogMode by remember { mutableStateOf<PinDialogMode?>(null) }
    var pendingUnlockAction by remember { mutableStateOf<(() -> Unit)?>(null) }
    var pinInput by remember { mutableStateOf("") }
    var pinError by remember { mutableStateOf<String?>(null) }

    val primaryAccent = VenomColors.VioletAccent
    val secondaryAccent = VenomColors.CyanAccent

    // Voice-to-Note speech recognizer launcher (unchanged logic)
    val speechLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            val matches = result.data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)
            val spoken = matches?.firstOrNull()?.trim().orEmpty()
            if (spoken.isNotBlank()) {
                val updated = if (editContent.isBlank()) spoken else "$editContent\n$spoken"
                undoHistory.record(editContent, updated)
                editContent = updated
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
                putExtra(RecognizerIntent.EXTRA_PROMPT, "Listening — Notes Studio is ready...")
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

    // Auto-save every keystroke with 350ms debounce (unchanged logic)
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

    LaunchedEffect(searchExpanded) {
        if (searchExpanded) {
            delay(80L)
            runCatching { searchFocusRequester.requestFocus() }
        }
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

    // Unified single-step back handler — used by BOTH top bar arrow and Android system Back!
    fun handleEditorBack() {
        when {
            isImeVisible -> {
                focusManager.clearFocus()
                keyboardController?.hide()
            }
            showEditorMenu -> showEditorMenu = false
            showExportSheet -> showExportSheet = false
            showMetaSheet -> showMetaSheet = false
            showTypePickerSheet -> showTypePickerSheet = false
            showSummaryDialog != null -> showSummaryDialog = null
            pinDialogMode != null -> {
                pinDialogMode = null
                pendingUnlockAction = null
            }
            previewMode -> previewMode = false
            else -> {
                persistCurrentEditor()
                editorOpen = false
            }
        }
    }

    fun handleListBack() {
        when {
            showListMenu -> showListMenu = false
            showEmptyTrashConfirm -> showEmptyTrashConfirm = false
            pinDialogMode != null -> {
                pinDialogMode = null
                pendingUnlockAction = null
            }
            isImeVisible -> {
                focusManager.clearFocus()
                keyboardController?.hide()
            }
            searchExpanded || searchQuery.isNotEmpty() -> {
                focusManager.clearFocus()
                keyboardController?.hide()
                searchQuery = ""
                searchExpanded = false
            }
            activeTab != NotesTabFilter.ALL || activeCategoryFilter != null -> {
                activeTab = NotesTabFilter.ALL
                activeCategoryFilter = null
            }
            else -> onBack()
        }
    }

    BackHandler(enabled = !showCinematicIntro) {
        if (editorOpen) handleEditorBack() else handleListBack()
    }

    // Filtered list (unchanged logic)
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

    // Root edge-to-edge container with Venom theme gradient
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    listOf(
                        VenomColors.DeepSpace,
                        VenomColors.MidnightSurface,
                        VenomColors.DeepSpace
                    )
                )
            )
    ) {
        if (!editorOpen) {
            // ================= NOTES LIST SCREEN =================
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .statusBarsPadding()
                    .displayCutoutPadding()
            ) {
                // Ultra-clean Top Bar (24dp icons, 48dp touch targets, zero cramped text pills)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 8.dp, end = 8.dp, top = 6.dp, bottom = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(
                        onClick = { handleListBack() },
                        modifier = Modifier.size(48.dp)
                    ) {
                        Icon(
                            painter = painterResource(R.drawable.ic_arrow_back),
                            contentDescription = "Back",
                            tint = VenomColors.TextPrimary,
                            modifier = Modifier.size(24.dp)
                        )
                    }

                    Spacer(Modifier.width(4.dp))

                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Notes",
                            style = MaterialTheme.typography.headlineMedium,
                            color = VenomColors.TextPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = "Local Offline Vault • $activeCount notes",
                            style = MaterialTheme.typography.labelSmall,
                            color = VenomColors.TextSecondary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }

                    // Search toggle icon
                    IconButton(
                        onClick = {
                            if (searchExpanded) {
                                focusManager.clearFocus()
                                keyboardController?.hide()
                                searchQuery = ""
                                searchExpanded = false
                            } else {
                                searchExpanded = true
                            }
                        },
                        modifier = Modifier
                            .size(48.dp)
                            .semantics { contentDescription = "Toggle search" }
                    ) {
                        SearchVectorIcon(
                            tint = if (searchExpanded || searchQuery.isNotEmpty()) secondaryAccent else VenomColors.TextPrimary,
                            modifier = Modifier.size(22.dp)
                        )
                    }

                    // Grid / List toggle icon
                    IconButton(
                        onClick = { isGridView = !isGridView },
                        modifier = Modifier.size(48.dp)
                    ) {
                        Icon(
                            painter = painterResource(R.drawable.ic_layers),
                            contentDescription = if (isGridView) "Switch to list view" else "Switch to grid view",
                            tint = if (isGridView) primaryAccent else VenomColors.TextPrimary,
                            modifier = Modifier.size(22.dp)
                        )
                    }

                    // Overflow menu ("⋮": Intro, Lock Vault)
                    Box {
                        IconButton(
                            onClick = { showListMenu = true },
                            modifier = Modifier.size(48.dp)
                        ) {
                            Icon(
                                painter = painterResource(R.drawable.ic_menu),
                                contentDescription = "More options",
                                tint = VenomColors.TextPrimary,
                                modifier = Modifier.size(24.dp)
                            )
                        }
                        DropdownMenu(
                            expanded = showListMenu,
                            onDismissRequest = { showListMenu = false },
                            containerColor = VenomColors.MidnightSurface
                        ) {
                            DropdownMenuItem(
                                text = { Text("Play Intro", color = VenomColors.TextPrimary) },
                                leadingIcon = {
                                    Icon(
                                        painter = painterResource(R.drawable.ic_spark),
                                        contentDescription = null,
                                        tint = secondaryAccent,
                                        modifier = Modifier.size(20.dp)
                                    )
                                },
                                onClick = {
                                    showListMenu = false
                                    showCinematicIntro = true
                                }
                            )
                            DropdownMenuItem(
                                text = {
                                    Text(
                                        if (store.hasPin()) "Manage Vault PIN" else "Set Vault PIN Lock",
                                        color = VenomColors.TextPrimary
                                    )
                                },
                                leadingIcon = {
                                    Icon(
                                        painter = painterResource(R.drawable.ic_shield),
                                        contentDescription = null,
                                        tint = primaryAccent,
                                        modifier = Modifier.size(20.dp)
                                    )
                                },
                                onClick = {
                                    showListMenu = false
                                    pinInput = ""
                                    pinError = null
                                    pinDialogMode = if (store.hasPin()) {
                                        pendingUnlockAction = {
                                            pinInput = ""
                                            pinError = null
                                            pinDialogMode = PinDialogMode.MANAGE_PIN
                                        }
                                        PinDialogMode.UNLOCK_NOTE
                                    } else {
                                        PinDialogMode.SET_PIN
                                    }
                                }
                            )
                        }
                    }
                }

                // Expandable Glass Search Bar
                AnimatedVisibility(
                    visible = searchExpanded || searchQuery.isNotEmpty(),
                    enter = fadeIn(tween(180)) + expandVertically(tween(200)),
                    exit = fadeOut(tween(150)) + shrinkVertically(tween(180))
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 6.dp)
                            .heightIn(min = 50.dp)
                            .clip(RoundedCornerShape(16.dp))
                            .background(VenomColors.GlassFillStrong)
                            .border(1.dp, VenomColors.GlassBorderSubtle, RoundedCornerShape(16.dp))
                            .padding(start = 14.dp, end = 4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        SearchVectorIcon(tint = VenomColors.TextSecondary, modifier = Modifier.size(20.dp))
                        Spacer(Modifier.width(10.dp))
                        Box(modifier = Modifier.weight(1f)) {
                            if (searchQuery.isEmpty()) {
                                Text(
                                    text = "Search notes, folders, tags…",
                                    style = MaterialTheme.typography.bodyLarge,
                                    color = VenomColors.TextMuted,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            BasicTextField(
                                value = searchQuery,
                                onValueChange = { searchQuery = it },
                                singleLine = true,
                                textStyle = MaterialTheme.typography.bodyLarge.copy(color = VenomColors.TextPrimary),
                                cursorBrush = SolidColor(primaryAccent),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .focusRequester(searchFocusRequester)
                            )
                        }
                        if (searchQuery.isNotEmpty()) {
                            IconButton(
                                onClick = { searchQuery = "" },
                                modifier = Modifier.size(48.dp)
                            ) {
                                Icon(
                                    painter = painterResource(R.drawable.ic_close),
                                    contentDescription = "Clear search",
                                    tint = VenomColors.TextSecondary,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                        }
                    }
                }

                Spacer(Modifier.height(6.dp))

                // Level 1 Filter Row: All / Pinned / Archive / Trash (LazyRow + fade edge)
                FadingEdgeRow {
                    val tabItems = listOf(
                        NotesTabFilter.ALL to "All ($activeCount)",
                        NotesTabFilter.PINNED to "Pinned ($pinnedCount)",
                        NotesTabFilter.ARCHIVE to "Archive ($archiveCount)",
                        NotesTabFilter.TRASH to "Trash ($trashCount)"
                    )
                    LazyRow(
                        contentPadding = PaddingValues(start = 16.dp, end = 28.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        items(tabItems, key = { it.first.name }) { (tab, label) ->
                            val selected = activeTab == tab
                            Box(
                                modifier = Modifier
                                    .heightIn(min = 38.dp)
                                    .clip(RoundedCornerShape(50))
                                    .background(if (selected) primaryAccent else VenomColors.GlassFill)
                                    .border(
                                        width = 1.dp,
                                        color = if (selected) primaryAccent else VenomColors.GlassBorderSubtle,
                                        shape = RoundedCornerShape(50)
                                    )
                                    .clickable { activeTab = tab }
                                    .padding(horizontal = 14.dp, vertical = 8.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = label,
                                    style = MaterialTheme.typography.labelLarge,
                                    color = if (selected) VenomColors.onAccent(primaryAccent) else VenomColors.TextPrimary,
                                    maxLines = 1
                                )
                            }
                        }
                    }
                }

                Spacer(Modifier.height(8.dp))

                // Level 2 Type Chips Row (with crisp icons + fade edge)
                FadingEdgeRow {
                    LazyRow(
                        contentPadding = PaddingValues(start = 16.dp, end = 28.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        item(key = "ALL_TYPES") {
                            TypeChip(
                                label = "All Types",
                                iconRes = R.drawable.ic_layers,
                                selected = activeCategoryFilter == null,
                                onClick = { activeCategoryFilter = null }
                            )
                        }
                        items(VenomNoteCategory.entries, key = { it.name }) { cat ->
                            TypeChip(
                                label = cat.label,
                                iconRes = categoryIconRes(cat),
                                selected = activeCategoryFilter == cat,
                                onClick = {
                                    activeCategoryFilter = if (activeCategoryFilter == cat) null else cat
                                }
                            )
                        }
                    }
                }

                Spacer(Modifier.height(10.dp))
                HorizontalDivider(color = VenomColors.GlassBorderSubtle, thickness = 0.75.dp)

                // Trash Warning Banner
                if (activeTab == NotesTabFilter.TRASH && trashCount > 0) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(VenomColors.CrimsonAccent.copy(alpha = 0.12f))
                            .padding(horizontal = 16.dp, vertical = 10.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Items auto-delete after 30 days",
                            style = MaterialTheme.typography.bodyMedium,
                            color = VenomColors.CrimsonAccent
                        )
                        Text(
                            text = "Empty Trash",
                            style = MaterialTheme.typography.labelLarge,
                            color = VenomColors.CrimsonAccent,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .clickable { showEmptyTrashConfirm = true }
                                .padding(horizontal = 8.dp, vertical = 4.dp)
                        )
                    }
                }

                // Empty State OR Notes Grid / List
                if (filteredNotes.isEmpty()) {
                    EmptyNotesOrbState(
                        activeTab = activeTab,
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth()
                            .navigationBarsPadding()
                    )
                } else {
                    val initialNotesScroll = remember {
                        com.venomai.free.ui.screens.SectionScrollRegistry.getLazyState("venom_notes_list")
                    }
                    val notesListState = androidx.compose.foundation.lazy.rememberLazyListState(
                        initialFirstVisibleItemIndex = initialNotesScroll.first,
                        initialFirstVisibleItemScrollOffset = initialNotesScroll.second
                    )
                    androidx.compose.runtime.DisposableEffect(Unit) {
                        onDispose {
                            com.venomai.free.ui.screens.SectionScrollRegistry.putLazyState(
                                "venom_notes_list",
                                notesListState.firstVisibleItemIndex,
                                notesListState.firstVisibleItemScrollOffset
                            )
                        }
                    }
                    LazyColumn(
                        state = notesListState,
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth()
                            .imePadding(),
                        contentPadding = PaddingValues(
                            start = 16.dp,
                            end = 16.dp,
                            top = 14.dp,
                            bottom = 112.dp
                        ),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        if (isGridView) {
                            val rows = filteredNotes.chunked(2)
                            items(rows, key = { pair -> pair.joinToString("-") { it.id } }) { pair ->
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .animateItem(),
                                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                                ) {
                                    pair.forEach { note ->
                                        NoteGlassCard(
                                            note = note,
                                            compact = true,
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
                                            onTogglePin = { store.togglePin(note.id) },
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
                                    if (pair.size == 1) Spacer(Modifier.weight(1f))
                                }
                            }
                        } else {
                            items(filteredNotes, key = { it.id }) { note ->
                                NoteGlassCard(
                                    note = note,
                                    compact = false,
                                    trashDaysLeft = if (note.isInTrash) store.trashDaysRemaining(note) else null,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .animateItem(),
                                    onClick = {
                                        if (note.isInTrash) {
                                            store.restoreFromTrash(note.id)
                                            onShowMessage("Note restored")
                                        } else {
                                            openExistingNote(note)
                                        }
                                    },
                                    onTogglePin = { store.togglePin(note.id) },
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
                        }
                    }
                }
            }

            // Floating Accent FAB positioned safely ABOVE navigation bar inset
            if (activeTab != NotesTabFilter.TRASH) {
                FloatingActionButton(
                    onClick = { openNewNote() },
                    containerColor = primaryAccent,
                    contentColor = VenomColors.onAccent(primaryAccent),
                    shape = CircleShape,
                    elevation = FloatingActionButtonDefaults.elevation(defaultElevation = 8.dp),
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .navigationBarsPadding()
                        .padding(end = 20.dp, bottom = 20.dp)
                        .size(58.dp)
                ) {
                    Icon(
                        painter = painterResource(R.drawable.ic_add),
                        contentDescription = "New note",
                        modifier = Modifier.size(26.dp)
                    )
                }
            }
        } else {
            // ================= NOTE EDITOR SCREEN =================
            val words = remember(editContent) {
                val t = editContent.trim()
                if (t.isEmpty()) 0 else t.split(Regex("\\s+")).count { it.isNotBlank() }
            }
            val canUndo = remember(undoCountTick) { undoHistory.canUndo() }
            val canRedo = remember(undoCountTick) { undoHistory.canRedo() }
            val noteTint = categoryTintColor(editColor)

            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        if (noteTint == Color.Transparent) {
                            VenomColors.DeepSpace
                        } else {
                            noteTint.copy(alpha = 0.08f)
                        }
                    )
                    .statusBarsPadding()
                    .displayCutoutPadding()
                    .navigationBarsPadding()
                    .imePadding()
            ) {
                // Clean Editor Top Bar: Back, Undo, Redo | Preview, Export/Share, Overflow "⋮"
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 4.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(
                        onClick = { handleEditorBack() },
                        modifier = Modifier.size(48.dp)
                    ) {
                        Icon(
                            painter = painterResource(R.drawable.ic_arrow_back),
                            contentDescription = "Back to notes",
                            tint = VenomColors.TextPrimary,
                            modifier = Modifier.size(24.dp)
                        )
                    }

                    IconButton(
                        onClick = {
                            undoHistory.undo(editContent)?.let {
                                editContent = it
                                undoCountTick++
                            }
                        },
                        enabled = canUndo,
                        modifier = Modifier.size(48.dp)
                    ) {
                        Icon(
                            painter = painterResource(R.drawable.ic_history),
                            contentDescription = "Undo",
                            tint = if (canUndo) VenomColors.TextPrimary else VenomColors.TextMuted.copy(alpha = 0.35f),
                            modifier = Modifier.size(22.dp)
                        )
                    }

                    IconButton(
                        onClick = {
                            undoHistory.redo(editContent)?.let {
                                editContent = it
                                undoCountTick++
                            }
                        },
                        enabled = canRedo,
                        modifier = Modifier.size(48.dp)
                    ) {
                        Icon(
                            painter = painterResource(R.drawable.ic_history),
                            contentDescription = "Redo",
                            tint = if (canRedo) VenomColors.TextPrimary else VenomColors.TextMuted.copy(alpha = 0.35f),
                            modifier = Modifier
                                .size(22.dp)
                                .graphicsLayer { scaleX = -1f }
                        )
                    }

                    Spacer(Modifier.weight(1f))

                    IconButton(
                        onClick = { previewMode = !previewMode },
                        modifier = Modifier.size(48.dp)
                    ) {
                        Icon(
                            painter = painterResource(
                                if (previewMode) R.drawable.ic_eye_off else R.drawable.ic_eye
                            ),
                            contentDescription = if (previewMode) "Switch to edit mode" else "Preview markdown",
                            tint = if (previewMode) secondaryAccent else VenomColors.TextPrimary,
                            modifier = Modifier.size(24.dp)
                        )
                    }

                    IconButton(
                        onClick = { showExportSheet = true },
                        modifier = Modifier.size(48.dp)
                    ) {
                        Icon(
                            painter = painterResource(R.drawable.ic_share),
                            contentDescription = "Export and share",
                            tint = VenomColors.TextPrimary,
                            modifier = Modifier.size(22.dp)
                        )
                    }

                    // Overflow "⋮" menu for Pin, Lock, Details, Type, Archive, Delete
                    Box {
                        IconButton(
                            onClick = { showEditorMenu = true },
                            modifier = Modifier.size(48.dp)
                        ) {
                            Icon(
                                painter = painterResource(R.drawable.ic_menu),
                                contentDescription = "More note actions",
                                tint = VenomColors.TextPrimary,
                                modifier = Modifier.size(24.dp)
                            )
                        }
                        DropdownMenu(
                            expanded = showEditorMenu,
                            onDismissRequest = { showEditorMenu = false },
                            containerColor = VenomColors.MidnightSurface
                        ) {
                            DropdownMenuItem(
                                text = { Text(if (editPinned) "Unpin Note" else "Pin Note", color = VenomColors.TextPrimary) },
                                leadingIcon = {
                                    Icon(painterResource(R.drawable.ic_bolt), null, tint = if (editPinned) primaryAccent else VenomColors.TextSecondary, modifier = Modifier.size(20.dp))
                                },
                                onClick = {
                                    showEditorMenu = false
                                    editPinned = !editPinned
                                }
                            )
                            DropdownMenuItem(
                                text = { Text(if (editLocked) "Unlock Note" else "Lock Note", color = VenomColors.TextPrimary) },
                                leadingIcon = {
                                    Icon(painterResource(R.drawable.ic_shield), null, tint = if (editLocked) secondaryAccent else VenomColors.TextSecondary, modifier = Modifier.size(20.dp))
                                },
                                onClick = {
                                    showEditorMenu = false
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
                            DropdownMenuItem(
                                text = { Text("Change Type", color = VenomColors.TextPrimary) },
                                leadingIcon = {
                                    Icon(painterResource(categoryIconRes(editCategory)), null, tint = VenomColors.TextSecondary, modifier = Modifier.size(20.dp))
                                },
                                onClick = {
                                    showEditorMenu = false
                                    showTypePickerSheet = true
                                }
                            )
                            DropdownMenuItem(
                                text = { Text("Details & Folder", color = VenomColors.TextPrimary) },
                                leadingIcon = {
                                    Icon(painterResource(R.drawable.ic_info), null, tint = VenomColors.TextSecondary, modifier = Modifier.size(20.dp))
                                },
                                onClick = {
                                    showEditorMenu = false
                                    showMetaSheet = true
                                }
                            )
                            DropdownMenuItem(
                                text = { Text(if (editArchived) "Unarchive Note" else "Archive Note", color = VenomColors.TextPrimary) },
                                leadingIcon = {
                                    Icon(painterResource(R.drawable.ic_layers), null, tint = VenomColors.TextSecondary, modifier = Modifier.size(20.dp))
                                },
                                onClick = {
                                    showEditorMenu = false
                                    editArchived = !editArchived
                                    persistCurrentEditor()
                                    onShowMessage(if (editArchived) "Moved to Archive" else "Unarchived")
                                }
                            )
                            editId?.let { targetNoteId ->
                                DropdownMenuItem(
                                    text = { Text("Move to Trash", color = VenomColors.CrimsonAccent) },
                                    leadingIcon = {
                                        Icon(painterResource(R.drawable.ic_trash), null, tint = VenomColors.CrimsonAccent, modifier = Modifier.size(20.dp))
                                    },
                                    onClick = {
                                        showEditorMenu = false
                                        store.moveToTrash(targetNoteId)
                                        editorOpen = false
                                        onShowMessage("Moved to Trash")
                                    }
                                )
                            }
                        }
                    }
                }

                // Subtle Metadata Line
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = "$savedStatus • $words words • ${editContent.length} chars",
                        style = MaterialTheme.typography.labelSmall,
                        color = VenomColors.TextMuted,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    Row(
                        modifier = Modifier
                            .clip(RoundedCornerShape(50))
                            .background(VenomColors.GlassFill)
                            .border(0.75.dp, VenomColors.GlassBorderSubtle, RoundedCornerShape(50))
                            .clickable { showTypePickerSheet = true }
                            .padding(horizontal = 10.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            painter = painterResource(categoryIconRes(editCategory)),
                            contentDescription = "Note type",
                            tint = secondaryAccent,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(Modifier.width(4.dp))
                        Text(
                            text = editCategory.label,
                            style = MaterialTheme.typography.labelSmall,
                            color = VenomColors.TextPrimary
                        )
                    }
                    Icon(
                        painter = painterResource(R.drawable.ic_info),
                        contentDescription = "Note details",
                        tint = VenomColors.TextSecondary,
                        modifier = Modifier
                            .size(20.dp)
                            .clickable { showMetaSheet = true }
                    )
                }

                HorizontalDivider(color = VenomColors.GlassBorderSubtle, thickness = 0.75.dp)

                // Writing Area (Scrollable, cursor stays visible above keyboard)
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = 20.dp, vertical = 14.dp)
                ) {
                    BasicTextField(
                        value = editTitle,
                        onValueChange = { editTitle = it },
                        textStyle = MaterialTheme.typography.headlineMedium.copy(
                            color = VenomColors.TextPrimary,
                            fontSize = 23.sp,
                            fontWeight = FontWeight.SemiBold
                        ),
                        cursorBrush = SolidColor(primaryAccent),
                        modifier = Modifier.fillMaxWidth(),
                        decorationBox = { inner ->
                            if (editTitle.isEmpty()) {
                                Text(
                                    text = "Title",
                                    style = MaterialTheme.typography.headlineMedium.copy(fontSize = 23.sp),
                                    color = VenomColors.TextMuted.copy(alpha = 0.65f)
                                )
                            }
                            inner()
                        }
                    )

                    Spacer(Modifier.height(14.dp))

                    AnimatedContent(
                        targetState = previewMode,
                        transitionSpec = { fadeIn(tween(180)) togetherWith fadeOut(tween(150)) },
                        label = "editor_preview_crossfade"
                    ) { isPreview ->
                        if (!isPreview) {
                            BasicTextField(
                                value = editContent,
                                onValueChange = {
                                    updateContentWithHistory(it)
                                    coroutineScope.launch {
                                        runCatching { bodyBringIntoView.bringIntoView() }
                                    }
                                },
                                textStyle = MaterialTheme.typography.bodyLarge.copy(
                                    color = VenomColors.TextPrimary,
                                    fontSize = 16.sp,
                                    lineHeight = 24.sp
                                ),
                                cursorBrush = SolidColor(primaryAccent),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 360.dp)
                                    .bringIntoViewRequester(bodyBringIntoView),
                                decorationBox = { inner ->
                                    if (editContent.isEmpty()) {
                                        Text(
                                            text = "Start writing or use AI tools below…",
                                            style = MaterialTheme.typography.bodyLarge.copy(fontSize = 16.sp),
                                            color = VenomColors.TextMuted.copy(alpha = 0.6f)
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
                }

                // Single Docked Bottom Glass Container (AI Strip + Formatting Toolbar)
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(VenomColors.MidnightSurface)
                ) {
                    HorizontalDivider(color = VenomColors.GlassBorderSubtle, thickness = 0.8.dp)

                    // Row 1: AI Tools Strip (Mic, Auto-Title, AI Clean, Summarize, Type KB)
                    FadingEdgeRow(fadeColor = VenomColors.MidnightSurface) {
                        LazyRow(
                            contentPadding = PaddingValues(start = 12.dp, end = 28.dp, top = 6.dp, bottom = 6.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            item {
                                AiToolChip("Mic", R.drawable.ic_mic, secondaryAccent) { launchVoiceDictation() }
                            }
                            item {
                                AiToolChip("Auto-Title", R.drawable.ic_spark, primaryAccent) {
                                    editTitle = VenomNotesRuntime.autoTitleFromContent(editContent)
                                    onShowMessage("Title updated")
                                }
                            }
                            item {
                                AiToolChip("AI Clean", R.drawable.ic_spark, VenomColors.TextPrimary) {
                                    val cleaned = VenomNotesRuntime.buildFormattedExportText("", editContent)
                                    updateContentWithHistory(cleaned)
                                    onShowMessage("Formatted cleanly")
                                }
                            }
                            item {
                                AiToolChip("Summarize", R.drawable.ic_document, VenomColors.TextPrimary) {
                                    showSummaryDialog = VenomNotesRuntime.buildQuickSummary(editTitle, editContent)
                                }
                            }
                            item {
                                AiToolChip("Type KB", R.drawable.ic_bolt, secondaryAccent) {
                                    val res = VenomNotesRuntime.sendToVenomKeyboard(editTitle, editContent, isPaidPlan)
                                    onShowMessage(
                                        if (res == LiveTypeGateResult.ALLOWED) {
                                            "Queued in Venom Keyboard"
                                        } else {
                                            VenomKeyboardBridge.refusalMessage(res)
                                        }
                                    )
                                }
                            }
                        }
                    }

                    HorizontalDivider(color = VenomColors.GlassBorderSubtle.copy(alpha = 0.5f), thickness = 0.5.dp)

                    // Row 2: Rich Formatting Toolbar (48dp touch targets)
                    FadingEdgeRow(fadeColor = VenomColors.MidnightSurface) {
                        LazyRow(
                            contentPadding = PaddingValues(start = 10.dp, end = 28.dp, top = 4.dp, bottom = 6.dp),
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            item { FormatKeyButton("B", "Bold", FontWeight.ExtraBold) { insertSnippet("**", "**") } }
                            item { FormatKeyButton("I", "Italic", FontWeight.Normal, italic = true) { insertSnippet("*", "*") } }
                            item { FormatKeyButton("H1", "Heading 1", FontWeight.Bold) { insertSnippet("# ", "", newline = true) } }
                            item { FormatKeyButton("H2", "Heading 2", FontWeight.Bold) { insertSnippet("## ", "", newline = true) } }
                            item { FormatKeyButton("Todo", "Checklist item", FontWeight.Medium) { insertSnippet("- [ ] ", "", newline = true) } }
                            item { FormatKeyButton("• List", "Bullet list", FontWeight.Medium) { insertSnippet("- ", "", newline = true) } }
                            item { FormatKeyButton("</>", "Code block", FontWeight.Bold) { insertSnippet("\n```\n", "\n```\n") } }
                            item { FormatKeyButton("Line", "Divider line", FontWeight.Medium) { insertSnippet("──────────", "\n", newline = true) } }
                            item {
                                FormatKeyButton("Time", "Insert timestamp", FontWeight.Medium) {
                                    val stamp = SimpleDateFormat("d MMM h:mm a", Locale.getDefault()).format(Date())
                                    insertSnippet("[$stamp] ", "")
                                }
                            }
                        }
                    }
                }
            }
        }

        // Full-Screen Cinematic Intro Overlay (zIndex 50, outside scroll container)
        if (showCinematicIntro) {
            VenomNotesIntroOverlay(
                onFinished = { showCinematicIntro = false }
            )
        }
    }

    // ================= MODAL BOTTOM SHEETS (Glass style + safe insets) =================

    // Export / Share Bottom Sheet
    if (showExportSheet) {
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ModalBottomSheet(
            onDismissRequest = { showExportSheet = false },
            sheetState = sheetState,
            containerColor = VenomColors.MidnightSurface,
            contentColor = VenomColors.TextPrimary
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(horizontal = 20.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text("Export & Share", style = MaterialTheme.typography.headlineSmall, color = VenomColors.TextPrimary)
                Text("Saves directly to Downloads/VenomNotes/", style = MaterialTheme.typography.bodyMedium, color = VenomColors.TextSecondary)
                Spacer(Modifier.height(4.dp))
                SheetActionRow(R.drawable.ic_download, "Save as .txt", "Clean plain text formatting") {
                    showExportSheet = false; exportAndSave("txt")
                }
                SheetActionRow(R.drawable.ic_document, "Save as .md", "Markdown with headings & checklists") {
                    showExportSheet = false; exportAndSave("md")
                }
                SheetActionRow(R.drawable.ic_download, "Save as .pdf", "Printable A4 document") {
                    showExportSheet = false; exportAndSave("pdf")
                }
                SheetActionRow(R.drawable.ic_share, "Share PDF", "Export and share via any app") {
                    showExportSheet = false; exportAndSave("pdf", shareAfter = true)
                }
                SheetActionRow(R.drawable.ic_share, "Share Text", "Share clean formatted note text") {
                    showExportSheet = false
                    shareText(editTitle, VenomNotesRuntime.buildFormattedExportText(editTitle, editContent))
                }
                SheetActionRow(R.drawable.ic_copy, "Copy Clean Text", "Copy formatted note to clipboard") {
                    showExportSheet = false
                    copyToClipboard("Note", VenomNotesRuntime.buildFormattedExportText(editTitle, editContent))
                }
                Spacer(Modifier.height(12.dp))
            }
        }
    }

    // Type Picker Bottom Sheet
    if (showTypePickerSheet) {
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ModalBottomSheet(
            onDismissRequest = { showTypePickerSheet = false },
            sheetState = sheetState,
            containerColor = VenomColors.MidnightSurface,
            contentColor = VenomColors.TextPrimary
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(horizontal = 20.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text("Select Note Type", style = MaterialTheme.typography.headlineSmall, color = VenomColors.TextPrimary)
                Spacer(Modifier.height(4.dp))
                VenomNoteCategory.entries.forEach { cat ->
                    SheetActionRow(
                        iconRes = categoryIconRes(cat),
                        title = cat.label,
                        subtitle = if (editCategory == cat) "Selected" else "Tap to switch",
                        accent = if (editCategory == cat) primaryAccent else VenomColors.TextSecondary
                    ) {
                        editCategory = cat
                        showTypePickerSheet = false
                    }
                }
                Spacer(Modifier.height(12.dp))
            }
        }
    }

    // Details / Folder / Tags / Color / Reminder Bottom Sheet
    if (showMetaSheet) {
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ModalBottomSheet(
            onDismissRequest = { showMetaSheet = false },
            sheetState = sheetState,
            containerColor = VenomColors.MidnightSurface,
            contentColor = VenomColors.TextPrimary
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 20.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text("Note Details", style = MaterialTheme.typography.headlineSmall, color = VenomColors.TextPrimary)

                Text("Accent Tone", style = MaterialTheme.typography.labelLarge, color = VenomColors.TextSecondary)
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    VenomNoteColorTone.entries.forEach { tone ->
                        val dotColor = if (tone == VenomNoteColorTone.DEFAULT) VenomColors.GlassFillStrong else categoryTintColor(tone)
                        val selected = editColor == tone
                        Box(
                            modifier = Modifier
                                .size(36.dp)
                                .clip(CircleShape)
                                .background(dotColor)
                                .border(
                                    width = if (selected) 2.5.dp else 1.dp,
                                    color = if (selected) primaryAccent else VenomColors.GlassBorderSubtle,
                                    shape = CircleShape
                                )
                                .clickable { editColor = tone }
                        )
                    }
                }

                OutlinedTextField(
                    value = editFolder,
                    onValueChange = { editFolder = it },
                    label = { Text("Folder (e.g. Work, Ideas)") },
                    singleLine = true,
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = primaryAccent,
                        unfocusedBorderColor = VenomColors.GlassBorderSubtle,
                        focusedTextColor = VenomColors.TextPrimary,
                        unfocusedTextColor = VenomColors.TextPrimary
                    ),
                    modifier = Modifier.fillMaxWidth()
                )

                OutlinedTextField(
                    value = editTagsText,
                    onValueChange = { editTagsText = it },
                    label = { Text("Tags (comma separated)") },
                    singleLine = true,
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = primaryAccent,
                        unfocusedBorderColor = VenomColors.GlassBorderSubtle,
                        focusedTextColor = VenomColors.TextPrimary,
                        unfocusedTextColor = VenomColors.TextPrimary
                    ),
                    modifier = Modifier.fillMaxWidth()
                )

                Text("Reminder", style = MaterialTheme.typography.labelLarge, color = VenomColors.TextSecondary)
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    item { TypeChip("7 PM", R.drawable.ic_history, false) { editReminder = nextEveningMs() } }
                    item { TypeChip("Tmrw 9 AM", R.drawable.ic_history, false) { editReminder = tomorrowMorningMs() } }
                    item { TypeChip("Next Week", R.drawable.ic_history, false) { editReminder = nextWeekMs() } }
                    if (editReminder != null) {
                        item { TypeChip("Clear", R.drawable.ic_close, true) { editReminder = null } }
                    }
                }
                if (editReminder != null) {
                    Text("Set for ${formatReminder(editReminder!!)}", style = MaterialTheme.typography.bodyMedium, color = secondaryAccent)
                }

                Button(
                    onClick = { showMetaSheet = false },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = primaryAccent,
                        contentColor = VenomColors.onAccent(primaryAccent)
                    ),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                ) {
                    Text("Done", style = MaterialTheme.typography.labelLarge)
                }
                Spacer(Modifier.height(12.dp))
            }
        }
    }

    // Quick AI Summary Dialog
    showSummaryDialog?.let { summary ->
        AlertDialog(
            onDismissRequest = { showSummaryDialog = null },
            containerColor = VenomColors.MidnightSurface,
            title = { Text("Quick Summary", color = secondaryAccent, style = MaterialTheme.typography.titleLarge) },
            text = { Text(summary, color = VenomColors.TextPrimary, style = MaterialTheme.typography.bodyLarge) },
            confirmButton = {
                TextButton(onClick = {
                    copyToClipboard("Summary", summary)
                    showSummaryDialog = null
                }) { Text("Copy", color = primaryAccent) }
            },
            dismissButton = {
                TextButton(onClick = { showSummaryDialog = null }) {
                    Text("Close", color = VenomColors.TextSecondary)
                }
            }
        )
    }

    // Empty Trash Confirmation Dialog
    if (showEmptyTrashConfirm) {
        AlertDialog(
            onDismissRequest = { showEmptyTrashConfirm = false },
            containerColor = VenomColors.MidnightSurface,
            title = { Text("Empty Trash?", color = VenomColors.CrimsonAccent, style = MaterialTheme.typography.titleLarge) },
            text = { Text("All $trashCount trashed notes will be permanently deleted.", color = VenomColors.TextPrimary) },
            confirmButton = {
                TextButton(onClick = {
                    store.emptyTrash()
                    showEmptyTrashConfirm = false
                    onShowMessage("Trash emptied")
                }) { Text("Delete All", color = VenomColors.CrimsonAccent, fontWeight = FontWeight.Bold) }
            },
            dismissButton = {
                TextButton(onClick = { showEmptyTrashConfirm = false }) {
                    Text("Cancel", color = VenomColors.TextSecondary)
                }
            }
        )
    }

    // PIN Lock Modal Bottom Sheet
    pinDialogMode?.let { mode ->
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ModalBottomSheet(
            onDismissRequest = {
                pinDialogMode = null
                pendingUnlockAction = null
            },
            sheetState = sheetState,
            containerColor = VenomColors.MidnightSurface,
            contentColor = VenomColors.TextPrimary
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .imePadding()
                    .padding(horizontal = 20.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text(
                    text = when (mode) {
                        PinDialogMode.SET_PIN -> "Set 4-Digit Vault PIN"
                        PinDialogMode.UNLOCK_NOTE -> "Unlock Private Note"
                        PinDialogMode.MANAGE_PIN -> "Vault Lock Settings"
                    },
                    style = MaterialTheme.typography.headlineSmall,
                    color = VenomColors.TextPrimary
                )

                if (mode == PinDialogMode.MANAGE_PIN) {
                    Text("Locked notes hide previews and require your PIN.", style = MaterialTheme.typography.bodyMedium, color = VenomColors.TextSecondary)
                    SheetActionRow(R.drawable.ic_key, "Change PIN", "Replace your 4-digit passcode") {
                        pinInput = ""
                        pinError = null
                        pinDialogMode = PinDialogMode.SET_PIN
                    }
                    SheetActionRow(R.drawable.ic_trash, "Remove PIN & Unlock All", "Turns off lock protection", accent = VenomColors.CrimsonAccent) {
                        store.clearPin()
                        editLocked = false
                        pinDialogMode = null
                        onShowMessage("PIN removed & notes unlocked")
                    }
                } else {
                    OutlinedTextField(
                        value = pinInput,
                        onValueChange = { if (it.length <= 4 && it.all(Char::isDigit)) pinInput = it },
                        label = { Text("4-digit PIN") },
                        singleLine = true,
                        visualTransformation = PasswordVisualTransformation(),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = primaryAccent,
                            unfocusedBorderColor = VenomColors.GlassBorderSubtle,
                            focusedTextColor = VenomColors.TextPrimary,
                            unfocusedTextColor = VenomColors.TextPrimary
                        ),
                        modifier = Modifier.fillMaxWidth()
                    )
                    pinError?.let {
                        Text(it, color = VenomColors.CrimsonAccent, style = MaterialTheme.typography.bodyMedium)
                    }
                    Button(
                        onClick = {
                            if (mode == PinDialogMode.SET_PIN) {
                                if (store.setPin(pinInput)) {
                                    pinDialogMode = null
                                    if (editorOpen) editLocked = true
                                    onShowMessage("PIN saved & note locked")
                                } else {
                                    pinError = "Enter exactly 4 digits"
                                }
                            } else {
                                if (store.verifyPin(pinInput)) {
                                    val action = pendingUnlockAction
                                    pinDialogMode = null
                                    pendingUnlockAction = null
                                    action?.invoke()
                                } else {
                                    pinError = "Incorrect PIN"
                                }
                            }
                        },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = primaryAccent,
                            contentColor = VenomColors.onAccent(primaryAccent)
                        ),
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                    ) {
                        Text(if (mode == PinDialogMode.SET_PIN) "Save PIN" else "Unlock", style = MaterialTheme.typography.labelLarge)
                    }
                }
                Spacer(Modifier.height(12.dp))
            }
        }
    }
}

// ================= SHARED NOTES UI COMPONENTS =================

@Composable
private fun FadingEdgeRow(
    fadeColor: Color = VenomColors.DeepSpace,
    content: @Composable () -> Unit
) {
    Box(modifier = Modifier.fillMaxWidth()) {
        content()
        Box(
            modifier = Modifier
                .align(Alignment.CenterEnd)
                .width(26.dp)
                .height(42.dp)
                .background(
                    Brush.horizontalGradient(
                        listOf(Color.Transparent, fadeColor.copy(alpha = 0.92f))
                    )
                )
        )
    }
}

@Composable
private fun SearchVectorIcon(tint: Color, modifier: Modifier = Modifier) {
    Canvas(modifier = modifier) {
        val stroke = Stroke(width = size.minDimension * 0.11f, cap = StrokeCap.Round)
        val r = size.minDimension * 0.31f
        val cx = size.width * 0.42f
        val cy = size.height * 0.42f
        drawCircle(color = tint, radius = r, center = Offset(cx, cy), style = stroke)
        drawLine(
            color = tint,
            start = Offset(cx + r * 0.72f, cy + r * 0.72f),
            end = Offset(size.width * 0.88f, size.height * 0.88f),
            strokeWidth = stroke.width,
            cap = StrokeCap.Round
        )
    }
}

@Composable
private fun TypeChip(
    label: String,
    iconRes: Int,
    selected: Boolean,
    onClick: () -> Unit
) {
    val accent = VenomColors.CyanAccent
    Row(
        modifier = Modifier
            .heightIn(min = 38.dp)
            .clip(RoundedCornerShape(50))
            .background(if (selected) accent.copy(alpha = 0.18f) else VenomColors.GlassFill)
            .border(
                width = 1.dp,
                color = if (selected) accent else VenomColors.GlassBorderSubtle,
                shape = RoundedCornerShape(50)
            )
            .clickable { onClick() }
            .padding(horizontal = 12.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            painter = painterResource(iconRes),
            contentDescription = null,
            tint = if (selected) accent else VenomColors.TextSecondary,
            modifier = Modifier.size(18.dp)
        )
        Spacer(Modifier.width(6.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.labelLarge,
            color = if (selected) VenomColors.TextPrimary else VenomColors.TextSecondary,
            maxLines = 1
        )
    }
}

@Composable
private fun EmptyNotesOrbState(
    activeTab: NotesTabFilter,
    modifier: Modifier = Modifier
) {
    val pulse = rememberInfiniteTransition(label = "notes_empty_orb")
    val scale by pulse.animateFloat(
        initialValue = 0.88f,
        targetValue = 1.0f,
        animationSpec = infiniteRepeatable(
            animation = tween(1600, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "orb_scale"
    )
    Box(modifier = modifier.padding(32.dp), contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Box(
                modifier = Modifier
                    .size(84.dp)
                    .clip(CircleShape)
                    .background(
                        Brush.radialGradient(
                            listOf(
                                VenomColors.CyanAccent.copy(alpha = 0.28f * scale),
                                VenomColors.VioletAccent.copy(alpha = 0.14f),
                                VenomColors.GlassFill
                            )
                        )
                    )
                    .border(1.dp, VenomColors.GlassBorder, CircleShape),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    painter = painterResource(R.drawable.ic_waveform),
                    contentDescription = "Empty notes vault",
                    tint = VenomColors.CyanAccent,
                    modifier = Modifier.size(34.dp)
                )
            }
            Spacer(Modifier.height(18.dp))
            Text(
                text = when (activeTab) {
                    NotesTabFilter.TRASH -> "Trash is empty"
                    NotesTabFilter.ARCHIVE -> "No archived notes"
                    NotesTabFilter.PINNED -> "No pinned notes yet"
                    NotesTabFilter.ALL -> "No notes yet"
                },
                style = MaterialTheme.typography.titleLarge,
                color = VenomColors.TextPrimary
            )
            Spacer(Modifier.height(6.dp))
            Text(
                text = if (activeTab == NotesTabFilter.ALL) "Tap + to create a rich offline note, checklist, or prompt." else "Nothing matches this filter right now.",
                style = MaterialTheme.typography.bodyMedium,
                color = VenomColors.TextSecondary
            )
        }
    }
}

@Composable
private fun NoteGlassCard(
    note: VenomNoteItem,
    compact: Boolean,
    trashDaysLeft: Int?,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
    onTogglePin: () -> Unit,
    onRestore: () -> Unit,
    onDeleteForever: () -> Unit
) {
    val (done, total) = remember(note.content) { note.checklistStats() }
    val toneColor = categoryTintColor(note.colorTone)
    val borderCol = if (toneColor != Color.Transparent) toneColor.copy(alpha = 0.55f) else VenomColors.GlassBorderSubtle
    val snippet = remember(note.content, note.isLocked) {
        if (note.isLocked) "Locked note — tap to unlock"
        else note.content.replace("**", "").replace("## ", "").replace("# ", "").trim()
    }

    Column(
        modifier = modifier
            .clip(RoundedCornerShape(18.dp))
            .background(VenomColors.GlassFill)
            .border(1.dp, borderCol, RoundedCornerShape(18.dp))
            .clickable { onClick() }
            .padding(14.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    painter = painterResource(categoryIconRes(note.category)),
                    contentDescription = note.category.label,
                    tint = if (toneColor != Color.Transparent) toneColor else VenomColors.CyanAccent,
                    modifier = Modifier.size(16.dp)
                )
                Spacer(Modifier.width(5.dp))
                Text(
                    text = note.category.label,
                    style = MaterialTheme.typography.labelSmall,
                    color = VenomColors.TextSecondary,
                    maxLines = 1
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                if (note.isLocked) {
                    Icon(
                        painter = painterResource(R.drawable.ic_shield),
                        contentDescription = "Locked",
                        tint = VenomColors.CyanAccent,
                        modifier = Modifier.size(16.dp)
                    )
                }
                if (note.pinned && !note.isInTrash) {
                    Icon(
                        painter = painterResource(R.drawable.ic_bolt),
                        contentDescription = "Pinned",
                        tint = VenomColors.VioletAccent,
                        modifier = Modifier
                            .size(18.dp)
                            .clickable { onTogglePin() }
                    )
                }
            }
        }

        Spacer(Modifier.height(8.dp))

        Text(
            text = note.normalizedTitle(),
            style = MaterialTheme.typography.titleMedium,
            color = VenomColors.TextPrimary,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis
        )

        if (snippet.isNotBlank()) {
            Spacer(Modifier.height(4.dp))
            Text(
                text = snippet,
                style = MaterialTheme.typography.bodyMedium,
                color = if (note.isLocked) VenomColors.CyanAccent else VenomColors.TextSecondary,
                maxLines = if (compact) 3 else 2,
                overflow = TextOverflow.Ellipsis
            )
        }

        if (total > 0 && !note.isLocked) {
            Spacer(Modifier.height(8.dp))
            LinearProgressIndicator(
                progress = { done.toFloat() / total.toFloat() },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(4.dp)
                    .clip(RoundedCornerShape(50)),
                color = VenomColors.VioletAccent,
                trackColor = VenomColors.GlassFillStrong
            )
            Spacer(Modifier.height(3.dp))
            Text("$done/$total done", style = MaterialTheme.typography.labelSmall, color = VenomColors.TextMuted)
        }

        Spacer(Modifier.height(10.dp))

        if (trashDaysLeft != null) {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text(
                    text = "Restore",
                    style = MaterialTheme.typography.labelLarge,
                    color = VenomColors.EmeraldAccent,
                    modifier = Modifier.clickable { onRestore() }
                )
                Text(
                    text = "Delete (${trashDaysLeft}d)",
                    style = MaterialTheme.typography.labelLarge,
                    color = VenomColors.CrimsonAccent,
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
                    style = MaterialTheme.typography.labelSmall,
                    color = VenomColors.TextMuted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (note.tags.isNotEmpty()) {
                    Text(
                        text = "#${note.tags.first()}",
                        style = MaterialTheme.typography.labelSmall,
                        color = VenomColors.CyanAccent,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}

@Composable
private fun AiToolChip(
    label: String,
    iconRes: Int,
    tint: Color,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .heightIn(min = 40.dp)
            .clip(RoundedCornerShape(50))
            .background(VenomColors.GlassFill)
            .border(0.8.dp, VenomColors.GlassBorderSubtle, RoundedCornerShape(50))
            .clickable { onClick() }
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            painter = painterResource(iconRes),
            contentDescription = label,
            tint = tint,
            modifier = Modifier.size(18.dp)
        )
        Spacer(Modifier.width(6.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.labelLarge,
            color = VenomColors.TextPrimary,
            maxLines = 1
        )
    }
}

@Composable
private fun FormatKeyButton(
    label: String,
    description: String,
    weight: FontWeight,
    italic: Boolean = false,
    onClick: () -> Unit
) {
    Box(
        modifier = Modifier
            .heightIn(min = 44.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(VenomColors.GlassFill)
            .border(0.8.dp, VenomColors.GlassBorderSubtle, RoundedCornerShape(10.dp))
            .clickable { onClick() }
            .semantics { contentDescription = description }
            .padding(horizontal = 14.dp, vertical = 10.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelLarge,
            color = VenomColors.TextPrimary,
            fontWeight = weight,
            fontStyle = if (italic) FontStyle.Italic else FontStyle.Normal,
            maxLines = 1
        )
    }
}

@Composable
private fun SheetActionRow(
    iconRes: Int,
    title: String,
    subtitle: String,
    accent: Color = VenomColors.CyanAccent,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(VenomColors.GlassFill)
            .border(0.8.dp, VenomColors.GlassBorderSubtle, RoundedCornerShape(14.dp))
            .clickable { onClick() }
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            painter = painterResource(iconRes),
            contentDescription = null,
            tint = accent,
            modifier = Modifier.size(22.dp)
        )
        Spacer(Modifier.width(14.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleMedium, color = VenomColors.TextPrimary)
            Text(subtitle, style = MaterialTheme.typography.bodyMedium, color = VenomColors.TextSecondary)
        }
        Icon(
            painter = painterResource(R.drawable.ic_chevron_right),
            contentDescription = null,
            tint = VenomColors.TextMuted,
            modifier = Modifier.size(18.dp)
        )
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
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        if (content.isBlank()) {
            Text("Nothing to preview yet.", style = MaterialTheme.typography.bodyLarge, color = VenomColors.TextMuted)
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
                            .clip(RoundedCornerShape(10.dp))
                            .background(VenomColors.GlassFillStrong)
                            .border(0.6.dp, VenomColors.GlassBorderSubtle, RoundedCornerShape(10.dp))
                            .padding(horizontal = 12.dp, vertical = 6.dp)
                    ) {
                        Text(raw, color = VenomColors.CyanAccent, fontFamily = FontFamily.Monospace, fontSize = 13.sp)
                    }
                }
                trimmed.startsWith("# ") -> {
                    Spacer(Modifier.height(4.dp))
                    Text(
                        trimmed.removePrefix("# "),
                        style = MaterialTheme.typography.headlineMedium,
                        color = VenomColors.TextPrimary
                    )
                }
                trimmed.startsWith("## ") || trimmed.startsWith("▸ ") -> {
                    Spacer(Modifier.height(2.dp))
                    Text(
                        trimmed.removePrefix("## ").removePrefix("▸ "),
                        style = MaterialTheme.typography.titleLarge,
                        color = VenomColors.CyanAccent
                    )
                }
                trimmed.startsWith("- [x] ") || trimmed.startsWith("- [X] ") || trimmed.startsWith("☑ ") -> {
                    val label = trimmed.removePrefix("- [x] ").removePrefix("- [X] ").removePrefix("☑ ")
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 36.dp)
                            .clickable { onToggleChecklist(idx) }
                            .padding(vertical = 2.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(painterResource(R.drawable.ic_check), contentDescription = "Completed", tint = VenomColors.VioletAccent, modifier = Modifier.size(20.dp))
                        Spacer(Modifier.width(10.dp))
                        Text(
                            label,
                            style = MaterialTheme.typography.bodyLarge.copy(textDecoration = TextDecoration.LineThrough),
                            color = VenomColors.TextMuted
                        )
                    }
                }
                trimmed.startsWith("- [ ] ") || trimmed.startsWith("☐ ") -> {
                    val label = trimmed.removePrefix("- [ ] ").removePrefix("☐ ")
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 36.dp)
                            .clickable { onToggleChecklist(idx) }
                            .padding(vertical = 2.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier
                                .size(20.dp)
                                .clip(RoundedCornerShape(6.dp))
                                .border(1.5.dp, VenomColors.CyanAccent, RoundedCornerShape(6.dp))
                        )
                        Spacer(Modifier.width(10.dp))
                        Text(label, style = MaterialTheme.typography.bodyLarge, color = VenomColors.TextPrimary)
                    }
                }
                trimmed.startsWith("- ") || trimmed.startsWith("• ") -> {
                    Row(verticalAlignment = Alignment.Top) {
                        Text("•", color = VenomColors.CyanAccent, fontSize = 16.sp, modifier = Modifier.padding(end = 8.dp))
                        Text(parseInlineMarkdown(trimmed.removePrefix("- ").removePrefix("• ")), style = MaterialTheme.typography.bodyLarge)
                    }
                }
                trimmed.all { it == '─' || it == '━' || it == '-' } && trimmed.length >= 3 -> {
                    HorizontalDivider(color = VenomColors.GlassBorderSubtle, thickness = 0.8.dp, modifier = Modifier.padding(vertical = 4.dp))
                }
                trimmed.isBlank() -> Spacer(Modifier.height(4.dp))
                else -> Text(parseInlineMarkdown(raw), style = MaterialTheme.typography.bodyLarge)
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
                    pushStyle(SpanStyle(color = VenomColors.TextPrimary, fontWeight = FontWeight.Bold))
                    append(input.substring(i + 2, end))
                    pop()
                    i = end + 2
                } else {
                    pushStyle(SpanStyle(color = VenomColors.TextPrimary))
                    append("**")
                    pop()
                    i += 2
                }
            }
            input.startsWith("`", i) -> {
                val end = input.indexOf("`", i + 1)
                if (end > i + 1) {
                    pushStyle(SpanStyle(color = VenomColors.CyanAccent, fontFamily = FontFamily.Monospace, background = VenomColors.GlassFillStrong))
                    append(input.substring(i + 1, end))
                    pop()
                    i = end + 1
                } else {
                    pushStyle(SpanStyle(color = VenomColors.TextPrimary))
                    append("`")
                    pop()
                    i++
                }
            }
            input.startsWith("*", i) -> {
                val end = input.indexOf("*", i + 1)
                if (end > i + 1) {
                    pushStyle(SpanStyle(color = VenomColors.TextPrimary, fontStyle = FontStyle.Italic))
                    append(input.substring(i + 1, end))
                    pop()
                    i = end + 1
                } else {
                    pushStyle(SpanStyle(color = VenomColors.TextPrimary))
                    append("*")
                    pop()
                    i++
                }
            }
            else -> {
                pushStyle(SpanStyle(color = VenomColors.TextPrimary))
                append(input[i])
                pop()
                i++
            }
        }
    }
}
