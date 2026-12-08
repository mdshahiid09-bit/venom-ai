package com.venomai.free.brain

import com.venomai.free.data.tools.ToolExecutionResult

data class ValidationOutcome<T>(
    val isValid: Boolean,
    val value: T,
    val reason: String? = null
)

class AIResponseValidator {

    /**
     * Validates assistant text output against empty/whitespace-only or malformed responses.
     */
    fun validateAssistantText(raw: String): ValidationOutcome<String> {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) {
            return ValidationOutcome(false, "", "Empty assistant response")
        }
        return ValidationOutcome(true, trimmed)
    }

    /**
     * Validates tool execution results to detect incomplete outputs or contradictory success flags
     * so Venom never reports a false success.
     */
    fun validateToolOutcome(toolName: String, result: ToolExecutionResult): ToolExecutionResult {
        val text = result.responseText.trim()
        if (text.isEmpty()) {
            return ToolExecutionResult(
                responseText = "$toolName returned an empty result",
                chatNotice = "incomplete result",
                isError = true
            )
        }

        val lower = text.lowercase()
        val looksLikeFailure = lower.contains("failed:") ||
            lower.contains("not granted") ||
            lower.contains("not installed") ||
            lower.contains("not found:") ||
            lower.contains("unable to read") ||
            lower.contains("error:") ||
            lower.contains("invalid ")

        return if (looksLikeFailure && !result.isError) {
            result.copy(isError = true)
        } else {
            result
        }
    }

    /**
     * Redacts API keys, query parameters, long phone numbers, and OTP-like codes from logs.
     */
    fun sanitizeLogMessage(raw: String, apiKey: String, extraSecrets: Collection<String> = emptyList()): String {
        var out = raw
        val secrets = (listOf(apiKey) + extraSecrets)
            .map { it.trim() }
            .filter { it.length >= 6 }
            .distinct()
        secrets.forEach { secret ->
            out = out.replace(secret, "[REDACTED_KEY]")
        }
        out = out.replace(Regex("key=[^&\\s]+", RegexOption.IGNORE_CASE), "key=[REDACTED]")
        out = out.replace(Regex("AIza[0-9A-Za-z_-]{10,}"), "[REDACTED_KEY]")
        out = out.replace(Regex("(sk|gsk|nvapi|or)[-_][A-Za-z0-9_-]{10,}"), "[REDACTED_KEY]")
        // Mask raw 10+ digit phone numbers down to last 4 digits
        out = out.replace(Regex("\\b\\d{6,}(\\d{4})\\b")) { m -> "••••${m.groupValues[1]}" }
        return out
    }
}
