package com.example.chessx.engine

import com.example.chessx.chess.Color
import com.example.chessx.chess.GameStep
import com.example.chessx.chess.Move
import com.example.chessx.chess.MoveGenerator
import com.example.chessx.chess.Position
import com.example.chessx.chess.San
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Checks the game review: move labels, player reports and cancellation. */
class GameAnalyzerTest {

    private val fastConfig = AnalysisConfig(depth = 2, timePerMoveMs = 0)

    /** Builds a timeline from a FEN start position plus a list of SAN moves. */
    private fun timeline(fen: String, vararg sans: String): List<GameStep> {
        var position = Position.fromFen(fen) ?: error("bad FEN: $fen")
        val steps = mutableListOf(GameStep(move = null, san = null, position = position))
        for (sanText in sans) {
            val move = San.parse(position, sanText) ?: error("illegal test move: $sanText")
            val next = position.apply(move)
            steps += GameStep(move = move, san = San.toSan(position, move), position = next)
            position = next
        }
        return steps
    }

    @Test
    fun flagsAQueenHangingAsABlunder() {
        // White queen d1, black rook d8. Qd3 simply loses the queen to Rxd3.
        val steps = timeline("3rk3/8/8/8/8/8/8/3QK3 w - - 0 1", "Qd3")
        val analysis = GameAnalyzer.analyze(steps, fastConfig)
        assertNotNull(analysis)

        val review = analysis!!.reviewAt(1)
        assertNotNull(review)
        assertEquals(MoveQuality.BLUNDER, review!!.quality)
        assertTrue("losing a queen costs a lot", review.lossCp >= MoveClassifier.BLUNDER_LOSS)
        assertEquals(Color.WHITE, review.mover)
        assertEquals(1, analysis.white.count(MoveQuality.BLUNDER))
        assertEquals(1, analysis.white.moveCount)
        assertEquals(0, analysis.black.moveCount)
        assertEquals(100, analysis.black.accuracyPercent)
    }

    @Test
    fun recognisesTheEngineBestMove() {
        val steps = timeline("4k3/8/8/3q4/8/8/8/3QK3 w - - 0 1", "Qxd5")
        val analysis = GameAnalyzer.analyze(steps, fastConfig)!!

        assertEquals("Qxd5", analysis.positions[0].bestSan)
        val review = analysis.reviewAt(1)!!
        assertEquals(MoveQuality.BEST, review.quality)
        assertTrue(review.lossCp <= 15)
        assertTrue(review.wasBestMove)
    }

    @Test
    fun labelsAMatingMoveAsBest() {
        val steps = timeline("6k1/5ppp/8/8/8/8/5PPP/R5K1 w - - 0 1", "Ra8#")
        val analysis = GameAnalyzer.analyze(
            steps,
            AnalysisConfig(depth = 3, timePerMoveMs = 0)
        )!!

        assertEquals(1, analysis.positions[0].mateIn)
        assertEquals(MoveQuality.BEST, analysis.reviewAt(1)!!.quality)
        assertTrue(analysis.positions[1].scoreCp > Searcher.MATE_SCORE - 1000)
    }

    @Test
    fun countsLabelsPerPlayer() {
        val steps = timeline(
            "4k3/8/8/3q4/8/8/8/3QK3 w - - 0 1",
            "Qxd5",
            "Kf8"
        )
        val analysis = GameAnalyzer.analyze(steps, fastConfig)!!

        assertEquals(1, analysis.white.moveCount)
        assertEquals(1, analysis.black.moveCount)
        assertEquals(2, analysis.reviews.count { it != null })
        assertNull(analysis.reviewAt(0))
        assertEquals(3, analysis.positions.size)
    }

    @Test
    fun reportsProgressUpToTheEnd() {
        val steps = timeline("3rk3/8/8/8/8/8/8/3QK3 w - - 0 1", "Qd3")
        val progress = mutableListOf<Pair<Int, Int>>()

        GameAnalyzer.analyze(steps, fastConfig, onProgress = { done, total ->
            progress += done to total
        })

        assertEquals(listOf(1 to 2, 2 to 2), progress)
    }

    @Test
    fun reportsEachPositionAsSoonAsItIsSearched() {
        val steps = timeline("3rk3/8/8/8/8/8/8/3QK3 w - - 0 1", "Qd3")
        val seen = mutableListOf<Pair<Int, PositionAnalysis>>()

        val analysis = GameAnalyzer.analyze(
            steps,
            fastConfig,
            onPosition = { index, positionAnalysis -> seen += index to positionAnalysis }
        )!!

        assertEquals(listOf(0, 1), seen.map { it.first })
        assertEquals(analysis.positions, seen.map { it.second })
    }

    @Test
    fun stopsWhenCancelled() {
        val steps = timeline("3rk3/8/8/8/8/8/8/3QK3 w - - 0 1", "Qd3")
        var done = 0

        val analysis = GameAnalyzer.analyze(
            steps,
            fastConfig,
            isCancelled = { done >= 1 },
            onProgress = { _, _ -> done++ }
        )

        assertNull(analysis)
        assertEquals(1, done)
    }

    @Test
    fun emptyTimelineIsRejected() {
        assertNull(GameAnalyzer.analyze(emptyList(), fastConfig))
    }

    @Test
    fun accuracyFallsWithBiggerLosses() {
        assertEquals(100, GameAnalyzer.accuracyFrom(0))
        assertTrue(GameAnalyzer.accuracyFrom(50) in 80..84)
        assertTrue(GameAnalyzer.accuracyFrom(250) in 35..39)
        assertTrue(GameAnalyzer.accuracyFrom(2500) <= 1)
    }

    @Test
    fun sacrificeNeedsMaterialAndRecapture() {
        // The white knight takes a pawn on e5 and can be taken by the d6 pawn.
        val before = Position.fromFen("4k3/8/3p4/4p3/8/5N2/8/4K3 w - - 0 1")!!
        val move = San.parse(before, "Nxe5")!!
        val after = before.apply(move)

        val review = MoveClassifier.review(
            stepIndex = 1,
            mover = Color.WHITE,
            positionBefore = before,
            positionAfter = after,
            move = move,
            before = PositionAnalysis(scoreCp = 150, mateIn = null, bestMove = null, bestSan = null),
            after = PositionAnalysis(scoreCp = 100, mateIn = null, bestMove = null, bestSan = null)
        )

        assertEquals(MoveQuality.SACRIFICE, review.quality)
        assertEquals(50, review.lossCp)
    }

    @Test
    fun quietKnightMoveIsNotASacrifice() {
        val before = Position.fromFen("4k3/8/8/4p3/8/5N2/8/4K3 w - - 0 1")!!
        val move = San.parse(before, "Nd2")!!
        val after = before.apply(move)

        val review = MoveClassifier.review(
            stepIndex = 1,
            mover = Color.WHITE,
            positionBefore = before,
            positionAfter = after,
            move = move,
            before = PositionAnalysis(scoreCp = 100, mateIn = null, bestMove = null, bestSan = null),
            after = PositionAnalysis(scoreCp = 95, mateIn = null, bestMove = null, bestSan = null)
        )

        assertTrue(review.quality != MoveQuality.SACRIFICE)
        assertEquals(5, review.lossCp)
    }

    @Test
    fun usesTheMoversPointOfViewForBlack() {
        val before = Position.fromFen("4k3/8/8/8/8/8/8/4K3 b - - 0 1")!!
        val move = San.parse(before, "Ke7")!!
        val after = before.apply(move)

        // Black was better (-100 for White), then blundered to +400 for White.
        val review = MoveClassifier.review(
            stepIndex = 1,
            mover = Color.BLACK,
            positionBefore = before,
            positionAfter = after,
            move = move,
            before = PositionAnalysis(scoreCp = -100, mateIn = null, bestMove = null, bestSan = null),
            after = PositionAnalysis(scoreCp = 400, mateIn = null, bestMove = null, bestSan = null)
        )

        assertEquals(500, review.lossCp)
        assertEquals(MoveQuality.BLUNDER, review.quality)
    }

    @Test
    fun comparesThePlayedMoveInsideTheSameSearch() {
        // The best move keeps +2.0. In that same search the played move scored
        // -3.0, so it really lost 5.0 pawns. The separate "after" score says
        // otherwise, but the same-search score must win.
        val before = Position.fromFen("3rk3/8/8/8/8/8/8/3QK3 w - - 0 1")!!
        val move = San.parse(before, "Qd3")!!
        val after = before.apply(move)

        val review = MoveClassifier.review(
            stepIndex = 1,
            mover = Color.WHITE,
            positionBefore = before,
            positionAfter = after,
            move = move,
            before = PositionAnalysis(
                scoreCp = 200,
                mateIn = null,
                bestMove = null,
                bestSan = null,
                moveScores = mapOf(move to -300)
            ),
            after = PositionAnalysis(scoreCp = 150, mateIn = null, bestMove = null, bestSan = null)
        )

        assertEquals(500, review.lossCp)
        assertEquals(MoveQuality.BLUNDER, review.quality)
    }

    @Test
    fun neverCallsTheEngineChoiceABlunder() {
        // Even when the search's numbers look terrible (a horizon effect), the
        // move the engine itself picked must never be reported as an error.
        val before = Position.fromFen("4k3/8/8/8/8/8/8/4K3 b - - 0 1")!!
        val move = San.parse(before, "Ke7")!!
        val after = before.apply(move)

        val review = MoveClassifier.review(
            stepIndex = 1,
            mover = Color.BLACK,
            positionBefore = before,
            positionAfter = after,
            move = move,
            before = PositionAnalysis(
                scoreCp = 0,
                mateIn = null,
                bestMove = move,
                bestSan = "Ke7",
                moveScores = mapOf(move to -100_000)
            ),
            after = PositionAnalysis(scoreCp = 100_000, mateIn = null, bestMove = null, bestSan = null)
        )

        assertEquals(MoveQuality.BEST, review.quality)
        assertTrue(review.wasBestMove)
    }

    @Test
    fun aDefendedPieceAttackedBySomethingMoreValuableIsNotASacrifice() {
        // Black knight g8 -> f6: the white queen on f3 attacks f6, but the g7
        // pawn defends it, so taking would lose the queen. Old logic called
        // this a sacrifice just because the square was attacked.
        val before = Position.fromFen("4k1n1/6p1/8/8/8/5Q2/8/4K3 b - - 0 1")!!
        val move = San.parse(before, "Nf6")!!
        val after = before.apply(move)

        val review = MoveClassifier.review(
            stepIndex = 1,
            mover = Color.BLACK,
            positionBefore = before,
            positionAfter = after,
            move = move,
            before = PositionAnalysis(100, null, null, null),
            after = PositionAnalysis(100, null, null, null)
        )

        assertTrue(review.quality != MoveQuality.SACRIFICE)
        assertEquals(MoveQuality.BEST, review.quality)
    }

    @Test
    fun doesNotBlameAMoveThatStaysWinning() {
        // +10.0 to +4.0: 600 cp given away, but White still wins comfortably.
        val before = Position.fromFen("4k3/8/8/8/8/8/8/4K2Q w - - 0 1")!!
        val move = San.parse(before, "Qh5")!!
        val after = before.apply(move)

        val review = MoveClassifier.review(
            stepIndex = 1,
            mover = Color.WHITE,
            positionBefore = before,
            positionAfter = after,
            move = move,
            before = PositionAnalysis(1000, null, null, null),
            after = PositionAnalysis(400, null, null, null)
        )

        assertEquals(600, review.lossCp)
        assertEquals(MoveQuality.GOOD, review.quality)
    }

    @Test
    fun stillBlamesAMoveThatThrowsAwayTheWin() {
        // +6.0 to -2.0: the same kind of score swing, but now the game is lost.
        val before = Position.fromFen("4k3/8/8/8/8/8/8/4K2Q w - - 0 1")!!
        val move = San.parse(before, "Qh5")!!
        val after = before.apply(move)

        val review = MoveClassifier.review(
            stepIndex = 1,
            mover = Color.WHITE,
            positionBefore = before,
            positionAfter = after,
            move = move,
            before = PositionAnalysis(600, null, null, null),
            after = PositionAnalysis(-200, null, null, null)
        )

        assertEquals(800, review.lossCp)
        assertEquals(MoveQuality.BLUNDER, review.quality)
    }

    @Test
    fun theEnginesOwnMoveIsStillABlunderWhenItAllowsMate() {
        // Sharp positions can fool a depth-limited search: it may pick a move
        // that walks into a forced mate as its "best". The review must not
        // trust that choice when the game was not lost before the move.
        val before = Position.fromFen("4k3/8/8/8/8/8/8/4K2Q w - - 0 1")!!
        val move = San.parse(before, "Qh5")!!
        val after = before.apply(move)

        val review = MoveClassifier.review(
            stepIndex = 1,
            mover = Color.WHITE,
            positionBefore = before,
            positionAfter = after,
            move = move,
            before = PositionAnalysis(120, null, bestMove = move, bestSan = "Qh5"),
            after = PositionAnalysis(-99_997, mateIn = -2, bestMove = null, bestSan = null)
        )

        assertTrue(review.wasBestMove)
        assertEquals(MoveQuality.BLUNDER, review.quality)
    }

    @Test
    fun anAlreadyLostPositionDoesNotBlameTheEnginesBestMove() {
        // Once mate is unavoidable, every move loses; calling the engine's own
        // choice a blunder would be noise.
        val before = Position.fromFen("4k3/8/8/8/8/8/8/4K2Q w - - 0 1")!!
        val move = San.parse(before, "Qh5")!!
        val after = before.apply(move)

        val review = MoveClassifier.review(
            stepIndex = 1,
            mover = Color.WHITE,
            positionBefore = before,
            positionAfter = after,
            move = move,
            before = PositionAnalysis(-99_995, mateIn = -3, bestMove = move, bestSan = "Qh5"),
            after = PositionAnalysis(-99_997, mateIn = -2, bestMove = null, bestSan = null)
        )

        assertTrue(review.wasBestMove)
        assertEquals(MoveQuality.BEST, review.quality)
    }

    @Test
    fun usesTheSuppliedEngineAndShowsItsName() {
        val steps = timeline("4k3/8/8/3q4/8/8/8/3QK3 w - - 0 1", "Qxd5")
        val fakeEngine = object : AnalysisEngine {
            override val name = "Test engine"
            var searches = 0

            override fun analyse(position: Position, extraMoves: List<Move>): EngineEvaluation {
                searches++
                return whiteEvaluation(
                    position = position,
                    sideScore = 0,
                    bestMove = MoveGenerator.legalMoves(position).first(),
                    depth = 7
                )
            }
        }

        val analysis = GameAnalyzer.analyze(steps, fastConfig, engine = fakeEngine)!!

        assertEquals("Test engine", analysis.engineName)
        assertEquals(2, fakeEngine.searches)
    }

    @Test
    fun usesTheBuiltInEngineNameByDefault() {
        val steps = timeline("3rk3/8/8/8/8/8/8/3QK3 w - - 0 1", "Qd3")

        val analysis = GameAnalyzer.analyze(steps, fastConfig)!!

        assertEquals("ChessX engine", analysis.engineName)
    }

    @Test
    fun tighterThresholdsTurnAnInaccuracyIntoAMistake() {
        // Same 120 cp loss, judged by the forgiving default thresholds and by
        // the stricter ones used for Stockfish.
        val before = Position.fromFen("4k3/8/8/8/8/8/8/4K2Q w - - 0 1")!!
        val move = San.parse(before, "Qh5")!!
        val after = before.apply(move)

        val forgiving = MoveClassifier.review(
            stepIndex = 1,
            mover = Color.WHITE,
            positionBefore = before,
            positionAfter = after,
            move = move,
            before = PositionAnalysis(0, null, null, null),
            after = PositionAnalysis(-120, null, null, null)
        )
        val strict = MoveClassifier.review(
            stepIndex = 1,
            mover = Color.WHITE,
            positionBefore = before,
            positionAfter = after,
            move = move,
            before = PositionAnalysis(0, null, null, null),
            after = PositionAnalysis(-120, null, null, null),
            thresholds = ReviewThresholds(
                inaccuracyLoss = 50,
                mistakeLoss = 100,
                blunderLoss = 250
            )
        )

        assertEquals(MoveQuality.INACCURACY, forgiving.quality)
        assertEquals(MoveQuality.MISTAKE, strict.quality)
        assertEquals(120, forgiving.lossCp)
    }

    @Test
    fun openingTheoryIsLabelledBookAndNotGraded() {
        val steps = timeline(Position.START_FEN, "e4", "e5", "Nf3", "Nc6", "Bc4")
        val book = OpeningBook.parse("C50\tItalian Game\te4 e5 Nf3 Nc6 Bc4")
        val analysis = GameAnalyzer.analyze(steps, fastConfig, book = book)!!

        for (index in 1..5) {
            assertEquals(MoveQuality.BOOK, analysis.reviewAt(index)!!.quality)
        }
        assertEquals("Italian Game", analysis.opening?.name)
        assertEquals("C50", analysis.opening?.eco)
        assertEquals(5, analysis.opening?.bookPlies)
        assertEquals(3, analysis.white.bookMoves)
        assertEquals(2, analysis.black.bookMoves)
        // Theory is not graded, so a book-only game is 100% accurate.
        assertEquals(100, analysis.white.accuracyPercent)
        assertEquals(0, analysis.white.averageLossCp)
    }

    @Test
    fun bookEndsAtTheFirstMoveOutsideTheory() {
        val steps = timeline(
            Position.START_FEN,
            "e4", "e5", "Nf3", "Nc6", "Bc4", "Bc5", "h3"
        )
        val book = OpeningBook.parse(
            "C50\tItalian Game: Giuoco Piano\te4 e5 Nf3 Nc6 Bc4 Bc5"
        )
        val analysis = GameAnalyzer.analyze(steps, fastConfig, book = book)!!

        assertEquals(6, analysis.opening?.bookPlies)
        assertEquals(MoveQuality.BOOK, analysis.reviewAt(6)!!.quality)
        assertTrue(
            "the move after the book must be graded normally",
            analysis.reviewAt(7)!!.quality != MoveQuality.BOOK
        )
    }

    @Test
    fun withoutABookNothingIsLabelledBook() {
        val steps = timeline(Position.START_FEN, "e4", "e5")
        val analysis = GameAnalyzer.analyze(steps, fastConfig)!!

        assertNull(analysis.opening)
        assertTrue(
            analysis.reviews.filterNotNull().none { it.quality == MoveQuality.BOOK }
        )
    }
}
