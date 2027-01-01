package com.example.chessx.core

import com.example.chessx.chess.Color
import com.example.chessx.chess.GameStatus
import com.example.chessx.chess.Move
import com.example.chessx.chess.Position
import com.example.chessx.chess.San
import com.example.chessx.chess.Squares
import com.example.chessx.chess.status
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * 1:1 Kotlin parity core for Horizon 3 Layers 3.3–3.7:
 *   - Timed Pattern Cycles (Woodpecker speed-up tracker)
 *   - Opening Repertoire Trainer (curated verified lines)
 *   - Endgame Mastery Lab (classical drills + live slip warnings)
 *   - Commander Concept Lessons (interactive Concept -> Challenge runner)
 *   - Commander Sparring Bots (10 profiles + Coach Whisper `epDrop >= 0.18`)
 */

// ---------- Layer 3.3: Pattern Cycles ----------

data class CyclePassRecord(
    val cycleNumber: Int,
    val totalTimeMs: Long,
    val solvedCount: Int,
    val totalCount: Int
) {
    val accuracyPct: Int
        get() = if (totalCount == 0) 0 else ((solvedCount * 100.0) / totalCount).roundToInt()
}

object PatternCyclesEngine {
    fun speedUpFactor(passes: List<CyclePassRecord>): Double {
        if (passes.size < 2) return 1.0
        val first = passes.first().totalTimeMs.coerceAtLeast(1L).toDouble()
        val latest = passes.last().totalTimeMs.coerceAtLeast(1L).toDouble()
        return ((first / latest) * 10.0).roundToInt() / 10.0
    }

    fun recommendedNextTargetMs(latest: CyclePassRecord): Long =
        if (latest.accuracyPct >= 85) (latest.totalTimeMs * 0.55).roundToLong() else latest.totalTimeMs

    private fun Double.roundToLong(): Long = kotlin.math.round(this).toLong()
}

// ---------- Layer 3.4: Opening Repertoire ----------

data class OpeningLine(
    val id: String,
    val eco: String,
    val name: String,
    val side: Color,
    val movesUci: List<String>,
    val planSummary: String,
    val isFreeStarter: Boolean
)

object OpeningRepertoireCatalog {
    val LINES: List<OpeningLine> = listOf(
        OpeningLine(
            id = "rep-italian",
            eco = "C50",
            name = "Italian Game (Giuoco Piano)",
            side = Color.WHITE,
            movesUci = listOf("e2e4", "e7e5", "g1f3", "b8c6", "f1c4", "f8c5", "c2c3", "g8f6", "d2d3"),
            planSummary = "Control e4/d4, castle rapidly, and build a solid center with c3–d4.",
            isFreeStarter = true
        ),
        OpeningLine(
            id = "rep-caro-kann",
            eco = "B12",
            name = "Caro-Kann Defense",
            side = Color.BLACK,
            movesUci = listOf("e2e4", "c7c6", "d2d4", "d7d5", "e4e5", "c8f5", "g1f3", "e7e6"),
            planSummary = "Develop the light-squared bishop OUTSIDE the pawn chain before playing e6.",
            isFreeStarter = true
        ),
        OpeningLine(
            id = "rep-london",
            eco = "D02",
            name = "London System",
            side = Color.WHITE,
            movesUci = listOf("d2d4", "d7d5", "c1f4", "g8f6", "e2e3", "e7e6", "g1f3", "f8d6", "f4g3"),
            planSummary = "Rock-solid triangle (c3–d4–e3) with harmonious piece play and kingside attack.",
            isFreeStarter = false
        ),
        OpeningLine(
            id = "rep-sicilian-najdorf",
            eco = "B90",
            name = "Sicilian Najdorf Setup",
            side = Color.BLACK,
            movesUci = listOf("e2e4", "c7c5", "g1f3", "d7d6", "d2d4", "c5d4", "f3d4", "g8f6", "b1c3", "a7a6"),
            planSummary = "Play ...a6 to control b5 and launch dynamic counterplay down the c-file.",
            isFreeStarter = false
        )
    )
}

// ---------- Layer 3.5: Endgame Mastery Lab ----------

enum class EndgameGoal { WIN, DRAW }

data class EndgameDrill(
    val id: String,
    val tier: Int,
    val title: String,
    val goal: EndgameGoal,
    val side: Color,
    val fen: String,
    val hintMoveUci: String,
    val conceptSummary: String,
    val isFreeStarter: Boolean
)

data class EndgameStatusCheck(
    val status: String, // "playing" | "won" | "draw_held" | "failed"
    val coachAlert: String? = null
)

object EndgameLabCatalog {
    val DRILLS: List<EndgameDrill> = listOf(
        EndgameDrill(
            id = "eg-kq-mate",
            tier = 1,
            title = "King + Queen Checkmate",
            goal = EndgameGoal.WIN,
            side = Color.WHITE,
            fen = "4k3/8/8/8/8/8/3Q4/4K3 w - - 0 1",
            hintMoveUci = "d2d6",
            conceptSummary = "Shrink the enemy king's box without stalemating, bring your king in, and mate.",
            isFreeStarter = true
        ),
        EndgameDrill(
            id = "eg-kr-mate",
            tier = 1,
            title = "King + Rook Box Mate",
            goal = EndgameGoal.WIN,
            side = Color.WHITE,
            fen = "4k3/8/8/4K3/8/8/8/R7 w - - 0 1",
            hintMoveUci = "a1a7",
            conceptSummary = "Cut off the 7th rank with your rook, oppose the kings, and force back-rank mate.",
            isFreeStarter = true
        ),
        EndgameDrill(
            id = "eg-opposition",
            tier = 1,
            title = "King + Pawn Opposition",
            goal = EndgameGoal.WIN,
            side = Color.WHITE,
            fen = "4k3/8/4K3/4P3/8/8/8/8 w - - 0 1",
            hintMoveUci = "e6d6",
            conceptSummary = "Keep your king IN FRONT of the pawn on the 6th rank to force promotion.",
            isFreeStarter = false
        ),
        EndgameDrill(
            id = "eg-lucena",
            tier = 2,
            title = "Lucena Position (Bridge)",
            goal = EndgameGoal.WIN,
            side = Color.WHITE,
            fen = "1K1k4/1P6/8/8/8/8/r7/2R5 w - - 0 1",
            hintMoveUci = "c1c4",
            conceptSummary = "Lift your rook to the 4th rank (Rc4!) to build the bridge blocking rear checks.",
            isFreeStarter = false
        ),
        EndgameDrill(
            id = "eg-philidor",
            tier = 2,
            title = "Philidor Defense (Hold Draw)",
            goal = EndgameGoal.DRAW,
            side = Color.BLACK,
            fen = "r3k3/8/8/4P3/4K3/8/8/R7 b - - 0 1",
            hintMoveUci = "a8a6",
            conceptSummary = "Hold the 6th-rank barrier with Ra6 until the pawn pushes, then switch to rear checks.",
            isFreeStarter = false
        ),
        EndgameDrill(
            id = "eg-breakthrough",
            tier = 3,
            title = "3-vs-3 Pawn Breakthrough",
            goal = EndgameGoal.WIN,
            side = Color.WHITE,
            fen = "8/5ppp/8/5PPP/8/8/1k6/6K1 w - - 0 1",
            hintMoveUci = "g5g6",
            conceptSummary = "Sacrifice g6!! to guarantee an unstoppable passed pawn.",
            isFreeStarter = false
        )
    )

    fun evaluateProgress(
        position: Position,
        drill: EndgameDrill,
        playerEvalCp: Int? = null
    ): EndgameStatusCheck {
        return when (position.status()) {
            GameStatus.CHECKMATE -> {
                val playerWon = position.sideToMove != drill.side
                EndgameStatusCheck(
                    status = if (playerWon) "won" else "failed",
                    coachAlert = if (playerWon) "Endgame converted cleanly!" else "Checkmated — tap Retry."
                )
            }
            GameStatus.STALEMATE -> {
                if (drill.goal == EndgameGoal.DRAW) {
                    EndgameStatusCheck("draw_held", "Fortress held cleanly!")
                } else {
                    EndgameStatusCheck("failed", "Stalemate — watch out for draw traps when winning!")
                }
            }
            else -> {
                val alert = when {
                    drill.goal == EndgameGoal.WIN && playerEvalCp != null && playerEvalCp < 100 ->
                        "Coach Alert: Your advantage slipped below +1.0! Tap Hint or Retry."
                    drill.goal == EndgameGoal.DRAW && playerEvalCp != null && playerEvalCp <= -250 ->
                        "Coach Alert: Your fortress cracked (-2.5+). Reset with Retry."
                    else -> null
                }
                EndgameStatusCheck("playing", alert)
            }
        }
    }
}

// ---------- Layer 3.6: Commander Concept Lessons ----------

data class ConceptLessonStep(
    val isChallenge: Boolean,
    val headline: String,
    val coachText: String,
    val fen: String,
    val solutionUcis: List<String> = emptyList(),
    val hintText: String = "",
    val successText: String = ""
)

data class ConceptLesson(
    val id: String,
    val trackTitle: String,
    val title: String,
    val isFreeTrack: Boolean,
    val steps: List<ConceptLessonStep>
)

object LessonsCatalog {
    val LESSONS: List<ConceptLesson> = listOf(
        ConceptLesson(
            id = "les-f1-safety",
            trackTitle = "Foundations (Free)",
            title = "1. Piece Safety & Hanging Pieces",
            isFreeTrack = true,
            steps = listOf(
                ConceptLessonStep(
                    isChallenge = false,
                    headline = "Loose Pieces Drop Off",
                    coachText = "Always scan for undefended pieces before committing to quiet moves.",
                    fen = "r1b1kbnr/pppp1ppp/2n5/4p2q/4P3/2N5/PPPPBPPP/R1BQK1NR w KQkq - 2 4"
                ),
                ConceptLessonStep(
                    isChallenge = true,
                    headline = "Capture the Free Queen",
                    coachText = "Black left the Queen unguarded on h5 along your e2–h5 diagonal. Take it!",
                    fen = "r1b1kbnr/pppp1ppp/2n5/4p2q/4P3/2N5/PPPPBPPP/R1BQK1NR w KQkq - 2 4",
                    solutionUcis = listOf("e2h5"),
                    hintText = "Look along your light-squared bishop's diagonal from e2 to h5.",
                    successText = "Bxh5! Always check captures before quiet moves."
                )
            )
        ),
        ConceptLesson(
            id = "les-f2-backrank",
            trackTitle = "Foundations (Free)",
            title = "2. Back-Rank Checkmate Vision",
            isFreeTrack = true,
            steps = listOf(
                ConceptLessonStep(
                    isChallenge = false,
                    headline = "The Pawn Cage",
                    coachText = "When a castled king has no escape square ('luft'), one rook check on the 8th rank ends the game.",
                    fen = "6k1/5ppp/8/8/8/8/5PPP/3R2K1 w - - 0 1"
                ),
                ConceptLessonStep(
                    isChallenge = true,
                    headline = "Deliver Back-Rank Mate",
                    coachText = "Black's King is trapped behind its own pawns. Deliver checkmate in one!",
                    fen = "6k1/5ppp/8/8/8/8/5PPP/3R2K1 w - - 0 1",
                    solutionUcis = listOf("d1d8"),
                    hintText = "Slide your d1 rook straight to the 8th rank.",
                    successText = "Rd8#! Always watch both back ranks."
                )
            )
        ),
        ConceptLesson(
            id = "les-t1-forks",
            trackTitle = "Tactical Vision (Pro)",
            title = "3. Royal Knight Forks",
            isFreeTrack = false,
            steps = listOf(
                ConceptLessonStep(
                    isChallenge = true,
                    headline = "Fork King and Rook",
                    coachText = "Jump your b5 knight to attack both e8 and a8 simultaneously!",
                    fen = "r3k2r/ppp2ppp/2n5/1N6/8/8/PPP2PPP/R3K2R w KQkq - 0 1",
                    solutionUcis = listOf("b5c7"),
                    hintText = "Find the L-shape square hitting e8 and a8.",
                    successText = "Nxc7+! Winning the rook cleanly."
                )
            )
        ),
        ConceptLesson(
            id = "les-p1-outposts",
            trackTitle = "Positional Mastery (Pro)",
            title = "4. Eternal Knight Outposts",
            isFreeTrack = false,
            steps = listOf(
                ConceptLessonStep(
                    isChallenge = true,
                    headline = "Plant the Eternal d5 Knight",
                    coachText = "Black pushed c5 and e5, leaving d5 permanently weak. Anchor your knight on d5!",
                    fen = "r2q1rk1/pp3ppp/3b4/2ppp3/4P3/2NP1N2/PPP2PPP/R1BQ1RK1 w - - 0 10",
                    solutionUcis = listOf("c3d5"),
                    hintText = "Jump your c3 knight directly onto d5.",
                    successText = "Nd5! No enemy pawn can ever kick that knight away."
                )
            )
        )
    )
}

// ---------- Layer 3.7: Commander Sparring Bots & Coach Whisper ----------

enum class BotStyle { CASUAL, BALANCED, POSITIONAL, AGGRESSIVE, TRICKY }

data class SparringBot(
    val id: String,
    val name: String,
    val elo: Int,
    val style: BotStyle,
    val coachId: CoachId? = null,
    val tagline: String,
    val isFreeStarter: Boolean,
    val searchDepth: Int
)

data class CoachWhisperResult(
    val triggered: Boolean,
    val severity: String, // "clean" | "mistake" | "blunder"
    val epDrop: Double,
    val headline: String,
    val message: String
)

object SparringBotsCore {
    val BOTS: List<SparringBot> = listOf(
        SparringBot("bot-400", "Novice Squire", 400, BotStyle.CASUAL, null, "Gentle beginner ladder opponent.", false, 2),
        SparringBot("bot-700", "Tavern Apprentice", 700, BotStyle.CASUAL, null, "Natural openings with 1–2 move tactical slips.", true, 3),
        SparringBot("bot-1000", "Club Challenger", 1000, BotStyle.BALANCED, null, "Solid club opponent punishing obvious hangs.", true, 4),
        SparringBot("bot-1300", "Regional Tactician", 1300, BotStyle.AGGRESSIVE, null, "Sharp middlegame threats and active pieces.", false, 6),
        SparringBot("bot-1600", "Tournament Captain", 1600, BotStyle.BALANCED, null, "Strong central play and 3-move tactics.", false, 8),
        SparringBot("bot-1900", "Candidate Master", 1900, BotStyle.POSITIONAL, null, "Disciplined prophylaxis and clean endgames.", false, 10),
        SparringBot("bot-2200", "National Master", 2200, BotStyle.BALANCED, null, "Relentless tournament calculation.", false, 12),
        SparringBot("bot-saladin", "Salahuddin (Saladin)", 1750, BotStyle.POSITIONAL, CoachId.SALADIN, "Patient positional squeeze & fortress endgames.", false, 10),
        SparringBot("bot-napoleon", "Napoleon Bonaparte", 1850, BotStyle.AGGRESSIVE, CoachId.NAPOLEON, "Relentless kingside gambits & fierce tempo.", false, 10),
        SparringBot("bot-hannibal", "Hannibal Barca", 1950, BotStyle.TRICKY, CoachId.HANNIBAL, "Deceptive flank traps & double-edged counterplay.", false, 11)
    )

    fun cpToExpectedPoints(sideCp: Int): Double {
        val clamped = sideCp.coerceIn(-1500, 1500).toDouble()
        return 1.0 / (1.0 + exp(-clamped / 320.0))
    }

    /** Triggers Coach Whisper whenever a move loses >= 0.18 Expected Points. */
    fun evaluateCoachWhisper(
        beforeSideCp: Int,
        afterSideCp: Int,
        playedSan: String,
        coachId: CoachId = CoachId.SALADIN
    ): CoachWhisperResult {
        val beforeEp = cpToExpectedPoints(beforeSideCp)
        val afterEp = cpToExpectedPoints(afterSideCp)
        val epDrop = max(0.0, beforeEp - afterEp)
        if (epDrop >= 0.18) {
            val blunder = epDrop >= 0.30
            return CoachWhisperResult(
                triggered = true,
                severity = if (blunder) "blunder" else "mistake",
                epDrop = epDrop,
                headline = if (blunder) "${coachId.shortName} spots a collapse!" else "${coachId.shortName} spots danger!",
                message = "$playedSan drops ${(epDrop * 100).roundToInt()}% win chance. Take back and re-scan checks, captures, and loose pieces?"
            )
        }
        return CoachWhisperResult(
            triggered = false,
            severity = "clean",
            epDrop = epDrop,
            headline = "${coachId.shortName}: Solid move",
            message = "$playedSan keeps your position under control."
        )
    }

    fun moveToUci(move: Move): String = buildString {
        append(Squares.name(move.from))
        append(Squares.name(move.to))
        if (move.promotion != null) {
            append(
                when (move.promotion) {
                    com.example.chessx.chess.PieceType.QUEEN -> 'q'
                    com.example.chessx.chess.PieceType.ROOK -> 'r'
                    com.example.chessx.chess.PieceType.BISHOP -> 'b'
                    com.example.chessx.chess.PieceType.KNIGHT -> 'n'
                    else -> ""
                }
            )
        }
    }
}
