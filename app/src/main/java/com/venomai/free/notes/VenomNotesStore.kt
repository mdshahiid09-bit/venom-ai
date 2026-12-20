package com.venomai.free.notes

import android.content.Context
import android.content.SharedPreferences
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.security.MessageDigest
import java.util.UUID

/**
 * Pure Kotlin undo/redo history stack for the editor.
 */
class NoteUndoHistory(private val maxEntries: Int = 50) {
    private val undoStack = ArrayDeque<String>()
    private val redoStack = ArrayDeque<String>()

    fun record(previousText: String, nextText: String) {
        if (previousText == nextText) return
        if (undoStack.lastOrNull() != previousText) {
            undoStack.addLast(previousText)
            while (undoStack.size > maxEntries) undoStack.removeFirst()
        }
        redoStack.clear()
    }

    fun undo(currentText: String): String? {
        if (undoStack.isEmpty()) return null
        val prev = undoStack.removeLast()
        redoStack.addLast(currentText)
        return prev
    }

    fun redo(currentText: String): String? {
        if (redoStack.isEmpty()) return null
        val next = redoStack.removeLast()
        undoStack.addLast(currentText)
        return next
    }

    fun canUndo(): Boolean = undoStack.isNotEmpty()
    fun canRedo(): Boolean = redoStack.isNotEmpty()
    fun clear() {
        undoStack.clear()
        redoStack.clear()
    }
}

/**
 * 100% local offline JSON store for Venom Notes Studio V2.
 * Supports 30-day Trash auto-purge, Archive, Pin, Folders, Color tones, and salted SHA-256 PIN lock.
 */
class VenomNotesStore(context: Context) {

    companion object {
        private const val PREFS_NAME = "venom_notes_studio_local_v1"
        private const val KEY_NOTES_JSON = "notes_json"
        private const val KEY_PIN_HASH = "notes_lock_pin_hash_v2"
        private const val KEY_PIN_SALT = "notes_lock_pin_salt_v2"
        private const val TRASH_RETENTION_MS = 30L * 24L * 60L * 60L * 1000L

        private val json = Json {
            ignoreUnknownKeys = true
            encodeDefaults = true
            prettyPrint = false
        }

        private fun hashPin(pin: String, salt: String): String {
            val md = MessageDigest.getInstance("SHA-256")
            val digest = md.digest("$salt:$pin".toByteArray(Charsets.UTF_8))
            return digest.joinToString("") { "%02x".format(it) }
        }
    }

    private val prefs: SharedPreferences =
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    private val _notes = MutableStateFlow(loadFromDisk())
    val notesFlow: StateFlow<List<VenomNoteItem>> = _notes.asStateFlow()

    @Synchronized
    private fun loadFromDisk(): List<VenomNoteItem> {
        val raw = prefs.getString(KEY_NOTES_JSON, null).orEmpty()
        if (raw.isBlank()) return emptyList()
        val now = System.currentTimeMillis()
        val parsed = runCatching {
            json.decodeFromString<List<VenomNoteItem>>(raw)
        }.getOrDefault(emptyList())

        // Auto-purge notes left in Trash longer than 30 days
        val cleaned = parsed.filter { note ->
            val t = note.trashedAtMs
            t == null || (now - t) < TRASH_RETENTION_MS
        }
        val sorted = sortNotes(cleaned)
        if (cleaned.size != parsed.size) {
            persistToDisk(sorted)
        }
        return sorted
    }

    private fun sortNotes(list: List<VenomNoteItem>): List<VenomNoteItem> =
        list.sortedWith(
            compareByDescending<VenomNoteItem> { it.pinned && !it.isInTrash }
                .thenByDescending { it.updatedAtMs }
        )

    private fun persistToDisk(list: List<VenomNoteItem>) {
        prefs.edit().putString(KEY_NOTES_JSON, json.encodeToString(list)).apply()
    }

    @Synchronized
    fun upsertNote(
        id: String?,
        title: String,
        content: String,
        category: VenomNoteCategory = VenomNoteCategory.NOTE,
        tags: List<String> = emptyList(),
        pinned: Boolean = false,
        archived: Boolean = false,
        trashedAtMs: Long? = null,
        colorTone: VenomNoteColorTone = VenomNoteColorTone.DEFAULT,
        isLocked: Boolean = false,
        folder: String = "",
        reminderAtMs: Long? = null
    ): VenomNoteItem {
        val now = System.currentTimeMillis()
        val current = _notes.value.toMutableList()
        val existingIdx = if (id.isNullOrBlank()) -1 else current.indexOfFirst { it.id == id }
        val cleanTags = tags.map { it.trim().removePrefix("#") }
            .filter { it.isNotBlank() }
            .distinctBy { it.lowercase() }
            .take(8)

        val item = if (existingIdx >= 0) {
            val prev = current[existingIdx]
            prev.copy(
                title = title.trim(),
                content = content,
                category = category,
                tags = cleanTags,
                pinned = pinned,
                archived = archived,
                trashedAtMs = trashedAtMs,
                colorTone = colorTone,
                isLocked = isLocked,
                folder = folder.trim(),
                reminderAtMs = reminderAtMs,
                updatedAtMs = now
            ).also { current[existingIdx] = it }
        } else {
            VenomNoteItem(
                id = id?.takeIf { it.isNotBlank() } ?: UUID.randomUUID().toString(),
                title = title.trim(),
                content = content,
                category = category,
                tags = cleanTags,
                pinned = pinned,
                archived = archived,
                trashedAtMs = trashedAtMs,
                colorTone = colorTone,
                isLocked = isLocked,
                folder = folder.trim(),
                reminderAtMs = reminderAtMs,
                createdAtMs = now,
                updatedAtMs = now
            ).also { current.add(0, it) }
        }

        val sorted = sortNotes(current)
        _notes.value = sorted
        persistToDisk(sorted)
        return item
    }

    @Synchronized
    fun togglePin(id: String) {
        val current = _notes.value.map {
            if (it.id == id) it.copy(pinned = !it.pinned, updatedAtMs = System.currentTimeMillis()) else it
        }
        val sorted = sortNotes(current)
        _notes.value = sorted
        persistToDisk(sorted)
    }

    @Synchronized
    fun toggleArchive(id: String) {
        val current = _notes.value.map {
            if (it.id == id) it.copy(
                archived = !it.archived,
                pinned = if (!it.archived) false else it.pinned,
                trashedAtMs = null,
                updatedAtMs = System.currentTimeMillis()
            ) else it
        }
        val sorted = sortNotes(current)
        _notes.value = sorted
        persistToDisk(sorted)
    }

    @Synchronized
    fun moveToTrash(id: String) {
        val now = System.currentTimeMillis()
        val current = _notes.value.map {
            if (it.id == id) it.copy(trashedAtMs = now, pinned = false, updatedAtMs = now) else it
        }
        val sorted = sortNotes(current)
        _notes.value = sorted
        persistToDisk(sorted)
    }

    @Synchronized
    fun restoreFromTrash(id: String) {
        val now = System.currentTimeMillis()
        val current = _notes.value.map {
            if (it.id == id) it.copy(trashedAtMs = null, archived = false, updatedAtMs = now) else it
        }
        val sorted = sortNotes(current)
        _notes.value = sorted
        persistToDisk(sorted)
    }

    @Synchronized
    fun deleteForever(id: String) {
        val updated = _notes.value.filterNot { it.id == id }
        _notes.value = updated
        persistToDisk(updated)
    }

    @Synchronized
    fun emptyTrash() {
        val updated = _notes.value.filterNot { it.isInTrash }
        _notes.value = updated
        persistToDisk(updated)
    }

    @Synchronized
    fun toggleLock(id: String) {
        val current = _notes.value.map {
            if (it.id == id) it.copy(isLocked = !it.isLocked, updatedAtMs = System.currentTimeMillis()) else it
        }
        val sorted = sortNotes(current)
        _notes.value = sorted
        persistToDisk(sorted)
    }

    // --- Salted SHA-256 4-digit PIN lock for private notes ---
    fun hasPin(): Boolean =
        !prefs.getString(KEY_PIN_HASH, null).isNullOrBlank()

    fun setPin(pin: String): Boolean {
        if (pin.length != 4 || !pin.all { it.isDigit() }) return false
        val salt = UUID.randomUUID().toString()
        prefs.edit()
            .putString(KEY_PIN_SALT, salt)
            .putString(KEY_PIN_HASH, hashPin(pin, salt))
            .apply()
        return true
    }

    fun verifyPin(pin: String): Boolean {
        val salt = prefs.getString(KEY_PIN_SALT, null) ?: return false
        val expected = prefs.getString(KEY_PIN_HASH, null) ?: return false
        return hashPin(pin, salt) == expected
    }

    fun clearPin() {
        prefs.edit().remove(KEY_PIN_HASH).remove(KEY_PIN_SALT).apply()
        val unlocked = _notes.value.map { it.copy(isLocked = false) }
        _notes.value = unlocked
        persistToDisk(unlocked)
    }

    fun exportAllJson(): String = json.encodeToString(_notes.value)

    fun buildAiContextBlock(limit: Int = 5): String {
        val active = _notes.value.filter { !it.isInTrash && !it.archived && !it.isLocked }.take(limit)
        if (active.isEmpty()) return ""
        return buildString {
            appendLine("[VENOM NOTES STUDIO - LOCAL OFFLINE CONTEXT]")
            active.forEach { n ->
                val snippet = n.content.replace("\n", " ").trim().take(120)
                appendLine("- ${n.normalizedTitle()} (${n.category.label}): $snippet")
            }
        }.trim()
    }

    fun trashDaysRemaining(note: VenomNoteItem): Int {
        val t = note.trashedAtMs ?: return 30
        val remainingMs = TRASH_RETENTION_MS - (System.currentTimeMillis() - t)
        return (remainingMs / (24L * 60L * 60L * 1000L)).toInt().coerceIn(0, 30)
    }
}
