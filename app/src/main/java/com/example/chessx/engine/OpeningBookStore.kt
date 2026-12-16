package com.example.chessx.engine

import android.content.Context
import java.io.IOException

/**
 * Loads the opening book that ships with the app (`assets/openings/openings.tsv`).
 *
 * The file is ~340 KB; it is read once and kept in memory for the lifetime of
 * the process, because a review asks the book about the same game many times.
 */
object BundledOpenings {

    private const val ASSET_PATH = "openings/openings.tsv"

    @Volatile
    private var cached: OpeningBook? = null

    fun get(context: Context): OpeningBook {
        cached?.let { return it }
        return synchronized(this) {
            cached ?: load(context.applicationContext).also { cached = it }
        }
    }

    private fun load(context: Context): OpeningBook = try {
        context.assets.open(ASSET_PATH).bufferedReader().use { reader ->
            OpeningBook.parse(reader.readText())
        }
    } catch (error: IOException) {
        // A missing or unreadable asset must never break the review: without a
        // book the app simply grades every move, as it did before.
        OpeningBook.empty()
    }
}
