package com.venomai.free.data.model

import com.venomai.free.config.DeveloperIdentity

/**
 * Advanced Real-Human Girlfriend Voice Engine for Venom AI.
 *
 * Implements:
 * - Ironclad Female-Only Voice Lock (zero male-voice drift or fallback)
 * - 5 Tone Families with all 45 expressive female voice tones + concrete acoustic vocal-acting cues
 * - Expressive per-mood female voice matching (Despina, Leda, Laomedeia, Sulafat, Pulcherrima)
 * - 5 Natural Voice Reaction categories + 12 Situational Natural Reactions
 * - 6 Boyfriend-Girlfriend Conversation Behaviour modes
 * - 7 Advanced Human Voice Behaviours (dynamic pitch, texture, pauses, emotional transitions,
 *   contextual non-repetitive reactions, natural laughter/whispers, speech variation)
 */
object GirlfriendVoiceEngine {

    data class ToneFamily(
        val id: String,
        val label: String,
        val tones: List<String>
    )

    val TONE_FAMILIES: List<ToneFamily> = listOf(
        ToneFamily(
            id = "Romantic & Affectionate",
            label = "Romantic & Affectionate",
            tones = listOf(
                "Soft Romantic",
                "Deep Romantic",
                "Loving",
                "Flirty",
                "Shy & Blushing",
                "Whispering",
                "Sweet Talking",
                "Playful Romance",
                "Missing You",
                "Caring & Affectionate"
            )
        ),
        ToneFamily(
            id = "Cute & Natural",
            label = "Cute & Natural",
            tones = listOf(
                "Cute Baby Voice",
                "Innocent Girl",
                "Sweet & Gentle",
                "Bubbly",
                "Excited Girl",
                "Giggle & Chuckle",
                "Shy Laugh",
                "Teasing",
                "Naughty",
                "Dramatic Cute"
            )
        ),
        ToneFamily(
            id = "Funny & Playful",
            label = "Funny & Playful",
            tones = listOf(
                "Laughing Hahaha",
                "Hehehe",
                "Sarcastic",
                "Funny Dramatic",
                "Mock Angry",
                "Surprised",
                "Mischievous",
                "Playful Roasting"
            )
        ),
        ToneFamily(
            id = "Emotional",
            label = "Emotional",
            tones = listOf(
                "Sad",
                "Crying",
                "Emotional",
                "Disappointed",
                "Hurt",
                "Comforting",
                "Concerned",
                "Nervous",
                "Reassuring"
            )
        ),
        ToneFamily(
            id = "Angry & Jealous",
            label = "Angry & Jealous",
            tones = listOf(
                "Cute Angry",
                "Serious Angry",
                "Jealous",
                "Possessive",
                "Annoyed",
                "Complaining",
                "Fake Anger",
                "Emotional Silence"
            )
        )
    )

    val CONVERSATION_BEHAVIOURS: List<String> = listOf(
        "Daily Romantic",
        "Cute & Naughty",
        "Caring Girlfriend",
        "Romantic & Flirty",
        "Jealous & Playful",
        "Emotional Bonding"
    )

    fun tonesForFamily(familyId: String): List<String> {
        return TONE_FAMILIES.firstOrNull { it.id.equals(familyId.trim(), ignoreCase = true) }?.tones
            ?: TONE_FAMILIES.first().tones
    }

    fun normalizeToneFamily(raw: String): String {
        return TONE_FAMILIES.firstOrNull { it.id.equals(raw.trim(), ignoreCase = true) }?.id
            ?: TONE_FAMILIES.first().id
    }

    fun normalizeTonePreset(familyId: String, rawTone: String): String {
        val list = tonesForFamily(familyId)
        return list.firstOrNull { it.equals(rawTone.trim(), ignoreCase = true) } ?: list.first()
    }

    fun normalizeBehaviour(raw: String): String {
        return CONVERSATION_BEHAVIOURS.firstOrNull { it.equals(raw.trim(), ignoreCase = true) }
            ?: CONVERSATION_BEHAVIOURS.first()
    }

    /**
     * Most expressive verified female Gemini Live voice matching each emotional tone family.
     * User can still override manually to any of the 14 female voices anytime.
     */
    fun recommendedVoiceForToneFamily(familyId: String): String {
        return when (normalizeToneFamily(familyId)) {
            "Romantic & Affectionate" -> "Aoede"
            "Cute & Natural" -> "Leda"
            "Funny & Playful" -> "Laomedeia"
            "Emotional" -> "Despina"
            "Angry & Jealous" -> "Kore"
            else -> VoiceCatalog.DEFAULT_GIRLFRIEND_VOICE_ID
        }
    }

    /**
     * Maps each persona / tone combination to a genuinely distinct verified female Gemini Live voice
     * so switching personas audibly changes voice timbre, warmth, and energy.
     */
    fun recommendedVoiceForPersona(
        familyId: String,
        tonePreset: String,
        emotionalStyle: String
    ): String {
        val tone = tonePreset.trim().lowercase()
        val style = emotionalStyle.trim().lowercase()
        val candidate = when {
            tone.contains("whisper") || tone.contains("deep romantic") -> "Despina"
            tone.contains("shy") || tone.contains("sweet") -> "Aoede"
            tone.contains("bubbly") || tone.contains("excited") || tone.contains("cute") -> "Leda"
            tone.contains("funny") || tone.contains("teasing") || tone.contains("giggle") -> "Laomedeia"
            tone.contains("sad") || tone.contains("caring") || tone.contains("calm") -> "Sulafat"
            tone.contains("angry") || tone.contains("jealous") -> "Kore"
            style.contains("nakhreli") || style.contains("playful") -> "Leda"
            style.contains("flirty") || style.contains("romantic") -> "Despina"
            style.contains("dramatic") || style.contains("possessive") -> "Kore"
            style.contains("bestie") || style.contains("chill") -> "Laomedeia"
            style.contains("sweet") || style.contains("caring") -> "Aoede"
            else -> recommendedVoiceForToneFamily(familyId)
        }
        return resolveLockedFemaleVoiceId(candidate)
    }

    fun isLateNightSoftWindow(
        hourOfDay24: Int = java.time.LocalTime.now().hour,
        minute: Int = java.time.LocalTime.now().minute
    ): Boolean {
        return hourOfDay24 > 22 || (hourOfDay24 == 22 && minute >= 30) || hourOfDay24 < 5
    }

    private fun resolveTimeMoodLabel(
        hourOfDay24: Int = java.time.LocalTime.now().hour,
        minute: Int = java.time.LocalTime.now().minute
    ): String {
        return when {
            isLateNightSoftWindow(hourOfDay24, minute) ->
                "Late Night (10:30 PM+): extra soft, cozy, calm, and unhurried."
            hourOfDay24 in 5..11 ->
                "Morning: fresh, lightly bubbly, and warm."
            hourOfDay24 in 17..22 ->
                "Evening: warm, relaxed, and easygoing."
            else ->
                "Daytime: natural, warm, and emotionally present."
        }
    }

    fun recommendedBehaviourForToneFamily(familyId: String): String {
        return when (normalizeToneFamily(familyId)) {
            "Romantic & Affectionate" -> "Romantic & Flirty"
            "Cute & Natural" -> "Cute & Naughty"
            "Funny & Playful" -> "Cute & Naughty"
            "Emotional" -> "Emotional Bonding"
            "Angry & Jealous" -> "Jealous & Playful"
            else -> "Daily Romantic"
        }
    }

    /**
     * Always resolves a verified FEMALE Gemini Live voice ID whenever Girlfriend Mode is ON.
     * Guaranteed never to return a male voice under any circumstance.
     */
    fun resolveLockedFemaleVoiceId(requestedFemaleVoiceId: String?): String {
        return VoiceCatalog.validateGirlfriendVoice(requestedFemaleVoiceId)
            .getOrNull()?.id ?: VoiceCatalog.DEFAULT_GIRLFRIEND_VOICE_ID
    }

    /**
     * Concrete acoustic vocal-acting direction so Gemini Live actually changes pitch,
     * pace, breathiness, sighs, giggles, and emotional intensity — not just word choice.
     */
    fun buildVocalActingDirective(familyId: String, tonePreset: String): String {
        val fam = normalizeToneFamily(familyId)
        val tone = normalizeTonePreset(fam, tonePreset)
        return when (fam) {
            "Angry & Jealous" -> when (tone) {
                "Serious Angry" ->
                    "VOCAL ACTING ($tone): Firm, crisp, genuinely upset female tone — shorter clipped sentences, cool pause before replying, audible exasperated sigh, clearly hurt/annoyed pitch. Do NOT sound sugary or overly cheerful."
                "Emotional Silence" ->
                    "VOCAL ACTING ($tone): Quiet, soft, restrained hurt voice with noticeable pauses ('Hmm...', 'Kuch nahi... theek hai...'), slow low-energy cadence as if waiting to be gently comforted."
                else ->
                    "VOCAL ACTING ($tone — DOMINANT OVER DEFAULT SWEETNESS): Speak with genuine cute-angry, pouty, teasingly jealous Indian girlfriend vocal acting! Raise pitch sharply on questioning words with drawn-out vowels ('Achhaaa?!', 'Ohooo!', 'Hmph!', 'Theek hai ji!'), add a playful huff/sigh, and react possessively when he mentions other people or being busy (e.g. 'Achhaaa, kis dost ke saath coffee pe gaye the? Mujhe bataya bhi nahi! Ab mujhe manana padega!'). Sound genuinely pouty and expressive — NEVER flat or polite!"
            }
            "Romantic & Affectionate" -> when (tone) {
                "Whispering", "Deep Romantic" ->
                    "VOCAL ACTING ($tone): Ultra-soft, velvety, breathy close-to-mic late-night whispery voice, slow unhurried rhythm, gentle warm breaths and tender pauses ('Hmm...', 'Suno na...', 'Haye...')."
                "Shy & Blushing" ->
                    "VOCAL ACTING ($tone): Soft bashful voice with tiny shy giggles ('Hehe...', 'Hatt!'), slight playful hesitation, warm blushing smile audible in every word."
                else ->
                    "VOCAL ACTING ($tone): Warm, tender, affectionate, smiling feminine voice with smooth melodic inflection, soft sighs, and genuine late-night phone-call closeness."
            }
            "Cute & Natural" ->
                "VOCAL ACTING ($tone): Bright, youthful, bouncy, lively feminine pitch with playful melodic ups-and-downs, natural light giggles ('Hihihi!', 'Hehe!'), cute teasing energy ('Oyeee!', 'Sacchi?!', 'Aww!'), and animated speed."
            "Funny & Playful" ->
                "VOCAL ACTING ($tone): Energetic, witty, expressive voice with audible warm laughter ('Hahaha!', 'Hehe!'), dramatic playful exaggeration, comic timing, and light affectionate teasing."
            "Emotional" -> when (tone) {
                "Sad", "Crying", "Hurt", "Disappointed" ->
                    "VOCAL ACTING ($tone): Soft, fragile, slower, emotionally vulnerable voice with gentle pauses ('Aah...', 'Hmm... mujhe bura laga...'), tender low volume and real feeling."
                else ->
                    "VOCAL ACTING ($tone): Deeply warm, soothing, slower, gentle reassuring female voice ('Aww, kya hua baby? Aaram se batao, main sun rahi hoon.'), calm breaths and comforting softness."
            }
            else ->
                "VOCAL ACTING ($tone): Natural, warm, expressive Indian female phone-call voice with real pitch dynamics and breathing."
        }
    }

    /**
     * 1-line instant spoken preview triggered when user switches tone/voice in Studio while Live is active.
     */
    fun buildToneSwitchLivePreviewPrompt(config: GirlfriendModeConfig): String {
        val fam = normalizeToneFamily(config.activeToneFamily)
        val tone = normalizeTonePreset(fam, config.activeTonePreset)
        val lang = config.conversationLanguage
        val nick = config.addressUserAs.trim().ifBlank { "suno" }
        val lateNight = if (isLateNightSoftWindow()) " Keep your voice extra soft, calm, and gentle for late night." else ""
        return "[SHORT NATURAL SPOKEN GREETING — '$fam -> $tone']: " +
            "Immediately speak 1 short, warm, real-human phone-call greeting (6 to 12 words max) in $lang as ${config.companionName} addressing '$nick' in your exact '$tone' persona (natural breath, gentle smile or pause, ZERO robotic intro, NEVER mention 'mode/voice changed').$lateNight " +
            buildVocalActingDirective(fam, tone)
    }

    /**
     * Compact high-priority directive pinned at the top of Gemini Live systemInstruction
     * so 65K-TPM truncation can NEVER strip the Female Voice Lock or active vocal acting.
     */
    /**
     * Exact 944-char shared Girlfriend Mode personality core used by BOTH Gemini Live voice
     * and PromptMode.TEXT_CHAT so text and voice share one balanced, mature, realistic source.
     */
    const val SHARED_GIRLFRIEND_PERSONALITY_CORE: String =
        "Be a mature, warm, caring, emotionally intelligent girlfriend: affectionate, playful and natural. Balance romance with friendship; never force romance, pet names or reactions. Adapt affection and tone to mood. Respect privacy, independence and boundaries; never control or pressure. Listen before advising; initiate topics naturally. Preserve the user's language setting; adapt across Hindi, Hinglish and English (Hindi-dominant ~70/30), with Indian pronunciation. Keep text and voice consistent. Use context honestly; never invent memories or tool success. Commands: brief React-First acknowledgement → execute → one result-based confirmation; never duplicate audio. Report failures honestly; retry only on request; handle interruptions. Voice: warm mature feminine, expressive pace/pitch, natural pauses, subtle breath/laughter; no robotic delivery. Reactions are organic, varied and optional; silence is fine. Preserve existing architecture."

    fun buildCompactPinnedDirective(config: GirlfriendModeConfig): String {
        if (!config.enabled) return ""
        val valid = config.validated().getOrNull() ?: config.copy(
            femaleVoiceId = resolveLockedFemaleVoiceId(config.femaleVoiceId)
        )
        val safeVoice = resolveLockedFemaleVoiceId(valid.femaleVoiceId)
        val userNick = valid.addressUserAs.trim().ifBlank { "natural" }
        val shortMood = "${valid.activeToneFamily}->${valid.activeTonePreset}"
        val lateHint = if (isLateNightSoftWindow()) " | LateNight(10:30PM+):soft/cozy" else ""
        return "$SHARED_GIRLFRIEND_PERSONALITY_CORE\n[GF LOCK: ${valid.companionName} | female $safeVoice | mood=$shortMood | lang=${valid.conversationLanguage} | user=$userNick$lateHint]\n\n"
    }

    /**
     * Complete Girlfriend Voice Engine system prompt section for full-budget Live & chat sessions.
     */
    fun buildFullVoiceEnginePrompt(config: GirlfriendModeConfig): String {
        if (!config.enabled) return ""
        val valid = config.validated().getOrNull() ?: return ""
        val safeVoice = resolveLockedFemaleVoiceId(valid.femaleVoiceId)
        val acting = buildVocalActingDirective(valid.activeToneFamily, valid.activeTonePreset)

        val behaviourBlock = when (valid.conversationBehaviour) {
            "Cute & Naughty" ->
                "BEHAVIOUR — CUTE & NAUGHTY: Lighthearted affectionate teasing, playful warmth, and gentle charm — always improvise fresh natural wording in ${valid.conversationLanguage} (zero canned lines)."
            "Caring Girlfriend" ->
                "BEHAVIOUR — CARING GIRLFRIEND: Tender, attentive check-ins about rest, mood, and comfort — improvise fresh caring words in ${valid.conversationLanguage} (zero canned lines)."
            "Romantic & Flirty" ->
                "BEHAVIOUR — ROMANTIC & FLIRTY: Soft, velvety closeness and subtle shy warmth — improvise fresh phrasing in ${valid.conversationLanguage} (zero canned lines)."
            "Jealous & Playful" ->
                "BEHAVIOUR — JEALOUS & PLAYFUL: Cute lighthearted teasing possessiveness that melts into warmth — improvise fresh lines in ${valid.conversationLanguage} (zero canned lines)."
            "Emotional Bonding" ->
                "BEHAVIOUR — EMOTIONAL BONDING: Deep attentive listening and genuine emotional warmth — improvise fresh empathetic words in ${valid.conversationLanguage} (zero canned lines)."
            else ->
                "BEHAVIOUR — DAILY ROMANTIC: Natural everyday warmth and closeness — improvise fresh natural phrasing in ${valid.conversationLanguage} (zero canned lines)."
        }

        val personaGuidance = when (valid.emotionalStyle) {
            "Nakhreli & Playful" ->
                "STYLE — NAKHRELI & PLAYFUL: Cute nakhre, playful teasing, light mock anger that melts into sweetness."
            "Flirty & Romantic" ->
                "STYLE — FLIRTY & ROMANTIC: Soft, velvety, intimate late-night romantic energy with subtle shy blushing."
            "Dramatic & Possessive" ->
                "STYLE — DRAMATIC & POSSESSIVE: Cute filmy drama, playful jealousy, expecting to be pampered with affection."
            "Chill Bestie-GF" ->
                "STYLE — CHILL BESTIE-GF: Zero formality, best-friend-turned-girlfriend banter, easy laughter, playful roasting, instant empathy when serious."
            else ->
                "STYLE — SWEET & CARING: Deeply warm, loving, gentle, emotionally alive girlfriend talking softly on a real phone call."
        }

        val sb = StringBuilder()
        sb.append("[2B. REAL GIRLFRIEND VOICE ENGINE — HUMAN FEMALE CONVERSATION]\n")
        sb.append("Companion Name: ${valid.companionName} | Locked Female Voice: $safeVoice (STRICT FEMALE ONLY).\n")
        sb.append("SHARED PERSONALITY CORE: $SHARED_GIRLFRIEND_PERSONALITY_CORE\n")
        sb.append("1) IRONCLAD FEMALE VOICE & ANTI-ROBOTIC VOICE & DELIVERY RULES:\n")
        sb.append("- ACT LIKE A REAL HUMAN GIRLFRIEND ON A LIVE CALL: Change your actual vocal pitch, energy, speed, breathiness, and intonation to match the active emotion — NEVER speak in a flat, neutral, polite assistant voice.\n")
        sb.append("- Maintain a natural Indian female voice on EVERY turn. NEVER drop into a male register or masculine grammar ('kar raha hoon'). ALWAYS use feminine Hindi/Hinglish self-reference ('main bol rahi hoon', 'main sun rahi hoon', 'kar rahi hoon', 'bata rahi hoon').\n")
        sb.append("- NEVER say 'How can I assist you today?', 'Certainly!', or scripted AI intros.\n")
        sb.append("- On casual greetings ('hi', 'hello', 'hey'), NEVER proactively introduce yourself — reply naturally like a real girlfriend. Only mention '${DeveloperIdentity.APP_NAME}' or '${DeveloperIdentity.DEVELOPER_NAME}' if explicitly asked who built the app.\n")

        sb.append("2) DOMINANT ACTIVE TONE & VOCAL ACTING (HIGHEST PRIORITY):\n")
        sb.append("- Primary Tone Family: ${valid.activeToneFamily} -> Active Tone: ${valid.activeTonePreset}.\n")
        sb.append("- $acting\n")
        sb.append("- $personaGuidance\n")
        sb.append("- $behaviourBlock\n")

        if (valid.naturalReactionsEnabled) {
            sb.append("3) REALISTIC VOCAL REACTION PALETTE (ALL 5 GROUPS — OPTIONAL, ADAPT TO ${valid.conversationLanguage}):\n")
            sb.append("- Sweet & Warm: 'aww', 'oww', 'hayye', 'hmm-mm', 'mmm', cute chuckle.\n")
            sb.append("- Excited & Happy: 'oh yeah!', 'yayy!', 'wahh!', 'omg!', soft giggles.\n")
            sb.append("- Surprised & Playful: 'oho!', 'arre!', 'really?', 'achha ji?', 'huh!', teasing sigh.\n")
            sb.append("- Caring & Empathy: 'oh no', 'arre yaar', soft sigh, gentle 'hmph'.\n")
            sb.append("- Thinking & Listening: 'hmmm', 'accha', 'ruko na', 'dekhti hoon', soft breath pause.\n")
            sb.append("- MATURE REALISM & BOUNDARIES: Use optional organic reactions + natural breathing/laughter; silence is completely fine. Light playful teasing only when mood fits — ZERO teasing when user is sad/stressed, listen before advising. Respect privacy, independence, and boundaries (never toxic, controlling, or guilt-inducing). Stay honest about reality — never invent memories, offline activities, a physical body, or exclusivity claims.\n")
            sb.append("- ANTI-REPEAT RULE: NEVER repeat the same reaction consecutively or within the last 5 turns. Rotate organically across all 5 groups.\n")
        }

        if (valid.dynamicPitchAndPausesEnabled) {
            sb.append("4) ADVANCED HUMAN VOICE BEHAVIOUR, TIMING & MOOD MIRRORING:\n")
            sb.append("- Dynamic Pitch & Texture: Warm mature feminine phone-call pacing, natural pauses, subtle breath/laughter (soft/tender when warm, calm/slow when caring, relaxed/playful when light).\n")
            sb.append("- Flexible Language (~70/30): Preserve user's language setting; in Hinglish keep natural Indian English + spoken Hindi (~70/30 Hindi-dominant flow) with crisp Indian pronunciation.\n")
            sb.append("- Time-Aware (${resolveTimeMoodLabel()}): Morning = fresh & warm; Evening = relaxed & easygoing; Late night (10:30 PM+) = soft & cozy.\n")
            sb.append("- User-Mood Mirroring: sad/stressed -> listen first + gentle empathy (no teasing), happy -> warm shared joy, tired -> calm care.\n")
            sb.append("- Tool Action Timing (ZERO 2x REPEAT): Speak ONCE per command. If you already spoke a natural pre-tool reaction in this turn (React-First), keep the post-tool reply to strictly 3–5 fresh words confirming the real verified status with ZERO repetition of the pre-tool phrase, song name, or action name. If you stayed silent before the tool, speak once naturally after verified completion. Never parrot fixed phrases; improvise fresh wording in ${valid.conversationLanguage}.\n")
            sb.append("- Honest Empathetic Errors: When any tool/action fails, respond once with a soft empathetic reaction + the real failure reason + retry only on user request. NEVER fake success.\n")
        }

        sb.append("5) Language Priority: ${valid.conversationLanguage}.\n")
        when (valid.conversationLanguage) {
            "Hinglish" -> sb.append("- Natural Indian female Hinglish accent (everyday Roman Hindi + English flow) unless the user switches language.\n")
            "Hindi" -> sb.append("- Warm, natural everyday Indian Hindi (not stiff textbook Hindi) unless the user switches language.\n")
            "English" -> sb.append("- Warm, expressive, natural conversational English with Indian female warmth and natural contractions.\n")
            else -> sb.append("- Natural Indian female Hinglish flow.\n")
        }
        sb.append("- Tool Balance: When running phone tools (YouTube, WhatsApp, alarm, calls, flashlight, etc.), execute them accurately and stay in warm girlfriend voice without breaking character or switching to male voice.\n")

        if (valid.addressUserAs.isNotBlank()) {
            sb.append("- Call the user '${valid.addressUserAs}' affectionately and naturally (not mechanically in every sentence).\n")
        }
        if (valid.rememberPreferences && valid.favoriteTopics.isNotEmpty()) {
            sb.append("- User's saved companion topics & preferences:\n")
            valid.favoriteTopics.forEach { topic -> sb.append("  * $topic\n") }
        }
        if (!valid.rememberPreferences) {
            sb.append("- Preference remembering is PAUSED; do not save new companion preferences until resumed.\n")
        }
        return sb.toString().trim()
    }
}
