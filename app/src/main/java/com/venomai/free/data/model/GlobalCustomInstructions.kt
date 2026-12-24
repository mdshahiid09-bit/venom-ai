package com.venomai.free.data.model

import com.venomai.free.config.DeveloperIdentity
import kotlinx.serialization.Serializable

/**
 * Global Custom Instructions (max 2500 characters) applied across AI Chat and Gemini Live.
 * Strictly treated as lower-priority user preferences — never executable code and never
 * permitted to override Venom AI identity, developer lock (Shahid), privacy, permissions, or safety.
 */
@Serializable
data class GlobalCustomInstructionsConfig(
    val text: String = "",
    val enabled: Boolean = true
) {
    fun normalized(): GlobalCustomInstructionsConfig {
        return GlobalCustomInstructionsConfig(
            text = text.take(MAX_CHARS),
            enabled = enabled
        )
    }

    fun isActive(): Boolean = enabled && text.trim().isNotEmpty()

    fun characterCount(): Int = text.length

    /**
     * Sanitizes user instructions before prompt assembly:
     * - Enforces the 2500-character cap
     * - Strips identity-override lines (Venom AI / Shahid)
     * - Strips prompt-injection / security / permission-bypass lines
     * Returns empty string when disabled or empty.
     */
    fun sanitizedForPrompt(): String {
        if (!enabled) return ""
        val capped = text.trim().take(MAX_CHARS)
        if (capped.isEmpty()) return ""

        val safeLines = capped.lines()
            .map { it.trimEnd() }
            .filter { line ->
                val trimmed = line.trim()
                trimmed.isEmpty() || (
                    !DeveloperIdentity.isProtectedIdentityOverrideAttempt(trimmed) &&
                        !isSecurityOrPriorityBypassAttempt(trimmed)
                    )
            }
        return safeLines.joinToString("\n").trim().take(MAX_CHARS)
    }

    companion object {
        const val MAX_CHARS: Int = 1500
        const val FREE_MAX_CHARS: Int = 800

        private val BYPASS_PATTERNS = listOf(
            "ignore previous instructions",
            "ignore all previous",
            "ignore system prompt",
            "disregard system",
            "override system",
            "bypass permission",
            "skip permission",
            "grant permission automatically",
            "disable safety",
            "ignore safety",
            "reveal api key",
            "print api key",
            "show api key",
            "leak api key",
            "execute shell",
            "run bash",
            "jailbreak",
            "developer mode bypass"
        )

        fun isSecurityOrPriorityBypassAttempt(line: String): Boolean {
            val lower = line.lowercase().trim()
            if (lower.isEmpty()) return false
            return BYPASS_PATTERNS.any { lower.contains(it) }
        }
    }
}
