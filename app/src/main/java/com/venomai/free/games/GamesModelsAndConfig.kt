package com.venomai.free.games

import org.json.JSONArray
import org.json.JSONObject

enum class GameMark(val label: String) {
    NONE(""),
    X("X"),
    O("O");

    fun opposite(): GameMark = when (this) {
        X -> O
        O -> X
        NONE -> NONE
    }
}

enum class GameMode(val id: String, val title: String, val subtitle: String) {
    PLAYER_VS_VENOM("pvv", "Player vs Venom", "Online • Live Voice Rival"),
    PLAYER_VS_PLAYER("pvp", "Player vs Player", "Offline • 1v1 Pass & Play");

    companion object {
        fun fromId(raw: String?): GameMode =
            entries.firstOrNull { it.id == raw } ?: PLAYER_VS_VENOM
    }
}

enum class TicTacToeDifficulty(val id: String, val label: String) {
    EASY("easy", "Easy"),
    MEDIUM("medium", "Medium"),
    VENOM_PRO("venom_pro", "Venom Pro");

    companion object {
        fun fromId(raw: String?): TicTacToeDifficulty =
            entries.firstOrNull { it.id == raw } ?: VENOM_PRO
    }
}

enum class FirstTurnOption(val id: String, val label: String) {
    YOU("you", "You"),
    VENOM("venom", "Venom"),
    RANDOM("random", "Random");

    companion object {
        fun fromId(raw: String?): FirstTurnOption =
            entries.firstOrNull { it.id == raw } ?: YOU
    }
}

enum class MatchFormat(val id: String, val label: String, val winsNeeded: Int, val maxRounds: Int) {
    SINGLE("single", "Single", 1, 1),
    BO3("bo3", "Bo3", 2, 3),
    BO5("bo5", "Bo5", 3, 5);

    companion object {
        fun fromId(raw: String?): MatchFormat =
            entries.firstOrNull { it.id == raw } ?: SINGLE
    }
}

enum class VenomTeasingMode(val id: String, val label: String) {
    PLAYFUL_TEASING("playful", "Playful Teasing"),
    SOFT_FRIENDLY("soft", "Soft Friendly");

    companion object {
        fun fromId(raw: String?): VenomTeasingMode =
            entries.firstOrNull { it.id == raw } ?: PLAYFUL_TEASING
    }
}

enum class VenomMoodPose {
    IDLE,
    THINKING,
    HAPPY_WIN,
    USER_WON,
    DRAW,
    NAKHRA,
    SHOCKED,
    LISTENING
}

enum class GamesHubRoute {
    ENTRY_TRANSITION,
    LOBBY,
    SETUP,
    PLAYING,
    SETTINGS
}

enum class MatchOutcome {
    ONGOING,
    PLAYER_1_WIN,
    PLAYER_2_OR_VENOM_WIN,
    DRAW
}

data class VenomGamesSettings(
    val mode: GameMode = GameMode.PLAYER_VS_VENOM,
    val difficulty: TicTacToeDifficulty = TicTacToeDifficulty.VENOM_PRO,
    val playerSymbol: GameMark = GameMark.X,
    val firstTurn: FirstTurnOption = FirstTurnOption.YOU,
    val format: MatchFormat = MatchFormat.SINGLE,
    val player1Name: String = "Player 1",
    val player2Name: String = "Player 2",
    val teasingMode: VenomTeasingMode = VenomTeasingMode.PLAYFUL_TEASING,
    val sfxEnabled: Boolean = true,
    val sfxVolume: Float = 0.8f,
    val hapticsEnabled: Boolean = true,
    val liveVoiceEnabled: Boolean = true,
    val pvpRefereeEnabled: Boolean = false
) {
    fun safePlayer1Name(): String = player1Name.trim().ifBlank { "Player 1" }.take(18)
    fun safePlayer2Name(): String = player2Name.trim().ifBlank { "Player 2" }.take(18)
}

data class MatchHistoryEntry(
    val timestampMs: Long,
    val modeId: String,
    val difficultyId: String,
    val outcomeLabel: String,
    val scoreSummary: String
)

data class VenomGamesStats(
    val wins: Int = 0,
    val losses: Int = 0,
    val draws: Int = 0,
    val currentStreak: Int = 0,
    val bestStreak: Int = 0,
    val history: List<MatchHistoryEntry> = emptyList()
) {
    val totalMatches: Int get() = wins + losses + draws
    fun summaryLine(): String = "${wins}W • ${losses}L • ${draws}D • Streak $currentStreak"

    fun toJson(): String {
        val obj = JSONObject()
        obj.put("wins", wins)
        obj.put("losses", losses)
        obj.put("draws", draws)
        obj.put("currentStreak", currentStreak)
        obj.put("bestStreak", bestStreak)
        val arr = JSONArray()
        history.take(MAX_HISTORY).forEach { entry ->
            val item = JSONObject()
            item.put("timestampMs", entry.timestampMs)
            item.put("modeId", entry.modeId)
            item.put("difficultyId", entry.difficultyId)
            item.put("outcomeLabel", entry.outcomeLabel)
            item.put("scoreSummary", entry.scoreSummary)
            arr.put(item)
        }
        obj.put("history", arr)
        return obj.toString()
    }

    companion object {
        const val MAX_HISTORY = 15

        fun fromJson(raw: String?): VenomGamesStats {
            if (raw.isNullOrBlank()) return VenomGamesStats()
            return runCatching {
                val obj = JSONObject(raw)
                val list = mutableListOf<MatchHistoryEntry>()
                val arr = obj.optJSONArray("history") ?: JSONArray()
                for (i in 0 until arr.length()) {
                    val item = arr.optJSONObject(i) ?: continue
                    list.add(
                        MatchHistoryEntry(
                            timestampMs = item.optLong("timestampMs", 0L),
                            modeId = item.optString("modeId", GameMode.PLAYER_VS_VENOM.id),
                            difficultyId = item.optString("difficultyId", TicTacToeDifficulty.VENOM_PRO.id),
                            outcomeLabel = item.optString("outcomeLabel", "Draw"),
                            scoreSummary = item.optString("scoreSummary", "")
                        )
                    )
                }
                VenomGamesStats(
                    wins = obj.optInt("wins", 0).coerceAtLeast(0),
                    losses = obj.optInt("losses", 0).coerceAtLeast(0),
                    draws = obj.optInt("draws", 0).coerceAtLeast(0),
                    currentStreak = obj.optInt("currentStreak", 0).coerceAtLeast(0),
                    bestStreak = obj.optInt("bestStreak", 0).coerceAtLeast(0),
                    history = list.take(MAX_HISTORY)
                )
            }.getOrDefault(VenomGamesStats())
        }
    }
}

data class RemoteGameEntryConfig(
    val enabled: Boolean = true,
    val visible: Boolean = true,
    val minPlan: String = "PRO",
    val maintenanceMessage: String = ""
)

data class VenomGamesRemoteConfig(
    val globalFlagEnabled: Boolean = true,
    val hubEnabled: Boolean = true,
    val disabledMode: String = "maintenance",
    val maintenanceMessage: String = "Venom Games is temporarily paused by Admin.",
    val games: Map<String, RemoteGameEntryConfig> = mapOf(
        "tic_tac_toe" to RemoteGameEntryConfig(enabled = true, visible = true, minPlan = "PRO"),
        "connect_four" to RemoteGameEntryConfig(enabled = false, visible = true, minPlan = "PRO"),
        "quiz_battle" to RemoteGameEntryConfig(enabled = false, visible = true, minPlan = "PRO"),
        "chess_1v1" to RemoteGameEntryConfig(enabled = false, visible = true, minPlan = "MAX")
    )
) {
    fun isHubCompletelyHidden(): Boolean =
        (!globalFlagEnabled || !hubEnabled) && disabledMode.equals("hide", ignoreCase = true)

    fun isHubInMaintenance(): Boolean =
        (!globalFlagEnabled || !hubEnabled) && !disabledMode.equals("hide", ignoreCase = true)

    fun entryFor(gameId: String): RemoteGameEntryConfig =
        games[gameId] ?: RemoteGameEntryConfig(enabled = false, visible = true, minPlan = "PRO")

    fun isPlanAllowed(requiredPlan: String, userPlanName: String, isAdmin: Boolean): Boolean {
        if (isAdmin) return true
        return planRank(userPlanName) >= planRank(requiredPlan)
    }

    private fun planRank(raw: String): Int = when (raw.trim().uppercase()) {
        "FREE" -> 0
        "PRO" -> 1
        "MAX" -> 2
        "ADMIN" -> 3
        else -> 1
    }
}
