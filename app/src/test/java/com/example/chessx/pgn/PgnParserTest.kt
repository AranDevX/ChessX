package com.example.chessx.pgn

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PgnParserTest {

    @Test
    fun readsHeadersAndMoves() {
        val pgn = """
            [Event "Test Match"]
            [White "Alice"]
            [Black "Bob"]
            [Result "1-0"]

            1. e4 e5 2. Nf3 Nc6 3. Bb5 a6 1-0
        """.trimIndent()

        val game = (PgnParser.parse(pgn) as PgnParseResult.Success).game

        assertEquals("Alice", game.white)
        assertEquals("Bob", game.black)
        assertEquals("1-0", game.result)
        assertEquals("Test Match", game.event)
        assertEquals(
            listOf("e4", "e5", "Nf3", "Nc6", "Bb5", "a6"),
            game.moves
        )
    }

    @Test
    fun stripsCommentsVariationsAndNags() {
        val pgn = """
            [White "Alice"]

            1. e4 {King's pawn} e5 (1... c5 2. Nf3) 2. Nf3 ${'$'}1 Nc6 3. Bb5!? a6
        """.trimIndent()

        val game = (PgnParser.parse(pgn) as PgnParseResult.Success).game

        assertEquals(listOf("e4", "e5", "Nf3", "Nc6", "Bb5", "a6"), game.moves)
    }

    @Test
    fun handlesMovesWithAttachedMoveNumbers() {
        val pgn = "1.e4 e5 2.Nf3 Nc6 3...Bb5"

        val game = (PgnParser.parse(pgn) as PgnParseResult.Success).game

        assertEquals(listOf("e4", "e5", "Nf3", "Nc6", "Bb5"), game.moves)
    }

    @Test
    fun groupsMovesIntoNumberedPairs() {
        val pgn = "[White \"Alice\"]\n\n1. e4 e5 2. Nf3 Nc6 3. Bb5"

        val game = (PgnParser.parse(pgn) as PgnParseResult.Success).game
        val pairs = game.movePairs()

        assertEquals(3, pairs.size)
        assertEquals(MovePair(1, "e4", "e5"), pairs[0])
        assertEquals(MovePair(2, "Nf3", "Nc6"), pairs[1])
        assertEquals(MovePair(3, "Bb5", null), pairs[2])
    }

    @Test
    fun respectsFenWhenBlackMovesFirst() {
        val pgn = """
            [White "Alice"]
            [FEN "rnbqkbnr/pppppppp/8/8/8/8/PPPPPPPP/RNBQKBNR b KQkq - 0 1"]

            1... e5 2. Nf3
        """.trimIndent()

        val game = (PgnParser.parse(pgn) as PgnParseResult.Success).game
        val pairs = game.movePairs()

        assertTrue(game.startsWithBlack)
        assertEquals(MovePair(1, null, "e5"), pairs[0])
        assertEquals(MovePair(2, "Nf3", null), pairs[1])
    }

    @Test
    fun onlyReadsTheFirstGameOfAMultiGameFile() {
        val pgn = """
            [Event "Game 1"]
            [White "Alice"]
            [Result "1-0"]

            1. e4 e5 1-0

            [Event "Game 2"]
            [White "Carol"]
            [Result "0-1"]

            1. d4 d5 0-1
        """.trimIndent()

        val game = (PgnParser.parse(pgn) as PgnParseResult.Success).game

        assertEquals("Alice", game.white)
        assertEquals(listOf("e4", "e5"), game.moves)
    }

    @Test
    fun emptyTextFailsWithMessage() {
        val result = PgnParser.parse("   \n  ")

        assertTrue(result is PgnParseResult.Failure)
        assertTrue((result as PgnParseResult.Failure).message.contains("empty"))
    }

    @Test
    fun textWithoutPgnContentFails() {
        val result = PgnParser.parse("hello world")

        assertTrue(result is PgnParseResult.Failure)
    }

    @Test
    fun parsesARealChessComStylePgn() {
        val pgn = """
            [Event "Live Chess"]
            [Site "Chess.com"]
            [Date "2026.01.05"]
            [White "PlayerOne"]
            [Black "PlayerTwo"]
            [Result "0-1"]
            [CurrentPosition "r1bqk2r/pppp1ppp/2n2n2/2b1p3/2B1P3/2N2N2/PPPP1PPP/R1BQK2R w KQkq - 6 6"]
            [Timezone "UTC"]
            [ECO "C50"]
            [TimeControl "600"]

            1. e4 e5 2. Nf3 Nc6 3. Nc3 Bc5 4. Bc4 Nf6 5. d3 d6 6. O-O O-O 0-1
        """.trimIndent()

        val game = (PgnParser.parse(pgn) as PgnParseResult.Success).game

        assertEquals("PlayerOne", game.white)
        assertEquals("PlayerTwo", game.black)
        assertEquals("0-1", game.result)
        assertEquals("Live Chess", game.event)
        assertEquals("2026.01.05", game.date)
        assertEquals("Chess.com", game.site)
        assertEquals(12, game.moves.size)
        assertEquals("O-O", game.moves[10])
    }
}
