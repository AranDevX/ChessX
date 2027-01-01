package com.example.chessx.core

import kotlin.math.roundToInt

/**
 * 1:1 Kotlin parity port of `web/src/core/trainingPlanEngine.ts` (Layer 3.1).
 *
 * Elo-aware Adaptive Pro Training Plan compiler strictly respecting daily time
 * budgets (`10 | 15 | 30 | 45` minutes/day) across 4 concrete daily blocks.
 */
enum class PlanActivityKind {
    PUZZLE_SPRINT,
    REVIEW_DRILL,
    ROTATING_MODULE,
    GAME_REVIEW
}

data class EloRoiAllocation(
    val tierLabel: String,
    val blunderResistancePct: Int,
    val tacticalSharpnessPct: Int,
    val openingDisciplinePct: Int,
    val calculationDepthPct: Int,
    val endgameTechniquePct: Int
)

data class TrainingPlanBlock(
    val id: String,
    val title: String,
    val subtitle: String,
    val minutes: Int,
    val activityKind: PlanActivityKind,
    val focusAxis: FingerprintAxisId,
    val completed: Boolean = false
)

data class TrainingPlanDay(
    val dayNumber: Int,
    val focusTheme: String,
    val blocks: List<TrainingPlanBlock>
) {
    val totalMinutes: Int get() = blocks.sumOf { it.minutes }
}

data class AdaptiveTrainingPlan(
    val coachId: CoachId,
    val currentElo: Int,
    val targetElo: Int,
    val minutesPerDay: Int,
    val weekNumber: Int,
    val activeDayNumber: Int,
    val headline: String,
    val coachBrief: String,
    val roiAllocation: EloRoiAllocation,
    val primaryFocusAxis: FingerprintAxisId,
    val days: List<TrainingPlanDay>
) {
    val totalBlocks: Int get() = days.sumOf { it.blocks.size }
    val completedBlocks: Int get() = days.sumOf { d -> d.blocks.count { it.completed } }
    val weeklyCompletionPct: Int
        get() = if (totalBlocks == 0) 0 else ((completedBlocks * 100.0) / totalBlocks).roundToInt()
}

object TrainingPlanEngine {

    val ALLOWED_BUDGETS = listOf(10, 15, 30, 45)

    fun eloRoiWeights(currentElo: Int): EloRoiAllocation = when {
        currentElo <= 1100 -> EloRoiAllocation(
            tierLabel = "Foundation Builder (<= 1100 Elo)",
            blunderResistancePct = 38,
            tacticalSharpnessPct = 32,
            openingDisciplinePct = 14,
            calculationDepthPct = 6,
            endgameTechniquePct = 10
        )
        currentElo < 1600 -> EloRoiAllocation(
            tierLabel = "Club Climber (1100–1599 Elo)",
            blunderResistancePct = 24,
            tacticalSharpnessPct = 26,
            openingDisciplinePct = 20,
            calculationDepthPct = 15,
            endgameTechniquePct = 15
        )
        else -> EloRoiAllocation(
            tierLabel = "Tournament Sharpening (1600+ Elo)",
            blunderResistancePct = 12,
            tacticalSharpnessPct = 16,
            openingDisciplinePct = 24,
            calculationDepthPct = 24,
            endgameTechniquePct = 24
        )
    }

    fun allocateBlockMinutes(minutesPerDay: Int): List<Int> = when (minutesPerDay) {
        10 -> listOf(2, 3, 2, 3)
        15 -> listOf(3, 4, 4, 4)
        30 -> listOf(6, 8, 8, 8)
        45 -> listOf(8, 12, 12, 13)
        else -> listOf(3, 4, 4, 4)
    }

    fun compilePlan(
        coachId: CoachId,
        currentElo: Int,
        targetElo: Int,
        minutesPerDay: Int,
        fingerprint: StrategicFingerprintReport? = null,
        dueCardCount: Int = 0,
        weekNumber: Int = 1
    ): AdaptiveTrainingPlan {
        val safeElo = currentElo.coerceIn(400, 2600)
        val safeTarget = targetElo.coerceIn(safeElo + 50, 2800)
        val budget = if (minutesPerDay in ALLOWED_BUDGETS) minutesPerDay else 15
        val roi = eloRoiWeights(safeElo)

        val primaryFocus = fingerprint?.topLeaks?.firstOrNull()?.id ?: when {
            safeElo <= 1100 -> FingerprintAxisId.BLUNDER_RESISTANCE
            safeElo < 1600 -> FingerprintAxisId.TACTICAL_SHARPNESS
            else -> FingerprintAxisId.CALCULATION_DEPTH
        }

        val splits = allocateBlockMinutes(budget)
        val dayThemes = listOf(
            "Sharpness & Blunder Check",
            "Pattern & Leak Repair",
            "Opening Control & Tempo",
            "Calculation Discipline",
            "Pressure & Conversion",
            "Endgame Technique",
            "Consolidation & DNA Audit"
        )
        val rotatingTitles = if (safeElo >= 1600) {
            listOf(
                "Opening Repertoire Drill" to FingerprintAxisId.OPENING_DISCIPLINE,
                "Deep Calculation Session" to FingerprintAxisId.CALCULATION_DEPTH,
                "Endgame Mastery Lab" to FingerprintAxisId.ENDGAME_TECHNIQUE,
                "10-Game Habit Audit" to primaryFocus,
                "Timed Pattern Cycles" to FingerprintAxisId.TACTICAL_SHARPNESS,
                "Interactive Strategy Lesson" to FingerprintAxisId.ENDGAME_TECHNIQUE,
                "Weekly Chess DNA Review" to primaryFocus
            )
        } else {
            listOf(
                "Timed Pattern Cycles" to FingerprintAxisId.TACTICAL_SHARPNESS,
                "10-Game Leak Scan" to FingerprintAxisId.BLUNDER_RESISTANCE,
                "Opening Repertoire Trainer" to FingerprintAxisId.OPENING_DISCIPLINE,
                "Interactive Concept Lesson" to FingerprintAxisId.CALCULATION_DEPTH,
                "Hanging-Piece Safety Drill" to FingerprintAxisId.BLUNDER_RESISTANCE,
                "Endgame Mastery Lab" to FingerprintAxisId.ENDGAME_TECHNIQUE,
                "Weekly Chess DNA Snapshot" to primaryFocus
            )
        }

        val days = dayThemes.mapIndexed { idx, theme ->
            val dayNum = idx + 1
            val (rotTitle, rotAxis) = rotatingTitles[idx]
            TrainingPlanDay(
                dayNumber = dayNum,
                focusTheme = theme,
                blocks = listOf(
                    TrainingPlanBlock(
                        id = "w${weekNumber}_d${dayNum}_sprint",
                        title = "Warmup Puzzle Sprint",
                        subtitle = "Free unlimited speed warmup for tactical vision.",
                        minutes = splits[0],
                        activityKind = PlanActivityKind.PUZZLE_SPRINT,
                        focusAxis = FingerprintAxisId.TACTICAL_SHARPNESS
                    ),
                    TrainingPlanBlock(
                        id = "w${weekNumber}_d${dayNum}_deck",
                        title = "Own-Blunder Spaced Deck",
                        subtitle = if (dueCardCount > 0) {
                            "$dueCardCount due blunder card(s) scheduled via FSRS."
                        } else {
                            "Drill scanned blunders so old collapses never repeat."
                        },
                        minutes = splits[1],
                        activityKind = PlanActivityKind.REVIEW_DRILL,
                        focusAxis = primaryFocus
                    ),
                    TrainingPlanBlock(
                        id = "w${weekNumber}_d${dayNum}_module",
                        title = rotTitle,
                        subtitle = "Targeted mastery block calibrated for $safeElo Elo.",
                        minutes = splits[2],
                        activityKind = PlanActivityKind.ROTATING_MODULE,
                        focusAxis = rotAxis
                    ),
                    TrainingPlanBlock(
                        id = "w${weekNumber}_d${dayNum}_review",
                        title = "Play & Review 1 Game",
                        subtitle = "Run local Stockfish 19 review and inspect turning points.",
                        minutes = splits[3],
                        activityKind = PlanActivityKind.GAME_REVIEW,
                        focusAxis = primaryFocus
                    )
                )
            )
        }

        val brief = when (coachId) {
            CoachId.NAPOLEON -> "$budget disciplined minutes daily. Strike directly at your ${primaryFocus.label.lowercase()} to climb to $safeTarget Elo."
            CoachId.HANNIBAL -> "Every $budget-minute session turns ${primaryFocus.label.lowercase()} into a weapon on your road to $safeTarget Elo."
            CoachId.SALADIN -> "Steadfast $budget-minute campaigns win wars. Fortify your ${primaryFocus.label.lowercase()} daily and $safeTarget Elo follows."
        }

        return AdaptiveTrainingPlan(
            coachId = coachId,
            currentElo = safeElo,
            targetElo = safeTarget,
            minutesPerDay = budget,
            weekNumber = weekNumber,
            activeDayNumber = 1,
            headline = "$safeElo → $safeTarget Elo · $budget min/day Campaign",
            coachBrief = brief,
            roiAllocation = roi,
            primaryFocusAxis = primaryFocus,
            days = days
        )
    }

    fun recordCompletion(
        plan: AdaptiveTrainingPlan,
        activityKind: PlanActivityKind
    ): AdaptiveTrainingPlan {
        val activeIdx = (plan.activeDayNumber - 1).coerceIn(0, plan.days.lastIndex)
        var matched = false
        val nextDays = plan.days.mapIndexed { idx, day ->
            if (idx != activeIdx) day else {
                val updatedBlocks = day.blocks.map { block ->
                    if (!matched && !block.completed && block.activityKind == activityKind) {
                        matched = true
                        block.copy(completed = true)
                    } else {
                        block
                    }
                }
                day.copy(blocks = updatedBlocks)
            }
        }
        if (!matched) return plan
        val allDone = nextDays[activeIdx].blocks.all { it.completed }
        val nextDay = if (allDone && plan.activeDayNumber < nextDays.size) {
            plan.activeDayNumber + 1
        } else {
            plan.activeDayNumber
        }
        return plan.copy(days = nextDays, activeDayNumber = nextDay)
    }
}
