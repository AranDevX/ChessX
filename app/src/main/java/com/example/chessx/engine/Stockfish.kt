package com.example.chessx.engine

import android.content.Context
import android.util.Log
import java.io.File

/**
 * Finds and starts the Stockfish build that ships inside the APK.
 *
 * Android does not allow an app to execute a file it wrote to its own data
 * directory, so the engine is packaged as a native library
 * (`lib/arm64-v8a/libstockfish.so`). With `useLegacyPackaging` the installer
 * extracts it into the read-only native library directory, which *is*
 * executable. If the device has no matching binary, or executing it is
 * blocked, [create] returns null and the review falls back to [Searcher].
 */
object Stockfish {

    /** File name inside the APK's native library directory. */
    const val LIBRARY_NAME = "libstockfish.so"

    private const val TAG = "ChessX/Stockfish"

    /**
     * Review settings for Stockfish.
     *
     * Depth 16 with a one-second ceiling is far stronger than our own engine
     * and still quick enough for a whole game on a phone. Depth 16 matters in
     * sharp positions: a depth-12 search can miss a short forced mate and call
     * the winning move a blunder. The time cap keeps slow phones responsive.
     * One thread avoids the extra randomness of a multi-threaded search (the
     * time cap can still cut an iteration short). Because Stockfish's scores
     * are steadier, the error thresholds can be tighter than the Kotlin
     * engine's.
     */
    val CONFIG = AnalysisConfig(
        depth = 16,
        timePerMoveMs = 1_000L,
        thresholds = ReviewThresholds(
            inaccuracyLoss = 50,
            mistakeLoss = 100,
            blunderLoss = 250
        )
    )

    /** Starts the bundled engine, or returns null when it cannot run here. */
    fun create(context: Context): AnalysisEngine? {
        val binary = File(context.applicationInfo.nativeLibraryDir, LIBRARY_NAME)
        if (!binary.isFile || !binary.canExecute()) {
            Log.i(TAG, "No executable Stockfish at ${binary.path}")
            return null
        }

        return try {
            UciEngine.start(
                binary = binary,
                depth = CONFIG.depth,
                moveTimeMs = CONFIG.timePerMoveMs,
                threads = 1,
                hashMb = 64
            )
        } catch (error: Exception) {
            Log.w(TAG, "Stockfish failed to start: ${error.message}")
            null
        }
    }
}
