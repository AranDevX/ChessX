package com.example.chessx.engine

import com.example.chessx.chess.PieceType
import com.example.chessx.chess.Position

/** The three parts of a game that a review reports separately. */
enum class GamePhase(val title: String) {
    OPENING("Opening"),
    MIDDLEGAME("Middlegame"),
    ENDGAME("Endgame")
}

/** How one player did in one phase: accuracy and average loss. */
data class PhaseAccuracy(
    val phase: GamePhase,
    /** Graded moves (book moves are never graded). At least 1 when present. */
    val moveCount: Int,
    val accuracyPercent: Int,
    val averageLossCp: Int
)

/**
 * Decides which phase a move belongs to.
 *
 * The rule is deliberately simple and explainable:
 *
 *  - **Opening** lasts while the game is known theory. When no opening was
 *    recognised at all, the first [OPENING_PLIES_WITHOUT_BOOK] plies are
 *    treated as the opening instead, so a beginner's improvised first moves
 *    are not called "middlegame".
 *  - **Endgame** starts once both sides together have at most
 *    [ENDGAME_PIECE_MATERIAL] centipawns of pieces (queens, rooks, bishops,
 *    knights) left, i.e. roughly six minor pieces or a queen and a rook.
 *  - Everything in between is the **middlegame**.
 */
object GamePhases {

    /** Plies treated as the opening when the book recognised nothing. */
    const val OPENING_PLIES_WITHOUT_BOOK = 10

    /**
     * Non-pawn material (both sides, in centipawns) at which the endgame is
     * considered to have started. 2600 is about a queen and a rook.
     */
    const val ENDGAME_PIECE_MATERIAL = 2600

    /** How many opening plies to assume for a game with [bookPlies] of theory. */
    fun openingPlies(bookPlies: Int): Int =
        if (bookPlies > 0) bookPlies else OPENING_PLIES_WITHOUT_BOOK

    /**
     * Phase of the move that starts at [ply] (1 for White's first move) and is
     * played in [positionBefore].
     *
     * Material is checked first: a game that reaches a bare position early is
     * in the endgame, however few moves have been played.
     */
    fun phaseOf(ply: Int, positionBefore: Position, openingPlies: Int): GamePhase = when {
        piecesOnBoard(positionBefore) <= ENDGAME_PIECE_MATERIAL -> GamePhase.ENDGAME
        ply <= openingPlies -> GamePhase.OPENING
        else -> GamePhase.MIDDLEGAME
    }

    /** Queens, rooks, bishops and knights of both sides, in centipawns. */
    fun piecesOnBoard(position: Position): Int =
        position.squares.filterNotNull().sumOf { piece ->
            if (piece.type == PieceType.PAWN || piece.type == PieceType.KING) {
                0
            } else {
                Evaluator.pieceValue(piece.type)
            }
        }

    /**
     * Accuracy per phase for one player, leaving out phases in which the player
     * has no graded moves (a game that never reached an endgame, for example).
     */
    fun reportFor(
        gradedReviews: List<MoveReview>,
        maxLossForStats: Int,
        accuracyFrom: (Int) -> Int
    ): List<PhaseAccuracy> = GamePhase.entries.mapNotNull { phase ->
        val inPhase = gradedReviews.filter { it.phase == phase }
        if (inPhase.isEmpty()) {
            return@mapNotNull null
        }
        val average = inPhase.sumOf { it.lossCp.coerceAtMost(maxLossForStats) } / inPhase.size
        PhaseAccuracy(
            phase = phase,
            moveCount = inPhase.size,
            accuracyPercent = accuracyFrom(average),
            averageLossCp = average
        )
    }
}
