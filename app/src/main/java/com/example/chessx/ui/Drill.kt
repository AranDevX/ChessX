package com.example.chessx.ui

import com.example.chessx.chess.Color
import com.example.chessx.chess.GameStep
import com.example.chessx.chess.Move
import com.example.chessx.engine.GameAnalysis
import com.example.chessx.engine.MoveQuality
import com.example.chessx.engine.MoveReview

/**
 * Puzzle drill: the reviewer's biggest mistakes, replayed one at a time.
 *
 * Everything here is plain Kotlin so it can be unit-tested without Android:
 * the screen only draws [DrillState] and forwards taps to it.
 */

/**
 * True when replaying [review] would make a fair puzzle.
 *
 * Only mistakes and blunders are worth replaying, and a move the engine would
 * have played itself is never offered: the search walked into the same trouble,
 * so "find a better move" would have no answer. The web app uses the same rule.
 */
fun canPractise(review: MoveReview): Boolean =
    (review.quality == MoveQuality.MISTAKE || review.quality == MoveQuality.BLUNDER) &&
        !review.wasBestMove

/**
 * One puzzle taken from a game review: a move that lost something, the engine's
 * answer in the position before it, and where it sits in the move list.
 */
data class DrillPuzzle(
    /** Index in the reviewed timeline whose move is being retried. */
    val stepIndex: Int,
    /** "13. Rxd7" or "13... Nbd7". */
    val label: String,
    /** The move the player actually played, e.g. "Rxd7". */
    val playedSan: String,
    val quality: MoveQuality,
    /** The engine's move in the position before the mistake. Always legal there. */
    val bestMove: Move,
    /** SAN of [bestMove], for the verdict text. */
    val bestSan: String?
)

/**
 * The puzzles for [analysis], hardest first as the review lists them.
 *
 * A puzzle needs the engine's move to compare against, so moves reviewed
 * without one are skipped instead of producing an unanswerable question.
 */
fun drillPuzzles(
    analysis: GameAnalysis,
    steps: List<GameStep>,
    limit: Int = 5
): List<DrillPuzzle> = analysis.reviews.mapIndexedNotNull { index, review ->
    if (review == null || !canPractise(review)) {
        return@mapIndexedNotNull null
    }
    val step = steps.getOrNull(index) ?: return@mapIndexedNotNull null
    val before = steps.getOrNull(index - 1)?.position ?: return@mapIndexedNotNull null
    val analysisBefore = analysis.positions.getOrNull(index - 1) ?: return@mapIndexedNotNull null
    val bestMove = analysisBefore.bestMove ?: return@mapIndexedNotNull null
    // Defensive: a move cannot be its own "better" answer.
    if (bestMove == step.move) return@mapIndexedNotNull null

    val dots = if (before.sideToMove == Color.BLACK) "..." else "."
    DrillPuzzle(
        stepIndex = index,
        label = "${before.fullmoveNumber}$dots ${step.san.orEmpty()}",
        playedSan = step.san.orEmpty(),
        quality = review.quality,
        bestMove = bestMove,
        bestSan = analysisBefore.bestSan
    )
}.take(limit)

/**
 * How far the player is through the drill.
 *
 * [index] points at the puzzle on the board; it equals the number of puzzles
 * once the last one has been answered and "Next" was pressed, which is
 * [finished]. The board itself is owned by the screen, not by this class.
 */
data class DrillState(
    val puzzles: List<DrillPuzzle>,
    val index: Int = 0,
    /** How many engine moves the player has found so far. */
    val correct: Int = 0,
    /** The SAN the player played for the current puzzle, or null before answering. */
    val answeredWith: String? = null,
    val wasCorrect: Boolean = false
) {
    val current: DrillPuzzle? get() = puzzles.getOrNull(index)
    val total: Int get() = puzzles.size
    val finished: Boolean get() = current == null
    val answered: Boolean get() = answeredWith != null
    val isLast: Boolean get() = index == puzzles.lastIndex

    /**
     * Records the player's answer. Further moves in the same puzzle are ignored,
     * so an extra tap cannot turn one answer into two.
     */
    fun answer(move: Move, san: String): DrillState {
        val puzzle = current ?: return this
        if (answered) return this
        val found = move == puzzle.bestMove
        return copy(
            answeredWith = san,
            wasCorrect = found,
            correct = correct + if (found) 1 else 0
        )
    }

    /** Moves on, or finishes the drill after the last puzzle. */
    fun next(): DrillState = copy(
        index = if (isLast) puzzles.size else index + 1,
        answeredWith = null,
        wasCorrect = false
    )
}

/** "Puzzle 2 of 4 · 1 point", or just the score when the drill is over. */
internal fun drillProgress(state: DrillState): String {
    val points = if (state.correct == 1) "1 point" else "${state.correct} points"
    return if (state.finished) points else "Puzzle ${state.index + 1} of ${state.total} · $points"
}

/** "Find a better move than 13. Rxd7 (blunder).", or null when finished. */
internal fun drillPrompt(state: DrillState): String? {
    val puzzle = state.current ?: return null
    return "Find a better move than ${puzzle.label} (${puzzle.quality.title.lowercase()})."
}

/** What happened after an answer, or null while the puzzle is still open. */
internal fun drillVerdict(state: DrillState): String? {
    val puzzle = state.current ?: return null
    val played = state.answeredWith ?: return null
    if (state.wasCorrect) {
        return "Correct — $played is the engine's move."
    }
    return if (puzzle.bestSan != null) {
        "You played $played. The engine preferred ${puzzle.bestSan}."
    } else {
        "You played $played, which is not the engine's move."
    }
}

/** "Drill complete — you found 2 of 3 engine moves.", or null while running. */
internal fun drillSummary(state: DrillState): String? {
    if (!state.finished) return null
    val moves = if (state.total == 1) "move" else "moves"
    return "Drill complete — you found ${state.correct} of ${state.total} engine $moves."
}
