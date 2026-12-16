package com.example.chessx.chess

import com.example.chessx.pgn.PgnGame
import com.example.chessx.pgn.PgnParseResult
import com.example.chessx.pgn.PgnParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class GameReplayTest {

    private val operaGame = """
        [Event "Paris"]
        [Site "Paris FRA"]
        [Date "1858.??.??"]
        [White "Paul Morphy"]
        [Black "Duke Karl / Count Isouard"]
        [Result "1-0"]

        1.e4 e5 2.Nf3 d6 3.d4 Bg4 4.dxe5 Bxf3 5.Qxf3 dxe5 6.Bc4 Nf6 7.Qb3 Qe7
        8.Nc3 c6 9.Bg5 b5 10.Nxb5 cxb5 11.Bxb5+ Nbd7 12.O-O-O Rd8 13.Rxd7 Rxd7
        14.Rd1 Qe6 15.Bxd7+ Nxd7 16.Qb8+ Nxb8 17.Rd8# 1-0
    """.trimIndent()

    @Test
    fun replaysTheOperaGameToCheckmate() {
        val game = (PgnParser.parse(operaGame) as PgnParseResult.Success).game
        val timeline = GameReplay.replay(game)

        assertNull(timeline.error)
        assertEquals(34, timeline.steps.size) // starting position + 33 half-moves
        assertEquals(33, timeline.lastIndex)

        val last = timeline.steps.last()
        assertEquals("Rd8#", last.san)
        assertEquals(GameStatus.CHECKMATE, last.position.status())
        assertEquals(Color.BLACK, last.position.sideToMove) // White delivered mate
        assertEquals(Piece(PieceType.ROOK, Color.WHITE), last.position.pieceAt(Squares.fromName("d8")!!))
    }

    @Test
    fun handlesCastlingDisambiguationAndChecksInTheOperaGame() {
        val game = (PgnParser.parse(operaGame) as PgnParseResult.Success).game
        val timeline = GameReplay.replay(game)
        val sans = timeline.steps.map { it.san }

        assertTrue("Nbd7" in sans)   // knight disambiguation
        assertTrue("O-O-O" in sans)  // queenside castling
        assertTrue("Bxb5+" in sans)  // check marker
        assertTrue("Qb8+" in sans)
        assertEquals("Qb8+", sans[31])
        assertEquals("Nxb8", sans[32])
        assertEquals("Rd8#", sans[33])

        // After 12... Rd8 the black rook is on d8 and the white king on c1.
        val after12 = timeline.steps[24].position
        assertEquals(Piece(PieceType.ROOK, Color.BLACK), after12.pieceAt(Squares.fromName("d8")!!))
        assertEquals(Piece(PieceType.KING, Color.WHITE), after12.pieceAt(Squares.fromName("c1")!!))
    }

    @Test
    fun stopsAtTheFirstIllegalMove() {
        val game = PgnGame(headers = mapOf("White" to "A", "Black" to "B"), moves = listOf("e4", "e4", "Nf3"))
        val timeline = GameReplay.replay(game)

        assertEquals(2, timeline.steps.size) // start + the one legal e4
        assertNotNull(timeline.error)
        assertTrue(timeline.error!!.contains("move 2"))
        assertTrue(timeline.error!!.contains("e4"))
        assertEquals("e4", timeline.steps.last().san)
    }

    @Test
    fun startsFromTheFenHeaderWhenPresent() {
        val game = PgnGame(
            headers = mapOf(
                "White" to "A",
                "Black" to "B",
                "FEN" to "rnbqkbnr/pppppppp/8/8/8/8/PPPPPPPP/RNBQKBNR b KQkq - 0 1"
            ),
            moves = listOf("e5", "Nf3")
        )
        val timeline = GameReplay.replay(game)

        assertNull(timeline.error)
        assertEquals(3, timeline.steps.size)
        assertEquals(Color.BLACK, timeline.steps[0].position.sideToMove)
        assertEquals("e5", timeline.steps[1].san)
        assertEquals("Nf3", timeline.steps[2].san)
    }

    @Test
    fun unreadableFenFallsBackToTheNormalStart() {
        val game = PgnGame(headers = mapOf("FEN" to "not a fen"), moves = listOf("e4"))
        val timeline = GameReplay.replay(game)

        assertEquals(2, timeline.steps.size)
        assertNotNull(timeline.error)
        assertTrue(timeline.error!!.contains("FEN"))
    }

    @Test
    fun gameWithoutMovesIsJustTheStartingPosition() {
        val game = PgnGame(headers = mapOf("White" to "A", "Black" to "B"), moves = emptyList())
        val timeline = GameReplay.replay(game)

        assertEquals(1, timeline.steps.size)
        assertNull(timeline.error)
        assertEquals(Position.INITIAL, timeline.steps[0].position)
    }
}
