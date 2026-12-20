package com.venomai.free.notes

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.venomai.free.R
import com.venomai.free.keyboard.LiveTypeGateResult
import com.venomai.free.keyboard.VenomKeyboardBridge
import com.venomai.free.keyboard.settings.VENOM_GOLD_DEEP
import com.venomai.free.keyboard.settings.VENOM_GOLD_LIGHT
import com.venomai.free.keyboard.settings.VenomLabPremiumBadge
import com.venomai.free.ui.components.GlassCard
import com.venomai.free.ui.screens.SectionScaffold
import com.venomai.free.ui.theme.VenomColors
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private val NOTES_SURFACE_DARK = Color(0xFF0A0F17)
private val NOTES_BORDER = Color(0xFF1F2B3D)

private fun formatNoteDate(ms: Long): String {
    if (ms <= 0L) return ""
    return SimpleDateFormat("dd MMM, hh:mm a", Locale.getDefault()).format(Date(ms))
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

    var searchQuery by remember { mutableStateOf("") }
    var selectedCategory by remember { mutableStateOf<VenomNoteCategory?>(null) }

    // Editor state
    var isEditing by remember { mutableStateOf(false) }
    var editingId by remember { mutableStateOf<String?>(null) }
    var titleInput by remember { mutableStateOf("") }
    var bodyInput by remember { mutableStateOf("") }
    var categoryInput by remember { mutableStateOf(VenomNoteCategory.PROMPT) }
    var tagsInput by remember { mutableStateOf("") }
    var pinnedInput by remember { mutableStateOf(false) }
    var confirmDeleteId by remember { mutableStateOf<String?>(null) }

    val filteredNotes = remember(allNotes, searchQuery, selectedCategory) {
        store.search(searchQuery, selectedCategory)
    }

    fun openNewNote() {
        editingId = null
        titleInput = ""
        bodyInput = ""
        categoryInput = selectedCategory ?: VenomNoteCategory.PROMPT
        tagsInput = ""
        pinnedInput = false
        isEditing = true
    }

    fun openEditNote(note: VenomNoteItem) {
        editingId = note.id
        titleInput = note.title
        bodyInput = note.content
        categoryInput = note.category
        tagsInput = note.tags.joinToString(", ")
        pinnedInput = note.pinned
        isEditing = true
    }

    fun copyText(text: String, toast: String) {
        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        cm.setPrimaryClip(ClipData.newPlainText("Venom Note", text))
        onShowMessage(toast)
    }

    fun shareText(title: String, body: String) {
        val send = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_SUBJECT, title)
            putExtra(Intent.EXTRA_TEXT, body)
        }
        context.startActivity(Intent.createChooser(send, "Share Note"))
    }

    fun saveFile(title: String, body: String, ext: String) {
        if (body.isBlank() && title.isBlank()) {
            onShowMessage("Pehle title ya content likho.")
            return
        }
        val res = VenomNotesRuntime.saveNoteToFileManager(context, title, body, ext)
        res.onSuccess { savedPath ->
            onShowMessage("Saved to File Manager: $savedPath")
        }.onFailure { err ->
            onShowMessage("Save failed: ${err.message ?: "unknown error"}")
        }
    }

    fun triggerKeyboardType(title: String, body: String) {
        val gate = VenomNotesRuntime.sendToVenomKeyboard(title, body, isPaidPlan)
        if (gate == LiveTypeGateResult.ALLOWED) {
            onShowMessage("Sent to Venom Keyboard! Open any app & watch clean typing.")
        } else {
            onShowMessage(VenomKeyboardBridge.refusalMessage(gate, femalePersona = false))
        }
    }

    SectionScaffold(
        title = "Venom Notes Studio",
        subtitle = "Clean offline notes, prompts & live keyboard typing",
        onBack = {
            if (isEditing) isEditing = false else onBack()
        }
    ) {
        // Hero Bar
        GlassCard(
            modifier = Modifier.fillMaxWidth(),
            borderAccent = VENOM_GOLD_LIGHT.copy(alpha = 0.65f)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        painter = painterResource(id = R.drawable.ic_document),
                        contentDescription = null,
                        tint = VENOM_GOLD_LIGHT,
                        modifier = Modifier.size(20.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = "${allNotes.size} Notes • ${allNotes.count { it.pinned }} Pinned",
                        style = MaterialTheme.typography.titleSmall,
                        color = VenomColors.TextPrimary,
                        fontWeight = FontWeight.Bold
                    )
                }
                VenomLabPremiumBadge("AUTO-FORMAT")
            }
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = "Voice ya manual note likho — raw ** / ## hata ke clean plain-text mein auto-arrange hoga aur 1-tap Venom Keyboard se kahin bhi type kar sakoge.",
                style = MaterialTheme.typography.bodySmall,
                color = VenomColors.TextSecondary
            )
            Spacer(modifier = Modifier.height(10.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                NotesActionButton(
                    label = if (isEditing) "← Back to List" else "+ New Note",
                    accent = VenomColors.CyanAccent,
                    modifier = Modifier.weight(1f),
                    onClick = {
                        if (isEditing) isEditing = false else openNewNote()
                    }
                )
                NotesActionButton(
                    label = "Backup JSON",
                    accent = VENOM_GOLD_LIGHT,
                    onClick = {
                        val exported = store.exportBackupJson()
                        copyText(exported, "Notes JSON backup copied to clipboard.")
                    }
                )
            }
        }

        if (isEditing) {
            // Full Production-Ready Note Editor Card
            GlassCard(
                modifier = Modifier.fillMaxWidth(),
                borderAccent = VenomColors.CyanAccent.copy(alpha = 0.6f)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = if (editingId == null) "Create New Note" else "Edit Note",
                        style = MaterialTheme.typography.titleSmall,
                        color = VenomColors.TextPrimary,
                        fontWeight = FontWeight.Bold
                    )
                    NotesPill(
                        label = if (pinnedInput) "★ PINNED" else "☆ PIN",
                        color = if (pinnedInput) VENOM_GOLD_LIGHT else VenomColors.TextSecondary,
                        modifier = Modifier.clickable { pinnedInput = !pinnedInput }
                    )
                }

                Spacer(modifier = Modifier.height(10.dp))
                OutlinedTextField(
                    value = titleInput,
                    onValueChange = { titleInput = it },
                    label = { Text("Note Title", fontSize = 12.sp) },
                    placeholder = { Text("e.g. Master Prompt: Notes App", fontSize = 12.sp) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = VenomColors.CyanAccent,
                        unfocusedBorderColor = NOTES_BORDER,
                        focusedTextColor = VenomColors.TextPrimary,
                        unfocusedTextColor = VenomColors.TextPrimary
                    )
                )

                Spacer(modifier = Modifier.height(8.dp))
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    VenomNoteCategory.entries.forEach { cat ->
                        val active = categoryInput == cat
                        NotesPill(
                            label = cat.label,
                            color = if (active) VenomColors.CyanAccent else VenomColors.TextSecondary,
                            filled = active,
                            modifier = Modifier.clickable { categoryInput = cat }
                        )
                    }
                }

                Spacer(modifier = Modifier.height(8.dp))
                OutlinedTextField(
                    value = bodyInput,
                    onValueChange = { bodyInput = it },
                    label = { Text("Note Content (Markdown auto-cleaned)", fontSize = 12.sp) },
                    placeholder = { Text("Write manually or paste messy AI prompt & tap Format Clean...", fontSize = 12.sp) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 190.dp, max = 380.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = VenomColors.CyanAccent,
                        unfocusedBorderColor = NOTES_BORDER,
                        focusedTextColor = VenomColors.TextPrimary,
                        unfocusedTextColor = VenomColors.TextPrimary
                    )
                )

                Spacer(modifier = Modifier.height(8.dp))
                OutlinedTextField(
                    value = tagsInput,
                    onValueChange = { tagsInput = it },
                    label = { Text("Tags (comma separated)", fontSize = 11.sp) },
                    placeholder = { Text("prompt, github, android", fontSize = 11.sp) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = VENOM_GOLD_LIGHT,
                        unfocusedBorderColor = NOTES_BORDER,
                        focusedTextColor = VenomColors.TextPrimary,
                        unfocusedTextColor = VenomColors.TextPrimary
                    )
                )

                Spacer(modifier = Modifier.height(10.dp))
                // Smart Format + Keyboard Live Type Actions
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    NotesActionButton(
                        label = "Format Clean",
                        accent = VENOM_GOLD_LIGHT,
                        modifier = Modifier.weight(1f),
                        onClick = {
                            if (bodyInput.isNotBlank()) {
                                bodyInput = VenomKeyboardBridge.beautifyStructuredText(bodyInput)
                                onShowMessage("Note formatted cleanly (zero ** / ##)!")
                            }
                        }
                    )
                    NotesActionButton(
                        label = "Venom Keyboard",
                        accent = VenomColors.EmeraldAccent,
                        modifier = Modifier.weight(1f),
                        onClick = {
                            if (bodyInput.isNotBlank()) {
                                triggerKeyboardType(titleInput, bodyInput)
                            } else {
                                onShowMessage("Write some note content first.")
                            }
                        }
                    )
                }

                Spacer(modifier = Modifier.height(8.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    NotesActionButton(
                        label = "Save Note",
                        accent = VenomColors.CyanAccent,
                        modifier = Modifier.weight(1f),
                        onClick = {
                            if (titleInput.isBlank() && bodyInput.isBlank()) {
                                onShowMessage("Title ya content likhna zaroori hai.")
                                return@NotesActionButton
                            }
                            val tags = tagsInput.split(",").map { it.trim() }.filter { it.isNotBlank() }
                            store.saveNote(
                                id = editingId,
                                title = titleInput,
                                content = bodyInput,
                                category = categoryInput,
                                pinned = pinnedInput,
                                tags = tags,
                                source = if (editingId == null) "MANUAL" else "MANUAL",
                                autoFormat = true
                            )
                            isEditing = false
                            onShowMessage("Note saved cleanly!")
                        }
                    )
                    NotesActionButton(
                        label = "Copy",
                        accent = VenomColors.TextSecondary,
                        onClick = {
                            copyText(
                                VenomNotesRuntime.buildFormattedExportText(titleInput, bodyInput),
                                "Formatted note copied!"
                            )
                        }
                    )
                    NotesActionButton(
                        label = "Share",
                        accent = VenomColors.TextSecondary,
                        onClick = {
                            shareText(
                                titleInput.ifBlank { "Venom Note" },
                                VenomNotesRuntime.buildFormattedExportText(titleInput, bodyInput)
                            )
                        }
                    )
                }

                Spacer(modifier = Modifier.height(8.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    NotesActionButton(
                        label = "Save .txt (File Mgr)",
                        accent = VenomColors.CyanAccent,
                        modifier = Modifier.weight(1f),
                        onClick = { saveFile(titleInput, bodyInput, "txt") }
                    )
                    NotesActionButton(
                        label = "Save .md (File Mgr)",
                        accent = VENOM_GOLD_LIGHT,
                        modifier = Modifier.weight(1f),
                        onClick = { saveFile(titleInput, bodyInput, "md") }
                    )
                }
            }
        } else {
            // Search & Category Filter Row
            OutlinedTextField(
                value = searchQuery,
                onValueChange = { searchQuery = it },
                placeholder = { Text("Search notes, prompts or tags...", fontSize = 12.sp) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = VenomColors.CyanAccent,
                    unfocusedBorderColor = NOTES_BORDER,
                    focusedTextColor = VenomColors.TextPrimary,
                    unfocusedTextColor = VenomColors.TextPrimary
                )
            )
            Spacer(modifier = Modifier.height(6.dp))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                NotesPill(
                    label = "All (${allNotes.size})",
                    color = if (selectedCategory == null) VenomColors.CyanAccent else VenomColors.TextSecondary,
                    filled = selectedCategory == null,
                    modifier = Modifier.clickable { selectedCategory = null }
                )
                VenomNoteCategory.entries.forEach { cat ->
                    val count = allNotes.count { it.category == cat }
                    val active = selectedCategory == cat
                    NotesPill(
                        label = "${cat.label} ($count)",
                        color = if (active) VenomColors.CyanAccent else VenomColors.TextSecondary,
                        filled = active,
                        modifier = Modifier.clickable { selectedCategory = cat }
                    )
                }
            }

            Spacer(modifier = Modifier.height(8.dp))

            // Voice Tip Banner
            GlassCard(
                modifier = Modifier.fillMaxWidth(),
                borderAccent = VenomColors.CyanAccent.copy(alpha = 0.28f)
            ) {
                Text(
                    text = "Voice tip: \"Venom, Notes app ke liye ek complete clean Master Prompt likho aur Venom Keyboard se type karo.\"",
                    fontSize = 11.sp,
                    color = VenomColors.CyanAccent
                )
            }

            if (filteredNotes.isEmpty()) {
                GlassCard(
                    modifier = Modifier.fillMaxWidth(),
                    borderAccent = Color.White.copy(alpha = 0.12f)
                ) {
                    Text(
                        text = if (allNotes.isEmpty()) "Abhi koi note nahi hai. '+ New Note' dabao ya Venom se bolo!" else "Search se koi note match nahi hua.",
                        style = MaterialTheme.typography.bodySmall,
                        color = VenomColors.TextSecondary
                    )
                }
            } else {
                filteredNotes.forEach { note ->
                    GlassCard(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { openEditNote(note) },
                        borderAccent = if (note.pinned) VENOM_GOLD_LIGHT.copy(alpha = 0.55f) else Color.White.copy(alpha = 0.12f)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                                if (note.pinned) {
                                    Text(
                                        text = "★ ",
                                        color = VENOM_GOLD_LIGHT,
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                                Text(
                                    text = note.normalizedTitle(),
                                    style = MaterialTheme.typography.titleSmall,
                                    color = VenomColors.TextPrimary,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            Spacer(modifier = Modifier.width(6.dp))
                            NotesPill(label = note.category.label, color = VenomColors.CyanAccent)
                        }
                        Spacer(modifier = Modifier.height(5.dp))
                        Text(
                            text = note.content.ifBlank { "(Empty note)" },
                            fontFamily = FontFamily.Monospace,
                            fontSize = 11.sp,
                            color = VenomColors.TextSecondary,
                            maxLines = 3,
                            overflow = TextOverflow.Ellipsis
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = "${note.source} • ${formatNoteDate(note.updatedAtMs)}",
                                fontSize = 9.5.sp,
                                color = VenomColors.TextSecondary.copy(alpha = 0.8f)
                            )
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                NotesMiniIconAction(
                                    label = "Type",
                                    color = VenomColors.EmeraldAccent,
                                    onClick = { triggerKeyboardType(note.title, note.content) }
                                )
                                NotesMiniIconAction(
                                    label = if (note.pinned) "Unpin" else "Pin",
                                    color = VENOM_GOLD_LIGHT,
                                    onClick = { store.togglePin(note.id) }
                                )
                                NotesMiniIconAction(
                                    label = ".txt",
                                    color = VenomColors.CyanAccent,
                                    onClick = { saveFile(note.title, note.content, "txt") }
                                )
                                NotesMiniIconAction(
                                    label = ".md",
                                    color = VENOM_GOLD_LIGHT,
                                    onClick = { saveFile(note.title, note.content, "md") }
                                )
                                NotesMiniIconAction(
                                    label = "Copy",
                                    color = VenomColors.TextSecondary,
                                    onClick = {
                                        copyText(
                                            VenomNotesRuntime.buildFormattedExportText(note.title, note.content),
                                            "Formatted note copied!"
                                        )
                                    }
                                )
                                NotesMiniIconAction(
                                    label = if (confirmDeleteId == note.id) "Confirm?" else "Del",
                                    color = VenomColors.CrimsonAccent,
                                    onClick = {
                                        if (confirmDeleteId == note.id) {
                                            store.deleteNote(note.id)
                                            confirmDeleteId = null
                                            onShowMessage("Note deleted.")
                                        } else {
                                            confirmDeleteId = note.id
                                        }
                                    }
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun NotesPill(
    label: String,
    color: Color,
    filled: Boolean = false,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(6.dp))
            .background(if (filled) color.copy(alpha = 0.24f) else color.copy(alpha = 0.12f))
            .border(1.dp, color.copy(alpha = if (filled) 0.7f else 0.35f), RoundedCornerShape(6.dp))
            .padding(horizontal = 8.dp, vertical = 3.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            fontSize = 10.sp,
            fontWeight = FontWeight.Bold,
            color = color,
            maxLines = 1,
            softWrap = false
        )
    }
}

@Composable
private fun NotesActionButton(
    label: String,
    accent: Color,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(10.dp))
            .background(
                Brush.horizontalGradient(
                    listOf(accent.copy(alpha = 0.20f), NOTES_SURFACE_DARK.copy(alpha = 0.65f))
                )
            )
            .border(1.dp, accent.copy(alpha = 0.55f), RoundedCornerShape(10.dp))
            .clickable { onClick() }
            .padding(horizontal = 12.dp, vertical = 9.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            fontSize = 11.5.sp,
            fontWeight = FontWeight.Bold,
            color = accent,
            maxLines = 1,
            softWrap = false
        )
    }
}

@Composable
private fun NotesMiniIconAction(
    label: String,
    color: Color,
    onClick: () -> Unit
) {
    Text(
        text = label,
        fontSize = 10.5.sp,
        fontWeight = FontWeight.Bold,
        color = color,
        modifier = Modifier
            .clip(RoundedCornerShape(6.dp))
            .background(color.copy(alpha = 0.12f))
            .clickable { onClick() }
            .padding(horizontal = 7.dp, vertical = 3.dp)
    )
}
