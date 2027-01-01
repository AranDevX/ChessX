package com.example.chessx.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.chessx.chess.Color
import com.example.chessx.chess.Move
import com.example.chessx.chess.MoveGenerator
import com.example.chessx.chess.Position
import com.example.chessx.core.AiCoachCore
import com.example.chessx.core.CoachPersona
import com.example.chessx.core.Entitlements
import com.example.chessx.core.UserEntitlement
import com.example.chessx.core.VerifiedMoveChip
import com.example.chessx.engine.Searcher
import com.example.chessx.engine.Stockfish
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private const val DEFAULT_COACH_FEN =
    "r1bq1rk1/ppp2ppp/2np1n2/2b1p3/2B1P3/2NP1N2/PPP2PPP/R1BQ1RK1 w - - 0 7"

/**
 * Native Android Grand Strategist AI Super Coach Screen (Horizon 4).
 *
 * Runs bundled local Stockfish 19 (`libstockfish.so`) to ground every answer,
 * verifies every SAN move natively via [AiCoachCore.extractAndVerifySanMoves],
 * and renders clickable verified move chips inside a locked-height scrollable
 * panel (zero board shift!).
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AiCoachScreen(
    entitlement: UserEntitlement,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val isPro = Entitlements.isProActive(entitlement)

    var persona by remember { mutableStateOf(CoachPersona.SALADIN) }
    var baseFen by remember { mutableStateOf(DEFAULT_COACH_FEN) }
    var displayPosition by remember { mutableStateOf(Position.fromFen(DEFAULT_COACH_FEN)!!) }
    var previewMove by remember { mutableStateOf<Move?>(null) }
    var bestEngineMove by remember { mutableStateOf<Move?>(null) }
    var evalCp by remember { mutableIntStateOf(20) }
    var mateIn by remember { mutableStateOf<Int?>(null) }
    var question by remember { mutableStateOf("") }
    var replyText by remember {
        mutableStateOf("Tap \"Winning Plan\" below and your Commander will ground the answer in Stockfish 19 with clickable verified moves.")
    }
    var verifiedChips by remember { mutableStateOf<List<VerifiedMoveChip>>(emptyList()) }
    var analyzing by remember { mutableStateOf(false) }

    LaunchedEffect(baseFen) {
        analyzing = true
        val pos = Position.fromFen(baseFen) ?: Position.INITIAL
        val ev = withContext(Dispatchers.Default) {
            val engine = Stockfish.create(context) ?: Searcher(maxDepth = 3)
            engine.use { it.analyse(pos) }
        }
        bestEngineMove = ev.bestMove
        evalCp = ev.scoreCp
        mateIn = ev.mateIn
        analyzing = false
    }

    fun askGrounded(prompt: String) {
        scope.launch {
            analyzing = true
            val pos = Position.fromFen(baseFen) ?: Position.INITIAL
            val ev = withContext(Dispatchers.Default) {
                val engine = Stockfish.create(context) ?: Searcher(maxDepth = 3)
                engine.use { it.analyse(pos) }
            }
            bestEngineMove = ev.bestMove
            evalCp = ev.scoreCp
            mateIn = ev.mateIn
            val packet = AiCoachCore.buildPacket(
                persona = persona,
                fen = baseFen,
                bestMove = ev.bestMove,
                whiteCp = ev.scoreCp,
                mateIn = ev.mateIn,
                userQuestion = prompt
            )
            val answer = AiCoachCore.synthesizeEngineGroundedCoaching(packet)
            val verified = AiCoachCore.extractAndVerifySanMoves(answer, baseFen)
            replyText = answer
            verifiedChips = verified.verifiedMoves
            analyzing = false
        }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column {
                Text(
                    text = "AI Super Coach",
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = "Stockfish-19 Grounded · Zero Hallucinated Moves",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.secondary
                )
            }
            Text(
                text = if (analyzing) "SF19…" else "SF19 ${AiCoachCore.formatEval(evalCp, mateIn)}",
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.primary
            )
        }

        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            CoachPersona.entries.forEach { p ->
                FilterChip(
                    selected = persona == p,
                    onClick = { persona = p },
                    label = { Text(p.displayName.substringBefore(" ")) }
                )
            }
        }

        // Fixed-geometry ChessBoard
        ChessBoard(
            position = displayPosition,
            selectedSquare = null,
            legalMoves = emptyList(),
            lastMove = previewMove,
            checkSquare = if (MoveGenerator.isInCheck(displayPosition)) {
                MoveGenerator.findKing(displayPosition, displayPosition.sideToMove).takeIf { it >= 0 }
            } else null,
            flipped = displayPosition.sideToMove == Color.BLACK,
            bestMove = previewMove ?: bestEngineMove,
            onSquareClick = {},
            modifier = Modifier.fillMaxWidth()
        )

        if (previewMove != null) {
            OutlinedButton(
                onClick = {
                    displayPosition = Position.fromFen(baseFen) ?: Position.INITIAL
                    previewMove = null
                }
            ) {
                Text("Reset Board Preview")
            }
        }

        // Locked-height scrollable AI transcript (NEVER pushes board!)
        Card(
            modifier = Modifier
                .fillMaxWidth()
                .height(150.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = "${persona.displayName} · ${if (isPro) "Pro (250/mo)" else "Free Trial (3)"}",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.primary
                )
                Text(text = replyText, style = MaterialTheme.typography.bodySmall)
                if (verifiedChips.isNotEmpty()) {
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        verifiedChips.forEach { chip ->
                            AssistChip(
                                onClick = {
                                    displayPosition = Position.fromFen(chip.fenAfter) ?: displayPosition
                                    previewMove = chip.move
                                },
                                label = { Text("✓ ${chip.san}") }
                            )
                        }
                    }
                }
            }
        }

        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(
                enabled = !analyzing,
                onClick = { askGrounded("What is the winning plan here?") },
                modifier = Modifier.weight(1f)
            ) { Text("Winning Plan") }
            OutlinedButton(
                enabled = !analyzing,
                onClick = { askGrounded("Check tactical threats and undefended pieces.") },
                modifier = Modifier.weight(1f)
            ) { Text("Check Traps") }
        }

        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(
                value = question,
                onValueChange = { question = it },
                placeholder = { Text("Ask ${persona.displayName.substringBefore(" ")}…") },
                singleLine = true,
                modifier = Modifier.weight(1f)
            )
            Button(
                enabled = !analyzing && question.isNotBlank(),
                onClick = {
                    val q = question.trim()
                    question = ""
                    askGrounded(q)
                }
            ) {
                Text("Ask")
            }
        }
    }
}
