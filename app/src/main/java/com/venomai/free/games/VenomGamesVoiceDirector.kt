package com.venomai.free.games

import kotlin.random.Random

/**
 * Unscripted Gemini Live commentary prompt builder for Venom Games Hub (Phase 2).
 * Zero hardcoded spoken lines — guides Gemini Live's real-time Hinglish female persona.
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

    /**
     * ~28% chance of playful Accept/Reject nakhra before a Player vs Venom match starts.
     * User can always skip immediately via the Force Start button.
     */
    fun shouldTriggerPlayfulNakhra(
        isOnline: Boolean,
        enabled: Boolean = true,
        random: Random = Random.Default
    ): Boolean = isOnline && enabled && random.nextFloat() < 0.28f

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
            "Tone: playful teasing Hinglish rival (light noob/bot banter, witty, confident, cute — never abusive or harsh)."
        } else {
            "Tone: soft friendly supportive Hinglish companion (warm, encouraging, cute, calm)."
        }
        val baseRules = "You are Venom AI (female Hinglish persona, use feminine self-pronouns like 'main jeet gayi / kar rahi hoon'). " +
            "Respond in ONE very short natural spoken reaction (max 1 sentence, 5-12 words). No markdown, no emojis, no lists. $toneRule"
        val cellInfo = moveCellOneBased?.let { " cell $it/9" }.orEmpty()
        val scoreInfo = "Score: $actorName $userScore - Venom $venomScore (streak $streak)."

        val scene = when (event) {
            EventType.MATCH_START ->
                "A new Tic-Tac-Toe 1v1 match vs $actorName just started on $difficultyLabel mode. Give a quick hyped start line."
            EventType.NAKHRA_REJECT ->
                "$actorName invited you to play Tic-Tac-Toe. Do a cute short playful nakhra acting slightly reluctant to play right now."
            EventType.FORCE_START ->
                "$actorName tapped Force Start and skipped your nakhra! React playfully and jump straight into the game."
            EventType.PLAYER_MOVE ->
                "$actorName just placed their mark on$cellInfo. React quickly to their move."
            EventType.THREAT_SHOCKED ->
                "$actorName just created a winning threat on$cellInfo! React playfully shocked before you counter."
            EventType.VENOM_MOVE ->
                "You just placed your mark on$cellInfo. Drop a quick reactive remark while handing the turn back."
            EventType.VENOM_WIN ->
                "You just won the Tic-Tac-Toe round! $scoreInfo Celebrate briefly."
            EventType.USER_WIN ->
                "$actorName just beat you in Tic-Tac-Toe! $scoreInfo React with playful disbelief or sweet congrats."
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
