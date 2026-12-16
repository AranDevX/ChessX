package com.example.chessx.engine

import com.example.chessx.chess.Color
import com.example.chessx.chess.Move
import com.example.chessx.chess.Position

/** Scores at or beyond this many centipawns mean "forced mate". */
const val MATE_SCORE = 100_000

/**
 * Something that can judge a chess position.
 *
 * The app ships two implementations:
 *
 *  - [Searcher], a small negamax engine written in Kotlin, and
 *  - [UciEngine], which talks to the bundled Stockfish binary over the
 *    Universal Chess Interface (UCI).
 *
 * The game review only talks to this interface, so the two engines can be
 * swapped without touching the review logic or the UI.
 */
interface AnalysisEngine : AutoCloseable {

    /** Shown in the review summary, e.g. "Stockfish 19". */
    val name: String

    /**
     * Returns the best move and the score of [position].
     *
     * [extraMoves] are optional moves whose score should be measured in the
     * same search. [Searcher] supports this and uses it for a fair move review.
     * A UCI engine cannot score arbitrary moves inside one search, so
     * [UciEngine] ignores the list; the review then compares the score before
     * and after the move instead.
     */
    fun analyse(position: Position, extraMoves: List<Move> = emptyList()): EngineEvaluation

    /** Releases resources such as a helper process. Default: nothing to do. */
    override fun close() {}
}

/**
 * Converts a score from the side-to-move's point of view (the way engines and
 * negamax report it) into the White's-point-of-view value used everywhere else
 * in the review code.
 */
internal fun whiteEvaluation(
    position: Position,
    sideScore: Int,
    bestMove: Move?,
    depth: Int,
    moveScores: Map<Move, Int> = emptyMap()
): EngineEvaluation {
    val whiteScore = if (position.sideToMove == Color.WHITE) sideScore else -sideScore
    val mateIn = when {
        whiteScore >= MATE_SCORE - 1000 ->
            (MATE_SCORE - whiteScore + 1) / 2 // White forces mate
        whiteScore <= -MATE_SCORE + 1000 ->
            -((MATE_SCORE + whiteScore + 1) / 2) // Black forces mate
        else -> null
    }
    return EngineEvaluation(
        scoreCp = whiteScore,
        mateIn = mateIn,
        bestMove = bestMove,
        depth = depth,
        moveScores = moveScores
    )
}
