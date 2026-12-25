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

// ---------------------------------------------------------------------------
// Swipe-Up Model Picker Grouping (Helium / 4-Hydrogen / Other real CLI models)
// ---------------------------------------------------------------------------

data class AgyModelChoice(
    val id: String,
    val family: String,
    val displayName: String,
    val effortLabel: String,
    val effortOrder: Int
)

fun groupAgyModelsByFamily(models: List<String>): List<Pair<String, List<AgyModelChoice>>> {
    if (models.isEmpty()) return emptyList()
    val choices = models
        .map { it.trim() }
        .filter { it.isNotEmpty() }
        .distinct()
        .map { id ->
            val low = id.lowercase(Locale.ROOT)
            val effortTriple = when {
                low.endsWith("-xhigh") || low.contains("xhigh") -> Triple("XHigh", 3, id.replace(Regex("[-_ ]?xhigh$", RegexOption.IGNORE_CASE), ""))
                low.endsWith("-high") || low.contains("(high)") -> Triple("High", 2, id.replace(Regex("[-_ ]?high$", RegexOption.IGNORE_CASE), ""))
                low.endsWith("-medium") || low.contains("(medium)") -> Triple("Medium", 1, id.replace(Regex("[-_ ]?medium$", RegexOption.IGNORE_CASE), ""))
                low.endsWith("-low") || low.contains("(low)") -> Triple("Low", 0, id.replace(Regex("[-_ ]?low$", RegexOption.IGNORE_CASE), ""))
                else -> Triple("", 9, id)
            }
            val family = when {
                low.contains("helium") -> "Helium"
                low.contains("hydrogen") -> "4-Hydrogen"
                else -> "Other"
            }
            val cleanBase = effortTriple.third
                .removePrefix("models/")
                .removePrefix("gemini-")
                .replace('-', ' ')
                .split(' ')
                .filter { it.isNotBlank() }
                .joinToString(" ") { w -> w.replaceFirstChar { it.titlecase(Locale.ROOT) } }
                .ifBlank { id }
            AgyModelChoice(
                id = id,
                family = family,
                displayName = cleanBase,
                effortLabel = effortTriple.first,
                effortOrder = effortTriple.second
            )
        }

    val familyOrder = listOf("Helium", "4-Hydrogen", "Other")
    return familyOrder.mapNotNull { fam ->
        val group = choices.filter { it.family == fam }.sortedWith(compareBy({ it.effortOrder }, { it.id }))
        if (group.isEmpty()) null else fam to group
    }
}

// ---------------------------------------------------------------------------
// Strict Image-Generation Intent & Local Image Path Detection (agy CLI ONLY)
// ---------------------------------------------------------------------------

fun isImageGenerationPrompt(raw: String): Boolean {
    val clean = raw.trim().lowercase(Locale.ROOT)
    if (clean.length < 6) return false
    val isCodeContext = Regex("\\b(html|css|img|tag|component|compose|kotlin|android|resize|compress|crop|convert|ocr|analyze|read|describe|extract)\\b").containsMatchIn(clean)
    if (isCodeContext) return false
    val englishIntent = Regex("\\b(create|generate|make|draw|paint|render|design)\\s+(?:a|an|me|the|some)?\\s*(?:[a-z0-9-]+\\s+){0,4}(image|picture|photo|illustration|artwork|wallpaper|logo|poster|icon|portrait)\\b")
    val hindlishIntent = Regex("\\b(image|photo|pic|picture|tasveer|wallpaper|logo)\\s+(banao|bana\\s*do|generate\\s*karo|create\\s*karo|banade)\\b")
    return englishIntent.containsMatchIn(clean) || hindlishIntent.containsMatchIn(clean)
}

fun extractImagePathsFromText(raw: String): List<String> {
    if (raw.isBlank()) return emptyList()
    val regex = Regex("(/[\\w./@\\-]+\\.(?:png|jpe?g|webp))", RegexOption.IGNORE_CASE)
    return regex.findAll(raw)
        .map { it.groupValues[1].trim() }
        .distinct()
        .toList()
}
