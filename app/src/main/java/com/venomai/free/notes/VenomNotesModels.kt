package com.venomai.free.notes

import kotlinx.serialization.Serializable

@Serializable
enum class VenomNoteCategory(val label: String) {
    PROMPT("Prompt"),
    IDEA("Idea"),
    TASK("Task"),
    CODE("Code"),
    PERSONAL("Personal")
}

@Serializable
data class VenomNoteItem(
    val id: String,
    val title: String,
    val content: String,
    val category: VenomNoteCategory = VenomNoteCategory.PERSONAL,
    val pinned: Boolean = false,
    val tags: List<String> = emptyList(),
    val source: String = "MANUAL",
    val createdAtMs: Long = System.currentTimeMillis(),
    val updatedAtMs: Long = System.currentTimeMillis()
) {
    fun normalizedTitle(): String = title.trim().ifBlank { "Untitled Note" }
}

@Serializable
data class VenomNotesBackup(
    val schemaVersion: String = "1.0.0",
    val exportedAtMs: Long = System.currentTimeMillis(),
    val notes: List<VenomNoteItem> = emptyList()
)
