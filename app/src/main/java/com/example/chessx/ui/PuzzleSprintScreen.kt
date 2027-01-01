package com.example.chessx.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.chessx.chess.Color
import com.example.chessx.chess.Move
import com.example.chessx.chess.MoveGenerator
import com.example.chessx.chess.Position
import com.example.chessx.core.PuzzleSprintEngine
import com.example.chessx.core.PuzzleSprintState
import com.example.chessx.core.SprintMode
import kotlinx.coroutines.delay

/**
 * Native Android Free Unlimited Puzzle Sprint (Horizon 1).
 *
 * Always 100% free & unlimited (3-Min Blitz, 5-Min Classic, Survival) with
 * fixed-geometry [ChessBoard], 3 strikes, live countdown timer, and locked-height
 * status banner (zero board shift).
 */
@Composable
fun PuzzleSprintScreen(
    onSprintCompleted: (score: Int) -> Unit,
    modifier: Modifier = Modifier
) {
    var sprint by remember { mutableStateOf(PuzzleSprintState()) }
    var selectedSquare by remember { mutableIntStateOf(-1) }
    var legalMoves by remember { mutableStateOf<List<Move>>(emptyList()) }
    var feedback by remember {
        mutableStateOf("Free Unlimited Puzzle Sprint — choose a mode and press Start Sprint!")
    }

    LaunchedEffect(sprint.running, sprint.mode) {
        if (!sprint.running || sprint.mode.durationSec == null) return@LaunchedEffect
        while (sprint.running && !sprint.finished) {
            delay(1_000L)
            val next = PuzzleSprintEngine.tickSecond(sprint)
            sprint = next
            if (next.finished) {
                feedback = "${next.finishReason} Final score: ${next.score} solved (best streak ${next.bestStreak})."
                onSprintCompleted(next.score)
            }
        }
    }

    val activePuzzle = sprint.activePuzzle
    val position = remember(activePuzzle?.fen) {
        activePuzzle?.let { Position.fromFen(it.fen) } ?: Position.INITIAL
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column {
                Text(
                    text = "Puzzle Sprint",
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = "Always Free & Unlimited · 3 Strikes",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.secondary
                )
            }
            val clockText = sprint.remainingSec?.let { sec ->
                val m = sec / 60
                val s = sec % 60
                String.format(java.util.Locale.US, "%d:%02d", m, s)
            } ?: "∞"
            Surface(
                shape = MaterialTheme.shapes.medium,
                color = MaterialTheme.colorScheme.surfaceVariant
            ) {
                Text(
                    text = "$clockText · ${sprint.score} pts",
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.Bold
                )
            }
        }

        // Mode switcher
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            SprintMode.entries.forEach { mode ->
                FilterChip(
                    selected = sprint.mode == mode,
                    onClick = {
                        if (!sprint.running) {
                            sprint = sprint.copy(
                                mode = mode,
                                remainingSec = mode.durationSec,
                                finished = false
                            )
                        }
                    },
                    label = { Text(mode.label) }
                )
            }
        }

        // Locked-height scrollable HUD banner (0dp board shift!)
        Card(
            modifier = Modifier
                .fillMaxWidth()
                .height(84.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(10.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                val strikesBar = "✕ ".repeat(sprint.strikes) + "○ ".repeat(sprint.maxStrikes - sprint.strikes)
                Text(
                    text = "Lives: ${strikesBar.trim()}  ·  Streak: ${sprint.currentStreak}  ·  Rating: ${activePuzzle?.rating ?: 0}",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary
                )
                Text(
                    text = if (sprint.running && activePuzzle != null) activePuzzle.prompt else feedback,
                    style = MaterialTheme.typography.bodySmall
                )
            }
        }

        // Fixed-geometry ChessBoard
        val checkSquare = if (MoveGenerator.isInCheck(position)) {
            MoveGenerator.findKing(position, position.sideToMove).takeIf { it >= 0 }
        } else {
            null
        }

        ChessBoard(
            position = position,
            selectedSquare = selectedSquare.takeIf { it >= 0 },
            legalMoves = legalMoves,
            lastMove = null,
            checkSquare = checkSquare,
            flipped = position.sideToMove == Color.BLACK,
            onSquareClick = { square ->
                if (!sprint.running || sprint.finished) return@ChessBoard
                val chosen = legalMoves.firstOrNull { it.to == square }
                if (chosen != null) {
                    val (nextState, solved) = PuzzleSprintEngine.submitMove(sprint, chosen)
                    sprint = nextState
                    selectedSquare = -1
                    legalMoves = emptyList()
                    feedback = when {
                        nextState.finished ->
                            "${nextState.finishReason} Score: ${nextState.score} · Best streak: ${nextState.bestStreak}."
                        solved -> "Correct! Next tactical position loaded."
                        else -> "Strike ${nextState.strikes}/${nextState.maxStrikes} — keep scanning!"
                    }
                    if (nextState.finished) onSprintCompleted(nextState.score)
                } else {
                    val piece = position.pieceAt(square)
                    if (piece != null && piece.color == position.sideToMove) {
                        selectedSquare = square
                        legalMoves = MoveGenerator.legalMovesFrom(position, square)
                    } else {
                        selectedSquare = -1
                        legalMoves = emptyList()
                    }
                }
            },
            modifier = Modifier.fillMaxWidth()
        )

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Button(
                onClick = {
                    sprint = PuzzleSprintEngine.startRun(sprint.mode)
                    selectedSquare = -1
                    legalMoves = emptyList()
                    feedback = "Sprint live! Solve as many tactics as you can before 3 strikes."
                },
                modifier = Modifier.weight(1f)
            ) {
                Text(if (sprint.running) "Restart Sprint" else "Start Free Sprint")
            }

            if (sprint.running) {
                OutlinedButton(
                    onClick = {
                        sprint = sprint.copy(
                            running = false,
                            finished = true,
                            finishReason = "Run ended"
                        )
                        onSprintCompleted(sprint.score)
                    }
                ) {
                    Text("Finish")
                }
            }
        }

        if (sprint.finished && sprint.attempts.isNotEmpty()) {
            val weak = PuzzleSprintEngine.weakThemes(sprint.attempts)
            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
            ) {
                Column(
                    modifier = Modifier.padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Text(
                        text = "Sprint Scorecard · ${sprint.score}/${sprint.attempts.size} Solved",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = if (weak.isEmpty()) {
                            "Clean run! Zero missed motifs."
                        } else {
                            "Top motifs to train next: ${weak.take(3).joinToString { "${it.first} (${it.second})" }}"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }
}
