package com.example.chessx.core

import kotlin.math.max
import kotlin.math.roundToLong

/**
 * 1:1 Kotlin parity port of `web/src/core/spacedRepetition.ts` (Layer 3.1).
 *
 * Pure FSRS-inspired spaced-repetition scheduler for own-blunder and missed-tactic
 * cards (`1d -> 3d -> 7d -> 16d -> 35d` progression until permanently cured).
 */
enum class SpacedGrade { AGAIN, HARD, GOOD, EASY }

data class SpacedCard(
    val cardId: String,
    val fen: String,
    val bestUci: String,
    val theme: String,
    val stabilityDays: Double = 0.0,
    val difficulty: Double = 5.0,
    val dueAtMs: Long = 0L,
    val reps: Int = 0,
    val lapses: Int = 0
)

object SpacedRepetitionEngine {

    private const val DAY_MS = 86_400_000L

    fun previewIntervalDays(card: SpacedCard, grade: SpacedGrade): Double {
        val current = max(1.0, card.stabilityDays)
        return when (grade) {
            SpacedGrade.AGAIN -> 1.0
            SpacedGrade.HARD -> if (card.reps == 0) 1.5 else max(1.5, current * 1.35)
            SpacedGrade.GOOD -> when (card.reps) {
                0 -> 1.0
                1 -> 3.0
                2 -> 7.0
                3 -> 16.0
                else -> (current * 2.15).coerceAtMost(90.0)
            }
            SpacedGrade.EASY -> when (card.reps) {
                0 -> 4.0
                1 -> 9.0
                else -> (current * 2.65).coerceAtMost(120.0)
            }
        }
    }

    fun reviewCard(
        card: SpacedCard,
        grade: SpacedGrade,
        nowMs: Long = System.currentTimeMillis()
    ): SpacedCard {
        val nextDays = previewIntervalDays(card, grade)
        val nextDifficulty = when (grade) {
            SpacedGrade.AGAIN -> (card.difficulty + 0.8).coerceIn(1.0, 10.0)
            SpacedGrade.HARD -> (card.difficulty + 0.3).coerceIn(1.0, 10.0)
            SpacedGrade.GOOD -> (card.difficulty - 0.1).coerceIn(1.0, 10.0)
            SpacedGrade.EASY -> (card.difficulty - 0.4).coerceIn(1.0, 10.0)
        }
        val nextReps = if (grade == SpacedGrade.AGAIN) 0 else card.reps + 1
        val nextLapses = if (grade == SpacedGrade.AGAIN) card.lapses + 1 else card.lapses
        return card.copy(
            stabilityDays = nextDays,
            difficulty = nextDifficulty,
            dueAtMs = nowMs + (nextDays * DAY_MS).roundToLong(),
            reps = nextReps,
            lapses = nextLapses
        )
    }

    fun selectDueCards(
        cards: List<SpacedCard>,
        nowMs: Long = System.currentTimeMillis(),
        limit: Int = 20
    ): List<SpacedCard> =
        cards
            .filter { it.dueAtMs <= nowMs }
            .sortedWith(compareBy<SpacedCard> { it.dueAtMs }.thenByDescending { it.lapses })
            .take(limit)
}
