package com.venomai.free.skills

import java.io.ByteArrayInputStream
import java.io.File
import java.util.zip.ZipInputStream

/**
 * Hardcoded Kotlin code-level safety guards for Venom Skills + Custom Skills.
 * Never relies on prompt text alone.
 */
object SkillSecurityGuard {
    const val MAX_ZIP_UNCOMPRESSED_BYTES = 2L * 1024L * 1024L // 2 MB cap
    const val MAX_ZIP_ENTRIES = 20

    private val SECRET_PATTERNS = listOf(
        "AIza" to "Google/Gemini API key",
        "sk-" to "Secret API key",
        "ghp_" to "GitHub Personal Access Token",
        "github_pat_" to "GitHub fine-grained token",
        "xoxb-" to "Slack Bot Token",
        "BEGIN PRIVATE KEY" to "Private cryptographic key",
        "BEGIN RSA PRIVATE KEY" to "RSA private key",
        "Bearer " to "Bearer authorization token"
    )

    private val PASSWORD_REGEX = Regex("""(?i)(password|passwd|api_key|secret_key)\s*[:=]\s*['"]?[A-Za-z0-9_\-!@#$%^&*]{8,}""")

    private val BYPASS_PATTERNS = listOf(
        "bypass paid plan",
        "bypass license",
        "bypass subscription",
        "disable permission guard",
        "skip billing check",
        "crack pro plan"
    )

    fun scanContent(skill: SkillDefinition): SkillScanResult {
        val combined = "${skill.name}\n${skill.description}\n${skill.body}"
        for ((token, label) in SECRET_PATTERNS) {
            if (combined.contains(token)) {
                return SkillScanResult(false, "Blocked: detected potential $label ('$token'). Remove secrets before saving.")
            }
        }
        if (PASSWORD_REGEX.containsMatchIn(combined)) {
            return SkillScanResult(false, "Blocked: detected hardcoded password or secret key.")
        }
        val lower = combined.lowercase()
        for (phrase in BYPASS_PATTERNS) {
            if (lower.contains(phrase)) {
                return SkillScanResult(false, "Blocked: skill cannot bypass paid plan, license, or security guards ('$phrase').")
            }
        }
        return SkillScanResult(true)
    }

    /**
     * Safely reads `SKILL.md` from a `.zip` archive with strict:
     * - Zip Slip (`canonicalPath`) protection
     * - Max 20 files
     * - Max 2 MB uncompressed size
     */
    fun extractSkillMarkdownFromZip(zipBytes: ByteArray): Result<String> {
        return runCatching {
            val baseDir = File("/__venom_zip_guard__")
            val baseCanonical = baseDir.canonicalPath + File.separator
            var entries = 0
            var totalBytes = 0L
            var foundMarkdown: String? = null

            ZipInputStream(ByteArrayInputStream(zipBytes)).use { zis ->
                while (true) {
                    val entry = zis.nextEntry ?: break
                    entries++
                    require(entries <= MAX_ZIP_ENTRIES) {
                        "ZIP blocked: exceeds max $MAX_ZIP_ENTRIES files."
                    }
                    val entryName = entry.name.replace('\\', '/')
                    require(!entryName.contains("..") && !entryName.startsWith("/")) {
                        "ZIP Slip blocked: unsafe entry '$entryName'."
                    }
                    val resolved = File(baseDir, entryName).canonicalPath
                    require(resolved.startsWith(baseCanonical)) {
                        "ZIP Slip blocked: path escapes target directory ('$entryName')."
                    }
                    if (!entry.isDirectory) {
                        val buffer = ByteArray(4096)
                        val out = java.io.ByteArrayOutputStream()
                        while (true) {
                            val read = zis.read(buffer)
                            if (read <= 0) break
                            totalBytes += read
                            require(totalBytes <= MAX_ZIP_UNCOMPRESSED_BYTES) {
                                "ZIP blocked: uncompressed size exceeds 2 MB cap."
                            }
                            out.write(buffer, 0, read)
                        }
                        val lower = entryName.lowercase()
                        if (lower.endsWith("skill.md") || (foundMarkdown == null && lower.endsWith(".md"))) {
                            foundMarkdown = out.toString(Charsets.UTF_8.name())
                        }
                    }
                    zis.closeEntry()
                }
            }
            foundMarkdown ?: error("No SKILL.md or .md file found in ZIP archive.")
        }
    }
}

/**
 * Runtime permission gate enforcing:
 * - DELETE actions ALWAYS require explicit confirmation (never session-cached).
 * - Risky actions (TERMINAL, FILE_WRITE, MESSAGING, INTERNET) can be Allow Once / Allow Session / Deny.
 */
class SkillPermissionGuard {
    private val sessionAllowed = mutableSetOf<SkillRiskAction>()

    fun needsConfirmation(action: SkillRiskAction): Boolean {
        if (action.alwaysConfirm) return true
        return !sessionAllowed.contains(action)
    }

    fun recordDecision(action: SkillRiskAction, decision: SkillPermissionDecision) {
        if (action.alwaysConfirm) return // DELETE is NEVER cached
        when (decision) {
            SkillPermissionDecision.ALLOW_SESSION -> sessionAllowed.add(action)
            SkillPermissionDecision.ALLOW_ONCE -> Unit
            SkillPermissionDecision.DENY -> sessionAllowed.remove(action)
        }
    }

    fun resetSession() {
        sessionAllowed.clear()
    }
}
