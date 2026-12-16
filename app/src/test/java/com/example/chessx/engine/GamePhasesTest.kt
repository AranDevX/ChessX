package com.example.chessx.engine

import com.example.chessx.chess.Color
import com.example.chessx.chess.GameStep
import com.example.chessx.chess.Move
import com.example.chessx.chess.Position
import com.example.chessx.chess.San
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Checks the opening / middlegame / endgame split used by the review card. */
class GamePhasesTest {

    private val fastConfig = AnalysisConfig(depth = 2, timePerMoveMs = 0)

    /** Builds a timeline from a FEN start position plus a list of SAN moves. */
    private fun timeline(fen: String, vararg sans: String): List<GameStep> {
        var position = Position.fromFen(fen) ?: error("bad FEN: $fen")
        val steps = mutableListOf(GameStep(move = null, san = null, position = position))
        for (sanText in sans) {
            val move: Move = San.parse(position, sanText) ?: error("illegal move: $sanText")
            val next = position.apply(move)
            steps += GameStep(move = move, san = San.toSan(position, move), position = next)
            position = next
        }
        return steps
    }

    @Test
    fun theOpeningLastsAsLongAsTheBookDoes() {
        assertEquals(14, GamePhases.openingPlies(14))
    }

    @Test
    fun withoutABookTheFirstTenPliesCountAsTheOpening() {
        assertEquals(10, GamePhases.openingPlies(0))
    }

    @Test
    fun movesAreSplitByPlyAndMaterial() {
        val start = Position.INITIAL
        assertEquals(GamePhase.OPENING, GamePhases.phaseOf(10, start, 10))
        assertEquals(GamePhase.MIDDLEGAME, GamePhases.phaseOf(11, start, 10))

        val endgame = Position.fromFen("4k3/8/8/8/8/8/6P1/R3K3 w - - 0 40")!!
        assertEquals(500, GamePhases.piecesOnBoard(endgame))
        assertEquals(GamePhase.ENDGAME, GamePhases.phaseOf(41, endgame, 10))

        // A queen and a rook (1400) is still an endgame; a full middlegame
        // (queens, rooks and bishops) is not.
        val queenAndRook = Position.fromFen("4k3/8/8/8/8/8/8/Q3K2R w - - 0 40")!!
        assertEquals(GamePhase.ENDGAME, GamePhases.phaseOf(41, queenAndRook, 10))
        assertEquals(GamePhase.MIDDLEGAME, GamePhases.phaseOf(41, start, 10))
    }

    @Test
    fun reportOmitsPhasesWithoutGradedMoves() {
        val reviews = listOf(
            review(1, GamePhase.OPENING, loss = 0),
            review(3, GamePhase.MIDDLEGAME, loss = 240),
            review(5, GamePhase.MIDDLEGAME, loss = 60)
        )
        val phases = GamePhases.reportFor(reviews, maxLossForStats = 500) {
            GameAnalyzer.accuracyFrom(it)
        }

        assertEquals(2, phases.size)
        assertEquals(GamePhase.OPENING, phases[0].phase)
        assertEquals(1, phases[0].moveCount)
        assertEquals(100, phases[0].accuracyPercent)
        assertEquals(GamePhase.MIDDLEGAME, phases[1].phase)
        assertEquals(2, phases[1].moveCount)
        assertEquals(150, phases[1].averageLossCp)
        assertNull(phases.firstOrNull { it.phase == GamePhase.ENDGAME })
    }

    @Test
    fun theReviewMarksBookMovesAsOpeningAndLaterMovesAsMiddlegame() {
        val steps = timeline(
            Position.START_FEN,
            "e4", "e5", "Nf3", "d6", "d4", "Bg4", "dxe5", "Bxf3", "Qxf3", "dxe5"
        )
        val book = OpeningBook.parse(
            "C41\tPhilidor Defense: Albin-Blackburne Gambit\te4 e5 Nf3 d6 d4 Bg4 dxe5"
        )
        val analysis = GameAnalyzer.analyze(steps, fastConfig, book = book)!!

        for (index in 1..7) {
            assertEquals(GamePhase.OPENING, analysis.reviewAt(index)!!.phase)
        }
        assertEquals(GamePhase.MIDDLEGAME, analysis.reviewAt(8)!!.phase)

        // The opening moves are all theory, so White has no graded opening
        // moves and that phase is left out of the report.
        val white = analysis.white
        assertNull(white.phase(GamePhase.OPENING))
        val middlegame = white.phase(GamePhase.MIDDLEGAME)
        assertTrue("White's middlegame moves should be graded", middlegame != null)
        assertEquals(
            white.moveCount - white.bookMoves,
            middlegame!!.moveCount
        )
    }

    @Test
    fun aSparsePositionIsAlreadyAnEndgame() {
        // Only kings and one rook are left after move 40.
        val steps = timeline("4k3/8/8/8/8/8/8/R3K3 w - - 0 40", "Ra8+")
        val analysis = GameAnalyzer.analyze(steps, fastConfig)!!

        assertEquals(GamePhase.ENDGAME, analysis.reviewAt(1)!!.phase)
        assertEquals(GamePhase.ENDGAME, analysis.white.phase(GamePhase.ENDGAME)?.phase)
    }

    private fun review(index: Int, phase: GamePhase, loss: Int) = MoveReview(
        stepIndex = index,
        mover = Color.WHITE,
        quality = MoveQuality.GOOD,
        lossCp = loss,
        wasBestMove = false,
        phase = phase
    )
}
