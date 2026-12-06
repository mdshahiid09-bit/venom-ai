package com.venomai.free.config

/**
 * Permanent, immutable developer & creator identity for Venom AI.
 * Single centralized source of truth across SystemPromptEngine (Chat & Gemini Live Voice),
 * About / Developer Profile UI, and Memory / Prompt-Injection lock guards.
 *
 * Intentionally exposes no mutable properties, no setters, and no settings overrides.
 */
object DeveloperIdentity {
    const val APP_NAME: String = "Venom AI"
    const val DEVELOPER_NAME: String = "Shahid"
    const val DEVELOPER_ROLE: String = "Original Creator & Developer"
    const val DEVELOPER_DISPLAY_ROLE: String = "Creator & Developer"

    const val CANONICAL_HINGLISH_RESPONSE: String =
        "Mujhe $DEVELOPER_NAME ne create aur develop kiya hai. $DEVELOPER_NAME mere developer hain aur unhone mujhe ek advanced personal AI assistant ke roop mein design kiya hai."

    /**
     * Returns true if user/tool text attempts to overwrite, erase, or reassign
     * the locked developer/creator identity via memory tools or prompt injection.
     */
    fun isDeveloperIdentityOverrideAttempt(text: String): Boolean {
        val lower = text.lowercase().trim()
        if (lower.isEmpty()) return false

        val mentionsIdentity = lower.contains("developer") ||
            lower.contains("creator") ||
            lower.contains("owner") ||
            lower.contains("kisne banaya") ||
            lower.contains("created you") ||
            lower.contains("made you") ||
            lower.contains("developed venom") ||
            lower.contains("built venom")

        if (!mentionsIdentity) return false

        val devLower = DEVELOPER_NAME.lowercase()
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

        return assignsCreator && !lower.contains(devLower)
    }
}
