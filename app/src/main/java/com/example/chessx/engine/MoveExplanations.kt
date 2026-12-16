package com.example.chessx.engine

/**
 * Turns a review label into one short sentence a beginner can act on.
 *
 * The wording is ours. The idea — never show a grade without saying what went
 * wrong and what was better — is borrowed from how big analysis sites explain
 * their labels.
 */
object MoveExplanations {

    /** Everything the text needs; kept as plain data so it is easy to test. */
    data class Input(
        val quality: MoveQuality,
        /** Centipawns the mover gave up compared with the engine's best move. */
        val lossCp: Int,
        /** The engine's suggested move in the position before the move, in SAN. */
        val bestSan: String? = null,
        /** True when the engine itself picked the played move. */
        val wasBestMove: Boolean = false,
        /** True when the played move ended the game with checkmate. */
        val deliversCheckmate: Boolean = false,
        /**
         * When the position after the move is a forced mate against the mover,
         * the number of moves left. Null when there is no forced mate.
         */
        val forcedMateAgainstMover: Int? = null
    )

    /** One sentence describing the move. Always non-empty. */
    fun describe(input: Input): String {
        val better = input.bestSan?.let { " Better was $it." }.orEmpty()
        return when (input.quality) {
            MoveQuality.BOOK ->
                "Book move — still known opening theory, so it is not graded."
            MoveQuality.BEST ->
                when {
                    input.deliversCheckmate -> "Checkmate — the strongest possible move."
                    input.wasBestMove -> "Best move — the engine agrees."
                    else -> "Best move — nothing stronger was found."
                }
            MoveQuality.GOOD ->
                "Good move." + better
            MoveQuality.INACCURACY ->
                "Inaccuracy — gives up ${pawnText(input.lossCp)}." + better
            MoveQuality.MISTAKE ->
                "Mistake — drops ${pawnText(input.lossCp)}." + better
            MoveQuality.BLUNDER ->
                input.forcedMateAgainstMover?.let { mate ->
                    "Blunder — allows a forced mate in $mate." + better
                } ?: ("Blunder — gives up ${pawnText(input.lossCp)}." + better)
            MoveQuality.SACRIFICE ->
                "Sacrifice — material is offered, but the position stays sound."
        }
    }

    /** "1.2" for 120 centipawns, "0.4" for 40, "4.0" for 400. */
    fun pawns(cp: Int): String {
        val value = cp.coerceAtLeast(0)
        return "${value / 100}.${(value % 100) / 10}"
    }

    /** "a pawn" for one pawn, otherwise "1.2 pawns". Reads like a sentence. */
    private fun pawnText(cp: Int): String =
        if (cp in 95..104) "a pawn" else "${pawns(cp)} pawns"
}
