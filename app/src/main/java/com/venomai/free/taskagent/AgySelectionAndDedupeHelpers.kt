package com.venomai.free.taskagent

import com.venomai.free.taskagent.liveactivity.AgyChangedFileRecord
import java.io.File
import java.util.Locale

/**
 * Pure, unit-testable helpers for:
 * 1. Real `agy --effort` levels (verified directly from `agy --help` and `scripts/venom_agy_bridge.mjs`).
 * 2. Real discovered model list sanitization & effort-sibling model resolution.
 * 3. Strict canonical/normalized file-path deduplication for artifacts and changed-file summaries.
 */
data class AgyEffortOption(
    val id: String,
    val label: String,
    val shortLabel: String,
    val description: String
)

object AgySelectionAndDedupeHelpers {

    // Verified verbatim from `agy --help`:
    //   --effort  Reasoning effort for the current CLI session (none|low|medium|high|xhigh|max)
    // and scripts/venom_agy_bridge.mjs:
    //   const validEffort = ["none", "low", "medium", "high", "xhigh", "max"].includes(effort) ? effort : "";
    val SUPPORTED_EFFORT_OPTIONS: List<AgyEffortOption> = listOf(
        AgyEffortOption("none", "None", "Off", "Fastest response, minimal reasoning"),
        AgyEffortOption("low", "Low", "Low", "Light reasoning for quick edits"),
        AgyEffortOption("medium", "Medium", "Med", "Balanced speed and reasoning depth"),
        AgyEffortOption("high", "High", "High", "Thorough reasoning (default)"),
        AgyEffortOption("xhigh", "Extra High", "XHigh", "Deep multi-step reasoning"),
        AgyEffortOption("max", "Max", "Max", "Maximum CLI reasoning effort")
    )

    private val EMBEDDED_EFFORT_REGEX = Regex("(?:^|[-_])(none|low|medium|high|xhigh|max)$", RegexOption.IGNORE_CASE)
    private val SUPPORTED_IDS = SUPPORTED_EFFORT_OPTIONS.map { it.id }.toSet()

    fun normalizeEffort(raw: String?): String {
        val cleaned = raw.orEmpty().trim().lowercase(Locale.ROOT)
        return if (cleaned in SUPPORTED_IDS) cleaned else "high"
    }

    fun formatEffortShort(raw: String?): String {
        val id = normalizeEffort(raw)
        return SUPPORTED_EFFORT_OPTIONS.firstOrNull { it.id == id }?.shortLabel ?: "High"
    }

    fun formatEffortLabel(raw: String?): String {
        val id = normalizeEffort(raw)
        return SUPPORTED_EFFORT_OPTIONS.firstOrNull { it.id == id }?.label ?: "High"
    }

    fun modelHasEmbeddedEffort(modelId: String): Boolean =
        EMBEDDED_EFFORT_REGEX.containsMatchIn(modelId.trim())

    fun extractEmbeddedEffort(modelId: String): String? {
        val m = EMBEDDED_EFFORT_REGEX.find(modelId.trim()) ?: return null
        return m.groupValues[1].lowercase(Locale.ROOT).takeIf { it in SUPPORTED_IDS }
    }

    fun effectiveDisplayedEffort(modelId: String, configuredEffort: String?): String {
        val embedded = extractEmbeddedEffort(modelId)
        return embedded ?: normalizeEffort(configuredEffort)
    }

    /**
     * Resolves `(nextModelId, nextEffort)` when user picks an effort level.
     * - If the active model embeds an effort suffix (e.g. `gemini-helium-high`) AND a real sibling
     *   model with the selected effort suffix exists in `availableModels` (e.g. `gemini-helium-medium`),
     *   switches cleanly to that real sibling model so `agy` never receives conflicting flags.
     * - Otherwise keeps `currentModel` and stores the normalized effort value for CLI `--effort`.
     */
    fun resolveModelForEffort(
        currentModel: String,
        targetEffort: String,
        availableModels: List<String>
    ): Pair<String, String> {
        val eff = normalizeEffort(targetEffort)
        val cleanCurrent = sanitizeModelId(currentModel)
        if (cleanCurrent.isBlank() || !modelHasEmbeddedEffort(cleanCurrent)) {
            return cleanCurrent to eff
        }
        val base = cleanCurrent.replace(Regex("[-_](none|low|medium|high|xhigh|max)$", RegexOption.IGNORE_CASE), "")
        val match = availableModels.firstOrNull { candidate ->
            val cleanCand = sanitizeModelId(candidate)
            cleanCand.equals("$base-$eff", ignoreCase = true) ||
                cleanCand.equals("${base}_$eff", ignoreCase = true)
        }
        return (if (match != null) sanitizeModelId(match) else cleanCurrent) to eff
    }

    /**
     * Strips provider label prefixes like `"Antigravity CLI • "` or `"models/"` so UI pills never
     * inject bogus duplicate entries into the real discovered model list.
     */
    fun sanitizeModelId(raw: String?): String {
        var s = raw.orEmpty().trim()
        if (s.contains("•")) {
            s = s.substringAfterLast("•").trim()
        }
        s = s.removePrefix("models/").trim()
        return s
    }

    /**
     * Returns strictly real discovered models (deduplicated, trimmed, blank-free).
     * Never injects hardcoded fake/demo models.
     */
    fun resolveRealAvailableModels(
        discoveredModels: List<String>,
        activeModel: String?
    ): List<String> {
        val seen = mutableSetOf<String>()
        val out = mutableListOf<String>()
        fun addIfReal(raw: String?) {
            val clean = sanitizeModelId(raw)
            if (clean.isEmpty()) return
            val key = clean.lowercase(Locale.ROOT)
            if (seen.add(key)) {
                out.add(clean)
            }
        }
        discoveredModels.forEach(::addIfReal)
        if (out.isEmpty()) {
            addIfReal(activeModel)
        } else {
            val activeClean = sanitizeModelId(activeModel)
            if (activeClean.isNotEmpty() && activeClean.lowercase(Locale.ROOT) !in seen) {
                // Only include activeModel if it looks like a real model id, not a display name
                if (!activeClean.contains(' ') && activeClean.contains('-')) {
                    seen.add(activeClean.lowercase(Locale.ROOT))
                    out.add(0, activeClean)
                }
            }
        }
        return out
    }

    /**
     * Returns a normalized, canonical path key suitable for strict deduplication.
     * - Trims whitespace & normalizes separators (`\` -> `/`).
     * - Resolves `.` and `..` segments cleanly.
     * - Maps virtual PRoot rootfs paths when `prootRootfsDir` is provided.
     * - Uses `File.canonicalPath` when the file exists on disk (resolving symlinks).
     */
    fun normalizeArtifactPath(rawPath: String?, prootRootfsDir: String? = null): String {
        var p = rawPath.orEmpty().trim().replace('\\', '/')
        if (p.isEmpty()) return ""
        p = p.removePrefix("file://")
        val rootNorm = prootRootfsDir.orEmpty().trim().replace('\\', '/').trimEnd('/')
        if (rootNorm.isNotEmpty() && p.startsWith("$rootNorm/")) {
            p = p.removePrefix(rootNorm)
        }
        if (p.startsWith("/")) {
            val file = File(p)
            if (file.exists()) {
                val canon = runCatching { file.canonicalPath }.getOrNull()
                if (!canon.isNullOrBlank()) {
                    var normCanon = canon.replace('\\', '/')
                    if (rootNorm.isNotEmpty() && normCanon.startsWith("$rootNorm/")) {
                        normCanon = normCanon.removePrefix(rootNorm)
                    }
                    return normCanon.trimEnd('/')
                }
            }
        }
        val isAbsolute = p.startsWith("/")
        val segments = mutableListOf<String>()
        p.split('/').forEach { seg ->
            when {
                seg.isEmpty() || seg == "." -> Unit
                seg == ".." -> if (segments.isNotEmpty() && segments.last() != "..") segments.removeAt(segments.lastIndex) else if (!isAbsolute) segments.add(seg)
                else -> segments.add(seg)
            }
        }
        val joined = segments.joinToString("/")
        return if (isAbsolute) "/$joined" else joined
    }

    /**
     * Deduplicates artifacts strictly by canonical/normalized path while preserving order
     * and keeping the richest metadata (non-blank `promptUsed`, larger `sizeBytes`).
     */
    fun deduplicateArtifacts(
        artifacts: List<TaskMediaArtifact>,
        prootRootfsDir: String? = null
    ): List<TaskMediaArtifact> {
        if (artifacts.size <= 1) return artifacts
        val indexByKey = LinkedHashMap<String, Int>()
        val result = mutableListOf<TaskMediaArtifact>()
        artifacts.forEach { art ->
            val key = normalizeArtifactPath(art.localPath, prootRootfsDir)
                .ifBlank { "name:${art.displayName.trim().lowercase(Locale.ROOT)}:${art.sizeBytes}" }
            val existingIdx = indexByKey[key]
            if (existingIdx == null) {
                indexByKey[key] = result.size
                result.add(art)
            } else {
                val prev = result[existingIdx]
                val better = when {
                    prev.promptUsed.isNullOrBlank() && !art.promptUsed.isNullOrBlank() -> art
                    art.sizeBytes > prev.sizeBytes -> art.copy(promptUsed = art.promptUsed ?: prev.promptUsed)
                    else -> prev
                }
                result[existingIdx] = better
            }
        }
        return result
    }

    /**
     * Deduplicates changed-file records strictly by canonical/normalized path.
     */
    fun deduplicateChangedFiles(
        files: List<AgyChangedFileRecord>,
        prootRootfsDir: String? = null
    ): List<AgyChangedFileRecord> {
        if (files.size <= 1) return files
        val indexByKey = LinkedHashMap<String, Int>()
        val result = mutableListOf<AgyChangedFileRecord>()
        files.forEach { rec ->
            val key = normalizeArtifactPath(rec.absolutePath.ifBlank { rec.path }, prootRootfsDir)
                .ifBlank { rec.path.trim().replace('\\', '/') }
            val existingIdx = indexByKey[key]
            if (existingIdx == null) {
                indexByKey[key] = result.size
                result.add(rec)
            } else {
                val prev = result[existingIdx]
                val better = when {
                    prev.diffText.isBlank() && rec.diffText.isNotBlank() -> rec
                    (rec.addedLines + rec.removedLines) > (prev.addedLines + prev.removedLines) -> rec
                    else -> prev
                }
                result[existingIdx] = better
            }
        }
        return result
    }

    /**
     * Filters inline message artifacts so each generated file appears EXACTLY ONCE:
     * - Always deduplicates by canonical/normalized path first.
     * - Always keeps user-uploaded attachments and IMAGE/VIDEO preview cards.
     * - Suppresses duplicate generated FILE/PDF inline cards whose canonical/normalized path
     *   is already displayed cleanly inside `AgyChangedFilesSummaryCard`.
     */
    fun filterInlineArtifactsExcludingSummary(
        artifacts: List<TaskMediaArtifact>,
        summaryCoveredPaths: Set<String>,
        isUserMessage: Boolean,
        prootRootfsDir: String? = null
    ): List<TaskMediaArtifact> {
        val unique = deduplicateArtifacts(artifacts, prootRootfsDir)
        if (isUserMessage || summaryCoveredPaths.isEmpty()) return unique
        return unique.filter { art ->
            if (art.isUserUploaded || art.mediaType == TaskMediaType.IMAGE || art.mediaType == TaskMediaType.VIDEO) {
                true
            } else {
                val normAbs = normalizeArtifactPath(art.localPath, prootRootfsDir)
                val baseName = art.displayName.trim()
                val coveredByFullPath = normAbs.isNotBlank() && normAbs in summaryCoveredPaths
                val coveredBySuffix = baseName.isNotBlank() && summaryCoveredPaths.any { covered ->
                    covered.endsWith("/$baseName") || covered == baseName
                }
                !(coveredByFullPath || coveredBySuffix)
            }
        }
    }

    fun buildCoveredPathSet(
        files: List<AgyChangedFileRecord>,
        prootRootfsDir: String? = null
    ): Set<String> {
        val out = mutableSetOf<String>()
        files.forEach { rec ->
            val absNorm = normalizeArtifactPath(rec.absolutePath, prootRootfsDir)
            if (absNorm.isNotBlank()) out.add(absNorm)
            val relNorm = normalizeArtifactPath(rec.path, prootRootfsDir)
            if (relNorm.isNotBlank()) out.add(relNorm)
        }
        return out
    }

    fun countUniqueArtifacts(messages: List<TaskChatMessage>, prootRootfsDir: String? = null): Int {
        val seen = mutableSetOf<String>()
        messages.forEach { msg ->
            msg.artifacts.forEach { art ->
                val key = normalizeArtifactPath(art.localPath, prootRootfsDir)
                    .ifBlank { "name:${art.displayName.trim().lowercase(Locale.ROOT)}:${art.sizeBytes}" }
                seen.add(key)
            }
        }
        return seen.size
    }
}
