package com.example.chessx.ui

import com.example.chessx.chess.Color
import com.example.chessx.chess.GameStep
import com.example.chessx.chess.Move
import com.example.chessx.chess.Position
import com.example.chessx.chess.San
import com.example.chessx.engine.GameAnalysis
import com.example.chessx.engine.GamePhase
import com.example.chessx.engine.MoveQuality
import com.example.chessx.engine.MoveReview
import com.example.chessx.engine.PhaseAccuracy
import com.example.chessx.engine.PlayerReport
import com.example.chessx.engine.PositionAnalysis
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Checks the small previews the review card shows: phase split and retry list. */
class ReviewPracticeTest {

    private fun timeline(vararg sans: String): List<GameStep> {
        var position = Position.INITIAL
        val steps = mutableListOf(GameStep(move = null, san = null, position = position))
        for (sanText in sans) {
            val move: Move = San.parse(position, sanText) ?: error("illegal move: $sanText")
            val next = position.apply(move)
            steps += GameStep(move = move, san = San.toSan(position, move), position = next)
            position = next
        }
        return steps
    }

    private fun review(index: Int, quality: MoveQuality, wasBestMove: Boolean = quality == MoveQuality.BEST): MoveReview = MoveReview(
        stepIndex = index,
        mover = if (index % 2 == 1) Color.WHITE else Color.BLACK,
        quality = quality,
        lossCp = if (quality == MoveQuality.BLUNDER) 500 else 0,
        wasBestMove = wasBestMove
    )

    private fun analysis(reviews: List<MoveReview?>) = GameAnalysis(
        positions = List(reviews.size) { PositionAnalysis(0, null, null, null) },
        reviews = reviews,
        white = PlayerReport(0, 100, 0, emptyMap()),
        black = PlayerReport(0, 100, 0, emptyMap())
    )

    @Test
    fun phaseLineJoinsThePhasesThatHaveMoves() {
        val report = PlayerReport(
            moveCount = 30,
            accuracyPercent = 80,
            averageLossCp = 40,
            counts = emptyMap(),
            phases = listOf(
                PhaseAccuracy(GamePhase.OPENING, 4, 100, 0),
                PhaseAccuracy(GamePhase.MIDDLEGAME, 20, 78, 62),
                PhaseAccuracy(GamePhase.ENDGAME, 6, 91, 22)
            )
        )
        assertEquals(
            "Opening 100% · Middlegame 78% · Endgame 91%",
            phaseLine(report)
        )
    }

    @Test
    fun phaseLineIsNullWhenNothingWasGraded() {
        assertNull(
            phaseLine(PlayerReport(0, 100, 0, emptyMap(), bookMoves = 6))
        )
    }

    @Test
    fun practiceOffersOnlyMistakesAndBlunders() {
        val steps = timeline("e4", "e5", "Nf3", "Nc6")
        val result = analysis(
            listOf(
                null,
                review(1, MoveQuality.BOOK),
                review(2, MoveQuality.BLUNDER),
                review(3, MoveQuality.MISTAKE),
                review(4, MoveQuality.BEST)
            )
        )
        val items = practiceItems(result, steps)

        assertEquals(listOf(2, 3), items.map { it.stepIndex })
        assertEquals("1... e5", items[0].label)
        assertEquals("2. Nf3", items[1].label)
        assertEquals(MoveQuality.BLUNDER, items[0].quality)
        assertEquals(MoveQuality.MISTAKE, items[1].quality)
    }

    @Test
    fun practiceSkipsAMoveTheEngineWouldHavePlayedItself() {
        val steps = timeline("e4", "e5", "Nf3", "Nc6")
        val result = analysis(
            listOf(
                null,
                review(1, MoveQuality.BLUNDER, wasBestMove = true),
                review(2, MoveQuality.BLUNDER)
            )
        )

        assertEquals(listOf(2), practiceItems(result, steps).map { it.stepIndex })
    }

    @Test
    fun practiceListIsCappedToKeepTheCardShort() {
        val steps = timeline("e4", "e5", "Nf3", "Nc6", "Bc4")
        val result = analysis(
            listOf(
                null,
                review(1, MoveQuality.BLUNDER),
                review(2, MoveQuality.BLUNDER),
                review(3, MoveQuality.BLUNDER),
                review(4, MoveQuality.MISTAKE),
                review(5, MoveQuality.BLUNDER)
            )
        )

        assertEquals(4, practiceItems(result, steps).size)
        assertEquals(2, practiceItems(result, steps, limit = 2).size)
        assertTrue(practiceItems(result, steps).all { it.quality != MoveQuality.BOOK })
    }
}
