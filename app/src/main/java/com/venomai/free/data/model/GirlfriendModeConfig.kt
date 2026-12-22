package com.venomai.free.data.model

import com.venomai.free.config.DeveloperIdentity
import kotlinx.serialization.Serializable

/**
 * Persistent configuration for Venom AI's Advanced Girlfriend Mode.
 * Strictly enforces verified Female-Only Gemini Live voices (14 female voices),
 * hyper-natural conversational prosody (hmm, ooh, aww, uff, hatt, chal, oh),
 * and 5 distinct human-like girlfriend personas.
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
    val voiceCommandsEnabled: Boolean = true,
    val activeToneFamily: String = "Romantic & Affectionate",
    val activeTonePreset: String = "Soft Romantic",
    val conversationBehaviour: String = "Daily Romantic",
    val naturalReactionsEnabled: Boolean = true,
    val dynamicPitchAndPausesEnabled: Boolean = true
) {
    fun validated(): Result<GirlfriendModeConfig> {
        val nameCheck = validateCompanionName(companionName)
        if (nameCheck.isFailure) {
            return Result.failure(nameCheck.exceptionOrNull() ?: IllegalArgumentException("Invalid companion name."))
        }
        val voiceCheck = VoiceCatalog.validateGirlfriendVoice(femaleVoiceId)
        if (voiceCheck.isFailure) {
            return Result.failure(voiceCheck.exceptionOrNull() ?: IllegalArgumentException("Invalid companion voice."))
        }
        val safeLang = SUPPORTED_LANGUAGES.firstOrNull {
            it.equals(conversationLanguage.trim(), ignoreCase = true)
        } ?: DEFAULT_LANGUAGE
        val safeStyle = normalizeEmotionalStyle(emotionalStyle)
        val cleanAddress = addressUserAs.trim().take(MAX_ADDRESS_LENGTH)
        val cleanTopics = favoriteTopics
            .map { DeveloperIdentity.sanitizeCustomInstruction(it).trim().take(MAX_TOPIC_LENGTH) }
            .filter { it.isNotEmpty() }
            .distinctBy { it.lowercase() }
            .take(MAX_TOPICS)

        val safeFamily = GirlfriendVoiceEngine.normalizeToneFamily(activeToneFamily)
        val safeTone = GirlfriendVoiceEngine.normalizeTonePreset(safeFamily, activeTonePreset)
        val safeBehaviour = GirlfriendVoiceEngine.normalizeBehaviour(conversationBehaviour)
        return Result.success(
            copy(
                companionName = nameCheck.getOrThrow(),
                femaleVoiceId = voiceCheck.getOrThrow().id,
                conversationLanguage = safeLang,
                emotionalStyle = safeStyle,
                addressUserAs = cleanAddress,
                favoriteTopics = cleanTopics,
                activeToneFamily = safeFamily,
                activeTonePreset = safeTone,
                conversationBehaviour = safeBehaviour
            )
        )
    }

    fun resolveActiveVoice(normalVoiceId: String): Result<GeminiVoiceProfile> {
        return if (enabled) {
            VoiceCatalog.validateGirlfriendVoice(femaleVoiceId)
        } else {
            VoiceCatalog.validateVoice(normalVoiceId)
        }
    }

    fun toPromptSection(): String {
        if (!enabled) return ""
        return GirlfriendVoiceEngine.buildFullVoiceEnginePrompt(this)
    }

    companion object {
        const val DEFAULT_NAME: String = "Aanya"
        const val DEFAULT_LANGUAGE: String = "Hinglish"
        const val DEFAULT_EMOTIONAL_STYLE: String = "Sweet & Caring"
        const val MIN_NAME_LENGTH: Int = 2
        const val MAX_NAME_LENGTH: Int = 30
        const val MAX_ADDRESS_LENGTH: Int = 30
        const val MAX_TOPIC_LENGTH: Int = 80
        const val MAX_TOPICS: Int = 15

        val SUPPORTED_LANGUAGES = listOf("Hinglish", "Hindi", "English")
        val EMOTIONAL_STYLES = listOf(
            "Sweet & Caring",
            "Nakhreli & Playful",
            "Flirty & Romantic",
            "Dramatic & Possessive",
            "Chill Bestie-GF"
        )

        fun normalizeEmotionalStyle(raw: String): String {
            val t = raw.trim()
            EMOTIONAL_STYLES.firstOrNull { it.equals(t, ignoreCase = true) }?.let { return it }
            return when (t.lowercase()) {
                "warm & caring", "supportive & calm" -> "Sweet & Caring"
                "playful & fun", "cheerful & expressive" -> "Nakhreli & Playful"
                else -> DEFAULT_EMOTIONAL_STYLE
            }
        }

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
