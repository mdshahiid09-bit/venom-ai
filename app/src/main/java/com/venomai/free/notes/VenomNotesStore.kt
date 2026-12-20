package com.venomai.free.notes

import android.content.Context
import android.content.SharedPreferences
import com.venomai.free.keyboard.VenomKeyboardBridge
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.util.UUID

/**
 * Local-only, crash-safe JSON persistence for Venom Notes Studio.
 * Zero Firebase RTDB drift — notes remain private on-device with optional JSON export/import.
 */
class VenomNotesStore(context: Context) {

    private val appContext = context.applicationContext
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true; prettyPrint = false }
    private val prefs: SharedPreferences =
        appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    private val _notesFlow = MutableStateFlow(loadInternal())
    val notesFlow: StateFlow<List<VenomNoteItem>> = _notesFlow.asStateFlow()

    private fun loadInternal(): List<VenomNoteItem> {
        val raw = prefs.getString(KEY_NOTES_JSON, null) ?: return emptyList()
        val list = runCatching { json.decodeFromString<List<VenomNoteItem>>(raw) }
            .getOrDefault(emptyList())
        return sortNotes(list)
    }

    private fun saveInternal(list: List<VenomNoteItem>) {
        val sorted = sortNotes(list)
        prefs.edit().putString(KEY_NOTES_JSON, json.encodeToString(sorted)).apply()
        _notesFlow.value = sorted
    }

    fun sortNotes(list: List<VenomNoteItem>): List<VenomNoteItem> =
        list.sortedWith(
            compareByDescending<VenomNoteItem> { it.pinned }
                .thenByDescending { it.updatedAtMs }
        )

    fun listAll(): List<VenomNoteItem> = _notesFlow.value

    fun findById(id: String): VenomNoteItem? = _notesFlow.value.firstOrNull { it.id == id }

    fun saveNote(
        id: String? = null,
        title: String,
        content: String,
        category: VenomNoteCategory = VenomNoteCategory.PERSONAL,
        pinned: Boolean = false,
        tags: List<String> = emptyList(),
        source: String = "MANUAL",
        autoFormat: Boolean = true
    ): VenomNoteItem {
        val now = System.currentTimeMillis()
        val cleanedContent = if (autoFormat) {
            VenomKeyboardBridge.beautifyStructuredText(content.trim())
        } else {
            content.trim()
        }
        val cleanTags = tags.map { it.trim().lowercase() }.filter { it.isNotBlank() }.distinct()
        val cleanTitle = title.trim().ifBlank { deriveTitle(cleanedContent) }

        val existing = id?.let { targetId -> _notesFlow.value.firstOrNull { it.id == targetId } }
        val item = if (existing != null) {
            existing.copy(
                title = cleanTitle,
                content = cleanedContent,
                category = category,
                pinned = pinned,
                tags = cleanTags,
                updatedAtMs = now
            )
        } else {
            VenomNoteItem(
                id = UUID.randomUUID().toString(),
                title = cleanTitle,
                content = cleanedContent,
                category = category,
                pinned = pinned,
                tags = cleanTags,
                source = source,
                createdAtMs = now,
                updatedAtMs = now
            )
        }
        val next = _notesFlow.value.filterNot { it.id == item.id } + item
        saveInternal(next)
        return item
    }

    fun appendToNote(id: String, extraText: String, autoFormat: Boolean = true): VenomNoteItem? {
        val existing = findById(id) ?: return null
        val cleanedExtra = if (autoFormat) {
            VenomKeyboardBridge.beautifyStructuredText(extraText.trim())
        } else {
            extraText.trim()
        }
        if (cleanedExtra.isBlank()) return existing
        val merged = if (existing.content.isBlank()) cleanedExtra else "${existing.content}\n\n$cleanedExtra"
        return saveNote(
            id = existing.id,
            title = existing.title,
            content = merged,
            category = existing.category,
            pinned = existing.pinned,
            tags = existing.tags,
            source = existing.source,
            autoFormat = false
        )
    }

    fun togglePin(id: String): VenomNoteItem? {
        val existing = findById(id) ?: return null
        val updated = existing.copy(pinned = !existing.pinned, updatedAtMs = System.currentTimeMillis())
        saveInternal(_notesFlow.value.filterNot { it.id == id } + updated)
        return updated
    }

    fun deleteNote(id: String): Boolean {
        val before = _notesFlow.value.size
        val next = _notesFlow.value.filterNot { it.id == id }
        if (next.size == before) return false
        saveInternal(next)
        return true
    }

    fun search(query: String, category: VenomNoteCategory? = null): List<VenomNoteItem> {
        val q = query.trim().lowercase()
        return _notesFlow.value.filter { item ->
            val catOk = category == null || item.category == category
            val qOk = q.isBlank() ||
                item.title.lowercase().contains(q) ||
                item.content.lowercase().contains(q) ||
                item.tags.any { it.contains(q) }
            catOk && qOk
        }
    }

    fun exportBackupJson(): String =
        json.encodeToString(VenomNotesBackup(notes = _notesFlow.value))

    fun importBackupJson(rawJson: String, merge: Boolean = true): Result<Int> = runCatching {
        val incoming = runCatching {
            json.decodeFromString<VenomNotesBackup>(rawJson).notes
        }.getOrElse {
            json.decodeFromString<List<VenomNoteItem>>(rawJson)
        }
        if (incoming.isEmpty()) return@runCatching 0
        val currentMap = if (merge) _notesFlow.value.associateBy { it.id }.toMutableMap() else mutableMapOf()
        var added = 0
        incoming.forEach { note ->
            if (!currentMap.containsKey(note.id) || (currentMap[note.id]?.updatedAtMs ?: 0L) < note.updatedAtMs) {
                currentMap[note.id] = note
                added++
            }
        }
        saveInternal(currentMap.values.toList())
        added
    }

    fun buildAiContextBlock(): String {
        val items = _notesFlow.value
        if (items.isEmpty()) return ""
        val preview = items.take(8).joinToString("\n") { n ->
            val pinTag = if (n.pinned) "[PIN] " else ""
            "- ${pinTag}${n.normalizedTitle()} (${n.category.label}): ${n.content.replace("\n", " ").take(90)}"
        }
        return "[VENOM NOTES STUDIO — SAVED NOTES (${items.size} total)]\n" +
            preview + "\n" +
            "Rule: When the user asks to write/save/beautify notes or Master Prompts and type them with Venom Keyboard, ALWAYS format cleanly in plain-text (zero raw ** or ##, flush-left bullets, no duplicate restarts) and call venom_keyboard_live_type ONCE."
    }

    private fun deriveTitle(content: String): String {
        val firstLine = content.lineSequence().map { it.trim() }.firstOrNull { it.isNotBlank() }.orEmpty()
        return firstLine.replace("━", "").trim().take(48).ifBlank { "Untitled Note" }
    }

    companion object {
        private const val PREFS_NAME = "venom_notes_studio_prefs"
        private const val KEY_NOTES_JSON = "notes_list_json"
    }
}
