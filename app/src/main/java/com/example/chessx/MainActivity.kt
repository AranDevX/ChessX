package com.example.chessx

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.IntentCompat
import androidx.lifecycle.lifecycleScope
import com.example.chessx.billing.PlayBillingManager
import com.example.chessx.ui.ChessXApp
import com.example.chessx.ui.theme.ChessXTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class MainActivity : ComponentActivity() {

    /** PGN text that arrived from another app (share sheet or "open with"). */
    private var incomingPgn by mutableStateOf("")

    /** Incremented for every new share so the UI reacts even if the text is the same. */
    private var incomingPgnId by mutableIntStateOf(0)

    private lateinit var billingManager: PlayBillingManager

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        billingManager = PlayBillingManager(applicationContext).also { it.startConnection() }
        setContent {
            ChessXTheme {
                ChessXApp(
                    incomingPgn = incomingPgn,
                    incomingPgnId = incomingPgnId,
                    billingManager = billingManager
                )
            }
        }

        // Only on a fresh launch. After a rotation the text field restores itself,
        // so we must not overwrite whatever the user has typed.
        if (savedInstanceState == null) {
            handleIncomingIntent(intent)
        }
    }

    override fun onDestroy() {
        if (::billingManager.isInitialized) {
            billingManager.destroy()
        }
        super.onDestroy()
    }

    /** Called when the app is already open and another app shares/opens a PGN. */
    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleIncomingIntent(intent)
    }

    /**
     * Reads PGN text or a .pgn file from an incoming intent.
     *
     * The three cases we care about:
     *  - ACTION_SEND with EXTRA_TEXT  -> most apps share the PGN as plain text
     *  - ACTION_SEND with EXTRA_STREAM -> a .pgn file was shared
     *  - ACTION_VIEW with a URI        -> the user tapped "Open with ChessX"
     */
    private fun handleIncomingIntent(intent: Intent?) {
        if (intent == null) return

        when (intent.action) {
            Intent.ACTION_SEND -> {
                val sharedText = intent.getStringExtra(Intent.EXTRA_TEXT)
                if (!sharedText.isNullOrBlank()) {
                    showPgn(sharedText)
                    return
                }

                val sharedFile = IntentCompat.getParcelableExtra(
                    intent,
                    Intent.EXTRA_STREAM,
                    Uri::class.java
                )
                if (sharedFile != null) {
                    readPgnFile(sharedFile)
                }
            }

            Intent.ACTION_VIEW -> {
                intent.data?.let { readPgnFile(it) }
            }
        }
    }

    /** Reads a file from a content:// or file:// URI off the main thread. */
    private fun readPgnFile(uri: Uri) {
        lifecycleScope.launch {
            val text = withContext(Dispatchers.IO) {
                runCatching {
                    contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }
                }.getOrNull()
            }

            if (text.isNullOrBlank()) {
                Toast.makeText(this@MainActivity, "Could not read that file.", Toast.LENGTH_LONG)
                    .show()
            } else {
                showPgn(text)
            }
        }
    }

    /** Hands the PGN to the Compose UI. */
    private fun showPgn(pgn: String) {
        incomingPgn = pgn
        incomingPgnId += 1
    }
}
