package com.example.chessx.engine

import com.example.chessx.chess.Color
import com.example.chessx.chess.PieceType
import com.example.chessx.chess.Position
import com.example.chessx.chess.Squares

/**
 * A small, original evaluation function: material values plus piece-square
 * tables that reward active, well-placed pieces.
 *
 * All scores are in centipawns from White's point of view:
 * positive means White is better, negative means Black is better.
 */
object Evaluator {

    /** Rough material value of each piece in centipawns. */
    fun pieceValue(type: PieceType): Int = when (type) {
        PieceType.PAWN -> 100
        PieceType.KNIGHT -> 320
        PieceType.BISHOP -> 330
        PieceType.ROOK -> 500
        PieceType.QUEEN -> 900
        PieceType.KING -> 0
    }

    /**
     * Piece-square tables are written the way the board looks: the first row
     * is rank 8, the last row is rank 1, and columns are files a..h.
     * A white piece reads its table with the rank flipped; a black piece reads
     * the table directly, which mirrors the table for the second player.
     */
    private fun tableValue(table: IntArray, square: Int, color: Color): Int =
        if (color == Color.WHITE) {
            table[(7 - Squares.rank(square)) * 8 + Squares.file(square)]
        } else {
            table[square]
        }

    private val PAWN_TABLE = intArrayOf(
        0, 0, 0, 0, 0, 0, 0, 0,
        50, 50, 50, 50, 50, 50, 50, 50,
        10, 10, 20, 30, 30, 20, 10, 10,
        5, 5, 10, 25, 25, 10, 5, 5,
        0, 0, 0, 20, 20, 0, 0, 0,
        5, -5, -10, 0, 0, -10, -5, 5,
        5, 10, 10, -20, -20, 10, 10, 5,
        0, 0, 0, 0, 0, 0, 0, 0
    )

    private val KNIGHT_TABLE = intArrayOf(
        -50, -40, -30, -30, -30, -30, -40, -50,
        -40, -20, 0, 0, 0, 0, -20, -40,
        -30, 0, 10, 15, 15, 10, 0, -30,
        -30, 5, 15, 20, 20, 15, 5, -30,
        -30, 0, 15, 20, 20, 15, 0, -30,
        -30, 5, 10, 15, 15, 10, 5, -30,
        -40, -20, 0, 5, 5, 0, -20, -40,
        -50, -40, -30, -30, -30, -30, -40, -50
    )

    private val BISHOP_TABLE = intArrayOf(
        -20, -10, -10, -10, -10, -10, -10, -20,
        -10, 0, 0, 0, 0, 0, 0, -10,
        -10, 0, 5, 10, 10, 5, 0, -10,
        -10, 5, 5, 10, 10, 5, 5, -10,
        -10, 0, 10, 10, 10, 10, 0, -10,
        -10, 10, 10, 10, 10, 10, 10, -10,
        -10, 5, 0, 0, 0, 0, 5, -10,
        -20, -10, -10, -10, -10, -10, -10, -20
    )

    private val ROOK_TABLE = intArrayOf(
        0, 0, 0, 0, 0, 0, 0, 0,
        5, 10, 10, 10, 10, 10, 10, 5,
        -5, 0, 0, 0, 0, 0, 0, -5,
        -5, 0, 0, 0, 0, 0, 0, -5,
        -5, 0, 0, 0, 0, 0, 0, -5,
        -5, 0, 0, 0, 0, 0, 0, -5,
        -5, 0, 0, 0, 0, 0, 0, -5,
        0, 0, 0, 5, 5, 0, 0, 0
    )

    private val QUEEN_TABLE = intArrayOf(
        -20, -10, -10, -5, -5, -10, -10, -20,
        -10, 0, 0, 0, 0, 0, 0, -10,
        -10, 0, 5, 5, 5, 5, 0, -10,
        -5, 0, 5, 5, 5, 5, 0, -5,
        0, 0, 5, 5, 5, 5, 0, -5,
        -10, 5, 5, 5, 5, 5, 0, -10,
        -10, 0, 5, 0, 0, 0, 0, -10,
        -20, -10, -10, -5, -5, -10, -10, -20
    )

    private val KING_MIDDLE_TABLE = intArrayOf(
        -30, -40, -40, -50, -50, -40, -40, -30,
        -30, -40, -40, -50, -50, -40, -40, -30,
        -30, -40, -40, -50, -50, -40, -40, -30,
        -30, -40, -40, -50, -50, -40, -40, -30,
        -20, -30, -30, -40, -40, -30, -30, -20,
        -10, -20, -20, -20, -20, -20, -20, -10,
        20, 20, 0, 0, 0, 0, 20, 20,
        20, 30, 10, 0, 0, 10, 30, 20
    )

    private val KING_ENDGAME_TABLE = intArrayOf(
        -50, -40, -30, -20, -20, -30, -40, -50,
        -30, -20, -10, 0, 0, -10, -20, -30,
        -30, -10, 20, 30, 30, 20, -10, -30,
        -30, -10, 30, 40, 40, 30, -10, -30,
        -30, -10, 30, 40, 40, 30, -10, -30,
        -30, -10, 20, 30, 30, 20, -10, -30,
        -30, -30, 0, 0, 0, 0, -30, -30,
        -50, -30, -30, -30, -30, -30, -30, -50
    )

    /** A modest bonus for owning both bishops. */
    private const val BISHOP_PAIR_BONUS = 30

    /** Below this much non-pawn material the king is encouraged to become active. */
    private const val ENDGAME_MATERIAL = 1300

    /** Static evaluation of [position], in centipawns from White's point of view. */
    fun evaluate(position: Position): Int {
        // First pass: how much non-pawn material is left? It decides which king table to use.
        var nonPawnMaterial = 0
        var whiteBishops = 0
        var blackBishops = 0
        for (square in 0 until 64) {
            val piece = position.squares[square] ?: continue
            when (piece.type) {
                PieceType.KING -> continue
                PieceType.PAWN -> continue
                PieceType.BISHOP -> {
                    nonPawnMaterial += pieceValue(PieceType.BISHOP)
                    if (piece.color == Color.WHITE) whiteBishops++ else blackBishops++
                }
                else -> nonPawnMaterial += pieceValue(piece.type)
            }
        }
        val kingTable = if (nonPawnMaterial <= ENDGAME_MATERIAL) KING_ENDGAME_TABLE else KING_MIDDLE_TABLE

        var score = 0
        for (square in 0 until 64) {
            val piece = position.squares[square] ?: continue
            val table = when (piece.type) {
                PieceType.PAWN -> PAWN_TABLE
                PieceType.KNIGHT -> KNIGHT_TABLE
                PieceType.BISHOP -> BISHOP_TABLE
                PieceType.ROOK -> ROOK_TABLE
                PieceType.QUEEN -> QUEEN_TABLE
                PieceType.KING -> kingTable
            }
            val pieceScore = pieceValue(piece.type) + tableValue(table, square, piece.color)
            score += if (piece.color == Color.WHITE) pieceScore else -pieceScore
        }

        if (whiteBishops >= 2) score += BISHOP_PAIR_BONUS
        if (blackBishops >= 2) score -= BISHOP_PAIR_BONUS

        return score
    }

    /** Evaluation from the point of view of the side to move (as search needs it). */
    fun evaluateForSideToMove(position: Position): Int {
        val whiteScore = evaluate(position)
        return if (position.sideToMove == Color.WHITE) whiteScore else -whiteScore
    }
}
