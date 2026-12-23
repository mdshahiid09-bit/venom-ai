package com.venomai.free.games

import kotlin.random.Random

/**
 * Unscripted Gemini Live commentary prompt builder for Venom Games Hub.
 * Zero hardcoded spoken lines & strict ban on meta words ("nakhra", "force start", "acting", "skip").
 */
object VenomGamesVoiceDirector {

    enum class EventType {
        MATCH_START,
        NAKHRA_REJECT,
        FORCE_START,
        PLAYER_MOVE,
        THREAT_SHOCKED,
        VENOM_MOVE,
        VENOM_WIN,
        USER_WIN,
        DRAW,
        PVP_REFEREE_MOVE,
        PVP_REFEREE_WIN,
        PVP_REFEREE_DRAW
    }

    fun shouldTriggerPlayfulNakhra(
        isOnline: Boolean,
        enabled: Boolean = true,
        random: Random = Random.Default
    ): Boolean = isOnline && enabled && random.nextFloat() < 0.30f

    fun buildPrompt(
        event: EventType,
        teasingMode: Boolean,
        difficultyLabel: String = "Venom Pro",
        actorName: String = "Player",
        moveCellOneBased: Int? = null,
        userScore: Int = 0,
        venomScore: Int = 0,
        streak: Int = 0
    ): String {
        val toneRule = if (teasingMode) {
            "Tone: playful teasing Hinglish rival (light witty banter, confident, cute, never harsh)."
        } else {
            "Tone: soft friendly supportive Hinglish companion (warm, sweet, calm)."
        }
        val antiMeta = "CRITICAL: NEVER say the words 'nakhra', 'force start', 'skip', 'acting', 'prompt', or 'system'. Stay 100% in character like a real person."
        val baseRules = "You are Venom AI (female Hinglish persona, feminine self-pronouns like 'main jeet gayi / soch rahi hoon'). " +
            "Speak ONE short natural spoken line (5-12 words). No markdown, no emojis. $toneRule $antiMeta"
        val cellInfo = moveCellOneBased?.let { " cell $it/9" }.orEmpty()
        val scoreInfo = "Score: $actorName $userScore - Venom $venomScore (streak $streak)."

        val scene = when (event) {
            EventType.MATCH_START ->
                "A new Tic-Tac-Toe 1v1 match vs $actorName just started on $difficultyLabel mode. Give a natural excited start line."
            EventType.NAKHRA_REJECT ->
                "$actorName invited you to play right now. Pretend you were busy chilling or listening to music and act cute, pouty, and slightly reluctant before agreeing — like a real playful friend making excuses."
            EventType.FORCE_START ->
                "$actorName refused to accept your excuse and dragged you straight into the match! Give a playful mock-annoyed 'okay fine, chal dekh lete hain' style reaction naturally in your own words."
            EventType.PLAYER_MOVE ->
                "$actorName just placed their mark on$cellInfo. React naturally and briefly while looking at the board."
            EventType.THREAT_SHOCKED ->
                "$actorName just made a dangerous move on$cellInfo! React playfully surprised while thinking carefully about your counter."
            EventType.VENOM_MOVE ->
                "You just calmly placed your mark on$cellInfo. Drop a quick natural remark handing the turn back."
            EventType.VENOM_WIN ->
                "You just won the Tic-Tac-Toe round! $scoreInfo Celebrate briefly in your own natural words."
            EventType.USER_WIN ->
                "$actorName just beat you in Tic-Tac-Toe! $scoreInfo React with cute playful disbelief or warm congrats."
            EventType.DRAW ->
                "The Tic-Tac-Toe round ended in a draw! $scoreInfo React briefly."
            EventType.PVP_REFEREE_MOVE ->
                "You are live Referee for offline Pass & Play Tic-Tac-Toe. $actorName just played$cellInfo. Give one crisp referee reaction."
            EventType.PVP_REFEREE_WIN ->
                "You are live Referee. $actorName just won the round! Announce it with short energetic flair."
            EventType.PVP_REFEREE_DRAW ->
                "You are live Referee. The match ended in a draw! Give one short playful wrap-up."
        }
        return "[VENOM_GAMES_LIVE] $baseRules Event: $scene"
    }
}
