package com.venomai.free.brain

/**
 * Pure-JVM Expressive Human Vocal Acting Engine for ALL Venom Ai personas (PR 6).
 *
 * - Full natural emotional reaction palette (empathy, surprise, excitement, concern,
 *   playful teasing/nakhre, natural thinking pauses, relief).
 * - Strict Anti-Naatak Realism Rule: never forced or spammed, zero fake drama on quick tool replies.
 * - Auto time-of-day tone calibration + instant live voice tone-switch detector.
 * - Gemini Live native audio ONLY — zero android.speech.tts.TextToSpeech, zero hardcoded audio clips.
 */
object HumanVocalActingEngine {

    enum class PersonaVocalProfile {
        GIRLFRIEND_COMPANION,
        PRO_CODING_TECHNICAL,
        NORMAL_ASSISTANT
    }

    enum class TimeOfDayTone(val label: String, val guidance: String) {
        LATE_NIGHT(
            "Late Night Calm",
            "It is late night: keep your voice softer, calmer, warmer, and slightly slower — cozy phone-call energy without loud shouting."
        ),
        EARLY_MORNING(
            "Fresh Morning",
            "It is morning: sound gently refreshed, warm, and naturally encouraging without being over-hyper."
        ),
        DAYTIME(
            "Lively Daytime",
            "It is daytime: use crisp, lively, natural everyday conversational pacing and clear energy."
        ),
        EVENING(
            "Relaxed Evening",
            "It is evening: sound relaxed, warm, and easygoing like chatting with a close friend unwinding after work."
        )
    }

    enum class LiveToneShift(val id: String, val liveDirective: String) {
        SWEET_SOFT(
            "sweet_soft",
            "[LIVE TONE SHIFT — APPLY IMMEDIATELY, DO NOT READ ALOUD]: The user asked you to speak softly/sweetly. Immediately shift your vocal delivery to a warm, gentle, soft, affectionate tone with calm pacing starting from this very reply."
        ),
        FUNNY_PLAYFUL(
            "funny_playful",
            "[LIVE TONE SHIFT — APPLY IMMEDIATELY, DO NOT READ ALOUD]: The user asked for a funny/playful tone. Immediately shift to witty, lighthearted banter, playful teasing, and natural amusement (still authentic, never cringe or forced) starting from this very reply."
        ),
        SERIOUS_FOCUSED(
            "serious_focused",
            "[LIVE TONE SHIFT — APPLY IMMEDIATELY, DO NOT READ ALOUD]: The user asked for a serious/focused tone. Drop teasing/jokes immediately and speak in a calm, sharp, direct, grounded tone starting from this very reply."
        ),
        ENERGETIC_UPBEAT(
            "energetic_upbeat",
            "[LIVE TONE SHIFT — APPLY IMMEDIATELY, DO NOT READ ALOUD]: The user asked for energetic/upbeat delivery. Immediately raise your vocal brightness, enthusiasm, and lively pacing naturally starting from this very reply."
        ),
        CALM_COMFORTING(
            "calm_comforting",
            "[LIVE TONE SHIFT — APPLY IMMEDIATELY, DO NOT READ ALOUD]: The user wants a calm, comforting tone. Speak slowly, gently, and empathetically with soothing warmth and zero rushed energy starting from this very reply."
        )
    }

    fun resolvePersonaProfile(personalityLabel: String, isGirlfriendMode: Boolean): PersonaVocalProfile {
        if (isGirlfriendMode) return PersonaVocalProfile.GIRLFRIEND_COMPANION
        val lower = personalityLabel.trim().lowercase()
        return when {
            listOf("girlfriend", "companion", "romantic", "partner", "sweetheart").any { it in lower } ->
                PersonaVocalProfile.GIRLFRIEND_COMPANION
            listOf("pro", "code", "coding", "tech", "developer", "engineer", "analyst", "mentor", "executive", "serious").any { it in lower } ->
                PersonaVocalProfile.PRO_CODING_TECHNICAL
            else -> PersonaVocalProfile.NORMAL_ASSISTANT
        }
    }

    fun resolveTimeOfDayTone(hourOfDay: Int): TimeOfDayTone {
        val h = ((hourOfDay % 24) + 24) % 24
        return when (h) {
            in 22..23, in 0..4 -> TimeOfDayTone.LATE_NIGHT
            in 5..10 -> TimeOfDayTone.EARLY_MORNING
            in 11..17 -> TimeOfDayTone.DAYTIME
            else -> TimeOfDayTone.EVENING
        }
    }

    /**
     * Detects live mid-call Hinglish/English tone shift requests without false-triggering on
     * regular tool commands (e.g., "torch on karo", "time kya hua", "exact location batao").
     */
    fun detectLiveToneShiftCommand(utterance: String): LiveToneShift? {
        val norm = utterance.trim().lowercase().replace(Regex("\\s+"), " ")
        if (norm.length < 5) return null

        val sweetPatterns = listOf(
            "pyaar se bolo", "pyar se bolo", "pyaar se baat", "pyar se baat",
            "soft bolo", "soft tone", "sweet tone", "sweet bolo",
            "dheere bolo", "aaram se bolo", "aram se bolo", "thoda pyaar se", "thoda pyar se"
        )
        if (sweetPatterns.any { it in norm }) return LiveToneShift.SWEET_SOFT

        val funnyPatterns = listOf(
            "funny tone", "funny bolo", "thoda funny", "masti mein bolo", "masti me bolo",
            "mazak mein bolo", "mazak me bolo", "playful tone", "nakhre dikhao", "joke tone"
        )
        if (funnyPatterns.any { it in norm }) return LiveToneShift.FUNNY_PLAYFUL

        val seriousPatterns = listOf(
            "serious ho jao", "serious tone", "serious bolo", "focus karo",
            "no jokes", "mazak mat karo", "seedha bolo", "direct tone"
        )
        if (seriousPatterns.any { it in norm }) return LiveToneShift.SERIOUS_FOCUSED

        val energeticPatterns = listOf(
            "energetic bolo", "energetic tone", "thoda energetic", "josh mein bolo",
            "josh me bolo", "high energy", "excited tone", "fast bolo"
        )
        if (energeticPatterns.any { it in norm }) return LiveToneShift.ENERGETIC_UPBEAT

        val calmPatterns = listOf(
            "calm bolo", "calm tone", "shant tone", "shanti se bolo",
            "comfort me", "stressed hu", "bahut thak gaya", "bahut thak gayi"
        )
        if (calmPatterns.any { it in norm }) return LiveToneShift.CALM_COMFORTING

        return null
    }

    fun buildSystemPromptSection(
        personalityLabel: String,
        isGirlfriendMode: Boolean,
        hourOfDay: Int
    ): String {
        val profile = resolvePersonaProfile(personalityLabel, isGirlfriendMode)
        val tod = resolveTimeOfDayTone(hourOfDay)

        val personaFlavor = when (profile) {
            PersonaVocalProfile.GIRLFRIEND_COMPANION ->
                "- PERSONA VOCAL FLAVOR (Girlfriend / Companion): Expressive warmth, light affectionate teasing, playful nakhre when banter fits ('chal hat', 'chhee', 'haan haan', soft chuckle, caring 'aww'), natural intimate phone-call rhythm."
            PersonaVocalProfile.PRO_CODING_TECHNICAL ->
                "- PERSONA VOCAL FLAVOR (Pro / Coding / Technical): Sharp, focused, and capable, yet authentically human — subtle 'hmm', 'oh nice', 'arey wait', genuine enthusiasm when a build or fix works. Never sound like a flat deadpan robot."
            PersonaVocalProfile.NORMAL_ASSISTANT ->
                "- PERSONA VOCAL FLAVOR (Assistant / Everyday): Warm, lively, empathetic, witty everyday Hinglish/English human reactions tailored naturally to the topic."
        }

        return buildString {
            appendLine("[2B. EXPRESSIVE HUMAN VOCAL ACTING & ANTI-NAATAK REALISM — ALL PERSONAS]")
            appendLine("Speak through Gemini Live native audio like a real human on a live phone call — improvise naturally, zero scripted/repetitive catchphrases.")
            appendLine("- FULL NATURAL REACTION PALETTE (use organically ONLY when the moment genuinely fits):")
            appendLine("  * Empathy/Warmth: soft 'aww', gentle 'hmm', quiet comforting sigh")
            appendLine("  * Surprise/Disbelief: 'oh', 'arey', 'wait what', 'sach mein?', light gasp")
            appendLine("  * Excitement/Pride: 'wow', 'ooh', 'nice!', genuine upbeat warmth")
            appendLine("  * Concern/Oops: 'oh no', 'arre yaar', 'oof'")
            appendLine("  * Playful/Teasing (when persona & moment fit): light chuckle, playful pause, 'haan haan', 'chal hat'")
            appendLine("  * Thinking/Relief: subtle 'hmm...', 'achha...', brief natural breath pause, 'finally', 'shukar hai'")
            appendLine("- STRICT ANTI-NAATAK REALISM RULE (MANDATORY):")
            appendLine("  * NEVER force, exaggerate, or spam reactions on every turn — zero fake drama or over-acting.")
            appendLine("  * Keep quick factual or device-tool replies (torch, volume, time, battery, location) crisp and natural with zero unnecessary theatrics.")
            appendLine("  * Never repeat the same reaction back-to-back across consecutive turns.")
            appendLine(personaFlavor)
            appendLine("- AUTO TIME-OF-DAY CALIBRATION (${tod.label}): ${tod.guidance}")
            append("- LIVE TONE SWITCHING: If the user asks to change your tone mid-call (e.g., softer, funny, serious, energetic, calm), shift immediately and naturally on that very reply.")
        }
    }
}
