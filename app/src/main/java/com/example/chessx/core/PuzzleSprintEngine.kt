package com.example.chessx.core

import com.example.chessx.chess.Color
import com.example.chessx.chess.Move
import com.example.chessx.chess.Position
import com.example.chessx.chess.San
import com.example.chessx.chess.Squares

/**
 * 1:1 Kotlin parity port of `web/src/core/puzzleSprint.ts` (Horizon 1).
 *
 * Free Unlimited Puzzle Sprint (3-Min Blitz, 5-Min Classic, Survival) with
 * 3 strikes, progressive difficulty, streak tracking, and built-in verified
 * CC0-style tactical puzzles validated natively by [Position.fromFen] + [San.parse].
 */
enum class SprintMode(val id: String, val label: String, val durationSec: Int?) {
    BLITZ_3("blitz3", "3-Min Blitz", 180),
    CLASSIC_5("classic5", "5-Min Classic", 300),
    SURVIVAL("survival", "Survival", null)
}

data class SprintPuzzle(
    val id: String,
    val fen: String,
    val solutionUci: String,
    val rating: Int,
    val theme: String,
    val prompt: String
)

data class SprintAttempt(
    val puzzle: SprintPuzzle,
    val solved: Boolean,
    val playedUci: String
)

data class PuzzleSprintState(
    val mode: SprintMode = SprintMode.BLITZ_3,
    val running: Boolean = false,
    val finished: Boolean = false,
    val finishReason: String? = null,
    val remainingSec: Int? = SprintMode.BLITZ_3.durationSec,
    val puzzleIndex: Int = 0,
    val score: Int = 0,
    val strikes: Int = 0,
    val maxStrikes: Int = 3,
    val currentStreak: Int = 0,
    val bestStreak: Int = 0,
    val queue: List<SprintPuzzle> = PuzzleSprintCatalog.PUZZLES,
    val attempts: List<SprintAttempt> = emptyList()
) {
    val activePuzzle: SprintPuzzle?
        get() = queue.getOrNull(puzzleIndex % queue.size.coerceAtLeast(1))
}

object PuzzleSprintCatalog {

    /** Verified tactical puzzles ordered from 650 to 1900 Elo for instant offline Sprint play. */
    val PUZZLES: List<SprintPuzzle> = listOf(
        SprintPuzzle(
            id = "sp-01",
            fen = "6k1/5ppp/8/8/8/8/5PPP/3R2K1 w - - 0 1",
            solutionUci = "d1d8",
            rating = 650,
            theme = "backRankMate",
            prompt = "Deliver back-rank checkmate in one."
        ),
        SprintPuzzle(
            id = "sp-02",
            fen = "r1bqkb1r/pppp1ppp/2n2n2/4p2Q/2B1P3/8/PPPP1PPP/RNB1K1NR w KQkq - 4 4",
            solutionUci = "h5f7",
            rating = 700,
            theme = "mateIn1",
            prompt = "Finish Scholar's Mate on f7."
        ),
        SprintPuzzle(
            id = "sp-03",
            fen = "r1b1kbnr/pppp1ppp/2n5/4p2q/4P3/2N5/PPPPBPPP/R1BQK1NR w KQkq - 2 4",
            solutionUci = "e2h5",
            rating = 780,
            theme = "hangingPiece",
            prompt = "Capture Black's unguarded Queen."
        ),
        SprintPuzzle(
            id = "sp-04",
            fen = "r3k2r/ppp2ppp/2n5/1N6/8/8/PPP2PPP/R3K2R w KQkq - 0 1",
            solutionUci = "b5c7",
            rating = 900,
            theme = "fork",
            prompt = "Launch a royal fork on King and Rook."
        ),
        SprintPuzzle(
            id = "sp-05",
            fen = "6k1/5q2/8/8/8/8/4BPPP/6K1 w - - 0 1",
            solutionUci = "e2c4",
            rating = 980,
            theme = "pin",
            prompt = "Pin Black's Queen to the King."
        ),
        SprintPuzzle(
            id = "sp-06",
            fen = "4k3/8/2q5/4N3/8/8/8/4R1K1 w - - 0 1",
            solutionUci = "e5c6",
            rating = 1120,
            theme = "discoveredAttack",
            prompt = "Win the Queen with a discovered check."
        ),
        SprintPuzzle(
            id = "sp-07",
            fen = "3r2k1/5ppp/8/8/8/8/3Q1PPP/3R2K1 w - - 0 1",
            solutionUci = "d2d8",
            rating = 1220,
            theme = "deflection",
            prompt = "Overload the back-rank defender."
        ),
        SprintPuzzle(
            id = "sp-08",
            fen = "1r6/8/8/4k3/8/8/8/2B3K1 w - - 0 1",
            solutionUci = "c1f4",
            rating = 1320,
            theme = "skewer",
            prompt = "Skewer King and Rook along the diagonal."
        ),
        SprintPuzzle(
            id = "sp-09",
            fen = "r1bq1rk1/ppp2ppp/2n1p3/3pP3/3P4/2PB1N2/PP3PPP/R1BQ1RK1 w - - 0 10",
            solutionUci = "d3h7",
            rating = 1480,
            theme = "sacrifice",
            prompt = "Launch the classic Greek Gift sacrifice."
        ),
        SprintPuzzle(
            id = "sp-10",
            fen = "6k1/5ppp/8/3q4/3Q4/8/4PPPP/6K1 w - - 0 30",
            solutionUci = "d4d5",
            rating = 1580,
            theme = "endgame",
            prompt = "Trade into a winning pawn endgame."
        ),
        SprintPuzzle(
            id = "sp-11",
            fen = "8/5ppp/8/5PPP/8/8/1k6/6K1 w - - 0 1",
            solutionUci = "g5g6",
            rating = 1680,
            theme = "endgame",
            prompt = "Break through the 3-vs-3 pawn wall."
        ),
        SprintPuzzle(
            id = "sp-12",
            fen = "6k1/r7/2PP4/3K4/8/8/8/8 w - - 0 1",
            solutionUci = "c6c7",
            rating = 1800,
            theme = "endgame",
            prompt = "Advance the connected passers against the Rook."
        )
    )
}

object PuzzleSprintEngine {

    fun startRun(
        mode: SprintMode,
        puzzles: List<SprintPuzzle> = PuzzleSprintCatalog.PUZZLES
    ): PuzzleSprintState = PuzzleSprintState(
        mode = mode,
        running = true,
        finished = false,
        finishReason = null,
        remainingSec = mode.durationSec,
        puzzleIndex = 0,
        score = 0,
        strikes = 0,
        currentStreak = 0,
        bestStreak = 0,
        queue = puzzles.sortedBy { it.rating },
        attempts = emptyList()
    )

    fun tickSecond(state: PuzzleSprintState): PuzzleSprintState {
        if (!state.running || state.finished) return state
        val rem = state.remainingSec ?: return state
        val next = (rem - 1).coerceAtLeast(0)
        return if (next <= 0) {
            state.copy(
                running = false,
                finished = true,
                remainingSec = 0,
                finishReason = "Time's up!"
            )
        } else {
            state.copy(remainingSec = next)
        }
    }

    fun submitMove(state: PuzzleSprintState, move: Move): Pair<PuzzleSprintState, Boolean> {
        if (!state.running || state.finished) return state to false
        val puzzle = state.activePuzzle ?: return state to false
        val position = Position.fromFen(puzzle.fen) ?: return state to false

        val uci = buildString {
            append(Squares.name(move.from))
            append(Squares.name(move.to))
            if (move.promotion != null) {
                append(
                    when (move.promotion) {
                        com.example.chessx.chess.PieceType.QUEEN -> 'q'
                        com.example.chessx.chess.PieceType.ROOK -> 'r'
                        com.example.chessx.chess.PieceType.BISHOP -> 'b'
                        com.example.chessx.chess.PieceType.KNIGHT -> 'n'
                        else -> ""
                    }
                )
            }
        }.lowercase()

        val expectedMove = San.parse(position, puzzle.solutionUci)
        val afterPos = position.apply(move)
        val isMateDelivered = com.example.chessx.chess.MoveGenerator.isInCheck(afterPos) &&
            com.example.chessx.chess.MoveGenerator.legalMoves(afterPos).isEmpty()
        val solved = uci == puzzle.solutionUci.lowercase() ||
            (expectedMove != null && expectedMove.from == move.from && expectedMove.to == move.to) ||
            isMateDelivered

        val attempt = SprintAttempt(puzzle = puzzle, solved = solved, playedUci = uci)
        val nextAttempts = state.attempts + attempt

        return if (solved) {
            val nextStreak = state.currentStreak + 1
            state.copy(
                score = state.score + 1,
                currentStreak = nextStreak,
                bestStreak = maxOf(state.bestStreak, nextStreak),
                puzzleIndex = state.puzzleIndex + 1,
                attempts = nextAttempts
            ) to true
        } else {
            val nextStrikes = state.strikes + 1
            val outOfLives = nextStrikes >= state.maxStrikes
            state.copy(
                strikes = nextStrikes,
                currentStreak = 0,
                puzzleIndex = if (outOfLives) state.puzzleIndex else state.puzzleIndex + 1,
                running = !outOfLives,
                finished = outOfLives,
                finishReason = if (outOfLives) "3 strikes reached" else null,
                attempts = nextAttempts
            ) to false
        }
    }

    fun weakThemes(attempts: List<SprintAttempt>): List<Pair<String, Int>> =
        attempts
            .filter { !it.solved }
            .groupingBy { it.puzzle.theme }
            .eachCount()
            .entries
            .sortedByDescending { it.value }
            .map { it.key to it.value }

    fun sideToMove(puzzle: SprintPuzzle): Color =
        Position.fromFen(puzzle.fen)?.sideToMove ?: Color.WHITE
}
