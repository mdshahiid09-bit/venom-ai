package com.venomai.free.notes

import android.content.ContentValues
import android.content.Context
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import com.venomai.free.keyboard.LiveTypeGateResult
import com.venomai.free.keyboard.VenomKeyboardBridge
import kotlinx.coroutines.flow.StateFlow
import java.io.File
import java.nio.charset.StandardCharsets

/**
 * Process-wide singleton access to Venom Notes Studio.
 * Supports clean plain-text formatting, Markdown (.md) & .txt export straight to File Manager
 * (Downloads/VenomNotes/), and 1-tap Venom Keyboard live typing.
 */
object VenomNotesRuntime {

    private var storeRef: VenomNotesStore? = null

    @Synchronized
    fun store(context: Context): VenomNotesStore {
        val existing = storeRef
        if (existing != null) return existing
        return VenomNotesStore(context.applicationContext).also { storeRef = it }
    }

    fun notesFlow(context: Context): StateFlow<List<VenomNoteItem>> = store(context).notesFlow

    fun safeFileName(title: String, extension: String): String {
        val cleanExt = extension.trim().trimStart('.').lowercase().ifBlank { "txt" }
        val base = title.trim()
            .replace(Regex("[^A-Za-z0-9._ -]+"), "_")
            .replace(Regex("[\\s_]+"), "_")
            .trim('_', '.', '-')
            .take(48)
            .ifBlank { "Venom_Note_${System.currentTimeMillis()}" }
        return "$base.$cleanExt"
    }

    fun buildFormattedExportText(title: String, body: String): String {
        val cleanTitle = title.trim()
        val cleanBody = VenomKeyboardBridge.beautifyStructuredText(body.trim())
        return if (cleanTitle.isNotBlank() && !cleanBody.startsWith(cleanTitle.uppercase())) {
            val header = "${cleanTitle.uppercase()}\n━━━━━━━━━━━━━━━━━━━━━━━━━━"
            if (cleanBody.isBlank()) header else "$header\n\n$cleanBody"
        } else {
            cleanBody
        }
    }

    fun buildMarkdownExportText(title: String, body: String): String {
        val cleanTitle = title.trim().ifBlank { "Venom Note" }
        val cleanBody = body.replace("\r\n", "\n").replace("\r", "\n").trim()
        if (cleanBody.isBlank()) return "# $cleanTitle\n"
        val out = mutableListOf<String>()
        if (!cleanBody.startsWith("# ")) {
            out.add("# $cleanTitle")
            out.add("")
        }
        cleanBody.split("\n").forEach { rawLine ->
            val t = rawLine.trim()
            when {
                t.isBlank() -> if (out.isNotEmpty() && out.last().isNotEmpty()) out.add("")
                t.all { it == '━' || it == '─' || it == '=' } -> Unit
                t.startsWith("▸ ") -> {
                    if (out.isNotEmpty() && out.last().isNotEmpty()) out.add("")
                    out.add("## ${t.removePrefix("▸ ").trim()}")
                }
                t.startsWith("• ") -> out.add("- ${t.removePrefix("• ").trim()}")
                else -> out.add(t)
            }
        }
        return out.joinToString("\n").trim() + "\n"
    }

    /**
     * Saves a note as .txt or .md directly into File Manager: Downloads/VenomNotes/<name>.<ext>.
     * Uses MediaStore on Android 10+ (zero runtime permission needed) with safe fallback on Android 8-9.
     */
    fun saveNoteToFileManager(
        context: Context,
        title: String,
        body: String,
        extension: String
    ): Result<String> = runCatching {
        val ext = extension.trim().trimStart('.').lowercase().let { if (it == "md") "md" else "txt" }
        val fileName = safeFileName(title, ext)
        val mime = if (ext == "md") "text/markdown" else "text/plain"
        val content = if (ext == "md") {
            buildMarkdownExportText(title, body)
        } else {
            buildFormattedExportText(title, body)
        }
        val bytes = content.toByteArray(StandardCharsets.UTF_8)

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val resolver = context.contentResolver
            val values = ContentValues().apply {
                put(MediaStore.Downloads.DISPLAY_NAME, fileName)
                put(MediaStore.Downloads.MIME_TYPE, mime)
                put(MediaStore.Downloads.RELATIVE_PATH, "${Environment.DIRECTORY_DOWNLOADS}/VenomNotes")
                put(MediaStore.Downloads.IS_PENDING, 1)
            }
            val uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
                ?: error("Could not create file in Downloads/VenomNotes")
            resolver.openOutputStream(uri)?.use { os ->
                os.write(bytes)
                os.flush()
            } ?: error("Could not open output stream")
            values.clear()
            values.put(MediaStore.Downloads.IS_PENDING, 0)
            resolver.update(uri, values, null, null)
            "Downloads/VenomNotes/$fileName"
        } else {
            val dir = File(
                context.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS) ?: context.filesDir,
                "VenomNotes"
            )
            if (!dir.exists()) dir.mkdirs()
            val outFile = File(dir, fileName)
            outFile.writeBytes(bytes)
            outFile.absolutePath
        }
    }

    fun sendToVenomKeyboard(
        title: String,
        body: String,
        isPaidPlan: Boolean
    ): LiveTypeGateResult {
        val formatted = buildFormattedExportText(title, body)
        return VenomKeyboardBridge.enqueueLiveType(
            text = formatted,
            isPaidPlan = isPaidPlan
        )
    }

    fun buildAiContextBlock(context: Context): String =
        store(context).buildAiContextBlock()
}
