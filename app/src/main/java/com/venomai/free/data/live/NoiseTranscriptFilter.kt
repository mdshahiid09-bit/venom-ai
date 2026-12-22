package com.venomai.free.data.live

import java.text.Normalizer
import java.util.Locale

/**
 * Pure-JVM filter that silently drops background-noise / shor-sharaba ASR hallucinations
 * (such as lone "qué", "aló", "gracias", "merci", subtitle artifacts, or stray punctuation)
 * and guarantees strict selected-language resolution (default: 100% Hinglish).
 */
object NoiseTranscriptFilter {

    const val DEFAULT_LANGUAGE = "Hinglish"

    private val PROTECTED_SHORT_WORDS = setOf(
        "hi", "ok", "no", "yes", "on", "off", "go",
        "ruko", "stop", "wait", "bas", "haan", "han", "nahi", "nhi",
        "sun", "bol", "bolo", "band", "kholo", "play", "pause", "next",
        "back", "home", "call", "bhai", "baby", "jaan", "yaar", "arey", "hmm", "acha", "accha"
    )

    private val FOREIGN_NOISE_EXACT = setOf(
        // Spanish / Portuguese ASR noise hallucinations common in Indian room chatter
        "que", "qué", "q", "alo", "aló", "como", "cómo", "hola", "si", "sí",
        "gracias", "muchas gracias", "por favor", "bueno", "buenos", "buenas",
        "perdon", "perdón", "disculpa", "oye", "mira", "claro", "vale", "nada",
        "esta bien", "está bien", "muy bien", "obrigado", "obrigada", "sim", "oi",
        // French / Italian / German stray noise hallucinations
        "merci", "oui", "bonjour", "salut", "pardon", "ciao", "allora", "bene",
        "grazie", "prego", "danke", "bitte", "guten", "hallo", "ja", "nein",
        // Other common Whisper/Live-ASR silence hallucinations
        "arigato", "arigatou", "konnichiwa", "annyeong", "kamsahamnida",
        "music", "applause", "laughter", "silence", "noise", "inaudible", "unintelligible",
        "uh", "um", "er", "ah", "eh", "oh", "shh", "tss", "tsk"
    )

    private val HALLUCINATION_SUBSTRINGS = listOf(
        "thanks for watching",
        "thank you for watching",
        "please subscribe",
        "like and subscribe",
        "subtitles by",
        "captions by",
        "amara.org",
        "transcribed by",
        "translated by",
        "[music]",
        "(music)",
        "[applause]",
        "(applause)",
        "[laughter]",
        "(laughter)",
        "[silence]",
        "♪",
        "♫"
    )

    /**
     * Resolves the strictly locked response language.
     * Always defaults to "Hinglish" whenever unset or blank.
     */
    fun resolveEffectiveLanguage(preferredLanguageId: String?, languageCode: String?): String {
        val pref = preferredLanguageId?.trim().orEmpty()
        if (pref.isNotBlank()) {
            return when (pref.lowercase(Locale.ROOT)) {
                "hinglish", "hi-latn", "hi-en", "default" -> "Hinglish"
                "hindi", "hi", "hi-in" -> "Hindi"
                "english", "en", "en-in", "en-us", "en-gb" -> "English"
                "urdu", "ur", "ur-in", "ur-pk" -> "Urdu"
                "punjabi", "pa", "pa-in" -> "Punjabi"
                else -> pref.replaceFirstChar { if (it.isLowerCase()) it.titlecase(Locale.ROOT) else it.toString() }
            }
        }
        val code = languageCode?.trim()?.lowercase(Locale.ROOT).orEmpty()
        return when {
            code.isBlank() -> DEFAULT_LANGUAGE
            code == "hinglish" || code == "hi-latn" -> "Hinglish"
            code.startsWith("hi") -> "Hinglish"
            code.startsWith("en") -> "English"
            code.startsWith("ur") -> "Urdu"
            code.startsWith("pa") -> "Punjabi"
            else -> DEFAULT_LANGUAGE
        }
    }

    /**
     * Returns true if the transcribed chunk/utterance is background noise,
     * a lone foreign ASR hallucination (like "qué", "aló", "gracias", "merci"),
     * a subtitle artifact, or empty/punctuation-only noise that should be SILENTLY skipped.
     */
    fun isNoiseOrGhostTranscript(raw: String?): Boolean {
        if (raw == null) return true
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return true

        val lowerRaw = trimmed.lowercase(Locale.ROOT)
        if (HALLUCINATION_SUBSTRINGS.any { lowerRaw.contains(it) }) return true

        // Drop pure CJK / Hangul / Cyrillic / Thai / Japanese kana hallucinations when user didn't speak them
        if (containsUnexpectedForeignNoiseScript(trimmed)) return true

        // Normalize accents & strip surrounding punctuation (e.g. "¿Qué?" -> "que")
        val normalized = normalizeToken(lowerRaw)
        if (normalized.isEmpty()) return true

        // Never block known real short commands in Hinglish/English
        if (normalized in PROTECTED_SHORT_WORDS) return false

        // Exact foreign/filler noise token match
        if (normalized in FOREIGN_NOISE_EXACT) return true

        // Multi-word utterance where EVERY word is a known foreign noise token (e.g. "que alo")
        val words = normalized.split(Regex("\\s+")).filter { it.isNotBlank() }
        if (words.isNotEmpty() && words.all { it in FOREIGN_NOISE_EXACT }) return true

        // Single stray Latin character (e.g. "k", "e", "a") that isn't a real word
        if (normalized.length == 1 && normalized[0] in 'a'..'z') return true

        return false
    }

    private val FOREIGN_REPLY_PHRASES = listOf(
        "en que puedo ayudarte",
        "en qué puedo ayudarte",
        "como puedo ayudarte",
        "cómo puedo ayudarte",
        "puedo ayudarte",
        "lo siento",
        "no entiendo",
        "que necesitas",
        "qué necesitas",
        "comment puis je",
        "je peux vous aider",
        "come posso aiutarti",
        "wie kann ich dir helfen"
    )

    /**
     * Detects when Gemini Live accidentally starts replying in Spanish/French/Italian/German
     * (like "¿En qué puedo ayudarte?") in response to background noise while the user's
     * selected language is Hinglish, Hindi, English, Urdu, or Punjabi.
     */
    fun isForeignNoiseReply(outputText: String?, selectedLanguage: String?): Boolean {
        if (outputText.isNullOrBlank()) return false
        val lang = selectedLanguage?.trim()?.lowercase(Locale.ROOT).orEmpty()
        if (lang in setOf("spanish", "espanol", "español", "french", "français", "italian", "german", "portuguese")) {
            return false
        }
        val raw = outputText.trim()
        val lower = raw.lowercase(Locale.ROOT)
        // Inverted Spanish punctuation is never part of Hinglish/Hindi/English
        if (raw.contains('¿') || raw.contains('¡')) return true
        val normalized = normalizeToken(lower)
        if (FOREIGN_REPLY_PHRASES.any { lower.contains(it) || normalized.contains(normalizeToken(it)) }) {
            return true
        }
        return false
    }

    private fun normalizeToken(input: String): String {
        val decomposed = Normalizer.normalize(input, Normalizer.Form.NFD)
            .replace(Regex("\\p{M}+"), "")
        return decomposed
            .replace(Regex("[^\\p{L}\\p{N}\\s]"), " ")
            .replace(Regex("\\s+"), " ")
            .trim()
            .lowercase(Locale.ROOT)
    }

    private fun containsUnexpectedForeignNoiseScript(text: String): Boolean {
        var foreignCount = 0
        var letterCount = 0
        for (ch in text) {
            if (!ch.isLetter()) continue
            letterCount++
            val block = Character.UnicodeBlock.of(ch)
            val isExpected = block == Character.UnicodeBlock.BASIC_LATIN ||
                block == Character.UnicodeBlock.LATIN_1_SUPPLEMENT ||
                block == Character.UnicodeBlock.DEVANAGARI ||
                block == Character.UnicodeBlock.ARABIC ||
                block == Character.UnicodeBlock.GURMUKHI
            if (!isExpected) foreignCount++
        }
        return letterCount > 0 && foreignCount * 2 >= letterCount
    }
}
