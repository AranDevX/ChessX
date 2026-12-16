package com.example.chessx.engine

import com.example.chessx.chess.MoveGenerator
import com.example.chessx.chess.Position
import com.example.chessx.chess.Squares
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Sanity checks for the searcher: it must find simple tactics and mates. */
class ChessEngineTest {

    @Test
    fun findsMateInOne() {
        // White rook a1, black king g8 boxed in by its own pawns. Ra8 is mate.
        val position = Position.fromFen("6k1/5ppp/8/8/8/8/5PPP/R5K1 w - - 0 1")!!
        val evaluation = Searcher(maxDepth = 3, timeLimitMs = 0).analyse(position)

        assertEquals(Squares.fromName("a8"), evaluation.bestMove?.to)
        assertEquals(Squares.fromName("a1"), evaluation.bestMove?.from)
        assertEquals(1, evaluation.mateIn)
        assertTrue(evaluation.scoreCp > Searcher.MATE_SCORE - 1000)
    }

    @Test
    fun capturesAQueenThatHangs() {
        val position = Position.fromFen("4k3/8/8/3q4/8/8/8/3QK3 w - - 0 1")!!
        val evaluation = Searcher(maxDepth = 2, timeLimitMs = 0).analyse(position)

        assertEquals(Squares.fromName("d5"), evaluation.bestMove?.to)
        assertTrue(evaluation.scoreCp > 500)
    }

    @Test
    fun doesNotThrowAwayAMaterialLead() {
        val position = Position.fromFen("4k3/8/8/8/8/8/4Q3/4K3 w - - 0 1")!!
        val evaluation = Searcher(maxDepth = 2, timeLimitMs = 0).analyse(position)

        assertNotNull(evaluation.bestMove)
        // White is a queen up; any sensible move keeps a big plus.
        assertTrue(evaluation.scoreCp > 700)
    }

    @Test
    fun handlesCheckmateOnTheBoard() {
        // Black is already mated: no legal moves, and in check.
        val position = Position.fromFen("7k/6Q1/6K1/8/8/8/8/8 b - - 0 1")!!
        val evaluation = Searcher(maxDepth = 3, timeLimitMs = 0).analyse(position)

        assertNull(evaluation.bestMove)
        assertEquals(0, evaluation.depth)
        assertTrue(evaluation.scoreCp > Searcher.MATE_SCORE - 1000)
    }

    @Test
    fun handlesStalemateOnTheBoard() {
        val position = Position.fromFen("7k/5Q2/6K1/8/8/8/8/8 b - - 0 1")!!
        val evaluation = Searcher(maxDepth = 3, timeLimitMs = 0).analyse(position)

        assertNull(evaluation.bestMove)
        assertEquals(0, evaluation.scoreCp)
        assertNull(evaluation.mateIn)
    }

    @Test
    fun stopsAtTheConfiguredDepth() {
        val evaluation = Searcher(maxDepth = 1, timeLimitMs = 0).analyse(Position.INITIAL)
        assertNotNull(evaluation.bestMove)
        assertEquals(1, evaluation.depth)
    }

    @Test
    fun obeysATinyTimeLimit() {
        // One millisecond is not enough for depth 3, but it must return
        // promptly and without crashing.
        val evaluation = Searcher(maxDepth = 3, timeLimitMs = 1).analyse(Position.INITIAL)
        assertTrue(evaluation.depth in 0..3)
    }

    @Test
    fun bestMoveIsALegalMove() {
        val position = Position.fromFen("r1bqkbnr/pppp1ppp/2n5/4p3/2B1P3/5N2/PPPP1PPP/RNBQK2R w KQkq - 4 4")!!
        val evaluation = Searcher(maxDepth = 2, timeLimitMs = 0).analyse(position)
        val best = evaluation.bestMove

        assertNotNull(best)
        assertTrue("best move must be playable", best in MoveGenerator.legalMoves(position))
    }

    @Test
    fun scoresExtraMovesInTheSameSearch() {
        val position = Position.fromFen("4k3/8/8/3q4/8/8/8/3QK3 w - - 0 1")!!
        val best = Searcher(maxDepth = 2, timeLimitMs = 0).analyse(position).bestMove
        assertNotNull(best)

        val evaluation = Searcher(maxDepth = 2, timeLimitMs = 0).analyse(position, listOf(best!!))

        // Playing the best move must score exactly the best score.
        assertEquals(evaluation.scoreCp, evaluation.moveScores[best])
        assertTrue(evaluation.moveScores[best]!! > 500)
    }
}
