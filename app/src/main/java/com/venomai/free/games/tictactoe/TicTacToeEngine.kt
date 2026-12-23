package com.venomai.free.games.tictactoe

import com.venomai.free.games.GameMark
import com.venomai.free.games.MatchOutcome
import com.venomai.free.games.TicTacToeDifficulty
import kotlin.random.Random

data class BoardEvaluation(
    val outcome: MatchOutcome,
    val winningLine: List<Int> = emptyList(),
    val winnerMark: GameMark = GameMark.NONE
)

object TicTacToeEngine {
    val WIN_LINES: List<List<Int>> = listOf(
        listOf(0, 1, 2), listOf(3, 4, 5), listOf(6, 7, 8),
        listOf(0, 3, 6), listOf(1, 4, 7), listOf(2, 5, 8),
        listOf(0, 4, 8), listOf(2, 4, 6)
    )

    fun emptyBoard(): List<GameMark> = List(9) { GameMark.NONE }
    fun availableMoves(board: List<GameMark>): List<Int> = board.indices.filter { board[it] == GameMark.NONE }
    fun isLegalMove(board: List<GameMark>, index: Int): Boolean =
        index in 0..8 && board.size == 9 && board[index] == GameMark.NONE

    fun applyMove(board: List<GameMark>, index: Int, mark: GameMark): List<GameMark> {
        require(isLegalMove(board, index)) { "Illegal Tic-Tac-Toe move at index $index" }
        require(mark != GameMark.NONE) { "Move mark cannot be NONE" }
        return board.toMutableList().apply { this[index] = mark }
    }

    fun evaluate(board: List<GameMark>, player1Mark: GameMark): BoardEvaluation {
        for (line in WIN_LINES) {
            val a = board[line[0]]
            val b = board[line[1]]
            val c = board[line[2]]
            if (a != GameMark.NONE && a == b && b == c) {
                val outcome = if (a == player1Mark) MatchOutcome.PLAYER_1_WIN else MatchOutcome.PLAYER_2_OR_VENOM_WIN
                return BoardEvaluation(outcome = outcome, winningLine = line, winnerMark = a)
            }
        }
        return if (board.none { it == GameMark.NONE }) BoardEvaluation(MatchOutcome.DRAW)
        else BoardEvaluation(MatchOutcome.ONGOING)
    }

    fun chooseVenomMove(
        board: List<GameMark>,
        venomMark: GameMark,
        difficulty: TicTacToeDifficulty,
        random: Random = Random.Default
    ): Int {
        val legal = availableMoves(board)
        require(legal.isNotEmpty()) { "No legal moves left on board" }
        if (legal.size == 1) return legal.first()
        return when (difficulty) {
            TicTacToeDifficulty.EASY -> {
                val win = findImmediateWinningMove(board, venomMark)
                if (win != null && random.nextFloat() < 0.40f) win else legal[random.nextInt(legal.size)]
            }
            TicTacToeDifficulty.MEDIUM -> {
                findImmediateWinningMove(board, venomMark)?.let { return it }
                val block = findImmediateWinningMove(board, venomMark.opposite())
                if (block != null && random.nextFloat() < 0.80f) return block
                if (random.nextFloat() < 0.60f) bestMinimaxMove(board, venomMark) else legal[random.nextInt(legal.size)]
            }
            TicTacToeDifficulty.VENOM_PRO -> bestMinimaxMove(board, venomMark)
        }
    }

    fun findImmediateWinningMove(board: List<GameMark>, mark: GameMark): Int? {
        for (move in availableMoves(board)) {
            if (evaluate(applyMove(board, move, mark), mark).winnerMark == mark) return move
        }
        return null
    }

    fun createsThreat(board: List<GameMark>, mark: GameMark): Boolean =
        findImmediateWinningMove(board, mark) != null

    fun computeHumanThinkingDelayMs(board: List<GameMark>, venomMark: GameMark, random: Random = Random.Default): Long {
        val emptyCount = availableMoves(board).size
        if (emptyCount <= 1) return 450L
        if (findImmediateWinningMove(board, venomMark) != null) return 550L + random.nextLong(160L)
        if (findImmediateWinningMove(board, venomMark.opposite()) != null) return 750L + random.nextLong(220L)
        return when {
            emptyCount >= 8 -> 650L + random.nextLong(200L)
            emptyCount in 4..7 -> 950L + random.nextLong(450L)
            else -> 700L + random.nextLong(250L)
        }
    }

    private fun bestMinimaxMove(board: List<GameMark>, venomMark: GameMark): Int {
        var bestScore = Int.MIN_VALUE
        var bestMoves = mutableListOf<Int>()
        for (move in availableMoves(board)) {
            val score = minimax(applyMove(board, move, venomMark), false, venomMark, 0)
            if (score > bestScore) {
                bestScore = score
                bestMoves = mutableListOf(move)
            } else if (score == bestScore) {
                bestMoves.add(move)
            }
        }
        val priority = listOf(4, 0, 2, 6, 8, 1, 3, 5, 7)
        return priority.firstOrNull { it in bestMoves } ?: bestMoves.first()
    }

    private fun minimax(board: List<GameMark>, isMaximizing: Boolean, venomMark: GameMark, depth: Int): Int {
        val eval = evaluate(board, player1Mark = venomMark.opposite())
        when (eval.winnerMark) {
            venomMark -> return 10 - depth
            venomMark.opposite() -> return depth - 10
            GameMark.NONE -> if (eval.outcome == MatchOutcome.DRAW) return 0
            else -> throw IllegalArgumentException("Invalid mark: " + "$mark")
        }
        val currentMark = if (isMaximizing) venomMark else venomMark.opposite()
        var best = if (isMaximizing) Int.MIN_VALUE else Int.MAX_VALUE
        for (move in availableMoves(board)) {
            val score = minimax(applyMove(board, move, currentMark), !isMaximizing, venomMark, depth + 1)
            best = if (isMaximizing) maxOf(best, score) else minOf(best, score)
        }
        return best
    }
}
