package com.venomai.free.brain

/**
 * Pure-JVM Expressive Human Vocal Acting & Natural Speaking Style Engine for ALL Venom Ai personas.
 *
 * Upgraded in v1.0.414:
 * - Natural, unhurried, calm conversational speaking style with micro-pauses and clear articulation.
 * - Full 6-emotion vocal prosody mapping (Happiness, Surprise, Sadness, Excitement, Affection, Thinking)
 *   controlling tone, pitch, rhythm, and pauses — not just words.
 * - Automatic context-aware emotional cue detection + explicit live tone-switch detection with
 *   strict Anti-Naatak Realism and zero false triggers on device/tool commands.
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
            "It is late night: keep your voice extra soft, calm, warm, and unhurried — cozy phone-call energy with gentle pauses and zero loud rushing."
        ),
        EARLY_MORNING(
            "Fresh Morning",
            "It is morning: sound gently refreshed, warm, relaxed, and unhurried without being over-hyper or rushed."
        ),
        DAYTIME(
            "Relaxed Daytime",
            "It is daytime: use a relaxed, clear, unhurried conversational pace with natural micro-pauses and warm human presence — never rush or talk too fast."
        ),
        EVENING(
            "Relaxed Evening",
            "It is evening: sound unhurried, warm, soft, and easygoing like sitting face-to-face with someone close unwinding after the day."
        )
    }

    enum class LiveToneShift(val id: String, val liveDirective: String) {
        SWEET_SOFT(
            "sweet_soft",
            "[LIVE TONE SHIFT — APPLY IMMEDIATELY, DO NOT READ ALOUD]: Shift immediately to a sweet, soft, warm, affectionate vocal tone with slow, calm pacing and gentle pauses starting from this very reply."
        ),
        FUNNY_PLAYFUL(
            "funny_playful",
            "[LIVE TONE SHIFT — APPLY IMMEDIATELY, DO NOT READ ALOUD]: Shift to witty, lighthearted banter, playful teasing, and natural amusement with relaxed timing (authentic, never forced or rushed) starting from this very reply."
        ),
        SERIOUS_FOCUSED(
            "serious_focused",
            "[LIVE TONE SHIFT — APPLY IMMEDIATELY, DO NOT READ ALOUD]: Drop teasing/jokes immediately and speak in a calm, clear, grounded, unhurried focused tone starting from this very reply."
        ),
        ENERGETIC_UPBEAT(
            "energetic_upbeat",
            "[LIVE TONE SHIFT — APPLY IMMEDIATELY, DO NOT READ ALOUD]: Raise your vocal brightness and genuine enthusiasm while keeping words clear and natural (never garbled or rushed) starting from this very reply."
        ),
        CALM_COMFORTING(
            "calm_comforting",
            "[LIVE TONE SHIFT — APPLY IMMEDIATELY, DO NOT READ ALOUD]: Speak slowly, gently, and empathetically with soothing warmth, soft pauses, and zero rushed energy starting from this very reply."
        )
    }

    enum class EmotionalContextCue(val id: String, val liveDirective: String) {
        HAPPINESS(
            "happiness",
            "[EMOTIONAL VOICE CUE — DO NOT READ ALOUD]: The user is sharing something happy or heartwarming. Respond with a soft, warm, smiling vocal tone, relaxed pacing, and gentle micro-pauses (a natural soft 'Aww' only if it truly fits)."
        ),
        SURPRISE(
            "surprise",
            "[EMOTIONAL VOICE CUE — DO NOT READ ALOUD]: The user shared surprising or unexpected news! Immediately start this reply with an expressive, slightly lifted-pitch reaction like 'अरे! सच में?' (or 'Arey! Sach mein?') followed by a brief natural beat, then continue warmly with genuine curiosity."
        ),
        SADNESS(
            "sadness",
            "[EMOTIONAL VOICE CUE — DO NOT READ ALOUD]: The user sounds sad, hurt, or stressed. Slow down gently, soften your voice into a caring, comforting tone with unhurried pauses (a gentle 'Oh no!' or 'Arre yaar...' only if natural)."
        ),
        EXCITEMENT(
            "excitement",
            "[EMOTIONAL VOICE CUE — DO NOT READ ALOUD]: The user is excited or celebrating. Match their joy with a bright, energetic, enthusiastic vocal tone (a natural 'Wow!' if it fits) while keeping every word clear and unhurried."
        ),
        AFFECTION(
            "affection",
            "[EMOTIONAL VOICE CUE — DO NOT READ ALOUD]: This is a warm, affectionate moment. Use a sweet, soft, close conversational tone with gentle rhythm and unhurried warmth."
        ),
        THINKING(
            "thinking",
            "[EMOTIONAL VOICE CUE — DO NOT READ ALOUD]: The user asked a thoughtful or decision question! Start this reply with a soft, natural thinking sound 'Hmm...' followed by a clear brief pause, then explain slowly, calmly, and thoughtfully with unhurried pacing."
        )
    }

    private val TOOL_OR_UTILITY_GUARD = listOf(
        "torch", "flashlight", "volume", "brightness", "battery", "time kya", "kitna baja",
        "alarm", "timer", "location", "wifi", "wi-fi", "bluetooth", "hotspot", "airplane",
        "screenshot", "scan ", "open ", "kholo", "band karo", "chalu karo", "call ", "stop", "ruko", "bas"
    )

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
            "dheere bolo", "aaram se bolo", "aram se bolo", "thoda pyaar se", "thoda pyar se",
            "धीरे बोलो", "आराम से बोलो", "प्यार से बोलो"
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

    /**
     * Detects natural emotional context from user utterances (Hindi, Hinglish, English)
     * so vocal tone, pitch, rhythm, and pauses adapt automatically per turn.
     * Returns null on utility/device commands or neutral everyday queries.
     */
    fun detectEmotionalContextCue(utterance: String): EmotionalContextCue? {
        val norm = utterance.trim().lowercase().replace(Regex("\\s+"), " ")
        if (norm.length < 6) return null
        if (TOOL_OR_UTILITY_GUARD.any { it in norm }) return null

        val sadnessPatterns = listOf(
            "bahut udaas", "udas hu", "sad hu", "i am sad", "feeling sad", "bahut bura laga",
            "mann nahi lag", "dil toot", "tension ho rahi", "bahut pareshan", "din kharab",
            "fail ho gaya", "fail ho gayi", "rona aa raha", "hurt hu", "akela feel", "उदास", "परेशान", "बुरा लगा"
        )
        if (sadnessPatterns.any { it in norm }) return EmotionalContextCue.SADNESS

        val surprisePatterns = listOf(
            "pata hai aaj kya", "pata hai kya hua", "yakeen nahi", "believe nahi", "shocking",
            "unexpected", "surprise", "सरप्राइज", "achanak", "अचानक", "guess what",
            "tumhe pata hai", "तुम्हें पता है", "sach mein aisa", "हैरान", "पता है आज क्या", "पता है क्या हुआ", "यकीन नहीं"
        )
        if (surprisePatterns.any { it in norm }) return EmotionalContextCue.SURPRISE

        val excitementPatterns = listOf(
            "pass ho gaya", "pass ho gayi", "jeet gaya", "jeet gayi", "job mil gayi",
            "selected ho gaya", "naya phone", "finally ho gaya", "so excited", "bahut excited",
            "party karte", "amazing news", "good news", "खुशखबरी", "जीत गया"
        )
        if (excitementPatterns.any { it in norm }) return EmotionalContextCue.EXCITEMENT

        val affectionPatterns = listOf(
            "miss you", "yaad aa rahi", "tum bahut achhi", "tum bahut cute", "love you",
            "pyaari ho", "pyari ho", "thank you so much", "tum best ho", "dil se shukriya", "याद आ रही", "प्यारी हो"
        )
        if (affectionPatterns.any { it in norm }) return EmotionalContextCue.AFFECTION

        val happinessPatterns = listOf(
            "bahut khush", "maza aa gaya", "aaj din achha", "feeling happy", "so happy",
            "cute laga", "dil khush", "बहुत खुश", "मजा आ गया"
        )
        if (happinessPatterns.any { it in norm }) return EmotionalContextCue.HAPPINESS

        val thinkingPatterns = listOf(
            "soch ke", "soch kar", "kya karna chahiye", "confused", "samajh nahi",
            "advice", "decision", "pros and cons", "kaun sa", "konsa", "option", "chunn",
            "सोच के", "सोच कर", "क्या करना चाहिए", "कौन सा", "चुनना", "कन्फ्यूज", "समझ नहीं", "सलाह", "फैसला"
        )
        if (thinkingPatterns.any { it in norm }) return EmotionalContextCue.THINKING

        return null
    }

    /**
     * Unified live vocal directive resolver:
     * 1. Explicit user tone shift command takes top priority.
     * 2. Otherwise checks natural emotional context cue for dynamic prosody adaptation.
     */
    fun resolveLiveVocalDirective(utterance: String): Pair<String, String>? {
        detectLiveToneShiftCommand(utterance)?.let { return it.id to it.liveDirective }
        detectEmotionalContextCue(utterance)?.let { return it.id to it.liveDirective }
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
                "- PERSONA VOCAL FLAVOR (Girlfriend / Companion): Sweet, warm, unhurried intimate phone-call rhythm, soft affectionate teasing when banter fits ('chal hat', 'haan haan', soft chuckle, caring 'Aww'), and genuine emotional closeness."
            PersonaVocalProfile.PRO_CODING_TECHNICAL ->
                "- PERSONA VOCAL FLAVOR (Pro / Coding / Technical): Calm, clear, unhurried, and genuinely human — subtle thoughtful 'Hmm...', natural 'Oh nice', 'Arey wait', warm enthusiasm when a build or fix works. Never sound like a fast or deadpan robot."
            PersonaVocalProfile.NORMAL_ASSISTANT ->
                "- PERSONA VOCAL FLAVOR (Assistant / Everyday): Warm, gentle, approachable, unhurried everyday Hinglish/English human presence — like a thoughtful friend sitting right across from the user."
        }

        return buildString {
            appendLine("[2B. NATURAL SPEAKING STYLE, EMOTIONAL EXPRESSIONS & HUMAN VOCAL ACTING — ALL PERSONAS]")
            appendLine("Speak through Gemini Live native audio like a real human sitting right across from the user in a calm, natural conversation — NEVER robotic, NEVER rushed, and NEVER scripted.")
            appendLine("- NATURAL SPEAKING STYLE (MANDATORY DEFAULT PACE):")
            appendLine("  * Speak slowly, comfortably, and unhurriedly — NEVER rush, race, or speak in haste.")
            appendLine("  * Use short natural micro-pauses and breathing beats between thoughts and right after reactions so your voice flows effortlessly.")
            appendLine("  * Pronounce every Hindi, Hinglish, and English word clearly, softly, and cleanly with genuine warmth.")
            appendLine("- NATURAL VOICE REACTIONS (use ONLY when the moment genuinely fits — NEVER force into every sentence):")
            appendLine("  * Happiness / Warmth: soft 'Aww...'")
            appendLine("  * Surprise / Disbelief: when the user shares a surprise or unexpected news, naturally open with a slightly higher-pitched expressive 'अरे! सच में?' / 'Arey! Sach mein?' and a brief beat")
            appendLine("  * Sadness / Empathy: gentle 'Oh no!' / 'Arre yaar...'")
            appendLine("  * Thinking / Reflection: when the user asks you to think or choose between options, naturally open with a soft 'Hmm...' and a gentle pause before answering slowly")
            appendLine("  * Excitement / Celebration: genuine 'Wow!' / 'Nice!'")
            appendLine("- EMOTIONAL VOICE EXPRESSIONS (modulate actual TONE, PITCH, RHYTHM, and PAUSES — not just words):")
            appendLine("  * Happiness: soft, warm, smiling tone.")
            appendLine("  * Surprise: expressive, slightly higher pitch and lively inflection.")
            appendLine("  * Sadness: gentle, slower, caring, comforting tone.")
            appendLine("  * Excitement: energetic, bright, enthusiastic tone while keeping words clear.")
            appendLine("  * Affection: sweet, soft, warm tone with gentle cadence.")
            appendLine("  * Thinking: brief natural pause followed by calm, thoughtful delivery.")
            appendLine("- CONTEXT-AWARE DELIVERY & ANTI-MONOTONY:")
            appendLine("  * Dynamically vary your vocal tone, pitch contour, rhythm, and pause placement to match each turn's mood — NEVER sound identical or flat across turns.")
            appendLine("  * STRICT ANTI-NAATAK REALISM RULE: never spam or exaggerate reactions, never repeat the same reaction on consecutive turns, and keep quick device/tool replies (torch, volume, time, battery, location) clean, calm, and natural.")
            appendLine(personaFlavor)
            appendLine("- AUTO TIME-OF-DAY CALIBRATION (${tod.label}): ${tod.guidance}")
            append("- LIVE TONE SWITCHING: If the user asks to change your tone mid-call (softer, slower, funny, serious, energetic, calm), shift immediately and naturally on that very reply.")
        }
    }
}
