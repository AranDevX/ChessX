package com.example.chessx.chess

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SanTest {

    private fun square(name: String) = Squares.fromName(name)!!

    @Test
    fun readsSimpleMovesFromTheStart() {
        val e4 = San.parse(Position.INITIAL, "e4")
        assertEquals(Move(square("e2"), square("e4")), e4)
        assertEquals("e4", San.toSan(Position.INITIAL, e4!!))

        val nf3 = San.parse(Position.INITIAL, "Nf3")
        assertEquals(Move(square("g1"), square("f3")), nf3)

        assertNull(San.parse(Position.INITIAL, "e5"))
        assertNull(San.parse(Position.INITIAL, "Ke2"))
    }

    @Test
    fun handlesCastlingInBothNotations() {
        val position = Position.fromFen("r3k2r/8/8/8/8/8/8/R3K2R w KQkq - 0 1")!!
        val kingSide = San.parse(position, "O-O")
        val queenSide = San.parse(position, "O-O-O")
        assertEquals(Move(square("e1"), square("g1"), isCastling = true), kingSide)
        assertEquals(Move(square("e1"), square("c1"), isCastling = true), queenSide)
        assertEquals("O-O", San.toSan(position, kingSide!!))
        assertEquals("O-O-O", San.toSan(position, queenSide!!))

        // "0-0" with zeros is common in PGN files.
        assertEquals(kingSide, San.parse(position, "0-0"))
        assertEquals(queenSide, San.parse(position, "0-0-0"))

        // UCI engines send castling as king-to-rook coordinates.
        assertEquals(kingSide, San.parse(position, "e1g1"))
        assertEquals(queenSide, San.parse(position, "e1c1"))
    }

    @Test
    fun disambiguatesByFileRankOrBoth() {
        // Two white knights (b1 and f3) can both move to d2 -> Nbd2 / Nfd2.
        val knights = Position.fromFen("4k3/8/8/8/8/5N2/8/1N2K3 w - - 0 1")!!
        val fromB1 = San.parse(knights, "Nbd2")!!
        val fromF3 = San.parse(knights, "Nfd2")!!
        assertEquals("Nbd2", San.toSan(knights, fromB1))
        assertEquals("Nfd2", San.toSan(knights, fromF3))
        assertNull(San.parse(knights, "Nd2")) // ambiguous without a file letter
        assertNull(San.parse(knights, "Ned2"))

        // Two rooks on the same file (a1 and a3) both can move to a2 -> R1a2 / R3a2.
        val rooks = Position.fromFen("4k3/8/8/8/8/R7/8/R3K3 w - - 0 1")!!
        val fromA1 = San.parse(rooks, "R1a2")!!
        val fromA3 = San.parse(rooks, "R3a2")!!
        assertEquals("R1a2", San.toSan(rooks, fromA1))
        assertEquals("R3a2", San.toSan(rooks, fromA3))
    }

    @Test
    fun writesCaptureAndPromotion() {
        val position = Position.fromFen("4k3/P7/8/8/8/8/8/4K3 w - - 0 1")!!
        val promoteToQueen = San.parse(position, "a8=Q+")!!
        assertEquals(PieceType.QUEEN, promoteToQueen.promotion)
        assertEquals("a8=Q+", San.toSan(position, promoteToQueen))

        // "a8Q" without "=" and "a8=Q" without "+" are accepted too.
        assertEquals(promoteToQueen, San.parse(position, "a8Q"))
        assertEquals(promoteToQueen, San.parse(position, "a8=Q"))
        assertEquals("a8=N", San.toSan(position, San.parse(position, "a8=N")!!))

        // Pawn capture: white pawn e4 takes a black pawn on d5 -> exd5.
        val capturePosition = Position.fromFen("4k3/8/8/3p4/4P3/8/8/4K3 w - - 0 1")!!
        val capture = San.parse(capturePosition, "exd5")!!
        assertEquals(Move(square("e4"), square("d5")), capture)
        assertEquals("exd5", San.toSan(capturePosition, capture))
    }

    @Test
    fun writesEnPassantCapture() {
        val position = Position.fromFen("rnbqkbnr/1pp1pppp/p7/3pP3/8/8/PPPP1PPP/RNBQKBNR w KQkq d6 0 3")!!
        val move = San.parse(position, "exd6")!!
        assertEquals(Move(square("e5"), square("d6"), isEnPassant = true), move)
        assertEquals("exd6", San.toSan(position, move))
    }

    @Test
    fun toleratesLooseNotation() {
        val position = Position.fromFen("r1bqkbnr/pppp1ppp/2n5/4p3/2B1P3/5Q2/PPPP1PPP/RNB1K1NR w KQkq - 0 1")!!
        // Scholar's mate threat move Qxf7 is mate: written with #, without it, or with !.
        val mate = San.parse(position, "Qxf7#")!!
        val sameMove = San.parse(position, "Qxf7")!!
        assertEquals(mate, sameMove)
        assertEquals(mate, San.parse(position, "Qxf7!"))
        assertEquals("Qxf7#", San.toSan(position, mate))

        // Coordinate notation fallback.
        assertEquals(Move(square("f3"), square("f7")), San.parse(position, "f3f7"))
        val promoPosition = Position.fromFen("4k3/P7/8/8/8/8/8/4K3 w - - 0 1")!!
        assertEquals(PieceType.KNIGHT, San.parse(promoPosition, "a7a8n")!!.promotion)
    }
}
