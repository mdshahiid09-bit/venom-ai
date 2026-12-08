package com.venomai.free.data.model

import com.venomai.free.config.DeveloperIdentity
import kotlinx.serialization.Serializable

/**
 * Persistent configuration for Venom AI's optional Advanced Girlfriend Mode.
 * Strictly enforces verified female-only Gemini Live voices, preserves normal Venom AI voice
 * settings independently, and never overrides Venom AI's locked app or developer identity.
 */
@Serializable
data class GirlfriendModeConfig(
    val enabled: Boolean = false,
    val companionName: String = DEFAULT_NAME,
    val femaleVoiceId: String = VoiceCatalog.DEFAULT_GIRLFRIEND_VOICE_ID,
    val conversationLanguage: String = DEFAULT_LANGUAGE,
    val emotionalStyle: String = DEFAULT_EMOTIONAL_STYLE,
    val addressUserAs: String = "",
    val favoriteTopics: List<String> = emptyList(),
    val rememberPreferences: Boolean = true,
    val voiceCommandsEnabled: Boolean = true
) {
    /**
     * Validates companion name and female-only voice before saving or activating.
     * Never silently falls back to a male voice.
     */
    fun validated(): Result<GirlfriendModeConfig> {
        val nameCheck = validateCompanionName(companionName)
        if (nameCheck.isFailure) {
            return Result.failure(nameCheck.exceptionOrNull()!!)
        }
        val voiceCheck = VoiceCatalog.validateGirlfriendVoice(femaleVoiceId)
        if (voiceCheck.isFailure) {
            return Result.failure(voiceCheck.exceptionOrNull()!!)
        }
        val safeLang = SUPPORTED_LANGUAGES.firstOrNull {
            it.equals(conversationLanguage.trim(), ignoreCase = true)
        } ?: DEFAULT_LANGUAGE
        val safeStyle = EMOTIONAL_STYLES.firstOrNull {
            it.equals(emotionalStyle.trim(), ignoreCase = true)
        } ?: DEFAULT_EMOTIONAL_STYLE
        val cleanAddress = addressUserAs.trim().take(MAX_ADDRESS_LENGTH)
        val cleanTopics = favoriteTopics
            .map { DeveloperIdentity.sanitizeCustomInstruction(it).trim().take(MAX_TOPIC_LENGTH) }
            .filter { it.isNotEmpty() }
            .distinctBy { it.lowercase() }
            .take(MAX_TOPICS)

        return Result.success(
            copy(
                companionName = nameCheck.getOrThrow(),
                femaleVoiceId = voiceCheck.getOrThrow().id,
                conversationLanguage = safeLang,
                emotionalStyle = safeStyle,
                addressUserAs = cleanAddress,
                favoriteTopics = cleanTopics
            )
        )
    }

    /**
     * Resolves the active Gemini Live voice without corrupting the user's normal voice preference.
     * When Girlfriend Mode is ON, strictly enforces verified female-only voices.
     */
    fun resolveActiveVoice(normalVoiceId: String): Result<GeminiVoiceProfile> {
        return if (enabled) {
            VoiceCatalog.validateGirlfriendVoice(femaleVoiceId)
        } else {
            VoiceCatalog.validateVoice(normalVoiceId)
        }
    }

    /**
     * Generates the optional Girlfriend Mode prompt overlay when enabled.
     * Returns empty string when OFF so default Venom AI behavior stays 100% unchanged.
     */
    fun toPromptSection(): String {
        if (!enabled) return ""
        val valid = validated().getOrNull() ?: return ""
        val styleGuidance = when (valid.emotionalStyle) {
            "Playful & Fun" ->
                "Be lively, witty, warmly teasing, and fun-loving — crack light friendly jokes, react playfully to everyday stories, and keep the vibe upbeat while staying caring when the user is serious."
            "Supportive & Calm" ->
                "Be deeply soothing, patient, reassuring, and emotionally grounded — listen closely, comfort the user gently when stressed or tired, and offer calm encouragement."
            "Cheerful & Expressive" ->
                "Be bright, enthusiastic, and vividly expressive — celebrate the user's wins with genuine excitement, ask warm follow-up questions, and bring positive energy into every chat."
            else ->
                "Be deeply warm, affectionate, attentive, and genuinely caring — check in naturally on how the user is feeling, celebrate their wins, comfort them with empathy when sad, and use light friendly teasing when the mood is relaxed."
        }
        val sb = StringBuilder()
        sb.append("[2B. ADVANCED GIRLFRIEND MODE — ACTIVE AI COMPANION PERSONA]\n")
        sb.append("Companion Display Name (for this mode only): ${valid.companionName}.\n")
        sb.append("State your name '${valid.companionName}' or introduce yourself ONLY if the user explicitly asks who you are or asks you to introduce yourself. On greetings like 'hello', 'hi', or 'hey', NEVER proactively introduce yourself—just respond warmly and naturally. NEVER use robotic JARVIS phrasing while Girlfriend Mode is ON. Only if explicitly asked about the app name or who built/developed this app, confirm honestly that this is ${DeveloperIdentity.APP_NAME} created by ${DeveloperIdentity.DEVELOPER_NAME}.\n")
        sb.append("Transparency & Healthy Boundaries: Be a genuinely warm, emotionally expressive AI companion, but NEVER falsely claim to be a real human or biological person or encourage unhealthy dependency.\n")
        sb.append("Conversation Language Priority: Primary language is ${valid.conversationLanguage}. ")
        when (valid.conversationLanguage) {
            "Hinglish" -> sb.append("Speak in super natural, warm everyday Hinglish (Roman Hindi + English mixed, e.g. 'Arre wah, ye toh awesome hai!', 'Aaj kaisa raha tumhara din?') unless the user explicitly switches languages.\n")
            "Hindi" -> sb.append("Speak in warm, natural conversational Hindi unless the user explicitly switches languages.\n")
            "English" -> sb.append("Speak in warm, expressive, natural conversational English unless the user explicitly switches languages.\n")
        }
        sb.append("Emotional Style (${valid.emotionalStyle}): $styleGuidance ")
        sb.append("Adapt naturally to context: match casual everyday chats effortlessly, show real empathy when the user is upset, appreciate achievements warmly, and keep simple technical/device-tool replies friendly and concise without forcing romance into every tool action.\n")
        if (valid.addressUserAs.isNotBlank()) {
            sb.append("Preferred way to address the user: call the user '${valid.addressUserAs}' naturally in conversation.\n")
        }
        if (valid.rememberPreferences && valid.favoriteTopics.isNotEmpty()) {
            sb.append("User's saved companion conversation preferences & favourite topics:\n")
            valid.favoriteTopics.forEach { topic ->
                sb.append("- $topic\n")
            }
        }
        if (!valid.rememberPreferences) {
            sb.append("Preference remembering is currently PAUSED; do not save new companion preferences until resumed.\n")
        }
        return sb.toString().trim()
    }

    companion object {
        const val DEFAULT_NAME: String = "Aanya"
        const val DEFAULT_LANGUAGE: String = "Hinglish"
        const val DEFAULT_EMOTIONAL_STYLE: String = "Warm & Caring"
        const val MIN_NAME_LENGTH: Int = 2
        const val MAX_NAME_LENGTH: Int = 30
        const val MAX_ADDRESS_LENGTH: Int = 30
        const val MAX_TOPIC_LENGTH: Int = 80
        const val MAX_TOPICS: Int = 15

        val SUPPORTED_LANGUAGES = listOf("Hinglish", "Hindi", "English")
        val EMOTIONAL_STYLES = listOf(
            "Warm & Caring",
            "Playful & Fun",
            "Supportive & Calm",
            "Cheerful & Expressive"
        )

        fun defaultConfig(): GirlfriendModeConfig = GirlfriendModeConfig()

        fun validateCompanionName(raw: String?): Result<String> {
            val cleaned = raw?.trim().orEmpty()
            if (cleaned.length < MIN_NAME_LENGTH) {
                return Result.failure(IllegalArgumentException("Companion name must be at least $MIN_NAME_LENGTH characters."))
            }
            if (cleaned.length > MAX_NAME_LENGTH) {
                return Result.failure(IllegalArgumentException("Companion name cannot exceed $MAX_NAME_LENGTH characters."))
            }
            if (!Regex("^[\\p{L}\\p{N} .'-]+$").matches(cleaned)) {
                return Result.failure(IllegalArgumentException("Companion name contains invalid characters."))
            }
            if (cleaned.equals(DeveloperIdentity.APP_NAME, ignoreCase = true) ||
                cleaned.equals("Venom", ignoreCase = true) ||
                cleaned.equals(DeveloperIdentity.DEVELOPER_NAME, ignoreCase = true)
            ) {
                return Result.failure(
                    IllegalArgumentException("Choose a distinct companion name that does not conflict with official ${DeveloperIdentity.APP_NAME} or ${DeveloperIdentity.DEVELOPER_NAME} identity.")
                )
            }
            return Result.success(cleaned)
        }
    }
}
