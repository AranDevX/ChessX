package com.example.chessx.chess

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MoveGeneratorTest {

    private fun perft(position: Position, depth: Int): Long {
        if (depth == 0) return 1
        val moves = MoveGenerator.legalMoves(position)
        if (depth == 1) return moves.size.toLong()
        return moves.sumOf { perft(position.apply(it), depth - 1) }
    }

    @Test
    fun startingPositionHasTwentyMoves() {
        val moves = MoveGenerator.legalMoves(Position.INITIAL)
        assertEquals(20, moves.size)
        // 16 pawn moves (8 pawns x 1 or 2 squares) + 4 knight moves.
        val pawnMoves = moves.count { Position.INITIAL.pieceAt(it.from)?.type == PieceType.PAWN }
        assertEquals(16, pawnMoves)
        assertEquals(4, moves.size - pawnMoves)
    }

    @Test
    fun perftMatchesKnownValues() {
        // Classic perft test positions. If these match, move generation,
        // castling, en passant and promotion all work correctly.
        assertEquals(20, perft(Position.INITIAL, 1))
        assertEquals(400, perft(Position.INITIAL, 2))
        assertEquals(8902, perft(Position.INITIAL, 3))

        val kiwipete = Position.fromFen("r3k2r/p1ppqpb1/bn2pnp1/3PN3/1p2P3/2N2Q1p/PPPBBPPP/R3K2R w KQkq - 0 1")!!
        assertEquals(48, perft(kiwipete, 1))
        assertEquals(2039, perft(kiwipete, 2))

        val endgame = Position.fromFen("8/2p5/3p4/KP5r/1R3p1k/8/4P1P1/8 w - - 0 1")!!
        assertEquals(14, perft(endgame, 1))
        assertEquals(191, perft(endgame, 2))

        val promotions = Position.fromFen("rnbq1k1r/pp1Pbppp/2p5/8/2B5/8/PPP1NnPP/RNBQK2R w KQ - 1 8")!!
        assertEquals(44, perft(promotions, 1))
        assertEquals(1486, perft(promotions, 2))
    }

    @Test
    fun enPassantIsGeneratedAndRemovesThePawn() {
        // After 1.e4 a6 2.e5 d5: White's e5 pawn may capture d6 en passant.
        val position = Position.fromFen("rnbqkbnr/1pp1pppp/p7/3pP3/8/8/PPPP1PPP/RNBQKBNR w KQkq d6 0 3")!!
        val e5 = Squares.fromName("e5")!!
        val d6 = Squares.fromName("d6")!!

        val capture = MoveGenerator.legalMovesFrom(position, e5).firstOrNull { it.to == d6 }
        assertNotNull(capture)
        assertTrue(capture!!.isEnPassant)

        val after = position.apply(capture)
        assertEquals(null, after.pieceAt(Squares.fromName("d5")!!)) // captured pawn is gone
        assertEquals(Piece(PieceType.PAWN, Color.WHITE), after.pieceAt(d6))
    }

    @Test
    fun castlingMovesKingAndRook() {
        val position = Position.fromFen("r3k2r/8/8/8/8/8/8/R3K2R w KQkq - 0 1")!!
        val e1 = Squares.fromName("e1")!!
        val castling = MoveGenerator.legalMovesFrom(position, e1).filter { it.isCastling }
        assertEquals(2, castling.size)

        val kingSide = position.apply(castling.first { it.to == Squares.fromName("g1")!! })
        assertEquals(Piece(PieceType.KING, Color.WHITE), kingSide.pieceAt(Squares.fromName("g1")!!))
        assertEquals(Piece(PieceType.ROOK, Color.WHITE), kingSide.pieceAt(Squares.fromName("f1")!!))
        assertEquals(null, kingSide.pieceAt(Squares.fromName("h1")!!))
        assertFalse(kingSide.castling.whiteKingSide)

        val queenSide = position.apply(castling.first { it.to == Squares.fromName("c1")!! })
        assertEquals(Piece(PieceType.KING, Color.WHITE), queenSide.pieceAt(Squares.fromName("c1")!!))
        assertEquals(Piece(PieceType.ROOK, Color.WHITE), queenSide.pieceAt(Squares.fromName("d1")!!))
        assertEquals(null, queenSide.pieceAt(Squares.fromName("a1")!!))
    }

    @Test
    fun cannotCastleThroughCheck() {
        // A black rook on f8 attacks f1, so White may only castle queenside.
        val position = Position.fromFen("r3kr2/8/8/8/8/8/8/R3K2R w KQkq - 0 1")!!
        val castling = MoveGenerator.legalMovesFrom(position, Squares.fromName("e1")!!)
            .filter { it.isCastling }
        assertEquals(1, castling.size)
        assertEquals(Squares.fromName("c1"), castling.first().to)
    }

    @Test
    fun cannotCastleWhenRookHasMovedOrBeenCaptured() {
        // Rights say White may castle, but the h1 rook is missing: only queenside allowed.
        val position = Position.fromFen("r3k2r/8/8/8/8/8/8/R3K3 w KQkq - 0 1")!!
        val castling = MoveGenerator.legalMovesFrom(position, Squares.fromName("e1")!!)
            .filter { it.isCastling }
        assertEquals(1, castling.size)
        assertEquals(Squares.fromName("c1"), castling.first().to)
    }

    @Test
    fun promotionOffersFourPieces() {
        val position = Position.fromFen("4k3/P7/8/8/8/8/8/4K3 w - - 0 1")!!
        val fromA7 = MoveGenerator.legalMovesFrom(position, Squares.fromName("a7")!!)
        assertEquals(4, fromA7.size)
        assertEquals(
            setOf(PieceType.QUEEN, PieceType.ROOK, PieceType.BISHOP, PieceType.KNIGHT),
            fromA7.map { it.promotion }.toSet()
        )

        val promoteToKnight = fromA7.first { it.promotion == PieceType.KNIGHT }
        val after = position.apply(promoteToKnight)
        assertEquals(Piece(PieceType.KNIGHT, Color.WHITE), after.pieceAt(Squares.fromName("a8")!!))
    }

    @Test
    fun illegalMovesAreFilteredOut() {
        // White king on e1 is in check from the rook on e8; only king moves or blocks are legal.
        val position = Position.fromFen("4r3/8/8/8/8/8/8/4K3 w - - 0 1")!!
        val moves = MoveGenerator.legalMoves(position)
        assertTrue(moves.isNotEmpty())
        // The king may not step onto the e-file (still attacked) or move next to the rook.
        assertTrue(moves.none { it.to == Squares.fromName("e2")!! })
        assertTrue(moves.any { it.to == Squares.fromName("d1")!! })
    }

    @Test
    fun detectsCheckmate() {
        // Fool's mate: White is checkmated.
        val position = Position.fromFen("rnb1kbnr/pppp1ppp/8/4p3/6Pq/5P2/PPPPP2P/RNBQKBNR w KQkq - 1 4")!!
        assertEquals(GameStatus.CHECKMATE, position.status())
        assertTrue(MoveGenerator.legalMoves(position).isEmpty())
    }

    @Test
    fun detectsStalemate() {
        val position = Position.fromFen("7k/5Q2/6K1/8/8/8/8/8 b - - 0 1")!!
        assertEquals(GameStatus.STALEMATE, position.status())
        assertTrue(MoveGenerator.legalMoves(position).isEmpty())
    }

    @Test
    fun detectsCheck() {
        // Black king on e8, white rook on e1: check along the open e-file.
        val check = Position.fromFen("4k3/8/8/8/8/8/8/4R1K1 b - - 0 1")!!
        assertEquals(GameStatus.CHECK, check.status())
        assertEquals(Color.BLACK, check.sideToMove)
    }

    @Test
    fun fenRoundTrip() {
        assertEquals(Position.START_FEN, Position.INITIAL.toFen())
        val fen = "r3k2r/p1ppqpb1/bn2pnp1/3PN3/1p2P3/2N2Q1p/PPPBBPPP/R3K2R w KQkq - 0 1"
        assertEquals(fen, Position.fromFen(fen)!!.toFen())
    }
}
