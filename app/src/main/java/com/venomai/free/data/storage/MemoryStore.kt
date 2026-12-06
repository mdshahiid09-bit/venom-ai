package com.venomai.free.data.storage

import android.content.Context
import com.venomai.free.data.model.MemoryEntry
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File
import java.util.UUID

class MemoryStore(context: Context) {

    private val filesDir = context.applicationContext.filesDir
    private val memoryFile = File(filesDir, "memory.json")
    private val tempFile = File(filesDir, "memory.json.tmp")

    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
        prettyPrint = true
    }

    private val lock = Any()

    fun all(): List<MemoryEntry> = synchronized(lock) {
        readInternal()
    }

    fun add(text: String): MemoryEntry = synchronized(lock) {
        val cleaned = text.trim()
        val current = readInternal().toMutableList()
        // Replace near-identical entry if already present
        current.removeAll { it.text.equals(cleaned, ignoreCase = true) }
        val entry = MemoryEntry(
            id = UUID.randomUUID().toString(),
            text = cleaned,
            timestampMs = System.currentTimeMillis()
        )
        current.add(entry)
        while (current.size > MAX_MEMORIES) {
            current.removeAt(0)
        }
        writeAtomic(current)
        entry
    }

    fun remove(about: String): List<MemoryEntry> = synchronized(lock) {
        val needle = about.trim()
        if (needle.isEmpty()) return emptyList()
        val current = readInternal().toMutableList()
        val removed = current.filter { it.text.contains(needle, ignoreCase = true) }
        if (removed.isNotEmpty()) {
            current.removeAll(removed.toSet())
            writeAtomic(current)
        }
        removed
    }

    fun removeById(id: String): Boolean = synchronized(lock) {
        val current = readInternal().toMutableList()
        val removed = current.removeAll { it.id == id }
        if (removed) {
            writeAtomic(current)
        }
        removed
    }

    fun clearAll() = synchronized(lock) {
        if (memoryFile.exists()) memoryFile.delete()
        if (tempFile.exists()) tempFile.delete()
    }

    private fun readInternal(): List<MemoryEntry> {
        return try {
            if (!memoryFile.exists()) return emptyList()
            val raw = memoryFile.readText(Charsets.UTF_8)
            if (raw.isBlank()) emptyList() else json.decodeFromString(raw)
        } catch (_: Exception) {
            emptyList()
        }
    }

    private fun writeAtomic(entries: List<MemoryEntry>) {
        try {
            val encoded = json.encodeToString(entries)
            tempFile.writeText(encoded, Charsets.UTF_8)
            if (memoryFile.exists()) {
                memoryFile.delete()
            }
            if (!tempFile.renameTo(memoryFile)) {
                memoryFile.writeText(encoded, Charsets.UTF_8)
                tempFile.delete()
            }
        } catch (_: Exception) {
            // Non-fatal
        }
    }

    companion object {
        private const val MAX_MEMORIES = 50
    }
}
