package com.example.chessx.chess

/**
 * Converts moves to and from Standard Algebraic Notation (SAN):
 * "Nf3", "exd5", "O-O", "e8=Q+", "Rd8#".
 */
object San {

    /** SAN without the check ("+") or checkmate ("#") suffix. */
    fun baseSan(position: Position, move: Move): String {
        if (move.isCastling) {
            return if (Squares.file(move.to) == 6) "O-O" else "O-O-O"
        }

        val piece = position.pieceAt(move.from) ?: return ""
        val isCapture = position.pieceAt(move.to) != null || move.isEnPassant
        val text = StringBuilder()

        if (piece.type == PieceType.PAWN) {
            // A capturing pawn is named by the file it came from: exd5.
            if (isCapture) {
                text.append('a' + Squares.file(move.from)).append('x')
            }
            text.append(Squares.name(move.to))
            if (move.promotion != null) {
                text.append('=').append(letterOf(move.promotion))
            }
        } else {
            text.append(letterOf(piece.type))

            // Disambiguate when another identical piece can also reach move.to.
            val rivals = MoveGenerator.legalMoves(position).filter {
                it.to == move.to && it.from != move.from &&
                    position.pieceAt(it.from)?.type == piece.type
            }
            if (rivals.isNotEmpty()) {
                val sameFile = rivals.any { Squares.file(it.from) == Squares.file(move.from) }
                val sameRank = rivals.any { Squares.rank(it.from) == Squares.rank(move.from) }
                when {
                    !sameFile -> text.append('a' + Squares.file(move.from))
                    !sameRank -> text.append('1' + Squares.rank(move.from))
                    else -> text.append(Squares.name(move.from))
                }
            }

            if (isCapture) text.append('x')
            text.append(Squares.name(move.to))
        }

        return text.toString()
    }

    /** Full SAN including "+" for check and "#" for checkmate. */
    fun toSan(position: Position, move: Move): String {
        val base = baseSan(position, move)
        val next = position.apply(move)
        return when {
            !MoveGenerator.isInCheck(next) -> base
            MoveGenerator.legalMoves(next).isEmpty() -> "$base#"
            else -> "$base+"
        }
    }

    /**
     * Finds the legal move that matches [rawSan] in [position].
     * Returns null when the text is not a legal move.
     */
    fun parse(position: Position, rawSan: String): Move? {
        val cleaned = clean(rawSan)
        if (cleaned.isEmpty()) return null

        val legal = MoveGenerator.legalMoves(position)

        // Compare against the SAN of every legal move, ignoring "+", "#" and "=".
        // This accepts slightly untidy PGN such as "Rd8" (no #) or "e8Q" (no =).
        val wanted = normalize(cleaned)
        for (move in legal) {
            if (normalize(baseSan(position, move)) == wanted) return move
        }

        // Fallback for coordinate notation like "e2e4" or "e7e8q".
        return parseCoordinate(position, cleaned, legal)
    }

    private fun clean(rawSan: String): String {
        var text = rawSan.trim()
        text = text.removeSuffix("e.p.").trim()
        text = text.replace('0', 'O') // "0-0" is often written for castling
        text = text.trimEnd('+', '#', '!', '?', ' ')
        return text
    }

    private fun normalize(san: String): String = san.replace("=", "")

    private fun parseCoordinate(position: Position, cleaned: String, legal: List<Move>): Move? {
        if (cleaned.length < 4) return null
        val from = Squares.fromName(cleaned.substring(0, 2)) ?: return null
        val to = Squares.fromName(cleaned.substring(2, 4)) ?: return null
        val promotion = if (cleaned.length >= 5) typeFromLetter(cleaned[4]) else null

        val exact = legal.firstOrNull {
            it.from == from && it.to == to && it.promotion == promotion
        }
        if (exact != null) return exact

        // "e7e8" without a piece letter: assume a queen promotion.
        if (promotion == null) {
            return legal.firstOrNull {
                it.from == from && it.to == to && it.promotion == PieceType.QUEEN
            }
        }
        return null
    }

    private fun letterOf(type: PieceType): Char = when (type) {
        PieceType.KING -> 'K'
        PieceType.QUEEN -> 'Q'
        PieceType.ROOK -> 'R'
        PieceType.BISHOP -> 'B'
        PieceType.KNIGHT -> 'N'
        PieceType.PAWN -> 'P'
    }

    private fun typeFromLetter(letter: Char): PieceType? = when (letter.uppercaseChar()) {
        'Q' -> PieceType.QUEEN
        'R' -> PieceType.ROOK
        'B' -> PieceType.BISHOP
        'N' -> PieceType.KNIGHT
        else -> null
    }
}
