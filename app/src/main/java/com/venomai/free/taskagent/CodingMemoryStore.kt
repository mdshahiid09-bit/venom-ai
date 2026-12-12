package com.venomai.free.taskagent

import android.content.Context
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File
import java.util.UUID

@Serializable
data class CodingMemoryEntry(
    val id: String = UUID.randomUUID().toString(),
    val scope: String = "GLOBAL", // "GLOBAL" or project name (e.g. "venom_sandbox", "venom-ai")
    val category: String = "PREFERENCE", // "STYLE", "ARCHITECTURE", "FILE_HISTORY", "PREFERENCE"
    val content: String,
    val updatedAtMs: Long = System.currentTimeMillis()
)

/**
 * Persistent Global + Per-Project Long-Term Coding Memory for Venom AI Tasks & Antigravity CLI.
 * Automatically learns project structure, created/edited files, tech stack, and coding preferences
 * across restarts, and injects concise memory context into every coding task.
 */
class CodingMemoryStore(context: Context) {

    private val json = Json {
        ignoreUnknownKeys = true
        prettyPrint = true
        encodeDefaults = true
    }

    private val file = File(context.applicationContext.filesDir, "venom_coding_memory.json")

    @Synchronized
    fun getAll(): List<CodingMemoryEntry> {
        if (!file.exists()) return emptyList()
        return runCatching {
            json.decodeFromString<List<CodingMemoryEntry>>(file.readText(Charsets.UTF_8))
        }.getOrDefault(emptyList())
    }

    @Synchronized
    private fun saveAll(entries: List<CodingMemoryEntry>) {
        runCatching {
            file.writeText(json.encodeToString(entries.takeLast(60)), Charsets.UTF_8)
        }
    }

    @Synchronized
    fun addNote(scope: String, category: String, content: String): List<CodingMemoryEntry> {
        val clean = content.trim()
        if (clean.isBlank()) return getAll()
        val normScope = scope.trim().ifBlank { "GLOBAL" }
        val current = getAll().toMutableList()
        // Deduplicate near-identical notes in the same scope
        current.removeAll { it.scope.equals(normScope, ignoreCase = true) && it.content.equals(clean, ignoreCase = true) }
        current += CodingMemoryEntry(
            scope = normScope,
            category = category.trim().uppercase().ifBlank { "PREFERENCE" },
            content = clean.take(300),
            updatedAtMs = System.currentTimeMillis()
        )
        saveAll(current)
        return getAll()
    }

    @Synchronized
    fun deleteNote(id: String): List<CodingMemoryEntry> {
        val updated = getAll().filterNot { it.id == id }
        saveAll(updated)
        return updated
    }

    @Synchronized
    fun clearAll(): List<CodingMemoryEntry> {
        runCatching { if (file.exists()) file.delete() }
        return emptyList()
    }

    @Synchronized
    fun recordCodingExperience(
        projectName: String,
        userPrompt: String,
        touchedFiles: List<String>
    ): List<CodingMemoryEntry> {
        val scope = projectName.trim().ifBlank { "venom_sandbox" }
        val current = getAll().toMutableList()
        if (touchedFiles.isNotEmpty()) {
            val fileList = touchedFiles.distinct().take(6).joinToString(", ")
            val note = "Worked on [$fileList] for: ${userPrompt.trim().take(120)}"
            current.removeAll { it.scope.equals(scope, true) && it.category == "FILE_HISTORY" && it.content.contains(fileList) }
            current += CodingMemoryEntry(
                scope = scope,
                category = "FILE_HISTORY",
                content = note.take(260),
                updatedAtMs = System.currentTimeMillis()
            )
            saveAll(current)
        }
        return getAll()
    }

    fun buildPromptBlock(activeProject: String): String {
        val entries = getAll()
        if (entries.isEmpty()) return ""
        val globalNotes = entries.filter { it.scope.equals("GLOBAL", ignoreCase = true) }.takeLast(8)
        val projectNotes = entries.filter { it.scope.equals(activeProject, ignoreCase = true) }.takeLast(8)
        if (globalNotes.isEmpty() && projectNotes.isEmpty()) return ""

        return buildString {
            append("\n[LONG-TERM CODING & PROJECT MEMORY]\n")
            if (globalNotes.isNotEmpty()) {
                append("Global Coding Style & Preferences:\n")
                globalNotes.forEach { append("- [${it.category}] ${it.content}\n") }
            }
            if (projectNotes.isNotEmpty()) {
                append("Active Project ('$activeProject') History & Architecture:\n")
                projectNotes.forEach { append("- [${it.category}] ${it.content}\n") }
            }
        }
    }
}
