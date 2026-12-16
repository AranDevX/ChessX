package com.example.chessx.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.example.chessx.chess.Move
import com.example.chessx.engine.MoveQuality
import com.example.chessx.ui.theme.ChessXTheme

/**
 * The bar shown above the board while a puzzle drill runs.
 *
 * It only reports [state] and forwards the two actions; the screen keeps the
 * board, the moves and the engine. The engine's move is deliberately not named
 * until the player has answered, so the puzzle stays a puzzle.
 */
@Composable
fun DrillCard(
    state: DrillState,
    onNext: () -> Unit,
    onFinish: () -> Unit,
    modifier: Modifier = Modifier
) {
    val summary = drillSummary(state)
    Card(
        modifier = modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceVariant
        )
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Puzzle drill",
                    modifier = Modifier.weight(1f),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold
                )
                Text(
                    text = drillProgress(state),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            if (summary != null) {
                Text(
                    text = summary,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Medium
                )
                Button(onClick = onFinish, modifier = Modifier.fillMaxWidth()) {
                    Text("Back to the review")
                }
            } else {
                Text(
                    text = drillPrompt(state).orEmpty(),
                    style = MaterialTheme.typography.bodyMedium
                )
                val verdict = drillVerdict(state)
                if (verdict == null) {
                    Text(
                        text = "Tap a piece, then a square. The engine's move stays " +
                            "hidden until you answer.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    TextButton(onClick = onFinish) { Text("End drill") }
                } else {
                    Text(
                        text = verdict,
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.Medium,
                        color = if (state.wasCorrect) CORRECT_COLOR else WRONG_COLOR
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        TextButton(onClick = onFinish) { Text("End drill") }
                        Spacer(modifier = Modifier.weight(1f))
                        Button(onClick = onNext) {
                            Text(if (state.isLast) "Finish" else "Next puzzle")
                        }
                    }
                }
            }
        }
    }
}

/** Green for a found move, orange for a miss: the same colours as the labels. */
private val CORRECT_COLOR = Color(0xFF2E7D32)
private val WRONG_COLOR = Color(0xFFEF6C00)

@Preview(showBackground = true, widthDp = 360)
@Composable
private fun DrillCardPreview() {
    val puzzle = DrillPuzzle(
        stepIndex = 11,
        label = "6. Bc4",
        playedSan = "Bc4",
        quality = MoveQuality.MISTAKE,
        bestMove = Move(from = 0, to = 0),
        bestSan = "Bb5"
    )
    ChessXTheme {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            DrillCard(state = DrillState(listOf(puzzle)), onNext = {}, onFinish = {})
            DrillCard(
                state = DrillState(
                    puzzles = listOf(puzzle),
                    answeredWith = "Bc4",
                    wasCorrect = false
                ),
                onNext = {},
                onFinish = {}
            )
        }
    }
}
