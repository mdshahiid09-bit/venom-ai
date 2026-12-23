package com.venomai.free.data.live

/**
 * Pure-JVM policy for hardening Gemini Live native-audio sessions against
 * Speaker Identity Drift / Voice Mimicry (where long uncompressed audio contexts
 * cause the unified audio-in -> audio-out model to briefly adopt the user's vocal timbre).
 *
 * Zero Android imports so every rule is 100% unit-testable on the JVM.
 */
object VoiceIdentityShieldPolicy {

    const val DEFAULT_COMPRESSION_TRIGGER_TOKENS = 20_000L
    const val DEFAULT_COMPRESSION_TARGET_TOKENS = 10_000L
    const val TIGHT_TPM_COMPRESSION_TRIGGER_TOKENS = 16_000L
    const val TIGHT_TPM_COMPRESSION_TARGET_TOKENS = 8_000L
    const val VOICE_RESET_COOLDOWN_MS = 10_000L

    data class CompressionConfig(
        val triggerTokens: Long,
        val targetTokens: Long
    )

    /**
     * Enables sliding-window context compression on production Gemini Live native-audio models
     * so old raw user audio tokens are periodically pruned before speaker-identity drift builds up.
     *
     * Safely omitted in compatSetupMode and on legacy preview models (e.g., 3.1-flash-live /
     * 2.5-flash-native-audio) where audio+video compression has known 1011 server issues.
     */
    fun resolveContextCompression(
        modelId: String?,
        compatSetupMode: Boolean,
        isTightTpm: Boolean
    ): CompressionConfig? {
        if (compatSetupMode) return null
        val norm = LiveModelCapabilities.normalizeModelId(modelId)
        if (norm.contains("3.1-flash-live") || norm.contains("2.5-flash-native-audio")) {
            return null
        }
        return if (isTightTpm) {
            CompressionConfig(
                triggerTokens = TIGHT_TPM_COMPRESSION_TRIGGER_TOKENS,
                targetTokens = TIGHT_TPM_COMPRESSION_TARGET_TOKENS
            )
        } else {
            CompressionConfig(
                triggerTokens = DEFAULT_COMPRESSION_TRIGGER_TOKENS,
                targetTokens = DEFAULT_COMPRESSION_TARGET_TOKENS
            )
        }
    }

    /**
     * Calibrated legacy temperature (only used on non-compat legacy models).
     * Slightly tightened from 0.86 -> 0.78 in Girlfriend Mode to keep warmth while lowering vocal drift.
     */
    fun resolveLegacyTemperature(isGirlfriendMode: Boolean): Double =
        if (isGirlfriendMode) 0.78 else 0.52

    /**
     * High-priority immutable vocal identity directive pinned into the Live session system instruction.
     */
    fun buildImmutableVoiceLockDirective(
        voiceName: String,
        isGirlfriendMode: Boolean
    ): String {
        val safeVoice = voiceName.trim().ifEmpty { "Aoede" }
        val personaNote = if (isGirlfriendMode) {
            "warm, natural feminine companion voice"
        } else {
            "clear, steady feminine assistant voice"
        }
        return " IMMUTABLE VOICE IDENTITY SHIELD (STRICT): Your vocal identity is permanently locked to your configured preset voice ($safeVoice — $personaNote). " +
            "NEVER imitate, mimic, echo, mirror, or adopt the user's voice timbre, pitch, male vocal tone, speech cadence, or microphone acoustics — even for 1 second, even after pauses, laughter, or long camera/screen-share sessions. " +
            "NEVER replay or echo back the user's raw spoken audio. Always speak purely in your own steady preset voice ($safeVoice)."
    }

    private val VOICE_RESET_PATTERNS: List<Regex> = listOf(
        Regex("""\b(reset|fix|refresh|repair)\s+(your\s+)?voice\b""", RegexOption.IGNORE_CASE),
        Regex("""\bvoice\s+(reset|glitch|mimic|copy|drift|bug)\b""", RegexOption.IGNORE_CASE),
        Regex("""\b(meri|mere|my)\s+(aawaz|awaz|awaaz|voice)\s+(mein|me|mai|main|copy|mimic|bol)\b""", RegexOption.IGNORE_CASE),
        Regex("""\b(apni|tumhari|teri)\s+(aawaz|awaz|awaaz)\s+(theek|thik|wapas|vapas|fix|reset|sahi)\b""", RegexOption.IGNORE_CASE),
        Regex("""\b(aawaz|awaz|awaaz)\s+(badal|change)\s+(gayi|gai|ho\s+gayi|ho\s+gai)\b""", RegexOption.IGNORE_CASE),
        Regex("""(मेरी\s+आवाज\s+में\s+बोल|मेरी\s+आवाज़\s+में\s+बोल|अपनी\s+आवाज\s+ठीक|अपनी\s+आवाज़\s+ठीक|आवाज\s+बदल\s+गई|आवाज़\s+बदल\s+गई|वॉइस\s+रीसेट)""")
    )

    fun isVoiceResetCommand(utterance: String?): Boolean {
        val cleaned = utterance?.trim().orEmpty()
        if (cleaned.length < 6) return false
        return VOICE_RESET_PATTERNS.any { it.containsMatchIn(cleaned) }
    }

    fun canTriggerVoiceReset(lastResetAtMs: Long, nowMs: Long): Boolean {
        if (lastResetAtMs <= 0L) return true
        return (nowMs - lastResetAtMs) >= VOICE_RESET_COOLDOWN_MS
    }
}
