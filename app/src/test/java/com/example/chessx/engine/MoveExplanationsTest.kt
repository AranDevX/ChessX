package com.example.chessx.engine

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Checks the plain-language explanations that go with each review label. */
class MoveExplanationsTest {

    private fun explain(
        quality: MoveQuality,
        loss: Int = 0,
        bestSan: String? = null,
        wasBest: Boolean = false,
        checkmate: Boolean = false,
        mateAgainst: Int? = null
    ): String = MoveExplanations.describe(
        MoveExplanations.Input(
            quality = quality,
            lossCp = loss,
            bestSan = bestSan,
            wasBestMove = wasBest,
            deliversCheckmate = checkmate,
            forcedMateAgainstMover = mateAgainst
        )
    )

    @Test
    fun bookMovesSayWhyTheyAreNotGraded() {
        val text = explain(MoveQuality.BOOK)
        assertTrue(text.startsWith("Book move"))
        assertTrue(text.contains("not graded"))
    }

    @Test
    fun blundersNameTheDamageAndTheBetterMove() {
        val text = explain(MoveQuality.BLUNDER, loss = 520, bestSan = "Bxd7+")
        assertTrue(text.startsWith("Blunder"))
        assertTrue("should quantify the loss: $text", text.contains("5.2 pawns"))
        assertTrue(text.endsWith("Better was Bxd7+."))
    }

    @Test
    fun blundersThatAllowMateSaySo() {
        val text = explain(MoveQuality.BLUNDER, loss = 900, bestSan = "Qb6", mateAgainst = 2)
        assertEquals("Blunder — allows a forced mate in 2. Better was Qb6.", text)
    }

    @Test
    fun onePawnReadsLikeASentence() {
        assertEquals("Mistake — drops a pawn.", explain(MoveQuality.MISTAKE, loss = 100))
        assertEquals("Mistake — drops 2.4 pawns.", explain(MoveQuality.MISTAKE, loss = 240))
    }

    @Test
    fun inaccuraciesUseTheirOwnWording() {
        assertEquals(
            "Inaccuracy — gives up 0.9 pawns. Better was Nf3.",
            explain(MoveQuality.INACCURACY, loss = 90, bestSan = "Nf3")
        )
    }

    @Test
    fun bestMoveVariantsAreDistinguished() {
        assertEquals(
            "Checkmate — the strongest possible move.",
            explain(MoveQuality.BEST, wasBest = true, checkmate = true)
        )
        assertEquals(
            "Best move — the engine agrees.",
            explain(MoveQuality.BEST, wasBest = true)
        )
        assertEquals(
            "Best move — nothing stronger was found.",
            explain(MoveQuality.BEST)
        )
    }

    @Test
    fun sacrificeExplainsTheIdea() {
        val text = explain(MoveQuality.SACRIFICE)
        assertTrue(text.startsWith("Sacrifice"))
        assertTrue(text.contains("stays sound"))
    }

    @Test
    fun pawnFormattingNeverUsesLocaleSeparators() {
        assertEquals("0.0", MoveExplanations.pawns(0))
        assertEquals("0.4", MoveExplanations.pawns(45))
        assertEquals("1.2", MoveExplanations.pawns(123))
        assertEquals("4.0", MoveExplanations.pawns(400))
    }
}
