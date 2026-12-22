package com.venomai.free.data.storage

import android.content.Context
import android.util.Log
import com.venomai.free.data.model.MemoryCategories
import com.venomai.free.data.model.MemoryEntry
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File
import java.util.UUID

data class MemoryAddOutcome(
    val entry: MemoryEntry?,
    val wasDuplicateUpdated: Boolean = false,
    val limitReached: Boolean = false,
    val blockedManualOverwrite: Boolean = false
)

class MemoryStore internal constructor(
    private val filesDir: File
) {

    constructor(context: Context) : this(context.applicationContext.filesDir)

    private val memoryFile = File(filesDir, "memory.json")
    private val tempFile = File(filesDir, "memory.json.tmp")

    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
        prettyPrint = true
    }

    private val lock = Any()

    fun all(categoryFilter: String? = null): List<MemoryEntry> = synchronized(lock) {
        val list = readAndMigrateIfNeeded()
        if (categoryFilter.isNullOrBlank() || categoryFilter.equals("All", ignoreCase = true)) {
            list
        } else {
            val normCat = MemoryCategories.normalize(categoryFilter)
            list.filter { it.category.equals(normCat, ignoreCase = true) }
        }
    }

    fun search(query: String, categoryFilter: String? = null): List<MemoryEntry> = synchronized(lock) {
        val base = all(categoryFilter)
        val q = query.trim()
        if (q.isEmpty()) base
        else base.filter {
            it.text.contains(q, ignoreCase = true) || it.category.contains(q, ignoreCase = true)
        }
    }

    fun containsNormalized(text: String, excludeId: String? = null): Boolean = synchronized(lock) {
        val normalizedKey = normalizeForDedup(text)
        if (normalizedKey.isEmpty()) return false
        readAndMigrateIfNeeded().any {
            (excludeId == null || it.id != excludeId) && normalizeForDedup(it.text) == normalizedKey
        }
    }

    fun findMatching(about: String): List<MemoryEntry> = synchronized(lock) {
        val needle = about.trim()
        if (needle.isEmpty()) return emptyList()
        val current = readAndMigrateIfNeeded()
        val exact = current.filter { it.text.equals(needle, ignoreCase = true) }
        if (exact.isNotEmpty()) {
            exact
        } else {
            current.filter {
                it.text.contains(needle, ignoreCase = true) ||
                    it.category.equals(needle, ignoreCase = true)
            }
        }
    }

    fun add(
        text: String,
        category: String? = null,
        isManual: Boolean = false,
        maxLimit: Int = MAX_MEMORIES
    ): MemoryAddOutcome = synchronized(lock) {
        val cleaned = text.trim()
        if (cleaned.isEmpty()) {
            return MemoryAddOutcome(entry = null)
        }
        val normCategory = MemoryCategories.normalize(category)
        val now = System.currentTimeMillis()
        val current = readAndMigrateIfNeeded().toMutableList()

        val normalizedKey = normalizeForDedup(cleaned)
        val existingIndex = current.indexOfFirst { normalizeForDedup(it.text) == normalizedKey }

        if (existingIndex >= 0) {
            val existing = current[existingIndex]
            if (!isManual && existing.isManual) {
                return MemoryAddOutcome(
                    entry = existing,
                    blockedManualOverwrite = true
                )
            }
            val updated = existing.copy(
                text = cleaned,
                category = if (!category.isNullOrBlank()) normCategory else existing.category,
                updatedAt = now,
                timestampMs = now,
                isManual = existing.isManual || isManual
            )
            current[existingIndex] = updated
            writeAtomic(current)
            return MemoryAddOutcome(updated, wasDuplicateUpdated = true)
        }

        val effectiveLimit = maxLimit.coerceAtLeast(MAX_MEMORIES)
        if (current.size >= effectiveLimit) {
            return MemoryAddOutcome(
                entry = null,
                limitReached = true
            )
        }

        val entry = MemoryEntry(
            id = UUID.randomUUID().toString(),
            text = cleaned,
            category = normCategory,
            createdAt = now,
            updatedAt = now,
            timestampMs = now,
            isManual = isManual
        )
        current.add(entry)
        writeAtomic(current)
        MemoryAddOutcome(entry, wasDuplicateUpdated = false)
    }

    fun update(id: String, newText: String, newCategory: String): Boolean = synchronized(lock) {
        val cleaned = newText.trim()
        if (cleaned.isEmpty()) return false
        val normCat = MemoryCategories.normalize(newCategory)
        val now = System.currentTimeMillis()
        val current = readAndMigrateIfNeeded().toMutableList()
        val idx = current.indexOfFirst { it.id == id }
        if (idx < 0) return false

        val normalizedKey = normalizeForDedup(cleaned)
        if (current.any { it.id != id && normalizeForDedup(it.text) == normalizedKey }) {
            return false
        }

        val old = current[idx]
        current[idx] = old.copy(
            text = cleaned,
            category = normCat,
            updatedAt = now,
            timestampMs = now
        )
        writeAtomic(current)
        true
    }

    fun remove(about: String, includeManual: Boolean = false): List<MemoryEntry> = synchronized(lock) {
        val needle = about.trim()
        if (needle.isEmpty()) return emptyList()
        val current = readAndMigrateIfNeeded().toMutableList()
        val candidates = if (includeManual) current else current.filter { !it.isManual }

        // Exact match first, then partial case-insensitive match
        val exact = candidates.filter { it.text.equals(needle, ignoreCase = true) }
        val toRemove = if (exact.isNotEmpty()) {
            exact
        } else {
            candidates.filter {
                it.text.contains(needle, ignoreCase = true) ||
                    it.category.equals(needle, ignoreCase = true)
            }
        }

        if (toRemove.isNotEmpty()) {
            current.removeAll(toRemove.toSet())
            writeAtomic(current)
        }
        toRemove
    }

    fun removeById(id: String): Boolean = synchronized(lock) {
        val current = readAndMigrateIfNeeded().toMutableList()
        val removed = current.removeAll { it.id == id }
        if (removed) writeAtomic(current)
        removed
    }

    fun clearAll() = synchronized(lock) {
        if (memoryFile.exists()) memoryFile.delete()
        if (tempFile.exists()) tempFile.delete()
    }

    private fun readAndMigrateIfNeeded(): List<MemoryEntry> {
        return try {
            if (!memoryFile.exists()) return emptyList()
            val raw = memoryFile.readText(Charsets.UTF_8)
            if (raw.isBlank()) return emptyList()

            val parsed: List<MemoryEntry> = json.decodeFromString(raw)
            var needsMigration = false
            val migrated = parsed.map { entry ->
                val cat = MemoryCategories.normalize(entry.category)
                val created = when {
                    entry.createdAt > 0L -> entry.createdAt
                    entry.timestampMs > 0L -> entry.timestampMs
                    else -> System.currentTimeMillis()
                }
                val updated = when {
                    entry.updatedAt > 0L -> entry.updatedAt
                    else -> created
                }
                if (entry.createdAt == 0L || entry.updatedAt == 0L || entry.category != cat) {
                    needsMigration = true
                    entry.copy(category = cat, createdAt = created, updatedAt = updated, timestampMs = updated)
                } else {
                    entry
                }
            }
            if (needsMigration) {
                writeAtomic(migrated)
            }
            migrated
        } catch (_: Exception) {
            emptyList()
        }
    }

    fun replaceAllSafely(entries: List<MemoryEntry>) = synchronized(lock) {
        writeAtomic(entries)
    }

    private fun writeAtomic(entries: List<MemoryEntry>) {
        try {
            val encoded = json.encodeToString(entries)
            tempFile.writeText(encoded, Charsets.UTF_8)
            if (memoryFile.exists()) memoryFile.delete()
            if (!tempFile.renameTo(memoryFile)) {
                memoryFile.writeText(encoded, Charsets.UTF_8)
                tempFile.delete()
            }
        } catch (e: Exception) {
            Log.w("MemoryStore", "persist memories failed", e)
        }
    }

    companion object {
        const val MAX_MEMORIES = 200
        const val MAX_MEMORIES_ADMIN = 500

        fun normalizeForDedup(text: String): String {
            return text.lowercase().replace(Regex("\\s+"), " ").trim().trimEnd('.', '!', '?')
        }
    }
}
