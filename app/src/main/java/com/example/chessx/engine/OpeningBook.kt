package com.example.chessx.engine

/**
 * One line of opening theory: an ECO code, a human name, and the moves that
 * reach it (in SAN, from the standard starting position).
 */
data class OpeningEntry(
    val eco: String,
    val name: String,
    val moves: List<String>
)

/**
 * Recognises the opening of a game from its move list.
 *
 * The book is a plain text file of theory lines (see
 * `assets/openings/openings.tsv`). Every line is split into prefixes, so a game
 * can be matched one move at a time: "e4 e5 Nf3" is book if any line starts
 * with those moves.
 *
 * Two questions are answered:
 *  - [bookLength]: how many of the game's first moves are still theory. Moves
 *    up to that point are not the player's own idea, so the review should not
 *    grade them like a real mistake.
 *  - [lineFor]: the deepest named opening that the game has reached, which is
 *    what the review card shows ("Italian Game: Giuoco Piano (C50)").
 *
 * Only straight transpositions along the played move order are recognised: the
 * book is matched move by move, not searched for an equivalent position reached
 * by a different order. That is enough to recognise openings in practice and
 * keeps the lookup instant.
 */
class OpeningBook private constructor(
    /** Prefix of a theory line, in normalised SAN, mapped to its opening. */
    private val byPrefix: Map<String, OpeningEntry>
) {

    /** Number of opening moves at the start of [sanMoves] that are theory. */
    fun bookLength(sanMoves: List<String>): Int {
        var matched = 0
        val prefix = StringBuilder()
        for ((index, san) in sanMoves.withIndex()) {
            val move = normalise(san)
            if (move.isEmpty()) break
            if (index > 0) prefix.append(' ')
            prefix.append(move)
            if (!byPrefix.containsKey(prefix.toString())) break
            matched = index + 1
        }
        return matched
    }

    /** The deepest opening whose full move list is a prefix of [sanMoves]. */
    fun lineFor(sanMoves: List<String>): OpeningEntry? {
        var found: OpeningEntry? = null
        val prefix = StringBuilder()
        for ((index, san) in sanMoves.withIndex()) {
            val move = normalise(san)
            if (move.isEmpty()) break
            if (index > 0) prefix.append(' ')
            prefix.append(move)
            found = byPrefix[prefix.toString()] ?: break
        }
        return found
    }

    companion object {

        /** A book with no lines: nothing is ever recognised. */
        fun empty(): OpeningBook = OpeningBook(emptyMap())

        /**
         * Reads the tab-separated book format:
         *
         *     eco <TAB> name <TAB> move move move ...
         *
         * Blank lines and lines without three columns are skipped, so a
         * half-finished file can never crash the app.
         */
        fun parse(text: String): OpeningBook {
            val lines = HashMap<String, OpeningEntry>()
            for (raw in text.lineSequence()) {
                val line = raw.trim()
                if (line.isEmpty() || line.startsWith("#")) continue
                val columns = line.split('\t')
                if (columns.size < 3) continue

                val eco = columns[0].trim()
                val name = columns[1].trim()
                val moves = columns[2]
                    .trim()
                    .split(' ')
                    .filter { it.isNotBlank() }
                    .map { normalise(it) }
                if (eco.isEmpty() || name.isEmpty() || moves.isEmpty()) continue

                val entry = OpeningEntry(eco = eco, name = name, moves = moves)
                // Store every prefix of the line, so a game that stops in the
                // middle of a known opening is still recognised.
                val prefix = StringBuilder()
                for ((index, move) in moves.withIndex()) {
                    if (index > 0) prefix.append(' ')
                    prefix.append(move)
                    lines.putIfAbsent(prefix.toString(), entry)
                }
            }
            return OpeningBook(lines)
        }

        /**
         * Folds a move into the form used by the book: no check/mate marks, no
         * "=" in promotions, and "0-0" written like "O-O", so a game's SAN and
         * a book line always compare equal.
         */
        fun normalise(san: String): String {
            var text = san.trim()
            if (text.isEmpty()) return text
            text = text.removeSuffix("e.p.").trim()
            text = text.replace('0', 'O')
            text = text.trimEnd('+', '#', '!', '?', ' ')
            text = text.replace("=", "")
            return text
        }
    }
}
