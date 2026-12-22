package com.venomai.free.data.model

enum class VoiceGender(val label: String) {
    MALE("Male"),
    FEMALE("Female")
}

data class GeminiVoiceProfile(
    val id: String,
    val displayName: String,
    val description: String,
    val toneTag: String,
    val gender: VoiceGender
)

/**
 * Official female-only catalog of all 14 verified prebuilt Gemini Live API female voices.
 * All male voices have been permanently removed app-wide to eliminate gender-flip glitches.
 */
object VoiceCatalog {
    const val DEFAULT_VOICE_ID: String = "Aoede"
    const val DEFAULT_GIRLFRIEND_VOICE_ID: String = "Aoede"

    val allVoices: List<GeminiVoiceProfile> = listOf(
        GeminiVoiceProfile("Aoede", "Aoede", "Breezy, warm, expressive natural voice", "BREEZY", VoiceGender.FEMALE),
        GeminiVoiceProfile("Kore", "Kore", "Firm, clear, crisp, balanced delivery", "FIRM", VoiceGender.FEMALE),
        GeminiVoiceProfile("Leda", "Leda", "Youthful, lively, playful friendly tone", "YOUTHFUL", VoiceGender.FEMALE),
        GeminiVoiceProfile("Zephyr", "Zephyr", "Bright, smooth, natural conversational voice", "BRIGHT", VoiceGender.FEMALE),
        GeminiVoiceProfile("Achernar", "Achernar", "Soft, gentle, tender affectionate voice", "SOFT", VoiceGender.FEMALE),
        GeminiVoiceProfile("Autonoe", "Autonoe", "Bright, radiant, cheerful expressive tone", "BRIGHT", VoiceGender.FEMALE),
        GeminiVoiceProfile("Callirrhoe", "Callirrhoe", "Easy-going, relaxed, sweet natural flow", "EASY-GOING", VoiceGender.FEMALE),
        GeminiVoiceProfile("Despina", "Despina", "Smooth, velvety, romantic late-night tone", "SMOOTH", VoiceGender.FEMALE),
        GeminiVoiceProfile("Erinome", "Erinome", "Clear, articulate, poised female voice", "CLEAR", VoiceGender.FEMALE),
        GeminiVoiceProfile("Gacrux", "Gacrux", "Mature, grounded, emotionally warm tone", "MATURE", VoiceGender.FEMALE),
        GeminiVoiceProfile("Laomedeia", "Laomedeia", "Upbeat, bubbly, teasing lively delivery", "UPBEAT", VoiceGender.FEMALE),
        GeminiVoiceProfile("Pulcherrima", "Pulcherrima", "Forward, bold, confident expressive voice", "FORWARD", VoiceGender.FEMALE),
        GeminiVoiceProfile("Sulafat", "Sulafat", "Warm, caring, deeply comforting voice", "WARM", VoiceGender.FEMALE),
        GeminiVoiceProfile("Vindemiatrix", "Vindemiatrix", "Gentle, calm, soothing intimate tone", "GENTLE", VoiceGender.FEMALE)
    )

    fun maleVoices(): List<GeminiVoiceProfile> = emptyList()

    fun femaleVoices(): List<GeminiVoiceProfile> = allVoices

    fun findById(id: String?): GeminiVoiceProfile? {
        if (id.isNullOrBlank()) return null
        return allVoices.firstOrNull { it.id.equals(id.trim(), ignoreCase = true) }
    }

    /**
     * Permanently migrates any empty, unknown, or removed legacy male voice ID
     * to the verified default female voice (Aoede).
     */
    fun resolveSafeFemaleVoiceId(id: String?): String {
        val match = findById(id)
        return if (match != null && match.gender == VoiceGender.FEMALE) {
            match.id
        } else {
            DEFAULT_VOICE_ID
        }
    }

    fun validateVoice(id: String?): Result<GeminiVoiceProfile> {
        val cleaned = id?.trim().orEmpty()
        if (cleaned.isEmpty()) {
            return Result.failure(IllegalArgumentException("Voice ID is empty. Please select a supported female Gemini Live voice."))
        }
        val match = findById(cleaned)
            ?: return Result.failure(
                IllegalArgumentException("Voice '$cleaned' is not allowed. Only verified female voices are supported.")
            )
        return Result.success(match)
    }

    fun isAllowedForGirlfriendMode(id: String?): Boolean {
        val voice = findById(id) ?: return false
        return voice.gender == VoiceGender.FEMALE
    }

    fun validateGirlfriendVoice(id: String?): Result<GeminiVoiceProfile> = validateVoice(id)
}
