package com.example.chessx.net

import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL

/**
 * One finished game on Chess.com, with the PGN text the parser can replay.
 *
 * Only the fields the import list needs are kept; unknown fields are ignored.
 */
data class ChessComGame(
    val white: String,
    val whiteRating: Int?,
    val black: String,
    val blackRating: Int?,
    /** "win", "loss", "draw", "agreed", ... as Chess.com reports them. */
    val whiteResult: String?,
    val blackResult: String?,
    /** "bullet", "blitz", "rapid", "daily". */
    val timeClass: String?,
    /** Unix seconds when the game ended. */
    val endTime: Long?,
    val url: String?,
    val pgn: String
) {
    /** "1-0", "0-1", "1/2-1/2" or "*" when the result is not known. */
    val resultText: String
        get() = when {
            whiteResult == "win" -> "1-0"
            blackResult == "win" -> "0-1"
            whiteResult in DRAW_RESULTS || blackResult in DRAW_RESULTS -> "1/2-1/2"
            else -> "*"
        }

    private companion object {
        val DRAW_RESULTS = setOf(
            "agreed",
            "repetition",
            "stalemate",
            "insufficient",
            "50move",
            "timevsinsufficient"
        )
    }
}

/** Something went wrong talking to Chess.com; [message] is ready to show. */
class ChessComException(message: String) : Exception(message)

/**
 * Talks to the public Chess.com API and turns the answers into [ChessComGame]s.
 *
 * The JSON handling and the URL building are plain Kotlin ([ChessCom]) so they
 * can be unit-tested without a network; only [fetch] touches the internet.
 *
 * Chess.com asks API clients to identify themselves and to be gentle: one
 * request for the archive list and at most three monthly archives per lookup.
 */
object ChessCom {

    /** Root of the public API. */
    const val API_ROOT = "https://api.chess.com/pub"

    /** Chess.com usernames: letters, digits, "_" and "-", 2 to 30 characters. */
    private val USERNAME = Regex("[A-Za-z0-9_-]{2,30}")

    /**
     * The username without spaces or a leading "@", lowercased, or null when it
     * cannot be a Chess.com username. Rejecting it before the request means a
     * typo never costs a network round trip.
     */
    fun cleanUsername(raw: String): String? =
        raw.trim().removePrefix("@").takeIf { USERNAME.matches(it) }?.lowercase()

    /** The archive index: one URL per month that has games for [username]. */
    fun archivesUrl(username: String): String =
        "$API_ROOT/player/${username.lowercase()}/games/archives"

    /** Archive URLs from the archive-index JSON, oldest first, or null. */
    fun parseArchives(body: String): List<String>? {
        val root = JsonValue.parse(body) ?: return null
        val archives = root["archives"]?.asArray() ?: return null
        return archives.mapNotNull { it.asString() }
    }

    /** Games from one monthly archive, or null when the JSON is not understood. */
    fun parseGames(body: String): List<ChessComGame>? {
        val root = JsonValue.parse(body) ?: return null
        val games = root["games"]?.asArray() ?: return null
        return games.mapNotNull { element ->
            val pgn = element["pgn"]?.asString()?.takeIf { it.isNotBlank() } ?: return@mapNotNull null
            val white = element["white"]
            val black = element["black"]
            ChessComGame(
                white = white?.get("username")?.asString() ?: "White",
                whiteRating = white?.get("rating")?.asLong()?.toInt(),
                black = black?.get("username")?.asString() ?: "Black",
                blackRating = black?.get("rating")?.asLong()?.toInt(),
                whiteResult = white?.get("result")?.asString(),
                blackResult = black?.get("result")?.asString(),
                timeClass = element["time_class"]?.asString(),
                endTime = element["end_time"]?.asLong(),
                url = element["url"]?.asString(),
                pgn = pgn
            )
        }
    }
}

/**
 * Fetches recent finished games for one Chess.com user.
 *
 * Blocking; call it from a background dispatcher. It throws [ChessComException]
 * with a human-readable message for the three failures a user can actually
 * cause: an unknown name, too many requests, or no connection.
 */
object ChessComClient {

    private const val USER_AGENT = "ChessX/1.2 (Android chess game review)"

    /** How many monthly archives may be downloaded for one lookup. */
    private const val MAX_ARCHIVES = 3

    /**
     * The newest [limit] games of [username], newest first.
     *
     * The archive index only lists months that contain games, so the last few
     * URLs already cover the recent games; a user who has not played this month
     * still gets last month's games.
     */
    fun recentGames(username: String, limit: Int = 20): List<ChessComGame> {
        val archives = ChessCom.parseArchives(fetch(ChessCom.archivesUrl(username)))
            ?: throw ChessComException("Chess.com sent an answer ChessX could not read.")
        if (archives.isEmpty()) return emptyList()

        val games = ArrayList<ChessComGame>()
        for (url in archives.takeLast(MAX_ARCHIVES).reversed()) {
            val parsed = ChessCom.parseGames(fetch(url))
                ?: throw ChessComException("Chess.com sent an answer ChessX could not read.")
            games += parsed
            if (games.size >= limit) break
        }
        return games.sortedByDescending { it.endTime ?: 0L }.take(limit)
    }

    /** One GET request. Throws [ChessComException] with a friendly message. */
    private fun fetch(url: String): String {
        val connection = try {
            (URL(url).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 10_000
                readTimeout = 15_000
                setRequestProperty("User-Agent", USER_AGENT)
                setRequestProperty("Accept", "application/json")
            }
        } catch (error: Exception) {
            throw ChessComException("Could not reach Chess.com. Check your connection.")
        }

        try {
            val code = connection.responseCode
            when {
                code == HttpURLConnection.HTTP_OK ->
                    return connection.inputStream.bufferedReader().use { it.readText() }
                code == HttpURLConnection.HTTP_NOT_FOUND ->
                    throw ChessComException("There is no Chess.com account with that name.")
                code == 429 ->
                    throw ChessComException("Chess.com is busy right now. Try again in a minute.")
                else ->
                    throw ChessComException("Chess.com answered with HTTP $code.")
            }
        } catch (error: ChessComException) {
            throw error
        } catch (error: IOException) {
            throw ChessComException("Could not download the games. Check your connection.")
        } finally {
            connection.disconnect()
        }
    }
}
