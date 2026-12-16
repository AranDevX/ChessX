package com.example.chessx.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color as ComposeColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.example.chessx.chess.Color as ChessColor
import com.example.chessx.chess.GameReplay
import com.example.chessx.chess.GameStatus
import com.example.chessx.chess.GameStep
import com.example.chessx.chess.Move
import com.example.chessx.chess.MoveGenerator
import com.example.chessx.chess.Position
import com.example.chessx.chess.San
import com.example.chessx.chess.status
import com.example.chessx.engine.AnalysisConfig
import com.example.chessx.engine.AnalysisEngine
import com.example.chessx.engine.BundledOpenings
import com.example.chessx.engine.Evaluator
import com.example.chessx.engine.GameAnalysis
import com.example.chessx.engine.GameAnalyzer
import com.example.chessx.engine.MoveExplanations
import com.example.chessx.engine.MoveQuality
import com.example.chessx.engine.MoveReview
import com.example.chessx.engine.PositionAnalysis
import com.example.chessx.engine.Stockfish
import com.example.chessx.pgn.PgnGame
import com.example.chessx.pgn.PgnParseResult
import com.example.chessx.pgn.PgnParser
import com.example.chessx.ui.theme.ChessXTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.IOException
import kotlin.math.abs

/**
 * Shows a loaded game: the board, playback controls and the move list.
 *
 * The user can step through the PGN, jump to any move, or tap pieces on the
 * board to play a move. Playing a move that differs from the PGN starts a
 * variation: the moves after the current position are replaced, and
 * "Back to PGN" restores the original game.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun GameScreen(
    pgn: String,
    onBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    // Parsing again here keeps the screen self-contained and survives rotation,
    // because the PGN text itself is saved by the caller.
    val game = remember(pgn) {
        (PgnParser.parse(pgn) as? PgnParseResult.Success)?.game
            ?: PgnGame(headers = emptyMap(), moves = emptyList())
    }
    val timeline = remember(pgn) { GameReplay.replay(game) }

    // The line currently shown on screen (starting position + moves).
    var steps by remember(pgn) { mutableStateOf(timeline.steps) }
    var currentIndex by rememberSaveable(pgn) { mutableIntStateOf(0) }
    var selectedSquare by remember(pgn) { mutableIntStateOf(NO_SQUARE) }
    var selectedMoves by remember(pgn) { mutableStateOf<List<Move>>(emptyList()) }
    var pendingPromotion by remember(pgn) { mutableStateOf<PendingPromotion?>(null) }
    var flipped by rememberSaveable(pgn) { mutableStateOf(false) }
    val listState = rememberLazyListState()

    // --- Game review state ----------------------------------------------
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    var analysis by remember(pgn) { mutableStateOf<GameAnalysis?>(null) }
    // The exact line the analysis belongs to. Playing a different move makes
    // the old review meaningless, so it is hidden instead of being shown wrong.
    var analysisSteps by remember(pgn) { mutableStateOf<List<GameStep>?>(null) }
    var analysisJob by remember(pgn) { mutableStateOf<Job?>(null) }
    var analysisRunning by remember(pgn) { mutableStateOf(false) }
    var analysisProgress by remember(pgn) { mutableStateOf<Pair<Int, Int>?>(null) }
    // "Stockfish 19" or "ChessX engine": shown while the review runs.
    var analysisEngineLabel by remember(pgn) { mutableStateOf<String?>(null) }
    // Positions the running review has already scored, keyed by step index.
    // They let the evaluation bar and the best-move arrow update on the fly
    // instead of waiting for the whole game to finish.
    var livePositions by remember(pgn) { mutableStateOf<Map<Int, PositionAnalysis>>(emptyMap()) }
    // A mistake the player is trying to find a better answer to. The bad move
    // is taken back and the board waits for a new one.
    var practice by remember(pgn) { mutableStateOf<Practice?>(null) }
    // A puzzle drill over the review's mistakes, or null when not drilling.
    var drill by remember(pgn) { mutableStateOf<DrillState?>(null) }
    // Where the player was before the drill, so finishing puts them back there.
    var drillReturnIndex by remember(pgn) { mutableIntStateOf(0) }

    val index = currentIndex.coerceIn(0, steps.lastIndex)
    val position = steps[index].position
    val lastMove = steps[index].move
    val isVariation = steps != timeline.steps
    val moveRows = remember(steps) { buildMoveRows(steps) }
    val activeAnalysis = analysis?.takeIf { analysisSteps == steps }
    // Mistakes and blunders the review card offers to replay.
    val practiseItems = activeAnalysis?.let { practiceItems(it, steps) }.orEmpty()
    // The bundled opening book is read once per app process.
    val openings = remember(context) { BundledOpenings.get(context) }

    fun clearSelection() {
        selectedSquare = NO_SQUARE
        selectedMoves = emptyList()
        pendingPromotion = null
    }

    fun goTo(target: Int) {
        currentIndex = target.coerceIn(0, steps.lastIndex)
        clearSelection()
    }

    /** Throws away any review, usually because the game line changed. */
    fun clearAnalysis() {
        analysisJob?.cancel()
        analysisJob = null
        analysis = null
        analysisSteps = null
        analysisRunning = false
        analysisProgress = null
        analysisEngineLabel = null
        livePositions = emptyMap()
    }

    /**
     * Reviews the line currently on screen in the background.
     *
     * The bundled Stockfish engine is tried first; if it cannot run on this
     * device the review uses our own small engine instead. Progress is shown
     * under the move list and the whole job can be stopped with "Stop".
     */
    fun startAnalysis(target: List<GameStep> = steps) {
        clearAnalysis()
        analysisRunning = true
        analysisProgress = 0 to target.size

        lateinit var job: Job
        job = scope.launch {
            // Searching is CPU heavy, so keep it off the UI thread.
            // Updating Compose state from here is safe: snapshot state is thread-safe.
            val result = withContext(Dispatchers.Default) {
                fun reviewLine(config: AnalysisConfig, engine: AnalysisEngine?) =
                    GameAnalyzer.analyze(
                        steps = target,
                        config = config,
                        engine = engine,
                        isCancelled = { !isActive },
                        onProgress = { done, total -> analysisProgress = done to total },
                        onPosition = { positionIndex, positionAnalysis ->
                            // Move the update onto the UI thread so it cannot
                            // race with Stop, Re-analyze or a variation. A result
                            // from an old job is ignored because analysisJob has
                            // already changed by the time the update runs.
                            scope.launch {
                                if (analysisJob === job) {
                                    livePositions =
                                        livePositions + (positionIndex to positionAnalysis)
                                }
                            }
                        },
                        // Opening theory is recognised so it is not graded as a
                        // mistake, and so the summary can name the opening.
                        book = openings
                    )

                val stockfish = Stockfish.create(context)
                if (stockfish == null) {
                    // No usable Stockfish on this device: use our own engine.
                    analysisEngineLabel = "ChessX engine"
                    reviewLine(BUILT_IN_ENGINE_CONFIG, null)
                } else {
                    analysisEngineLabel = stockfish.name
                    try {
                        reviewLine(Stockfish.CONFIG, stockfish)
                    } catch (error: IOException) {
                        // Stockfish died mid-review (killed by the system, OOM,
                        // unexpected protocol error). Retry from the start with
                        // the built-in engine instead of crashing.
                        if (!isActive) {
                            null
                        } else {
                            analysisEngineLabel = "ChessX engine"
                            analysisProgress = 0 to target.size
                            reviewLine(BUILT_IN_ENGINE_CONFIG, null)
                        }
                    } finally {
                        // Release the Stockfish process in every case.
                        stockfish.close()
                    }
                }
            }
            // Only touch the state if this job is still the active one. After
            // Stop, or a newer analysis, an older coroutine must not finish and
            // overwrite the newer state.
            if (analysisJob === job) {
                if (result != null) {
                    analysis = result
                    analysisSteps = target
                    // The complete review replaces the partial live scores.
                    livePositions = emptyMap()
                }
                analysisRunning = false
                analysisProgress = null
                analysisJob = null
            }
        }
        analysisJob = job
    }

    fun stopAnalysis() {
        analysisJob?.cancel()
        analysisJob = null
        analysisRunning = false
        analysisProgress = null
    }

    fun playMove(move: Move) {
        // A retry waiting at this position: the move about to be played is the answer.
        val retry = practice?.takeIf { index == it.stepIndex - 1 }
        val playedSan = San.toSan(position, move)
        // The drill is on, and its current puzzle is exactly this position.
        val drilling = drill
        val answeringDrill = drilling?.takeIf {
            !it.answered && it.current?.stepIndex == index + 1
        }
        val existingNext = steps.getOrNull(index + 1)
        if (existingNext != null && existingNext.move == move) {
            // The move is exactly the next move of the current line: just follow it.
            currentIndex = index + 1
        } else {
            // A different move starts a variation; later moves are dropped.
            val nextPosition = position.apply(move)
            val step = GameStep(move = move, san = playedSan, position = nextPosition)
            steps = steps.take(index + 1) + step
            currentIndex = index + 1
            // The review described the old line, so it no longer applies. A drill
            // keeps it: finishing the drill restores the line and its labels.
            if (drilling == null) clearAnalysis()
        }
        // Say straight away whether the retry found the engine's move.
        if (retry != null) {
            val verdict = when {
                retry.bestMove != null && retry.bestMove == move ->
                    "Correct — $playedSan is the engine's best move."
                retry.bestSan != null ->
                    "You played $playedSan. The engine preferred ${retry.bestSan}."
                else -> "You played $playedSan."
            }
            practice = retry.copy(result = verdict)
        }
        if (answeringDrill != null) {
            drill = answeringDrill.answer(move, playedSan)
        }
        clearSelection()
    }

    /**
     * Takes the reviewed move at [target] back, so the player can look for a
     * better one. The rest of the line is dropped (it is a variation now) and
     * "Back to PGN" restores the original game.
     */
    fun startPractice(target: Int) {
        val result = activeAnalysis ?: return
        val step = steps.getOrNull(target) ?: return
        val badMove = step.move ?: return
        val review = result.reviewAt(target) ?: return
        if (target !in 1..steps.lastIndex) return

        val before = result.positions.getOrNull(target - 1)
        practice = Practice(
            stepIndex = target,
            playedSan = step.san.orEmpty(),
            quality = review.quality,
            bestSan = before?.bestSan,
            bestMove = before?.bestMove
        )
        // Drop the move that is being retried and everything after it.
        steps = steps.take(target)
        currentIndex = target - 1
        // Pre-select the piece that moved, as a gentle hint.
        selectedSquare = badMove.from
        selectedMoves = MoveGenerator.legalMovesFrom(steps[currentIndex].position, badMove.from)
        pendingPromotion = null
    }

    /** Puts the board on the puzzle's position, with the mistake not yet played. */
    fun showPuzzle(state: DrillState) {
        val puzzle = state.current ?: return
        steps = timeline.steps.take(puzzle.stepIndex)
        currentIndex = puzzle.stepIndex - 1
        clearSelection()
    }

    /**
     * Starts a drill over the review's biggest mistakes: each one is taken back
     * and the player looks for the engine's move instead. One point per move
     * found. The review is kept while drilling, so finishing the drill brings
     * the labels back without another engine pass.
     */
    fun startDrill() {
        val result = activeAnalysis ?: return
        val puzzles = drillPuzzles(result, timeline.steps)
        if (puzzles.isEmpty()) return
        drillReturnIndex = index
        practice = null
        val state = DrillState(puzzles)
        drill = state
        showPuzzle(state)
    }

    /** Leaves the drill and puts the original game and its review back. */
    fun finishDrill() {
        drill = null
        steps = timeline.steps
        currentIndex = drillReturnIndex.coerceIn(0, steps.lastIndex)
        clearSelection()
    }

    fun onSquareClick(square: Int) {
        if (pendingPromotion != null) return

        // 1. Tapped a legal destination of the selected piece: play that move.
        val matching = selectedMoves.filter { it.to == square }
        if (matching.isNotEmpty()) {
            val promotions = matching.filter { it.promotion != null }
            if (promotions.isNotEmpty()) {
                pendingPromotion = PendingPromotion(promotions)
                selectedSquare = NO_SQUARE
                selectedMoves = emptyList()
            } else {
                playMove(matching.first())
            }
            return
        }

        // 2. Otherwise select a piece of the side to move, or deselect.
        val piece = position.pieceAt(square)
        if (piece != null && piece.color == position.sideToMove) {
            if (selectedSquare == square) {
                clearSelection()
            } else {
                selectedSquare = square
                selectedMoves = MoveGenerator.legalMovesFrom(position, square)
            }
        } else {
            clearSelection()
        }
    }

    val status = position.status()
    val checkSquare = if (status == GameStatus.CHECK || status == GameStatus.CHECKMATE) {
        MoveGenerator.findKing(position, position.sideToMove).takeIf { it >= 0 }
    } else {
        null
    }

    // Keep the current move visible in the move list while navigating.
    // When the review summary is shown above the moves, every row moves down by one.
    val summaryOffset = if (activeAnalysis != null) 1 else 0
    val currentRowIndex = moveRows.indexOfFirst { it.whiteIndex == index || it.blackIndex == index }
    LaunchedEffect(index, moveRows.size) {
        if (currentRowIndex >= 0) listState.animateScrollToItem(currentRowIndex + summaryOffset)
    }

    // When a review arrives, show its summary at the top of the list.
    LaunchedEffect(activeAnalysis) {
        if (activeAnalysis != null) listState.animateScrollToItem(0)
    }

    // A game is reviewed automatically as soon as it is opened, so the labels,
    // the evaluation and the best-move arrow appear without pressing anything.
    // Previews skip this: running an engine search there would only slow down
    // Android Studio's preview pane.
    val inPreview = LocalInspectionMode.current
    LaunchedEffect(pgn) {
        if (!inPreview && steps.size > 1) {
            startAnalysis()
        }
    }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        topBar = {
            TopAppBar(
                navigationIcon = {
                    TextButton(onClick = onBack) { Text("Back") }
                },
                title = {
                    Column {
                        Text(
                            text = "${game.white} vs ${game.black}",
                            style = MaterialTheme.typography.titleMedium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = subtitleFor(game),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                },
                actions = {
                    TextButton(onClick = { flipped = !flipped }) {
                        Text(if (flipped) "Normal" else "Flip")
                    }
                }
            )
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .padding(horizontal = 12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            timeline.error?.let { ErrorBanner(message = it) }

            // The position currently shown, as the engine sees it: the search
            // score when a review exists, otherwise the fast static evaluation.
            // Once the whole game is reviewed this comes from the final result;
            // while it is still running, or after pressing Stop, use whatever
            // the review has scored so far for this position.
            val shownAnalysis = activeAnalysis?.positions?.getOrNull(index)
                ?: livePositions[index]
            val boardScore = shownAnalysis?.scoreCp ?: Evaluator.evaluate(position)
            // The engine's suggestion for the player to move in the position on
            // screen. Check it is legal first, so a stale result can never draw
            // an arrow for a move that is not allowed here.
            val bestMoveHint = shownAnalysis?.bestMove?.takeIf { move ->
                MoveGenerator.legalMoves(position).any { it == move }
            }

            Box(modifier = Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                Box(
                    modifier = Modifier
                        .widthIn(max = 480.dp)
                        .fillMaxWidth()
                ) {
                    ChessBoard(
                        position = position,
                        selectedSquare = selectedSquare.takeIf { it >= 0 },
                        legalMoves = selectedMoves,
                        lastMove = lastMove,
                        checkSquare = checkSquare,
                        flipped = flipped,
                        onSquareClick = { onSquareClick(it) },
                        // Leave a strip on the right for the evaluation bar, so
                        // the bar and its number never cover the h-file.
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(end = 26.dp),
                        bestMove = bestMoveHint
                    )

                    // White's share of the bar grows from the bottom, so it means
                    // the same thing whichever way the board is turned.
                    Box(modifier = Modifier.matchParentSize()) {
                        EvaluationBar(
                            scoreCp = boardScore,
                            mateIn = shownAnalysis?.mateIn,
                            modifier = Modifier
                                .align(Alignment.CenterEnd)
                                .fillMaxHeight()
                                .padding(vertical = 1.dp)
                        )
                    }
                }
            }

            // Whose turn it is, plus a way back to the original PGN line.
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = statusText(index, steps, position, status),
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.Medium
                    )
                    val hint = buildString {
                        if (shownAnalysis != null) {
                            append("Eval ")
                            append(evaluationText(shownAnalysis.scoreCp, shownAnalysis.mateIn))
                            shownAnalysis.bestSan?.let { append(" · best ").append(it) }
                        }
                    }
                    if (hint.isNotEmpty()) {
                        Text(
                            text = hint,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    // What the last move's label means, once the review knows it.
                    val explanation = explanationFor(activeAnalysis, index, status)
                    if (explanation != null) {
                        Text(
                            text = explanation,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    // Practice mode: ask for a better move, then report back.
                    val practiceText = practice?.let { current ->
                        when {
                            current.result != null && index == current.stepIndex -> current.result
                            current.result == null && index == current.stepIndex - 1 ->
                                "Your turn — can you beat your ${current.quality.title.lowercase()}, " +
                                    "${current.playedSan}?"
                            else -> null
                        }
                    }
                    if (practiceText != null) {
                        Text(
                            text = practiceText,
                            style = MaterialTheme.typography.bodySmall,
                            fontWeight = FontWeight.Medium
                        )
                    }
                }
                val retryable = activeAnalysis?.reviewAt(index)?.let { canPractise(it) } == true
                if (retryable && practice?.stepIndex != index) {
                    TextButton(onClick = { startPractice(index) }) {
                        Text("Try again")
                    }
                }
                // A drill keeps the board: it decides which puzzle is shown.
                if (isVariation && drill == null) {
                    TextButton(onClick = {
                        steps = timeline.steps
                        currentIndex = 0
                        clearSelection()
                        practice = null
                        // The review of a variation does not describe the PGN,
                        // so start a fresh one for the original line.
                        startAnalysis(timeline.steps)
                    }) {
                        Text("Back to PGN")
                    }
                }
            }

            // A running drill gets its own bar: prompt, verdict and the score.
            drill?.let { state ->
                DrillCard(
                    state = state,
                    onNext = {
                        val next = state.next()
                        drill = next
                        if (!next.finished) showPuzzle(next)
                    },
                    onFinish = { finishDrill() }
                )
            }

            // Playback controls.
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(
                    onClick = { goTo(0) },
                    enabled = index > 0,
                    modifier = Modifier.weight(1f),
                    contentPadding = PaddingValues(vertical = 6.dp, horizontal = 4.dp)
                ) { Text("|<") }
                OutlinedButton(
                    onClick = { goTo(index - 1) },
                    enabled = index > 0,
                    modifier = Modifier.weight(1f),
                    contentPadding = PaddingValues(vertical = 6.dp, horizontal = 4.dp)
                ) { Text("< Prev") }
                OutlinedButton(
                    onClick = { goTo(index + 1) },
                    enabled = index < steps.lastIndex,
                    modifier = Modifier.weight(1f),
                    contentPadding = PaddingValues(vertical = 6.dp, horizontal = 4.dp)
                ) { Text("Next >") }
                OutlinedButton(
                    onClick = { goTo(steps.lastIndex) },
                    enabled = index < steps.lastIndex,
                    modifier = Modifier.weight(1f),
                    contentPadding = PaddingValues(vertical = 6.dp, horizontal = 4.dp)
                ) { Text(">|") }
            }

            // Section header plus the review button.
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Moves",
                    modifier = Modifier.weight(1f),
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                if (moveRows.isNotEmpty() && drill == null) {
                    TextButton(
                        onClick = { if (analysisRunning) stopAnalysis() else startAnalysis() },
                        contentPadding = PaddingValues(horizontal = 8.dp)
                    ) {
                        Text(
                            when {
                                analysisRunning -> "Stop"
                                activeAnalysis != null -> "Re-analyze"
                                else -> "Analyze"
                            }
                        )
                    }
                }
            }

            if (analysisRunning) {
                val progress = analysisProgress
                val fraction = if (progress == null || progress.second == 0) {
                    0f
                } else {
                    progress.first.toFloat() / progress.second
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    LinearProgressIndicator(
                        progress = { fraction },
                        modifier = Modifier.weight(1f)
                    )
                    Text(
                        text = buildString {
                            analysisEngineLabel?.let { append(it).append(" · ") }
                            progress?.let { append("${it.first}/${it.second}") }
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            if (moveRows.isEmpty()) {
                Text(
                    text = "No moves yet. Tap a piece on the board to play a move.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(vertical = 12.dp)
                )
                Spacer(modifier = Modifier.weight(1f))
            } else {
                LazyColumn(
                    state = listState,
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                    contentPadding = PaddingValues(bottom = 16.dp)
                ) {
                    activeAnalysis?.let { result ->
                        item {
                            AnalysisSummary(
                                analysis = result,
                                whiteName = game.white,
                                blackName = game.black,
                                modifier = Modifier.padding(bottom = 6.dp),
                                practice = practiseItems,
                                onPractise = { startPractice(it) },
                                drillSize = drillPuzzles(result, steps).size,
                                onStartDrill = { startDrill() }
                            )
                        }
                    }
                    items(moveRows) { row ->
                        MoveRow(
                            row = row,
                            currentIndex = index,
                            analysis = activeAnalysis,
                            onMoveClick = { goTo(it) }
                        )
                    }
                }
            }
        }
    }

    pendingPromotion?.let { pending ->
        PromotionDialog(
            moves = pending.moves,
            onPick = { playMove(it) },
            onDismiss = { pendingPromotion = null }
        )
    }
}

// ---------------------------------------------------------------------------
// Move list
// ---------------------------------------------------------------------------

/** Value of "no square selected" for the Int state that holds the selection. */
private const val NO_SQUARE = -1

/** How hard the built-in fallback engine searches each position. */
private val BUILT_IN_ENGINE_CONFIG = AnalysisConfig(depth = 4, timePerMoveMs = 600L)

/** One visual row of the move list, e.g. "12. O-O-O Rd8". */
private data class MoveListRow(
    val number: Int,
    val whiteIndex: Int?,
    val whiteSan: String?,
    val blackIndex: Int?,
    val blackSan: String?
)

/** A pawn promotion waiting for the user to choose a piece. */
private data class PendingPromotion(val moves: List<Move>)

/**
 * A mistake the player is replaying. [bestSan] and [bestMove] are the engine's
 * answer in the position before the bad move, kept here because the review is
 * thrown away as soon as the line changes to a variation.
 */
private data class Practice(
    val stepIndex: Int,
    val playedSan: String,
    val quality: MoveQuality,
    val bestSan: String?,
    val bestMove: Move?,
    /** What the player did this time, after the retry has been played. */
    val result: String? = null
)

/**
 * Groups the steps (skipping step 0, the starting position) into numbered
 * rows. Uses the position before each move so games started from a FEN
 * header, where Black moves first, are numbered correctly too.
 */
private fun buildMoveRows(steps: List<GameStep>): List<MoveListRow> {
    val rows = mutableListOf<MoveListRow>()
    var i = 1
    while (i < steps.size) {
        val before = steps[i - 1].position
        val number = before.fullmoveNumber
        if (before.sideToMove == ChessColor.BLACK) {
            rows += MoveListRow(number, null, null, i, steps[i].san)
            i += 1
        } else {
            val blackIndex = if (i + 1 < steps.size) i + 1 else null
            rows += MoveListRow(
                number = number,
                whiteIndex = i,
                whiteSan = steps[i].san,
                blackIndex = blackIndex,
                blackSan = blackIndex?.let { steps[it].san }
            )
            i += 2
        }
    }
    return rows
}

@Composable
private fun MoveRow(
    row: MoveListRow,
    currentIndex: Int,
    analysis: GameAnalysis?,
    onMoveClick: (Int) -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = "${row.number}.",
            modifier = Modifier
                .width(34.dp)
                .padding(start = 4.dp),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        MoveCell(
            san = row.whiteSan,
            stepIndex = row.whiteIndex,
            currentIndex = currentIndex,
            review = row.whiteIndex?.let { analysis?.reviewAt(it) },
            onMoveClick = onMoveClick,
            modifier = Modifier.weight(1f)
        )
        MoveCell(
            san = row.blackSan,
            stepIndex = row.blackIndex,
            currentIndex = currentIndex,
            review = row.blackIndex?.let { analysis?.reviewAt(it) },
            onMoveClick = onMoveClick,
            modifier = Modifier.weight(1f)
        )
    }
}

@Composable
private fun MoveCell(
    san: String?,
    stepIndex: Int?,
    currentIndex: Int,
    review: MoveReview?,
    onMoveClick: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    val isCurrent = stepIndex != null && stepIndex == currentIndex
    val background = if (isCurrent) {
        MaterialTheme.colorScheme.primaryContainer
    } else {
        ComposeColor.Transparent
    }

    Box(
        modifier = modifier
            .clip(RoundedCornerShape(6.dp))
            .background(background)
            .then(
                if (stepIndex != null) Modifier.clickable { onMoveClick(stepIndex) } else Modifier
            )
            .padding(horizontal = 8.dp, vertical = 8.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = san.orEmpty(),
                style = MaterialTheme.typography.bodyMedium,
                fontFamily = FontFamily.Monospace,
                fontWeight = if (isCurrent) FontWeight.Bold else FontWeight.Normal
            )
            if (review != null) {
                Text(
                    text = qualityMarker(review.quality),
                    modifier = Modifier.padding(start = 4.dp),
                    color = qualityColor(review.quality),
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.Bold
                )
            }
        }
    }
}

// ---------------------------------------------------------------------------
// Small pieces
// ---------------------------------------------------------------------------

@Composable
private fun PromotionDialog(moves: List<Move>, onPick: (Move) -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Promote pawn to") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                for (move in moves) {
                    val type = move.promotion ?: continue
                    TextButton(
                        onClick = { onPick(move) },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = pieceGlyph(type) + "  " +
                                type.name.lowercase().replaceFirstChar { it.uppercase() }
                        )
                    }
                }
            }
        },
        confirmButton = {},
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}

@Composable
private fun ErrorBanner(message: String) {
    Text(
        text = message,
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(8.dp))
            .background(MaterialTheme.colorScheme.errorContainer)
            .padding(horizontal = 12.dp, vertical = 8.dp),
        color = MaterialTheme.colorScheme.onErrorContainer,
        style = MaterialTheme.typography.bodySmall
    )
}

private fun statusText(
    index: Int,
    steps: List<GameStep>,
    position: Position,
    status: GameStatus
): String {
    val lastMove = if (index <= 0) {
        "Starting position"
    } else {
        // The move that reached this position, e.g. "12... Rd8".
        val before = steps[index - 1].position
        val prefix = if (before.sideToMove == ChessColor.BLACK) {
            "${before.fullmoveNumber}..."
        } else {
            "${before.fullmoveNumber}."
        }
        "$prefix ${steps[index].san}"
    }

    val turnText = when (status) {
        GameStatus.CHECKMATE -> "checkmate — ${position.sideToMove.opponent.displayName} wins"
        GameStatus.STALEMATE -> "stalemate — draw"
        GameStatus.CHECK -> "${position.sideToMove.displayName} to move — check!"
        GameStatus.ONGOING -> "${position.sideToMove.displayName} to move"
    }

    return "$lastMove · $turnText"
}

/**
 * A sentence about the move that led to [index], or null before the review has
 * produced one. A mate score is turned round for the player who just moved.
 */
private fun explanationFor(
    analysis: GameAnalysis?,
    index: Int,
    status: GameStatus
): String? {
    val review = analysis?.reviewAt(index) ?: return null
    val after = analysis.positions.getOrNull(index)
    val mateAgainstMover = after?.mateIn?.let { mate ->
        val against = if (review.mover == ChessColor.WHITE) mate < 0 else mate > 0
        if (against) abs(mate) else null
    }
    return MoveExplanations.describe(
        MoveExplanations.Input(
            quality = review.quality,
            lossCp = review.lossCp,
            bestSan = analysis.positions.getOrNull(index - 1)?.bestSan,
            wasBestMove = review.wasBestMove,
            deliversCheckmate = status == GameStatus.CHECKMATE && review.quality == MoveQuality.BEST,
            forcedMateAgainstMover = mateAgainstMover
        )
    )
}

private fun subtitleFor(game: PgnGame): String {
    val parts = mutableListOf<String>()
    parts += "Result ${game.result}"
    game.event?.let { parts += it }
    displayDate(game.date)?.let { parts += it }
    return parts.joinToString(" · ")
}

/** "1858.??.??" is shown as just "1858"; full dates are shown unchanged. */
private fun displayDate(date: String?): String? {
    if (date == null) return null
    return if (date.contains("??")) date.substringBefore(".").takeIf { it != "????" } else date
}

@Preview(showBackground = true, widthDp = 380, heightDp = 760)
@Composable
private fun GameScreenPreview() {
    val sample = """
        [Event "Paris"]
        [Date "1858.??.??"]
        [White "Paul Morphy"]
        [Black "Duke Karl / Count Isouard"]
        [Result "1-0"]

        1.e4 e5 2.Nf3 d6 3.d4 Bg4 4.dxe5 Bxf3 5.Qxf3 dxe5 6.Bc4 Nf6 7.Qb3 Qe7
        8.Nc3 c6 9.Bg5 b5 10.Nxb5 cxb5 11.Bxb5+ Nbd7 12.O-O-O Rd8 13.Rxd7 Rxd7
        14.Rd1 Qe6 15.Bxd7+ Nxd7 16.Qb8+ Nxb8 17.Rd8# 1-0
    """.trimIndent()
    ChessXTheme {
        GameScreen(pgn = sample, onBack = {})
    }
}
