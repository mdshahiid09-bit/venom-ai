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
 * Verified prebuilt voice catalog supported across all active Gemini Live API models
 * (gemini-3.8-live, gemini-4-live, gemini-3.1-flash-live-preview, gemini-2.5-flash-native-audio).
 * Source: Google Gemini Live API / Firebase AI Logic official prebuiltVoiceConfig documentation.
 */
object VoiceCatalog {
    const val DEFAULT_VOICE_ID: String = "Fenrir"
    const val DEFAULT_GIRLFRIEND_VOICE_ID: String = "Aoede"

    val allVoices: List<GeminiVoiceProfile> = listOf(
        // Verified Male Voices
        GeminiVoiceProfile(
            id = "Fenrir",
            displayName = "Fenrir",
            description = "Excitable, composed, tactical assistant delivery",
            toneTag = "EXCITABLE",
            gender = VoiceGender.MALE
        ),
        GeminiVoiceProfile(
            id = "Charon",
            displayName = "Charon",
            description = "Informative, calm, authoritative voice",
            toneTag = "INFORMATIVE",
            gender = VoiceGender.MALE
        ),
        GeminiVoiceProfile(
            id = "Puck",
            displayName = "Puck",
            description = "Upbeat, energetic, conversational tone",
            toneTag = "UPBEAT",
            gender = VoiceGender.MALE
        ),
        GeminiVoiceProfile(
            id = "Orus",
            displayName = "Orus",
            description = "Firm, steady, confident delivery",
            toneTag = "FIRM",
            gender = VoiceGender.MALE
        ),
        // Verified Female Voices (Also the strict female-only pool for Girlfriend Mode)
        GeminiVoiceProfile(
            id = "Aoede",
            displayName = "Aoede",
            description = "Breezy, warm, expressive natural voice",
            toneTag = "BREEZY",
            gender = VoiceGender.FEMALE
        ),
        GeminiVoiceProfile(
            id = "Kore",
            displayName = "Kore",
            description = "Firm, clear, crisp, balanced delivery",
            toneTag = "FIRM",
            gender = VoiceGender.FEMALE
        ),
        GeminiVoiceProfile(
            id = "Leda",
            displayName = "Leda",
            description = "Youthful, lively, friendly tone",
            toneTag = "YOUTHFUL",
            gender = VoiceGender.FEMALE
        ),
        GeminiVoiceProfile(
            id = "Zephyr",
            displayName = "Zephyr",
            description = "Bright, smooth, natural conversational voice",
            toneTag = "BRIGHT",
            gender = VoiceGender.FEMALE
        )
    )

    fun maleVoices(): List<GeminiVoiceProfile> = allVoices.filter { it.gender == VoiceGender.MALE }

    fun femaleVoices(): List<GeminiVoiceProfile> = allVoices.filter { it.gender == VoiceGender.FEMALE }

    fun findById(id: String?): GeminiVoiceProfile? {
        if (id.isNullOrBlank()) return null
        return allVoices.firstOrNull { it.id.equals(id.trim(), ignoreCase = true) }
    }

    /**
     * Validates a Gemini Live voice ID without silently switching to an unrelated voice.
     */
    fun validateVoice(id: String?): Result<GeminiVoiceProfile> {
        val cleaned = id?.trim().orEmpty()
        if (cleaned.isEmpty()) {
            return Result.failure(IllegalArgumentException("Voice ID is empty. Please select a supported Gemini Live voice."))
        }
        val match = findById(cleaned)
            ?: return Result.failure(
                IllegalArgumentException("Voice '$cleaned' is not supported by the current Gemini Live model.")
            )
        return Result.success(match)
    }

    /**
     * Strict female-only check for Girlfriend Mode (Part 6). Male voices are never allowed.
     */
    fun isAllowedForGirlfriendMode(id: String?): Boolean {
        val voice = findById(id) ?: return false
        return voice.gender == VoiceGender.FEMALE
    }

    /**
     * Validates a voice for Girlfriend Mode. Never falls back to a male voice.
     */
    fun validateGirlfriendVoice(id: String?): Result<GeminiVoiceProfile> {
        val cleaned = id?.trim().orEmpty()
        if (cleaned.isEmpty()) {
            return Result.failure(IllegalArgumentException("No female voice selected for Girlfriend Mode."))
        }
        val match = findById(cleaned)
            ?: return Result.failure(
                IllegalArgumentException("Voice '$cleaned' is unavailable in the verified Gemini Live catalog.")
            )
        if (match.gender != VoiceGender.FEMALE) {
            return Result.failure(
                IllegalArgumentException("Voice '${match.displayName}' is a male voice and is not allowed in Girlfriend Mode.")
            )
        }
        return Result.success(match)
    }
}
