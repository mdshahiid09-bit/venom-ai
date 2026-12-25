package com.venomai.free.taskagent

import java.util.Locale

enum class AgyStepStatus { PENDING, ACTIVE, DONE }

data class AgyStepChecklistItem(
    val index: Int,
    val title: String,
    val detail: String,
    val status: AgyStepStatus
)

data class AgyChangedFileDiff(
    val path: String,
    val status: String, // "ADDED" or "MODIFIED"
    val addedLines: Int,
    val removedLines: Int,
    val diffLines: List<String>,
    val isUntracked: Boolean = false
)

/**
 * Builds a real step checklist strictly from emitted LiveWorkStep events (ZERO fake steps).
 */
fun buildStepChecklist(
    steps: List<LiveWorkStep>,
    isRunning: Boolean
): List<AgyStepChecklistItem> {
    if (steps.isEmpty()) return emptyList()
    return steps.mapIndexed { idx, step ->
        val status = when {
            isRunning && idx == steps.lastIndex -> AgyStepStatus.ACTIVE
            else -> AgyStepStatus.DONE
        }
        AgyStepChecklistItem(
            index = idx + 1,
            title = step.title.trim().ifBlank { "Step ${idx + 1}" },
            detail = step.detail.trim(),
            status = status
        )
    }
}

/**
 * Parses real `git diff --numstat`, unified `git diff`, and untracked file list
 * into structured changed-file cards with exact +N / -M counts and diff lines.
 */
fun parseGitNumstatAndDiff(
    numstatRaw: String,
    diffRaw: String,
    untrackedFiles: List<String> = emptyList()
): List<AgyChangedFileDiff> {
    val diffByFile = linkedMapOf<String, MutableList<String>>()
    var currentFile = ""
    diffRaw.replace("\r\n", "\n").lineSequence().forEach { line ->
        when {
            line.startsWith("diff --git ") -> {
                val match = Regex("b/(.+)$").find(line)
                currentFile = match?.groupValues?.get(1)?.trim().orEmpty()
                if (currentFile.isNotEmpty()) diffByFile.getOrPut(currentFile) { mutableListOf() }
            }
            currentFile.isNotEmpty() &&
                !line.startsWith("index ") &&
                !line.startsWith("--- ") &&
                !line.startsWith("+++ ") -> {
                diffByFile.getOrPut(currentFile) { mutableListOf() }.add(line)
            }
        }
    }

    val results = linkedMapOf<String, AgyChangedFileDiff>()

    numstatRaw.replace("\r\n", "\n").lineSequence().forEach { raw ->
        val parts = raw.trim().split('\t')
        if (parts.size >= 3) {
            val add = parts[0].toIntOrNull() ?: 0
            val rem = parts[1].toIntOrNull() ?: 0
            val path = parts[2].trim()
            if (path.isNotEmpty()) {
                val lines = diffByFile[path].orEmpty()
                val isNew = lines.any { it.contains("new file mode") }
                results[path] = AgyChangedFileDiff(
                    path = path,
                    status = if (isNew) "ADDED" else "MODIFIED",
                    addedLines = add,
                    removedLines = rem,
                    diffLines = lines.take(240),
                    isUntracked = false
                )
            }
        }
    }

    untrackedFiles.map { it.trim() }.filter { it.isNotEmpty() && it !in results }.forEach { path ->
        results[path] = AgyChangedFileDiff(
            path = path,
            status = "ADDED",
            addedLines = 0,
            removedLines = 0,
            diffLines = emptyList(),
            isUntracked = true
        )
    }

    return results.values.toList()
}

fun formatRelativeTimestamp(timestampMs: Long, nowMs: Long = System.currentTimeMillis()): String {
    val diffSec = ((nowMs - timestampMs) / 1000L).coerceAtLeast(0L)
    return when {
        diffSec < 45L -> "Just now"
        diffSec < 3600L -> "${diffSec / 60L}m ago"
        diffSec < 86_400L -> "${diffSec / 3600L}h ago"
        else -> "${diffSec / 86_400L}d ago"
    }
}

fun isHtmlArtifact(artifact: TaskMediaArtifact): Boolean {
    val name = artifact.displayName.lowercase(Locale.ROOT)
    val mime = artifact.mimeType.lowercase(Locale.ROOT)
    return name.endsWith(".html") || name.endsWith(".htm") || mime.contains("text/html")
}

fun extractShellCommand(step: LiveWorkStep): String? {
    val detail = step.detail.trim()
    val title = step.title.trim()
    val candidate = when {
        step.icon.equals("cmd", true) && detail.isNotBlank() -> detail
        detail.startsWith("$ ") -> detail.removePrefix("$ ").trim()
        title.startsWith("$ ") -> title.removePrefix("$ ").trim()
        step.icon.equals("cmd", true) && title.isNotBlank() -> title
        else -> null
    }
    return candidate?.takeIf { it.isNotBlank() }
}
