package com.example.chessx.engine

import com.example.chessx.chess.Position
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Checks that UCI `info` lines are read correctly. */
class UciParserTest {

    @Test
    fun readsScoreDepthAndPrincipalVariation() {
        val info = parseUciInfo(
            "info depth 14 seldepth 18 multipv 1 score cp 34 nodes 1234 " +
                "nps 500000 time 2 pv e2e4 e7e5 g1f3"
        )!!

        assertEquals(14, info.depth)
        assertEquals(34, info.scoreCp)
        assertNull(info.mateIn)
        assertEquals(listOf("e2e4", "e7e5", "g1f3"), info.pv)
        assertEquals(34, info.sideScore())
    }

    @Test
    fun convertsAPositiveMate() {
        val info = parseUciInfo("info depth 20 score mate 3 nodes 10 pv d1h5")!!

        assertEquals(3, info.mateIn)
        assertEquals(99_995, info.sideScore())
    }

    @Test
    fun convertsANegativeMate() {
        val info = parseUciInfo("info depth 20 score mate -2 nodes 10 pv a1a2")!!

        assertEquals(-2, info.mateIn)
        assertEquals(-99_997, info.sideScore())
    }

    @Test
    fun keepsBoundScores() {
        val info = parseUciInfo("info depth 9 score cp -20 upperbound nodes 10 pv g1f3")!!

        assertEquals(-20, info.scoreCp)
        assertEquals(-20, info.sideScore())
    }

    @Test
    fun ignoresStringsAndNonInfoLines() {
        assertNull(parseUciInfo("info string NNUE evaluation using nn-test.nnue"))
        assertNull(parseUciInfo("bestmove e2e4 ponder e7e5"))
        assertNull(parseUciInfo("readyok"))
        assertNull(parseUciInfo("uciok"))
    }

    @Test
    fun mateScoresRoundTripThroughTheReviewConversion() {
        // "mate 2" for White must become mateIn == 2 once its score is stored
        // from White's point of view.
        val info = parseUciInfo("info depth 10 score mate 2 pv e2e4")!!
        val evaluation = whiteEvaluation(
            position = Position.INITIAL,
            sideScore = info.sideScore()!!,
            bestMove = null,
            depth = 10
        )

        assertEquals(2, evaluation.mateIn)
        assertTrue(evaluation.scoreCp > MATE_SCORE - 1000)
    }
}
