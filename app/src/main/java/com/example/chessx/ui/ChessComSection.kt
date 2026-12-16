package com.example.chessx.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.chessx.net.ChessCom
import com.example.chessx.net.ChessComClient
import com.example.chessx.net.ChessComGame
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * "Import from Chess.com": type a username, fetch the newest finished games and
 * open one for review.
 *
 * This is the only part of ChessX that uses the network, and it only does so
 * when the button is pressed. The username is not stored; the fetched games
 * live in memory until the screen is left.
 */
@Composable
fun ChessComCard(
    onOpenGame: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    var username by rememberSaveable { mutableStateOf("") }
    var loading by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var games by remember { mutableStateOf<List<ChessComGame>?>(null) }
    val scope = rememberCoroutineScope()

    fun search() {
        val name = ChessCom.cleanUsername(username)
        if (name == null) {
            error = "Usernames use letters, digits, _ and - (2 to 30 characters)."
            games = null
            return
        }
        loading = true
        error = null
        games = null
        scope.launch {
            // Blocking HTTP goes on the IO dispatcher, never the UI thread.
            val result = withContext(Dispatchers.IO) {
                runCatching { ChessComClient.recentGames(name, limit = 10) }
            }
            loading = false
            result.onSuccess { list ->
                games = list
                if (list.isEmpty()) {
                    error = "No finished games found for $name."
                }
            }.onFailure { failure ->
                error = failure.message ?: "Could not load the games."
            }
        }
    }

    Card(
        modifier = modifier.fillMaxWidth(),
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
                text = "Type your Chess.com username to list your ten newest finished games, " +
                    "then tap one to review it. This needs an internet connection and only " +
                    "contacts Chess.com when you press the button.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            OutlinedTextField(
                value = username,
                onValueChange = {
                    username = it
                    if (error != null) error = null
                },
                modifier = Modifier.fillMaxWidth(),
                label = { Text("Chess.com username") },
                singleLine = true
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Button(
                    onClick = { search() },
                    enabled = username.isNotBlank() && !loading
                ) {
                    Text(if (loading) "Loading…" else "Show my recent games")
                }
                if (loading) {
                    CircularProgressIndicator(modifier = Modifier.size(20.dp))
                }
            }
            error?.let {
                Text(
                    text = it,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error
                )
            }
            games?.takeIf { it.isNotEmpty() }?.let { list ->
                HorizontalDivider()
                Text(
                    text = "Newest games",
                    style = MaterialTheme.typography.bodySmall,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                for (game in list) {
                    ChessComGameRow(game = game, onOpenGame = onOpenGame)
                }
            }
        }
    }
}

/** One fetched game: who played, the result, and which game it was. */
@Composable
private fun ChessComGameRow(game: ChessComGame, onOpenGame: (String) -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onOpenGame(game.pgn) }
            .padding(vertical = 6.dp)
    ) {
        Text(
            text = gameTitle(game),
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.Medium
        )
        Text(
            text = gameSubtitle(game),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

/** "Paul Morphy 1850 – Duke Karl 1870". Missing ratings are left out. */
internal fun gameTitle(game: ChessComGame): String {
    fun side(name: String, rating: Int?): String =
        if (rating != null && rating > 0) "$name $rating" else name
    return "${side(game.white, game.whiteRating)} – ${side(game.black, game.blackRating)}"
}

/** "1-0 · blitz · 14 Dec 2026". */
internal fun gameSubtitle(game: ChessComGame): String {
    val parts = mutableListOf(game.resultText)
    game.timeClass?.takeIf { it.isNotBlank() }?.let { parts += it }
    dateText(game.endTime)?.let { parts += it }
    return parts.joinToString(" · ")
}

/** "14 Dec 2026" for Unix seconds, or null. */
internal fun dateText(epochSeconds: Long?): String? {
    if (epochSeconds == null || epochSeconds <= 0) return null
    return SimpleDateFormat("d MMM yyyy", Locale.getDefault()).format(Date(epochSeconds * 1000))
}
