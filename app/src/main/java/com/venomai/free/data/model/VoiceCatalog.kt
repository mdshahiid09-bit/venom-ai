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
 * Complete official catalog of all 30 prebuilt Gemini Live API voices
 * (16 Male + 14 Female) supported across Gemini Live / Native Audio models.
 * Girlfriend Mode strictly allows Female voices only.
 */
object VoiceCatalog {
    const val DEFAULT_VOICE_ID: String = "Fenrir"
    const val DEFAULT_GIRLFRIEND_VOICE_ID: String = "Aoede"

    val allVoices: List<GeminiVoiceProfile> = listOf(
        // ==================== MALE VOICES (16) ====================
        GeminiVoiceProfile("Fenrir", "Fenrir", "Excitable, composed, tactical assistant delivery", "EXCITABLE", VoiceGender.MALE),
        GeminiVoiceProfile("Charon", "Charon", "Informative, calm, authoritative voice", "INFORMATIVE", VoiceGender.MALE),
        GeminiVoiceProfile("Puck", "Puck", "Upbeat, energetic, conversational tone", "UPBEAT", VoiceGender.MALE),
        GeminiVoiceProfile("Orus", "Orus", "Firm, steady, confident delivery", "FIRM", VoiceGender.MALE),
        GeminiVoiceProfile("Achird", "Achird", "Friendly, approachable, warm male voice", "FRIENDLY", VoiceGender.MALE),
        GeminiVoiceProfile("Algenib", "Algenib", "Gravelly, deep, textured cinematic tone", "GRAVELLY", VoiceGender.MALE),
        GeminiVoiceProfile("Algieba", "Algieba", "Smooth, polished, relaxed delivery", "SMOOTH", VoiceGender.MALE),
        GeminiVoiceProfile("Alnilam", "Alnilam", "Firm, resonant, decisive presence", "FIRM", VoiceGender.MALE),
        GeminiVoiceProfile("Enceladus", "Enceladus", "Breathy, soft-spoken, calm late-night tone", "BREATHY", VoiceGender.MALE),
        GeminiVoiceProfile("Iapetus", "Iapetus", "Clear, articulate, crisp everyday voice", "CLEAR", VoiceGender.MALE),
        GeminiVoiceProfile("Rasalgethi", "Rasalgethi", "Informative, thoughtful, explanatory tone", "INFORMATIVE", VoiceGender.MALE),
        GeminiVoiceProfile("Sadachbia", "Sadachbia", "Lively, animated, expressive speaker", "LIVELY", VoiceGender.MALE),
        GeminiVoiceProfile("Sadaltager", "Sadaltager", "Knowledgeable, poised, mentor-like tone", "KNOWLEDGEABLE", VoiceGender.MALE),
        GeminiVoiceProfile("Schedar", "Schedar", "Even, balanced, grounded delivery", "EVEN", VoiceGender.MALE),
        GeminiVoiceProfile("Umbriel", "Umbriel", "Easy-going, casual, chill friend vibe", "EASY-GOING", VoiceGender.MALE),
        GeminiVoiceProfile("Zubenelgenubi", "Zubenelgenubi", "Casual, natural, effortless everyday tone", "CASUAL", VoiceGender.MALE),

        // ==================== FEMALE VOICES (14 — Girlfriend Mode Female-Only Pool) ====================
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

    fun maleVoices(): List<GeminiVoiceProfile> = allVoices.filter { it.gender == VoiceGender.MALE }

    fun femaleVoices(): List<GeminiVoiceProfile> = allVoices.filter { it.gender == VoiceGender.FEMALE }

    fun findById(id: String?): GeminiVoiceProfile? {
        if (id.isNullOrBlank()) return null
        return allVoices.firstOrNull { it.id.equals(id.trim(), ignoreCase = true) }
    }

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
     * Strict female-only check for Girlfriend Mode. Male voices are never allowed.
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
