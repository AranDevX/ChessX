package com.example.chessx.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.example.chessx.pgn.PgnParseResult
import com.example.chessx.pgn.PgnParser
import com.example.chessx.ui.theme.ChessXTheme

/**
 * Root of the ChessX UI.
 *
 * Shows the PGN import screen, and switches to the board screen once a game
 * has been loaded. [incomingPgn] is text shared from another app; [incomingPgnId]
 * changes on every new share so the text field is filled even for a repeated share.
 */
@Composable
fun ChessXApp(
    incomingPgn: String,
    incomingPgnId: Int,
    modifier: Modifier = Modifier
) {
    var pgnText by rememberSaveable { mutableStateOf("") }
    // The PGN currently open on the board screen, or null while importing.
    // Saved so a rotation keeps the game open.
    var loadedPgn by rememberSaveable { mutableStateOf<String?>(null) }
    var errorMessage by remember { mutableStateOf<String?>(null) }

    // When another app shares a PGN with ChessX, put it in the import text box.
    LaunchedEffect(incomingPgnId) {
        if (incomingPgn.isNotBlank()) {
            pgnText = incomingPgn
            loadedPgn = null
            errorMessage = null
        }
    }

    fun openGame(text: String) {
        when (val result = PgnParser.parse(text)) {
            is PgnParseResult.Success -> {
                errorMessage = null
                loadedPgn = text
            }
            is PgnParseResult.Failure -> errorMessage = result.message
        }
    }

    val currentPgn = loadedPgn
    if (currentPgn == null) {
        HomeScreen(
            pgnText = pgnText,
            errorMessage = errorMessage,
            onPgnTextChange = {
                pgnText = it
                if (errorMessage != null) errorMessage = null
            },
            onLoadClick = { openGame(pgnText) },
            onClearClick = {
                pgnText = ""
                errorMessage = null
            },
            onSampleClick = {
                pgnText = SAMPLE_PGN
                openGame(SAMPLE_PGN)
            },
            modifier = modifier
        )
    } else {
        GameScreen(
            pgn = currentPgn,
            onBack = { loadedPgn = null },
            modifier = modifier
        )
    }
}

/** The import screen: paste a PGN, load it, or open the sample game. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun HomeScreen(
    pgnText: String,
    errorMessage: String?,
    onPgnTextChange: (String) -> Unit,
    onLoadClick: () -> Unit,
    onClearClick: () -> Unit,
    onSampleClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val focusManager = LocalFocusManager.current

    Scaffold(
        modifier = modifier.fillMaxSize(),
        topBar = { TopAppBar(title = { Text("ChessX") }) }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Text(
                text = "Paste a PGN game",
                style = MaterialTheme.typography.titleMedium
            )

            OutlinedTextField(
                value = pgnText,
                onValueChange = onPgnTextChange,
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 160.dp),
                minLines = 7,
                maxLines = 14,
                placeholder = {
                    Text("Example:\n[White \"Paul Morphy\"]\n[Black \"Duke Karl\"]\n\n1. e4 e5 2. Nf3 Nc6 1-0")
                },
                textStyle = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace)
            )

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(
                    onClick = {
                        focusManager.clearFocus()
                        onLoadClick()
                    },
                    enabled = pgnText.isNotBlank(),
                    modifier = Modifier.weight(1f)
                ) {
                    Text("Load PGN")
                }

                OutlinedButton(
                    onClick = {
                        focusManager.clearFocus()
                        onClearClick()
                    },
                    enabled = pgnText.isNotEmpty()
                ) {
                    Text("Clear")
                }
            }

            TextButton(
                onClick = {
                    focusManager.clearFocus()
                    onSampleClick()
                }
            ) {
                Text("Try a sample game")
            }

            ChessComPlaceholder()

            if (errorMessage != null) {
                ErrorCard(message = errorMessage)
            } else {
                Text(
                    text = "Tip: you can also share a PGN from another app " +
                        "(or open a .pgn file) and it will appear above.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

/**
 * A placeholder for importing games from Chess.com.
 *
 * It is deliberately inert: nothing is sent anywhere and no network permission
 * is requested. It shows the planned flow (username → list of recent games →
 * pick one to review) so the feature can be built without changing the layout
 * the user will see.
 */
@Composable
private fun ChessComPlaceholder() {
    var username by rememberSaveable { mutableStateOf("") }

    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceVariant
        )
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                text = "Import from Chess.com",
                style = MaterialTheme.typography.titleMedium
            )
            Text(
                text = "Coming soon: type your Chess.com username and ChessX will list " +
                    "your latest games so you can pick one to review.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            OutlinedTextField(
                value = username,
                onValueChange = { username = it },
                modifier = Modifier.fillMaxWidth(),
                label = { Text("Chess.com username") },
                singleLine = true
            )
            Button(onClick = {}, enabled = false) {
                Text("Show my recent games")
            }
            Text(
                text = "Not available yet. ChessX still works fully offline: nothing you " +
                    "type here is sent anywhere or saved.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun ErrorCard(message: String) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.errorContainer
        )
    ) {
        Text(
            text = message,
            modifier = Modifier.padding(16.dp),
            color = MaterialTheme.colorScheme.onErrorContainer,
            style = MaterialTheme.typography.bodyMedium
        )
    }
}

/** A short, well-known game so the app can be tested without a real PGN file. */
private const val SAMPLE_PGN = """
[Event "Paris"]
[Site "Paris FRA"]
[Date "1858.??.??"]
[White "Paul Morphy"]
[Black "Duke Karl / Count Isouard"]
[Result "1-0"]

1.e4 e5 2.Nf3 d6 3.d4 Bg4 4.dxe5 Bxf3 5.Qxf3 dxe5 6.Bc4 Nf6 7.Qb3 Qe7
8.Nc3 c6 9.Bg5 b5 10.Nxb5 cxb5 11.Bxb5+ Nbd7 12.O-O-O Rd8 13.Rxd7 Rxd7
14.Rd1 Qe6 15.Bxd7+ Nxd7 16.Qb8+ Nxb8 17.Rd8# 1-0
"""

@Preview(showBackground = true)
@Composable
private fun ChessXAppPreview() {
    ChessXTheme {
        ChessXApp(incomingPgn = "", incomingPgnId = 0)
    }
}
