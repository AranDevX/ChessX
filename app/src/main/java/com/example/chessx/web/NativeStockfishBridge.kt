package com.example.chessx.web

import android.content.Context
import android.util.Log
import com.example.chessx.engine.Stockfish
import java.io.BufferedReader
import java.io.File
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import java.util.concurrent.ConcurrentHashMap

/**
 * Native ARM64 Stockfish 19 process multiplexer for the Chessux WebView.
 *
 * Allows the web app's `StockfishWorker` / `StockfishPool` to drive Android's
 * bundled `libstockfish.so` directly over UCI for 5–10× faster offline Depth 20–30
 * analysis with zero WASM memory pressure.
 */
class NativeStockfishBridge(
    context: Context,
    private val onLine: (engineId: String, line: String) -> Unit,
    private val onError: (engineId: String, message: String) -> Unit
) {
    companion object {
        private const val TAG = "Chessux/NativeSF"
        private const val MAX_ENGINES = 4
    }

    private val binary: File = File(context.applicationInfo.nativeLibraryDir, Stockfish.LIBRARY_NAME)
    private val sessions = ConcurrentHashMap<String, EngineSession>()

    private class EngineSession(
        val process: Process,
        val writer: OutputStreamWriter
    )

    fun isAvailable(): Boolean = binary.isFile && binary.canExecute()

    fun createEngine(engineId: String): Boolean {
        if (!isAvailable()) return false
        if (sessions.size >= MAX_ENGINES && !sessions.containsKey(engineId)) {
            Log.w(TAG, "Reached max concurrent native Stockfish sessions ($MAX_ENGINES)")
            return false
        }
        closeEngine(engineId)

        return try {
            val builder = ProcessBuilder(binary.absolutePath)
                .directory(binary.parentFile)
                .redirectErrorStream(true)
            builder.environment()["LD_LIBRARY_PATH"] = binary.parentFile?.absolutePath.orEmpty()
            val process = builder.start()
            val writer = OutputStreamWriter(process.outputStream, Charsets.UTF_8)
            val session = EngineSession(process, writer)
            sessions[engineId] = session

            Thread(
                { readLoop(engineId, process) },
                "chessux-sf-$engineId"
            ).apply {
                isDaemon = true
                start()
            }
            true
        } catch (error: Exception) {
            Log.w(TAG, "Failed to start native Stockfish for $engineId: ${error.message}")
            false
        }
    }

    fun sendCommand(engineId: String, command: String) {
        val session = sessions[engineId] ?: return
        synchronized(session.writer) {
            try {
                session.writer.write(command)
                session.writer.write("\n")
                session.writer.flush()
            } catch (error: Exception) {
                Log.w(TAG, "Failed sending UCI command to $engineId: ${error.message}")
                onError(engineId, error.message ?: "Engine pipe closed")
            }
        }
    }

    fun closeEngine(engineId: String) {
        val session = sessions.remove(engineId) ?: return
        try {
            synchronized(session.writer) {
                runCatching {
                    session.writer.write("quit\n")
                    session.writer.flush()
                }
                runCatching { session.writer.close() }
            }
        } finally {
            runCatching { session.process.destroy() }
        }
    }

    fun closeAll() {
        val ids = sessions.keys.toList()
        ids.forEach { closeEngine(it) }
    }

    private fun readLoop(engineId: String, process: Process) {
        try {
            BufferedReader(InputStreamReader(process.inputStream, Charsets.UTF_8)).use { reader ->
                while (true) {
                    val line = reader.readLine() ?: break
                    onLine(engineId, line)
                }
            }
        } catch (error: Exception) {
            if (sessions.containsKey(engineId)) {
                onError(engineId, error.message ?: "Stockfish reader error")
            }
        } finally {
            sessions.remove(engineId)
            runCatching { process.destroy() }
        }
    }
}
