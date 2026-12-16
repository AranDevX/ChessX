package com.example.chessx.pgn

/**
 * A small, dependency-free PGN (Portable Game Notation) reader.
 *
 * A PGN game has two parts:
 *
 *  1. Tag pairs / headers, for example:
 *     [White "Magnus Carlsen"]
 *     [Black "Hikaru Nakamura"]
 *     [Result "1-0"]
 *
 *  2. The move text, for example:
 *     1. e4 e5 2. Nf3 Nc6 1-0
 *
 * This parser keeps the headers and the SAN moves (e4, Nf3, O-O, ...).
 * Comments, variations and annotations are removed because the app only
 * needs the clean move list for now.
 */

/** One parsed game: its headers and its moves in order. */
data class PgnGame(
    val headers: Map<String, String>,
    val moves: List<String>
) {
    val white: String
        get() = headers["White"]?.takeIf { it.isNotBlank() } ?: "Unknown"

    val black: String
        get() = headers["Black"]?.takeIf { it.isNotBlank() } ?: "Unknown"

    val result: String
        get() = headers["Result"]?.takeIf { it.isNotBlank() } ?: "*"

    val event: String?
        get() = headers["Event"]?.takeIf { it.isNotBlank() && it != "?" }

    val date: String?
        get() = headers["Date"]?.takeIf { it.isNotBlank() && it != "????.??.??" }

    val site: String?
        get() = headers["Site"]?.takeIf { it.isNotBlank() && it != "?" }

    /**
     * True when the game does not start from the normal starting position with
     * White to move. A [FEN] header whose second field is "b" means Black moves first.
     */
    val startsWithBlack: Boolean
        get() = headers["FEN"]
            ?.split(' ')
            ?.getOrNull(1)
            ?.equals("b", ignoreCase = true) == true

    /** Groups the flat move list into numbered rows like "1. e4 e5". */
    fun movePairs(): List<MovePair> {
        val pairs = mutableListOf<MovePair>()
        var index = 0
        var number = 1

        if (startsWithBlack && moves.isNotEmpty()) {
            pairs += MovePair(number = 1, white = null, black = moves[0])
            index = 1
            number = 2
        }

        while (index < moves.size) {
            pairs += MovePair(
                number = number,
                white = moves.getOrNull(index),
                black = moves.getOrNull(index + 1)
            )
            index += 2
            number++
        }
        return pairs
    }
}

/** One row of the move list: the move number plus White's and Black's moves. */
data class MovePair(
    val number: Int,
    val white: String?,
    val black: String?
)

/** The two possible outcomes of trying to read a PGN. */
sealed interface PgnParseResult {
    data class Success(val game: PgnGame) : PgnParseResult
    data class Failure(val message: String) : PgnParseResult
}

object PgnParser {

    /** Matches one header line such as: [White "Magnus Carlsen"] */
    private val HEADER_REGEX = Regex("""^\[(\w+)\s+"((?:[^"\\]|\\.)*)"\]$""")

    /** Tokens that mark the end of a game, not real moves. */
    private val RESULT_TOKENS = setOf("1-0", "0-1", "1/2-1/2", "½-½", "*")

    /** Removes a leading move number, e.g. "12..." or "3.e4" -> "". */
    private val MOVE_NUMBER_REGEX = Regex("""^\d+\.+""")

    /** Used to check that text without headers still contains numbered moves. */
    private val HAS_MOVE_NUMBER_REGEX = Regex("""\d+\.""")

    /** Removes Numeric Annotation Glyphs such as $1, $14. */
    private val NAG_REGEX = Regex("""\$\d+""")

    /**
     * Reads PGN text and returns either a [PgnGame] or a readable error message.
     * This never throws: bad input simply becomes a [PgnParseResult.Failure].
     */
    fun parse(text: String): PgnParseResult {
        val cleanedText = text.removePrefix("\uFEFF") // strip a UTF-8 byte-order mark
        if (cleanedText.isBlank()) {
            return PgnParseResult.Failure("The PGN text is empty. Paste a game first.")
        }

        val (headers, moveText) = splitHeadersAndMoves(cleanedText)
        val moves = extractMoves(moveText)

        if (headers.isEmpty() && moves.isEmpty()) {
            return PgnParseResult.Failure(
                "No PGN headers or moves were found. A PGN starts with headers " +
                    "like [White \"...\"] followed by moves like 1. e4 e5."
            )
        }

        // Text with no headers is only accepted when it contains numbered moves,
        // otherwise any random sentence would look like a "game".
        if (headers.isEmpty() && !HAS_MOVE_NUMBER_REGEX.containsMatchIn(moveText)) {
            return PgnParseResult.Failure(
                "This does not look like a PGN. A PGN starts with headers like " +
                    "[White \"...\"] or with numbered moves like 1. e4 e5."
            )
        }

        return PgnParseResult.Success(PgnGame(headers = headers, moves = moves))
    }

    /**
     * Walks the top of the text and collects header lines until the first
     * non-header line. Everything from there on is move text.
     */
    private fun splitHeadersAndMoves(text: String): Pair<Map<String, String>, String> {
        val headers = linkedMapOf<String, String>()
        val lines = text.lines()
        var index = 0

        while (index < lines.size) {
            val line = lines[index].trim()

            // Blank lines and "%" escape lines are allowed between headers.
            if (line.isEmpty() || line.startsWith("%")) {
                index++
                continue
            }

            val match = HEADER_REGEX.matchEntire(line) ?: break
            headers[match.groupValues[1]] = unescape(match.groupValues[2])
            index++
        }

        val moveText = lines.drop(index)
            .takeWhile { !it.trimStart().startsWith("[") } // stop at the next game's headers
            .joinToString("\n")
        return headers to moveText
    }

    /** Turns raw move text into a list of clean SAN moves. */
    private fun extractMoves(moveText: String): List<String> {
        // 1. Drop "%" escape lines.
        val withoutEscapeLines = moveText.lines()
            .filterNot { it.trimStart().startsWith("%") }
            .joinToString("\n")

        // 2. Remove {comments} (may contain nested braces).
        val withoutBraceComments = removeDelimited(withoutEscapeLines, '{', '}')

        // 3. Remove ; line comments.
        val withoutLineComments = withoutBraceComments.lines()
            .joinToString("\n") { it.substringBefore(";") }

        // 4. Remove (variations), including nested ones.
        val withoutVariations = removeDelimited(withoutLineComments, '(', ')')

        // 5. Remove NAGs like $1.
        val withoutNags = NAG_REGEX.replace(withoutVariations, " ")

        // 6. Split on whitespace and clean each token.
        return withoutNags
            .split(Regex("""\s+"""))
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .map { MOVE_NUMBER_REGEX.replace(it, "") }
            .filter { it.isNotEmpty() && it !in RESULT_TOKENS }
            .map { it.trimEnd('!', '?') } // "e4!?" -> "e4"
            .filter { it.isNotEmpty() }
    }

    /**
     * Removes everything between [open] and [close], keeping the text outside.
     * Supports nesting, so "{outer {inner} still outer}" is fully removed.
     */
    private fun removeDelimited(text: String, open: Char, close: Char): String {
        val result = StringBuilder(text.length)
        var depth = 0
        for (character in text) {
            when (character) {
                open -> depth++
                close -> if (depth > 0) depth-- else result.append(character)
                else -> if (depth == 0) result.append(character)
            }
        }
        return result.toString()
    }

    /** Undoes PGN string escapes inside a header value. */
    private fun unescape(value: String): String =
        value.replace("\\\"", "\"").replace("\\\\", "\\")
}
