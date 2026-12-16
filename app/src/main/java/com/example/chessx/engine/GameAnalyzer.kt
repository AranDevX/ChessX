package com.example.chessx.engine

import com.example.chessx.chess.Color
import com.example.chessx.chess.GameStatus
import com.example.chessx.chess.GameStep
import com.example.chessx.chess.Move
import com.example.chessx.chess.MoveGenerator
import com.example.chessx.chess.PieceType
import com.example.chessx.chess.Position
import com.example.chessx.chess.San
import com.example.chessx.chess.status
import kotlin.math.exp
import kotlin.math.roundToInt

/**
 * How good a move was, judged by comparing the evaluation before and after it.
 * These are our own labels, not taken from any other app.
 */
enum class MoveQuality(val title: String) {
    BEST("Best"),
    GOOD("Good"),
    INACCURACY("Inaccuracy"),
    MISTAKE("Mistake"),
    BLUNDER("Blunder"),
    SACRIFICE("Sacrifice"),

    /**
     * A move that is still inside known opening theory. It is not the player's
     * own idea, so it is never labelled a mistake and is left out of accuracy.
     */
    BOOK("Book")
}

/** What the engine thinks about one position. Scores are from White's view. */
data class PositionAnalysis(
    val scoreCp: Int,
    val mateIn: Int?,
    val bestMove: Move?,
    val bestSan: String?,
    /**
     * Scores of the moves that were measured in the same search (White's view).
     * Used to judge the played move fairly: it is compared with the best move
     * inside one search instead of across two searches of different depths.
     */
    val moveScores: Map<Move, Int> = emptyMap()
)

/** The verdict on the move that leads to step [stepIndex]. */
data class MoveReview(
    val stepIndex: Int,
    val mover: Color,
    val quality: MoveQuality,
    /** Centipawns the mover gave up compared with the engine's best move. */
    val lossCp: Int,
    val wasBestMove: Boolean,
    /** Opening, middlegame or endgame, decided by [GamePhases]. */
    val phase: GamePhase = GamePhase.MIDDLEGAME
)

/** The named opening a game reached, plus how much of it was theory. */
data class OpeningSummary(
    val eco: String,
    val name: String,
    /** Number of opening moves (plies) that are still theory. */
    val bookPlies: Int
)

/** A summary of one player's moves. */
data class PlayerReport(
    val moveCount: Int,
    val accuracyPercent: Int,
    val averageLossCp: Int,
    val counts: Map<MoveQuality, Int>,
    /** How many of this player's moves were not graded because they are theory. */
    val bookMoves: Int = 0,
    /** Accuracy split by phase; empty phases are omitted. */
    val phases: List<PhaseAccuracy> = emptyList()
) {
    fun count(quality: MoveQuality): Int = counts[quality] ?: 0

    fun phase(phase: GamePhase): PhaseAccuracy? = phases.firstOrNull { it.phase == phase }
}

/** Everything the review screen needs to show badges and a summary. */
data class GameAnalysis(
    /** One entry per step of the analysed timeline. */
    val positions: List<PositionAnalysis>,
    /** One entry per step; index 0 has no move, so it is null. */
    val reviews: List<MoveReview?>,
    val white: PlayerReport,
    val black: PlayerReport,
    /** Which engine produced the review, e.g. "Stockfish 19". */
    val engineName: String = "ChessX engine",
    /** The opening recognised from the played moves, or null if none matched. */
    val opening: OpeningSummary? = null
) {
    fun reviewAt(index: Int): MoveReview? = reviews.getOrNull(index)
}

/**
 * Centipawn losses at which a move changes label.
 *
 * They are configurable because a strong engine's scores are much steadier
 * than a shallow search's. Stockfish can be judged more strictly than our own
 * small searcher without producing phantom errors.
 */
data class ReviewThresholds(
    val inaccuracyLoss: Int = MoveClassifier.INACCURACY_LOSS,
    val mistakeLoss: Int = MoveClassifier.MISTAKE_LOSS,
    val blunderLoss: Int = MoveClassifier.BLUNDER_LOSS,
    val sacrificeMaterial: Int = MoveClassifier.SACRIFICE_MATERIAL,
    val sacrificeMaxLoss: Int = MoveClassifier.SACRIFICE_MAX_LOSS
)

/** How hard the engine works on each position. */
data class AnalysisConfig(
    val depth: Int = 4,
    val timePerMoveMs: Long = 600L,
    /** Losses above this are capped when averaging, so one mate miss cannot ruin accuracy. */
    val maxLossForStats: Int = 500,
    val thresholds: ReviewThresholds = ReviewThresholds()
)

/**
 * Turns a played game into per-move labels and player summaries.
 *
 * For every position in the game the searcher is asked for the best move and
 * the score. The difference between the score before and after a move is the
 * centipawn loss: small means the move was as good as the best one, large means
 * material or a winning attack was given away.
 */
object GameAnalyzer {

    /**
     * Analyses every position of [steps].
     *
     * Runs on the calling thread (use a background dispatcher from the UI) and
     * checks [isCancelled] between positions, so it stops quickly when the user
     * leaves the screen. Returns null when the work was cancelled.
     *
     * [engine] lets the caller supply Stockfish (or a fake engine in tests).
     * When it is null a [Searcher] with the depth and time from [config] is
     * created instead. The caller owns [engine] and must close it; the
     * internally created searcher needs no cleanup.
     *
     * [onPosition] is called as soon as each position has been searched, so the
     * UI can already show the evaluation and best move for that position while
     * the rest of the game is still being reviewed. The final [GameAnalysis] is
     * only returned once every position is done.
     *
     * [book] recognises opening theory. Moves inside it are labelled
     * [MoveQuality.BOOK] and left out of the accuracy numbers, because copying
     * a known opening is not a decision the player should be graded on.
     */
    fun analyze(
        steps: List<GameStep>,
        config: AnalysisConfig = AnalysisConfig(),
        engine: AnalysisEngine? = null,
        isCancelled: () -> Boolean = { false },
        onProgress: (done: Int, total: Int) -> Unit = { _, _ -> },
        onPosition: (index: Int, analysis: PositionAnalysis) -> Unit = { _, _ -> },
        book: OpeningBook? = null
    ): GameAnalysis? {
        if (steps.isEmpty()) return null

        // The played moves in SAN, up to the first one without notation.
        val sanMoves = steps.asSequence()
            .drop(1)
            .takeWhile { it.san != null }
            .map { it.san!! }
            .toList()
        val bookPlies = book?.bookLength(sanMoves) ?: 0
        val openingEntry = book?.lineFor(sanMoves)
        // The opening phase runs as long as the game followed theory, so the
        // phase split uses the same boundary as the Book labels.
        val openingPlies = GamePhases.openingPlies(bookPlies)

        val activeEngine = engine
            ?: Searcher(maxDepth = config.depth, timeLimitMs = config.timePerMoveMs)
        val positions = ArrayList<PositionAnalysis>(steps.size)

        for ((index, step) in steps.withIndex()) {
            if (isCancelled()) return null
            // Also measure the move that was actually played from this position,
            // so the review can compare it with the best move at the same depth.
            val played = steps.getOrNull(index + 1)?.move
            val positionAnalysis = analysePosition(
                position = step.position,
                engine = activeEngine,
                extraMoves = if (played != null) listOf(played) else emptyList()
            )
            positions += positionAnalysis
            onPosition(index, positionAnalysis)
            onProgress(index + 1, steps.size)
        }

        val reviews = ArrayList<MoveReview?>(steps.size)
        reviews += null // step 0 is the starting position

        for (index in 1 until steps.size) {
            val step = steps[index]
            val move = step.move
            if (move == null) {
                reviews += null
                continue
            }
            val before = steps[index - 1].position
            val review = MoveClassifier.review(
                stepIndex = index,
                mover = before.sideToMove,
                positionBefore = before,
                positionAfter = step.position,
                move = move,
                before = positions[index - 1],
                after = positions[index],
                thresholds = config.thresholds
            )
            // Opening theory is not judged: the player is following a known
            // line, and an engine at a fixed depth can easily disagree with it.
            val graded = if (index <= bookPlies) {
                review.copy(quality = MoveQuality.BOOK, lossCp = 0)
            } else {
                review
            }
            reviews += graded.copy(
                phase = GamePhases.phaseOf(index, before, openingPlies)
            )
        }

        val realReviews = reviews.filterNotNull()
        return GameAnalysis(
            positions = positions,
            reviews = reviews,
            white = buildReport(realReviews, Color.WHITE, config.maxLossForStats),
            black = buildReport(realReviews, Color.BLACK, config.maxLossForStats),
            engineName = activeEngine.name,
            opening = openingEntry?.let {
                OpeningSummary(eco = it.eco, name = it.name, bookPlies = bookPlies)
            }
        )
    }

    /**
     * Searches one position. If the search ran out of time before finishing
     * even its first depth, fall back to the static evaluation so the rest of
     * the review still works.
     */
    private fun analysePosition(
        position: Position,
        engine: AnalysisEngine,
        extraMoves: List<Move>
    ): PositionAnalysis {
        val evaluation = engine.analyse(position, extraMoves)
        val hasMoves = MoveGenerator.legalMoves(position).isNotEmpty()
        if (evaluation.bestMove == null && hasMoves) {
            return PositionAnalysis(
                scoreCp = Evaluator.evaluate(position),
                mateIn = null,
                bestMove = null,
                bestSan = null
            )
        }
        // The searcher reports move scores from the mover's point of view;
        // store them from White's point of view like every other score here.
        val whiteToMove = position.sideToMove == Color.WHITE
        val whiteMoveScores = evaluation.moveScores.mapValues { (_, score) ->
            if (whiteToMove) score else -score
        }
        return PositionAnalysis(
            scoreCp = evaluation.scoreCp,
            mateIn = evaluation.mateIn,
            bestMove = evaluation.bestMove,
            bestSan = evaluation.bestMove?.let { San.toSan(position, it) },
            moveScores = whiteMoveScores
        )
    }

    /** Accuracy is 100% for a perfect average loss and falls off smoothly. */
    fun accuracyFrom(avgLossCp: Int): Int =
        (100.0 * exp(-avgLossCp / 250.0)).roundToInt().coerceIn(0, 100)

    private fun buildReport(
        reviews: List<MoveReview>,
        color: Color,
        maxLossForStats: Int
    ): PlayerReport {
        val mine = reviews.filter { it.mover == color }
        val counts = mine.groupingBy { it.quality }.eachCount()
        // Book moves are shown in the list but never count against accuracy.
        val graded = mine.filter { it.quality != MoveQuality.BOOK }
        val bookMoves = mine.size - graded.size
        val phases = GamePhases.reportFor(graded, maxLossForStats) { accuracyFrom(it) }
        if (graded.isEmpty()) {
            return PlayerReport(
                moveCount = mine.size,
                accuracyPercent = 100,
                averageLossCp = 0,
                counts = counts,
                bookMoves = bookMoves,
                phases = phases
            )
        }
        val averageLoss = graded.sumOf { it.lossCp.coerceAtMost(maxLossForStats) } / graded.size
        return PlayerReport(
            moveCount = mine.size,
            accuracyPercent = accuracyFrom(averageLoss),
            averageLossCp = averageLoss,
            counts = counts,
            bookMoves = bookMoves,
            phases = phases
        )
    }
}

/**
 * Decides the label for one played move.
 *
 * The default thresholds are ours. They are generous enough that a shallow
 * search does not cry "blunder" over tiny evaluation noise, while a dropped
 * piece or a missed mate is always reported. A stronger engine can pass
 * tighter values through [ReviewThresholds].
 */
object MoveClassifier {

    /** Default centipawn loss from which a move counts as an inaccuracy. */
    const val INACCURACY_LOSS = 80

    /**
     * A move that leaves the mover at least this far ahead is never labelled
     * worse than "Good", however much of the advantage it gave away. Losing
     * 5 pawns from +10 to +5 is not the same mistake as losing 5 pawns from
     * equal to -5: the game is still clearly won, and a review should not cry
     * "blunder" for it. Two pawns is the usual "clearly better" boundary.
     */
    const val STILL_CLEARLY_BETTER_CP = 200

    /** Default centipawn loss from which a move counts as a mistake. */
    const val MISTAKE_LOSS = 200

    /**
     * Default centipawn loss from which a move counts as a blunder.
     *
     * Set high on purpose: a light search can misjudge sharp sacrifices, and
     * calling the engine's own line a blunder would be worse than being a
     * little conservative.
     */
    const val BLUNDER_LOSS = 400

    /** Material (in centipawns) a move must offer for it to be called a sacrifice. */
    const val SACRIFICE_MATERIAL = 200

    /** A sacrifice must still keep the position roughly equal to earn the label. */
    const val SACRIFICE_MAX_LOSS = 90

    fun review(
        stepIndex: Int,
        mover: Color,
        positionBefore: Position,
        positionAfter: Position,
        move: Move,
        before: PositionAnalysis,
        after: PositionAnalysis,
        thresholds: ReviewThresholds = ReviewThresholds()
    ): MoveReview {
        val moverIsWhite = mover == Color.WHITE

        // Scores are stored from White's view; turn them round for the mover.
        fun fromMoverView(whiteScore: Int) = if (moverIsWhite) whiteScore else -whiteScore

        val best = fromMoverView(before.scoreCp)
        val playedScore = before.moveScores[move]?.let { fromMoverView(it) }
        // The score after the move, seen by the player who made it. When the
        // same-search score is available it is preferred; otherwise the score
        // of the position after the move is used.
        val scoreAfterMove = playedScore ?: fromMoverView(after.scoreCp)
        val loss = (best - scoreAfterMove).coerceAtLeast(0)

        val wasBest = before.bestMove != null && before.bestMove == move
        val deliversMate = positionAfter.status() == GameStatus.CHECKMATE
        val stillClearlyBetter = scoreAfterMove >= STILL_CLEARLY_BETTER_CP
        // True when the move walks into a forced mate. The depth-limited search
        // sometimes picks such a move as its "best" in a sharp position, so this
        // check must come before the usual "trust the engine's own choice" rule.
        val mateAgainstMover = after.mateIn?.let { if (moverIsWhite) it < 0 else it > 0 } ?: false
        val alreadyBeingMated = before.mateIn?.let { if (moverIsWhite) it < 0 else it > 0 } ?: false
        val sacrifice = offersMaterial(
            positionBefore = positionBefore,
            positionAfter = positionAfter,
            move = move,
            sacrificeMaterial = thresholds.sacrificeMaterial
        ) && loss <= thresholds.sacrificeMaxLoss

        val quality = when {
            // A move that delivers checkmate is always the best move.
            deliversMate -> MoveQuality.BEST
            // Walking into a forced mate is a blunder even when the depth-limited
            // search picked that move as its own best choice.
            mateAgainstMover && !alreadyBeingMated -> MoveQuality.BLUNDER
            // Otherwise never blame the player for the move the engine itself picked.
            wasBest && sacrifice -> MoveQuality.SACRIFICE
            wasBest -> MoveQuality.BEST
            sacrifice -> MoveQuality.SACRIFICE
            stillClearlyBetter && loss >= thresholds.inaccuracyLoss -> MoveQuality.GOOD
            loss >= thresholds.blunderLoss -> MoveQuality.BLUNDER
            loss >= thresholds.mistakeLoss -> MoveQuality.MISTAKE
            loss >= thresholds.inaccuracyLoss -> MoveQuality.INACCURACY
            loss <= 15 -> MoveQuality.BEST
            else -> MoveQuality.GOOD
        }

        return MoveReview(
            stepIndex = stepIndex,
            mover = mover,
            quality = quality,
            lossCp = loss,
            wasBestMove = wasBest
        )
    }

    /**
     * True when the move really offers material: the moved piece is worth
     * clearly more than what it captured, the opponent can take it, and taking
     * it either wins material outright (the piece is undefended) or trades a
     * cheaper attacker for it. A queen developing into a defended square is
     * therefore not called a sacrifice.
     */
    private fun offersMaterial(
        positionBefore: Position,
        positionAfter: Position,
        move: Move,
        sacrificeMaterial: Int
    ): Boolean {
        val moved = positionBefore.pieceAt(move.from) ?: return false
        val materialGap = Evaluator.pieceValue(moved.type) - capturedValue(positionBefore, move)
        if (materialGap < sacrificeMaterial) return false

        // The opponent must be able to capture the piece now.
        if (!MoveGenerator.isSquareAttacked(positionAfter, move.to, moved.color.opponent)) {
            return false
        }

        // An undefended piece is hanging: that is the clear sacrifice case.
        val defended = MoveGenerator.isSquareAttacked(positionAfter, move.to, moved.color)
        if (!defended) return true

        // If it is defended, the capture must still be profitable, which means
        // the opponent's cheapest attacker is worth less than our piece. Only
        // legal captures are considered, so a pinned attacker does not count.
        val movedValue = Evaluator.pieceValue(moved.type)
        val cheapestAttacker = MoveGenerator.legalMoves(positionAfter)
            .filter { it.to == move.to }
            .mapNotNull { positionAfter.pieceAt(it.from) }
            .minOfOrNull { Evaluator.pieceValue(it.type) }
        return cheapestAttacker != null && cheapestAttacker < movedValue
    }

    /** Value of the piece that [move] captures, in centipawns. */
    private fun capturedValue(position: Position, move: Move): Int = when {
        position.pieceAt(move.to) != null -> Evaluator.pieceValue(position.pieceAt(move.to)!!.type)
        move.isEnPassant -> Evaluator.pieceValue(PieceType.PAWN)
        else -> 0
    }
}
