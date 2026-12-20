package com.venomai.free.notes

import android.content.ContentValues
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import com.venomai.free.keyboard.LiveTypeGateResult
import com.venomai.free.keyboard.VenomKeyboardBridge
import kotlinx.coroutines.flow.StateFlow
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.charset.StandardCharsets

/**
 * Process-wide singleton access to Venom Notes Studio V2.
 * Supports .txt, .md, and printable .pdf export straight to File Manager (Downloads/VenomNotes/),
 * interactive checklist toggling, on-device AI formatting/auto-title/summary, and Venom Keyboard Live Type.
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
     * Generates a clean, printable multi-page PDF document with gold accent header rule.
     */
    fun buildPdfBytes(title: String, body: String): ByteArray {
        val doc = PdfDocument()
        val pageWidth = 595 // A4 points
        val pageHeight = 842
        val margin = 44f
        val contentWidth = pageWidth - margin * 2

        val titlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#1C1C1E")
            textSize = 20f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val accentPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#D4961C")
            strokeWidth = 2.5f
        }
        val bodyPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#2B2B2E")
            textSize = 11.5f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.NORMAL)
        }
        val headingPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#1C1C1E")
            textSize = 13.5f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val footerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#8E8E93")
            textSize = 9f
        }

        val cleanTitle = title.trim().ifBlank { "Venom Note" }
        val formatted = buildFormattedExportText("", body)
        val rawLines = formatted.replace("\r\n", "\n").split("\n")

        var pageNum = 1
        var page = doc.startPage(PdfDocument.PageInfo.Builder(pageWidth, pageHeight, pageNum).create())
        var canvas: Canvas = page.canvas
        var y = margin + 22f

        canvas.drawText(cleanTitle, margin, y, titlePaint)
        y += 10f
        canvas.drawLine(margin, y, pageWidth - margin, y, accentPaint)
        y += 22f

        fun newPage() {
            canvas.drawText("Venom Notes Studio • Page $pageNum", margin, pageHeight - 24f, footerPaint)
            doc.finishPage(page)
            pageNum++
            page = doc.startPage(PdfDocument.PageInfo.Builder(pageWidth, pageHeight, pageNum).create())
            canvas = page.canvas
            y = margin + 14f
        }

        fun wrapAndDraw(text: String, paint: Paint, lineHeight: Float) {
            if (text.isBlank()) {
                y += lineHeight * 0.55f
                if (y > pageHeight - margin - 20f) newPage()
                return
            }
            val words = text.split(" ")
            var line = ""
            for (word in words) {
                val candidate = if (line.isEmpty()) word else "$line $word"
                if (paint.measureText(candidate) > contentWidth && line.isNotEmpty()) {
                    if (y > pageHeight - margin - 20f) newPage()
                    canvas.drawText(line, margin, y, paint)
                    y += lineHeight
                    line = word
                } else {
                    line = candidate
                }
            }
            if (line.isNotEmpty()) {
                if (y > pageHeight - margin - 20f) newPage()
                canvas.drawText(line, margin, y, paint)
                y += lineHeight
            }
        }

        for (raw in rawLines) {
            val t = raw.trim()
            when {
                t.all { it == '━' || it == '─' || it == '=' } -> {
                    canvas.drawLine(margin, y - 4f, pageWidth - margin, y - 4f, accentPaint)
                    y += 8f
                }
                t.startsWith("▸ ") || t.startsWith("## ") -> {
                    y += 6f
                    wrapAndDraw(t.removePrefix("▸ ").removePrefix("## ").trim(), headingPaint, 18f)
                }
                else -> wrapAndDraw(t, bodyPaint, 16f)
            }
        }

        canvas.drawText("Venom Notes Studio • Page $pageNum", margin, pageHeight - 24f, footerPaint)
        doc.finishPage(page)

        val baos = ByteArrayOutputStream()
        doc.writeTo(baos)
        doc.close()
        return baos.toByteArray()
    }

    /**
     * Saves a note as .txt, .md, or .pdf directly into File Manager: Downloads/VenomNotes/<name>.<ext>.
     * Returns pair of (humanReadablePath, contentUriOrNull).
     */
    fun saveNoteToFileManager(
        context: Context,
        title: String,
        body: String,
        extension: String
    ): Result<Pair<String, Uri?>> = runCatching {
        val ext = when (extension.trim().trimStart('.').lowercase()) {
            "md" -> "md"
            "pdf" -> "pdf"
            else -> "txt"
        }
        val fileName = safeFileName(title, ext)
        val mime = when (ext) {
            "md" -> "text/markdown"
            "pdf" -> "application/pdf"
            else -> "text/plain"
        }
        val bytes = when (ext) {
            "pdf" -> buildPdfBytes(title, body)
            "md" -> buildMarkdownExportText(title, body).toByteArray(StandardCharsets.UTF_8)
            else -> buildFormattedExportText(title, body).toByteArray(StandardCharsets.UTF_8)
        }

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
            "Downloads/VenomNotes/$fileName" to uri
        } else {
            val dir = File(
                context.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS) ?: context.filesDir,
                "VenomNotes"
            )
            if (!dir.exists()) dir.mkdirs()
            val outFile = File(dir, fileName)
            outFile.writeBytes(bytes)
            outFile.absolutePath to Uri.fromFile(outFile)
        }
    }

    /**
     * Generates a clean, smart title from the first meaningful line of note content.
     */
    fun autoTitleFromContent(body: String): String {
        val firstLine = body.lineSequence()
            .map { it.trim() }
            .firstOrNull { it.isNotBlank() && !it.all { c -> c == '━' || c == '─' || c == '-' || c == '=' } }
            ?: return "Untitled Note"
        val cleaned = firstLine
            .removePrefix("### ").removePrefix("## ").removePrefix("# ")
            .removePrefix("- [ ] ").removePrefix("- [x] ").removePrefix("- [X] ")
            .removePrefix("- ").removePrefix("• ").removePrefix("▸ ")
            .replace("**", "").replace("__", "").replace("`", "")
            .trim()
        return cleaned.take(46).ifBlank { "Untitled Note" }
    }

    /**
     * Creates a concise on-device bullet summary (headings + first key points).
     */
    fun buildQuickSummary(title: String, body: String): String {
        val lines = body.lineSequence().map { it.trim() }.filter { it.isNotBlank() }.toList()
        if (lines.isEmpty()) return "Nothing to summarize yet."
        val keyPoints = mutableListOf<String>()
        lines.forEach { l ->
            when {
                l.startsWith("# ") || l.startsWith("## ") || l.startsWith("▸ ") -> {
                    val h = l.removePrefix("## ").removePrefix("# ").removePrefix("▸ ").trim()
                    if (h.isNotBlank()) keyPoints.add("• Topic: $h")
                }
                l.startsWith("- [ ] ") || l.startsWith("- [x] ") || l.startsWith("- ") || l.startsWith("• ") -> {
                    val p = l.removePrefix("- [ ] ").removePrefix("- [x] ").removePrefix("- ").removePrefix("• ")
                        .replace("**", "").trim()
                    if (p.isNotBlank()) keyPoints.add("• ${p.take(90)}")
                }
                keyPoints.size < 3 && l.length > 18 -> {
                    keyPoints.add("• ${l.replace("**", "").take(90)}")
                }
            }
        }
        val finalPoints = keyPoints.distinct().take(5)
        val header = if (title.isNotBlank()) "Summary — ${title.trim()}" else "Quick Summary"
        return "$header\n" + finalPoints.joinToString("\n").ifBlank { "• ${lines.first().take(100)}" }
    }

    /**
     * Toggles a markdown checklist line (- [ ] <-> - [x]) by 0-based line index.
     */
    fun toggleChecklistLine(content: String, lineIndex: Int): String {
        val lines = content.split("\n").toMutableList()
        if (lineIndex !in lines.indices) return content
        val line = lines[lineIndex]
        val indent = line.takeWhile { it == ' ' || it == '\t' }
        val rest = line.substring(indent.length)
        lines[lineIndex] = when {
            rest.startsWith("- [ ] ") -> "$indent- [x] ${rest.removePrefix("- [ ] ")}"
            rest.startsWith("- [x] ") -> "$indent- [ ] ${rest.removePrefix("- [x] ")}"
            rest.startsWith("- [X] ") -> "$indent- [ ] ${rest.removePrefix("- [X] ")}"
            rest.startsWith("☐ ") -> "$indent☑ ${rest.removePrefix("☐ ")}"
            rest.startsWith("☑ ") -> "$indent☐ ${rest.removePrefix("☑ ")}"
            else -> line
        }
        return lines.joinToString("\n")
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
