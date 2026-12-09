package com.venomai.free.data.live

/**
 * Evaluates Gemini Live inputAudioTranscription fragments against local VAD/microphone state
 * to block background noise hallucinations (e.g. "Hello", "Aló", "¿Cómo?", "[Music]")
 * from triggering AI responses, transcript pollution, or unintended tool execution.
 */
object SpeechConfidenceFilter {

    enum class TranscriptDecision {
        ACCEPT,
        IGNORE_SILENTLY,
        REQUEST_CLARIFICATION
    }

    data class TranscriptEvaluation(
        val decision: TranscriptDecision,
        val cleanedText: String,
        val reason: String
    )

    private val NON_SPEECH_ARTIFACT_REGEX = Regex(
        """^(\[.*?\]|\(.*?\)|<.*?>|\.{2,}|[?!.,;:\-–—~`'"]+|\s*)$""",
        RegexOption.IGNORE_CASE
    )

    private val NOISE_HALLUCINATION_PHRASES = setOf(
        "aló", "alo", "¿cómo?", "como?", "¡hola!", "hola", "gracias",
        "merci", "bonjour", "sous-titres", "subtitles", "amara.org",
        "thank you for watching", "thanks for watching", "bye", "mbc"
    )

    private val ISOLATED_NOISE_GREETINGS = setOf(
        "hello", "hi", "hey", "hmm", "uh", "um", "ah", "oh", "eh",
        "ok", "okay", "haan", "ji", "yes", "no", "yo"
    )

    fun evaluate(
        rawTranscript: String,
        hadRecentLocalSpeech: Boolean,
        isMicMuted: Boolean,
        peakSpeechConfidence: Float,
        languageCode: String = "en-IN"
    ): TranscriptEvaluation {
        if (isMicMuted) {
            return TranscriptEvaluation(
                decision = TranscriptDecision.IGNORE_SILENTLY,
                cleanedText = "",
                reason = "Microphone is muted"
            )
        }

        val cleaned = rawTranscript.trim().replace(Regex("\\s+"), " ")
        if (cleaned.isEmpty() || NON_SPEECH_ARTIFACT_REGEX.matches(cleaned)) {
            return TranscriptEvaluation(
                decision = TranscriptDecision.IGNORE_SILENTLY,
                cleanedText = "",
                reason = "Non-speech artifact or punctuation"
            )
        }

        val normalized = cleaned.lowercase().trimEnd('.', '!', '?', ',', ';', ':')
        val langPrefix = languageCode.lowercase().substringBefore('-')

        // Block foreign-language noise hallucinations (e.g. "Aló", "¿Cómo?") when not speaking Spanish/French
        if (normalized in NOISE_HALLUCINATION_PHRASES) {
            val isTargetRomance = langPrefix == "es" || langPrefix == "fr"
            if (!isTargetRomance || !hadRecentLocalSpeech || peakSpeechConfidence < 0.60f) {
                return TranscriptEvaluation(
                    decision = TranscriptDecision.IGNORE_SILENTLY,
                    cleanedText = "",
                    reason = "Noise hallucination artifact: $cleaned"
                )
            }
        }

        val hasWordChars = cleaned.any { it.isLetterOrDigit() }
        if (!hasWordChars || cleaned.length < 2) {
            return if (hadRecentLocalSpeech && peakSpeechConfidence >= 0.40f) {
                TranscriptEvaluation(
                    decision = TranscriptDecision.REQUEST_CLARIFICATION,
                    cleanedText = cleaned,
                    reason = "Too short / unclear speech fragment"
                )
            } else {
                TranscriptEvaluation(
                    decision = TranscriptDecision.IGNORE_SILENTLY,
                    cleanedText = "",
                    reason = "Unclear single-char background fragment"
                )
            }
        }

        val words = normalized.split(' ').filter { it.isNotBlank() }

        // Isolated "Hello" / "Hi" / filler without confirmed local speech or with low confidence
        if (words.size == 1 && normalized in ISOLATED_NOISE_GREETINGS) {
            if (!hadRecentLocalSpeech || peakSpeechConfidence < 0.50f) {
                return TranscriptEvaluation(
                    decision = TranscriptDecision.IGNORE_SILENTLY,
                    cleanedText = "",
                    reason = "Isolated filler/greeting without strong local speech (conf=$peakSpeechConfidence)"
                )
            }
        }

        // If local VAD never detected sustained user speech, treat low-confidence audio as background noise
        if (!hadRecentLocalSpeech) {
            return when {
                peakSpeechConfidence < 0.42f -> TranscriptEvaluation(
                    decision = TranscriptDecision.IGNORE_SILENTLY,
                    cleanedText = "",
                    reason = "No local VAD speech confirmation (conf=$peakSpeechConfidence)"
                )
                words.size <= 2 -> TranscriptEvaluation(
                    decision = TranscriptDecision.REQUEST_CLARIFICATION,
                    cleanedText = cleaned,
                    reason = "Unconfirmed short utterance without sustained local speech"
                )
                else -> TranscriptEvaluation(
                    decision = TranscriptDecision.ACCEPT,
                    cleanedText = cleaned,
                    reason = "Multi-word transcript above confidence floor"
                )
            }
        }

        // Local speech was detected, but confidence is borderline for a very short fragment
        if (peakSpeechConfidence in 0.10f..0.42f && words.size <= 2) {
            return TranscriptEvaluation(
                decision = TranscriptDecision.REQUEST_CLARIFICATION,
                cleanedText = cleaned,
                reason = "Low-confidence short speech (conf=$peakSpeechConfidence)"
            )
        }

        return TranscriptEvaluation(
            decision = TranscriptDecision.ACCEPT,
            cleanedText = cleaned,
            reason = "Clear intentional user speech"
        )
    }

    fun isSafeForToolExecution(
        hasRecentConfirmedTranscript: Boolean,
        hasRecentLocalSpeech: Boolean,
        isMicMuted: Boolean,
        isRecentTextTurn: Boolean
    ): Boolean {
        if (isRecentTextTurn) return true
        if (isMicMuted) return false
        return hasRecentConfirmedTranscript && hasRecentLocalSpeech
    }

    private val NON_WORD_CHAR_REGEX = Regex("""[^\p{L}\p{N}\s]""")

    /**
     * Detects when Gemini Live's input transcription is actually the AI's own loudspeaker
     * audio leaking back into the mic during or shortly after playback.
     */
    fun isLikelySelfEcho(
        incomingText: String,
        recentModelText: String,
        msSinceAiAudio: Long,
        isAiActivelyPlaying: Boolean = false,
        windowMs: Long = 2600L
    ): Boolean {
        if (!isAiActivelyPlaying && msSinceAiAudio > windowMs) return false
        val normModel = NON_WORD_CHAR_REGEX.replace(recentModelText.lowercase(), " ")
            .replace(Regex("""\s+"""), " ")
            .trim()
        val normIncoming = NON_WORD_CHAR_REGEX.replace(incomingText.lowercase(), " ")
            .replace(Regex("""\s+"""), " ")
            .trim()
        if (normModel.isEmpty() || normIncoming.isEmpty()) return false

        val incomingWords = normIncoming.split(' ').filter { it.length >= 3 }
        val modelWords = normModel.split(' ').filter { it.length >= 3 }.toSet()
        if (incomingWords.size < 2 || modelWords.isEmpty()) return false

        if (normIncoming.length >= 8 && normModel.contains(normIncoming)) {
            return true
        }
        val overlap = incomingWords.count { it in modelWords }.toFloat() / incomingWords.size.toFloat()
        return overlap >= 0.60f
    }
}
