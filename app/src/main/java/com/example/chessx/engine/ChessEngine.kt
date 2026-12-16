package com.example.chessx.engine

import com.example.chessx.chess.Move
import com.example.chessx.chess.MoveGenerator
import com.example.chessx.chess.PieceType
import com.example.chessx.chess.Position
import kotlin.math.abs

/**
 * The result of analysing one position.
 *
 * [scoreCp] is in centipawns from White's point of view, so a positive value
 * always means White is better. Forced mates use scores near +-100000 and
 * [mateIn] tells how many moves (not half-moves) until mate.
 *
 * [moveScores] holds the score of each move that was passed to
 * [Searcher.analyse] as an "extra move", from the point of view of the side to
 * move. Comparing the best score with a move's own score from the same search
 * avoids horizon effects that would otherwise make a good move look bad.
 */
data class EngineEvaluation(
    val scoreCp: Int,
    val mateIn: Int?,
    val bestMove: Move?,
    val depth: Int,
    val moveScores: Map<Move, Int> = emptyMap()
)

/**
 * A small negamax searcher with alpha-beta pruning, iterative deepening,
 * simple move ordering and a capture-only quiescence search.
 *
 * It is deliberately limited in strength: it is meant for quick local
 * game review, not for engine-vs-engine play. One instance analyses one
 * position, then can be thrown away; call [cancel] to stop early from
 * another thread.
 *
 * When the bundled Stockfish binary cannot run on a device, the game review
 * falls back to this engine.
 */
class Searcher(
    private val maxDepth: Int = 3,
    private val timeLimitMs: Long = 800
) : AnalysisEngine {
    companion object {
        /** Scores above this are treated as forced mate. */
        const val MATE_SCORE = com.example.chessx.engine.MATE_SCORE
        private const val INFINITY = 1_000_000
        private const val QUIESCENCE_MAX_DEPTH = 4
    }

    override val name: String = "ChessX engine"

    @Volatile
    private var cancelled = false
    private var deadlineNanos = Long.MAX_VALUE
    private var nodes = 0L

    /** Asks the search to stop at the next safe point. */
    fun cancel() {
        cancelled = true
    }

    /**
     * Searches [position] and returns the best move and score.
     *
     * [extraMoves] are additional legal moves whose score is measured in the
     * same search, at the same depth. A game review uses this to compare the
     * move that was played with the move the engine preferred, without the
     * two searches looking at different numbers of moves ahead.
     *
     * When time runs out or [cancel] is called, the result of the last fully
     * completed depth is returned.
     */
    override fun analyse(position: Position, extraMoves: List<Move>): EngineEvaluation {
        nodes = 0
        cancelled = false
        deadlineNanos = if (timeLimitMs <= 0) {
            Long.MAX_VALUE
        } else {
            System.nanoTime() + timeLimitMs * 1_000_000
        }

        val rootMoves = MoveGenerator.legalMoves(position)
        if (rootMoves.isEmpty()) {
            // Checkmate or stalemate: there is nothing to search.
            val sideScore = if (MoveGenerator.isInCheck(position)) -MATE_SCORE else 0
            return whiteEvaluation(position, sideScore, bestMove = null, depth = 0)
        }

        var bestScore = 0
        var bestMove: Move? = null
        var completedDepth = 0
        val moveScores = LinkedHashMap<Move, Int>()

        try {
            for (depth in 1..maxDepth) {
                val (score, move) = searchRoot(position, rootMoves, depth)
                bestScore = score
                bestMove = move
                completedDepth = depth
                if (abs(score) > MATE_SCORE - 1000) break // a forced mate was found
                if (timedOut()) break
            }

            // Score the requested moves in the same search and at the same depth.
            if (completedDepth > 0) {
                for (move in extraMoves) {
                    if (cancelled || timedOut()) break
                    moveScores[move] = -negamax(
                        position.apply(move),
                        completedDepth - 1,
                        -INFINITY,
                        INFINITY,
                        1
                    )
                }
            }
        } catch (stop: SearchCancelled) {
            // Return whatever the last completed depth produced.
        }

        return whiteEvaluation(position, bestScore, bestMove, completedDepth, moveScores)
    }

    private fun searchRoot(
        position: Position,
        moves: List<Move>,
        depth: Int
    ): Pair<Int, Move?> {
        var alpha = -INFINITY
        var bestScore = -INFINITY
        var bestMove: Move? = moves.first()

        for (move in orderMoves(position, moves)) {
            val score = -negamax(position.apply(move), depth - 1, -INFINITY, -alpha, 1)
            if (score > bestScore) {
                bestScore = score
                bestMove = move
            }
            if (score > alpha) alpha = score
        }
        return bestScore to bestMove
    }

    private fun negamax(
        position: Position,
        depth: Int,
        alphaIn: Int,
        beta: Int,
        ply: Int
    ): Int {
        checkForStop()
        if (depth <= 0) return quiescence(position, alphaIn, beta, ply, 0)

        val moves = orderMoves(position, MoveGenerator.legalMoves(position))
        if (moves.isEmpty()) {
            return if (MoveGenerator.isInCheck(position)) -MATE_SCORE + ply else 0
        }

        var alpha = alphaIn
        for (move in moves) {
            val score = -negamax(position.apply(move), depth - 1, -beta, -alpha, ply + 1)
            if (score >= beta) return beta
            if (score > alpha) alpha = score
        }
        return alpha
    }

    /**
     * At the horizon of the main search, keep looking at captures and
     * promotions so the engine does not stop in the middle of a trade.
     */
    private fun quiescence(
        position: Position,
        alphaIn: Int,
        beta: Int,
        ply: Int,
        quiescenceDepth: Int
    ): Int {
        checkForStop()
        val standPat = Evaluator.evaluateForSideToMove(position)
        if (quiescenceDepth >= QUIESCENCE_MAX_DEPTH) return standPat
        if (standPat >= beta) return beta

        var alpha = maxOf(alphaIn, standPat)
        val tacticalMoves = MoveGenerator.legalMoves(position)
            .filter { it.isTactical(position) }
            .sortedByDescending { moveOrderScore(position, it) }

        for (move in tacticalMoves) {
            val score = -quiescence(
                position.apply(move), -beta, -alpha, ply + 1, quiescenceDepth + 1
            )
            if (score >= beta) return beta
            if (score > alpha) alpha = score
        }
        return alpha
    }

    // ------------------------------------------------------------------
    // Move ordering and stopping
    // ------------------------------------------------------------------

    private fun orderMoves(position: Position, moves: List<Move>): List<Move> =
        moves.sortedByDescending { moveOrderScore(position, it) }

    /** Most Valuable Victim - Least Valuable Attacker, plus promotions. */
    private fun moveOrderScore(position: Position, move: Move): Int {
        var score = 0
        val victim = position.pieceAt(move.to)
        if (victim != null) {
            val attacker = position.pieceAt(move.from)
            score += 10 * Evaluator.pieceValue(victim.type) -
                (attacker?.let { Evaluator.pieceValue(it.type) } ?: 0)
        }
        if (move.isEnPassant) {
            score += 10 * Evaluator.pieceValue(PieceType.PAWN) - Evaluator.pieceValue(PieceType.PAWN)
        }
        if (move.isCastling) score += 50
        if (move.promotion != null) score += Evaluator.pieceValue(move.promotion)
        return score
    }

    private fun Move.isTactical(position: Position): Boolean =
        promotion != null || isEnPassant || position.pieceAt(to) != null

    private fun checkForStop() {
        nodes++
        if (nodes == 1L || (nodes and 255L) == 0L) {
            if (cancelled || System.nanoTime() >= deadlineNanos) throw SearchCancelled()
        }
    }

    private fun timedOut(): Boolean = System.nanoTime() >= deadlineNanos

    /** Internal control-flow exception; never escapes [analyse]. */
    private class SearchCancelled : RuntimeException()
}
