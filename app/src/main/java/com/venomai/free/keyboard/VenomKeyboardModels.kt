package com.venomai.free.keyboard

import androidx.compose.ui.graphics.Color
import kotlinx.serialization.Serializable

@Serializable
enum class KeyboardAiProvider(
    val displayName: String,
    val baseHint: String
) {
    GEMINI("Gemini", "AIza... (blank = use app key)"),
    GROQ("Groq", "gsk_..."),
    OPENROUTER("OpenRouter", "sk-or-...")
}

@Serializable
enum class KeyboardTransformMode(val label: String, val instruction: String) {
    FIX_GRAMMAR(
        "Fix",
        "Fix spelling, grammar, punctuation, and clarity while preserving the user's exact language (Hinglish/Hindi/English) and meaning."
    ),
    FORMAL(
        "Formal",
        "Rewrite into polite, crisp, professional wording while keeping the user's language and intent."
    ),
    CASUAL(
        "Casual",
        "Rewrite into friendly, natural, relaxed chat wording while keeping the user's language and intent."
    ),
    SHORTEN(
        "Shorten",
        "Make the message concise and punchy without losing the core meaning."
    ),
    EXPAND(
        "Expand",
        "Expand smoothly with natural clarity and helpful detail without fluff."
    );

    companion object {
        fun fromRaw(raw: String?): KeyboardTransformMode {
            val upper = raw?.trim()?.uppercase().orEmpty()
            return entries.firstOrNull { it.name == upper || it.label.equals(raw?.trim(), ignoreCase = true) }
                ?: FIX_GRAMMAR
        }
    }
}

@Serializable
enum class KeyboardSpeedPreset(
    val label: String,
    val charDelayMs: Long,
    val wpmHint: String
) {
    INSTANT("Instant", 0L, "Instant"),
    GHOST_LIGHTNING("AI Fast", 11L, "~900 WPM"),
    PRO_FAST("Blazing AI", 15L, "~680 WPM"),
    DEMO_REEL("Demo", 85L, "~115 WPM"),
    HUMAN_NATURAL("Human", 95L, "~55 WPM");

    companion object {
        fun fromRaw(raw: String?): KeyboardSpeedPreset? {
            return when (raw?.trim()?.uppercase()) {
                "INSTANT", "0" -> INSTANT
                "AI_FAST", "GHOST_LIGHTNING", "FAST", "BLAZING", "TURBO" -> GHOST_LIGHTNING
                "BLAZING_AI", "PRO_FAST", "NATURAL" -> PRO_FAST
                "DEMO", "DEMO_REEL", "SLOW" -> DEMO_REEL
                "HUMAN", "HUMAN_NATURAL", "REAL_HUMAN" -> HUMAN_NATURAL
                else -> null
            }
        }
    }
}

@Serializable
enum class KeyboardHeightPreset(
    val label: String,
    val keyHeightDp: Float
) {
    COMPACT("Compact", 44f),
    NORMAL("Normal", 48f),
    TALL("Tall", 52f)
}

@Serializable
enum class KeyboardGlowTheme(
    val label: String,
    val primaryHex: Long,
    val secondaryHex: Long,
    val trailHex: Long
) {
    VENOM_PRISM("Prism", 0xFF00E5FFL, 0xFF7C4DFFL, 0xFFFF007FL),
    CYAN_PULSE("Cyan", 0xFF00E5FFL, 0xFF2979FFL, 0xFF18FFFFL),
    VIOLET_NEON("Violet", 0xFFD500F9L, 0xFF7C4DFFL, 0xFFFF4081L),
    EMERALD_MATRIX("Emerald", 0xFF00E676L, 0xFF1DE9B6L, 0xFF76FF03L),
    SOLAR_GOLD("Gold", 0xFFFFD54FL, 0xFFFFB300L, 0xFFFF6D00L);

    val primary: Color get() = Color(primaryHex)
    val secondary: Color get() = Color(secondaryHex)
    val trail: Color get() = Color(trailHex)
}

@Serializable
enum class KeyboardTranslatorLanguage(
    val displayName: String,
    val code: String
) {
    ENGLISH("English", "en"),
    HINDI("Hindi", "hi"),
    HINGLISH("Hinglish", "hi-Latn"),
    SPANISH("Spanish", "es"),
    ARABIC("Arabic", "ar"),
    FRENCH("French", "fr"),
    GERMAN("German", "de"),
    JAPANESE("Japanese", "ja"),
    URDU("Urdu", "ur"),
    BENGALI("Bengali", "bn"),
    TAMIL("Tamil", "ta")
}

enum class KeyboardLayer {
    ALPHA,
    SYMBOLS,
    SYMBOLS_EXTRA,
    EMOJI
}

enum class LiveTypeGateResult {
    ALLOWED,
    PLAN_REQUIRED,
    TOGGLE_OFF,
    IME_NOT_ACTIVE,
    PRIVACY_LOCKED,
    EMPTY_TEXT
}

@Serializable
data class VenomKeyboardSettings(
    val liveTypingEnabled: Boolean = true,
    val speedPreset: KeyboardSpeedPreset = KeyboardSpeedPreset.GHOST_LIGHTNING,
    val heightPreset: KeyboardHeightPreset = KeyboardHeightPreset.NORMAL,
    val glowTheme: KeyboardGlowTheme = KeyboardGlowTheme.VENOM_PRISM,
    val showNumberRow: Boolean = true,
    val hapticsEnabled: Boolean = true,
    val hapticStrengthMs: Int = 14,
    val keySoundEnabled: Boolean = false,
    val longPressDelayMs: Int = 340,
    val autoSend: Boolean = false,
    val translatorTargetLanguage: KeyboardTranslatorLanguage = KeyboardTranslatorLanguage.ENGLISH,
    val selectedProvider: KeyboardAiProvider = KeyboardAiProvider.GEMINI,
    val selectedModelId: String = "",
    val availableModels: List<String> = emptyList(),
    val humanTypingEnabled: Boolean = false,
    val humanTypingTypos: Boolean = false,
    val suggestionsEnabled: Boolean = true,
    val nextWordSuggestionsEnabled: Boolean = true,
    val autoCorrectEnabled: Boolean = false,
    val autoCapitalizeEnabled: Boolean = true,
    val clipboardEnabled: Boolean = true,
    val activeLanguage: String = "EN",
    val oneHandedMode: String = "OFF"
)

data class PressedTrailPoint(
    val keyId: String,
    val timestampMs: Long
)

data class VenomKeyboardLiveState(
    val isTyping: Boolean = false,
    val isAiBusy: Boolean = false,
    val statusText: String = "",
    val statusBanner: String? = null,
    val errorText: String? = null,
    val currentWpm: Int = 0,
    val activeKeyId: String? = null,
    val activeKeyLabel: String? = null,
    val activeKeyIsDelete: Boolean = false,
    val activeKeySeq: Long = 0L,
    val trailPoints: List<PressedTrailPoint> = emptyList(),
    val meaningPreview: String? = null,
    val translatorModeActive: Boolean = false,
    val quickAiBarOpen: Boolean = false,
    val clipboardPreview: String? = null,
    val clipboardHistory: List<String> = emptyList(),
    val canUndo: Boolean = false,
    val isPrivacyLocked: Boolean = false,
    val isListeningVoice: Boolean = false,
    val imeActionLabel: String = "Enter",
    val imeActionCode: Int = 0,
    val imeCustomActionLabel: String? = null,
    val isMultilineField: Boolean = false,
    val clipboardEntries: List<ClipboardClipItem> = emptyList(),
    val suggestions: List<String> = emptyList(),
    val activeWordPrefix: String = "",
    val bestCorrection: String? = null,
    val lastAutocorrectOriginal: String? = null,
    val lastAutocorrectCommitted: String? = null,
    val toolbarExpanded: Boolean = false
)

data class LiveTypeCommand(
    val text: String,
    val speedPreset: KeyboardSpeedPreset? = null,
    val replacePreviousChars: Int = 0,
    val meaningPreview: String? = null,
    val autoSendAfter: Boolean = false
)

data class KeyboardInputSnapshot(
    val beforeCursor: String = "",
    val afterCursor: String = "",
    val selectedText: String = "",
    val clipboardSnippet: String = "",
    val isPrivacyLocked: Boolean = false
)
