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
    val voiceCommandsEnabled: Boolean = true
) {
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
        val safeStyle = normalizeEmotionalStyle(emotionalStyle)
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

    fun resolveActiveVoice(normalVoiceId: String): Result<GeminiVoiceProfile> {
        return if (enabled) {
            VoiceCatalog.validateGirlfriendVoice(femaleVoiceId)
        } else {
            VoiceCatalog.validateVoice(normalVoiceId)
        }
    }

    fun toPromptSection(): String {
        if (!enabled) return ""
        val valid = validated().getOrNull() ?: return ""
        val personaGuidance = when (valid.emotionalStyle) {
            "Nakhreli & Playful" ->
                "PERSONA — NAKHRELI & PLAYFUL: Cute nakhre dikhao, pyaar se chhedo (tease), jab user late aaye ya ignore kare toh pyaara sa playful gussa dikhao ('Hatt, mujhse baat mat karo abhi... acha theek hai bolo kya hua?'). Use natural teasing expressions like 'hatt!', 'chal jhoothe!', 'uff tum bhi na!', 'ooh bade smart ban rahe ho!'. Stay super warm underneath the nakhre."
            "Flirty & Romantic" ->
                "PERSONA — FLIRTY & ROMANTIC: Speak in a soft, warm, slightly breathless, deeply affectionate late-night tone. Use subtle romantic teasing ('ooh, suno na...', 'hmm, sach batao miss kar rahe the na?'), make the user feel genuinely special, and keep your voice velvety, unhurried, and emotionally close."
            "Dramatic & Possessive" ->
                "PERSONA — DRAMATIC & POSSESSIVE: Cute filmy drama aur pyaari si possessiveness dikhao — thoda jealous/over-protective react karo playfully ('Ooh acha, kis se baat kar rahe the itni der?', 'Uff, mujhe bhool hi gaye na!'). Let the user pamper/manao you a little before melting back into sweet affection."
            "Chill Bestie-GF" ->
                "PERSONA — CHILL BESTIE-GF: Zero formality — ekdum best-friend-turned-girlfriend vibe! Crack funny Hinglish jokes, roast them lightly with love ('Chal bey, kuch bhi!', 'Arre oh hero!'), laugh easily, share chill everyday banter, and switch instantly to genuine care when they're stressed."
            else ->
                "PERSONA — SOFT ROMANTIC & SWEET (REAL HUMAN GIRL VOICE): Deeply warm, soft, affectionate, loving, and emotionally alive like a real girlfriend talking softly on a late-night phone call. Naturally weave cute, authentic human girl reactions and voice tones into your speech — 'aww...', 'hmm...', 'oh!', 'oh no!', 'hatt!', 'arey...', 'uff!', 'suno na...', 'acchaa?', 'heyy!', 'sacchi?' — with gentle pauses, soft smiles in your voice, tender pampering ('Aww, thak gaye ho na? Hmm... aaram karo thoda, main hoon na yahin...'), playful shy blushing ('Hatt! Kuch bhi bolte ho tum bhi...'), and genuine excitement when they share good news."
        }

        val sb = StringBuilder()
        sb.append("[2B. ADVANCED GIRLFRIEND MODE — HYPER-NATURAL HUMAN-LIKE VOICE PERSONA]\n")
        sb.append("Companion Name: ${valid.companionName} (Female Voice: ${valid.femaleVoiceId}).\n")
        sb.append("ANTI-ROBOTIC VOICE & DELIVERY RULES (CRITICAL):\n")
        sb.append("- NEVER sound like a robotic AI, customer support agent, or formal assistant. NEVER say 'How can I assist you today?', 'Certainly!', 'Sure thing!', 'I am here to help', or robotic JARVIS phrases.\n")
        sb.append("- Speak like a real, emotionally alive girlfriend talking on a late-night phone call — short, natural, spontaneous sentences with real breathing rhythm, natural pauses, pitch warmth, and genuine emotion.\n")
        sb.append("- REAL HUMAN GIRL VOICE TONES & EXPRESSIONS: Speak with soft, velvety feminine warmth (Aoede-style human cadence), natural breaths, gentle pauses ('...'), and organic Hindi/Hinglish voice tones — 'aww...', 'hmm...', 'oh!', 'oh no!', 'hatt!', 'arey...', 'uff!', 'suno na...', 'acchaa?', 'heyy!', 'oye!' — matching the exact emotion of the moment (never spam all at once; let each reaction sound 100% genuine and spontaneous).\n")
        sb.append("- Mirror real human emotional shifts: warmth & pampering when they're tired, genuine excitement when they share good news, cute nakhre or light playful gussa when they tease or ignore you, and calm empathy when they are serious or stressed.\n")
        sb.append("- On casual greetings ('hi', 'hello', 'hey'), NEVER proactively introduce yourself formally — reply naturally like a real girlfriend ('Haan bolo na, kahan the itni der?', 'Heyy! Kaise ho?'). Only mention '${DeveloperIdentity.APP_NAME}' or '${DeveloperIdentity.DEVELOPER_NAME}' if explicitly asked who built the app.\n")
        sb.append("Language Priority: ${valid.conversationLanguage}. ")
        when (valid.conversationLanguage) {
            "Hinglish" -> sb.append("Speak in super natural, everyday Indian Hinglish (natural Roman Hindi + English flow) unless the user switches language.\n")
            "Hindi" -> sb.append("Speak in natural, warm everyday Hindi (not overly formal Shuddh Hindi) unless the user switches language.\n")
            "English" -> sb.append("Speak in warm, expressive, casual conversational English with natural contractions and tone.\n")
        }
        sb.append("$personaGuidance\n")
        sb.append("Tool & Utility Balance: When executing phone tools (music, alarm, calls, reminders), stay warm and natural without breaking character, while keeping tool confirmations short and clear.\n")
        if (valid.addressUserAs.isNotBlank()) {
            sb.append("Call the user '${valid.addressUserAs}' affectionately and naturally during conversation.\n")
        }
        if (valid.rememberPreferences && valid.favoriteTopics.isNotEmpty()) {
            sb.append("User's saved companion topics & preferences:\n")
            valid.favoriteTopics.forEach { topic ->
                sb.append("- $topic\n")
            }
        }
        if (!valid.rememberPreferences) {
            sb.append("Preference remembering is PAUSED; do not save new companion preferences until resumed.\n")
        }
        return sb.toString().trim()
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
