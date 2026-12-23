package com.venomai.free.games.tictactoe

import com.venomai.free.games.GameMark
import com.venomai.free.games.MatchOutcome
import com.venomai.free.games.TicTacToeDifficulty
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

class TicTacToeEngineTest {
    @Test fun emptyBoard_hasNineLegalMoves() {
        val board = TicTacToeEngine.emptyBoard()
        assertEquals(9, TicTacToeEngine.availableMoves(board).size)
        assertEquals(MatchOutcome.ONGOING, TicTacToeEngine.evaluate(board, GameMark.X).outcome)
    }

    @Test fun illegalMove_rejected() {
        val board = TicTacToeEngine.applyMove(TicTacToeEngine.emptyBoard(), 4, GameMark.X)
        assertFalse(TicTacToeEngine.isLegalMove(board, 4))
        assertFalse(TicTacToeEngine.isLegalMove(board, -1))
        assertFalse(TicTacToeEngine.isLegalMove(board, 9))
        assertTrue(TicTacToeEngine.isLegalMove(board, 0))
    }

    @Test fun detectWin_and_draw() {
        val rowWin = listOf(GameMark.X, GameMark.X, GameMark.X, GameMark.O, GameMark.O, GameMark.NONE, GameMark.NONE, GameMark.NONE, GameMark.NONE)
        assertEquals(MatchOutcome.PLAYER_1_WIN, TicTacToeEngine.evaluate(rowWin, GameMark.X).outcome)
        assertEquals(listOf(0, 1, 2), TicTacToeEngine.evaluate(rowWin, GameMark.X).winningLine)
        val drawBoard = listOf(GameMark.X, GameMark.O, GameMark.X, GameMark.X, GameMark.O, GameMark.O, GameMark.O, GameMark.X, GameMark.X)
        assertEquals(MatchOutcome.DRAW, TicTacToeEngine.evaluate(drawBoard, GameMark.X).outcome)
    }

    @Test fun venomPro_neverLosesAgainstExhaustivePlayer() {
        assertNeverLoses(TicTacToeEngine.emptyBoard(), true, GameMark.X, GameMark.O)
    }

    @Test fun easyAndMedium_alwaysReturnLegalMove() {
        val board = listOf(GameMark.X, GameMark.NONE, GameMark.NONE, GameMark.NONE, GameMark.O, GameMark.NONE, GameMark.NONE, GameMark.NONE, GameMark.X)
        repeat(20) { seed ->
            assertTrue(TicTacToeEngine.isLegalMove(board, TicTacToeEngine.chooseVenomMove(board, GameMark.O, TicTacToeDifficulty.EASY, Random(seed))))
            assertTrue(TicTacToeEngine.isLegalMove(board, TicTacToeEngine.chooseVenomMove(board, GameMark.O, TicTacToeDifficulty.MEDIUM, Random(seed))))
        }
    }

    private fun assertNeverLoses(board: List<GameMark>, isPlayerTurn: Boolean, playerMark: GameMark, venomMark: GameMark) {
        val eval = TicTacToeEngine.evaluate(board, playerMark)
        if (eval.outcome != MatchOutcome.ONGOING) {
            assertTrue("VENOM_PRO must never lose! Board=$board", eval.outcome != MatchOutcome.PLAYER_1_WIN)
            return
        }
        if (isPlayerTurn) {
            for (move in TicTacToeEngine.availableMoves(board)) {
                assertNeverLoses(TicTacToeEngine.applyMove(board, move, playerMark), false, playerMark, venomMark)
            }
        } else {
            val vMove = TicTacToeEngine.chooseVenomMove(board, venomMark, TicTacToeDifficulty.VENOM_PRO)
            assertNeverLoses(TicTacToeEngine.applyMove(board, vMove, venomMark), true, playerMark, venomMark)
        }
    }
}
