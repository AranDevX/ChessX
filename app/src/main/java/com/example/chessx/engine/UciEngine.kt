package com.example.chessx.engine

import com.example.chessx.chess.Move
import com.example.chessx.chess.MoveGenerator
import com.example.chessx.chess.Position
import com.example.chessx.chess.San
import java.io.File
import java.io.IOException
import java.io.OutputStream
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean

/** The engine did not follow the UCI protocol, or stopped answering. */
class UciException(message: String) : IOException(message)

/** One parsed `info` line of a UCI search. Scores are from the mover's view. */
internal data class UciSearchInfo(
    val depth: Int = 0,
    val scoreCp: Int? = null,
    val mateIn: Int? = null,
    val pv: List<String> = emptyList()
) {
    /** The score as a number, with mates converted to large centipawn values. */
    fun sideScore(): Int? {
        mateIn?.let { moves ->
            return if (moves >= 0) {
                MATE_SCORE - 2 * moves + 1
            } else {
                -MATE_SCORE - 2 * moves - 1
            }
        }
        return scoreCp
    }
}

/**
 * Reads a line such as
 * `info depth 14 seldepth 18 multipv 1 score cp 34 nodes 1234 pv e2e4 e7e5`.
 * Returns null for lines that are not search information (for example
 * `info string ...`).
 */
internal fun parseUciInfo(line: String): UciSearchInfo? {
    if (!line.startsWith("info ")) return null

    val tokens = line.split(' ')
    var depth = 0
    var scoreCp: Int? = null
    var mateIn: Int? = null
    val pv = mutableListOf<String>()

    var index = 1
    while (index < tokens.size) {
        when (tokens[index]) {
            "depth" -> {
                depth = tokens.getOrNull(index + 1)?.toIntOrNull() ?: depth
                index += 1
            }

            "score" -> when (tokens.getOrNull(index + 1)) {
                "cp" -> {
                    scoreCp = tokens.getOrNull(index + 2)?.toIntOrNull()
                    index += 2
                }

                "mate" -> {
                    mateIn = tokens.getOrNull(index + 2)?.toIntOrNull()
                    index += 2
                }
            }

            "pv" -> {
                // The principal variation is everything to the right of "pv".
                pv += tokens.subList(minOf(index + 1, tokens.size), tokens.size)
                index = tokens.size
            }
        }
        index += 1
    }

    if (depth == 0 && scoreCp == null && mateIn == null && pv.isEmpty()) return null
    return UciSearchInfo(depth = depth, scoreCp = scoreCp, mateIn = mateIn, pv = pv)
}

/**
 * Talks to a chess engine over the Universal Chess Interface (UCI).
 *
 * The bundled Stockfish binary is started as a normal child process. Commands
 * are written to its standard input and every line it prints is collected by a
 * small reader thread, so the UI thread never blocks on the process. [analyse]
 * then waits for the `bestmove` line that belongs to its `go` command.
 *
 * A [UciEngine] is not thread-safe: call [analyse] from one background thread
 * at a time, as [GameAnalyzer] does.
 */
class UciEngine private constructor(
    private val process: Process,
    private val depthLimit: Int,
    private val moveTimeMs: Long,
    threads: Int,
    hashMb: Int,
    fallbackName: String
) : AnalysisEngine {

    companion object {
        /** How long the engine may take to answer `uci` and `isready`. */
        const val START_TIMEOUT_MS = 30_000L

        /** Extra time on top of the `movetime` limit before a search is declared stuck. */
        private const val SEARCH_TIMEOUT_MARGIN_MS = 15_000L

        /** Marks the end of the engine's output queue. */
        private const val END_OF_OUTPUT = "\u0000end"

        /**
         * Starts [binary] and performs the UCI handshake.
         *
         * @throws IOException when the file cannot be executed.
         * @throws UciException when the handshake fails or times out.
         */
        fun start(
            binary: File,
            depth: Int,
            moveTimeMs: Long,
            threads: Int = 2,
            hashMb: Int = 64
        ): UciEngine {
            val builder = ProcessBuilder(binary.absolutePath)
                .directory(binary.parentFile)
            builder.environment()["LD_LIBRARY_PATH"] = binary.parentFile?.absolutePath.orEmpty()
            return start(builder, depth, moveTimeMs, threads, hashMb, "UCI engine")
        }

        /**
         * Like [start], but takes a prepared [ProcessBuilder]. This keeps the
         * protocol client testable on a normal computer, where a tiny fake UCI
         * engine written in Kotlin can be started instead of the Android binary.
         */
        internal fun start(
            builder: ProcessBuilder,
            depth: Int,
            moveTimeMs: Long,
            threads: Int = 1,
            hashMb: Int = 16,
            fallbackName: String = "UCI engine"
        ): UciEngine {
            // Merge stderr into stdout: a broken engine often explains itself
            // there, and one stream is enough to keep drained.
            builder.redirectErrorStream(true)
            val process = builder.start()
            return try {
                UciEngine(process, depth, moveTimeMs, threads, hashMb, fallbackName)
            } catch (error: Throwable) {
                process.destroy()
                throw error
            }
        }
    }

    /** Every line the engine prints, consumed by [awaitLine]. */
    private val output = LinkedBlockingQueue<String>()

    private val readerThread = Thread(
        { readOutput() },
        "chessx-uci-reader"
    ).apply {
        isDaemon = true
        start()
    }

    /** Set once [close] has sent `quit`; prevents double cleanup. */
    private val closing = AtomicBoolean(false)

    @Volatile
    private var closed = false

    override var name: String = fallbackName
        private set

    init {
        try {
            send("uci")
            awaitLine(START_TIMEOUT_MS) { line ->
                if (line.startsWith("id name ")) {
                    name = line.removePrefix("id name ").trim().ifEmpty { fallbackName }
                }
                line == "uciok"
            }

            // Ask for a little more strength than the defaults. Unknown
            // options are ignored by engines that do not implement them.
            send("setoption name Threads value $threads")
            send("setoption name Hash value $hashMb")
            send("setoption name UCI_AnalyseMode value true")
            send("isready")
            awaitLine(START_TIMEOUT_MS) { it == "readyok" }

            send("ucinewgame")
            send("isready")
            awaitLine(START_TIMEOUT_MS) { it == "readyok" }
        } catch (error: Throwable) {
            close()
            throw error
        }
    }

    override fun analyse(position: Position, extraMoves: List<Move>): EngineEvaluation {
        if (closed) throw UciException("the engine has already been closed")

        // Checkmate or stalemate: the engine has nothing to search. Answering
        // directly also avoids calling `go` in a terminal position.
        if (MoveGenerator.legalMoves(position).isEmpty()) {
            val sideScore = if (MoveGenerator.isInCheck(position)) -MATE_SCORE else 0
            return whiteEvaluation(position, sideScore, bestMove = null, depth = 0)
        }

        send("position fen ${position.toFen()}")

        val search = StringBuilder("go depth ").append(depthLimit)
        if (moveTimeMs > 0) search.append(" movetime ").append(moveTimeMs)
        send(search.toString())

        var bestMoveText: String? = null
        var bestInfo: UciSearchInfo? = null
        awaitLine(searchTimeoutMs()) { line ->
            if (line.startsWith("bestmove")) {
                bestMoveText = line.split(' ')
                    .getOrNull(1)
                    ?.takeUnless { it == "(none)" || it == "0000" }
                true
            } else {
                val info = parseUciInfo(line)
                // Keep the last line that actually contains a score; depth
                // grows during iterative deepening, so that is the deepest one.
                if (info != null && info.sideScore() != null) bestInfo = info
                false
            }
        }

        val info = bestInfo
        val bestMove = bestMoveText?.let { San.parse(position, it) }
        return whiteEvaluation(
            position = position,
            sideScore = info?.sideScore() ?: 0,
            bestMove = bestMove,
            depth = info?.depth ?: 0
        )
    }

    /** Sends `quit` and makes sure the child process is gone. */
    override fun close() {
        if (!closing.compareAndSet(false, true)) return
        closed = true
        try {
            send("quit")
        } catch (_: Exception) {
            // The process may already be gone; nothing left to do.
        }
        // Process.waitFor(timeout) is only available from Android 8 (API 26),
        // while this app supports API 24, so poll exitValue() instead.
        if (!waitForExit(1_000)) process.destroy()
        readerThread.interrupt()
    }

    /** True when the process ended within [timeoutMs]. */
    private fun waitForExit(timeoutMs: Long): Boolean {
        val deadline = System.nanoTime() + timeoutMs * 1_000_000
        while (System.nanoTime() < deadline) {
            try {
                process.exitValue()
                return true
            } catch (_: IllegalThreadStateException) {
                try {
                    Thread.sleep(20)
                } catch (_: InterruptedException) {
                    Thread.currentThread().interrupt()
                    return false
                }
            }
        }
        return false
    }

    // ------------------------------------------------------------------
    // Protocol plumbing
    // ------------------------------------------------------------------

    private fun searchTimeoutMs(): Long =
        if (moveTimeMs > 0) moveTimeMs + SEARCH_TIMEOUT_MARGIN_MS else 120_000L

    @Synchronized
    private fun send(command: String) {
        val stream: OutputStream = process.outputStream
        try {
            stream.write((command + "\n").toByteArray(Charsets.UTF_8))
            stream.flush()
        } catch (error: IOException) {
            throw UciException("could not send \"$command\" to the engine: ${error.message}")
        }
    }

    /**
     * Waits for output lines until [handle] returns true. Throws [UciException]
     * when the engine exits or stays silent for too long.
     */
    private inline fun awaitLine(timeoutMs: Long, crossinline handle: (String) -> Boolean) {
        val deadline = System.nanoTime() + timeoutMs * 1_000_000
        while (true) {
            val remaining = deadline - System.nanoTime()
            if (remaining <= 0) throw UciException("the engine did not answer in ${timeoutMs}ms")
            val line = output.poll(remaining, TimeUnit.NANOSECONDS)
                ?: throw UciException("the engine did not answer in ${timeoutMs}ms")
            if (line == END_OF_OUTPUT) throw UciException("the engine stopped unexpectedly")
            if (handle(line)) return
        }
    }

    /** Runs on [readerThread]: moves every printed line onto [output]. */
    private fun readOutput() {
        try {
            process.inputStream.bufferedReader().useLines { lines ->
                for (line in lines) output.put(line)
            }
        } catch (_: Exception) {
            // The stream closes when the process is destroyed; expected on close.
        } finally {
            output.offer(END_OF_OUTPUT)
        }
    }
}
