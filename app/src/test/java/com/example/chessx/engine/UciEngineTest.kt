package com.example.chessx.engine

import com.example.chessx.chess.Position
import com.example.chessx.chess.San
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * Tests the UCI client against [FakeUciEngine], a small program started as a
 * child JVM. The real Stockfish binary is ARM-only, so it cannot run in these
 * JVM tests; the protocol handling is the same for both.
 */
class UciEngineTest {

    private fun javaExecutable(): String {
        val home = File(System.getProperty("java.home")!!)
        val withExe = File(home, "bin/java.exe")
        return if (withExe.isFile) withExe.absolutePath else File(home, "bin/java").absolutePath
    }

    private fun startFake(): UciEngine = UciEngine.start(
        builder = ProcessBuilder(
            javaExecutable(),
            "-cp",
            System.getProperty("java.class.path"),
            "com.example.chessx.engine.FakeUciEngine"
        ),
        depth = 5,
        moveTimeMs = 0,
        threads = 1,
        hashMb = 1
    )

    @Test
    fun readsTheEngineNameFromTheHandshake() {
        startFake().use { engine ->
            assertEquals("FakeFish 1.0", engine.name)
        }
    }

    @Test
    fun returnsTheBestMoveScoreAndDepth() {
        startFake().use { engine ->
            val evaluation = engine.analyse(Position.INITIAL)

            assertEquals(San.parse(Position.INITIAL, "e2e4"), evaluation.bestMove)
            assertEquals(42, evaluation.scoreCp)
            assertEquals(5, evaluation.depth)
            assertNull(evaluation.mateIn)
            assertTrue("UCI cannot score extra moves", evaluation.moveScores.isEmpty())
        }
    }

    @Test
    fun reportsScoresFromWhitesPointOfView() {
        // The fake engine always says +42 for the side to move; with Black to
        // move that must become -42 for White.
        val blackToMove = Position.fromFen(
            "rnbqkbnr/pppppppp/8/8/8/8/PPPPPPPP/RNBQKBNR b KQkq - 0 1"
        )!!

        startFake().use { engine ->
            assertEquals(-42, engine.analyse(blackToMove).scoreCp)
        }
    }

    @Test
    fun answersTerminalPositionsWithoutSearching() {
        val checkmate = Position.fromFen("R5k1/5ppp/8/8/8/8/5PPP/6K1 b - - 1 1")!!
        val stalemate = Position.fromFen("7k/5Q2/6K1/8/8/8/8/8 b - - 0 1")!!

        startFake().use { engine ->
            val mate = engine.analyse(checkmate)
            assertNull(mate.bestMove)
            assertEquals(0, mate.mateIn)
            assertEquals(MATE_SCORE, mate.scoreCp)

            val draw = engine.analyse(stalemate)
            assertNull(draw.bestMove)
            assertNull(draw.mateIn)
            assertEquals(0, draw.scoreCp)
        }
    }

    @Test
    fun refusesToSearchAfterClose() {
        val engine = startFake()
        engine.close()
        engine.close() // closing twice must be harmless

        assertThrows(UciException::class.java) {
            engine.analyse(Position.INITIAL)
        }
    }
}
