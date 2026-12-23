package com.venomai.free.games

import android.content.Context
import android.content.SharedPreferences

object VenomGamesStore {
    private const val PREFS_NAME = "venom_games_hub_prefs_v1"
    private const val KEY_MODE = "mode"
    private const val KEY_DIFFICULTY = "difficulty"
    private const val KEY_PLAYER_SYMBOL = "player_symbol"
    private const val KEY_FIRST_TURN = "first_turn"
    private const val KEY_FORMAT = "format"
    private const val KEY_P1_NAME = "p1_name"
    private const val KEY_P2_NAME = "p2_name"
    private const val KEY_TEASING_MODE = "teasing_mode"
    private const val KEY_SFX_ENABLED = "sfx_enabled"
    private const val KEY_SFX_VOLUME = "sfx_volume"
    private const val KEY_HAPTICS_ENABLED = "haptics_enabled"
    private const val KEY_LIVE_VOICE = "live_voice_enabled"
    private const val KEY_PVP_REFEREE = "pvp_referee_enabled"
    private const val KEY_STATS_JSON = "ttt_stats_json"

    private fun prefs(context: Context): SharedPreferences =
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun loadSettings(context: Context): VenomGamesSettings {
        val p = prefs(context)
        val sym = if (p.getString(KEY_PLAYER_SYMBOL, "X") == "O") GameMark.O else GameMark.X
        return VenomGamesSettings(
            mode = GameMode.fromId(p.getString(KEY_MODE, GameMode.PLAYER_VS_VENOM.id)),
            difficulty = TicTacToeDifficulty.fromId(p.getString(KEY_DIFFICULTY, TicTacToeDifficulty.VENOM_PRO.id)),
            playerSymbol = sym,
            firstTurn = FirstTurnOption.fromId(p.getString(KEY_FIRST_TURN, FirstTurnOption.YOU.id)),
            format = MatchFormat.fromId(p.getString(KEY_FORMAT, MatchFormat.SINGLE.id)),
            player1Name = p.getString(KEY_P1_NAME, "Player 1") ?: "Player 1",
            player2Name = p.getString(KEY_P2_NAME, "Player 2") ?: "Player 2",
            teasingMode = VenomTeasingMode.fromId(p.getString(KEY_TEASING_MODE, VenomTeasingMode.PLAYFUL_TEASING.id)),
            sfxEnabled = p.getBoolean(KEY_SFX_ENABLED, true),
            sfxVolume = p.getFloat(KEY_SFX_VOLUME, 0.8f).coerceIn(0f, 1f),
            hapticsEnabled = p.getBoolean(KEY_HAPTICS_ENABLED, true),
            liveVoiceEnabled = p.getBoolean(KEY_LIVE_VOICE, true),
            pvpRefereeEnabled = p.getBoolean(KEY_PVP_REFEREE, false)
        )
    }

    fun saveSettings(context: Context, settings: VenomGamesSettings) {
        prefs(context).edit()
            .putString(KEY_MODE, settings.mode.id)
            .putString(KEY_DIFFICULTY, settings.difficulty.id)
            .putString(KEY_PLAYER_SYMBOL, if (settings.playerSymbol == GameMark.O) "O" else "X")
            .putString(KEY_FIRST_TURN, settings.firstTurn.id)
            .putString(KEY_FORMAT, settings.format.id)
            .putString(KEY_P1_NAME, settings.safePlayer1Name())
            .putString(KEY_P2_NAME, settings.safePlayer2Name())
            .putString(KEY_TEASING_MODE, settings.teasingMode.id)
            .putBoolean(KEY_SFX_ENABLED, settings.sfxEnabled)
            .putFloat(KEY_SFX_VOLUME, settings.sfxVolume.coerceIn(0f, 1f))
            .putBoolean(KEY_HAPTICS_ENABLED, settings.hapticsEnabled)
            .putBoolean(KEY_LIVE_VOICE, settings.liveVoiceEnabled)
            .putBoolean(KEY_PVP_REFEREE, settings.pvpRefereeEnabled)
            .apply()
    }

    fun loadStats(context: Context): VenomGamesStats =
        VenomGamesStats.fromJson(prefs(context).getString(KEY_STATS_JSON, null))

    fun recordMatchResult(
        context: Context,
        mode: GameMode,
        difficulty: TicTacToeDifficulty,
        outcome: MatchOutcome,
        scoreSummary: String
    ): VenomGamesStats {
        val c = loadStats(context)
        val updated = when (outcome) {
            MatchOutcome.PLAYER_1_WIN -> {
                val s = c.currentStreak + 1
                c.copy(wins = c.wins + 1, currentStreak = s, bestStreak = maxOf(c.bestStreak, s),
                    history = (listOf(MatchHistoryEntry(System.currentTimeMillis(), mode.id, difficulty.id, "Win", scoreSummary)) + c.history).take(VenomGamesStats.MAX_HISTORY))
            }
            MatchOutcome.PLAYER_2_OR_VENOM_WIN -> c.copy(losses = c.losses + 1, currentStreak = 0,
                history = (listOf(MatchHistoryEntry(System.currentTimeMillis(), mode.id, difficulty.id, "Loss", scoreSummary)) + c.history).take(VenomGamesStats.MAX_HISTORY))
            MatchOutcome.DRAW -> c.copy(draws = c.draws + 1,
                history = (listOf(MatchHistoryEntry(System.currentTimeMillis(), mode.id, difficulty.id, "Draw", scoreSummary)) + c.history).take(VenomGamesStats.MAX_HISTORY))
            MatchOutcome.ONGOING -> return c
        }
        prefs(context).edit().putString(KEY_STATS_JSON, updated.toJson()).apply()
        return updated
    }

    fun resetStats(context: Context): VenomGamesStats {
        val empty = VenomGamesStats()
        prefs(context).edit().putString(KEY_STATS_JSON, empty.toJson()).apply()
        return empty
    }
}
