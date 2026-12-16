package com.example.chessx.engine

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** Checks opening recognition: prefix matching, normalisation and the real data. */
class OpeningBookTest {

    private val sample = """
        C50	Italian Game	e4 e5 Nf3 Nc6 Bc4
        C50	Italian Game: Giuoco Piano	e4 e5 Nf3 Nc6 Bc4 Bc5
        B01	Scandinavian Defense	e4 d5
    """.trimIndent()

    private fun sampleBook(): OpeningBook = OpeningBook.parse(sample)

    @Test
    fun countsTheBookPrefixOfAGame() {
        val book = sampleBook()
        assertEquals(5, book.bookLength(listOf("e4", "e5", "Nf3", "Nc6", "Bc4")))
        assertEquals(6, book.bookLength(listOf("e4", "e5", "Nf3", "Nc6", "Bc4", "Bc5")))
        assertEquals(2, book.bookLength(listOf("e4", "d5")))
        assertEquals(0, book.bookLength(listOf("d4")))
        assertEquals(0, book.bookLength(emptyList()))
    }

    @Test
    fun stopsAtTheFirstMoveThatIsNotTheory() {
        val book = sampleBook()
        assertEquals(6, book.bookLength(listOf("e4", "e5", "Nf3", "Nc6", "Bc4", "Bc5", "h3")))
        // 2...d6 leaves the sample book after White's second move.
        assertEquals(3, book.bookLength(listOf("e4", "e5", "Nf3", "d6")))
    }

    @Test
    fun namesTheDeepestReachedLine() {
        val book = sampleBook()
        assertEquals("Italian Game: Giuoco Piano", book.lineFor(
            listOf("e4", "e5", "Nf3", "Nc6", "Bc4", "Bc5")
        )?.name)
        // Leaving the book still tells us which opening was played.
        assertEquals("Italian Game", book.lineFor(
            listOf("e4", "e5", "Nf3", "Nc6", "Bc4", "h6")
        )?.name)
        assertNull(book.lineFor(listOf("d4", "d5")))
    }

    @Test
    fun foldsCheckMateAndPromotionMarks() {
        assertEquals("Qxf7", OpeningBook.normalise("Qxf7#"))
        assertEquals("Bb5", OpeningBook.normalise("Bb5+"))
        assertEquals("e8Q", OpeningBook.normalise("e8=Q"))
        assertEquals("O-O", OpeningBook.normalise("0-0"))
        assertEquals("O-O-O", OpeningBook.normalise("0-0-0+"))
    }

    @Test
    fun matchesCheckSuffixesFromARealGame() {
        val book = sampleBook()
        // A game's SAN carries "+", the book does not.
        assertEquals(5, book.bookLength(listOf("e4", "e5", "Nf3", "Nc6", "Bc4+")))
    }

    @Test
    fun ignoresMalformedLines() {
        val book = OpeningBook.parse(
            """
            not a book line
            C50	Only two columns
            	no eco	Nh3
            A00	Amar Opening	Nh3
            """.trimIndent()
        )
        assertEquals(1, book.bookLength(listOf("Nh3")))
        assertEquals("Amar Opening", book.lineFor(listOf("Nh3"))?.name)
    }

    @Test
    fun emptyBookRecognisesNothing() {
        val book = OpeningBook.empty()
        assertEquals(0, book.bookLength(listOf("e4", "e5")))
        assertNull(book.lineFor(listOf("e4", "e5")))
    }

    @Test
    fun bundledBookContainsRealOpenings() {
        val file = listOf(
            File("src/main/assets/openings/openings.tsv"),
            File("app/src/main/assets/openings/openings.tsv")
        ).firstOrNull { it.exists() }
        assertNotNull("openings.tsv should ship with the app", file)

        val book = OpeningBook.parse(file!!.readText())
        val ruyLopez = book.lineFor(
            listOf("e4", "e5", "Nf3", "Nc6", "Bb5")
        )
        assertNotNull("1.e4 e5 2.Nf3 Nc6 3.Bb5 must be recognised", ruyLopez)
        assertTrue(
            "expected a Ruy Lopez line, got ${ruyLopez?.name}",
            ruyLopez!!.name.startsWith("Ruy Lopez")
        )
        assertTrue("book should be long enough for real games", book.bookLength(
            listOf(
                "e4", "e5", "Nf3", "Nc6", "Bb5", "a6", "Ba4", "Nf6",
                "O-O", "Be7", "Re1", "b5", "Bb3", "d6", "c3", "O-O", "h3"
            )
        ) >= 10)
    }
}
