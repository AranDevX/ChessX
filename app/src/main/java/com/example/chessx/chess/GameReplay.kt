package com.example.chessx.chess

import com.example.chessx.pgn.PgnGame

/**
 * One step of a game.
 *
 * [move] and [san] describe the move that reached [position]. Step 0 (the
 * starting position) has both set to null.
 */
data class GameStep(
    val move: Move?,
    val san: String?,
    val position: Position
)

/** The result of playing the SAN moves of a PGN from its starting position. */
data class GameTimeline(
    val steps: List<GameStep>,
    /** A readable note when the FEN header or a move could not be replayed. */
    val error: String? = null
) {
    val lastIndex: Int get() = steps.lastIndex
}

object GameReplay {

    /**
     * Plays every move of [game] through the rules engine and records the
     * position after each move. If a move is illegal the replay stops there
     * and [GameTimeline.error] explains what happened.
     */
    fun replay(game: PgnGame): GameTimeline {
        var fenError: String? = null
        var position = Position.INITIAL

        val fenHeader = game.headers["FEN"]?.takeIf { it.isNotBlank() }
        if (fenHeader != null) {
            val fromFen = Position.fromFen(fenHeader)
            if (fromFen != null) {
                position = fromFen
            } else {
                fenError = "The FEN header could not be read, so the board starts from the normal position."
            }
        }

        val steps = mutableListOf(GameStep(move = null, san = null, position = position))
        var moveError: String? = null

        for ((index, sanText) in game.moves.withIndex()) {
            val move = San.parse(position, sanText)
            if (move == null) {
                moveError = "Replay stopped at move ${index + 1} (\"$sanText\"): " +
                    "that move is not legal in this position."
                break
            }
            val san = San.toSan(position, move)
            position = position.apply(move)
            steps += GameStep(move = move, san = san, position = position)
        }

        val error = listOfNotNull(fenError, moveError).joinToString("\n").ifBlank { null }
        return GameTimeline(steps = steps, error = error)
    }
}
