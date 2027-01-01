package com.example.chessx.core

import kotlin.math.roundToInt

/**
 * 1:1 Kotlin parity port of `web/src/core/strategicFingerprint.ts` (Horizon 2).
 *
 * Computes the 8-Axis Strategic Fingerprint ("Chess DNA") from real game review
 * metrics and Puzzle Sprint accuracy, returning peer benchmarks, Playstyle Archetype,
 * matched Historical Commander, and Top 3 highest-Elo-cost leaks.
 */
enum class CoachId(val displayName: String, val shortName: String, val roleTitle: String) {
    SALADIN("Salahuddin (Saladin)", "Salahuddin", "The Grand Strategist"),
    NAPOLEON("Napoleon Bonaparte", "Napoleon", "The Master Tactician"),
    HANNIBAL("Hannibal Barca", "Hannibal", "The Bold Innovator")
}

enum class FingerprintAxisId(val label: String, val shortLabel: String, val puzzleTheme: String) {
    TACTICAL_SHARPNESS("Tactical Sharpness", "Tactics", "fork"),
    BLUNDER_RESISTANCE("Blunder Resistance", "Safety", "hangingPiece"),
    OPENING_DISCIPLINE("Opening Discipline", "Opening", "opening"),
    CALCULATION_DEPTH("Calculation Depth", "Calc", "middlegame"),
    INITIATIVE_ATTACK("Initiative & Attack", "Attack", "kingsideAttack"),
    DEFENSIVE_TENACITY("Defensive Tenacity", "Defense", "defensiveMove"),
    ENDGAME_TECHNIQUE("Endgame Technique", "Endgame", "endgame"),
    TIME_COMPOSURE("Time Composure", "Clock", "short")
}

data class FingerprintGameSample(
    val gameId: String,
    val openingAccuracy: Int,
    val middlegameAccuracy: Int,
    val endgameAccuracy: Int,
    val blundersPer100Plies: Double,
    val tacticalConversionPct: Int,
    val calculationAccuracyPct: Int,
    val initiativeConversionPct: Int,
    val defenseHoldPct: Int,
    val timeComposurePct: Int? = null
)

data class FingerprintAxisScore(
    val id: FingerprintAxisId,
    val score: Int?,
    val peerBenchmark: Int,
    val deltaVsPeer: Int?
)

data class StrategicFingerprintReport(
    val gamesAnalyzed: Int,
    val confidence: String,
    val overallScore: Int,
    val archetypeTitle: String,
    val commander: CoachId,
    val axes: List<FingerprintAxisScore>,
    val topLeaks: List<FingerprintAxisScore>
)

object StrategicFingerprintEngine {

    fun peerBenchmark(elo: Int, axis: FingerprintAxisId): Int {
        val base = ((elo - 600) * 0.042 + 34.0).roundToInt().coerceIn(28, 92)
        val offset = when (axis) {
            FingerprintAxisId.OPENING_DISCIPLINE -> 4
            FingerprintAxisId.ENDGAME_TECHNIQUE -> -4
            FingerprintAxisId.CALCULATION_DEPTH -> -2
            else -> 0
        }
        return (base + offset).coerceIn(25, 94)
    }

    fun buildReport(
        samples: List<FingerprintGameSample>,
        playerElo: Int = 1200,
        sprintAccuracyPct: Int? = null
    ): StrategicFingerprintReport {
        val count = samples.size
        val confidence = when {
            count >= 20 -> "High ($count games)"
            count >= 5 -> "Medium ($count games)"
            count >= 1 -> "Low ($count game${if (count == 1) "" else "s"})"
            else -> "No scanned games yet"
        }

        if (samples.isEmpty()) {
            val emptyAxes = FingerprintAxisId.entries.map {
                FingerprintAxisScore(it, null, peerBenchmark(playerElo, it), null)
            }
            return StrategicFingerprintReport(
                gamesAnalyzed = 0,
                confidence = confidence,
                overallScore = 0,
                archetypeTitle = "Uncharted Strategist",
                commander = CoachId.SALADIN,
                axes = emptyAxes,
                topLeaks = emptyList()
            )
        }

        fun avg(selector: (FingerprintGameSample) -> Int): Int =
            samples.map(selector).average().roundToInt().coerceIn(0, 100)

        val avgBlunders = samples.map { it.blundersPer100Plies }.average()
        val blunderRes = (100.0 - avgBlunders * 9.5).roundToInt().coerceIn(10, 99)
        val rawTactics = avg { it.tacticalConversionPct }
        val tactics = if (sprintAccuracyPct != null) {
            ((rawTactics * 0.7) + (sprintAccuracyPct * 0.3)).roundToInt().coerceIn(0, 100)
        } else {
            rawTactics
        }
        val clockSamples = samples.mapNotNull { it.timeComposurePct }
        val timeScore = if (clockSamples.isNotEmpty()) clockSamples.average().roundToInt().coerceIn(0, 100) else null

        val rawMap = mapOf(
            FingerprintAxisId.TACTICAL_SHARPNESS to tactics,
            FingerprintAxisId.BLUNDER_RESISTANCE to blunderRes,
            FingerprintAxisId.OPENING_DISCIPLINE to avg { it.openingAccuracy },
            FingerprintAxisId.CALCULATION_DEPTH to avg { it.calculationAccuracyPct },
            FingerprintAxisId.INITIATIVE_ATTACK to avg { it.initiativeConversionPct },
            FingerprintAxisId.DEFENSIVE_TENACITY to avg { it.defenseHoldPct },
            FingerprintAxisId.ENDGAME_TECHNIQUE to avg { it.endgameAccuracy },
            FingerprintAxisId.TIME_COMPOSURE to timeScore
        )

        val axes = FingerprintAxisId.entries.map { axis ->
            val score = rawMap[axis]
            val peer = peerBenchmark(playerElo, axis)
            FingerprintAxisScore(
                id = axis,
                score = score,
                peerBenchmark = peer,
                deltaVsPeer = score?.let { it - peer }
            )
        }

        val scored = axes.filter { it.score != null }
        val overall = scored.mapNotNull { it.score }.average().roundToInt().coerceIn(0, 100)
        val strongest = scored.maxByOrNull { it.deltaVsPeer ?: Int.MIN_VALUE }?.id
        val topLeaks = scored
            .sortedWith(compareBy<FingerprintAxisScore> { it.deltaVsPeer ?: 0 }.thenBy { it.score ?: 50 })
            .take(3)

        val (archetype, commander) = when (strongest) {
            FingerprintAxisId.TACTICAL_SHARPNESS,
            FingerprintAxisId.INITIATIVE_ATTACK -> "Tactical Striker" to CoachId.NAPOLEON
            FingerprintAxisId.DEFENSIVE_TENACITY,
            FingerprintAxisId.BLUNDER_RESISTANCE -> "Iron Defender" to CoachId.SALADIN
            FingerprintAxisId.OPENING_DISCIPLINE -> "Opening Architect" to CoachId.SALADIN
            FingerprintAxisId.ENDGAME_TECHNIQUE -> "Endgame Grinder" to CoachId.SALADIN
            FingerprintAxisId.CALCULATION_DEPTH -> "Bold Flanker" to CoachId.HANNIBAL
            else -> "Balanced Strategist" to CoachId.SALADIN
        }

        return StrategicFingerprintReport(
            gamesAnalyzed = count,
            confidence = confidence,
            overallScore = overall,
            archetypeTitle = archetype,
            commander = commander,
            axes = axes,
            topLeaks = topLeaks
        )
    }
}
