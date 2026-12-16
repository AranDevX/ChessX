package com.example.chessx.chess

/** Which side a piece belongs to. */
enum class Color {
    WHITE,
    BLACK;

    val opponent: Color
        get() = if (this == WHITE) BLACK else WHITE

    val displayName: String
        get() = if (this == WHITE) "White" else "Black"
}

/** The six kinds of chess pieces. */
enum class PieceType { KING, QUEEN, ROOK, BISHOP, KNIGHT, PAWN }

/** A piece on the board, for example Piece(PieceType.KNIGHT, Color.WHITE). */
data class Piece(val type: PieceType, val color: Color) {

    /** The letter used in FEN: K for a white king, k for a black king, etc. */
    val fenChar: Char
        get() {
            // Spelled out because KNIGHT starts with K, just like KING.
            val letter = when (type) {
                PieceType.KING -> 'K'
                PieceType.QUEEN -> 'Q'
                PieceType.ROOK -> 'R'
                PieceType.BISHOP -> 'B'
                PieceType.KNIGHT -> 'N'
                PieceType.PAWN -> 'P'
            }
            return if (color == Color.WHITE) letter else letter.lowercaseChar()
        }

    companion object {
        fun fromFenChar(char: Char): Piece? {
            val type = when (char.uppercaseChar()) {
                'K' -> PieceType.KING
                'Q' -> PieceType.QUEEN
                'R' -> PieceType.ROOK
                'B' -> PieceType.BISHOP
                'N' -> PieceType.KNIGHT
                'P' -> PieceType.PAWN
                else -> return null
            }
            return Piece(type, if (char.isUpperCase()) Color.WHITE else Color.BLACK)
        }
    }
}

/**
 * Board squares are numbered 0..63:
 *
 *   a1 = 0, b1 = 1, ..., h1 = 7
 *   a2 = 8, ...
 *   h8 = 63
 *
 * These helpers convert between square numbers, file/rank numbers and
 * names like "e4".
 */
object Squares {
    fun of(file: Int, rank: Int): Int = rank * 8 + file
    fun file(square: Int): Int = square % 8
    fun rank(square: Int): Int = square / 8

    /** 28 -> "e4" */
    fun name(square: Int): String = "${'a' + file(square)}${rank(square) + 1}"

    /** "e4" -> 28, or null when the text is not a square name. */
    fun fromName(name: String): Int? {
        if (name.length != 2) return null
        val file = name[0] - 'a'
        val rank = name[1] - '1'
        if (file !in 0..7 || rank !in 0..7) return null
        return of(file, rank)
    }

    /** a1 is dark, h1 is light. */
    fun isLight(square: Int): Boolean = (file(square) + rank(square)) % 2 != 0
}

/** A single move. Castling and en passant are normal from/to moves with a flag. */
data class Move(
    val from: Int,
    val to: Int,
    val promotion: PieceType? = null,
    val isEnPassant: Boolean = false,
    val isCastling: Boolean = false
)

/** Which castling moves are still allowed for each side. */
data class CastlingRights(
    val whiteKingSide: Boolean = false,
    val whiteQueenSide: Boolean = false,
    val blackKingSide: Boolean = false,
    val blackQueenSide: Boolean = false
) {
    fun kingSide(color: Color): Boolean =
        if (color == Color.WHITE) whiteKingSide else blackKingSide

    fun queenSide(color: Color): Boolean =
        if (color == Color.WHITE) whiteQueenSide else blackQueenSide

    /** Removes both castling rights for [color] (used after the king moves). */
    fun without(color: Color): CastlingRights =
        if (color == Color.WHITE) copy(whiteKingSide = false, whiteQueenSide = false)
        else copy(blackKingSide = false, blackQueenSide = false)

    fun toFen(): String {
        val text = buildString {
            if (whiteKingSide) append('K')
            if (whiteQueenSide) append('Q')
            if (blackKingSide) append('k')
            if (blackQueenSide) append('q')
        }
        return text.ifEmpty { "-" }
    }

    companion object {
        fun fromFen(text: String): CastlingRights = CastlingRights(
            whiteKingSide = 'K' in text,
            whiteQueenSide = 'Q' in text,
            blackKingSide = 'k' in text,
            blackQueenSide = 'q' in text
        )
    }
}

/**
 * A complete chess position.
 *
 * Positions never change: [apply] returns a new Position. That makes
 * "go back" and "try a move" trivial and avoids a whole class of bugs.
 */
data class Position(
    val squares: List<Piece?>,
    val sideToMove: Color = Color.WHITE,
    val castling: CastlingRights = CastlingRights(),
    /** Square a pawn just skipped over with a double move, e.g. e3 after 1.e4. */
    val enPassant: Int? = null,
    val halfmoveClock: Int = 0,
    val fullmoveNumber: Int = 1
) {
    init {
        require(squares.size == 64) { "A chess board always has 64 squares" }
    }

    /** The piece on [square], or null when the square is empty. */
    fun pieceAt(square: Int): Piece? = squares.getOrNull(square)

    /** Plays [move] and returns the resulting position. */
    fun apply(move: Move): Position {
        val piece = squares[move.from] ?: return this
        val movingColor = piece.color
        val next = squares.toMutableList()
        val isCapture = next[move.to] != null || move.isEnPassant

        next[move.from] = null
        next[move.to] = if (move.promotion != null) Piece(move.promotion, movingColor) else piece

        if (move.isEnPassant) {
            // The captured pawn is beside the destination square, not on it.
            val capturedSquare = move.to + if (movingColor == Color.WHITE) -8 else 8
            next[capturedSquare] = null
        }

        if (move.isCastling) {
            // The king has already been moved; now move the rook over it.
            val homeRank = if (movingColor == Color.WHITE) 0 else 7
            when (Squares.file(move.to)) {
                6 -> { // king side: rook h -> f
                    next[Squares.of(7, homeRank)] = null
                    next[Squares.of(5, homeRank)] = Piece(PieceType.ROOK, movingColor)
                }
                2 -> { // queen side: rook a -> d
                    next[Squares.of(0, homeRank)] = null
                    next[Squares.of(3, homeRank)] = Piece(PieceType.ROOK, movingColor)
                }
            }
        }

        var rights = castling
        if (piece.type == PieceType.KING) rights = rights.without(movingColor)
        // A rook that moves or gets captured can never castle again.
        if (move.from == H1 || move.to == H1) rights = rights.copy(whiteKingSide = false)
        if (move.from == A1 || move.to == A1) rights = rights.copy(whiteQueenSide = false)
        if (move.from == H8 || move.to == H8) rights = rights.copy(blackKingSide = false)
        if (move.from == A8 || move.to == A8) rights = rights.copy(blackQueenSide = false)

        val enPassant = if (piece.type == PieceType.PAWN && kotlin.math.abs(move.to - move.from) == 16) {
            (move.from + move.to) / 2
        } else {
            null
        }

        return Position(
            squares = next,
            sideToMove = movingColor.opponent,
            castling = rights,
            enPassant = enPassant,
            halfmoveClock = if (piece.type == PieceType.PAWN || isCapture) 0 else halfmoveClock + 1,
            fullmoveNumber = if (movingColor == Color.BLACK) fullmoveNumber + 1 else fullmoveNumber
        )
    }

    /** Writes the position as FEN text. */
    fun toFen(): String {
        val text = StringBuilder()
        for (rank in 7 downTo 0) {
            var empty = 0
            for (file in 0..7) {
                val piece = squares[Squares.of(file, rank)]
                if (piece == null) {
                    empty++
                } else {
                    if (empty > 0) {
                        text.append(empty)
                        empty = 0
                    }
                    text.append(piece.fenChar)
                }
            }
            if (empty > 0) text.append(empty)
            if (rank > 0) text.append('/')
        }
        text.append(' ').append(if (sideToMove == Color.WHITE) 'w' else 'b')
        text.append(' ').append(castling.toFen())
        text.append(' ').append(enPassant?.let { Squares.name(it) } ?: "-")
        text.append(' ').append(halfmoveClock)
        text.append(' ').append(fullmoveNumber)
        return text.toString()
    }

    companion object {
        const val START_FEN = "rnbqkbnr/pppppppp/8/8/8/8/PPPPPPPP/RNBQKBNR w KQkq - 0 1"

        /** The normal starting position. */
        val INITIAL: Position = fromFen(START_FEN)!!

        /**
         * Reads a FEN string such as [START_FEN].
         * Returns null when the text is not a valid FEN.
         */
        fun fromFen(fen: String): Position? {
            val parts = fen.trim().split(Regex("\\s+"))
            if (parts.size < 4) return null

            val ranks = parts[0].split('/')
            if (ranks.size != 8) return null

            val squares = arrayOfNulls<Piece>(64)
            for ((rowIndex, rowText) in ranks.withIndex()) {
                val rank = 7 - rowIndex
                var file = 0
                for (char in rowText) {
                    if (char.isDigit()) {
                        file += char.digitToInt()
                    } else {
                        val piece = Piece.fromFenChar(char) ?: return null
                        if (file > 7) return null
                        squares[Squares.of(file, rank)] = piece
                        file++
                    }
                }
                if (file != 8) return null
            }

            val sideToMove = when (parts[1]) {
                "w" -> Color.WHITE
                "b" -> Color.BLACK
                else -> return null
            }

            val castling = CastlingRights.fromFen(parts[2])
            val enPassant = if (parts[3] == "-") null else Squares.fromName(parts[3]) ?: return null

            return Position(
                squares = squares.toList(),
                sideToMove = sideToMove,
                castling = castling,
                enPassant = enPassant,
                halfmoveClock = parts.getOrNull(4)?.toIntOrNull() ?: 0,
                fullmoveNumber = parts.getOrNull(5)?.toIntOrNull() ?: 1
            )
        }
    }
}

private val A1 = Squares.of(0, 0)
private val H1 = Squares.of(7, 0)
private val A8 = Squares.of(0, 7)
private val H8 = Squares.of(7, 7)
