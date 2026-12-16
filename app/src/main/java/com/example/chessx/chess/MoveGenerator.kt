package com.example.chessx.chess

/** Whether a position is ongoing, a check, or the end of the game. */
enum class GameStatus { ONGOING, CHECK, CHECKMATE, STALEMATE }

/** Works out the state of a position (check, checkmate, stalemate, or normal). */
fun Position.status(): GameStatus {
    val inCheck = MoveGenerator.isInCheck(this)
    val hasMoves = MoveGenerator.legalMoves(this).isNotEmpty()
    return when {
        !hasMoves && inCheck -> GameStatus.CHECKMATE
        !hasMoves -> GameStatus.STALEMATE
        inCheck -> GameStatus.CHECK
        else -> GameStatus.ONGOING
    }
}

/**
 * Generates moves using the normal rules of chess: castling, en passant and
 * promotion are all handled. Pure Kotlin, so it can be unit-tested without
 * an Android device.
 */
object MoveGenerator {

    private val KNIGHT_OFFSETS = arrayOf(
        intArrayOf(1, 2), intArrayOf(2, 1), intArrayOf(2, -1), intArrayOf(1, -2),
        intArrayOf(-1, -2), intArrayOf(-2, -1), intArrayOf(-2, 1), intArrayOf(-1, 2)
    )
    private val KING_OFFSETS = arrayOf(
        intArrayOf(1, 1), intArrayOf(1, 0), intArrayOf(1, -1), intArrayOf(0, -1),
        intArrayOf(-1, -1), intArrayOf(-1, 0), intArrayOf(-1, 1), intArrayOf(0, 1)
    )
    private val BISHOP_DIRECTIONS = arrayOf(
        intArrayOf(1, 1), intArrayOf(1, -1), intArrayOf(-1, -1), intArrayOf(-1, 1)
    )
    private val ROOK_DIRECTIONS = arrayOf(
        intArrayOf(1, 0), intArrayOf(-1, 0), intArrayOf(0, 1), intArrayOf(0, -1)
    )
    private val PROMOTION_PIECES = listOf(
        PieceType.QUEEN, PieceType.ROOK, PieceType.BISHOP, PieceType.KNIGHT
    )

    /** All moves that are legal for the side to move. */
    fun legalMoves(position: Position): List<Move> =
        pseudoLegalMoves(position).filter { isLegal(position, it) }

    /** Legal moves that start on [from]. */
    fun legalMovesFrom(position: Position, from: Int): List<Move> =
        legalMoves(position).filter { it.from == from }

    /** The square of [color]'s king, or -1 when there is no king on the board. */
    fun findKing(position: Position, color: Color): Int {
        for (square in 0 until 64) {
            val piece = position.squares[square]
            if (piece != null && piece.type == PieceType.KING && piece.color == color) return square
        }
        return -1
    }

    fun isInCheck(position: Position, color: Color = position.sideToMove): Boolean {
        val kingSquare = findKing(position, color)
        if (kingSquare == -1) return false
        return isSquareAttacked(position, kingSquare, color.opponent)
    }

    /**
     * True when [byColor] attacks [square]. Used for checks and to make sure
     * the king does not castle out of, through, or into an attacked square.
     */
    fun isSquareAttacked(position: Position, square: Int, byColor: Color): Boolean {
        val file = Squares.file(square)
        val rank = Squares.rank(square)

        // Pawns: a white pawn attacks towards higher ranks, so it sits one rank lower.
        val pawnRank = if (byColor == Color.WHITE) rank - 1 else rank + 1
        if (pawnRank in 0..7) {
            for (pawnFile in intArrayOf(file - 1, file + 1)) {
                if (pawnFile !in 0..7) continue
                val pawn = position.squares[Squares.of(pawnFile, pawnRank)]
                if (pawn != null && pawn.color == byColor && pawn.type == PieceType.PAWN) return true
            }
        }

        // Knights
        for ((fileDelta, rankDelta) in KNIGHT_OFFSETS) {
            val f = file + fileDelta
            val r = rank + rankDelta
            if (f !in 0..7 || r !in 0..7) continue
            val piece = position.squares[Squares.of(f, r)]
            if (piece != null && piece.color == byColor && piece.type == PieceType.KNIGHT) return true
        }

        // Enemy king
        for ((fileDelta, rankDelta) in KING_OFFSETS) {
            val f = file + fileDelta
            val r = rank + rankDelta
            if (f !in 0..7 || r !in 0..7) continue
            val piece = position.squares[Squares.of(f, r)]
            if (piece != null && piece.color == byColor && piece.type == PieceType.KING) return true
        }

        // Rooks and queens along ranks and files
        for ((fileDelta, rankDelta) in ROOK_DIRECTIONS) {
            var f = file + fileDelta
            var r = rank + rankDelta
            while (f in 0..7 && r in 0..7) {
                val piece = position.squares[Squares.of(f, r)]
                if (piece != null) {
                    if (piece.color == byColor && (piece.type == PieceType.ROOK || piece.type == PieceType.QUEEN)) return true
                    break
                }
                f += fileDelta
                r += rankDelta
            }
        }

        // Bishops and queens along diagonals
        for ((fileDelta, rankDelta) in BISHOP_DIRECTIONS) {
            var f = file + fileDelta
            var r = rank + rankDelta
            while (f in 0..7 && r in 0..7) {
                val piece = position.squares[Squares.of(f, r)]
                if (piece != null) {
                    if (piece.color == byColor && (piece.type == PieceType.BISHOP || piece.type == PieceType.QUEEN)) return true
                    break
                }
                f += fileDelta
                r += rankDelta
            }
        }

        return false
    }

    // ---------------------------------------------------------------------
    // Internals
    // ---------------------------------------------------------------------

    private fun pseudoLegalMoves(position: Position): List<Move> {
        val moves = mutableListOf<Move>()
        val side = position.sideToMove
        for (from in 0 until 64) {
            val piece = position.squares[from] ?: continue
            if (piece.color != side) continue
            when (piece.type) {
                PieceType.PAWN -> addPawnMoves(position, from, moves)
                PieceType.KNIGHT -> addStepMoves(position, from, side, KNIGHT_OFFSETS, moves)
                PieceType.BISHOP -> addSlidingMoves(position, from, side, BISHOP_DIRECTIONS, moves)
                PieceType.ROOK -> addSlidingMoves(position, from, side, ROOK_DIRECTIONS, moves)
                PieceType.QUEEN -> {
                    addSlidingMoves(position, from, side, BISHOP_DIRECTIONS, moves)
                    addSlidingMoves(position, from, side, ROOK_DIRECTIONS, moves)
                }
                PieceType.KING -> {
                    addStepMoves(position, from, side, KING_OFFSETS, moves)
                    addCastlingMoves(position, from, moves)
                }
            }
        }
        return moves
    }

    /** A move is legal when it does not leave the mover's own king in check. */
    private fun isLegal(position: Position, move: Move): Boolean {
        val mover = position.sideToMove
        val next = position.apply(move)
        val kingSquare = findKing(next, mover)
        if (kingSquare == -1) return true
        return !isSquareAttacked(next, kingSquare, mover.opponent)
    }

    private fun addPawnMoves(position: Position, from: Int, moves: MutableList<Move>) {
        val color = position.sideToMove
        val file = Squares.file(from)
        val rank = Squares.rank(from)
        val direction = if (color == Color.WHITE) 1 else -1
        val startRank = if (color == Color.WHITE) 1 else 6
        val promotionRank = if (color == Color.WHITE) 7 else 0

        fun addPawnMove(to: Int, isEnPassant: Boolean = false) {
            if (Squares.rank(to) == promotionRank) {
                // A pawn reaching the last rank can become Q, R, B or N.
                for (type in PROMOTION_PIECES) {
                    moves += Move(from, to, promotion = type, isEnPassant = isEnPassant)
                }
            } else {
                moves += Move(from, to, isEnPassant = isEnPassant)
            }
        }

        val nextRank = rank + direction
        if (nextRank !in 0..7) return

        // Forward one square (only when empty).
        val oneForward = Squares.of(file, nextRank)
        if (position.squares[oneForward] == null) {
            addPawnMove(oneForward)

            // Forward two squares from the starting rank.
            if (rank == startRank) {
                val twoForward = Squares.of(file, rank + 2 * direction)
                if (position.squares[twoForward] == null) {
                    moves += Move(from, twoForward)
                }
            }
        }

        // Captures, including en passant.
        for (fileDelta in intArrayOf(-1, 1)) {
            val targetFile = file + fileDelta
            if (targetFile !in 0..7) continue
            val target = Squares.of(targetFile, nextRank)
            val targetPiece = position.squares[target]
            when {
                targetPiece != null && targetPiece.color != color -> addPawnMove(target)
                position.enPassant == target -> moves += Move(from, target, isEnPassant = true)
            }
        }
    }

    private fun addStepMoves(
        position: Position, from: Int, side: Color,
        offsets: Array<IntArray>, moves: MutableList<Move>
    ) {
        val file = Squares.file(from)
        val rank = Squares.rank(from)
        for ((fileDelta, rankDelta) in offsets) {
            val f = file + fileDelta
            val r = rank + rankDelta
            if (f !in 0..7 || r !in 0..7) continue
            val to = Squares.of(f, r)
            val target = position.squares[to]
            if (target == null || target.color != side) moves += Move(from, to)
        }
    }

    private fun addSlidingMoves(
        position: Position, from: Int, side: Color,
        directions: Array<IntArray>, moves: MutableList<Move>
    ) {
        val file = Squares.file(from)
        val rank = Squares.rank(from)
        for ((fileDelta, rankDelta) in directions) {
            var f = file + fileDelta
            var r = rank + rankDelta
            while (f in 0..7 && r in 0..7) {
                val to = Squares.of(f, r)
                val target = position.squares[to]
                if (target == null) {
                    moves += Move(from, to)
                } else {
                    if (target.color != side) moves += Move(from, to)
                    break
                }
                f += fileDelta
                r += rankDelta
            }
        }
    }

    private fun addCastlingMoves(position: Position, from: Int, moves: MutableList<Move>) {
        val side = position.sideToMove
        val homeRank = if (side == Color.WHITE) 0 else 7
        if (from != Squares.of(4, homeRank)) return

        val enemy = side.opponent
        val kingSide = position.castling.kingSide(side)
        val queenSide = position.castling.queenSide(side)

        if (kingSide &&
            position.squares[Squares.of(7, homeRank)] == Piece(PieceType.ROOK, side) &&
            position.squares[Squares.of(5, homeRank)] == null &&
            position.squares[Squares.of(6, homeRank)] == null &&
            !isSquareAttacked(position, Squares.of(4, homeRank), enemy) &&
            !isSquareAttacked(position, Squares.of(5, homeRank), enemy) &&
            !isSquareAttacked(position, Squares.of(6, homeRank), enemy)
        ) {
            moves += Move(from, Squares.of(6, homeRank), isCastling = true)
        }

        if (queenSide &&
            position.squares[Squares.of(0, homeRank)] == Piece(PieceType.ROOK, side) &&
            position.squares[Squares.of(1, homeRank)] == null &&
            position.squares[Squares.of(2, homeRank)] == null &&
            position.squares[Squares.of(3, homeRank)] == null &&
            !isSquareAttacked(position, Squares.of(4, homeRank), enemy) &&
            !isSquareAttacked(position, Squares.of(3, homeRank), enemy) &&
            !isSquareAttacked(position, Squares.of(2, homeRank), enemy)
        ) {
            moves += Move(from, Squares.of(2, homeRank), isCastling = true)
        }
    }
}
