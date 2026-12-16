package com.example.chessx.engine

import com.example.chessx.chess.Color
import com.example.chessx.chess.Position
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Checks the evaluation function: material counting and point of view. */
class EvaluatorTest {

    @Test
    fun startingPositionIsBalanced() {
        assertEquals(0, Evaluator.evaluate(Position.INITIAL))
        assertEquals(0, Evaluator.evaluate(Position.fromFen(Position.START_FEN.replace(" w ", " b "))!!))
    }

    @Test
    fun extraQueenIsWorthMoreThanFivePawns() {
        val whiteUpQueen = Position.fromFen("4k3/8/8/8/8/8/8/3QK3 w - - 0 1")!!
        assertTrue(Evaluator.evaluate(whiteUpQueen) > 500)

        val blackUpQueen = Position.fromFen("3qk3/8/8/8/8/8/8/4K3 w - - 0 1")!!
        assertTrue(Evaluator.evaluate(blackUpQueen) < -500)
    }

    @Test
    fun sideToMoveScoreFlipsWithTheColor() {
        val whiteToMove = Position.fromFen("4k3/8/8/8/8/8/8/3QK3 w - - 0 1")!!
        val blackToMove = Position.fromFen("4k3/8/8/8/8/8/8/3QK3 b - - 0 1")!!

        val whiteScore = Evaluator.evaluateForSideToMove(whiteToMove)
        val blackScore = Evaluator.evaluateForSideToMove(blackToMove)

        assertTrue(whiteScore > 500)
        assertEquals(-Evaluator.evaluate(blackToMove), blackScore)
        assertEquals(-whiteScore, blackScore)
    }

    @Test
    fun pawnsOnTheSeventhRankAreWorthMoreThanOnTheSecond() {
        val advanced = Position.fromFen("4k3/PPP5/8/8/8/8/8/4K3 w - - 0 1")!!
        val home = Position.fromFen("4k3/8/8/8/8/8/PPP5/4K3 w - - 0 1")!!
        assertTrue(Evaluator.evaluate(advanced) > Evaluator.evaluate(home))
    }

    @Test
    fun bishopPairGetsABonus() {
        val bothBishops = Position.fromFen("4k3/8/8/8/8/8/8/2B1KB2 w - - 0 1")!!
        val oneBishopKnight = Position.fromFen("4k3/8/8/8/8/8/8/2B1KN2 w - - 0 1")!!
        assertTrue(Evaluator.evaluate(bothBishops) > Evaluator.evaluate(oneBishopKnight))
    }

    @Test
    fun materialValuesAreOrdered() {
        assertTrue(Evaluator.pieceValue(com.example.chessx.chess.PieceType.PAWN) <
            Evaluator.pieceValue(com.example.chessx.chess.PieceType.KNIGHT))
        assertTrue(Evaluator.pieceValue(com.example.chessx.chess.PieceType.KNIGHT) <
            Evaluator.pieceValue(com.example.chessx.chess.PieceType.BISHOP))
        assertTrue(Evaluator.pieceValue(com.example.chessx.chess.PieceType.BISHOP) <
            Evaluator.pieceValue(com.example.chessx.chess.PieceType.ROOK))
        assertTrue(Evaluator.pieceValue(com.example.chessx.chess.PieceType.ROOK) <
            Evaluator.pieceValue(com.example.chessx.chess.PieceType.QUEEN))
        assertEquals(0, Evaluator.pieceValue(com.example.chessx.chess.PieceType.KING))
    }

    @Test
    fun colorsAreNamed() {
        assertEquals("White", Color.WHITE.displayName)
        assertEquals("Black", Color.BLACK.displayName)
    }
}
