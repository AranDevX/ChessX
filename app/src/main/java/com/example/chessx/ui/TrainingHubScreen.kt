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
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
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
import com.example.chessx.chess.San
import com.example.chessx.core.AdaptiveTrainingPlan
import com.example.chessx.core.CoachId
import com.example.chessx.core.EndgameLabCatalog
import com.example.chessx.core.Entitlements
import com.example.chessx.core.FeatureKey
import com.example.chessx.core.FeatureUsageCounters
import com.example.chessx.core.LessonsCatalog
import com.example.chessx.core.OpeningRepertoireCatalog
import com.example.chessx.core.PlanActivityKind
import com.example.chessx.core.SparringBotsCore
import com.example.chessx.core.StrategicFingerprintEngine
import com.example.chessx.core.TrainingPlanEngine
import com.example.chessx.core.UserEntitlement
import com.example.chessx.engine.Searcher
import com.example.chessx.engine.Stockfish
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private enum class TrainingSubTab(val label: String) {
    PLAN("Plan & DNA"),
    LESSONS("Lessons"),
    ENDGAMES("Endgames"),
    BOTS("Bots")
}

/**
 * Native Android Training Arsenal Hub (Horizons 2 & 3):
 *   - Adaptive Training Plan (`10 | 15 | 30 | 45 min/day`) + 8-Axis Chess DNA preview
 *   - Commander Concept Lessons (fixed board + locked-height narration)
 *   - Endgame Mastery Lab vs native Stockfish 19 (`libstockfish.so` / fallback [Searcher])
 *   - Commander Sparring Bots (Salahuddin / Napoleon / Hannibal + Coach Whisper)
 */
@Composable
fun TrainingHubScreen(
    entitlement: UserEntitlement,
    plan: AdaptiveTrainingPlan,
    onUpdatePlan: (AdaptiveTrainingPlan) -> Unit,
    onOpenPro: () -> Unit,
    modifier: Modifier = Modifier
) {
    var activeTab by remember { mutableStateOf(TrainingSubTab.PLAN) }
    val isPro = Entitlements.isProActive(entitlement)

    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text(
            text = "Training Arsenal",
            style = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.Bold
        )

        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            TrainingSubTab.entries.forEach { tab ->
                FilterChip(
                    selected = activeTab == tab,
                    onClick = { activeTab = tab },
                    label = { Text(tab.label) }
                )
            }
        }

        when (activeTab) {
            TrainingSubTab.PLAN -> PlanAndDnaSection(
                plan = plan,
                isPro = isPro,
                onUpdatePlan = onUpdatePlan,
                onOpenPro = onOpenPro
            )
            TrainingSubTab.LESSONS -> InteractiveLessonsSection(
                coachId = plan.coachId,
                isPro = isPro,
                onLessonMastered = {
                    onUpdatePlan(TrainingPlanEngine.recordCompletion(plan, PlanActivityKind.ROTATING_MODULE))
                },
                onOpenPro = onOpenPro
            )
            TrainingSubTab.ENDGAMES -> EndgameLabSection(
                isPro = isPro,
                onEndgameWon = {
                    onUpdatePlan(TrainingPlanEngine.recordCompletion(plan, PlanActivityKind.ROTATING_MODULE))
                },
                onOpenPro = onOpenPro
            )
            TrainingSubTab.BOTS -> SparringBotsSection(
                coachId = plan.coachId,
                isPro = isPro,
                onOpenPro = onOpenPro
            )
        }
    }
}

@Composable
private fun PlanAndDnaSection(
    plan: AdaptiveTrainingPlan,
    isPro: Boolean,
    onUpdatePlan: (AdaptiveTrainingPlan) -> Unit,
    onOpenPro: () -> Unit
) {
    val fingerprint = remember(plan.currentElo) {
        StrategicFingerprintEngine.buildReport(samples = emptyList(), playerElo = plan.currentElo)
    }

    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                text = plan.headline,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold
            )
            Text(
                text = "${plan.coachId.shortName}: ${plan.coachBrief}",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            LinearProgressIndicator(
                progress = { (plan.weeklyCompletionPct / 100f).coerceIn(0f, 1f) },
                modifier = Modifier.fillMaxWidth()
            )
            Text(
                text = "Week ${plan.weekNumber} · Day ${plan.activeDayNumber} · ${plan.completedBlocks}/${plan.totalBlocks} blocks complete",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.primary
            )

            Text(
                text = "Daily Budget (min/day)",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                TrainingPlanEngine.ALLOWED_BUDGETS.forEach { mins ->
                    FilterChip(
                        selected = plan.minutesPerDay == mins,
                        onClick = {
                            if (!isPro && mins != 15) {
                                onOpenPro()
                            } else {
                                onUpdatePlan(
                                    TrainingPlanEngine.compilePlan(
                                        coachId = plan.coachId,
                                        currentElo = plan.currentElo,
                                        targetElo = plan.targetElo,
                                        minutesPerDay = mins
                                    )
                                )
                            }
                        },
                        label = { Text("${mins}m") }
                    )
                }
            }

            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                CoachId.entries.forEach { coach ->
                    FilterChip(
                        selected = plan.coachId == coach,
                        onClick = {
                            onUpdatePlan(
                                TrainingPlanEngine.compilePlan(
                                    coachId = coach,
                                    currentElo = plan.currentElo,
                                    targetElo = plan.targetElo,
                                    minutesPerDay = plan.minutesPerDay
                                )
                            )
                        },
                        label = { Text(coach.shortName) }
                    )
                }
            }
        }
    }

    val today = plan.days.getOrElse(plan.activeDayNumber - 1) { plan.days.first() }
    Text(
        text = "Day ${today.dayNumber} · ${today.focusTheme} (${today.totalMinutes} min)",
        style = MaterialTheme.typography.titleSmall,
        fontWeight = FontWeight.Bold
    )

    today.blocks.forEach { block ->
        Card(
            modifier = Modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(12.dp),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = "${if (block.completed) "✓ " else ""}${block.title} (${block.minutes}m)",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        text = block.subtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }

    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
    ) {
        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(
                text = "8-Axis Chess DNA & Opening Repertoires",
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold
            )
            Text(
                text = "Status: ${fingerprint.confidence} · Target Tier: ${plan.roiAllocation.tierLabel}",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Text(
                text = "Starter Opening Lines Ready: ${OpeningRepertoireCatalog.LINES.joinToString { "${it.eco} ${it.name}" }}",
                style = MaterialTheme.typography.bodySmall
            )
        }
    }
}

@Composable
private fun InteractiveLessonsSection(
    coachId: CoachId,
    isPro: Boolean,
    onLessonMastered: () -> Unit,
    onOpenPro: () -> Unit
) {
    var lessonIdx by remember { mutableIntStateOf(0) }
    var stepIdx by remember { mutableIntStateOf(0) }
    var solvedStep by remember { mutableStateOf(false) }
    var selectedSquare by remember { mutableIntStateOf(-1) }
    var legalMoves by remember { mutableStateOf<List<Move>>(emptyList()) }
    var hintArrow by remember { mutableStateOf<Move?>(null) }

    val lesson = LessonsCatalog.LESSONS[lessonIdx]
    val step = lesson.steps[stepIdx.coerceIn(0, lesson.steps.lastIndex)]
    var feedback by remember(lessonIdx, stepIdx) { mutableStateOf(step.coachText) }
    val pos = remember(step.fen) { Position.fromFen(step.fen) ?: Position.INITIAL }

    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        LessonsCatalog.LESSONS.forEachIndexed { idx, item ->
            val locked = !item.isFreeTrack && !isPro
            FilterChip(
                selected = idx == lessonIdx,
                onClick = {
                    if (locked) {
                        onOpenPro()
                    } else {
                        lessonIdx = idx
                        stepIdx = 0
                        solvedStep = !item.steps.first().isChallenge
                        selectedSquare = -1
                        legalMoves = emptyList()
                        hintArrow = null
                    }
                },
                label = { Text("${idx + 1}${if (locked) " 🔒" else ""}") }
            )
        }
    }

    // Locked-height scrollable Commander card (0dp board shift!)
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .height(92.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(10.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Text(
                text = "${coachId.shortName}: ${step.headline} (${stepIdx + 1}/${lesson.steps.size})",
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.primary
            )
            Text(text = feedback, style = MaterialTheme.typography.bodySmall)
        }
    }

    ChessBoard(
        position = pos,
        selectedSquare = selectedSquare.takeIf { it >= 0 },
        legalMoves = legalMoves,
        lastMove = null,
        checkSquare = null,
        flipped = pos.sideToMove == Color.BLACK,
        bestMove = hintArrow,
        onSquareClick = { sq ->
            if (!step.isChallenge || solvedStep) return@ChessBoard
            val move = legalMoves.firstOrNull { it.to == sq }
            if (move != null) {
                val uci = SparringBotsCore.moveToUci(move).lowercase()
                if (step.solutionUcis.any { it.equals(uci, ignoreCase = true) }) {
                    solvedStep = true
                    hintArrow = null
                    feedback = step.successText.ifBlank { "Well played!" }
                    if (stepIdx >= lesson.steps.lastIndex) onLessonMastered()
                } else {
                    feedback = "Not quite — Hint: ${step.hintText}"
                }
                selectedSquare = -1
                legalMoves = emptyList()
            } else {
                val p = pos.pieceAt(sq)
                if (p != null && p.color == pos.sideToMove) {
                    selectedSquare = sq
                    legalMoves = MoveGenerator.legalMovesFrom(pos, sq)
                } else {
                    selectedSquare = -1
                    legalMoves = emptyList()
                }
            }
        },
        modifier = Modifier.fillMaxWidth()
    )

    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        if (step.isChallenge && !solvedStep) {
            OutlinedButton(
                onClick = {
                    hintArrow = step.solutionUcis.firstOrNull()?.let { San.parse(pos, it) }
                    feedback = "Hint: ${step.hintText}"
                }
            ) {
                Text("Hint")
            }
        }
        Button(
            enabled = !step.isChallenge || solvedStep,
            onClick = {
                if (stepIdx < lesson.steps.lastIndex) {
                    stepIdx += 1
                    solvedStep = !lesson.steps[stepIdx].isChallenge
                    selectedSquare = -1
                    legalMoves = emptyList()
                    hintArrow = null
                } else {
                    onLessonMastered()
                    feedback = "Lesson mastered! Try the next lesson above."
                }
            },
            modifier = Modifier.weight(1f)
        ) {
            Text(if (stepIdx < lesson.steps.lastIndex) "Next Step" else "Finish Lesson")
        }
    }
}

@Composable
private fun EndgameLabSection(
    isPro: Boolean,
    onEndgameWon: () -> Unit,
    onOpenPro: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var drillIdx by remember { mutableIntStateOf(0) }
    val drill = EndgameLabCatalog.DRILLS[drillIdx]

    var position by remember(drillIdx) {
        mutableStateOf(Position.fromFen(drill.fen) ?: Position.INITIAL)
    }
    var selectedSquare by remember(drillIdx) { mutableIntStateOf(-1) }
    var legalMoves by remember(drillIdx) { mutableStateOf<List<Move>>(emptyList()) }
    var lastMove by remember(drillIdx) { mutableStateOf<Move?>(null) }
    var hintMove by remember(drillIdx) { mutableStateOf<Move?>(null) }
    var thinking by remember(drillIdx) { mutableStateOf(false) }
    var note by remember(drillIdx) { mutableStateOf(drill.conceptSummary) }

    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        EndgameLabCatalog.DRILLS.forEachIndexed { idx, item ->
            val locked = !item.isFreeStarter && !isPro
            FilterChip(
                selected = idx == drillIdx,
                onClick = {
                    if (locked) onOpenPro() else drillIdx = idx
                },
                label = { Text("T${item.tier}·${idx + 1}${if (locked) " 🔒" else ""}") }
            )
        }
    }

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
            verticalArrangement = Arrangement.spacedBy(3.dp)
        ) {
            Text(
                text = "${drill.title} · ${if (thinking) "Stockfish 19 thinking…" else "Goal: ${drill.goal.name}"}",
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.primary
            )
            Text(text = note, style = MaterialTheme.typography.bodySmall)
        }
    }

    ChessBoard(
        position = position,
        selectedSquare = selectedSquare.takeIf { it >= 0 },
        legalMoves = legalMoves,
        lastMove = lastMove,
        checkSquare = if (MoveGenerator.isInCheck(position)) MoveGenerator.findKing(position, position.sideToMove).takeIf { it >= 0 } else null,
        flipped = drill.side == Color.BLACK,
        bestMove = hintMove,
        onSquareClick = { sq ->
            if (thinking || position.sideToMove != drill.side) return@ChessBoard
            val move = legalMoves.firstOrNull { it.to == sq }
            if (move != null) {
                val afterUser = position.apply(move)
                position = afterUser
                lastMove = move
                hintMove = null
                selectedSquare = -1
                legalMoves = emptyList()

                val immediate = EndgameLabCatalog.evaluateProgress(afterUser, drill)
                if (immediate.status != "playing") {
                    note = immediate.coachAlert ?: "Finished!"
                    if (immediate.status == "won" || immediate.status == "draw_held") onEndgameWon()
                    return@ChessBoard
                }

                thinking = true
                scope.launch {
                    val replyEval = withContext(Dispatchers.Default) {
                        val engine = Stockfish.create(context) ?: Searcher(maxDepth = 3)
                        engine.use { it.analyse(afterUser) }
                    }
                    thinking = false
                    val reply = replyEval.bestMove ?: MoveGenerator.legalMoves(afterUser).firstOrNull()
                    if (reply != null) {
                        val san = San.toSan(afterUser, reply)
                        val afterReply = afterUser.apply(reply)
                        position = afterReply
                        lastMove = reply
                        val playerCp = if (drill.side == Color.WHITE) replyEval.scoreCp else -replyEval.scoreCp
                        val check = EndgameLabCatalog.evaluateProgress(afterReply, drill, playerCp)
                        note = check.coachAlert ?: "Stockfish replied $san. Keep converting!"
                        if (check.status == "won" || check.status == "draw_held") onEndgameWon()
                    }
                }
            } else {
                val piece = position.pieceAt(sq)
                if (piece != null && piece.color == drill.side) {
                    selectedSquare = sq
                    legalMoves = MoveGenerator.legalMovesFrom(position, sq)
                } else {
                    selectedSquare = -1
                    legalMoves = emptyList()
                }
            }
        },
        modifier = Modifier.fillMaxWidth()
    )

    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedButton(
            onClick = {
                hintMove = San.parse(position, drill.hintMoveUci)
                note = "Hint: ${drill.conceptSummary}"
            }
        ) { Text("Hint") }
        Button(
            onClick = {
                position = Position.fromFen(drill.fen) ?: Position.INITIAL
                lastMove = null
                hintMove = null
                selectedSquare = -1
                legalMoves = emptyList()
                note = drill.conceptSummary
            },
            modifier = Modifier.weight(1f)
        ) { Text("Retry Endgame") }
    }
}

@Composable
private fun SparringBotsSection(
    coachId: CoachId,
    isPro: Boolean,
    onOpenPro: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var selectedBotIdx by remember { mutableIntStateOf(1) } // Free 700 starter
    val bot = SparringBotsCore.BOTS[selectedBotIdx]
    var whisperEnabled by remember { mutableStateOf(isPro) }
    var position by remember(selectedBotIdx) { mutableStateOf(Position.INITIAL) }
    var prevPosition by remember(selectedBotIdx) { mutableStateOf<Position?>(null) }
    var selectedSquare by remember(selectedBotIdx) { mutableIntStateOf(-1) }
    var legalMoves by remember(selectedBotIdx) { mutableStateOf<List<Move>>(emptyList()) }
    var lastMove by remember(selectedBotIdx) { mutableStateOf<Move?>(null) }
    var lastWhiteCp by remember(selectedBotIdx) { mutableIntStateOf(20) }
    var thinking by remember(selectedBotIdx) { mutableStateOf(false) }
    var whisperWarning by remember(selectedBotIdx) { mutableStateOf<String?>(null) }
    var statusText by remember(selectedBotIdx) { mutableStateOf("Playing White vs ${bot.name} (${bot.elo}). ${bot.tagline}") }

    val access = Entitlements.checkFeatureAccess(
        if (isPro) com.example.chessx.core.UserEntitlement(
            tier = com.example.chessx.core.SubscriptionTier.PRO,
            status = com.example.chessx.core.SubscriptionStatus.ACTIVE
        ) else com.example.chessx.core.UserEntitlement.FREE,
        FeatureUsageCounters(),
        FeatureKey.COMMANDER_BOTS
    )

    // Quick Commander & Starter selector chips
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        listOf(1, 2, 7, 8, 9).forEach { idx ->
            val candidate = SparringBotsCore.BOTS[idx]
            val locked = !candidate.isFreeStarter && !access.unlimited
            FilterChip(
                selected = idx == selectedBotIdx,
                onClick = {
                    if (locked) onOpenPro() else selectedBotIdx = idx
                },
                label = {
                    Text(
                        "${candidate.name.substringBefore(" ")} (${candidate.elo})${if (locked) " 🔒" else ""}"
                    )
                }
            )
        }
    }

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .height(92.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(10.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Text(
                text = if (whisperWarning != null) "${coachId.shortName} · Coach Whisper Alert"
                else "${bot.name} (${bot.elo}) · ${if (thinking) "Thinking…" else if (whisperEnabled) "Coach Whisper On" else "Friendly"}",
                style = MaterialTheme.typography.labelLarge,
                color = if (whisperWarning != null) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary
            )
            Text(text = whisperWarning ?: statusText, style = MaterialTheme.typography.bodySmall)
        }
    }

    ChessBoard(
        position = position,
        selectedSquare = selectedSquare.takeIf { it >= 0 },
        legalMoves = legalMoves,
        lastMove = lastMove,
        checkSquare = if (MoveGenerator.isInCheck(position)) MoveGenerator.findKing(position, position.sideToMove).takeIf { it >= 0 } else null,
        flipped = false,
        onSquareClick = { sq ->
            if (thinking || whisperWarning != null || position.sideToMove != Color.WHITE) return@ChessBoard
            val move = legalMoves.firstOrNull { it.to == sq }
            if (move != null) {
                val san = San.toSan(position, move)
                val beforePos = position
                val afterUser = position.apply(move)
                prevPosition = beforePos
                position = afterUser
                lastMove = move
                selectedSquare = -1
                legalMoves = emptyList()

                thinking = true
                scope.launch {
                    val evalAfter = withContext(Dispatchers.Default) {
                        val engine = Stockfish.create(context) ?: Searcher(maxDepth = bot.searchDepth.coerceAtMost(3))
                        engine.use { it.analyse(afterUser) }
                    }
                    if (whisperEnabled) {
                        val whisper = SparringBotsCore.evaluateCoachWhisper(
                            beforeSideCp = lastWhiteCp,
                            afterSideCp = evalAfter.scoreCp,
                            playedSan = san,
                            coachId = coachId
                        )
                        if (whisper.triggered) {
                            thinking = false
                            whisperWarning = whisper.message
                            return@launch
                        }
                    }
                    lastWhiteCp = evalAfter.scoreCp
                    val reply = evalAfter.bestMove ?: MoveGenerator.legalMoves(afterUser).firstOrNull()
                    thinking = false
                    if (reply != null) {
                        val replySan = San.toSan(afterUser, reply)
                        position = afterUser.apply(reply)
                        lastMove = reply
                        statusText = "${bot.name} played $replySan."
                    } else {
                        statusText = "Game finished!"
                    }
                }
            } else {
                val piece = position.pieceAt(sq)
                if (piece != null && piece.color == Color.WHITE) {
                    selectedSquare = sq
                    legalMoves = MoveGenerator.legalMovesFrom(position, sq)
                } else {
                    selectedSquare = -1
                    legalMoves = emptyList()
                }
            }
        },
        modifier = Modifier.fillMaxWidth()
    )

    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        if (whisperWarning != null) {
            Button(
                onClick = {
                    position = prevPosition ?: Position.INITIAL
                    whisperWarning = null
                    statusText = "Move taken back — re-scan checks, captures, and loose pieces!"
                },
                modifier = Modifier.weight(1f)
            ) { Text("Take Back & Retry") }
        } else {
            OutlinedButton(
                onClick = {
                    if (!isPro && !whisperEnabled) onOpenPro() else whisperEnabled = !whisperEnabled
                }
            ) { Text(if (whisperEnabled) "Whisper: ON" else "Whisper: OFF") }
            Button(
                onClick = {
                    position = Position.INITIAL
                    prevPosition = null
                    lastMove = null
                    whisperWarning = null
                    lastWhiteCp = 20
                    statusText = "New match started vs ${bot.name} (${bot.elo})."
                },
                modifier = Modifier.weight(1f)
            ) { Text("New Match") }
        }
    }
}
