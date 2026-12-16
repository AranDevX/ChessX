package com.example.chessx.engine

import com.example.chessx.chess.GameReplay
import com.example.chessx.pgn.PgnParser
import com.example.chessx.pgn.PgnParseResult
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Runs a whole real game through the review to make sure nothing breaks. */
class FullGameReviewTest {

    private val operaPgn = """
        [Event "Paris"]
        [Date "1858.??.??"]
        [White "Paul Morphy"]
        [Black "Duke Karl / Count Isouard"]
        [Result "1-0"]

        1.e4 e5 2.Nf3 d6 3.d4 Bg4 4.dxe5 Bxf3 5.Qxf3 dxe5 6.Bc4 Nf6 7.Qb3 Qe7
        8.Nc3 c6 9.Bg5 b5 10.Nxb5 cxb5 11.Bxb5+ Nbd7 12.O-O-O Rd8 13.Rxd7 Rxd7
        14.Rd1 Qe6 15.Bxd7+ Nxd7 16.Qb8+ Nxb8 17.Rd8# 1-0
    """.trimIndent()

    @Test
    fun reviewsTheOperaGame() {
        val game = (PgnParser.parse(operaPgn) as PgnParseResult.Success).game
        val timeline = GameReplay.replay(game)
        assertEquals(34, timeline.steps.size)

        val analysis = GameAnalyzer.analyze(
            timeline.steps,
            AnalysisConfig(depth = 2, timePerMoveMs = 0)
        )
        assertNotNull(analysis)
        analysis!!

        assertEquals(34, analysis.positions.size)
        assertEquals(34, analysis.reviews.size)
        assertEquals(17, analysis.white.moveCount)
        assertEquals(16, analysis.black.moveCount)

        // The final move mates, so it must be labelled Best no matter how shallow the search is.
        assertEquals(MoveQuality.BEST, analysis.reviewAt(33)!!.quality)

        // At least some moves should carry a verdict in a real game.
        val labelled = analysis.reviews.count { it != null }
        assertEquals(33, labelled)

        assertTrue(analysis.white.accuracyPercent in 0..100)
        assertTrue(analysis.black.accuracyPercent in 0..100)
        analysis.reviews.filterNotNull().forEach { review ->
            assertTrue("loss must not be negative", review.lossCp >= 0)
        }
    }
}
