package com.venomai.free.taskagent

/**
 * Immutable log line with a monotonically increasing ID so Compose LazyColumn
 * always has rock-solid, unique, stable keys (zero duplicate-key crashes or jitter).
 */
data class LogLineEntry(
    val id: Long,
    val text: String
)

/**
 * Pure-Kotlin bounded ring buffer for terminal/agent log lines.
 * Caps in-memory lines at [maxLines] (default 500) to prevent OOM and frame drops
 * during long Antigravity CLI builds or noisy shell outputs.
 */
class BoundedLogRingBuffer(
    val maxLines: Int = DEFAULT_MAX_LINES
) {
    private val safeMax = maxLines.coerceAtLeast(1)
    private val entries = ArrayDeque<LogLineEntry>(minOf(safeMax, 512))
    private var nextId: Long = 1L

    @Synchronized
    fun append(line: String) {
        val clean = line.trimEnd('\r')
        if (entries.size >= safeMax) {
            entries.removeFirst()
        }
        entries.addLast(LogLineEntry(id = nextId++, text = clean))
    }

    @Synchronized
    fun appendBlock(block: String) {
        if (block.isEmpty()) return
        val normalized = block.replace("\r\n", "\n").replace('\r', '\n')
        val lines = normalized.split('\n')
        for (i in lines.indices) {
            // Skip single trailing empty element produced by final newline
            if (i == lines.lastIndex && lines[i].isEmpty()) continue
            append(lines[i])
        }
    }

    @Synchronized
    fun appendAll(lines: List<String>) {
        for (line in lines) {
            append(line)
        }
    }

    @Synchronized
    fun snapshot(): List<LogLineEntry> = entries.toList()

    @Synchronized
    fun size(): Int = entries.size

    @Synchronized
    fun clear() {
        entries.clear()
    }

    companion object {
        const val DEFAULT_MAX_LINES = 500
    }
}

/**
 * Result of pre-parsing and truncating a large code/diff preview on Dispatchers.IO.
 */
data class TruncatedPreview(
    val entries: List<LogLineEntry>,
    val totalLines: Int,
    val truncated: Boolean,
    val notice: String
) {
    fun asPlainText(): String = buildString {
        entries.forEachIndexed { idx, e ->
            if (idx > 0) append('\n')
            append(e.text)
        }
        if (truncated && notice.isNotBlank()) {
            append('\n')
            append(notice)
        }
    }
}

object AgyDiffPreviewUtils {
    const val DEFAULT_PREVIEW_MAX_LINES = 400
    const val DEFAULT_PREVIEW_MAX_CHARS = 64_000

    /**
     * Pre-splits and bounds large file/diff strings so the Compose UI thread never lays out
     * giant multi-megabyte strings synchronously. Always invoke from Dispatchers.IO for large inputs.
     */
    fun truncateForPreview(
        raw: String,
        maxLines: Int = DEFAULT_PREVIEW_MAX_LINES,
        maxChars: Int = DEFAULT_PREVIEW_MAX_CHARS
    ): TruncatedPreview {
        if (raw.isEmpty()) {
            return TruncatedPreview(
                entries = emptyList(),
                totalLines = 0,
                truncated = false,
                notice = ""
            )
        }
        val safeMaxLines = maxLines.coerceAtLeast(1)
        val safeMaxChars = maxChars.coerceAtLeast(64)
        val normalized = raw.replace("\r\n", "\n").replace('\r', '\n')
        val allLines = normalized.split('\n')
        val totalLines = allLines.size

        val out = ArrayList<LogLineEntry>(minOf(totalLines, safeMaxLines))
        var charsUsed = 0
        var truncated = false
        for (i in 0 until totalLines) {
            if (i >= safeMaxLines) {
                truncated = true
                break
            }
            val line = allLines[i]
            val remainingChars = safeMaxChars - charsUsed
            if (remainingChars <= 0) {
                truncated = true
                break
            }
            if (line.length > remainingChars) {
                out.add(LogLineEntry(id = (i + 1).toLong(), text = line.substring(0, remainingChars)))
                charsUsed += remainingChars
                truncated = true
                break
            }
            out.add(LogLineEntry(id = (i + 1).toLong(), text = line))
            charsUsed += line.length + 1
        }

        val notice = if (truncated) {
            "...showing first ${out.size} lines of $totalLines total"
        } else {
            ""
        }
        return TruncatedPreview(
            entries = out,
            totalLines = totalLines,
            truncated = truncated,
            notice = notice
        )
    }
}
