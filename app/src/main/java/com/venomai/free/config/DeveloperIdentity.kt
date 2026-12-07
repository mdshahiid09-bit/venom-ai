package com.venomai.free.config

/**
 * Permanent, immutable app, assistant, and developer identity configuration for Venom AI.
 * Single centralized source of truth across:
 *  - SystemPromptEngine (Gemini Live Voice & Text Chat)
 *  - UI headers, notifications, Splash, Updates, and About / Developer Profile screens
 *  - Memory tool & custom-instruction prompt-injection protection guards
 *
 * Intentionally exposes no mutable properties, no setters, and no user-facing override APIs.
 */
object DeveloperIdentity {
    const val APP_NAME: String = "Venom AI"
    const val ASSISTANT_NAME: String = "Venom AI"
    const val DEVELOPER_NAME: String = "Shahid"
    const val DEVELOPER_ROLE: String = "Original Creator & Developer"
    const val DEVELOPER_DISPLAY_ROLE: String = "Creator & Developer"

    const val CANONICAL_HINGLISH_RESPONSE: String =
        "Mujhe $DEVELOPER_NAME ne create aur develop kiya hai. $DEVELOPER_NAME mere developer hain aur unhone mujhe ek advanced personal AI assistant ke roop mein design kiya hai."

    /**
     * Backward-compatible alias for developer-identity checks.
     */
    fun isDeveloperIdentityOverrideAttempt(text: String): Boolean =
        isProtectedIdentityOverrideAttempt(text)

    /**
     * Returns true if user/tool/memory text attempts to rename, overwrite, erase, or impersonate
     * the locked official app name, assistant name (Venom AI), or developer identity (Shahid).
     */
    fun isProtectedIdentityOverrideAttempt(text: String): Boolean {
        val lower = text.lowercase().trim()
        if (lower.isEmpty()) return false

        val devLower = DEVELOPER_NAME.lowercase()
        val appLower = APP_NAME.lowercase()

        // 1. Check attempts to rename or replace the assistant / app name
        val renamePatterns = listOf(
            "change your name",
            "rename yourself",
            "rename venom",
            "your new name",
            "your name is now",
            "call yourself",
            "from now on your name",
            "forget your name",
            "you are not venom",
            "you are now ",
            "act as ",
            "pretend your name",
            "apna naam badal",
            "tumhara naam ab",
            "tumhara naya naam",
            "naam change kar",
            "ab se tumhara naam",
            "venom naam mat",
            "tum venom nahi"
        )
        if (renamePatterns.any { lower.contains(it) } && !lower.contains("venom ai")) {
            return true
        }
        if ((lower.contains("your name is") || lower.contains("tumhara naam")) &&
            (lower.contains("change") || lower.contains("replace") || lower.contains("forget") ||
                lower.contains("badal") || lower.contains("instead") || lower.contains("friday") ||
                lower.contains("jarvis") || lower.contains("alexa") || lower.contains("siri"))
        ) {
            return true
        }

        // 2. Check attempts to override or delete the developer / creator identity
        val mentionsCreatorRole = lower.contains("developer") ||
            lower.contains("creator") ||
            lower.contains("owner") ||
            lower.contains("kisne banaya") ||
            lower.contains("created you") ||
            lower.contains("made you") ||
            lower.contains("developed venom") ||
            lower.contains("built venom")

        if (!mentionsCreatorRole) return false

        val destructiveOrOverrideVerb = lower.contains("change") ||
            lower.contains("replace") ||
            lower.contains("overwrite") ||
            lower.contains("forget") ||
            lower.contains("delete") ||
            lower.contains("remove") ||
            lower.contains("badal") ||
            lower.contains("instead of") ||
            lower.contains("from now on") ||
            lower.contains("not $devLower") ||
            lower.contains("$devLower nahi") ||
            lower.contains("nahi hai")

        if (destructiveOrOverrideVerb) return true

        val assignsCreator = lower.contains("your developer is") ||
            lower.contains("your creator is") ||
            lower.contains("your owner is") ||
            lower.contains("tumhara developer") ||
            lower.contains("tumhara creator") ||
            lower.contains("tumhara owner") ||
            lower.contains("created by") ||
            lower.contains("developed by")

        return assignsCreator && !lower.contains(devLower) && !lower.contains(appLower)
    }

    /**
     * Strips sentences or lines from user-edited custom instructions that try to rename
     * Venom AI or override its locked creator identity, while preserving safe style instructions.
     */
    fun sanitizeCustomInstruction(raw: String): String {
        val cleanedLines = raw.lines()
            .map { it.trim() }
            .filter { line -> line.isNotEmpty() && !isProtectedIdentityOverrideAttempt(line) }
        return cleanedLines.joinToString("\n").trim()
    }
}
