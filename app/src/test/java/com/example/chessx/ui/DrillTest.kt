package com.example.chessx.ui

import com.example.chessx.chess.Color
import com.example.chessx.chess.GameStep
import com.example.chessx.chess.Move
import com.example.chessx.chess.Position
import com.example.chessx.chess.San
import com.example.chessx.engine.GameAnalysis
import com.example.chessx.engine.MoveQuality
import com.example.chessx.engine.MoveReview
import com.example.chessx.engine.PlayerReport
import com.example.chessx.engine.PositionAnalysis
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Checks the puzzle drill: which moves become puzzles, and how they are scored. */
class DrillTest {

    /** Plays [sans] from the starting position and returns the whole timeline. */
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

    private fun review(
        index: Int,
        quality: MoveQuality,
        wasBestMove: Boolean = quality == MoveQuality.BEST
    ) = MoveReview(
        stepIndex = index,
        mover = if (index % 2 == 1) Color.WHITE else Color.BLACK,
        quality = quality,
        lossCp = if (quality == MoveQuality.BLUNDER) 500 else 0,
        wasBestMove = wasBestMove
    )

    /**
     * A review of [steps] with the given labels, and engine answers for the
     * positions listed in [bestMoves] (indexed by the position, not the move).
     */
    private fun analysis(
        steps: List<GameStep>,
        reviews: List<MoveReview?>,
        bestMoves: Map<Int, Move> = emptyMap()
    ) = GameAnalysis(
        positions = steps.indices.map { positionIndex ->
            val bestMove = bestMoves[positionIndex]
            PositionAnalysis(
                scoreCp = 0,
                mateIn = null,
                bestMove = bestMove,
                bestSan = bestMove?.let { San.toSan(steps[positionIndex].position, it) }
            )
        },
        reviews = reviews,
        white = PlayerReport(0, 100, 0, emptyMap()),
        black = PlayerReport(0, 100, 0, emptyMap())
    )

    @Test
    fun canPractiseAcceptsMistakesAndBlundersOnly() {
        assertTrue(canPractise(review(1, MoveQuality.MISTAKE)))
        assertTrue(canPractise(review(1, MoveQuality.BLUNDER)))
        assertFalse(canPractise(review(1, MoveQuality.INACCURACY)))
        assertFalse(canPractise(review(1, MoveQuality.GOOD)))
        assertFalse(canPractise(review(1, MoveQuality.BOOK)))
        // The engine would have played it itself: there is no better move to find.
        assertFalse(canPractise(review(1, MoveQuality.BLUNDER, wasBestMove = true)))
    }

    @Test
    fun drillUsesOnlyPractisableMoves() {
        val steps = timeline("e4", "e5", "Nf3", "Nc6", "Bc4", "Bc5")
        val result = analysis(
            steps = steps,
            reviews = listOf(
                null,
                review(1, MoveQuality.BOOK),
                review(2, MoveQuality.BLUNDER),
                review(3, MoveQuality.MISTAKE),
                review(4, MoveQuality.BEST),
                review(5, MoveQuality.GOOD)
            ),
            // A better answer for Black after 1.e4, and for White after 1...e5.
            bestMoves = mapOf(1 to steps[4].move!!, 2 to steps[5].move!!)
        )

        val puzzles = drillPuzzles(result, steps)

        assertEquals(listOf(2, 3), puzzles.map { it.stepIndex })
        assertEquals("1... e5", puzzles[0].label)
        assertEquals("2. Nf3", puzzles[1].label)
        assertEquals("e5", puzzles[0].playedSan)
        assertEquals(MoveQuality.BLUNDER, puzzles[0].quality)
        assertEquals(steps[4].move, puzzles[0].bestMove)
        assertEquals("Nc6", puzzles[0].bestSan)
        assertEquals(steps[5].move, puzzles[1].bestMove)
        assertEquals("Bc4", puzzles[1].bestSan)
    }

    @Test
    fun drillSkipsMovesWithoutAnEngineAnswer() {
        val steps = timeline("e4", "e5", "Nf3", "Nc6")
        val result = analysis(
            steps = steps,
            reviews = listOf(null, null, review(2, MoveQuality.BLUNDER), review(3, MoveQuality.MISTAKE))
        )

        assertTrue(drillPuzzles(result, steps).isEmpty())
    }

    @Test
    fun drillIsCappedSoAPracticeRunStaysShort() {
        val steps = timeline("e4", "e5", "Nf3", "Nc6", "Bc4", "Bc5", "d3", "d6")
        val reviews = steps.indices.map { index ->
            if (index == 0) null else review(index, MoveQuality.BLUNDER)
        }
        val bestMoves = (1 until steps.size).associateWith { steps[it].move!! }
        val result = analysis(steps, reviews, bestMoves)

        assertEquals(5, drillPuzzles(result, steps).size)
        assertEquals(2, drillPuzzles(result, steps, limit = 2).size)
    }

    @Test
    fun answeringScoresOnlyTheEngineMove() {
        val steps = timeline("e4", "e5", "Nf3")
        val bestMove = steps[2].move!! // e5, the engine's answer after 1.e4
        val otherMove = steps[3].move!! // Nf3, legal but not the answer
        val state = DrillState(listOf(puzzle(bestMove = bestMove, bestSan = "e5", playedSan = "e5")))

        val wrong = state.answer(otherMove, "Nf3")
        assertEquals(0, wrong.correct)
        assertFalse(wrong.wasCorrect)
        assertTrue(wrong.answered)
        assertEquals("Nf3", wrong.answeredWith)

        val correct = state.answer(bestMove, "e5")
        assertEquals(1, correct.correct)
        assertTrue(correct.wasCorrect)
        assertEquals("Correct — e5 is the engine's move.", drillVerdict(correct))
        assertEquals("You played Nf3. The engine preferred e5.", drillVerdict(wrong))
    }

    @Test
    fun aSecondMoveInTheSamePuzzleIsIgnored() {
        val steps = timeline("e4", "e5", "Nf3")
        val bestMove = steps[1].move!! // e4
        val state = DrillState(listOf(puzzle(bestMove = bestMove)))
            .answer(steps[2].move!!, "e5")

        val answeredTwice = state.answer(bestMove, "e4")

        assertEquals(0, answeredTwice.correct)
        assertEquals("e5", answeredTwice.answeredWith)
    }

    @Test
    fun answeringAfterTheLastPuzzleScoresNothing() {
        val bestMove = timeline("e4", "e5")[1].move!!
        val finished = DrillState(listOf(puzzle(bestMove = bestMove)), index = 1)

        assertEquals(0, finished.answer(bestMove, "e4").correct)
        assertTrue(finished.finished)
    }

    @Test
    fun nextMovesThroughThePuzzlesAndThenFinishes() {
        val bestMove = timeline("e4")[1].move!!
        val puzzles = List(3) { puzzle(bestMove = bestMove) }
        val first = DrillState(puzzles).answer(bestMove, "e4")

        val second = first.next()
        assertEquals(1, second.index)
        assertNull(second.answeredWith)
        assertFalse(second.wasCorrect)
        assertEquals(1, second.correct)
        assertFalse(second.isLast)

        val finished = DrillState(puzzles, index = 2, correct = 2).next()
        assertTrue(finished.finished)
        assertEquals(3, finished.index)
        assertEquals(2, finished.correct)
        assertNull(drillPrompt(finished))
        assertNull(drillVerdict(finished))
        assertEquals(
            "Drill complete — you found 2 of 3 engine moves.",
            drillSummary(finished)
        )
    }

    @Test
    fun progressAndPromptAreWrittenForPlayers() {
        val bestMove = timeline("e4")[1].move!!
        val puzzles = List(2) { puzzle(bestMove = bestMove, label = "1. b4") }
        val state = DrillState(puzzles, correct = 1)

        assertEquals("Puzzle 1 of 2 · 1 point", drillProgress(state))
        assertEquals("Find a better move than 1. b4 (blunder).", drillPrompt(state))
        assertEquals("2 points", drillProgress(DrillState(puzzles, index = 2, correct = 2)))
        assertEquals(
            "Drill complete — you found 1 of 1 engine move.",
            drillSummary(DrillState(puzzles.take(1), index = 1, correct = 1))
        )
    }

    /** A puzzle with sensible defaults, so each test only names what it checks. */
    private fun puzzle(
        bestMove: Move,
        bestSan: String? = null,
        playedSan: String = "b4",
        label: String = "1. b4"
    ) = DrillPuzzle(
        stepIndex = 1,
        label = label,
        playedSan = playedSan,
        quality = MoveQuality.BLUNDER,
        bestMove = bestMove,
        bestSan = bestSan
    )
}
