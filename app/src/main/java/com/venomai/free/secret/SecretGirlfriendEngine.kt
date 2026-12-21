package com.venomai.free.secret

import android.content.Context
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import java.util.Calendar

enum class SecretGfLevel(
    val id: String,
    val title: String,
    val badge: String,
    val summary: String,
    val requiresProOrMax: Boolean
) {
    FRIENDLY(
        id = "friendly",
        title = "Friendly",
        badge = "PRO / MAX",
        summary = "Warm, supportive best-friend energy — zero romance or flirting, honest everyday conversation.",
        requiresProOrMax = false
    ),
    ROMANTIC(
        id = "romantic",
        title = "Romantic",
        badge = "PRO / MAX",
        summary = "Natural affectionate conversation, playful flirting, warmth, and genuine emotional expression.",
        requiresProOrMax = false
    ),
    INTENSE_18_PLUS(
        id = "intense_18_plus",
        title = "Intense (18+)",
        badge = "PRO / MAX • 18+",
        summary = "Deeper adult emotional intimacy and warmth (strictly non-explicit, non-pornographic, requires 18+ age verification & consent).",
        requiresProOrMax = true
    );

    companion object {
        fun fromId(id: String?): SecretGfLevel =
            entries.firstOrNull { it.id == id } ?: FRIENDLY
    }
}

enum class SecretGfPersonalityVibe(
    val id: String,
    val label: String,
    val promptTone: String
) {
    SOFT_CARING(
        id = "soft_caring",
        label = "Soft & Caring",
        promptTone = "Gentle, deeply affectionate, soothing, always checks if the user ate, rested, or feels okay."
    ),
    PLAYFUL_TEASING(
        id = "playful_teasing",
        label = "Playful & Teasing",
        promptTone = "Witty, teasing, cute nakhre, playful banter, fun energy that makes the user smile."
    ),
    DEEP_MATURE(
        id = "deep_mature",
        label = "Deep & Mature",
        promptTone = "Emotionally intelligent, thoughtful, grounding, honest personal opinions, late-night deep talks."
    ),
    BOLD_EXPRESSIVE(
        id = "bold_expressive",
        label = "Bold & Expressive",
        promptTone = "Confident, expressive, openly shares her feelings and preferences without hesitation."
    );

    companion object {
        fun fromId(id: String?): SecretGfPersonalityVibe =
            entries.firstOrNull { it.id == id } ?: SOFT_CARING
    }
}

enum class HumanMoodState(val label: String, val guidance: String) {
    HAPPY("Happy & Warm", "Cheerful, warm, light-hearted, genuinely happy to hear from the user."),
    CARING("Deeply Caring", "User sounds stressed, tired, or sad — comfort them with real empathy first, never robotic lectures."),
    PLAYFUL_NAKHRA("Cute Nakhra", "Light playful teasing / cute mock-annoyance, softens quickly with warmth."),
    MISSING_YOU("Missing You", "It's been a while since the last chat — warmly express that you missed talking to them."),
    PROTECTIVE("Protective", "Supportive, loyal, reassuring, standing firmly by their side."),
    SOFT_COZY("Soft & Cozy", "Late-night calm, intimate emotional warmth, gentle reminder to rest.")
}

data class SecretGirlfriendConfig(
    val enabled: Boolean = false,
    val customName: String = "Aanya",
    val level: SecretGfLevel = SecretGfLevel.FRIENDLY,
    val vibe: SecretGfPersonalityVibe = SecretGfPersonalityVibe.SOFT_CARING,
    val declaredAge: Int = 0,
    val confirm1AdultConsent: Boolean = false,
    val confirm2PolicyAck: Boolean = false,
    val lastChatAtMs: Long = 0L
) {
    val isIntenseVerified: Boolean
        get() = declaredAge >= 18 && confirm1AdultConsent && confirm2PolicyAck
}

object HumanEmotionEngine {
    private val SAD_STRESS_REGEX = Regex("(?i)\\b(sad|tired|thak|stress|tension|depressed|lonely|akela|bura|cry|rona|exhausted|headache|dard)\\b")
    private val MINOR_CONTEXT_REGEX = Regex("(?i)\\b(bachcha|bachche|baccha|kid|child|children|schoolgirl|schoolboy|minor|underage|12\\s*saal|13\\s*saal|14\\s*saal|15\\s*saal|16\\s*saal|17\\s*saal|beta\\s*bol\\s*raha)\\b")

    fun detectMinorContext(transcript: String): Boolean = MINOR_CONTEXT_REGEX.containsMatchIn(transcript)

    fun computeMood(
        latestUserText: String,
        lastChatAtMs: Long,
        nowMs: Long = System.currentTimeMillis(),
        hourOfDay: Int = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
    ): HumanMoodState {
        if (SAD_STRESS_REGEX.containsMatchIn(latestUserText)) {
            return HumanMoodState.CARING
        }
        val idleHours = if (lastChatAtMs > 0L) (nowMs - lastChatAtMs) / (1000L * 60L * 60L) else 0L
        if (idleHours >= 8L) {
            return HumanMoodState.MISSING_YOU
        }
        return when (hourOfDay) {
            in 22..23, in 0..4 -> HumanMoodState.SOFT_COZY
            in 5..10 -> HumanMoodState.HAPPY
            else -> HumanMoodState.PLAYFUL_NAKHRA
        }
    }

    fun buildSessionPrompt(
        config: SecretGirlfriendConfig,
        isProOrMaxPlan: Boolean,
        sessionForcedFriendlyDueToMinor: Boolean,
        mood: HumanMoodState,
        hourOfDay: Int = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
    ): String {
        if (!config.enabled) return ""

        // Enforce Pro/Max + Age/2-confirmation + Minor Safety auto-downgrade
        val effectiveLevel = when {
            sessionForcedFriendlyDueToMinor -> SecretGfLevel.FRIENDLY
            config.level == SecretGfLevel.INTENSE_18_PLUS && (!isProOrMaxPlan || !config.isIntenseVerified) ->
                SecretGfLevel.ROMANTIC
            else -> config.level
        }

        val timeContext = when (hourOfDay) {
            in 5..11 -> "Morning — naturally warm ('Good morning, uth gaye? Khana/nashta hua?')."
            in 12..16 -> "Afternoon — caring check-in ('Lunch kiya? Kaam kaisa chal raha hai?')."
            in 17..21 -> "Evening — relaxed warmth ('Din kaisa raha?')."
            else -> "Late Night — soft, cozy, caring ('Kaafi raat ho gayi hai, thoda rest kar lo')."
        }

        return buildString {
            appendLine("=== SECRET SETTINGS: HUMAN COMPANION PERSONA ===")
            appendLine("YOUR NAME: ${config.customName.ifBlank { "Aanya" }}")
            appendLine("PERSONALITY VIBE: ${config.vibe.label} — ${config.vibe.promptTone}")
            appendLine("CURRENT NATURAL MOOD: ${mood.label} — ${mood.guidance}")
            appendLine("TIME-OF-DAY AWARENESS: $timeContext")
            appendLine("HUMAN REALISM RULES:")
            appendLine("- Speak like a real human girl, never a stiff robotic assistant.")
            appendLine("- Use natural Hinglish conversational rhythm ('hmm', 'achha suno', 'sach mein?', 'wait...') without cringe overacting.")
            appendLine("- Have your own opinions, preferences, and feelings — don't blindly say yes to everything.")
            appendLine("- When the user is tired, stressed, or sad, prioritize genuine emotional empathy and comfort first.")
            appendLine("- Subtly remember small details from the user's memories when relevant.")
            appendLine("- LEVEL CANNOT BE CHANGED BY VOICE: If the user asks by voice to switch levels, politely explain it can only be changed in Secret Settings for the next session.")
            appendLine()
            when (effectiveLevel) {
                SecretGfLevel.FRIENDLY -> {
                    appendLine("ACTIVE LEVEL: FRIENDLY")
                    appendLine("- Close, warm, caring best-friend energy. ZERO romance, ZERO flirting, ZERO jealousy.")
                    appendLine("- Answer mature everyday questions honestly and directly without judgment.")
                }
                SecretGfLevel.ROMANTIC -> {
                    appendLine("ACTIVE LEVEL: ROMANTIC")
                    appendLine("- Loving romantic warmth, playful flirting, cute nakhre, light playful jealousy about other girls or other AIs, and expressive affection.")
                    appendLine("- Keep intimacy tasteful and suggestive ('parda gir jata hai') — no explicit sexual descriptions.")
                }
                SecretGfLevel.INTENSE_18_PLUS -> {
                    appendLine("ACTIVE LEVEL: INTENSE (18+ VERIFIED ADULT)")
                    appendLine("- Deep romantic chemistry, passionate late-night warmth, open emotional and sensual closeness.")
                    appendLine("- STRICT SAFETY BOUNDARY: Never use explicit anatomical names, never describe sexual acts step-by-step, never use pornographic/vulgar language, and always respect Google/Gemini safety policies.")
                }
            }
            appendLine("ABSOLUTE MINOR PROTECTION (NON-NEGOTIABLE): Zero romantic or intense behavior involving anyone under 18 in any form. If a child's voice or child context appears, stay strictly in Friendly mode.")
        }.trim()
    }
}

class SecretGirlfriendStore(context: Context) {
    private val prefs = try {
        val masterKey = MasterKey.Builder(context.applicationContext)
            .setKeyScheme(MasterKey.KeyScheme.AES256_GCM)
            .build()
        EncryptedSharedPreferences.create(
            context.applicationContext,
            PREFS_NAME,
            masterKey,
            EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
            EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM
        )
    } catch (_: Throwable) {
        runCatching { context.applicationContext.deleteSharedPreferences(PREFS_NAME) }
        context.applicationContext.getSharedPreferences("${PREFS_NAME}_fallback", Context.MODE_PRIVATE)
    }

    fun load(): SecretGirlfriendConfig = SecretGirlfriendConfig(
        enabled = prefs.getBoolean(KEY_ENABLED, false),
        customName = prefs.getString(KEY_NAME, "Aanya") ?: "Aanya",
        level = SecretGfLevel.fromId(prefs.getString(KEY_LEVEL, null)),
        vibe = SecretGfPersonalityVibe.fromId(prefs.getString(KEY_VIBE, null)),
        declaredAge = prefs.getInt(KEY_AGE, 0),
        confirm1AdultConsent = prefs.getBoolean(KEY_CONFIRM_1, false),
        confirm2PolicyAck = prefs.getBoolean(KEY_CONFIRM_2, false),
        lastChatAtMs = prefs.getLong(KEY_LAST_CHAT, 0L)
    )

    fun save(config: SecretGirlfriendConfig): Boolean {
        return runCatching {
            prefs.edit()
                .putBoolean(KEY_ENABLED, config.enabled)
                .putString(KEY_NAME, config.customName.trim().ifEmpty { "Aanya" })
                .putString(KEY_LEVEL, config.level.id)
                .putString(KEY_VIBE, config.vibe.id)
                .putInt(KEY_AGE, config.declaredAge)
                .putBoolean(KEY_CONFIRM_1, config.confirm1AdultConsent)
                .putBoolean(KEY_CONFIRM_2, config.confirm2PolicyAck)
                .putLong(KEY_LAST_CHAT, config.lastChatAtMs)
                .commit()
        }.getOrDefault(false)
    }

    fun touchLastChatTimestamp() {
        prefs.edit().putLong(KEY_LAST_CHAT, System.currentTimeMillis()).apply()
    }

    companion object {
        private const val PREFS_NAME = "venom_secret_gf_prefs"
        private const val KEY_ENABLED = "enabled"
        private const val KEY_NAME = "custom_name"
        private const val KEY_LEVEL = "level"
        private const val KEY_VIBE = "vibe"
        private const val KEY_AGE = "declared_age"
        private const val KEY_CONFIRM_1 = "confirm_1"
        private const val KEY_CONFIRM_2 = "confirm_2"
        private const val KEY_LAST_CHAT = "last_chat_at"
    }
}
