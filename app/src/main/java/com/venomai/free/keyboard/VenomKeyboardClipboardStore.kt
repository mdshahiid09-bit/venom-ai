package com.venomai.free.keyboard

import android.content.Context
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File
import java.util.UUID

@Serializable
data class ClipboardClipItem(
    val id: String = UUID.randomUUID().toString(),
    val text: String,
    val timestampMs: Long = System.currentTimeMillis(),
    val pinned: Boolean = false
)

sealed class ClipboardAddResult {
    data class Saved(val entries: List<ClipboardClipItem>) : ClipboardAddResult()
    data class TooLarge(val length: Int, val maxChars: Int) : ClipboardAddResult()
    data object Skipped : ClipboardAddResult()
}

/**
 * File-based persistent clipboard manager supporting at least 10,000 characters per item
 * without SharedPreferences bloat or silent truncation.
 * Pinned clips are never auto-deleted.
 */
object VenomKeyboardClipboardStore {
    const val MAX_CHARS_PER_ITEM = 10_000
    private const val MAX_UNPINNED_ITEMS = 40
    private const val STORE_FILE_NAME = "venom_kb_clipboard_v2.json"

    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    @Volatile private var loaded = false
    private var storeFile: File? = null
    private val items = mutableListOf<ClipboardClipItem>()

    @Synchronized
    fun init(context: Context) {
        if (loaded) return
        val file = File(context.applicationContext.filesDir, STORE_FILE_NAME)
        storeFile = file
        if (file.exists()) {
            runCatching {
                val raw = file.readText(Charsets.UTF_8)
                if (raw.isNotBlank()) {
                    items.clear()
                    items.addAll(json.decodeFromString<List<ClipboardClipItem>>(raw))
                }
            }
        }
        sortAndTrim()
        loaded = true
    }

    private fun sortAndTrim() {
        val pinned = items.filter { it.pinned }.sortedByDescending { it.timestampMs }
        val unpinned = items.filterNot { it.pinned }
            .sortedByDescending { it.timestampMs }
            .take(MAX_UNPINNED_ITEMS)
        items.clear()
        items.addAll(pinned)
        items.addAll(unpinned)
    }

    private fun persist() {
        val file = storeFile ?: return
        runCatching {
            val tmp = File(file.parentFile, "$STORE_FILE_NAME.tmp")
            tmp.writeText(json.encodeToString(items.toList()), Charsets.UTF_8)
            tmp.renameTo(file)
        }
    }

    @Synchronized
    fun entries(): List<ClipboardClipItem> = items.toList()

    @Synchronized
    fun addClip(rawText: String?): ClipboardAddResult {
        val text = rawText ?: return ClipboardAddResult.Skipped
        if (text.isEmpty() || text.isBlank()) return ClipboardAddResult.Skipped
        if (text.length > MAX_CHARS_PER_ITEM) {
            return ClipboardAddResult.TooLarge(text.length, MAX_CHARS_PER_ITEM)
        }
        val existingIdx = items.indexOfFirst { it.text == text }
        if (existingIdx >= 0) {
            val existing = items.removeAt(existingIdx)
            items.add(0, existing.copy(timestampMs = System.currentTimeMillis()))
        } else {
            items.add(
                0,
                ClipboardClipItem(
                    id = UUID.randomUUID().toString(),
                    text = text,
                    timestampMs = System.currentTimeMillis(),
                    pinned = false
                )
            )
        }
        sortAndTrim()
        persist()
        return ClipboardAddResult.Saved(items.toList())
    }

    @Synchronized
    fun togglePin(idOrText: String): List<ClipboardClipItem> {
        val idx = items.indexOfFirst { it.id == idOrText || it.text == idOrText }
        if (idx >= 0) {
            val cur = items[idx]
            items[idx] = cur.copy(pinned = !cur.pinned, timestampMs = System.currentTimeMillis())
            sortAndTrim()
            persist()
        }
        return items.toList()
    }

    @Synchronized
    fun removeClip(idOrText: String): List<ClipboardClipItem> {
        items.removeAll { it.id == idOrText || it.text == idOrText }
        persist()
        return items.toList()
    }

    @Synchronized
    fun clearUnpinned(): List<ClipboardClipItem> {
        items.removeAll { !it.pinned }
        persist()
        return items.toList()
    }

    @Synchronized
    fun clearAll(): List<ClipboardClipItem> {
        items.clear()
        persist()
        return emptyList()
    }
}
