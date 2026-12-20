package com.venomai.free.notes

import kotlinx.serialization.Serializable

@Serializable
enum class VenomNoteCategory(val label: String) {
    NOTE("Note"),
    PROMPT("Prompt"),
    IDEA("Idea"),
    TODO("Checklist"),
    MEETING("Meeting"),
    CODE("Code")
}

@Serializable
enum class VenomNoteColorTone(val label: String, val cardHex: Long, val borderHex: Long) {
    DEFAULT("Charcoal", 0xFF242426L, 0xFF38383AL),
    AMBER("Amber", 0xFF2D2518L, 0xFF5A4520L),
    SLATE("Slate", 0xFF20262EL, 0xFF354252L),
    SAGE("Sage", 0xFF1E2924L, 0xFF324A3FL),
    ROSE("Rose", 0xFF2C2023L, 0xFF52353BL),
    NAVY("Midnight", 0xFF1E2130L, 0xFF363D5CL)
}

enum class NotesTabFilter(val label: String) {
    ALL("All"),
    PINNED("Pinned"),
    ARCHIVE("Archive"),
    TRASH("Trash")
}

/**
 * Local-only offline note record stored in app-private JSON (zero Firebase RTDB drift).
 * All newly added V2 fields have defaults so V1 JSON notes migrate seamlessly.
 */
@Serializable
data class VenomNoteItem(
    val id: String,
    val title: String,
    val content: String,
    val category: VenomNoteCategory = VenomNoteCategory.NOTE,
    val tags: List<String> = emptyList(),
    val pinned: Boolean = false,
    val archived: Boolean = false,
    val trashedAtMs: Long? = null,
    val colorTone: VenomNoteColorTone = VenomNoteColorTone.DEFAULT,
    val isLocked: Boolean = false,
    val folder: String = "",
    val reminderAtMs: Long? = null,
    val createdAtMs: Long = System.currentTimeMillis(),
    val updatedAtMs: Long = System.currentTimeMillis()
) {
    fun normalizedTitle(): String = title.trim().ifBlank { "Untitled Note" }

    val isInTrash: Boolean get() = trashedAtMs != null

    fun checklistStats(): Pair<Int, Int> {
        var done = 0
        var total = 0
        content.lineSequence().forEach { line ->
            val t = line.trimStart()
            when {
                t.startsWith("- [x] ") || t.startsWith("- [X] ") || t.startsWith("☑ ") -> {
                    total++
                    done++
                }
                t.startsWith("- [ ] ") || t.startsWith("☐ ") -> {
                    total++
                }
            }
        }
        return done to total
    }

    fun wordCount(): Int {
        val trimmed = content.trim()
        if (trimmed.isEmpty()) return 0
        return trimmed.split(Regex("\\s+")).count { it.isNotBlank() }
    }

    fun charCount(): Int = content.length
}
