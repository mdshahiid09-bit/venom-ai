package com.venomai.free.brain

import com.venomai.free.data.tools.ToolExecutionResult

class AIResponseProcessor {

    /**
     * Formats tool outcomes cleanly for the Gemini Live model so it responds
     * in natural Hinglish/English without ever fabricating a success message.
     */
    fun formatToolOutcomeForModel(toolName: String, result: ToolExecutionResult): String {
        return if (result.isError) {
            "FAILED ($toolName): ${result.responseText}. Explain this failure honestly to the user."
        } else {
            result.responseText
        }
    }

    /**
     * Cleans raw assistant transcript text for crisp chat display.
     */
    fun cleanDisplayText(raw: String): String {
        var cleaned = raw
            .replace("**", "")
            .replace("### ", "")
            .replace("## ", "")
            .trim()

        val roboticPrefixes = listOf(
            "As an AI language model, ",
            "As an AI, ",
            "Certainly! ",
            "Sure! Here is ",
            "Of course! "
        )
        for (prefix in roboticPrefixes) {
            if (cleaned.startsWith(prefix, ignoreCase = true) && cleaned.length > prefix.length + 12) {
                cleaned = cleaned.substring(prefix.length).trimStart()
            }
        }
        return cleaned
    }

    /**
     * Converts raw network/API exceptions into clear, calm user-facing guidance
     * without leaking any API key or query parameters.
     */
    fun formatIntelligentError(rawError: String, apiKey: String): String {
        val sanitized = if (apiKey.length >= 6) {
            rawError.replace(apiKey, "[REDACTED]")
        } else {
            rawError
        }.replace(Regex("key=[^&\\s]+"), "key=[REDACTED]")

        return when {
            sanitized.contains("401") || sanitized.contains("403") ->
                "API authentication failed. Please check your Gemini API key in Settings -> Gemini API Key."
            sanitized.contains("429") || sanitized.contains("quota", ignoreCase = true) ->
                "Gemini API rate limit reached. Wait a few seconds and try again."
            sanitized.contains("Unable to resolve host", ignoreCase = true) ||
                sanitized.contains("timeout", ignoreCase = true) ->
                "Network connection dropped. Check your internet and tap the orb to reconnect."
            else -> sanitized
        }
    }
}
