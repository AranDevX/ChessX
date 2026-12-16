package com.example.chessx.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color as ComposeColor
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.chessx.chess.Color as ChessColor
import com.example.chessx.chess.GameStep
import com.example.chessx.engine.GameAnalysis
import com.example.chessx.engine.MoveQuality
import com.example.chessx.engine.OpeningSummary
import com.example.chessx.engine.PlayerReport
import com.example.chessx.engine.PositionAnalysis
import com.example.chessx.ui.theme.ChessXTheme
import kotlin.math.abs
import kotlin.math.exp

// ---------------------------------------------------------------------------
// Colours and text used for the review
// ---------------------------------------------------------------------------

/** The little marker shown after a reviewed move, e.g. "??" for a blunder. */
fun qualityMarker(quality: MoveQuality): String = when (quality) {
    MoveQuality.BEST -> "★"
    MoveQuality.GOOD -> "!"
    MoveQuality.INACCURACY -> "?!"
    MoveQuality.MISTAKE -> "?"
    MoveQuality.BLUNDER -> "??"
    MoveQuality.SACRIFICE -> "‼"
    MoveQuality.BOOK -> "B"
}

/** The colour of a review marker. Kept as plain colours so it works in any theme. */
fun qualityColor(quality: MoveQuality): ComposeColor = when (quality) {
    MoveQuality.BEST -> ComposeColor(0xFF1565C0)
    MoveQuality.GOOD -> ComposeColor(0xFF2E7D32)
    MoveQuality.INACCURACY -> ComposeColor(0xFFF9A825)
    MoveQuality.MISTAKE -> ComposeColor(0xFFEF6C00)
    MoveQuality.BLUNDER -> ComposeColor(0xFFC62828)
    MoveQuality.SACRIFICE -> ComposeColor(0xFF6A1B9A)
    MoveQuality.BOOK -> ComposeColor(0xFF616161)
}

/**
 * A short score for display: "+1.2" means White is 1.2 pawns ahead, and
 * "+M3" means White forces mate in three moves.
 */
fun evaluationText(scoreCp: Int, mateIn: Int?): String {
    if (mateIn != null) {
        return when {
            mateIn > 0 -> "+M$mateIn"
            mateIn < 0 -> "-M${-mateIn}"
            else -> if (scoreCp >= 0) "+#" else "-#"
        }
    }
    val magnitude = abs(scoreCp)
    val pawns = magnitude / 100
    val tenths = (magnitude % 100) / 10
    val sign = if (scoreCp > 0) "+" else if (scoreCp < 0) "-" else ""
    return "$sign$pawns.$tenths"
}

/**
 * Share of the bar given to White, from 0 to 1.
 *
 * Uses the usual logistic curve on the score, so 0.0 is a level position and
 * a big advantage fills most of the bar. A forced mate fills it completely.
 */
fun whiteShare(scoreCp: Int, mateIn: Int?): Float {
    val share = if (mateIn != null) {
        if (scoreCp >= 0) 1.0 else 0.0
    } else {
        1.0 / (1.0 + exp(-scoreCp / 400.0))
    }
    return share.coerceIn(0.02, 0.98).toFloat()
}

/**
 * A vertical bar next to the board: White's share grows from the bottom.
 * White is always at the bottom, so the bar means the same thing after flipping
 * the board. The score itself is written on the bar, rotated like a spine label
 * ("+1.2", "-M3", ...), with a dark backing pill so it stays readable whichever
 * colour is behind it.
 */
@Composable
fun EvaluationBar(
    scoreCp: Int,
    mateIn: Int?,
    modifier: Modifier = Modifier
) {
    val share = whiteShare(scoreCp, mateIn)
    val label = evaluationText(scoreCp, mateIn)
    Box(
        modifier = modifier
            .width(22.dp)
            .clip(RoundedCornerShape(6.dp))
            .border(1.dp, ComposeColor(0x66000000), RoundedCornerShape(6.dp))
            .semantics { contentDescription = "Evaluation $label" }
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f - share)
                    .background(ComposeColor(0xFF555555))
            )
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(share)
                    .background(ComposeColor(0xFFF2F2F2))
            )
        }
        Text(
            text = label,
            modifier = Modifier
                .align(Alignment.Center)
                .rotate(-90f)
                .clip(RoundedCornerShape(4.dp))
                .background(ComposeColor(0xB3151515))
                .padding(horizontal = 4.dp, vertical = 1.dp),
            color = ComposeColor.White,
            fontSize = 10.sp,
            lineHeight = 12.sp,
            fontWeight = FontWeight.Bold,
            maxLines = 1
        )
    }
}

// ---------------------------------------------------------------------------
// Summary card
// ---------------------------------------------------------------------------

/** The review summary: an accuracy percentage and the notable mistakes per player. */
@Composable
fun AnalysisSummary(
    analysis: GameAnalysis,
    whiteName: String,
    blackName: String,
    modifier: Modifier = Modifier,
    practice: List<PracticeItem> = emptyList(),
    onPractise: (Int) -> Unit = {},
    /** How many of the mistakes can be turned into an answerable puzzle. */
    drillSize: Int = 0,
    onStartDrill: () -> Unit = {}
) {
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
                    text = "Game review",
                    modifier = Modifier.weight(1f),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold
                )
                Text(
                    text = analysis.engineName,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            analysis.opening?.let { opening ->
                Text(
                    text = openingLine(opening),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            PlayerReportLine(name = whiteName.ifBlank { "White" }, report = analysis.white)
            PlayerReportLine(name = blackName.ifBlank { "Black" }, report = analysis.black)
            if (practice.isNotEmpty()) {
                Text(
                    text = "Practise these mistakes",
                    style = MaterialTheme.typography.bodySmall,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                for (item in practice) {
                    TextButton(
                        onClick = { onPractise(item.stepIndex) },
                        contentPadding = PaddingValues(horizontal = 0.dp, vertical = 0.dp)
                    ) {
                        Text(
                            text = "${item.label} ${qualityMarker(item.quality)} — try again",
                            style = MaterialTheme.typography.bodyMedium,
                            color = qualityColor(item.quality)
                        )
                    }
                }
                if (drillSize > 0) {
                    Button(
                        onClick = onStartDrill,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("Start puzzle drill ($drillSize)")
                    }
                }
            }
            Text(
                text = "★ best · ! good · ?! inaccuracy · ? mistake · ?? blunder · ‼ sacrifice · B book",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun PlayerReportLine(name: String, report: PlayerReport) {
    Column {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = name,
                modifier = Modifier.weight(1f),
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.Medium
            )
            Text(
                text = "${report.accuracyPercent}% accuracy",
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.SemiBold
            )
        }
        Text(
            text = summaryLine(report),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        phaseLine(report)?.let { line ->
            Text(
                text = line,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

/** "Opening 96% · Middlegame 71% · Endgame 88%", or null when nothing is graded. */
internal fun phaseLine(report: PlayerReport): String? {
    if (report.phases.isEmpty()) {
        return null
    }
    return report.phases.joinToString(" · ") { phase ->
        "${phase.phase.title} ${phase.accuracyPercent}%"
    }
}

/** One "retry this move" entry in the review card. */
data class PracticeItem(
    val stepIndex: Int,
    /** "13." or "13..." plus the move, e.g. "13. Rxd7". */
    val label: String,
    val quality: MoveQuality
)

/**
 * The serious errors in the game — from both players — as entries for
 * "try again".
 *
 * Only mistakes and blunders are offered: an inaccuracy is usually fine to
 * leave alone, and a long game could otherwise fill the card with buttons.
 * A move the engine would have played itself is skipped too (see
 * [canPractise]): there would be no better answer to find.
 * [limit] keeps the review card short.
 */
fun practiceItems(
    analysis: GameAnalysis,
    steps: List<GameStep>,
    limit: Int = 4
): List<PracticeItem> = analysis.reviews.mapIndexedNotNull { index, review ->
    if (review == null) {
        return@mapIndexedNotNull null
    }
    // canPractise also skips a "blunder" the engine would have played itself.
    if (!canPractise(review)) {
        return@mapIndexedNotNull null
    }
    val step = steps.getOrNull(index) ?: return@mapIndexedNotNull null
    val before = steps.getOrNull(index - 1)?.position ?: return@mapIndexedNotNull null
    val dots = if (before.sideToMove == ChessColor.BLACK) "..." else "."
    PracticeItem(
        stepIndex = index,
        label = "${before.fullmoveNumber}$dots ${step.san.orEmpty()}",
        quality = review.quality
    )
}.take(limit)

/** "2 blunders, 1 mistake · average loss 64 cp" (or similar). */
private fun summaryLine(report: PlayerReport): String {
    val parts = listOf(
        MoveQuality.BLUNDER,
        MoveQuality.MISTAKE,
        MoveQuality.INACCURACY
    ).mapNotNull { quality ->
        val count = report.count(quality)
        if (count > 0) {
            // "1 mistake" but "2 mistakes".
            val word = quality.title.lowercase()
            "$count ${if (count == 1) word else plural(word)}"
        } else {
            null
        }
    }.toMutableList()
    if (report.bookMoves > 0) {
        parts += if (report.bookMoves == 1) {
            "1 book move"
        } else {
            "${report.bookMoves} book moves"
        }
    }
    val summary = if (parts.isEmpty()) "no serious errors" else parts.joinToString(", ")
    return "$summary · average loss ${report.averageLossCp} cp"
}

/**
 * "Opening: Italian Game (C50) · book through move 3".
 *
 * The move number is the full move in which theory ends, e.g. five book plies
 * means both sides followed the book up to White's third move.
 */
internal fun openingLine(opening: OpeningSummary): String {
    val throughMove = (opening.bookPlies + 1) / 2
    return "Opening: ${opening.name} (${opening.eco}) · book through move $throughMove"
}

private fun plural(word: String): String =
    if (word.endsWith("y")) word.dropLast(1) + "ies" else word + "s"

// ---------------------------------------------------------------------------
// Preview
// ---------------------------------------------------------------------------

@Preview(showBackground = true, widthDp = 360)
@Composable
private fun AnalysisSummaryPreview() {
    val analysis = GameAnalysis(
        positions = listOf(PositionAnalysis(30, null, null, null)),
        reviews = listOf(null, null),
        white = PlayerReport(
            moveCount = 17,
            accuracyPercent = 88,
            averageLossCp = 28,
            counts = mapOf(MoveQuality.BEST to 9, MoveQuality.GOOD to 5, MoveQuality.MISTAKE to 2, MoveQuality.BLUNDER to 1)
        ),
        black = PlayerReport(
            moveCount = 17,
            accuracyPercent = 71,
            averageLossCp = 74,
            counts = mapOf(MoveQuality.GOOD to 8, MoveQuality.INACCURACY to 4, MoveQuality.MISTAKE to 3, MoveQuality.BLUNDER to 2)
        )
    )
    ChessXTheme {
        Column(modifier = Modifier.padding(12.dp)) {
            AnalysisSummary(analysis = analysis, whiteName = "Paul Morphy", blackName = "Duke Karl")
            Row(
                modifier = Modifier
                    .padding(top = 12.dp)
                    .height(90.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                EvaluationBar(scoreCp = 30, mateIn = null, modifier = Modifier.fillMaxHeight())
                EvaluationBar(scoreCp = -260, mateIn = null, modifier = Modifier.fillMaxHeight())
                EvaluationBar(scoreCp = 0, mateIn = 3, modifier = Modifier.fillMaxHeight())
            }
        }
    }
}
