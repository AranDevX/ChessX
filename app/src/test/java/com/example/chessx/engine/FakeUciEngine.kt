package com.example.chessx.engine

/**
 * A tiny UCI-speaking program used only by [UciEngineTest].
 *
 * It is not a chess engine: it always answers with the hard-coded move e2e4
 * and a score of +0.42. That is enough to test the protocol client on a normal
 * computer, where the Android Stockfish binary cannot run.
 */
object FakeUciEngine {

    @JvmStatic
    fun main(args: Array<String>) {
        val input = System.`in`.bufferedReader()
        val output = System.out
        var fen = ""

        while (true) {
            val line = input.readLine() ?: return
            when {
                line == "uci" -> {
                    output.println("id name FakeFish 1.0")
                    output.println("id author ChessX tests")
                    output.println("option name Threads type spin default 1 min 1 max 128")
                    output.println("uciok")
                }

                line == "isready" -> output.println("readyok")
                line == "ucinewgame" -> fen = ""
                line.startsWith("position fen ") -> fen = line.removePrefix("position fen ")

                line.startsWith("go") -> {
                    // Deliberately send an early shallow line and then a deeper
                    // one, so the client has to keep the last score it saw.
                    output.println("info depth 1 score cp 10 pv e2e4")
                    output.println(
                        "info depth 5 seldepth 7 multipv 1 score cp 42 nodes 99 " +
                            "nps 1000 time 1 pv e2e4 e7e5"
                    )
                    output.println("bestmove e2e4 ponder e7e5")
                }

                line == "quit" -> return
            }
            output.flush()
        }
    }
}
