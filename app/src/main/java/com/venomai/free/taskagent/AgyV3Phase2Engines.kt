package com.venomai.free.taskagent

import java.io.File
import java.nio.charset.StandardCharsets

/**
 * Phase 2 pure-Kotlin engines for Antigravity CLI V3:
 * - Permission Modes & Catastrophic Command Guard
 * - Daily CLI Update Policy (1x/day check + version-specific Skip)
 * - Official Google Antigravity CLI Rules Manager (native paths, 24,000-byte limit, YAML trigger validation)
 * - Workspace File Sort & Filter helpers
 */
enum class AgyPermissionMode(
    val wireMode: String,
    val label: String,
    val badge: String,
    val description: String
) {
    ASK("plan", "Ask", "ASK", "Plan first and ask before applying edits or commands"),
    AUTO("accept-edits", "Auto (Accept Edits)", "AUTO", "Safe edits auto-run; destructive commands ask confirmation"),
    FULL_ACCESS("full-access", "Full Access", "FULL", "Auto-approve tools (catastrophic commands remain blocked)");

    companion object {
        fun fromWire(value: String?): AgyPermissionMode = when (value?.trim()?.lowercase()) {
            "plan", "ask" -> ASK
            "full-access", "full", "danger" -> FULL_ACCESS
            else -> AUTO
        }
    }
}

object AgySafetyGuard {
    private val catastrophicPatterns = listOf(
        Regex("rm\\s+-[a-z]*r[a-z]*f[a-z]*\\s+/(?:\\*|\\s|$)", RegexOption.IGNORE_CASE),
        Regex("rm\\s+-[a-z]*f[a-z]*r[a-z]*\\s+/(?:\\*|\\s|$)", RegexOption.IGNORE_CASE),
        Regex("\\bmkfs\\.[a-z0-9]+\\b", RegexOption.IGNORE_CASE),
        Regex("\\bdd\\s+.*of=/dev/", RegexOption.IGNORE_CASE),
        Regex("\\bwipefs\\b", RegexOption.IGNORE_CASE),
        Regex("\\bfdisk\\b|\\bparted\\b|\\bsgdisk\\b", RegexOption.IGNORE_CASE),
        Regex(":\\(\\)\\s*\\{\\s*:\\s*\\|\\s*:\\s*&\\s*}\\s*;\\s*:"),
        Regex("\\bformat\\s+/[a-z]", RegexOption.IGNORE_CASE),
        Regex("chmod\\s+-R\\s+777\\s+/", RegexOption.IGNORE_CASE),
        Regex("rm\\s+-rf\\s+~/?(?:\\*|$)", RegexOption.IGNORE_CASE)
    )

    /**
     * Strictly blocks catastrophic commands EVEN when Full Access mode is enabled.
     */
    fun isCatastrophicCommand(command: String): Boolean {
        val clean = command.trim()
        if (clean.isEmpty()) return false
        return catastrophicPatterns.any { it.containsMatchIn(clean) }
    }
}

object AgyCliUpdatePolicy {
    const val ONE_DAY_MS = 24L * 60L * 60L * 1000L

    fun shouldCheckUpdateNow(lastCheckMs: Long, nowMs: Long): Boolean {
        if (lastCheckMs <= 0L) return true
        return (nowMs - lastCheckMs) >= ONE_DAY_MS
    }

    fun isNewerVersion(current: String, latest: String): Boolean {
        val curParts = parseSemver(current) ?: return false
        val latParts = parseSemver(latest) ?: return false
        for (i in 0 until 3) {
            if (latParts[i] > curParts[i]) return true
            if (latParts[i] < curParts[i]) return false
        }
        return false
    }

    /**
     * Skip ignores ONLY the exact skipped version — any newer version triggers the popup again.
     */
    fun shouldShowUpdatePopup(
        currentVersion: String,
        latestVersion: String,
        skippedVersion: String
    ): Boolean {
        val latestClean = latestVersion.trim()
        if (latestClean.isEmpty()) return false
        if (skippedVersion.trim().equals(latestClean, ignoreCase = true)) return false
        return isNewerVersion(currentVersion, latestClean)
    }

    private fun parseSemver(raw: String): List<Int>? {
        val match = Regex("(\\d+)\\.(\\d+)\\.(\\d+)").find(raw) ?: return null
        return listOf(
            match.groupValues[1].toIntOrNull() ?: return null,
            match.groupValues[2].toIntOrNull() ?: return null,
            match.groupValues[3].toIntOrNull() ?: return null
        )
    }
}

data class AgyRuleValidation(
    val byteCount: Int,
    val maxBytes: Int = AgyRulesEngine.MAX_RULE_BYTES,
    val isOverLimit: Boolean,
    val isNearLimit: Boolean,
    val triggerValue: String?,
    val triggerValid: Boolean,
    val requiresTriggerFrontmatter: Boolean,
    val atReferences: List<String>,
    val warnings: List<String>
)

data class AgyRuleFileInfo(
    val path: String,
    val displayName: String,
    val scope: String, // "Global" or "Workspace"
    val enabled: Boolean,
    val byteCount: Int,
    val trigger: String? = null,
    val warningCount: Int = 0
)

object AgyRulesEngine {
    const val MAX_RULE_BYTES = 24_000
    const val NEAR_LIMIT_RATIO = 0.85f
    val VALID_TRIGGERS = setOf("always_on", "model_decision", "glob", "manual")

    private val frontmatterRegex = Regex("^---\\s*\\n([\\s\\S]*?)\\n---", RegexOption.MULTILINE)
    private val triggerLineRegex = Regex("^\\s*trigger\\s*:\\s*[\"']?([a-zA-Z0-9_]+)[\"']?\\s*$", RegexOption.MULTILINE)
    private val atLinkRegex = Regex("@\\[[^\\]]*]\\(([^)]+)\\)|@([A-Za-z0-9_./-]+\\.[A-Za-z0-9]+)")

    fun isAgentsRuleFile(path: String): Boolean {
        val norm = path.replace('\\', '/').lowercase()
        return norm.contains("/.agents/rules/") || norm.contains("/config/rules/")
    }

    fun validateRuleFile(path: String, content: String): AgyRuleValidation {
        val bytes = content.toByteArray(StandardCharsets.UTF_8).size
        val over = bytes > MAX_RULE_BYTES
        val near = !over && bytes >= (MAX_RULE_BYTES * NEAR_LIMIT_RATIO).toInt()
        val needsTrigger = isAgentsRuleFile(path) && (path.endsWith(".md") || path.endsWith(".md.disabled"))

        val fmMatch = frontmatterRegex.find(content)
        val trigger = fmMatch?.let { m -> triggerLineRegex.find(m.groupValues[1])?.groupValues?.get(1)?.lowercase() }
        val triggerValid = if (needsTrigger) (trigger != null && trigger in VALID_TRIGGERS) else true

        val refs = LinkedHashSet<String>()
        atLinkRegex.findAll(content).forEach { m ->
            val r = m.groupValues[1].ifBlank { m.groupValues[2] }.trim()
            if (r.isNotEmpty()) refs.add(r)
        }

        val warnings = mutableListOf<String>()
        if (over) warnings.add("Exceeds 24,000-byte per-file limit ($bytes B) — Antigravity CLI may truncate.")
        else if (near) warnings.add("Near 24,000-byte limit ($bytes / $MAX_RULE_BYTES B).")
        if (needsTrigger && !triggerValid) {
            warnings.add("Missing/invalid YAML frontmatter 'trigger' (use: always_on, model_decision, glob, manual).")
        }

        return AgyRuleValidation(
            byteCount = bytes,
            isOverLimit = over,
            isNearLimit = near,
            triggerValue = trigger,
            triggerValid = triggerValid,
            requiresTriggerFrontmatter = needsTrigger,
            atReferences = refs.toList(),
            warnings = warnings
        )
    }

    /**
     * Scans native Google Antigravity CLI Global & Workspace rule paths (flat scan for rules dirs).
     */
    fun scanNativeRuleFiles(homeDir: File, projectDir: File?): List<AgyRuleFileInfo> {
        val out = mutableListOf<AgyRuleFileInfo>()

        fun addIfExists(f: File, scope: String) {
            if (!f.exists() || !f.isFile) return
            val content = runCatching { f.readText(StandardCharsets.UTF_8) }.getOrDefault("")
            val v = validateRuleFile(f.absolutePath, content)
            out.add(
                AgyRuleFileInfo(
                    path = f.absolutePath,
                    displayName = f.name,
                    scope = scope,
                    enabled = !f.name.endsWith(".disabled"),
                    byteCount = v.byteCount,
                    trigger = v.triggerValue,
                    warningCount = v.warnings.size
                )
            )
        }

        // Global native paths
        val geminiHome = File(homeDir, ".gemini")
        addIfExists(File(geminiHome, "AGENTS.md"), "Global")
        addIfExists(File(geminiHome, "GEMINI.md"), "Global")
        File(geminiHome, "config/rules").listFiles()?.sortedBy { it.name }?.forEach { f ->
            if (f.isFile && (f.name.endsWith(".md") || f.name.endsWith(".md.disabled"))) {
                addIfExists(f, "Global")
            }
        }

        // Workspace native paths (flat scan for .agents/rules/*.md)
        if (projectDir != null && projectDir.exists()) {
            addIfExists(File(projectDir, "AGENTS.md"), "Workspace")
            addIfExists(File(projectDir, "GEMINI.md"), "Workspace")
            File(projectDir, ".agents/rules").listFiles()?.sortedBy { it.name }?.forEach { f ->
                if (f.isFile && (f.name.endsWith(".md") || f.name.endsWith(".md.disabled"))) {
                    addIfExists(f, "Workspace")
                }
            }
        }

        return out
    }
}

enum class WorkspaceSortBy(val label: String) {
    NAME("Name"),
    DATE("Date"),
    SIZE("Size")
}

fun sortWorkspaceFiles(files: List<File>, sortBy: WorkspaceSortBy): List<File> {
    return when (sortBy) {
        WorkspaceSortBy.NAME -> files.sortedWith(compareByDescending<File> { it.isDirectory }.thenBy { it.name.lowercase() })
        WorkspaceSortBy.DATE -> files.sortedWith(compareByDescending<File> { it.isDirectory }.thenByDescending { it.lastModified() })
        WorkspaceSortBy.SIZE -> files.sortedWith(compareByDescending<File> { it.isDirectory }.thenByDescending { if (it.isFile) it.length() else 0L })
    }
}
