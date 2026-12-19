package com.venomai.free.taskagent

data class ParsedAgyError(
    val title: String,
    val summary: String,
    val rawDetails: String,
    val isSafetyBlocked: Boolean,
    val shouldResetSession: Boolean
)

/**
 * Cleans raw Antigravity CLI errors (e.g. broken/truncated `AGY_ERROR: {"short_error":"...` JSON
 * and markdown links) and detects content-safety/Prohibited Use rejections so the Tasks tab can
 * fail fast, reset poisoned sessions cleanly, and show high-contrast readable cards.
 */
object AgyErrorUtils {

    private val SAFETY_PATTERNS = listOf(
        Regex("blocked by content safety filters?", RegexOption.IGNORE_CASE),
        Regex("prohibited use policy", RegexOption.IGNORE_CASE),
        Regex("content safety", RegexOption.IGNORE_CASE),
        Regex("safety filter", RegexOption.IGNORE_CASE),
        Regex("\"(?:reason|finish_reason|finishReason)\"\\s*:\\s*\"SAFETY\"", RegexOption.IGNORE_CASE),
        Regex("""\bSAFETY\b""")
    )

    private val AGY_ERROR_JSON_REGEX = Regex(
        """\s*AGY_ERROR\s*:\s*\{[\s\S]*$""",
        RegexOption.IGNORE_CASE
    )

    private val MARKDOWN_LINK_REGEX = Regex("""\[([^\]]+)]\((https?://[^)\s]+)\)""")

    fun isSafetyPolicyError(raw: String): Boolean {
        if (raw.isBlank()) return false
        return SAFETY_PATTERNS.any { it.containsMatchIn(raw) }
    }

    fun isPermanentNonRetryableError(httpCode: Int, raw: String): Boolean {
        if (isSafetyPolicyError(raw)) return true
        return httpCode == 400 || httpCode == 401 || httpCode == 403
    }

    fun stripMarkdownLinks(text: String): String =
        MARKDOWN_LINK_REGEX.replace(text) { match ->
            match.groupValues[1].trim().ifBlank { match.groupValues[2] }
        }

    fun stripRawAgyErrorSuffix(text: String): String {
        val withoutJson = AGY_ERROR_JSON_REGEX.replace(text, "").trim()
        // Also strip stray unclosed trailing `AGY_ERROR:` fragments if malformed without `{`
        return withoutJson
            .replace(Regex("""\s*AGY_ERROR\s*:.*$""", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL)), "")
            .trim()
    }

    fun parseAgyError(raw: String, explicitRawDetails: String? = null): ParsedAgyError {
        val rawCombined = listOfNotNull(
            raw.trim().takeIf { it.isNotEmpty() },
            explicitRawDetails?.trim()?.takeIf { it.isNotEmpty() }
        ).joinToString("\n\n")

        val safetyBlocked = isSafetyPolicyError(rawCombined)
        val details = (explicitRawDetails?.takeIf { it.isNotBlank() } ?: raw).trim()
        val stripped = stripMarkdownLinks(stripRawAgyErrorSuffix(raw))
            .replace(Regex("""[ \t]{2,}"""), " ")
            .replace(Regex("""\n{3,}"""), "\n\n")
            .trim()

        return if (safetyBlocked) {
            ParsedAgyError(
                title = "Request Blocked",
                summary = "Ye request model ke safety filter ne block kar di thi. Session ko safely reset kar diya gaya hai — ab aap apna agla message cleanly bhej sakte hain.",
                rawDetails = details,
                isSafetyBlocked = true,
                shouldResetSession = true
            )
        } else {
            val cleanSummary = stripped.ifBlank {
                "Task execute karte waqt error aaya. Niche Details check karein ya fresh session start karein."
            }
            ParsedAgyError(
                title = "Task Error",
                summary = cleanSummary,
                rawDetails = details,
                isSafetyBlocked = false,
                shouldResetSession = false
            )
        }
    }
}
